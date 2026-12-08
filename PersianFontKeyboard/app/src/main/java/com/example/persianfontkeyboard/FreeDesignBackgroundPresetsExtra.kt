package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * ۱۸ پس‌زمینهٔ آمادهٔ تازه برای طراحی آزاد.
 *
 * مثل بقیهٔ طرح‌ها کاملاً برداری و بدون فایل تصویری‌اند. فهرستشان به انتهای
 * [FreeDesignBackgroundPresets.all] اضافه شده و رسم‌شان از همان [FreeDesignBackgroundPresets.draw] می‌گذرد،
 * پس در انتخاب‌گر «طرح‌های آماده» پس‌زمینه خودکار نمایش داده می‌شوند.
 */
object FreeDesignBackgroundPresetsExtra {

    val presets: List<FreeDesignBackgroundPresets.Preset> = listOf(
        FreeDesignBackgroundPresets.Preset("mountain_dawn", AppLang.t("کوهستان سپیده", "Dawn mountain")),
        FreeDesignBackgroundPresets.Preset("snowfall_night", AppLang.t("برف شبانه", "Night snow")),
        FreeDesignBackgroundPresets.Preset("rain_window", AppLang.t("باران پشت پنجره", "Rain on the window")),
        FreeDesignBackgroundPresets.Preset("stained_glass", AppLang.t("شیشهٔ رنگی", "Stained glass")),
        FreeDesignBackgroundPresets.Preset("checker_pastel", AppLang.t("شطرنجی پاستلی", "Pastel checkers")),
        FreeDesignBackgroundPresets.Preset("diagonal_stripes", AppLang.t("راه‌راه مورب", "Diagonal stripes")),
        FreeDesignBackgroundPresets.Preset("wave_lines", AppLang.t("خطوط موجی", "Wavy lines")),
        FreeDesignBackgroundPresets.Preset("concentric_rings", AppLang.t("حلقه‌های هم‌مرکز", "Concentric rings")),
        FreeDesignBackgroundPresets.Preset("fireflies_forest", AppLang.t("شب‌تاب‌های جنگل", "Forest fireflies")),
        FreeDesignBackgroundPresets.Preset("ice_crystal", AppLang.t("بلور یخ", "Ice crystal")),
        FreeDesignBackgroundPresets.Preset("kilim_pattern", AppLang.t("گلیم", "Kilim")),
        FreeDesignBackgroundPresets.Preset("mosaic_squares", AppLang.t("موزاییک رنگی", "Colorful mosaic")),
        FreeDesignBackgroundPresets.Preset("circuit_board", AppLang.t("مدار الکترونیکی", "Electronic circuit")),
        FreeDesignBackgroundPresets.Preset("pastel_clouds", AppLang.t("ابرهای پاستلی", "Pastel clouds")),
        FreeDesignBackgroundPresets.Preset("pixel_gradient", AppLang.t("پیکسلی رنگی", "Colorful pixels")),
        FreeDesignBackgroundPresets.Preset("gold_lattice", AppLang.t("شبکهٔ الماسی طلایی", "Golden diamond grid")),
        FreeDesignBackgroundPresets.Preset("watercolor_wash", AppLang.t("لکه‌های آبرنگ", "Watercolor blots")),
        FreeDesignBackgroundPresets.Preset("sunset_palms", AppLang.t("غروب نخلستان", "Palm grove sunset"))
    )

