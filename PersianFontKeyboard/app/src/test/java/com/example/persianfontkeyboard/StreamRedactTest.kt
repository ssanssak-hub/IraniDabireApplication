package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StreamRedactTest {

    @Test
    fun hidesUserInfoXtreamPathAndToken() {
        val out = StreamRedact.redact("https://user:pa55@host.tv:8080/live/u1/p2/123.m3u8?token=abc123&x=1")
        assertEquals("https://***@host.tv:8080/live/***/***/123.m3u8?token=***&x=1", out)
    }

    @Test
    fun hidesSignedUrlParamsButKeepsHarmlessOnes() {
        val out = StreamRedact.redact("http://h/seg.ts?sig=ZZ&Key-Pair-Id=K1&exp=99&hdnea=st=1~exp=2~hmac=ff")
        assertEquals("http://h/seg.ts?sig=***&Key-Pair-Id=***&exp=99&hdnea=***", out)
    }

    @Test
    fun hidesAuthorizationAndCookieLines() {
        val out = StreamRedact.redact("Authorization: Bearer abcdefghijklmnop1234\nCookie: a=b")
        assertEquals("Authorization: ***\nCookie: ***", out)
    }

    @Test
    fun leavesPlainTextAndPlainUrlsAlone() {
        assertEquals("http://h/live/ch1/index.m3u8", StreamRedact.redact("http://h/live/ch1/index.m3u8"))
        assertEquals("basic information about it", StreamRedact.redact("basic information about it"))
        assertEquals("", StreamRedact.redact(""))
    }

    @Test
    fun passwordAndUserParamsAreHiddenAndFragmentKept() {
        val out = StreamRedact.redact("link: https://a/b.mpd?password=hunter2&user=bob#frag")
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("bob"))
        assertEquals("link: https://a/b.mpd?password=***&user=***#frag", out)
    }
}
