package com.example.persianfontkeyboard.dictionary

import java.util.Locale

/**
 * تبدیل ساده و قاعده‌مند آوانگاری لاتین (مثل «ahura mazdaa») به خط فارسی.
 *
 * فقط وقتی استفاده می‌شود که مدل Piper فارسی برای متن لاتین صدای خالی برگرداند (نگاه کنید به PiperLocal.synth).
 * واکه‌های کوتاه با اعراب (َ ِ ُ) نوشته می‌شوند تا تلفظ حفظ شود؛ aa/ee/oo واکه‌های بلند هستند.
 */
object LatinToPersian {

    private const val FATHA = "\u064E"
    private const val KASRA = "\u0650"
    private const val DAMMA = "\u064F"

    /** دو حرفی‌ها اول بررسی می‌شوند. */
    private val digraphs = mapOf(
        "kh" to "خ", "sh" to "ش", "ch" to "چ", "zh" to "ژ", "gh" to "ق",
        "th" to "ث", "dh" to "ذ",
        "aa" to "ا", "ee" to "ی", "ii" to "ی", "oo" to "و", "uu" to "و"
    )

    private val consonants = mapOf(
        'b' to "ب", 'p' to "پ", 't' to "ت", 'j' to "ج", 'd' to "د", 'r' to "ر", 'z' to "ز",
        's' to "س", 'f' to "ف", 'q' to "ق", 'k' to "ک", 'g' to "گ", 'l' to "ل", 'm' to "م",
        'n' to "ن", 'v' to "و", 'w' to "و", 'h' to "ه", 'y' to "ی", 'c' to "ک", 'x' to "خ"
    )

    private fun isVowel(c: Char) = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u'

    /** یک واژهٔ لاتین (فقط حرف) را به فارسی برمی‌گرداند. */
    private fun word(w: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < w.length) {
            val two = if (i + 1 < w.length) w.substring(i, i + 2) else ""
            val dg = digraphs[two]
            if (dg != null) {
                // واکهٔ بلند اول واژه: آ
                out.append(if (i == 0 && two == "aa") "آ" else dg)
                i += 2
                continue
            }
            val c = w[i]
            val cons = consonants[c]
            if (cons != null) {
                out.append(cons)
            } else if (isVowel(c)) {
                val last = i == w.length - 1
                when {
                    i == 0 -> out.append(
                        when (c) {
                            'a' -> "ا$FATHA"
                            'e', 'i' -> "ا$KASRA"
                            else -> "ا$DAMMA"
                        }
                    )
                    last && (c == 'e' || c == 'a') -> out.append("ه")
                    else -> out.append(
                        when (c) {
                            'a' -> FATHA
                            'e', 'i' -> KASRA
                            else -> DAMMA
                        }
                    )
                }
            } else {
                out.append(c)
            }
            i++
        }
        return out.toString()
    }

    /** آیا متن حرف لاتین دارد؟ */
    fun hasLatin(text: String): Boolean = text.any { it in 'a'..'z' || it in 'A'..'Z' }

    /** کل متن را تبدیل می‌کند؛ جدا‌کننده‌ها و نشانه‌گذاری دست‌نخورده می‌مانند. */
    fun convert(text: String): String {
        val src = text.lowercase(Locale.ROOT)
        val out = StringBuilder()
        val cur = StringBuilder()
        fun flush() {
            if (cur.isNotEmpty()) {
                out.append(word(cur.toString()))
                cur.setLength(0)
            }
        }
        for (ch in src) {
            if (ch in 'a'..'z') {
                cur.append(ch)
            } else {
                flush()
                out.append(if (ch == ',') '،' else ch)
            }
        }
        flush()
        return out.toString()
    }
}
