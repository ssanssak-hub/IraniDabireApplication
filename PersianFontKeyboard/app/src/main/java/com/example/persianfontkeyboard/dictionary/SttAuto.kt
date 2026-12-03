package com.example.persianfontkeyboard.dictionary

/** تشخیص خودکار زبان و خط از روی متنی که موتور شنیده است. */
object SttAuto {

    class Detected(val langId: String, val scriptKey: String, val scriptTitle: String)

    private fun inRange(ch: Char, a: Int, b: Int) = ch.code in a..b

    fun detect(text: String): Detected {
        var arabic = 0; var latin = 0; var hebrew = 0; var armenian = 0; var georgian = 0
        var persianOnly = 0; var arabicOnly = 0; var pashto = 0
        for (ch in text) {
            when {
                inRange(ch, 0x0600, 0x06FF) || inRange(ch, 0x0750, 0x077F) || inRange(ch, 0xFB50, 0xFDFF) || inRange(ch, 0xFE70, 0xFEFF) -> {
                    arabic++
                    if (ch in "پچژگکی") persianOnly++
                    if (ch in "يكةىأإ") arabicOnly++
                    if (ch in "ټډړږښڅځ") pashto++
                }
                inRange(ch, 0x0590, 0x05FF) -> hebrew++
                inRange(ch, 0x0530, 0x058F) -> armenian++
                inRange(ch, 0x10A0, 0x10FF) -> georgian++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        val top = maxOf(arabic, latin, hebrew, armenian, georgian)
        if (top == 0) return Detected("en", SttScripts.LATIN, "Latin")
        return when (top) {
            arabic -> {
                val id = when {
                    pashto > 0 -> "pashto"
                    arabicOnly > persianOnly -> "arabic"
                    else -> "persian"
                }
                Detected(id, SttScripts.PERSO_ARABIC, "Persian / Arabic")
            }
            hebrew -> Detected("ancient_hebrew", "", "Hebrew")
            armenian -> Detected("armenian", "", "Armenian")
            georgian -> Detected("georgian", "", "Georgian")
            else -> Detected("en", SttScripts.LATIN, "Latin")
        }
    }
}
