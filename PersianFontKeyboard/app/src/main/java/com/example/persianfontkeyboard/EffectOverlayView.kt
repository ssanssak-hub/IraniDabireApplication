package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * انیمیشن تمام‌صفحهٔ «افکت پیام» (مثل تلگرام): روی صفحه می‌نشیند، لمس‌ها را رد می‌کند (از زیرش رد می‌شوند)
 * و پس از چند ثانیه خودش برداشته می‌شود.
 *
 * ایموجی استاندارد با «فونت ایموجی» انتخاب‌شدهٔ کاربر به یک تصویر کوچک تبدیل می‌شود و ذره‌ها آن را رسم می‌کنند
 * (سبک بر پایهٔ [MessageEffects.styleFor]: آتش، قلب، کانفتی، ریزش، یا انفجار مرکزی). اگر افکت یک ایموجی
 * سفارشی/متحرک باشد، تصویر ثابتش برای ذره‌ها و نسخهٔ متحرکش (Lottie/WebP/GIF) به‌صورت بزرگ در مرکز می‌آید.
 */
class EffectOverlayView(context: Context, private val effect: String) : View(context) {

    private class P {
        /** 0 = تصویر ایموجی، 1 = مستطیل کانفتی، 2 = دایره (جرقه)، 3 = درخشش زیر شعله */
        var kind = 0
        var x = 0f; var y = 0f
        var vx = 0f; var vy = 0f
        var ax = 0f; var ay = 0f
        var drag = 0f
        var size = 0f
        var rot = 0f; var vrot = 0f
        var delay = 0L; var life = 1000L
        var color = Color.WHITE
        var swayAmp = 0f; var swayFreq = 0f; var phase = 0f
        var s0 = 1f; var s1 = 1f
        var fadeIn = 0.12f; var fadeOut = 0.7f
        var flicker = 0f
        var bounce = 0
        var floorY = 0f
        var last = -1L
    }

    private val rnd = java.util.Random()
    private val dpf = resources.displayMetrics.density
    private fun dp(v: Float) = v * dpf
    private fun rf() = rnd.nextFloat()
    private fun rr(a: Float, b: Float) = a + (b - a) * rf()
    private fun sign() = if (rnd.nextBoolean()) 1f else -1f

    private val style = MessageEffects.styleFor(effect)
    private val parts = ArrayList<P>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    @Volatile private var sprite: Bitmap = renderSprite(MessageEffects.baseEmoji(effect))
    private var hero: Drawable? = null
    private var heroFrom = 0L
    private var heroDur = 0L
    private var wantHero = false

