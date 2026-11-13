package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** پنل ساده‌ٔ ادمین: واژه‌های در انتظار را تأیید یا رد می‌کند. */
class PendingWordsActivity : BaseDictActivity() {

    private lateinit var list: LinearLayout
    private lateinit var status: TextView

    override fun screenTitle(): String = AppLang.t("واژه‌های در انتظار بررسی", "Words pending review")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        status = label("", 12f, secondary = true, center = true)
        content.addView(status)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(8))
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addBarAction(AppLang.t("تازه‌سازی", "Refresh")) { load() }
        load()
    }

    private fun load() {
        status.text = AppLang.t("در حال دریافت…", "Receiving…")
        lifecycleScope.launch {
            if (!AuthRepository.isAdmin()) {
                status.text = AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only.")
                return@launch
            }
            runSafely { DictionaryRemote.pending() }
                .onSuccess { show(it) }
                .onFailure { status.text = friendlyError(it) }
        }
    }

    private fun show(items: List<RemoteWord>) {
        list.removeAllViews()
        status.text = if (items.isEmpty()) AppLang.t("واژهٔ در انتظاری نیست.", "There is no pending word.") else AppLang.t("${items.size} واژه در انتظار", "${items.size} pending words")
        for (rw in items) {
            val w = rw.word
            val c = card()
            c.addView(TextView(this).apply {
                text = w.term
                typeface = glyphTypeface
                textSize = 26f
                setTextColor(textColor())
                textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            })
            c.addView(label(w.farsi, 15f, bold = true), lp(2))
            val sub = listOf(w.phonetic, w.english, LanguageCatalog.displayName(w.language), w.script)
                .filter { it.isNotBlank() }.joinToString("  ·  ")
            c.addView(label(sub, 11.5f, secondary = true), lp(2))
            if (w.notes.isNotBlank()) c.addView(label(w.notes, 12f), lp(4))
            if (w.etymology.isNotBlank()) c.addView(label(AppLang.t("ریشه: ${w.etymology}", "Root: ${w.etymology}"), 12f, secondary = true), lp(2))
            val custom = w.customValues()
            if (custom.isNotEmpty()) {
                c.addView(label(custom.entries.joinToString("  ·  ") { "${it.key}: ${it.value}" }, 11.5f, secondary = true), lp(2))
            }
            c.addView(
                label(
                    if (rw.target.isBlank()) AppLang.t("مقصد: استخر مشترک", "Target: shared pool") else AppLang.t("مقصد: دیکشنری عمومی ${rw.target.take(8)}…", "Target: public dictionary ${rw.target.take(8)}…"),
                    11f, secondary = true
                ),
                lp(2)
            )
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("تأیید", "Approve")) { setStatus(rw, "approved", "") }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("ویرایش", "Edit"), filled = false) { editWord(rw) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("رد", "Reject"), filled = false) { askReason(rw) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    /** ویرایش پیش از تأیید؛ «ذخیره و تأیید» هر دو را با هم انجام می‌دهد. */
    private fun editWord(rw: RemoteWord) {
        WordEditDialog.show(this, rw.word, AppLang.t("ویرایش پیش از تأیید", "Edit before approval"), AppLang.t("ذخیره و تأیید", "Save and approve")) { edited, approve ->
            lifecycleScope.launch {
                runSafely {
                    DictionaryRemote.updateWord(rw.docId, edited)
                    if (approve) DictionaryRemote.setStatus(rw.docId, "approved", "", rw.contributorId)
                }.onSuccess {
                    toast(if (approve) AppLang.t("ویرایش و تأیید شد", "Edited and approved") else AppLang.t("ویرایش ذخیره شد", "Edit saved"))
                    load()
                }.onFailure { toast(friendlyError(it)) }
            }
        }
    }

    private fun askReason(rw: RemoteWord) {
        val box = EditText(this).apply { hint = AppLang.t("دلیل رد (اختیاری)", "Rejection reason (optional)") }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رد واژه", "Reject word"))
            .setView(box)
            .setPositiveButton(AppLang.t("رد کن", "Reject")) { _, _ -> setStatus(rw, "rejected", box.text.toString().trim()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun setStatus(rw: RemoteWord, status: String, reason: String) {
        lifecycleScope.launch {
            runSafely { DictionaryRemote.setStatus(rw.docId, status, reason, rw.contributorId) }
                .onSuccess { load() }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}
