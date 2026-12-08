package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.SharedPreferences

/**
 * تنظیمات «ترجمهٔ زنده» در پلیر آنلاین فیلم.
 * زبان مقصد، مثل بقیهٔ برنامه، از «موتور ترجمه» می‌آید: مکان [PLACE] در صفحهٔ «موتور ترجمه»
 * جداگانه خاموش/روشن می‌شود و می‌تواند زبان مقصد مخصوص خودش را داشته باشد.
 */
object LiveTranslateSettings {
    /** شناسهٔ مکان در [TranslateSettings.PLACES] */
    const val PLACE = "live_movie"
    /** مکان «استخراج خودکار زیرنویس» */
    const val PLACE_SUBTITLE_CREATE = "subtitle_create"

    /** فونت نمایش زیرنویس: فونت پیش‌فرض اپلیکیشن یا فونت پیش‌فرض گوشی */
    const val FONT_APP = 0
    const val FONT_PHONE = 1

    private const val PREFS = "live_translate_prefs"

    private fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** آیا ترجمهٔ این بخش در «موتور ترجمه» روشن است؟ */
    fun placeEnabled(c: Context): Boolean = TranslateSettings.placeEnabled(c, PLACE)

    fun target(c: Context): String = TranslateSettings.toFor(c, PLACE)
    fun setTarget(c: Context, v: String) = TranslateSettings.setPlaceTarget(c, PLACE, v)

    /** ترجمهٔ زیرنویسِ بارگذاری‌شده (فایل) */
    fun fileEnabled(c: Context): Boolean = p(c).getBoolean("file", false)
    fun setFileEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("file", v).apply()

    /** تشخیص و ترجمهٔ صدای فیلم */
    fun audioEnabled(c: Context): Boolean = p(c).getBoolean("audio", false)
    fun setAudioEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("audio", v).apply()

    /** دوبله: خواندن ترجمه با صدا. وقتی روشن است، صدای دوبله همیشه پخش می‌شود. */
    fun dubEnabled(c: Context): Boolean = p(c).getBoolean("dub", false)
    fun setDubEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("dub", v).apply()

    /** نحوهٔ نمایش: [CaptionMix.SHOW_TRANSLATED]، [CaptionMix.SHOW_BILINGUAL] یا [CaptionMix.SHOW_ORIGINAL] */
    fun display(c: Context): Int = p(c).getInt("display", CaptionMix.SHOW_TRANSLATED).coerceIn(0, 2)
    fun setDisplay(c: Context, v: Int) = p(c).edit().putInt("display", v).apply()

    /** زبان زیرنویسِ فایل (یا [TranslateLangs.AUTO]) */
    fun fileFrom(c: Context): String = p(c).getString("file_from", TranslateLangs.AUTO) ?: TranslateLangs.AUTO
    fun setFileFrom(c: Context, v: String) = p(c).edit().putString("file_from", v).apply()

    /** زبان گفتار فیلم: «auto» یا کد زبان؛ برای مدل‌های Vosk نادیده گرفته می‌شود. */
    fun speechLang(c: Context): String = p(c).getString("speech_lang", "auto") ?: "auto"
    fun setSpeechLang(c: Context, v: String) = p(c).edit().putString("speech_lang", v).apply()

    fun modelId(c: Context): String = p(c).getString("model", "") ?: ""
    fun setModelId(c: Context, v: String) = p(c).edit().putString("model", v).apply()

    /** میزان آرام‌شدن صدای اصلی هنگام خواندن ترجمه (۰٫۰۵ تا ۱) — وقتی حالت «کم‌صدا» انتخاب شده باشد */
    fun duck(c: Context): Float = p(c).getFloat("duck", 0.18f).coerceIn(0.05f, 1f)
    fun setDuck(c: Context, v: Float) = p(c).edit().putFloat("duck", v.coerceIn(0.05f, 1f)).apply()

    // ─────────── صدای اصلی فیلم هنگام دوبله ───────────

    /** [LookAheadMath.ORIG_MUTE] پخش نشود، [LookAheadMath.ORIG_DUCK] کم‌صدا، [LookAheadMath.ORIG_KEEP] بدون تغییر */
    fun originalAudio(c: Context): Int = p(c).getInt("orig_audio", LookAheadMath.ORIG_DUCK).coerceIn(0, 2)
    fun setOriginalAudio(c: Context, v: Int) = p(c).edit().putInt("orig_audio", v.coerceIn(0, 2)).apply()
    fun originalLevel(c: Context): Float = LookAheadMath.originalLevel(originalAudio(c), duck(c))

    // ─────────── زبان و فونت زیرنویس ───────────

    /** «هر زبانی»: بدون ترجمه، همان زبانی که هست نشان داده می‌شود. */
    fun anyLanguage(c: Context): Boolean = p(c).getBoolean("any_lang", false)
    fun setAnyLanguage(c: Context, v: Boolean) = p(c).edit().putBoolean("any_lang", v).apply()

    /** وقتی زبان مشخصی انتخاب شده: فقط همان زبان نشان داده شود. پیش‌فرض: روشن. */
    fun strictLanguage(c: Context): Boolean = p(c).getBoolean("strict_lang", true)
    fun setStrictLanguage(c: Context, v: Boolean) = p(c).edit().putBoolean("strict_lang", v).apply()

    fun fontMode(c: Context): Int = p(c).getInt("font_mode", FONT_APP).coerceIn(FONT_APP, FONT_PHONE)
    fun setFontMode(c: Context, v: Int) = p(c).edit().putInt("font_mode", v.coerceIn(FONT_APP, FONT_PHONE)).apply()

    // ─────────── پردازش جلوتر از پخش ───────────

    /** پردازش پیشاپیش صدای فیلم (بافر پویا + بافر اولیه). پیش‌فرض: روشن. */
    fun aheadEnabled(c: Context): Boolean = p(c).getBoolean("ahead", true)
    fun setAheadEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("ahead", v).apply()

    fun prerollMode(c: Context): Int = p(c).getInt("preroll", LookAheadMath.PREROLL_AUTO).coerceIn(0, 2)
    fun setPrerollMode(c: Context, v: Int) = p(c).edit().putInt("preroll", v.coerceIn(0, 2)).apply()

    /** تندتر پخش کردن جملهٔ دوبلهٔ بلند (تا ۱٫۲۵×) تا در بازهٔ گفتار اصلی بیاید. */
    fun dubFit(c: Context): Boolean = p(c).getBoolean("dub_fit", true)
    fun setDubFit(c: Context, v: Boolean) = p(c).edit().putBoolean("dub_fit", v).apply()
}
