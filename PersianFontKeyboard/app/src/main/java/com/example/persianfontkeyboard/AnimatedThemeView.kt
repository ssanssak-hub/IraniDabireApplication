package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * لایهٔ «تم متحرک».
 *
 * قلم متحرک انتخاب‌شده (از کاتالوگ زندهٔ FreeDesignPens) را با همان موتور طراحی آزاد
 * روی چند مسیر روان در کل صفحه می‌کشد. هر فریم در یک بیت‌مپ کوچک‌تر (نصف اندازه)
 * ساخته و با شفافیتِ «شدت» روی صفحه کشیده می‌شود تا سبک و روان بماند.
 *
 * - همین لایه برای «تم متحرک سه‌بعدی» هم استفاده می‌شود (پارامتر variant)؛ فقط فهرست قلم‌ها
 *   و تنظیماتِ ذخیره‌شدهٔ آن نوع تم فرق می‌کند.
 * - لمس را نمی‌گیرد (کلیک‌پذیر نیست)؛ همهٔ دکمه‌ها و متن زیرش کار می‌کنند.
 * - تنظیمات و کاتالوگ قلم‌ها هر حدود نیم‌ثانیه دوباره خوانده می‌شود؛ پس هر تغییر در
 *   تنظیمات یا در قلم‌های متحرک بدون ساخت دوبارهٔ صفحه روی تم اعمال می‌شود.
 * - اگر فریم‌ها سنگین باشند، خودکار نرخ فریم را کم می‌کند؛ اگر قلمی خطا بدهد،
 *   لایه خودش را بی‌صدا خاموش می‌کند تا هیچ‌وقت باعث کرش برنامه نشود.
 */
class AnimatedThemeView(
    context: Context,
    private val variant: AnimatedThemeManager.Variant = AnimatedThemeManager.Variant.NORMAL
) : View(context) {

    companion object {
        private const val RENDER_SCALE = 0.5f
        private const val RELOAD_EVERY_MS = 600L
    }

    private var bitmap: Bitmap? = null
    private var bitmapCanvas: Canvas? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect()
    private val density = resources.displayMetrics.density

    private var settings = AnimatedThemeManager.settings(context, variant)
    private var penId = AnimatedThemeManager.storedPenId(context, variant)
    private var themeColor = Color.WHITE
    private var lastReloadMs = 0L

    private var running = false
    private var paused = false
    private var disabled = false
    private var failed = false
    private var errorCount = 0
    private var slowStreak = 0
    private var extraDelayMs = 0L
    private val clockStart = SystemClock.uptimeMillis()

    private val ticker = Runnable { tick() }

    private fun frameDelay(): Long {
        if (paused) return 1000L
        val base = 1000L / settings.fps.coerceIn(5, 60)
        return base + extraDelayMs
    }

    private fun tick() {
        if (!running) return
        invalidate()
        postDelayed(ticker, frameDelay())
    }

    private fun start() {
        if (running || failed || !isAttachedToWindow || windowVisibility != VISIBLE) return
        running = true
        removeCallbacks(ticker)
        post(ticker)
    }

    private fun stop() {
        running = false
        removeCallbacks(ticker)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        releaseBitmap()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) start() else stop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        releaseBitmap()
    }

    private fun releaseBitmap() {
        bitmapCanvas = null
        bitmap?.let { if (!it.isRecycled) it.recycle() }
        bitmap = null
    }

    private fun reloadIfNeeded(now: Long) {
        if (lastReloadMs != 0L && now - lastReloadMs < RELOAD_EVERY_MS) return
        lastReloadMs = now

        settings = AnimatedThemeManager.settings(context, variant)
        // اگر قلمی از کاتالوگ حذف/ادغام شده باشد، انتخاب ذخیره‌شده خودکار اصلاح می‌شود
        AnimatedThemeManager.normalizeStoredPen(context, variant)
        penId = AnimatedThemeManager.storedPenId(context, variant)
        themeColor = ThemeManager.themeColor(context, R.attr.appPrimary)

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        paused = settings.pauseInPowerSave && pm?.isPowerSaveMode == true

        val nowDisabled = !AnimatedThemeManager.isEnabled(context, variant)
        if (nowDisabled && !disabled) {
            // کاربر تم متحرک را خاموش کرده؛ لایه خودش را برمی‌دارد
            post { (parent as? ViewGroup)?.removeView(this) }
        }
        disabled = nowDisabled
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t0 = SystemClock.uptimeMillis()
        try {
            reloadIfNeeded(t0)
            if (disabled || paused || failed) return

            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            val pen = AnimatedThemeManager.resolvePen(penId, settings.cycleSeconds, t0, variant) ?: return

            val bw = max(8, (w * RENDER_SCALE).toInt())
            val bh = max(8, (h * RENDER_SCALE).toInt())
            var bmp = bitmap
            if (bmp == null || bmp.isRecycled || bmp.width != bw || bmp.height != bh) {
                bmp?.let { if (!it.isRecycled) it.recycle() }
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                bitmap = bmp
                bitmapCanvas = Canvas(bmp)
            }
            val bc = bitmapCanvas ?: return
            bc.drawColor(0, PorterDuff.Mode.CLEAR)

            val timeMs = (t0 - clockStart) * settings.speedPercent.coerceIn(10, 400) / 100L + 5000L
            try {
                AnimatedThemeRenderer.drawFrame(
                    bc, bw, bh, pen, settings, themeColor, timeMs, density * RENDER_SCALE
                )
            } catch (e: Exception) {
                errorCount++
                if (errorCount >= 5) {
                    failed = true
                    stop()
                }
                return
            }

            val fade = AnimatedThemeManager.cycleFade(penId, settings.cycleSeconds, t0)
            paint.alpha = (255f * settings.intensity.coerceIn(0, 100) / 100f * fade)
                .toInt().coerceIn(0, 255)
            dst.set(0, 0, w, h)
            canvas.drawBitmap(bmp, null, dst, paint)

            // سازگاری خودکار با گوشی‌های کند
            val spent = SystemClock.uptimeMillis() - t0
            if (spent > 60L) {
                slowStreak++
                if (slowStreak >= 6 && extraDelayMs < 150L) {
                    extraDelayMs += 30L
                    slowStreak = 0
                }
            } else if (slowStreak > 0) {
                slowStreak--
            }
        } catch (_: OutOfMemoryError) {
            failed = true
            stop()
            releaseBitmap()
        }
    }
}

