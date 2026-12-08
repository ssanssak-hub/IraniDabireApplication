package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * جلوه‌های متحرکِ مشترک برای «پس‌زمینه‌های آماده».
 *
 * هم بوم طراحی آزاد و هم ویرایشگر اصلی از همین‌جا می‌کشند، پس هر جلوه‌ای که اینجا اضافه شود
 * خودکار در انتخاب‌گر پس‌زمینه‌ها نمایش داده می‌شود و روی هر دو جا یکسان کار می‌کند.
 *
 *  ▪ شناسهٔ جلوه عدد است؛ ۰ = بدون جلوه. ۱ تا ۳ (باران، برف، برگ) از [FreeDesignNatureArt] می‌آیند.
 *  ▪ جلوه‌ها بدون Random و با تابع هشِ قطعی ساخته می‌شوند؛ پس جای ذره‌ها در هر فریم پایدار است.
 *  ▪ برای بوم طراحی آزاد، جلوه در شناسهٔ طرح ذخیره می‌شود («طرح~fxعدد»، مثلاً aurora~fx5)؛
 *    پس همراه پروژه ذخیره و بازیابی می‌شود و نیازی به فیلد جدا نیست. [compose]، [parse] و [baseId] برای همین‌اند.
 */
object FreeDesignBackgroundFx {

    data class Fx(val id: Int, val title: String)

    val all: List<Fx> = listOf(
        Fx(0, AppLang.t("بدون جلوه", "No effect")),
        Fx(1, AppLang.t("باران", "Rain")),
        Fx(2, AppLang.t("برف", "Snow")),
        Fx(3, AppLang.t("برگ‌های ریزان", "Falling leaves")),
        Fx(4, AppLang.t("ستاره‌های چشمک‌زن", "Twinkling stars")),
        Fx(5, AppLang.t("کرم شب‌تاب", "Fireflies")),
        Fx(6, AppLang.t("حباب‌ها", "Bubbles")),
        Fx(7, AppLang.t("زرق‌وبرق", "Glitter")),
        Fx(8, AppLang.t("گلبرگ‌های ریزان", "Falling petals")),
        Fx(9, AppLang.t("جرقه و اخگر", "Rising embers")),
        Fx(10, AppLang.t("مه روان", "Drifting mist")),
        Fx(11, AppLang.t("پرتوهای نور", "Light rays")),
        Fx(12, AppLang.t("موج شفق", "Aurora waves")),
        Fx(13, AppLang.t("کنفتی", "Confetti")),
        Fx(14, AppLang.t("شهاب", "Shooting stars")),
        Fx(15, AppLang.t("قلب‌های شناور", "Floating hearts")),
        Fx(16, AppLang.t("درخشش نفس‌کش", "Breathing glow")),
        Fx(17, AppLang.t("نورهای بوکه", "Bokeh lights"))
    )

    /** تعداد جلوه‌ها (با «بدون جلوه»). */
    val count: Int get() = all.size

    private const val SEP = "~fx"
    private const val TAU = 6.2831855f
    private const val PI_F = 3.1415927f

    // ---------------------------------------------------------------- شناسهٔ ترکیبی «طرح + جلوه»

    /** شناسهٔ طرح را با جلوه ترکیب می‌کند؛ بدون جلوه همان شناسهٔ ساده برمی‌گردد (سازگار با پروژه‌های قدیمی). */
    fun compose(presetId: String, fx: Int): String {
        val f = fx.coerceIn(0, max(0, count - 1))
        return if (f <= 0) presetId else "$presetId$SEP$f"
    }

    /** شناسهٔ ترکیبی را به (طرح، جلوه) می‌شکند؛ اگر شناسه ساده باشد null. */
    fun parse(id: String): Pair<String, Int>? {
        val i = id.indexOf(SEP)
        if (i <= 0) return null
        val fx = id.substring(i + SEP.length).toIntOrNull() ?: return null
        return id.substring(0, i) to fx.coerceIn(0, max(0, count - 1))
    }

