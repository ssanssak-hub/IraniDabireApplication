package com.example.persianfontkeyboard.wordgame.domain

import java.util.Random

/** «مسابقهٔ هفتگی»: برای هر بازی (زبان + خط) در هر هفته یک مجموعهٔ ثابتِ چند واژه؛ خالص و بدون اندروید. */
object WeeklyChallenge {
    const val SIZE = 7

    /** شمارهٔ هفته (هفته از دوشنبه شروع می‌شود؛ ۱۹۷۰-۰۱-۰۱ پنجشنبه بود). */
    fun weekNumber(day: Long): Long = Math.floorDiv(day + 3L, 7L)

    /** برچسب هفته برای ذخیره‌سازی. */
    fun weekId(day: Long): String = "w" + weekNumber(day)

    /**
     * شمارهٔ مرحله‌های مسابقه: تصادفیِ قطعی (بر پایهٔ هفته و بازی) و بدون تکرار، از مرحله‌های نزدیک به پیشرفت کاربر
     * (باز‌شده‌ها + چند مرحلهٔ بعد). همه در طول هفته ثابت می‌مانند و برای همهٔ کاربرانِ هم‌پیشرفت یکی‌اند.
     */
    fun pickIndices(week: Long, playId: String, wordCount: Int, unlocked: Int, n: Int = SIZE): List<Int> {
        if (wordCount <= 0) return emptyList()
        val window = maxOf(unlocked + 8, 20).coerceAtMost(wordCount)
        val all = (0 until window).toMutableList()
        all.shuffle(Random(week * 1_000_033L + playId.hashCode().toLong()))
        return all.take(minOf(n, window)).sorted()
    }
}
