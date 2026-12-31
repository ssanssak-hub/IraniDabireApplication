package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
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
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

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
        addBarAction(AppLang.t("تازه‌سازی", "Refresh")) { reload() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    protected fun reload() {
        status.text = AppLang.t("در حال دریافت…", "Receiving…")
        list.removeAllViews()
        selectedIds.clear()
        boxes.clear()
        bulkRefresh = null
        lifecycleScope.launch {
            if (requiresAdmin() && !AuthRepository.isAdmin()) {
                status.text = AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only.")
                return@launch
            }
            runSafely { load() }.onFailure { status.text = friendlyError(it) }
        }
    }

    protected fun reloadNow() = reload()

    protected fun fmtDate(ms: Long): String =
        if (ms <= 0) "" else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(ms))

    // ─────────────────────────────────────────────────────────────
    // انتخاب و عملیات گروهی (حذف تکی / چندتایی / همه، غیرفعال‌سازی و …)
    // ─────────────────────────────────────────────────────────────

    /** شناسهٔ موارد انتخاب‌شده؛ با هر بارگذاری دوباره خالی می‌شود. */
    protected val selectedIds = linkedSetOf<String>()
    private val boxes = mutableMapOf<String, CheckBox>()
    private var bulkRefresh: (() -> Unit)? = null

    /**
     * یک عملیات گروهی. اگر [all] درست باشد روی «همهٔ موارد» اجرا می‌شود (بدون نیاز به انتخاب)،
     * وگرنه فقط روی انتخاب‌شده‌ها. [run] فهرست شناسه‌ها را می‌گیرد (برای all همهٔ شناسه‌های نمایش‌داده‌شده).
     */
    protected class BulkAction(
        val label: String,
        val all: Boolean = false,
        val run: (List<String>) -> Unit
    )

    /** چک‌باکس «انتخاب» برای یک کارت. */
    protected fun selectBox(id: String): CheckBox = CheckBox(this).apply {
        text = AppLang.t("انتخاب", "Select")
        textSize = 12f
        setTextColor(textColor())
        isChecked = id in selectedIds
        setOnCheckedChangeListener { _, on ->
            if (on) selectedIds.add(id) else selectedIds.remove(id)
            bulkRefresh?.invoke()
        }
        boxes[id] = this
    }

    /**
     * نوار عملیات گروهی بالای فهرست: «انتخاب همه / برداشتن انتخاب» + شمارندهٔ انتخاب‌شده‌ها + دکمه‌های [actions].
     * [visibleIds] شناسهٔ همهٔ مواردی است که الان در فهرست نمایش داده شده‌اند.
     */
    protected fun bulkBar(visibleIds: List<String>, actions: List<BulkAction>): View {
        val c = card()
        val counter = label("", 12.5f, bold = true)
        val toggleAll = button(AppLang.t("انتخاب همه", "Select all"), filled = false) {}
        val actionButtons = mutableListOf<Pair<BulkAction, Button>>()

        fun refresh() {
            val n = selectedIds.size
            counter.text = AppLang.t("$n از ${visibleIds.size} مورد انتخاب شده", "$n of ${visibleIds.size} items selected")
            toggleAll.text = if (n >= visibleIds.size && visibleIds.isNotEmpty()) AppLang.t("برداشتن انتخاب همه", "Deselect all") else AppLang.t("انتخاب همه", "Select all")
            for ((a, b) in actionButtons) {
                if (a.all) {
                    b.isEnabled = visibleIds.isNotEmpty()
                } else {
                    b.text = if (n > 0) "${a.label} ($n)" else a.label
                    b.isEnabled = n > 0
                }
            }
        }
        bulkRefresh = ::refresh

        toggleAll.setOnClickListener {
            val selectAll = selectedIds.size < visibleIds.size
            selectedIds.clear()
            if (selectAll) selectedIds.addAll(visibleIds)
            for ((id, box) in boxes) {
                val want = id in selectedIds
                if (box.isChecked != want) box.isChecked = want
            }
            refresh()
        }

        c.addView(counter)
        c.addView(toggleAll, lp(6))
        for (pair in actions.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (a in pair) {
                val b = button(a.label, filled = false) {
                    a.run(if (a.all) visibleIds.toList() else selectedIds.toList())
                }
                actionButtons.add(a to b)
                row.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
            }
            c.addView(row, lp(4))
        }
        refresh()
        return c
    }

    /** پرسش تأیید پیش از کار مخرب. */
    protected fun confirmThen(title: String, message: String, yes: String = AppLang.t("حذف", "Delete"), action: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** اجرای یک کار ناهمگام، پیام موفقیت/خطا و تازه‌سازی فهرست. */
    protected fun runBulk(okMessage: String, block: suspend () -> Unit) {
        lifecycleScope.launch {
            runSafely { block() }
                .onSuccess { toast(okMessage); reloadNow() }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}

/** پایهٔ صفحه‌های ادمین: مثل پایهٔ فهرستی ولی فقط برای ادمین. */
abstract class AdminListActivity : AdminListActivityBase() {
    override fun requiresAdmin(): Boolean = true
}

/** صفحهٔ اصلی پنل ادمین. */
class AdminPanelActivity : BaseDictActivity() {
    private lateinit var box: LinearLayout

    override fun screenTitle(): String = AppLang.t("پنل ادمین", "Admin panel")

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
                box.addView(label(AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only."), 13f, center = true))
                return@launch
            }
            val db = FirebaseFirestore.getInstance()
            val pw = runSafely { Counts.of(db.collection("words").whereEqualTo("status", "pending")) }.getOrNull()
            val pd = runSafely { Counts.of(db.collection("dictionaries").whereEqualTo("status", "pending")) }.getOrNull()
            val rp = runSafely { Counts.of(db.collection("reports")) }.getOrNull()
            val om = runSafely { AdminMessages.openCount() }.getOrNull()
            val lr = runSafely { Counts.of(db.collection("learningReports").whereEqualTo("status", "open")) }.getOrNull()
            fun n(v: Long?) = if (v == null) "" else "  ($v)"
            fun item(title: String, target: Class<*>) {
                box.addView(button(title) { startActivity(Intent(this@AdminPanelActivity, target)) }, lp(8))
            }
            item(AppLang.t("واژه‌های در انتظار${n(pw)}", "Pending words${n(pw)}"), PendingWordsActivity::class.java)
            item(AppLang.t("دیکشنری‌های در انتظار${n(pd)}", "Pending dictionaries${n(pd)}"), PendingDictionariesActivity::class.java)
            item(AppLang.t("گزارش‌های کاربران${n(rp)}", "User reports${n(rp)}"), ReportsActivity::class.java)
            item(AppLang.t("پیام‌های کاربران${n(om)}", "User messages${n(om)}"), AdminMessagesActivity::class.java)
            item(AppLang.t("✏️ پیشنهادهای اصلاح واژه", "✏️ Word correction suggestions"), CorrectionsActivity::class.java)
            item(AppLang.t("🧰 گزارش کیفیت و ویرایش گروهی", "🧰 Quality report and bulk editing"), AdminQualityActivity::class.java)
            item(AppLang.t("🗂 مدیریت دیکشنری (حذف از گیت‌هاب)", "🗂 Dictionary management (delete from GitHub)"), AdminDictionaryManagerActivity::class.java)
            item(AppLang.t("📚 مدیریت فایل‌های PDF (پوشه‌ها و کتاب‌ها)", "📚 PDF file management (folders and books)"), AdminPdfManagerActivity::class.java)
            item(AppLang.t("🎛 کنترل ویژگی‌ها (هوش مصنوعی و تالار)", "🎛 Feature control (AI and forum)"), AdminFeaturesActivity::class.java)
            item(AppLang.t("🧠 فایل‌های یادگیری (گزارش‌ها)${n(lr)}", "🧠 Learning files (reports)${n(lr)}"), AdminLearningActivity::class.java)
            item(AppLang.t("📢 ارسال اعلان همگانی", "📢 Send public notification"), BroadcastActivity::class.java)
            item(AppLang.t("مدیریت کاربران", "User management"), UsersActivity::class.java)
            box.addView(button(AppLang.t("📜 تاریخچهٔ اعلان‌ها", "📜 Notification history")) {
                showServer("tools") { json ->
                    val a = json.getJSONArray("items")
                    (0 until a.length()).joinToString("\n\n") { i ->
                        val o = a.getJSONObject(i)
                        val to = if (o.optString("uid").isBlank()) AppLang.t("همه", "Everyone") else AppLang.t("یک کاربر", "One user")
                        "${java.util.Date(o.optLong("at"))} · $to\n${o.optString("title")}\n${o.optString("body")}\nadmin: ${o.optString("by")}"
                    }.ifBlank { AppLang.t("هنوز چیزی ارسال نشده.", "Nothing sent yet.") }
                }
            }, lp(8))
            box.addView(button(AppLang.t("⏰ اعلان زمان‌بندی‌شده", "⏰ Scheduled notification")) { askSchedule() }, lp(8))
            box.addView(button(AppLang.t("🩺 سلامت سرور", "🩺 Server health")) {
                showServer("health") { o ->
                    listOf("email" to AppLang.t("ایمیل", "Email"), "ai" to AppLang.t("هوش مصنوعی", "AI"),
                        "speech" to AppLang.t("تبدیل صدا", "Speech"), "appKey" to AppLang.t("کلید برنامه", "App key"))
                        .joinToString("\n") { (k, name) -> (if (o.optBoolean(k)) "🟢 " else "🔴 ") + name }
                }
            }, lp(8))
            item(AppLang.t("آمار و گزارش", "Statistics and reports"), StatsActivity::class.java)
            box.addView(
                label(AppLang.t("ادمین جدید: سند admins/UID را در کنسول Firebase بسازید (راهنما: DICTIONARY_SETUP.md).", "New admin: create the document admins/UID in the Firebase console (guide: DICTIONARY_SETUP.md)."), 11f, secondary = true, center = true),
                lp(16)
            )
        }
    }

    private fun askSchedule() {
        val title = input(AppLang.t("عنوان", "Title"))
        val body = input(AppLang.t("متن", "Text"), 3)
        val date = input(AppLang.t("تاریخ میلادی، مثل 2027-01-05", "Date, e.g. 2027-01-05"))
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            listOf(title, body, date).forEach { addView(it) }
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(AppLang.t("ارسال در ساعت ۹ صبح تهران", "Sends at 9:00 Tehran time"))
            .setView(wrap)
            .setPositiveButton("OK") { _, _ ->
                val item = org.json.JSONObject().put("title", title.text.toString()).put("body", body.text.toString())
                    .put("date", ContactFields.toAsciiDigits(date.text.toString().trim()))
                lifecycleScope.launch {
                    runSafely { ServerApi.call("tools", org.json.JSONObject().put("schedule", item)) }
                        .onSuccess { toast(AppLang.t("ثبت شد", "Scheduled")) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .showPersian()
    }

    private fun showServer(path: String, format: (org.json.JSONObject) -> String) {
        lifecycleScope.launch {
            runSafely { format(ServerApi.call(path)) }
                .onSuccess {
                    androidx.appcompat.app.AlertDialog.Builder(this@AdminPanelActivity)
                        .setMessage(it).setPositiveButton("OK", null).showPersian()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}

class PendingDictionariesActivity : AdminListActivity() {
    override fun screenTitle(): String = AppLang.t("دیکشنری‌های در انتظار", "Pending dictionaries")

    override suspend fun load() {
        val items = RemoteDictionaries.list(50, "pending")
        status.text = if (items.isEmpty()) AppLang.t("دیکشنری در انتظاری نیست.", "There is no pending dictionary.") else AppLang.t("${items.size} دیکشنری در انتظار", "${items.size} pending dictionaries")
        for (d in items) {
            val c = card()
            c.addView(label(d.name, 15f, bold = true))
            c.addView(
                label(AppLang.t("${d.wordCount} واژه  ·  ${d.author}  ·  ${LanguageCatalog.displayName(d.language)}  ·  ${d.script}", "${d.wordCount} words  ·  ${d.author}  ·  ${LanguageCatalog.displayName(d.language)}  ·  ${d.script}"), 11.5f, secondary = true),
                lp(2)
            )
            if (d.description.isNotBlank()) c.addView(label(d.description, 12f), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("پیش‌نمایش", "Preview"), filled = false) { preview(d) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("تأیید", "Approve")) { setStatus(d, "approved", "") }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("رد", "Reject"), filled = false) { askReason(d) }, LinearLayout.LayoutParams(0, -2, 1f))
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
                        .setMessage(if (it.isEmpty()) AppLang.t("پیش‌نمایشی در دسترس نیست.", "No preview is available.") else it.joinToString("\n"))
                        .setPositiveButton(AppLang.t("بستن", "Close"), null).showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun askReason(d: RemoteDictionary) {
        val box = EditText(this).apply { hint = AppLang.t("دلیل رد (اختیاری)", "Rejection reason (optional)") }
        AlertDialog.Builder(this).setTitle(AppLang.t("رد دیکشنری", "Reject dictionary")).setView(box)
            .setPositiveButton(AppLang.t("رد کن", "Reject")) { _, _ -> setStatus(d, "rejected", box.text.toString().trim()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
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
    override fun screenTitle(): String = AppLang.t("گزارش‌های کاربران", "User reports")

    override suspend fun load() {
        val db = FirebaseFirestore.getInstance()
        val snap = db.collection("reports").limit(50).get().await()
        status.text = if (snap.isEmpty) AppLang.t("گزارشی نیست.", "There is no report.") else AppLang.t("${snap.size()} گزارش", "${snap.size()} reports")
        for (r in snap.documents) {
            val wordId = r.getString("wordId") ?: continue
            val reason = r.getString("reason") ?: ""
            val wordDoc = runCatching { db.collection("words").document(wordId).get().await() }.getOrNull()
            val c = card()
            if (wordDoc != null && wordDoc.exists()) {
                c.addView(label("${wordDoc.getString("term") ?: ""}  =  ${wordDoc.getString("farsi") ?: ""}", 15f, bold = true))
                c.addView(label(AppLang.t("وضعیت واژه: ${wordDoc.getString("status") ?: ""}", "Word status: ${wordDoc.getString("status") ?: ""}"), 11f, secondary = true), lp(2))
            } else {
                c.addView(label(AppLang.t("واژه دیگر وجود ندارد", "The word no longer exists"), 13f, secondary = true))
            }
            c.addView(label(AppLang.t("دلیل گزارش: $reason", "Report reason: $reason"), 12.5f), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button(AppLang.t("رد واژه", "Reject word")) {
                lifecycleScope.launch {
                    runSafely {
                        DictionaryRemote.setStatus(wordId, "rejected", AppLang.t("گزارش کاربران: $reason", "User report: $reason"))
                        r.reference.delete().await()
                    }.onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("نادیده", "Ignore"), filled = false) {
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
    override fun screenTitle(): String = AppLang.t("مدیریت کاربران", "User management")

    /** برای حذف حساب: uid ← (username, email) کاربران نمایش‌داده‌شده. */
    private val infoByUid = mutableMapOf<String, Map<String, Any>>()

    override suspend fun load() {
        infoByUid.clear()
        val db = FirebaseFirestore.getInstance()
        val me = AuthRepository.currentUser()?.uid
        val snap = db.collection("users").limit(500).get().await()
        val disabledCount = snap.documents.count { it.getBoolean("disabled") == true }
        status.text = AppLang.t("${snap.size()} کاربر", "${snap.size()} users") + if (disabledCount > 0) AppLang.t("  ·  $disabledCount غیرفعال", "  ·  $disabledCount disabled") else ""

        // حساب خودِ ادمین قابل انتخاب/حذف/غیرفعال‌سازی نیست
        val manageable = snap.documents.filter { it.id != me }
        for (u in manageable) {
            infoByUid[u.id] = mapOf(
                "username" to (u.getString("username") ?: ""),
                "email" to (u.getString("email") ?: "")
            )
        }
        val ids = manageable.map { it.id }
        if (ids.isNotEmpty()) {
            list.addView(
                bulkBar(
                    ids,
                    listOf(
                        BulkAction(AppLang.t("غیرفعال کردن انتخاب‌شده‌ها", "Disable selected")) { askDisable(it, true) },
                        BulkAction(AppLang.t("فعال کردن انتخاب‌شده‌ها", "Enable selected")) { askDisable(it, false) },
                        BulkAction(AppLang.t("حذف اکانت انتخاب‌شده‌ها", "Delete selected accounts")) { askDelete(it) },
                        BulkAction(AppLang.t("غیرفعال کردن همه", "Disable all"), all = true) { askDisable(it, true) },
                        BulkAction(AppLang.t("حذف همهٔ اکانت‌ها", "Delete all accounts"), all = true) { askDeleteAll(it) }
                    )
                ),
                lp()
            )
        }

        for (u in snap.documents) {
            val isMe = u.id == me
            val role = u.getString("role") ?: "user"
            val disabled = u.getBoolean("disabled") == true
            val created = try { u.getTimestamp("createdAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            val name = u.getString("username") ?: "—"
            val c = card()
            if (!isMe) c.addView(selectBox(u.id))
            c.addView(label(if (isMe) AppLang.t("$name  (شما)", "$name  (you)") else name, 14.5f, bold = true))
            c.addView(label("${u.getString("email") ?: ""}  ·  ${fmtDate(created)}", 11f, secondary = true), lp(2))
            val roleTitle = if (role == "contributor") AppLang.t("مشارکت‌کنندهٔ مورداعتماد (واژه‌هایش خودکار تأیید می‌شود)", "Trusted contributor (their words are approved automatically)") else AppLang.t("کاربر عادی", "Regular user")
            c.addView(label(AppLang.t("نقش: $roleTitle", "Role: $roleTitle"), 12f), lp(4))
            c.addView(
                label(if (disabled) AppLang.t("⛔ حساب غیرفعال است", "⛔ The account is disabled") else AppLang.t("🟢 حساب فعال است", "🟢 The account is active"), 12f, bold = true),
                lp(4)
            )
            if (isMe) {
                list.addView(c, lp(8))
                continue
            }
            val next = if (role == "contributor") "user" else "contributor"
            c.addView(
                button(if (role == "contributor") AppLang.t("برگرداندن به کاربر عادی", "Back to regular user") else AppLang.t("ارتقا به مشارکت‌کننده", "Promote to contributor"), filled = false) {
                    lifecycleScope.launch {
                        runSafely { u.reference.update("role", next).await() }
                            .onSuccess { reload() }.onFailure { toast(friendlyError(it)) }
                    }
                },
                lp(6)
            )
            c.addView(
                button(AppLang.t("ارسال پیام به این کاربر (صندوق ورودی)", "Send a message to this user (inbox)"), filled = false) {
                    askMessage(u.id, name)
                },
                lp(4)
            )
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(if (disabled) AppLang.t("فعال کردن اکانت", "Enable account") else AppLang.t("غیرفعال کردن اکانت", "Disable account"), filled = false) {
                    askDisable(listOf(u.id), !disabled)
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button(AppLang.t("حذف اکانت", "Delete account"), filled = false) { askDelete(listOf(u.id)) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            c.addView(row, lp(4))
            list.addView(c, lp(8))
        }
    }

    private fun askDisable(ids: List<String>, disable: Boolean) {
        if (ids.isEmpty()) return
        val verb = if (disable) AppLang.t("غیرفعال", "Disabled") else AppLang.t("فعال", "Enabled")
        val extra = if (disable)
            AppLang.t("کاربر غیرفعال نمی‌تواند وارد شود و نمی‌تواند واژه، نظر یا پیام تازه بفرستد. هر وقت خواستید دوباره فعالش کنید.", "A disabled user can't sign in and can't send new words, comments or messages. You can enable them again any time.")
        else
            AppLang.t("کاربر دوباره می‌تواند از حسابش استفاده کند.", "The user can use their account again.")
        confirmThen(
            AppLang.t("$verb کردن ${ids.size} اکانت", "$verb ${ids.size} accounts"),
            extra,
            yes = if (disable) AppLang.t("غیرفعال کن", "Disable") else AppLang.t("فعال کن", "Enable")
        ) {
            runBulk(AppLang.t("${ids.size} اکانت $verb شد", "${ids.size} accounts processed: $verb")) { AdminUsers.setDisabled(ids, disable) }
        }
    }

    private fun askDelete(ids: List<String>) {
        if (ids.isEmpty()) return
        confirmThen(
            AppLang.t("حذف ${ids.size} اکانت", "Delete ${ids.size} accounts"),
            AppLang.t("اکانت‌های انتخاب‌شده کامل حذف می‌شوند: ورود، پروفایل، پشتیبان‌ها، صندوق ورودی و جایگاهشان در جدول مشارکت‌کنندگان. ", "The selected accounts are deleted completely: sign-in, profile, backups, inbox and their place in the contributors table. ") +
                AppLang.t("این کار برگشت‌پذیر نیست.", "This can't be undone.")
        ) { doDelete(ids) }
    }

    /** حذف همه نیاز به تأیید دوباره دارد. */
    private fun askDeleteAll(ids: List<String>) {
        if (ids.isEmpty()) return
        confirmThen(
            AppLang.t("حذف همهٔ اکانت‌ها", "Delete all accounts"),
            AppLang.t("${ids.size} اکانت نمایش‌داده‌شده (به‌جز حساب خودتان) حذف می‌شود. مطمئن هستید؟", "${ids.size} displayed accounts (except your own) will be deleted. Are you sure?"),
            yes = AppLang.t("ادامه", "Continue")
        ) {
            confirmThen(
                AppLang.t("تأیید نهایی", "Final confirmation"),
                AppLang.t("حذف ${ids.size} اکانت برگشت‌پذیر نیست. واقعاً همه حذف شوند؟", "Deleting ${ids.size} accounts can't be undone. Really delete them all?"),
                yes = AppLang.t("بله، همه را حذف کن", "Yes, delete all")
            ) { doDelete(ids) }
        }
    }

    private fun doDelete(ids: List<String>) {
        val users = ids.map { it to (infoByUid[it] ?: emptyMap()) }
        runBulk(AppLang.t("${ids.size} اکانت حذف شد", "${ids.size} accounts deleted")) { AdminUsers.deleteAccounts(users) }
    }

    /** پیام هدفمند به یک کاربر؛ در صندوق ورودی خودش می‌نشیند (بدون Cloud Functions). */
    private fun askMessage(uid: String, name: String) {
        val box = input(AppLang.t("متن پیام برای $name", "Message text for $name"), 3)
        val wrap = android.widget.FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(box)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پیام به $name", "Message to $name"))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val t = box.text.toString().trim()
                if (t.isEmpty()) {
                    toast(AppLang.t("متن پیام خالی است.", "The message text is empty."))
                } else {
                    lifecycleScope.launch {
                        runSafely {
                            NotificationRepository.create(
                                uid, NotificationRepository.TYPE_ADMIN_MESSAGE, AppLang.t("پیام از ادمین", "Message from admin"), t, ""
                            )
                        }.onSuccess { toast(AppLang.t("پیام ارسال شد", "Message sent")) }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}

class StatsActivity : AdminListActivity() {
    override fun screenTitle(): String = AppLang.t("آمار و گزارش", "Statistics and reports")

    override suspend fun load() {
        val db = FirebaseFirestore.getInstance()
        suspend fun cnt(name: String, q: com.google.firebase.firestore.Query): String =
            runSafely { Counts.of(q) }.getOrNull()?.toString() ?: AppLang.t("؟", "?")
        val words = db.collection("words")
        val dicts = db.collection("dictionaries")
        val rows = listOf(
            AppLang.t("واژه‌های تأییدشده", "Approved words") to cnt("a", words.whereEqualTo("status", "approved")),
            AppLang.t("واژه‌های در انتظار", "Pending words") to cnt("b", words.whereEqualTo("status", "pending")),
            AppLang.t("واژه‌های ردشده", "Rejected words") to cnt("c", words.whereEqualTo("status", "rejected")),
            AppLang.t("دیکشنری‌های منتشرشده", "Published dictionaries") to cnt("d", dicts.whereEqualTo("status", "approved")),
            AppLang.t("دیکشنری‌های در انتظار", "Pending dictionaries") to cnt("e", dicts.whereEqualTo("status", "pending")),
            AppLang.t("کاربران", "Users") to cnt("f", db.collection("users")),
            AppLang.t("گزارش‌های باز", "Open reports") to cnt("g", db.collection("reports"))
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
        c2.addView(label(AppLang.t("برترین مشارکت‌کنندگان", "Top contributors"), 14f, bold = true))
        if (top.isEmpty()) c2.addView(label(AppLang.t("هنوز دادهٔ کافی نیست.", "There isn't enough data yet."), 12f, secondary = true), lp(4))
        top.forEachIndexed { i, (name, n) -> c2.addView(label(AppLang.t("${i + 1}. $name — $n واژه", "${i + 1}. $name — $n words"), 13f), lp(4)) }
        list.addView(c2, lp(10))
    }
}
