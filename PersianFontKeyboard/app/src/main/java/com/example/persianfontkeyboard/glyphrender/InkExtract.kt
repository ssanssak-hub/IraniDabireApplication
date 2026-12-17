package com.example.persianfontkeyboard.glyphrender

import kotlin.math.max
import kotlin.math.min

/**
 * جداسازی «جوهر» از زمینه برای عکس‌های کتیبه، دست‌نوشته و متن.
 *
 * مشکل روش پیشین (آستانهٔ محلی با پنجرهٔ کوچک): در حرف‌های بزرگ و ضخیم، میانگین محلیِ داخل خطِ ضخیم
 * با خودِ جوهر برابر می‌شد و فقط «لبهٔ» حرف روشن می‌ماند؛ یعنی شکل اسکن‌شده توخالی (دو خط موازی) درمی‌آمد و
 * اسکلت‌گیری و مقایسه با رندر خودکار و دست‌خط خراب می‌شد.
 *
 * روش تازه: آستانهٔ محلی با پنجرهٔ «بزرگ» (برای نور ناهمگن) + آستانهٔ سراسری اوتسو برای بخش‌های کاملاً
 * جداافتاده از زمینه. قطبیت (جوهر تیره یا روشن) از طبقهٔ کم‌جمعیت‌تر تعیین می‌شود.
 */
object InkExtract {

    /** ماسک جوهر از خاکستری ۰..۲۵۵ (ردیف‌به‌ردیف، اندازهٔ [w]×[h]). */
    fun mask(gray: IntArray, w: Int, h: Int, minWindow: Int = 31): BooleanArray {
        if (gray.isEmpty() || w <= 0 || h <= 0) return BooleanArray(0)
        val thr = MaskOps.otsu(gray)
        var dark = 0
        for (g in gray) if (g <= thr) dark++
        val inkIsDark = dark <= gray.size - dark
        val globalFrac = (if (inkIsDark) dark else gray.size - dark).toFloat() / gray.size

        // تصویر انتگرالی برای میانگین محلی
        val iw = w + 1
        val integ = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += gray[y * w + x]
                integ[(y + 1) * iw + (x + 1)] = integ[y * iw + (x + 1)] + row
            }
        }
        // پنجرهٔ بزرگ: ضخیم‌ترین خط تا نیمهٔ پنجره پر درمی‌آید
        val r = (min(w, h) / 3).coerceIn(minWindow, 255) / 2
        val bias = 7
        val globalOk = globalFrac in 0.005f..0.45f
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
                val sum = integ[y1 * iw + x1] - integ[y0 * iw + x1] - integ[y1 * iw + x0] + integ[y0 * iw + x0]
                val mean = (sum / ((x1 - x0) * (y1 - y0))).toInt()
                val g = gray[y * w + x]
                val local = if (inkIsDark) g < mean - bias else g > mean + bias
                // بخش‌هایی که به‌روشنی از آستانهٔ سراسری جوهرند (حتی اگر میانگین محلی را خراب کنند)
                val strong = globalOk && (if (inkIsDark) g < thr - 25 else g > thr + 25)
                out[y * w + x] = local || strong
            }
        }
        return out
    }

    /** حفره‌های ریزِ داخل جوهر (۱ تا ۲ پیکسل، نویز عکس) را پر می‌کند. */
    fun closeSpecks(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = m.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            if (m[y * w + x]) continue
            var n = 0
            if (m[y * w + x - 1]) n++
            if (m[y * w + x + 1]) n++
            if (m[(y - 1) * w + x]) n++
            if (m[(y + 1) * w + x]) n++
            if (n >= 3) out[y * w + x] = true
        }
        return out
    }
}
