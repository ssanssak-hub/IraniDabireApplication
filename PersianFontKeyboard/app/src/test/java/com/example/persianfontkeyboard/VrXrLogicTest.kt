package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrBlink
import com.example.persianfontkeyboard.dictionary.vr.VrHallLayout
import com.example.persianfontkeyboard.dictionary.vr.VrSnapTurn
import com.example.persianfontkeyboard.dictionary.vr.VrXrFrame
import com.example.persianfontkeyboard.dictionary.vr.VrXrMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** آزمون منطق خالص تالار واقعی OpenXR: چهارگانه، چرخش بدنه، چرخش پله‌ای، پرش راحت و چیدمان فریم. */
class VrXrLogicTest {

    private val eps = 1e-5f

    @Test
    fun frameLayout_matchesNativeConstants() {
        // باید با vr_xr.cpp یکی بماند
        assertEquals(64, VrXrFrame.SIZE)
        assertEquals(22, VrXrFrame.HEAD)
        assertEquals(29, VrXrFrame.HEAD_VALID)
        assertEquals(30, VrXrFrame.HAND)
        assertEquals(14, VrXrFrame.HAND_STRIDE)
        assertTrue(VrXrFrame.HAND + 2 * VrXrFrame.HAND_STRIDE <= VrXrFrame.SIZE)
        assertTrue(VrXrFrame.EYE + 2 * VrXrFrame.EYE_STRIDE <= VrXrFrame.HEAD)
    }

    @Test
    fun identityQuaternion_looksDownMinusZ() {
        val f = VrXrMath.forward(0f, 0f, 0f, 1f)
        assertEquals(0f, f[0], eps); assertEquals(0f, f[1], eps); assertEquals(-1f, f[2], eps)
    }

    @Test
    fun quaternionAboutY_turnsLeftForPositiveAngle() {
        // ۹۰ درجه حول +Y (قرارداد دست راست) = نگاه به چپ = جلو می‌شود (−۱،۰،۰)
        val h = (PI / 4).toFloat()
        val f = VrXrMath.forward(0f, sin(h), 0f, cos(h))
        assertEquals(-1f, f[0], 1e-4f); assertEquals(0f, f[1], 1e-4f); assertEquals(0f, f[2], 1e-4f)
        // yaw (به راست مثبت) = −۹۰°
        assertEquals(-PI.toFloat() / 2f, VrXrMath.yawOf(f[0], f[2]), 1e-4f)
    }

    @Test
    fun poseMatrix_hasForwardAsMinusThirdColumn() {
        val h = (PI / 6).toFloat()   // ۶۰ درجه حول X (نگاه به بالا/پایین)
        val q = floatArrayOf(sin(h), 0f, 0f, cos(h))
        val m = FloatArray(16)
        VrXrMath.poseToMatrix(m, 1f, 2f, 3f, q[0], q[1], q[2], q[3])
        val f = VrXrMath.forward(q[0], q[1], q[2], q[3])
        assertEquals(-m[8], f[0], eps); assertEquals(-m[9], f[1], eps); assertEquals(-m[10], f[2], eps)
        assertEquals(1f, m[12], eps); assertEquals(2f, m[13], eps); assertEquals(3f, m[14], eps); assertEquals(1f, m[15], eps)
        val len = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        assertEquals(1f, len, 1e-4f)
    }

    @Test
    fun localToWorld_matchesWalkingConvention() {
        // جلوی محلی (0,−۱) باید همان جهتی باشد که moveDelta برای همان yaw «جلو» می‌داند
        for (yaw in floatArrayOf(0f, 0.7f, -1.3f, 2.9f)) {
            val w = VrXrMath.localToWorld(0f, -1f, yaw, 0f, 0f)
            val d = VrHallLayout.moveDelta(yaw, 0f, 1f, 1f)
            assertEquals(d[0], w[0], 1e-5f); assertEquals(d[1], w[1], 1e-5f)
            // راستِ محلی (۱،۰) باید با strafe راست یکی باشد
            val r = VrXrMath.localToWorld(1f, 0f, yaw, 0f, 0f)
            val ds = VrHallLayout.moveDelta(yaw, 1f, 0f, 1f)
            assertEquals(ds[0], r[0], 1e-5f); assertEquals(ds[1], r[1], 1e-5f)
        }
    }

