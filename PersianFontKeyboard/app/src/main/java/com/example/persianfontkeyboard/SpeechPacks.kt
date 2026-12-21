package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.translate.SherpaCrashGuard
import com.example.persianfontkeyboard.translate.SherpaModels
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

/**
 * «بسته‌های موتور گفتار»: فایل‌هایی که کاربر دستی اضافه می‌کند، از اینترنت دانلود می‌کند، یا خودش
 * هنگام ساخت برنامه در پوشهٔ assets/speech_packs می‌گذارد.
 *
 * نوع فایل از روی «محتوا» تشخیص داده می‌شود نه پسوند، پس gz، zip و فایل خام همه کار می‌کنند:
 *  • gz (حتی تودرتو) باز می‌شود؛
 *  • نشانهٔ ggml («lmgg») ← مدل Whisper؛
 *  • zip دارای پوشهٔ am ← مدل Vosk؛ zip با یک فایل تکی باز و دوباره بررسی می‌شود؛
 *  • هر چیز دیگر نگه داشته می‌شود ولی «ناشناخته» علامت می‌خورد و در تشخیص گفتار به کار نمی‌رود (کرش نمی‌کند).
 *
 * پوشهٔ assets/speech_packs اگر خالی باشد یا اصلاً نباشد هیچ مشکلی پیش نمی‌آید.
 */
object SpeechPacks {

    /** فایل انگلیسی–فارسی موتور گفتار. */
    const val EN_FA_URL = "https://github.com/ssanssak-hub/DabireIrani/releases/download/Speech_to_text/en-fa.tzf.gz"

    /** فایل کمکی تشخیص سکوت (Silero VAD) که tinyasr برای کار کردن لازم دارد. */
    const val SILERO_URL = "https://github.com/snakers4/silero-vad/raw/master/src/silero_vad/data/silero_vad.onnx"

    /** پوشهٔ داخل برنامه (src/main/assets/speech_packs). */
    const val ASSET_DIR = "speech_packs"

    /** SHERPA: مدل‌های sherpa-onnx (Shenava، Moonshine، SenseVoice، Parakeet و …) که از «مدل‌های گفتاری بیشتر» نصب شده‌اند. */
    enum class Kind { WHISPER, VOSK, TINYASR, VAD, UNKNOWN, SHERPA }
    enum class Origin { BUILTIN, DOWNLOADED, IMPORTED, BUNDLED }

    /** یک موتور قابل‌انتخاب (مدل‌های داخلی برنامه یا فایل‌های کاربر). */
    class Engine(
        val id: String,
        val title: String,
        val kind: Kind,
        val origin: Origin,
        val path: String,
        val langs: List<String>,
        val sizeBytes: Long,
        val note: String
    ) {
        val usable: Boolean get() = kind == Kind.WHISPER || kind == Kind.VOSK || kind == Kind.TINYASR || kind == Kind.SHERPA

        /** برای مدل sherpa: شناسهٔ خودِ مدل در [SherpaModels] (بدون پیشوند). */
        val sherpaId: String get() = id.removePrefix(SHERPA_PREFIX)
    }

    class Outcome(val ok: Boolean, val message: String, val id: String? = null, val usable: Boolean = false)

    private const val USER = "u_"
    private const val APP = "a_"

    /** پیشوند شناسهٔ مدل‌های sherpa در فهرست موتورها. */
    const val SHERPA_PREFIX = "sherpa:"

    fun root(c: Context): File = File(c.filesDir, "speech_packs").apply { mkdirs() }

    // ---------------------------------------------------------------------------------
    // فهرست
    // ---------------------------------------------------------------------------------

    fun all(c: Context): List<Engine> = builtin(c) + custom(c) + sherpa(c)

    fun usable(c: Context): List<Engine> = all(c).filter { it.usable }

    fun byId(c: Context, id: String): Engine? = all(c).firstOrNull { it.id == id }

