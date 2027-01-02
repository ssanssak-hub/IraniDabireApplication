package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Piper آفلاین روی خود گوشی (بدون سرور) با موتور sherpa-onnx.
 *
 * دو چیز لازم است:
 *  ۱) کتابخانهٔ sherpa-onnx*.aar در app/libs (build.yml آن را هنگام بیلد از Hugging Face می‌گیرد). کتابخانه با بازتاب صدا زده می‌شود
 *     تا اگر فایل نبود برنامه همچنان بیلد شود و فقط پیام «کتابخانه نیست» بدهد.
 *  ۲) یک مدل صدای Piper با قالب sherpa (بایگانی vits-piper-*.tar.bz2 شامل .onnx و tokens.txt و espeak-ng-data).
 *     از سه راه می‌آید: همراه برنامه (assets/piper_models — build.yml)، دانلود در برنامه، یا انتخاب دستی فایل.
 */
object PiperLocal {

    /** خانوادهٔ مدل؛ از روی محتوای پوشه تشخیص داده می‌شود ([locate]). */
    enum class Kind { PIPER, VITS, KOKORO, MATCHA, KITTEN }

    /**
     * پوشهٔ مدل پیداشده. [data] پوشهٔ espeak-ng-data (برای Piper لازم است). [voices] فایل voices.bin (Kokoro / Kitten)،
     * [vocoder] وکودر (Matcha)، [dictDir] پوشهٔ dict، [lexicons] فایل‌های lexicon*.txt و [ruleFsts] فایل‌های *.fst.
     */
    class Found(
        val onnx: File,
        val tokens: File,
        val data: File?,
        val lexicon: File?,
        val kind: Kind = Kind.PIPER,
        val voices: File? = null,
        val vocoder: File? = null,
        val dictDir: File? = null,
        val lexicons: List<File> = emptyList(),
        val ruleFsts: List<File> = emptyList(),
        val ruleFars: List<File> = emptyList()
    )

    /**
     * یک صدای قابل‌دانلود. [jsonUrl] != null: مدل خام Piper (onnx + json) که روی گوشی تبدیل می‌شود. [folderFiles] غیرخالی: پوشهٔ کامل
     * (فایل به فایل). [vocoder]: فقط یک وکودر Matcha است و صدا نیست.
     */
    class Voice(
        val id: String,
        val title: String,
        val archive: String,
        val sizeMb: Int,
        val urls: List<String>,
        val jsonUrl: String? = null,
        val folderFiles: List<TtsModelRepos.RemoteFile> = emptyList(),
        val vocoder: Boolean = false
    )

    private const val PKG = "com.k2fsa.sherpa.onnx."
    private const val PREFS = "piper_local"
    const val ASSET_DIR = "piper_models"

    private const val RELEASE = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/releases/download/speech-models/"
    private const val SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"

    private fun voice(id: String, title: String, mb: Int): Voice {
        val file = "vits-piper-$id.tar.bz2"
        return Voice(id, title, file, mb, listOf(RELEASE + file, SHERPA + file))
    }

    val VOICES: List<Voice> = listOf(
        voice("fa_IR-gyro-medium", AppLang.t("فارسی · Gyro (متوسط)", "Persian · Gyro (medium)"), 65),
        voice("fa_IR-amir-medium", AppLang.t("فارسی · Amir (متوسط)", "Persian · Amir (medium)"), 65)
    )

    // ───────────────────────── مسیرها و پیداکردن مدل ─────────────────────────

    fun root(ctx: Context): File = File(ctx.filesDir, "piper_voice").apply { mkdirs() }

    /** مدل اصلی بین چند .onnx: model.onnx، بعد model.int8/fp16، بعد هر چیزی که با model شروع شود، وگرنه اولین به ترتیب الفبا. */
    private fun pickModel(models: List<File>): File? {
        if (models.isEmpty()) return null
        for (pref in listOf("model.onnx", "model.int8.onnx", "model.fp16.onnx")) {
            models.firstOrNull { it.name == pref }?.let { return it }
        }
        models.filter { it.name.startsWith("model") }.minByOrNull { it.name }?.let { return it }
        return models.minByOrNull { it.name }
    }

