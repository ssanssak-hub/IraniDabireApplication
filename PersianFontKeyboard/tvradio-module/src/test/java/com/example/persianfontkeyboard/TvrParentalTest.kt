package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrParentalTest {
    private val min = 60_000L

    @Test fun defaultIsOneHour() {
        assertEquals(60, TvrParentalMath.DEFAULT_SESSION_MIN)
        assertTrue(TvrParentalMath.CHOICES_MIN.contains(60))
    }

    @Test fun staysOpenForTheChosenTime() {
        val t0 = 1_000_000L
        assertTrue(TvrParentalMath.isOpenAt(t0, t0 + 59 * min, 60))
        assertFalse(TvrParentalMath.isOpenAt(t0, t0 + 60 * min, 60))
        assertTrue(TvrParentalMath.isOpenAt(t0, t0 + 9 * min, 10))
        assertFalse(TvrParentalMath.isOpenAt(t0, t0 + 11 * min, 10))
    }

    @Test fun neverUnlockedOrLockedNowIsClosed() {
        assertFalse(TvrParentalMath.isOpenAt(0L, 5 * min, 60))
        assertFalse(TvrParentalMath.isOpenAt(-1L, 5 * min, 60))
    }

    @Test fun clockMovedBackwardsKeepsItClosed() {
        val t0 = 10_000_000L
        assertFalse(TvrParentalMath.isOpenAt(t0, t0 - min, 60))
    }
}