/**
 * رسم قلم‌های متحرک برای تم متحرک (لایهٔ تمام‌صفحه) و پیش‌نمایش‌ها در دیالوگ‌ها.
 */
object AnimatedThemeRenderer {

    private const val POINTS_PER_LINE = 40

    /**
     * یک فریم کامل تم متحرک را روی [c] می‌کشد.
     * @param pxPerUnit  هر «واحد ضخامت» تنظیمات چند پیکسلِ این بوم است.
     */
    fun drawFrame(
        c: Canvas,
        w: Int,
        h: Int,
        pen: DesignPen,
        s: AnimatedThemeManager.Settings,
        themeColor: Int,
        timeMs: Long,
        pxPerUnit: Float
    ) {
        val timeSec = timeMs / 1000f
        val lines = s.lines.coerceIn(1, 8)
        val size = max(2f, s.sizeDp * pxPerUnit)
        val seedBase = ((timeMs / FreeDesignPens.animSeedStep(pen)).toInt()) xor pen.id.hashCode()

        for (i in 0 until lines) {
            val pts = pathPoints(s.path, i, lines, w, h, timeSec)
            if (pts.size < 2) continue

            val color = when (s.colorMode) {
                AnimatedThemeManager.ColorMode.PEN -> pen.preview
                AnimatedThemeManager.ColorMode.THEME -> themeColor
                AnimatedThemeManager.ColorMode.RAINBOW -> Color.HSVToColor(
                    floatArrayOf((timeSec * 30f + i * 360f / lines) % 360f, 0.75f, 1f)
                )
            }

            FreeDesignPens.animClockMs = timeMs
            try {
                FreeDesignPens.draw(c, pts, pen, color, size, 255, Random(seedBase + i * 7919))
            } finally {
                FreeDesignPens.animClockMs = -1L
            }
        }
    }

