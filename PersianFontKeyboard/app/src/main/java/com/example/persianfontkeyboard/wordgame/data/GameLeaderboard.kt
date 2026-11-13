package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.Counts
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date
import com.example.persianfontkeyboard.AppLang

/** یک ردیف جدول رتبه‌بندی. */
data class LeaderEntry(
    val uid: String,
    val username: String,
    val score: Int,
    val language: String,
    val languageName: String,
    val script: String,
    val solved: Int,
    val stars: Int,
    val lastPlayedMs: Long,
    val expireAtMs: Long,
    /** رتبه (امتیاز برابر = رتبهٔ برابر). */
    val rank: Int,
    val isMe: Boolean
)

/**
 * جدول رتبهٔ آنلاین «بازی واژگان» در Firestore: سند gameScores/{uid}.
 *
 *  ▪ هر کاربر فقط یک سند دارد: امتیازِ بهترین بازی‌اش (مجموع بهترین امتیاز مرحله‌های یک زبان + خط)،
 *    همراه نام همان زبان و خط، با نامِ حسابی که با آن وارد شده.
 *  ▪ با هر مرحله‌ای که حل شود، تاریخ آخرین بازی و «زمان انقضا» (۷ روز بعد) تازه می‌شود. اگر کاربر ۷ روز
 *    بازی نکند سندش حذف می‌شود، با سه لایه: ۱) سیاست TTL فایرستور روی فیلد expireAt (سمت سرور)،
 *    ۲) هر کلاینتی که جدول را باز کند سندهای منقضی را حذف می‌کند (قوانین اجازه می‌دهد)،
 *    ۳) جدول سندهای منقضی را هیچ‌وقت نشان نمی‌دهد.
 *  ▪ خواندن جدول فقط برای کاربر واردشده است. کاربر می‌تواند از پنجرهٔ رتبه‌بندی ثبت امتیازش را خاموش کند.
 */
object GameLeaderboard {
    const val COLLECTION = "gameScores"
    const val EXPIRE_DAYS = 7
    private const val DAY_MS = 86_400_000L
    private const val PREFS = "word_game_leaderboard"
    private const val REFRESH_MS = 12L * 3_600_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun col() = FirebaseFirestore.getInstance().collection(COLLECTION)
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** نام نمایشی = همان نام ورود (نام حساب). ایمیل کامل هرگز عمومی نمی‌شود. */
    private fun publicName(): String {
        val u = AuthRepository.currentUser() ?: return AppLang.t("کاربر", "User")
        return u.displayName?.takeIf { it.isNotBlank() }
            ?: u.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: AppLang.t("کاربر", "User")
    }

    /** ثبت در پس‌زمینه (از رشتهٔ اصلی صدا زده می‌شود؛ خطا بی‌صدا نادیده گرفته می‌شود). */
    fun publishAsync(c: Context, force: Boolean = false) {
        val app = c.applicationContext
        scope.launch {
            try {
                withTimeoutOrNull(20_000L) { publish(app, force) }
            } catch (e: Exception) {
                // بدون اینترنت/ورود: دفعهٔ بعد دوباره تلاش می‌شود
            }
        }
    }

