package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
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
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * ۲۰ پس‌زمینهٔ آمادهٔ تازه با موضوع «طراحی و نقاشی» برای طراحی آزاد.
 *
 * مثل بقیهٔ طرح‌ها کاملاً برداری و بدون فایل تصویری‌اند. فهرستشان به انتهای
 * [FreeDesignBackgroundPresets.all] اضافه شده و رسم‌شان از همان [FreeDesignBackgroundPresets.draw]
 * می‌گذرد؛ پس در انتخاب‌گر «طرح‌های آماده» پس‌زمینه خودکار نمایش داده می‌شوند.
 */
object FreeDesignBackgroundPresetsArt {

    val presets: List<FreeDesignBackgroundPresets.Preset> = listOf(
        FreeDesignBackgroundPresets.Preset("sketchbook", AppLang.t("دفتر اسکچ", "Sketchbook")),
        FreeDesignBackgroundPresets.Preset("canvas_linen", AppLang.t("بوم نقاشی", "Canvas")),
        FreeDesignBackgroundPresets.Preset("watercolor_paper", AppLang.t("کاغذ آبرنگ", "Watercolor paper")),
        FreeDesignBackgroundPresets.Preset("paint_palette", AppLang.t("پالت نقاشی", "Paint palette")),
        FreeDesignBackgroundPresets.Preset("paint_splatter", AppLang.t("پاشش رنگ", "Paint splatter")),
        FreeDesignBackgroundPresets.Preset("brush_strokes", AppLang.t("ضربه‌های قلم‌مو", "Brush strokes")),
        FreeDesignBackgroundPresets.Preset("pencil_hatching", AppLang.t("سایه‌زنی مداد", "Pencil shading")),
        FreeDesignBackgroundPresets.Preset("charcoal_smudge", AppLang.t("طراحی با زغال", "Charcoal drawing")),
        FreeDesignBackgroundPresets.Preset("ink_wash", AppLang.t("مرکب و آب", "Ink and water")),
        FreeDesignBackgroundPresets.Preset("artist_studio", AppLang.t("کارگاه نقاشی", "Art studio")),
        FreeDesignBackgroundPresets.Preset("color_wheel", AppLang.t("چرخ رنگ", "Color wheel")),
        FreeDesignBackgroundPresets.Preset("paint_chips", AppLang.t("نمونه‌رنگ‌ها", "Color swatches")),
        FreeDesignBackgroundPresets.Preset("perspective_grid", AppLang.t("شبکهٔ پرسپکتیو", "Perspective grid")),
        FreeDesignBackgroundPresets.Preset("golden_spiral", AppLang.t("نسبت طلایی", "Golden ratio")),
        FreeDesignBackgroundPresets.Preset("vellum_compass", AppLang.t("کاغذ کالک و پرگار", "Tracing paper and compass")),
        FreeDesignBackgroundPresets.Preset("chalk_pastel", AppLang.t("پاستل گچی", "Chalk pastel")),
        FreeDesignBackgroundPresets.Preset("crayon_scribble", AppLang.t("مداد شمعی", "Wax crayon")),
        FreeDesignBackgroundPresets.Preset("pen_doodles", AppLang.t("دودل با قلم", "Pen doodle")),
        FreeDesignBackgroundPresets.Preset("mandala_sketch", AppLang.t("ماندالای خطی", "Line mandala")),
        FreeDesignBackgroundPresets.Preset("colored_pencils", AppLang.t("مدادرنگی‌ها", "Colored pencils"))
    )

    fun draw(c: Canvas, w: Int, h: Int, id: String, a: Int): Boolean {
        when (id) {
            "sketchbook" -> sketchbook(c, w, h, a)
            "canvas_linen" -> canvasLinen(c, w, h, a)
            "watercolor_paper" -> watercolorPaper(c, w, h, a)
            "paint_palette" -> paintPalette(c, w, h, a)
            "paint_splatter" -> paintSplatter(c, w, h, a)
            "brush_strokes" -> brushStrokes(c, w, h, a)
            "pencil_hatching" -> pencilHatching(c, w, h, a)
            "charcoal_smudge" -> charcoal(c, w, h, a)
            "ink_wash" -> inkWash(c, w, h, a)
            "artist_studio" -> artistStudio(c, w, h, a)
            "color_wheel" -> colorWheel(c, w, h, a)
            "paint_chips" -> paintChips(c, w, h, a)
            "perspective_grid" -> perspectiveGrid(c, w, h, a)
            "golden_spiral" -> goldenSpiral(c, w, h, a)
            "vellum_compass" -> vellumCompass(c, w, h, a)
            "chalk_pastel" -> chalkPastel(c, w, h, a)
            "crayon_scribble" -> crayonScribble(c, w, h, a)
            "pen_doodles" -> penDoodles(c, w, h, a)
            "mandala_sketch" -> mandalaSketch(c, w, h, a)
            "colored_pencils" -> coloredPencils(c, w, h, a)
            else -> return false
        }
        return true
    }

    // ------------------------------------------------------------------
    // ابزارهای مشترک
    // ------------------------------------------------------------------

    private val TWO_PI: Float = (2.0 * PI).toFloat()
    private val PI_F: Float = PI.toFloat()

    private fun al(a: Int, f: Float): Int = (a * f).toInt().coerceIn(0, 255)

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

