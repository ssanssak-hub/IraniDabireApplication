package com.example.persianfontkeyboard.physical

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.text.Selection
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.PointerIcon
import android.view.SearchEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import com.example.persianfontkeyboard.AppLang
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * صفحه‌هایی که «کیبورد اپلیکیشن» دارند این را پیاده می‌کنند تا با کیبورد فیزیکی، کیبورد روی صفحه خودکار
 * کنار برود و با قطع شدن کیبورد فیزیکی برگردد.
 */
interface AppKeyboardHider {
    /** کیبورد فیزیکی وصل است یا تایپ می‌کند: کیبورد روی صفحه را پنهان کن (کاربر می‌تواند دوباره بازش کند). */
    fun hideForPhysicalKeyboard()

    /** کیبورد فیزیکی قطع شد: اگر خودت پنهانش کرده بودی برگردان. */
    fun restoreAfterPhysicalKeyboard()
}

/**
 * نقطهٔ اتصال «پشتیبانی از کیبورد و ماوس فیزیکی» به کل برنامه.
 * یک‌جا (در StudioApp) نصب می‌شود و روی همهٔ Activityها کار می‌کند، بدون اینکه لازم باشد هر صفحه را جدا ویرایش کنیم:
 *  • چیدمان فارسی و میان‌بر تعویض زبان روی کیبورد فیزیکی
 *  • پنهان شدن خودکار کیبورد اپلیکیشن و کیبورد گوشی هنگام تایپ با کیبورد فیزیکی
 *  • شکل نشانگر ماوس در صفحه‌های عادی
 */
object PhysicalInputHook : Application.ActivityLifecycleCallbacks, PhysicalInputManager.Listener {

    private var installed = false
    private lateinit var app: Application

    private val hiders = CopyOnWriteArrayList<WeakReference<AppKeyboardHider>>()
    private var lastHideAt = 0L
    private var lastSwitchToastAt = 0L

    private val detector = LayoutSwitchDetector()
    /** کلیدهایی که فشار دادنشان را خودمان مصرف کردیم؛ رها کردنشان هم باید مصرف شود. */
    private val consumedDown = HashSet<Int>()

    fun install(application: Application) {
        if (installed) return
        installed = true
        app = application
        application.registerActivityLifecycleCallbacks(this)
        PhysicalInputManager.start(application)
        PhysicalInputManager.addListener(this)
    }

    // ───────────── ثبت کیبوردهای اپلیکیشن ─────────────

    fun registerHider(h: AppKeyboardHider) {
        hiders.removeAll { it.get() == null }
        if (hiders.none { it.get() === h }) hiders.add(WeakReference(h))
        // اگر همین حالا کیبورد فیزیکی وصل است، از همان اول کیبورد روی صفحه را نشان نده
        if (installed && wantsAutoHide(app) && PhysicalInputManager.hasKeyboard(app)) {
            try { h.hideForPhysicalKeyboard() } catch (_: Throwable) {}
        }
    }

    fun unregisterHider(h: AppKeyboardHider) {
        hiders.removeAll { it.get() == null || it.get() === h }
    }

    private fun wantsAutoHide(c: Context): Boolean =
        PhysicalInputPrefs.enabled(c) && PhysicalInputPrefs.hideSoftKeyboards(c)

    override fun onDevicesChanged() {
        if (!installed) return
        val hasKb = PhysicalInputManager.hasKeyboard(app)
        val auto = wantsAutoHide(app)
        for (ref in hiders) {
            val h = ref.get() ?: continue
            try {
                // اگر کیبورد قطع شده یا کاربر «پنهان کردن خودکار» را خاموش کرده، کیبورد روی صفحه برگردد
                if (hasKb && auto) h.hideForPhysicalKeyboard() else h.restoreAfterPhysicalKeyboard()
            } catch (_: Throwable) {
            }
        }
    }

