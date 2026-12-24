package com.example.persianfontkeyboard.wordgame.puzzle

import android.content.Context
import android.content.Intent
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.AuthActivity
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.Counts
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.ui.GameStyle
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

/**
 * رتبه‌بندی آنلاین «جورچین نگاره» در Firestore: سند puzzleScores/{uid}.
 * مثل رتبه‌بندی بازی واژگان: هر کاربر یک سند دارد، با نام حساب، و اگر ۷ روز بازی نکند خودکار حذف می‌شود.
 * امتیاز = مجموع امتیاز جورچین‌های حل‌شده (تعداد تکه × ستاره × ۲، به‌علاوهٔ پاداش جورچین روز).
 * کلید «امتیاز من در جدول نمایش داده شود» همان کلید رتبه‌بندی بازی واژگان است.
 *
 * ⚠ قانون این مجموعه باید در Firestore منتشر شود؛ متن آن در firebase/firestore.puzzle.rules.txt است.
 */
object PuzzleLeaderboard {
    const val COLLECTION = "puzzleScores"
    const val EXPIRE_DAYS = 7
    private const val DAY_MS = 86_400_000L
    private const val PREFS = "puzzle_leaderboard"
    private const val REFRESH_MS = 6L * 3_600_000L

    data class Entry(
        val uid: String,
        val username: String,
        val points: Int,
        val solved: Int,
        val bestPieces: Int,
        val lastPlayedMs: Long,
        val rank: Int,
        val isMe: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun col() = FirebaseFirestore.getInstance().collection(COLLECTION)
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun publicName(): String {
        val u = AuthRepository.currentUser() ?: return AppLang.t("کاربر", "User")
        return u.displayName?.takeIf { it.isNotBlank() }
            ?: u.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: AppLang.t("کاربر", "User")
    }

    /** ثبت در پس‌زمینه؛ خطا (بدون اینترنت، بدون ورود، قانون منتشرنشده) بی‌صدا نادیده گرفته می‌شود. */
    fun publishAsync(c: Context, force: Boolean = false) {
        val app = c.applicationContext
        scope.launch {
            try {
                withTimeoutOrNull(20_000L) { publish(app, force) }
            } catch (e: Exception) {
            }
        }
    }

    suspend fun publish(c: Context, force: Boolean = false) {
        if (!GameSettings.leaderboard(c)) return
        val user = AuthRepository.currentUser() ?: return
        val points = PuzzleStore.points(c)
        if (points <= 0) return
        val name = publicName()
        val solved = PuzzleStore.solvedCount(c)
        val bestPieces = PuzzleStore.bestPieces(c)
        val sig = "${user.uid}|$name|$points|$solved|$bestPieces"
        val sp = prefs(c)
        val now = System.currentTimeMillis()
        if (!force && sp.getString("sig", "") == sig && now - sp.getLong("at", 0L) < REFRESH_MS) return
        val data = hashMapOf<String, Any>(
            "uid" to user.uid,
            "username" to name.take(40),
            "points" to points,
            "solved" to solved,
            "bestPieces" to bestPieces.coerceAtMost(144),   // سقف قانون Firestore
            "lastPlayedAt" to FieldValue.serverTimestamp(),
            "expireAt" to Timestamp(Date(now + EXPIRE_DAYS * DAY_MS))
        )
        col().document(user.uid).set(data).await()
        sp.edit().putString("sig", sig).putLong("at", now).apply()
    }

    suspend fun removeMine(c: Context) {
        val user = AuthRepository.currentUser() ?: return
        col().document(user.uid).delete().await()
        prefs(c).edit().remove("sig").remove("at").apply()
    }

    private fun parse(d: DocumentSnapshot, me: String?, rank: Int): Entry? {
        val points = d.getLong("points")?.toInt() ?: return null
        return Entry(
            uid = d.id,
            username = d.getString("username").orEmpty().ifBlank { AppLang.t("کاربر", "User") },
            points = points,
            solved = d.getLong("solved")?.toInt() ?: 0,
            bestPieces = d.getLong("bestPieces")?.toInt() ?: 0,
            lastPlayedMs = d.getTimestamp("lastPlayedAt")?.toDate()?.time ?: 0L,
            rank = rank,
            isMe = d.id == me
        )
    }

    private fun isExpired(d: DocumentSnapshot, now: Long): Boolean {
        val exp = d.getTimestamp("expireAt")?.toDate()?.time ?: return false
        return exp < now
    }

    suspend fun top(limit: Int = 50): List<Entry> {
        val now = System.currentTimeMillis()
        val me = AuthRepository.currentUser()?.uid
        val snap = col().orderBy("points", Query.Direction.DESCENDING).limit((limit + 30).toLong()).get().await()
        val out = ArrayList<Entry>()
        var prevPoints = -1
        var prevRank = 0
        for (d in snap.documents) {
            if (isExpired(d, now)) {
                runCatching { d.reference.delete() }
                continue
            }
            val pts = d.getLong("points")?.toInt() ?: continue
            val rank = if (pts == prevPoints) prevRank else out.size + 1
            val e = parse(d, me, rank) ?: continue
            prevPoints = pts
            prevRank = rank
            out.add(e)
            if (out.size >= limit) break
        }
        return out
    }

    suspend fun mine(): Entry? {
        val user = AuthRepository.currentUser() ?: return null
        val d = col().document(user.uid).get().await()
        if (!d.exists()) return null
        if (isExpired(d, System.currentTimeMillis())) {
            runCatching { d.reference.delete() }
            return null
        }
        val pts = d.getLong("points")?.toInt() ?: return null
        val rank = Counts.of(col().whereGreaterThan("points", pts)).toInt() + 1
        return parse(d, user.uid, rank)
    }
}

/** پنجرهٔ «رتبه‌بندی جورچین نگاره»: رتبهٔ من + ۵۰ بازیکن برتر. */
object PuzzleLeaderboardDialog {

