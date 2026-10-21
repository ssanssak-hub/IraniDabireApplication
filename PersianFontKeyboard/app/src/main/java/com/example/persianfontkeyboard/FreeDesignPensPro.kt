package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * ده قلم حرفه‌ای و واقع‌نمای تازه؛ هر کدام در دو نسخه:
 *  - نسخهٔ ثابت با شناسهٔ ساده (مثلاً pro_watercolor)
 *  - نسخهٔ متحرک با شناسهٔ anim_ (مثلاً anim_pro_watercolor)
 *
 * قلم‌ها: آبرنگ تر، رنگ روغن غلیظ، نئون شیشه‌ای، ورق طلا، یخ‌زدگی شیشه،
 * گلدوزی ساتن، داغ‌نگاری چوب، فیبر نوری، ابرو (مرکب روی آب) و صدف مرواریدی.
 *
 * همهٔ جابه‌جایی‌های تصادفی بر پایهٔ هش شمارهٔ عنصر هستند تا هنگام حرکت شکل‌ها نلرزند؛
 * فقط زمان [FreeDesignPens.animSeconds] آن‌ها را به حرکت درمی‌آورد.
 */
object FreeDesignPensPro {

    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.PRO_WATERCOLOR, PenKind.PRO_OIL_IMPASTO, PenKind.PRO_NEON_GLASS,
        PenKind.PRO_GOLD_FOIL, PenKind.PRO_FROST, PenKind.PRO_SATIN,
        PenKind.PRO_WOODBURN, PenKind.PRO_FIBER_OPTIC, PenKind.PRO_EBRU,
        PenKind.PRO_NACRE -> size * 2.2f
        else -> 0f
    }

    // ---------------------------------------------------------------- ابزارهای مشترک

    private class Fr(val x: Float, val y: Float, val ang: Float, val dist: Float)

    private fun pathLen(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return total
    }

    private fun capSp(pts: List<StrokePoint>, spacing: Float, maxCount: Int): Float =
        max(spacing, pathLen(pts) / maxCount)

    private fun frames(pts: List<StrokePoint>, spacing: Float): List<Fr> {
        val out = ArrayList<Fr>()
        if (pts.isEmpty()) return out
        if (pts.size == 1) {
            out.add(Fr(pts[0].x, pts[0].y, 0f, 0f))
            return out
        }
        val sp = spacing.coerceAtLeast(2f)
        var next = 0f
        var cum = 0f
        for (i in 1 until pts.size) {
            val p0 = pts[i - 1]
            val p1 = pts[i]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val len = hypot(dx, dy)
            if (len < 0.001f) continue
            val ang = atan2(dy, dx)
            while (next <= cum + len) {
                val f = (next - cum) / len
                out.add(Fr(p0.x + dx * f, p0.y + dy * f, ang, next))
                next += sp
            }
            cum += len
        }
        if (out.isEmpty()) {
            out.add(Fr(pts[0].x, pts[0].y, atan2(pts.last().y - pts[0].y, pts.last().x - pts[0].x), 0f))
        }
        return out
    }

    /** عدد شبه‌تصادفی پایدار بین ۰ و ۱ برای شمارهٔ i و کلید k. */
    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun fill(color: Int, alpha: Int): Paint = FreeDesignPens.fillPaint(color, alpha.coerceIn(0, 255))

    private fun stroke(color: Int, alpha: Int, width: Float, cap: Paint.Cap): Paint =
        FreeDesignPens.strokePaint(color, alpha.coerceIn(0, 255), width, cap)

    private fun shade(c: Int, v: Float, s: Float = 1f): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = (hsv[1] * s).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * v).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun toDeg(rad: Float): Float = rad * 180f / PI.toFloat()

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, a: Int) {
        if (r <= 0.5f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x, y, r, intArrayOf(withA(color, a), withA(color, 0)), null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, r, p)
    }

    private fun offsetPath(fr: List<Fr>, off: (Int, Fr) -> Float): Path {
        val path = Path()
        for ((i, f) in fr.withIndex()) {
            val o = off(i, f)
            val x = f.x - sin(f.ang) * o
            val y = f.y + cos(f.ang) * o
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        return path
    }

    // ---------------------------------------------------------------- رسم اصلی

    fun draw(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        @Suppress("UNUSED_PARAMETER") rng: Random
    ) {
        if (pts.isEmpty()) return
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        if (pts.size == 1) {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.6f, fill(color, a))
            return
        }
        when (kind) {
            PenKind.PRO_WATERCOLOR -> watercolor(canvas, pts, color, size, a, live, t)
            PenKind.PRO_OIL_IMPASTO -> oilImpasto(canvas, pts, color, size, a, live, t)
            PenKind.PRO_NEON_GLASS -> neonGlass(canvas, pts, color, size, a, live, t)
            PenKind.PRO_GOLD_FOIL -> goldFoil(canvas, pts, color, size, a, live, t)
            PenKind.PRO_FROST -> frost(canvas, pts, color, size, a, live, t)
            PenKind.PRO_SATIN -> satin(canvas, pts, color, size, a, live, t)
            PenKind.PRO_WOODBURN -> woodBurn(canvas, pts, color, size, a, live, t)
            PenKind.PRO_FIBER_OPTIC -> fiberOptic(canvas, pts, color, size, a, live, t)
            PenKind.PRO_EBRU -> ebru(canvas, pts, color, size, a, live, t)
            PenKind.PRO_NACRE -> nacre(canvas, pts, color, size, a, live, t)
            else -> Unit
        }
    }

    // ۱) آبرنگ تر: لکهٔ شفاف لایه‌لایه با لبهٔ تیره‌تر (جمع‌شدن رنگدانه) و دانه‌بندی کاغذ
    private fun watercolor(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        val breathe = if (live) 1f + 0.05f * sin(t * 1.3f) else 1f
        // لبهٔ تیرهٔ رنگدانه
        canvas.drawPath(path, stroke(shade(color, 0.72f, 1.1f), (a * 0.16f).toInt(), size * 2.1f * breathe, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(color, (a * 0.2f).toInt(), size * 1.75f * breathe, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(hueShift(color, 8f), (a * 0.16f).toInt(), size * 1.3f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(shade(color, 1.15f, 0.8f), (a * 0.12f).toInt(), size * 0.7f, Paint.Cap.ROUND))
        val fr = frames(pts, capSp(pts, size * 0.55f, 260))
        for ((i, f) in fr.withIndex()) {
            // لکهٔ پخش‌شده
            if (i % 5 == 0) {
                val grow = if (live) 1f + 0.22f * sin(t * 1.4f + i * 0.9f) else 1f
                val r = size * (0.9f + 0.6f * hr(i, 1)) * grow
                val cx = f.x + (hr(i, 2) - 0.5f) * size * 1.2f
                val cy = f.y + (hr(i, 3) - 0.5f) * size * 1.2f
                val hue = hueShift(color, (hr(i, 4) - 0.5f) * 26f)
                canvas.drawCircle(cx, cy, r, fill(hue, (a * 0.05f).toInt()))
                canvas.drawCircle(cx, cy, r * 0.7f, fill(hue, (a * 0.05f).toInt()))
            }
            // دانه‌های رنگدانه
            for (k in 0 until 2) {
                val ox = (hr(i, 10 + k) - 0.5f) * size * 1.9f
                val oy = (hr(i, 20 + k) - 0.5f) * size * 1.9f
                val pr = size * (0.04f + 0.08f * hr(i, 30 + k)) + 0.4f
                canvas.drawCircle(f.x + ox, f.y + oy, pr, fill(shade(color, 0.6f), (a * 0.3f).toInt()))
            }
        }
    }

    // ۲) رنگ روغن غلیظ: رگه‌های موی قلم‌مو با برجستگی و برق خیس
    private fun oilImpasto(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.35f, 360))
        if (fr.size < 2) return
        val path = FreeDesignPens.smoothPath(pts)
        canvas.save()
        canvas.translate(size * 0.12f, size * 0.2f)
        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.2f).toInt(), size * 2.0f, Paint.Cap.ROUND))
        canvas.restore()
        val bristles = 7
        for (b in 0 until bristles) {
            val base = (b - (bristles - 1) / 2f) * size * 0.28f
            val tone = 0.78f + 0.42f * hr(b, 3)
            val bp = offsetPath(fr) { _, f -> base + sin(f.dist * 0.07f + b * 2.1f) * size * 0.09f }
            canvas.drawPath(bp, stroke(shade(color, tone, 0.95f), a, size * 0.36f, Paint.Cap.ROUND))
            val hp = offsetPath(fr) { _, f -> base - size * 0.07f + sin(f.dist * 0.07f + b * 2.1f) * size * 0.09f }
            canvas.drawPath(hp, stroke(Color.WHITE, (a * (0.1f + 0.14f * hr(b, 5))).toInt(), size * 0.09f + 0.5f, Paint.Cap.ROUND))
            val sp = offsetPath(fr) { _, f -> base + size * 0.14f + sin(f.dist * 0.07f + b * 2.1f) * size * 0.09f }
            canvas.drawPath(sp, stroke(shade(color, 0.45f), (a * 0.28f).toInt(), size * 0.07f + 0.4f, Paint.Cap.ROUND))
        }
        if (live) {
            val total = max(1f, pathLen(pts))
            val scan = (t * size * 5f) % (total + size * 6f)
            for (f in fr) {
                val near = max(0f, 1f - abs(f.dist - scan) / (size * 2.6f))
                if (near > 0.03f) {
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    canvas.drawLine(
                        f.x - nx * size * 0.8f, f.y - ny * size * 0.8f, f.x + nx * size * 0.8f, f.y + ny * size * 0.8f,
                        stroke(Color.WHITE, (a * 0.38f * near).toInt(), size * 0.35f, Paint.Cap.BUTT)
                    )
                }
            }
        }
    }

    // ۳) نئون شیشه‌ای: لولهٔ شیشه‌ای با گاز درخشان، بازتاب، پایه‌های نگهدارنده و سوسوی واقعی
    private fun neonGlass(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        var flick = 1f
        if (live) {
            flick = 0.84f + 0.16f * sin(t * 23f) * sin(t * 7.3f)
            if (sin(t * 1.3f) > 0.965f) flick *= 0.45f
        }
        val ga = (a * flick).toInt()
        canvas.drawPath(path, stroke(color, (ga * 0.06f).toInt(), size * 4.2f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(color, (ga * 0.1f).toInt(), size * 3.2f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(color, (ga * 0.17f).toInt(), size * 2.3f, Paint.Cap.ROUND))
        // پایه‌های نگهدارنده
        val fr = frames(pts, capSp(pts, size * 8f, 40))
        for (f in fr) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            canvas.drawLine(
                f.x - nx * size * 1.05f, f.y - ny * size * 1.05f, f.x + nx * size * 1.05f, f.y + ny * size * 1.05f,
                stroke(0xFF37474F.toInt(), a, size * 0.24f + 0.6f, Paint.Cap.ROUND)
            )
        }
        canvas.drawPath(path, stroke(shade(color, 0.5f, 0.9f), a, size * 1.2f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(color, ga, size * 0.98f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(shade(color, 1.25f, 0.35f), ga, size * 0.5f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(Color.WHITE, (ga * 0.8f).toInt(), size * 0.22f, Paint.Cap.ROUND))
        canvas.save()
        canvas.translate(-size * 0.24f, -size * 0.3f)
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.42f).toInt(), size * 0.1f + 0.5f, Paint.Cap.ROUND))
        canvas.restore()
    }

    // ۴) ورق طلا: نوار چروک‌دار با وجه‌های نورگیر و درخشش پویشگر
    private fun goldFoil(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.32f, 380))
        if (fr.size < 2) return
        val w = size * 0.95f
        canvas.save()
        canvas.translate(size * 0.1f, size * 0.18f)
        canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(Color.BLACK, (a * 0.18f).toInt(), size * 1.9f, Paint.Cap.ROUND))
        canvas.restore()
        for (i in 1 until fr.size) {
            val f0 = fr[i - 1]
            val f1 = fr[i]
            val facet = i / 3
            val tone = 0.5f + 0.75f * hr(facet, 1)
            val wob0 = 0.75f + 0.25f * sin(f0.dist * 0.31f + hr(facet, 2) * 6f)
            val wob1 = 0.75f + 0.25f * sin(f1.dist * 0.31f + hr(facet, 2) * 6f)
            val n0x = -sin(f0.ang)
            val n0y = cos(f0.ang)
            val n1x = -sin(f1.ang)
            val n1y = cos(f1.ang)
            val quad = Path()
            quad.moveTo(f0.x + n0x * w * wob0, f0.y + n0y * w * wob0)
            quad.lineTo(f1.x + n1x * w * wob1, f1.y + n1y * w * wob1)
            quad.lineTo(f1.x - n1x * w * wob1, f1.y - n1y * w * wob1)
            quad.lineTo(f0.x - n0x * w * wob0, f0.y - n0y * w * wob0)
            quad.close()
            val c = shade(color, tone, 0.95f)
            canvas.drawPath(quad, fill(c, a))
            // نیم‌وجه روشن‌تر برای حس چروک
            if (hr(facet, 3) > 0.55f) {
                canvas.drawPath(quad, fill(Color.WHITE, (a * 0.13f).toInt()))
            }
            if (live) {
                val phase = f0.dist / (size * 9f) - t * 0.75f
                val band = max(0f, sin(phase * 2f * PI.toFloat())).pow(14f)
                if (band > 0.02f) canvas.drawPath(quad, fill(Color.WHITE, (a * 0.75f * band).toInt()))
            }
        }
        val ed = stroke(shade(color, 0.55f, 1.1f), (a * 0.8f).toInt(), max(1f, size * 0.07f), Paint.Cap.ROUND)
        canvas.drawPath(offsetPath(fr) { _, _ -> w * 0.82f }, ed)
        canvas.drawPath(offsetPath(fr) { _, _ -> -w * 0.82f }, ed)
        var i = 0
        while (i < fr.size) {
            if (hr(i, 9) > 0.6f) {
                val g = fr[i]
                val s = size * (0.25f + 0.3f * hr(i, 10)) * (if (live) 0.6f + 0.4f * sin(t * 4f + i) else 1f)
                val gp = stroke(Color.WHITE, a, max(1f, size * 0.05f), Paint.Cap.ROUND)
                canvas.drawLine(g.x - s, g.y, g.x + s, g.y, gp)
                canvas.drawLine(g.x, g.y - s, g.x, g.y + s, gp)
            }
            i += 6
        }
    }

    // ۵) یخ‌زدگی شیشه: شاخه‌های بلور یخ دوطرف مسیر با درخشش نوک‌ها
    private fun frost(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        canvas.drawPath(path, stroke(color, (a * 0.18f).toInt(), size * 2.0f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.3f).toInt(), size * 0.7f, Paint.Cap.ROUND))
        val fr = frames(pts, capSp(pts, size * 0.95f, 150))
        val line = stroke(Color.WHITE, (a * 0.85f).toInt(), max(1f, size * 0.07f), Paint.Cap.ROUND)
        val thin = stroke(shade(color, 1.1f, 0.6f), (a * 0.75f).toInt(), max(0.8f, size * 0.045f), Paint.Cap.ROUND)
        for ((i, f) in fr.withIndex()) {
            val grow = if (live) 0.82f + 0.18f * sin(t * 1.1f + i * 0.6f) else 1f
            for (side in intArrayOf(-1, 1)) {
                val lean = (0.75f + 0.35f * hr(i, 4 + side)) * side
                val ang = f.ang + lean
                val len = size * (0.9f + 0.9f * hr(i, 6 + side)) * grow
                val ex = f.x + cos(ang) * len
                val ey = f.y + sin(ang) * len
                canvas.drawLine(f.x, f.y, ex, ey, line)
                for (k in 1..3) {
                    val u = k / 4f
                    val bx = f.x + (ex - f.x) * u
                    val by = f.y + (ey - f.y) * u
                    val sl = len * (0.5f - 0.1f * k)
                    for (s2 in intArrayOf(-1, 1)) {
                        val sa = ang + s2 * 0.85f
                        canvas.drawLine(bx, by, bx + cos(sa) * sl, by + sin(sa) * sl, thin)
                    }
                }
                val tw = if (live) 0.5f + 0.5f * sin(t * 3f + i * 1.7f + side) else 0.8f
                canvas.drawCircle(ex, ey, size * 0.09f * (0.6f + tw), fill(Color.WHITE, (a * (0.5f + 0.5f * tw)).toInt()))
            }
        }
    }

    // ۶) گلدوزی ساتن: نخ‌های موازی و براق عمود بر مسیر با دورگیری
    private fun satin(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.2f, 520))
        if (fr.size < 2) return
        val w = size * 0.95f
        canvas.save()
        canvas.translate(size * 0.06f, size * 0.12f)
        canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(Color.BLACK, (a * 0.18f).toInt(), size * 1.9f, Paint.Cap.ROUND))
        canvas.restore()
        val p = stroke(color, a, size * 0.17f + 0.6f, Paint.Cap.ROUND)
        for ((i, f) in fr.withIndex()) {
            val ang = f.ang + PI.toFloat() / 2f + 0.38f
            val dx = cos(ang) * w
            val dy = sin(ang) * w
            val sheen = if (live) 0.5f + 0.5f * sin(f.dist * 0.06f - t * 2.2f) else 0.5f + 0.5f * sin(f.dist * 0.06f)
            val jitter = 0.94f + 0.1f * hr(i, 1)
            p.color = shade(color, (0.72f + 0.5f * sheen) * jitter, 1f - 0.25f * sheen)
            p.alpha = a.coerceIn(0, 255)
            canvas.drawLine(f.x - dx, f.y - dy, f.x + dx, f.y + dy, p)
        }
        val edge = stroke(shade(color, 0.55f), a, size * 0.14f + 0.6f, Paint.Cap.ROUND)
        canvas.drawPath(offsetPath(fr) { _, _ -> w * 0.97f }, edge)
        canvas.drawPath(offsetPath(fr) { _, _ -> -w * 0.97f }, edge)
    }

    // ۷) داغ‌نگاری چوب: خط سوختهٔ تیره با حاشیهٔ اخگر و دود
    private fun woodBurn(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val path = FreeDesignPens.smoothPath(pts)
        val scorch = 0xFF6D4C41.toInt()
        canvas.drawPath(path, stroke(scorch, (a * 0.15f).toInt(), size * 2.6f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(scorch, (a * 0.22f).toInt(), size * 1.9f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(shade(scorch, 0.55f), (a * 0.45f).toInt(), size * 1.35f, Paint.Cap.ROUND))
        val fr = frames(pts, capSp(pts, size * 0.4f, 300))
        val core = stroke(shade(color, 0.2f, 0.9f), a, size * 0.8f, Paint.Cap.ROUND)
        canvas.drawPath(path, core)
        // ناهمواری عمق سوختگی
        for ((i, f) in fr.withIndex()) {
            if (hr(i, 1) > 0.5f) {
                canvas.drawCircle(f.x + (hr(i, 2) - 0.5f) * size * 0.6f, f.y + (hr(i, 3) - 0.5f) * size * 0.6f,
                    size * (0.1f + 0.2f * hr(i, 4)), fill(Color.BLACK, (a * 0.35f).toInt()))
            }
        }
        val ember = if (live) 0.5f + 0.5f * sin(t * 3f) else 0.35f
        canvas.drawPath(path, stroke(color, (a * (0.25f + 0.45f * ember)).toInt(), size * 0.22f + 0.5f, Paint.Cap.ROUND))
        for ((i, f) in fr.withIndex()) {
            val e = if (live) 0.5f + 0.5f * sin(t * 4f + f.dist * 0.05f + i) else hr(i, 5)
            if (e > 0.6f) glow(canvas, f.x, f.y, size * 0.7f, color, (a * 0.4f * e).toInt())
            if (live && i % 4 == 0) {
                val cyc = (t * 0.7f + hr(i, 6)) % 1f
                val gx = f.x + sin(cyc * 6f + i) * size * 0.4f
                val gy = f.y - cyc * size * 3.2f
                canvas.drawCircle(gx, gy, size * (0.2f + 0.45f * cyc), fill(0xFF9E9E9E.toInt(), (a * 0.16f * (1f - cyc)).toInt()))
            }
        }
    }

    // ۸) فیبر نوری: رشته‌های نازک با پالس‌های نوری رونده
    private fun fiberOptic(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.45f, 300))
        if (fr.size < 2) return
        val strands = 5
        val total = max(1f, pathLen(pts))
        val xs = Array(strands) { FloatArray(fr.size) }
        val ys = Array(strands) { FloatArray(fr.size) }
        for (k in 0 until strands) {
            for ((i, f) in fr.withIndex()) {
                val o = (k - 2) * size * 0.3f + sin(f.dist / size * 0.9f + k * 1.7f) * size * 0.2f
                xs[k][i] = f.x - sin(f.ang) * o
                ys[k][i] = f.y + cos(f.ang) * o
            }
        }
        for (k in 0 until strands) {
            val sc = hueShift(color, k * 38f)
            val sp = Path()
            for (i in fr.indices) if (i == 0) sp.moveTo(xs[k][i], ys[k][i]) else sp.lineTo(xs[k][i], ys[k][i])
            canvas.drawPath(sp, stroke(sc, (a * 0.12f).toInt(), size * 0.55f, Paint.Cap.ROUND))
            canvas.drawPath(sp, stroke(sc, (a * 0.85f).toInt(), max(1f, size * 0.09f), Paint.Cap.ROUND))
            val period = total + size * 8f
            val d0 = (t * size * 8f + k * size * 3.7f) % period
            for (i in fr.indices) {
                if (live) {
                    val near = max(0f, 1f - abs(fr[i].dist - d0) / (size * 1.5f))
                    if (near > 0.05f) {
                        glow(canvas, xs[k][i], ys[k][i], size * (0.35f + 0.75f * near), sc, (a * 0.65f * near).toInt())
                        canvas.drawCircle(xs[k][i], ys[k][i], size * 0.11f * near + 0.4f, fill(Color.WHITE, (a * near).toInt()))
                    }
                } else if (i % 9 == k * 2) {
                    val e = 0.5f + 0.5f * hr(i, k)
                    glow(canvas, xs[k][i], ys[k][i], size * 0.7f * e, sc, (a * 0.5f).toInt())
                    canvas.drawCircle(xs[k][i], ys[k][i], size * 0.1f, fill(Color.WHITE, a))
                }
            }
        }
    }

    // ۹) ابرو: مرکب روی آب با رگه‌های شانه‌خوردهٔ رنگی و قطره‌های حلقه‌ای
    private fun ebru(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.4f, 300))
        if (fr.size < 2) return
        val path = FreeDesignPens.smoothPath(pts)
        canvas.drawPath(path, stroke(shade(color, 0.6f), (a * 0.35f).toInt(), size * 2.0f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(color, (a * 0.55f).toInt(), size * 1.6f, Paint.Cap.ROUND))
        val shift = if (live) t * 0.9f else 0f
        for (k in 0 until 5) {
            val vc = hueShift(color, k * 38f)
            val vp = offsetPath(fr) { _, f ->
                sin(f.dist * 0.05f + k * 2f + shift) * size * 0.6f + (k - 2) * size * 0.1f
            }
            canvas.drawPath(vp, stroke(vc, (a * 0.85f).toInt(), size * 0.2f + 0.6f, Paint.Cap.ROUND))
        }
        var i = 0
        while (i < fr.size) {
            val f = fr[i]
            val br = if (live) 1f + 0.12f * sin(t * 2f + i) else 1f
            val sq = 0.65f + 0.2f * sin(i * 0.7f)
            for (r in 0 until 3) {
                val rr = size * (0.62f - r * 0.18f) * br
                val rc = if (r % 2 == 0) hueShift(color, 150f) else Color.WHITE
                canvas.save()
                canvas.translate(f.x, f.y)
                canvas.rotate(toDeg(f.ang))
                val rp = stroke(rc, (a * 0.8f).toInt(), max(1f, size * 0.09f), Paint.Cap.ROUND)
                rp.style = Paint.Style.STROKE
                canvas.drawOval(RectF(-rr, -rr * sq, rr, rr * sq), rp)
                canvas.restore()
            }
            i += 7
        }
    }

    // ۱۰) صدف مرواریدی: صفحه‌های رنگین‌کمانی ظریف و مرواریدهای درخشان
    private fun nacre(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, live: Boolean, t: Float) {
        val fr = frames(pts, capSp(pts, size * 0.7f, 220))
        if (fr.size < 2) return
        val path = FreeDesignPens.smoothPath(pts)
        canvas.drawPath(path, stroke(shade(color, 0.6f, 0.6f), (a * 0.5f).toInt(), size * 1.9f, Paint.Cap.ROUND))
        canvas.drawPath(path, stroke(shade(color, 1.05f, 0.4f), a, size * 1.6f, Paint.Cap.ROUND))
        for ((i, f) in fr.withIndex()) {
            for (row in intArrayOf(-1, 1)) {
                val hue = f.dist * 0.7f + row * 40f + (if (live) t * 45f else 0f)
                val pc = shade(hueShift(color, hue), 1.05f, 0.38f)
                val nx = -sin(f.ang)
                val ny = cos(f.ang)
                val cx = f.x + nx * row * size * 0.48f
                val cy = f.y + ny * row * size * 0.48f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(toDeg(f.ang))
                canvas.drawOval(RectF(-size * 0.62f, -size * 0.42f, size * 0.62f, size * 0.42f), fill(pc, a))
                val ep = stroke(Color.WHITE, (a * 0.5f).toInt(), max(1f, size * 0.05f), Paint.Cap.ROUND)
                ep.style = Paint.Style.STROKE
                canvas.drawOval(RectF(-size * 0.62f, -size * 0.42f, size * 0.62f, size * 0.42f), ep)
                canvas.drawArc(RectF(-size * 0.4f, -size * 0.28f, size * 0.4f, size * 0.1f), 190f, 120f, false, ep)
                canvas.restore()
            }
            if (i % 4 == 2) {
                val r = size * 0.5f
                val g = Paint(Paint.ANTI_ALIAS_FLAG)
                g.shader = RadialGradient(
                    f.x - r * 0.3f, f.y - r * 0.35f, r * 1.3f,
                    intArrayOf(Color.WHITE, shade(hueShift(color, f.dist), 1f, 0.3f), shade(color, 0.7f, 0.4f)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
                g.alpha = a.coerceIn(0, 255)
                canvas.drawCircle(f.x, f.y, r, g)
                if (live) {
                    val tw = max(0f, sin(t * 3f + i * 1.3f))
                    canvas.drawCircle(f.x - r * 0.3f, f.y - r * 0.35f, r * 0.2f * (0.5f + tw), fill(Color.WHITE, a))
                }
            }
        }
    }
}
