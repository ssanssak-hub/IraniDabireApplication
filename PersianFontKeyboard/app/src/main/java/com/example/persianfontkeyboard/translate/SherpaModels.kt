package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * مدل‌های sherpa-onnx (نصب‌شده در پوشهٔ جداگانه، نه در [SpeechModels]).
 * عمداً جدا از فهرست اصلی مدل‌ها نگه داشته شده‌اند تا بخش «استخراج زیرنویس فایل» که فقط Vosk و Whisper را
 * می‌شناسد مدلی را با موتور اشتباه باز نکند. فقط «ترجمهٔ زنده» از آن‌ها استفاده می‌کند.
 */
object SherpaModels {

    /** یک مدل قابل نصب: یا یک آرشیو (tar.bz2/zip) یا یک مخزن Hugging Face. */
    class Entry(
        val id: String,
        val title: String,
        val lang: String,
        val sizeBytes: Long,
        val archiveUrl: String?,
        val hfRepo: String?
    )

    const val BRIDGE = "com.example.persianfontkeyboard.translate.SherpaAsrBridge"

    /** آیا کتابخانهٔ sherpa-onnx و پل اتصال در این بیلد هستند؟ */
    fun runtimeAvailable(): Boolean = try {
        Class.forName(BRIDGE)
        Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
        true
    } catch (_: Throwable) {
        false
    }

    private fun root(ctx: Context): File = File(SpeechModels.root(ctx), "sherpa").apply { mkdirs() }
    fun dirOf(ctx: Context, id: String): File = File(root(ctx), safe(id))
    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

    fun isInstalled(ctx: Context, e: Entry): Boolean = File(dirOf(ctx, e.id), ".ok").isFile

    fun installed(ctx: Context): List<Entry> {
        val dirs = root(ctx).listFiles()?.filter { it.isDirectory && File(it, ".ok").isFile } ?: return emptyList()
        val out = ArrayList<Entry>()
        for (d in dirs) {
            try {
                val j = JSONObject(File(d, "entry.json").readText())
                out.add(Entry(j.getString("id"), j.optString("title", d.name), j.optString("lang"), j.optLong("size"), null, null))
            } catch (_: Exception) {
                out.add(Entry(d.name, d.name, "", 0L, null, null))
            }
        }
        return out.sortedBy { it.title }
    }

    fun delete(ctx: Context, e: Entry) {
        dirOf(ctx, e.id).deleteRecursively()
        SherpaCrashGuard.clear(ctx, e.id)
    }

    /** تشخیص‌گر زنده برای یک مدل نصب‌شده. */
    fun createRecognizer(ctx: Context, e: Entry, language: String, threads: Int, maxChars: Int): LiveRecognizer {
        val cls = try {
            Class.forName(BRIDGE)
        } catch (_: Throwable) {
            throw IllegalStateException(
                AppLang.t(
                    "موتور sherpa-onnx در این نسخهٔ برنامه نیست (بیلد بدون withSherpa یا دانلود ناموفق).",
                    "The sherpa-onnx engine isn't in this build (built without withSherpa or the download failed)."
                )
            )
        }
        val lang = e.lang.ifBlank { language }
        // محافظ کرش: اگر دفعهٔ قبل بارگذاری همین مدل برنامه را کشته بود، دوباره امتحان نمی‌کنیم
        SherpaCrashGuard.begin(ctx, e.id)?.let { throw IllegalStateException(it) }
        try {
            val m = cls.getMethod(
                "create", String::class.java, String::class.java,
                Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType
            )
            val rec = m.invoke(null, dirOf(ctx, e.id).absolutePath, lang.ifBlank { "auto" }, threads, lang == "fa", maxChars) as LiveRecognizer
            // پس از نخستین رمزگشایی بی‌مشکل (یا بستن عادی) نشانهٔ «در حال بارگذاری» پاک می‌شود
            val done = { SherpaCrashGuard.end(ctx, e.id) }
            (rec as? SherpaAsrBridge)?.onDecoded = done
            (rec as? SherpaOnlineAsrBridge)?.onDecoded = done
            return rec
        } catch (ex: java.lang.reflect.InvocationTargetException) {
            // خطای جاوایی یعنی برنامه نمرده است؛ نشانه را پاک کن تا مدل بی‌جهت مسدود نشود
            SherpaCrashGuard.end(ctx, e.id)
            throw IllegalStateException(ex.targetException?.message ?: ex.targetException?.javaClass?.simpleName ?: "sherpa", ex.targetException)
        } catch (ex: Throwable) {
            SherpaCrashGuard.end(ctx, e.id)
            throw ex
        }
    }

