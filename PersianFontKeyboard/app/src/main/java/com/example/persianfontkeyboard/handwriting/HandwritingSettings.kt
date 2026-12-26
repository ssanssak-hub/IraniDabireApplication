package com.example.persianfontkeyboard.handwriting

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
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
    private const val KEY_PAD_PLACE = "pad_place_"
    private const val KEY_PAD_OFF_MODE = "pad_off_mode_v2"
    private const val KEY_SCREEN_IDLE = "screen_idle_ms"
    private const val KEY_SCREEN_PEN_ONLY = "screen_pen_only"
    private const val KEY_SCREEN_AUTO_SPACE = "screen_auto_space"
    private const val KEY_PAD_QUIET_MODE = "pad_quiet_mode"
    private const val KEY_PAD_QUIET_MIN = "pad_quiet_min_auto"
    private const val KEY_PAD_AUTO_CLOSE = "pad_auto_close"
    private const val KEY_PAD_MATCH = "pad_match_suggest"
    private const val KEY_PAD_MATCH_ONLINE = "pad_match_online"
    private const val KEY_PAD_GLYPH = "pad_match_glyph"
    private const val KEY_PAD_SENS = "pad_match_sens"

    private const val KEY_AUTO_MASTER = "autorender_master"
    private const val KEY_AUTO_PLACE = "autorender_place_"
    // کلید جدید: پیش‌فرض «واژهٔ متصل» است؛ مقدارهای قدیمیِ پیش‌فرضِ «حروف جدا» نادیده گرفته می‌شود
    private const val KEY_AUTO_LETTERS = "autorender_letters_v2"
    private const val KEY_AUTO_SCAN = "autorender_scan_compare"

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

    /** جاهایی که آیکون ✍ پنجرهٔ «نوشتن با دست‌خط» را باز می‌کند؛ [source] همان منبع [HandwritingPad.Target] است. */
    class PadPlace(val source: String, val title: String)

    fun padPlaces(): List<PadPlace> = listOf(
        PadPlace(HandwritingQuick.SRC_EDITOR, AppLang.t("ویرایشگر اصلی", "Main editor")),
        PadPlace(HandwritingQuick.SRC_CONVERTER, AppLang.t("تبدیل متن به دبیره‌های باستانی", "Convert text to ancient scripts")),
        PadPlace(HandwritingQuick.SRC_SEARCH, AppLang.t("جستجوی واژگان", "Word search")),
        PadPlace(HandwritingQuick.SRC_KEYBOARD, AppLang.t("کیبورد اپلیکیشن (تالارها، نظرها، پیام‌های ذخیره‌شده و ...)", "App keyboard (chat rooms, comments, saved messages, …)")),
        PadPlace(HandwritingQuick.SRC_PAD, AppLang.t("بازی واژگان و سایر بخش‌ها", "Word game and other places"))
    )

    /** رفتار لمس آیکون ✍ وقتی پنجره غیرفعال است. */
    const val OFF_TOAST = 0
    const val OFF_COMPACT = 1
    const val OFF_MENU = 2
    const val OFF_SCREEN = 3

    fun offModeTitles(): List<String> = listOf(
        AppLang.t("فقط پیام کوتاه (هیچ پنجره‌ای باز نشود)", "Just a short message (open no window)"),
        AppLang.t("نوار کوچک نوشتن (بدون بخش‌های اضافه)", "Small writing bar (without the extras)"),
        AppLang.t("پرسیدن: یک‌بار باز شود / نوار کوچک / تنظیمات", "Ask: open once / small bar / settings"),
        AppLang.t("نوشتن روی خودِ صفحه، بدون پنجره (پیش‌فرض)", "Write on the screen itself, no window (default)")
    )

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
     * کلید اصلیِ پنجرهٔ «✍ نوشتن با دست‌خط». اگر خاموش باشد در هیچ بخشی پنجرهٔ کامل باز نمی‌شود
     * (رفتار لمس آیکون را [padOffMode] تعیین می‌کند). پیش‌فرض: روشن.
     */
    fun padWindowEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_WINDOW, true)
    fun setPadWindowEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_WINDOW, on).apply()

    /** نمایش پنجره در یک بخش مشخص ([source] = منبع Target)؛ کلید اصلی هم باید روشن باشد. */
    fun padShownFor(c: Context, source: String): Boolean =
        padWindowEnabled(c) && prefs(c).getBoolean(KEY_PAD_PLACE + source, true)

    /** مقدار ذخیره‌شدهٔ خودِ بخش، جدا از کلید اصلی (برای نمایش در تنظیمات). */
    fun padPlaceEnabled(c: Context, source: String): Boolean = prefs(c).getBoolean(KEY_PAD_PLACE + source, true)
    fun setPadPlaceEnabled(c: Context, source: String, on: Boolean) =
        prefs(c).edit().putBoolean(KEY_PAD_PLACE + source, on).apply()

    /** رفتار لمس آیکون وقتی پنجره غیرفعال است: [OFF_TOAST] / [OFF_COMPACT] / [OFF_MENU] / [OFF_SCREEN]. */
    fun padOffMode(c: Context): Int = prefs(c).getInt(KEY_PAD_OFF_MODE, OFF_SCREEN).coerceIn(0, 3)
    fun setPadOffMode(c: Context, v: Int) = prefs(c).edit().putInt(KEY_PAD_OFF_MODE, v.coerceIn(0, 3)).apply()

    /** در نوشتن روی صفحه و نوار کوچک: ۰ فهرست برای انتخاب، ۱ نوشتن خودکار اگر مطابقت کافی بود، ۲ همیشه بهترین نتیجه. */
    fun padQuietMode(c: Context): Int = prefs(c).getInt(KEY_PAD_QUIET_MODE, ScreenInkLogic.MODE_ALWAYS_BEST).coerceIn(0, 2)
    fun setPadQuietMode(c: Context, v: Int) = prefs(c).edit().putInt(KEY_PAD_QUIET_MODE, v.coerceIn(0, 2)).apply()

    /** کمترین مطابقت (٪) برای نوشتن خودکار بهترین نتیجه در نوار کوچک. */
    fun padQuietMinAuto(c: Context): Int = prefs(c).getInt(KEY_PAD_QUIET_MIN, 80).coerceIn(0, 100)
    fun setPadQuietMinAuto(c: Context, v: Int) = prefs(c).edit().putInt(KEY_PAD_QUIET_MIN, v.coerceIn(0, 100)).apply()

    /** پنجره بعد از درج یک واژه خودش بسته شود. */
    fun padAutoClose(c: Context): Boolean = prefs(c).getBoolean(KEY_PAD_AUTO_CLOSE, false)
    fun setPadAutoClose(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_PAD_AUTO_CLOSE, on).apply()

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

    /** مکث پس از نوشتن، پیش از تشخیص (نوشتن روی صفحه). */
    val SCREEN_IDLE_LEVELS = listOf(600L, 900L, 1300L, 1800L)
    fun screenIdleMs(c: Context): Long = prefs(c).getLong(KEY_SCREEN_IDLE, 900L).coerceIn(400L, 3000L)
    fun setScreenIdleMs(c: Context, v: Long) = prefs(c).edit().putLong(KEY_SCREEN_IDLE, v).apply()

    /** فقط قلم نوری بنویسد و انگشت مثل همیشه صفحه را لمس و پیمایش کند. */
    fun screenPenOnly(c: Context): Boolean = prefs(c).getBoolean(KEY_SCREEN_PEN_ONLY, false)
    fun setScreenPenOnly(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_SCREEN_PEN_ONLY, on).apply()

    /** فاصلهٔ خودکار بین واژه‌ها. */
    fun screenAutoSpace(c: Context): Boolean = prefs(c).getBoolean(KEY_SCREEN_AUTO_SPACE, true)
    fun setScreenAutoSpace(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_SCREEN_AUTO_SPACE, on).apply()

    /** کلید اصلی: خاموش = دکمه‌های ✍ پنهان و نوشتن با دست‌خط غیرفعال. */
    fun handwritingEnabled(c: Context): Boolean = prefs(c).getBoolean("handwriting_enabled", true)
    fun setHandwritingEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("handwriting_enabled", on).apply()

    fun screenScribble(c: Context): Boolean = prefs(c).getBoolean("screen_scribble", true)
    fun setScreenScribble(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_scribble", on).apply()

    fun screenLearn(c: Context): Boolean = prefs(c).getBoolean("screen_learn", true)
    fun setScreenLearn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_learn", on).apply()

    fun screenFab(c: Context): Boolean = prefs(c).getBoolean("screen_fab", true)
    fun setScreenFab(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_fab", on).apply()

    /** ۰ رنگ برنامه، ۱ رنگ متن، ۲ آبی، ۳ قرمز، ۴ سبز. */
    fun screenPenColor(c: Context): Int = prefs(c).getInt("screen_pen_color", 0).coerceIn(0, 4)
    fun setScreenPenColor(c: Context, v: Int) = prefs(c).edit().putInt("screen_pen_color", v).apply()

    /** ۰ نازک، ۱ معمولی، ۲ کلفت. */
    fun screenPenWidth(c: Context): Int = prefs(c).getInt("screen_pen_width", 1).coerceIn(0, 2)
    fun setScreenPenWidth(c: Context, v: Int) = prefs(c).edit().putInt("screen_pen_width", v).apply()

    /** فاصله‌ای که دو نوشته را دو واژه می‌کند: ۰ خاموش، ۱ کم، ۲ معمولی، ۳ زیاد. */
    fun screenGap(c: Context): Int = prefs(c).getInt("screen_gap", 2).coerceIn(0, 3)
    fun setScreenGap(c: Context, v: Int) = prefs(c).edit().putInt("screen_gap", v).apply()

    fun screenPredict(c: Context): Boolean = prefs(c).getBoolean("screen_predict", true)
    fun setScreenPredict(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_predict", on).apply()

    fun screenGestures(c: Context): Boolean = prefs(c).getBoolean("screen_gestures", true)
    fun setScreenGestures(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_gestures", on).apply()

    fun screenConvert(c: Context): Boolean = prefs(c).getBoolean("screen_convert", false)
    fun setScreenConvert(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_convert", on).apply()

    fun screenConvertScript(c: Context): AncientScript =
        AncientScript.values().firstOrNull { it.name == prefs(c).getString("screen_convert_script", null) }
            ?: AncientScript.BOOK_PAHLAVI
    fun setScreenConvertScript(c: Context, v: AncientScript) = prefs(c).edit().putString("screen_convert_script", v.name).apply()

    fun screenSpeak(c: Context): Boolean = prefs(c).getBoolean("screen_speak", false)
    fun setScreenSpeak(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_speak", on).apply()

    fun screenCollapsed(c: Context): Boolean = prefs(c).getBoolean("screen_collapsed", false)
    fun setScreenCollapsed(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_collapsed", on).apply()

    fun screenLeftHanded(c: Context): Boolean = prefs(c).getBoolean("screen_left_handed", false)
    fun setScreenLeftHanded(c: Context, on: Boolean) = prefs(c).edit().putBoolean("screen_left_handed", on).apply()

    /** شناسهٔ دکمه‌هایی که کاربر از نوار برداشته است (ثابت‌های [ScreenInkBar]). */
    fun screenHiddenKeys(c: Context): Set<String> =
        prefs(c).getString("screen_hidden_keys", "").orEmpty().split(',').filter { it.isNotEmpty() }.toSet()
    fun setScreenHiddenKeys(c: Context, keys: Set<String>) =
        prefs(c).edit().putString("screen_hidden_keys", keys.joinToString(",")).apply()

    fun screenGuideSeen(c: Context): Boolean = prefs(c).getBoolean("screen_guide_seen", false)
    fun setScreenGuideSeen(c: Context) = prefs(c).edit().putBoolean("screen_guide_seen", true).apply()

    // ------------------------------------------------------------- رندر خودکار حروف

    /** کلید اصلی «رندر خودکار حروف» (کنار دست‌خط، برای همهٔ واژه‌ها). پیش‌فرض: خاموش. */
    fun autoRenderEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_MASTER, false)
    fun setAutoRenderEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO_MASTER, on).apply()

    /** نمایش رندر خودکار در یک بخش؛ کلید اصلی هم باید روشن باشد. */
    fun autoRenderShownFor(c: Context, place: Place): Boolean =
        autoRenderEnabled(c) && prefs(c).getBoolean(KEY_AUTO_PLACE + place.key, true)

    fun autoRenderPlaceSaved(c: Context, place: Place): Boolean = prefs(c).getBoolean(KEY_AUTO_PLACE + place.key, true)
    fun setAutoRenderPlace(c: Context, place: Place, on: Boolean) =
        prefs(c).edit().putBoolean(KEY_AUTO_PLACE + place.key, on).apply()

    /** حروف جدا از هم (و یکی‌درمیان دو رنگ) به‌جای کل واژه. پیش‌فرض: خاموش (واژه متصل؛ با لمس جدا می‌شود). */
    fun autoRenderLetters(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_LETTERS, false)
    fun setAutoRenderLetters(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO_LETTERS, on).apply()

    /**
     * در «ترجمه AR»، «عکس کتیبه» و «جستجو با عکس کتیبه»، شکل حروف اسکن‌شده رندر و با رندر خودکار
     * (و دست‌خط شخصی، اگر برای واژه باشد) مقایسه شود. پیش‌فرض: روشن.
     */
    fun scanCompare(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_SCAN, true)
    fun setScanCompare(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO_SCAN, on).apply()
}
