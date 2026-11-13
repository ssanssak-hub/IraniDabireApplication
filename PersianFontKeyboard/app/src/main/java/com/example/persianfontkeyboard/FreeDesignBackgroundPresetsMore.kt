package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * پس‌زمینه‌های آمادهٔ تازهٔ طراحی آزاد.
 *
 * مثل بقیهٔ طرح‌ها کاملاً برداری رسم می‌شوند (بدون فایل تصویری). فهرست این طرح‌ها به انتهای
 * [FreeDesignBackgroundPresets.all] اضافه شده است؛ بنابراین در انتخاب‌گر پس‌زمینهٔ طراحی آزاد
 * و هر جای دیگری که از آن فهرست می‌خواند نمایش داده می‌شوند.
 */
object FreeDesignBackgroundPresetsMore {

    val presets: List<FreeDesignBackgroundPresets.Preset> = listOf(
        FreeDesignBackgroundPresets.Preset("synthwave", AppLang.t("سینت‌ویو", "Synthwave")),
        FreeDesignBackgroundPresets.Preset("bokeh_lights", AppLang.t("نورهای بوکه", "Bokeh lights")),
        FreeDesignBackgroundPresets.Preset("topographic", AppLang.t("نقشهٔ توپوگرافی", "Topographic map")),
        FreeDesignBackgroundPresets.Preset("carbon_fiber", AppLang.t("فیبر کربن", "Carbon fiber")),
        FreeDesignBackgroundPresets.Preset("hex_mesh", AppLang.t("شبکهٔ شش‌ضلعی", "Hexagon grid")),
        FreeDesignBackgroundPresets.Preset("wood_planks", AppLang.t("تخته‌های چوبی", "Wooden planks")),
        FreeDesignBackgroundPresets.Preset("blueprint", AppLang.t("نقشهٔ مهندسی", "Blueprint")),
        FreeDesignBackgroundPresets.Preset("chalkboard", AppLang.t("تخته‌سیاه", "Blackboard")),
        FreeDesignBackgroundPresets.Preset("layered_hills", AppLang.t("تپه‌های لایه‌ای", "Layered hills")),
        FreeDesignBackgroundPresets.Preset("desert_night", AppLang.t("کویر شب", "Night desert")),
        FreeDesignBackgroundPresets.Preset("pastel_rainbow", AppLang.t("رنگین‌کمان پاستلی", "Pastel rainbow")),
        FreeDesignBackgroundPresets.Preset("gradient_orbs", AppLang.t("هالهٔ رنگی", "Colorful halo")),
        FreeDesignBackgroundPresets.Preset("low_poly", AppLang.t("چندوجهی", "Polyhedral")),
        FreeDesignBackgroundPresets.Preset("sea_sunset", AppLang.t("غروب دریا", "Sea sunset")),
        FreeDesignBackgroundPresets.Preset("calligraphy_paper", AppLang.t("کاغذ خوشنویسی", "Calligraphy paper"))
    )

    fun draw(c: Canvas, w: Int, h: Int, id: String, a: Int): Boolean {
        when (id) {
            "synthwave" -> synthwave(c, w, h, a)
            "bokeh_lights" -> bokeh(c, w, h, a)
            "topographic" -> topographic(c, w, h, a)
            "carbon_fiber" -> carbonFiber(c, w, h, a)
            "hex_mesh" -> hexMesh(c, w, h, a)
            "wood_planks" -> woodPlanks(c, w, h, a)
            "blueprint" -> blueprint(c, w, h, a)
            "chalkboard" -> chalkboard(c, w, h, a)
            "layered_hills" -> layeredHills(c, w, h, a)
            "desert_night" -> desertNight(c, w, h, a)
            "pastel_rainbow" -> pastelRainbow(c, w, h, a)
            "gradient_orbs" -> gradientOrbs(c, w, h, a)
            "low_poly" -> lowPoly(c, w, h, a)
            "sea_sunset" -> seaSunset(c, w, h, a)
            "calligraphy_paper" -> calligraphyPaper(c, w, h, a)
            else -> return false
        }
        return true
    }

    // ------------------------------------------------------------------
    // ابزارهای مشترک
    // ------------------------------------------------------------------

