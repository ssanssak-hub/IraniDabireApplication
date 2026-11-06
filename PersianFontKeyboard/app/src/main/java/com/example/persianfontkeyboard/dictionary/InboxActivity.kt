package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** «صندوق ورودی»: پاسخ به نظرها، نتیجهٔ بررسی واژه‌ها و پیام‌های ادمین. */
class InboxActivity : AdminListActivityBase() {

    override fun screenTitle(): String = "صندوق ورودی"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction("علامت همه خوانده‌شده") {
            val uid = AuthRepository.currentUser()?.uid
            if (uid == null) {
                toast("ابتدا وارد حساب شوید.")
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
            status.text = "برای دیدن صندوق ورودی وارد حساب شوید."
            list.addView(button("ورود / ثبت‌نام") {
                startActivity(Intent(this, AuthActivity::class.java))
            }, lp(10))
            return
        }
        val uid = AuthRepository.currentUser()!!.uid
        val items = NotificationRepository.list(uid)
        val unread = items.count { !it.read }
        status.text = if (items.isEmpty()) "پیامی ندارید." else "${items.size} پیام  ·  $unread نخوانده"
        if (items.isNotEmpty()) {
            list.addView(
                bulkBar(
                    items.map { it.id },
                    listOf(
                        BulkAction("حذف انتخاب‌شده‌ها") { ids ->
                            confirmThen("حذف ${ids.size} پیام", "پیام‌های انتخاب‌شده از صندوق ورودی حذف می‌شوند.") {
                                runBulk("${ids.size} پیام حذف شد") { NotificationRepository.deleteMany(uid, ids) }
                            }
                        },
                        BulkAction("حذف همهٔ پیام‌ها", all = true) {
                            confirmThen("حذف همهٔ پیام‌ها", "همهٔ پیام‌های صندوق ورودی شما حذف می‌شود. مطمئن هستید؟") {
                                runBulk("صندوق ورودی خالی شد") { NotificationRepository.deleteAll(uid) }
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
                row.addView(button(if (n.type.startsWith("chat_")) "باز کردن تالار" else "مشاهدهٔ واژه") { openWord(uid, n) }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (!n.read) {
                row.addView(button("علامت خوانده‌شده", filled = false) {
                    lifecycleScope.launch {
                        runSafely { NotificationRepository.markRead(uid, n.id) }
                            .onSuccess { reloadNow() }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            row.addView(button("حذف", filled = false) {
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
                    ?: throw IllegalStateException("این واژه دیگر در دسترس نیست.")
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
