package com.example.persianfontkeyboard.security

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.CountDownTimer
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R

/** ابزارهای کوچک ظاهری که از تم برنامه رنگ می‌گیرند. */
internal object SecUi {
    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun color(c: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        if (!c.theme.resolveAttribute(attr, tv, true)) return fallback
        return if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) tv.data
        else try { ContextCompat.getColor(c, tv.resourceId) } catch (_: Exception) { fallback }
    }

    fun pill(c: Context, text: String, filled: Boolean, onClick: () -> Unit): TextView {
        val accent = color(c, R.attr.appAccent, 0xFF6C4CF1.toInt())
        return TextView(c).apply {
            this.text = text
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12))
            if (filled) {
                setTextColor(color(c, R.attr.appOnAccent, Color.WHITE))
                background = GradientDrawable().apply { cornerRadius = dp(c, 14).toFloat(); setColor(accent) }
            } else {
                setTextColor(accent)
                background = GradientDrawable().apply {
                    cornerRadius = dp(c, 14).toFloat(); setColor(Color.TRANSPARENT); setStroke(dp(c, 1), accent)
                }
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    fun pinEdit(c: Context, hint: String) = EditText(c).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(InputFilter.LengthFilter(PinStore.MAX_LEN))
        this.hint = hint
        gravity = Gravity.CENTER
        textSize = 22f
        textDirection = View.TEXT_DIRECTION_LTR
        imeOptions = EditorInfo.IME_ACTION_DONE
    }
}

/** صفحهٔ پوشش قفل (هم روی صفحه‌ها و هم داخل LockActivity). */
internal class LockView(private val act: Activity, private val actions: AppLock.Actions) : FrameLayout(act) {

    private val pinMode = AppLock.method(act) == AppLock.METHOD_PIN
    private val msg: TextView
    private var pinField: EditText? = null
    private var okBtn: TextView? = null
    private var timer: CountDownTimer? = null

    private fun dp(v: Int) = SecUi.dp(act, v)

