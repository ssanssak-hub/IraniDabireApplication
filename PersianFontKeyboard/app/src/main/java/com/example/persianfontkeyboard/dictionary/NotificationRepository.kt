package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import com.example.persianfontkeyboard.AppLang

/** یک اعلان درون‌برنامه‌ای در صندوق ورودی کاربر. */
data class NotificationItem(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val relatedId: String,
    val read: Boolean,
    val createdAt: Long,
    val fromUid: String,
    val fromName: String
)

/**
 * صندوق ورودی: notifications/{userId}/items/{notifId}
 * بدون Cloud Functions کار می‌کند؛ نویسندهٔ رویداد (پاسخ به نظر، تأیید واژه، پاسخ ادمین)
 * خودش سند را برای گیرنده می‌نویسد و قوانین Firestore جلوی جعل فرستنده را می‌گیرند.
 */
object NotificationRepository {
    const val TYPE_REPLY = "reply"              // پاسخ به نظر شما
    const val TYPE_COMMENT = "comment"          // نظر تازه زیر واژهٔ شما
    const val TYPE_WORD_REVIEW = "word_review"  // نتیجهٔ بررسی واژه
    const val TYPE_ADMIN_REPLY = "admin_reply"  // پاسخ ادمین به پیام شما
    const val TYPE_ADMIN_MESSAGE = "admin_message" // پیام مستقیم ادمین به شما
    const val TYPE_CHAT_REPLY = "chat_reply"       // پاسخ به پیام شما در تالار
    const val TYPE_CHAT_MENTION = "chat_mention"   // نام‌بردن شما (@آیدی) در تالار

    private fun items(userId: String) =
        FirebaseFirestore.getInstance().collection("notifications").document(userId).collection("items")

    private fun parse(d: DocumentSnapshot): NotificationItem {
        val at = try {
            d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
        return NotificationItem(
            id = d.id,
            type = d.getString("type") ?: "",
            title = d.getString("title") ?: "",
            body = d.getString("body") ?: "",
            relatedId = d.getString("relatedId") ?: "",
            read = d.getBoolean("read") ?: false,
            createdAt = at,
            fromUid = d.getString("fromUid") ?: "",
            fromName = d.getString("fromName") ?: ""
        )
    }

    /**
     * ساخت اعلان برای userId (فرستنده = کاربر فعلی). برای خودِ کاربر ساخته نمی‌شود.
     * [docId]: شناسهٔ ثابت سند (برای نام‌بردن در تالار، تا برای یک پیام دوبار ساخته نشود).
     */
    suspend fun create(userId: String, type: String, title: String, body: String, relatedId: String, docId: String? = null) {
        val me = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        if (userId.isBlank() || userId == me.uid) return
        val ok = withTimeoutOrNull(10_000L) {
            val db = FirebaseFirestore.getInstance()
            val batch = db.batch()
            batch.set(
                db.collection("notifLimits").document(me.uid).collection("to").document(userId),
                mapOf<String, Any>("at" to FieldValue.serverTimestamp())
            )
            batch.set(
                if (docId == null) items(userId).document() else items(userId).document(docId),
                hashMapOf<String, Any>(
                    "type" to type,
                    "title" to title.take(120),
                    "body" to body.take(400),
                    "relatedId" to relatedId,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "fromUid" to me.uid,
                    "fromName" to AuthRepository.displayName().take(60)
                )
            )
            batch.commit().await()
            true
        }
        if (ok == null) throw java.io.IOException(AppLang.t("اتصال اینترنت ضعیف یا قطع است.", "The internet connection is weak or lost."))
    }

    /** تازه‌ترین‌ها اول (حداکثر ۱۰۰ مورد). */
    suspend fun list(userId: String): List<NotificationItem> {
        val snap = items(userId).orderBy("createdAt", Query.Direction.DESCENDING).limit(100).get().await()
        return snap.documents.map { parse(it) }
    }

    suspend fun markRead(userId: String, notifId: String) {
        items(userId).document(notifId).update("read", true).await()
    }

    suspend fun markAllRead(userId: String) {
        val snap = items(userId).whereEqualTo("read", false).limit(400).get().await()
        if (snap.isEmpty) return
        val batch = FirebaseFirestore.getInstance().batch()
        for (d in snap.documents) batch.update(d.reference, "read", true)
        batch.commit().await()
    }

    suspend fun delete(userId: String, notifId: String) {
        items(userId).document(notifId).delete().await()
    }

    /** حذف چند پیام صندوق ورودی با شناسه. */
    suspend fun deleteMany(userId: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val db = FirebaseFirestore.getInstance()
        for (part in ids.toList().chunked(400)) {
            val batch = db.batch()
            for (id in part) batch.delete(items(userId).document(id))
            batch.commit().await()
        }
    }

    /** حذف همهٔ پیام‌های صندوق ورودی (نه فقط ۱۰۰ موردِ نمایش‌داده‌شده). */
    suspend fun deleteAll(userId: String): Int {
        val db = FirebaseFirestore.getInstance()
        var total = 0
        while (true) {
            val snap = items(userId).limit(400).get().await()
            if (snap.isEmpty) break
            val batch = db.batch()
            for (d in snap.documents) batch.delete(d.reference)
            batch.commit().await()
            total += snap.size()
            if (snap.size() < 400) break
        }
        return total
    }

    suspend fun unreadCount(userId: String): Long = Counts.of(items(userId).whereEqualTo("read", false))
}
