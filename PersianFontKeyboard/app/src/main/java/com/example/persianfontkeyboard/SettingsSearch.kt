package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView

/** جستجو در گزینه‌های «تنظیمات نوشته، میان‌برها و کیبورد»، با کلیدواژه‌های هم‌معنا. */
object SettingsSearch {
    private val KEYWORDS = listOf(
        "فونت اندازه سایه دورخط font size", "رنگ color", "رنگ عکس تصویر palette",
        "میانبر دکمه shortcut", "کیبورد صفحه کلید اندازه keyboard", "دسترسی نابینا کم‌بینا درشت کنتراست accessibility",
        "پشتیبان بازیابی بازنشانی پیش‌فرض ذخیره backup restore reset"
    )

    private fun norm(s: String) = SpeakingVoice.normalize(s).lowercase().replace(" ", "")

    fun show(act: Activity, titles: List<String>, open: (Int) -> Unit) {
        val box = EditText(act).apply { hint = AppLang.t("چه چیزی را می‌خواهید تغییر دهید؟", "What do you want to change?") }
        val list = ListView(act)
        var shown = titles.indices.toList()
        fun filter(q: String) {
            val n = norm(q)
            shown = titles.indices.filter { n in norm(titles[it] + " " + KEYWORDS.getOrElse(it) { "" }) }
            list.adapter = ArrayAdapter(act, android.R.layout.simple_list_item_1, shown.map { titles[it] })
        }
        filter("")
        val dialog = AlertDialog.Builder(act)
            .setTitle(AppLang.t("جستجو در تنظیمات", "Search settings"))
            .setView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(box)
                addView(list)
            })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        list.setOnItemClickListener { _, _, i, _ -> dialog.dismiss(); open(shown[i]) }
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
        })
        dialog.showPersian()
    }
}