    private fun builtin(c: Context): List<Engine> =
        SpeechModels.all.filter { SpeechModels.isInstalled(c, it) }.map { m ->
            val t = SpeechModels.target(c, m)
            val size = try {
                if (t.isDirectory) t.walkTopDown().filter { it.isFile }.sumOf { it.length() } else t.length()
            } catch (_: Throwable) {
                0L
            }
            Engine(
                m.id, m.title,
                if (m.engine == SpeechModels.Engine.VOSK) Kind.VOSK else Kind.WHISPER,
                Origin.BUILTIN, t.absolutePath,
                if (m.engine == SpeechModels.Engine.VOSK) listOf(m.id.split('-').getOrElse(1) { "" }).filter { it.isNotEmpty() } else emptyList(),
                size, m.note
            )
        }

    /**
     * مدل‌های sherpa-onnx نصب‌شده. پیش‌تر فقط «ترجمهٔ زنده» آن‌ها را می‌دید و در این فهرست (و در تست «بگویید و بنویسید»،
     * استخراج زیرنویس فایل و انتخاب خودکار) هرگز دیده نمی‌شدند؛ برای همین فقط Vosk و Whisper (و tinyasr) کار می‌کردند.
     */
    private fun sherpa(c: Context): List<Engine> = try {
        SherpaModels.installed(c).map { m ->
            val dir = SherpaModels.dirOf(c, m.id)
            val size = try { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } } catch (_: Throwable) { 0L }
            Engine(
                SHERPA_PREFIX + m.id, m.title, Kind.SHERPA, Origin.DOWNLOADED, dir.absolutePath,
                listOf(m.lang).filter { it.isNotBlank() }, size,
                AppLang.t("مدل sherpa-onnx", "a sherpa-onnx model")
            )
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun custom(c: Context): List<Engine> =
        (root(c).listFiles() ?: emptyArray()).mapNotNull { engineOf(it) }
            .sortedWith(compareBy({ it.origin.ordinal }, { it.title.lowercase() }))

    private fun engineOf(dir: File): Engine? {
        if (!dir.isDirectory || dir.name.endsWith(".tmp")) return null
        val m = readMeta(dir) ?: return null
        val kind = try { Kind.valueOf(m.optString("kind")) } catch (_: Throwable) { Kind.UNKNOWN }
        val origin = try { Origin.valueOf(m.optString("origin")) } catch (_: Throwable) { Origin.IMPORTED }
        val file = when (kind) {
            Kind.WHISPER -> File(dir, "data").takeIf { it.isFile && it.length() > 1_000_000 }
            Kind.VOSK -> File(dir, "model").takeIf { File(it, "am").isDirectory }
            Kind.TINYASR, Kind.VAD, Kind.UNKNOWN, Kind.SHERPA -> File(dir, "raw").takeIf { it.isFile }
        } ?: return null
        val size = if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()
        val langs = m.optString("langs").split(',').filter { it.isNotBlank() }
        return Engine(dir.name, m.optString("title", dir.name), kind, origin, file.absolutePath, langs, size, m.optString("note"))
    }

    /**
     * فایل silero_vad.onnx افزوده‌شده (برای tinyasr)، یا null.
     * فایل ONNX دیگری که پیش‌تر اشتباهاً «VAD» علامت خورده (مثلاً مدل sherpa دستی‌افزوده، چند ده مگابایت) نادیده
     * گرفته می‌شود؛ وگرنه tinyasr آن را به‌جای VAD می‌گرفت و «بارگذاری مدل ناموفق بود» می‌داد.
     */
    fun vadFile(c: Context): File? {
        val vads = custom(c).filter { it.kind == Kind.VAD }
        val pick = vads.firstOrNull { val n = it.title.lowercase(); n.contains("silero") || n.contains("vad") }
            ?: vads.firstOrNull { it.sizeBytes in 1..VAD_MAX_BYTES }
        return pick?.let { File(it.path) }
    }

    /** Silero VAD حدود ۲ مگابایت است؛ بزرگ‌تر از این یعنی فایل دیگری است. */
    private const val VAD_MAX_BYTES = 20_000_000L

    /** دلیل اینکه این موتور فعلاً قابل‌اجرا نیست (null = مشکلی نیست). */
    fun problem(c: Context, e: Engine): String? = when (e.kind) {
        Kind.TINYASR -> when {
            !TinyAsrNative.available -> AppLang.t(
                "موتور بومی tinyasr در این نسخه ساخته نشده یا دستگاه ARM64 نیست",
                "The native tinyasr engine isn't built into this version or the device isn't ARM64"
            )
            vadFile(c) == null -> AppLang.t(
                "فایل silero_vad.onnx هم لازم است؛ آن را هم اضافه یا دانلود کنید",
                "The silero_vad.onnx file is needed too; add or download it as well"
            )
            else -> null
        }
        Kind.SHERPA -> when {
            !SherpaModels.runtimeAvailable() -> AppLang.t(
                "موتور sherpa-onnx در این نسخهٔ برنامه ساخته نشده است (بیلد بدون withSherpa یا دانلود کتابخانه در هنگام ساخت ناموفق بود)",
                "The sherpa-onnx engine isn't built into this version (built without withSherpa, or its download failed at build time)"
            )
            SherpaCrashGuard.isBlocked(c, e.sherpaId) -> AppLang.t(
                "این مدل دفعهٔ قبل هنگام بارگذاری برنامه را بست و خاموش شد؛ آن را حذف و دوباره نصب کنید",
                "This model closed the app last time it loaded and was switched off; delete and install it again"
            )
            else -> null
        }
        Kind.VAD -> null
        Kind.UNKNOWN -> e.note
        else -> null
    }

    // ---------------------------------------------------------------------------------
    // انتخاب خودکار موتور
    // ---------------------------------------------------------------------------------

    private val BUILTIN_ORDER = listOf("whisper-small", "whisper-base", "whisper-turbo", "whisper-tiny")

    private fun langScore(e: Engine, code: String): Int = when {
        code == "auto" -> 1
        code in e.langs -> 2
        e.langs.isEmpty() -> 1
        else -> 0
    }

    /**
     * موتورهای قابل‌استفاده برای یک کد زبان، به ترتیب اولویت.
     * selection: null = همهٔ موتورها (خودکار)، وگرنه فقط شناسه‌های انتخاب‌شده (اگر هیچ‌کدامشان نصب نبود، همه).
     * Whisper چندزبانه است و همیشه می‌ماند؛ Vosk فقط برای زبان خودش.
     */
    fun ranked(c: Context, code: String, selection: Set<String>?, whisperAvailable: Boolean, sync: Boolean = true): List<Engine> {
        // sync=false: برای صدا زدن از نخ اصلی (مثل ترجمهٔ زنده) که نباید فایل‌های assets را کپی کند
        if (sync) syncBundledOnce(c)
        val everything = usable(c)
        var list = everything
        if (selection != null) {
            val chosen = list.filter { it.id in selection }
            if (chosen.isNotEmpty()) list = chosen
        }
        var runnable = runnableFor(c, list, code, whisperAvailable)
        // اگر موتورهای تیک‌خورده هیچ‌کدام روی این دستگاه/زبان قابل اجرا نیستند (مثلاً فقط tinyasr تیک خورده ولی فایل
        // VAD یا کتابخانهٔ بومی‌اش نیست)، پیش‌تر فهرست خالی می‌شد و برنامه می‌گفت «هیچ موتوری نصب نیست» با اینکه Vosk
        // و Whisper نصب بودند. حالا به بقیهٔ موتورهای نصب‌شده برمی‌گردیم.
        if (runnable.isEmpty() && list.size != everything.size) runnable = runnableFor(c, everything, code, whisperAvailable)
        list = runnable
        // مدل‌های tinyasr (دوزبانه، دقیق‌تر برای زبان خودشان)، بعد مدل‌های sherpa، بعد Whisper و در آخر Vosk
        return list.sortedWith(
            compareBy<Engine> { when (it.kind) { Kind.TINYASR -> 0; Kind.SHERPA -> 1; Kind.WHISPER -> 2; else -> 3 } }
                .thenByDescending { langScore(it, code) }
                .thenBy { if (it.origin == Origin.BUILTIN) 1 else 0 }
                .thenBy { val i = BUILTIN_ORDER.indexOf(it.id); if (i < 0) 99 else i }
                .thenBy { it.title.lowercase() }
        )
    }

    /** از میان [list] فقط موتورهایی که روی این دستگاه و برای این زبان واقعاً قابل اجرا هستند. */
    private fun runnableFor(c: Context, list: List<Engine>, code: String, whisperAvailable: Boolean): List<Engine> {
        var out = list
        if (!whisperAvailable) out = out.filter { it.kind != Kind.WHISPER }
        out = out.filter { (it.kind != Kind.TINYASR && it.kind != Kind.SHERPA) || problem(c, it) == null }
        return out.filter { it.kind == Kind.WHISPER || code == "auto" || it.langs.isEmpty() || code in it.langs }
    }

    /**
     * دلیل کنار گذاشتن هر موتور نصب‌شده (برای نمایش به کاربر وقتی فهرست خالی است)؛ خالی = چیزی برای گفتن نیست.
     * روی نخ پس‌زمینه صدا بزنید.
     */
    fun whyUnavailable(c: Context, code: String, whisperAvailable: Boolean): String {
        val lines = ArrayList<String>()
        for (e in usable(c)) {
            val reason = when {
                e.kind == Kind.WHISPER && !whisperAvailable -> AppLang.t(
                    "Whisper روی این دستگاه پشتیبانی نمی‌شود (فقط ARM ۶۴بیتی)",
                    "Whisper isn't supported on this device (64-bit ARM only)"
                )
                e.kind == Kind.TINYASR || e.kind == Kind.SHERPA -> problem(c, e)
                e.kind != Kind.WHISPER && code != "auto" && e.langs.isNotEmpty() && code !in e.langs -> AppLang.t(
                    "زبان «$code» را ندارد (زبان‌های مدل: ${e.langs.joinToString("، ")})",
                    "doesn't cover “$code” (model languages: ${e.langs.joinToString(", ")})"
                )
                else -> null
            }
            if (reason != null) lines.add("• ${e.title}: $reason")
        }
        return lines.joinToString("\n")
    }

    // ---------------------------------------------------------------------------------
    // افزودن فایل (دستی / دانلودشده)
    // ---------------------------------------------------------------------------------

    /** وارد کردن از یک جریان (فایل انتخاب‌شده توسط کاربر). روی نخ پس‌زمینه صدا بزنید. */
    fun importStream(c: Context, displayName: String, input: InputStream): Outcome {
        val tmp = File(c.cacheDir, "pack_in_${System.nanoTime()}")
        return try {
            FileOutputStream(tmp).use { input.copyTo(it) }
            installFile(c, displayName, tmp, Origin.IMPORTED)
        } catch (e: Exception) {
            Outcome(false, AppLang.t("وارد کردن ناموفق بود: ${e.message}", "Importing failed: ${e.message}"))
        } finally {
            tmp.delete()
        }
    }

    /** دانلود از نشانی https (قابل‌ازسرگیری) و نصب. روی نخ پس‌زمینه صدا بزنید. */
    fun download(c: Context, url: String, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): Outcome {
        if (!url.startsWith("https://")) {
            return Outcome(false, AppLang.t("فقط نشانی https پشتیبانی می‌شود", "Only https links are supported"))
        }
        val name = fileNameFromUrl(url)
        val part = File(root(c), "dl_${keyFor("", name)}.part")
        try {
            SpeechModels.downloadFrom(url, part, onProgress, cancelled)
        } catch (e: IOException) {
            val msg = if (cancelled()) AppLang.t("لغو شد", "Canceled") else (e.message ?: AppLang.t("دانلود ناموفق بود", "Download failed"))
            return Outcome(false, msg + if (cancelled()) "" else AppLang.t("\nاگر اینترنت به این منبع دسترسی ندارد، فایل را دستی دانلود و با «افزودن فایل» وارد کنید.", "\nIf your internet can't reach this source, download the file manually and add it with “Add file”."))
        }
        val r = installFile(c, name, part, Origin.DOWNLOADED, url)
        part.delete()
        return r
    }

    private fun fileNameFromUrl(url: String): String {
        val n = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return n.ifBlank { "pack.bin" }
    }

    /** فایل کامل‌شده را بررسی و نصب می‌کند (فایل مبدأ دست‌نخورده می‌ماند مگر آنکه جابه‌جا شود). */
    fun installFile(c: Context, displayName: String, src: File, origin: Origin, sourceUrl: String = "", stamp: Long = 0L): Outcome {
        val title = displayName.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { displayName }
        val key = keyFor(if (origin == Origin.BUNDLED) APP else USER, displayName)
        val dir = File(root(c), key)
        val tmp = File(root(c), "$key.tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        return try {
            if (!src.isFile || src.length() == 0L) throw IOException(AppLang.t("فایل خالی یا ناقص است", "The file is empty or incomplete"))
            var placed = place(c, tmp, src, 0)
            if (placed.kind == Kind.UNKNOWN && title.lowercase().endsWith(".tzf")) placed = Placed(Kind.TINYASR, tinyNote())
            if (placed.kind == Kind.UNKNOWN && title.lowercase().endsWith(".onnx")) {
                // فقط فایلی که نامش Silero/VAD است «فایل کمکی» حساب می‌شود. پیش‌تر هر .onnx (مثلاً مدل Shenava که کاربر دستی
                // اضافه می‌کرد) VAD علامت می‌خورد و tinyasr آن را به‌جای silero_vad.onnx برمی‌داشت و از کار می‌افتاد.
                val low = title.lowercase()
                placed = if (low.contains("silero") || low.contains("vad")) {
                    Placed(Kind.VAD, AppLang.t("فایل کمکی تشخیص سکوت (VAD) برای tinyasr", "helper voice-activity (VAD) file for tinyasr"))
                } else {
                    Placed(
                        Kind.UNKNOWN,
                        AppLang.t(
                            "فایل ONNX است (مدل sherpa؟). مدل‌های sherpa را از «مدل‌های گفتاری بیشتر» نصب کنید؛ این فایل تنها برای tinyasr کاربرد ندارد",
                            "an ONNX file (a sherpa model?). Install sherpa models via “More speech models”; this single file isn't usable for tinyasr"
                        )
                    )
                }
            }
            val langs = langsFromName(title)
            writeMeta(tmp, title, placed.kind, origin, langs, placed.note, sourceUrl, stamp)
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) {
                tmp.copyRecursively(dir, overwrite = true)
                tmp.deleteRecursively()
            }
            val msg = when (placed.kind) {
                Kind.WHISPER -> AppLang.t("مدل Whisper نصب شد ✓", "Whisper model installed ✓")
                Kind.VOSK -> AppLang.t("مدل Vosk نصب شد ✓", "Vosk model installed ✓")
                Kind.TINYASR -> AppLang.t("مدل tinyasr نصب شد ✓", "tinyasr model installed ✓") +
                    (problem(c, Engine(key, title, Kind.TINYASR, origin, "", langs, 0, "")).let { if (it == null) "" else "\n⚠ $it" })
                Kind.VAD -> AppLang.t("فایل VAD نصب شد ✓", "VAD file installed ✓")
                Kind.SHERPA -> AppLang.t("مدل sherpa نصب شد ✓", "sherpa model installed ✓")
                Kind.UNKNOWN -> AppLang.t(
                    "فایل ذخیره شد، اما قالبش برای تشخیص گفتار شناخته نشد (${placed.note}). تا پشتیبانی از این قالب، به کار نمی‌رود.",
                    "The file was saved, but its format isn't recognized for speech recognition (${placed.note}). It isn't used until this format is supported."
                )
            }
            Outcome(true, msg, key, placed.kind == Kind.WHISPER || placed.kind == Kind.VOSK || placed.kind == Kind.TINYASR)
        } catch (e: Exception) {
            tmp.deleteRecursively()
            Outcome(false, AppLang.t("نصب ناموفق بود: ${e.message}", "Install failed: ${e.message}"))
        }
    }

