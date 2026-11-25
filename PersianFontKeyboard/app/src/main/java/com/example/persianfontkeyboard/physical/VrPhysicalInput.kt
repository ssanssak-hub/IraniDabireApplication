package com.example.persianfontkeyboard.physical

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import com.example.persianfontkeyboard.dictionary.vr.VrHallRenderer

/**
 * کیبورد و ماوس فیزیکی در «تالار کتیبه‌ها (VR)»؛ مشترک بین تالار عادی/عینک ([xr] = false)
 * و تالار واقعی OpenXR ([xr] = true).
 *
 *  • ماوس آزاد: نشانگر سیستم + تغییر شکل روی لوح‌ها؛ کلیک چپ = انتخاب؛ کشیدن = نگاه؛ چرخ = راه رفتن؛ کلیک وسط = نگاه با ماوس.
 *  • نگاه با ماوس (قفل نشانگر): حرکت ماوس مستقیم نگاه را می‌چرخاند؛ نشانگر انتخابی وسط صفحه کشیده می‌شود.
 *  • هدست OpenXR: ماوس یک نشانگر شناور نسبت به جهت سر دارد (قفل نشانگر لازم است).
 *  • کیبورد: W A S D / جهت‌ها، Q E، Shift، فاصله، Esc، Tab، اعداد…
 */
