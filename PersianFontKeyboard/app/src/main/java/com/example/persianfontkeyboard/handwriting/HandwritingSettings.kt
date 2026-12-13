package com.example.persianfontkeyboard.handwriting

import android.content.Context
import com.example.persianfontkeyboard.AppLang

/**
 * اجازه‌های کاربر برای «واژه با دست‌خط»: دست‌خط در کدام بخش‌های برنامه نمایش داده شود،
 * و آیا دریافت از طراحی آزاد / ارسال به دیکشنری مجاز است.
 */
object HandwritingSettings {

    private const val PREFS = "handwriting_prefs"
    private const val KEY_MASTER = "show_master"
    private const val KEY_ORIGINAL_COLORS = "original_colors"
    private const val KEY_FROM_FREE_DESIGN = "allow_free_design"
    private const val KEY_TO_DICTIONARY = "allow_send_dictionary"
    private const val KEY_AUTO_CLOUD = "auto_cloud_lookup"
    private const val KEY_PAD_WINDOW = "pad_window_enabled"
    private const val KEY_PAD_MATCH = "pad_match_suggest"
    private const val KEY_PAD_MATCH_ONLINE = "pad_match_online"
    private const val KEY_PAD_GLYPH = "pad_match_glyph"
    private const val KEY_PAD_SENS = "pad_match_sens"

    /** بخش‌هایی از برنامه که دست‌خط (در صورت وجود) زیر واژه نشان داده می‌شود. */
    enum class Place(val key: String, val title: String, val hint: String) {
        DETAIL("detail", AppLang.t("جزئیات واژه در فرهنگ واژگان", "Word details in the Dictionary"), AppLang.t("زیر خود واژه", "Under the word itself")),
        LIST("list", AppLang.t("کادر هر واژه در فهرست فرهنگ واژگان", "Each word's box in the Dictionary list"), AppLang.t("کنار آیکون بلندگو", "Beside the speaker icon")),
        TRANSLATION("translation", AppLang.t("تبدیل متن به دبیره‌های باستانی", "Convert text to ancient scripts"), AppLang.t("زیر کادر ترجمهٔ انگلیسی، همراه توضیح", "Under the English translation box, with a description")),
        COMPARE("compare", AppLang.t("مقایسهٔ دبیره‌ها", "Script comparison"), AppLang.t("وقتی در جستجو واژه‌ای با دست‌خط نوشته شود، کنار خود واژه", "When a word with handwriting is written in search, beside the word itself")),
        DAILY("daily", AppLang.t("واژهٔ امروز", "Word of the day"), AppLang.t("زیر خود واژه", "Under the word itself")),
        QUIZ("quiz", AppLang.t("کوییز و تمرین دبیره‌ها", "Script quiz and practice"), AppLang.t("زیر املای واژه", "Under the word's spelling")),
        REVIEW("review", AppLang.t("کارت‌های مرور واژگان", "Vocabulary review cards"), AppLang.t("زیر خود واژه", "Under the word itself")),
        GAME("game", AppLang.t("بازی واژگان", "Word game"), AppLang.t("پس از حل درست واژه، زیر واژه؛ و با راهنمای «دست‌خط» پیش از حل", "After correctly solving a word, under the word; and with the “Handwriting” hint before solving"))
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** کلید اصلی: اگر خاموش باشد دست‌خط هیچ‌جای دیگری نمایش داده نمی‌شود. */
    fun masterEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_MASTER, true)
    fun setMaster(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_MASTER, on).apply()

    fun enabled(c: Context, place: Place): Boolean =
        masterEnabled(c) && prefs(c).getBoolean("place_" + place.key, true)

    fun setEnabled(c: Context, place: Place, on: Boolean) =
        prefs(c).edit().putBoolean("place_" + place.key, on).apply()

    /** رنگ اصلی قلم (به‌جای رنگ تم) در نمایش‌ها. */
    fun originalColors(c: Context): Boolean = prefs(c).getBoolean(KEY_ORIGINAL_COLORS, false)
    fun setOriginalColors(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ORIGINAL_COLORS, on).apply()

    /** اجازهٔ دریافت دست‌خط از طراحی آزاد. */
    fun allowFreeDesign(c: Context): Boolean = prefs(c).getBoolean(KEY_FROM_FREE_DESIGN, true)
    fun setAllowFreeDesign(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_FROM_FREE_DESIGN, on).apply()

    /** اجازهٔ ارسال دست‌خط به دیکشنری (ثبت در دیکشنری و فایربیس). */
    fun allowSendToDictionary(c: Context): Boolean = prefs(c).getBoolean(KEY_TO_DICTIONARY, true)
    fun setAllowSendToDictionary(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_TO_DICTIONARY, on).apply()

    /** اگر واژه دست‌خط محلی نداشت، از فضای آنلاین تأییدشده‌ها هم دنبالش بگرد. */
    fun cloudLookup(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_CLOUD, true)
    fun setCloudLookup(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO_CLOUD, on).apply()

    /**
     * نمایش پنجرهٔ «✍ نوشتن با دست‌خط» (کادر مشترک ویرایشگر اصلی، تبدیل متن به دبیره‌های باستانی،
     * جستجوی واژگان، تالارها، نظرها، پیام‌های ذخیره‌شده و ...). اگر خاموش باشد با لمس آیکون ✍ پنجره باز نمی‌شود.
     * پیش‌فرض: روشن.
     */
    fun padWindowEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_WINDOW, true)
    fun setPadWindowEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_WINDOW, on).apply()

    /** در کادر نوشتن با دست‌خط، شکل نوشته‌شده با دست‌خط‌های موجود تطبیق داده و واژه پیشنهاد شود. */
    fun padMatch(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_MATCH, true)
    fun setPadMatch(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_MATCH, on).apply()

    /** تطبیق، دست‌خط‌ها و واژه‌های تأییدشدهٔ آنلاین را هم در نظر بگیرد (با اینترنت). */
    fun padMatchOnline(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_MATCH_ONLINE, true)
    fun setPadMatchOnline(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_MATCH_ONLINE, on).apply()

    /** تطبیق شکل با نگارش همهٔ واژه‌های فرهنگ (هر زبان و دبیره)، حتی واژه‌های بدون دست‌خط ذخیره‌شده. */
    fun padGlyph(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_GLYPH, true)
    fun setPadGlyph(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_GLYPH, on).apply()

    /** حساسیت تطبیق: ۰ = سخت‌گیر، ۱ = متعادل، ۲ = آسان‌گیر. */
    fun padSensitivity(c: Context): Int = prefs(c).getInt(KEY_PAD_SENS, 1).coerceIn(0, 2)
    fun setPadSensitivity(c: Context, v: Int) = prefs(c).edit().putInt(KEY_PAD_SENS, v.coerceIn(0, 2)).apply()
}
