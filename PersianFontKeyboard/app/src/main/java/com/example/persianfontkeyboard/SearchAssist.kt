package com.example.persianfontkeyboard.dictionary

import android.content.Context

/** تاریخچهٔ جستجوهای اخیر (حداکثر ۱۰ مورد). */
object RecentSearches {
    private fun prefs(c: Context) = c.getSharedPreferences("dictionary_prefs", Context.MODE_PRIVATE)

    fun list(c: Context): List<String> =
        prefs(c).getString("recent_searches", "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    fun add(c: Context, q: String) {
        val t = q.trim()
        if (t.length < 2) return
        val items = (listOf(t) + list(c).filter { it != t }).take(10)
        prefs(c).edit().putString("recent_searches", items.joinToString("\n")).apply()
    }

    fun clear(c: Context) {
        prefs(c).edit().remove("recent_searches").apply()
    }
}

object StringDistance {
    /** فاصلهٔ ویرایشی؛ اگر از max بیشتر شود max+1 برمی‌گرداند. */
    fun levenshtein(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return max + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
