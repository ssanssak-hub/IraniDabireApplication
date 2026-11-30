package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.wordgame.domain.Srs
import org.json.JSONArray
import org.json.JSONObject

/** ذخیرهٔ جعبهٔ مرور هر واژه (SharedPreferences؛ بدون تغییر ساختار دیتابیس). کلید: بازی (زبان|خط) ← کلید واژه. */
object GameSrs {
    private const val PREFS = "word_game_srs"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(c: Context, playId: String): JSONObject =
        try { JSONObject(p(c).getString(playId, "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    @Synchronized
    fun record(c: Context, playId: String, wordKey: String, correct: Boolean, today: Long) {
        val o = load(c, playId)
        val box = o.optJSONArray(wordKey)?.optInt(0, 0) ?: 0
        val next = Srs.nextBox(box, correct)
        val first = o.optJSONArray(wordKey)?.optLong(2, today) ?: today
        o.put(wordKey, JSONArray().put(next).put(Srs.dueDay(today, next)).put(first))
        p(c).edit().putString(playId, o.toString()).apply()
    }

    /** کلید واژه‌هایی که امروز (یا زودتر) باید مرور شوند. */
    @Synchronized
    fun dueKeys(c: Context, playId: String, today: Long): Set<String> {
        val o = load(c, playId)
        val out = HashSet<String>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            val a = o.optJSONArray(k) ?: continue
            if (Srs.isDue(a.optLong(1, 0L), today)) out.add(k)
        }
        return out
    }

    /** خلاصهٔ پیشرفت یادگیری در همهٔ بازی‌ها. */
    class Summary(
        /** تعداد واژه در هر جعبه (۰ تا ۶). */
        val boxes: IntArray,
        /** تعداد واژه‌هایی که برای اولین‌بار در هر یک از ۸ هفتهٔ اخیر یاد گرفته شده‌اند (قدیمی‌ترین اول). */
        val learnedPerWeek: IntArray,
        val due: Int,
        val total: Int
    ) {
        /** واژه‌های جعبهٔ ۴ به بالا (فاصلهٔ مرور ≥ ۸ روز) = تسلط. */
        val mastered: Int get() = (4 until boxes.size).sumOf { boxes[it] }
    }

    @Synchronized
    fun summary(c: Context, today: Long, weeks: Int = 8): Summary {
        val boxes = IntArray(Srs.MAX_BOX + 1)
        val perWeek = IntArray(weeks)
        val thisWeek = com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge.weekNumber(today)
        var due = 0
        var total = 0
        for (playId in p(c).all.keys) {
            val o = load(c, playId)
            val it = o.keys()
            while (it.hasNext()) {
                val a = o.optJSONArray(it.next()) ?: continue
                total++
                boxes[a.optInt(0, 0).coerceIn(0, Srs.MAX_BOX)]++
                if (Srs.isDue(a.optLong(1, 0L), today)) due++
                val ago = (thisWeek - com.example.persianfontkeyboard.wordgame.domain.WeeklyChallenge.weekNumber(a.optLong(2, today))).toInt()
                if (ago in 0 until weeks) perWeek[weeks - 1 - ago]++
            }
        }
        return Summary(boxes, perWeek, due, total)
    }

    /** شمار همهٔ واژه‌هایی که امروز در همهٔ بازی‌ها موعد مرورشان رسیده (برای اعلان یادآور). */
    @Synchronized
    fun dueCount(c: Context, today: Long): Int {
        var n = 0
        for (playId in p(c).all.keys) n += dueKeys(c, playId, today).size
        return n
    }

    fun clear(c: Context, playId: String) = p(c).edit().remove(playId).apply()
}
