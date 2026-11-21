package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AnimEmojiStore
import com.example.persianfontkeyboard.AnimEmojiToken
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MessageEffects
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

// ─────────────────────────────────────────────────────────────────────────────
// حضور آنلاین: chatRooms/public/presence/{uid}
// هر کاربرِ داخل تالار هر ۶۰ ثانیه lastSeen خودش را تازه می‌کند؛ «آنلاین» = lastSeen در ۱۵۰ ثانیهٔ اخیر.
// ─────────────────────────────────────────────────────────────────────────────

data class OnlineUser(
    val uid: String,
    val name: String,
    val handle: String,
    val emoji: String,
    val color: Int,
    val lastSeen: Long
)

object TalarPresence {
    const val BEAT_MS = 60_000L
    const val ONLINE_WINDOW_MS = 150_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var meCache: Pair<String, UserProfile?>? = null

    private fun col() = FirebaseFirestore.getInstance()
        .collection("chatRooms").document(ChatRepository.ROOM).collection("presence")

    /** فقط کسانی که lastSeen‌شان تازه است (تابع خالص؛ قابل آزمون). */
    fun onlineOnly(all: List<OnlineUser>, now: Long): List<OnlineUser> =
        all.filter { now - it.lastSeen in -60_000L..ONLINE_WINDOW_MS }

    private suspend fun me(uid: String): UserProfile? {
        meCache?.let { if (it.first == uid) return it.second }
        val p = runCatching { ProfileRepository.publicByUid(uid) }.getOrNull()
        meCache = uid to p
        return p
    }

    /** «من آنلاینم»؛ خطاها بی‌صدا نادیده گرفته می‌شوند (حضور نباید تجربهٔ چت را خراب کند). */
    suspend fun beat() {
        val user = AuthRepository.currentUser() ?: return
        val p = me(user.uid)
        val data = hashMapOf<String, Any>(
            "uid" to user.uid,
            "name" to (p?.name?.takeIf { it.isNotBlank() } ?: AuthRepository.displayName()).take(60),
            "handle" to (p?.handle ?: "").take(20),
            "emoji" to (p?.emoji ?: "").take(8),
            "color" to (p?.color ?: AvatarFactory.colorIndexFor(user.uid)).toLong(),
            "lastSeen" to FieldValue.serverTimestamp()
        )
        runCatching { col().document(user.uid).set(data).await() }
    }

    /** هنگام خروج از تالار؛ بدون وابستگی به چرخهٔ عمر صفحه. */
    fun leave() {
        val uid = AuthRepository.currentUser()?.uid ?: return
        scope.launch { runCatching { col().document(uid).delete().await() } }
    }

    fun listen(onData: (List<OnlineUser>) -> Unit, onError: (Throwable) -> Unit = {}): ListenerRegistration =
        col().orderBy("lastSeen", Query.Direction.DESCENDING).limit(200)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    onError(e)
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                onData(snap.documents.mapNotNull { d ->
                    // ESTIMATE: برای نوشتن‌های هنوز-در-راه، lastSeen برابر زمان تخمینی محلی است
                    val seen = runCatching {
                        d.getTimestamp("lastSeen", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                    }.getOrNull() ?: return@mapNotNull null
                    OnlineUser(
                        uid = d.id,
                        name = d.getString("name").orEmpty().ifBlank { "—" },
                        handle = d.getString("handle").orEmpty(),
                        emoji = d.getString("emoji").orEmpty(),
                        color = (d.getLong("color") ?: 0L).toInt(),
                        lastSeen = seen
                    )
                })
            }
}

// ─────────────────────────────────────────────────────────────────────────────
// فهرست اعضا = نمایه‌های عمومی (profiles). سند users فقط برای خود کاربر/ادمین خواندنی است.
// ─────────────────────────────────────────────────────────────────────────────

class MemberPage(val members: List<UserProfile>, val last: DocumentSnapshot?, val end: Boolean)

object TalarMembers {
    const val PAGE = 40L

    private fun profiles() = FirebaseFirestore.getInstance().collection("profiles")

    /** تعداد اعضایی که نمایه ساخته‌اند (شمارش سمت سرور؛ بدون دانلود اسناد). */
    suspend fun count(): Long =
        profiles().count().get(AggregateSource.SERVER).await().count

