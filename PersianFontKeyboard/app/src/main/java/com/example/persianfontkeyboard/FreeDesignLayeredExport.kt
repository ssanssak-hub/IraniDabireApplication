package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * خروجی لایه‌دار «طراحی آزاد» برای فتوشاپ (PSD) و ایلستریتور (AI).
 *
 * هر جزء طراحی (پس‌زمینه، متن نوشته‌شده، هر متن مستقل، هر شکل، ضربه‌های هر لایهٔ نقاشی) یک لایهٔ جدا می‌شود.
 *  - PSD: لایه‌های تصویری با شفافیت؛ تصویر ادغام‌شده دقیقاً همان خروجی عادی است.
 *  - AI: شکل‌های ساده (خط، مستطیل، بیضی، پیکان، چندضلعی…) مسیر برداری واقعی‌اند و ویرایش‌پذیر؛
 *    بقیه (متن، قلم‌ها، پس‌زمینه) لایهٔ تصویری شفاف‌اند.
 */
object FreeDesignLayeredExport {

    private class Trimmed(val left: Int, val top: Int, val w: Int, val h: Int, val argb: IntArray)

    /** ناحیهٔ غیرشفاف بیت‌مپ را می‌برد؛ اگر کاملاً شفاف باشد null. */
    private fun trim(bmp: Bitmap): Trimmed? {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((px[row + x] ushr 24) != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val tw = maxX - minX + 1
        val th = maxY - minY + 1
        if (tw == w && th == h) return Trimmed(0, 0, w, h, px)
        val out = IntArray(tw * th)
        for (y in 0 until th) System.arraycopy(px, (minY + y) * w + minX, out, y * tw, tw)
        return Trimmed(minX, minY, tw, th, out)
    }

    private fun scaledSize(canvas: FreeDesignCanvasView, scale: Float): Pair<Int, Int> =
        Pair(
            (canvas.width.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1),
            (canvas.height.coerceAtLeast(1) * scale).toInt().coerceAtLeast(1)
        )

    /** PSD لایه‌دار. باید روی ترد پس‌زمینه صدا زده شود. */
    fun exportPsd(canvas: FreeDesignCanvasView, scale: Float, outFile: File) {
        val (w, h) = scaledSize(canvas, scale)
        if (w > PsdWriter.MAX_SIDE || h > PsdWriter.MAX_SIDE) {
            throw IllegalStateException(AppLang.t("اندازهٔ بوم برای PSD بیش از حد بزرگ است", "The canvas is too large for PSD"))
        }
        try {
            val psd = PsdWriter(w, h)
            canvas.forEachExportLayer(scale, false) { name, bmp, _ ->
                if (bmp != null) {
                    trim(bmp)?.let { psd.addLayer(name, it.left, it.top, it.w, it.h, it.argb, 255, true) }
                }
            }
            if (psd.layerCount() == 0) {
                throw IllegalStateException(AppLang.t("بوم خالی است؛ چیزی برای خروجی نیست", "The canvas is empty; there is nothing to export"))
            }
            val merged = canvas.renderFinal(scale)
            try {
                val px = IntArray(merged.width * merged.height)
                merged.getPixels(px, 0, merged.width, 0, 0, merged.width, merged.height)
                BufferedOutputStream(FileOutputStream(outFile)).use { psd.write(it, px) }
            } finally {
                merged.recycle()
            }
        } catch (e: Throwable) {
            outFile.delete()
            throw e
        }
    }

    /** AI (سازگار با PDF) با لایه‌های ایلستریتور. باید روی ترد پس‌زمینه صدا زده شود. */
    fun exportAi(canvas: FreeDesignCanvasView, scale: Float, outFile: File, title: String = "") {
        val vw = canvas.width.coerceAtLeast(1)
        val vh = canvas.height.coerceAtLeast(1)
        val (bw, bh) = scaledSize(canvas, scale)
        // هر پیکسل بیت‌مپ چند پوینت است (واحد صفحه = پیکسل بوم)
        val kx = vw.toFloat() / bw
        val ky = vh.toFloat() / bh
        try {
            val ai = AiPdfWriter(vw.toFloat(), vh.toFloat())
            ai.setTitle(title)
            canvas.forEachExportLayer(scale, true) { name, bmp, shape ->
                if (bmp != null) {
                    trim(bmp)?.let {
                        ai.addImageLayer(name, it.left * kx, it.top * ky, it.w * kx, it.h * ky, it.w, it.h, it.argb, true)
                    }
                } else if (shape != null) {
                    shapeToVector(shape)?.let { ai.addVectorLayer(name, it, true) }
                }
            }
            if (ai.layerCount() == 0) {
                throw IllegalStateException(AppLang.t("بوم خالی است؛ چیزی برای خروجی نیست", "The canvas is empty; there is nothing to export"))
            }
            BufferedOutputStream(FileOutputStream(outFile)).use { ai.write(it) }
        } catch (e: Throwable) {
            outFile.delete()
            throw e
        }
    }

    // ---------------------------------------------------------------------------------
    // شکل ← مسیر برداری (همان منطق drawShapes بوم)
    // ---------------------------------------------------------------------------------

    private fun shapeToVector(s: FreeDesignShape): AiPdfWriter.Shape? {
        val l = min(s.x1, s.x2)
        val r = max(s.x1, s.x2)
        val top = min(s.y1, s.y2)
        val bot = max(s.y1, s.y2)
        val out = AiPdfWriter.Shape()
        out.rgb = s.color and 0xFFFFFF
        out.alpha = s.alpha.coerceIn(0, 255) / 255f
        out.strokeWidth = s.strokeWidth.coerceAtLeast(1f)
        // خط و پیکان در بوم همیشه با ضخامت کشیده می‌شوند، حتی اگر «پر» باشد
        out.filled = s.filled && s.type != FreeDesignShapeType.LINE && s.type != FreeDesignShapeType.ARROW
        when (s.type) {
            FreeDesignShapeType.LINE -> out.addPolyline(floatArrayOf(s.x1, s.y1, s.x2, s.y2), false)
            FreeDesignShapeType.RECTANGLE -> out.addPolyline(floatArrayOf(l, top, r, top, r, bot, l, bot), true)
            FreeDesignShapeType.OVAL -> addPath(out, Path().apply { addOval(RectF(l, top, r, bot), Path.Direction.CW) })
            FreeDesignShapeType.ARROW -> {
                out.addPolyline(floatArrayOf(s.x1, s.y1, s.x2, s.y2), false)
                val a = atan2((s.y2 - s.y1).toDouble(), (s.x2 - s.x1).toDouble())
                val len = max(10f, s.strokeWidth * 3f)
                for (da in doubleArrayOf(Math.PI * .82, -Math.PI * .82)) {
                    out.addPolyline(
                        floatArrayOf(
                            s.x2, s.y2,
                            s.x2 + (len * cos(a + da)).toFloat(), s.y2 + (len * sin(a + da)).toFloat()
                        ),
                        false
                    )
                }
            }
            else -> {
                val p = FreeDesignShapePaths.path(s.type, l, top, r, bot) ?: return null
                addPath(out, p)
            }
        }
        return if (out.isEmpty()) null else out
    }

    /** مسیر اندروید را با نمونه‌برداری (هر ~۲ پیکسل) به چندخطی تبدیل می‌کند. */
    private fun addPath(out: AiPdfWriter.Shape, path: Path) {
        out.evenOdd = path.fillType == Path.FillType.EVEN_ODD || path.fillType == Path.FillType.INVERSE_EVEN_ODD
        val m = PathMeasure(path, false)
        val pos = FloatArray(2)
        var more = true
        while (more) {
            val len = m.length
            if (len > 0f) {
                val n = max(8, ceil(len / 2f).toInt()).coerceAtMost(4000)
                val pts = FloatArray((n + 1) * 2)
                for (k in 0..n) {
                    m.getPosTan(len * k / n, pos, null)
                    pts[k * 2] = pos[0]
                    pts[k * 2 + 1] = pos[1]
                }
                out.addPolyline(pts, m.isClosed)
            }
            more = m.nextContour()
        }
    }
}
