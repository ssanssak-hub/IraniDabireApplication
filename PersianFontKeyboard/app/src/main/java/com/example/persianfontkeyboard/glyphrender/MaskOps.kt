package com.example.persianfontkeyboard.glyphrender

import kotlin.math.max
import kotlin.math.min

/**
 * عملیات خالص (بدون اندروید) روی ماسک‌های جوهر: آستانهٔ اوتسو، کادر جوهر و بازنمونه‌گیری.
 * مقایسهٔ اسکن ↔ رندر خودکار ↔ دست‌خط همه از همین ماسک‌ها شروع می‌شود.
 */
object MaskOps {

    class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
        val w: Int get() = x1 - x0 + 1
        val h: Int get() = y1 - y0 + 1
    }

    /** آستانهٔ اوتسو روی خاکستری ۰..۲۵۵. */
    fun otsu(gray: IntArray): Int {
        val hist = IntArray(256)
        for (g in gray) hist[g.coerceIn(0, 255)]++
        val total = gray.size
        var sumAll = 0L
        for (t in 0..255) sumAll += t.toLong() * hist[t]
        var wB = 0
        var sumB = 0L
        var best = -1.0
        var thr = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toLong() * hist[t]
            val mB = sumB.toDouble() / wB
            val mF = (sumAll - sumB).toDouble() / wF
            val v = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (v > best) { best = v; thr = t }
        }
        return thr
    }

    /**
     * خاکستری ← ماسک جوهر. جوهر همیشه «طبقهٔ کم‌جمعیت‌تر» است؛ پس هم متن تیره روی زمینهٔ روشن و
     * هم متن روشن روی زمینهٔ تیره (سنگ‌نبشته) درست کار می‌کند.
     */
    fun binarize(gray: IntArray): BooleanArray {
        if (gray.isEmpty()) return BooleanArray(0)
        val thr = otsu(gray)
        var dark = 0
        for (g in gray) if (g <= thr) dark++
        val inkIsDark = dark <= gray.size - dark
        return BooleanArray(gray.size) { if (inkIsDark) gray[it] <= thr else gray[it] > thr }
    }

    /** کادر دور جوهر؛ null = جوهری نیست. [minCount] کمترین تعداد پیکسل جوهر. */
    fun inkBox(mask: BooleanArray, w: Int, h: Int, minCount: Int = 6): Box? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1; var n = 0
        for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) {
            n++
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
        if (n < minCount || x1 < x0 || y1 < y0) return null
        return Box(x0, y0, x1, y1)
    }

    /**
     * بخش [box] از ماسک مبدأ را با حفظ نسبت و در مرکز، در ماسکی به اندازهٔ [bw]×[bh] با حاشیهٔ [margin] می‌گذارد.
     * (میانگین‌گیری سطحی: هر پیکسل مقصد اگر دست‌کم ۳۵٪ سطحش جوهر باشد روشن می‌شود.)
     */
    fun fit(src: BooleanArray, sw: Int, box: Box, bw: Int, bh: Int, margin: Int = 3): BooleanArray {
        val out = BooleanArray(bw * bh)
        val aw = (bw - 2 * margin).coerceAtLeast(1)
        val ah = (bh - 2 * margin).coerceAtLeast(1)
        val s = min(aw.toFloat() / box.w, ah.toFloat() / box.h)
        val tw = max(1, (box.w * s).toInt())
        val th = max(1, (box.h * s).toInt())
        val ox = margin + (aw - tw) / 2
        val oy = margin + (ah - th) / 2
        for (ty in 0 until th) {
            val sy0 = box.y0 + (ty * box.h.toFloat() / th)
            val sy1 = box.y0 + ((ty + 1) * box.h.toFloat() / th)
            for (tx in 0 until tw) {
                val sx0 = box.x0 + (tx * box.w.toFloat() / tw)
                val sx1 = box.x0 + ((tx + 1) * box.w.toFloat() / tw)
                var on = 0
                var cnt = 0
                var yy = sy0.toInt()
                while (yy < max(sy1.toInt(), sy0.toInt() + 1) && yy <= box.y1) {
                    var xx = sx0.toInt()
                    while (xx < max(sx1.toInt(), sx0.toInt() + 1) && xx <= box.x1) {
                        cnt++
                        if (src[yy * sw + xx]) on++
                        xx++
                    }
                    yy++
                }
                if (cnt > 0 && on.toFloat() / cnt >= 0.35f) out[(oy + ty) * bw + (ox + tx)] = true
            }
        }
        return out
    }

    /** نسبت پهنا به بلندی کادر جوهر. */
    fun aspect(box: Box): Float = box.w.toFloat() / max(box.h, 1)

    /** درصد ۱..۹۹ برای نمایش. */
    fun percent(score: Float): Int = Math.round(score * 100f).coerceIn(1, 99)

    /**
     * آستانهٔ تطبیقی (میانگین محلی با تصویر انتگرالی)؛ برای عکس‌های با نور ناهمگن.
     * قطبیت (جوهر تیره یا روشن) از طبقهٔ کم‌جمعیت‌ترِ اوتسو تعیین می‌شود.
     */
    fun adaptive(gray: IntArray, w: Int, h: Int, win: Int = 15, bias: Float = 0.10f): BooleanArray {
        if (gray.isEmpty()) return BooleanArray(0)
        val thr = otsu(gray)
        var dark = 0
        for (g in gray) if (g <= thr) dark++
        val inkIsDark = dark <= gray.size - dark
        val integ = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += gray[y * w + x]
                integ[(y + 1) * (w + 1) + (x + 1)] = integ[y * (w + 1) + (x + 1)] + row
            }
        }
        val r = win / 2
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
            val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            val sum = integ[y1 * (w + 1) + x1] - integ[y0 * (w + 1) + x1] - integ[y1 * (w + 1) + x0] + integ[y0 * (w + 1) + x0]
            val mean = sum.toFloat() / ((x1 - x0) * (y1 - y0))
            val g = gray[y * w + x]
            out[y * w + x] = if (inkIsDark) g < mean * (1f - bias) else g > mean * (1f + bias)
        }
        return out
    }
}
