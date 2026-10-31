package com.example.persianfontkeyboard

import android.content.Context

/**
 * تنظیم «تایپ کشیدنی» (Swipe / Glide typing) برای کیبورد اپلیکیشن.
 * یک تنظیم همگانی است و در همهٔ جاهایی که کیبورد اپلیکیشن به کار می‌رود اثر دارد.
 */
object GlideSettings {
    private const val PREFS = "app_prefs"
    private const val KEY = "glide_typing_enabled"

    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}
