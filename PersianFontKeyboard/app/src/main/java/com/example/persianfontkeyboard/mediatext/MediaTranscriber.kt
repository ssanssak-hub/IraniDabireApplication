package com.example.persianfontkeyboard.mediatext

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioExtractor
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import com.example.persianfontkeyboard.TinyAsrNative
import com.example.persianfontkeyboard.VoskEngine
import com.example.persianfontkeyboard.WhisperEngine
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.dictionary.SttRecognizers
import com.example.persianfontkeyboard.translate.LiveRecognizer
import com.example.persianfontkeyboard.translate.SherpaModels
import org.json.JSONArray
import java.io.File

/**
 * تبدیل فایل صوتی/تصویری (هر قالبی که FFmpeg بخواند) به خط‌های متن زمان‌دار، مستقیم و بدون نیاز به پخش.
 *
 * موتور تشخیص گفتار همان موتوری است که در «موتور تبدیل صدا به متن» (فرهنگ واژگان) انتخاب شده
 * ([SttRecognizers.ranked]: tinyasr، Whisper و Vosk)؛ اگر موتور اول متنی نداد، موتور بعدی امتحان می‌شود.
 * همهٔ توابع مسدودکننده‌اند و باید روی نخ پس‌زمینه صدا زده شوند.
 */
object MediaTranscriber {

    class Result(val lines: List<SubtitleLine>, val engineTitle: String)

    class Failure(message: String) : Exception(message)
    class Cancelled : Exception()

    /** بخش اول کار (استخراج صدا) چند درصد از نوار پیشرفت را می‌گیرد. */
    private const val EXTRACT_SHARE = 8

    /** موتورهای قابل‌استفاده برای این زبان، به ترتیب اولویت؛ روی نخ پس‌زمینه صدا بزنید. */
    fun engines(ctx: Context, code: String): List<SpeechPacks.Engine> = try {
        SttRecognizers.ranked(ctx, code)
    } catch (_: Throwable) {
        emptyList()
    }

    /**
     * مثل [noEngineMessage] ولی اگر موتوری نصب است و فقط قابل‌اجرا نیست (مثلاً tinyasr بدون فایل VAD)، دلیلش را هم
     * می‌نویسد. پیام قبلی در این حالت «هیچ موتوری نصب نیست» می‌گفت که گمراه‌کننده بود. روی نخ پس‌زمینه صدا بزنید.
     */
    fun noEngineMessage(ctx: Context, code: String): String {
        val why = try {
            SpeechPacks.whyUnavailable(ctx, code, WhisperNative.available)
        } catch (_: Throwable) {
            ""
        }
        if (why.isBlank()) return noEngineMessage()
        return AppLang.t(
            "موتورهای نصب‌شده روی این دستگاه یا برای این زبان قابل اجرا نیستند:",
            "The installed engines can't run on this device or for this language:"
        ) + "\n" + why
    }

    fun noEngineMessage(): String = AppLang.t(
        "هیچ موتور تشخیص گفتاری نصب نیست. از «فرهنگ واژگان ← موتور تبدیل صدا به متن» یک مدل (Whisper، Vosk یا tinyasr) دانلود یا اضافه کنید.",
        "No speech-recognition engine is installed. In “Dictionary → Speech-to-text engine” download or add a model (Whisper, Vosk or tinyasr)."
    )

