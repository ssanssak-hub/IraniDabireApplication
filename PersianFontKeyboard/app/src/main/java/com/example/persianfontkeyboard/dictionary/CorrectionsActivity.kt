package com.example.persianfontkeyboard.dictionary

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** «پیشنهادهای اصلاح واژه» (ادمین): تفاوت هر پیشنهاد را ببینید و اعمال، ویرایش یا رد کنید. */
class CorrectionsActivity : AdminListActivity() {

    override fun screenTitle(): String = AppLang.t("پیشنهادهای اصلاح واژه", "Word correction suggestions")

    override suspend fun load() {
        val items = Corrections.pending()
        status.text = if (items.isEmpty()) AppLang.t("پیشنهاد اصلاحِ در انتظاری نیست.", "There is no pending correction suggestion.") else AppLang.t("${items.size} پیشنهاد در انتظار", "${items.size} pending suggestions")
        for (c in items) list.addView(cardFor(c), lp(8))
    }

    private fun short(s: String, n: Int = 90): String {
        val t = s.replace('\n', ' ').trim()
        return if (t.length > n) t.take(n) + "…" else if (t.isEmpty()) AppLang.t("(خالی)", "(empty)") else t
    }

    private fun cardFor(c: Correction): LinearLayout {
        val card = card()
        card.addView(TextView(this).apply {
            text = c.original.term
            typeface = glyphTypeface
            textSize = 24f
            setTextColor(textColor())
            textDirection = if (WordFormat.isRtl(c.original)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        })
        card.addView(label(AppLang.t("از ${c.proposerName}  ·  ${if (c.createdAt > 0) Corrections.formatTime(c.createdAt) else ""}", "From ${c.proposerName}  ·  ${if (c.createdAt > 0) Corrections.formatTime(c.createdAt) else ""}"), 11.5f, secondary = true), lp(2))
        if (c.reason.isNotBlank()) card.addView(label(AppLang.t("توضیح: ${c.reason}", "Explanation: ${c.reason}"), 12.5f), lp(4))
        for ((name, old, new) in Corrections.diff(c.original, c.proposed)) {
            card.addView(label("$name:", 12f, bold = true), lp(6))
            card.addView(label(AppLang.t("قبل: ${short(old)}", "Before: ${short(old)}"), 12f, secondary = true), lp(1))
            card.addView(label(AppLang.t("بعد: ${short(new)}", "After: ${short(new)}"), 12.5f), lp(1))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("اعمال", "Apply")) { approve(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("ویرایش و اعمال", "Edit and apply"), filled = false) { editThenApprove(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("رد", "Reject"), filled = false) { askReject(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(row, lp(8))
        return card
    }

    private fun approve(c: Correction) {
        lifecycleScope.launch {
            runSafely { Corrections.approve(c) }
                .onSuccess { toast(AppLang.t("اصلاح اعمال شد؛ نسخهٔ قبلی در تاریخچه ماند.", "The correction was applied; the previous version stays in history.")); reloadNow() }
                .onFailure { toast(it.message ?: friendlyError(it)) }
        }
    }

    private fun editThenApprove(c: Correction) {
        WordEditDialog.show(this, c.proposed, AppLang.t("ویرایش پیشنهاد پیش از اعمال", "Edit the suggestion before applying"), null) { edited, _ ->
            approve(c.copy(proposed = edited))
        }
    }

    private fun askReject(c: Correction) {
        val box = EditText(this).apply { hint = AppLang.t("دلیل رد (اختیاری)", "Rejection reason (optional)") }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رد پیشنهاد", "Reject suggestion"))
            .setView(box)
            .setPositiveButton(AppLang.t("رد کن", "Reject")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { Corrections.reject(c, box.text.toString().trim()) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(it.message ?: friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
