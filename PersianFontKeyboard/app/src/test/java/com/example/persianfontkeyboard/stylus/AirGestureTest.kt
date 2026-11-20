package com.example.persianfontkeyboard.stylus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** تشخیص حرکات هوایی S-Pen از روی رویدادهای دکمه و جابه‌جایی. */
class AirGestureTest {

    @Test
    fun smallMovementIsClick() {
        val t = AirGestureTracker()
        t.press()
        t.move(0.02f, -0.03f)
        assertEquals(AirGesture.CLICK, t.release())
    }

    @Test
    fun dominantAxisAndSignPickDirection() {
        assertEquals(AirGesture.LEFT, AirGestureTracker.classify(-0.8f, 0.1f))
        assertEquals(AirGesture.RIGHT, AirGestureTracker.classify(0.8f, -0.2f))
        assertEquals(AirGesture.UP, AirGestureTracker.classify(0.1f, -0.9f))
        assertEquals(AirGesture.DOWN, AirGestureTracker.classify(-0.1f, 0.9f))
    }

    @Test
    fun movesAccumulateWhileButtonIsDown() {
        val t = AirGestureTracker()
        t.press()
        repeat(5) { t.move(0.1f, 0f) }
        assertEquals(AirGesture.RIGHT, t.release())
    }

    @Test
    fun movesWithoutButtonAreIgnoredAndReleaseIsOneShot() {
        val t = AirGestureTracker()
        t.move(1f, 1f)
        assertNull(t.release())
        t.press()
        assertEquals(AirGesture.CLICK, t.release())
        assertNull(t.release())
    }
}
