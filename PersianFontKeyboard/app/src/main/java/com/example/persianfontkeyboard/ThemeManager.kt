package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import java.util.WeakHashMap

/**
 * مدیریت تم و حالت روشن/تیره‌ی کل برنامه.
 *
 * - «حالت» (روشن/تیره) با AppCompatDelegate اعمال می‌شود.
 * - «تم» (پالت رنگی) با setTheme روی هر Activity اعمال می‌شود.
 * همه‌ی صفحه‌ها فقط باید قبل از super.onCreate یک‌بار ThemeManager.apply(this) را صدا بزنند.
 * رنگ‌ها در layoutها با ?attr/appXxx خوانده می‌شوند، پس با عوض شدن تم همه‌جا عوض می‌شوند.
 */
object ThemeManager {

    private const val PREFS = "app_prefs"
    private const val KEY_DARK = "dark_mode_enabled"
    private const val KEY_THEME = "app_theme_id"
    private const val KEY_BACKGROUND_PATH = "keyboard_background_path"
    private const val KEY_BACKGROUND_PRESET = "keyboard_background_preset"

    @Volatile
    private var lifecycleRegistered = false
    private val appliedThemeKeys = WeakHashMap<Activity, String>()

    private fun themeKey(context: Context): String =
        "${currentTheme(context).id}:${isDark(context)}"

