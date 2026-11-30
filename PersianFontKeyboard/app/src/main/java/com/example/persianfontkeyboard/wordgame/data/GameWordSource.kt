package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.CommonWordsPahlavi
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.Language
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.dictionary.TextNormalizer
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.handwriting.WordForms
import com.example.persianfontkeyboard.wordgame.domain.GameCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.LanguageEntry
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.ScriptCompat
import com.example.persianfontkeyboard.wordgame.domain.ScriptEntry
import com.example.persianfontkeyboard.wordgame.domain.SkipReason
import com.example.persianfontkeyboard.wordgame.domain.SkippedWord
import com.example.persianfontkeyboard.wordgame.domain.WordMarkKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * منبع واژه‌های بازی = همان دیکشنری داخلی برنامه (Room). هیچ فهرست زبان/خط/واژه‌ای ثابت نیست:
 *  ▪ فهرست بازی‌ها = «همهٔ زبان‌ها و خط‌های فرهنگ واژگان» ([LanguageCatalog]: زبان‌های برنامه، زبان‌های تازهٔ Firestore،
 *    خط پیش‌فرض و خط‌های هر زبان، دبیره‌های برنامه) + هر زبان/خطی که واقعاً در دیکشنری واژه دارد؛ حتی اگر هنوز بی‌واژه باشد
 *    فهرست می‌شود و با رسیدن اولین واژه خودکار بازی‌شدنی می‌شود.
 *  ▪ واژهٔ همهٔ دیکشنری‌ها (رسمی، شخصی، واردشده، دانلودشده، مشارکتی/آنلاین و کش آنلاین) از یک جدول خوانده می‌شود؛ پس هر واژه‌ای که
 *    به هر دیکشنری افزوده یا دانلود شود، خودکار در بازیِ همان زبان و خط می‌آید. واژه‌ای که زبان یا خطش خالی است
 *    زبان/خط خودِ دیکشنری را می‌گیرد (همان قاعدهٔ DictionaryIdentity.fillBlanks).
 *  ▪ چون دیکشنری روی گوشی ذخیره است، بازی آفلاین هم کار می‌کند. نتیجهٔ ساخت مرحله‌ها در حافظه کش می‌شود و با «امضای محتوای
 *    واژه‌ها، دیکشنری‌ها و دست‌خط‌ها» با هر تغییر خودکار باطل می‌شود.
 *  ▪ هیچ دادهٔ ساختگی ساخته نمی‌شود؛ اگر واژهٔ سازگار نبود، مجموعهٔ مرحله‌ها خالی برمی‌گردد.
 */
class GameWordSource(private val app: Context) {

    private class Row(
        val id: String,
        val dictionaryId: String,
        val term: String,
        val farsi: String,
        val english: String,
        val phonetic: String,
        val script: String,
        /** نوع دیکشنری (official/personal/…)؛ برای ترتیب «پرکاربردها اول». */
        val kind: String = ""
    )

    private val dictDb get() = DictionaryDatabase.get(app)
    private val repo get() = DictionaryRepository.get(app)

