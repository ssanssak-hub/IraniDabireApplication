package com.example.persianfontkeyboard.wordgame.domain

import com.example.persianfontkeyboard.dictionary.TextNormalizer

/** تطبیق «آنچه کاربر گفت یا نوشت» با واژهٔ مرحله؛ مشترک بین پاسخ با صدا و پاسخ با دست‌خط. */
object WordMatch {
    private val SEP = Regex("[\\s\\-]+")

    private fun loose(s: String): String = TextNormalizer.normalize(s).replace(SEP, "")

    /** شناسهٔ واژهٔ پیداشده، نگارش خودِ واژه، متن گفته‌شده یا آوانگاری. */
    fun matches(word: GameWord, text: String, heardId: String?, heardTerm: String?): Boolean {
        if (heardId != null && heardId == word.id) return true
        if (!heardTerm.isNullOrBlank() && GameText.wordKey(heardTerm) == word.wordKey) return true
        val t = text.trim()
        if (t.isEmpty()) return false
        if (GameText.wordKey(t) == word.wordKey) return true
        val ph = loose(word.phonetic)
        return ph.isNotEmpty() && loose(t) == ph
    }
}
