package com.example.persianfontkeyboard

import android.content.Context

/**
 * کاراکترهای «اخیراً استفاده‌شده» و «ستاره‌دار» کیبورد.
 * هر کاراکتر به‌صورت کدپوینت ذخیره می‌شود (جدا شده با ویرگول).
 */
object QuickCharsManager {

    private const val PREFS = "quick_chars_prefs"
    private const val KEY_RECENT = "recent"
    private const val KEY_FAV = "favorites"

    private const val KEY_RECENT_ENABLED = "recent_enabled"
    private const val KEY_FAV_ENABLED = "favorites_enabled"

    const val MAX_RECENT = 7
    const val MAX_FAV = 7

    /** مدت نگه داشتن انگشت روی کاراکترِ ردیف «اخیر» تا حذف شود (۳ ثانیه). */
    const val RECENT_REMOVE_HOLD_MS = 3000L

    /** تاریخچهٔ کاراکترهای اخیر روشن است؟ (پیش‌فرض: روشن) */
    fun recentEnabled(c: Context): Boolean =
        prefs(c).getBoolean(KEY_RECENT_ENABLED, true)

    fun setRecentEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_RECENT_ENABLED, on).apply()
    }

    /** کاراکترهای محبوب روشن است؟ (پیش‌فرض: روشن) */
    fun favoritesEnabled(c: Context): Boolean =
        prefs(c).getBoolean(KEY_FAV_ENABLED, true)

    fun setFavoritesEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_FAV_ENABLED, on).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(c: Context, key: String): MutableList<String> {
        val raw = prefs(c).getString(key, "") ?: ""
        if (raw.isEmpty()) return mutableListOf()
        val result = mutableListOf<String>()
        for (part in raw.split(",")) {
            val cp = part.toIntOrNull() ?: continue
            if (cp < 0 || cp > 0x10FFFF || cp in 0xD800..0xDFFF) continue
            result.add(String(Character.toChars(cp)))
        }
        return result
    }

    private fun save(c: Context, key: String, list: List<String>) {
        val raw = list.joinToString(",") { it.codePointAt(0).toString() }
        prefs(c).edit().putString(key, raw).apply()
    }

    private fun isSingleCodePoint(text: String): Boolean =
        text.isNotEmpty() && text.codePointCount(0, text.length) == 1

    /** لیست ذخیره‌شدهٔ اخیر (صرف‌نظر از روشن/خاموش بودن؛ برای پنجرهٔ مدیریت). */
    fun recents(c: Context): List<String> = load(c, KEY_RECENT)

    /** لیست ذخیره‌شدهٔ محبوب (صرف‌نظر از روشن/خاموش بودن؛ برای پنجرهٔ مدیریت). */
    fun favorites(c: Context): List<String> = load(c, KEY_FAV)

    /** آنچه باید روی کیبورد نشان داده شود: اگر ویژگی خاموش باشد خالی است. */
    fun visibleRecents(c: Context): List<String> =
        if (recentEnabled(c)) load(c, KEY_RECENT) else emptyList()

    fun visibleFavorites(c: Context): List<String> =
        if (favoritesEnabled(c)) load(c, KEY_FAV) else emptyList()

    fun addRecent(c: Context, text: String) {
        if (!recentEnabled(c)) return
        if (!isSingleCodePoint(text)) return
        // فاصله و کاراکترهای کنترلی در لیست اخیر فایده‌ای ندارند
        val cp = text.codePointAt(0)
        if (Character.isWhitespace(cp) || Character.isISOControl(cp)) return
        val list = load(c, KEY_RECENT)
        list.remove(text)
        list.add(0, text)
        while (list.size > MAX_RECENT) list.removeAt(list.size - 1)
        save(c, KEY_RECENT, list)
    }

    /** اگر ستاره‌دار بود برمی‌دارد، وگرنه اضافه می‌کند. خروجی: وضعیت جدید (true یعنی ستاره‌دار شد). */
    fun toggleFavorite(c: Context, text: String): Boolean {
        if (!favoritesEnabled(c)) return false
        if (!isSingleCodePoint(text)) return false
        val list = load(c, KEY_FAV)
        val nowFavorite: Boolean
        if (list.contains(text)) {
            list.remove(text)
            nowFavorite = false
        } else {
            list.add(0, text)
            while (list.size > MAX_FAV) list.removeAt(list.size - 1)
            nowFavorite = true
        }
        save(c, KEY_FAV, list)
        return nowFavorite
    }

    /** حذف چند کاراکتر مشخص از لیست اخیر. */
    fun removeRecents(c: Context, chars: Collection<String>) {
        if (chars.isEmpty()) return
        save(c, KEY_RECENT, load(c, KEY_RECENT).filterNot { it in chars })
    }

    /** حذف چند کاراکتر مشخص از لیست محبوب‌ها. */
    fun removeFavorites(c: Context, chars: Collection<String>) {
        if (chars.isEmpty()) return
        save(c, KEY_FAV, load(c, KEY_FAV).filterNot { it in chars })
    }

    /** پاک کردن کامل فقط لیست اخیر. */
    fun clearRecents(c: Context) {
        prefs(c).edit().remove(KEY_RECENT).apply()
    }

    /** پاک کردن کامل فقط لیست محبوب. */
    fun clearFavorites(c: Context) {
        prefs(c).edit().remove(KEY_FAV).apply()
    }

    /** پاک کردن کامل هر دو لیست (تنظیمات روشن/خاموش دست‌نخورده می‌ماند). */
    fun clearAll(c: Context) {
        prefs(c).edit().remove(KEY_RECENT).remove(KEY_FAV).apply()
    }
}
