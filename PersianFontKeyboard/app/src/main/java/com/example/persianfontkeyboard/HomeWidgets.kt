package com.example.persianfontkeyboard

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.widget.RemoteViews
import com.example.persianfontkeyboard.dictionary.DictionaryHubActivity
import com.example.persianfontkeyboard.dictionary.DictionaryWordWidget

/**
 * «ویجت صفحه اصلی» (Home Screen Widget): سه ویجت برنامه که روی صفحهٔ خانهٔ گوشی گذاشته می‌شوند.
 *  • واژهٔ روز دبیره  ([DailyWordWidget])
 *  • واژهٔ روز فرهنگ واژگان ([DictionaryWordWidget])
 *  • دسترسی سریع ([QuickAccessWidget])
 * صفحهٔ مدیریت: [HomeWidgetsActivity] (منوی اصلی ← «ویجت صفحه اصلی»).
 */
enum class HomeWidgetKind(val key: String, val providerClass: Class<*>, val emoji: String) {
    DAILY("daily", DailyWordWidget::class.java, "📅"),
    DICTIONARY("dictionary", DictionaryWordWidget::class.java, "📖"),
    QUICK("quick", QuickAccessWidget::class.java, "⚡");

    val title: String
        get() = when (this) {
            DAILY -> AppLang.t("واژهٔ روز دبیره", "Script word of the day")
            DICTIONARY -> AppLang.t("واژهٔ روز (فرهنگ واژگان)", "Word of the day (Dictionary)")
            QUICK -> AppLang.t("دسترسی سریع", "Quick access")
        }

    val description: String
        get() = when (this) {
            DAILY -> AppLang.t(
                "هر روز یک واژه با شکل دبیره، نگارش دبیرهٔ ایرانی، آوانویسی، معنی و دکمهٔ تلفظ.",
                "A new word every day with its script form, Iranian-script writing, transcription, meaning and a pronunciation button."
            )
            DICTIONARY -> AppLang.t(
                "هر روز یک واژه از علاقه‌مندی‌ها یا همهٔ دیکشنری‌های شما؛ با لمس، صفحهٔ کامل واژه باز می‌شود.",
                "A word a day from your favorites or all your dictionaries; tap it to open the full word page."
            )
            QUICK -> AppLang.t(
                "چهار میانبر: نوشتن، فرهنگ واژگان، واژهٔ روز و تبدیل متن به دبیره.",
                "Four shortcuts: write, Dictionary, word of the day and convert text to a script."
            )
        }
}

/** تنظیمات ظاهر و رفتار ویجت‌ها (در حافظهٔ برنامه ذخیره می‌شود و روی همهٔ نسخه‌های هر ویجت اعمال می‌شود). */
object HomeWidgetSettings {

    private const val PREFS = "home_widget_prefs"
    private const val KEY_SHOW_IRANIAN = "show_iranian"
    private const val KEY_SHOW_SPEAK = "show_speak"
    private const val KEY_SHOW_MEANING = "show_meaning"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_DICT_SOURCE = "dict_source"

    enum class Theme(val key: String) {
        CREAM("cream"), DARK("dark"), TEAL("teal"), GLASS("glass"), SYSTEM("system");

        fun title(): String = when (this) {
            CREAM -> AppLang.t("کاغذی", "Paper")
            DARK -> AppLang.t("تیره", "Dark")
            TEAL -> AppLang.t("فیروزه‌ای", "Teal")
            GLASS -> AppLang.t("شیشه‌ای", "Glass")
            SYSTEM -> AppLang.t("خودکار", "Auto")
        }
    }

    enum class TextSize(val key: String, val scale: Float) {
        SMALL("small", 0.88f), NORMAL("normal", 1f), LARGE("large", 1.2f);

        fun title(): String = when (this) {
            SMALL -> AppLang.t("کوچک", "Small")
            NORMAL -> AppLang.t("معمولی", "Normal")
            LARGE -> AppLang.t("بزرگ", "Large")
        }
    }

