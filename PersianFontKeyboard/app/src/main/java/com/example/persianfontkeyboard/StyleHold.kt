package com.example.persianfontkeyboard

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Toast
import kotlin.math.abs

/**
 * نگه‌داشتن طولانی روی هر دکمهٔ میانبر یا دکمهٔ بالای صفحه (آیکون یا متن):
 * بعد از [HOLD_MS] سبک نمایش بین «آیکون» و «متن» عوض می‌شود و تا وقتی انگشت روی دکمه است،
 * هر [HOLD_MS] یک‌بار دوباره عوض می‌شود. وقتی عوض‌شدن اتفاق افتاد، رها کردن انگشت کلیکِ عادیِ دکمه را
 * اجرا نمی‌کند. انتخاب کاربر ذخیره می‌شود و همهٔ دکمه‌ها و نوارها خودشان به‌روز می‌شوند.
 */
object StyleHold {

    const val HOLD_MS = 5000L

    private val handler = Handler(Looper.getMainLooper())

    /** سبک را عوض می‌کند و یک پیام کوتاه نشان می‌دهد. */
    fun toggle(context: Context) {
        val style = ShortcutsManager.toggleDisplayStyle(context)
        Toast.makeText(
            context,
            if (style == ShortcutsManager.STYLE_ICON) AppLang.t("نمایش به حالت آیکون درآمد", "Display switched to icon mode") else AppLang.t("نمایش به حالت متن درآمد", "Display switched to text mode"),
            Toast.LENGTH_SHORT
        ).show()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: View, onToggle: () -> Unit = { toggle(view.context) }) {
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop
        var consumed = false
        var downX = 0f
        var downY = 0f

        val tick = object : Runnable {
            override fun run() {
                // اگر نمای دکمه در همین فاصله ساخته‌ی دوباره شده، چرخه تمام می‌شود
                if (!view.isAttachedToWindow) return
                consumed = true
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onToggle()
                if (view.isAttachedToWindow) handler.postDelayed(this, HOLD_MS)
            }
        }

        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(tick)
            }
        })

        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    consumed = false
                    downX = ev.x
                    downY = ev.y
                    handler.removeCallbacks(tick)
                    handler.postDelayed(tick, HOLD_MS)
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.x - downX) > slop * 2 || abs(ev.y - downY) > slop * 2) {
                        handler.removeCallbacks(tick)
                    }
                    false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(tick)
                    if (consumed) {
                        consumed = false
                        v.isPressed = false
                        true // کلیک عادی اجرا نشود
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }
}
