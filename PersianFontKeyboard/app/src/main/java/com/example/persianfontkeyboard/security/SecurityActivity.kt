package com.example.persianfontkeyboard.security

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import java.text.DateFormat
import java.util.Date

/**
 * صفحهٔ «سامانه امنیتی» (آیتم منوی اصلی). پیش‌فرض: غیرفعال.
 */
class SecurityActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    private fun dp(v: Int) = SecUi.dp(this, v)
    private fun accent() = SecUi.color(this, R.attr.appAccent, 0xFF6C4CF1.toInt())
    private fun surface() = SecUi.color(this, R.attr.appSurface, Color.WHITE)
    private fun textColor() = SecUi.color(this, R.attr.appText, 0xFF1B1B1F.toInt())
    private fun subColor() = SecUi.color(this, R.attr.appSecondaryText, 0xFF6B6B76.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(SecUi.color(this@SecurityActivity, R.attr.appBackground, Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(SecUi.color(this@SecurityActivity, R.attr.appToolbar, accent()))
        }
        bar.layoutDirection = AppLang.layoutDirection
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(SecUi.color(this@SecurityActivity, R.attr.appToolbarText, Color.WHITE))
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("سامانه امنیتی", "Security system")
            setTextColor(SecUi.color(this@SecurityActivity, R.attr.appToolbarText, Color.WHITE))
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
        MainMenuApply.attach(this, MenuTarget.SECURITY)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ------------------------------------------------------------ ساخت صفحه
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(surface()) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(10) }
    }

    private fun title(t: String) = TextView(this).apply {
        text = t; setTextColor(textColor()); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
    }

    private fun desc(t: String) = TextView(this).apply {
        text = t; setTextColor(subColor()); textSize = 12.5f; setPadding(0, dp(4), 0, 0)
    }

    private fun switchRow(parent: LinearLayout, t: String, d: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(t)); texts.addView(desc(d))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchCompat(this).apply {
            isChecked = checked
            isEnabled = enabled
            setOnCheckedChangeListener { _, v -> onChange(v); content.post { render() } }
        }
        row.addView(sw)
        parent.addView(row)
    }

    private fun optionRow(parent: LinearLayout, t: String, d: String, selected: Boolean, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6)); isClickable = true
            setOnClickListener { onClick() }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(title(t)); texts.addView(desc(d))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(RadioButton(this).apply { isChecked = selected; isClickable = false })
        parent.addView(row)
    }

    private fun render() {
        if (!::content.isInitialized) return
        content.removeAllViews()
        val enabled = AppLock.isEnabled(this)
        val method = AppLock.method(this)

        // ---- وضعیت و کلید اصلی
        val c1 = card()
        c1.addView(TextView(this).apply {
            text = (if (enabled) "🔒 " else "🔓 ") +
                AppLang.t(if (enabled) "قفل برنامه فعال است" else "قفل برنامه غیرفعال است",
                    if (enabled) "App lock is on" else "App lock is off")
            setTextColor(textColor()); textSize = 17f; typeface = Typeface.DEFAULT_BOLD
        })
        switchRow(c1,
            AppLang.t("فعال‌سازی سامانه امنیتی", "Turn on security system"),
            AppLang.t("با روشن‌شدن، برای ورود به برنامه باید هویت خود را تأیید کنید. پیش‌فرض: خاموش.",
                "When on, you must verify your identity to enter the app. Default: off."),
            enabled
        ) { on -> if (on) tryEnable() else AppLock.confirmIdentity(this) { AppLock.setEnabled(this, false) } }
        if (enabled && method == AppLock.METHOD_DEVICE && !AppLock.deviceLockAvailable(this)) {
            c1.addView(TextView(this).apply {
                text = AppLang.t("هشدار: قفل صفحه یا اثر انگشت/چهرهٔ گوشی حذف شده؛ تا تنظیم دوباره، قفل برنامه کار نمی‌کند.",
                    "Warning: the phone's screen lock / biometrics were removed; the app lock does not work until set again.")
                setTextColor(0xFFE5484D.toInt()); textSize = 12.5f; setPadding(0, dp(8), 0, 0)
            })
        }
        if (!AppLock.isDecoy(this)) PinStore.lastFailures(this)?.let { (n, at) ->
            val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))
            c1.addView(desc(AppLang.t("⚠️ آخرین تلاش ناموفق: $n بار رمز اشتباه ($time)", "⚠️ Last failed attempt: $n wrong PIN(s) ($time)")))
        }
        content.addView(c1)

        // ---- روش
        val c2 = card()
        c2.addView(title(AppLang.t("روش قفل", "Lock method")))
        optionRow(c2,
            AppLang.t("قفل خودِ گوشی (پیشنهادی)", "Phone's own lock (recommended)"),
            AppLang.t("اثر انگشت، تشخیص چهره (Face unlock)، پین، الگو یا رمز گوشی. برنامه هیچ داده زیستی‌ای نگه نمی‌دارد.",
                "Fingerprint, face unlock, PIN, pattern or password of your phone. The app stores no biometric data."),
            method == AppLock.METHOD_DEVICE
        ) { chooseMethod(AppLock.METHOD_DEVICE) }
        optionRow(c2,
            AppLang.t("رمز اختصاصی برنامه", "App-specific PIN"),
            AppLang.t("یک رمز ۴ تا ۸ رقمی فقط برای همین برنامه؛ اثر انگشت/چهره هم می‌تواند کنارش باشد.",
                "A 4–8 digit PIN just for this app; fingerprint/face can work alongside it."),
            method == AppLock.METHOD_PIN
        ) { chooseMethod(AppLock.METHOD_PIN) }
        if (method == AppLock.METHOD_PIN) {
            c2.addView(SecUi.pill(this, AppLang.t("تغییر رمز برنامه", "Change app PIN"), false) {
                val change = { PinDialogs.setNewPin(this) { Toast.makeText(this, AppLang.t("رمز تغییر کرد.", "PIN changed."), Toast.LENGTH_SHORT).show() } }
                if (PinStore.hasPin(this)) PinDialogs.askCurrentPin(this) { change() } else change()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            switchRow(c2,
                AppLang.t("اثر انگشت / چهره در کنار رمز", "Fingerprint / face with PIN"),
                AppLang.t(if (AppLock.biometricAvailable(this)) "ورود سریع‌تر؛ رمز همیشه جایگزین است." else "در این گوشی اثر انگشت/چهره‌ای ثبت نشده است.",
                    if (AppLock.biometricAvailable(this)) "Faster sign-in; the PIN always works as a fallback." else "No fingerprint/face is enrolled on this phone."),
                AppLock.pinBiometric(this), AppLock.biometricAvailable(this)
            ) { AppLock.setPinBiometric(this, it) }
        }
        content.addView(c2)

        // ---- زمان و حریم
        val c3 = card()
        c3.addView(title(AppLang.t("قفل شدن پس از خروج از برنامه", "Lock after leaving the app")))
        c3.addView(desc(AppLang.t("اکنون: ", "Now: ") + AppLock.timeoutLabel(AppLock.timeoutSec(this)) +
            AppLang.t("\nانتخاب فایل یا دوربین هم «خروج» حساب می‌شود؛ زمان خیلی کم ممکن است هنگام برگشت دوباره قفل بخواهد.",
                "\nPicking a file or using the camera also counts as leaving; a very short time may ask again on return.")))
        c3.addView(SecUi.pill(this, AppLang.t("تغییر زمان", "Change time"), false) { pickTimeout() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        val gap = LinearLayout(this); gap.minimumHeight = dp(10); c3.addView(gap)
        switchRow(c3,
            AppLang.t("قفل با خاموش شدن صفحه", "Lock when the screen turns off"),
            AppLang.t("حتی اگر زمان بالا هنوز نگذشته باشد. پیش‌فرض: خاموش.", "Even if the time above has not passed. Default: off."),
            AppLock.lockOnScreenOff(this)
        ) { AppLock.setLockOnScreenOff(this, it) }
        switchRow(c3,
            AppLang.t("پنهان‌کردن محتوا در برنامه‌های اخیر و جلوگیری از اسکرین‌شات", "Hide content in recent apps and block screenshots"),
            AppLang.t("فقط وقتی قفل فعال است اثر دارد.", "Only applies while the lock is on."),
            AppLock.secureWindow(this)
        ) { AppLock.setSecureWindow(this, it) }
        content.addView(c3)

        // ---- محافظت بیشتر
        val c4 = card()
        switchRow(c4,
            AppLang.t("قفل جداگانه برای متن‌های ذخیره‌شده", "Separate lock for saved texts"),
            AppLang.t("برای دیدن متن‌ها یا پشتیبان‌گیری، هویت دوباره پرسیده می‌شود.", "Viewing saved texts or backing up asks for your identity again."),
            AppLock.lockTexts(this)
        ) { setTextsLock(it) }
        if (method == AppLock.METHOD_PIN && !AppLock.isDecoy(this)) duressRows(c4)
        content.addView(c4)

        // ---- قفل فوری و توضیح
        if (enabled) {
            content.addView(SecUi.pill(this, AppLang.t("🔒 همین حالا قفل کن", "🔒 Lock now"), true) { AppLock.lockNow(this) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        }
        content.addView(desc(AppLang.t(
            "نکته: این سامانه جلوی باز کردن برنامه توسط دیگران را می‌گیرد. غیرفعال‌کردن یا تغییر روش، هویت شما را دوباره می‌پرسد. رمز اختصاصی هرگز به‌صورت متن ذخیره نمی‌شود و بعد از چند رمز اشتباه، قفل موقت می‌شود.",
            "Note: this stops others from opening the app. Turning it off or changing the method asks for your identity again. The PIN is never stored as plain text and gets a temporary lock after several wrong tries.")))
    }

    // ------------------------------------------------------------ عملیات
    private fun setTextsLock(on: Boolean) {
        val apply = { AppLock.confirmIdentity(this) { AppLock.setLockTexts(this, on); render() } }
        when {
            !on -> apply()
            AppLock.method(this) == AppLock.METHOD_PIN && !PinStore.hasPin(this) ->
                PinDialogs.setNewPin(this) { AppLock.setLockTexts(this, true); render() }
            AppLock.method(this) == AppLock.METHOD_DEVICE && !AppLock.deviceLockAvailable(this) -> showNoDeviceLockDialog()
            else -> apply()
        }
    }

    private fun duressRows(parent: LinearLayout) {
        if (!PinStore.hasPin(this)) return
        parent.addView(title(AppLang.t("رمز اضطراری", "Duress PIN")))
        parent.addView(desc(AppLang.t(
            "اگر مجبور شدید قفل را باز کنید، این رمز را بزنید: فهرست متن‌ها، پی‌دی‌اف‌ها و عکس‌های ذخیره‌شده خالی دیده می‌شود و متن‌ها در پشتیبان نمی‌آیند. چیزی پاک نمی‌شود. بخش‌های دیگر (ویرایشگر، فرهنگ واژگان، گالری طراحی) پنهان نمی‌شوند. اثر انگشت/چهره و «فراموشی رمز» همچنان همه‌چیز را باز می‌کنند؛ بهتر است اثر انگشت را خاموش کنید.",
            "If you are forced to unlock, enter this PIN: the lists of saved texts, PDFs and images look empty and texts are left out of backups. Nothing is deleted. Other parts (editor, dictionary, design gallery) are not hidden. Fingerprint/face and “Forgot PIN” still open everything, so consider turning fingerprint off.")))
        val wide = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) } }
        val has = PinStore.hasDuress(this)
        parent.addView(SecUi.pill(this, if (has) AppLang.t("تغییر رمز اضطراری", "Change duress PIN") else AppLang.t("ساخت رمز اضطراری", "Create duress PIN"), false) {
            PinDialogs.askCurrentPin(this) { PinDialogs.setNewPin(this, duress = true) { render() } }
        }, wide())
        if (has) parent.addView(SecUi.pill(this, AppLang.t("حذف رمز اضطراری", "Remove duress PIN"), false) {
            PinDialogs.askCurrentPin(this) { PinStore.clearDuress(this); render() }
        }, wide())
    }

    private fun tryEnable() {
        if (AppLock.method(this) == AppLock.METHOD_PIN) {
            if (PinStore.hasPin(this)) AppLock.setEnabled(this, true)
            else PinDialogs.setNewPin(this) { AppLock.setEnabled(this, true); render() }
            return
        }
        if (!AppLock.deviceLockAvailable(this)) { showNoDeviceLockDialog(); return }
        AppLock.testDeviceAuth(this) { AppLock.setEnabled(this, true); render() }
    }

    private fun chooseMethod(m: Int) {
        if (m == AppLock.method(this)) return
        val proceed = {
            if (m == AppLock.METHOD_PIN && !PinStore.hasPin(this)) {
                PinDialogs.setNewPin(this) { AppLock.setMethod(this, m); render() }
            } else if (m == AppLock.METHOD_DEVICE && AppLock.isEnabled(this) && !AppLock.deviceLockAvailable(this)) {
                showNoDeviceLockDialog()
            } else {
                AppLock.setMethod(this, m); render()
            }
        }
        if (AppLock.isEnabled(this)) AppLock.confirmIdentity(this) { proceed() } else proceed()
    }

    private fun pickTimeout() {
        val labels = AppLock.TIMEOUTS.map { AppLock.timeoutLabel(it) }.toTypedArray()
        val cur = AppLock.TIMEOUTS.indexOf(AppLock.timeoutSec(this)).coerceAtLeast(0)
        val d = AlertDialog.Builder(this)
            .setTitle(AppLang.t("قفل شدن پس از…", "Lock after…"))
            .setSingleChoiceItems(labels, cur) { dlg, which ->
                AppLock.setTimeoutSec(this, AppLock.TIMEOUTS[which]); dlg.dismiss(); render()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        d.show()
        MainMenuApply.show(d, MenuTarget.SECURITY)
    }

    private fun showNoDeviceLockDialog() {
        val d = AlertDialog.Builder(this)
            .setTitle(AppLang.t("قفل گوشی تنظیم نیست", "No phone lock set"))
            .setMessage(AppLang.t(
                "در این گوشی هنوز اثر انگشت، چهره یا قفل صفحه (پین/الگو/رمز) تنظیم نشده است. می‌توانید آن را در تنظیمات امنیتی گوشی بسازید، یا از «رمز اختصاصی برنامه» استفاده کنید.",
                "This phone has no fingerprint, face or screen lock (PIN/pattern/password) yet. Set one in the phone's security settings, or use the app-specific PIN."))
            .setPositiveButton(AppLang.t("تنظیمات امنیتی گوشی", "Phone security settings")) { _, _ ->
                try { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (_: Exception) { }
            }
            .setNeutralButton(AppLang.t("رمز اختصاصی برنامه", "App-specific PIN")) { _, _ -> chooseMethod(AppLock.METHOD_PIN) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        d.show()
        MainMenuApply.show(d, MenuTarget.SECURITY)
    }
}
