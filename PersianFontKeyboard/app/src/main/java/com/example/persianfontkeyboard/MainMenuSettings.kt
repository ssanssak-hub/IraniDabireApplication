package com.example.persianfontkeyboard

import android.content.Context
import android.view.View
import android.widget.PopupMenu

/**
 * تنظیمات «منو اصلی» (منوی کناریِ سمت راست).
 *
 * دو نوع منو داریم و هر کدام تنظیمات جدا و مستقل از دیگری دارد:
 *  - [MainMenuMode.FIXED]    منو اصلی ثابت
 *  - [MainMenuMode.ANIMATED] منو اصلی متحرک (تنظیمات «زمان اجرا» و «سرعت» فقط برای همین نوع است)
 *
 * به‌طور پیش‌فرض این تنظیمات فقط روی منوی اصلی اثر می‌گذارند. کاربر می‌تواند در همین پنجره
 * مشخص کند ظاهر منو علاوه بر منوی اصلی در کدام بخش‌های دیگر هم اعمال شود ([MenuTarget]،
 * [MainMenuConfig.targets])؛ اعمال روی آن بخش‌ها در [MainMenuApply] انجام می‌شود.
 */
enum class MainMenuMode(val key: String, val title: String, val description: String) {
    FIXED(
        "fixed",
        AppLang.t("منو اصلی ثابت", "Fixed main menu"),
        AppLang.t("منویی بدون حرکت؛ با رنگ، فونت، اندازه و جلوه‌های ثابت (مثل قلم‌های ثابت طراحی آزاد).", "A menu without motion; with fixed color, font, size and effects (like Free Design's fixed pens).")
    ),
    ANIMATED(
        "animated",
        AppLang.t("منو اصلی متحرک", "Animated main menu"),
        AppLang.t("منویی زنده؛ با جلوه‌های متحرک (قلم‌های متحرک طراحی آزاد و افکت‌های زیرنویس فیلم).", "A live menu; with animated effects (Free Design's animated pens and the video subtitle effects).")
    )
}

/** روش رنگ‌دهی به آیتم‌های منو. */
enum class MenuColorMode(val key: String, val title: String) {
    /** رنگ آیتم‌ها از تم انتخاب‌شده در دکمهٔ «انتخاب تم» گرفته می‌شود. */
    THEME_SYNC("theme", AppLang.t("همگام‌سازی با تم انتخاب‌شده", "Sync with the chosen theme")),
    SOLID("solid", AppLang.t("تک‌رنگ", "Single color")),
    RAINBOW("rainbow", AppLang.t("رنگین‌کمان", "Rainbow")),
    PALETTE("palette", AppLang.t("پالت رنگی", "Color palette"))
}

