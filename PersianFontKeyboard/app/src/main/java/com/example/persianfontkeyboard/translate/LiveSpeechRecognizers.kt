package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import com.example.persianfontkeyboard.VoskRuntime
import com.example.persianfontkeyboard.WhisperNative
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * تشخیص گفتارِ جریانی برای ترجمهٔ زنده. همهٔ توابع باید روی یک نخ (نخ کارگر) صدا زده شوند.
 * زمان خط‌های خروجی «ساعت محلی» است: ثانیه از نخستین نمونه‌ای که پس از ساخت یا [restart] داده شده.
 */
interface LiveRecognizer {
    interface Listener {
        /** متن نیمه‌کارهٔ گفتار (برای نمایش فوری)؛ رشتهٔ خالی یعنی پاک شود. */
        fun onPartial(text: String)

        /** یک یا چند خط نهایی (زمان محلی). */
        fun onFinal(lines: List<SubtitleLine>)
    }

    var listener: Listener?

    /** صدای ۱۶ کیلوهرتزِ تک‌کاناله، پیوسته. */
    fun feed(pcm: ShortArray)

    /** هرچه مانده را نهایی می‌کند و ساعت محلی را صفر می‌کند (پیش از صدایی که ادامهٔ قبلی نیست). */
    fun restart()

    /** کار طولانیِ در جریان را قطع می‌کند (از نخ دیگر هم صدا زده می‌شود). */
    fun abort() {}

    fun close()
}

/**
 * Vosk: سبک و کم‌تأخیر. متن نیمه‌کاره را فوری می‌دهد و در مکث گفتار، خط‌های زمان‌دار نهایی می‌سازد.
 * اگر کسی بیش از [MAX_UTTERANCE_SEC] بی‌وقفه حرف بزند، گفتار به‌اجبار نهایی می‌شود تا زیرنویس دیر نرسد.
 */
class VoskLiveRecognizer(
    modelDir: String,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    companion object {
        private const val RATE = 16_000
        const val MAX_UTTERANCE_SEC = 7.0
    }

    override var listener: LiveRecognizer.Listener? = null

    // موتور بومی Vosk ماژولار است (VoskRuntime): نبودنش خطای روشن می‌دهد، نه کرش. ترتیب تعریف‌ها مهم است (model پیش از rec)
    private val model: Model = VoskRuntime.guard {
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        Model(modelDir)
    }
    private var rec: Recognizer = newRecognizer()
    private var fed = 0L                 // نمونه‌های داده‌شده از آغاز کار
    private var instanceBase = 0L        // مقدار fed هنگام ساخت Recognizer فعلی
    private var utteranceStart = -1L
    private var lastPartial = ""

    private fun newRecognizer(): Recognizer = Recognizer(model, RATE.toFloat()).also { it.setWords(true) }

    override fun feed(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        val bytes = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            val v = pcm[i].toInt()
            bytes[2 * i] = (v and 0xFF).toByte()
            bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val chunkStart = fed
        val isFinal = rec.acceptWaveForm(bytes, bytes.size)
        fed += pcm.size
        if (isFinal) {
            emit(rec.result, forced = false)
            return
        }
        val partial = try {
            JSONObject(rec.partialResult).optString("partial", "")
        } catch (_: Exception) {
            ""
        }
        if (partial.isNotEmpty()) {
            if (utteranceStart < 0) utteranceStart = chunkStart
            if (partial != lastPartial) {
                lastPartial = partial
                listener?.onPartial(SubtitleSegmenter.clean(partial, persian))
            }
            if ((fed - utteranceStart).toDouble() / RATE > MAX_UTTERANCE_SEC) {
                emit(rec.finalResult, forced = true)
            }
        }
    }

    override fun restart() {
        if (fed > instanceBase) emit(rec.finalResult, forced = true) else resetUtterance()
        // ساعت محلی دوباره از صفر شروع می‌شود (Recognizer در emit تازه ساخته شده است)
        fed = 0L
        instanceBase = 0L
    }

    private fun resetUtterance() {
        utteranceStart = -1L
        if (lastPartial.isNotEmpty()) {
            lastPartial = ""
            listener?.onPartial("")
        }
    }

    private fun emit(json: String, forced: Boolean) {
        val base = (instanceBase.toDouble()) / RATE
        val words = ArrayList<SubtitleSegmenter.Word>()
        try {
            val arr = JSONObject(json).optJSONArray("result")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val w = arr.getJSONObject(i)
                    words.add(SubtitleSegmenter.Word(base + w.getDouble("start"), base + w.getDouble("end"), w.getString("word")))
                }
            }
        } catch (_: Exception) {
        }
        resetUtterance()
        if (forced) {
            // پس از نهایی‌کردنِ اجباری، ساعت داخلی Vosk قابل‌اعتماد نیست؛ تشخیص‌گر تازه می‌سازیم
            try {
                rec.close()
            } catch (_: Exception) {
            }
            rec = newRecognizer()
            instanceBase = fed
        }
        if (words.isNotEmpty()) {
            val lines = SubtitleSegmenter.fromWords(words, maxChars, persian)
            if (lines.isNotEmpty()) listener?.onFinal(lines)
        }
    }

    override fun close() {
        try {
            rec.close()
        } catch (_: Exception) {
        }
        try {
            model.close()
        } catch (_: Exception) {
        }
    }
}

