package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.BlurMaskFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * کاتالوگ قلم‌های طراحی آزاد (شبیه KidsDoodle و گسترده‌تر).
 * هر قلم فقط روی بوم نقاشی اثر می‌گذارد؛ حروف دبیره لایهٔ جدا هستند.
 */
data class DesignPen(
    val id: String,
    val title: String,
    val kind: PenKind,
    val preview: Int
)

enum class PenKind {
    MARKER, FINE, BOLD, PENCIL, SOFT_PENCIL, CRAYON, CHALK, CHARCOAL,
    FOUNTAIN, CALLIGRAPHY, BRUSH, WATERCOLOR, OIL, SPRAY, AIRBRUSH,
    HIGHLIGHTER, NEON, GLITTER, RAINBOW, DOTTED, DASHED, DOUBLE,
    HEART, STAR, FLOWER, LEAF, CIRCLE, SQUARE, FUR, SMOKE, FIRE,
    ICE, INKBLOT, PIXEL, MOSAIC, RIBBON, WAVE, LIGHTNING, SPARKLE, GLOW, ERASER
}

object FreeDesignPens {

    val all: List<DesignPen> = listOf(
        DesignPen("eraser", "پاک‌کن", PenKind.ERASER, 0xFFB0BEC5.toInt()),
        DesignPen("marker", "ماژیک", PenKind.MARKER, 0xFF1C2536.toInt()),
        DesignPen("fine", "روان‌نویس", PenKind.FINE, 0xFF1565C0.toInt()),
        DesignPen("bold", "ماژیک پهن", PenKind.BOLD, 0xFF0D47A1.toInt()),
        DesignPen("pencil", "مداد", PenKind.PENCIL, 0xFF5D4037.toInt()),
        DesignPen("soft_pencil", "مداد نرم", PenKind.SOFT_PENCIL, 0xFF6D4C41.toInt()),
        DesignPen("crayon", "مدادشمعی", PenKind.CRAYON, 0xFFE53935.toInt()),
        DesignPen("chalk", "گچ", PenKind.CHALK, 0xFFECEFF1.toInt()),
        DesignPen("charcoal", "زغال", PenKind.CHARCOAL, 0xFF212121.toInt()),
        DesignPen("fountain", "خودنویس", PenKind.FOUNTAIN, 0xFF1A237E.toInt()),
        DesignPen("calligraphy", "خوشنویسی", PenKind.CALLIGRAPHY, 0xFF3E2723.toInt()),
        DesignPen("brush", "قلم‌مو", PenKind.BRUSH, 0xFF4E342E.toInt()),
        DesignPen("watercolor", "آبرنگ", PenKind.WATERCOLOR, 0xFF26A69A.toInt()),
        DesignPen("oil", "رنگ روغن", PenKind.OIL, 0xFF8D6E63.toInt()),
        DesignPen("spray", "اسپری", PenKind.SPRAY, 0xFF00838F.toInt()),
        DesignPen("airbrush", "ایربراش", PenKind.AIRBRUSH, 0xFF5C6BC0.toInt()),
        DesignPen("highlighter", "هایلایتر", PenKind.HIGHLIGHTER, 0xFFFFEB3B.toInt()),
        DesignPen("neon", "نئون", PenKind.NEON, 0xFF00E5FF.toInt()),
        DesignPen("glitter", "اکلیل", PenKind.GLITTER, 0xFFFFD54F.toInt()),
        DesignPen("rainbow", "رنگین‌کمان", PenKind.RAINBOW, 0xFFE91E63.toInt()),
        DesignPen("dotted", "نقطه‌چین", PenKind.DOTTED, 0xFF6A1B9A.toInt()),
        DesignPen("dashed", "خط‌چین", PenKind.DASHED, 0xFF37474F.toInt()),
        DesignPen("double", "دوخط", PenKind.DOUBLE, 0xFF0277BD.toInt()),
        DesignPen("heart", "قلب", PenKind.HEART, 0xFFD32F2F.toInt()),
        DesignPen("star", "ستاره", PenKind.STAR, 0xFFF9A825.toInt()),
        DesignPen("flower", "گل", PenKind.FLOWER, 0xFFEC407A.toInt()),
        DesignPen("leaf", "برگ", PenKind.LEAF, 0xFF2E7D32.toInt()),
        DesignPen("circle", "دایره", PenKind.CIRCLE, 0xFF0288D1.toInt()),
        DesignPen("square", "مربع", PenKind.SQUARE, 0xFF455A64.toInt()),
        DesignPen("fur", "مویی", PenKind.FUR, 0xFF6D4C41.toInt()),
        DesignPen("smoke", "دود", PenKind.SMOKE, 0xFF90A4AE.toInt()),
        DesignPen("fire", "آتش", PenKind.FIRE, 0xFFFF6D00.toInt()),
        DesignPen("ice", "یخ", PenKind.ICE, 0xFF4FC3F7.toInt()),
        DesignPen("inkblot", "جوهر", PenKind.INKBLOT, 0xFF311B92.toInt()),
        DesignPen("pixel", "پیکسل", PenKind.PIXEL, 0xFF00C853.toInt()),
        DesignPen("mosaic", "موزاییک", PenKind.MOSAIC, 0xFF00897B.toInt()),
        DesignPen("ribbon", "روبان", PenKind.RIBBON, 0xFFC2185B.toInt()),
        DesignPen("wave", "موج", PenKind.WAVE, 0xFF0277BD.toInt()),
        DesignPen("lightning", "رعد", PenKind.LIGHTNING, 0xFFFFD600.toInt()),
        DesignPen("sparkle", "درخشش", PenKind.SPARKLE, 0xFFFFF59D.toInt()),
        DesignPen("glow", "هاله‌نور", PenKind.GLOW, 0xFF82B1FF.toInt()),
        // مجموعهٔ تکمیلی برای تنوع بیشتر؛ هرکدام رفتار بصری مستقل/تنظیم متفاوتی دارند.
        DesignPen("marker_soft", "ماژیک نرم", PenKind.MARKER, 0xFF7E57C2.toInt()),
        DesignPen("marker_round", "ماژیک گرد", PenKind.BOLD, 0xFF3949AB.toInt()),
        DesignPen("ink_fine", "جوهر نازک", PenKind.FINE, 0xFF00838F.toInt()),
        DesignPen("ink_wash", "جوهر شسته", PenKind.WATERCOLOR, 0xFF00897B.toInt()),
        DesignPen("dry_brush", "قلم‌موی خشک", PenKind.BRUSH, 0xFF795548.toInt()),
        DesignPen("pastel", "پاستل", PenKind.SOFT_PENCIL, 0xFFAB47BC.toInt()),
        DesignPen("felt", "ماژیک نمدی", PenKind.MARKER, 0xFFEF6C00.toInt()),
        DesignPen("spray_fine", "اسپری ریز", PenKind.SPRAY, 0xFF26A69A.toInt()),
        DesignPen("glow_soft", "هاله نرم", PenKind.GLOW, 0xFF7C4DFF.toInt()),
        DesignPen("sparkle_dense", "درخشش پر", PenKind.SPARKLE, 0xFFFFB300.toInt()),
        DesignPen("ribbon_thin", "روبان ظریف", PenKind.RIBBON, 0xFFD81B60.toInt()),
        DesignPen("wave_soft", "موج نرم", PenKind.WAVE, 0xFF1E88E5.toInt())
    )