    enum class DictSource(val key: String) {
        FAVORITES_FIRST("fav_first"), ALL("all");

        fun title(): String = when (this) {
            FAVORITES_FIRST -> AppLang.t("اول علاقه‌مندی‌ها", "Favorites first")
            ALL -> AppLang.t("همهٔ واژه‌ها", "All words")
        }
    }

    /** رنگ‌ها و پس‌زمینهٔ یک تم. [glyph] رنگ واژه‌ای است که به‌صورت تصویر کشیده می‌شود. */
    data class Palette(val bgRes: Int, val primary: Int, val secondary: Int, val glyph: Int)

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun defaultTheme(kind: HomeWidgetKind): Theme = when (kind) {
        HomeWidgetKind.DAILY -> Theme.CREAM       // همان ظاهر قبلی
        HomeWidgetKind.DICTIONARY -> Theme.TEAL   // همان ظاهر قبلی
        HomeWidgetKind.QUICK -> Theme.DARK
    }

    fun theme(c: Context, kind: HomeWidgetKind): Theme {
        val key = prefs(c).getString("theme_${kind.key}", null)
        return Theme.values().firstOrNull { it.key == key } ?: defaultTheme(kind)
    }

    fun setTheme(c: Context, kind: HomeWidgetKind, theme: Theme) {
        prefs(c).edit().putString("theme_${kind.key}", theme.key).apply()
    }

    fun showIranian(c: Context): Boolean = prefs(c).getBoolean(KEY_SHOW_IRANIAN, true)
    fun setShowIranian(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_SHOW_IRANIAN, v).apply()

    fun showSpeak(c: Context): Boolean = prefs(c).getBoolean(KEY_SHOW_SPEAK, true)
    fun setShowSpeak(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_SHOW_SPEAK, v).apply()

    fun showMeaning(c: Context): Boolean = prefs(c).getBoolean(KEY_SHOW_MEANING, true)
    fun setShowMeaning(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_SHOW_MEANING, v).apply()

    fun textSize(c: Context): TextSize {
        val key = prefs(c).getString(KEY_TEXT_SIZE, null)
        return TextSize.values().firstOrNull { it.key == key } ?: TextSize.NORMAL
    }

    fun setTextSize(c: Context, v: TextSize) = prefs(c).edit().putString(KEY_TEXT_SIZE, v.key).apply()

    fun dictSource(c: Context): DictSource {
        val key = prefs(c).getString(KEY_DICT_SOURCE, null)
        return DictSource.values().firstOrNull { it.key == key } ?: DictSource.FAVORITES_FIRST
    }

    fun setDictSource(c: Context, v: DictSource) = prefs(c).edit().putString(KEY_DICT_SOURCE, v.key).apply()

    fun palette(c: Context, kind: HomeWidgetKind): Palette {
        var t = theme(c, kind)
        if (t == Theme.SYSTEM) {
            val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            t = if (night) Theme.DARK else Theme.CREAM
        }
        return when (t) {
            Theme.DARK -> Palette(R.drawable.widget_bg_dark, Color.WHITE, Color.parseColor("#B3FFFFFF"), Color.WHITE)
            Theme.TEAL -> Palette(R.drawable.widget_dictionary_bg, Color.WHITE, Color.parseColor("#CCFFFFFF"), Color.WHITE)
            Theme.GLASS -> Palette(R.drawable.widget_bg_glass, Color.WHITE, Color.parseColor("#CCFFFFFF"), Color.WHITE)
            else -> Palette(R.drawable.widget_bg, Color.parseColor("#2B2B2B"), Color.parseColor("#5A5A5A"), Color.parseColor("#2B2B2B"))
        }
    }
}

/** افزودن ویجت به صفحهٔ خانه و تازه‌سازی ویجت‌ها. */
object HomeWidgetHelper {

    private const val TAG = "HomeWidgets"

