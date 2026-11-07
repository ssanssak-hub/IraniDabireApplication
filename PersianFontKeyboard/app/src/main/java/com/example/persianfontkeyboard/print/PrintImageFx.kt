package com.example.persianfontkeyboard.print

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint

/**
 * پردازش تصویر پیش از چاپ: حالت رنگ، روشنایی/کنتراست/اشباع، وارونه، آینه، چرخش،
 * سیاه‌وسفید آستانه‌ای و Dither (Floyd–Steinberg) و حالت کم‌جوهر.
 */
object PrintImageFx {

    fun hasPixelWork(s: PrintSettings): Boolean =
        s.rotateDeg % 360 != 0 || s.mirror || s.invert ||
            s.brightness != 0 || s.contrast != 0 || s.saturation != 0 ||
            s.colorMode != ColorMode.COLOR

    private fun cm(scale: Float, offset: Float): ColorMatrix = ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, offset,
            0f, scale, 0f, 0f, offset,
            0f, 0f, scale, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )
    )

    private fun buildColorMatrix(s: PrintSettings): ColorMatrix? {
        var any = false
        val m = ColorMatrix()
        if (s.saturation != 0 && s.colorMode == ColorMode.COLOR) {
            val sat = (1f + s.saturation / 100f).coerceIn(0f, 2f)
            val t = ColorMatrix()
            t.setSaturation(sat)
            m.postConcat(t)
            any = true
        }
        if (s.contrast != 0 || s.brightness != 0) {
            val c = (1f + s.contrast / 100f).coerceIn(0f, 2f)
            val off = 128f * (1f - c) + s.brightness * 2.55f
            m.postConcat(cm(c, off))
            any = true
        }
        if (s.colorMode == ColorMode.GRAY || s.colorMode == ColorMode.BW || s.colorMode == ColorMode.DITHER) {
            val g = ColorMatrix()
            g.setSaturation(0f)
            m.postConcat(g)
            any = true
        }
        if (s.invert) {
            m.postConcat(cm(-1f, 255f))
            any = true
        }
        if (s.colorMode == ColorMode.INK_SAVER) {
            val p = (s.inkSaverPct / 100f).coerceIn(0f, 0.8f)
            m.postConcat(cm(1f - p, 255f * p))
            any = true
        }
        return if (any) m else null
    }

    /**
     * یک نسخهٔ پردازش‌شده می‌سازد. اگر کاری لازم نباشد خود [src] برگردانده می‌شود.
     * منبع هرگز recycle نمی‌شود؛ مدیریت آن با فراخواننده است.
     */
    fun process(src: Bitmap, s: PrintSettings): Bitmap {
        if (!hasPixelWork(s)) return src
        var cur = src

        // ۱) چرخش و آینه
        val rot = ((s.rotateDeg % 360) + 360) % 360
        if (rot != 0 || s.mirror) {
            val mx = Matrix()
            if (rot != 0) mx.postRotate(rot.toFloat())
            if (s.mirror) mx.postScale(-1f, 1f)
            val t = Bitmap.createBitmap(cur, 0, 0, cur.width, cur.height, mx, true)
            cur = t
        }

        // ۲) ماتریس رنگ
        val colorMatrix = buildColorMatrix(s)
        if (colorMatrix != null) {
            val out = Bitmap.createBitmap(cur.width, cur.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawColor(Color.WHITE)
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            p.colorFilter = ColorMatrixColorFilter(colorMatrix)
            c.drawBitmap(cur, 0f, 0f, p)
            if (cur !== src) cur.recycle()
            cur = out
        } else if (cur === src) {
            // فقط برای اطمینان از زمینهٔ سفید (شفافیت چاپ نمی‌شود)
            val out = Bitmap.createBitmap(cur.width, cur.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawColor(Color.WHITE)
            c.drawBitmap(cur, 0f, 0f, null)
            cur = out
        }

        // ۳) سیاه‌وسفید واقعی
        if (s.colorMode == ColorMode.BW) {
            thresholdInPlace(cur, s.threshold.coerceIn(1, 254))
        } else if (s.colorMode == ColorMode.DITHER) {
            ditherInPlace(cur, s.threshold.coerceIn(1, 254))
        }
        return cur
    }

    private fun lum(px: Int): Int =
        (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000

    private fun thresholdInPlace(bmp: Bitmap, t: Int) {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                row[x] = if (lum(row[x]) < t) Color.BLACK else Color.WHITE
            }
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    private fun ditherInPlace(bmp: Bitmap, cutoff: Int) {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        var cur = FloatArray(w + 2)
        var next = FloatArray(w + 2)
        val cut = cutoff.toFloat()
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            java.util.Arrays.fill(next, 0f)
            for (x in 0 until w) {
                val old = lum(row[x]) + cur[x + 1]
                val nv = if (old < cut) 0f else 255f
                val err = old - nv
                row[x] = if (nv == 0f) Color.BLACK else Color.WHITE
                cur[x + 2] += err * 7f / 16f
                next[x] += err * 3f / 16f
                next[x + 1] += err * 5f / 16f
                next[x + 2] += err * 1f / 16f
            }
            bmp.setPixels(row, 0, w, 0, y, w, 1)
            val tmp = cur
            cur = next
            next = tmp
        }
    }
}
