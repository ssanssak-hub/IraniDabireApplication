package com.example.persianfontkeyboard.glyphrender

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.tan

/** تست بخش‌های خالص: کالیبره، لایتنر و تحلیل ردیف‌بندی. */
class GlyphExtras2Test {

    @Test fun calibrationNeedsSeparation() {
        assertNull(CalibrationMath.derive(listOf(0.5f, 0.5f), listOf(0.1f, 0.1f, 0.1f)))
        assertNull(CalibrationMath.derive(listOf(0.5f, 0.5f, 0.5f), listOf(0.45f, 0.45f, 0.45f)))
    }

    @Test fun calibrationOrdersThresholds() {
        val t = CalibrationMath.derive(listOf(0.8f, 0.7f, 0.75f, 0.85f), listOf(0.2f, 0.3f, 0.25f, 0.15f))
        assertNotNull(t)
        t!!
        assertTrue(t.close < t.good && t.good < t.excellent)
        assertTrue(t.scanWeak < t.scanSuggest)
        assertTrue(t.excellent <= 0.98f && t.scanWeak >= 0.2f)
    }

    @Test fun leitnerBoxes() {
        val now = 1_000_000L
        val s = Leitner.start(now)
        assertTrue(Leitner.isDue(s, now))
        val ok = Leitner.next(s, true, now)
        assertEquals(2, ok.box)
        assertTrue(!Leitner.isDue(ok, now))
        val fail = Leitner.next(ok, false, now)
        assertEquals(1, fail.box)
        var item: Leitner.Item? = s
        repeat(10) { item = Leitner.next(item, true, now) }
        assertEquals(Leitner.MAX_BOX, item!!.box)
    }

    @Test fun leitnerCodec() {
        val i = Leitner.Item(3, 12345L)
        val d = Leitner.decode(Leitner.encode(i))
        assertEquals(3, d!!.box); assertEquals(12345L, d.due)
        assertNull(Leitner.decode("9,1")); assertNull(Leitner.decode("x"))
    }

    private fun linesMask(w: Int, h: Int, slopeDeg: Double): BooleanArray {
        val m = BooleanArray(w * h)
        val t = tan(slopeDeg * PI / 180)
        for (li in 0 until 4) for (x in 20 until w - 20) for (th in 0..2) {
            val y = (30 + 40 * li + x * t + th).toInt()
            if (y in 0 until h) m[y * w + x] = true
        }
        return m
    }

    @Test fun skewFindsAngle() {
        val a = LayoutMath.skewDegrees(linesMask(220, 220, 5.0), 220, 220)
        assertEquals(5f, a, 1.5f)
        val z = LayoutMath.skewDegrees(linesMask(220, 220, 0.0), 220, 220)
        assertEquals(0f, z, 1.0f)
    }

    @Test fun segmentFindsLinesAndWords() {
        val w = 200; val h = 80
        val m = BooleanArray(w * h)
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int) { for (y in y0..y1) for (x in x0..x1) m[y * w + x] = true }
        rect(10, 10, 40, 24); rect(70, 10, 110, 24)      // سطر ۱ با دو واژه
        rect(10, 50, 60, 64); rect(90, 50, 100, 64); rect(130, 50, 170, 64)   // سطر ۲ با سه واژه
        val lines = LayoutMath.segment(m, w, h)
        assertEquals(2, lines.size)
        assertEquals(2, lines[0].words.size)
        assertEquals(3, lines[1].words.size)
        assertEquals(10, lines[0].words[0].x0)
    }

    @Test fun adaptiveHandlesUnevenLight() {
        val w = 60; val h = 20
        // زمینهٔ شیب‌دار (چپ تیره، راست روشن) با یک خط تیره‌تر از زمینه
        val g = IntArray(w * h) { 200 + (it % w) / 2 }
        for (y in 8..10) for (x in 10..50) g[y * w + x] -= 120
        val m = MaskOps.adaptive(g, w, h)
        assertTrue(m[9 * w + 30])
        assertTrue(!m[2 * w + 30])
    }
}
