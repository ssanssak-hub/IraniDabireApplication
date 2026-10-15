package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
 * یک نظر. ساختار تخت: همهٔ نظرها در یک کالکشن‌اند؛ پاسخ‌ها parentId نظر سطح اول را دارند
 * و replyToName نام کسی است که مستقیماً به او پاسخ داده شده.
 */
data class WordComment(
    val id: String,
    val text: String,
    val author: String,
    val authorId: String,
    val at: Long,
    val parentId: String? = null,
    val replyToName: String? = null,
    val likeCount: Long = 0,
    val mineLiked: Boolean = false
)

/** لایک/دیزلایک، نظرها، پاسخ و لایک نظرها روی واژه‌های عمومی (words/{id}/votes و comments). */
object WordSocial {
    /** حداکثر نظرهایی که (سطح اول + پاسخ‌ها) خوانده می‌شود. */
    const val COMMENT_LIMIT = 50L

    private fun db() = FirebaseFirestore.getInstance()
    private fun word(id: String) = db().collection("words").document(id)
    private fun comment(wordId: String, id: String): DocumentReference =
        word(wordId).collection("comments").document(id)

    /** (لایک، دیزلایک، رأی من: 1 / -1 / 0) */
    suspend fun summary(wordId: String): Triple<Long, Long, Int> {
        val votes = word(wordId).collection("votes")
        val up = Counts.of(votes.whereEqualTo("v", 1))
        val down = Counts.of(votes.whereEqualTo("v", -1))
        val uid = AuthRepository.currentUser()?.uid
        val mine = if (uid == null) 0 else (votes.document(uid).get().await().getLong("v") ?: 0L).toInt()
        return Triple(up, down, mine)
    }

