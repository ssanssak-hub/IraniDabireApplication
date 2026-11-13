package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.util.Base64
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import com.example.persianfontkeyboard.AppLang

/** متادیتای یک فایل یادگیری در مخزن عمومی (سند Firestore: learningFiles/{id}). */
data class LearningFile(
    val id: String,
    val ownerUid: String,
    val ownerHandle: String,
    val scope: String,
    val lang: String,
    val path: String,
    val version: Int,
    val sizeBytes: Long,
    val sha256: String,
    val translations: Int,
    val glyphs: Int,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val downloads: Int
) {
    /** لینک مستقیم فایل در گیت‌هاب. */
    val rawUrl: String
        get() = "https://raw.githubusercontent.com/${GithubConfig.OWNER}/${GithubConfig.REPO}/main/" +
            path.split('/').joinToString("/") { android.net.Uri.encode(it) }
}

/** یک گزارش کاربر دربارهٔ فایل (learningReports). */
data class LearningReport(
    val id: String, val fileId: String, val fileOwnerUid: String, val fileOwnerHandle: String,
    val scope: String, val reporterUid: String, val reason: String, val note: String, val createdAt: Long
)

/** کاربر مسدودشده از اشتراک فایل یادگیری (learningBans). */
data class LearningBan(val uid: String, val handle: String, val reason: String, val at: Long)

/**
 * اشتراک فایل‌های یادگیری در گیت‌هاب (بخش ۱: آپلود، به‌روزرسانی، حذف، فهرست فایل‌های خودم).
 *
 * اپ هیچ‌وقت مستقیم در گیت‌هاب یا در `learningFiles` نمی‌نویسد؛ همه‌چیز از راه Cloudflare Worker
 * (cloudflare-worker/learning-worker.js) می‌گذرد که توکن ورود Firebase را تأیید می‌کند، مالک را از نمایه می‌خواند
 * و هش و شمارش‌ها را خودش حساب می‌کند؛ پس فایل جعلی یا ادعای مالکیتِ دروغ ممکن نیست.
 */
object LearningCloud {

    /**
     * نشانی Worker. اگر actionهای `learning-*` را در Worker فعلی ادغام کرده‌اید همین مقدار درست است؛
     * اگر learning-worker.js را مستقل منتشر کرده‌اید، نشانی آن را اینجا بگذارید.
     */
    const val WORKER_URL: String = GithubConfig.WORKER_URL

    private val WORKER_HINT: String get() =
        AppLang.t("\n(اگر Worker یادگیری را هنوز منتشر نکرده‌اید، فایل cloudflare-worker/learning-worker.js را در Cloudflare منتشر کنید.)", "\n(If you haven't published the learning Worker yet, publish the file cloudflare-worker/learning-worker.js on Cloudflare.)")

    private suspend fun idToken(): String {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        return user.getIdToken(false).await().token
            ?: throw IllegalStateException(AppLang.t("توکن ورود دریافت نشد؛ دوباره وارد حساب شوید.", "The sign-in token wasn't received; sign in again."))
    }

