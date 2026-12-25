package com.example.persianfontkeyboard.assistant

/** مقایسهٔ واژه‌به‌واژه (بزرگ‌ترین زیردنبالهٔ مشترک)، بدون اندروید. */
object TextDiff {
    const val SAME = 0
    const val REMOVED = 1
    const val ADDED = 2

    class Part(val text: String, val kind: Int)

    private val token = Regex("\\s+|\\S+")

    /** null یعنی متن برای مقایسه خیلی بلند است. */
    fun diff(old: String, new: String): List<Part>? {
        val a = token.findAll(old).map { it.value }.toList()
        val b = token.findAll(new).map { it.value }.toList()
        if (a.size.toLong() * b.size > 4_000_000L) return null
        val table = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed())
            table[i][j] = if (a[i] == b[j]) table[i + 1][j + 1] + 1 else maxOf(table[i + 1][j], table[i][j + 1])
        val out = ArrayList<Part>()
        fun add(text: String, kind: Int) {
            val last = out.lastOrNull()
            if (last != null && last.kind == kind) out[out.lastIndex] = Part(last.text + text, kind) else out.add(Part(text, kind))
        }
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && a[i] == b[j]) { add(a[i], SAME); i++; j++ }
            else if (i < a.size && (j >= b.size || table[i + 1][j] >= table[i][j + 1])) { add(a[i], REMOVED); i++ }
            else { add(b[j], ADDED); j++ }
        }
        return out
    }
}