    private fun fillP(color: Int, alpha: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
    }

    private fun strokeP(color: Int, width: Float, alpha: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** گرادیان عمودی (از بالا به پایین) روی یک مستطیل. */
    private fun vRect(
        c: Canvas, left: Float, top: Float, right: Float, bottom: Float,
        colors: IntArray, a: Int, stops: FloatArray? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, top, 0f, bottom, colors, stops, Shader.TileMode.CLAMP)
        p.alpha = a.coerceIn(0, 255)
        c.drawRect(left, top, right, bottom, p)
    }

    private fun vGradient(c: Canvas, w: Int, h: Int, colors: IntArray, a: Int, stops: FloatArray? = null) {
        vRect(c, 0f, 0f, w.toFloat(), h.toFloat(), colors, a, stops)
    }

    // ------------------------------------------------------------------
    // ۱) سینت‌ویو
    // ------------------------------------------------------------------
    private fun synthwave(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val horizon = fh * 0.6f
        vRect(
            c, 0f, 0f, fw, horizon,
            intArrayOf(0xFF12062E.toInt(), 0xFF4A1580.toInt(), 0xFFFF3D81.toInt(), 0xFFFFB347.toInt()),
            a, floatArrayOf(0f, 0.4f, 0.8f, 1f)
        )
        // خورشید
        val sunR = fw * 0.24f
        val sun = Paint(Paint.ANTI_ALIAS_FLAG)
        sun.shader = LinearGradient(
            0f, horizon - sunR, 0f, horizon + sunR,
            intArrayOf(0xFFFFE066.toInt(), 0xFFFF3D81.toInt()), null, Shader.TileMode.CLAMP
        )
        sun.alpha = a.coerceIn(0, 255)
        c.drawCircle(fw / 2f, horizon, sunR, sun)
        // زمین
        vRect(c, 0f, horizon, fw, fh, intArrayOf(0xFF2A0A5E.toInt(), 0xFF0E0328.toInt()), a)
        c.drawLine(0f, horizon, fw, horizon, strokeP(0xFFFF5FA8.toInt(), max(2f, fw / 140f), (a * 0.7f).toInt()))
        // شبکهٔ نئونی
        val hLine = strokeP(0xFFFF4FD8.toInt(), max(1.4f, fw / 260f), (a * 0.75f).toInt())
        for (i in 1..9) {
            val t = i / 9f
            val y = horizon + (fh - horizon) * t * t
            c.drawLine(0f, y, fw, y, hLine)
        }
        val vLine = strokeP(0xFF35E6FF.toInt(), max(1.4f, fw / 260f), (a * 0.6f).toInt())
        for (i in -8..8) {
            val topX = fw / 2f + i * fw * 0.02f
            val bottomX = fw / 2f + i * fw * 0.16f
            c.drawLine(topX, horizon, bottomX, fh, vLine)
        }
    }

