package com.example.persianfontkeyboard.onboarding

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * نماهای گرافیکی «تور آموزشی اولیه» (همه با Canvas؛ بدون کتابخانه و تصویر):
 *  - [AuroraFrame]: قاب کارت با ستارهٔ دنباله‌دارِ چرخان دور حاشیه و درخششِ عبوری.
 *  - [SparkleView]: ذره‌های ریز درخشان که آرام بالا می‌روند.
 *  - [BadgeView]: نشان گرد گرادیانی با هالهٔ ضربان‌دار و حلقهٔ چرخان.
 *  - [GlowBarView]: نوار شمارش معکوس با نوک درخشان.
 *  - [FadeSpan]: ظاهر شدن کلمه‌به‌کلمهٔ متن.
 */

internal fun lighten(color: Int, ratio: Float): Int = ColorUtils.blendARGB(color, Color.WHITE, ratio)

internal class AuroraFrame(
    ctx: Context,
    private val accent: Int,
    private val radiusPx: Float,
    private val animated: Boolean
) : FrameLayout(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = ColorUtils.setAlphaComponent(accent, 0x55)
    }
    private val cometPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val m = Matrix()
    private var sweep: SweepGradient? = null
    private var shimmerShader: LinearGradient? = null
    private var angle = 0f
    private var shimmerPos = -1f
    private var loop: ValueAnimator? = null
    private var shimmerAnim: ValueAnimator? = null

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val a = ColorUtils.setAlphaComponent(accent, 0xE6)
        sweep = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(a, lighten(accent, 0.55f), Color.TRANSPARENT, Color.TRANSPARENT, a),
            floatArrayOf(0f, 0.12f, 0.36f, 0.82f, 1f)
        )
        val band = w * 0.35f
        shimmerShader = LinearGradient(
            0f, 0f, band, 0f,
            intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(Color.WHITE, 0x40), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val inset = basePaint.strokeWidth
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, basePaint)
        if (!animated) return
        sweep?.let {
            m.setRotate(angle, width / 2f, height / 2f)
            it.setLocalMatrix(m)
            cometPaint.shader = it
            canvas.drawRoundRect(rect, radiusPx, radiusPx, cometPaint)
        }
        val sh = shimmerShader
        if (sh != null && shimmerPos in 0f..1f) {
            val band = width * 0.35f
            m.setTranslate(-band + (width + band) * shimmerPos, 0f)
            sh.setLocalMatrix(m)
            shimmerPaint.shader = sh
            canvas.save()
            canvas.skew(-0.28f, 0f)
            canvas.drawRect(-height * 0.3f, 0f, width + height * 0.3f, height.toFloat(), shimmerPaint)
            canvas.restore()
        }
    }

    fun startEffects() {
        if (!animated || loop != null) return
        loop = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3600
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                angle = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun playShimmer(delayMs: Long) {
        if (!animated) return
        shimmerAnim?.cancel()
        shimmerAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delayMs
            duration = 950
            addUpdateListener {
                shimmerPos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopEffects() {
        loop?.cancel()
        loop = null
        shimmerAnim?.cancel()
        shimmerAnim = null
    }

    override fun onDetachedFromWindow() {
        stopEffects()
        super.onDetachedFromWindow()
    }
}

internal class SparkleView(ctx: Context, private val accent: Int) : View(ctx) {

    private class P(val x: Float, val y: Float, val r: Float, val speed: Float, val phase: Float, val star: Boolean)

    private val density = ctx.resources.displayMetrics.density
    private val rnd = java.util.Random(7)
    private val ps = List(12) {
        P(rnd.nextFloat(), rnd.nextFloat(), 1.2f + rnd.nextFloat() * 2.2f,
            0.35f + rnd.nextFloat() * 0.6f, rnd.nextFloat(), it % 3 == 0)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var anim: ValueAnimator? = null

    init {
        isClickable = false
        isFocusable = false
    }

    /**
     * این لایه فقط روی کارت را می‌پوشاند و نباید اندازهٔ کارت را تعیین کند: View ساده با AT_MOST
     * همهٔ ارتفاع صفحه را می‌گیرد. FrameLayout بعداً آن را دقیقاً به اندازهٔ کارت اندازه می‌گیرد.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fun size(spec: Int) = if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(spec) else 0
        setMeasuredDimension(size(widthMeasureSpec), size(heightMeasureSpec))
    }

    fun start() {
        if (anim != null) return
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 7000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        anim?.cancel()
        anim = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        for (p in ps) {
            val fy = (((p.y - t * p.speed) % 1f) + 1f) % 1f
            val tw = 0.5f + 0.5f * sin(((t * 2f + p.phase) * 2.0 * PI).toFloat())
            val a = (0x90 * tw * (0.35f + 0.65f * fy)).toInt().coerceIn(0, 255)
            paint.color = ColorUtils.setAlphaComponent(lighten(accent, 0.4f), a)
            val cx = p.x * w
            val cy = fy * h
            val r = p.r * density
            if (p.star) {
                paint.strokeWidth = 1.1f * density
                paint.style = Paint.Style.STROKE
                canvas.drawLine(cx - r * 1.8f, cy, cx + r * 1.8f, cy, paint)
                canvas.drawLine(cx, cy - r * 1.8f, cx, cy + r * 1.8f, paint)
            } else {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, r, paint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }
}

internal class BadgeView(
    ctx: Context,
    private val emoji: String,
    private val accent: Int,
    private val animated: Boolean
) : View(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2f * density
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val arc = RectF()
    private var phase = 0f
    private var anim: ValueAnimator? = null

    fun start() {
        if (!animated || anim != null) return
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        anim?.cancel()
        anim = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) / 2f * 0.68f
        val pulse = 0.5f + 0.5f * sin((phase * 2.0 * PI).toFloat())

        // هالهٔ ضربان‌دار
        val haloR = r * (1.3f + 0.14f * pulse)
        haloPaint.shader = RadialGradient(
            cx, cy, haloR,
            intArrayOf(ColorUtils.setAlphaComponent(accent, (0x70 + 0x30 * pulse).toInt()), Color.TRANSPARENT),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, haloR, haloPaint)

        // دیسک گرادیانی
        discPaint.shader = LinearGradient(
            cx - r, cy - r, cx + r, cy + r,
            lighten(accent, 0.42f), accent, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, discPaint)

        // حلقه‌های چرخان
        val ringR = r + 3.2f * density
        arc.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        ringPaint.color = ColorUtils.setAlphaComponent(lighten(accent, 0.6f), 0xE6)
        canvas.drawArc(arc, phase * 360f, 105f, false, ringPaint)
        ringPaint.color = ColorUtils.setAlphaComponent(lighten(accent, 0.6f), 0x80)
        canvas.drawArc(arc, phase * 360f + 180f, 55f, false, ringPaint)

        // ایموجی
        textPaint.textSize = r * 1.05f
        val y = cy - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(emoji, cx, y, textPaint)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }
}

internal class GlowBarView(ctx: Context, private val accent: Int) : View(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(accent, 0x26)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    /** ۱ = پر، ۰ = خالی (از راست به چپ کم می‌شود). */
    var progress = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val rad = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, rad, rad, trackPaint)
        val fillW = w * progress
        if (fillW <= 0.5f) return
        val left = w - fillW
        fillPaint.shader = LinearGradient(w, 0f, left, 0f, accent, lighten(accent, 0.5f), Shader.TileMode.CLAMP)
        rect.set(left, 0f, w, h)
        canvas.drawRoundRect(rect, rad, rad, fillPaint)
        if (progress < 0.995f) {
            val gr = h * 3.2f
            glowPaint.shader = RadialGradient(
                left, h / 2f, gr,
                intArrayOf(ColorUtils.setAlphaComponent(Color.WHITE, 0xB0), Color.TRANSPARENT),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(left, h / 2f, gr, glowPaint)
        }
    }
}

/** ظاهر شدن کلمه‌به‌کلمه: [alpha] بین ۰ و ۱ شفافیت همان کلمه را می‌گذارد. */
internal class FadeSpan(private val base: Int) : CharacterStyle(), UpdateAppearance {
    var alpha = 0f

    override fun updateDrawState(tp: TextPaint) {
        tp.color = ColorUtils.setAlphaComponent(base, (Color.alpha(base) * alpha).toInt().coerceIn(0, 255))
    }
}

/** ScrollView که ارتفاعش از [maxHeightPx] بیشتر نمی‌شود (برای متن‌های بلند). */
internal class MaxHeightScrollView(ctx: Context, private val maxHeightPx: Int) : ScrollView(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val spec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, spec)
    }
}
