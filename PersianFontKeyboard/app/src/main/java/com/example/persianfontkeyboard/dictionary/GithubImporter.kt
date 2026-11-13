package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import com.example.persianfontkeyboard.AppLang

/** نتیجهٔ دریافت از گیت‌هاب: پیش‌نمایش ورود + تعداد صدا‌های مجزای دریافت‌شده/نشده. */
class GithubImportResult(val preview: ImportPreview, val audioFound: Int, val audioMissing: Int)

/**
 * دریافت دیکشنری از لینک مستقیم گیت‌هاب (یا فایلی که کاربر در مرورگر پوشه‌ها انتخاب کرده) و ساخت پیش‌نمایش ورود.
 * اگر فایل «صدای مجزا» دارد (فیلد audioFile)، فایل‌های صوتی از همان پوشه دانلود و همراه واژه‌ها ذخیره می‌شوند.
 * ورود نهایی را همان `repo.applyImport` انجام می‌دهد.
 */
object GithubImporter {
    private const val AUDIO_PARALLEL = 4

    suspend fun fetchPreview(
        ctx: Context,
        repo: DictionaryRepository,
        link: String,
        onStatus: (String) -> Unit = {}
    ): GithubImportResult = withContext(Dispatchers.IO) {
        val url = GithubLinks.normalize(link) ?: throw IllegalArgumentException(AppLang.t("لینک گیت‌هاب معتبر نیست.", "The GitHub link isn't valid."))
        val id = "gh_" + Integer.toHexString(url.hashCode())
        Downloader.clearPartial(ctx, id) // فایل نیمه‌کاره‌ای از نسخهٔ قدیمی لینک ادامه داده نشود
        val audioDir = File(ctx.cacheDir, "gh_audio_$id")
        var downloaded: File? = null
        try {
            onStatus(AppLang.t("در حال دریافت فایل…", "Receiving the file…"))
            val file = Downloader.download(ctx, id, url, 0L) { done, total ->
                if (total > 0) onStatus(AppLang.t("در حال دریافت فایل… ${done * 100 / total}٪", "Receiving the file… ${done * 100 / total}%"))
            }
            downloaded = file

            val dictFile = readDictFile(ctx, file)
            val wanted = dictFile.words.orEmpty()
                .filter { it.audioData.isNullOrBlank() }
                .mapNotNull { it.audioFile?.trim()?.takeIf { n -> isSafeName(n) } }
                .distinct()

            var found: Map<String, File> = emptyMap()
            if (wanted.isNotEmpty()) {
                audioDir.deleteRecursively()
                audioDir.mkdirs()
                found = fetchAudio(url.substringBeforeLast('/') + "/", wanted, audioDir, onStatus)
            }

            onStatus(AppLang.t("در حال آماده‌سازی پیش‌نمایش…", "Preparing the preview…"))
            val fallback = Uri.decode(url.substringAfterLast('/')).substringBeforeLast('.').ifBlank { AppLang.t("دیکشنری گیت‌هاب", "GitHub dictionary") }
            val preview = repo.buildPreview(dictFile, fallback) { w -> w.audioFile?.trim()?.let { found[it] } }
            GithubImportResult(preview, found.size, wanted.size - found.size)
        } finally {
            downloaded?.delete()
            audioDir.deleteRecursively()
        }
    }

    private fun readDictFile(ctx: Context, file: File): DictFile = try {
        val uri = Uri.fromFile(file)
        if (DictionarySqlite.looksLikeSqlite(ctx, uri)) DictionarySqlite.read(ctx, uri)
        else DictionaryJson.parse(file.readText(Charsets.UTF_8))
    } catch (e: Exception) {
        throw IllegalArgumentException(AppLang.t("فایل دیکشنری معتبر نیست (JSON، CSV یا SQLite).", "The dictionary file isn't valid (JSON, CSV or SQLite)."))
    }

    /** نام فایل صوتی از داخل فایل غیرقابل‌اعتماد می‌آید؛ هر نامی که بتواند از پوشه خارج شود رد می‌شود. */
    private fun isSafeName(n: String): Boolean =
        n.isNotEmpty() && n.length <= 120 && n.none { it == '/' || it == '\\' || it == '?' || it == '#' } && n != ".." && n != "."

    /** صدا‌ها را موازی (حداکثر ۴ تا) دانلود می‌کند؛ فایلی که نیامد یا بزرگ‌تر از سقف بود نادیده گرفته می‌شود. */
    private suspend fun fetchAudio(
        baseDir: String, names: List<String>, dir: File, onStatus: (String) -> Unit
    ): Map<String, File> = coroutineScope {
        val sem = Semaphore(AUDIO_PARALLEL)
        var done = 0
        names.mapIndexed { i, name ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val f = downloadOne(baseDir + Uri.encode(name), File(dir, "a$i.${name.substringAfterLast('.', "m4a").take(5)}"))
                    synchronized(this@coroutineScope) { done++; onStatus(AppLang.t("در حال دریافت صدا‌ها… $done از ${names.size}", "Receiving audio… $done of ${names.size}")) }
                    if (f != null) name to f else null
                }
            }
        }.awaitAll().filterNotNull().toMap()
    }

    private fun downloadOne(url: String, dst: File): File? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            if (conn.responseCode != 200) return null
            if (conn.contentLengthLong > AudioStore.MAX_LOCAL_BYTES) return null
            var total = 0L
            conn.inputStream.use { ins ->
                dst.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > AudioStore.MAX_LOCAL_BYTES) throw IOException("big")
                        out.write(buf, 0, n)
                    }
                }
            }
            dst
        } catch (e: IOException) {
            dst.delete()
            null
        } finally {
            conn.disconnect()
        }
    }
}