    /** شناسهٔ خودِ طرح بدون جلوه. */
    fun baseId(id: String?): String? = id?.let { parse(it)?.first ?: it }

    /** جلوهٔ ذخیره‌شده در شناسه (۰ اگر نباشد). */
    fun fxOf(id: String?): Int = id?.let { parse(it)?.second } ?: 0

    /** ساعت زنده برای جلوه‌ها (ثانیه). */
    fun clock(): Float = (SystemClock.uptimeMillis() % 1_000_000L) / 1000f

    /**
     * رسم طرحِ ترکیبی (طرح + جلوه) روی بوم؛ اگر [id] ترکیبی نباشد false برمی‌گرداند
     * تا رسمِ معمولی طرح‌ها ادامه پیدا کند.
     */
    fun drawComposed(canvas: Canvas, w: Int, h: Int, id: String, alpha: Int): Boolean {
        val (base, fx) = parse(id) ?: return false
        if (!FreeDesignBackgroundPresets.draw(canvas, w, h, base, alpha)) return false
        if (fx > 0) {
            canvas.save()
            canvas.clipRect(0f, 0f, w.toFloat(), h.toFloat())
            draw(canvas, w.toFloat(), h.toFloat(), fx, clock(), alpha)
            canvas.restore()
        }
        return true
    }

    // ---------------------------------------------------------------- ابزارها

    private class Pn {
        private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val l = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun fill(c: Int, a: Int): Paint {
            f.shader = null
            f.color = withA(c, a)
            return f
        }

        fun grad(sh: Shader): Paint {
            f.shader = sh
            f.color = Color.WHITE
            return f
        }

        fun line(c: Int, a: Int, w: Float): Paint {
            l.shader = null
            l.color = withA(c, a)
            l.strokeWidth = w
            return l
        }
    }

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    /** عدد تصادفیِ قطعی در [0,1) برای عنصر i و ویژگی k. */
    private fun rnd(i: Int, k: Int): Float {
        var x = i * 374761393 + k * 668265263 + 0x1B873593
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777216f
    }

    private fun fract(x: Float): Float = x - floor(x)

    // ---------------------------------------------------------------- رسم

    /**
     * رسم جلوهٔ شمارهٔ [fx] روی ناحیهٔ w×h در لحظهٔ [t] (ثانیه) با شفافیت [alpha].
     * (برای جلوه‌های ۱ تا ۳ تنظیمات «قلم‌های طبیعت» باید پیش‌تر load شده باشد؛ وگرنه مقدارهای پیش‌فرض می‌آیند.)
     */
    fun draw(canvas: Canvas, w: Float, h: Float, fx: Int, t: Float, alpha: Int) {
        if (fx <= 0 || w <= 0f || h <= 0f) return
        val a = alpha.coerceIn(0, 255)
        val u = max(8f, min(w, h) / 22f)
        val pn = Pn()
        when (fx) {
            1, 2, 3 -> FreeDesignNatureArt.backgroundFx(canvas, w, h, fx, t, a)
            4 -> twinklingStars(canvas, pn, w, h, t, a, u)
            5 -> fireflies(canvas, pn, w, h, t, a, u)
            6 -> bubbles(canvas, pn, w, h, t, a, u)
            7 -> glitter(canvas, pn, w, h, t, a, u)
            8 -> petals(canvas, pn, w, h, t, a, u)
            9 -> embers(canvas, pn, w, h, t, a, u)
            10 -> mist(canvas, pn, w, h, t, a)
            11 -> lightRays(canvas, pn, w, h, t, a)
            12 -> auroraWaves(canvas, pn, w, h, t, a)
            13 -> confetti(canvas, pn, w, h, t, a, u)
            14 -> shootingStars(canvas, pn, w, h, t, a, u)
            15 -> hearts(canvas, pn, w, h, t, a, u)
            16 -> breathingGlow(canvas, pn, w, h, t, a)
            17 -> bokeh(canvas, pn, w, h, t, a, u)
        }
    }

