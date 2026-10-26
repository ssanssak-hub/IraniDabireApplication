package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.LanguageEntry
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.ScriptCompat
import com.example.persianfontkeyboard.wordgame.domain.ScriptEntry
import com.example.persianfontkeyboard.wordgame.domain.WordMarkKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * منبع واژه‌های بازی = همان دیکشنری داخلی برنامه (Room). هیچ فهرست زبان/خط/واژه‌ای ثابت نیست:
 *  ▪ فهرست بازی‌ها از «زبان‌ها و خط‌هایی که واقعاً واژه دارند» ساخته می‌شود و نام زبان‌ها از [LanguageCatalog]
 *    (که خودش از Firestore به‌روز می‌شود) می‌آید؛ پس زبان/خط تازه خودکار در فهرست می‌آید.
 *  ▪ چون دیکشنری روی گوشی ذخیره است، بازی آفلاین هم کار می‌کند. نتیجهٔ ساخت مرحله‌ها در حافظه کش می‌شود
 *    و با «امضای محتوای جدول واژه‌ها» (همان که FTS هم دارد) با هر تغییر دیکشنری خودکار باطل می‌شود.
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
        val script: String
    )

    private val dictDb get() = DictionaryDatabase.get(app)
    private val repo get() = DictionaryRepository.get(app)

    companion object {
        const val MIN_LETTERS = 2
        const val MAX_LETTERS = 14
        private const val VISIBLE = "term != '' AND status NOT IN ('pending','rejected')"
        private const val MAX_CACHE = 6

        private val cache = ConcurrentHashMap<String, Pair<String, LevelSet>>()
    }

    // ------------------------------------------------------------------ فهرست زبان/خط

    /** نام خطی که برای گروه‌بندی به‌کار می‌رود: خود برچسب خط، وگرنه خط پیش‌فرض زبان در کاتالوگ. */
    private fun scriptLabel(raw: String, languageId: String): String {
        val s = raw.trim()
        if (s.isNotEmpty()) return s
        val lang = LanguageCatalog.byId(languageId) ?: LanguageCatalog.find(languageId)
        return lang?.script?.trim().orEmpty()
    }

    suspend fun catalog(): GameCatalog = withContext(Dispatchers.IO) {
        repo.ensureSeeded()
        LanguageCatalog.init(app)
        class Cnt(val language: String, val script: String, val n: Int)

        val counts = ArrayList<Cnt>()
        dictDb.openHelper.readableDatabase
            .query("SELECT language, script, COUNT(*) FROM words WHERE $VISIBLE GROUP BY language, script")
            .use { c ->
                while (c.moveToNext()) {
                    counts.add(Cnt(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getInt(2)))
                }
            }

        val entries = ArrayList<LanguageEntry>()
        for ((langId, list) in counts.groupBy { it.language }) {
            val lang = LanguageCatalog.byId(langId) ?: LanguageCatalog.find(langId)
            val scripts = list
                .groupBy { scriptLabel(it.script, langId) }
                .map { (label, items) -> ScriptEntry(PlayKey(langId, label), items.sumOf { it.n }) }
                .sortedByDescending { it.wordRows }
            entries.add(
                LanguageEntry(
                    languageId = langId,
                    nameFa = lang?.fa ?: langId.ifBlank { "بدون زبان" },
                    nameEn = lang?.en ?: langId,
                    group = lang?.group ?: "سایر زبان‌ها",
                    rtl = lang?.rtl,
                    scripts = scripts
                )
            )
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
        val out = ArrayList<Row>()
        dictDb.openHelper.readableDatabase
            .query(
                "SELECT id, dictionaryId, term, farsi, english, phonetic, script FROM words " +
                    "WHERE language = ? AND $VISIBLE",
                arrayOf<Any?>(key.language)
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
                            script = script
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

    suspend fun levelSet(key: PlayKey): LevelSet = withContext(Dispatchers.Default) {
        repo.ensureSeeded()
        val signature = withContext(Dispatchers.IO) { dictDb.wordDao().signature() }
        val hit = cache[key.id]
        if (hit != null && hit.first == signature) return@withContext hit.second

        val rows = withContext(Dispatchers.IO) { loadRows(key) }
        val built = build(key, rows)
        if (cache.size >= MAX_CACHE) cache.clear()
        cache[key.id] = signature to built
        built
    }

    /** کش حافظه را پاک می‌کند (مثلاً بعد از ویرایش دیکشنری). */
    fun invalidate() = cache.clear()

    private fun build(key: PlayKey, rows: List<Row>): LevelSet {
        // ۱) شکستن به حرف‌ها و رد واژه‌های نامناسب (چندکلمه‌ای، خیلی کوتاه/بلند، بدون سرنخ)
        val candidates = ArrayList<Candidate>()
        for (r in rows) {
            val term = r.term.trim()
            if (term.isEmpty() || GameText.hasWhitespace(term)) continue
            val units = GameText.split(term)
            if (units.size < MIN_LETTERS || units.size > MAX_LETTERS) continue
            if (r.phonetic.isBlank() && r.farsi.isBlank() && r.english.isBlank()) continue
            candidates.add(Candidate(r, units, GameText.wordKey(units)))
        }

        // ۲) سازگاری با خط (نمایهٔ آماریِ خودِ همین خط)
        val profile = ScriptCompat.profile(candidates.map { it.units })
        val compatible = candidates.filter { profile.accepts(it.units) }

        // ۳) حذف تکراری‌ها (بهترین نسخه می‌ماند) و مرتب‌سازی از کوتاه به بلند
        val best = LinkedHashMap<String, Candidate>()
        for (c in compatible) {
            val old = best[c.wordKey]
            if (old == null || c.info > old.info) best[c.wordKey] = c
        }
        val sorted = best.values.sortedWith(compareBy<Candidate>({ it.units.size }, { it.wordKey }))

        val words = sorted.map { c ->
            GameWord(
                id = c.row.id,
                wordKey = c.wordKey,
                markKey = WordMarkKey.of(key.script, c.row.term),
                term = c.units.joinToString(""),
                units = c.units,
                phonetic = c.row.phonetic.trim(),
                meaning = c.row.farsi.trim().ifBlank { c.row.english.trim() },
                english = c.row.english.trim(),
                dictionaryId = c.row.dictionaryId
            )
        }

        val lang = LanguageCatalog.byId(key.language) ?: LanguageCatalog.find(key.language)
        val rtl = ScriptCompat.inferRtl(
            knownByScript = AncientScript.values().firstOrNull { it.title == key.script }?.rtl,
            knownByLanguage = lang?.rtl,
            sample = words.map { it.units }
        )
        return LevelSet(key, rtl, words, rows.size, rows.size - words.size)
    }
}
