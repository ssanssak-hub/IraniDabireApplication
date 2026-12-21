package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.translate.WordHighlight

/**
 * منطق خالص (بدون اندروید) متنِ زندهٔ «وویس ← متن» در پنل میکروفون.
 *
 * جمله‌های نهایی پشت هم می‌آیند و پایانِ متن یک «نیمه‌کاره» (partial) است که هنوز عوض می‌شود.
 * کلمهٔ در حال گفته‌شدن همان آخرین کلمهٔ نیمه‌کاره است؛ پنل آن را مثل هایلایت زیرنویس زنده در استودیو فیلم رنگ می‌کند.
 * به‌خاطر نخ‌های موتور گفتار و نخ اصلی، همهٔ توابع همگام‌اند.
 */
class LiveTextBuffer(private val maxChars: Int) {

    private val finals = StringBuilder()
    private var partial = ""

    @Synchronized
    fun addFinal(raw: String) {
        val t = clean(raw)
        partial = ""
        if (t.isEmpty()) return
        if (finals.isNotEmpty()) finals.append(' ')
        finals.append(t)
    }

    @Synchronized
    fun setPartial(raw: String) {
        partial = clean(raw)
    }

    @Synchronized
    fun clear() {
        finals.setLength(0)
        partial = ""
    }

    /** متن کامل: نهایی‌ها + نیمه‌کاره، حداکثر [maxChars] نویسه. */
    @Synchronized
    fun text(): String = full().take(maxChars)

    /** فقط نهایی‌ها (بدون نیمه‌کاره) */
    @Synchronized
    fun finalText(): String = finals.toString().take(maxChars)

    /** بازهٔ [شروع، پایان) نیمه‌کاره در [text]؛ اگر نیمه‌کاره‌ای نیست null. */
    @Synchronized
    fun partialRange(): IntArray? {
        if (partial.isEmpty()) return null
        val start = if (finals.isEmpty()) 0 else finals.length + 1
        val end = minOf(start + partial.length, maxChars)
        return if (start >= end) null else intArrayOf(start, end)
    }

    /** بازهٔ کلمهٔ در حال گفته‌شدن (آخرین کلمهٔ نیمه‌کاره) در [text]؛ اگر نیست null. */
    @Synchronized
    fun currentWordRange(): IntArray? {
        val p = partialRange() ?: return null
        val seg = full().substring(p[0], p[1])
        val last = WordHighlight.wordRanges(seg).lastOrNull() ?: return null
        val s = p[0] + last[0]
        val e = p[0] + last[1]
        return if (s >= e) null else intArrayOf(s, e)
    }

    private fun full(): String = when {
        partial.isEmpty() -> finals.toString()
        finals.isEmpty() -> partial
        else -> finals.toString() + " " + partial
    }

    private fun clean(s: String): String = s.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
}
