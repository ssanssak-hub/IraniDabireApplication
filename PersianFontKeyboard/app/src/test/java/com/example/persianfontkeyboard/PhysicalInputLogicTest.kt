package com.example.persianfontkeyboard

import android.view.KeyEvent
import com.example.persianfontkeyboard.physical.LayoutSwitchDetector
import com.example.persianfontkeyboard.physical.MouseMath
import com.example.persianfontkeyboard.physical.PersianKeyLayout
import com.example.persianfontkeyboard.physical.SwitchResult
import com.example.persianfontkeyboard.physical.SwitchShortcut
import com.example.persianfontkeyboard.physical.VrCursorPalette
import com.example.persianfontkeyboard.physical.VrKeyAction
import com.example.persianfontkeyboard.physical.VrKeyMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** آزمون منطق خالص «پشتیبانی از کیبورد و ماوس فیزیکی»: چیدمان فارسی، میان‌بر زبان، ریاضی ماوس، کلیدهای تالار VR. */
class PhysicalInputLogicTest {

    @Test
    fun persianLayout_homeRow() {
        assertEquals("ش", PersianKeyLayout.map(KeyEvent.KEYCODE_A, false))
        assertEquals("س", PersianKeyLayout.map(KeyEvent.KEYCODE_S, false))
        assertEquals("ی", PersianKeyLayout.map(KeyEvent.KEYCODE_D, false))
        assertEquals("ک", PersianKeyLayout.map(KeyEvent.KEYCODE_SEMICOLON, false))
        assertEquals("گ", PersianKeyLayout.map(KeyEvent.KEYCODE_APOSTROPHE, false))
        assertEquals("ژ", PersianKeyLayout.map(KeyEvent.KEYCODE_C, true))
        assertEquals("چ", PersianKeyLayout.map(KeyEvent.KEYCODE_RIGHT_BRACKET, false))
    }

    @Test
    fun persianLayout_zwnj() {
        assertEquals("\u200C", PersianKeyLayout.map(KeyEvent.KEYCODE_B, true))
        assertEquals("\u200C", PersianKeyLayout.map(KeyEvent.KEYCODE_SPACE, true))
        assertNull(PersianKeyLayout.map(KeyEvent.KEYCODE_SPACE, false))
        assertNull(PersianKeyLayout.map(KeyEvent.KEYCODE_SPACE, true, zwnjOnShiftSpace = false))
    }

    @Test
    fun persianLayout_digits() {
        assertEquals("۱", PersianKeyLayout.map(KeyEvent.KEYCODE_1, false))
        assertEquals("۰", PersianKeyLayout.map(KeyEvent.KEYCODE_0, false))
        assertEquals("۷", PersianKeyLayout.map(KeyEvent.KEYCODE_NUMPAD_7, false))
        assertEquals("1", PersianKeyLayout.map(KeyEvent.KEYCODE_1, false, persianDigits = false))
        assertNull(PersianKeyLayout.map(KeyEvent.KEYCODE_NUMPAD_7, false, persianDigits = false))
    }

    @Test
    fun persianLayout_unknownKeysPassThrough() {
        assertNull(PersianKeyLayout.map(KeyEvent.KEYCODE_ENTER, false))
        assertNull(PersianKeyLayout.map(KeyEvent.KEYCODE_DEL, false))
        assertTrue(PersianKeyLayout.handles(KeyEvent.KEYCODE_Q))
    }

    @Test
    fun altShift_togglesOnRelease() {
        val d = LayoutSwitchDetector(SwitchShortcut.ALT_SHIFT)
        assertEquals(SwitchResult.NONE, d.onKey(KeyEvent.KEYCODE_ALT_LEFT, true, false, true, false, 0))
        assertEquals(SwitchResult.NONE, d.onKey(KeyEvent.KEYCODE_SHIFT_LEFT, true, false, true, true, 0))
        assertEquals(SwitchResult.TOGGLE, d.onKey(KeyEvent.KEYCODE_SHIFT_LEFT, false, false, true, false, 0))
        // رها کردن دومی دوباره تعویض نمی‌کند
        assertEquals(SwitchResult.NONE, d.onKey(KeyEvent.KEYCODE_ALT_LEFT, false, false, false, false, 0))
    }

