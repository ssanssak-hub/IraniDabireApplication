package com.example.persianfontkeyboard.dictionary

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * خروجی/ورودی دیکشنری با فرمت SQLite: یک فایل استاندارد .sqlite که با هر ابزار SQLite (DB Browser، Python…) باز می‌شود.
 *  - جدول meta(key, value): name, description, language, script, direction, version, author, createdAt, defaultFont, customFields
 *  - جدول words: ستون‌های متنی؛ فهرست‌ها (examples، synonyms…) و custom به‌صورت JSON.
 */
/** صدای یک واژه برای نوشتن در SQLite: یا blob (جاسازی‌شده) یا fileName (فایل مجزا). */
class SqliteAudio(val ext: String, val blob: ByteArray?, val fileName: String?)

object DictionarySqlite {
    private val gson = Gson()
    private val listType = object : TypeToken<List<String>>() {}.type
    private val mapType = object : TypeToken<Map<String, String>>() {}.type
    private val MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.ISO_8859_1)

    fun looksLikeSqlite(c: Context, uri: Uri): Boolean = try {
        c.contentResolver.openInputStream(uri)?.use { s ->
            val head = ByteArray(16)
            s.read(head) == 16 && head.contentEquals(MAGIC)
        } ?: false
    } catch (e: Exception) {
        false
    }

    /**
     * @param includeAudioUrl اگر false باشد ستون audioUrl خالی نوشته می‌شود (خروجی «کاملاً بدون صدا»).
     * @param audioFolder نام پوشهٔ صدا‌های مجزا (در meta ذخیره می‌شود).
     * @param audioFor برای هر واژه (اندیس، واژه) صدای قابل‌نوشتن را برمی‌گرداند؛ null یعنی بدون صدا.
     */
    fun write(
        target: File, d: DictionaryEntity, words: List<WordEntity>,
        includeAudioUrl: Boolean = true,
        audioFolder: String? = null,
        fileId: String? = null,
        audioFor: ((Int, WordEntity) -> SqliteAudio?)? = null
    ) {
        if (target.exists()) target.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(target, null)
        try {
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT)")
            db.execSQL(
                "CREATE TABLE words (term TEXT NOT NULL, farsi TEXT, english TEXT, phonetic TEXT, language TEXT, " +
                    "script TEXT, partOfSpeech TEXT, etymology TEXT, notes TEXT, examples TEXT, synonyms TEXT, " +
                    "antonyms TEXT, tags TEXT, searchTerms TEXT, audioUrl TEXT, imageUrl TEXT, status TEXT, custom TEXT, " +
                    "iranianWriting TEXT, showIranian INTEGER, " +
                    "latinWriting TEXT, arabicWriting TEXT, phonemic TEXT, showHandwriting INTEGER, " +
                    "sourceBook TEXT, sourceKey TEXT, sourcePage INTEGER, cognates TEXT, " +
                    "audioExt TEXT, audioFile TEXT, audioBlob BLOB)"
            )
            db.beginTransaction()
            try {
                val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                val baseMeta = mapOf(
                    "format" to "dabirelrani-dictionary",
                    "formatVersion" to "1",
                    "name" to d.name, "description" to d.description,
                    "language" to (if (d.language == "multi") "multi" else LanguageCatalog.label(d.language)),
                    "script" to d.script, "direction" to d.direction, "version" to d.version.toString(),
                    "author" to d.authorName, "createdAt" to df.format(Date(d.createdAt)),
                    "defaultFont" to d.defaultFont, "customFields" to d.customFields,
                    "wordCount" to words.size.toString()
                )
                var meta = if (audioFolder != null) baseMeta + ("audioFolder" to audioFolder) else baseMeta
                if (fileId != null) meta = meta + ("fileId" to fileId)
                for ((k, v) in meta) {
                    db.insert("meta", null, ContentValues().apply { put("key", k); put("value", v) })
                }
                for ((i, w) in words.withIndex()) {
                    val audio = audioFor?.invoke(i, w)
                    db.insert("words", null, ContentValues().apply {
                        put("term", w.term); put("farsi", w.farsi); put("english", w.english)
                        put("phonetic", w.phonetic); put("language", LanguageCatalog.label(w.language))
                        put("script", w.script); put("partOfSpeech", w.partOfSpeech)
                        put("etymology", w.etymology); put("notes", w.notes)
                        put("examples", gson.toJson(w.examples)); put("synonyms", gson.toJson(w.synonyms))
                        put("antonyms", gson.toJson(w.antonyms)); put("searchTerms", gson.toJson(w.searchTerms))
                        put("tags", gson.toJson(w.tags)); put("audioUrl", if (includeAudioUrl) w.audioUrl else ""); put("imageUrl", w.imageUrl)
                        put("status", w.status); put("custom", w.custom)
                        put("iranianWriting", w.iranianWriting); put("showIranian", if (w.showIranian) 1 else 0)
                        put("latinWriting", w.latinWriting); put("arabicWriting", w.arabicWriting)
                        put("phonemic", w.phonemic); put("showHandwriting", if (w.showHandwriting) 1 else 0)
                        put("sourceBook", w.sourceBook); put("sourceKey", w.sourceKey)
                        put("sourcePage", w.sourcePage); put("cognates", w.cognates)
                        put("audioExt", audio?.ext); put("audioFile", audio?.fileName); put("audioBlob", audio?.blob)
                    })
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            db.version = 1
        } finally {
            db.close()
        }
    }

    private fun jsonList(s: String?): List<String>? = try {
        if (s.isNullOrBlank()) null else gson.fromJson<List<String>>(s, listType)
    } catch (e: Exception) {
        null
    }

    /** فایل SQLite را (به‌صورت فقط‌خواندنی) می‌خواند و به همان ساختار JSON برنامه برمی‌گرداند. */
    fun read(c: Context, uri: Uri): DictFile {
        val tmp = File(c.cacheDir, "import_${System.currentTimeMillis()}.sqlite")
        try {
            c.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                ?: throw IllegalStateException("فایل خوانده نشد.")
            val db = SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                val meta = HashMap<String, String>()
                db.rawQuery("SELECT key, value FROM meta", null).use { cur ->
                    while (cur.moveToNext()) meta[cur.getString(0)] = cur.getString(1) ?: ""
                }
                val words = ArrayList<WordJson>()
                db.rawQuery("SELECT * FROM words", null).use { cur ->
                    fun s(name: String): String? = cur.getColumnIndex(name).let { if (it >= 0) cur.getString(it) else null }
                    fun blob(name: String): ByteArray? = cur.getColumnIndex(name).let {
                        if (it >= 0 && !cur.isNull(it)) cur.getBlob(it) else null
                    }
                    while (cur.moveToNext()) {
                        words.add(
                            WordJson(
                                term = s("term"), farsi = s("farsi"), english = s("english"), phonetic = s("phonetic"),
                                language = s("language"), script = s("script"), partOfSpeech = s("partOfSpeech"),
                                etymology = s("etymology"), notes = s("notes"),
                                examples = jsonList(s("examples")), synonyms = jsonList(s("synonyms")),
                                antonyms = jsonList(s("antonyms")), searchTerms = jsonList(s("searchTerms")),
                                tags = jsonList(s("tags")), audioUrl = s("audioUrl"), imageUrl = s("imageUrl"),
                                status = s("status"),
                                audioData = blob("audioBlob")?.takeIf { it.isNotEmpty() }
                                    ?.let { Base64.encodeToString(it, Base64.NO_WRAP) },
                                audioExt = s("audioExt")?.takeIf { it.isNotBlank() },
                                audioFile = s("audioFile")?.takeIf { it.isNotBlank() },
                                iranianWriting = s("iranianWriting")?.takeIf { it.isNotBlank() },
                                showIranian = s("showIranian")?.let { it == "1" || it.equals("true", true) },
                                latinWriting = s("latinWriting")?.takeIf { it.isNotBlank() },
                                arabicWriting = s("arabicWriting")?.takeIf { it.isNotBlank() },
                                phonemic = s("phonemic")?.takeIf { it.isNotBlank() },
                                showHandwriting = s("showHandwriting")?.let { it == "1" || it.equals("true", true) },
                                sourceBook = s("sourceBook")?.takeIf { it.isNotBlank() },
                                sourceKey = s("sourceKey")?.takeIf { it.isNotBlank() },
                                sourcePage = s("sourcePage")?.toIntOrNull()?.takeIf { it > 0 },
                                cognates = s("cognates")?.takeIf { it.isNotBlank() }
                                    ?.let { CognateJson.parse(it) }?.ifEmpty { null },
                                custom = try {
                                    s("custom")?.takeIf { it.isNotBlank() }?.let { gson.fromJson<Map<String, String>>(it, mapType) }
                                } catch (e: Exception) {
                                    null
                                }
                            )
                        )
                    }
                }
                val fields = CustomFieldsJson.parseFields(meta["customFields"]).map { CustomFieldJson(it.name, it.type) }
                return DictFile(
                    DictMeta(
                        name = meta["name"], description = meta["description"], language = meta["language"],
                        script = meta["script"], direction = meta["direction"],
                        version = meta["version"]?.toIntOrNull(), createdAt = meta["createdAt"],
                        author = meta["author"], wordCount = words.size,
                        defaultFont = meta["defaultFont"], customFields = fields.ifEmpty { null },
                        audioFolder = meta["audioFolder"]?.takeIf { it.isNotBlank() },
                        fileId = meta["fileId"]?.takeIf { it.isNotBlank() }
                    ),
                    words
                )
            } finally {
                db.close()
            }
        } finally {
            tmp.delete()
        }
    }
}
