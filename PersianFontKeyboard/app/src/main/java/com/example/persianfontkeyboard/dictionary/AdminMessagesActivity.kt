package com.example.persianfontkeyboard.dictionary

import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** پیام‌های کاربران به ادمین + پاسخ. */
class AdminMessagesActivity : AdminListActivity() {

    override fun screenTitle(): String = "پیام‌های کاربران"

    override suspend fun load() {
        val items = AdminMessages.all()
        val open = items.count { it.status == AdminMessages.OPEN }
        status.text = if (items.isEmpty()) "پیامی نیست." else "${items.size} پیام  ·  $open بدون پاسخ"
        if (items.isNotEmpty()) {
            val total = runSafely { AdminMessages.totalCount() }.getOrNull() ?: items.size.toLong()
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction("حذف انتخاب‌شده‌ها") { ids ->
                            confirmThen("حذف ${ids.size} پیام", "پیام‌های انتخاب‌شده برای همیشه حذف می‌شوند.") {
                                runBulk("${ids.size} پیام حذف شد") { AdminMessages.delete(ids) }
                            }
                        },
                        BulkAction("حذف همهٔ پیام‌ها", all = true) {
                            confirmThen(
                                "حذف همهٔ پیام‌ها",
                                "همهٔ $total پیام کاربران (نه فقط موارد نمایش‌داده‌شده) برای همیشه حذف می‌شوند. مطمئن هستید؟"
                            ) {
                                runBulk("همهٔ پیام‌ها حذف شد") { AdminMessages.deleteAll() }
                            }
                        }
                    )
                ),
                lp()
            )
        }
        for (m in items) {
            val answered = m.status == AdminMessages.REPLIED
            val c = card()
            c.addView(selectBox(m.id))
            c.addView(label(m.fromName, 14.5f, bold = true))
            c.addView(
                label(listOf(m.fromEmail, fmtDate(m.createdAt)).filter { it.isNotBlank() }.joinToString("  ·  "), 11f, secondary = true),
                lp(2)
            )
            c.addView(label(if (answered) "✅ پاسخ داده شد" else "🟢 بدون پاسخ", 12f, bold = true), lp(4))
            c.addView(label(m.text, 13.5f), lp(4))
            if (answered && m.reply.isNotBlank()) {
                c.addView(label("↩ پاسخ شما: ${m.reply}", 12.5f, secondary = true), lp(6))
                if (m.repliedAt > 0) c.addView(label(fmtDate(m.repliedAt), 10.5f, secondary = true), lp(2))
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(if (answered) "ویرایش پاسخ" else "پاسخ", filled = !answered) { askReply(m) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button("حذف", filled = false) {
                    confirmThen("حذف پیام", "این پیام برای همیشه حذف شود؟") {
                        runBulk("پیام حذف شد") { AdminMessages.delete(listOf(m.id)) }
                    }
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    private fun askReply(m: AdminMessage) {
        val box = input("پاسخ به ${m.fromName}", 3)
        if (m.reply.isNotBlank()) box.setText(m.reply)
        val wrap = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(box)
        }
        AlertDialog.Builder(this)
            .setTitle("پاسخ به پیام")
            .setMessage(m.text)
            .setView(wrap)
            .setPositiveButton("ارسال پاسخ") { _, _ ->
                val t = box.text.toString().trim()
                if (t.isEmpty()) {
                    toast("متن پاسخ خالی است.")
                } else {
                    lifecycleScope.launch {
                        runSafely { AdminMessages.reply(m.id, t) }
                            .onSuccess { toast("پاسخ ثبت شد"); reloadNow() }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
