package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * دور دوم قلم‌های «ترند»: ۱۰ خانواده × ۴ نسخه = ۴۰ قلم (مکمل [FreeDesignPensTrend]).
 *
 * ترند روز: شیشهٔ مایع، نیم‌سایه (Halftone)، برش کاغذی، فویل هولوگرافیک.
 * مخصوص اپ فارسی: تذهیب طلایی، کاشی فیروزه‌ای، مرکب نستعلیق، خط نوری.
 * هوشمند: قلم واکنشی (به سرعت/پیچ‌وخم مسیر)، هایلایتر ضربدری (Multiply).
 *
 * شناسه‌ها مثل دور اول: tr2_* / anim_tr2_* / tr3_* / anim_tr3_* (کلیدها با دور اول فرق دارند).
 * اتصال: [FreeDesignPensNature2D] این قلم‌ها را به کاتالوگ اضافه و رسمشان را به [draw] واگذار می‌کند.
 */
object FreeDesignPensTrend2 {

    private enum class Fam { LGLASS, HALF, CUT, HOLO, TAZHIB, TILE, INK, LIGHT, SPEED, MARKER }

    private class Spec(
        val id: String,
        val title: String,
        val color: Int,
        val fam: Fam,
        val d3: Boolean,
        val anim: Boolean
    )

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
        fam(Fam.LGLASS, "liquidglass", 0xFF9BD8FF, 0xFFB2EBF2,
            "شیشهٔ مایع", "Liquid glass", "لولهٔ شیشهٔ مایع", "Liquid glass tube") +
        fam(Fam.HALF, "halftone", 0xFFE91E63, 0xFF3F51B5,
            "نیم‌سایهٔ نقطه‌ای", "Halftone dots", "مهره‌های نیم‌سایه", "Halftone beads") +
        fam(Fam.CUT, "papercut", 0xFFFF7043, 0xFF26A69A,
            "برش کاغذی لایه‌ای", "Layered paper-cut", "برش کاغذی برجسته", "Stacked paper-cut") +
        fam(Fam.HOLO, "holofoil", 0xFFB39DDB, 0xFF80CBC4,
            "فویل هولوگرافیک", "Holographic foil", "روبان هولوگرافیک", "Holographic ribbon") +
        fam(Fam.TAZHIB, "tazhib", 0xFFD4AF37, 0xFFC9A227,
            "تذهیب طلایی", "Golden illumination", "تذهیب طلایی برجسته", "Embossed golden illumination") +
        fam(Fam.TILE, "tile", 0xFF00ACC1, 0xFF1E88E5,
            "کاشی فیروزه‌ای", "Turquoise tile", "کاشی برجستهٔ هفت‌رنگ", "Raised mosaic tile") +
        fam(Fam.INK, "ink", 0xFF212121, 0xFF263238,
            "مرکب نستعلیق", "Nastaliq ink", "مرکب نستعلیق برجسته", "Glossy nastaliq ink") +
        fam(Fam.LIGHT, "lightcalli", 0xFFFFF59D, 0xFFFFE082,
            "خط نوری", "Light calligraphy", "خط نوری با ذرات", "Light trail with motes") +
        fam(Fam.SPEED, "speed", 0xFF00E5FF, 0xFFFF6E40,
            "قلم واکنشی", "Reactive pen", "قلم واکنشی گرم‌وسرد", "Reactive heat tube") +
        fam(Fam.MARKER, "marker", 0xFFFFEB3B, 0xFF76FF03,
            "هایلایتر ضربدری", "Cross-over highlighter", "هایلایتر نیمه‌شفاف", "Translucent highlighter bar")

    val pens: List<DesignPen> = specs.map { DesignPen(it.id, it.title, CARRIER, it.color) }

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        val spec = byId[pen.id] ?: return
        if (pts.isEmpty()) return
        val s = max(size, 2f)
        val a = alpha.coerceIn(0, 255)
        val t = if (!spec.anim) 0f else if (FreeDesignPens.isLive()) FreeDesignPens.animSeconds() else 1.3f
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

    /** برگِ اسلیمی: قطرهٔ کشیده از (x,y) به سمت زاویهٔ ang. */
    private fun leaf(canvas: Canvas, x: Float, y: Float, ang: Float, len: Float, fill: Paint, edge: Paint) {
        val tx = x + cos(ang) * len
        val ty = y + sin(ang) * len
        val mx = (x + tx) / 2f
        val my = (y + ty) / 2f
        val nx = -sin(ang)
        val ny = cos(ang)
        val p = Path()
        p.moveTo(x, y)
        p.quadTo(mx + nx * len * 0.45f, my + ny * len * 0.45f, tx, ty)
        p.quadTo(mx - nx * len * 0.45f, my - ny * len * 0.45f, x, y)
        p.close()
        canvas.drawPath(p, fill)
        canvas.drawPath(p, edge)
    }

