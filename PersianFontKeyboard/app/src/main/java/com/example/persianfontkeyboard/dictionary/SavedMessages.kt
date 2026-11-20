package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.AppLang
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

/**
 * یک «پیام ذخیره‌شده». kind = "own" (یادداشتی که خود کاربر نوشته) یا "forward" (فروارد از تالار عمومی).
 * فقط خود کاربر می‌بیند: users/{uid}/savedMessages/{id}.
 */
data class SavedMessage(
    val id: String,
    val text: String,
    val kind: String,
    val fromId: String,
    val fromName: String,
    val fromHandle: String,
    val fromEmoji: String,
    val fromColor: Int,
    val origId: String,
    /** زمان ارسال پیام اصلی در تالار (میلی‌ثانیه)؛ ۰ = نامشخص. */
    val origAt: Long,
    val at: Long,
    val editedAt: Long,
    /** هنوز به سرور نرسیده. */
    val pending: Boolean,
    /** پین‌شده در بالای «پیام‌های ذخیره‌شده». */
    val pinned: Boolean = false,
    val pinnedAt: Long = 0L
) {
    val isForward: Boolean get() = kind == SavedMessagesRepository.KIND_FORWARD
}

/** پیام‌های ذخیره‌شدهٔ من (چت خصوصی با خودم) + فروارد پیام‌های تالار عمومی. */
object SavedMessagesRepository {
    const val KIND_OWN = "own"
    const val KIND_FORWARD = "forward"
    const val MAX_LEN = 4000
    const val LIMIT = 500L

    private fun db() = FirebaseFirestore.getInstance()

    private fun uid(): String = AuthRepository.currentUser()?.uid
        ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))

    private fun col(uid: String): CollectionReference =
        db().collection("users").document(uid).collection("savedMessages")

    private fun ts(d: DocumentSnapshot, f: String): Long = try {
        d.getTimestamp(f, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    private fun parse(d: DocumentSnapshot): SavedMessage = SavedMessage(
        id = d.id,
        text = d.getString("text").orEmpty(),
        kind = d.getString("kind") ?: KIND_OWN,
        fromId = d.getString("fromId").orEmpty(),
        fromName = d.getString("fromName").orEmpty(),
        fromHandle = d.getString("fromHandle").orEmpty(),
        fromEmoji = d.getString("fromEmoji").orEmpty(),
        fromColor = (d.getLong("fromColor") ?: -1L).toInt(),
        origId = d.getString("origId").orEmpty(),
        origAt = d.getLong("origAt") ?: 0L,
        at = ts(d, "createdAt"),
        editedAt = ts(d, "editedAt"),
        pending = d.metadata.hasPendingWrites(),
        pinned = d.getBoolean("pinned") ?: false,
        pinnedAt = ts(d, "pinnedAt")
    )

    /** شنوندهٔ لحظه‌ای پیام‌های ذخیره‌شده (تازه‌ترین اول). */
    fun listen(onData: (List<SavedMessage>) -> Unit, onError: (Throwable) -> Unit): ListenerRegistration? {
        val u = AuthRepository.currentUser()?.uid ?: return null
        return col(u).orderBy("createdAt", Query.Direction.DESCENDING).limit(LIMIT)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap != null) onData(snap.documents.map { parse(it) })
            }
    }

    /** نوشتن یک یادداشت تازه برای خودم. */
    suspend fun addNote(text: String) {
        val u = uid()
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("پیام خالی است.", "The message is empty."))
        col(u).document().set(
            hashMapOf<String, Any>(
                "text" to clean,
                "kind" to KIND_OWN,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** فروارد یک پیام تالار عمومی به پیام‌های ذخیره‌شدهٔ من. */
    suspend fun forward(m: ChatMessage) {
        val u = uid()
        val clean = m.text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("پیام خالی است.", "The message is empty."))
        val data = hashMapOf<String, Any>(
            "text" to clean,
            "kind" to KIND_FORWARD,
            "fromId" to m.senderId.take(64),
            "fromName" to (if (m.isAi) "Claude" else m.senderName).take(60),
            "fromHandle" to m.senderHandle.take(20),
            "fromEmoji" to m.senderEmoji.take(8),
            "fromColor" to m.senderColor.toLong(),
            "origId" to m.id.take(40),
            "origAt" to m.at,
            "createdAt" to FieldValue.serverTimestamp()
        )
        col(u).document().set(data).await()
    }

    /** ویرایش متن (فقط یادداشت‌های خودم، نه فروارد). */
    suspend fun edit(id: String, text: String) {
        val u = uid()
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("پیام خالی است.", "The message is empty."))
        col(u).document(id).update(
            hashMapOf<String, Any>("text" to clean, "editedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    /** پین یا برداشتن پین (برای هر پیام ذخیره‌شده، چه یادداشت چه فروارد). */
    suspend fun setPinned(id: String, pin: Boolean) {
        val data: Map<String, Any> = if (pin) hashMapOf("pinned" to true, "pinnedAt" to FieldValue.serverTimestamp())
        else hashMapOf("pinned" to false, "pinnedAt" to FieldValue.delete())
        col(uid()).document(id).update(data).await()
    }

    suspend fun delete(id: String) {
        col(uid()).document(id).delete().await()
    }
}
