package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** منطق خالص ارسال فیلم گوشی به تلویزیون (Range، نشانی شبکهٔ محلی، نام فایل)؛ بدون وابستگی به اندروید. */
class CastLanTest {

    @Test fun noRangeMeansWholeFile() {
        val r = CastLanLogic.parseRange(null, 1000L)
        assertEquals(CastLanLogic.FULL, r.kind)
        assertEquals(0L, r.start)
        assertEquals(999L, r.end)
        assertEquals(1000L, r.length)
    }

    @Test fun closedAndOpenRanges() {
        val a = CastLanLogic.parseRange("bytes=100-199", 1000L)
        assertEquals(CastLanLogic.PARTIAL, a.kind)
        assertEquals(100L, a.start)
        assertEquals(199L, a.end)
        assertEquals(100L, a.length)
        val b = CastLanLogic.parseRange("bytes=500-", 1000L)
        assertEquals(500L, b.start)
        assertEquals(999L, b.end)
    }

    @Test fun endIsClampedToFileSize() {
        val r = CastLanLogic.parseRange("bytes=900-5000", 1000L)
        assertEquals(CastLanLogic.PARTIAL, r.kind)
        assertEquals(999L, r.end)
    }

    @Test fun suffixRange() {
        val r = CastLanLogic.parseRange("bytes=-100", 1000L)
        assertEquals(900L, r.start)
        assertEquals(999L, r.end)
        val big = CastLanLogic.parseRange("bytes=-5000", 1000L)
        assertEquals(0L, big.start)
    }

    @Test fun firstOfSeveralRangesIsUsed() {
        val r = CastLanLogic.parseRange("bytes=0-9, 20-29", 1000L)
        assertEquals(0L, r.start)
        assertEquals(9L, r.end)
    }

    @Test fun badRanges() {
        assertEquals(CastLanLogic.BAD, CastLanLogic.parseRange("bytes=2000-3000", 1000L).kind)
        assertEquals(CastLanLogic.BAD, CastLanLogic.parseRange("bytes=500-100", 1000L).kind)
        assertEquals(CastLanLogic.BAD, CastLanLogic.parseRange("bytes=abc-", 1000L).kind)
        assertEquals(CastLanLogic.BAD, CastLanLogic.parseRange("bytes=-0", 1000L).kind)
        assertEquals(CastLanLogic.BAD, CastLanLogic.parseRange("bytes=0-10", 0L).kind)
    }

    @Test fun otherUnitsAreIgnored() {
        assertEquals(CastLanLogic.FULL, CastLanLogic.parseRange("items=1-2", 1000L).kind)
    }

    @Test fun privateAddresses() {
        assertTrue(CastLanLogic.isPrivateIpv4("192.168.1.20"))
        assertTrue(CastLanLogic.isPrivateIpv4("10.0.0.5"))
        assertTrue(CastLanLogic.isPrivateIpv4("172.16.4.1"))
        assertTrue(CastLanLogic.isPrivateIpv4("172.31.255.1"))
        assertFalse(CastLanLogic.isPrivateIpv4("172.32.0.1"))
        assertFalse(CastLanLogic.isPrivateIpv4("8.8.8.8"))
        assertFalse(CastLanLogic.isPrivateIpv4("192.168.1"))
        assertFalse(CastLanLogic.isPrivateIpv4("192.168.1.300"))
        assertFalse(CastLanLogic.isPrivateIpv4("a.b.c.d"))
    }

    @Test fun wifiBeatsMobileData() {
        assertTrue(CastLanLogic.ifaceScore("wlan0") > CastLanLogic.ifaceScore("eth0"))
        assertTrue(CastLanLogic.ifaceScore("eth0") > CastLanLogic.ifaceScore("ap0"))
        assertTrue(CastLanLogic.ifaceScore("rmnet_data1") < 0)
        assertTrue(CastLanLogic.ifaceScore("tun0") < 0)
        assertTrue(CastLanLogic.ifaceScore("lo") < 0)
    }

    @Test fun urlNameKeepsExtensionAndHasNoSlash() {
        assertEquals("movie.mp4", CastLanLogic.safeUrlName("movie.mp4"))
        assertEquals("my%20movie.mkv", CastLanLogic.safeUrlName("my movie.mkv"))
        assertFalse(CastLanLogic.safeUrlName("a/b\\c.mp4").contains("/"))
        assertEquals("movie.mp4", CastLanLogic.safeUrlName("   "))
    }
}