    init {
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        elevation = 1000f
        layoutDirection = AppLang.layoutDirection
        setBackgroundColor(SecUi.color(act, R.attr.appBackground, 0xFF1B1B1F.toInt()))
        val textColor = SecUi.color(act, R.attr.appText, Color.WHITE)
        val subColor = SecUi.color(act, R.attr.appSecondaryText, 0xFFB0B0BA.toInt())
        val accent = SecUi.color(act, R.attr.appAccent, 0xFF6C4CF1.toInt())

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(24))
        }
        col.addView(ImageView(act).apply {
            setImageResource(R.drawable.ic_security_shield)
            setColorFilter(accent)
        }, LinearLayout.LayoutParams(dp(72), dp(72)))
        col.addView(TextView(act).apply {
            text = AppLang.t("برنامه قفل است", "The app is locked")
            setTextColor(textColor); textSize = 20f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(6))
        })
        col.addView(TextView(act).apply {
            text = if (pinMode) AppLang.t("رمز برنامه را وارد کنید.", "Enter the app PIN.")
            else AppLang.t("برای ورود، با اثر انگشت، چهره یا قفل صفحهٔ گوشی هویت خود را تأیید کنید.",
                "Verify with your fingerprint, face or phone screen lock to continue.")
            setTextColor(subColor); textSize = 14f; gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        })

        msg = TextView(act).apply {
            setTextColor(0xFFE5484D.toInt()); textSize = 13f; gravity = Gravity.CENTER
            visibility = View.GONE; setPadding(0, 0, 0, dp(10))
        }

        val wide = LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }

        if (pinMode) {
            val f = SecUi.pinEdit(act, AppLang.t("رمز", "PIN"))
            f.setTextColor(textColor)
            f.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { submit(); true } else false }
            pinField = f
            col.addView(f, LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT))
            col.addView(msg, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            val ok = SecUi.pill(act, AppLang.t("تأیید", "Confirm"), true) { submit() }
            okBtn = ok
            col.addView(ok, wide)
            if (AppLock.pinBiometric(act) && AppLock.biometricAvailable(act)) {
                col.addView(SecUi.pill(act, AppLang.t("ورود با اثر انگشت / چهره", "Use fingerprint / face"), false) { actions.bio() }, wide)
            }
            if (AppLock.deviceLockAvailable(act)) {
                col.addView(SecUi.pill(act, AppLang.t("فراموشی رمز", "Forgot PIN"), false) { actions.forgot() }, wide)
            }
            val left = PinStore.lockoutLeftMs(act)
            if (left > 0L) startCountdown(left)
        } else {
            col.addView(msg)
            col.addView(SecUi.pill(act, AppLang.t("باز کردن قفل", "Unlock"), true) { actions.device() }, wide)
        }
        col.addView(SecUi.pill(act, AppLang.t("خروج از برنامه", "Exit app"), false) { actions.exit() }, wide)

        val scroll = ScrollView(act).apply { isFillViewport = true }
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setMessage(s: String?) {
        if (s.isNullOrEmpty()) { msg.visibility = View.GONE } else { msg.text = s; msg.visibility = View.VISIBLE }
    }

    fun focusPin() {
        val f = pinField ?: return
        f.requestFocus()
        try {
            (act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(f, InputMethodManager.SHOW_IMPLICIT)
        } catch (_: Exception) { }
    }

    fun stop() { timer?.cancel(); timer = null }

    private fun hideIme() {
        try {
            (act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
        } catch (_: Exception) { }
    }

    private fun submit() {
        val f = pinField ?: return
        val pin = f.text?.toString().orEmpty()
        if (pin.length < PinStore.MIN_LEN) {
            setMessage(AppLang.t("رمز حداقل ۴ رقم است.", "The PIN has at least 4 digits."))
            return
        }
        val failed = PinStore.failCount(act)
        when (val r = PinStore.verify(act, pin, allowDuress = true)) {
            is PinStore.Result.Ok -> {
                hideIme()
                if (!r.duress) PinDialogs.warnFailures(act, failed)
                actions.unlocked(r.duress)
            }
            is PinStore.Result.Wrong -> {
                f.text?.clear()
                setMessage(AppLang.t("رمز اشتباه است. ${r.attemptsLeft} تلاش دیگر تا قفل موقت.", "Wrong PIN. ${r.attemptsLeft} attempts left before a temporary lock."))
            }
            is PinStore.Result.LockedOut -> { f.text?.clear(); startCountdown(r.millisLeft) }
        }
    }

    private fun startCountdown(ms: Long) {
        timer?.cancel()
        pinField?.isEnabled = false
        okBtn?.isEnabled = false
        okBtn?.alpha = 0.5f
        timer = object : CountDownTimer(ms, 1000L) {
            override fun onTick(left: Long) {
                val s = (left + 999L) / 1000L
                setMessage(AppLang.t("تلاش‌های ناموفق زیاد بود. ${s / 60}:${"%02d".format(s % 60)} صبر کنید.",
                    "Too many failed attempts. Wait ${s / 60}:${"%02d".format(s % 60)}."))
            }
            override fun onFinish() {
                setMessage(null)
                pinField?.isEnabled = true
                okBtn?.isEnabled = true
                okBtn?.alpha = 1f
            }
        }.start()
    }
}

/** پنجره‌های ساخت و پرسیدن رمز برنامه. */
internal object PinDialogs {

    /** هشدار پاسداری: کسی پیش از این ورود، رمز اشتباه زده است. */
    fun warnFailures(c: Context, n: Int) {
        if (n <= 0) return
        Toast.makeText(c, AppLang.t("⚠️ پیش از این ورود، $n بار رمز اشتباه وارد شده بود.", "⚠️ $n wrong PIN attempt(s) before this unlock."), Toast.LENGTH_LONG).show()
    }

    fun askCurrentPin(a: AppCompatActivity, onOk: () -> Unit) {
        val left = PinStore.lockoutLeftMs(a)
        if (left > 0L) {
            Toast.makeText(a, AppLang.t("به‌دلیل رمزهای اشتباه، موقتاً قفل است (${(left + 999) / 1000} ثانیه).", "Temporarily locked after wrong PINs (${(left + 999) / 1000} s)."), Toast.LENGTH_LONG).show()
            return
        }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(SecUi.dp(a, 24), SecUi.dp(a, 12), SecUi.dp(a, 24), 0) }
        val f = SecUi.pinEdit(a, AppLang.t("رمز فعلی", "Current PIN"))
        box.addView(f)
        val d = AlertDialog.Builder(a)
            .setTitle(AppLang.t("تأیید هویت", "Verify identity"))
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "Confirm"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when (val r = PinStore.verify(a, f.text?.toString().orEmpty())) {
                    is PinStore.Result.Ok -> { d.dismiss(); onOk() }
                    is PinStore.Result.Wrong -> { f.text?.clear(); f.error = AppLang.t("رمز اشتباه است (${r.attemptsLeft} تلاش دیگر)", "Wrong PIN (${r.attemptsLeft} left)") }
                    is PinStore.Result.LockedOut -> { d.dismiss(); Toast.makeText(a, AppLang.t("چند دقیقه صبر کنید.", "Please wait a few minutes."), Toast.LENGTH_LONG).show() }
                }
            }
        }
        d.showPersian()
    }

    fun setNewPin(a: AppCompatActivity, duress: Boolean = false, onDone: () -> Unit) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(SecUi.dp(a, 24), SecUi.dp(a, 12), SecUi.dp(a, 24), 0) }
        val f1 = SecUi.pinEdit(a, AppLang.t("رمز جدید (۴ تا ۸ رقم)", "New PIN (4–8 digits)"))
        val f2 = SecUi.pinEdit(a, AppLang.t("تکرار رمز", "Repeat PIN"))
        box.addView(f1); box.addView(f2)
        if (!duress && !AppLock.deviceLockAvailable(a)) {
            box.addView(TextView(a).apply {
                text = AppLang.t("هشدار: گوشی شما قفل صفحه ندارد؛ اگر رمز را فراموش کنید راه بازیابی نیست (فقط پاک‌کردن داده‌های برنامه).",
                    "Warning: your phone has no screen lock; if you forget the PIN there is no recovery (only clearing app data).")
                textSize = 12f; setTextColor(0xFFE5484D.toInt()); setPadding(0, SecUi.dp(a, 8), 0, 0)
            })
        }
        val d = AlertDialog.Builder(a)
            .setTitle(if (duress) AppLang.t("ساخت رمز اضطراری", "Create duress PIN") else AppLang.t("ساخت رمز برنامه", "Create app PIN"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p1 = f1.text?.toString().orEmpty()
                val p2 = f2.text?.toString().orEmpty()
                when {
                    p1.length < PinStore.MIN_LEN -> f1.error = AppLang.t("حداقل ۴ رقم", "At least 4 digits")
                    p1 != p2 -> f2.error = AppLang.t("دو رمز یکسان نیستند", "The PINs don't match")
                    (if (duress) PinStore.isMainPin(a, p1) else PinStore.isDuressPin(a, p1)) -> f1.error = AppLang.t("این رمز با رمز دیگر یکی است", "Same as your other PIN")
                    else -> { if (duress) PinStore.setDuress(a, p1) else PinStore.setPin(a, p1); d.dismiss(); onDone() }
                }
            }
        }
        d.showPersian()
    }
}
