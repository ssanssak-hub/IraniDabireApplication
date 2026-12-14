package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * موتور مشترک ترجمهٔ سه بخش (AR زنده، عکس کتیبه، جستجو با عکس کتیبه).
 *
 * ترتیب کار برای هر واژه: ۱) حافظهٔ یادگیرنده (اصلاح‌های شما و نتیجه‌های قبلی)، ۲) دیکشنری‌های آفلاین،
 * ۳) دیکشنری‌های آنلاین، ۴) هوش مصنوعی برای هرچه پیدا نشد. هر مرحله فقط اگر در «منبع ترجمه»ی انتخابی
 * روشن باشد اجرا می‌شود. نتیجه‌های آنلاین به کش دیکشنری آفلاین اضافه و نتیجه‌های هوش مصنوعی در
 * حافظهٔ یادگیرنده ذخیره می‌شوند؛ پس هرچه بیشتر استفاده کنید، سریع‌تر و دقیق‌تر و بیشتر آفلاین می‌شود.
 */
object SmartTranslateEngine {

    enum class Origin(val fa: String) {
        ENGINE("موتور ترجمه"),
        MEMORY("حافظهٔ یادگیرنده"),
        OFFLINE("دیکشنری آفلاین"),
        ONLINE("دیکشنری آنلاین"),
        AI("هوش مصنوعی"),
        NONE("یافت نشد")
    }

    /** یک واژه برای ترجمه. latin و slots اختیاری‌اند (برای کتیبه: آوانگاری و کاندیداهای هر نشانه). */
    class TokenInput(val text: String, val latin: String = "", val slots: List<IntArray>? = null)

    class WordGloss(
        val src: String, val fa: String, val en: String, val phonetic: String,
        val origin: Origin, val wordId: String = "", val confidence: Float = 1f
    )

    class Outcome(
        val original: String,
        val translation: String,
        val words: List<WordGloss>,
        val origin: Origin,
        val aiError: String? = null
    ) {
        val found: Boolean get() = translation.isNotBlank() && origin != Origin.NONE
    }