    fun draw(c: Canvas, w: Int, h: Int, id: String, a: Int): Boolean {
        // شناسهٔ ترکیبی «طرح + جلوه» (مثل aurora~fx5): طرح پایه با جلوهٔ متحرک روی آن رسم می‌شود.
        // رسم طرح‌ها از FreeDesignBackgroundPresets.draw به اینجا می‌رسد و شناسهٔ ترکیبی را هیچ‌کدام از
        // طرح‌های پیشین نمی‌شناسند، پس این‌جا (بدون دست‌زدن به بوم) پشتیبانی می‌شود.
        if (FreeDesignBackgroundFx.drawComposed(c, w, h, id, a)) return true
        when (id) {
            "mountain_dawn" -> mountainDawn(c, w, h, a)
            "snowfall_night" -> snowfall(c, w, h, a)
            "rain_window" -> rainWindow(c, w, h, a)
            "stained_glass" -> stainedGlass(c, w, h, a)
            "checker_pastel" -> checkerPastel(c, w, h, a)
            "diagonal_stripes" -> diagonalStripes(c, w, h, a)
            "wave_lines" -> waveLines(c, w, h, a)
            "concentric_rings" -> concentricRings(c, w, h, a)
            "fireflies_forest" -> fireflies(c, w, h, a)
            "ice_crystal" -> iceCrystal(c, w, h, a)
            "kilim_pattern" -> kilim(c, w, h, a)
            "mosaic_squares" -> mosaic(c, w, h, a)
            "circuit_board" -> circuit(c, w, h, a)
            "pastel_clouds" -> pastelClouds(c, w, h, a)
            "pixel_gradient" -> pixelGradient(c, w, h, a)
            "gold_lattice" -> goldLattice(c, w, h, a)
            "watercolor_wash" -> watercolor(c, w, h, a)
            "sunset_palms" -> sunsetPalms(c, w, h, a)
            else -> return false
        }
        return true
    }

    // ---------------- ابزارهای مشترک ----------------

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