    /** نقاط مسیر خط شمارهٔ [index] از [count] خط؛ با گذر زمان آرام جابه‌جا می‌شود. */
    private fun pathPoints(
        style: AnimatedThemeManager.PathStyle,
        index: Int,
        count: Int,
        w: Int,
        h: Int,
        timeSec: Float
    ): List<StrokePoint> {
        val n = POINTS_PER_LINE
        val wf = w.toFloat()
        val hf = h.toFloat()
        val twoPi = (2.0 * PI).toFloat()
        val list = ArrayList<StrokePoint>(n + 1)

        when (style) {
            AnimatedThemeManager.PathStyle.WAVES -> {
                val baseY = hf * (index + 1) / (count + 1)
                val amp = hf * 0.05f * (1f + 0.35f * (index % 3))
                val phase = timeSec * 0.9f + index * 1.7f
                val freq = 1.4f + 0.3f * (index % 3)
                for (k in 0..n) {
                    val t = k / n.toFloat()
                    val x = -wf * 0.05f + t * wf * 1.1f
                    val y = baseY + sin(t * freq * twoPi + phase) * amp
                    list.add(StrokePoint(x, y, k * 14L))
                }
            }

            AnimatedThemeManager.PathStyle.SPIRAL -> {
                val cx = wf / 2f
                val cy = hf / 2f
                val maxR = hypot(cx, cy)
                val turns = 2.2f + 0.4f * index
                val dir = if (index % 2 == 0) 1f else -1f
                val rot = timeSec * (0.25f + 0.05f * index) * dir
                val offset = index * (twoPi / count)
                for (k in 0..n) {
                    val t = k / n.toFloat()
                    val a = rot + offset + t * turns * twoPi
                    val r = maxR * (0.08f + 0.92f * t)
                    list.add(StrokePoint(cx + cos(a) * r, cy + sin(a) * r, k * 14L))
                }
            }

            AnimatedThemeManager.PathStyle.WANDER -> {
                val fx = 1 + index % 3
                val fy = 2 + (index + 1) % 3
                val ph = timeSec * 0.35f + index * 1.3f
                for (k in 0..n) {
                    val t = k / n.toFloat()
                    val a = t * twoPi
                    list.add(
                        StrokePoint(
                            wf * 0.5f + sin(a * fx + ph) * wf * 0.46f,
                            hf * 0.5f + sin(a * fy + ph * 1.3f) * hf * 0.46f,
                            k * 14L
                        )
                    )
                }
            }

            AnimatedThemeManager.PathStyle.FRAME -> {
                val inset = min(wf, hf) * (0.035f + 0.03f * index)
                val l = inset
                val t = inset
                val r = wf - inset
                val b = hf - inset
                if (r <= l || b <= t) return list
                val perimeter = 2f * ((r - l) + (b - t))
                val travel = (timeSec * 0.06f + index.toFloat() / count) % 1f
                val m = 64
                for (k in 0..m) {
                    val d = ((travel + k / m.toFloat()) % 1f) * perimeter
                    list.add(perimeterPoint(d, l, t, r, b, k * 14L))
                }
            }
        }
        return list
    }

    private fun perimeterPoint(
        d0: Float, l: Float, t: Float, r: Float, b: Float, time: Long
    ): StrokePoint {
        val wd = r - l
        val ht = b - t
        var d = d0
        if (d < wd) return StrokePoint(l + d, t, time)
        d -= wd
        if (d < ht) return StrokePoint(r, t + d, time)
        d -= ht
        if (d < wd) return StrokePoint(r - d, b, time)
        d -= wd
        return StrokePoint(l, b - d, time)
    }

    /** پیش‌نمایش کوچک یک قلم متحرک (مثل نوار قلم‌های طراحی آزاد). */
    fun drawPreview(
        c: Canvas,
        w: Int,
        h: Int,
        pen: DesignPen,
        timeMs: Long,
        bgColor: Int,
        frameColor: Int,
        cornerPx: Float
    ) {
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())

        c.drawRoundRect(rect, cornerPx, cornerPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        })

        val n = 28
        val pts = ArrayList<StrokePoint>(n + 1)
        for (i in 0..n) {
            val t = i / n.toFloat()
            pts.add(
                StrokePoint(
                    w * 0.14f + t * w * 0.72f,
                    h / 2f + sin(t * 2f * PI.toFloat()) * h * 0.2f,
                    i * 14L
                )
            )
        }

        val seed = ((timeMs / FreeDesignPens.animSeedStep(pen)).toInt()) xor pen.id.hashCode()
        val saved = c.save()
        c.clipPath(Path().apply { addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW) })
        FreeDesignPens.animClockMs = timeMs
        try {
            FreeDesignPens.draw(c, pts, pen, pen.preview, h * 0.2f, 235, Random(seed))
        } catch (_: Exception) {
            // پیش‌نمایش نباید هیچ‌وقت باعث خطا شود
        } finally {
            FreeDesignPens.animClockMs = -1L
        }
        c.restoreToCount(saved)

        c.drawRoundRect(rect, cornerPx, cornerPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, cornerPx / 5f)
            color = frameColor
        })
    }
}
