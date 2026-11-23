package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrCard
import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** آزمون هندسهٔ کارت ترجمه: دکمه‌های بلندگو و دست‌خط باید دقیقاً همان‌جایی پیدا شوند که کشیده می‌شوند. */
class VrCardLogicTest {

    /** نقطهٔ دنیایی یک پیکسل از بافت کارت (همان ماتریس مدل رندرر). */
    private fun world(s: VrHallLayout.Slot, texX: Float, texY: Float): FloatArray {
        val c = VrCard.center(s)
        val a = (texX / VrCard.TEX_W - 0.5f) * VrCard.WORLD_W
        val b = (0.5f - texY / VrCard.TEX_H) * VrCard.WORLD_H
        val sinT = sin(VrCard.TILT); val cosT = cos(VrCard.TILT)
        return floatArrayOf(
            c[0] + s.rx * a + (-s.nx * sinT) * b,
            c[1] + cosT * b,
            c[2] + s.rz * a + (-s.nz * sinT) * b
        )
    }

    private fun pickFromWaypoint(slotIndex: Int, texX: Float, texY: Float): VrPick? {
        val s = VrHallLayout.slots[slotIndex]
        val w = VrHallLayout.waypoints[slotIndex]
        val p = world(s, texX, texY)
        val ox = w.x; val oy = VrHallLayout.EYE_Y; val oz = w.z
        var dx = p[0] - ox; var dy = p[1] - oy; var dz = p[2] - oz
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        dx /= len; dy /= len; dz /= len
        return VrCard.hitButton(s, ox, oy, oz, dx, dy, dz)
    }

    @Test
    fun speakerButton_isFoundOnEveryTextSlot() {
        for (i in 0 until VrHallLayout.TEXT_SLOTS) {
            val pk = pickFromWaypoint(i, VrCard.buttonCx(VrCard.BTN_SPEAKER), VrCard.BTN_CY)
            assertNotNull("slot $i", pk)
            assertEquals(VrPick.KIND_CARD, pk!!.kind)
            assertEquals(VrCard.BTN_SPEAKER, pk.id)
            assertEquals(VrPick.CODE_CARD + VrCard.BTN_SPEAKER, pk.code)
        }
    }

    @Test
    fun handwritingButton_isFoundOnEveryTextSlot() {
        for (i in 0 until VrHallLayout.TEXT_SLOTS) {
            val pk = pickFromWaypoint(i, VrCard.buttonCx(VrCard.BTN_HANDWRITING), VrCard.BTN_CY)
            assertNotNull("slot $i", pk)
            assertEquals(VrCard.BTN_HANDWRITING, pk!!.id)
        }
    }

    @Test
    fun cardCenter_isNotAButton() {
        assertNull(pickFromWaypoint(0, VrCard.TEX_W / 2f, VrCard.TEX_H / 2f))
        assertNull(pickFromWaypoint(7, VrCard.TEX_W / 2f, 400f))
    }

    @Test
    fun justOutsideTheSlop_missesTheButton() {
        val far = VrCard.buttonCx(VrCard.BTN_SPEAKER) + VrCard.BTN_RADIUS * VrCard.HIT_SLOP + 20f
        assertNull(pickFromWaypoint(3, far, VrCard.BTN_CY))
    }

    @Test
    fun speakerOnSlotZero_matchesHandComputedWorldPoint() {
        // لوح ۰ روی دیوار چپ؛ مرکز کارت (−۷٫۴۵، ۰٫۷۸، ۱۰٫۵)
        val p = world(VrHallLayout.slots[0], 100f, 96f)
        assertEquals(-7.5786f, p[0], 0.002f)
        assertEquals(1.1323f, p[1], 0.002f)
        assertEquals(11.4656f, p[2], 0.002f)
    }

    @Test
    fun rayFromBehindOrAway_neverHitsTheCard() {
        val s = VrHallLayout.slots[0]          // روی دیوار چپ؛ کارت رو به +x
        val p = world(s, VrCard.buttonCx(VrCard.BTN_SPEAKER), VrCard.BTN_CY)
        // از پشت کارت (داخل دیوار) به سمت +x
        assertNull(VrCard.hitButton(s, p[0] - 1f, p[1], p[2], 1f, 0f, 0f))
        // از جلو ولی رو به بیرون (پشت‌به کارت)
        assertNull(VrCard.hitButton(s, p[0] + 2f, p[1], p[2], 1f, 0f, 0f))
    }
}