    /** ستاره‌های ثابت که با دورهٔ متفاوت چشمک می‌زنند. */
    private fun twinklingStars(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        for (i in 0 until 46) {
            val x = rnd(i, 1) * w
            val y = rnd(i, 2) * h
            val tw = 0.5f + 0.5f * sin(t * (1.1f + 2.2f * rnd(i, 3)) + rnd(i, 4) * TAU)
            val r = u * (0.05f + 0.1f * rnd(i, 5)) * (0.6f + 0.8f * tw)
            val col = if (rnd(i, 6) < 0.3f) 0xFFFFF3B0.toInt() else 0xFFFFFFFF.toInt()
            val al = a * (0.25f + 0.7f * tw)
            c.drawCircle(x, y, r, pn.fill(col, al.toInt()))
            if (r > u * 0.1f) {
                val len = r * 3.2f
                val sw = max(1f, r * 0.35f)
                c.drawLine(x - len, y, x + len, y, pn.line(col, (al * 0.6f).toInt(), sw))
                c.drawLine(x, y - len, x, y + len, pn.line(col, (al * 0.6f).toInt(), sw))
            }
        }
    }

    /** کرم‌های شب‌تاب که آرام می‌چرخند و می‌درخشند. */
    private fun fireflies(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val col = 0xFFD8FF6E.toInt()
        for (i in 0 until 22) {
            val ph = rnd(i, 3) * TAU
            val x = rnd(i, 1) * w + sin(t * 0.35f * (0.6f + rnd(i, 4)) + ph) * u * 3f
            val y = rnd(i, 2) * h + cos(t * 0.28f * (0.6f + rnd(i, 5)) + ph * 1.3f) * u * 2.4f
            val glow = 0.5f + 0.5f * sin(t * (1.2f + rnd(i, 6) * 1.5f) + ph)
            val r = u * (0.35f + 0.5f * rnd(i, 7))
            val sh = RadialGradient(
                x, y, r * 3f,
                intArrayOf(withA(col, (a * 0.6f * glow).toInt()), withA(col, 0)), null, Shader.TileMode.CLAMP
            )
            c.drawCircle(x, y, r * 3f, pn.grad(sh))
            c.drawCircle(x, y, max(1.5f, r * 0.22f), pn.fill(0xFFFFFFE0.toInt(), (a * (0.4f + 0.6f * glow)).toInt()))
        }
    }

    /** حباب‌های شفاف که بالا می‌روند. */
    private fun bubbles(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        for (i in 0 until 26) {
            val p = fract(t * (0.05f + 0.07f * rnd(i, 1)) + rnd(i, 2))
            val y = h + u - p * (h + u * 3f)
            val x = rnd(i, 3) * w + sin(t * 0.9f + rnd(i, 4) * TAU) * u * 0.7f
            val r = u * (0.25f + 0.6f * rnd(i, 5))
            val fade = min(1f, p / 0.08f) * min(1f, (1f - p) / 0.08f)
            c.drawCircle(x, y, r, pn.fill(0xFFBFE9FF.toInt(), (a * 0.08f * fade).toInt()))
            c.drawCircle(x, y, r, pn.line(0xFFBFE9FF.toInt(), (a * 0.45f * fade).toInt(), max(1f, u * 0.06f)))
            c.drawCircle(x - r * 0.35f, y - r * 0.35f, max(1f, r * 0.18f), pn.fill(0xFFFFFFFF.toInt(), (a * 0.6f * fade).toInt()))
        }
    }

    /** برق‌های ریز طلایی/سفید که روی جای ثابت می‌درخشند. */
    private fun glitter(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        for (i in 0 until 48) {
            val x = rnd(i, 1) * w
            val y = rnd(i, 2) * h
            val s = sin(t * (1.5f + 2f * rnd(i, 3)) + rnd(i, 4) * TAU)
            val k = if (s > 0f) s * s * s * s * s * s else 0f
            if (k < 0.02f) continue
            val col = if (i % 2 == 0) 0xFFFFE08A.toInt() else 0xFFFFFFFF.toInt()
            val len = u * (0.2f + 0.5f * rnd(i, 5)) * k
            val al = (a * k).toInt()
            val sw = max(1f, u * 0.05f)
            c.drawLine(x - len, y, x + len, y, pn.line(col, al, sw))
            c.drawLine(x, y - len, x, y + len, pn.line(col, al, sw))
            c.drawCircle(x, y, max(1f, len * 0.22f), pn.fill(col, al))
        }
    }

