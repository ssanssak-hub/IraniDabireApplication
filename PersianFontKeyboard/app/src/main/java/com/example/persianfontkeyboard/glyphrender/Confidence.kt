package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.example.persianfontkeyboard.AppLang

/**
 * برچسب اطمینان («قوی / متوسط / ضعیف») کنار درصد شباهت. درصد حفظ می‌شود؛ برچسب فقط کمک می‌کند
 * چون درصدهای شکلی تقریبی‌اند. مرزها از کالیبرهٔ کاربر می‌آیند (بدون کالیبره مقدارهای پیش‌فرض).
 */
object Confidence {
    private const val C_STRONG = 0xFF43A047.toInt()
    private const val C_MEDIUM = 0xFFFB8C00.toInt()
    private const val C_WEAK = 0xFFE53935.toInt()

    private fun level(ctx: Context, s: Float): Int {
        val t = ScoreCalibration.get(ctx)
        return when {
            s >= t.good -> 2
            s >= t.scanWeak -> 1
            else -> 0
        }
    }

    fun name(ctx: Context, s: Float): String = when (level(ctx, s)) {
        2 -> AppLang.t("قوی", "Strong")
        1 -> AppLang.t("متوسط", "Medium")
        else -> AppLang.t("ضعیف", "Weak")
    }

    fun color(ctx: Context, s: Float): Int = when (level(ctx, s)) {
        2 -> C_STRONG
        1 -> C_MEDIUM
        else -> C_WEAK
    }

    /** « · قوی» با رنگ؛ null = رشتهٔ خالی. */
    fun span(ctx: Context, s: Float?): CharSequence {
        if (s == null) return ""
        val t = SpannableString(" · " + name(ctx, s))
        t.setSpan(ForegroundColorSpan(color(ctx, s)), 3, t.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return t
    }
}
