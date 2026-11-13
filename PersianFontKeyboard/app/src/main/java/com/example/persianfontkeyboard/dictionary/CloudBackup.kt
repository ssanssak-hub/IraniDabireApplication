package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlinx.coroutines.tasks.await
import com.example.persianfontkeyboard.AppLang

data class BackupInfo(
    val id: String, val name: String, val description: String, val language: String,
    val script: String, val direction: String, val wordCount: Int, val version: Int,
    val chunkCount: Int, val updatedAt: Long,
    val defaultFont: String = "", val customFields: String = "[]"
)

/** پشتیبان‌گیری خصوصی دیکشنری‌های شخصی در حساب کاربر (users/{uid}/backups) برای همگام‌سازی چند گوشی. */
object CloudBackup {
    private const val CHUNK_CHARS = 150_000
    private const val MAX_WORDS = 5000

    private fun col(uid: String) =
        FirebaseFirestore.getInstance().collection("users").document(uid).collection("backups")

    private fun uid(): String =
        AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))

    private suspend fun deleteChunks(uid: String, id: String) {
        val chunks = col(uid).document(id).collection("chunks").get().await()
        for (c in chunks.documents) c.reference.delete().await()
    }

    suspend fun backup(c: Context, d: DictionaryEntity, words: List<WordEntity>): Int {
        val u = uid()
        if (words.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))
        if (words.size > MAX_WORDS) throw IllegalStateException(AppLang.t("حداکثر $MAX_WORDS واژه قابل پشتیبان‌گیری است.", "At most $MAX_WORDS words can be backed up."))
        val gson = Gson()
        val chunks = ArrayList<String>()
        val cur = JsonArray()
        var len = 0
        for (w in words) {
            val el = gson.toJsonTree(DictionaryJson.fromWord(w, c, AudioStore.EMBED_CLOUD_BYTES))
            val l = el.toString().length
            if (len + l > CHUNK_CHARS && cur.size() > 0) {
                chunks.add(cur.toString())
                while (cur.size() > 0) cur.remove(0)
                len = 0
            }
            cur.add(el)
            len += l
        }
        if (cur.size() > 0) chunks.add(cur.toString())

        deleteChunks(u, d.id)
        col(u).document(d.id).set(
            hashMapOf<String, Any>(
                "name" to d.name, "description" to d.description, "language" to d.language,
                "script" to d.script, "direction" to d.direction, "wordCount" to words.size,
                "version" to d.version, "chunkCount" to chunks.size,
                "defaultFont" to d.defaultFont, "customFields" to d.customFields,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        for ((i, data) in chunks.withIndex()) {
            col(u).document(d.id).collection("chunks").document(i.toString())
                .set(hashMapOf<String, Any>("index" to i, "data" to data)).await()
        }
        return words.size
    }

    suspend fun list(): List<BackupInfo> {
        val snap = col(uid()).get().await()
        return snap.documents.map {
            val at = try { it.getTimestamp("updatedAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            BackupInfo(
                it.id, it.getString("name") ?: "", it.getString("description") ?: "",
                it.getString("language") ?: "", it.getString("script") ?: "",
                it.getString("direction") ?: "rtl", (it.getLong("wordCount") ?: 0L).toInt(),
                (it.getLong("version") ?: 1L).toInt(), (it.getLong("chunkCount") ?: 0L).toInt(), at,
                it.getString("defaultFont") ?: "", it.getString("customFields") ?: "[]"
            )
        }.sortedByDescending { it.updatedAt }
    }

    /** بازیابی: دیکشنری با همان شناسه جایگزین می‌شود (اگر روی گوشی نبود ساخته می‌شود). */
    suspend fun restore(c: Context, repo: DictionaryRepository, info: BackupInfo): Int {
        val u = uid()
        val all = JsonArray()
        for (i in 0 until info.chunkCount) {
            val doc = col(u).document(info.id).collection("chunks").document(i.toString()).get().await()
            val data = doc.getString("data") ?: throw IllegalStateException(AppLang.t("بخش $i پشتیبان ناقص است.", "Backup part $i is incomplete."))
            JsonParser.parseString(data).asJsonArray.forEach { all.add(it) }
        }
        val tmp = java.io.File(c.cacheDir, "restore_${info.id}.json")
        tmp.writeText(all.toString(), Charsets.UTF_8)
        try {
            val preview = repo.parseImport(Uri.fromFile(tmp), info.name)
            val now = System.currentTimeMillis()
            repo.restoreDictionary(
                DictionaryEntity(
                    id = info.id, name = info.name, description = info.description,
                    language = info.language, script = info.script, direction = info.direction,
                    kind = DictKind.PERSONAL, authorName = AuthRepository.displayName(),
                    version = info.version, createdAt = now, updatedAt = now,
                    defaultFont = info.defaultFont, customFields = info.customFields.ifBlank { "[]" }
                ),
                preview.words
            )
            return preview.words.size
        } finally {
            tmp.delete()
        }
    }

    suspend fun delete(info: BackupInfo) {
        val u = uid()
        deleteChunks(u, info.id)
        col(u).document(info.id).delete().await()
    }

    /** هنگام حذف حساب: همهٔ پشتیبان‌ها پاک شوند. */
    suspend fun deleteAll(uid: String) {
        for (b in col(uid).get().await().documents) {
            deleteChunks(uid, b.id)
            b.reference.delete().await()
        }
    }
}
