package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** محبوب‌ها، پیش‌نمایش بزرگ و بازگشت به نسخهٔ اصلی برای پنجرهٔ انتخاب فونت. */
object FontExtras {
    private const val PREFS = "font_extras"
    private const val FAVORITES = "favorites"
    private const val SAMPLE = "sample"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun favorites(c: Context): Set<String> = prefs(c).getStringSet(FAVORITES, emptySet()).orEmpty().toSet()

    private fun toggle(c: Context, file: String) {
        val set = favorites(c)
        prefs(c).edit().putStringSet(FAVORITES, if (file in set) set - file else set + file).apply()
    }

    fun showActions(act: Activity, file: String, onChanged: () -> Unit) {
        val fav = file in favorites(act)
        val canRevert = FontManager.hasUpdatedBundledVersion(act, file)
        val items = mutableListOf(
            if (fav) AppLang.t("حذف از محبوب‌ها", "Remove from favorites") else AppLang.t("★ افزودن به محبوب‌ها", "★ Add to favorites"),
            AppLang.t("پیش‌نمایش بزرگ با متن دلخواه", "Large preview with your own text")
        )
        if (canRevert) items.add(AppLang.t("بازگشت به نسخهٔ داخل برنامه", "Go back to the bundled version"))
        AlertDialog.Builder(act)
            .setTitle(FontManager.displayName(file))
            .setItems(items.toTypedArray()) { _, i ->
                when (i) {
                    0 -> { toggle(act, file); onChanged() }
                    1 -> preview(act, file)
                    2 -> if (FontManager.revertToBundledVersion(act, file)) {
                        Toast.makeText(act, AppLang.t("نسخهٔ اصلی برگشت", "Bundled version restored"), Toast.LENGTH_SHORT).show()
                        onChanged()
                    }
                }
            }.showPersian()
    }

    private fun preview(act: Activity, file: String) {
        val saved = prefs(act).getString(SAMPLE, null)
            ?: "گچ‌پژ، ثذظض ۰۱۲۳۴۵۶۷۸۹\nThe quick brown fox 123"
        val pad = (16 * act.resources.displayMetrics.density).toInt()
        val big = TextView(act).apply {
            typeface = FontManager.createTypeface(act, file)
            textSize = 30f
            text = saved
        }
        val input = EditText(act).apply { setText(saved) }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                big.text = s?.toString().orEmpty()
                prefs(act).edit().putString(SAMPLE, big.text.toString()).apply()
            }
        })
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
            addView(input)
            addView(big)
        }
        AlertDialog.Builder(act)
            .setTitle(FontManager.displayName(file))
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }
}