    @Test
    fun altShift_cancelledByOtherKey() {
        val d = LayoutSwitchDetector(SwitchShortcut.ALT_SHIFT)
        d.onKey(KeyEvent.KEYCODE_ALT_LEFT, true, false, true, false, 0)
        d.onKey(KeyEvent.KEYCODE_SHIFT_LEFT, true, false, true, true, 0)
        d.onKey(KeyEvent.KEYCODE_TAB, true, false, true, true, 0)
        assertEquals(SwitchResult.NONE, d.onKey(KeyEvent.KEYCODE_SHIFT_LEFT, false, false, true, false, 0))
    }

    @Test
    fun ctrlSpace_andCapsLock() {
        val a = LayoutSwitchDetector(SwitchShortcut.CTRL_SPACE)
        assertEquals(SwitchResult.TOGGLE_AND_CONSUME, a.onKey(KeyEvent.KEYCODE_SPACE, true, true, false, false, 0))
        assertEquals(SwitchResult.NONE, a.onKey(KeyEvent.KEYCODE_SPACE, true, false, false, false, 0))
        val c = LayoutSwitchDetector(SwitchShortcut.CAPS_LOCK)
        assertEquals(SwitchResult.TOGGLE_AND_CONSUME, c.onKey(KeyEvent.KEYCODE_CAPS_LOCK, true, false, false, false, 0))
        val n = LayoutSwitchDetector(SwitchShortcut.NONE)
        assertEquals(SwitchResult.NONE, n.onKey(KeyEvent.KEYCODE_SPACE, true, true, false, false, 0))
    }

    @Test
    fun mouseLook_directionAndInvert() {
        val a = MouseMath.lookDelta(100f, 0f, 5, false)
        assertTrue(a[0] > 0f); assertEquals(0f, a[1], 1e-6f)
        val up = MouseMath.lookDelta(0f, -50f, 5, false)   // ماوس بالا = نگاه بالا
        assertTrue(up[1] > 0f)
        val inv = MouseMath.lookDelta(0f, -50f, 5, true)
        assertTrue(inv[1] < 0f)
        assertTrue(MouseMath.lookDelta(10f, 0f, 10, false)[0] > MouseMath.lookDelta(10f, 0f, 1, false)[0])
    }

    @Test
    fun wheel_walkMeters() {
        assertEquals(0.6f, MouseMath.wheelToMeters(1f, 0.6f, false), 1e-6f)
        assertEquals(-0.6f, MouseMath.wheelToMeters(1f, 0.6f, true), 1e-6f)
        assertEquals(3f, MouseMath.wheelToMeters(100f, 0.6f, false), 1e-6f)
    }

    @Test
    fun aim_isClampedAndDirectionIsUnit() {
        val aim = floatArrayOf(0f, 0f)
        MouseMath.addAim(aim, 5f, -5f)
        assertEquals(MouseMath.AIM_MAX_YAW, aim[0], 1e-6f)
        assertEquals(-MouseMath.AIM_MAX_PITCH, aim[1], 1e-6f)
        val d = MouseMath.aimDirection(0f, 0f, -1f, 0.3f, 0.2f)
        assertEquals(1f, sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1e-4f)
        assertTrue(d[0] > 0f)   // به راست
        assertTrue(d[1] > 0f)   // به بالا
        val straight = MouseMath.aimDirection(0f, 0f, -1f, 0f, 0f)
        assertEquals(0f, straight[0], 1e-5f); assertEquals(-1f, straight[2], 1e-5f)
    }

    @Test
    fun vrKeys() {
        assertEquals(VrKeyAction.FORWARD, VrKeyMap.actionFor(KeyEvent.KEYCODE_W))
        assertEquals(VrKeyAction.TURN_LEFT, VrKeyMap.actionFor(KeyEvent.KEYCODE_Q))
        assertEquals(VrKeyAction.ESCAPE, VrKeyMap.actionFor(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(VrKeyAction.NONE, VrKeyMap.actionFor(KeyEvent.KEYCODE_Z))
        assertEquals(0, VrKeyMap.slotFor(KeyEvent.KEYCODE_1))
        assertEquals(8, VrKeyMap.slotFor(KeyEvent.KEYCODE_9))
        assertEquals(9, VrKeyMap.slotFor(KeyEvent.KEYCODE_0))
        assertEquals(-1, VrKeyMap.slotFor(KeyEvent.KEYCODE_A))
    }

    @Test
    fun cursorPalette() {
        val c = VrCursorPalette.rgb(0)
        assertNotNull(c)
        assertTrue(c.all { it in 0f..1f })
        assertTrue(abs(VrCursorPalette.rgb(99)[0] - VrCursorPalette.rgb(VrCursorPalette.colors.size - 1)[0]) < 1e-6f)
    }
}
