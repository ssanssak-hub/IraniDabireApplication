package com.example.persianfontkeyboard.onboarding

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

/**
 * صفحهٔ «تور آموزشی اولیه» (آیتم منوی اصلی).
 *
 * تور اختیاری است و فایلش داخل برنامه نیست: ابتدا باید از مخزن عمومی گیت‌هاب دانلود شود؛
 * تا آن موقع تور غیرفعال می‌ماند و کاربر نمی‌تواند روشنش کند. توضیح هر دکمهٔ این صفحه هم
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
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = "بازگشت"
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = "تور آموزشی اولیه"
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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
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

        content.addView(headerCard(tf, active))

        content.addView(section("🎚️ وضعیت"))
        content.addView(
            switchRow("🧭", "فعال‌سازی تور آموزشی",
                if (installed) "با لمس هر دکمه، توضیح همان دکمه نشان داده می‌شود"
                else "بدون فایل تور نمی‌توان فعالش کرد؛ ابتدا دانلود کنید",
                active, KEY_ENABLE
            ) { onToggleEnabled(it) }
        )

        content.addView(section("📥 فایل تور (از مخزن گیت‌هاب)"))
        content.addView(
            actionRow("⬇️", "دانلود تور اولیه",
                if (installed) "فایل دانلود شده؛ برای دریافت دوبارهٔ کامل بزنید"
                else "حجم کم؛ فقط از مخزن عمومی گیت‌هاب دریافت می‌شود",
                null, KEY_DOWNLOAD
            ) { doDownload() }
        )
        val newer = tf != null && OnboardingSettings.remoteVersion(this) > tf.version
        content.addView(
            actionRow("🔄", "بروزرسانی تور اولیه", "دریافت و نصب تغییرات تازهٔ تور",
                if (newer) "جدید" else null, KEY_UPDATE, dim = !installed
            ) { doUpdate() }
        )
        content.addView(
            actionRow("🔎", "بررسی نسخهٔ جدید تور اولیه", "فقط مقایسه می‌کند و چیزی نصب نمی‌کند",
                null, KEY_CHECK
            ) { doCheck() }
        )
        content.addView(
            actionRow("🗑️", "حذف فایل تور", "تور غیرفعال می‌شود؛ تنظیمات و ویرایش‌های شما می‌ماند",
                null, KEY_DELETE, dim = !installed
            ) { doDelete() }
        )

        content.addView(section("⏱️ نحوهٔ نمایش پیام"))
        val sec = OnboardingSettings.durationSec(this)
        content.addView(
            actionRow("⏳", "مدت نمایش پیام", "با لغزنده یا عدد دلخواه؛ بی‌نهایت = تا وقتی خودتان ببندید",
                if (sec == 0) "بی‌نهایت" else OnboardingUi.fa(sec) + " ثانیه", KEY_DURATION
            ) { pickDuration() }
        )
        val maxShows = OnboardingSettings.maxShows(this)
        content.addView(
            actionRow("🔢", "تعداد دفعات نمایش", "هر پیام حداکثر چند بار نشان داده شود (پیش‌فرض ۱ بار)",
                if (maxShows == 0) "نامحدود" else OnboardingUi.fa(maxShows) + " بار", KEY_COUNT
            ) { pickCount() }
        )
        content.addView(
            actionRow("📍", "جایگاه پیام", "بالا یا پایین صفحه",
                if (OnboardingSettings.position(this) == OnboardingSettings.POS_TOP) "بالا" else "پایین",
                KEY_POSITION
            ) { pickPosition() }
        )
        content.addView(
            switchRow("📉", "نوار شمارش معکوس", "نوار باریکی که زمان باقی‌ماندهٔ پیام را نشان می‌دهد",
                OnboardingSettings.showProgress(this), KEY_PROGRESS
            ) { OnboardingSettings.setShowProgress(this, it) }
        )
        content.addView(
            switchRow("✨", "جلوه‌های متحرک و گرافیکی", "حاشیهٔ درخشان، ذره‌ها، نشان ضربان‌دار و ظاهر شدن کلمه‌به‌کلمه",
                OnboardingSettings.fancy(this), KEY_EFFECTS
            ) { OnboardingSettings.setFancy(this, it) }
        )
        content.addView(
            switchRow("🔤", "هماهنگی با تنظیمات متن و تم", "فونت، رنگ، اندازه و سبک «تنظیمات متن» و رنگ‌های «تم اپلیکیشن»",
                OnboardingSettings.followText(this), KEY_TEXTSTYLE
            ) {
                OnboardingSettings.setFollowText(this, it)
                render()
            }
        )
        content.addView(
            switchRow("🛰️", "بررسی خودکار نسخهٔ جدید", "روزی یک بار هنگام باز کردن همین صفحه",
                OnboardingSettings.autoCheck(this), KEY_AUTOCHECK
            ) { OnboardingSettings.setAutoCheck(this, it) }
        )

        content.addView(section("🛠️ ویرایش و آزمایش"))
        content.addView(
            actionRow("✏️", "ویرایش تور اولیه", "متن پیام‌ها را عوض کنید، پیام خاموش یا اضافه کنید",
                null, KEY_EDIT, dim = !installed
            ) { needFile { startActivity(Intent(this, OnboardingEditActivity::class.java)) } }
        )
        content.addView(
            actionRow("👁️", "پیش‌نمایش پیام", "نمونه‌ای از پیام با تنظیمات فعلی",
                null, null, dim = !installed
            ) { needFile { doPreview() } }
        )
        content.addView(
            actionRow("🔁", "شروع دوبارهٔ تور", "شمارندهٔ نمایش‌ها و «دیگر نشان نده»ها پاک شود",
                null, KEY_RESET, dim = !installed
            ) { needFile { doResetCounts() } }
        )
        content.addView(
            actionRow("♻️", "بازنشانی ویرایش‌ها", "متن همهٔ پیام‌ها به فایل تور برگردد",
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
                    textDirection = View.TEXT_DIRECTION_RTL
                    gravity = Gravity.START
                    setLineSpacing(0f, 1.25f)
                    if (bold) typeface = Typeface.DEFAULT_BOLD
                    tag = MainMenuApply.KEEP_COLOR
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(top) }
            )
        }
        line("🧭 تور آموزشی اولیه", 18f, bold = true)
        line(
            "راهنمای کوتاه و اختیاری: با لمس هر دکمهٔ منوی اصلی، توضیح همان دکمه چند ثانیه نشان داده می‌شود.",
            12.5f, alpha = 0xE6, top = 6
        )
        if (tf == null) {
            line("⛔ فایل تور دانلود نشده است؛ تور غیرفعال است.", 13f, bold = true, top = 12)
        } else {
            var info = "✅ فایل تور: نسخهٔ " + OnboardingUi.fa(tf.version) + " • " +
                OnboardingUi.fa(tf.entries.size) + " پیام"
            if (tf.updated.isNotEmpty()) info += " • " + com.example.persianfontkeyboard.TehranTime.faDigits(tf.updated)
            line(info, 13f, bold = true, top = 12)
            line(if (active) "● تور فعال است" else "○ تور خاموش است", 12.5f, alpha = 0xE6, top = 4)
            if (OnboardingSettings.remoteVersion(this) > tf.version) {
                line(
                    "🔔 نسخهٔ جدیدتر تور (" + OnboardingUi.fa(OnboardingSettings.remoteVersion(this)) +
                        ") در مخزن هست؛ «بروزرسانی تور اولیه» را بزنید.",
                    12.5f, bold = true, top = 6
                )
            }
        }
        line("فایل تور داخل برنامه نیست و فقط با اجازهٔ شما از مخزن عمومی گیت‌هاب دانلود می‌شود.", 11f, alpha = 0xBF, top = 10)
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
            textDirection = View.TEXT_DIRECTION_RTL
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
            toast("ابتدا فایل تور را دانلود کنید.")
            return
        }
        action()
    }

    private fun onToggleEnabled(want: Boolean) {
        if (want && !OnboardingStore.isInstalled(this)) {
            toast("ابتدا فایل تور را دانلود کنید؛ بدون فایل، تور فعال نمی‌شود.")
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
        showDialog(AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("باشه", null))
    }

    private fun confirm(title: String, msg: String, positive: String, onYes: () -> Unit) {
        showDialog(
            AlertDialog.Builder(this).setTitle(title).setMessage(msg)
                .setPositiveButton(positive) { _, _ -> onYes() }
                .setNegativeButton("انصراف", null)
        )
    }

    private fun busyDialog(message: String): AlertDialog {
        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        lay.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(32), dp(32)))
        lay.addView(
            label(message, 13.5f),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) }
        )
        val d = AlertDialog.Builder(this).setView(lay).setCancelable(false).create()
        d.show()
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
            r.onFailure { e -> showMessage("خطا", e.message ?: "خطای نامشخص") }
        }
    }

    private fun doDownload() {
        val had = OnboardingStore.isInstalled(this)
        runRemote("در حال دانلود فایل تور…", { OnboardingRemote.download(applicationContext, force = true) }) { o ->
            if (!had) OnboardingSettings.setEnabledFlag(this, true)
            render()
            showMessage(
                "✅ دانلود شد",
                "فایل تور نصب شد: نسخهٔ " + OnboardingUi.fa(o.remote.version) + " با " +
                    OnboardingUi.fa(o.remote.entries.size) + " پیام.\n\n" +
                    "از این پس با لمس هر دکمهٔ منوی اصلی، توضیح همان دکمه چند ثانیه نشان داده می‌شود."
            )
        }
    }

    private fun doUpdate() {
        needFile {
            runRemote("در حال بروزرسانی…", { OnboardingRemote.download(applicationContext, force = false) }) { o ->
                render()
                if (o.kind == OnboardingRemote.Kind.UP_TO_DATE) {
                    showMessage("✅ به‌روز است", "تور شما آخرین نسخه را دارد (نسخهٔ " + OnboardingUi.fa(o.remote.version) + ").")
                } else {
                    var msg = "نسخهٔ " + OnboardingUi.fa(o.local?.version ?: 0) + " ← نسخهٔ " +
                        OnboardingUi.fa(o.remote.version) + "\n" + OnboardingUi.fa(o.remote.entries.size) + " پیام"
                    if (o.remote.notes.isNotEmpty()) msg += "\n\n" + o.remote.notes
                    showMessage("✅ بروزرسانی شد", msg)
                }
            }
        }
    }

    private fun doCheck() {
        runRemote("در حال بررسی نسخهٔ جدید…", { OnboardingRemote.check(applicationContext) }) { o ->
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
                    "فایل تور هنوز دانلود نشده",
                    "در مخزن نسخهٔ $remoteV با ${OnboardingUi.fa(o.remote.entries.size)} پیام آماده است.$notes",
                    "دانلود"
                ) { doDownload() }
            OnboardingRemote.Kind.NEW_VERSION ->
                confirm(
                    "🔔 نسخهٔ جدید آماده است",
                    "نسخهٔ نصب‌شده: ${OnboardingUi.fa(o.local?.version ?: 0)}\nنسخهٔ مخزن: $remoteV$notes",
                    "بروزرسانی"
                ) { doUpdate() }
            OnboardingRemote.Kind.CHANGED ->
                confirm(
                    "🔔 محتوای فایل تغییر کرده",
                    "شمارهٔ نسخه همان است ولی متن فایل در مخزن فرق دارد.$notes",
                    "بروزرسانی"
                ) { doUpdate() }
            OnboardingRemote.Kind.UP_TO_DATE ->
                showMessage("✅ به‌روز است", "تور شما آخرین نسخه را دارد (نسخهٔ $remoteV).")
        }
    }

    private fun doDelete() {
        needFile {
            confirm(
                "حذف فایل تور؟",
                "فایل تور از گوشی پاک و تور غیرفعال می‌شود. تنظیمات و ویرایش‌های شما می‌ماند و هر وقت خواستید دوباره دانلودش می‌کنید.",
                "حذف"
            ) {
                OnboardingTour.dismissCurrent()
                OnboardingStore.delete(this)
                render()
            }
        }
    }

    private fun doPreview() {
        val entry = OnboardingStore.effectiveEntry(this, KEY_PREVIEW)
            ?: OnboardingStore.allEntries(this).firstOrNull()
        if (entry == null) {
            toast("پیامی برای پیش‌نمایش نیست.")
            return
        }
        OnboardingTour.preview(this, entry)
    }

    private fun doResetCounts() {
        OnboardingSettings.resetAllCounts(this)
        toast("تور از اول شروع می‌شود؛ همهٔ پیام‌ها دوباره نشان داده می‌شوند.")
    }

    private fun doResetEdits() {
        confirm("بازنشانی ویرایش‌ها؟", "همهٔ ویرایش‌ها و پیام‌های ساختهٔ خودتان پاک می‌شود و متن‌ها به فایل تور برمی‌گردد.", "بازنشانی") {
            OnboardingSettings.clearAllOverrides(this)
            toast("ویرایش‌ها پاک شد.")
        }
    }

    private fun maybeAutoCheck() {
        if (!OnboardingSettings.autoCheck(this) || !OnboardingStore.isInstalled(this)) return
        if (System.currentTimeMillis() - OnboardingSettings.lastCheckAt(this) < DAY_MS) return
        val app = applicationContext
        OnboardingRemote.async({ OnboardingRemote.check(app) }) { r ->
            if (!isFinishing && !isDestroyed && r.isSuccess) render()
        }
    }

    // ------------------------------------------------------------ انتخاب مقدارها

    private fun pickDuration() {
        pickNumber(
            "مدت نمایش پیام", 1, 30, OnboardingSettings.MAX_DURATION_SEC,
            OnboardingSettings.durationSec(this), "بی‌نهایت (تا وقتی خودم ببندم)", "ثانیه"
        ) {
            OnboardingSettings.setDurationSec(this, it)
            render()
        }
    }

    private fun pickCount() {
        pickNumber(
            "تعداد دفعات نمایش هر پیام", 1, 10, OnboardingSettings.MAX_SHOWS_LIMIT,
            OnboardingSettings.maxShows(this), "نامحدود", "بار"
        ) {
            OnboardingSettings.setMaxShows(this, it)
            render()
        }
    }

    private fun pickPosition() {
        var sel = OnboardingSettings.position(this)
        showDialog(
            AlertDialog.Builder(this)
                .setTitle("جایگاه پیام")
                .setSingleChoiceItems(arrayOf("پایین صفحه", "بالای صفحه"), sel) { _, which -> sel = which }
                .setPositiveButton("ذخیره") { _, _ ->
                    OnboardingSettings.setPosition(this, sel)
                    render()
                }
                .setNegativeButton("انصراف", null)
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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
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
            hint = "یا عدد دلخواه را بنویسید (" + OnboardingUi.fa(min) + " تا " + OnboardingUi.fa(absMax) + ")"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
            textDirection = View.TEXT_DIRECTION_RTL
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
                .setPositiveButton("ذخیره") { _, _ ->
                    val typed = OnboardingUi.parseInt(edit.text.toString())
                    val v = typed?.coerceIn(min, absMax) ?: value
                    onPick(if (infinite) 0 else v)
                }
                .setNegativeButton("انصراف", null)
        )
    }
}
