package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.BounceInterpolator
import android.view.animation.CycleInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import androidx.annotation.RequiresApi
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * جلوه‌های حرکتی آیکون برنامه در پیام خوش‌آمدگویی.
 *
 * هر بار یکی از «افکت‌های موجود در خود اپلیکیشن» به‌صورت تصادفی انتخاب می‌شود:
 *  - افکت‌های حرکتی: همان فهرست [SubtitleEffect] (لرزش، پرش، چرخش، ضربان، گلیچ، رنگین‌کمان، …)
 *    به‌جز افکت‌هایی که مخصوص متن‌اند (تایپ‌رایتر، کلمه‌به‌کلمه، کارائوکه).
 *  - جلوهٔ رنگی: گاهی یکی از فیلترهای رنگی [PhotoFilters] هم روی آیکون می‌نشیند.
 * آیکون در تمام مدت کم‌شفاف ([BASE_ALPHA]) نمایش داده می‌شود.
 */
object WelcomeIconEffects {

    /** شفافیت پایهٔ آیکون: کم‌شفاف. */
    const val BASE_ALPHA = 0.6f

    private val TEXT_ONLY = setOf(
        SubtitleEffect.NONE,
        SubtitleEffect.TYPEWRITER,
        SubtitleEffect.WORD_BY_WORD,
        SubtitleEffect.KARAOKE
    )

    /** افکت‌هایی که خودشان فیلتر رنگ را مدیریت می‌کنند؛ فیلتر رنگی تصادفی رویشان نمی‌نشیند. */
    private val OWN_COLOR = setOf(
        SubtitleEffect.NEON_GLOW,
        SubtitleEffect.RAINBOW,
        SubtitleEffect.GLITCH,
        SubtitleEffect.BLOOD_DRIP,
        SubtitleEffect.FIRE,
        SubtitleEffect.ICE_FROST,
        SubtitleEffect.GOLD_SHINE,
        SubtitleEffect.RGB_SPLIT,
        SubtitleEffect.ELECTRIC,
        SubtitleEffect.NEON_FLICKER,
        SubtitleEffect.LIGHT_SWEEP,
        SubtitleEffect.SPARKLE
    )

    private val SKIPPED_FILTERS = setOf("none", "invert", "bw_hard")

    /** همهٔ افکت‌های متحرکِ فهرست مرکزی ([TextEffectCatalog]) به‌جز افکت‌های مخصوص متن؛ خودکار با فهرست هماهنگ است. */
    fun candidates(): List<SubtitleEffect> =
        TextEffectCatalog.motion().filter { it !in TEXT_ONLY }

    fun usesOwnColor(fx: SubtitleEffect): Boolean = fx in OWN_COLOR

    fun randomFilter(): PhotoFilter =
        PhotoFilters.all.filter { it.id !in SKIPPED_FILTERS }.random()

    // ------------------------------------------------------------------------------
    // بازنشانی و ساخت انیمیشن
    // ------------------------------------------------------------------------------

    fun reset(v: View, baseAlpha: Float = BASE_ALPHA) {
        v.alpha = baseAlpha
        v.scaleX = 1f
        v.scaleY = 1f
        v.translationX = 0f
        v.translationY = 0f
        v.rotation = 0f
        v.rotationX = 0f
        v.rotationY = 0f
        v.clipBounds = null
        clearFilter(v)
        if (Build.VERSION.SDK_INT >= 31) clearRenderEffect(v)
    }

    @RequiresApi(31)
    private fun clearRenderEffect(v: View) {
        v.setRenderEffect(null)
    }

