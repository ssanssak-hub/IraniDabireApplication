package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrSampleBreath
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VrSampleBreathTest {
    private val rate = 22050

    private fun tone(sec: Float, amp: Float, hz: Float = 200f) =
        FloatArray((sec * rate).toInt()) { (amp * sin(2.0 * Math.PI * hz * it / rate)).toFloat() }

    private fun energy(b: VrSampleBreath, seconds: Float, moving: Boolean): Float {
        val blocks = (seconds * rate / 512).toInt()
        val out = FloatArray(512)
        var e = 0f
        repeat(blocks) { b.render(out, 512, moving); for (v in out) e += abs(v) }
        return e / (blocks * 512)
    }

    @Test fun normalized_scalesToPeak() {
        val n = VrSampleBreath.normalized(floatArrayOf(0.01f, -0.02f, 0.005f), 0.8f)
        assertEquals(0.8f, n.maxOf { abs(it) }, 1e-5f)
    }

    @Test fun prepareLoop_isShorterAndSeamless() {
        val a = tone(3f, 0.1f)
        val l = VrSampleBreath.prepareLoop(a, rate, 0.5f, 0.8f)
        assertEquals(a.size - (0.5f * rate).toInt(), l.size)
        assertEquals(l[l.size - 1], l[0], 0.2f)
    }

    @Test fun standing_isCalm_walking_startsPanting_thenSettles() {
        val b = VrSampleBreath(rate, tone(4f, 0.02f), tone(6f, 0.9f, 300f))
        val calm = energy(b, 2f, false)
        assertFalse(b.panting)
        energy(b, 3f, true)
        assertTrue(b.panting)
        assertTrue(b.effortNow > 0.35f)
        val loud = energy(b, 1f, true)
        assertTrue(loud > calm)
        energy(b, 10f, false)
        assertFalse(b.panting)
        assertEquals(0f, b.effortNow, 1e-3f)
    }
}
