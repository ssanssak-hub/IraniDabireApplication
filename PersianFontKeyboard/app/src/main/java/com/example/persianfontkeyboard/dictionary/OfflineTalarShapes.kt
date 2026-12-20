package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import com.example.persianfontkeyboard.AppLang

/**
 * شکل‌های هندسیِ فیلم‌های دوربین تالار آفلاین (مثل «ویدیوی گرد» تلگرام، ولی با شکل دلخواه).
 *
 * فیلم همیشه مربع ضبط و فرستاده می‌شود و شکل فقط «ماسک نمایش» است؛ پس شکل در فیلد [OfflineAttach.flags]
 * (بیت‌های ۸ تا ۱۲) می‌ماند و گیرنده فیلم را در همان شکل نشان می‌دهد. نسخه‌های قدیمی برنامه فیلم مربع را می‌بینند.
 */
object OfflineTalarShapes {
    class Shape(val id: Int, val fa: String, val en: String)

    const val SHIFT = 8
    const val MASK = 31 shl SHIFT

    /** شمارهٔ ۰ = «معمولی» (بدون ماسک و بدون برش مربع). */
    val all: List<Shape> = listOf(
        Shape(0, "معمولی", "Normal"),
        Shape(1, "دایره", "Circle"),
        Shape(2, "مربع", "Square"),
        Shape(3, "مربع گرد", "Rounded"),
        Shape(4, "مثلث", "Triangle"),
        Shape(5, "لوزی", "Diamond"),
        Shape(6, "پنج‌ضلعی", "Pentagon"),
        Shape(7, "شش‌ضلعی", "Hexagon"),
        Shape(8, "هشت‌ضلعی", "Octagon"),
        Shape(9, "ستاره", "Star"),
        Shape(10, "قلب", "Heart")
    )

    fun shapeOf(flags: Int): Int {
        val id = (flags ushr SHIFT) and 31
        return if (id in 1 until all.size) id else 0
    }

    fun withShape(flags: Int, id: Int): Int =
        (flags and MASK.inv()) or ((if (id in 1 until all.size) id else 0) shl SHIFT)

    fun name(id: Int): String = all.getOrNull(id)?.let { AppLang.t(it.fa, it.en) } ?: ""

    /** مسیر شکل داخل مربعی به ضلع [s] (از ۰ تا s). */
    fun path(id: Int, s: Float): Path {
        val p = Path()
        when (id) {
            1 -> p.addOval(RectF(0f, 0f, s, s), Path.Direction.CW)
            3 -> p.addRoundRect(RectF(0f, 0f, s, s), s * 0.24f, s * 0.24f, Path.Direction.CW)
            4 -> polygon(p, listOf(PointF(0.5f, 0f), PointF(1f, 0.87f), PointF(0f, 0.87f)), s)
            5 -> polygon(p, listOf(PointF(0.5f, 0f), PointF(1f, 0.5f), PointF(0.5f, 1f), PointF(0f, 0.5f)), s)
            6 -> polygon(p, regular(5, -90.0), s)
            7 -> polygon(p, regular(6, -90.0), s)
            8 -> polygon(p, regular(8, -22.5), s)
            9 -> polygon(p, star(), s)
            10 -> heart(p, s)
            else -> p.addRect(0f, 0f, s, s, Path.Direction.CW)
        }
        return p
    }

    private fun regular(n: Int, startDeg: Double): List<PointF> = List(n) { i ->
        val a = Math.toRadians(startDeg + 360.0 * i / n)
        PointF((Math.cos(a)).toFloat(), (Math.sin(a)).toFloat())
    }

    private fun star(): List<PointF> = List(10) { i ->
        val a = Math.toRadians(-90.0 + 36.0 * i)
        val r = if (i % 2 == 0) 1.0 else 0.42
        PointF((r * Math.cos(a)).toFloat(), (r * Math.sin(a)).toFloat())
    }

