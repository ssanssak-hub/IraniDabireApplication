package com.example.persianfontkeyboard.handwriting

import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import com.example.persianfontkeyboard.AppLang

/**
 * دست‌خط‌ها در فایربیس (مجموعهٔ handwritings).
 * کاربر عادی → pending (ادمین تأیید می‌کند)، ادمین/مشارکت‌کنندهٔ مورداعتماد → approved.
 * شناسهٔ سند = شناسهٔ دست‌خط محلی؛ پس ارسال دوباره هیچ‌وقت سند تکراری نمی‌سازد.
 */
object HandwritingRemote {

    private const val COL = "handwritings"
    private fun db() = FirebaseFirestore.getInstance()

    private fun str(d: DocumentSnapshot, f: String) = d.getString(f).orEmpty()

    private fun millis(d: DocumentSnapshot, f: String): Long =
        d.getTimestamp(f)?.toDate()?.time ?: System.currentTimeMillis()

    private fun fromDoc(d: DocumentSnapshot): HandwritingEntity? {
        val data = str(d, "data")
        val term = str(d, "term")
        if (data.isBlank() || term.isBlank()) return null
        return HandwritingEntity(
            id = d.id,
            termKey = str(d, "termKey").ifBlank { WordForms.termKey(term) },
            term = term,
            language = str(d, "language"),
            script = str(d, "script"),
            farsi = str(d, "farsi"),
            phonetic = str(d, "phonetic"),
            phonemic = str(d, "phonemic"),
            latinWriting = str(d, "latinWriting"),
            arabicWriting = str(d, "arabicWriting"),
            iranianWriting = str(d, "iranianWriting"),
            dictionaryName = str(d, "dictionaryName"),
            data = data,
            authorName = str(d, "authorName"),
            origin = HwOrigin.CLOUD,
            cloudId = d.id,
            cloudStatus = str(d, "status"),
            createdAt = millis(d, "createdAt"),
            updatedAt = millis(d, "updatedAt")
        )
    }

    /** ارسال دست‌خط؛ وضعیت نهایی (pending / approved) را برمی‌گرداند. */
    suspend fun submit(h: HandwritingEntity): String {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val admin = AuthRepository.isAdmin()
        val trusted = admin || AuthRepository.role() == "contributor"
        val status = if (trusted) "approved" else "pending"
        val map = hashMapOf<String, Any>(
            "termKey" to h.termKey,
            "term" to h.term,
            "language" to (LanguageCatalog.find(h.language)?.let { LanguageCatalog.label(it.id) } ?: h.language),
            "script" to h.script,
            "farsi" to h.farsi,
            "phonetic" to h.phonetic,
            "phonemic" to h.phonemic,
            "latinWriting" to h.latinWriting,
            "arabicWriting" to h.arabicWriting,
            "iranianWriting" to h.iranianWriting,
            "dictionaryName" to h.dictionaryName,
            "data" to h.data,
            "authorId" to user.uid,
            "authorName" to AuthRepository.displayName(),
            "status" to status,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val ref = db().collection(COL).document(h.id)
        val ok = withTimeoutOrNull(12_000L) {
            ref.set(map).await()
            true
        }
        if (ok == null) throw IOException(AppLang.t("اتصال اینترنت ضعیف یا قطع است.", "The internet connection is weak or lost."))
        return status
    }

    /** دست‌خط‌های تأییدشدهٔ یک واژه (برای دریافت و نمایش به همهٔ کاربران). */
    suspend fun approvedFor(termKey: String, limit: Long = 5): List<HandwritingEntity> {
        if (termKey.isBlank()) return emptyList()
        val snap = db().collection(COL)
            .whereEqualTo("termKey", termKey)
            .whereEqualTo("status", "approved")
            .limit(limit)
            .get().await()
        return snap.documents.mapNotNull { fromDoc(it) }
    }

    /** دستهٔ دست‌خط‌های تأییدشده (برای تطبیق شکلِ نوشته‌شده با دست‌خط‌های موجود؛ بعد روی گوشی کش می‌شود). */
    suspend fun approvedBatch(limit: Long = 200): List<HandwritingEntity> {
        val snap = db().collection(COL)
            .whereEqualTo("status", "approved")
            .limit(limit)
            .get().await()
        return snap.documents.mapNotNull { fromDoc(it) }
    }

    /** دست‌خط‌های ارسال‌شدهٔ خودِ کاربر و وضعیت هرکدام. */
    suspend fun mine(limit: Long = 100): List<HandwritingEntity> {
        val uid = AuthRepository.currentUser()?.uid ?: return emptyList()
        val snap = db().collection(COL).whereEqualTo("authorId", uid).limit(limit).get().await()
        return snap.documents.mapNotNull { fromDoc(it) }
    }

    /** فقط ادمین: صف در انتظار تأیید. */
    suspend fun pending(limit: Long = 50): List<HandwritingEntity> {
        val snap = db().collection(COL).whereEqualTo("status", "pending").limit(limit).get().await()
        return snap.documents.mapNotNull { fromDoc(it) }
    }

    /** فقط ادمین: تأیید یا رد. */
    suspend fun setStatus(docId: String, status: String) {
        db().collection(COL).document(docId).update(
            mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun delete(docId: String) {
        db().collection(COL).document(docId).delete().await()
    }
}
