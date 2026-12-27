package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Test

class DabirehEzafeTest {
    private fun keys(s: String) = DabirehCore.persianToKeys(s, ezafe = true)

    @Test fun rules() {
        assertEquals("xanIP ma", keys("خانه ی ما"))
        assertEquals("xanIP ma", keys("خانه\u200Cی ما"))
        assertEquals("xāneye mā", DabirehCore.keysToLatin("xanIP ma", true))
        assertEquals("kuy ma", keys("کوی ما"))
        assertEquals("kuy", keys("کوی"))
        assertEquals("bArayI", keys("برای"))
        assertEquals("barāye", DabirehCore.keysToLatin("bArayI", true))
    }

    @Test fun finalYeWithoutP() {
        for (w in listOf("مِی", "کِی", "خوی", "کوی", "هوی")) {
            assertEquals(w, false, keys("$w ما").contains('P'))
            assertEquals(w, false, DabirehCore.persianToKeys("$w ما").contains('P'))
        }
        assertEquals("P", keys("جای ما").substringBefore(' ').takeLast(1))
    }
}
