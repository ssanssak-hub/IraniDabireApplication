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
 *  - ثابت: شناسه‌های tr3_*          → [isStatic3D]
 *  - متحرک: شناسه‌های anim_3d_tr3_* → [isAnimated3D]
 *
 * پیشوند anim_3d_ همان قرارداد قلم‌های سه‌بعدیِ متحرک است و تب «سه‌بعدی متحرک» با آن تشخیص می‌دهد.
 * فایل‌های [FreeDesignPensTrend] و [FreeDesignPensTrend2] شناسهٔ داخلیِ این قلم‌ها را anim_tr3_* نگه می‌دارند؛
 * این شیء شناسه را در کاتالوگ به anim_3d_tr3_* تبدیل می‌کند ([catalog]) و هنگام رسم دوباره به شناسهٔ داخلی
 * برمی‌گرداند ([internalId])، پس نیازی به دست زدن به آن دو فایل بزرگ نیست.
 *
 * رسم واقعی همیشه از [FreeDesignPensNature2D] (نوع حامل) می‌گذرد؛ این شیء برای جاهایی است که
 * مستقیم از قلم‌های سه‌بعدی ثابت یا پیش‌نمایش سه‌بعدی می‌پرسند.
 *
 * قلم‌های سه‌بعدیِ ثابتِ «سطوح تاریخی» ([FreeDesignPensAncientPlus]، شناسه 3d_anc_*) هم از همین راه به تب
 * سه‌بعدی ثابت می‌آیند و رسم و پیش‌نمایششان به آنجا فرستاده می‌شود.
 */
object FreeDesignPensTrendDock {

    private const val ANIM3_INTERNAL = "anim_tr3_"
    private const val ANIM3_PUBLIC = "anim_3d_tr3_"

    /** شناسهٔ کاتالوگ (anim_3d_tr3_*) را به شناسهٔ داخلی فایل‌های ترند (anim_tr3_*) برمی‌گرداند؛ بقیه دست‌نخورده می‌مانند. */
    fun internalId(id: String): String =
        if (id.startsWith(ANIM3_PUBLIC)) ANIM3_INTERNAL + id.substring(ANIM3_PUBLIC.length) else id

    private fun publicId(id: String): String =
        if (id.startsWith(ANIM3_INTERNAL)) ANIM3_PUBLIC + id.substring(ANIM3_INTERNAL.length) else id

    /** همهٔ ۸۰ قلم ترند برای کاتالوگ؛ شناسهٔ سه‌بعدی‌های متحرک به anim_3d_tr3_* تغییر کرده است. */
    val catalog: List<DesignPen> by lazy {
        (FreeDesignPensTrend.pens + FreeDesignPensTrend2.pens).map {
            val pid = publicId(it.id)
            if (pid == it.id) it else it.copy(id = pid)
        }
    }

    private fun known(id: String): Boolean {
        val i = internalId(id)
        return FreeDesignPensTrend.has(i) || FreeDesignPensTrend2.has(i)
    }

    /** آیا این شناسه از قلم‌های ترند است (دوبعدی یا سه‌بعدی، ثابت یا متحرک)؟ */
    fun owns(id: String): Boolean = known(id)

    fun isStatic3D(id: String): Boolean =
        (id.startsWith("tr3_") && known(id)) || FreeDesignPensAncientPlus.isStatic3D(id)

    fun isAnimated3D(id: String): Boolean = id.startsWith(ANIM3_PUBLIC) && known(id)

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        if (FreeDesignPensAncientPlus.owns(pen.id)) {
            FreeDesignPensAncientPlus.draw(canvas, pts, pen, color, size, alpha)
            return
        }
        val iid = internalId(pen.id)
        val p = if (iid == pen.id) pen else pen.copy(id = iid)
        if (FreeDesignPensTrend.has(iid)) {
            FreeDesignPensTrend.draw(canvas, pts, p, color, size, alpha)
        } else if (FreeDesignPensTrend2.has(iid)) {
            FreeDesignPensTrend2.draw(canvas, pts, p, color, size, alpha)
        }
    }

    /** پیش‌نمایش ثابت یا متحرک: همان رسم واقعی روی یک مسیر موج‌دار کوتاه (ساعت انیمیشن از خود رسم می‌آید). */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, colorOverride: Int?) {
        if (FreeDesignPensAncientPlus.owns(pen.id)) {
            FreeDesignPensAncientPlus.renderPreview(canvas, pen, w, h, colorOverride)
            return
        }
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