    suspend fun page(after: DocumentSnapshot?): MemberPage {
        var q: Query = profiles().orderBy("createdAt", Query.Direction.ASCENDING).limit(PAGE)
        if (after != null) q = q.startAfter(after)
        val snap = q.get().await()
        val list = snap.documents.map { d ->
            UserProfile(
                uid = d.getString("uid") ?: d.id,
                handle = d.getString("handle").orEmpty(),
                name = d.getString("name").orEmpty(),
                bio = d.getString("bio").orEmpty(),
                emoji = d.getString("emoji").orEmpty(),
                color = (d.getLong("color") ?: 0L).toInt()
            )
        }
        return MemberPage(list, snap.documents.lastOrNull(), snap.size() < PAGE)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// حذف گروهی پیام‌ها. قوانین Firestore حذف را به ادمین/فرستنده می‌دهند؛ «فقط ادمین اصلی» بودنِ حذف
// کاربر/همه در رابط کاربری اعمال می‌شود (قوانین بین حذف تکی و گروهی فرق نمی‌گذارند).
// ─────────────────────────────────────────────────────────────────────────────

object TalarAdminOps {
    private const val BATCH = 400
    private const val MAX_ROUNDS = 400   // ≈ ۱۶۰هزار پیام؛ فقط سد ایمنی در برابر حلقهٔ بی‌پایان

    private fun room() = FirebaseFirestore.getInstance().collection("chatRooms").document(ChatRepository.ROOM)
    private fun msgs() = room().collection("messages")
    private fun pins() = room().collection("pins")

    /** حذف چند پیام انتخاب‌شده. [alsoUnpin] فقط برای ادمین (قانون pins). تعداد حذف‌شده را برمی‌گرداند. */
    suspend fun deleteMessages(ids: Collection<String>, alsoUnpin: Boolean): Int {
        var n = 0
        for (chunk in ids.distinct().chunked(BATCH / 2)) {
            val b = FirebaseFirestore.getInstance().batch()
            for (id in chunk) {
                b.delete(msgs().document(id))
                if (alsoUnpin) b.delete(pins().document(id))
            }
            b.commit().await()
            n += chunk.size
        }
        return n
    }

    /** همهٔ پیام‌های یک کاربر (فقط UI ادمین اصلی). */
    suspend fun deleteAllByUser(uid: String): Int {
        var total = 0
        repeat(MAX_ROUNDS) {
            val snap = msgs().whereEqualTo("senderId", uid).limit(BATCH.toLong()).get().await()
            if (snap.isEmpty) return total
            commitDeletes(snap.documents, withPins = true)
            total += snap.size()
        }
        return total
    }

    /** پاک‌کردن کل تالار (همهٔ کاربران، پیام‌های Claude و پین‌ها). */
    suspend fun deleteAll(): Int {
        var total = 0
        repeat(MAX_ROUNDS) {
            val snap = msgs().limit(BATCH.toLong()).get().await()
            if (snap.isEmpty) return total
            commitDeletes(snap.documents, withPins = false)
            total += snap.size()
        }
        // پین‌های باقی‌مانده
        runCatching {
            val p = pins().limit(50).get().await()
            if (!p.isEmpty) commitDeletes(p.documents, withPins = false)
        }
        return total
    }

    private suspend fun commitDeletes(docs: List<DocumentSnapshot>, withPins: Boolean) {
        val b = FirebaseFirestore.getInstance().batch()
        for (d in docs) {
            b.delete(d.reference)
            if (withPins) b.delete(pins().document(d.id))
        }
        b.commit().await()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// پس‌زمینهٔ تالار برای همه: appConfig/talar { background: "<id>" } (فقط ادمین اصلی می‌نویسد)
// ─────────────────────────────────────────────────────────────────────────────

object TalarBackgroundConfig {
    private fun doc() = FirebaseFirestore.getInstance().collection("appConfig").document("talar")

    /** هر تغییر پس‌زمینه لحظه‌ای برای همه می‌رسد. سند نبود = پیش‌فرض (هم‌رنگ تم برنامه). */
    fun listen(onId: (String) -> Unit): ListenerRegistration =
        doc().addSnapshotListener { snap, e ->
            if (e != null || snap == null) return@addSnapshotListener
            onId(snap.getString("background").orEmpty())
        }

    suspend fun set(id: String) {
        val me = AuthRepository.currentUser()?.uid
            ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        doc().set(
            hashMapOf<String, Any>(
                "background" to id.take(40),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to me
            )
        ).await()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// منبع واکنش‌های سریع (چهار نوع) + ترجیح کاربر
// ─────────────────────────────────────────────────────────────────────────────

object ReactionSource {
    private const val PREFS = "talar_prefs"
    /** کلید قدیمیِ «یک نوع برای همه»؛ فقط برای خواندنِ انتخاب قبلی کاربر نگه داشته شده. */
    private const val KEY_KIND = "reaction_kind"
    private const val KEY_STATIC = "reaction_kind_static"
    private const val KEY_ANIM = "reaction_kind_anim"
    const val QUICK_COUNT = 6

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isAnimatedKind(k: ReactionKind): Boolean = k == ReactionKind.ANIMATED_EMOJI || k == ReactionKind.ANIMATED_STICKER

    /** نوع واکنش «ثابت» در نوار سریع: ایموجی ثابت یا استیکر ثابت. */
    fun staticKind(c: Context): ReactionKind {
        val p = prefs(c)
        val k = ReactionKind.fromKey(p.getString(KEY_STATIC, null) ?: p.getString(KEY_KIND, null))
        return if (isAnimatedKind(k)) ReactionKind.STATIC_EMOJI else k
    }

    /** نوع واکنش «متحرک» در نوار سریع: ایموجی متحرک یا استیکر متحرک. */
    fun animKind(c: Context): ReactionKind {
        val p = prefs(c)
        val raw = p.getString(KEY_ANIM, null) ?: p.getString(KEY_KIND, null)
        val k = ReactionKind.fromKey(raw)
        return if (isAnimatedKind(k)) k else ReactionKind.ANIMATED_EMOJI
    }

    /** انتخاب کاربر فقط جایگاه هم‌نوع خودش (ثابت یا متحرک) را عوض می‌کند. */
    fun setKind(c: Context, k: ReactionKind) {
        prefs(c).edit().putString(if (isAnimatedKind(k)) KEY_ANIM else KEY_STATIC, k.key).apply()
    }

    /**
     * این واکنش به جایگاه «متحرک» می‌رود یا «ثابت»؟ ایموجی/استیکری که در پکِ نصب‌شده متحرک است = متحرک؛
     * ایموجی معمولی، استیکر ثابت و پکِ نصب‌نشده = ثابت.
     */
    fun isAnimated(c: Context, reaction: String): Boolean {
        val ref = AnimEmojiToken.decode(reaction) ?: return false
        return AnimEmojiStore.find(c, ref.packId, ref.index)?.second?.animated == true
    }

    fun title(k: ReactionKind): String = when (k) {
        ReactionKind.STATIC_EMOJI -> AppLang.t("😀 ایموجی ثابت", "😀 Static emoji")
        ReactionKind.ANIMATED_EMOJI -> AppLang.t("✨ ایموجی متحرک", "✨ Animated emoji")
        ReactionKind.STATIC_STICKER -> AppLang.t("🖼 استیکر ثابت", "🖼 Static sticker")
        ReactionKind.ANIMATED_STICKER -> AppLang.t("🎞 استیکر متحرک", "🎞 Animated sticker")
    }

    /**
     * واکنش‌های سریعِ این نوع. ایموجی/استیکر سفارشی از پک‌های نصب‌شده و فعال می‌آیند (موردعلاقه‌ها اول).
     * خالی = از این نوع چیزی نصب نیست؛ فراخواننده به ایموجی ثابت برمی‌گردد.
     */
    fun items(c: Context, kind: ReactionKind): List<String> {
        if (kind == ReactionKind.STATIC_EMOJI) return ChatRepository.REACTIONS
        val sticker = kind == ReactionKind.STATIC_STICKER || kind == ReactionKind.ANIMATED_STICKER
        val wantAnimated = kind == ReactionKind.ANIMATED_EMOJI || kind == ReactionKind.ANIMATED_STICKER
        val packs = if (sticker) AnimEmojiStore.enabledStickerPacks(c) else AnimEmojiStore.enabledPacks(c)
        val favs = AnimEmojiStore.favorites(c)
        return packs
            .flatMap { p -> p.items.filter { x -> x.animated == wantAnimated }.map { x -> p to x } }
            .sortedBy { (p, x) -> if ("${p.id}:${x.index}" in favs) 0 else 1 }
            .map { (p, x) -> AnimEmojiToken.encode(x.emoji, AnimEmojiToken.Ref(p.id, x.index, sticker)) }
            .filter { it.length <= MessageEffects.MAX_LEN }   // سقف قوانین Firestore برای واکنش
            .take(QUICK_COUNT)
    }

    /**
     * شکل نمایشی واکنش داخل چیپِ کوچک زیر پیام: استیکر در متن ۹۶dp رسم می‌شود که برای چیپ بزرگ است،
     * پس اگر پکش روی گوشی هست، به‌صورت ایموجی هم‌اندازهٔ متن نشان داده می‌شود. مقدار ذخیره‌شده تغییر نمی‌کند.
     */
    fun displayForm(c: Context, reaction: String): String {
        val ref = AnimEmojiToken.decode(reaction) ?: return reaction
        if (!ref.sticker) return reaction
        if (AnimEmojiStore.find(c, ref.packId, ref.index) == null) return reaction
        return AnimEmojiToken.encode(MessageEffects.baseEmoji(reaction), AnimEmojiToken.Ref(ref.packId, ref.index, false))
    }
}

/** ارقام را فارسی می‌کند (در زبان انگلیسی همان‌طور می‌ماند). */
fun talarNum(n: Long): String {
    val s = n.toString()
    if (AppLang.isEnglish) return s
    val fa = "۰۱۲۳۴۵۶۷۸۹"
    return s.map { if (it in '0'..'9') fa[it - '0'] else it }.joinToString("")
}
