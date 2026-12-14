package com.example.persianfontkeyboard.glyphrender

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max

/**
 * تحلیل خط و ردیف‌بندی خودکار روی عکس: صاف‌کردن کجی، یافتن سطرها و جدا کردن واژه‌ها
 * (کادر هر واژه روی تصویر صاف‌شده). برای خط‌هایی که خواننده‌شان کادر واژه نمی‌دهد (فارسی/عربی از هوش مصنوعی یا حدس آفلاین).
 */
object ScanLayout {

    class Layout(
        /** تصویر صاف‌شده (اگر کجی نداشت همان تصویر ورودی). */
        val image: Bitmap,
        val skewDegrees: Float,
        /** سطرها از بالا؛ در هر سطر واژه‌ها از چپ به راست. */
        val lines: List<List<Rect>>
    ) {
        val wordCount: Int get() = lines.sumOf { it.size }
    }

    private const val WORK = 640

    private fun maskOf(bmp: Bitmap): Triple<BooleanArray, Int, Int> {
        val m = max(bmp.width, bmp.height)
        val sc = if (m > WORK) WORK.toFloat() / m else 1f
        val w = max(1, (bmp.width * sc).toInt()); val h = max(1, (bmp.height * sc).toInt())
        val small = if (sc < 1f) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bmp) small.recycle()
        val gray = IntArray(px.size) {
            val c = px[it]
            ((c shr 16 and 0xFF) * 30 + (c shr 8 and 0xFF) * 59 + (c and 0xFF) * 11) / 100
        }
        return Triple(MaskOps.adaptive(gray, w, h, 15, 0.10f), w, h)
    }

    /** null = چیزی شبیه متن پیدا نشد. */
    fun analyze(src: Bitmap, deskew: Boolean = true): Layout? {
        if (src.width < 16 || src.height < 16) return null
        var (mask, w, h) = maskOf(src)
        var img = src
        var angle = 0f
        if (deskew) {
            angle = LayoutMath.skewDegrees(mask, w, h)
            if (abs(angle) >= 0.5f) {
                val rot = try {
                    Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(-angle) }, true)
                } catch (_: Throwable) { null }
                if (rot != null) {
                    img = rot
                    val t = maskOf(rot)
                    mask = t.first; w = t.second; h = t.third
                }
            } else angle = 0f
        }
        val segs = LayoutMath.segment(mask, w, h)
        if (segs.isEmpty()) return null
        val fx = img.width.toFloat() / w
        val fy = img.height.toFloat() / h
        val lines = segs.map { ln ->
            ln.words.map { b ->
                val padX = max(2, ((b.x1 - b.x0) * 0.03f).toInt())
                Rect(
                    max(0, ((b.x0 - padX) * fx).toInt()), max(0, ((b.y0 - 2) * fy).toInt()),
                    minOf(img.width, ((b.x1 + 1 + padX) * fx).toInt()), minOf(img.height, ((b.y1 + 3) * fy).toInt())
                )
            }
        }
        return Layout(img, angle, lines)
    }
}
