package com.example.persianfontkeyboard

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * تبدیل خروجی خام تشخیص گفتار (واژه‌های زمان‌دار Vosk یا بخش‌های Whisper) به خط‌های زیرنویس خوانا:
 * پاک‌سازی متن، حذف نویز و تکرارهای «توهمی»، شکستن خط‌های بلند با زمان‌بندی نسبی،
 * و اصلاح هم‌پوشانی و مدت‌زمان‌های بسیار کوتاه.
 */
object SubtitleSegmenter {

    data class Seg(val start: Double, val end: Double, val text: String)
    data class Word(val start: Double, val end: Double, val text: String)

    private const val MIN_DURATION = 0.6
    private const val GAP_BETWEEN = 0.02

    // ---------------------------------------------------------------------------------
    // پاک‌سازی متن
    // ---------------------------------------------------------------------------------

    /** persian=true: نویسه‌های عربی (ي ك ة و کشیده) به شکل فارسی درمی‌آیند. */
    fun clean(raw: String, persian: Boolean): String {
        var s = raw
        if (persian) {
            s = s.replace('\u064A', '\u06CC')   // ي → ی
                .replace('\u0643', '\u06A9')    // ك → ک
                .replace('\u0629', '\u0647')    // ة → ه
                .replace("\u0640", "")          // کشیده
        }
        s = s.replace(Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .replace('♪', ' ').replace('♫', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return s
    }

    private fun isNoise(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        if ((t.startsWith("[") && t.endsWith("]")) || (t.startsWith("(") && t.endsWith(")"))) return true
        return t.none { it.isLetterOrDigit() }
    }

    // ---------------------------------------------------------------------------------
    // ساخت خط‌ها از بخش‌های Whisper
    // ---------------------------------------------------------------------------------

    fun fromSegments(segs: List<Seg>, maxChars: Int, persian: Boolean, maxDur: Double = 6.5): List<SubtitleLine> {
        val raw = ArrayList<SubtitleLine>()
        for (s in segs) {
            val text = clean(s.text, persian)
            if (isNoise(text)) continue
            val start = s.start
            var end = s.end
            if (end <= start) end = start + 1.0
            raw.addAll(splitByLength(text, start, end, maxChars, maxDur))
        }
        return finalizeLines(raw, maxDur)
    }

    private fun greedy(words: List<String>, limit: Int): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (w in words) {
            if (cur.isNotEmpty() && cur.length + 1 + w.length > limit) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun splitByLength(text: String, start: Double, end: Double, maxChars: Int, maxDur: Double): List<SubtitleLine> {
        val duration = end - start
        if (text.length <= maxChars && duration <= maxDur) return listOf(SubtitleLine(text, start, end))

        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.size <= 1) return listOf(SubtitleLine(text, start, end))

        var parts = greedy(words, maxChars)
        val needed = ceil(duration / maxDur).toInt().coerceAtLeast(1)
        if (parts.size < needed) {
            val target = max(12, ceil(text.length.toDouble() / needed).toInt() + 6)
            parts = greedy(words, min(maxChars, target))
        }
        if (parts.size <= 1) return listOf(SubtitleLine(text, start, end))

        val totalChars = parts.sumOf { it.length + 1 }.toDouble()
        var t = start
        val out = ArrayList<SubtitleLine>()
        for ((i, p) in parts.withIndex()) {
            val share = duration * (p.length + 1) / totalChars
            val e = if (i == parts.size - 1) end else t + share
            out.add(SubtitleLine(p, t, e))
            t = e
        }
        return out
    }

    // ---------------------------------------------------------------------------------
    // ساخت خط‌ها از واژه‌های زمان‌دار Vosk
    // ---------------------------------------------------------------------------------

    fun fromWords(
        words: List<Word>,
        maxChars: Int,
        persian: Boolean,
        gap: Double = 0.8,
        maxDur: Double = 6.5
    ): List<SubtitleLine> {
        val out = ArrayList<SubtitleLine>()
        val cur = StringBuilder()
        var lineStart = 0.0
        var lineEnd = 0.0

        fun flush() {
            val text = clean(cur.toString(), persian)
            if (text.isNotEmpty()) out.add(SubtitleLine(text, lineStart, lineEnd))
            cur.setLength(0)
        }

        for (w in words) {
            val t = w.text.trim()
            if (t.isEmpty()) continue
            if (cur.isNotEmpty()) {
                val tooLong = cur.length + 1 + t.length > maxChars
                val tooSlow = w.end - lineStart > maxDur
                val pause = w.start - lineEnd > gap
                if (tooLong || tooSlow || pause) flush()
            }
            if (cur.isEmpty()) lineStart = w.start else cur.append(' ')
            cur.append(t)
            lineEnd = w.end
        }
        flush()
        return finalizeLines(out.filter { !isNoise(it.text) }, maxDur)
    }

    // ---------------------------------------------------------------------------------
    // پایان‌کار: حذف تکرارهای توهمی و اصلاح زمان‌ها
    // ---------------------------------------------------------------------------------

    private fun finalizeLines(list: List<SubtitleLine>, maxDur: Double): List<SubtitleLine> {
        val sorted = list.sortedBy { it.startSeconds }
        val out = ArrayList<SubtitleLine>()
        var repeats = 0
        for (l in sorted) {
            val prev = out.lastOrNull()
            if (prev != null && prev.text == l.text) {
                repeats++
                // یک خط یکسان که بی‌فاصله یا بیش از دو بار پشت‌سرهم بیاید معمولاً توهم مدل است
                if (l.startSeconds - prev.endSeconds < 1.0 || repeats >= 2) continue
            } else {
                repeats = 0
            }
            out.add(SubtitleLine(l.text, l.startSeconds, min(l.endSeconds, l.startSeconds + maxDur * 2)))
        }
        for (i in out.indices) {
            val l = out[i]
            if (l.endSeconds - l.startSeconds < MIN_DURATION) l.endSeconds = l.startSeconds + MIN_DURATION
            val next = out.getOrNull(i + 1)
            if (next != null && l.endSeconds > next.startSeconds - GAP_BETWEEN) {
                l.endSeconds = max(l.startSeconds + 0.3, next.startSeconds - GAP_BETWEEN)
            }
        }
        return out.filter { it.endSeconds > it.startSeconds }
    }

    // ---------------------------------------------------------------------------------
    // SRT
    // ---------------------------------------------------------------------------------

    private fun srtTime(seconds: Double): String {
        val ms = (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        val s = (ms % 60_000) / 1000
        val r = ms % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, r)
    }

    fun toSrt(lines: List<SubtitleLine>): String {
        val sb = StringBuilder()
        lines.forEachIndexed { i, l ->
            sb.append(i + 1).append('\n')
                .append(srtTime(l.startSeconds)).append(" --> ").append(srtTime(l.endSeconds)).append('\n')
                .append(l.text).append("\n\n")
        }
        return sb.toString()
    }
}
