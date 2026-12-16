package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * افزوده‌های قلم‌های «سطوح تاریخی» ([FreeDesignPensAncient]):
 *
 *  1) «قلم نی هوشمند» (reed_nib_tilt): زاویهٔ نوک تخت از جهت قلم نوری ([FreeDesignStylus.orientationAt]) می‌آید و با شیب
 *     پهن‌تر می‌شود. بدون قلم نوری (یا برای طرحِ بازشده از فایل که داده‌ای از شیب ندارد) نوک ۴۵° است.
 *  2) نسخهٔ سه‌بعدی ثابت (3d_anc_*) و سه‌بعدی متحرک (anim_3d_anc_*) هر قلم تاریخی: همان قلم، لایه‌لایه روی هم
 *     (بیرون‌زدگی) با جداره‌های تیره‌تر. با ابزار چرخش لمسی می‌چرخند و در تب‌های «سه‌بعدی ثابت» و «سه‌بعدی متحرک» می‌آیند.
 *     ثابت‌ها از راه [FreeDesignPensTrendDock.isStatic3D] به تب سه‌بعدی ثابت وصل‌اند؛ متحرک‌ها با پیشوند anim_3d_.
 *
 * مثل بقیهٔ قلم‌های این دسته، نوع حامل [PenKind.WIND_LEAVES] است و [FreeDesignPensNature2D.draw] بر اساس شناسه به اینجا می‌فرستد.
 */
object FreeDesignPensAncientPlus {

    private const val STATIC3D = "3d_anc_"
    private const val ANIM3D = "anim_3d_anc_"
    private const val TILT_NIB = "reed_nib_tilt"
    private val CARRIER = PenKind.WIND_LEAVES

    val pens: List<DesignPen> by lazy { build() }

    private fun build(): List<DesignPen> {
        val out = ArrayList<DesignPen>()
        out.add(
            DesignPen(
                TILT_NIB,
                AppLang.t("قلم نی هوشمند (نوک از قلم نوری)", "Smart reed (nib follows stylus)"),
                CARRIER, 0xFF263238.toInt()
            )
        )
        for (b in FreeDesignPensAncient.pens) {
            val core = b.id.removePrefix("anim_")
            val faTitle = b.title.removePrefix("متحرک: ").removePrefix("Animated: ")
            if (!b.id.startsWith("anim_")) {
                out.add(DesignPen(STATIC3D + core, AppLang.t("سه‌بعدی: $faTitle", "3D: $faTitle"), CARRIER, b.preview))
            }
            out.add(DesignPen(ANIM3D + core, AppLang.t("سه‌بعدی متحرک: $faTitle", "Animated 3D: $faTitle"), CARRIER, b.preview))
        }
        return out
    }

    private fun baseFor(core: String): DesignPen? =
        FreeDesignPensAncient.pens.firstOrNull { it.id == core }
            ?: FreeDesignPensAncient.pens.firstOrNull { it.id == "anim_$core" }

    private fun coreOf(id: String): String? = when {
        id.startsWith(STATIC3D) -> id.substring(STATIC3D.length)
        id.startsWith(ANIM3D) -> id.substring(ANIM3D.length)
        else -> null
    }

    fun owns(id: String): Boolean {
        if (id == TILT_NIB) return true
        val core = coreOf(id) ?: return false
        return baseFor(core) != null
    }

