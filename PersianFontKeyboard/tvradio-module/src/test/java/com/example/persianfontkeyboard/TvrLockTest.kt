package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.security.AppLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrLockTest {
    @Test
    fun timeoutRules() {
        assertFalse(TvrLock.expired(0L, 99_000L, 0))
        assertTrue(TvrLock.expired(1_000L, 1_000L, 0))
        assertFalse(TvrLock.expired(1_000L, 30_999L, 30))
        assertTrue(TvrLock.expired(1_000L, 31_000L, 30))
    }

    /** اگر نام این متغیر در برنامه عوض شود، ساخت ماژول همین‌جا خبر می‌دهد. */
    @Test
    fun appLockFieldExists() {
        AppLock::class.java.getDeclaredField("backgroundAt")
    }
}
