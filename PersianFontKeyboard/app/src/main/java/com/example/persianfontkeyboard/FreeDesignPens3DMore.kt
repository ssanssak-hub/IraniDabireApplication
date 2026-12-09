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
import kotlin.random.Random

/**
 * ۴۰ قلم سه‌بعدی متحرک دیگر (همگی با شناسهٔ anim_3d_ و نوع PenKind.P3D_GEN).
 *
 * خانواده‌ها:
 *  - ۱۶ قلم «شکل سه‌بعدی چرخان» (مکعب یخی، الماس، هرم، حلقه، فرفره، ...)
 *  - ۸ قلم «لولهٔ سه‌بعدی» (نئون، آبنباتی، شیشه‌ای، طلایی، گدازه، یخی، طناب، LED)
 *  - ۶ قلم «فنر سه‌بعدی»
 *  - ۵ قلم «روبان سه‌بعدی»
 *  - ۵ قلم «گوی سه‌بعدی» (مروارید، سیاره، حباب، گوی آتشین، مرمر)
 */
object FreeDesignPens3DMore {

    private const val S_MOTIF = 0
    private const val S_TUBE = 1
    private const val S_COIL = 2
    private const val S_RIBBON = 3
    private const val S_ORB = 4

    class Spec(
        val id: String,
        val title: String,
        val color: Int,
        val color2: Int,
        val style: Int,
        val variant: Int
    )

    private fun sp(id: String, title: String, c1: Long, c2: Long, style: Int, v: Int) =
        Spec("anim_3d_$id", title, c1.toInt(), c2.toInt(), style, v)

