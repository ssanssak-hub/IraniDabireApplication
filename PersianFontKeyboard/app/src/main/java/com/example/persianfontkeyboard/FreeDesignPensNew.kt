package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * قلم‌های تازهٔ طراحی آزاد (نسل جدید).
 *
 * - هشت قلم «دو نسخه‌ای»: DNA_HELIX، CONSTELLATION، SOUND_WAVE، LIQUID_METAL، CIRCUIT_TRACE،
 *   RIBBON_TWIST، MUSIC_NOTES و SCALE_SHIMMER. با شناسهٔ ثابت (مثلاً dna_helix) ثابت کشیده می‌شوند و با
 *   شناسهٔ anim_ (مثلاً anim_dna_helix) حرکت پیوستهٔ زمان‌محور دارند.
 * - شش قلم ثابت: BARBED_WIRE، FILM_STRIP، CHECKER_RIBBON، CROSS_STITCH، BUNTING و TRAIN_TRACK.
 *
 * همهٔ قلم‌ها با یک رنگ پایه کشیده می‌شوند؛ رنگین‌کمان و چندرنگی را FreeDesignPens.drawStyled اعمال می‌کند.
 */
object FreeDesignPensNew {

    /** گام برش رنگ برای رنگین‌کمان/چندرنگی؛ مقدار مثبت یعنی قلم از این نوع است. */
    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.DNA_HELIX, PenKind.RIBBON_TWIST, PenKind.SOUND_WAVE -> size * 1.2f
        PenKind.CONSTELLATION, PenKind.MUSIC_NOTES, PenKind.BUNTING -> size * 2.4f
        PenKind.CIRCUIT_TRACE -> size * 2.2f
        PenKind.LIQUID_METAL, PenKind.SCALE_SHIMMER, PenKind.BARBED_WIRE,
        PenKind.FILM_STRIP, PenKind.CHECKER_RIBBON, PenKind.CROSS_STITCH,
        PenKind.TRAIN_TRACK -> size * 1.0f
        else -> FreeDesignPensTen.stampStep(kind, size)
    }

    private class Frame(val x: Float, val y: Float, val ang: Float, val dist: Float)

    /** نقاط هم‌فاصله روی مسیر با زاویهٔ مسیر و فاصلهٔ طی‌شده از ابتدای خط. */
    private fun frames(pts: List<StrokePoint>, spacing: Float, offset: Float = 0f): List<Frame> {
        val out = ArrayList<Frame>()
        if (pts.isEmpty()) return out
        if (pts.size == 1) {
            out.add(Frame(pts[0].x, pts[0].y, 0f, 0f))
            return out
        }
        val sp = spacing.coerceAtLeast(2f)
        var next = ((offset % sp) + sp) % sp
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
                out.add(Frame(p0.x + dx * f, p0.y + dy * f, ang, next))
                next += sp
            }
            cum += len
        }
        if (out.isEmpty()) out.add(Frame(pts[0].x, pts[0].y, atan2(pts.last().y - pts[0].y, pts.last().x - pts[0].x), 0f))
        return out
    }

    private fun fill(color: Int, alpha: Int): Paint = FreeDesignPens.fillPaint(color, alpha)

    private fun stroke(color: Int, alpha: Int, width: Float, cap: Paint.Cap): Paint =
        FreeDesignPens.strokePaint(color, alpha, width, cap)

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

    private fun toDeg(rad: Float): Float = rad * 180f / PI.toFloat()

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

        // لمس تکی (بدون حرکت): یک نقطهٔ ساده
        fun dot() {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.55f, fill(color, a))
        }

        when (kind) {
            PenKind.DNA_HELIX -> {
                val fr = frames(pts, size * 0.22f)
                if (fr.size < 2) {
                    dot()
                } else {
                    val amp = size * 0.95f
                    val k = twoPi / (size * 3.2f)
                    val shift = if (live) t * 2.6f else 0f
                    val colB = hueShift(color, 160f)
                    val rung = stroke(Color.WHITE, (a * 0.5f).toInt(), size * 0.1f + 0.6f, Paint.Cap.ROUND)
                    val pa = Path()
                    val pb = Path()
                    var lastRung = -1e9f
                    for ((i, f) in fr.withIndex()) {
                        val off = sin(f.dist * k + shift) * amp
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val ax = f.x + nx * off
                        val ay = f.y + ny * off
                        val bx = f.x - nx * off
                        val by = f.y - ny * off
                        if (i == 0) {
                            pa.moveTo(ax, ay)
                            pb.moveTo(bx, by)
                        } else {
                            pa.lineTo(ax, ay)
                            pb.lineTo(bx, by)
                        }
                        if (f.dist - lastRung >= size * 0.75f) {
                            lastRung = f.dist
                            canvas.drawLine(ax, ay, bx, by, rung)
                        }
                    }
                    canvas.drawPath(pb, stroke(colB, a, size * 0.24f, Paint.Cap.ROUND))
                    canvas.drawPath(pa, stroke(color, a, size * 0.24f, Paint.Cap.ROUND))
                }
            }

            PenKind.CONSTELLATION -> {
                val s = FreeDesignPens.sample(pts, size * 1.5f)
                val line = stroke(color, (a * 0.55f).toInt(), max(1f, size * 0.07f), Paint.Cap.ROUND)
                var px = 0f
                var py = 0f
                var has = false
                for ((i, p) in s.withIndex()) {
                    val jx = p.x + (rng.nextFloat() - 0.5f) * size * 0.9f
                    val jy = p.y + (rng.nextFloat() - 0.5f) * size * 0.9f
                    val rBase = size * (0.22f + rng.nextFloat() * 0.3f)
                    val tw = if (live) 0.65f + 0.35f * sin(t * 3.1f + i * 1.7f) else 1f
                    val r = rBase * tw
                    if (has) canvas.drawLine(px, py, jx, jy, line)
                    canvas.drawCircle(jx, jy, r * 2.6f, fill(color, (a * 0.18f).toInt()))
                    val star = Path()
                    star.moveTo(jx, jy - r * 1.6f)
                    star.quadTo(jx + r * 0.18f, jy - r * 0.18f, jx + r * 1.6f, jy)
                    star.quadTo(jx + r * 0.18f, jy + r * 0.18f, jx, jy + r * 1.6f)
                    star.quadTo(jx - r * 0.18f, jy + r * 0.18f, jx - r * 1.6f, jy)
                    star.quadTo(jx - r * 0.18f, jy - r * 0.18f, jx, jy - r * 1.6f)
                    star.close()
                    canvas.drawPath(star, fill(Color.WHITE, a))
                    px = jx
                    py = jy
                    has = true
                }
            }

            PenKind.SOUND_WAVE -> {
                val fr = frames(pts, size * 0.55f)
                val bar = stroke(color, a, size * 0.3f, Paint.Cap.ROUND)
                if (fr.size >= 2) {
                    canvas.drawPath(
                        FreeDesignPens.smoothPath(pts),
                        stroke(color, (a * 0.35f).toInt(), max(1f, size * 0.08f), Paint.Cap.ROUND)
                    )
                }
                for ((i, f) in fr.withIndex()) {
                    val randomH = 0.25f + rng.nextFloat() * 1.25f
                    val hh = if (live) size * (0.3f + 1.1f * abs(sin(t * 4.2f + i * 0.8f))) else size * randomH
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    canvas.drawLine(f.x - nx * hh, f.y - ny * hh, f.x + nx * hh, f.y + ny * hh, bar)
                }
            }

            PenKind.LIQUID_METAL -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(shade(color, 0.35f), a, size * 1.55f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(color, a, size * 1.25f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(shade(color, 1f, 0.45f), a, size * 0.75f, Paint.Cap.ROUND))
                canvas.save()
                canvas.translate(-size * 0.14f, -size * 0.2f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.75f).toInt(), size * 0.22f, Paint.Cap.ROUND))
                canvas.restore()
                val slide = if (live) t * size * 2.4f else 0f
                val glint = fill(Color.WHITE, a)
                for (f in frames(pts, size * 3.2f, slide)) {
                    canvas.drawCircle(f.x - size * 0.1f, f.y - size * 0.18f, size * 0.2f, glint)
                }
            }

            PenKind.CIRCUIT_TRACE -> {
                val s = FreeDesignPens.sample(pts, size * 2.2f)
                val ring = stroke(color, a, size * 0.14f + 0.6f, Paint.Cap.ROUND)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.42f, ring)
                } else {
                    val poly = ArrayList<FloatArray>()
                    poly.add(floatArrayOf(s[0].x, s[0].y))
                    for (i in 1 until s.size) {
                        val last = poly[poly.size - 1]
                        val x1 = s[i].x
                        val y1 = s[i].y
                        if (i % 2 == 0) poly.add(floatArrayOf(x1, last[1])) else poly.add(floatArrayOf(last[0], y1))
                        poly.add(floatArrayOf(x1, y1))
                    }
                    val path = Path()
                    for ((i, p) in poly.withIndex()) {
                        if (i == 0) path.moveTo(p[0], p[1]) else path.lineTo(p[0], p[1])
                    }
                    val trace = stroke(color, a, size * 0.28f, Paint.Cap.ROUND)
                    trace.strokeJoin = Paint.Join.MITER
                    canvas.drawPath(path, stroke(shade(color, 0.5f), (a * 0.5f).toInt(), size * 0.62f, Paint.Cap.ROUND))
                    canvas.drawPath(path, trace)
                    for (p in s) canvas.drawCircle(p.x, p.y, size * 0.42f, ring)
                    if (live) {
                        var total = 0f
                        for (i in 1 until poly.size) {
                            total += hypot(poly[i][0] - poly[i - 1][0], poly[i][1] - poly[i - 1][1])
                        }
                        if (total > 1f) {
                            var target = (t * size * 7f) % total
                            for (i in 1 until poly.size) {
                                val seg = hypot(poly[i][0] - poly[i - 1][0], poly[i][1] - poly[i - 1][1])
                                if (seg >= target) {
                                    val f = if (seg > 0f) target / seg else 0f
                                    val px = poly[i - 1][0] + (poly[i][0] - poly[i - 1][0]) * f
                                    val py = poly[i - 1][1] + (poly[i][1] - poly[i - 1][1]) * f
                                    canvas.drawCircle(px, py, size * 0.7f, fill(color, (a * 0.35f).toInt()))
                                    canvas.drawCircle(px, py, size * 0.3f, fill(Color.WHITE, a))
                                    break
                                }
                                target -= seg
                            }
                        }
                    }
                }
            }

            PenKind.RIBBON_TWIST -> {
                val fr = frames(pts, size * 0.3f)
                if (fr.size < 2) {
                    dot()
                } else {
                    val k = twoPi / (size * 4.5f)
                    val shift = if (live) t * 3f else 0f
                    for (i in 1 until fr.size) {
                        val f0 = fr[i - 1]
                        val f1 = fr[i]
                        val w0 = cos(f0.dist * k + shift) * size * 0.95f
                        val w1 = cos(f1.dist * k + shift) * size * 0.95f
                        val n0x = -sin(f0.ang)
                        val n0y = cos(f0.ang)
                        val n1x = -sin(f1.ang)
                        val n1y = cos(f1.ang)
                        val quad = Path()
                        quad.moveTo(f0.x + n0x * w0, f0.y + n0y * w0)
                        quad.lineTo(f1.x + n1x * w1, f1.y + n1y * w1)
                        quad.lineTo(f1.x - n1x * w1, f1.y - n1y * w1)
                        quad.lineTo(f0.x - n0x * w0, f0.y - n0y * w0)
                        quad.close()
                        val front = (w0 + w1) >= 0f
                        val p = fill(if (front) color else shade(color, 0.55f), a)
                        canvas.drawPath(quad, p)
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = 1.2f
                        canvas.drawPath(quad, p)
                    }
                }
            }

            PenKind.MUSIC_NOTES -> {
                val fr = frames(pts, size * 2.1f)
                for ((i, f) in fr.withIndex()) {
                    val tilt = (rng.nextFloat() - 0.5f) * 30f
                    val beamed = rng.nextFloat() < 0.4f
                    val bob = if (live) sin(t * 3f + i * 1.3f) * size * 0.35f else 0f
                    val pulse = if (live) 1f + 0.12f * sin(t * 4f + i) else 1f
                    drawNote(canvas, f.x, f.y + bob, size * 0.55f * pulse, tilt, color, a, beamed)
                }
            }

            PenKind.SCALE_SHIMMER -> {
                val fr = frames(pts, size * 0.62f)
                for ((i, f) in fr.withIndex()) {
                    val side = if (i % 2 == 0) 1f else -1f
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    val cx = f.x + nx * side * size * 0.42f
                    val cy = f.y + ny * side * size * 0.42f
                    val br = if (live) 0.75f + 0.25f * sin(t * 2.6f + i * 0.9f) else 0.75f + 0.25f * rng.nextFloat()
                    canvas.drawCircle(cx, cy, size * 0.58f, fill(shade(color, br), a))
                    canvas.drawCircle(
                        cx, cy, size * 0.58f,
                        stroke(shade(color, 0.45f), (a * 0.9f).toInt(), max(1f, size * 0.08f), Paint.Cap.ROUND)
                    )
                    canvas.drawArc(
                        RectF(cx - size * 0.34f, cy - size * 0.34f, cx + size * 0.34f, cy + size * 0.34f),
                        200f, 100f, false,
                        stroke(shade(color, 1f, 0.3f), (a * 0.7f).toInt(), max(1f, size * 0.09f), Paint.Cap.ROUND)
                    )
                }
            }

            PenKind.BARBED_WIRE -> {
                val fr = frames(pts, size * 0.2f)
                canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(color, a, size * 0.16f + 0.8f, Paint.Cap.ROUND))
                if (fr.size >= 2) {
                    val tw = Path()
                    for ((i, f) in fr.withIndex()) {
                        val off = sin(f.dist * (twoPi / (size * 1.1f))) * size * 0.22f
                        val x = f.x - sin(f.ang) * off
                        val y = f.y + cos(f.ang) * off
                        if (i == 0) tw.moveTo(x, y) else tw.lineTo(x, y)
                    }
                    canvas.drawPath(tw, stroke(shade(color, 0.75f), a, size * 0.13f + 0.7f, Paint.Cap.ROUND))
                }
                val barb = stroke(shade(color, 0.7f), a, size * 0.12f + 0.7f, Paint.Cap.ROUND)
                val quarter = pi / 4f
                val l = size * 0.55f
                for (f in frames(pts, size * 2.3f, size * 1.1f)) {
                    val a1 = f.ang + quarter
                    val a2 = f.ang - quarter
                    canvas.drawLine(f.x - cos(a1) * l, f.y - sin(a1) * l, f.x + cos(a1) * l, f.y + sin(a1) * l, barb)
                    canvas.drawLine(f.x - cos(a2) * l, f.y - sin(a2) * l, f.x + cos(a2) * l, f.y + sin(a2) * l, barb)
                }
            }

            PenKind.FILM_STRIP -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(shade(color, 0.3f), a, size * 2.1f, Paint.Cap.BUTT))
                canvas.drawPath(path, stroke(color, (a * 0.35f).toInt(), size * 1.35f, Paint.Cap.BUTT))
                val hole = fill(Color.WHITE, (a * 0.9f).toInt())
                val divider = stroke(shade(color, 0.3f), a, max(1f, size * 0.1f), Paint.Cap.BUTT)
                for (f in frames(pts, size * 0.85f)) {
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    for (sd in intArrayOf(-1, 1)) {
                        val cx = f.x + nx * sd * size * 0.84f
                        val cy = f.y + ny * sd * size * 0.84f
                        canvas.save()
                        canvas.rotate(toDeg(f.ang), cx, cy)
                        canvas.drawRoundRect(
                            RectF(cx - size * 0.17f, cy - size * 0.13f, cx + size * 0.17f, cy + size * 0.13f),
                            size * 0.05f, size * 0.05f, hole
                        )
                        canvas.restore()
                    }
                }
                for (f in frames(pts, size * 2.4f, size * 0.6f)) {
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    canvas.drawLine(f.x - nx * size * 0.65f, f.y - ny * size * 0.65f, f.x + nx * size * 0.65f, f.y + ny * size * 0.65f, divider)
                }
            }

            PenKind.CHECKER_RIBBON -> {
                val fr = frames(pts, size * 0.5f)
                val sq = size * 0.5f
                for ((i, f) in fr.withIndex()) {
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    for (r in 0..1) {
                        val off = (r - 0.5f) * sq
                        val cx = f.x + nx * off
                        val cy = f.y + ny * off
                        val dark = (i + r) % 2 == 0
                        canvas.save()
                        canvas.rotate(toDeg(f.ang), cx, cy)
                        canvas.drawRect(
                            cx - sq / 2f - 0.5f, cy - sq / 2f - 0.5f, cx + sq / 2f + 0.5f, cy + sq / 2f + 0.5f,
                            fill(if (dark) color else Color.WHITE, a)
                        )
                        canvas.restore()
                    }
                }
            }

            PenKind.CROSS_STITCH -> {
                val x1 = stroke(color, a, size * 0.14f + 0.7f, Paint.Cap.ROUND)
                val x2 = stroke(shade(color, 0.8f), a, size * 0.14f + 0.7f, Paint.Cap.ROUND)
                val h = size * 0.34f
                for ((i, f) in frames(pts, size * 0.8f).withIndex()) {
                    val p = if (i % 2 == 0) x1 else x2
                    canvas.drawLine(f.x - h, f.y - h, f.x + h, f.y + h, p)
                    canvas.drawLine(f.x - h, f.y + h, f.x + h, f.y - h, p)
                }
            }

            PenKind.BUNTING -> {
                val s = FreeDesignPens.sample(pts, size * 2.6f)
                if (s.size < 2) {
                    val fl = Path()
                    fl.moveTo(s[0].x - size * 0.4f, s[0].y)
                    fl.lineTo(s[0].x + size * 0.4f, s[0].y)
                    fl.lineTo(s[0].x, s[0].y + size * 0.95f)
                    fl.close()
                    canvas.drawPath(fl, fill(color, a))
                } else {
                    val string = stroke(shade(color, 0.5f), a, max(1f, size * 0.08f), Paint.Cap.ROUND)
                    for (i in 1 until s.size) {
                        val p0 = s[i - 1]
                        val p1 = s[i]
                        val mx = (p0.x + p1.x) / 2f
                        val cy = (p0.y + p1.y) / 2f + size * 1.6f
                        val path = Path()
                        path.moveTo(p0.x, p0.y)
                        path.quadTo(mx, cy, p1.x, p1.y)
                        canvas.drawPath(path, string)
                        for (j in 1..3) {
                            val tt = j / 4f
                            val omt = 1f - tt
                            val bx = omt * omt * p0.x + 2f * omt * tt * mx + tt * tt * p1.x
                            val by = omt * omt * p0.y + 2f * omt * tt * cy + tt * tt * p1.y
                            val fl = Path()
                            fl.moveTo(bx - size * 0.4f, by)
                            fl.lineTo(bx + size * 0.4f, by)
                            fl.lineTo(bx, by + size * 0.95f)
                            fl.close()
                            canvas.drawPath(fl, fill(hueShift(color, (i * 3 + j) * 47f), a))
                        }
                    }
                }
            }

            PenKind.TRAIN_TRACK -> {
                val fr = frames(pts, size * 0.2f)
                if (fr.size < 2) {
                    dot()
                } else {
                    val tie = stroke(shade(color, 0.55f), a, size * 0.24f, Paint.Cap.BUTT)
                    for (f in frames(pts, size * 0.75f)) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        canvas.drawLine(f.x - nx * size * 0.8f, f.y - ny * size * 0.8f, f.x + nx * size * 0.8f, f.y + ny * size * 0.8f, tie)
                    }
                    val ra = Path()
                    val rb = Path()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val ax = f.x + nx * size * 0.55f
                        val ay = f.y + ny * size * 0.55f
                        val bx = f.x - nx * size * 0.55f
                        val by = f.y - ny * size * 0.55f
                        if (i == 0) {
                            ra.moveTo(ax, ay)
                            rb.moveTo(bx, by)
                        } else {
                            ra.lineTo(ax, ay)
                            rb.lineTo(bx, by)
                        }
                    }
                    val rail = stroke(color, a, size * 0.16f + 0.8f, Paint.Cap.ROUND)
                    canvas.drawPath(ra, rail)
                    canvas.drawPath(rb, rail)
                }
            }

            else -> Unit
        }
    }

    /** یک نت موسیقی؛ [beamed] یعنی دو نت پیوسته با خط اتصال. */
    private fun drawNote(
        canvas: Canvas, x: Float, y: Float, r: Float, rotDeg: Float,
        color: Int, a: Int, beamed: Boolean
    ) {
        val body = fill(color, a)
        val line = stroke(color, a, r * 0.2f, Paint.Cap.ROUND)
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rotDeg)
        canvas.save()
        canvas.rotate(-20f)
        canvas.drawOval(RectF(-r * 0.62f, -r * 0.42f, r * 0.62f, r * 0.42f), body)
        canvas.restore()
        canvas.drawLine(r * 0.55f, -r * 0.1f, r * 0.55f, -r * 2.2f, line)
        if (beamed) {
            canvas.save()
            canvas.translate(r * 1.6f, -r * 0.35f)
            canvas.rotate(-20f)
            canvas.drawOval(RectF(-r * 0.62f, -r * 0.42f, r * 0.62f, r * 0.42f), body)
            canvas.restore()
            canvas.drawLine(r * 2.15f, -r * 0.45f, r * 2.15f, -r * 2.5f, line)
            canvas.drawLine(r * 0.55f, -r * 2.2f, r * 2.15f, -r * 2.5f, stroke(color, a, r * 0.36f, Paint.Cap.BUTT))
        } else {
            val flag = Path()
            flag.moveTo(r * 0.55f, -r * 2.2f)
            flag.quadTo(r * 1.5f, -r * 1.7f, r * 1.1f, -r * 0.95f)
            canvas.drawPath(flag, line)
        }
        canvas.restore()
    }
}
