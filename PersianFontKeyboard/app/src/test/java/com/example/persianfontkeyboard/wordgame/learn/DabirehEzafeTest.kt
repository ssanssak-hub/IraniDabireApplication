package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Test

class DabirehEzafeTest {
    private fun keys(s: String) = DabirehCore.persianToKeys(s, ezafe = true)

    @Test fun rules() {
        assertEquals("xanIP ma", keys("خانه ی ما"))
        assertEquals("xanIP ma", keys("خانه\u200Cی ما"))
        assertEquals("xāneye mā", DabirehCore.keysToLatin("xanIP ma", true))
        assertEquals("kuyP ma", keys("کوی ما"))
        assertEquals("kuy", keys("کوی"))
        assertEquals("bArayI", keys("برای"))
        assertEquals("barāye", DabirehCore.keysToLatin("bArayI", true))
    }
}
