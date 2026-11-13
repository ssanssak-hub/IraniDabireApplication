package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/** یک فایل آپلودشده در گیت‌هاب. */
data class UploadedFile(val fileName: String, val downloadUrl: String)

/** نتیجهٔ آپلود: mainUrl لینک مستقیم فایل دیکشنری است؛ files همهٔ فایل‌ها (صوت‌های مجزا + فایل اصلی). */
class UploadResult(
    val mainUrl: String,
    val files: List<UploadedFile>,
    val export: ExportResult,
    val language: String,
    val user: String,
    /** اندازهٔ فایل اصلی (بایت)؛ برای ثبت در Firestore. */
    val mainSize: Long
)

/**
 * آپلود دیکشنری در گیت‌هاب از راه Cloudflare Worker، در مسیر
 *   dictionaries/Languages/[نام زبانِ واژه‌های دیکشنری]/[نام کاربر]/[نام فایل]
 *   (نام زبان «Multilingual» فقط وقتی است که واژه‌ها بیش از یک زبان داشته باشند)
 * ترتیب: اول فایل‌های صوتی مجزا (اگر باشد) و آخر فایل اصلی؛ تا فایل اصلیِ دیده‌شده همیشه صدایش را داشته باشد.
 */
object GithubUploader {

    /** نام عمومی کاربر در مسیر گیت‌هاب. ایمیل هرگز نشت نمی‌کند؛ فقط بخش پیش از @ استفاده می‌شود. */
    fun publicUserName(): String {
        // آیدی اختصاصی یکتا (اگر ساخته شده) نام پوشهٔ کاربر در گیت‌هاب است
        ProfileRepository.cachedHandle().takeIf { it.isNotBlank() }?.let { return GithubConfig.safeSegment(it, "user") }
        val u = AuthRepository.currentUser()
        val n = u?.displayName?.takeIf { it.isNotBlank() } ?: u?.email?.substringBefore('@').orEmpty()
        return GithubConfig.safeSegment(n, "user")
    }

    /** مسیر پوشهٔ مقصد (برای نمایش به کاربر پیش از آپلود)؛ فقط از روی خودِ دیکشنری. */
    fun targetFolder(d: DictionaryEntity): String =
        "${GithubConfig.ROOT}/${GithubConfig.languageFolder(d)}/${publicUserName()}/"

    /** همان مسیر، ولی با زبان واقعی واژه‌ها (همان پوشه‌ای که آپلود واقعاً در آن انجام می‌شود). */
    suspend fun targetFolder(repo: DictionaryRepository, d: DictionaryEntity): String =
        "${GithubConfig.ROOT}/${GithubConfig.languageFolder(d, repo.wordsOf(d.id))}/${publicUserName()}/"

    /**
     * @param onProgress (انجام‌شده، کل، نام فایل جاری) روی نخ پس‌زمینه صدا زده می‌شود.
     */
    suspend fun upload(
        ctx: Context,
        repo: DictionaryRepository,
        d: DictionaryEntity,
        format: ExportFormat,
        audioMode: AudioMode,
        onProgress: (done: Int, total: Int, fileName: String) -> Unit = { _, _, _ -> }
    ): UploadResult = withContext(Dispatchers.IO) {
        require(format == ExportFormat.JSON || format == ExportFormat.SQLITE) { AppLang.t("فقط JSON و SQLite قابل آپلود است.", "Only JSON and SQLite can be uploaded.") }
        val allWords = repo.wordsOf(d.id)
        if (allWords.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))

        // پوشهٔ زبان از روی زبان واقعی واژه‌ها؛ فقط وقتی چند زبان در دیکشنری باشد «Multilingual»
        val language = GithubConfig.languageFolder(d, allWords)
        val user = publicUserName()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val mainName = "${GithubConfig.safeSegment(d.name, "dictionary")}_$stamp.${format.ext}"

