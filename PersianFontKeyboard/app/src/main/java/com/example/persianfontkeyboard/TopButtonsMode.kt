package com.example.persianfontkeyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import kotlin.math.abs

/**
 * دکمه‌های بالای صفحهٔ اصلی (پاک کردن، تنظیمات متن، ذخیره PDF، ذخیره عکس) هم «آیکون» می‌شوند هم «متن».
 *
 * پیش‌فرض آیکون است. اگر کاربر ۳ ثانیه انگشتش را روی هر کدام نگه دارد، همهٔ آن‌ها با هم بین آیکون و متن
 * عوض می‌شوند؛ و تا وقتی انگشت روی دکمه است، هر ۳ ثانیه یک‌بار دوباره عوض می‌شوند. وقتی عوض‌شدن اتفاق
 * افتاد، رها کردن انگشت کلیکِ عادیِ دکمه را اجرا نمی‌کند. انتخاب کاربر ذخیره می‌شود.
 */
class TopButtonsMode(private val context: Context) {

    private class Entry(
        val button: Button,
        val iconRes: Int,
        val label: String,
        val originalText: CharSequence
    )

    private val entries = ArrayList<Entry>()
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    companion object {
        const val HOLD_MS = 3000L
    }

    fun register(button: Button, iconRes: Int, label: String) {
        val entry = Entry(button, iconRes, label, button.text)
        entries += entry
        attachHold(entry)
    }

    /** وضعیت ذخیره‌شده را روی همهٔ دکمه‌ها اعمال می‌کند. */
    fun applyAll() {
        val icons = ShortcutsManager.topButtonsAsIcons(context)
        for (e in entries) apply(e, icons)
    }

    private fun toggle() {
        val icons = !ShortcutsManager.topButtonsAsIcons(context)
        ShortcutsManager.setTopButtonsAsIcons(context, icons)
        applyAll()
        Toast.makeText(
            context,
            if (icons) "دکمه‌ها به حالت آیکون درآمدند" else "دکمه‌ها به حالت متن درآمدند",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun apply(e: Entry, icons: Boolean) {
        val b = e.button
        if (icons) {
            val color = ThemeManager.themeColor(context, R.attr.appToolbarText)
            val drawable = ContextCompat.getDrawable(context, e.iconRes)?.mutate()
            val size = (18 * density).toInt()
            b.text = ""
            b.contentDescription = e.label
            if (b is MaterialButton) {
                b.icon = drawable
                b.iconSize = size
                b.iconPadding = 0
                b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                b.iconTint = ColorStateList.valueOf(color)
            } else {
                drawable?.setBounds(0, 0, size, size)
                drawable?.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                b.setCompoundDrawablesRelative(drawable, null, null, null)
            }
        } else {
            b.text = e.originalText
            b.contentDescription = null
            if (b is MaterialButton) {
                b.icon = null
            } else {
                b.setCompoundDrawablesRelative(null, null, null, null)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachHold(e: Entry) {
        val b = e.button
        var consumed = false
        var downX = 0f
        var downY = 0f

        val tick = object : Runnable {
            override fun run() {
                consumed = true
                b.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                toggle()
                // اگر انگشت همچنان روی دکمه است، ۳ ثانیهٔ بعد دوباره عوض می‌شود
                handler.postDelayed(this, HOLD_MS)
            }
        }

        b.setOnTouchListener { v: View, ev: MotionEvent ->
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
                    if (abs(ev.x - downX) > touchSlop * 2 || abs(ev.y - downY) > touchSlop * 2) {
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
