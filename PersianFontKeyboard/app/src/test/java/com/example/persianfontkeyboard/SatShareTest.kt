package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatShareTest {
    private fun sample(n: Int) = (1..n).map {
        SatShare.Entry("کانال $it", "https://example.com/live/$it/index.m3u8", "https://logo.test/$it.png", "News", if (it % 2 == 0) "https://ref.test/" else "", "")
    }

    @Test fun roundTripSingleAndMultiChunk() {
        for (n in listOf(3, 400)) {
            val src = sample(n)
            val chunks = SatShare.encode(src, "abc")
            if (n > 100) assertTrue(chunks.size > 1)
            val a = SatShare.Assembler()
            chunks.shuffled().forEach { assertTrue(a.add(it)) }
            assertTrue(a.complete)
            val out = a.entries()
            assertEquals(n, out.size)
            assertEquals(src[1].name, out[1].name)
            assertEquals(src[1].referer, out[1].referer)
        }
    }

    @Test fun rejectsGarbageAndIncomplete() {
        val a = SatShare.Assembler()
        assertFalse(a.add("hello"))
        assertFalse(a.add("SATL1|x|9|2|zz"))
        val c = SatShare.encode(sample(400), "q")
        a.add(c[0])
        assertFalse(a.complete)
    }

    @Test fun m3uRoundTripsThroughParser() {
        val parsed = SatM3u.parse(SatShare.toM3u(sample(4)))
        assertEquals(4, parsed.channels.size)
        assertEquals("https://ref.test/", parsed.channels[1].headers["Referer"])
    }
}
