package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrParticleKind
import com.example.persianfontkeyboard.dictionary.vr.VrParticles
import com.example.persianfontkeyboard.dictionary.vr.VrPick
import com.example.persianfontkeyboard.dictionary.vr.VrPicker
import com.example.persianfontkeyboard.dictionary.vr.VrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** آزمون تم‌ها، بلور تم، نگاه به کف و ذره‌های شناور تالار VR (منطق خالص، بدون اندروید). */
class VrThemeLogicTest {

    @Test
    fun themes_haveUniqueKeysAndCycle() {
        val all = VrTheme.values()
        assertTrue(all.size >= 5)
        assertEquals(all.size, all.map { it.key }.toSet().size)
        var t = VrTheme.CLASSIC
        repeat(all.size) { t = t.next() }
        assertEquals(VrTheme.CLASSIC, t)
        assertEquals(VrTheme.CLASSIC, VrTheme.fromKey(null))
        assertEquals(VrTheme.CLASSIC, VrTheme.fromKey("nope"))
        for (x in all) assertEquals(x, VrTheme.fromKey(x.key))
    }

    @Test
    fun orb_isPickedFromTheStartAndHasItsOwnCode() {
        val ox = VrHallLayout.START_X
        val oy = VrHallLayout.EYE_Y
        val oz = VrHallLayout.START_Z
        var dx = VrHallLayout.ORB_X - ox
        var dy = VrHallLayout.ORB_Y - oy
        var dz = VrHallLayout.ORB_Z - oz
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        dx /= len; dy /= len; dz /= len
        val pk = VrPicker.pickWithOrb(ox, oy, oz, dx, dy, dz) { true }
        assertNotNull(pk)
        assertEquals(VrPick.KIND_ORB, pk!!.kind)
        assertEquals(VrPick.CODE_ORB, pk.code)
        assertTrue(pk.t > 1f && pk.t < len)
        // رو به جهت مخالف: بلور انتخاب نمی‌شود
        assertTrue(VrPicker.hitOrb(ox, oy, oz, -dx, dy, -dz) < 0f)
    }

    @Test
    fun floorPoint_needsALookDownAndAReasonableDistance() {
        val oy = VrHallLayout.EYE_Y
        // ۳۰ درجه به پایین، رو به −z: حدود ۲٫۸ متر جلوتر
        val a = Math.toRadians(30.0).toFloat()
        val p = VrPicker.floorPoint(0f, oy, 5f, 0f, -sin(a), -cos(a))
        assertNotNull(p)
        assertEquals(0f, p!![0], 1e-3f)
        assertEquals(5f - oy / kotlin.math.tan(a), p[1], 0.02f)
        // نگاه افقی: کف دیده نمی‌شود
        assertNull(VrPicker.floorPoint(0f, oy, 5f, 0f, 0f, -1f))
        // نگاه تقریباً عمودی (زیر پا): خیلی نزدیک
        assertNull(VrPicker.floorPoint(0f, oy, 5f, 0f, -0.999f, -0.04f))
        // نقطه‌ای که بیرون تالار می‌افتد
        assertNull(VrPicker.floorPoint(0f, oy, -12.5f, 0f, -sin(a), -cos(a)))
    }

    @Test
    fun pedestals_blockWalkingButStartAndWaypointsStayFree() {
        for (p in VrHallLayout.pedestals) {
            val r = VrHallLayout.resolve(p[0], p[1])
            val d = sqrt((r[0] - p[0]) * (r[0] - p[0]) + (r[1] - p[1]) * (r[1] - p[1]))
            assertTrue(d >= 0.7f)
        }
        val s = VrHallLayout.resolve(VrHallLayout.START_X, VrHallLayout.START_Z)
        assertEquals(VrHallLayout.START_X, s[0], 1e-4f)
        assertEquals(VrHallLayout.START_Z, s[1], 1e-4f)
    }

    @Test
    fun particles_stayInsideTheHallAndAreVisibleValues() {
        val buf = FloatArray(VrParticles.MAX * VrParticles.FLOATS)
        for (kind in VrParticleKind.values()) {
            for (t in floatArrayOf(0f, 3.7f, 41.2f, 999.9f)) {
                VrParticles.fill(kind, VrParticles.MAX, t, buf)
                for (i in 0 until VrParticles.MAX) {
                    val o = i * VrParticles.FLOATS
                    assertTrue(buf[o] in -9f..9f)
                    assertTrue(buf[o + 1] in -0.1f..VrHallLayout.HEIGHT + 0.1f)
                    assertTrue(buf[o + 2] in -14.5f..14.5f)
                    assertTrue(buf[o + 3] > 0f && buf[o + 3] < 0.6f)
                    assertTrue(buf[o + 4] in 0f..1f)
                }
            }
        }
    }
}
