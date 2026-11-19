package com.example.persianfontkeyboard.stylus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * تست‌های واحد هستهٔ «سامانه قلم نوری» (منحنی فشار، ضخامت، هموارسازی، واسنجی).
 * بدون گوشی اجرا می‌شوند:  ./gradlew testDebugUnitTest
 */
class StylusCoreTest {

    private fun pt(x: Float = 0f, y: Float = 0f, p: Float = 0.5f, t: Long = 0L, tilt: Float = 0f) =
        InkPoint(x, y, p, t, tilt)

    // ------------------------------------------------------------ منحنی فشار

    @Test
    fun curvesAreMonotonic() {
        for (c in PressureCurve.values()) {
            var prev = -1f
            for (i in 0..20) {
                val v = StylusMath.applyCurve(i / 20f, c, 1f, 0.8f)
                assertTrue("curve $c not monotonic at $i", v >= prev)
                assertTrue(v in 0f..1f)
                prev = v
            }
        }
    }

    @Test
    fun softIsLighterThanFirm() {
        val soft = StylusMath.applyCurve(0.5f, PressureCurve.SOFT)
        val normal = StylusMath.applyCurve(0.5f, PressureCurve.NORMAL)
        val firm = StylusMath.applyCurve(0.5f, PressureCurve.FIRM)
        assertTrue(soft > normal)
        assertTrue(normal > firm)
        assertEquals(0.5f, normal, 1e-4f)
    }

    @Test
    fun zeroSensitivityIgnoresPressure() {
        for (raw in listOf(0f, 0.3f, 1f)) {
            assertEquals(0.5f, StylusMath.applyCurve(raw, PressureCurve.NORMAL, 0f), 1e-4f)
        }
    }

    @Test
    fun calibratedCurveReachesFullAtPenMaximum() {
        // قلمی که بیشینه‌اش ۰٫۵ است باید با فشار ۰٫۵ به فشار کامل برسد
        assertEquals(1f, StylusMath.applyCurve(0.5f, PressureCurve.CUSTOM, 1f, 0.5f), 1e-4f)
        assertEquals(0f, StylusMath.applyCurve(0f, PressureCurve.CUSTOM, 1f, 0.5f), 1e-4f)
    }

    // ------------------------------------------------------------ ضخامت و شفافیت

    @Test
    fun fountainWidthFollowsPressure() {
        val cfg = StylusConfig(pen = StylusPenType.FOUNTAIN, baseSize = 6f)
        val light = StylusMath.widthFor(cfg, pt(p = 0f))
        val full = StylusMath.widthFor(cfg, pt(p = 1f))
        assertEquals(1.5f, light, 1e-3f)
        assertEquals(13.2f, full, 1e-3f)
    }

    @Test
    fun markerWidthIsConstant() {
        val cfg = StylusConfig(pen = StylusPenType.MARKER, baseSize = 8f)
        assertEquals(
            StylusMath.widthFor(cfg, pt(p = 0f)),
            StylusMath.widthFor(cfg, pt(p = 1f)),
            1e-4f
        )
    }

    @Test
    fun pencilGetsWiderWhenTilted() {
        val cfg = StylusConfig(pen = StylusPenType.PENCIL, baseSize = 4f)
        val upright = StylusMath.widthFor(cfg, pt(p = 0.5f, tilt = 0f))
        val flat = StylusMath.widthFor(cfg, pt(p = 0.5f, tilt = StylusMath.HALF_PI))
        assertTrue(flat > upright * 2f)
    }

    @Test
    fun fastStrokesAreThinner() {
        val cfg = StylusConfig(pen = StylusPenType.FOUNTAIN, baseSize = 6f)
        val slow = StylusMath.widthFor(cfg, pt(p = 1f), 0f)
        val fast = StylusMath.widthFor(cfg, pt(p = 1f), 4f)
        assertTrue(fast < slow)
    }

    @Test
    fun widthNeverBelowMinimum() {
        val cfg = StylusConfig(pen = StylusPenType.FOUNTAIN, baseSize = 1f, minWidthRatio = 0.02f)
        assertTrue(StylusMath.widthFor(cfg, pt(p = 0f), 10f) >= 0.4f)
    }

