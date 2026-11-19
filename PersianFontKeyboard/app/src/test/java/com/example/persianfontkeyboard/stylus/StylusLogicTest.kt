package com.example.persianfontkeyboard.stylus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * تست‌های واحد منطق «سامانه قلم نوری»: تاریخچهٔ عملیات، تشخیص شکل، پاک‌کن خطی و پریست‌ها.
 * بدون گوشی اجرا می‌شوند:  ./gradlew testDebugUnitTest
 */
class StylusLogicTest {

    private class Item(val name: String)

    private fun names(s: StrokeStore<Item>) = s.items.map { it.name }

    private fun p(x: Float, y: Float, t: Long = 0L) = InkPoint(x, y, 0.5f, t)

    // ------------------------------------------------------------ تاریخچهٔ عملیات

    @Test
    fun undoRedoAddsAndRemoves() {
        val s = StrokeStore<Item>()
        val a = Item("a"); val b = Item("b"); val c = Item("c")
        s.add(a); s.add(b); s.add(c)
        s.remove(listOf(b))
        assertEquals(listOf("a", "c"), names(s))

        assertTrue(s.undo())                       // برگرداندن حذف b
        assertEquals(listOf("a", "b", "c"), names(s))
        assertTrue(s.undo())                       // برگرداندن افزودن c
        assertEquals(listOf("a", "b"), names(s))
        assertTrue(s.redo())
        assertEquals(listOf("a", "b", "c"), names(s))
        assertTrue(s.redo())
        assertEquals(listOf("a", "c"), names(s))
        assertFalse(s.canRedo)
    }

    @Test
    fun removingSeveralRestoresOriginalOrder() {
        val s = StrokeStore<Item>()
        val a = Item("a"); val b = Item("b"); val c = Item("c"); val d = Item("d")
        for (i in listOf(a, b, c, d)) s.add(i)
        s.remove(listOf(a, c))
        assertEquals(listOf("b", "d"), names(s))
        s.undo()
        assertEquals(listOf("a", "b", "c", "d"), names(s))
        s.redo()
        assertEquals(listOf("b", "d"), names(s))
    }

    @Test
    fun newActionClearsRedo() {
        val s = StrokeStore<Item>()
        s.add(Item("a")); s.add(Item("b"))
        s.undo()
        assertTrue(s.canRedo)
        s.add(Item("c"))
        assertFalse(s.canRedo)
        assertEquals(listOf("a", "c"), names(s))
    }

    @Test
    fun removeIgnoresUnknownAndEmpty() {
        val s = StrokeStore<Item>()
        s.add(Item("a"))
        s.remove(emptyList())
        s.remove(listOf(Item("zzz")))
        assertEquals(1, s.items.size)
        s.undo()                                   // فقط افزودن a برمی‌گردد؛ حذف بی‌اثر ثبت نشده
        assertTrue(s.items.isEmpty())
        assertFalse(s.canUndo)
    }

    @Test
    fun clearDropsEverything() {
        val s = StrokeStore<Item>()
        s.add(Item("a"))
        s.clear()
        assertTrue(s.items.isEmpty())
        assertFalse(s.canUndo)
        assertFalse(s.canRedo)
    }

    // ------------------------------------------------------------ برخورد پاک‌کن خطی

    @Test
    fun strokeEraserHitTest() {
        val line = listOf(p(0f, 0f), p(100f, 0f))
        assertTrue(StylusGeometry.hitsStroke(line, 50f, 5f, 6f))
        assertFalse(StylusGeometry.hitsStroke(line, 50f, 20f, 6f))
        assertTrue(StylusGeometry.hitsStroke(line, 110f, 0f, 12f))   // نزدیک سر خط
        assertTrue(StylusGeometry.hitsStroke(listOf(p(10f, 10f)), 12f, 10f, 3f))
        assertFalse(StylusGeometry.hitsStroke(emptyList(), 0f, 0f, 50f))
    }

    @Test
    fun bounds() {
        val b = StylusGeometry.bounds(listOf(p(5f, 9f), p(-2f, 4f), p(8f, 1f)))!!
        assertEquals(-2f, b[0], 1e-4f)
        assertEquals(1f, b[1], 1e-4f)
        assertEquals(8f, b[2], 1e-4f)
        assertEquals(9f, b[3], 1e-4f)
        assertNull(StylusGeometry.bounds(emptyList()))
    }

    // ------------------------------------------------------------ تشخیص شکل

