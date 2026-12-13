package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AudioFx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

class CastDspTest {

    /** صدای مصنوعی با هارمونیک‌های ۱/k در گام مشخص (۸ کیلوهرتز). */
    private fun voice(f0: Double, seconds: Double): ShortArray {
        val n = (8000 * seconds).toInt()
        return ShortArray(n) { i ->
            var v = 0.0
            for (k in 1..12) { if (f0 * k >= 3800) break; v += sin(2 * PI * f0 * k * i / 8000.0) / k.toDouble().pow(1.0) }
            (v * 3000).toInt().coerceIn(-32000, 32000).toShort()
        }
    }

    @Test fun pitchAndGender() {
        val m = CastDsp.analyze(voice(115.0, 1.5))
        val f = CastDsp.analyze(voice(215.0, 1.5))
        assertTrue(m.usable); assertTrue(f.usable)
        assertEquals(115f, m.f0, 6f)
        assertEquals(215f, f.f0, 10f)
        assertEquals(CastGender.MALE, CastDsp.classify(m.f0, m.centroid).gender)
        assertEquals(CastGender.FEMALE, CastDsp.classify(f.f0, f.centroid).gender)
    }

    @Test fun silenceIsNotAVoice() {
        assertTrue(!CastDsp.analyze(ShortArray(8000)).usable)
    }

    @Test fun clusteringSeparatesSpeakers() {
        val r = CastRoster()
        val a = r.assign(CastDsp.analyze(voice(115.0, 1.0)), 0f, 1f)
        r.assign(CastDsp.analyze(voice(118.0, 1.0)), 2f, 3f)
        val b = r.assign(CastDsp.analyze(voice(210.0, 1.0)), 4f, 5f)
        assertNotNull(a); assertNotNull(b)
        assertEquals(2, r.snapshot().size)
        assertEquals(CastGender.MALE, r.memberAt(0.1, 0.9)!!.gender)
        assertEquals(CastGender.FEMALE, r.memberAt(4.1, 4.9)!!.gender)
        assertEquals(a!!.id, r.memberAt(2.1, 2.9)!!.id)
    }

    @Test fun speechSegmentsFindBursts() {
        val db = FloatArray(500) { if (it in 100..199 || it in 300..420) 60f else 10f }
        val s = CastDsp.speechSegments(db)
        assertEquals(2, s.size)
        assertEquals(2.0f, s[0].start, 0.05f)
    }

    @Test fun fxMatcherPicksClosestEffect() {
        val pool = listOf(
            AudioFx("man", "man", "c", 0.85f, 1f, 0, 0, 0, null, "anull"),
            AudioFx("woman", "woman", "c", 1.18f, 1f, 0, 0, 0, null, "anull"),
            AudioFx("kid", "kid", "c", 1.35f, 1f, 0, 0, 0, null, "anull"),
            AudioFx("giant", "giant", "c", 0.66f, 1f, 0, 0, 0, null, "anull"),
            AudioFx("pitchup2", "p", "c", 1.1225f, 1f, 0, 0, 0, null, "anull"),
            AudioFx("pitchdown2", "p", "c", 0.8909f, 1f, 0, 0, 0, null, "anull")
        )
        fun p(f0: Float, c: Float) = VoiceProfile(f0, c, 0.3f, 99, 5f)
        assertEquals("woman", CastFxMatcher.pick(p(210f, 1900f), p(120f, 1500f), pool).fxId)
        assertEquals("man", CastFxMatcher.pick(p(115f, 1500f), p(205f, 1900f), pool).fxId)
        assertEquals("none", CastFxMatcher.pick(p(200f, 1850f), p(205f, 1900f), pool).fxId)
    }

    @Test fun syncMath() {
        val s = DubSyncMath.slots(doubleArrayOf(0.0, 5.0), doubleArrayOf(2.0, 7.0))
        assertEquals(3.2, s[0].length, 0.001)
        assertEquals(3.02, s[1].length, 0.001)
        assertEquals(1.0, DubSyncMath.fit(2.0, 2.0, false).tempo, 0.0)
        assertEquals(1.2, DubSyncMath.fit(2.4, 2.0, false).tempo, 0.0001)
        assertTrue(DubSyncMath.fit(3.0, 2.0, false).nativeMul > 1.3)
        val last = DubSyncMath.fit(3.0, 2.0, true)
        assertEquals(1.35, last.tempo, 0.0001)
        assertTrue(last.overflow)
        val l = DubSyncMath.layout(doubleArrayOf(0.0, 1.0), doubleArrayOf(1.5, 1.0))
        assertEquals(0.0, l.drift[0], 0.0)
        assertEquals(0.54, l.drift[1], 0.0001)
    }
}
