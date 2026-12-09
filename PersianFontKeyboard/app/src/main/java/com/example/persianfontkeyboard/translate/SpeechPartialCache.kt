package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.SrtSubtitleParser
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import java.io.File

/**
 * ذخیرهٔ تدریجی پیش‌پردازش: تا هر نقطه‌ای از فیلم که از ثانیهٔ صفر بی‌وقفه پردازش شده، خط‌ها در یک SRT
 * و نقطهٔ پوشش در یک فایل کوچک جدا ذخیره می‌شود، تا دفعهٔ بعد از همان‌جا ادامه یابد.
 */
object SpeechPartialCache {
    class Loaded(val lines: List<SubtitleLine>, val coveredUntil: Double)

    private fun srt(dir: File, stem: String) = File(dir, "$stem.part.srt")
    private fun meta(dir: File, stem: String) = File(dir, "$stem.part.meta")

    fun load(dir: File, stem: String): Loaded? = try {
        val s = srt(dir, stem)
        val m = meta(dir, stem)
        if (!s.isFile || !m.isFile) {
            null
        } else {
            val covered = m.readText().trim().toDoubleOrNull() ?: 0.0
            val lines = SrtSubtitleParser.parseBytes(s.readBytes())
            if (covered <= 0.0 || lines.isEmpty()) null else Loaded(lines, covered)
        }
    } catch (_: Exception) {
        null
    }

    fun save(dir: File, stem: String, lines: List<SubtitleLine>, covered: Double) {
        dir.mkdirs()
        // ابتدا متا پاک می‌شود تا فایل نیمه‌تمام هرگز معتبر حساب نشود
        meta(dir, stem).delete()
        srt(dir, stem).writeText(SubtitleSegmenter.toSrt(lines), Charsets.UTF_8)
        meta(dir, stem).writeText(covered.toString())
    }

    fun delete(dir: File, stem: String) {
        srt(dir, stem).delete()
        meta(dir, stem).delete()
    }
}
