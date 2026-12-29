package com.example.persianfontkeyboard.dictionary

import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** پیام‌های کاربران به ادمین + پاسخ. */
class AdminMessagesActivity : AdminListActivity() {

    override fun screenTitle(): String = AppLang.t("پیام‌های کاربران", "User messages")

    private var query = ""
    private var openOnly = false

    override suspend fun load() {
        val items = AdminMessages.all().filter { m ->
            (!openOnly || m.status == AdminMessages.OPEN) &&
                (query.isBlank() || listOf(m.fromName, m.fromEmail, m.category, m.text).any { it.contains(query, ignoreCase = true) })
        }
        list.addView(button(if (query.isBlank()) AppLang.t("🔍 جستجو (نام، دسته، متن)", "🔍 Search (name, type, text)") else "🔍 $query  ✕", filled = false) {
            if (query.isNotBlank()) { query = ""; reloadNow() } else askSearch()
        }, lp())
        list.addView(button(if (openOnly) AppLang.t("نمایش همه", "Show all") else AppLang.t("فقط بی‌پاسخ‌ها", "Unanswered only"), filled = false) {
            openOnly = !openOnly
            reloadNow()
        }, lp(4))
        val open = items.count { it.status == AdminMessages.OPEN }
        status.text = if (items.isEmpty()) AppLang.t("پیامی نیست.", "There is no message.") else AppLang.t("${items.size} پیام  ·  $open بدون پاسخ", "${items.size} messages  ·  $open unanswered")
        if (items.isNotEmpty()) {
            val total = runSafely { AdminMessages.totalCount() }.getOrNull() ?: items.size.toLong()
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction(AppLang.t("حذف انتخاب‌شده‌ها", "Delete selected")) { ids ->
                            confirmThen(AppLang.t("حذف ${ids.size} پیام", "Delete ${ids.size} messages"), AppLang.t("پیام‌های انتخاب‌شده برای همیشه حذف می‌شوند.", "The selected messages are deleted permanently.")) {
                                runBulk(AppLang.t("${ids.size} پیام حذف شد", "${ids.size} messages deleted")) { AdminMessages.delete(ids) }
                            }
                        },
                        BulkAction(AppLang.t("حذف همهٔ پیام‌ها", "Delete all messages"), all = true) {
                            confirmThen(
                                AppLang.t("حذف همهٔ پیام‌ها", "Delete all messages"),
                                AppLang.t("همهٔ $total پیام کاربران (نه فقط موارد نمایش‌داده‌شده) برای همیشه حذف می‌شوند. مطمئن هستید؟", "All $total user messages (not only the displayed ones) are deleted permanently. Are you sure?")
                            ) {
                                runBulk(AppLang.t("همهٔ پیام‌ها حذف شد", "All messages deleted")) { AdminMessages.deleteAll() }
                            }
                        }
                    )
                ),
                lp()
            )
        }
        for (m in items) {
            val answered = m.status == AdminMessages.REPLIED
            val meta = listOf(m.category, m.device).filter { it.isNotBlank() }.joinToString("  ·  ")
            val c = card()
            c.addView(selectBox(m.id))
            c.addView(label(m.fromName, 14.5f, bold = true))
            c.addView(
                label(listOf(m.fromEmail, fmtDate(m.createdAt)).filter { it.isNotBlank() }.joinToString("  ·  "), 11f, secondary = true),
                lp(2)
            )
            c.addView(label(if (answered) AppLang.t("✅ پاسخ داده شد", "✅ Answered") else AppLang.t("🟢 بدون پاسخ", "🟢 Unanswered"), 12f, bold = true), lp(4))
            if (meta.isNotBlank()) c.addView(label(meta, 11f, secondary = true), lp(2))
            c.addView(label(m.text, 13.5f), lp(4))
            if (m.reply.isNotBlank()) {
                c.addView(label(AppLang.t("↩ پاسخ شما: ${m.reply}", "↩ Your reply: ${m.reply}"), 12.5f, secondary = true), lp(6))
                if (m.repliedAt > 0) c.addView(label(fmtDate(m.repliedAt), 10.5f, secondary = true), lp(2))
            }
            for ((fromAdmin, t) in m.thread) c.addView(label((if (fromAdmin) "↩ " else "👤 ") + t, 13f, secondary = fromAdmin), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(if (answered) AppLang.t("پیام دیگر", "Reply again") else AppLang.t("پاسخ", "Reply"), filled = !answered) { askReply(m) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button(AppLang.t("حذف", "Delete"), filled = false) {
                    confirmThen(AppLang.t("حذف پیام", "Delete message"), AppLang.t("این پیام برای همیشه حذف شود؟", "Delete this message permanently?")) {
                        runBulk(AppLang.t("پیام حذف شد", "Message deleted")) { AdminMessages.delete(listOf(m.id)) }
                    }
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    private fun askSearch() {
        val box = input(AppLang.t("عبارت جستجو", "Search text"))
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton("OK") { _, _ -> query = box.text.toString().trim(); reloadNow() }
            .showStyled()
    }

    private fun askReply(m: AdminMessage) {
        val box = input(AppLang.t("پاسخ به ${m.fromName}", "Reply to ${m.fromName}"), 3)
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(box)
        }
        for (canned in listOf(
            AppLang.t("سپاس از پیام شما؛ بررسی می‌کنیم.", "Thanks for your message; we'll look into it."),
            AppLang.t("لطفاً برنامه را به آخرین نسخه به‌روزرسانی کنید.", "Please update the app to the latest version."),
            AppLang.t("لطفاً مراحل بروز مشکل را دقیق‌تر بنویسید.", "Please describe the steps that cause the problem.")
        )) inner.addView(button(canned, filled = false) { box.setText(canned) }, lp(4))
        inner.addView(button(AppLang.t("✨ پیش‌نویس با هوش مصنوعی", "✨ AI draft")) {
            toast(AppLang.t("در حال نوشتن…", "Writing…"))
            lifecycleScope.launch {
                val talk = (listOf(m.text, m.reply) + m.thread.map { (if (it.first) "admin: " else "user: ") + it.second }).joinToString("\n")
                runSafely { ServerApi.call("tools", org.json.JSONObject().put("text", talk)).getString("draft") }
                    .onSuccess { box.setText(it) }
                    .onFailure { toast(friendlyError(it)) }
            }
        }, lp(8))
        val wrap = android.widget.ScrollView(this).apply { addView(inner) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاسخ به پیام", "Reply to the message"))
            .setMessage(m.text)
            .setView(wrap)
            .setPositiveButton(AppLang.t("ارسال پاسخ", "Send reply")) { _, _ ->
                val t = box.text.toString().trim()
                if (t.isEmpty()) {
                    toast(AppLang.t("متن پاسخ خالی است.", "The reply text is empty."))
                } else {
                    lifecycleScope.launch {
                        runSafely { AdminMessages.reply(m.id, t) }
                            .onSuccess { toast(AppLang.t("پاسخ ثبت شد", "Reply recorded")); reloadNow() }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
