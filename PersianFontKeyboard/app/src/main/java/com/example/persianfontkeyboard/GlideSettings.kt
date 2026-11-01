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

    // ───────── منبع تایپ کشیدنی ─────────
    /** فقط واژه‌های دیکشنری‌ها. */
    const val SRC_DICT = "dict"
    /** حالت آزاد: هر حرفی که انگشت رویش رفت نوشته می‌شود (بدون تطبیق با واژگان). */
    const val SRC_FREE = "free"
    /** فقط واژگان سریع ذخیره‌شده. */
    const val SRC_QUICK = "quick"
    /** دیکشنری‌ها + واژگان سریع + حالت آزاد هم‌زمان (پیش‌فرض). */
    const val SRC_ALL = "all"

    private const val KEY_SRC = "glide_source"
    private const val KEY_QUICK_SAVE = "glide_quick_save"

    fun source(ctx: Context): String {
        val v = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SRC, SRC_ALL)
        return if (v == SRC_DICT || v == SRC_FREE || v == SRC_QUICK) v else SRC_ALL
    }

    fun setSource(ctx: Context, src: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SRC, src).apply()
    }

    /** ذخیره‌سازی سریع: هر واژهٔ تایپ‌کشیدنی در «واژگان سریع» ذخیره شود. */
    fun quickSave(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_QUICK_SAVE, false)

    fun setQuickSave(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_QUICK_SAVE, on).apply()
    }
}
