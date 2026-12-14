package com.example.persianfontkeyboard.glyphrender

import kotlin.math.abs
import kotlin.math.max

/**
 * تبدیل اسکلتِ یک‌پیکسلی (خروجی نازک‌سازی) به چند «خط کشیدنی» به ترتیب؛ پایهٔ انیمیشن «ترتیب کشیدن حرف».
 * خالص و بدون اندروید است. ترتیب و جهت کشیدن حدسی (ابتکاری) است، نه ترتیب رسمی خوشنویسی:
 * هر خط از یک سر آزاد شروع می‌شود، ابتدا بالاترین سرها، و در خط‌های راست‌به‌چپ از سمت راست.
 */
object SkeletonTracer {

    class Pt(val x: Float, val y: Float)

    private val DX = intArrayOf(1, 0, -1, 0, 1, -1, -1, 1)
    private val DY = intArrayOf(0, 1, 0, -1, 1, 1, -1, -1)

    private fun neighbors(m: BooleanArray, w: Int, h: Int, x: Int, y: Int): Int {
        var n = 0
        for (d in 0 until 8) {
            val nx = x + DX[d]; val ny = y + DY[d]
            if (nx in 0 until w && ny in 0 until h && m[ny * w + nx]) n++
        }
        return n
    }

    /** [mask] اسکلت نازک‌شده (true = اسکلت). خط‌های کوتاه‌تر از [minLen] پیکسل حذف می‌شوند. */
    fun trace(mask: BooleanArray, w: Int, h: Int, rtl: Boolean, minLen: Int = 3): List<List<Pt>> {
        val visited = BooleanArray(w * h)
        val strokes = ArrayList<List<Pt>>()

        fun key(x: Int, y: Int): Float = y * 1.0f + (if (rtl) (w - x) else x) * 0.6f

        fun walk(sx: Int, sy: Int) {
            val pts = ArrayList<Pt>()
            var x = sx; var y = sy
            var pdx = 0; var pdy = 0
            visited[y * w + x] = true
            pts.add(Pt(x.toFloat(), y.toFloat()))
            while (true) {
                var best = -1
                var bestCost = Float.MAX_VALUE
                for (d in 0 until 8) {
                    val nx = x + DX[d]; val ny = y + DY[d]
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    if (!mask[ny * w + nx] || visited[ny * w + nx]) continue
                    // هزینه: تغییر جهت نسبت به گام قبلی + کمی ترجیح همسایهٔ چهارجهته
                    var cost = if (d < 4) 0f else 0.2f
                    if (pdx != 0 || pdy != 0) cost += (abs(DX[d] - pdx) + abs(DY[d] - pdy)) * 0.5f
                    if (cost < bestCost) { bestCost = cost; best = d }
                }
                if (best < 0) break
                pdx = DX[best]; pdy = DY[best]
                x += pdx; y += pdy
                visited[y * w + x] = true
                pts.add(Pt(x.toFloat(), y.toFloat()))
            }
            if (pts.size >= max(minLen, 1)) strokes.add(pts)
        }

        // نخست از سرهای آزاد (یک همسایه)، به ترتیب کلید
        while (true) {
            var bx = -1; var by = -1; var bk = Float.MAX_VALUE
            for (y in 0 until h) for (x in 0 until w) {
                if (!mask[y * w + x] || visited[y * w + x]) continue
                if (neighbors(mask, w, h, x, y) != 1) continue
                val k = key(x, y)
                if (k < bk) { bk = k; bx = x; by = y }
            }
            if (bx < 0) break
            walk(bx, by)
        }
        // سپس هر چه مانده (حلقه‌ها)
        while (true) {
            var bx = -1; var by = -1; var bk = Float.MAX_VALUE
            for (y in 0 until h) for (x in 0 until w) {
                if (!mask[y * w + x] || visited[y * w + x]) continue
                val k = key(x, y)
                if (k < bk) { bk = k; bx = x; by = y }
            }
            if (bx < 0) break
            walk(bx, by)
        }
        return strokes
    }

    /** مجموع طول چندخطی‌ها (برای زمان‌بندی انیمیشن). */
    fun totalLength(strokes: List<List<Pt>>): Float {
        var t = 0f
        for (s in strokes) for (i in 1 until s.size) {
            val dx = s[i].x - s[i - 1].x
            val dy = s[i].y - s[i - 1].y
            t += kotlin.math.sqrt(dx * dx + dy * dy)
        }
        return t
    }
}
