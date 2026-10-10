package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * قلم‌های تازهٔ طراحی آزاد. همهٔ آن‌ها با یک رنگ پایه کشیده می‌شوند؛
 * رنگ‌آمیزی رنگین‌کمان و چندرنگی را FreeDesignPens.drawStyled روی آن‌ها اعمال می‌کند.
 */
object FreeDesignPensExtra {

    /** تعداد لایه‌هایی که قلم باید جدا از هم روی کل ضربه بکشد (برای رنگ‌آمیزی تکه‌تکه بدون لک). */
    fun passCount(kind: PenKind): Int = when (kind) {
        PenKind.TUBE -> 3
        PenKind.SOFT_GLOW -> 2
        else -> 1
    }

    /** قلم‌هایی که «مهر» می‌زنند؛ طول تکهٔ رنگ‌آمیزی‌شان باید از فاصلهٔ مهرها بیشتر باشد. */
    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.FIREWORK -> size * 3.4f
        PenKind.SNOW -> size * 1.9f
        PenKind.RINGS -> size * 1.7f
        PenKind.GLOSSY_HEART -> size * 1.6f
        PenKind.BUBBLES -> size * 1.5f
        PenKind.TWINKLE -> size * 1.4f
        PenKind.STAR_STAMP -> size * 1.15f
        PenKind.NEON_DOTS -> size * 1.15f
        PenKind.BEADS -> size * 0.95f
        PenKind.CHAIN -> size * 1.05f
        PenKind.FLAME -> size * 0.85f
        PenKind.SPARKLER -> size * 0.55f
        PenKind.COLOR_BEAM -> size * 0.22f
        PenKind.CONFETTI -> size * 0.55f
        PenKind.GALAXY -> size * 0.3f
        PenKind.DOT_MATRIX -> size * 1.0f
        PenKind.PETAL -> size * 1.25f
        PenKind.CLOUD -> size * 1.3f
        PenKind.COMET -> size * 1.1f
        PenKind.GEM -> size * 1.25f
        PenKind.MOON -> size * 1.3f
        PenKind.LACE -> size * 1.15f
        PenKind.PATTERN_BRUSH, PenKind.TILE_TEXTURE -> size * 1.0f
        PenKind.SHAPE_BRUSH, PenKind.NEON_NECKLACE -> size * 1.25f
        PenKind.INK_BURST -> size * 0.9f
        PenKind.BUBBLE_FOAM -> size * 0.75f
        PenKind.SAKURA_TRAIL -> size * 1.05f
        PenKind.COMET_DUST -> size * 0.35f
        PenKind.SPRING -> size * 0.9f
        PenKind.STITCH -> size * 1.8f
        PenKind.SKETCH -> size * 1.5f
        PenKind.DRIP -> size * 1.6f
        PenKind.KHATAM, PenKind.ESLIMI -> size * 1.5f
        PenKind.SPLATTER -> size * 1.2f
        PenKind.FIREFLY, PenKind.HEARTBEAT -> size * 1.5f
        PenKind.DANDELION -> size * 1.4f
        PenKind.RIPPLE -> size * 2.0f
        PenKind.ZIGZAG, PenKind.ROPE, PenKind.WASHI_TAPE, PenKind.HATCH, PenKind.AURORA_FLOW -> size * 0.5f
        else -> 0f
    }

    fun isStamp(kind: PenKind): Boolean = stampStep(kind, 1f) > 0f

    fun draw(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        rng: Random,
        pass: Int = -1
    ) {
        if (pts.isEmpty()) return
        when (kind) {
            PenKind.BEADS -> {
                val r = size * 0.5f
                for (pt in sampled(pts, size * 0.95f)) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.shader = RadialGradient(
                        pt.x - r * 0.3f, pt.y - r * 0.35f, r * 1.25f,
                        intArrayOf(shade(color, 1f, 0.3f), color, shade(color, 0.55f)),
                        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                    )
                    p.alpha = a.coerceIn(0, 255)
                    canvas.drawCircle(pt.x, pt.y, r, p)
                }
            }
            PenKind.NEON_DOTS -> {
                val r = size * 0.32f
                val glow = fill(color, (a * 0.55f).toInt())
                glow.maskFilter = BlurMaskFilter(size * 0.6f, BlurMaskFilter.Blur.NORMAL)
                val dot = fill(color, a)
                val core = fill(Color.WHITE, a)
                for (pt in sampled(pts, size * 1.15f)) {
                    canvas.drawCircle(pt.x, pt.y, r * 2.1f, glow)
                    canvas.drawCircle(pt.x, pt.y, r, dot)
                    canvas.drawCircle(pt.x, pt.y, r * 0.45f, core)
                }
            }
            PenKind.FAN_BRUSH -> bristles(canvas, pts, color, size, a, rng, 7, size * 0.24f, size * 0.2f)
            PenKind.STRIPES -> bristles(canvas, pts, color, size, a, rng, 13, size * 0.12f, size * 0.07f + 0.8f)
            PenKind.STAR_STAMP -> {
                for (pt in sampled(pts, size * 1.15f)) {
                    val r = size * (0.5f + rng.nextFloat() * 0.5f)
                    val rot = rng.nextFloat() * 72f
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.shader = RadialGradient(
                        pt.x, pt.y, r,
                        intArrayOf(shade(color, 1f, 0.35f), color, shade(color, 0.7f)),
                        floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
                    )
                    p.alpha = a.coerceIn(0, 255)
                    canvas.save()
                    canvas.rotate(rot, pt.x, pt.y)
                    FreeDesignPens.drawStar(canvas, pt.x, pt.y, r, p)
                    canvas.restore()
                }
            }
            PenKind.TWINKLE -> {
                for (pt in sampled(pts, size * 1.4f)) {
                    val r = size * (0.55f + rng.nextFloat() * 0.7f)
                    val halo = Paint(Paint.ANTI_ALIAS_FLAG)
                    halo.shader = RadialGradient(
                        pt.x, pt.y, r * 1.1f,
                        intArrayOf(
                            withAlpha(Color.WHITE, (a * 0.85f).toInt()),
                            withAlpha(color, (a * 0.35f).toInt()),
                            withAlpha(color, 0)
                        ),
                        floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(pt.x, pt.y, r * 1.1f, halo)
                    val path = Path()
                    path.moveTo(pt.x, pt.y - r)
                    path.quadTo(pt.x + r * 0.12f, pt.y - r * 0.12f, pt.x + r, pt.y)
                    path.quadTo(pt.x + r * 0.12f, pt.y + r * 0.12f, pt.x, pt.y + r)
                    path.quadTo(pt.x - r * 0.12f, pt.y + r * 0.12f, pt.x - r, pt.y)
                    path.quadTo(pt.x - r * 0.12f, pt.y - r * 0.12f, pt.x, pt.y - r)
                    path.close()
                    canvas.save()
                    canvas.rotate(rng.nextFloat() * 20f - 10f, pt.x, pt.y)
                    canvas.drawPath(path, fill(Color.WHITE, a))
                    canvas.restore()
                }
            }
            PenKind.TUBE -> tubePass(canvas, pts, color, size, a, pass)
            PenKind.COLOR_BEAM -> {
                // پرتو رنگین: رد نور نرم و پیوسته با موهای نوری کوتاه و متراکم (حس اسپارکلر نرم)
                val path = FreeDesignPens.smoothPath(pts)
                val hsv = FloatArray(3)
                Color.colorToHSV(color, hsv)
                val bright = Color.HSVToColor(a, floatArrayOf(hsv[0], (hsv[1] * 0.55f).coerceAtMost(0.85f), 1f))
                val soft = Color.HSVToColor(a, floatArrayOf(hsv[0], (hsv[1] * 0.4f).coerceAtMost(0.7f), 1f))
                // هالهٔ بیرونی نرم
                val halo = stroke(soft, (a * 0.22f).toInt().coerceAtLeast(24), size * 2.4f, Paint.Cap.ROUND)
                halo.maskFilter = BlurMaskFilter(size * 1.25f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, halo)
                // لایهٔ درخشش رنگی
                val glow = stroke(bright, (a * 0.48f).toInt(), size * 1.05f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 0.45f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, glow)
                // هستهٔ رنگی + سفید
                canvas.drawPath(path, stroke(bright, a, size * 0.32f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.16f, Paint.Cap.ROUND))
                // موهای نوری کوتاه و خیلی متراکم، تقریباً عمود بر مسیر
                val step = (size * 0.11f).coerceAtLeast(1.0f)
                val samples = sampled(pts, step)
                for (i in samples.indices) {
                    val pt = samples[i]
                    // جهت تقریبی مسیر برای پخش عمود بر حرکت
                    val tangentAng = if (i + 1 < samples.size) {
                        kotlin.math.atan2(
                            (samples[i + 1].y - pt.y).toDouble(),
                            (samples[i + 1].x - pt.x).toDouble()
                        ).toFloat()
                    } else if (i > 0) {
                        kotlin.math.atan2(
                            (pt.y - samples[i - 1].y).toDouble(),
                            (pt.x - samples[i - 1].x).toDouble()
                        ).toFloat()
                    } else 0f
                    val normal = tangentAng + (PI / 2.0).toFloat()
                    val n = 24 + rng.nextInt(13)
                    for (k in 0 until n) {
                        // پخش واقعی جرقه‌ها به دو سوی محور، با زاویه‌های متقارن
                        val side = if (rng.nextBoolean()) 0f else PI.toFloat()
                        val ang = normal + side + (rng.nextFloat() - 0.5f) * 0.72f
                        val len = size * (0.12f + rng.nextFloat() * 0.72f)
                        val t = rng.nextFloat()
                        val c = when {
                            t > 0.75f -> Color.WHITE
                            t > 0.35f -> bright
                            else -> soft
                        }
                        val alphaRay = (a * (0.25f + 0.55f * rng.nextFloat())).toInt().coerceIn(18, 255)
                        val w = 0.28f + rng.nextFloat() * 0.52f
                        val pa = stroke(c, alphaRay, w, Paint.Cap.ROUND)
                        canvas.drawLine(
                            pt.x, pt.y,
                            pt.x + cos(ang) * len,
                            pt.y + sin(ang) * len,
                            pa
                        )
                    }
                }
            }
            PenKind.SPARKLER -> {
                // جرقهٔ درخشان: هستهٔ روشن + هالهٔ محو + ذرات شعاعی متراکم (حس اسپارکلر)
                val path = FreeDesignPens.smoothPath(pts)
                val coreColor = shade(color, 1f, 0.15f)
                val warm = Color.HSVToColor(
                    a,
                    floatArrayOf(
                        run {
                            val hsv = FloatArray(3)
                            Color.colorToHSV(color, hsv)
                            hsv[0]
                        },
                        0.25f,
                        1f
                    )
                )
                // لایهٔ هالهٔ بیرونی
                val outer = stroke(withAlpha(coreColor, (a * 0.35f).toInt()), (a * 0.35f).toInt(), size * 2.4f, Paint.Cap.ROUND)
                outer.maskFilter = BlurMaskFilter(size * 1.35f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, outer)
                // لایهٔ درخشش میانی
                val mid = stroke(warm, (a * 0.65f).toInt(), size * 1.15f, Paint.Cap.ROUND)
                mid.maskFilter = BlurMaskFilter(size * 0.55f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, mid)
                // هستهٔ سفید/روشن
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.42f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(coreColor, a, size * 0.22f, Paint.Cap.ROUND))
                // جرقه‌های شعاعی متراکم
                val step = (size * 0.28f).coerceAtLeast(2.5f)
                for (pt in sampled(pts, step)) {
                    val n = 10 + rng.nextInt(8)
                    for (k in 0 until n) {
                        val ang = rng.nextFloat() * (2 * PI).toFloat()
                        val len = size * (0.35f + rng.nextFloat() * 2.4f)
                        val bright = rng.nextFloat()
                        val c = when {
                            bright > 0.72f -> Color.WHITE
                            bright > 0.4f -> warm
                            else -> coreColor
                        }
                        val alphaRay = (a * (0.35f + 0.65f * rng.nextFloat())).toInt().coerceIn(20, 255)
                        val w = 0.7f + rng.nextFloat() * 1.6f
                        val pa = stroke(c, alphaRay, w, Paint.Cap.ROUND)
                        val ex = pt.x + cos(ang) * len
                        val ey = pt.y + sin(ang) * len
                        canvas.drawLine(pt.x, pt.y, ex, ey, pa)
                        // نوک درخشان
                        if (bright > 0.55f) {
                            canvas.drawCircle(ex, ey, 0.9f + rng.nextFloat() * 1.4f, fill(Color.WHITE, alphaRay))
                        }
                    }
                    // ذرات شناور کوچک اطراف مسیر
                    if (rng.nextFloat() < 0.55f) {
                        val ox = pt.x + (rng.nextFloat() - 0.5f) * size * 2.2f
                        val oy = pt.y + (rng.nextFloat() - 0.5f) * size * 2.2f
                        canvas.drawCircle(ox, oy, 0.8f + rng.nextFloat() * 1.8f, fill(Color.WHITE, (a * 0.7f).toInt()))
                    }
                }
            }
            PenKind.FLAT_BRUSH -> {
                val s = sampled(pts, size * 1.2f)
                val path = Path()
                path.moveTo(s[0].x, s[0].y)
                if (s.size == 1) path.lineTo(s[0].x + 0.2f, s[0].y)
                for (i in 1 until s.size) path.lineTo(s[i].x, s[i].y)
                val p = stroke(color, a, size * 1.9f, Paint.Cap.BUTT)
                p.strokeJoin = Paint.Join.MITER
                p.strokeMiter = 4f
                canvas.drawPath(path, p)
            }
            PenKind.RINGS -> {
                for (pt in sampled(pts, size * 1.7f)) {
                    val r0 = size * (0.7f + rng.nextFloat() * 1.1f)
                    val rings = 3 + rng.nextInt(3)
                    for (k in 0 until rings) {
                        val rr = r0 * (1f - k / rings.toFloat())
                        canvas.drawCircle(
                            pt.x, pt.y, rr,
                            stroke(hueShift(color, k * 22f), (a * 0.9f).toInt(), 1.3f, Paint.Cap.ROUND)
                        )
                    }
                }
            }
            PenKind.FIREWORK -> {
                for (pt in sampled(pts, size * 3.4f)) {
                    val n = 16 + rng.nextInt(8)
                    val r1 = size * (1.4f + rng.nextFloat() * 2.2f)
                    for (k in 0 until n) {
                        val ang = (k.toFloat() / n) * (2 * PI).toFloat() + rng.nextFloat() * 0.15f
                        val len = r1 * (0.55f + rng.nextFloat() * 0.45f)
                        val r0 = size * 0.25f
                        val c = if (rng.nextFloat() < 0.25f) Color.WHITE else hueShift(color, (rng.nextFloat() - 0.5f) * 50f)
                        val pa = stroke(c, (a * (0.55f + 0.45f * rng.nextFloat())).toInt(), 1.4f, Paint.Cap.ROUND)
                        val ex = pt.x + cos(ang) * len
                        val ey = pt.y + sin(ang) * len
                        canvas.drawLine(pt.x + cos(ang) * r0, pt.y + sin(ang) * r0, ex, ey, pa)
                        canvas.drawCircle(ex, ey, 1.4f, fill(c, a))
                    }
                }
            }
            PenKind.BUBBLES -> {
                for (pt in sampled(pts, size * 1.5f)) {
                    val r = size * (0.5f + rng.nextFloat() * 1.1f)
                    val body = Paint(Paint.ANTI_ALIAS_FLAG)
                    body.shader = RadialGradient(
                        pt.x, pt.y, r,
                        intArrayOf(
                            withAlpha(color, 0),
                            withAlpha(color, (a * 0.18f).toInt()),
                            withAlpha(Color.WHITE, (a * 0.45f).toInt())
                        ),
                        floatArrayOf(0.4f, 0.8f, 1f), Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(pt.x, pt.y, r, body)
                    canvas.drawCircle(pt.x, pt.y, r, stroke(Color.WHITE, (a * 0.75f).toInt(), 1.5f, Paint.Cap.ROUND))
                    val hl = RectF(pt.x - r * 0.55f, pt.y - r * 0.62f, pt.x - r * 0.15f, pt.y - r * 0.3f)
                    canvas.drawOval(hl, fill(Color.WHITE, (a * 0.85f).toInt()))
                }
            }
            PenKind.GLOSSY_HEART -> {
                for (pt in sampled(pts, size * 1.6f)) {
                    val r = size * (0.75f + rng.nextFloat() * 0.6f)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.shader = RadialGradient(
                        pt.x - r * 0.35f, pt.y - r * 0.5f, r * 1.7f,
                        intArrayOf(shade(color, 1f, 0.35f), color, shade(color, 0.6f)),
                        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                    )
                    p.alpha = a.coerceIn(0, 255)
                    FreeDesignPens.drawHeart(canvas, pt.x, pt.y, r, p)
                    canvas.drawOval(
                        RectF(pt.x - r * 0.62f, pt.y - r * 0.72f, pt.x - r * 0.2f, pt.y - r * 0.42f),
                        fill(Color.WHITE, (a * 0.8f).toInt())
                    )
                }
            }
            PenKind.SOFT_GLOW -> {
                val path = FreeDesignPens.smoothPath(pts)
                if (pass == -1 || pass == 0) {
                    val g = stroke(color, (a * 0.5f).toInt(), size * 2.8f, Paint.Cap.ROUND)
                    g.maskFilter = BlurMaskFilter(size * 1.2f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawPath(path, g)
                }
                if (pass == -1 || pass == 1) {
                    val m = stroke(color, a, size * 1.2f, Paint.Cap.ROUND)
                    m.maskFilter = BlurMaskFilter(size * 0.35f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawPath(path, m)
                    val c = stroke(Color.WHITE, (a * 0.55f).toInt(), size * 0.4f, Paint.Cap.ROUND)
                    c.maskFilter = BlurMaskFilter(size * 0.15f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawPath(path, c)
                }
            }
            PenKind.FLAME -> {
                for (pt in sampled(pts, size * 0.58f)) {
                    val h = size * (1.8f + rng.nextFloat() * 2.5f)
                    val w = size * (0.42f + rng.nextFloat() * 0.26f)
                    val tilt = (rng.nextFloat() - 0.5f) * size * 1.1f
                    fun tongue(scale: Float, shift: Float, colors: IntArray) {
                        val tw = w * scale
                        val th = h * scale
                        val tx = pt.x + shift
                        val path = Path().apply {
                            moveTo(tx - tw, pt.y)
                            cubicTo(tx - tw * 1.15f, pt.y - th * 0.32f, tx + tilt * 0.25f, pt.y - th * 0.55f, tx + tilt, pt.y - th)
                            cubicTo(tx + tw * 0.2f, pt.y - th * 0.62f, tx + tw * 1.12f, pt.y - th * 0.28f, tx + tw, pt.y)
                            quadTo(tx, pt.y + tw * 0.45f, tx - tw, pt.y)
                            close()
                        }
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = LinearGradient(tx, pt.y, tx + tilt, pt.y - th,
                                colors, floatArrayOf(0f, 0.34f, 0.72f, 1f), Shader.TileMode.CLAMP)
                            alpha = a.coerceIn(0, 255)
                        }
                        canvas.drawPath(path, paint)
                    }
                    // هالهٔ حرارتی، بدنهٔ نارنجی و مغز زرد/سفید؛ فرم شعله نامتقارن و زنده
                    tongue(1.22f, 0f, intArrayOf(0x00FF3300, 0x55FF2400, 0x22FF6D00, 0x00FFD180))
                    tongue(0.82f, -w * 0.12f, intArrayOf(0xFFFF2400.toInt(), 0xFFFF6D00.toInt(), 0xFFFFC107.toInt(), 0x00FFF59D))
                    tongue(0.38f, w * 0.08f, intArrayOf(0xFFFF6D00.toInt(), 0xFFFFD54F.toInt(), 0xFFFFF8E1.toInt(), 0x00FFFFFF))
                }
            }
            PenKind.SNOW -> {
                for (pt in sampled(pts, size * 1.9f)) {
                    val r = size * (0.5f + rng.nextFloat() * 0.7f)
                    val p = stroke(color, a, 1.5f, Paint.Cap.ROUND)
                    for (k in 0 until 6) {
                        val ang = Math.toRadians((k * 60).toDouble()).toFloat()
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang) * r, pt.y + sin(ang) * r, p)
                        val bx = pt.x + cos(ang) * r * 0.6f
                        val by = pt.y + sin(ang) * r * 0.6f
                        for (sign in intArrayOf(-1, 1)) {
                            val ba = ang + sign * 0.6f
                            canvas.drawLine(bx, by, bx + cos(ba) * r * 0.35f, by + sin(ba) * r * 0.35f, p)
                        }
                    }
                    canvas.drawCircle(pt.x, pt.y, r * 0.12f, fill(color, a))
                }
            }
            PenKind.CONFETTI -> {
                for (pt in sampled(pts, size * 0.55f)) {
                    val n = 1 + rng.nextInt(2)
                    for (k in 0 until n) {
                        val cx = pt.x + (rng.nextFloat() - 0.5f) * size * 1.2f
                        val cy = pt.y + (rng.nextFloat() - 0.5f) * size * 1.2f
                        val w = size * (0.25f + rng.nextFloat() * 0.4f)
                        val h = size * (0.12f + rng.nextFloat() * 0.18f)
                        val c = hueShift(color, (rng.nextFloat() - 0.5f) * 80f)
                        canvas.save()
                        canvas.rotate(rng.nextFloat() * 180f, cx, cy)
                        canvas.drawRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, fill(c, a))
                        canvas.restore()
                    }
                }
            }
            PenKind.CHAIN -> {
                val s = sampled(pts, size * 1.05f)
                for (i in s.indices) {
                    val cur = s[i]
                    val prev = if (i > 0) s[i - 1] else if (s.size > 1) s[1] else cur
                    val ang = Math.toDegrees(
                        atan2((cur.y - prev.y).toDouble(), (cur.x - prev.x).toDouble())
                    ).toFloat()
                    canvas.save()
                    canvas.rotate(ang, cur.x, cur.y)
                    val oval = if (i % 2 == 0)
                        RectF(cur.x - size * 0.62f, cur.y - size * 0.34f, cur.x + size * 0.62f, cur.y + size * 0.34f)
                    else
                        RectF(cur.x - size * 0.42f, cur.y - size * 0.16f, cur.x + size * 0.42f, cur.y + size * 0.16f)
                    canvas.drawOval(oval, stroke(shade(color, 0.7f), a, size * 0.2f, Paint.Cap.ROUND))
                    canvas.drawOval(oval, stroke(shade(color, 1f, 0.45f), (a * 0.8f).toInt(), size * 0.07f + 0.5f, Paint.Cap.ROUND))
                    canvas.restore()
                }
            }
            PenKind.INK_WASH -> {
                val broad = stroke(color, (a * 0.12f).toInt(), size * 2.2f, Paint.Cap.ROUND)
                broad.maskFilter = BlurMaskFilter(size * 0.8f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(FreeDesignPens.smoothPath(pts), broad)
                canvas.drawPath(
                    FreeDesignPens.smoothPath(pts),
                    stroke(color, (a * 0.42f).toInt(), size * 0.85f, Paint.Cap.ROUND)
                )
                for (pt in sampled(pts, size * 1.1f)) {
                    canvas.drawCircle(
                        pt.x + (rng.nextFloat() - 0.5f) * size,
                        pt.y + (rng.nextFloat() - 0.5f) * size,
                        size * (0.15f + rng.nextFloat() * 0.28f),
                        fill(color, (a * 0.12f).toInt())
                    )
                }
            }
            PenKind.GOLD_LEAF -> {
                val p = stroke(color, a, size * 0.95f, Paint.Cap.ROUND)
                p.shader = LinearGradient(
                    0f, -size, size * 2f, size,
                    intArrayOf(0xFFFFF59D.toInt(), color, 0xFFFF8F00.toInt(), 0xFFFFF59D.toInt()),
                    null, Shader.TileMode.MIRROR
                )
                canvas.drawPath(FreeDesignPens.smoothPath(pts), p)
                for (pt in sampled(pts, size * 1.4f)) {
                    canvas.drawCircle(pt.x, pt.y, size * 0.09f, fill(Color.WHITE, (a * 0.65f).toInt()))
                }
            }
            PenKind.DOT_MATRIX -> {
                val step = size * 0.95f
                for (pt in sampled(pts, step)) {
                    val base = size * 0.48f
                    for (ix in -1..1) for (iy in -1..1) {
                        val r = base * (0.28f + (ix + iy + 2) * 0.06f)
                        canvas.drawCircle(
                            pt.x + ix * size * 0.42f,
                            pt.y + iy * size * 0.42f,
                            r,
                            fill(color, (a * (0.55f + rng.nextFloat() * 0.45f)).toInt())
                        )
                    }
                }
            }
            PenKind.PETAL -> {
                val s = sampled(pts, size * 1.25f)
                for (i in s.indices) {
                    val cur = s[i]
                    val prev = if (i > 0) s[i - 1] else cur
                    val ang = atan2((cur.y - prev.y).toDouble(), (cur.x - prev.x).toDouble()).toFloat()
                    val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(0f, 0f, size,
                            intArrayOf(0xFFFFF5F8.toInt(), color, shade(color, 0.62f)),
                            null, Shader.TileMode.CLAMP)
                        alpha = a
                    }
                    canvas.save()
                    canvas.translate(cur.x, cur.y)
                    canvas.rotate(Math.toDegrees(ang.toDouble()).toFloat())
                    val path = Path()
                    path.moveTo(0f, 0f)
                    path.quadTo(size * 0.9f, -size * 0.65f, size * 1.15f, 0f)
                    path.quadTo(size * 0.9f, size * 0.65f, 0f, 0f)
                    path.close()
                    canvas.drawPath(path, petal)
                    canvas.restore()
                }
            }
            PenKind.CLOUD -> {
                for (pt in sampled(pts, size * 1.3f)) {
                    val p = fill(Color.WHITE, (a * 0.22f).toInt())
                    canvas.drawCircle(pt.x - size * 0.35f, pt.y, size * 0.48f, p)
                    canvas.drawCircle(pt.x, pt.y - size * 0.12f, size * 0.65f, p)
                    canvas.drawCircle(pt.x + size * 0.42f, pt.y, size * 0.5f, p)
                    canvas.drawCircle(pt.x, pt.y + size * 0.2f, size * 0.55f, p)
                }
                canvas.drawPath(
                    FreeDesignPens.smoothPath(pts),
                    stroke(color, (a * 0.34f).toInt(), size * 0.45f, Paint.Cap.ROUND)
                )
            }
            PenKind.COMET -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(color, (a * 0.2f).toInt(), size * 2.4f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(color, (a * 0.72f).toInt(), size * 0.7f, Paint.Cap.ROUND))
                for (i in 0..7) {
                    val pt = pts[(pts.size - 1 - i * maxOf(1, pts.size / 8)).coerceAtLeast(0)]
                    val rr = size * (0.08f + (7 - i) * 0.025f)
                    canvas.drawCircle(pt.x, pt.y, rr, fill(Color.WHITE, (a * (0.85f - i * 0.08f)).toInt()))
                }
            }
            PenKind.GEM -> {
                for (pt in sampled(pts, size * 1.25f)) {
                    val r = size * (0.55f + rng.nextFloat() * 0.25f)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(-r, -r, r, r,
                            intArrayOf(0xFFE1BEE7.toInt(), color, shade(color, 0.58f)),
                            null, Shader.TileMode.CLAMP)
                        alpha = a
                    }
                    val path = Path()
                    path.moveTo(pt.x, pt.y - r)
                    path.lineTo(pt.x + r * 0.75f, pt.y)
                    path.lineTo(pt.x, pt.y + r)
                    path.lineTo(pt.x - r * 0.75f, pt.y)
                    path.close()
                    canvas.drawPath(path, p)
                    canvas.drawCircle(pt.x - r * 0.2f, pt.y - r * 0.28f, r * 0.13f, fill(Color.WHITE, (a * 0.8f).toInt()))
                }
            }
            PenKind.EMBOSS -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.55f).toInt(), size * 1.05f, Paint.Cap.ROUND).apply {
                    strokeWidth = size * 1.05f
                })
                canvas.save()
                canvas.translate(size * 0.16f, size * 0.16f)
                canvas.drawPath(path, stroke(shade(color, 0.55f), a, size * 0.92f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.drawPath(path, stroke(color, (a * 0.75f).toInt(), size * 0.58f, Paint.Cap.ROUND))
            }
            PenKind.GALAXY -> {
                val neb = stroke(color, (a * 0.22f).toInt(), size * 2.6f, Paint.Cap.ROUND)
                neb.maskFilter = BlurMaskFilter(size * 1.3f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(FreeDesignPens.smoothPath(pts), neb)
                for (pt in sampled(pts, size * 0.3f)) {
                    val n = 3 + rng.nextInt(4)
                    for (k in 0 until n) {
                        val ang = rng.nextFloat() * (2 * PI).toFloat()
                        val dist = rng.nextFloat() * size * 1.15f
                        val rr = 0.5f + rng.nextFloat() * rng.nextFloat() * 2.4f
                        val c = if (rng.nextFloat() < 0.3f) Color.WHITE else hueShift(color, (rng.nextFloat() - 0.5f) * 60f)
                        canvas.drawCircle(
                            pt.x + cos(ang) * dist, pt.y + sin(ang) * dist, rr,
                            fill(c, (a * (0.5f + 0.5f * rng.nextFloat())).toInt())
                        )
                    }
                }
            }
            PenKind.REED -> {
                // نوک پهنِ ۴۵ درجه: پهنای خط با جهت حرکت دست عوض می‌شود (مثل قلم نی خوشنویسی)
                val s = sampled(pts, 2.5f)
                val ang = Math.toRadians(-45.0)
                val hx = (cos(ang) * size * 0.55).toFloat()
                val hy = (sin(ang) * size * 0.55).toFloat()
                val paint = fill(color, a)
                if (s.size == 1) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, paint)
                } else {
                    for (i in 1 until s.size) {
                        val p0 = s[i - 1]
                        val p1 = s[i]
                        val q = Path()
                        q.moveTo(p0.x - hx, p0.y - hy)
                        q.lineTo(p0.x + hx, p0.y + hy)
                        q.lineTo(p1.x + hx, p1.y + hy)
                        q.lineTo(p1.x - hx, p1.y - hy)
                        q.close()
                        canvas.drawPath(q, paint)
                    }
                }
            }
            PenKind.STITCH -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(shade(color, 0.5f), (a * 0.22f).toInt(), size * 0.62f, Paint.Cap.ROUND))
                val dash = stroke(color, a, size * 0.28f, Paint.Cap.ROUND)
                dash.pathEffect = DashPathEffect(floatArrayOf(size * 1.1f, size * 0.7f), 0f)
                canvas.drawPath(path, dash)
            }
            PenKind.SKETCH -> {
                val s = sampled(pts, 5f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.12f + 0.6f, fill(color, a))
                } else {
                    for (k in 0 until 3) {
                        val jx = (rng.nextFloat() - 0.5f) * size * 0.5f
                        val jy = (rng.nextFloat() - 0.5f) * size * 0.5f
                        val path = Path()
                        for ((i, pt) in s.withIndex()) {
                            val x = pt.x + jx + (rng.nextFloat() - 0.5f) * size * 0.18f
                            val y = pt.y + jy + (rng.nextFloat() - 0.5f) * size * 0.18f
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val al = (a * (0.45f + 0.2f * k)).toInt().coerceAtMost(255)
                        canvas.drawPath(path, stroke(color, al, size * 0.16f + 0.6f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.DRIP -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(color, a, size * 0.95f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.22f).toInt(), size * 0.22f, Paint.Cap.ROUND))
                for (pt in sampled(pts, size * 1.6f)) {
                    if (rng.nextFloat() < 0.45f) {
                        val len = size * (0.8f + rng.nextFloat() * 2.6f)
                        val w = size * (0.16f + rng.nextFloat() * 0.12f)
                        canvas.drawLine(pt.x, pt.y, pt.x, pt.y + len, stroke(color, a, w * 2f, Paint.Cap.ROUND))
                        canvas.drawCircle(pt.x, pt.y + len, w * 1.5f, fill(color, a))
                    }
                }
            }
            PenKind.MOON -> {
                for (pt in sampled(pts, size * 1.3f)) {
                    val r = size * (0.5f + rng.nextFloat() * 0.2f)
                    val outer = Path().apply { addCircle(pt.x, pt.y, r, Path.Direction.CW) }
                    val inner = Path().apply { addCircle(pt.x + r * 0.45f, pt.y - r * 0.1f, r * 0.82f, Path.Direction.CW) }
                    outer.op(inner, Path.Op.DIFFERENCE)
                    canvas.save()
                    canvas.rotate(rng.nextFloat() * 360f, pt.x, pt.y)
                    canvas.drawPath(outer, fill(color, a))
                    canvas.restore()
                }
            }
            PenKind.SPRING -> {
                val s = sampled(pts, size * 0.55f)
                val coil = stroke(color, a, size * 0.16f + 0.8f, Paint.Cap.ROUND)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.3f, coil)
                } else {
                    for (i in 1 until s.size) {
                        val p0 = s[i - 1]
                        val p1 = s[i]
                        val ang = Math.toDegrees(atan2((p1.y - p0.y).toDouble(), (p1.x - p0.x).toDouble())).toFloat()
                        canvas.save()
                        canvas.rotate(ang, p1.x, p1.y)
                        canvas.drawOval(RectF(p1.x - size * 0.28f, p1.y - size * 0.62f, p1.x + size * 0.28f, p1.y + size * 0.62f), coil)
                        canvas.restore()
                    }
                }
            }
            PenKind.LACE -> {
                val ring = stroke(color, a, size * 0.13f + 0.7f, Paint.Cap.ROUND)
                val dot = fill(color, a)
                for (pt in sampled(pts, size * 1.15f)) {
                    canvas.drawCircle(pt.x, pt.y, size * 0.5f, ring)
                    canvas.drawCircle(pt.x, pt.y, size * 0.12f, dot)
                }
                canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(color, (a * 0.5f).toInt(), size * 0.1f + 0.6f, Paint.Cap.ROUND))
            }
            else -> drawKidsDoodleAndNew(canvas, pts, kind, color, size, a, rng)
        }
    }

    private fun drawKidsDoodleAndNew(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        rng: Random
    ) {
        when (kind) {
            PenKind.LINE_BRUSH -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(color, a, size * 0.72f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(shade(color, 1f, 0.35f), (a * 0.32f).toInt(), size * 0.22f, Paint.Cap.ROUND))
            }
            PenKind.PATTERN_BRUSH -> {
                val path = FreeDesignPens.smoothPath(pts)
                val p = stroke(color, a, size * 1.05f, Paint.Cap.ROUND)
                p.pathEffect = DashPathEffect(floatArrayOf(size * 0.75f, size * 0.48f), 0f)
                canvas.drawPath(path, p)
                for (pt in sampled(pts, size * 0.9f)) {
                    canvas.drawCircle(pt.x, pt.y, size * 0.13f, fill(shade(color, 1.25f), (a * 0.8f).toInt()))
                }
            }
            PenKind.TILE_TEXTURE -> {
                val bmp = FreeDesignBrushAssets.tile()
                if (bmp == null) {
                    canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(color, a, size, Paint.Cap.ROUND))
                } else {
                    val shader = android.graphics.BitmapShader(
                        bmp, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT
                    )
                    val p = stroke(Color.WHITE, a, size * 1.65f, Paint.Cap.ROUND)
                    p.shader = shader
                    canvas.drawPath(FreeDesignPens.smoothPath(pts), p)
                }
            }
            PenKind.SKETCHY, PenKind.SKETCH_BRUSH -> {
                val s = sampled(pts, 4.5f)
                repeat(if (kind == PenKind.SKETCHY) 4 else 3) { pass ->
                    val path = Path()
                    for ((i, pt) in s.withIndex()) {
                        val jitter = size * if (kind == PenKind.SKETCHY) 0.16f else 0.10f
                        val x = pt.x + (rng.nextFloat() - 0.5f) * jitter
                        val y = pt.y + (rng.nextFloat() - 0.5f) * jitter
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, stroke(color, (a * (0.28f + pass * 0.16f)).toInt(), size * 0.18f + 0.65f, Paint.Cap.ROUND))
                }
            }
            PenKind.SKETCHY_LINE -> {
                var prev: StrokePoint? = null
                for (pt in pts) {
                    val last = prev
                    if (last != null) {
                        val dx = pt.x - last.x
                        val dy = pt.y - last.y
                        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.01f)
                        val nx = -dy / len
                        val ny = dx / len
                        val jitter = size * 0.34f
                        canvas.drawLine(
                            last.x + nx * jitter * (rng.nextFloat() - 0.5f),
                            last.y + ny * jitter * (rng.nextFloat() - 0.5f),
                            pt.x + nx * jitter * (rng.nextFloat() - 0.5f),
                            pt.y + ny * jitter * (rng.nextFloat() - 0.5f),
                            stroke(color, (a * 0.72f).toInt(), size * 0.28f, Paint.Cap.ROUND)
                        )
                    }
                    prev = pt
                }
            }
            PenKind.NEON_NECKLACE -> {
                val path = FreeDesignPens.smoothPath(pts)
                val glow = stroke(color, (a * 0.48f).toInt(), size * 2.1f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 0.85f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, glow)
                canvas.drawPath(path, stroke(color, a, size * 0.48f, Paint.Cap.ROUND))
                for ((i, pt) in sampled(pts, size * 0.8f).withIndex()) {
                    val r = size * (0.23f + (i % 3) * 0.035f)
                    canvas.drawCircle(pt.x, pt.y, r, fill(Color.WHITE, (a * 0.9f).toInt()))
                    canvas.drawCircle(pt.x, pt.y, r * 1.7f, stroke(color, (a * 0.55f).toInt(), size * 0.10f, Paint.Cap.ROUND))
                }
            }
            PenKind.SHAPE_BRUSH -> {
                val shapes = sampled(pts, size * 1.25f)
                for ((i, pt) in shapes.withIndex()) {
                    val r = size * 0.52f
                    val p = fill(color, a)
                    canvas.save()
                    canvas.rotate((i * 37f) % 360f, pt.x, pt.y)
                    if (i % 3 == 0) {
                        canvas.drawCircle(pt.x, pt.y, r, p)
                    } else if (i % 3 == 1) {
                        canvas.drawRect(pt.x - r, pt.y - r, pt.x + r, pt.y + r, p)
                    } else {
                        val star = Path()
                        for (k in 0 until 5) {
                            val ang = -Math.PI / 2 + k * 2 * Math.PI / 5
                            val rr = if (k % 2 == 0) r else r * 0.42f
                            val x = pt.x + cos(ang).toFloat() * rr
                            val y = pt.y + sin(ang).toFloat() * rr
                            if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
                        }
                        star.close()
                        canvas.drawPath(star, p)
                    }
                    canvas.restore()
                }
            }
            PenKind.EMBOSS_BRUSH -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.75f).toInt(), size * 1.35f, Paint.Cap.ROUND))
                canvas.save()
                canvas.translate(size * 0.20f, size * 0.20f)
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.48f).toInt(), size * 1.10f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.drawPath(path, stroke(color, a, size * 0.82f, Paint.Cap.ROUND))
            }
            PenKind.INK_BURST -> {
                for (pt in sampled(pts, size * 1.0f)) {
                    val n = 9 + rng.nextInt(8)
                    canvas.drawCircle(pt.x, pt.y, size * 0.45f, fill(color, (a * 0.6f).toInt()))
                    repeat(n) {
                        val ang = rng.nextFloat() * (2f * Math.PI.toFloat())
                        val len = size * (0.45f + rng.nextFloat() * 1.8f)
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang) * len, pt.y + sin(ang) * len,
                            stroke(color, (a * 0.45f).toInt(), size * 0.12f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.PRISM_TRAIL -> {
                val path = FreeDesignPens.smoothPath(pts)
                for (i in 0..4) {
                    canvas.drawPath(path, stroke(hueShift(color, i * 22f), (a * 0.5f).toInt(), size * (0.35f + i * 0.12f), Paint.Cap.ROUND))
                }
            }
            PenKind.BUBBLE_FOAM -> {
                for (pt in sampled(pts, size * 0.75f)) {
                    val r = size * (0.25f + rng.nextFloat() * 0.7f)
                    canvas.drawCircle(pt.x, pt.y, r, fill(withAlpha(Color.WHITE, (a * 0.18f).toInt()), (a * 0.18f).toInt()))
                    canvas.drawCircle(pt.x, pt.y, r, stroke(Color.WHITE, (a * 0.75f).toInt(), size * 0.09f + 0.5f, Paint.Cap.ROUND))
                }
            }
            PenKind.SAKURA_TRAIL -> {
                for (pt in sampled(pts, size * 1.05f)) {
                    val r = size * 0.48f
                    val p = fill(color, a)
                    for (k in 0 until 5) {
                        val ang = k * (2f * Math.PI.toFloat() / 5f)
                        val cx = pt.x + cos(ang) * r * 0.55f
                        val cy = pt.y + sin(ang) * r * 0.55f
                        canvas.drawCircle(cx, cy, r * 0.43f, p)
                    }
                    canvas.drawCircle(pt.x, pt.y, r * 0.22f, fill(Color.WHITE, (a * 0.9f).toInt()))
                }
            }
            PenKind.COMET_DUST -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(color, (a * 0.42f).toInt(), size * 1.6f, Paint.Cap.ROUND))
                for (pt in sampled(pts, size * 0.35f)) {
                    repeat(2 + rng.nextInt(3)) {
                        val ang = rng.nextFloat() * (2f * Math.PI.toFloat())
                        val d = rng.nextFloat() * size * 1.25f
                        canvas.drawCircle(pt.x + cos(ang) * d, pt.y + sin(ang) * d,
                            0.5f + rng.nextFloat() * size * 0.10f,
                            fill(if (rng.nextFloat() < 0.35f) Color.WHITE else color, (a * 0.65f).toInt()))
                    }
                }
            }
            else -> drawMore(canvas, pts, kind, color, size, a, rng)
        }
    }

    // ---------- قلم‌های ثابت و متحرکِ نسل تازه ----------

    /** در امتداد مسیر، هر spacing پیکسل یک بار block(x, y, زاویه) را صدا می‌زند؛ offset نقطهٔ شروع را می‌لغزاند. */
    private fun alongPath(
        pts: List<StrokePoint>,
        spacing: Float,
        offset: Float,
        block: (Float, Float, Float) -> Unit
    ) {
        if (pts.size < 2 || spacing <= 0.5f) return
        var segStart = 0f
        var next = spacing - ((offset % spacing) + spacing) % spacing
        for (i in 1 until pts.size) {
            val p0 = pts[i - 1]
            val p1 = pts[i]
            val len = hypot(p1.x - p0.x, p1.y - p0.y)
            if (len < 0.001f) continue
            val ang = atan2(p1.y - p0.y, p1.x - p0.x)
            val segEnd = segStart + len
            while (next <= segEnd) {
                val f = (next - segStart) / len
                block(p0.x + (p1.x - p0.x) * f, p0.y + (p1.y - p0.y) * f, ang)
                next += spacing
            }
            segStart = segEnd
        }
    }

    private fun drawMore(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        rng: Random
    ) {
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        val pi = PI.toFloat()
        val halfPi = pi / 2f
        when (kind) {
            PenKind.ZIGZAG -> {
                val s = sampled(pts, size * 0.2f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, fill(color, a))
                } else {
                    val period = size * 1.2f
                    val amp = size * 0.7f
                    val shift = if (live) t * 3.2f else 0f
                    val path = Path()
                    var dist = 0f
                    for (i in s.indices) {
                        val p = s[i]
                        val ang = if (i == 0) atan2(s[1].y - p.y, s[1].x - p.x)
                        else atan2(p.y - s[i - 1].y, p.x - s[i - 1].x)
                        if (i > 0) dist += hypot(p.x - s[i - 1].x, p.y - s[i - 1].y)
                        val ph = (dist / period + shift) % 1f
                        val tri = if (ph < 0.5f) ph * 4f - 1f else 3f - ph * 4f
                        val x = p.x + cos(ang + halfPi) * tri * amp
                        val y = p.y + sin(ang + halfPi) * tri * amp
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    val line = stroke(color, a, size * 0.32f + 0.8f, Paint.Cap.ROUND)
                    line.strokeJoin = Paint.Join.MITER
                    canvas.drawPath(path, line)
                }
            }
            PenKind.ROPE -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(shade(color, 0.55f), a, size * 1.25f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(color, a, size * 1.0f, Paint.Cap.ROUND))
                val dark = stroke(shade(color, 0.45f), a, size * 0.2f + 0.8f, Paint.Cap.ROUND)
                val light = stroke(shade(color, 1f, 0.35f), (a * 0.8f).toInt(), size * 0.12f + 0.6f, Paint.Cap.ROUND)
                val slide = if (live) t * size * 1.6f else 0f
                alongPath(pts, size * 0.55f, slide) { x, y, ang ->
                    val ox = cos(ang + 0.9f) * size * 0.55f
                    val oy = sin(ang + 0.9f) * size * 0.55f
                    val dx = cos(ang) * size * 0.14f
                    val dy = sin(ang) * size * 0.14f
                    canvas.drawLine(x - ox, y - oy, x + ox, y + oy, dark)
                    canvas.drawLine(x - ox + dx, y - oy + dy, x + ox + dx, y + oy + dy, light)
                }
            }
            PenKind.WASHI_TAPE -> {
                if (pts.size < 2) {
                    canvas.drawRect(pts[0].x - size, pts[0].y - size * 0.5f, pts[0].x + size, pts[0].y + size * 0.5f,
                        fill(color, (a * 0.6f).toInt()))
                } else {
                    val path = FreeDesignPens.smoothPath(pts)
                    canvas.drawPath(path, stroke(color, (a * 0.6f).toInt(), size * 2.0f, Paint.Cap.BUTT))
                    val stripes = stroke(Color.WHITE, (a * 0.4f).toInt(), size * 2.0f, Paint.Cap.BUTT)
                    stripes.pathEffect = DashPathEffect(floatArrayOf(size * 0.45f, size * 0.9f), 0f)
                    canvas.drawPath(path, stripes)
                }
            }
            PenKind.HATCH -> {
                val line = stroke(color, a, size * 0.12f + 0.7f, Paint.Cap.ROUND)
                val len = size * 0.85f
                fun mark(x: Float, y: Float, cross: Boolean) {
                    canvas.drawLine(x - len * 0.7f, y + len * 0.7f, x + len * 0.7f, y - len * 0.7f, line)
                    if (cross) canvas.drawLine(x - len * 0.7f, y - len * 0.7f, x + len * 0.7f, y + len * 0.7f, line)
                }
                mark(pts[0].x, pts[0].y, false)
                var n = 0
                alongPath(pts, size * 0.5f, 0f) { x, y, _ ->
                    n++
                    mark(x, y, n % 3 == 0)
                }
            }
            PenKind.SPLATTER -> {
                for (pt in sampled(pts, size * 1.2f)) {
                    val r = size * (0.35f + rng.nextFloat() * 0.35f)
                    canvas.drawCircle(pt.x, pt.y, r, fill(color, a))
                    val drops = 5 + rng.nextInt(5)
                    repeat(drops) {
                        val ang = rng.nextFloat() * 2f * pi
                        val d = size * (0.6f + rng.nextFloat() * 1.9f)
                        val rr = size * (0.05f + rng.nextFloat() * 0.17f) * (1.4f - d / (size * 3f)).coerceAtLeast(0.3f)
                        val x = pt.x + cos(ang) * d
                        val y = pt.y + sin(ang) * d
                        canvas.drawCircle(x, y, rr, fill(color, a))
                        if (rng.nextFloat() < 0.35f) {
                            canvas.drawLine(
                                pt.x + cos(ang) * r, pt.y + sin(ang) * r, x, y,
                                stroke(color, (a * 0.7f).toInt(), rr * 0.8f + 0.6f, Paint.Cap.ROUND)
                            )
                        }
                    }
                }
            }
            PenKind.KHATAM -> {
                val s = sampled(pts, size * 1.5f)
                val breathe = if (live) 1f + 0.12f * sin(t * 2.4f) else 1f
                val line = stroke(color, a, size * 0.1f + 0.7f, Paint.Cap.ROUND)
                line.strokeJoin = Paint.Join.MITER
                val soft = fill(color, (a * 0.22f).toInt())
                val dot = fill(color, a)
                for (i in s.indices) {
                    val pt = s[i]
                    val r = size * 0.62f * breathe
                    val rot = if (live) t * 0.7f * (if (i % 2 == 0) 1f else -1f) else 0f
                    val star = Path()
                    for (k in 0 until 16) {
                        val ang = -halfPi + rot + k * (pi / 8f)
                        val rad = if (k % 2 == 0) r else r * 0.55f
                        val x = pt.x + cos(ang) * rad
                        val y = pt.y + sin(ang) * rad
                        if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
                    }
                    star.close()
                    canvas.drawPath(star, soft)
                    canvas.drawPath(star, line)
                    canvas.drawCircle(pt.x, pt.y, r * 0.16f, dot)
                    if (i > 0) {
                        val q = s[i - 1]
                        val mx = (pt.x + q.x) / 2f
                        val my = (pt.y + q.y) / 2f
                        val d = r * 0.3f
                        val diamond = Path()
                        diamond.moveTo(mx, my - d)
                        diamond.lineTo(mx + d, my)
                        diamond.lineTo(mx, my + d)
                        diamond.lineTo(mx - d, my)
                        diamond.close()
                        canvas.drawPath(diamond, dot)
                    }
                }
            }
            PenKind.ESLIMI -> {
                canvas.drawPath(FreeDesignPens.smoothPath(pts), stroke(color, a, size * 0.14f + 0.8f, Paint.Cap.ROUND))
                val s = sampled(pts, size * 1.5f)
                val curlPaint = stroke(color, a, size * 0.12f + 0.7f, Paint.Cap.ROUND)
                val dot = fill(color, a)
                for (i in 1 until s.size) {
                    val p0 = s[i - 1]
                    val p1 = s[i]
                    val ang = atan2(p1.y - p0.y, p1.x - p0.x)
                    val side = if (i % 2 == 0) 1f else -1f
                    val maxR = size * 0.8f * (if (live) 0.85f + 0.15f * sin(t * 2f + i) else 1f)
                    val baseAng = ang + side * halfPi
                    val cx = p1.x + cos(baseAng) * maxR
                    val cy = p1.y + sin(baseAng) * maxR
                    val curl = Path()
                    val steps = 16
                    for (k in 0..steps) {
                        val u = k / steps.toFloat()
                        val theta = baseAng + pi + side * u * 2.6f * pi
                        val rad = maxR * (1f - 0.85f * u)
                        val x = cx + cos(theta) * rad
                        val y = cy + sin(theta) * rad
                        if (k == 0) curl.moveTo(x, y) else curl.lineTo(x, y)
                    }
                    canvas.drawPath(curl, curlPaint)
                    canvas.drawCircle(cx, cy, size * 0.08f + 0.5f, dot)
                }
            }
            PenKind.FIREFLY -> {
                val s = sampled(pts, size * 1.5f)
                for (i in s.indices) {
                    val pt = s[i]
                    val glow = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.5f + i * 1.7f))
                    val x = pt.x + cos(t * 0.8f + i * 2.1f) * size * 0.55f
                    val y = pt.y + sin(t * 0.9f + i * 1.3f) * size * 0.55f
                    val haloR = size * 1.7f
                    val halo = Paint(Paint.ANTI_ALIAS_FLAG)
                    halo.shader = RadialGradient(
                        x, y, haloR,
                        intArrayOf(
                            withAlpha(color, (a * glow).toInt()),
                            withAlpha(color, (a * glow * 0.25f).toInt()),
                            withAlpha(color, 0)
                        ),
                        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(x, y, haloR, halo)
                    canvas.drawCircle(x, y, size * 0.2f, fill(shade(color, 1f, 0.25f), (a * (0.6f + 0.4f * glow)).toInt()))
                }
            }
            PenKind.RIPPLE -> {
                val s = sampled(pts, size * 2.0f)
                for (i in s.indices) {
                    val pt = s[i]
                    for (wave in 0 until 2) {
                        val ph = (t * 0.6f + i * 0.31f + wave * 0.5f) % 1f
                        val r = size * (0.25f + 2.1f * ph)
                        val al = (a * (1f - ph) * (1f - ph)).toInt()
                        canvas.drawOval(
                            RectF(pt.x - r, pt.y - r * 0.55f, pt.x + r, pt.y + r * 0.55f),
                            stroke(color, al, size * 0.12f + 0.7f, Paint.Cap.ROUND)
                        )
                    }
                }
            }
            PenKind.AURORA_FLOW -> {
                val s = sampled(pts, size * 0.5f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.6f, fill(color, a))
                } else {
                    for (k in 0 until 4) {
                        val c = hueShift(color, k * 38f)
                        val path = Path()
                        var dist = 0f
                        for (i in s.indices) {
                            val p = s[i]
                            val ang = if (i == 0) atan2(s[1].y - p.y, s[1].x - p.x)
                            else atan2(p.y - s[i - 1].y, p.x - s[i - 1].x)
                            if (i > 0) dist += hypot(p.x - s[i - 1].x, p.y - s[i - 1].y)
                            val off = sin(dist / (size * 2.6f) + t * 1.8f + k * 1.3f) * size * 0.75f
                            val x = p.x + cos(ang + halfPi) * off
                            val y = p.y + sin(ang + halfPi) * off
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val ribbon = stroke(c, (a * 0.42f).toInt(), size * (0.95f - k * 0.16f), Paint.Cap.ROUND)
                        ribbon.maskFilter = BlurMaskFilter(size * 0.45f, BlurMaskFilter.Blur.NORMAL)
                        canvas.drawPath(path, ribbon)
                    }
                    canvas.drawPath(
                        FreeDesignPens.smoothPath(s),
                        stroke(Color.WHITE, (a * 0.35f).toInt(), size * 0.18f + 0.6f, Paint.Cap.ROUND)
                    )
                }
            }
            PenKind.DANDELION -> {
                val s = sampled(pts, size * 1.4f)
                for (i in s.indices) {
                    val pt = s[i]
                    val u = (t * 0.45f + i * 0.37f) % 1f
                    val al = (a * sin(u * pi)).toInt()
                    if (al <= 2) continue
                    val x = pt.x + sin(i * 1.9f + t * 1.1f) * size * 0.7f + u * size * 1.3f
                    val y = pt.y - u * size * 2.4f
                    val paint = stroke(color, al, 1.1f + size * 0.03f, Paint.Cap.ROUND)
                    val tip = fill(color, al)
                    val len = size * 0.55f
                    for (k in 0 until 7) {
                        val ang = -pi * (0.15f + 0.7f * k / 6f)
                        val tx = x + cos(ang) * len
                        val ty = y + sin(ang) * len
                        canvas.drawLine(x, y, tx, ty, paint)
                        canvas.drawCircle(tx, ty, size * 0.05f + 0.4f, tip)
                    }
                    canvas.drawLine(x, y, x, y + size * 0.45f, paint)
                }
            }
            PenKind.HEARTBEAT -> {
                val s = sampled(pts, size * 1.5f)
                for (i in s.indices) {
                    val pt = s[i]
                    val beat = 0.5f + 0.5f * sin(t * 5f + i * 0.6f)
                    val r = size * (0.5f + 0.3f * beat * beat)
                    FreeDesignPens.drawHeart(canvas, pt.x, pt.y, r, fill(color, a))
                    FreeDesignPens.drawHeart(
                        canvas, pt.x - r * 0.25f, pt.y - r * 0.35f, r * 0.22f,
                        fill(Color.WHITE, (a * 0.55f).toInt())
                    )
                }
            }
            else -> Unit
        }
    }

    // ---------- کمکی‌ها ----------

    private fun bristles(
        canvas: Canvas,
        pts: List<StrokePoint>,
        color: Int,
        size: Float,
        a: Int,
        rng: Random,
        lines: Int,
        spacing: Float,
        width: Float
    ) {
        val s = sampled(pts, 6f)
        if (s.size < 2) {
            canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, fill(color, a))
            return
        }
        for (i in 1 until s.size) {
            val p0 = s[i - 1]
            val p1 = s[i]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val len = hypot(dx, dy)
            if (len < 0.01f) continue
            val nx = -dy / len
            val ny = dx / len
            for (j in 0 until lines) {
                val off = (j - (lines - 1) / 2f) * spacing
                val c = hueShift(color, (j - (lines - 1) / 2f) * 2.5f)
                val al = (a * (0.35f + 0.65f * rng.nextFloat())).toInt()
                val wd = width * (0.6f + 0.4f * rng.nextFloat())
                canvas.drawLine(
                    p0.x + nx * off, p0.y + ny * off,
                    p1.x + nx * off, p1.y + ny * off,
                    stroke(c, al, wd, Paint.Cap.ROUND)
                )
            }
        }
    }

    private fun tubePass(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, a: Int, pass: Int) {
        val path = FreeDesignPens.smoothPath(pts)
        if (pass == -1 || pass == 0) {
            canvas.drawPath(path, stroke(shade(color, 0.5f), a, size * 1.45f, Paint.Cap.ROUND))
        }
        if (pass == -1 || pass == 1) {
            canvas.drawPath(path, stroke(color, a, size * 1.15f, Paint.Cap.ROUND))
        }
        if (pass == -1 || pass == 2) {
            canvas.save()
            canvas.translate(-size * 0.16f, -size * 0.2f)
            canvas.drawPath(path, stroke(shade(color, 1f, 0.3f), (a * 0.8f).toInt(), size * 0.34f, Paint.Cap.ROUND))
            canvas.restore()
        }
    }

    private fun sampled(pts: List<StrokePoint>, step: Float): List<StrokePoint> = FreeDesignPens.sample(pts, step)

    private fun fill(color: Int, alpha: Int): Paint = FreeDesignPens.fillPaint(color, alpha)

    private fun stroke(color: Int, alpha: Int, width: Float, cap: Paint.Cap): Paint =
        FreeDesignPens.strokePaint(color, alpha, width, cap)

    private fun withAlpha(c: Int, alpha: Int): Int = (c and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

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
}
