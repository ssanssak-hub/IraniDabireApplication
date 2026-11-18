package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.Query
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MessageEffects

/**
 * یک نظر. ساختار تخت: همهٔ نظرهای یک واژه در یک کالکشن‌اند؛ پاسخ‌ها parentId نظر سطح اول را دارند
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
    val mineLiked: Boolean = false,
    /** زمان آخرین ویرایش (۰ = ویرایش نشده). */
    val editedAt: Long = 0L,
    /** آیدی اختصاصی نویسنده (بدون @)؛ خالی = ثبت نشده. */
    val authorHandle: String = "",
    /** واژه‌ای که نظر زیر آن است (برای فهرست‌های سراسری نظرها). */
    val wordTerm: String = "",
    val wordFarsi: String = "",
    /** واکنش‌های ایموجی: uid ← ایموجی (هر کاربر یکی؛ ایموجی سفارشی/متحرک هم می‌تواند باشد). */
    val reactions: Map<String, String> = emptyMap(),
    /** افکت متحرک نظر (ایموجی؛ با لمس آن انیمیشن تمام‌صفحه پخش می‌شود)؛ خالی = بدون افکت. */
    val effect: String = ""
)

/**
 * «رشتهٔ گفتگوی» یک واژه.
 *  - واژه‌های عمومی (remote:…) مثل قبل در words/{id}/comments می‌مانند (legacy = true).
 *  - بقیهٔ واژه‌ها (دیکشنری برنامه، دیکشنری ساخته‌شده یا دانلودشده) کلید محتوایی دارند:
 *    wordThreads/{t_<sha1>}/comments؛ کلید از زبان + دبیره + واژهٔ نرمال‌شده ساخته می‌شود،
 *    پس یک واژه روی همهٔ دستگاه‌ها و در همهٔ دیکشنری‌ها یک گفتگوی مشترک دارد.
 */
data class WordThread(
    val key: String,
    val legacy: Boolean,
    val term: String = "",
    val farsi: String = "",
    val language: String = "",
    val script: String = ""
)

object WordThreads {
    private val KEY_RE = Regex("^t_[0-9a-f]{24}$")

    fun isThreadKey(k: String): Boolean = KEY_RE.matches(k)

    fun keyFor(language: String, script: String, term: String): String {
        val raw = language.trim().lowercase() + "|" + TextNormalizer.normalize(script) + "|" + TextNormalizer.normalize(term)
        val bytes = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = bytes.joinToString("") { String.format("%02x", it.toInt() and 0xff) }
        return "t_" + hex.take(24)
    }

    fun of(w: WordEntity): WordThread {
        val remote = w.remoteDocId()
        return if (remote != null) {
            WordThread(remote, true, w.term, w.farsi, w.language, w.script)
        } else {
            WordThread(keyFor(w.language, w.script, w.term), false, w.term, w.farsi, w.language, w.script)
        }
    }

    fun forKey(key: String, term: String = "", farsi: String = "", language: String = "", script: String = ""): WordThread =
        WordThread(key, !isThreadKey(key), term, farsi, language, script)
}

/** نظر + رشته‌ای که به آن تعلق دارد (برای فهرست‌های سراسری). */
data class FeedComment(val comment: WordComment, val thread: WordThread)

/** لایک/دیزلایک واژه‌های عمومی و نظرها/پاسخ/لایک/ویرایش/حذف نظرها برای همهٔ واژه‌ها. */
object WordSocial {
    /** حداکثر نظرهایی که (سطح اول + پاسخ‌ها) خوانده می‌شود. */
    const val COMMENT_LIMIT = 80L
    const val MAX_LEN = 500

    private fun db() = FirebaseFirestore.getInstance()
    private fun word(id: String) = db().collection("words").document(id)

    private fun commentsCol(t: WordThread): CollectionReference =
        if (t.legacy) word(t.key).collection("comments")
        else db().collection("wordThreads").document(t.key).collection("comments")

