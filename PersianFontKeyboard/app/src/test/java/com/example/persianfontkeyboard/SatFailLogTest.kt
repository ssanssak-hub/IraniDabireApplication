package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SatFailLogTest {

    @Test
    fun keyIgnoresQueryFragmentAndCase() {
        assertEquals(
            SatFailLogCodec.keyOf("HTTPS://A.example/x/index.m3u8?token=1#a"),
            SatFailLogCodec.keyOf(" https://a.example/x/index.m3u8?token=2 ")
        )
    }

    @Test
    fun shortReasonCollapsesWhitespaceAndTruncates() {
        assertEquals("a b c", SatFailLogCodec.shortReason("a\n b\t c"))
        val s = SatFailLogCodec.shortReason("x".repeat(200), 20)
        assertEquals(20, s.length)
        assertTrue(s.endsWith("…"))
    }

    @Test
    fun putCountsRepeatsOfTheSameReasonOnly() {
        var m = SatFailLogCodec.put(emptyMap(), "k", "no audio", 1000L)
        assertEquals(1, m["k"]!!.count)
        m = SatFailLogCodec.put(m, "k", "no audio", 2000L)
        assertEquals(2, m["k"]!!.count)
        assertEquals(2000L, m["k"]!!.at)
        m = SatFailLogCodec.put(m, "k", "timeout", 3000L)
        assertEquals(1, m["k"]!!.count)
        assertEquals("timeout", m["k"]!!.reason)
    }

    @Test
    fun oldestEntriesAreDroppedBeyondTheLimit() {
        var m: Map<String, SatFail> = emptyMap()
        for (i in 0 until SatFailLogCodec.MAX_ENTRIES + 5) m = SatFailLogCodec.put(m, "k$i", "r", i.toLong())
        assertEquals(SatFailLogCodec.MAX_ENTRIES, m.size)
        assertFalse(m.containsKey("k0"))
        assertTrue(m.containsKey("k${SatFailLogCodec.MAX_ENTRIES + 4}"))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val m = SatFailLogCodec.put(emptyMap(), "https://a/b.m3u8", "از این کانال صدایی نرسید", 5L)
        val back = SatFailLogCodec.decode(SatFailLogCodec.encode(m))
        assertEquals(m, back)
    }

    @Test
    fun decodeToleratesGarbage() {
        assertTrue(SatFailLogCodec.decode(null).isEmpty())
        assertTrue(SatFailLogCodec.decode("not json").isEmpty())
        assertTrue(SatFailLogCodec.decode("{\"k\":{\"r\":\"\"}}").isEmpty())
        assertNull(SatFailLogCodec.decode("{\"k\":5}")["k"])
    }

    @Test
    fun freshnessWindow() {
        val f = SatFail("r", 1_000L, 1)
        assertTrue(SatFailLogCodec.isFresh(f, 1_000L + SatFailLogCodec.FRESH_MS))
        assertFalse(SatFailLogCodec.isFresh(f, 1_001L + SatFailLogCodec.FRESH_MS))
        assertFalse(SatFailLogCodec.isFresh(f, 500L))
    }
}