    /** قلم‌های سه‌بعدیِ ثابتِ این فایل (برای تب «سه‌بعدی ثابت»). */
    fun isStatic3D(id: String): Boolean = id.startsWith(STATIC3D) && owns(id)

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        if (pts.isEmpty()) return
        if (pen.id == TILT_NIB) {
            tiltNib(canvas, pts, color, size, alpha)
            return
        }
        val core = coreOf(pen.id) ?: return
        val base = baseFor(core) ?: return
        val animated = pen.id.startsWith(ANIM3D)
        try {
            extrude(canvas, pts, base, color, size, alpha, animated)
        } catch (e: Exception) {
            // این ضربه نادیده گرفته می‌شود
        }
    }

    private fun darken(c: Int, k: Float): Int {
        val f = k.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(c) * f).toInt().coerceIn(0, 255),
            (Color.green(c) * f).toInt().coerceIn(0, 255),
            (Color.blue(c) * f).toInt().coerceIn(0, 255)
        )
    }

    /**
     * بیرون‌زدگی: همان قلم چند بار با جابه‌جایی کوچک و رنگ تیره‌تر کشیده می‌شود و در پایان خودِ قلم روی همه.
     * قلم‌های ثابت (3d_) خودشان با چرخش کاربر ([Mini3D.userRot]) به صفحه افکنده می‌شوند؛ برای متحرک‌ها (anim_3d_)
     * بوم این کار را پیش از رسم کرده است.
     */
    private fun extrude(
        canvas: Canvas, rawPts: List<StrokePoint>, base: DesignPen,
        color: Int, size: Float, alpha: Int, animated: Boolean
    ) {
        val ur = Mini3D.userRot.get()
        val hasRot = ur != null && ur.size >= 9
        var src = rawPts
        if (!animated && hasRot) {
            val c = Mini3D.rotCenter.get() ?: FreeDesign3DRotate.centerOf(rawPts)
            src = FreeDesign3DRotate.projectPoints(rawPts, ur!!, c[0], c[1])
        }
        val sz = size.coerceAtLeast(2f)
        val live = FreeDesignPens.isLive()
        val t = if (animated) (if (live) FreeDesignPens.animSeconds() else 1.2f) else 0f

        var dx: Float
        var dy: Float
        if (animated) {
            val ang = 0.9f + 0.5f * sin(t * 0.9f)
            dx = cos(ang)
            dy = sin(ang)
        } else {
            dx = 0.55f
            dy = 0.83f
        }
        if (hasRot) {
            dx += ur!![2] * 1.2f
            dy -= ur[5] * 1.2f
        }
        val len = hypot(dx, dy)
        if (len > 1.6f) {
            dx = dx / len * 1.6f
            dy = dy / len * 1.6f
        }
        val depth = sz * 0.45f * (if (animated) 0.85f + 0.25f * sin(t * 1.6f) else 1f)
        val n = src.size
        var layers = if (n > 300) 2 else if (n > 120) 3 else 5
        if (live) layers = min(layers, 3)

        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (p in src) {
            if (p.x < x0) x0 = p.x
            if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y
            if (p.y > y1) y1 = p.y
        }
        val pad = sz * 6f + depth * 2f + 16f
        val lp = Paint()
        lp.alpha = alpha.coerceIn(0, 255)
        val saved = (if (lp.alpha >= 255) canvas.save() else canvas.saveLayer(x0 - pad, y0 - pad, x1 + pad, y1 + pad, lp))
        try {
            for (k in layers downTo 1) {
                val f = k / layers.toFloat()
                canvas.save()
                canvas.translate(dx * depth * f, dy * depth * f)
                FreeDesignPensAncient.draw(canvas, src, base, darken(color, 0.38f + 0.3f * (1f - f)), sz, 255)
                canvas.restore()
            }
            FreeDesignPensAncient.draw(canvas, src, base, color, sz, 255)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    /**
     * قلم نی هوشمند: هر نقطه یک پاره‌خط نوک است. زاویهٔ نوک عمود بر جهت قلم نوری روی صفحه است (قلمِ خوابیده مثل نوک تخت
     * روی کاغذ)، طول نوک با فشار و شیب بیشتر می‌شود. بدون داده از قلم نوری نوک ثابت ۴۵° است.
     */
    private fun tiltNib(canvas: Canvas, pts: List<StrokePoint>, color: Int, size: Float, alpha: Int) {
        val sz = size.coerceAtLeast(2f)
        val n = pts.size
        val ux = FloatArray(n)
        val uy = FloatArray(n)
        val hh = FloatArray(n)
        val fallback = (-45.0 * PI / 180.0).toFloat()
        for (i in 0 until n) {
            val o = if (!pts[i].orient.isNaN()) pts[i].orient else FreeDesignStylus.orientationAt(pts[i].t)
            val tilt = if (pts[i].tilt >= 0f) pts[i].tilt else FreeDesignStylus.tiltAt(pts[i].t)
            val phi = if (o.isNaN()) fallback else o + (PI / 2.0).toFloat()
            ux[i] = cos(phi)
            uy[i] = sin(phi)
            val tiltN = if (tilt < 0f) 0f else (tilt / (PI / 2.0).toFloat()).coerceIn(0f, 1f)
            val pr = 0.35f + 0.85f * pts[i].pressure.coerceIn(0f, 1f)
            hh[i] = sz * 0.9f * pr * (1f + 0.8f * tiltN)
        }
        val fill = FreeDesignPens.fillPaint(color or (0xFF shl 24), 255)
        val hair = FreeDesignPens.strokePaint(color or (0xFF shl 24), 255, max(sz * 0.16f, 1.2f), Paint.Cap.ROUND)

        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (p in pts) {
            if (p.x < x0) x0 = p.x
            if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y
            if (p.y > y1) y1 = p.y
        }
        val pad = sz * 4f + 12f
        val lp = Paint()
        lp.alpha = alpha.coerceIn(0, 255)
        val saved = (if (lp.alpha >= 255) canvas.save() else canvas.saveLayer(x0 - pad, y0 - pad, x1 + pad, y1 + pad, lp))
        try {
            if (n == 1) {
                canvas.drawLine(pts[0].x - ux[0] * hh[0], pts[0].y - uy[0] * hh[0], pts[0].x + ux[0] * hh[0], pts[0].y + uy[0] * hh[0], hair)
            }
            val path = Path()
            for (i in 1 until n) {
                val ax = pts[i - 1].x
                val ay = pts[i - 1].y
                val bx = pts[i].x
                val by = pts[i].y
                path.reset()
                path.moveTo(ax - ux[i - 1] * hh[i - 1], ay - uy[i - 1] * hh[i - 1])
                path.lineTo(ax + ux[i - 1] * hh[i - 1], ay + uy[i - 1] * hh[i - 1])
                path.lineTo(bx + ux[i] * hh[i], by + uy[i] * hh[i])
                path.lineTo(bx - ux[i] * hh[i], by - uy[i] * hh[i])
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawLine(ax, ay, bx, by, hair)
            }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    /** پیش‌نمایش نوار قلم (مثل [FreeDesignPensTrendDock.renderPreview]). */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, colorOverride: Int?) {
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.56f + sin(u * PI.toFloat() * 1.6f) * h * 0.1f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        draw(canvas, pts, pen, colorOverride ?: pen.preview, h * 0.19f, 255)
        canvas.restore()
    }
}
