package com.example.persianfontkeyboard

import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileInputStream

/** تشخیص گفتار با Vosk: صدا را جریانی می‌خواند و واژه‌های زمان‌دار برمی‌گرداند. */
object VoskEngine {

    fun transcribe(
        modelDir: String,
        pcm: File,
        onProgress: (Int) -> Unit,
        cancelled: () -> Boolean
    ): List<SubtitleSegmenter.Word> {
        // موتور بومی Vosk ماژولار است (VoskRuntime)؛ اگر نصب نباشد خطای روشن می‌دهد، نه کرش
        val model = VoskRuntime.guard {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(modelDir)
        }
        val words = ArrayList<SubtitleSegmenter.Word>()
        try {
            val recognizer = Recognizer(model, AudioExtractor.SAMPLE_RATE.toFloat())
            try {
                recognizer.setWords(true)
                val total = pcm.length().coerceAtLeast(1L)
                var done = 0L
                var lastPercent = -1
                FileInputStream(pcm).use { input ->
                    val buffer = ByteArray(16000)   // نیم ثانیه
                    while (true) {
                        if (cancelled()) break
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (recognizer.acceptWaveForm(buffer, n)) collect(recognizer.result, words)
                        done += n
                        val percent = (done * 100 / total).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
                if (!cancelled()) collect(recognizer.finalResult, words)
            } finally {
                recognizer.close()
            }
        } finally {
            model.close()
        }
        return words
    }

    private fun collect(json: String, out: MutableList<SubtitleSegmenter.Word>) {
        try {
            val arr = JSONObject(json).optJSONArray("result") ?: return
            for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                out.add(SubtitleSegmenter.Word(w.getDouble("start"), w.getDouble("end"), w.getString("word")))
            }
        } catch (_: Exception) {
        }
    }
}
