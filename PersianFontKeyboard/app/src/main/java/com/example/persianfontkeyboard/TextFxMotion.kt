package com.example.persianfontkeyboard

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * ★ جدول حرکتِ مشترکِ همهٔ افکت‌های متن ([SubtitleEffect]) ★
 *
 * هر جایی که متن باید «زنده» حرکت کند از همین‌جا می‌خواند:
 *  ▪ نوشتن روی عکس و طراحی آزاد (از راه [TextFxStatic.draw] با پارامتر زمان)
 *  ▪ نویسهٔ کلیدهای کیبورد (افکت منوی متحرک)
 *
 * پس افکتی که به [SubtitleEffect] اضافه شود و اینجا حرکت ویژه نداشته باشد، به‌طور خودکار
 * با «ورود محو» در همهٔ این بخش‌ها حرکت می‌کند و هیچ‌جا خطا نمی‌دهد.
 *
 * پیشرفت [progress] عددی بین ۰ و ۱ است؛ [transform] از روی آن، شفافیت، مقیاس، جابه‌جایی و چرخش را می‌دهد.
 */
object TextFxMotion {

    /** مکث بعد از پایان ورود در پخش حلقه‌ای (ویرایشگر). */
    const val HOLD_MS = 1300L

    /** مکث پایانی در خروجی متحرک (GIF / MP4 / WebP). */
    private const val EXPORT_HOLD_MS = 800L

    /** دورهٔ افکت‌های پیوسته (آونگ، تنفس). */
    const val LOOP_PERIOD_MS = 1600L

    /** افکت‌هایی که ورود ندارند و پیوسته نوسان می‌کنند. */
    private val CONTINUOUS = setOf(SubtitleEffect.SWING, SubtitleEffect.BREATHE)

    /** آیا افکت حرکت دارد؟ (جلوه‌های ثابت و «بدون افکت» حرکت ندارند.) */
    fun isMotion(fx: SubtitleEffect): Boolean = fx != SubtitleEffect.NONE && fx.kind == FxKind.MOTION

    fun isContinuous(fx: SubtitleEffect): Boolean = fx in CONTINUOUS

    /** مرکز چرخش و مقیاس: لبهٔ بالای متن (آونگ) یا وسط متن. */
    fun pivotTop(fx: SubtitleEffect): Boolean = fx == SubtitleEffect.SWING

    /** مدت ورود (میلی‌ثانیه). */
    fun introMs(fx: SubtitleEffect): Long = when (fx) {
        SubtitleEffect.TYPEWRITER, SubtitleEffect.KARAOKE -> 1800L
        SubtitleEffect.WORD_BY_WORD -> 1600L
        SubtitleEffect.RAINBOW, SubtitleEffect.GOLD_SHINE, SubtitleEffect.LIGHT_SWEEP -> 1600L
        SubtitleEffect.BLOOD_DRIP, SubtitleEffect.MELT -> 1800L
        SubtitleEffect.OUTLINE_REVEAL -> 1400L
        else -> 1000L
    }

    /** یک دور کامل در پخش حلقه‌ای: ورود + مکث. */
    fun cycleMs(fx: SubtitleEffect): Long =
        if (isContinuous(fx)) LOOP_PERIOD_MS else introMs(fx) + HOLD_MS

    /** طول مناسب خروجی متحرک برای این افکت (میلی‌ثانیه). */
    fun exportDurationMs(fx: SubtitleEffect): Long =
        if (isContinuous(fx)) LOOP_PERIOD_MS * 2 else introMs(fx) + EXPORT_HOLD_MS

    /**
     * پیشرفت افکت در لحظهٔ [timeMs].
     * @param loop true در ویرایشگر (ورود و مکث پشت‌سرهم تکرار می‌شود)، false در خروجی (یک بار ورود، بعد حالت نهایی)
     * برای افکت‌های پیوسته مقدار برگشتی «فاز» (۰ تا ۱ در هر دور) است.
     */
    fun progress(fx: SubtitleEffect, timeMs: Long, loop: Boolean): Float {
        val t = if (timeMs < 0L) 0L else timeMs
        if (isContinuous(fx)) return (t % LOOP_PERIOD_MS).toFloat() / LOOP_PERIOD_MS.toFloat()
        val local = if (loop) t % cycleMs(fx) else t
        return (local.toFloat() / introMs(fx).toFloat()).coerceIn(0f, 1f)
    }

    private fun bounceOut(t0: Float): Float {
        var t = t0
        return when {
            t < 1f / 2.75f -> 7.5625f * t * t
            t < 2f / 2.75f -> { t -= 1.5f / 2.75f; 7.5625f * t * t + 0.75f }
            t < 2.5f / 2.75f -> { t -= 2.25f / 2.75f; 7.5625f * t * t + 0.9375f }
            else -> { t -= 2.625f / 2.75f; 7.5625f * t * t + 0.984375f }
        }
    }

