package com.example.persianfontkeyboard

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/**
 * «ویجت صفحه اصلی»: افزودن ویجت‌های برنامه به صفحهٔ خانهٔ گوشی و تنظیم ظاهر و رفتارشان.
 * منوی اصلی ← «ویجت صفحه اصلی».
 *
 * هر تغییر بلافاصله ذخیره و روی ویجت‌های موجود اعمال می‌شود ([HomeWidgetHelper.refresh]).
 */
class HomeWidgetsActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("ویجت صفحه اصلی", "Home screen widget")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.HOME_WIDGET)
    }

    /** با بازگشت از پنجرهٔ تأیید سیستم یا لانچر، شمارندهٔ «روی صفحهٔ اصلی» به‌روز می‌شود. */
    override fun onResume() {
        super.onResume()
        build()
    }

    // ------------------------------------------------------------------ ابزارهای ساخت UI

    private fun params(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun label(text: String, sizeSp: Float, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = AppLang.textDirection
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        }

    private fun accentButton(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 12.5f
            isAllCaps = false
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            setOnClickListener { onClick() }
        }

    private fun card(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

    /** ردیف دکمه‌های انتخابی (چیپ)؛ مورد انتخاب‌شده با رنگ تأکید نشان داده می‌شود. */
    private fun <T> chips(items: List<T>, selected: T, title: (T) -> String, onPick: (T) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (item in items) {
            val on = item == selected
            row.addView(
                Button(this).apply {
                    text = title(item)
                    textSize = 11.5f
                    isAllCaps = false
                    setTextColor(if (on) color(R.attr.appOnAccent) else textColor())
                    backgroundTintList = ColorStateList.valueOf(if (on) color(R.attr.appAccent) else color(R.attr.appBackground))
                    setOnClickListener { if (!on) onPick(item) }
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { marginEnd = dp(6) }
            )
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun switchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit): SwitchCompat =
        SwitchCompat(this).apply {
            this.text = text
            setTextColor(textColor())
            textSize = 13f
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }

    // ------------------------------------------------------------------ صفحه

    private fun build() {
        content.removeAllViews()

        content.addView(
            label(
                AppLang.t(
                    "ویجت‌های دبیره ایرانی را روی صفحهٔ اصلی گوشی بگذارید. ظاهر هر ویجت را اینجا تنظیم کنید؛ تغییرها بلافاصله روی ویجت‌های موجود اعمال می‌شود.",
                    "Put Iranian Script widgets on your phone's home screen. Set how each widget looks here; changes apply to the existing widgets right away."
                ),
                12.5f
            ),
            params()
        )

        for (kind in HomeWidgetKind.values()) content.addView(widgetCard(kind), params(12))

        // ---- تنظیمات مشترک
        val settings = card()
        settings.addView(label(AppLang.t("⚙️ تنظیمات ویجت‌ها", "⚙️ Widget settings"), 14f, bold = true), params())
        settings.addView(
            label(
                AppLang.t("این گزینه‌ها روی ویجت‌های «واژهٔ روز» (دبیره و فرهنگ واژگان) اعمال می‌شود.", "These options apply to the “Word of the day” widgets (Script and Dictionary)."),
                11f
            ),
            params(2)
        )
        settings.addView(
            switchRow(AppLang.t("نمایش نگارش دبیرهٔ ایرانی", "Show Iranian-script writing"), HomeWidgetSettings.showIranian(this)) {
                HomeWidgetSettings.setShowIranian(this, it)
                HomeWidgetHelper.refreshAll(this)
            },
            params(10)
        )
        settings.addView(
            switchRow(AppLang.t("نمایش دکمهٔ تلفظ 🔈", "Show the pronunciation button 🔈"), HomeWidgetSettings.showSpeak(this)) {
                HomeWidgetSettings.setShowSpeak(this, it)
                HomeWidgetHelper.refreshAll(this)
            },
            params(6)
        )
        settings.addView(
            switchRow(AppLang.t("نمایش معنی و آوانویسی", "Show meaning and transcription"), HomeWidgetSettings.showMeaning(this)) {
                HomeWidgetSettings.setShowMeaning(this, it)
                HomeWidgetHelper.refreshAll(this)
            },
            params(6)
        )

        settings.addView(label(AppLang.t("اندازهٔ نوشته", "Text size"), 12.5f, bold = true), params(14))
        settings.addView(
            chips(HomeWidgetSettings.TextSize.values().toList(), HomeWidgetSettings.textSize(this), { it.title() }) {
                HomeWidgetSettings.setTextSize(this, it)
                HomeWidgetHelper.refreshAll(this)
                build()
            },
            params(4)
        )

        settings.addView(label(AppLang.t("منبع واژهٔ ویجت فرهنگ واژگان", "Word source of the Dictionary widget"), 12.5f, bold = true), params(14))
        settings.addView(
            chips(HomeWidgetSettings.DictSource.values().toList(), HomeWidgetSettings.dictSource(this), { it.title() }) {
                HomeWidgetSettings.setDictSource(this, it)
                HomeWidgetHelper.refresh(this, HomeWidgetKind.DICTIONARY)
                build()
            },
            params(4)
        )
        content.addView(settings, params(12))

        content.addView(
            accentButton(AppLang.t("🔄 به‌روزرسانی همهٔ ویجت‌ها", "🔄 Refresh all widgets")) {
                HomeWidgetHelper.refreshAll(this)
                Toast.makeText(this, AppLang.t("ویجت‌ها به‌روز شدند", "Widgets refreshed"), Toast.LENGTH_SHORT).show()
            },
            params(14)
        )
        content.addView(
            accentButton(AppLang.t("❓ راهنمای افزودن دستی", "❓ How to add manually")) { showManualHelp() },
            params(6)
        )
    }

    private fun widgetCard(kind: HomeWidgetKind): View {
        val box = card()
        box.addView(label("${kind.emoji}  ${kind.title}", 14f, bold = true), params())
        box.addView(label(kind.description, 11.5f), params(4))

        val n = HomeWidgetHelper.count(this, kind)
        box.addView(
            label(
                if (n == 0) AppLang.t("هنوز روی صفحهٔ اصلی نیست", "Not on your home screen yet")
                else AppLang.t("روی صفحهٔ اصلی: $n ویجت", "On your home screen: $n"),
                11f
            ),
            params(6)
        )

        box.addView(label(AppLang.t("تم ویجت", "Widget theme"), 12.5f, bold = true), params(10))
        box.addView(
            chips(HomeWidgetSettings.Theme.values().toList(), HomeWidgetSettings.theme(this, kind), { it.title() }) { picked ->
                HomeWidgetSettings.setTheme(this, kind, picked)
                HomeWidgetHelper.refresh(this, kind)
                build()
            },
            params(4)
        )
        box.addView(accentButton(AppLang.t("➕ افزودن به صفحهٔ اصلی", "➕ Add to home screen")) { addToHome(kind) }, params(10))
        return box
    }

    private fun addToHome(kind: HomeWidgetKind) {
        if (HomeWidgetHelper.requestPin(this, kind)) {
            Toast.makeText(
                this,
                AppLang.t("در پنجرهٔ سیستم، «افزودن» را بزنید تا ویجت روی صفحهٔ اصلی بیاید", "In the system window, tap “Add” to put the widget on your home screen"),
                Toast.LENGTH_LONG
            ).show()
        } else {
            showManualHelp()
        }
    }

    private fun showManualHelp() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن ویجت به صفحهٔ اصلی", "Add a widget to the home screen"))
            .setMessage(
                AppLang.t(
                    "۱) انگشت را روی یک جای خالی از صفحهٔ اصلی گوشی نگه دارید.\n" +
                        "۲) «ویجت‌ها» (Widgets) را بزنید.\n" +
                        "۳) «دبیره ایرانی» را پیدا کنید و ویجت دلخواه را روی صفحه بکشید و رها کنید.\n\n" +
                        "با کشیدن گوشه‌های ویجت می‌توانید اندازه‌اش را تغییر دهید. ظاهر و گزینه‌های هر ویجت را از همین صفحه تنظیم کنید.",
                    "1) Hold your finger on an empty spot of the home screen.\n" +
                        "2) Tap “Widgets”.\n" +
                        "3) Find “Iranian Script”, then drag the widget you want onto the screen.\n\n" +
                        "Drag the widget's corners to resize it. Set the look and options of each widget from this page."
                )
            )
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.HOME_WIDGET)
    }
}
