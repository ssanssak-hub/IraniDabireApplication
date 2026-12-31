package com.example.persianfontkeyboard.security

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SavedFilesActivity

/**
 * «سامانه امنیتی» (قفل برنامه).
 *
 * • پیش‌فرض: غیرفعال.
 * • دو روش: [METHOD_DEVICE] (اثر انگشت، چهره، پین/الگو/رمز خودِ گوشی از طریق BiometricPrompt)
 *   و [METHOD_PIN] (رمز اختصاصی برنامه، با امکان اثر انگشت/چهره در کنارش).
 * • روی «همهٔ» صفحه‌های برنامه (حتی صفحه‌هایی که از برنامه‌های دیگر باز می‌شوند) با
 *   ActivityLifecycleCallbacks اعمال می‌شود؛ یک پوشش کامل قبل از اولین فریم روی صفحه می‌آید.
 */
object AppLock {

    const val METHOD_DEVICE = 0
    const val METHOD_PIN = 1

    /** گزینه‌های «قفل شدن پس از» (ثانیه). */
    val TIMEOUTS = intArrayOf(0, 30, 60, 300, 900)

    private const val PREFS = "app_security_prefs"
    private const val K_ENABLED = "enabled"
    private const val K_METHOD = "method"
    private const val K_TIMEOUT = "timeout_sec"
    private const val K_SECURE = "secure_window"
    private const val K_PIN_BIO = "pin_biometric"
    private const val K_SCREEN_OFF = "lock_on_screen_off"
    private const val K_LOCK_TEXTS = "lock_saved_texts"

    private val AUTH_DEVICE =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    private val AUTH_BIO = BiometricManager.Authenticators.BIOMETRIC_WEAK

    internal fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------ تنظیمات
    fun isEnabled(ctx: Context) = prefs(ctx).getBoolean(K_ENABLED, false)
    fun method(ctx: Context) = prefs(ctx).getInt(K_METHOD, METHOD_DEVICE)
    /** قفل روشن است و هنوز باز نشده. */
    fun isLocked(ctx: Context) = isEnabled(ctx) && !unlocked
    fun setMethod(ctx: Context, m: Int) = prefs(ctx).edit().putInt(K_METHOD, m).apply()
    fun timeoutSec(ctx: Context) = prefs(ctx).getInt(K_TIMEOUT, 30)
    fun setTimeoutSec(ctx: Context, s: Int) = prefs(ctx).edit().putInt(K_TIMEOUT, s).apply()
    fun secureWindow(ctx: Context) = prefs(ctx).getBoolean(K_SECURE, true)
    fun pinBiometric(ctx: Context) = prefs(ctx).getBoolean(K_PIN_BIO, true)
    fun setPinBiometric(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_PIN_BIO, on).apply()

    fun lockOnScreenOff(ctx: Context) = prefs(ctx).getBoolean(K_SCREEN_OFF, false)
    fun setLockOnScreenOff(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_SCREEN_OFF, on).apply()

    fun lockTexts(ctx: Context) = prefs(ctx).getBoolean(K_LOCK_TEXTS, false)
    fun setLockTexts(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_LOCK_TEXTS, on).apply()

    fun setSecureWindow(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(K_SECURE, on).apply()
        refreshWindowFlags()
    }

