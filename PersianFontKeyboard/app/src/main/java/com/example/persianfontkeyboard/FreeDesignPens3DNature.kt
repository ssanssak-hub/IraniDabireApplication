package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ۱۳ قلم سه‌بعدی متحرک «طبیعت و افکت» (شناسه‌ها با anim_3d_n_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است):
 * رعد و برق، غبار، کهکشان، مه، آتش، جرقه، باران، برف، فشفشه و حباب؛ به‌اضافهٔ برگ درخت،
 * شاخهٔ درخت (بدون برگ) و شاخهٔ درخت (با برگ). باران، برگ و شاخه از [FreeDesignNatureArt] کشیده می‌شوند.
 *
 * عمق سه‌بعدی با لایه‌های جلو/عقب (اندازه و شفافیت بر اساس عمق)، سایه، سایه‌روشن کروی و
 * چرخش واقعی ذرات در فضا (کهکشان و فشفشه) ساخته می‌شود. همهٔ حرکت‌ها از ساعت انیمیشن
 * [FreeDesignPens.animSeconds] می‌آید و موقعیت هر ذره با یک تابع تصادفی قطعی (بدون Random) محاسبه
 * می‌شود؛ پس شکل هر فریم پایدار است و هنگام ضبط GIF/ویدیو هم تکرارپذیر می‌ماند.
 *
 * از طریق [FreeDesignPens3DMore] به بوم و پیش‌نمایش نوار قلم وصل می‌شود.
 */
object FreeDesignPens3DNature {

    private val TAU: Float = (PI * 2.0).toFloat()

    class Spec(val id: String, val title: String, val color: Int, val color2: Int, val variant: Int)

    private fun sp(id: String, title: String, c1: Long, c2: Long, v: Int) =
        Spec("anim_3d_n_$id", title, c1.toInt(), c2.toInt(), v)

