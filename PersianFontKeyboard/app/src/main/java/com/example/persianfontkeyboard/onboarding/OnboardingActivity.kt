package com.example.persianfontkeyboard.onboarding

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.text.InputFilter
import android.text.InputType
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.doAfterTextChanged
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.AppLang

/**
 * صفحهٔ «تور آموزشی اولیه» (آیتم منوی اصلی).
 *
 * فایل تور همراه خود برنامه است و بدون هیچ دانلودی از همان اول کار می‌کند. کاربر می‌تواند نسخهٔ
 * جدیدتر را از مخزن عمومی گیت‌هاب دستی دانلود/بروزرسانی کند یا بروزرسانی خودکار را روشن کند
 * (فقط اطلاع بده / نصب خودکار، روزانه یا هفتگی، فقط وای‌فای). توضیح هر دکمهٔ این صفحه هم
 * (مثل بقیهٔ دکمه‌های برنامه) از همان فایل تور خوانده و هنگام لمس نشان داده می‌شود.
 */
class OnboardingActivity : AppCompatActivity() {

    companion object {
        // کلیدهای دکمه‌های همین صفحه؛ همین نام‌ها در فایل تور («item») نوشته می‌شوند
        const val KEY_ENABLE = "onboarding_enable"
        const val KEY_DOWNLOAD = "onboarding_download"
        const val KEY_UPDATE = "onboarding_update"
        const val KEY_CHECK = "onboarding_check"
        const val KEY_DELETE = "onboarding_delete"
        const val KEY_EDIT = "onboarding_edit"
        const val KEY_DURATION = "onboarding_duration"
        const val KEY_COUNT = "onboarding_count"
        const val KEY_POSITION = "onboarding_position"
        const val KEY_PROGRESS = "onboarding_progress"
        const val KEY_AUTOCHECK = "onboarding_autocheck"
        const val KEY_INTERVAL = "onboarding_interval"
        const val KEY_WIFI = "onboarding_wifi"
        const val KEY_INFO = "onboarding_info"
        const val KEY_EFFECTS = "onboarding_effects"
        const val KEY_TEXTSTYLE = "onboarding_textstyle"
        const val KEY_PREVIEW = "onboarding_preview"
        const val KEY_RESET = "onboarding_reset"
        const val KEY_RESET_EDITS = "onboarding_reset_edits"

        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }

    private lateinit var content: LinearLayout

    /** ظاهر متن از «تنظیمات متن» برنامه (یا null اگر کاربر هماهنگی را خاموش کرده). */
    private var textStyle: OnboardingTextStyle.Style? = null

