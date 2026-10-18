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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * قلم‌های تازهٔ طراحی آزاد. همهٔ آن‌ها با یک رنگ پایه کشیده می‌شوند؛
 * رنگ‌آمیزی رنگین‌کمان و چندرنگی را FreeDesignPens.drawStyled روی آن‌ها اعمال می‌کند.
 */
object FreeDesignPensExtra {

    fun passCount(kind: PenKind): Int = when (kind) {
        PenKind.TUBE -> 3
        PenKind.SOFT_GLOW -> 2
        // قلم‌های تازه با لایه‌های رنگی
        PenKind.GALAXY_SPIRAL, PenKind.SUPERNOVA, PenKind.PULSAR,
        PenKind.QUASAR, PenKind.ECLIPSE, PenKind.JELLYFISH,
        PenKind.CORAL_REEF, PenKind.WATER_SPIRAL, PenKind.FERN_CURL,
        PenKind.PLASMA_ORB, PenKind.SPELL_CIRCLE, PenKind.PORTAL_SWIRL,
        PenKind.MOBIUS_STRIP, PenKind.VORTEX_TUNNEL, PenKind.KALEIDOSCOPE -> 2
        else -> 1
    }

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
        // ★ قلم‌های متحرک تازه
        PenKind.GALAXY_SPIRAL -> size * 1.8f
        PenKind.STAR_CLUSTER -> size * 1.6f
        PenKind.SUPERNOVA -> size * 1.6f
        PenKind.NEBULA -> size * 1.5f
        PenKind.SPACE_DUST -> size * 0.3f
        PenKind.ORBITAL_RINGS -> size * 1.8f
        PenKind.PULSAR -> size * 1.4f
        PenKind.QUASAR -> size * 1.7f
        PenKind.ASTEROID_BELT -> size * 1.1f
        PenKind.ECLIPSE -> size * 1.5f
        PenKind.JELLYFISH -> size * 1.5f
        PenKind.CORAL_REEF -> size * 1.4f
        PenKind.BIOLUMINESCENCE -> size * 0.7f
        PenKind.WAVE_CREST -> size * 0.5f
        PenKind.SEA_FOAM -> size * 0.9f
        PenKind.BUBBLE_STREAM -> size * 1.1f
        PenKind.WATER_SPIRAL -> size * 1.2f
        PenKind.TIDE_POOL -> size * 1.5f
        PenKind.VINE_GROWTH -> size * 1.3f
        PenKind.BLOOM_BURST -> size * 1.7f
        PenKind.POLLEN_DRIFT -> size * 0.6f
        PenKind.MOSS_GROWTH -> size * 0.8f
        PenKind.FERN_CURL -> size * 1.4f
        PenKind.BAMBOO_SEGMENTS -> size * 1.2f
        PenKind.WHEAT_SWAY -> size * 1.3f
        PenKind.MAPLE_LEAVES -> size * 1.2f
        PenKind.PLASMA_ORB -> size * 1.4f
        PenKind.LIGHTNING_CHAIN -> size * 0.6f
        PenKind.LAVA_FLOW -> size * 0.9f
        PenKind.SOLAR_WIND -> size * 0.4f
        PenKind.ENERGY_PULSE -> size * 1.5f
        PenKind.STATIC_FIELD -> size * 0.5f
        PenKind.EMBER_RISE -> size * 0.7f
        PenKind.PHOENIX_FEATHER -> size * 1.1f
        PenKind.RUNE_GLOW -> size * 1.5f
        PenKind.FAIRY_DUST -> size * 0.6f
        PenKind.PORTAL_SWIRL -> size * 1.5f
        PenKind.SPELL_CIRCLE -> size * 1.7f
        PenKind.ENCHANTED_RIBBON -> size * 0.6f
        PenKind.DRAGON_BREATH -> size * 0.6f
        PenKind.UNICORN_SPARKLE -> size * 0.7f
        PenKind.MYSTIC_SMOKE -> size * 1.0f
        PenKind.ROTATING_CUBES -> size * 1.4f
        PenKind.MOBIUS_STRIP -> size * 0.8f
        PenKind.FRACTAL_ECHO -> size * 1.4f
        PenKind.LISSAJOUS_CURVE -> size * 1.2f
        PenKind.SPIROGRAPH -> size * 1.6f
        PenKind.PENDULUM -> size * 1.3f
        PenKind.VORTEX_TUNNEL -> size * 1.5f
        PenKind.KALEIDOSCOPE -> size * 1.7f
        else -> FreeDesignPensNew.stampStep(kind, size)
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
                val path = FreeDesignPens.smoothPath(pts)
                val hsv = FloatArray(3)
                Color.colorToHSV(color, hsv)
                val bright = Color.HSVToColor(a, floatArrayOf(hsv[0], (hsv[1] * 0.55f).coerceAtMost(0.85f), 1f))
                val soft = Color.HSVToColor(a, floatArrayOf(hsv[0], (hsv[1] * 0.4f).coerceAtMost(0.7f), 1f))
                val halo = stroke(soft, (a * 0.22f).toInt().coerceAtLeast(24), size * 2.4f, Paint.Cap.ROUND)
                halo.maskFilter = BlurMaskFilter(size * 1.25f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, halo)
                val glow = stroke(bright, (a * 0.48f).toInt(), size * 1.05f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 0.45f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, glow)
                canvas.drawPath(path, stroke(bright, a, size * 0.32f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.16f, Paint.Cap.ROUND))
                val step = (size * 0.11f).coerceAtLeast(1.0f)
                val samples = sampled(pts, step)
                for (i in samples.indices) {
                    val pt = samples[i]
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
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang) * len, pt.y + sin(ang) * len, pa)
                    }
                }
            }
            PenKind.SPARKLER -> {
                val path = FreeDesignPens.smoothPath(pts)
                val coreColor = shade(color, 1f, 0.15f)
                val warm = Color.HSVToColor(
                    a,
                    floatArrayOf(
                        run { val hsv = FloatArray(3); Color.colorToHSV(color, hsv); hsv[0] },
                        0.25f, 1f
                    )
                )
                val outer = stroke(withAlpha(coreColor, (a * 0.35f).toInt()), (a * 0.35f).toInt(), size * 2.4f, Paint.Cap.ROUND)
                outer.maskFilter = BlurMaskFilter(size * 1.35f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, outer)
                val mid = stroke(warm, (a * 0.65f).toInt(), size * 1.15f, Paint.Cap.ROUND)
                mid.maskFilter = BlurMaskFilter(size * 0.55f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, mid)
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.42f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(coreColor, a, size * 0.22f, Paint.Cap.ROUND))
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
                        if (bright > 0.55f) {
                            canvas.drawCircle(ex, ey, 0.9f + rng.nextFloat() * 1.4f, fill(Color.WHITE, alphaRay))
                        }
                    }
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

    // ============================================================
    // ★ توابع کمکی مشترک قلم‌های تازه
    // ============================================================

    private fun polarAngle(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        atan2((y2 - y1).toDouble(), (x2 - x1).toDouble()).toFloat()

    private fun drawPolygon(
        canvas: Canvas, cx: Float, cy: Float, r: Float, sides: Int,
        rot: Float, paint: Paint
    ) {
        val p = Path()
        for (i in 0 until sides) {
            val a = rot + i * (2f * PI.toFloat() / sides)
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        canvas.drawPath(p, paint)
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
            PenKind.REALISTIC_FIRE -> {
                // شعلهٔ چندلایه: هالهٔ نرم، بدنهٔ نارنجی و مغز زرد/سفید با پیچ‌وتاب زنده
                for (pt in sampled(pts, size * 0.42f)) {
                    val flick = if (live) sin(t * 8.2f + pt.x * 0.035f).toFloat() else rng.nextFloat() - 0.5f
                    val r = size * (0.68f + 0.18f * flick)
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(pt.x, pt.y, r * 1.8f,
                            intArrayOf(Color.argb((a * 0.28f).toInt(), 255, 35, 0), Color.TRANSPARENT),
                            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                    }
                    canvas.drawCircle(pt.x, pt.y, r * 1.8f, glow)
                    val flame = Path().apply {
                        moveTo(pt.x - r * 0.58f, pt.y + r * 0.62f)
                        cubicTo(pt.x - r * 0.9f, pt.y - r * 0.12f, pt.x + r * (0.12f + flick), pt.y - r * 1.65f, pt.x + r * 0.08f, pt.y - r * 1.95f)
                        cubicTo(pt.x + r * 0.95f, pt.y - r * 0.95f, pt.x + r * 0.78f, pt.y + r * 0.2f, pt.x + r * 0.42f, pt.y + r * 0.62f)
                        close()
                    }
                    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(pt.x, pt.y + r, pt.x, pt.y - r * 1.9f,
                            intArrayOf(Color.rgb(120, 12, 0), Color.rgb(255, 55, 0), Color.rgb(255, 150, 10), Color.rgb(255, 238, 150)),
                            floatArrayOf(0f, 0.42f, 0.78f, 1f), Shader.TileMode.CLAMP)
                        alpha = a
                    }
                    canvas.drawPath(flame, body)
                    val core = Path().apply {
                        moveTo(pt.x - r * 0.22f, pt.y + r * 0.42f)
                        cubicTo(pt.x - r * 0.28f, pt.y - r * 0.25f, pt.x + r * 0.1f, pt.y - r * 0.72f, pt.x + r * 0.12f, pt.y - r * 1.05f)
                        cubicTo(pt.x + r * 0.52f, pt.y - r * 0.25f, pt.x + r * 0.26f, pt.y + r * 0.12f, pt.x + r * 0.18f, pt.y + r * 0.42f)
                        close()
                    }
                    canvas.drawPath(core, fill(Color.rgb(255, 244, 180), (a * 0.88f).toInt()))
                }
            }
            PenKind.ELECTRIC_ARC, PenKind.PLASMA_JET, PenKind.ARC_FLASH, PenKind.THUNDER_BOLT -> {
                val s = sampled(pts, size * 0.55f)
                if (s.size >= 2) {
                    val path = Path().apply { moveTo(s[0].x, s[0].y) }
                    for (i in 1 until s.size) {
                        val p = s[i]
                        val prev = s[i - 1]
                        val jitter = if (live) sin(t * 18f + i * 2.1f).toFloat() else rng.nextFloat() - 0.5f
                        path.lineTo(p.x + jitter * size * 0.8f, p.y + (rng.nextFloat() - 0.5f) * size * 0.7f)
                    }
                    val halo = stroke(color, (a * 0.35f).toInt(), size * 2.3f, Paint.Cap.ROUND).apply { maskFilter = BlurMaskFilter(size * 0.75f, BlurMaskFilter.Blur.NORMAL) }
                    canvas.drawPath(path, halo)
                    canvas.drawPath(path, stroke(color, a, size * 0.5f, Paint.Cap.ROUND))
                    canvas.drawPath(path, stroke(Color.WHITE, (a * 0.9f).toInt(), size * 0.16f, Paint.Cap.ROUND))
                    for (i in 2 until s.size step 4) {
                        val p = s[i]
                        val branch = Path().apply { moveTo(p.x, p.y); lineTo(p.x + (rng.nextFloat() - .5f) * size * 2f, p.y + (rng.nextFloat() - .5f) * size * 2.8f) }
                        canvas.drawPath(branch, stroke(Color.WHITE, (a * .8f).toInt(), size * .14f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.ELECTRIC_SPARK, PenKind.FIREWORK_TRAIL, PenKind.ROCKET_SPARK, PenKind.CINDER_STORM -> {
                for (pt in sampled(pts, size * 0.48f)) {
                    val phase = if (live) t * 7f + pt.x * .03f else rng.nextFloat() * 6f
                    val r = size * (0.35f + rng.nextFloat() * 0.55f)
                    val glow = fill(color, (a * .28f).toInt()).apply { maskFilter = BlurMaskFilter(r * 1.8f, BlurMaskFilter.Blur.NORMAL) }
                    canvas.drawCircle(pt.x, pt.y, r * 1.7f, glow)
                    val hot = stroke(Color.WHITE, a, maxOf(1f, size * .12f), Paint.Cap.ROUND)
                    for (ray in 0..5) {
                        val ang = phase + ray * (2f * pi / 6f)
                        val len = r * (0.8f + rng.nextFloat() * 1.8f)
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang) * len, pt.y + sin(ang) * len, hot)
                    }
                    canvas.drawCircle(pt.x, pt.y, r * .22f, fill(Color.WHITE, a))
                }
            }
            PenKind.BLAST_BURST, PenKind.SHOCKWAVE, PenKind.IMPACT_CRATER -> {
                for (pt in sampled(pts, size * .9f)) {
                    val pulse = if (live) 0.8f + .2f * sin(t * 6f + pt.x * .01f).toFloat() else 1f
                    val r = size * pulse
                    val halo = fill(color, (a * .25f).toInt()).apply { maskFilter = BlurMaskFilter(r * 1.5f, BlurMaskFilter.Blur.NORMAL) }
                    canvas.drawCircle(pt.x, pt.y, r * 1.5f, halo)
                    val rays = 12
                    for (i in 0 until rays) {
                        val ang = i * 2f * pi / rays + (if (live) t * .4f else 0f)
                        val inner = r * .18f
                        val outer = r * (0.7f + rng.nextFloat() * 1.1f)
                        val p = Path().apply {
                            moveTo(pt.x + cos(ang) * inner, pt.y + sin(ang) * inner)
                            lineTo(pt.x + cos(ang + .08f) * outer, pt.y + sin(ang + .08f) * outer)
                            lineTo(pt.x + cos(ang + .19f) * inner * 1.4f, pt.y + sin(ang + .19f) * inner * 1.4f)
                        }
                        canvas.drawPath(p, stroke(if (i % 3 == 0) Color.WHITE else color, a, maxOf(1f, size * .16f), Paint.Cap.ROUND))
                    }
                    canvas.drawCircle(pt.x, pt.y, r * .22f, fill(Color.rgb(255, 245, 190), a))
                }
            }
            PenKind.FRACTURE, PenKind.SHATTER_GLASS, PenKind.CRACKED_EARTH -> {
                val s = sampled(pts, size * if (kind == PenKind.FRACTURE) .8f else 1.1f)
                val line = stroke(color, a, maxOf(1f, size * .11f), Paint.Cap.ROUND)
                val bright = stroke(Color.WHITE, (a * .7f).toInt(), maxOf(.7f, size * .055f), Paint.Cap.ROUND)
                for ((idx, pt) in s.withIndex()) {
                    val arms = if (kind == PenKind.FRACTURE) 5 else 7
                    val radius = size * (0.8f + rng.nextFloat() * 1.3f)
                    val offset = if (live) sin(t * 1.5f + idx).toFloat() * .08f else 0f
                    for (j in 0 until arms) {
                        val ang = j * 2f * pi / arms + offset + (rng.nextFloat() - .5f) * .3f
                        val ex = pt.x + cos(ang) * radius
                        val ey = pt.y + sin(ang) * radius
                        canvas.drawLine(pt.x, pt.y, ex, ey, line)
                        canvas.drawLine(pt.x, pt.y, ex, ey, bright)
                        if (kind == PenKind.SHATTER_GLASS) {
                            val side = radius * .28f
                            val tri = Path().apply {
                                moveTo(ex, ey)
                                lineTo(ex + cos(ang + 1.8f) * side, ey + sin(ang + 1.8f) * side)
                                lineTo(ex + cos(ang - 1.8f) * side, ey + sin(ang - 1.8f) * side)
                                close()
                            }
                            canvas.drawPath(tri, fill(color, (a * .18f).toInt()))
                        }
                    }
                    canvas.drawCircle(pt.x, pt.y, size * .08f, fill(Color.WHITE, a))
                }
            }
            PenKind.PYRO_FOUNTAIN, PenKind.VOLCANIC_ERUPTION, PenKind.MAGMA_SPLASH, PenKind.WATER_FOUNTAIN, PenKind.SMOKE_PLUME -> {
                for ((idx, pt) in sampled(pts, size * .48f).withIndex()) {
                    val count = if (kind == PenKind.PYRO_FOUNTAIN) 7 else 10
                    val spread = if (kind == PenKind.PYRO_FOUNTAIN) 1.05f else 1.45f
                    for (i in 0 until count) {
                        val fan = (i / (count - 1f) - .5f) * spread
                        val phase = if (live) t * (2.5f + i * .07f) else rng.nextFloat() * 2f
                        val rise = size * (1.0f + rng.nextFloat() * 2.2f)
                        val dx = sin(fan + phase * .18f) * rise * (if (kind == PenKind.VOLCANIC_ERUPTION) 1.3f else .8f)
                        val dy = -rise * (0.45f + abs(cos(fan)) * .7f)
                        val endX = pt.x + dx
                        val endY = pt.y + dy
                        val p = stroke(if (i % 3 == 0) Color.WHITE else color, a, maxOf(1f, size * (.12f + rng.nextFloat() * .12f)), Paint.Cap.ROUND)
                        canvas.drawLine(pt.x, pt.y, endX, endY, p)
                        canvas.drawCircle(endX, endY, size * .09f, fill(Color.rgb(255, 210, 95), a))
                    }
                    if (kind == PenKind.VOLCANIC_ERUPTION) {
                        val smoke = fill(0xFF4B3530.toInt(), (a * .28f).toInt())
                        canvas.drawCircle(pt.x, pt.y - size * 1.5f, size * (.6f + .2f * (idx % 3)), smoke)
                        canvas.drawCircle(pt.x + size * .35f, pt.y - size * 2f, size * .42f, smoke)
                    }
                }
            }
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

            // ============================================================
            // ★★★ ۵۰ قلم متحرک تازه ★★★
            // ============================================================

            // ---------- کیهانی (۱۰) ----------
            PenKind.GALAXY_SPIRAL -> {
                val rot = if (live) t * 0.9f else 0f
                for (pt in sampled(pts, size * 1.8f)) {
                    // هالهٔ مرکزی
                    val halo = fill(color, (a * 0.22f).toInt())
                    halo.maskFilter = BlurMaskFilter(size * 1.6f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x, pt.y, size * 1.8f, halo)
                    // بازوهای مارپیچی
                    for (arm in 0 until 4) {
                        val baseAng = rot + arm * (2f * pi / 4f)
                        for (r in 1..6) {
                            val rr = size * r * 0.3f
                            val ang = baseAng + r * 0.55f
                            val x = pt.x + cos(ang) * rr
                            val y = pt.y + sin(ang) * rr
                            val rad = size * (0.16f - r * 0.015f).coerceAtLeast(0.5f)
                            val c = when {
                                r < 2 -> Color.WHITE
                                r < 4 -> hueShift(color, 30f)
                                else -> hueShift(color, 90f)
                            }
                            canvas.drawCircle(x, y, rad, fill(c, (a * (1f - r * 0.1f)).toInt()))
                        }
                    }
                }
            }
            PenKind.STAR_CLUSTER -> {
                for (i in pts.indices step maxOf(1, pts.size / 10)) {
                    val pt = pts[i]
                    val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 3f + i * 1.3f))
                    for (k in 0 until 5) {
                        val ang = rng.nextFloat() * 2f * pi + (if (live) t * 0.4f else 0f)
                        val d = size * (0.2f + rng.nextFloat() * 1.4f)
                        val r = size * (0.1f + 0.3f * tw * rng.nextFloat())
                        FreeDesignPens.drawStar(
                            canvas, pt.x + cos(ang) * d, pt.y + sin(ang) * d, r,
                            fill(Color.WHITE, (a * tw).toInt())
                        )
                    }
                }
            }
            PenKind.SUPERNOVA -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    val phase = (t * 0.8f + i * 0.18f) % 1f
                    val r = size * (0.3f + phase * 2.5f)
                    val ringA = ((1f - phase) * (1f - phase) * a).toInt()
                    if (ringA > 5) {
                        canvas.drawCircle(pt.x, pt.y, r, stroke(color, ringA, size * 0.16f + 0.8f, Paint.Cap.ROUND))
                        canvas.drawCircle(pt.x, pt.y, r * 0.72f, stroke(Color.WHITE, ringA / 2, size * 0.09f + 0.5f, Paint.Cap.ROUND))
                    }
                    val coreR = size * (0.3f + (1f - phase) * 0.4f)
                    val core = fill(Color.WHITE, (a * (1f - phase)).toInt())
                    canvas.drawCircle(pt.x, pt.y, coreR, core)
                }
            }
            PenKind.NEBULA -> {
                for (pt in sampled(pts, size * 1.5f)) {
                    for (k in 0 until 3) {
                        val ox = (rng.nextFloat() - 0.5f) * size * 2.4f
                        val oy = (rng.nextFloat() - 0.5f) * size * 2.4f
                        val r = size * (0.8f + rng.nextFloat() * 1.5f)
                        val c = hueShift(color, (rng.nextFloat() - 0.5f) * 70f)
                        val p = fill(c, (a * 0.14f).toInt())
                        p.maskFilter = BlurMaskFilter(size * 0.9f, BlurMaskFilter.Blur.NORMAL)
                        canvas.drawCircle(pt.x + ox, pt.y + oy, r, p)
                    }
                }
            }
            PenKind.SPACE_DUST -> {
                for (pt in sampled(pts, size * 0.4f)) {
                    repeat(3) {
                        val ang = rng.nextFloat() * 2f * pi + (if (live) t * 0.5f else 0f)
                        val d = rng.nextFloat() * size * 1.5f
                        val x = pt.x + cos(ang) * d
                        val y = pt.y + sin(ang) * d
                        val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 4f + x * 0.05f + y * 0.05f))
                        val c = if (rng.nextFloat() < 0.3f) Color.WHITE else color
                        canvas.drawCircle(x, y, size * 0.08f + rng.nextFloat() * size * 0.1f, fill(c, (a * tw).toInt()))
                    }
                }
            }
            PenKind.ORBITAL_RINGS -> {
                val rot = if (live) t * 0.6f else 0f
                for (pt in sampled(pts, size * 1.8f)) {
                    for (k in 0 until 3) {
                        val r = size * (0.7f + k * 0.5f)
                        val tilt = 0.4f + k * 0.15f
                        canvas.save()
                        canvas.rotate(rot * (if (k % 2 == 0) 1f else -1f) * 30f, pt.x, pt.y)
                        val rect = RectF(pt.x - r, pt.y - r * tilt, pt.x + r, pt.y + r * tilt)
                        canvas.drawOval(rect, stroke(hueShift(color, k * 60f), a, size * 0.12f + 0.6f, Paint.Cap.ROUND))
                        canvas.restore()
                    }
                    canvas.drawCircle(pt.x, pt.y, size * 0.15f, fill(Color.WHITE, a))
                }
            }
            PenKind.PULSAR -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val pulse = 0.5f + 0.5f * sin(t * 5f + i * 0.9f)
                    val beam = size * (1.5f + pulse * 1.5f)
                    val ang = if (live) t * 2f + i * 0.5f else 0f
                    for (k in 0 until 4) {
                        val ba = ang + k * halfPi
                        val ex = pt.x + cos(ba) * beam
                        val ey = pt.y + sin(ba) * beam
                        canvas.drawLine(pt.x, pt.y, ex, ey,
                            stroke(color, (a * pulse * 0.65f).toInt(), size * 0.18f + 0.5f, Paint.Cap.ROUND))
                    }
                    canvas.drawCircle(pt.x, pt.y, size * (0.2f + pulse * 0.4f), fill(Color.WHITE, a))
                    canvas.drawCircle(pt.x, pt.y, size * (0.5f + pulse * 0.8f),
                        stroke(color, (a * 0.4f).toInt(), size * 0.1f + 0.5f, Paint.Cap.ROUND))
                }
            }
            PenKind.QUASAR -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val pulse = 0.6f + 0.4f * sin(t * 4f + i)
                    val jetLen = size * (1.5f + pulse * 2f)
                    val jetAng = if (live) t * 0.8f else 0f
                    for (k in intArrayOf(0, 1)) {
                        val ang = jetAng + k * pi
                        val ex = pt.x + cos(ang) * jetLen
                        val ey = pt.y + sin(ang) * jetLen
                        val grad = LinearGradient(
                            pt.x, pt.y, ex, ey,
                            intArrayOf(Color.WHITE, color, withAlpha(color, 0)),
                            null, Shader.TileMode.CLAMP
                        )
                        val p = stroke(color, a, size * 0.35f, Paint.Cap.ROUND)
                        p.shader = grad
                        canvas.drawLine(pt.x, pt.y, ex, ey, p)
                    }
                    val glowP = fill(color, (a * 0.4f).toInt())
                    glowP.maskFilter = BlurMaskFilter(size * 1.5f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x, pt.y, size * 1.2f * pulse, glowP)
                    canvas.drawCircle(pt.x, pt.y, size * 0.35f, fill(Color.WHITE, a))
                }
            }
            PenKind.ASTEROID_BELT -> {
                val drift = if (live) t * size * 0.5f else 0f
                alongPath(pts, size * 1.1f, drift) { x, y, _ ->
                    val n = 1 + rng.nextInt(3)
                    repeat(n) {
                        val ang = rng.nextFloat() * 2f * pi
                        val d = rng.nextFloat() * size * 1.2f
                        val rr = size * (0.08f + rng.nextFloat() * 0.18f)
                        val c = shade(color, 0.6f + rng.nextFloat() * 0.4f)
                        canvas.drawCircle(x + cos(ang) * d, y + sin(ang) * d, rr, fill(c, a))
                    }
                }
            }
            PenKind.ECLIPSE -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    val pulse = 0.7f + 0.3f * sin(t * 2f + i)
                    val r = size * (0.8f + pulse * 0.3f)
                    val corona = fill(color, (a * 0.55f).toInt())
                    corona.maskFilter = BlurMaskFilter(size * 1.2f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x, pt.y, r * 1.4f, corona)
                    canvas.drawCircle(pt.x, pt.y, r, fill(0xFF101010.toInt(), a))
                    canvas.drawCircle(pt.x, pt.y, r * 1.05f,
                        stroke(color, (a * 0.8f).toInt(), size * 0.1f + 0.6f, Paint.Cap.ROUND))
                }
            }

            // ---------- دریایی (۸) ----------
            PenKind.JELLYFISH -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val breathe = 1f + 0.12f * sin(t * 2f + i)
                    val r = size * 0.9f * breathe
                    // چتر عروس
                    val umbrella = Path().apply {
                        moveTo(pt.x - r, pt.y + r * 0.1f)
                        quadTo(pt.x - r * 0.7f, pt.y - r, pt.x, pt.y - r * 0.9f)
                        quadTo(pt.x + r * 0.7f, pt.y - r, pt.x + r, pt.y + r * 0.1f)
                        quadTo(pt.x, pt.y + r * 0.55f, pt.x - r, pt.y + r * 0.1f)
                        close()
                    }
                    val dome = fill(color, (a * 0.5f).toInt())
                    canvas.drawPath(umbrella, dome)
                    canvas.drawPath(umbrella, stroke(Color.WHITE, (a * 0.8f).toInt(), size * 0.08f + 0.5f, Paint.Cap.ROUND))
                    // شاخک‌های موج‌دار
                    for (k in 0 until 5) {
                        val tx = pt.x - r + (k + 0.5f) / 5f * 2f * r
                        val path = Path()
                        path.moveTo(tx, pt.y + r * 0.4f)
                        for (m in 1..5) {
                            val wob = sin(t * 2f + k * 0.9f + m * 0.6f) * size * 0.15f
                            path.lineTo(tx + wob, pt.y + r * 0.4f + m * size * 0.22f)
                        }
                        canvas.drawPath(path, stroke(color, (a * 0.7f).toInt(), size * 0.08f + 0.4f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.CORAL_REEF -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val phase = if (live) t * 0.5f + i * 0.4f else 0f
                    for (k in 0 until 5) {
                        val base = k * (2f * pi / 5f) + phase * 0.3f
                        val len = size * (1.5f + sin(phase + k) * 0.3f)
                        val ex = pt.x + cos(base) * len
                        val ey = pt.y + sin(base) * len
                        canvas.drawLine(pt.x, pt.y, ex, ey, stroke(color, (a * 0.85f).toInt(), size * 0.15f + 0.6f, Paint.Cap.ROUND))
                        // شاخه‌های فرعی
                        for (m in 1..3) {
                            val bx = pt.x + cos(base) * len * m / 4f
                            val by = pt.y + sin(base) * len * m / 4f
                            val subAng = base + (if (m % 2 == 0) 0.6f else -0.6f)
                            val sl = size * 0.35f
                            canvas.drawLine(bx, by, bx + cos(subAng) * sl, by + sin(subAng) * sl,
                                stroke(hueShift(color, 15f * m), (a * 0.7f).toInt(), size * 0.08f + 0.4f, Paint.Cap.ROUND))
                        }
                    }
                }
            }
            PenKind.BIOLUMINESCENCE -> {
                for (i in pts.indices step maxOf(1, pts.size / 14)) {
                    val pt = pts[i]
                    val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.5f + i * 1.1f))
                    val x = pt.x + sin(t * 0.8f + i) * size * 0.4f
                    val y = pt.y + cos(t * 0.7f + i * 0.7f) * size * 0.4f
                    val halo = Paint(Paint.ANTI_ALIAS_FLAG)
                    halo.shader = RadialGradient(
                        x, y, size * 1.2f,
                        intArrayOf(
                            withAlpha(Color.WHITE, (a * tw).toInt()),
                            withAlpha(color, (a * tw * 0.6f).toInt()),
                            withAlpha(color, 0)
                        ),
                        floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(x, y, size * 1.2f, halo)
                    canvas.drawCircle(x, y, size * 0.12f, fill(Color.WHITE, (a * tw).toInt()))
                }
            }
            PenKind.WAVE_CREST -> {
                val s = sampled(pts, size * 0.5f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.5f, fill(color, a))
                } else {
                    val path = Path()
                    var dist = 0f
                    for (i in s.indices) {
                        val p = s[i]
                        val ang = if (i == 0) atan2(s[1].y - p.y, s[1].x - p.x)
                        else atan2(p.y - s[i - 1].y, p.x - s[i - 1].x)
                        if (i > 0) dist += hypot(p.x - s[i - 1].x, p.y - s[i - 1].y)
                        val wob = sin(dist / (size * 2f) + t * 3f) * size * 0.6f
                        val x = p.x + cos(ang + halfPi) * wob
                        val y = p.y + sin(ang + halfPi) * wob
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, stroke(color, a, size * 0.4f, Paint.Cap.ROUND))
                    // کف روی موج
                    for (pt in sampled(pts, size * 1.2f)) {
                        if (rng.nextFloat() < 0.5f) {
                            canvas.drawCircle(pt.x + (rng.nextFloat() - 0.5f) * size * 1.4f,
                                pt.y + (rng.nextFloat() - 0.5f) * size * 0.5f,
                                size * 0.12f + rng.nextFloat() * size * 0.15f,
                                fill(Color.WHITE, (a * 0.8f).toInt()))
                        }
                    }
                }
            }
            PenKind.SEA_FOAM -> {
                for (pt in sampled(pts, size * 0.9f)) {
                    for (k in 0 until 3) {
                        val ox = (rng.nextFloat() - 0.5f) * size * 1.6f
                        val oy = (rng.nextFloat() - 0.5f) * size * 1.6f
                        val r = size * (0.15f + rng.nextFloat() * 0.35f)
                        val drift = if (live) sin(t * 1.5f + pt.x * 0.05f) * size * 0.2f else 0f
                        canvas.drawCircle(pt.x + ox + drift, pt.y + oy, r, fill(Color.WHITE, (a * 0.6f).toInt()))
                        canvas.drawCircle(pt.x + ox + drift, pt.y + oy, r, stroke(color, (a * 0.7f).toInt(), size * 0.05f + 0.3f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.BUBBLE_STREAM -> {
                for (i in pts.indices step maxOf(1, pts.size / 10)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val phase = (t * 0.6f + i * 0.4f + k * 0.3f) % 1f
                        val y = pt.y - phase * size * 3f
                        val x = pt.x + sin(t * 1.2f + k + i) * size * 0.5f
                        val al = (a * (1f - phase)).toInt()
                        if (al <= 5) continue
                        val r = size * (0.15f + k * 0.08f)
                        canvas.drawCircle(x, y, r, stroke(color, al, size * 0.07f + 0.4f, Paint.Cap.ROUND))
                        canvas.drawCircle(x - r * 0.3f, y - r * 0.3f, r * 0.22f, fill(Color.WHITE, al))
                    }
                }
            }
            PenKind.WATER_SPIRAL -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    val rot = if (live) t * 1.2f + i * 0.5f else i * 0.5f
                    for (m in 0 until 3) {
                        val phase = m / 3f
                        val path = Path()
                        for (k in 0..24) {
                            val u = k / 24f
                            val ang = rot + u * 4f * pi + phase * 2f * pi
                            val r = size * u * 1.4f
                            val x = pt.x + cos(ang) * r
                            val y = pt.y + sin(ang) * r
                            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(color, (a * 0.5f).toInt(), size * 0.1f + 0.5f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.TIDE_POOL -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val ph = (t * 0.5f + i * 0.3f + k * 0.35f) % 1f
                        val r = size * (0.2f + ph * 1.8f)
                        val al = (a * (1f - ph) * (1f - ph)).toInt()
                        if (al <= 5) continue
                        canvas.drawCircle(pt.x, pt.y, r, stroke(color, al, size * 0.15f + 0.6f, Paint.Cap.ROUND))
                        canvas.drawCircle(pt.x, pt.y, r * 0.85f, stroke(Color.WHITE, al / 2, size * 0.06f + 0.3f, Paint.Cap.ROUND))
                    }
                }
            }

            // ---------- گیاهی (۸) ----------
            PenKind.VINE_GROWTH -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val phase = if (live) t * 0.8f + i * 0.5f else 0f
                    val sway = sin(phase) * size * 0.3f
                    // ساقه
                    canvas.drawLine(pt.x, pt.y - size, pt.x + sway, pt.y + size, stroke(color, a, size * 0.12f + 0.6f, Paint.Cap.ROUND))
                    // برگ‌ها
                    for (k in 0 until 4) {
                        val ly = pt.y - size + (k + 0.5f) / 4f * 2f * size
                        val side = if (k % 2 == 0) 1f else -1f
                        val lx = pt.x + sway * ((ly - pt.y + size) / (2f * size))
                        val leafSway = sin(phase + k * 0.7f) * 0.15f
                        canvas.save()
                        canvas.translate(lx, ly)
                        canvas.rotate(side * (50f + leafSway * 30f))
                        val leaf = Path()
                        leaf.moveTo(0f, 0f)
                        leaf.quadTo(size * 0.4f, -size * 0.25f, size * 0.7f, 0f)
                        leaf.quadTo(size * 0.4f, size * 0.25f, 0f, 0f)
                        canvas.drawPath(leaf, fill(shade(color, 1f, 0.7f), (a * 0.85f).toInt()))
                        canvas.restore()
                    }
                }
            }
            PenKind.BLOOM_BURST -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    val phase = ((t * 0.7f + i * 0.25f) % 1f)
                    val r = size * (0.3f + phase * 1.8f)
                    val al = ((1f - phase) * (1f - phase) * a).toInt()
                    if (al <= 5) continue
                    for (k in 0 until 6) {
                        val ang = k * (2f * pi / 6f) + t * 0.3f
                        val px = pt.x + cos(ang) * r
                        val py = pt.y + sin(ang) * r
                        FreeDesignPens.drawHeart(canvas, px, py, size * 0.35f, fill(color, al))
                    }
                    canvas.drawCircle(pt.x, pt.y, size * 0.2f, fill(0xFFFFEB3B.toInt(), al))
                }
            }
            PenKind.POLLEN_DRIFT -> {
                for (i in pts.indices step maxOf(1, pts.size / 12)) {
                    val pt = pts[i]
                    for (k in 0 until 4) {
                        val phase = (t * 0.4f + i * 0.3f + k * 0.25f) % 1f
                        val x = pt.x + sin(t * 0.5f + i + k) * size * 0.8f + phase * size * 0.6f
                        val y = pt.y - phase * size * 2f + cos(t * 0.3f + k) * size * 0.4f
                        val al = (a * (1f - phase) * (1f - phase)).toInt()
                        if (al <= 5) continue
                        canvas.drawCircle(x, y, size * 0.12f, fill(color, al))
                        canvas.drawCircle(x, y, size * 0.3f, stroke(Color.WHITE, al / 2, size * 0.04f + 0.3f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.MOSS_GROWTH -> {
                for (pt in sampled(pts, size * 0.8f)) {
                    for (k in 0 until 5) {
                        val ox = (rng.nextFloat() - 0.5f) * size * 1.4f
                        val oy = (rng.nextFloat() - 0.5f) * size * 1.4f
                        val r = size * (0.12f + rng.nextFloat() * 0.22f)
                        val sway = if (live) sin(t * 1.2f + pt.x * 0.1f + k) * size * 0.08f else 0f
                        canvas.drawCircle(pt.x + ox + sway, pt.y + oy, r, fill(color, (a * 0.7f).toInt()))
                        canvas.drawCircle(pt.x + ox + sway, pt.y + oy, r * 1.6f, fill(shade(color, 0.7f), (a * 0.3f).toInt()))
                    }
                }
            }
            PenKind.FERN_CURL -> {
                for (i in pts.indices step maxOf(1, pts.size / 5)) {
                    val pt = pts[i]
                    val grow = if (live) 0.6f + 0.4f * sin(t * 0.8f + i * 0.5f) else 1f
                    for (k in 0 until 2) {
                        val baseAng = -halfPi + (if (k == 0) -0.4f else 0.4f)
                        val path = Path()
                        val steps = 20
                        for (m in 0..steps) {
                            val u = m / steps.toFloat()
                            val ang = baseAng + u * 1.5f * pi
                            val r = size * 1.4f * u * grow
                            val x = pt.x + cos(ang) * r
                            val y = pt.y + sin(ang) * r + size * 1.4f * (1f - u) * 0.3f
                            if (m == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(color, a, size * 0.14f + 0.6f, Paint.Cap.ROUND))
                        // برگچه‌های کوچک روی پیچک
                        for (m in 4 until steps step 4) {
                            val u = m / steps.toFloat()
                            val ang = baseAng + u * 1.5f * pi
                            val r = size * 1.4f * u * grow
                            val x = pt.x + cos(ang) * r
                            val y = pt.y + sin(ang) * r + size * 1.4f * (1f - u) * 0.3f
                            canvas.drawCircle(x, y, size * 0.1f + 0.4f, fill(shade(color, 1f, 0.7f), a))
                        }
                    }
                }
            }
            PenKind.BAMBOO_SEGMENTS -> {
                val path = FreeDesignPens.smoothPath(pts)
                canvas.drawPath(path, stroke(color, a, size * 0.35f + 0.8f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.25f).toInt(), size * 0.1f + 0.4f, Paint.Cap.ROUND))
                alongPath(pts, size * 1.2f, if (live) t * size * 0.4f else 0f) { x, y, ang ->
                    canvas.save()
                    canvas.rotate(Math.toDegrees(ang.toDouble()).toFloat(), x, y)
                    canvas.drawLine(x - size * 0.25f, y, x + size * 0.25f, y,
                        stroke(shade(color, 0.4f), a, size * 0.12f + 0.5f, Paint.Cap.ROUND))
                    canvas.restore()
                }
            }
            PenKind.WHEAT_SWAY -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val sway = if (live) sin(t * 1.4f + i * 0.6f) * 0.25f else 0f
                    for (k in 0 until 5) {
                        val bx = pt.x + (k - 2) * size * 0.35f
                        val topX = bx + sway * size * 2f
                        canvas.drawLine(bx, pt.y + size * 0.6f, topX, pt.y - size * 0.8f,
                            stroke(shade(color, 0.7f), a, size * 0.08f + 0.4f, Paint.Cap.ROUND))
                        // خوشه
                        for (m in 0 until 4) {
                            val y = pt.y - size * 0.8f + m * size * 0.22f
                            val x = topX + (y - (pt.y - size * 0.8f)) * sway * 1.5f
                            canvas.drawLine(x, y, x + size * 0.18f, y + size * 0.1f,
                                stroke(color, (a * 0.9f).toInt(), size * 0.09f + 0.4f, Paint.Cap.ROUND))
                        }
                    }
                }
            }
            PenKind.MAPLE_LEAVES -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val phase = (t * 0.5f + i * 0.3f + k * 0.35f) % 1f
                        val x = pt.x + sin(t * 0.8f + i + k * 2f) * size * 0.6f
                        val y = pt.y + phase * size * 1.8f
                        val al = (a * (1f - phase)).toInt()
                        if (al <= 5) continue
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate(phase * 360f + i * 30f)
                        // برگ افرا ساده‌سازی‌شده
                        val r = size * 0.5f
                        val path = Path()
                        for (m in 0 until 5) {
                            val ang = -halfPi + m * (2f * pi / 5f)
                            val px = cos(ang) * r
                            val py = sin(ang) * r
                            if (m == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            val midAng = ang + (2f * pi / 10f)
                            val mx = cos(midAng) * r * 0.4f
                            val my = sin(midAng) * r * 0.4f
                            path.lineTo(mx, my)
                        }
                        path.close()
                        canvas.drawPath(path, fill(hueShift(color, k * 40f), al))
                        canvas.restore()
                    }
                }
            }

            // ---------- آتش و انرژی (۸) ----------
            PenKind.PLASMA_ORB -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val pulse = 0.6f + 0.4f * sin(t * 5f + i)
                    val r = size * (1.4f + pulse * 0.5f)
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG)
                    glow.shader = RadialGradient(
                        pt.x, pt.y, r,
                        intArrayOf(
                            withAlpha(Color.WHITE, a),
                            withAlpha(color, (a * 0.7f).toInt()),
                            withAlpha(color, 0)
                        ),
                        floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(pt.x, pt.y, r, glow)
                    // قوس‌های الکتریکی
                    for (k in 0 until 4) {
                        val ang = t * 3f + k * halfPi + i
                        val path = Path()
                        path.moveTo(pt.x, pt.y)
                        var x = pt.x
                        var y = pt.y
                        for (m in 0 until 6) {
                            x += cos(ang + (rng.nextFloat() - 0.5f) * 0.8f) * r * 0.2f
                            y += sin(ang + (rng.nextFloat() - 0.5f) * 0.8f) * r * 0.2f
                            path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.8f).toInt(), size * 0.06f + 0.4f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.LIGHTNING_CHAIN -> {
                val s = sampled(pts, size * 0.5f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, fill(color, a))
                } else {
                    for (pass in 0 until 2) {
                        val path = Path()
                        for (i in s.indices) {
                            val p = s[i]
                            val jx = if (i == 0 || i == s.size - 1) 0f else (rng.nextFloat() - 0.5f) * size * (if (pass == 0) 1.5f else 0.8f)
                            val jy = if (i == 0 || i == s.size - 1) 0f else (rng.nextFloat() - 0.5f) * size * (if (pass == 0) 1.5f else 0.8f)
                            if (i == 0) path.moveTo(p.x + jx, p.y + jy) else path.lineTo(p.x + jx, p.y + jy)
                        }
                        val pulse = 0.7f + 0.3f * sin(t * 8f)
                        val alpha = (a * pulse * (if (pass == 0) 0.7f else 1f)).toInt()
                        canvas.drawPath(path, stroke(if (pass == 1) Color.WHITE else color, alpha, size * (if (pass == 0) 0.2f else 0.08f) + 0.5f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.LAVA_FLOW -> {
                val path = FreeDesignPens.smoothPath(pts)
                val glow = stroke(color, (a * 0.35f).toInt(), size * 1.8f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 0.9f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, glow)
                canvas.drawPath(path, stroke(hueShift(color, -20f), a, size * 0.7f, Paint.Cap.ROUND))
                // حباب‌های جوش
                for (pt in sampled(pts, size * 1.2f)) {
                    if (rng.nextFloat() < 0.5f) {
                        val phase = (t * 1.5f + rng.nextFloat() * 3f) % 1f
                        val r = size * 0.3f * (1f - phase)
                        val al = (a * (1f - phase)).toInt()
                        if (al > 5) {
                            canvas.drawCircle(pt.x + (rng.nextFloat() - 0.5f) * size,
                                pt.y - phase * size * 0.8f, r,
                                fill(0xFFFFEB3B.toInt(), al))
                        }
                    }
                }
            }
            PenKind.SOLAR_WIND -> {
                alongPath(pts, size * 0.5f, if (live) t * size * 3f else 0f) { x, y, ang ->
                    for (k in 0 until 4) {
                        val sideAng = ang + (rng.nextFloat() - 0.5f) * 0.8f
                        val len = size * (0.6f + rng.nextFloat() * 1.2f)
                        val c = if (rng.nextFloat() < 0.4f) Color.WHITE else hueShift(color, rng.nextFloat() * 30f - 15f)
                        canvas.drawLine(x, y, x + cos(sideAng) * len, y + sin(sideAng) * len,
                            stroke(c, (a * (0.4f + 0.5f * rng.nextFloat())).toInt(), size * 0.08f + 0.4f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.ENERGY_PULSE -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val phase = (t * 0.8f + i * 0.2f + k * 0.33f) % 1f
                        val r = size * (0.3f + phase * 2f)
                        val al = (a * (1f - phase)).toInt()
                        if (al <= 5) continue
                        canvas.drawCircle(pt.x, pt.y, r,
                            stroke(color, al, size * (0.2f - phase * 0.15f) + 0.5f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.STATIC_FIELD -> {
                alongPath(pts, size * 0.4f, 0f) { x, y, _ ->
                    for (k in 0 until 2) {
                        val ang = rng.nextFloat() * 2f * pi
                        val len = size * (0.2f + rng.nextFloat() * 0.5f)
                        val x2 = x + cos(ang) * len
                        val y2 = y + sin(ang) * len
                        val pulse = 0.5f + 0.5f * sin(t * 10f + x * 0.1f)
                        canvas.drawLine(x, y, x2, y2,
                            stroke(color, (a * pulse).toInt(), size * 0.06f + 0.3f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.EMBER_RISE -> {
                for (i in pts.indices step maxOf(1, pts.size / 10)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val phase = (t * 0.8f + i * 0.3f + k * 0.33f) % 1f
                        val x = pt.x + sin(t * 1.2f + k * 2f + i) * size * 0.5f
                        val y = pt.y - phase * size * 2.5f
                        val al = (a * (1f - phase) * (1f - phase)).toInt()
                        if (al <= 5) continue
                        val r = size * 0.15f * (1f - phase * 0.6f)
                        canvas.drawCircle(x, y, r, fill(hueShift(color, -phase * 20f), al))
                    }
                }
            }
            PenKind.PHOENIX_FEATHER -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val sway = if (live) sin(t * 2f + i * 0.7f) * 0.3f else 0f
                    // بدنهٔ پر
                    val path = Path()
                    path.moveTo(pt.x, pt.y + size * 0.8f)
                    path.quadTo(pt.x + sway * size + size * 0.4f, pt.y, pt.x, pt.y - size * 1.2f)
                    path.quadTo(pt.x + sway * size - size * 0.4f, pt.y, pt.x, pt.y + size * 0.8f)
                    path.close()
                    val grad = LinearGradient(pt.x, pt.y + size, pt.x, pt.y - size,
                        intArrayOf(0xFFFF6D00.toInt(), color, 0xFFFFD600.toInt(), Color.WHITE),
                        null, Shader.TileMode.CLAMP)
                    val p = fill(color, a).apply { shader = grad }
                    canvas.drawPath(path, p)
                    // رگه‌های وسط
                    for (m in 0 until 8) {
                        val u = m / 7f
                        val y = pt.y + size * 0.8f - u * size * 2f
                        val sw = sin(u * pi) * size * 0.35f
                        canvas.drawLine(pt.x, y, pt.x + sway * size + sw, y,
                            stroke(Color.WHITE, (a * 0.6f).toInt(), size * 0.04f + 0.3f, Paint.Cap.ROUND))
                    }
                }
            }

            // ---------- جادویی (۸) ----------
            PenKind.RUNE_GLOW -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val pulse = 0.6f + 0.4f * sin(t * 3f + i)
                    val glow = fill(color, (a * 0.4f * pulse).toInt())
                    glow.maskFilter = BlurMaskFilter(size * 1.2f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x, pt.y, size * 1.3f, glow)
                    // شکل رون ساده
                    val rot = if (live) t * 0.5f else 0f
                    canvas.save()
                    canvas.translate(pt.x, pt.y)
                    canvas.rotate(Math.toDegrees(rot.toDouble()).toFloat())
                    val r = size * 0.6f
                    val lineC = stroke(Color.WHITE, (a * pulse).toInt(), size * 0.1f + 0.5f, Paint.Cap.ROUND)
                    canvas.drawLine(-r, -r, r, -r, lineC)
                    canvas.drawLine(-r, -r, 0f, r, lineC)
                    canvas.drawLine(r, -r, 0f, r, lineC)
                    canvas.drawLine(-r * 0.5f, 0f, r * 0.5f, 0f, lineC)
                    canvas.restore()
                }
            }
            PenKind.FAIRY_DUST -> {
                for (i in pts.indices step maxOf(1, pts.size / 14)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val ang = rng.nextFloat() * 2f * pi + (if (live) t * 0.8f else 0f)
                        val d = size * (0.3f + rng.nextFloat() * 1.2f)
                        val x = pt.x + cos(ang) * d
                        val y = pt.y + sin(ang) * d
                        val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 4f + x * 0.1f + i))
                        val r = size * (0.08f + rng.nextFloat() * 0.12f)
                        canvas.drawCircle(x, y, r, fill(Color.WHITE, (a * tw).toInt()))
                        canvas.drawCircle(x, y, r * 2.5f, fill(color, (a * tw * 0.3f).toInt()))
                    }
                }
            }
            PenKind.PORTAL_SWIRL -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val rot = if (live) t * 1.5f + i * 0.5f else 0f
                    for (arm in 0 until 4) {
                        val baseAng = rot + arm * halfPi
                        val path = Path()
                        for (k in 0..20) {
                            val u = k / 20f
                            val ang = baseAng + u * 3f * pi
                            val r = size * (0.15f + u * 1.4f)
                            val x = pt.x + cos(ang) * r
                            val y = pt.y + sin(ang) * r
                            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(hueShift(color, arm * 30f), (a * 0.85f).toInt(), size * 0.15f + 0.5f, Paint.Cap.ROUND))
                    }
                    // هستهٔ مرکزی
                    val coreP = fill(Color.WHITE, a)
                    canvas.drawCircle(pt.x, pt.y, size * 0.2f, coreP)
                    val halo = fill(color, (a * 0.6f).toInt())
                    halo.maskFilter = BlurMaskFilter(size * 0.8f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x, pt.y, size * 0.8f, halo)
                }
            }
            PenKind.SPELL_CIRCLE -> {
                for (i in pts.indices step maxOf(1, pts.size / 5)) {
                    val pt = pts[i]
                    val rot = if (live) t * 0.5f + i * 0.4f else 0f
                    canvas.save()
                    canvas.translate(pt.x, pt.y)
                    canvas.rotate(Math.toDegrees(rot.toDouble()).toFloat())
                    val r1 = size * 1.2f
                    val r2 = size * 0.7f
                    canvas.drawCircle(0f, 0f, r1, stroke(color, a, size * 0.12f + 0.5f, Paint.Cap.ROUND))
                    canvas.drawCircle(0f, 0f, r2, stroke(color, a, size * 0.1f + 0.4f, Paint.Cap.ROUND))
                    // ستاره پنج‌پر داخل
                    val star = Path()
                    for (k in 0 until 5) {
                        val ang = -halfPi + k * (2f * pi / 5f)
                        val x = cos(ang) * r2 * 0.9f
                        val y = sin(ang) * r2 * 0.9f
                        if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
                    }
                    star.close()
                    canvas.drawPath(star, stroke(hueShift(color, 40f), (a * 0.85f).toInt(), size * 0.08f + 0.4f, Paint.Cap.ROUND))
                    // نقاط روی دایره
                    for (k in 0 until 8) {
                        val ang = k * (2f * pi / 8f)
                        canvas.drawCircle(cos(ang) * r1, sin(ang) * r1, size * 0.08f + 0.4f,
                            fill(Color.WHITE, (a * (0.6f + 0.4f * sin(t * 4f + k))).toInt()))
                    }
                    canvas.restore()
                }
            }
            PenKind.ENCHANTED_RIBBON -> {
                val s = sampled(pts, size * 0.6f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, fill(color, a))
                } else {
                    for (k in 0 until 3) {
                        val c = hueShift(color, k * 40f)
                        val path = Path()
                        var dist = 0f
                        for (i in s.indices) {
                            val p = s[i]
                            val ang = if (i == 0) atan2(s[1].y - p.y, s[1].x - p.x)
                            else atan2(p.y - s[i - 1].y, p.x - s[i - 1].x)
                            if (i > 0) dist += hypot(p.x - s[i - 1].x, p.y - s[i - 1].y)
                            val off = sin(dist / (size * 2f) + t * 2f + k * 1.2f) * size * (0.9f - k * 0.2f)
                            val x = p.x + cos(ang + halfPi) * off
                            val y = p.y + sin(ang + halfPi) * off
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(c, (a * 0.6f).toInt(), size * 0.15f + 0.5f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.DRAGON_BREATH -> {
                for (i in pts.indices step maxOf(1, pts.size / 8)) {
                    val pt = pts[i]
                    val pulse = 0.6f + 0.4f * sin(t * 4f + i)
                    // شعله‌های چندلایه
                    for (k in 0 until 3) {
                        val phase = (t * 1.5f + i * 0.3f + k * 0.33f) % 1f
                        val r = size * (0.5f + phase * 1.2f)
                        val al = (a * (1f - phase) * pulse).toInt()
                        if (al <= 5) continue
                        val c = when (k) {
                            0 -> hueShift(color, -30f)
                            1 -> color
                            else -> 0xFFFFD600.toInt()
                        }
                        canvas.drawCircle(pt.x + sin(t * 2f + k + i) * size * 0.4f,
                            pt.y + (rng.nextFloat() - 0.5f) * size * 0.5f,
                            r, fill(c, al))
                    }
                }
            }
            PenKind.UNICORN_SPARKLE -> {
                for (i in pts.indices step maxOf(1, pts.size / 12)) {
                    val pt = pts[i]
                    for (k in 0 until 3) {
                        val hue = (t * 60f + i * 30f + k * 60f) % 360f
                        val c = Color.HSVToColor(floatArrayOf(hue, 0.6f, 1f))
                        val ang = rng.nextFloat() * 2f * pi
                        val d = size * (0.2f + rng.nextFloat() * 1f)
                        val x = pt.x + cos(ang) * d
                        val y = pt.y + sin(ang) * d
                        val tw = 0.5f + 0.5f * sin(t * 5f + i + k)
                        FreeDesignPens.drawStar(canvas, x, y, size * 0.3f * tw, fill(c, (a * tw).toInt()))
                    }
                }
            }
            PenKind.MYSTIC_SMOKE -> {
                for (pt in sampled(pts, size * 1.2f)) {
                    for (k in 0 until 2) {
                        val ox = (rng.nextFloat() - 0.5f) * size * 1.5f
                        val oy = (rng.nextFloat() - 0.5f) * size * 1.5f
                        val r = size * (0.6f + rng.nextFloat() * 0.8f)
                        val p = fill(hueShift(color, (rng.nextFloat() - 0.5f) * 40f), (a * 0.16f).toInt())
                        p.maskFilter = BlurMaskFilter(size * 0.9f, BlurMaskFilter.Blur.NORMAL)
                        canvas.drawCircle(pt.x + ox, pt.y + oy - (if (live) t * size * 0.3f % size else 0f), r, p)
                    }
                }
            }

            // ---------- هندسی و انتزاعی (۸) ----------
            PenKind.ROTATING_CUBES -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val rot = if (live) t * 0.8f + i * 0.5f else 0f
                    val r = size * 0.7f
                    // مکعب ایزومتریک ساده
                    canvas.save()
                    canvas.translate(pt.x, pt.y)
                    canvas.rotate(Math.toDegrees(rot.toDouble()).toFloat())
                    val top = Path().apply {
                        moveTo(0f, -r)
                        lineTo(r * 0.7f, -r * 0.5f)
                        lineTo(0f, 0f)
                        lineTo(-r * 0.7f, -r * 0.5f)
                        close()
                    }
                    val left = Path().apply {
                        moveTo(-r * 0.7f, -r * 0.5f)
                        lineTo(0f, 0f)
                        lineTo(0f, r)
                        lineTo(-r * 0.7f, r * 0.5f)
                        close()
                    }
                    val right = Path().apply {
                        moveTo(r * 0.7f, -r * 0.5f)
                        lineTo(0f, 0f)
                        lineTo(0f, r)
                        lineTo(r * 0.7f, r * 0.5f)
                        close()
                    }
                    canvas.drawPath(top, fill(shade(color, 1.3f), a))
                    canvas.drawPath(left, fill(shade(color, 0.7f), a))
                    canvas.drawPath(right, fill(color, a))
                    canvas.restore()
                }
            }
            PenKind.MOBIUS_STRIP -> {
                val s = sampled(pts, size * 0.6f)
                if (s.size < 2) {
                    canvas.drawCircle(s[0].x, s[0].y, size * 0.4f, fill(color, a))
                } else {
                    val path = Path()
                    var dist = 0f
                    for (i in s.indices) {
                        val p = s[i]
                        val ang = if (i == 0) atan2(s[1].y - p.y, s[1].x - p.x)
                        else atan2(p.y - s[i - 1].y, p.x - s[i - 1].x)
                        if (i > 0) dist += hypot(p.x - s[i - 1].x, p.y - s[i - 1].y)
                        val twist = sin(dist / size + t * 2f) * size * 0.8f
                        val x = p.x + cos(ang + halfPi) * twist
                        val y = p.y + sin(ang + halfPi) * twist
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, stroke(color, a, size * 0.25f + 0.6f, Paint.Cap.ROUND))
                    canvas.drawPath(path, stroke(Color.WHITE, (a * 0.3f).toInt(), size * 0.06f + 0.3f, Paint.Cap.ROUND))
                }
            }
            PenKind.FRACTAL_ECHO -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val scale = if (live) 0.6f + 0.4f * sin(t * 1.5f + i) else 1f
                    for (k in 0 until 4) {
                        val r = size * (0.3f + k * 0.4f) * scale
                        val al = (a * (1f - k * 0.22f)).toInt()
                        val rot = k * 0.5f
                        drawPolygon(canvas, pt.x, pt.y, r, 6, rot,
                            stroke(hueShift(color, k * 25f), al, size * 0.1f + 0.5f, Paint.Cap.ROUND))
                    }
                }
            }
            PenKind.LISSAJOUS_CURVE -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val path = Path()
                    val steps = 48
                    val a1 = 3f
                    val b1 = 2f
                    val phase = if (live) t * 1.5f else 0f
                    for (k in 0..steps) {
                        val u = k / steps.toFloat() * 2f * pi
                        val x = pt.x + sin(a1 * u + phase) * size * 1.2f
                        val y = pt.y + sin(b1 * u) * size * 1.2f
                        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, stroke(color, (a * 0.8f).toInt(), size * 0.1f + 0.5f, Paint.Cap.ROUND))
                }
            }
            PenKind.SPIROGRAPH -> {
                for (i in pts.indices step maxOf(1, pts.size / 5)) {
                    val pt = pts[i]
                    val path = Path()
                    val steps = 60
                    val phase = if (live) t * 0.5f + i * 0.3f else 0f
                    for (k in 0..steps) {
                        val u = k / steps.toFloat() * 6f * pi
                        val R = size * 1.2f
                        val r = size * 0.35f
                        val d = size * 0.8f
                        val x = pt.x + (R - r) * cos(u) + d * cos((R - r) / r * u + phase)
                        val y = pt.y + (R - r) * sin(u) - d * sin((R - r) / r * u + phase)
                        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, stroke(hueShift(color, i * 20f), (a * 0.85f).toInt(), size * 0.09f + 0.4f, Paint.Cap.ROUND))
                }
            }
            PenKind.PENDULUM -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val sway = sin(t * 2f + i * 0.5f) * 0.5f
                    val len = size * 1.4f
                    val endX = pt.x + sin(sway) * len
                    val endY = pt.y + cos(sway) * len
                    canvas.drawLine(pt.x, pt.y, endX, endY, stroke(color, a, size * 0.12f + 0.5f, Paint.Cap.ROUND))
                    canvas.drawCircle(endX, endY, size * 0.35f, fill(color, a))
                    canvas.drawCircle(endX, endY, size * 0.35f, stroke(Color.WHITE, (a * 0.6f).toInt(), size * 0.06f + 0.3f, Paint.Cap.ROUND))
                }
            }
            PenKind.VORTEX_TUNNEL -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val rot = if (live) t * 1.8f + i * 0.5f else 0f
                    for (k in 0 until 4) {
                        val phase = k / 4f
                        val path = Path()
                        for (m in 0..24) {
                            val u = m / 24f
                            val ang = rot + u * 3f * pi + phase * 2f * pi
                            val r = size * (0.15f + u * 1.6f)
                            val x = pt.x + cos(ang) * r
                            val y = pt.y + sin(ang) * r
                            if (m == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, stroke(hueShift(color, k * 45f), (a * (0.85f - k * 0.1f)).toInt(), size * 0.12f + 0.5f, Paint.Cap.ROUND))
                    }
                    canvas.drawCircle(pt.x, pt.y, size * 0.15f, fill(Color.WHITE, a))
                }
            }
            PenKind.KALEIDOSCOPE -> {
                for (i in pts.indices step maxOf(1, pts.size / 6)) {
                    val pt = pts[i]
                    val rot = if (live) t * 0.6f + i * 0.4f else 0f
                    val hueShiftBase = (t * 40f + i * 30f) % 360f
                    for (k in 0 until 8) {
                        val ang = rot + k * (2f * pi / 8f)
                        val r = size * 0.9f
                        val x = pt.x + cos(ang) * r
                        val y = pt.y + sin(ang) * r
                        val c = Color.HSVToColor(floatArrayOf((hueShiftBase + k * 45f) % 360f, 0.75f, 1f))
                        // شکل الماسی
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate(Math.toDegrees((ang + rot).toDouble()).toFloat())
                        val diamond = Path().apply {
                            moveTo(0f, -size * 0.35f)
                            lineTo(size * 0.25f, 0f)
                            lineTo(0f, size * 0.35f)
                            lineTo(-size * 0.25f, 0f)
                            close()
                        }
                        canvas.drawPath(diamond, fill(c, a))
                        canvas.drawPath(diamond, stroke(Color.WHITE, (a * 0.5f).toInt(), size * 0.05f + 0.3f, Paint.Cap.ROUND))
                        canvas.restore()
                    }
                    canvas.drawCircle(pt.x, pt.y, size * 0.15f, fill(Color.WHITE, a))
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
