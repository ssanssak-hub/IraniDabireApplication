package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.sin

/**
 * پل میان قلم‌های سه‌بعدیِ ترند ([FreeDesignPensTrend] و [FreeDesignPensTrend2]) و جاهایی از برنامه که
 * «قلم سه‌بعدی ثابت / متحرک» را از روی [FreeDesignPens3DStatic.has] یا پیشوند شناسه تشخیص می‌دهند
 * (تب‌های قلم، پیش‌نمایش نوار قلم و چرخش لمسی).
 *
 *  - ثابت: شناسه‌های tr3_*       → [isStatic3D]
 *  - متحرک: شناسه‌های anim_3d_tr3_* → [isAnimated3D]  (پیشوند anim_3d_ همان قرارداد قلم‌های سه‌بعدی متحرک است)
 *
 * رسم واقعی همیشه از [FreeDesignPensNature2D] (نوع حامل) می‌گذرد؛ این شیء فقط برای جاهایی است که
 * مستقیم از قلم‌های سه‌بعدی ثابت یا پیش‌نمایش سه‌بعدی می‌پرسند.
 */
object FreeDesignPensTrendDock {

    private fun known(id: String): Boolean = FreeDesignPensTrend.has(id) || FreeDesignPensTrend2.has(id)

    fun isStatic3D(id: String): Boolean = id.startsWith("tr3_") && known(id)

    fun isAnimated3D(id: String): Boolean = id.startsWith("anim_3d_tr3_") && known(id)

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        if (FreeDesignPensTrend.has(pen.id)) {
            FreeDesignPensTrend.draw(canvas, pts, pen, color, size, alpha)
        } else if (FreeDesignPensTrend2.has(pen.id)) {
            FreeDesignPensTrend2.draw(canvas, pts, pen, color, size, alpha)
        }
    }

    /** پیش‌نمایش ثابت یا متحرک: همان رسم واقعی روی یک مسیر موج‌دار کوتاه (ساعت انیمیشن از خود رسم می‌آید). */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, colorOverride: Int?) {
        if (!known(pen.id)) return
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
