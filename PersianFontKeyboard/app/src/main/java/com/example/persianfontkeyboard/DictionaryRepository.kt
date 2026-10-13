package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.CommonWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import androidx.sqlite.db.SimpleSQLiteQuery
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class ImportMode { NEW, MERGE, REPLACE }

class ImportPreview(
    val meta: DictMeta?,
    val words: List<WordEntity>,
    val invalid: Int,
    val duplicatesInFile: Int,
    /** دیکشنری قابل‌ویرایشی که هم‌نام این فایل است (برای تشخیص تداخل). */
    val existing: DictionaryEntity?,
    val name: String
)

/** تنها نقطهٔ دسترسی به داده‌های محلی (Room). اول محلی، بعد آنلاین. */
class DictionaryRepository private constructor(private val app: Context) {

    init {
        LanguageCatalog.init(app)
    }

    private val db = DictionaryDatabase.get(app)
    private val dictDao = db.dictionaryDao()
    private val wordDao = db.wordDao()
    private val seedMutex = Mutex()

    companion object {
        const val OFFICIAL_ID = "official_common_words"
        const val CACHE_ID = "community_cache"
        const val DEFAULT_PERSONAL_ID = "personal_default"
        private const val SEED_VERSION = 1
        private const val PREFS = "dictionary_prefs"
        const val SORT_RELEVANCE = 4
        const val PERSIAN_ALPHABET = "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"

        @Volatile
        private var instance: DictionaryRepository? = null

        fun get(context: Context): DictionaryRepository =
            instance ?: synchronized(this) {
                instance ?: DictionaryRepository(context.applicationContext).also { instance = it }
            }
    }

    // ------------------------------------------------------------------ بذر اولیه

    fun languageIdFor(script: AncientScript): String = when (script) {
        AncientScript.OLD_PERSIAN -> "old_persian"
        AncientScript.AVESTAN -> "avestan"
        AncientScript.INSCR_PARTHIAN -> "parthian"
        AncientScript.INSCR_PAHLAVI, AncientScript.PSALTER_PAHLAVI, AncientScript.BOOK_PAHLAVI -> "middle_persian"
        AncientScript.MANICHAEAN -> "manichaean"
        AncientScript.IMPERIAL_ARAMAIC -> "aramaic"
    }

