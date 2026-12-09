package com.example.persianfontkeyboard.translate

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
