package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import com.example.persianfontkeyboard.TinyAsrNative
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.dictionary.SttSettings
import org.json.JSONArray

/**
 * پل میان «موتور تبدیل صدا به متن» و «ترجمهٔ زنده».
 *
 * تا پیش از این، ترجمهٔ زنده فقط مدل‌های داخلی (Vosk / Whisper)، sherpa-onnx و سرویس ابری را می‌دید؛
 * فایل‌هایی که کاربر در «موتور تبدیل صدا به متن» دانلود یا دستی اضافه می‌کرد (مثلاً مدل‌های tinyasr با پسوند .tzf،
 * یا Whisper / Vosk وارد‌شده) در فهرست «مدل تشخیص گفتار» نبودند. اینجا:
 *
 *  • [livePacks]: همان فایل‌های موتور STT که برای پخش زنده قابل‌استفادهاند؛
 *  • [STT_SELECTED]: گزینهٔ «مدل انتخاب‌شده در موتور تبدیل صدا به متن»؛ هرچه آنجا تیک خورده (یا خودکار) به کار می‌رود؛
 *  • [PackRecognizers]: ساخت تشخیص‌گر زنده برای هر نوع فایل (Vosk، Whisper، tinyasr).
 */
object LiveSpeechSources {

    /** شناسهٔ ذخیره‌شده در تنظیمات: «همان مدلی که در موتور تبدیل صدا به متن انتخاب شده است». */
    const val STT_SELECTED = "stt:selected"

    /** پیشوند شناسهٔ فایل‌های موتور STT که مستقل از انتخاب آن صفحه برگزیده می‌شوند. */
    const val PACK_PREFIX = "pack:"

    /** چیزی که تشخیص گفتار با آن ساخته می‌شود: دقیقاً یکی از سه مورد پر است. */
    class Source(
        val model: SpeechModels.Model? = null,
        val ext: ExtAsr? = null,
        val pack: SpeechPacks.Engine? = null
    )

    /**
     * فایل‌های موتور STT که کاربر افزوده یا دانلود کرده و روی همین دستگاه قابل اجرا هستند.
     * مدل‌های داخلی برنامه (Vosk / Whisper فهرست) اینجا نمی‌آیند چون پیش‌تر در فهرست ترجمهٔ زنده هستند.
     */
    fun livePacks(c: Context): List<SpeechPacks.Engine> =
        SpeechPacks.usable(c).filter {
            it.origin != SpeechPacks.Origin.BUILTIN &&
                // مدل‌های sherpa پیش‌تر از راه ExtAsrRegistry در همین فهرست هستند؛ اینجا دوباره نیامدند تا تکراری نشوند
                it.kind != SpeechPacks.Kind.SHERPA &&
                SpeechPacks.problem(c, it) == null &&
                (it.kind != SpeechPacks.Kind.WHISPER || WhisperNative.available)
        }

    fun livePack(c: Context, id: String): SpeechPacks.Engine? = livePacks(c).firstOrNull { it.id == id }

    /**
     * بهترین موتور میان آنچه در «موتور تبدیل صدا به متن» انتخاب شده (یا همه، در حالت خودکار)
     * برای زبان گفتار فیلم. روی نخ اصلی هم می‌توان صدا زد (همگام‌سازی پوشهٔ assets را انجام نمی‌دهد).
     */
    fun sttSelected(c: Context, speechLang: String): SpeechPacks.Engine? =
        SpeechPacks.ranked(c, speechLang, SttSettings.packSelection(c), WhisperNative.available, sync = false).firstOrNull()

    /** موتور فهرست STT را به منبعِ قابل‌ساختِ ترجمهٔ زنده تبدیل می‌کند. */
    fun fromEngine(e: SpeechPacks.Engine): Source {
        if (e.origin == SpeechPacks.Origin.BUILTIN) {
            SpeechModels.byId(e.id)?.let { return Source(model = it) }
        }
        // مدل sherpa که در «موتور تبدیل صدا به متن» تیک خورده: با همان مسیر مدل‌های اضافی (ExtAsr.Sherpa) اجرا می‌شود
        if (e.kind == SpeechPacks.Kind.SHERPA) {
            return Source(ext = ExtAsr.Sherpa(sherpaEntry(e)))
        }
        return Source(pack = e)
    }

    /** ورودی [SherpaModels.Entry] برای یک موتور sherpa فهرست STT (بدون نیاز به Context). */
    fun sherpaEntry(e: SpeechPacks.Engine): SherpaModels.Entry =
        SherpaModels.Entry(e.sherpaId, e.title, e.langs.firstOrNull().orEmpty(), e.sizeBytes, null, null)

    /** عنوان نمایشی یک فایل موتور در فهرست انتخاب. */
    fun packTitle(e: SpeechPacks.Engine): String = "📦 " + e.title + " (" + SpeechPacks.kindLabel(e.kind) + ")"

    /** عنوان نمایشی گزینهٔ «همان مدل موتور STT»، با نام موتوری که الان انتخاب می‌شود. */
    fun sttSelectedTitle(c: Context, speechLang: String): String {
        val now = sttSelected(c, speechLang)
        val base = AppLang.t("🔗 مدل انتخاب‌شده در موتور تبدیل صدا به متن", "🔗 Model chosen in the Speech-to-text engine")
        return if (now == null) base else "$base ← ${now.title}"
    }
}