    /** رأی دوباره‌زدنِ همان مقدار آن را برمی‌دارد. */
    suspend fun vote(wordId: String, v: Int, current: Int) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val doc = word(wordId).collection("votes").document(uid)
        if (current == v) doc.delete().await() else doc.set(hashMapOf<String, Any>("v" to v)).await()
    }

    // ─────────────────────────────────────────────────────────────
    // نظرها
    // ─────────────────────────────────────────────────────────────

    /** تبدیل سند Firestore به WordComment (likeCount از فیلد denormalize شدهٔ سند؛ mineLiked جداگانه پر می‌شود). */
    fun parse(d: DocumentSnapshot): WordComment {
        // نظری که هنوز تأیید سرور نگرفته createdAt ندارد؛ ESTIMATE زمان تقریبی محلی می‌دهد.
        val at = try {
            d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
        return WordComment(
            id = d.id,
            text = d.getString("text") ?: "",
            author = d.getString("authorName") ?: "—",
            authorId = d.getString("authorId") ?: "",
            at = at,
            parentId = d.getString("parentId")?.takeIf { it.isNotBlank() },
            replyToName = d.getString("replyToName")?.takeIf { it.isNotBlank() },
            likeCount = (d.getLong("likeCount") ?: 0L).coerceAtLeast(0L),
            mineLiked = false
        )
    }

    /** همهٔ نظرها (سطح اول + پاسخ‌ها)، ۵۰ نظر آخر، تازه‌ترین اول؛ mineLiked برای کاربر واردشده پر می‌شود. */
    suspend fun comments(wordId: String): List<WordComment> {
        val snap = word(wordId).collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(COMMENT_LIMIT).get().await()
        val list = snap.documents.map { parse(it) }
        val liked = likedAmong(wordId, list.map { it.id })
        return list.map { it.copy(mineLiked = it.id in liked) }
    }

    /**
     * شنونده‌ی لحظه‌ای نظرها (Real-time). با هر تغییر، فهرست تازه را روی نخ اصلی می‌دهد.
     * ListenerRegistration را نگه دارید و در onDestroy با remove() ببندید.
     */
    fun listenComments(
        wordId: String,
        onData: (List<WordComment>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration =
        word(wordId).collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(COMMENT_LIMIT)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap != null) onData(snap.documents.map { parse(it) })
            }

    /**
     * افزودن نظر یا پاسخ.
     * @param parentId شناسهٔ نظر سطح اول (برای پاسخ؛ ساختار تخت)
     * @param replyToName نام نویسنده‌ای که مستقیم به او پاسخ می‌دهید
     * @param replyToId uid همان نویسنده (برای اعلان)؛ اگر null باشد نویسندهٔ نظر والد اعلان می‌گیرد
     */
    suspend fun addComment(
        wordId: String,
        text: String,
        parentId: String? = null,
        replyToName: String? = null,
        replyToId: String? = null
    ) {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val clean = text.trim().take(500)
        if (clean.isEmpty()) throw IllegalArgumentException("متن نظر خالی است.")
        val data = hashMapOf<String, Any>(
            "text" to clean,
            "authorId" to user.uid,
            "authorName" to AuthRepository.displayName(),
            "likeCount" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (!parentId.isNullOrBlank()) {
            data["parentId"] = parentId
            if (!replyToName.isNullOrBlank()) data["replyToName"] = replyToName.take(60)
        }
        word(wordId).collection("comments").add(data).await()

        // اعلان‌ها هرگز نباید ارسال نظر را ناموفق کنند.
        runCatching { notifyAfterComment(wordId, clean, parentId, replyToId, user.uid) }
    }

    private suspend fun notifyAfterComment(
        wordId: String,
        text: String,
        parentId: String?,
        replyToId: String?,
        myUid: String
    ) {
        val term = word(wordId).get().await().getString("term").orEmpty()
        val me = AuthRepository.displayName()
        val snippet = if (text.length > 120) text.take(120) + "…" else text
        if (!parentId.isNullOrBlank()) {
            // پاسخ → اعلان برای کسی که به او پاسخ داده‌اید (یا نویسندهٔ نظر والد)
            val target = replyToId?.takeIf { it.isNotBlank() }
                ?: comment(wordId, parentId).get().await().getString("authorId").orEmpty()
            if (target.isNotBlank() && target != myUid) {
                NotificationRepository.create(
                    target, NotificationRepository.TYPE_REPLY,
                    "$me به نظر شما پاسخ داد", "زیر واژهٔ «$term»: $snippet", wordId
                )
            }
        } else {
            // نظر تازهٔ سطح اول → اعلان برای سازندهٔ واژه
            val owner = word(wordId).get().await().getString("contributorId").orEmpty()
            if (owner.isNotBlank() && owner != myUid) {
                NotificationRepository.create(
                    owner, NotificationRepository.TYPE_COMMENT,
                    "نظر تازه زیر واژهٔ شما", "$me زیر «$term» نوشت: $snippet", wordId
                )
            }
        }
    }

    /** حذف نظر؛ ادمین پاسخ‌های آن را هم پاک می‌کند (نویسنده فقط نظر خودش را می‌تواند). */
    suspend fun deleteComment(wordId: String, id: String) {
        val admin = AuthRepository.isAdmin()
        comment(wordId, id).delete().await()
        if (admin) {
            runCatching {
                val replies = word(wordId).collection("comments").whereEqualTo("parentId", id).get().await()
                for (r in replies.documents) r.reference.delete().await()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // لایک نظرها: words/{wordId}/comments/{commentId}/likes/{uid}
    // ─────────────────────────────────────────────────────────────

    /**
     * لایک؛ در یک تراکنش سند likes/{uid} ساخته و likeCount سند نظر یکی زیاد می‌شود.
     * اگر قبلاً لایک شده باشد کاری نمی‌کند (پس شمارنده دوبار زیاد نمی‌شود).
     */
    suspend fun likeComment(wordId: String, commentId: String) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val cRef = comment(wordId, commentId)
        val lRef = cRef.collection("likes").document(uid)
        db().runTransaction { tx ->
            if (!tx.get(lRef).exists()) {
                tx.set(lRef, hashMapOf<String, Any>("uid" to uid, "createdAt" to FieldValue.serverTimestamp()))
                tx.update(cRef, "likeCount", FieldValue.increment(1))
            }
            null
        }.await()
    }

    /** برداشتن لایک (تراکنش؛ فقط اگر لایک وجود داشته باشد). */
    suspend fun unlikeComment(wordId: String, commentId: String) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val cRef = comment(wordId, commentId)
        val lRef = cRef.collection("likes").document(uid)
        db().runTransaction { tx ->
            if (tx.get(lRef).exists()) {
                tx.delete(lRef)
                tx.update(cRef, "likeCount", FieldValue.increment(-1))
            }
            null
        }.await()
    }

    /** شمارش دقیق لایک‌ها از زیرمجموعهٔ likes (Count query)؛ نمایش معمولاً از likeCount خود سند است. */
    suspend fun commentLikeCount(wordId: String, commentId: String): Long =
        Counts.of(comment(wordId, commentId).collection("likes"))

    suspend fun hasLikedComment(wordId: String, commentId: String): Boolean {
        val uid = AuthRepository.currentUser()?.uid ?: return false
        return comment(wordId, commentId).collection("likes").document(uid).get().await().exists()
    }

    /** از بین این نظرها، کدام‌ها را من لایک کرده‌ام (چند خواندن موازی). */
    suspend fun likedAmong(wordId: String, ids: Collection<String>): Set<String> {
        if (ids.isEmpty() || !AuthRepository.isSignedIn()) return emptySet()
        return coroutineScope {
            ids.map { id ->
                async { id to runSafely { hasLikedComment(wordId, id) }.getOrDefault(false) }
            }.awaitAll().filter { it.second }.map { it.first }.toSet()
        }
    }
}