    companion object {
        const val MIN_LETTERS = 2
        const val MAX_LETTERS = 14
        private const val MAX_CACHE = 6

        /** زبان مؤثر واژه: زبان خودش، وگرنه زبان دیکشنری (به‌جز «multi»). */
        private const val EFF_LANG =
            "COALESCE(NULLIF(TRIM(w.language), ''), NULLIF(NULLIF(TRIM(d.language), 'multi'), ''), '')"

        /** خط مؤثر واژه: خط خودش، وگرنه خط پیش‌فرض دیکشنری. */
        private const val EFF_SCRIPT = "COALESCE(NULLIF(TRIM(w.script), ''), NULLIF(TRIM(d.script), ''), '')"
        private const val FROM_WORDS = "FROM words w LEFT JOIN dictionaries d ON d.id = w.dictionaryId"
        private const val VISIBLE = "w.term != '' AND w.status NOT IN ('pending','rejected')"

        private val cache = ConcurrentHashMap<String, Pair<String, LevelSet>>()

        /** شناسهٔ استانداردِ زبان از شناسه یا متن آزاد («Old Persian - پارسی باستان»)؛ «multi» و خالی = بدون زبان. */
        internal fun canonLang(raw: String): String {
            val t = raw.trim()
            if (t.isEmpty() || t == "multi") return ""
            return LanguageCatalog.byId(t)?.id ?: LanguageCatalog.find(t)?.id ?: t
        }

        /** نام خطی که برای گروه‌بندی به‌کار می‌رود: خود برچسب خط، وگرنه خط پیش‌فرض زبان در کاتالوگ. */
        internal fun scriptLabel(raw: String, languageId: String): String {
            val s = raw.trim()
            if (s.isNotEmpty()) return s
            return LanguageCatalog.byId(languageId)?.script?.trim().orEmpty()
        }

        private fun scriptTokens(s: String): Set<String> =
            TextNormalizer.normalize(s)
                .split(' ', '-', '/', '(', ')', '،', '+')
                .filter { it.isNotBlank() }
                .toSet()

        /**
         * آیا دو برچسب خط یکی‌اند؟ «میخی» ⊂ «میخی پارسی باستان» ⊂ «پارسی باستان (میخی هخامنشی)»؛ برای اینکه خطِ
         * اعلام‌شدهٔ یک زبان در کاتالوگ با همان خط که در واژه‌ها به نام دیگری نوشته شده دوبار فهرست نشود.
         */
        internal fun sameScript(a: String, b: String): Boolean {
            val x = scriptTokens(a)
            val y = scriptTokens(b)
            if (x.isEmpty() || y.isEmpty()) return false
            return x.containsAll(y) || y.containsAll(x)
        }
    }

    /** فیلتر دیکشنری و برچسبِ انتخاب‌شدهٔ کاربر (خالی = همه) به‌صورت شرط SQL و آرگومان‌هایش. */
    private fun filter(): Pair<String, List<Any?>> {
        val sql = StringBuilder()
        val args = ArrayList<Any?>()
        val dictId = GameSettings.dictFilter(app)
        if (dictId.isNotEmpty()) { sql.append(" AND w.dictionaryId = ?"); args.add(dictId) }
        val tag = GameSettings.tagFilter(app)
        if (tag.isNotEmpty()) { sql.append(" AND w.tags LIKE ?"); args.add("%\"" + tag + "\"%") }
        return sql.toString() to args
    }

