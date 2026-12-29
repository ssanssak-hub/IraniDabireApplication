package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import com.example.persianfontkeyboard.AppLang

/** یک پیام مستقیم کاربر به ادمین (adminMessages/{id}). status: open | replied */
data class AdminMessage(
    val id: String,
    val fromUid: String,
    val fromName: String,
    val fromEmail: String,
    val text: String,
    val createdAt: Long,
    val reply: String,
    val repliedAt: Long,
    val repliedBy: String,
    val status: String,
    val category: String,
    val device: String,
    /** ادامهٔ گفتگو: (از ادمین؟، متن) */
    val thread: List<Pair<Boolean, String>>
)

/** پیام مستقیم به ادمین و پاسخ ادمین (بدون Cloud Functions). */
object AdminMessages {
    const val OPEN = "open"
    const val REPLIED = "replied"

    private fun col() = FirebaseFirestore.getInstance().collection("adminMessages")

    private fun millis(d: DocumentSnapshot, field: String): Long = try {
        d.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    private fun parse(d: DocumentSnapshot) = AdminMessage(
        id = d.id,
        fromUid = d.getString("fromUid") ?: "",
        fromName = d.getString("fromName") ?: "—",
        fromEmail = d.getString("fromEmail") ?: "",
        text = d.getString("text") ?: "",
        createdAt = millis(d, "createdAt"),
        reply = d.getString("reply") ?: "",
        repliedAt = millis(d, "repliedAt"),
        repliedBy = d.getString("repliedBy") ?: "",
        status = d.getString("status") ?: OPEN,
        category = d.getString("category") ?: "",
        device = d.getString("device") ?: "",
        thread = (d.get("thread") as? List<*>).orEmpty().mapNotNull { e ->
            (e as? Map<*, *>)?.let { (it["by"] == "admin") to it["text"].toString() }
        }
    )

    /**
     * ارسال پیام. true = سرور تأیید کرد؛ false = اینترنت ضعیف است و Firestore پیام را نگه می‌دارد
     * و خودش با برقراری اینترنت می‌فرستد (دوباره نفرستید).
     */
    private fun entry(by: String, text: String) =
        FieldValue.arrayUnion(mapOf("by" to by, "text" to text, "at" to System.currentTimeMillis()))

    private fun deviceInfo(): String {
        val ctx = com.google.firebase.FirebaseApp.getInstance().applicationContext
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        return "v$version · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}"
    }

    /** پیام بعدی کاربر در همان گفتگو. false = بعداً با وصل‌شدن اینترنت می‌رود. */
    suspend fun followUp(id: String, text: String): Boolean {
        val task = col().document(id).update(mapOf("thread" to entry("user", text.trim().take(1000)), "status" to OPEN))
        val sent = withTimeoutOrNull(8_000L) { task.await() } != null
        if (sent) notifyAdmins()
        return sent
    }

    private suspend fun notifyAdmins() {
        runSafely { ServerApi.call("account", org.json.JSONObject().put("action", "notify-admins")) }
    }

    suspend fun send(text: String, category: String = ""): Boolean {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("متن پیام خالی است.", "The message text is empty."))
        val task = col().add(
            hashMapOf<String, Any>(
                "fromUid" to user.uid,
                "fromName" to AuthRepository.displayName(),
                "fromEmail" to AuthRepository.email(),
                "text" to clean,
                "createdAt" to FieldValue.serverTimestamp(),
                "reply" to "",
                "status" to OPEN,
                "category" to category,
                "device" to deviceInfo()
            )
        )
        val sent = withTimeoutOrNull(8_000L) { task.await() } != null
        if (sent) notifyAdmins()
        return sent
    }

    /** پیام‌های ارسالیِ خودِ کاربر (تازه‌ترین اول؛ مرتب‌سازی سمت کلاینت تا ایندکس ترکیبی لازم نشود). */
    suspend fun mine(): List<AdminMessage> {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val snap = col().whereEqualTo("fromUid", uid).limit(100).get().await()
        return snap.documents.map { parse(it) }.sortedByDescending { it.createdAt }
    }

