package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * تست‌های واحد هستهٔ برش لیزری (بدون گوشی): ./gradlew testDebugUnitTest
 */
class LaserCoreTest {

    private fun near(a: Float, b: Float, tol: Float = 0.05f) = abs(a - b) <= tol

    private fun cube(s: Float): FloatArray {
        val v = arrayOf(
            floatArrayOf(0f, 0f, 0f), floatArrayOf(s, 0f, 0f), floatArrayOf(s, s, 0f), floatArrayOf(0f, s, 0f),
            floatArrayOf(0f, 0f, s), floatArrayOf(s, 0f, s), floatArrayOf(s, s, s), floatArrayOf(0f, s, s)
        )
        val f = arrayOf(
            intArrayOf(0, 3, 2), intArrayOf(0, 2, 1), intArrayOf(4, 5, 6), intArrayOf(4, 6, 7),
            intArrayOf(0, 1, 5), intArrayOf(0, 5, 4), intArrayOf(3, 7, 6), intArrayOf(3, 6, 2),
            intArrayOf(0, 4, 7), intArrayOf(0, 7, 3), intArrayOf(1, 2, 6), intArrayOf(1, 6, 5)
        )
        val out = FloatArray(f.size * 9)
        for ((i, t) in f.withIndex()) for (k in 0 until 3) for (c in 0 until 3) out[i * 9 + k * 3 + c] = v[t[k]][c]
        return out
    }

    @Test
    fun fmt_trimsZeros() {
        assertEquals("1.5", LaserGen.fmt(1.5f))
        assertEquals("10", LaserGen.fmt(10f))
        assertEquals("0", LaserGen.fmt(-0.0001f))
        assertEquals("-2.25", LaserGen.fmt(-2.25f))
    }

    @Test
    fun make_removesDuplicates() {
        val p = LGeo.make(floatArrayOf(0f, 0f, 0f, 0f, 5f, 0f, 5f, 5f, 0f, 0f), true)
        assertEquals(3, p.count)
    }

    @Test
    fun hatch_squareLines() {
        val sq = listOf(LGeo.rect(0f, 0f, 10f, 10f))
        val lines = LHatch.fill(sq, 1f, 0f, false)
        assertEquals(10, lines.size)
        for (l in lines) assertTrue(near(abs(l.x1 - l.x0), 10f))
    }

    @Test
    fun hatch_holeIsSkipped() {
        val outer = LGeo.rect(0f, 0f, 10f, 10f)
        val hole = LGeo.reversed(LGeo.rect(3f, 3f, 4f, 4f))
        val lines = LHatch.fill(listOf(outer, hole), 1f, 0f, false)
        assertTrue(lines.size > 10)
        var total = 0f
        for (l in lines) total += abs(l.x1 - l.x0)
        assertTrue(near(total, 84f, 0.5f))
    }

    @Test
    fun offset_growsSquare() {
        val p = LGeo.offset(LGeo.rect(0f, 0f, 10f, 10f), 1f)
        val b = LGeo.boundsOf(p)
        assertTrue(near(b[0], -1f) && near(b[2], 11f))
    }

    @Test
    fun depths_nested() {
        val d = LGeo.depths(listOf(LGeo.rect(0f, 0f, 20f, 20f), LGeo.rect(5f, 5f, 10f, 10f), LGeo.rect(8f, 8f, 3f, 3f)))
        assertEquals(0, d[0])
        assertEquals(1, d[1])
        assertEquals(2, d[2])
    }

    @Test
    fun tabs_splitIntoPieces() {
        val parts = LGeo.splitTabs(LGeo.rect(0f, 0f, 40f, 40f), 4, 2f)
        assertEquals(4, parts.size)
        var total = 0f
        for (q in parts) total += LGeo.lenOf(q)
        assertTrue(near(total, 160f - 8f, 0.2f))
    }

    @Test
    fun join_connectsSegments() {
        val a = LPath(floatArrayOf(0f, 0f, 5f, 0f), false)
        val b = LPath(floatArrayOf(5f, 0f, 5f, 5f), false)
        val out = LGeo.join(listOf(a, b), 0.05f)
        assertEquals(1, out.size)
        assertEquals(3, out[0].count)
    }

    @Test
    fun meshSlice_cubeGivesSquare() {
        val loops = LMeshSlice.slice(cube(10f), 5f)
        assertEquals(1, loops.size)
        assertTrue(loops[0].closed)
        assertTrue(near(LGeo.lenOf(loops[0]), 40f, 0.1f))
    }

    @Test
    fun trace_squareMask() {
        val w = 10
        val mask = BooleanArray(w * w)
        for (y in 2 until 8) for (x in 2 until 8) mask[y * w + x] = true
        val paths = LTrace.trace(mask, w, w, 1f, 0f, 0f, 1, 0.3f)
        assertEquals(1, paths.size)
        assertTrue(near(abs(LGeo.signedArea(paths[0])), 36f, 0.5f))
    }

