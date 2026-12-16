package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SatReminderTest {
    private val min = 60_000L

    @Test fun delayBeforeStartMinusLead() {
        assertEquals(5 * min, SatReminderMath.delayMs(0, 15 * min, 60 * min, 10))
    }

    @Test fun delayIsZeroWhenLeadPassedButProgrammeRunning() {
        assertEquals(0L, SatReminderMath.delayMs(14 * min, 15 * min, 60 * min, 5))
        assertEquals(0L, SatReminderMath.delayMs(30 * min, 15 * min, 60 * min, 5))
    }

    @Test fun finishedProgrammeIsRejected() {
        assertEquals(-1L, SatReminderMath.delayMs(61 * min, 15 * min, 60 * min, 5))
        // مدت نامعلوم: یک دقیقه فرض می‌شود
        assertEquals(-1L, SatReminderMath.delayMs(17 * min, 15 * min, 0, 0))
    }

    @Test fun idIsStablePerChannelAndStart() {
        assertEquals(SatReminderMath.idOf("a", 1L), SatReminderMath.idOf("a", 1L))
        assertNotEquals(SatReminderMath.idOf("a", 1L), SatReminderMath.idOf("a", 2L))
        assertNotEquals(SatReminderMath.idOf("a", 1L), SatReminderMath.idOf("b", 1L))
    }

    @Test fun jsonRoundTrip() {
        val l = listOf(
            SatReminder("x1", "key1", "BBC فارسی", "اخبار ساعت ۲۰", 1000L, 5000L, 5),
            SatReminder("x2", "key2", "Ch2", "Film \"X\"", 2000L, 0L, 0)
        )
        assertEquals(l, SatReminderMath.fromJson(SatReminderMath.toJson(l)))
        assertEquals(emptyList<SatReminder>(), SatReminderMath.fromJson("not json"))
        assertEquals(emptyList<SatReminder>(), SatReminderMath.fromJson(null))
    }
}
