package com.example.persianfontkeyboard

import kotlin.math.floor

/**
 * تنظیم خودکار اندازهٔ فونت یک خانهٔ جدول تا نوشته در خانه‌اش «کامل» جا شود.
 *
 * یک خانه وقتی کامل جا می‌شود که
 *  ۱) هیچ واژه‌ای از پهنای خانه بیرون نزند (واژه وسط شکسته یا بریده نشود)، و
 *  ۲) تعداد خطوطِ پس از شکستن واژه‌ها از [maxLines] بیشتر نشود.
 *
 * بزرگ‌ترین اندازه‌ای برگردانده می‌شود که هر دو شرط را داشته باشد. اگر حتی با [minSize] شرط ۲ برقرار نشود،
 * بزرگ‌ترین اندازه‌ای که فقط شرط ۱ را دارد برمی‌گردد (خانه چند خط بیشتر می‌شود ولی خوانا می‌ماند)؛ و اگر حتی با
 * [minSize] یک واژه جا نشود، همان [minSize] برمی‌گردد.
 *
 * این شیء به اندروید وابسته نیست؛ اندازه‌گیری پهنا را فراخواننده با [measure] انجام می‌دهد
 * (مثلاً `Paint.measureText`). واحد اندازه (sp، پوینت، …) هر چه باشد فرقی نمی‌کند، به شرط اینکه
 * [availWidth] با همان واحدِ پهنا سنجیده شود.
 */
object TableFit {

    private val WHITESPACE = Regex("\\s+")

    /**
     * @param text نوشتهٔ خانه (می‌تواند چند بند با «\n» داشته باشد)
     * @param availWidth پهنای قابل استفادهٔ خانه (پس از کم‌کردن حاشیه‌های درونی)
     * @param maxSize اندازهٔ دلخواه/پایه؛ هیچ‌وقت بزرگ‌تر از آن برنمی‌گردد
     * @param minSize کمترین اندازهٔ مجاز
     * @param maxLines بیشترین تعداد خط دلخواه برای خانه
     * @param measure پهنای [String] با اندازهٔ داده‌شده؛ با بزرگ‌ترشدن اندازه نباید کم شود
     */
    fun fitSize(
        text: String,
        availWidth: Float,
        maxSize: Float,
        minSize: Float,
        maxLines: Int,
        measure: (String, Float) -> Float
    ): Float {
        if (maxSize <= minSize) return maxSize
        if (availWidth <= 0f) return minSize
        val paragraphs = text.split('\n')
            .map { p -> p.split(WHITESPACE).filter { it.isNotEmpty() } }
            .filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return maxSize
        val words = paragraphs.flatten().distinct()

        fun wordsFit(size: Float) = words.all { measure(it, size) <= availWidth }
        fun linesFit(size: Float) = lineCount(paragraphs, availWidth, size, measure) <= maxLines

        val best = largest(minSize, maxSize) { wordsFit(it) && linesFit(it) }
            ?: largest(minSize, maxSize) { wordsFit(it) }
            ?: return minSize
        return best
    }

    /** بزرگ‌ترین اندازهٔ بین [lo] و [hi] که [ok] دارد؛ null اگر حتی [lo] نداشته باشد. [ok] یکنواست (با کوچک‌ترشدن بهتر می‌شود). */
    private fun largest(lo: Float, hi: Float, ok: (Float) -> Boolean): Float? {
        if (ok(hi)) return hi
        if (!ok(lo)) return null
        var good = lo
        var bad = hi
        repeat(10) {
            val mid = (good + bad) / 2f
            if (ok(mid)) good = mid else bad = mid
        }
        // به گام ۰٫۲۵ گرد می‌شود تا اندازه‌ها مرتب بمانند؛ هیچ‌وقت زیر lo نمی‌رود
        return (floor(good * 4f) / 4f).coerceAtLeast(lo)
    }

    /** تعداد خطوط متن پس از شکستن حریصانهٔ واژه‌ها در پهنای [avail]؛ واژهٔ بلندتر از پهنا یک خط حساب می‌شود. */
    internal fun lineCount(
        paragraphs: List<List<String>>,
        avail: Float,
        size: Float,
        measure: (String, Float) -> Float
    ): Int {
        val space = measure(" ", size)
        var lines = 0
        for (p in paragraphs) {
            lines++
            var cur = 0f
            var first = true
            for (w in p) {
                val ww = measure(w, size)
                when {
                    first -> { cur = ww; first = false }
                    cur + space + ww <= avail -> cur += space + ww
                    else -> { lines++; cur = ww }
                }
            }
        }
        return lines
    }
}