    /** همهٔ پیام‌ها (فقط ادمین)، تازه‌ترین اول. */
    suspend fun all(): List<AdminMessage> {
        val snap = col().orderBy("createdAt", Query.Direction.DESCENDING).limit(200).get().await()
        return snap.documents.map { parse(it) }
    }

    /** پاسخ ادمین؛ به فرستنده هم در صندوق ورودی اعلان می‌رود. */
    suspend fun reply(id: String, text: String) {
        val admin = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("متن پاسخ خالی است.", "The reply text is empty."))
        val ref = col().document(id)
        val old = parse(ref.get().await())
        val toUid = old.fromUid
        val first = old.reply.isBlank() && old.thread.isEmpty()
        ref.update(
            mapOf<String, Any>(
                (if (first) "reply" to clean else "thread" to entry("admin", clean)),
                "repliedAt" to FieldValue.serverTimestamp(),
                "repliedBy" to admin.uid,
                "status" to REPLIED
            )
        ).await()
        if (toUid.isNotBlank()) {
            runCatching {
                NotificationRepository.create(
                    toUid, NotificationRepository.TYPE_ADMIN_REPLY,
                    AppLang.t("ادمین به پیام شما پاسخ داد", "The admin replied to your message"), clean, id
                )
            }
            // اعلان روی گوشی کاربر؛ نبود توکن یا خطای سرور مانع ثبت پاسخ نیست
            runSafely {
                ServerApi.call("send-notification", org.json.JSONObject().put("uid", toUid)
                    .put("title", AppLang.t("پاسخ ادمین", "Admin reply")).put("body", clean.take(200)))
            }
        }
    }

    /** تعداد پیام‌های بدون پاسخ (برای پنل ادمین). */
    suspend fun openCount(): Long = Counts.of(col().whereEqualTo("status", OPEN))

    /** تعداد کل پیام‌های کاربران (برای تأیید «حذف همه»). */
    suspend fun totalCount(): Long = Counts.of(col())

    // ─────────────────────────────────────────────────────────────
    // حذف (تکی / چندتایی / همه)
    // ─────────────────────────────────────────────────────────────
    private const val BATCH = 400

    /** حذف پیام‌های انتخاب‌شده با شناسه. ادمین هر پیامی را می‌تواند پاک کند؛ کاربر فقط پیام‌های خودش را. */
    suspend fun delete(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val db = FirebaseFirestore.getInstance()
        for (part in ids.toList().chunked(BATCH)) {
            val batch = db.batch()
            for (id in part) batch.delete(col().document(id))
            batch.commit().await()
        }
    }

    /** حذف همهٔ پیام‌های همهٔ کاربران (فقط ادمین)؛ تعداد حذف‌شده‌ها را برمی‌گرداند. */
    suspend fun deleteAll(): Int = deleteWhile { col().limit(BATCH.toLong()) }

    /** حذف همهٔ پیام‌هایی که خودِ کاربر به ادمین فرستاده. */
    suspend fun deleteAllMine(): Int {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        return deleteWhile { col().whereEqualTo("fromUid", uid).limit(BATCH.toLong()) }
    }

    /** تا وقتی پرس‌وجو سندی برمی‌گرداند، صفحه‌به‌صفحه حذف می‌کند. */
    private suspend fun deleteWhile(query: () -> Query): Int {
        val db = FirebaseFirestore.getInstance()
        var total = 0
        while (true) {
            val snap = query().get().await()
            if (snap.isEmpty) break
            val batch = db.batch()
            for (d in snap.documents) batch.delete(d.reference)
            batch.commit().await()
            total += snap.size()
            if (snap.size() < BATCH) break
        }
        return total
    }
}
