package com.example.persianfontkeyboard.wordgame.learn

import android.content.Context
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * همگام‌سازی با «فرهنگ واژگان»: واژه‌هایی که نگارش دبیره ایرانی دارند (فیلد iranianWriting) یا خودشان
 * به دبیره ایرانی‌اند، برای تبدیل دقیق‌تر و تمرین آزاد به کار می‌روند. با هر بار باز شدن صفحه دوباره خوانده می‌شود،
 * پس هر واژه‌ای که به فرهنگ واژگان افزوده شود خودکار در مبدل و تمرین دیده می‌شود.
 */
class LearnLexicon(val entries: List<Entry>) {

    data class Entry(val keys: String, val fa: String, val latin: String, val trusted: Boolean)

    private val mapP = HashMap<String, Entry>()
    private val mapL = HashMap<String, Entry>()
    private val mapK = HashMap<String, Entry>()

    init {
        for (e in entries) {
            mapK.putIfAbsent(DabirehCore.canonKeys(e.keys), e)
            if (e.trusted && e.fa.isNotBlank()) mapP.putIfAbsent(DabirehCore.canonPersian(e.fa), e)
            mapL.putIfAbsent(DabirehCore.canonLatin(e.latin), e)
        }
    }

    val size: Int get() = entries.size

    fun byPersian(word: String): Entry? = mapP[DabirehCore.canonPersian(word)]
    fun byLatin(word: String): Entry? = mapL[DabirehCore.canonLatin(DabirehCore.normalizeLatin(word))]
    fun byKeys(word: String): Entry? = mapK[DabirehCore.canonKeys(word)]

    /** واژه‌های فرهنگ واژگان که فقط از ۳۶ حرف ساخته شده‌اند، برای «تمرین آزاد». */
    fun practiceWords(): List<LearnWord> =
        LearnQuiz.usable(entries.filter { it.trusted }.map { LearnWord(it.fa, it.keys, it.latin) }).distinctBy { it.keys }

    companion object {
        val EMPTY = LearnLexicon(emptyList())

        suspend fun load(ctx: Context): LearnLexicon = withContext(Dispatchers.IO) {
            try {
                val db = DictionaryDatabase.get(ctx.applicationContext).openHelper.readableDatabase
                val list = ArrayList<Entry>()
                db.query(
                    "SELECT term, farsi, phonetic, iranianWriting FROM words " +
                        "WHERE iranianWriting != '' AND term != '' AND status NOT IN ('pending','rejected') LIMIT 20000"
                ).use { c ->
                    while (c.moveToNext()) {
                        val term = c.getString(0).orEmpty().trim()
                        val keys = c.getString(3).orEmpty().trim()
                        if (keys.isEmpty() || keys.contains('\n')) continue
                        val persian = if (DabirehCore.isArabicScript(term)) term else ""
                        val k = DabirehCore.closedKg(keys)
                        list.add(Entry(k, persian, DabirehCore.keysToLatin(k), persian.isNotEmpty()))
                    }
                }
                db.query(
                    "SELECT term, farsi, phonetic FROM words WHERE term != '' AND status NOT IN ('pending','rejected') " +
                        "AND (language LIKE 'irani_dabireh%' OR script LIKE '%دبیره ایرانی%') LIMIT 20000"
                ).use { c ->
                    while (c.moveToNext()) {
                        val keys = c.getString(0).orEmpty().trim()
                        if (keys.isEmpty() || keys.contains('\n') || !DabirehCore.usesOnly36(keys)) continue
                        val k = DabirehCore.closedKg(keys)
                        list.add(Entry(k, "", DabirehCore.keysToLatin(k), false))
                    }
                }
                LearnLexicon(list)
            } catch (_: Throwable) {
                EMPTY
            }
        }
    }
}