    /** اسلیمی: دو برگ در دو سوی مسیر و یک گوی کوچک و پیچکِ ظریف. */
    private fun ornament(
        canvas: Canvas, x: Float, y: Float, ang: Float, half: Float, s: Float,
        fill: Paint, edge: Paint, vine: Paint, sway: Float, id: Int
    ) {
        for (sgn in intArrayOf(-1, 1)) {
            val side = ang + sgn * (PI.toFloat() / 2f)
            val bx = x + cos(side) * half * 0.5f
            val by = y + sin(side) * half * 0.5f
            val la = ang + sgn * (1.1f + sway)
            val len = s * (1.5f + 0.6f * hr(id, 3))
            leaf(canvas, bx, by, la, len, fill, edge)
            canvas.drawCircle(bx + cos(la) * len * 1.12f, by + sin(la) * len * 1.12f, s * 0.1f, fill)
            if (id % 2 == 0) {
                val cp = Path()
                cp.moveTo(bx, by)
                cp.quadTo(bx + cos(la + sgn * 0.9f) * len * 0.9f, by + sin(la + sgn * 0.9f) * len * 0.9f,
                    bx + cos(la + sgn * 1.6f) * len * 0.5f, by + sin(la + sgn * 1.6f) * len * 0.5f)
                canvas.drawPath(cp, vine)
            }
        }
    }

