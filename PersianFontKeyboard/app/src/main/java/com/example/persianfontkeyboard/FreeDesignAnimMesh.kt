package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * لوله‌ها و فنرهای سه‌بعدیِ «متحرک» با مش واقعی (به‌جای ترفند دوبعدی).
 *
 * قبلاً این قلم‌ها با خط و گرادیان دوبعدی کشیده می‌شدند و چرخش لمسی ([FreeDesign3DRotate]) فقط مسیر را
 * می‌چرخاند. حالا مثل قلم‌های ثابت، یک مش پیوسته ([FreeDesignTube3D.tube]) در طول مسیر ساخته می‌شود و با
 * [Mini3D.draw] (نور، براقیت، عمق و [Mini3D.userRot]) کشیده می‌شود؛ پس هنگام چرخش واقعاً سه‌بعدی است.
 *
 * انیمیشن حفظ شده: رنگ‌ها و برجستگی‌ها هر فریم از ساعت انیمیشن ([t]) دوباره محاسبه می‌شوند
 * (نوارهای لغزان، چشمک LED، رنگین‌کمان، فنر در حال پیچیدن و ...).
 *
 * قلم‌هایی که اینجا رسم می‌شوند ([handles]) نباید پیش از رسم مسیرشان چرخانده شود؛ چرخش را خودِ مش می‌گیرد.
 *
 * سبکی: لوله حداکثر ۱۱۰ حلقه و فنر حداکثر ۶۰۰ حلقه (تقسیم بر تعداد رشته‌ها) دارد و بدون چرخش فقط نیمهٔ رو به بیننده ساخته می‌شود؛
 * اگر هر خطایی رخ دهد [draw] مقدار false برمی‌گرداند و رسم قدیمی (دوبعدی) انجام می‌شود.
 */
internal object FreeDesignAnimMesh {

    const val F_OLD = 0
    const val F_MORE_TUBE = 1
    const val F_MORE_COIL = 2
    const val F_PRO_TUBE = 3
    const val F_PRO_COIL = 4
    const val F_ELITE_TUBE = 5

    private val T = FreeDesignTube3D
    private const val TUBE_RINGS = 110
    private const val COIL_RINGS = 600

    /** آیا این قلم با مش رسم می‌شود (و در نتیجه مسیرش پیش از رسم چرخانده نمی‌شود)؟ */
    fun handles(id: String): Boolean =
        id == "anim_3d_tube" || id == "anim_3d_chrome" || id == "anim_3d_spring" ||
            id.startsWith("anim_3d_t_") || id.startsWith("anim_3d_c_") ||
            id.startsWith("anim_3d_p_t_") || id.startsWith("anim_3d_p_c_") ||
            id.startsWith("anim_3d_e_t_")

