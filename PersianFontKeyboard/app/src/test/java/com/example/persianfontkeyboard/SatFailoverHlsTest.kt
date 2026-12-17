package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class SatFailoverHlsTest {

    private val mixed = listOf("https://a/1.mpd", "https://a/2.m3u8", "https://a/3.mpd")
    private fun k(u: String) = SatFailLogCodec.keyOf(u)

    @Test
    fun hlsComesFirstEvenWhenUnknownIfPreferred() {
        val st = listOf(SatHealth.OK, SatHealth.UNKNOWN, SatHealth.OK)
        assertEquals(1, SatFailoverLogic.pickNext(mixed, mixed[0], emptySet(), st, emptySet(), preferHls = true))
        // بدون ترجیح، لینک سالمِ DASH مقدم است (رفتار قدیمی)
        assertEquals(2, SatFailoverLogic.pickNext(mixed, mixed[0], emptySet(), st, emptySet(), preferHls = false))
    }

    @Test
    fun deadHlsIsNeverPickedEvenIfPreferred() {
        val st = listOf(SatHealth.OK, SatHealth.DEAD, SatHealth.OK)
        assertEquals(2, SatFailoverLogic.pickNext(mixed, mixed[0], emptySet(), st, emptySet(), preferHls = true))
    }

    @Test
    fun fewerRecordedFailuresWinTies() {
        val urls = listOf("https://a/1.m3u8", "https://a/2.m3u8", "https://a/3.m3u8")
        val counts = mapOf(k(urls[1]) to 5, k(urls[2]) to 1)
        assertEquals(2, SatFailoverLogic.pickNext(urls, urls[0], emptySet(), emptyList(), emptySet(), false, counts))
    }

    @Test
    fun firstHlsPrefersHealthyOne() {
        val urls = listOf("https://a/a.m3u8", "https://a/b.m3u8", "https://a/c.mpd")
        assertEquals(1, SatFailoverLogic.firstHls(urls, listOf(SatHealth.UNKNOWN, SatHealth.OK, SatHealth.OK)))
        assertEquals(0, SatFailoverLogic.firstHls(urls, listOf(SatHealth.UNKNOWN, SatHealth.UNKNOWN, SatHealth.OK)))
        assertEquals(-1, SatFailoverLogic.firstHls(listOf("https://a/c.mpd"), listOf(SatHealth.OK)))
    }

    @Test
    fun startMovesToHlsOnlyWhenPreferredIsNotAliveHls() {
        val st = listOf(SatHealth.OK, SatHealth.UNKNOWN, SatHealth.OK)
        assertEquals(1, SatFailoverLogic.preferHlsStart(mixed, st, 0))
        assertEquals(1, SatFailoverLogic.preferHlsStart(mixed, st, 1))
        // لینک HLS مرده است: همان لینک اولیه می‌ماند
        assertEquals(0, SatFailoverLogic.preferHlsStart(mixed, listOf(SatHealth.OK, SatHealth.DEAD, SatHealth.OK), 0))
        assertEquals(5, SatFailoverLogic.preferHlsStart(mixed, st, 5))
    }
}