    // ─────────── فهرست آخرین نسخه‌ها از GitHub و Hugging Face (تماس شبکه‌ای؛ روی نخ پس‌زمینه صدا بزنید) ───────────

    private val knownLangs = setOf("fa", "en", "zh", "ja", "ko", "de", "fr", "es", "ru", "ar", "tr", "it", "pt", "vi", "th", "id", "hi", "uk", "pl", "nl")

    fun guessLang(name: String): String {
        val low = name.lowercase()
        if (low.contains("persian") || low.contains("farsi")) return "fa"
        return low.split('-', '_', '.', '/').firstOrNull { it in knownLangs } ?: ""
    }

    /** مدل‌های ASR رسمی پروژهٔ k2-fsa/sherpa-onnx (انتشار asr-models). */
    fun githubEntries(): List<Entry> =
        AsrModelSources.githubTagAssets("k2-fsa", "sherpa-onnx", "asr-models")
            .filter { it.name.endsWith(".tar.bz2") }
            .map {
                val n = it.name.removeSuffix(".tar.bz2")
                Entry(n, n, guessLang(n), it.sizeBytes, it.url, null)
            }

    /** جست‌وجو در Hugging Face (تازه‌ترین‌ها اول). */
    fun hfEntries(query: String, author: String? = null): List<Entry> =
        AsrModelSources.hfSearch(query, author, 40).map {
            Entry("hf-" + it.id.replace("/", "__"), it.id, guessLang(it.id), 0L, null, it.id)
        }

