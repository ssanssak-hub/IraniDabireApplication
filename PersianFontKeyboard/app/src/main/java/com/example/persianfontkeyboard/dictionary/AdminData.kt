package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlinx.coroutines.tasks.await
import java.util.UUID
import com.example.persianfontkeyboard.AppLang

object Counts {
    suspend fun of(q: Query): Long = q.count().get(AggregateSource.SERVER).await().count
}

/** جدول مشارکت‌کنندگان: contributors/{uid} = {username, approvedCount}. */
object Leaderboard {
    private fun col() = FirebaseFirestore.getInstance().collection("contributors")

    suspend fun bump(uid: String, name: String) {
        col().document(uid).set(
            hashMapOf<String, Any>("username" to name, "approvedCount" to FieldValue.increment(1)),
            SetOptions.merge()
        ).await()
    }

    suspend fun top(n: Long = 10): List<Pair<String, Long>> {
        val snap = col().orderBy("approvedCount", Query.Direction.DESCENDING).limit(n).get().await()
        return snap.documents.map { (it.getString("username") ?: "—") to (it.getLong("approvedCount") ?: 0L) }
    }

    suspend fun mine(uid: String): Long =
        col().document(uid).get().await().getLong("approvedCount") ?: 0L

    suspend fun rank(count: Long): Long =
        if (count <= 0) 0 else Counts.of(col().whereGreaterThan("approvedCount", count)) + 1
}

/** انتشار دیکشنری شخصی: واژه‌ها در چند سند (chunk) ذخیره می‌شوند؛ ادمین باید تأیید کند. */
object DictionaryPublisher {
    private const val CHUNK_CHARS = 150_000
    private const val MAX_WORDS = 5000
    private const val PREFS = "dictionary_published"

    private fun db() = FirebaseFirestore.getInstance()
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun remoteId(c: Context, localId: String): String? = prefs(c).getString(localId, null)
    fun publishedCount(c: Context): Int = prefs(c).all.size
    fun allRemoteIds(c: Context): Map<String, String> =
        prefs(c).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    /** وضعیت نهایی را برمی‌گرداند: pending یا approved (ادمین). */
    suspend fun publish(c: Context, d: DictionaryEntity, words: List<WordEntity>): String {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        if (words.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))
        if (words.size > MAX_WORDS) throw IllegalStateException(AppLang.t("حداکثر $MAX_WORDS واژه قابل انتشار است.", "At most $MAX_WORDS words can be published."))

        val gson = Gson()
        val chunks = ArrayList<String>()
        val cur = JsonArray()
        var curLen = 0
        var total = 0L
        for (w in words) {
            val el = gson.toJsonTree(DictionaryJson.fromWord(w))
            val len = el.toString().length
            if (curLen + len > CHUNK_CHARS && cur.size() > 0) {
                chunks.add(cur.toString())
                total += cur.toString().length
                while (cur.size() > 0) cur.remove(0)
                curLen = 0
            }
            cur.add(el)
            curLen += len
        }
        if (cur.size() > 0) {
            chunks.add(cur.toString())
            total += cur.toString().length
        }

        val admin = AuthRepository.isAdmin()
        val status = if (admin) "approved" else "pending"
        val rid = UUID.randomUUID().toString()
        val parent = db().collection("dictionaries").document(rid)
        val eff = DictionaryIdentity.effective(d, words)
        parent.set(
            hashMapOf<String, Any>(
                "name" to d.name,
                "description" to d.description,
                "language" to DictionaryIdentity.label(eff.language),
                "script" to eff.script,
                "direction" to d.direction,
                "authorId" to user.uid,
                "authorName" to AuthRepository.displayName(),
                "authorHandle" to ProfileRepository.currentHandle(),
                "status" to status,
                "wordCount" to words.size,
                "version" to d.version,
                "sizeBytes" to total,
                "chunkCount" to chunks.size,
                "level" to "",
                "customFields" to d.customFields,
                "tags" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        try {
            for ((i, data) in chunks.withIndex()) {
                parent.collection("chunks").document(i.toString())
                    .set(hashMapOf<String, Any>("index" to i, "data" to data)).await()
            }
        } catch (e: Exception) {
            runCatching { deleteRemote(rid) }
            throw e
        }
        prefs(c).edit().putString(d.id, rid).apply()
        return status
    }

    private suspend fun deleteRemote(rid: String) {
        val parent = db().collection("dictionaries").document(rid)
        val chunks = parent.collection("chunks").get().await()
        for (doc in chunks.documents) doc.reference.delete().await()
        parent.delete().await()
    }

    suspend fun withdraw(c: Context, localId: String) {
        val rid = remoteId(c, localId) ?: return
        deleteRemote(rid)
        prefs(c).edit().remove(localId).apply()
    }

    /** (status, rejectReason) سند منتشرشده؛ null یعنی دیگر وجود ندارد. */
    suspend fun remoteStatus(c: Context, localId: String): Pair<String, String>? {
        val rid = remoteId(c, localId) ?: return null
        val doc = db().collection("dictionaries").document(rid).get().await()
        if (!doc.exists()) {
            prefs(c).edit().remove(localId).apply()
            return null
        }
        return (doc.getString("status") ?: "pending") to (doc.getString("rejectReason") ?: "")
    }
}

/** دریافت دیکشنری‌های chunk‌دار از Firestore و ساخت یک فایل JSON برای ورود. */
object ChunkDownloader {
    private fun db() = FirebaseFirestore.getInstance()

    suspend fun download(
        c: Context, id: String, count: Int, sizeHint: Long,
        onProgress: (done: Long, total: Long) -> Unit
    ): java.io.File {
        val all = JsonArray()
        val total = if (sizeHint > 0) sizeHint else count * 100_000L
        for (i in 0 until count) {
            val doc = db().collection("dictionaries").document(id).collection("chunks")
                .document(i.toString()).get().await()
            val data = doc.getString("data") ?: throw IllegalStateException(AppLang.t("بخش $i دیکشنری ناقص است.", "Dictionary part $i is incomplete."))
            JsonParser.parseString(data).asJsonArray.forEach { all.add(it) }
            onProgress(total * (i + 1) / count, total)
        }
        val dir = java.io.File(c.filesDir, "dict_downloads").apply { mkdirs() }
        val out = java.io.File(dir, "$id.json")
        out.writeText(all.toString(), Charsets.UTF_8)
        return out
    }

    suspend fun sample(id: String, n: Int = 12): List<String> {
        val doc = db().collection("dictionaries").document(id).collection("chunks").document("0").get().await()
        val data = doc.getString("data") ?: return emptyList()
        return JsonParser.parseString(data).asJsonArray.take(n).map {
            val o = it.asJsonObject
            val term = o.get("term")?.asString ?: ""
            val meaning = o.get("farsi")?.asString?.ifBlank { null } ?: o.get("english")?.asString ?: ""
            "$term  =  $meaning"
        }
    }
}