    @Test
    fun svg_rectAndPath() {
        val r = LSvg.parse("<svg width=\"10mm\" height=\"10mm\" viewBox=\"0 0 10 10\"><rect x=\"0\" y=\"0\" width=\"10\" height=\"10\"/></svg>")
        assertEquals(1, r.paths.size)
        val b = LGeo.boundsOf(r.paths[0])
        assertTrue(near(b[2] - b[0], 10f))
        val p = LSvg.parse("<svg viewBox=\"0 0 10 10\" width=\"10mm\" height=\"10mm\"><path d=\"M0 0 L10 0 L10 10 Z\"/></svg>")
        assertEquals(1, p.paths.size)
        assertTrue(p.paths[0].closed)
        assertEquals(3, p.paths[0].count)
    }

    @Test
    fun svg_circleArcFlatten() {
        val p = LSvg.parse("<svg width=\"20mm\" height=\"20mm\" viewBox=\"0 0 20 20\"><path d=\"M0 10 A10 10 0 0 1 20 10 A10 10 0 0 1 0 10 Z\"/></svg>")
        val b = LGeo.bounds(p.paths)!!
        assertTrue(near(b[2] - b[0], 20f, 0.2f))
        assertTrue(near(b[3] - b[1], 20f, 0.2f))
    }

    @Test
    fun dxf_lineAndCircle() {
        val txt = "0\nSECTION\n2\nENTITIES\n0\nLINE\n10\n0\n20\n0\n11\n10\n21\n0\n0\nCIRCLE\n10\n5\n20\n5\n40\n2\n0\nENDSEC\n0\nEOF\n"
        val r = LDxf.parse(txt)
        assertEquals(2, r.paths.size)
    }

    @Test
    fun gcode_rectangleCut() {
        val st = LaserSettings()
        val ops = listOf(LaserOp(LaserOp.CUT, listOf(LGeo.rect(0f, 0f, 10f, 10f)), null, 100f, 300f, 1, "CUT"))
        val f = File.createTempFile("laser", ".gcode")
        try {
            val r = LaserGen.generate(ops, st, f)
            val t = f.readText()
            assertTrue(t.contains("G21"))
            assertTrue(t.contains("M4 S0"))
            assertTrue(t.contains("S1000"))
            assertTrue(t.contains("M5"))
            assertTrue(near(r.cutMm.toFloat(), 40f, 0.1f))
            assertTrue(near(r.bbox[2] - r.bbox[0], 10f))
        } finally {
            f.delete()
        }
    }

    @Test
    fun gcode_marlinUsesInlineCommands() {
        val st = LaserSettings()
        st.dialect = GcodeDialect.MARLIN
        st.applyDialectDefaults()
        val ops = listOf(LaserOp(LaserOp.LINE, listOf(LPath(floatArrayOf(0f, 0f, 10f, 0f), false)), null, 50f, 1000f, 1, "LINE"))
        val f = File.createTempFile("laser", ".gcode")
        try {
            LaserGen.generate(ops, st, f)
            val t = f.readText()
            assertTrue(t.contains("M4 I S0"))
            assertTrue(t.contains("M5 I"))
            assertTrue(t.contains("S128") || t.contains("S127"))
        } finally {
            f.delete()
        }
    }

    @Test
    fun raster_thresholdBuildsRows() {
        val st = LaserSettings()
        st.rasterMode = RasterMode.THRESHOLD
        st.imageWmm = 10f
        st.lineIntervalMm = 1f
        val g = GrayImage(2, 2, byteArrayOf(0, 0, 255.toByte(), 255.toByte()))
        val r = LRaster.build(g, st, ArrayList())
        assertEquals(10, r.cols)
        assertEquals(10, r.rows)
        assertTrue((r.level[0].toInt() and 0xFF) == 255)
        assertTrue((r.level[99].toInt() and 0xFF) == 0)
    }

    @Test
    fun fill_gcodeHasOverscanAndRows() {
        val st = LaserSettings()
        st.lineIntervalMm = 1f
        val ops = listOf(LaserOp(LaserOp.FILL, listOf(LGeo.rect(0f, 0f, 10f, 5f)), null, 30f, 3000f, 1, "FILL"))
        val r = LaserGen.generate(ops, st, null)
        assertTrue(r.lines > 20)
        assertFalse(r.preview.n == 0)
    }

    @Test
    fun overrides_scaleFeedAndPower() {
        val out = LGcode.overrides("G1 X1 Y1 S500 F1000\n", 50, 50)
        assertTrue(out.contains("S250"))
        assertTrue(out.contains("F500"))
    }

    @Test
    fun plan_shapeProducesCutOp() {
        val st = LaserSettings()
        st.source = LaserSource.SHAPE
        st.mode = LaserMode.CUT
        val ops = LaserPlan.ops(st, LaserInput(), ArrayList())
        assertEquals(1, ops.size)
        assertEquals(LaserOp.CUT, ops[0].kind)
    }

    @Test
    fun plan_testGridHasCells() {
        val st = LaserSettings()
        st.source = LaserSource.TEST
        st.testCols = 3
        st.testRows = 2
        val ops = LaserPlan.ops(st, LaserInput(), ArrayList())
        assertEquals(1 + 6, ops.size)
    }
}
