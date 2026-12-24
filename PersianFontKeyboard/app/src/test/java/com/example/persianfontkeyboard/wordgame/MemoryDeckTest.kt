package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.MemoryDeck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class MemoryDeckTest {

    private fun w(term: String, meaning: String) = GameWord(
        id = term, wordKey = GameText.wordKey(term), markKey = "m:$term", term = term,
        units = GameText.split(term), phonetic = "", meaning = meaning, english = "", dictionaryId = "d"
    )

    @Test fun everyWordHasExactlyOnePair() {
        val words = listOf("abc", "abd", "xyz", "qrs", "mno", "tuv", "def", "ghi").map { w(it, "m-$it") }
        val deck = MemoryDeck.build(words, Random(1))
        assertEquals(MemoryDeck.PAIRS * 2, deck.size)
        for ((_, cards) in deck.groupBy { it.pair }) {
            assertEquals(2, cards.size)
            assertEquals(1, cards.count { it.isWord })
        }
    }

    @Test fun duplicateMeaningsAndTooFewWords() {
        assertTrue(MemoryDeck.build(listOf(w("abc", "x"), w("abd", "x"))).isEmpty())
        assertTrue(MemoryDeck.build(listOf(w("abc", ""), w("abd", "y"))).isEmpty())
    }
}
