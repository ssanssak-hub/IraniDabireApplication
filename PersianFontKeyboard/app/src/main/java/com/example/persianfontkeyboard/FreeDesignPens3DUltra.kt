package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * ۹ قلم سه‌بعدی متحرک حرفه‌ای (شناسه‌ها با anim_3d_u_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
 *
 * دو خانواده:
 *  - ۵ قلم «نوشتاری» (نام آن‌ها با «نوشتاری» تمام می‌شود): رشتهٔ باریک و پیوسته که از مسیر دست پیروی می‌کند،
 *    پس حرف‌ها و جزئیات خط خوانا می‌مانند و برای نوشتن متن و طراحی با دست‌خط مناسب‌اند:
 *    سیم کروم آینه‌ای، نئون شیشه‌ای، طناب زرین، رشتهٔ مروارید، رشتهٔ هولوگرافیک.
 *  - ۴ قلم «نمایشی» برای تزیین و طراحی: مکعب هولوگرامی، ژیروسکوپ حلقه‌ای، ستارهٔ بلورین، اتم مداری.
 *
 * رسم از همان ابزارهای [FreeDesignPens3D] و موتور [Mini3D] استفاده می‌کند و از طریق
 * [FreeDesignPens3DMore] به بوم و پیش‌نمایش نوار قلم وصل می‌شود.
 */
object FreeDesignPens3DUltra {

    private const val S_WIRE = 0
    private const val S_SHOW = 1

    class Spec(val id: String, val title: String, val color: Int, val color2: Int, val style: Int, val variant: Int)

    private fun sp(id: String, title: String, c1: Long, c2: Long, style: Int, v: Int) =
        Spec("anim_3d_u_$id", title, c1.toInt(), c2.toInt(), style, v)

    val specs: List<Spec> = listOf(
        // ---- نوشتاری: باریک، پیوسته و خوانا
        sp("w_chrome", AppLang.t("سیم کروم آینه‌ای · نوشتاری", "Mirror chrome wire · writing"), 0xFF90A4AE, 0xFFFFFFFF, S_WIRE, 0),
        sp("w_neon", AppLang.t("نئون شیشه‌ای · نوشتاری", "Glass neon · writing"), 0xFF00E5FF, 0xFFFFFFFF, S_WIRE, 1),
        sp("w_gold_rope", AppLang.t("طناب زرین · نوشتاری", "Golden rope · writing"), 0xFFFFC107, 0xFFFFF59D, S_WIRE, 2),
        sp("w_pearl", AppLang.t("رشتهٔ مروارید · نوشتاری", "String of pearls · writing"), 0xFFF3E5E0, 0xFFB39DDB, S_WIRE, 3),
        sp("w_holo", AppLang.t("رشتهٔ هولوگرافیک · نوشتاری", "Holographic string · writing"), 0xFFB388FF, 0xFFFFFFFF, S_WIRE, 4),
        // ---- نمایشی: برای تزیین و طراحی
        sp("s_holo_cube", AppLang.t("مکعب هولوگرامی", "Hologram cube"), 0xFF00E5FF, 0xFFFF4081, S_SHOW, 0),
        sp("s_gyro", AppLang.t("ژیروسکوپ حلقه‌ای", "Ring gyroscope"), 0xFFFFC107, 0xFF40C4FF, S_SHOW, 1),
        sp("s_star", AppLang.t("ستارهٔ بلورین", "Crystal star"), 0xFFE040FB, 0xFFFFFFFF, S_SHOW, 2),
        sp("s_atom", AppLang.t("اتم مداری", "Orbital atom"), 0xFF69F0AE, 0xFFFFFFFF, S_SHOW, 3)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t("سه‌بعدی: ${it.title}", "3D: ${it.title}"), PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- مش‌ها

    private val NO = IntArray(0)

    /** ستارهٔ بلورین: دو هرم دوطرفهٔ ۴ ضلعی که ۴۵ درجه نسبت به هم چرخیده‌اند + یک صفحهٔ باریک افقی. */
    private val starMesh: Mini3D.Mesh by lazy {
        val spike = floatArrayOf(0f, -1f, 0.26f, 0f, 0f, 1f)
        val flat = floatArrayOf(0f, -0.1f, 0.95f, 0f, 0f, 0.1f)
        Mini3D.lathe(spike, NO, 4) +
            Mini3D.lathe(spike, NO, 4).moved(rotY = (PI / 4.0).toFloat()) +
            Mini3D.lathe(flat, NO, 4).moved(rotY = (PI / 8.0).toFloat())
    }

    // مکعب سیمی
    private val CUBE_V = floatArrayOf(
        -1f, -1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, 1f, -1f,
        -1f, -1f, 1f, 1f, -1f, 1f, 1f, 1f, 1f, -1f, 1f, 1f
    )
    private val CUBE_E = intArrayOf(
        0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 5, 6, 6, 7, 7, 4, 0, 4, 1, 5, 2, 6, 3, 7
    )
    private val CUBE_F = arrayOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(4, 5, 6, 7), intArrayOf(0, 1, 5, 4),
        intArrayOf(2, 3, 7, 6), intArrayOf(1, 2, 6, 5), intArrayOf(0, 3, 7, 4)
    )

    // ---------------------------------------------------------------- ابزارها

    private fun stroke(c: Int, a: Int, w: Float, cap: Paint.Cap = Paint.Cap.ROUND) = FreeDesignPens3D.stroke(c, a, w, cap)
    private fun fill(c: Int, a: Int) = FreeDesignPens3D.fill(c, a)
    private fun shade(c: Int, v: Float, s: Float = 1f) = FreeDesignPens3D.shade(c, v, s)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun withA(c: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        if (r <= 0.5f || a <= 0) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(x, y, r, intArrayOf(withA(c, a), withA(c, 0)), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, p)
    }

    private fun sphereBall(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x - r * 0.35f, y - r * 0.4f, r * 1.5f,
            intArrayOf(shade(c, 1.25f, 0.6f), c, shade(c, 0.45f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        p.alpha = a.coerceIn(0, 255)
        canvas.drawCircle(x, y, r, p)
    }

    /** یک قلم‌موی قابل‌استفادهٔ مجدد برای حلقه‌های پرتعداد (جلوگیری از ساخت هزاران Paint در هر فریم). */
    private fun reusable(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private fun Paint.tint(c: Int, a: Int, w: Float): Paint {
        color = withA(c, a)
        strokeWidth = max(0.5f, w)
        return this
    }

    // ---------------------------------------------------------------- رسم اصلی و پیش‌نمایش

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int) {
        if (pts.isEmpty()) return
        val spec = byId[pen.id] ?: return
        drawSpec(canvas, pts, spec, color, size, a, FreeDesignPens.animSeconds(), FreeDesignPens.isLive())
    }

    /** پیش‌نمایش نوار قلم: همان رسم واقعی روی یک مسیر موج‌دار کوتاه، همیشه زنده. */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, timeSec: Float) {
        val spec = byId[pen.id] ?: return
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.5f + sin(u * PI.toFloat() * 1.6f) * h * 0.14f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        val size = if (spec.style == S_WIRE) h * 0.15f else h * 0.13f
        drawSpec(canvas, pts, spec, spec.color, size, 255, timeSec, true)
        canvas.restore()
    }

    private fun drawSpec(canvas: Canvas, pts: List<StrokePoint>, spec: Spec, color: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val c2 = if (color == spec.color) spec.color2 else hueShift(color, 40f)
        if (spec.style == S_WIRE) {
            drawWire(canvas, pts, spec.variant, color, c2, size, a, t, live)
        } else {
            when (spec.variant) {
                0 -> drawHoloCube(canvas, pts, color, c2, size, a, t, live)
                1 -> drawGyro(canvas, pts, color, c2, size, a, t, live)
                2 -> drawStar(canvas, pts, color, c2, size, a, t, live)
                else -> drawAtom(canvas, pts, color, c2, size, a, t, live)
            }
        }
    }

    // ================================================================ قلم‌های نوشتاری

    private fun drawWire(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (pts.size < 2) {
            // ضربهٔ تکی: یک نقطهٔ براق
            sphereBall(canvas, pts[0].x, pts[0].y, size * 0.5f, c1, a)
            return
        }
        val ph = if (live) t else 0f
        val path = FreeDesignPens.smoothPath(pts)
        val w = size * 0.95f
        val total = max(1f, FreeDesignPens3D.pathLen(pts))
        val sp = FreeDesignPens3D.capSp(pts, size * 0.22f, 380)
        val fr = FreeDesignPens3D.frames(pts, sp)
        // موقعیت درخشش متحرک روی مسیر (در حالت ثابت، یک درخشش در ۳۵٪ مسیر)
        val scan = if (live) (ph * size * 7f) % (total + size * 6f) - size * 3f else total * 0.35f

        // سایهٔ نرم زیر رشته (کوچک تا حروف شلوغ نشوند)
        if (v != 3) {
            canvas.save()
            canvas.translate(w * 0.14f, w * 0.24f)
            canvas.drawPath(path, stroke(Color.BLACK, (a * 0.2f).toInt(), w * 1.05f))
            canvas.restore()
        }
        when (v) {
            0 -> wireChrome(canvas, path, fr, c1, size, w, a, scan)
            1 -> wireNeon(canvas, path, fr, c1, size, w, a, ph, scan)
            2 -> wireGoldRope(canvas, path, fr, sp, c1, c2, size, w, a, ph, scan)
            3 -> wirePearl(canvas, pts, path, c1, c2, size, a, ph, scan)
            else -> wireHolo(canvas, path, fr, c1, size, w, a, ph, scan)
        }
    }

    /** درخشش سفید متحرک روی مسیر + جرقهٔ ستاره‌ای در نقطهٔ مرکزی آن. */
    private fun glint(canvas: Canvas, fr: List<FreeDesignPens3D.Fr>, scan: Float, size: Float, w: Float, a: Int, col: Int, star: Boolean) {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 1 until fr.size) {
            val d = abs(fr[i].dist - scan)
            val near = max(0f, 1f - d / (size * 2.2f))
            if (near > 0.02f) {
                canvas.drawLine(
                    fr[i - 1].x, fr[i - 1].y, fr[i].x, fr[i].y,
                    stroke(col, (a * 0.9f * near).toInt(), max(1f, w * (0.2f + 0.3f * near)))
                )
            }
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        val reach = size * 1.2f
        if (star && best >= 0 && bestD < reach) {
            val f = fr[best]
            val k = 1f - bestD / reach
            val s = size * 0.7f * k
            val sw = max(1f, size * 0.05f)
            canvas.drawLine(f.x - s, f.y, f.x + s, f.y, stroke(Color.WHITE, (a * k).toInt(), sw))
            canvas.drawLine(f.x, f.y - s, f.x, f.y + s, stroke(Color.WHITE, (a * k).toInt(), sw))
            glow(canvas, f.x, f.y, size * 0.9f * k, col, (a * 0.5f * k).toInt())
        }
    }

    // ---- سیم کروم آینه‌ای: انعکاس آسمان (سفید) و افق (تیره) روی لولهٔ فلزی
    private fun wireChrome(canvas: Canvas, path: Path, fr: List<FreeDesignPens3D.Fr>, c1: Int, size: Float, w: Float, a: Int, scan: Float) {
        canvas.drawPath(path, stroke(shade(c1, 0.3f), a, w))
        canvas.drawPath(path, stroke(shade(c1, 0.7f), a, w * 0.82f))
        canvas.drawPath(path, stroke(shade(c1, 1.15f, 0.7f), a, w * 0.56f))
        canvas.save()
        canvas.translate(-w * 0.15f, -w * 0.18f)
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.85f).toInt(), max(1f, w * 0.17f)))
        canvas.restore()
        canvas.save()
        canvas.translate(w * 0.1f, w * 0.12f)
        canvas.drawPath(path, stroke(shade(c1, 0.2f), (a * 0.55f).toInt(), max(1f, w * 0.14f)))
        canvas.restore()
        glint(canvas, fr, scan, size, w, a, Color.WHITE, true)
    }

    // ---- نئون شیشه‌ای: هالهٔ رنگی، لولهٔ شیشه‌ای، هستهٔ سفید و تپش نوری که می‌دود
    private fun wireNeon(canvas: Canvas, path: Path, fr: List<FreeDesignPens3D.Fr>, c1: Int, size: Float, w: Float, a: Int, ph: Float, scan: Float) {
        val fl = 0.94f + 0.06f * sin(ph * 11f)
        canvas.drawPath(path, stroke(c1, (a * 0.07f * fl).toInt(), w * 3.4f))
        canvas.drawPath(path, stroke(c1, (a * 0.12f * fl).toInt(), w * 2.4f))
        canvas.drawPath(path, stroke(c1, (a * 0.2f * fl).toInt(), w * 1.7f))
        canvas.drawPath(path, stroke(shade(c1, 0.55f), a, w * 1.0f))
        canvas.drawPath(path, stroke(c1, a, w * 0.72f))
        canvas.drawPath(path, stroke(shade(c1, 1.1f, 0.35f), a, w * 0.4f))
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.9f).toInt(), max(1f, w * 0.16f)))
        glint(canvas, fr, scan, size, w, a, Color.WHITE, false)
        // نقطهٔ نوری پرتوان در مرکز پالس
        var bi = -1
        var bd = Float.MAX_VALUE
        for (i in fr.indices) {
            val d = abs(fr[i].dist - scan)
            if (d < bd) {
                bd = d
                bi = i
            }
        }
        if (bi >= 0 && bd < size * 1.5f) {
            glow(canvas, fr[bi].x, fr[bi].y, size * 1.3f, c1, (a * 0.55f * (1f - bd / (size * 1.5f))).toInt())
        }
    }

    // ---- طناب زرین: دو رشتهٔ تابیده با نوار مورب متحرک
    private fun wireGoldRope(canvas: Canvas, path: Path, fr: List<FreeDesignPens3D.Fr>, sp: Float, c1: Int, c2: Int, size: Float, w: Float, a: Int, ph: Float, scan: Float) {
        canvas.drawPath(path, stroke(shade(c1, 0.4f), a, w))
        canvas.drawPath(path, stroke(c1, a, w * 0.84f))
        val period = size * 0.9f
        val scroll = ph * size * 2.2f
        val half = w * 0.46f
        val sl = w * 0.38f
        for (f in fr) {
            val pp = (((f.dist - scroll) % period) + period) % period
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val tx = cos(f.ang)
            val ty = sin(f.ang)
            if (pp < period * 0.42f) {
                canvas.drawLine(
                    f.x - nx * half - tx * sl, f.y - ny * half - ty * sl,
                    f.x + nx * half + tx * sl, f.y + ny * half + ty * sl,
                    stroke(shade(c1, 0.5f), (a * 0.9f).toInt(), sp * 1.3f, Paint.Cap.BUTT)
                )
            } else if (pp < period * 0.62f) {
                canvas.drawLine(
                    f.x - nx * half * 0.8f - tx * sl, f.y - ny * half * 0.8f - ty * sl,
                    f.x + nx * half * 0.8f + tx * sl, f.y + ny * half * 0.8f + ty * sl,
                    stroke(c2, (a * 0.85f).toInt(), sp * 1.1f, Paint.Cap.BUTT)
                )
            }
        }
        canvas.save()
        canvas.translate(-w * 0.16f, -w * 0.2f)
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.55f).toInt(), max(1f, w * 0.12f)))
        canvas.restore()
        glint(canvas, fr, scan, size, w, a, c2, true)
    }

    // ---- رشتهٔ مروارید: دانه‌های ریز و چسبیده با رنگین‌کمان صدفی و درخشش گذرا
    private fun wirePearl(canvas: Canvas, pts: List<StrokePoint>, path: Path, c1: Int, c2: Int, size: Float, a: Int, ph: Float, scan: Float) {
        canvas.drawPath(path, stroke(shade(c2, 0.45f), (a * 0.85f).toInt(), max(1f, size * 0.08f)))
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.8f, 240))
        val r = size * 0.46f
        for ((i, f) in fr.withIndex()) {
            canvas.drawOval(
                RectF(f.x - r * 0.8f, f.y + r * 0.85f, f.x + r * 0.8f, f.y + r * 1.15f),
                fill(Color.BLACK, (a * 0.14f).toInt())
            )
            sphereBall(canvas, f.x, f.y, r, c1, a)
            val hue = (i * 23f + ph * 45f) % 360f
            val col = Color.HSVToColor(floatArrayOf(hue, 0.35f, 1f))
            canvas.drawArc(
                RectF(f.x - r * 0.7f, f.y - r * 0.7f, f.x + r * 0.7f, f.y + r * 0.7f),
                30f + ph * 20f, 70f, false, stroke(col, (a * 0.4f).toInt(), r * 0.18f)
            )
            canvas.drawOval(
                RectF(f.x - r * 0.5f, f.y - r * 0.7f, f.x - r * 0.1f, f.y - r * 0.38f),
                fill(Color.WHITE, (a * 0.6f).toInt())
            )
            val near = max(0f, 1f - abs(f.dist - scan) / (size * 2.5f))
            if (near > 0.05f) glow(canvas, f.x, f.y, r * 1.6f, Color.WHITE, (a * 0.6f * near).toInt())
        }
    }

    // ---- رشتهٔ هولوگرافیک: رنگ‌های صدفی که در طول مسیر و در زمان جریان می‌یابند
    private fun wireHolo(canvas: Canvas, path: Path, fr: List<FreeDesignPens3D.Fr>, c1: Int, size: Float, w: Float, a: Int, ph: Float, scan: Float) {
        val hsv = FloatArray(3)
        Color.colorToHSV(c1, hsv)
        val h0 = hsv[0]
        for (i in 1 until fr.size) {
            val hue = (h0 + fr[i].dist / (size * 9f) * 70f + ph * 55f) % 360f
            canvas.drawLine(
                fr[i - 1].x, fr[i - 1].y, fr[i].x, fr[i].y,
                stroke(Color.HSVToColor(floatArrayOf(hue, 0.55f, 1f)), a, w)
            )
        }
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.22f).toInt(), w * 0.62f))
        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.1f).toInt(), w * 0.25f))
        canvas.save()
        canvas.translate(-w * 0.16f, -w * 0.2f)
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.8f).toInt(), max(1f, w * 0.14f)))
        canvas.restore()
        glint(canvas, fr, scan, size, w, a, Color.WHITE, true)
    }

    // ================================================================ قلم‌های نمایشی

    /** چرخش حول Y سپس X؛ خروجی در out[0..2]. */
    private fun rot(x: Float, y: Float, z: Float, spin: Float, tilt: Float, out: FloatArray) {
        val cs = cos(spin)
        val ss = sin(spin)
        val ct = cos(tilt)
        val st = sin(tilt)
        val x1 = x * cs + z * ss
        val z1 = -x * ss + z * cs
        out[0] = x1
        out[1] = y * ct - z1 * st
        out[2] = y * st + z1 * ct
    }

    // ---- مکعب هولوگرامی: دو مکعب سیمی تو در تو با چرخش خلاف جهت
    private fun drawHoloCube(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 2.1f, 45))
        val p = reusable()
        for ((i, f) in fr.withIndex()) {
            val spin = if (live) t * 1.2f + i * 0.6f else i * 0.7f + 0.5f
            val tilt = 0.55f + (if (live) 0.3f * sin(t * 1.3f + i) else 0.1f)
            val bob = if (live) sin(t * 2.2f + i) * size * 0.1f else 0f
            glow(canvas, f.x, f.y + bob, size * 1.4f, c1, (a * 0.25f).toInt())
            cubeWire(canvas, p, f.x, f.y + bob, size * 0.62f, spin, tilt, c1, a, size)
            cubeWire(canvas, p, f.x, f.y + bob, size * 0.32f, -spin * 1.4f, tilt + 0.3f, c2, a, size)
        }
    }

    private fun cubeWire(canvas: Canvas, p: Paint, cx: Float, cy: Float, r: Float, spin: Float, tilt: Float, col: Int, a: Int, size: Float) {
        val px = FloatArray(8)
        val py = FloatArray(8)
        val pz = FloatArray(8)
        val o = FloatArray(3)
        for (k in 0 until 8) {
            rot(CUBE_V[k * 3] * r, CUBE_V[k * 3 + 1] * r, CUBE_V[k * 3 + 2] * r, spin, tilt, o)
            px[k] = cx + o[0]
            py[k] = cy + o[1]
            pz[k] = o[2]
        }
        val face = Path()
        for (fc in CUBE_F) {
            face.rewind()
            face.moveTo(px[fc[0]], py[fc[0]])
            for (j in 1 until 4) face.lineTo(px[fc[j]], py[fc[j]])
            face.close()
            canvas.drawPath(face, fill(col, (a * 0.08f).toInt()))
        }
        for (e in 0 until 12) {
            val i0 = CUBE_E[e * 2]
            val i1 = CUBE_E[e * 2 + 1]
            val depth = ((pz[i0] + pz[i1]) / (2f * r)).coerceIn(-1f, 1f)
            val al = (a * (0.55f + 0.45f * (depth + 1f) / 2f)).toInt()
            canvas.drawLine(px[i0], py[i0], px[i1], py[i1], p.tint(col, (al * 0.3f).toInt(), size * 0.12f))
            canvas.drawLine(px[i0], py[i0], px[i1], py[i1], p.tint(col, al, size * 0.045f))
        }
        for (k in 0 until 8) {
            if (pz[k] > 0f) canvas.drawCircle(px[k], py[k], max(1f, size * 0.05f), fill(Color.WHITE, a))
        }
    }

    // ---- ژیروسکوپ حلقه‌ای: سه حلقهٔ تو در تو که حول محورهای مختلف می‌چرخند
    private fun drawGyro(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 2.2f, 40))
        val p = reusable()
        val cols = intArrayOf(c1, c2, hueShift(c1, 140f))
        val radii = floatArrayOf(size * 0.8f, size * 0.64f, size * 0.48f)
        val n = 24
        val xs = FloatArray(n + 1)
        val ys = FloatArray(n + 1)
        val zs = FloatArray(n + 1)
        val o = FloatArray(3)
        for ((i, f) in fr.withIndex()) {
            val spin = if (live) t * 1.1f + i * 0.5f else i * 0.6f + 0.4f
            val tilt = 0.5f + (if (live) 0.25f * sin(t * 1.2f + i) else 0.1f)
            glow(canvas, f.x, f.y, size * 0.9f, c2, (a * 0.18f).toInt())
            for (k in 0 until 3) {
                val rad = radii[k]
                val ang = if (live) t * (1.6f + k * 0.7f) + i else i * 0.9f + k
                val ca = cos(ang)
                val sa = sin(ang)
                for (j in 0..n) {
                    val u = j * 2f * PI.toFloat() / n
                    var x: Float
                    var y: Float
                    var z: Float
                    when (k) {
                        0 -> { // حلقه‌ای که حول X می‌چرخد
                            val bx = cos(u) * rad
                            val by = sin(u) * rad
                            x = bx; y = by * ca; z = by * sa
                        }
                        1 -> { // حلقه‌ای که حول Y می‌چرخد
                            val bx = cos(u) * rad
                            val by = sin(u) * rad
                            x = bx * ca; y = by; z = -bx * sa
                        }
                        else -> { // حلقهٔ افقی که حول Z می‌چرخد
                            val bx = cos(u) * rad
                            val bz = sin(u) * rad
                            x = bx * ca; y = bx * sa; z = bz
                        }
                    }
                    rot(x, y, z, spin, tilt, o)
                    xs[j] = f.x + o[0]
                    ys[j] = f.y + o[1]
                    zs[j] = o[2]
                }
                for (j in 0 until n) {
                    val depth = ((zs[j] + zs[j + 1]) / (2f * rad)).coerceIn(-1f, 1f)
                    val al = (a * (0.4f + 0.6f * (depth + 1f) / 2f)).toInt()
                    canvas.drawLine(xs[j], ys[j], xs[j + 1], ys[j + 1], p.tint(cols[k], al, size * 0.09f * (0.7f + 0.3f * (depth + 1f))))
                }
            }
            sphereBall(canvas, f.x, f.y, size * 0.17f, Color.WHITE, a)
        }
    }

    // ---- ستارهٔ بلورین: ستارهٔ سه‌بعدی چرخان با هاله و جرقه‌های مداری
    private fun drawStar(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.9f, 60))
        for ((i, f) in fr.withIndex()) {
            val spin = if (live) t * 1.5f + i * 0.7f else i * 0.8f + 0.3f
            val tilt = 0.4f + (if (live) 0.3f * sin(t * 1.1f + i) else 0.1f)
            val roll = if (live) 0.35f * sin(t * 0.9f + i * 0.6f) else 0f
            val bob = if (live) sin(t * 2.3f + i) * size * 0.1f else 0f
            val pulse = if (live) 1f + 0.07f * sin(t * 3f + i) else 1f
            glow(canvas, f.x, f.y + bob, size * 1.6f * pulse, c1, (a * 0.35f).toInt())
            Mini3D.draw(canvas, starMesh, f.x, f.y + bob, size * 1.0f * pulse, spin, tilt, roll, if (i % 2 == 0) c1 else hueShift(c1, 25f), a, 0.95f)
            for (k in 0 until 2) {
                val ma = (if (live) t * 2.2f else 0.5f) + i + k * PI.toFloat()
                val sx = f.x + cos(ma) * size * 0.95f
                val sy = f.y + bob + sin(ma) * size * 0.4f
                val s = size * (0.14f + 0.08f * abs(sin(ma * 2f)))
                val sw = max(1f, size * 0.04f)
                canvas.drawLine(sx - s, sy, sx + s, sy, stroke(c2, a, sw))
                canvas.drawLine(sx, sy - s, sx, sy + s, stroke(c2, a, sw))
            }
        }
    }

    // ---- اتم مداری: هسته‌ای براق با سه مدار و الکترون‌های دنباله‌دار
    private fun drawAtom(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 2.1f, 50))
        val cols = intArrayOf(c1, hueShift(c1, 70f), hueShift(c1, -70f))
        for ((i, f) in fr.withIndex()) {
            val rx = size * 0.95f
            val ry = rx * 0.36f
            val rotBase = if (live) t * 0.5f else 0.2f
            fun electron(k: Int, back: Boolean) {
                val rot = k * PI.toFloat() / 3f + rotBase
                val cr = cos(rot)
                val sr = sin(rot)
                val u0 = (if (live) t * (2.2f + k * 0.5f) else 0.8f) + i + k * 2f
                if ((sin(u0) <= 0f) != back) return
                for (g in 4 downTo 0) {
                    val u = u0 - g * 0.18f
                    val ex = cos(u) * rx
                    val ey = sin(u) * ry
                    val x = f.x + ex * cr - ey * sr
                    val y = f.y + ex * sr + ey * cr
                    val rr = size * (if (g == 0) 0.11f else 0.07f - g * 0.008f) * (if (back) 0.8f else 1f)
                    if (g == 0) {
                        glow(canvas, x, y, rr * 3.2f, cols[k], (a * 0.7f).toInt())
                        sphereBall(canvas, x, y, rr, Color.WHITE, a)
                    } else {
                        canvas.drawCircle(x, y, max(0.5f, rr), fill(cols[k], (a * (0.5f - g * 0.1f)).toInt()))
                    }
                }
            }
            glow(canvas, f.x, f.y, size * 1.3f, c1, (a * 0.2f).toInt())
            for (k in 0 until 3) {
                val rot = k * PI.toFloat() / 3f + rotBase
                canvas.save()
                canvas.rotate(rot * 180f / PI.toFloat(), f.x, f.y)
                canvas.drawOval(RectF(f.x - rx, f.y - ry, f.x + rx, f.y + ry), stroke(cols[k], (a * 0.55f).toInt(), max(1f, size * 0.045f)))
                canvas.restore()
            }
            for (k in 0 until 3) electron(k, true)
            sphereBall(canvas, f.x, f.y, size * 0.27f, c2, a)
            glow(canvas, f.x, f.y, size * 0.5f, Color.WHITE, (a * 0.35f).toInt())
            for (k in 0 until 3) electron(k, false)
        }
    }
}
