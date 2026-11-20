package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.util.LruCache
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.DictKind
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.DictionaryEntity
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.reindexed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import com.example.persianfontkeyboard.AppLang

/** دسترسی محلی به دست‌خط‌ها (Room) + پیوند با دیکشنری. */
class HandwritingRepository private constructor(private val app: Context) {

    private val dao = DictionaryDatabase.get(app).handwritingDao()
    private val shapeCache = LruCache<String, HandwritingShape>(64)

    companion object {
        /** دیکشنری شخصی که «ثبت در دیکشنری» واژه‌های تازه را در آن می‌گذارد. */
        const val HANDWRITING_DICT_ID = "personal_handwriting"

        @Volatile
        private var instance: HandwritingRepository? = null

        fun get(context: Context): HandwritingRepository =
            instance ?: synchronized(this) {
                instance ?: HandwritingRepository(context.applicationContext).also { instance = it }
            }
    }

    // ------------------------------------------------------------------ خواندن

    suspend fun byId(id: String): HandwritingEntity? = dao.byId(id)
    suspend fun all(): List<HandwritingEntity> = dao.all()
    suspend fun mine(): List<HandwritingEntity> = dao.byOrigin(HwOrigin.MINE)
    suspend fun cloud(): List<HandwritingEntity> = dao.byOrigin(HwOrigin.CLOUD)
    suspend fun mineCount(): Int = dao.mineCount()

    /** بهترین دست‌خط برای یک واژه (ساختهٔ خودِ کاربر اول)، یا null. */
    suspend fun forTerm(term: String): HandwritingEntity? {
        val k = WordForms.termKey(term)
        if (k.isEmpty()) return null
        return dao.byTermKey(k).firstOrNull()
    }

    suspend fun forWord(w: WordEntity): HandwritingEntity? {
        dao.byWordId(w.id).firstOrNull()?.let { return it }
        return forTerm(w.term)
    }

    /** شکل برداریِ آمادهٔ نمایش برای یک واژه؛ برای صفحه‌های دیگر برنامه. null = دست‌خطی ندارد. */
    suspend fun shapeForTerm(term: String): HandwritingShape? {
        val h = forTerm(term) ?: return null
        return shapeOf(h)
    }

    /**
     * دست‌خط چند واژه یکجا (برای کادر واژه‌ها در فهرست).
     * خروجی: شناسهٔ واژه ← شکل برداری؛ واژه‌های بی‌دست‌خط در نقشه نیستند.
     */
    suspend fun shapesForWords(words: List<WordEntity>): Map<String, HandwritingShape> = withContext(Dispatchers.Default) {
        val out = HashMap<String, HandwritingShape>()
        if (words.isEmpty()) return@withContext out
        val byId = HashMap<String, HandwritingEntity>()
        val byKey = HashMap<String, HandwritingEntity>()
        for (chunk in words.chunked(300)) {
            val keys = chunk.map { it.termKey.ifBlank { WordForms.termKey(it.term) } }.filter { it.isNotEmpty() }
            val rows = runCatching { dao.forWords(chunk.map { it.id }, keys) }.getOrDefault(emptyList())
            for (r in rows) {
                if (r.wordId.isNotEmpty()) byId.putIfAbsent(r.wordId, r)
                byKey.putIfAbsent(r.termKey, r)
            }
        }
        for (w in words) {
            val k = w.termKey.ifBlank { WordForms.termKey(w.term) }
            val h = byId[w.id] ?: byKey[k] ?: continue
            val key = h.id + ":" + h.updatedAt
            val s = shapeCache.get(key) ?: HandwritingCodec.decode(h.data)?.also { shapeCache.put(key, it) } ?: continue
            out[w.id] = s
        }
        out
    }

    suspend fun shapeOf(h: HandwritingEntity): HandwritingShape? = withContext(Dispatchers.Default) {
        val key = h.id + ":" + h.updatedAt
        shapeCache.get(key) ?: HandwritingCodec.decode(h.data)?.also { shapeCache.put(key, it) }
    }

    // ------------------------------------------------------------------ نوشتن

