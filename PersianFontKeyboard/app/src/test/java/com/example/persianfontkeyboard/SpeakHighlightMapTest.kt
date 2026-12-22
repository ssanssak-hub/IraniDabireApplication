package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.WordHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakHighlightMapTest {

    private val words = WordHighlight.wordRanges("سلام دوست من امروز")   // ۴ کلمه

    @Test
    fun charPositionFindsTheWordItIsIn() {
        assertEquals(0, SpeakHighlightMap.wordAtChar(words, 0))
        assertEquals(0, SpeakHighlightMap.wordAtChar(words, 3))
        assertEquals(1, SpeakHighlightMap.wordAtChar(words, words[1][0]))
        assertEquals(3, SpeakHighlightMap.wordAtChar(words, 999))
        assertEquals(-1, SpeakHighlightMap.wordAtChar(emptyList(), 2))
    }

    @Test
    fun spaceBetweenWordsPointsAtTheNextWord() {
        // نویسهٔ فاصله (پایان کلمهٔ ۰) به کلمهٔ بعدی می‌رسد
        assertEquals(1, SpeakHighlightMap.wordAtChar(words, words[0][1]))
    }

    @Test
    fun indexMapKeepsSameCountAndScalesOtherwise() {
        assertEquals(2, SpeakHighlightMap.mapIndex(2, 5, 5))
        assertEquals(1, SpeakHighlightMap.mapIndex(2, 6, 3))   // ۶ کلمه خوانده، ۳ کلمه در پیام
        assertEquals(2, SpeakHighlightMap.mapIndex(9, 10, 3))
        assertEquals(-1, SpeakHighlightMap.mapIndex(-1, 5, 5))
        assertEquals(-1, SpeakHighlightMap.mapIndex(0, 0, 5))
        assertEquals(4, SpeakHighlightMap.mapIndex(99, 5, 5))   // بیرون از دامنه به آخرین کلمه می‌رسد
    }

    @Test
    fun timeMovesForwardThroughTheWords() {
        val a = SpeakHighlightMap.wordAtTime(words, 0, 4000)
        val b = SpeakHighlightMap.wordAtTime(words, 2000, 4000)
        val c = SpeakHighlightMap.wordAtTime(words, 4000, 4000)
        assertEquals(0, a)
        assertTrue(b in 1..2)
        assertEquals(3, c)
        assertEquals(-1, SpeakHighlightMap.wordAtTime(words, 10, 0))
    }

    @Test
    fun estimateScalesWithLengthAndRate() {
        val slow = SpeakHighlightMap.estimateMs(140, 0.5f)
        val fast = SpeakHighlightMap.estimateMs(140, 2.0f)
        assertTrue(slow > fast)
        assertEquals(10_000L, SpeakHighlightMap.estimateMs(140, 1.0f))
        assertEquals(800L, SpeakHighlightMap.estimateMs(1, 3.0f))
    }
}
