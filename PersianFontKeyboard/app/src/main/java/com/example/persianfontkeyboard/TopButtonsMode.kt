package com.example.persianfontkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.widget.Button
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

/**
 * دکمه‌های بالای صفحهٔ اصلی (پاک کردن، تنظیمات متن، ذخیره PDF، ذخیره عکس) بر اساس «سبک نمایش میانبرها»
 * به‌صورت آیکون، متن یا هر دو نشان داده می‌شوند. پیش‌فرض آیکون است.
 *
 * اگر کاربر ۵ ثانیه انگشتش را روی هر کدام (چه آیکون، چه متن) نگه دارد، همهٔ دکمه‌ها و میانبرها با هم بین
 * آیکون و متن عوض می‌شوند ([StyleHold]). انتخاب کاربر ذخیره می‌شود و تغییر سبک از هر جا (حتی از
 * تنظیمات میانبرها) خودکار روی این دکمه‌ها هم اعمال می‌شود.
 */
class TopButtonsMode(private val context: Context) {

    private class Entry(
        val button: Button,
        val iconRes: Int,
        val label: String,
        val originalText: CharSequence
    )

    private val entries = ArrayList<Entry>()
    private val density = context.resources.displayMetrics.density

    // اندروید شنونده را ضعیف نگه می‌دارد؛ این فیلد آن را زنده نگه می‌دارد
    private val styleListener: SharedPreferences.OnSharedPreferenceChangeListener =
        ShortcutsManager.addStyleListener(context) { applyAll() }

    companion object {
        val HOLD_MS: Long get() = StyleHold.HOLD_MS
    }

    fun register(button: Button, iconRes: Int, label: String) {
        val entry = Entry(button, iconRes, label, button.text)
        entries += entry
        StyleHold.attach(button)
    }

    /** سبک ذخیره‌شده را روی همهٔ دکمه‌ها اعمال می‌کند. */
    fun applyAll() {
        val style = ShortcutsManager.displayStyle(context)
        for (e in entries) apply(e, style)
    }

    /** برداشتن شنونده (هنگام بسته‌شدن صفحه). */
    fun release() {
        ShortcutsManager.removeStyleListener(context, styleListener)
    }

    private fun apply(e: Entry, style: Int) {
        val b = e.button
        val showIcon = style != ShortcutsManager.STYLE_TEXT
        val showText = style != ShortcutsManager.STYLE_ICON
        val color = ThemeManager.themeColor(context, R.attr.appToolbarText)
        val size = (18 * density).toInt()
        val gap = (4 * density).toInt()

        b.text = if (showText) e.originalText else ""
        b.contentDescription = if (showText) null else e.label

        if (showIcon) {
            val drawable = ContextCompat.getDrawable(context, e.iconRes)?.mutate()
            if (b is MaterialButton) {
                b.icon = drawable
                b.iconSize = size
                b.iconPadding = if (showText) gap else 0
                b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                b.iconTint = ColorStateList.valueOf(color)
            } else {
                drawable?.setBounds(0, 0, size, size)
                drawable?.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                b.compoundDrawablePadding = if (showText) gap else 0
                b.setCompoundDrawablesRelative(drawable, null, null, null)
            }
        } else {
            if (b is MaterialButton) {
                b.icon = null
            } else {
                b.setCompoundDrawablesRelative(null, null, null, null)
            }
        }
    }
}