    /**
     * پوشهٔ مدل (با .onnx و tokens.txt) را تا عمق ۳ در [dir] پیدا می‌کند؛ نبود tokens.txt = مدل نامعتبر.
     * خانواده از روی محتوا تعیین می‌شود: voices.bin ← Kokoro (یا Kitten اگر نام پوشه/مدل kitten/fp16 داشته باشد)،
     * وکودر یا نام matcha ← Matcha، پوشهٔ espeak-ng-data ← Piper، وگرنه VITS عمومی (با lexicon / قاعده‌های fst).
     */
    fun locate(dir: File, depth: Int = 0): Found? {
        if (!dir.isDirectory) return null
        val files = dir.listFiles() ?: return null
        val onnxAll = files.filter { it.isFile && it.name.endsWith(".onnx", true) }
        val tokens = files.firstOrNull { it.isFile && it.name == "tokens.txt" }
        val vocoder = onnxAll.firstOrNull { TtsModelRepos.isVocoderName(it.name) }
        val onnx = pickModel(onnxAll.filter { it != vocoder })
        if (onnx != null && tokens != null) {
            val data = files.firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            val lexicons = files.filter { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") }.sortedBy { it.name }
            val lex = lexicons.firstOrNull { it.name == "lexicon.txt" } ?: lexicons.firstOrNull()
            val voices = files.firstOrNull { it.isFile && it.name == "voices.bin" }
            val dict = files.firstOrNull { it.isDirectory && it.name == "dict" }
            val fsts = files.filter { it.isFile && it.name.endsWith(".fst") }.sortedBy { it.name }
            val fars = files.filter { it.isFile && it.name.endsWith(".far") }.sortedBy { it.name }
            val hint = (dir.name + " " + onnx.name).lowercase()
            val kind = when {
                voices != null -> if (hint.contains("kitten") || hint.contains("fp16")) Kind.KITTEN else Kind.KOKORO
                vocoder != null || hint.contains("matcha") || onnx.name.startsWith("model-steps") -> Kind.MATCHA
                data != null -> Kind.PIPER
                else -> Kind.VITS
            }
            return Found(onnx, tokens, data, lex, kind, voices, vocoder, dict, lexicons, fsts, fars)
        }
        if (depth >= 3) return null
        for (sub in files.filter { it.isDirectory }.sortedBy { it.name }) {
            locate(sub, depth + 1)?.let { return it }
        }
        return null
    }

    /** پوشهٔ مشترک وکودرهای Matcha (hifigan / vocos). */
    fun vocoderDir(ctx: Context): File = File(ctx.filesDir, "tts_vocoders").apply { mkdirs() }

    fun vocoders(ctx: Context): List<File> =
        vocoderDir(ctx).listFiles()?.filter { it.isFile && it.name.endsWith(".onnx", true) }?.sortedBy { it.name }.orEmpty()

    private fun folderName(f: Found): String = f.onnx.parentFile?.name.orEmpty()

    private fun withVocoder(f: Found, v: File) =
        Found(f.onnx, f.tokens, f.data, f.lexicon, f.kind, f.voices, v, f.dictDir, f.lexicons, f.ruleFsts, f.ruleFars)

    /** Matcha بدون وکودر داخل پوشه: وکودر انتخاب‌شدهٔ کاربر یا اولین وکودر مشترک. */
    private fun resolve(ctx: Context, f: Found?): Found? {
        if (f == null || f.kind != Kind.MATCHA || f.vocoder != null) return f
        val all = vocoders(ctx)
        val chosen = prefs(ctx).getString("vocoder_" + folderName(f), null)
        val v = all.firstOrNull { it.name == chosen } ?: all.firstOrNull() ?: return f
        return withVocoder(f, v)
    }

    /** آیا مدل همهٔ فایل‌های لازم خانوادهٔ خودش را دارد؟ */
    fun usable(f: Found?): Boolean {
        if (f == null) return false
        return when (f.kind) {
            Kind.PIPER -> f.data != null
            Kind.VITS -> true
            Kind.KOKORO, Kind.KITTEN -> f.voices != null
            Kind.MATCHA -> f.vocoder != null
        }
    }

    fun kindLabel(k: Kind): String = when (k) {
        Kind.PIPER -> "Piper"
        Kind.VITS -> "VITS"
        Kind.KOKORO -> "Kokoro"
        Kind.MATCHA -> "Matcha"
        Kind.KITTEN -> "Kitten"
    }

    /** نام فایل در قالب Piper (xx_YY-نام-کیفیت.onnx) یا «piper» در نام پوشه؟ (مدل Piper بدون espeak-ng-data کار نمی‌کند.) */
    private fun looksLikePiper(f: Found): Boolean {
        val hint = (folderName(f) + " " + f.onnx.name).lowercase()
        return hint.contains("piper") || Regex("^[a-z]{2,3}(_[a-z]{2})?-.+-(x_low|low|medium|high)\\.onnx$").matches(f.onnx.name.lowercase())
    }

    /** نام پوشهٔ همهٔ صداهای نصب‌شده (هر کدام کامل و قابل‌استفاده)، به ترتیب الفبا. */
    fun installed(ctx: Context): List<String> =
        root(ctx).listFiles()
            ?.filter { it.isDirectory && !it.name.endsWith(".tmp") && usable(resolve(ctx, locate(it))) }
            ?.map { it.name }?.sorted().orEmpty()

    /** صدای انتخاب‌شده؛ اگر انتخابی نبود یا پاک شده بود، اولین صدای نصب‌شده. null = هیچ صدایی نیست. */
    fun selectedName(ctx: Context): String? {
        val all = installed(ctx)
        val chosen = prefs(ctx).getString("selected", null)
        return if (chosen != null && chosen in all) chosen else all.firstOrNull()
    }

    /** مدل نصب‌شدهٔ فعلی (همان صدای انتخاب‌شده؛ null = نیست). */
    fun current(ctx: Context): Found? {
        val name = selectedName(ctx) ?: return null
        return resolve(ctx, locate(File(root(ctx), name)))?.takeIf { usable(it) }
    }

    /** یکی از صداهای نصب‌شده را فعال می‌کند. */
    fun select(ctx: Context, name: String) {
        if (name !in installed(ctx)) return
        prefs(ctx).edit().putString("selected", name).apply()
        release()
    }

    /** فقط یکی از صداهای نصب‌شده را پاک می‌کند (بقیه می‌مانند). */
    fun deleteVoice(ctx: Context, name: String) {
        File(root(ctx), name).deleteRecursively()
        // اگر همان صدای همراه برنامه بود، با باز شدن دوباره برنامه خودکار برنگردد
        bundledName(ctx)?.let {
            val id = it.substringBefore(".tar").substringBefore(".zip").removePrefix("vits-piper-")
            if (id == name) prefs(ctx).edit().putBoolean("bundled_skip_$it", true).apply()
        }
        if (prefs(ctx).getString("selected", null) == name) prefs(ctx).edit().remove("selected").apply()
        release()
    }

    /** برای کلید کش صدا: با عوض‌شدن مدل، صدای قدیمی پخش نشود. */
    fun cacheId(ctx: Context): String = try { current(ctx)?.onnx?.name ?: "none" } catch (_: Exception) { "none" }

    /** آیا کتابخانهٔ sherpa-onnx همراه برنامه است؟ (بدون اجرای بخش بومی؛ فقط وجود کلاس). */
    fun libraryPresent(): Boolean = try {
        Class.forName(PKG + "OfflineTts", false, PiperLocal::class.java.classLoader)
        true
    } catch (_: Throwable) {
        false
    }

    fun ready(ctx: Context): Boolean = libraryPresent() && current(ctx) != null

    // ───────────────────────── نصب ─────────────────────────

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** مدل همراه برنامه (assets/piper_models) را یک بار باز می‌کند. روی نخ پس‌زمینه صدا بزنید. */
    @Synchronized
    fun ensureBundled(ctx: Context) {
        if (current(ctx) != null) return
        val names = try { ctx.assets.list(ASSET_DIR)?.toList().orEmpty() } catch (_: Exception) { emptyList() }
        val name = names.firstOrNull { it.endsWith(".tar.bz2") || it.endsWith(".tar.gz") || it.endsWith(".zip") } ?: return
        // کاربر خودش مدل را حذف کرده؟ دوباره نصب نشود
        if (prefs(ctx).getBoolean("bundled_skip_$name", false)) return
        val tmp = File(root(ctx), "$name.part")
        try {
            ctx.assets.open("$ASSET_DIR/$name").use { i -> FileOutputStream(tmp).use { o -> i.copyTo(o) } }
            installArchive(ctx, tmp, name.substringBefore(".tar").substringBefore(".zip").removePrefix("vits-piper-"))
        } catch (_: Exception) {
            tmp.delete()
        }
    }

    fun bundledName(ctx: Context): String? = try {
        ctx.assets.list(ASSET_DIR)?.firstOrNull { it.endsWith(".tar.bz2") || it.endsWith(".tar.gz") || it.endsWith(".zip") }
    } catch (_: Exception) { null }

    fun delete(ctx: Context) {
        root(ctx).listFiles()?.forEach { it.deleteRecursively() }
        bundledName(ctx)?.let { prefs(ctx).edit().putBoolean("bundled_skip_$it", true).apply() }
        prefs(ctx).edit().remove("selected").apply()
        release()
    }

    /** صدای دلخواه از یک نشانی https (بایگانی tar.bz2 / tar.gz / zip). */
    fun customVoice(url: String): Voice {
        val file = url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { "custom.tar.bz2" }
        val id = file.substringBefore(".tar").substringBefore(".zip").removePrefix("vits-piper-").ifBlank { "custom" }
        return Voice(id, id, file, 0, listOf(url))
    }

    private const val VOCODER_BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/vocoder-models/"

    private fun safeName(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "voice" }

    /** وکودر پیش‌فرض یک مدل Matcha از روی نامش (zh-en ← vocos 16k؛ بقیه ← hifigan_v2). */
    fun defaultVocoderFor(name: String): String =
        if (name.lowercase().contains("zh-en")) "vocos-16khz-univ.onnx" else "hifigan_v2.onnx"

    /** Matcha نصب‌شده‌ای که وکودر ندارد (نه در پوشه‌اش و نه در پوشهٔ مشترک). */
    private fun needsVocoder(ctx: Context, name: String): Boolean {
        val f = locate(File(root(ctx), name)) ?: return false
        return f.kind == Kind.MATCHA && f.vocoder == null && vocoders(ctx).isEmpty()
    }

    private fun vocoderMissingMessage(): String = AppLang.t(
        "مدل Matcha نصب شد ولی وکودر ندارد. فایل hifigan یا vocos (.onnx) را هم وارد کنید یا از «مخزن‌ها ← sherpa-onnx (vocoder-models)» بگیرید.",
        "The Matcha model is installed but has no vocoder. Import a hifigan or vocos (.onnx) file too, or get it from “Repositories → sherpa-onnx (vocoder-models)”."
    )

    /** وکودر پیش‌فرض مدل Matcha را می‌گیرد. null = موفق (یا لازم نبود). */
    private fun ensureVocoder(ctx: Context, name: String, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        if (!needsVocoder(ctx, name)) return null
        val file = defaultVocoderFor(name)
        val part = File(vocoderDir(ctx), "$file.part")
        return try {
            part.delete()
            SpeechModels.downloadFrom(VOCODER_BASE + file, part, onProgress, cancelled)
            val dest = File(vocoderDir(ctx), file)
            dest.delete()
            if (!part.renameTo(dest)) { part.copyTo(dest, overwrite = true); part.delete() }
            release()
            null
        } catch (e: IOException) {
            part.delete()
            vocoderMissingMessage() + " (" + (e.message ?: "") + ")"
        }
    }

    /** اگر نصب فقط به‌خاطر نبودن وکودر Matcha ناقص ماند، وکودر پیش‌فرض را می‌گیرد و مدل را فعال می‌کند. */
    private fun afterInstall(ctx: Context, name: String, r: String?, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        if (r != null && needsVocoder(ctx, name)) {
            val e = ensureVocoder(ctx, name, onProgress, cancelled)
            if (e == null) prefs(ctx).edit().putString("selected", name).apply()
            return e
        }
        return r
    }

    /** دانلود مدل از چند نشانی و نصب (بایگانی، مدل خام Piper، پوشهٔ کامل یا وکودر). null = موفق. */
    fun download(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        if (v.vocoder) return downloadVocoder(ctx, v, onProgress, cancelled)
        if (v.folderFiles.isNotEmpty()) {
            val r = downloadFolder(ctx, v, onProgress, cancelled)
            return afterInstall(ctx, safeName(v.id), r, onProgress, cancelled)
        }
        if (v.jsonUrl != null) return downloadRawPiper(ctx, v, onProgress, cancelled)
        val part = File(root(ctx), v.archive + ".part")
        var last = AppLang.t("دانلود ناموفق بود", "Download failed")
        for (url in v.urls) {
            if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            try {
                SpeechModels.downloadFrom(url, part, onProgress, cancelled)
                prefs(ctx).edit().remove("bundled_skip_" + v.archive).apply()
                return afterInstall(ctx, safeName(v.id), installArchive(ctx, part, v.id), onProgress, cancelled)
            } catch (e: IOException) {
                last = e.message ?: last
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            }
        }
        return last + "\n" + AppLang.t(
            "اگر اینترنت شما به این منبع‌ها دسترسی ندارد، بستهٔ مدل را (مثلاً vits-piper-fa_IR-gyro-medium.tar.bz2) دستی دانلود و با «انتخاب فایل مدل» وارد کنید.",
            "If your internet can't reach these sources, download the model archive (e.g. vits-piper-fa_IR-gyro-medium.tar.bz2) manually and import it with “Choose model file”."
        )
    }

    private fun downloadVocoder(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        val name = safeName(v.archive.ifBlank { v.id + ".onnx" })
        val part = File(vocoderDir(ctx), "$name.part")
        var last = AppLang.t("دانلود ناموفق بود", "Download failed")
        for (url in v.urls) {
            if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            try {
                part.delete()
                SpeechModels.downloadFrom(url, part, onProgress, cancelled)
                val dest = File(vocoderDir(ctx), name)
                dest.delete()
                if (!part.renameTo(dest)) { part.copyTo(dest, overwrite = true); part.delete() }
                release()
                return null
            } catch (e: IOException) {
                last = e.message ?: last
                part.delete()
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            }
        }
        return last
    }

    /** پوشهٔ espeak-ng-data مشترک: از یکی از صداهای نصب‌شده، وگرنه بستهٔ رسمی (حدود ۱۵ مگابایت) دانلود می‌شود. */
    private fun espeakSource(ctx: Context, work: File, cancelled: () -> Boolean): Pair<File?, String?> {
        root(ctx).listFiles()?.filter { it.isDirectory && !it.name.endsWith(".tmp") }?.sortedBy { it.name }?.forEach { d ->
            locate(d)?.data?.let { return it to null }
        }
        val part = File(work, "espeak-ng-data.tar.bz2")
        return try {
            SpeechModels.downloadFrom(SHERPA + "espeak-ng-data.tar.bz2", part, { _, _ -> }, cancelled)
            val out = File(work, "espeak")
            out.deleteRecursively()
            out.mkdirs()
            extract(part, out)
            part.delete()
            val dir = out.walkTopDown().maxDepth(3).firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            if (dir != null) dir to null
            else null to AppLang.t("بستهٔ espeak-ng-data معتبر نبود.", "The espeak-ng-data package wasn't valid.")
        } catch (e: Exception) {
            part.delete()
            null to (AppLang.t("دانلود espeak-ng-data ناموفق بود: ", "Downloading espeak-ng-data failed: ") + (e.message ?: ""))
        }
    }

    /** مدل خام Piper (onnx + json) را به قالب sherpa تبدیل و نصب می‌کند. null = موفق. فایل‌های ورودی حذف نمی‌شوند. */
    fun installRaw(ctx: Context, onnx: File, json: File, id: String, cancelled: () -> Boolean = { false }): String? {
        val name = safeName(id)
        val tmp = File(root(ctx), "$name.tmp")
        return try {
            tmp.deleteRecursively()
            tmp.mkdirs()
            val (data, err) = espeakSource(ctx, tmp, cancelled)
            if (data == null) return err
            val conv = File(tmp, "out")
            val e = PiperConvert.convert(onnx, json, data, conv)
            if (e != null) return e
            finishInstall(ctx, conv, name)
        } catch (e: Exception) {
            AppLang.t("نصب مدل ناموفق بود: ", "Installing the model failed: ") + (e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun downloadRawPiper(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        val dir = File(ctx.cacheDir, "tts_dl").apply { mkdirs() }
        val id = safeName(v.id)
        val onnx = File(dir, "$id.onnx")
        val js = File(dir, "$id.onnx.json")
        onnx.delete(); js.delete()
        try {
            var last = AppLang.t("دانلود ناموفق بود", "Download failed")
            var ok = false
            try {
                SpeechModels.downloadFrom(v.jsonUrl!!, js, { _, _ -> }, cancelled)
            } catch (e: IOException) {
                return (e.message ?: last)
            }
            for (url in v.urls) {
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
                try {
                    SpeechModels.downloadFrom(url, onnx, onProgress, cancelled)
                    ok = true
                    break
                } catch (e: IOException) {
                    last = e.message ?: last
                    onnx.delete()
                }
            }
            if (!ok) return last
            return installRaw(ctx, onnx, js, id, cancelled)
        } finally {
            onnx.delete(); js.delete()
        }
    }

    /** پوشهٔ کامل مدل (فایل به فایل؛ مثل مخزن‌های Hugging Face). */
    private fun downloadFolder(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        val name = safeName(v.id)
        val tmp = File(root(ctx), "$name.tmp")
        try {
            tmp.deleteRecursively()
            tmp.mkdirs()
            val base = tmp.canonicalPath + File.separator
            val total = v.folderFiles.sumOf { it.size }
            var done = 0L
            for (rf in v.folderFiles) {
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
                val target = File(tmp, rf.rel)
                if (!target.canonicalPath.startsWith(base)) return AppLang.t("مسیر نامعتبر در مخزن", "Invalid path in the repository")
                target.parentFile?.mkdirs()
                target.delete()
                val before = done
                SpeechModels.downloadFrom(rf.url, target, { d, _ -> onProgress(before + d, total) }, cancelled)
                done += if (rf.size > 0) rf.size else target.length()
            }
            return finishInstall(ctx, tmp, name)
        } catch (e: IOException) {
            return e.message ?: AppLang.t("دانلود ناموفق بود", "Download failed")
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** وارد کردن دستی بایگانی (tar.bz2 / tar.gz / zip). null = موفق. */
    fun importArchive(ctx: Context, input: InputStream): String? {
        val part = File(root(ctx), "imported.part")
        return try {
            FileOutputStream(part).use { input.copyTo(it) }
            installArchive(ctx, part, "imported")
        } catch (e: Exception) {
            part.delete()
            AppLang.t("وارد کردن مدل ناموفق بود: ", "Importing the model failed: ") + (e.message ?: "")
        }
    }

    /**
     * وارد کردن فایل‌های انتخاب‌شده توسط کاربر (کپی‌هایی در حافظهٔ موقت با نام اصلی؛ همه حذف می‌شوند):
     *  • بایگانی (tar.bz2 / tar.gz / zip) ← نصب مدل؛
     *  • x.onnx + x.onnx.json ← مدل خام Piper، تبدیل و نصب؛
     *  • یک .onnx با نام hifigan / vocos / vocoder ← وکودر Matcha.
     * null = موفق.
     */
    fun importFiles(ctx: Context, files: List<File>): String? {
        try {
            val archive = files.firstOrNull { TtsModelRepos.isArchive(it.name) }
            if (archive != null) return installArchive(ctx, archive, "imported")
            val onnx = files.firstOrNull { it.name.endsWith(".onnx", true) }
            val json = files.firstOrNull { it.name.endsWith(".json", true) }
            if (onnx != null && json != null) return installRaw(ctx, onnx, json, onnx.name.removeSuffix(".onnx"))
            if (onnx != null && TtsModelRepos.isVocoderName(onnx.name)) {
                val dest = File(vocoderDir(ctx), safeName(onnx.name))
                onnx.copyTo(dest, overwrite = true)
                release()
                return null
            }
            if (onnx != null) return AppLang.t(
                "برای مدل خام Piper فایل .onnx.json همراهش را هم انتخاب کنید (هر دو را با هم).",
                "For a raw Piper model, select its .onnx.json file too (both together)."
            )
            return AppLang.t(
                "قالب فایل پشتیبانی نمی‌شود. بستهٔ tar.bz2 / tar.gz / zip، یا فایل‌های .onnx + .onnx.json، یا یک وکودر .onnx.",
                "Unsupported file. Use a tar.bz2 / tar.gz / zip package, .onnx + .onnx.json files, or a .onnx vocoder."
            )
        } catch (e: Exception) {
            return AppLang.t("وارد کردن مدل ناموفق بود: ", "Importing the model failed: ") + (e.message ?: e.javaClass.simpleName)
        } finally {
            files.forEach { it.delete() }
        }
    }

    /** بایگانی را باز، اعتبارسنجی و در root/[name] نصب می‌کند؛ فایل [archive] همیشه حذف می‌شود. */
    fun installArchive(ctx: Context, archive: File, name: String): String? {
        val safe = safeName(name)
        val tmp = File(root(ctx), "$safe.tmp")
        try {
            tmp.deleteRecursively()
            tmp.mkdirs()
            extract(archive, tmp)
            return finishInstall(ctx, tmp, safe)
        } catch (e: Exception) {
            return AppLang.t("نصب مدل ناموفق بود: ", "Installing the model failed: ") + (e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.deleteRecursively()
            archive.delete()
        }
    }

    /** پوشهٔ بازشدهٔ [tmp] را اعتبارسنجی می‌کند و در root/[name] می‌گذارد. null = موفق. */
    private fun finishInstall(ctx: Context, tmp: File, name: String): String? {
        val found = locate(tmp)
            ?: return AppLang.t(
                "این بسته مدل گفتار sherpa-onnx نیست (باید .onnx و tokens.txt داشته باشد؛ برای مدل خام Piper فایل .onnx.json را هم انتخاب کنید).",
                "This isn't a sherpa-onnx speech model package (it needs an .onnx and tokens.txt; for a raw Piper model select its .onnx.json too)."
            )
        if (found.kind == Kind.VITS && looksLikePiper(found)) {
            return AppLang.t("پوشهٔ espeak-ng-data در بسته نیست؛ بستهٔ کامل vits-piper-… را بگیرید.", "The espeak-ng-data folder is missing; get the full vits-piper-… package.")
        }
        val src = found.onnx.parentFile ?: tmp
        // «imported» نام پوشهٔ داخل بسته را می‌گیرد (برای تشخیص خانواده و نمایش بهتر)
        var finalName = name
        if (name == "imported" && src != tmp && !src.name.endsWith(".tmp") && src.name != "out") finalName = safeName(src.name)
        val dest = File(root(ctx), finalName)
        dest.deleteRecursively()
        if (!src.renameTo(dest)) src.copyRecursively(dest, overwrite = true)
        release()
        val ready = resolve(ctx, locate(dest))
        if (!usable(ready)) {
            return if (ready?.kind == Kind.MATCHA) vocoderMissingMessage()
            else AppLang.t("مدل نصب شد ولی فایل‌های لازم خانواده‌اش کامل نیست.", "The model is installed but its family's required files are incomplete.")
        }
        // صدای تازه‌نصب‌شده فعال می‌شود (کاربر همین را خواسته است)
        prefs(ctx).edit().putString("selected", finalName).apply()
        return null
    }

    private fun extract(archive: File, dest: File) {
        val base = dest.canonicalPath + File.separator
        fun target(entryName: String): File {
            val out = File(dest, entryName)
            if (!out.canonicalPath.startsWith(base)) throw IOException(AppLang.t("مسیر نامعتبر در بایگانی", "Invalid path in the archive"))
            return out
        }
        val head = ByteArray(3)
        FileInputStream(archive).use { it.read(head) }
        val isZip = head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        val raw = BufferedInputStream(FileInputStream(archive))
        raw.use { r ->
            if (isZip) {
                ZipInputStream(r).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val out = target(e.name)
                        if (e.isDirectory) out.mkdirs() else {
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { z.copyTo(it) }
                        }
                        z.closeEntry()
                        e = z.nextEntry
                    }
                }
                return
            }
            val stream: InputStream = when {
                head[0] == 'B'.code.toByte() && head[1] == 'Z'.code.toByte() && head[2] == 'h'.code.toByte() -> BZip2CompressorInputStream(r)
                head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() -> GZIPInputStream(r)
                else -> throw IOException(AppLang.t("قالب فایل شناخته نشد (tar.bz2 / tar.gz / zip)", "Unknown file format (tar.bz2 / tar.gz / zip)"))
            }
            TarArchiveInputStream(stream).use { t ->
                var e = t.nextEntry
                while (e != null) {
                    val out = target(e.name)
                    if (e.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { t.copyTo(it) }
                    }
                    e = t.nextEntry
                }
            }
        }
    }

    /** متن وضعیت برای صفحهٔ تنظیمات. */
    /**
     * اگر موتور داخل برنامه نسخهٔ 2.x باشد (بدون espeak-ng) Piper از ابتدا کنار گذاشته می‌شود تا کاربر
     * تا آخر نرود و صدای خالی بشنود. null = مشکلی نیست.
     */
    fun engineBlocked(): String? {
        val v = com.example.persianfontkeyboard.translate.SherpaDiagnostics.engineVersion() ?: return null
        if (!v.startsWith("2.")) return null
        return AppLang.t(
            "⛔ موتور داخل این نسخهٔ برنامه sherpa-onnx $v است و espeak-ng ندارد؛ Piper آفلاین صدا نمی‌سازد (متن با موتور گوشی خوانده می‌شود). برنامه را با نسخهٔ ۱٫۱۳ دوباره بسازید.",
            "⛔ This build's engine is sherpa-onnx $v, which has no espeak-ng; offline Piper can't produce audio (the phone engine reads the text). Rebuild the app with 1.13.x."
        )
    }

    fun statusText(ctx: Context): String {
        val lib = libraryPresent()
        val f = current(ctx)
        val sb = StringBuilder()
        engineBlocked()?.let { sb.append(it).append('\n') }
        sb.append(
            if (lib) AppLang.t("✅ کتابخانهٔ موتور آفلاین (sherpa-onnx) همراه برنامه است.", "✅ The offline engine library (sherpa-onnx) is bundled.")
            else AppLang.t("❌ کتابخانهٔ موتور آفلاین (sherpa-onnx) در این نسخه نیست؛ فقط حالت سرور کار می‌کند. (علت دقیق: «جداسازی صدا برای دوبلهٔ پیشرفته ← عیب‌یابی موتور گفتار»)", "❌ The offline engine library (sherpa-onnx) isn't in this build; only server mode works. (Exact reason: “Voice separation for advanced dubbing → Diagnose the speech engine”)")
        )
        sb.append('\n')
        sb.append(
            if (f != null) AppLang.t("✅ مدل صدا آماده است: ${f.onnx.name} (${kindLabel(f.kind)})", "✅ Voice model ready: ${f.onnx.name} (${kindLabel(f.kind)})")
            else AppLang.t("⬇ هنوز مدل صدا نصب نشده؛ دانلود کنید یا فایل مدل را انتخاب کنید.", "⬇ No voice model is installed yet; download it or choose a model file.")
        )
        return sb.toString()
    }

    // ───────────────────────── ساخت صدا ─────────────────────────

    private val lock = Any()
    private var engine: Any? = null
    private var engineKey: String = ""

    fun release() {
        synchronized(lock) {
            try { engine?.let { it.javaClass.getMethod("release").invoke(it) } } catch (_: Throwable) { }
            engine = null
            engineKey = ""
        }
    }

    private fun newObj(simple: String): Any = Class.forName(PKG + simple).getDeclaredConstructor().newInstance()

    private fun setProp(o: Any, name: String, v: Any?) {
        val setter = "set" + name.replaceFirstChar { it.uppercase() }
        val m = o.javaClass.methods.firstOrNull { it.name == setter && it.parameterTypes.size == 1 } ?: return
        m.invoke(o, v)
    }

    private fun getProp(o: Any, name: String): Any? {
        val getter = "get" + name.replaceFirstChar { it.uppercase() }
        return o.javaClass.getMethod(getter).invoke(o)
    }

    /**
     * فهرست lexiconها برای Kokoro/Matcha. بستهٔ چندزبانهٔ v1.1 هر دو lexicon-us-en و lexicon-gb-en را دارد؛
     * مستندات رسمی فقط یکی از آن‌ها را می‌دهد (دوتایی دادنشان تلفظ‌ها را قاطی می‌کند)، پس us را نگه می‌داریم.
     */
    internal fun chooseLexicons(all: List<File>): List<File> =
        if (all.any { it.name.contains("us-en") }) all.filterNot { it.name.contains("gb-en") } else all

    private fun engineFor(f: Found): Any {
        val result: Any = synchronized(lock) {
            val key = f.onnx.absolutePath + "|" + f.onnx.length() + "|" + (f.vocoder?.absolutePath ?: "")
            val cur = engine
            if (cur != null && engineKey == key) {
                cur
            } else {
                release()
                val model = newObj("OfflineTtsModelConfig")
                val joinLex = chooseLexicons(f.lexicons).takeIf { it.isNotEmpty() }?.joinToString(",") { it.absolutePath }
                when (f.kind) {
                    Kind.PIPER, Kind.VITS -> {
                        val vits = newObj("OfflineTtsVitsModelConfig")
                        setProp(vits, "model", f.onnx.absolutePath)
                        setProp(vits, "tokens", f.tokens.absolutePath)
                        setProp(vits, "dataDir", f.data?.absolutePath ?: "")
                        f.lexicon?.let { setProp(vits, "lexicon", it.absolutePath) }
                        if (f.kind == Kind.VITS) f.dictDir?.let { setProp(vits, "dictDir", it.absolutePath) }
                        setProp(model, "vits", vits)
                    }
                    Kind.KOKORO -> {
                        val k = newObj("OfflineTtsKokoroModelConfig")
                        setProp(k, "model", f.onnx.absolutePath)
                        setProp(k, "voices", f.voices?.absolutePath ?: "")
                        setProp(k, "tokens", f.tokens.absolutePath)
                        f.data?.let { setProp(k, "dataDir", it.absolutePath) }
                        f.dictDir?.let { setProp(k, "dictDir", it.absolutePath) }
                        joinLex?.let { setProp(k, "lexicon", it) }
                        setProp(model, "kokoro", k)
                    }
                    Kind.MATCHA -> {
                        val m = newObj("OfflineTtsMatchaModelConfig")
                        setProp(m, "acousticModel", f.onnx.absolutePath)
                        setProp(m, "vocoder", f.vocoder?.absolutePath ?: "")
                        setProp(m, "tokens", f.tokens.absolutePath)
                        f.data?.let { setProp(m, "dataDir", it.absolutePath) }
                        f.dictDir?.let { setProp(m, "dictDir", it.absolutePath) }
                        joinLex?.let { setProp(m, "lexicon", it) }
                        setProp(model, "matcha", m)
                    }
                    Kind.KITTEN -> {
                        val k = newObj("OfflineTtsKittenModelConfig")
                        setProp(k, "model", f.onnx.absolutePath)
                        setProp(k, "voices", f.voices?.absolutePath ?: "")
                        setProp(k, "tokens", f.tokens.absolutePath)
                        f.data?.let { setProp(k, "dataDir", it.absolutePath) }
                        setProp(model, "kitten", k)
                    }
                }
                setProp(model, "numThreads", Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
                setProp(model, "debug", false)
                setProp(model, "provider", "cpu")
                val cfg = newObj("OfflineTtsConfig")
                setProp(cfg, "model", model)
                // قاعده‌های نرمال‌سازی (اعداد، تاریخ، تلفن؛ مدل‌های چینی و Kokoro چندزبانه) روی تنظیمات «سطح بالا» می‌روند،
                // نه روی تنظیمات خانوادهٔ مدل؛ در مستندات رسمی --tts-rule-fsts / --tts-rule-fars
                if (f.ruleFsts.isNotEmpty()) setProp(cfg, "ruleFsts", f.ruleFsts.joinToString(",") { it.absolutePath })
                if (f.ruleFars.isNotEmpty()) setProp(cfg, "ruleFars", f.ruleFars.joinToString(",") { it.absolutePath })
                val ttsClass = Class.forName(PKG + "OfflineTts")
                val two = ttsClass.constructors.firstOrNull { it.parameterTypes.size == 2 && it.parameterTypes[1].simpleName == "OfflineTtsConfig" }
                val created: Any = if (two != null) two.newInstance(null, cfg)
                else ttsClass.constructors.first { it.parameterTypes.size == 1 }.newInstance(cfg)
                engine = created
                engineKey = key
                created
            }
        }
        return result
    }

    // ───────────────────────── گوینده (چندگوینده‌ها: Kokoro، Kitten، برخی Piper/VITS) ─────────────────────────

    private fun numSpeakersOf(tts: Any): Int = try {
        val m = tts.javaClass.methods.firstOrNull { (it.name == "numSpeakers" || it.name == "getNumSpeakers") && it.parameterTypes.isEmpty() }
        (m?.invoke(tts) as? Number)?.toInt() ?: 0
    } catch (_: Throwable) {
        0
    }

    /** تعداد گوینده‌های مدل (۰ = نامعلوم). موتور را می‌سازد؛ روی نخ پس‌زمینه صدا بزنید. */
    fun speakerCount(f: Found): Int = try { numSpeakersOf(engineFor(f)) } catch (_: Throwable) { 0 }

    fun speakerOf(ctx: Context, name: String): Int = prefs(ctx).getInt("sid_$name", 0).coerceAtLeast(0)

    fun setSpeaker(ctx: Context, name: String, sid: Int) {
        prefs(ctx).edit().putInt("sid_$name", sid.coerceAtLeast(0)).apply()
    }

    private fun speakerFor(ctx: Context, f: Found): Int = speakerOf(ctx, folderName(f))

    /** نتیجهٔ خام ساخت صدا: [error] != null یعنی استثنا؛ [samples] خالی/null یعنی موتور صدایی نساخت. */
    class Raw(val samples: FloatArray?, val sampleRate: Int, val error: String?) {
        val empty: Boolean get() = error == null && (samples == null || samples.isEmpty() || sampleRate <= 0)
    }

    /** همان generate موتور، بدون نوشتن فایل. مسدودکننده است. */
    private fun generateRaw(f: Found, text: String, rate: Float, sid: Int = 0): Raw {
        // کل کار زیر قفل: اگر وسط آن صدا عوض یا پاک شود، موتور بومیِ آزادشده برنامه را می‌بندد
        return synchronized(lock) {
          try {
            val tts = engineFor(f)
            val speed = rate.coerceIn(0.3f, 3f)
            val gen = tts.javaClass.getMethod("generate", String::class.java, Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val n = numSpeakersOf(tts)
            val speaker = if (n > 0) sid.coerceIn(0, n - 1) else sid.coerceAtLeast(0)
            val audio = gen.invoke(tts, text, speaker, speed) ?: return Raw(null, 0, null)
            @Suppress("UNCHECKED_CAST")
            val samples = getProp(audio, "samples") as FloatArray
            val sr = (getProp(audio, "sampleRate") as Number).toInt()
            Raw(samples, sr, null)
        } catch (e: Throwable) {
            release()
            val c = (e as? InvocationTargetException)?.targetException ?: e
            Raw(null, 0, AppLang.t("خطا در Piper آفلاین: ", "Offline Piper error: ") + (c.message ?: c.javaClass.simpleName))
          }
        }
    }

    /** آیا این مدل صدای فارسی است؟ (نام فایل مثل fa_IR-gyro-medium.onnx) */
    private fun isPersianVoice(f: Found): Boolean = f.onnx.name.startsWith("fa_") || f.onnx.name.startsWith("fa-")

    /**
     * متن را با مدل آفلاین به فایل WAV (۱۶بیتی تک‌کاناله) می‌نویسد. null = موفق، وگرنه پیام خطا. مسدودکننده است.
     * اگر صدای فارسی برای متن لاتین صدای خالی داد، یک بار با متن تبدیل‌شده به خط فارسی ([LatinToPersian]) دوباره تلاش می‌شود.
     */
    fun synth(ctx: Context, text: String, rate: Float, out: File): String? {
        if (!libraryPresent()) {
            return AppLang.t(
                "کتابخانهٔ Piper آفلاین (sherpa-onnx) در این نسخهٔ برنامه نیست.",
                "The offline Piper library (sherpa-onnx) isn't in this build."
            )
        }
        engineBlocked()?.let { return it }
        ensureBundled(ctx)
        val f = current(ctx) ?: return AppLang.t(
            "مدل صدای Piper روی گوشی نصب نیست (در «موتور گفتار» دانلودش کنید).",
            "No Piper voice model is installed on the phone (download it in “Speech engine”)."
        )
        val sid = speakerFor(ctx, f)
        var r = generateRaw(f, text, rate, sid)
        if (r.empty && isPersianVoice(f) && LatinToPersian.hasLatin(text)) {
            r = generateRaw(f, LatinToPersian.convert(text), rate, sid)
        }
        if (r.error != null) return r.error
        if (r.empty) return emptyAudioMessage()
        return try {
            writeWav(out, r.samples!!, r.sampleRate)
            null
        } catch (e: Throwable) {
            AppLang.t("نوشتن فایل صدا ناموفق بود: ", "Writing the audio file failed: ") + (e.message ?: e.javaClass.simpleName)
        }
    }

    /** مدل یک صدای نصب‌شده با نام پوشه‌اش (null = نیست یا ناقص). */
    fun foundFor(ctx: Context, name: String): Found? =
        resolve(ctx, locate(File(root(ctx), name)))?.takeIf { usable(it) }

    /** نتیجهٔ آخرین آزمایش را نگه می‌دارد تا بدون اجرای دوباره در عیب‌یابی و نوار سلامت دیده شود. */
    private fun recordTest(ctx: Context, ok: Boolean, info: String) {
        prefs(ctx).edit()
            .putLong("selftest_time", System.currentTimeMillis())
            .putBoolean("selftest_ok", ok)
            .putString("selftest_info", info)
            .apply()
    }

    /** «آخرین آزمایش: ✅ ۲۰۲۶-۱۲-۱۹ ۱۴:۰۲ (…)» یا null اگر هرگز آزمایشی نشده. */
    fun lastSelfTest(ctx: Context): String? {
        val t = prefs(ctx).getLong("selftest_time", 0L)
        if (t <= 0L) return null
        val ok = prefs(ctx).getBoolean("selftest_ok", false)
        val info = prefs(ctx).getString("selftest_info", "").orEmpty()
        val whenText = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(t))
        return AppLang.t("آخرین آزمایش: ", "Last test: ") + (if (ok) "✅ " else "❌ ") + whenText + (if (info.isNotEmpty()) " ($info)" else "")
    }

    /** نوار سلامت یک‌خطی برای بالای بخش Piper: نسخهٔ موتور · مدل فعال · آخرین آزمایش. */
    fun healthLine(ctx: Context): String {
        val ver = com.example.persianfontkeyboard.translate.SherpaDiagnostics.engineVersion()
        val model = try { current(ctx)?.onnx?.name?.removeSuffix(".onnx") } catch (_: Throwable) { null }
        val parts = ArrayList<String>()
        parts.add(AppLang.t("موتور ", "Engine ") + (ver ?: "؟"))
        parts.add(AppLang.t("مدل ", "Model ") + (model ?: AppLang.t("نصب نیست", "not installed")))
        parts.add(lastSelfTest(ctx) ?: AppLang.t("هنوز آزمایش نشده", "not tested yet"))
        return parts.joinToString(" · ")
    }

    /**
     * بررسی سریع پس از نصب مدل: یک جملهٔ کوتاه ساخته می‌شود. null = سالم، وگرنه پیام مشکل (برای نمایش فوری به کاربر).
     * [name] = صدایی که تازه نصب شده؛ null = صدای فعال. مسدودکننده است؛ روی نخ پس‌زمینه صدا بزنید.
     */
    fun quickCheck(ctx: Context, name: String? = null): String? {
        engineBlocked()?.let { return it }
        if (!libraryPresent()) return null // مشکل کتابخانه است، نه مدل؛ وضعیت بالای صفحه همین را می‌گوید
        val f = (if (name != null) foundFor(ctx, name) else current(ctx)) ?: return null
        val text = if (isPersianVoice(f)) "سلام" else "Hello"
        val r = generateRaw(f, text, 1f, speakerFor(ctx, f))
        val bad = r.error ?: if (r.empty) emptyAudioMessage() else null
        recordTest(ctx, bad == null, AppLang.t("بررسی پس از نصب · ", "post-install check · ") + f.onnx.name.removeSuffix(".onnx"))
        return bad
    }

    /**
     * آزمایش کامل موتور آفلاین روی همهٔ صداهای نصب‌شده (هر کدام یک جمله؛ برای صدای فارسی یک آوانگاری لاتین هم)؛
     * گزارش متنی برمی‌گرداند (برای دیالوگ و کپی) و نتیجه را برای نمایش بعدی ذخیره می‌کند.
     * [wavOut]: نمونهٔ اولین جملهٔ سالمِ صدای فعال برای «پخش نمونه».
     * مسدودکننده است؛ روی نخ پس‌زمینه صدا بزنید.
     */
    fun selfTest(ctx: Context, wavOut: File? = null): String {
        val sb = StringBuilder()
        val ver = com.example.persianfontkeyboard.translate.SherpaDiagnostics.engineVersion()
        sb.append(AppLang.t("نسخهٔ sherpa-onnx: ", "sherpa-onnx version: ")).append(ver ?: AppLang.t("نامشخص", "unknown")).append('\n')
        if (ver != null && ver.startsWith("2.")) {
            sb.append(AppLang.t(
                "❌ نسخهٔ ۲٫x espeak-ng ندارد؛ Piper صدا نمی‌سازد. برنامه را با نسخهٔ ۱٫۱۳ بسازید.\n",
                "❌ Version 2.x has no espeak-ng; Piper can't produce audio. Rebuild with 1.13.x.\n"
            ))
            recordTest(ctx, false, "sherpa-onnx $ver")
        }
        if (!libraryPresent()) {
            sb.append(AppLang.t("❌ کلاس OfflineTts در این بیلد نیست.", "❌ OfflineTts is not in this build."))
            recordTest(ctx, false, AppLang.t("کتابخانه در بیلد نیست", "library not in this build"))
            return sb.toString().trim()
        }
        ensureBundled(ctx)
        val active = selectedName(ctx)
        val names = installed(ctx).sortedBy { if (it == active) 0 else 1 }
        if (names.isEmpty()) {
            sb.append(AppLang.t("❌ مدل صدا نصب نیست.", "❌ No voice model is installed."))
            recordTest(ctx, false, AppLang.t("مدلی نصب نیست", "no model installed"))
            return sb.toString().trim()
        }
        var allOk = !(ver != null && ver.startsWith("2."))
        var wavDone = false
        for (name in names) {
            val f = foundFor(ctx, name) ?: continue
            sb.append('\n').append(if (name == active) "▶ " else "• ").append(name)
                .append(if (name == active) AppLang.t(" (فعال)", " (active)") else "").append('\n')
            sb.append(AppLang.t("خانواده: ", "Family: ")).append(kindLabel(f.kind))
            if (f.kind == Kind.PIPER) sb.append(" · espeak-ng-data ✅")
            if (f.kind == Kind.MATCHA) sb.append(AppLang.t(" · وکودر: ", " · vocoder: ")).append(f.vocoder?.name ?: "❌")
            sb.append('\n')
            val cases = if (isPersianVoice(f)) listOf(
                AppLang.t("جملهٔ فارسی", "Persian sentence") to "سلام، این یک آزمایش است.",
                AppLang.t("آوانگاری لاتین", "Latin transcription") to "ahura mazdaa"
            ) else listOf(
                AppLang.t("جملهٔ آزمایشی", "Test sentence") to "Hello, this is a test."
            )
            for ((idx, c) in cases.withIndex()) {
                val (title, text) = c
                val t0 = System.currentTimeMillis()
                val r = generateRaw(f, text, 1f, speakerFor(ctx, f))
                val ms = System.currentTimeMillis() - t0
                sb.append(title).append(": ")
                when {
                    r.error != null -> sb.append("❌ ").append(r.error)
                    r.empty -> sb.append("❌ ").append(AppLang.t("صدای خالی", "empty audio"))
                    else -> {
                        if (wavOut != null && !wavDone && name == active && idx == 0) {
                            try { writeWav(wavOut, r.samples!!, r.sampleRate); wavDone = true } catch (_: Throwable) { }
                        }
                        val n = r.samples!!.size
                        val sec = n.toFloat() / r.sampleRate
                        sb.append("✅ ").append(n).append(AppLang.t(" نمونه، ", " samples, "))
                            .append(r.sampleRate).append(" Hz, ")
                            .append(String.format(java.util.Locale.US, "%.1f", sec)).append(AppLang.t(" ثانیه، ساخت در ", " s, built in "))
                            .append(ms).append(" ms")
                    }
                }
                sb.append('\n')
                // جملهٔ اصلی هر صدا باید سالم باشد؛ آوانگاری لاتین راه جایگزین دارد و حساب نمی‌شود
                if (idx == 0 && (r.error != null || r.empty)) allOk = false
            }
        }
        recordTest(ctx, allOk, AppLang.t("${names.size} صدا · موتور ${ver ?: "؟"}", "${names.size} voice(s) · engine ${ver ?: "?"}"))
        return sb.toString().trim()
    }

    /**
     * پیام «صدای خالی». علت رایج: بیلدی که با sherpa-onnx نسخهٔ 2.x ساخته شده (از 2.0 به بعد espeak-ng حذف شده و
     * مدل‌های Piper بدون آن فقط صدای خالی می‌دهند) یا متنی که هیچ واجی از آن درنیامد.
     */
    private fun emptyAudioMessage(): String = AppLang.t(
        "موتور آفلاین صدایی نساخت. (اگر همیشه این پیام را می‌بینید: بیلد با sherpa-onnx نسخهٔ ۲٫x ساخته شده که espeak-ng ندارد؛ برنامه را با نسخهٔ ۱٫۱۳ دوباره بسازید. اگر فقط با بعضی متن‌ها است: متن را ساده‌تر بنویسید.)",
        "The offline engine produced no audio. (If you always see this: the build uses sherpa-onnx 2.x, which has no espeak-ng; rebuild the app with 1.13.x. If only some texts fail: simplify the text.)"
    )

    private fun writeWav(out: File, samples: FloatArray, sampleRate: Int) {
        val dataLen = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        buf.put("data".toByteArray()).putInt(dataLen)
        for (s in samples) buf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { it.write(buf.array()) }
    }
}
