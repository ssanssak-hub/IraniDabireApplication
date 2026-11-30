package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.WordMatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordMatchTest {
    private val word = GameWord(
        id = "w1", wordKey = GameText.wordKey("کتاب"), markKey = "m", term = "کتاب",
        units = GameText.split("کتاب"), phonetic = "ketâb", meaning = "book", english = "book", dictionaryId = "d"
    )

    @Test fun matchesById() = assertTrue(WordMatch.matches(word, "x", "w1", null))
    @Test fun matchesWrittenForm() = assertTrue(WordMatch.matches(word, "كتاب", null, null))
    @Test fun matchesPhonetic() = assertTrue(WordMatch.matches(word, "ketâb", null, null))
    @Test fun rejectsOther() = assertFalse(WordMatch.matches(word, "قلم", "w2", "قلم"))
    @Test fun rejectsEmpty() = assertFalse(WordMatch.matches(word, "  ", null, null))
}