data class MainMenuConfig(
    /** قلمی که زیر هر آیتم کشیده می‌شود ("pen:…")؛ none یعنی بدون قلم. */
    val effectId: String = MainMenuSettings.EFFECT_NONE,
    /** افکت روی خودِ متن آیتم‌ها: "tx:…" (جلوهٔ ثابت) یا "sub:…" (افکت زیرنویس فیلم، متحرک). */
    val textEffectId: String = MainMenuSettings.EFFECT_NONE,
    /** سایهٔ پشت متن (۰ تا ۸) مثل تنظیم سایهٔ زیرنویس. */
    val shadowSize: Int = 0,
    /** جعبهٔ پس‌زمینه پشت متن آیتم‌ها مثل زیرنویس؛ شفافیت ۰ تا ۱۰۰٪. */
    val boxEnabled: Boolean = false,
    val boxOpacity: Int = 60,
    val colorMode: MenuColorMode = MenuColorMode.THEME_SYNC,
    val solidColor: Int = MainMenuSettings.DEFAULT_SOLID_COLOR,
    val paletteId: String = MainMenuSettings.DEFAULT_PALETTE_ID,
    val textSizeSp: Float = MainMenuSettings.DEFAULT_TEXT_SP,
    /** نام فایل فونت؛ null یعنی فونت پیش‌فرض منو. */
    val fontFile: String? = null,
    val bold: Boolean = false,
    val showIcons: Boolean = true,
    /** فاصلهٔ عمودیِ اضافه داخل هر آیتم (dp)؛ ۰ یعنی همان فاصلهٔ پیش‌فرض منو. */
    val itemPaddingDp: Int = MainMenuSettings.DEFAULT_ITEM_PADDING_DP,
    /** نام منبعِ آیتم‌هایی که از منو مخفی شده‌اند (مثل nav_quiz). */
    val hiddenItems: Set<String> = emptySet(),
    /**
     * کلید جاهایی ([MenuTarget.key]) که ظاهر این منو علاوه بر خود منو روی آن‌ها هم اعمال می‌شود.
     * پیش‌فرض تهی است؛ یعنی فقط منو اصلی.
     */
    val targets: Set<String> = emptySet(),
    /** کادر اصلی صفحهٔ اول: ظاهر منو وقتی کیبورد گوشی و کیبورد اپلیکیشن هر دو بسته‌اند هم اعمال شود. */
    val frameWhenClosed: Boolean = true,
    /**
     * تعداد دفعاتی که با زدن دکمهٔ «اعمال ظاهر منو روی متن»، ظاهر (افکت حرکتی) منو روی متنِ کادرها
     * اعمال می‌شود. [MainMenuSettings.APPLY_ALWAYS] (صفر) یعنی «همیشه»: تا وقتی کاربر دکمه را دوباره
     * نزده (توقف) ادامه دارد. پیش‌فرض ۱ بار.
     */
    val textApplyTimes: Int = MainMenuSettings.DEFAULT_APPLY_TIMES,
    /** همان تعداد اعمال، برای کیبورد اپلیکیشن (۰ = همیشه، پیش‌فرض ۱ بار). */
    val keyboardApplyTimes: Int = MainMenuSettings.DEFAULT_APPLY_TIMES,
    // ---------- فقط برای منوی متحرک ----------
    /** مدت اجرای انیمیشن پس از هر بار باز شدن منو (ثانیه)؛ ۰ یعنی همیشه. */
    val durationSec: Int = MainMenuSettings.DURATION_ALWAYS,
    /** سرعت انیمیشن (٪). */
    val speedPercent: Int = MainMenuSettings.DEFAULT_SPEED_PERCENT
)

/** یک آیتم منوی اصلی برای نمایش در فهرست انتخاب آیتم‌ها. */
data class MainMenuItemInfo(val name: String, val title: String, val protectedItem: Boolean)

object MainMenuSettings {

    // ---------- شناسهٔ جلوه‌ها ----------
    // "none"          بدون جلوه
    // "tx:<نام>"      جلوهٔ متنی ثابت (سایه، درخشش، …)
    // "pen:<id>"      قلم طراحی آزاد (ثابت یا متحرک) که زیر هر آیتم کشیده می‌شود
    // "sub:<نام>"     افکت زیرنویس فیلم ([SubtitleEffect]) که روی متن آیتم‌ها اجرا می‌شود
    const val EFFECT_NONE = "none"
    const val PREFIX_TEXT = "tx:"
    const val PREFIX_PEN = "pen:"
    const val PREFIX_SUBTITLE = "sub:"

    const val DEFAULT_TEXT_SP = 14f
    const val MIN_TEXT_SP = 9f
    const val MAX_TEXT_SP = 28f

    const val DEFAULT_ITEM_PADDING_DP = 0
    const val MIN_ITEM_PADDING_DP = 0
    const val MAX_ITEM_PADDING_DP = 16

    const val DEFAULT_SOLID_COLOR = 0xFF1565C0.toInt()
    const val DEFAULT_PALETTE_ID = "neon"