    /** همهٔ برچسب‌های واژه‌های دیکشنری (برای انتخاب «فقط واژه‌های این دسته»)، مرتب. */
    suspend fun tags(): List<String> = withContext(Dispatchers.IO) {
        val out = java.util.TreeSet<String>()
        val gson = com.google.gson.Gson()
        val type = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
        dictDb.openHelper.readableDatabase
            .query("SELECT DISTINCT w.tags $FROM_WORDS WHERE $VISIBLE AND w.tags != '[]' AND w.tags != ''")
            .use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0).orEmpty()
                    try {
                        gson.fromJson<List<String>>(raw, type)?.forEach { t -> if (t.isNotBlank()) out.add(t.trim()) }
                    } catch (e: Exception) { /* ردیف ناخوانا */ }
                }
            }
        out.toList()
    }

    // ------------------------------------------------------------------ فهرست زبان/خط

    /** خط‌هایی که کاتالوگ برای این زبان اعلام کرده: خط پیش‌فرض + فهرست خط‌ها. */
    private fun declaredScripts(lang: Language): List<String> {
        val out = LinkedHashSet<String>()
        lang.script.trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (s in lang.scripts) s.trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
        return out.toList()
    }

    /** دبیره‌های خودِ برنامه به تفکیک زبانی که واژه‌هایشان با آن زبان ذخیره می‌شود (همان قاعدهٔ بذر دیکشنری). */
    private fun appScriptsByLanguage(): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        for (s in AncientScript.values()) {
            val lang = if (CommonWordsPahlavi.supports(s)) "middle_persian" else repo.languageIdFor(s)
            out.getOrPut(lang) { ArrayList() }.add(s.title)
        }
        return out
    }

    suspend fun catalog(): GameCatalog = withContext(Dispatchers.IO) {
        repo.ensureSeeded()
        LanguageCatalog.init(app)

        // ۱) شمارش واژه‌های دیکشنری به تفکیک (زبان مؤثر، خط مؤثر) از همهٔ دیکشنری‌ها
        val counts = LinkedHashMap<String, LinkedHashMap<String, Int>>()
        val canon = HashMap<String, String>()
        val (fSql, fArgs) = filter()
        dictDb.openHelper.readableDatabase
            .query("SELECT $EFF_LANG, $EFF_SCRIPT, COUNT(*) $FROM_WORDS WHERE $VISIBLE$fSql GROUP BY 1, 2", fArgs.toTypedArray())
            .use { c ->
                while (c.moveToNext()) {
                    val rawLang = c.getString(0).orEmpty()
                    val lang = canon.getOrPut(rawLang) { canonLang(rawLang) }
                    val script = scriptLabel(c.getString(1).orEmpty(), lang)
                    val perScript = counts.getOrPut(lang) { LinkedHashMap() }
                    perScript[script] = (perScript[script] ?: 0) + c.getInt(2)
                }
            }

        val appScripts = appScriptsByLanguage()

        fun entryFor(id: String, lang: Language?): LanguageEntry {
            val perScript = counts[id].orEmpty()
            val scripts = LinkedHashMap<String, Int>()
            // خط‌هایی که واژه دارند: پرواژه‌ترین اول
            for ((label, n) in perScript.entries.sortedByDescending { it.value }) scripts[label] = n
            // خط‌های اعلام‌شده (کاتالوگ زبان + دبیره‌های برنامه) که هنوز واژه ندارند، با شمارش صفر
            val declared = ArrayList<String>()
            if (lang != null) declared.addAll(declaredScripts(lang))
            appScripts[id]?.let { declared.addAll(it) }
            for (d in declared) {
                if (scripts.keys.none { it == d || sameScript(it, d) }) scripts[d] = 0
            }
            if (scripts.isEmpty()) scripts[""] = 0
            return LanguageEntry(
                languageId = id,
                nameFa = lang?.fa ?: id.ifBlank { "بدون زبان" },
                nameEn = lang?.en ?: id.ifBlank { "No language" },
                group = lang?.group ?: "سایر زبان‌ها",
                rtl = lang?.rtl,
                scripts = scripts.map { (label, n) -> ScriptEntry(PlayKey(id, label), n) }
            )
        }

        // ۲) همهٔ زبان‌های فرهنگ واژگان + زبان‌هایی که فقط در واژه‌ها هستند
        val entries = ArrayList<LanguageEntry>()
        val seen = HashSet<String>()
        for (lang in LanguageCatalog.all) {
            if (seen.add(lang.id)) entries.add(entryFor(lang.id, lang))
        }
        for (id in counts.keys) {
            if (seen.add(id)) entries.add(entryFor(id, LanguageCatalog.byId(id)))
        }

        // ترتیب: همان ترتیب گروه‌ها و زبان‌ها در کاتالوگ برنامه؛ ناشناخته‌ها آخر
        val groupOrder = LanguageCatalog.groups
        val langOrder = LanguageCatalog.all.map { it.id }
        entries.sortWith(
            compareBy<LanguageEntry>(
                { val g = groupOrder.indexOf(it.group); if (g < 0) Int.MAX_VALUE else g },
                { val l = langOrder.indexOf(it.languageId); if (l < 0) Int.MAX_VALUE else l },
                { it.nameFa }
            )
        )
        GameCatalog(entries)
    }

    // ------------------------------------------------------------------ مرحله‌ها

    private fun loadRows(key: PlayKey): List<Row> {
        val db = dictDb.openHelper.readableDatabase
        // مقدارهای خامِ زبان که با زبان این بازی یکی‌اند (شناسه، نام یا برچسب «English - فارسی»، یا زبان دیکشنری)
        val variants = ArrayList<String>()
        db.query("SELECT DISTINCT $EFF_LANG $FROM_WORDS WHERE $VISIBLE").use { c ->
            while (c.moveToNext()) {
                val raw = c.getString(0).orEmpty()
                if (canonLang(raw) == key.language) variants.add(raw)
            }
        }
        if (variants.isEmpty()) return emptyList()
        val marks = variants.joinToString(",") { "?" }
        val (dictSql, extra) = filter()
        val args: Array<Any?> = (variants.map { it as Any? } + extra).toTypedArray()
        val out = ArrayList<Row>()
        db.query(
            "SELECT w.id, w.dictionaryId, w.term, w.farsi, w.english, w.phonetic, $EFF_SCRIPT, IFNULL(d.kind, '') " +
                "$FROM_WORDS WHERE $VISIBLE AND $EFF_LANG IN ($marks)$dictSql",
            args
        ).use { c ->
            while (c.moveToNext()) {
                val script = c.getString(6).orEmpty()
                if (scriptLabel(script, key.language) != key.script) continue
                out.add(
                    Row(
                        id = c.getString(0).orEmpty(),
                        dictionaryId = c.getString(1).orEmpty(),
                        term = c.getString(2).orEmpty(),
                        farsi = c.getString(3).orEmpty(),
                        english = c.getString(4).orEmpty(),
                        phonetic = c.getString(5).orEmpty(),
                        script = script,
                        kind = c.getString(7).orEmpty()
                    )
                )
            }
        }
        return out
    }

    private class Candidate(val row: Row, val units: List<String>, val wordKey: String) {
        /** هرچه سرنخ و اطلاعات بیشتر، امتیاز بیشتر؛ برای انتخاب بهترین نسخهٔ واژه‌های تکراری. */
        val info: Int
            get() = (if (row.farsi.isNotBlank()) 2 else 0) +
                (if (row.phonetic.isNotBlank()) 2 else 0) +
                (if (row.english.isNotBlank()) 1 else 0)
    }

    /** امضای ترکیبی واژه‌ها + دیکشنری‌ها + دست‌خط‌ها؛ با هر تغییر یکی از آن‌ها عوض می‌شود. */
    private suspend fun signature(): String = withContext(Dispatchers.IO) {
        var dicts = ""
        dictDb.openHelper.readableDatabase
            .query("SELECT COUNT(*) || ':' || IFNULL(SUM(updatedAt), 0) FROM dictionaries")
            .use { c -> if (c.moveToFirst()) dicts = c.getString(0).orEmpty() }
        dictDb.wordDao().signature() + "|" + dicts + "|" + dictDb.handwritingDao().signature()
    }

    suspend fun levelSet(key: PlayKey): LevelSet = withContext(Dispatchers.Default) {
        repo.ensureSeeded()
        LanguageCatalog.init(app)
        val sig = signature()
        val cacheId = "${key.id}~${GameSettings.levelOrder(app)}~${GameSettings.dictFilter(app)}~${GameSettings.tagFilter(app)}"
        val hit = cache[cacheId]
        if (hit != null && hit.first == sig) return@withContext hit.second

        val rows = withContext(Dispatchers.IO) { loadRows(key) }
        // واژه‌هایی که دست‌خط اختصاصی دارند: بر پایهٔ شناسهٔ واژه یا شکل نرمال‌شدهٔ خودِ واژه
        val (hwIds, hwKeys) = withContext(Dispatchers.IO) {
            val dao = dictDb.handwritingDao()
            HashSet(dao.wordIdsWithHandwriting()) to HashSet(dao.termKeysWithHandwriting())
        }
        val built = build(key, rows, hwIds, hwKeys, GameSettings.levelOrder(app))
        if (cache.size >= MAX_CACHE) cache.clear()
        cache[cacheId] = sig to built
        built
    }

    /** کش حافظه را پاک می‌کند (مثلاً بعد از ویرایش دیکشنری). */
    fun invalidate() = cache.clear()

    /** رکورد کامل واژه برای تلفظ (صدای ضبط‌شده، نشانی صوتی یا موتور گفتار) و سنجش تلفظ؛ null اگر دیگر در دیکشنری نیست. */
    suspend fun entity(word: GameWord): WordEntity? = withContext(Dispatchers.IO) { repo.word(word.id) }

    private fun build(key: PlayKey, rows: List<Row>, hwIds: Set<String>, hwKeys: Set<String>, order: Int): LevelSet {
        val skippedWords = ArrayList<SkippedWord>()
        // ۱) شکستن به حرف‌ها و رد واژه‌های نامناسب (چندکلمه‌ای، خیلی کوتاه/بلند، بدون سرنخ)
        val candidates = ArrayList<Candidate>()
        for (r in rows) {
            val term = r.term.trim()
            if (term.isEmpty()) continue
            if (GameText.hasWhitespace(term)) { skippedWords.add(SkippedWord(r.id, term, SkipReason.MULTI_WORD)); continue }
            val units = GameText.split(term)
            if (units.size < MIN_LETTERS) { skippedWords.add(SkippedWord(r.id, term, SkipReason.TOO_SHORT)); continue }
            if (units.size > MAX_LETTERS) { skippedWords.add(SkippedWord(r.id, term, SkipReason.TOO_LONG)); continue }
            if (r.phonetic.isBlank() && r.farsi.isBlank() && r.english.isBlank()) { skippedWords.add(SkippedWord(r.id, term, SkipReason.NO_CLUE)); continue }
            candidates.add(Candidate(r, units, GameText.wordKey(units)))
        }

        // ۲) سازگاری با خط (نمایهٔ آماریِ خودِ همین خط)
        val profile = ScriptCompat.profile(candidates.map { it.units })
        val compatible = ArrayList<Candidate>()
        for (c in candidates) {
            if (profile.accepts(c.units)) compatible.add(c)
            else skippedWords.add(SkippedWord(c.row.id, c.row.term.trim(), SkipReason.SCRIPT_MISMATCH))
        }

        // ۳) حذف تکراری‌ها (بهترین نسخه می‌ماند) و مرتب‌سازی
        val best = LinkedHashMap<String, Candidate>()
        for (c in compatible) {
            val old = best[c.wordKey]
            if (old == null || c.info > old.info) best[c.wordKey] = c
        }
        for (c in compatible) if (best[c.wordKey] !== c) skippedWords.add(SkippedWord(c.row.id, c.row.term.trim(), SkipReason.DUPLICATE))
        val sorted = if (order == GameSettings.ORDER_COMMON) {
            // پرکاربردها اول: واژگان رسمی برنامه، بعد واژه‌های پراطلاعات‌تر، بعد کوتاه‌تر
            best.values.sortedWith(compareBy<Candidate>({ if (it.row.kind == "official") 0 else 1 }, { -it.info }, { it.units.size }, { it.wordKey }))
        } else {
            best.values.sortedWith(compareBy<Candidate>({ it.units.size }, { it.wordKey }))
        }

        val words = sorted.map { c ->
            val hasHw = c.row.id in hwIds || WordForms.termKey(c.row.term) in hwKeys
            GameWord(
                id = c.row.id,
                wordKey = c.wordKey,
                markKey = WordMarkKey.of(key.script, c.row.term),
                term = c.units.joinToString(""),
                units = c.units,
                phonetic = c.row.phonetic.trim(),
                meaning = c.row.farsi.trim().ifBlank { c.row.english.trim() },
                english = c.row.english.trim(),
                dictionaryId = c.row.dictionaryId,
                hasHandwriting = hasHw
            )
        }

        val lang = LanguageCatalog.byId(key.language)
        val rtl = ScriptCompat.inferRtl(
            knownByScript = AncientScript.values().firstOrNull { it.title == key.script }?.rtl,
            knownByLanguage = lang?.rtl,
            sample = words.map { it.units }
        )
        return LevelSet(key, rtl, words, rows.size, rows.size - words.size, skippedWords)
    }
}
