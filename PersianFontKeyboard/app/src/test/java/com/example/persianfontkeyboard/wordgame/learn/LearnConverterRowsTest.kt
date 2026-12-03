package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnConverterRowsTest {

    @Test fun rowsKeepTheTypedOrderAndThreeWritings() {
        val rows = LearnConverterExport.rowsOf(
            listOf(Triple("gUl", "gol", "گل"), Triple("dIl", "del", "دل"))
        )
        assertEquals(listOf("گل", "دل"), rows.map { it.term })
        assertEquals(listOf("gUl", "dIl"), rows.map { it.iranian })
        assertEquals(listOf("gol", "del"), rows.map { it.phonetic })
    }

    @Test fun multiPartLexiconWordStaysOneRow() {
        // «آب گوره» در فرهنگ واژگان دو بخش دارد؛ باید یک ردیف بماند و ردیف‌های بعدی جابه‌جا نشوند
        val rows = LearnConverterExport.rowsOf(
            listOf(Triple("abgurI", "ābgure", "آب گوره"), Triple("gUl", "gol", "گل"))
        )
        assertEquals(2, rows.size)
        assertEquals("آب گوره", rows[0].term)
        assertEquals("gUl", rows[1].iranian)
    }

    @Test fun emptyTriplesAreDropped() {
        val rows = LearnConverterExport.rowsOf(listOf(Triple("", " ", ""), Triple("a", "ā", "آ")))
        assertEquals(1, rows.size)
        assertTrue(rows[0].iranian == "a")
    }
}
