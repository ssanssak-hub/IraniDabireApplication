package com.example.persianfontkeyboard

import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * رسم «ظاهر ثابت» هر افکتِ فهرست مرکزی ([TextEffectCatalog]) روی یک [StaticLayout]؛
 * برای جاهایی که خروجی یک تصویر ثابت است: نوشتن روی عکس و طراحی آزاد.
 *
 * ▪ افکت‌های حرکتی (ورود، لرزش، …) به «یک فریمِ نماینده» تبدیل می‌شوند: ردِ حرکت، سایهٔ سه‌بعدی، انعکاس و …
 * ▪ افکت‌های تصویری (چکیدن خون، یخ‌زدگی، آتش، طلا، برق، …) ظاهر کامل خودشان را دارند.
 * ▪ هر افکتی که بعداً به [SubtitleEffect] اضافه شود و اینجا حالت ویژه نداشته باشد، با یک درخشش و ردِ ملایم
 *   نمایش داده می‌شود؛ یعنی همیشه اثرش دیده می‌شود و هیچ‌جا خطا نمی‌دهد.
 *
 * مختصات: بوم طوری جابه‌جا شده که گوشهٔ بالا-چپِ [StaticLayout] در (۰،۰) است.
 */
object TextFxStatic {

    /** زمانِ «حالت ثابت/نهایی»؛ برای خروجی عکس و پیش‌نمایش‌هایی که حرکت لازم ندارند. */
    const val REST = -1L

    /** آیا این افکت با زمان تغییر می‌کند؟ (جلوه‌های ثابت و «بدون افکت» نه) */
    fun isAnimated(fx: SubtitleEffect): Boolean = TextFxMotion.isMotion(fx)

    /** فاصلهٔ اضافهٔ حروف (em) که افکت لازم دارد؛ هنگام ساخت چیدمان به paint اضافه شود. */
    fun extraLetterSpacing(fx: SubtitleEffect): Float = when (fx) {
        SubtitleEffect.STYLE_SPACED -> 0.12f
        SubtitleEffect.CINEMATIC_SPACING -> 0.22f
        else -> 0f
    }

    /** جایی (به‌صورت ضریبی از اندازهٔ حروف) که افکت بیرون از کادر متن می‌کشد؛ برای برش‌ها و لایه‌ها. */
    fun overflow(fx: SubtitleEffect): Float = when (fx) {
        SubtitleEffect.NONE -> 0f
        SubtitleEffect.BLOOD_DRIP -> 2.3f
        SubtitleEffect.MELT -> 1.6f
        SubtitleEffect.FLIP -> 1.6f
        SubtitleEffect.ICE_FROST, SubtitleEffect.ELECTRIC -> 0.9f
        SubtitleEffect.WARP_SPEED -> 4.2f
        SubtitleEffect.SWING, SubtitleEffect.TILT_3D -> 1.3f
        SubtitleEffect.SPARKLE, SubtitleEffect.JELLO -> 1.0f
        // افکت‌های حرکتی در پخش زنده تا چند برابر اندازهٔ حروف جابه‌جا می‌شوند
        else -> if (isAnimated(fx)) 1.6f else 0.7f
    }