    /** مقدار ویژهٔ «همیشه» برای زمان اجرای منوی متحرک (پیش‌فرض). */
    const val DURATION_ALWAYS = 0

    /** مقدار ویژهٔ «همیشه» برای تعداد دفعات اعمال روی متن و کیبورد. */
    const val APPLY_ALWAYS = 0

    /** پیش‌فرض تعداد دفعات اعمال: یک بار. */
    const val DEFAULT_APPLY_TIMES = 1
    const val MIN_APPLY_TIMES = 1
    const val MAX_APPLY_TIMES = 99

    /** گزینه‌های رایج زمان اجرا (ثانیه)؛ ۰ = همیشه. */
    val DURATION_OPTIONS: List<Int> = listOf(3, 5, 10, 15, 30, 60, DURATION_ALWAYS)

    const val DEFAULT_SPEED_PERCENT = 100
    const val MIN_SPEED_PERCENT = 25
    const val MAX_SPEED_PERCENT = 300

    /** آیتم‌هایی که هرگز مخفی نمی‌شوند تا کاربر دسترسی خودش را به همین تنظیمات از دست ندهد. */
    val PROTECTED_ITEMS: Set<String> = setOf("nav_main_menu_settings")

    private const val PREFS = "main_menu_prefs"
    private const val K_ACTIVE = "active_mode"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun k(mode: MainMenuMode, name: String) = "${mode.key}_$name"

    // ------------------------------------------------------------------
    // نوع منوی فعال
    // ------------------------------------------------------------------

    /** منوی فعال؛ null یعنی منوی پیش‌فرض خود برنامه (بدون هیچ تنظیم سفارشی). */
    fun activeMode(c: Context): MainMenuMode? {
        val key = prefs(c).getString(K_ACTIVE, null) ?: return null
        return MainMenuMode.values().firstOrNull { it.key == key }
    }

    fun setActiveMode(c: Context, mode: MainMenuMode?) {
        prefs(c).edit().apply {
            if (mode == null) remove(K_ACTIVE) else putString(K_ACTIVE, mode.key)
        }.apply()
    }

    /** تنظیمات منوی فعال؛ null اگر منوی سفارشی فعال نباشد. */
    fun activeConfig(c: Context): Pair<MainMenuMode, MainMenuConfig>? {
        val mode = activeMode(c) ?: return null
        return mode to load(c, mode)
    }

    /**
     * نوع و تنظیمات منوی فعال، به شرطی که کاربر [target] را برای اعمال تیک زده باشد؛
     * در غیر این صورت null (یعنی آن بخش ظاهر پیش‌فرض خودش را دارد).
     *
     * «اولویت در تداخل» ([MenuLookPolicy]) هم همین‌جا اعمال می‌شود تا همهٔ بخش‌ها یک‌جا از آن پیروی کنند:
     *  ▪ [LookPriority.THEME]: ظاهر منو اصلا اعمال نمی‌شود (null).
     *  ▪ [LookPriority.OWN]: فقط ظاهر ثابت منو اعمال می‌شود؛ نوع منو «ثابت» گزارش می‌شود تا هیچ
     *    حرکتی (افکت متحرک، قلم متحرک، حرکت رنگ) روی بخش اجرا نشود و انیمیشن خود بخش دست‌نخورده بماند.
     */
    fun targetConfig(c: Context, target: MenuTarget): Pair<MainMenuMode, MainMenuConfig>? {
        val active = activeConfig(c) ?: return null
        if (target.key !in active.second.targets) return null
        return when (MenuLookPolicy.stored(c, target)) {
            LookPriority.THEME -> null
            LookPriority.OWN -> MainMenuMode.FIXED to active.second
            else -> active
        }
    }

    fun isTargetOn(c: Context, target: MenuTarget): Boolean = targetConfig(c, target) != null

