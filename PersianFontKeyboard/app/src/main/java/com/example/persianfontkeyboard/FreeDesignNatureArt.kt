package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * موتور مشترکِ رسمِ «باران»، «برگ درخت»، «شاخهٔ درخت (بدون برگ)» و «شاخهٔ درخت (با برگ)».
 *
 * هر چهار نوع قلم از همین‌جا کشیده می‌شوند:
 *  - دوبعدی ثابت و دوبعدی متحرک ([FreeDesignPensNature2D]) با [d3] = false؛
 *  - سه‌بعدی ثابت ([FreeDesignPens3DStatic]) و سه‌بعدی متحرک ([FreeDesignPens3DNature]) با [d3] = true.
 *
 * تفاوت ثابت و متحرک فقط در پارامتر [t] است: قلم متحرک ساعت زندهٔ [FreeDesignPens.animSeconds] را می‌دهد
 * و قلم ثابت یک لحظهٔ زیبا و ثابت (1.7). هیچ‌جا از Random استفاده نشده؛ جای هر ذره با تابع هشِ قطعی
 * حساب می‌شود، پس شکل هر فریم پایدار است و هنگام ضبط GIF/ویدئو هم تکرارپذیر می‌ماند.
 *
 * ابرِ باران دیگر دایره‌های هم‌اندازه نیست: چند تودهٔ نامنظم (لبه‌های موج‌دار) با کفِ نسبتاً صاف،
 * بالای روشن و زیرِ سنگین‌تر و تیره، و لبهٔ نرم ساخته می‌شود؛ در حالت سه‌بعدی هر توده با
 * گرادیان شعاعی نورپردازی می‌شود و به‌آرامی «نفس می‌کشد».
 */
object FreeDesignNatureArt {

    private const val TAU = 6.2831855f
    private const val HALF_PI = 1.5707964f
    private const val RAD_TO_DEG = 57.29578f

    /** لحظهٔ ثابتِ نمایش برای قلم‌های بدون انیمیشن. */
    const val STATIC_TIME = 1.7f

    // ---------------------------------------------------------------- ابزارها

    private class Fr(val x: Float, val y: Float, val ang: Float, val dist: Float)

    private class Pn {
        val f: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val l: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun fill(c: Int, a: Int): Paint {
            f.shader = null
            f.color = withA(c, a)
            return f
        }

        fun grad(sh: Shader, a: Int): Paint {
            f.shader = sh
            f.color = Color.WHITE
            f.alpha = a.coerceIn(0, 255)
            return f
        }

        fun line(c: Int, a: Int, w: Float): Paint {
            l.shader = null
            l.color = withA(c, a)
            l.strokeWidth = w
            return l
        }
    }