    private fun getJson(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "PersianFontKeyboard")
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** فایل‌های یک مخزن Hugging Face (بازگشتی)، بدون نمونه‌های صوتی/مستندات، و با اولویت int8 به fp32. */
    private fun hfFiles(repo: String): List<RemoteRepoFile> {
        val arr = JSONArray(getJson("https://huggingface.co/api/models/$repo/tree/main?recursive=true"))
        val all = ArrayList<RemoteRepoFile>()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            if (f.optString("type") != "file") continue
            val p = f.optString("path")
            if (!wanted(p)) continue
            all.add(RemoteRepoFile(p, f.optLong("size"), "https://huggingface.co/$repo/resolve/main/$p"))
        }
        val names = all.map { it.path }.toSet()
        return all.filter { f ->
            !(f.path.endsWith(".onnx") && !f.path.endsWith(".int8.onnx") && names.contains(f.path.removeSuffix(".onnx") + ".int8.onnx"))
        }
    }

    private fun wanted(path: String): Boolean {
        val p = path.lowercase()
        if (p.startsWith(".") || p.contains("/.")) return false
        if (p.startsWith("test_wavs") || p.contains("/test_wavs/")) return false
        val skip = listOf(".md", ".wav", ".py", ".sh", ".png", ".jpg", ".mp3", ".gitattributes")
        return skip.none { p.endsWith(it) }
    }

    // ─────────── نصب ───────────

    /** دانلود و نصب. خروجی: null در صورت موفقیت، وگرنه پیام خطا. دانلود قابل ازسرگیری است. */
    fun install(ctx: Context, e: Entry, onProgress: (done: Long, total: Long) -> Unit, cancelled: () -> Boolean): String? {
        val dest = dirOf(ctx, e.id)
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        return try {
            val files = if (e.hfRepo != null) hfFiles(e.hfRepo) else emptyList()
            val need = (if (e.hfRepo != null) files.sumOf { it.sizeBytes } else e.sizeBytes * 3L) + 50L * 1_048_576L
            val free = root(ctx).usableSpace
            if (free in 1 until need) {
                return AppLang.t("فضای خالی کافی نیست؛ حدود ${need / 1_048_576L} مگابایت لازم است.", "Not enough free space; about ${need / 1_048_576L} MB is needed.")
            }
            if (e.archiveUrl != null) {
                val part = File(root(ctx), safe(e.id) + ".part")
                SpeechModels.downloadFrom(e.archiveUrl, part, onProgress, cancelled)
                tmp.deleteRecursively()
                tmp.mkdirs()
                extract(part, tmp)
                part.delete()
            } else {
                tmp.mkdirs()
                val total = files.sumOf { it.sizeBytes }
                var base = 0L
                for (f in files) {
                    val out = File(tmp, f.path)
                    out.parentFile?.mkdirs()
                    if (!(out.isFile && out.length() == f.sizeBytes)) {
                        val part = File(out.parentFile, out.name + ".part")
                        SpeechModels.downloadFrom(f.url, part, { d, _ -> onProgress(base + d, total) }, cancelled)
                        out.delete()
                        if (!part.renameTo(out)) throw IOException("rename failed")
                    }
                    base += f.sizeBytes
                }
            }
            pruneFp32(tmp)
            if (e.lang.isBlank() && e.hfRepo == null && e.archiveUrl == null) throw IOException("empty entry")
            File(tmp, "entry.json").writeText(
                JSONObject().put("id", e.id).put("title", e.title).put("lang", e.lang).put("size", e.sizeBytes).toString()
            )
            File(tmp, ".ok").writeText("1")
            dest.deleteRecursively()
            if (!tmp.renameTo(dest)) {
                tmp.copyRecursively(dest, overwrite = true)
                tmp.deleteRecursively()
            }
            SherpaCrashGuard.clear(ctx, e.id)
            null
        } catch (ex: Exception) {
            if (e.archiveUrl != null) tmp.deleteRecursively()
            if (cancelled()) AppLang.t("لغو شد", "Canceled")
            else AppLang.t("نصب مدل ناموفق بود: ${ex.message}", "Installing the model failed: ${ex.message}")
        }
    }

    /** اگر هم‌زمان X.int8.onnx و X.onnx هست، نسخهٔ سنگین‌تر پاک می‌شود (حجم کمتر). */
    private fun pruneFp32(dir: File) {
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".int8.onnx") }.forEach {
            File(it.parentFile, it.name.removeSuffix(".int8.onnx") + ".onnx").delete()
        }
    }

    private fun extract(archive: File, out: File) {
        val base = out.canonicalPath + File.separator
        val input = BufferedInputStream(FileInputStream(archive))
        input.mark(4)
        val head = ByteArray(3)
        val n = input.read(head)
        input.reset()
        if (n >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
            ZipInputStream(input).use { z ->
                var en = z.nextEntry
                while (en != null) {
                    val f = File(out, en.name)
                    if (!f.canonicalPath.startsWith(base)) throw IOException("invalid path")
                    if (en.isDirectory) f.mkdirs() else if (wanted(en.name)) {
                        f.parentFile?.mkdirs()
                        FileOutputStream(f).use { z.copyTo(it) }
                    }
                    z.closeEntry()
                    en = z.nextEntry
                }
            }
            return
        }
        val stream: InputStream = when {
            n >= 3 && head[0] == 'B'.code.toByte() && head[1] == 'Z'.code.toByte() -> BZip2CompressorInputStream(input)
            n >= 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() -> GZIPInputStream(input)
            else -> input
        }
        TarArchiveInputStream(stream).use { tar ->
            var en = tar.nextTarEntry
            while (en != null) {
                val f = File(out, en.name)
                if (!f.canonicalPath.startsWith(base)) throw IOException("invalid path")
                if (en.isDirectory) {
                    f.mkdirs()
                } else if (en.isFile && wanted(en.name)) {
                    f.parentFile?.mkdirs()
                    FileOutputStream(f).use { tar.copyTo(it) }
                }
                en = tar.nextTarEntry
            }
        }
    }
}
