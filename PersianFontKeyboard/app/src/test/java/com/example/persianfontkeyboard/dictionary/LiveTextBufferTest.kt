package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTextBufferTest {

    @Test
    fun finalsAndPartialAreJoinedWithOneSpace() {
        val b = LiveTextBuffer(500)
        b.addFinal("سلام دنیا")
        b.setPartial("امروز هوا")
        assertEquals("سلام دنیا امروز هوا", b.text())
        assertEquals("سلام دنیا", b.finalText())
    }

    @Test
    fun finalClearsPartial() {
        val b = LiveTextBuffer(500)
        b.setPartial("hello wor")
        b.addFinal("hello world")
        assertEquals("hello world", b.text())
        assertNull(b.partialRange())
        assertNull(b.currentWordRange())
    }

    @Test
    fun currentWordIsLastWordOfPartial() {
        val b = LiveTextBuffer(500)
        b.addFinal("one two")
        b.setPartial("three four")
        val t = b.text()
        val r = b.currentWordRange()!!
        assertEquals("four", t.substring(r[0], r[1]))
        val p = b.partialRange()!!
        assertEquals("three four", t.substring(p[0], p[1]))
    }

    @Test
    fun partialAloneStartsAtZero() {
        val b = LiveTextBuffer(500)
        b.setPartial("alpha beta")
        val p = b.partialRange()!!
        assertEquals(0, p[0])
        assertEquals(10, p[1])
    }

    @Test
    fun blankInputsAreIgnoredAndNewlinesFlattened() {
        val b = LiveTextBuffer(500)
        b.addFinal("   ")
        b.addFinal("a\nb")
        b.addFinal("")
        assertEquals("a b", b.text())
    }

    @Test
    fun textIsCappedAndRangesStayInside() {
        val b = LiveTextBuffer(10)
        b.addFinal("abcdef")
        b.setPartial("ghijkl mnop")
        assertEquals(10, b.text().length)
        val r = b.currentWordRange()
        if (r != null) {
            assert(r[1] <= 10)
        }
        val p = b.partialRange()!!
        assertEquals(10, p[1])
    }

    @Test
    fun clearEmptiesEverything() {
        val b = LiveTextBuffer(500)
        b.addFinal("x")
        b.setPartial("y")
        b.clear()
        assertEquals("", b.text())
    }
}