    @Test
    fun alphaPerPen() {
        assertEquals(90, StylusMath.alphaFor(StylusConfig(pen = StylusPenType.HIGHLIGHTER), pt(p = 1f)))
        assertEquals(255, StylusMath.alphaFor(StylusConfig(pen = StylusPenType.BALLPOINT), pt(p = 0.1f)))
        assertEquals(255, StylusMath.alphaFor(StylusConfig(pen = StylusPenType.BRUSH), pt(p = 0.1f)))
        val soft = StylusMath.alphaFor(StylusConfig(pen = StylusPenType.PENCIL), pt(p = 0f))
        val hard = StylusMath.alphaFor(StylusConfig(pen = StylusPenType.PENCIL), pt(p = 1f))
        assertTrue(hard > soft)
    }

    @Test
    fun calligraphyNibWidth() {
        val nib = (Math.PI / 4).toFloat()
        assertEquals(1.8f, StylusMath.calligraphyWidth(10f, nib, nib), 1e-3f)
        assertEquals(24f, StylusMath.calligraphyWidth(10f, nib + (Math.PI / 2).toFloat(), nib), 1e-2f)
    }

    // ------------------------------------------------------------ هموارسازی و میان‌یابی

    @Test
    fun smoothing() {
        val a = pt(0f, 0f, 0f, 0)
        val b = pt(10f, 20f, 1f, 10)
        assertEquals(b, StylusMath.smooth(null, b, 0.5f))
        val raw = StylusMath.smooth(a, b, 0f)
        assertEquals(10f, raw.x, 1e-4f)
        assertEquals(20f, raw.y, 1e-4f)
        val half = StylusMath.smooth(a, b, 0.5f)
        assertEquals(5f, half.x, 1e-4f)
        assertEquals(10f, half.y, 1e-4f)
    }

    @Test
    fun interpolation() {
        val a = pt(0f, 0f, 0f, 0)
        val b = pt(10f, 0f, 1f, 100)
        val pts = StylusMath.interpolate(a, b, 2.5f)
        assertEquals(4, pts.size)
        assertEquals(10f, pts.last().x, 1e-4f)
        assertEquals(1f, pts.last().pressure, 1e-4f)
        assertEquals(1, StylusMath.interpolate(a, b, 50f).size)
    }

    @Test
    fun movementThreshold() {
        assertTrue(StylusMath.movedEnough(pt(0f, 0f), pt(3f, 4f), 5f))
        assertFalse(StylusMath.movedEnough(pt(0f, 0f), pt(3f, 4f), 5.1f))
        assertEquals(5f, StylusMath.dist(pt(0f, 0f), pt(3f, 4f)), 1e-4f)
    }

    // ------------------------------------------------------------ واسنجی

    @Test
    fun calibratorNeedsEnoughSamples() {
        val c = PressureCalibrator()
        for (i in 1..5) c.add(0.4f)
        assertEquals(1f, c.maxPressure(), 1e-4f)
    }

    @Test
    fun calibratorIgnoresZeroAndUsesPercentile() {
        val c = PressureCalibrator()
        c.add(0f)
        assertEquals(0, c.count)
        for (i in 1..20) c.add(i / 20f)
        assertEquals(20, c.count)
        assertEquals(0.95f, c.maxPressure(), 1e-4f)
        c.reset()
        assertEquals(0, c.count)
    }

    // ------------------------------------------------------------ کلیدهای ذخیره

    @Test
    fun unknownKeysFallBackToDefaults() {
        assertEquals(StylusPenType.FOUNTAIN, StylusPenType.fromKey("nope"))
        assertEquals(StylusPenType.PENCIL, StylusPenType.fromKey("pencil"))
        assertEquals(FingerMode.PAN, FingerMode.fromKey(null))
        assertEquals(ButtonAction.ERASER, ButtonAction.fromKey("nope"))
        assertEquals(PressureCurve.NORMAL, PressureCurve.fromKey("nope"))
        for (p in StylusPenType.values()) assertEquals(p, StylusPenType.fromKey(p.key))
        for (b in ButtonAction.values()) assertEquals(b, ButtonAction.fromKey(b.key))
    }
}
