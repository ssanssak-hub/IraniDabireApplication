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

    /**
     * فونت فهرست «واژه‌های کنارگذاشته‌شده»: خودِ واژه و دلیل کنارگذاشتنش.
     * به انتخاب کاربر: فونت برنامه ([FONT_APP]؛ پیش‌فرض) یا فونت پیش‌فرض گوشی ([FONT_SYSTEM]).
     */
    fun skippedFontMode(c: Context): Int = p(c).getInt("skipped_font_mode", FONT_APP).coerceIn(FONT_APP, FONT_SYSTEM)
    fun setSkippedFontMode(c: Context, v: Int) = p(c).edit().putInt("skipped_font_mode", v).apply()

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

    /** پخش خودکار تلفظ واژه (با «موتور گفتار» برنامه) پس از حل درست هر مرحله. */
    fun autoSpeak(c: Context): Boolean = p(c).getBoolean("auto_speak", true)
    fun setAutoSpeak(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_speak", v).apply()

    /** نمایش دکمهٔ «پاسخ با صدا» (تشخیص گفتار با «موتور صدا به متن» برنامه). */
    fun voiceAnswer(c: Context): Boolean = p(c).getBoolean("voice_answer", true)
    fun setVoiceAnswer(c: Context, v: Boolean) = p(c).edit().putBoolean("voice_answer", v).apply()

    /** حالت شنیداری: سرنخ مرحله فقط تلفظ است (نوشتهٔ سرنخ پنهان می‌ماند) و حرف‌ها از روی صدا چیده می‌شوند. */
    fun audioClue(c: Context): Boolean = p(c).getBoolean("audio_clue", false)
    fun setAudioClue(c: Context, v: Boolean) = p(c).edit().putBoolean("audio_clue", v).apply()

    /**
     * حالت املا: تلفظ واژه را می‌شنوید و آن را با کیبورد می‌نویسید (کیبورد اختصاصی برنامه برای دبیره‌هایی که دارند،
     * وگرنه کیبورد گوشی). مهره‌ها پنهان می‌شوند؛ پاسخ تایپی دقیق سنجیده می‌شود و غلطش یک پاسخ غلط حساب می‌شود.
     */
    fun dictation(c: Context): Boolean = p(c).getBoolean("dictation", false)
    fun setDictation(c: Context, v: Boolean) = p(c).edit().putBoolean("dictation", v).apply()

    /** سرنخ شنیداری فعال است (یا چون «حالت شنیداری» روشن است یا چون «حالت املا»). */
    fun audioClueActive(c: Context): Boolean = audioClue(c) || dictation(c)

    /** برچسب انتخاب‌شده برای بازی؛ خالی = همهٔ واژه‌ها. */
    fun tagFilter(c: Context): String = p(c).getString("tag_filter", "").orEmpty()
    fun setTagFilter(c: Context, v: String) = p(c).edit().putString("tag_filter", v).apply()

    /** نمایش دکمهٔ «پاسخ با دست‌خط» (کادر نوشتن و تطبیق با دست‌خط‌های موجود). */
    fun handwritingAnswer(c: Context): Boolean = p(c).getBoolean("handwriting_answer", true)
    fun setHandwritingAnswer(c: Context, v: Boolean) = p(c).edit().putBoolean("handwriting_answer", v).apply()

    /** در صفحهٔ شروع فقط زبان‌ها و خط‌هایی که واژه دارند نشان داده شود (پیش‌فرض: همهٔ زبان‌ها و خط‌ها). */
    fun onlyWithWords(c: Context): Boolean = p(c).getBoolean("only_with_words", false)
    fun setOnlyWithWords(c: Context, v: Boolean) = p(c).edit().putBoolean("only_with_words", v).apply()

    /** ترتیب مرحله‌ها: از کوتاه به بلند، یا «پرکاربردها اول» (واژگان رسمی و واژه‌های پراطلاعات). */
    const val ORDER_LENGTH = 0
    const val ORDER_COMMON = 1
    fun levelOrder(c: Context): Int = p(c).getInt("level_order", ORDER_LENGTH).coerceIn(ORDER_LENGTH, ORDER_COMMON)
    fun setLevelOrder(c: Context, v: Int) = p(c).edit().putInt("level_order", v).apply()

    /** شناسهٔ دیکشنریِ انتخاب‌شده برای بازی؛ خالی = همهٔ دیکشنری‌ها. */
    fun dictFilter(c: Context): String = p(c).getString("dict_filter", "").orEmpty()
    fun setDictFilter(c: Context, id: String) = p(c).edit().putString("dict_filter", id).apply()

    /** آخرین بازیِ انتخاب‌شده (زبان|خط) برای انتخاب خودکار در صفحهٔ شروع. */
    fun lastPlayKey(c: Context): String = p(c).getString("last_play_key", "").orEmpty()
    fun setLastPlayKey(c: Context, id: String) = p(c).edit().putString("last_play_key", id).apply()
}