    /** فیلتر رنگی روی هر View: برای تصویر با colorFilter، برای بقیه (مثل متن) با paint لایه. */
    fun setFilter(v: View, f: ColorMatrixColorFilter) {
        if (v is ImageView) {
            v.colorFilter = f
        } else {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = f })
        }
    }

    fun clearFilter(v: View) {
        if (v is ImageView) {
            v.clearColorFilter()
        } else if (v.layerType != View.LAYER_TYPE_NONE) {
            v.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    }

    private fun dp(v: View, value: Float): Float = value * v.resources.displayMetrics.density

    /** یک دور (حدود ۱ ثانیه) از افکت انتخاب‌شده را می‌سازد. */
    fun build(v: View, fx: SubtitleEffect, baseAlpha: Float = BASE_ALPHA): Animator {
        v.cameraDistance = 9000f * v.resources.displayMetrics.density
        val dist = dp(v, 110f)
        val a = baseAlpha

        return when (fx) {
            SubtitleEffect.FADE -> together(
                1000,
                fadeIn(v, baseAlpha)
            )

            SubtitleEffect.ZOOM_IN -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.SCALE_X, 0.3f, 1f),
                ofF(v, View.SCALE_Y, 0.3f, 1f),
                interpolator = DecelerateInterpolator()
            )

            SubtitleEffect.SLIDE_UP -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.TRANSLATION_Y, dist, 0f),
                interpolator = DecelerateInterpolator(1.6f)
            )

            SubtitleEffect.SLIDE_DOWN -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.TRANSLATION_Y, -dist, 0f),
                interpolator = DecelerateInterpolator(1.6f)
            )

            SubtitleEffect.SLIDE_LEFT -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.TRANSLATION_X, -dist, 0f),
                interpolator = DecelerateInterpolator(1.6f)
            )

            SubtitleEffect.SLIDE_RIGHT -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.TRANSLATION_X, dist, 0f),
                interpolator = DecelerateInterpolator(1.6f)
            )

            SubtitleEffect.POP -> together(
                800,
                fadeIn(v, baseAlpha),
                ofF(v, View.SCALE_X, 0f, 1f),
                ofF(v, View.SCALE_Y, 0f, 1f),
                interpolator = OvershootInterpolator(2.6f)
            )

            SubtitleEffect.BOUNCE -> together(
                1200,
                ofF(v, View.TRANSLATION_Y, -dist * 0.8f, 0f),
                interpolator = BounceInterpolator()
            )

            SubtitleEffect.ROTATE -> {
                val h = PropertyValuesHolder.ofKeyframe(
                    View.ROTATION,
                    android.animation.Keyframe.ofFloat(0f, 0f),
                    android.animation.Keyframe.ofFloat(0.25f, -18f),
                    android.animation.Keyframe.ofFloat(0.65f, 18f),
                    android.animation.Keyframe.ofFloat(1f, 0f)
                )
                ObjectAnimator.ofPropertyValuesHolder(v, h).apply { duration = 1000 }
            }

            SubtitleEffect.SHAKE -> ObjectAnimator.ofFloat(
                v, View.TRANSLATION_X, 0f, dp(v, 14f)
            ).apply {
                duration = 900
                interpolator = CycleInterpolator(5f)
            }

            SubtitleEffect.FLASH -> {
                val h = PropertyValuesHolder.ofKeyframe(
                    View.ALPHA,
                    android.animation.Keyframe.ofFloat(0f, a),
                    android.animation.Keyframe.ofFloat(0.15f, 0.9f),
                    android.animation.Keyframe.ofFloat(0.3f, 0.2f),
                    android.animation.Keyframe.ofFloat(0.5f, 0.9f),
                    android.animation.Keyframe.ofFloat(0.7f, 0.25f),
                    android.animation.Keyframe.ofFloat(1f, a)
                )
                ObjectAnimator.ofPropertyValuesHolder(v, h).apply { duration = 1000 }
            }

            SubtitleEffect.BLUR_IN -> blurIn(v, baseAlpha)

            SubtitleEffect.WAVE -> {
                val amp = dp(v, 12f)
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1400
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        val t = it.animatedValue as Float
                        v.translationY = amp * sin(2.0 * PI * 2.0 * t).toFloat()
                        v.rotation = 6f * sin(2.0 * PI * 2.0 * t + PI / 2).toFloat()
                    }
                    addListener(onEnd { v.translationY = 0f; v.rotation = 0f })
                }
            }

            SubtitleEffect.ELASTIC -> together(
                1200,
                ofF(v, View.SCALE_X, 0.4f, 1f),
                ofF(v, View.SCALE_Y, 1.5f, 1f),
                interpolator = ElasticInterpolator(0.4f)
            )

            SubtitleEffect.NEON_GLOW -> ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1300
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val g = sin(PI * 2.0 * t).let { s -> (s * s).toFloat() }
                    val m = ColorMatrix().apply { setSaturation(1f + 0.9f * g) }
                    val off = 80f * g
                    m.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1f, 0f, 0f, 0f, off,
                                0f, 1f, 0f, 0f, off,
                                0f, 0f, 1f, 0f, off,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                    setFilter(v, ColorMatrixColorFilter(m))
                    v.alpha = a + 0.3f * g
                    val s2 = 1f + 0.08f * g
                    v.scaleX = s2
                    v.scaleY = s2
                }
                addListener(onEnd { clearFilter(v); v.alpha = a; v.scaleX = 1f; v.scaleY = 1f })
            }

            SubtitleEffect.ZOOM_OUT -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.SCALE_X, 2.2f, 1f),
                ofF(v, View.SCALE_Y, 2.2f, 1f),
                interpolator = DecelerateInterpolator()
            )

            SubtitleEffect.SPIN_IN -> together(
                1100,
                fadeIn(v, baseAlpha),
                ofF(v, View.ROTATION, -360f, 0f),
                ofF(v, View.SCALE_X, 0f, 1f),
                ofF(v, View.SCALE_Y, 0f, 1f),
                interpolator = DecelerateInterpolator(1.4f)
            )

            SubtitleEffect.FLIP -> together(
                1100,
                ofF(v, View.ROTATION_Y, 0f, 360f),
                interpolator = DecelerateInterpolator(1.2f)
            )

            SubtitleEffect.WIPE_RIGHT -> ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1000
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val w = v.width.coerceAtLeast(1)
                    val h = v.height.coerceAtLeast(1)
                    // پرده از راست به چپ باز می‌شود
                    v.clipBounds = Rect(w - (w * t).toInt(), 0, w, h)
                }
                addListener(onEnd { v.clipBounds = null })
            }

            SubtitleEffect.GLITCH -> glitch(v, baseAlpha)

            SubtitleEffect.RAINBOW -> ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 1400
                interpolator = LinearInterpolator()
                addUpdateListener {
                    setFilter(v, ColorMatrixColorFilter(hueMatrix(it.animatedValue as Float)))
                }
                addListener(onEnd { clearFilter(v) })
            }

            SubtitleEffect.DROP_SHADOW -> {
                val drop = ObjectAnimator.ofFloat(v, View.TRANSLATION_Y, -dist, 0f).apply {
                    duration = 520
                    interpolator = AccelerateInterpolator(1.5f)
                }
                val squash = together(
                    420,
                    ofF(v, View.SCALE_X, 1.18f, 1f),
                    ofF(v, View.SCALE_Y, 0.8f, 1f),
                    interpolator = OvershootInterpolator(2f)
                )
                AnimatorSet().apply { playSequentially(drop, squash) }
            }

            SubtitleEffect.HEARTBEAT -> {
                fun beat(prop: android.util.Property<View, Float>) =
                    ObjectAnimator.ofPropertyValuesHolder(
                        v,
                        PropertyValuesHolder.ofKeyframe(
                            prop,
                            android.animation.Keyframe.ofFloat(0f, 1f),
                            android.animation.Keyframe.ofFloat(0.15f, 1.2f),
                            android.animation.Keyframe.ofFloat(0.3f, 1f),
                            android.animation.Keyframe.ofFloat(0.45f, 1.14f),
                            android.animation.Keyframe.ofFloat(0.65f, 1f),
                            android.animation.Keyframe.ofFloat(1f, 1f)
                        )
                    ).apply { duration = 1100 }
                AnimatorSet().apply { playTogether(beat(View.SCALE_X), beat(View.SCALE_Y)) }
            }

            // ---------- افکت‌های حرفه‌ای تازه ----------
            SubtitleEffect.BLOOD_DRIP -> bloodDrip(v, baseAlpha)

            SubtitleEffect.FIRE -> fire(v, baseAlpha)

            SubtitleEffect.ICE_FROST -> AnimatorSet().apply {
                playTogether(blurIn(v, baseAlpha), tintPulse(v, 1100) { t ->
                    val k = 1f - t
                    tint(1f - 0.3f * k, 1f - 0.05f * k, 1f + 0.15f * k)
                })
            }

            SubtitleEffect.CINEMATIC_SPACING -> together(
                1100,
                fadeIn(v, baseAlpha),
                ofF(v, View.SCALE_X, 1.45f, 1f),
                interpolator = DecelerateInterpolator(1.5f)
            )

            SubtitleEffect.GOLD_SHINE -> tintPulse(v, 1400) { t ->
                val k = (0.5f + 0.5f * sin(4.0 * PI * t).toFloat()) * (1f - t * 0.6f)
                ColorMatrix(
                    floatArrayOf(
                        1f + 0.1f * k, 0f, 0f, 0f, 40f * k,
                        0f, 1f - 0.1f * k, 0f, 0f, 25f * k,
                        0f, 0f, 1f - 0.55f * k, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }

            SubtitleEffect.RGB_SPLIT -> rgbSplit(v, baseAlpha)

            SubtitleEffect.ELECTRIC -> electric(v, baseAlpha)

            SubtitleEffect.NEON_FLICKER -> flicker(v, baseAlpha, neon = true)

            SubtitleEffect.LIGHT_SWEEP -> tintPulse(v, 1100) { t ->
                val k = sin(PI * t).toFloat().let { it * it }
                val off = 110f * k
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, off,
                        0f, 1f, 0f, 0f, off,
                        0f, 0f, 1f, 0f, off,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }

            SubtitleEffect.MELT -> melt(v, baseAlpha)

            SubtitleEffect.HORROR_FLICKER -> flicker(v, baseAlpha, neon = false)

            SubtitleEffect.SMOKE_FADE -> if (Build.VERSION.SDK_INT < 31) {
                together(
                    1100,
                    fadeIn(v, baseAlpha),
                    ofF(v, View.SCALE_X, 1.2f, 1f),
                    ofF(v, View.SCALE_Y, 1.2f, 1f)
                )
            } else {
                AnimatorSet().apply {
                    playTogether(
                        blurIn31(v, baseAlpha),
                        ofF(v, View.SCALE_X, 1.15f, 1f),
                        ofF(v, View.SCALE_Y, 1.15f, 1f)
                    )
                }
            }

            SubtitleEffect.STAMP -> {
                fun k(prop: android.util.Property<View, Float>) = ObjectAnimator.ofPropertyValuesHolder(
                    v,
                    PropertyValuesHolder.ofKeyframe(
                        prop,
                        android.animation.Keyframe.ofFloat(0f, 2.8f),
                        android.animation.Keyframe.ofFloat(0.45f, 0.9f),
                        android.animation.Keyframe.ofFloat(0.7f, 1.05f),
                        android.animation.Keyframe.ofFloat(1f, 1f)
                    )
                ).apply { duration = 700 }
                AnimatorSet().apply {
                    playTogether(
                        k(View.SCALE_X), k(View.SCALE_Y),
                        ObjectAnimator.ofFloat(v, View.ROTATION, -8f, 0f).apply { duration = 700 },
                        ObjectAnimator.ofFloat(v, View.ALPHA, 0f, baseAlpha).apply { duration = 220 }
                    )
                }
            }

            // ---------- افکت‌های متحرک تازه (نسخهٔ دوم) ----------
            SubtitleEffect.SWING -> {
                // آونگ: تاب خوردن میرا حولِ لبهٔ بالای View
                val h = PropertyValuesHolder.ofKeyframe(
                    View.ROTATION,
                    android.animation.Keyframe.ofFloat(0f, -14f),
                    android.animation.Keyframe.ofFloat(0.25f, 12f),
                    android.animation.Keyframe.ofFloat(0.5f, -8f),
                    android.animation.Keyframe.ofFloat(0.75f, 4f),
                    android.animation.Keyframe.ofFloat(1f, 0f)
                )
                ObjectAnimator.ofPropertyValuesHolder(v, h).apply {
                    duration = 1300
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationStart(animation: Animator) {
                            v.pivotX = v.width / 2f
                            v.pivotY = 0f
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            v.rotation = 0f
                            restorePivot(v)
                        }
                    })
                }
            }

            SubtitleEffect.JELLO -> {
                fun wob(prop: android.util.Property<View, Float>, s: Float) = ObjectAnimator.ofPropertyValuesHolder(
                    v,
                    PropertyValuesHolder.ofKeyframe(
                        prop,
                        android.animation.Keyframe.ofFloat(0f, 1f - 0.4f * s),
                        android.animation.Keyframe.ofFloat(0.2f, 1f + 0.26f * s),
                        android.animation.Keyframe.ofFloat(0.4f, 1f - 0.18f * s),
                        android.animation.Keyframe.ofFloat(0.6f, 1f + 0.1f * s),
                        android.animation.Keyframe.ofFloat(0.8f, 1f - 0.04f * s),
                        android.animation.Keyframe.ofFloat(1f, 1f)
                    )
                ).apply { duration = 1000 }
                AnimatorSet().apply { playTogether(wob(View.SCALE_X, 1f), wob(View.SCALE_Y, -1f)) }
            }

            SubtitleEffect.BREATHE -> ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2400
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val s = sin(2.0 * PI * 2.0 * t).toFloat()
                    val sc = 1f + 0.07f * s
                    v.scaleX = sc
                    v.scaleY = sc
                    v.alpha = a * (0.82f + 0.18f * (0.5f + 0.5f * s))
                }
                addListener(onEnd { v.scaleX = 1f; v.scaleY = 1f; v.alpha = a })
            }

            SubtitleEffect.WARP_SPEED -> together(
                700,
                fadeIn(v, baseAlpha),
                ofF(v, View.TRANSLATION_X, dist * 3f, 0f),
                ofF(v, View.SCALE_X, 1.6f, 1f),
                interpolator = DecelerateInterpolator(2.2f)
            )

            SubtitleEffect.REVEAL_CENTER -> ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val w = v.width.coerceAtLeast(1)
                    val h = v.height.coerceAtLeast(1)
                    val half = (w * t / 2f).toInt()
                    v.clipBounds = Rect(w / 2 - half, 0, w / 2 + half, h)
                }
                addListener(onEnd { v.clipBounds = null })
            }

            // خط دورِ حروف روی View ممکن نیست؛ نسخهٔ معادل: از کم‌رنگ و کمی بزرگ‌تر روی جا می‌نشیند
            SubtitleEffect.OUTLINE_REVEAL -> together(
                1100,
                ObjectAnimator.ofFloat(v, View.ALPHA, baseAlpha * 0.2f, baseAlpha),
                ofF(v, View.SCALE_X, 1.1f, 1f),
                ofF(v, View.SCALE_Y, 1.1f, 1f),
                interpolator = DecelerateInterpolator(1.4f)
            )

            SubtitleEffect.TILT_3D -> together(
                1000,
                fadeIn(v, baseAlpha),
                ofF(v, View.ROTATION_X, 60f, 0f),
                ofF(v, View.ROTATION_Y, -40f, 0f),
                interpolator = DecelerateInterpolator(1.4f)
            )

            SubtitleEffect.SPARKLE -> tintPulse(v, 1500) { t ->
                val k = kotlin.math.abs(sin(6.0 * PI * t)).toFloat() * (1f - t)
                val off = 120f * k
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, off,
                        0f, 1f, 0f, 0f, off * 0.85f,
                        0f, 0f, 1f, 0f, off * 0.4f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }

            // افکتی که در آینده به فهرست مرکزی اضافه شود و اینجا انیمیشن ویژه نداشته باشد: ورود محو
            else -> together(900, fadeIn(v, baseAlpha))
        }
    }

    // ------------------------------------------------------------------------------
    // ساخت افکت‌های حرفه‌ای تازه
    // ------------------------------------------------------------------------------

    private fun tint(r: Float, g: Float, b: Float, rOff: Float = 0f, gOff: Float = 0f, bOff: Float = 0f) =
        ColorMatrix(
            floatArrayOf(
                r, 0f, 0f, 0f, rOff,
                0f, g, 0f, 0f, gOff,
                0f, 0f, b, 0f, bOff,
                0f, 0f, 0f, 1f, 0f
            )
        )

    /** انیمیشن رنگی: در هر فریم ماتریس رنگ از روی پیشرفت (۰ تا ۱) ساخته می‌شود و در پایان پاک می‌شود. */
    private fun tintPulse(v: View, durationMs: Long, matrixAt: (Float) -> ColorMatrix): ValueAnimator =
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { setFilter(v, ColorMatrixColorFilter(matrixAt(it.animatedValue as Float))) }
            addListener(onEnd { clearFilter(v) })
        }

    private fun restorePivot(v: View) {
        v.pivotX = v.width / 2f
        v.pivotY = v.height / 2f
    }

    /** چکیدن خون: متن به سرخیِ خون می‌رود و مثل مایع کمی به پایین کشیده می‌شود. */
    private fun bloodDrip(v: View, base: Float): Animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        interpolator = LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            val k = (t * 3f).coerceAtMost(1f) * (1f - ((t - 0.7f) / 0.3f).coerceIn(0f, 1f))
            setFilter(v, ColorMatrixColorFilter(tint(1f + 0.25f * k, 1f - 0.88f * k, 1f - 0.88f * k)))
            val s = sin(PI * t).toFloat()
            v.pivotY = 0f
            v.scaleY = 1f + 0.09f * s
            v.translationY = dp(v, 3f) * s
        }
        addListener(onEnd { clearFilter(v); v.scaleY = 1f; v.translationY = 0f; restorePivot(v) })
    }

    /** آتش‌گرفتن: رنگ گرم زرد/نارنجی/قرمز و لرزش شعله‌ای از پایین. */
    private fun fire(v: View, base: Float): Animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        interpolator = LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            val k = sin(PI * t).toFloat()
            setFilter(v, ColorMatrixColorFilter(tint(1f + 0.15f * k, 1f - 0.45f * k, 1f - 0.85f * k)))
            v.pivotY = v.height.toFloat()
            v.scaleY = 1f + 0.06f * sin(t * 42.0).toFloat() * (1f - t)
            v.alpha = base * (0.85f + 0.15f * k)
        }
        addListener(onEnd { clearFilter(v); v.scaleY = 1f; v.alpha = base; restorePivot(v) })
    }

    private fun rgbSplit(v: View, base: Float): Animator {
        val swap = PhotoFilters.byId("swap_rb")
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                v.translationX = dp(v, 9f) * (1f - t) * sin(t * 38.0).toFloat()
                if (t < 0.5f && ((t * 14f).toInt() % 3 == 0)) setFilter(v, ColorMatrixColorFilter(swap.toMatrix()))
                else clearFilter(v)
            }
            addListener(onEnd { reset(v, base) })
        }
    }

    private fun electric(v: View, base: Float): Animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900
        interpolator = LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            val on = t > 0.5f || ((t * 24f).toInt() % 2 == 0)
            v.alpha = if (on) base else base * 0.35f
            v.translationX = dp(v, 3f) * (1f - t) * sin(t * 90.0).toFloat()
            val k = (1f - t).coerceIn(0f, 1f)
            setFilter(v, ColorMatrixColorFilter(tint(1f - 0.25f * k, 1f + 0.05f * k, 1f + 0.25f * k, 0f, 25f * k, 60f * k)))
        }
        addListener(onEnd { reset(v, base) })
    }

    /** سوسو زدن: نئونی (روشن/خاموش با درخشش) یا ترسناک (قطع‌ووصل). */
    private fun flicker(v: View, base: Float, neon: Boolean): Animator {
        val low = if (neon) 0.12f else 0.04f
        val h = PropertyValuesHolder.ofKeyframe(
            View.ALPHA,
            android.animation.Keyframe.ofFloat(0f, low),
            android.animation.Keyframe.ofFloat(0.10f, base),
            android.animation.Keyframe.ofFloat(0.18f, low),
            android.animation.Keyframe.ofFloat(0.30f, base),
            android.animation.Keyframe.ofFloat(0.38f, if (neon) 0.45f else low),
            android.animation.Keyframe.ofFloat(0.52f, base),
            android.animation.Keyframe.ofFloat(0.60f, if (neon) base else 0.5f),
            android.animation.Keyframe.ofFloat(1f, base)
        )
        val alpha = ObjectAnimator.ofPropertyValuesHolder(v, h).apply { duration = if (neon) 900 else 1200 }
        if (!neon) return alpha
        val glow = tintPulse(v, 900) { t ->
            val k = sin(PI * t).toFloat()
            val m = ColorMatrix().apply { setSaturation(1f + 0.9f * k) }
            m.postConcat(tint(1f, 1f, 1f, 45f * k, 45f * k, 45f * k))
            m
        }
        return AnimatorSet().apply { playTogether(alpha, glow) }
    }

    /** ذوب‌شدن: از بالا کشیده و محو شروع می‌شود و روی جایش می‌نشیند. */
    private fun melt(v: View, base: Float): Animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        interpolator = DecelerateInterpolator(1.5f)
        addUpdateListener {
            val t = it.animatedValue as Float
            v.pivotY = 0f
            v.scaleY = 1.7f - 0.7f * t
            v.scaleX = 0.92f + 0.08f * t
            v.alpha = base * (0.1f + 0.9f * t)
        }
        addListener(onEnd { v.scaleX = 1f; v.scaleY = 1f; v.alpha = base; restorePivot(v) })
    }

    // ------------------------------------------------------------------------------
    // ابزارهای کمکی
    // ------------------------------------------------------------------------------

    private fun ofF(v: View, prop: android.util.Property<View, Float>, from: Float, to: Float): Animator =
        ObjectAnimator.ofFloat(v, prop, from, to)

    private fun fadeIn(v: View, base: Float): Animator =
        ObjectAnimator.ofFloat(v, View.ALPHA, 0f, base)

    private fun together(
        durationMs: Long,
        vararg parts: Animator,
        interpolator: Interpolator = DecelerateInterpolator()
    ): AnimatorSet = AnimatorSet().apply {
        playTogether(*parts)
        duration = durationMs
        this.interpolator = interpolator
    }

    private fun onEnd(block: () -> Unit) = object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            block()
        }
    }

    private fun blurIn(v: View, base: Float): Animator {
        if (Build.VERSION.SDK_INT < 31) {
            // اندروید ۱۱ و پایین‌تر: نسخهٔ جایگزین (محو شدن + کمی بزرگ‌نمایی)
            return together(
                1000,
                fadeIn(v, base),
                ofF(v, View.SCALE_X, 1.2f, 1f),
                ofF(v, View.SCALE_Y, 1.2f, 1f)
            )
        }
        return blurIn31(v, base)
    }

    @RequiresApi(31)
    private fun blurIn31(v: View, base: Float): Animator =
        ValueAnimator.ofFloat(28f, 0.01f).apply {
            duration = 1100
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val r = it.animatedValue as Float
                v.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                v.alpha = base * (1f - r / 40f)
            }
            addListener(onEnd { v.setRenderEffect(null); v.alpha = base })
        }

    private fun glitch(v: View, base: Float): Animator {
        val steps = 14
        val swap = PhotoFilters.byId("swap_rb")
        var last = -1
        return ValueAnimator.ofInt(0, steps).apply {
            duration = 800
            interpolator = LinearInterpolator()
            addUpdateListener {
                val s = it.animatedValue as Int
                if (s == last) return@addUpdateListener
                last = s
                if (s >= steps) {
                    reset(v, base)
                    return@addUpdateListener
                }
                v.translationX = Random.nextFloat().times(2f).minus(1f) * dp(v, 12f)
                v.scaleX = 0.94f + Random.nextFloat() * 0.16f
                v.alpha = 0.3f + Random.nextFloat() * 0.5f
                if (Random.nextInt(3) == 0) setFilter(v, ColorMatrixColorFilter(swap.toMatrix()))
                else clearFilter(v)
            }
            addListener(onEnd { reset(v, base) })
        }
    }

    private fun hueMatrix(deg: Float): ColorMatrix {
        val rad = Math.toRadians(deg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val lr = 0.213f
        val lg = 0.715f
        val lb = 0.072f
        return ColorMatrix(
            floatArrayOf(
                lr + c * (1 - lr) + s * (-lr), lg + c * (-lg) + s * (-lg), lb + c * (-lb) + s * (1 - lb), 0f, 0f,
                lr + c * (-lr) + s * 0.143f, lg + c * (1 - lg) + s * 0.14f, lb + c * (-lb) + s * (-0.283f), 0f, 0f,
                lr + c * (-lr) + s * (-(1 - lr)), lg + c * (-lg) + s * lg, lb + c * (1 - lb) + s * lb, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    /** منحنی کشسان/فنری (elastic-out). */
    private class ElasticInterpolator(private val period: Float) : Interpolator {
        override fun getInterpolation(t: Float): Float {
            if (t <= 0f) return 0f
            if (t >= 1f) return 1f
            val s = period / 4f
            return (2.0.pow(-10.0 * t) * sin((t - s) * (2.0 * PI) / period) + 1.0).toFloat()
        }
    }
}

/**
 * مجری پشت‌سرهم افکت‌ها روی آیکون: هر دور یک افکت تصادفی (بدون تکرار پشت‌سرهم)،
 * تا وقتی [stop] صدا زده شود. اگر کاربر انیمیشن‌های سیستم را خاموش کرده باشد، آیکون ثابت می‌ماند.
 */
class WelcomeIconAnimator(private val icon: ImageView) {

    private val handler = Handler(Looper.getMainLooper())
    private var current: Animator? = null
    private var running = false
    private var lastEffect: SubtitleEffect? = null

    private val nextRunnable = Runnable { nextCycle() }

    fun start() {
        if (running) return
        running = true
        WelcomeIconEffects.reset(icon)
        if (!animationsEnabled(icon.context)) return
        nextCycle()
    }

    fun stop() {
        running = false
        handler.removeCallbacks(nextRunnable)
        current?.let { it.removeAllListeners(); it.cancel() }
        current = null
        WelcomeIconEffects.reset(icon)
    }

    private fun nextCycle() {
        if (!running) return
        val pool = WelcomeIconEffects.candidates().filter { it != lastEffect }
        val fx = pool.random()
        lastEffect = fx

        WelcomeIconEffects.reset(icon)
        if (!WelcomeIconEffects.usesOwnColor(fx) && Random.nextBoolean()) {
            icon.colorFilter = ColorMatrixColorFilter(WelcomeIconEffects.randomFilter().toMatrix())
        }

        val anim = WelcomeIconEffects.build(icon, fx)
        anim.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled && running) handler.postDelayed(nextRunnable, 200L)
            }
        })
        current = anim
        anim.start()
    }

    private fun animationsEnabled(context: Context): Boolean = try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (_: Exception) {
        true
    }
}
