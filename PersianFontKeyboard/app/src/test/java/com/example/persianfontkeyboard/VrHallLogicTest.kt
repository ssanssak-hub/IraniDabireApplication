package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrDwell
import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrLens
import com.example.persianfontkeyboard.dictionary.vr.VrPick
import com.example.persianfontkeyboard.dictionary.vr.VrPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/** آزمون منطق خالص تالار VR: چیدمان، نشانه‌گیری، برخورد، نگاه‌کن‌وصبرکن و عدسی (بدون اندروید). */
class VrHallLogicTest {

    @Test
    fun layout_hasTwelveTextSlotsPlusGrandAndExit() {
        assertEquals(VrHallLayout.SLOT_COUNT, VrHallLayout.slots.size)
        for ((i, s) in VrHallLayout.slots.withIndex()) assertEquals(i, s.index)
        assertEquals(8, VrHallLayout.lights.size)
    }

    @Test
    fun leftWallSlot_looksIntoTheHall() {
        val s = VrHallLayout.slots[0]
        assertEquals(1f, s.nx, 1e-6f)
        assertEquals(10.5f, s.cz, 1e-4f)
        val w = VrHallLayout.waypoints[0]
        assertEquals(-4.6f, w.x, 0.06f)
        assertEquals(-PI.toFloat() / 2f, w.facingYaw, 1e-4f)
    }

    @Test
    fun ray_hitsPlaqueInFrontOfViewer() {
        val s = VrHallLayout.slots[2]
        val t = VrPicker.hitSlot(s, -4.6f, 1.6f, s.cz, -1f, 0f, 0f)
        assertEquals(3.35f, t, 0.05f)
    }

    @Test
    fun ray_missesWhenLookingAwayOrAbovePlaque() {
        val s = VrHallLayout.slots[2]
        assertTrue(VrPicker.hitSlot(s, -4.6f, 1.6f, s.cz, 1f, 0f, 0f) < 0f)
        val d = 1f / sqrt(2f)
        assertTrue(VrPicker.hitSlot(s, -4.6f, 1.6f, s.cz, -d, d, 0f) < 0f)
    }

    @Test
    fun ray_hitsFloorMarkerButNotOutsideIt() {
        val w = VrHallLayout.Waypoint(0f, -5f, 0f, -1)
        val dy = -1.58f; val dz = -5f
        val len = sqrt(dy * dy + dz * dz)
        assertTrue(VrPicker.hitWaypoint(w, 0f, 1.6f, 0f, 0f, dy / len, dz / len) > 0f)
        assertTrue(VrPicker.hitWaypoint(w, 0f, 1.6f, 0f, 0.5f, dy / len, dz / len) < 0f)
        assertTrue(VrPicker.hitWaypoint(w, 0f, 1.6f, 0f, 0f, 0.2f, -1f) < 0f)
    }

    @Test
    fun pick_prefersNearestAndHonoursPresence() {
        val s = VrHallLayout.slots[2]
        val p = VrPicker.pick(-4.6f, 1.6f, s.cz, -1f, 0f, 0f) { true }
        assertNotNull(p)
        assertEquals(VrPick.KIND_SLOT, p!!.kind)
        assertEquals(2, p.id)
        assertEquals(2, p.code)
        assertNull(VrPicker.pick(-4.6f, 1.6f, s.cz, -1f, 0f, 0f) { false })
    }

    @Test
    fun dwell_firesOnceAfterDurationAndResetsOnTargetChange() {
        val d = VrDwell(1000L)
        assertFalse(d.update(3, 500))
        assertFalse(d.update(3, 500))
        assertEquals(0.5f, d.progress, 1e-4f)
        assertTrue(d.update(3, 500))
        assertFalse(d.update(3, 500))
        assertFalse(d.update(4, 500))
        assertEquals(0f, d.progress, 1e-4f)
        assertFalse(d.update(-1, 500))
        assertFalse(d.update(-1, 5000))
    }

    @Test
    fun moveDelta_followsYaw() {
        val a = VrHallLayout.moveDelta(0f, 0f, 1f, 2f)
        assertEquals(0f, a[0], 1e-4f)
        assertEquals(-2f, a[1], 1e-4f)
        val b = VrHallLayout.moveDelta((PI / 2).toFloat(), 0f, 1f, 2f)
        assertEquals(2f, b[0], 1e-4f)
        assertEquals(0f, b[1], 1e-4f)
        val c = VrHallLayout.moveDelta(0f, 1f, 0f, 1f)
        assertEquals(1f, c[0], 1e-4f)
    }

    @Test
    fun resolve_keepsViewerInsideAndOutOfColumns() {
        val far = VrHallLayout.resolve(100f, 100f)
        assertTrue(far[0] <= 7.3f + 1e-4f)
        assertTrue(far[1] <= 13.2f + 1e-4f)
        val col = VrHallLayout.columns[1]
        val r = VrHallLayout.resolve(col[0], col[1])
        val dx = r[0] - col[0]; val dz = r[1] - col[1]
        assertTrue(sqrt(dx * dx + dz * dz) >= VrHallLayout.COLUMN_RADIUS + VrHallLayout.BODY_RADIUS - 1e-3f)
    }

    @Test
    fun waypointsAndStart_areWalkable() {
        for (w in VrHallLayout.waypoints) {
            val r = VrHallLayout.resolve(w.x, w.z)
            assertEquals(w.x, r[0], 1e-3f)
            assertEquals(w.z, r[1], 1e-3f)
        }
        val s = VrHallLayout.resolve(VrHallLayout.START_X, VrHallLayout.START_Z)
        assertEquals(VrHallLayout.START_Z, s[1], 1e-3f)
    }

    @Test
    fun lens_scaleGrowsTowardEdgesAndFovWidens() {
        assertEquals(1f, VrLens.scale(0.5f, 0f), 1e-6f)
        assertTrue(VrLens.scale(1f, 0.6f) > VrLens.scale(0.25f, 0.6f))
        assertTrue(VrLens.fovFor(1f, true) > VrLens.fovFor(0f, true))
        assertEquals(70f, VrLens.fovFor(1f, false), 1e-6f)
    }
}
