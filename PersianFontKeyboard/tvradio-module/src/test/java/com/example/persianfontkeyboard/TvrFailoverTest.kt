package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TvrFailoverTest {

    private val urls = listOf("https://a/1.m3u8?t=1", "https://a/2.m3u8", "https://a/3.m3u8", "https://a/4.m3u8")
    private fun k(u: String) = StreamFailLogCodec.keyOf(u)

    @Test
    fun skipsCurrentLinkEvenWithDifferentToken() {
        val i = TvrFailoverLogic.pickNext(urls, "https://a/1.m3u8?t=999", emptySet(), listOf(0, 0, 0, 0), emptySet())
        assertEquals(1, i)
    }

    @Test
    fun healthyLinksComeBeforeUnknown() {
        val i = TvrFailoverLogic.pickNext(urls, urls[0], emptySet(), listOf(0, 0, TvrHealth.OK, 0), emptySet())
        assertEquals(2, i)
    }

    @Test
    fun deadTriedAndFailedLinksAreSkipped() {
        val i = TvrFailoverLogic.pickNext(
            urls, urls[0], setOf(k(urls[1])), listOf(0, 0, TvrHealth.DEAD, 0), emptySet()
        )
        assertEquals(3, i)
        val j = TvrFailoverLogic.pickNext(
            urls, urls[0], setOf(k(urls[1])), listOf(0, 0, 0, 0), setOf(k(urls[2]))
        )
        assertEquals(3, j)
    }

    @Test
    fun returnsMinusOneWhenNothingIsLeft() {
        val tried = urls.map { k(it) }.toSet()
        assertEquals(-1, TvrFailoverLogic.pickNext(urls, urls[0], tried, emptyList(), emptySet()))
        assertEquals(-1, TvrFailoverLogic.pickNext(emptyList(), "x", emptySet(), emptyList(), emptySet()))
    }

    @Test
    fun missingStatusesCountAsUnknown() {
        assertEquals(1, TvrFailoverLogic.pickNext(urls, urls[0], emptySet(), emptyList(), emptySet()))
    }
}
