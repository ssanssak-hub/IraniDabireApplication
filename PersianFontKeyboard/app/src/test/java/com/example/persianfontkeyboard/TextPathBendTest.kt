package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** مسیرهای «متن روی مسیر»: طول کمان، نقشهٔ نقطه و خم‌شدن هندسه. */
class TextPathBendTest {

    @Test
    fun everyPresetBuildsAPolyline() {
        for (id in TextPathPresets.ids) {
            val p = TextPathPresets.build(id, 400f, 30f)
            assertTrue(id, p.size >= 4 && p.size % 2 == 0)
            assertTrue(id, p.all { !it.isNaN() && !it.isInfinite() })
        }
    }

    @Test
    fun circleAndSpiralKeepArcLength() {
        for (id in listOf("circle", "spiral")) {
            val m = TextPathMap(TextPathPresets.build(id, 500f, 30f))
            assertTrue("$id total=${m.total}", abs(m.total - 500f) < 500f * 0.03f)
        }
    }

    @Test
    fun mapEndpointsAndClamping() {
        val m = TextPathMap(floatArrayOf(0f, 0f, 100f, 0f))
        val o = FloatArray(3)
        m.at(0f, o); assertEquals(0f, o[0], 0.001f)
        m.at(50f, o); assertEquals(50f, o[0], 0.001f); assertEquals(0f, o[2], 0.001f)
        m.at(150f, o); assertEquals(150f, o[0], 0.01f) // بیرون از مسیر در امتداد مماسِ انتها ادامه می‌یابد
    }

    @Test
    fun extentIsPositive() {
        val (w, h) = TextPathPresets.extent("wave", 300f, 40f)
        assertTrue(w > 200f && h > 40f)
    }

    @Test
    fun alongPathBendsAndIsCached() {
        val pts = (0..10).map { StrokePoint(-100f + it * 20f, 0f, it * 10L, 1f) }
        val g = BrushGeometry(listOf(pts), 200f, 40f, 6f, -100f, 0f, 100f, 0f)
        val a = g.alongPath("wave", 1f)
        val b = g.alongPath("wave", 1f)
        assertSame(a, b)
        // موج باید ارتفاع بدهد و هندسه دور مرکز باشد
        assertTrue(a.maxY - a.minY > 10f)
        assertEquals(0f, (a.minX + a.maxX) / 2f, 1f)
        assertEquals(0f, (a.minY + a.maxY) / 2f, 1f)
        assertSame(g, g.alongPath("", 1f))
    }
}