    /** ذخیرهٔ دست‌خط ساختهٔ کاربر. اگر برای همین واژه قبلاً دست‌خطی از خودش داشته، همان جایگزین می‌شود. */
    suspend fun saveMine(
        existingId: String?,
        info: WordInfo,
        data: String,
        languageId: String,
        overrides: WordOverrides = WordOverrides()
    ): HandwritingEntity {
        val key = WordForms.termKey(info.term)
        val prev = existingId?.let { dao.byId(it) }
            ?: dao.byTermKey(key).firstOrNull { it.origin == HwOrigin.MINE }
        val now = System.currentTimeMillis()
        val h = HandwritingEntity(
            id = prev?.id ?: UUID.randomUUID().toString(),
            wordId = info.word?.id ?: prev?.wordId.orEmpty(),
            termKey = key,
            term = info.term,
            language = languageId.ifBlank { info.word?.language ?: prev?.language.orEmpty() },
            script = info.scriptTitle,
            farsi = info.farsi,
            phonetic = info.phoneticLatin,
            phonemic = info.phonemic,
            latinWriting = overrides.latin,
            arabicWriting = overrides.arabic,
            iranianWriting = overrides.irani,
            dictionaryName = info.dictionaryName,
            data = data,
            authorName = runCatching { AuthRepository.displayName() }.getOrDefault(""),
            origin = HwOrigin.MINE,
            cloudId = prev?.cloudId.orEmpty(),
            // با تغییر دست‌خط، وضعیت ارسال قبلی دیگر معتبر نیست
            cloudStatus = if (prev != null && prev.data == data) prev.cloudStatus else HwCloud.NONE,
            createdAt = prev?.createdAt ?: now,
            updatedAt = now
        )
        dao.upsert(h)
        shapeCache.evictAll()
        return h
    }

    suspend fun update(h: HandwritingEntity) {
        dao.upsert(h)
        shapeCache.evictAll()
    }

    suspend fun delete(id: String) {
        dao.delete(id)
        shapeCache.evictAll()
    }

    // ------------------------------------------------------------------ دست‌خط‌های سریع

    suspend fun quick(): List<HandwritingEntity> = dao.byOrigin(HwOrigin.QUICK)
    suspend fun quickCount(): Int = dao.quickCount()

    suspend fun clearQuick() {
        dao.deleteAllQuick()
        shapeCache.evictAll()
    }

    /**
     * یک دست‌خط سریع برای [term] نگه می‌دارد (بدون ساختن واژه یا تأثیر روی نمایش واژه‌ها).
     * [replaceIds]: ورودی‌های سریعِ همین نوشتن که قبلاً با واژهٔ دیگری ذخیره شده بودند و حالا جایگزین می‌شوند.
     * برای هر واژه حداکثر ۳ دست‌خط و در کل حداکثر ۶۰۰ دست‌خط سریع می‌ماند (قدیمی‌ترها پاک می‌شوند).
     */
    suspend fun saveQuick(term: String, data: String, source: String, replaceIds: List<String> = emptyList()): HandwritingEntity? {
        val t = term.trim()
        val key = WordForms.termKey(t)
        if (key.isEmpty() || data.isBlank()) return null
        for (id in replaceIds) {
            val old = dao.byId(id)
            if (old != null && old.origin == HwOrigin.QUICK) dao.delete(id)
        }
        val now = System.currentTimeMillis()
        val same = dao.byOrigin(HwOrigin.QUICK).firstOrNull { it.termKey == key && it.data == data }
        val h = if (same != null) {
            same.copy(term = t, dictionaryName = source, updatedAt = now)
        } else {
            HandwritingEntity(
                id = UUID.randomUUID().toString(),
                termKey = key,
                term = t,
                data = data,
                // «dictionaryName» برای دست‌خط سریع = منبع نوشتن (editor / converter / stylus ...)
                dictionaryName = source,
                origin = HwOrigin.QUICK,
                createdAt = now,
                updatedAt = now
            )
        }
        dao.upsert(h)
        // سقف‌ها
        val all = dao.byOrigin(HwOrigin.QUICK)           // تازه‌ترین اول
        val perKey = HashMap<String, Int>()
        for ((i, e) in all.withIndex()) {
            val n = (perKey[e.termKey] ?: 0) + 1
            perKey[e.termKey] = n
            if (n > 3 || i >= 600) dao.delete(e.id)
        }
        shapeCache.evictAll()
        return h
    }

