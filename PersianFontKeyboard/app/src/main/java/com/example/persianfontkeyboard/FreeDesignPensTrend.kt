package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * قلم‌های «ترند» طراحی اپلیکیشن: ۱۰ خانواده × ۴ نسخه = ۴۰ قلم.
 *
 * هر خانواده چهار نسخه دارد:
 *  - دوبعدی ثابت       (شناسه: tr2_*)
 *  - دوبعدی متحرک      (شناسه: anim_tr2_*)
 *  - سه‌بعدی ثابت       (شناسه: tr3_*)
 *  - سه‌بعدی متحرک      (شناسه: anim_tr3_*)
 *
 * خانواده‌ها: شیشهٔ مات، نئون، مایع/ژله، خمیر نرم، کروم Y2K، دانه‌دار، گرادیان هندسی، آبرنگ پاستلی،
 * و دو قلم پیشنهادی: برچسب (Die-cut sticker) و رابط نرم (Soft UI / نئومورفیسم).
 *
 * اتصال به کاتالوگ: [FreeDesignPensNature2D] این قلم‌ها را به فهرست خودش اضافه و رسمشان را به [draw] واگذار می‌کند.
 * نوع (PenKind) فقط «حامل» است؛ رسم واقعی همیشه از روی شناسه تعیین می‌شود.
 *
 * ثابت یا متحرک بودن فقط از ساعت [FreeDesignPens.animSeconds] می‌آید؛ قلم ثابت هیچ‌وقت به زمان وابسته نیست.
 * قلم‌های سه‌بعدی از همان ابزار لولهٔ پیوستهٔ [FreeDesignTube3D] و مش [Mini3D] استفاده می‌کنند که قلم‌های ثابت دیگر هم دارند.
 */
object FreeDesignPensTrend {

    private enum class Fam { GLASS, NEON, LIQUID, CLAY, CHROME, GRAIN, GRADIENT, WASH, STICKER, SOFT }

    private class Spec(
        val id: String,
        val title: String,
        val color: Int,
        val fam: Fam,
        val d3: Boolean,
        val anim: Boolean
    )

    /** نوع حامل: رسم از طریق FreeDesignPensNature2D.draw به همین شیء می‌رسد و بر اساس شناسه جدا می‌شود. */
    private val CARRIER = PenKind.WIND_LEAVES

    private fun fam(
        f: Fam, key: String, c2: Long, c3: Long,
        fa2: String, en2: String, fa3: String, en3: String
    ): List<Spec> = listOf(
        Spec("tr2_$key", AppLang.t(fa2, en2), c2.toInt(), f, false, false),
        Spec("anim_tr2_$key", AppLang.t("متحرک: $fa2", "Animated: $en2"), c2.toInt(), f, false, true),
        Spec("tr3_$key", AppLang.t("سه‌بعدی: $fa3", "3D: $en3"), c3.toInt(), f, true, false),
        Spec("anim_tr3_$key", AppLang.t("سه‌بعدی متحرک: $fa3", "Animated 3D: $en3"), c3.toInt(), f, true, true)
    )

    private val specs: List<Spec> =
        fam(Fam.GLASS, "glass", 0xFF90CAF9, 0xFF80DEEA,
            "شیشهٔ مات شناور", "Floating frosted glass", "تختهٔ شیشهٔ مات", "Frosted glass slab") +
        fam(Fam.NEON, "neon", 0xFFFF2BD6, 0xFF18FFFF,
            "نئون خط‌دور", "Outline neon", "نئون تابلویی با پایه", "Neon sign on standoffs") +
        fam(Fam.LIQUID, "liquid", 0xFF29B6F6, 0xFF7C4DFF,
            "مایع غلیظ و چکه‌دار", "Gooey liquid", "ژلهٔ شفاف", "Clear jelly") +
        fam(Fam.CLAY, "clay", 0xFFFFAB91, 0xFFFF8A80,
            "خمیر نرم", "Soft clay", "خمیربازی دورنگ", "Twisted play-dough") +
        fam(Fam.CHROME, "chrome", 0xFFB8C4DA, 0xFFB8C8E8,
            "کروم وای‌تو‌کی", "Y2K chrome", "کروم گره‌دار رنگین", "Iridescent pinched chrome") +
        fam(Fam.GRAIN, "grain", 0xFFFF7A59, 0xFF8D6E63,
            "گرادیان دانه‌دار", "Grainy gradient", "سنگ ریزه‌دار", "Speckled terrazzo") +
        fam(Fam.GRADIENT, "geo", 0xFF7C4DFF, 0xFF00BFA5,
            "خط هندسی گرادیانی", "Geometric gradient line", "میلهٔ پیچ‌خورده گرادیانی", "Twisted gradient bar") +
        fam(Fam.WASH, "wash", 0xFF4DB6AC, 0xFFF06292,
            "آبرنگ خیس پاستلی", "Wet pastel wash", "آبرنگ لایه‌ای", "Layered wash") +
        fam(Fam.STICKER, "sticker", 0xFFFFC107, 0xFFFF5252,
            "برچسب برش‌خورده", "Die-cut sticker", "برچسب برجسته", "Puffy sticker") +
        fam(Fam.SOFT, "soft", 0xFFE3E8F1, 0xFFDDE3EE,
            "رابط نرم", "Soft UI", "قرص نرم", "Soft UI pill")

