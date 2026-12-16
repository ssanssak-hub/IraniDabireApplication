package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * قلم‌های «سطوح تاریخی» برای طراحی آزاد (دوبعدی، ثابت و متحرک):
 *
 *  - قلم‌نی تخت با زاویهٔ نوک (۳۰°، ۴۵°، ۶۰°): ضخامت خط از روی زاویهٔ حرکت نسبت به نوک ساخته می‌شود،
 *    نه از روی سرعت؛ هر نقطه یک پاره‌خط نوک است و مسیر، سطح جاروشده را می‌سازد (مدل فیزیکی نوک تخت)
 *  - قلم‌موی فشاری (پهلوی): ضخامت از فشار انگشت/قلم نوری؛ اگر دستگاه فشار نمی‌دهد از سرعت ساخته می‌شود
 *  - قلم میخی هوشمند: روی مسیر، میخِ گوه‌ای می‌گذارد؛ زاویه به مضرب ۱۵° قفل می‌شود و طول و پهنای سر
 *    از طول حرکت و فشار می‌آید، یعنی با عوض شدن زاویه شکل میخ هم عوض می‌شود
 *  - حکاکی روی سنگ، برجسته‌سازی کتیبه، گِل نرم، موم، پاپیروس و چرم (داغ‌زنی)
 *
 * این فایل به فایل‌های بزرگ کاتالوگ دست نمی‌زند: همان راه [FreeDesignPensTrendDock] را می‌رود؛ یعنی قلم‌ها با نوع حامل
 * [PenKind.WIND_LEAVES] به کاتالوگ می‌آیند و [FreeDesignPensNature2D.draw] بر اساس شناسه آن‌ها را به اینجا می‌فرستد.
 * شناسهٔ متحرک‌ها با anim_ شروع می‌شود تا در تب «دوبعدی متحرک» بیایند؛ بقیه در تب «دوبعدی ثابت» هستند.
 */
object FreeDesignPensAncient {

    private val CARRIER = PenKind.WIND_LEAVES

    private enum class Fam { REED, BRUSH, WEDGE, CARVE, EMBOSS, CLAY, WAX, PAPYRUS, LEATHER }

    private class Spec(
        val id: String,
        val fam: Fam,
        val fa: String,
        val en: String,
        val color: Long,
        val angle: Float = 0f,
        val anim: Boolean = false
    )

