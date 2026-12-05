package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * تصحیح‌های ترجمهٔ مشترک: هر کاربر می‌تواند ترجمهٔ بهتری پیشنهاد کند (وضعیت pending)؛
 * پس از تأیید ادمین (approved) برای همهٔ کاربران، پیش از موتورهای دیگر، نمایش داده می‌شود.
 * مجموعهٔ Firestore: transFixes (قاعده‌ها در firebase/firestore.rules).
 */
object CommunityFixes {

    private const val COL = "transFixes"

    class Fix(val id: String, val src: String, val out: String, val from: String, val to: String, val note: String)

    private fun col() = FirebaseFirestore.getInstance().collection(COL)

    fun keyOf(src: String, from: String, to: String): String =
        "$from|$to|" + src.trim().replace(Regex("\\s+"), " ").lowercase().take(600)

    fun available(ctx: Context): Boolean =
        TranslateSettings.communityEnabled(ctx) && AuthRepository.isSignedIn() && TranslateHttp.isOnline(ctx)

    /** پیشنهاد یک ترجمهٔ بهتر؛ true = ثبت شد (در انتظار تأیید ادمین). */
    suspend fun propose(src: String, out: String, from: String, to: String, note: String = ""): Boolean {
        val user = AuthRepository.currentUser() ?: return false
        if (src.isBlank() || out.isBlank() || src.length > 600 || out.length > 2500) return false
        return try {
            col().add(
                hashMapOf(
                    "key" to keyOf(src, from, to),
                    "src" to src.trim(), "out" to out.trim(), "from" to from, "to" to to,
                    "note" to note.take(200), "proposerId" to user.uid, "status" to "pending",
                    "createdAt" to System.currentTimeMillis()
                )
            ).await()
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** ترجمهٔ تأییدشده برای این متن، یا null (با مهلت کوتاه تا ترجمه کند نشود). */
    suspend fun lookup(src: String, from: String, to: String): String? {
        if (src.length > 600) return null
        return try {
            withTimeoutOrNull(3500L) {
                val snap = col().whereEqualTo("key", keyOf(src, from, to)).whereEqualTo("status", "approved").limit(1).get().await()
                snap.documents.firstOrNull()?.getString("out")
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun pending(): List<Fix> = try {
        col().whereEqualTo("status", "pending").limit(100).get().await().documents.map {
            Fix(
                it.id, it.getString("src").orEmpty(), it.getString("out").orEmpty(),
                it.getString("from").orEmpty(), it.getString("to").orEmpty(), it.getString("note").orEmpty()
            )
        }
    } catch (_: Throwable) {
        emptyList()
    }

    suspend fun decide(id: String, approve: Boolean): Boolean = try {
        col().document(id).update("status", if (approve) "approved" else "rejected").await()
        true
    } catch (_: Throwable) {
        false
    }
}