class VrPhysicalInput(
    private val act: Activity,
    private val renderer: VrHallRenderer,
    private val xr: Boolean,
    private val host: Host
) {
    interface Host {
        fun exitHall()
        fun togglePanel() {}
        fun toggleMap() {}
        fun cycleTheme() {}
        fun cycleWeather() {}
        fun showHelp() {}
        fun favorite() {}
    }

    /** نمایی که قفل نشانگر روی آن گرفته می‌شود (باید فوکوس بگیرد). */
    private var captureView: View? = null
    private var lastX = 0f
    private var lastY = 0f
    private var capturedWanted = false

    fun active(): Boolean = PhysicalInputPrefs.enabled(act) && PhysicalInputPrefs.vrEnabled(act)

    /** هر بار که تنظیم‌ها ممکن است عوض شده باشند (ورود به تالار و بازگشت از تنظیمات). */
    fun applyPrefs() {
        renderer.setMouseCursor(
            PhysicalInputPrefs.vrCursorStyle(act).key,
            PhysicalInputPrefs.vrCursorSize(act),
            VrCursorPalette.rgb(PhysicalInputPrefs.vrCursorColor(act))
        )
    }

    fun attach(view: View) {
        captureView = view
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        if (Build.VERSION.SDK_INT >= 26) {
            view.setOnCapturedPointerListener { _, ev -> onCaptured(ev) }
        }
        applyPrefs()
    }

    // ───────────── قفل نشانگر ─────────────

    fun isCaptured(): Boolean =
        Build.VERSION.SDK_INT >= 26 && (captureView?.hasPointerCapture() == true)

    fun setCapture(on: Boolean) {
        val v = captureView ?: return
        if (Build.VERSION.SDK_INT < 26) return
        capturedWanted = on
        try {
            if (on) {
                v.requestFocus()
                v.requestPointerCapture()
            } else {
                v.releasePointerCapture()
            }
        } catch (_: Throwable) {
        }
        renderer.setMouseCaptured(on)
        if (on) { renderer.input.hoverX = -1f; renderer.input.hoverY = -1f }
    }

    fun toggleCapture() = setCapture(!isCaptured())

    /** پنجره دوباره فوکوس گرفت؛ اگر قفل می‌خواستیم برگردانیم. */
    fun onWindowFocus(hasFocus: Boolean) {
        if (!active()) return
        if (hasFocus) {
            if (capturedWanted || (xr && PhysicalInputPrefs.vrXrMouseAim(act) && PhysicalInputManager.hasMouse(act))) setCapture(true)
            else if (!xr && PhysicalInputPrefs.vrStartMouseLook(act) && PhysicalInputManager.hasMouse(act)) setCapture(true)
        } else {
            renderer.setMouseCaptured(false)
        }
    }

    fun onPointerCaptureChanged(has: Boolean) {
        renderer.setMouseCaptured(has && !xr)
        if (!has) capturedWanted = false
    }

    // ───────────── کیبورد ─────────────

    fun onKeyDown(keyCode: Int, ev: KeyEvent): Boolean {
        if (!active() || !PhysicalInputPrefs.vrKeys(act)) return false
        if (ev.isCtrlPressed || ev.isAltPressed || ev.isMetaPressed) return false
        val inp = renderer.input
        val first = ev.repeatCount == 0
        when (VrKeyMap.actionFor(keyCode)) {
            VrKeyAction.FORWARD -> inp.keyForward = true
            VrKeyAction.BACK -> inp.keyBack = true
            VrKeyAction.LEFT -> inp.keyLeft = true
            VrKeyAction.RIGHT -> inp.keyRight = true
            VrKeyAction.TURN_LEFT -> { inp.keyTurn = -1f; if (xr && first) inp.pushTurnStep(-1) }
            VrKeyAction.TURN_RIGHT -> { inp.keyTurn = 1f; if (xr && first) inp.pushTurnStep(1) }
            VrKeyAction.RUN -> inp.keyRun = true
            VrKeyAction.SELECT -> if (first) select()
            VrKeyAction.RECENTER -> if (first) { if (xr) inp.resetAim() else renderer.requestRecenter() }
            VrKeyAction.ESCAPE -> if (first) escape()
            VrKeyAction.TOGGLE_MOUSE_LOOK -> if (first) toggleCapture()
            VrKeyAction.TOGGLE_MAP -> if (first) host.toggleMap()
            VrKeyAction.CYCLE_THEME -> if (first) host.cycleTheme()
            VrKeyAction.CYCLE_WEATHER -> if (first) host.cycleWeather()
            VrKeyAction.TOGGLE_PANEL -> if (first) host.togglePanel()
            VrKeyAction.HELP -> if (first) host.showHelp()
            VrKeyAction.FAVORITE -> if (first) host.favorite()
            VrKeyAction.SLOT -> if (first) renderer.requestSlot(VrKeyMap.slotFor(keyCode))
            VrKeyAction.NONE -> return false
        }
        return true
    }

    fun onKeyUp(keyCode: Int): Boolean {
        if (!active() || !PhysicalInputPrefs.vrKeys(act)) return false
        val inp = renderer.input
        when (VrKeyMap.actionFor(keyCode)) {
            VrKeyAction.FORWARD -> inp.keyForward = false
            VrKeyAction.BACK -> inp.keyBack = false
            VrKeyAction.LEFT -> inp.keyLeft = false
            VrKeyAction.RIGHT -> inp.keyRight = false
            VrKeyAction.TURN_LEFT, VrKeyAction.TURN_RIGHT -> inp.keyTurn = 0f
            VrKeyAction.RUN -> inp.keyRun = false
            VrKeyAction.NONE -> return false
            else -> {}
        }
        return true
    }

    fun releaseKeys() {
        val i = renderer.input
        i.keyForward = false; i.keyBack = false; i.keyLeft = false; i.keyRight = false
        i.keyTurn = 0f; i.keyRun = false
        i.hoverX = -1f; i.hoverY = -1f
    }

    private fun select() {
        if (xr) {
            touchAim()
            renderer.input.pushXrClick(1)
        } else {
            renderer.requestSelect()
        }
    }

    private fun escape() {
        when {
            isCaptured() && !xr -> setCapture(false)
            renderer.isCardOpen() -> renderer.requestCloseCard()
            else -> host.exitHall()
        }
    }

    private fun touchAim() {
        renderer.input.mouseAimUntil = SystemClock.uptimeMillis() + AIM_HOLD_MS
    }

    // ───────────── ماوس ─────────────

    /** کلیک راست ماوس را اندروید به «بازگشت» تبدیل می‌کند؛ true = مصرف شد (تالار بسته نشود). */
    fun onBack(ev: KeyEvent): Boolean {
        if (!active() || !ev.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        if (PhysicalInputPrefs.vrSwapButtons(act)) select() else secondaryClick()
        return true
    }

    private fun secondaryClick() {
        if (xr) { touchAim(); renderer.input.pushXrClick(2) } else renderer.requestCloseCard()
    }

    /** رویدادهای حرکت بدون قفل: شناور شدن (hover) و چرخ. true = مصرف شد. */
    fun onGenericMotion(ev: MotionEvent): Boolean {
        if (!active() || !ev.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER -> {
                if (!xr) {
                    renderer.input.hoverX = ev.x
                    renderer.input.hoverY = ev.y
                    updatePointerIcon()
                }
                return false
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                renderer.input.hoverX = -1f; renderer.input.hoverY = -1f
                return false
            }
            MotionEvent.ACTION_SCROLL -> {
                wheel(ev.getAxisValue(MotionEvent.AXIS_VSCROLL))
                return true
            }
        }
        return false
    }

    private fun updatePointerIcon() {
        if (Build.VERSION.SDK_INT < 24) return
        val v = captureView ?: return
        try {
            v.pointerIcon = PointerIcon.getSystemIcon(
                act, if (renderer.mouseHoverHit) PointerIcon.TYPE_HAND else PointerIcon.TYPE_ARROW
            )
        } catch (_: Throwable) {
        }
    }

    private fun wheel(v: Float) {
        if (!PhysicalInputPrefs.vrWheelWalk(act)) return
        val m = MouseMath.wheelToMeters(v, 0.6f, PhysicalInputPrefs.vrWheelInvert(act))
        if (m != 0f) renderer.input.addWheelWalk(m)
    }

    /** کلیک‌های ماوس در هدست بدون قفل نشانگر (لمس‌گونه). */
    fun onTouchLike(ev: MotionEvent): Boolean {
        if (!xr || !active() || ev.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE) return false
        if (ev.actionMasked != MotionEvent.ACTION_DOWN) return true
        if (!isCaptured()) setCapture(true)
        val b = ev.buttonState
        if ((b and MotionEvent.BUTTON_TERTIARY) != 0) { renderer.input.resetAim(); return true }
        val swap = PhysicalInputPrefs.vrSwapButtons(act)
        if ((b and MotionEvent.BUTTON_PRIMARY) != 0) { if (swap) secondaryClick() else select() }
        return true
    }

    /** رویدادهای ماوسِ قفل‌شده (حرکت نسبی). */
    fun onCaptured(ev: MotionEvent): Boolean {
        if (!active()) return false
        val inp = renderer.input
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                val dx: Float; val dy: Float
                if ((ev.source and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE) {
                    dx = ev.x; dy = ev.y
                } else {
                    dx = ev.x - lastX; dy = ev.y - lastY
                }
                lastX = ev.x; lastY = ev.y
                val a = MouseMath.lookDelta(dx, dy, PhysicalInputPrefs.vrSensitivity(act), PhysicalInputPrefs.vrInvertY(act))
                if (xr) {
                    inp.addAim(a[0], a[1])
                    touchAim()
                } else {
                    inp.addLook(a[0], a[1])
                }
                return true
            }
            MotionEvent.ACTION_BUTTON_PRESS -> {
                val swap = PhysicalInputPrefs.vrSwapButtons(act)
                when (ev.actionButton) {
                    MotionEvent.BUTTON_PRIMARY -> if (swap) secondaryClick() else select()
                    MotionEvent.BUTTON_SECONDARY -> if (swap) select() else secondaryClick()
                    MotionEvent.BUTTON_TERTIARY -> if (xr) inp.resetAim() else setCapture(false)
                }
                return true
            }
            MotionEvent.ACTION_SCROLL -> {
                wheel(ev.getAxisValue(MotionEvent.AXIS_VSCROLL))
                return true
            }
        }
        return true
    }

    companion object {
        const val AIM_HOLD_MS = 4000L
    }
}
