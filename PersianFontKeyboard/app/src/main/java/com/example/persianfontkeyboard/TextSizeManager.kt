package com.example.persianfontkeyboard

import android.content.Context

/**
 * اندازه‌ی فونت ویرایشگر اصلی (بر حسب sp).
 *
 * مقدار در SharedPreferences نگهداری می‌شود تا صفحه‌ی «تبدیل متن به دبیره‌های باستانی»
 * (نتیجه و کارت اسم/استیکر) دقیقاً از همان اندازه‌ای استفاده کند که کاربر در اپلیکیشن انتخاب کرده است.
 */
object TextSizeManager {

    private const val PREFS = "app_prefs"
    private const val KEY_TEXT_SIZE = "text_size_sp"
    const val DEFAULT_SP = 24f
    const val MIN_SP = 10f

    fun get(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getFloat(KEY_TEXT_SIZE, DEFAULT_SP)
            .coerceAtLeast(MIN_SP)

    fun set(context: Context, sizeSp: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_TEXT_SIZE, sizeSp.coerceAtLeast(MIN_SP))
            .apply()
    }

    /**
     * نسبت اندازه‌ی فونت به عرض صفحه‌ی گوشی؛ برای اینکه روی کارت/استیکر،
     * متن نسبت به بوم همان اندازه‌ای را داشته باشد که در اپلیکیشن نسبت به صفحه دارد.
     */
    fun widthFraction(context: Context): Float {
        val widthDp = context.resources.configuration.screenWidthDp.toFloat().coerceAtLeast(240f)
        return get(context) / widthDp
    }
}