    /** حذف فایل افزوده‌شده توسط کاربر (فایل‌های پوشهٔ برنامه با هر بار باز شدن دوباره ساخته می‌شوند). */
    fun remove(c: Context, id: String): Boolean {
        if (id.startsWith(SHERPA_PREFIX)) {
            val entry = SherpaModels.installed(c).firstOrNull { it.id == id.removePrefix(SHERPA_PREFIX) } ?: return false
            SherpaModels.delete(c, entry)
            return true
        }
        if (!id.startsWith(USER)) return false
        File(root(c), id).deleteRecursively()
        return true
    }

    // ---------------------------------------------------------------------------------
    // پوشهٔ داخل برنامه (assets/speech_packs)
    // ---------------------------------------------------------------------------------

    @Volatile private var syncedOnce = false

    fun syncBundledOnce(c: Context) {
        if (syncedOnce) return
        syncBundled(c)
    }

    /**
     * فایل‌های پوشهٔ assets/speech_packs را در حافظهٔ برنامه آماده می‌کند (Whisper برای کار کردن مسیر فایل می‌خواهد).
     * با هر به‌روزرسانی برنامه دوباره ساخته می‌شود؛ فایل‌هایی که از پوشه برداشته شده‌اند پاک می‌شوند.
     * هر خطایی بی‌صدا نادیده گرفته می‌شود؛ پوشهٔ خالی یا ناموجود مشکلی ندارد. خروجی: تعداد فایل تازه‌نصب‌شده.
     */
    @Synchronized
    fun syncBundled(c: Context): Int {
        var added = 0
        try {
            val names = (try { c.assets.list(ASSET_DIR) } catch (_: Throwable) { null } ?: emptyArray())
                .filter { !it.startsWith(".") && !it.equals("README.txt", ignoreCase = true) && !it.equals("README.md", ignoreCase = true) }
            val stamp = try { c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime } catch (_: Throwable) { 0L }
            val keep = HashSet<String>()
            for (n in names) {
                val key = keyFor(APP, n)
                keep.add(key)
                val dir = File(root(c), key)
                val meta = readMeta(dir)
                if (meta != null && meta.optLong("stamp") == stamp && engineOf(dir) != null) continue
                val tmp = File(c.cacheDir, "pack_asset_${System.nanoTime()}")
                try {
                    c.assets.open("$ASSET_DIR/$n").use { input -> FileOutputStream(tmp).use { input.copyTo(it) } }
                    if (installFile(c, n, tmp, Origin.BUNDLED, "", stamp).ok) added++
                } catch (_: Throwable) {
                    // پوشه یا فایل ناخوانا: نادیده
                } finally {
                    tmp.delete()
                }
            }
            (root(c).listFiles() ?: emptyArray())
                .filter { it.isDirectory && it.name.startsWith(APP) && !it.name.endsWith(".tmp") && it.name !in keep }
                .forEach { it.deleteRecursively() }
        } catch (_: Throwable) {
            // هیچ‌وقت نباید جلوی کار برنامه را بگیرد
        }
        syncedOnce = true
        return added
    }