    /**
     * صفحه‌هایی که در back stack مانده‌اند نیز پس از تغییر تم ثابت، هنگام بازگشت
     * دوباره ساخته می‌شوند تا رنگ‌ها و منابع theme قدیمی روی آن‌ها باقی نماند.
     */
    private fun ensureThemeLifecycle(context: Context) {
        if (lifecycleRegistered) return
        val app = context.applicationContext as? Application ?: return
        synchronized(this) {
            if (lifecycleRegistered) return
            lifecycleRegistered = true
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                synchronized(appliedThemeKeys) { appliedThemeKeys[activity] = themeKey(activity) }
            }

            override fun onActivityResumed(activity: Activity) {
                val current = themeKey(activity)
                val previous = synchronized(appliedThemeKeys) { appliedThemeKeys[activity] }
                if (previous != null && previous != current && !activity.isFinishing && !activity.isDestroyed) {
                    synchronized(appliedThemeKeys) { appliedThemeKeys[activity] = current }
                    activity.recreate()
                } else if (previous == null) {
                    synchronized(appliedThemeKeys) { appliedThemeKeys[activity] = current }
                }
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                synchronized(appliedThemeKeys) { appliedThemeKeys.remove(activity) }
            }
        })
    }

    /** swatch: [پس‌زمینه، سطح، نوار بالا، رنگ اصلی] برای پیش‌نمایش در دیالوگ */
    class AppTheme(
        val id: String,
        val title: String,
        val styleRes: Int,
        val lightSwatch: IntArray,
        val darkSwatch: IntArray
    )

    val themes: List<AppTheme> = listOf(
        AppTheme("classic", AppLang.t("کلاسیک (پیش‌فرض)", "Classic (default)"), R.style.Theme_PersianFontKeyboard,
            intArrayOf(0xFFF4F5F9.toInt(), 0xFFFFFFFF.toInt(), 0xFF2E3A59.toInt(), 0xFF1565C0.toInt()),
            intArrayOf(0xFF111318.toInt(), 0xFF1E1E1E.toInt(), 0xFF20263A.toInt(), 0xFFB9C5FF.toInt())),
        AppTheme("nord", AppLang.t("نُرد (Nord)", "Nord"), R.style.Theme_PersianFontKeyboard_Nord,
            intArrayOf(0xFFECEFF4.toInt(), 0xFFE5E9F0.toInt(), 0xFF5E81AC.toInt(), 0xFF5E81AC.toInt()),
            intArrayOf(0xFF2E3440.toInt(), 0xFF3B4252.toInt(), 0xFF434C5E.toInt(), 0xFF88C0D0.toInt())),
        AppTheme("dracula", AppLang.t("دراکولا (Dracula)", "Dracula"), R.style.Theme_PersianFontKeyboard_Dracula,
            intArrayOf(0xFFF8F8F2.toInt(), 0xFFFFFFFF.toInt(), 0xFF6D4AB8.toInt(), 0xFF6D4AB8.toInt()),
            intArrayOf(0xFF282A36.toInt(), 0xFF343746.toInt(), 0xFF44475A.toInt(), 0xFFBD93F9.toInt())),
        AppTheme("solarized", AppLang.t("سولاریزد (Solarized)", "Solarized"), R.style.Theme_PersianFontKeyboard_Solarized,
            intArrayOf(0xFFFDF6E3.toInt(), 0xFFEEE8D5.toInt(), 0xFF268BD2.toInt(), 0xFF268BD2.toInt()),
            intArrayOf(0xFF002B36.toInt(), 0xFF073642.toInt(), 0xFF0A4A5A.toInt(), 0xFF2AA198.toInt())),
        AppTheme("gruvbox", AppLang.t("گراوباکس (Gruvbox)", "Gruvbox"), R.style.Theme_PersianFontKeyboard_Gruvbox,
            intArrayOf(0xFFFBF1C7.toInt(), 0xFFEBDBB2.toInt(), 0xFFAF3A03.toInt(), 0xFFAF3A03.toInt()),
            intArrayOf(0xFF282828.toInt(), 0xFF3C3836.toInt(), 0xFF504945.toInt(), 0xFFFABD2F.toInt())),
        AppTheme("monokai", AppLang.t("مونوکای (Monokai)", "Monokai"), R.style.Theme_PersianFontKeyboard_Monokai,
            intArrayOf(0xFFFAFAF5.toInt(), 0xFFFFFFFF.toInt(), 0xFF4E7D00.toInt(), 0xFF4E7D00.toInt()),
            intArrayOf(0xFF272822.toInt(), 0xFF3E3D32.toInt(), 0xFF49483E.toInt(), 0xFFA6E22E.toInt())),
        AppTheme("material", AppLang.t("متریال بنفش (Material You)", "Material Purple (Material You)"), R.style.Theme_PersianFontKeyboard_Material,
            intArrayOf(0xFFFEF7FF.toInt(), 0xFFF3EDF7.toInt(), 0xFF6750A4.toInt(), 0xFF6750A4.toInt()),
            intArrayOf(0xFF141218.toInt(), 0xFF211F26.toInt(), 0xFF2B2930.toInt(), 0xFFD0BCFF.toInt())),
        AppTheme("catppuccin", AppLang.t("کاتپوچین (Catppuccin)", "Catppuccin"), R.style.Theme_PersianFontKeyboard_Catppuccin,
            intArrayOf(0xFFEFF1F5.toInt(), 0xFFE6E9EF.toInt(), 0xFF8839EF.toInt(), 0xFF8839EF.toInt()),
            intArrayOf(0xFF1E1E2E.toInt(), 0xFF313244.toInt(), 0xFF45475A.toInt(), 0xFFCBA6F7.toInt())),
        AppTheme("tokyonight", AppLang.t("توکیو شب (Tokyo Night)", "Tokyo Night"), R.style.Theme_PersianFontKeyboard_TokyoNight,
            intArrayOf(0xFFE1E2E7.toInt(), 0xFFD5D6DB.toInt(), 0xFF2E7DE9.toInt(), 0xFF2E7DE9.toInt()),
            intArrayOf(0xFF1A1B26.toInt(), 0xFF24283B.toInt(), 0xFF292E42.toInt(), 0xFF7AA2F7.toInt())),
        AppTheme("github", AppLang.t("گیت‌هاب (GitHub)", "GitHub"), R.style.Theme_PersianFontKeyboard_GitHub,
            intArrayOf(0xFFF6F8FA.toInt(), 0xFFFFFFFF.toInt(), 0xFF0969DA.toInt(), 0xFF0969DA.toInt()),
            intArrayOf(0xFF0D1117.toInt(), 0xFF161B22.toInt(), 0xFF21262D.toInt(), 0xFF58A6FF.toInt())),
        AppTheme("onedark", AppLang.t("وان دارک (One Dark)", "One Dark"), R.style.Theme_PersianFontKeyboard_OneDark,
            intArrayOf(0xFFFAFAFA.toInt(), 0xFFF0F0F1.toInt(), 0xFF4078F2.toInt(), 0xFF4078F2.toInt()),
            intArrayOf(0xFF282C34.toInt(), 0xFF21252B.toInt(), 0xFF2C313A.toInt(), 0xFF61AFEF.toInt())),
        AppTheme("rosepine", AppLang.t("رز پاین (Rosé Pine)", "Rosé Pine"), R.style.Theme_PersianFontKeyboard_RosePine,
            intArrayOf(0xFFFAF4ED.toInt(), 0xFFFFFAF3.toInt(), 0xFF7F6A9E.toInt(), 0xFF7F6A9E.toInt()),
            intArrayOf(0xFF191724.toInt(), 0xFF1F1D2E.toInt(), 0xFF26233A.toInt(), 0xFFC4A7E7.toInt())),
        AppTheme("sunset", AppLang.t("غروب (Sunset)", "Sunset"), R.style.Theme_PersianFontKeyboard_Sunset,
            intArrayOf(0xFFFFF5EB.toInt(), 0xFFFFE8D1.toInt(), 0xFFD9481F.toInt(), 0xFFD9481F.toInt()),
            intArrayOf(0xFF1F1410.toInt(), 0xFF2E1D16.toInt(), 0xFF3A241B.toInt(), 0xFFFF8A5B.toInt())),
        AppTheme("ocean", AppLang.t("اقیانوس (Ocean)", "Ocean"), R.style.Theme_PersianFontKeyboard_Ocean,
            intArrayOf(0xFFEAF7FB.toInt(), 0xFFD7EFF6.toInt(), 0xFF007C91.toInt(), 0xFF007C91.toInt()),
            intArrayOf(0xFF071F26.toInt(), 0xFF0D303A.toInt(), 0xFF0F6B7A.toInt(), 0xFF4DD0E1.toInt())),
        AppTheme("forest", AppLang.t("جنگل (Forest)", "Forest"), R.style.Theme_PersianFontKeyboard_Forest,
            intArrayOf(0xFFF0F7EF.toInt(), 0xFFE1EFDE.toInt(), 0xFF2E7D32.toInt(), 0xFF2E7D32.toInt()),
            intArrayOf(0xFF101B12.toInt(), 0xFF1B2A1D.toInt(), 0xFF2E6135.toInt(), 0xFF81C784.toInt())),
        AppTheme("sakura", AppLang.t("ساکورا (Sakura)", "Sakura"), R.style.Theme_PersianFontKeyboard_Sakura,
            intArrayOf(0xFFFFF5F8.toInt(), 0xFFFFE4EC.toInt(), 0xFFC2185B.toInt(), 0xFFC2185B.toInt()),
            intArrayOf(0xFF24151B.toInt(), 0xFF352027.toInt(), 0xFF7A2946.toInt(), 0xFFFF80AB.toInt())),
        AppTheme("midnight", AppLang.t("نیمه‌شب (Midnight)", "Midnight"), R.style.Theme_PersianFontKeyboard_Midnight,
            intArrayOf(0xFFEFF3FF.toInt(), 0xFFE0E7FF.toInt(), 0xFF3949AB.toInt(), 0xFF3949AB.toInt()),
            intArrayOf(0xFF0B1020.toInt(), 0xFF141B31.toInt(), 0xFF202B52.toInt(), 0xFF8EA2FF.toInt())),
        AppTheme("glass", AppLang.t("شیشه‌ای شفاف", "Clear glass"), R.style.Theme_PersianFontKeyboard_Glass,
            intArrayOf(0xFFDDEBFA.toInt(), 0xBFFFFFFF.toInt(), 0xFF4F86C6.toInt(), 0xFF3A78B8.toInt()),
            intArrayOf(0xFF0F1B2D.toInt(), 0xAA223247.toInt(), 0xFF335B86.toInt(), 0xFF7EC8FF.toInt())),
        AppTheme("glass_code", AppLang.t("شیشه‌ای کد", "Code glass"), R.style.Theme_PersianFontKeyboard_GlassCode,
            intArrayOf(0xFFE7F6EF.toInt(), 0xCCFFFFFF.toInt(), 0xFF1E6B4A.toInt(), 0xFF178B5B.toInt()),
            intArrayOf(0xFF0B1712.toInt(), 0xAA14251D.toInt(), 0xFF174C36.toInt(), 0xFF4DFFB0.toInt())),
        AppTheme("win_xp", AppLang.t("ویندوز XP", "Windows XP"), R.style.Theme_PersianFontKeyboard_WinXp,
            intArrayOf(0xFFEAF3FF.toInt(), 0xFFD6E8FF.toInt(), 0xFF2E7D32.toInt(), 0xFF316AC5.toInt()),
            intArrayOf(0xFF111A28.toInt(), 0xFF1D2A3D.toInt(), 0xFF244F87.toInt(), 0xFF6DA8FF.toInt())),
        AppTheme("win_7", AppLang.t("ویندوز 7", "Windows 7"), R.style.Theme_PersianFontKeyboard_Win7,
            intArrayOf(0xFFF1F8FF.toInt(), 0xFFDDEEFF.toInt(), 0xFF3C7FB1.toInt(), 0xFF2D79B9.toInt()),
            intArrayOf(0xFF101820.toInt(), 0xFF1D2935.toInt(), 0xFF24516F.toInt(), 0xFF70C8FF.toInt())),
        AppTheme("win_10", AppLang.t("ویندوز 10", "Windows 10"), R.style.Theme_PersianFontKeyboard_Win10,
            intArrayOf(0xFFF5F9FF.toInt(), 0xFFFFFFFF.toInt(), 0xFF0078D4.toInt(), 0xFF0078D4.toInt()),
            intArrayOf(0xFF111111.toInt(), 0xFF1F1F1F.toInt(), 0xFF2B2B2B.toInt(), 0xFF60CDFF.toInt())),
        AppTheme("ios", "iOS", R.style.Theme_PersianFontKeyboard_Ios,
            intArrayOf(0xFFF2F2F7.toInt(), 0xFFFFFFFF.toInt(), 0xFF007AFF.toInt(), 0xFF007AFF.toInt()),
            intArrayOf(0xFF000000.toInt(), 0xFF1C1C1E.toInt(), 0xFF2C2C2E.toInt(), 0xFF0A84FF.toInt())),
        AppTheme("amoled", AppLang.t("مشکی خالص (AMOLED)", "Pure black (AMOLED)"), R.style.Theme_PersianFontKeyboard_Amoled,
            intArrayOf(0xFFF5F5F5.toInt(), 0xFFFFFFFF.toInt(), 0xFF212121.toInt(), 0xFF424242.toInt()),
            intArrayOf(0xFF000000.toInt(), 0xFF0B0B0B.toInt(), 0xFF111111.toInt(), 0xFF8AB4F8.toInt())),
        AppTheme("candy", AppLang.t("آبنباتی", "Candy"), R.style.Theme_PersianFontKeyboard_Candy,
            intArrayOf(0xFFFFF2FB.toInt(), 0xFFFFFFFF.toInt(), 0xFF9C27B0.toInt(), 0xFFFF4081.toInt()),
            intArrayOf(0xFF241321.toInt(), 0xFF35202F.toInt(), 0xFF7B2B75.toInt(), 0xFFFF80AB.toInt())),
        AppTheme("paper", AppLang.t("کاغذی", "Paper"), R.style.Theme_PersianFontKeyboard_Paper,
            intArrayOf(0xFFFAF7F0.toInt(), 0xFFFFFCF5.toInt(), 0xFF795548.toInt(), 0xFF6D4C41.toInt()),
            intArrayOf(0xFF201A17.toInt(), 0xFF2C2420.toInt(), 0xFF4E3B32.toInt(), 0xFFD7A86E.toInt())),
        AppTheme("firoozeh", AppLang.t("فیروزه‌ای (کاشی ایرانی)", "Turquoise (Persian tile)"), R.style.Theme_PersianFontKeyboard_Firoozeh,
            intArrayOf(0xFFF0FAF9.toInt(), 0xFFDDF2F0.toInt(), 0xFF00695C.toInt(), 0xFF00796B.toInt()),
            intArrayOf(0xFF08191A.toInt(), 0xFF10282A.toInt(), 0xFF0F4C4A.toInt(), 0xFF4DD0C4.toInt())),
        AppTheme("lajvard", AppLang.t("لاجورد و زر", "Lapis & gold"), R.style.Theme_PersianFontKeyboard_Lajvard,
            intArrayOf(0xFFF3F5FC.toInt(), 0xFFE3E8F8.toInt(), 0xFF1F3A93.toInt(), 0xFF1F3A93.toInt()),
            intArrayOf(0xFF0A0F2B.toInt(), 0xFF131A40.toInt(), 0xFF1B2660.toInt(), 0xFFE6C15A.toInt())),
        AppTheme("zaferan", AppLang.t("زعفران", "Saffron"), R.style.Theme_PersianFontKeyboard_Zaferan,
            intArrayOf(0xFFFFF8EC.toInt(), 0xFFFCEFD6.toInt(), 0xFF8C4A00.toInt(), 0xFFA85B00.toInt()),
            intArrayOf(0xFF1D1408.toInt(), 0xFF2C200F.toInt(), 0xFF5A3A0C.toInt(), 0xFFFFB74D.toInt())),
        AppTheme("anar", AppLang.t("انار", "Pomegranate"), R.style.Theme_PersianFontKeyboard_Anar,
            intArrayOf(0xFFFFF4F4.toInt(), 0xFFFBE3E4.toInt(), 0xFF96122A.toInt(), 0xFFB3172F.toInt()),
            intArrayOf(0xFF1C0A0D.toInt(), 0xFF2C1216.toInt(), 0xFF6B1525.toInt(), 0xFFFF7A88.toInt())),
        AppTheme("pesteh", AppLang.t("پسته‌ای", "Pistachio"), R.style.Theme_PersianFontKeyboard_Pesteh,
            intArrayOf(0xFFF6F9EC.toInt(), 0xFFE9F0D6.toInt(), 0xFF486810.toInt(), 0xFF557A14.toInt()),
            intArrayOf(0xFF121708.toInt(), 0xFF1D250F.toInt(), 0xFF33460F.toInt(), 0xFFB5D668.toInt())),
        AppTheme("persepolis", AppLang.t("تخت‌جمشید", "Persepolis"), R.style.Theme_PersianFontKeyboard_Persepolis,
            intArrayOf(0xFFF6F1E7.toInt(), 0xFFEBE2D0.toInt(), 0xFF5E4726.toInt(), 0xFF7A5C2E.toInt()),
            intArrayOf(0xFF17130E.toInt(), 0xFF241E16.toInt(), 0xFF4A3A22.toInt(), 0xFFD4B06A.toInt())),
        AppTheme("yalda", AppLang.t("شب یلدا", "Yalda night"), R.style.Theme_PersianFontKeyboard_Yalda,
            intArrayOf(0xFFF8F2F8.toInt(), 0xFFEEE1EF.toInt(), 0xFF4A1942.toInt(), 0xFF7B1F5C.toInt()),
            intArrayOf(0xFF120818.toInt(), 0xFF1F0F28.toInt(), 0xFF4A1240.toInt(), 0xFFFF6F91.toInt())),
        AppTheme("lavender", AppLang.t("اسطوخودوس", "Lavender"), R.style.Theme_PersianFontKeyboard_Lavender,
            intArrayOf(0xFFF7F5FD.toInt(), 0xFFECE8FA.toInt(), 0xFF574299.toInt(), 0xFF6650B8.toInt()),
            intArrayOf(0xFF13111C.toInt(), 0xFF1F1C2E.toInt(), 0xFF3B3160.toInt(), 0xFFB7A4F5.toInt()))
    )

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isDark(c: Context): Boolean = prefs(c).getBoolean(KEY_DARK, false)

    fun currentTheme(c: Context): AppTheme {
        val id = prefs(c).getString(KEY_THEME, null)
        return themes.firstOrNull { it.id == id } ?: themes[0]
    }

    fun backgroundPath(c: Context): String? =
        prefs(c).getString(KEY_BACKGROUND_PATH, null)
            ?.takeIf { it.isNotBlank() && java.io.File(it).exists() }

    fun setBackgroundPath(c: Context, path: String?) {
        prefs(c).edit().apply {
            if (path.isNullOrBlank()) remove(KEY_BACKGROUND_PATH)
            else {
                putString(KEY_BACKGROUND_PATH, path)
                // انتخاب عکس، preset را لغو می‌کند
                remove(KEY_BACKGROUND_PRESET)
            }
        }.apply()
    }

    /** شناسهٔ طرح آمادهٔ پس‌زمینه نمایش؛ از FreeDesignBackgroundPresets.all خوانده می‌شود. */
    fun backgroundPresetId(c: Context): String? =
        prefs(c).getString(KEY_BACKGROUND_PRESET, null)?.takeIf { it.isNotBlank() }

    fun setBackgroundPresetId(c: Context, id: String?) {
        prefs(c).edit().apply {
            if (id.isNullOrBlank()) remove(KEY_BACKGROUND_PRESET)
            else {
                putString(KEY_BACKGROUND_PRESET, id)
                // انتخاب preset، مسیر عکس را لغو می‌کند
                remove(KEY_BACKGROUND_PATH)
            }
        }.apply()
    }

    fun clearBackground(c: Context) {
        prefs(c).edit()
            .remove(KEY_BACKGROUND_PATH)
            .remove(KEY_BACKGROUND_PRESET)
            .apply()
    }

    fun showThemeDownloadInfo(activity: Activity) {
        // برنامه از فروشگاه نصب شده؟ پس به صفحهٔ برنامه در همان فروشگاه می‌رویم، نه پیوند مستقیم
        val store = StoreLinks.detect(activity)
        val storeUrl = StoreLinks.pageUrl(store)
        val url = storeUrl ?: "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-"
        val message = if (storeUrl != null)
            AppLang.t("تم‌های آمادهٔ جدید (فیروزه‌ای، لاجورد و زر، زعفران، انار و …) همین حالا داخل برنامه هستند. ", "The new ready-made themes (Turquoise, Lapis & gold, Saffron, Pomegranate and more) are already inside the app. ") +
            AppLang.t("برای دریافت نسخه‌های جدید، صفحهٔ برنامه را در ${store.faName} باز کنید.", "To get new versions, open the app's page in ${store.faName}.")
        else
            AppLang.t("تم‌های آمادهٔ جدید (فیروزه‌ای، لاجورد و زر، زعفران، انار و …) همین حالا داخل برنامه هستند. ", "The new ready-made themes (Turquoise, Lapis & gold, Saffron, Pomegranate and more) are already inside the app. ") +
            AppLang.t("برای دریافت فایل‌ها و نسخه‌های جدید، صفحهٔ رسمی پروژه را باز کنید.", "To get new files and versions, open the project's official page.")
        val openLabel = if (storeUrl != null) AppLang.t("باز کردن صفحهٔ برنامه در ${store.faName}", "Open the app page in ${store.faName}") else AppLang.t("باز کردن صفحهٔ دانلود", "Open the download page")
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("دانلود تم", "Download themes"))
            .setMessage(message)
            .setPositiveButton(openLabel) { _, _ ->
                runCatching {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }
            .setNegativeButton(AppLang.t("باشه", "OK"), null)
            .showStyled(MenuTarget.THEME_PICKER)
    }

    private fun nightModeFor(dark: Boolean) =
        if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO

    /** باید قبل از super.onCreate هر Activity صدا زده شود. */
    fun apply(activity: Activity) {
        ensureThemeLifecycle(activity)
        // پس‌زمینهٔ سراسری باید روی همهٔ Activityها نیز قابل اعمال باشد.
        KeyboardBackgroundManager.ensureLifecycle(activity)
        // همگام‌سازی چرخش و تم متحرک برای همهٔ صفحه‌ها
        RotationManager.ensureLifecycle(activity)
        RotationManager.apply(activity)
        AnimatedThemeManager.ensureLifecycle(activity)
        // تم چندرسانه‌ای (گیف / استیکر متحرک / فیلم) هم برای همهٔ صفحه‌ها
        MultimediaThemeOverlay.ensureLifecycle(activity)

        val target = nightModeFor(isDark(activity))
        if (AppCompatDelegate.getDefaultNightMode() != target) {
            AppCompatDelegate.setDefaultNightMode(target)
        }
        activity.setTheme(currentTheme(activity).styleRes)
    }

    /** رنگ یک attr تم را از context برمی‌گرداند (برای Viewهایی که رنگ را در کد می‌خوانند). */
    fun themeColor(context: Context, attr: Int): Int {
        val tv = TypedValue()
        context.theme.resolveAttribute(attr, tv, true)
        return tv.data
    }

    /** دیالوگ «تم اپلیکیشن» با انتخاب حالت روشن/تیره و فهرست تم‌ها. */
    fun showPicker(activity: Activity, onPickBackground: () -> Unit = {}) {
        var dark = isDark(activity)
        var selected = currentTheme(activity).id
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val textColor = themeColor(activity, R.attr.appText)
        val secondary = themeColor(activity, R.attr.appSecondaryText)
        val primary = themeColor(activity, R.attr.appPrimary)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(4))
        }

        root.addView(TextView(activity).apply {
            text = AppLang.t("انتخاب تم", "Choose theme")
            setTextColor(secondary)
            textSize = 12f
        })

        val rbLight = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("روشن", "Light"); setTextColor(textColor)
        }
        val rbDark = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("تیره", "Dark"); setTextColor(textColor)
        }
        val modeGroup = RadioGroup(activity).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(rbLight)
            addView(rbDark)
        }
        root.addView(modeGroup)

        // ---------- نوع تم: ثابت، متحرک یا چندرسانه‌ای ----------
        var animPen = AnimatedThemeManager.storedPenId(activity)
        var animPen3D = AnimatedThemeManager.storedPenId(activity, AnimatedThemeManager.Variant.THREE_D)
        // 0 = ثابت، 1 = تم متحرک، 2 = تم چندرسانه‌ای (اگر روشن باشد، اولویت با آن است)،
        // 3 = تم متحرک سه‌بعدی (قلم‌های سه‌بعدی طراحی آزاد)
        var themeType = when {
            MultimediaThemeManager.isEnabled(activity) -> 2
            AnimatedThemeManager.isEnabled(activity) -> 1
            AnimatedThemeManager.isEnabled(activity, AnimatedThemeManager.Variant.THREE_D) -> 3
            else -> 0
        }
        // فایلی که دفعهٔ قبل انتخاب و تأیید نشده بود دور ریخته می‌شود
        MultimediaThemeManager.discardStaged(activity)

        root.addView(TextView(activity).apply {
            text = AppLang.t("نوع تم", "Theme type")
            setTextColor(secondary)
            textSize = 12f
            setPadding(0, dp(10), 0, 0)
        })
        val rbStatic = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("ثابت", "Fixed"); setTextColor(textColor)
        }
        val rbAnimated = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("تم متحرک (قلم‌های طراحی آزاد)", "Animated theme (Free Design pens)"); setTextColor(textColor)
        }
        val rbAnimated3D = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("تم متحرک سه‌بعدی (قلم‌های سه‌بعدی طراحی آزاد)", "3D animated theme (3D Free Design pens)"); setTextColor(textColor)
        }
        val rbMultimedia = RadioButton(activity).apply {
            id = View.generateViewId(); text = AppLang.t("تم چندرسانه‌ای (گیف، استیکر متحرک، فیلم)", "Multimedia theme (GIF, animated sticker, video)"); setTextColor(textColor)
        }
        val typeGroup = RadioGroup(activity).apply {
            orientation = RadioGroup.VERTICAL
            addView(rbStatic)
            addView(rbAnimated)
            addView(rbAnimated3D)
            addView(rbMultimedia)
        }
        root.addView(typeGroup)

        // قلم‌های متحرک طراحی آزاد؛ فقط وقتی «تم متحرک» انتخاب شده نمایش داده می‌شود
        val animBox = AnimatedThemeManager.buildPickerSection(activity, animPen) { animPen = it }
        // قلم‌های سه‌بعدی طراحی آزاد؛ فقط وقتی «تم متحرک سه‌بعدی» انتخاب شده نمایش داده می‌شود
        val animBox3D = AnimatedThemeManager.buildPickerSection(
            activity, animPen3D, AnimatedThemeManager.Variant.THREE_D
        ) { animPen3D = it }
        // انتخاب گیف / استیکر / فیلم؛ فقط وقتی «تم چندرسانه‌ای» انتخاب شده نمایش داده می‌شود
        val mmBox = MultimediaThemeUi.buildPickerSection(activity)
        fun updateTypeUi() {
            animBox.visibility = if (themeType == 1) View.VISIBLE else View.GONE
            animBox3D.visibility = if (themeType == 3) View.VISIBLE else View.GONE
            mmBox.visibility = if (themeType == 2) View.VISIBLE else View.GONE
        }
        root.addView(animBox)
        root.addView(animBox3D)
        root.addView(mmBox)

        typeGroup.check(
            when (themeType) {
                1 -> rbAnimated.id
                2 -> rbMultimedia.id
                3 -> rbAnimated3D.id
                else -> rbStatic.id
            }
        )
        typeGroup.setOnCheckedChangeListener { _, id ->
            themeType = when (id) {
                rbAnimated.id -> 1
                rbMultimedia.id -> 2
                rbAnimated3D.id -> 3
                else -> 0
            }
            updateTypeUi()
        }
        updateTypeUi()

        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        val downloadButton = android.widget.Button(activity).apply {
            text = AppLang.t("دانلود تم", "Download themes")
            setOnClickListener { showThemeDownloadInfo(activity) }
        }
        actionsRow.addView(downloadButton, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginEnd = dp(6)
        })

        val backgroundButton = android.widget.Button(activity).apply {
            text = AppLang.t("انتخاب / تنظیم پس‌زمینه", "Choose / set background")
            setOnClickListener {
                onPickBackground()
            }
        }
        actionsRow.addView(backgroundButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(actionsRow)

        root.addView(TextView(activity).apply {
            text = AppLang.t("پس‌زمینه فقط برای نمایش متن و کیبورد است و در PDF/عکس خروجی قرار نمی‌گیرد.", "The background is only for showing text and the keyboard and isn't put in PDF/image output.")
            setTextColor(secondary)
            textSize = 11f
            setPadding(0, dp(4), 0, dp(4))
        })

        root.addView(TextView(activity).apply {
            text = AppLang.t("تم رنگی", "Color theme")
            setTextColor(secondary)
            textSize = 12f
            setPadding(0, dp(10), 0, dp(4))
        })

        // کل دیالوگ اسکرول می‌شود (در حالت افقی هم همه‌چیز در دسترس است)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            list,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        fun refresh() {
            list.removeAllViews()
            themes.forEach { t ->
                val colors = if (dark) t.darkSwatch else t.lightSwatch
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        if (t.id == selected) setStroke(dp(2), primary)
                    }
                    setOnClickListener { selected = t.id; refresh() }
                }
                val swatchBox = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                colors.forEach { c ->
                    swatchBox.addView(View(activity).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(c)
                            setStroke(dp(1), secondary)
                        }
                    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                        marginEnd = dp(4)
                    })
                }
                row.addView(swatchBox)
                row.addView(TextView(activity).apply {
                    text = t.title
                    setTextColor(textColor)
                    textSize = 14f
                    setPadding(dp(10), 0, dp(10), 0)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(TextView(activity).apply {
                    text = if (t.id == selected) "✓" else ""
                    setTextColor(primary)
                    textSize = 18f
                })
                list.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) })
            }
        }

        modeGroup.check(if (dark) rbDark.id else rbLight.id)
        modeGroup.setOnCheckedChangeListener { _, id -> dark = (id == rbDark.id); refresh() }
        refresh()

        var applied = false
        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تم اپلیکیشن", "App theme"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("اعمال", "Apply"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        // با «انصراف» (یا بستن دیالوگ) فایل انتخاب‌شده‌ای که تأیید نشده دور ریخته می‌شود
        dialog.setOnDismissListener {
            if (!applied) MultimediaThemeManager.discardStaged(activity)
        }
        dialog.showStyled(MenuTarget.THEME_PICKER)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (themeType == 2 &&
                MultimediaThemeManager.stagedMedia(activity) == null &&
                !MultimediaThemeManager.hasMedia(activity)
            ) {
                Toast.makeText(
                    activity,
                    AppLang.t("برای تم چندرسانه‌ای ابتدا یک گیف، استیکر متحرک یا فیلم انتخاب کنید", "For a multimedia theme, first choose a GIF, animated sticker or video"),
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }
            applied = true
            prefs(activity).edit()
                .putBoolean(KEY_DARK, dark)
                .putString(KEY_THEME, selected)
                .apply()
            // فقط یکی از «تم متحرک»، «تم متحرک سه‌بعدی» و «تم چندرسانه‌ای» می‌تواند فعال باشد
            val v3D = AnimatedThemeManager.Variant.THREE_D
            if (themeType == 2) {
                MultimediaThemeManager.commitStaged(activity)
                MultimediaThemeManager.setEnabled(activity, true)
                AnimatedThemeManager.save(activity, false, animPen)
                AnimatedThemeManager.save(activity, false, animPen3D, v3D)
            } else {
                MultimediaThemeManager.discardStaged(activity)
                MultimediaThemeManager.setEnabled(activity, false)
                AnimatedThemeManager.save(activity, themeType == 1, animPen)
                AnimatedThemeManager.save(activity, themeType == 3, animPen3D, v3D)
            }
            dialog.dismiss()
            val target = nightModeFor(dark)
            if (AppCompatDelegate.getDefaultNightMode() != target) {
                // تغییر حالت، خودش صفحه را دوباره می‌سازد و onCreate تم جدید را می‌گیرد
                AppCompatDelegate.setDefaultNightMode(target)
            } else {
                activity.recreate()
            }
        }
    }
}
