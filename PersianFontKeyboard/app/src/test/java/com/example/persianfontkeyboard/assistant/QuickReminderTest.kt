package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickReminderTest {
    private fun read(s: String) = QuickReminder.parse(s)?.let { Triple(it.hour, it.minute, it.message) }

    @Test fun parses() {
        assertEquals(Triple(9, 0, "زنگ بزنم"), read("ساعت ۹ یادم بنداز زنگ بزنم"))
        assertEquals(Triple(21, 30, "دارو"), read("یادم بنداز ساعت ۹ و نیم شب که دارو"))
        assertEquals(Triple(7, 15, "یادآوری"), read("زنگ بذار ساعت 7:15"))
        assertNull(read("ساعت چنده"))
        assertNull(read("ساعت ۲۵ یادم بنداز برم"))
    }
}