    /**
     * [out] = شفافیت، مقیاس X، مقیاس Y، جابه‌جایی X، جابه‌جایی Y، چرخش (درجه).
     * در پایان ورود (kp=1) همه خنثی‌اند.
     *
     * @param kp پیشرفت از [progress]
     * @param index شمارندهٔ تصادفی (برای افکت‌های آشوبی مثل گلیچ)
     * @param clock زمان به میلی‌ثانیه
     * @param dist فاصلهٔ حرکت‌های ورودی به پیکسل
     * @param density ضریب اندازه برای لرزش‌ها و موج (حدود اندازهٔ حروف ÷ ۱۸)
     */
    fun transform(
        fx: SubtitleEffect, kp: Float, index: Int, clock: Long,
        dist: Float, density: Float, out: FloatArray
    ) {
        out[0] = 1f; out[1] = 1f; out[2] = 1f; out[3] = 0f; out[4] = 0f; out[5] = 0f
        val d = dist
        val inv = 1f - kp
        val e = 1f - inv * inv
        when (fx) {
            SubtitleEffect.FADE, SubtitleEffect.TYPEWRITER, SubtitleEffect.WORD_BY_WORD, SubtitleEffect.RAINBOW ->
                out[0] = kp
            SubtitleEffect.KARAOKE -> out[0] = 0.27f + 0.73f * kp
            SubtitleEffect.BLUR_IN -> { out[0] = kp; out[1] = 1.25f - 0.25f * e; out[2] = out[1] }
            SubtitleEffect.ZOOM_IN -> { out[0] = kp; out[1] = 0.3f + 0.7f * e; out[2] = out[1] }
            SubtitleEffect.ZOOM_OUT -> { out[0] = kp; out[1] = 2f - e; out[2] = out[1] }
            SubtitleEffect.SLIDE_UP -> { out[0] = kp; out[4] = d * (1f - e) }
            SubtitleEffect.SLIDE_DOWN -> { out[0] = kp; out[4] = -d * (1f - e) }
            SubtitleEffect.SLIDE_LEFT -> { out[0] = kp; out[3] = -d * (1f - e) }
            SubtitleEffect.SLIDE_RIGHT -> { out[0] = kp; out[3] = d * (1f - e) }
            SubtitleEffect.POP -> {
                val t = kp - 1f
                val s = (t * t * (3.6f * t + 2.6f) + 1f).coerceAtLeast(0f)
                out[0] = (kp * 3f).coerceAtMost(1f); out[1] = s; out[2] = s
            }
            SubtitleEffect.BOUNCE, SubtitleEffect.DROP_SHADOW -> {
                out[0] = (kp * 4f).coerceAtMost(1f); out[4] = -d * (1f - bounceOut(kp))
            }
            SubtitleEffect.ROTATE -> out[5] = when {
                kp < 0.25f -> -18f * (kp / 0.25f)
                kp < 0.65f -> -18f + 36f * ((kp - 0.25f) / 0.4f)
                else -> 18f * (1f - (kp - 0.65f) / 0.35f)
            }
            SubtitleEffect.SHAKE -> out[3] = 5f * density * sin(2.0 * PI * 5.0 * kp).toFloat()
            SubtitleEffect.FLASH -> out[0] = 1f - 0.75f * abs(sin(3.0 * PI * kp).toFloat())
            SubtitleEffect.WAVE -> {
                out[4] = 6f * density * sin(4.0 * PI * kp).toFloat() * inv
                out[5] = 6f * sin(4.0 * PI * kp + PI / 2).toFloat() * inv
            }
            SubtitleEffect.ELASTIC -> {
                val s = 1f - 0.6f * inv * cos(6.0 * PI * kp).toFloat()
                out[1] = s; out[2] = s; out[0] = (kp * 3f).coerceAtMost(1f)
            }
            SubtitleEffect.NEON_GLOW -> out[0] = 0.35f + 0.65f * kp
            SubtitleEffect.SPIN_IN -> { out[0] = kp; out[5] = 360f * (1f - e); out[1] = e; out[2] = e }
            SubtitleEffect.FLIP -> { out[0] = kp; out[1] = e }
            SubtitleEffect.GLITCH -> {
                out[0] = 0.4f + 0.6f * kp
                out[3] = sin(index * 12.9898 + clock / 60.0).toFloat() * 4f * density * inv
            }
            SubtitleEffect.HEARTBEAT -> {
                val s = 1f + 0.28f * abs(sin(4.0 * PI * kp).toFloat()) * inv
                out[1] = s; out[2] = s
            }
            // ---------- افکت‌های حرفه‌ای ----------
            SubtitleEffect.BLOOD_DRIP -> {
                out[0] = (kp * 3f).coerceAtMost(1f)
                out[4] = 4f * density * sin(PI * kp).toFloat()
                out[2] = 1f + 0.12f * sin(PI * kp).toFloat()
            }
            SubtitleEffect.FIRE -> {
                out[0] = 0.55f + 0.45f * kp
                out[2] = 1f + 0.10f * sin(kp * 38.0).toFloat() * inv
            }
            SubtitleEffect.ICE_FROST, SubtitleEffect.SMOKE_FADE -> {
                out[0] = kp; out[1] = 1.2f - 0.2f * e; out[2] = out[1]
            }
            SubtitleEffect.CINEMATIC_SPACING -> { out[0] = kp; out[1] = 1.5f - 0.5f * e }
            SubtitleEffect.GOLD_SHINE, SubtitleEffect.LIGHT_SWEEP ->
                out[0] = 0.6f + 0.4f * abs(sin(3.0 * PI * kp).toFloat()).coerceAtLeast(kp)
            SubtitleEffect.RGB_SPLIT -> {
                out[0] = 0.5f + 0.5f * kp
                out[3] = 5f * density * sin(kp * 36.0).toFloat() * inv
            }
            SubtitleEffect.ELECTRIC -> {
                out[0] = if (kp > 0.5f || (kp * 24f).toInt() % 2 == 0) 1f else 0.35f
                out[3] = 3f * density * sin(kp * 90.0).toFloat() * inv
            }
            SubtitleEffect.NEON_FLICKER, SubtitleEffect.HORROR_FLICKER ->
                out[0] = if (kp >= 0.6f) 1f else if (((kp * 16f).toInt()) % 2 == 0) 1f else 0.12f
            SubtitleEffect.MELT -> { out[0] = 0.15f + 0.85f * kp; out[2] = 1.7f - 0.7f * e; out[1] = 0.92f + 0.08f * e }
            SubtitleEffect.STAMP -> {
                val s = when {
                    kp < 0.45f -> 2.8f - 1.9f * (kp / 0.45f)
                    kp < 0.7f -> 0.9f + 0.15f * ((kp - 0.45f) / 0.25f)
                    else -> 1.05f - 0.05f * ((kp - 0.7f) / 0.3f)
                }
                out[0] = (kp * 5f).coerceAtMost(1f); out[1] = s; out[2] = s; out[5] = -8f * (1f - kp)
            }
            SubtitleEffect.WIPE_RIGHT, SubtitleEffect.REVEAL_CENTER -> {} // با برش انجام می‌شود

            // ---------- افکت‌های متحرک تازه (نسخهٔ دوم) ----------
            // آونگ (پیوسته؛ kp همان فاز است): تاب خوردن حولِ لبهٔ بالای متن
            SubtitleEffect.SWING -> out[5] = 11f * sin(2.0 * PI * kp).toFloat()
            // ژله‌ای: له و کشیده شدنِ میرا
            SubtitleEffect.JELLO -> {
                val s = sin(kp * 6.0 * PI).toFloat() * inv * 0.3f
                out[1] = 1f + s; out[2] = 1f - s; out[0] = (kp * 4f).coerceAtMost(1f)
            }
            // تنفس (پیوسته): بزرگ و کوچک شدن نرم
            SubtitleEffect.BREATHE -> {
                val s = sin(2.0 * PI * kp).toFloat()
                out[1] = 1f + 0.06f * s; out[2] = out[1]
                out[0] = 0.85f + 0.15f * (0.5f + 0.5f * s)
            }
            // پرتاب سریع: از دور و کشیده وارد می‌شود و روی جا می‌نشیند
            SubtitleEffect.WARP_SPEED -> {
                val e3 = 1f - inv * inv * inv
                out[0] = (kp * 4f).coerceAtMost(1f)
                out[3] = d * 3f * (1f - e3)
                out[1] = 1f + 0.6f * (1f - e3)
            }
            // خط دور و پر شدن: خودِ ترسیم در TextFxStatic است؛ اینجا فقط ظهور
            SubtitleEffect.OUTLINE_REVEAL -> out[0] = 0.25f + 0.75f * kp
            // کج‌شدن سه‌بعدی: در بوم با Camera کشیده می‌شود؛ اینجا تقریب دوبعدی برای کیبورد
            SubtitleEffect.TILT_3D -> {
                out[0] = (kp * 3f).coerceAtMost(1f); out[1] = 0.55f + 0.45f * e; out[5] = -7f * (1f - e)
            }
            SubtitleEffect.SPARKLE -> out[0] = (kp * 3f).coerceAtMost(1f)

            // افکتی که در آینده اضافه شود و اینجا حرکت ویژه نداشته باشد: ورود محو (همیشه اثر دیده می‌شود)
            else -> out[0] = 0.25f + 0.75f * kp
        }
    }
}
