package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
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
import kotlin.math.sin
import kotlin.random.Random

/** تبدیل عدد به رقم فارسی برای نمایش تعداد قلم‌ها و پس‌زمینه‌ها. */
internal fun faCount(n: Int): String {
    if (AppLang.isEnglish) return n.toString()
    val fa = "۰۱۲۳۴۵۶۷۸۹"
    return n.toString().map { if (it in '0'..'9') fa[it - '0'] else it }.joinToString("")
}

/**
 * ۱۵ قلم حرفه‌ای با ظاهر مواد واقعی؛ هر کدام در دو نسخه:
 *  - ثابت با شناسهٔ pro_xxx
 *  - متحرک با شناسهٔ anim_pro_xxx
 * حرکت فقط از زمان [FreeDesignPens.animSeconds] می‌آید و تصادفی‌ها با هش پایدارند.
 */
object FreeDesignPensPro {

    val kinds: Set<PenKind> = setOf(
        PenKind.PRO_WET_INK, PenKind.PRO_GOUACHE, PenKind.PRO_PASTEL, PenKind.PRO_METAL_FOIL,
        PenKind.PRO_LIGHT_PAINT, PenKind.PRO_WOOD_BURN, PenKind.PRO_FROST_ETCH,
        PenKind.PRO_SATIN_STITCH, PenKind.PRO_GAS_NEON, PenKind.PRO_SEQUIN, PenKind.PRO_DEWDROP,
        PenKind.PRO_LASER_ETCH, PenKind.PRO_INK_BLEED, PenKind.PRO_SAND_ART, PenKind.PRO_FIBER_OPTIC
    )

    private class Spec(val key: String, val title: String, val kind: PenKind, val color: Long)

    private val specs = listOf(
        Spec("wet_ink", AppLang.t("مرکب مرطوب", "Wet ink"), PenKind.PRO_WET_INK, 0xFF1A237E),
        Spec("gouache", AppLang.t("گواش مات", "Matte gouache"), PenKind.PRO_GOUACHE, 0xFFD84315),
        Spec("pastel", AppLang.t("پاستل روغنی", "Oil pastel"), PenKind.PRO_PASTEL, 0xFF7E57C2),
        Spec("metal_foil", AppLang.t("ورق فلزی", "Metal foil"), PenKind.PRO_METAL_FOIL, 0xFFFFB300),
        Spec("light_paint", AppLang.t("نورنگاری", "Holography"), PenKind.PRO_LIGHT_PAINT, 0xFF40C4FF),
        Spec("wood_burn", AppLang.t("چوب‌سوز", "Pyrography"), PenKind.PRO_WOOD_BURN, 0xFF8D6E63),
        Spec("frost_etch", AppLang.t("یخ‌زدگی شیشه", "Frosted glass"), PenKind.PRO_FROST_ETCH, 0xFFB3E5FC),
        Spec("satin_stitch", AppLang.t("گلدوزی ساتن", "Satin embroidery"), PenKind.PRO_SATIN_STITCH, 0xFFC2185B),
        Spec("gas_neon", AppLang.t("لولهٔ گاز نئون", "Neon gas tube"), PenKind.PRO_GAS_NEON, 0xFFFF4081),
        Spec("sequin", AppLang.t("پولک", "Sequin"), PenKind.PRO_SEQUIN, 0xFF00BFA5),
        Spec("dewdrop", AppLang.t("شبنم", "Dew"), PenKind.PRO_DEWDROP, 0xFF80DEEA),
        Spec("laser_etch", AppLang.t("حکاکی لیزری", "Laser engraving"), PenKind.PRO_LASER_ETCH, 0xFFFF1744),
        Spec("ink_bleed", AppLang.t("جوهر نفوذی", "Penetrating ink"), PenKind.PRO_INK_BLEED, 0xFF283593),
        Spec("sand_art", AppLang.t("شن‌نگاری", "Sand art"), PenKind.PRO_SAND_ART, 0xFFFFA726),
        Spec("fiber_optic", AppLang.t("فیبر نوری", "Optical fiber"), PenKind.PRO_FIBER_OPTIC, 0xFF69F0AE)
    )