    private var built = false
    private var running = false
    private var released = false
    private var start = 0L
    private var duration = 0L
    private var curT = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        loadCustom()
    }

    // ------------------------------------------------------------------ تصویر ایموجی

    private fun renderSprite(text: String): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = EmojiFontManager.typeface(context)
            textSize = size * 0.72f
            textAlign = Paint.Align.CENTER
        }
        val fm = p.fontMetrics
        Canvas(bmp).drawText(text.ifEmpty { "🙂" }, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, p)
        return bmp
    }

    /** ایموجی سفارشی: تصویر ثابتش را برای ذره‌ها و نسخهٔ متحرکش را برای مرکز صفحه (روی نخ پس‌زمینه) می‌گیرد. */
    private fun loadCustom() {
        val ref = AnimEmojiToken.decode(effect) ?: return
        val app = context.applicationContext
        wantHero = true
        AnimEmojiRender.post {
            val still = AnimEmojiRender.loadStatic(app, ref.packId, ref.index)
            val anim = if (AnimEmojiRender.allowAnimation(app)) AnimEmojiRender.newAnimated(app, ref.packId, ref.index) else null
            AnimEmojiRender.ui {
                if (released) return@ui
                if (still != null) sprite = still
                if (anim != null) {
                    anim.callback = this
                    hero = anim
                    (anim as? Animatable)?.start()
                }
                invalidate()
            }
        }
    }

    override fun verifyDrawable(who: Drawable): Boolean = who === hero || super.verifyDrawable(who)

    // ------------------------------------------------------------------ ساخت ذره‌ها

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!built && w > 0 && h > 0) build(w.toFloat(), h.toFloat())
    }

    private fun build(w: Float, h: Float) {
        built = true
        when (style) {
            MessageEffects.Style.FIRE -> buildFire(w, h)
            MessageEffects.Style.HEARTS -> buildHearts(w, h)
            MessageEffects.Style.CONFETTI -> buildConfetti(w, h)
            MessageEffects.Style.DROP -> buildDrop(w, h)
            MessageEffects.Style.BURST -> buildBurst(w, h)
        }
        // ایموجی سفارشی/متحرک: نسخهٔ متحرک بزرگ در مرکز (برای همهٔ سبک‌ها)
        if (wantHero || style == MessageEffects.Style.BURST) {
            heroFrom = 0L
            heroDur = 2000L
        }
        duration = (parts.maxOfOrNull { it.delay + it.life } ?: 0L).coerceAtLeast(heroDur) + 120L
        glowPaint.shader = RadialGradient(
            0f, 0f, 100f,
            intArrayOf(0xCCFFB000.toInt(), 0x66FF6A00, 0x00FF3000),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        start = SystemClock.uptimeMillis()
        if (running) postOnAnimation(tick)
    }

    private fun add(block: P.() -> Unit): P = P().apply(block).also { parts.add(it) }

    private fun buildFire(w: Float, h: Float) {
        repeat(20) {
            val size = dp(rr(70f, 160f))
            val x = rf() * w
            val y = h * rr(0.5f, 1.02f)
            val vy = -dp(rr(25f, 85f))
            val delay = (rf() * 900).toLong()
            val life = (rr(1500f, 2400f)).toLong()
            add {   // درخشش زیر شعله
                kind = 3; this.size = size * 1.7f; this.x = x; this.y = y + size * 0.42f; this.vy = vy * 0.6f
                this.delay = delay; this.life = life; fadeIn = 0.25f; fadeOut = 0.55f; s0 = 0.5f; s1 = 1f
            }
            add {
                kind = 0; this.size = size; this.x = x; this.y = y; this.vy = vy
                this.delay = delay; this.life = life
                swayAmp = dp(rr(6f, 16f)); swayFreq = rr(2.2f, 4.2f); phase = rf() * 6.28f
                s0 = 0.35f; s1 = 1.15f; fadeIn = 0.18f; fadeOut = 0.6f; flicker = 0.1f
            }
        }
        // جرقه‌های ریز
        val sparks = intArrayOf(0xFFFFC107.toInt(), 0xFFFF9800.toInt(), 0xFFFF5722.toInt(), 0xFFFFEB3B.toInt())
        repeat(26) {
            add {
                kind = 2; size = dp(rr(2f, 4.5f)); x = rf() * w; y = h * rr(0.7f, 1.05f)
                vy = -dp(rr(120f, 320f)); color = sparks[rnd.nextInt(sparks.size)]
                delay = (rf() * 1500).toLong(); life = rr(1100f, 2100f).toLong()
                swayAmp = dp(rr(4f, 14f)); swayFreq = rr(2f, 5f); phase = rf() * 6.28f
                fadeIn = 0.1f; fadeOut = 0.6f
            }
        }
    }

    private fun buildHearts(w: Float, h: Float) {
        repeat(26) {
            val size = dp(rr(26f, 80f))
            val vy = -dp(rr(140f, 360f))
            add {
                kind = 0; this.size = size; x = rf() * w; y = h + size * rr(0.5f, 1.5f); this.vy = vy
                delay = (rf() * 1200).toLong()
                life = (((h + size * 2f) / -vy) * 1000f).toLong().coerceAtLeast(1200L)
                swayAmp = dp(rr(10f, 28f)); swayFreq = rr(1.5f, 3.5f); phase = rf() * 6.28f
                vrot = sign() * rr(8f, 28f); s0 = 0.6f; s1 = 1f; fadeIn = 0.08f; fadeOut = 0.78f
            }
        }
    }

    private fun buildConfetti(w: Float, h: Float) {
        val palette = intArrayOf(
            0xFFF44336.toInt(), 0xFFE91E63.toInt(), 0xFF9C27B0.toInt(), 0xFF2196F3.toInt(),
            0xFF00BCD4.toInt(), 0xFF4CAF50.toInt(), 0xFFFFEB3B.toInt(), 0xFFFF9800.toInt()
        )
        repeat(70) {
            val vy = dp(rr(220f, 520f))
            add {
                kind = if (rnd.nextInt(4) == 0) 2 else 1
                size = dp(rr(6f, 14f)); x = rf() * w; y = -dp(rr(10f, 220f)); this.vy = vy
                vx = sign() * dp(rr(0f, 40f)); color = palette[rnd.nextInt(palette.size)]
                swayAmp = dp(rr(8f, 26f)); swayFreq = rr(1.5f, 4f); phase = rf() * 6.28f
                vrot = sign() * rr(180f, 520f); rot = rf() * 360f
                delay = (rf() * 900).toLong()
                life = (((h + dp(240f)) / vy) * 1000f).toLong().coerceAtLeast(1200L)
                fadeIn = 0.02f; fadeOut = 0.88f
            }
        }
        // دو توپ کانفتی از گوشه‌های پایین
        for (side in intArrayOf(-1, 1)) {
            repeat(9) {
                val theta = Math.toRadians(rr(55f, 82f).toDouble())
                val speed = dp(rr(760f, 1250f))
                add {
                    kind = 0; size = dp(rr(30f, 60f))
                    x = if (side < 0) w * 0.06f else w * 0.94f; y = h * 0.96f
                    vx = -side * cos(theta).toFloat() * speed; vy = -sin(theta).toFloat() * speed
                    ay = dp(950f); drag = 0.45f; vrot = sign() * rr(100f, 360f)
                    delay = (rf() * 220).toLong(); life = rr(1700f, 2300f).toLong()
                    s0 = 0.7f; s1 = 1f; fadeIn = 0.04f; fadeOut = 0.72f
                }
            }
        }
    }

    private fun buildDrop(w: Float, h: Float) {
        repeat(14) {
            val size = dp(rr(36f, 76f))
            add {
                kind = 0; this.size = size; x = rr(0.05f, 0.95f) * w; y = -size
                vy = dp(rr(200f, 400f)); ay = dp(1200f); bounce = 2
                floorY = h - size / 2f - dp(rr(0f, 90f))
                vrot = sign() * rr(40f, 160f); vx = sign() * dp(rr(0f, 30f))
                delay = (rf() * 1400).toLong(); life = 2400L; fadeIn = 0.02f; fadeOut = 0.8f
            }
        }
    }

    private fun buildBurst(w: Float, h: Float) {
        repeat(22) {
            val ang = rf() * 2f * PI.toFloat()
            val speed = dp(rr(260f, 640f))
            add {
                kind = 0; size = dp(rr(22f, 54f)); x = w / 2f; y = h * 0.5f
                vx = cos(ang) * speed; vy = sin(ang) * speed - dp(60f)
                ay = dp(220f); drag = 1.6f; vrot = sign() * rr(60f, 240f)
                delay = (rf() * 220).toLong() + 120L; life = rr(1300f, 2000f).toLong()
                s0 = 0.5f; s1 = 1f; fadeIn = 0.05f; fadeOut = 0.55f
            }
        }
    }

    // ------------------------------------------------------------------ اجرا

    private val tick = object : Runnable {
        override fun run() {
            if (!running || released) return
            val t = SystemClock.uptimeMillis() - start
            curT = t
            step(t)
            invalidate()
            if (t >= duration) finishNow() else postOnAnimation(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        if (built) {
            start = SystemClock.uptimeMillis()
            postOnAnimation(tick)
        }
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    /** افکت را همین حالا می‌بندد و از صفحه برمی‌دارد. */
    fun finishNow() {
        release()
        (parent as? ViewGroup)?.removeView(this)
    }

    private fun release() {
        running = false
        released = true
        removeCallbacks(tick)
        hero?.let { (it as? Animatable)?.stop(); it.callback = null }
        hero = null
    }

    private fun step(t: Long) {
        for (p in parts) {
            if (t - p.delay < 0 || t - p.delay > p.life) continue
            if (p.last < 0) p.last = t
            val dt = ((t - p.last) / 1000f).coerceIn(0f, 0.05f)
            p.last = t
            p.vx += p.ax * dt
            p.vy += p.ay * dt
            if (p.drag > 0f) {
                val k = (1f - p.drag * dt).coerceAtLeast(0f)
                p.vx *= k; p.vy *= k
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.rot += p.vrot * dt
            if (p.bounce > 0 && p.vy > 0f && p.y > p.floorY) {
                p.y = p.floorY
                p.vy = -p.vy * 0.45f
                p.vx *= 0.8f
                p.bounce--
            }
        }
    }

    // ------------------------------------------------------------------ رسم

    private fun envelope(p: P, f: Float): Float {
        val fi = p.fadeIn.coerceAtLeast(0.01f)
        val fo = p.fadeOut.coerceAtMost(0.99f)
        return when {
            f < fi -> f / fi
            f > fo -> ((1f - f) / (1f - fo)).coerceIn(0f, 1f)
            else -> 1f
        }
    }

    override fun onDraw(c: Canvas) {
        if (!built) return
        val t = curT
        for (p in parts) {
            val age = t - p.delay
            if (age < 0 || age > p.life) continue
            val f = age.toFloat() / p.life
            val a = envelope(p, f)
            if (a <= 0.01f) continue
            val sway = if (p.swayAmp > 0f) sin(age / 1000f * p.swayFreq * 2f * PI.toFloat() + p.phase) * p.swayAmp else 0f
            val scale = p.s0 + (p.s1 - p.s0) * f
            val fl = if (p.flicker > 0f) 1f + p.flicker * sin(age * 0.02f + p.phase) else 1f
            c.save()
            c.translate(p.x + sway, p.y)
            when (p.kind) {
                3 -> {
                    val r = p.size * scale / 200f
                    c.scale(r, r * 0.45f)
                    glowPaint.alpha = (a * 255).toInt()
                    c.drawCircle(0f, 0f, 100f, glowPaint)
                }
                1 -> {
                    c.rotate(p.rot)
                    paint.color = p.color
                    paint.alpha = (a * 255).toInt()
                    c.drawRect(-p.size / 2f, -p.size / 4f, p.size / 2f, p.size / 4f, paint)
                }
                2 -> {
                    paint.color = p.color
                    paint.alpha = (a * 255).toInt()
                    c.drawCircle(0f, 0f, p.size * scale, paint)
                }
                else -> {
                    c.rotate(p.rot)
                    c.scale(scale, scale * fl)
                    val s = p.size / 2f
                    dst.set(-s, -s, s, s)
                    val bmp = sprite
                    src.set(0, 0, bmp.width, bmp.height)
                    paint.color = Color.WHITE
                    paint.alpha = (a * 255).toInt()
                    c.drawBitmap(bmp, src, dst, paint)
                }
            }
            c.restore()
        }
        drawHero(c, t)
    }

    /** ایموجی بزرگِ مرکز (انفجار 👍 و مانند آن، یا نسخهٔ متحرک ایموجی سفارشی) با جهشِ فنری. */
    private fun drawHero(c: Canvas, t: Long) {
        if (heroDur <= 0L) return
        val age = t - heroFrom
        if (age < 0 || age > heroDur) return
        val f = age.toFloat() / heroDur
        val k = (f / 0.22f).coerceIn(0f, 1f) - 1f
        val pop = 1f + 2.70158f * k * k * k + 1.70158f * k * k      // easeOutBack
        val a = if (f > 0.75f) ((1f - f) / 0.25f).coerceIn(0f, 1f) else 1f
        val size = dp(150f) * pop * (if (f > 0.75f) 1f + (f - 0.75f) * 0.6f else 1f)
        val cx = width / 2f
        val cy = height * 0.5f
        val d = hero
        if (d != null) {
            d.setBounds((cx - size / 2f).toInt(), (cy - size / 2f).toInt(), (cx + size / 2f).toInt(), (cy + size / 2f).toInt())
            d.alpha = (a * 255).toInt()
            d.draw(c)
        } else {
            dst.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
            val bmp = sprite
            src.set(0, 0, bmp.width, bmp.height)
            paint.color = Color.WHITE
            paint.alpha = (a * 255).toInt()
            c.drawBitmap(bmp, src, dst, paint)
        }
    }
}
