package com.example.persianfontkeyboard

import android.content.Intent
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.dictionary.QuickWordsActivity

/**
 * پنجرهٔ تنظیمات «تایپ کشیدنی»: روشن/خاموش، و (وقتی روشن است) منبع واژگان و ذخیره‌سازی سریع.
 */
object GlideSettingsDialog {

    private val SOURCES = listOf(
        Triple(GlideSettings.SRC_DICT, AppLang.t("دیکشنری‌ها", "Dictionaries"), AppLang.t("فقط با واژه‌های دیکشنری‌ها مطابقت داده می‌شود.", "Matched only against dictionary words.")),
        Triple(GlideSettings.SRC_FREE, AppLang.t("حالت آزاد", "Free mode"), AppLang.t("هر حرفی که انگشت رویش کشیده شود نوشته می‌شود؛ بدون تطبیق با واژگان.", "Every letter the finger passes over is written; no matching against words.")),
        Triple(GlideSettings.SRC_QUICK, AppLang.t("حالت سریع", "Fast mode"), AppLang.t("فقط با واژگان سریع ذخیره‌شده مطابقت داده می‌شود.", "Matched only against saved quick words.")),
        Triple(GlideSettings.SRC_ALL, AppLang.t("همه موارد (پیش‌فرض)", "All (default)"), AppLang.t("دیکشنری‌ها، واژگان سریع و حالت آزاد هم‌زمان؛ اگر واژه‌ای پیدا نشد حرف‌های کشیده‌شده نوشته می‌شود.", "Dictionaries, quick words and free mode together; if no word is found, the swiped letters are written."))
    )

    fun show(act: AppCompatActivity, onClose: () -> Unit = {}) {
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            layoutDirection = AppLang.layoutDirection
        }
        val options = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val sw = SwitchCompat(act).apply {
            text = AppLang.t("تایپ کشیدنی (Swipe)", "Swipe typing")
            textSize = 14f
            isChecked = GlideSettings.enabled(act)
        }
        col.addView(sw)
        col.addView(TextView(act).apply {
            text = AppLang.t("با کشیدن انگشت روی حرف‌های کیبورد اپلیکیشن، واژه نوشته می‌شود.", "By swiping a finger over the app keyboard's letters, a word is written.")
            textSize = 11.5f
            setPadding(0, dp(2), 0, dp(6))
        })
        col.addView(options)

        // ── منبع تایپ کشیدنی ──
        options.addView(TextView(act).apply {
            text = AppLang.t("منبع تایپ کشیدنی", "Swipe typing source")
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(2))
        })
        val group = RadioGroup(act)
        val current = GlideSettings.source(act)
        for ((key, title, hint) in SOURCES) {
            val rb = RadioButton(act).apply {
                id = android.view.View.generateViewId()
                text = title
                textSize = 13f
                tag = key
                isChecked = key == current
            }
            group.addView(rb)
            group.addView(TextView(act).apply {
                text = hint
                textSize = 10.5f
                setPadding(dp(32), 0, 0, dp(4))
            })
        }
        group.setOnCheckedChangeListener { g, id ->
            val key = g.findViewById<RadioButton>(id)?.tag as? String ?: return@setOnCheckedChangeListener
            GlideSettings.setSource(act, key)
        }
        options.addView(group)

        // ── ذخیره‌سازی سریع ──
        options.addView(CheckBox(act).apply {
            text = AppLang.t("ذخیره‌سازی سریع واژگان", "Quick word saving")
            textSize = 13f
            isChecked = GlideSettings.quickSave(act)
            setOnCheckedChangeListener { _, v -> GlideSettings.setQuickSave(act, v) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        options.addView(TextView(act).apply {
            text = AppLang.t("هر واژه‌ای که با تایپ کشیدنی نوشته شود، با نوشتار، زبان و خط در «واژگان سریع» فرهنگ واژگان ذخیره می‌شود. ", "Every word written by swipe typing is saved with its writing, language and script in the dictionary's “Quick words”. ") +
                AppLang.t("تا اطلاعات واژه کامل و در «دیکشنری من» ثبت نشود، فقط منبعی برای تایپ کشیدنی است و به هیچ‌جا ارسال نمی‌شود.", "Until the word's information is complete and recorded in “My dictionary”, it is only a source for swipe typing and is sent nowhere.")
            textSize = 10.5f
            setPadding(dp(32), 0, 0, dp(4))
        })
        options.addView(Button(act).apply {
            text = AppLang.t("باز کردن واژگان سریع ذخیره‌شده", "Open saved quick words")
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { act.startActivity(Intent(act, QuickWordsActivity::class.java)) }
        })

        fun refresh() { options.visibility = if (sw.isChecked) android.view.View.VISIBLE else android.view.View.GONE }
        refresh()
        sw.setOnCheckedChangeListener { _, on ->
            GlideSettings.setEnabled(act, on)
            refresh()
            Toast.makeText(
                act,
                if (on) AppLang.t("تایپ کشیدنی روشن شد: انگشت را روی حرف‌های واژه بکشید", "Swipe typing turned on: drag a finger over the word's letters") else AppLang.t("تایپ کشیدنی خاموش شد", "Swipe typing turned off"),
                Toast.LENGTH_SHORT
            ).show()
        }

        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تایپ کشیدنی (Swipe)", "Swipe typing"))
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setOnDismissListener { onClose() }
            .showStyled(MenuTarget.SWIPE_TYPING)
    }
}
