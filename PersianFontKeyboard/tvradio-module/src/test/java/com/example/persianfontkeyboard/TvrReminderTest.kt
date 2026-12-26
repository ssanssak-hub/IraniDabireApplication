package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TvrReminderTest {
    private val min = 60_000L

    @Test fun delayBeforeStartMinusLead() {
        assertEquals(5 * min, TvrReminderMath.delayMs(0, 15 * min, 60 * min, 10))
    }

    @Test fun delayIsZeroWhenLeadPassedButProgrammeRunning() {
        assertEquals(0L, TvrReminderMath.delayMs(14 * min, 15 * min, 60 * min, 5))
        assertEquals(0L, TvrReminderMath.delayMs(30 * min, 15 * min, 60 * min, 5))
    }

    @Test fun finishedProgrammeIsRejected() {
        assertEquals(-1L, TvrReminderMath.delayMs(61 * min, 15 * min, 60 * min, 5))
        // مدت نامعلوم: یک دقیقه فرض می‌شود
        assertEquals(-1L, TvrReminderMath.delayMs(17 * min, 15 * min, 0, 0))
    }

    @Test fun idIsStablePerChannelAndStart() {
        assertEquals(TvrReminderMath.idOf("a", 1L), TvrReminderMath.idOf("a", 1L))
        assertNotEquals(TvrReminderMath.idOf("a", 1L), TvrReminderMath.idOf("a", 2L))
        assertNotEquals(TvrReminderMath.idOf("a", 1L), TvrReminderMath.idOf("b", 1L))
    }

    @Test fun jsonRoundTrip() {
        val l = listOf(
            TvrReminder("x1", "key1", "BBC فارسی", "اخبار ساعت ۲۰", 1000L, 5000L, 5),
            TvrReminder("x2", "key2", "Ch2", "Film \"X\"", 2000L, 0L, 0)
        )
        assertEquals(l, TvrReminderMath.fromJson(TvrReminderMath.toJson(l)))
        assertEquals(emptyList<TvrReminder>(), TvrReminderMath.fromJson("not json"))
        assertEquals(emptyList<TvrReminder>(), TvrReminderMath.fromJson(null))
    }
}