    private fun gradP(
        x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, a: Int
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP)
        alpha = a.coerceIn(0, 255)
    }

    private fun vRect(
        c: Canvas, left: Float, top: Float, right: Float, bottom: Float, colors: IntArray, a: Int
    ) {
        c.drawRect(left, top, right, bottom, gradP(0f, top, 0f, bottom, colors, a))
    }

    private fun vGradient(c: Canvas, w: Int, h: Int, colors: IntArray, a: Int) {
        vRect(c, 0f, 0f, w.toFloat(), h.toFloat(), colors, a)
    }

    private fun radialBlob(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, centerAlpha: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            cx, cy, r,
            withAlpha(color, centerAlpha), withAlpha(color, 0), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, p)
    }

    private fun vignette(c: Canvas, w: Int, h: Int, color: Int, edgeAlpha: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            fw / 2f, fh / 2f, max(fw, fh) * 0.75f,
            withAlpha(color, 0), withAlpha(color, edgeAlpha), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, fw, fh, p)
    }

    /** خط دست‌کشِ مداد: دو بار با کمی لرزش و کشیدگی بیشتر از دو سر. */
    private fun pencilLine(
        c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, p: Paint, rnd: Random, jit: Float
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        for (pass in 0..1) {
            val ox = (rnd.nextFloat() - 0.5f) * jit
            val oy = (rnd.nextFloat() - 0.5f) * jit
            val ex = 0.03f + rnd.nextFloat() * 0.05f
            c.drawLine(x1 - dx * ex + ox, y1 - dy * ex + oy, x2 + dx * ex - ox, y2 + dy * ex - oy, p)
        }
    }

    // ------------------------------------------------------------------
    // ۱) دفتر اسکچ
    // ------------------------------------------------------------------
    private fun sketchbook(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFBF7EE.toInt(), 0xFFF0E8D6.toInt()), a)
        val rnd = Random(5)
        val pen = strokeP(0xFF55595F.toInt(), max(1f, fw / 330f), al(a, 0.55f))
        val s = min(fw, fh) * 0.26f
        val ox = fw * 0.36f
        val oy = fh * 0.68f
        val d = s * 0.4f
        // مکعب
        pencilLine(c, ox, oy - s, ox + s, oy - s, pen, rnd, 2f)
        pencilLine(c, ox + s, oy - s, ox + s, oy, pen, rnd, 2f)
        pencilLine(c, ox + s, oy, ox, oy, pen, rnd, 2f)
        pencilLine(c, ox, oy, ox, oy - s, pen, rnd, 2f)
        pencilLine(c, ox + d, oy - s - d, ox + s + d, oy - s - d, pen, rnd, 2f)
        pencilLine(c, ox + s + d, oy - s - d, ox + s + d, oy - d, pen, rnd, 2f)
        pencilLine(c, ox, oy - s, ox + d, oy - s - d, pen, rnd, 2f)
        pencilLine(c, ox + s, oy - s, ox + s + d, oy - s - d, pen, rnd, 2f)
        pencilLine(c, ox + s, oy, ox + s + d, oy - d, pen, rnd, 2f)
        // خط افق راهنما
        pencilLine(
            c, fw * 0.05f, oy - s * 1.6f, fw * 0.95f, oy - s * 1.6f,
            strokeP(0xFF55595F.toInt(), max(1f, fw / 500f), al(a, 0.25f)), rnd, 2f
        )
        // کره با چند دور دست‌کشی
        val sx = fw * 0.72f
        val sy = fh * 0.3f
        val sr = min(fw, fh) * 0.15f
        for (pass in 0..2) {
            val j = (rnd.nextFloat() - 0.5f) * sr * 0.08f
            c.drawCircle(sx + j, sy - j, sr * (1f + pass * 0.012f), pen)
        }
        // سایهٔ زیر کره
        c.drawOval(
            RectF(sx - sr * 0.9f, sy + sr * 1.05f, sx + sr * 1.0f, sy + sr * 1.3f),
            fillP(0xFF3A3F46.toInt(), al(a, 0.1f))
        )
        // صحافی فنری بالای دفتر
        val holeR = max(3f, fw * 0.014f)
        val n = 9
        val wire = strokeP(0xFF8A8F98.toInt(), max(2f, fw / 160f), a)
        for (i in 0 until n) {
            val x = fw * (0.1f + 0.8f * i / (n - 1))
            c.drawCircle(x, fh * 0.035f, holeR, fillP(0xFF3A3A3A.toInt(), al(a, 0.4f)))
            c.drawLine(x, fh * 0.005f, x, fh * 0.055f, wire)
        }
        vignette(c, w, h, 0xFF8A6A3A.toInt(), al(a, 0.18f))
    }

    // ------------------------------------------------------------------
    // ۲) بوم نقاشی
    // ------------------------------------------------------------------
    private fun canvasLinen(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF4EFE3.toInt(), 0xFFE9E2D2.toInt()), a)
        val step = max(3f, fw / 90f)
        val warp = strokeP(0xFF8A7A5A.toInt(), max(1f, step * 0.35f), al(a, 0.14f))
        val weft = strokeP(0xFFFFFFFF.toInt(), max(1f, step * 0.35f), al(a, 0.35f))
        var x = 0f
        var idx = 0
        while (x < fw) {
            c.drawLine(x, 0f, x, fh, if (idx % 2 == 0) warp else weft)
            x += step
            idx++
        }
        var y = 0f
        idx = 0
        while (y < fh) {
            c.drawLine(0f, y, fw, y, if (idx % 2 == 0) weft else warp)
            y += step
            idx++
        }
        val rnd = Random(3)
        val slub = strokeP(0xFF8A7A5A.toInt(), max(1f, step * 0.3f), al(a, 0.22f))
        repeat(40) {
            val sx = rnd.nextFloat() * fw
            val sy = rnd.nextFloat() * fh
            val len = step * (2f + rnd.nextFloat() * 5f)
            if (rnd.nextBoolean()) c.drawLine(sx, sy, sx + len, sy, slub) else c.drawLine(sx, sy, sx, sy + len, slub)
        }
        vignette(c, w, h, 0xFF7A6540.toInt(), al(a, 0.3f))
    }

    // ------------------------------------------------------------------
    // ۳) کاغذ آبرنگ
    // ------------------------------------------------------------------
    private fun watercolorPaper(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFBF9F4.toInt(), 0xFFF3EFE6.toInt()), a)
        val blobs = listOf(
            Triple(0.25f, 0.3f, 0xFF7FB8E6.toInt()),
            Triple(0.72f, 0.25f, 0xFFF4A6C0.toInt()),
            Triple(0.6f, 0.7f, 0xFFA8D8B9.toInt()),
            Triple(0.2f, 0.78f, 0xFFF7D58A.toInt())
        )
        val r = max(fw, fh) * 0.38f
        for ((bx, by, col) in blobs) {
            radialBlob(c, bx * fw, by * fh, r, col, al(a, 0.5f))
        }
        val rnd = Random(17)
        repeat(450) {
            val px = rnd.nextFloat() * fw
            val py = rnd.nextFloat() * fh
            c.drawCircle(
                px, py, max(0.8f, fw / 420f) * (0.5f + rnd.nextFloat()),
                fillP(0xFF8C7B5E.toInt(), al(a, 0.1f + rnd.nextFloat() * 0.2f))
            )
        }
        val m = fw * 0.04f
        c.drawRect(m, m, fw - m, fh - m, strokeP(0xFFB9AD92.toInt(), max(1f, fw / 400f), al(a, 0.5f)))
    }

    // ------------------------------------------------------------------
    // ۴) پالت نقاشی
    // ------------------------------------------------------------------
    private fun paintPalette(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF3B2A1E.toInt(), 0xFF281B12.toInt()), a)
        val cx = fw * 0.5f
        val cy = fh * 0.5f
        val rx = fw * 0.46f
        val ry = fh * 0.42f
        c.drawOval(
            RectF(cx - rx + fw * 0.012f, cy - ry + fh * 0.015f, cx + rx + fw * 0.012f, cy + ry + fh * 0.015f),
            fillP(0xFF000000.toInt(), al(a, 0.35f))
        )
        c.drawOval(
            RectF(cx - rx, cy - ry, cx + rx, cy + ry),
            gradP(0f, cy - ry, 0f, cy + ry, intArrayOf(0xFFE3C697.toInt(), 0xFFC89E67.toInt()), a)
        )
        // سوراخ شست
        c.drawCircle(cx + rx * 0.38f, cy + ry * 0.6f, min(fw, fh) * 0.045f, fillP(0xFF281B12.toInt(), a))
        // لکه‌های رنگ
        val cols = intArrayOf(
            0xFFD7263D.toInt(), 0xFFF46036.toInt(), 0xFFF5C518.toInt(), 0xFF3BB273.toInt(),
            0xFF1B98E0.toInt(), 0xFF3F4BD6.toInt(), 0xFF8E44AD.toInt(), 0xFFF2F2F2.toInt()
        )
        for (i in 0..7) {
            val th = PI_F * (1.0f + 0.15f * i)
            val px = cx + cos(th) * rx * 0.72f
            val py = cy + sin(th) * ry * 0.72f
            val dw = min(fw, fh) * 0.075f
            val dh = dw * 0.7f
            c.drawOval(RectF(px - dw, py - dh, px + dw, py + dh), fillP(cols[i], a))
            c.drawOval(
                RectF(px - dw * 0.55f, py - dh * 0.75f, px + dw * 0.1f, py - dh * 0.15f),
                fillP(0xFFFFFFFF.toInt(), al(a, 0.4f))
            )
        }
    }

    // ------------------------------------------------------------------
    // ۵) پاشش رنگ
    // ------------------------------------------------------------------
    private fun paintSplatter(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFFFFFF.toInt(), 0xFFF4F2EC.toInt()), a)
        val cols = intArrayOf(
            0xFFE63946.toInt(), 0xFF2A9DF4.toInt(), 0xFFFFC300.toInt(), 0xFF2EC4B6.toInt(),
            0xFF8338EC.toInt(), 0xFFFF7F11.toInt(), 0xFFEF476F.toInt()
        )
        val rnd = Random(11)
        for (k in 0 until 7) {
            val cx = fw * (0.12f + rnd.nextFloat() * 0.76f)
            val cy = fh * (0.12f + rnd.nextFloat() * 0.76f)
            val col = cols[k % cols.size]
            val r = fw * (0.05f + rnd.nextFloat() * 0.07f)
            val fill = fillP(col, al(a, 0.92f))
            c.drawCircle(cx, cy, r, fill)
            repeat(6) {
                val ang = rnd.nextFloat() * TWO_PI
                val dd = r * (0.7f + rnd.nextFloat() * 0.4f)
                c.drawCircle(
                    cx + cos(ang) * dd, cy + sin(ang) * dd,
                    r * (0.25f + rnd.nextFloat() * 0.3f), fill
                )
            }
            repeat(14) {
                val ang = rnd.nextFloat() * TWO_PI
                val dist = r * (1.4f + rnd.nextFloat() * 3.2f)
                val rr = r * (0.04f + rnd.nextFloat() * 0.14f)
                c.drawCircle(cx + cos(ang) * dist, cy + sin(ang) * dist, rr, fill)
            }
            val dripX = cx + (rnd.nextFloat() - 0.5f) * r * 0.8f
            val dripLen = r * (1.5f + rnd.nextFloat() * 2f)
            c.drawLine(dripX, cy, dripX, cy + dripLen, strokeP(col, r * 0.2f, al(a, 0.92f)))
            c.drawCircle(dripX, cy + dripLen, r * 0.14f, fill)
        }
    }

    // ------------------------------------------------------------------
    // ۶) ضربه‌های قلم‌مو
    // ------------------------------------------------------------------
    private fun brushStrokes(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF9F5EC.toInt(), 0xFFF0EADB.toInt()), a)
        val cols = intArrayOf(
            0xFFE76F51.toInt(), 0xFFF4A261.toInt(), 0xFFE9C46A.toInt(), 0xFF2A9D8F.toInt(),
            0xFF457B9D.toInt(), 0xFF6D597A.toInt(), 0xFFB56576.toInt()
        )
        val sw = fh * 0.085f
        for (i in cols.indices) {
            val y = fh * (0.1f + 0.13f * i)
            val dir = if (i % 2 == 0) 1f else -1f
            val path = Path()
            path.moveTo(fw * 0.07f, y)
            path.cubicTo(
                fw * 0.35f, y - fh * 0.05f * dir,
                fw * 0.62f, y + fh * 0.05f * dir,
                fw * 0.93f, y - fh * 0.012f * dir
            )
            c.drawPath(path, strokeP(cols[i], sw, al(a, 0.88f)))
            // رگه‌های موی قلم
            for (k in -3..3) {
                c.save()
                c.translate(0f, k * sw * 0.12f)
                c.drawPath(
                    path,
                    strokeP(
                        if (k % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(),
                        max(1f, sw * 0.03f), al(a, 0.12f)
                    )
                )
                c.restore()
            }
        }
    }

    // ------------------------------------------------------------------
    // ۷) سایه‌زنی مداد
    // ------------------------------------------------------------------
    private fun pencilHatching(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF8F4EA.toInt(), 0xFFEEE8D8.toInt()), a)
        val cx = fw * 0.5f
        val cy = fh * 0.46f
        val r = min(fw, fh) * 0.3f
        c.drawOval(
            RectF(cx - r * 0.9f, cy + r * 0.95f, cx + r * 1.2f, cy + r * 1.2f),
            fillP(0xFF3A3F46.toInt(), al(a, 0.18f))
        )
        val graphite = 0xFF3C4148.toInt()
        val lw = max(1f, fw / 420f)
        val step = max(4f, fw / 70f)
        val clip = Path()
        clip.addCircle(cx, cy, r, Path.Direction.CW)
        c.save()
        c.clipPath(clip)
        var t = -fh
        while (t < fw) {
            val dark = ((t + cy - (cx - r)) / (2f * r)).coerceIn(0f, 1f)
            c.drawLine(t, 0f, t + fh, fh, strokeP(graphite, lw, al(a, 0.1f + 0.5f * dark)))
            t += step
        }
        c.save()
        c.clipRect(cx + r * 0.2f, 0f, fw, fh)
        var u = 0f
        while (u < fw + fh) {
            c.drawLine(u, 0f, u - fh, fh, strokeP(graphite, lw, al(a, 0.4f)))
            u += step * 1.1f
        }
        c.restore()
        c.restore()
        c.drawCircle(cx, cy, r, strokeP(graphite, lw * 1.6f, al(a, 0.75f)))
    }

    // ------------------------------------------------------------------
    // ۸) طراحی با زغال
    // ------------------------------------------------------------------
    private fun charcoal(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF303033.toInt(), 0xFF1E1E20.toInt()), a)
        val rnd = Random(9)
        repeat(14) {
            val cx = rnd.nextFloat() * fw
            val cy = rnd.nextFloat() * fh
            val r = fw * (0.15f + rnd.nextFloat() * 0.3f)
            val light = rnd.nextBoolean()
            val col = if (light) 0xFF8A8A8E.toInt() else 0xFF050506.toInt()
            radialBlob(c, cx, cy, r, col, al(a, if (light) 0.22f else 0.45f))
        }
        repeat(6) {
            val x0 = rnd.nextFloat() * fw
            val y0 = rnd.nextFloat() * fh
            c.drawLine(
                x0, y0, x0 + fw * 0.5f, y0 - fh * 0.18f,
                strokeP(0xFF0A0A0B.toInt(), fw * 0.05f, al(a, 0.25f))
            )
        }
        repeat(900) {
            val px = rnd.nextFloat() * fw
            val py = rnd.nextFloat() * fh
            val col = if (rnd.nextBoolean()) 0xFFB5B5B8.toInt() else 0xFF000000.toInt()
            c.drawCircle(px, py, max(0.7f, fw / 450f), fillP(col, al(a, 0.08f + rnd.nextFloat() * 0.18f)))
        }
    }

    // ------------------------------------------------------------------
    // ۹) مرکب و آب
    // ------------------------------------------------------------------
    private fun inkWash(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val paper = 0xFFF2EFE6.toInt()
        val ink = 0xFF2E3338.toInt()
        vGradient(c, w, h, intArrayOf(0xFFF7F4EC.toInt(), paper), a)
        // ماه
        val mx = fw * 0.72f
        val my = fh * 0.2f
        val mr = min(fw, fh) * 0.09f
        radialBlob(c, mx, my, mr * 2.2f, 0xFF9AA3AB.toInt(), al(a, 0.25f))
        c.drawCircle(mx, my, mr, fillP(0xFFFBF9F3.toInt(), a))
        c.drawCircle(mx, my, mr, strokeP(ink, max(1f, fw / 380f), al(a, 0.4f)))
        // کوه‌های لایه‌ای
        for (layer in 0..3) {
            val baseY = fh * (0.46f + 0.11f * layer)
            val amp = fh * (0.16f - 0.025f * layer)
            val path = Path()
            path.moveTo(0f, fh)
            val n = 60
            for (i in 0..n) {
                val u = i.toFloat() / n
                val x = fw * u
                val y = baseY - amp * (0.6f * abs(sin(u * (5f + layer * 1.3f) + layer * 1.7f)) +
                    0.4f * sin(u * 13f + layer))
                path.lineTo(x, y)
            }
            path.lineTo(fw, fh)
            path.close()
            c.drawPath(
                path,
                gradP(
                    0f, baseY - amp, 0f, fh,
                    intArrayOf(withAlpha(ink, al(255, 0.28f + 0.2f * layer)), withAlpha(paper, 0)), a
                )
            )
        }
        // مهر قرمز
        val sz = min(fw, fh) * 0.05f
        c.drawRect(fw * 0.85f, fh * 0.9f, fw * 0.85f + sz, fh * 0.9f + sz, fillP(0xFFB23A2E.toInt(), al(a, 0.9f)))
    }

    // ------------------------------------------------------------------
    // ۱۰) کارگاه نقاشی
    // ------------------------------------------------------------------
    private fun artistStudio(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val floorY = fh * 0.7f
        vRect(c, 0f, 0f, fw, floorY, intArrayOf(0xFFEDE3D0.toInt(), 0xFFD9C9AB.toInt()), a)
        vRect(c, 0f, floorY, fw, fh, intArrayOf(0xFF9A6C3F.toInt(), 0xFF6E4A2A.toInt()), a)
        val plank = strokeP(0xFF3E2A16.toInt(), max(1f, fw / 300f), al(a, 0.5f))
        for (i in 1..5) {
            val t = i / 5f
            val y = floorY + (fh - floorY) * t * t
            c.drawLine(0f, y, fw, y, plank)
        }
        c.drawLine(0f, floorY, fw, floorY, strokeP(0xFF3E2A16.toInt(), max(2f, fw / 160f), al(a, 0.7f)))
        // سه‌پایه
        val wood = 0xFF6B4A2B.toInt()
        val legW = max(4f, fw / 40f)
        c.drawLine(fw * 0.4f, fh * 0.08f, fw * 0.27f, fh * 0.9f, strokeP(wood, legW, a))
        c.drawLine(fw * 0.6f, fh * 0.08f, fw * 0.73f, fh * 0.9f, strokeP(wood, legW, a))
        c.drawLine(fw * 0.5f, fh * 0.12f, fw * 0.5f, fh * 0.84f, strokeP(0xFF84603A.toInt(), legW * 0.8f, a))
        // بوم
        val l = fw * 0.28f
        val t = fh * 0.14f
        val r = fw * 0.72f
        val b = fh * 0.52f
        c.drawRect(l + fw * 0.01f, t + fh * 0.012f, r + fw * 0.01f, b + fh * 0.012f, fillP(0xFF000000.toInt(), al(a, 0.25f)))
        c.drawRect(l, t, r, b, fillP(0xFFFDFBF6.toInt(), a))
        // نقاشی کوچک روی بوم
        val pm = (r - l) * 0.06f
        vRect(c, l + pm, t + pm, r - pm, b - pm, intArrayOf(0xFF9ED8F0.toInt(), 0xFFFFE3B0.toInt()), a)
        c.drawCircle((l + r) / 2f + (r - l) * 0.15f, t + (b - t) * 0.35f, (r - l) * 0.07f, fillP(0xFFFFC857.toInt(), a))
        c.drawOval(
            RectF(l + pm, b - (b - t) * 0.38f, r - pm + (r - l) * 0.2f, b - pm + (b - t) * 0.3f),
            fillP(0xFF4C956C.toInt(), a)
        )
        c.drawRect(l, t, r, b, strokeP(0xFF8A6A3A.toInt(), max(2f, fw / 200f), a))
        // لبهٔ نگه‌دارندهٔ بوم
        c.drawLine(fw * 0.25f, fh * 0.55f, fw * 0.75f, fh * 0.55f, strokeP(wood, legW * 0.9f, a))
    }

    // ------------------------------------------------------------------
    // ۱۱) چرخ رنگ
    // ------------------------------------------------------------------
    private fun colorWheel(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF8F6F1.toInt(), 0xFFEDE9DF.toInt()), a)
        val cx = fw / 2f
        val cy = fh / 2f
        val r = min(fw, fh) * 0.42f
        val r2 = r * 0.62f
        val outer = RectF(cx - r, cy - r, cx + r, cy + r)
        val inner = RectF(cx - r2, cy - r2, cx + r2, cy + r2)
        for (i in 0 until 12) {
            val hue = i * 30f
            val start = i * 30f - 90f
            val colO = Color.HSVToColor(floatArrayOf(hue, 0.75f, 0.95f))
            val colI = Color.HSVToColor(floatArrayOf(hue, 0.32f, 1f))
            c.drawArc(outer, start, 30f, true, fillP(colO, al(a, 0.92f)))
            c.drawArc(inner, start, 30f, true, fillP(colI, al(a, 0.95f)))
            val ang = (start * PI / 180.0).toFloat()
            c.drawLine(
                cx, cy, cx + cos(ang) * r, cy + sin(ang) * r,
                strokeP(0xFFFFFFFF.toInt(), max(1.5f, fw / 200f), al(a, 0.9f))
            )
        }
        c.drawCircle(cx, cy, r2 * 0.42f, fillP(0xFFF8F6F1.toInt(), a))
        c.drawCircle(cx, cy, r, strokeP(0xFFFFFFFF.toInt(), max(2f, fw / 140f), al(a, 0.9f)))
        c.drawCircle(cx, cy, r2, strokeP(0xFFFFFFFF.toInt(), max(1.5f, fw / 200f), al(a, 0.9f)))
    }

    // ------------------------------------------------------------------
    // ۱۲) نمونه‌رنگ‌ها
    // ------------------------------------------------------------------
    private fun paintChips(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF3F1EC.toInt(), 0xFFE8E4DA.toInt()), a)
        val cols = 6
        val rows = 5
        val cw = fw / cols
        val ch = fh / rows
        val pad = min(cw, ch) * 0.08f
        val round = pad * 1.2f
        for (i in 0 until cols) {
            for (j in 0 until rows) {
                val x = i * cw
                val y = j * ch
                val card = RectF(x + pad, y + pad, x + cw - pad, y + ch - pad)
                c.drawRoundRect(card, round, round, fillP(0xFFFFFFFF.toInt(), al(a, 0.95f)))
                val strip = (card.height()) * 0.2f
                val col = Color.HSVToColor(floatArrayOf(i * 60f, 0.2f + 0.17f * j, 1f - 0.045f * j))
                c.drawRect(
                    card.left + pad * 0.6f, card.top + pad * 0.6f,
                    card.right - pad * 0.6f, card.bottom - strip, fillP(col, a)
                )
                c.drawLine(
                    card.left + pad, card.bottom - strip * 0.55f,
                    card.left + (card.width()) * 0.6f, card.bottom - strip * 0.55f,
                    strokeP(0xFF9A968C.toInt(), max(1.5f, strip * 0.12f), al(a, 0.7f))
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // ۱۳) شبکهٔ پرسپکتیو
    // ------------------------------------------------------------------
    private fun perspectiveGrid(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF6F3EA.toInt(), 0xFFECE7D8.toInt()), a)
        val vx = fw / 2f
        val vy = fh * 0.42f
        val blue = 0xFF4A6FA5.toInt()
        val lw = max(1f, fw / 360f)
        val far = max(fw, fh) * 1.5f
        val radial = strokeP(blue, lw, al(a, 0.35f))
        for (i in 0 until 24) {
            val ang = i * TWO_PI / 24f
            c.drawLine(vx, vy, vx + cos(ang) * far, vy + sin(ang) * far, radial)
        }
        for (k in 1..10) {
            val t = k / 10f
            val yDown = vy + (fh - vy) * t * t
            c.drawLine(0f, yDown, fw, yDown, strokeP(blue, lw, al(a, 0.3f)))
            val yUp = vy - vy * t * t
            c.drawLine(0f, yUp, fw, yUp, strokeP(blue, lw, al(a, 0.15f)))
        }
        c.drawLine(0f, vy, fw, vy, strokeP(0xFFD64545.toInt(), max(1.5f, fw / 200f), al(a, 0.8f)))
        c.drawCircle(vx, vy, max(3f, fw / 90f), fillP(0xFFD64545.toInt(), a))
    }

    // ------------------------------------------------------------------
    // ۱۴) نسبت طلایی
    // ------------------------------------------------------------------
    private fun goldenSpiral(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF1F1C18.toInt(), 0xFF12100D.toInt()), a)
        val phi = 1.618f
        val gold = 0xFFD4A94A.toInt()
        val bw = min(fw * 0.88f, fh * 0.88f * phi)
        val bh = bw / phi
        var x = (fw - bw) / 2f
        var y = (fh - bh) / 2f
        var rw = bw
        var rh = bh
        val box = strokeP(gold, max(1f, fw / 380f), al(a, 0.45f))
        val spiral = strokeP(gold, max(2f, fw / 150f), a)
        for (i in 0 until 9) {
            val s: Float
            val cx: Float
            val cy: Float
            val start: Float
            when (i % 4) {
                0 -> { s = rh; cx = x + s; cy = y + s; start = 180f }
                1 -> { s = rw; cx = x; cy = y + s; start = 270f }
                2 -> { s = rh; cx = x + rw - s; cy = y; start = 0f }
                else -> { s = rw; cx = x + s; cy = y + rh - s; start = 90f }
            }
            val sqLeft: Float
            val sqTop: Float
            when (i % 4) {
                0 -> { sqLeft = x; sqTop = y }
                1 -> { sqLeft = x; sqTop = y }
                2 -> { sqLeft = x + rw - s; sqTop = y }
                else -> { sqLeft = x; sqTop = y + rh - s }
            }
            c.drawRect(sqLeft, sqTop, sqLeft + s, sqTop + s, box)
            c.drawArc(RectF(cx - s, cy - s, cx + s, cy + s), start, 90f, false, spiral)
            when (i % 4) {
                0 -> { x += s; rw -= s }
                1 -> { y += s; rh -= s }
                2 -> { rw -= s }
                else -> { rh -= s }
            }
            if (rw < 2f || rh < 2f) break
        }
    }

    // ------------------------------------------------------------------
    // ۱۵) کاغذ کالک و پرگار
    // ------------------------------------------------------------------
    private fun vellumCompass(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFEAF0F2.toInt(), 0xFFDDE6EA.toInt()), a)
        val col = 0xFF3E6B8A.toInt()
        val lw = max(1f, fw / 380f)
        val cx = fw / 2f
        val cy = fh / 2f
        val base = min(fw, fh) * 0.075f
        val dashed = strokeP(col, lw, al(a, 0.5f))
        dashed.pathEffect = DashPathEffect(floatArrayOf(fw / 60f, fw / 90f), 0f)
        val solid = strokeP(col, lw, al(a, 0.6f))
        for (k in 1..6) {
            c.drawCircle(cx, cy, base * k, if (k % 2 == 0) dashed else solid)
        }
        val far = max(fw, fh)
        c.drawLine(cx, 0f, cx, fh, dashed)
        c.drawLine(0f, cy, fw, cy, dashed)
        val d = far * 0.75f
        c.drawLine(cx - d, cy - d, cx + d, cy + d, strokeP(col, lw, al(a, 0.25f)))
        c.drawLine(cx - d, cy + d, cx + d, cy - d, strokeP(col, lw, al(a, 0.25f)))
        // خط‌کش زاویه روی بیرونی‌ترین دایره
        val outer = base * 6
        for (i in 0 until 24) {
            val ang = i * TWO_PI / 24f
            val len = if (i % 2 == 0) base * 0.35f else base * 0.2f
            c.drawLine(
                cx + cos(ang) * outer, cy + sin(ang) * outer,
                cx + cos(ang) * (outer + len), cy + sin(ang) * (outer + len), solid
            )
        }
        c.drawCircle(cx, cy, max(2.5f, fw / 120f), fillP(col, al(a, 0.8f)))
        // کادر مشخصات نقشه
        val bw = fw * 0.34f
        val bh = fh * 0.07f
        c.drawRect(fw - bw - fw * 0.04f, fh - bh - fh * 0.03f, fw - fw * 0.04f, fh - fh * 0.03f, solid)
        c.drawLine(
            fw - bw / 2f - fw * 0.04f, fh - bh - fh * 0.03f,
            fw - bw / 2f - fw * 0.04f, fh - fh * 0.03f, solid
        )
    }

    // ------------------------------------------------------------------
    // ۱۶) پاستل گچی
    // ------------------------------------------------------------------
    private fun chalkPastel(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        val bg = 0xFF23303A.toInt()
        vGradient(c, w, h, intArrayOf(0xFF2A3944.toInt(), bg), a)
        val cols = intArrayOf(
            0xFFF28482.toInt(), 0xFFF6BD60.toInt(), 0xFFF7EDE2.toInt(), 0xFF84A59D.toInt(),
            0xFF7FB7E6.toInt(), 0xFFC8A2D8.toInt(), 0xFFF5CAC3.toInt(), 0xFFA7D3A6.toInt()
        )
        val rnd = Random(23)
        for (i in cols.indices) {
            val y = fh * (0.1f + 0.11f * i)
            val path = Path()
            path.moveTo(fw * 0.05f, y)
            path.quadTo(
                fw * 0.5f, y + (rnd.nextFloat() - 0.5f) * fh * 0.12f,
                fw * 0.95f, y + (rnd.nextFloat() - 0.5f) * fh * 0.06f
            )
            c.drawPath(path, strokeP(cols[i], fh * 0.05f, al(a, 0.55f)))
        }
        // دانه‌دانهٔ گچ: نقطه‌های هم‌رنگ زمینه
        repeat(700) {
            val px = rnd.nextFloat() * fw
            val py = rnd.nextFloat() * fh
            c.drawCircle(px, py, max(0.8f, fw / 300f) * (0.6f + rnd.nextFloat()), fillP(bg, al(a, 0.55f)))
        }
    }

    // ------------------------------------------------------------------
    // ۱۷) مداد شمعی
    // ------------------------------------------------------------------
    private fun crayonScribble(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFFFDF7.toInt(), 0xFFF7F3E8.toInt()), a)
        val cols = intArrayOf(
            0xFFE63946.toInt(), 0xFFFFB703.toInt(), 0xFF06A77D.toInt(),
            0xFF2A9DF4.toInt(), 0xFF8338EC.toInt(), 0xFFFF7F11.toInt()
        )
        val rnd = Random(31)
        val pw = fw * 0.34f
        val ph = fh * 0.22f
        for (k in cols.indices) {
            val x0 = fw * (if (k % 2 == 0) 0.1f else 0.54f)
            val y0 = fh * (0.06f + 0.15f * k)
            val path = Path()
            val n = 14
            for (i in 0 until n) {
                val px = x0 + (i % 2) * pw + (rnd.nextFloat() - 0.5f) * pw * 0.12f
                val py = y0 + i * ph / n + (rnd.nextFloat() - 0.5f) * ph * 0.05f
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            c.drawPath(path, strokeP(cols[k], fw / 40f, al(a, 0.85f)))
        }
        repeat(500) {
            val px = rnd.nextFloat() * fw
            val py = rnd.nextFloat() * fh
            c.drawCircle(
                px, py, max(0.8f, fw / 350f) * (0.5f + rnd.nextFloat()),
                fillP(0xFFFFFDF7.toInt(), al(a, 0.55f))
            )
        }
    }

    // ------------------------------------------------------------------
    // ۱۸) دودل با قلم
    // ------------------------------------------------------------------
    private fun penDoodles(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFFBF9F3.toInt(), 0xFFF3EFE4.toInt()), a)
        val rnd = Random(41)
        val cols = 5
        val cs = fw / cols
        val rows = (fh / cs).toInt() + 1
        val lw = max(1.5f, fw / 260f)
        for (i in 0 until cols) {
            for (j in 0 until rows) {
                val cx = (i + 0.5f) * cs + (rnd.nextFloat() - 0.5f) * cs * 0.3f
                val cy = (j + 0.5f) * cs + (rnd.nextFloat() - 0.5f) * cs * 0.3f
                val s = cs * (0.2f + rnd.nextFloat() * 0.1f)
                val ink = if (rnd.nextInt(4) == 0) 0xFFD9654F.toInt() else 0xFF2B3A55.toInt()
                val p = strokeP(ink, lw, al(a, 0.8f))
                c.save()
                c.rotate(rnd.nextFloat() * 60f - 30f, cx, cy)
                when (rnd.nextInt(7)) {
                    0 -> {
                        val path = Path()
                        for (k in 0 until 10) {
                            val ang = (-PI / 2 + k * PI / 5).toFloat()
                            val rad = if (k % 2 == 0) s else s * 0.45f
                            val px = cx + cos(ang) * rad
                            val py = cy + sin(ang) * rad
                            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        path.close()
                        c.drawPath(path, p)
                    }
                    1 -> {
                        val path = Path()
                        for (k in 0..48) {
                            val th = k * 0.3f
                            val rr = s * th / 14.4f
                            val px = cx + cos(th) * rr
                            val py = cy + sin(th) * rr
                            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        c.drawPath(path, p)
                    }
                    2 -> {
                        val path = Path()
                        path.moveTo(cx, cy + s * 0.5f)
                        path.cubicTo(cx - s, cy - s * 0.1f, cx - s * 0.4f, cy - s * 0.8f, cx, cy - s * 0.25f)
                        path.cubicTo(cx + s * 0.4f, cy - s * 0.8f, cx + s, cy - s * 0.1f, cx, cy + s * 0.5f)
                        c.drawPath(path, p)
                    }
                    3 -> {
                        c.drawCircle(cx, cy, s * 0.7f, p)
                        c.drawCircle(cx + s * 0.05f, cy - s * 0.04f, s * 0.72f, p)
                    }
                    4 -> {
                        val path = Path()
                        path.moveTo(cx - s, cy)
                        for (k in 1..4) {
                            path.lineTo(cx - s + k * s * 0.5f, cy + if (k % 2 == 1) -s * 0.5f else s * 0.5f)
                        }
                        c.drawPath(path, p)
                    }
                    5 -> {
                        c.drawLine(cx - s * 0.6f, cy, cx + s * 0.6f, cy, p)
                        c.drawLine(cx, cy - s * 0.6f, cx, cy + s * 0.6f, p)
                    }
                    else -> {
                        val path = Path()
                        path.moveTo(cx - s, cy)
                        path.quadTo(cx - s * 0.5f, cy - s * 0.8f, cx, cy)
                        path.quadTo(cx + s * 0.5f, cy + s * 0.8f, cx + s, cy)
                        c.drawPath(path, p)
                    }
                }
                c.restore()
            }
        }
    }

    // ------------------------------------------------------------------
    // ۱۹) ماندالای خطی
    // ------------------------------------------------------------------
    private fun mandalaSketch(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFF9F5EC.toInt(), 0xFFEFE9DA.toInt()), a)
        val cx = fw / 2f
        val cy = fh / 2f
        val rr = min(fw, fh) * 0.46f
        val inkC = 0xFF2F4A63.toInt()
        val lw = max(1f, fw / 300f)
        for (k in 1..6) {
            c.drawCircle(cx, cy, rr * k / 6f, strokeP(inkC, lw, al(a, 0.25f)))
        }
        val tints = intArrayOf(0xFFE76F51.toInt(), 0xFF2A9D8F.toInt(), 0xFFE9C46A.toInt(), 0xFF457B9D.toInt())
        val rings = listOf(
            Triple(8, 0.30f, 0.12f),
            Triple(12, 0.52f, 0.11f),
            Triple(16, 0.74f, 0.10f),
            Triple(24, 0.94f, 0.07f)
        )
        for ((idx, ring) in rings.withIndex()) {
            val n = ring.first
            val pr = rr * ring.second
            val half = rr * ring.third * 0.5f
            for (i in 0 until n) {
                c.save()
                c.rotate(360f * i / n, cx, cy)
                val oval = RectF(cx - half, cy - pr - rr * 0.1f, cx + half, cy - pr + rr * 0.1f)
                c.drawOval(oval, fillP(tints[idx], al(a, 0.16f)))
                c.drawOval(oval, strokeP(inkC, lw, al(a, 0.7f)))
                c.restore()
            }
        }
        c.drawCircle(cx, cy, rr * 0.07f, fillP(inkC, al(a, 0.8f)))
        c.drawCircle(cx, cy, rr * 0.14f, strokeP(inkC, lw, al(a, 0.7f)))
    }

    // ------------------------------------------------------------------
    // ۲۰) مدادرنگی‌ها
    // ------------------------------------------------------------------
    private fun coloredPencils(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFEFE4CC.toInt(), 0xFFE2D3B3.toInt()), a)
        val cols = intArrayOf(
            0xFFE63946.toInt(), 0xFFF4A261.toInt(), 0xFFFFC300.toInt(), 0xFF52B788.toInt(),
            0xFF2A9D8F.toInt(), 0xFF2A9DF4.toInt(), 0xFF5E60CE.toInt(), 0xFF9D4EDD.toInt(), 0xFFEF476F.toInt()
        )
        val n = cols.size
        val pw = fw / n
        val gap = pw * 0.05f
        for (i in 0 until n) {
            val x = i * pw
            val top = fh * (0.16f + 0.05f * ((i * 5) % 4))
            val tipH = pw * 1.1f
            val l = x + gap
            val r = x + pw - gap
            val mid = (l + r) / 2f
            // بدنه
            c.drawRect(l, top + tipH, r, fh, fillP(cols[i], a))
            c.drawRect(l, top + tipH, l + (r - l) * 0.22f, fh, fillP(0xFFFFFFFF.toInt(), al(a, 0.25f)))
            c.drawRect(r - (r - l) * 0.2f, top + tipH, r, fh, fillP(0xFF000000.toInt(), al(a, 0.18f)))
            // چوبِ تراشیده
            val cone = Path()
            cone.moveTo(l, top + tipH)
            cone.lineTo(mid, top)
            cone.lineTo(r, top + tipH)
            cone.close()
            c.drawPath(cone, fillP(0xFFF1D3A1.toInt(), a))
            // مغزی رنگی
            val leadH = tipH * 0.38f
            val half = (r - l) / 2f * 0.38f
            val lead = Path()
            lead.moveTo(mid, top)
            lead.lineTo(mid - half, top + leadH)
            lead.lineTo(mid + half, top + leadH)
            lead.close()
            c.drawPath(lead, fillP(cols[i], a))
        }
        vignette(c, w, h, 0xFF6B5330.toInt(), al(a, 0.25f))
    }
}