    /** گلبرگ‌های صورتی که می‌چرخند و پایین می‌آیند. */
    private fun petals(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val cols = intArrayOf(0xFFFFB7C5.toInt(), 0xFFFF8FB1.toInt(), 0xFFFFD1DC.toInt())
        val wind = FreeDesignNatureSettings.wind
        for (i in 0 until 18) {
            val p = fract(t * (0.05f + 0.05f * rnd(i, 1)) + rnd(i, 2))
            val y = p * (h + u * 4f) - u * 2f
            val x = rnd(i, 3) * w + sin(t * 0.8f + rnd(i, 4) * TAU) * u * 1.8f + y * wind * 0.4f
            val r = u * (0.35f + 0.35f * rnd(i, 5))
            val flutter = 0.35f + 0.65f * abs(cos(t * 1.5f + rnd(i, 6) * TAU))
            c.save()
            c.translate(x, y)
            c.rotate(t * 40f * (0.5f + rnd(i, 7)) + rnd(i, 8) * 360f)
            c.scale(1f, flutter)
            c.drawOval(-r, -r * 0.55f, r, r * 0.55f, pn.fill(cols[i % cols.size], (a * 0.85f).toInt()))
            c.restore()
        }
    }

    /** جرقه و اخگرهای داغ که از پایین بالا می‌روند. */
    private fun embers(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val cols = intArrayOf(0xFFFF9800.toInt(), 0xFFFFC107.toInt(), 0xFFFF5722.toInt())
        for (i in 0 until 34) {
            val p = fract(t * (0.08f + 0.1f * rnd(i, 1)) + rnd(i, 2))
            val y = h * 1.05f - p * h * 1.1f
            val x = rnd(i, 3) * w + sin(t * 1.3f + rnd(i, 4) * TAU) * u * 0.8f
            val r = u * (0.05f + 0.1f * rnd(i, 5)) * (1f - p * 0.6f)
            val fade = (1f - p) * (0.5f + 0.5f * rnd(i, 6))
            val col = cols[i % cols.size]
            c.drawCircle(x, y, r * 2.6f, pn.fill(col, (a * 0.22f * fade).toInt()))
            c.drawCircle(x, y, max(1f, r), pn.fill(0xFFFFE0B2.toInt(), (a * 0.9f * fade).toInt()))
        }
    }

    /** مه‌های نرم که افقی می‌لغزند. */
    private fun mist(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int) {
        for (i in 0 until 6) {
            val cx = fract(t * 0.012f * (0.6f + rnd(i, 1)) + rnd(i, 2)) * w * 1.8f - w * 0.4f
            val cy = h * (0.12f + 0.76f * rnd(i, 3)) + sin(t * 0.2f + rnd(i, 4) * TAU) * h * 0.03f
            val r = w * (0.35f + 0.25f * rnd(i, 5))
            val sh = RadialGradient(
                cx, cy, r,
                intArrayOf(withA(0xFFFFFFFF.toInt(), (a * 0.2f).toInt()), withA(0xFFFFFFFF.toInt(), 0)),
                null, Shader.TileMode.CLAMP
            )
            c.save()
            c.scale(1f, 0.3f, cx, cy)
            c.drawCircle(cx, cy, r, pn.grad(sh))
            c.restore()
        }
    }

