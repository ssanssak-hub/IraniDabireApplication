package com.example.persianfontkeyboard

import java.io.File
import kotlin.math.min

/** اتصال JNI به whisper.cpp (کد C++ در src/main/cpp). */
class WhisperNative {
    interface Progress {
        fun onProgress(percent: Int)
    }

    external fun nInit(path: String): Long
    external fun nTranscribe(
        handle: Long,
        samples: FloatArray,
        lang: String,
        threads: Int,
        beam: Int,
        prompt: String?,
        callback: Progress?
    ): ByteArray?

    external fun nAbort(handle: Long)
    external fun nFree(handle: Long)

    companion object {
        /** آیا کتابخانهٔ بومی روی این دستگاه بارگذاری شد؟ (فقط arm64 ساخته می‌شود) */
        val available: Boolean by lazy {
            try {
                System.loadLibrary("whisper_jni")
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}

/** تشخیص گفتار با Whisper: صدا را تکه‌تکه (برش در سکوت) به مدل می‌دهد. */
class WhisperEngine(private val modelPath: String) {

    private val native = WhisperNative()
    private var handle = 0L

    class WhisperException(message: String) : Exception(message)

    fun load() {
        if (!WhisperNative.available) throw WhisperException(AppLang.t("Whisper روی این دستگاه پشتیبانی نمی‌شود (فقط گوشی‌های ۶۴بیتی ARM)", "Whisper isn't supported on this device (only 64-bit ARM phones)"))
        handle = native.nInit(modelPath)
        if (handle == 0L) throw WhisperException(AppLang.t("بارگذاری مدل Whisper ناموفق بود (مدل خراب است یا حافظه کم است)", "Loading the Whisper model failed (the model is corrupt or memory is low)"))
    }

    fun abort() {
        if (handle != 0L) native.nAbort(handle)
    }

    fun close() {
        if (handle != 0L) {
            native.nFree(handle)
            handle = 0L
        }
    }

    fun transcribe(
        pcm: File,
        language: String,
        threads: Int,
        beam: Int,
        onProgress: (Int) -> Unit,
        cancelled: () -> Boolean
    ): List<SubtitleSegmenter.Seg> {
        val prompt = if (language == "fa") "سلام. این یک گفتار فارسی است، با نقطه‌گذاری درست." else null
        val segs = ArrayList<SubtitleSegmenter.Seg>()
        AudioExtractor.PcmReader(pcm).use { reader ->
            val total = reader.totalSamples
            val rate = AudioExtractor.SAMPLE_RATE
            val chunkMax = 600L * rate           // ده دقیقه در هر تکه
            val tail = 8L * rate                 // برش را در هشت ثانیهٔ پایانیِ تکه، در آرام‌ترین جا می‌زنیم
            var pos = 0L
            while (pos < total) {
                if (cancelled()) break
                var end = min(total, pos + chunkMax)
                if (end < total) {
                    end = reader.quietestPoint(end - tail, end)
                    if (end <= pos + rate) end = min(total, pos + chunkMax)
                    if (total - end < rate) end = total
                }
                val samples = reader.readFloats(pos, (end - pos).toInt())
                val offsetSec = pos.toDouble() / rate
                val base = (pos * 100.0 / total)
                val span = ((end - pos) * 100.0 / total)
                val callback = object : WhisperNative.Progress {
                    override fun onProgress(percent: Int) {
                        onProgress((base + span * percent / 100.0).toInt().coerceIn(0, 99))
                    }
                }
                val bytes = native.nTranscribe(handle, samples, language, threads, beam, prompt, callback)
                if (bytes == null) {
                    if (cancelled()) break
                    throw WhisperException(AppLang.t("پردازش Whisper ناموفق بود", "Whisper processing failed"))
                }
                parse(String(bytes, Charsets.UTF_8), offsetSec, segs)
                pos = end
            }
        }
        return segs
    }

    private fun parse(text: String, offsetSec: Double, out: MutableList<SubtitleSegmenter.Seg>) {
        for (line in text.split('\n')) {
            if (line.isBlank()) continue
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3) continue
            val t0 = parts[0].toLongOrNull() ?: continue
            val t1 = parts[1].toLongOrNull() ?: continue
            out.add(SubtitleSegmenter.Seg(offsetSec + t0 / 100.0, offsetSec + t1 / 100.0, parts[2]))
        }
    }
}
