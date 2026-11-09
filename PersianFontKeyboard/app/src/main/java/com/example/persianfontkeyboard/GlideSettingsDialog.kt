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
        Triple(GlideSettings.SRC_DICT, "دیکشنری‌ها", "فقط با واژه‌های دیکشنری‌ها مطابقت داده می‌شود."),
        Triple(GlideSettings.SRC_FREE, "حالت آزاد", "هر حرفی که انگشت رویش کشیده شود نوشته می‌شود؛ بدون تطبیق با واژگان."),
        Triple(GlideSettings.SRC_QUICK, "حالت سریع", "فقط با واژگان سریع ذخیره‌شده مطابقت داده می‌شود."),
        Triple(GlideSettings.SRC_ALL, "همه موارد (پیش‌فرض)", "دیکشنری‌ها، واژگان سریع و حالت آزاد هم‌زمان؛ اگر واژه‌ای پیدا نشد حرف‌های کشیده‌شده نوشته می‌شود.")
    )

    fun show(act: AppCompatActivity, onClose: () -> Unit = {}) {
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val options = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val sw = SwitchCompat(act).apply {
            text = "تایپ کشیدنی (Swipe)"
            textSize = 14f
            isChecked = GlideSettings.enabled(act)
        }
        col.addView(sw)
        col.addView(TextView(act).apply {
            text = "با کشیدن انگشت روی حرف‌های کیبورد اپلیکیشن، واژه نوشته می‌شود."
            textSize = 11.5f
            setPadding(0, dp(2), 0, dp(6))
        })
        col.addView(options)

        // ── منبع تایپ کشیدنی ──
        options.addView(TextView(act).apply {
            text = "منبع تایپ کشیدنی"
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
            text = "ذخیره‌سازی سریع واژگان"
            textSize = 13f
            isChecked = GlideSettings.quickSave(act)
            setOnCheckedChangeListener { _, v -> GlideSettings.setQuickSave(act, v) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        options.addView(TextView(act).apply {
            text = "هر واژه‌ای که با تایپ کشیدنی نوشته شود، با نوشتار، زبان و خط در «واژگان سریع» فرهنگ واژگان ذخیره می‌شود. " +
                "تا اطلاعات واژه کامل و در «دیکشنری من» ثبت نشود، فقط منبعی برای تایپ کشیدنی است و به هیچ‌جا ارسال نمی‌شود."
            textSize = 10.5f
            setPadding(dp(32), 0, 0, dp(4))
        })
        options.addView(Button(act).apply {
            text = "باز کردن واژگان سریع ذخیره‌شده"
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
                if (on) "تایپ کشیدنی روشن شد: انگشت را روی حرف‌های واژه بکشید" else "تایپ کشیدنی خاموش شد",
                Toast.LENGTH_SHORT
            ).show()
        }

        AlertDialog.Builder(act)
            .setTitle("تایپ کشیدنی (Swipe)")
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton("بستن", null)
            .setOnDismissListener { onClose() }
            .showStyled(MenuTarget.SWIPE_TYPING)
    }
}
