package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.CommonWords
import com.example.persianfontkeyboard.CommonWordsEnglish
import com.example.persianfontkeyboard.CommonWordsPahlavi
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
import com.example.persianfontkeyboard.AppLang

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

/** نتیجهٔ ادغام دو دیکشنری. */
class MergeResult(val added: Int, val merged: Int)

/** چند واژهٔ تکراری (هم‌کلید) که ممکن است در یک یا چند دیکشنری باشند. */
class DuplicateGroup(val key: String, val words: List<WordEntity>) {
    /** واژه‌ای که بهتر است بماند: کامل‌ترین (صدا، نگارش ایرانی، فیلدهای پُر)، با تساوی قدیمی‌ترین. */
    val best: WordEntity = words.maxWithOrNull(
        compareBy<WordEntity>({ DuplicateScoring.score(it) }, { -it.createdAt })
    ) ?: words.first()

    /** محتوای همهٔ نسخه‌ها یکی است؛ پس «حذف» کافی است و ادغام فایده‌ای ندارد. */
    val identical: Boolean = words.map { DuplicateScoring.fingerprint(it) }.distinct().size == 1

    val dictionaryIds: Set<String> = words.map { it.dictionaryId }.toSet()
}

object DuplicateScoring {
    fun score(w: WordEntity): Int {
        var s = 0
        if (w.audioPath.isNotBlank()) s += 6
        if (w.audioUrl.isNotBlank()) s += 3
        if (w.iranianWriting.isNotBlank()) s += 3
        for (f in listOf(w.farsi, w.english, w.phonetic, w.partOfSpeech, w.etymology, w.notes, w.imageUrl)) {
            if (f.isNotBlank()) s += 2
        }
        s += minOf(w.examples.size, 3) + minOf(w.synonyms.size, 3) + minOf(w.antonyms.size, 3)
        if (w.custom.isNotBlank()) s += 1
        return s
    }