    private fun medal(rank: Int): String = when (rank) {
        1 -> "🥇"
        2 -> "🥈"
        3 -> "🥉"
        else -> "$rank."
    }

    private fun ago(ms: Long): String {
        if (ms <= 0L) return ""
        val days = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt().coerceAtLeast(0)
        return if (days == 0) AppLang.t("امروز", "Today") else AppLang.t("$days روز پیش", "$days days ago")
    }

    fun show(a: AppCompatActivity) {
        val st = GameStyle(a)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(16), st.dp(12), st.dp(16), st.dp(8))
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.surface)
        }
        val dialog = AlertDialog.Builder(a)
            .setTitle(AppLang.t("🧩 رتبه‌بندی جورچین نگاره", "🧩 Picture puzzle leaderboard"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()

        fun row(e: PuzzleLeaderboard.Entry): LinearLayout {
            val r = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                background = if (e.isMe) st.gradientBg(st.withAlpha(st.accent, 70), st.withAlpha(st.accent, 30), 12, st.accent)
                else st.roundBg(st.withAlpha(st.secondary, 25), 0, 12)
                setPadding(st.dp(10), st.dp(8), st.dp(10), st.dp(8))
                contentDescription = AppLang.t("رتبهٔ ${e.rank}، ${e.username}، امتیاز ${e.points}", "Rank ${e.rank}, ${e.username}, score ${e.points}")
            }
            val top = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            top.addView(st.label(medal(e.rank), 14f, bold = true), LinearLayout.LayoutParams(st.dp(40), -2))
            top.addView(st.label(e.username + if (e.isMe) AppLang.t("  (شما)", "  (you)") else "", 13.5f, bold = true), st.lp(0, 1f))
            top.addView(st.label("${e.points}", 14f, bold = true))
            r.addView(top)
            val sub = StringBuilder()
            sub.append(AppLang.t("${e.solved} جورچین", "${e.solved} puzzles"))
            if (e.bestPieces > 0) sub.append(AppLang.t("  ·  بزرگ‌ترین: ${e.bestPieces} تکه", "  ·  biggest: ${e.bestPieces} pieces"))
            val w = ago(e.lastPlayedMs)
            if (w.isNotEmpty()) sub.append(AppLang.t("  ·  آخرین بازی: $w", "  ·  last game: $w"))
            r.addView(st.label(sub.toString(), 11.5f, dim = true), st.lp(2))
            return r
        }

        fun load() {
            box.removeAllViews()
            box.addView(
                st.label(
                    AppLang.t(
                        "امتیاز هر جورچین = تعداد تکه × ستاره × ۲؛ جورچین بزرگ‌تر و بی‌کمک‌تر امتیاز بیشتری دارد. هر کس ${PuzzleLeaderboard.EXPIRE_DAYS} روز بازی نکند خودکار از جدول حذف می‌شود.",
                        "Each puzzle scores pieces × stars × 2; bigger and unassisted puzzles score more. Anyone who doesn't play for ${PuzzleLeaderboard.EXPIRE_DAYS} days is removed from the table automatically."
                    ), 12f, dim = true
                )
            )
            if (!AuthRepository.isSignedIn()) {
                box.addView(st.label(AppLang.t("برای دیدن جدول و ثبت امتیازتان وارد حساب شوید.", "Sign in to see the table and record your score."), 13f, center = true), st.lp(16))
                box.addView(st.button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
                    a.startActivity(Intent(a, AuthActivity::class.java))
                    dialog.dismiss()
                }, st.lp(10))
                return
            }
            val sw = SwitchCompat(a).apply {
                text = AppLang.t("امتیاز من در جدول‌ها نمایش داده شود", "Show my score in the tables")
                textSize = 13f
                setTextColor(st.text)
                isChecked = GameSettings.leaderboard(a)
                minHeight = st.dp(48)
                setOnCheckedChangeListener { _, on ->
                    GameSettings.setLeaderboard(a, on)
                    if (on) {
                        PuzzleLeaderboard.publishAsync(a, force = true)
                        Toast.makeText(a, AppLang.t("امتیاز شما ثبت می‌شود؛ چند لحظه بعد «تازه‌سازی» را بزنید.", "Your score is recorded; tap “Refresh” in a moment."), Toast.LENGTH_SHORT).show()
                    } else {
                        a.lifecycleScope.launch { runCatching { PuzzleLeaderboard.removeMine(a) } }
                        Toast.makeText(a, AppLang.t("امتیاز جورچین شما از جدول برداشته شد.", "Your puzzle score was removed from the table."), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            box.addView(sw, st.lp(8))
            val status = st.label(AppLang.t("در حال دریافت جدول…", "Receiving the table…"), 13f, center = true, dim = true)
            box.addView(status, st.lp(12))

            a.lifecycleScope.launch {
                val topRes = runCatching { PuzzleLeaderboard.top() }
                val mineRes = runCatching { PuzzleLeaderboard.mine() }
                box.removeView(status)
                val err = topRes.exceptionOrNull() ?: mineRes.exceptionOrNull()
                if (err != null && topRes.getOrNull() == null) {
                    box.addView(st.label(friendlyError(err), 12.5f, center = true), st.lp(12))
                    box.addView(
                        st.label(
                            AppLang.t(
                                "اگر خطای دسترسی است، قانون مجموعهٔ puzzleScores هنوز در Firestore منتشر نشده است.",
                                "If this is a permission error, the puzzleScores rule has not been published to Firestore yet."
                            ), 11f, dim = true, center = true
                        ), st.lp(6)
                    )
                    box.addView(st.button(AppLang.t("تلاش دوباره", "Try again"), filled = false) { load() }, st.lp(8))
                    return@launch
                }
                val mine = mineRes.getOrNull()
                if (mine != null) {
                    box.addView(st.label(AppLang.t("رتبهٔ شما", "Your rank"), 13f, bold = true), st.lp(10))
                    box.addView(row(mine), st.lp(4))
                } else if (GameSettings.leaderboard(a)) {
                    box.addView(st.label(AppLang.t("هنوز امتیازی از شما در جدول نیست؛ یک جورچین را کامل کنید.", "You have no score in the table yet; complete a puzzle."), 12.5f, dim = true), st.lp(10))
                }
                val list = topRes.getOrNull().orEmpty()
                box.addView(st.label(AppLang.t("برترین بازیکنان", "Top players"), 13f, bold = true), st.lp(12))
                if (list.isEmpty()) box.addView(st.label(AppLang.t("هنوز کسی در جدول نیست.", "There is nobody in the table yet."), 12.5f, dim = true), st.lp(6))
                for (e in list) box.addView(row(e), st.lp(6))
                box.addView(st.button(AppLang.t("🔄 تازه‌سازی", "🔄 Refresh"), filled = false) { load() }, st.lp(12))
            }
        }
        load()
    }
}
