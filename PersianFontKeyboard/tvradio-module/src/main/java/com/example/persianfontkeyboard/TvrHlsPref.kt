package com.example.persianfontkeyboard

import android.content.Context

/**
 * تنظیم «HLS اول»: کانالی که هم لینک HLS دارد و هم لینک دیگر (مثل DASH)، اول با HLS امتحان شود؛
 * ترجمه و دوبلهٔ زنده فقط روی HLS کار می‌کند. پیش‌فرض روشن.
 *
 * عمداً در فایل جدا و به‌صورت extension روی [StreamSmartSettings] نوشته شد تا با تغییرات جاری همان فایل تداخل نکند؛
 * همان‌طور مثل بقیهٔ تنظیمات با `StreamSmartSettings.preferHls(ctx)` صدا زده می‌شود.
 */
private const val PREFS_NAME = "sat_smart"

fun StreamSmartSettings.preferHls(c: Context): Boolean =
    c.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("prefer_hls", true)

fun StreamSmartSettings.setPreferHls(c: Context, v: Boolean) =
    c.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean("prefer_hls", v).apply()