    /**
     * @param fam یکی از F_*؛ [v] شمارهٔ نوع داخل همان خانواده (برای F_OLD: ۰ لوله، ۱ کروم، ۲ فنر)
     * @return true اگر با مش کشیده شد
     */
    fun draw(
        canvas: Canvas, raw: List<StrokePoint>, fam: Int, v: Int,
        c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean
    ): Boolean {
        if (raw.isEmpty()) return false
        return try {
            val isCoil = fam == F_MORE_COIL || fam == F_PRO_COIL || (fam == F_OLD && v == 2)
            if (isCoil) drawCoil(canvas, raw, fam, v, c1, c2, size, a, t, live)
            else drawTube(canvas, raw, fam, v, c1, c2, size, a, t, live)
            true
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }

    // ---------------------------------------------------------------- ابزارها

    private fun shade(c: Int, v: Float, s: Float = 1f): Int = FreeDesignPens3D.shade(c, v, s)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun mix(a: Int, b: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), bl.coerceIn(0, 255))
    }

    private fun hue(h: Float, s: Float, v: Float): Int =
        Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s, v))

    /** عدد شبه‌تصادفیِ قطعی در [0,1) برای حلقهٔ i و ویژگی k. */
    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    /** باقی‌ماندهٔ همیشه‌مثبت (برای نوارهای لغزان). */
    private fun band(d: Float, period: Float, shift: Float): Float {
        val p = period.coerceAtLeast(0.001f)
        return (((d + shift) % p) + p) % p
    }

    private fun softPath(pts: List<StrokePoint>): Path {
        val pp = T.projected(pts)
        val path = Path()
        path.moveTo(pp[0], pp[1])
        var k = 2
        while (k + 1 < pp.size) {
            path.lineTo(pp[k], pp[k + 1])
            k += 2
        }
        return path
    }

    private fun glow(canvas: Canvas, pts: List<StrokePoint>, color: Int, alpha: Int, width: Float, blur: Float) {
        if (alpha <= 0 || width <= 0f) return
        val p = FreeDesignPens3D.stroke(color, alpha, width, Paint.Cap.ROUND)
        p.maskFilter = BlurMaskFilter(blur.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(softPath(pts), p)
    }

    /**
     * مش را روی بوم می‌گذارد. مرکز مش (مثل قلم‌های ثابت) دور مرکز کل ضربه ([Mini3D.rotCenter]) می‌چرخد
     * و خودِ مش با [Mini3D.userRot] داخل [Mini3D.draw] می‌چرخد.
     */
    private fun place(canvas: Canvas, sp: FreeDesignTube3D.Spine, mesh: Mini3D.Mesh, pts: List<StrokePoint>, base: Int, alpha: Int, gloss: Float) {
        var x = sp.cx
        var y = sp.cy
        var k = 1f
        val ur = Mini3D.userRot.get()
        if (ur != null && ur.size >= 9) {
            val rc = Mini3D.rotCenter.get()
            val cx: Float
            val cy: Float
            if (rc != null && rc.size >= 2) {
                cx = rc[0]
                cy = rc[1]
            } else {
                val c = FreeDesign3DRotate.centerOf(pts)
                cx = c[0]
                cy = c[1]
            }
            val vx = sp.cx - cx
            val vy = -(sp.cy - cy)
            val fx = ur[0] * vx + ur[1] * vy
            val fy = ur[3] * vx + ur[4] * vy
            val fz = ur[6] * vx + ur[7] * vy
            x = cx + fx
            y = cy - fy
            k = (1f + fz * 0.0009f).coerceIn(0.6f, 1.5f)
        }
        Mini3D.draw(canvas, mesh, x, y, sp.sc * k, 0f, 0f, 0f, base, alpha.coerceIn(0, 255), gloss)
    }

    // ---------------------------------------------------------------- لوله‌ها

    private class Look {
        /** شعاع لوله نسبت به اندازهٔ قلم */
        var r = 0.7f
        var gloss = 0.75f
        var alphaMul = 1f
        var base = 0
        var glowColor = 0
        var glowAlpha = 0f
        var glowWidth = 0f
        var glowBlur = 0.9f
        /** رگهٔ سفید باریک روی لوله (نئون) */
        var core = false
        /** (شمارهٔ حلقه، فاصله) -> رنگ حلقه؛ null = رنگ پایه */
        var colorAt: ((Int, Float) -> Int)? = null
        /** (شمارهٔ حلقه، فاصله) -> ضریب شعاع؛ null = ۱ */
        var radiusAt: ((Int, Float) -> Float)? = null
    }

    private fun tubeLook(fam: Int, v: Int, c1: Int, c2: Int, s: Float, ph: Float, live: Boolean): Look {
        val L = Look()
        L.base = c1
        val twoPi = 2f * PI.toFloat()
        when (fam) {
            F_OLD -> if (v == 1) {
                // کروم آینه‌ای: سطح روشن و جرقهٔ سفید لغزان
                L.gloss = 0.95f
                L.base = shade(c1, 1.15f, 0.5f)
                L.colorAt = { _, d -> if (band(d, s * 5f, -ph * s * 5f) < s * 0.5f) Color.WHITE else shade(c1, 1.15f, 0.5f) }
            } else {
                // لولهٔ براق با حلقه‌های تیرهٔ لغزان
                L.gloss = 0.75f
                L.colorAt = { _, d -> if (band(d, s * 2f, -ph * s * 3f) < s * 0.3f) shade(c1, 0.7f) else c1 }
            }

            F_MORE_TUBE -> when (v) {
                0 -> { // نئون
                    val pulse = if (live) 0.75f + 0.25f * sin(ph * 4f) else 1f
                    L.gloss = 0.7f
                    L.core = true
                    L.glowColor = c1
                    L.glowAlpha = 0.3f * pulse
                    L.glowWidth = 2.4f
                    L.glowBlur = s * 0.9f
                }
                1 -> { // نی آبنباتی
                    val white = 0xFFF5F5F5.toInt()
                    L.base = white
                    L.gloss = 0.8f
                    L.colorAt = { _, d -> if (band(d, s * 1.5f, ph * s * 2f) < s * 0.55f) c1 else white }
                }
                2 -> { // شیشه‌ای
                    L.alphaMul = 0.55f
                    L.gloss = 0.9f
                }
                3 -> { // طلایی
                    L.gloss = 0.95f
                    L.colorAt = { _, d -> if (band(d, s * 4.5f, -ph * s * 4.5f) < s * 0.45f) shade(c1, 1.4f, 0.3f) else c1 }
                }
                4 -> { // گدازه
                    val dark = shade(c1, 0.8f)
                    L.base = dark
                    L.gloss = 0.5f
                    L.colorAt = { _, d ->
                        val x = sin(d * 0.18f + ph * 3f)
                        if (x > 0.25f) mix(c2, 0xFFFFF59D.toInt(), (x - 0.25f) * 1.2f) else dark
                    }
                    L.radiusAt = { _, d -> 1f + 0.12f * max(0f, sin(d * 0.18f + ph * 3f)) }
                }
                5 -> { // یخی
                    L.alphaMul = 0.75f
                    L.gloss = 0.9f
                    L.colorAt = { i, _ -> if (hr(i, 1) > 0.9f) Color.WHITE else c1 }
                }
                6 -> { // طناب
                    L.gloss = 0.4f
                    L.colorAt = { _, d -> if (band(d, s * 0.7f, ph * s * 2f) < s * 0.28f) mix(c1, c2, 0.6f) else c1 }
                    L.radiusAt = { _, d -> 1f + 0.06f * sin(d / (s * 0.7f) * twoPi) }
                }
                else -> { // ریسهٔ LED
                    val step = if (live) (ph * 6f).toInt() else 0
                    val period = s * 1.1f
                    L.gloss = 0.6f
                    L.colorAt = { _, d ->
                        val idx = floor(d / period).toInt()
                        val fr = band(d, period, 0f) / period
                        val bump = sin(PI.toFloat() * fr)
                        if (bump > 0.5f) (if ((idx + step) % 4 == 0) c2 else shade(c2, 0.4f)) else c1
                    }
                    L.radiusAt = { _, d ->
                        val fr = band(d, period, 0f) / period
                        val b = sin(PI.toFloat() * fr)
                        1f + 0.4f * b * b
                    }
                }
            }

            F_PRO_TUBE -> {
                L.r = 0.75f
                when (v) {
                    0 -> { // نئون کرومی
                        L.base = shade(c1, 0.6f)
                        L.gloss = 0.95f
                        L.core = true
                        L.glowColor = c1
                        L.glowAlpha = 0.5f
                        L.glowWidth = 2.8f
                        L.glowBlur = s * 0.9f
                    }
                    1 -> { // آدامس
                        L.gloss = 0.85f
                        L.colorAt = { i, _ -> if (hr(i, 1) > 0.82f) c2 else c1 }
                    }
                    2 -> { // مس: نوارهای تیره و برق
                        L.gloss = 0.95f
                        L.colorAt = { _, d ->
                            val p = band(d, s * 2.75f, -ph * s * 3f)
                            if (p < s * 0.35f) shade(c1, 0.45f) else if (p < s * 0.55f) c2 else c1
                        }
                    }
                    3 -> { // زمرد
                        L.alphaMul = 0.7f
                        L.gloss = 0.95f
                        L.colorAt = { _, d -> if (band(d, s * 5.7f, -ph * s * 6f) < s * 1.2f) c2 else c1 }
                    }
                    4 -> { // کابل
                        val dark = shade(c1, 0.7f)
                        L.base = shade(c2, 0.55f)
                        L.gloss = 0.5f
                        L.colorAt = { _, d ->
                            val seg = floor((d - ph * s * 2f) / (s * 0.9f)).toInt()
                            if (seg % 2 == 0) c1 else dark
                        }
                    }
                    5 -> { // شلنگ رنگین‌کمان
                        L.gloss = 0.7f
                        L.colorAt = { _, d -> hue(d / (s * 8f) * 60f + ph * 60f, 0.8f, 0.95f) }
                    }
                    6 -> { // ماگما
                        val fl = if (live) 0.7f + 0.3f * sin(ph * 6f) else 0.85f
                        L.gloss = 0.4f
                        L.glowColor = c2
                        L.glowAlpha = 0.5f * fl
                        L.glowWidth = 0.9f * 1.5f
                        L.glowBlur = s * 0.5f
                        L.colorAt = { _, d -> if (band(d, s * 2.3f, 0f) < s * 1.6f) mix(c1, c2, fl) else c1 }
                    }
                    7 -> { // کهکشان
                        L.gloss = 0.8f
                        L.glowColor = c2
                        L.glowAlpha = 0.35f
                        L.glowWidth = 1.1f
                        L.glowBlur = s * 0.4f
                        L.colorAt = { i, _ ->
                            if (hr(i, 1) > 0.8f) {
                                val tw = if (live) 0.4f + 0.6f * abs(sin(ph * 2f + i * 1.3f)) else 0.9f
                                mix(c1, mix(c2, Color.WHITE, 0.6f), tw)
                            } else c1
                        }
                    }
                    else -> { // یخ‌زده
                        L.alphaMul = 0.85f
                        L.gloss = 0.95f
                        L.colorAt = { i, _ -> if (hr(i, 1) > 0.84f) Color.WHITE else c1 }
                    }
                }
            }

            else -> { // F_ELITE_TUBE
                L.r = 0.75f
                if (v == 0) { // عصای شکلاتی
                    L.base = c2
                    L.gloss = 0.9f
                    val period = s * 1.7f
                    L.colorAt = { _, d -> if (band(d, period, ph * s * 2.5f) < period * 0.5f) c1 else c2 }
                } else { // شیشهٔ رنگین‌کمان
                    L.alphaMul = 0.82f
                    L.gloss = 0.9f
                    L.colorAt = { _, d -> hue(d / (s * 8f) * 80f + ph * 60f, 0.7f, 0.95f) }
                }
            }
        }
        return L
    }

    private fun drawTube(
        canvas: Canvas, raw: List<StrokePoint>, fam: Int, v: Int,
        c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean
    ) {
        val s = max(size, 2f)
        val pts = T.smooth(raw)
        val look = tubeLook(fam, v, c1, c2, s, if (live) t else 0f, live)
        val r = s * look.r
        val sp = T.spine(pts, max(1.5f, r * 0.45f), TUBE_RINGS, r * 2f) ?: return
        val unrotated = Mini3D.userRot.get() == null

        if (look.glowColor != 0) {
            glow(canvas, pts, look.glowColor, (a * look.glowAlpha).toInt(), s * look.glowWidth, look.glowBlur)
        }
        if (unrotated) {
            // سایهٔ پیوستهٔ زیر لوله (با چرخش دیگر معنا ندارد)
            val shadow = FreeDesignPens3D.stroke(Color.BLACK, (a * 0.2f).toInt(), r * 1.7f, Paint.Cap.ROUND)
            canvas.save()
            canvas.translate(s * 0.25f, s * 0.38f)
            canvas.drawPath(FreeDesignPens.smoothPath(pts), shadow)
            canvas.restore()
        }

        val ca = look.colorAt
        val rf = look.radiusAt
        var cb: ((Int) -> Int)? = null
        if (ca != null) cb = { i -> ca(i, sp.d[i]) }
        val body = T.tube(sp, 16, unrotated, colorAt = cb) { i, _, dist, _, o ->
            val m = if (rf == null) 1f else rf(i, dist)
            o[2] = r * m
            o[3] = r * m
        }
        var mesh = body
        if (look.core) {
            val core = T.tube(sp, 8, unrotated, colorAt = { Color.WHITE }) { _, _, _, _, o ->
                o[1] = r * 0.78f
                o[2] = r * 0.3f
                o[3] = r * 0.3f
            }
            mesh = body + core
        }
        place(canvas, sp, mesh, pts, look.base, (a * look.alphaMul).toInt(), look.gloss)
    }

    // ---------------------------------------------------------------- فنرها

    private fun drawCoil(
        canvas: Canvas, raw: List<StrokePoint>, fam: Int, v: Int,
        c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean
    ) {
        val s = max(size, 2f)
        val pts = T.smooth(raw)
        val twoPi = 2f * PI.toFloat()

        var cols = intArrayOf(c1)
        var rad = s * 0.8f
        var pitch = s * 1.5f
        var diameter = s * 0.3f
        var shift = if (live) t * 4f else 0f
        var alphaMul = 1f
        var gloss = 0.6f
        var glowAlpha = 0f
        var glowWidth = 0f
        var glowBlur = s * 0.8f
        var rungs = false

        when (fam) {
            F_OLD -> Unit
            F_MORE_COIL -> {
                cols = when (v) {
                    0 -> intArrayOf(c1, c2)
                    5 -> intArrayOf(c1, c2, hueShift(c1, 240f))
                    else -> intArrayOf(c1)
                }
                val rMul = if (v == 1) 1.15f else if (v == 2) 0.55f else 1f
                val wMul = if (v == 1) 1.5f else if (v == 2) 0.6f else if (v == 4 || v == 5) 0.8f else 1f
                val kMul = if (v == 1) 0.8f else if (v == 2) 1.8f else 1f
                rad = s * 0.8f * rMul
                diameter = s * 0.3f * wMul
                pitch = s * 1.5f / kMul
                if (v == 3 || v == 4) gloss = 0.9f
                if (v == 4) {
                    glowAlpha = 0.16f
                    glowWidth = s * 1.2f
                }
            }
            else -> { // F_PRO_COIL
                cols = if (v == 2 || v == 5) intArrayOf(c1, c2) else intArrayOf(c1)
                rad = s * (if (v == 1) 1.1f else if (v == 3) 0.75f else 0.9f)
                pitch = s * (if (v == 1) 2.4f else if (v == 3) 1.2f else if (v == 4) 1.6f else 1.8f)
                diameter = s * (if (v == 1) 0.62f else if (v == 3) 0.3f else if (v == 4) 0.28f else if (v == 2) 0.34f else 0.4f)
                shift = if (live) t * 3f else 0f
                if (v == 2) {
                    alphaMul = 0.65f
                    gloss = 0.9f
                }
                if (v == 3) gloss = 0.9f
                if (v == 4) {
                    glowAlpha = 0.35f
                    glowWidth = rad * 2.4f
                    glowBlur = s * 0.8f
                }
                rungs = v == 5
            }
        }

        val wireR = diameter * 0.575f
        val ns = cols.size
        // حلقهٔ کافی در هر دور لازم است تا فنر پله‌پله نشود؛ سقف کل بین رشته‌ها تقسیم می‌شود
        val maxRings = (COIL_RINGS / ns).coerceAtLeast(220)
        val sp = T.spine(pts, max(1.5f, pitch / 9f), maxRings, rad + diameter) ?: return
        val unrotated = Mini3D.userRot.get() == null
        // سیم باریک با مقطع شش‌ضلعی هم گرد دیده می‌شود و وجه کمتری دارد
        val wireSides = if (wireR * 2f > s * 0.45f) 8 else 6

        if (glowAlpha > 0f) glow(canvas, pts, cols[0], (a * glowAlpha).toInt(), glowWidth, glowBlur)

        var mesh: Mini3D.Mesh? = null
        for (si in 0 until ns) {
            val ph0 = twoPi * si / ns
            val col = cols[si]
            val m = T.tube(sp, wireSides, unrotated, colorAt = { col }) { _, _, dist, _, o ->
                val phase = dist / pitch * twoPi + shift + ph0
                o[0] = rad * sin(phase)
                o[1] = rad * cos(phase)
                o[2] = wireR
                o[3] = wireR
            }
            val cur = mesh
            mesh = if (cur == null) m else cur + m
        }
        if (rungs && ns >= 2) {
            // پله‌های DNA: هر چند حلقه یک میلهٔ باریک بین دو رشته
            val rungColor = shade(cols[0], 0.8f)
            var i = 2
            while (i < sp.n - 1) {
                val tx = cos(sp.ang[i])
                val ty = sin(sp.ang[i])
                val phase = sp.d[i] / pitch * twoPi + shift
                val off = rad * sin(phase)
                val z = rad * cos(phase)
                val rung = bar(
                    sp.x[i] - ty * off, sp.y[i] + tx * off, z,
                    sp.x[i] + ty * off, sp.y[i] - tx * off, -z,
                    wireR * 0.45f, sp, rungColor
                )
                val cur = mesh
                mesh = if (cur == null) rung else cur + rung
                i += 3
            }
        }
        val finalMesh = mesh ?: return
        place(canvas, sp, finalMesh, pts, c1, (a * alphaMul).toInt(), gloss)
    }

    /** میلهٔ چهارضلعی باریک بین دو نقطه (مختصات بوم و عمق)، در مختصات نرمال‌شدهٔ مش. */
    private fun bar(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        rr: Float, sp: FreeDesignTube3D.Spine, color: Int
    ): Mini3D.Mesh {
        val dx = bx - ax
        val dy = by - ay
        val dz = bz - az
        val dl = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
        val ux = dx / dl
        val uy = dy / dl
        val uz = dz / dl
        var hx = 0f
        var hy = 0f
        var hz = 1f
        if (abs(uz) > 0.9f) {
            hx = 1f
            hz = 0f
        }
        var v1x = uy * hz - uz * hy
        var v1y = uz * hx - ux * hz
        var v1z = ux * hy - uy * hx
        val l1 = sqrt(v1x * v1x + v1y * v1y + v1z * v1z).coerceAtLeast(1e-4f)
        v1x /= l1
        v1y /= l1
        v1z /= l1
        val v2x = uy * v1z - uz * v1y
        val v2y = uz * v1x - ux * v1z
        val v2z = ux * v1y - uy * v1x
        val sx = floatArrayOf(1f, -1f, -1f, 1f)
        val sy = floatArrayOf(1f, 1f, -1f, -1f)
        val inv = 1f / sp.sc
        val verts = FloatArray(8 * 3)
        for (e in 0..1) {
            val px = if (e == 0) ax else bx
            val py = if (e == 0) ay else by
            val pz = if (e == 0) az else bz
            for (k in 0..3) {
                val x = px + (v1x * sx[k] + v2x * sy[k]) * rr
                val y = py + (v1y * sx[k] + v2y * sy[k]) * rr
                val z = pz + (v1z * sx[k] + v2z * sy[k]) * rr
                val o = (e * 4 + k) * 3
                verts[o] = (x - sp.cx) * inv
                verts[o + 1] = -(y - sp.cy) * inv
                verts[o + 2] = z * inv
            }
        }
        val faces = ArrayList<IntArray>(4)
        for (k in 0..3) {
            val k2 = (k + 1) % 4
            faces.add(intArrayOf(k, 4 + k, 4 + k2, k2))
        }
        return Mini3D.Mesh(verts, faces, IntArray(4) { color })
    }
}
