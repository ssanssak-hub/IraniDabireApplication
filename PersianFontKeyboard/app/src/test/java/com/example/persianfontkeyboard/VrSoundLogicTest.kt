package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrAmbience
import com.example.persianfontkeyboard.dictionary.vr.VrEcho
import com.example.persianfontkeyboard.dictionary.vr.VrSpatial
import com.example.persianfontkeyboard.dictionary.vr.VrEnvMath
import com.example.persianfontkeyboard.dictionary.vr.VrEnvState
import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrSoundBank
import com.example.persianfontkeyboard.dictionary.vr.VrStepKind
import com.example.persianfontkeyboard.dictionary.vr.VrStepMath
import com.example.persianfontkeyboard.dictionary.vr.VrStepSounds
import com.example.persianfontkeyboard.dictionary.vr.VrStepTracker
import com.example.persianfontkeyboard.dictionary.vr.VrTheme
import com.example.persianfontkeyboard.dictionary.vr.VrWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** آزمون صدای قدم و محیط، هوای بادی/طوفان شن و تم تخت جمشید (منطق خالص). */
class VrSoundLogicTest {

    @Test
    fun stepTracker_oneStepPerStride() {
        val t = VrStepTracker()
        var steps = 0
        repeat(100) { steps += t.advance(0.05f, 0.8f) }   // ۵ متر
        assertTrue(steps in 5..7)
        assertEquals(0, t.advance(0f, 0.8f))
    }

    @Test
    fun carpet_isOnlyInTheMiddle() {
        assertTrue(VrStepMath.onCarpet(0f, 0f))
        assertTrue(!VrStepMath.onCarpet(5f, 0f))
    }

    @Test
    fun everyWeatherHasAStepMixAndAmbience() {
        for (w in VrWeather.values()) {
            val m = VrStepSounds.mix(w, false, 1f)
            assertNotNull(m.base)
            if (w == VrWeather.CLEAR) assertNull(m.layer) else assertNotNull(m.layer)
        }
        assertEquals(VrStepKind.SNOW, VrStepSounds.mix(VrWeather.SNOW, false, 1f).layer)
        assertEquals(VrStepKind.GRIT, VrStepSounds.mix(VrWeather.SANDSTORM, false, 1f).layer)
    }

    @Test
    fun soundBank_samplesAreAudibleAndBounded() {
        val bank = VrSoundBank(22050)
        for (k in VrStepKind.values()) for (v in 0..2) {
            val a = bank.step(k, v)
            assertTrue(a.size > 500)
            assertTrue(a.all { abs(it) <= 1f })
            assertTrue(a.any { abs(it) > 0.3f })
        }
        for (a in bank.thunder) assertTrue(a.size > 22050)
    }

    @Test
    fun ambience_isBoundedForAllWeathers() {
        for (w in VrWeather.values()) {
            val amb = VrAmbience(22050)
            amb.setWeather(w, 1f)
            val buf = FloatArray(512)
            var peak = 0f
            repeat(60) { amb.render(buf, 512, it * 0.02f); for (x in buf) peak = maxOf(peak, abs(x)) }
            assertTrue(peak <= 1f)
        }
    }

    @Test
    fun windAndSandstorm_blowAndShortenView() {
        for (t in floatArrayOf(0f, 3f, 20f)) assertTrue(VrEnvMath.gust(t) in 0f..1f)
        val clear = VrEnvState(); val sand = VrEnvState(); val wind = VrEnvState()
        VrEnvMath.compute(VrTheme.PERSEPOLIS, VrWeather.CLEAR, 0.5f, 3f, clear)
        VrEnvMath.compute(VrTheme.PERSEPOLIS, VrWeather.SANDSTORM, 0.5f, 3f, sand)
        VrEnvMath.compute(VrTheme.PERSEPOLIS, VrWeather.WIND, 0.5f, 3f, wind)
        assertTrue(sand.fogDist < clear.fogDist)
        assertTrue(wind.gust > 0f && clear.gust == 0f)
    }

    @Test
    fun persepolis_themeExistsAndStandsAreOptional() {
        assertEquals(VrTheme.PERSEPOLIS, VrTheme.fromKey("persepolis"))
        val withStands = VrHallLayout.resolve(2.9f, 8.6f, true)
        val without = VrHallLayout.resolve(2.9f, 8.6f, false)
        assertEquals(2.9f, without[0], 1e-4f)
        assertTrue(abs(withStands[0] - 2.9f) > 0.1f || abs(withStands[1] - 8.6f) > 0.1f)
    }

    @Test
    fun spatial_panAndTorches() {
        // رو به −z ایستاده‌ایم؛ منبعی در سمت راست (x مثبت) باید راست باشد
        assertTrue(VrSpatial.pan(0f, 0f, 0f, -1f, 5f, -5f) > 0.5f)
        assertTrue(VrSpatial.pan(0f, 0f, 0f, -1f, -5f, -5f) < -0.5f)
        assertTrue(VrSpatial.gain(1f) > VrSpatial.gain(20f))
        assertTrue(VrSpatial.nearestTorch(-7f, 0f)[2] < 1f)
    }

    @Test
    fun echo_repeatsAndDecays() {
        val e = VrEcho(22050); e.wet = 0.3f
        val bus = FloatArray(2 * 22050)
        bus[0] = 1f; bus[1] = 1f
        e.process(bus, 22050)
        assertTrue(bus.any { it.isNaN().not() && abs(it) > 0.05f && it != 1f })
        assertTrue(bus.all { abs(it) <= 1.01f })
    }
}
