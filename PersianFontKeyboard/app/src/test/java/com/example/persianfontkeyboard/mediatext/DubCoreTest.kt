package com.example.persianfontkeyboard.mediatext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DubCoreTest {
    @Test fun factorsByMode() {
        assertEquals(0f, DubMath.originalFactor(DubMode.DUB_ONLY, 80), 0f)
        assertEquals(0.8f, DubMath.originalFactor(DubMode.BOTH, 80), 0.001f)
        assertEquals(0f, DubMath.dubVolume(DubMode.ORIGINAL_ONLY, 100), 0f)
        assertEquals(1f, DubMath.dubVolume(DubMode.BOTH, 200), 0f)
        assertEquals(0, DubMath.boostMillibel(100))
        assertTrue(DubMath.boostMillibel(200) in 590..610)
    }

    @Test fun syncMath() {
        assertEquals(8500L, DubMath.dubPosition(10_000, 1500))
        assertEquals(0L, DubMath.dubPosition(500, 1500))
        assertTrue(DubMath.needsResync(10_000, 9_000, 0))
        assertTrue(!DubMath.needsResync(10_000, 9_900, 0))
    }

    @Test fun placeNoOverlapAndTempo() {
        val p = DubMath.place(doubleArrayOf(0.0, 2.0, 4.0), doubleArrayOf(3.0, 1.0, 1.0))
        assertEquals(1.5, p[0].tempo, 0.001)       // ۳ ثانیه در بازهٔ ۲ ثانیه → ۱٫۵×
        assertTrue(p[1].start >= 2.0 && p[1].start >= p[0].start + 3.0 / p[0].tempo)
        assertEquals(1.0, p[2].tempo, 0.0)
    }

    @Test fun settingsJson() {
        val s = DubSettings("content://x", "d.mp3", DubMode.BOTH, 40, 150, -700)
        val b = DubSettings.fromJson(s.toJson())
        assertEquals(DubMode.BOTH, b.mode); assertEquals(150, b.dubPercent); assertEquals(-700L, b.offsetMs)
        assertEquals(DubMode.DUB_ONLY, DubSettings.fromJson("bad").mode)
    }

    @Test fun mergeCommand() {
        val replace = DubCommand.merge("/v.mp4", "/d.mp3", "/o.mp4", false, true, 100, 100, 0, true)
        assertTrue(replace.contains("-shortest") && replace.contains("apad") && replace.contains("-c:v copy") && replace.contains("faststart"))
        assertTrue(!replace.contains("amix"))
        val mix = DubCommand.merge("/v.mkv", "/d.mp3", "/o.mkv", true, true, 30, 120, 500, false)
        assertTrue(mix.contains("amix=inputs=2") && mix.contains("volume=0.300") && mix.contains("volume=1.200") && mix.contains("adelay=500"))
        assertTrue(!mix.contains("faststart"))
        val noAudio = DubCommand.merge("/v.mp4", "/d.mp3", "/o.mp4", true, false, 100, 100, 0, true)
        assertTrue(!noAudio.contains("amix"))
        assertTrue(DubCommand.offsetFilter(-1500).startsWith("atrim=start=1.500"))
        assertEquals("mp4", DubCommand.outputExt("a.MP4")); assertEquals("mkv", DubCommand.outputExt("a.webm"))
    }
}
