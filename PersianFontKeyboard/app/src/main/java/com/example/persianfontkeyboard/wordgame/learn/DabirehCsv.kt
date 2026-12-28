package com.example.persianfontkeyboard.wordgame.learn

/** ورود و خروجی CSV واژه‌های کاربر: «فارسی,دبیره,لاتین» (بدون وابستگی به اندروید). */
object DabirehCsv {
    const val HEADER = "فارسی,دبیره,لاتین"

    fun write(words: List<Pair<String, String>>): String =
        (listOf(HEADER) + words.map { (fa, k) -> listOf(fa, k, DabirehCore.keysToLatin(k)).joinToString(",") })
            .joinToString("\n")

    class Parsed(val words: List<Pair<String, String>>, val skipped: Int)

    /** جداکننده: ویرگول، تب یا نقطه‌ویرگول. ستون سوم (لاتین) نادیده گرفته می‌شود. */
    fun read(text: String): Parsed {
        val words = LinkedHashMap<String, String>()
        var skipped = 0
        for (line in text.removePrefix("\uFEFF").lines()) {
            if (line.isBlank() || line.trim() == HEADER) continue
            val p = line.split(',', '\t', ';').map { it.trim().removeSurrounding("\"") }
            val fa = p.getOrElse(0) { "" }
            val k = p.getOrElse(1) { "" }
            val ok = DabirehCore.isArabicScript(fa) && fa.none { it.isWhitespace() } &&
                k.isNotEmpty() && k.none { it.isWhitespace() } && DabirehCore.usesOnly36(k)
            if (ok) words[fa] = k else skipped++
        }
        return Parsed(words.toList(), skipped)
    }
}
