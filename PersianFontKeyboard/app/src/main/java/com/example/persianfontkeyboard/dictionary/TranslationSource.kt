package com.example.persianfontkeyboard.dictionary

import android.content.Context

/**
 * منبع ترجمه برای سه بخش «ترجمه با واقعیت افزوده»، «عکس کتیبه» و «جستجو با عکس کتیبه».
 * هر بخش انتخاب جداگانهٔ خودش را دارد و در گوشی ذخیره می‌شود.
 */
enum class TranslationSource(
    val id: String,
    val title: String,
    val offline: Boolean,
    val online: Boolean,
    val ai: Boolean
) {
    OFFLINE("offline", "دیکشنری‌های آفلاین", true, false, false),
    ONLINE("online", "دیکشنری‌های آنلاین", false, true, false),
    OFFLINE_ONLINE("offline_online", "دیکشنری‌های آنلاین و آفلاین", true, true, false),
    AI("ai", "هوش مصنوعی", false, false, true),
    ALL("all", "همهٔ منابع (آفلاین، آنلاین و هوش مصنوعی)", true, true, true);

    companion object {
        fun byId(id: String?): TranslationSource = values().firstOrNull { it.id == id } ?: ALL
    }
}

/** سه بخشی که با هم یک موتور تشخیص و ترجمه و یک حافظهٔ یادگیرنده دارند. */
enum class ScanFeature(val key: String, val title: String) {
    AR_LIVE("ar_live", "ترجمه با واقعیت افزوده"),
    INSCRIPTION_PHOTO("insc_photo", "عکس کتیبه"),
    INSCRIPTION_SEARCH("insc_search", "جستجو با عکس کتیبه")
}

/** تنظیمات مشترک بخش‌های اسکن. */
object ScanPrefs {
    private const val PREFS = "dictionary_prefs"
    private const val K_USE_APP_FONT = "scan_use_app_font"
    private const val K_AR_TARGET = "scan_ar_target"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun source(c: Context, f: ScanFeature): TranslationSource =
        TranslationSource.byId(p(c).getString("scan_src_" + f.key, null))

    fun setSource(c: Context, f: ScanFeature, s: TranslationSource) {
        p(c).edit().putString("scan_src_" + f.key, s.id).apply()
    }

    /** نمایش حروف و متن با فونت پیش‌فرض اپلیکیشن (به‌جای فونت خود دبیره). */
    fun useAppFont(c: Context): Boolean = p(c).getBoolean(K_USE_APP_FONT, false)

    fun setUseAppFont(c: Context, on: Boolean) {
        p(c).edit().putBoolean(K_USE_APP_FONT, on).apply()
    }

    fun arTarget(c: Context): String? = p(c).getString(K_AR_TARGET, null)

    fun setArTarget(c: Context, id: String) {
        p(c).edit().putString(K_AR_TARGET, id).apply()
    }
}
