package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MessageEffects

/** یک پیام تالار. type = text (کاربر) یا ai (Claude؛ فقط سرور می‌نویسد). */
data class ChatMessage(
    val id: String,
    val text: String,
    val senderId: String,
    val senderName: String,
    val senderHandle: String,
    val senderEmoji: String,
    val senderColor: Int,
    val at: Long,
    val editedAt: Long,
    val replyToId: String?,
    val replyToName: String?,
    val replyToText: String?,
    val type: String,
    val askerId: String,
    /** واکنش «ثابت» هر کاربر: uid ← ایموجی/استیکر. */
    val reactions: Map<String, String>,
    /** هنوز به سرور نرسیده (ارسال در جریان است). */
    val pending: Boolean,
    /** افکت متحرک پیام (ایموجی؛ با لمس آن انیمیشن تمام‌صفحه پخش می‌شود)؛ خالی = بدون افکت. */
    val effect: String = "",
    /** واکنش «متحرک» هر کاربر (جدا از واکنش ثابت؛ هر کاربر می‌تواند هر دو را بزند): uid ← ایموجی/استیکر متحرک. */
    val reactionsAnim: Map<String, String> = emptyMap(),
    /** شناسهٔ نویسندهٔ پیامی که این پیام به آن پاسخ می‌دهد (برای اعلانِ «پاسخ به پیام شما»). */
    val replyToSenderId: String? = null
) {
    val isAi: Boolean get() = type == "ai"
}

class SentMessage(val id: String, val askClaude: Boolean)

/** پیام پین‌شدهٔ تالار (نسخهٔ کوتاه‌شده از پیام؛ فقط ادمین پین می‌کند و برای همه دیده می‌شود). */
data class PinnedMessage(
    val id: String,
    val text: String,
    val senderName: String,
    val senderHandle: String,
    val at: Long,
    val pinnedAt: Long
)

/** تالار گفتگوی عمومی: chatRooms/public/messages/{id}. */
object ChatRepository {
    const val ROOM = "public"
    const val MAX_LEN = 1000
    const val PAGE = 60L
    const val OLDER_PAGE = 40L
    /** اندازهٔ پنجرهٔ شنوندهٔ اعلان پس‌زمینه. */
    const val NOTIFY_WINDOW = 30L
    val REACTIONS = listOf("👍", "❤️", "😂", "😮", "🙏", "👏")
    val MENTION_RE = Regex("@([a-z][a-z0-9_]{2,19})")

    private fun db() = FirebaseFirestore.getInstance()
    private fun col(): CollectionReference = db().collection("chatRooms").document(ROOM).collection("messages")

    @Volatile
    private var meCache: Pair<String, UserProfile?>? = null

    private fun ts(d: DocumentSnapshot, f: String): Long = try {
        d.getTimestamp(f, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    fun parse(d: DocumentSnapshot): ChatMessage = ChatMessage(
        id = d.id,
        text = d.getString("text").orEmpty(),
        senderId = d.getString("senderId").orEmpty(),
        senderName = d.getString("senderName") ?: "—",
        senderHandle = d.getString("senderHandle").orEmpty(),
        senderEmoji = d.getString("senderEmoji").orEmpty(),
        senderColor = (d.getLong("senderColor") ?: -1L).toInt(),
        at = ts(d, "createdAt"),
        editedAt = ts(d, "editedAt"),
        replyToId = d.getString("replyToId")?.takeIf { it.isNotBlank() },
        replyToName = d.getString("replyToName")?.takeIf { it.isNotBlank() },
        replyToText = d.getString("replyToText")?.takeIf { it.isNotBlank() },
        type = d.getString("type") ?: "text",
        askerId = d.getString("askerId").orEmpty(),
        reactions = (d.get("reactions") as? Map<*, *>)?.entries
            ?.mapNotNull { e -> val k = e.key?.toString(); val v = e.value?.toString(); if (k == null || v == null) null else k to v }
            ?.toMap() ?: emptyMap(),
        pending = d.metadata.hasPendingWrites(),
        effect = MessageEffects.sanitize(d.getString("effect")),
        reactionsAnim = (d.get("reactionsAnim") as? Map<*, *>)?.entries
            ?.mapNotNull { e -> val k = e.key?.toString(); val v = e.value?.toString(); if (k == null || v == null) null else k to v }
            ?.toMap() ?: emptyMap(),
        replyToSenderId = d.getString("replyToSenderId")?.takeIf { it.isNotBlank() }
    )

    /** شنوندهٔ لحظه‌ای تازه‌ترین پیام‌ها (تازه‌ترین اول). */
    fun listen(onData: (List<ChatMessage>) -> Unit, onError: (Throwable) -> Unit): ListenerRegistration =
        col().orderBy("createdAt", Query.Direction.DESCENDING).limit(PAGE)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap != null) onData(snap.documents.map { parse(it) })
            }

