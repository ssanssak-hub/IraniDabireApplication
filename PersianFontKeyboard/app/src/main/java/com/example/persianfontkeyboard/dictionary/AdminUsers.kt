package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * مدیریت حساب‌ها توسط ادمین.
 *
 * مسیر اصلی: سرور Vercel (Firebase Admin SDK) با توکن ورود ادمین صدا زده می‌شود:
 *  - disable-user: ورود Firebase کاربر همان لحظه بسته/باز می‌شود (و فیلد users/{uid}.disabled هماهنگ می‌شود).
 *  - delete-user: رکورد ورود، پروفایل، پشتیبان‌ها، صندوق ورودی و ردیف جدول مشارکت‌کنندگان کاملاً پاک می‌شود.
 *
 * مسیر پشتیبان (فقط اگر سرور در دسترس نبود یا خطای ۵xx/۴۰۴ داد): همان روش قبلی فقط با Firestore؛
 *  - غیرفعال‌سازی: users/{uid}.disabled = true و قوانین Firestore نوشتن کاربر را رد می‌کنند.
 *  - حذف: سنگ‌قبر deletedAccounts/{uid}؛ برنامهٔ خودِ کاربر دفعهٔ بعد حسابش را کامل پاک می‌کند.
 */
object AdminUsers {
    private const val BATCH_USERS = 150   // هر کاربر تا ۳ عملیات؛ سقف هر batch برابر ۵۰۰ است

    private fun db() = FirebaseFirestore.getInstance()

    private fun adminUid(): String =
        AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")

    /**
     * توکن ورود ادمین. عمداً forceRefresh=false: با true هر بار یک درخواست جدا به سرور توکن گوگل
     * (securetoken) زده می‌شد که روی بعضی شبکه‌ها خطای «An internal error has occurred [Json c...]» می‌داد.
     * توکن کش‌شده تا یک ساعت معتبر است و Firebase خودش در صورت انقضا تمدیدش می‌کند.
     * اگر توکن گرفته نشد null برمی‌گرداند تا مسیر پشتیبان (Firestore) استفاده شود.
     */
    private suspend fun idTokenOrNull(): String? =
        try {
            AuthRepository.currentUser()?.getIdToken(false)?.await()?.token
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** فقط وقتی به مسیر پشتیبان می‌رویم که مشکل از دسترس‌نبودن سرور باشد، نه رد شدن درخواست. */
    private fun shouldFallback(e: EmailServer.ServerException) =
        e.code == 0 || e.code == 404 || e.code >= 500

    /** فعال/غیرفعال‌کردن چند حساب. حساب خودِ ادمین نادیده گرفته می‌شود. */
    suspend fun setDisabled(uids: Collection<String>, disabled: Boolean) {
        val me = adminUid()
        val targets = uids.filter { it != me }
        if (targets.isEmpty()) return
        val token = idTokenOrNull()

        val fallback = ArrayList<String>()
        for (uid in targets) {
            if (token == null) { fallback.add(uid); continue }
            try {
                EmailServer.disableUser(token, uid, disabled)
            } catch (e: EmailServer.ServerException) {
                if (shouldFallback(e)) fallback.add(uid) else throw IllegalStateException(e.message)
            }
        }
        if (fallback.isNotEmpty()) setDisabledFirestoreOnly(fallback, disabled, me)
    }

    private suspend fun setDisabledFirestoreOnly(uids: List<String>, disabled: Boolean, me: String) {
        for (part in uids.chunked(400)) {
            val batch = db().batch()
            for (uid in part) {
                val ref = db().collection("users").document(uid)
                if (disabled) {
                    batch.update(
                        ref,
                        mapOf<String, Any>(
                            "disabled" to true,
                            "disabledAt" to FieldValue.serverTimestamp(),
                            "disabledBy" to me
                        )
                    )
                } else {
                    batch.update(
                        ref,
                        mapOf<String, Any>(
                            "disabled" to false,
                            "disabledAt" to FieldValue.delete(),
                            "disabledBy" to FieldValue.delete()
                        )
                    )
                }
            }
            batch.commit().await()
        }
    }

    /** حذف چند حساب. حساب خودِ ادمین نادیده گرفته می‌شود. تعداد واقعاً حذف‌شده‌ها را برمی‌گرداند. */
    suspend fun deleteAccounts(users: Collection<Pair<String, Map<String, Any>>>): Int {
        val me = adminUid()
        val targets = users.filter { it.first != me }
        if (targets.isEmpty()) return 0
        val token = idTokenOrNull()

        val fallback = ArrayList<Pair<String, Map<String, Any>>>()
        for ((uid, info) in targets) {
            if (token == null) { fallback.add(uid to info); continue }
            try {
                EmailServer.deleteUser(
                    token, uid,
                    (info["username"] ?: "").toString(),
                    (info["email"] ?: "").toString()
                )
            } catch (e: EmailServer.ServerException) {
                if (shouldFallback(e)) fallback.add(uid to info) else throw IllegalStateException(e.message)
            }
        }
        if (fallback.isNotEmpty()) deleteFirestoreOnly(fallback, me)
        return targets.size
    }

    private suspend fun deleteFirestoreOnly(
        targets: List<Pair<String, Map<String, Any>>>, me: String
    ) {
        for (part in targets.chunked(BATCH_USERS)) {
            val batch = db().batch()
            for ((uid, info) in part) {
                batch.set(
                    db().collection("deletedAccounts").document(uid),
                    hashMapOf<String, Any>(
                        "uid" to uid,
                        "username" to (info["username"] ?: ""),
                        "email" to (info["email"] ?: ""),
                        "deletedAt" to FieldValue.serverTimestamp(),
                        "deletedBy" to me
                    )
                )
                batch.delete(db().collection("users").document(uid))
                batch.delete(db().collection("contributors").document(uid))
            }
            batch.commit().await()
        }
    }
}