    private val cache = object : LinkedHashMap<String, Outcome>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Outcome>?): Boolean = size > 80
    }
    private var scriptWordsCache: Triple<String, Long, List<WordEntity>>? = null

    /** بعد از اصلاح کاربر صدا بزنید تا نتیجه‌های کش‌شدهٔ قدیمی کنار بروند. */
    fun invalidate() = synchronized(cache) { cache.clear() }

    /** کلید «مکان» در تنظیمات موتور ترجمه (برای زبان مقصد). */
    private fun placeFor(@Suppress("UNUSED_PARAMETER") src: TranslationSource): String = "insc_search"

    private fun norm(s: String) = TextNormalizer.normalize(s)

    private fun allowed(origin: String, src: TranslationSource): Boolean = when (origin) {
        "USER" -> true
        "OFFLINE" -> src.offline
        "ONLINE" -> src.online
        "AI" -> src.ai
        "ENGINE" -> src.engine
        else -> false
    }

    private fun exact(list: List<WordEntity>, k: String): WordEntity? =
        list.firstOrNull { it.termKey == k }
            ?: list.firstOrNull {
                norm(it.phonetic) == k || norm(it.english) == k || norm(it.farsi) == k
            }

    private fun gloss(src: String, w: WordEntity, origin: Origin, conf: Float) = WordGloss(
        src,
        w.farsi.ifBlank { w.english },
        w.english,
        w.phonetic,
        origin,
        w.id,
        conf
    )

    /** متن ساده (مثلاً از ML Kit) را به واژه می‌شکند و ترجمه می‌کند. */
    suspend fun translatePlain(
        ctx: Context, text: String, script: AncientScript?, langId: String,
        source: TranslationSource, allowAi: Boolean = true, scriptTitle: String = ""
    ): Outcome {
        val toks = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map { TokenInput(it) }
        return translate(ctx, toks, script, langId, source, allowAi, scriptTitle)
    }

    suspend fun translate(
        ctx: Context,
        tokens: List<TokenInput>,
        script: AncientScript?,
        langId: String,
        source: TranslationSource,
        allowAi: Boolean = true,
        scriptTitle: String = ""
    ): Outcome = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val scriptKey = script?.name ?: ("lang:" + langId)
        val toks = tokens.filter { it.text.isNotBlank() }.map {
            TokenInput(TranslationMemory.fixOcr(app, it.text), it.latin, it.slots)
        }
        val original = toks.joinToString(" ") { it.text }
        if (toks.isEmpty()) return@withContext Outcome("", "", emptyList(), Origin.NONE)

        val cacheKey = "${source.id}|$scriptKey|$allowAi|$original"
        synchronized(cache) { cache[cacheKey] }?.let { return@withContext it }

        val repo = DictionaryRepository.get(app)
        runSafely { repo.ensureSeeded() }

        // ۱) کل عبارت در حافظهٔ یادگیرنده
        if (toks.size > 1) {
            val ph = TranslationMemory.lookup(app, scriptKey, original)
            if (ph != null && allowed(ph.origin, source)) {
                TranslationMemory.count("MEMORY", app)
                val r = Outcome(
                    original, ph.fa,
                    listOf(WordGloss(original, ph.fa, ph.en, ph.phonetic, Origin.MEMORY, ph.wordId)),
                    Origin.MEMORY
                )
                synchronized(cache) { cache[cacheKey] = r }
                return@withContext r
            }
        }

        // ۲) هر واژه: حافظه ← آفلاین ← آنلاین
        var onlineDown = false
        val glosses = ArrayList<WordGloss?>()
        for (t in toks) {
            var g: WordGloss? = null
            val mem = TranslationMemory.lookup(app, scriptKey, t.text)
            if (mem != null && allowed(mem.origin, source)) {
                g = WordGloss(t.text, mem.fa, mem.en, mem.phonetic, Origin.MEMORY, mem.wordId)
            }
            if (g == null && source.offline) {
                g = runSafely { offlineLookup(repo, t, script, langId) }.getOrNull()
            }
            if (g == null && source.online && !onlineDown) {
                val r = runSafely { onlineLookup(repo, t) }
                if (r.isFailure) onlineDown = true
                g = r.getOrNull()
                if (g == null && r.isSuccess && r.getOrNull() == null && lastOnlineTimedOut) onlineDown = true
            }
            glosses.add(g)
        }

        // ۳) موتور ترجمهٔ برنامه (منبع «موتور ترجمه»): برای واژه‌های بی‌ترجمه، کل عبارت را ترجمه می‌کند
        var engineTranslation: String? = null
        val unresolvedForEngine = glosses.indices.filter { glosses[it] == null }
        if (source.engine && unresolvedForEngine.isNotEmpty()) {
            val src = unresolvedForEngine.joinToString(" ") { toks[it].text }
            val r = runSafely {
                com.example.persianfontkeyboard.translate.TranslateEngine.translate(
                    app, src,
                    com.example.persianfontkeyboard.translate.TranslateSettings.from(app),
                    com.example.persianfontkeyboard.translate.TranslateSettings.toFor(app, placeFor(source))
                )
            }.getOrNull()
            val text = r?.text?.trim().orEmpty()
            if (text.isNotBlank()) {
                if (unresolvedForEngine.size == toks.size) engineTranslation = text
                else if (unresolvedForEngine.size == 1) glosses[unresolvedForEngine[0]] = WordGloss(toks[unresolvedForEngine[0]].text, text, "", "", Origin.ENGINE)
                else engineTranslation = (glosses.filterNotNull().joinToString(" ") { it.fa } + " " + text).trim()
                if (toks.size == 1) {
                    glosses[0] = WordGloss(toks[0].text, text, "", "", Origin.ENGINE)
                    engineTranslation = null
                }
            }
        }

        // ۴) هوش مصنوعی برای هرچه پیدا نشد
        var aiTranslation: String? = null
        var aiError: String? = null
        val unresolved = glosses.indices.filter { glosses[it] == null }
        if (source.ai && allowAi && unresolved.isNotEmpty()) {
            val known = glosses.mapIndexedNotNull { i, g -> g?.let { toks[i].text to it.fa } }
            val title = script?.title ?: scriptTitle
            val ai = runSafely { AiTranslateClient.translateText(original, title, known) }
            ai.onSuccess { r ->
                if (r.translation.isNotBlank()) aiTranslation = r.translation
                for (i in unresolved) {
                    val k = norm(toks[i].text)
                    val m = r.words.firstOrNull { norm(it.src) == k && it.fa.isNotBlank() }
                    if (m != null) {
                        glosses[i] = WordGloss(toks[i].text, m.fa, m.en, m.phonetic, Origin.AI)
                        TranslationMemory.remember(app, scriptKey, toks[i].text, m.fa, m.en, m.phonetic, "", "AI")
                    }
                }
                if (toks.size > 1 && r.translation.isNotBlank()) {
                    TranslationMemory.remember(app, scriptKey, original, r.translation, "", "", "", "AI")
                } else if (toks.size == 1 && glosses[0] == null && r.translation.isNotBlank()) {
                    glosses[0] = WordGloss(toks[0].text, r.translation, "", "", Origin.AI)
                    TranslationMemory.remember(app, scriptKey, toks[0].text, r.translation, "", "", "", "AI")
                }
            }.onFailure { e ->
                aiError = e.message?.takeIf { it.isNotBlank() } ?: friendlyError(e)
            }
        }

        val shown = glosses.mapIndexed { i, g ->
            g ?: WordGloss(toks[i].text, "", "", toks[i].latin, Origin.NONE, "", 0f)
        }
        for (g in shown) if (g.origin != Origin.NONE) TranslationMemory.count(g.origin.name, app)

        val joined = shown.joinToString(" ") { g ->
            when {
                g.fa.isNotBlank() -> g.fa
                g.phonetic.isNotBlank() -> "«${g.phonetic}»"
                else -> "؟"
            }
        }
        val translation = aiTranslation ?: engineTranslation ?: if (shown.any { it.origin != Origin.NONE }) joined else ""
        val origin = when {
            aiTranslation != null -> Origin.AI
            engineTranslation != null -> Origin.ENGINE
            shown.all { it.origin == Origin.NONE } -> Origin.NONE
            else -> shown.filter { it.origin != Origin.NONE }.groupBy { it.origin }
                .maxByOrNull { it.value.size }?.key ?: Origin.NONE
        }
        val result = Outcome(original, translation, shown, origin, aiError)
        if (aiError == null) synchronized(cache) { cache[cacheKey] = result }
        result
    }

    /**
     * خواندن و ترجمهٔ یک تصویر با هوش مصنوعی (برای دبیره‌هایی که تشخیص داخلی ندارند).
     * نتیجه در حافظهٔ یادگیرنده ذخیره می‌شود.
     */
    suspend fun readImageWithAi(ctx: Context, jpeg: ByteArray, scriptTitle: String, scriptKey: String): Outcome =
        withContext(Dispatchers.IO) {
            val app = ctx.applicationContext
            val r = runSafely { AiTranslateClient.readImage(jpeg, scriptTitle) }
            val ai = r.getOrNull()
                ?: return@withContext Outcome(
                    "", "", emptyList(), Origin.NONE,
                    r.exceptionOrNull()?.let { it.message?.takeIf { m -> m.isNotBlank() } ?: friendlyError(it) }
                )
            val words = ai.words.filter { it.src.isNotBlank() }.map {
                WordGloss(it.src, it.fa, it.en, it.phonetic, Origin.AI)
            }
            for (w in words) {
                if (w.fa.isNotBlank()) TranslationMemory.remember(app, scriptKey, w.src, w.fa, w.en, w.phonetic, "", "AI")
                TranslationMemory.count("AI", app)
            }
            if (ai.text.isNotBlank() && ai.translation.isNotBlank() && words.size > 1) {
                TranslationMemory.remember(app, scriptKey, ai.text, ai.translation, "", "", "", "AI")
            }
            Outcome(ai.text, ai.translation, words, if (ai.translation.isBlank()) Origin.NONE else Origin.AI)
        }

    // ───────────────────────── جستجوی آفلاین و آنلاین ─────────────────────────

    private suspend fun scriptWords(repo: DictionaryRepository, script: AncientScript): List<WordEntity> {
        val now = System.currentTimeMillis()
        scriptWordsCache?.let { if (it.first == script.name && now - it.second < 60_000) return it.third }
        val w = repo.wordsForScript(script)
        scriptWordsCache = Triple(script.name, now, w)
        return w
    }

    private suspend fun offlineLookup(
        repo: DictionaryRepository, t: TokenInput, script: AncientScript?, langId: String
    ): WordGloss? {
        val k = norm(t.text)
        if (k.isEmpty()) return null
        var w: WordEntity? = null
        if (script != null) w = repo.bestMatchForTerm(t.text, script.title)
        if (w == null) {
            w = exact(repo.search(t.text, langId, "", "", 12, 0, DictionaryRepository.SORT_RELEVANCE), k)
                ?: exact(repo.search(t.text, "", "", "", 12, 0, DictionaryRepository.SORT_RELEVANCE), k)
        }
        if (w == null && t.latin.isNotBlank()) {
            if (script != null) w = repo.lookupToken(t.latin, script)
            if (w == null) {
                w = exact(
                    repo.search(t.latin, "", "", "", 12, 0, DictionaryRepository.SORT_RELEVANCE),
                    norm(t.latin)
                )
            }
        }
        if (w != null) return gloss(t.text, w, Origin.OFFLINE, 1f)

        // شباهت شکلیِ نشانه‌ها (وقتی املای کتیبه کمی با واژهٔ دیکشنری فرق دارد)
        val slots = t.slots
        if (script != null && slots != null && slots.isNotEmpty()) {
            val hit = InscriptionSearch.rank(scriptWords(repo, script), slots, 1, 0.25f).firstOrNull()
            if (hit != null) return gloss(t.text, hit.word, Origin.OFFLINE, 1f - hit.cost)
        }
        return null
    }

    @Volatile private var lastOnlineTimedOut = false

    private suspend fun onlineLookup(repo: DictionaryRepository, t: TokenInput): WordGloss? {
        lastOnlineTimedOut = false
        val keys = listOf(t.text.trim(), t.latin.trim()).filter { it.isNotEmpty() }.distinct()
        for (q in keys) {
            val res = withTimeoutOrNull(6_000) { DictionaryRemote.searchApproved(q, 15) }
            if (res == null) { lastOnlineTimedOut = true; return null }
            val w = exact(res, norm(q)) ?: continue
            runSafely { repo.cacheRemote(listOf(w)) }   // از این پس آفلاین هم پیدا می‌شود
            return gloss(t.text, w, Origin.ONLINE, 1f)
        }
        return null
    }
}
