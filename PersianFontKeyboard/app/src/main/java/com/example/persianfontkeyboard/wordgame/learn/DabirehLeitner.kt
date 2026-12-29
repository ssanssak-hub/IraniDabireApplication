package com.example.persianfontkeyboard.wordgame.learn

import android.content.Context
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.domain.Srs
import org.json.JSONArray
import org.json.JSONObject

/** واژه‌های اشتباه‌شده با فاصلهٔ زمانی دوباره پرسیده می‌شوند (همان جعبه‌های [Srs]). */
object DabirehLeitner {
    private fun prefs(c: Context) = c.getSharedPreferences("dabireh_leitner", Context.MODE_PRIVATE)

    private fun load(c: Context) = runCatching { JSONObject(prefs(c).getString("words", "{}").orEmpty()) }.getOrDefault(JSONObject())

    /** فقط واژهٔ اشتباه وارد جعبه می‌شود؛ پس از آخرین جعبه بیرون می‌رود. */
    fun record(c: Context, w: LearnWord, correct: Boolean) {
        val all = load(c)
        val old = all.optJSONArray(w.keys)
        if (old == null && correct) return
        val box = old?.optInt(0) ?: 0
        if (correct && box >= Srs.MAX_BOX) all.remove(w.keys)
        else {
            val next = Srs.nextBox(box, correct)
            all.put(w.keys, JSONArray().put(next).put(Srs.dueDay(DailyChallenge.dayNumber().toLong(), next)).put(w.fa).put(w.latin))
        }
        prefs(c).edit().putString("words", all.toString()).apply()
    }

    fun size(c: Context) = load(c).length()

    fun due(c: Context): List<LearnWord> {
        val all = load(c)
        val today = DailyChallenge.dayNumber().toLong()
        return all.keys().asSequence().mapNotNull { keys ->
            all.optJSONArray(keys)?.takeIf { Srs.isDue(it.optLong(1), today) }
                ?.let { LearnWord(it.optString(2), keys, it.optString(3)) }
        }.toList()
    }
}
