package com.example.persianfontkeyboard.translate

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbienceDspTest {

    @Test fun bandEdgesAreValid() {
        val e = AmbienceBands.edgeBins
        assertEquals(0, e[0])
        assertEquals(256, e[AmbienceBands.BANDS])
        for (b in 0 until AmbienceBands.BANDS) assertTrue(e[b + 1] - e[b] >= 2)
    }

    @Test fun fftRoundTrip() {
        val f = Fft(512)
        val re = FloatArray(512) { sin(it * 0.3f) }
        val im = FloatArray(512)
        val orig = re.copyOf()
        f.transform(re, im, false)
        f.transform(re, im, true)
        for (i in 0 until 512) assertEquals(orig[i], re[i], 1e-4f)
    }

    @Test fun unityGainReconstructsWithLatency() {
        val rate = 48_000
        val ch = 2
        val frames = 20_000
        val inp = FloatArray(frames * ch)
        for (i in 0 until frames) {
            inp[2 * i] = (0.5 * sin(2 * PI * 440 * i / rate)).toFloat()
            inp[2 * i + 1] = (0.3 * sin(2 * PI * 1500 * i / rate)).toFloat()
        }
        val st = AmbienceStft(rate, ch)
        val out = ArrayList<Float>()
        val tmp = FloatArray((3000 + st.hop) * ch)
        var pos = 0
        while (pos < frames) {
            val n = minOf(frames - pos, 777)
            val chunk = inp.copyOfRange(pos * ch, (pos + n) * ch)
            val o = st.process(chunk, n, pos.toDouble() / rate, null, tmp)
            for (i in 0 until o * ch) out.add(tmp[i])
            pos += n
        }
        val lat = st.n - st.hop
        for (i in lat until out.size / ch) for (c in 0 until ch) {
            assertEquals(inp[(i - lat) * ch + c], out[i * ch + c], 1e-4f)
        }
    }

    @Test fun maskRemovesOnlySpeechBand() {
        val n = 16_000 * 3
        val x = FloatArray(n) { (0.3 * sin(2 * PI * 1000 * it / 16000) + 0.3 * sin(2 * PI * 3000 * it / 16000)).toFloat() }
        val s = FloatArray(n) { (0.3 * sin(2 * PI * 1000 * it / 16000)).toFloat() }
        val m = AmbienceMaskBuilder().compute(x, s, n, 0L, 0)
        assertNotNull(m)
        val fr = m!!.frames / 2
        val rec = m.data.copyOfRange(fr * AmbienceBands.REC, (fr + 1) * AmbienceBands.REC)
        assertEquals(1, rec[0].toInt())
        val b1k = (0 until AmbienceBands.BANDS).minByOrNull { abs(AmbienceBands.centersHz[it] - 1000f) }!!
        val b3k = (0 until AmbienceBands.BANDS).minByOrNull { abs(AmbienceBands.centersHz[it] - 3000f) }!!
        assertTrue((rec[1 + b1k].toInt() and 255) < 30)
        assertTrue((rec[1 + b3k].toInt() and 255) > 240)
    }

    @Test fun maskIsAppliedByStft() {
        val rate = 48_000
        val frames = 48_000
        val src = object : AmbienceGainSource {
            override fun bandGains(timeSec: Double, out: FloatArray): Boolean {
                for (b in out.indices) out[b] = if (AmbienceBands.centersHz[b] in 800f..1300f) 0f else 1f
                return true
            }
        }
        val st = AmbienceStft(rate, 1)
        val x = FloatArray(frames) { (0.4 * sin(2 * PI * 1000 * it / rate) + 0.4 * sin(2 * PI * 3000 * it / rate)).toFloat() }
        val y = FloatArray(frames + st.hop)
        st.process(x, frames, 0.0, src, y)
        fun mag(a: FloatArray, f: Double): Double {
            var sr = 0.0
            var si = 0.0
            for (i in 12_000 until 36_000) {
                sr += a[i] * cos(2 * PI * f * i / rate)
                si += a[i] * sin(2 * PI * f * i / rate)
            }
            return sqrt(sr * sr + si * si) * 2 / 24_000
        }
        assertTrue(mag(y, 1000.0) < 0.01)
        assertEquals(0.4, mag(y, 3000.0), 0.01)
    }

    @Test fun storePutGetAndCoverage() {
        val store = AmbienceMaskStore(null)
        val rec = AmbienceBands.REC
        val d = ByteArray(100 * rec)
        for (i in 0 until 100) {
            d[i * rec] = 1
            for (b in 1 until rec) d[i * rec + b] = 128.toByte()
        }
        store.put(500, 100, d)
        assertEquals(100, store.validFrames)
        val out = FloatArray(AmbienceBands.BANDS)
        assertTrue(store.bandGains(AmbienceMaskStore.frameCenterSec(520), out))
        assertEquals(0.5f, out[3], 0.01f)
        assertFalse(store.bandGains(1.0, out))
        assertTrue(store.coveredSeconds(AmbienceMaskStore.frameCenterSec(500), 10.0) > 1.5)
    }

    @Test fun storeReloadsFromFile() {
        val f = File.createTempFile("amb", ".dsm")
        try {
            val a = AmbienceMaskStore(f)
            val rec = AmbienceBands.REC
            val d = ByteArray(10 * rec)
            for (i in 0 until 10) d[i * rec] = 1
            a.put(40, 10, d)
            a.close()
            val b = AmbienceMaskStore(f)
            b.load()
            assertEquals(10, b.validFrames)
            assertTrue(b.isValid(45))
        } finally {
            f.delete()
        }
    }
}
