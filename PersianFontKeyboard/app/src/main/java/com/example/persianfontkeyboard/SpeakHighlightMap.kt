package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.WordHighlight

/**
 * منطق خالص (بدون اندروید) هایلایت «کلمه‌ای که الان خوانده می‌شود» هنگام خواندن پیام با صدا.
 *
 * موتور گفتار متنِ «برنامهٔ خواندن» ([SpeechQuick.planFor]) را می‌خواند که ممکن است با متن پیام کمی فرق کند
 * (پاک‌سازی، تبدیل خط‌های کهن). پس جایگاه به‌دست‌آمده از موتور به شمارهٔ کلمه در متن پیام برگردانده می‌شود.
 * دو منبع جایگاه هست: بازهٔ نویسه‌ها (موتور گوشی، دقیق) و زمان پخش فایل صدا (موتورهای عصبی، برآورد با وزن طول کلمه‌ها).
 */
object SpeakHighlightMap {

    /** شمارهٔ کلمه‌ای که نویسهٔ [pos] در آن است (یا نزدیک‌ترین کلمهٔ بعدی)؛ ‎-۱ اگر کلمه‌ای نیست. */
    fun wordAtChar(ranges: List<IntArray>, pos: Int): Int {
        if (ranges.isEmpty()) return -1
        for (i in ranges.indices) if (pos < ranges[i][1]) return i
        return ranges.size - 1
    }

    /** شمارهٔ کلمه در متن برنامهٔ خواندن ← شمارهٔ کلمه در متن پیام (هم‌تعداد: همان؛ وگرنه به‌نسبت). */
    fun mapIndex(planIdx: Int, planCount: Int, rawCount: Int): Int {
        if (planIdx < 0 || planCount <= 0 || rawCount <= 0) return -1
        if (planCount == rawCount) return planIdx.coerceIn(0, rawCount - 1)
        return (planIdx.toLong() * rawCount / planCount).toInt().coerceIn(0, rawCount - 1)
    }

    /** کلمهٔ در حال گفته‌شدن از روی جایگاه [posMs] در فایلی به طول [durMs]. */
    fun wordAtTime(ranges: List<IntArray>, posMs: Int, durMs: Int): Int {
        if (ranges.isEmpty() || durMs <= 0) return -1
        return WordHighlight.currentWord(ranges, WordHighlight.progress(posMs.toDouble(), 0.0, durMs.toDouble()))
    }

    /** برآورد زمان خواندن (میلی‌ثانیه) برای موتوری که جایگاه کلمه نمی‌دهد: حدود ۱۴ نویسه در ثانیه × سرعت. */
    fun estimateMs(chars: Int, rate: Float): Long {
        val perSec = 14.0 * rate.coerceIn(0.3f, 3f)
        return (chars.coerceAtLeast(1) * 1000.0 / perSec).toLong().coerceAtLeast(800L)
    }
}
