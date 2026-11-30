package com.example.persianfontkeyboard.dictionary

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.persianfontkeyboard.handwriting.HandwritingDao
import com.example.persianfontkeyboard.handwriting.HandwritingEntity
import com.example.persianfontkeyboard.handwriting.MIGRATION_5_6
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow

/** انواع دیکشنری. */
object DictKind {
    const val OFFICIAL = "official"   // واژگان همراه برنامه (فقط‌خواندنی)
    const val PERSONAL = "personal"   // ساخته‌شده توسط کاربر
    const val IMPORTED = "imported"   // وارد‌شده از فایل
    const val CACHE = "cache"         // نتایج دریافت‌شده از فضای آنلاین (کش)
    const val DOWNLOADED = "downloaded" // دیکشنری رسمی دانلودشده (فقط‌خواندنی)
    const val COLLAB = "collab"       // دیکشنری مشارکتی: نسخهٔ محلی یک دیکشنری آنلاین که دیگران هم می‌توانند واژه بیفزایند
}

@Entity(tableName = "dictionaries")
data class DictionaryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val language: String = "",
    val script: String = "",
    val direction: String = "rtl",
    val kind: String = DictKind.PERSONAL,
    val authorName: String = "",
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** کلید فونت پیش‌فرض دیکشنری: "" برنامه، system، asset:<file>، lang:<id> */
    val defaultFont: String = "",
    /** تعریف فیلدهای سفارشی (JSON: [{name,type}]) */
    val customFields: String = "[]",
    /** فقط برای دیکشنری مشارکتی: شناسهٔ سند آنلاین (collabDictionaries/{remoteId}). */
    val remoteId: String = "",
    /** فقط برای دیکشنری مشارکتی: شناسهٔ حساب سازنده (مالک). مالکیت هرگز عوض نمی‌شود. */
    val ownerId: String = "",
    /** فقط برای دیکشنری مشارکتی: آیا سازنده اجازهٔ افزودن/ویرایش واژه به دیگران را داده است؟ */
    val collabOpen: Boolean = true
) {
    /** ویرایش محلیِ کامل (دیکشنری شخصی/واردشده). دیکشنری مشارکتی با قوانین جدا ویرایش می‌شود. */
    fun canEdit(): Boolean = kind == DictKind.PERSONAL || kind == DictKind.IMPORTED

    fun isCollab(): Boolean = kind == DictKind.COLLAB
}