    private suspend fun call(action: String, fill: JsonObject.() -> Unit): JsonObject {
        val token = idToken()
        return withContext(Dispatchers.IO) {
            val bytes = JsonObject().apply {
                addProperty("action", action)
                addProperty("idToken", token)
                fill()
            }.toString().toByteArray(Charsets.UTF_8)

            val conn = URL(WORKER_URL).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 20000
                conn.readTimeout = 120000
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(bytes) }

                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                if (json != null && code in 200..299 && json.get("success")?.asBoolean == true) return@withContext json

                val msg = json?.get("message")?.takeIf { !it.isJsonNull }?.asString
                val outdated = json == null || msg == null || msg.contains(AppLang.t("عملیات ناشناخته", "Unknown operation"))
                throw WorkerException((msg ?: AppLang.t("پاسخ سرور: $code", "Server response: $code")) + if (outdated) WORKER_HINT else "", code)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun b64(json: String): String =
        Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    /**
     * پیش از ارسال به سرور حجم فایل را می‌سنجد (سقف: [LearningExchange.MAX_BYTES] = ۸ مگابایت)
     * تا کاربر پیام روشن بگیرد، نه خطای کلیِ سرور.
     */
    private fun checkSize(json: String) {
        val n = json.toByteArray(Charsets.UTF_8).size
        if (n > LearningExchange.MAX_BYTES) {
            val mb = LearningExchange.MAX_BYTES / (1024 * 1024)
            throw IllegalStateException(
                AppLang.t("حجم فایل یادگیری ${"%.1f".format(n / (1024.0 * 1024.0))} مگابایت است و از سقف $mb مگابایت بیشتر است. ", "The learning file is ${"%.1f".format(n / (1024.0 * 1024.0))} MB and exceeds the $mb MB limit. ") +
                    AppLang.t("برای کم‌کردن حجم، بخشی از ترجمه‌ها یا نمونه‌های این خط را پاک کنید و دوباره تلاش کنید.", "To reduce the size, delete some of this script's translations or samples and try again.")
            )
        }
    }

    /** فایل یادگیریِ دامنهٔ [scope] را با برچسب زبان [lang] می‌سازد و آپلود می‌کند. شناسهٔ فایل را برمی‌گرداند. */
    suspend fun upload(ctx: Context, scope: String, lang: String): String {
        val json = withContext(Dispatchers.Default) { LearningExchange.buildJson(ctx, scope, lang) }
        checkSize(json)
        val r = call("learning-upload") {
            addProperty("scope", scope)
            addProperty("lang", lang)
            addProperty("contentBase64", b64(json))
        }
        return r.get("fileId").asString
    }

    /** محتوای فایلِ موجود را با یادگیری فعلی (همان دامنه) جایگزین می‌کند. */
    suspend fun update(ctx: Context, f: LearningFile) {
        val json = withContext(Dispatchers.Default) { LearningExchange.buildJson(ctx, f.scope, f.lang) }
        checkSize(json)
        call("learning-update") {
            addProperty("fileId", f.id)
            addProperty("contentBase64", b64(json))
        }
    }

    /** فایل را از گیت‌هاب پاک می‌کند (سندش به‌عنوان «حذف‌شده» در Firestore می‌ماند). */
    suspend fun delete(fileId: String) {
        call("learning-delete") { addProperty("fileId", fileId) }
    }

    private fun toFile(d: DocumentSnapshot): LearningFile? {
        val status = d.getString("status") ?: return null
        return LearningFile(
            id = d.id,
            ownerUid = d.getString("ownerUid").orEmpty(),
            ownerHandle = d.getString("ownerHandle").orEmpty(),
            scope = d.getString("scope").orEmpty(),
            lang = d.getString("lang") ?: "any",
            path = d.getString("path").orEmpty(),
            version = d.getLong("version")?.toInt() ?: 1,
            sizeBytes = d.getLong("sizeBytes") ?: 0L,
            sha256 = d.getString("sha256").orEmpty(),
            translations = d.getLong("translations")?.toInt() ?: 0,
            glyphs = d.getLong("glyphs")?.toInt() ?: 0,
            status = status,
            createdAt = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
            updatedAt = d.getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
            downloads = d.getLong("downloads")?.toInt() ?: 0
        )
    }

    /** فایل‌های فعال خودِ کاربر، تازه‌ترین اول. */
    suspend fun myFiles(): List<LearningFile> {
        val uid = AuthRepository.currentUser()?.uid ?: return emptyList()
        val snap = FirebaseFirestore.getInstance().collection("learningFiles")
            .whereEqualTo("ownerUid", uid)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(100)
            .get().await()
        // فایل «در حال بررسی ادمین» هم نشان داده می‌شود تا مالک بداند چه شده
        return snap.documents.mapNotNull { toFile(it) }.filter { it.status == "active" || it.status == "flagged" }
    }

    /** گزارش یک فایل (هر کاربر برای هر فایل یک بار). true یعنی با این گزارش فایل تا بررسی ادمین پنهان شد. */
    suspend fun report(fileId: String, reason: String, note: String): Boolean {
        val r = call("learning-report") {
            addProperty("fileId", fileId)
            addProperty("reason", reason)
            addProperty("note", note)
        }
        return r.get("flagged")?.asBoolean == true
    }

    /** تصمیم ادمین: dismiss (فایل سالم است) | remove | remove_ban. */
    suspend fun adminResolve(fileId: String, decision: String, note: String) {
        call("learning-admin-resolve") {
            addProperty("fileId", fileId)
            addProperty("decision", decision)
            addProperty("note", note)
        }
    }

    suspend fun adminUnban(uid: String) {
        call("learning-admin-unban") { addProperty("targetUid", uid) }
    }

    /** گزارش‌های باز (فقط ادمین)، تازه‌ترین اول. */
    suspend fun openReports(): List<LearningReport> {
        val snap = FirebaseFirestore.getInstance().collection("learningReports")
            .whereEqualTo("status", "open")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200).get().await()
        return snap.documents.map { d ->
            LearningReport(
                id = d.id, fileId = d.getString("fileId").orEmpty(),
                fileOwnerUid = d.getString("fileOwnerUid").orEmpty(), fileOwnerHandle = d.getString("fileOwnerHandle").orEmpty(),
                scope = d.getString("scope").orEmpty(), reporterUid = d.getString("reporterUid").orEmpty(),
                reason = d.getString("reason").orEmpty(), note = d.getString("note").orEmpty(),
                createdAt = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L
            )
        }
    }

