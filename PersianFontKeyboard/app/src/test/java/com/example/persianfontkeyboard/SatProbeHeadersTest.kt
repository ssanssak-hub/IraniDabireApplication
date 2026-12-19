package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatProbeHeadersTest {
    @Test fun originOfStripsPathQueryAndUserInfo() {
        assertEquals("https://a.example.com:8080", SatProbeHeaders.originOf("https://a.example.com:8080/live/x.m3u8?t=1"))
        assertEquals("http://h.tv", SatProbeHeaders.originOf("http://user:pw@h.tv/p"))
        assertEquals("", SatProbeHeaders.originOf("not a url"))
    }

    @Test fun firstAttemptAddsNothing() {
        assertTrue(SatProbeHeaders.forAttempt(0, "https://h.tv/a.m3u8").isEmpty())
    }

    @Test fun secondAttemptAddsRefererAndOrigin() {
        val h = SatProbeHeaders.forAttempt(1, "https://h.tv/a.m3u8")
        assertEquals("https://h.tv/", h["Referer"])
        assertEquals("https://h.tv", h["Origin"])
        assertFalse(h.containsKey("User-Agent"))
    }

    @Test fun thirdAttemptUsesVlcAgent() {
        val h = SatProbeHeaders.forAttempt(SatProbeHeaders.MAX_ATTEMPT, "https://h.tv/a.m3u8")
        assertEquals(SatProbeHeaders.VLC_UA, h["User-Agent"])
        assertEquals("https://h.tv/", h["Referer"])
    }
}