    @Test
    fun almostStraightStrokeBecomesHorizontalLine() {
        val pts = (0..20).map { p(it * 15f, it * 0.1f, it * 10L) }
        val shape = ShapeSnap.detect(pts)
        assertTrue(shape is SnapShape.Line)
        shape as SnapShape.Line
        assertEquals(shape.a.y, shape.b.y, 1e-4f)                    // افقی کامل
    }

    @Test
    fun roundStrokeBecomesEllipse() {
        val pts = (0..40).map {
            val a = it * 2.0 * Math.PI / 40
            p(200f + 100f * cos(a).toFloat(), 200f + 100f * sin(a).toFloat(), it * 10L)
        }
        val shape = ShapeSnap.detect(pts)
        assertTrue(shape is SnapShape.Ellipse)
        shape as SnapShape.Ellipse
        assertEquals(100f, shape.rx, 1.5f)
        assertEquals(100f, shape.ry, 1.5f)
    }

    @Test
    fun boxStrokeBecomesRectangle() {
        val corners = listOf(p(0f, 0f), p(200f, 0f), p(200f, 120f), p(0f, 120f), p(0f, 0f))
        val pts = ArrayList<InkPoint>()
        for (i in 1 until corners.size) pts += StylusMath.interpolate(corners[i - 1], corners[i], 10f)
        val shape = ShapeSnap.detect(listOf(corners[0]) + pts)
        assertTrue(shape is SnapShape.Rect)
        shape as SnapShape.Rect
        assertEquals(200f, shape.r - shape.l, 1e-3f)
        assertEquals(120f, shape.b - shape.t, 1e-3f)
    }

    @Test
    fun openCurveAndTinyOrShortStrokesAreNotSnapped() {
        val halfCircle = (0..20).map {
            val a = it * Math.PI / 20
            p(100f * cos(a).toFloat(), 100f * sin(a).toFloat(), it * 10L)
        }
        assertNull(ShapeSnap.detect(halfCircle))
        assertNull(ShapeSnap.detect((0..10).map { p(it * 1f, 0f) }))     // خیلی کوچک
        assertNull(ShapeSnap.detect(listOf(p(0f, 0f), p(50f, 0f))))        // نقطهٔ کم
    }

    @Test
    fun snappedOutlineIsClosedForShapes() {
        val outline = SnapShape.Rect(0f, 0f, 100f, 50f).outline(10f)
        assertEquals(outline.first().x, outline.last().x, 1e-3f)
        assertEquals(outline.first().y, outline.last().y, 1e-3f)
        val pts = ShapeSnap.toInkPoints(SnapShape.Line(P2(0f, 0f), P2(60f, 0f)), listOf(p(0f, 0f, 0), p(60f, 0f, 100)))
        assertTrue(pts.size >= 2)
        assertEquals(0.5f, pts[0].pressure, 1e-4f)
    }

    // ------------------------------------------------------------ پریست‌ها

    @Test
    fun presetRoundTripWithTrickyName() {
        val cfg = StylusConfig(
            pen = StylusPenType.PENCIL, baseSize = 7f, color = 0xFF1565C0.toInt(),
            curve = PressureCurve.FIRM, pressureSensitivity = 0.8f, minWidthRatio = 0.3f,
            maxWidthRatio = 3.5f, tiltSensitivity = 0.9f, smoothing = 0.6f,
            velocityThinning = 0.2f, customMaxPressure = 0.7f, texture = 0.35f
        )
        val preset = StylusPreset("قلم|من\nیک", cfg)
        val decoded = StylusPresetCodec.decode(StylusPresetCodec.encode(preset))
        assertNotNull(decoded)
        assertEquals(preset.name, decoded!!.name)
        assertEquals(cfg, decoded.cfg)
    }

    @Test
    fun presetListSkipsBrokenLines() {
        val good = StylusPresetCodec.encode(StylusPreset("ok", StylusConfig()))
        val text = "$good\nthis is not a preset\n\n|||\n$good"
        assertEquals(2, StylusPresetCodec.decodeAll(text).size)
        assertTrue(StylusPresetCodec.decodeAll(null).isEmpty())
        assertNull(StylusPresetCodec.decode("garbage"))
    }

    @Test
    fun eraserKindKeys() {
        assertEquals(EraserKind.PIXEL, EraserKind.fromKey("nope"))
        assertEquals(EraserKind.STROKE, EraserKind.fromKey("stroke"))
    }
}
