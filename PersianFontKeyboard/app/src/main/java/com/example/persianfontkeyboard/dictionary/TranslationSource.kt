package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang

/**
 * منبع ترجمه برای سه بخش «ترجمه با واقعیت افزوده»، «عکس کتیبه» و «جستجو با عکس کتیبه».
 * هر بخش انتخاب جداگانهٔ خودش را دارد و در گوشی ذخیره می‌شود.
 */
enum class TranslationSource(
    val id: String,
    val title: String,
    val offline: Boolean,
    val online: Boolean,
    val ai: Boolean,
    /** «موتور ترجمه» برنامه (صفحهٔ موتور ترجمه: ماشینی آفلاین/آنلاین/هوش مصنوعی طبق ترتیب و تنظیم‌های همان صفحه). */
    val engine: Boolean = false
) {
    OFFLINE("offline", AppLang.t("دیکشنری‌های آفلاین", "Offline dictionaries"), true, false, false),
    ONLINE("online", AppLang.t("دیکشنری‌های آنلاین", "Online dictionaries"), false, true, false),
    OFFLINE_ONLINE("offline_online", AppLang.t("دیکشنری‌های آنلاین و آفلاین", "Online and offline dictionaries"), true, true, false),
    AI("ai", AppLang.t("هوش مصنوعی", "AI"), false, false, true),
    ENGINE("engine", AppLang.t("موتور ترجمه", "Translation engine"), false, false, false, true),
    DICT_ENGINE("dict_engine", AppLang.t("دیکشنری‌ها (آفلاین و آنلاین) + موتور ترجمه", "Dictionaries (offline and online) + translation engine"), true, true, false, true),
    ALL("all", AppLang.t("همهٔ منابع (آفلاین، آنلاین، موتور ترجمه و هوش مصنوعی)", "All sources (offline, online, translation engine and AI)"), true, true, true, true);

    companion object {
        fun byId(id: String?): TranslationSource = values().firstOrNull { it.id == id } ?: ALL
    }
}

/** بخش‌هایی که با هم یک موتور تشخیص و ترجمه و یک حافظهٔ یادگیرنده دارند. */
enum class ScanFeature(val key: String, val title: String) {
    AR_LIVE("ar_live", AppLang.t("ترجمه با واقعیت افزوده", "AR translation")),
    INSCRIPTION_PHOTO("insc_photo", AppLang.t("عکس کتیبه", "Inscription photo")),
    INSCRIPTION_SEARCH("insc_search", AppLang.t("جستجو با عکس کتیبه", "Search by inscription photo")),
    VR_HALL("vr_hall", AppLang.t("تالار کتیبه‌ها (VR)", "Inscription hall (VR)"))
}

/** تنظیمات مشترک بخش‌های اسکن. */
object ScanPrefs {
    private const val PREFS = "dictionary_prefs"
    private const val K_USE_APP_FONT = "scan_use_app_font"
    private const val K_AR_TARGET = "scan_ar_target"
    private const val K_ENHANCE = "scan_enhance_photo"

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

    /** «بهبود عکس» پیش از خواندن نشانه‌ها (روشنایی یکنواخت، کنتراست، صاف‌کردن کجی). */
    fun enhancePhoto(c: Context): Boolean = p(c).getBoolean(K_ENHANCE, false)

    fun setEnhancePhoto(c: Context, on: Boolean) {
        p(c).edit().putBoolean(K_ENHANCE, on).apply()
    }

    fun arTarget(c: Context): String? = p(c).getString(K_AR_TARGET, null)

    fun setArTarget(c: Context, id: String) {
        p(c).edit().putString(K_AR_TARGET, id).apply()
    }
}
