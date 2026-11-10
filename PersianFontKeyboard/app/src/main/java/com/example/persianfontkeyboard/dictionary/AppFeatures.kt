package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * کلیدهای سراسری برنامه که فقط «ادمین اصلی» عوض می‌کند: سند appConfig/features
 *   aiEnabled   = هوش مصنوعی (ترجمهٔ AI و Claude در تالار) برای همه
 *   chatEnabled = تالار گفتگو برای همه
 * اگر سند یا فیلدی نباشد، ویژگی روشن حساب می‌شود.
 *
 * محدودیت تالار برای یک کاربر خاص جداست: chatBans/{uid} با mode = mute (فقط خواندن) یا block (غیرفعال کامل).
 *
 * توجه: تالار با قوانین Firestore محافظت می‌شود، ولی هوش مصنوعی روی سرور Vercel اجرا می‌شود؛
 * خاموش شدن «واقعی» آن نیازمند بررسی همین کلید در سرور است (راهنما: firebase/FEATURES_SETUP.md).
 */
object AppFeatures {

    class State(val ai: Boolean, val chat: Boolean)

    enum class ChatAccess { OPEN, MUTED, BLOCKED, ALL_OFF }

    private const val TTL_MS = 60_000L
    private var cached: State? = null
    private var cachedAt = 0L

    private fun doc() = FirebaseFirestore.getInstance().collection("appConfig").document("features")

    /** وضعیت فعلی کلیدها (تا ۶۰ ثانیه کش). اگر خواندن نشد، آخرین مقدار یا «روشن». */
    suspend fun state(force: Boolean = false): State {
        val c = cached
        if (!force && c != null && System.currentTimeMillis() - cachedAt < TTL_MS) return c
        return try {
            val d = doc().get().await()
            State(d.getBoolean("aiEnabled") ?: true, d.getBoolean("chatEnabled") ?: true)
                .also { cached = it; cachedAt = System.currentTimeMillis() }
        } catch (_: Throwable) {
            c ?: State(ai = true, chat = true)
        }
    }

    suspend fun aiEnabled(): Boolean = state().ai

    /** ادمین اصلی = سند admins/{uid} با فیلد super = true (در کنسول Firebase ساخته می‌شود). */
    suspend fun isSuperAdmin(): Boolean {
        val uid = AuthRepository.currentUser()?.uid ?: return false
        return try {
            FirebaseFirestore.getInstance().collection("admins").document(uid).get().await()
                .getBoolean("super") == true
        } catch (_: Throwable) {
            false
        }
    }

    /** فقط ادمین اصلی (قوانین Firestore هم همین را می‌خواهند). null = بدون تغییر. */
    suspend fun set(ai: Boolean?, chat: Boolean?) {
        val me = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val data = hashMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp(), "updatedBy" to me)
        if (ai != null) data["aiEnabled"] = ai
        if (chat != null) data["chatEnabled"] = chat
        doc().set(data, SetOptions.merge()).await()
        cached = null
    }

    /** دسترسی این کاربر به تالار. ادمین‌ها را صدازننده جدا (OPEN) حساب کند. */
    suspend fun chatAccess(uid: String): ChatAccess {
        if (!state(force = true).chat) return ChatAccess.ALL_OFF
        return try {
            val d = FirebaseFirestore.getInstance().collection("chatBans").document(uid).get().await()
            when {
                !d.exists() -> ChatAccess.OPEN
                d.getString("mode") == "block" -> ChatAccess.BLOCKED
                else -> ChatAccess.MUTED
            }
        } catch (_: Throwable) {
            ChatAccess.OPEN
        }
    }
}