    /**
     * آیا کاربر [target] را در «محل‌های اعمال» تیک زده؟ (مستقل از «اولویت در تداخل»؛ یعنی حتی وقتی
     * اولویت روی «تم اپلیکیشن» است و ظاهر منو عملاً اعمال نمی‌شود، مقدار true برمی‌گردد.)
     */
    fun isTargetTicked(c: Context, target: MenuTarget): Boolean {
        val active = activeConfig(c) ?: return false
        return target.key in active.second.targets
    }

    // ------------------------------------------------------------------
    // خواندن و ذخیره
    // ------------------------------------------------------------------

    fun load(c: Context, mode: MainMenuMode): MainMenuConfig {
        val p = prefs(c)
        val colorMode = MenuColorMode.values()
            .firstOrNull { it.key == p.getString(k(mode, "color_mode"), null) }
            ?: MenuColorMode.THEME_SYNC
        var pen = p.getString(k(mode, "effect"), EFFECT_NONE) ?: EFFECT_NONE
        var textFx = p.getString(k(mode, "text_effect"), EFFECT_NONE) ?: EFFECT_NONE
        // سازگاری با نسخهٔ قبل: جلوهٔ متنی که در فیلد قلم ذخیره شده بود به فیلد خودش می‌رود
        if (!pen.startsWith(PREFIX_PEN) && pen != EFFECT_NONE) {
            if (textFx == EFFECT_NONE) textFx = pen
            pen = EFFECT_NONE
        }
        // افکتی که از فهرست مرکزی حذف شده باشد، خودکار به «بدون جلوه» برمی‌گردد
        textFx = MainMenuEffects.sanitize(textFx)
        // قلمی که از فهرست حذف شده باشد هم خودکار به «بدون جلوه» برمی‌گردد
        pen = MainMenuEffects.sanitizePen(c, pen)
        return MainMenuConfig(
            effectId = pen,
            textEffectId = textFx,
            shadowSize = p.getInt(k(mode, "shadow"), 0).coerceIn(0, 8),
            boxEnabled = p.getBoolean(k(mode, "box"), false),
            boxOpacity = p.getInt(k(mode, "box_opacity"), 60).coerceIn(0, 100),
            colorMode = colorMode,
            solidColor = p.getInt(k(mode, "solid_color"), DEFAULT_SOLID_COLOR),
            paletteId = p.getString(k(mode, "palette"), DEFAULT_PALETTE_ID) ?: DEFAULT_PALETTE_ID,
            textSizeSp = p.getFloat(k(mode, "text_size"), DEFAULT_TEXT_SP)
                .coerceIn(MIN_TEXT_SP, MAX_TEXT_SP),
            fontFile = p.getString(k(mode, "font"), null)?.takeIf { it.isNotBlank() },
            bold = p.getBoolean(k(mode, "bold"), false),
            showIcons = p.getBoolean(k(mode, "show_icons"), true),
            itemPaddingDp = p.getInt(k(mode, "item_padding"), DEFAULT_ITEM_PADDING_DP)
                .coerceIn(MIN_ITEM_PADDING_DP, MAX_ITEM_PADDING_DP),
            hiddenItems = HashSet(p.getStringSet(k(mode, "hidden"), emptySet()) ?: emptySet()),
            targets = MenuTarget.sanitize(p.getStringSet(k(mode, "targets"), emptySet()) ?: emptySet()),
            frameWhenClosed = p.getBoolean(k(mode, "frame_closed"), true),
            textApplyTimes = sanitizeApplyTimes(p.getInt(k(mode, "text_apply_times"), DEFAULT_APPLY_TIMES)),
            keyboardApplyTimes = sanitizeApplyTimes(p.getInt(k(mode, "kb_apply_times"), DEFAULT_APPLY_TIMES)),
            durationSec = p.getInt(k(mode, "duration"), DURATION_ALWAYS).coerceAtLeast(0),
            speedPercent = p.getInt(k(mode, "speed"), DEFAULT_SPEED_PERCENT)
                .coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
        )
    }