    /** چندضلعی را در جعبهٔ ۹۶٪ مربع جا می‌دهد و وسط‌چین می‌کند. */
    private fun polygon(p: Path, pts: List<PointF>, s: Float) {
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val w = maxX - minX
        val h = maxY - minY
        val k = 0.96f * s / maxOf(w, h)
        val ox = (s - w * k) / 2f - minX * k
        val oy = (s - h * k) / 2f - minY * k
        pts.forEachIndexed { i, pt ->
            val x = pt.x * k + ox
            val y = pt.y * k + oy
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
    }

    private fun heart(p: Path, s: Float) {
        fun x(v: Float) = v * s
        p.moveTo(x(0.5f), x(0.95f))
        p.cubicTo(x(0.06f), x(0.62f), x(0.0f), x(0.30f), x(0.20f), x(0.13f))
        p.cubicTo(x(0.34f), x(0.02f), x(0.50f), x(0.10f), x(0.50f), x(0.27f))
        p.cubicTo(x(0.50f), x(0.10f), x(0.66f), x(0.02f), x(0.80f), x(0.13f))
        p.cubicTo(x(1.0f), x(0.30f), x(0.94f), x(0.62f), x(0.5f), x(0.95f))
        p.close()
    }

    // ------------------------------------------------------------------ نماها

    /** رویِ تصویر می‌نشیند: بیرونِ شکل را با [maskColor] می‌پوشاند و لبهٔ شکل را خط می‌کشد. */
    class MaskView(ctx: Context) : View(ctx) {
        var shape: Int = 0
            set(v) { field = v; invalidate() }
        var maskColor: Int = Color.BLACK
            set(v) { field = v; invalidate() }
        var outlineColor: Int = Color.WHITE
            set(v) { field = v; invalidate() }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(c: Canvas) {
            if (shape <= 0) return
            val s = minOf(width, height).toFloat()
            if (s <= 0f) return
            val p = path(shape, s)
            val inv = Path(p).apply { fillType = Path.FillType.INVERSE_EVEN_ODD }
            fill.color = maskColor
            stroke.color = outlineColor
            stroke.strokeWidth = 3f * resources.displayMetrics.density
            c.save()
            c.translate((width - s) / 2f, (height - s) / 2f)
            c.drawPath(inv, fill)
            c.drawPath(p, stroke)
            c.restore()
        }
    }

    /** فرزندانش را به شکل می‌برد (برای حباب پیام: عکس بندانگشتیِ فیلم). */
    class ClipFrame(ctx: Context) : FrameLayout(ctx) {
        var shape: Int = 0
            set(v) { field = v; invalidate() }
        var outlineColor: Int = Color.TRANSPARENT
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun dispatchDraw(canvas: Canvas) {
            if (shape <= 0) {
                super.dispatchDraw(canvas)
                return
            }
            val s = minOf(width, height).toFloat()
            val dx = (width - s) / 2f
            val dy = (height - s) / 2f
            val p = path(shape, s)
            canvas.save()
            canvas.translate(dx, dy)
            canvas.clipPath(p)
            canvas.translate(-dx, -dy)
            super.dispatchDraw(canvas)
            canvas.restore()
            if (Color.alpha(outlineColor) > 0) {
                stroke.color = outlineColor
                stroke.strokeWidth = 2f * resources.displayMetrics.density
                canvas.save()
                canvas.translate(dx, dy)
                canvas.drawPath(p, stroke)
                canvas.restore()
            }
        }
    }

    /** آیکون کوچک یک شکل (برای چیپ‌ها). */
    class IconView(ctx: Context, private val id: Int) : View(ctx) {
        var color: Int = Color.WHITE
            set(v) { field = v; invalidate() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            if (s <= 0f) return
            paint.color = color
            c.save()
            c.translate((width - s) / 2f, (height - s) / 2f)
            if (id == 0) {
                // «معمولی»: مستطیل ایستاده
                c.drawRoundRect(RectF(s * 0.2f, s * 0.04f, s * 0.8f, s * 0.96f), s * 0.08f, s * 0.08f, paint)
            } else {
                val m = s * 0.06f
                c.translate(m, m)
                c.drawPath(path(id, s - 2 * m), paint)
            }
            c.restore()
        }
    }
}
