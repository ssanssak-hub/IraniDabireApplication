package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrProbeHeadersTest {
    @Test fun originOfStripsPathQueryAndUserInfo() {
        assertEquals("https://a.example.com:8080", TvrProbeHeaders.originOf("https://a.example.com:8080/live/x.m3u8?t=1"))
        assertEquals("http://h.tv", TvrProbeHeaders.originOf("http://user:pw@h.tv/p"))
        assertEquals("", TvrProbeHeaders.originOf("not a url"))
    }

    @Test fun firstAttemptAddsNothing() {
        assertTrue(TvrProbeHeaders.forAttempt(0, "https://h.tv/a.m3u8").isEmpty())
    }

    @Test fun secondAttemptAddsRefererAndOrigin() {
        val h = TvrProbeHeaders.forAttempt(1, "https://h.tv/a.m3u8")
        assertEquals("https://h.tv/", h["Referer"])
        assertEquals("https://h.tv", h["Origin"])
        assertFalse(h.containsKey("User-Agent"))
    }

    @Test fun thirdAttemptUsesVlcAgent() {
        val h = TvrProbeHeaders.forAttempt(TvrProbeHeaders.MAX_ATTEMPT, "https://h.tv/a.m3u8")
        assertEquals(TvrProbeHeaders.VLC_UA, h["User-Agent"])
        assertEquals("https://h.tv/", h["Referer"])
    }
}