    val specs: List<Spec> = listOf(
        // ---- شکل‌های سه‌بعدی چرخان (۱۶)
        sp("m_ice_cube", AppLang.t("مکعب یخی", "Ice cube"), 0xFF80DEEA, 0xFFE0F7FA, S_MOTIF, 0),
        sp("m_emerald", AppLang.t("هشت‌وجهی زمردی", "Emerald octahedron"), 0xFF00C853, 0xFF69F0AE, S_MOTIF, 1),
        sp("m_pyramid", AppLang.t("هرم طلایی", "Golden pyramid"), 0xFFFFB300, 0xFFFFE082, S_MOTIF, 2),
        sp("m_hexprism", AppLang.t("منشور فیروزه‌ای", "Turquoise prism"), 0xFF1DE9B6, 0xFF00BFA5, S_MOTIF, 3),
        sp("m_gem", AppLang.t("الماس صورتی", "Pink diamond"), 0xFFFF4081, 0xFFF8BBD0, S_MOTIF, 4),
        sp("m_coin", AppLang.t("سکهٔ چرخان", "Spinning coin"), 0xFFFFD740, 0xFFFFAB00, S_MOTIF, 5),
        sp("m_cone", AppLang.t("مخروط نارنجی", "Orange cone"), 0xFFFF6E40, 0xFFFFAB91, S_MOTIF, 6),
        sp("m_can", AppLang.t("استوانهٔ نئونی", "Neon cylinder"), 0xFF76FF03, 0xFF00E5FF, S_MOTIF, 7),
        sp("m_torus", AppLang.t("حلقهٔ شناور", "Floating ring"), 0xFF7C4DFF, 0xFFB388FF, S_MOTIF, 8),
        sp("m_capsule", AppLang.t("کپسول", "Capsule"), 0xFFEF5350, 0xFFFFFFFF, S_MOTIF, 9),
        sp("m_star", AppLang.t("ستارهٔ پنج‌پر", "Five-point star"), 0xFFFFEA00, 0xFFFF9100, S_MOTIF, 10),
        sp("m_hourglass", AppLang.t("ساعت شنی", "Hourglass"), 0xFFD7A86E, 0xFFFFE0B2, S_MOTIF, 11),
        sp("m_top", AppLang.t("فرفره", "Pinwheel"), 0xFFAB47BC, 0xFFE1BEE7, S_MOTIF, 12),
        sp("m_diamond", AppLang.t("لوزی بلورین", "Crystal rhombus"), 0xFF40C4FF, 0xFF84FFFF, S_MOTIF, 13),
        sp("m_spike", AppLang.t("نیزه‌های چرخان", "Spinning spears"), 0xFFB0BEC5, 0xFFECEFF1, S_MOTIF, 14),
        sp("m_twist", AppLang.t("ستون پیچ‌خورده", "Twisted column"), 0xFF8E24AA, 0xFFF06292, S_MOTIF, 15),
        // ---- لوله‌های سه‌بعدی (۸)
        sp("t_neon", AppLang.t("لولهٔ نئونی", "Neon tube"), 0xFF00E5FF, 0xFFFFFFFF, S_TUBE, 0),
        sp("t_candy", AppLang.t("نی آبنباتی", "Candy cane"), 0xFFFF1744, 0xFFFFFFFF, S_TUBE, 1),
        sp("t_glass", AppLang.t("لولهٔ شیشه‌ای", "Glass tube"), 0xFF80D8FF, 0xFFFFFFFF, S_TUBE, 2),
        sp("t_gold", AppLang.t("لولهٔ طلایی", "Golden tube"), 0xFFFFC107, 0xFFFFF8E1, S_TUBE, 3),
        sp("t_lava", AppLang.t("لولهٔ گدازه", "Lava tube"), 0xFF5D4037, 0xFFFF6D00, S_TUBE, 4),
        sp("t_ice", AppLang.t("لولهٔ یخی", "Icy tube"), 0xFFB3E5FC, 0xFFFFFFFF, S_TUBE, 5),
        sp("t_rope", AppLang.t("طناب سه‌بعدی", "3D rope"), 0xFFBCAAA4, 0xFF5D4037, S_TUBE, 6),
        sp("t_led", AppLang.t("ریسهٔ LED", "LED string"), 0xFF37474F, 0xFF00E676, S_TUBE, 7),
        // ---- فنرها (۶)
        sp("c_double", AppLang.t("فنر دوقلو", "Twin spring"), 0xFF00BFA5, 0xFFFF4081, S_COIL, 0),
        sp("c_fat", AppLang.t("فنر ضخیم", "Thick spring"), 0xFFFF7043, 0xFFFFCCBC, S_COIL, 1),
        sp("c_fine", AppLang.t("فنر ریز", "Fine spring"), 0xFF5C6BC0, 0xFF9FA8DA, S_COIL, 2),
        sp("c_gold", AppLang.t("فنر طلایی", "Golden spring"), 0xFFFFC107, 0xFFFFF176, S_COIL, 3),
        sp("c_neon", AppLang.t("فنر نئونی", "Neon spring"), 0xFF00E5FF, 0xFFFFFFFF, S_COIL, 4),
        sp("c_triple", AppLang.t("فنر سه‌رشته", "Triple-strand spring"), 0xFFE53935, 0xFF43A047, S_COIL, 5),
        // ---- روبان‌ها (۵)
        sp("r_duo", AppLang.t("روبان دورو", "Double ribbon"), 0xFFE91E63, 0xFF3F51B5, S_RIBBON, 0),
        sp("r_wide", AppLang.t("نوار پهن", "Wide strip"), 0xFF26C6DA, 0xFF006064, S_RIBBON, 1),
        sp("r_fast", AppLang.t("نوار تند", "Fast strip"), 0xFFFF9800, 0xFF6D4C41, S_RIBBON, 2),
        sp("r_gold", AppLang.t("روبان زرین", "Golden ribbon"), 0xFFFFC107, 0xFF8D6E63, S_RIBBON, 3),
        sp("r_rainbow", AppLang.t("روبان رنگین‌کمان", "Rainbow ribbon"), 0xFFFF4081, 0xFF4A148C, S_RIBBON, 4),
        // ---- گوی‌ها (۵)
        sp("o_pearl", AppLang.t("مروارید", "Pearl"), 0xFFFCE4EC, 0xFFF8BBD0, S_ORB, 0),
        sp("o_planet", AppLang.t("سیارهٔ حلقه‌دار", "Ringed planet"), 0xFFFFB74D, 0xFF80DEEA, S_ORB, 1),
        sp("o_bubble", AppLang.t("حباب شیشه‌ای", "Glass bubble"), 0xFF4FC3F7, 0xFFFFFFFF, S_ORB, 2),
        sp("o_fire", AppLang.t("گوی آتشین", "Fiery orb"), 0xFFE64A19, 0xFFFFEB3B, S_ORB, 3),
        sp("o_marble", AppLang.t("گوی مرمری", "Marble orb"), 0xFF3949AB, 0xFFFFFFFF, S_ORB, 4)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    /** مدخل‌های کاتالوگ برای FreeDesignPens. */
    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t("سه‌بعدی: ${it.title}", "3D: ${it.title}"), PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- مش‌ها

    private val NO = IntArray(0)
    private val motifCache = HashMap<Int, Mini3D.Mesh>()
    private val previewCache = HashMap<Int, Mini3D.Mesh>()

    private fun motif(v: Int): Mini3D.Mesh = synchronized(motifCache) {
        motifCache.getOrPut(v) { buildMotif(v) }
    }

    private fun buildMotif(v: Int): Mini3D.Mesh = when (v) {
        0 -> Mini3D.box(1f, 1f, 1f)
        1 -> Mini3D.lathe(floatArrayOf(0f, -0.7f, 0.7f, 0f, 0f, 0.7f), NO, 4)
        2 -> Mini3D.lathe(floatArrayOf(0f, 0.7f, 0.75f, -0.45f, 0f, -0.45f), NO, 4)
        3 -> Mini3D.lathe(floatArrayOf(0f, 0.45f, 0.55f, 0.45f, 0.55f, -0.45f, 0f, -0.45f), NO, 6)
        4 -> Mini3D.lathe(floatArrayOf(0f, -0.7f, 0.55f, 0f, 0.38f, 0.32f, 0f, 0.32f), NO, 8)
        5 -> Mini3D.lathe(floatArrayOf(0f, 0.1f, 0.6f, 0.1f, 0.6f, -0.1f, 0f, -0.1f), NO, 18)
        6 -> Mini3D.lathe(floatArrayOf(0f, 0.7f, 0.5f, -0.45f, 0f, -0.45f), NO, 12)
        7 -> Mini3D.lathe(floatArrayOf(0f, 0.55f, 0.42f, 0.55f, 0.42f, -0.55f, 0f, -0.55f), NO, 12)
        8 -> Mini3D.helixTube(0.4f, 0.15f, 0f, 0f, 1, 8)
        9 -> Mini3D.lathe(floatArrayOf(0f, -0.75f, 0.22f, -0.65f, 0.32f, -0.4f, 0.32f, 0.4f, 0.22f, 0.65f, 0f, 0.75f), NO, 10)
        10 -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.55f, 0f, 0f, 0.8f), NO, 5)
        11 -> Mini3D.lathe(floatArrayOf(0f, -0.55f, 0.45f, -0.55f, 0.12f, 0f, 0.45f, 0.55f, 0f, 0.55f), NO, 10)
        12 -> Mini3D.lathe(floatArrayOf(0f, -0.65f, 0.12f, -0.45f, 0.5f, 0f, 0.5f, 0.15f, 0.22f, 0.32f, 0.22f, 0.65f, 0f, 0.65f), NO, 12)
        13 -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.5f, 0f, 0f, 0.8f), NO, 6)
        14 -> Mini3D.lathe(floatArrayOf(0f, 0.9f, 0.2f, -0.2f, 0.2f, -0.7f, 0f, -0.7f), NO, 6)
        else -> Mini3D.twistedPrism(0.42f, 0.42f, -0.55f, 0.55f, 10, PI.toFloat(), 6)
    }

    private fun previewModel(spec: Spec): Mini3D.Mesh {
        val key = if (spec.style == S_MOTIF) 1000 + spec.variant else spec.style
        return synchronized(previewCache) {
            previewCache.getOrPut(key) {
                when (spec.style) {
                    S_MOTIF -> {
                        var m = FreeDesignPens3D.penTip(false)
                        val mo = motif(spec.variant)
                        for (i in 0 until 4) {
                            m += mo.moved(dy = -0.4f + i * 0.42f, sx = 0.5f, sy = 0.5f, sz = 0.5f, rotY = i * 0.4f)
                        }
                        m
                    }
                    S_TUBE -> FreeDesignPens3D.modelFor(PenKind.P3D_TUBE)
                    S_COIL -> FreeDesignPens3D.modelFor(PenKind.P3D_SPRING)
                    S_RIBBON -> FreeDesignPens3D.modelFor(PenKind.P3D_RIBBON)
                    else -> FreeDesignPens3D.modelFor(PenKind.P3D_BEADS)
                }
            }
        }
    }

    /** پیش‌نمایش قلم سه‌بعدی چرخان؛ برای قلم‌های قدیمی P3D_* به همان تابع قبلی می‌سپارد. */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, timeSec: Float) {
        // قلم‌های سه‌بعدیِ متحرکِ ترند (anim_3d_tr3_*): همان رسم واقعی روی یک مسیر کوتاه (ساعت از خود رسم می‌آید)
        if (FreeDesignPensTrendDock.isAnimated3D(pen.id)) {
            FreeDesignPensTrendDock.renderPreview(canvas, pen, w, h, null)
            return
        }
        val spec = byId[pen.id]
        if (spec == null && FreeDesignPens3DStatic.has(pen.id)) {
            FreeDesignPens3DStatic.renderPreview(canvas, pen, w, h)
            return
        }
        if (spec == null && FreeDesignPens3DNature.has(pen.id)) {
            FreeDesignPens3DNature.renderPreview(canvas, pen, w, h, timeSec)
            return
        }
        if (spec == null && FreeDesignPens3DUltra.has(pen.id)) {
            FreeDesignPens3DUltra.renderPreview(canvas, pen, w, h, timeSec)
            return
        }
        if (spec == null && FreeDesignPens3DElite.has(pen.id)) {
            FreeDesignPens3DElite.renderPreview(canvas, pen, w, h, timeSec)
            return
        }
        if (spec == null && FreeDesignPens3DPro.has(pen.id)) {
            FreeDesignPens3DPro.renderPreview(canvas, pen, w, h, timeSec)
            return
        }
        if (spec == null) {
            FreeDesignPens3D.renderPenPreview(canvas, pen.kind, pen.preview, w, h, timeSec)
            return
        }
        val bob = sin(timeSec * 2f) * h * 0.035f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.color = Color.argb(46, 0, 0, 0)
        canvas.drawOval(RectF(w * 0.2f, h * 0.84f, w * 0.8f, h * 0.96f), shadow)
        val gloss = if (spec.style == S_TUBE && (spec.variant == 3 || spec.variant == 5)) 0.9f else 0.55f
        Mini3D.draw(
            canvas, previewModel(spec), w / 2f, h * 0.47f + bob, h * 0.4f,
            timeSec * 1.7f, 0.32f, -0.72f, spec.color, 255, gloss
        )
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

    // ---------------------------------------------------------------- رسم اصلی

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int, @Suppress("UNUSED_PARAMETER") rng: Random) {
        if (pts.isEmpty()) return
        val spec = byId[pen.id]
        if (spec == null) {
            if (FreeDesignPens3DStatic.has(pen.id)) {
                FreeDesignPens3DStatic.draw(canvas, pts, pen, color, size, a)
            } else if (FreeDesignPens3DNature.has(pen.id)) {
                FreeDesignPens3DNature.draw(canvas, pts, pen, color, size, a)
            } else if (FreeDesignPens3DUltra.has(pen.id)) {
                FreeDesignPens3DUltra.draw(canvas, pts, pen, color, size, a)
            } else if (FreeDesignPens3DElite.has(pen.id)) {
                FreeDesignPens3DElite.draw(canvas, pts, pen, color, size, a)
            } else {
                FreeDesignPens3DPro.draw(canvas, pts, pen, color, size, a)
            }
            return
        }
        val live = FreeDesignPens.isLive()
        val t = FreeDesignPens.animSeconds()
        val c2 = if (color == spec.color) spec.color2 else hueShift(color, 40f)
        when (spec.style) {
            S_MOTIF -> drawMotif(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_TUBE -> drawTube(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_COIL -> drawCoil(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_RIBBON -> drawRibbon(canvas, pts, spec.variant, color, c2, size, a, t, live)
            else -> drawOrb(canvas, pts, spec.variant, color, c2, size, a, t, live)
        }
    }

    // ---- شکل‌های سه‌بعدی چرخان
    private fun drawMotif(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val mesh = motif(v)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.6f, 90))
        for ((i, f) in fr.withIndex()) {
            val spin = if (live) t * 1.6f + i * 0.6f else i * 0.7f + 0.4f
            val tilt = 0.5f + (if (live) 0.45f * sin(t * 1.1f + i * 0.5f) else (i % 3) * 0.2f)
            val roll = if (live) t * 0.7f + i * 0.3f else i * 0.35f
            val bob = if (live) sin(t * 2.4f + i) * size * 0.12f else 0f
            canvas.drawOval(
                RectF(f.x - size * 0.6f, f.y + size * 0.72f, f.x + size * 0.6f, f.y + size * 0.92f),
                fill(Color.BLACK, (a * 0.16f).toInt())
            )
            Mini3D.draw(
                canvas, mesh, f.x, f.y + bob, size * 1.15f, spin, tilt, roll,
                if (i % 2 == 0) c1 else c2, a, 0.6f
            )
        }
    }

    // ---- لوله‌ها
    private fun baseTube(canvas: Canvas, path: Path, c: Int, size: Float, a: Int, alphaMul: Float = 1f) {
        val aa = (a * alphaMul).toInt()
        canvas.save()
        canvas.translate(size * 0.25f, size * 0.38f)
        canvas.drawPath(path, stroke(Color.BLACK, (aa * 0.2f).toInt(), size * 1.3f))
        canvas.restore()
        canvas.drawPath(path, stroke(shade(c, 0.42f), aa, size * 1.4f))
        canvas.drawPath(path, stroke(c, aa, size * 1.15f))
        canvas.save()
        canvas.translate(-size * 0.12f, -size * 0.16f)
        canvas.drawPath(path, stroke(shade(c, 1.3f, 0.8f), aa, size * 0.66f))
        canvas.restore()
        canvas.save()
        canvas.translate(-size * 0.22f, -size * 0.28f)
        canvas.drawPath(path, stroke(Color.WHITE, (aa * 0.75f).toInt(), size * 0.18f))
        canvas.restore()
    }

    private fun drawTube(canvas: Canvas, pts: List<StrokePoint>, mode: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_MORE_TUBE, mode, c1, c2, size, a, t, live)) return
        val path = FreeDesignPens.smoothPath(pts)
        val twoPi = 2f * PI.toFloat()
        when (mode) {
            0 -> { // نئون
                val pulse = if (live) 0.75f + 0.25f * sin(t * 4f) else 1f
                canvas.drawPath(path, stroke(c1, (a * 0.12f * pulse).toInt(), size * 2.8f))
                canvas.drawPath(path, stroke(c1, (a * 0.2f * pulse).toInt(), size * 2f))
                canvas.drawPath(path, stroke(shade(c1, 0.55f), a, size * 1.15f))
                canvas.drawPath(path, stroke(c1, a, size * 0.85f))
                canvas.drawPath(path, stroke(Color.WHITE, (a * pulse).toInt(), size * 0.32f))
            }
            1 -> { // آبنباتی
                baseTube(canvas, path, 0xFFF5F5F5.toInt(), size, a)
                val off = if (live) t * size * 2f else 0f
                val sw = stroke(c1, (a * 0.9f).toInt(), size * 0.5f, Paint.Cap.BUTT)
                for (f in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.5f, 150), off)) {
                    val nx = -sin(f.ang); val ny = cos(f.ang)
                    val tx = cos(f.ang); val ty = sin(f.ang)
                    val l = size * 0.57f
                    canvas.drawLine(f.x + nx * l - tx * size * 0.35f, f.y + ny * l - ty * size * 0.35f, f.x - nx * l + tx * size * 0.35f, f.y - ny * l + ty * size * 0.35f, sw)
                }
            }
            2 -> { // شیشه‌ای
                canvas.drawPath(path, stroke(c1, (a * 0.45f).toInt(), size * 1.4f))
                canvas.drawPath(path, stroke(c1, (a * 0.22f).toInt(), size * 1.1f))
                canvas.save()
                canvas.translate(-size * 0.2f, -size * 0.28f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.65f).toInt(), size * 0.2f))
                canvas.restore()
                val off = if (live) t * size * 1.5f else 0f
                for ((i, f) in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 2.2f, 100), off).withIndex()) {
                    val nx = -sin(f.ang); val ny = cos(f.ang)
                    val w = sin(f.dist * 0.3f + i) * size * 0.25f
                    canvas.drawCircle(f.x + nx * w, f.y + ny * w, size * 0.15f, stroke(Color.WHITE, (a * 0.7f).toInt(), max(1f, size * 0.05f)).apply { style = Paint.Style.STROKE })
                }
            }
            3 -> { // طلایی
                baseTube(canvas, path, c1, size, a)
                canvas.save()
                canvas.translate(0f, size * 0.3f)
                canvas.drawPath(path, stroke(shade(c1, 0.55f, 1.1f), (a * 0.6f).toInt(), size * 0.35f))
                canvas.restore()
                val off = if (live) t * size * 4.5f else 0f
                val ray = stroke(Color.WHITE, a, max(1f, size * 0.06f))
                for (f in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 4.5f, 80), off)) {
                    val gx = f.x - size * 0.2f; val gy = f.y - size * 0.3f
                    canvas.drawCircle(gx, gy, size * 0.16f, fill(Color.WHITE, a))
                    canvas.drawLine(gx - size * 0.45f, gy, gx + size * 0.45f, gy, ray)
                    canvas.drawLine(gx, gy - size * 0.45f, gx, gy + size * 0.45f, ray)
                }
            }
            4 -> { // گدازه
                baseTube(canvas, path, shade(c1, 0.8f), size, a)
                val off = if (live) t * size * 2.5f else 0f
                for ((i, f) in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.7f, 120), off).withIndex()) {
                    val r = size * (0.28f + 0.2f * sin(f.dist * 0.2f + (if (live) t * 3f else 0f) + i))
                    canvas.drawCircle(f.x, f.y, r * 1.9f, fill(c2, (a * 0.28f).toInt()))
                    canvas.drawCircle(f.x, f.y, r, fill(c2, a))
                    canvas.drawCircle(f.x, f.y, r * 0.45f, fill(0xFFFFF59D.toInt(), a))
                }
            }
            5 -> { // یخی
                baseTube(canvas, path, c1, size, a, 0.75f)
                val tw = stroke(Color.WHITE, (a * 0.6f).toInt(), max(1f, size * 0.05f))
                for ((i, f) in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 2.4f, 90)).withIndex()) {
                    val nx = -sin(f.ang); val ny = cos(f.ang)
                    val s = size * 0.4f
                    canvas.drawLine(f.x - nx * s, f.y - ny * s, f.x + nx * s * 0.2f + cos(f.ang) * s * 0.4f, f.y + ny * s * 0.2f + sin(f.ang) * s * 0.4f, tw)
                    if (live) {
                        val k = 0.5f + 0.5f * sin(t * 3f + i * 1.7f)
                        canvas.drawCircle(f.x + nx * s * 0.4f, f.y + ny * s * 0.4f, size * 0.1f * k, fill(Color.WHITE, (a * k).toInt()))
                    }
                }
            }
            6 -> { // طناب
                baseTube(canvas, path, c1, size, a)
                val off = if (live) t * size * 2f else 0f
                val strand = stroke(c2, (a * 0.5f).toInt(), size * 0.2f, Paint.Cap.BUTT)
                for (f in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.7f, 260), off)) {
                    val nx = -sin(f.ang); val ny = cos(f.ang)
                    val tx = cos(f.ang); val ty = sin(f.ang)
                    val l = size * 0.55f
                    canvas.drawLine(f.x + nx * l - tx * size * 0.3f, f.y + ny * l - ty * size * 0.3f, f.x - nx * l + tx * size * 0.3f, f.y - ny * l + ty * size * 0.3f, strand)
                }
            }
            else -> { // LED
                baseTube(canvas, path, c1, size, a)
                val step = if (live) (t * 6f).toInt() else 0
                for ((i, f) in FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.1f, 220)).withIndex()) {
                    val on = (i + step) % 4 == 0
                    if (on) canvas.drawCircle(f.x, f.y, size * 0.9f, fill(c2, (a * 0.25f).toInt()))
                    canvas.drawCircle(f.x, f.y, size * 0.32f, fill(if (on) c2 else shade(c2, 0.4f), if (on) a else (a * 0.5f).toInt()))
                    if (on) canvas.drawCircle(f.x - size * 0.08f, f.y - size * 0.1f, size * 0.1f, fill(Color.WHITE, a))
                }
            }
        }
        @Suppress("UNUSED_VARIABLE") val unused = twoPi
    }

    // ---- فنرها
    private fun drawCoil(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_MORE_COIL, v, c1, c2, size, a, t, live)) return
        val cols: IntArray = when (v) {
            0 -> intArrayOf(c1, c2)
            5 -> intArrayOf(c1, c2, hueShift(c1, 240f))
            else -> intArrayOf(c1)
        }
        val rMul = when (v) { 1 -> 1.15f; 2 -> 0.55f; else -> 1f }
        val wMul = when (v) { 1 -> 1.5f; 2 -> 0.6f; 4, 5 -> 0.8f; else -> 1f }
        val kMul = when (v) { 1 -> 0.8f; 2 -> 1.8f; else -> 1f }
        val sp = FreeDesignPens3D.capSp(pts, size * 0.18f, 500)
        val fr = FreeDesignPens3D.frames(pts, sp)
        if (fr.size < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.6f, fill(c1, a))
            return
        }
        val twoPi = 2f * PI.toFloat()
        val k = twoPi / (size * 1.5f / kMul)
        val shift = if (live) t * 4f else 0f
        val rad = size * 0.8f * rMul
        val n = fr.size
        val ns = cols.size
        val xs = Array(ns) { FloatArray(n) }
        val ys = Array(ns) { FloatArray(n) }
        val ds = Array(ns) { FloatArray(n) }
        for (s in 0 until ns) {
            val ph = twoPi * s / ns
            for ((i, f) in fr.withIndex()) {
                val th = f.dist * k + shift + ph
                val off = sin(th) * rad
                xs[s][i] = f.x - sin(f.ang) * off
                ys[s][i] = f.y + cos(f.ang) * off
                ds[s][i] = cos(th)
            }
        }
        if (v == 4) {
            for (s in 0 until ns) {
                val gp = Path()
                for (i in 0 until n) if (i == 0) gp.moveTo(xs[s][i], ys[s][i]) else gp.lineTo(xs[s][i], ys[s][i])
                canvas.drawPath(gp, stroke(cols[s], (a * 0.16f).toInt(), size * 1.2f))
            }
        }
        for (s in 0 until ns) {
            val back = stroke(shade(cols[s], 0.4f), a, size * 0.24f * wMul)
            for (i in 1 until n) if ((ds[s][i - 1] + ds[s][i]) / 2f < 0f) canvas.drawLine(xs[s][i - 1], ys[s][i - 1], xs[s][i], ys[s][i], back)
        }
        for (s in 0 until ns) {
            val front = stroke(cols[s], a, size * 0.3f * wMul)
            val hi = stroke(Color.WHITE, (a * 0.55f).toInt(), size * 0.08f * wMul)
            for (i in 1 until n) {
                val d = (ds[s][i - 1] + ds[s][i]) / 2f
                if (d >= 0f) {
                    front.color = shade(cols[s], 0.8f + 0.3f * d)
                    front.alpha = a.coerceIn(0, 255)
                    front.strokeWidth = size * (0.26f + 0.08f * d) * wMul
                    canvas.drawLine(xs[s][i - 1], ys[s][i - 1], xs[s][i], ys[s][i], front)
                    canvas.drawLine(xs[s][i - 1] - size * 0.06f, ys[s][i - 1] - size * 0.08f, xs[s][i] - size * 0.06f, ys[s][i] - size * 0.08f, hi)
                }
            }
        }
    }

    // ---- روبان‌ها
    private fun drawRibbon(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val wMul = when (v) { 1 -> 1.6f; 2 -> 0.7f; 3 -> 1.1f; else -> 1f }
        val fMul = when (v) { 1 -> 0.6f; 2 -> 1.8f; else -> 1f }
        val rainbow = v == 4
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.26f, 480))
        if (fr.size < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.6f, fill(c1, a))
            return
        }
        val twoPi = 2f * PI.toFloat()
        val k = twoPi / (size * 5f / fMul)
        val shift = if (live) t * 3.2f * fMul else 0f
        for (i in 1 until fr.size) {
            val f0 = fr[i - 1]; val f1 = fr[i]
            val r0 = f0.dist * k + shift; val r1 = f1.dist * k + shift
            val w0 = cos(r0) * size * 1.05f * wMul
            val w1 = cos(r1) * size * 1.05f * wMul
            val n0x = -sin(f0.ang); val n0y = cos(f0.ang)
            val n1x = -sin(f1.ang); val n1y = cos(f1.ang)
            val quad = Path()
            quad.moveTo(f0.x + n0x * w0, f0.y + n0y * w0)
            quad.lineTo(f1.x + n1x * w1, f1.y + n1y * w1)
            quad.lineTo(f1.x - n1x * w1, f1.y - n1y * w1)
            quad.lineTo(f0.x - n0x * w0, f0.y - n0y * w0)
            quad.close()
            val front = (w0 + w1) >= 0f
            val lit = 0.5f + 0.5f * sin(r0 + 0.9f)
            val fc = if (rainbow) hueShift(c1, f0.dist / size * 18f) else c1
            val bc = if (rainbow) shade(fc, 0.55f) else c2
            val c = if (front) shade(fc, 0.6f + 0.6f * lit) else shade(bc, 0.35f + 0.55f * lit, 0.95f)
            canvas.drawPath(quad, fill(c, a))
            if (lit > 0.88f && front) canvas.drawPath(quad, fill(Color.WHITE, (a * 0.3f).toInt()))
            canvas.drawLine(
                f0.x + n0x * w0, f0.y + n0y * w0, f1.x + n1x * w1, f1.y + n1y * w1,
                stroke(shade(c, 0.5f), (a * 0.9f).toInt(), max(1f, size * 0.05f))
            )
        }
    }

    // ---- گوی‌ها
    private fun drawOrb(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val step = if (v == 1) size * 2.8f else size * 1.2f
        val s = FreeDesignPens.sample(pts, step)
        for ((i, p) in s.withIndex()) {
            val bob = if (live) 1f + 0.1f * sin(t * 3f + i * 0.8f) else 1f
            val r = size * (if (v == 1) 0.72f else 0.62f) * bob
            val orbit = if (live) t * 1.3f + i * 0.5f else 0.6f
            val lx = cos(orbit) * r * 0.32f - r * 0.15f
            val ly = -r * 0.32f + sin(orbit) * r * 0.14f
            canvas.drawOval(
                RectF(p.x - r * 0.9f, p.y + r * 0.78f, p.x + r * 0.9f, p.y + r * 1.08f),
                fill(Color.BLACK, (a * 0.18f).toInt())
            )
            when (v) {
                0 -> { // مروارید
                    val g = Paint(Paint.ANTI_ALIAS_FLAG)
                    g.shader = RadialGradient(
                        p.x + lx, p.y + ly, r * 1.3f,
                        intArrayOf(Color.WHITE, c1, shade(c2, 0.8f), shade(c2, 0.55f, 0.6f)),
                        floatArrayOf(0f, 0.4f, 0.8f, 1f), Shader.TileMode.CLAMP
                    )
                    g.alpha = a.coerceIn(0, 255)
                    canvas.drawCircle(p.x, p.y, r, g)
                    canvas.drawCircle(p.x + lx, p.y + ly, r * 0.16f, fill(Color.WHITE, a))
                }
                1 -> { // سیاره با حلقه
                    canvas.save()
                    canvas.rotate(-22f, p.x, p.y)
                    val ring = RectF(p.x - r * 1.7f, p.y - r * 0.5f, p.x + r * 1.7f, p.y + r * 0.5f)
                    val rp = stroke(c2, a, r * 0.22f)
                    rp.style = Paint.Style.STROKE
                    canvas.drawArc(ring, 180f, 180f, false, rp)
                    canvas.restore()
                    sphereBall(canvas, p.x, p.y, r, c1, a, lx, ly)
                    canvas.save()
                    canvas.rotate(-22f, p.x, p.y)
                    canvas.drawArc(ring, 0f, 180f, false, rp)
                    canvas.restore()
                }
                2 -> { // حباب
                    val g = Paint(Paint.ANTI_ALIAS_FLAG)
                    g.shader = RadialGradient(
                        p.x, p.y, r,
                        intArrayOf(withA(c1, 10), withA(c1, 50), withA(c1, 170)),
                        floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP
                    )
                    g.alpha = a.coerceIn(0, 255)
                    canvas.drawCircle(p.x, p.y, r, g)
                    val rim = stroke(Color.WHITE, (a * 0.6f).toInt(), max(1f, r * 0.07f))
                    rim.style = Paint.Style.STROKE
                    canvas.drawArc(RectF(p.x - r * 0.75f, p.y - r * 0.75f, p.x + r * 0.75f, p.y + r * 0.75f), 200f, 70f, false, rim)
                    canvas.drawCircle(p.x + lx, p.y + ly, r * 0.14f, fill(Color.WHITE, a))
                }
                3 -> { // گوی آتشین
                    val fl = if (live) 0.88f + 0.12f * sin(t * 9f + i * 2f) else 1f
                    canvas.drawCircle(p.x, p.y, r * 1.7f * fl, fill(c1, (a * 0.2f).toInt()))
                    val g = Paint(Paint.ANTI_ALIAS_FLAG)
                    g.shader = RadialGradient(
                        p.x + lx, p.y + ly, r * 1.2f,
                        intArrayOf(Color.WHITE, c2, c1, shade(c1, 0.3f)),
                        floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP
                    )
                    g.alpha = a.coerceIn(0, 255)
                    canvas.drawCircle(p.x, p.y, r * fl, g)
                }
                else -> { // مرمر
                    sphereBall(canvas, p.x, p.y, r, c1, a, lx, ly)
                    val clip = Path()
                    clip.addCircle(p.x, p.y, r, Path.Direction.CW)
                    canvas.save()
                    canvas.clipPath(clip)
                    val ang = (if (live) t * 40f else 25f) + i * 30f
                    canvas.rotate(ang, p.x, p.y)
                    canvas.drawLine(p.x - r * 1.2f, p.y, p.x + r * 1.2f, p.y, stroke(c2, (a * 0.55f).toInt(), r * 0.35f, Paint.Cap.BUTT))
                    canvas.drawLine(p.x - r * 1.2f, p.y + r * 0.55f, p.x + r * 1.2f, p.y + r * 0.55f, stroke(hueShift(c1, 40f), (a * 0.5f).toInt(), r * 0.2f, Paint.Cap.BUTT))
                    canvas.restore()
                    canvas.drawCircle(p.x + lx, p.y + ly, r * 0.15f, fill(Color.WHITE, (a * 0.9f).toInt()))
                }
            }
        }
    }

    private fun sphereBall(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int, lx: Float, ly: Float) {
        val g = Paint(Paint.ANTI_ALIAS_FLAG)
        g.shader = RadialGradient(
            x + lx, y + ly, r * 1.3f,
            intArrayOf(shade(c, 1.5f, 0.4f), c, shade(c, 0.3f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        g.alpha = a.coerceIn(0, 255)
        canvas.drawCircle(x, y, r, g)
    }

    @Suppress("unused")
    private fun absF(v: Float) = abs(v)
}
