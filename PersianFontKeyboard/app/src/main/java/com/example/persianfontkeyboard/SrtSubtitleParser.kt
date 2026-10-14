package com.example.persianfontkeyboard

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * پارسر سبک و مقاوم SRT (و WebVTT) برای واردکردن زیرنویس‌های ساخته‌شده خارج از برنامه.
 *
 * - کدگذاری فایل را تشخیص می‌دهد (UTF-8 با/بدون BOM، UTF-16، و ویندوز-۱۲۵۶ برای فایل‌های قدیمی فارسی)
 * - زمان‌بندی SRT (۰۰:۰۰:۰۱,۵۰۰) و VTT (۰۰:۰۱.۵۰۰) را می‌خواند
 * - تگ‌های HTML مثل <i> و <font> و تگ‌های ASS مثل {\an8} را از متن پاک می‌کند
 */
object SrtSubtitleParser {

    private val BLOCK_SPLIT = Regex("\\n\\s*\\n")
    private val SPACES = Regex("\\s+")
    private val HTML_TAG = Regex("</?[a-zA-Z][^>]{0,80}>")
    private val ASS_TAG = Regex("\\{\\\\[^}]*\\}")

    /** بایت‌های فایل را با بهترین حدس برای کدگذاری به متن تبدیل می‌کند. */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val strictUtf8 = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            strictUtf8.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            // فایل‌های قدیمی فارسی معمولاً ویندوز-۱۲۵۶ هستند
            try {
                String(bytes, Charset.forName("windows-1256"))
            } catch (_: Exception) {
                String(bytes, Charsets.ISO_8859_1)
            }
        }
    }

    fun parseBytes(bytes: ByteArray): List<SubtitleLine> = parse(decode(bytes))

    fun parse(content: String): List<SubtitleLine> {
        val normalized = content.replace("\uFEFF", "").replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        return normalized.split(BLOCK_SPLIT)
            .mapNotNull { block ->
                val lines = block.lines()
                if (lines.isEmpty()) return@mapNotNull null
                val timingIndex = lines.indexOfFirst { it.contains("-->") }
                if (timingIndex < 0) return@mapNotNull null
                val parts = lines[timingIndex].split("-->")
                if (parts.size < 2) return@mapNotNull null
                val start = parseTimestamp(parts[0].trim()) ?: return@mapNotNull null
                // پس از زمان پایان ممکن است تنظیمات VTT مثل «align:start» بیاید
                val endToken = parts[1].trim().split(SPACES).firstOrNull() ?: return@mapNotNull null
                val end = parseTimestamp(endToken) ?: return@mapNotNull null
                val text = lines.drop(timingIndex + 1)
                    .joinToString("\n") { cleanLine(it) }
                    .trim()
                if (text.isEmpty() || end <= start) null else SubtitleLine(text, start, end)
            }
            .sortedBy { it.startSeconds }
    }

    private fun cleanLine(raw: String): String =
        raw.replace(HTML_TAG, "")
            .replace(ASS_TAG, "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .trimEnd()

    private fun parseTimestamp(value: String): Double? {
        val clean = value.trim().replace(',', '.')
        val parts = clean.split(':')
        val result = try {
            when (parts.size) {
                3 -> parts[0].toDouble() * 3600 + parts[1].toDouble() * 60 + parts[2].toDouble()
                2 -> parts[0].toDouble() * 60 + parts[1].toDouble()
                else -> return null
            }
        } catch (_: NumberFormatException) {
            return null
        }
        return if (result.isNaN() || result.isInfinite() || result < 0.0) null else result
    }
}