    val specs: List<Spec> = listOf(
        sp("lightning", AppLang.t("رعد و برق", "Thunder and lightning"), 0xFF82B1FF, 0xFFFFFFFF, 0),
        sp("dust", AppLang.t("غبار", "Dust"), 0xFFD7B98E, 0xFFFFF3D6, 1),
        sp("galaxy", AppLang.t("کهکشان", "Galaxy"), 0xFF536DFE, 0xFFFFD180, 2),
        sp("fog", AppLang.t("مه", "Fog"), 0xFF90A4AE, 0xFFECEFF1, 3),
        sp("fire", AppLang.t("آتش", "Fire"), 0xFFFF3D00, 0xFFFFEA00, 4),
        sp("sparks", AppLang.t("جرقه", "Spark"), 0xFFFF9100, 0xFFFFEE58, 5),
        sp("rain", AppLang.t("باران", "Rain"), 0xFF4FC3F7, 0xFFB0BEC5, 6),
        sp("snow", AppLang.t("برف", "Snow"), 0xFFE1F5FE, 0xFF81D4FA, 7),
        sp("fireworks", AppLang.t("فشفشه", "Sparkler"), 0xFFFF4081, 0xFFFFD740, 8),
        sp("bubbles", AppLang.t("حباب", "Bubble"), 0xFF80DEEA, 0xFFB388FF, 9),
        sp("leaf", AppLang.t("برگ درخت", "Tree leaf"), 0xFF43A047, 0xFFAED581, 10),
        sp("branch", AppLang.t("شاخهٔ درخت (بدون برگ)", "Tree branch (bare)"), 0xFF795548, 0xFF8D6E63, 11),
        sp("branch_leafy", AppLang.t("شاخهٔ درخت (با برگ)", "Tree branch (with leaves)"), 0xFF6D4C41, 0xFF4CAF50, 12),
        sp("snow_cloud", AppLang.t("برف‌بار", "Snowfall"), 0xFFB3E5FC, 0xFFCFD8DC, 13),
        sp("blossom", AppLang.t("شاخهٔ شکوفه", "Blossom branch"), 0xFFF48FB1, 0xFF66BB6A, 14),
        sp("autumn", AppLang.t("شاخهٔ پاییزی", "Autumn branch"), 0xFF6D4C41, 0xFFE65100, 15),
        sp("storm_rain", AppLang.t("باران و صاعقه", "Rain and lightning"), 0xFF64B5F6, 0xFF90A4AE, 16),
        sp("wind_leaves", AppLang.t("باد و برگ‌ها", "Wind and leaves"), 0xFF66BB6A, 0xFFAED581, 17)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t("سه‌بعدی: ${it.title}", "3D: ${it.title}"), PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- ابزارها

    /** عدد تصادفی قطعی در بازهٔ [0,1) برای ذرهٔ i و ویژگی k. */
    private fun rnd(i: Int, k: Int): Float {
        var x = i * 374761393 + k * 668265263 + 0x1B873593
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777216f
    }

    private fun fract(x: Float): Float = x - floor(x)

    private fun stroke(c: Int, a: Int, w: Float, cap: Paint.Cap = Paint.Cap.ROUND) = FreeDesignPens3D.stroke(c, a, w, cap)
    private fun shade(c: Int, v: Float, s: Float = 1f) = FreeDesignPens3D.shade(c, v, s)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun newFill(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun newLine(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        if (r <= 0.5f || a <= 0) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(x, y, r, intArrayOf(withA(c, a), withA(c, 0)), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, p)
    }

    private fun sphereBall(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x - r * 0.35f, y - r * 0.4f, r * 1.5f,
            intArrayOf(shade(c, 1.25f, 0.6f), c, shade(c, 0.45f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        p.alpha = a.coerceIn(0, 255)
        canvas.drawCircle(x, y, r, p)
    }

    // ---------------------------------------------------------------- رسم اصلی و پیش‌نمایش

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int) {
        if (pts.isEmpty()) return
        val spec = byId[pen.id] ?: return
        drawSpec(canvas, pts, spec, color, size, a, FreeDesignPens.animSeconds(), FreeDesignPens.isLive())
    }

    /** پیش‌نمایش نوار قلم: همان رسم واقعی روی یک مسیر موج‌دار کوتاه، همیشه زنده. */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, timeSec: Float) {
        val spec = byId[pen.id] ?: return
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.62f + sin(u * PI.toFloat() * 1.6f) * h * 0.1f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        drawSpec(canvas, pts, spec, spec.color, h * 0.14f, 255, timeSec, true)
        canvas.restore()
    }

    private fun drawSpec(canvas: Canvas, pts: List<StrokePoint>, spec: Spec, color: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val multi = color == spec.color
        val c2 = if (multi) spec.color2 else hueShift(color, 40f)
        // در حالت ثابت (بدون انیمیشن) یک لحظهٔ زیبا از حرکت نمایش داده می‌شود
        val ph = if (live) t else 1.7f
        when (spec.variant) {
            0 -> drawLightning(canvas, pts, color, c2, size, a, ph, live)
            1 -> drawDust(canvas, pts, color, c2, size, a, ph)
            2 -> drawGalaxy(canvas, pts, color, c2, size, a, ph)
            3 -> drawFog(canvas, pts, color, c2, size, a, ph)
            4 -> drawFire(canvas, pts, color, c2, size, a, ph)
            5 -> drawSparks(canvas, pts, color, c2, size, a, ph)
            6 -> drawRain(canvas, pts, color, c2, size, a, ph)
            7 -> drawSnow(canvas, pts, color, c2, size, a, ph)
            8 -> drawFireworks(canvas, pts, color, c2, size, a, ph, multi)
            10 -> FreeDesignNatureArt.leaves(canvas, pts, color, c2, size, a, ph, true)
            11 -> FreeDesignNatureArt.branch(canvas, pts, color, color, size, a, ph, true, false)
            12 -> FreeDesignNatureArt.branch(canvas, pts, color, c2, size, a, ph, true, true)
            13 -> FreeDesignNatureArt.rain(canvas, pts, color, c2, size, a, ph, true, FreeDesignNatureArt.MODE_SNOW)
            14 -> FreeDesignNatureArt.branch(canvas, pts, 0xFF5D4037.toInt(), 0xFF66BB6A.toInt(), size, a, ph, true, true, 1, color, false)
            15 -> FreeDesignNatureArt.branch(canvas, pts, color, c2, size, a, ph, true, true, 3, 0, true)
            16 -> FreeDesignNatureArt.rain(canvas, pts, color, c2, size, a, ph, true, FreeDesignNatureArt.MODE_STORM)
            17 -> FreeDesignNatureArt.windLeaves(canvas, pts, color, c2, size, a, ph, true)
            else -> drawBubbles(canvas, pts, color, c2, size, a, ph)
        }
    }

    // ================================================================ رعد و برق

    private fun drawLightning(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.9f, 260))
        if (fr.size < 2) {
            val p = pts[0]
            glow(canvas, p.x, p.y, size * 2.2f, c1, (a * 0.6f).toInt())
            glow(canvas, p.x, p.y, size * 0.8f, Color.WHITE, a)
            return
        }
        // شکل صاعقه ۱۶ بار در ثانیه عوض می‌شود و گاهی فلاش شدید می‌زند
        val tick = if (live) (ph * 16f).toInt() else 3
        val flash = if (live) {
            if (sin(ph * 6.3f) > 0.82f) 1f else 0.6f + 0.2f * sin(ph * 3.1f)
        } else 0.9f
        val n = fr.size
        val px = FloatArray(n)
        val py = FloatArray(n)
        for (i in 0 until n) {
            val f = fr[i]
            val edge = if (i == 0 || i == n - 1) 0f else 1f
            val off = (rnd(i + tick * 131, 1) - 0.5f) * size * 1.5f * edge
            px[i] = f.x - sin(f.ang) * off
            py[i] = f.y + cos(f.ang) * off
        }
        val path = Path()
        path.moveTo(px[0], py[0])
        for (i in 1 until n) path.lineTo(px[i], py[i])
        val w = max(1f, size * 0.5f)

        // سایهٔ عمق (صاعقه روی صفحهٔ عقب‌تر)
        canvas.save()
        canvas.translate(size * 0.3f, size * 0.4f)
        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.18f).toInt(), w))
        canvas.restore()
        // هالهٔ نورانی
        canvas.drawPath(path, stroke(c1, (a * 0.07f * flash).toInt(), w * 5f))
        canvas.drawPath(path, stroke(c1, (a * 0.14f * flash).toInt(), w * 3.2f))
        canvas.drawPath(path, stroke(c1, (a * 0.4f * flash).toInt(), w * 1.7f))
        canvas.drawPath(path, stroke(c2, (a * 0.85f).toInt(), w * 0.9f))
        canvas.drawPath(path, stroke(Color.WHITE, (a * (0.7f + 0.3f * flash)).toInt(), max(1f, w * 0.4f)))

        // انشعاب‌ها
        var i = 2
        while (i < n - 2) {
            if (rnd(i, 7) > 0.5f) {
                val dir = if (rnd(i, 8) > 0.5f) 1f else -1f
                var ang = fr[i].ang + dir * (0.5f + rnd(i + tick * 17, 9) * 0.8f)
                var bx = px[i]
                var by = py[i]
                val bp = Path()
                bp.moveTo(bx, by)
                for (s in 0 until 3) {
                    ang += (rnd(i * 5 + s + tick * 29, 3) - 0.5f) * 1.1f
                    val l = size * (0.9f - s * 0.2f)
                    bx += cos(ang) * l
                    by += sin(ang) * l
                    bp.lineTo(bx, by)
                }
                canvas.drawPath(bp, stroke(c1, (a * 0.35f * flash).toInt(), w * 0.9f))
                canvas.drawPath(bp, stroke(Color.WHITE, (a * 0.85f * flash).toInt(), max(1f, w * 0.3f)))
            }
            i += 3
        }
        // برخورد در انتهای صاعقه
        glow(canvas, px[n - 1], py[n - 1], size * 2.2f, c2, (a * 0.5f * flash).toInt())
        glow(canvas, px[0], py[0], size * 1.4f, c1, (a * 0.35f * flash).toInt())
    }

    // ================================================================ غبار

    private fun drawDust(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        canvas.drawPath(path, stroke(c1, (a * 0.07f).toInt(), size * 2.4f))
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.55f, 220))
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            for (k in 0 until 4) {
                val u = fract(ph * 0.22f + rnd(i, k))
                val z = rnd(i, k + 20) // عمق: ۰ دور، ۱ نزدیک
                val x = f.x + (rnd(i, k + 40) - 0.5f) * size * 3.2f +
                    sin(ph * 0.9f + rnd(i, k + 60) * TAU) * size * 0.7f * (0.4f + z)
                val y = f.y - u * size * 3.2f * (0.5f + z) + (rnd(i, k + 80) - 0.5f) * size
                val fade = sin(u * PI.toFloat())
                val r = size * (0.07f + 0.2f * z)
                val col = if (rnd(i, k + 100) > 0.5f) c1 else c2
                val al = (a * fade * (0.2f + 0.55f * z)).toInt()
                fp.color = withA(col, al)
                canvas.drawCircle(x, y, r, fp)
                if (z > 0.75f) glow(canvas, x, y, r * 3f, col, (al * 0.35f).toInt())
            }
        }
    }

    // ================================================================ کهکشان

    private fun drawGalaxy(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.95f, 110))
        val rad = size * 1.25f
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            glow(canvas, f.x, f.y, rad * 1.25f, c1, (a * 0.16f).toInt())
            val spin = ph * 0.8f + i * 0.7f
            for (s in 0 until 14) {
                val rr = sqrt(rnd(i, s))
                val r = rad * rr
                val th = (s % 2) * PI.toFloat() + rr * 3.2f + spin + rnd(i, s + 30) * 0.5f
                // دیسک مایل: محور عمودی فشرده می‌شود و ستاره‌های جلویی روشن‌تر و بزرگ‌ترند
                val sx = f.x + cos(th) * r
                val sy = f.y + sin(th) * r * 0.42f
                val zf = 0.6f + 0.4f * sin(th)
                val tw = 0.6f + 0.4f * sin(ph * 3f + rnd(i, s + 60) * TAU)
                val col = if (rr > 0.55f) c1 else c2
                fp.color = withA(col, (a * zf * tw).toInt())
                canvas.drawCircle(sx, sy, max(0.6f, size * (0.04f + 0.09f * zf)), fp)
            }
            sphereBall(canvas, f.x, f.y, size * 0.16f, c2, a)
            glow(canvas, f.x, f.y, size * 0.5f, Color.WHITE, (a * 0.7f).toInt())
        }
    }

    // ================================================================ مه

    private fun drawFog(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.8f, 80))
        val back = shade(c1, 0.7f)
        for ((i, f) in fr.withIndex()) {
            // لایهٔ عقب: تیره‌تر و بزرگ‌تر
            val bx = f.x + sin(ph * 0.5f + i * 0.9f) * size * 0.8f
            val by = f.y + cos(ph * 0.4f + i * 1.3f) * size * 0.5f
            glow(canvas, bx, by, size * (2.2f + 1.2f * rnd(i, 1)), back, (a * 0.16f).toInt())
            // لایهٔ جلو: روشن‌تر و کوچک‌تر
            val fx = f.x + cos(ph * 0.6f + i * 1.7f) * size * 1.0f
            val fy = f.y - size * 0.4f + sin(ph * 0.5f + i * 0.8f) * size * 0.4f
            glow(canvas, fx, fy, size * (1.4f + 0.9f * rnd(i, 2)), c2, (a * 0.18f).toInt())
        }
    }

    // ================================================================ آتش

    private fun flame(canvas: Canvas, p: Path, paint: Paint, x: Float, y: Float, bw: Float, h: Float, sway: Float, col: Int, a: Int) {
        p.reset()
        p.moveTo(x - bw, y)
        p.quadTo(x - bw * 1.15f, y - h * 0.55f, x + sway, y - h)
        p.quadTo(x + bw * 1.15f, y - h * 0.55f, x + bw, y)
        p.quadTo(x, y + bw * 0.7f, x - bw, y)
        p.close()
        paint.color = withA(col, a)
        canvas.drawPath(p, paint)
    }

    private fun drawFire(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val mid = hueShift(c1, 22f)
        canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(c1, (a * 0.12f).toInt(), size * 1.8f))
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.55f, 200))
        val fp = newFill()
        val p = Path()
        for ((i, f) in fr.withIndex()) {
            val fl = ph * 9f + i * 1.7f
            val h = size * (1.5f + 1.1f * rnd(i, 3)) * (0.85f + 0.15f * sin(fl))
            val bw = size * 0.38f
            val sway = sin(fl * 0.7f) * size * 0.35f
            glow(canvas, f.x, f.y - h * 0.3f, h * 0.9f, c1, (a * 0.12f).toInt())
            flame(canvas, p, fp, f.x, f.y, bw, h, sway, c1, (a * 0.85f).toInt())
            flame(canvas, p, fp, f.x, f.y, bw * 0.7f, h * 0.75f, sway * 0.8f, mid, (a * 0.9f).toInt())
            flame(canvas, p, fp, f.x, f.y, bw * 0.45f, h * 0.5f, sway * 0.6f, c2, a)
            flame(canvas, p, fp, f.x, f.y, bw * 0.22f, h * 0.28f, sway * 0.4f, Color.WHITE, (a * 0.9f).toInt())
            // جرقهٔ معلق که بالا می‌رود
            val u = fract(ph * 0.7f + rnd(i, 5))
            val ex = f.x + sin(ph * 2f + rnd(i, 6) * TAU) * size * 0.6f
            val ey = f.y - u * size * 4.5f
            fp.color = withA(c2, (a * (1f - u)).toInt())
            canvas.drawCircle(ex, ey, max(0.6f, size * 0.07f * (1f - u * 0.6f)), fp)
        }
    }

    // ================================================================ جرقه

    private fun drawSparks(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.6f, 140))
        val lp = newLine()
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            for (k in 0 until 3) {
                val u = fract(ph * 1.1f + rnd(i, k))
                val ang = (-PI / 2.0).toFloat() + (rnd(i, k + 10) - 0.5f) * 2.8f
                val spd = size * (2.2f + 3.2f * rnd(i, k + 20))
                val z = rnd(i, k + 30)
                val vx = cos(ang) * spd
                val vy = sin(ang) * spd
                val u0 = max(0f, u - 0.07f)
                val x = f.x + vx * u
                val y = f.y + vy * u + size * 5f * u * u
                val x0 = f.x + vx * u0
                val y0 = f.y + vy * u0 + size * 5f * u0 * u0
                val hot = 1f - u
                val col = if (hot > 0.6f) Color.WHITE else if (hot > 0.3f) c2 else c1
                lp.color = withA(col, (a * hot).toInt())
                lp.strokeWidth = max(0.8f, size * (0.06f + 0.1f * z) * hot + 0.5f)
                canvas.drawLine(x0, y0, x, y, lp)
                if (hot > 0.5f) {
                    fp.color = withA(Color.WHITE, (a * hot).toInt())
                    canvas.drawCircle(x, y, max(0.6f, size * 0.06f * (0.5f + z)), fp)
                }
            }
        }
    }

    // ================================================================ باران

    /** باران: ابر نامنظم و حجم‌دار (نه دایره‌های کروی) + قطره‌های عمق‌دار؛ از موتور مشترک می‌آید. */
    private fun drawRain(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        FreeDesignNatureArt.rain(canvas, pts, c1, c2, size, a, ph, true)
    }

    // ================================================================ برف

    private fun drawSnow(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        canvas.drawPath(path, stroke(c2, (a * 0.2f).toInt(), size * 1.1f))
        canvas.drawPath(path, stroke(c1, (a * 0.5f).toInt(), max(1f, size * 0.28f)))
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.7f, 160))
        val lp = newLine()
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            for (k in 0 until 3) {
                val u = fract(ph * 0.22f + rnd(i, k))
                val z = rnd(i, k + 10)
                val x = f.x + sin(ph * 1.3f + rnd(i, k + 20) * TAU) * size * 0.9f + (rnd(i, k + 30) - 0.5f) * size * 1.6f
                val y = f.y + u * size * 5f - size
                val fade = sin(u * PI.toFloat())
                val al = (a * fade * (0.45f + 0.5f * z)).toInt()
                if (z > 0.7f) {
                    // بلور شش‌پر چرخان
                    val r = size * (0.3f + 0.2f * z)
                    val rot = ph * 0.6f + rnd(i, k + 40) * TAU
                    lp.color = withA(Color.WHITE, al)
                    lp.strokeWidth = max(0.7f, size * 0.05f)
                    for (j in 0 until 3) {
                        val ang = rot + j * PI.toFloat() / 3f
                        val dx = cos(ang) * r
                        val dy = sin(ang) * r
                        canvas.drawLine(x - dx, y - dy, x + dx, y + dy, lp)
                    }
                } else {
                    val r = size * (0.1f + 0.3f * z)
                    glow(canvas, x, y, r * 2.2f, c2, (al * 0.3f).toInt())
                    fp.color = withA(Color.WHITE, al)
                    canvas.drawCircle(x, y, r, fp)
                }
            }
        }
    }

    // ================================================================ فشفشه

    private fun drawFireworks(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float, multi: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 5f, 14))
        val period = 1.9f
        val lp = newLine()
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            val u = fract(ph / period + rnd(i, 1))
            val e = 1f - (1f - u) * (1f - u)
            val rad = size * (0.6f + 3.4f * e)
            val fade = (1f - u).coerceIn(0f, 1f)
            val col = if (multi) hueShift(c1, i * 52f) else c1
            val tip = if (multi) hueShift(c2, i * 52f) else c2
            if (u < 0.25f) glow(canvas, f.x, f.y, size * 2.8f * (1f - u * 4f), tip, (a * 0.6f).toInt())
            for (j in 0 until 16) {
                // جهت پرتو روی یک کره در فضا؛ مؤلفهٔ عمق (vz) روشنایی و اندازه را تعیین می‌کند
                val th = rnd(i, j + 50) * TAU
                val vz = rnd(i, j + 90) * 2f - 1f
                val rr = sqrt(1f - vz * vz)
                val vx = cos(th) * rr
                val vy = sin(th) * rr
                val zf = 0.65f + 0.35f * vz
                val droop = size * 0.9f * u * u
                val x = f.x + vx * rad
                val y = f.y + vy * rad + droop
                val x0 = f.x + vx * rad * 0.72f
                val y0 = f.y + vy * rad * 0.72f + droop * 0.6f
                lp.color = withA(col, (a * fade * zf).toInt())
                lp.strokeWidth = max(0.8f, size * 0.09f * zf)
                canvas.drawLine(x0, y0, x, y, lp)
                fp.color = withA(Color.WHITE, (a * fade * zf).toInt())
                canvas.drawCircle(x, y, max(0.6f, size * 0.1f * zf), fp)
            }
        }
        // جرقه‌های ریز و چشمک‌زن روی خود مسیر، مثل فشفشهٔ دستی
        val dots = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.8f, 120))
        for ((i, f) in dots.withIndex()) {
            val tw = sin(ph * 8f + i * 2.1f)
            if (tw > 0.3f) {
                fp.color = withA(Color.WHITE, (a * tw).toInt())
                canvas.drawCircle(
                    f.x + (rnd(i, 3) - 0.5f) * size * 0.8f,
                    f.y + (rnd(i, 4) - 0.5f) * size * 0.8f,
                    max(0.6f, size * 0.08f), fp
                )
            }
        }
    }

    // ================================================================ حباب

    private fun drawBubbles(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, ph: Float) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.1f, 70))
        val body = Paint(Paint.ANTI_ALIAS_FLAG)
        val lp = newLine()
        val fp = newFill()
        for ((i, f) in fr.withIndex()) {
            val u = fract(ph * 0.13f + rnd(i, 1))
            val z = rnd(i, 2)
            val r = size * (0.35f + 0.7f * z)
            val x = f.x + sin(ph * 1.4f + rnd(i, 3) * TAU) * size * 0.6f
            val y = f.y - u * size * 4.2f
            val fade = if (u < 0.1f) u / 0.1f else if (u > 0.9f) (1f - u) / 0.1f else 1f
            val al = (a * fade).toInt()
            if (al <= 0) continue
            // بدنهٔ شفاف: مرکز خالی و لبه رنگی
            body.shader = RadialGradient(
                x, y, r,
                intArrayOf(withA(c1, 0), withA(c1, (al * 0.12f).toInt()), withA(c2, (al * 0.5f).toInt())),
                floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, r, body)
            // لبه
            lp.color = withA(Color.WHITE, (al * 0.55f).toInt())
            lp.strokeWidth = max(0.8f, r * 0.07f)
            canvas.drawCircle(x, y, r, lp)
            // رنگین‌کمان صابونی که روی سطح می‌چرخد
            val hue = (i * 31f + ph * 60f) % 360f
            val arcBox = RectF(x - r * 0.86f, y - r * 0.86f, x + r * 0.86f, y + r * 0.86f)
            lp.color = withA(Color.HSVToColor(floatArrayOf(hue, 0.5f, 1f)), (al * 0.5f).toInt())
            lp.strokeWidth = max(0.8f, r * 0.12f)
            canvas.drawArc(arcBox, 200f + ph * 12f, 80f, false, lp)
            lp.color = withA(Color.HSVToColor(floatArrayOf((hue + 120f) % 360f, 0.5f, 1f)), (al * 0.4f).toInt())
            canvas.drawArc(arcBox, 20f + ph * 12f, 50f, false, lp)
            // بازتاب پنجره
            fp.color = withA(Color.WHITE, (al * 0.85f).toInt())
            canvas.drawOval(RectF(x - r * 0.55f, y - r * 0.62f, x - r * 0.15f, y - r * 0.32f), fp)
            fp.color = withA(Color.WHITE, (al * 0.5f).toInt())
            canvas.drawCircle(x + r * 0.45f, y + r * 0.5f, max(0.6f, r * 0.08f), fp)
        }
    }
}
