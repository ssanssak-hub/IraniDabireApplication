package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * مدیریت حساب‌ها توسط ادمین (بدون Cloud Functions و بدون Admin SDK).
 *
 * غیرفعال‌سازی: users/{uid}.disabled = true. قوانین Firestore نوشتن‌های کاربرِ غیرفعال را
 * رد می‌کنند و برنامه هنگام ورود/باز کردن صفحهٔ حساب او را خارج می‌کند.
 *
 * حذف: سند users/{uid} و ردیف جدول مشارکت‌کنندگان پاک می‌شود و یک «سنگ‌قبر»
 * deletedAccounts/{uid} ساخته می‌شود. چون حذف رکورد Firebase Auth یک کاربر دیگر فقط با
 * Admin SDK ممکن است، خودِ برنامهٔ آن کاربر دفعهٔ بعد که باز شد/وارد شد حسابش را کامل پاک می‌کند
 * (همان مسیر «حذف حساب» + پشتیبان‌ها و صندوق ورودی) و تا آن زمان قوانین جلوی هر نوشتنش را می‌گیرند.
 */
object AdminUsers {
    private const val BATCH_USERS = 150   // هر کاربر تا ۳ عملیات؛ سقف هر batch برابر ۵۰۰ است

    private fun db() = FirebaseFirestore.getInstance()

    private fun adminUid(): String =
        AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")

    /** فعال/غیرفعال‌کردن چند حساب. حساب خودِ ادمین نادیده گرفته می‌شود. */
    suspend fun setDisabled(uids: Collection<String>, disabled: Boolean) {
        val me = adminUid()
        val targets = uids.filter { it != me }
        for (part in targets.chunked(400)) {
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
        return targets.size
    }
}