@Entity(
    tableName = "words",
    indices = [
        Index("dictionaryId"),
        Index("language"),
        Index(value = ["dictionaryId", "termKey"])
    ]
)
data class WordEntity(
    @PrimaryKey val id: String,
    val dictionaryId: String,
    val term: String,
    val farsi: String,
    val english: String = "",
    val phonetic: String = "",
    val language: String = "",
    val script: String = "",
    val partOfSpeech: String = "",
    val etymology: String = "",
    val notes: String = "",
    val examples: List<String> = emptyList(),
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList(),
    val searchTerms: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val audioUrl: String = "",
    val imageUrl: String = "",
    val status: String = "approved",
    val contributorId: String = "",
    /** شکل نرمال‌شدهٔ term برای تشخیص تکراری. */
    val termKey: String = "",
    /** همهٔ متن‌های قابل جستجو (نرمال‌شده) در یک رشته. */
    val searchBlob: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** مقدارهای فیلدهای سفارشی (JSON: {نام: مقدار}) */
    val custom: String = "",
    /** نام فایل صوتی دستی (ضبط‌شده یا انتخاب‌شده) در پوشهٔ word_audio؛ خالی = ندارد. */
    val audioPath: String = "",
    /** نگارش واژه با دبیرهٔ ایرانی؛ همیشه با فونت پیش‌فرض برنامه نمایش داده می‌شود. */
    val iranianWriting: String = "",
    /** آیا نگارش دبیرهٔ ایرانی همراه واژه نمایش داده شود؟ */
    val showIranian: Boolean = true,
    /** منبع واژه: نام کتاب، کلید آن در کتابخانهٔ PDF (برای باز کردن مستقیم) و شمارهٔ صفحه از ۱ (۰ = نامشخص). */
    val sourceBook: String = "",
    val sourceKey: String = "",
    val sourcePage: Int = 0,
    /** شکل‌های هم‌ریشه در زبان‌ها/دوره‌های دیگر (JSON: [{language,form,note}]). */
    val cognates: String = "",
    /** نگارش لاتین واژه (ویرایش‌شده توسط کاربر)؛ خالی = خودکار. با فونت پیش‌فرض گوشی نمایش داده می‌شود. */
    val latinWriting: String = "",
    /** نگارش عربی/فارسی واژه (ویرایش‌شده توسط کاربر)؛ خالی = خودکار. با فونت پیش‌فرض گوشی نمایش داده می‌شود. */
    val arabicWriting: String = "",
    /** واج‌نویسی با خط لاتین؛ با فونت پیش‌فرض گوشی نمایش داده می‌شود و کنار آوانگاری می‌آید. */
    val phonemic: String = "",
    /** آیا دست‌خط واژه (اگر دارد) کنار آیکون بلندگو در کادر واژه نمایش داده شود؟ */
    val showHandwriting: Boolean = true,
    /** فقط واژه‌های دیکشنری مشارکتی: قفل‌بودن، شناسهٔ قفل‌کننده و نقش او (owner = سازنده، super = ادمین اصلی). */
    val collabLocked: Boolean = false,
    val collabLockedBy: String = "",
    val collabLockRole: String = "",
    /** فقط واژه‌های دیکشنری مشارکتی: نام افزاینده و آخرین ویرایشگر (برای نمایش). */
    val collabAuthorName: String = "",
    val collabEditorName: String = "",
    /** فقط واژه‌های مشارکتی: نسخهٔ صدای آنلاین (audioRev سند). خالی = صدای آنلاین ندارد. */
    val collabAudioRev: String = ""
) {
    /** اگر این واژه کش یک واژهٔ آنلاین است، شناسهٔ سند Firestore را می‌دهد. */
    fun remoteDocId(): String? =
        if (id.startsWith(REMOTE_PREFIX)) id.removePrefix(REMOTE_PREFIX) else null

    /** نسخهٔ بدون اثر مشارکتی؛ برای کپی واژه از دیکشنری مشارکتی به دیکشنری شخصی. */
    fun withoutCollab(): WordEntity = copy(
        collabLocked = false, collabLockedBy = "", collabLockRole = "",
        collabAuthorName = "", collabEditorName = "", collabAudioRev = ""
    )

    companion object {
        const val REMOTE_PREFIX = "remote:"
    }
}

/** واژه‌های مورد علاقه (userFavorites در سند). */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val wordId: String,
    val addedAt: Long = System.currentTimeMillis()
)

/** تاریخچهٔ دانلود/به‌روزرسانی/حذف دیکشنری‌های رسمی (downloadHistory در سند). */
@Entity(tableName = "download_history")
data class DownloadHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val remoteId: String,
    val name: String,
    val version: Int,
    val wordCount: Int,
    val sizeBytes: Long,
    val kind: String,          // install | update | delete
    val atTime: Long = System.currentTimeMillis()
)

data class DictionaryWithCount(
    @Embedded val dictionary: DictionaryEntity,
    val wordCount: Int
)

data class LangCount(val language: String, val cnt: Int)

class Converters {
    private val gson = Gson()
    private val listType = object : TypeToken<List<String>>() {}.type

    @TypeConverter
    fun fromList(value: List<String>?): String = gson.toJson(value ?: emptyList<String>())

