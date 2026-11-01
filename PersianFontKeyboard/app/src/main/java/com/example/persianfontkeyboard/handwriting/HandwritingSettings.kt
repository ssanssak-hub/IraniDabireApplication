package com.example.persianfontkeyboard.handwriting

import android.content.Context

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

    /** بخش‌هایی از برنامه که دست‌خط (در صورت وجود) زیر واژه نشان داده می‌شود. */
    enum class Place(val key: String, val title: String, val hint: String) {
        DETAIL("detail", "جزئیات واژه در فرهنگ واژگان", "زیر خود واژه"),
        LIST("list", "کادر هر واژه در فهرست فرهنگ واژگان", "کنار آیکون بلندگو"),
        TRANSLATION("translation", "تبدیل متن به دبیره‌های باستانی", "زیر کادر ترجمهٔ انگلیسی، همراه توضیح"),
        COMPARE("compare", "مقایسهٔ دبیره‌ها", "وقتی در جستجو واژه‌ای با دست‌خط نوشته شود، کنار خود واژه"),
        DAILY("daily", "واژهٔ امروز", "زیر خود واژه"),
        QUIZ("quiz", "کوییز و تمرین دبیره‌ها", "زیر املای واژه"),
        REVIEW("review", "کارت‌های مرور واژگان", "زیر خود واژه"),
        GAME("game", "بازی واژگان", "پس از حل درست واژه، زیر واژه")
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
}
