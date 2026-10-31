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
        languageId: String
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
                    name = "واژه‌های با دست‌خط من",
                    description = "واژه‌هایی که با دست‌خط خودم ساخته‌ام",
                    language = "multi",
                    kind = DictKind.PERSONAL
                )
            )
        }
        return HANDWRITING_DICT_ID
    }
}