    fun transcribe(
        ctx: Context,
        media: String,
        code: String,
        cleanup: Boolean,
        maxChars: Int,
        onProgress: (percent: Int, message: String) -> Unit,
        cancelled: () -> Boolean
    ): Result {
        val list = engines(ctx, code).take(3)
        if (list.isEmpty()) throw Failure(noEngineMessage(ctx, code))
        // «saf:…» یعنی فایلی که از انتخابگر فایل آمده و FFmpeg مستقیم از روی آن می‌خواند (بدون کپی در حافظه)
        if (!media.startsWith("saf:") && !File(media).isFile) throw Failure(AppLang.t("فایل رسانه پیدا نشد؛ دوباره آن را انتخاب کنید.", "The media file wasn't found; choose it again."))

        val dir = File(ctx.cacheDir, "media_text").apply { mkdirs() }
        dir.listFiles()?.forEach { if (it.name.endsWith(".pcm")) it.delete() }
        val pcm = File(dir, "audio_${System.currentTimeMillis()}.pcm")
        try {
            onProgress(0, AppLang.t("استخراج صدا از فایل…", "Extracting the audio from the file…"))
            try {
                AudioExtractor.extract(media, pcm, cleanup)
            } catch (e: AudioExtractor.ExtractException) {
                if (cancelled()) throw Cancelled()
                throw Failure(e.message ?: AppLang.t("استخراج صدا ناموفق بود", "Audio extraction failed"))
            }
            if (cancelled()) throw Cancelled()
            onProgress(EXTRACT_SHARE, AppLang.t("صدا آماده شد؛ تشخیص گفتار…", "The audio is ready; recognizing speech…"))

            val errors = ArrayList<String>()
            for ((i, e) in list.withIndex()) {
                if (cancelled()) throw Cancelled()
                val tag = e.title
                val fn: (Int, String) -> Unit = { p, m -> onProgress(EXTRACT_SHARE + p * (100 - EXTRACT_SHARE) / 100, m) }
                try {
                    val lines = runEngine(ctx, e, code, pcm, maxChars, tag, fn, cancelled)
                    if (cancelled()) throw Cancelled()
                    val clean = polish(lines)
                    if (clean.isNotEmpty()) return Result(clean, tag)
                    errors.add(AppLang.t("«$tag» گفتاری نشناخت", "“$tag” didn't recognize any speech"))
                } catch (c: Cancelled) {
                    throw c
                } catch (oom: OutOfMemoryError) {
                    errors.add(AppLang.t("حافظهٔ دستگاه برای «$tag» کافی نبود", "Not enough memory for “$tag”"))
                } catch (t: Throwable) {
                    errors.add("$tag: " + (t.message ?: t.javaClass.simpleName))
                }
                if (i < list.size - 1) onProgress(EXTRACT_SHARE, AppLang.t("موتور بعدی امتحان می‌شود…", "Trying the next engine…"))
            }
            throw Failure(
                AppLang.t(
                    "گفتاری شناخته نشد. زبان گفتار یا موتور دیگری را امتحان کنید.",
                    "No speech was recognized. Try another speech language or engine."
                ) + (if (errors.isEmpty()) "" else "\n" + errors.joinToString("\n") { "• $it" })
            )
        } finally {
            pcm.delete()
        }
    }

    /**
     * پاکسازی خروجی موتور (برای زیرنویس‌های بلند و فیلم‌های ضبط‌شده):
     *  • حذف خط‌های خالی و تکرار پشت‌سرهم یک جملهٔ یکسان (حلقهٔ رایج Whisper در سکوت/موسیقی؛ بیش از ۲ بار)
     *  • رفع هم‌پوشانی خط‌ها و حداقل مدت نمایش ۰٫۶ ثانیه (تا جایی که به خط بعدی نخورد)
     */
    internal fun polish(lines: List<SubtitleLine>): List<SubtitleLine> {
        val out = ArrayList<SubtitleLine>(lines.size)
        var repeat = 0
        var prev = ""
        for (l in lines.sortedBy { it.startSeconds }) {
            val t = l.text.trim()
            if (t.isEmpty() || l.endSeconds <= l.startSeconds) continue
            val key = t.lowercase().filter { it.isLetterOrDigit() }
            if (key.isNotEmpty() && key == prev) {
                repeat++
                if (repeat >= 2) continue
            } else {
                repeat = 0
                prev = key
            }
            out.add(SubtitleLine(t, l.startSeconds, l.endSeconds))
        }
        for (i in out.indices) {
            val cur = out[i]
            val next = out.getOrNull(i + 1)
            if (next != null && cur.endSeconds > next.startSeconds) cur.endSeconds = maxOf(cur.startSeconds + 0.2, next.startSeconds)
            if (cur.endSeconds - cur.startSeconds < 0.6) {
                val cap = next?.startSeconds ?: Double.MAX_VALUE
                cur.endSeconds = minOf(cur.startSeconds + 0.6, cap).coerceAtLeast(cur.endSeconds)
            }
        }
        return out
    }