    // ---------------------------------------------------------------------------------
    // تشخیص قالب و بازکردن
    // ---------------------------------------------------------------------------------

    private class Placed(val kind: Kind, val note: String)

    private fun place(c: Context, dir: File, file: File, depth: Int): Placed {
        if (depth > 4) throw IOException(AppLang.t("فایل بیش از حد تودرتو فشرده شده است", "The file is nested too deeply"))
        return when (sniff(file)) {
            "gzip" -> {
                val out = File(c.cacheDir, "pack_dec_${System.nanoTime()}")
                try {
                    GZIPInputStream(BufferedInputStream(FileInputStream(file))).use { z ->
                        FileOutputStream(out).use { z.copyTo(it) }
                    }
                    place(c, dir, out, depth + 1)
                } finally {
                    out.delete()
                }
            }
            "ggml" -> {
                if (file.length() < 1_000_000) throw IOException(AppLang.t("فایل مدل ناقص یا خراب است", "The model file is incomplete or corrupt"))
                moveTo(file, File(dir, "data"))
                Placed(Kind.WHISPER, "")
            }
            "zip" -> placeZip(c, dir, file, depth)
            "tar" -> keepRaw(dir, file, AppLang.t("آرشیو tar؛ آن را باز کنید و فایل مدل را جدا اضافه کنید", "a tar archive; unpack it and add the model file separately"))
            "tzf" -> {
                moveTo(file, File(dir, "raw"))
                Placed(Kind.TINYASR, tinyNote())
            }
            "gguf" -> keepRaw(dir, file, AppLang.t("قالب GGUF", "GGUF format"))
            "text" -> keepRaw(dir, file, AppLang.t("فایل متنی/داده", "a text/data file"))
            else -> keepRaw(dir, file, AppLang.t("قالب نامشخص", "unknown format"))
        }
    }