    /**
     * شنوندهٔ سبک برای اعلان‌های پس‌زمینه: [onSnapshot] هر بار کل پنجرهٔ اخیر و فقط پیام‌های تازه‌اضافه‌شده را می‌دهد.
     * اولین تصویر (پایهٔ مقایسه) هرگز «تازه» حساب نمی‌شود؛ پیام‌های هنوز-در-راهِ خودِ این گوشی هم نادیده گرفته می‌شوند.
     */
    fun listenNew(
        onSnapshot: (all: List<ChatMessage>, added: List<ChatMessage>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        var first = true
        return col().orderBy("createdAt", Query.Direction.DESCENDING).limit(NOTIFY_WINDOW)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val all = snap.documents.map { parse(it) }
                if (first) {
                    first = false
                    onSnapshot(all, emptyList())
                    return@addSnapshotListener
                }
                val added = snap.documentChanges
                    .filter { it.type == DocumentChange.Type.ADDED && !it.document.metadata.hasPendingWrites() }
                    .map { parse(it.document) }
                onSnapshot(all, added)
            }
    }

    /** پیام‌های قدیمی‌تر از زمان داده‌شده (تازه‌ترین اول). */
    suspend fun loadOlder(beforeMs: Long): List<ChatMessage> {
        val snap = col().orderBy("createdAt", Query.Direction.DESCENDING)
            .whereLessThan("createdAt", Timestamp(Date(beforeMs)))
            .limit(OLDER_PAGE).get().await()
        return snap.documents.map { parse(it) }
    }

    // ─── پین پیام‌ها: chatRooms/public/pins/{messageId} (فقط ادمین می‌نویسد) ───
    const val MAX_PINS = 5L
    const val PIN_SNIPPET = 300

    private fun pinsCol(): CollectionReference = db().collection("chatRooms").document(ROOM).collection("pins")

