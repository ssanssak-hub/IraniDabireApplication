package com.example.persianfontkeyboard.glyphrender

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * «بهبود عکس» پیش از خواندن نشانه‌ها (برای سنگ‌نبشته‌ها و عکس‌های سایه‌دار):
 *  ۱) یکنواخت‌کردن روشنایی: هر پیکسل بر میانگین بزرگِ اطرافش تقسیم می‌شود (سایه و نور ناهمگن حذف می‌شود)،
 *  ۲) کشیدن کنتراست (صدک ۱ تا ۹۹)،
 *  ۳) صاف‌کردن کجیِ کم.
 * نتیجه خاکستری است؛ جوهر تیره یا روشن بودنش همچنان خودکار تشخیص داده می‌شود.
 */
object ImageEnhance {

    fun enhance(src: Bitmap, deskew: Boolean = true): Bitmap {
        val w = src.width; val h = src.height
        if (w < 16 || h < 16) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h) {
            val c = px[it]
            ((c shr 16 and 0xFF) * 30 + (c shr 8 and 0xFF) * 59 + (c and 0xFF) * 11) / 100
        }
        // میانگین بزرگ با تصویر انتگرالی
        val iw = w + 1
        val integ = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += gray[y * w + x]
                integ[(y + 1) * iw + (x + 1)] = integ[y * iw + (x + 1)] + row
            }
        }
        val r = max(8, max(w, h) / 10)
        val flat = FloatArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - r); val x1 = min(w, x + r + 1)
                val sum = integ[y1 * iw + x1] - integ[y0 * iw + x1] - integ[y1 * iw + x0] + integ[y0 * iw + x0]
                val mean = sum.toFloat() / ((x1 - x0) * (y1 - y0))
                flat[y * w + x] = 128f * gray[y * w + x] / (mean + 1f)
            }
        }
        // کشیدن کنتراست با صدک ۱ و ۹۹
        val hist = IntArray(512)
        for (v in flat) hist[v.toInt().coerceIn(0, 511)]++
        val total = flat.size
        var acc = 0; var lo = 0
        while (lo < 511 && acc + hist[lo] < total * 0.01) { acc += hist[lo]; lo++ }
        acc = 0; var hi = 511
        while (hi > 0 && acc + hist[hi] < total * 0.01) { acc += hist[hi]; hi-- }
        if (hi - lo < 20) { lo = 0; hi = 255 }
        val span = (hi - lo).toFloat()
        val out = IntArray(w * h)
        val med = IntArray(256)
        for (i in out.indices) {
            val v = (((flat[i] - lo) / span) * 255f).toInt().coerceIn(0, 255)
            med[v]++
            out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        var bmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        if (!deskew) return bmp

        // صاف‌کردن کجی
        val angle = try { skew(bmp) } catch (_: Throwable) { 0f }
        if (abs(angle) >= 0.7f) {
            var cnt = 0; var fill = 128
            for (v in 0..255) { cnt += med[v]; if (cnt >= total / 2) { fill = v; break } }
            try {
                val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(-angle) }, true)
                val flatBg = Bitmap.createBitmap(rot.width, rot.height, Bitmap.Config.ARGB_8888)
                Canvas(flatBg).apply {
                    drawColor((0xFF shl 24) or (fill shl 16) or (fill shl 8) or fill)
                    drawBitmap(rot, 0f, 0f, null)
                }
                rot.recycle()
                bmp.recycle()
                bmp = flatBg
            } catch (_: Throwable) { }
        }
        return bmp
    }

    private fun skew(bmp: Bitmap): Float {
        val m = max(bmp.width, bmp.height)
        val sc = if (m > 640) 640f / m else 1f
        val w = max(1, (bmp.width * sc).toInt()); val h = max(1, (bmp.height * sc).toInt())
        val small = if (sc < 1f) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bmp) small.recycle()
        val gray = IntArray(px.size) { px[it] and 0xFF }
        return LayoutMath.skewDegrees(InkExtract.mask(gray, w, h), w, h)
    }
}
