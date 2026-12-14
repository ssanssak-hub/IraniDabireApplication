package com.example.persianfontkeyboard.glyphrender

import android.content.Context

/** آستانه‌های درصدِ ذخیره‌شدهٔ کاربر (از کالیبره)؛ بدون کالیبره مقدارهای پیش‌فرض برمی‌گردند. */
object ScoreCalibration {
    private const val PREFS = "glyph_calibration"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(c: Context): CalibrationMath.Thresholds {
        val p = prefs(c)
        if (!p.getBoolean("set", false)) return CalibrationMath.DEFAULT
        val d = CalibrationMath.DEFAULT
        return CalibrationMath.Thresholds(
            p.getFloat("excellent", d.excellent), p.getFloat("good", d.good), p.getFloat("close", d.close),
            p.getFloat("scanWeak", d.scanWeak), p.getFloat("scanSuggest", d.scanSuggest)
        )
    }

    fun isCalibrated(c: Context): Boolean = prefs(c).getBoolean("set", false)

    fun save(c: Context, t: CalibrationMath.Thresholds) {
        prefs(c).edit().putBoolean("set", true)
            .putFloat("excellent", t.excellent).putFloat("good", t.good).putFloat("close", t.close)
            .putFloat("scanWeak", t.scanWeak).putFloat("scanSuggest", t.scanSuggest)
            .putLong("at", System.currentTimeMillis()).apply()
    }

    fun reset(c: Context) = prefs(c).edit().clear().apply()
}