/** ساخت تشخیص‌گر زنده از فایل‌های موتور STT. */
object PackRecognizers {

    fun create(c: Context, e: SpeechPacks.Engine, speechLang: String, threads: Int, maxChars: Int): LiveRecognizer {
        val lang = speechLang.ifBlank { "auto" }
        return when (e.kind) {
            SpeechPacks.Kind.VOSK -> VoskLiveRecognizer(
                e.path,
                persian = "fa" in e.langs || (e.langs.isEmpty() && lang == "fa"),
                maxChars = maxChars
            )
            SpeechPacks.Kind.WHISPER -> WhisperLiveRecognizer(e.path, lang, threads, persian = lang == "fa", maxChars = maxChars)
            SpeechPacks.Kind.TINYASR -> TinyAsrLiveRecognizer(c, e, lang, persian = lang == "fa" || e.langs.firstOrNull() == "fa", maxChars = maxChars)
            SpeechPacks.Kind.SHERPA -> SherpaModels.createRecognizer(c, LiveSpeechSources.sherpaEntry(e), lang, threads, maxChars)
            else -> throw IllegalStateException(
                AppLang.t("این نوع فایل برای تشخیص گفتار قابل استفاده نیست.", "This file type can't be used for speech recognition.")
            )
        }
    }
}

/**
 * tinyasr (.tzf): مدل Zipformer دوزبانه. مثل Whisper دسته‌ای کار می‌کند؛ صدا در سکوت بین جمله‌ها بریده و
 * تکه‌تکه رونویسی می‌شود. هر خط خروجی مدل یک آرایهٔ JSON از کلمه‌های زمان‌دار است.
 */
class TinyAsrLiveRecognizer(
    c: Context,
    e: SpeechPacks.Engine,
    private val language: String,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    override var listener: LiveRecognizer.Listener? = null

    private val native = TinyAsrNative()
    private var handle = 0L
    private val modelLangs: List<String>
    private val chunker = EnergyChunker()

    init {
        if (!TinyAsrNative.available) {
            throw IllegalStateException(
                AppLang.t(
                    "موتور بومی tinyasr در این نسخه ساخته نشده یا دستگاه ARM64 نیست. یک مدل Vosk یا Whisper انتخاب کنید.",
                    "The native tinyasr engine isn't built into this version or the device isn't ARM64. Choose a Vosk or Whisper model."
                )
            )
        }
        val vad = SpeechPacks.vadFile(c) ?: throw IllegalStateException(
            AppLang.t(
                "فایل silero_vad.onnx هم لازم است؛ آن را در «موتور تبدیل صدا به متن» دانلود کنید.",
                "The silero_vad.onnx file is needed too; download it in the “Speech-to-text engine”."
            )
        )
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
        handle = native.nLoad(e.path, vad.absolutePath, threads)
        if (handle == 0L) {
            val why = try { native.nLastError() } catch (_: Throwable) { "" }
            throw IllegalStateException(
                AppLang.t("بارگذاری مدل tinyasr ناموفق بود", "Loading the tinyasr model failed") + if (why.isBlank()) "" else ": $why"
            )
        }
        modelLangs = native.nLangs(handle).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    override fun feed(pcm: ShortArray) {
        chunker.push(pcm)
        while (true) {
            val chunk = chunker.poll() ?: break
            transcribe(chunk)
        }
    }

    override fun restart() {
        chunker.drain()?.let { transcribe(it) }
        chunker.reset()
        chunker.resetClock()
    }

    private fun transcribe(chunk: EnergyChunker.Chunk) {
        if (!chunk.hasSpeech || handle == 0L) return
        val samples = FloatArray(chunk.pcm.size) { chunk.pcm[it] / 32768f }
        // زبان را فقط وقتی ثابت می‌کنیم که مدل همان زبان را داشته باشد؛ وگرنه همهٔ زبان‌های مدل
        val fixed = if (language != "auto" && language.lowercase() in modelLangs) language.lowercase() else null
        val bytes = native.nTranscribe(handle, samples, fixed, 0) ?: return
        val offset = chunk.startSample.toDouble() / 16_000.0
        val words = ArrayList<SubtitleSegmenter.Word>()
        // خط اول: کد زبان تشخیص‌داده‌شده؛ بقیه: آرایه‌های JSON
        for (line in String(bytes, Charsets.UTF_8).split('\n').drop(1)) {
            if (line.isBlank()) continue
            try {
                val arr = JSONArray(line)
                for (i in 0 until arr.length()) {
                    val w = arr.getJSONObject(i)
                    val text = w.optString("text", "").trim()
                    if (text.isEmpty()) continue
                    words.add(SubtitleSegmenter.Word(offset + w.optDouble("start", 0.0), offset + w.optDouble("end", 0.0), text))
                }
            } catch (_: Throwable) {
            }
        }
        if (words.isEmpty()) return
        val lines: List<SubtitleLine> = SubtitleSegmenter.fromWords(words, maxChars, persian)
        if (lines.isNotEmpty()) listener?.onFinal(lines)
    }

    override fun close() {
        if (handle != 0L) {
            try { native.nFree(handle) } catch (_: Throwable) { }
            handle = 0L
        }
    }
}