    fun save(c: Context, mode: MainMenuMode, cfg: MainMenuConfig) {
        prefs(c).edit().apply {
            putString(k(mode, "effect"), cfg.effectId)
            putString(k(mode, "text_effect"), cfg.textEffectId)
            putInt(k(mode, "shadow"), cfg.shadowSize.coerceIn(0, 8))
            putBoolean(k(mode, "box"), cfg.boxEnabled)
            putInt(k(mode, "box_opacity"), cfg.boxOpacity.coerceIn(0, 100))
            putString(k(mode, "color_mode"), cfg.colorMode.key)
            putInt(k(mode, "solid_color"), cfg.solidColor)
            putString(k(mode, "palette"), cfg.paletteId)
            putFloat(k(mode, "text_size"), cfg.textSizeSp.coerceIn(MIN_TEXT_SP, MAX_TEXT_SP))
            if (cfg.fontFile.isNullOrBlank()) remove(k(mode, "font")) else putString(k(mode, "font"), cfg.fontFile)
            putBoolean(k(mode, "bold"), cfg.bold)
            putBoolean(k(mode, "show_icons"), cfg.showIcons)
            putInt(k(mode, "item_padding"), cfg.itemPaddingDp.coerceIn(MIN_ITEM_PADDING_DP, MAX_ITEM_PADDING_DP))
            putStringSet(k(mode, "hidden"), HashSet(cfg.hiddenItems - PROTECTED_ITEMS))
            putStringSet(k(mode, "targets"), HashSet(MenuTarget.sanitize(cfg.targets)))
            putBoolean(k(mode, "frame_closed"), cfg.frameWhenClosed)
            putInt(k(mode, "text_apply_times"), sanitizeApplyTimes(cfg.textApplyTimes))
            putInt(k(mode, "kb_apply_times"), sanitizeApplyTimes(cfg.keyboardApplyTimes))
            putInt(k(mode, "duration"), cfg.durationSec.coerceAtLeast(0))
            putInt(k(mode, "speed"), cfg.speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT))
        }.apply()
    }

    /** تعداد اعمال معتبر: ۰ (همیشه) یا ۱ تا ۹۹؛ مقدار منفی یا بیش از حد به بازهٔ مجاز می‌رود. */
    fun sanitizeApplyTimes(v: Int): Int =
        if (v == APPLY_ALWAYS) APPLY_ALWAYS else v.coerceIn(MIN_APPLY_TIMES, MAX_APPLY_TIMES)

    /** بازگرداندن تنظیمات یک نوع منو به حالت اولیه (نوع دیگر دست‌نخورده می‌ماند). */
    fun reset(c: Context, mode: MainMenuMode) {
        val p = prefs(c)
        val editor = p.edit()
        for (key in p.all.keys) {
            if (key.startsWith("${mode.key}_")) editor.remove(key)
        }
        editor.apply()
    }

    // ------------------------------------------------------------------
    // آیتم‌های منو
    // ------------------------------------------------------------------

    /**
     * فهرست آیتم‌های منوی اصلی؛ هر بار مستقیم از منبع منو ساخته می‌شود تا همیشه با منوی واقعی یکی باشد
     * (همان روشی که میانبرها استفاده می‌کنند).
     */
    fun menuItems(c: Context): List<MainMenuItemInfo> {
        val popup = PopupMenu(c, View(c))
        popup.menuInflater.inflate(R.menu.drawer_menu, popup.menu)
        val menu = popup.menu
        val out = ArrayList<MainMenuItemInfo>()
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val name = entryName(c, item.itemId) ?: continue
            val title = item.title?.toString().orEmpty().trim()
            if (title.isEmpty()) continue
            out += MainMenuItemInfo(name, title, name in PROTECTED_ITEMS)
        }
        return out
    }

    fun entryName(c: Context, id: Int): String? =
        try {
            c.resources.getResourceEntryName(id)
        } catch (_: Exception) {
            null
        }
}
