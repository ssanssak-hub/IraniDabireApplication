package com.example.persianfontkeyboard.dictionary

import kotlin.math.max
import kotlin.math.min

/**
 * تطبیق «نشانه‌های خوانده‌شده از عکس» با واژه‌های دیکشنری.
 * هر جایگاه چند نشانهٔ کاندیدا دارد (اولی انتخاب فعلی، بقیه با جریمهٔ کم‌کم بیشتر)؛ فاصلهٔ ویرایشی وزن‌دار
 * جایگزینی، حذف و درج را می‌سنجد تا خطای کوچک در خواندن عکس مانع پیدا شدن واژه نشود.
 */
object InscriptionSearch {

    class Hit(val word: WordEntity, val cost: Float) {
        val percent: Int get() = ((1f - cost) * 100).toInt().coerceIn(0, 100)
    }

    /** جریمهٔ کاندیدای شمارهٔ k (۰ = انتخاب فعلی). */
    private val penalty = floatArrayOf(0f, 0.15f, 0.3f, 0.45f)

    /** نشانه‌های ریزِ واژه: بدون فاصله، نشانهٔ جداکنندهٔ واژه و نویسه‌های کنترل جهت. */
    private fun units(s: String): IntArray {
        val out = ArrayList<Int>()
        s.codePoints().forEach { cp ->
            val skip = Character.isWhitespace(cp) || cp == 0x103D0 || cp in 0x202A..0x202E || cp == 0x200E || cp == 0x200F
            if (!skip) out.add(cp)
        }
        return out.toIntArray()
    }

    /** @param slots برای هر جایگاه، کدپوینت‌های کاندیدا به ترتیب اولویت (اولی = انتخاب فعلی). */
    fun rank(words: List<WordEntity>, slots: List<IntArray>, limit: Int = 6, maxCost: Float = 0.45f): List<Hit> {
        val n = slots.size
        if (n == 0) return emptyList()
        val hits = ArrayList<Hit>()
        for (w in words) {
            for (text in listOf(w.term, w.iranianWriting)) {
                if (text.isBlank()) continue
                val t = units(text)
                if (t.isEmpty()) continue
                if (kotlin.math.abs(t.size - n) > max(2, max(t.size, n) / 2)) continue
                val cost = distance(slots, t) / max(n, t.size).toFloat()
                if (cost <= maxCost) {
                    hits.add(Hit(w, cost))
                    break
                }
            }
        }
        return hits.sortedWith(compareBy({ it.cost }, { it.word.term.length })).take(limit)
    }

    private fun distance(slots: List<IntArray>, t: IntArray): Float {
        val n = slots.size
        val m = t.size
        var prev = FloatArray(m + 1) { it.toFloat() }
        for (i in 1..n) {
            val cur = FloatArray(m + 1)
            cur[0] = i.toFloat()
            val cands = slots[i - 1]
            for (j in 1..m) {
                val k = cands.indexOf(t[j - 1])
                val sub = if (k in 0 until penalty.size) penalty[k] else 1f
                cur[j] = min(prev[j - 1] + sub, min(prev[j] + 1f, cur[j - 1] + 1f))
            }
            prev = cur
        }
        return prev[m]
    }
}