    /** واژگان کاربردی و معروفِ همراه برنامه را (یک‌بار) در دیتابیس می‌ریزد. */
    suspend fun ensureSeeded() {
        seedMutex.withLock {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getInt("seed_version", 0) < SEED_VERSION) {
                withContext(Dispatchers.Default) {
                    val now = System.currentTimeMillis()
                    dictDao.upsert(
                        DictionaryEntity(
                            id = OFFICIAL_ID,
                            name = "واژگان کاربردی و معروف",
                            description = "واژه‌های پرکاربرد دبیره‌های باستانی، همراه برنامه",
                            language = "multi",
                            kind = DictKind.OFFICIAL,
                            authorName = "دبیره ایرانی",
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    val list = ArrayList<WordEntity>()
                    for (script in AncientScript.values()) {
                        for (cw in CommonWords.forScript(script)) {
                            val glyph = try { cw.converted() } catch (e: Exception) { "" }
                            if (glyph.isBlank()) continue
                            list.add(
                                WordEntity(
                                    id = "official:${script.name}:${cw.input}",
                                    dictionaryId = OFFICIAL_ID,
                                    term = glyph,
                                    farsi = cw.meaning,
                                    phonetic = cw.latin,
                                    language = languageIdFor(script),
                                    script = script.title,
                                    status = "approved",
                                    contributorId = "admin",
                                    createdAt = now,
                                    updatedAt = now
                                ).reindexed()
                            )
                        }
                    }
                    wordDao.insertAll(list)
                }
                prefs.edit().putInt("seed_version", SEED_VERSION).apply()
            }
        }
    }

    // ------------------------------------------------------------------ جستجو

    suspend fun search(
        query: String,
        language: String,
        pos: String,
        dictId: String,
        limit: Int,
        offset: Int,
        sort: Int = 0,
        script: String = "",
        favOnly: Boolean = false
    ): List<WordEntity> {
        val q = TextNormalizer.normalize(query).replace("%", "").replace("_", "")
        val dbSort = if (sort == SORT_RELEVANCE) 0 else sort
        // اول جستجوی متن کامل (FTS4، پیشوندی و سریع)؛ اگر چیزی نبود، جستجوی زیررشته‌ای (LIKE)
        var rows: List<WordEntity>? = null
        if (q.isNotEmpty()) {
            rows = try {
                ftsSearch(q, language, pos, dictId, script, favOnly, dbSort, limit, offset)
            } catch (e: Exception) {
                null
            }
        }
        val result = rows ?: wordDao.search(
            q, dictId, language, pos, script, if (favOnly) 1 else 0, dbSort, PERSIAN_ALPHABET, limit, offset
        )
        return if (sort == SORT_RELEVANCE && q.isNotEmpty()) {
            SearchRanker.get(app).rank(q, result, wordDao.favoriteIds().toSet())
        } else {
            result
        }
    }

    // ------------------------------------------------------------------ FTS4

    private val ftsMutex = Mutex()

    private suspend fun ensureFts() {
        ftsMutex.withLock {
            val sig = wordDao.signature()
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (p.getString("fts_sig", null) != sig) {
                withContext(Dispatchers.IO) {
                    val sdb = db.openHelper.writableDatabase
                    sdb.beginTransaction()
                    try {
                        sdb.execSQL("DELETE FROM word_fts")
                        sdb.execSQL("INSERT INTO word_fts(docid, body) SELECT rowid, searchBlob FROM words")
                        sdb.setTransactionSuccessful()
                    } finally {
                        sdb.endTransaction()
                    }
                }
                p.edit().putString("fts_sig", sig).apply()
            }
        }
    }

    private fun orderSql(sort: Int): String {
        val rep = "REPLACE(REPLACE(farsi,'ي','ی'),'ك','ک')"
        return when (sort) {
            2 -> "createdAt DESC, phonetic COLLATE NOCASE, farsi"
            3 -> "createdAt ASC, phonetic COLLATE NOCASE, farsi"
            1 -> "instr('$PERSIAN_ALPHABET', substr($rep,1,1)), instr('$PERSIAN_ALPHABET', substr($rep,2,1)), " +
                "instr('$PERSIAN_ALPHABET', substr($rep,3,1)), farsi, phonetic COLLATE NOCASE"
            else -> "phonetic COLLATE NOCASE, farsi"
        }
    }

    /** null = FTS برای این جستجو کاربرد ندارد (یا نتیجه‌ای نداشت) و باید LIKE استفاده شود. */
    private suspend fun ftsSearch(
        q: String, lang: String, pos: String, dictId: String, script: String,
        fav: Boolean, sort: Int, limit: Int, offset: Int
    ): List<WordEntity>? = withContext(Dispatchers.IO) {
        val tokens = q.split(Regex("[^\\p{L}\\p{N}\\u0080-\\uFFFF]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return@withContext null
        ensureFts()
        val match = tokens.joinToString(" ") { "$it*" }
        val sql = "SELECT * FROM words WHERE rowid IN (SELECT docid FROM word_fts WHERE word_fts MATCH ?) " +
            "AND (? = '' OR dictionaryId = ?) AND (? = '' OR language = ?) AND (? = '' OR partOfSpeech = ?) " +
            "AND (? = '' OR script = ?) AND (? = 0 OR id IN (SELECT wordId FROM favorites)) " +
            "ORDER BY ${orderSql(sort)} LIMIT ? OFFSET ?"
        fun args(l: Int, o: Int): Array<Any?> =
            arrayOf(match, dictId, dictId, lang, lang, pos, pos, script, script, if (fav) 1 else 0, l, o)
        val rows = wordDao.raw(SimpleSQLiteQuery(sql, args(limit, offset)))
        when {
            rows.isNotEmpty() -> rows
            // صفحهٔ بعدی خالی: اگر صفحهٔ اول نتیجه داشت یعنی فهرست تمام شده، وگرنه حالت LIKE
            offset > 0 -> if (wordDao.raw(SimpleSQLiteQuery(sql, args(1, 0))).isNotEmpty()) emptyList() else null
            else -> null
        }
    }

    // ------------------------------------------------------------------ علاقه‌مندی‌ها و تاریخچهٔ دانلود

    suspend fun isFavorite(id: String): Boolean = wordDao.isFavorite(id) > 0

    suspend fun setFavorite(id: String, on: Boolean) {
        if (on) wordDao.addFavorite(FavoriteEntity(id)) else wordDao.removeFavorite(id)
    }

    suspend fun favoriteIds(): Set<String> = wordDao.favoriteIds().toSet()

    suspend fun downloadHistory(n: Int = 60): List<DownloadHistoryEntity> = wordDao.history(n)

    suspend fun recordDownload(remote: RemoteDictionary, count: Int, kind: String) {
        wordDao.addHistory(
            DownloadHistoryEntity(
                remoteId = remote.id, name = remote.name, version = remote.version,
                wordCount = count, sizeBytes = remote.sizeBytes, kind = kind
            )
        )
    }

    /** نگاشت شناسهٔ دیکشنری ← کلید فونت پیش‌فرض (فقط دیکشنری‌هایی که فونت دارند). */
    suspend fun dictionaryFonts(): Map<String, String> =
        dictDao.allWithCount().filter { it.dictionary.defaultFont.isNotBlank() }
            .associate { it.dictionary.id to it.dictionary.defaultFont }

    /** دبیره‌هایی که واقعاً در دیتابیس واژه دارند (برای فیلتر جستجو). */
    suspend fun scripts(): List<String> = wordDao.distinctScripts()

    // ---- متن خروجی (برای اشتراک‌گذاری بدون فایل انتخابی)
    suspend fun jsonText(dictId: String): String = withContext(Dispatchers.IO) {
        val d = dictDao.byId(dictId) ?: throw IllegalStateException("دیکشنری پیدا نشد.")
        val words = wordDao.allIn(dictId)
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        DictionaryJson.toJson(
            DictFile(
                dictionary = DictMeta(
                    name = d.name, description = d.description,
                    language = if (d.language == "multi") "multi" else LanguageCatalog.label(d.language),
                    script = d.script, direction = d.direction, version = d.version,
                    createdAt = df.format(Date(d.createdAt)), author = d.authorName, wordCount = words.size,
                    defaultFont = d.defaultFont,
                    customFields = CustomFieldsJson.parseFields(d.customFields).map { CustomFieldJson(it.name, it.type) }
                ),
                words = words.map { DictionaryJson.fromWord(it, app, AudioStore.EMBED_FILE_BYTES) }
            )
        )
    }

    suspend fun csvText(dictId: String): String = withContext(Dispatchers.IO) {
        "\uFEFF" + DictionaryCsv.toCsv(wordDao.allIn(dictId))
    }

    /**
     * بهترین واژهٔ دیکشنری برای یک توکن در دبیرهٔ داده‌شده؛ اول هم‌دبیره، بعد هم‌زبان (فقط واژه‌هایی که
     * دبیره‌شان از دبیره‌های داخلی برنامه نیست). اولویت با واژه‌ای است که آوانگاری‌اش دقیقاً همان توکن باشد.
     */
    suspend fun lookupToken(token: String, script: AncientScript): WordEntity? {
        val k = TextNormalizer.normalize(token)
        if (k.isEmpty()) return null
        fun best(list: List<WordEntity>): WordEntity? =
            list.firstOrNull { TextNormalizer.normalize(it.phonetic) == k }
                ?: list.firstOrNull { it.termKey == k }
                ?: list.firstOrNull()
        best(wordDao.findByScript(k, script.title))?.let { return it }
        val titles = AncientScript.values().map { it.title }.toSet()
        return best(wordDao.findByLanguage(k, languageIdFor(script)).filter { it.script !in titles })
    }

    /** پیشنهاد خودکار هنگام تایپ: کلمات کلیدیِ شروع‌شده با عبارت، به ترتیب فراوانی. */
    suspend fun suggest(prefix: String, limit: Int = 8): List<String> {
        val p = TextNormalizer.normalize(prefix).replace("%", "").replace("_", "")
        if (p.isEmpty()) return emptyList()
        val rows = wordDao.termsLike("%$p%")
        val gson = Gson()
        val type = object : TypeToken<List<String>>() {}.type
        val counts = HashMap<String, Int>()
        for (r in rows) {
            val list: List<String> = try { gson.fromJson(r, type) } catch (e: Exception) { emptyList() }
            for (t in list) if (t.startsWith(p) && t != p && t.length <= 30) counts[t] = (counts[t] ?: 0) + 1
        }
        return counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }.take(limit)
    }

    /** «منظورتان این بود؟»: نزدیک‌ترین واژه‌ها با فاصلهٔ ویرایشی (۱ برای واژهٔ کوتاه، ۲ برای بلندتر). */
    suspend fun fuzzy(query: String, limit: Int = 5): List<String> = withContext(Dispatchers.Default) {
        val q = TextNormalizer.normalize(query)
        if (q.length < 3) return@withContext emptyList<String>()
        val maxD = if (q.length <= 4) 1 else 2
        val cands = (wordDao.phonetics() + wordDao.farsis()).flatMap { TextNormalizer.tokens(it) }.distinct()
        cands.map { it to StringDistance.levenshtein(q, it, maxD) }
            .filter { it.second in 1..maxD }
            .sortedBy { it.second }
            .map { it.first }
            .take(limit)
    }

    suspend fun restoreDictionary(d: DictionaryEntity, words: List<WordEntity>) {
        wordDao.deleteByDictionary(d.id)
        dictDao.upsert(d)
        wordDao.insertAll(words.map { it.copy(dictionaryId = d.id) })
    }

    suspend fun cacheRemote(words: List<WordEntity>) {
        if (words.isEmpty()) return
        if (dictDao.byId(CACHE_ID) == null) {
            dictDao.upsert(
                DictionaryEntity(
                    id = CACHE_ID,
                    name = "واژگان جامعه (کش آنلاین)",
                    description = "واژه‌های تأییدشده‌ای که از فضای آنلاین دریافت شده‌اند",
                    language = "multi",
                    kind = DictKind.CACHE
                )
            )
        }
        wordDao.insertAll(words)
    }

    // ------------------------------------------------------------------ دیکشنری‌ها

    suspend fun dictionary(id: String): DictionaryEntity? = dictDao.byId(id)
    suspend fun allDictionaries(): List<DictionaryWithCount> = dictDao.allWithCount()
    suspend fun saveDictionary(d: DictionaryEntity) = dictDao.upsert(d.copy(updatedAt = System.currentTimeMillis()))

    /** دیکشنری‌های قابل‌ویرایش؛ اگر هیچ نبود، «دیکشنری شخصی من» ساخته می‌شود. */
    suspend fun editableDictionaries(): List<DictionaryEntity> {
        var list = dictDao.editable()
        if (list.isEmpty()) {
            dictDao.upsert(
                DictionaryEntity(
                    id = DEFAULT_PERSONAL_ID,
                    name = "دیکشنری شخصی من",
                    language = "multi",
                    kind = DictKind.PERSONAL
                )
            )
            list = dictDao.editable()
        }
        return list
    }

    suspend fun createDictionary(
        name: String,
        description: String,
        language: String,
        script: String,
        direction: String,
        author: String,
        font: String = "",
        customFieldsJson: String = "[]"
    ): DictionaryEntity {
        val d = DictionaryEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            description = description,
            language = language,
            script = script,
            direction = direction,
            kind = DictKind.PERSONAL,
            authorName = author,
            defaultFont = font,
            customFields = customFieldsJson
        )
        dictDao.upsert(d)
        return d
    }

    suspend fun deleteDictionary(id: String) {
        wordDao.withAudioIn(id).forEach { AudioStore.delete(app, it.audioPath) }
        wordDao.deleteByDictionary(id)
        dictDao.delete(id)
    }

    // ------------------------------------------------------------------ واژه‌ها

    suspend fun word(id: String): WordEntity? = wordDao.byId(id)
    suspend fun saveWord(w: WordEntity) = wordDao.insert(w)
    suspend fun deleteWord(id: String) {
        wordDao.byId(id)?.let { AudioStore.delete(app, it.audioPath) }
        wordDao.delete(id)
    }
    suspend fun hasDuplicate(dictId: String, termKey: String, excludeId: String): Boolean =
        wordDao.countDuplicates(dictId, termKey, excludeId) > 0

    suspend fun languageCounts(): Map<String, Int> =
        wordDao.countsByLanguage().associate { it.language to it.cnt }

    /** کپی واژه (مثلاً از کش آنلاین) داخل یک دیکشنری شخصی. */
    suspend fun copyWordTo(w: WordEntity, dictId: String): Boolean {
        val key = TextNormalizer.normalize(w.term)
        if (wordDao.countDuplicates(dictId, key, "") > 0) return false
        val now = System.currentTimeMillis()
        wordDao.insert(
            w.copy(
                id = UUID.randomUUID().toString(),
                dictionaryId = dictId,
                createdAt = now,
                updatedAt = now,
                // هر کپی فایل صوتی مستقلِ خودش را دارد تا حذف یکی دیگری را خراب نکند
                audioPath = AudioStore.duplicate(app, w.audioPath)
            ).reindexed()
        )
        return true
    }

    // ------------------------------------------------------------------ ورودی/خروجی JSON

    private fun readText(uri: Uri): String =
        app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: throw IllegalStateException("فایل خوانده نشد.")

    /** فایل را می‌خواند و اعتبارسنجی می‌کند؛ هنوز چیزی در دیتابیس نمی‌نویسد (پیش‌نمایش). */
    suspend fun parseImport(uri: Uri, fallbackName: String): ImportPreview {
        val file = withContext(Dispatchers.IO) {
            try {
                if (DictionarySqlite.looksLikeSqlite(app, uri)) DictionarySqlite.read(app, uri)
                else DictionaryJson.parse(readText(uri))
            } catch (e: Exception) {
                throw IllegalArgumentException("فایل دیکشنری معتبر نیست (JSON، CSV یا SQLite).")
            }
        }
        return buildPreview(file, fallbackName)
    }

    /** از یک DictFile (فایل، QR یا لینک) پیش‌نمایش ورود می‌سازد؛ هنوز چیزی در دیتابیس نمی‌نویسد. */
    suspend fun buildPreview(file: DictFile, fallbackName: String): ImportPreview =
        withContext(Dispatchers.Default) {
            val raw = file.words ?: emptyList()
            val meta = file.dictionary
            val defLang = meta?.language ?: ""
            val defScript = meta?.script ?: ""
            val seen = HashSet<String>()
            var invalid = 0
            var dup = 0
            val out = ArrayList<WordEntity>()
            val now = System.currentTimeMillis()
            for (w in raw) {
                val term = w.term?.trim().orEmpty()
                val farsi = w.farsi?.trim().orEmpty()
                val english = w.english?.trim().orEmpty()
                if (term.isEmpty() || (farsi.isEmpty() && english.isEmpty())) {
                    invalid++
                    continue
                }
                val key = TextNormalizer.normalize(term)
                if (!seen.add(key)) {
                    dup++
                    continue
                }
                val langText = w.language?.takeIf { it.isNotBlank() } ?: defLang
                out.add(
                    WordEntity(
                        id = UUID.randomUUID().toString(),
                        dictionaryId = "",
                        term = term,
                        farsi = farsi,
                        english = english,
                        phonetic = w.phonetic?.trim().orEmpty(),
                        language = LanguageCatalog.find(langText)?.id ?: langText,
                        script = w.script?.takeIf { it.isNotBlank() } ?: defScript,
                        partOfSpeech = w.partOfSpeech?.trim().orEmpty(),
                        etymology = w.etymology?.trim().orEmpty(),
                        notes = w.notes?.trim().orEmpty(),
                        examples = w.examples ?: emptyList(),
                        synonyms = w.synonyms ?: emptyList(),
                        antonyms = w.antonyms ?: emptyList(),
                        tags = w.tags ?: emptyList(),
                        audioUrl = w.audioUrl?.trim().orEmpty(),
                        imageUrl = w.imageUrl?.trim().orEmpty(),
                        status = "approved",
                        contributorId = "import",
                        createdAt = now,
                        updatedAt = now,
                        custom = CustomFieldsJson.valuesToJson(w.custom ?: emptyMap()),
                        audioPath = AudioStore.saveEmbedded(app, w.audioExt, w.audioData),
                        iranianWriting = w.iranianWriting?.trim().orEmpty(),
                        showIranian = w.showIranian ?: true
                    ).reindexed(w.searchTerms ?: emptyList())
                )
            }
            val name = meta?.name?.takeIf { it.isNotBlank() } ?: fallbackName
            ImportPreview(meta, out, invalid, dup, dictDao.editableByName(name), name)
        }

    /** واردکردن نهایی. تعداد واژه‌های افزوده‌شده را برمی‌گرداند. */
    suspend fun applyImport(p: ImportPreview, mode: ImportMode): Pair<DictionaryEntity, Int> {
        val now = System.currentTimeMillis()
        val fileFields = (p.meta?.customFields ?: emptyList()).mapNotNull { f ->
            f.name?.trim()?.takeIf { it.isNotEmpty() }?.let { CustomField(it, f.type ?: "text") }
        }
        // فیلدهای سفارشی ناشناسی که واژه‌ها دارند ولی فایل تعریفشان نکرده
        val usedNames = p.words.flatMap { it.customValues().keys }.distinct()
        val allFields = (fileFields + usedNames.filter { n -> fileFields.none { it.name == n } }.map { CustomField(it) })
        val target: DictionaryEntity = when {
            p.existing != null && mode == ImportMode.MERGE -> {
                val have = CustomFieldsJson.parseFields(p.existing.customFields)
                p.existing.copy(
                    customFields = CustomFieldsJson.fieldsToJson(have + allFields.filter { f -> have.none { it.name == f.name } })
                )
            }
            p.existing != null && mode == ImportMode.REPLACE -> {
                wordDao.deleteByDictionary(p.existing.id)
                p.existing.copy(customFields = CustomFieldsJson.fieldsToJson(allFields))
            }
            else -> {
                val name = if (p.existing != null) "${p.name} (۲)" else p.name
                DictionaryEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    description = p.meta?.description.orEmpty(),
                    language = LanguageCatalog.find(p.meta?.language)?.id ?: (p.meta?.language ?: ""),
                    script = p.meta?.script.orEmpty(),
                    direction = if (p.meta?.direction == "ltr") "ltr" else "rtl",
                    kind = DictKind.IMPORTED,
                    authorName = p.meta?.author.orEmpty(),
                    version = p.meta?.version ?: 1,
                    createdAt = now,
                    updatedAt = now,
                    defaultFont = p.meta?.defaultFont.orEmpty(),
                    customFields = CustomFieldsJson.fieldsToJson(allFields)
                )
            }
        }
        dictDao.upsert(target.copy(updatedAt = now))
        val existingKeys: Set<String> =
            if (mode == ImportMode.MERGE && p.existing != null) wordDao.termKeysIn(target.id).toSet() else emptySet()
        val toInsert = p.words.filter { it.termKey !in existingKeys }.map { it.copy(dictionaryId = target.id) }
        wordDao.insertAll(toInsert)
        return target to toInsert.size
    }

