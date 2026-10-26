package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * پیشرفت بهترین اجرای هر مرحله. مرحله با «کلید واژه» (نه شماره) شناسایی می‌شود تا افزوده یا حذف‌شدن
 * واژه‌ها در دیکشنری پیشرفت را بر هم نزند. id = «playKey#wordKey».
 */
@Entity(tableName = "level_progress", indices = [Index("playKey")])
data class LevelProgressEntity(
    @PrimaryKey val id: String,
    val playKey: String,
    val wordKey: String,
    /** بهترین امتیاز این مرحله (فقط بهترین نگه داشته می‌شود). */
    val bestScore: Int = 0,
    val bestStars: Int = 0,
    val bestTimeMs: Long = 0L,
    /** تعداد راهنمای اجرای بهترین. */
    val bestHints: Int = 0,
    val lastScore: Int = 0,
    /** چند بار این مرحله شروع شده. */
    val attempts: Int = 0,
    /** چند بار حل شده. */
    val solves: Int = 0,
    /** مجموع پاسخ‌های غلط در همهٔ اجراها. */
    val wrongTotal: Int = 0,
    val solvedAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val isSolved: Boolean get() = solves > 0
}

/** آخرین وضعیت هر بازی (برای «ادامه»). */
@Entity(tableName = "play_session")
data class PlaySessionEntity(
    @PrimaryKey val playKey: String,
    val lastWordKey: String = "",
    val lastLevelIndex: Int = 0,
    val lastPlayedAt: Long = 0L
)

/**
 * تیک ثبت‌شدهٔ یک واژه (درست/خطا) که در بازی، کارت‌های مرور، واژهٔ روز، کوییز و فرهنگ واژگان مشترک است.
 * lastResult: ‎۱ = درست، ‎-۱ = خطا.
 */
@Entity(tableName = "word_marks")
data class WordMarkEntity(
    @PrimaryKey val markKey: String,
    val lastResult: Int,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val lastSource: String = "",
    val updatedAt: Long = 0L
)

/** مجموع امتیاز بهترین‌های یک بازی (زبان|خط) برای جدول رتبه‌بندی. */
data class PlayTotal(
    val playKey: String,
    val total: Int,
    val solved: Int,
    val stars: Int
)

@Dao
interface GameDao {
    /** بازیِ (زبان|خط) که بیشترین مجموع امتیاز را دارد؛ null اگر هنوز چیزی حل نشده. */
    @Query(
        "SELECT playKey AS playKey, SUM(bestScore) AS total, COUNT(*) AS solved, SUM(bestStars) AS stars " +
            "FROM level_progress WHERE solves > 0 GROUP BY playKey ORDER BY total DESC LIMIT 1"
    )
    suspend fun bestPlay(): PlayTotal?

    // ---- پیشرفت مرحله‌ها
    @Query("SELECT * FROM level_progress WHERE playKey = :playKey")
    fun observeProgress(playKey: String): Flow<List<LevelProgressEntity>>

    @Query("SELECT * FROM level_progress WHERE playKey = :playKey")
    suspend fun progress(playKey: String): List<LevelProgressEntity>

    @Query("SELECT * FROM level_progress WHERE id = :id")
    suspend fun progressById(id: String): LevelProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(p: LevelProgressEntity)

    @Query("SELECT IFNULL(SUM(bestScore), 0) FROM level_progress WHERE playKey = :playKey AND solves > 0")
    suspend fun totalScore(playKey: String): Int

    @Query("SELECT IFNULL(SUM(bestStars), 0) FROM level_progress WHERE playKey = :playKey AND solves > 0")
    suspend fun totalStars(playKey: String): Int

    @Query("SELECT COUNT(*) FROM level_progress WHERE playKey = :playKey AND solves > 0")
    suspend fun solvedCount(playKey: String): Int

    @Query("DELETE FROM level_progress WHERE playKey = :playKey")
    suspend fun clearProgress(playKey: String)

    // ---- نشست
    @Query("SELECT * FROM play_session WHERE playKey = :playKey")
    suspend fun session(playKey: String): PlaySessionEntity?

    @Query("SELECT * FROM play_session ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun lastSession(): PlaySessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(s: PlaySessionEntity)

    @Query("DELETE FROM play_session WHERE playKey = :playKey")
    suspend fun clearSession(playKey: String)

    // ---- تیک واژه‌ها
    @Query("SELECT * FROM word_marks")
    suspend fun allMarks(): List<WordMarkEntity>

    @Query("SELECT * FROM word_marks WHERE markKey = :key")
    suspend fun mark(key: String): WordMarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMark(m: WordMarkEntity)

    @Query("DELETE FROM word_marks")
    suspend fun clearMarks()

    @Query("SELECT COUNT(*) FROM word_marks WHERE lastResult = 1")
    suspend fun correctMarkCount(): Int

    @Query("SELECT COUNT(*) FROM word_marks WHERE lastResult = -1")
    suspend fun wrongMarkCount(): Int
}

@Database(
    entities = [LevelProgressEntity::class, PlaySessionEntity::class, WordMarkEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GameDatabase : RoomDatabase() {
    abstract fun dao(): GameDao

    companion object {
        @Volatile
        private var instance: GameDatabase? = null

        fun get(context: Context): GameDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GameDatabase::class.java,
                    "word_game.db"
                ).build().also { instance = it }
            }
    }
}
