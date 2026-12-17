package com.example.persianfontkeyboard.translate

/**
 * منطق خالص (بدون اندروید) «هایلایت کلمهٔ در حال گفته‌شدن» روی زیرنویس زنده، مثل رونویسیِ تلگرام.
 *
 * زمان شروع و پایان هر جمله از موتور گفتار دقیق است؛ کلمهٔ فعلی با پیشرفتِ زمان در همان بازه و با «وزن» طول کلمه‌ها
 * (کلمهٔ بلندتر زمان بیشتری می‌گیرد) برآورد می‌شود. همین روش برای متن اصلی و برای ترجمه به‌کار می‌رود؛ ترجمه زمان‌بندیِ
 * خودش را ندارد، پس کلمهٔ هم‌جایگاه در جمله هایلایت می‌شود (برآورد، نه زمان واقعیِ تلفظ).
 */
object WordHighlight {
    /** فقط ترجمه */
    const val MODE_TRANSLATION = 0
    /** فقط متن اصلی (همان تبدیل صدا به متن) */
    const val MODE_ORIGINAL = 1
    /** هر دو */
    const val MODE_BOTH = 2

    /** بازهٔ [شروع، پایان) هر کلمه (جداشده با فاصله) در [text]. */
    fun wordRanges(text: String): List<IntArray> {
        val out = ArrayList<IntArray>()
        val n = text.length
        var i = 0
        while (i < n) {
            while (i < n && text[i].isWhitespace()) i++
            if (i >= n) break
            val s = i
            while (i < n && !text[i].isWhitespace()) i++
            out.add(intArrayOf(s, i))
        }
        return out
    }

    /** پیشرفت [pos] در بازهٔ [start, end] بین ۰ و ۱؛ بازهٔ نامعتبر = تمام‌شده. */
    fun progress(pos: Double, start: Double, end: Double): Double {
        val d = end - start
        if (d <= 0.0) return 1.0
        return ((pos - start) / d).coerceIn(0.0, 1.0)
    }

    private fun weight(r: IntArray): Double = (r[1] - r[0]) + 2.0

    /** نمایهٔ کلمه‌ای که در پیشرفت [progress] گفته می‌شود؛ ‎-۱ اگر کلمه‌ای نیست. */
    fun currentWord(ranges: List<IntArray>, progress: Double): Int {
        if (ranges.isEmpty()) return -1
        var total = 0.0
        for (r in ranges) total += weight(r)
        val target = progress.coerceIn(0.0, 1.0) * total
        var acc = 0.0
        for (i in ranges.indices) {
            acc += weight(ranges[i])
            if (target <= acc) return i
        }
        return ranges.size - 1
    }

    /** آیا در حالت [mode] این متن (اصلی یا ترجمه) هایلایت شود؟ */
    fun applies(mode: Int, isOriginal: Boolean): Boolean =
        mode == MODE_BOTH || (mode == MODE_ORIGINAL && isOriginal) || (mode == MODE_TRANSLATION && !isOriginal)
}
