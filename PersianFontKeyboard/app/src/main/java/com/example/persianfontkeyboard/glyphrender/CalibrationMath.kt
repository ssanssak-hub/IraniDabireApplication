package com.example.persianfontkeyboard.glyphrender

/**
 * کالیبره‌کردن آستانه‌های درصد (خالص، بدون اندروید).
 * از چند «نمونهٔ درست» (کشیدن همان حرف) و چند «نمونهٔ نادرست» (همان نقاشی در برابر حرفی دیگر)
 * مرز بین «شبیه» و «متفاوت» را برای دست و دوربین خود کاربر پیدا می‌کند.
 */
object CalibrationMath {

    class Thresholds(
        /** تمرین: «عالی»، «خوب» و «نزدیک». */
        val excellent: Float, val good: Float, val close: Float,
        /** اسکن: زیر این مقدار حرف قرمز می‌شود / زیر این مقدار برای حرف پیشنهاد اصلاح ساخته می‌شود. */
        val scanWeak: Float, val scanSuggest: Float
    )

    val DEFAULT = Thresholds(0.70f, 0.55f, 0.40f, 0.35f, 0.50f)

    /** null = نمونه‌ها کم یا جداییِ درست/نادرست آن‌قدر کم است که کالیبره‌کردن قابل‌اعتماد نیست. */
    fun derive(pos: List<Float>, neg: List<Float>): Thresholds? {
        if (pos.size < 3 || neg.size < 3) return null
        val mp = pos.average().toFloat()
        val mn = neg.average().toFloat()
        if (mp - mn < 0.10f) return null
        val mid = (mp + mn) / 2f
        val close = mid.coerceIn(0.2f, 0.8f)
        var good = ((mid + mp) / 2f).coerceAtLeast(close + 0.03f)
        var excellent = mp.coerceIn(0.5f, 0.97f).coerceAtLeast(good + 0.03f)
        excellent = excellent.coerceAtMost(0.98f)
        good = good.coerceAtMost(excellent - 0.01f)
        val weak = ((mn + mid) / 2f).coerceIn(0.2f, 0.5f)
        val sug = mid.coerceIn(0.3f, 0.65f).coerceAtLeast(weak + 0.05f)
        return Thresholds(excellent, good, close, weak, sug)
    }
}