    private fun isPersian(e: SpeechPacks.Engine, code: String): Boolean =
        code == "fa" || (code == "auto" && e.langs.size == 1 && e.langs[0] == "fa")

    private fun runEngine(
        ctx: Context,
        e: SpeechPacks.Engine,
        code: String,
        pcm: File,
        maxChars: Int,
        title: String,
        progress: (Int, String) -> Unit,
        cancelled: () -> Boolean
    ): List<SubtitleLine> {
        val persian = isPersian(e, code)
        return when (e.kind) {
            SpeechPacks.Kind.VOSK -> {
                progress(0, AppLang.t("بارگذاری $title…", "Loading $title…"))
                val words = VoskEngine.transcribe(e.path, pcm, { p ->
                    progress(p, AppLang.t("تشخیص گفتار ($title): $p٪", "Speech recognition ($title): $p%"))
                }, cancelled)
                SubtitleSegmenter.fromWords(words, maxChars, persian)
            }
            SpeechPacks.Kind.WHISPER -> {
                progress(0, AppLang.t("بارگذاری $title…", "Loading $title…"))
                val engine = WhisperEngine(e.path)
                try {
                    engine.load()
                    val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                    val segs = engine.transcribe(pcm, code, threads, 1, { p ->
                        progress(p, AppLang.t("تشخیص گفتار ($title): $p٪", "Speech recognition ($title): $p%"))
                    }, cancelled)
                    SubtitleSegmenter.fromSegments(segs, maxChars, persian)
                } finally {
                    engine.close()
                }
            }
            SpeechPacks.Kind.TINYASR -> runTiny(ctx, e, code, pcm, maxChars, persian, title, progress, cancelled)
            SpeechPacks.Kind.SHERPA -> runSherpa(ctx, e, code, pcm, maxChars, title, progress, cancelled)
            else -> emptyList()
        }
    }

    /**
     * sherpa-onnx: صدا تکه‌تکه (۱ ثانیه‌ای) به همان تشخیص‌گرهای ترجمهٔ زنده داده می‌شود؛ زمان خط‌ها از آغاز فایل است
     * (تا پایان تکه‌ها restart() صدا زده نمی‌شود).
     */
    private fun runSherpa(
        ctx: Context,
        e: SpeechPacks.Engine,
        code: String,
        pcm: File,
        maxChars: Int,
        title: String,
        progress: (Int, String) -> Unit,
        cancelled: () -> Boolean
    ): List<SubtitleLine> {
        if (!SherpaModels.runtimeAvailable()) {
            throw Failure(
                AppLang.t(
                    "موتور sherpa-onnx در این نسخهٔ برنامه ساخته نشده است",
                    "The sherpa-onnx engine isn't built into this version"
                )
            )
        }
        val entry = SherpaModels.installed(ctx).firstOrNull { it.id == e.sherpaId }
            ?: throw Failure(AppLang.t("مدل sherpa نصب نیست", "The sherpa model isn't installed"))
        progress(0, AppLang.t("بارگذاری $title…", "Loading $title…"))
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val rec: LiveRecognizer = SherpaModels.createRecognizer(ctx, entry, code.ifBlank { "auto" }, threads, maxChars)
        val out = ArrayList<SubtitleLine>()
        rec.listener = object : LiveRecognizer.Listener {
            override fun onPartial(text: String) {}
            override fun onFinal(lines: List<SubtitleLine>) {
                out.addAll(lines)
            }
        }
        try {
            AudioExtractor.PcmReader(pcm).use { reader ->
                val rate = AudioExtractor.SAMPLE_RATE
                val total = reader.totalSamples.coerceAtLeast(1L)
                var pos = 0L
                while (pos < reader.totalSamples) {
                    if (cancelled()) throw Cancelled()
                    val n = minOf(rate.toLong(), reader.totalSamples - pos).toInt()
                    rec.feed(reader.readShorts(pos, n))
                    pos += n
                    if ((pos / rate) % 5L == 0L) {
                        val p = (pos * 100 / total).toInt().coerceIn(0, 100)
                        progress(p, AppLang.t("تشخیص گفتار ($title): $p٪", "Speech recognition ($title): $p%"))
                    }
                }
            }
            rec.feed(ShortArray(AudioExtractor.SAMPLE_RATE))
            rec.restart()
        } finally {
            rec.listener = null
            try { rec.close() } catch (_: Throwable) { }
        }
        return out
    }

