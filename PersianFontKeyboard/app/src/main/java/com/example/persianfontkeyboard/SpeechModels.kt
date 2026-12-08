package com.example.persianfontkeyboard

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * فهرست مدل‌های تشخیص گفتار، نصب و حذفشان، و دانلود قابل‌ازسرگیری.
 *
 * مدل‌ها همراه برنامه نیستند و بار اول دانلود می‌شوند. هر مدل چند نشانی دارد که به‌ترتیب امتحان می‌شود:
 * نخست Releaseهای همین مخزن (برچسب «sperch-models»، برای کاربرانی که منبع‌های خارجی برایشان بسته است)،
 * سپس منبع‌های اصلی. اگر هیچ‌کدام کار نکرد، کاربر می‌تواند فایل مدل را دستی انتخاب کند (importModel).
 *
 * علاوه بر مدل‌های داخلی ([builtIn])، همهٔ نسخه‌های منتشرشدهٔ Vosk و Whisper (whisper.cpp) از فهرست آنلاین
 * در [SpeechCatalog] می‌آیند و در [all] قرار می‌گیرند؛ بنابراین همهٔ بخش‌های برنامه (زیرنویس، ترجمهٔ زنده،
 * موتور تبدیل صدا به متن) همان فهرست را می‌بینند.
 */
object SpeechModels {

    enum class Engine { VOSK, WHISPER }

    data class Model(
        val id: String,
        val engine: Engine,
        val title: String,
        val note: String,
        val fileName: String,
        val sizeMb: Int,
        val urls: List<String>,
        /** کد زبان گفتار (fa، en، de…)؛ خالی = چندزبانه یا نامشخص */
        val lang: String = "",
        /** حداقل رم موردنیاز (مگابایت)؛ صفر = نامشخص/بی‌محدودیت */
        val minRamMb: Int = 0,
        /** ABIهای پشتیبانی‌شده؛ null = همه */
        val abis: List<String>? = null,
        /** مدل جایگزین سبک‌تر وقتی این مدل روی دستگاه اجرا نشود */
        val fallbackId: String? = null,
        val version: String = "",
        /** خانواده برای مقایسهٔ نسخه‌ها، مثل «vosk:fa:small» */
        val family: String = "",
        val builtIn: Boolean = true,
        val obsolete: Boolean = false
    )

    private const val RELEASE = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/releases/download/speech-models/"
    private const val HF = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"
    private const val HF_MIRROR = "https://hf-mirror.com/ggerganov/whisper.cpp/resolve/main/"
    private const val VOSK_SITE = "https://alphacephei.com/vosk/models/"

    private fun whisper(
        id: String, title: String, note: String, file: String, mb: Int,
        family: String, fallback: String? = null, minRam: Int = 0
    ) = Model(
        id, Engine.WHISPER, title, note, file, mb, listOf(RELEASE + file, HF_MIRROR + file, HF + file),
        minRamMb = minRam, fallbackId = fallback, family = family
    )

    private fun vosk(id: String, title: String, note: String, file: String, mb: Int, lang: String, version: String) =
        Model(
            id, Engine.VOSK, title, note, file, mb, listOf(RELEASE + file, VOSK_SITE + file),
            lang = lang, version = version, family = "vosk:${if (lang == "en") "en-us" else lang}:small"
        )