    // ───────────── چرخهٔ زندگی Activityها ─────────────

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        wrapWindow(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        wrapWindow(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        wrapWindow(activity)
        applyPointerShape(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        detector.reset()
        consumedDown.clear()
    }

    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    private val wrapped = java.util.WeakHashMap<Activity, Boolean>()

    private fun wrapWindow(activity: Activity) {
        try {
            if (wrapped.containsKey(activity)) return
            val w = activity.window ?: return
            val cb = w.callback ?: return
            if (cb is HookCallback) { wrapped[activity] = true; return }
            w.callback = HookCallback(cb, activity)
            wrapped[activity] = true
        } catch (_: Throwable) {
        }
    }

    // ───────────── شکل نشانگر ماوس ─────────────

    private fun applyPointerShape(activity: Activity) {
        if (Build.VERSION.SDK_INT < 24) return
        try {
            val decor = activity.window?.decorView ?: return
            val type = when (if (PhysicalInputPrefs.enabled(activity)) PhysicalInputPrefs.pointerShape(activity) else 0) {
                1 -> PointerIcon.TYPE_ARROW
                2 -> PointerIcon.TYPE_HAND
                3 -> PointerIcon.TYPE_CROSSHAIR
                else -> -1
            }
            decor.pointerIcon = if (type < 0) null else PointerIcon.getSystemIcon(activity, type)
        } catch (_: Throwable) {
        }
    }

    // ───────────── کیبورد فیزیکی ─────────────

    /** رویداد کلید قبل از رسیدن به صفحه؛ true = مصرف شد. */
    internal fun onKey(act: Activity, ev: KeyEvent, focused: View? = act.currentFocus): Boolean {
        if (!PhysicalInputPrefs.enabled(act)) return false
        if ((ev.flags and KeyEvent.FLAG_SOFT_KEYBOARD) != 0) return false
        if (!PhysicalInputManager.isPhysicalKeyboard(ev.device)) return false

        val down = ev.action == KeyEvent.ACTION_DOWN
        // تکرارِ میان‌بری که مصرف شده (Ctrl+Space یا Caps Lock نگه‌داشته) نباید به کادر متن برسد
        if (down && ev.repeatCount > 0 && ev.keyCode in consumedDown &&
            (ev.isCtrlPressed || ev.keyCode == KeyEvent.KEYCODE_CAPS_LOCK)
        ) return true
        val up = ev.action == KeyEvent.ACTION_UP

        // رها کردن کلیدی که فشارش را خودمان مصرف کرده بودیم
        if (up && consumedDown.remove(ev.keyCode)) return true

        // تایپ با کیبورد فیزیکی = کیبوردهای روی صفحه کنار بروند
        if (down && PhysicalInputPrefs.hideSoftKeyboards(act) && !LayoutSwitchDetector.isModifier(ev.keyCode)) {
            hideSoftKeyboards(act)
        }

        if (!PhysicalInputPrefs.persianLayout(act)) return false

        // میان‌بر تعویض زبان
        detector.shortcut = PhysicalInputPrefs.switchShortcut(act)
        val r = detector.onKey(
            ev.keyCode, down, ev.isCtrlPressed, ev.isAltPressed, ev.isShiftPressed, ev.repeatCount
        )
        if (r != SwitchResult.NONE) {
            toggleLanguage(act)
            if (r == SwitchResult.TOGGLE_AND_CONSUME) {
                if (down) consumedDown.add(ev.keyCode)
                return true
            }
            return false
        }

        // نوشتن با چیدمان فارسی
        if (!down) return false
        if (!PhysicalInputPrefs.persianActive(act)) return false
        if (ev.isCtrlPressed || ev.isAltPressed || ev.isMetaPressed) return false
        val f = focused as? EditText ?: return false
        // با NumLock خاموش، صفحه‌شمار کلید جهت‌نماست نه عدد
        if (ev.keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 && !ev.isNumLockOn) return false
        if (!isTextTarget(f)) return false
        val s = PersianKeyLayout.map(
            ev.keyCode, ev.isShiftPressed,
            PhysicalInputPrefs.persianDigits(act), PhysicalInputPrefs.zwnjOnShiftSpace(act)
        ) ?: return false
        insert(f, s)
        consumedDown.add(ev.keyCode)
        return true
    }

    /** فقط کادرهای متنی؛ نه عددی، نه تلفن، نه تاریخ. */
    private fun isTextTarget(f: EditText): Boolean {
        if (!f.isEnabled || f.keyListener == null) return false
        return PersianTargetRule.accepts(f.inputType)
    }

    /**
     * پنجره‌های کوچک (دیالوگ) پنجرهٔ جدا دارند و پوشش Activity به آن‌ها نمی‌رسد؛
     * بعد از show() این را صدا بزنید تا چیدمان فارسی و میان‌بر زبان در دیالوگ هم کار کند.
     */
    fun attachDialog(dialog: android.app.Dialog) {
        try {
            var c: Context? = dialog.context
            while (c != null && c !is Activity) c = (c as? android.content.ContextWrapper)?.baseContext
            val act = c as? Activity ?: return
            val w = dialog.window ?: return
            val base = w.callback ?: return
            // دوبار پوشاندن یعنی هر کلید دوبار پردازش شود
            if (base is HookCallback) return
            w.callback = HookCallback(base, act) { dialog.currentFocus }
        } catch (_: Throwable) {
        }
    }

    private fun insert(tv: EditText, s: String) {
        val e = tv.text ?: return
        var a = tv.selectionStart
        var b = tv.selectionEnd
        if (a < 0 || b < 0) { a = e.length; b = e.length }
        val st = minOf(a, b)
        val en = maxOf(a, b)
        val before = e.length
        e.replace(st, en, s)
        // اگر فیلتر طول (maxLength) جلوی درج را گرفته باشد، نشانگر را درست می‌گذاریم
        val inserted = (e.length - (before - (en - st))).coerceIn(0, s.length)
        Selection.setSelection(e, (st + inserted).coerceIn(0, e.length))
    }

    private fun toggleLanguage(act: Activity) {
        val now = !PhysicalInputPrefs.persianActive(act)
        PhysicalInputPrefs.setPersianActive(act, now)
        if (PhysicalInputPrefs.toastOnSwitch(act)) {
            val t = SystemClock.uptimeMillis()
            if (t - lastSwitchToastAt > 250L) {
                lastSwitchToastAt = t
                Toast.makeText(
                    act,
                    if (now) AppLang.t("کیبورد فیزیکی: فارسی", "Physical keyboard: Persian")
                    else AppLang.t("کیبورد فیزیکی: انگلیسی", "Physical keyboard: English"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun hideSoftKeyboards(act: Activity) {
        val t = SystemClock.uptimeMillis()
        if (t - lastHideAt < 1500L) return
        lastHideAt = t
        try {
            val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val f = act.currentFocus
            if (f != null) imm?.hideSoftInputFromWindow(f.windowToken, 0)
        } catch (_: Throwable) {
        }
        for (ref in hiders) {
            val h = ref.get() ?: continue
            try { h.hideForPhysicalKeyboard() } catch (_: Throwable) {}
        }
    }

    // ───────────── پوشش Window.Callback ─────────────

    /**
     * همهٔ متدها به Callback اصلی می‌روند؛ فقط dispatchKeyEvent پیش از آن بررسی می‌شود.
     * متدهای پیش‌فرض (default) هم صریح نوشته شده‌اند تا مطمئن باشیم همه به اصلی می‌رسند.
     */
    internal class HookCallback(
        private val base: Window.Callback,
        private val act: Activity,
        private val focus: () -> View? = { act.currentFocus }
    ) : Window.Callback {

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            val handled = try { PhysicalInputHook.onKey(act, event, focus()) } catch (_: Throwable) { false }
            return handled || base.dispatchKeyEvent(event)
        }

        override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean = base.dispatchKeyShortcutEvent(event)
        override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean = base.dispatchTouchEvent(event)
        override fun dispatchTrackballEvent(event: android.view.MotionEvent): Boolean = base.dispatchTrackballEvent(event)
        override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean = base.dispatchGenericMotionEvent(event)
        override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean =
            base.dispatchPopulateAccessibilityEvent(event)

        override fun onCreatePanelView(featureId: Int): View? = base.onCreatePanelView(featureId)
        override fun onCreatePanelMenu(featureId: Int, menu: Menu): Boolean = base.onCreatePanelMenu(featureId, menu)
        override fun onPreparePanel(featureId: Int, view: View?, menu: Menu): Boolean = base.onPreparePanel(featureId, view, menu)
        override fun onMenuOpened(featureId: Int, menu: Menu): Boolean = base.onMenuOpened(featureId, menu)
        override fun onMenuItemSelected(featureId: Int, item: MenuItem): Boolean = base.onMenuItemSelected(featureId, item)
        override fun onWindowAttributesChanged(attrs: WindowManager.LayoutParams?) = base.onWindowAttributesChanged(attrs)
        override fun onContentChanged() = base.onContentChanged()
        override fun onWindowFocusChanged(hasFocus: Boolean) = base.onWindowFocusChanged(hasFocus)
        override fun onAttachedToWindow() = base.onAttachedToWindow()
        override fun onDetachedFromWindow() = base.onDetachedFromWindow()
        override fun onPanelClosed(featureId: Int, menu: Menu) = base.onPanelClosed(featureId, menu)
        override fun onSearchRequested(): Boolean = base.onSearchRequested()
        override fun onSearchRequested(searchEvent: SearchEvent?): Boolean = base.onSearchRequested(searchEvent)
        override fun onWindowStartingActionMode(callback: ActionMode.Callback?): ActionMode? =
            base.onWindowStartingActionMode(callback)
        override fun onWindowStartingActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
            base.onWindowStartingActionMode(callback, type)
        override fun onActionModeStarted(mode: ActionMode?) = base.onActionModeStarted(mode)
        override fun onActionModeFinished(mode: ActionMode?) = base.onActionModeFinished(mode)

        override fun onProvideKeyboardShortcuts(
            data: MutableList<android.view.KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int
        ) {
            base.onProvideKeyboardShortcuts(data, menu, deviceId)
        }

        override fun onPointerCaptureChanged(hasCapture: Boolean) {
            if (Build.VERSION.SDK_INT >= 26) base.onPointerCaptureChanged(hasCapture)
        }
    }
}