    suspend fun exportJson(dictId: String, uri: Uri): Int = withContext(Dispatchers.IO) {
        val d = dictDao.byId(dictId) ?: throw IllegalStateException("دیکشنری پیدا نشد.")
        val words = wordDao.allIn(dictId)
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val file = DictFile(
            dictionary = DictMeta(
                name = d.name,
                description = d.description,
                language = if (d.language == "multi") "multi" else LanguageCatalog.label(d.language),
                script = d.script,
                direction = d.direction,
                version = d.version,
                createdAt = df.format(Date(d.createdAt)),
                author = d.authorName,
                wordCount = words.size,
                defaultFont = d.defaultFont,
                customFields = CustomFieldsJson.parseFields(d.customFields).map { CustomFieldJson(it.name, it.type) }
            ),
            words = words.map { DictionaryJson.fromWord(it, app, AudioStore.EMBED_FILE_BYTES) }
        )
        val bytes = DictionaryJson.toJson(file).toByteArray(Charsets.UTF_8)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IllegalStateException("فایل نوشته نشد.")
        words.size
    }

    suspend fun exportCsv(dictId: String, uri: Uri): Int = withContext(Dispatchers.IO) {
        val words = wordDao.allIn(dictId)
        val bytes = ("\uFEFF" + DictionaryCsv.toCsv(words)).toByteArray(Charsets.UTF_8)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IllegalStateException("فایل نوشته نشد.")
        words.size
    }

