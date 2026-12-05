package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieFormatTest {
    @Test fun bytesFormatting() {
        assertEquals("512 B", MovieFormat.bytes(512, false))
        assertEquals("1.5 MB", MovieFormat.bytes(1_572_864, false))
        assertEquals("unknown", MovieFormat.bytes(-1, false))
    }

    @Test fun clockAndEta() {
        assertEquals("1:05", MovieFormat.clock(65_000))
        assertEquals("1:01:01", MovieFormat.clock(3_661_000))
        assertEquals(-1L, MovieFormat.etaSeconds(10, 100, 0.0))
        assertEquals(9L, MovieFormat.etaSeconds(10, 100, 10.0))
    }

    @Test fun percentAndSpeedLabel() {
        assertEquals(50, MovieFormat.percent(50, 100))
        assertEquals(0, MovieFormat.percent(5, -1))
        assertEquals("1×", MovieFormat.speedLabel(1f))
        assertEquals("1.25×", MovieFormat.speedLabel(1.25f))
    }

    @Test fun urlHelpers() {
        assertEquals("mkv", MovieFormat.extFromUrl("https://x.com/a/My%20Film.mkv?token=1"))
        assertNull(MovieFormat.extFromUrl("https://x.com/watch"))
        assertEquals("My Film", MovieFormat.titleFromUrl("https://x.com/a/My%20Film.mkv?token=1"))
        assertTrue(MovieFormat.isHls("https://x.com/live/index.m3u8?a=b"))
        assertTrue(MovieFormat.isDash("https://x.com/v.mpd"))
        assertTrue(MovieFormat.isHttpUrl("https://x.com/v.mp4"))
        assertFalse(MovieFormat.isHttpUrl("ftp://x.com/v.mp4"))
    }

    @Test fun headersAndNames() {
        assertEquals(1000L, MovieFormat.contentRangeTotal("bytes 100-999/1000"))
        assertEquals(-1L, MovieFormat.contentRangeTotal("bytes 0-9/*"))
        assertEquals("a b.mp4", MovieFormat.filenameFromDisposition("attachment; filename=\"a b.mp4\""))
        assertEquals("movie", MovieFormat.sanitize("///"))
        assertEquals("a b", MovieFormat.sanitize("a:b"))
        assertEquals("mkv", MovieFormat.extFromMime("video/x-matroska; charset=x"))
    }

    @Test fun headersAndSharedLinks() {
        val h = MovieFormat.parseHeaders("Referer: https://a.com/\nCookie: x=1\nRange: bytes=0-\nbad line\n")
        assertEquals(2, h.size)
        assertEquals("https://a.com/", h["Referer"])
        assertEquals("x=1", h["Cookie"])
        assertEquals("https://x.com/v.mp4", MovieFormat.extractUrl("ببین: https://x.com/v.mp4، عالیه"))
        assertNull(MovieFormat.extractUrl("no link here"))
        assertTrue(MovieFormat.isAdaptive("https://x.com/a.m3u8"))
        assertFalse(MovieFormat.isAdaptive("https://x.com/a.mp4"))
    }
}