    /** عدد تصادفیِ قطعی در [0,1) برای عنصر i و ویژگی k. */
    private fun rnd(i: Int, k: Int): Float {
        var x = i * 374761393 + k * 668265263 + 0x1B873593
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFFFF) / 16777216f
    }

    private fun fract(x: Float): Float = x - floor(x)

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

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

    private fun mix(c1: Int, c2: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.argb(255, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun pathLen(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return total
    }

    private fun capSp(pts: List<StrokePoint>, spacing: Float, maxCount: Int): Float =
        max(spacing, pathLen(pts) / maxCount)

    /** نقطه‌های هم‌فاصله روی مسیر، با زاویهٔ مسیر و فاصلهٔ طی‌شده. */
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

    /**
     * تودهٔ نامنظم: یک منحنی بستهٔ نرم از ۱۰ نقطه با شعاع‌های کمی متفاوت.
     * همهٔ تکه‌ها هم‌جهت‌اند، پس در یک Path با قاعدهٔ winding با هم «یکی» می‌شوند.
     */
    private fun blob(path: Path, cx: Float, cy: Float, rx: Float, ry: Float, seed: Int, noise: Float) {
        val n = 10
        val px = FloatArray(n)
        val py = FloatArray(n)
        for (k in 0 until n) {
            val ang = k * TAU / n
            val w = 1f + (rnd(seed, k) - 0.5f) * noise
            px[k] = cx + cos(ang) * rx * w
            py[k] = cy + sin(ang) * ry * w
        }
        path.moveTo((px[n - 1] + px[0]) / 2f, (py[n - 1] + py[0]) / 2f)
        for (k in 0 until n) {
            val nk = (k + 1) % n
            path.quadTo(px[k], py[k], (px[k] + px[nk]) / 2f, (py[k] + py[nk]) / 2f)
        }
        path.close()
    }

    // ================================================================ باران

    const val MODE_RAIN = 0
    const val MODE_SNOW = 1
    const val MODE_STORM = 2

    /**
     * بارش: ابرِ نامنظم و پف‌دار روی مسیر + ذرات ریزان. [mode]: باران، برف یا طوفان (ابر تیره + صاعقه).
     * [drop] رنگ قطره/دانه (رنگ قلم)، [cloudBase] رنگ پایهٔ ابر. شدت و باد از [FreeDesignNatureSettings] می‌آید.
     */
    fun rain(
        canvas: Canvas, pts: List<StrokePoint>, drop: Int, cloudBase: Int, size: Float, alpha: Int,
        t: Float, d3: Boolean, mode: Int = MODE_RAIN
    ) {
        if (pts.isEmpty()) return
        val s = max(size, 3f)
        val a = alpha.coerceIn(0, 255)
        val fr = frames(pts, capSp(pts, s * (if (d3) 1.7f else 2.3f), if (d3) 64 else 90))
        val pn = Pn()
        val snow = mode == MODE_SNOW
        val storm = mode == MODE_STORM
        val cMid = when {
            snow -> mix(mix(cloudBase, drop, 0.1f), Color.WHITE, 0.35f)
            storm -> mix(mix(cloudBase, drop, 0.1f), 0xFF263238.toInt(), 0.55f)
            else -> mix(cloudBase, drop, 0.14f)
        }
        val cTop = mix(cMid, Color.WHITE, if (storm) 0.45f else 0.7f)
        val cLow = mix(cMid, 0xFF37474F.toInt(), 0.5f)
        val dropC = mix(drop, Color.WHITE, if (snow) 0.6f else if (d3) 0.15f else 0.25f)
        val inten = FreeDesignNatureSettings.rainIntensity
        val wind = FreeDesignNatureSettings.wind

        val fall = s * (if (d3) 5.6f else 5.2f)
        val perStamp = ((if (d3) 7f else 6f) * inten * (if (storm) 1.3f else 1f)).toInt().coerceIn(2, 18)
        for ((i, f) in fr.withIndex()) {
            val slant = wind + 0.045f * sin(t * 0.55f + i * 0.9f)
            val inv = 1f / sqrt(1f + slant * slant)
            val ddx = slant * inv
            val ddy = inv
            for (k in 0 until perStamp) {
                val z = if (d3) rnd(i, k + 11) else 0.5f
                val speed = (0.5f + 0.55f * rnd(i, k + 40)) * (if (d3) 0.7f + 0.6f * z else 1f) *
                    (if (snow) 0.32f else 0.8f + 0.3f * inten)
                val u = fract(t * speed + rnd(i, k + 5))
                val x0 = f.x + (rnd(i, k) - 0.5f) * s * 2.6f
                val dist = u * fall
                val fade = min(1f, u / 0.1f) * (1f - u * u * 0.78f)
                if (snow) {
                    val x = x0 + sin(t * 0.9f + rnd(i, k + 6) * TAU) * s * 0.45f + dist * slant * 0.5f
                    val y = f.y + s * 0.5f + rnd(i, k + 20) * s * 0.18f + dist
                    val r = s * (0.07f + 0.1f * rnd(i, k + 30)) * (0.8f + 0.5f * z)
                    val al = a * (0.45f + 0.5f * z) * fade
                    if (r > s * 0.13f) {
                        val rot = t * 0.6f + rnd(i, k + 7) * TAU
                        for (m in 0 until 3) {
                            val an = rot + m * TAU / 6f
                            canvas.drawLine(
                                x - cos(an) * r * 1.5f, y - sin(an) * r * 1.5f, x + cos(an) * r * 1.5f, y + sin(an) * r * 1.5f,
                                pn.line(dropC, al.toInt(), max(0.7f, s * 0.035f))
                            )
                        }
                    } else {
                        canvas.drawCircle(x, y, r * 1.8f, pn.fill(dropC, (al * 0.25f).toInt()))
                        canvas.drawCircle(x, y, r, pn.fill(Color.WHITE, al.toInt()))
                    }
                    continue
                }
                val x = x0 + dist * slant
                val y = f.y + s * 0.46f + rnd(i, k + 20) * s * 0.18f + dist
                val len = s * (0.34f + 0.4f * rnd(i, k + 30)) * (0.75f + 0.5f * z)
                val w = max(0.8f, s * (0.04f + 0.04f * z))
                val al = a * (0.35f + 0.55f * z) * fade
                val mx = x - ddx * len * 0.5f
                val my = y - ddy * len * 0.5f
                canvas.drawLine(x - ddx * len, y - ddy * len, mx, my, pn.line(dropC, (al * 0.28f).toInt(), w * 0.7f))
                canvas.drawLine(mx, my, x, y, pn.line(dropC, (al * 0.85f).toInt(), w))
                if (d3 && z > 0.55f) {
                    canvas.drawLine(
                        x - ddx * len * 0.35f, y - ddy * len * 0.35f, x, y,
                        pn.line(Color.WHITE, (al * 0.5f).toInt(), w * 0.4f)
                    )
                }
                if (d3 && u > 0.93f && z > 0.45f) {
                    val k2 = (u - 0.93f) / 0.07f
                    val rr = s * 0.4f * k2
                    canvas.drawOval(
                        RectF(x - rr, y - rr * 0.35f, x + rr, y + rr * 0.35f),
                        pn.line(Color.WHITE, (a * 0.4f * (1f - k2)).toInt(), max(0.6f, s * 0.035f))
                    )
                }
            }
        }

        for ((i, f) in fr.withIndex()) {
            val base = f.y + s * 0.4f
            if (d3) cloud3d(canvas, pn, f.x, base, s, i, t, a, cTop, cMid, cLow)
            else cloud2d(canvas, pn, f.x, base, s, i, t, a, cTop, cMid, cLow)
        }

        if (storm) lightning(canvas, pn, fr, s, t, a)
    }

    /** صاعقه: هر ~۳ ثانیه یک برق کوتاه با سوسوی دوم؛ در حالت ثابت همیشه یک صاعقه دیده می‌شود. */
    private fun lightning(canvas: Canvas, pn: Pn, fr: List<Fr>, s: Float, t: Float, a: Int) {
        val still = abs(t - STATIC_TIME) < 0.0001f
        val cycle = floor(t / 3.1f).toInt()
        val ph = t / 3.1f - cycle
        val strength = when {
            still -> 1f
            ph < 0.08f -> 1f
            ph in 0.12f..0.18f -> 0.7f
            else -> 0f
        }
        if (strength <= 0f || fr.isEmpty()) return
        val f = fr[(rnd(cycle, 1) * fr.size).toInt().coerceIn(0, fr.size - 1)]
        var x = f.x + (rnd(cycle, 2) - 0.5f) * s
        var y = f.y + s * 0.5f
        val segs = 9
        val stepY = s * 0.62f
        val xs = FloatArray(segs + 1)
        val ys = FloatArray(segs + 1)
        xs[0] = x
        ys[0] = y
        for (k in 1..segs) {
            x += (rnd(cycle * 13 + k, 3) - 0.5f) * s * 0.9f
            y += stepY
            xs[k] = x
            ys[k] = y
        }
        val al = (a * strength)
        val path = Path()
        path.moveTo(xs[0], ys[0])
        for (k in 1..segs) path.lineTo(xs[k], ys[k])
        canvas.drawPath(path, pn.line(0xFF82B1FF.toInt(), (al * 0.2f).toInt(), s * 0.5f))
        canvas.drawPath(path, pn.line(0xFFB3C7FF.toInt(), (al * 0.6f).toInt(), s * 0.2f))
        canvas.drawPath(path, pn.line(Color.WHITE, al.toInt(), max(1f, s * 0.08f)))
        val bp = Path()
        bp.moveTo(xs[3], ys[3])
        bp.lineTo(xs[3] + s * 0.5f, ys[3] + s * 0.45f)
        bp.lineTo(xs[3] + s * 0.7f, ys[3] + s * 1.1f)
        canvas.drawPath(bp, pn.line(Color.WHITE, (al * 0.8f).toInt(), max(0.8f, s * 0.06f)))
    }

    /** تودهٔ ابر: ۶ پف با ارتفاع و اندازهٔ متفاوت (وسط بلندتر) و یک کفِ پهنِ تقریباً صاف. */
    private fun cloudLobes(path: Path, cx: Float, base: Float, s: Float, i: Int, t: Float, grow: Float) {
        val n = 6
        for (k in 0 until n) {
            val dxn = ((k + 0.5f) / n - 0.5f) * 2f
            val prof = 1f - dxn * dxn * 0.65f
            val rx = s * (0.42f + 0.22f * rnd(i, 60 + k)) * (0.85f + 0.3f * prof)
            val ry = s * (0.34f + 0.34f * rnd(i, 70 + k)) * (0.55f + 0.7f * prof)
            val lx = cx + dxn * s * 1.15f + (rnd(i, 80 + k) - 0.5f) * s * 0.25f
            val ly = base - ry * 0.8f - rnd(i, 90 + k) * s * 0.1f
            val pulse = 1f + 0.035f * sin(t * 1.1f + rnd(i, 100 + k) * TAU)
            blob(path, lx, ly, rx * pulse * grow, ry * pulse * grow, i * 31 + k, 0.3f)
        }
        // کف: ابرِ باران زیرش پهن و سنگین است
        blob(path, cx, base - s * 0.22f * grow, s * 1.55f * grow, s * 0.26f * grow, i * 31 + 17, 0.18f)
    }

    private fun cloud2d(canvas: Canvas, pn: Pn, cx: Float, base: Float, s: Float, i: Int, t: Float, a: Int, cTop: Int, cMid: Int, cLow: Int) {
        val path = Path()
        cloudLobes(path, cx, base, s, i, t, 1f)

        // لبهٔ نرم و کم‌رنگ دور ابر
        val feather = Paint(Paint.ANTI_ALIAS_FLAG)
        feather.style = Paint.Style.FILL_AND_STROKE
        feather.strokeJoin = Paint.Join.ROUND
        feather.strokeWidth = s * 0.3f
        feather.color = withA(cLow, (a * 0.16f).toInt())
        canvas.drawPath(path, feather)

        // بدنه: بالا روشن، پایین تیره
        val body = LinearGradient(
            0f, base - s * 1.5f, 0f, base,
            intArrayOf(cTop, cMid, cLow), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, pn.grad(body, (a * 0.94f).toInt()))

        // زیرِ سنگین ابر
        canvas.drawOval(RectF(cx - s * 1.45f, base - s * 0.34f, cx + s * 1.45f, base + s * 0.04f), pn.fill(cLow, (a * 0.3f).toInt()))

        // روشنیِ بالای تودهٔ ابر
        val hp = Path()
        cloudLobes(hp, cx - s * 0.04f, base - s * 0.14f, s, i, t, 0.78f)
        val hl = LinearGradient(
            0f, base - s * 1.5f, 0f, base - s * 0.4f,
            withA(Color.WHITE, 200), withA(cTop, 0), Shader.TileMode.CLAMP
        )
        canvas.drawPath(hp, pn.grad(hl, (a * 0.6f).toInt()))
    }

    private fun cloud3d(canvas: Canvas, pn: Pn, cx: Float, base: Float, s: Float, i: Int, t: Float, a: Int, cTop: Int, cMid: Int, cLow: Int) {
        val n = 8
        // سایهٔ سنگینِ زیر ابر
        val belly = RadialGradient(
            cx, base - s * 0.1f, s * 1.7f,
            intArrayOf(withA(cLow, (a * 0.55f).toInt()), withA(cLow, 0)), null, Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.scale(1f, 0.28f, cx, base - s * 0.1f)
        canvas.drawCircle(cx, base - s * 0.1f, s * 1.7f, pn.grad(belly, 255))
        canvas.restore()

        // پف‌ها از عقب به جلو
        val order = (0 until n).sortedBy { rnd(i, 130 + it) }
        for (k in order) {
            val z = rnd(i, 130 + k)
            val dxn = ((k + 0.5f) / n - 0.5f) * 2f
            val prof = 1f - dxn * dxn * 0.6f
            val pulse = 1f + 0.045f * sin(t * 1.2f + rnd(i, 140 + k) * TAU)
            val r = s * (0.36f + 0.3f * rnd(i, 150 + k)) * (0.8f + 0.4f * prof) * pulse
            val drift = sin(t * 0.5f + rnd(i, 160 + k) * TAU) * r * 0.06f
            val px = cx + dxn * s * 1.1f + (rnd(i, 170 + k) - 0.5f) * s * 0.3f + drift
            val py = base - r * 0.75f - (1f - z) * s * 0.14f
            val al = (a * (0.8f + 0.18f * z)).toInt()
            val sh = RadialGradient(
                px - r * 0.32f, py - r * 0.42f, r * 1.3f,
                intArrayOf(withA(cTop, al), withA(cMid, al), withA(cLow, (al * 0.35f).toInt())),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
            )
            val bp = Path()
            blob(bp, px, py, r, r * 0.9f, i * 37 + k, 0.3f)
            canvas.drawPath(bp, pn.grad(sh, 255))
        }
        // نور لبه‌ای روی دو پفِ بالایی
        for (k in 0 until 2) {
            val r = s * (0.22f + 0.12f * rnd(i, 180 + k))
            val px = cx + (rnd(i, 190 + k) - 0.5f) * s * 1.4f - s * 0.1f
            val py = base - s * (0.95f + 0.3f * rnd(i, 200 + k))
            val sh = RadialGradient(px, py, r, intArrayOf(withA(Color.WHITE, (a * 0.38f).toInt()), withA(Color.WHITE, 0)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(px, py, r, pn.grad(sh, 255))
        }
    }

    // ================================================================ برگ

    private val AUTUMN = intArrayOf(
        0xFFE65100.toInt(), 0xFFFFA000.toInt(), 0xFFD84315.toInt(), 0xFFFBC02D.toInt(), 0xFFA1887F.toInt(), 0xFFC62828.toInt()
    )

    /** فصل مؤثر: اگر قلم فصل ثابتی دارد همان، وگرنه انتخاب کاربر در تنظیمات (۰ = خودکار). */
    private fun effSeason(forced: Int): Int = if (forced != 0) forced else FreeDesignNatureSettings.season

    private fun leafColor(col: Int, col2: Int, i: Int, season: Int = 0): Int {
        if (season == 3) {
            val c = AUTUMN[(rnd(i, 14) * AUTUMN.size).toInt().coerceIn(0, AUTUMN.size - 1)]
            return shade(c, 0.85f + 0.3f * rnd(i, 10), 0.9f + 0.2f * rnd(i, 11))
        }
        var m = mix(col, col2, rnd(i, 9) * 0.5f)
        if (season == 1) m = mix(m, 0xFFC5E1A5.toInt(), 0.45f)
        if (season == 2) m = shade(m, 0.85f, 1.05f)
        if (season == 4) m = mix(m, 0xFF8D6E63.toInt(), 0.6f)
        val h = hueShift(m, (rnd(i, 12) - 0.5f) * 16f)
        return shade(h, 0.82f + 0.32f * rnd(i, 10), 0.9f + 0.2f * rnd(i, 11))
    }

    /** در زمستان بخشی از برگ‌ها افتاده‌اند. */
    private fun skipLeaf(season: Int, i: Int): Boolean = season == 4 && rnd(i, 15) < 0.55f

    /**
     * یک برگ با دمبرگ، رگبرگ میانی و رگبرگ‌های فرعی. مبدأ = پیوندگاه دمبرگ؛ محور +x = جهت نوک.
     * در حالت سه‌بعدی [tilt] زاویهٔ چرخش برگ دور محور خودش است: پهنایش با cos(tilt) کم و زیاد می‌شود
     * و وقتی cos منفی است پشتِ روشن‌ترِ برگ دیده می‌شود؛ زیر برگ هم سایه می‌افتد.
     */
    private fun leaf(
        canvas: Canvas, pn: Pn, x: Float, y: Float, ang: Float, len: Float, col: Int, a: Int,
        seed: Int, d3: Boolean, tilt: Float, side: Float
    ) {
        if (len < 1.5f || a <= 0) return
        val cs = if (d3) cos(tilt) else 1f
        val acs = abs(cs)
        val wd = len * (0.30f + 0.09f * rnd(seed, 3)) * (0.18f + 0.82f * acs)
        val lowBulge = 0.9f + 0.22f * rnd(seed, 4)
        val path = Path()
        path.moveTo(0f, 0f)
        path.cubicTo(len * 0.12f, -wd * 1.15f, len * 0.62f, -wd * 1.0f, len, 0f)
        path.cubicTo(len * 0.58f, wd * lowBulge * 0.95f, len * 0.16f, wd * lowBulge * 1.12f, 0f, 0f)
        path.close()
        val deg = ang * RAD_TO_DEG

        if (d3) {
            // سایهٔ برگ روی «صفحهٔ پشت»
            canvas.save()
            canvas.translate(x + len * 0.1f, y + len * 0.16f)
            canvas.rotate(deg)
            canvas.drawPath(path, pn.fill(Color.BLACK, (a * 0.2f).toInt()))
            canvas.restore()
        }

        val face = if (cs >= 0f) col else mix(hueShift(col, -18f), Color.WHITE, 0.32f)
        val bright = if (d3) 0.62f + 0.5f * acs else 1f
        val lit = shade(face, min(1f, 1.2f * bright), 0.92f)
        val mid = shade(face, bright, 1f)
        val dark = shade(face, 0.62f * bright, 1.05f)

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(deg)
        if (side < 0f) canvas.scale(1f, -1f)

        val body = LinearGradient(0f, -wd, 0f, wd, intArrayOf(lit, mid, dark), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, pn.grad(body, a))
        canvas.drawPath(path, pn.line(shade(face, 0.45f, 1f), (a * 0.55f).toInt(), max(0.7f, len * 0.018f)))

        // رگبرگ میانی و رگبرگ‌های فرعی
        val rib = Path()
        rib.moveTo(0f, 0f)
        rib.quadTo(len * 0.5f, -wd * 0.1f, len * 0.95f, 0f)
        canvas.drawPath(rib, pn.line(shade(face, 1.35f, 0.45f), (a * 0.75f).toInt(), max(0.6f, len * 0.03f)))
        if (len > 8f) {
            val vc = shade(face, 1.3f, 0.5f)
            for (j in 1..4) {
                val vx = len * (0.12f + 0.16f * j)
                // نوک رگبرگ همیشه داخل لبهٔ برگ می‌ماند (پهنای برگ در x تقریباً sin(π·x/len) است)
                val ex = min(vx + len * 0.15f, len * 0.9f)
                val ey = wd * 0.72f * sin(ex / len * 3.1415927f)
                canvas.drawLine(vx, 0f, ex, -ey, pn.line(vc, (a * 0.32f).toInt(), max(0.5f, len * 0.014f)))
                canvas.drawLine(vx, 0f, ex, ey * lowBulge, pn.line(vc, (a * 0.32f).toInt(), max(0.5f, len * 0.014f)))
            }
        }
        // دمبرگ
        canvas.drawLine(-len * 0.17f, len * 0.03f, 0f, 0f, pn.line(shade(face, 0.55f, 0.9f), (a * 0.9f).toInt(), max(0.8f, len * 0.045f)))
        // درخشش (سه‌بعدی)
        if (d3 && acs > 0.2f) {
            val sp = Path()
            sp.moveTo(len * 0.22f, -wd * 0.4f)
            sp.quadTo(len * 0.48f, -wd * 0.62f, len * 0.74f, -wd * 0.3f)
            canvas.drawPath(sp, pn.line(Color.WHITE, (a * 0.3f * acs).toInt(), max(0.7f, len * 0.05f)))
        }
        canvas.restore()
    }

    /** برگ‌های درخت: هر برگ با اندازه، رنگ و زاویهٔ خودش از دمبرگ به مسیر وصل است؛ در حرکت، برگ‌ها می‌لرزند. */
    fun leaves(canvas: Canvas, pts: List<StrokePoint>, col: Int, col2: Int, size: Float, alpha: Int, t: Float, d3: Boolean, forcedSeason: Int = 0) {
        if (pts.isEmpty()) return
        val s = max(size, 3f)
        val a = alpha.coerceIn(0, 255)
        val season = effSeason(forcedSeason)
        val dens = FreeDesignNatureSettings.density
        val fr = frames(pts, capSp(pts, s * (if (d3) 1.0f else 1.25f) / dens, 100))
        val pn = Pn()
        val passes = if (d3) 2 else 1
        for (pass in 0 until passes) {
            for ((i, f) in fr.withIndex()) {
                if (skipLeaf(season, i)) continue
                val z = rnd(i, 3)
                if (d3 && ((z >= 0.5f) != (pass == 1))) continue
                val side = if (i % 2 == 0) 1f else -1f
                val ang = f.ang + side * (0.5f + 0.55f * rnd(i, 4))
                val len = s * (1.0f + 0.7f * rnd(i, 5)) * (if (d3) 0.8f + 0.4f * z else 1f)
                val flutter = sin(t * (1.3f + rnd(i, 6)) + rnd(i, 7) * TAU)
                val tilt = 0.5f + flutter * 0.9f + (rnd(i, 8) - 0.5f)
                leaf(canvas, pn, f.x, f.y, ang + flutter * 0.1f, len, leafColor(col, col2, i, season), a, i, d3, tilt, side)
            }
        }
    }

    /** برگ‌های جداشده از مسیر که با باد می‌روند و در هوا می‌چرخند (قلم «باد و برگ‌ها»). */
    fun windLeaves(canvas: Canvas, pts: List<StrokePoint>, col: Int, col2: Int, size: Float, alpha: Int, t: Float, d3: Boolean) {
        if (pts.isEmpty()) return
        val s = max(size, 3f)
        val a = alpha.coerceIn(0, 255)
        val season = effSeason(0)
        val dens = FreeDesignNatureSettings.density
        val dirSign = if (FreeDesignNatureSettings.wind < -0.05f) -1f else 1f
        val fr = frames(pts, capSp(pts, s * 1.6f / dens, 60))
        val pn = Pn()
        for ((i, f) in fr.withIndex()) {
            for (k in 0 until 3) {
                val id = i * 3 + k
                val u = fract(t * (0.22f + 0.2f * rnd(id, 1)) + rnd(id, 2))
                val ph = rnd(id, 3) * TAU
                val x = f.x + dirSign * u * s * 9f + sin(u * TAU * 1.5f + ph) * s * 0.8f
                val y = f.y + u * s * 2.2f + cos(u * TAU * 1.2f + ph) * s * 0.6f
                val fade = sin(u * 3.1415927f)
                val len = s * (0.7f + 0.5f * rnd(id, 4))
                val spin = u * TAU * 2f + ph
                val tilt = t * 2.2f * (0.6f + rnd(id, 5)) + ph
                if (skipLeaf(season, id)) continue
                leaf(canvas, pn, x, y, spin, len, leafColor(col, col2, id, season), (a * fade).toInt(), id, d3, tilt, if (k % 2 == 0) 1f else -1f)
            }
        }
    }

    // ================================================================ شاخه

    /** یک لولهٔ مخروطی (ضخیم‌ترین در ابتدا) از روی نقطه‌های xs/ys؛ در سه‌بعدی سایه و حجم هم دارد. */
    private fun tube(
        canvas: Canvas, pn: Pn, xs: FloatArray, ys: FloatArray, n: Int, w0: Float, w1: Float,
        bark: Int, a: Int, d3: Boolean, light: Float, seed: Int
    ) {
        if (n < 2) return
        val dark = shade(bark, 0.5f * light, 1.05f)
        val mid = shade(bark, light, 1f)
        val hi = shade(bark, min(1f, 1.4f * light), 0.65f)
        val last = (n - 1).toFloat()

        fun wAt(i: Int): Float = max(0.8f, w0 + (w1 - w0) * ((i - 0.5f) / last))

        if (d3) {
            val ox = w0 * 0.22f
            val oy = w0 * 0.35f
            for (i in 1 until n) {
                canvas.drawLine(xs[i - 1] + ox, ys[i - 1] + oy, xs[i] + ox, ys[i] + oy, pn.line(Color.BLACK, (a * 0.18f).toInt(), wAt(i)))
            }
        }
        for (i in 1 until n) {
            canvas.drawLine(xs[i - 1], ys[i - 1], xs[i], ys[i], pn.line(dark, a, wAt(i) * (if (d3) 1.1f else 1.16f)))
        }
        for (i in 1 until n) {
            canvas.drawLine(xs[i - 1], ys[i - 1], xs[i], ys[i], pn.line(mid, a, wAt(i)))
        }
        // شیارهای پوست درخت
        for (i in 1 until n) {
            val w = wAt(i)
            if (w < 2.5f || rnd(seed, i + 300) < 0.45f) continue
            val dx = xs[i] - xs[i - 1]
            val dy = ys[i] - ys[i - 1]
            val ln = max(0.001f, hypot(dx, dy))
            val o = (rnd(seed, i + 600) - 0.5f) * w * 0.6f
            val nx = -dy / ln * o
            val ny = dx / ln * o
            canvas.drawLine(xs[i - 1] + nx, ys[i - 1] + ny, xs[i] + nx, ys[i] + ny, pn.line(dark, (a * 0.3f).toInt(), max(0.6f, w * 0.07f)))
        }
        // نورِ بالا-چپ
        val hx = -w0 * (if (d3) 0.18f else 0.12f)
        val hy = -w0 * (if (d3) 0.2f else 0.14f)
        for (i in 1 until n) {
            val sc = wAt(i) / max(0.001f, w0)
            canvas.drawLine(
                xs[i - 1] + hx * sc, ys[i - 1] + hy * sc, xs[i] + hx * sc, ys[i] + hy * sc,
                pn.line(hi, (a * (if (d3) 0.75f else 0.6f)).toInt(), max(0.6f, wAt(i) * 0.34f))
            )
        }
        if (d3) {
            val rx = w0 * 0.22f
            val ry = w0 * 0.25f
            for (i in 1 until n) {
                val sc = wAt(i) / max(0.001f, w0)
                canvas.drawLine(
                    xs[i - 1] + rx * sc, ys[i - 1] + ry * sc, xs[i] + rx * sc, ys[i] + ry * sc,
                    pn.line(dark, (a * 0.5f).toInt(), max(0.5f, wAt(i) * 0.25f))
                )
            }
        }
    }

    private class LeafSpec(val x: Float, val y: Float, val ang: Float, val len: Float, val seed: Int, val side: Float, val z: Float)

    private class Tw(
        val canvas: Canvas, val pn: Pn, val bark: Int, val leafCol: Int, val s: Float, val a: Int,
        val t: Float, val d3: Boolean, val leafy: Boolean, val season: Int
    ) {
        val leaves = ArrayList<LeafSpec>()
    }

    /** یک سرشاخه با خمیدگی طبیعی، حداکثر دو سطح انشعاب و (در حالت «با برگ») برگ‌های کنار و نوک. */
    private fun twig(c: Tw, x: Float, y: Float, ang: Float, len: Float, w: Float, depth: Int, seed: Int, light: Float) {
        if (len < c.s * 0.5f) return
        val segs = 5
        val xs = FloatArray(segs + 1)
        val ys = FloatArray(segs + 1)
        xs[0] = x
        ys[0] = y
        var ca = ang
        val step = len / segs
        for (k in 1..segs) {
            ca += (rnd(seed, k) - 0.5f) * 0.34f
            val sway = sin(c.t * 1.25f + seed * 0.37f + k * 0.45f) * 0.03f * k
            val na = ca + sway
            xs[k] = xs[k - 1] + cos(na) * step
            ys[k] = ys[k - 1] + sin(na) * step
        }
        tube(c.canvas, c.pn, xs, ys, segs + 1, w, w * 0.3f, c.bark, c.a, c.d3, light, seed)

        if (depth < 2) {
            for (kk in 2..3) {
                if (rnd(seed, 20 + kk) <= 0.42f) continue
                val dir = if (rnd(seed, 30 + kk) > 0.5f) 1f else -1f
                val base = atan2(ys[kk + 1] - ys[kk], xs[kk + 1] - xs[kk])
                twig(
                    c, xs[kk], ys[kk], base + dir * (0.5f + 0.45f * rnd(seed, 40 + kk)),
                    len * (0.5f + 0.15f * rnd(seed, 50 + kk)), w * 0.6f, depth + 1, seed * 7 + kk * 13 + 1, light * 0.97f
                )
            }
        }
        if (c.leafy) {
            val tipAng = atan2(ys[segs] - ys[segs - 1], xs[segs] - xs[segs - 1])
            c.leaves.add(LeafSpec(xs[segs], ys[segs], tipAng, c.s * (0.85f + 0.5f * rnd(seed, 60)), seed * 3 + 1, 1f, rnd(seed, 61)))
            for (k in 2 until segs) {
                val side = if ((k + seed) % 2 == 0) 1f else -1f
                val la = atan2(ys[k] - ys[k - 1], xs[k] - xs[k - 1]) + side * (0.7f + 0.4f * rnd(seed, 70 + k))
                c.leaves.add(LeafSpec(xs[k], ys[k], la, c.s * (0.7f + 0.45f * rnd(seed, 80 + k)), seed * 5 + k, side, rnd(seed, 90 + k)))
            }
        }
    }

    /** گل پنج‌پر با پرچم‌های زرد؛ در سه‌بعدی سایه و حجم هم دارد. */
    private fun flower(canvas: Canvas, pn: Pn, x: Float, y: Float, r: Float, col: Int, a: Int, seed: Int, d3: Boolean, spin: Float) {
        if (r < 1.5f || a <= 0) return
        if (d3) {
            canvas.drawCircle(x + r * 0.12f, y + r * 0.2f, r * 0.95f, pn.fill(Color.BLACK, (a * 0.15f).toInt()))
        }
        val c = shade(hueShift(col, (rnd(seed, 16) - 0.5f) * 14f), 0.9f + 0.2f * rnd(seed, 17), 0.9f + 0.2f * rnd(seed, 18))
        val petal = Path()
        petal.moveTo(0f, 0f)
        petal.cubicTo(r * 0.2f, -r * 0.55f, r * 0.95f, -r * 0.5f, r, 0f)
        petal.cubicTo(r * 0.95f, r * 0.5f, r * 0.2f, r * 0.55f, 0f, 0f)
        petal.close()
        val sh = LinearGradient(
            0f, 0f, r, 0f,
            intArrayOf(mix(c, Color.WHITE, 0.75f), c, shade(c, 0.8f, 1.1f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(spin * RAD_TO_DEG)
        for (k in 0 until 5) {
            canvas.save()
            canvas.rotate(k * 72f)
            canvas.drawPath(petal, pn.grad(sh, a))
            canvas.drawPath(petal, pn.line(shade(c, 0.6f, 1f), (a * 0.35f).toInt(), max(0.5f, r * 0.03f)))
            canvas.restore()
        }
        canvas.drawCircle(0f, 0f, r * 0.18f, pn.fill(0xFFFFD54F.toInt(), a))
        for (k in 0 until 6) {
            val an = k * TAU / 6f
            canvas.drawCircle(cos(an) * r * 0.3f, sin(an) * r * 0.3f, max(0.5f, r * 0.05f), pn.fill(0xFFFF8F00.toInt(), a))
        }
        canvas.restore()
    }

    /**
     * شاخهٔ درخت: خطِ اصلیِ مخروطی روی مسیر + سرشاخه‌های متناوب در دو طرف.
     * [leafy] = true → با برگ؛ [leafCol] رنگ برگ؛ [flowerCol] ≠ 0 → به‌جای بیشتر برگ‌ها شکوفه؛
     * [forcedSeason] فصل ثابت قلم (مثلاً ۳ = پاییز)؛ [falling] = برگ‌هایی که از شاخه می‌افتند.
     */
    fun branch(
        canvas: Canvas, pts: List<StrokePoint>, bark: Int, leafCol: Int, size: Float, alpha: Int, t: Float,
        d3: Boolean, leafy: Boolean, forcedSeason: Int = 0, flowerCol: Int = 0, falling: Boolean = false
    ) {
        if (pts.isEmpty()) return
        val s = max(size, 3f)
        val a = alpha.coerceIn(0, 255)
        val pn = Pn()
        val season = effSeason(forcedSeason)
        val dens = FreeDesignNatureSettings.density
        val c = Tw(canvas, pn, bark, leafCol, s, a, t, d3, leafy, season)
        val leafCol2 = hueShift(leafCol, 28f)

        val sp = max(s * 0.4f, pathLen(pts) / 150f)
        val fr = frames(pts, sp)
        val n = fr.size
        if (n < 2) {
            twig(c, fr[0].x, fr[0].y, -HALF_PI, s * 2.4f, s * 0.42f, 0, 7, 1f)
        } else {
            val xs = FloatArray(n) { fr[it].x }
            val ys = FloatArray(n) { fr[it].y }
            for (iter in 0 until 2) {
                for (i in 1 until n - 1) {
                    xs[i] = (xs[i - 1] + 2f * xs[i] + xs[i + 1]) / 4f
                    ys[i] = (ys[i - 1] + 2f * ys[i] + ys[i + 1]) / 4f
                }
            }
            val w0 = s * 0.6f
            val w1 = s * 0.17f
            tube(canvas, pn, xs, ys, n, w0, w1, bark, a, d3, 1f, 11)

            val last = (n - 1).toFloat()
            val stepIdx = max(max(2, (s * 2.4f / sp / dens).toInt()), n / 40)
            var j = 0
            var i = max(1, stepIdx / 2)
            while (i < n - 1) {
                val u = i / last
                val ang = atan2(ys[i + 1] - ys[i - 1], xs[i + 1] - xs[i - 1])
                val side = if (j % 2 == 0) 1f else -1f
                val tl = s * (1.4f + 1.6f * rnd(j, 201)) * (1f - 0.45f * u)
                val tw = max(1f, (w0 + (w1 - w0) * u) * 0.55f)
                twig(c, xs[i], ys[i], ang + side * (0.5f + 0.35f * rnd(j, 202)), tl, tw, 0, j * 17 + 5, 0.95f)
                j++
                i += stepIdx
            }
            val tipAng = atan2(ys[n - 1] - ys[n - 2], xs[n - 1] - xs[n - 2])
            for (d in 0..1) {
                val dir = if (d == 0) 1f else -1f
                twig(c, xs[n - 1], ys[n - 1], tipAng + dir * 0.38f, s * (1.2f + 0.5f * rnd(d, 203)), w1 * 0.9f, 1, 900 + d * 31, 0.95f)
            }

            if (leafy) {
                var k = 0
                var q = max(1, stepIdx / 2)
                val gap = max(1, (s * 1.3f / sp / dens).toInt())
                while (q < n - 1) {
                    val ang = atan2(ys[q + 1] - ys[q - 1], xs[q + 1] - xs[q - 1])
                    val side = if (k % 2 == 0) -1f else 1f
                    c.leaves.add(
                        LeafSpec(
                            xs[q], ys[q], ang + side * (0.65f + 0.4f * rnd(k, 210)),
                            s * (0.9f + 0.4f * rnd(k, 211)), 5000 + k, side, rnd(k, 212)
                        )
                    )
                    k++
                    q += gap
                }
                c.leaves.add(LeafSpec(xs[n - 1], ys[n - 1], tipAng, s * 1.2f, 6000, 1f, 0.9f))
            }
        }

        if (leafy) {
            val list = if (d3) c.leaves.sortedBy { it.z } else c.leaves
            for (lf in list) {
                if (skipLeaf(season, lf.seed)) continue
                val flutter = sin(t * (1.3f + rnd(lf.seed, 6)) + rnd(lf.seed, 7) * TAU)
                val tilt = 0.5f + flutter * 0.9f + (rnd(lf.seed, 8) - 0.5f)
                val len = lf.len * (if (d3) 0.8f + 0.4f * lf.z else 1f)
                if (flowerCol != 0 && season != 4 && rnd(lf.seed, 13) < 0.7f) {
                    flower(canvas, pn, lf.x, lf.y, len * 0.62f, flowerCol, a, lf.seed, d3, flutter * 0.25f + lf.ang)
                } else {
                    leaf(canvas, pn, lf.x, lf.y, lf.ang + flutter * 0.08f, len, leafColor(leafCol, leafCol2, lf.seed, season), a, lf.seed, d3, tilt, lf.side)
                }
            }
            if (falling && c.leaves.isNotEmpty()) {
                val dirSign = if (FreeDesignNatureSettings.wind < -0.05f) -1f else 1f
                val cnt = min(10, c.leaves.size)
                for (m in 0 until cnt) {
                    val src = c.leaves[(m * 7) % c.leaves.size]
                    val u = fract(t * 0.16f + rnd(m, 300))
                    val x = src.x + sin(t * 1.1f + m) * s * 1.1f + dirSign * u * s * 3f
                    val y = src.y + u * s * 8f
                    val fade = sin(u * 3.1415927f)
                    val col = if (flowerCol != 0) flowerCol else leafColor(leafCol, leafCol2, 7000 + m, season)
                    if (flowerCol != 0) flower(canvas, pn, x, y, s * 0.4f, col, (a * fade).toInt(), 7000 + m, d3, u * TAU)
                    else leaf(canvas, pn, x, y, u * TAU * 1.5f + m, s * 0.9f, col, (a * fade).toInt(), 7000 + m, d3, t * 2f + m, if (m % 2 == 0) 1f else -1f)
                }
            }
        }
    }

    // ================================================================ پس‌زمینهٔ متحرک

    /** جلوهٔ متحرک پشت متن ویرایشگر اصلی: ۱ = باران، ۲ = برف، ۳ = برگ‌های ریزان. (تنظیمات باید پیش‌تر load شده باشد.) */
    fun backgroundFx(canvas: Canvas, w: Float, h: Float, fx: Int, t: Float, alpha: Int) {
        if (fx == 0 || w <= 0f || h <= 0f) return
        val a = alpha.coerceIn(0, 255)
        val pn = Pn()
        val inten = FreeDesignNatureSettings.rainIntensity
        val wind = FreeDesignNatureSettings.wind
        val unit = max(8f, min(w, h) / 22f)
        when (fx) {
            1 -> {
                val n = (70 * inten).toInt().coerceIn(15, 160)
                for (i in 0 until n) {
                    val u = fract(t * (0.55f + 0.5f * rnd(i, 1)) * (0.7f + 0.4f * inten) + rnd(i, 2))
                    val y = u * (h + unit * 3f) - unit
                    val x = rnd(i, 3) * w * 1.3f - w * 0.15f + y * wind
                    val len = unit * (0.9f + 0.9f * rnd(i, 4))
                    canvas.drawLine(x - wind * len, y - len, x, y, pn.line(0xFF90CAF9.toInt(), (a * (0.25f + 0.4f * rnd(i, 5))).toInt(), max(1f, unit * 0.07f)))
                }
            }
            2 -> {
                val n = (60 * inten).toInt().coerceIn(15, 140)
                for (i in 0 until n) {
                    val u = fract(t * (0.07f + 0.07f * rnd(i, 1)) + rnd(i, 2))
                    val y = u * (h + unit * 2f) - unit
                    val x = rnd(i, 3) * w + sin(t * 0.8f + rnd(i, 4) * TAU) * unit * 0.8f + y * wind * 0.4f
                    val r = unit * (0.1f + 0.2f * rnd(i, 5))
                    canvas.drawCircle(x, y, r, pn.fill(Color.WHITE, (a * (0.5f + 0.4f * rnd(i, 6))).toInt()))
                }
            }
            else -> {
                val n = (14 * FreeDesignNatureSettings.density).toInt().coerceIn(5, 30)
                for (i in 0 until n) {
                    val u = fract(t * (0.04f + 0.05f * rnd(i, 1)) + rnd(i, 2))
                    val y = u * (h + unit * 4f) - unit * 2f
                    val x = rnd(i, 3) * w + sin(t * 0.7f + rnd(i, 4) * TAU) * unit * 2f + y * wind * 0.5f
                    val col = leafColor(0xFF66BB6A.toInt(), 0xFFAED581.toInt(), i, effSeason(0).let { if (it == 0) 3 else it })
                    leaf(canvas, pn, x, y, t * 0.9f + rnd(i, 5) * TAU, unit * (1.1f + 0.8f * rnd(i, 6)), col, (a * 0.8f).toInt(), i, true, t * 1.6f + rnd(i, 7) * TAU, if (i % 2 == 0) 1f else -1f)
                }
            }
        }
    }
}