    /** اثر انگشت محتوا: فیلدهای معنایی نرمال‌شده. */
    fun fingerprint(w: WordEntity): String =
        listOf(w.farsi, w.english, w.phonetic, w.partOfSpeech, w.iranianWriting)
            .joinToString("|") { TextNormalizer.normalize(it) }
}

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
        /**
         * نسخهٔ ۲: واژه‌های سغدی باستان، سغدی، خوارزمی و الیمایی به دیکشنری کاربرانِ فعلی هم می‌رسند.
         * نسخهٔ ۳: ۴۰ واژهٔ پارسی باستان (با آوانگاری علمی) هم افزوده می‌شود.
         * نسخهٔ ۴: ۳۰ واژهٔ دیگر پارسی باستان (جمعاً ۷۰).
         * نسخهٔ ۵: ۳۰ واژهٔ دیگر پارسی باستان (جمعاً ۱۰۰).
         * نسخهٔ ۶: واژه‌های مانوی، پارتی سنگ‌نبشته‌ای و پهلوی سنگ‌نبشته‌ای.
         * نسخهٔ ۷: ۱۰۰ واژهٔ پهلوی (پارسی میانه) در چهار دبیرهٔ پهلوی کتابی، مانوی، پارتی و پهلوی
         *         سنگ‌نبشته‌ای، با آوانویسی (phonetic) و واج‌نویسی (phonemic)؛ واژه‌های رسمیِ قبلی هم
         *         اگر واج‌نویسی نداشتند، فقط همین فیلدشان پر می‌شود.
         * بذردهی فقط واژه‌های «نبوده» را می‌افزاید؛ پس ضبط صدا یا ویرایش کاربر روی واژه‌های رسمیِ قبلی پاک نمی‌شود.
         */
        private const val SEED_VERSION = 8

        /** شناسهٔ واژه‌های رسمی که از فهرست برداشته شده‌اند و باید از دیتابیس هم بروند. */
        private val RETIRED_OFFICIAL_IDS = listOf("official:CHORASMIAN:sʾl")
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
        AncientScript.OLD_SOGDIAN -> "old_sogdian"
        AncientScript.SOGDIAN -> "sogdian"
        AncientScript.CHORASMIAN -> "khwarezmian"
        AncientScript.ELYMAIC -> "elymaic"
        AncientScript.IRANI -> "irani_dabireh"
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
                    for (id in RETIRED_OFFICIAL_IDS) {
                        wordDao.removeFavorite(id)
                        wordDao.delete(id)
                    }
                    val list = ArrayList<WordEntity>()
                    for (script in AncientScript.values()) {
                        for (cw in CommonWords.forScript(script)) {
                            val glyph = try { cw.converted() } catch (e: Exception) { "" }
                            if (glyph.isBlank()) continue
                            val wordId = "official:${script.name}:${cw.input}"
                            val existing = wordDao.byId(wordId)
                            if (existing != null) {
                                // قبلاً ریخته شده؛ فقط اگر واج‌نویسی نداشت همان را می‌افزاییم (بقیهٔ فیلدها و صدا دست‌نخورده)
                                val en = CommonWordsEnglish.of(cw.meaning)
                                val needPhonemic = cw.phonemic.isNotBlank() && existing.phonemic.isBlank()
                                val needEnglish = en.isNotBlank() && existing.english.isBlank()
                                if (needPhonemic || needEnglish) {
                                    list.add(
                                        existing.copy(
                                            phonemic = if (needPhonemic) cw.phonemic else existing.phonemic,
                                            english = if (needEnglish) en else existing.english,
                                            updatedAt = now
                                        ).reindexed()
                                    )
                                }
                                continue
                            }
                            list.add(
                                WordEntity(
                                    id = wordId,
                                    dictionaryId = OFFICIAL_ID,
                                    term = glyph,
                                    farsi = cw.meaning,
                                    english = CommonWordsEnglish.of(cw.meaning),
                                    phonetic = cw.latin,
                                    phonemic = cw.phonemic,
                                    // ۱۰۰ واژهٔ پهلوی در هر چهار دبیره واژهٔ پارسی میانه‌اند
                                    language = if (CommonWordsPahlavi.supports(script)) "middle_persian" else languageIdFor(script),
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
        favOnly: Boolean = false,
        voiceOnly: Boolean = false
    ): List<WordEntity> {
        val q = TextNormalizer.normalize(query).replace("%", "").replace("_", "")
        val dbSort = if (sort == SORT_RELEVANCE) 0 else sort
        // اول جستجوی متن کامل (FTS4، پیشوندی و سریع)؛ اگر چیزی نبود، جستجوی زیررشته‌ای (LIKE)
        var rows: List<WordEntity>? = null
        if (q.isNotEmpty()) {
            rows = try {
                ftsSearch(q, language, pos, dictId, script, favOnly, voiceOnly, dbSort, limit, offset)
            } catch (e: Exception) {
                null
            }
        }
        val result = rows ?: wordDao.search(
            q, dictId, language, pos, script, if (favOnly) 1 else 0, if (voiceOnly) 1 else 0,
            dbSort, PERSIAN_ALPHABET, limit, offset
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
        fav: Boolean, voice: Boolean, sort: Int, limit: Int, offset: Int
    ): List<WordEntity>? = withContext(Dispatchers.IO) {
        val tokens = q.split(Regex("[^\\p{L}\\p{N}\\u0080-\\uFFFF]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return@withContext null
        ensureFts()
        val match = tokens.joinToString(" ") { "$it*" }
        val sql = "SELECT * FROM words WHERE rowid IN (SELECT docid FROM word_fts WHERE word_fts MATCH ?) " +
            "AND (? = '' OR dictionaryId = ?) AND (? = '' OR language = ?) AND (? = '' OR partOfSpeech = ?) " +
            "AND (? = '' OR script = ?) AND (? = 0 OR id IN (SELECT wordId FROM favorites)) " +
            "AND (? = 0 OR audioPath != '' OR audioUrl LIKE 'https://%') " +
            "ORDER BY ${orderSql(sort)} LIMIT ? OFFSET ?"
        fun args(l: Int, o: Int): Array<Any?> =
            arrayOf(
                match, dictId, dictId, lang, lang, pos, pos, script, script,
                if (fav) 1 else 0, if (voice) 1 else 0, l, o
            )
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

    /** واژه‌ای در دیکشنری‌ها که یک «شکل هم‌ریشه» به آن اشاره می‌کند (اگر زبانش معلوم باشد با همان زبان). */
    suspend fun findCognateTarget(c: Cognate, selfId: String): WordEntity? {
        val k = TextNormalizer.normalize(c.form)
        if (k.isBlank()) return null
        val langId = LanguageCatalog.find(c.language)?.id
        val rows = (if (langId != null) wordDao.findByLanguage(k, langId) else wordDao.byTermKey(k))
            .filter { it.id != selfId }
        return rows.firstOrNull { it.termKey == k } ?: rows.firstOrNull()
    }

    /** واژه‌های هم‌معنی (ترجمهٔ فارسی یکسان) در زبان‌های دیگر؛ پیشنهاد خودکار هم‌ریشه‌ها. */
    suspend fun sameMeaningElsewhere(w: WordEntity): List<WordEntity> {
        val farsi = w.farsi.trim().replace('ي', 'ی').replace('ك', 'ک')
        if (farsi.isBlank()) return emptyList()
        return wordDao.sameMeaningElsewhere(farsi, w.language, w.id)
    }

    /** پیشنهاد کامل‌کردن واژه هنگام تایپ: واژه‌هایی که با fragment شروع می‌شوند (تک‌نویسه فقط اگر دقیقاً برابر باشد). */
    suspend fun suggestWords(fragment: String, limit: Int = 8): List<WordEntity> {
        val p = fragment.trim()
        val len = p.codePointCount(0, p.length)
        if (len == 0) return emptyList()
        var rows = wordDao.byPrefix(p, len, 60)
        if (len < 2) rows = rows.filter { it.term == p || it.iranianWriting == p }
        return rows.distinctBy { it.term + "|" + it.farsi }
            .sortedWith(compareBy({ !(it.term == p || it.iranianWriting == p) }, { it.term.length }))
            .take(limit)
    }

    /** همهٔ واژه‌های یک دبیره (برای تطبیق با عکس کتیبه)؛ هم با نام خط، هم با زبان همان دبیره. */
    suspend fun wordsForScript(script: AncientScript): List<WordEntity> {
        val byScript = wordDao.search("", "", "", "", script.title, 0, 0, 0, PERSIAN_ALPHABET, 5000, 0)
        val byLang = wordDao.search("", "", languageIdFor(script), "", "", 0, 0, 0, PERSIAN_ALPHABET, 5000, 0)
        return (byScript + byLang).distinctBy { it.id }
    }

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

    /** سطرهای سبک واژه‌ها برای تطبیق شکل دست‌خط با نگارش واژه‌ها در همهٔ زبان‌ها و دبیره‌ها. */
    suspend fun glyphRows(script: String = ""): List<WordGlyphRow> = wordDao.glyphRows(script)

    // ---- متن خروجی (برای اشتراک‌گذاری بدون فایل انتخابی)
    suspend fun jsonText(dictId: String): String = withContext(Dispatchers.IO) {
        val d0 = dictDao.byId(dictId) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val words0 = wordDao.allIn(dictId)
        // زبان و خطِ درست از روی واژه‌ها؛ واژه‌های بی‌زبان/بی‌خط از دیکشنری پر می‌شوند
        val d = DictionaryIdentity.effective(d0, words0)
        val words = DictionaryIdentity.fillBlanks(words0, d)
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
                    name = AppLang.t("واژگان جامعه (کش آنلاین)", "Community words (online cache)"),
                    description = AppLang.t("واژه‌های تأییدشده‌ای که از فضای آنلاین دریافت شده‌اند", "Approved words received from the online space"),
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
                    name = AppLang.t("دیکشنری شخصی من", "My personal dictionary"),
                    language = "multi",
                    kind = DictKind.PERSONAL
                )
            )
            list = dictDao.editable()
        }
        return list
    }

    /** دیکشنری‌هایی که فرم افزودن واژه می‌تواند در آن‌ها بنویسد: شخصی/واردشده + مشارکتی. */
    suspend fun writableDictionaries(): List<DictionaryEntity> {
        editableDictionaries() // اگر هیچ دیکشنری قابل‌ویرایشی نبود، دیکشنری شخصی پیش‌فرض ساخته می‌شود
        return dictDao.writable()
    }

    suspend fun collabDictionaries(): List<DictionaryEntity> = dictDao.collabs()

    /**
     * نصب یا همگام‌سازی یک دیکشنری مشارکتی روی این گوشی. واژه‌های دریافتی جایگزین واژه‌های محلی می‌شوند
     * (همهٔ نوشتن‌ها اول روی سرور انجام می‌شود، پس چیزی از دست نمی‌رود)؛ فقط فایل صوتی دستیِ هر واژه نگه داشته می‌شود.
     */
    suspend fun installCollab(meta: CollabMeta, words: List<WordEntity>): DictionaryEntity = withContext(Dispatchers.IO) {
        val id = CollabRegistry.localId(meta.id)
        val old = dictDao.byId(id)
        val now = System.currentTimeMillis()
        val d = DictionaryEntity(
            id = id,
            name = meta.name,
            description = meta.description,
            language = meta.language,
            script = meta.script,
            direction = if (meta.direction == "ltr") "ltr" else "rtl",
            kind = DictKind.COLLAB,
            authorName = meta.ownerLabel(),
            version = 1,
            createdAt = old?.createdAt ?: now,
            updatedAt = now,
            defaultFont = meta.defaultFont,
            customFields = meta.customFields.ifBlank { "[]" },
            remoteId = meta.id,
            ownerId = meta.ownerId,
            collabOpen = meta.open
        )
        dictDao.upsert(d)
        val oldWords = wordDao.allIn(id)
        val oldById = oldWords.associateBy { it.id }
        // فایل صوتی محلی فقط وقتی نگه داشته می‌شود که هنوز معتبر باشد:
        //  ▪ سرور صدای آنلاین ندارد و فایل محلی هم از صدای آنلاین نیست (ضبط محلیِ خودِ کاربر)، یا
        //  ▪ نسخهٔ صدای آنلاین (audioRev) همان است که این فایل از آن گرفته شده.
        // اگر کسی صدا را عوض یا حذف کرده، فایل قدیمی کنار گذاشته می‌شود و صدای تازه در مرحلهٔ دریافت صدا می‌آید.
        val fresh = words.map { w ->
            val o = oldById[w.id]
            val keep = o != null && o.audioPath.isNotBlank() && o.collabAudioRev == w.collabAudioRev
            if (o != null && o.audioPath.isNotBlank() && !keep) AudioStore.delete(app, o.audioPath)
            w.copy(dictionaryId = id, audioPath = if (keep) o!!.audioPath else "")
        }
        val freshIds = fresh.map { it.id }.toHashSet()
        val removed = oldWords.filter { it.id !in freshIds }
        for (o in removed) if (o.audioPath.isNotBlank()) AudioStore.delete(app, o.audioPath)
        removed.map { it.id }.chunked(400).forEach { wordDao.deleteIn(id, it) }
        wordDao.insertAll(fresh)
        CollabRegistry.markSynced(app, meta.id)
        d
    }

    /**
     * ساخت نسخهٔ محلی برای دیکشنری مشارکتی‌ای که تازه روی سرور ساخته شده (بدون واژه).
     */
    suspend fun createCollabLocal(meta: CollabMeta): DictionaryEntity = installCollab(meta, emptyList())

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
        val d = dictDao.byId(id)
        wordDao.withAudioIn(id).forEach { AudioStore.delete(app, it.audioPath) }
        wordDao.deleteByDictionary(id)
        dictDao.delete(id)
        // دیکشنری مشارکتی: فقط نسخهٔ این گوشی پاک می‌شود؛ نسخهٔ آنلاین با CollabRemote.deleteDictionary حذف می‌شود.
        if (d != null && d.isCollab() && d.remoteId.isNotBlank()) CollabRegistry.remove(app, d.remoteId)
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
            w.withoutCollab().copy(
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
            ?: throw IllegalStateException(AppLang.t("فایل خوانده نشد.", "The file couldn't be read."))

    /** فایل را می‌خواند و اعتبارسنجی می‌کند؛ هنوز چیزی در دیتابیس نمی‌نویسد (پیش‌نمایش). */
    suspend fun parseImport(uri: Uri, fallbackName: String): ImportPreview {
        val file = withContext(Dispatchers.IO) {
            try {
                if (DictionarySqlite.looksLikeSqlite(app, uri)) {
                    DictionarySqlite.read(app, uri)
                } else {
                    val office = DictionaryOffice.kindOf(app, uri)
                    if (office != com.example.persianfontkeyboard.OfficeTables.Kind.OTHER) {
                        // Excel / Word: جدول واژه‌ها (سرستون‌ها مثل CSV؛ سرستون فارسی هم پذیرفته می‌شود)
                        DictFile(null, DictionaryOffice.readWords(app, uri, office))
                    } else {
                        DictionaryJson.parse(readText(uri))
                    }
                }
            } catch (e: Exception) {
                throw IllegalArgumentException(AppLang.t("فایل دیکشنری معتبر نیست (JSON، CSV، Excel، Word یا SQLite).", "The dictionary file isn't valid (JSON, CSV, Excel, Word or SQLite)."))
            }
        }
        return buildPreview(file, fallbackName)
    }

    /** از یک DictFile (فایل، QR یا لینک) پیش‌نمایش ورود می‌سازد؛ هنوز چیزی در دیتابیس نمی‌نویسد. */
    suspend fun buildPreview(
        file: DictFile,
        fallbackName: String,
        /** برای واژه‌هایی که صدایشان فایل مجزا (audioFile) است؛ فایل دانلودشده را می‌دهد (پارت ۲). */
        audioResolver: ((WordJson) -> java.io.File?)? = null
    ): ImportPreview =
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
                        audioPath = AudioStore.saveEmbedded(app, w.audioExt, w.audioData).ifEmpty {
                            audioResolver?.invoke(w)?.let { AudioStore.importFile(app, it) } ?: ""
                        },
                        iranianWriting = w.iranianWriting?.trim().orEmpty(),
                        showIranian = w.showIranian ?: true,
                        latinWriting = w.latinWriting?.trim().orEmpty(),
                        arabicWriting = w.arabicWriting?.trim().orEmpty(),
                        phonemic = w.phonemic?.trim().orEmpty(),
                        showHandwriting = w.showHandwriting ?: true,
                        sourceBook = w.sourceBook?.trim().orEmpty(),
                        sourceKey = w.sourceKey?.trim().orEmpty(),
                        sourcePage = (w.sourcePage ?: 0).coerceIn(0, 100000),
                        cognates = CognateJson.toJson(w.cognates ?: emptyList())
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
                val name = if (p.existing != null) AppLang.t("${p.name} (۲)", "${p.name} (2)") else p.name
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
        val d0 = dictDao.byId(dictId) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val words0 = wordDao.allIn(dictId)
        val d = DictionaryIdentity.effective(d0, words0)
        val words = DictionaryIdentity.fillBlanks(words0, d)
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
            ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
        words.size
    }

    suspend fun exportCsv(dictId: String, uri: Uri): Int = withContext(Dispatchers.IO) {
        val words = wordDao.allIn(dictId)
        val bytes = ("\uFEFF" + DictionaryCsv.toCsv(words)).toByteArray(Charsets.UTF_8)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
        words.size
    }

    /** جدول واژه‌ها به‌صورت Excel (.xlsx) در جریان خروجی. تعداد واژه‌ها را برمی‌گرداند. */
    suspend fun writeXlsx(dictId: String, out: java.io.OutputStream): Int = withContext(Dispatchers.IO) {
        val d = dictDao.byId(dictId) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val words = wordDao.allIn(dictId)
        DictionaryOffice.writeXlsx(d, words, out)
        words.size
    }

    /** جدول واژه‌ها به‌صورت Word (.docx) در جریان خروجی. تعداد واژه‌ها را برمی‌گرداند. */
    suspend fun writeDocx(dictId: String, out: java.io.OutputStream): Int = withContext(Dispatchers.IO) {
        val d = dictDao.byId(dictId) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val words = wordDao.allIn(dictId)
        DictionaryOffice.writeDocx(d, words, out)
        words.size
    }

    /** خروجی Excel در Uri انتخابی کاربر؛ در صورت خطا فایل نیمه‌کاره را پاک می‌کند. */
    suspend fun exportXlsx(dictId: String, uri: Uri): Int = exportOffice(uri) { writeXlsx(dictId, it) }

    /** خروجی Word در Uri انتخابی کاربر؛ در صورت خطا فایل نیمه‌کاره را پاک می‌کند. */
    suspend fun exportDocx(dictId: String, uri: Uri): Int = exportOffice(uri) { writeDocx(dictId, it) }

    private suspend fun exportOffice(uri: Uri, write: suspend (java.io.OutputStream) -> Int): Int = withContext(Dispatchers.IO) {
        try {
            val out = app.contentResolver.openOutputStream(uri, "wt")
                ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
            out.use { write(it) }
        } catch (t: Throwable) {
            runCatching { android.provider.DocumentsContract.deleteDocument(app.contentResolver, uri) }
            throw t
        }
    }

    /** خروجی SQLite (یک فایل .sqlite با جدول‌های dictionary و words) در یک فایل محلی. */
    suspend fun exportSqliteFile(dictId: String, target: java.io.File): Int = withContext(Dispatchers.IO) {
        val d0 = dictDao.byId(dictId) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val words0 = wordDao.allIn(dictId)
        val d = DictionaryIdentity.effective(d0, words0)
        val words = DictionaryIdentity.fillBlanks(words0, d)
        DictionarySqlite.write(target, d, words)
        words.size
    }

    suspend fun exportSqlite(dictId: String, uri: Uri): Int = withContext(Dispatchers.IO) {
        val tmp = java.io.File(app.cacheDir, "export_${System.currentTimeMillis()}.sqlite")
        try {
            val n = exportSqliteFile(dictId, tmp)
            app.contentResolver.openOutputStream(uri, "wt")?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
            n
        } finally {
            tmp.delete()
        }
    }

    suspend fun wordsOf(dictId: String): List<WordEntity> = wordDao.allIn(dictId)

    /** نصب (یا به‌روزرسانی) یک دیکشنری دانلودشده؛ با شناسهٔ ثابت dl_<remoteId> جایگزین می‌شود. */
    suspend fun installDownloaded(p: ImportPreview, remote: RemoteDictionary): Int {
        if (p.words.isEmpty()) throw IllegalStateException(AppLang.t("فایل دانلودشده واژهٔ معتبری نداشت.", "The downloaded file had no valid word."))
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
        val src = dictDao.byId(id) ?: throw IllegalStateException(AppLang.t("دیکشنری پیدا نشد.", "Dictionary not found."))
        val now = System.currentTimeMillis()
        val copy = src.copy(
            id = UUID.randomUUID().toString(), name = newName, kind = DictKind.PERSONAL,
            createdAt = now, updatedAt = now, version = 1,
            remoteId = "", ownerId = "", collabOpen = true
        )
        dictDao.upsert(copy)
        wordDao.insertAll(
            wordDao.allIn(id).map {
                it.withoutCollab().copy(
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

    // ------------------------------------------------------------------ صدا (فیلتر، ضبط گروهی، واژهٔ روز)

    /** آیا واژه صدای واقعی دارد (فایل دستیِ موجود یا لینک https)؟ */
    fun hasRealVoice(w: WordEntity): Boolean =
        (w.audioPath.isNotBlank() && AudioStore.exists(app, w.audioPath)) || w.audioUrl.startsWith("https://")

    /** واژه‌های بی‌صدای یک دیکشنری (برای ضبط گروهی). */
    suspend fun wordsWithoutVoice(dictId: String): List<WordEntity> = withContext(Dispatchers.IO) {
        wordDao.allIn(dictId).filter { !hasRealVoice(it) }
    }

    /** (تعداد دارای صدا، کل واژه‌ها) */
    suspend fun voiceCounts(dictId: String): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val all = wordDao.allIn(dictId)
        all.count { hasRealVoice(it) } to all.size
    }

    /** فایل ضبط‌شده (موقت) را به واژه وصل می‌کند و صدای قبلی را پاک می‌کند. واژهٔ تازه را برمی‌گرداند. */
    suspend fun attachVoice(wordId: String, tmp: java.io.File): WordEntity? = withContext(Dispatchers.IO) {
        val w = wordDao.byId(wordId)
        if (w == null) {
            tmp.delete()
            return@withContext null
        }
        val name = AudioStore.adopt(app, tmp)
        if (w.audioPath.isNotBlank()) AudioStore.delete(app, w.audioPath)
        val updated = w.copy(audioPath = name, updatedAt = System.currentTimeMillis())
        wordDao.insert(updated)
        updated
    }

    /**
     * بهترین واژهٔ دیکشنری برای یک واژهٔ کاربردی (واژهٔ روز): نسخه‌ای که صدا یا نگارش دبیرهٔ ایرانی دارد
     * در اولویت است. اگر هیچ واژه‌ای با این شکل در دیکشنری‌ها نبود، null.
     */
    suspend fun bestMatchForTerm(term: String, script: String): WordEntity? = withContext(Dispatchers.IO) {
        val k = TextNormalizer.normalize(term)
        if (k.isEmpty()) return@withContext null
        wordDao.byTermKey(k)
            .filter { it.script == script || it.script.isBlank() }
            .maxWithOrNull(compareBy<WordEntity> { DuplicateScoring.score(it) })
    }

    // ------------------------------------------------------------------ تکراری‌ها و ادغام

    private fun dupKey(w: WordEntity) = w.termKey + "|" + w.language

    /** گروه‌های واژهٔ تکراری میان (و داخل) دیکشنری‌های داده‌شده. فقط گروه‌های دست‌کم دوعضوی. */
    suspend fun findDuplicateGroups(dictIds: List<String>): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        if (dictIds.isEmpty()) return@withContext emptyList<DuplicateGroup>()
        val all = ArrayList<WordEntity>()
        dictIds.chunked(400).forEach { all.addAll(wordDao.allInDictionaries(it)) }
        all.groupBy { dupKey(it) }
            .filterValues { it.size >= 2 }
            .map { (k, v) -> DuplicateGroup(k, v) }
            .sortedBy { it.best.termKey }
    }

    private fun mergedWord(keep: WordEntity, others: List<WordEntity>): WordEntity {
        fun pick(sel: (WordEntity) -> String): String =
            sel(keep).ifBlank { others.map(sel).firstOrNull { it.isNotBlank() }.orEmpty() }

        fun union(sel: (WordEntity) -> List<String>): List<String> =
            (sel(keep) + others.flatMap(sel)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        val notes = (listOf(keep.notes) + others.map { it.notes })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        val custom = LinkedHashMap<String, String>()
        for (o in others.reversed()) custom.putAll(o.customValues().filterValues { it.isNotBlank() })
        custom.putAll(keep.customValues().filterValues { it.isNotBlank() })
        // منبع به‌صورت یک بستهٔ سه‌تایی (کتاب+کلید+صفحه) از همان واژه‌ای که کتاب دارد برداشته می‌شود
        val srcOwner = if (keep.sourceBook.isNotBlank()) keep
        else others.firstOrNull { it.sourceBook.isNotBlank() } ?: keep
        return keep.copy(
            sourceBook = srcOwner.sourceBook,
            sourceKey = srcOwner.sourceKey,
            sourcePage = srcOwner.sourcePage,
            cognates = CognateJson.toJson(CognateJson.merge(keep.cognateList(), others.map { it.cognateList() })),
            farsi = pick { it.farsi },
            english = pick { it.english },
            phonetic = pick { it.phonetic },
            partOfSpeech = pick { it.partOfSpeech },
            etymology = pick { it.etymology },
            notes = notes,
            examples = union { it.examples },
            synonyms = union { it.synonyms },
            antonyms = union { it.antonyms },
            tags = union { it.tags },
            imageUrl = pick { it.imageUrl },
            audioUrl = pick { it.audioUrl },
            iranianWriting = pick { it.iranianWriting },
            latinWriting = pick { it.latinWriting },
            arabicWriting = pick { it.arabicWriting },
            phonemic = pick { it.phonemic },
            custom = CustomFieldsJson.valuesToJson(custom)
        )
    }

    /**
     * یک گروه تکراری را حل می‌کند: واژهٔ keepId می‌ماند و بقیه حذف می‌شوند.
     * mergeFields = true: فیلدهای خالی (و فهرست‌ها، یادداشت، صدا، نگارش ایرانی) از نسخه‌های حذف‌شده به نسخهٔ مانده منتقل می‌شود.
     * تعداد واژه‌های حذف‌شده را برمی‌گرداند.
     */
    suspend fun resolveDuplicates(group: DuplicateGroup, keepId: String, mergeFields: Boolean): Int =
        withContext(Dispatchers.IO) {
            val keep = group.words.firstOrNull { it.id == keepId } ?: return@withContext 0
            val others = group.words.filter { it.id != keepId }
            if (others.isEmpty()) return@withContext 0
            var result = if (mergeFields) mergedWord(keep, others) else keep
            // صدا: اگر نسخهٔ مانده صدا ندارد، کپی مستقلی از صدای یکی از نسخه‌های حذف‌شونده می‌گیرد
            if (result.audioPath.isBlank() || !AudioStore.exists(app, result.audioPath)) {
                val donor = others.firstOrNull { it.audioPath.isNotBlank() && AudioStore.exists(app, it.audioPath) }
                if (donor != null) {
                    val dup = AudioStore.duplicate(app, donor.audioPath)
                    if (dup.isNotBlank()) result = result.copy(audioPath = dup)
                }
            }
            val otherIds = others.map { it.id }.toSet()
            val wasFavorite = wordDao.favoriteIds().any { it in otherIds }
            val extra = (others.flatMap { it.searchTerms } + keep.searchTerms)
            val finalWord = (if (mergeFields) result.reindexed(extra) else result)
                .copy(updatedAt = System.currentTimeMillis())
            wordDao.insert(finalWord)
            if (wasFavorite) wordDao.addFavorite(FavoriteEntity(keep.id))
            for (o in others) {
                wordDao.removeFavorite(o.id)
                deleteWord(o.id)
            }
            others.size
        }

    /**
     * ادغام دیکشنری مبدأ در مقصد (مقصد باید قابل‌ویرایش باشد): واژهٔ تازه کپی می‌شود (با صدای مستقل)،
     * واژهٔ هم‌کلید با نسخهٔ مقصد ادغام می‌شود. با deleteSource، دیکشنری مبدأ (اگر قابل‌ویرایش باشد) پاک می‌شود.
     */
    suspend fun mergeDictionaries(sourceId: String, targetId: String, deleteSource: Boolean): MergeResult =
        withContext(Dispatchers.IO) {
            if (sourceId == targetId) throw IllegalArgumentException(AppLang.t("دو دیکشنری باید متفاوت باشند.", "The two dictionaries must be different."))
            val src = dictDao.byId(sourceId) ?: throw IllegalStateException(AppLang.t("دیکشنری مبدأ پیدا نشد.", "The source dictionary wasn't found."))
            val dst = dictDao.byId(targetId) ?: throw IllegalStateException(AppLang.t("دیکشنری مقصد پیدا نشد.", "The target dictionary wasn't found."))
            if (!dst.canEdit()) throw IllegalStateException(AppLang.t("دیکشنری مقصد باید شخصی یا واردشده (قابل‌ویرایش) باشد.", "The target dictionary must be personal or imported (editable)."))
            val now = System.currentTimeMillis()
            val targetByKey = LinkedHashMap<String, WordEntity>()
            for (w in wordDao.allIn(targetId)) if (w.termKey.isNotEmpty()) targetByKey.putIfAbsent(dupKey(w), w)
            val pending = LinkedHashMap<String, WordEntity>()
            var added = 0
            var merged = 0
            for (w in wordDao.allIn(sourceId)) {
                val key = dupKey(w)
                val existing = if (w.termKey.isEmpty()) null else targetByKey[key]
                if (existing != null) {
                    var m = mergedWord(existing, listOf(w))
                    if ((m.audioPath.isBlank() || !AudioStore.exists(app, m.audioPath)) && w.audioPath.isNotBlank()) {
                        val dup = AudioStore.duplicate(app, w.audioPath)
                        if (dup.isNotBlank()) m = m.copy(audioPath = dup)
                    }
                    val fin = m.reindexed(existing.searchTerms + w.searchTerms).copy(updatedAt = now)
                    pending[fin.id] = fin
                    targetByKey[key] = fin
                    merged++
                } else {
                    val copy = w.withoutCollab().copy(
                        id = UUID.randomUUID().toString(),
                        dictionaryId = targetId,
                        createdAt = now,
                        updatedAt = now,
                        audioPath = AudioStore.duplicate(app, w.audioPath)
                    )
                    pending[copy.id] = copy
                    if (copy.termKey.isNotEmpty()) targetByKey.putIfAbsent(key, copy)
                    added++
                }
            }
            wordDao.insertAll(pending.values.toList())
            // فیلدهای سفارشی مبدأ که مقصد ندارد اضافه می‌شود تا مقدارها دیده شوند
            val dstFields = CustomFieldsJson.parseFields(dst.customFields)
            val missing = CustomFieldsJson.parseFields(src.customFields).filter { f -> dstFields.none { it.name == f.name } }
            dictDao.upsert(
                dst.copy(
                    updatedAt = now,
                    customFields = if (missing.isEmpty()) dst.customFields
                    else CustomFieldsJson.fieldsToJson(dstFields + missing)
                )
            )
            if (deleteSource && src.canEdit()) deleteDictionary(sourceId)
            MergeResult(added, merged)
        }

    fun suggestedFileName(d: DictionaryEntity, ext: String = "json"): String {
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val safe = d.name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(40)
        return "dictionary_${safe}_$date.$ext"
    }
}
