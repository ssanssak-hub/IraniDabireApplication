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

/** پنل ساده‌ٔ ادمین: واژه‌های در انتظار را تأیید یا رد می‌کند. */
class PendingWordsActivity : BaseDictActivity() {

    private lateinit var list: LinearLayout
    private lateinit var status: TextView

    override fun screenTitle(): String = "واژه‌های در انتظار بررسی"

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
        addBarAction("تازه‌سازی") { load() }
        load()
    }

    private fun load() {
        status.text = "در حال دریافت…"
        lifecycleScope.launch {
            if (!AuthRepository.isAdmin()) {
                status.text = "این بخش فقط برای ادمین است."
                return@launch
            }
            runSafely { DictionaryRemote.pending() }
                .onSuccess { show(it) }
                .onFailure { status.text = friendlyError(it) }
        }
    }

    private fun show(items: List<RemoteWord>) {
        list.removeAllViews()
        status.text = if (items.isEmpty()) "واژهٔ در انتظاری نیست." else "${items.size} واژه در انتظار"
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
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("تأیید") { setStatus(rw, "approved", "") }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("رد", filled = false) { askReason(rw) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    private fun askReason(rw: RemoteWord) {
        val box = EditText(this).apply { hint = "دلیل رد (اختیاری)" }
        AlertDialog.Builder(this)
            .setTitle("رد واژه")
            .setView(box)
            .setPositiveButton("رد کن") { _, _ -> setStatus(rw, "rejected", box.text.toString().trim()) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun setStatus(rw: RemoteWord, status: String, reason: String) {
        lifecycleScope.launch {
            runSafely { DictionaryRemote.setStatus(rw.docId, status, reason, rw.contributorId) }
                .onSuccess { load() }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}
