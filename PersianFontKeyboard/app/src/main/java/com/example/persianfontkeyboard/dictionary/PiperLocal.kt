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

    /** پوشهٔ مدل پیداشده. [data] پوشهٔ espeak-ng-data (برای Piper لازم است). */
    class Found(val onnx: File, val tokens: File, val data: File?, val lexicon: File?)

    class Voice(val id: String, val title: String, val archive: String, val sizeMb: Int, val urls: List<String>)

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

    /** پوشهٔ مدل (با .onnx و tokens.txt) را تا عمق ۳ در [dir] پیدا می‌کند؛ نبود tokens.txt = مدل نامعتبر. */
    fun locate(dir: File, depth: Int = 0): Found? {
        if (!dir.isDirectory) return null
        val files = dir.listFiles() ?: return null
        val onnx = files.filter { it.isFile && it.name.endsWith(".onnx", true) }.minByOrNull { it.name }
        val tokens = files.firstOrNull { it.isFile && it.name == "tokens.txt" }
        if (onnx != null && tokens != null) {
            val data = files.firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            val lex = files.firstOrNull { it.isFile && it.name == "lexicon.txt" }
            return Found(onnx, tokens, data, lex)
        }
        if (depth >= 3) return null
        for (sub in files.filter { it.isDirectory }.sortedBy { it.name }) {
            locate(sub, depth + 1)?.let { return it }
        }
        return null
    }

    /** نام پوشهٔ همهٔ صداهای نصب‌شده (هر کدام کامل و قابل‌استفاده)، به ترتیب الفبا. */
    fun installed(ctx: Context): List<String> =
        root(ctx).listFiles()
            ?.filter { it.isDirectory && !it.name.endsWith(".tmp") && locate(it)?.data != null }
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
        return locate(File(root(ctx), name))?.takeIf { it.data != null }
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

    /** دانلود بایگانی مدل از چند نشانی و نصب. null = موفق. */
    fun download(ctx: Context, v: Voice, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        val part = File(root(ctx), v.archive + ".part")
        var last = AppLang.t("دانلود ناموفق بود", "Download failed")
        for (url in v.urls) {
            if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            try {
                SpeechModels.downloadFrom(url, part, onProgress, cancelled)
                prefs(ctx).edit().remove("bundled_skip_" + v.archive).apply()
                return installArchive(ctx, part, v.id)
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

    /** بایگانی را باز، اعتبارسنجی و در root/[name] نصب می‌کند؛ فایل [archive] همیشه حذف می‌شود. */
    fun installArchive(ctx: Context, archive: File, name: String): String? {
        val tmp = File(root(ctx), "$name.tmp")
        try {
            tmp.deleteRecursively()
            tmp.mkdirs()
            extract(archive, tmp)
            val found = locate(tmp)
                ?: return AppLang.t(
                    "این بسته مدل Piper با قالب sherpa-onnx نیست (باید .onnx و tokens.txt داشته باشد).",
                    "This isn't a sherpa-onnx Piper model package (it needs an .onnx and tokens.txt)."
                )
            if (found.data == null) {
                return AppLang.t("پوشهٔ espeak-ng-data در بسته نیست؛ بستهٔ کامل vits-piper-… را بگیرید.", "The espeak-ng-data folder is missing; get the full vits-piper-… package.")
            }
            val dest = File(root(ctx), name)
            dest.deleteRecursively()
            val src = found.onnx.parentFile ?: tmp
            if (!src.renameTo(dest)) src.copyRecursively(dest, overwrite = true)
            // صدای تازه‌نصب‌شده فعال می‌شود (کاربر همین را خواسته است)
            prefs(ctx).edit().putString("selected", name).apply()
            release()
            return null
        } catch (e: Exception) {
            return AppLang.t("نصب مدل ناموفق بود: ", "Installing the model failed: ") + (e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.deleteRecursively()
            archive.delete()
        }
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
    fun statusText(ctx: Context): String {
        val lib = libraryPresent()
        val f = current(ctx)
        val sb = StringBuilder()
        sb.append(
            if (lib) AppLang.t("✅ کتابخانهٔ موتور آفلاین (sherpa-onnx) همراه برنامه است.", "✅ The offline engine library (sherpa-onnx) is bundled.")
            else AppLang.t("❌ کتابخانهٔ موتور آفلاین (sherpa-onnx) در این نسخه نیست؛ فقط حالت سرور کار می‌کند. (علت دقیق: «جداسازی صدا برای دوبلهٔ پیشرفته ← عیب‌یابی موتور گفتار»)", "❌ The offline engine library (sherpa-onnx) isn't in this build; only server mode works. (Exact reason: “Voice separation for advanced dubbing → Diagnose the speech engine”)")
        )
        sb.append('\n')
        sb.append(
            if (f != null) AppLang.t("✅ مدل صدا آماده است: ${f.onnx.name}", "✅ Voice model ready: ${f.onnx.name}")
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

    private fun engineFor(f: Found): Any {
        val result: Any = synchronized(lock) {
            val key = f.onnx.absolutePath + "|" + f.onnx.length()
            val cur = engine
            if (cur != null && engineKey == key) {
                cur
            } else {
                release()
                val vits = newObj("OfflineTtsVitsModelConfig")
                setProp(vits, "model", f.onnx.absolutePath)
                setProp(vits, "tokens", f.tokens.absolutePath)
                setProp(vits, "dataDir", f.data?.absolutePath ?: "")
                f.lexicon?.let { setProp(vits, "lexicon", it.absolutePath) }
                val model = newObj("OfflineTtsModelConfig")
                setProp(model, "vits", vits)
                setProp(model, "numThreads", Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
                setProp(model, "debug", false)
                setProp(model, "provider", "cpu")
                val cfg = newObj("OfflineTtsConfig")
                setProp(cfg, "model", model)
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

    /** متن را با مدل آفلاین به فایل WAV (۱۶بیتی تک‌کاناله) می‌نویسد. null = موفق، وگرنه پیام خطا. مسدودکننده است. */
    fun synth(ctx: Context, text: String, rate: Float, out: File): String? {
        if (!libraryPresent()) {
            return AppLang.t(
                "کتابخانهٔ Piper آفلاین (sherpa-onnx) در این نسخهٔ برنامه نیست.",
                "The offline Piper library (sherpa-onnx) isn't in this build."
            )
        }
        ensureBundled(ctx)
        val f = current(ctx) ?: return AppLang.t(
            "مدل صدای Piper روی گوشی نصب نیست (در «موتور گفتار» دانلودش کنید).",
            "No Piper voice model is installed on the phone (download it in “Speech engine”)."
        )
        return try {
            val tts = engineFor(f)
            val speed = rate.coerceIn(0.3f, 3f)
            val gen = tts.javaClass.getMethod("generate", String::class.java, Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val audio = synchronized(lock) { gen.invoke(tts, text, 0, speed) }
                ?: return emptyAudioMessage()
            @Suppress("UNCHECKED_CAST")
            val samples = getProp(audio, "samples") as FloatArray
            val sr = (getProp(audio, "sampleRate") as Number).toInt()
            if (samples.isEmpty() || sr <= 0) return emptyAudioMessage()
            writeWav(out, samples, sr)
            null
        } catch (e: Throwable) {
            release()
            val c = (e as? InvocationTargetException)?.targetException ?: e
            AppLang.t("خطا در Piper آفلاین: ", "Offline Piper error: ") + (c.message ?: c.javaClass.simpleName)
        }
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