    /** پرتوهای نور که از گوشهٔ بالا می‌تابند و آرام می‌لرزند. */
    private fun lightRays(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int) {
        val ox = w * 0.12f
        val oy = -h * 0.08f
        val len = max(w, h) * 1.8f
        for (k in 0 until 7) {
            val sway = sin(t * 0.22f + k * 1.1f) * 0.05f
            val base = 0.5f + k * 0.17f + sway
            val half = 0.03f + 0.025f * rnd(k, 1)
            val a0 = base - half
            val a1 = base + half
            val pulse = 0.5f + 0.5f * sin(t * 0.45f + k * 1.7f)
            val path = Path()
            path.moveTo(ox, oy)
            path.lineTo(ox + cos(a0) * len, oy + sin(a0) * len)
            path.lineTo(ox + cos(a1) * len, oy + sin(a1) * len)
            path.close()
            c.drawPath(path, pn.fill(0xFFFFF6D5.toInt(), (a * (0.05f + 0.09f * pulse)).toInt()))
        }
    }

    /** نوارهای موجیِ رنگی شبیه شفق قطبی. */
    private fun auroraWaves(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int) {
        val cols = intArrayOf(0xFF00E5B0.toInt(), 0xFF00C8FF.toInt(), 0xFFB44CFF.toInt())
        val steps = 28
        for (j in 0 until 3) {
            val path = Path()
            for (s in 0..steps) {
                val x = w * s / steps
                val y = h * (0.16f + 0.14f * j) + sin(x / w * TAU * 1.4f + t * 0.55f + j * 1.9f) * h * 0.06f
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, pn.line(cols[j], (a * 0.10f).toInt(), h * 0.14f))
            c.drawPath(path, pn.line(cols[j], (a * 0.16f).toInt(), h * 0.05f))
        }
    }

    /** کاغذهای رنگیِ جشن که می‌چرخند و می‌افتند. */
    private fun confetti(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val cols = intArrayOf(
            0xFFFF5252.toInt(), 0xFFFFEB3B.toInt(), 0xFF69F0AE.toInt(),
            0xFF40C4FF.toInt(), 0xFFE040FB.toInt(), 0xFFFFAB40.toInt()
        )
        for (i in 0 until 40) {
            val p = fract(t * (0.1f + 0.12f * rnd(i, 1)) + rnd(i, 2))
            val y = p * (h + u * 2f) - u
            val x = rnd(i, 3) * w + sin(t * 1.1f + rnd(i, 4) * TAU) * u
            val s = u * (0.18f + 0.16f * rnd(i, 5))
            val flip = 0.25f + 0.75f * abs(cos(t * 2.2f * (0.5f + rnd(i, 6)) + rnd(i, 7) * TAU))
            c.save()
            c.translate(x, y)
            c.rotate(t * (80f + 120f * rnd(i, 8)) + rnd(i, 9) * 360f)
            c.scale(1f, flip)
            c.drawRect(-s, -s * 0.5f, s, s * 0.5f, pn.fill(cols[i % cols.size], (a * 0.85f).toInt()))
            c.restore()
        }
    }

    /** چند شهاب که گاه‌گاه از بالا به پایین‌چپ می‌گذرند. */
    private fun shootingStars(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        for (i in 0 until 3) {
            val period = 4.2f + 2.6f * rnd(i, 1)
            val tt = t / period + rnd(i, 2)
            val cycle = floor(tt).toInt()
            val ph = tt - floor(tt)
            if (ph > 0.2f) continue
            val p = ph / 0.2f
            val sx = w * (0.25f + 0.75f * rnd(cycle * 3 + i, 3))
            val sy = h * (0.02f + 0.4f * rnd(cycle * 3 + i, 4))
            val dx = -0.82f
            val dy = 0.57f
            val travel = max(w, h) * 0.45f * p
            val hx = sx + dx * travel
            val hy = sy + dy * travel
            val tail = u * 6f
            val tx = hx - dx * tail
            val ty = hy - dy * tail
            val fade = sin(p * PI_F)
            val sh = LinearGradient(
                tx, ty, hx, hy,
                intArrayOf(withA(0xFFFFFFFF.toInt(), 0), withA(0xFFFFFFFF.toInt(), (a * 0.9f * fade).toInt())),
                null, Shader.TileMode.CLAMP
            )
            val line = pn.line(0xFFFFFFFF.toInt(), 255, max(1.5f, u * 0.1f))
            line.shader = sh
            c.drawLine(tx, ty, hx, hy, line)
            c.drawCircle(hx, hy, max(1.5f, u * 0.09f), pn.fill(0xFFFFFFFF.toInt(), (a * fade).toInt()))
        }
    }