    /** خروجی SQLite (یک فایل .sqlite با جدول‌های dictionary و words) در یک فایل محلی. */
    suspend fun exportSqliteFile(dictId: String, target: java.io.File): Int = withContext(Dispatchers.IO) {
        val d = dictDao.byId(dictId) ?: throw IllegalStateException("دیکشنری پیدا نشد.")
        val words = wordDao.allIn(dictId)
        DictionarySqlite.write(target, d, words)
        words.size
    }

    suspend fun exportSqlite(dictId: String, uri: Uri): Int = withContext(Dispatchers.IO) {
        val tmp = java.io.File(app.cacheDir, "export_${System.currentTimeMillis()}.sqlite")
        try {
            val n = exportSqliteFile(dictId, tmp)
            app.contentResolver.openOutputStream(uri, "wt")?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                ?: throw IllegalStateException("فایل نوشته نشد.")
            n
        } finally {
            tmp.delete()
        }
    }

    suspend fun wordsOf(dictId: String): List<WordEntity> = wordDao.allIn(dictId)

    /** نصب (یا به‌روزرسانی) یک دیکشنری دانلودشده؛ با شناسهٔ ثابت dl_<remoteId> جایگزین می‌شود. */
    suspend fun installDownloaded(p: ImportPreview, remote: RemoteDictionary): Int {
        if (p.words.isEmpty()) throw IllegalStateException("فایل دانلودشده واژهٔ معتبری نداشت.")
        val id = DownloadRegistry.localId(remote.id)
        val now = System.currentTimeMillis()
        wordDao.deleteByDictionary(id)
        dictDao.upsert(
            DictionaryEntity(
                id = id,
                name = remote.name,
                description = remote.description,
                language = LanguageCatalog.find(remote.language)?.id ?: remote.language,
                script = remote.script,
                direction = if (remote.direction == "ltr") "ltr" else "rtl",
                kind = DictKind.DOWNLOADED,
                authorName = remote.author,
                version = remote.version,
                createdAt = now,
                updatedAt = now,
                customFields = remote.customFields.ifBlank { "[]" }
            )
        )
        wordDao.insertAll(p.words.map { it.copy(dictionaryId = id) })
        val previous = DownloadRegistry.version(app, remote.id)
        recordDownload(remote, p.words.size, if (previous != null) "update" else "install")
        return p.words.size
    }

