package com.example.persianfontkeyboard.onboarding

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import java.lang.ref.WeakReference

/**
 * حلقه‌های تپنده دور دکمه‌ای که کارت توضیحش می‌دهد. روی لایهٔ overlay صفحه کشیده می‌شود، پس
 * لمس را نمی‌گیرد و چیدمان را تغییر نمی‌دهد. جای دکمه در هر قاب خوانده می‌شود (اسکرول نوار دکمه‌ها).
 */
internal class TourSpotlight(target: View, private val root: View, private val color: Int) : Drawable() {

    private val target = WeakReference(target)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val d = root.resources.displayMetrics.density
    private var phase = 0f

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidateSelf() }
    }

    fun start() {
        setBounds(0, 0, root.width, root.height)
        root.overlay.add(this)
        anim.start()
    }

    fun stop() {
        anim.cancel()
        root.overlay.remove(this)
    }

    override fun draw(canvas: Canvas) {
        val t = target.get() ?: return
        if (!t.isShown) return
        val at = IntArray(2).also { t.getLocationInWindow(it) }
        val origin = IntArray(2).also { root.getLocationInWindow(it) }
        val x = (at[0] - origin[0]).toFloat()
        val y = (at[1] - origin[1]).toFloat()
        paint.color = color
        paint.style = Paint.Style.FILL
        paint.alpha = 40
        rect.set(x, y, x + t.width, y + t.height)
        canvas.drawRoundRect(rect, 12 * d, 12 * d, paint)
        paint.style = Paint.Style.STROKE
        // حلقهٔ ثابت + دو موج که بیرون می‌روند و محو می‌شوند
        paint.strokeWidth = 2.5f * d
        paint.alpha = 255
        canvas.drawRoundRect(rect, 12 * d, 12 * d, paint)
        for (k in 0..1) {
            val p = (phase + k * 0.5f) % 1f
            val grow = p * 14 * d
            rect.set(x - grow, y - grow, x + t.width + grow, y + t.height + grow)
            paint.alpha = ((1f - p) * 200).toInt()
            canvas.drawRoundRect(rect, 12 * d + grow, 12 * d + grow, paint)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
