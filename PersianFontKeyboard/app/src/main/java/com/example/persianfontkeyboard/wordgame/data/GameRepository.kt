package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.wordgame.domain.GameCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.PlaySummary
import com.example.persianfontkeyboard.wordgame.domain.ScoreBreakdown
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * دروازهٔ داده‌ٔ بازی واژگان: واژه‌ها از دیکشنری برنامه ([GameWordSource])، پیشرفت و امتیاز از Room
 * ([GameDatabase]). ViewModel فقط با این کلاس حرف می‌زند.
 */
class GameRepository private constructor(app: Context) {

    private val dao = GameDatabase.get(app).dao()
    val source = GameWordSource(app)

    companion object {
        @Volatile
        private var instance: GameRepository? = null

        fun get(context: Context): GameRepository =
            instance ?: synchronized(this) {
                instance ?: GameRepository(context.applicationContext).also { instance = it }
            }

        fun progressId(key: PlayKey, wordKey: String) = "${key.id}#$wordKey"
    }

    // ------------------------------------------------------------------ داده

    suspend fun catalog(): GameCatalog = source.catalog()

    suspend fun levelSet(key: PlayKey): LevelSet = source.levelSet(key)

    // ------------------------------------------------------------------ پیشرفت

    /** پیشرفت زندهٔ مرحله‌ها؛ کلید نقشه = کلید واژه. */
    fun observeProgress(key: PlayKey): Flow<Map<String, LevelProgressEntity>> =
        dao.observeProgress(key.id).map { list -> list.associateBy { it.wordKey } }

    suspend fun progress(key: PlayKey): Map<String, LevelProgressEntity> =
        dao.progress(key.id).associateBy { it.wordKey }

    suspend fun solvedKeys(key: PlayKey): Set<String> =
        dao.progress(key.id).filter { it.isSolved }.map { it.wordKey }.toSet()

    /** بازیِ پرامتیازِ کاربر (برای جدول رتبه‌بندی). */
    suspend fun bestPlay(): PlayTotal? = dao.bestPlay()

    suspend fun summary(key: PlayKey, totalLevels: Int): PlaySummary = PlaySummary(
        totalScore = dao.totalScore(key.id),
        solved = dao.solvedCount(key.id),
        totalLevels = totalLevels,
        stars = dao.totalStars(key.id)
    )

    /** شروع یک اجرا از یک مرحله (برای شمارش تلاش‌ها و حفظ جای «ادامه»). */
    suspend fun recordStart(key: PlayKey, word: GameWord, levelIndex: Int) {
        val id = progressId(key, word.wordKey)
        val old = dao.progressById(id)
        val now = System.currentTimeMillis()
        val p = (old ?: LevelProgressEntity(id = id, playKey = key.id, wordKey = word.wordKey))
            .copy(attempts = (old?.attempts ?: 0) + 1, updatedAt = now)
        dao.upsertProgress(p)
        saveSession(key, word.wordKey, levelIndex)
    }

    /**
     * ثبت حل شدن مرحله. فقط اگر امتیاز تازه از بهترین قبلی بیشتر باشد، «بهترین» عوض می‌شود.
     * خروجی: true اگر رکورد تازه ثبت شد.
     */
    suspend fun recordSolved(
        key: PlayKey,
        word: GameWord,
        score: ScoreBreakdown,
        elapsedMs: Long,
        hintsUsed: Int,
        wrongAttempts: Int
    ): Boolean {
        val id = progressId(key, word.wordKey)
        val old = dao.progressById(id) ?: LevelProgressEntity(id = id, playKey = key.id, wordKey = word.wordKey)
        val now = System.currentTimeMillis()
        val isRecord = old.solves == 0 || score.total > old.bestScore
        val p = old.copy(
            bestScore = if (isRecord) score.total else old.bestScore,
            bestStars = maxOf(old.bestStars, score.stars),
            bestTimeMs = if (isRecord) elapsedMs else old.bestTimeMs,
            bestHints = if (isRecord) hintsUsed else old.bestHints,
            lastScore = score.total,
            solves = old.solves + 1,
            wrongTotal = old.wrongTotal + wrongAttempts,
            solvedAt = if (old.solvedAt == 0L) now else old.solvedAt,
            updatedAt = now
        )
        dao.upsertProgress(p)
        return isRecord
    }

    /** ثبت پاسخ غلط بدون حل شدن (برای آمار). */
    suspend fun recordWrong(key: PlayKey, word: GameWord) {
        val id = progressId(key, word.wordKey)
        val old = dao.progressById(id) ?: LevelProgressEntity(id = id, playKey = key.id, wordKey = word.wordKey)
        dao.upsertProgress(old.copy(wrongTotal = old.wrongTotal + 1, updatedAt = System.currentTimeMillis()))
    }

    suspend fun resetProgress(key: PlayKey) {
        dao.clearProgress(key.id)
        dao.clearSession(key.id)
    }

    // ------------------------------------------------------------------ نشست

    suspend fun saveSession(key: PlayKey, wordKey: String, levelIndex: Int) {
        dao.upsertSession(
            PlaySessionEntity(
                playKey = key.id,
                lastWordKey = wordKey,
                lastLevelIndex = levelIndex,
                lastPlayedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun session(key: PlayKey): PlaySessionEntity? = dao.session(key.id)

    /** آخرین بازیِ انجام‌شده (برای دکمهٔ «ادامه» در صفحهٔ شروع). */
    suspend fun lastSession(): PlaySessionEntity? = dao.lastSession()
}
