package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * پس‌زمینه‌های آمادهٔ طراحی آزاد.
 *
 * همهٔ طرح‌ها به‌صورت برداری رسم می‌شوند تا بدون فایل تصویری، در هر وضوحی
 * شارپ بمانند و حجم پروژه هم زیاد نشود.
 */
object FreeDesignBackgroundPresets {

    data class Preset(val id: String, val title: String)

    val all: List<Preset> = listOf(
        Preset("aurora", "شفق قطبی"),
        Preset("night", "شب پرستاره"),
        Preset("marble", "سنگ مرمر"),
        Preset("paper", "کاغذ کهنه"),
        Preset("persian_tile", "کاشی ایرانی"),
        Preset("silk", "ابریشم"),
        Preset("geometric", "هندسی مدرن"),
        Preset("ocean", "موج اقیانوس"),
        Preset("galaxy", "کهکشان"),
        Preset("minimal", "مینیمال")
    )

    fun title(id: String?): String =
        all.firstOrNull { it.id == id }?.title ?: "پس‌زمینه"

    fun draw(canvas: Canvas, w: Int, h: Int, id: String, alpha: Int): Boolean {
        if (w <= 0 || h <= 0) return true
        val a = alpha.coerceIn(0, 255)
        when (id) {
            "aurora" -> aurora(canvas, w, h, a)
            "night" -> night(canvas, w, h, a)
            "marble" -> marble(canvas, w, h, a)
            "paper" -> paper(canvas, w, h, a)
            "persian_tile" -> persianTile(canvas, w, h, a)
            "silk" -> silk(canvas, w, h, a)
            "geometric" -> geometric(canvas, w, h, a)
            "ocean" -> ocean(canvas, w, h, a)
            "galaxy" -> galaxy(canvas, w, h, a)
            "minimal" -> minimal(canvas, w, h, a)
            else -> return false
        }
        return true
    }