    /** مدخل‌های کاتالوگ. */
    val pens: List<DesignPen> = specs.map { DesignPen(it.id, it.title, CARRIER, it.color) }

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    // ---------------------------------------------------------------- نقطهٔ ورود

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        val spec = byId[pen.id] ?: return
        if (pts.isEmpty()) return
        val s = max(size, 2f)
        val a = alpha.coerceIn(0, 255)
        val t = if (!spec.anim) 0f else if (FreeDesignPens.isLive()) FreeDesignPens.animSeconds() else 1.3f
        // رسم هرگز نباید بوم یا برنامه را از کار بیندازد
        try {
            if (spec.d3) draw3D(canvas, pts, spec.fam, color, s, a, t, spec.anim)
            else draw2D(canvas, pts, spec.fam, color, s, a, t, spec.anim)
        } catch (e: Exception) {
            // این ضربه نادیده گرفته می‌شود
        } catch (e: OutOfMemoryError) {
            // این ضربه نادیده گرفته می‌شود
        }
    }

    // ---------------------------------------------------------------- ابزارهای مشترک

    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263 + 0x1B873593
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun mix(a: Int, b: Int, k: Float): Int {
        val t = k.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt().coerceIn(0, 255)
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, bl)
    }

    private fun lighten(c: Int, k: Float): Int = mix(c, Color.WHITE, k)
    private fun darken(c: Int, k: Float): Int = mix(c, Color.BLACK, k)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun bell(x: Float, w: Float): Float = exp(-(x / w) * (x / w))

    private fun surfZ(r: Float, x: Float): Float = sqrt(max(r * r - x * x, 0f))

    private fun sPaint(color: Int, a: Int, w: Float, blur: Float = 0f): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            alpha = a.coerceIn(0, 255)
            style = Paint.Style.STROKE
            strokeWidth = w.coerceAtLeast(0.8f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (blur > 0f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }

    private fun fPaint(color: Int, a: Int, blur: Float = 0f): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            alpha = a.coerceIn(0, 255)
            style = Paint.Style.FILL
            if (blur > 0f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }

    private fun pathOf(pts: List<StrokePoint>): Path = FreeDesignPens.smoothPath(pts)

    private fun polyPath(pp: FloatArray): Path {
        val path = Path()
        if (pp.size < 2) return path
        path.moveTo(pp[0], pp[1])
        var i = 2
        while (i + 1 < pp.size) {
            path.lineTo(pp[i], pp[i + 1])
            i += 2
        }
        return path
    }

    /** مرز بیرونی یک ضربه (همان شکلی که قلم پر می‌کند) به‌صورت مسیر؛ برای لبه‌های نور و برش‌ها. */
    private fun outlineOf(path: Path, paint: Paint): Path {
        val out = Path()
        paint.getFillPath(path, out)
        return out
    }

    private fun offsetLayer(canvas: Canvas, dx: Float, dy: Float, path: Path, paint: Paint) {
        canvas.save()
        canvas.translate(dx, dy)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun sparkle(canvas: Canvas, x: Float, y: Float, r: Float, col: Int, a: Int) {
        val p = Path()
        p.moveTo(x, y - r)
        p.quadTo(x, y, x + r, y)
        p.quadTo(x, y, x, y + r)
        p.quadTo(x, y, x - r, y)
        p.quadTo(x, y, x, y - r)
        p.close()
        canvas.drawPath(p, fPaint(col, (a * 0.45f).toInt(), max(1f, r * 0.4f)))
        canvas.drawPath(p, fPaint(Color.WHITE, a))
    }

    // ================================================================
    //  دوبعدی (ثابت و متحرک)
    // ================================================================

    private fun draw2D(canvas: Canvas, pts: List<StrokePoint>, fam: Fam, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        when (fam) {
            Fam.GLASS -> glass2(canvas, pts, color, s, a, t, anim)
            Fam.NEON -> neon2(canvas, pts, color, s, a, t, anim)
            Fam.LIQUID -> gooey2(canvas, pts, color, s, a, t, anim)
            Fam.CLAY -> clay2(canvas, pts, color, s, a, t, anim)
            Fam.CHROME -> chrome2(canvas, pts, color, s, a, t, anim)
            Fam.GRAIN -> grain2(canvas, pts, color, s, a, t, anim)
            Fam.GRADIENT -> geo2(canvas, pts, color, s, a, t, anim)
            Fam.WASH -> wash2(canvas, pts, color, s, a, t, anim)
            Fam.STICKER -> sticker2(canvas, pts, color, s, a, t, anim)
            Fam.SOFT -> soft2(canvas, pts, color, s, a, t, anim)
        }
    }

    /**
     * شیشهٔ مات (گلس‌مورفیسم): هالهٔ رنگیِ محوِ پشت شیشه، بدنهٔ سفیدِ نیمه‌شفاف، لبهٔ نورانیِ گرادیانی
     * (روشن بالا-چپ، کم‌رنگ پایین-راست) و یک برق مایل که در حالت متحرک روی شیشه می‌لغزد.
     */
    private fun glass2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.9f
        canvas.drawPath(path, sPaint(color, (a * 0.30f).toInt(), w * 1.35f, w * 0.55f))
        val body = sPaint(Color.WHITE, (a * 0.22f).toInt(), w)
        canvas.drawPath(path, body)
        canvas.drawPath(path, sPaint(color, (a * 0.12f).toInt(), w * 0.9f))
        val outline = outlineOf(path, body)
        val b = RectF()
        outline.computeBounds(b, true)
        val bp = sPaint(Color.WHITE, 255, max(1.2f, s * 0.1f))
        if (b.width() + b.height() > 2f) {
            bp.shader = LinearGradient(
                b.left, b.top, b.right, b.bottom,
                intArrayOf(withA(Color.WHITE, (a * 0.95f).toInt()), withA(Color.WHITE, (a * 0.18f).toInt()), withA(Color.WHITE, (a * 0.6f).toInt())),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        } else {
            bp.alpha = (a * 0.8f).toInt()
        }
        canvas.drawPath(outline, bp)
        val sheen = sPaint(Color.WHITE, (a * 0.45f).toInt(), w * 0.55f, w * 0.22f)
        sheen.pathEffect = DashPathEffect(floatArrayOf(w * 1.1f, w * 6f), -(if (anim) t * w * 3.2f else w * 2.2f))
        canvas.save()
        canvas.clipPath(outline)
        canvas.drawPath(path, sheen)
        canvas.restore()
    }

    /**
     * نئون خط‌دور: فقط دو لبهٔ تابلو نئون (داخلش خالی است) با هالهٔ نور؛ در حالت متحرک
     * نورِ دونده روی لبه‌ها می‌گردد و تابلو گاهی سوسو می‌زند.
     */
    private fun neon2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.6f
        val flick = if (anim) {
            val k = floor(t * 13f).toInt()
            if (hr(k, 3) > 0.93f) 0.4f else 0.88f + 0.12f * sin(t * 37f)
        } else 1f
        val ka = (a * flick).toInt()
        val outline = outlineOf(path, sPaint(color, 255, w))
        canvas.drawPath(path, sPaint(color, (ka * 0.07f).toInt(), w * 0.9f))
        canvas.drawPath(outline, sPaint(color, (ka * 0.55f).toInt(), s * 1.5f, s * 1.1f))
        canvas.drawPath(outline, sPaint(color, ka, s * 0.5f))
        canvas.drawPath(outline, sPaint(lighten(color, 0.8f), ka, s * 0.2f))
        if (anim) {
            val chase = sPaint(Color.WHITE, ka, s * 0.3f)
            chase.pathEffect = DashPathEffect(floatArrayOf(s * 1.2f, s * 9f), -t * s * 14f)
            canvas.drawPath(outline, chase)
        }
    }

    /**
     * مایع غلیظ و چسبناک (Gooey): قطره‌های هم‌پیوسته که با گردنِ باریک به هم می‌چسبند، برقِ مرطوب دارند
     * و از بعضی‌ها قطره‌ای می‌چکد. متحرک: قطره‌ها نفس می‌کشند و چکه‌ها پایین می‌روند.
     */
    private fun gooey2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val q = FreeDesignPens.sample(pts, s * 0.95f)
        val dark = darken(color, 0.32f)
        offsetLayer(canvas, s * 0.25f, s * 0.4f, path, sPaint(Color.BLACK, (a * 0.2f).toInt(), s * 1.1f, s * 0.5f))
        canvas.drawPath(path, sPaint(dark, a, s * 1.15f))
        for ((i, p) in q.withIndex()) {
            val br = if (anim) 1f + 0.14f * sin(t * 2.4f + i * 1.3f) else 1f
            val r = s * (0.6f + 0.3f * hr(i, 1)) * br
            canvas.drawCircle(p.x + s * 0.07f, p.y + s * 0.1f, r, fPaint(dark, a))
        }
        canvas.drawPath(path, sPaint(color, a, s * 0.95f))
        val body = fPaint(color, a)
        val shine = fPaint(Color.WHITE, (a * 0.7f).toInt())
        for ((i, p) in q.withIndex()) {
            val br = if (anim) 1f + 0.14f * sin(t * 2.4f + i * 1.3f) else 1f
            val r = s * (0.6f + 0.3f * hr(i, 1)) * br
            canvas.drawCircle(p.x, p.y, r, body)
            canvas.drawOval(RectF(p.x - r * 0.58f, p.y - r * 0.64f, p.x - r * 0.05f, p.y - r * 0.28f), shine)
            canvas.drawCircle(p.x + r * 0.3f, p.y + r * 0.35f, r * 0.08f, shine)
            if (hr(i, 5) > 0.62f) {
                val g = if (anim) (t * 0.5f + hr(i, 6)) % 1f else 0.6f
                val len = s * (0.5f + 1.7f * g)
                val rr = r * 0.34f
                val y0 = p.y + r * 0.6f
                canvas.drawLine(p.x, y0, p.x, y0 + len, sPaint(color, a, rr * 2f))
                canvas.drawCircle(p.x, y0 + len, rr * 1.25f, body)
            }
        }
    }

    /**
     * خمیر نرم (Claymorphism): ضربهٔ چاق و گرد با دو سایهٔ نرم، سایهٔ درونیِ پایین-راست و برقِ ملایم بالا-چپ.
     * متحرک: ضخامت مثل خمیرِ زنده نفس می‌کشد.
     */
    private fun clay2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val pulse = if (anim) 1f + 0.07f * sin(t * 3.1f) else 1f
        val w = s * 2.0f * pulse
        offsetLayer(canvas, s * 0.3f, s * 0.55f, path, sPaint(Color.BLACK, (a * 0.16f).toInt(), w, s * 0.6f))
        offsetLayer(canvas, 0f, s * 0.22f, path, sPaint(darken(color, 0.45f), (a * 0.45f).toInt(), w * 0.98f, s * 0.25f))
        val body = sPaint(color, a, w)
        canvas.drawPath(path, body)
        val outline = outlineOf(path, body)
        canvas.save()
        canvas.clipPath(outline)
        canvas.drawPath(path, sPaint(darken(color, 0.28f), a, w * 1.2f))
        offsetLayer(canvas, -s * 0.2f, -s * 0.28f, path, sPaint(lighten(color, 0.06f), a, w * 0.92f, s * 0.3f))
        canvas.restore()
        offsetLayer(canvas, -w * 0.2f, -w * 0.27f, path, sPaint(Color.WHITE, (a * 0.5f).toInt(), w * 0.2f, w * 0.07f))
    }

    /**
     * کروم Y2K: چند نوار بازتاب (آسمان روشن، افق تیره، بازتاب زمین، لبهٔ تیره) روی هم، با ستاره‌های چهارپر
     * کنارش. متحرک: درخششِ سفیدی روی فلز می‌دود و ستاره‌ها می‌تپند.
     */
    private fun chrome2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.7f
        val sky = lighten(color, 0.85f)
        val ground = lighten(hueShift(color, -15f), 0.4f)
        offsetLayer(canvas, s * 0.18f, s * 0.4f, path, sPaint(Color.BLACK, (a * 0.18f).toInt(), w, s * 0.3f))
        canvas.drawPath(path, sPaint(darken(color, 0.62f), a, w))
        offsetLayer(canvas, 0f, -w * 0.03f, path, sPaint(color, a, w * 0.86f))
        offsetLayer(canvas, 0f, w * 0.06f, path, sPaint(darken(color, 0.7f), a, w * 0.12f))
        offsetLayer(canvas, 0f, w * 0.24f, path, sPaint(ground, (a * 0.75f).toInt(), w * 0.2f))
        offsetLayer(canvas, -w * 0.04f, -w * 0.2f, path, sPaint(sky, a, w * 0.34f, w * 0.03f))
        offsetLayer(canvas, -w * 0.1f, -w * 0.31f, path, sPaint(Color.WHITE, a, w * 0.07f))
        if (anim) {
            val glint = sPaint(Color.WHITE, (a * 0.8f).toInt(), w * 0.12f, w * 0.05f)
            glint.pathEffect = DashPathEffect(floatArrayOf(w * 0.9f, w * 7f), -t * w * 4f)
            offsetLayer(canvas, -w * 0.04f, -w * 0.2f, path, glint)
        }
        val st = FreeDesignPens.sample(pts, s * 7f)
        for ((i, p) in st.withIndex()) {
            if (hr(i, 2) < 0.4f) continue
            val k = if (anim) 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 3.2f + i * 1.9f)) else 1f
            sparkle(canvas, p.x - w * 0.15f, p.y - w * 0.55f, s * (0.6f + 0.5f * hr(i, 3)) * k, sky, a)
        }
    }

    /**
     * گرادیان دانه‌دار: ضربه‌ای با گرادیان نرم سه‌رنگ (در طول ضربه) که دانه‌های ریز نور و سایه رویش ریخته شده.
     * متحرک: رنگ‌ها آرام می‌چرخند و دانه‌ها سوسو می‌زنند.
     */
    private fun grain2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 2.0f
        val first = pts.first()
        val last = pts.last()
        val hs = if (anim) 35f * sin(t * 0.8f) else 0f
        val c0 = hueShift(color, hs - 40f)
        val c1 = hueShift(color, hs)
        val c2 = hueShift(color, hs + 40f)
        val far = hypot(last.x - first.x, last.y - first.y) > 2f
        val soft = sPaint(color, (a * 0.35f).toInt(), w * 1.2f, s * 0.5f)
        val body = sPaint(color, a, w)
        if (far) {
            val g = LinearGradient(first.x, first.y, last.x, last.y, intArrayOf(c0, c1, c2), null, Shader.TileMode.CLAMP)
            soft.shader = g
            body.shader = g
        }
        canvas.drawPath(path, soft)
        canvas.drawPath(path, body)
        val len = FreeDesignPens.pathLength(pts)
        val dots = FreeDesignPens.sample(pts, max(s * 0.28f, len / 450f))
        val seed = if (anim) floor(t * 9f).toInt() else 0
        val light = fPaint(Color.WHITE, (a * 0.34f).toInt())
        val dark = fPaint(Color.BLACK, (a * 0.22f).toInt())
        val twoPi = 2f * PI.toFloat()
        for ((i, p) in dots.withIndex()) {
            for (k in 0 until 4) {
                val id = i * 7 + k + seed * 1013
                val ang = hr(id, 1) * twoPi
                val rr = w * 0.62f * sqrt(hr(id, 2))
                val r = s * (0.035f + 0.07f * hr(id, 3))
                canvas.drawCircle(p.x + cos(ang) * rr, p.y + sin(ang) * rr, r, if (hr(id, 4) > 0.45f) light else dark)
            }
        }
    }

    /**
     * خط هندسیِ گرادیانی با پهنای متغیر: ابتدا و انتها باریک و وسط پهن، رنگ در طول خط تغییر می‌کند،
     * دو سر لوزی و گره‌های دایره‌ای روی مسیر دارد. متحرک: گرادیان در طول خط جاری می‌شود.
     */
    private fun geo2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val len = FreeDesignPens.pathLength(pts)
        val q = FreeDesignPens.sample(pts, max(s * 0.5f, len / 170f))
        if (q.size < 2 || len < 2f) {
            canvas.drawCircle(pts[0].x, pts[0].y, s * 0.9f, fPaint(color, a))
            return
        }
        val c0 = color
        val c1 = hueShift(color, 70f)
        val c2 = hueShift(color, 140f)
        val n = q.size
        val cum = FloatArray(n)
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(q[i].x - q[i - 1].x, q[i].y - q[i - 1].y)
        val total = max(cum[n - 1], 1f)
        val phase = if (anim) t * 0.22f else 0f
        fun colAt(u: Float): Int {
            val v = abs(((u + phase) * 2f) % 2f - 1f)
            return if (v < 0.5f) mix(c0, c1, v * 2f) else mix(c1, c2, (v - 0.5f) * 2f)
        }
        fun halfW(i: Int): Float {
            val u = cum[i] / total
            val tp = sin(PI.toFloat() * u).coerceAtLeast(0f).pow(0.6f)
            return s * (0.3f + 1.2f * tp) * q[i].pressure.coerceIn(0.5f, 1.4f) / 2f
        }
        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        fp.style = Paint.Style.FILL_AND_STROKE
        fp.strokeWidth = 0.8f
        fp.strokeJoin = Paint.Join.ROUND
        for (i in 1 until n) {
            val dx = q[i].x - q[i - 1].x
            val dy = q[i].y - q[i - 1].y
            val d = hypot(dx, dy)
            if (d < 0.01f) continue
            val nx = -dy / d
            val ny = dx / d
            val w0 = halfW(i - 1)
            val w1 = halfW(i)
            val quad = Path()
            quad.moveTo(q[i - 1].x + nx * w0, q[i - 1].y + ny * w0)
            quad.lineTo(q[i].x + nx * w1, q[i].y + ny * w1)
            quad.lineTo(q[i].x - nx * w1, q[i].y - ny * w1)
            quad.lineTo(q[i - 1].x - nx * w0, q[i - 1].y - ny * w0)
            quad.close()
            fp.color = colAt((cum[i - 1] + cum[i]) / 2f / total)
            fp.alpha = a
            canvas.drawPath(quad, fp)
        }
        fun diamond(x: Float, y: Float, r: Float, col: Int) {
            val p = Path()
            p.moveTo(x, y - r)
            p.lineTo(x + r, y)
            p.lineTo(x, y + r)
            p.lineTo(x - r, y)
            p.close()
            canvas.drawPath(p, fPaint(col, a))
        }
        diamond(q[0].x, q[0].y, s * 0.55f, c0)
        diamond(q[n - 1].x, q[n - 1].y, s * 0.55f, colAt(1f))
        val nodes = FreeDesignPens.sample(pts, s * 7f)
        for ((i, p) in nodes.withIndex()) {
            if (i == 0 || i == nodes.size - 1) continue
            val pulse = if (anim) 1f + 0.25f * sin(t * 3f + i) else 1f
            val r = s * 0.42f * pulse
            canvas.drawCircle(p.x, p.y, r, fPaint(Color.WHITE, a))
            canvas.drawCircle(p.x, p.y, r, sPaint(colAt(i / (nodes.size - 1).toFloat()), a, max(1.2f, s * 0.12f)))
        }
    }

    /**
     * آبرنگ خیس و پاستلی: لکه‌های شفاف و محو روی هم، هالهٔ رنگیِ پخش‌شده، حلقهٔ رنگدانهٔ جمع‌شده در لبه‌ها
     * و ذرات ریز کاغذ. متحرک: لکه‌ها مثل رنگِ خیس نفس می‌کشند و پخش می‌شوند.
     */
    private fun wash2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val len = FreeDesignPens.pathLength(pts)
        val q = FreeDesignPens.sample(pts, max(s * 0.45f, len / 240f))
        val base = lighten(color, 0.12f)
        val halo = fPaint(hueShift(base, 16f), (a * 0.07f).toInt(), s * 0.9f)
        val main = fPaint(base, (a * 0.14f).toInt(), s * 0.55f)
        val ring = sPaint(darken(base, 0.22f), (a * 0.09f).toInt(), max(1f, s * 0.1f))
        val fleck = fPaint(Color.WHITE, (a * 0.35f).toInt())
        for ((i, p) in q.withIndex()) {
            val br = if (anim) 1f + 0.12f * sin(t * 1.5f + i * 0.9f) else 1f
            val r = s * (0.95f + 0.5f * hr(i, 1)) * br
            canvas.drawCircle(p.x + (hr(i, 2) - 0.5f) * s * 0.6f, p.y + (hr(i, 3) - 0.5f) * s * 0.6f, r * 1.5f, halo)
            canvas.drawCircle(p.x, p.y, r, main)
            canvas.drawCircle(p.x, p.y, r * 0.96f, ring)
            for (k in 0..2) {
                val id = i * 3 + k
                canvas.drawCircle(
                    p.x + (hr(id, 5) - 0.5f) * r * 1.6f, p.y + (hr(id, 6) - 0.5f) * r * 1.6f,
                    s * 0.04f * (1f + hr(id, 7)), fleck
                )
            }
        }
    }

    /**
     * برچسب برش‌خورده (Die-cut sticker): بدنهٔ رنگی با حاشیهٔ سفید ضخیم، لبهٔ خاکستری و سایه؛
     * متحرک: برقِ برچسب‌های هولوگرافیک روی آن می‌لغزد.
     */
    private fun sticker2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.5f
        val bw = s * 0.6f
        offsetLayer(canvas, 0f, s * 0.3f, path, sPaint(Color.BLACK, (a * 0.28f).toInt(), w + bw * 2f, s * 0.28f))
        val white = sPaint(Color.WHITE, a, w + bw * 2f)
        canvas.drawPath(path, white)
        val outline = outlineOf(path, white)
        canvas.drawPath(outline, sPaint(0xFF90A4AE.toInt(), (a * 0.4f).toInt(), max(1f, s * 0.07f)))
        canvas.drawPath(path, sPaint(color, a, w))
        offsetLayer(canvas, -w * 0.18f, -w * 0.24f, path, sPaint(Color.WHITE, (a * 0.38f).toInt(), w * 0.28f, w * 0.07f))
        if (anim) {
            val sheen = sPaint(Color.WHITE, (a * 0.55f).toInt(), w * 0.8f, w * 0.2f)
            sheen.pathEffect = DashPathEffect(floatArrayOf(w * 0.9f, w * 7f), -t * w * 3.5f)
            canvas.save()
            canvas.clipPath(outline)
            canvas.drawPath(path, sheen)
            canvas.restore()
        }
    }

    /**
     * رابط نرم (Soft UI / نئومورفیسم): ضربه‌ای هم‌رنگ زمینه که با دو سایهٔ نرم (روشن بالا-چپ، تیره پایین-راست)
     * از صفحه بیرون می‌زند. متحرک: عمق سایه‌ها مثل دکمه‌ای که فشرده و رها می‌شود تغییر می‌کند.
     */
    private fun soft2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 2.0f
        val d = s * 0.42f * (if (anim) 0.65f + 0.35f * sin(t * 2.1f) else 1f)
        offsetLayer(canvas, -d, -d, path, sPaint(Color.WHITE, (a * 0.9f).toInt(), w, max(d, 1f)))
        offsetLayer(canvas, d, d, path, sPaint(darken(color, 0.45f), (a * 0.55f).toInt(), w, max(d * 1.1f, 1f)))
        canvas.drawPath(path, sPaint(color, a, w))
        offsetLayer(canvas, -s * 0.08f, -s * 0.1f, path, sPaint(lighten(color, 0.14f), a, w * 0.82f, s * 0.3f))
    }

    // ================================================================
    //  سه‌بعدی (ثابت و متحرک)
    // ================================================================

    /** یک رشتهٔ پیوسته در طول مسیر (مثل قلم‌های سه‌بعدی ثابت دیگر). */
    private class Strand(
        val sides: Int,
        val tint: ((FreeDesignTube3D.Spine, Int) -> Int)?,
        val ring: (Float, Float, Float, FloatArray) -> Unit
    )

    private val chipMesh: Mini3D.Mesh by lazy { Mini3D.box(1f, 1f, 1f) }

    /**
     * همهٔ رشته‌ها را روی یک ستون فقرات می‌سازد و به‌صورت «یک» مش پیوسته می‌کشد.
     * [pre] پیش از مش (هاله، سایه‌های نرم، پایه‌ها) و [post] پس از آن (مغز نور) روی بوم می‌کشد.
     */
    private fun tubeBuild(
        canvas: Canvas, pts: List<StrokePoint>, color: Int, a: Int, step: Float, maxRings: Int,
        margin: Float, gloss: Float, shadowW: Float, strands: List<Strand>,
        pre: ((FreeDesignTube3D.Spine) -> Unit)? = null,
        post: ((FreeDesignTube3D.Spine) -> Unit)? = null
    ) {
        val sp = FreeDesignTube3D.spine(pts, max(1.5f, step), maxRings, margin) ?: return
        val half = Mini3D.userRot.get() == null
        var mesh: Mini3D.Mesh? = null
        for (st in strands) {
            val colorFn: ((Int) -> Int)? = st.tint?.let { f -> { idx: Int -> f(sp, idx) } }
            val m = FreeDesignTube3D.tube(sp, st.sides, half, colorAt = colorFn) { _, u, d, ang, o -> st.ring(u, d, ang, o) }
            mesh = if (mesh == null) m else mesh + m
        }
        val mm = mesh ?: return
        if (pre != null) pre(sp)
        if (shadowW > 0f) {
            val pp = sp.polyline()
            if (pp.size >= 4) {
                canvas.save()
                canvas.translate(shadowW * 0.12f, shadowW * 0.38f)
                canvas.drawPath(polyPath(pp), sPaint(Color.BLACK, (a * 0.16f).toInt(), shadowW * 0.9f))
                canvas.restore()
            }
        }
        Mini3D.draw(canvas, mm, sp.cx, sp.cy, sp.sc, 0f, 0f, 0f, color, a, gloss)
        if (post != null) post(sp)
    }

    private fun draw3D(canvas: Canvas, rawPts: List<StrokePoint>, fam: Fam, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val pts = FreeDesignTube3D.smooth(rawPts)
        when (fam) {
            Fam.GLASS -> glass3(canvas, pts, color, s, a, t, anim)
            Fam.NEON -> neon3(canvas, pts, color, s, a, t, anim)
            Fam.LIQUID -> jelly3(canvas, pts, color, s, a, t, anim)
            Fam.CLAY -> clay3(canvas, pts, color, s, a, t, anim)
            Fam.CHROME -> chrome3(canvas, pts, color, s, a, t, anim)
            Fam.GRAIN -> speckle3(canvas, pts, color, s, a, t, anim)
            Fam.GRADIENT -> geo3(canvas, pts, color, s, a, t, anim)
            Fam.WASH -> wash3(canvas, pts, color, s, a, t, anim)
            Fam.STICKER -> sticker3(canvas, pts, color, s, a, t, anim)
            Fam.SOFT -> soft3(canvas, pts, color, s, a, t, anim)
        }
    }

    /** تختهٔ شیشهٔ مات: نوار پهن و صاف، نیمه‌شفاف، با دو لبهٔ سفید و یک برق مایل که (در حالت متحرک) روی آن می‌لغزد. */
    private fun glass3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val w = s * 0.95f
        val th = s * 0.2f
        val base = lighten(color, 0.35f)
        val period = s * 9f
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i ->
            val b = if (anim) {
                val ph = (((sp.d[i] - t * s * 5f) % period) + period) % period
                bell(ph - period / 2f, s * 1.3f)
            } else bell(sp.d[i] - sp.total * 0.35f, s * 1.6f)
            mix(base, Color.WHITE, 0.62f * b)
        }) { _, _, _, o ->
            o[2] = w
            o[3] = th
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> Color.WHITE }) { _, _, _, o ->
                o[0] = sign * w * 0.97f
                o[1] = th * 0.5f
                o[2] = s * 0.06f
                o[3] = s * 0.07f
            })
        }
        list.add(Strand(6, { _, _ -> lighten(base, 0.8f) }) { _, _, _, o ->
            o[0] = -w * 0.45f
            o[1] = th * 0.9f
            o[2] = s * 0.12f
            o[3] = s * 0.05f
        })
        tubeBuild(canvas, pts, color, (a * 0.72f).toInt(), s * 0.35f, 160, w * 1.2f, 0.9f, w * 0.8f, list)
    }

    /** نئون تابلویی: لولهٔ شیشه‌ای با مغز روشن، هالهٔ نور و پایه‌های فلزی که تابلو را به دیوار می‌گیرند؛ متحرک: سوسو. */
    private fun neon3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val flick = if (anim) {
            val k = floor(t * 13f).toInt()
            if (hr(k, 3) > 0.93f) 0.45f else 0.9f + 0.1f * sin(t * 37f)
        } else 1f
        val ka = (a * flick).toInt()
        val r = s * 0.3f
        val shell = darken(color, 0.25f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { _, _ -> shell }) { _, _, _, o ->
            o[2] = r
            o[3] = r
        })
        val pre: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val path = polyPath(sp.polyline())
            canvas.drawPath(path, sPaint(color, (ka * 0.07f).toInt(), s * 2.9f, s * 1.2f))
            canvas.drawPath(path, sPaint(color, (ka * 0.12f).toInt(), s * 2.0f, s * 0.9f))
            canvas.drawPath(path, sPaint(color, (ka * 0.2f).toInt(), s * 1.3f, s * 0.6f))
            val gap = s * 6f
            var next = gap * 0.5f
            for (i in 0 until sp.n) {
                if (sp.d[i] >= next) {
                    next += gap
                    val x = sp.x[i]
                    val y = sp.y[i]
                    canvas.drawCircle(x + s * 0.08f, y + s * 0.12f, s * 0.42f, fPaint(Color.BLACK, (a * 0.25f).toInt(), s * 0.12f))
                    canvas.drawCircle(x, y, s * 0.4f, fPaint(0xFF546E7A.toInt(), a))
                    canvas.drawCircle(x - s * 0.06f, y - s * 0.08f, s * 0.28f, fPaint(0xFF90A4AE.toInt(), a))
                    canvas.drawCircle(x - s * 0.12f, y - s * 0.15f, s * 0.09f, fPaint(Color.WHITE, a))
                }
            }
        }
        val post: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val core = polyPath(sp.polyline())
            canvas.drawPath(core, sPaint(lighten(color, 0.55f), ka, s * 0.3f))
            canvas.drawPath(core, sPaint(lighten(color, 0.93f), ka, s * 0.14f))
        }
        tubeBuild(canvas, pts, color, a, s * 0.3f, 150, s * 1.4f, 0.55f, 0f, list, pre, post)
    }

    /** ژلهٔ شفاف: لولهٔ نیمه‌شفاف با هستهٔ روشن‌تر در درونش و برق نرم؛ متحرک: ژله مثل ژلهٔ واقعی می‌لرزد. */
    private fun jelly3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        fun rad(d: Float): Float =
            s * 0.58f * (1f + (if (anim) 0.1f * sin(d / (s * 2.2f) - t * 3.2f) else 0.06f * sin(d / (s * 2.2f))))
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> mix(color, Color.WHITE, 0.12f + 0.1f * sin(sp.d[i] / (s * 3f))) }) { _, d, _, o ->
            val r = rad(d)
            o[2] = r
            o[3] = r
        })
        list.add(Strand(12, { _, _ -> lighten(color, 0.5f) }) { _, d, _, o ->
            val r = rad(d) * 0.42f
            o[2] = r
            o[3] = r
        })
        list.add(Strand(4, { _, _ -> Color.WHITE }) { _, d, _, o ->
            val r = rad(d)
            val x = -r * 0.4f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.07f
            o[3] = s * 0.07f
        })
        tubeBuild(canvas, pts, color, (a * 0.8f).toInt(), s * 0.3f, 160, s * 1.1f, 1f, s * 0.9f, list)
    }

    /** خمیربازی دورنگ: دو رشتهٔ چاق و مات که دور هم پیچیده‌اند و ردِ انگشت دارند؛ متحرک: موجِ فشردنِ خمیر. */
    private fun clay3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        for (k in 0..1) {
            val c = if (k == 0) color else lighten(hueShift(color, 160f), 0.15f)
            list.add(Strand(12, { _, _ -> c }) { _, d, _, o ->
                val ph = d / (s * 1.7f) - (if (anim) t * 1.4f else 0f) + k * PI.toFloat()
                val sq = if (anim) 0.14f * sin(d / (s * 2.4f) - t * 3f) else 0f
                val r = s * 0.36f * (1f + 0.07f * sin(d / (s * 0.75f)) + sq)
                o[0] = sin(ph) * s * 0.4f
                o[1] = cos(ph) * s * 0.3f
                o[2] = r
                o[3] = r
            })
        }
        tubeBuild(canvas, pts, color, a, s * 0.22f, 220, s * 1.1f, 0.12f, s * 0.9f, list)
    }

    /**
     * کروم گره‌دارِ رنگین (Y2K): لوله‌ای که مدام تنگ و گشاد می‌شود (مثل زنجیر حباب‌های فلزی)،
     * بازتاب‌های تیز دارد و رنگ فلز در طولش رنگین‌کمانیِ کم‌رنگ می‌شود؛ متحرک: گره‌ها و رنگ‌ها می‌لغزند.
     */
    private fun chrome3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        fun rad(d: Float): Float = s * 0.48f * (0.62f + 0.38f * abs(sin(d / (s * 1.5f) - (if (anim) t * 2f else 0f))))
        val sky = lighten(color, 0.9f)
        val horizon = darken(color, 0.8f)
        val ground = lighten(hueShift(color, -20f), 0.45f)
        val edge = darken(color, 0.7f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i -> hueShift(darken(color, 0.3f), 50f * sin(sp.d[i] / (s * 5f) + t * 0.9f)) }) { _, d, _, o ->
            val r = rad(d)
            o[2] = r
            o[3] = r
        })
        list.add(Strand(4, { _, _ -> sky }) { _, d, _, o ->
            val r = rad(d)
            val x = -r * 0.36f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = r * 0.14f
            o[3] = r * 0.14f
        })
        list.add(Strand(4, { _, _ -> horizon }) { _, d, _, o ->
            val r = rad(d)
            val x = r * 0.06f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = r * 0.11f
            o[3] = r * 0.11f
        })
        list.add(Strand(4, { _, _ -> ground }) { _, d, _, o ->
            val r = rad(d)
            val x = r * 0.5f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = r * 0.14f
            o[3] = r * 0.14f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(4, { _, _ -> edge }) { _, d, _, o ->
                val r = rad(d)
                val x = sign * r * 0.86f
                o[0] = x
                o[1] = surfZ(r, x) * 1.03f
                o[2] = r * 0.1f
                o[3] = r * 0.1f
            })
        }
        tubeBuild(canvas, pts, color, a, s * 0.28f, 190, s * 1.1f, 1f, s * 0.9f, list)
    }

    /** سنگ ریزه‌دار (ترازو): لولهٔ سنگی مات با تکه‌سنگ‌های رنگی ریز روی آن؛ متحرک: ریزه‌ها برق می‌زنند. */
    private fun speckle3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val r = s * 0.55f
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i -> mix(hueShift(color, 6f * sin(sp.d[i] / (s * 3f))), Color.BLACK, 0.1f * hr(i, 1)) }) { _, _, _, o ->
            o[2] = r
            o[3] = r
        })
        val palette = intArrayOf(
            Color.WHITE, darken(color, 0.7f), hueShift(color, 120f), hueShift(color, -120f), lighten(color, 0.6f)
        )
        val twoPi = 2f * PI.toFloat()
        val post: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            for (i in 0 until sp.n) {
                for (k in 0..1) {
                    val id = i * 2 + k
                    val off = (hr(id, 1) - 0.5f) * 2f * r * 0.9f
                    val x = sp.x[i] - sin(sp.ang[i]) * off
                    val y = sp.y[i] + cos(sp.ang[i]) * off
                    val sc = s * (0.05f + 0.07f * hr(id, 2)) * (if (anim) 1f + 0.35f * sin(t * 4f + id) else 1f)
                    val c = palette[(hr(id, 3) * palette.size).toInt().coerceIn(0, palette.size - 1)]
                    Mini3D.draw(canvas, chipMesh, x, y, sc, hr(id, 4) * twoPi, 0.6f, hr(id, 5) * twoPi, c, a, 0.6f)
                }
            }
        }
        tubeBuild(canvas, pts, color, a, s * 0.35f, 160, s * 1.1f, 0.25f, s * 0.9f, list, null, post)
    }

    /** میلهٔ پیچ‌خوردهٔ گرادیانی: میلهٔ چهارگوش که دور خودش می‌پیچد، دو سرش باریک است و رنگش در طول میله می‌چرخد. */
    private fun geo3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        list.add(Strand(4, { sp, i ->
            hueShift(color, 110f * (sp.d[i] / max(sp.total, 1f)) + (if (anim) t * 40f else 0f))
        }) { u, d, _, o ->
            val tp = 0.55f + 0.45f * sin(PI.toFloat() * u)
            val r = s * 0.6f * tp
            o[2] = r
            o[3] = r
            o[4] = d / (s * 2.6f) + (if (anim) t * 1.4f else 0f)
        })
        tubeBuild(canvas, pts, color, a, s * 0.3f, 200, s * 1.1f, 0.55f, s * 0.8f, list)
    }

    /** آبرنگ لایه‌ای: سه لایهٔ شفافِ روی‌هم با عمق کم (هر لایه باریک‌تر و پررنگ‌تر)؛ متحرک: لایه‌ها نفس می‌کشند. */
    private fun wash3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        for (layer in 0..2) {
            val c = mix(color, Color.WHITE, 0.5f - 0.22f * layer)
            list.add(Strand(16, { _, _ -> c }) { _, d, _, o ->
                val br = if (anim) 1f + 0.08f * sin(t * 1.8f + layer * 1.3f + d / (s * 3f)) else 1f
                val wv = 1f + 0.06f * sin(d / (s * 2.1f) + layer * 2f)
                o[1] = layer * s * 0.07f
                o[2] = s * (0.95f - 0.27f * layer) * wv * br
                o[3] = s * 0.05f
            })
        }
        tubeBuild(canvas, pts, color, (a * 0.8f).toInt(), s * 0.4f, 150, s * 1.2f, 0.15f, 0f, list)
    }

    /** برچسب برجسته: حاشیهٔ سفید باد‌کرده با بدنهٔ رنگی روی آن و برق؛ متحرک: برقِ هولوگرافیک روی برچسب می‌لغزد. */
    private fun sticker3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val w = s * 0.95f
        val per = s * 9f
        val list = ArrayList<Strand>()
        list.add(Strand(16, { _, _ -> Color.WHITE }) { _, _, _, o ->
            o[2] = w
            o[3] = s * 0.2f
        })
        list.add(Strand(16, { sp, i ->
            if (anim) {
                val ph = (((sp.d[i] - t * s * 5f) % per) + per) % per
                mix(color, Color.WHITE, 0.6f * bell(ph - per / 2f, s * 1.1f))
            } else color
        }) { _, _, _, o ->
            o[1] = s * 0.12f
            o[2] = w * 0.66f
            o[3] = s * 0.24f
        })
        list.add(Strand(4, { _, _ -> Color.WHITE }) { _, _, _, o ->
            o[0] = -w * 0.25f
            o[1] = s * 0.12f + s * 0.24f * 0.93f
            o[2] = s * 0.08f
            o[3] = s * 0.05f
        })
        tubeBuild(canvas, pts, color, a, s * 0.3f, 170, s * 1.2f, 0.85f, w * 0.9f, list)
    }

    /** قرص نرم (Soft UI): لولهٔ مات و گرد با دو سایهٔ نرم (روشن و تیره)؛ متحرک: مثل دکمه‌ای که نفس می‌کشد. */
    private fun soft3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        fun rad(d: Float): Float = s * 0.62f * (1f + (if (anim) 0.08f * sin(t * 2.2f + d / (s * 3f)) else 0f))
        val list = ArrayList<Strand>()
        list.add(Strand(16, { _, _ -> lighten(color, 0.2f) }) { _, d, _, o ->
            val r = rad(d)
            o[2] = r
            o[3] = r
        })
        val pre: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val path = polyPath(sp.polyline())
            val dd = s * 0.38f
            offsetLayer(canvas, -dd, -dd * 1.1f, path, sPaint(Color.WHITE, (a * 0.85f).toInt(), s * 1.4f, dd))
            offsetLayer(canvas, dd, dd * 1.15f, path, sPaint(darken(color, 0.5f), (a * 0.5f).toInt(), s * 1.4f, dd * 1.1f))
        }
        tubeBuild(canvas, pts, color, a, s * 0.3f, 160, s * 1.1f, 0.2f, 0f, list, pre, null)
    }

    @Suppress("unused")
    private fun angleOf(dx: Float, dy: Float): Float = atan2(dy, dx)
}