    private fun tinyNote() = AppLang.t("مدل Zipformer از tinyasr (.tzf)", "a tinyasr Zipformer model (.tzf)")

    private fun placeZip(c: Context, dir: File, file: File, depth: Int): Placed {
        var vosk = false
        var files = 0
        var only = ""
        ZipFile(file).use { z ->
            val en = z.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                if (e.name.startsWith("__MACOSX/")) continue
                val parts = e.name.split('/')
                if (parts.size >= 2 && parts.contains("am")) vosk = true
                if (!e.isDirectory) {
                    files++
                    only = e.name
                }
            }
        }
        if (vosk) {
            SpeechModels.unzipVosk(file, File(dir, "model"))
            return Placed(Kind.VOSK, "")
        }
        if (files == 1) {
            val out = File(c.cacheDir, "pack_zip_${System.nanoTime()}")
            try {
                ZipFile(file).use { z ->
                    val entry = z.getEntry(only) ?: throw IOException(AppLang.t("فایل zip خراب است", "The zip file is corrupt"))
                    z.getInputStream(entry).use { i -> FileOutputStream(out).use { i.copyTo(it) } }
                }
                return place(c, dir, out, depth + 1)
            } finally {
                out.delete()
            }
        }
        return keepRaw(dir, file, AppLang.t("آرشیو zip با $files فایل (ساختار مدل Vosk نیست)", "a zip with $files files (not a Vosk model structure)"))
    }

    private fun keepRaw(dir: File, file: File, note: String): Placed {
        moveTo(file, File(dir, "raw"))
        return Placed(Kind.UNKNOWN, note)
    }

    private fun moveTo(src: File, dest: File) {
        dest.parentFile?.mkdirs()
        if (!src.renameTo(dest)) src.copyTo(dest, overwrite = true)
    }

    private fun sniff(file: File): String {
        val head = ByteArray(512)
        val n = try { FileInputStream(file).use { it.read(head) } } catch (_: Throwable) { -1 }
        if (n < 2) return "other"
        fun b(i: Int) = head[i].toInt() and 0xff
        if (b(0) == 0x1f && b(1) == 0x8b) return "gzip"
        if (n >= 4 && b(0) == 'P'.code && b(1) == 'K'.code && b(2) == 3 && b(3) == 4) return "zip"
        if (n >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "lmgg") return "ggml"
        if (n >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "GGUF") return "gguf"
        if (n >= 4 && String(head, 0, 3, Charsets.ISO_8859_1) == "TZF") return "tzf"
        if (n >= 262 && String(head, 257, 5, Charsets.ISO_8859_1) == "ustar") return "tar"
        var printable = 0
        for (i in 0 until n) {
            val v = b(i)
            if (v == 0) return "other"
            if (v == 9 || v == 10 || v == 13 || v >= 32) printable++
        }
        return if (printable * 100 / n >= 95) "text" else "other"
    }

    // ---------------------------------------------------------------------------------
    // ابزارهای کوچک
    // ---------------------------------------------------------------------------------

    private val KNOWN_LANGS = setOf(
        "en", "fa", "ar", "az", "tk", "hy", "ka", "ps", "he", "tr", "ku", "ur", "ru", "de", "fr", "es",
        "uk", "uz", "km", "it", "pt", "id", "ms", "hi", "zh", "ja", "ko", "nl", "pl", "kk", "bn"
    )

    /** کد زبان‌هایی که در نام فایل آمده (مثلاً en-fa.tzf ← en و fa)؛ خالی = چندزبانه/نامشخص. */
    fun langsFromName(name: String): List<String> =
        name.lowercase().split(Regex("[^a-z]+")).filter { it in KNOWN_LANGS }.distinct()

    private fun keyFor(prefix: String, name: String): String {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).ifBlank { "pack" }
        return prefix + safe + "_" + Integer.toHexString(name.hashCode())
    }

    private fun readMeta(dir: File): JSONObject? = try {
        val f = File(dir, "meta.json")
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (_: Throwable) {
        null
    }

    private fun writeMeta(dir: File, title: String, kind: Kind, origin: Origin, langs: List<String>, note: String, url: String, stamp: Long) {
        val j = JSONObject()
            .put("title", title).put("kind", kind.name).put("origin", origin.name)
            .put("langs", langs.joinToString(",")).put("note", note).put("url", url).put("stamp", stamp)
        File(dir, "meta.json").writeText(j.toString())
    }

    /** نشانی دانلودِ ذخیره‌شدهٔ یک موتور، برای «دانلود دوباره» (null = دستی افزوده شده یا داخلی). */
    fun sourceUrl(c: Context, id: String): String? =
        readMeta(File(root(c), id))?.optString("url")?.takeIf { it.startsWith("http") }

    fun kindLabel(k: Kind): String = when (k) {
        Kind.WHISPER -> "Whisper"
        Kind.VOSK -> "Vosk"
        Kind.TINYASR -> "tinyasr (Zipformer)"
        Kind.SHERPA -> "sherpa-onnx"
        Kind.VAD -> AppLang.t("کمکی (VAD)", "Helper (VAD)")
        Kind.UNKNOWN -> AppLang.t("نامشخص", "Unknown")
    }

    fun originLabel(o: Origin): String = when (o) {
        Origin.BUILTIN -> AppLang.t("مدل برنامه", "App model")
        Origin.DOWNLOADED -> AppLang.t("دانلودشده", "Downloaded")
        Origin.IMPORTED -> AppLang.t("افزوده‌شده دستی", "Added manually")
        Origin.BUNDLED -> AppLang.t("پوشهٔ برنامه", "App folder")
    }

    fun sizeLabel(bytes: Long): String =
        if (bytes >= 1_000_000L) "%.1f MB".format(bytes / 1_000_000.0) else "${bytes / 1000} KB"
}