    /** شنوندهٔ لحظه‌ای پیام‌های پین‌شده (تازه‌ترین پین اول). */
    fun listenPins(onData: (List<PinnedMessage>) -> Unit, onError: (Throwable) -> Unit): ListenerRegistration =
        pinsCol().orderBy("pinnedAt", Query.Direction.DESCENDING).limit(MAX_PINS)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap != null) onData(snap.documents.map { d ->
                    PinnedMessage(
                        id = d.id,
                        text = d.getString("text").orEmpty(),
                        senderName = d.getString("senderName") ?: "—",
                        senderHandle = d.getString("senderHandle").orEmpty(),
                        at = d.getLong("at") ?: 0L,
                        pinnedAt = ts(d, "pinnedAt")
                    )
                })
            }

    /** فقط ادمین (قوانین Firestore). */
    suspend fun pin(m: ChatMessage) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        pinsCol().document(m.id).set(
            hashMapOf<String, Any>(
                "text" to m.text.take(PIN_SNIPPET),
                "senderName" to (if (m.isAi) "Claude" else m.senderName).take(60),
                "senderHandle" to m.senderHandle.take(20),
                "at" to m.at,
                "pinnedBy" to uid,
                "pinnedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun unpin(id: String) {
        pinsCol().document(id).delete().await()
    }

    fun mentionsClaude(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("@claude") || t.contains(AppLang.t("@کلود", "@claude"))
    }

    private suspend fun me(uid: String): UserProfile? {
        meCache?.let { if (it.first == uid) return it.second }
        val p = runCatching { ProfileRepository.publicByUid(uid) }.getOrNull()
        meCache = uid to p
        return p
    }

    suspend fun isBanned(uid: String): Boolean =
        runCatching { db().collection("chatBans").document(uid).get().await().exists() }.getOrDefault(false)

    /**
     * ارسال پیام (ممکن است پاسخ به یک پیام باشد). اگر Claude صدا زده شده (@claude، کلید 🤖 یا پاسخ به پیام Claude)
     * askClaude = true برمی‌گردد و صفحه باید [ChatAi.ask] را صدا بزند.
     * [effect]: افکت متحرک اختیاری (یک ایموجی)؛ نامعتبر یا خالی نادیده گرفته می‌شود.
     */
    suspend fun send(text: String, reply: ChatMessage?, askClaude: Boolean, effect: String = ""): SentMessage {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("پیام خالی است.", "The message is empty."))
        val handle = ProfileRepository.currentHandle()
        val profile = me(user.uid)
        val ask = askClaude || mentionsClaude(clean) || reply?.isAi == true

        val data = hashMapOf<String, Any>(
            "text" to clean,
            "senderId" to user.uid,
            "senderName" to AuthRepository.displayName().take(60),
            "senderHandle" to handle,
            "type" to "text",
            "createdAt" to FieldValue.serverTimestamp()
        )
        profile?.let {
            if (it.emoji.isNotBlank()) data["senderEmoji"] = it.emoji
            data["senderColor"] = it.color.toLong()
        }
        if (ask) data["askClaude"] = true
        MessageEffects.sanitize(effect).takeIf { it.isNotEmpty() }?.let { data["effect"] = it }
        if (reply != null) {
            data["replyToId"] = reply.id
            data["replyToName"] = reply.senderName.take(60)
            data["replyToText"] = reply.text.take(160)
            if (!reply.isAi && reply.senderId.isNotBlank() && reply.senderId.length <= 64) data["replyToSenderId"] = reply.senderId
        }
        val ref = col().document()
        ref.set(data).await()
        runCatching { notifyAfterSend(clean, reply, user.uid, ref.id) }
        return SentMessage(ref.id, ask)
    }

    private suspend fun notifyAfterSend(text: String, reply: ChatMessage?, myUid: String, msgId: String) {
        val me = AuthRepository.displayName()
        // ایموجی و خط‌های باستانی دو نویسهٔ UTF-16 هستند؛ از وسط نصف نشوند (قانون Firestore متن را تطبیق می‌دهد)
        val cut = if (text.length > 120 && Character.isHighSurrogate(text[119])) 119 else 120
        val snippet = if (text.length > cut) text.take(cut) + "…" else text
        val notified = HashSet<String>()
        if (reply != null && !reply.isAi && reply.senderId.isNotBlank() && reply.senderId != myUid) {
            notified += reply.senderId
            NotificationRepository.create(
                reply.senderId, NotificationRepository.TYPE_CHAT_REPLY,
                AppLang.t("$me در تالار به پیام شما پاسخ داد", "$me replied to your message in the forum"), snippet, "chat:${reply.id}"
            )
        }
        val handles = MENTION_RE.findAll(text).map { it.groupValues[1] }.filter { it != "claude" }.distinct().take(3).toList()
        for (h in handles) {
            val uid = runCatching { ProfileRepository.uidForHandle(h) }.getOrNull() ?: continue
            if (uid == myUid || uid in notified) continue
            notified += uid
            NotificationRepository.create(
                uid, NotificationRepository.TYPE_CHAT_MENTION,
                AppLang.t("$me در تالار شما را نام برد", "$me mentioned you in the forum"), snippet,
                "chat:mention:$msgId", "mention_$msgId"
            )
        }
    }

    suspend fun edit(id: String, text: String) {
        AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val clean = text.trim().take(MAX_LEN)
        if (clean.isEmpty()) throw IllegalArgumentException(AppLang.t("پیام خالی است.", "The message is empty."))
        col().document(id).update(
            hashMapOf<String, Any>("text" to clean, "editedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun delete(id: String) {
        col().document(id).delete().await()
    }

    /**
     * واکنش: دوباره زدنِ همان ایموجی آن را برمی‌دارد.
     * هر کاربر روی هر پیام تا دو واکنش دارد: یکی «ثابت» (فیلد reactions) و یکی «متحرک» (فیلد reactionsAnim)؛
     * [animated] تعیین می‌کند کدام جایگاه عوض شود و جایگاه دیگر دست‌نخورده می‌ماند.
     */
    suspend fun react(m: ChatMessage, emoji: String, animated: Boolean = false) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val ref = col().document(m.id)
        val field = if (animated) "reactionsAnim" else "reactions"
        val current = (if (animated) m.reactionsAnim else m.reactions)[uid]
        if (current == emoji) ref.update("$field.$uid", FieldValue.delete()).await()
        else ref.update("$field.$uid", emoji).await()
    }

    /**
     * نمایهٔ عمومی چند کاربر (برای «لیست واکنش‌دهنده‌ها»)؛ همزمان و با سقف [max] نفر.
     * کاربری که نمایه ندارد با null می‌آید.
     */
    suspend fun profilesOf(uids: Collection<String>, max: Int = 120): Map<String, UserProfile?> = coroutineScope {
        uids.distinct().take(max)
            .map { u -> async { u to runCatching { ProfileRepository.publicByUid(u) }.getOrNull() } }
            .awaitAll()
            .toMap()
    }

    /** فقط ادمین (قوانین Firestore). */
    suspend fun ban(uid: String, name: String, mode: String = "mute", reason: String = "", handle: String = "") {
        db().collection("chatBans").document(uid).set(
            hashMapOf<String, Any>(
                "uid" to uid,
                "name" to name.take(60),
                "by" to (AuthRepository.currentUser()?.uid ?: ""),
                "at" to FieldValue.serverTimestamp(),
                // mute = فقط خواندن؛ block = تالار کاملاً غیرفعال
                "mode" to (if (mode == "block") "block" else "mute"),
                "reason" to reason.take(200),
                "handle" to handle.take(20)
            )
        ).await()
    }

    suspend fun unban(uid: String) {
        db().collection("chatBans").document(uid).delete().await()
    }
}

