package com.example.persianfontkeyboard.glyphrender

import kotlin.math.min

/** مرور فاصله‌دار (جعبهٔ لایتنر) برای حرف‌های ضعیف؛ خالص و بدون اندروید. */
object Leitner {
    const val MAX_BOX = 5
    private const val DAY = 24L * 60 * 60 * 1000
    /** فاصلهٔ مرور بعدی (روز) برای جعبه‌های ۰..۵. */
    private val DAYS = intArrayOf(0, 1, 2, 4, 8, 16)

    class Item(val box: Int, val due: Long)

    fun start(now: Long) = Item(1, now)

    /** موفقیت = یک جعبه بالاتر؛ شکست = برگشت به جعبهٔ ۱. */
    fun next(item: Item?, success: Boolean, now: Long): Item {
        val b = if (success) min(MAX_BOX, (item?.box ?: 1) + 1) else 1
        return Item(b, now + DAYS[b] * DAY)
    }

    fun isDue(item: Item, now: Long) = item.due <= now

    fun encode(i: Item) = "${i.box},${i.due}"
    fun decode(s: String?): Item? {
        val p = s?.split(',') ?: return null
        if (p.size != 2) return null
        val b = p[0].toIntOrNull() ?: return null
        val d = p[1].toLongOrNull() ?: return null
        return if (b in 1..MAX_BOX) Item(b, d) else null
    }
}