    // ------------------------------------------------------------------
    // ۲) نورهای بوکه
    // ------------------------------------------------------------------
    private fun bokeh(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF0B1F2E.toInt(), 0xFF14324A.toInt(), 0xFF241446.toInt()), a)
        val cols = intArrayOf(
            0xFFFFC857.toInt(), 0xFFFF6B9A.toInt(), 0xFF6BD6FF.toInt(), 0xFFA78BFA.toInt(), 0xFF7CF2C0.toInt()
        )
        val rnd = Random(21)
        repeat(30) {
            val cx = rnd.nextFloat() * fw
            val cy = rnd.nextFloat() * fh
            val r = fw * (0.03f + rnd.nextFloat() * 0.09f)
            val col = cols[rnd.nextInt(cols.size)]
            c.drawCircle(cx, cy, r, fillP(col, (a * (0.12f + rnd.nextFloat() * 0.18f)).toInt()))
            c.drawCircle(cx, cy, r, strokeP(col, max(1f, r * 0.06f), (a * 0.35f).toInt()))
        }
    }

    // ------------------------------------------------------------------
    // ۳) نقشهٔ توپوگرافی
    // ------------------------------------------------------------------
    private fun topographic(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF4ECD8.toInt(), 0xFFE9DDBF.toInt()), a)
        val centers = listOf(
            Triple(fw * 0.3f, fh * 0.3f, 0xFF8B6B3E.toInt()),
            Triple(fw * 0.72f, fh * 0.68f, 0xFF4F8A6E.toInt())
        )
        val twoPi = (2.0 * PI).toFloat()
        for ((idx, ctr) in centers.withIndex()) {
            val cx = ctr.first
            val cy = ctr.second
            val col = ctr.third
            for (k in 1..13) {
                val base = fw * 0.045f * k
                val path = Path()
                val n = 96
                for (i in 0..n) {
                    val th = (i.toFloat() / n) * twoPi
                    val rr = base * (1f + 0.14f * sin(3f * th + k * 0.45f + idx) + 0.08f * sin(5f * th - k * 0.3f))
                    val x = cx + cos(th) * rr * 1.15f
                    val y = cy + sin(th) * rr * 0.95f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                val major = k % 4 == 0
                c.drawPath(
                    path,
                    strokeP(
                        col,
                        if (major) max(2f, fw / 190f) else max(1f, fw / 330f),
                        (a * (if (major) 0.6f else 0.32f)).toInt()
                    )
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // ۴) فیبر کربن
    // ------------------------------------------------------------------
    private fun carbonFiber(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFF101010.toInt(), a))
        val s = max(8f, fw / 34f)
        val dark = fillP(0xFF1C1C1E.toInt(), a)
        val mid = fillP(0xFF2B2B2F.toInt(), a)
        val hi = strokeP(Color.WHITE, max(1f, s * 0.08f), (a * 0.10f).toInt())
        var j = 0
        var y = 0f
        while (y < fh) {
            var i = 0
            var x = 0f
            while (x < fw) {
                val even = (i + j) % 2 == 0
                c.drawRect(x, y, x + s, y + s, if (even) dark else mid)
                if (even) {
                    c.drawLine(x + s * 0.2f, y + s * 0.5f, x + s * 0.8f, y + s * 0.5f, hi)
                } else {
                    c.drawLine(x + s * 0.5f, y + s * 0.2f, x + s * 0.5f, y + s * 0.8f, hi)
                }
                x += s
                i++
            }
            y += s
            j++
        }
    }

    // ------------------------------------------------------------------
    // ۵) شبکهٔ شش‌ضلعی
    // ------------------------------------------------------------------
    private fun hexMesh(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF06162B.toInt(), 0xFF0E2C52.toInt(), 0xFF0A1F3D.toInt()), a)
        val r = fw / 9f
        val dx = sqrt(3f) * r
        val dy = 1.5f * r
        val line = strokeP(0xFF37D5FF.toInt(), max(1.2f, fw / 240f), (a * 0.38f).toInt())
        val rnd = Random(5)
        val pi = PI.toFloat()
        var row = 0
        var cy = -r
        while (cy < fh + r) {
            var cx = (if (row % 2 == 0) 0f else dx / 2f) - dx
            while (cx < fw + dx) {
                val path = Path()
                for (k in 0 until 6) {
                    val ang = (pi / 3f) * k + pi / 6f
                    val px = cx + cos(ang) * r * 0.96f
                    val py = cy + sin(ang) * r * 0.96f
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                if (rnd.nextFloat() < 0.16f) {
                    c.drawPath(path, fillP(0xFF37D5FF.toInt(), (a * (0.08f + rnd.nextFloat() * 0.14f)).toInt()))
                }
                c.drawPath(path, line)
                cx += dx
            }
            cy += dy
            row++
        }
    }

    // ------------------------------------------------------------------
    // ۶) تخته‌های چوبی
    // ------------------------------------------------------------------
    private fun woodPlanks(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val planks = 7
        val ph = fh / planks
        val cols = intArrayOf(
            0xFFB5835A.toInt(), 0xFFA3724A.toInt(), 0xFFC4946B.toInt(), 0xFF9C6B43.toInt(),
            0xFFB98A60.toInt(), 0xFFAA7A52.toInt(), 0xFFC09068.toInt()
        )
        val rnd = Random(11)
        val grain = strokeP(0xFF5B3A22.toInt(), max(1f, fw / 400f), (a * 0.22f).toInt())
        val gap = strokeP(0xFF3B2412.toInt(), max(2f, fw / 170f), (a * 0.8f).toInt())
        val seam = strokeP(0xFF3B2412.toInt(), max(1.5f, fw / 240f), (a * 0.6f).toInt())
        val knotPaint = strokeP(0xFF5B3A22.toInt(), max(1.5f, fw / 300f), (a * 0.3f).toInt())
        for (i in 0 until planks) {
            val top = i * ph
            c.drawRect(0f, top, fw, top + ph, fillP(cols[i], a))
            for (g in 0 until 6) {
                val y0 = top + ph * (0.12f + g * 0.15f)
                val path = Path()
                path.moveTo(0f, y0)
                val phase = rnd.nextFloat() * 6f
                var x = 0f
                while (x <= fw) {
                    path.lineTo(x, y0 + sin(x / fw * 9f + phase) * ph * 0.05f)
                    x += fw / 24f
                }
                c.drawPath(path, grain)
            }
            if (rnd.nextFloat() < 0.5f) {
                val kx = rnd.nextFloat() * fw
                val ky = top + ph * 0.5f
                c.drawOval(RectF(kx - ph * 0.22f, ky - ph * 0.1f, kx + ph * 0.22f, ky + ph * 0.1f), knotPaint)
            }
            c.drawLine(0f, top, fw, top, gap)
            val sx = rnd.nextFloat() * fw * 0.6f + fw * 0.2f
            c.drawLine(sx, top, sx, top + ph, seam)
        }
    }

    // ------------------------------------------------------------------
    // ۷) نقشهٔ مهندسی
    // ------------------------------------------------------------------
    private fun blueprint(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF0C3A8D.toInt(), 0xFF1458C4.toInt()), a)
        val cell = fw / 24f
        val minor = strokeP(Color.WHITE, max(1f, fw / 500f), (a * 0.14f).toInt())
        val major = strokeP(Color.WHITE, max(1.4f, fw / 300f), (a * 0.3f).toInt())
        var i = 0
        var x = 0f
        while (x <= fw) {
            c.drawLine(x, 0f, x, fh, if (i % 4 == 0) major else minor)
            x += cell
            i++
        }
        i = 0
        var y = 0f
        while (y <= fh) {
            c.drawLine(0f, y, fw, y, if (i % 4 == 0) major else minor)
            y += cell
            i++
        }
        val draw = strokeP(Color.WHITE, max(2f, fw / 200f), (a * 0.75f).toInt())
        val cx = fw / 2f
        val cy = fh * 0.45f
        c.drawCircle(cx, cy, fw * 0.22f, draw)
        c.drawCircle(cx, cy, fw * 0.12f, draw)
        c.drawLine(cx - fw * 0.32f, cy, cx + fw * 0.32f, cy, draw)
        c.drawLine(cx, cy - fw * 0.32f, cx, cy + fw * 0.32f, draw)
        c.drawRect(fw * 0.12f, fh * 0.78f, fw * 0.88f, fh * 0.9f, draw)
        c.drawLine(fw * 0.12f, fh * 0.93f, fw * 0.88f, fh * 0.93f, draw)
        c.drawLine(fw * 0.12f, fh * 0.91f, fw * 0.12f, fh * 0.95f, draw)
        c.drawLine(fw * 0.88f, fh * 0.91f, fw * 0.88f, fh * 0.95f, draw)
    }

    // ------------------------------------------------------------------
    // ۸) تخته‌سیاه
    // ------------------------------------------------------------------
    private fun chalkboard(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF2D4A40.toInt(), 0xFF1F352D.toInt()), a)
        val rnd = Random(3)
        repeat(7) {
            val cx = rnd.nextFloat() * fw
            val cy = rnd.nextFloat() * fh
            val r = fw * (0.2f + rnd.nextFloat() * 0.3f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(
                cx, cy, r,
                withAlpha(Color.WHITE, (a * 0.10f).toInt()), withAlpha(Color.WHITE, 0),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, r, p)
        }
        val chalk = strokeP(Color.WHITE, max(1.5f, fw / 260f), (a * 0.35f).toInt())
        for (i in 0 until 4) {
            val y = fh * (0.22f + i * 0.2f)
            val bend = fh * 0.012f * (if (i % 2 == 0) 1f else -1f)
            val path = Path()
            path.moveTo(fw * 0.12f, y)
            path.quadTo(fw * 0.5f, y + bend, fw * 0.88f, y)
            c.drawPath(path, chalk)
        }
        val m = fw * 0.025f
        c.drawRect(m, m, fw - m, fh - m, strokeP(0xFF9A7448.toInt(), m * 2f, a))
        c.drawRect(m * 2f, m * 2f, fw - m * 2f, fh - m * 2f, strokeP(0xFF6B4E2C.toInt(), max(1f, m * 0.25f), (a * 0.9f).toInt()))
    }

    // ------------------------------------------------------------------
    // ۹) تپه‌های لایه‌ای
    // ------------------------------------------------------------------
    private fun layeredHills(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFFF1CC.toInt(), 0xFFFFC38A.toInt()), a)
        c.drawCircle(fw * 0.72f, fh * 0.28f, fw * 0.14f, fillP(0xFFFFF7DF.toInt(), a))
        val layers = intArrayOf(
            0xFFF2A77F.toInt(), 0xFFE0866E.toInt(), 0xFFB4637A.toInt(), 0xFF7C4A7D.toInt(), 0xFF4B3A6B.toInt()
        )
        for ((i, col) in layers.withIndex()) {
            val base = fh * (0.42f + i * 0.12f)
            val path = Path()
            path.moveTo(0f, fh)
            path.lineTo(0f, base)
            val step = fw / 20f
            var x = 0f
            while (x <= fw + step) {
                val y = base + sin(x / fw * (3.2f + i * 0.9f) + i * 1.7f) * fh * 0.045f +
                    sin(x / fw * 7f + i) * fh * 0.012f
                path.lineTo(x, y)
                x += step
            }
            path.lineTo(fw, fh)
            path.close()
            c.drawPath(path, fillP(col, a))
        }
    }

    // ------------------------------------------------------------------
    // ۱۰) کویر شب
    // ------------------------------------------------------------------
    private fun desertNight(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(
            c, w, h,
            intArrayOf(0xFF070B2B.toInt(), 0xFF2B1F5C.toInt(), 0xFF8E3F6B.toInt(), 0xFFE0834F.toInt()),
            a, floatArrayOf(0f, 0.4f, 0.72f, 1f)
        )
        val rnd = Random(17)
        repeat(60) {
            val x = rnd.nextFloat() * fw
            val y = rnd.nextFloat() * fh * 0.55f
            val r = max(1f, fw / 300f) * (0.6f + rnd.nextFloat())
            c.drawCircle(x, y, r, fillP(Color.WHITE, (a * (0.4f + rnd.nextFloat() * 0.5f)).toInt()))
        }
        val mx = fw * 0.74f
        val my = fh * 0.2f
        val mr = fw * 0.09f
        val moon = Path()
        moon.addCircle(mx, my, mr, Path.Direction.CW)
        val cut = Path()
        cut.addCircle(mx + mr * 0.45f, my - mr * 0.12f, mr * 0.92f, Path.Direction.CW)
        moon.op(cut, Path.Op.DIFFERENCE)
        c.drawPath(moon, fillP(0xFFFFF3C4.toInt(), a))
        val dunes = intArrayOf(0xFF9C4A3F.toInt(), 0xFF6E2F3A.toInt(), 0xFF3A1B33.toInt())
        for ((i, col) in dunes.withIndex()) {
            val base = fh * (0.66f + i * 0.1f)
            val path = Path()
            path.moveTo(0f, fh)
            path.lineTo(0f, base)
            val step = fw / 16f
            var x = 0f
            while (x <= fw + step) {
                path.lineTo(x, base + sin(x / fw * (2.6f + i) + i * 2.1f) * fh * 0.05f)
                x += step
            }
            path.lineTo(fw, fh)
            path.close()
            c.drawPath(path, fillP(col, a))
        }
    }

    // ------------------------------------------------------------------
    // ۱۱) رنگین‌کمان پاستلی
    // ------------------------------------------------------------------
    private fun pastelRainbow(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFEAF6FF.toInt(), 0xFFFFF1F6.toInt()), a)
        val cols = intArrayOf(
            0xFFFFB3BA.toInt(), 0xFFFFDFBA.toInt(), 0xFFFFFFBA.toInt(),
            0xFFBAFFC9.toInt(), 0xFFBAE1FF.toInt(), 0xFFD4BAFF.toInt()
        )
        val cx = fw / 2f
        val cy = fh * 0.72f
        val band = fw * 0.07f
        for ((i, col) in cols.withIndex()) {
            val r = fw * 0.6f - i * band
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            val p = strokeP(col, band * 1.02f, a)
            p.strokeCap = Paint.Cap.BUTT
            c.drawArc(rect, 180f, 180f, false, p)
        }
        val cloud = fillP(Color.WHITE, (a * 0.95f).toInt())
        for (side in intArrayOf(-1, 1)) {
            val bx = cx + side * (fw * 0.6f - band * 2.5f)
            c.drawCircle(bx, cy, fw * 0.07f, cloud)
            c.drawCircle(bx + side * fw * 0.06f, cy + fw * 0.012f, fw * 0.055f, cloud)
            c.drawCircle(bx - side * fw * 0.06f, cy + fw * 0.015f, fw * 0.05f, cloud)
        }
        val rnd = Random(2)
        repeat(18) {
            val x = rnd.nextFloat() * fw
            val y = rnd.nextFloat() * fh * 0.3f
            c.drawCircle(x, y, max(1.5f, fw / 160f), fillP(0xFFFFD6E8.toInt(), a))
        }
    }

    // ------------------------------------------------------------------
    // ۱۲) هالهٔ رنگی
    // ------------------------------------------------------------------
    private fun gradientOrbs(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFF0E1235.toInt(), a))
        val blobs = listOf(
            Triple(0.15f, 0.15f, 0xFFFF3DA5.toInt()),
            Triple(0.9f, 0.25f, 0xFF3D7BFF.toInt()),
            Triple(0.2f, 0.75f, 0xFF9B4DFF.toInt()),
            Triple(0.85f, 0.85f, 0xFFFF9A3D.toInt()),
            Triple(0.5f, 0.5f, 0xFF22E0C5.toInt())
        )
        for (b in blobs) {
            val cx = b.first * fw
            val cy = b.second * fh
            val r = fw * 0.75f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(
                cx, cy, r,
                withAlpha(b.third, (a * 0.75f).toInt()), withAlpha(b.third, 0),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, r, p)
        }
    }

    // ------------------------------------------------------------------
    // ۱۳) چندوجهی
    // ------------------------------------------------------------------
    private fun lowPoly(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val cols = 8
        val rows = 13
        val rnd = Random(9)
        val pts = Array(rows + 1) { r ->
            Array(cols + 1) { cc ->
                val jx = if (cc == 0 || cc == cols) 0f else (rnd.nextFloat() - 0.5f) * 0.7f
                val jy = if (r == 0 || r == rows) 0f else (rnd.nextFloat() - 0.5f) * 0.7f
                floatArrayOf((cc + jx) * fw / cols, (r + jy) * fh / rows)
            }
        }
        val palette = intArrayOf(0xFF00C9A7.toInt(), 0xFF2D7DD2.toInt(), 0xFF6A4CD8.toInt(), 0xFFE0489B.toInt())

        fun colorAt(x: Float, y: Float, shift: Float): Int {
            val t = ((x / fw) * 0.5f + (y / fh) * 0.5f).coerceIn(0f, 1f)
            val pos = t * (palette.size - 1)
            val i0 = pos.toInt().coerceAtMost(palette.size - 2)
            val f = pos - i0
            val base = FreeDesignColors.blend(palette[i0], palette[i0 + 1], f)
            return FreeDesignColors.blend(base, if (shift > 0f) Color.WHITE else Color.BLACK, abs(shift))
        }

        fun tri(p1: FloatArray, p2: FloatArray, p3: FloatArray) {
            val path = Path()
            path.moveTo(p1[0], p1[1])
            path.lineTo(p2[0], p2[1])
            path.lineTo(p3[0], p3[1])
            path.close()
            val cx = (p1[0] + p2[0] + p3[0]) / 3f
            val cy = (p1[1] + p2[1] + p3[1]) / 3f
            val col = colorAt(cx, cy, (rnd.nextFloat() - 0.5f) * 0.28f)
            c.drawPath(path, fillP(col, a))
            c.drawPath(path, strokeP(col, 1.2f, a))
        }

        for (r in 0 until rows) {
            for (cc in 0 until cols) {
                val p00 = pts[r][cc]
                val p10 = pts[r][cc + 1]
                val p01 = pts[r + 1][cc]
                val p11 = pts[r + 1][cc + 1]
                tri(p00, p10, p01)
                tri(p10, p11, p01)
            }
        }
    }

    // ------------------------------------------------------------------
    // ۱۴) غروب دریا
    // ------------------------------------------------------------------
    private fun seaSunset(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val horizon = fh * 0.58f
        vRect(
            c, 0f, 0f, fw, horizon,
            intArrayOf(0xFF2B2A6B.toInt(), 0xFFB5448A.toInt(), 0xFFFF7A59.toInt(), 0xFFFFC857.toInt()),
            a
        )
        val sunR = fw * 0.17f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(
            fw / 2f, horizon, sunR * 1.9f,
            withAlpha(0xFFFFD27A.toInt(), (a * 0.55f).toInt()), withAlpha(0xFFFFD27A.toInt(), 0),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(fw / 2f, horizon, sunR * 1.9f, glow)
        c.drawCircle(fw / 2f, horizon, sunR, fillP(0xFFFFE9A8.toInt(), a))
        vRect(
            c, 0f, horizon, fw, fh,
            intArrayOf(0xFFF08A5D.toInt(), 0xFF8E3F7D.toInt(), 0xFF241F5A.toInt()),
            a
        )
        for (i in 0 until 12) {
            val y = horizon + (fh - horizon) * (i + 1) / 13f
            val half = max(sunR * 0.4f, sunR * (1.8f - i * 0.1f))
            val alpha = (a * (0.7f - i * 0.045f)).coerceIn(0f, 255f).toInt()
            c.drawLine(
                fw / 2f - half, y, fw / 2f + half, y,
                strokeP(0xFFFFE9A8.toInt(), max(2f, fh * 0.006f * (1f + i * 0.15f)), alpha)
            )
        }
    }

    // ------------------------------------------------------------------
    // ۱۵) کاغذ خوشنویسی
    // ------------------------------------------------------------------
    private fun calligraphyPaper(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF4E6C3.toInt(), 0xFFEBD8AB.toInt()), a)
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG)
        val vr = max(fw, fh) * 0.75f
        vignette.shader = RadialGradient(
            fw / 2f, fh / 2f, vr,
            withAlpha(0xFF8A6A3A.toInt(), 0), withAlpha(0xFF8A6A3A.toInt(), (a * 0.35f).toInt()),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, fw, fh, vignette)
        val guide = strokeP(0xFF8A6A3A.toInt(), max(1f, fw / 450f), (a * 0.18f).toInt())
        for (i in 1..9) {
            val y = fh * (0.15f + i * 0.07f)
            c.drawLine(fw * 0.14f, y, fw * 0.86f, y, guide)
        }
        val gold = strokeP(0xFFB8893B.toInt(), max(2f, fw / 150f), a)
        val thin = strokeP(0xFFB8893B.toInt(), max(1f, fw / 380f), (a * 0.8f).toInt())
        val m = fw * 0.05f
        c.drawRect(m, m, fw - m, fh - m, gold)
        c.drawRect(m * 1.5f, m * 1.5f, fw - m * 1.5f, fh - m * 1.5f, thin)
        val diamond = fillP(0xFFB8893B.toInt(), a)
        val d = m * 0.5f
        val corners = listOf(
            m * 1.5f to m * 1.5f, fw - m * 1.5f to m * 1.5f,
            m * 1.5f to fh - m * 1.5f, fw - m * 1.5f to fh - m * 1.5f
        )
        for ((x, y) in corners) {
            val path = Path()
            path.moveTo(x, y - d)
            path.lineTo(x + d, y)
            path.lineTo(x, y + d)
            path.lineTo(x - d, y)
            path.close()
            c.drawPath(path, diamond)
        }
    }
}
