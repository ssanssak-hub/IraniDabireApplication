package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.animation.LinearInterpolator
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/**
 * افکت‌های زیرنویسِ خود اپلیکیشن ([SubtitleEffect]) برای سه جملهٔ پیام خوش‌آمدگویی.
 *
 * به هر جمله یک افکت تصادفیِ متفاوت از دو جملهٔ دیگر داده می‌شود. افکت‌های متنی
 * (تایپ‌رایتر، کلمه‌به‌کلمه، کارائوکه) اینجا ساخته می‌شوند و بقیه از [WelcomeIconEffects] می‌آیند.
 * همهٔ افکت‌ها در پایان متن را کامل و خوانا (بدون شفافیت کم) روی صفحه می‌گذارند.
 */
object WelcomeTextEffects {

    /** همهٔ افکت‌های متحرکِ فهرست مرکزی ([TextEffectCatalog])؛ هر افکتی که اضافه یا کم شود خودکار اعمال می‌شود. */
    fun pool(): List<SubtitleEffect> = TextEffectCatalog.motion()

    /** [count] افکت تصادفیِ غیرتکراری. */
    fun pickDistinct(count: Int): List<SubtitleEffect> = pool().shuffled().take(count)

    /** افکت [fx] را روی خطِ متنی [tv] می‌سازد (انیمیشن هنوز شروع نشده است). */
    fun build(tv: TextView, fx: SubtitleEffect): Animator = when (fx) {
        SubtitleEffect.TYPEWRITER -> typewriter(tv)
        SubtitleEffect.WORD_BY_WORD -> wordByWord(tv)
        SubtitleEffect.KARAOKE -> karaoke(tv)
        else -> WelcomeIconEffects.build(tv, fx, 1f)
    }

    // ------------------------------------------------------------------------------

    private fun onEnd(block: () -> Unit) = object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            block()
        }
    }

    /** برای جلوگیری از شکستن جفت‌نویسه‌ها (مثل ایموجی) وسطشان. */
    private fun safeIndex(full: String, n: Int): Int {
        var k = n.coerceIn(0, full.length)
        while (k in 1 until full.length && Character.isLowSurrogate(full[k])) k++
        return k
    }

    /** نویسه‌های بعد از [n] نامرئی می‌شوند (ترازبندی و اندازهٔ متن تغییر نمی‌کند). */
    private fun showFirst(tv: TextView, full: String, n: Int) {
        if (n >= full.length) {
            tv.text = full
        } else {
            val sp = SpannableString(full)
            sp.setSpan(ForegroundColorSpan(Color.TRANSPARENT), n, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            tv.text = sp
        }
    }

    private fun typewriter(tv: TextView): Animator {
        val full = tv.text.toString()
        return ValueAnimator.ofInt(0, full.length).apply {
            duration = (full.length * 45L).coerceIn(700L, 1800L)
            interpolator = LinearInterpolator()
            addUpdateListener { showFirst(tv, full, safeIndex(full, it.animatedValue as Int)) }
            addListener(onEnd { tv.text = full })
        }
    }

    private fun wordByWord(tv: TextView): Animator {
        val full = tv.text.toString()
        val ends = ArrayList<Int>()
        var i = 0
        while (i < full.length) {
            while (i < full.length && full[i] == ' ') i++
            if (i >= full.length) break
            while (i < full.length && full[i] != ' ') i++
            ends.add(i)
        }
        if (ends.isEmpty()) return typewriter(tv)
        return ValueAnimator.ofInt(0, ends.size).apply {
            duration = (ends.size * 260L).coerceIn(700L, 2000L)
            interpolator = LinearInterpolator()
            addUpdateListener {
                val k = it.animatedValue as Int
                showFirst(tv, full, if (k <= 0) 0 else ends[(k - 1).coerceAtMost(ends.size - 1)])
            }
            addListener(onEnd { tv.text = full })
        }
    }

    private fun karaoke(tv: TextView): Animator {
        val full = tv.text.toString()
        val dim = ColorUtils.setAlphaComponent(tv.currentTextColor, 70)
        return ValueAnimator.ofInt(0, full.length).apply {
            duration = (full.length * 50L).coerceIn(900L, 2200L)
            interpolator = LinearInterpolator()
            addUpdateListener {
                val n = safeIndex(full, it.animatedValue as Int)
                if (n >= full.length) {
                    tv.text = full
                } else {
                    val sp = SpannableString(full)
                    sp.setSpan(ForegroundColorSpan(dim), n, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    tv.text = sp
                }
            }
            addListener(onEnd { tv.text = full })
        }
    }
}
