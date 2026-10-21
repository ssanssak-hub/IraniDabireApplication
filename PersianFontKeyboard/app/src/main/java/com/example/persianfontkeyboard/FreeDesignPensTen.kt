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
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * ده قلم تازهٔ طراحی آزاد؛ هر کدام در دو نسخه:
 *  - نسخهٔ ثابت با شناسهٔ ساده (مثلاً aurora_veil)
 *  - نسخهٔ متحرک با شناسهٔ anim_ (مثلاً anim_aurora_veil)
 *
 * قلم‌ها: پردهٔ شفق، شاخه‌های بلور، اوریگامی، ریسهٔ فانوس، ماندالا،
 * پروانه‌ها، تذهیب زرین، شبکهٔ هولوگرام، قطرهٔ شیشه و ماه‌های هلالی.
 *
 * جای تصادفی بودن از تابع هش بر اساس شمارهٔ نقطه استفاده شده تا هنگام حرکت،
 * شکل‌ها لرزش نکنند (فقط زمان [FreeDesignPens.animSeconds] آن‌ها را به حرکت درمی‌آورد).
 */
object FreeDesignPensTen {

    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.AURORA_VEIL, PenKind.TAZHIB_FILIGREE, PenKind.HOLO_GRID -> size * 1.2f
        PenKind.CRYSTAL_SHARDS, PenKind.ORIGAMI_FOLD, PenKind.RAINDROP_GLASS -> size * 1.0f
        PenKind.LANTERN_STRING, PenKind.MANDALA_STAMP,
        PenKind.BUTTERFLY_TRAIL, PenKind.MOON_PHASES -> size * 2.6f
        else -> FreeDesignPensElite.stampStep(kind, size)
    }

    // ---------------------------------------------------------------- ابزارهای مشترک

    private class Fr(val x: Float, val y: Float, val ang: Float, val dist: Float)

    private fun pathLen(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return total
    }

    /** گام را طوری بزرگ می‌کند که تعداد عناصر از [maxCount] بیشتر نشود (برای سرعت). */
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

    // ---------------------------------------------------------------- رسم اصلی

    fun draw(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        rng: Random
    ) {
        if (pts.isEmpty()) return
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        val pi = PI.toFloat()
        val twoPi = 2f * pi

        fun dot() {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.55f, fill(color, a))
        }

        when (kind) {

            // ۱) پردهٔ شفق: پرده‌های نور عمودی با رنگ‌های سرد که موج می‌زنند
            PenKind.AURORA_VEIL -> {
                val sp = capSp(pts, size * 0.3f, 420)
                val fr = frames(pts, sp)
                if (fr.size < 2) {
                    dot()
                } else {
                    val k = twoPi / (size * 5f)
                    val shift = if (live) t * 1.8f else 0f
                    val ray1 = ArrayList<FloatArray>()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val w = sin(f.dist * k + shift) * size * 0.8f
                        val wave = 0.5f + 0.5f * sin(f.dist * k * 1.7f + shift * 1.3f + hr(i, 1) * 3f)
                        val hgt = size * (1.0f + 1.1f * wave)
                        val bx = f.x + nx * w
                        val by = f.y + ny * w
                        val c = hueShift(color, ((f.dist / size) * 14f) % 110f)
                        val wd = sp + 1.2f
                        canvas.drawLine(bx, by, bx, by - hgt, stroke(c, (a * 0.14f).toInt(), wd, Paint.Cap.BUTT))
                        canvas.drawLine(bx, by, bx, by - hgt * 0.62f, stroke(c, (a * 0.17f).toInt(), wd, Paint.Cap.BUTT))
                        canvas.drawLine(bx, by, bx, by - hgt * 0.28f, stroke(shade(c, 1.2f, 0.7f), (a * 0.24f).toInt(), wd, Paint.Cap.BUTT))
                        ray1.add(floatArrayOf(bx, by))
                    }
                    for (layer in 0..2) {
                        val path = Path()
                        for ((i, f) in fr.withIndex()) {
                            val nx = -sin(f.ang)
                            val ny = cos(f.ang)
                            val w = sin(f.dist * k + shift + layer * 1.7f) * size * (0.8f - layer * 0.18f)
                            val x = f.x + nx * w
                            val y = f.y + ny * w
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(
                            path,
                            stroke(hueShift(color, layer * 55f), (a * (0.85f - layer * 0.15f)).toInt(), size * (0.26f - layer * 0.05f) + 0.6f, Paint.Cap.ROUND)
                        )
                    }
                }
            }

            // ۲) شاخه‌های بلور: بلورهای شش‌ضلعی وجه‌دار که می‌درخشند
            PenKind.CRYSTAL_SHARDS -> {
                val fr = frames(pts, capSp(pts, size * 0.95f, 260))
                for ((i, f) in fr.withIndex()) {
                    val r = size * (0.45f + 0.5f * hr(i, 2))
                    val rot = (hr(i, 3) - 0.5f) * 70f
                    val cx = f.x + (hr(i, 4) - 0.5f) * size * 0.6f
                    val cy = f.y + (hr(i, 5) - 0.5f) * size * 0.6f
                    val tall = 1.35f + hr(i, 6) * 0.8f
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(rot)
                    val top = floatArrayOf(0f, -r * tall)
                    val p2 = floatArrayOf(r * 0.62f, -r * 0.35f)
                    val p3 = floatArrayOf(r * 0.62f, r * 0.5f)
                    val bot = floatArrayOf(0f, r)
                    val p5 = floatArrayOf(-r * 0.62f, r * 0.5f)
                    val p6 = floatArrayOf(-r * 0.62f, -r * 0.35f)
                    val hex = Path()
                    hex.moveTo(top[0], top[1]); hex.lineTo(p2[0], p2[1]); hex.lineTo(p3[0], p3[1])
                    hex.lineTo(bot[0], bot[1]); hex.lineTo(p5[0], p5[1]); hex.lineTo(p6[0], p6[1]); hex.close()
                    canvas.drawPath(hex, fill(shade(color, 1.1f, 0.9f), a))
                    val left = Path()
                    left.moveTo(top[0], top[1]); left.lineTo(p6[0], p6[1]); left.lineTo(p5[0], p5[1]); left.lineTo(bot[0], bot[1]); left.close()
                    canvas.drawPath(left, fill(shade(color, 0.62f), (a * 0.85f).toInt()))
                    val hi = Path()
                    hi.moveTo(top[0], top[1]); hi.lineTo(p2[0], p2[1]); hi.lineTo(0f, -r * 0.1f); hi.close()
                    canvas.drawPath(hi, fill(Color.WHITE, (a * 0.55f).toInt()))
                    val edge = stroke(Color.WHITE, (a * 0.6f).toInt(), max(1f, size * 0.06f), Paint.Cap.ROUND)
                    edge.strokeJoin = Paint.Join.ROUND
                    canvas.drawPath(hex, edge)
                    canvas.drawLine(0f, -r * tall, 0f, r, stroke(Color.WHITE, (a * 0.3f).toInt(), max(1f, size * 0.04f), Paint.Cap.ROUND))
                    if (live) {
                        val tw = 0.5f + 0.5f * sin(t * 3f + i * 1.9f)
                        val s = r * 0.5f * tw
                        val sp = fill(Color.WHITE, (a * (0.4f + 0.6f * tw)).toInt())
                        canvas.drawLine(top[0] - s, top[1], top[0] + s, top[1], stroke(Color.WHITE, a, max(1f, size * 0.05f), Paint.Cap.ROUND))
                        canvas.drawLine(top[0], top[1] - s, top[0], top[1] + s, stroke(Color.WHITE, a, max(1f, size * 0.05f), Paint.Cap.ROUND))
                        canvas.drawCircle(top[0], top[1], s * 0.3f, sp)
                    }
                    canvas.restore()
                }
            }

            // ۳) اوریگامی: نوار مثلث‌های تاخورده با سایه‌روشن
            PenKind.ORIGAMI_FOLD -> {
                val fr = frames(pts, capSp(pts, size * 0.9f, 300))
                if (fr.size < 3) {
                    dot()
                } else {
                    val w = size * 0.75f
                    val pp = ArrayList<FloatArray>()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val sd = if (i % 2 == 0) 1f else -1f
                        pp.add(floatArrayOf(f.x + nx * sd * w, f.y + ny * sd * w))
                    }
                    val edge = stroke(Color.WHITE, (a * 0.7f).toInt(), max(1f, size * 0.05f), Paint.Cap.ROUND)
                    edge.strokeJoin = Paint.Join.ROUND
                    for (i in 1 until pp.size - 1) {
                        val tri = Path()
                        tri.moveTo(pp[i - 1][0], pp[i - 1][1])
                        tri.lineTo(pp[i][0], pp[i][1])
                        tri.lineTo(pp[i + 1][0], pp[i + 1][1])
                        tri.close()
                        val base = when (i % 3) {
                            0 -> 0.78f
                            1 -> 1.0f
                            else -> 1.2f
                        }
                        val wob = if (live) 0.12f * sin(t * 2.2f + i * 0.8f) else 0f
                        canvas.drawPath(tri, fill(shade(color, base + wob, 0.95f), a))
                        canvas.drawPath(tri, edge)
                    }
                }
            }

            // ۴) ریسهٔ فانوس: فانوس‌های درخشان آویخته از نخ
            PenKind.LANTERN_STRING -> {
                val s = FreeDesignPens.sample(pts, size * 3.2f)
                if (s.size < 2) {
                    drawLantern(canvas, s[0].x, s[0].y, size, color, a, if (live) sin(t * 2.2f) * 9f else 0f, if (live) 0.8f + 0.2f * sin(t * 7f) else 1f)
                } else {
                    val string = stroke(shade(color, 0.5f), a, max(1f, size * 0.08f), Paint.Cap.ROUND)
                    for (i in 1 until s.size) {
                        val p0 = s[i - 1]
                        val p1 = s[i]
                        val mx = (p0.x + p1.x) / 2f
                        val cy = (p0.y + p1.y) / 2f + size * 1.4f
                        val path = Path()
                        path.moveTo(p0.x, p0.y)
                        path.quadTo(mx, cy, p1.x, p1.y)
                        canvas.drawPath(path, string)
                        val bx = 0.25f * p0.x + 0.5f * mx + 0.25f * p1.x
                        val by = 0.25f * p0.y + 0.5f * cy + 0.25f * p1.y
                        val sway = if (live) sin(t * 2.2f + i * 1.1f) * 9f else (hr(i, 7) - 0.5f) * 8f
                        val flick = if (live) 0.78f + 0.22f * sin(t * 7f + i * 2.3f) else 1f
                        drawLantern(canvas, bx, by, size, hueShift(color, (i % 4) * 12f), a, sway, flick)
                    }
                }
            }

            // ۵) ماندالا: مهرهای گلبرگی که می‌چرخند
            PenKind.MANDALA_STAMP -> {
                val fr = frames(pts, capSp(pts, size * 2.6f, 120))
                for ((i, f) in fr.withIndex()) {
                    val r = size * 1.1f
                    val spin = if (live) t * 40f * (if (i % 2 == 0) 1f else -1f) else i * 17f
                    canvas.save()
                    canvas.translate(f.x, f.y)
                    glow(canvas, 0f, 0f, r * 1.5f, color, (a * 0.25f).toInt())
                    canvas.rotate(spin)
                    val petal = fill(color, (a * 0.85f).toInt())
                    val petal2 = fill(hueShift(color, 40f), (a * 0.7f).toInt())
                    for (k in 0 until 8) {
                        canvas.save()
                        canvas.rotate(k * 45f)
                        canvas.drawOval(RectF(-r * 0.16f, -r, r * 0.16f, -r * 0.35f), petal)
                        canvas.restore()
                    }
                    for (k in 0 until 8) {
                        canvas.save()
                        canvas.rotate(k * 45f + 22.5f)
                        canvas.drawOval(RectF(-r * 0.11f, -r * 0.62f, r * 0.11f, -r * 0.2f), petal2)
                        canvas.restore()
                    }
                    canvas.restore()
                    canvas.drawCircle(f.x, f.y, r * 0.95f, stroke(color, (a * 0.7f).toInt(), max(1f, size * 0.06f), Paint.Cap.ROUND))
                    canvas.drawCircle(f.x, f.y, r * 0.2f, fill(Color.WHITE, a))
                }
            }

            // ۶) پروانه‌ها: پروانه‌هایی که بال می‌زنند
            PenKind.BUTTERFLY_TRAIL -> {
                val s = FreeDesignPens.sample(pts, size * 3.2f)
                for ((i, p) in s.withIndex()) {
                    val rot = (hr(i, 8) - 0.5f) * 80f
                    val flap = if (live) 0.3f + 0.7f * abs(cos(t * 6f + i * 1.3f)) else 1f
                    drawButterfly(canvas, p.x, p.y, size * (0.8f + 0.3f * hr(i, 9)), rot, flap, hueShift(color, (i % 5) * 18f), a)
                }
            }

            // ۷) تذهیب زرین: پیچک‌های اسلیمی طلایی دو طرف خط
            PenKind.TAZHIB_FILIGREE -> {
                val fr = frames(pts, capSp(pts, size * 1.25f, 180))
                if (fr.size < 2) {
                    dot()
                } else {
                    canvas.drawPath(
                        FreeDesignPens.smoothPath(pts),
                        stroke(shade(color, 0.85f), a, size * 0.2f + 0.8f, Paint.Cap.ROUND)
                    )
                    val line = stroke(color, a, size * 0.13f + 0.7f, Paint.Cap.ROUND)
                    line.strokeJoin = Paint.Join.ROUND
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val side = if (i % 2 == 0) 1f else -1f
                        val breath = if (live) 1f + 0.1f * sin(t * 2.2f + i * 0.9f) else 1f
                        val r0 = size * 0.62f * breath
                        val bx = f.x + nx * side * size * 0.1f
                        val by = f.y + ny * side * size * 0.1f
                        val ccx = bx + nx * side * r0
                        val ccy = by + ny * side * r0
                        val phi0 = atan2(-ny * side, -nx * side)
                        val path = Path()
                        var lx = bx
                        var ly = by
                        val steps = 14
                        for (u in 0..steps) {
                            val uu = u / steps.toFloat()
                            val th = phi0 + side * uu * 2.4f * pi
                            val rad = r0 * (1f - 0.8f * uu)
                            lx = ccx + cos(th) * rad
                            ly = ccy + sin(th) * rad
                            if (u == 0) path.moveTo(lx, ly) else path.lineTo(lx, ly)
                        }
                        canvas.drawPath(path, line)
                        canvas.drawCircle(lx, ly, size * 0.1f + 0.5f, fill(hueShift(color, 25f), a))
                        if (i % 2 == 0) {
                            canvas.drawCircle(f.x, f.y, size * 0.09f + 0.4f, fill(Color.WHITE, (a * 0.8f).toInt()))
                        }
                    }
                }
            }

            // ۸) شبکهٔ هولوگرام: نوار شبکه‌ای رنگین با پرتو پویشگر
            PenKind.HOLO_GRID -> {
                val fr = frames(pts, capSp(pts, size * 0.5f, 380))
                if (fr.size < 2) {
                    dot()
                } else {
                    val total = max(1f, pathLen(pts))
                    val scan = if (live) (t * size * 6f) % total else -1f
                    val w = size * 0.85f
                    val ra = Path()
                    val rb = Path()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val hue = f.dist * 0.35f + (if (live) t * 80f else 0f)
                        val near = if (scan >= 0f) max(0f, 1f - abs(f.dist - scan) / (size * 1.6f)) else 0f
                        val tc = if (near > 0.01f) Color.WHITE else hueShift(color, hue)
                        val ta = (a * (0.5f + 0.5f * near)).toInt()
                        canvas.drawLine(
                            f.x - nx * w, f.y - ny * w, f.x + nx * w, f.y + ny * w,
                            stroke(tc, ta, size * 0.07f + 0.5f, Paint.Cap.BUTT)
                        )
                        if (i % 4 == 0) {
                            canvas.save()
                            canvas.translate(f.x, f.y)
                            canvas.rotate(45f)
                            val q = size * 0.14f
                            canvas.drawRect(-q, -q, q, q, fill(hueShift(color, hue + 60f), a))
                            canvas.restore()
                        }
                        if (i == 0) {
                            ra.moveTo(f.x + nx * w, f.y + ny * w)
                            rb.moveTo(f.x - nx * w, f.y - ny * w)
                        } else {
                            ra.lineTo(f.x + nx * w, f.y + ny * w)
                            rb.lineTo(f.x - nx * w, f.y - ny * w)
                        }
                    }
                    val rail = stroke(color, a, size * 0.09f + 0.6f, Paint.Cap.ROUND)
                    canvas.drawPath(ra, rail)
                    canvas.drawPath(rb, rail)
                }
            }

            // ۹) قطرهٔ شیشه: قطره‌های براق که روی شیشه می‌لغزند
            PenKind.RAINDROP_GLASS -> {
                val fr = frames(pts, capSp(pts, size * 1.05f, 220))
                for ((i, f) in fr.withIndex()) {
                    val r = size * (0.32f + 0.42f * hr(i, 10))
                    val cx = f.x + (hr(i, 11) - 0.5f) * size * 0.9f
                    val cy = f.y + (hr(i, 12) - 0.5f) * size * 0.9f
                    if (live) {
                        val frac = (t * 0.4f + hr(i, 13) * 3f) % 1f
                        val len = (0.25f + 0.75f * frac) * size * 1.6f
                        canvas.drawLine(
                            cx, cy + r * 0.6f, cx, cy + r * 0.6f + len,
                            stroke(color, (a * 0.28f * (1f - frac)).toInt(), r * 0.55f, Paint.Cap.ROUND)
                        )
                    }
                    val drop = Path()
                    drop.moveTo(cx, cy - r * 1.5f)
                    drop.cubicTo(cx + r * 0.2f, cy - r * 0.8f, cx + r, cy - r * 0.35f, cx + r, cy + r * 0.25f)
                    drop.cubicTo(cx + r, cy + r * 0.95f, cx - r, cy + r * 0.95f, cx - r, cy + r * 0.25f)
                    drop.cubicTo(cx - r, cy - r * 0.35f, cx - r * 0.2f, cy - r * 0.8f, cx, cy - r * 1.5f)
                    drop.close()
                    canvas.drawPath(drop, fill(color, (a * 0.3f).toInt()))
                    canvas.drawPath(drop, stroke(shade(color, 0.6f), (a * 0.85f).toInt(), max(1f, size * 0.06f), Paint.Cap.ROUND))
                    canvas.drawArc(
                        RectF(cx - r * 0.75f, cy - r * 0.1f, cx + r * 0.75f, cy + r * 0.8f),
                        20f, 140f, false, stroke(shade(color, 0.45f), (a * 0.6f).toInt(), max(1f, size * 0.07f), Paint.Cap.ROUND)
                    )
                    canvas.drawOval(RectF(cx - r * 0.55f, cy - r * 0.45f, cx - r * 0.1f, cy + r * 0.05f), fill(Color.WHITE, (a * 0.9f).toInt()))
                    canvas.drawCircle(cx + r * 0.35f, cy + r * 0.5f, r * 0.12f, fill(Color.WHITE, (a * 0.7f).toInt()))
                }
            }

            // ۱۰) ماه‌های هلالی: چرخهٔ فازهای ماه
            PenKind.MOON_PHASES -> {
                val fr = frames(pts, capSp(pts, size * 2.6f, 120))
                val shiftPhase = if (live) (t * 1.4f).toInt() else 0
                for ((i, f) in fr.withIndex()) {
                    val phase = (i + shiftPhase) % 8
                    drawMoon(canvas, f.x, f.y, size * 1.05f, phase, color, a)
                    if (live) {
                        val tw = 0.5f + 0.5f * sin(t * 3f + i * 1.7f)
                        val sx = f.x + (hr(i, 14) - 0.5f) * size * 3f
                        val sy = f.y - size * (1.3f + hr(i, 15))
                        canvas.drawCircle(sx, sy, size * 0.09f * (0.5f + tw), fill(Color.WHITE, (a * (0.35f + 0.65f * tw)).toInt()))
                    }
                }
            }

            else -> Unit
        }
    }

    // ---------------------------------------------------------------- اجزای کمکی

    private fun drawLantern(
        canvas: Canvas, x: Float, y: Float, size: Float,
        color: Int, a: Int, swayDeg: Float, flicker: Float
    ) {
        canvas.save()
        canvas.rotate(swayDeg, x, y)
        val w = size * 0.55f
        val h = size * 0.78f
        val top = y + size * 0.3f
        canvas.drawLine(x, y, x, top, stroke(shade(color, 0.5f), a, max(1f, size * 0.07f), Paint.Cap.ROUND))
        glow(canvas, x, top + h * 0.5f, size * 1.5f * flicker, color, (a * 0.3f).toInt())
        canvas.drawRoundRect(RectF(x - w * 0.55f, top - size * 0.08f, x + w * 0.55f, top + size * 0.08f), size * 0.04f, size * 0.04f, fill(shade(color, 0.4f), a))
        val body = RectF(x - w, top + size * 0.06f, x + w, top + h)
        canvas.drawOval(body, fill(shade(color, 0.7f + 0.3f * flicker), a))
        val inner = RectF(x - w * 0.62f, top + size * 0.16f, x + w * 0.62f, top + h - size * 0.1f)
        canvas.drawOval(inner, fill(shade(Color.WHITE, 1f, 0.2f), (a * 0.55f * flicker).toInt()))
        val rib = stroke(shade(color, 0.4f), (a * 0.8f).toInt(), max(1f, size * 0.05f), Paint.Cap.ROUND)
        canvas.drawLine(x, top + size * 0.06f, x, top + h, rib)
        canvas.drawOval(RectF(x - w * 0.5f, top + size * 0.06f, x + w * 0.5f, top + h), stroke(shade(color, 0.4f), (a * 0.7f).toInt(), max(1f, size * 0.045f), Paint.Cap.ROUND))
        canvas.drawRoundRect(RectF(x - w * 0.5f, top + h - size * 0.07f, x + w * 0.5f, top + h + size * 0.05f), size * 0.04f, size * 0.04f, fill(shade(color, 0.4f), a))
        canvas.drawLine(x, top + h + size * 0.05f, x, top + h + size * 0.38f, stroke(hueShift(color, 20f), a, max(1f, size * 0.09f), Paint.Cap.ROUND))
        canvas.restore()
    }

    private fun drawButterfly(
        canvas: Canvas, x: Float, y: Float, r: Float, rotDeg: Float,
        flap: Float, color: Int, a: Int
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rotDeg)
        val c2 = hueShift(color, 45f)
        val dark = shade(color, 0.4f)
        for (sd in intArrayOf(-1, 1)) {
            canvas.save()
            canvas.scale(sd * flap, 1f)
            canvas.save()
            canvas.rotate(-25f, r * 0.2f, -r * 0.1f)
            val up = RectF(r * 0.05f, -r * 0.95f, r * 0.95f, -r * 0.05f)
            canvas.drawOval(up, fill(color, a))
            canvas.drawOval(up, stroke(dark, a, max(1f, r * 0.07f), Paint.Cap.ROUND))
            canvas.drawCircle(r * 0.55f, -r * 0.5f, r * 0.16f, fill(Color.WHITE, (a * 0.8f).toInt()))
            canvas.restore()
            canvas.save()
            canvas.rotate(28f, r * 0.15f, r * 0.1f)
            val lo = RectF(r * 0.04f, r * 0.0f, r * 0.7f, r * 0.7f)
            canvas.drawOval(lo, fill(c2, a))
            canvas.drawOval(lo, stroke(dark, a, max(1f, r * 0.07f), Paint.Cap.ROUND))
            canvas.restore()
            canvas.restore()
        }
        canvas.drawRoundRect(RectF(-r * 0.07f, -r * 0.5f, r * 0.07f, r * 0.55f), r * 0.07f, r * 0.07f, fill(dark, a))
        val ant = stroke(dark, a, max(1f, r * 0.05f), Paint.Cap.ROUND)
        canvas.drawLine(0f, -r * 0.5f, -r * 0.3f, -r * 0.85f, ant)
        canvas.drawLine(0f, -r * 0.5f, r * 0.3f, -r * 0.85f, ant)
        canvas.restore()
    }

    /** فاز ۰ تا ۷: ۰ ماه نو، ۴ ماه کامل. */
    private fun drawMoon(canvas: Canvas, cx: Float, cy: Float, r: Float, phase: Int, color: Int, a: Int) {
        val frac = phase / 8f
        val k = cos(frac * 2f * PI.toFloat())
        glow(canvas, cx, cy, r * 1.9f, color, (a * 0.3f * (0.4f + 0.6f * (1f - k) / 2f)).toInt())
        val circle = Path()
        circle.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.drawCircle(cx, cy, r, fill(shade(color, 0.3f, 0.7f), (a * 0.9f).toInt()))
        canvas.save()
        canvas.clipPath(circle)
        val waxing = frac < 0.5f
        if (waxing) canvas.clipRect(cx, cy - r, cx + r, cy + r) else canvas.clipRect(cx - r, cy - r, cx, cy + r)
        val lit = fill(shade(color, 1.1f, 0.85f), a)
        canvas.drawCircle(cx, cy, r, lit)
        canvas.restore()
        canvas.save()
        canvas.clipPath(circle)
        val rx = abs(k) * r
        if (k > 0f) {
            // هلال: بخشی از نیمهٔ روشن را با بیضی تیره می‌پوشانیم
            canvas.drawOval(RectF(cx - rx, cy - r, cx + rx, cy + r), fill(shade(color, 0.3f, 0.7f), (a * 0.95f).toInt()))
        } else {
            // بدر: به نیمهٔ روشن یک بیضی روشن اضافه می‌کنیم
            canvas.drawOval(RectF(cx - rx, cy - r, cx + rx, cy + r), fill(shade(color, 1.1f, 0.85f), a))
        }
        canvas.restore()
        canvas.drawCircle(cx, cy, r, stroke(shade(color, 0.6f), (a * 0.7f).toInt(), max(1f, r * 0.06f), Paint.Cap.ROUND))
        if (phase == 4) {
            canvas.drawCircle(cx - r * 0.3f, cy - r * 0.2f, r * 0.14f, fill(shade(color, 0.8f), (a * 0.5f).toInt()))
            canvas.drawCircle(cx + r * 0.25f, cy + r * 0.3f, r * 0.1f, fill(shade(color, 0.8f), (a * 0.5f).toInt()))
        }
    }

    @Suppress("unused")
    private fun clampMin(a: Float, b: Float): Float = min(a, b)
}