    /** فعال/غیرفعال‌کردن؛ فراخوان باید پیش‌تر هویت کاربر را تأیید کرده باشد. */
    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(K_ENABLED, on).apply()
        markUnlocked()
        refreshWindowFlags()
    }

    fun timeoutLabel(sec: Int): String = when (sec) {
        0 -> AppLang.t("بلافاصله", "Immediately")
        30 -> AppLang.t("۳۰ ثانیه", "30 seconds")
        60 -> AppLang.t("۱ دقیقه", "1 minute")
        300 -> AppLang.t("۵ دقیقه", "5 minutes")
        900 -> AppLang.t("۱۵ دقیقه", "15 minutes")
        else -> "$sec s"
    }

    // ------------------------------------------------------------ توانایی گوشی
    fun deviceLockAvailable(ctx: Context): Boolean =
        try { BiometricManager.from(ctx).canAuthenticate(AUTH_DEVICE) == BiometricManager.BIOMETRIC_SUCCESS }
        catch (_: Exception) { false }

    fun biometricAvailable(ctx: Context): Boolean =
        try { BiometricManager.from(ctx).canAuthenticate(AUTH_BIO) == BiometricManager.BIOMETRIC_SUCCESS }
        catch (_: Exception) { false }

    // ------------------------------------------------------------ وضعیت زمان اجرا (فقط ترد اصلی)
    private var unlocked = false
    /** با رمز اضطراری باز شده؛ فقط در حافظه و تا قفل بعدی. */
    private var decoy = false
    private var started = 0
    private var backgroundAt = 0L
    private var authBusy = false
    private var authOwner: Activity? = null
    private var failOpenToastShown = false
    private var registered = false
    private val live = ArrayList<Activity>()
    private val guards = HashMap<Activity, Guard>()
    private val secureByUs = HashSet<Activity>()

    private class Guard(val view: LockView, val window: Dialog)

    /** دکمه‌های پوشش قفل؛ برای هر صفحه یک نمونه. */
    internal class Actions(val a: Activity) {
        fun device() = startDeviceAuth(a)
        fun bio() = startBioAuth(a)
        fun forgot() = startForgot(a)
        fun exit() { a.finishAffinity() }
        fun unlocked(duress: Boolean) = markUnlocked(duress)
    }

    fun install(app: Application) {
        if (registered) return
        registered = true
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (isEnabled(c) && lockOnScreenOff(c)) unlocked = false
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, s: Bundle?) {
                live.add(a)
                applyWindowFlag(a)
            }

            override fun onActivityStarted(a: Activity) {
                if (started == 0) {
                    if (backgroundAt > 0L && isEnabled(a)) {
                        val away = SystemClock.elapsedRealtime() - backgroundAt
                        if (away >= timeoutSec(a) * 1000L) unlocked = false
                    }
                    backgroundAt = 0L
                }
                started++
                onVisible(a)
            }

            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}

            override fun onActivityStopped(a: Activity) {
                started = (started - 1).coerceAtLeast(0)
                // چرخش صفحه (تغییر پیکربندی) «رفتن به پس‌زمینه» حساب نمی‌شود
                if (started == 0 && !a.isChangingConfigurations) backgroundAt = SystemClock.elapsedRealtime()
            }

            override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}

            override fun onActivityDestroyed(a: Activity) {
                live.remove(a)
                secureByUs.remove(a)
                removeGuard(a)
                if (authOwner === a) { authBusy = false; authOwner = null }
            }
        })
    }

    private fun onVisible(a: Activity) {
        if (a is LockActivity) return
        if (!isEnabled(a) || unlocked) { removeGuard(a); return }
        if (guards[a] == null) createGuard(a)
        startAuth(a)
    }

    /** همین حالا قفل کن (دکمهٔ «قفل کن»). */
    fun lockNow(a: Activity) {
        if (!isEnabled(a)) return
        unlocked = false
        onVisible(a)
    }

    fun isDecoy(ctx: Context) = decoy && isEnabled(ctx)

    /** پیش از کار با «متن‌های ذخیره‌شده»: اگر قفل جداگانه دارند، هویت دوباره پرسیده می‌شود. */
    fun withTexts(a: AppCompatActivity, onOk: () -> Unit) {
        if (!isDecoy(a) && lockTexts(a)) confirmIdentity(a, onOk) else onOk()
    }

    /** آیا فهرست فایل‌ها باید خالی نشان داده شود؟ */
    fun hideFiles(decoy: Boolean, isText: Boolean, lockTexts: Boolean, verified: Boolean) =
        decoy || (isText && lockTexts && !verified)

    internal fun markUnlocked(duress: Boolean = false) {
        unlocked = true
        decoy = duress
        // صفحه‌ای که پیش از قفل، فهرست واقعی را نشان می‌داده بسته می‌شود
        if (duress) for (a in live.toList()) if (a is SavedFilesActivity || a is SecurityActivity) a.finish()
        backgroundAt = 0L
        authBusy = false
        authOwner = null
        for (a in guards.keys.toList()) removeGuard(a)
        for (a in live.toList()) if (a is LockActivity) a.finish()
    }

    // ------------------------------------------------------------ پوشش
    /**
     * پوشش یک Dialog تمام‌صفحه است، نه یک View داخل صفحه: پنجره‌های باز (تنظیمات، پرسش و …) بالاتر از
     * View صفحه‌اند و اگر پوشش داخل صفحه بود، روی قفل دیده و استفاده می‌شدند.
     */
    private fun createGuard(a: Activity) {
        if (a.isFinishing) return
        val view = LockView(a, Actions(a)).apply { fitsSystemWindows = true }
        val dialog = object : Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar) {
            // برگشت فقط برنامه را به پس‌زمینه می‌برد
            @Deprecated("Deprecated in Java")
            override fun onBackPressed() { a.moveTaskToBack(true) }
        }
        dialog.setCancelable(false)
        dialog.setContentView(view)
        dialog.window?.apply {
            setWindowAnimations(0) // محو شدنِ تدریجی محتوای زیر را لحظه‌ای نشان می‌دهد
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (secureWindow(a)) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        try {
            (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(a.window.decorView.windowToken, 0)
        } catch (_: Exception) { }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        guards[a] = Guard(view, dialog)
    }

    private fun removeGuard(a: Activity) {
        guards.remove(a)?.let { disposeGuard(it) }
    }

    private fun disposeGuard(g: Guard) {
        g.view.stop()
        try { g.window.dismiss() } catch (_: IllegalArgumentException) { }
    }

    // ------------------------------------------------------------ پنجرهٔ امن (ضد اسکرین‌شات / پیش‌نمایش اخیر)
    private fun applyWindowFlag(a: Activity) {
        val want = isEnabled(a) && secureWindow(a)
        if (want) {
            a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureByUs.add(a)
        } else if (secureByUs.remove(a)) {
            a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun refreshWindowFlags() {
        for (a in live.toList()) applyWindowFlag(a)
    }

    // ------------------------------------------------------------ احراز هویت
    private fun startAuth(a: Activity) {
        if (authBusy) return
        if (method(a) == METHOD_DEVICE) {
            startDeviceAuth(a)
        } else {
            val bio = pinBiometric(a) && biometricAvailable(a)
            if (bio) startBioAuth(a) else viewFor(a)?.focusPin()
        }
    }

    internal fun startDeviceAuth(a: Activity) {
        if (authBusy) return
        if (!deviceLockAvailable(a)) { failOpen(a); return }
        if (a !is FragmentActivity) { openLockActivity(a); return }
        authBusy = true; authOwner = a
        showPrompt(
            a,
            AppLang.t("قفل برنامه", "App lock"),
            AppLang.t("برای ورود، هویت خود را تأیید کنید", "Verify it's you to continue"),
            allowDeviceCredential = true, negativeText = null,
            onSuccess = { authBusy = false; authOwner = null; markUnlocked() },
            onError = { code, msg -> authBusy = false; authOwner = null; handleError(a, code, msg) }
        )
    }

    internal fun startBioAuth(a: Activity) {
        if (authBusy) return
        if (!biometricAvailable(a)) { viewFor(a)?.focusPin(); return }
        if (a !is FragmentActivity) { openLockActivity(a); return }
        authBusy = true; authOwner = a
        showPrompt(
            a,
            AppLang.t("قفل برنامه", "App lock"),
            AppLang.t("اثر انگشت یا چهره", "Fingerprint or face"),
            allowDeviceCredential = false,
            negativeText = AppLang.t("وارد کردن رمز", "Use PIN"),
            onSuccess = { authBusy = false; authOwner = null; PinDialogs.warnFailures(a, PinStore.settleFailures(a)); markUnlocked() },
            onError = { code, msg ->
                authBusy = false; authOwner = null
                if (code == BiometricPrompt.ERROR_NEGATIVE_BUTTON) viewFor(a)?.focusPin() else handleError(a, code, msg)
            }
        )
    }

    /** «فراموشی رمز»: با قفل خودِ گوشی هویت تأیید می‌شود؛ سپس رمز برنامه حذف و قفل غیرفعال می‌شود. */
    internal fun startForgot(a: Activity) {
        if (authBusy) return
        if (!deviceLockAvailable(a)) {
            Toast.makeText(a, AppLang.t("این گوشی قفل صفحه ندارد؛ بازیابی رمز ممکن نیست.", "This phone has no screen lock; PIN recovery is not possible."), Toast.LENGTH_LONG).show()
            return
        }
        if (a !is FragmentActivity) { openLockActivity(a); return }
        authBusy = true; authOwner = a
        showPrompt(
            a,
            AppLang.t("بازنشانی رمز برنامه", "Reset app PIN"),
            AppLang.t("با قفل گوشی هویت خود را تأیید کنید؛ رمز برنامه حذف و قفل برنامه غیرفعال می‌شود.", "Verify with your phone lock; the app PIN will be removed and the app lock turned off."),
            allowDeviceCredential = true, negativeText = null,
            onSuccess = {
                authBusy = false; authOwner = null
                PinStore.clear(a)
                setLockTexts(a, false) // بدون رمز، قفل متن‌ها دیگر باز نمی‌شد
                setEnabled(a, false)
                Toast.makeText(a, AppLang.t("رمز حذف و قفل برنامه غیرفعال شد.", "PIN removed and app lock turned off."), Toast.LENGTH_LONG).show()
            },
            onError = { code, msg -> authBusy = false; authOwner = null; handleError(a, code, msg) }
        )
    }

    private fun handleError(a: Activity, code: Int, msg: CharSequence) {
        when (code) {
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_HW_NOT_PRESENT ->
                if (method(a) == METHOD_DEVICE) failOpen(a) else viewFor(a)?.focusPin()
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED -> { /* دکمهٔ «باز کردن قفل» روی پوشش می‌ماند */ }
            else -> viewFor(a)?.setMessage(msg.toString())
        }
    }

    /**
     * اگر کاربر بعد از فعال‌سازی، قفل صفحهٔ گوشی را برداشته باشد، برنامه نباید برای همیشه قفل بماند
     * (خودِ اندروید برای برداشتن قفل صفحه رمز می‌خواهد)؛ پس قفل موقتاً کنار می‌رود.
     */
    private fun failOpen(a: Activity) {
        if (!failOpenToastShown) {
            failOpenToastShown = true
            Toast.makeText(
                a,
                AppLang.t("قفل صفحهٔ گوشی تنظیم نیست؛ سامانه امنیتی موقتاً کار نمی‌کند.", "No phone screen lock is set; the security system is temporarily inactive."),
                Toast.LENGTH_LONG
            ).show()
        }
        markUnlocked()
    }

    private fun openLockActivity(a: Activity) {
        if (live.any { it is LockActivity }) return
        a.startActivity(Intent(a, LockActivity::class.java))
    }

    private fun viewFor(a: Activity): LockView? = guards[a]?.view ?: (a as? LockActivity)?.lockView

    /** برای صفحهٔ LockActivity: بر اساس روش انتخابی، احراز هویت را شروع می‌کند. */
    internal fun autoStart(a: LockActivity) {
        if (!isEnabled(a)) { a.finish(); return }
        if (unlocked) { a.finish(); return }
        startAuth(a)
    }

    /** پنجرهٔ سیستمی اثر انگشت/چهره/قفل گوشی. */
    internal fun showPrompt(
        host: FragmentActivity,
        title: String,
        subtitle: String?,
        allowDeviceCredential: Boolean,
        negativeText: String?,
        onSuccess: () -> Unit,
        onError: (Int, CharSequence) -> Unit
    ) {
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { onError(errorCode, errString) }
        }
        val b = BiometricPrompt.PromptInfo.Builder().setTitle(title)
        if (subtitle != null) b.setSubtitle(subtitle)
        if (allowDeviceCredential) {
            b.setAllowedAuthenticators(AUTH_DEVICE)
        } else {
            b.setAllowedAuthenticators(AUTH_BIO)
            b.setNegativeButtonText(negativeText ?: AppLang.t("انصراف", "Cancel"))
        }
        b.setConfirmationRequired(false)
        try {
            BiometricPrompt(host, ContextCompat.getMainExecutor(host), cb).authenticate(b.build())
        } catch (e: Exception) {
            onError(BiometricPrompt.ERROR_CANCELED, e.message ?: "")
        }
    }

    /**
     * تأیید هویتِ کاربر پیش از کارهای حساس (غیرفعال‌کردن، تغییر روش یا رمز).
     */
    fun confirmIdentity(a: AppCompatActivity, onOk: () -> Unit) {
        if (method(a) == METHOD_PIN) {
            PinDialogs.askCurrentPin(a, onOk)
            return
        }
        if (!deviceLockAvailable(a)) { onOk(); return }
        showPrompt(
            a,
            AppLang.t("تأیید هویت", "Verify identity"),
            AppLang.t("برای تغییر تنظیمات امنیتی لازم است", "Required to change security settings"),
            allowDeviceCredential = true, negativeText = null,
            onSuccess = onOk, onError = { _, _ -> }
        )
    }

    /** آزمایش یک‌باره پیش از فعال‌سازی، تا کاربر بیرون از برنامه قفل نشود. */
    fun testDeviceAuth(a: AppCompatActivity, onOk: () -> Unit) {
        showPrompt(
            a,
            AppLang.t("فعال‌سازی قفل برنامه", "Turn on app lock"),
            AppLang.t("برای اطمینان، یک‌بار هویت خود را تأیید کنید", "Verify once to make sure it works"),
            allowDeviceCredential = true, negativeText = null,
            onSuccess = onOk, onError = { _, _ -> }
        )
    }
}
