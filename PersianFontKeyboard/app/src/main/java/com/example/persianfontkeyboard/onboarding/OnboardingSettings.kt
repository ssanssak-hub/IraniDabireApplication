package com.example.persianfontkeyboard.onboarding

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** ویرایش کاربر روی یک پیام تور؛ [custom] یعنی پیام در فایل تور نیست و کاربر خودش ساخته. */
data class TourOverride(val title: String, val text: String, val custom: Boolean)

/**
 * تنظیمات «تور آموزشی اولیه» (SharedPreferences: onboarding_prefs؛ در پشتیبان‌گیری هم می‌آید).
 *
 * تور فقط وقتی فعال است که کاربر آن را روشن گذاشته باشد و فایل تور در دسترس باشد ([isActive]).
 * فایل تور همراه خود برنامه است، پس نیازی به دانلود نیست؛ دانلود/بروزرسانی فقط برای گرفتن
 * نسخهٔ جدیدتر است (دستی یا خودکار).
 */
object OnboardingSettings {

    const val PREFS = "onboarding_prefs"

    const val DEFAULT_DURATION_SEC = 5
    const val DEFAULT_MAX_SHOWS = 1
    const val MAX_DURATION_SEC = 600
    const val MAX_SHOWS_LIMIT = 999

    const val POS_BOTTOM = 0
    const val POS_TOP = 1

    /** بروزرسانی خودکار: خاموش (فقط دستی) / فقط اطلاع بده / نصب خودکار. */
    const val AUTO_OFF = 0
    const val AUTO_NOTIFY = 1
    const val AUTO_INSTALL = 2

    const val INTERVAL_DAILY = 1
    const val INTERVAL_WEEKLY = 7

    private const val K_ENABLED = "enabled"
    private const val K_DURATION = "duration_sec"
    private const val K_MAX_SHOWS = "max_shows"
    private const val K_POSITION = "position"
    private const val K_PROGRESS = "show_progress"
    private const val K_AUTO_CHECK = "auto_check"          // قدیمی؛ فقط برای مهاجرت به K_AUTO_MODE
    private const val K_AUTO_MODE = "auto_mode"
    private const val K_INTERVAL_DAYS = "interval_days"
    private const val K_WIFI_ONLY = "wifi_only"
    private const val K_REMOTE_ID = "remote_revision_id"
    private const val K_LAST_INSTALL = "last_install_at"
    private const val K_LAST_INSTALL_AUTO = "last_install_auto"
    private const val K_LAST_INSTALL_VERSION = "last_install_version"
    private const val K_FANCY = "fancy_effects"
    private const val K_FOLLOW_TEXT = "follow_text_settings"
    private const val K_DISABLED = "disabled_keys"
    private const val K_OVERRIDES = "overrides"
    private const val K_REMOTE_VERSION = "remote_version"
    private const val K_LAST_CHECK = "last_check_at"
    private const val COUNT_PREFIX = "count_"

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------ روشن / خاموش

    /** انتخاب کاربر (پیش‌فرض: روشن). فعال‌بودن واقعی را [isActive] می‌گوید. */
    fun enabledFlag(ctx: Context): Boolean = sp(ctx).getBoolean(K_ENABLED, true)

