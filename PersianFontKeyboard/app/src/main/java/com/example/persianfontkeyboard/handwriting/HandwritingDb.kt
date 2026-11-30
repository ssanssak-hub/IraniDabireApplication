package com.example.persianfontkeyboard.handwriting

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** منشأ دست‌خط: ساختهٔ خودِ کاربر یا دریافت‌شده از فضای آنلاین. */
object HwOrigin {
    const val MINE = "mine"
    const val CLOUD = "cloud"
    /**
     * «دست‌خط سریع»: هر واژه‌ای که کاربر با دست‌خط نوشته (ویرایشگر اصلی، مبدل، قلم نوری، واژه با دست‌خط ...)
     * خودکار این‌جا نگه داشته می‌شود. به‌جای نمایش کنار واژه‌ها، منبعی برای دست‌خط واژه‌ها و پیشنهاد واژه است.
     */
    const val QUICK = "quick"
}

/** وضعیت ارسال به فایربیس: خالی = ارسال نشده. */
object HwCloud {
    const val NONE = ""
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
}

/**
 * دست‌خط یک واژه. با [termKey] (شکل نرمال‌شدهٔ واژه) به هر واژه‌ای در هر دیکشنری وصل می‌شود؛
 * پس هم برای واژه‌های موجود کار می‌کند و هم برای واژه‌ای که هنوز در هیچ دیکشنری نیست.
 * [data] = JSON شکل برداری ([HandwritingCodec]).
 */
@Entity(
    tableName = "handwritings",
    indices = [Index("termKey"), Index("wordId")]
)
data class HandwritingEntity(
    @PrimaryKey val id: String,
    val wordId: String = "",
    val termKey: String,
    val term: String,
    val language: String = "",
    val script: String = "",
    val farsi: String = "",
    val phonetic: String = "",
    /** واج‌نویسی (لاتین) و نگارش‌های ویرایش‌شده؛ خالی = خودکار. */
    val phonemic: String = "",
    val latinWriting: String = "",
    val arabicWriting: String = "",
    val iranianWriting: String = "",
    val dictionaryName: String = "",
    val data: String,
    val authorName: String = "",
    val origin: String = HwOrigin.MINE,
    val cloudId: String = "",
    val cloudStatus: String = HwCloud.NONE,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface HandwritingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(h: HandwritingEntity)

    @Query("SELECT * FROM handwritings WHERE id = :id")
    suspend fun byId(id: String): HandwritingEntity?

    /** دست‌خط‌های یک واژه؛ ساختهٔ خودِ کاربر اول، بعد تازه‌ترین. */
    @Query(
        "SELECT * FROM handwritings WHERE termKey = :k AND origin != 'quick' " +
            "ORDER BY CASE origin WHEN 'mine' THEN 0 ELSE 1 END, updatedAt DESC"
    )
    suspend fun byTermKey(k: String): List<HandwritingEntity>

    @Query("SELECT * FROM handwritings WHERE wordId = :wordId AND wordId != '' AND origin != 'quick' ORDER BY updatedAt DESC")
    suspend fun byWordId(wordId: String): List<HandwritingEntity>

    /** دست‌خط چند واژه با هم (برای فهرست واژگان). */
    @Query("SELECT * FROM handwritings WHERE ((wordId IN (:ids) AND wordId != '') OR termKey IN (:keys)) AND origin != 'quick' ORDER BY CASE origin WHEN 'mine' THEN 0 ELSE 1 END, updatedAt DESC")
    suspend fun forWords(ids: List<String>, keys: List<String>): List<HandwritingEntity>

    @Query("SELECT * FROM handwritings WHERE origin = :origin ORDER BY updatedAt DESC")
    suspend fun byOrigin(origin: String): List<HandwritingEntity>

    @Query("SELECT * FROM handwritings ORDER BY updatedAt DESC")
    suspend fun all(): List<HandwritingEntity>

    @Query("SELECT COUNT(*) FROM handwritings WHERE origin = 'mine'")
    suspend fun mineCount(): Int

    /** شناسهٔ واژه‌هایی که دست‌خط (غیر از «سریع») دارند؛ برای نشان‌دادن ✍ در بازی واژگان (بدون بارگیری شکل‌ها). */
    @Query("SELECT DISTINCT wordId FROM handwritings WHERE wordId != '' AND origin != 'quick'")
    suspend fun wordIdsWithHandwriting(): List<String>

    /** کلید نرمال‌شدهٔ واژه‌هایی که دست‌خط (غیر از «سریع») دارند. */
    @Query("SELECT DISTINCT termKey FROM handwritings WHERE termKey != '' AND origin != 'quick'")
    suspend fun termKeysWithHandwriting(): List<String>

    /** امضای دست‌خط‌ها؛ با هر افزودن/ویرایش/حذف عوض می‌شود. */
    @Query("SELECT COUNT(*) || ':' || IFNULL(MAX(updatedAt), 0) || ':' || IFNULL(SUM(updatedAt), 0) FROM handwritings WHERE origin != 'quick'")
    suspend fun signature(): String

    /** همان امضا به‌صورت زنده (با هر تغییر جدول دوباره می‌آید). */
    @Query("SELECT COUNT(*) || ':' || IFNULL(MAX(updatedAt), 0) || ':' || IFNULL(SUM(updatedAt), 0) FROM handwritings WHERE origin != 'quick'")
    fun observeSignature(): Flow<String>

    @Query("SELECT COUNT(*) FROM handwritings WHERE origin = 'quick'")
    suspend fun quickCount(): Int

    @Query("DELETE FROM handwritings WHERE origin = 'quick'")
    suspend fun deleteAllQuick()

    @Query("DELETE FROM handwritings WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM handwritings WHERE origin = 'cloud' AND termKey = :k")
    suspend fun deleteCloudFor(k: String)
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `handwritings` (" +
                "`id` TEXT NOT NULL, `wordId` TEXT NOT NULL, `termKey` TEXT NOT NULL, " +
                "`term` TEXT NOT NULL, `language` TEXT NOT NULL, `script` TEXT NOT NULL, " +
                "`farsi` TEXT NOT NULL, `phonetic` TEXT NOT NULL, `dictionaryName` TEXT NOT NULL, " +
                "`data` TEXT NOT NULL, `authorName` TEXT NOT NULL, `origin` TEXT NOT NULL, " +
                "`cloudId` TEXT NOT NULL, `cloudStatus` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_handwritings_termKey` ON `handwritings` (`termKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_handwritings_wordId` ON `handwritings` (`wordId`)")
    }
}
