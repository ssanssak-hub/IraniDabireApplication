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

    private const val PREFS = "live_translate_prefs"

    private fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** آیا ترجمهٔ این بخش در «موتور ترجمه» روشن است؟ */
    fun placeEnabled(c: Context): Boolean = TranslateSettings.placeEnabled(c, PLACE)

    fun target(c: Context): String = TranslateSettings.toFor(c, PLACE)
    fun setTarget(c: Context, v: String) = TranslateSettings.setPlaceTarget(c, PLACE, v)

    /** ترجمهٔ زیرنویسِ بارگذاری‌شده (فایل) */
    fun fileEnabled(c: Context): Boolean = p(c).getBoolean("file", false)
    fun setFileEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("file", v).apply()

    /** تشخیص و ترجمهٔ لحظه‌ایِ صدای فیلم */
    fun audioEnabled(c: Context): Boolean = p(c).getBoolean("audio", false)
    fun setAudioEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("audio", v).apply()

    /** خواندن ترجمه با صدا (دوبله) */
    fun dubEnabled(c: Context): Boolean = p(c).getBoolean("dub", false)
    fun setDubEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("dub", v).apply()

    /** نحوهٔ نمایش: [CaptionMix.SHOW_TRANSLATED]، [CaptionMix.SHOW_BILINGUAL] یا [CaptionMix.SHOW_ORIGINAL] */
    fun display(c: Context): Int = p(c).getInt("display", CaptionMix.SHOW_TRANSLATED).coerceIn(0, 2)
    fun setDisplay(c: Context, v: Int) = p(c).edit().putInt("display", v).apply()

    /** زبان زیرنویسِ فایل (یا [TranslateLangs.AUTO]) */
    fun fileFrom(c: Context): String = p(c).getString("file_from", TranslateLangs.AUTO) ?: TranslateLangs.AUTO
    fun setFileFrom(c: Context, v: String) = p(c).edit().putString("file_from", v).apply()

    /** زبان گفتار فیلم: «auto» یا کد زبان؛ برای مدل‌های Vosk نادیده گرفته می‌شود (زبان مدل ثابت است). */
    fun speechLang(c: Context): String = p(c).getString("speech_lang", "auto") ?: "auto"
    fun setSpeechLang(c: Context, v: String) = p(c).edit().putString("speech_lang", v).apply()

    fun modelId(c: Context): String = p(c).getString("model", "") ?: ""
    fun setModelId(c: Context, v: String) = p(c).edit().putString("model", v).apply()

    /** میزان آرام‌شدن صدای اصلی هنگام خواندن ترجمه (۰٫۰۵ تا ۱) */
    fun duck(c: Context): Float = p(c).getFloat("duck", 0.18f).coerceIn(0.05f, 1f)
    fun setDuck(c: Context, v: Float) = p(c).edit().putFloat("duck", v.coerceIn(0.05f, 1f)).apply()
}
