package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLiveSubsTest {
    private fun cue(id: Long, s: Double, e: Double, o: String, t: String? = null) = StreamLiveCueIn(id, s, e, o, t)

    @Test fun mapsTimelineToRecordingTime() {
        val c = StreamLiveSubsCore()
        // اکنون = ۱۰۰٬۰۰۰ms، پخش ۵ ثانیه عقب‌تر از لبهٔ زنده، موقعیت روی محور = ۲۰ ثانیه
        // ساعت دیوار محتوا در محور ۰ = ۱۰۰٬۰۰۰ − ۵٬۰۰۰ − ۲۰٬۰۰۰ = ۷۵٬۰۰۰
        c.update(100_000L, 5_000L, 20.0, 0, listOf(cue(1, 22.0, 24.0, "hello")))
        // فایل ضبط از ساعت ۷۵٬۰۰۰ شروع شده → خط در ثانیهٔ ۲۲ تا ۲۴
        val srt = c.toSrt(75_000L, 2)
        assertTrue(srt, srt.contains("00:00:22,000 --> 00:00:24,000"))
        assertTrue(srt.contains("hello"))
    }

    @Test fun translationArrivingLaterIsAdded() {
        val c = StreamLiveSubsCore()
        c.update(10_000L, 0L, 0.0, 0, listOf(cue(1, 1.0, 2.0, "salam")))
        c.update(12_000L, 0L, 2.0, 0, listOf(cue(1, 1.0, 2.0, "salam", "hello")))
        assertTrue(c.toSrt(10_000L, 0).contains("hello"))
        assertTrue(!c.toSrt(10_000L, 0).contains("salam"))
        val both = c.toSrt(10_000L, 1)
        assertTrue(both.contains("hello\nsalam"))
        assertTrue(c.toSrt(10_000L, 2).contains("salam"))
    }

    @Test fun cuesBeforeRecordingStartAreDropped() {
        val c = StreamLiveSubsCore()
        c.update(50_000L, 0L, 0.0, 0, listOf(cue(1, -30.0, -28.0, "old"), cue(2, 5.0, 6.0, "new")))
        val srt = c.toSrt(50_000L, 2)
        assertTrue(!srt.contains("old"))
        assertTrue(srt.startsWith("1\n"))
        assertTrue(srt.contains("new"))
    }

    @Test fun sameIdInDifferentEpochsDoesNotCollide() {
        val c = StreamLiveSubsCore()
        c.update(0L, 0L, 0.0, 0, listOf(cue(1, 1.0, 2.0, "first")))
        c.update(0L, 0L, 0.0, 1, listOf(cue(1, 3.0, 4.0, "second")))
        assertEquals(2, c.size())
    }

    @Test fun blankAndEmptyOutput() {
        val c = StreamLiveSubsCore()
        c.update(0L, 0L, 0.0, 0, listOf(cue(1, 1.0, 2.0, "  ")))
        assertEquals(0, c.size())
        assertEquals("", c.toSrt(0L, 0))
        assertEquals("01:02:03,004", StreamLiveSubsCore.stamp(3_723_004L))
    }
}