    /** مدل‌های پیشنهادی و داخلی (همیشه هستند، حتی بدون اینترنت). */
    val builtIn: List<Model> = listOf(
        vosk(
            "vosk-fa-small", AppLang.t("Vosk فارسی (کوچک)", "Vosk Persian (small)"),
            AppLang.t("سبک و سریع؛ دقت متوسط، بدون نقطه‌گذاری", "Light and fast; medium accuracy, no punctuation"),
            "vosk-model-small-fa-0.42.zip", 53, "fa", "0.42"
        ),
        vosk(
            "vosk-en-small", AppLang.t("Vosk انگلیسی (کوچک)", "Vosk English (small)"),
            AppLang.t("سبک و سریع برای گفتار انگلیسی", "Light and fast for English speech"),
            "vosk-model-small-en-us-0.15.zip", 40, "en", "0.15"
        ),
        whisper(
            "whisper-tiny", AppLang.t("Whisper tiny (چندزبانه)", "Whisper tiny (multilingual)"),
            AppLang.t("بسیار سریع؛ برای فارسی دقت پایین است", "Very fast; low accuracy for Persian"),
            "ggml-tiny-q5_1.bin", 32, "whisper:tiny"
        ),
        whisper(
            "whisper-base", AppLang.t("Whisper base (چندزبانه)", "Whisper base (multilingual)"),
            AppLang.t("سریع؛ برای فارسی دقت متوسط", "Fast; medium accuracy for Persian"),
            "ggml-base-q5_1.bin", 60, "whisper:base", fallback = "whisper-tiny"
        ),
        whisper(
            "whisper-small", AppLang.t("Whisper small (چندزبانه)", "Whisper small (multilingual)"),
            AppLang.t("تعادل خوب؛ پیشنهادی برای فارسی روی گوشی معمولی", "Good balance; recommended for Persian on an ordinary phone"),
            "ggml-small-q5_1.bin", 190, "whisper:small", fallback = "whisper-base"
        ),
        whisper(
            "whisper-turbo", AppLang.t("Whisper large-v3-turbo (چندزبانه)", "Whisper large-v3-turbo (multilingual)"),
            AppLang.t("بهترین دقت؛ سنگین و کند (دست‌کم ۶ گیگابایت رم)", "Best accuracy; heavy and slow (at least 6 GB of RAM)"),
            "ggml-large-v3-turbo-q5_0.bin", 574, "whisper:large-v3-turbo", fallback = "whisper-small", minRam = 6000
        )
    )

    @Volatile private var extras: List<Model> = emptyList()
    @Volatile private var appCtx: Context? = null

    /** همهٔ مدل‌ها: داخلی + نسخه‌های آنلاین (بدون تکراری). */
    val all: List<Model>
        get() {
            val e = extras
            if (e.isEmpty()) return builtIn
            val files = builtIn.map { it.fileName }.toSet()
            return builtIn + e.filter { it.fileName !in files }
        }

