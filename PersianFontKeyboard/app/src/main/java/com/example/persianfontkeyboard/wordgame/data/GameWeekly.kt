package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** امتیاز مسابقهٔ هفتگی هر بازی (SharedPreferences): برای هر واژه بهترین امتیاز همان هفته. */
object GameWeekly {
    private const val PREFS = "word_game_weekly"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(playId: String, weekId: String) = "$weekId|$playId"

    private fun load(c: Context, playId: String, weekId: String): JSONObject =
        try { JSONObject(p(c).getString(key(playId, weekId), "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    @Synchronized
    fun record(c: Context, playId: String, weekId: String, wordKey: String, score: Int) {
        val o = load(c, playId, weekId)
        o.put(wordKey, maxOf(o.optInt(wordKey, 0), score))
        p(c).edit().putString(key(playId, weekId), o.toString()).apply()
    }

    fun doneKeys(c: Context, playId: String, weekId: String): Set<String> {
        val o = load(c, playId, weekId)
        val out = HashSet<String>()
        val it = o.keys()
        while (it.hasNext()) out.add(it.next())
        return out
    }

    fun total(c: Context, playId: String, weekId: String): Int {
        val o = load(c, playId, weekId)
        var sum = 0
        val it = o.keys()
        while (it.hasNext()) sum += o.optInt(it.next(), 0)
        return sum
    }
}

/** یک ردیف جدول هفتگی. */
data class WeeklyEntry(val username: String, val score: Int, val solved: Int, val rank: Int, val isMe: Boolean)

/**
 * جدول رتبهٔ آنلاینِ مسابقهٔ هفتگی در Firestore: سند gameWeekly/{weekId}_{uid}.
 * تلاشِ بی‌دردسر است: اگر کاربر وارد نشده باشد یا قوانین Firestore هنوز اجازه نداده باشد، بی‌صدا رد می‌شود و
 * مسابقه همچنان به‌صورت محلی کار می‌کند.
 *
 * قانون پیشنهادی Firestore:
 *   match /gameWeekly/{id} {
 *     allow read: if request.auth != null;
 *     allow create, update: if request.auth != null && id.matches('.*_' + request.auth.uid)
 *                          && request.resource.data.score is int && request.resource.data.score <= 20000;
 *   }
 */
object WeeklyBoard {
    const val COLLECTION = "gameWeekly"

    private fun col() = FirebaseFirestore.getInstance().collection(COLLECTION)

    suspend fun publish(c: Context, weekId: String, languageName: String, score: Int, solved: Int) {
        try {
            val user = AuthRepository.currentUser() ?: return
            val uid = user.uid
            val name = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')?.takeIf { it.isNotBlank() } ?: "—"
            withTimeoutOrNull(8_000L) {
                col().document("${weekId}_$uid").set(
                    mapOf(
                        "weekId" to weekId, "uid" to uid, "username" to name, "language" to languageName,
                        "score" to score, "solved" to solved, "updatedAt" to System.currentTimeMillis()
                    )
                ).await()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // آفلاین یا بدون اجازه: مسابقهٔ محلی ادامه دارد
        }
    }

    suspend fun top(weekId: String, limit: Long = 50): List<WeeklyEntry> {
        return try {
            val me = AuthRepository.currentUser()?.uid
            val snap = withTimeoutOrNull(8_000L) { col().whereEqualTo("weekId", weekId).limit(200).get().await() }
                ?: return emptyList()
            val rows = snap.documents.mapNotNull { d ->
                val score = d.getLong("score")?.toInt() ?: return@mapNotNull null
                Triple(d.getString("username").orEmpty(), score, d)
            }.sortedByDescending { it.second }.take(limit.toInt())
            var rank = 0
            var prev = -1
            rows.mapIndexed { i, (name, score, d) ->
                if (score != prev) { rank = i + 1; prev = score }
                WeeklyEntry(name, score, d.getLong("solved")?.toInt() ?: 0, rank, d.getString("uid") == me)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
}
