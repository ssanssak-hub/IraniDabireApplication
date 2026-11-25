package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrAmbienceMix
import com.example.persianfontkeyboard.dictionary.vr.VrBreath
import com.example.persianfontkeyboard.dictionary.vr.VrEnvMath
import com.example.persianfontkeyboard.dictionary.vr.VrEnvState
import com.example.persianfontkeyboard.dictionary.vr.VrMapLayout
import com.example.persianfontkeyboard.dictionary.vr.VrSoundBank
import com.example.persianfontkeyboard.dictionary.vr.VrStepKind
import com.example.persianfontkeyboard.dictionary.vr.VrTheme
import com.example.persianfontkeyboard.dictionary.vr.VrWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class VrWeatherSoundTest {
    private fun rms(a: FloatArray, from: Int, to: Int): Float {
        var s = 0.0
        val e = minOf(to, a.size)
        for (i in from until e) s += a[i] * a[i]
        return sqrt(s / maxOf(1, e - from)).toFloat()
    }

    @Test
    fun footstep_hasHeelThenToe_andIsBounded() {
        val bank = VrSoundBank(22050)
        for (kind in listOf(VrStepKind.STONE, VrStepKind.CARPET)) for (v in 0..4) {
            val a = bank.step(kind, v)
            assertTrue(a.all { abs(it) <= 1f })
            val heel = rms(a, 0, 1500)                 // ~۰ تا ۷۰ میلی‌ثانیه: پاشنه
            val toe = rms(a, 2200, 3400)               // ~۱۰۰ تا ۱۵۵ میلی‌ثانیه: پنجه
            val tail = rms(a, a.size - 400, a.size)    // انتها خاموش
            assertTrue("heel", heel > 0.05f)
            assertTrue("toe", toe > 0.02f)
            assertTrue("tail", tail < heel * 0.2f)
        }
    }

    @Test
    fun breath_isQuietWhenStanding_andLouderWhenWalking_thenSettles() {
        val rate = 22050
        val b = VrBreath(rate)
        val buf = FloatArray(512)
        fun run(seconds: Float, moving: Boolean): Float {
            var peakRms = 0f
            repeat((seconds * rate / 512).toInt()) {
                b.render(buf, 512, moving)
                assertTrue(buf.all { abs(it) <= 1f })
                peakRms = maxOf(peakRms, rms(buf, 0, 512))
            }
            return peakRms
        }
        val idle = run(10f, false)
        assertTrue(b.effortNow < 0.05f)
        val walking = run(10f, true)
        assertTrue(b.effortNow > 0.95f)
        assertTrue("walking louder", walking > idle * 1.8f)
        run(9f, false)
        assertTrue("settles", b.effortNow < 0.05f)
    }

    @Test
    fun lightning_isRandom_boundedAndStrikesHaveStrength() {
        var flashes = 0
        val starts = ArrayList<Float>()
        var prev = 0f
        var t = 0f
        while (t < 240f) {
            val f = VrEnvMath.strikeFlash(t, 1.3f)
            assertTrue(f in 0f..1f)
            if (f > 0.6f && prev <= 0.6f) { flashes++; starts.add(t) }
            prev = f
            t += 0.02f
        }
        assertTrue("some strikes", flashes >= 8)
        val gaps = starts.zipWithNext { a, b -> ((b - a) * 10).toInt() }.toSet()
        assertTrue("irregular gaps", gaps.size >= 5)
        for (k in 0..50) assertTrue(VrEnvMath.strikeStrength(k) in 0.35f..1f)
    }

    @Test
    fun thunderWeather_exists_flashesAndKeepsStrength() {
        assertEquals(VrWeather.THUNDER, VrWeather.fromKey("thunder"))
        var best = 0f
        var seed = -1
        val st = VrEnvState()
        var t = 0f
        while (t < 120f) {
            VrEnvMath.compute(VrTheme.GARDEN, VrWeather.THUNDER, 0.5f, t, st)
            if (st.flash > best) { best = st.flash; seed = st.strikeSeed }
            t += 0.02f
        }
        assertTrue(best > 0.6f)
        assertTrue(seed >= 0)
    }

    @Test
    fun thunderBank_variesWithDistance() {
        val bank = VrSoundBank(22050)
        for (a in bank.thunder) assertTrue(a.size > 22050 && a.all { abs(it) <= 1f })
        val near = bank.thunderFor(1f, 0)
        val far = bank.thunderFor(0.3f, 0)
        assertNotSame(near, far)
        assertTrue(far.size > near.size)
        // نزدیک: ترق تیز در ابتدا؛ دور: ابتدا گرفته
        assertTrue(rms(near, 0, 1500) > rms(far, 0, 1500))
    }

    @Test
    fun birdsByDay_cricketsByNight_onlyUnderOpenSky() {
        val day = VrAmbienceMix.forWeather(VrWeather.CLEAR, 1f, 0f)
        val night = VrAmbienceMix.forWeather(VrWeather.CLEAR, 1f, 1f)
        val covered = VrAmbienceMix.forWeather(VrWeather.CLEAR, 0.45f, 0f)
        assertTrue(day.birds > 0.3f && day.crickets == 0f)
        assertTrue(night.crickets > 0.3f && night.birds == 0f)
        assertTrue(covered.birds < day.birds)
        val storm = VrAmbienceMix.forWeather(VrWeather.THUNDER, 1f, 0f)
        assertTrue(storm.rain > 0.5f && storm.birds == 0f)
    }

    @Test
    fun mapLayout_roundTripAndClamp() {
        assertTrue(!VrMapLayout.isSet(VrMapLayout.NO_POS))
        val px = VrMapLayout.toPx(0.25f, 1000, 200)
        assertEquals(200, px)
        assertEquals(0.25f, VrMapLayout.toFraction(px.toFloat(), 1000, 200), 1e-4f)
        assertEquals(0f, VrMapLayout.toFraction(-50f, 1000, 200), 0f)
        assertEquals(1f, VrMapLayout.toFraction(5000f, 1000, 200), 0f)
        assertEquals(0, VrMapLayout.toPx(0.7f, 100, 200))
        assertEquals(1f, VrMapLayout.scaleFor(0), 0f)
        assertEquals(0, VrMapLayout.nextSize(2))
    }
}
