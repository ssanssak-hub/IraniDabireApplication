package com.example.persianfontkeyboard.glyphrender

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * تحلیل خط و ردیف‌بندی (خالص، بدون اندروید) روی ماسک جوهر:
 * یافتن زاویهٔ کجی سطرها (پروفایل تصویر)، و تقسیم به سطرها و واژه‌ها.
 */
object LayoutMath {

    class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
        val w: Int get() = x1 - x0 + 1
        val h: Int get() = y1 - y0 + 1
    }

    class LineBox(val box: Box, val words: List<Box>)

    /**
     * زاویهٔ کجی سطرها به درجه (مثبت = سطر به سمت راست پایین می‌رود). برای صاف‌کردن تصویر
     * باید به اندازهٔ منفی همین زاویه چرخاند. جست‌وجو در ‎±۱۵°‎ است.
     */
    fun skewDegrees(mask: BooleanArray, w: Int, h: Int): Float {
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        val stride = max(1, mask.count { it } / 6000)
        var k = 0
        for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) {
            if (k++ % stride == 0) { xs.add(x); ys.add(y) }
        }
        if (xs.size < 30) return 0f
        fun score(deg: Float): Double {
            val r = deg * PI.toFloat() / 180f
            val c = cos(r); val s = sin(r)
            var mn = Float.MAX_VALUE; var mx = -Float.MAX_VALUE
            val yy = FloatArray(xs.size) { i -> ys[i] * c - xs[i] * s }
            for (v in yy) { mn = min(mn, v); mx = max(mx, v) }
            val hist = IntArray((mx - mn).toInt() + 2)
            for (v in yy) hist[(v - mn).toInt()]++
            var sc = 0.0
            for (c2 in hist) sc += c2.toDouble() * c2
            return sc
        }
        var best = 0f; var bs = score(0f)
        var a = -15f
        while (a <= 15f) { val sc = score(a); if (sc > bs) { bs = sc; best = a }; a += 1f }
        var b = best - 1f
        while (b <= best + 1f) { val sc = score(b); if (sc > bs) { bs = sc; best = b }; b += 0.25f }
        return best
    }

    private fun runs(on: BooleanArray): List<IntArray> {
        val out = ArrayList<IntArray>()
        var s = -1
        for (i in on.indices) {
            if (on[i] && s < 0) s = i
            if (!on[i] && s >= 0) { out.add(intArrayOf(s, i - 1)); s = -1 }
        }
        if (s >= 0) out.add(intArrayOf(s, on.size - 1))
        return out
    }

    /** سطرها (بالا به پایین) و در هر سطر واژه‌ها (چپ به راست). تصویر باید صاف شده باشد. */
    fun segment(mask: BooleanArray, w: Int, h: Int): List<LineBox> {
        val rows = IntArray(h)
        for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) rows[y]++
        val maxRow = rows.maxOrNull() ?: 0
        if (maxRow < 2) return emptyList()
        val thr = max(1, (maxRow * 0.08f).roundToInt())
        var rs = runs(BooleanArray(h) { rows[it] > thr })
        if (rs.isEmpty()) return emptyList()
        // ادغام سطرهای نزدیک (نقطه‌ها و اعراب بالا و پایین خط)
        val avgH = rs.map { it[1] - it[0] + 1 }.average().toFloat()
        val gapMax = max(2, (avgH * 0.25f).roundToInt())
        val merged = ArrayList<IntArray>()
        for (r in rs) {
            val last = merged.lastOrNull()
            if (last != null && r[0] - last[1] - 1 <= gapMax) last[1] = r[1] else merged.add(intArrayOf(r[0], r[1]))
        }
        val medH = merged.map { it[1] - it[0] + 1 }.sorted().let { it[it.size / 2] }
        rs = merged.filter { it[1] - it[0] + 1 >= max(5, (medH * 0.4f).roundToInt()) }

        val out = ArrayList<LineBox>()
        for (r in rs) {
            val lh = r[1] - r[0] + 1
            val cols = BooleanArray(w) { x -> (r[0]..r[1]).any { y -> mask[y * w + x] } }
            val gapThr = max(3, (lh * 0.3f).roundToInt())
            // قطعه‌های پر با فاصله‌های کوچک‌تر از gapThr یکی می‌شوند
            val segs = ArrayList<IntArray>()
            for (c in runs(cols)) {
                val last = segs.lastOrNull()
                if (last != null && c[0] - last[1] - 1 < gapThr) last[1] = c[1] else segs.add(intArrayOf(c[0], c[1]))
            }
            val words = ArrayList<Box>()
            for (sg in segs) {
                var y0 = r[1]; var y1 = r[0]
                for (y in r[0]..r[1]) for (x in sg[0]..sg[1]) if (mask[y * w + x]) { if (y < y0) y0 = y; if (y > y1) y1 = y }
                if (y1 >= y0 && sg[1] - sg[0] >= 2) words.add(Box(sg[0], y0, sg[1], y1))
            }
            if (words.isNotEmpty()) {
                out.add(LineBox(Box(words.minOf { it.x0 }, words.minOf { it.y0 }, words.maxOf { it.x1 }, words.maxOf { it.y1 }), words))
            }
        }
        return out
    }
}
