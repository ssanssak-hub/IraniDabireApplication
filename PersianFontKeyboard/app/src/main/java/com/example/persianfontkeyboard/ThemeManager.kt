package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate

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

    /** swatch: [پس‌زمینه، سطح، نوار بالا، رنگ اصلی] برای پیش‌نمایش در دیالوگ */
    class AppTheme(
        val id: String,
        val title: String,
        val styleRes: Int,
        val lightSwatch: IntArray,
        val darkSwatch: IntArray
    )

    val themes: List<AppTheme> = listOf(
        AppTheme("classic", "کلاسیک (پیش‌فرض)", R.style.Theme_PersianFontKeyboard,
            intArrayOf(0xFFF4F5F9.toInt(), 0xFFFFFFFF.toInt(), 0xFF2E3A59.toInt(), 0xFF1565C0.toInt()),
            intArrayOf(0xFF111318.toInt(), 0xFF1E1E1E.toInt(), 0xFF20263A.toInt(), 0xFFB9C5FF.toInt())),
        AppTheme("nord", "نُرد (Nord)", R.style.Theme_PersianFontKeyboard_Nord,
            intArrayOf(0xFFECEFF4.toInt(), 0xFFE5E9F0.toInt(), 0xFF5E81AC.toInt(), 0xFF5E81AC.toInt()),
            intArrayOf(0xFF2E3440.toInt(), 0xFF3B4252.toInt(), 0xFF434C5E.toInt(), 0xFF88C0D0.toInt())),
        AppTheme("dracula", "دراکولا (Dracula)", R.style.Theme_PersianFontKeyboard_Dracula,
            intArrayOf(0xFFF8F8F2.toInt(), 0xFFFFFFFF.toInt(), 0xFF6D4AB8.toInt(), 0xFF6D4AB8.toInt()),
            intArrayOf(0xFF282A36.toInt(), 0xFF343746.toInt(), 0xFF44475A.toInt(), 0xFFBD93F9.toInt())),
        AppTheme("solarized", "سولاریزد (Solarized)", R.style.Theme_PersianFontKeyboard_Solarized,
            intArrayOf(0xFFFDF6E3.toInt(), 0xFFEEE8D5.toInt(), 0xFF268BD2.toInt(), 0xFF268BD2.toInt()),
            intArrayOf(0xFF002B36.toInt(), 0xFF073642.toInt(), 0xFF0A4A5A.toInt(), 0xFF2AA198.toInt())),
        AppTheme("gruvbox", "گراوباکس (Gruvbox)", R.style.Theme_PersianFontKeyboard_Gruvbox,
            intArrayOf(0xFFFBF1C7.toInt(), 0xFFEBDBB2.toInt(), 0xFFAF3A03.toInt(), 0xFFAF3A03.toInt()),
            intArrayOf(0xFF282828.toInt(), 0xFF3C3836.toInt(), 0xFF504945.toInt(), 0xFFFABD2F.toInt())),
        AppTheme("monokai", "مونوکای (Monokai)", R.style.Theme_PersianFontKeyboard_Monokai,
            intArrayOf(0xFFFAFAF5.toInt(), 0xFFFFFFFF.toInt(), 0xFF4E7D00.toInt(), 0xFF4E7D00.toInt()),
            intArrayOf(0xFF272822.toInt(), 0xFF3E3D32.toInt(), 0xFF49483E.toInt(), 0xFFA6E22E.toInt())),
        AppTheme("material", "متریال بنفش (Material You)", R.style.Theme_PersianFontKeyboard_Material,
            intArrayOf(0xFFFEF7FF.toInt(), 0xFFF3EDF7.toInt(), 0xFF6750A4.toInt(), 0xFF6750A4.toInt()),
            intArrayOf(0xFF141218.toInt(), 0xFF211F26.toInt(), 0xFF2B2930.toInt(), 0xFFD0BCFF.toInt())),
        AppTheme("catppuccin", "کاتپوچین (Catppuccin)", R.style.Theme_PersianFontKeyboard_Catppuccin,
            intArrayOf(0xFFEFF1F5.toInt(), 0xFFE6E9EF.toInt(), 0xFF8839EF.toInt(), 0xFF8839EF.toInt()),
            intArrayOf(0xFF1E1E2E.toInt(), 0xFF313244.toInt(), 0xFF45475A.toInt(), 0xFFCBA6F7.toInt())),
        AppTheme("tokyonight", "توکیو شب (Tokyo Night)", R.style.Theme_PersianFontKeyboard_TokyoNight,
            intArrayOf(0xFFE1E2E7.toInt(), 0xFFD5D6DB.toInt(), 0xFF2E7DE9.toInt(), 0xFF2E7DE9.toInt()),
            intArrayOf(0xFF1A1B26.toInt(), 0xFF24283B.toInt(), 0xFF292E42.toInt(), 0xFF7AA2F7.toInt())),
        AppTheme("github", "گیت‌هاب (GitHub)", R.style.Theme_PersianFontKeyboard_GitHub,
            intArrayOf(0xFFF6F8FA.toInt(), 0xFFFFFFFF.toInt(), 0xFF0969DA.toInt(), 0xFF0969DA.toInt()),
            intArrayOf(0xFF0D1117.toInt(), 0xFF161B22.toInt(), 0xFF21262D.toInt(), 0xFF58A6FF.toInt())),
        AppTheme("onedark", "وان دارک (One Dark)", R.style.Theme_PersianFontKeyboard_OneDark,
            intArrayOf(0xFFFAFAFA.toInt(), 0xFFF0F0F1.toInt(), 0xFF4078F2.toInt(), 0xFF4078F2.toInt()),
            intArrayOf(0xFF282C34.toInt(), 0xFF21252B.toInt(), 0xFF2C313A.toInt(), 0xFF61AFEF.toInt())),
        AppTheme("rosepine", "رز پاین (Rosé Pine)", R.style.Theme_PersianFontKeyboard_RosePine,
            intArrayOf(0xFFFAF4ED.toInt(), 0xFFFFFAF3.toInt(), 0xFF7F6A9E.toInt(), 0xFF7F6A9E.toInt()),
            intArrayOf(0xFF191724.toInt(), 0xFF1F1D2E.toInt(), 0xFF26233A.toInt(), 0xFFC4A7E7.toInt())),
        AppTheme("sunset", "غروب (Sunset)", R.style.Theme_PersianFontKeyboard_Sunset,
            intArrayOf(0xFFFFF5EB.toInt(), 0xFFFFE8D1.toInt(), 0xFFD9481F.toInt(), 0xFFD9481F.toInt()),
            intArrayOf(0xFF1F1410.toInt(), 0xFF2E1D16.toInt(), 0xFF3A241B.toInt(), 0xFFFF8A5B.toInt())),
        AppTheme("ocean", "اقیانوس (Ocean)", R.style.Theme_PersianFontKeyboard_Ocean,
            intArrayOf(0xFFEAF7FB.toInt(), 0xFFD7EFF6.toInt(), 0xFF007C91.toInt(), 0xFF007C91.toInt()),
            intArrayOf(0xFF071F26.toInt(), 0xFF0D303A.toInt(), 0xFF0F6B7A.toInt(), 0xFF4DD0E1.toInt())),
        AppTheme("forest", "جنگل (Forest)", R.style.Theme_PersianFontKeyboard_Forest,
            intArrayOf(0xFFF0F7EF.toInt(), 0xFFE1EFDE.toInt(), 0xFF2E7D32.toInt(), 0xFF2E7D32.toInt()),
            intArrayOf(0xFF101B12.toInt(), 0xFF1B2A1D.toInt(), 0xFF2E6135.toInt(), 0xFF81C784.toInt())),
        AppTheme("sakura", "ساکورا (Sakura)", R.style.Theme_PersianFontKeyboard_Sakura,
            intArrayOf(0xFFFFF5F8.toInt(), 0xFFFFE4EC.toInt(), 0xFFC2185B.toInt(), 0xFFC2185B.toInt()),
            intArrayOf(0xFF24151B.toInt(), 0xFF352027.toInt(), 0xFF7A2946.toInt(), 0xFFFF80AB.toInt())),
        AppTheme("midnight", "نیمه‌شب (Midnight)", R.style.Theme_PersianFontKeyboard_Midnight,
            intArrayOf(0xFFEFF3FF.toInt(), 0xFFE0E7FF.toInt(), 0xFF3949AB.toInt(), 0xFF3949AB.toInt()),
            intArrayOf(0xFF0B1020.toInt(), 0xFF141B31.toInt(), 0xFF202B52.toInt(), 0xFF8EA2FF.toInt()))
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
            else putString(KEY_BACKGROUND_PATH, path)
        }.apply()
    }

    fun showThemeDownloadInfo(activity: Activity) {
        val url = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-"
        AlertDialog.Builder(activity)
            .setTitle("دانلود تم")
            .setMessage(
                "تم‌های آمادهٔ جدید (اقیانوس، جنگل، ساکورا و نیمه‌شب) همین حالا داخل برنامه هستند. " +
                "برای دریافت فایل‌ها و نسخه‌های جدید، صفحهٔ رسمی پروژه را باز کنید."
            )
            .setPositiveButton("باز کردن صفحهٔ دانلود") { _, _ ->
                runCatching {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }
            .setNegativeButton("باشه", null)
            .show()
    }

    private fun nightModeFor(dark: Boolean) =
        if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO

    /** باید قبل از super.onCreate هر Activity صدا زده شود. */
    fun apply(activity: Activity) {
        // پس‌زمینهٔ سراسری باید روی همهٔ Activityها نیز قابل اعمال باشد.
        KeyboardBackgroundManager.ensureLifecycle(activity)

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
            text = "حالت روشن / تیره"
            setTextColor(secondary)
            textSize = 12f
        })

        val rbLight = RadioButton(activity).apply {
            id = View.generateViewId(); text = "روشن"; setTextColor(textColor)
        }
        val rbDark = RadioButton(activity).apply {
            id = View.generateViewId(); text = "تیره"; setTextColor(textColor)
        }
        val modeGroup = RadioGroup(activity).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(rbLight)
            addView(rbDark)
        }
        root.addView(modeGroup)

        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        val downloadButton = android.widget.Button(activity).apply {
            text = "دانلود تم"
            setOnClickListener { showThemeDownloadInfo(activity) }
        }
        actionsRow.addView(downloadButton, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginEnd = dp(6)
        })

        val backgroundButton = android.widget.Button(activity).apply {
            text = "انتخاب / تنظیم پس‌زمینه"
            setOnClickListener {
                onPickBackground()
            }
        }
        actionsRow.addView(backgroundButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(actionsRow)

        root.addView(TextView(activity).apply {
            text = "پس‌زمینه فقط برای نمایش متن و کیبورد است و در PDF/عکس خروجی قرار نمی‌گیرد."
            setTextColor(secondary)
            textSize = 11f
            setPadding(0, dp(4), 0, dp(4))
        })

        root.addView(TextView(activity).apply {
            text = "تم رنگی"
            setTextColor(secondary)
            textSize = 12f
            setPadding(0, dp(10), 0, dp(4))
        })

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(list) }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(320))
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

        AlertDialog.Builder(activity)
            .setTitle("تم اپلیکیشن")
            .setView(root)
            .setPositiveButton("اعمال") { _, _ ->
                prefs(activity).edit()
                    .putBoolean(KEY_DARK, dark)
                    .putString(KEY_THEME, selected)
                    .apply()
                val target = nightModeFor(dark)
                if (AppCompatDelegate.getDefaultNightMode() != target) {
                    // تغییر حالت، خودش صفحه را دوباره می‌سازد و onCreate تم جدید را می‌گیرد
                    AppCompatDelegate.setDefaultNightMode(target)
                } else {
                    activity.recreate()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
