package com.example.persianfontkeyboard.translate

import kotlin.math.max
import kotlin.math.min

/** فیلتر متن‌های ساختگی که مدل‌هایی مثل Whisper در سکوت یا موسیقی تولید می‌کنند. */
object AsrHallucinationFilter {
    private val phrases = listOf(
        "thanks for watching", "thank you for watching", "subtitles by", "amara.org",
        "like and subscribe", "please subscribe", "زیرنویس از", "ترجمه و زیرنویس"
    )

    fun isLikelyHallucination(text: String, durationSec: Double): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        val low = t.lowercase()
        if (t.length < 60 && phrases.any { low.contains(it) }) return true
        val words = low.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size >= 6 && words.toSet().size.toDouble() / words.size < 0.3) return true
        if (durationSec > 0.1 && t.length / durationSec > 40.0) return true
        return false
    }
}

/** تشخیص خط‌های تکراری پس از پرش یا شروع مجدد پردازش از جای دیگر. */
object CueOverlap {
    fun overlapRatio(aStart: Double, aEnd: Double, bStart: Double, bEnd: Double): Double {
        val inter = min(aEnd, bEnd) - max(aStart, bStart)
        if (inter <= 0.0) return 0.0
        val shorter = min(aEnd - aStart, bEnd - bStart)
        return if (shorter <= 0.0) 0.0 else inter / shorter
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun similar(a: String, b: String): Boolean {
        val x = norm(a)
        val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y || x.contains(y) || y.contains(x)) return true
        val wx = x.split(' ').toSet()
        val wy = y.split(' ').toSet()
        val union = (wx + wy).size
        return union > 0 && wx.intersect(wy).size.toDouble() / union >= 0.6
    }

    fun isDuplicate(
        existingStart: Double, existingEnd: Double, existingText: String,
        newStart: Double, newEnd: Double, newText: String
    ): Boolean = overlapRatio(existingStart, existingEnd, newStart, newEnd) >= 0.5 && similar(existingText, newText)
}
