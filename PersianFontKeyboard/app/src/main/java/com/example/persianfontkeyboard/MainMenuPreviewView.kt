package com.example.persianfontkeyboard

import android.content.Context
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Canvas
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/**
 * پیش‌نمایش یک ردیف از منوی اصلی با تنظیمات [MainMenuConfig]؛ دقیقاً با همان کدی که ردیف‌های
 * واقعی منو را می‌سازد ([MainMenuStyler.styleText] و قلم زیر آیتم) استایل می‌شود تا کاربر قبل از
 * «اعمال» همان چیزی را ببیند که در منو خواهد دید.
 */
class MainMenuPreviewView(context: Context, sample: String = "نمونهٔ آیتم منو اصلی") : FrameLayout(context) {

    private val label = TextView(context)
    private var cfg: MainMenuConfig? = null
    private var startMs = 0L
    private var fxAnim: Animator? = null
    private var fxCancelled = false
    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            invalidate()
            postDelayed(this, 50L)
        }
    }

    init {
        setWillNotDraw(false)
        label.apply {
            text = sample
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            setSingleLine(true)
            setTextColor(WelcomeUi.text(context))
        }
        addView(label, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setConfig(null)
    }

    fun setConfig(c: MainMenuConfig?) {
        cfg = c
        MainMenuStyler.styleText(context, label, c, 0)
        val extra = WelcomeUi.dp(context, c?.itemPaddingDp ?: 0)
        label.setPadding(
            WelcomeUi.dp(context, 8), WelcomeUi.dp(context, 10) + extra,
            WelcomeUi.dp(context, 8), WelcomeUi.dp(context, 14) + extra
        )
        restartMotion()
        invalidate()
    }

    private fun speed(): Long = (cfg?.speedPercent ?: 100).toLong()

    /** اگر جلوه متحرک باشد، پیش‌نمایش هم زنده اجرا می‌شود. */
    private fun restartMotion() {
        stopMotion()
        val c = cfg ?: return
        if (!isAttachedToWindow || !MainMenuEffects.isAnimated(c.effectId)) return
        startMs = SystemClock.uptimeMillis()
        if (c.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) {
            ticking = true
            post(tick)
        } else {
            val fx = MainMenuEffects.subtitleOf(c.effectId) ?: return
            fxCancelled = false
            val title = label.text.toString()
            fun launch() {
                if (fxCancelled || !isAttachedToWindow) return
                label.text = title
                WelcomeIconEffects.reset(label, 1f)
                val a = WelcomeTextEffects.build(label, fx)
                a.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (!fxCancelled) postDelayed({ launch() }, 900L)
                    }
                })
                fxAnim = a
                a.start()
            }
            launch()
        }
    }

    private fun stopMotion() {
        ticking = false
        removeCallbacks(tick)
        fxCancelled = true
        fxAnim?.cancel()
        fxAnim = null
        if (cfg != null || label.text.isNotEmpty()) {
            WelcomeIconEffects.reset(label, 1f)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartMotion()
    }

    override fun onDetachedFromWindow() {
        stopMotion()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = cfg ?: return
        if (!c.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) return
        val pen = MainMenuEffects.penOf(context, c.effectId) ?: return
        val d = resources.displayMetrics.density
        val live = ticking && pen.id.startsWith("anim_")
        if (live) FreeDesignPens.animClockMs = (SystemClock.uptimeMillis() - startMs) * speed() / 100L
        try {
            MainMenuEffects.drawPenUnderline(
                canvas, pen, MainMenuStyler.accentColor(context, c, 0),
                14f * d, width - 14f * d, height - 5f * d, 2.6f * d, 7
            )
        } finally {
            if (live) FreeDesignPens.animClockMs = -1L
        }
    }
}