    /** از StudioApp.onCreate صدا زده می‌شود؛ فهرست ذخیره‌شدهٔ آنلاین را بدون اینترنت می‌خواند. */
    fun attach(context: Context) {
        appCtx = context.applicationContext
        extras = try {
            SpeechCatalog.loadCached(context.applicationContext)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun setExtras(list: List<Model>) {
        extras = list
    }

    fun byId(id: String?): Model? = all.firstOrNull { it.id == id }
    fun forEngine(engine: Engine): List<Model> = all.filter { it.engine == engine }

    /**
     * زبان گفتار مدل (کد متناسب با موتور ترجمه). برای مدل‌های قدیمی بدون فیلد زبان،
     * همان حدس قبلی (نشانهٔ «-fa» در نام = فارسی، وگرنه انگلیسی) استفاده می‌شود. Whisper چندزبانه = «».
     */
    fun langOf(model: Model): String {
        if (model.lang.isNotBlank()) return model.lang
        return if (model.engine == Engine.VOSK) (if (model.id.contains("-fa")) "fa" else "en") else ""
    }

    fun root(context: Context): File = File(context.filesDir, "speech_models").apply { mkdirs() }

    /** برای Vosk: پوشهٔ مدل؛ برای Whisper: فایل .bin */
    fun target(context: Context, model: Model): File =
        if (model.engine == Engine.VOSK) File(root(context), model.id) else File(root(context), model.fileName)

    fun isInstalled(context: Context, model: Model): Boolean {
        val t = target(context, model)
        return if (model.engine == Engine.VOSK) File(t, "am").isDirectory else t.isFile && t.length() > 1_000_000
    }

    fun delete(context: Context, model: Model) {
        val t = target(context, model)
        if (t.isDirectory) t.deleteRecursively() else t.delete()
        File(root(context), model.fileName + ".part").delete()
    }

    /** اندازهٔ بخش دانلودشدهٔ ناتمام (برای نمایش «ادامهی دانلود»). */
    fun partialBytes(context: Context, model: Model): Long =
        File(root(context), model.fileName + ".part").let { if (it.isFile) it.length() else 0L }

    // ---------------------------------------------------------------------------------
    // دانلود
    // ---------------------------------------------------------------------------------

    private class HttpFailure(message: String, val retryNext: Boolean = true) : IOException(message)

    /**
     * مدل را دانلود و نصب می‌کند. خروجی: null در صورت موفقیت، وگرنه پیام خطا.
     * با لغو، بخش دانلودشده برای ازسرگیری می‌ماند.
     */
    fun download(
        context: Context,
        model: Model,
        onProgress: (done: Long, total: Long) -> Unit,
        cancelled: () -> Boolean
    ): String? {
        // فضای خالی: Vosk گذاشته‌شدهٔ zip + محتوای بازشده را هم‌زمان نیاز دارد
        val need = (model.sizeMb.toLong() * (if (model.engine == Engine.VOSK) 3L else 1L) + 50L) * 1_048_576L
        val free = root(context).usableSpace
        if (free > 0 && free < need) {
            val mb = need / 1_048_576L
            return AppLang.t("فضای خالی کافی نیست؛ حدود $mb مگابایت لازم است.", "Not enough free space; about $mb MB is needed.")
        }
        val part = File(root(context), model.fileName + ".part")
        var lastError = AppLang.t("دانلود ناموفق بود", "Download failed")
        for (url in model.urls) {
            if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            try {
                downloadFrom(url, part, onProgress, cancelled)
                return install(context, model, part)
            } catch (e: HttpFailure) {
                lastError = e.message ?: lastError
            } catch (e: IOException) {
                lastError = e.message ?: lastError
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            }
        }
        return AppLang.t("$lastError\nاگر اینترنت شما به این منبع‌ها دسترسی ندارد، فایل مدل را دستی دانلود کنید و با «انتخاب فایل مدل» وارد کنید.", "$lastError\nIf your internet can't reach these sources, download the model file manually and import it with “Choose model file”.")
    }

    private fun open(url: String, offset: Long): HttpURLConnection {
        var current = url
        for (hop in 0 until 6) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) DabireIrani")
            if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
            val code = conn.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: throw HttpFailure(AppLang.t("تغییر مسیر نامعتبر", "Invalid redirect"))
                conn.disconnect()
                current = URL(URL(current), loc).toString()
                if (!current.startsWith("https://")) throw HttpFailure(AppLang.t("پیوند ناامن", "Unsafe link"))
                continue
            }
            return conn
        }
        throw HttpFailure(AppLang.t("تغییر مسیر بیش از حد", "Too many redirects"))
    }

    internal fun downloadFrom(
        url: String,
        part: File,
        onProgress: (Long, Long) -> Unit,
        cancelled: () -> Boolean
    ) {
        var offset = if (part.isFile) part.length() else 0L
        var conn = open(url, offset)
        var code = conn.responseCode
        if (code == 416) {            // بخش ناتمام با سرور نمی‌خواهد؛ از اول
            conn.disconnect()
            part.delete()
            offset = 0
            conn = open(url, 0)
            code = conn.responseCode
        }
        if (code != 200 && code != 206) {
            conn.disconnect()
            throw HttpFailure(AppLang.t("پاسخ سرور $code", "Server response $code"))
        }
        val append = code == 206 && offset > 0
        if (!append) offset = 0
        val total: Long = run {
            val range = conn.getHeaderField("Content-Range")
            val fromRange = range?.substringAfter('/', "")?.toLongOrNull()
            fromRange ?: (conn.contentLengthLong.takeIf { it > 0 }?.let { it + offset } ?: -1L)
        }

        var done = offset
        var lastReport = 0L
        try {
            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) throw IOException(AppLang.t("لغو شد", "Canceled"))
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 300) {
                            lastReport = now
                            onProgress(done, total)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        onProgress(done, total)
        if (total > 0 && done != total) throw IOException(AppLang.t("دانلود ناقص ماند؛ دوباره امتحان کنید (ادامه می‌یابد)", "The download stayed incomplete; try again (it resumes)"))
    }

    // ---------------------------------------------------------------------------------
    // نصب (اعتبارسنجی + بازکردن zip)
    // ---------------------------------------------------------------------------------

    /** فایل کامل‌شده را بررسی و در جای نهایی نصب می‌کند. null = موفق، وگرنه پیام خطا. */
    fun install(context: Context, model: Model, file: File): String? {
        return try {
            if (!file.isFile || file.length() < 1_000_000) {
                file.delete()
                return AppLang.t("فایل دانلودشده خراب یا ناقص است", "The downloaded file is corrupt or incomplete")
            }
            val head = ByteArray(4)
            RandomAccessFile(file, "r").use { it.readFully(head) }
            if (model.engine == Engine.WHISPER) {
                // نشانهٔ فایل‌های ggml: «lmgg»
                if (String(head, Charsets.ISO_8859_1) != "lmgg") {
                    file.delete()
                    return AppLang.t("این فایل مدل Whisper (ggml) نیست", "This isn't a Whisper (ggml) model file")
                }
                val dest = target(context, model)
                dest.delete()
                if (!file.renameTo(dest)) {
                    file.copyTo(dest, overwrite = true)
                    file.delete()
                }
            } else {
                if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
                    file.delete()
                    return AppLang.t("این فایل zip مدل Vosk نیست", "This isn't a Vosk model zip file")
                }
                unzipVosk(file, target(context, model))
                file.delete()
            }
            null
        } catch (e: Exception) {
            AppLang.t("نصب مدل ناموفق بود: ${e.message}", "Installing the model failed: ${e.message}")
        }
    }

    private fun findModelRoot(dir: File, depth: Int = 0): File? {
        if (File(dir, "am").isDirectory) return dir
        if (depth >= 2) return null
        dir.listFiles()?.filter { it.isDirectory }?.forEach { child ->
            findModelRoot(child, depth + 1)?.let { return it }
        }
        return null
    }

    internal fun unzipVosk(zip: File, dest: File) {
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        val base = tmp.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(FileInputStream(zip))).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val out = File(tmp, entry.name)
                if (!out.canonicalPath.startsWith(base)) throw IOException(AppLang.t("مسیر نامعتبر در فایل zip", "Invalid path in the zip file"))
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zin.copyTo(it) }
                }
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
        val root = findModelRoot(tmp) ?: run {
            tmp.deleteRecursively()
            throw IOException(AppLang.t("ساختار مدل Vosk نامعتبر است", "The Vosk model structure is invalid"))
        }
        dest.deleteRecursively()
        if (!root.renameTo(dest)) {
            root.copyRecursively(dest, overwrite = true)
        }
        tmp.deleteRecursively()
    }

    /** وارد کردن دستی فایل مدل (از حافظه یا دانلود جداگانه). */
    fun importModel(context: Context, model: Model, input: InputStream): String? {
        val part = File(root(context), model.fileName + ".part")
        return try {
            FileOutputStream(part).use { input.copyTo(it) }
            install(context, model, part)
        } catch (e: Exception) {
            part.delete()
            AppLang.t("وارد کردن مدل ناموفق بود: ${e.message}", "Importing the model failed: ${e.message}")
        }
    }
}