/**
 * Whisper: دقیق‌تر و چندزبانه، ولی دسته‌ای است؛ صدا در سکوتِ بین جمله‌ها (حداکثر ≈۹ ثانیه) بریده و تکه‌تکه
 * رونویسی می‌شود. تأخیر بیشتر از Vosk است (طول جمله + زمان پردازش)، پس روی گوشی‌های ضعیف مدل tiny/base را بردارید.
 */
class WhisperLiveRecognizer(
    modelPath: String,
    private val language: String,
    private val threads: Int,
    private val persian: Boolean,
    private val maxChars: Int
) : LiveRecognizer {

    override var listener: LiveRecognizer.Listener? = null

    private val native = WhisperNative()
    private var handle = 0L
    private val chunker = EnergyChunker()

    init {
        if (!WhisperNative.available) {
            throw IllegalStateException(
                AppLang.t(
                    "Whisper روی این دستگاه پشتیبانی نمی‌شود (فقط گوشی‌های ۶۴بیتی ARM). مدل Vosk را انتخاب کنید.",
                    "Whisper isn't supported on this device (only 64-bit ARM phones). Choose a Vosk model."
                )
            )
        }
        handle = native.nInit(modelPath)
        if (handle == 0L) {
            throw IllegalStateException(
                AppLang.t(
                    "بارگذاری مدل Whisper ناموفق بود (مدل خراب است یا حافظه کم است).",
                    "Loading the Whisper model failed (the model is corrupt or memory is low)."
                )
            )
        }
    }

    override fun feed(pcm: ShortArray) {
        chunker.push(pcm)
        while (true) {
            val c = chunker.poll() ?: break
            transcribe(c)
        }
    }

    override fun restart() {
        chunker.drain()?.let { transcribe(it) }
        chunker.reset()
        // ساعت محلی دوباره از صفر شروع می‌شود
        chunker.resetClock()
    }

    private fun transcribe(c: EnergyChunker.Chunk) {
        if (!c.hasSpeech || handle == 0L) return
        val floats = FloatArray(c.pcm.size) { c.pcm[it] / 32768f }
        val prompt = if (language == "fa") "سلام. این یک گفتار فارسی است، با نقطه‌گذاری درست." else null
        val bytes = native.nTranscribe(handle, floats, language, threads, 1, prompt, null) ?: return
        val offset = c.startSample.toDouble() / 16_000.0
        val segs = ArrayList<SubtitleSegmenter.Seg>()
        for (line in String(bytes, Charsets.UTF_8).split('\n')) {
            if (line.isBlank()) continue
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3) continue
            val t0 = parts[0].toLongOrNull() ?: continue
            val t1 = parts[1].toLongOrNull() ?: continue
            segs.add(SubtitleSegmenter.Seg(offset + t0 / 100.0, offset + t1 / 100.0, parts[2]))
        }
        if (segs.isEmpty()) return
        val lines = SubtitleSegmenter.fromSegments(segs, maxChars, persian)
        if (lines.isNotEmpty()) listener?.onFinal(lines)
    }

    // abort از نخ دیگر می‌آید؛ نباید هم‌زمان با close روی حافظهٔ آزادشده اجرا شود
    @Synchronized
    override fun abort() {
        if (handle != 0L) native.nAbort(handle)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            native.nFree(handle)
            handle = 0L
        }
    }
}
