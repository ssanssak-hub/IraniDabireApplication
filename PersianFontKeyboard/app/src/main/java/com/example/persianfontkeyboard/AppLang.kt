package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.os.Process
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * مدیریت زبان اپلیکیشن (فارسی / English).
 *
 *  • زبان پیش‌فرض «فارسی» (راست‌به‌چپ) است؛ با انتخاب English کل اپلیکیشن انگلیسی و چپ‌به‌راست می‌شود.
 *  • زبان با «زبان‌های هر برنامه» (Per-app language) اندروید اعمال می‌شود؛ پس منابع (strings / menu / layout)
 *    و جهت چیدمان (RTL/LTR) خودکار عوض می‌شوند و Activityها دوباره ساخته می‌شوند.
 *  • برای متن‌هایی که در کد نوشته شده‌اند از [t] استفاده می‌شود: AppLang.t("متن فارسی", "English text").
 *  • اگر کاربر زبان را از تنظیمات سیستم (اندروید ۱۳ به بالا) عوض کند، همین‌جا همگام می‌شود.
 *
 * App language manager (Persian / English): Persian = RTL (default), English = LTR.
 */
object AppLang {

    const val FA = "fa"
    const val EN = "en"

    private const val PREFS = "app_language_prefs"
    private const val KEY_LANG = "lang"

    /** کد زبان فعلی ("fa" یا "en"). */
    @Volatile
    var code: String = FA
        private set

    val isEnglish: Boolean get() = code == EN
    val isPersian: Boolean get() = !isEnglish

    /** آیا چیدمان فعلی راست‌به‌چپ است؟ */
    val isRtl: Boolean get() = !isEnglish

    val locale: Locale get() = Locale.forLanguageTag(code)

    /** برای کدهایی که LAYOUT_DIRECTION_RTL را دستی می‌گذاشتند. */
    val layoutDirection: Int
        get() = if (isEnglish) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL

    /**
     * جهت متن رابط کاربری: فارسی ← راست‌به‌چپ؛ انگلیسی ← از روی اولین حرف قوی
     * (تا واژه‌های فارسی داخل متن انگلیسی هم درست نمایش داده شوند).
     */
    val textDirection: Int
        get() = if (isEnglish) View.TEXT_DIRECTION_FIRST_STRONG else View.TEXT_DIRECTION_RTL

    /** متن مناسب زبان فعلی؛ برای رشته‌هایی که داخل کد نوشته شده‌اند. */
    @JvmStatic
    fun t(fa: String, en: String): String = if (isEnglish) en else fa

    // ------------------------------------------------------------------ راه‌اندازی

    /**
     * خیلی زود (Application.attachBaseContext) صدا زده می‌شود تا [code] پیش از ساخته شدن هر شیء/متن ثابتی
     * مشخص باشد. فقط خواندن است و هنوز زبانی اعمال نمی‌کند.
     */
    fun preload(base: Context) {
        code = normalize(prefs(base).getString(KEY_LANG, null)) ?: FA
    }

    /** یک بار در Application.onCreate (پیش از هر Activity) صدا زده می‌شود. */
    fun init(app: Application) {
        val saved = prefs(app).getString(KEY_LANG, null)
        var chosen = normalize(saved) ?: FA

        if (Build.VERSION.SDK_INT >= 33) {
            val lm = app.getSystemService(LocaleManager::class.java)
            val current = lm?.applicationLocales
            if (current != null && !current.isEmpty) {
                // کاربر (شاید از تنظیمات سیستم) زبان برنامه را عوض کرده است
                chosen = normalize(current[0].language) ?: chosen
            } else {
                // بار اول: به‌جای پیروی از زبان گوشی، پیش‌فرض برنامه (فارسی) را اعمال می‌کنیم
                try {
                    lm?.applicationLocales = LocaleList.forLanguageTags(chosen)
                } catch (_: Exception) {
                }
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(chosen))
        }

        code = chosen
        prefs(app).edit().putString(KEY_LANG, chosen).apply()
    }

    // ------------------------------------------------------------------ تغییر زبان

    /**
     * زبان را عوض و ذخیره می‌کند. Activityهای باز خودکار دوباره ساخته می‌شوند.
     * @return true اگر زبان واقعاً عوض شد.
     */
    fun set(context: Context, newCode: String): Boolean {
        val target = normalize(newCode) ?: return false
        if (target == code) return false
        code = target
        prefs(context).edit().putString(KEY_LANG, target).apply()

        if (Build.VERSION.SDK_INT >= 33) {
            val lm = context.applicationContext.getSystemService(LocaleManager::class.java)
            try {
                lm?.applicationLocales = LocaleList.forLanguageTags(target)
            } catch (_: Exception) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(target))
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(target))
        }
        return true
    }

    /**
     * اپلیکیشن را از نو راه‌اندازی می‌کند (یک «ری‌استارت» کامل فرایند).
     * چرا؟ بسیاری از متن‌ها در شیءهای ثابت (object) و فهرست‌های سراسری یک بار ساخته می‌شوند؛
     * با ری‌استارت همهٔ آن‌ها با زبان تازه ساخته می‌شوند و هیچ متن نیمه‌فارسی/نیمه‌انگلیسی نمی‌ماند.
     */
    fun restartApp(activity: Activity) {
        try {
            val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
            if (launch == null) {
                activity.recreate()
                return
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val trampoline = Intent(activity, LanguageRestartActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(LanguageRestartActivity.EXTRA_NEXT, launch)
                putExtra(LanguageRestartActivity.EXTRA_PID, Process.myPid())
            }
            activity.startActivity(trampoline)
            activity.finish()
            activity.overridePendingTransition(0, 0)
        } catch (_: Exception) {
            activity.recreate()
        }
    }

    // ------------------------------------------------------------------ ابزارها

    /**
     * Context با زبان و جهت فعلی؛ برای Activityهایی که AppCompatActivity نیستند (مثل ComponentActivity)
     * و Service/Worker: در attachBaseContext فراخوانی شود.
     */
    fun wrap(base: Context): Context {
        val loc = locale
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        cfg.setLayoutDirection(loc)
        return base.createConfigurationContext(cfg)
    }

    /** نام نمایشی زبان به خود همان زبان. */
    fun nativeName(code: String): String = if (code == EN) "English" else "فارسی"

    private fun normalize(c: String?): String? = when {
        c == null -> null
        c.startsWith("en", ignoreCase = true) -> EN
        c.startsWith("fa", ignoreCase = true) -> FA
        else -> null
    }

    private fun prefs(ctx: Context) =
        // در Application.attachBaseContext هنوز applicationContext برابر null است؛ در آن حالت خود ctx را به‌کار می‌بریم
        (ctx.applicationContext ?: ctx).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