    /** مدخل‌های کاتالوگ: ۱۵ قلم ثابت + ۱۵ قلم متحرک. */
    val pens: List<DesignPen> = specs.flatMap {
        listOf(
            DesignPen("pro_${it.key}", it.title, it.kind, it.color.toInt()),
            DesignPen("anim_pro_${it.key}", AppLang.t("متحرک: ${it.title}", "Animated: ${it.title}"), it.kind, it.color.toInt())
        )
    }

    fun stampStep(kind: PenKind, size: Float): Float = if (kind in kinds) size * 1.2f else 0f

    // ---------------------------------------------------------------- ابزارها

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

    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun fill(color: Int, alpha: Int): Paint = FreeDesignPens.fillPaint(color, alpha.coerceIn(0, 255))
    private fun stroke(color: Int, alpha: Int, width: Float, cap: Paint.Cap = Paint.Cap.ROUND): Paint =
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

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, a: Int) {
        if (r <= 0.5f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(x, y, r, intArrayOf(withA(color, a), withA(color, 0)), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, p)
    }

    private fun offsetPath(fr: List<Fr>, off: Float): Path {
        val path = Path()
        for ((i, f) in fr.withIndex()) {
            val x = f.x - sin(f.ang) * off
            val y = f.y + cos(f.ang) * off
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        return path
    }

    private fun blurred(p: Paint, r: Float): Paint {
        p.maskFilter = BlurMaskFilter(r.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        return p
    }

    // ---------------------------------------------------------------- رسم

    fun draw(canvas: Canvas, pts: List<StrokePoint>, kind: PenKind, color: Int, size: Float, a: Int, @Suppress("UNUSED_PARAMETER") rng: Random) {
        if (pts.isEmpty()) return
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        val twoPi = 2f * PI.toFloat()
        val path = FreeDesignPens.smoothPath(pts)
        val total = pathLen(pts)

        when (kind) {

            // ۱) مرکب مرطوب: مرکب براق با جلای متحرک
            PenKind.PRO_WET_INK -> {
                canvas.save()
                canvas.translate(size * 0.1f, size * 0.16f)
                canvas.drawPath(path, blurred(stroke(Color.BLACK, (a * 0.25f).toInt(), size * 1.2f), size * 0.4f))
                canvas.restore()
                canvas.drawPath(path, stroke(shade(color, 0.55f), a, size * 1.05f))
                canvas.drawPath(path, stroke(color, a, size * 0.85f))
                canvas.drawPath(path, stroke(shade(color, 1.35f, 0.8f), (a * 0.6f).toInt(), size * 0.35f))
                canvas.save()
                canvas.translate(-size * 0.18f, -size * 0.22f)
                val hi = stroke(Color.WHITE, (a * 0.55f).toInt(), size * 0.16f)
                canvas.drawPath(path, hi)
                if (live) {
                    val g = stroke(Color.WHITE, (a * 0.9f).toInt(), size * 0.24f)
                    g.pathEffect = DashPathEffect(floatArrayOf(size * 0.9f, size * 6f), -t * size * 7f)
                    canvas.drawPath(path, g)
                }
                canvas.restore()
                canvas.drawCircle(pts[0].x, pts[0].y, size * 0.52f, fill(color, a))
            }

            // ۲) گواش مات: رنگ کدر با رد موی قلم
            PenKind.PRO_GOUACHE -> {
                canvas.drawPath(path, stroke(color, a, size * 1.25f, Paint.Cap.ROUND))
                val fr = frames(pts, capSp(pts, size * 0.5f, 300))
                if (fr.size >= 2) {
                    for (k in -2..2) {
                        val bright = 0.86f + 0.3f * hr(k + 9, 1) + (if (live) 0.1f * sin(t * 3f + k) else 0f)
                        canvas.drawPath(
                            offsetPath(fr, k * size * 0.22f),
                            stroke(shade(color, bright, 0.95f), (a * 0.55f).toInt(), size * 0.16f)
                        )
                    }
                }
                canvas.drawPath(path, stroke(shade(color, 0.7f), (a * 0.25f).toInt(), size * 1.3f, Paint.Cap.ROUND).also {
                    it.style = Paint.Style.STROKE
                })
            }

            // ۳) پاستل روغنی: دانه‌های درشت روی کاغذ
            PenKind.PRO_PASTEL -> {
                canvas.drawPath(path, stroke(color, (a * 0.55f).toInt(), size * 1.45f))
                val fr = frames(pts, capSp(pts, size * 0.35f, 420))
                for ((i, f) in fr.withIndex()) {
                    for (k in 0 until 5) {
                        val off = (hr(i, k) - 0.5f) * size * 1.5f
                        val x = f.x - sin(f.ang) * off
                        val y = f.y + cos(f.ang) * off + (hr(i, k + 20) - 0.5f) * size * 0.3f
                        val light = hr(i, k + 40) > 0.5f
                        val tw = if (live) 0.55f + 0.45f * sin(t * 4f + hr(i, k + 60) * 6.28f) else 1f
                        canvas.drawCircle(
                            x, y, size * (0.05f + 0.08f * hr(i, k + 80)),
                            fill(if (light) shade(color, 1.35f, 0.7f) else shade(color, 0.6f), (a * 0.55f * tw).toInt())
                        )
                    }
                }
            }

            // ۴) ورق فلزی: درخشش فلزی که روی خط می‌لغزد
            PenKind.PRO_METAL_FOIL -> {
                val fr = frames(pts, capSp(pts, size * 0.28f, 420))
                canvas.drawPath(path, stroke(shade(color, 0.35f), a, size * 1.38f))
                if (fr.size < 2) {
                    canvas.drawCircle(pts[0].x, pts[0].y, size * 0.6f, fill(color, a))
                } else {
                    val ph = if (live) t * 2.4f else 0f
                    val dark = shade(color, 0.55f)
                    val light = shade(color, 1.4f, 0.4f)
                    for (i in 1 until fr.size) {
                        val lum = 0.5f + 0.5f * sin(fr[i].dist / size * 0.7f + ph)
                        val lum2 = lum * lum
                        val c = Color.rgb(
                            (Color.red(dark) + (Color.red(light) - Color.red(dark)) * lum2).toInt().coerceIn(0, 255),
                            (Color.green(dark) + (Color.green(light) - Color.green(dark)) * lum2).toInt().coerceIn(0, 255),
                            (Color.blue(dark) + (Color.blue(light) - Color.blue(dark)) * lum2).toInt().coerceIn(0, 255)
                        )
                        canvas.drawLine(fr[i - 1].x, fr[i - 1].y, fr[i].x, fr[i].y, stroke(c, a, size * 1.15f, Paint.Cap.BUTT))
                    }
                    canvas.drawPath(path, stroke(Color.WHITE, (a * 0.35f).toInt(), size * 0.12f))
                }
            }

            // ۵) نورنگاری: ردّ نور با نوردهی طولانی
            PenKind.PRO_LIGHT_PAINT -> {
                val pulse = if (live) 1f + 0.12f * sin(t * 4f) else 1f
                canvas.drawPath(path, blurred(stroke(color, (a * 0.4f).toInt(), size * 2.8f * pulse), size * 1.2f))
                canvas.drawPath(path, blurred(stroke(hueShift(color, 25f), (a * 0.65f).toInt(), size * 1.3f), size * 0.5f))
                canvas.drawPath(path, stroke(Color.WHITE, a, size * 0.34f))
                val fr = frames(pts, capSp(pts, size * 1.6f, 120))
                for ((i, f) in fr.withIndex()) {
                    val off = (hr(i, 1) - 0.5f) * size * 1.8f
                    glow(canvas, f.x - sin(f.ang) * off, f.y + cos(f.ang) * off, size * 0.5f, Color.WHITE, (a * 0.5f).toInt())
                }
                if (live && total > 1f) {
                    val d = (t * size * 9f) % total
                    val hf = frames(pts, 1f).let { l -> l.minByOrNull { abs(it.dist - d) } }
                    if (hf != null) glow(canvas, hf.x, hf.y, size * 2.2f, Color.WHITE, a)
                }
            }

            // ۶) چوب‌سوز: خط سوخته با لبهٔ اخگر
            PenKind.PRO_WOOD_BURN -> {
                val burnt = shade(color, 0.3f, 0.9f)
                canvas.drawPath(path, blurred(stroke(burnt, (a * 0.8f).toInt(), size * 1.2f), size * 0.25f))
                canvas.drawPath(path, stroke(shade(color, 0.16f), a, size * 0.5f))
                val ember = 0.3f + (if (live) 0.35f * (0.5f + 0.5f * sin(t * 3.2f)) else 0.2f)
                canvas.drawPath(path, blurred(stroke(0xFFFF6D00.toInt(), (a * ember).toInt(), size * 0.32f), size * 0.35f))
                val fr = frames(pts, capSp(pts, size * 0.8f, 200))
                for ((i, f) in fr.withIndex()) {
                    canvas.drawCircle(f.x + (hr(i, 1) - 0.5f) * size, f.y + (hr(i, 2) - 0.5f) * size, size * 0.06f, fill(shade(color, 0.12f), (a * 0.7f).toInt()))
                    if (live && hr(i, 3) > 0.7f) {
                        val ph = (t * (0.4f + hr(i, 4)) + hr(i, 5)) % 1f
                        canvas.drawCircle(f.x, f.y - ph * size * 3f, size * 0.07f * (1f - ph), fill(0xFFFFAB40.toInt(), (a * (1f - ph)).toInt()))
                    }
                }
            }

            // ۷) یخ‌زدگی شیشه: بلورهای یخ روی شیشه
            PenKind.PRO_FROST_ETCH -> {
                val ice = shade(color, 1.1f, 0.4f)
                canvas.drawPath(path, blurred(stroke(ice, (a * 0.5f).toInt(), size * 1.2f), size * 0.25f))
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.85f).toInt(), size * 0.2f))
                val fr = frames(pts, capSp(pts, size * 0.9f, 200))
                for ((i, f) in fr.withIndex()) {
                    for (s in intArrayOf(-1, 1)) {
                        val ang = f.ang + s * (1.05f + (hr(i, 1) - 0.5f) * 0.4f)
                        val len = size * (0.55f + 0.5f * hr(i, 2 + (s + 1)))
                        val ex = f.x + cos(ang) * len
                        val ey = f.y + sin(ang) * len
                        val br = stroke(Color.WHITE, (a * 0.8f).toInt(), max(1f, size * 0.06f))
                        canvas.drawLine(f.x, f.y, ex, ey, br)
                        val mx = (f.x + ex) / 2f
                        val my = (f.y + ey) / 2f
                        canvas.drawLine(mx, my, mx + cos(ang + 0.8f) * len * 0.4f, my + sin(ang + 0.8f) * len * 0.4f, br)
                        canvas.drawLine(mx, my, mx + cos(ang - 0.8f) * len * 0.4f, my + sin(ang - 0.8f) * len * 0.4f, br)
                    }
                    if (live) {
                        val tw = 0.5f + 0.5f * sin(t * 3f + i * 1.7f)
                        if (tw > 0.8f) {
                            val s = size * 0.4f * tw
                            val gp = stroke(Color.WHITE, a, max(1f, size * 0.05f))
                            canvas.drawLine(f.x - s, f.y, f.x + s, f.y, gp)
                            canvas.drawLine(f.x, f.y - s, f.x, f.y + s, gp)
                        }
                    }
                }
            }

            // ۸) گلدوزی ساتن: بخیه‌های موازی با جلای نخ
            PenKind.PRO_SATIN_STITCH -> {
                val w = size * 0.7f
                val fr = frames(pts, capSp(pts, size * 0.22f, 520))
                canvas.drawPath(path, stroke(shade(color, 0.45f), (a * 0.8f).toInt(), size * 1.55f, Paint.Cap.ROUND))
                for ((i, f) in fr.withIndex()) {
                    val sheen = 1f + 0.35f * sin(f.dist / size * 0.5f - (if (live) t * 3f else 0f))
                    val c = shade(color, (0.82f + 0.18f * hr(i, 1)) * sheen, 1f)
                    val ang = f.ang + 1.57f + 0.35f
                    val dx = cos(ang) * w
                    val dy = sin(ang) * w
                    canvas.drawLine(f.x - dx, f.y - dy, f.x + dx, f.y + dy, stroke(c, a, max(1.2f, size * 0.22f)))
                }
                canvas.drawPath(offsetPath(fr, w), stroke(shade(color, 0.6f), a, size * 0.1f))
                canvas.drawPath(offsetPath(fr, -w), stroke(shade(color, 0.6f), a, size * 0.1f))
            }

            // ۹) لولهٔ گاز نئون: لولهٔ شیشه‌ای با گاز درخشان
            PenKind.PRO_GAS_NEON -> {
                val flick = if (live) 0.85f + 0.15f * sin(t * 23f) * sin(t * 7f) else 1f
                canvas.drawPath(path, blurred(stroke(color, (a * 0.5f * flick).toInt(), size * 2.8f), size * 1.2f))
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.3f).toInt(), size * 1.15f))
                canvas.drawPath(path, stroke(color, (a * flick).toInt(), size * 0.75f))
                canvas.drawPath(path, stroke(Color.WHITE, (a * flick).toInt(), size * 0.25f))
                val fr = frames(pts, capSp(pts, size * 8f, 40))
                for (f in fr) {
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    canvas.drawLine(f.x - nx * size * 0.75f, f.y - ny * size * 0.75f, f.x + nx * size * 0.75f, f.y + ny * size * 0.75f,
                        stroke(0xFF607D8B.toInt(), a, max(1.5f, size * 0.22f), Paint.Cap.BUTT))
                }
                for (p in listOf(pts.first(), pts.last())) canvas.drawCircle(p.x, p.y, size * 0.55f, fill(0xFF455A64.toInt(), a))
            }

            // ۱۰) پولک: پولک‌هایی که می‌چرخند و برق می‌زنند
            PenKind.PRO_SEQUIN -> {
                val fr = frames(pts, capSp(pts, size * 0.55f, 320))
                for ((i, f) in fr.withIndex()) {
                    val flip = hr(i, 1) * twoPi + (if (live) t * (1.6f + 1.6f * hr(i, 2)) else 0f)
                    val cs = cos(flip)
                    val wd = size * 0.55f * (0.18f + 0.82f * abs(cs))
                    val r = size * 0.55f
                    val front = cs >= 0f
                    val base = if (front) color else hueShift(shade(color, 0.85f), 40f)
                    val rect = RectF(f.x - wd, f.y - r, f.x + wd, f.y + r)
                    canvas.save()
                    canvas.rotate(Math.toDegrees(f.ang.toDouble()).toFloat() + 90f, f.x, f.y)
                    canvas.drawOval(rect, fill(shade(base, 0.45f + 0.55f * abs(cs)), a))
                    canvas.drawOval(rect, stroke(shade(base, 0.5f), (a * 0.8f).toInt(), max(1f, size * 0.05f)))
                    if (abs(cs) > 0.85f) canvas.drawOval(RectF(f.x - wd * 0.5f, f.y - r * 0.7f, f.x, f.y - r * 0.2f), fill(Color.WHITE, (a * 0.7f).toInt()))
                    canvas.restore()
                }
            }

            // ۱۱) شبنم: قطره‌های آب با شکست نور
            PenKind.PRO_DEWDROP -> {
                canvas.drawPath(path, blurred(stroke(color, (a * 0.2f).toInt(), size * 0.8f), size * 0.4f))
                val fr = frames(pts, capSp(pts, size * 1.2f, 160))
                for ((i, f) in fr.withIndex()) {
                    val r = size * (0.3f + 0.3f * hr(i, 1))
                    val slide = if (live) ((t * 0.25f * (0.5f + hr(i, 2)) + hr(i, 3)) % 1f) * size * 0.6f else 0f
                    val cx = f.x + (hr(i, 4) - 0.5f) * size * 0.7f
                    val cy = f.y + (hr(i, 5) - 0.5f) * size * 0.7f + slide
                    val p = Paint(Paint.ANTI_ALIAS_FLAG)
                    p.shader = RadialGradient(cx, cy, r * 1.1f,
                        intArrayOf(withA(color, (a * 0.12f).toInt()), withA(shade(color, 0.9f), (a * 0.5f).toInt()), withA(shade(color, 0.4f), (a * 0.9f).toInt())),
                        floatArrayOf(0f, 0.75f, 1f), Shader.TileMode.CLAMP)
                    canvas.drawOval(RectF(cx - r, cy - r * 1.15f, cx + r, cy + r * 1.15f), p)
                    val glint = if (live) 0.6f + 0.4f * sin(t * 3f + i) else 1f
                    canvas.drawCircle(cx - r * 0.35f, cy - r * 0.4f, r * 0.24f, fill(Color.WHITE, (a * 0.9f * glint).toInt()))
                    canvas.drawCircle(cx + r * 0.3f, cy + r * 0.5f, r * 0.12f, fill(Color.WHITE, (a * 0.45f).toInt()))
                }
            }

            // ۱۲) حکاکی لیزری: شیار سوخته با نقطهٔ داغ لیزر
            PenKind.PRO_LASER_ETCH -> {
                canvas.drawPath(path, stroke(shade(color, 0.25f), (a * 0.7f).toInt(), size * 0.4f))
                canvas.drawPath(path, stroke(color, a, size * 0.14f))
                val hf = if (live && total > 1f) {
                    val d = (t * size * 10f) % total
                    frames(pts, 1f).minByOrNull { abs(it.dist - d) }
                } else null
                val hx = hf?.x ?: pts.last().x
                val hy = hf?.y ?: pts.last().y
                glow(canvas, hx, hy, size * 1.8f, color, (a * 0.8f).toInt())
                canvas.drawCircle(hx, hy, size * 0.28f, fill(Color.WHITE, a))
                for (k in 0 until 6) {
                    val ang = k * twoPi / 6f + (if (live) t * 5f else 0f)
                    val l = size * (0.5f + 0.4f * hr(k, 9))
                    canvas.drawLine(hx, hy, hx + cos(ang) * l, hy + sin(ang) * l, stroke(Color.WHITE, (a * 0.8f).toInt(), max(1f, size * 0.05f)))
                }
            }

            // ۱۳) جوهر نفوذی: جوهر روی کاغذ مرطوب با لبهٔ پخش‌شونده
            PenKind.PRO_INK_BLEED -> {
                val br = if (live) 1f + 0.08f * sin(t * 1.4f) else 1f
                canvas.drawPath(path, blurred(stroke(color, (a * 0.12f).toInt(), size * 2.4f * br), size * 0.95f))
                canvas.drawPath(path, blurred(stroke(color, (a * 0.22f).toInt(), size * 1.7f * br), size * 0.55f))
                canvas.drawPath(path, blurred(stroke(color, (a * 0.9f).toInt(), size * 0.8f), size * 0.15f))
                val fr = frames(pts, capSp(pts, size * 0.7f, 160))
                for ((i, f) in fr.withIndex()) {
                    val ang = hr(i, 1) * twoPi
                    val d = size * (0.8f + 0.6f * hr(i, 2)) * br
                    canvas.drawCircle(f.x + cos(ang) * d, f.y + sin(ang) * d, size * (0.08f + 0.12f * hr(i, 3)), fill(color, (a * 0.25f).toInt()))
                }
            }

            // ۱۴) شن‌نگاری: دانه‌های شن رنگی
            PenKind.PRO_SAND_ART -> {
                val fr = frames(pts, capSp(pts, size * 0.2f, 420))
                for ((i, f) in fr.withIndex()) {
                    val bandHue = ((f.dist / size) * 3f) % 60f
                    for (k in 0 until 4) {
                        val off = (hr(i, k) - 0.5f) * size * 1.3f
                        val drift = if (live) sin(t * 1.5f + hr(i, k + 10) * 6.28f) * size * 0.06f else 0f
                        val x = f.x - sin(f.ang) * off + drift
                        val y = f.y + cos(f.ang) * off
                        val c = shade(hueShift(color, bandHue), 0.7f + 0.5f * hr(i, k + 30), 0.9f)
                        canvas.drawCircle(x, y, size * (0.05f + 0.07f * hr(i, k + 50)), fill(c, a))
                        if (live && hr(i, k + 70) > 0.93f && sin(t * 4f + i) > 0.7f) {
                            canvas.drawCircle(x, y, size * 0.09f, fill(Color.WHITE, (a * 0.9f).toInt()))
                        }
                    }
                }
            }

            // ۱۵) فیبر نوری: رشته‌های نازک با نور روان
            PenKind.PRO_FIBER_OPTIC -> {
                val fr = frames(pts, capSp(pts, size * 0.35f, 360))
                if (fr.size < 2) {
                    glow(canvas, pts[0].x, pts[0].y, size, color, a)
                } else {
                    val tipBurst = size * 3.5f
                    for (k in 0 until 5) {
                        val path2 = Path()
                        for ((i, f) in fr.withIndex()) {
                            val off = (k - 2) * size * 0.28f * (1f + 0.4f * sin(f.dist / size * 0.4f + k))
                            val x = f.x - sin(f.ang) * off
                            val y = f.y + cos(f.ang) * off
                            if (i == 0) path2.moveTo(x, y) else path2.lineTo(x, y)
                        }
                        val c = hueShift(color, k * 28f)
                        canvas.drawPath(path2, stroke(c, (a * 0.75f).toInt(), max(1f, size * 0.1f)))
                        for (f in fr) {
                            val frac = ((f.dist - (if (live) t * size * 6f else 0f)) / tipBurst + k * 0.2f).let { it - kotlin.math.floor(it) }
                            if (frac < 0.1f) {
                                val off = (k - 2) * size * 0.28f * (1f + 0.4f * sin(f.dist / size * 0.4f + k))
                                glow(canvas, f.x - sin(f.ang) * off, f.y + cos(f.ang) * off, size * 0.55f, Color.WHITE, a)
                            }
                        }
                        val lf = fr.last()
                        val lo = (k - 2) * size * 0.28f
                        val tx = lf.x - sin(lf.ang) * lo
                        val ty = lf.y + cos(lf.ang) * lo
                        val pulse = if (live) 0.6f + 0.4f * sin(t * 4f + k) else 1f
                        glow(canvas, tx, ty, size * 0.8f, c, (a * pulse).toInt())
                        canvas.drawCircle(tx, ty, size * 0.1f, fill(Color.WHITE, a))
                    }
                }
            }

            else -> canvas.drawPath(path, stroke(color, a, size))
        }
    }
}
