package com.example.persianfontkeyboard.dictionary.vr

/**
 * جای نقشهٔ کوچک روی صفحه. جای نقشه به‌صورت «کسری از فضای خالی» ذخیره می‌شود (۰ = چپ/بالا، ۱ = راست/پایین)،
 * پس با چرخش صفحه یا عوض‌شدن اندازهٔ پنجره همچنان جای درست می‌ماند و هرگز از صفحه بیرون نمی‌زند.
 * منطق خالص است (بدون اندروید) تا آزمون‌پذیر باشد.
 */
object VrMapLayout {
    /** هنوز جایی انتخاب نشده؛ نقشه وسطِ بالای صفحه است. */
    const val NO_POS = -1f

    fun isSet(f: Float): Boolean = f >= 0f

    /** مختصات چپ (یا بالا) به پیکسل برای کسر [f]. */
    fun toPx(f: Float, parentSize: Int, viewSize: Int): Int {
        val room = (parentSize - viewSize).coerceAtLeast(0)
        return (f.coerceIn(0f, 1f) * room).toInt()
    }

    /** پیکسل چپ (یا بالا) به کسر ۰..۱؛ بیرون از صفحه به لبه می‌چسبد. */
    fun toFraction(px: Float, parentSize: Int, viewSize: Int): Float {
        val room = parentSize - viewSize
        return if (room <= 0) 0f else (px / room).coerceIn(0f, 1f)
    }

    /** اندازهٔ نقشه: ۰ کوچک، ۱ متوسط، ۲ بزرگ. */
    fun scaleFor(index: Int): Float = when (index.coerceIn(0, 2)) {
        0 -> 1f
        1 -> 1.4f
        else -> 1.8f
    }

    fun nextSize(index: Int): Int = (index.coerceIn(0, 2) + 1) % 3
}