    private fun a(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun darker(c: Int, f: Float) =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    private fun lighter(c: Int, f: Float) = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * f).toInt(),
        (Color.green(c) + (255 - Color.green(c)) * f).toInt(),
        (Color.blue(c) + (255 - Color.blue(c)) * f).toInt()
    )

    private fun bounds(l: StaticLayout): RectF {
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        for (i in 0 until l.lineCount) {
            left = min(left, l.getLineLeft(i))
            right = max(right, l.getLineRight(i))
        }
        if (left > right) { left = 0f; right = l.width.toFloat() }
        return RectF(left, 0f, right, l.height.toFloat())
    }

    private fun isRtl(l: StaticLayout): Boolean =
        l.lineCount > 0 && l.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT

    // ------------------------------------------------------------------
    // ورودی اصلی
    // ------------------------------------------------------------------

    /**
     * [layout] را با افکت [fx] می‌کشد. [color] رنگ متن و [unit] اندازهٔ حروف به پیکسل است.
     * حالت اولیهٔ paint (رنگ، شفافیت، سبک) در پایان برمی‌گردد.
     *
     * @param timeMs [REST] (پیش‌فرض) = ظاهر ثابت/نهایی. مقدار غیرمنفی = یک فریم از انیمیشن زنده در آن لحظه
     *   (برای نمایش متحرک در ویرایشگر و ساخت فریم‌های خروجی GIF/MP4).
     * @param loop true: ورود و مکث پشت‌سرهم تکرار می‌شود (ویرایشگر)؛ false: یک بار ورود و بعد حالت نهایی (خروجی)
     */
    fun draw(
        canvas: Canvas, layout: StaticLayout, fx: SubtitleEffect, color: Int, unit: Float, seed: Int = 0,
        timeMs: Long = REST, loop: Boolean = true
    ) {
        if (fx == SubtitleEffect.NONE) {
            layout.draw(canvas)
            return
        }
        val live = timeMs >= 0L && isAnimated(fx)
        val p: TextPaint = layout.paint
        val savedColor = p.color
        val savedStyle = p.style
        val savedStroke = p.strokeWidth
        val savedUnderline = p.isUnderlineText
        val rgb = color and 0x00FFFFFF
        val baseAlpha = Color.alpha(savedColor)
        try {
            if (live) renderLive(canvas, layout, p, fx, rgb, baseAlpha, unit.coerceAtLeast(6f), seed, timeMs, loop)
            else render(canvas, layout, p, fx, rgb, baseAlpha, unit.coerceAtLeast(6f), seed)
        } catch (_: Exception) {
            // یک افکت خراب نباید نوشتن روی عکس را از کار بیندازد
            p.shader = null; p.clearShadowLayer(); p.style = Paint.Style.FILL
            p.color = savedColor
            layout.draw(canvas)
        } finally {
            p.shader = null
            p.clearShadowLayer()
            p.style = savedStyle
            p.strokeWidth = savedStroke
            p.isUnderlineText = savedUnderline
            p.color = savedColor
        }
    }

    // ---------- ابزارهای رسم ----------

    private fun fill(p: TextPaint, rgb: Int, alpha: Int) {
        p.style = Paint.Style.FILL
        p.shader = null
        p.color = a(rgb, alpha)
    }

    /** یک بار متن با رنگِ rgb و جابه‌جایی (dx, dy). */
    private fun pass(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, dx: Float = 0f, dy: Float = 0f) {
        fill(p, rgb, alpha)
        canvas.save()
        canvas.translate(dx, dy)
        l.draw(canvas)
        canvas.restore()
    }

    private fun gradientPass(
        canvas: Canvas, l: StaticLayout, p: TextPaint, shader: Shader, alpha: Int
    ) {
        p.style = Paint.Style.FILL
        p.color = a(Color.WHITE, alpha)
        p.shader = shader
        l.draw(canvas)
        p.shader = null
    }

    private fun strokePass(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, width: Float) {
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = width
        p.shader = null
        p.color = a(rgb, alpha)
        l.draw(canvas)
        p.style = Paint.Style.FILL
    }

    private fun glowPass(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, glowColor: Int, radius: Float) {
        fill(p, rgb, alpha)
        p.setShadowLayer(radius, 0f, 0f, glowColor)
        l.draw(canvas)
        p.clearShadowLayer()
    }

    /** محوِ نرم با چند نسخهٔ کم‌رنگِ پخش‌شده روی یک حلقه (بدون وابستگی به MaskFilter). */
    private fun softGhost(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, radius: Float) {
        for (i in 0 until 8) {
            val ang = i * PI.toFloat() / 4f
            pass(canvas, l, p, rgb, alpha, cos(ang) * radius, sin(ang) * radius)
        }
    }

    private fun scaledPass(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, s: Float, b: RectF) {
        canvas.save()
        canvas.scale(s, s, b.centerX(), b.centerY())
        pass(canvas, l, p, rgb, alpha)
        canvas.restore()
    }

    private fun rotatedPass(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, deg: Float, b: RectF) {
        canvas.save()
        canvas.rotate(deg, b.centerX(), b.centerY())
        pass(canvas, l, p, rgb, alpha)
        canvas.restore()
    }

    private fun vGradient(b: RectF, colors: IntArray, pos: FloatArray?) =
        LinearGradient(0f, b.top, 0f, b.bottom, colors, pos, Shader.TileMode.CLAMP)

    private fun hGradient(b: RectF, colors: IntArray, pos: FloatArray?, rtl: Boolean): LinearGradient =
        if (rtl) LinearGradient(b.right, 0f, b.left, 0f, colors, pos, Shader.TileMode.CLAMP)
        else LinearGradient(b.left, 0f, b.right, 0f, colors, pos, Shader.TileMode.CLAMP)

    // ------------------------------------------------------------------
    // رسم هر افکت
    // ------------------------------------------------------------------

    private fun render(
        canvas: Canvas, l: StaticLayout, p: TextPaint, fx: SubtitleEffect,
        rgb: Int, alpha: Int, unit: Float, seed: Int
    ) {
        val b = bounds(l)
        val rtl = isRtl(l)
        when (fx) {
            // ---------- جلوه‌های ثابت ----------
            SubtitleEffect.STYLE_SHADOW -> {
                fill(p, rgb, alpha); p.setShadowLayer(unit * 0.07f, unit * 0.06f, unit * 0.06f, 0xAA000000.toInt()); l.draw(canvas)
            }
            SubtitleEffect.STYLE_SOFT_SHADOW -> {
                fill(p, rgb, alpha); p.setShadowLayer(unit * 0.2f, 0f, unit * 0.06f, 0x77000000); l.draw(canvas)
            }
            SubtitleEffect.STYLE_GLOW -> glowPass(canvas, l, p, rgb, alpha, a(rgb, 190), unit * 0.25f)
            SubtitleEffect.STYLE_NEON -> {
                glowPass(canvas, l, p, rgb, alpha, rgb or 0xFF000000.toInt(), unit * 0.6f)
                glowPass(canvas, l, p, lighter(rgb, 0.65f), alpha, rgb or 0xFF000000.toInt(), unit * 0.18f)
            }
            SubtitleEffect.STYLE_EMBOSS -> {
                pass(canvas, l, p, 0x000000, (alpha * 0.55f).toInt(), unit * 0.03f, unit * 0.03f)
                pass(canvas, l, p, 0xFFFFFF, (alpha * 0.8f).toInt(), -unit * 0.025f, -unit * 0.025f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.STYLE_SPACED -> pass(canvas, l, p, rgb, alpha) // فاصلهٔ حروف هنگام ساخت چیدمان اعمال می‌شود
            SubtitleEffect.STYLE_UNDERLINE -> { fill(p, rgb, alpha); p.isUnderlineText = true; l.draw(canvas) }

            // ---------- ورود و حرکت ----------
            SubtitleEffect.FADE -> {
                glowPass(canvas, l, p, rgb, (alpha * 0.92f).toInt(), a(rgb, 110), unit * 0.3f)
            }
            SubtitleEffect.SLIDE_UP -> trail(canvas, l, p, rgb, alpha, 0f, unit * 0.12f)
            SubtitleEffect.SLIDE_DOWN -> trail(canvas, l, p, rgb, alpha, 0f, -unit * 0.12f)
            SubtitleEffect.SLIDE_LEFT -> trail(canvas, l, p, rgb, alpha, -unit * 0.16f, 0f)
            SubtitleEffect.SLIDE_RIGHT -> trail(canvas, l, p, rgb, alpha, unit * 0.16f, 0f)
            SubtitleEffect.ZOOM_IN, SubtitleEffect.ZOOM_OUT, SubtitleEffect.POP,
            SubtitleEffect.ELASTIC, SubtitleEffect.HEARTBEAT -> {
                for (i in 3 downTo 1) scaledPass(canvas, l, p, rgb, 38, 1f + 0.045f * i, b)
                if (fx == SubtitleEffect.HEARTBEAT) glowPass(canvas, l, p, rgb, alpha, a(0xFF3366, 200), unit * 0.3f)
                else pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.BOUNCE, SubtitleEffect.DROP_SHADOW -> {
                val dark = darker(rgb, 0.3f)
                for (i in 10 downTo 1) pass(canvas, l, p, dark, alpha, i * unit * 0.012f, i * unit * 0.02f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.ROTATE, SubtitleEffect.SPIN_IN, SubtitleEffect.WAVE -> {
                rotatedPass(canvas, l, p, rgb, 55, -6f, b)
                rotatedPass(canvas, l, p, rgb, 55, 6f, b)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.SHAKE -> {
                pass(canvas, l, p, rgb, 105, -unit * 0.05f)
                pass(canvas, l, p, rgb, 105, unit * 0.05f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.FLASH -> {
                glowPass(canvas, l, p, 0xFFFFFF, alpha, 0xFFFFFFFF.toInt(), unit * 0.42f)
                pass(canvas, l, p, lighter(rgb, 0.7f), alpha)
            }
            SubtitleEffect.BLUR_IN, SubtitleEffect.SMOKE_FADE -> {
                softGhost(canvas, l, p, rgb, 42, unit * 0.1f)
                pass(canvas, l, p, rgb, (alpha * 0.92f).toInt())
            }
            SubtitleEffect.FLIP -> reflection(canvas, l, p, rgb, alpha, b, unit)
            SubtitleEffect.WIPE_RIGHT -> {
                val g = hGradient(b, intArrayOf(a(rgb, 255), a(rgb, 255), a(rgb, 40)), floatArrayOf(0f, 0.55f, 1f), !rtl)
                gradientPass(canvas, l, p, g, alpha)
            }
            SubtitleEffect.TYPEWRITER, SubtitleEffect.WORD_BY_WORD -> {
                pass(canvas, l, p, rgb, alpha)
                cursor(canvas, l, p, rgb, alpha, unit, rtl)
            }
            SubtitleEffect.KARAOKE -> {
                val dim = a(rgb, 90)
                val g = hGradient(b, intArrayOf(a(rgb, 255), a(rgb, 255), dim, dim), floatArrayOf(0f, 0.55f, 0.55f, 1f), rtl)
                gradientPass(canvas, l, p, g, alpha)
            }
            SubtitleEffect.GLITCH -> glitch(canvas, l, p, rgb, alpha, b, unit)
            SubtitleEffect.RGB_SPLIT -> {
                pass(canvas, l, p, 0xFF2D2D, 210, -unit * 0.045f)
                pass(canvas, l, p, 0x2D8CFF, 210, unit * 0.045f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.RAINBOW -> {
                val cols = intArrayOf(
                    Color.rgb(255, 59, 48), Color.rgb(255, 149, 0), Color.rgb(255, 214, 10), Color.rgb(52, 199, 89),
                    Color.rgb(0, 199, 255), Color.rgb(88, 86, 214), Color.rgb(255, 45, 150)
                )
                gradientPass(canvas, l, p, hGradient(b, cols, null, rtl), alpha)
            }
            SubtitleEffect.NEON_GLOW, SubtitleEffect.NEON_FLICKER -> {
                val glow = if (fx == SubtitleEffect.NEON_FLICKER) Color.rgb(255, 40, 200) else rgb
                glowPass(canvas, l, p, glow, alpha, glow or 0xFF000000.toInt(), unit * 0.7f)
                glowPass(canvas, l, p, lighter(glow, 0.7f), alpha, glow or 0xFF000000.toInt(), unit * 0.2f)
            }

            // ---------- افکت‌های حرفه‌ای تازه ----------
            SubtitleEffect.BLOOD_DRIP -> bloodLook(canvas, l, p, alpha, unit, seed, b, 1f)
            SubtitleEffect.FIRE -> {
                val cols = intArrayOf(Color.rgb(255, 241, 118), Color.rgb(255, 160, 0), Color.rgb(230, 74, 25), Color.rgb(183, 28, 28))
                glowPass(canvas, l, p, Color.rgb(255, 111, 0), alpha, a(Color.rgb(255, 111, 0), 200), unit * 0.4f)
                gradientPass(canvas, l, p, vGradient(b, cols, floatArrayOf(0f, 0.35f, 0.7f, 1f)), alpha)
            }
            SubtitleEffect.ICE_FROST -> {
                icicles(canvas, l, unit, seed)
                glowPass(canvas, l, p, Color.rgb(160, 220, 255), alpha, a(Color.rgb(64, 180, 255), 220), unit * 0.3f)
                val cols = intArrayOf(Color.WHITE, Color.rgb(200, 240, 255), Color.rgb(110, 190, 235))
                gradientPass(canvas, l, p, vGradient(b, cols, null), alpha)
            }
            SubtitleEffect.CINEMATIC_SPACING -> glowPass(canvas, l, p, rgb, alpha, a(0xFFFFFF, 130), unit * 0.18f)
            SubtitleEffect.GOLD_SHINE -> {
                strokePass(canvas, l, p, Color.rgb(90, 58, 8), alpha, unit * 0.06f)
                val cols = intArrayOf(
                    Color.rgb(255, 243, 176), Color.rgb(212, 175, 55), Color.rgb(139, 105, 20),
                    Color.rgb(212, 175, 55), Color.rgb(255, 233, 160)
                )
                glowPass(canvas, l, p, Color.rgb(212, 175, 55), (alpha * 0.4f).toInt(), a(Color.rgb(255, 200, 60), 170), unit * 0.25f)
                gradientPass(canvas, l, p, vGradient(b, cols, floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f)), alpha)
            }
            SubtitleEffect.ELECTRIC -> {
                bolts(canvas, b, unit, seed)
                glowPass(canvas, l, p, 0xFFFFFF, alpha, a(Color.rgb(0, 229, 255), 255), unit * 0.45f)
                glowPass(canvas, l, p, 0xFFFFFF, alpha, a(Color.rgb(255, 224, 0), 230), unit * 0.12f)
            }
            SubtitleEffect.LIGHT_SWEEP -> sheen(canvas, l, p, rgb, alpha, b, unit)
            SubtitleEffect.MELT -> meltLook(canvas, l, p, rgb, alpha, unit, seed, 1f)
            SubtitleEffect.HORROR_FLICKER -> {
                val gray = Color.rgb(190, 190, 190)
                pass(canvas, l, p, 0x8B0000, 90, -unit * 0.02f, unit * 0.015f)
                pass(canvas, l, p, 0x8B0000, 90, unit * 0.02f, -unit * 0.015f)
                glowPass(canvas, l, p, gray, alpha, a(Color.rgb(120, 0, 0), 230), unit * 0.3f)
            }
            SubtitleEffect.STAMP -> stamp(canvas, l, p, rgb, alpha, b, unit)

            // ---------- افکت‌های متحرک تازه (ظاهر ثابت) ----------
            SubtitleEffect.SWING -> {
                for (deg in floatArrayOf(-7f, 7f)) {
                    canvas.save()
                    canvas.rotate(deg, b.centerX(), b.top)
                    pass(canvas, l, p, rgb, 55)
                    canvas.restore()
                }
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.JELLO -> {
                canvas.save(); canvas.scale(1.09f, 0.92f, b.centerX(), b.centerY()); pass(canvas, l, p, rgb, 52); canvas.restore()
                canvas.save(); canvas.scale(0.93f, 1.08f, b.centerX(), b.centerY()); pass(canvas, l, p, rgb, 52); canvas.restore()
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.BREATHE -> {
                scaledPass(canvas, l, p, rgb, 38, 1.06f, b)
                glowPass(canvas, l, p, rgb, alpha, a(rgb, 120), unit * 0.22f)
            }
            SubtitleEffect.WARP_SPEED -> {
                for (i in 7 downTo 1) pass(canvas, l, p, rgb, (alpha * 0.42f / i).toInt(), unit * 0.16f * i, 0f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.REVEAL_CENTER -> {
                val g = hGradient(b, intArrayOf(a(rgb, 60), a(rgb, 255), a(rgb, 255), a(rgb, 60)), floatArrayOf(0f, 0.3f, 0.7f, 1f), false)
                gradientPass(canvas, l, p, g, alpha)
            }
            SubtitleEffect.OUTLINE_REVEAL -> {
                strokePass(canvas, l, p, rgb, alpha, unit * 0.04f)
                pass(canvas, l, p, rgb, (alpha * 0.55f).toInt())
            }
            SubtitleEffect.TILT_3D -> tilted(canvas, b, 18f, -22f) {
                pass(canvas, l, p, 0x000000, 70, unit * 0.05f, unit * 0.07f)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.SPARKLE -> {
                glowPass(canvas, l, p, rgb, alpha, a(0xFFD54F, 170), unit * 0.2f)
                sparkles(canvas, b, unit, seed, REST)
            }

            // افکتی که در آینده اضافه شود و اینجا ظاهر ویژه نداشته باشد: ردِ ملایم + درخشش
            else -> {
                trail(canvas, l, p, rgb, alpha, unit * 0.1f, 0f)
                glowPass(canvas, l, p, rgb, alpha, a(rgb, 150), unit * 0.22f)
            }
        }
    }

    // ---------- ترکیب‌های مشترک ----------

    /** ردِ حرکت: چند نسخهٔ کم‌رنگ پشت متن در جهت ورود. */
    private fun trail(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, dx: Float, dy: Float) {
        for (i in 5 downTo 1) pass(canvas, l, p, rgb, (alpha * 0.5f / i).toInt(), dx * i / 2f, dy * i / 2f)
        pass(canvas, l, p, rgb, alpha)
    }

    /** انعکاس زیر متن که به‌تدریج محو می‌شود. */
    private fun reflection(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, b: RectF, unit: Float) {
        val h = l.height.toFloat()
        val rect = RectF(b.left - unit, h, b.right + unit, h * 2f)
        val sc = canvas.saveLayer(rect, null)
        canvas.save()
        canvas.translate(0f, h * 2f)
        canvas.scale(1f, -1f)
        pass(canvas, l, p, rgb, alpha)
        canvas.restore()
        val mask = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(0f, h, 0f, h * 2f, 0x77FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(rect, mask)
        canvas.restoreToCount(sc)
        pass(canvas, l, p, rgb, alpha)
    }

    private fun cursor(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, unit: Float, rtl: Boolean) {
        val last = (l.lineCount - 1).coerceAtLeast(0)
        val x = if (rtl) l.getLineLeft(last) - unit * 0.14f else l.getLineRight(last) + unit * 0.14f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = a(rgb, alpha) }
        canvas.drawRoundRect(
            RectF(x - unit * 0.04f, l.getLineTop(last) + unit * 0.1f, x + unit * 0.04f, l.getLineBottom(last) - unit * 0.1f),
            unit * 0.03f, unit * 0.03f, paint
        )
    }

    private fun glitch(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, b: RectF, unit: Float) {
        pass(canvas, l, p, 0x00FFFF, 200, -unit * 0.05f)
        pass(canvas, l, p, 0xFF00FF, 200, unit * 0.05f)
        pass(canvas, l, p, rgb, alpha)
        val h = l.height.toFloat()
        canvas.save()
        canvas.clipRect(b.left - unit, h * 0.38f, b.right + unit * 2f, h * 0.52f)
        pass(canvas, l, p, rgb, alpha, unit * 0.1f)
        canvas.restore()
    }

    /** نوار نور مورب که فقط روی خود حروف می‌نشیند. */
    private fun sheen(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, b: RectF, unit: Float) {
        val area = RectF(b.left - unit, -unit * 0.3f, b.right + unit, l.height + unit * 0.3f)
        val sc = canvas.saveLayer(area, null)
        pass(canvas, l, p, rgb, alpha)
        val band = b.width() * 0.2f + unit * 0.4f
        val cx = b.left + b.width() * 0.62f
        val paint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                cx - band, 0f, cx + band, 0f,
                intArrayOf(0x00FFFFFF, 0xDDFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(area, paint)
        canvas.restoreToCount(sc)
    }

    private fun stamp(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, b: RectF, unit: Float) {
        canvas.save()
        canvas.rotate(-5f, b.centerX(), b.centerY())
        pass(canvas, l, p, rgb, (alpha * 0.94f).toInt())
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = unit * 0.07f
            color = a(rgb, (alpha * 0.94f).toInt())
        }
        val pad = unit * 0.22f
        canvas.drawRoundRect(
            RectF(b.left - pad, b.top - pad * 0.5f, b.right + pad, b.bottom + pad * 0.5f),
            unit * 0.14f, unit * 0.14f, frame
        )
        canvas.restore()
    }

    // ------------------------------------------------------------------
    // پخش زنده (انیمیشن واقعی): یک فریم از افکت در لحظهٔ مشخص
    // ------------------------------------------------------------------

    /** خون با قطره‌هایی که به اندازهٔ [grow] (۰ تا ۱) پایین کشیده شده‌اند. */
    private fun bloodLook(canvas: Canvas, l: StaticLayout, p: TextPaint, alpha: Int, unit: Float, seed: Int, b: RectF, grow: Float) {
        val blood = Color.rgb(200, 20, 20)
        if (grow > 0.02f) drips(canvas, l, unit, seed, blood, Color.rgb(110, 0, 0), 1f, grow)
        strokePass(canvas, l, p, Color.rgb(46, 0, 0), alpha, unit * 0.07f)
        gradientPass(canvas, l, p, vGradient(b, intArrayOf(Color.rgb(235, 40, 40), Color.rgb(170, 10, 10), Color.rgb(120, 0, 0)), null), alpha)
    }

    private fun meltLook(canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int, unit: Float, seed: Int, grow: Float) {
        if (grow > 0.02f) drips(canvas, l, unit, seed, rgb or 0xFF000000.toInt(), darker(rgb, 0.6f), 0.8f, grow)
        pass(canvas, l, p, rgb, alpha)
    }

    private fun renderLive(
        canvas: Canvas, l: StaticLayout, p: TextPaint, fx: SubtitleEffect,
        rgb: Int, alpha: Int, unit: Float, seed: Int, timeMs: Long, loop: Boolean
    ) {
        val b = bounds(l)
        val kp = TextFxMotion.progress(fx, timeMs, loop)
        val out = FloatArray(6)
        TextFxMotion.transform(fx, kp, seed, timeMs, unit * 1.1f, unit / 18f, out)
        if (fx == SubtitleEffect.TILT_3D) { out[1] = 1f; out[2] = 1f; out[5] = 0f } // با Camera سه‌بعدی کشیده می‌شود
        val layerAlpha = (out[0] * 255f).toInt().coerceIn(0, 255)
        if (layerAlpha <= 0) return
        val pivX = b.centerX()
        val pivY = if (TextFxMotion.pivotTop(fx)) b.top else b.centerY()
        val grow = overflow(fx) * unit + max(abs(out[3]), abs(out[4])) +
            (max(out[1], out[2]) - 1f).coerceAtLeast(0f) * max(b.width(), b.height())
        val area = RectF(b.left - grow, b.top - grow, b.right + grow, b.bottom + grow)
        val sc = if (layerAlpha < 255) canvas.saveLayerAlpha(area, layerAlpha) else canvas.save()
        try {
            canvas.translate(out[3], out[4])
            canvas.rotate(out[5], pivX, pivY)
            canvas.scale(out[1], out[2], pivX, pivY)
            liveFrame(canvas, l, p, fx, rgb, alpha, unit, seed, timeMs, kp, b)
        } finally {
            canvas.restoreToCount(sc)
        }
    }

    /** محتوای یک فریم زنده (بعد از اعمال حرکت کلی). افکتِ بدون حالت ویژه: متن تمیز با حرکتش. */
    private fun liveFrame(
        canvas: Canvas, l: StaticLayout, p: TextPaint, fx: SubtitleEffect,
        rgb: Int, alpha: Int, unit: Float, seed: Int, timeMs: Long, kp: Float, b: RectF
    ) {
        val len = l.text.length
        when (fx) {
            SubtitleEffect.TYPEWRITER -> {
                val shown = (kp * len).toInt().coerceIn(0, len)
                // پایانِ تایپ: کل متن، بدون هیچ برشی؛ تا هیچ حرفی (نقطه، اعراب، حروف بلند) بریده نشود
                if (kp >= 1f) pass(canvas, l, p, rgb, alpha)
                else clipReveal(canvas, l, unit, shown) { pass(canvas, l, p, rgb, alpha) }
                if (kp < 1f || (timeMs / 450L) % 2L == 0L) caret(canvas, l, rgb, alpha, unit, shown)
            }
            SubtitleEffect.WORD_BY_WORD -> {
                val ends = wordEnds(l.text)
                val k = (kp * ends.size + 0.0001f).toInt().coerceIn(0, ends.size)
                val shown = if (k == 0) 0 else ends[k - 1]
                if (kp >= 1f) pass(canvas, l, p, rgb, alpha)
                else clipReveal(canvas, l, unit, shown) { pass(canvas, l, p, rgb, alpha) }
            }
            SubtitleEffect.KARAOKE -> {
                pass(canvas, l, p, rgb, (alpha * 0.35f).toInt())
                val shown = (kp * len).toInt().coerceIn(0, len)
                if (kp >= 1f) pass(canvas, l, p, rgb, alpha)
                else clipReveal(canvas, l, unit, shown) { pass(canvas, l, p, rgb, alpha) }
            }
            SubtitleEffect.WIPE_RIGHT -> {
                canvas.save()
                val right = b.right + unit
                canvas.clipRect(right - (b.width() + unit * 2f) * kp, b.top - unit, right, b.bottom + unit)
                pass(canvas, l, p, rgb, alpha)
                canvas.restore()
            }
            SubtitleEffect.REVEAL_CENTER -> {
                val half = (b.width() / 2f + unit * 0.5f) * kp
                canvas.save()
                canvas.clipRect(b.centerX() - half, b.top - unit, b.centerX() + half, b.bottom + unit)
                pass(canvas, l, p, rgb, alpha)
                canvas.restore()
            }
            SubtitleEffect.OUTLINE_REVEAL -> {
                val fillA = ((kp - 0.25f) / 0.55f).coerceIn(0f, 1f)
                val strokeA = if (kp < 0.8f) 1f else (1f - (kp - 0.8f) / 0.2f).coerceIn(0f, 1f)
                if (strokeA > 0.01f) strokePass(canvas, l, p, rgb, (alpha * strokeA).toInt(), unit * 0.045f)
                if (fillA > 0.01f) pass(canvas, l, p, rgb, (alpha * fillA).toInt())
            }
            SubtitleEffect.RAINBOW -> {
                val cols = intArrayOf(
                    Color.rgb(255, 59, 48), Color.rgb(255, 149, 0), Color.rgb(255, 214, 10), Color.rgb(52, 199, 89),
                    Color.rgb(0, 199, 255), Color.rgb(88, 86, 214), Color.rgb(255, 45, 150), Color.rgb(255, 59, 48)
                )
                val w = max(b.width(), 1f)
                val shader = LinearGradient(b.left, 0f, b.left + w, 0f, cols, null, Shader.TileMode.REPEAT)
                val m = Matrix()
                m.setTranslate(w * ((timeMs % 2400L) / 2400f), 0f)
                shader.setLocalMatrix(m)
                gradientPass(canvas, l, p, shader, alpha)
            }
            SubtitleEffect.GOLD_SHINE -> {
                render(canvas, l, p, fx, rgb, alpha, unit, seed)
                sheenOverlay(canvas, l, p, b, unit, -0.3f + 1.6f * ((timeMs % 2200L) / 2200f))
            }
            SubtitleEffect.LIGHT_SWEEP -> {
                pass(canvas, l, p, rgb, alpha)
                sheenOverlay(canvas, l, p, b, unit, -0.3f + 1.6f * ((timeMs % 2200L) / 2200f))
            }
            SubtitleEffect.BLOOD_DRIP -> bloodLook(canvas, l, p, alpha, unit, seed, b, 1f - (1f - kp) * (1f - kp))
            SubtitleEffect.MELT -> meltLook(canvas, l, p, rgb, alpha, unit, seed, 1f - (1f - kp) * (1f - kp))
            SubtitleEffect.ELECTRIC -> render(canvas, l, p, fx, rgb, alpha, unit, seed + (timeMs / 80L).toInt())
            SubtitleEffect.GLITCH -> {
                if (kp < 1f) glitchLive(canvas, l, p, rgb, alpha, b, unit, timeMs, kp) else pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.RGB_SPLIT -> {
                val k = 1f - kp
                if (k > 0.02f) {
                    val o = unit * 0.07f * k * (0.6f + 0.4f * sin(kp * 36f))
                    pass(canvas, l, p, 0xFF2D2D, 210, -o)
                    pass(canvas, l, p, 0x2D8CFF, 210, o)
                }
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.BLUR_IN, SubtitleEffect.SMOKE_FADE -> {
                val r = unit * 0.18f * (1f - kp)
                if (r > 0.5f) softGhost(canvas, l, p, rgb, 42, r)
                pass(canvas, l, p, rgb, alpha)
            }
            SubtitleEffect.FLASH -> if (kp < 1f) render(canvas, l, p, fx, rgb, alpha, unit, seed) else pass(canvas, l, p, rgb, alpha)
            SubtitleEffect.TILT_3D -> {
                val e = 1f - (1f - kp) * (1f - kp)
                tilted(canvas, b, 55f * (1f - e), -38f * (1f - e)) { pass(canvas, l, p, rgb, alpha) }
            }
            SubtitleEffect.SPARKLE -> {
                glowPass(canvas, l, p, rgb, alpha, a(0xFFD54F, 150), unit * 0.18f)
                sparkles(canvas, b, unit, seed, timeMs)
            }
            // افکت‌هایی که ظاهر رنگی/درخششی ماندگار دارند؛ حرکتشان از transform می‌آید
            SubtitleEffect.FIRE, SubtitleEffect.ICE_FROST, SubtitleEffect.NEON_GLOW, SubtitleEffect.NEON_FLICKER,
            SubtitleEffect.HORROR_FLICKER, SubtitleEffect.STAMP ->
                render(canvas, l, p, fx, rgb, alpha, unit, seed)
            // بقیه (ورود، لرزش، چرخش، آونگ، ژله‌ای، تنفس، …) و هر افکتِ آیندهٔ بدون حالت ویژه: متن تمیز با حرکتش
            else -> pass(canvas, l, p, rgb, alpha)
        }
    }

    /** فقط بخشی از متن که تا نویسهٔ [shown] نوشته شده دیده می‌شود (ناحیهٔ هر خط، بر اساس مختصات واقعی حروف). */
    private fun clipReveal(canvas: Canvas, l: StaticLayout, unit: Float, shown: Int, block: () -> Unit) {
        val path = Path()
        val padV = unit * 0.6f
        val padH = unit * 0.12f
        for (i in 0 until l.lineCount) {
            val start = l.getLineStart(i)
            val end = l.getLineEnd(i)
            if (shown <= start) continue
            val top = l.getLineTop(i) - padV
            val bottom = l.getLineBottom(i) + padV
            if (shown >= end) {
                path.addRect(l.getLineLeft(i) - unit * 0.3f, top, l.getLineRight(i) + unit * 0.3f, bottom, Path.Direction.CW)
            } else {
                // هر نویسه جای خودش را باز می‌کند، نه یک بازهٔ پیوسته بین «اول خط» و «آخرین نویسه»؛
                // در متن دوجهته (فارسی همراه عدد یا لاتین) و خط‌های شکسته‌شده هم هیچ حرفی جا نمی‌ماند
                for (k in start until shown.coerceAtMost(end)) {
                    val xa = l.getPrimaryHorizontal(k)
                    val xb = l.getPrimaryHorizontal(k + 1)
                    val xc = l.getSecondaryHorizontal(k)
                    val xd = l.getSecondaryHorizontal(k + 1)
                    val x1 = min(min(xa, xb), min(xc, xd))
                    val x2 = max(max(xa, xb), max(xc, xd))
                    path.addRect(x1 - padH, top, x2 + padH, bottom, Path.Direction.CW)
                }
            }
        }
        canvas.save()
        canvas.clipPath(path)
        block()
        canvas.restore()
    }

    private fun wordEnds(text: CharSequence): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && text[i].isWhitespace()) i++
            if (i >= n) break
            while (i < n && !text[i].isWhitespace()) i++
            out.add(i)
        }
        return out
    }

    /** مکان‌نمای چشمک‌زن تایپ‌رایتر در محل آخرین نویسهٔ نوشته‌شده. */
    private fun caret(canvas: Canvas, l: StaticLayout, rgb: Int, alpha: Int, unit: Float, shown: Int) {
        val off = shown.coerceIn(0, l.text.length)
        val line = l.getLineForOffset(off)
        val x = l.getPrimaryHorizontal(off)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = a(rgb, alpha) }
        canvas.drawRoundRect(
            RectF(x - unit * 0.04f, l.getLineTop(line) + unit * 0.1f, x + unit * 0.04f, l.getLineBottom(line) - unit * 0.1f),
            unit * 0.03f, unit * 0.03f, paint
        )
    }

    private fun glitchLive(
        canvas: Canvas, l: StaticLayout, p: TextPaint, rgb: Int, alpha: Int,
        b: RectF, unit: Float, timeMs: Long, kp: Float
    ) {
        val rnd = Random((timeMs / 70L) * 7919L + 3L)
        val k = 1f - kp
        val dx = unit * 0.09f * k
        pass(canvas, l, p, 0x00FFFF, 200, -dx * (0.5f + rnd.nextFloat()))
        pass(canvas, l, p, 0xFF00FF, 200, dx * (0.5f + rnd.nextFloat()))
        pass(canvas, l, p, rgb, alpha)
        if (rnd.nextFloat() < 0.8f) {
            val h = l.height.toFloat()
            val y0 = h * rnd.nextFloat() * 0.8f
            val dir = if (rnd.nextBoolean()) 1f else -1f
            canvas.save()
            canvas.clipRect(b.left - unit, y0, b.right + unit * 2f, y0 + h * (0.1f + 0.15f * rnd.nextFloat()))
            pass(canvas, l, p, rgb, alpha, unit * 0.18f * k * dir)
            canvas.restore()
        }
    }

    /** برق سفیدی که روی خود حروف می‌گذرد؛ فقط بالای متنِ از‌پیش‌کشیده‌شده اضافه می‌شود. [pos] جای نوار (کسری از پهنا). */
    private fun sheenOverlay(canvas: Canvas, l: StaticLayout, p: TextPaint, b: RectF, unit: Float, pos: Float) {
        val area = RectF(b.left - unit, -unit * 0.3f, b.right + unit, l.height + unit * 0.3f)
        val sc = canvas.saveLayer(area, null)
        pass(canvas, l, p, 0xFFFFFF, 255)
        val band = b.width() * 0.2f + unit * 0.4f
        val cx = b.left + b.width() * pos
        val mask = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(
                cx - band, 0f, cx + band, 0f,
                intArrayOf(0x00FFFFFF, 0xDDFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(area, mask)
        canvas.restoreToCount(sc)
    }

    /** کج‌شدن سه‌بعدی (چرخش حول محور X و Y با دوربین) حولِ مرکز متن. */
    private fun tilted(canvas: Canvas, b: RectF, rx: Float, ry: Float, block: () -> Unit) {
        val cam = Camera()
        val m = Matrix()
        cam.save()
        cam.rotateX(rx)
        cam.rotateY(ry)
        cam.getMatrix(m)
        cam.restore()
        m.preTranslate(-b.centerX(), -b.centerY())
        m.postTranslate(b.centerX(), b.centerY())
        canvas.save()
        canvas.concat(m)
        block()
        canvas.restore()
    }

    private fun star(canvas: Canvas, paint: Paint, x: Float, y: Float, r: Float) {
        val k = r * 0.22f
        val path = Path()
        path.moveTo(x, y - r); path.lineTo(x + k, y - k); path.lineTo(x + r, y); path.lineTo(x + k, y + k)
        path.lineTo(x, y + r); path.lineTo(x - k, y + k); path.lineTo(x - r, y); path.lineTo(x - k, y - k)
        path.close()
        canvas.drawPath(path, paint)
    }

    /** ستاره‌های چشمک‌زن اطراف متن؛ [timeMs] منفی = همه روشن (ظاهر ثابت). */
    private fun sparkles(canvas: Canvas, b: RectF, unit: Float, seed: Int, timeMs: Long) {
        val n = (b.width() / (unit * 0.8f)).toInt().coerceIn(4, 14)
        val rnd = Random(seed * 313L + 11L)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until n) {
            val x = b.left - unit * 0.2f + (b.width() + unit * 0.4f) * rnd.nextFloat()
            val y = b.top - unit * 0.25f + (b.height() + unit * 0.5f) * rnd.nextFloat()
            val r = unit * (0.12f + 0.2f * rnd.nextFloat())
            val phase = rnd.nextFloat()
            val gold = rnd.nextBoolean()
            val tw = if (timeMs < 0L) 0.85f else {
                val s = sin(2.0 * PI * (timeMs / 1500.0 + phase)).toFloat()
                (0.5f + 0.5f * s).let { it * it }
            }
            if (tw < 0.03f) continue
            paint.color = a(if (gold) Color.rgb(255, 214, 90) else Color.WHITE, (230 * tw).toInt())
            star(canvas, paint, x, y, r * (0.45f + 0.55f * tw))
            paint.color = a(Color.WHITE, (255 * tw).toInt())
            star(canvas, paint, x, y, r * 0.45f * (0.5f + 0.5f * tw))
        }
    }

    // ---------- قطره‌ها، شمع‌های یخ و رعد ----------

    /** قطره‌هایی که از پایین هر خطِ متن آویزان‌اند (خون یا مایع). */
    private fun drips(
        canvas: Canvas, l: StaticLayout, unit: Float, seed: Int, body: Int, dark: Int, lenMul: Float, grow: Float = 1f
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until l.lineCount) {
            val left = l.getLineLeft(i)
            val w = l.getLineRight(i) - left
            if (w < unit * 0.5f) continue
            val n = (w / (unit * 0.75f)).toInt().coerceIn(3, 10)
            val rnd = Random(seed * 131L + i * 17L + n)
            val baseY = l.getLineBottom(i) - unit * 0.3f
            for (k in 0 until n) {
                val x = left + w * (k + 0.2f + 0.6f * rnd.nextFloat()) / n
                val dw = unit * (0.055f + 0.05f * rnd.nextFloat())
                val len = unit * lenMul * (0.35f + 1.5f * rnd.nextFloat()) * grow.coerceIn(0f, 1f)
                paint.shader = LinearGradient(x - dw, 0f, x + dw, 0f, dark, body, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(RectF(x - dw / 2f, baseY, x + dw / 2f, baseY + len), dw / 2f, dw / 2f, paint)
                canvas.drawCircle(x, baseY + len, dw * 0.95f, paint)
                paint.shader = null
                paint.color = 0x55FFFFFF
                canvas.drawCircle(x - dw * 0.3f, baseY + len - dw * 0.3f, dw * 0.28f, paint)
            }
        }
    }

    private fun icicles(canvas: Canvas, l: StaticLayout, unit: Float, seed: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        for (i in 0 until l.lineCount) {
            val left = l.getLineLeft(i)
            val w = l.getLineRight(i) - left
            if (w < unit * 0.5f) continue
            val n = (w / (unit * 0.5f)).toInt().coerceIn(3, 14)
            val rnd = Random(seed * 77L + i * 13L + n)
            val baseY = l.getLineBottom(i) - unit * 0.25f
            for (k in 0 until n) {
                val x = left + w * (k + 0.2f + 0.6f * rnd.nextFloat()) / n
                val hw = unit * (0.04f + 0.04f * rnd.nextFloat())
                val len = unit * (0.15f + 0.5f * rnd.nextFloat())
                path.reset()
                path.moveTo(x - hw, baseY)
                path.lineTo(x + hw, baseY)
                path.lineTo(x + hw * 0.2f, baseY + len)
                path.close()
                paint.shader = LinearGradient(0f, baseY, 0f, baseY + len, 0xF0FFFFFF.toInt(), 0xB070C8F0.toInt(), Shader.TileMode.CLAMP)
                canvas.drawPath(path, paint)
            }
        }
        paint.shader = null
    }

    private fun bolts(canvas: Canvas, b: RectF, unit: Float, seed: Int) {
        val rnd = Random(seed * 991L + 5)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
            strokeWidth = unit * 0.1f; color = a(Color.rgb(0, 229, 255), 150)
        }
        val core = Paint(glow).apply { strokeWidth = unit * 0.035f; color = 0xFFFFFFFF.toInt() }
        for (side in 0..1) {
            val y0 = if (side == 0) b.top - unit * 0.12f else b.bottom + unit * 0.12f
            val path = Path()
            var x = b.left - unit * 0.1f
            path.moveTo(x, y0)
            while (x < b.right + unit * 0.1f) {
                x += unit * (0.25f + 0.35f * rnd.nextFloat())
                path.lineTo(x, y0 + (rnd.nextFloat() - 0.5f) * unit * 0.45f)
            }
            canvas.drawPath(path, glow)
            canvas.drawPath(path, core)
        }
    }
}