    /** یک فایل با شناسه (هر وضعیتی). */
    suspend fun file(id: String): LearningFile? =
        toFile(FirebaseFirestore.getInstance().collection("learningFiles").document(id).get().await())
            ?.takeIf { it.id.isNotEmpty() }

    /** مسدودشدگان (فقط ادمین). */
    suspend fun bans(): List<LearningBan> {
        val snap = FirebaseFirestore.getInstance().collection("learningBans").limit(200).get().await()
        return snap.documents.map {
            LearningBan(it.id, it.getString("ownerHandle").orEmpty(), it.getString("reason").orEmpty(),
                it.getTimestamp("at")?.toDate()?.time ?: 0L)
        }
    }

    /** فایل‌های فعال همهٔ کاربران (اختیاری: فقط یک خط)، تازه‌ترین اول. */
    suspend fun publicFiles(scope: String?): List<LearningFile> {
        var q: Query = FirebaseFirestore.getInstance().collection("learningFiles").whereEqualTo("status", "active")
        if (scope != null) q = q.whereEqualTo("scope", scope)
        val snap = q.orderBy("updatedAt", Query.Direction.DESCENDING).limit(100).get().await()
        return snap.documents.mapNotNull { toFile(it) }
    }

    private const val MAX_DOWNLOAD_BYTES = LearningExchange.MAX_BYTES

    /**
     * متن فایل را از گیت‌هاب می‌گیرد و هش SHA-256 آن را با هشِ ثبت‌شده در Firestore (که فقط Worker می‌نویسد) می‌سنجد.
     * اگر نخواند، فایل رد می‌شود (دستکاری یا کشِ قدیمیِ CDN).
     */
    suspend fun download(f: LearningFile): String = withContext(Dispatchers.IO) {
        // نام درست پوشه learningdatafiles است؛ پوشهٔ قدیمیِ (غلط‌املایی) learningddatafiles فقط برای فایل‌هایی که پیشتر آپلود شده‌اند پذیرفته می‌شود.
        if (!f.path.startsWith("learningdatafiles/") && !f.path.startsWith("learningddatafiles/")) {
            throw IllegalStateException(AppLang.t("مسیر فایل نامعتبر است.", "The file path isn't valid."))
        }
        // پارامتر نسخه/هش: کش قدیمیِ CDN گیت‌هاب را دور می‌زند
        val url = f.rawUrl + "?v=${f.version}-${f.sha256.take(8)}"
        val conn = URL(url).openConnection() as HttpURLConnection
        val bytes = try {
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            if (conn.responseCode != 200) throw java.io.IOException(AppLang.t("دانلود ناموفق بود (کد ${conn.responseCode}).", "Download failed (code ${conn.responseCode})."))
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_DOWNLOAD_BYTES) throw java.io.IOException(AppLang.t("فایل بزرگ‌تر از حد مجاز است.", "The file is larger than allowed."))
                }
            }
            out.toByteArray()
        } finally {
            conn.disconnect()
        }
        val hex = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (!hex.equals(f.sha256, ignoreCase = true)) {
            throw IllegalStateException(
                AppLang.t("محتوای فایل با هشِ ثبت‌شده نمی‌خواند؛ رد شد. اگر مالک تازه آن را به‌روز کرده، چند دقیقه بعد دوباره تلاش کنید.", "The file content doesn't match the recorded hash; rejected. If the owner has just updated it, try again in a few minutes.")
            )
        }
        String(bytes, Charsets.UTF_8)
    }

    /** شمارندهٔ دانلودِ یکتا (هر کاربر برای هر فایل یک بار)؛ شکستش مهم نیست. */
    suspend fun markDownloaded(f: LearningFile) {
        try {
            call("learning-downloaded") { addProperty("fileId", f.id) }
        } catch (_: Throwable) {
        }
    }
}