    /** نسخهٔ دریافت‌شده از فضای آنلاین را محلی نگه می‌دارد تا آفلاین هم نمایش داده شود. */
    suspend fun cacheCloud(list: List<HandwritingEntity>) {
        for (h in list) {
            val local = dao.byId(h.id)
            if (local != null && local.origin == HwOrigin.MINE) continue
            dao.upsert(h.copy(origin = HwOrigin.CLOUD))
        }
        shapeCache.evictAll()
    }

    // ------------------------------------------------------------------ ثبت در دیکشنری

    /** دیکشنری‌های قابل‌ویرایش (شخصی/واردشده) برای انتخاب مقصد. */
    suspend fun editableDictionaries(): List<DictionaryEntity> =
        DictionaryRepository.get(app).editableDictionaries()

    /**
     * دست‌خط را در دیکشنری ثبت می‌کند:
     *  - اگر واژه از قبل در دیکشنری‌ها هست، دست‌خط به همان واژه وصل می‌شود (wordId)؛
     *  - وگرنه یک واژهٔ تازه در [targetDictId] (یا «واژه‌های با دست‌خط») ساخته می‌شود.
     * خروجی: واژه‌ای که دست‌خط به آن وصل شد.
     */
    suspend fun registerInDictionary(
        h: HandwritingEntity,
        info: WordInfo,
        languageId: String,
        targetDictId: String?
    ): WordEntity {
        val repo = DictionaryRepository.get(app)
        val existing = info.word
        if (existing != null) {
            dao.upsert(h.copy(wordId = existing.id, dictionaryName = info.dictionaryName, updatedAt = System.currentTimeMillis()))
            shapeCache.evictAll()
            // اگر واژه در دیکشنریِ قابل‌ویرایش است، تصحیح‌ها و واج‌نویسی تازهٔ کاربر هم در خود واژه ذخیره شود
            val editable = repo.dictionary(existing.dictionaryId)?.canEdit() == true
            val changed = h.latinWriting.isNotBlank() || h.arabicWriting.isNotBlank() || h.iranianWriting.isNotBlank() ||
                info.phonemic.isNotBlank()
            if (editable && changed) {
                val upd = existing.copy(
                    latinWriting = h.latinWriting.ifBlank { existing.latinWriting },
                    arabicWriting = h.arabicWriting.ifBlank { existing.arabicWriting },
                    iranianWriting = h.iranianWriting.ifBlank { existing.iranianWriting },
                    showIranian = existing.showIranian || h.iranianWriting.isNotBlank(),
                    phonemic = info.phonemic.ifBlank { existing.phonemic },
                    updatedAt = System.currentTimeMillis()
                ).reindexed()
                repo.saveWord(upd)
                return upd
            }
            return existing
        }
        val dictId = targetDictId ?: ensureHandwritingDictionary(repo)
        val dict = repo.dictionary(dictId)
        val w = WordEntity(
            id = UUID.randomUUID().toString(),
            dictionaryId = dictId,
            term = info.term,
            farsi = info.farsi,
            english = info.english,
            phonetic = info.phoneticLatin,
            language = languageId.ifBlank { h.language },
            script = info.scriptTitle,
            partOfSpeech = info.partOfSpeech,
            iranianWriting = info.irani,
            showIranian = info.irani.isNotBlank(),
            latinWriting = h.latinWriting,
            arabicWriting = h.arabicWriting,
            phonemic = info.phonemic,
            contributorId = AuthRepository.currentUser()?.uid.orEmpty()
        ).reindexed()
        repo.saveWord(w)
        dao.upsert(h.copy(wordId = w.id, dictionaryName = dict?.name.orEmpty(), updatedAt = System.currentTimeMillis()))
        shapeCache.evictAll()
        return w
    }

    private suspend fun ensureHandwritingDictionary(repo: DictionaryRepository): String {
        if (repo.dictionary(HANDWRITING_DICT_ID) == null) {
            repo.saveDictionary(
                DictionaryEntity(
                    id = HANDWRITING_DICT_ID,
                    name = AppLang.t("واژه‌های با دست‌خط من", "Words with my handwriting"),
                    description = AppLang.t("واژه‌هایی که با دست‌خط خودم ساخته‌ام", "Words I made in my own handwriting"),
                    language = "multi",
                    kind = DictKind.PERSONAL
                )
            )
        }
        return HANDWRITING_DICT_ID
    }
}
