package com.example.persianfontkeyboard.translate

/**
 * متن بلند را برای موتورهایی که سقف طول دارند (مثل MyMemory با ۵۰۰ بایت) تکه‌تکه می‌کند
 * و بعد از ترجمه همان شکل خط‌ها و فاصله‌ها را برمی‌گرداند.
 */
object TranslateChunker {

    class Chunk(val text: String, val sep: String)

    private val SENTENCE_END = Regex("(?<=[.!?؟؛۔。！？…])\\s+")

    fun split(src: String, max: Int): List<Chunk> {
        val out = ArrayList<Chunk>()
        val limit = max.coerceAtLeast(40)
        var i = 0
        val n = src.length
        while (i < n) {
            val j = src.indexOf('\n', i)
            val line: String
            val sep: String
            if (j < 0) {
                line = src.substring(i)
                sep = ""
                i = n
            } else {
                line = src.substring(i, j).trimEnd('\r')
                sep = "\n"
                i = j + 1
            }
            if (line.isBlank()) {
                // خط خالی: به جداکنندهٔ تکهٔ قبلی اضافه می‌شود تا فاصلهٔ بین بندها حفظ شود
                if (out.isNotEmpty()) {
                    val last = out.removeAt(out.size - 1)
                    out.add(Chunk(last.text, last.sep + sep))
                }
                continue
            }
            if (line.length <= limit) {
                out.add(Chunk(line, sep))
            } else {
                val pieces = splitLong(line, limit)
                for (k in pieces.indices) {
                    out.add(Chunk(pieces[k], if (k == pieces.size - 1) sep else " "))
                }
            }
        }
        return out
    }

    private fun splitLong(line: String, limit: Int): List<String> {
        val sentences = line.split(SENTENCE_END).filter { it.isNotBlank() }
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() {
            if (cur.isNotEmpty()) {
                out.add(cur.toString())
                cur.setLength(0)
            }
        }
        for (s in sentences) {
            if (s.length > limit) {
                flush()
                out.addAll(splitWords(s, limit))
                continue
            }
            if (cur.isNotEmpty() && cur.length + 1 + s.length > limit) flush()
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        flush()
        return out
    }

    private fun splitWords(s: String, limit: Int): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (w in s.split(' ')) {
            var word = w
            while (word.length > limit) {
                if (cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                // نویسه‌های دوجایگاهی (خط‌های باستانی، ایموجی) از وسط بریده نشوند
                val cut = if (Character.isHighSurrogate(word[limit - 1])) limit - 1 else limit
                out.add(word.substring(0, cut))
                word = word.substring(cut)
            }
            if (cur.isNotEmpty() && cur.length + 1 + word.length > limit) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(word)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    /** ترجمه‌ها را با همان جداکننده‌های اصلی به هم می‌چسباند. */
    fun join(chunks: List<Chunk>, translated: List<String>): String {
        val sb = StringBuilder()
        for (k in chunks.indices) {
            sb.append(translated.getOrElse(k) { "" }).append(chunks[k].sep)
        }
        return sb.toString().trim()
    }
}