    private val specs: List<Spec> = listOf(
        Spec("reed_nib_30", Fam.REED, "قلم نی ۳۰° (نوک تخت)", "Reed nib 30° (flat)", 0xFF212121, 30f),
        Spec("reed_nib_45", Fam.REED, "قلم نی ۴۵° (نوک تخت)", "Reed nib 45° (flat)", 0xFF1A237E, 45f),
        Spec("reed_nib_60", Fam.REED, "قلم نی ۶۰° (نوک تخت)", "Reed nib 60° (flat)", 0xFF3E2723, 60f),
        Spec("brush_pressure", Fam.BRUSH, "قلم‌موی فشاری (پهلوی)", "Pressure brush (Pahlavi)", 0xFF2B2118),
        Spec("cuneiform_wedge", Fam.WEDGE, "قلم میخی هوشمند (گوه‌ای)", "Smart cuneiform wedge", 0xFF8D6E4C),
        Spec("stone_carve", Fam.CARVE, "قلم حکاکی روی سنگ", "Stone carving", 0xFF4A4642),
        Spec("stone_emboss", Fam.EMBOSS, "قلم برجسته‌سازی کتیبه", "Inscription relief", 0xFFB8AFA0),
        Spec("clay_press", Fam.CLAY, "قلم روی گِل نرم", "Soft clay", 0xFF8D5B3A),
        Spec("wax_stylus", Fam.WAX, "قلم روی موم", "Wax tablet stylus", 0xFF5D4037),
        Spec("papyrus_reed", Fam.PAPYRUS, "نی روی پاپیروس", "Reed on papyrus", 0xFF2E2A24, 45f),
        Spec("leather_brand", Fam.LEATHER, "قلم روی چرم (داغ‌زنی)", "Leather branding", 0xFF3E2216),
        Spec("anim_stone_carve_gold", Fam.CARVE, "متحرک: حکاکی با نور زرین", "Animated: Gold-lit carving", 0xFFFFC107, 0f, true),
        Spec("anim_cuneiform_ember", Fam.WEDGE, "متحرک: میخی اخگری", "Animated: Ember cuneiform", 0xFFFF7043, 0f, true)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    /** قلم‌های افزوده به کاتالوگ (از راه FreeDesignPensNature2D.pens). */
    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t(it.fa, it.en), CARRIER, it.color.toInt())
    }

    fun owns(id: String): Boolean = byId.containsKey(id)

    // ======================= ابزارهای کوچک =======================

    private fun opaque(c: Int): Int = c or (0xFF shl 24)

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    private fun mix(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /** نویز قطعی (بدون Random) تا هر بار بازرسم شکل ضربه عوض نشود. */
    private fun hash(i: Int, s: Int): Float {
        var h = i * 374761393 + s * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    /** نویز مقداری یک‌بعدی و هموار. */
    private fun vnoise(x: Float, s: Int): Float {
        val i = floor(x).toInt()
        val f = x - i
        val u = f * f * (3f - 2f * f)
        return hash(i, s) * (1f - u) + hash(i + 1, s) * u
    }

    // ======================= هندسهٔ ضربه + فشار =======================

    private class Geo(
        val n: Int,
        val x: FloatArray,
        val y: FloatArray,
        val ang: FloatArray,
        val cum: FloatArray,
        val pr: FloatArray
    )

    /**
     * فشار مؤثر هر نقطه. اگر دستگاه فشار واقعی می‌دهد (قلم نوری یا صفحه‌ای که فشار گزارش می‌کند) همان استفاده می‌شود؛
     * اگر فشار ثابت است (انگشت روی بیشتر گوشی‌ها) فشار از سرعت ساخته می‌شود: آهسته = سنگین‌تر.
     */
    private fun geo(src: List<StrokePoint>): Geo {
        val pts = if (src.size >= 2) src else listOf(
            src[0], StrokePoint(src[0].x + 0.4f, src[0].y, src[0].t, src[0].pressure)
        )
        val n = pts.size
        val x = FloatArray(n) { pts[it].x }
        val y = FloatArray(n) { pts[it].y }
        val ang = FloatArray(n)
        for (i in 0 until n) {
            val i0 = max(0, i - 2)
            val i1 = min(n - 1, i + 2)
            ang[i] = atan2(y[i1] - y[i0], x[i1] - x[i0])
        }
        val cum = FloatArray(n)
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1])

        var mn = Float.MAX_VALUE
        var mx = -Float.MAX_VALUE
        for (p in pts) {
            if (p.pressure < mn) mn = p.pressure
            if (p.pressure > mx) mx = p.pressure
        }
        val real = (mx - mn) > 0.04f
        val pr = FloatArray(n)
        for (i in 0 until n) {
            if (real) {
                pr[i] = 0.3f + 0.9f * pts[i].pressure.coerceIn(0f, 1f)
            } else {
                val j = if (i == 0) 1 else i
                val d = hypot(x[j] - x[j - 1], y[j] - y[j - 1])
                val dt = (pts[j].t - pts[j - 1].t).toFloat()
                val v = if (dt > 0f) d / dt else d / 8f
                pr[i] = (1.15f - v / 2.2f).coerceIn(0.35f, 1.15f)
            }
        }
        repeat(2) {
            var prev = pr[0]
            for (i in 1 until n - 1) {
                val cur = pr[i]
                pr[i] = (prev + cur * 2f + pr[i + 1]) / 4f
                prev = cur
            }
        }
        return Geo(n, x, y, ang, cum, pr)
    }

    private fun pathOf(g: Geo): Path {
        val p = Path()
        p.moveTo(g.x[0], g.y[0])
        for (i in 1 until g.n) {
            val ax = g.x[i - 1]
            val ay = g.y[i - 1]
            p.quadTo(ax, ay, (ax + g.x[i]) / 2f, (ay + g.y[i]) / 2f)
        }
        p.lineTo(g.x[g.n - 1], g.y[g.n - 1])
        return p
    }

    /** پاره‌خط‌هایی با پهنای متغیر؛ [w] پهنای کامل در هر نقطه است. */
    private fun seg(canvas: Canvas, g: Geo, dx: Float, dy: Float, paint: Paint, w: FloatArray) {
        for (i in 1 until g.n) {
            paint.strokeWidth = ((w[i - 1] + w[i]) * 0.5f).coerceAtLeast(0.8f)
            canvas.drawLine(g.x[i - 1] + dx, g.y[i - 1] + dy, g.x[i] + dx, g.y[i] + dy, paint)
        }
    }

    /** همهٔ شکل‌ها در یک لایهٔ کدر کشیده می‌شوند و شفافیت یک‌جا روی لایه می‌آید تا هم‌پوشانی تیره نشود. */
    private fun withLayer(canvas: Canvas, g: Geo, pad: Float, a: Int, body: () -> Unit) {
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (i in 0 until g.n) {
            if (g.x[i] < x0) x0 = g.x[i]
            if (g.x[i] > x1) x1 = g.x[i]
            if (g.y[i] < y0) y0 = g.y[i]
            if (g.y[i] > y1) y1 = g.y[i]
        }
        val lp = Paint()
        lp.alpha = a
        val saved = (if (lp.alpha >= 255) canvas.save() else canvas.saveLayer(x0 - pad, y0 - pad, x1 + pad, y1 + pad, lp))
        try {
            body()
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    // ======================= رسم =======================

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        val sp = byId[pen.id] ?: return
        if (pts.isEmpty()) return
        val a = alpha.coerceIn(0, 255)
        val sz = size.coerceAtLeast(2f)
        val g = geo(pts)
        val t = if (sp.anim) (if (FreeDesignPens.isLive()) FreeDesignPens.animSeconds() else 1.2f) else 0f
        withLayer(canvas, g, sz * 5f + 16f, a) {
            when (sp.fam) {
                Fam.REED -> nib(canvas, g, color, sz, sp.angle)
                Fam.BRUSH -> brush(canvas, g, color, sz)
                Fam.WEDGE -> wedges(canvas, g, color, sz, sp.anim, t)
                Fam.CARVE -> carve(canvas, g, color, sz, sp.anim, t)
                Fam.EMBOSS -> emboss(canvas, g, color, sz)
                Fam.CLAY -> clay(canvas, g, color, sz)
                Fam.WAX -> wax(canvas, g, color, sz)
                Fam.PAPYRUS -> papyrus(canvas, g, color, sz, sp.angle)
                Fam.LEATHER -> leather(canvas, g, color, sz)
            }
        }
    }

    /**
     * نوک تخت: هر نقطه یک پاره‌خط به طول 2h با زاویهٔ ثابت نوک است؛ بین دو نقطهٔ پیاپی چهارضلعی جاروشده پر می‌شود.
     * حرکت عمود بر نوک = خط پهن، حرکت موازی نوک = خط نازک (فقط مو). [nibDeg] زاویهٔ نوک بالای افق است.
     */
    private fun nib(canvas: Canvas, g: Geo, color: Int, size: Float, nibDeg: Float) {
        val phi = Math.toRadians((-nibDeg).toDouble())
        val ux = cos(phi).toFloat()
        val uy = sin(phi).toFloat()
        val fill = FreeDesignPens.fillPaint(opaque(color), 255)
        val hair = FreeDesignPens.strokePaint(opaque(color), 255, max(size * 0.16f, 1.2f), Paint.Cap.ROUND)
        val path = Path()
        for (i in 1 until g.n) {
            val h0 = size * 0.9f * g.pr[i - 1]
            val h1 = size * 0.9f * g.pr[i]
            val x0 = g.x[i - 1]
            val y0 = g.y[i - 1]
            val x1 = g.x[i]
            val y1 = g.y[i]
            path.reset()
            path.moveTo(x0 - ux * h0, y0 - uy * h0)
            path.lineTo(x0 + ux * h0, y0 + uy * h0)
            path.lineTo(x1 + ux * h1, y1 + uy * h1)
            path.lineTo(x1 - ux * h1, y1 - uy * h1)
            path.close()
            canvas.drawPath(path, fill)
            canvas.drawLine(x0, y0, x1, y1, hair)
        }
    }

    /** قلم‌موی فشاری: ضخامت از فشار، سر و ته نوک‌تیز، و رگه‌های موی قلم‌مو. */
    private fun brush(canvas: Canvas, g: Geo, color: Int, size: Float) {
        val total = max(g.cum[g.n - 1], 1f)
        val w = FloatArray(g.n)
        for (i in 0 until g.n) {
            val head = 0.45f + 0.55f * min(1f, g.cum[i] / (size * 3f))
            val tail = 0.18f + 0.82f * min(1f, (total - g.cum[i]) / (size * 6f))
            w[i] = size * 2.3f * g.pr[i] * head * tail
        }
        val p = FreeDesignPens.strokePaint(opaque(color), 255, 1f, Paint.Cap.ROUND)
        seg(canvas, g, 0f, 0f, p, w)
        p.color = mix(color, Color.WHITE, 0.22f)
        for (k in -1..1) {
            for (i in 1 until g.n) {
                if (hash(i / 3, 40 + k) < 0.45f) continue
                val o0 = k * w[i - 1] * 0.28f
                val o1 = k * w[i] * 0.28f
                val a0 = g.ang[i - 1]
                val a1 = g.ang[i]
                p.strokeWidth = max(0.8f, w[i] * 0.07f)
                canvas.drawLine(
                    g.x[i - 1] - sin(a0) * o0, g.y[i - 1] + cos(a0) * o0,
                    g.x[i] - sin(a1) * o1, g.y[i] + cos(a1) * o1, p
                )
            }
        }
    }

    /**
     * میخ هوشمند: مسیر هر ۲ تا ۴ برابر اندازهٔ قلم یک میخ می‌گذارد. زاویه به مضرب ۱۵° قفل می‌شود، طول میخ از فاصلهٔ
     * حرکت و پهنای سر از فشار می‌آید. دو وجه میخ با نور از بالا-چپ روشن و تیره می‌شوند تا حجم داشته باشد.
     */
    private fun wedges(canvas: Canvas, g: Geo, color: Int, size: Float, ember: Boolean, t: Float) {
        val step = size * 2.2f
        val idx = ArrayList<Int>()
        var next = 0f
        for (i in 0 until g.n) {
            if (g.cum[i] >= next) {
                idx.add(i)
                next = g.cum[i] + step
            }
        }
        if (idx.last() != g.n - 1) idx.add(g.n - 1)

        val base = mix(color, Color.BLACK, 0.45f)
        val lit = mix(color, Color.WHITE, 0.30f)
        val shade = mix(color, Color.BLACK, 0.25f)
        val fill = FreeDesignPens.fillPaint(base, 255)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.style = Paint.Style.FILL
        if (ember) glow.maskFilter = BlurMaskFilter(max(size * 0.7f, 1f), BlurMaskFilter.Blur.NORMAL)
        val work = Path()
        val q = (PI / 12.0).toFloat()

        for (k in 0 until idx.size - 1) {
            val p = idx[k]
            val e = idx[k + 1]
            val dx = g.x[e] - g.x[p]
            val dy = g.y[e] - g.y[p]
            val d = hypot(dx, dy)
            val raw = if (d < 0.5f) 0f else atan2(dy, dx)
            val ang = Math.round(raw / q) * q
            val len = (d * 0.94f).coerceIn(size * 1.3f, size * 4.4f)
            val hw = size * (0.7f + 0.7f * g.pr[p])

            val ux = cos(ang)
            val uy = sin(ang)
            val vx = -uy
            val vy = ux
            val hx = g.x[p]
            val hy = g.y[p]
            val bx = hx - ux * hw * 0.30f
            val byy = hy - uy * hw * 0.30f
            val lx = bx + vx * hw * 0.5f
            val ly = byy + vy * hw * 0.5f
            val rx = bx - vx * hw * 0.5f
            val ry = byy - vy * hw * 0.5f
            val tx = hx + ux * len
            val ty = hy + uy * len
            val cx = hx + ux * hw * 0.38f
            val cy = hy + uy * hw * 0.38f

            if (ember) {
                val ga = (60f + 80f * (0.5f + 0.5f * sin(t * 2.6f + k * 0.8f))).toInt()
                glow.color = withAlpha(mix(color, 0xFFFFB74D.toInt(), 0.5f), ga)
                work.reset()
                work.moveTo(lx, ly); work.lineTo(rx, ry); work.lineTo(tx, ty); work.close()
                canvas.drawPath(work, glow)
            }
            // سایهٔ زیر میخ
            val so = size * 0.08f
            fill.color = Color.argb(90, 0, 0, 0)
            work.reset()
            work.moveTo(lx + so, ly + so); work.lineTo(rx + so, ry + so); work.lineTo(tx + so, ty + so); work.close()
            canvas.drawPath(work, fill)
            // پیکرهٔ میخ
            fill.color = base
            work.reset()
            work.moveTo(lx, ly); work.lineTo(rx, ry); work.lineTo(tx, ty); work.close()
            canvas.drawPath(work, fill)
            // دو وجه؛ وجهی که رو به نور (بالا-چپ) است روشن‌تر است
            val leftLit = (vx * -0.7f + vy * -0.7f) > 0f
            fill.color = if (leftLit) lit else shade
            work.reset()
            work.moveTo(lx, ly); work.lineTo(cx, cy); work.lineTo(tx, ty); work.close()
            canvas.drawPath(work, fill)
            fill.color = if (leftLit) shade else lit
            work.reset()
            work.moveTo(rx, ry); work.lineTo(cx, cy); work.lineTo(tx, ty); work.close()
            canvas.drawPath(work, fill)
        }
    }

    /** حکاکی: شیار با دیوارهٔ تیره بالا-چپ و دیوارهٔ روشن پایین-راست، لبهٔ ناهموار و ذرات سنگ. در حالت متحرک شیار با نور زرین می‌تپد. */
    private fun carve(canvas: Canvas, g: Geo, color: Int, size: Float, gold: Boolean, t: Float) {
        val w = FloatArray(g.n)
        for (i in 0 until g.n) {
            w[i] = size * (0.55f + 0.7f * g.pr[i]) * (0.82f + 0.36f * vnoise(g.cum[i] / (size * 0.8f + 1f), 11))
        }
        val d = size * 0.17f
        val light = mix(color, 0xFFF2EBDD.toInt(), 0.78f)
        val dark = mix(color, Color.BLACK, 0.55f)
        val p = FreeDesignPens.strokePaint(opaque(color), 255, 1f, Paint.Cap.ROUND)

        if (gold) {
            val ga = (70f + 60f * (0.5f + 0.5f * sin(t * 2f))).toInt()
            val gp = FreeDesignPens.strokePaint(opaque(color), ga, size * 2.6f, Paint.Cap.ROUND)
            gp.maskFilter = BlurMaskFilter(max(size * 0.8f, 1f), BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(pathOf(g), gp)
        }
        p.color = light
        seg(canvas, g, d, d, p, w)
        p.color = dark
        seg(canvas, g, -d, -d, p, w)

        val floorW = FloatArray(g.n) { w[it] * 0.8f }
        if (!gold) {
            p.color = opaque(color)
            seg(canvas, g, 0f, 0f, p, floorW)
        } else {
            for (i in 1 until g.n) {
                val k = 0.28f + 0.28f * sin(t * 3f - g.cum[i] * 0.045f)
                p.color = mix(color, Color.WHITE, k)
                p.strokeWidth = ((floorW[i - 1] + floorW[i]) * 0.5f).coerceAtLeast(0.8f)
                canvas.drawLine(g.x[i - 1], g.y[i - 1], g.x[i], g.y[i], p)
            }
        }
        // ذرات و خردهٔ سنگ کنار شیار
        val dot = FreeDesignPens.fillPaint(light, 255)
        var nextD = 0f
        for (i in 0 until g.n) {
            if (g.cum[i] < nextD) continue
            nextD = g.cum[i] + size * 0.55f
            if (hash(i, 5) < 0.5f) continue
            val ox = (hash(i, 6) - 0.5f) * w[i] * 1.5f
            val oy = (hash(i, 7) - 0.5f) * w[i] * 1.5f
            dot.color = if (hash(i, 8) > 0.5f) light else dark
            canvas.drawCircle(g.x[i] + ox, g.y[i] + oy, size * (0.04f + 0.07f * hash(i, 9)), dot)
        }
    }

    /** برجسته‌سازی کتیبه: سایهٔ پایین-راست، بدنه، و درخشش لبهٔ بالا-چپ. */
    private fun emboss(canvas: Canvas, g: Geo, color: Int, size: Float) {
        val w = FloatArray(g.n)
        for (i in 0 until g.n) {
            w[i] = size * (0.6f + 0.8f * g.pr[i]) * (0.95f + 0.1f * vnoise(g.cum[i] / (size + 1f), 13))
        }
        val d = size * 0.2f
        val p = FreeDesignPens.strokePaint(opaque(color), 255, 1f, Paint.Cap.ROUND)
        p.color = mix(color, Color.BLACK, 0.6f)
        seg(canvas, g, d, d, p, w)
        p.color = opaque(color)
        seg(canvas, g, 0f, 0f, p, w)
        val half = FloatArray(g.n) { w[it] * 0.5f }
        p.color = mix(color, Color.BLACK, 0.18f)
        seg(canvas, g, d * 0.5f, d * 0.5f, p, half)
        p.color = mix(color, Color.WHITE, 0.6f)
        seg(canvas, g, -d * 0.45f, -d * 0.45f, p, half)
    }

    /** گل نرم: خاکِ برآمده دو طرف شیار، لبهٔ نامنظم و خرده‌گل. */
    private fun clay(canvas: Canvas, g: Geo, color: Int, size: Float) {
        val berm = FloatArray(g.n)
        val groove = FloatArray(g.n)
        for (i in 0 until g.n) {
            berm[i] = size * (1.5f + 0.9f * g.pr[i]) * (0.7f + 0.6f * vnoise(g.cum[i] / (size * 0.7f + 1f), 21))
            groove[i] = size * (0.55f + 0.6f * g.pr[i]) * (0.8f + 0.4f * vnoise(g.cum[i] / (size * 0.5f + 1f), 22))
        }
        val bermCol = mix(color, 0xFFE0C29A.toInt(), 0.45f)
        val grooveCol = mix(color, Color.BLACK, 0.30f)
        val d = size * 0.12f
        val p = FreeDesignPens.strokePaint(bermCol, 255, 1f, Paint.Cap.ROUND)
        seg(canvas, g, 0f, 0f, p, berm)
        p.color = grooveCol
        seg(canvas, g, 0f, 0f, p, groove)
        val thin = FloatArray(g.n) { groove[it] * 0.35f }
        p.color = mix(color, Color.BLACK, 0.55f)
        seg(canvas, g, -d, -d, p, thin)

        val dot = FreeDesignPens.fillPaint(bermCol, 255)
        var nextD = 0f
        for (i in 0 until g.n) {
            if (g.cum[i] < nextD) continue
            nextD = g.cum[i] + size * 0.5f
            val h = hash(i, 23)
            if (h < 0.55f) continue
            val side = if (hash(i, 24) > 0.5f) 1f else -1f
            val off = side * berm[i] * 0.5f * (0.8f + 0.4f * hash(i, 25))
            val cx = g.x[i] - sin(g.ang[i]) * off
            val cy = g.y[i] + cos(g.ang[i]) * off
            dot.color = if (hash(i, 26) > 0.5f) bermCol else grooveCol
            canvas.drawCircle(cx, cy, size * (0.06f + 0.1f * hash(i, 27)), dot)
        }
    }

    /** موم: خط ظریف خراشیده با لبهٔ نرم موم کنار رفته و دیوارهٔ روشن. */
    private fun wax(canvas: Canvas, g: Geo, color: Int, size: Float) {
        val waxLight = mix(0xFFD8C08A.toInt(), Color.WHITE, 0.2f)
        val ridge = FreeDesignPens.strokePaint(waxLight, 150, size * 2.0f, Paint.Cap.ROUND)
        ridge.maskFilter = BlurMaskFilter(max(size * 0.45f, 1f), BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(pathOf(g), ridge)

        val w = FloatArray(g.n)
        for (i in 0 until g.n) w[i] = size * (0.35f + 0.5f * g.pr[i])
        val d = size * 0.1f
        val p = FreeDesignPens.strokePaint(mix(waxLight, Color.WHITE, 0.5f), 255, 1f, Paint.Cap.ROUND)
        seg(canvas, g, d, d, p, w)
        val cut = FloatArray(g.n) { w[it] * 0.8f }
        p.color = mix(color, Color.BLACK, 0.2f)
        seg(canvas, g, 0f, 0f, p, cut)
    }

    /** پاپیروس: قلم‌نی تخت به‌علاوهٔ رشته‌های افقی الیاف که جا‌به‌جا مرکب را کم می‌کنند. */
    private fun papyrus(canvas: Canvas, g: Geo, color: Int, size: Float, nibDeg: Float) {
        nib(canvas, g, color, size, nibDeg)
        val fp = Paint(Paint.ANTI_ALIAS_FLAG)
        fp.style = Paint.Style.STROKE
        fp.strokeCap = Paint.Cap.ROUND
        fp.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        var nextD = 0f
        for (i in 0 until g.n) {
            if (g.cum[i] < nextD) continue
            nextD = g.cum[i] + size * 0.35f
            if (hash(i, 31) < 0.45f) continue
            val len = size * (1f + 2.5f * hash(i, 32))
            val off = (hash(i, 33) - 0.5f) * size * 1.6f
            fp.strokeWidth = max(0.8f, size * (0.04f + 0.08f * hash(i, 34)))
            fp.color = Color.argb(120 + (hash(i, 35) * 110f).toInt(), 0, 0, 0)
            canvas.drawLine(g.x[i] - len / 2f, g.y[i] + off, g.x[i] + len / 2f, g.y[i] + off, fp)
        }
    }

    /** چرم: هالهٔ سوختگی، هستهٔ داغ‌خورده و لبهٔ روشن. */
    private fun leather(canvas: Canvas, g: Geo, color: Int, size: Float) {
        val burn = mix(color, 0xFFC0762B.toInt(), 0.55f)
        val halo = FreeDesignPens.strokePaint(burn, 110, size * 2.2f, Paint.Cap.ROUND)
        halo.maskFilter = BlurMaskFilter(max(size * 0.7f, 1f), BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(pathOf(g), halo)

        val w = FloatArray(g.n)
        for (i in 0 until g.n) {
            w[i] = size * (0.45f + 0.6f * g.pr[i]) * (0.9f + 0.2f * vnoise(g.cum[i] / (size * 0.6f + 1f), 41))
        }
        val d = size * 0.08f
        val p = FreeDesignPens.strokePaint(opaque(color), 255, 1f, Paint.Cap.ROUND)
        seg(canvas, g, 0f, 0f, p, w)
        val thin = FloatArray(g.n) { w[it] * 0.35f }
        p.color = mix(color, burn, 0.6f)
        seg(canvas, g, -d, -d, p, thin)
    }
}