    @TypeConverter
    fun toList(value: String?): List<String> {
        if (value.isNullOrEmpty()) return emptyList()
        return try {
            gson.fromJson<List<String>>(value, listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}

@Dao
interface DictionaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(d: DictionaryEntity)

    @Query("SELECT * FROM dictionaries WHERE id = :id")
    suspend fun byId(id: String): DictionaryEntity?

    @Query("SELECT * FROM dictionaries WHERE name = :name AND kind IN ('personal','imported') LIMIT 1")
    suspend fun editableByName(name: String): DictionaryEntity?

    @Query(
        "SELECT d.*, (SELECT COUNT(*) FROM words w WHERE w.dictionaryId = d.id) AS wordCount " +
            "FROM dictionaries d " +
            "ORDER BY CASE d.kind WHEN 'official' THEN 0 WHEN 'downloaded' THEN 1 WHEN 'personal' THEN 2 WHEN 'collab' THEN 3 WHEN 'imported' THEN 4 ELSE 5 END, d.name"
    )
    suspend fun allWithCount(): List<DictionaryWithCount>

    @Query("SELECT * FROM dictionaries WHERE kind IN ('personal','imported') ORDER BY name")
    suspend fun editable(): List<DictionaryEntity>

    /** دیکشنری‌های قابل‌ویرایش + مشارکتی (برای فرم افزودن واژه؛ دسترسی واقعی را قوانین مشارکتی تعیین می‌کنند). */
    @Query("SELECT * FROM dictionaries WHERE kind IN ('personal','imported','collab') ORDER BY name")
    suspend fun writable(): List<DictionaryEntity>

    @Query("SELECT * FROM dictionaries WHERE kind = 'collab' ORDER BY name")
    suspend fun collabs(): List<DictionaryEntity>

    @Query("DELETE FROM dictionaries WHERE id = :id")
    suspend fun delete(id: String)

    /** امضای زندهٔ جدول دیکشنری‌ها (زبان/خط پیش‌فرض هر دیکشنری در بازی واژگان به کار می‌آید). */
    @Query("SELECT COUNT(*) || ':' || IFNULL(SUM(updatedAt), 0) FROM dictionaries")
    fun observeSignature(): Flow<String>
}

/** ستون‌های سبکِ هر واژه برای تطبیق شکل دست‌خط با نگارش واژه‌ها (بدون بارگیری کل رکورد). */
data class WordGlyphRow(
    val id: String,
    val term: String,
    val farsi: String,
    val script: String,
    val language: String,
    val iranianWriting: String,
    val latinWriting: String,
    val arabicWriting: String,
    val updatedAt: Long
)

@Dao
interface WordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(w: WordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<WordEntity>)

    @Query("SELECT * FROM words WHERE id = :id")
    suspend fun byId(id: String): WordEntity?

    @Query("DELETE FROM words WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM words WHERE dictionaryId = :dictId")
    suspend fun deleteByDictionary(dictId: String)

    @Query("DELETE FROM words WHERE dictionaryId = :dictId AND id IN (:ids)")
    suspend fun deleteIn(dictId: String, ids: List<String>)

    @Query("SELECT * FROM words WHERE dictionaryId = :dictId ORDER BY createdAt")
    suspend fun allIn(dictId: String): List<WordEntity>

    @Query("SELECT termKey FROM words WHERE dictionaryId = :dictId")
    suspend fun termKeysIn(dictId: String): List<String>

    @Query("SELECT COUNT(*) FROM words WHERE dictionaryId = :dictId AND termKey = :termKey AND id != :excludeId")
    suspend fun countDuplicates(dictId: String, termKey: String, excludeId: String): Int

    @Query("SELECT COUNT(*) FROM words")
    suspend fun totalCount(): Int

    /** امضای محتوای جدول words؛ با تغییرش فهرست FTS دوباره ساخته می‌شود. */
    @Query("SELECT COUNT(*) || ':' || IFNULL(MAX(rowid), 0) || ':' || IFNULL(SUM(updatedAt), 0) FROM words")
    suspend fun signature(): String

    /** امضای زندهٔ جدول واژه‌ها (همان ساختار [signature])؛ بازی واژگان با آن تغییر دیکشنری‌ها را خودکار می‌بیند. */
    @Query("SELECT COUNT(*) || ':' || IFNULL(MAX(rowid), 0) || ':' || IFNULL(SUM(updatedAt), 0) FROM words")
    fun observeSignature(): Flow<String>

    @RawQuery
    suspend fun raw(query: SupportSQLiteQuery): List<WordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE wordId = :id")
    suspend fun removeFavorite(id: String)

    @Query("SELECT COUNT(*) FROM favorites WHERE wordId = :id")
    suspend fun isFavorite(id: String): Int

    @Query("SELECT wordId FROM favorites")
    suspend fun favoriteIds(): List<String>

    @Insert
    suspend fun addHistory(h: DownloadHistoryEntity)

    @Query("SELECT * FROM download_history ORDER BY atTime DESC LIMIT :n")
    suspend fun history(n: Int): List<DownloadHistoryEntity>

    @Query("SELECT searchTerms FROM words WHERE searchBlob LIKE :pat LIMIT 80")
    suspend fun termsLike(pat: String): List<String>

    @Query("SELECT phonetic FROM words WHERE phonetic != '' LIMIT 4000")
    suspend fun phonetics(): List<String>

    @Query("SELECT farsi FROM words WHERE farsi != '' LIMIT 4000")
    suspend fun farsis(): List<String>

    /** تطبیق دقیق یک توکن نرمال‌شده با searchTerms (به‌صورت JSON، پس با گیومه دقیق جور می‌شود). */
    @Query("SELECT * FROM words WHERE script = :script AND searchTerms LIKE '%\"' || :k || '\"%' LIMIT 8")
    suspend fun findByScript(k: String, script: String): List<WordEntity>

    @Query("SELECT * FROM words WHERE language = :lang AND searchTerms LIKE '%\"' || :k || '\"%' LIMIT 20")
    suspend fun findByLanguage(k: String, lang: String): List<WordEntity>

    @Query("SELECT language, COUNT(*) AS cnt FROM words GROUP BY language")
    suspend fun countsByLanguage(): List<LangCount>

    /**
     * sort: 0 = آوانگاری، 1 = الفبایی فارسی (سه حرف اول با ترتیب الفبای فارسی)، 2 = تازه‌ترین، 3 = قدیمی‌ترین.
     * alpha: رشتهٔ الفبای فارسی برای مرتب‌سازی.
     */
    @Query(
        "SELECT * FROM words WHERE " +
            "(:dictId = '' OR dictionaryId = :dictId) AND " +
            "(:lang = '' OR language = :lang) AND " +
            "(:pos = '' OR partOfSpeech = :pos) AND " +
            "(:script = '' OR script = :script) AND " +
            "(:fav = 0 OR id IN (SELECT wordId FROM favorites)) AND " +
            "(:voice = 0 OR audioPath != '' OR audioUrl LIKE 'https://%') AND " +
            "(:q = '' OR searchBlob LIKE '%' || :q || '%') " +
            "ORDER BY " +
            "CASE WHEN :sort = 2 THEN createdAt END DESC, " +
            "CASE WHEN :sort = 3 THEN createdAt END ASC, " +
            "CASE WHEN :sort = 1 THEN instr(:alpha, substr(REPLACE(REPLACE(farsi,'ي','ی'),'ك','ک'),1,1)) END ASC, " +
            "CASE WHEN :sort = 1 THEN instr(:alpha, substr(REPLACE(REPLACE(farsi,'ي','ی'),'ك','ک'),2,1)) END ASC, " +
            "CASE WHEN :sort = 1 THEN instr(:alpha, substr(REPLACE(REPLACE(farsi,'ي','ی'),'ك','ک'),3,1)) END ASC, " +
            "CASE WHEN :sort = 1 THEN farsi END ASC, " +
            "phonetic COLLATE NOCASE, farsi LIMIT :limit OFFSET :offset"
    )
    suspend fun search(
        q: String,
        dictId: String,
        lang: String,
        pos: String,
        script: String,
        fav: Int,
        voice: Int,
        sort: Int,
        alpha: String,
        limit: Int,
        offset: Int
    ): List<WordEntity>

    @Query("SELECT DISTINCT script FROM words WHERE script != '' ORDER BY script")
    suspend fun distinctScripts(): List<String>

    /** همهٔ واژه‌ها (یا فقط یک دبیره) با ستون‌های لازم برای تطبیق شکل؛ [script] خالی = همهٔ دبیره‌ها. */
    @Query("SELECT id, term, farsi, script, language, iranianWriting, latinWriting, arabicWriting, updatedAt FROM words WHERE term != '' AND (:script = '' OR script = :script)")
    suspend fun glyphRows(script: String): List<WordGlyphRow>

    /** نام همهٔ فایل‌های صوتی دستی که به واژه‌ای وصل‌اند (برای پاک‌سازی فایل‌های بی‌صاحب). */
    @Query("SELECT audioPath FROM words WHERE audioPath != ''")
    suspend fun audioPaths(): List<String>

    @Query("SELECT * FROM words WHERE dictionaryId = :dictId AND audioPath != ''")
    suspend fun withAudioIn(dictId: String): List<WordEntity>

    /** همهٔ واژه‌های چند دیکشنری (برای یافتن واژه‌های تکراری). */
    @Query("SELECT * FROM words WHERE dictionaryId IN (:ids) AND termKey != '' ORDER BY createdAt")
    suspend fun allInDictionaries(ids: List<String>): List<WordEntity>

    /** واژه‌هایی با همین شکل نرمال‌شده در همهٔ دیکشنری‌ها (برای واژهٔ روز). */
    @Query("SELECT * FROM words WHERE termKey = :k AND termKey != '' LIMIT 40")
    suspend fun byTermKey(k: String): List<WordEntity>

    /** واژه‌هایی در زبان‌های دیگر با همین معنی فارسی (farsi باید با ی/ک فارسی نرمال شده باشد). */
    @Query(
        "SELECT * FROM words WHERE language != :lang AND id != :id AND farsi != '' AND " +
            "REPLACE(REPLACE(farsi,'ي','ی'),'ك','ک') = :farsi ORDER BY language LIMIT 30"
    )
    suspend fun sameMeaningElsewhere(farsi: String, lang: String, id: String): List<WordEntity>

    /** واژه‌هایی که term (یا خط ایرانی) با p شروع می‌شود؛ len = تعداد کدپوینت‌های p (SQLite نویسه‌شمار است). */
    @Query(
        "SELECT * FROM words WHERE substr(term,1,:len) = :p OR " +
            "(iranianWriting != '' AND substr(iranianWriting,1,:len) = :p) ORDER BY length(term), term LIMIT :n"
    )
    suspend fun byPrefix(p: String, len: Int, n: Int): List<WordEntity>
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE dictionaries ADD COLUMN defaultFont TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE dictionaries ADD COLUMN customFields TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE words ADD COLUMN custom TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`wordId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`wordId`))")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `download_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`remoteId` TEXT NOT NULL, `name` TEXT NOT NULL, `version` INTEGER NOT NULL, " +
                "`wordCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `kind` TEXT NOT NULL, `atTime` INTEGER NOT NULL)"
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE words ADD COLUMN audioPath TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN iranianWriting TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN showIranian INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE words ADD COLUMN sourceBook TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN sourceKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN sourcePage INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE words ADD COLUMN cognates TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE words ADD COLUMN latinWriting TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN arabicWriting TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN phonemic TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN showHandwriting INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE handwritings ADD COLUMN phonemic TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE handwritings ADD COLUMN latinWriting TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE handwritings ADD COLUMN arabicWriting TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE handwritings ADD COLUMN iranianWriting TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE dictionaries ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE dictionaries ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE dictionaries ADD COLUMN collabOpen INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE words ADD COLUMN collabLocked INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE words ADD COLUMN collabLockedBy TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN collabLockRole TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN collabAuthorName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE words ADD COLUMN collabEditorName TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE words ADD COLUMN collabAudioRev TEXT NOT NULL DEFAULT ''")
    }
}

@Database(
    entities = [DictionaryEntity::class, WordEntity::class, FavoriteEntity::class, DownloadHistoryEntity::class, HandwritingEntity::class, QuickWordEntity::class],
    version = 10,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class DictionaryDatabase : RoomDatabase() {
    abstract fun dictionaryDao(): DictionaryDao
    abstract fun wordDao(): WordDao
    abstract fun handwritingDao(): HandwritingDao
    abstract fun quickWordDao(): QuickWordDao

    companion object {
        @Volatile
        private var instance: DictionaryDatabase? = null

        fun get(context: Context): DictionaryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DictionaryDatabase::class.java,
                    "dabirelrani_dictionary.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    // جدول جستجوی متن کامل (FTS4). tokenizer=simple همهٔ نویسه‌های غیر ASCII را جزو واژه می‌گیرد،
                    // پس خط میخی، پهلوی کتابی (ناحیهٔ PUA) و فارسی درست ایندکس می‌شوند.
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS word_fts USING fts4(body, tokenize=simple)")
                        }
                    })
                    .build().also { instance = it }
            }
    }
}
