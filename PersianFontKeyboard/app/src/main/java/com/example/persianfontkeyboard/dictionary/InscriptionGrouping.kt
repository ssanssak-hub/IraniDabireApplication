package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.InscriptionReader

/**
 * ساخت واژه و متن از نشانه‌های خوانده‌شدهٔ کتیبه؛ مشترک بین «عکس کتیبه»، «جستجو با عکس کتیبه» و «ترجمه AR».
 * sel[i] = شمارهٔ کاندیدای انتخاب‌شده برای نشانهٔ i؛ removed = نشانه‌های حذف‌شده.
 */
object InscriptionGrouping {

    /** نشانهٔ جداکنندهٔ واژه در پارسی باستان. */
    const val DIVIDER = "\uD800\uDFD0"

    private fun chosen(items: List<InscriptionReader.Item>, sel: IntArray, i: Int): InscriptionReader.Cand? =
        items[i].cands.getOrNull(sel.getOrElse(i) { 0 })

    fun textOfItem(items: List<InscriptionReader.Item>, sel: IntArray, i: Int): String =
        chosen(items, sel, i)?.entry?.text ?: ""

    private fun isDivider(items: List<InscriptionReader.Item>, sel: IntArray, i: Int) =
        textOfItem(items, sel, i) == DIVIDER

    /** واژه‌ها به ترتیب خواندن (راست‌به‌چپ برای دبیره‌های RTL)؛ هر واژه فهرست شمارهٔ نشانه‌هاست. */
    fun groups(items: List<InscriptionReader.Item>, sel: IntArray, removed: Set<Int>, rtl: Boolean): List<List<Int>> {
        val visual = ArrayList<MutableList<Int>>()
        var cur: MutableList<Int>? = null
        var prevLine = -1
        for (i in items.indices) {
            if (i in removed) continue
            val item = items[i]
            if (item.cands.isEmpty()) continue
            if (isDivider(items, sel, i)) { cur = null; prevLine = item.line; continue }
            if (cur == null || item.line != prevLine || item.gapBefore) {
                cur = ArrayList()
                visual.add(cur)
            }
            cur.add(i)
            prevLine = item.line
        }
        val byLine = LinkedHashMap<Int, MutableList<List<Int>>>()
        for (g in visual) byLine.getOrPut(items[g[0]].line) { ArrayList() }.add(g)
        val out = ArrayList<List<Int>>()
        for ((_, gs) in byLine) {
            val ordered = if (rtl) gs.reversed() else gs
            for (g in ordered) out.add(if (rtl) g.reversed() else g)
        }
        return out
    }

    fun textOf(items: List<InscriptionReader.Item>, sel: IntArray, g: List<Int>): String =
        g.joinToString("") { textOfItem(items, sel, it) }

    fun latinOf(items: List<InscriptionReader.Item>, sel: IntArray, g: List<Int>): String =
        g.joinToString("") { chosen(items, sel, it)?.entry?.latin ?: "" }

    /** برای هر جایگاه، کدپوینت‌های کاندیدا به ترتیب اولویت (اولی = انتخاب فعلی). */
    fun slotsOf(items: List<InscriptionReader.Item>, sel: IntArray, g: List<Int>): List<IntArray> =
        g.map { i ->
            val cands = items[i].cands
            val s = sel.getOrElse(i) { 0 }
            val order = listOf(s) + cands.indices.filter { it != s }
            order.take(4).map { cands[it].entry.text.codePointAt(0) }.toIntArray()
        }

    fun toTokens(items: List<InscriptionReader.Item>, sel: IntArray, gs: List<List<Int>>): List<SmartTranslateEngine.TokenInput> =
        gs.map { g ->
            SmartTranslateEngine.TokenInput(textOf(items, sel, g), latinOf(items, sel, g), slotsOf(items, sel, g))
        }
}
