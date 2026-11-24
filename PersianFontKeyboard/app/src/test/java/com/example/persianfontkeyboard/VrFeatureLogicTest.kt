package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrCeiling
import com.example.persianfontkeyboard.dictionary.vr.VrEnvMath
import com.example.persianfontkeyboard.dictionary.vr.VrEnvState
import com.example.persianfontkeyboard.dictionary.vr.VrGame
import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrParticles
import com.example.persianfontkeyboard.dictionary.vr.VrPick
import com.example.persianfontkeyboard.dictionary.vr.VrPicker
import com.example.persianfontkeyboard.dictionary.vr.VrTheme
import com.example.persianfontkeyboard.dictionary.vr.VrWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.sqrt

/** آزمون بازی، چرخهٔ شبانه‌روز، آب‌وهوا و بلورهای تالار VR. */
class VrFeatureLogicTest {

    @Test
    fun game_scoresAndFinishes() {
        val g = VrGame(listOf(0, 1, 2, 3, 4, 5), 3, Random(1))
        assertEquals(3, g.totalRounds)
        g.start(0L)
        val first = g.target
        val wrong = (0..5).first { it != first }
        assertFalse(g.answer(wrong, 1000L).correct)
        assertEquals(1, g.mistakes)
        assertFalse(g.answer(wrong, 1500L).correct)
        assertTrue(g.needsHint)
        val ok = g.answer(first, 2000L)
        assertTrue(ok.correct)
        assertTrue(ok.points >= 20)
        assertEquals(0, g.mistakes)
        var last = ok
        while (!last.finished) last = g.answer(g.target, 3000L)
        assertTrue(g.finished)
        assertEquals(-1, g.target)
        assertTrue(g.score > 0)
    }

    @Test
    fun game_neverRepeatsATarget() {
        val g = VrGame((0..11).toList(), 5, Random(7))
        g.start(0L)
        val seen = HashSet<Int>()
        while (!g.finished) { assertTrue(seen.add(g.target)); g.answer(g.target, 500L) }
        assertEquals(5, seen.size)
    }

    @Test
    fun dayNight_noonBrightMidnightDark() {
        assertTrue(VrEnvMath.dayK(0.5f) > 0.95f)
        assertTrue(VrEnvMath.dayK(0f) < 0.05f)
        assertTrue(VrEnvMath.duskK(0.25f) > 0.9f)
        val noon = VrEnvState(); val night = VrEnvState()
        VrEnvMath.compute(VrTheme.GARDEN, VrWeather.CLEAR, 0.5f, 1f, noon)
        VrEnvMath.compute(VrTheme.GARDEN, VrWeather.CLEAR, 0f, 1f, night)
        assertTrue(noon.ambient[0] > night.ambient[0])
        assertTrue(night.night > 0.9f && noon.night < 0.1f)
        assertTrue(noon.sky[2] > night.sky[2])
    }

    @Test
    fun weather_stormFlashesAndFogShortensView() {
        assertTrue(VrEnvMath.lightning(0.01f) > 0.8f)
        assertEquals(0f, VrEnvMath.lightning(5f), 1e-6f)
        val clear = VrEnvState(); val fog = VrEnvState(); val storm = VrEnvState()
        VrEnvMath.compute(VrTheme.NIGHT, VrWeather.CLEAR, 0.5f, 5f, clear)
        VrEnvMath.compute(VrTheme.NIGHT, VrWeather.FOG, 0.5f, 5f, fog)
        VrEnvMath.compute(VrTheme.NIGHT, VrWeather.STORM, 0.5f, 0.01f, storm)
        assertTrue(fog.fogDist < clear.fogDist)
        assertTrue(storm.flash > 0.8f && storm.ambient[0] > clear.ambient[0])
        var w = VrWeather.CLEAR
        repeat(VrWeather.values().size) { w = w.next() }
        assertEquals(VrWeather.CLEAR, w)
        assertTrue(VrTheme.values().any { it.ceiling == VrCeiling.SKY })
    }

    @Test
    fun weatherParticles_stayInsideTheHall() {
        val buf = FloatArray(VrParticles.MAX * VrParticles.FLOATS)
        for (w in listOf(VrWeather.RAIN, VrWeather.SNOW, VrWeather.WIND, VrWeather.SANDSTORM)) for (t in floatArrayOf(0f, 12.3f, 777f)) {
            VrEnvMath.weatherFill(w, 80, t, buf)
            for (i in 0 until 80) {
                val o = i * VrParticles.FLOATS
                assertTrue(buf[o] in -8.5f..8.5f)
                assertTrue(buf[o + 1] in -0.1f..VrHallLayout.HEIGHT + 0.1f)
                assertTrue(buf[o + 2] in -13.5f..13.5f)
                assertTrue(buf[o + 4] in 0f..1f)
            }
        }
    }

    @Test
    fun fourOrbs_haveDistinctCodesAndFreePedestals() {
        assertEquals(VrHallLayout.ORB_COUNT, VrHallLayout.orbs.size)
        for (i in 0 until VrHallLayout.ORB_COUNT) {
            val o = VrHallLayout.orbs[i]
            val ox = VrHallLayout.START_X; val oy = VrHallLayout.EYE_Y; val oz = VrHallLayout.START_Z
            var dx = o[0] - ox; var dy = o[1] - oy; var dz = o[2] - oz
            val len = sqrt(dx * dx + dy * dy + dz * dz)
            dx /= len; dy /= len; dz /= len
            val pk = VrPicker.pickWithOrb(ox, oy, oz, dx, dy, dz) { true }
            assertNotNull(pk)
            assertEquals(VrPick.KIND_ORB, pk!!.kind)
            assertEquals(VrPick.CODE_ORB + i, pk.code)
        }
        for (w in VrHallLayout.waypoints) {
            val r = VrHallLayout.resolve(w.x, w.z)
            assertEquals(w.x, r[0], 1e-3f)
            assertEquals(w.z, r[1], 1e-3f)
        }
    }
}
