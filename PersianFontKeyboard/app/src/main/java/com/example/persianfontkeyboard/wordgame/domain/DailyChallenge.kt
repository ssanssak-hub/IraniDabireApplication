package com.example.persianfontkeyboard.wordgame.domain

import java.util.Random
import java.util.TimeZone

/**
 * ابزار خالص «چالش روزانه»: شمارهٔ روز، متن تاریخ و انتخاب یک واژه برای هر روز.
 * خودِ واژهٔ امروز (برای ثابت‌ماندن در طول روز) در [com.example.persianfontkeyboard.wordgame.data.GameStats] ذخیره می‌شود.
 */
object DailyChallenge {
    private const val DAY_MS = 86_400_000L

    /** شمارهٔ روز (از ۱۹۷۰) به وقت محلی. */
    fun dayNumber(millis: Long = System.currentTimeMillis(), tz: TimeZone = TimeZone.getDefault()): Long =
        Math.floorDiv(millis + tz.getOffset(millis).toLong(), DAY_MS)

    /** متن تاریخ «سال-ماه-روز» از شمارهٔ روز (بدون وابستگی به java.time). */
    fun dateKey(day: Long): String {
        val z = day + 719468L
        val era = Math.floorDiv(z, 146097L)
        val doe = z - era * 146097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = doy - (153L * mp + 2L) / 5L + 1L
        val m = if (mp < 10L) mp + 3L else mp - 9L
        val year = if (m <= 2L) y + 1L else y
        return "%04d-%02d-%02d".format(year, m, d)
    }

    /**
     * شمارهٔ مرحلهٔ واژهٔ روز: تصادفیِ قطعی (بر پایهٔ روز و بازی) در بازهٔ مرحله‌هایی که کاربر به آن‌ها
     * نزدیک است (باز‌شده‌ها + چند مرحلهٔ بعد)، تا چالش نه خیلی آسان باشد نه دست‌نیافتنی.
     */
    fun pickIndex(day: Long, playId: String, wordCount: Int, unlocked: Int): Int {
        if (wordCount <= 0) return -1
        val window = maxOf(unlocked + 5, 12).coerceAtMost(wordCount)
        val seed = day * 1_000_003L + playId.hashCode().toLong()
        return Random(seed).nextInt(window)
    }
}
