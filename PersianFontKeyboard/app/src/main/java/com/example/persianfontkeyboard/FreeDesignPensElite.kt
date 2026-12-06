package com.example.persianfontkeyboard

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
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * ده قلم حرفه‌ای و واقع‌نمای تازهٔ طراحی آزاد (نسل Elite).
 *
 * هر قلم در دو نسخه به کاتالوگ اضافه می‌شود:
 *  - نسخهٔ ثابت با شناسهٔ elite_*        (در دستهٔ «قلم ثابت»)
 *  - نسخهٔ متحرک با شناسهٔ anim_elite_*  (در دستهٔ «قلم متحرک»)
 *
 * قلم‌ها: رنگ روغن ضخیم (امپاستو)، شیشهٔ رنگی (ویترای)، کاغذ پاره، پَر،
 * ریسهٔ لامپ، رگهٔ مرمر، کاموای بافتنی، نقشهٔ فنی، موم داغ و اسپری گرافیتی.
 *
 * به‌جای Random از تابع هش بر اساس شمارهٔ نمونه استفاده شده تا هنگام حرکت،
 * شکل‌ها نلرزند؛ فقط زمان ([FreeDesignPens.animSeconds]) آن‌ها را زنده می‌کند.
 */
object FreeDesignPensElite {

    class Spec(val key: String, val title: String, val kind: PenKind, val color: Long)

    val specs: List<Spec> = listOf(
        Spec("impasto", AppLang.t("رنگ روغن ضخیم", "Thick oil paint"), PenKind.ELITE_IMPASTO, 0xFFD84315),
        Spec("stained_glass", AppLang.t("شیشهٔ رنگی ویترای", "Stained glass"), PenKind.ELITE_STAINED_GLASS, 0xFF1E88E5),
        Spec("torn_paper", AppLang.t("کاغذ پاره", "Torn paper"), PenKind.ELITE_TORN_PAPER, 0xFFF3E5C8),
        Spec("feather_quill", AppLang.t("پَر طبیعی", "Natural feather"), PenKind.ELITE_FEATHER_QUILL, 0xFF8E6BBF),
        Spec("bulb_string", AppLang.t("ریسهٔ لامپ", "Light bulb string"), PenKind.ELITE_BULB_STRING, 0xFFFFC107),
        Spec("marble_vein", AppLang.t("رگهٔ مرمر", "Marble vein"), PenKind.ELITE_MARBLE_VEIN, 0xFF455A64),
        Spec("knit_yarn", AppLang.t("کاموای بافتنی", "Knitting yarn"), PenKind.ELITE_KNIT_YARN, 0xFFE57373),
        Spec("blueprint", AppLang.t("نقشهٔ فنی", "Technical drawing"), PenKind.ELITE_BLUEPRINT, 0xFF4FC3F7),
        Spec("wax_drip", AppLang.t("موم داغ", "Hot wax"), PenKind.ELITE_WAX_DRIP, 0xFFC62828),
        Spec("graffiti_drip", AppLang.t("اسپری گرافیتی", "Graffiti spray"), PenKind.ELITE_GRAFFITI_DRIP, 0xFFFF1744)
    )

    val kinds: Set<PenKind> = specs.map { it.kind }.toSet()