    private fun dp(v: Int) = OnboardingUi.dp(this, v)
    private fun themed(attr: Int, fallback: Int) = OnboardingUi.themed(this, attr, fallback)
    private fun accent() = themed(R.attr.appAccent, 0xFF6C4CF1.toInt())
    private fun onAccent() = themed(R.attr.appOnAccent, Color.WHITE)
    private fun surface() = themed(R.attr.appSurface, Color.WHITE)
    private fun textColor() = OnboardingTextStyle.color(textStyle, themed(R.attr.appText, 0xFF1B1B1F.toInt()))
    private fun subColor() = themed(R.attr.appSecondaryText, 0xFF6B6B76.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(themed(R.attr.appBackground, Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(themed(R.attr.appToolbar, accent()))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(R.drawable.ic_back)
                setColorFilter(themed(R.attr.appToolbarText, android.graphics.Color.WHITE))
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("تور آموزشی اولیه", "Intro tour")
                setTextColor(themed(R.attr.appToolbarText, Color.WHITE))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.ONBOARDING)
    }

    override fun onResume() {
        super.onResume()
        render()
        maybeAutoCheck()
    }

    // ------------------------------------------------------------ ساخت صفحه

    private fun render() {
        if (!::content.isInitialized) return
        content.removeAllViews()
        textStyle = OnboardingTextStyle.load(this)
        val tf = OnboardingStore.load(this)
        val installed = tf != null
        val active = OnboardingSettings.isActive(this)
        val hasDownloaded = tf?.source == TourSource.DOWNLOADED

        content.addView(headerCard(tf, active))

        content.addView(section(AppLang.t("🎚️ وضعیت", "🎚️ Status")))
        content.addView(
            switchRow("🧭", AppLang.t("فعال‌سازی تور آموزشی", "Enable the intro tour"),
                if (installed) AppLang.t("با لمس هر دکمه، توضیح همان دکمه نشان داده می‌شود", "Tapping any button shows that button's explanation")
                else AppLang.t("فایل تور در دسترس نیست؛ «دانلود تور از مخزن» را بزنید", "The tour file isn't available; tap “Download tour from repository”"),
                active, KEY_ENABLE
            ) { onToggleEnabled(it) }
        )

        content.addView(section(AppLang.t("📥 فایل تور (همراه برنامه + بروزرسانی از گیت‌هاب)", "📥 Tour file (bundled with the app + updates from GitHub)")))
        content.addView(
            actionRow("⬇️", AppLang.t("دانلود تور از مخزن", "Download tour from repository"),
                AppLang.t("دانلود لازم نیست؛ این دکمه آخرین نسخهٔ منتشرشده را همین حالا می‌گیرد", "No download is required; this button fetches the latest published version right now"),
                null, KEY_DOWNLOAD
            ) { doDownload() }
        )
        val newer = OnboardingStore.updateAvailable(this)
        content.addView(
            actionRow("🔄", AppLang.t("بروزرسانی تور اولیه", "Update the intro tour"), AppLang.t("فقط اگر نسخهٔ جدیدتری باشد دریافت و نصب می‌شود", "Only downloads and installs if there is a newer version"),
                if (newer) AppLang.t("جدید", "New") else null, KEY_UPDATE, dim = !installed
            ) { doUpdate() }
        )
        content.addView(
            actionRow("🔎", AppLang.t("بررسی نسخهٔ جدید تور اولیه", "Check for a new tour version"), AppLang.t("فقط مقایسه می‌کند و چیزی نصب نمی‌کند", "Only compares; installs nothing"),
                null, KEY_CHECK
            ) { doCheck() }
        )
        content.addView(
            actionRow("↩️", AppLang.t("بازگشت به نسخهٔ داخلی", "Back to the built-in version"),
                if (hasDownloaded) AppLang.t("نسخهٔ دانلودشده پاک می‌شود؛ تنظیمات و ویرایش‌های شما می‌ماند", "The downloaded version is deleted; your settings and edits stay")
                else AppLang.t("در حال استفاده از نسخهٔ داخلی برنامه هستید", "You are using the app's built-in version"),
                null, KEY_DELETE, dim = !hasDownloaded
            ) { doDelete() }
        )
        content.addView(
            actionRow("🆔", AppLang.t("اطلاعات نسخه", "Version info"), AppLang.t("شمارهٔ نسخه، شناسهٔ یکتا، منبع و زمان آخرین بررسی", "Version number, unique ID, source and last check time"),
                null, KEY_INFO, dim = !installed
            ) { needFile { showInfo() } }
        )

        content.addView(section(AppLang.t("⏱️ نحوهٔ نمایش پیام", "⏱️ How messages are shown")))
        val sec = OnboardingSettings.durationSec(this)
        content.addView(
            actionRow("⏳", AppLang.t("مدت نمایش پیام", "Message display time"), AppLang.t("با لغزنده یا عدد دلخواه؛ بی‌نهایت = تا وقتی خودتان ببندید", "With the slider or any number; infinite = until you close it yourself"),
                if (sec == 0) AppLang.t("بی‌نهایت", "Infinite") else OnboardingUi.fa(sec) + AppLang.t(" ثانیه", " seconds"), KEY_DURATION
            ) { pickDuration() }
        )
        val maxShows = OnboardingSettings.maxShows(this)
        content.addView(
            actionRow("🔢", AppLang.t("تعداد دفعات نمایش", "Number of times shown"), AppLang.t("هر پیام حداکثر چند بار نشان داده شود (پیش‌فرض ۱ بار)", "How many times each message may be shown at most (default 1 time)"),
                if (maxShows == 0) AppLang.t("نامحدود", "Unlimited") else OnboardingUi.fa(maxShows) + AppLang.t(" بار", " times"), KEY_COUNT
            ) { pickCount() }
        )
        content.addView(
            actionRow("📍", AppLang.t("جایگاه پیام", "Message position"), AppLang.t("بالا یا پایین صفحه", "Top or bottom of the screen"),
                if (OnboardingSettings.position(this) == OnboardingSettings.POS_TOP) AppLang.t("بالا", "Top") else AppLang.t("پایین", "Bottom"),
                KEY_POSITION
            ) { pickPosition() }
        )
        content.addView(
            switchRow("📉", AppLang.t("نوار شمارش معکوس", "Countdown bar"), AppLang.t("نوار باریکی که زمان باقی‌ماندهٔ پیام را نشان می‌دهد", "A thin bar showing the message's remaining time"),
                OnboardingSettings.showProgress(this), KEY_PROGRESS
            ) { OnboardingSettings.setShowProgress(this, it) }
        )
        content.addView(
            switchRow("✨", AppLang.t("جلوه‌های متحرک و گرافیکی", "Animated and graphic effects"), AppLang.t("حاشیهٔ درخشان، ذره‌ها، نشان ضربان‌دار و ظاهر شدن کلمه‌به‌کلمه", "Glowing border, particles, pulsing badge and word-by-word reveal"),
                OnboardingSettings.fancy(this), KEY_EFFECTS
            ) { OnboardingSettings.setFancy(this, it) }
        )
        content.addView(
            switchRow("🔤", AppLang.t("هماهنگی با تنظیمات متن و تم", "Match text settings and theme"), AppLang.t("فونت، رنگ، اندازه و سبک «تنظیمات متن» و رنگ‌های «تم اپلیکیشن»", "Font, color, size and style of “Text settings” and the colors of “App theme”"),
                OnboardingSettings.followText(this), KEY_TEXTSTYLE
            ) {
                OnboardingSettings.setFollowText(this, it)
                render()
            }
        )

        content.addView(section(AppLang.t("🛰️ بروزرسانی خودکار", "🛰️ Automatic updates")))
        val autoMode = OnboardingSettings.autoMode(this)
        content.addView(
            actionRow("🛰️", AppLang.t("بروزرسانی خودکار تور", "Automatic tour updates"), AppLang.t("خودش نسخهٔ جدید را بررسی یا نصب کند", "Checks for or installs a new version by itself"),
                autoModeLabel(autoMode), KEY_AUTOCHECK
            ) { pickAutoMode() }
        )
        content.addView(
            actionRow("🗓️", AppLang.t("فاصلهٔ بررسی خودکار", "Automatic check interval"), AppLang.t("هر چند وقت یک بار بررسی شود", "How often to check"),
                if (OnboardingSettings.intervalDays(this) == OnboardingSettings.INTERVAL_WEEKLY) AppLang.t("هفتگی", "Weekly") else AppLang.t("روزانه", "Daily"),
                KEY_INTERVAL, dim = autoMode == OnboardingSettings.AUTO_OFF
            ) { pickInterval() }
        )
        content.addView(
            switchRow("📶", AppLang.t("فقط با وای‌فای", "Wi-Fi only"), AppLang.t("بررسی و دانلود خودکار اینترنت همراه مصرف نکند", "Automatic check and download don't use mobile data"),
                OnboardingSettings.wifiOnly(this), KEY_WIFI
            ) {
                OnboardingSettings.setWifiOnly(this, it)
                OnboardingUpdateScheduler.onSettingsChanged(this)
            }
        )

        content.addView(section(AppLang.t("🛠️ ویرایش و آزمایش", "🛠️ Edit and test")))
        content.addView(
            actionRow("✏️", AppLang.t("ویرایش تور اولیه", "Edit the intro tour"), AppLang.t("متن پیام‌ها را عوض کنید، پیام خاموش یا اضافه کنید", "Change message texts, turn a message off or add new ones"),
                null, KEY_EDIT, dim = !installed
            ) { needFile { startActivity(Intent(this, OnboardingEditActivity::class.java)) } }
        )
        content.addView(
            actionRow("👁️", AppLang.t("پیش‌نمایش پیام", "Preview message"), AppLang.t("نمونه‌ای از پیام با تنظیمات فعلی", "A sample message with the current settings"),
                null, null, dim = !installed
            ) { needFile { doPreview() } }
        )
        content.addView(
            actionRow("🔁", AppLang.t("شروع دوبارهٔ تور", "Restart the tour"), AppLang.t("شمارندهٔ نمایش‌ها و «دیگر نشان نده»ها پاک شود", "Clears the display counters and the “Don't show again” choices"),
                null, KEY_RESET, dim = !installed
            ) { needFile { doResetCounts() } }
        )
        content.addView(
            actionRow("♻️", AppLang.t("بازنشانی ویرایش‌ها", "Reset edits"), AppLang.t("متن همهٔ پیام‌ها به فایل تور برگردد", "The text of all messages goes back to the tour file"),
                null, KEY_RESET_EDITS, dim = !installed
            ) { needFile { doResetEdits() } }
        )
    }

    private fun headerCard(tf: TourFile?, active: Boolean): View {
        val a = accent()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.TR_BL,
                intArrayOf(a, ColorUtils.blendARGB(a, Color.BLACK, 0.28f))
            ).apply { cornerRadius = OnboardingUi.dpf(this@OnboardingActivity, 18f) }
        }
        val on = onAccent()
        fun line(text: String, size: Float, bold: Boolean = false, alpha: Int = 0xFF, top: Int = 0) {
            box.addView(
                TextView(this).apply {
                    this.text = text
                    textSize = size
                    setTextColor(ColorUtils.setAlphaComponent(on, alpha))
                    textDirection = AppLang.textDirection
                    gravity = Gravity.START
                    setLineSpacing(0f, 1.25f)
                    if (bold) typeface = Typeface.DEFAULT_BOLD
                    tag = MainMenuApply.KEEP_COLOR
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(top) }
            )
        }
        line(AppLang.t("🧭 تور آموزشی اولیه", "🧭 Intro tour"), 18f, bold = true)
        line(
            AppLang.t("راهنمای کوتاه و اختیاری: با لمس هر دکمهٔ منوی اصلی، توضیح همان دکمه چند ثانیه نشان داده می‌شود.", "A short, optional guide: tapping any main-menu button shows that button's explanation for a few seconds."),
            12.5f, alpha = 0xE6, top = 6
        )
        if (tf == null) {
            line(AppLang.t("⛔ فایل تور در دسترس نیست؛ «دانلود تور از مخزن» را بزنید.", "⛔ The tour file isn't available; tap “Download tour from repository”."), 13f, bold = true, top = 12)
        } else {
            var info = AppLang.t("✅ فایل تور: نسخهٔ ", "✅ Tour file: version ") + OnboardingUi.fa(tf.version) + " • " +
                OnboardingUi.fa(tf.entries.size) + AppLang.t(" پیام", " messages")
            if (tf.updated.isNotEmpty()) info += " • " + com.example.persianfontkeyboard.TehranTime.faDigits(tf.updated)
            line(info, 13f, bold = true, top = 12)
            line(
                (if (active) AppLang.t("● تور فعال است", "● The tour is on") else AppLang.t("○ تور خاموش است", "○ The tour is off")) + " • " + sourceLabel(tf),
                12.5f, alpha = 0xE6, top = 4
            )
            if (OnboardingStore.updateAvailable(this)) {
                line(
                    AppLang.t("🔔 نسخهٔ جدیدتر تور (", "🔔 A newer tour version (") + OnboardingUi.fa(OnboardingSettings.remoteVersion(this)) +
                        AppLang.t(") در مخزن هست؛ «بروزرسانی تور اولیه» را بزنید.", ") is in the repository; tap “Update the intro tour”."),
                    12.5f, bold = true, top = 6
                )
            }
        }
        line(AppLang.t("فایل تور همراه برنامه است و دانلود لازم ندارد؛ بروزرسانی از مخزن عمومی گیت‌هاب فقط با اجازهٔ شماست.", "The tour file comes with the app and needs no download; updating from the public GitHub repository only happens with your permission."), 11f, alpha = 0xBF, top = 10)
        return box
    }

    private fun section(title: String): View =
        label(title, 12.5f, bold = true, color = accent()).apply {
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = rowParams(top = 18)
        }

    private fun rowParams(top: Int = 8) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, color: Int = textColor()): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            textDirection = AppLang.textDirection
            gravity = Gravity.START
            setLineSpacing(0f, 1.2f)
            OnboardingTextStyle.apply(this, textStyle, sizeSp, bold)
        }

    private fun rowBox(dim: Boolean): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(11), dp(12), dp(11))
        background = OnboardingUi.rounded(
            this@OnboardingActivity, surface(), 14f,
            strokeColor = ColorUtils.setAlphaComponent(textColor(), 0x1A), strokeDp = 1
        )
        layoutParams = rowParams()
        alpha = if (dim) 0.55f else 1f
        isClickable = true
        isFocusable = true
        val tv = TypedValue()
        if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
            foreground = ContextCompat.getDrawable(this@OnboardingActivity, tv.resourceId)
        }
    }

    private fun titleColumn(emoji: String, title: String, sub: String?, row: LinearLayout) {
        row.addView(
            TextView(this).apply {
                text = emoji
                textSize = 20f
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(title, 14f, bold = true))
        if (!sub.isNullOrBlank()) col.addView(label(sub, 11.5f, color = subColor()))
        row.addView(
            col,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        )
    }

    /** ردیف دکمه؛ با لمس، اگر [key] پیام داشته باشد توضیحش از فایل تور نشان داده می‌شود. */
    private fun actionRow(
        emoji: String,
        title: String,
        sub: String?,
        value: String?,
        key: String?,
        dim: Boolean = false,
        onClick: () -> Unit
    ): View {
        val row = rowBox(dim)
        titleColumn(emoji, title, sub, row)
        if (value != null) {
            row.addView(
                label(value, 12f, bold = true, color = accent()),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { marginStart = dp(8) }
            )
        }
        row.setOnClickListener {
            if (key != null) OnboardingTour.onKey(this, key)
            onClick()
        }
        return row
    }

    private fun switchRow(
        emoji: String,
        title: String,
        sub: String?,
        checked: Boolean,
        key: String?,
        onChange: (Boolean) -> Unit
    ): View {
        val row = rowBox(false)
        titleColumn(emoji, title, sub, row)
        val sw = SwitchCompat(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, v ->
                onChange(v)
                if (key != null) OnboardingTour.onKey(this@OnboardingActivity, key)
            }
        }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.setOnClickListener { sw.toggle() }
        return row
    }

    // ------------------------------------------------------------ کارها

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun needFile(action: () -> Unit) {
        if (!OnboardingStore.isInstalled(this)) {
            toast(AppLang.t("فایل تور در دسترس نیست؛ «دانلود تور از مخزن» را بزنید.", "The tour file isn't available; tap “Download tour from repository”."))
            return
        }
        action()
    }

    private fun onToggleEnabled(want: Boolean) {
        if (want && !OnboardingStore.isInstalled(this)) {
            toast(AppLang.t("فایل تور در دسترس نیست؛ «دانلود تور از مخزن» را بزنید.", "The tour file isn't available; tap “Download tour from repository”."))
            render()
            return
        }
        OnboardingSettings.setEnabledFlag(this, want)
        if (!want) OnboardingTour.dismissCurrent()
        render()
    }

    private fun showDialog(b: AlertDialog.Builder): AlertDialog {
        val d = b.create()
        MainMenuApply.show(d, MenuTarget.ONBOARDING)
        return d
    }

    private fun showMessage(title: String, msg: String) {
        if (isFinishing || isDestroyed) return
        showDialog(AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton(AppLang.t("باشه", "OK"), null))
    }

    private fun confirm(title: String, msg: String, positive: String, onYes: () -> Unit) {
        showDialog(
            AlertDialog.Builder(this).setTitle(title).setMessage(msg)
                .setPositiveButton(positive) { _, _ -> onYes() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }

    private fun busyDialog(message: String): AlertDialog {
        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        lay.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(32), dp(32)))
        lay.addView(
            label(message, 13.5f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) }
        )
        val d = AlertDialog.Builder(this).setView(lay).setCancelable(false).create()
        d.showPersian()
        return d
    }

    private fun <T> runRemote(message: String, work: () -> T, onOk: (T) -> Unit) {
        val d = busyDialog(message)
        OnboardingRemote.async(work) { r ->
            try {
                d.dismiss()
            } catch (_: Exception) {
            }
            if (isFinishing || isDestroyed) return@async
            r.onSuccess { onOk(it) }
            r.onFailure { e -> showMessage(AppLang.t("خطا", "Error"), e.message ?: AppLang.t("خطای نامشخص", "Unknown error")) }
        }
    }

    private fun doDownload() {
        runRemote(AppLang.t("در حال دریافت فایل تور…", "Fetching the tour file…"), { OnboardingRemote.download(applicationContext, force = true) }) { o ->
            render()
            when {
                o.installed ->
                    showMessage(
                        AppLang.t("✅ نصب شد", "✅ Installed"),
                        AppLang.t("نسخهٔ ", "Version ") + OnboardingUi.fa(o.remote.version) + AppLang.t(" با ", " with ") +
                            OnboardingUi.fa(o.remote.entries.size) + AppLang.t(" پیام نصب شد.", " messages installed.") +
                            (if (o.remote.notes.isNotEmpty()) "\n\n" + o.remote.notes else "")
                    )
                o.kind == OnboardingRemote.Kind.REMOTE_OLDER ->
                    showMessage(
                        AppLang.t("✅ نسخهٔ شما جدیدتر است", "✅ Your version is newer"),
                        AppLang.t("نسخهٔ فعلی (", "The current version (") + OnboardingUi.fa(o.local?.version ?: 0) + AppLang.t(") از نسخهٔ مخزن (", ") is newer than the repository version (") +
                            OnboardingUi.fa(o.remote.version) + AppLang.t(") جدیدتر است؛ چیزی عوض نشد.", "); nothing changed.")
                    )
                else ->
                    showMessage(
                        AppLang.t("✅ به‌روز است", "✅ Up to date"),
                        AppLang.t("تور شما همین حالا آخرین نسخه را دارد (نسخهٔ ", "Your tour already has the latest version (version ") + OnboardingUi.fa(o.remote.version) + ")."
                    )
            }
        }
    }

    private fun doUpdate() {
        needFile {
            runRemote(AppLang.t("در حال بروزرسانی…", "Updating…"), { OnboardingRemote.download(applicationContext, force = false) }) { o ->
                render()
                if (o.kind == OnboardingRemote.Kind.UP_TO_DATE) {
                    showMessage(AppLang.t("✅ به‌روز است", "✅ Up to date"), AppLang.t("تور شما آخرین نسخه را دارد (نسخهٔ ", "Your tour has the latest version (version ") + OnboardingUi.fa(o.remote.version) + ").")
                } else if (o.kind == OnboardingRemote.Kind.REMOTE_OLDER) {
                    showMessage(
                        AppLang.t("✅ نسخهٔ شما جدیدتر است", "✅ Your version is newer"),
                        AppLang.t("نسخهٔ فعلی (", "The current version (") + OnboardingUi.fa(o.local?.version ?: 0) + AppLang.t(") از نسخهٔ مخزن (", ") is newer than the repository version (") +
                            OnboardingUi.fa(o.remote.version) + AppLang.t(") جدیدتر است؛ چیزی عوض نشد.", "); nothing changed.")
                    )
                } else {
                    var msg = AppLang.t("نسخهٔ ", "Version ") + OnboardingUi.fa(o.local?.version ?: 0) + AppLang.t(" ← نسخهٔ ", " → version ") +
                        OnboardingUi.fa(o.remote.version) + "\n" + OnboardingUi.fa(o.remote.entries.size) + AppLang.t(" پیام", " messages")
                    if (o.remote.notes.isNotEmpty()) msg += "\n\n" + o.remote.notes
                    showMessage(AppLang.t("✅ بروزرسانی شد", "✅ Updated"), msg)
                }
            }
        }
    }

    private fun doCheck() {
        runRemote(AppLang.t("در حال بررسی نسخهٔ جدید…", "Checking for a new version…"), { OnboardingRemote.check(applicationContext) }) { o ->
            render()
            showCheckResult(o)
        }
    }

    private fun showCheckResult(o: OnboardingRemote.Outcome) {
        val remoteV = OnboardingUi.fa(o.remote.version)
        val notes = if (o.remote.notes.isNotEmpty()) "\n\n" + o.remote.notes else ""
        when (o.kind) {
            OnboardingRemote.Kind.NOT_INSTALLED ->
                confirm(
                    AppLang.t("فایل تور در دسترس نیست", "The tour file isn't available"),
                    AppLang.t("در مخزن نسخهٔ $remoteV با ${OnboardingUi.fa(o.remote.entries.size)} پیام آماده است.$notes", "Version $remoteV with ${OnboardingUi.fa(o.remote.entries.size)} messages is ready in the repository.$notes"),
                    AppLang.t("دانلود", "Download")
                ) { doDownload() }
            OnboardingRemote.Kind.NEW_VERSION ->
                confirm(
                    AppLang.t("🔔 نسخهٔ جدید آماده است", "🔔 A new version is ready"),
                    AppLang.t("نسخهٔ نصب‌شده: ${OnboardingUi.fa(o.local?.version ?: 0)}\nنسخهٔ مخزن: $remoteV$notes", "Installed version: ${OnboardingUi.fa(o.local?.version ?: 0)}\nRepository version: $remoteV$notes"),
                    AppLang.t("بروزرسانی", "Update")
                ) { doUpdate() }
            OnboardingRemote.Kind.CHANGED ->
                confirm(
                    AppLang.t("🔔 محتوای فایل تغییر کرده", "🔔 The file content has changed"),
                    AppLang.t("شمارهٔ نسخه همان است ولی متن فایل در مخزن فرق دارد.$notes", "The version number is the same but the file's text differs in the repository.$notes"),
                    AppLang.t("بروزرسانی", "Update")
                ) { doUpdate() }
            OnboardingRemote.Kind.REMOTE_OLDER ->
                showMessage(
                    AppLang.t("✅ نسخهٔ شما جدیدتر است", "✅ Your version is newer"),
                    AppLang.t("نسخهٔ فعلی: ${OnboardingUi.fa(o.local?.version ?: 0)}\nنسخهٔ مخزن: $remoteV\n\n", "Current version: ${OnboardingUi.fa(o.local?.version ?: 0)}\nRepository version: $remoteV\n\n") +
                        AppLang.t("نیازی به بروزرسانی نیست.", "No update needed.")
                )
            OnboardingRemote.Kind.UP_TO_DATE ->
                showMessage(AppLang.t("✅ به‌روز است", "✅ Up to date"), AppLang.t("تور شما آخرین نسخه را دارد (نسخهٔ $remoteV).", "Your tour has the latest version (version $remoteV)."))
        }
    }

    private fun doDelete() {
        if (!OnboardingStore.hasDownloaded(this)) {
            toast(AppLang.t("نسخهٔ دانلودشده‌ای نیست؛ همین حالا از نسخهٔ داخلی برنامه استفاده می‌شود.", "There is no downloaded version; the app's built-in version is being used right now."))
            return
        }
        confirm(
            AppLang.t("بازگشت به نسخهٔ داخلی؟", "Back to the built-in version?"),
            AppLang.t("نسخهٔ دانلودشده پاک می‌شود و تور دوباره با نسخهٔ همراه برنامه کار می‌کند. تور خاموش نمی‌شود و تنظیمات و ویرایش‌های شما می‌ماند؛ هر وقت خواستید دوباره از مخزن می‌گیریدش.", "The downloaded version is deleted and the tour works again with the version bundled in the app. The tour isn't turned off, and your settings and edits stay; you can download it again from the repository any time."),
            AppLang.t("بازگشت", "Back")
        ) {
            OnboardingTour.dismissCurrent()
            OnboardingStore.delete(this)
            render()
        }
    }

    private fun doPreview() {
        val entry = OnboardingStore.effectiveEntry(this, KEY_PREVIEW)
            ?: OnboardingStore.allEntries(this).firstOrNull()
        if (entry == null) {
            toast(AppLang.t("پیامی برای پیش‌نمایش نیست.", "There is no message to preview."))
            return
        }
        OnboardingTour.preview(this, entry)
    }

    private fun doResetCounts() {
        OnboardingSettings.resetAllCounts(this)
        toast(AppLang.t("تور از اول شروع می‌شود؛ همهٔ پیام‌ها دوباره نشان داده می‌شوند.", "The tour starts from the beginning; all messages will be shown again."))
    }

    private fun doResetEdits() {
        confirm(AppLang.t("بازنشانی ویرایش‌ها؟", "Reset edits?"), AppLang.t("همهٔ ویرایش‌ها و پیام‌های ساختهٔ خودتان پاک می‌شود و متن‌ها به فایل تور برمی‌گردد.", "All your edits and custom messages are deleted and the texts go back to the tour file."), AppLang.t("بازنشانی", "Reset")) {
            OnboardingSettings.clearAllOverrides(this)
            toast(AppLang.t("ویرایش‌ها پاک شد.", "Edits were cleared."))
        }
    }

    /**
     * وقتی صفحه باز می‌شود و بروزرسانی خودکار روشن است، اگر از آخرین بررسی به‌اندازهٔ «فاصلهٔ بررسی»
     * گذشته باشد، بی‌صدا بررسی (یا طبق حالت انتخابی، نصب) می‌کند. کارگر پس‌زمینه هم همین کار را می‌کند.
     */
    private fun maybeAutoCheck() {
        if (OnboardingSettings.autoMode(this) == OnboardingSettings.AUTO_OFF) return
        if (!OnboardingStore.isInstalled(this)) return
        if (System.currentTimeMillis() - OnboardingSettings.lastCheckAt(this) < OnboardingSettings.intervalMs(this)) return
        val app = applicationContext
        OnboardingRemote.async({ OnboardingRemote.runAuto(app) }) { r ->
            if (isFinishing || isDestroyed || !r.isSuccess) return@async
            val o = r.getOrNull()
            render()
            if (o != null && o.installed) {
                toast(AppLang.t("تور خودکار به نسخهٔ ", "The tour was automatically updated to version ") + OnboardingUi.fa(o.remote.version) + AppLang.t(" بروزرسانی شد.", "."))
            }
        }
    }

    // ------------------------------------------------------------ بروزرسانی خودکار

    private fun autoModeLabel(mode: Int): String = when (mode) {
        OnboardingSettings.AUTO_NOTIFY -> AppLang.t("فقط اطلاع بده", "Notify only")
        OnboardingSettings.AUTO_INSTALL -> AppLang.t("نصب خودکار", "Auto install")
        else -> AppLang.t("خاموش", "Off")
    }

    private fun sourceLabel(tf: TourFile): String =
        if (tf.source == TourSource.BUNDLED) AppLang.t("نسخهٔ داخلی برنامه", "The app's built-in version") else AppLang.t("نسخهٔ دانلودشده", "The downloaded version")

    private fun pickAutoMode() {
        val labels = arrayOf(
            AppLang.t("خاموش (فقط دستی)", "Off (manual only)"),
            AppLang.t("فقط اطلاع بده (نسخهٔ جدید را بررسی و نشان بده)", "Notify only (check for a new version and show it)"),
            AppLang.t("نصب خودکار (خودش دانلود و نصب کند)", "Auto install (downloads and installs by itself)")
        )
        var sel = OnboardingSettings.autoMode(this)
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("بروزرسانی خودکار تور", "Automatic tour updates"))
                .setSingleChoiceItems(labels, sel) { _, which -> sel = which }
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    OnboardingSettings.setAutoMode(this, sel)
                    OnboardingUpdateScheduler.onSettingsChanged(this)
                    render()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }

    private fun pickInterval() {
        var sel = if (OnboardingSettings.intervalDays(this) == OnboardingSettings.INTERVAL_WEEKLY) 1 else 0
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("فاصلهٔ بررسی خودکار", "Automatic check interval"))
                .setSingleChoiceItems(arrayOf(AppLang.t("روزانه", "Daily"), AppLang.t("هفتگی", "Weekly")), sel) { _, which -> sel = which }
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    OnboardingSettings.setIntervalDays(
                        this,
                        if (sel == 1) OnboardingSettings.INTERVAL_WEEKLY else OnboardingSettings.INTERVAL_DAILY
                    )
                    OnboardingUpdateScheduler.onSettingsChanged(this)
                    render()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }

    private fun faDateTime(ms: Long): String {
        if (ms <= 0L) return AppLang.t("هرگز", "Never")
        val f = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("Asia/Tehran")
        return com.example.persianfontkeyboard.TehranTime.faDigits(f.format(java.util.Date(ms)))
    }

    /** پنجرهٔ «اطلاعات نسخه»: شماره و شناسه‌های یکتا، منبع و زمان‌ها. */
    private fun showInfo() {
        val tf = OnboardingStore.load(this) ?: return
        val dash = "—"
        val sb = StringBuilder()
        sb.append(AppLang.t("منبع: ", "Source: ")).append(sourceLabel(tf)).append('\n')
        sb.append(AppLang.t("نسخه: ", "Version: ")).append(OnboardingUi.fa(tf.version)).append(" • ")
            .append(OnboardingUi.fa(tf.entries.size)).append(AppLang.t(" پیام\n", " messages\n"))
        if (tf.updated.isNotEmpty()) {
            sb.append(AppLang.t("تاریخ نسخه: ", "Version date: ")).append(com.example.persianfontkeyboard.TehranTime.faDigits(tf.updated)).append('\n')
        }
        sb.append(AppLang.t("شناسهٔ نسخه: ", "Version ID: ")).append(tf.revisionId.ifEmpty { dash }).append('\n')
        sb.append(AppLang.t("شناسهٔ فایل: ", "File ID: ")).append(tf.fileId.ifEmpty { dash }).append('\n')
        sb.append(AppLang.t("هش فایل: ", "File hash: ")).append(tf.fileHash.take(16)).append("…\n")
        val rv = OnboardingSettings.remoteVersion(this)
        sb.append(AppLang.t("\nآخرین نسخهٔ دیده‌شده در مخزن: ", "\nLatest version seen in the repository: "))
            .append(if (rv == 0) AppLang.t("هنوز بررسی نشده", "Not checked yet") else OnboardingUi.fa(rv)).append('\n')
        sb.append(AppLang.t("آخرین بررسی: ", "Last check: ")).append(faDateTime(OnboardingSettings.lastCheckAt(this))).append('\n')
        val li = OnboardingSettings.lastInstallAt(this)
        sb.append(AppLang.t("آخرین نصب از مخزن: ", "Last install from the repository: ")).append(faDateTime(li))
        if (li > 0L) {
            sb.append(AppLang.t(" (نسخهٔ ", " (version ")).append(OnboardingUi.fa(OnboardingSettings.lastInstallVersion(this))).append(")")
            sb.append(if (OnboardingSettings.lastInstallWasAuto(this)) AppLang.t(" • خودکار", " • automatic") else AppLang.t(" • دستی", " • manual"))
        }
        sb.append(AppLang.t("\nبروزرسانی خودکار: ", "\nAutomatic updates: ")).append(autoModeLabel(OnboardingSettings.autoMode(this)))
        if (tf.notes.isNotEmpty()) sb.append(AppLang.t("\n\nیادداشت نسخه:\n", "\n\nVersion notes:\n")).append(tf.notes)
        showMessage(AppLang.t("🆔 اطلاعات نسخهٔ تور", "🆔 Tour version info"), sb.toString())
    }

    // ------------------------------------------------------------ انتخاب مقدارها

    private fun pickDuration() {
        pickNumber(
            AppLang.t("مدت نمایش پیام", "Message display time"), 1, 30, OnboardingSettings.MAX_DURATION_SEC,
            OnboardingSettings.durationSec(this), AppLang.t("بی‌نهایت (تا وقتی خودم ببندم)", "Infinite (until I close it myself)"), AppLang.t("ثانیه", "seconds")
        ) {
            OnboardingSettings.setDurationSec(this, it)
            render()
        }
    }

    private fun pickCount() {
        pickNumber(
            AppLang.t("تعداد دفعات نمایش هر پیام", "Number of times each message is shown"), 1, 10, OnboardingSettings.MAX_SHOWS_LIMIT,
            OnboardingSettings.maxShows(this), AppLang.t("نامحدود", "Unlimited"), AppLang.t("بار", "times")
        ) {
            OnboardingSettings.setMaxShows(this, it)
            render()
        }
    }

    private fun pickPosition() {
        var sel = OnboardingSettings.position(this)
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("جایگاه پیام", "Message position"))
                .setSingleChoiceItems(arrayOf(AppLang.t("پایین صفحه", "Bottom of the screen"), AppLang.t("بالای صفحه", "Top of the screen")), sel) { _, which -> sel = which }
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    OnboardingSettings.setPosition(this, sel)
                    render()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }

    /**
     * پنجرهٔ انتخاب عدد: لغزنده (از [min] تا [seekMax]) یا عدد دلخواه تا [absMax] که تایپ می‌شود
     * (رقم فارسی هم پذیرفته است). با تیک [infiniteLabel] مقدار «بی‌نهایت/نامحدود» (۰) ذخیره می‌شود.
     */
    private fun pickNumber(
        title: String,
        min: Int,
        seekMax: Int,
        absMax: Int,
        current: Int,
        infiniteLabel: String,
        unit: String,
        onPick: (Int) -> Unit
    ) {
        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(22), dp(14), dp(22), dp(4))
        }
        var infinite = current == 0
        var value = if (current == 0) min else current.coerceIn(min, absMax)
        var syncing = false

        val valueLabel = label("", 17f, bold = true).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val seek = SeekBar(this).apply {
            max = seekMax - min
            progress = value.coerceIn(min, seekMax) - min
        }
        val edit = EditText(this).apply {
            hint = AppLang.t("یا عدد دلخواه را بنویسید (", "or type any number (") + OnboardingUi.fa(min) + AppLang.t(" تا ", " to ") + OnboardingUi.fa(absMax) + ")"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
            textDirection = AppLang.textDirection
            gravity = Gravity.CENTER_HORIZONTAL
            filters = arrayOf(InputFilter.LengthFilter(6))
            setText(if (infinite) "" else value.toString())
        }
        val check = CheckBox(this).apply {
            text = infiniteLabel
            isChecked = infinite
        }

        fun refresh() {
            valueLabel.text = if (infinite) infiniteLabel else OnboardingUi.fa(value) + " " + unit
            seek.isEnabled = !infinite
            edit.isEnabled = !infinite
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser || syncing) return
                value = min + p
                syncing = true
                edit.setText(value.toString())
                syncing = false
                refresh()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        edit.doAfterTextChanged {
            if (syncing) return@doAfterTextChanged
            val n = OnboardingUi.parseInt(it?.toString().orEmpty())
            if (n != null) {
                value = n.coerceIn(min, absMax)
                syncing = true
                seek.progress = value.coerceIn(min, seekMax) - min
                syncing = false
                refresh()
            }
        }
        check.setOnCheckedChangeListener { _, v ->
            infinite = v
            refresh()
        }
        lay.addView(valueLabel, rowParams(0))
        lay.addView(seek, rowParams(10))
        lay.addView(edit, rowParams(8))
        lay.addView(check, rowParams(6))
        refresh()
        showDialog(
            AlertDialog.Builder(this)
                .setTitle(title)
                .setView(lay)
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    val typed = OnboardingUi.parseInt(edit.text.toString())
                    val v = typed?.coerceIn(min, absMax) ?: value
                    onPick(if (infinite) 0 else v)
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        )
    }
}
