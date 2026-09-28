package com.example.persianfontkeyboard

/** پارسر سبک و مقاوم SRT برای واردکردن زیرنویس‌های ساخته‌شده خارج از برنامه. */
object SrtSubtitleParser {
    fun parse(content: String): List<SubtitleLine> {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        return normalized.split(Regex("\\n\\s*\\n"))
            .mapNotNull { block ->
                val lines = block.lines()
                if (lines.isEmpty()) return@mapNotNull null
                val timingIndex = lines.indexOfFirst { it.contains("-->") }
                if (timingIndex < 0) return@mapNotNull null
                val parts = lines[timingIndex].split("-->")
                if (parts.size < 2) return@mapNotNull null
                val start = parseTimestamp(parts[0].trim()) ?: return@mapNotNull null
                val end = parseTimestamp(parts[1].trim().split(" ")[0]) ?: return@mapNotNull null
                val text = lines.drop(timingIndex + 1).joinToString("\n").trim()
                if (text.isEmpty() || end <= start) null else SubtitleLine(text, start, end)
            }
            .sortedBy { it.startSeconds }
    }

    private fun parseTimestamp(value: String): Double? {
        val clean = value.trim().replace(',', '.')
        val parts = clean.split(':')
        return try {
            when (parts.size) {
                3 -> parts[0].toDouble() * 3600 + parts[1].toDouble() * 60 + parts[2].toDouble()
                2 -> parts[0].toDouble() * 60 + parts[1].toDouble()
                else -> null
            }
        } catch (_: NumberFormatException) { null }
    }
}
