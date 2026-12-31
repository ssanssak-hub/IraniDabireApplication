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

    val SIZES = intArrayOf(7, 10, 14)

    /** تعداد خانه‌های ردیف‌های اخیر، محبوب و پرکاربرد. */
    fun size(c: Context): Int = prefs(c).getInt("row_size", MAX_RECENT)

    fun nextSize(c: Context): Int {
        val n = SIZES[(SIZES.indexOf(size(c)) + 1) % SIZES.size]
        prefs(c).edit().putInt("row_size", n).apply()
        return n
    }

    /** خط فعلی کیبورد؛ کیبورد هنگام ساخت ردیف‌ها آن را می‌نویسد. */
    var script: String? = null

    fun perScript(c: Context): Boolean = prefs(c).getBoolean("fav_per_script", false)

    fun setPerScript(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("fav_per_script", on).apply()
    }

    private fun favKey(c: Context): String =
        script?.takeIf { perScript(c) }?.let { "${KEY_FAV}_$it" } ?: KEY_FAV

    fun frequentEnabled(c: Context): Boolean = prefs(c).getBoolean("frequent_enabled", false)

    fun setFrequentEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("frequent_enabled", on).apply()
    }

    private fun counts(c: Context): org.json.JSONObject = try {
        org.json.JSONObject(prefs(c).getString("counts", "{}") ?: "{}")
    } catch (_: Exception) {
        org.json.JSONObject()
    }

    private fun count(c: Context, text: String) {
        val o = counts(c)
        o.put(text, o.optInt(text) + 1)
        // سقف ۲۰۰ مورد؛ کم‌استفاده‌ترین (غیر از همین) حذف می‌شود
        if (o.length() > 200) o.keys().asSequence().filter { it != text }.minByOrNull { o.optInt(it) }?.let { o.remove(it) }
        prefs(c).edit().putString("counts", o.toString()).apply()
    }

    /** پرکاربردها: دست‌کم دو بار تایپ‌شده، به ترتیب تعداد. */
    fun visibleFrequent(c: Context): List<String> {
        if (!recentEnabled(c) || !frequentEnabled(c)) return emptyList()
        val o = counts(c)
        return o.keys().asSequence().filter { o.optInt(it) > 1 }.toList()
            .sortedByDescending { o.optInt(it) }.take(size(c))
    }

    fun moveFavoriteToFront(c: Context, text: String) {
        val list = load(c, favKey(c))
        if (!list.remove(text)) return
        list.add(0, text)
        save(c, favKey(c), list)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(c: Context, key: String): MutableList<String> {
        val raw = prefs(c).getString(key, "") ?: ""
        if (raw.isEmpty()) return mutableListOf()
        val result = mutableListOf<String>()
        for (part in raw.split(",")) {
            // هر مورد یک یا چند کدپوینت است که با + جدا شده‌اند (دادهٔ قدیمی هم خوانده می‌شود)
            val cps = part.split("+").map { it.toIntOrNull() ?: -1 }
            if (cps.any { it < 0 || it > 0x10FFFF || it in 0xD800..0xDFFF }) continue
            val text = cps.joinToString("") { String(Character.toChars(it)) }
            if (isRecordable(text)) result.add(text)
        }
        return result
    }

    private fun save(c: Context, key: String, list: List<String>) {
        val raw = list.joinToString(",") { item ->
            val parts = ArrayList<Int>()
            var i = 0
            while (i < item.length) {
                val cp = item.codePointAt(i)
                parts.add(cp)
                i += Character.charCount(cp)
            }
            parts.joinToString("+")
        }
        prefs(c).edit().putString(key, raw).apply()
    }

    /** کوتاه و دیدنی باشد: نیم‌فاصله، نشانه‌های جهت، فاصله و کنترلی‌ها به‌تنهایی ثبت نمی‌شوند. */
    fun isRecordable(text: String): Boolean {
        if (text.isEmpty() || text.codePointCount(0, text.length) > 8) return false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) && !Character.isISOControl(cp) &&
                Character.getType(cp) != Character.FORMAT.toInt()) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /** آیا برای افزودن این کاراکتر به محبوب‌ها جا نیست؟ (قبلاً محبوب نیست و فهرست پر است) */
    fun favoritesFull(c: Context, text: String): Boolean {
        val list = load(c, favKey(c))
        return text !in list && list.size >= size(c)
    }

    /** اخیرها را تا جایی که جا هست به محبوب‌ها اضافه می‌کند؛ خروجی: تعداد افزوده‌شده. */
    fun addRecentsToFavorites(c: Context): Int {
        val fav = load(c, favKey(c))
        val add = load(c, KEY_RECENT).filterNot { it in fav }.take((size(c) - fav.size).coerceAtLeast(0))
        if (add.isNotEmpty()) save(c, favKey(c), fav + add)
        return add.size
    }

    /** لیست ذخیره‌شدهٔ اخیر (صرف‌نظر از روشن/خاموش بودن؛ برای پنجرهٔ مدیریت). */
    fun recents(c: Context): List<String> = load(c, KEY_RECENT)

    /** لیست ذخیره‌شدهٔ محبوب (صرف‌نظر از روشن/خاموش بودن؛ برای پنجرهٔ مدیریت). */
    fun favorites(c: Context): List<String> = load(c, favKey(c))

    /** آنچه باید روی کیبورد نشان داده شود: اگر ویژگی خاموش باشد خالی است. */
    fun visibleRecents(c: Context): List<String> =
        if (recentEnabled(c)) load(c, KEY_RECENT).take(size(c)) else emptyList()

    fun visibleFavorites(c: Context): List<String> =
        if (favoritesEnabled(c)) load(c, favKey(c)) else emptyList()

    fun addRecent(c: Context, text: String) {
        if (!recentEnabled(c)) return
        if (!isRecordable(text)) return
        count(c, text)
        val list = load(c, KEY_RECENT)
        list.remove(text)
        list.add(0, text)
        while (list.size > size(c)) list.removeAt(list.size - 1)
        save(c, KEY_RECENT, list)
    }

    /** اگر ستاره‌دار بود برمی‌دارد، وگرنه اضافه می‌کند. خروجی: وضعیت جدید (true یعنی ستاره‌دار شد). */
    fun toggleFavorite(c: Context, text: String): Boolean {
        if (!favoritesEnabled(c)) return false
        if (!isRecordable(text)) return false
        val list = load(c, favKey(c))
        val nowFavorite: Boolean
        if (list.contains(text)) {
            list.remove(text)
            nowFavorite = false
        } else {
            list.add(0, text)
            while (list.size > size(c)) list.removeAt(list.size - 1)
            nowFavorite = true
        }
        save(c, favKey(c), list)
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
        save(c, favKey(c), load(c, favKey(c)).filterNot { it in chars })
    }

    /** پاک کردن کامل فقط لیست اخیر. */
    fun clearRecents(c: Context) {
        prefs(c).edit().remove(KEY_RECENT).remove("counts").apply()
    }

    /** پاک کردن کامل فقط لیست محبوب. */
    fun clearFavorites(c: Context) {
        val e = prefs(c).edit()
        removeAllFavorites(c, e)
        e.apply()
    }

    /** «حذف همه» یعنی فهرست مشترک و فهرست جداگانهٔ همهٔ خط‌ها. */
    private fun removeAllFavorites(c: Context, e: android.content.SharedPreferences.Editor) {
        prefs(c).all.keys.filter { it == KEY_FAV || it.startsWith("${KEY_FAV}_") }.forEach { e.remove(it) }
    }

    /** پاک کردن کامل هر دو لیست (تنظیمات روشن/خاموش دست‌نخورده می‌ماند). */
    fun clearAll(c: Context) {
        val e = prefs(c).edit().remove(KEY_RECENT).remove("counts")
        removeAllFavorites(c, e)
        e.apply()
    }
}
