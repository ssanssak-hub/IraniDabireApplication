package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import com.example.persianfontkeyboard.AppLang

/** یک دیکشنری قابل‌دانلود (سند Firestore در مجموعهٔ dictionaries). */
data class RemoteDictionary(
    val id: String,
    val name: String,
    val description: String,
    val language: String,
    val script: String,
    val direction: String,
    val author: String,
    val wordCount: Int,
    val version: Int,
    val sizeBytes: Long,
    val updatedAt: Long,
    val level: String,
    val downloadUrl: String,
    val chunkCount: Int = 0,
    val customFields: String = "",
    /** دیکشنری مشارکتی (collabDictionaries): دیگران هم می‌توانند واژه بیفزایند. */
    val collab: Boolean = false,
    val ownerId: String = "",
    /** فقط مشارکتی: آیا سازنده ویرایش دیگران را باز گذاشته است؟ */
    val open: Boolean = true
)

object RemoteDictionaries {
    private fun parse(d: DocumentSnapshot): RemoteDictionary? {
        val url = d.getString("downloadUrl") ?: ""
        val chunks = (d.getLong("chunkCount") ?: 0L).toInt()
        if (url.isBlank() && chunks <= 0) return null
        val updated = try {
            d.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
        return RemoteDictionary(
            id = d.id,
            name = d.getString("name") ?: return null,
            description = d.getString("description") ?: "",
            language = d.getString("language") ?: "",
            script = d.getString("script") ?: "",
            direction = d.getString("direction") ?: "rtl",
            author = (d.getString("authorName") ?: "").let { n ->
                val h = d.getString("authorHandle").orEmpty()
                when {
                    h.isBlank() -> n
                    n.isBlank() || n.equals(h, ignoreCase = true) -> "@$h"
                    n.contains("@$h") -> n
                    else -> "$n (@$h)"
                }
            },
            wordCount = (d.getLong("wordCount") ?: 0L).toInt(),
            version = (d.getLong("version") ?: 1L).toInt(),
            sizeBytes = d.getLong("sizeBytes") ?: 0L,
            updatedAt = updated,
            level = d.getString("level") ?: "",
            downloadUrl = url,
            chunkCount = chunks,
            customFields = d.getString("customFields") ?: ""
        )
    }

    /** یک دیکشنری تأییدشده با شناسه (برای لینک/QR)؛ اگر نبود یا تأیید نشده بود null. */
    suspend fun get(id: String): RemoteDictionary? {
        val d = FirebaseFirestore.getInstance().collection("dictionaries").document(id).get().await()
        if (!d.exists() || d.getString("status") != "approved") return null
        return parse(d)
    }

    suspend fun list(limit: Long = 100, status: String = "approved"): List<RemoteDictionary> {
        val snap = FirebaseFirestore.getInstance().collection("dictionaries")
            .whereEqualTo("status", status).limit(limit).get().await()
        return snap.documents.mapNotNull { parse(it) }.sortedBy { it.name }
    }
}

/** ثبت دیکشنری‌های دانلودشده: remoteId → (localId, version). */
object DownloadRegistry {
    private fun prefs(c: Context) = c.getSharedPreferences("dictionary_downloads", Context.MODE_PRIVATE)

    fun localId(remoteId: String) = "dl_$remoteId"

    fun version(c: Context, remoteId: String): Int? =
        prefs(c).getString(remoteId, null)?.substringAfter('|')?.toIntOrNull()

    fun set(c: Context, remoteId: String, version: Int) {
        prefs(c).edit().putString(remoteId, "${localId(remoteId)}|$version").apply()
    }

    fun remove(c: Context, remoteId: String) {
        prefs(c).edit().remove(remoteId).apply()
    }
}

object Downloader {
    private const val MAX_BYTES = 60L * 1024 * 1024

    private fun dir(c: Context) = File(c.filesDir, "dict_downloads").apply { mkdirs() }

    fun partialBytes(c: Context, id: String): Long {
        val f = File(dir(c), "$id.part")
        return if (f.exists()) f.length() else 0L
    }

    fun clearPartial(c: Context, id: String) {
        File(dir(c), "$id.part").delete()
    }

    /**
     * دانلود با قابلیت ادامه (Range). با لغو coroutine متوقف می‌شود و فایل نیمه‌کاره می‌ماند.
     * onProgress روی نخ پس‌زمینه صدا زده می‌شود.
     */
    suspend fun download(
        c: Context,
        id: String,
        url: String,
        expectedSize: Long,
        onProgress: (done: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) throw IOException(AppLang.t("فقط نشانی امن (https) پذیرفته می‌شود.", "Only secure (https) addresses are accepted."))
        val part = File(dir(c), "$id.part")
        val done = File(dir(c), "$id.json")
        var offset = if (part.exists()) part.length() else 0L

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.instanceFollowRedirects = true
        if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
        try {
            val code = conn.responseCode
            if (code == 416) {
                // فایل نیمه‌کاره قبلاً کامل بوده
                if (done.exists()) done.delete()
                part.renameTo(done)
                return@withContext done
            }
            if (code != 200 && code != 206) throw IOException(AppLang.t("پاسخ سرور: $code", "Server response: $code"))
            if (code == 200 && offset > 0) {
                offset = 0
                part.delete()
            }
            val len = conn.contentLengthLong
            val total = when {
                len > 0 && code == 206 -> offset + len
                len > 0 -> len
                else -> expectedSize
            }
            if (total > MAX_BYTES) throw IOException(AppLang.t("حجم فایل بیش از حد مجاز است.", "The file is larger than allowed."))

            conn.inputStream.use { input ->
                FileOutputStream(part, offset > 0).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var sum = offset
                    var lastReport = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sum += n
                        if (sum > MAX_BYTES) throw IOException(AppLang.t("حجم فایل بیش از حد مجاز است.", "The file is larger than allowed."))
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 120) {
                            lastReport = now
                            onProgress(sum, total)
                        }
                    }
                    onProgress(sum, total)
                }
            }
            if (done.exists()) done.delete()
            if (!part.renameTo(done)) throw IOException(AppLang.t("ذخیرهٔ فایل ناموفق بود.", "Saving the file failed."))
            done
        } finally {
            conn.disconnect()
        }
    }
}
