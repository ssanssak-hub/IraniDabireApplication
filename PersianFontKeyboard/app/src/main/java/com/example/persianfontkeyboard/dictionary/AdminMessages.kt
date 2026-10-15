package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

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
    val status: String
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
        status = d.getString("status") ?: OPEN
    )

    /**
     * ارسال پیام. true = سرور تأیید کرد؛ false = اینترنت ضعیف است و Firestore پیام را نگه می‌دارد
     * و خودش با برقراری اینترنت می‌فرستد (دوباره نفرستید).
     */
    suspend fun send(text: String): Boolean {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) throw IllegalArgumentException("متن پیام خالی است.")
        val task = col().add(
            hashMapOf<String, Any>(
                "fromUid" to user.uid,
                "fromName" to AuthRepository.displayName(),
                "fromEmail" to AuthRepository.email(),
                "text" to clean,
                "createdAt" to FieldValue.serverTimestamp(),
                "reply" to "",
                "status" to OPEN
            )
        )
        return withTimeoutOrNull(8_000L) { task.await() } != null
    }

    /** پیام‌های ارسالیِ خودِ کاربر (تازه‌ترین اول؛ مرتب‌سازی سمت کلاینت تا ایندکس ترکیبی لازم نشود). */
    suspend fun mine(): List<AdminMessage> {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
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
        val admin = AuthRepository.currentUser() ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val clean = text.trim().take(1000)
        if (clean.isEmpty()) throw IllegalArgumentException("متن پاسخ خالی است.")
        val ref = col().document(id)
        val toUid = ref.get().await().getString("fromUid").orEmpty()
        ref.update(
            mapOf<String, Any>(
                "reply" to clean,
                "repliedAt" to FieldValue.serverTimestamp(),
                "repliedBy" to admin.uid,
                "status" to REPLIED
            )
        ).await()
        if (toUid.isNotBlank()) {
            runCatching {
                NotificationRepository.create(
                    toUid, NotificationRepository.TYPE_ADMIN_REPLY,
                    "ادمین به پیام شما پاسخ داد", clean, id
                )
            }
        }
    }

    /** تعداد پیام‌های بدون پاسخ (برای پنل ادمین). */
    suspend fun openCount(): Long = Counts.of(col().whereEqualTo("status", OPEN))
}
