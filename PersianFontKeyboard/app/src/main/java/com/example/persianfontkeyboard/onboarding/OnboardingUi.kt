package com.example.persianfontkeyboard.onboarding

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.TehranTime

/** ابزارهای کوچک مشترک ظاهر «تور آموزشی اولیه» (اندازه، رنگ تم، پس‌زمینهٔ گرد، رقم فارسی). */
object OnboardingUi {

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun dpf(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    /** رنگ صفت تم؛ اگر در تم فعلی نبود [fallback]. */
    fun themed(ctx: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        val ok = ctx.theme.resolveAttribute(attr, tv, true)
        return if (ok && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            tv.data
        } else {
            fallback
        }
    }

    /** عدد صحیح از متن؛ رقم‌های فارسی و عربی هم پذیرفته می‌شود. نامعتبر = null. */
    fun parseInt(s: String): Int? {
        val sb = StringBuilder()
        for (c in s.trim()) {
            when (c) {
                in '0'..'9' -> sb.append(c)
                in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                else -> return null
            }
        }
        return if (sb.isEmpty() || sb.length > 6) null else sb.toString().toIntOrNull()
    }

    fun fa(n: Int): String = if (AppLang.isEnglish) n.toString() else TehranTime.faDigits(n.toString())

    fun rounded(
        ctx: Context,
        color: Int,
        radiusDp: Float,
        strokeColor: Int = 0,
        strokeDp: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dpf(ctx, radiusDp)
        if (strokeDp > 0) setStroke(dp(ctx, strokeDp), strokeColor)
    }
}
