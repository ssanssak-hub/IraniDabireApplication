package com.example.persianfontkeyboard

import android.content.Context
import android.content.SharedPreferences

/**
 * تنظیمات «ابعاد کیبورد اپلیکیشن» در صفحهٔ اصلی (شبیه حالت یک‌دستی کیبوردهای اندروید، ولی پیشرفته‌تر).
 *
 * ▪ هر جهت صفحه (عمودی / افقی) نمایهٔ جدا دارد، چون ارتفاع ۵۰٪ در حالت عمودی با افقی خیلی فرق می‌کند.
 * ▪ عرض و ارتفاع به‌صورت «درصد از فضای والد» ذخیره می‌شوند، نه پیکسل؛ پس روی هر گوشی،
 *   تبلت، چرخش و حالت چندپنجره‌ای درست پیاده می‌شوند.
 * ▪ مقدار منفی ([UNSET]) یعنی «چیدمان پیش‌فرض برنامه» (در حالت عمودی ارتفاع پیش‌فرض ۳۰٪ است).
 * ▪ [locked]: وقتی روشن است هیچ‌چیز ابعاد را عوض نمی‌کند (نه کشیدن، نه دکمه‌ها، نه اسلایدرها)
 *   مگر اینکه خود کاربر قفل را باز کند.
 */
class KeyboardSizeSettings(context: Context) {

    /** ابعاد یک جهت صفحه. مقدار منفی یعنی «پیش‌فرض چیدمان». */
    class Profile(
        var widthPct: Float = KeyboardSizeSettings.UNSET,
        var heightPct: Float = KeyboardSizeSettings.UNSET,
        var align: Int = KeyboardSizeSettings.ALIGN_CENTER
    ) {
        /** آیا کاربر عرض یا ارتفاع را دلخواه کرده است؟ */
        val isCustom: Boolean get() = widthPct > 0f || heightPct > 0f
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** قفل ابعاد: تا وقتی روشن است ابعاد کیبورد تغییر نمی‌کند. */
    var locked: Boolean
        get() = prefs.getBoolean(K_LOCKED, false)
        set(value) {
            prefs.edit().putBoolean(K_LOCKED, value).apply()
        }

    /** چیدمان خودکار کلیدها (ستون‌ها و ارتفاع کلید) بر پایهٔ عرض واقعی کیبورد. */
    var autoFit: Boolean
        get() = prefs.getBoolean(K_AUTO_FIT, true)
        set(value) {
            prefs.edit().putBoolean(K_AUTO_FIT, value).apply()
        }

    /** نمایش نوار کنترل (دستگیره، جای کیبورد، قفل، تنظیمات) بالای کیبورد. */
    var showBar: Boolean
        get() = prefs.getBoolean(K_SHOW_BAR, true)
        set(value) {
            prefs.edit().putBoolean(K_SHOW_BAR, value).apply()
        }

    /** نوار کنترل بعد از چند ثانیه بی‌کاری به یک خط نازک جمع شود تا جای بیشتری به کلیدها برسد. */
    var autoCollapse: Boolean
        get() = prefs.getBoolean(K_AUTO_COLLAPSE, true)
        set(value) {
            prefs.edit().putBoolean(K_AUTO_COLLAPSE, value).apply()
        }

    /** راهنمای کوتاهِ «با دستگیره ابعاد را عوض کنید» فقط یک‌بار نشان داده می‌شود. */
    var hintShown: Boolean
        get() = prefs.getBoolean(K_HINT_SHOWN, false)
        set(value) {
            prefs.edit().putBoolean(K_HINT_SHOWN, value).apply()
        }

    /** ضریب اندازهٔ کلیدها (پیش‌فرض: فشرده). */
    var keyScale: Float
        get() = prefs.getFloat(K_KEY_SCALE, DEFAULT_KEY_SCALE).coerceIn(MIN_KEY_SCALE, MAX_KEY_SCALE)
        set(value) {
            prefs.edit().putFloat(K_KEY_SCALE, value.coerceIn(MIN_KEY_SCALE, MAX_KEY_SCALE)).apply()
        }

    /** نمایش ستارهٔ خط‌های محبوب (ردیف بالای کیبورد و فهرست خط‌ها)؛ پیش‌فرض: روشن. */
    var showFavoriteScripts: Boolean
        get() = prefs.getBoolean("show_favorite_scripts", true)
        set(value) {
            prefs.edit().putBoolean("show_favorite_scripts", value).apply()
        }

    /** نمایش خط‌های اخیراً استفاده‌شده کنار محبوب‌ها، بالای کیبورد اپلیکیشن (پیش‌فرض: خاموش). */
    var showRecentScripts: Boolean
        get() = prefs.getBoolean("show_recent_scripts", false)
        set(value) {
            prefs.edit().putBoolean("show_recent_scripts", value).apply()
        }

    /** نمایش متن ویرایشگر اصلی با فونت پیش‌فرض گوشی (به‌جای فونت برنامه). */
    var phoneFontInEditor: Boolean
        get() = prefs.getBoolean(K_PHONE_FONT_IN_EDITOR, false)
        set(value) {
            prefs.edit().putBoolean(K_PHONE_FONT_IN_EDITOR, value).apply()
        }

    /** نمایهٔ ذخیره‌شدهٔ جهت صفحه ([vertical] = عمودی). */
    fun profile(vertical: Boolean): Profile {
        val p = prefix(vertical)
        return Profile(
            widthPct = prefs.getFloat(p + "w", UNSET),
            heightPct = prefs.getFloat(p + "h", UNSET),
            align = prefs.getInt(p + "align", ALIGN_CENTER).coerceIn(ALIGN_LEFT, ALIGN_RIGHT)
        )
    }

    fun save(vertical: Boolean, profile: Profile) {
        val p = prefix(vertical)
        val e = prefs.edit()
        if (profile.widthPct > 0f) e.putFloat(p + "w", profile.widthPct) else e.remove(p + "w")
        if (profile.heightPct > 0f) e.putFloat(p + "h", profile.heightPct) else e.remove(p + "h")
        e.putInt(p + "align", profile.align)
        e.apply()
    }

    /** ابعاد و جای کیبورد این جهت را به پیش‌فرض برمی‌گرداند (قفل و سایر تنظیمات دست‌نخورده می‌مانند). */
    fun resetProfile(vertical: Boolean) {
        val p = prefix(vertical)
        prefs.edit().remove(p + "w").remove(p + "h").remove(p + "align").apply()
    }

    private fun prefix(vertical: Boolean): String = if (vertical) "p_" else "l_"

    companion object {
        const val PREFS = "keyboard_size_prefs"

        /** یعنی «پیش‌فرض چیدمان». */
        const val UNSET = -1f

        const val ALIGN_LEFT = 0
        const val ALIGN_CENTER = 1
        const val ALIGN_RIGHT = 2

        const val DEFAULT_KEY_SCALE = 0.9f
        const val MIN_KEY_SCALE = 0.7f
        const val MAX_KEY_SCALE = 1.5f

        private const val K_LOCKED = "locked"
        private const val K_AUTO_FIT = "auto_fit"
        private const val K_SHOW_BAR = "show_bar"
        private const val K_AUTO_COLLAPSE = "auto_collapse"
        private const val K_HINT_SHOWN = "hint_shown"
        private const val K_KEY_SCALE = "key_scale"
        private const val K_PHONE_FONT_IN_EDITOR = "phone_font_in_editor"
    }
}