    private fun star8(canvas: Canvas, x: Float, y: Float, r: Float, rot: Float, paint: Paint) {
        val p = Path()
        for (k in 0 until 16) {
            val rr = if (k % 2 == 0) r else r * 0.48f
            val ang = rot + k * PI.toFloat() / 8f
            val px = x + cos(ang) * rr
            val py = y + sin(ang) * rr
            if (k == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        p.close()
        canvas.drawPath(p, paint)
    }

    private fun angleAt(q: List<StrokePoint>, i: Int): Float {
        val j0 = max(0, i - 1)
        val j1 = min(q.size - 1, i + 1)
        return atan2(q[j1].y - q[j0].y, q[j1].x - q[j0].x)
    }

    // ================================================================
    //  دوبعدی (ثابت و متحرک)
    // ================================================================

    private fun draw2D(canvas: Canvas, pts: List<StrokePoint>, fam: Fam, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        when (fam) {
            Fam.LGLASS -> lglass2(canvas, pts, color, s, a, t, anim)
            Fam.HALF -> half2(canvas, pts, color, s, a, t, anim)
            Fam.CUT -> cut2(canvas, pts, color, s, a, t, anim)
            Fam.HOLO -> holo2(canvas, pts, color, s, a, t, anim)
            Fam.TAZHIB -> tazhib2(canvas, pts, color, s, a, t, anim)
            Fam.TILE -> tile2(canvas, pts, color, s, a, t, anim)
            Fam.INK -> ink2(canvas, pts, color, s, a, t, anim)
            Fam.LIGHT -> light2(canvas, pts, color, s, a, t, anim)
            Fam.SPEED -> speed2(canvas, pts, color, s, a, t, anim)
            Fam.MARKER -> marker2(canvas, pts, color, s, a, t, anim)
        }
    }

    /** شیشهٔ مایع: لبهٔ شیشه نور را می‌شکند (حاشیهٔ قرمز و آبی جدا از هم)، لبهٔ داخلی عدسی دارد؛ متحرک: شکستِ نور موج می‌زند. */
    private fun lglass2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.9f
        val wob = if (anim) sin(t * 2f) * s * 0.05f else 0f
        val body = sPaint(Color.WHITE, (a * 0.12f).toInt(), w)
        canvas.drawPath(path, body)
        canvas.drawPath(path, sPaint(color, (a * 0.16f).toInt(), w * 0.92f))
        val outline = outlineOf(path, body)
        offsetLayer(canvas, -s * 0.07f - wob, 0f, outline, sPaint(0xFFFF5252.toInt(), (a * 0.4f).toInt(), s * 0.1f))
        offsetLayer(canvas, s * 0.07f + wob, 0f, outline, sPaint(0xFF40C4FF.toInt(), (a * 0.4f).toInt(), s * 0.1f))
        canvas.drawPath(outline, sPaint(Color.WHITE, (a * 0.85f).toInt(), max(1.2f, s * 0.1f)))
        val inner = outlineOf(path, sPaint(Color.WHITE, 255, w * 0.72f))
        canvas.drawPath(inner, sPaint(Color.WHITE, (a * 0.3f).toInt(), max(1f, s * 0.06f)))
        offsetLayer(canvas, -w * 0.2f, -w * 0.28f, path, sPaint(Color.WHITE, (a * 0.6f).toInt(), w * 0.2f, w * 0.06f))
        if (anim) {
            val sheen = sPaint(Color.WHITE, (a * 0.4f).toInt(), w * 0.5f, w * 0.2f)
            sheen.pathEffect = DashPathEffect(floatArrayOf(w, w * 5f), -t * w * 3f)
            canvas.save()
            canvas.clipPath(outline)
            canvas.drawPath(path, sheen)
            canvas.restore()
        }
    }

    /** نیم‌سایه: سه ردیف نقطهٔ چاپی که از درشت به ریز می‌روند، با لکهٔ ناهم‌ترازِ چاپ؛ متحرک: موج روی نقطه‌ها می‌دود. */
    private fun half2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val len = FreeDesignPens.pathLength(pts)
        val q = FreeDesignPens.sample(pts, max(s * 0.62f, len / 220f))
        val n = q.size
        if (n < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, s * 0.6f, fPaint(color, a))
            return
        }
        val dotA = fPaint(color, a)
        val dotB = fPaint(hueShift(color, 150f), (a * 0.55f).toInt())
        for (i in 0 until n) {
            val j0 = max(0, i - 1)
            val j1 = min(n - 1, i + 1)
            val dx = q[j1].x - q[j0].x
            val dy = q[j1].y - q[j0].y
            val d = hypot(dx, dy)
            val nx = if (d < 1e-3f) 0f else -dy / d
            val ny = if (d < 1e-3f) 1f else dx / d
            val u = i / (n - 1f)
            for (row in -1..1) {
                val g = (1f - 0.75f * u) * (1f - 0.28f * abs(row))
                val pulse = if (anim) 0.78f + 0.22f * sin(t * 3f - i * 0.55f + row) else 1f
                val r = s * 0.34f * g * pulse
                val cx = q[i].x + nx * row * s * 0.62f
                val cy = q[i].y + ny * row * s * 0.62f
                canvas.drawCircle(cx + s * 0.1f, cy + s * 0.1f, r, dotB)
                canvas.drawCircle(cx, cy, r, dotA)
            }
        }
    }

    /** برش کاغذی: سه لایهٔ کاغذ رنگی روی هم با سایهٔ نرم بین لایه‌ها؛ متحرک: لایه‌ها با پارالاکس کمی جابه‌جا می‌شوند. */
    private fun cut2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 2.2f
        for (layer in 0..2) {
            val wd = w * (1f - 0.3f * layer)
            val par = if (anim) sin(t * 1.5f + layer * 1.4f) * s * 0.15f else 0f
            val c = hueShift(lighten(color, 0.1f * layer), 22f * layer)
            offsetLayer(canvas, par, s * 0.22f, path, sPaint(Color.BLACK, (a * 0.26f).toInt(), wd, s * 0.16f))
            offsetLayer(canvas, par, 0f, path, sPaint(c, a, wd))
            offsetLayer(canvas, par, -s * 0.05f, path, sPaint(lighten(c, 0.35f), (a * 0.45f).toInt(), max(1f, s * 0.08f)))
        }
    }

    /** فویل هولوگرافیک: گرادیان رنگین‌کمانیِ پاستلی با براق‌های ریز؛ متحرک: رنگ‌ها می‌چرخند و ستاره‌ها چشمک می‌زنند. */
    private fun holo2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.8f
        val b = RectF()
        path.computeBounds(b, true)
        val hue0 = if (anim) t * 60f else 20f
        val colors = IntArray(7) { i ->
            mix(Color.HSVToColor(floatArrayOf((hue0 + i * 55f) % 360f, 0.38f, 1f)), color, 0.18f)
        }
        val body = sPaint(color, a, w)
        if (b.width() + b.height() > 2f) {
            body.shader = LinearGradient(b.left, b.top, b.right, b.bottom, colors, null, Shader.TileMode.MIRROR)
        }
        canvas.drawPath(path, body)
        offsetLayer(canvas, -w * 0.12f, -w * 0.2f, path, sPaint(Color.WHITE, (a * 0.5f).toInt(), w * 0.2f, w * 0.06f))
        val st = FreeDesignPens.sample(pts, s * 2.4f)
        for ((i, p) in st.withIndex()) {
            if (hr(i, 2) < 0.5f) continue
            val k = if (anim) 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 4f + i * 2.1f)) else 0.8f
            sparkle(canvas, p.x + (hr(i, 3) - 0.5f) * w * 0.6f, p.y + (hr(i, 4) - 0.5f) * w * 0.6f, s * 0.28f * k, colors[i % 7], a)
        }
    }

    /** تذهیب طلایی: خط طلاییِ گرادیانی با لبهٔ تیره‌تر و اسلیمی (برگ، گوی و پیچک) در دو سوی آن؛ متحرک: برگ‌ها تاب می‌خورند و زر برق می‌زند. */
    private fun tazhib2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.3f
        val light = lighten(color, 0.45f)
        val dark = darken(color, 0.45f)
        val b = RectF()
        path.computeBounds(b, true)
        val body = sPaint(color, a, w)
        if (b.width() + b.height() > 2f) {
            body.shader = LinearGradient(
                b.left, b.top, b.right, b.bottom,
                intArrayOf(dark, light, color, light, dark), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(path, sPaint(dark, a, w + s * 0.28f))
        canvas.drawPath(path, body)
        offsetLayer(canvas, 0f, -w * 0.18f, path, sPaint(lighten(color, 0.8f), (a * 0.6f).toInt(), w * 0.22f))
        val fill = fPaint(color, a)
        val edge = sPaint(dark, a, max(1f, s * 0.06f))
        val vine = sPaint(color, a, max(1f, s * 0.1f))
        val q = FreeDesignPens.sample(pts, s * 5f)
        for (i in 1 until q.size - 1) {
            val sway = if (anim) sin(t * 2f + i) * 0.18f else 0f
            ornament(canvas, q[i].x, q[i].y, angleAt(q, i), w, s, fill, edge, vine, sway, i)
        }
        if (anim) {
            val shine = sPaint(Color.WHITE, (a * 0.7f).toInt(), w * 0.3f, w * 0.1f)
            shine.pathEffect = DashPathEffect(floatArrayOf(w, w * 8f), -t * w * 4f)
            canvas.drawPath(path, shine)
        }
    }

    /** کاشی فیروزه‌ای: نوار کاشی با لبهٔ لاجوردی و ستارهٔ هشت‌پر (گره‌چینی) در طول آن؛ متحرک: ستاره‌ها آرام می‌چرخند. */
    private fun tile2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 1.9f
        canvas.drawPath(path, sPaint(darken(hueShift(color, 25f), 0.35f), a, w + s * 0.3f))
        canvas.drawPath(path, sPaint(color, a, w))
        canvas.drawPath(path, sPaint(lighten(color, 0.55f), a, w * 0.8f))
        canvas.drawPath(path, sPaint(color, a, w * 0.7f))
        val q = FreeDesignPens.sample(pts, w * 1.15f)
        val white = fPaint(Color.WHITE, (a * 0.92f).toInt())
        val gold = fPaint(0xFFFFC107.toInt(), a)
        val navy = fPaint(darken(hueShift(color, 25f), 0.35f), a)
        for ((i, p) in q.withIndex()) {
            val rot = (if (anim) t * 0.8f else 0f) + (i % 2) * PI.toFloat() / 8f
            val r = w * 0.4f
            star8(canvas, p.x, p.y, r, rot, if (i % 2 == 0) white else gold)
            canvas.drawCircle(p.x, p.y, r * 0.22f, if (i % 2 == 0) gold else navy)
        }
    }

    /** مرکب نستعلیق: پهنای ضربه با زاویهٔ قلم‌نی (نوکِ پهن) تغییر می‌کند و مرکب کمی پخش می‌شود؛ متحرک: برقِ مرطوبِ مرکب می‌لغزد. */
    private fun ink2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val len = FreeDesignPens.pathLength(pts)
        val q = FreeDesignPens.sample(pts, max(s * 0.4f, len / 260f))
        val n = q.size
        val path = pathOf(pts)
        canvas.drawPath(path, sPaint(color, (a * (if (anim) 0.14f + 0.06f * sin(t * 1.4f) else 0.18f)).toInt(), s * 1.5f, s * 0.45f))
        if (n < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, s * 0.7f, fPaint(color, a))
            return
        }
        val nib = 0.8f
        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        fp.style = Paint.Style.FILL_AND_STROKE
        fp.strokeWidth = 0.8f
        fp.color = color
        fp.alpha = a
        var prev = s * 0.6f
        for (i in 1 until n) {
            val dx = q[i].x - q[i - 1].x
            val dy = q[i].y - q[i - 1].y
            val d = hypot(dx, dy)
            if (d < 0.01f) continue
            val ang = atan2(dy, dx)
            val taper = min(1f, min(i / 4f, (n - 1 - i) / 4f + 0.25f))
            val target = s * (0.3f + 1.35f * abs(sin(ang - nib))) * taper
            val cur = prev * 0.6f + target * 0.4f
            val nx = -dy / d
            val ny = dx / d
            val quad = Path()
            quad.moveTo(q[i - 1].x + nx * prev / 2f, q[i - 1].y + ny * prev / 2f)
            quad.lineTo(q[i].x + nx * cur / 2f, q[i].y + ny * cur / 2f)
            quad.lineTo(q[i].x - nx * cur / 2f, q[i].y - ny * cur / 2f)
            quad.lineTo(q[i - 1].x - nx * prev / 2f, q[i - 1].y - ny * prev / 2f)
            quad.close()
            canvas.drawPath(quad, fp)
            prev = cur
        }
        val last = q[n - 1]
        canvas.drawCircle(last.x, last.y, s * 0.5f, fPaint(color, a))
        canvas.drawCircle(last.x, last.y, s * 0.5f, sPaint(darken(lighten(color, 0.2f), 0.3f), (a * 0.5f).toInt(), max(1f, s * 0.08f)))
        val wet = sPaint(Color.WHITE, (a * 0.2f).toInt(), s * 0.22f)
        wet.pathEffect = DashPathEffect(floatArrayOf(s * 2f, s * 7f), -(if (anim) t * s * 6f else s * 3f))
        canvas.drawPath(path, wet)
    }

    /** خط نوری: هستهٔ داغ و هالهٔ چندلایه با ذرات نور و پرتوهای ریز (عکاسی با نور)؛ متحرک: ذرات بالا می‌روند و چشمک می‌زنند. */
    private fun light2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val k = if (anim) 0.8f + 0.2f * sin(t * 2.6f) else 1f
        canvas.drawPath(path, sPaint(color, (a * 0.12f * k).toInt(), s * 3.4f, s * 1.4f))
        canvas.drawPath(path, sPaint(color, (a * 0.22f * k).toInt(), s * 2.1f, s * 0.9f))
        canvas.drawPath(path, sPaint(lighten(color, 0.45f), a, s * 0.7f, s * 0.2f))
        canvas.drawPath(path, sPaint(lighten(color, 0.85f), a, s * 0.3f))
        canvas.drawPath(path, sPaint(Color.WHITE, a, s * 0.12f))
        val q = FreeDesignPens.sample(pts, s * 1.8f)
        val mote = fPaint(lighten(color, 0.7f), (a * 0.85f).toInt())
        val ray = sPaint(lighten(color, 0.6f), (a * 0.5f).toInt(), max(1f, s * 0.07f))
        for ((i, p) in q.withIndex()) {
            val rise = if (anim) ((t * 0.35f + hr(i, 1)) % 1f) * s * 2.6f else hr(i, 1) * s * 1.2f
            val tw = if (anim) 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 5f + i * 1.7f)) else 1f
            val mx = p.x + (hr(i, 2) - 0.5f) * s * 2.2f
            val my = p.y + (hr(i, 3) - 0.5f) * s * 1.6f - rise
            canvas.drawCircle(mx, my, s * (0.05f + 0.07f * hr(i, 4)) * tw, mote)
            if (hr(i, 5) > 0.82f) canvas.drawLine(p.x, p.y, p.x + (hr(i, 6) - 0.5f) * s * 3f, p.y - s * (0.8f + hr(i, 7) * 1.6f), ray)
        }
    }

    /** قلم واکنشی: هرچه دست سریع‌تر برود خط باریک‌تر، داغ‌تر (رنگ می‌چرخد) و درخشان‌تر می‌شود؛ متحرک: جرقه‌ها و ضربان نور. */
    private fun speed2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val n = pts.size
        if (n < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, s * 0.9f, fPaint(color, a))
            return
        }
        val path = pathOf(pts)
        val pulse = if (anim) 0.7f + 0.3f * sin(t * 3f) else 1f
        canvas.drawPath(path, sPaint(hueShift(color, 45f), (a * 0.18f * pulse).toInt(), s * 2.8f, s * 1.1f))
        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        fp.style = Paint.Style.FILL_AND_STROKE
        fp.strokeWidth = 0.8f
        var prevW = s * 1.6f
        for (i in 1 until n) {
            val dx = pts[i].x - pts[i - 1].x
            val dy = pts[i].y - pts[i - 1].y
            val d = hypot(dx, dy)
            if (d < 0.01f) continue
            val speedK = (d / (s * 2.2f)).coerceIn(0f, 1.5f)
            val kk = min(speedK, 1f)
            val cur = prevW * 0.7f + s * (2.0f - 1.3f * kk) * 0.3f
            val nx = -dy / d
            val ny = dx / d
            val quad = Path()
            quad.moveTo(pts[i - 1].x + nx * prevW / 2f, pts[i - 1].y + ny * prevW / 2f)
            quad.lineTo(pts[i].x + nx * cur / 2f, pts[i].y + ny * cur / 2f)
            quad.lineTo(pts[i].x - nx * cur / 2f, pts[i].y - ny * cur / 2f)
            quad.lineTo(pts[i - 1].x - nx * prevW / 2f, pts[i - 1].y - ny * prevW / 2f)
            quad.close()
            fp.color = mix(color, hueShift(color, 90f), kk)
            fp.alpha = a
            canvas.drawPath(quad, fp)
            if (anim && speedK > 0.8f && hr(i, 1) > 0.5f) {
                val ang = sin(t * 8f + i)
                canvas.drawCircle(pts[i].x + nx * cur * (0.6f + ang * 0.4f), pts[i].y + ny * cur * (0.6f + ang * 0.4f), s * 0.1f, fPaint(Color.WHITE, a))
            }
            prevW = cur
        }
    }

    /** هایلایترِ ضربدری: نوک تخت و نیمه‌شفاف که با حالت Multiply روی رنگ‌های زیرش می‌نشیند؛ هرجا دو ضربه ضربدر شوند تیره‌تر می‌شود. */
    private fun marker2(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val path = pathOf(pts)
        val w = s * 2.6f
        if (anim) {
            canvas.drawPath(path, sPaint(color, (a * (0.2f + 0.1f * sin(t * 3f))).toInt(), w * 1.25f, s * 0.8f))
        }
        val mp = sPaint(color, (a * 0.6f).toInt(), w)
        mp.strokeCap = Paint.Cap.SQUARE
        mp.strokeJoin = Paint.Join.BEVEL
        mp.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        canvas.drawPath(path, mp)
        val edge = sPaint(darken(color, 0.25f), (a * 0.3f).toInt(), max(1f, s * 0.08f))
        edge.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        canvas.drawPath(outlineOf(path, mp), edge)
    }

    // ================================================================
    //  سه‌بعدی (ثابت و متحرک)
    // ================================================================

    private class Strand(
        val sides: Int,
        val tint: ((FreeDesignTube3D.Spine, Int) -> Int)?,
        val ring: (FreeDesignTube3D.Spine, Int, Float, Float, Float, FloatArray) -> Unit
    )

    private val dotMesh: Mini3D.Mesh by lazy { Mini3D.sphere(1f, 0f, 10) }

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
            val m = FreeDesignTube3D.tube(sp, st.sides, half, colorAt = colorFn) { i, u, d, ang, o -> st.ring(sp, i, u, d, ang, o) }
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
            Fam.LGLASS -> lglass3(canvas, pts, color, s, a, t, anim)
            Fam.HALF -> half3(canvas, pts, color, s, a, t, anim)
            Fam.CUT -> cut3(canvas, pts, color, s, a, t, anim)
            Fam.HOLO -> holo3(canvas, pts, color, s, a, t, anim)
            Fam.TAZHIB -> tazhib3(canvas, pts, color, s, a, t, anim)
            Fam.TILE -> tile3(canvas, pts, color, s, a, t, anim)
            Fam.INK -> ink3(canvas, pts, color, s, a, t, anim)
            Fam.LIGHT -> light3(canvas, pts, color, s, a, t, anim)
            Fam.SPEED -> speed3(canvas, pts, color, s, a, t, anim)
            Fam.MARKER -> marker3(canvas, pts, color, s, a, t, anim)
        }
    }

    /** لولهٔ شیشهٔ مایع: شفاف، با دو رگهٔ قرمز و آبیِ شکست نور در لبه‌ها و برق بزرگ؛ متحرک: موجِ شعاع. */
    private fun lglass3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        fun rad(d: Float): Float = s * 0.6f * (1f + (if (anim) 0.1f * sin(d / (s * 2.5f) - t * 3f) else 0f))
        val list = ArrayList<Strand>()
        list.add(Strand(16, { _, _ -> lighten(color, 0.45f) }) { _, _, _, d, _, o ->
            val r = rad(d)
            o[2] = r
            o[3] = r
        })
        for (sign in intArrayOf(-1, 1)) {
            val c = if (sign < 0) 0xFFFF5252.toInt() else 0xFF40C4FF.toInt()
            list.add(Strand(4, { _, _ -> c }) { _, _, _, d, _, o ->
                val r = rad(d)
                val x = sign * r * 0.92f
                o[0] = x
                o[1] = surfZ(r, x) * 1.02f
                o[2] = s * 0.06f
                o[3] = s * 0.06f
            })
        }
        list.add(Strand(6, { _, _ -> Color.WHITE }) { _, _, _, d, _, o ->
            val r = rad(d)
            val x = -r * 0.35f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = r * 0.16f
            o[3] = r * 0.08f
        })
        tubeBuild(canvas, pts, color, (a * 0.55f).toInt(), s * 0.3f, 160, s * 1.1f, 1f, s * 0.9f, list)
    }

    /** مهره‌های نیم‌سایه: سه ردیف گوی که از درشت به ریز می‌روند؛ متحرک: موج روی اندازه‌ها. */
    private fun half3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val sp = FreeDesignTube3D.spine(pts, max(s * 0.9f, 2f), 120, s * 1.2f) ?: return
        val pp = sp.polyline()
        if (pp.size >= 4) {
            canvas.save()
            canvas.translate(s * 0.1f, s * 0.4f)
            canvas.drawPath(polyPath(pp), sPaint(Color.BLACK, (a * 0.14f).toInt(), s * 1.6f, s * 0.3f))
            canvas.restore()
        }
        val n = sp.n
        for (i in 0 until n) {
            val u = if (n <= 1) 0f else i / (n - 1f)
            for (row in -1..1) {
                val g = (1f - 0.75f * u) * (1f - 0.25f * abs(row))
                val pulse = if (anim) 0.78f + 0.22f * sin(t * 3f - i * 0.55f + row) else 1f
                val r = s * 0.4f * g * pulse
                val x = sp.x[i] - sin(sp.ang[i]) * row * s * 0.8f
                val y = sp.y[i] + cos(sp.ang[i]) * row * s * 0.8f
                val c = if (row == 0) color else hueShift(color, 40f * row)
                Mini3D.draw(canvas, dotMesh, x, y, r, 0f, 0f, 0f, c, a, 0.8f)
            }
        }
    }

    /** برش کاغذی برجسته: سه ورق کاغذ رنگی که با فاصلهٔ کم روی هم نشسته‌اند و سایه می‌اندازند؛ متحرک: ورق‌ها لغزش کوچک دارند. */
    private fun cut3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        for (layer in 0..2) {
            val c = hueShift(lighten(color, 0.1f * layer), 22f * layer)
            list.add(Strand(8, { _, _ -> c }) { _, _, _, _, _, o ->
                o[0] = if (anim) sin(t * 1.5f + layer * 1.4f) * s * 0.12f else 0f
                o[1] = layer * s * 0.14f
                o[2] = s * (0.95f - 0.27f * layer)
                o[3] = s * 0.06f
            })
        }
        tubeBuild(canvas, pts, color, a, s * 0.4f, 150, s * 1.2f, 0.1f, s * 1.0f, list)
    }

    /** روبان هولوگرافیک: نوار پهن و نازکِ پیچ‌خورده که رنگش با زاویه عوض می‌شود؛ متحرک: پیچ و رنگ می‌لغزند. */
    private fun holo3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val h = ((sp.d[i] / (s * 4f)) * 40f + (if (anim) t * 60f else 20f)) % 360f
            mix(Color.HSVToColor(floatArrayOf(h, 0.38f, 1f)), color, 0.18f)
        }) { _, _, _, d, _, o ->
            o[2] = s * 0.8f
            o[3] = s * 0.14f
            o[4] = d / (s * 6f) + (if (anim) t * 0.8f else 0f)
        })
        tubeBuild(canvas, pts, color, a, s * 0.3f, 190, s * 1.1f, 1f, s * 0.8f, list)
    }

    /** تذهیب طلایی برجسته: نوار زر با برق‌های متحرک و برگ‌های اسلیمی روی آن. */
    private fun tazhib3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val light = lighten(color, 0.5f)
        val dark = darken(color, 0.45f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val b = if (anim) bell((((sp.d[i] - t * s * 5f) % (s * 8f)) + s * 8f) % (s * 8f) - s * 4f, s * 1.2f)
            else 0.5f + 0.5f * sin(sp.d[i] / (s * 2f))
            mix(darken(color, 0.1f), light, 0.55f * b)
        }) { _, _, _, _, _, o ->
            o[2] = s * 0.4f
            o[3] = s * 0.28f
        })
        val fill = fPaint(color, a)
        val edge = sPaint(dark, a, max(1f, s * 0.06f))
        val vine = sPaint(color, a, max(1f, s * 0.1f))
        val post: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val gap = s * 5f
            var next = gap
            var k = 0
            for (i in 0 until sp.n) {
                if (sp.d[i] >= next) {
                    next += gap
                    k++
                    val sway = if (anim) sin(t * 2f + k) * 0.18f else 0f
                    ornament(canvas, sp.x[i], sp.y[i], sp.ang[i], s * 0.8f, s, fill, edge, vine, sway, k)
                }
            }
        }
        tubeBuild(canvas, pts, color, a, s * 0.28f, 170, s * 2.4f, 1f, s * 0.7f, list, null, post)
    }

    /** کاشی برجسته: نوار ضخیم با لبهٔ لاجوردی و ستارهٔ هشت‌پر روی آن؛ متحرک: ستاره‌ها می‌چرخند. */
    private fun tile3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val navy = darken(hueShift(color, 25f), 0.35f)
        val w = s * 0.9f
        val list = ArrayList<Strand>()
        list.add(Strand(12, { _, _ -> color }) { _, _, _, _, _, o ->
            o[2] = w
            o[3] = s * 0.2f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> navy }) { _, _, _, _, _, o ->
                o[0] = sign * w * 0.97f
                o[1] = s * 0.1f
                o[2] = s * 0.1f
                o[3] = s * 0.14f
            })
        }
        val white = fPaint(Color.WHITE, (a * 0.92f).toInt())
        val gold = fPaint(0xFFFFC107.toInt(), a)
        val post: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val gap = w * 1.15f
            var next = gap * 0.5f
            var k = 0
            for (i in 0 until sp.n) {
                if (sp.d[i] >= next) {
                    next += gap
                    k++
                    val rot = (if (anim) t * 0.8f else 0f) + (k % 2) * PI.toFloat() / 8f
                    star8(canvas, sp.x[i], sp.y[i] - s * 0.12f, w * 0.4f, rot, if (k % 2 == 0) white else gold)
                }
            }
        }
        tubeBuild(canvas, pts, color, a, s * 0.28f, 170, s * 1.2f, 0.8f, w * 0.8f, list, null, post)
    }

    /** مرکب نستعلیق برجسته: نوارِ مرکب با پهنای وابسته به زاویهٔ قلم‌نی و برقِ مرطوب؛ متحرک: برق روی مرکب می‌لغزد. */
    private fun ink3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val per = s * 9f
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val b = if (anim) bell((((sp.d[i] - t * s * 5f) % per) + per) % per - per / 2f, s * 1.1f) else 0.25f
            mix(color, Color.WHITE, 0.3f * b)
        }) { _, _, _, _, ang, o ->
            val ra = s * (0.25f + 0.9f * abs(sin(ang - 0.8f)))
            o[2] = ra
            o[3] = ra * 0.5f
        })
        tubeBuild(canvas, pts, color, a, s * 0.3f, 200, s * 1.2f, 1f, s * 0.7f, list)
    }

    /** خط نوری با ذرات: لولهٔ باریکِ درخشان با هالهٔ نور، ذرات و پرتو؛ متحرک: ذرات بالا می‌روند. */
    private fun light3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val k = if (anim) 0.8f + 0.2f * sin(t * 2.6f) else 1f
        val r = s * 0.22f
        val list = ArrayList<Strand>()
        list.add(Strand(10, { _, _ -> lighten(color, 0.6f) }) { _, _, _, _, _, o ->
            o[2] = r
            o[3] = r
        })
        val pre: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val path = polyPath(sp.polyline())
            canvas.drawPath(path, sPaint(color, (a * 0.12f * k).toInt(), s * 3.4f, s * 1.4f))
            canvas.drawPath(path, sPaint(color, (a * 0.22f * k).toInt(), s * 2.1f, s * 0.9f))
        }
        val mote = fPaint(lighten(color, 0.7f), (a * 0.85f).toInt())
        val post: (FreeDesignTube3D.Spine) -> Unit = { sp ->
            val path = polyPath(sp.polyline())
            canvas.drawPath(path, sPaint(Color.WHITE, a, s * 0.1f))
            for (i in 0 until sp.n) {
                if (hr(i, 8) < 0.45f) continue
                val rise = if (anim) ((t * 0.35f + hr(i, 1)) % 1f) * s * 2.6f else hr(i, 1) * s * 1.2f
                val tw = if (anim) 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 5f + i * 1.7f)) else 1f
                canvas.drawCircle(
                    sp.x[i] + (hr(i, 2) - 0.5f) * s * 2.2f, sp.y[i] + (hr(i, 3) - 0.5f) * s * 1.6f - rise,
                    s * (0.05f + 0.07f * hr(i, 4)) * tw, mote
                )
            }
        }
        tubeBuild(canvas, pts, color, a, s * 0.4f, 150, s * 1.5f, 0.6f, 0f, list, pre, post)
    }

    /** قلم واکنشی گرم‌وسرد: روی پیچ‌های تند لوله باریک و داغ (رنگ می‌چرخد) و روی مسیر صاف پهن و خنک است؛ متحرک: ضربان. */
    private fun speed3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        fun cv(sp: FreeDesignTube3D.Spine, i: Int): Float {
            var d = sp.ang[min(sp.n - 1, i + 1)] - sp.ang[max(0, i - 1)]
            while (d > PI.toFloat()) d -= 2f * PI.toFloat()
            while (d < -PI.toFloat()) d += 2f * PI.toFloat()
            return (abs(d) / 0.9f).coerceIn(0f, 1f)
        }
        val list = ArrayList<Strand>()
        list.add(Strand(14, { sp, i -> mix(color, hueShift(color, 90f), cv(sp, i)) }) { sp, i, _, d, _, o ->
            val pulse = if (anim) 1f + 0.08f * sin(d / (s * 2f) - t * 4f) else 1f
            val r = s * (0.62f - 0.34f * cv(sp, i)) * pulse
            o[2] = r
            o[3] = r
        })
        tubeBuild(canvas, pts, color, a, s * 0.28f, 190, s * 1.1f, 0.9f, s * 0.8f, list)
    }

    /** هایلایتر نیمه‌شفاف: نوار تخت و شفاف که ضربه‌های زیرش دیده می‌شوند و روی هم دو لایه تیره‌تر می‌شوند؛ متحرک: درخششِ فسفری. */
    private fun marker3(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int, t: Float, anim: Boolean) {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { _, _ -> color }) { _, _, _, _, _, o ->
            o[2] = s * 1.2f
            o[3] = s * 0.12f
        })
        val pre: ((FreeDesignTube3D.Spine) -> Unit)? = if (anim) { sp ->
            canvas.drawPath(polyPath(sp.polyline()), sPaint(color, (a * (0.18f + 0.1f * sin(t * 3f))).toInt(), s * 3f, s * 1.1f))
        } else null
        tubeBuild(canvas, pts, color, (a * 0.55f).toInt(), s * 0.35f, 160, s * 1.4f, 0.3f, 0f, list, pre, null)
    }
}