    /** tinyasr: صدا را در تکه‌های ~۲ دقیقه‌ای (برش در آرام‌ترین جا) می‌دهد تا درصد پیشرفت درست باشد. */
    private fun runTiny(
        ctx: Context,
        e: SpeechPacks.Engine,
        code: String,
        pcm: File,
        maxChars: Int,
        persian: Boolean,
        title: String,
        progress: (Int, String) -> Unit,
        cancelled: () -> Boolean
    ): List<SubtitleLine> {
        if (!TinyAsrNative.available) {
            throw Failure(
                AppLang.t(
                    "موتور بومی tinyasr در این نسخه ساخته نشده یا دستگاه ARM64 نیست",
                    "The native tinyasr engine isn't built into this version or the device isn't ARM64"
                )
            )
        }
        val vad = SpeechPacks.vadFile(ctx) ?: throw Failure(AppLang.t("فایل silero_vad.onnx هم لازم است.", "The silero_vad.onnx file is needed too."))
        progress(0, AppLang.t("بارگذاری $title…", "Loading $title…"))
        val native = TinyAsrNative()
        val handle = native.nLoad(e.path, vad.absolutePath, Runtime.getRuntime().availableProcessors().coerceIn(1, 2))
        if (handle == 0L) {
            val why = try { native.nLastError() } catch (_: Throwable) { "" }
            throw Failure(AppLang.t("بارگذاری مدل tinyasr ناموفق بود", "Loading the tinyasr model failed") + if (why.isBlank()) "" else ": $why")
        }
        try {
            val modelLangs = native.nLangs(handle).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            val fixed = if (code != "auto" && code.lowercase() in modelLangs) code.lowercase() else null
            val words = ArrayList<SubtitleSegmenter.Word>()
            AudioExtractor.PcmReader(pcm).use { reader ->
                val rate = AudioExtractor.SAMPLE_RATE
                val total = reader.totalSamples.coerceAtLeast(1L)
                val chunk = 120L * rate
                val tail = 8L * rate
                var pos = 0L
                while (pos < reader.totalSamples) {
                    if (cancelled()) throw Cancelled()
                    var end = minOf(reader.totalSamples, pos + chunk)
                    if (end < reader.totalSamples) {
                        end = reader.quietestPoint(end - tail, end)
                        if (end <= pos + rate) end = minOf(reader.totalSamples, pos + chunk)
                        if (reader.totalSamples - end < rate) end = reader.totalSamples
                    }
                    val samples = reader.readFloats(pos, (end - pos).toInt())
                    val offset = pos.toDouble() / rate
                    val bytes = native.nTranscribe(handle, samples, fixed, 0)
                    if (bytes != null) collectTiny(String(bytes, Charsets.UTF_8), offset, words)
                    pos = end
                    val p = (pos * 100 / total).toInt().coerceIn(0, 100)
                    progress(p, AppLang.t("تشخیص گفتار ($title): $p٪", "Speech recognition ($title): $p%"))
                }
            }
            return SubtitleSegmenter.fromWords(words, maxChars, persian)
        } finally {
            try { native.nFree(handle) } catch (_: Throwable) { }
        }
    }

    /** خط اول خروجی tinyasr کد زبان است؛ هر خط بعدی یک آرایهٔ JSON از واژه‌ها. */
    private fun collectTiny(text: String, offset: Double, out: MutableList<SubtitleSegmenter.Word>) {
        for (line in text.split('\n').drop(1)) {
            if (line.isBlank()) continue
            try {
                val arr = JSONArray(line)
                for (i in 0 until arr.length()) {
                    val w = arr.getJSONObject(i)
                    val t = w.optString("text", "").trim()
                    if (t.isEmpty()) continue
                    out.add(SubtitleSegmenter.Word(offset + w.optDouble("start", 0.0), offset + w.optDouble("end", 0.0), t))
                }
            } catch (_: Throwable) {
            }
        }
    }
}
