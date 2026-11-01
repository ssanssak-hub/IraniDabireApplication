package com.example.persianfontkeyboard.handwriting

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.min

/**
 * کشیدن «شکل برداری» دست‌خط روی هر Canvas (کارت تصویری، PDF، پیش‌نمایش…).
 * دست‌خط عکس نیست؛ مسیر ضربه‌های اسکن‌شدهٔ کاربر است و در هر اندازه‌ای تیز کشیده می‌شود.
 */
object HandwritingRender {

    /** مسیر نرم یک ضربه (همان روش [HandwritingView]). */
    fun smoothPath(p: FloatArray): Path {
        val path = Path()
        val n = p.size / 2
        if (n == 0) return path
        path.moveTo(p[0], p[1])
        if (n == 1) {
            path.lineTo(p[0] + 0.6f, p[1])
            return path
        }
        if (n == 2) {
            path.lineTo(p[2], p[3])
            return path
        }
        for (i in 1 until n - 1) {
            val mx = (p[i * 2] + p[(i + 1) * 2]) / 2f
            val my = (p[i * 2 + 1] + p[(i + 1) * 2 + 1]) / 2f
            path.quadTo(p[i * 2], p[i * 2 + 1], mx, my)
        }
        path.lineTo(p[(n - 1) * 2], p[(n - 1) * 2 + 1])
        return path
    }

    /**
     * دست‌خط را وسط [box] و با حفظ نسبت می‌کشد.
     * [inkColor] اگر null باشد رنگ اصلی هر ضربه استفاده می‌شود.
     */
    fun draw(canvas: Canvas, shape: HandwritingShape, box: RectF, inkColor: Int?) {
        if (shape.isEmpty || box.width() <= 0f || box.height() <= 0f) return
        val scale = min(box.width() / shape.w, box.height() / shape.h)
        val dx = box.left + (box.width() - shape.w * scale) / 2f
        val dy = box.top + (box.height() - shape.h * scale) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        for (st in shape.strokes) {
            paint.strokeWidth = st.width
            paint.color = inkColor ?: st.color
            canvas.drawPath(smoothPath(st.pts), paint)
        }
        canvas.restore()
    }

    /** ارتفاعی که دست‌خط در عرض [width] لازم دارد (با سقف [maxH])؛ برای چیدمان کارت. */
    fun heightFor(shape: HandwritingShape, width: Float, maxH: Float): Float {
        if (shape.isEmpty) return 0f
        return min(maxH, width * shape.h / shape.w).coerceAtLeast(maxH * 0.25f)
    }
}