/**
 * Claude در تالار: برنامه فقط شناسهٔ پیام را با توکن ورود به سرور می‌فرستد؛ سرور (کلید Anthropic پیش خودش است)
 * پاسخ را با Admin SDK در همان تالار می‌نویسد و همه آن را لحظه‌ای می‌بینند. کلید هرگز داخل اپ نیست.
 */
object ChatAi {
    private const val URL_AI = "https://dabire-email-server.vercel.app/api/chat-ai"

    suspend fun ask(messageId: String) = withContext(Dispatchers.IO) {
        if (!AppFeatures.aiEnabled()) throw IllegalStateException(AppLang.t("هوش مصنوعی توسط مدیر برنامه موقتاً خاموش شده است.", "The AI has been temporarily turned off by the app admin."))
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val token = user.getIdToken(false).await().token ?: throw IllegalStateException(AppLang.t("توکن ورود در دسترس نیست.", "The sign-in token isn't available."))
        val conn = (URL(URL_AI).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 70_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val body = JSONObject().put("roomId", ChatRepository.ROOM).put("messageId", messageId).toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 200..299) return@withContext
            val err = (conn.errorStream ?: conn.inputStream)?.bufferedReader()?.use { it.readText() }
            val msg = try {
                JSONObject(err ?: "").optString("error").ifBlank { AppLang.t("خطای سرور (کد $code)", "Server error (code $code)") }
            } catch (_: Exception) {
                AppLang.t("خطای سرور (کد $code)", "Server error (code $code)")
            }
            throw IllegalStateException(msg)
        } finally {
            conn.disconnect()
        }
    }
}
