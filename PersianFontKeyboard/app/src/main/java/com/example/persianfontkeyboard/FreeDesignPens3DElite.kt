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
 * ۱۰ قلم سه‌بعدی متحرک پیشرفتهٔ تازه (شناسه‌ها با anim_3d_e_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
 *
 * خانواده‌ها:
 *  - ۴ شکل سه‌بعدی چرخان با مش واقعی: الماس تراش‌خورده، ساعت شنی، تاج شاهی، جام قهرمانی
 *  - ۲ لولهٔ سه‌بعدی: عصای شکلاتی راه‌راه، لولهٔ شیشه‌ای رنگین‌کمان
 *  - ۱ زنجیر طلای حلقه‌به‌حلقه
 *  - ۱ روبان کادوی ساتن پیچان
 *  - ۲ گوی: مروارید صدفی و سیارهٔ حلقه‌دار
 *
 * رسم از همان موتور [Mini3D] و ابزارهای [FreeDesignPens3D] استفاده می‌کند و از طریق
 * [FreeDesignPens3DMore] (نوع P3D_GEN) به بوم و پیش‌نمایش نوار قلم وصل می‌شود.
 */
object FreeDesignPens3DElite {

    private const val S_MOTIF = 0
    private const val S_TUBE = 1
    private const val S_CHAIN = 2
    private const val S_RIBBON = 3
    private const val S_ORB = 4

    class Spec(val id: String, val title: String, val color: Int, val color2: Int, val style: Int, val variant: Int)

    private fun sp(id: String, title: String, c1: Long, c2: Long, style: Int, v: Int) =
        Spec("anim_3d_e_$id", title, c1.toInt(), c2.toInt(), style, v)

    val specs: List<Spec> = listOf(
        sp("m_diamond", AppLang.t("الماس تراش‌خورده", "Cut diamond"), 0xFF80D8FF, 0xFFE1F5FE, S_MOTIF, 0),
        sp("m_hourglass", AppLang.t("ساعت شنی", "Hourglass"), 0xFFFFB74D, 0xFFFFE0B2, S_MOTIF, 1),
        sp("m_crown", AppLang.t("تاج شاهی", "Royal crown"), 0xFFFFC107, 0xFFFFF176, S_MOTIF, 2),
        sp("m_trophy", AppLang.t("جام قهرمانی", "Champion trophy"), 0xFFFFD54F, 0xFFFFF8E1, S_MOTIF, 3),
        sp("t_candy", AppLang.t("عصای شکلاتی", "Candy cane"), 0xFFE53935, 0xFFFFFFFF, S_TUBE, 0),
        sp("t_rainbow_glass", AppLang.t("لولهٔ شیشه‌ای رنگین‌کمان", "Rainbow glass tube"), 0xFF7C4DFF, 0xFFFFFFFF, S_TUBE, 1),
        sp("c_gold_chain", AppLang.t("زنجیر طلا", "Gold chain"), 0xFFFFC107, 0xFFFFF59D, S_CHAIN, 0),
        sp("r_gift_satin", AppLang.t("روبان کادوی ساتن", "Satin gift ribbon"), 0xFFD81B60, 0xFFFFD54F, S_RIBBON, 0),
        sp("o_pearl", AppLang.t("مروارید صدفی", "Pearl shell"), 0xFFF5E9E4, 0xFFB39DDB, S_ORB, 0),
        sp("o_planet", AppLang.t("سیارهٔ حلقه‌دار", "Ringed planet"), 0xFF26A69A, 0xFFFFCC80, S_ORB, 1)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t("سه‌بعدی: ${it.title}", "3D: ${it.title}"), PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- مش‌ها

    private val NO = IntArray(0)
    private val motifCache = HashMap<Int, Mini3D.Mesh>()

    private fun lathe(seg: Int, vararg p: Float): Mini3D.Mesh = Mini3D.lathe(p, NO, seg)

    private fun motif(v: Int): Mini3D.Mesh = synchronized(motifCache) { motifCache.getOrPut(v) { buildMotif(v) } }

    private fun buildMotif(v: Int): Mini3D.Mesh = when (v) {
        // الماس: نوک پایین، کمربند و میز بالا
        0 -> lathe(8, 0f, -0.8f, 0.62f, 0.05f, 0.62f, 0.14f, 0.38f, 0.42f, 0f, 0.42f)
        // ساعت شنی: دو کاسه و گلوگاه باریک با دو صفحهٔ چوبی
        1 -> lathe(12, 0f, -0.75f, 0.4f, -0.75f, 0.4f, -0.68f, 0.34f, -0.6f, 0.1f, -0.05f,
            0.1f, 0.05f, 0.34f, 0.6f, 0.4f, 0.68f, 0.4f, 0.75f, 0f, 0.75f)
        // تاج: حلقهٔ پایه و پنج کنگره
        2 -> buildCrown()
        // جام: پایه، ساقه، کاسه و دو دستگیره
        else -> lathe(12, 0f, -0.8f, 0.38f, -0.8f, 0.38f, -0.68f, 0.12f, -0.6f, 0.1f, -0.25f,
            0.3f, -0.1f, 0.5f, 0.2f, 0.52f, 0.5f, 0.46f, 0.68f, 0f, 0.68f) +
            Mini3D.box(0.08f, 0.3f, 0.08f).moved(dx = 0.62f, dy = 0.38f) +
            Mini3D.box(0.08f, 0.3f, 0.08f).moved(dx = -0.62f, dy = 0.38f)
    }

    private fun buildCrown(): Mini3D.Mesh {
        var m = lathe(10, 0f, -0.45f, 0.6f, -0.45f, 0.6f, 0.12f, 0f, 0.12f)
        for (k in 0 until 5) {
            val an = k * 2f * PI.toFloat() / 5f
            m = m + lathe(6, 0f, 0f, 0.13f, 0f, 0f, 0.42f)
                .moved(dx = cos(an) * 0.5f, dy = 0.12f, dz = sin(an) * 0.5f)
        }
        return m
    }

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

    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        if (r <= 0.5f) return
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

    private fun toDeg(rad: Float): Float = rad * 180f / PI.toFloat()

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
        val n = 16
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.5f + sin(u * PI.toFloat() * 1.6f) * h * 0.14f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        drawSpec(canvas, pts, spec, spec.color, h * 0.13f, 255, timeSec, true)
        canvas.restore()
    }

    private fun drawSpec(canvas: Canvas, pts: List<StrokePoint>, spec: Spec, color: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val c2 = if (color == spec.color) spec.color2 else hueShift(color, 40f)
        when (spec.style) {
            S_MOTIF -> drawMotif(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_TUBE -> drawTube(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_CHAIN -> drawChain(canvas, pts, color, c2, size, a, t, live)
            S_RIBBON -> drawRibbon(canvas, pts, color, c2, size, a, t, live)
            else -> drawOrb(canvas, pts, spec.variant, color, c2, size, a, t, live)
        }
    }

    // ---- شکل‌های سه‌بعدی چرخان
    private fun drawMotif(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val mesh = motif(v)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.8f, 90))
        for ((i, f) in fr.withIndex()) {
            val ph = if (live) t else 0f
            val spin = if (live) ph * 1.6f + i * 0.55f else i * 0.7f + 0.4f
            var tilt = 0.42f
            var roll = 0f
            var sc = size * 1.1f
            when (v) {
                0 -> {
                    tilt += if (live) 0.3f * sin(ph * 1.2f + i * 0.5f) else 0.1f
                    if (live) sc *= 1f + 0.06f * sin(ph * 3f + i)
                }
                1 -> roll = if (live) sin(ph * 1.4f + i * 0.8f) * 0.5f else 0f
                2 -> tilt += if (live) 0.18f * sin(ph * 1.6f + i) else 0f
                else -> if (live) sc *= 1f + 0.08f * sin(ph * 2.6f + i * 0.9f)
            }
            val bob = if (live) sin(ph * 2.4f + i) * size * 0.12f else 0f
            // هالهٔ درخشان برای الماس و تاج
            if (v == 0 || v == 2) glow(canvas, f.x, f.y + bob, size * 1.5f, c1, (a * 0.35f).toInt())
            canvas.drawOval(
                RectF(f.x - size * 0.6f, f.y + size * 0.72f, f.x + size * 0.6f, f.y + size * 0.92f),
                fill(Color.BLACK, (a * 0.16f).toInt())
            )
            val gloss = if (v == 0) 0.95f else 0.7f
            Mini3D.draw(canvas, mesh, f.x, f.y + bob, sc, spin, tilt, roll, if (i % 2 == 0) c1 else c2, a, gloss)
            // جرقهٔ برق الماس
            if (v == 0) {
                val tw = if (live) abs(sin(ph * 2.2f + i * 1.3f)) else 0.6f
                if (tw > 0.55f) {
                    val sx = f.x + size * 0.35f
                    val sy = f.y + bob - size * 0.55f
                    val s = size * 0.4f * tw
                    val sw = max(1f, size * 0.05f)
                    canvas.drawLine(sx - s, sy, sx + s, sy, stroke(Color.WHITE, a, sw))
                    canvas.drawLine(sx, sy - s, sx, sy + s, stroke(Color.WHITE, a, sw))
                }
            }
        }
    }

    // ---- لوله‌ها
    private fun cyl(canvas: Canvas, path: Path, base: Int, w: Float, a: Int) {
        val steps = floatArrayOf(1f, 0.82f, 0.62f, 0.42f, 0.22f)
        val vs = floatArrayOf(0.55f, 0.75f, 0.95f, 1.12f, 1.25f)
        for (k in steps.indices) {
            canvas.drawPath(path, stroke(shade(base, vs[k], if (k >= 3) 0.85f else 1f), a, w * steps[k]))
        }
    }

    private fun drawTube(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_ELITE_TUBE, v, c1, c2, size, a, t, live)) return
        val path = FreeDesignPens.smoothPath(pts)
        val w = size * 1.5f
        val ph = if (live) t else 0f
        canvas.save()
        canvas.translate(size * 0.12f, size * 0.2f)
        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.18f).toInt(), w))
        canvas.restore()
        val sp = FreeDesignPens3D.capSp(pts, size * 0.22f, 420)
        val fr = FreeDesignPens3D.frames(pts, sp)
        when (v) {
            // عصای شکلاتی: تنهٔ سفید با راه‌های مورب قرمز که حرکت می‌کنند
            0 -> {
                cyl(canvas, path, c2, w, a)
                val period = size * 1.7f
                val scroll = if (live) ph * size * 2.5f else 0f
                for (f in fr) {
                    val pp = (((f.dist + scroll) % period) + period) % period
                    if (pp >= period * 0.5f) continue
                    val nx = -sin(f.ang)
                    val ny = cos(f.ang)
                    val tx = cos(f.ang)
                    val ty = sin(f.ang)
                    val half = w * 0.46f
                    val sl = w * 0.4f
                    canvas.drawLine(
                        f.x - nx * half - tx * sl, f.y - ny * half - ty * sl,
                        f.x + nx * half + tx * sl, f.y + ny * half + ty * sl,
                        stroke(c1, a, sp * 1.3f, Paint.Cap.BUTT)
                    )
                }
                canvas.save()
                canvas.translate(w * 0.18f, w * 0.22f)
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.16f).toInt(), w * 0.4f))
                canvas.restore()
                canvas.save()
                canvas.translate(-w * 0.16f, -w * 0.2f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.6f).toInt(), max(1f, w * 0.12f)))
                canvas.restore()
            }
            // شیشهٔ رنگین‌کمان: رنگ‌های شفاف جاری با حباب‌های ریز
            else -> {
                for (i in 1 until fr.size) {
                    val hue = (fr[i].dist / (size * 8f) * 80f + ph * 60f) % 360f
                    canvas.drawLine(
                        fr[i - 1].x, fr[i - 1].y, fr[i].x, fr[i].y,
                        stroke(Color.HSVToColor(floatArrayOf(hue, 0.7f, 0.95f)), (a * 0.82f).toInt(), w)
                    )
                }
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.18f).toInt(), w * 0.6f))
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.12f).toInt(), w * 0.2f))
                for ((i, f) in fr.withIndex()) {
                    if (i % 4 != 0) continue
                    val rise = if (live) sin(ph * 2f + i) * w * 0.06f else 0f
                    val rr = size * (0.06f + 0.06f * hr(i, 2))
                    canvas.drawCircle(
                        f.x + (hr(i, 1) - 0.5f) * w * 0.5f, f.y + (hr(i, 3) - 0.5f) * w * 0.4f + rise, rr,
                        stroke(Color.WHITE, (a * 0.7f).toInt(), max(1f, size * 0.025f))
                    )
                }
                canvas.save()
                canvas.translate(-w * 0.16f, -w * 0.2f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.7f).toInt(), max(1f, w * 0.12f)))
                canvas.restore()
            }
        }
    }

    // ---- زنجیر طلا
    private fun drawChain(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.05f, 140))
        val ll = size * 0.62f
        val wd = size * 0.4f
        val ph = if (live) t else 0f
        val total = max(1f, FreeDesignPens3D.pathLen(pts))
        val scan = if (live) (ph * size * 5f) % total else -1f
        for ((i, f) in fr.withIndex()) {
            val deg = toDeg(f.ang) + (if (live) sin(ph * 2f + i * 0.6f) * 4f else 0f)
            canvas.drawOval(
                RectF(f.x - ll, f.y + wd * 0.9f, f.x + ll, f.y + wd * 1.4f),
                fill(Color.BLACK, (a * 0.16f).toInt())
            )
            canvas.save()
            canvas.rotate(deg, f.x, f.y)
            if (i % 2 == 0) {
                // حلقهٔ رو به بیننده
                val rect = RectF(f.x - ll, f.y - wd, f.x + ll, f.y + wd)
                canvas.drawOval(rect, stroke(shade(c1, 0.45f), a, size * 0.34f))
                canvas.drawOval(rect, stroke(c1, a, size * 0.26f))
                canvas.drawOval(rect, stroke(shade(c1, 1.2f, 0.8f), (a * 0.9f).toInt(), size * 0.13f))
                canvas.drawArc(rect, 200f, 70f, false, stroke(Color.WHITE, (a * 0.85f).toInt(), max(1f, size * 0.07f)))
            } else {
                // حلقهٔ لبه‌نما (نازک)
                val rect = RectF(f.x - ll, f.y - wd * 0.24f, f.x + ll, f.y + wd * 0.24f)
                canvas.drawRoundRect(rect, wd * 0.24f, wd * 0.24f, fill(shade(c1, 0.5f), a))
                val inner = RectF(rect.left + wd * 0.06f, rect.top + wd * 0.06f, rect.right - wd * 0.06f, rect.bottom - wd * 0.06f)
                canvas.drawRoundRect(inner, wd * 0.2f, wd * 0.2f, fill(c1, a))
                canvas.drawLine(
                    rect.left + wd * 0.3f, rect.top + wd * 0.12f, rect.right - wd * 0.3f, rect.top + wd * 0.12f,
                    stroke(Color.WHITE, (a * 0.75f).toInt(), max(1f, size * 0.06f))
                )
            }
            canvas.restore()
            if (scan >= 0f) {
                val near = max(0f, 1f - abs(f.dist - scan) / (size * 2f))
                if (near > 0.05f) glow(canvas, f.x, f.y, size * 1.1f, c2, (a * 0.7f * near).toInt())
            }
        }
    }

    // ---- روبان کادوی ساتن
    private fun drawRibbon(canvas: Canvas, pts: List<StrokePoint>, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.28f, 320))
        if (fr.size < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.5f, fill(c1, a))
            return
        }
        val twoPi = 2f * PI.toFloat()
        val ph = if (live) t * 2.2f else 0f
        val halfW = size * 0.95f
        val twist = size * 3.6f
        val quad = Path()
        for (i in 1 until fr.size) {
            val f0 = fr[i - 1]
            val f1 = fr[i]
            val p0 = f0.dist / twist * twoPi + ph
            val p1 = f1.dist / twist * twoPi + ph
            val w0 = halfW * cos(p0)
            val w1 = halfW * cos(p1)
            val mid = cos((p0 + p1) / 2f)
            val facing = if (mid >= 0f) c1 else shade(c1, 0.7f)
            val col = shade(facing, 0.55f + 0.45f * abs(mid))
            val ax0 = f0.x - sin(f0.ang) * w0
            val ay0 = f0.y + cos(f0.ang) * w0
            val bx0 = f0.x + sin(f0.ang) * w0
            val by0 = f0.y - cos(f0.ang) * w0
            val ax1 = f1.x - sin(f1.ang) * w1
            val ay1 = f1.y + cos(f1.ang) * w1
            val bx1 = f1.x + sin(f1.ang) * w1
            val by1 = f1.y - cos(f1.ang) * w1
            quad.rewind()
            quad.moveTo(ax0, ay0)
            quad.lineTo(ax1, ay1)
            quad.lineTo(bx1, by1)
            quad.lineTo(bx0, by0)
            quad.close()
            canvas.drawPath(quad, fill(col, a))
            // لبهٔ زرین
            val gold = stroke(c2, (a * 0.9f).toInt(), max(1f, size * 0.07f), Paint.Cap.BUTT)
            canvas.drawLine(ax0, ay0, ax1, ay1, gold)
            canvas.drawLine(bx0, by0, bx1, by1, gold)
            // برق ساتن روی وسط نوار
            if (mid > 0.25f) {
                canvas.drawLine(
                    f0.x, f0.y, f1.x, f1.y,
                    stroke(Color.WHITE, (a * 0.4f * mid).toInt(), max(1f, size * 0.12f), Paint.Cap.BUTT)
                )
            }
        }
    }

    // ---- گوی‌ها
    private fun drawOrb(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * (if (v == 1) 1.9f else 1.25f), 120))
        val r = size * 0.62f
        // نخ مروارید
        if (v == 0) {
            canvas.drawPath(
                FreeDesignPens.smoothPath(pts),
                stroke(shade(c2, 0.5f), (a * 0.8f).toInt(), max(1f, size * 0.07f))
            )
        }
        for ((i, f) in fr.withIndex()) {
            val ph = if (live) t else 0f
            val x = f.x
            val y = f.y + (if (live) sin(ph * 2.2f + i * 0.8f) * size * 0.1f else 0f)
            canvas.drawOval(
                RectF(x - r * 0.9f, f.y + r * 1.0f, x + r * 0.9f, f.y + r * 1.3f),
                fill(Color.BLACK, (a * 0.2f).toInt())
            )
            val circle = Path()
            circle.addCircle(x, y, r, Path.Direction.CW)
            if (v == 0) {
                // مروارید صدفی: زمینهٔ شیری و کمان‌های رنگین
                sphereBall(canvas, x, y, r, c1, a)
                canvas.save()
                canvas.clipPath(circle)
                val rect = RectF(x - r * 0.82f, y - r * 0.82f, x + r * 0.82f, y + r * 0.82f)
                for (k in 0 until 3) {
                    val hue = (k * 70f + ph * 50f + i * 25f) % 360f
                    val col = Color.HSVToColor(floatArrayOf(hue, 0.4f, 1f))
                    canvas.drawArc(rect, 20f + k * 28f + ph * 15f, 60f, false, stroke(col, (a * 0.45f).toInt(), r * 0.2f))
                }
                canvas.restore()
                sphereBall(canvas, x, y, r, Color.WHITE, (a * 0.18f).toInt())
            } else {
                // سیارهٔ حلقه‌دار: نوار‌های جوی، لکهٔ طوفان و حلقهٔ مایل
                val tilt = -18f + (if (live) sin(ph * 0.7f + i) * 6f else 0f)
                val ringRect = RectF(x - r * 1.75f, y - r * 0.42f, x + r * 1.75f, y + r * 0.42f)
                // نیمهٔ پشتی حلقه
                canvas.save()
                canvas.rotate(tilt, x, y)
                canvas.drawArc(ringRect, 180f, 180f, false, stroke(shade(c2, 0.6f), a, r * 0.22f, Paint.Cap.BUTT))
                canvas.restore()
                sphereBall(canvas, x, y, r, c1, a)
                canvas.save()
                canvas.clipPath(circle)
                for (k in -3..3) {
                    val by = y + k * r * 0.28f + (if (live) sin(ph * 0.8f + k) * r * 0.04f else 0f)
                    val tone = if (k % 2 == 0) 0.75f else 1.15f
                    canvas.drawLine(x - r, by, x + r, by, stroke(shade(c1, tone), (a * 0.55f).toInt(), r * 0.2f, Paint.Cap.BUTT))
                }
                val sx = x + (if (live) cos(ph * 0.6f + i) * r * 0.45f else r * 0.2f)
                canvas.drawOval(
                    RectF(sx - r * 0.2f, y + r * 0.1f, sx + r * 0.2f, y + r * 0.3f),
                    fill(shade(c1, 0.55f), (a * 0.6f).toInt())
                )
                canvas.restore()
                // سایهٔ روی کره از حلقه، سپس نیمهٔ جلویی حلقه
                canvas.save()
                canvas.rotate(tilt, x, y)
                canvas.drawArc(ringRect, 0f, 180f, false, stroke(c2, a, r * 0.22f, Paint.Cap.BUTT))
                canvas.drawArc(ringRect, 0f, 180f, false, stroke(shade(c2, 1.2f, 0.7f), (a * 0.8f).toInt(), r * 0.08f, Paint.Cap.BUTT))
                canvas.restore()
                if (live) {
                    val ma = ph * 1.6f + i
                    glow(canvas, x + cos(ma) * r * 1.75f, y + sin(ma) * r * 0.42f, r * 0.25f, Color.WHITE, (a * 0.8f).toInt())
                }
            }
            canvas.drawOval(
                RectF(x - r * 0.55f, y - r * 0.75f, x - r * 0.05f, y - r * 0.4f),
                fill(Color.WHITE, (a * 0.55f).toInt())
            )
        }
    }
}
