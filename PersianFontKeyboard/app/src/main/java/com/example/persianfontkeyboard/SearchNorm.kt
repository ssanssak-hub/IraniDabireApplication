package com.example.persianfontkeyboard

/** یکسان‌سازی متن برای جستجو: ی/ک عربی، نیم‌فاصله، اعراب و بزرگی و کوچکی حروف نادیده گرفته می‌شوند. */
object SearchNorm {
    fun of(s: CharSequence): String {
        val out = StringBuilder()
        for (c in s) {
            when {
                c == 'ي' || c == 'ى' || c == 'ئ' -> out.append('ی')
                c == 'ك' -> out.append('ک')
                c == 'أ' || c == 'إ' || c == 'آ' -> out.append('ا')
                c == 'ة' || c == 'ۀ' -> out.append('ه')
                c == 'ؤ' -> out.append('و')
                c == '\u200c' || c.isWhitespace() -> out.append(' ')
                c in '\u064B'..'\u065F' || c == '\u0670' || c == '\u0640' || c == '\u0654' -> Unit
                else -> out.append(c.lowercaseChar())
            }
        }
        return out.toString().replace(Regex(" +"), " ").trim()
    }

    /** همهٔ کلمه‌های [query] (به هر ترتیب) در [text] باشند. */
    fun matches(text: String, query: String): Boolean {
        val t = of(text)
        val compact = t.replace(" ", "")
        return of(query).split(' ').all { it in t || it in compact }
    }
}