    private fun comment(t: WordThread, id: String): DocumentReference = commentsCol(t).document(id)

    // ─────────────────────────────────────────────────────────────
    // رأی (فقط واژه‌های عمومی)
    // ─────────────────────────────────────────────────────────────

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
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val doc = word(wordId).collection("votes").document(uid)
        if (current == v) doc.delete().await() else doc.set(hashMapOf<String, Any>("v" to v)).await()
    }

    // ─────────────────────────────────────────────────────────────
    // نظرها
    // ─────────────────────────────────────────────────────────────

    private fun ts(d: DocumentSnapshot, field: String): Long = try {
        d.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    /** تبدیل سند Firestore به WordComment (mineLiked جداگانه پر می‌شود). */
    fun parse(d: DocumentSnapshot): WordComment = WordComment(
        id = d.id,
        text = d.getString("text") ?: "",
        author = d.getString("authorName") ?: "—",
        authorId = d.getString("authorId") ?: "",
        at = ts(d, "createdAt"),
        parentId = d.getString("parentId")?.takeIf { it.isNotBlank() },
        replyToName = d.getString("replyToName")?.takeIf { it.isNotBlank() },
        likeCount = (d.getLong("likeCount") ?: 0L).coerceAtLeast(0L),
        mineLiked = false,
        editedAt = ts(d, "editedAt"),
        authorHandle = d.getString("authorHandle").orEmpty(),
        wordTerm = d.getString("wordTerm").orEmpty(),
        wordFarsi = d.getString("wordFarsi").orEmpty(),
        reactions = (d.get("reactions") as? Map<*, *>)?.entries
            ?.mapNotNull { e -> val k = e.key?.toString(); val v = e.value?.toString(); if (k == null || v == null) null else k to v }
            ?.toMap() ?: emptyMap(),
        effect = MessageEffects.sanitize(d.getString("effect"))
    )

    /** رشتهٔ یک سند نظر را از مسیرش می‌فهمد (words/{id}/comments یا wordThreads/{key}/comments). */
    fun threadOf(d: DocumentSnapshot): WordThread? {
        val owner = d.reference.parent.parent ?: return null
        val rootName = owner.parent.id
        return WordThread(
            key = owner.id,
            legacy = rootName == "words",
            term = d.getString("wordTerm").orEmpty(),
            farsi = d.getString("wordFarsi").orEmpty(),
            language = d.getString("wordLanguage").orEmpty(),
            script = d.getString("wordScript").orEmpty()
        )
    }

    /** اطلاعات رشته از سند wordThreads/{key} (برای بازکردن از اعلان). */
    suspend fun loadThread(key: String): WordThread? {
        val d = db().collection("wordThreads").document(key).get().await()
        if (!d.exists()) return null
        return WordThread(
            key, false,
            d.getString("term").orEmpty(), d.getString("farsi").orEmpty(),
            d.getString("language").orEmpty(), d.getString("script").orEmpty()
        )
    }

    /** شمارش نظرهای یک واژه (Count query). */
    suspend fun count(t: WordThread): Long = Counts.of(commentsCol(t))

    /**
     * شنونده‌ی لحظه‌ای نظرها (Real-time). با هر تغییر، فهرست تازه را روی نخ اصلی می‌دهد.
     * ListenerRegistration را نگه دارید و در onStop با remove() ببندید.
     */
    fun listenComments(
        t: WordThread,
        onData: (List<WordComment>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration =
        commentsCol(t)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(COMMENT_LIMIT)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap != null) onData(snap.documents.map { parse(it) })
            }

    /** تازه‌ترین نظرهای همهٔ واژه‌ها (collection group). */
    suspend fun recent(limit: Long = 60): List<FeedComment> {
        val snap = db().collectionGroup("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(limit).get().await()
        return snap.documents.mapNotNull { d -> threadOf(d)?.let { FeedComment(parse(d), it) } }
    }

    /** نظرهای خودم روی همهٔ واژه‌ها. */
    suspend fun myComments(limit: Long = 100): List<FeedComment> {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val snap = db().collectionGroup("comments")
            .whereEqualTo("authorId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(limit).get().await()
        return snap.documents.mapNotNull { d -> threadOf(d)?.let { FeedComment(parse(d), it) } }
    }

    /** سند رشته را (اگر نبود) می‌سازد تا اعلان‌ها و فهرست‌ها بتوانند واژه را بشناسند؛ شکستش مانع نظر نمی‌شود. */
    private suspend fun ensureThreadDoc(t: WordThread) {
        if (t.legacy) return
        runCatching {
            val ref = db().collection("wordThreads").document(t.key)
            if (!ref.get().await().exists()) {
                ref.set(
                    hashMapOf<String, Any>(
                        "term" to t.term.take(200),
                        "farsi" to t.farsi.take(300),
                        "language" to t.language.take(60),
                        "script" to t.script.take(60),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    /**
     * افزودن نظر یا پاسخ.
     * @param parentId شناسهٔ نظر سطح اول (برای پاسخ؛ ساختار تخت)
     * @param replyToName نام نویسنده‌ای که مستقیم به او پاسخ می‌دهید
     * @param replyToId uid همان نویسنده (برای اعلان)؛ اگر null باشد نویسندهٔ نظر والد اعلان می‌گیرد
     * @param effect افکت متحرک اختیاری (یک ایموجی)؛ نامعتبر یا خالی نادیده گرفته می‌شود
     */
    suspend fun addComment(
        t: WordThread,
        text: String,
        parentId: String? = null,
        replyToName: String? = null,
        replyToId: String? = null,
        effect: String = ""
    ) {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("متن نظر خالی است.", "The comment text is empty."))
        val data = hashMapOf<String, Any>(
            "text" to clean,
            "authorId" to user.uid,
            "authorName" to AuthRepository.displayName().take(60),
            "likeCount" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )
        MessageEffects.sanitize(effect).takeIf { it.isNotEmpty() }?.let { data["effect"] = it }
        // آیدی اختصاصی نویسنده (اگر هنوز نداشته باشد خودکار ساخته می‌شود)
        ProfileRepository.currentHandle().takeIf { it.isNotBlank() }?.let { data["authorHandle"] = it }
        if (!t.legacy) {
            ensureThreadDoc(t)
            data["wordTerm"] = t.term.take(200)
            if (t.farsi.isNotBlank()) data["wordFarsi"] = t.farsi.take(300)
            if (t.language.isNotBlank()) data["wordLanguage"] = t.language.take(60)
            if (t.script.isNotBlank()) data["wordScript"] = t.script.take(60)
        }
        if (!parentId.isNullOrBlank()) {
            data["parentId"] = parentId
            if (!replyToName.isNullOrBlank()) data["replyToName"] = replyToName.take(60)
        }
        commentsCol(t).add(data).await()

        // اعلان‌ها هرگز نباید ارسال نظر را ناموفق کنند.
        runCatching { notifyAfterComment(t, clean, parentId, replyToId, user.uid) }
    }

    private suspend fun notifyAfterComment(
        t: WordThread,
        text: String,
        parentId: String?,
        replyToId: String?,
        myUid: String
    ) {
        val term = t.term.ifBlank { if (t.legacy) word(t.key).get().await().getString("term").orEmpty() else "" }
        val me = AuthRepository.displayName()
        val snippet = if (text.length > 120) text.take(120) + "…" else text
        if (!parentId.isNullOrBlank()) {
            // پاسخ → اعلان برای کسی که به او پاسخ داده‌اید (یا نویسندهٔ نظر والد)
            val target = replyToId?.takeIf { it.isNotBlank() }
                ?: comment(t, parentId).get().await().getString("authorId").orEmpty()
            if (target.isNotBlank() && target != myUid) {
                NotificationRepository.create(
                    target, NotificationRepository.TYPE_REPLY,
                    AppLang.t("$me به نظر شما پاسخ داد", "$me replied to your comment"), AppLang.t("زیر واژهٔ «$term»: $snippet", "Under the word “$term”: $snippet"), t.key
                )
            }
        } else if (t.legacy) {
            // نظر تازهٔ سطح اول → اعلان برای سازندهٔ واژهٔ عمومی
            val owner = word(t.key).get().await().getString("contributorId").orEmpty()
            if (owner.isNotBlank() && owner != myUid) {
                NotificationRepository.create(
                    owner, NotificationRepository.TYPE_COMMENT,
                    AppLang.t("نظر تازه زیر واژهٔ شما", "A new comment under your word"), AppLang.t("$me زیر «$term» نوشت: $snippet", "$me wrote under “$term”: $snippet"), t.key
                )
            }
        }
    }

    /** ویرایش متن نظر خودم (قوانین Firestore فقط نویسنده را اجازه می‌دهند). */
    suspend fun editComment(t: WordThread, id: String, text: String) {
        AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("متن نظر خالی است.", "The comment text is empty."))
        comment(t, id).update(
            hashMapOf<String, Any>(
                "text" to clean,
                "editedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** حذف نظر؛ ادمین پاسخ‌های آن را هم پاک می‌کند (نویسنده فقط نظر خودش را می‌تواند). */
    suspend fun deleteComment(t: WordThread, id: String) {
        val admin = AuthRepository.isAdmin()
        comment(t, id).delete().await()
        if (admin) {
            runCatching {
                val replies = commentsCol(t).whereEqualTo("parentId", id).get().await()
                for (r in replies.documents) r.reference.delete().await()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // واکنش ایموجی به نظر: فیلد reactions.{uid} در خود سند نظر (مثل تالار)
    // ─────────────────────────────────────────────────────────────

    /** واکنش: دوباره زدنِ همان ایموجی ([current] = واکنش فعلی من) آن را برمی‌دارد. */
    suspend fun reactComment(t: WordThread, commentId: String, emoji: String, current: String?) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val ref = comment(t, commentId)
        if (current == emoji) ref.update("reactions.$uid", FieldValue.delete()).await()
        else ref.update("reactions.$uid", emoji).await()
    }

    // ─────────────────────────────────────────────────────────────
    // لایک نظرها: …/comments/{commentId}/likes/{uid}
    // ─────────────────────────────────────────────────────────────

    /** لایک؛ در یک تراکنش سند likes/{uid} ساخته و likeCount سند نظر یکی زیاد می‌شود. */
    suspend fun likeComment(t: WordThread, commentId: String) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val cRef = comment(t, commentId)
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
    suspend fun unlikeComment(t: WordThread, commentId: String) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val cRef = comment(t, commentId)
        val lRef = cRef.collection("likes").document(uid)
        db().runTransaction { tx ->
            if (tx.get(lRef).exists()) {
                tx.delete(lRef)
                tx.update(cRef, "likeCount", FieldValue.increment(-1))
            }
            null
        }.await()
    }

    suspend fun hasLikedComment(t: WordThread, commentId: String): Boolean {
        val uid = AuthRepository.currentUser()?.uid ?: return false
        return comment(t, commentId).collection("likes").document(uid).get().await().exists()
    }

    /** از بین این نظرها، کدام‌ها را من لایک کرده‌ام (چند خواندن موازی). */
    suspend fun likedAmong(t: WordThread, ids: Collection<String>): Set<String> {
        if (ids.isEmpty() || !AuthRepository.isSignedIn()) return emptySet()
        return coroutineScope {
            ids.map { id ->
                async { id to runSafely { hasLikedComment(t, id) }.getOrDefault(false) }
            }.awaitAll().filter { it.second }.map { it.first }.toSet()
        }
    }
}
