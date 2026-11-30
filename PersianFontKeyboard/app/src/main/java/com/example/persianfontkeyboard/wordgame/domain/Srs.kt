package com.example.persianfontkeyboard.wordgame.domain

/**
 * مرور فاصله‌دار (جعبهٔ لایتنر) برای واژه‌های بازی؛ خالص و بدون اندروید.
 * واژه‌ای که بی‌خطا حل شود یک جعبه بالا می‌رود و دیرتر دوباره می‌آید؛ اگر غلط یا با راهنما حل شود به جعبهٔ صفر
 * برمی‌گردد و همان روز برای مرور آماده است.
 */
object Srs {
    /** فاصلهٔ مرور (روز) برای هر جعبه. */
    val INTERVAL_DAYS = intArrayOf(0, 1, 2, 4, 8, 16, 32)
    val MAX_BOX: Int get() = INTERVAL_DAYS.size - 1

    fun nextBox(box: Int, correct: Boolean): Int =
        if (correct) (box.coerceIn(0, MAX_BOX) + 1).coerceAtMost(MAX_BOX) else 0

    /** شمارهٔ روزی که واژه باید دوباره مرور شود. */
    fun dueDay(today: Long, box: Int): Long = today + INTERVAL_DAYS[box.coerceIn(0, MAX_BOX)]

    fun isDue(dueDay: Long, today: Long): Boolean = dueDay <= today
}