    /** قلب‌های رنگی که آرام بالا می‌روند. */
    private fun hearts(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val cols = intArrayOf(0xFFFF4D8D.toInt(), 0xFFFF8FB1.toInt(), 0xFFE53935.toInt())
        for (i in 0 until 14) {
            val p = fract(t * (0.05f + 0.06f * rnd(i, 1)) + rnd(i, 2))
            val y = h * 1.05f - p * h * 1.15f
            val x = rnd(i, 3) * w + sin(t * 0.9f + rnd(i, 4) * TAU) * u
            val r = u * (0.28f + 0.4f * rnd(i, 5))
            val fade = min(1f, p / 0.1f) * min(1f, (1f - p) / 0.15f)
            val path = Path()
            path.moveTo(x, y + r * 0.9f)
            path.cubicTo(x - r * 1.6f, y - r * 0.2f, x - r * 0.7f, y - r * 1.3f, x, y - r * 0.4f)
            path.cubicTo(x + r * 0.7f, y - r * 1.3f, x + r * 1.6f, y - r * 0.2f, x, y + r * 0.9f)
            path.close()
            c.drawPath(path, pn.fill(cols[i % cols.size], (a * (0.35f + 0.4f * rnd(i, 6)) * fade).toInt()))
        }
    }

    /** درخششی گرم که مثل نفس بزرگ و کوچک می‌شود، با دو لکهٔ رنگیِ شناور. */
    private fun breathingGlow(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int) {
        val breath = 0.5f + 0.5f * sin(t * 0.9f)
        val r = max(w, h) * (0.55f + 0.12f * breath)
        val warm = 0xFFFFE0B2.toInt()
        val sh = RadialGradient(
            w * 0.5f, h * 0.5f, r,
            intArrayOf(withA(warm, (a * (0.10f + 0.12f * breath)).toInt()), withA(warm, 0)),
            null, Shader.TileMode.CLAMP
        )
        c.drawCircle(w * 0.5f, h * 0.5f, r, pn.grad(sh))
        val cols = intArrayOf(0xFFFF8FB1.toInt(), 0xFF8FD3FF.toInt())
        for (i in 0 until 2) {
            val cx = w * (0.3f + 0.4f * i) + sin(t * 0.3f + i * 2.1f) * w * 0.1f
            val cy = h * (0.35f + 0.3f * i) + cos(t * 0.25f + i * 1.3f) * h * 0.08f
            val rr = max(w, h) * 0.3f
            val s2 = RadialGradient(
                cx, cy, rr,
                intArrayOf(withA(cols[i], (a * 0.14f).toInt()), withA(cols[i], 0)),
                null, Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, rr, pn.grad(s2))
        }
    }

    /** حلقه‌های نوریِ محو (بوکه) که آهسته جابه‌جا می‌شوند و می‌درخشند. */
    private fun bokeh(c: Canvas, pn: Pn, w: Float, h: Float, t: Float, a: Int, u: Float) {
        val cols = intArrayOf(0xFFFFE082.toInt(), 0xFFFFAB91.toInt(), 0xFF80DEEA.toInt(), 0xFFCE93D8.toInt())
        for (i in 0 until 16) {
            val x = rnd(i, 1) * w + sin(t * 0.18f + rnd(i, 2) * TAU) * u * 1.5f
            val y = rnd(i, 3) * h + cos(t * 0.15f + rnd(i, 4) * TAU) * u * 1.2f
            val r = u * (0.8f + 1.6f * rnd(i, 5))
            val pulse = 0.5f + 0.5f * sin(t * 0.7f + rnd(i, 6) * TAU)
            val col = cols[i % cols.size]
            c.drawCircle(x, y, r, pn.fill(col, (a * (0.08f + 0.1f * pulse)).toInt()))
            c.drawCircle(x, y, r, pn.line(col, (a * (0.14f + 0.14f * pulse)).toInt(), max(1f, u * 0.05f)))
        }
    }
}
