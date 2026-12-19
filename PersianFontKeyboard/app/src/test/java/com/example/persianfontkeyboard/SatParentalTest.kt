package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatParentalTest {
    private val min = 60_000L

    @Test fun defaultIsOneHour() {
        assertEquals(60, SatParentalMath.DEFAULT_SESSION_MIN)
        assertTrue(SatParentalMath.CHOICES_MIN.contains(60))
    }

    @Test fun staysOpenForTheChosenTime() {
        val t0 = 1_000_000L
        assertTrue(SatParentalMath.isOpenAt(t0, t0 + 59 * min, 60))
        assertFalse(SatParentalMath.isOpenAt(t0, t0 + 60 * min, 60))
        assertTrue(SatParentalMath.isOpenAt(t0, t0 + 9 * min, 10))
        assertFalse(SatParentalMath.isOpenAt(t0, t0 + 11 * min, 10))
    }

    @Test fun neverUnlockedOrLockedNowIsClosed() {
        assertFalse(SatParentalMath.isOpenAt(0L, 5 * min, 60))
        assertFalse(SatParentalMath.isOpenAt(-1L, 5 * min, 60))
    }

    @Test fun clockMovedBackwardsKeepsItClosed() {
        val t0 = 10_000_000L
        assertFalse(SatParentalMath.isOpenAt(t0, t0 - min, 60))
    }
}