        val outDir = File(ctx.cacheDir, "gh_upload").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() }

        // نام فایل‌های صوتی یکتا شود تا آپلود دوباره همین دیکشنری با «فایل موجود» برخورد نکند.
        val export = DictionaryExporter.exportToCache(
            ctx, repo, d, format, audioMode, outDir,
            audioNamePrefix = "${DictionaryExporter.audioPrefix(d)}_$stamp"
        )

        // files[0] فایل اصلی است؛ بقیه صدا. صدا‌ها اول آپلود می‌شوند.
        val main = export.files.first()
        val mainSize = main.length()
        val queue = export.files.drop(1).map { it to it.name } + (main to mainName)
        queue.forEach { (f, _) ->
            if (f.length() > GithubConfig.MAX_UPLOAD_FILE_BYTES) {
                throw IllegalStateException(
                    AppLang.t("فایل «${f.name}» بزرگ‌تر از ${GithubConfig.MAX_UPLOAD_FILE_BYTES / (1024 * 1024)} مگابایت است؛ ", "The file “${f.name}” is larger than ${GithubConfig.MAX_UPLOAD_FILE_BYTES / (1024 * 1024)} MB; ") +
                        AppLang.t("حالت «بدون صدا» یا «صدای مجزا» را انتخاب کنید.", "choose “No audio” or “Separate audio” mode.")
                )
            }
        }

        val uploaded = ArrayList<UploadedFile>()
        try {
            for ((i, item) in queue.withIndex()) {
                currentCoroutineContext().ensureActive()
                val (file, remoteName) = item
                onProgress(i, queue.size, remoteName)
                val url = postWithRetry(language, user, remoteName, file)
                uploaded.add(UploadedFile(remoteName, url))
            }
            onProgress(queue.size, queue.size, mainName)
        } catch (t: Throwable) {
            if (uploaded.isNotEmpty() && t !is kotlin.coroutines.cancellation.CancellationException) {
                throw IOException(AppLang.t("${t.message}\n(${uploaded.size} از ${queue.size} فایل پیش از خطا آپلود شده بود.)", "${t.message}\n(${uploaded.size} of ${queue.size} files had been uploaded before the error.)"), t)
            }
            throw t
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
        }
        GithubApi.invalidate()
        UploadResult(uploaded.last().downloadUrl, uploaded, export, language, user, mainSize)
    }

    /** توکن ورود Firebase برای احراز هویت آپلود در Worker؛ اگر گرفته نشد null (Worker خودش تصمیم می‌گیرد). */
    private suspend fun idTokenOrNull(): String? =
        try {
            AuthRepository.currentUser()?.getIdToken(false)?.await()?.token
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** یک بار تلاش مجدد فقط برای خطای شبکه (نه برای خطاهایی که خود سرور اعلام کرده). */
    private suspend fun postWithRetry(language: String, user: String, fileName: String, file: File): String {
        var last: IOException? = null
        repeat(2) { attempt ->
            try {
                return post(language, user, fileName, file, idTokenOrNull())
            } catch (e: ServerRejected) {
                throw e
            } catch (e: IOException) {
                last = e
                if (attempt == 0) delay(1500)
            }
        }
        throw last ?: IOException(AppLang.t("آپلود ناموفق بود.", "The upload failed."))
    }

    /** خطایی که سرور (Worker/گیت‌هاب) صریحاً اعلام کرده؛ تلاش دوباره فایده ندارد. */
    private class ServerRejected(msg: String) : IOException(msg)

    private fun post(language: String, user: String, fileName: String, file: File, idToken: String?): String {
        val body = JsonObject().apply {
            if (idToken != null) addProperty("idToken", idToken)
            addProperty("languageName", language)
            addProperty("userName", user)
            addProperty("fileName", fileName)
            addProperty("fileContentBase64", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
        }.toString().toByteArray(Charsets.UTF_8)

        val conn = URL(GithubConfig.WORKER_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 120000
            conn.setFixedLengthStreamingMode(body.size)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body) }

            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()

            if (json != null && code in 200..299 && json.get("success")?.asBoolean == true) {
                return json.get("downloadUrl")?.takeIf { !it.isJsonNull }?.asString
                    ?: throw ServerRejected(AppLang.t("سرور لینک فایل را برنگرداند.", "The server didn't return the file link."))
            }
            throw ServerRejected(explain(code, json))
        } finally {
            conn.disconnect()
        }
    }

    private fun explain(code: Int, json: JsonObject?): String {
        val msg = json?.get("message")?.takeIf { !it.isJsonNull }?.asString
            ?: json?.get("error")?.takeIf { !it.isJsonNull }?.asString
        return when {
            // گیت‌هاب برای فایل موجود بدون sha همین پیام را می‌دهد.
            msg != null && msg.contains("sha", ignoreCase = true) -> AppLang.t("فایلی با همین نام در گیت‌هاب وجود دارد.", "A file with the same name exists on GitHub.")
            msg != null && msg.contains("rate limit", ignoreCase = true) -> AppLang.t("محدودیت درخواست گیت‌هاب؛ کمی بعد تلاش کنید.", "GitHub rate limit; try again a little later.")
            msg != null -> AppLang.t("خطای سرور: $msg", "Server error: $msg")
            else -> AppLang.t("پاسخ سرور: $code", "Server response: $code")
        }
    }
}
