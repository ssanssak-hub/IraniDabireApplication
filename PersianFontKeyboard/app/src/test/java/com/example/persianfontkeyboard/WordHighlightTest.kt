package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.WordHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordHighlightTest {

    @Test fun rangesSplitOnWhitespace() {
        val r = WordHighlight.wordRanges("  hello   big world ")
        assertEquals(3, r.size)
        assertEquals(2, r[0][0]); assertEquals(7, r[0][1])
        assertEquals(10, r[1][0]); assertEquals(13, r[1][1])
        assertTrue(WordHighlight.wordRanges("   ").isEmpty())
        assertTrue(WordHighlight.wordRanges("").isEmpty())
    }

    @Test fun progressIsClamped() {
        assertEquals(0.0, WordHighlight.progress(1.0, 2.0, 6.0), 1e-9)
        assertEquals(0.5, WordHighlight.progress(4.0, 2.0, 6.0), 1e-9)
        assertEquals(1.0, WordHighlight.progress(9.0, 2.0, 6.0), 1e-9)
        assertEquals(1.0, WordHighlight.progress(3.0, 5.0, 5.0), 1e-9)
    }

    @Test fun firstAndLastWordAtTheEnds() {
        val r = WordHighlight.wordRanges("one two three four")
        assertEquals(0, WordHighlight.currentWord(r, 0.0))
        assertEquals(3, WordHighlight.currentWord(r, 1.0))
        assertEquals(-1, WordHighlight.currentWord(emptyList(), 0.5))
    }

    @Test fun wordIndexNeverGoesBackwards() {
        val r = WordHighlight.wordRanges("a quick brown fox jumps over the lazy dog")
        var last = -1
        var p = 0.0
        while (p <= 1.0001) {
            val w = WordHighlight.currentWord(r, p)
            assertTrue(w >= last)
            last = w
            p += 0.01
        }
        assertEquals(r.size - 1, last)
    }

    @Test fun longWordsTakeLonger() {
        // «a internationalization b»: کلمهٔ وسط (بلند) باید بخش بزرگ‌تری از بازه را بگیرد
        val r = WordHighlight.wordRanges("a internationalization b")
        assertEquals(1, WordHighlight.currentWord(r, 0.5))
    }

    @Test fun modesChooseWhatToHighlight() {
        assertTrue(WordHighlight.applies(WordHighlight.MODE_BOTH, true))
        assertTrue(WordHighlight.applies(WordHighlight.MODE_BOTH, false))
        assertTrue(WordHighlight.applies(WordHighlight.MODE_ORIGINAL, true))
        assertFalse(WordHighlight.applies(WordHighlight.MODE_ORIGINAL, false))
        assertTrue(WordHighlight.applies(WordHighlight.MODE_TRANSLATION, false))
        assertFalse(WordHighlight.applies(WordHighlight.MODE_TRANSLATION, true))
    }
}
