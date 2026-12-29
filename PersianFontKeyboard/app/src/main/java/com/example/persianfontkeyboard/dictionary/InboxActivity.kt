package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/** «صندوق ورودی»: پاسخ به نظرها، نتیجهٔ بررسی واژه‌ها و پیام‌های ادمین. */
class InboxActivity : AdminListActivityBase() {

    override fun screenTitle(): String = AppLang.t("صندوق ورودی", "Inbox")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("علامت همه خوانده‌شده", "Mark all as read")) {
            val uid = AuthRepository.currentUser()?.uid
            if (uid == null) {
                toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
            } else {
                lifecycleScope.launch {
                    runSafely { NotificationRepository.markAllRead(uid) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
        }
    }

    override suspend fun load() {
        if (!AuthRepository.isSignedIn()) {
            status.text = AppLang.t("برای دیدن صندوق ورودی وارد حساب شوید.", "To see the inbox, sign in.")
            list.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
                startActivity(Intent(this, AuthActivity::class.java))
            }, lp(10))
            return
        }
        val uid = AuthRepository.currentUser()!!.uid
        val items = NotificationRepository.list(uid)
        val unread = items.count { !it.read }
        status.text = if (items.isEmpty()) AppLang.t("پیامی ندارید.", "You have no messages.") else AppLang.t("${items.size} پیام  ·  $unread نخوانده", "${items.size} messages  ·  $unread unread")
        if (items.isNotEmpty()) {
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction(AppLang.t("حذف انتخاب‌شده‌ها", "Delete selected")) { ids ->
                            confirmThen(AppLang.t("حذف ${ids.size} پیام", "Delete ${ids.size} messages"), AppLang.t("پیام‌های انتخاب‌شده از صندوق ورودی حذف می‌شوند.", "The selected messages are deleted from the inbox.")) {
                                runBulk(AppLang.t("${ids.size} پیام حذف شد", "${ids.size} messages deleted")) { NotificationRepository.deleteMany(uid, ids) }
                            }
                        },
                        BulkAction(AppLang.t("حذف همهٔ پیام‌ها", "Delete all messages"), all = true) {
                            confirmThen(AppLang.t("حذف همهٔ پیام‌ها", "Delete all messages"), AppLang.t("همهٔ پیام‌های صندوق ورودی شما حذف می‌شود. مطمئن هستید؟", "All the messages in your inbox will be deleted. Are you sure?")) {
                                runBulk(AppLang.t("صندوق ورودی خالی شد", "The inbox is now empty")) { NotificationRepository.deleteAll(uid) }
                            }
                        }
                    )
                ),
                lp()
            )
        }
        for (n in items) {
            val c = card()
            c.addView(selectBox(n.id))
            c.addView(label((if (n.read) "" else "● ") + n.title, 14.5f, bold = !n.read))
            if (n.body.isNotBlank()) c.addView(label(n.body, 13f), lp(3))
            val meta = listOf(n.fromName, fmtDate(n.createdAt)).filter { it.isNotBlank() }.joinToString("  ·  ")
            if (meta.isNotBlank()) c.addView(label(meta, 11f, secondary = true), lp(3))

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val canOpen = n.relatedId.isNotBlank() &&
                (n.type == NotificationRepository.TYPE_REPLY ||
                    n.type == NotificationRepository.TYPE_COMMENT ||
                    n.type == NotificationRepository.TYPE_WORD_REVIEW ||
                    n.type == NotificationRepository.TYPE_CHAT_REPLY ||
                    n.type == NotificationRepository.TYPE_CHAT_MENTION)
            if (canOpen) {
                row.addView(button(if (n.type.startsWith("chat_")) AppLang.t("باز کردن تالار", "Open the forum") else AppLang.t("مشاهدهٔ واژه", "View the word")) { openWord(uid, n) }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (n.type == NotificationRepository.TYPE_ADMIN_REPLY) {
                row.addView(button(AppLang.t("دیدن گفتگو", "View conversation")) {
                    lifecycleScope.launch { runSafely { NotificationRepository.markRead(uid, n.id) } }
                    startActivity(Intent(this, MyAdminMessagesActivity::class.java))
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (!n.read) {
                row.addView(button(AppLang.t("علامت خوانده‌شده", "Mark as read"), filled = false) {
                    lifecycleScope.launch {
                        runSafely { NotificationRepository.markRead(uid, n.id) }
                            .onSuccess { reloadNow() }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            row.addView(button(AppLang.t("حذف", "Delete"), filled = false) {
                lifecycleScope.launch {
                    runSafely { NotificationRepository.delete(uid, n.id) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(friendlyError(it)) }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    /** واژه را از Firestore می‌گیرد، در کش محلی می‌گذارد و صفحهٔ جزئیات را باز می‌کند. */
    private fun openWord(uid: String, n: NotificationItem) {
        if (n.type.startsWith("chat_")) {
            lifecycleScope.launch { runCatching { NotificationRepository.markRead(uid, n.id) } }
            startActivity(Intent(this, TalarActivity::class.java))
            return
        }
        // نظر زیر واژه‌های دیکشنری (رشتهٔ محتوایی) → صفحهٔ گفتگوی همان واژه
        if (WordThreads.isThreadKey(n.relatedId)) {
            lifecycleScope.launch { runCatching { NotificationRepository.markRead(uid, n.id) } }
            startActivity(
                Intent(this, WordCommentsActivity::class.java)
                    .putExtra(WordCommentsActivity.EXTRA_THREAD_KEY, n.relatedId)
            )
            return
        }
        lifecycleScope.launch {
            runSafely {
                val w = DictionaryRemote.fetchById(n.relatedId)
                    ?: throw IllegalStateException(AppLang.t("این واژه دیگر در دسترس نیست.", "This word is no longer available."))
                DictionaryRepository.get(this@InboxActivity).cacheRemote(listOf(w))
                runCatching { NotificationRepository.markRead(uid, n.id) }
                w
            }.onSuccess {
                startActivity(
                    Intent(this@InboxActivity, WordDetailActivity::class.java)
                        .putExtra(WordDetailActivity.EXTRA_WORD_ID, it.id)
                )
            }.onFailure { toast(friendlyError(it)) }
        }
    }
}
