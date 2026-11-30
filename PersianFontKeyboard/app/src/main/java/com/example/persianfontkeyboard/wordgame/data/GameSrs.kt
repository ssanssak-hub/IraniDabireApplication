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
        o.put(wordKey, JSONArray().put(next).put(Srs.dueDay(today, next)))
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

    fun clear(c: Context, playId: String) = p(c).edit().remove(playId).apply()
}
