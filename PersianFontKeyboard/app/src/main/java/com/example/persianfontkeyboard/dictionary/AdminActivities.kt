package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** پایهٔ صفحه‌های فهرستی: ScrollView + فهرست + برچسب وضعیت. */
abstract class AdminListActivityBase : BaseDictActivity() {
    protected lateinit var list: LinearLayout
    protected lateinit var status: TextView

    protected abstract suspend fun load()

    protected open fun requiresAdmin(): Boolean = false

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
        addBarAction("تازه‌سازی") { reload() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    protected fun reload() {
        status.text = "در حال دریافت…"
        list.removeAllViews()
        lifecycleScope.launch {
            if (requiresAdmin() && !AuthRepository.isAdmin()) {
                status.text = "این بخش فقط برای ادمین است."
                return@launch
            }
            runSafely { load() }.onFailure { status.text = friendlyError(it) }
        }
    }

    protected fun reloadNow() = reload()

    protected fun fmtDate(ms: Long): String =
        if (ms <= 0) "" else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(ms))
}

/** پایهٔ صفحه‌های ادمین: مثل پایهٔ فهرستی ولی فقط برای ادمین. */
abstract class AdminListActivity : AdminListActivityBase() {
    override fun requiresAdmin(): Boolean = true
}

/** صفحهٔ اصلی پنل ادمین. */
class AdminPanelActivity : BaseDictActivity() {
    private lateinit var box: LinearLayout

    override fun screenTitle(): String = "پنل ادمین"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(box, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            box.removeAllViews()
            if (!AuthRepository.isAdmin()) {
                box.addView(label("این بخش فقط برای ادمین است.", 13f, center = true))
                return@launch
            }
            val db = FirebaseFirestore.getInstance()
            val pw = runSafely { Counts.of(db.collection("words").whereEqualTo("status", "pending")) }.getOrNull()
            val pd = runSafely { Counts.of(db.collection("dictionaries").whereEqualTo("status", "pending")) }.getOrNull()
            val rp = runSafely { Counts.of(db.collection("reports")) }.getOrNull()
            val om = runSafely { AdminMessages.openCount() }.getOrNull()
            fun n(v: Long?) = if (v == null) "" else "  ($v)"
            fun item(title: String, target: Class<*>) {
                box.addView(button(title) { startActivity(Intent(this@AdminPanelActivity, target)) }, lp(8))
            }
            item("واژه‌های در انتظار${n(pw)}", PendingWordsActivity::class.java)
            item("دیکشنری‌های در انتظار${n(pd)}", PendingDictionariesActivity::class.java)
            item("گزارش‌های کاربران${n(rp)}", ReportsActivity::class.java)
            item("پیام‌های کاربران${n(om)}", AdminMessagesActivity::class.java)
            item("📢 ارسال اعلان همگانی", BroadcastActivity::class.java)
            item("مدیریت کاربران", UsersActivity::class.java)
            item("آمار و گزارش", StatsActivity::class.java)
            box.addView(
                label("ادمین جدید: سند admins/UID را در کنسول Firebase بسازید (راهنما: DICTIONARY_SETUP.md).", 11f, secondary = true, center = true),
                lp(16)
            )
        }
    }
}

class PendingDictionariesActivity : AdminListActivity() {
    override fun screenTitle(): String = "دیکشنری‌های در انتظار"

