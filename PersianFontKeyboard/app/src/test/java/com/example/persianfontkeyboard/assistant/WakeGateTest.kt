package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class WakeGateTest {
    @Test fun wake() {
        val g = WakeGate()
        assertEquals("", "null", g.accept("خط کیبورد را فارسی کن", 0, false).toString())
        assertEquals("", "بنویس سلام", g.accept("دستیار، بنویس سلام", 0, false).toString())
        assertEquals("", "", g.accept("دستیار.", 100, false).toString())
        assertEquals("", "کمک", g.accept("کمک", 2000, false).toString())
        assertEquals("", "null", g.accept("کمک", 3000, false).toString())
    }
}
