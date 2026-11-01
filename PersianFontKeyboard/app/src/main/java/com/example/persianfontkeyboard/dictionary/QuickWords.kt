package com.example.persianfontkeyboard.dictionary

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.SwipeLexicon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * واژهٔ سریع: واژه‌ای که با تایپ کشیدنی نوشته شده و فقط نوشتار، زبان و خط دارد.
 * در جدول جدا نگه داشته می‌شود، پس تا کامل نشود به «دیکشنری من»، ارسال واژه، خروجی‌ها و همگام‌سازی نمی‌رود؛
 * فقط منبعی برای تایپ کشیدنی است.
 */
@Entity(tableName = "quick_words", indices = [Index(value = ["termKey"], unique = true)])
data class QuickWordEntity(
    @PrimaryKey val id: String,
    val term: String,
    val termKey: String,
    val language: String = "",
    val script: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val uses: Int = 1
)

@Dao
interface QuickWordDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(w: QuickWordEntity): Long

    @Query("SELECT * FROM quick_words ORDER BY createdAt DESC")
    suspend fun all(): List<QuickWordEntity>

    @Query("SELECT COUNT(*) FROM quick_words")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM quick_words WHERE termKey = :k")
    suspend fun countKey(k: String): Int

    @Query("UPDATE quick_words SET uses = uses + 1 WHERE termKey = :k")
    suspend fun bump(k: String)

    @Query("DELETE FROM quick_words WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM quick_words WHERE termKey = :k")
    suspend fun deleteByKey(k: String)

    @Query("DELETE FROM quick_words")
    suspend fun clear()
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `quick_words` (`id` TEXT NOT NULL, `term` TEXT NOT NULL, " +
                "`termKey` TEXT NOT NULL, `language` TEXT NOT NULL, `script` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `uses` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_quick_words_termKey` ON `quick_words` (`termKey`)")
    }
}

object QuickWords {

    private fun dao(c: Context) = DictionaryDatabase.get(c.applicationContext).quickWordDao()

    /** نام گروه کیبورد (مثلاً «اوستایی») ← دبیرهٔ برنامه؛ هم‌نامی دقیق، بعد پیشوند. */
    private fun ancientFor(block: String): AncientScript? =
        AncientScript.values().firstOrNull { it.title == block }
            ?: AncientScript.values().firstOrNull { block.startsWith(it.title) }

    /**
     * واژه‌ای را که با تایپ کشیدنی نوشته شده ذخیره می‌کند؛ [scriptBlock] نام خط فعلی کیبورد است.
     * اگر واژه از قبل در دیکشنری‌ها (کامل) یا در واژگان سریع بود چیزی ذخیره نمی‌شود و null برمی‌گردد.
     * خروجی: شناسهٔ واژهٔ سریع تازه.
     */
    suspend fun saveFromKeyboard(ctx: Context, term: String, scriptBlock: String): String? = withContext(Dispatchers.IO) {
        val clean = term.trim()
        if (clean.codePointCount(0, clean.length) < 2) return@withContext null
        val key = TextNormalizer.normalize(clean)
        if (key.isEmpty()) return@withContext null
        val db = DictionaryDatabase.get(ctx.applicationContext)
        if (db.wordDao().byTermKey(key).isNotEmpty()) return@withContext null
        if (db.quickWordDao().countKey(key) > 0) {
            db.quickWordDao().bump(key)
            return@withContext null
        }
        val ancient = ancientFor(scriptBlock)
        val lang = ancient?.let { DictionaryRepository.get(ctx).languageIdFor(it) }.orEmpty()
        val w = QuickWordEntity(
            id = UUID.randomUUID().toString(), term = clean, termKey = key,
            language = lang, script = ancient?.title ?: scriptBlock
        )
        if (db.quickWordDao().insert(w) == -1L) return@withContext null
        SwipeLexicon.addQuick(clean)
        w.id
    }

    suspend fun all(ctx: Context): List<QuickWordEntity> = withContext(Dispatchers.IO) { dao(ctx).all() }
    suspend fun count(ctx: Context): Int = withContext(Dispatchers.IO) { dao(ctx).count() }

    suspend fun delete(ctx: Context, id: String) = withContext(Dispatchers.IO) {
        dao(ctx).delete(id)
        SwipeLexicon.ensureLoaded(ctx, force = true)
    }

    suspend fun clear(ctx: Context) = withContext(Dispatchers.IO) {
        dao(ctx).clear()
        SwipeLexicon.ensureLoaded(ctx, force = true)
    }

    /** وقتی واژه کامل در دیکشنری ذخیره شد، نسخهٔ ناقصش از واژگان سریع برداشته می‌شود. */
    suspend fun deleteByTermKey(ctx: Context, key: String) = withContext(Dispatchers.IO) {
        if (key.isNotEmpty()) dao(ctx).deleteByKey(key)
    }
}
