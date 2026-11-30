package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.Srs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SrsTest {
    @Test fun correctAnswerMovesUpAndStopsAtTop() {
        assertEquals(1, Srs.nextBox(0, true))
        assertEquals(Srs.MAX_BOX, Srs.nextBox(Srs.MAX_BOX, true))
    }

    @Test fun wrongAnswerFallsBackToZero() {
        assertEquals(0, Srs.nextBox(5, false))
    }

    @Test fun intervalsGrow() {
        assertEquals(100L, Srs.dueDay(100L, 0))
        assertEquals(101L, Srs.dueDay(100L, 1))
        assertEquals(132L, Srs.dueDay(100L, Srs.MAX_BOX))
    }

    @Test fun dueWhenDayReached() {
        assertTrue(Srs.isDue(10L, 10L))
        assertFalse(Srs.isDue(11L, 10L))
    }
}
