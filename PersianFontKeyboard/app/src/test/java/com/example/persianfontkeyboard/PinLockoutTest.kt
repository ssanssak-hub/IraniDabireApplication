package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.security.AppLock
import com.example.persianfontkeyboard.security.PinStore
import org.junit.Assert.assertEquals
import org.junit.Test

class PinLockoutTest {
    @Test
    fun movingTheClockForwardDoesNotUnlock() {
        assertEquals(20_000L, PinStore.remaining(30_000L, 999_999L, 30_000L, 10_000L, 30_000L))
    }

    @Test
    fun savedFilesAreHiddenInDuressModeAndWhileTextsAreLocked() {
        assertEquals(true, AppLock.hideFiles(true, false, false, true))
        assertEquals(true, AppLock.hideFiles(false, true, true, false))
        assertEquals(false, AppLock.hideFiles(false, true, true, true))
        assertEquals(false, AppLock.hideFiles(false, false, true, false))
    }

    @Test
    fun afterRebootTheWallClockDecides() {
        assertEquals(0L, PinStore.remaining(30_000L, 40_000L, 900_000L, 5_000L, 30_000L))
        assertEquals(10_000L, PinStore.remaining(30_000L, 20_000L, 900_000L, 5_000L, 30_000L))
    }
}