    private fun vRect(
        c: Canvas, left: Float, top: Float, right: Float, bottom: Float,
        colors: IntArray, a: Int, stops: FloatArray? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, top, 0f, bottom, colors, stops, Shader.TileMode.CLAMP)
        p.alpha = a.coerceIn(0, 255)
        c.drawRect(left, top, right, bottom, p)
    }

    private fun vGradient(c: Canvas, w: Int, h: Int, colors: IntArray, a: Int, stops: FloatArray? = null) =
        vRect(c, 0f, 0f, w.toFloat(), h.toFloat(), colors, a, stops)

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x, y, r.coerceAtLeast(1f),
            intArrayOf(color, (color and 0x00FFFFFF)), null, Shader.TileMode.CLAMP
        )
        p.alpha = a.coerceIn(0, 255)
        c.drawCircle(x, y, r, p)
    }

    // ۱) کوهستان سپیده
    private fun mountainDawn(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF2B1B5A.toInt(), 0xFFE0568B.toInt(), 0xFFFFB86B.toInt(), 0xFFFFE9B0.toInt()), a,
            floatArrayOf(0f, 0.45f, 0.75f, 1f))
        glow(c, fw * 0.7f, fh * 0.55f, fw * 0.38f, 0xFFFFF1B8.toInt(), (a * 0.9f).toInt())
        c.drawCircle(fw * 0.7f, fh * 0.55f, fw * 0.085f, fillP(0xFFFFFBE6.toInt(), a))
        val cols = intArrayOf(0xFF6B4B8F.toInt(), 0xFF4A3377.toInt(), 0xFF2E2158.toInt(), 0xFF1A1238.toInt())
        for (layer in 0 until 4) {
            val base = fh * (0.62f + layer * 0.1f)
            val amp = fh * (0.16f - layer * 0.025f)
            val rnd = Random(40 + layer)
            val path = Path()
            path.moveTo(0f, fh)
            var x = 0f
            while (x <= fw + fw / 10f) {
                val y = base - amp * (0.4f + 0.6f * rnd.nextFloat())
                path.lineTo(x, y)
                x += fw / 7f
            }
            path.lineTo(fw, fh); path.close()
            c.drawPath(path, fillP(cols[layer], a))
        }
    }

    // ۲) برف شبانه
    private fun snowfall(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF081A33.toInt(), 0xFF16385F.toInt(), 0xFF2B5C8A.toInt()), a)
        val rnd = Random(7)
        for (i in 0 until 140) {
            val x = rnd.nextFloat() * fw; val y = rnd.nextFloat() * fh
            val r = max(1.4f, fw / 110f) * (0.4f + rnd.nextFloat())
            c.drawCircle(x, y, r, fillP(0xFFFFFFFF.toInt(), (a * (0.35f + rnd.nextFloat() * 0.6f)).toInt()))
        }
        vRect(c, 0f, fh * 0.9f, fw, fh, intArrayOf(0x00FFFFFF, 0xFFE8F2FF.toInt()), a)
    }

    // ۳) باران پشت پنجره
    private fun rainWindow(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF3C4B5C.toInt(), 0xFF5F7387.toInt(), 0xFF8FA3B5.toInt()), a)
        glow(c, fw * 0.25f, fh * 0.3f, fw * 0.3f, 0xFFFFD27F.toInt(), (a * 0.35f).toInt())
        glow(c, fw * 0.75f, fh * 0.6f, fw * 0.25f, 0xFF7FD2FF.toInt(), (a * 0.3f).toInt())
        val rnd = Random(21)
        for (i in 0 until 70) {
            val x = rnd.nextFloat() * fw; val y = rnd.nextFloat() * fh
            val r = fw * (0.008f + rnd.nextFloat() * 0.016f)
            c.drawOval(x - r, y - r * 1.4f, x + r, y + r * 1.4f, fillP(0xFFFFFFFF.toInt(), (a * 0.22f).toInt()))
            c.drawOval(x - r * 0.45f, y - r * 0.9f, x + r * 0.1f, y - r * 0.2f, fillP(0xFFFFFFFF.toInt(), (a * 0.5f).toInt()))
            if (rnd.nextFloat() < 0.4f) {
                c.drawLine(x, y + r, x + (rnd.nextFloat() - 0.5f) * r, y + r * (3f + rnd.nextFloat() * 6f),
                    strokeP(0xFFFFFFFF.toInt(), max(1f, r * 0.35f), (a * 0.2f).toInt()))
            }
        }
    }

    // ۴) شیشهٔ رنگی
    private fun stainedGlass(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFF1A1020.toInt(), a))
        val cols = intArrayOf(0xFFD7263D.toInt(), 0xFFF46036.toInt(), 0xFFF2C14E.toInt(), 0xFF2E86AB.toInt(),
            0xFF1B998B.toInt(), 0xFF6A4C93.toInt(), 0xFF3D348B.toInt())
        val n = 6
        val cw = fw / n; val ch = cw
        val rnd = Random(3)
        val rows = (fh / ch).toInt() + 2
        val pts = Array(rows + 1) { r -> Array(n + 1) { q ->
            val jx = if (q == 0 || q == n) 0f else (rnd.nextFloat() - 0.5f) * cw * 0.5f
            val jy = (rnd.nextFloat() - 0.5f) * ch * 0.5f
            floatArrayOf(q * cw + jx, r * ch + jy)
        } }
        val lead = strokeP(0xFF0D0812.toInt(), max(2f, fw / 130f), a)
        for (r in 0 until rows) for (q in 0 until n) {
            val p00 = pts[r][q]; val p10 = pts[r][q + 1]; val p01 = pts[r + 1][q]; val p11 = pts[r + 1][q + 1]
            val t1 = Path().apply { moveTo(p00[0], p00[1]); lineTo(p10[0], p10[1]); lineTo(p01[0], p01[1]); close() }
            val t2 = Path().apply { moveTo(p10[0], p10[1]); lineTo(p11[0], p11[1]); lineTo(p01[0], p01[1]); close() }
            c.drawPath(t1, fillP(cols[rnd.nextInt(cols.size)], (a * 0.85f).toInt()))
            c.drawPath(t2, fillP(cols[rnd.nextInt(cols.size)], (a * 0.85f).toInt()))
            c.drawPath(t1, lead); c.drawPath(t2, lead)
        }
    }

    // ۵) شطرنجی پاستلی
    private fun checkerPastel(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        val s = fw / 8f
        val c1 = 0xFFFFE3EC.toInt(); val c2 = 0xFFD9F1FF.toInt()
        var r = 0; var y = 0f
        while (y < fh) {
            var q = 0; var x = 0f
            while (x < fw) {
                c.drawRect(x, y, x + s, y + s, fillP(if ((r + q) % 2 == 0) c1 else c2, a))
                x += s; q++
            }
            y += s; r++
        }
    }

    // ۶) راه‌راه مورب
    private fun diagonalStripes(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFFFFF4D6.toInt(), a))
        val cols = intArrayOf(0xFFFF8A65.toInt(), 0xFF4DB6AC.toInt(), 0xFFFFD54F.toInt())
        val sw = fw / 9f
        var i = -((fh / sw).toInt() + 2)
        var k = 0
        while (i * sw < fw + fh) {
            val p = Path()
            val x0 = i * sw
            p.moveTo(x0, 0f); p.lineTo(x0 + sw * 0.5f, 0f)
            p.lineTo(x0 + sw * 0.5f + fh, fh); p.lineTo(x0 + fh, fh); p.close()
            c.drawPath(p, fillP(cols[k % cols.size], (a * 0.9f).toInt()))
            i++; k++
        }
    }

    // ۷) خطوط موجی
    private fun waveLines(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF0B1F3A.toInt(), 0xFF133C6B.toInt()), a)
        val lines = 26
        val pi = PI.toFloat()
        for (l in 0 until lines) {
            val t = l / (lines - 1f)
            val baseY = fh * (0.05f + 0.9f * t)
            val col = if (l % 2 == 0) 0xFF4FC3F7.toInt() else 0xFF80DEEA.toInt()
            val path = Path()
            var x = 0f
            while (x <= fw) {
                val y = baseY + sin(x / fw * 2f * pi * 2f + t * 5f) * fh * 0.03f * (0.4f + t)
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += fw / 60f
            }
            c.drawPath(path, strokeP(col, max(1.4f, fw / 230f), (a * (0.25f + 0.55f * t)).toInt()))
        }
    }

    // ۸) حلقه‌های هم‌مرکز
    private fun concentricRings(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFF1C0F36.toInt(), a))
        val cx = fw / 2f; val cy = fh / 2f
        val maxR = Math.hypot(cx.toDouble(), cy.toDouble()).toFloat()
        val cols = intArrayOf(0xFFFF4D8D.toInt(), 0xFFFF9A3D.toInt(), 0xFFFFE14D.toInt(), 0xFF3DDC97.toInt(), 0xFF3DA9FF.toInt(), 0xFF9A5BFF.toInt())
        var r = maxR; var k = 0
        val step = maxR / 16f
        while (r > 0f) {
            c.drawCircle(cx, cy, r, strokeP(cols[k % cols.size], step * 0.5f, (a * 0.85f).toInt()))
            r -= step; k++
        }
    }

    // ۹) شب‌تاب‌های جنگل
    private fun fireflies(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF03150F.toInt(), 0xFF0B2E1F.toInt(), 0xFF041A12.toInt()), a)
        val rnd = Random(77)
        for (i in 0 until 9) {
            val x = rnd.nextFloat() * fw
            val tw = fw * (0.03f + rnd.nextFloat() * 0.04f)
            c.drawRect(x, 0f, x + tw, fh, fillP(0xFF020B07.toInt(), (a * 0.7f).toInt()))
        }
        for (i in 0 until 34) {
            val x = rnd.nextFloat() * fw; val y = rnd.nextFloat() * fh
            val r = fw * (0.02f + rnd.nextFloat() * 0.05f)
            glow(c, x, y, r, 0xFFCFFF5E.toInt(), (a * 0.8f).toInt())
            c.drawCircle(x, y, max(1.5f, r * 0.14f), fillP(0xFFFFFFE0.toInt(), a))
        }
    }

    // ۱۰) بلور یخ
    private fun iceCrystal(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFEAF7FF.toInt(), 0xFFBFE3FA.toInt(), 0xFF8FC7EE.toInt()), a)
        val rnd = Random(12)
        val pi = PI.toFloat()
        for (i in 0 until 7) {
            val cx = rnd.nextFloat() * fw; val cy = rnd.nextFloat() * fh
            val r = fw * (0.1f + rnd.nextFloat() * 0.16f)
            val p = strokeP(0xFFFFFFFF.toInt(), max(1.5f, r * 0.045f), (a * 0.85f).toInt())
            for (k in 0 until 6) {
                val ang = pi / 3f * k
                val ex = cx + cos(ang) * r; val ey = cy + sin(ang) * r
                c.drawLine(cx, cy, ex, ey, p)
                for (s in floatArrayOf(0.45f, 0.75f)) {
                    val bx = cx + cos(ang) * r * s; val by = cy + sin(ang) * r * s
                    val bl = r * 0.22f
                    c.drawLine(bx, by, bx + cos(ang + 0.9f) * bl, by + sin(ang + 0.9f) * bl, p)
                    c.drawLine(bx, by, bx + cos(ang - 0.9f) * bl, by + sin(ang - 0.9f) * bl, p)
                }
            }
        }
    }

    // ۱۱) گلیم
    private fun kilim(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFF5A1A14.toInt(), a))
        val cols = intArrayOf(0xFFE0A526.toInt(), 0xFFC2452D.toInt(), 0xFF1F6F78.toInt(), 0xFFF2E3C2.toInt(), 0xFF2B2B5E.toInt())
        val cell = fw / 7f
        var row = 0; var y = 0f
        while (y < fh) {
            var q = 0; var x = 0f
            while (x < fw) {
                val cx = x + cell / 2f; val cy = y + cell / 2f
                val d = Path().apply {
                    moveTo(cx, cy - cell * 0.46f); lineTo(cx + cell * 0.46f, cy)
                    lineTo(cx, cy + cell * 0.46f); lineTo(cx - cell * 0.46f, cy); close()
                }
                c.drawPath(d, fillP(cols[(row + q) % cols.size], a))
                val d2 = Path().apply {
                    moveTo(cx, cy - cell * 0.22f); lineTo(cx + cell * 0.22f, cy)
                    lineTo(cx, cy + cell * 0.22f); lineTo(cx - cell * 0.22f, cy); close()
                }
                c.drawPath(d2, fillP(cols[(row + q + 2) % cols.size], a))
                x += cell; q++
            }
            c.drawRect(0f, y + cell - cell * 0.04f, fw, y + cell, fillP(0xFFF2E3C2.toInt(), (a * 0.7f).toInt()))
            y += cell; row++
        }
    }

    // ۱۲) موزاییک رنگی
    private fun mosaic(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFFF3EEE6.toInt(), a))
        val cols = intArrayOf(0xFF264653.toInt(), 0xFF2A9D8F.toInt(), 0xFFE9C46A.toInt(), 0xFFF4A261.toInt(), 0xFFE76F51.toInt())
        val s = fw / 12f
        val gap = s * 0.08f
        val rnd = Random(9)
        var y = 0f
        while (y < fh) {
            var x = 0f
            while (x < fw) {
                c.drawRect(x + gap, y + gap, x + s - gap, y + s - gap, fillP(cols[rnd.nextInt(cols.size)], a))
                x += s
            }
            y += s
        }
    }

    // ۱۳) مدار الکترونیکی
    private fun circuit(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF05261B.toInt(), 0xFF0A3D2B.toInt()), a)
        val rnd = Random(31)
        val g = fw / 14f
        val trace = strokeP(0xFF3DFFA2.toInt(), max(1.6f, fw / 220f), (a * 0.7f).toInt())
        for (i in 0 until 42) {
            var x = (rnd.nextInt(15)) * g
            var y = (rnd.nextInt((fh / g).toInt() + 1)) * g
            val p = Path(); p.moveTo(x, y)
            for (s in 0 until 3) {
                if (rnd.nextBoolean()) x += (rnd.nextInt(5) - 2) * g else y += (rnd.nextInt(5) - 2) * g
                p.lineTo(x, y)
            }
            c.drawPath(p, trace)
            c.drawCircle(x, y, g * 0.17f, strokeP(0xFF9CFFD6.toInt(), max(1.6f, fw / 200f), (a * 0.9f).toInt()))
        }
    }

    // ۱۴) ابرهای پاستلی
    private fun pastelClouds(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFFB9DDFF.toInt(), 0xFFFFD9EC.toInt(), 0xFFFFF0D2.toInt()), a)
        val rnd = Random(55)
        for (i in 0 until 6) {
            val cx = rnd.nextFloat() * fw; val cy = fh * (0.1f + 0.8f * rnd.nextFloat())
            val u = fw * (0.07f + rnd.nextFloat() * 0.05f)
            val p = fillP(0xFFFFFFFF.toInt(), (a * 0.85f).toInt())
            c.drawCircle(cx, cy, u, p)
            c.drawCircle(cx - u * 1.1f, cy + u * 0.25f, u * 0.75f, p)
            c.drawCircle(cx + u * 1.1f, cy + u * 0.25f, u * 0.8f, p)
            c.drawCircle(cx + u * 0.3f, cy - u * 0.55f, u * 0.7f, p)
            c.drawRect(cx - u * 1.6f, cy + u * 0.25f, cx + u * 1.7f, cy + u * 0.95f, p)
        }
    }

    // ۱۵) پیکسلی رنگی
    private fun pixelGradient(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        val s = fw / 16f
        val rnd = Random(4)
        val cols = intArrayOf(0xFF7B2FF7.toInt(), 0xFFF107A3.toInt(), 0xFFFF6B6B.toInt(), 0xFFFFC93C.toInt())
        var y = 0f
        while (y < fh) {
            val t = (y / fh).coerceIn(0f, 0.999f) * (cols.size - 1)
            val i = t.toInt(); val f = t - i
            var x = 0f
            while (x < fw) {
                val pick = if (rnd.nextFloat() < f) cols[i + 1] else cols[i]
                c.drawRect(x, y, x + s, y + s, fillP(pick, a))
                x += s
            }
            y += s
        }
    }

    // ۱۶) شبکهٔ الماسی طلایی
    private fun goldLattice(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF14100A.toInt(), 0xFF2B2111.toInt(), 0xFF14100A.toInt()), a)
        val s = fw / 6f
        val line = strokeP(0xFFE3B84A.toInt(), max(1.6f, fw / 200f), (a * 0.85f).toInt())
        var i = -((fh / s).toInt() + 2)
        while (i * s < fw + fh) {
            c.drawLine(i * s, 0f, i * s + fh, fh, line)
            c.drawLine(i * s + fh, 0f, i * s, fh, line)
            i++
        }
        var y = 0f
        while (y < fh + s) {
            var x = 0f
            while (x < fw + s) {
                c.drawCircle(x, y, max(2f, s * 0.045f), fillP(0xFFFFE08A.toInt(), a))
                x += s
            }
            y += s
        }
    }

    // ۱۷) لکه‌های آبرنگ
    private fun watercolor(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        c.drawRect(0f, 0f, fw, fh, fillP(0xFFFFFBF4.toInt(), a))
        val cols = intArrayOf(0xFFFF8FAB.toInt(), 0xFF8FD3FF.toInt(), 0xFFFFD98F.toInt(), 0xFFB8F2C0.toInt(), 0xFFC9A8FF.toInt())
        val rnd = Random(61)
        for (i in 0 until 12) {
            val x = rnd.nextFloat() * fw; val y = rnd.nextFloat() * fh
            val r = fw * (0.18f + rnd.nextFloat() * 0.22f)
            glow(c, x, y, r, cols[rnd.nextInt(cols.size)], (a * 0.6f).toInt())
        }
    }

    // ۱۸) غروب نخلستان
    private fun sunsetPalms(c: Canvas, w: Int, h: Int, a: Int) {
        val fw = w.toFloat(); val fh = h.toFloat()
        vGradient(c, w, h, intArrayOf(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFFFFAF7B.toInt()), a,
            floatArrayOf(0f, 0.55f, 1f))
        c.drawCircle(fw * 0.5f, fh * 0.62f, fw * 0.16f, fillP(0xFFFFE9A8.toInt(), a))
        c.drawRect(0f, fh * 0.82f, fw, fh, fillP(0xFF1A0F1F.toInt(), a))
        val pi = PI.toFloat()
        for (k in 0 until 3) {
            val bx = fw * (0.18f + 0.32f * k)
            val top = fh * (0.4f + 0.05f * (k % 2))
            val trunk = Path().apply {
                moveTo(bx - fw * 0.008f, fh * 0.84f)
                quadTo(bx + fw * 0.03f, (fh * 0.84f + top) / 2f, bx, top)
                lineTo(bx + fw * 0.012f, top)
                quadTo(bx + fw * 0.045f, (fh * 0.84f + top) / 2f, bx + fw * 0.008f, fh * 0.84f)
                close()
            }
            c.drawPath(trunk, fillP(0xFF1A0F1F.toInt(), a))
            for (l in 0 until 7) {
                val ang = pi * (1.05f + 0.9f * l / 6f)
                val len = fw * 0.13f
                val ex = bx + cos(ang) * len
                val ey = top + sin(ang) * len * 0.7f + len * 0.25f
                val leaf = Path().apply {
                    moveTo(bx, top)
                    quadTo((bx + ex) / 2f, top - len * 0.35f, ex, ey)
                    quadTo((bx + ex) / 2f, top - len * 0.05f, bx, top)
                }
                c.drawPath(leaf, fillP(0xFF1A0F1F.toInt(), a))
            }
        }
    }
}
