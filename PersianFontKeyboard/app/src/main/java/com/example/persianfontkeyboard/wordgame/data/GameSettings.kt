package com.example.persianfontkeyboard.wordgame.data

import android.content.Context

/**
 * تنظیمات «بازی واژگان» (SharedPreferences، مثل بقیهٔ تنظیمات برنامه).
 * پیشرفت و امتیاز در Room است؛ اینجا فقط ترجیحات ظاهری و رفتاری.
 */
object GameSettings {
    private const val PREFS = "word_game_settings"

    /** فونت حروف: برنامه (فونت پایهٔ دبیره‌ها) یا فونت پیش‌فرض گوشی. */
    const val FONT_APP = 0
    const val FONT_SYSTEM = 1

    /** روش ساخت واژه: لمس مهره‌ها یا وصل‌کردن با کشیدن انگشت. */
    const val INPUT_TAP = 0
    const val INPUT_CONNECT = 1

    /** سرنخ اصلیِ مرحله: خودکار (آوانگاری اگر بود)، معنی، یا آوانگاری. */
    const val CLUE_AUTO = 0
    const val CLUE_MEANING = 1
    const val CLUE_PHONETIC = 2

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun fontMode(c: Context): Int = p(c).getInt("font_mode", FONT_APP).coerceIn(FONT_APP, FONT_SYSTEM)
    fun setFontMode(c: Context, v: Int) = p(c).edit().putInt("font_mode", v).apply()

    fun inputMode(c: Context): Int = p(c).getInt("input_mode", INPUT_TAP).coerceIn(INPUT_TAP, INPUT_CONNECT)
    fun setInputMode(c: Context, v: Int) = p(c).edit().putInt("input_mode", v).apply()

    fun clueMode(c: Context): Int = p(c).getInt("clue_mode", CLUE_AUTO).coerceIn(CLUE_AUTO, CLUE_PHONETIC)
    fun setClueMode(c: Context, v: Int) = p(c).edit().putInt("clue_mode", v).apply()

    fun haptics(c: Context): Boolean = p(c).getBoolean("haptics", true)
    fun setHaptics(c: Context, v: Boolean) = p(c).edit().putBoolean("haptics", v).apply()

    fun showTimer(c: Context): Boolean = p(c).getBoolean("show_timer", true)
    fun setShowTimer(c: Context, v: Boolean) = p(c).edit().putBoolean("show_timer", v).apply()

    /** جلوه‌های تصویری: انیمیشن مهره‌ها، کاغذرنگی و شمارش امتیاز (برای دستگاه‌های ضعیف/کاهش حرکت قابل‌خاموش). */
    fun effects(c: Context): Boolean = p(c).getBoolean("effects", true)
    fun setEffects(c: Context, v: Boolean) = p(c).edit().putBoolean("effects", v).apply()

    /** ثبت امتیاز من در جدول رتبه‌بندیِ آنلاین (با نام حساب)؛ کاربر هر وقت بخواهد خاموش می‌کند. */
    fun leaderboard(c: Context): Boolean = p(c).getBoolean("leaderboard", true)
    fun setLeaderboard(c: Context, v: Boolean) = p(c).edit().putBoolean("leaderboard", v).apply()

    /** اندازهٔ ضریب حروف روی مهره‌ها (۸۰ تا ۱۴۰ درصد) برای دسترس‌پذیری. */
    fun tileScalePercent(c: Context): Int = p(c).getInt("tile_scale", 100).coerceIn(80, 140)
    fun setTileScalePercent(c: Context, v: Int) = p(c).edit().putInt("tile_scale", v.coerceIn(80, 140)).apply()

    /** آخرین بازیِ انتخاب‌شده (زبان|خط) برای انتخاب خودکار در صفحهٔ شروع. */
    fun lastPlayKey(c: Context): String = p(c).getString("last_play_key", "").orEmpty()
    fun setLastPlayKey(c: Context, id: String) = p(c).edit().putString("last_play_key", id).apply()
}
