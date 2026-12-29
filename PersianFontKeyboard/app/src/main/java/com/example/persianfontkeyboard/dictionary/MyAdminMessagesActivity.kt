package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.widget.LinearLayout
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.showStyled

/** «پیام‌های من به ادمین»: پیام‌های ارسال‌شده، پاسخ ادمین، و حذف تکی / چندتایی / همه. */
class MyAdminMessagesActivity : AdminListActivityBase() {

    override fun screenTitle(): String = AppLang.t("پیام‌های من به ادمین", "My messages to admin")

    override suspend fun load() {
        if (!AuthRepository.isSignedIn()) {
            status.text = AppLang.t("برای دیدن پیام‌ها وارد حساب شوید.", "To see messages, sign in.")
            list.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
                startActivity(Intent(this, AuthActivity::class.java))
            }, lp(10))
            return
        }
        val items = AdminMessages.mine()
        status.text = if (items.isEmpty()) AppLang.t("هنوز پیامی برای ادمین نفرستاده‌اید.", "You haven't sent any message to the admin yet.") else AppLang.t("${items.size} پیام", "${items.size} messages")
        if (items.isNotEmpty()) {
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction(AppLang.t("حذف انتخاب‌شده‌ها", "Delete selected")) { ids ->
                            confirmThen(AppLang.t("حذف ${ids.size} پیام", "Delete ${ids.size} messages"), AppLang.t("پیام‌های انتخاب‌شده (و پاسخ‌هایشان) حذف می‌شوند.", "The selected messages (and their replies) are deleted.")) {
                                runBulk(AppLang.t("${ids.size} پیام حذف شد", "${ids.size} messages deleted")) { AdminMessages.delete(ids) }
                            }
                        },
                        BulkAction(AppLang.t("حذف همهٔ پیام‌هایم", "Delete all my messages"), all = true) {
                            confirmThen(AppLang.t("حذف همهٔ پیام‌ها", "Delete all messages"), AppLang.t("همهٔ پیام‌هایی که به ادمین فرستاده‌اید حذف می‌شود. مطمئن هستید؟", "All the messages you sent to the admin are deleted. Are you sure?")) {
                                runBulk(AppLang.t("همهٔ پیام‌ها حذف شد", "All messages deleted")) { AdminMessages.deleteAllMine() }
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
                c.addView(label(AppLang.t("↩ پاسخ ادمین: ${m.reply}", "↩ Admin's reply: ${m.reply}"), 12.5f, bold = true), lp(6))
                if (m.repliedAt > 0) c.addView(label(fmtDate(m.repliedAt), 10.5f, secondary = true), lp(2))
            } else if (m.thread.none { it.first }) {
                c.addView(label(AppLang.t("⏳ هنوز پاسخی نیامده است.", "⏳ No reply yet."), 12f, secondary = true), lp(6))
            }
            for ((fromAdmin, t) in m.thread) c.addView(label((if (fromAdmin) "↩ " else "👤 ") + t, 13f, bold = fromAdmin), lp(4))
            c.addView(button(AppLang.t("ادامهٔ گفتگو", "Continue the conversation")) { askMore(m.id) }, lp(6))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(AppLang.t("حذف", "Delete"), filled = false) {
                    confirmThen(AppLang.t("حذف پیام", "Delete message"), AppLang.t("این پیام حذف شود؟", "Delete this message?")) {
                        runBulk(AppLang.t("پیام حذف شد", "Message deleted")) { AdminMessages.delete(listOf(m.id)) }
                    }
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    private fun askMore(id: String) {
        val box = input(AppLang.t("پیام شما", "Your message"), 3)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val t = box.text.toString().trim()
                if (t.isNotEmpty()) runBulk(AppLang.t("پیام ثبت شد", "Message saved")) { AdminMessages.followUp(id, t) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
