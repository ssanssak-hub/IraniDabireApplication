package com.example.persianfontkeyboard

import android.app.Activity
import android.graphics.Typeface
import android.view.ViewTreeObserver
import android.widget.EditText
import java.util.WeakHashMap

/**
 * «نمایش متن ویرایشگر اصلی با فونت گوشی».
 *
 * وقتی گزینه روشن است، فونت کادر متن صفحهٔ اصلی همیشه فونت پیش‌فرض گوشی می‌ماند، حتی اگر
 * MainActivity یا TextSettingsApplier فونت برنامه را دوباره روی آن بگذارند.
 * وقتی خاموش است، هیچ کاری نمی‌کند و فونت برنامه مثل همیشه نمایش داده می‌شود.
 * مثل KeyboardSizeHook بدون دست‌زدن به MainActivity وصل می‌شود.
 */
object MainEditorFont {

    @Volatile private var phoneFont = false
    private val listeners = WeakHashMap<Activity, ViewTreeObserver.OnPreDrawListener>()

    fun attach(activity: Activity) {
        phoneFont = KeyboardSizeSettings(activity).phoneFontInEditor
        if (listeners.containsKey(activity)) return
        val l = ViewTreeObserver.OnPreDrawListener {
            if (phoneFont) {
                val et = activity.findViewById<EditText>(R.id.textDisplay)
                val cur = et?.typeface
                if (et != null && cur != null && cur !== Typeface.defaultFromStyle(cur.style)) {
                    et.typeface = Typeface.defaultFromStyle(cur.style)
                    return@OnPreDrawListener false
                }
            }
            true
        }
        activity.window.decorView.viewTreeObserver.addOnPreDrawListener(l)
        listeners[activity] = l
    }

    fun detach(activity: Activity) {
        val l = listeners.remove(activity) ?: return
        val vto = activity.window.decorView.viewTreeObserver
        if (vto.isAlive) vto.removeOnPreDrawListener(l)
    }

    /** بعد از عوض‌شدن گزینه صدا زده می‌شود. خاموش‌شدن، فونت برنامه را برمی‌گرداند. */
    fun refresh(activity: Activity) {
        phoneFont = KeyboardSizeSettings(activity).phoneFontInEditor
        val et = activity.findViewById<EditText>(R.id.textDisplay) ?: return
        if (phoneFont) {
            et.invalidate()
            return
        }
        try {
            val file = FontManager.getSelectedFontFile(activity) ?: return
            et.typeface = FontManager.createTypeface(activity, file)
            TextSettingsApplier.apply(et, TextSettings.load(activity))
        } catch (_: Throwable) {
        }
    }
}