    fun ids(c: Context, kind: HomeWidgetKind): IntArray =
        try {
            AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, kind.providerClass))
        } catch (e: Exception) {
            IntArray(0)
        }

    fun count(c: Context, kind: HomeWidgetKind): Int = ids(c, kind).size

    /** آیا لانچر گوشی افزودن مستقیم ویجت را پشتیبانی می‌کند؟ (اندروید ۸ به بالا) */
    fun canPin(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            AppWidgetManager.getInstance(c).isRequestPinAppWidgetSupported
        } catch (e: Exception) {
            false
        }
    }

    /** درخواست افزودن ویجت؛ سیستم از کاربر تأیید می‌گیرد. false یعنی باید دستی اضافه شود. */
    fun requestPin(c: Context, kind: HomeWidgetKind): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val manager = AppWidgetManager.getInstance(c)
            if (!manager.isRequestPinAppWidgetSupported) return false
            manager.requestPinAppWidget(ComponentName(c, kind.providerClass), null, null)
        } catch (e: Exception) {
            Log.e(TAG, "requestPin failed", e)
            false
        }
    }

    /** ویجت‌های همین نوع را تازه می‌کند (غیرمسدودکننده؛ onUpdate خودِ ویجت اجرا می‌شود). */
    fun refresh(c: Context, kind: HomeWidgetKind) {
        val ids = ids(c, kind)
        if (ids.isEmpty()) return
        try {
            c.sendBroadcast(
                Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setClass(c, kind.providerClass)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        } catch (e: Exception) {
            Log.e(TAG, "refresh failed", e)
        }
    }

    fun refreshAll(c: Context) {
        for (kind in HomeWidgetKind.values()) refresh(c, kind)
    }
}

/** ویجت «دسترسی سریع»: چهار میانبر به نوشتن، فرهنگ واژگان، واژهٔ روز و تبدیل متن به دبیره. */
class QuickAccessWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            try {
                manager.updateAppWidget(id, build(context, id))
            } catch (e: Exception) {
                Log.e("HomeWidgets", "Quick widget update failed", e)
            }
        }
    }

    private fun open(c: Context, id: Int, slot: Int, target: Class<*>): PendingIntent =
        PendingIntent.getActivity(
            c, id * 10 + slot, Intent(c, target),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun build(c: Context, id: Int): RemoteViews {
        val pal = HomeWidgetSettings.palette(c, HomeWidgetKind.QUICK)
        val scale = HomeWidgetSettings.textSize(c).scale
        val v = RemoteViews(c.packageName, R.layout.widget_quick_access)
        v.setInt(R.id.quick_root, "setBackgroundResource", pal.bgRes)

        data class Tile(val tile: Int, val icon: Int, val label: Int, val fa: String, val en: String, val target: Class<*>)
        val tiles = listOf(
            Tile(R.id.quick_tile_write, R.id.quick_icon_write, R.id.quick_label_write, "نوشتن", "Write", MainActivity::class.java),
            Tile(R.id.quick_tile_dictionary, R.id.quick_icon_dictionary, R.id.quick_label_dictionary, "واژگان", "Dictionary", DictionaryHubActivity::class.java),
            Tile(R.id.quick_tile_daily, R.id.quick_icon_daily, R.id.quick_label_daily, "واژهٔ روز", "Daily word", DailyWordActivity::class.java),
            Tile(R.id.quick_tile_converter, R.id.quick_icon_converter, R.id.quick_label_converter, "تبدیل", "Convert", ScriptConverterActivity::class.java)
        )
        tiles.forEachIndexed { index, t ->
            val name = AppLang.t(t.fa, t.en)
            v.setTextViewText(t.label, name)
            v.setTextColor(t.label, pal.primary)
            v.setTextViewTextSize(t.label, TypedValue.COMPLEX_UNIT_SP, 10.5f * scale)
            v.setTextViewTextSize(t.icon, TypedValue.COMPLEX_UNIT_SP, 22f * scale)
            v.setContentDescription(t.tile, name)
            v.setOnClickPendingIntent(t.tile, open(c, id, index, t.target))
        }
        return v
    }
}
