package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrStepMath
import com.example.persianfontkeyboard.dictionary.vr.VrStepSamples
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VrStepSamplesTest {
    private fun file(rate: Int, clips: List<ShortArray>): ByteArray {
        val size = 12 + clips.sumOf { 4 + it.size * 2 }
        val bb = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("VST1".toByteArray()); bb.putInt(rate); bb.putInt(clips.size)
        for (c in clips) { bb.putInt(c.size); for (s in c) bb.putShort(s) }
        return bb.array()
    }

    @Test fun slowIsWalking_mediumAndFastAreRunning() {
        assertFalse(VrStepMath.isRunning(0.9f, false))
        assertFalse(VrStepMath.isRunning(1.2f, false))
        assertTrue(VrStepMath.isRunning(1.7f, false))   // سرعت پیش‌فرض = دویدن
        assertTrue(VrStepMath.isRunning(3.5f, false))
    }

    @Test fun hysteresis_avoidsFlickerNearBoundary() {
        assertFalse(VrStepMath.isRunning(1.35f, false))
        assertTrue(VrStepMath.isRunning(1.35f, true))
        assertFalse(VrStepMath.isRunning(1.15f, true))
    }

    @Test fun runningStrideGrowsWithSpeed_walkingStrideFixed() {
        assertEquals(0.8f, VrStepMath.stride(0.8f, 1.0f, false), 1e-6f)
        assertEquals(0.8f, VrStepMath.stride(0.8f, 1.7f, true), 1e-6f)
        assertTrue(VrStepMath.stride(0.8f, 4.0f, true) > 1.2f)
    }

    @Test fun parse_readsClips_andRejectsWrongRateOrGarbage() {
        val data = file(22050, listOf(shortArrayOf(0, 16384, -16384), shortArrayOf(32767)))
        val p = VrStepSamples.parse(ByteArrayInputStream(data), 22050)
        assertNotNull(p)
        assertEquals(2, p!!.size)
        assertEquals(0.5f, p[0][1], 1e-4f)
        assertNull(VrStepSamples.parse(ByteArrayInputStream(data), 44100))
        assertNull(VrStepSamples.parse(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 22050))
    }

    @Test fun pick_neverRepeatsSameClipTwice_andCarpetIsQuieter() {
        val walk = Array(3) { k -> FloatArray(200) { if (it == 0) 0.5f + k * 0.1f else 0.3f } }
        val run = Array(4) { FloatArray(100) { 0.4f } }
        val s = VrStepSamples(walk, run)
        val rnd = Random(1)
        var prev: FloatArray? = null
        repeat(50) {
            val c = s.pick(false, false, rnd)
            if (prev != null) assertNotSame(prev, c)
            prev = c
        }
        val stone = VrStepSamples(walk, run).pick(true, false, Random(2)).maxOf { Math.abs(it) }
        val carpet = VrStepSamples(walk, run).pick(true, true, Random(2)).maxOf { Math.abs(it) }
        assertTrue(carpet < stone)
    }
}