    override suspend fun load() {
        val items = RemoteDictionaries.list(50, "pending")
        status.text = if (items.isEmpty()) "دیکشنری در انتظاری نیست." else "${items.size} دیکشنری در انتظار"
        for (d in items) {
            val c = card()
            c.addView(label(d.name, 15f, bold = true))
            c.addView(
                label("${d.wordCount} واژه  ·  ${d.author}  ·  ${LanguageCatalog.displayName(d.language)}  ·  ${d.script}", 11.5f, secondary = true),
                lp(2)
            )
            if (d.description.isNotBlank()) c.addView(label(d.description, 12f), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("پیش‌نمایش", filled = false) { preview(d) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("تأیید") { setStatus(d, "approved", "") }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("رد", filled = false) { askReason(d) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }

    private fun preview(d: RemoteDictionary) {
        lifecycleScope.launch {
            runSafely { ChunkDownloader.sample(d.id) }
                .onSuccess {
                    AlertDialog.Builder(this@PendingDictionariesActivity)
                        .setTitle(d.name)
                        .setMessage(if (it.isEmpty()) "پیش‌نمایشی در دسترس نیست." else it.joinToString("\n"))
                        .setPositiveButton("بستن", null).show()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun askReason(d: RemoteDictionary) {
        val box = EditText(this).apply { hint = "دلیل رد (اختیاری)" }
        AlertDialog.Builder(this).setTitle("رد دیکشنری").setView(box)
            .setPositiveButton("رد کن") { _, _ -> setStatus(d, "rejected", box.text.toString().trim()) }
            .setNegativeButton("انصراف", null).show()
    }

    private fun setStatus(d: RemoteDictionary, status: String, reason: String) {
        lifecycleScope.launch {
            runSafely {
                FirebaseFirestore.getInstance().collection("dictionaries").document(d.id).update(
                    mapOf<String, Any>(
                        "status" to status,
                        "rejectReason" to reason,
                        "reviewedBy" to (AuthRepository.currentUser()?.uid ?: ""),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }.onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
        }
    }
}

class ReportsActivity : AdminListActivity() {
    override fun screenTitle(): String = "گزارش‌های کاربران"

    override suspend fun load() {
        val db = FirebaseFirestore.getInstance()
        val snap = db.collection("reports").limit(50).get().await()
        status.text = if (snap.isEmpty) "گزارشی نیست." else "${snap.size()} گزارش"
        for (r in snap.documents) {
            val wordId = r.getString("wordId") ?: continue
            val reason = r.getString("reason") ?: ""
            val wordDoc = runCatching { db.collection("words").document(wordId).get().await() }.getOrNull()
            val c = card()
            if (wordDoc != null && wordDoc.exists()) {
                c.addView(label("${wordDoc.getString("term") ?: ""}  =  ${wordDoc.getString("farsi") ?: ""}", 15f, bold = true))
                c.addView(label("وضعیت واژه: ${wordDoc.getString("status") ?: ""}", 11f, secondary = true), lp(2))
            } else {
                c.addView(label("واژه دیگر وجود ندارد", 13f, secondary = true))
            }
            c.addView(label("دلیل گزارش: $reason", 12.5f), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("رد واژه") {
                lifecycleScope.launch {
                    runSafely {
                        DictionaryRemote.setStatus(wordId, "rejected", "گزارش کاربران: $reason")
                        r.reference.delete().await()
                    }.onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("نادیده", filled = false) {
                lifecycleScope.launch {
                    runSafely { r.reference.delete().await() }
                        .onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            list.addView(c, lp(8))
        }
    }
}

class UsersActivity : AdminListActivity() {
    override fun screenTitle(): String = "مدیریت کاربران"

    override suspend fun load() {
        val db = FirebaseFirestore.getInstance()
        val snap = db.collection("users").limit(100).get().await()
        status.text = "${snap.size()} کاربر"
        for (u in snap.documents) {
            val role = u.getString("role") ?: "user"
            val created = try { u.getTimestamp("createdAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            val c = card()
            c.addView(label(u.getString("username") ?: "—", 14.5f, bold = true))
            c.addView(label("${u.getString("email") ?: ""}  ·  ${fmtDate(created)}", 11f, secondary = true), lp(2))
            val roleTitle = if (role == "contributor") "مشارکت‌کنندهٔ مورداعتماد (واژه‌هایش خودکار تأیید می‌شود)" else "کاربر عادی"
            c.addView(label("نقش: $roleTitle", 12f), lp(4))
            val next = if (role == "contributor") "user" else "contributor"
            c.addView(
                button(if (role == "contributor") "برگرداندن به کاربر عادی" else "ارتقا به مشارکت‌کننده", filled = false) {
                    lifecycleScope.launch {
                        runSafely { u.reference.update("role", next).await() }
                            .onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
                    }
                },
                lp(6)
            )
            c.addView(
                button("ارسال پیام به این کاربر (صندوق ورودی)", filled = false) {
                    askMessage(u.id, u.getString("username") ?: "کاربر")
                },
                lp(4)
            )
            list.addView(c, lp(8))
        }
    }

    /** پیام هدفمند به یک کاربر؛ در صندوق ورودی خودش می‌نشیند (بدون Cloud Functions). */
    private fun askMessage(uid: String, name: String) {
        val box = input("متن پیام برای $name", 3)
        val wrap = android.widget.FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(box)
        }
        AlertDialog.Builder(this)
            .setTitle("پیام به $name")
            .setView(wrap)
            .setPositiveButton("ارسال") { _, _ ->
                val t = box.text.toString().trim()
                if (t.isEmpty()) {
                    toast("متن پیام خالی است.")
                } else {
                    lifecycleScope.launch {
                        runSafely {
                            NotificationRepository.create(
                                uid, NotificationRepository.TYPE_ADMIN_MESSAGE, "پیام از ادمین", t, ""
                            )
                        }.onSuccess { toast("پیام ارسال شد") }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}

class StatsActivity : AdminListActivity() {
    override fun screenTitle(): String = "آمار و گزارش"

    override suspend fun load() {
        val db = FirebaseFirestore.getInstance()
        suspend fun cnt(name: String, q: com.google.firebase.firestore.Query): String =
            runSafely { Counts.of(q) }.getOrNull()?.toString() ?: "؟"
        val words = db.collection("words")
        val dicts = db.collection("dictionaries")
        val rows = listOf(
            "واژه‌های تأییدشده" to cnt("a", words.whereEqualTo("status", "approved")),
            "واژه‌های در انتظار" to cnt("b", words.whereEqualTo("status", "pending")),
            "واژه‌های ردشده" to cnt("c", words.whereEqualTo("status", "rejected")),
            "دیکشنری‌های منتشرشده" to cnt("d", dicts.whereEqualTo("status", "approved")),
            "دیکشنری‌های در انتظار" to cnt("e", dicts.whereEqualTo("status", "pending")),
            "کاربران" to cnt("f", db.collection("users")),
            "گزارش‌های باز" to cnt("g", db.collection("reports"))
        )
        status.text = ""
        val c = card()
        for ((t, v) in rows) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(label(t, 13.5f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(label(v, 14f, bold = true))
            c.addView(row, lp(6))
        }
        list.addView(c, lp())
        val top = runSafely { Leaderboard.top(10) }.getOrNull().orEmpty()
        val c2 = card()
        c2.addView(label("برترین مشارکت‌کنندگان", 14f, bold = true))
        if (top.isEmpty()) c2.addView(label("هنوز دادهٔ کافی نیست.", 12f, secondary = true), lp(4))
        top.forEachIndexed { i, (name, n) -> c2.addView(label("${i + 1}. $name — $n واژه", 13f), lp(4)) }
        list.addView(c2, lp(10))
    }
}
