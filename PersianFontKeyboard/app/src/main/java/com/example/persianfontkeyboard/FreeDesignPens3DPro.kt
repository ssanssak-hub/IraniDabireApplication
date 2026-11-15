package com.example.persianfontkeyboard

import android.graphics.BlurMaskFilter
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * ۴۵ قلم سه‌بعدی متحرک تازه (شناسه‌ها با anim_3d_p_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
 *
 * خانواده‌ها:
 *  - ۲۰ شکل سه‌بعدی چرخان (گلدان، مهرهٔ شطرنج، لامپ، موشک، چرخ‌دنده، ...)
 *  - ۹ لولهٔ سه‌بعدی (نئون کروم، مسی، زمردی، گدازه، کهکشانی، ...)
 *  - ۶ فنر و مارپیچ سه‌بعدی
 *  - ۵ روبان پیچان
 *  - ۵ گوی براق
 */
object FreeDesignPens3DPro {

    private const val S_MOTIF = 0
    private const val S_TUBE = 1
    private const val S_COIL = 2
    private const val S_RIBBON = 3
    private const val S_ORB = 4

    class Spec(val id: String, val title: String, val color: Int, val color2: Int, val style: Int, val variant: Int)

    private fun sp(id: String, title: String, c1: Long, c2: Long, style: Int, v: Int) =
        Spec("anim_3d_p_$id", title, c1.toInt(), c2.toInt(), style, v)

    val specs: List<Spec> = listOf(
        // ---- شکل‌های چرخان (۲۰)
        sp("m_vase", AppLang.t("گلدان سفالی", "Clay pot"), 0xFFE07A5F, 0xFFF2CC8F, S_MOTIF, 0),
        sp("m_pawn", AppLang.t("مهرهٔ شطرنج", "Chess piece"), 0xFF8D6E63, 0xFFEFEBE9, S_MOTIF, 1),
        sp("m_bottle", AppLang.t("بطری شیشه‌ای", "Glass bottle"), 0xFF26A69A, 0xFFB2DFDB, S_MOTIF, 2),
        sp("m_bulb", AppLang.t("لامپ درخشان", "Glowing lamp"), 0xFFFFEB3B, 0xFFFFF9C4, S_MOTIF, 3),
        sp("m_mushroom", AppLang.t("قارچ جادویی", "Magic mushroom"), 0xFFE53935, 0xFFFFFFFF, S_MOTIF, 4),
        sp("m_tower", AppLang.t("برج سنگی", "Stone tower"), 0xFF90A4AE, 0xFFCFD8DC, S_MOTIF, 5),
        sp("m_bell", AppLang.t("زنگ برنزی", "Bronze bell"), 0xFFCD7F32, 0xFFFFD180, S_MOTIF, 6),
        sp("m_goblet", AppLang.t("جام زرین", "Golden goblet"), 0xFFFFC107, 0xFFFFF176, S_MOTIF, 7),
        sp("m_acorn", AppLang.t("بلوط", "Acorn"), 0xFF8D6E63, 0xFFA1887F, S_MOTIF, 8),
        sp("m_drop", AppLang.t("قطرهٔ آبی", "Blue droplet"), 0xFF29B6F6, 0xFFE1F5FE, S_MOTIF, 9),
        sp("m_rocket", AppLang.t("موشک", "Rocket"), 0xFFEF5350, 0xFFECEFF1, S_MOTIF, 10),
        sp("m_lantern", AppLang.t("فانوس", "Lantern"), 0xFFFF7043, 0xFFFFCC80, S_MOTIF, 11),
        sp("m_propeller", AppLang.t("ملخ", "Locust"), 0xFF78909C, 0xFFFFAB91, S_MOTIF, 12),
        sp("m_cross3", AppLang.t("صلیب سه‌محوره", "Three-axis cross"), 0xFF7E57C2, 0xFFB39DDB, S_MOTIF, 13),
        sp("m_starcube", AppLang.t("ستارهٔ مکعبی", "Cubic star"), 0xFF00BCD4, 0xFF80DEEA, S_MOTIF, 14),
        sp("m_arrow", AppLang.t("پیکان نئونی", "Neon arrow"), 0xFF69F0AE, 0xFF00E676, S_MOTIF, 15),
        sp("m_shell", AppLang.t("صدف مارپیچ", "Spiral shell"), 0xFFF8BBD0, 0xFFFFCCBC, S_MOTIF, 16),
        sp("m_gear", AppLang.t("چرخ‌دنده", "Gear"), 0xFF607D8B, 0xFFB0BEC5, S_MOTIF, 17),
        sp("m_saturn", AppLang.t("سیارهٔ حلقه‌ای", "Ringed planet"), 0xFFFFA726, 0xFFFFE0B2, S_MOTIF, 18),
        sp("m_cluster", AppLang.t("خوشهٔ بلور", "Crystal cluster"), 0xFFAB47BC, 0xFFE1BEE7, S_MOTIF, 19),
        // ---- لوله‌ها (۹)
        sp("t_chrome_neon", AppLang.t("نئون کروم", "Chrome neon"), 0xFF00E5FF, 0xFFFFFFFF, S_TUBE, 0),
        sp("t_gum", AppLang.t("آدامس بادکنکی", "Bubble gum"), 0xFFFF4081, 0xFFFFC1E3, S_TUBE, 1),
        sp("t_copper", AppLang.t("لولهٔ مسی", "Copper tube"), 0xFFB87333, 0xFFFFCC80, S_TUBE, 2),
        sp("t_emerald", AppLang.t("شیشهٔ زمردی", "Emerald glass"), 0xFF00C853, 0xFFB9F6CA, S_TUBE, 3),
        sp("t_cable", AppLang.t("کابل نقره‌ای", "Silver cable"), 0xFFB0BEC5, 0xFF607D8B, S_TUBE, 4),
        sp("t_hose", AppLang.t("شیلنگ رنگین‌کمان", "Rainbow hose"), 0xFFFF5252, 0xFF40C4FF, S_TUBE, 5),
        sp("t_magma", AppLang.t("درز گدازه", "Lava seam"), 0xFF3E2723, 0xFFFF6D00, S_TUBE, 6),
        sp("t_galaxy", AppLang.t("لولهٔ کهکشانی", "Galactic tube"), 0xFF1A237E, 0xFFE040FB, S_TUBE, 7),
        sp("t_frozen", AppLang.t("لولهٔ یخ‌زده", "Frozen tube"), 0xFF81D4FA, 0xFFFFFFFF, S_TUBE, 8),
        // ---- فنرها (۶)
        sp("c_copper", AppLang.t("فنر مسی", "Copper spring"), 0xFFB87333, 0xFFFFCC80, S_COIL, 0),
        sp("c_rubber", AppLang.t("فنر لاستیکی", "Rubber spring"), 0xFF43A047, 0xFFA5D6A7, S_COIL, 1),
        sp("c_glass", AppLang.t("مارپیچ شیشه‌ای", "Glass helix"), 0xFF4FC3F7, 0xFFF48FB1, S_COIL, 2),
        sp("c_golden", AppLang.t("مارپیچ زرین", "Golden helix"), 0xFFFFC107, 0xFFFFF59D, S_COIL, 3),
        sp("c_neon", AppLang.t("فنر نئونی", "Neon spring"), 0xFFD500F9, 0xFFFFFFFF, S_COIL, 4),
        sp("c_dna", AppLang.t("مارپیچ دی‌ان‌ای", "DNA helix"), 0xFF26C6DA, 0xFFFF7043, S_COIL, 5),
        // ---- روبان‌ها (۵)
        sp("r_satin", AppLang.t("ساتن سرخ", "Red satin"), 0xFFD32F2F, 0xFF8E0000, S_RIBBON, 0),
        sp("r_holo", AppLang.t("فویل هولوگرام", "Hologram foil"), 0xFF7C4DFF, 0xFF00E5FF, S_RIBBON, 1),
        sp("r_paper", AppLang.t("نوار کاغذی", "Paper ribbon"), 0xFFFFCC80, 0xFFFFE0B2, S_RIBBON, 2),
        sp("r_silk", AppLang.t("ابریشم موجی", "Wavy silk"), 0xFF26C6DA, 0xFF006064, S_RIBBON, 3),
        sp("r_carbon", AppLang.t("کربن‌فایبر", "Carbon fiber"), 0xFF37474F, 0xFF90A4AE, S_RIBBON, 4),
        // ---- گوی‌ها (۵)
        sp("o_crystal", AppLang.t("گوی بلورین", "Crystal orb"), 0xFF90CAF9, 0xFFE1BEE7, S_ORB, 0),
        sp("o_chrome", AppLang.t("گوی کروم", "Chrome orb"), 0xFF607D8B, 0xFFE3F2FD, S_ORB, 1),
        sp("o_marble", AppLang.t("تیلهٔ شیشه‌ای", "Glass marble"), 0xFF3F51B5, 0xFFFFCA28, S_ORB, 2),
        sp("o_lava", AppLang.t("گوی گدازه", "Lava orb"), 0xFF3E2723, 0xFFFF6D00, S_ORB, 3),
        sp("o_disco", AppLang.t("گوی دیسکو", "Disco ball"), 0xFF9E9E9E, 0xFFFFFFFF, S_ORB, 4)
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
        0 -> lathe(12, 0f, -0.7f, 0.32f, -0.7f, 0.5f, -0.2f, 0.3f, 0.25f, 0.2f, 0.4f, 0.3f, 0.7f, 0f, 0.7f)
        1 -> lathe(12, 0f, -0.7f, 0.42f, -0.7f, 0.42f, -0.55f, 0.17f, -0.15f, 0.17f, 0.15f, 0.3f, 0.2f, 0.3f, 0.28f, 0.2f, 0.32f, 0.22f, 0.5f, 0.12f, 0.68f, 0f, 0.72f)
        2 -> lathe(12, 0f, -0.7f, 0.3f, -0.7f, 0.3f, 0.1f, 0.12f, 0.3f, 0.12f, 0.55f, 0.16f, 0.55f, 0.16f, 0.68f, 0f, 0.68f)
        3 -> lathe(12, 0f, -0.72f, 0.2f, -0.72f, 0.2f, -0.45f, 0.35f, -0.25f, 0.5f, 0.1f, 0.42f, 0.45f, 0.22f, 0.68f, 0f, 0.74f)
        4 -> lathe(12, 0f, -0.7f, 0.14f, -0.7f, 0.14f, -0.05f, 0.6f, -0.02f, 0.55f, 0.25f, 0.3f, 0.55f, 0f, 0.65f)
        5 -> lathe(8, 0f, -0.75f, 0.4f, -0.75f, 0.4f, -0.5f, 0.28f, -0.5f, 0.28f, 0.1f, 0.4f, 0.1f, 0.4f, 0.3f, 0.32f, 0.3f, 0.32f, 0.55f, 0f, 0.55f)
        6 -> lathe(12, 0f, -0.7f, 0.55f, -0.7f, 0.5f, -0.55f, 0.38f, -0.1f, 0.25f, 0.3f, 0.1f, 0.5f, 0.12f, 0.65f, 0f, 0.7f)
        7 -> lathe(12, 0f, -0.7f, 0.4f, -0.7f, 0.4f, -0.62f, 0.1f, -0.55f, 0.08f, -0.1f, 0.45f, 0.15f, 0.5f, 0.65f, 0f, 0.65f)
        8 -> lathe(10, 0f, -0.75f, 0.1f, -0.7f, 0.38f, -0.4f, 0.4f, 0f, 0.5f, 0.05f, 0.5f, 0.3f, 0.3f, 0.5f, 0.1f, 0.6f, 0f, 0.62f)
        9 -> lathe(12, 0f, -0.7f, 0.28f, -0.6f, 0.42f, -0.3f, 0.38f, 0f, 0.22f, 0.35f, 0.08f, 0.62f, 0f, 0.8f)
        10 -> lathe(10, 0f, -0.8f, 0.2f, -0.8f, 0.26f, -0.6f, 0.26f, 0.2f, 0.18f, 0.55f, 0f, 0.85f) +
            Mini3D.box(0.7f, 0.2f, 0.05f).moved(dy = -0.55f) + Mini3D.box(0.05f, 0.2f, 0.7f).moved(dy = -0.55f)
        11 -> lathe(6, 0f, -0.75f, 0.25f, -0.75f, 0.5f, -0.3f, 0.5f, 0.2f, 0.25f, 0.65f, 0.08f, 0.7f, 0.08f, 0.8f, 0f, 0.8f)
        12 -> Mini3D.box(0.75f, 0.05f, 0.15f) + Mini3D.box(0.15f, 0.05f, 0.75f) + lathe(8, 0f, -0.15f, 0.12f, -0.15f, 0.12f, 0.15f, 0f, 0.15f)
        13 -> Mini3D.box(0.9f, 0.22f, 0.22f) + Mini3D.box(0.22f, 0.9f, 0.22f) + Mini3D.box(0.22f, 0.22f, 0.9f)
        14 -> Mini3D.box(0.8f, 0.8f, 0.8f) + Mini3D.box(0.8f, 0.8f, 0.8f).moved(rotY = 0.785f)
        15 -> lathe(8, 0f, 0.85f, 0.38f, 0.3f, 0.14f, 0.3f, 0.14f, -0.7f, 0f, -0.7f)
        16 -> Mini3D.helixTube(0.35f, 0.12f, -0.6f, 0.3f, 4, 6)
        17 -> lathe(10, 0f, -0.15f, 0.5f, -0.15f, 0.5f, 0.15f, 0f, 0.15f) +
            Mini3D.box(0.45f, 0.1f, 0.14f).moved(dx = 0.55f) + Mini3D.box(0.45f, 0.1f, 0.14f).moved(dx = -0.55f) +
            Mini3D.box(0.14f, 0.1f, 0.45f).moved(dz = 0.55f) + Mini3D.box(0.14f, 0.1f, 0.45f).moved(dz = -0.55f)
        18 -> Mini3D.sphere(0.38f, 0f, 10) + Mini3D.helixTube(0.62f, 0.05f, 0f, 0f, 1, 8)
        else -> lathe(6, 0f, -0.7f, 0.2f, -0.7f, 0.2f, 0.2f, 0f, 0.7f) +
            lathe(6, 0f, -0.7f, 0.15f, -0.7f, 0.15f, 0.0f, 0f, 0.45f).moved(dx = 0.28f, dy = -0.1f, sy = 0.9f) +
            lathe(6, 0f, -0.7f, 0.15f, -0.7f, 0.15f, 0.0f, 0f, 0.45f).moved(dx = -0.28f, dy = -0.15f, sy = 0.8f)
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

    private fun blurred(p: Paint, r: Float): Paint {
        p.maskFilter = BlurMaskFilter(r.coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        return p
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
            S_COIL -> drawCoil(canvas, pts, spec.variant, color, c2, size, a, t, live)
            S_RIBBON -> drawRibbon(canvas, pts, spec.variant, color, c2, size, a, t, live)
            else -> drawOrb(canvas, pts, spec.variant, color, c2, size, a, t, live)
        }
    }

    // ---- شکل‌های چرخان
    private fun drawMotif(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val mesh = motif(v)
        val gap = if (v == 16 || v == 18 || v == 17) 1.9f else 1.6f
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * gap, 90))
        val mode = v % 4
        for ((i, f) in fr.withIndex()) {
            val ph = if (live) t else 0f
            var spin = if (live) ph * 1.5f + i * 0.55f else i * 0.7f + 0.4f
            var tilt = 0.45f
            var roll = 0f
            var sc = size * 1.1f
            when (mode) {
                0 -> tilt += if (live) 0.35f * sin(ph * 1.1f + i * 0.5f) else (i % 3) * 0.15f
                1 -> {
                    tilt = if (live) ph * 1.2f + i else 0.6f + i * 0.5f
                    roll = if (live) ph * 0.8f else i * 0.4f
                }
                2 -> {
                    spin = if (live) sin(ph * 1.8f + i * 0.7f) * 1.1f else i * 0.5f
                    roll = if (live) sin(ph * 1.3f + i) * 0.35f else 0f
                }
                else -> if (live) sc *= 1f + 0.14f * sin(ph * 3f + i * 0.9f)
            }
            val bob = if (live) sin(ph * 2.4f + i) * size * 0.12f else 0f
            if (v == 3 || v == 15 || v == 11) glow(canvas, f.x, f.y + bob, size * 1.5f, c1, (a * 0.4f).toInt())
            canvas.drawOval(
                RectF(f.x - size * 0.6f, f.y + size * 0.72f, f.x + size * 0.6f, f.y + size * 0.92f),
                fill(Color.BLACK, (a * 0.16f).toInt())
            )
            Mini3D.draw(canvas, mesh, f.x, f.y + bob, sc, spin, tilt, roll, if (i % 2 == 0) c1 else c2, a, 0.6f)
        }
    }

    // ---- لوله‌ها
    private fun cyl(canvas: Canvas, path: Path, base: Int, w: Float, a: Int) {
        val steps = floatArrayOf(1f, 0.82f, 0.62f, 0.42f, 0.22f)
        val vs = floatArrayOf(0.55f, 0.75f, 0.95f, 1.12f, 1.25f)
        for (k in steps.indices) {
            canvas.drawPath(path, stroke(shade(base, vs[k], if (k >= 3) 0.85f else 1f), a, w * steps[k]))
        }
        canvas.save()
        canvas.translate(-w * 0.16f, -w * 0.2f)
        canvas.drawPath(path, stroke(Color.WHITE, (a * 0.5f).toInt(), max(1f, w * 0.1f)))
        canvas.restore()
    }

    private fun drawTube(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_PRO_TUBE, v, c1, c2, size, a, t, live)) return
        val path = FreeDesignPens.smoothPath(pts)
        val w = size * 1.5f
        val ph = if (live) t else 0f
        canvas.save()
        canvas.translate(size * 0.12f, size * 0.2f)
        canvas.drawPath(path, stroke(Color.BLACK, (a * 0.18f).toInt(), w))
        canvas.restore()
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.9f, 160))
        when (v) {
            0 -> {
                canvas.drawPath(path, blurred(stroke(c1, (a * 0.5f).toInt(), w * 1.9f), size * 0.9f))
                cyl(canvas, path, shade(c1, 0.6f), w * 0.85f, a)
                canvas.drawPath(path, stroke(Color.WHITE, a, w * 0.18f))
            }
            1 -> {
                cyl(canvas, path, c1, w, a)
                for ((i, f) in fr.withIndex()) {
                    val pulse = if (live) 1f + 0.25f * sin(ph * 3f + i) else 1f
                    canvas.drawCircle(f.x + (hr(i, 1) - 0.5f) * w * 0.5f, f.y + (hr(i, 2) - 0.5f) * w * 0.4f, size * 0.12f * pulse, fill(c2, (a * 0.8f).toInt()))
                }
            }
            2 -> {
                cyl(canvas, path, c1, w, a)
                val band = stroke(shade(c1, 0.45f), (a * 0.6f).toInt(), w * 1.02f, Paint.Cap.BUTT)
                band.pathEffect = DashPathEffect(floatArrayOf(size * 0.35f, size * 2.4f), -ph * size * 3f)
                canvas.drawPath(path, band)
                val bh = stroke(c2, (a * 0.5f).toInt(), w * 0.5f, Paint.Cap.BUTT)
                bh.pathEffect = DashPathEffect(floatArrayOf(size * 0.2f, size * 2.55f), -ph * size * 3f)
                canvas.drawPath(path, bh)
            }
            3 -> {
                cyl(canvas, path, c1, w, (a * 0.7f).toInt())
                canvas.drawPath(path, stroke(shade(c1, 0.4f), (a * 0.5f).toInt(), max(1f, size * 0.08f)))
                val g = stroke(c2, a, w * 0.22f, Paint.Cap.ROUND)
                g.pathEffect = DashPathEffect(floatArrayOf(size * 1.2f, size * 4.5f), -ph * size * 6f)
                canvas.drawPath(path, g)
            }
            4 -> {
                canvas.drawPath(path, stroke(shade(c2, 0.55f), a, w))
                val p1 = stroke(c1, a, w * 0.9f, Paint.Cap.BUTT)
                p1.pathEffect = DashPathEffect(floatArrayOf(size * 0.9f, size * 0.9f), -ph * size * 2f)
                canvas.drawPath(path, p1)
                val p2 = stroke(shade(c1, 0.7f), a, w * 0.9f, Paint.Cap.BUTT)
                p2.pathEffect = DashPathEffect(floatArrayOf(size * 0.9f, size * 0.9f), size * 0.9f - ph * size * 2f)
                canvas.drawPath(path, p2)
                canvas.save()
                canvas.translate(-w * 0.16f, -w * 0.2f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.4f).toInt(), max(1f, w * 0.1f)))
                canvas.restore()
            }
            5 -> {
                for (i in 1 until fr.size) {
                    val hue = (fr[i].dist / (size * 8f) * 60f + ph * 60f) % 360f
                    canvas.drawLine(fr[i - 1].x, fr[i - 1].y, fr[i].x, fr[i].y,
                        stroke(Color.HSVToColor(a, floatArrayOf(hue, 0.8f, 0.95f)), a, w))
                }
                canvas.drawPath(path, stroke(Color.BLACK, (a * 0.18f).toInt(), w * 0.35f))
                canvas.save()
                canvas.translate(-w * 0.16f, -w * 0.2f)
                canvas.drawPath(path, stroke(Color.WHITE, (a * 0.55f).toInt(), max(1f, w * 0.12f)))
                canvas.restore()
            }
            6 -> {
                cyl(canvas, path, c1, w, a)
                val fl = if (live) 0.7f + 0.3f * sin(ph * 6f) else 0.85f
                val crack = stroke(c2, (a * fl).toInt(), w * 0.25f, Paint.Cap.ROUND)
                crack.pathEffect = DashPathEffect(floatArrayOf(size * 1.6f, size * 0.7f), 0f)
                canvas.drawPath(path, blurred(stroke(c2, (a * 0.5f * fl).toInt(), w * 0.55f), size * 0.5f))
                canvas.drawPath(path, crack)
            }
            7 -> {
                cyl(canvas, path, c1, w, a)
                canvas.drawPath(path, blurred(stroke(c2, (a * 0.35f).toInt(), w * 0.6f), size * 0.4f))
                for ((i, f) in fr.withIndex()) {
                    val tw = if (live) 0.4f + 0.6f * abs(sin(ph * 2f + i * 1.3f)) else 0.9f
                    canvas.drawCircle(f.x + (hr(i, 1) - 0.5f) * w * 0.7f, f.y + (hr(i, 2) - 0.5f) * w * 0.6f, size * 0.07f, fill(Color.WHITE, (a * tw).toInt()))
                }
            }
            else -> {
                cyl(canvas, path, c1, w, (a * 0.85f).toInt())
                for ((i, f) in fr.withIndex()) {
                    canvas.drawCircle(f.x + (hr(i, 1) - 0.5f) * w * 0.7f, f.y + (hr(i, 2) - 0.5f) * w * 0.6f, size * 0.05f, fill(Color.WHITE, (a * 0.8f).toInt()))
                }
                val g = stroke(Color.WHITE, (a * 0.85f).toInt(), w * 0.2f)
                g.pathEffect = DashPathEffect(floatArrayOf(size * 1.0f, size * 5f), -ph * size * 6f)
                canvas.drawPath(path, g)
            }
        }
    }

    // ---- فنرها
    private fun drawCoil(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        if (FreeDesignAnimMesh.draw(canvas, pts, FreeDesignAnimMesh.F_PRO_COIL, v, c1, c2, size, a, t, live)) return
        val strands = if (v == 2 || v == 5) 2 else 1
        val rad = size * (if (v == 1) 1.1f else if (v == 3) 0.75f else 0.9f)
        val pitch = size * (if (v == 1) 2.4f else if (v == 3) 1.2f else if (v == 4) 1.6f else 1.8f)
        val tubeW = size * (if (v == 1) 0.62f else if (v == 3) 0.3f else if (v == 4) 0.28f else if (v == 2) 0.34f else 0.4f)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.2f, 380))
        if (fr.size < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, tubeW, fill(c1, a))
            return
        }
        val twoPi = 2f * PI.toFloat()
        val ph = if (live) t * 3f else 0f
        if (v == 4) canvas.drawPath(FreeDesignPens.smoothPath(pts), blurred(stroke(c1, (a * 0.35f).toInt(), rad * 2.4f), size * 0.8f))
        val n = fr.size
        val px = Array(strands) { FloatArray(n) }
        val py = Array(strands) { FloatArray(n) }
        val pz = Array(strands) { FloatArray(n) }
        for (s in 0 until strands) {
            for ((i, f) in fr.withIndex()) {
                val phase = f.dist / pitch * twoPi + s * PI.toFloat() + ph
                val off = rad * sin(phase)
                px[s][i] = f.x - sin(f.ang) * off
                py[s][i] = f.y + cos(f.ang) * off
                pz[s][i] = cos(phase)
            }
        }
        if (v == 5) {
            var i = 0
            while (i < n) {
                canvas.drawLine(px[0][i], py[0][i], px[1][i], py[1][i], stroke(shade(c1, 0.8f), (a * 0.6f).toInt(), tubeW * 0.45f))
                i += 3
            }
        }
        val order = ArrayList<IntArray>()
        for (s in 0 until strands) for (i in 1 until n) order.add(intArrayOf(s, i))
        order.sortBy { pz[it[0]][it[1]] + pz[it[0]][it[1] - 1] }
        val alpha = if (v == 2) (a * 0.65f).toInt() else a
        for (o in order) {
            val s = o[0]
            val i = o[1]
            val z = (pz[s][i] + pz[s][i - 1]) / 2f
            val base = if (s == 0) c1 else c2
            val lit = 0.62f + 0.38f * (z + 1f) / 2f
            canvas.drawLine(px[s][i - 1], py[s][i - 1], px[s][i], py[s][i], stroke(shade(base, lit), alpha, tubeW * (0.8f + 0.3f * z)))
            if (z > 0.55f) {
                canvas.drawLine(px[s][i - 1] - tubeW * 0.15f, py[s][i - 1] - tubeW * 0.2f, px[s][i] - tubeW * 0.15f, py[s][i] - tubeW * 0.2f,
                    stroke(Color.WHITE, (alpha * 0.55f).toInt(), max(1f, tubeW * 0.2f)))
            }
        }
    }

    // ---- روبان‌ها
    private fun drawRibbon(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 0.28f, 320))
        if (fr.size < 2) {
            canvas.drawCircle(pts[0].x, pts[0].y, size * 0.5f, fill(c1, a))
            return
        }
        val twoPi = 2f * PI.toFloat()
        val ph = if (live) t * 2.2f else 0f
        val halfW = size * (if (v == 3) 1.0f else 0.9f)
        val twist = size * (if (v == 3) 4.5f else 3.2f)
        fun ex(f: FreeDesignPens3D.Fr, side: Float, w: Float): Float {
            val wave = if (v == 3) sin(f.dist / (size * 2.5f) + ph) * size * 0.5f else 0f
            return f.x - sin(f.ang) * (side * w + wave)
        }
        fun ey(f: FreeDesignPens3D.Fr, side: Float, w: Float): Float {
            val wave = if (v == 3) sin(f.dist / (size * 2.5f) + ph) * size * 0.5f else 0f
            return f.y + cos(f.ang) * (side * w + wave)
        }
        val quad = Path()
        for (i in 1 until fr.size) {
            val f0 = fr[i - 1]
            val f1 = fr[i]
            val p0 = f0.dist / twist * twoPi + ph
            val p1 = f1.dist / twist * twoPi + ph
            val w0 = halfW * cos(p0)
            val w1 = halfW * cos(p1)
            val mid = cos((p0 + p1) / 2f)
            val facing = if (mid >= 0f) c1 else c2
            val lit = 0.55f + 0.45f * abs(mid)
            var base = facing
            if (v == 1) base = hueShift(c1, (f1.dist / size * 8f + ph * 40f) % 360f)
            var col = shade(base, lit)
            if (v == 4 && i % 2 == 0) col = shade(col, 0.78f)
            quad.rewind()
            quad.moveTo(ex(f0, 1f, w0), ey(f0, 1f, w0))
            quad.lineTo(ex(f1, 1f, w1), ey(f1, 1f, w1))
            quad.lineTo(ex(f1, -1f, w1), ey(f1, -1f, w1))
            quad.lineTo(ex(f0, -1f, w0), ey(f0, -1f, w0))
            quad.close()
            canvas.drawPath(quad, fill(col, a))
            canvas.drawPath(quad, stroke(shade(base, 0.5f), (a * if (v == 2) 0.7f else 0.35f).toInt(), 1f, Paint.Cap.BUTT))
            if (v == 0 && abs(mid) < 0.25f) {
                canvas.drawLine(ex(f0, 1f, w0), ey(f0, 1f, w0), ex(f1, 1f, w1), ey(f1, 1f, w1), stroke(Color.WHITE, (a * 0.8f).toInt(), max(1f, size * 0.08f)))
            }
        }
    }

    // ---- گوی‌ها
    private fun sphereBall(canvas: Canvas, x: Float, y: Float, r: Float, c: Int, a: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            x - r * 0.35f, y - r * 0.4f, r * 1.5f,
            intArrayOf(shade(c, 1.25f, 0.6f), c, shade(c, 0.45f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        p.alpha = a.coerceIn(0, 255)
        canvas.drawCircle(x, y, r, p)
    }

    private fun drawOrb(canvas: Canvas, pts: List<StrokePoint>, v: Int, c1: Int, c2: Int, size: Float, a: Int, t: Float, live: Boolean) {
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, size * 1.25f, 120))
        val r = size * 0.62f
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val ph = if (live) t else 0f
            val x = f.x
            val y = f.y + (if (live) sin(ph * 2.2f + i * 0.8f) * size * 0.1f else 0f)
            canvas.drawOval(RectF(x - r * 0.9f, f.y + r * 1.0f, x + r * 0.9f, f.y + r * 1.3f), fill(Color.BLACK, (a * 0.2f).toInt()))
            val circle = Path()
            circle.addCircle(x, y, r, Path.Direction.CW)
            when (v) {
                0 -> {
                    sphereBall(canvas, x, y, r, c1, (a * 0.7f).toInt())
                    for (k in 0 until 3) {
                        val ang = ph * 2f + i * 2f + k * twoPi / 3f
                        glow(canvas, x + cos(ang) * r * 0.5f, y + sin(ang) * r * 0.35f, r * 0.3f, c2, a)
                    }
                    canvas.drawCircle(x, y, r, stroke(Color.WHITE, (a * 0.5f).toInt(), max(1f, r * 0.07f)))
                }
                1 -> {
                    sphereBall(canvas, x, y, r, c1, a)
                    canvas.save()
                    canvas.clipPath(circle)
                    val hy = y + r * 0.08f + (if (live) sin(ph * 1.5f + i) * r * 0.05f else 0f)
                    canvas.drawRect(x - r, y - r, x + r, hy, fill(c2, (a * 0.55f).toInt()))
                    canvas.drawRect(x - r, hy, x + r, y + r, fill(shade(c1, 0.35f), (a * 0.5f).toInt()))
                    canvas.drawLine(x - r, hy, x + r, hy, stroke(Color.WHITE, (a * 0.7f).toInt(), max(1f, r * 0.05f)))
                    canvas.restore()
                }
                2 -> {
                    sphereBall(canvas, x, y, r, c1, a)
                    canvas.save()
                    canvas.clipPath(circle)
                    for (k in 0 until 3) {
                        val ang = ph * 1.4f + i + k * twoPi / 3f
                        canvas.save()
                        canvas.rotate(Math.toDegrees(ang.toDouble()).toFloat(), x, y)
                        canvas.drawOval(RectF(x - r * 0.9f, y - r * 0.2f, x + r * 0.9f, y + r * 0.2f), fill(c2, (a * 0.8f).toInt()))
                        canvas.restore()
                    }
                    canvas.restore()
                    sphereBall(canvas, x, y, r, Color.WHITE, (a * 0.22f).toInt())
                }
                3 -> {
                    val fl = if (live) 0.7f + 0.3f * sin(ph * 5f + i * 2f) else 0.85f
                    glow(canvas, x, y, r * 1.9f, c2, (a * 0.45f * fl).toInt())
                    sphereBall(canvas, x, y, r, c1, a)
                    canvas.save()
                    canvas.clipPath(circle)
                    for (k in 0 until 4) {
                        val ang = k * 1.6f + ph * 0.5f + i
                        canvas.drawLine(x + cos(ang) * r * 0.1f, y + sin(ang) * r * 0.1f, x + cos(ang + 0.5f) * r, y + sin(ang + 0.5f) * r,
                            stroke(c2, (a * fl).toInt(), max(1.5f, r * 0.12f)))
                    }
                    canvas.restore()
                }
                else -> {
                    sphereBall(canvas, x, y, r, c1, a)
                    canvas.save()
                    canvas.clipPath(circle)
                    val gl = stroke(shade(c1, 0.4f), (a * 0.7f).toInt(), max(1f, r * 0.04f))
                    for (k in -2..2) canvas.drawLine(x - r, y + k * r * 0.33f, x + r, y + k * r * 0.33f, gl)
                    val shift = if (live) ph * r * 0.6f else 0f
                    for (k in -3..3) {
                        val lx = x + ((k * r * 0.33f + shift + r * 3f) % (r * 2.0f)) - r
                        canvas.drawLine(lx, y - r, lx, y + r, gl)
                    }
                    for (k in 0 until 6) {
                        val tw = if (live) abs(sin(ph * 3f + hr(i, k) * 6.28f)) else hr(i, k)
                        if (tw > 0.7f) glow(canvas, x + (hr(i, k + 10) - 0.5f) * r * 1.6f, y + (hr(i, k + 20) - 0.5f) * r * 1.6f, r * 0.28f, c2, a)
                    }
                    canvas.restore()
                }
            }
            canvas.drawOval(RectF(x - r * 0.55f, y - r * 0.75f, x - r * 0.05f, y - r * 0.4f), fill(Color.WHITE, (a * 0.6f).toInt()))
        }
    }
}
