package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.widget.LinearLayout

/** «پیام‌های من به ادمین»: پیام‌های ارسال‌شده، پاسخ ادمین، و حذف تکی / چندتایی / همه. */
class MyAdminMessagesActivity : AdminListActivityBase() {

    override fun screenTitle(): String = "پیام‌های من به ادمین"

    override suspend fun load() {
        if (!AuthRepository.isSignedIn()) {
            status.text = "برای دیدن پیام‌ها وارد حساب شوید."
            list.addView(button("ورود / ثبت‌نام") {
                startActivity(Intent(this, AuthActivity::class.java))
            }, lp(10))
            return
        }
        val items = AdminMessages.mine()
        status.text = if (items.isEmpty()) "هنوز پیامی برای ادمین نفرستاده‌اید." else "${items.size} پیام"
        if (items.isNotEmpty()) {
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction("حذف انتخاب‌شده‌ها") { ids ->
                            confirmThen("حذف ${ids.size} پیام", "پیام‌های انتخاب‌شده (و پاسخ‌هایشان) حذف می‌شوند.") {
                                runBulk("${ids.size} پیام حذف شد") { AdminMessages.delete(ids) }
                            }
                        },
                        BulkAction("حذف همهٔ پیام‌هایم", all = true) {
                            confirmThen("حذف همهٔ پیام‌ها", "همهٔ پیام‌هایی که به ادمین فرستاده‌اید حذف می‌شود. مطمئن هستید؟") {
                                runBulk("همهٔ پیام‌ها حذف شد") { AdminMessages.deleteAllMine() }
                            }
                        }
                    )
                ),
                lp()
            )
        }
        for (m in items) {
            val c = card()
            c.addView(selectBox(m.id))
            c.addView(label(fmtDate(m.createdAt), 11f, secondary = true))
            c.addView(label(m.text, 13.5f), lp(4))
            if (m.reply.isNotBlank()) {
                c.addView(label("↩ پاسخ ادمین: ${m.reply}", 12.5f, bold = true), lp(6))
                if (m.repliedAt > 0) c.addView(label(fmtDate(m.repliedAt), 10.5f, secondary = true), lp(2))
            } else {
                c.addView(label("⏳ هنوز پاسخی نیامده است.", 12f, secondary = true), lp(6))
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button("حذف", filled = false) {
                    confirmThen("حذف پیام", "این پیام حذف شود؟") {
                        runBulk("پیام حذف شد") { AdminMessages.delete(listOf(m.id)) }
                    }
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }
}