    /** مدخل‌های کاتالوگ: ۱۰ قلم ثابت + ۱۰ قلم متحرک. */
    val pens: List<DesignPen> = specs.flatMap {
        listOf(
            DesignPen("elite_${it.key}", it.title, it.kind, it.color.toInt()),
            DesignPen("anim_elite_${it.key}", AppLang.t("متحرک: ${it.title}", "Animated: ${it.title}"), it.kind, it.color.toInt())
        )
    }

    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.ELITE_BULB_STRING -> size * 3.0f
        PenKind.ELITE_IMPASTO, PenKind.ELITE_STAINED_GLASS, PenKind.ELITE_TORN_PAPER,
        PenKind.ELITE_FEATHER_QUILL, PenKind.ELITE_MARBLE_VEIN, PenKind.ELITE_KNIT_YARN,
        PenKind.ELITE_BLUEPRINT, PenKind.ELITE_WAX_DRIP,
        PenKind.ELITE_GRAFFITI_DRIP -> size * 1.2f
        else -> FreeDesignPensNature2D.stampStep(kind, size)
    }

    // ---------------------------------------------------------------- ابزارهای مشترک

    private class Fr(val x: Float, val y: Float, val ang: Float, val dist: Float)

    private fun pathLen(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return total
    }

    /** گام را طوری بزرگ می‌کند که تعداد عناصر از [maxCount] بیشتر نشود. */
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

    /** ترکیب خطی دو رنگ (f=0 → c1 ، f=1 → c2). */
    private fun mix(c1: Int, c2: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, a: Int) {
        if (r <= 0.5f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x, y, r, intArrayOf(withA(color, a), withA(color, 0)), null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, r, p)
    }

    private fun quad(
        x0: Float, y0: Float, x1: Float, y1: Float,
        x2: Float, y2: Float, x3: Float, y3: Float
    ): Path {
        val p = Path()
        p.moveTo(x0, y0)
        p.lineTo(x1, y1)
        p.lineTo(x2, y2)
        p.lineTo(x3, y3)
        p.close()
        return p
    }

    private fun tri(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float): Path {
        val p = Path()
        p.moveTo(x0, y0)
        p.lineTo(x1, y1)
        p.lineTo(x2, y2)
        p.close()
        return p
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
        val pi = PI.toFloat()
        val twoPi = 2f * pi

        fun dot() {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.55f, fill(color, a))
        }

        when (kind) {

            // ۱) رنگ روغن ضخیم (امپاستو): برجستگی موهای قلم‌مو با نور و سایه
            PenKind.ELITE_IMPASTO -> {
                val fr = frames(pts, capSp(pts, size * 0.4f, 300))
                if (fr.size < 2) {
                    dot()
                } else {
                    val w = size * 1.7f
                    val total = max(1f, pathLen(pts))
                    val body = FreeDesignPens.smoothPath(pts)
                    // سایهٔ زیر رنگ ضخیم روی بوم
                    canvas.save()
                    canvas.translate(size * 0.1f, size * 0.16f)
                    canvas.drawPath(body, stroke(Color.BLACK, (a * 0.2f).toInt(), w * 1.05f, Paint.Cap.ROUND))
                    canvas.restore()
                    canvas.drawPath(body, stroke(shade(color, 0.6f), a, w * 1.06f, Paint.Cap.ROUND))
                    val n = 7
                    for (k in 0 until n) {
                        val o = ((k + 0.5f) / n - 0.5f) * w
                        val path = Path()
                        for ((i, f) in fr.withIndex()) {
                            val nx = -sin(f.ang)
                            val ny = cos(f.ang)
                            val j = (hr(i / 3, k + 20) - 0.5f) * size * 0.14f
                            val x = f.x + nx * (o + j)
                            val y = f.y + ny * (o + j)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val tone = 0.78f + 0.5f * hr(k, 31)
                        canvas.drawPath(path, stroke(shade(color, tone, 0.95f), a, w / n * 1.3f, Paint.Cap.ROUND))
                        // لبهٔ تاریک پایین هر برجستگی
                        canvas.save()
                        canvas.translate(size * 0.04f, size * 0.06f)
                        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.16f).toInt(), max(1f, w / n * 0.35f), Paint.Cap.ROUND))
                        canvas.restore()
                        // براقی بالای هر برجستگی
                        canvas.save()
                        canvas.translate(-size * 0.05f, -size * 0.07f)
                        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.22f).toInt(), max(1f, w / n * 0.3f), Paint.Cap.ROUND))
                        canvas.restore()
                    }
                    // رنگ خیس: درخشش لغزان
                    val scan = if (live) (t * size * 5f) % total else -1f
                    for ((i, f) in fr.withIndex()) {
                        if (scan >= 0f) {
                            val near = max(0f, 1f - abs(f.dist - scan) / (size * 2.5f))
                            if (near > 0.05f) glow(canvas, f.x, f.y, size * 0.95f, Color.WHITE, (a * 0.38f * near).toInt())
                        } else if (i % 9 == 0) {
                            glow(canvas, f.x, f.y, size * 0.8f, Color.WHITE, (a * 0.16f).toInt())
                        }
                    }
                }
            }

            // ۲) شیشهٔ رنگی (ویترای): تکه‌های رنگی با قاب سربی و نور عبوری
            PenKind.ELITE_STAINED_GLASS -> {
                val fr = frames(pts, capSp(pts, size * 1.05f, 200))
                if (fr.size < 3) {
                    dot()
                } else {
                    val w = size * 0.95f
                    val lead = stroke(0xFF1A1620.toInt(), a, max(1.5f, size * 0.14f), Paint.Cap.ROUND)
                    lead.strokeJoin = Paint.Join.ROUND
                    val total = max(1f, pathLen(pts))
                    val scan = if (live) (t * size * 5f) % total else -1f
                    for (i in 0 until fr.size - 1) {
                        val f0 = fr[i]
                        val f1 = fr[i + 1]
                        val n0x = -sin(f0.ang)
                        val n0y = cos(f0.ang)
                        val n1x = -sin(f1.ang)
                        val n1y = cos(f1.ang)
                        val l0x = f0.x + n0x * w
                        val l0y = f0.y + n0y * w
                        val r0x = f0.x - n0x * w
                        val r0y = f0.y - n0y * w
                        val l1x = f1.x + n1x * w
                        val l1y = f1.y + n1y * w
                        val r1x = f1.x - n1x * w
                        val r1y = f1.y - n1y * w
                        val tw = if (live) 0.82f + 0.18f * sin(t * 2.3f + i * 0.9f) else 1f
                        val c1 = hueShift(color, hr(i, 1) * 150f - 40f)
                        val c2 = hueShift(color, hr(i, 2) * 150f + 30f)
                        canvas.drawPath(tri(l0x, l0y, r0x, r0y, l1x, l1y), fill(shade(c1, tw, 0.95f), a))
                        canvas.drawPath(tri(r0x, r0y, r1x, r1y, l1x, l1y), fill(shade(c2, tw * 0.92f, 0.95f), a))
                        // جلای مورب شیشه
                        canvas.drawLine(
                            l0x * 0.7f + r0x * 0.3f, l0y * 0.7f + r0y * 0.3f,
                            l1x * 0.45f + r1x * 0.55f, l1y * 0.45f + r1y * 0.55f,
                            stroke(Color.WHITE, (a * 0.28f).toInt(), max(1f, size * 0.08f), Paint.Cap.ROUND)
                        )
                        if (scan >= 0f) {
                            val near = max(0f, 1f - abs(f0.dist - scan) / (size * 2.2f))
                            if (near > 0.02f) {
                                canvas.drawPath(
                                    quad(l0x, l0y, l1x, l1y, r1x, r1y, r0x, r0y),
                                    fill(Color.WHITE, (a * 0.4f * near).toInt())
                                )
                            }
                        }
                        // قاب سربی هر تکه
                        canvas.drawPath(quad(l0x, l0y, l1x, l1y, r1x, r1y, r0x, r0y), lead)
                        canvas.drawLine(r0x, r0y, l1x, l1y, lead)
                    }
                    // لبهٔ بیرونی ضخیم‌تر
                    val railL = Path()
                    val railR = Path()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        if (i == 0) {
                            railL.moveTo(f.x + nx * w, f.y + ny * w)
                            railR.moveTo(f.x - nx * w, f.y - ny * w)
                        } else {
                            railL.lineTo(f.x + nx * w, f.y + ny * w)
                            railR.lineTo(f.x - nx * w, f.y - ny * w)
                        }
                    }
                    val rail = stroke(0xFF1A1620.toInt(), a, max(2f, size * 0.2f), Paint.Cap.ROUND)
                    canvas.drawPath(railL, rail)
                    canvas.drawPath(railR, rail)
                }
            }

            // ۳) کاغذ پاره: نوار کاغذ با لبهٔ پارهٔ الیافی و سایهٔ نرم
            PenKind.ELITE_TORN_PAPER -> {
                val fr = frames(pts, capSp(pts, size * 0.28f, 380))
                if (fr.size < 2) {
                    dot()
                } else {
                    val w = size * 1.05f
                    val n = fr.size
                    val lift = if (live) 0.5f + 0.5f * sin(t * 2.4f) else 0.35f
                    val left = FloatArray(n * 2)
                    val right = FloatArray(n * 2)
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val flut = if (live) sin(f.dist / (size * 3f) + t * 3f) * size * 0.1f else 0f
                        val jl = w * (0.78f + 0.42f * hr(i / 2, 50)) + flut
                        val jr = w * (0.78f + 0.42f * hr(i / 2, 51)) - flut
                        left[i * 2] = f.x + nx * jl
                        left[i * 2 + 1] = f.y + ny * jl
                        right[i * 2] = f.x - nx * jr
                        right[i * 2 + 1] = f.y - ny * jr
                    }
                    val paper = Path()
                    paper.moveTo(left[0], left[1])
                    for (i in 1 until n) paper.lineTo(left[i * 2], left[i * 2 + 1])
                    for (i in n - 1 downTo 0) paper.lineTo(right[i * 2], right[i * 2 + 1])
                    paper.close()
                    // سایه‌ها (هرچه کاغذ بالاتر بیاید سایه دورتر و محوتر)
                    canvas.save()
                    canvas.translate(size * 0.2f, size * (0.3f + 0.25f * lift))
                    canvas.drawPath(paper, fill(Color.BLACK, (a * 0.12f).toInt()))
                    canvas.restore()
                    canvas.save()
                    canvas.translate(size * 0.1f, size * (0.15f + 0.1f * lift))
                    canvas.drawPath(paper, fill(Color.BLACK, (a * 0.2f).toInt()))
                    canvas.restore()
                    canvas.drawPath(paper, fill(color, a))
                    // بافت و رگه‌های کاغذ
                    val grain = stroke(shade(color, 0.82f, 1.1f), (a * 0.28f).toInt(), max(0.7f, size * 0.04f), Paint.Cap.ROUND)
                    for ((i, f) in fr.withIndex()) {
                        if (i % 3 != 0) continue
                        val tx = cos(f.ang)
                        val ty = sin(f.ang)
                        val nx = -ty
                        val ny = tx
                        val o = (hr(i, 52) - 0.5f) * w * 1.1f
                        val ln = size * (0.3f + 0.6f * hr(i, 53))
                        canvas.drawLine(
                            f.x + nx * o, f.y + ny * o,
                            f.x + nx * o + tx * ln, f.y + ny * o + ty * ln, grain
                        )
                    }
                    // لبهٔ سفید و الیافی پارگی
                    val edgeL = Path()
                    val edgeR = Path()
                    edgeL.moveTo(left[0], left[1])
                    edgeR.moveTo(right[0], right[1])
                    for (i in 1 until n) {
                        edgeL.lineTo(left[i * 2], left[i * 2 + 1])
                        edgeR.lineTo(right[i * 2], right[i * 2 + 1])
                    }
                    val rim = stroke(Color.WHITE, (a * 0.9f).toInt(), max(1.2f, size * 0.11f), Paint.Cap.ROUND)
                    canvas.drawPath(edgeL, rim)
                    canvas.drawPath(edgeR, rim)
                    val fiber = stroke(Color.WHITE, (a * 0.65f).toInt(), max(0.7f, size * 0.035f), Paint.Cap.ROUND)
                    for ((i, f) in fr.withIndex()) {
                        if (hr(i, 54) < 0.55f) continue
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val sd = if (hr(i, 55) > 0.5f) 1f else -1f
                        val ex = if (sd > 0f) left[i * 2] else right[i * 2]
                        val ey = if (sd > 0f) left[i * 2 + 1] else right[i * 2 + 1]
                        val ln = size * (0.1f + 0.2f * hr(i, 56))
                        canvas.drawLine(ex, ey, ex + nx * sd * ln + cos(f.ang) * ln * 0.5f, ey + ny * sd * ln + sin(f.ang) * ln * 0.5f, fiber)
                    }
                }
            }

            // ۴) پَر طبیعی: ساقهٔ مرکزی و تارهای ظریف که در باد تکان می‌خورند
            PenKind.ELITE_FEATHER_QUILL -> {
                val fr = frames(pts, capSp(pts, size * 0.2f, 360))
                if (fr.size < 3) {
                    dot()
                } else {
                    val total = max(1f, pathLen(pts))
                    val maxLen = size * 2.1f
                    val body = FreeDesignPens.smoothPath(pts)
                    // (پیش‌تر اینجا یک «تنهٔ نرم» پهن و کم‌رنگ با سرِ گرد زیر پَر کشیده می‌شد که مثل لکهٔ انگشت دیده می‌شد؛
                    //  حذف شد تا فقط خودِ پَر (ساقه و تارها) بماند.)
                    for ((i, f) in fr.withIndex()) {
                        val u = f.dist / total
                        val prof = 0.25f + 0.75f * sin(u * pi).coerceAtLeast(0f)
                        val len = maxLen * prof * (0.85f + 0.3f * hr(i, 60))
                        val sway = if (live) sin(t * 2.2f + f.dist / (size * 4f)) * 0.14f else 0f
                        for (sd in intArrayOf(-1, 1)) {
                            val dir = f.ang + sd * 0.95f + sway
                            val ex = f.x + cos(dir) * len
                            val ey = f.y + sin(dir) * len
                            val cx = (f.x + ex) / 2f + cos(f.ang) * len * 0.22f
                            val cy = (f.y + ey) / 2f + sin(f.ang) * len * 0.22f
                            val barb = Path()
                            barb.moveTo(f.x, f.y)
                            barb.quadTo(cx, cy, ex, ey)
                            val tone = 0.7f + 0.5f * hr(i * 2 + (sd + 1) / 2, 61)
                            canvas.drawPath(
                                barb,
                                stroke(shade(color, tone, 0.95f), (a * 0.88f).toInt(), max(0.8f, size * 0.075f), Paint.Cap.ROUND)
                            )
                        }
                    }
                    // ساقهٔ مرکزی با برق
                    canvas.drawPath(body, stroke(shade(color, 0.42f), a, max(1.5f, size * 0.17f), Paint.Cap.ROUND))
                    canvas.drawPath(body, stroke(mix(color, Color.WHITE, 0.55f), (a * 0.7f).toInt(), max(0.8f, size * 0.06f), Paint.Cap.ROUND))
                }
            }

            // ۵) ریسهٔ لامپ: سیم آویخته و لامپ‌های شیشه‌ای که چشمک می‌زنند
            PenKind.ELITE_BULB_STRING -> {
                val s = FreeDesignPens.sample(pts, size * 3.0f)
                if (s.size < 2) {
                    drawBulb(canvas, s[0].x, s[0].y, size, color, a, 1f)
                } else {
                    val wire = stroke(0xFF2E3A40.toInt(), a, max(1f, size * 0.09f), Paint.Cap.ROUND)
                    for (i in 1 until s.size) {
                        val p0 = s[i - 1]
                        val p1 = s[i]
                        val mx = (p0.x + p1.x) / 2f
                        val cy = (p0.y + p1.y) / 2f + size * 1.1f
                        val path = Path()
                        path.moveTo(p0.x, p0.y)
                        path.quadTo(mx, cy, p1.x, p1.y)
                        canvas.drawPath(path, wire)
                        val bx = 0.25f * p0.x + 0.5f * mx + 0.25f * p1.x
                        val by = 0.25f * p0.y + 0.5f * cy + 0.25f * p1.y
                        val lit = if (live) 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 3.2f - i * 1.1f)) else 1f
                        drawBulb(canvas, bx, by, size, hueShift(color, (i % 5) * 55f), a, lit)
                    }
                }
            }

            // ۶) رگهٔ مرمر: سنگ صیقلی با ابر و رگه‌های منشعب
            PenKind.ELITE_MARBLE_VEIN -> {
                val fr = frames(pts, capSp(pts, size * 0.6f, 260))
                if (fr.size < 2) {
                    dot()
                } else {
                    val w = size * 1.8f
                    val total = max(1f, pathLen(pts))
                    val base = mix(color, Color.WHITE, 0.8f)
                    val body = FreeDesignPens.smoothPath(pts)
                    canvas.drawPath(body, stroke(shade(base, 0.68f), a, w * 1.08f, Paint.Cap.ROUND))
                    canvas.drawPath(body, stroke(base, a, w, Paint.Cap.ROUND))
                    // ابرهای خاکستری سنگ
                    for ((i, f) in fr.withIndex()) {
                        if (i % 2 != 0) continue
                        glow(
                            canvas,
                            f.x + (hr(i, 3) - 0.5f) * w * 0.6f,
                            f.y + (hr(i, 4) - 0.5f) * w * 0.6f,
                            size * (0.7f + hr(i, 5)),
                            mix(color, Color.WHITE, 0.45f), (a * 0.22f).toInt()
                        )
                    }
                    // رگه‌های اصلی
                    val veinCol = shade(color, 0.55f)
                    for (k in 0 until 3) {
                        val path = Path()
                        val ph = hr(k, 6) * twoPi
                        val fq = 0.9f + k * 0.55f
                        for ((i, f) in fr.withIndex()) {
                            val nx = -sin(f.ang)
                            val ny = cos(f.ang)
                            val off = sin(f.dist / size * fq * 0.55f + ph) * w * 0.2f +
                                sin(f.dist / size * fq * 1.7f + ph * 2f) * w * 0.07f +
                                (k - 1) * w * 0.18f
                            val x = f.x + nx * off
                            val y = f.y + ny * off
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val vw = max(0.8f, size * (0.1f - k * 0.025f))
                        val shimmer = if (live) 0.75f + 0.25f * sin(t * 1.6f + k * 1.4f) else 1f
                        canvas.drawPath(path, stroke(veinCol, (a * 0.3f * shimmer).toInt(), vw * 2.6f, Paint.Cap.ROUND))
                        canvas.drawPath(path, stroke(shade(veinCol, 0.7f), (a * 0.9f * shimmer).toInt(), vw, Paint.Cap.ROUND))
                    }
                    // انشعاب‌های ریز
                    val twig = stroke(veinCol, (a * 0.6f).toInt(), max(0.7f, size * 0.05f), Paint.Cap.ROUND)
                    for ((i, f) in fr.withIndex()) {
                        if (hr(i, 9) <= 0.78f) continue
                        val sd = if (hr(i, 10) > 0.5f) 1f else -1f
                        val ang = f.ang + sd * (0.7f + hr(i, 11) * 0.7f)
                        val len = size * (0.5f + hr(i, 12) * 0.8f)
                        canvas.drawLine(f.x, f.y, f.x + cos(ang) * len, f.y + sin(ang) * len, twig)
                    }
                    // صیقل سطح
                    canvas.save()
                    canvas.translate(-w * 0.14f, -w * 0.2f)
                    canvas.drawPath(body, stroke(Color.WHITE, (a * 0.3f).toInt(), max(1f, w * 0.16f), Paint.Cap.ROUND))
                    canvas.restore()
                    // درخشش لغزان
                    val scan = if (live) (t * size * 5f) % total else total * 0.3f
                    for (f in fr) {
                        val near = max(0f, 1f - abs(f.dist - scan) / (size * 2f))
                        if (near > 0.03f) glow(canvas, f.x - w * 0.1f, f.y - w * 0.15f, size * 1.2f, Color.WHITE, (a * 0.5f * near).toInt())
                    }
                }
            }

            // ۷) کاموای بافتنی: بخیه‌های V شکل با کرک ریز
            PenKind.ELITE_KNIT_YARN -> {
                val sp = capSp(pts, size * 0.62f, 260)
                val fr = frames(pts, sp)
                if (fr.size < 2) {
                    dot()
                } else {
                    val w = size * 0.95f
                    val len = sp * 0.9f + size * 0.35f
                    canvas.drawPath(
                        FreeDesignPens.smoothPath(pts),
                        stroke(shade(color, 0.4f), a, w * 1.5f, Paint.Cap.ROUND)
                    )
                    val fuzz = fill(shade(color, 1.1f, 0.9f), (a * 0.4f).toInt())
                    for ((i, f) in fr.withIndex()) {
                        val tx = cos(f.ang)
                        val ty = sin(f.ang)
                        val nx = -ty
                        val ny = tx
                        val wig = if (live) sin(t * 3f + i * 0.55f) * size * 0.06f else 0f
                        val x1 = f.x + tx * len * 0.5f
                        val y1 = f.y + ty * len * 0.5f
                        val sx = FloatArray(2)
                        val sy = FloatArray(2)
                        for (q in 0..1) {
                            val sd = if (q == 0) -1f else 1f
                            sx[q] = f.x + nx * sd * w * 0.62f - tx * len * 0.55f + nx * wig
                            sy[q] = f.y + ny * sd * w * 0.62f - ty * len * 0.55f + ny * wig
                        }
                        for (q in 0..1) {
                            canvas.drawLine(sx[q], sy[q], x1, y1, stroke(shade(color, 0.45f), a, size * 0.5f, Paint.Cap.ROUND))
                        }
                        val tone = if (i % 2 == 0) 1f else 0.9f
                        for (q in 0..1) {
                            val c = shade(color, tone * (0.95f + 0.2f * hr(i * 2 + q, 1)), 0.95f)
                            canvas.drawLine(sx[q], sy[q], x1, y1, stroke(c, a, size * 0.36f, Paint.Cap.ROUND))
                            canvas.drawLine(
                                sx[q] - nx * size * 0.05f, sy[q] - ny * size * 0.05f,
                                x1 - nx * size * 0.05f, y1 - ny * size * 0.05f,
                                stroke(Color.WHITE, (a * 0.22f).toInt(), max(1f, size * 0.07f), Paint.Cap.ROUND)
                            )
                        }
                        // کرک‌های ریز کاموا
                        for (k in 0 until 3) {
                            val fa = hr(i, 40 + k) * twoPi
                            val d = w * (0.3f + 0.9f * hr(i, 43 + k))
                            canvas.drawCircle(f.x + cos(fa) * d, f.y + sin(fa) * d, max(0.6f, size * 0.035f), fuzz)
                        }
                    }
                }
            }

            // ۸) نقشهٔ فنی: خط اندازه‌گذاری، خط‌کش و پیکان‌های ابعاد
            PenKind.ELITE_BLUEPRINT -> {
                val fr = frames(pts, capSp(pts, size * 0.55f, 300))
                if (fr.size < 2) {
                    dot()
                } else {
                    val main = FreeDesignPens.smoothPath(pts)
                    canvas.drawPath(main, stroke(color, (a * 0.25f).toInt(), size * 0.5f, Paint.Cap.ROUND))
                    canvas.drawPath(main, stroke(color, a, max(1f, size * 0.14f), Paint.Cap.ROUND))
                    val tickP = stroke(color, (a * 0.9f).toInt(), max(0.8f, size * 0.06f), Paint.Cap.BUTT)
                    val nodeP = fill(Color.WHITE, a)
                    val off = size * 1.35f
                    val dimPath = Path()
                    for ((i, f) in fr.withIndex()) {
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val major = i % 5 == 0
                        val tl = if (major) size * 0.6f else size * 0.28f
                        canvas.drawLine(f.x - nx * tl, f.y - ny * tl, f.x + nx * tl, f.y + ny * tl, tickP)
                        val dx = f.x + nx * off
                        val dy = f.y + ny * off
                        if (i == 0) dimPath.moveTo(dx, dy) else dimPath.lineTo(dx, dy)
                        if (major) canvas.drawCircle(f.x, f.y, size * 0.1f, nodeP)
                    }
                    val dim = stroke(color, (a * 0.8f).toInt(), max(0.8f, size * 0.05f), Paint.Cap.BUTT)
                    dim.pathEffect = DashPathEffect(floatArrayOf(size * 0.9f, size * 0.45f), if (live) -t * size * 3f else 0f)
                    canvas.drawPath(dimPath, dim)
                    // خط‌های امتداد و پیکان دو سر
                    for (e in 0..1) {
                        val f = if (e == 0) fr.first() else fr.last()
                        val nx = -sin(f.ang)
                        val ny = cos(f.ang)
                        val tx = cos(f.ang)
                        val ty = sin(f.ang)
                        val ex = f.x + nx * off
                        val ey = f.y + ny * off
                        canvas.drawLine(
                            f.x + nx * size * 0.2f, f.y + ny * size * 0.2f,
                            f.x + nx * (off + size * 0.4f), f.y + ny * (off + size * 0.4f), tickP
                        )
                        val dirOut = if (e == 0) -1f else 1f
                        val bx = ex - tx * dirOut * size * 0.75f
                        val by = ey - ty * dirOut * size * 0.75f
                        canvas.drawPath(
                            tri(ex, ey, bx + nx * size * 0.22f, by + ny * size * 0.22f, bx - nx * size * 0.22f, by - ny * size * 0.22f),
                            fill(color, a)
                        )
                        canvas.drawCircle(f.x, f.y, size * 0.3f, stroke(color, a, max(0.8f, size * 0.06f), Paint.Cap.ROUND))
                    }
                    // نقطهٔ پویشگر
                    if (live) {
                        val f = fr[((t * 6f).toInt() % fr.size + fr.size) % fr.size]
                        glow(canvas, f.x, f.y, size * 1.1f, Color.WHITE, (a * 0.6f).toInt())
                        canvas.drawCircle(f.x, f.y, size * 0.2f, stroke(Color.WHITE, a, max(0.8f, size * 0.06f), Paint.Cap.ROUND))
                    }
                }
            }

            // ۹) موم داغ: موم براق با قطره‌های آویزان
            PenKind.ELITE_WAX_DRIP -> {
                val body = FreeDesignPens.smoothPath(pts)
                val w = size * 1.5f
                canvas.save()
                canvas.translate(0f, size * 0.14f)
                canvas.drawPath(body, stroke(shade(color, 0.5f), a, w, Paint.Cap.ROUND))
                canvas.restore()
                canvas.drawPath(body, stroke(color, a, w, Paint.Cap.ROUND))
                canvas.save()
                canvas.translate(0f, -size * 0.12f)
                canvas.drawPath(body, stroke(shade(color, 1.15f, 0.8f), (a * 0.8f).toInt(), w * 0.55f, Paint.Cap.ROUND))
                canvas.restore()
                canvas.save()
                canvas.translate(-size * 0.1f, -size * 0.22f)
                canvas.drawPath(body, stroke(Color.WHITE, (a * 0.4f).toInt(), max(1f, w * 0.12f), Paint.Cap.ROUND))
                canvas.restore()
                val fr = frames(pts, capSp(pts, size * 1.7f, 80))
                for ((i, f) in fr.withIndex()) {
                    if (fr.size > 3 && hr(i, 20) < 0.35f) continue
                    val base = size * (0.7f + 2.4f * hr(i, 21))
                    val grow = if (live) 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 0.9f + hr(i, 22) * twoPi)) else 1f
                    val len = base * grow
                    val dw = size * (0.26f + 0.12f * hr(i, 23))
                    val x = f.x + (hr(i, 24) - 0.5f) * size * 0.4f
                    val y0 = f.y + w * 0.35f
                    canvas.drawLine(x, y0, x, y0 + len, stroke(shade(color, 0.8f), a, dw * 1.15f, Paint.Cap.ROUND))
                    canvas.drawLine(x, y0, x, y0 + len, stroke(color, a, dw, Paint.Cap.ROUND))
                    canvas.drawCircle(x, y0 + len, dw * 0.78f, fill(color, a))
                    canvas.drawLine(
                        x - dw * 0.18f, y0, x - dw * 0.18f, y0 + len * 0.8f,
                        stroke(Color.WHITE, (a * 0.35f).toInt(), max(0.8f, dw * 0.2f), Paint.Cap.ROUND)
                    )
                    canvas.drawCircle(x - dw * 0.2f, y0 + len - dw * 0.2f, dw * 0.22f, fill(Color.WHITE, (a * 0.75f).toInt()))
                }
            }

            // ۱۰) اسپری گرافیتی: هالهٔ پاشش، ذرات ریز و چکهٔ رنگ
            PenKind.ELITE_GRAFFITI_DRIP -> {
                val fr = frames(pts, capSp(pts, size * 0.5f, 260))
                val path = FreeDesignPens.smoothPath(pts)
                for ((i, f) in fr.withIndex()) {
                    if (i % 2 == 0) glow(canvas, f.x, f.y, size * 1.7f, color, (a * 0.2f).toInt())
                }
                canvas.drawPath(path, stroke(shade(color, 0.85f), (a * 0.45f).toInt(), size * 1.25f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(color, a, size * 0.85f, Paint.Cap.ROUND))
                canvas.drawPath(path, stroke(shade(color, 1.2f, 0.7f), (a * 0.5f).toInt(), size * 0.3f, Paint.Cap.ROUND))
                val speck = fill(color, (a * 0.7f).toInt())
                for ((i, f) in fr.withIndex()) {
                    for (k in 0 until 3) {
                        val ang = hr(i, 30 + k) * twoPi
                        val d = size * (0.7f + 1.4f * hr(i, 33 + k))
                        canvas.drawCircle(f.x + cos(ang) * d, f.y + sin(ang) * d, size * (0.03f + 0.07f * hr(i, 36 + k)), speck)
                    }
                }
                val fd = frames(pts, capSp(pts, size * 1.9f, 60))
                for ((i, f) in fd.withIndex()) {
                    if (hr(i, 40) < 0.45f) continue
                    val maxL = size * (1.2f + 3.8f * hr(i, 41))
                    val frac = if (live) {
                        val cyc = (t * 0.28f + hr(i, 42)) % 1f
                        min(1f, cyc * 1.35f)
                    } else 0.8f + 0.2f * hr(i, 43)
                    val len = maxL * frac
                    val x = f.x + (hr(i, 44) - 0.5f) * size * 0.5f
                    val y0 = f.y + size * 0.4f
                    canvas.drawLine(x, y0, x, y0 + len, stroke(color, a, size * 0.15f, Paint.Cap.ROUND))
                    canvas.drawCircle(x, y0 + len, size * 0.14f, fill(color, a))
                    canvas.drawCircle(x - size * 0.04f, y0 + len - size * 0.04f, size * 0.04f, fill(Color.WHITE, (a * 0.7f).toInt()))
                }
            }

            else -> Unit
        }
    }

    // ---------------------------------------------------------------- لامپ شیشه‌ای

    private fun drawBulb(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, a: Int, lit: Float) {
        val sw = size * 0.2f
        canvas.drawRoundRect(
            RectF(x - sw, y, x + sw, y + size * 0.3f), size * 0.05f, size * 0.05f,
            fill(0xFF3B3B3F.toInt(), a)
        )
        canvas.drawLine(
            x - sw, y + size * 0.1f, x + sw, y + size * 0.1f,
            stroke(0xFF1E1E22.toInt(), a, max(1f, size * 0.04f), Paint.Cap.BUTT)
        )
        val r = size * 0.42f
        val cy = y + size * 0.3f + r * 0.9f
        glow(canvas, x, cy, r * 2.6f * (0.7f + 0.3f * lit), color, (a * 0.5f * lit).toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x - r * 0.2f, cy - r * 0.25f, r * 1.25f,
            intArrayOf(
                mix(color, Color.WHITE, 0.75f * lit),
                mix(color, Color.WHITE, 0.15f * lit),
                shade(color, 0.35f + 0.25f * lit)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        p.alpha = a.coerceIn(0, 255)
        canvas.drawCircle(x, cy, r, p)
        val fil = Path()
        fil.moveTo(x - r * 0.3f, cy + r * 0.35f)
        fil.quadTo(x - r * 0.15f, cy - r * 0.2f, x, cy + r * 0.05f)
        fil.quadTo(x + r * 0.15f, cy - r * 0.2f, x + r * 0.3f, cy + r * 0.35f)
        canvas.drawPath(fil, stroke(Color.WHITE, (a * (0.5f + 0.5f * lit)).toInt(), max(1f, size * 0.045f), Paint.Cap.ROUND))
        canvas.drawOval(
            RectF(x - r * 0.62f, cy - r * 0.7f, x - r * 0.18f, cy - r * 0.32f),
            fill(Color.WHITE, (a * 0.55f).toInt())
        )
        canvas.drawCircle(x, cy, r, stroke(shade(color, 0.4f), (a * 0.5f).toInt(), max(1f, size * 0.03f), Paint.Cap.ROUND))
    }
}
