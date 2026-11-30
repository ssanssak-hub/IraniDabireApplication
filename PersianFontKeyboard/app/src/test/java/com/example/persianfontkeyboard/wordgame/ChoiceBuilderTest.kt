package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.ChoiceBuilder
import com.example.persianfontkeyboard.wordgame.domain.ChoiceMode
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ChoiceBuilderTest {

    private fun w(term: String, meaning: String, phonetic: String = "") = GameWord(
        id = term, wordKey = GameText.wordKey(term), markKey = "m:$term", term = term,
        units = GameText.split(term), phonetic = phonetic, meaning = meaning, english = "", dictionaryId = "d"
    )

    private val words = listOf(
        w("abc", "one", "abk"), w("abd", "two", "abd"), w("xyz", "three", "xyz"),
        w("qrs", "four", "qrs"), w("mno", "five", "mno")
    )

    @Test fun meaningQuestionHasCorrectOption() {
        val qs = ChoiceBuilder.build(ChoiceMode.MEANING, words, 5, Random(1))
        assertEquals(5, qs.size)
        for (q in qs) {
            assertEquals(4, q.options.size)
            assertEquals(q.word.meaning, q.options[q.correct])
            assertEquals(q.options.size, q.options.distinct().size)
        }
    }

    @Test fun readModeNeedsPhonetic() {
        val noPhon = words.map { it.copy(phonetic = "") }
        assertTrue(ChoiceBuilder.build(ChoiceMode.READ, noPhon, 5, Random(1)).isEmpty())
    }

    @Test fun listenModeHasNoPrompt() {
        val q = ChoiceBuilder.build(ChoiceMode.LISTEN, words, 1, Random(2)).first()
        assertEquals("", q.prompt)
        assertEquals(GameText.join(q.word.units), q.options[q.correct])
    }

    @Test fun tooFewWordsGivesNothing() {
        assertTrue(ChoiceBuilder.build(ChoiceMode.WORD, words.take(1), 5).isEmpty())
    }
}
