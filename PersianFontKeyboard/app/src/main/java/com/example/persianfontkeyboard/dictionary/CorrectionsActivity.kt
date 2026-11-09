package com.example.persianfontkeyboard.dictionary

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** «پیشنهادهای اصلاح واژه» (ادمین): تفاوت هر پیشنهاد را ببینید و اعمال، ویرایش یا رد کنید. */
class CorrectionsActivity : AdminListActivity() {

    override fun screenTitle(): String = "پیشنهادهای اصلاح واژه"

    override suspend fun load() {
        val items = Corrections.pending()
        status.text = if (items.isEmpty()) "پیشنهاد اصلاحِ در انتظاری نیست." else "${items.size} پیشنهاد در انتظار"
        for (c in items) list.addView(cardFor(c), lp(8))
    }

    private fun short(s: String, n: Int = 90): String {
        val t = s.replace('\n', ' ').trim()
        return if (t.length > n) t.take(n) + "…" else if (t.isEmpty()) "(خالی)" else t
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
        card.addView(label("از ${c.proposerName}  ·  ${if (c.createdAt > 0) Corrections.formatTime(c.createdAt) else ""}", 11.5f, secondary = true), lp(2))
        if (c.reason.isNotBlank()) card.addView(label("توضیح: ${c.reason}", 12.5f), lp(4))
        for ((name, old, new) in Corrections.diff(c.original, c.proposed)) {
            card.addView(label("$name:", 12f, bold = true), lp(6))
            card.addView(label("قبل: ${short(old)}", 12f, secondary = true), lp(1))
            card.addView(label("بعد: ${short(new)}", 12.5f), lp(1))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("اعمال") { approve(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button("ویرایش و اعمال", filled = false) { editThenApprove(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button("رد", filled = false) { askReject(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(row, lp(8))
        return card
    }

    private fun approve(c: Correction) {
        lifecycleScope.launch {
            runSafely { Corrections.approve(c) }
                .onSuccess { toast("اصلاح اعمال شد؛ نسخهٔ قبلی در تاریخچه ماند."); reloadNow() }
                .onFailure { toast(it.message ?: friendlyError(it)) }
        }
    }

    private fun editThenApprove(c: Correction) {
        WordEditDialog.show(this, c.proposed, "ویرایش پیشنهاد پیش از اعمال", null) { edited, _ ->
            approve(c.copy(proposed = edited))
        }
    }

    private fun askReject(c: Correction) {
        val box = EditText(this).apply { hint = "دلیل رد (اختیاری)" }
        AlertDialog.Builder(this)
            .setTitle("رد پیشنهاد")
            .setView(box)
            .setPositiveButton("رد کن") { _, _ ->
                lifecycleScope.launch {
                    runSafely { Corrections.reject(c, box.text.toString().trim()) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(it.message ?: friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
