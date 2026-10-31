package com.example.persianfontkeyboard.handwriting

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.view.View
import android.view.animation.LinearInterpolator
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager

/**
 * نمایش «شکل برداری» دست‌خط. عکس نیست: مسیر ضربه‌ها در هر اندازه‌ای دوباره کشیده می‌شود،
 * رنگ آن از تم برنامه می‌آید (یا رنگ اصلیِ قلم) و می‌تواند مثل نوشتن زنده «پخش» شود.
 */
class HandwritingView(context: Context) : View(context) {

    private var shape: HandwritingShape? = null
    private var paths: List<Path> = emptyList()
    private var lengths: FloatArray = FloatArray(0)
    private var totalLength = 0f

    /** ۰..۱؛ مقدار کمتر از ۱ یعنی نوشتن هنوز تمام نشده. */
    private var progress = 1f
    private var animator: ValueAnimator? = null

    /** رنگ جوهر؛ پیش‌فرض رنگ متن تم برنامه. */
    var inkColor: Int = ThemeManager.themeColor(context, R.attr.appText)
        set(value) {
            field = value
            invalidate()
        }

    /** اگر true باشد رنگ اصلی هر ضربه (همان‌که در طراحی آزاد انتخاب شده) استفاده می‌شود. */
    var useOriginalColors: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    /** متن راهنما وقتی هنوز دست‌خطی نیست. */
    var placeholder: String = ""
        set(value) {
            field = value
            invalidate()
        }

    private val dp = resources.displayMetrics.density

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14f * resources.displayMetrics.scaledDensity
        color = ThemeManager.themeColor(context, R.attr.appSecondaryText)
    }

    private val partial = Path()

    fun getShape(): HandwritingShape? = shape

    fun setShape(s: HandwritingShape?) {
        stop()
        shape = if (s == null || s.isEmpty) null else s
        rebuild()
        progress = 1f
        invalidate()
    }

    fun hasShape(): Boolean = shape != null

    private fun rebuild() {
        val s = shape
        if (s == null) {
            paths = emptyList()
            lengths = FloatArray(0)
            totalLength = 0f
            return
        }
        val list = ArrayList<Path>(s.strokes.size)
        val lens = FloatArray(s.strokes.size)
        var total = 0f
        for ((i, st) in s.strokes.withIndex()) {
            val p = smoothPath(st.pts)
            list.add(p)
            lens[i] = PathMeasure(p, false).length
            total += lens[i]
        }
        paths = list
        lengths = lens
        totalLength = total
    }

    /** مسیر نرم: خط‌های میان نقطه‌ها با منحنی درجه‌دو هموار می‌شود. */
    private fun smoothPath(p: FloatArray): Path {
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

    /** دست‌خط را از اول مثل نوشتن زنده می‌کشد. */
    fun play(durationMs: Long = 1600L) {
        if (shape == null) return
        stop()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = durationMs.coerceIn(500L, 6000L)
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
        animator = a
        progress = 0f
        a.start()
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stop()
        progress = 1f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = shape
        if (s == null) {
            if (placeholder.isNotEmpty()) {
                canvas.drawText(placeholder, width / 2f, height / 2f + hintPaint.textSize / 3f, hintPaint)
            }
            return
        }
        val pad = 14f * dp
        val availW = (width - 2 * pad).coerceAtLeast(1f)
        val availH = (height - 2 * pad).coerceAtLeast(1f)
        val scale = minOf(availW / s.w, availH / s.h)
        val dx = (width - s.w * scale) / 2f
        val dy = (height - s.h * scale) / 2f

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)

        var remaining = if (progress >= 1f) Float.MAX_VALUE else totalLength * progress
        for (i in paths.indices) {
            val st = s.strokes[i]
            inkPaint.strokeWidth = st.width
            inkPaint.color = if (useOriginalColors) st.color else inkColor
            if (remaining >= lengths[i]) {
                canvas.drawPath(paths[i], inkPaint)
                remaining -= lengths[i]
            } else {
                if (remaining > 0f) {
                    partial.reset()
                    val pm = PathMeasure(paths[i], false)
                    pm.getSegment(0f, remaining, partial, true)
                    canvas.drawPath(partial, inkPaint)
                }
                break
            }
        }
        canvas.restore()
    }
}