    val default: DesignPen get() = all.first { it.id == "marker" }

    fun byId(id: String): DesignPen = all.firstOrNull { it.id == id } ?: default

    fun draw(
        canvas: Canvas,
        points: List<StrokePoint>,
        pen: DesignPen,
        color: Int,
        size: Float,
        alpha: Int,
        rng: Random
    ) {
        if (points.isEmpty()) return
        val a = alpha.coerceIn(0, 255)
        when (pen.kind) {
            PenKind.ERASER -> {
                val p = strokePaint(Color.BLACK, 255, size * 1.6f, Paint.Cap.ROUND)
                p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.MARKER, PenKind.FINE, PenKind.BOLD -> {
                val w = size * when (pen.kind) {
                    PenKind.FINE -> 0.45f
                    PenKind.BOLD -> 1.85f
                    else -> 1f
                }
                strokePaint(color, a, w, Paint.Cap.ROUND).let {
                    canvas.drawPath(smoothPath(points), it)
                }
            }
            PenKind.PENCIL, PenKind.SOFT_PENCIL -> {
                val layers = if (pen.kind == PenKind.SOFT_PENCIL) 5 else 3
                val base = strokePaint(color, (a * 0.28f).toInt().coerceAtLeast(20), size * 0.55f, Paint.Cap.ROUND)
                for (i in 0 until layers) {
                    val ox = (i - layers / 2f) * size * 0.08f
                    val oy = (layers / 2f - i) * size * 0.05f
                    canvas.save()
                    canvas.translate(ox, oy)
                    canvas.drawPath(smoothPath(points), base)
                    canvas.restore()
                }
            }
            PenKind.CRAYON -> {
                val p = strokePaint(color, (a * 0.55f).toInt(), size * 1.15f, Paint.Cap.ROUND)
                p.strokeJoin = Paint.Join.ROUND
                canvas.drawPath(jitterPath(points, size * 0.18f, rng), p)
            }
            PenKind.CHALK -> {
                val p = strokePaint(color, (a * 0.4f).toInt(), size * 1.3f, Paint.Cap.ROUND)
                canvas.drawPath(jitterPath(points, size * 0.35f, rng), p)
                val dust = Paint(p)
                dust.strokeWidth = size * 0.35f
                dust.alpha = (a * 0.2f).toInt()
                for (pt in sample(points, size * 0.7f)) {
                    canvas.drawCircle(pt.x + rng.nextFloat() * size - size / 2, pt.y + rng.nextFloat() * size - size / 2, size * 0.12f, dust)
                }
            }
            PenKind.CHARCOAL -> {
                val p = strokePaint(color, (a * 0.7f).toInt(), size * 1.4f, Paint.Cap.ROUND)
                p.maskFilter = BlurMaskFilter(size * 0.35f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(smoothPath(points), p)
                p.maskFilter = null
                p.strokeWidth = size * 0.5f
                p.alpha = a
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.FOUNTAIN -> {
                val path = Path()
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last == null) {
                        path.moveTo(pt.x, pt.y)
                    } else {
                        val spd = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val w = (size * (1.4f - (spd / 18f).coerceIn(0f, 1f))).coerceAtLeast(size * 0.25f)
                        val paint = strokePaint(color, a, w, Paint.Cap.ROUND)
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, paint)
                    }
                    prev = pt
                }
            }
            PenKind.CALLIGRAPHY -> {
                val p = strokePaint(color, a, size * 1.2f, Paint.Cap.SQUARE)
                p.strokeJoin = Paint.Join.MITER
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + 0.7f) * size * 0.45f
                        val oy = sin(ang + 0.7f) * size * 0.45f
                        canvas.drawLine(last.x - ox, last.y - oy, pt.x + ox, pt.y + oy, p)
                    }
                    prev = pt
                }
            }
            PenKind.BRUSH -> {
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val spd = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val w = size * (1.6f - (spd / 22f).coerceIn(0f, 1.1f))
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, strokePaint(color, a, w, Paint.Cap.ROUND))
                    }
                    prev = pt
                }
            }
            PenKind.WATERCOLOR -> {
                val p = fillPaint(color, (a * 0.22f).toInt())
                p.maskFilter = BlurMaskFilter(size * 0.8f, BlurMaskFilter.Blur.NORMAL)
                for (pt in sample(points, size * 0.45f)) {
                    canvas.drawCircle(pt.x, pt.y, size * (0.7f + rng.nextFloat() * 0.5f), p)
                }
            }
            PenKind.OIL -> {
                val p = strokePaint(color, (a * 0.85f).toInt(), size * 1.6f, Paint.Cap.ROUND)
                p.maskFilter = BlurMaskFilter(size * 0.2f, BlurMaskFilter.Blur.SOLID)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.SPRAY, PenKind.AIRBRUSH -> {
                val radius = if (pen.kind == PenKind.AIRBRUSH) size * 1.8f else size * 1.3f
                val count = if (pen.kind == PenKind.AIRBRUSH) 14 else 22
                val p = fillPaint(color, if (pen.kind == PenKind.AIRBRUSH) (a * 0.12f).toInt() else (a * 0.28f).toInt())
                for (pt in sample(points, size * 0.35f)) {
                    repeat(count) {
                        val dx = (rng.nextFloat() - 0.5f) * radius * 2
                        val dy = (rng.nextFloat() - 0.5f) * radius * 2
                        if (dx * dx + dy * dy <= radius * radius) {
                            canvas.drawCircle(pt.x + dx, pt.y + dy, if (pen.kind == PenKind.AIRBRUSH) size * 0.18f else size * 0.08f, p)
                        }
                    }
                }
            }
            PenKind.HIGHLIGHTER -> {
                val p = strokePaint(color, (a * 0.35f).toInt().coerceAtLeast(40), size * 2.4f, Paint.Cap.SQUARE)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.NEON, PenKind.GLOW -> {
                val glow = strokePaint(color, (a * 0.45f).toInt(), size * 2.8f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 1.1f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(smoothPath(points), glow)
                val core = strokePaint(Color.WHITE, a, size * 0.55f, Paint.Cap.ROUND)
                canvas.drawPath(smoothPath(points), core)
                val inner = strokePaint(color, a, size * 0.9f, Paint.Cap.ROUND)
                canvas.drawPath(smoothPath(points), inner)
            }
            PenKind.GLITTER, PenKind.SPARKLE -> {
                canvas.drawPath(smoothPath(points), strokePaint(color, (a * 0.7f).toInt(), size * 0.7f, Paint.Cap.ROUND))
                val spark = fillPaint(0xFFFFF59D.toInt(), a)
                for (pt in sample(points, size * 0.8f)) {
                    if (rng.nextFloat() > 0.35f) {
                        val s = size * (0.15f + rng.nextFloat() * 0.35f)
                        drawStar(canvas, pt.x + (rng.nextFloat() - 0.5f) * size, pt.y + (rng.nextFloat() - 0.5f) * size, s, spark)
                    }
                }
            }
            PenKind.RAINBOW -> {
                val total = pathLength(points).coerceAtLeast(1f)
                var acc = 0f
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val d = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val hue = (acc / total) * 360f
                        val c = Color.HSVToColor(a, floatArrayOf(hue, 0.85f, 1f))
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, strokePaint(c, a, size, Paint.Cap.ROUND))
                        acc += d
                    }
                    prev = pt
                }
            }
            PenKind.DOTTED -> {
                val p = fillPaint(color, a)
                for (pt in sample(points, size * 1.15f)) canvas.drawCircle(pt.x, pt.y, size * 0.38f, p)
            }
            PenKind.DASHED -> {
                val p = strokePaint(color, a, size * 0.7f, Paint.Cap.BUTT)
                p.pathEffect = DashPathEffect(floatArrayOf(size * 2.2f, size * 1.4f), 0f)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.DOUBLE -> {
                val p = strokePaint(color, a, size * 0.45f, Paint.Cap.ROUND)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + Math.PI / 2).toFloat() * size * 0.45f
                        val oy = sin(ang + Math.PI / 2).toFloat() * size * 0.45f
                        canvas.drawLine(last.x + ox, last.y + oy, pt.x + ox, pt.y + oy, p)
                        canvas.drawLine(last.x - ox, last.y - oy, pt.x - ox, pt.y - oy, p)
                    }
                    prev = pt
                }
            }
            PenKind.HEART, PenKind.STAR, PenKind.FLOWER, PenKind.LEAF, PenKind.CIRCLE, PenKind.SQUARE -> {
                val p = fillPaint(color, a)
                for (pt in sample(points, size * 1.6f)) {
                    when (pen.kind) {
                        PenKind.HEART -> drawHeart(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.STAR -> drawStar(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.FLOWER -> drawFlower(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.LEAF -> drawLeaf(canvas, pt.x, pt.y, size * 0.8f, p)
                        PenKind.CIRCLE -> canvas.drawCircle(pt.x, pt.y, size * 0.45f, p)
                        else -> canvas.drawRect(pt.x - size * 0.4f, pt.y - size * 0.4f, pt.x + size * 0.4f, pt.y + size * 0.4f, p)
                    }
                }
            }
            PenKind.FUR -> {
                val p = strokePaint(color, a, size * 0.18f, Paint.Cap.ROUND)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val len = size * (0.6f + rng.nextFloat())
                        val a1 = ang + 1.2f + (rng.nextFloat() - 0.5f)
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(a1) * len, pt.y + sin(a1) * len, p)
                    }
                    prev = pt
                }
            }
            PenKind.SMOKE -> {
                val p = fillPaint(color, (a * 0.14f).toInt())
                p.maskFilter = BlurMaskFilter(size * 0.9f, BlurMaskFilter.Blur.NORMAL)
                for (pt in sample(points, size * 0.5f)) {
                    canvas.drawCircle(pt.x, pt.y - size * 0.2f, size * (0.6f + rng.nextFloat()), p)
                }
            }
            PenKind.FIRE -> {
                for (pt in sample(points, size * 0.4f)) {
                    val hues = floatArrayOf(12f, 28f, 48f)
                    val h = hues[rng.nextInt(hues.size)]
                    val c = Color.HSVToColor(a, floatArrayOf(h, 0.95f, 1f))
                    val p = fillPaint(c, (a * 0.55f).toInt())
                    p.maskFilter = BlurMaskFilter(size * 0.4f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x + (rng.nextFloat() - 0.5f) * size * 0.4f, pt.y - rng.nextFloat() * size, size * (0.3f + rng.nextFloat() * 0.5f), p)
                }
            }
            PenKind.ICE -> {
                val p = strokePaint(color, a, size * 0.18f, Paint.Cap.ROUND)
                val fill = fillPaint(color, (a * 0.25f).toInt())
                for (pt in sample(points, size * 0.9f)) {
                    canvas.drawCircle(pt.x, pt.y, size * 0.35f, fill)
                    repeat(4) {
                        val ang = it * Math.PI / 2 + rng.nextFloat() * 0.4
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang).toFloat() * size, pt.y + sin(ang).toFloat() * size, p)
                    }
                }
            }
            PenKind.INKBLOT -> {
                val p = fillPaint(color, (a * 0.55f).toInt())
                for (pt in sample(points, size * 1.1f)) {
                    canvas.drawCircle(pt.x, pt.y, size * (0.5f + rng.nextFloat() * 0.6f), p)
                    repeat(5) {
                        canvas.drawCircle(
                            pt.x + (rng.nextFloat() - 0.5f) * size * 1.4f,
                            pt.y + (rng.nextFloat() - 0.5f) * size * 1.4f,
                            size * rng.nextFloat() * 0.28f,
                            p
                        )
                    }
                }
            }
            PenKind.PIXEL, PenKind.MOSAIC -> {
                val cell = if (pen.kind == PenKind.PIXEL) (size * 0.7f).coerceAtLeast(4f) else (size * 1.1f).coerceAtLeast(6f)
                val p = fillPaint(color, a)
                for (pt in sample(points, cell)) {
                    val x = (pt.x / cell).toInt() * cell
                    val y = (pt.y / cell).toInt() * cell
                    canvas.drawRect(x, y, x + cell - 1, y + cell - 1, p)
                }
            }
            PenKind.RIBBON -> {
                val p = fillPaint(color, (a * 0.7f).toInt())
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + Math.PI / 2).toFloat() * size * 0.7f
                        val oy = sin(ang + Math.PI / 2).toFloat() * size * 0.7f
                        canvas.drawOval(RectF(pt.x - ox, pt.y - oy, pt.x + ox, pt.y + oy), p)
                    }
                    prev = pt
                }
            }
            PenKind.WAVE -> {
                val p = strokePaint(color, a, size * 0.7f, Paint.Cap.ROUND)
                val path = Path()
                var dist = 0f
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last == null) path.moveTo(pt.x, pt.y) else {
                        val d = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        dist += d
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val amp = size * 0.9f
                        val ox = cos(ang + Math.PI / 2).toFloat() * sin(dist / size) * amp
                        val oy = sin(ang + Math.PI / 2).toFloat() * sin(dist / size) * amp
                        path.lineTo(pt.x + ox, pt.y + oy)
                    }
                    prev = pt
                }
                canvas.drawPath(path, p)
            }
            PenKind.LIGHTNING -> {
                val p = strokePaint(color, a, size * 0.45f, Paint.Cap.SQUARE)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val jx = (rng.nextFloat() - 0.5f) * size * 1.6f
                        val jy = (rng.nextFloat() - 0.5f) * size * 1.6f
                        canvas.drawLine(last.x, last.y, pt.x + jx, pt.y + jy, p)
                    }
                    prev = pt
                }
            }
        }
    }

    private fun strokePaint(color: Int, alpha: Int, width: Float, cap: Paint.Cap) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
        style = Paint.Style.STROKE
        strokeWidth = width.coerceAtLeast(0.8f)
        strokeCap = cap
        strokeJoin = Paint.Join.ROUND
    }

    private fun fillPaint(color: Int, alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
        style = Paint.Style.FILL
    }

    private fun smoothPath(points: List<StrokePoint>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points[0].x, points[0].y)
        if (points.size == 1) {
            path.lineTo(points[0].x + 0.15f, points[0].y)
            return path
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            path.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
        }
        path.lineTo(points.last().x, points.last().y)
        return path
    }

    private fun jitterPath(points: List<StrokePoint>, amp: Float, rng: Random): Path {
        val j = points.map {
            StrokePoint(it.x + (rng.nextFloat() - 0.5f) * amp, it.y + (rng.nextFloat() - 0.5f) * amp, it.t, it.pressure)
        }
        return smoothPath(j)
    }

    private fun sample(points: List<StrokePoint>, step: Float): List<StrokePoint> {
        if (points.isEmpty()) return emptyList()
        val out = ArrayList<StrokePoint>()
        var last = points[0]
        out.add(last)
        val s = step.coerceAtLeast(2f)
        for (pt in points) {
            if (hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()) >= s) {
                out.add(pt)
                last = pt
            }
        }
        if (out.last() !== points.last()) out.add(points.last())
        return out
    }

    private fun pathLength(points: List<StrokePoint>): Float {
        var n = 0f
        for (i in 1 until points.size) {
            n += hypot((points[i].x - points[i - 1].x).toDouble(), (points[i].y - points[i - 1].y).toDouble()).toFloat()
        }
        return n
    }

    private fun drawStar(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        for (i in 0 until 10) {
            val ang = Math.toRadians(-90.0 + i * 36.0)
            val rad = if (i % 2 == 0) r else r * 0.4f
            val px = x + cos(ang).toFloat() * rad
            val py = y + sin(ang).toFloat() * rad
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawHeart(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        path.moveTo(x, y + r * 0.35f)
        path.cubicTo(x - r * 1.2f, y - r * 0.35f, x - r * 0.5f, y - r * 1.1f, x, y - r * 0.35f)
        path.cubicTo(x + r * 0.5f, y - r * 1.1f, x + r * 1.2f, y - r * 0.35f, x, y + r * 0.35f)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawFlower(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        for (i in 0 until 5) {
            val ang = i * Math.PI * 2 / 5
            canvas.drawCircle(x + cos(ang).toFloat() * r * 0.45f, y + sin(ang).toFloat() * r * 0.45f, r * 0.38f, paint)
        }
        canvas.drawCircle(x, y, r * 0.28f, paint)
    }

    private fun drawLeaf(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        path.moveTo(x, y - r)
        path.quadTo(x + r, y, x, y + r)
        path.quadTo(x - r, y, x, y - r)
        path.close()
        canvas.drawPath(path, paint)
        val vein = Paint(paint)
        vein.style = Paint.Style.STROKE
        vein.strokeWidth = 1.5f
        vein.alpha = (paint.alpha * 0.7f).toInt()
        canvas.drawLine(x, y - r * 0.7f, x, y + r * 0.7f, vein)
    }
}

data class StrokePoint(
    val x: Float,
    val y: Float,
    val t: Long,
    val pressure: Float = 1f
)

data class DesignStroke(
    val points: MutableList<StrokePoint>,
    val penId: String,
    val color: Int,
    val size: Float,
    val alpha: Int,
    val seed: Int,
    val startTime: Long,
    /** ضربه‌های یک لمس (مثلاً اصل + آینه‌ها در حالت تقارن) شمارهٔ گروه یکسان دارند. */
    val group: Int = 0
) {
    val endTime: Long get() = points.lastOrNull()?.t ?: startTime
}