    fun setEnabledFlag(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_ENABLED, on).apply()
    }

    /** تور واقعاً فعال است: کاربر روشن گذاشته و فایل تور (داخلی یا دانلودشده) در دسترس است. */
    fun isActive(ctx: Context): Boolean = enabledFlag(ctx) && OnboardingStore.isInstalled(ctx)

    // ------------------------------------------------------------ نمایش

    /** مدت نمایش پیام به ثانیه؛ ۰ یعنی تا وقتی کاربر خودش ببندد. */
    fun durationSec(ctx: Context): Int =
        sp(ctx).getInt(K_DURATION, DEFAULT_DURATION_SEC).coerceIn(0, MAX_DURATION_SEC)

    fun setDurationSec(ctx: Context, sec: Int) {
        sp(ctx).edit().putInt(K_DURATION, sec.coerceIn(0, MAX_DURATION_SEC)).apply()
    }

    /** بیشترین دفعات نمایش هر پیام؛ ۰ یعنی بدون محدودیت. */
    fun maxShows(ctx: Context): Int =
        sp(ctx).getInt(K_MAX_SHOWS, DEFAULT_MAX_SHOWS).coerceIn(0, MAX_SHOWS_LIMIT)

    fun setMaxShows(ctx: Context, n: Int) {
        sp(ctx).edit().putInt(K_MAX_SHOWS, n.coerceIn(0, MAX_SHOWS_LIMIT)).apply()
    }

    fun position(ctx: Context): Int =
        if (sp(ctx).getInt(K_POSITION, POS_BOTTOM) == POS_TOP) POS_TOP else POS_BOTTOM

    fun setPosition(ctx: Context, pos: Int) {
        sp(ctx).edit().putInt(K_POSITION, if (pos == POS_TOP) POS_TOP else POS_BOTTOM).apply()
    }

    fun showProgress(ctx: Context): Boolean = sp(ctx).getBoolean(K_PROGRESS, true)

    fun setShowProgress(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_PROGRESS, on).apply()
    }

    /** جلوه‌های متحرک و گرافیکی کارت (حاشیهٔ درخشان، ذره‌ها، ظاهر شدن کلمه‌به‌کلمه). پیش‌فرض: روشن. */
    fun fancy(ctx: Context): Boolean = sp(ctx).getBoolean(K_FANCY, true)

    fun setFancy(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_FANCY, on).apply()
    }

    /** کارت و صفحه‌های تور از فونت، رنگ، اندازه و سبک «تنظیمات متن» برنامه پیروی کنند. پیش‌فرض: روشن. */
    fun followText(ctx: Context): Boolean = sp(ctx).getBoolean(K_FOLLOW_TEXT, true)

    fun setFollowText(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_FOLLOW_TEXT, on).apply()
    }

    // ------------------------------------------------------------ بروزرسانی خودکار

    /**
     * حالت بروزرسانی خودکار. پیش‌فرض «خاموش» است (بدون رضایت کاربر چیزی از شبکه نمی‌گیرد).
     * کاربرانی که قبلاً «بررسی خودکار» را روشن کرده بودند، به «فقط اطلاع بده» مهاجرت می‌کنند.
     */
    fun autoMode(ctx: Context): Int {
        val p = sp(ctx)
        if (p.contains(K_AUTO_MODE)) return p.getInt(K_AUTO_MODE, AUTO_OFF).coerceIn(AUTO_OFF, AUTO_INSTALL)
        return if (p.getBoolean(K_AUTO_CHECK, false)) AUTO_NOTIFY else AUTO_OFF
    }

    fun setAutoMode(ctx: Context, mode: Int) {
        val m = mode.coerceIn(AUTO_OFF, AUTO_INSTALL)
        sp(ctx).edit().putInt(K_AUTO_MODE, m).putBoolean(K_AUTO_CHECK, m != AUTO_OFF).apply()
    }

    /** سازگاری با کد قبلی: «بررسی خودکار» یعنی حالت غیر از خاموش. */
    fun autoCheck(ctx: Context): Boolean = autoMode(ctx) != AUTO_OFF

    fun setAutoCheck(ctx: Context, on: Boolean) {
        setAutoMode(ctx, if (on) AUTO_NOTIFY else AUTO_OFF)
    }

    /** فاصلهٔ بررسی خودکار به روز: ۱ (روزانه) یا ۷ (هفتگی). */
    fun intervalDays(ctx: Context): Int =
        if (sp(ctx).getInt(K_INTERVAL_DAYS, INTERVAL_DAILY) >= INTERVAL_WEEKLY) INTERVAL_WEEKLY else INTERVAL_DAILY

    fun setIntervalDays(ctx: Context, days: Int) {
        sp(ctx).edit().putInt(K_INTERVAL_DAYS, if (days >= INTERVAL_WEEKLY) INTERVAL_WEEKLY else INTERVAL_DAILY).apply()
    }

    fun intervalMs(ctx: Context): Long = intervalDays(ctx) * 24L * 60L * 60L * 1000L

    /** بررسی/دانلود خودکار فقط روی وای‌فای (یا اینترنت نامحدود). پیش‌فرض: روشن. */
    fun wifiOnly(ctx: Context): Boolean = sp(ctx).getBoolean(K_WIFI_ONLY, true)

    fun setWifiOnly(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(K_WIFI_ONLY, on).apply()
    }

    // ------------------------------------------------------------ شمارندهٔ نمایش‌ها

    fun shownCount(ctx: Context, key: String): Int = sp(ctx).getInt(COUNT_PREFIX + key, 0)

    fun incShown(ctx: Context, key: String) {
        val p = sp(ctx)
        p.edit().putInt(COUNT_PREFIX + key, p.getInt(COUNT_PREFIX + key, 0) + 1).apply()
    }

    fun resetCount(ctx: Context, key: String) {
        sp(ctx).edit().remove(COUNT_PREFIX + key).apply()
    }

    /** شمارنده‌ها و پیام‌های «دیگر نشان نده» را پاک می‌کند تا تور از اول نشان داده شود. */
    fun resetAllCounts(ctx: Context) {
        val p = sp(ctx)
        val e = p.edit()
        for (k in p.all.keys) if (k.startsWith(COUNT_PREFIX)) e.remove(k)
        e.remove(K_DISABLED)
        e.apply()
    }

    // ------------------------------------------------------------ پیام‌های غیرفعال

    fun disabledKeys(ctx: Context): Set<String> {
        val out = HashSet<String>()
        try {
            val arr = JSONArray(sp(ctx).getString(K_DISABLED, "[]") ?: "[]")
            for (i in 0 until arr.length()) out.add(arr.optString(i))
        } catch (_: Exception) {
        }
        return out
    }

    fun isKeyDisabled(ctx: Context, key: String): Boolean = key in disabledKeys(ctx)

    fun setKeyDisabled(ctx: Context, key: String, disabled: Boolean) {
        val set = disabledKeys(ctx).toMutableSet()
        if (disabled) set.add(key) else set.remove(key)
        val arr = JSONArray()
        for (k in set) arr.put(k)
        sp(ctx).edit().putString(K_DISABLED, arr.toString()).apply()
    }

    // ------------------------------------------------------------ ویرایش‌های کاربر

    fun allOverrides(ctx: Context): Map<String, TourOverride> {
        val out = LinkedHashMap<String, TourOverride>()
        try {
            val o = JSONObject(sp(ctx).getString(K_OVERRIDES, "{}") ?: "{}")
            val keysIt = o.keys()
            while (keysIt.hasNext()) {
                val k = keysIt.next()
                val v = o.optJSONObject(k) ?: continue
                out[k] = TourOverride(v.optString("t"), v.optString("x"), v.optBoolean("c", false))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun override(ctx: Context, key: String): TourOverride? = allOverrides(ctx)[key]

    private fun saveOverrides(ctx: Context, map: Map<String, TourOverride>) {
        val o = JSONObject()
        for ((k, v) in map) {
            o.put(k, JSONObject().put("t", v.title).put("x", v.text).put("c", v.custom))
        }
        sp(ctx).edit().putString(K_OVERRIDES, o.toString()).apply()
    }

    fun setOverride(ctx: Context, key: String, ov: TourOverride) {
        val m = allOverrides(ctx).toMutableMap()
        m[key] = ov
        saveOverrides(ctx, m)
    }

    fun clearOverride(ctx: Context, key: String) {
        val m = allOverrides(ctx).toMutableMap()
        if (m.remove(key) != null) saveOverrides(ctx, m)
    }

    fun clearAllOverrides(ctx: Context) {
        sp(ctx).edit().remove(K_OVERRIDES).apply()
    }

    // ------------------------------------------------------------ نسخهٔ مخزن

    /** آخرین شمارهٔ نسخهٔ تور که در مخزن دیده شد (۰ = هنوز بررسی نشده). */
    fun remoteVersion(ctx: Context): Int = sp(ctx).getInt(K_REMOTE_VERSION, 0)

    /** آخرین شناسهٔ یکتای نسخه (revision_id) که در مخزن دیده شد (خالی = نامعلوم). */
    fun remoteRevisionId(ctx: Context): String = sp(ctx).getString(K_REMOTE_ID, "") ?: ""

    fun lastCheckAt(ctx: Context): Long = sp(ctx).getLong(K_LAST_CHECK, 0L)

    fun rememberRemote(ctx: Context, version: Int, revisionId: String = "") {
        sp(ctx).edit()
            .putInt(K_REMOTE_VERSION, version)
            .putString(K_REMOTE_ID, revisionId)
            .putLong(K_LAST_CHECK, System.currentTimeMillis())
            .apply()
    }

    // ------------------------------------------------------------ آخرین نصب

    /** زمان آخرین نصب نسخهٔ دانلودشده (۰ = هرگز). */
    fun lastInstallAt(ctx: Context): Long = sp(ctx).getLong(K_LAST_INSTALL, 0L)

    fun lastInstallVersion(ctx: Context): Int = sp(ctx).getInt(K_LAST_INSTALL_VERSION, 0)

    /** آخرین نصب را خود برنامه به‌صورت خودکار انجام داده یا کاربر دستی؟ */
    fun lastInstallWasAuto(ctx: Context): Boolean = sp(ctx).getBoolean(K_LAST_INSTALL_AUTO, false)

    /** با هر نصب موفق صدا زده می‌شود. [auto] را فقط کارگر/بررسی خودکار true می‌کند. */
    fun noteInstalled(ctx: Context, version: Int, auto: Boolean = false) {
        sp(ctx).edit()
            .putLong(K_LAST_INSTALL, System.currentTimeMillis())
            .putInt(K_LAST_INSTALL_VERSION, version)
            .putBoolean(K_LAST_INSTALL_AUTO, auto)
            .apply()
    }
}