    /**
     * بهترین امتیاز و تاریخ بازی را می‌فرستد. اگر چیزی عوض نشده و کمتر از ۱۲ ساعت از آخرین ارسال گذشته،
     * نمی‌فرستد (تا نوشتن بی‌جا کم شود)، ولی هر ۱۲ ساعت مهلت ۷ روزه را تازه می‌کند.
     */
    suspend fun publish(c: Context, force: Boolean = false) {
        if (!GameSettings.leaderboard(c)) return
        val user = AuthRepository.currentUser() ?: return
        val ref = col().document(user.uid)
        val best = GameRepository.get(c).bestPlay()
        if (best == null || best.total <= 0) {
            if (force) ref.delete().await()
            return
        }
        val name = publicName()
        val sig = "${user.uid}|$name|${best.total}|${best.playKey}|${best.solved}|${best.stars}"
        val sp = prefs(c)
        val now = System.currentTimeMillis()
        if (!force && sp.getString("sig", "") == sig && now - sp.getLong("at", 0L) < REFRESH_MS) return

        val key = PlayKey.parse(best.playKey)
        LanguageCatalog.init(c)
        val lang = LanguageCatalog.byId(key.language) ?: LanguageCatalog.find(key.language)
        val data = hashMapOf<String, Any>(
            "uid" to user.uid,
            "username" to name.take(40),
            "score" to best.total,
            "language" to key.language.take(60),
            "languageName" to (lang?.fa ?: key.language).take(80),
            "script" to key.script.take(60),
            "solved" to best.solved,
            "stars" to best.stars,
            "lastPlayedAt" to FieldValue.serverTimestamp(),
            "expireAt" to Timestamp(Date(now + EXPIRE_DAYS * DAY_MS))
        )
        ref.set(data).await()
        sp.edit().putString("sig", sig).putLong("at", now).apply()
    }

    /** حذف امتیاز خودم از جدول. */
    suspend fun removeMine(c: Context) {
        val user = AuthRepository.currentUser() ?: return
        col().document(user.uid).delete().await()
        prefs(c).edit().remove("sig").remove("at").apply()
    }

    private fun parse(d: DocumentSnapshot, me: String?, rank: Int): LeaderEntry? {
        val score = d.getLong("score")?.toInt() ?: return null
        return LeaderEntry(
            uid = d.id,
            username = d.getString("username").orEmpty().ifBlank { AppLang.t("کاربر", "User") },
            score = score,
            language = d.getString("language").orEmpty(),
            languageName = d.getString("languageName").orEmpty(),
            script = d.getString("script").orEmpty(),
            solved = d.getLong("solved")?.toInt() ?: 0,
            stars = d.getLong("stars")?.toInt() ?: 0,
            lastPlayedMs = d.getTimestamp("lastPlayedAt")?.toDate()?.time ?: 0L,
            expireAtMs = d.getTimestamp("expireAt")?.toDate()?.time ?: 0L,
            rank = rank,
            isMe = d.id == me
        )
    }

    private fun isExpired(d: DocumentSnapshot, now: Long): Boolean {
        val exp = d.getTimestamp("expireAt")?.toDate()?.time ?: return false
        return exp < now
    }

    /** برترین بازیکنان (منقضی‌ها نشان داده نمی‌شوند و در پس‌زمینه حذف می‌شوند). */
    suspend fun top(limit: Int = 50): List<LeaderEntry> {
        val now = System.currentTimeMillis()
        val me = AuthRepository.currentUser()?.uid
        val snap = col().orderBy("score", Query.Direction.DESCENDING).limit((limit + 30).toLong()).get().await()
        val out = ArrayList<LeaderEntry>()
        var prevScore = -1
        var prevRank = 0
        for (d in snap.documents) {
            if (isExpired(d, now)) {
                runCatching { d.reference.delete() }   // پاک‌سازی بی‌صدا؛ قوانین فقط برای سند منقضی اجازه می‌دهند
                continue
            }
            val score = d.getLong("score")?.toInt() ?: continue
            val rank = if (score == prevScore) prevRank else out.size + 1
            val e = parse(d, me, rank) ?: continue
            prevScore = score
            prevRank = rank
            out.add(e)
            if (out.size >= limit) break
        }
        return out
    }

    /** ردیف و رتبهٔ خودم؛ null اگر امتیازی در جدول ندارم. */
    suspend fun mine(): LeaderEntry? {
        val user = AuthRepository.currentUser() ?: return null
        val d = col().document(user.uid).get().await()
        if (!d.exists()) return null
        if (isExpired(d, System.currentTimeMillis())) {
            runCatching { d.reference.delete() }
            return null
        }
        val score = d.getLong("score")?.toInt() ?: return null
        val rank = Counts.of(col().whereGreaterThan("score", score)).toInt() + 1
        return parse(d, user.uid, rank)
    }
}