    /**
     * تغییر نام فیلد سفارشی: مقدار واژه‌ها زیر نام جدید منتقل می‌شود (mapping: نام قدیم ← نام جدید)،
     * پس با عوض شدن نام، هیچ مقداری از دست نمی‌رود. تعداد واژه‌های تغییرکرده را برمی‌گرداند.
     */
    suspend fun renameCustomFieldValues(dictId: String, mapping: Map<String, String>): Int =
        withContext(Dispatchers.IO) {
            if (mapping.isEmpty()) return@withContext 0
            val now = System.currentTimeMillis()
            val changed = ArrayList<WordEntity>()
            for (w in wordDao.allIn(dictId)) {
                val vals = w.customValues()
                if (vals.keys.none { it in mapping }) continue
                val out = LinkedHashMap<String, String>()
                for ((k, v) in vals) if (k !in mapping) out[k] = v
                // مقدارِ نام‌های تغییرکرده بر مقدارهای مانده (بی‌صاحب) با همان نام جدید برتری دارد
                for ((k, v) in vals) mapping[k]?.let { out[it] = v }
                changed.add(w.copy(custom = CustomFieldsJson.valuesToJson(out), updatedAt = now))
            }
            wordDao.insertAll(changed)
            changed.size
        }

    /** نسخهٔ کپیِ قابل‌ویرایش از هر دیکشنری (حتی رسمی/دانلودشده)، با کپی مستقل فایل‌های صوتی. */
    suspend fun duplicateDictionary(id: String, newName: String): DictionaryEntity = withContext(Dispatchers.IO) {
        val src = dictDao.byId(id) ?: throw IllegalStateException("دیکشنری پیدا نشد.")
        val now = System.currentTimeMillis()
        val copy = src.copy(
            id = UUID.randomUUID().toString(), name = newName, kind = DictKind.PERSONAL,
            createdAt = now, updatedAt = now, version = 1
        )
        dictDao.upsert(copy)
        wordDao.insertAll(
            wordDao.allIn(id).map {
                it.copy(
                    id = UUID.randomUUID().toString(), dictionaryId = copy.id,
                    audioPath = AudioStore.duplicate(app, it.audioPath),
                    createdAt = now, updatedAt = now
                )
            }
        )
        copy
    }

    /** فایل‌های صوتی بی‌صاحب (مثلاً از ورود لغوشده) را پاک می‌کند. */
    suspend fun cleanupAudio() = withContext(Dispatchers.IO) {
        AudioStore.cleanOrphans(app, wordDao.audioPaths().toSet())
    }

    fun suggestedFileName(d: DictionaryEntity, ext: String = "json"): String {
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val safe = d.name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(40)
        return "dictionary_${safe}_$date.$ext"
    }
}
