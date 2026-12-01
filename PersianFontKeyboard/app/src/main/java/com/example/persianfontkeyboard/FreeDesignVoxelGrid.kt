package com.example.persianfontkeyboard

import kotlin.math.floor
import kotlin.math.hypot

/**
 * شبکهٔ وکسلِ قلم «ماینکرافت / وکسل» ([FreeDesignPens3DStatic]).
 *
 * مسیر صاف‌شدهٔ لمس را به «خانه‌های» مربعیِ هم‌اندازه روی یک شبکهٔ سراسری تبدیل می‌کند.
 * شبکه از مبدأ بوم شروع می‌شود؛ پس ضربه‌های جدا که اندازهٔ قلمشان یکی است روی همان شبکه می‌نشینند.
 *
 * ویژگی مهم: خانه‌ها همیشه «۴-همسایه»اند (لبه‌به‌لبه؛ نه فقط گوشه‌به‌گوشه)،
 * پس مکعب‌ها بی‌هیچ شکافی به هم می‌چسبند و ضربه یک‌دست و پیوسته می‌ماند.
 *
 * این شیء عمداً وابسته به اندروید نیست تا با تست واحد بررسی شود.
 */
internal object FreeDesignVoxelGrid {

    /** سقف خانه‌ها برای ضربه‌های بسیار بلند؛ اندازهٔ خانه خودکار بزرگ‌تر می‌شود تا گوشی کند نشود. */
    const val MAX_CELLS_HINT = 300f

    /** سقف ایمنیِ گام‌های نمونه‌برداریِ یک قطعهٔ مسیر (برای مختصات غیرعادیِ بسیار دور). */
    private const val MAX_STEPS = 4000

    /** اندازهٔ خانه: دست‌کم [size]×۰٫۹ و ۶ پیکسل؛ برای مسیر بسیار بلند بزرگ‌تر. */
    fun cellSize(size: Float, pathLen: Float): Float {
        val base = if (size * 0.9f > 6f) size * 0.9f else 6f
        val cap = pathLen / MAX_CELLS_HINT
        return if (cap > base) cap else base
    }

    /**
     * خانه‌هایی که مسیر از آن‌ها می‌گذرد، به‌صورت gx0,gy0,gx1,gy1,… (بدون تکرار و به ترتیب پیمایش).
     * نقطه‌های غیرعددی (NaN/Infinity) نادیده گرفته می‌شوند؛ اگر نقطهٔ معتبری نباشد خروجی خالی است.
     */
    fun cells(px: FloatArray, py: FloatArray, n: Int, c: Float): IntArray {
        if (n <= 0 || !(c > 0f)) return IntArray(0)
        val seen = HashSet<Long>()
        val list = ArrayList<Int>()

        fun add(gx: Int, gy: Int) {
            val key = (gx.toLong() shl 32) or (gy.toLong() and 0xFFFFFFFFL)
            if (seen.add(key)) {
                list.add(gx)
                list.add(gy)
            }
        }

        var has = false
        var pgx = 0
        var pgy = 0
        var vx = 0f   // آخرین نقطهٔ معتبر مسیر
        var vy = 0f
        var sx = 0f   // آخرین نمونه‌ای که روی مسیر بررسی شد
        var sy = 0f
        for (i in 0 until n) {
            val x1 = px[i]
            val y1 = py[i]
            if (!x1.isFinite() || !y1.isFinite()) continue
            if (!has) {
                pgx = floor(x1 / c).toInt()
                pgy = floor(y1 / c).toInt()
                add(pgx, pgy)
                vx = x1; vy = y1; sx = x1; sy = y1
                has = true
                continue
            }
            val dist = hypot(x1 - vx, y1 - vy)
            // گام نمونه‌برداری ≤ یک‌چهارم خانه؛ پس در هر گام حداکثر یک خانه عوض می‌شود
            val steps = ((dist / (c * 0.25f)).toInt() + 1).coerceAtMost(MAX_STEPS)
            for (k in 1..steps) {
                val t = k / steps.toFloat()
                val x = vx + (x1 - vx) * t
                val y = vy + (y1 - vy) * t
                val gx = floor(x / c).toInt()
                val gy = floor(y / c).toInt()
                if (gx != pgx || gy != pgy) {
                    if (gx != pgx && gy != pgy) {
                        // پرش قطری از کنار گوشه: یک خانهٔ میانی (همانی که مسیر بیشتر در آن بوده) می‌افزاییم
                        val mgx = floor((sx + x) * 0.5f / c).toInt()
                        val mgy = floor((sy + y) * 0.5f / c).toInt()
                        if (mgx == pgx && mgy == gy) add(pgx, gy) else add(gx, pgy)
                    }
                    add(gx, gy)
                    pgx = gx
                    pgy = gy
                }
                sx = x
                sy = y
            }
            vx = x1
            vy = y1
        }
        val out = IntArray(list.size)
        for (i in out.indices) out[i] = list[i]
        return out
    }
}