    private fun fill(canvas: Canvas, color: Int, alpha: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
            this.alpha = alpha
        }
        canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), p)
    }

    private fun gradient(canvas: Canvas, w: Int, h: Int, colors: IntArray, alpha: Int, diagonal: Boolean = true) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = if (diagonal) {
            LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
        p.alpha = alpha
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun aurora(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF07152F.toInt(), 0xFF102A56.toInt(), 0xFF071B2E.toInt()), a)
        val bands = arrayOf(
            0xFF00E5B0.toInt() to 0.58f,
            0xFF00C8FF.toInt() to 0.74f,
            0xFFB44CFF.toInt() to 0.88f
        )
        for ((color, xFactor) in bands) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = h * 0.13f
                alpha = (a * 0.18f).toInt()
                this.color = color
            }
            val path = Path()
            path.moveTo(-w * 0.1f, h * xFactor)
            path.cubicTo(w * 0.18f, h * (xFactor - 0.18f), w * 0.34f, h * (xFactor + 0.14f), w * 0.52f, h * (xFactor - 0.04f))
            path.cubicTo(w * 0.72f, h * (xFactor - 0.22f), w * 0.88f, h * (xFactor + 0.14f), w * 1.1f, h * (xFactor - 0.05f))
            c.drawPath(path, p)
        }
    }

    private fun night(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF050814.toInt(), 0xFF111A3A.toInt(), 0xFF26104B.toInt()), a)
        val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val points = intArrayOf(7, 19, 31, 44, 58, 73, 86, 94, 14, 37, 67, 81)
        for (i in points.indices) {
            val x = (points[i] * 37 % 100) / 100f * w
            val y = ((points[i] * 53 + i * 17) % 100) / 100f * h
            val r = (1.0f + (i % 3) * 0.7f) * w / 420f
            star.color = if (i % 3 == 0) 0xFFFFF3B0.toInt() else 0xFFE8F4FF.toInt()
            star.alpha = (a * 0.82f).toInt()
            c.drawCircle(x, y, r, star)
        }
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.78f, h * 0.23f, w * 0.11f,
                intArrayOf(0xFFFFF4C2.toInt(), 0xFFFFD76A.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.78f, h * 0.23f, w * 0.11f, moon)
    }

    private fun marble(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFECE9E3.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.008f
            alpha = (a * 0.25f).toInt()
        }
        for (i in 0..7) {
            p.color = if (i % 2 == 0) 0xFF6F7680.toInt() else 0xFFB5AFA6.toInt()
            val path = Path()
            val y0 = h * (i / 8f)
            path.moveTo(-w * 0.05f, y0)
            path.cubicTo(w * 0.25f, y0 + h * 0.10f, w * 0.34f, y0 - h * 0.08f, w * 0.55f, y0 + h * 0.03f)
            path.cubicTo(w * 0.76f, y0 + h * 0.13f, w * 0.85f, y0 - h * 0.06f, w * 1.05f, y0 + h * 0.02f)
            c.drawPath(path, p)
        }
    }

    private fun paper(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFF1E2C1.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8B6F47.toInt()
            alpha = (a * 0.10f).toInt()
            strokeWidth = 1f
        }
        val step = (w.coerceAtLeast(200) / 24f)
        var x = 0f
        while (x < w) {
            c.drawLine(x, 0f, x + h * 0.16f, h.toFloat(), p)
            x += step
        }
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                intArrayOf(0x00FFFFFF, 0x00000000, 0x66000000), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignette)
    }

    private fun persianTile(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF0E4B5B.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, w / 360f)
            color = 0xFFF3C969.toInt()
            alpha = (a * 0.55f).toInt()
        }
        val size = w.coerceAtMost(h) / 5f
        var y = -size
        while (y < h + size) {
            var x = -size
            while (x < w + size) {
                val cx = x + size / 2f
                val cy = y + size / 2f
                c.drawCircle(cx, cy, size * 0.34f, p)
                val path = Path()
                for (k in 0..7) {
                    val ang = -PI / 2 + k * PI / 4
                    val rr = if (k % 2 == 0) size * 0.46f else size * 0.18f
                    val px = cx + cos(ang) * rr
                    val py = cy + sin(ang) * rr
                    if (k == 0) path.moveTo(px.toFloat(), py.toFloat()) else path.lineTo(px.toFloat(), py.toFloat())
                }
                path.close()
                c.drawPath(path, p)
                x += size
            }
            y += size
        }
    }

    private fun silk(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF32104F.toInt(), 0xFF7B2F70.toInt(), 0xFF24113F.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = h * 0.09f
            alpha = (a * 0.12f).toInt()
        }
        for (i in 0..5) {
            p.color = if (i % 2 == 0) 0xFFFFD6FF.toInt() else 0xFF7CEBFF.toInt()
            val path = Path()
            path.moveTo(-w * 0.1f, h * (i / 5f))
            path.cubicTo(w * 0.25f, h * (i / 5f - 0.12f), w * 0.68f, h * (i / 5f + 0.18f), w * 1.1f, h * (i / 5f - 0.06f))
            c.drawPath(path, p)
        }
    }

    private fun geometric(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF101827.toInt(), 0xFF263B61.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, w / 300f)
            color = 0xFF70E1F5.toInt()
            alpha = (a * 0.22f).toInt()
        }
        val step = w.coerceAtMost(h) / 5f
        for (i in -2..8) {
            c.drawCircle(w * 0.5f, h * 0.5f, step * i, p)
        }
        for (i in -3..12) {
            val x = i * step
            c.drawLine(x, 0f, x + h.toFloat(), h.toFloat(), p)
            c.drawLine(x, h.toFloat(), x + h.toFloat(), 0f, p)
        }
    }

    private fun ocean(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF003B73.toInt(), 0xFF0074A8.toInt(), 0xFF00A6A6.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = h * 0.035f
            alpha = (a * 0.20f).toInt()
            color = Color.WHITE
        }
        for (i in 0..5) {
            val path = Path()
            val y = h * (0.12f + i * 0.18f)
            path.moveTo(-w * 0.1f, y)
            path.cubicTo(w * 0.18f, y - h * 0.08f, w * 0.34f, y + h * 0.08f, w * 0.52f, y)
            path.cubicTo(w * 0.72f, y - h * 0.08f, w * 0.86f, y + h * 0.08f, w * 1.1f, y)
            c.drawPath(path, p)
        }
    }

    private fun galaxy(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF08061A.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0..18) {
            val x = ((i * 71 + 13) % 101) / 100f * w
            val y = ((i * 37 + 23) % 101) / 100f * h
            val r = (2f + (i % 4)) * w / 450f
            p.color = when (i % 3) {
                0 -> 0xFFB388FF.toInt()
                1 -> 0xFF80D8FF.toInt()
                else -> 0xFFFF80AB.toInt()
            }
            p.alpha = (a * 0.75f).toInt()
            c.drawCircle(x, y, r, p)
        }
        val nebula = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.52f, h * 0.48f, w * 0.42f,
                intArrayOf(0x665E35B1, 0x2239A9DB, 0x00000000), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.52f, h * 0.48f, w * 0.42f, nebula)
    }

    private fun minimal(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFF6F4EF.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, w / 420f)
            color = 0xFF5B5B66.toInt()
            alpha = (a * 0.18f).toInt()
        }
        val r = w.coerceAtMost(h) * 0.28f
        c.drawCircle(w * 0.78f, h * 0.25f, r, p)
        c.drawCircle(w * 0.78f, h * 0.25f, r * 0.72f, p)
        c.drawLine(w * 0.08f, h * 0.78f, w * 0.92f, h * 0.78f, p)
    }
}
