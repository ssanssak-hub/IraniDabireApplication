package com.example.persianfontkeyboard.onboarding

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.TextSettings
import com.example.persianfontkeyboard.WelcomeFonts

/**
 * ظاهر متنِ تور بر پایهٔ «تنظیمات متن» برنامه: فونتِ کاربر (اگر فونتی افزوده/انتخاب کرده)،
 * رنگ متن، اندازه (نسبت به اندازهٔ پیش‌فرض)، ضخیم/کج، فاصلهٔ حروف و خطوط، سایه و تراز.
 * (رنگ‌های کارت و پس‌زمینه‌ها از «تم اپلیکیشن» می‌آید.) با خاموش‌کردن «هماهنگی با تنظیمات متن»
 * این کلاس null برمی‌گرداند و ظاهر ساده به کار می‌رود.
 */
object OnboardingTextStyle {

    class Style(
        val typeface: Typeface,
        val color: Int,
        val bold: Boolean,
        val italic: Boolean,
        val letterSpacing: Float,
        val lineMult: Float,
        val hGravity: Int,
        val shadow: Boolean,
        val shadowRadius: Float,
        val shadowDx: Float,
        val shadowDy: Float,
        val shadowColor: Int,
        val sizeFactor: Float
    )

    fun load(ctx: Context): Style? {
        if (!OnboardingSettings.followText(ctx)) return null
        return try {
            val s = TextSettings.load(ctx)
            Style(
                typeface = WelcomeFonts.userTypeface(ctx),
                color = TextColorManager.getColor(ctx),
                bold = s.bold,
                italic = s.italic,
                letterSpacing = s.letterSpacing,
                lineMult = s.lineSpacingMult,
                hGravity = when (s.alignment) {
                    1 -> Gravity.CENTER_HORIZONTAL
                    2 -> Gravity.LEFT
                    else -> Gravity.START
                },
                shadow = s.shadow,
                shadowRadius = s.shadowRadius.coerceAtMost(6f),
                shadowDx = s.shadowDx.coerceIn(-3f, 3f),
                shadowDy = s.shadowDy.coerceIn(-3f, 3f),
                shadowColor = s.shadowColor,
                sizeFactor = (s.textSizeSp / 24f).coerceIn(0.85f, 1.35f)
            )
        } catch (_: Exception) {
            null
        }
    }

    /** رنگ اصلی متن: رنگ «تنظیمات متن» یا [fallback] (رنگ تم). */
    fun color(st: Style?, fallback: Int): Int = st?.color ?: fallback

    /** فونت، اندازه و سبک را روی [tv] می‌گذارد؛ [baseSp] اندازهٔ پایه است که در ضریب اندازه ضرب می‌شود. */
    fun apply(tv: TextView, st: Style?, baseSp: Float, bold: Boolean = false, align: Boolean = true) {
        if (st == null) {
            tv.textSize = baseSp
            if (bold) tv.typeface = Typeface.DEFAULT_BOLD
            return
        }
        tv.textSize = baseSp * st.sizeFactor
        val b = bold || st.bold
        val style = when {
            b && st.italic -> Typeface.BOLD_ITALIC
            b -> Typeface.BOLD
            st.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        tv.setTypeface(st.typeface, style)
        tv.letterSpacing = st.letterSpacing
        tv.setLineSpacing(0f, st.lineMult.coerceAtLeast(1.15f))
        if (st.shadow) tv.setShadowLayer(st.shadowRadius.coerceAtLeast(0.01f), st.shadowDx, st.shadowDy, st.shadowColor)
        if (align) tv.gravity = (tv.gravity and Gravity.VERTICAL_GRAVITY_MASK) or st.hGravity
    }
}
