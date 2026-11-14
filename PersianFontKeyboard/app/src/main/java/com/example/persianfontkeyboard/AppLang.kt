package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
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
 *  • گزینهٔ سوم «زبان پیش‌فرض گوشی» ([SYSTEM]): زبان برنامه خودکار از زبان گوشی تشخیص داده و همگام می‌شود.
 *
 * App language manager (Persian / English): Persian = RTL (default), English = LTR.
 */
object AppLang {

    const val FA = "fa"
    const val EN = "en"

    /**
     * «زبان پیش‌فرض گوشی»: زبان اپلیکیشن خودکار از روی زبان سیستم گوشی تعیین می‌شود
     * (فارسی ← فارسی، انگلیسی ← انگلیسی؛ برای هر زبان دیگر، انگلیسی) و با تغییر زبان گوشی همگام می‌شود.
     */
    const val SYSTEM = "system"

    private const val PREFS = "app_language_prefs"
    private const val KEY_LANG = "lang"
    /** آخرین زبانی که خود برنامه روی «زبان‌های هر برنامه» گذاشته؛ برای تشخیص تغییرِ بیرونی (تنظیمات سیستم). */
    private const val KEY_APPLIED = "applied_lang"

    /** انتخاب کاربر: [FA]، [EN] یا [SYSTEM]. */
    @Volatile
    var mode: String = FA
        private set

    val isSystemMode: Boolean get() = mode == SYSTEM

    /** کد زبان فعلی ("fa" یا "en") ؛ در حالت [SYSTEM] همان زبانِ گوشی است که به یکی از این دو نگاشت شده. */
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
        mode = normalizeMode(prefs(base).getString(KEY_LANG, null)) ?: FA
        code = resolve(mode)
    }

    /** یک بار در Application.onCreate (پیش از هر Activity) صدا زده می‌شود. */
    fun init(app: Application) {
        var m = normalizeMode(prefs(app).getString(KEY_LANG, null)) ?: FA
        var chosen = resolve(m)
        val lastApplied = normalize(prefs(app).getString(KEY_APPLIED, null))

        if (Build.VERSION.SDK_INT >= 33) {
            val lm = app.getSystemService(LocaleManager::class.java)
            val current = lm?.applicationLocales
            if (current != null && !current.isEmpty) {
                val cur = normalize(current[0].language)
                if (cur != null && cur != (lastApplied ?: chosen)) {
                    // کاربر از تنظیمات سیستم (زبان‌های هر برنامه) زبان برنامه را عوض کرده است ← انتخاب صریح
                    m = cur
                    chosen = cur
                }
            }
        }

        mode = m
        code = chosen
        applyLocale(app, chosen)
        prefs(app).edit().putString(KEY_LANG, m).putString(KEY_APPLIED, chosen).apply()
        installSystemWatcher(app)
    }

    // ------------------------------------------------------------------ تغییر زبان

    /**
     * انتخاب زبان ([FA]، [EN] یا [SYSTEM]) را ذخیره و اعمال می‌کند.
     * @return true اگر زبان واقعاً عوض شد (یعنی باید برنامه دوباره راه‌اندازی شود).
     *         اگر فقط «شیوهٔ انتخاب» عوض شده باشد (مثلاً از «پیش‌فرض گوشی» به همان زبانی که الان هست) false برمی‌گردد.
     */
    fun set(context: Context, newMode: String): Boolean {
        val m = normalizeMode(newMode) ?: return false
        val target = resolve(m)
        mode = m
        prefs(context).edit().putString(KEY_LANG, m).apply()
        if (target == code) return false
        code = target
        applyLocale(context, target)
        prefs(context).edit().putString(KEY_APPLIED, target).apply()
        return true
    }

    /**
     * در حالت «زبان پیش‌فرض گوشی»: اگر زبان گوشی عوض شده باشد، زبان برنامه را هم‌گام می‌کند.
     * @return true اگر زبان برنامه عوض شد و باید دوباره راه‌اندازی شود.
     */
    fun syncWithSystem(context: Context): Boolean {
        if (mode != SYSTEM) return false
        val target = resolve(SYSTEM)
        if (target == code) return false
        code = target
        applyLocale(context, target)
        prefs(context).edit().putString(KEY_APPLIED, target).apply()
        return true
    }

    /** زبان فعلی گوشی (نه زبان برنامه)، نگاشت‌شده به [FA] یا [EN]؛ برای هر زبان دیگر [EN]. */
    fun systemLanguage(): String {
        val list: LocaleListCompat = try {
            if (Build.VERSION.SDK_INT >= 33) {
                val lm = appContext?.getSystemService(LocaleManager::class.java)
                val sys = lm?.systemLocales
                if (sys != null && !sys.isEmpty) LocaleListCompat.wrap(sys)
                else LocaleListCompat.wrap(Resources.getSystem().configuration.locales)
            } else {
                LocaleListCompat.wrap(Resources.getSystem().configuration.locales)
            }
        } catch (_: Exception) {
            LocaleListCompat.getEmptyLocaleList()
        }
        for (i in 0 until list.size()) {
            val n = normalize(list[i]?.language)
            if (n != null) return n
        }
        // نه فارسی نه انگلیسی (مثلاً آلمانی): منابع انگلیسی مناسب‌تر از پیش‌فرضِ فارسی‌اند
        return EN
    }

    private fun resolve(m: String): String = if (m == SYSTEM) systemLanguage() else m

    private fun applyLocale(context: Context, lang: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            val lm = context.applicationContext.getSystemService(LocaleManager::class.java)
            try {
                lm?.applicationLocales = LocaleList.forLanguageTags(lang)
            } catch (_: Exception) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
        }
    }

    // ------------------------------------------------------------------ همگام‌سازی خودکار با گوشی

    @Volatile private var appContext: Context? = null
    @Volatile private var resumed: java.lang.ref.WeakReference<Activity>? = null
    private var watcherInstalled = false

    private fun installSystemWatcher(app: Application) {
        appContext = app
        if (watcherInstalled) return
        watcherInstalled = true

        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumed = java.lang.ref.WeakReference(activity)
                // بازگشت به برنامه (مثلاً پس از عوض‌کردن زبان گوشی از تنظیمات)
                checkSystemChange(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumed?.get() === activity) resumed = null
            }

            override fun onActivityCreated(a: Activity, s: android.os.Bundle?) = Unit
            override fun onActivityStarted(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, o: android.os.Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })

        // وقتی برنامه باز است و کاربر زبان گوشی را عوض می‌کند
        try {
            val filter = android.content.IntentFilter(Intent.ACTION_LOCALE_CHANGED)
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    resumed?.get()?.let { checkSystemChange(it) }
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {
        }
    }

    /** پیش از راه‌اندازی مجدد خودکار صدا زده می‌شود تا صفحه‌ها بتوانند کار نیمه‌تمام را ذخیره کنند. */
    @Volatile
    var beforeAutoRestart: ((Activity) -> Unit)? = null

    private fun checkSystemChange(activity: Activity) {
        if (mode != SYSTEM) return
        if (activity is LanguageRestartActivity) return
        if (syncWithSystem(activity)) {
            try {
                beforeAutoRestart?.invoke(activity)
            } catch (_: Exception) {
            }
            restartApp(activity)
        }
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

    private fun normalizeMode(c: String?): String? =
        if (c != null && c.equals(SYSTEM, ignoreCase = true)) SYSTEM else normalize(c)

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
