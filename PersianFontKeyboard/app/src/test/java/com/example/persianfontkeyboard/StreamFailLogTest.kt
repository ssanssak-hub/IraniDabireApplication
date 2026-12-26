package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFailLogTest {

    @Test
    fun keyIgnoresQueryFragmentAndCase() {
        assertEquals(
            StreamFailLogCodec.keyOf("HTTPS://A.example/x/index.m3u8?token=1#a"),
            StreamFailLogCodec.keyOf(" https://a.example/x/index.m3u8?token=2 ")
        )
    }

    @Test
    fun shortReasonCollapsesWhitespaceAndTruncates() {
        assertEquals("a b c", StreamFailLogCodec.shortReason("a\n b\t c"))
        val s = StreamFailLogCodec.shortReason("x".repeat(200), 20)
        assertEquals(20, s.length)
        assertTrue(s.endsWith("…"))
    }

    @Test
    fun putCountsRepeatsOfTheSameReasonOnly() {
        var m = StreamFailLogCodec.put(emptyMap(), "k", "no audio", 1000L)
        assertEquals(1, m["k"]!!.count)
        m = StreamFailLogCodec.put(m, "k", "no audio", 2000L)
        assertEquals(2, m["k"]!!.count)
        assertEquals(2000L, m["k"]!!.at)
        m = StreamFailLogCodec.put(m, "k", "timeout", 3000L)
        assertEquals(1, m["k"]!!.count)
        assertEquals("timeout", m["k"]!!.reason)
    }

    @Test
    fun oldestEntriesAreDroppedBeyondTheLimit() {
        var m: Map<String, StreamFail> = emptyMap()
        for (i in 0 until StreamFailLogCodec.MAX_ENTRIES + 5) m = StreamFailLogCodec.put(m, "k$i", "r", i.toLong())
        assertEquals(StreamFailLogCodec.MAX_ENTRIES, m.size)
        assertFalse(m.containsKey("k0"))
        assertTrue(m.containsKey("k${StreamFailLogCodec.MAX_ENTRIES + 4}"))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val m = StreamFailLogCodec.put(emptyMap(), "https://a/b.m3u8", "از این کانال صدایی نرسید", 5L)
        val back = StreamFailLogCodec.decode(StreamFailLogCodec.encode(m))
        assertEquals(m, back)
    }

    @Test
    fun decodeToleratesGarbage() {
        assertTrue(StreamFailLogCodec.decode(null).isEmpty())
        assertTrue(StreamFailLogCodec.decode("not json").isEmpty())
        assertTrue(StreamFailLogCodec.decode("{\"k\":{\"r\":\"\"}}").isEmpty())
        assertNull(StreamFailLogCodec.decode("{\"k\":5}")["k"])
    }

    @Test
    fun freshnessWindow() {
        val f = StreamFail("r", 1_000L, 1)
        assertTrue(StreamFailLogCodec.isFresh(f, 1_000L + StreamFailLogCodec.FRESH_MS))
        assertFalse(StreamFailLogCodec.isFresh(f, 1_001L + StreamFailLogCodec.FRESH_MS))
        assertFalse(StreamFailLogCodec.isFresh(f, 500L))
    }
}
