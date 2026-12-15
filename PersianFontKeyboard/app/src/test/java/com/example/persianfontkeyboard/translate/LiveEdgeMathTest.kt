package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class LiveEdgeMathTest {

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
        low/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
        mid/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
        https://cdn.example.com/hi/index.m3u8
    """.trimIndent()

    private fun m() = HlsParse.parse(master, "https://a.example.com/live/master.m3u8") as HlsDoc.Master

    @Test fun parsesMasterAndResolvesRelative() {
        val d = m()
        assertEquals(3, d.variants.size)
        assertEquals("https://a.example.com/live/low/index.m3u8", d.variants[0].uri)
        assertEquals("https://cdn.example.com/hi/index.m3u8", d.variants[2].uri)
        assertTrue(d.variants[0].hasVideo)
    }

    @Test fun picksByQuality() {
        val d = m()
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.LOWEST, 0, false, null)!!.contains("low"))
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.HIGHEST, 0, false, null)!!.contains("hi"))
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.MEDIUM, 0, false, null)!!.contains("mid"))
        // خودکار: ۳۰٪ از ۱۰ مگابیت = ۳ مگابیت → mid
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.AUTO, 10_000_000, false, null)!!.contains("mid"))
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.AUTO, 10_000_000, true, null)!!.contains("low"))
        assertTrue(HlsParse.pick(d, LiveEdgeQuality.AUTO, 0, false, null)!!.contains("low"))
    }

    @Test fun prefersSeparateAudioRendition() {
        val t = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Persian",LANGUAGE="fa",DEFAULT=YES,URI="a_fa.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",URI="a_en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aud"
            v.m3u8
        """.trimIndent()
        val d = HlsParse.parse(t, "https://x.test/m.m3u8") as HlsDoc.Master
        assertEquals("https://x.test/a_fa.m3u8", HlsParse.pick(d, LiveEdgeQuality.HIGHEST, 0, false, null))
        assertEquals("https://x.test/a_en.m3u8", HlsParse.pick(d, LiveEdgeQuality.HIGHEST, 0, false, "en"))
    }

    @Test fun parsesMediaAndStartIndex() {
        val t = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:100\n" +
            (1..8).joinToString("") { "#EXTINF:6.0,\nseg$it.ts\n" }
        val d = HlsParse.parse(t, "https://x.test/a.m3u8") as HlsDoc.Media
        assertEquals(8, d.durations.size)
        assertEquals(100L, d.mediaSequence)
        val (n, age) = HlsParse.startFromEnd(d, 20.0)
        assertEquals(4, n)
        assertEquals(24.0, age, 1e-9)
        assertEquals(8, HlsParse.startFromEnd(d, 500.0).first)
    }

    @Test fun delayTargetRespectsWindow() {
        assertEquals(45.0, LiveEdgeDelay.target(45, false, null, null), 1e-9)
        assertEquals(22.0, LiveEdgeDelay.target(45, true, null, 30.0), 1e-9) // پنجره ۳۰ − ۸
        assertEquals(20.0, LiveEdgeDelay.target(0, false, null, null), 1e-9)
        assertEquals(45.0, LiveEdgeDelay.target(0, true, null, null), 1e-9)
        assertEquals(90.0, LiveEdgeDelay.target(0, true, 100.0, null), 1e-9)
    }

    @Test fun clockMapsPlayerToReaderAxis() {
        val c = LiveEdgeClock(1_000_000L)
        // پلیر ۳۰ ثانیه عقب‌تر است؛ ۱۰۰ ثانیه از t0 گذشته → محتوای ثانیهٔ ۷۰
        assertEquals(70.0, c.position(1_100_000L, 30_000L), 1e-9)
        c.autoDriftSec = 2.0
        c.manualSec = -0.5
        assertEquals(71.5, c.position(1_100_000L, 30_000L), 1e-9)
    }

    /** صدای ساختگیِ شبه‌گفتار: انفجارهای تصادفی انرژی. */
    private fun env(n: Int, seed: Long): FloatArray {
        val r = Random(seed)
        val out = FloatArray(n)
        var level = 0f
        for (i in 0 until n) {
            if (r.nextInt(25) == 0) level = if (r.nextBoolean()) r.nextFloat() * 0.6f + 0.1f else 0.01f
            out[i] = level + r.nextFloat() * 0.02f
        }
        return out
    }

    @Test fun alignerFindsKnownDrift() {
        val frames = 4000
        val e = env(frames, 7)
        val drift = 4.3 // envPlayer(y) = envReader(y + drift)
        val shift = Math.round(drift / EnvelopeAligner.FRAME_SEC).toInt()
        val a = EnvelopeAligner()
        for (i in 0 until frames) a.addReader(i * EnvelopeAligner.FRAME_SEC, e[i])
        for (i in 0 until frames - shift - 1) a.addPlayer(i * EnvelopeAligner.FRAME_SEC, e[i + shift])
        val res = a.solve(-12.0, 12.0)
        assertNotNull(res)
        assertEquals(drift, res!!.driftSec, 0.06)
    }

    @Test fun alignerRejectsSilence() {
        val a = EnvelopeAligner()
        for (i in 0 until 2000) {
            a.addReader(i * EnvelopeAligner.FRAME_SEC, 0f)
            a.addPlayer(i * EnvelopeAligner.FRAME_SEC, 0f)
        }
        assertNull(a.solve(-10.0, 10.0))
    }
}
