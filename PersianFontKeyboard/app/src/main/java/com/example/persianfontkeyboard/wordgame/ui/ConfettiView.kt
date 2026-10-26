package com.example.persianfontkeyboard.wordgame.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import java.util.Random

/** لایهٔ کاغذرنگی برای جشن حل‌شدن مرحله؛ لمس را مصرف نمی‌کند و پس از پایان انیمیشن خالی می‌شود. */
class ConfettiView(context: Context) : View(context) {

    private class Piece(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var rot: Float, val vr: Float, val w: Float, val h: Float, val color: Int
    )

    private val pieces = ArrayList<Piece>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random()
    private var anim: ValueAnimator? = null
    private var lastNs = 0L
    private var life = 0f

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    fun burst(colors: IntArray, count: Int = 80) {
        if (colors.isEmpty()) return
        if (width == 0 || height == 0) {
            post { burst(colors, count) }
            return
        }
        pieces.clear()
        val cx = width / 2f
        val cy = height * 0.28f
        repeat(count) {
            val ang = rnd.nextFloat() * (Math.PI * 2).toFloat()
            val speed = dp(180f) + rnd.nextFloat() * dp(520f)
            pieces.add(
                Piece(
                    x = cx, y = cy,
                    vx = Math.cos(ang.toDouble()).toFloat() * speed,
                    vy = Math.sin(ang.toDouble()).toFloat() * speed - dp(260f),
                    rot = rnd.nextFloat() * 360f,
                    vr = (rnd.nextFloat() - 0.5f) * 720f,
                    w = dp(5f) + rnd.nextFloat() * dp(5f),
                    h = dp(8f) + rnd.nextFloat() * dp(7f),
                    color = colors[rnd.nextInt(colors.size)]
                )
            )
        }
        anim?.cancel()
        lastNs = System.nanoTime()
        life = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1900L
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.nanoTime()
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = now
                life = it.animatedValue as Float
                step(dt)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    pieces.clear()
                    invalidate()
                }
            })
            start()
        }
    }

    private fun step(dt: Float) {
        val g = dp(900f)
        for (p in pieces) {
            p.vy += g * dt
            p.vx *= (1f - 0.9f * dt)
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.rot += p.vr * dt
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (pieces.isEmpty()) return
        val fade = if (life > 0.7f) ((1f - life) / 0.3f).coerceIn(0f, 1f) else 1f
        for (p in pieces) {
            paint.color = p.color
            paint.alpha = (255 * fade).toInt()
            canvas.save()
            canvas.rotate(p.rot, p.x, p.y)
            canvas.drawRect(p.x - p.w / 2, p.y - p.h / 2, p.x + p.w / 2, p.y + p.h / 2, paint)
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }
}