    @Test
    fun localToWorld_addsBodyPosition() {
        val w = VrXrMath.localToWorld(1f, 2f, 0f, 10f, 20f)
        assertEquals(11f, w[0], eps); assertEquals(22f, w[1], eps)
    }

    @Test
    fun turningAboutHead_keepsHeadInPlace() {
        // همان منطق turnAboutHead در رندرر
        val hx = 0.4f; val hz = -0.3f
        var px = 3f; var pz = 5f; var yaw = 0.2f
        val before = VrXrMath.localToWorld(hx, hz, yaw, px, pz)
        val newYaw = yaw + (30f * PI.toFloat() / 180f)
        val after = VrXrMath.localToWorld(hx, hz, newYaw, px, pz)
        px += before[0] - after[0]; pz += before[1] - after[1]; yaw = newYaw
        val now = VrXrMath.localToWorld(hx, hz, yaw, px, pz)
        assertEquals(before[0], now[0], 1e-4f); assertEquals(before[1], now[1], 1e-4f)
    }

    @Test
    fun deadzone_scalesSmoothly() {
        assertEquals(0f, VrXrMath.deadzone(0.1f), eps)
        assertEquals(0f, VrXrMath.deadzone(-0.14f), eps)
        assertEquals(1f, VrXrMath.deadzone(1f), eps)
        assertEquals(-1f, VrXrMath.deadzone(-1f), eps)
        assertTrue(VrXrMath.deadzone(0.5f) in 0.3f..0.5f)
    }

    @Test
    fun frustum_isSymmetricForSymmetricFov() {
        val a = (PI / 4).toFloat()
        val fr = VrXrMath.frustum(-a, a, a, -a, 0.05f)
        assertEquals(-0.05f, fr[0], 1e-5f); assertEquals(0.05f, fr[1], 1e-5f)
        assertEquals(-0.05f, fr[2], 1e-5f); assertEquals(0.05f, fr[3], 1e-5f)
        // نامتقارن: چپ بازتر از راست
        val asym = VrXrMath.frustum(-0.9f, 0.6f, 0.7f, -0.8f, 1f)
        assertTrue(-asym[0] > asym[1])
        assertTrue(asym[3] > 0f && asym[2] < 0f)
    }

    @Test
    fun snapTurn_stepsOnceThenRearms() {
        val s = VrSnapTurn()
        assertEquals(0, s.update(0.3f))
        assertEquals(1, s.update(0.9f))      // یک پله به راست
        assertEquals(0, s.update(0.95f))     // نگه داشتن = پله‌ای تازه نیست
        assertEquals(0, s.update(0.5f))      // هنوز به وسط نرسیده
        assertEquals(0, s.update(0.1f))      // دوباره مسلح شد
        assertEquals(-1, s.update(-0.8f))    // یک پله به چپ
        assertEquals(0, s.update(-0.9f))
    }

    @Test
    fun blink_jumpsExactlyOnceAtFullDark() {
        val b = VrBlink(outSec = 0.1f, holdSec = 0.05f, inSec = 0.1f)
        assertFalse(b.active)
        b.start()
        assertTrue(b.active)
        var jumps = 0
        var maxAlpha = 0f
        var alphaAtJump = -1f
        var steps = 0
        while (b.active && steps < 100) {
            if (b.update(0.02f)) { jumps++; alphaAtJump = b.alpha }
            maxAlpha = maxOf(maxAlpha, b.alpha)
            steps++
        }
        assertEquals(1, jumps)
        assertTrue("جابه‌جایی باید نزدیک اوج تاریکی باشد: $alphaAtJump", alphaAtJump > 0.9f)
        assertEquals(1f, maxAlpha, 1e-4f)
        assertFalse(b.active)
        assertEquals(0f, b.alpha, eps)
    }

    @Test
    fun blink_cancelStopsImmediately() {
        val b = VrBlink()
        b.start()
        b.update(0.05f)
        b.cancel()
        assertFalse(b.active)
        assertFalse(b.update(0.5f))
    }
}
