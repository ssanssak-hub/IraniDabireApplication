package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * تست‌های واحد هستهٔ محاسباتی سامانه چاپگری. بدون گوشی اجرا می‌شوند:
 *   ./gradlew testDebugUnitTest
 */
class PrintCoreTest {

    // ---------------------------------------------------------------- ابزار: مکعب بسته

    private fun cubeTris(s: Float): MutableList<FloatArray> {
        val v = arrayOf(
            floatArrayOf(0f, 0f, 0f), floatArrayOf(s, 0f, 0f), floatArrayOf(s, s, 0f), floatArrayOf(0f, s, 0f),
            floatArrayOf(0f, 0f, s), floatArrayOf(s, 0f, s), floatArrayOf(s, s, s), floatArrayOf(0f, s, s)
        )
        val faces = arrayOf(
            intArrayOf(0, 3, 2), intArrayOf(0, 2, 1),   // پایین
            intArrayOf(4, 5, 6), intArrayOf(4, 6, 7),   // بالا
            intArrayOf(0, 1, 5), intArrayOf(0, 5, 4),   // جلو
            intArrayOf(3, 7, 6), intArrayOf(3, 6, 2),   // عقب
            intArrayOf(0, 4, 7), intArrayOf(0, 7, 3),   // چپ
            intArrayOf(1, 2, 6), intArrayOf(1, 6, 5)    // راست
        )
        val out = ArrayList<FloatArray>()
        for (f in faces) {
            val t = FloatArray(9)
            for (k in 0 until 3) for (c in 0 until 3) t[k * 3 + c] = v[f[k]][c]
            out.add(t)
        }
        return out
    }

    private fun meshOf(tris: List<FloatArray>): Mesh {
        val a = FloatArray(tris.size * 9)
        for ((i, t) in tris.withIndex()) System.arraycopy(t, 0, a, i * 9, 9)
        return Mesh(a, "test.stl")
    }

    // ---------------------------------------------------------------- محدودهٔ صفحه

    @Test
    fun pageRanges_basic() {
        assertEquals(listOf(0, 1, 2, 4), PageRanges.parse("1-3,5", 10))
        assertEquals((0 until 5).toList(), PageRanges.parse("", 5))
    }

    @Test
    fun pageRanges_persianDigitsAndSeparators() {
        assertEquals(listOf(0, 1, 2, 4, 6, 7), PageRanges.parse("۱-۳، ۵؛ ۷-۸", 10))
    }

    @Test
    fun pageRanges_ignoresInvalidAndOutOfRange() {
        assertEquals(listOf(1), PageRanges.parse("abc, 2, 99, 0", 5))
        assertEquals(listOf(2, 3, 4), PageRanges.parse("5-3", 5))
    }

    // ---------------------------------------------------------------- برچسب‌ها

    @Test
    fun labelSerial_padsAndCopies() {
        val l = LabelSettings()
        l.serial = true
        l.prefix = "A-"
        l.serialStart = 7
        l.serialCount = 3
        l.serialDigits = 3
        assertEquals(listOf("A-007", "A-008", "A-009"), l.items())
        l.copies = 2
        assertEquals(listOf("A-007", "A-007", "A-008", "A-008", "A-009", "A-009"), l.items())
    }

    // ---------------------------------------------------------------- تحلیل و تعمیر مش

    @Test
    fun mesh_cubeIsWatertight() {
        val r = MeshRepair.analyze(meshOf(cubeTris(10f)))
        assertTrue(r.watertight)
        assertEquals(12, r.triangles)
        assertEquals(1, r.shells)
        assertTrue(abs(r.volume - 1000.0) < 1.0)
    }

    @Test
    fun mesh_missingTriangleIsRepaired() {
        val t = cubeTris(10f)
        t.removeAt(3)
        val m = meshOf(t)
        val before = MeshRepair.analyze(m)
        assertEquals(3, before.openEdges)
        assertFalse(before.watertight)
        val res = MeshRepair.repair(m, false)
        assertTrue(res.after.watertight)
        assertEquals(0, res.after.openEdges)
    }

    @Test
    fun mesh_flippedTriangleIsRepaired() {
        val t = cubeTris(10f)
        val f = t[5]
        // دو رأس را جابه‌جا می‌کنیم تا جهت وارونه شود
        for (c in 0 until 3) { val x = f[3 + c]; f[3 + c] = f[6 + c]; f[6 + c] = x }
        val m = meshOf(t)
        assertTrue(MeshRepair.analyze(m).flippedEdges > 0)
        val res = MeshRepair.repair(m, false)
        assertTrue(res.after.watertight)
        assertTrue(res.after.volume > 990.0)
    }

    @Test
    fun mesh_invertedVolumeIsFixed() {
        val t = cubeTris(10f)
        for (f in t) for (c in 0 until 3) { val x = f[3 + c]; f[3 + c] = f[6 + c]; f[6 + c] = x }
        val res = MeshRepair.repair(meshOf(t), false)
        assertTrue(res.after.volume > 990.0)
    }

    // ---------------------------------------------------------------- اسلایسر

    private fun slice(s: Print3DSettings, size: Float, cancelled: () -> Boolean = { false }): Pair<SliceResult, File> {
        val f = File.createTempFile("slice_test", ".gcode")
        f.deleteOnExit()
        val r = Slicer3D.slice(meshOf(cubeTris(size)), s, f, { _, _, _ -> }, cancelled)
        return Pair(r, f)
    }

    @Test
    fun slicer_cubeProducesSensibleGcode() {
        val s = Print3DSettings()
        val (r, f) = slice(s, 20f)
        assertEquals(100, r.layers)
        assertTrue("فیلامنت باید مثبت باشد", r.filamentMm > 300.0)
        assertTrue("فیلامنت بیش از حد بالا است", r.filamentMm < 3400.0)
        val lines = f.readLines()
        assertTrue(lines.any { it.startsWith(";LAYER:0") })
        assertTrue(lines.count { it.startsWith("G1 X") } > 1000)
        // مدل باید وسط صفحه (۱۱۰،۱۱۰) و داخل محدودهٔ مکعب + دورخط باشد
        val xs = ArrayList<Float>()
        for (ln in lines) {
            if (!ln.startsWith("G1 X") && !ln.startsWith("G0 X")) continue
            val x = Regex("X(-?[0-9.]+)").find(ln)?.groupValues?.get(1)?.toFloatOrNull() ?: continue
            if (ln.startsWith("G1 X70") || ln.startsWith("G1 X10 ") || ln.startsWith("G1 X0 ")) continue // پرایم و پایان در G-code شروع/پایان
            xs.add(x)
        }
        assertTrue(xs.isNotEmpty())
        assertTrue("X کمینه: ${xs.min()}", xs.min() > 90f)
        assertTrue("X بیشینه: ${xs.max()}", xs.max() < 130f)
    }

    @Test
    fun slicer_noOpenLoopWarningForClosedMesh() {
        val (r, _) = slice(Print3DSettings(), 15f)
        assertFalse(r.warnings.any { it.contains("حلقهٔ باز") })
    }

    @Test
    fun slicer_cancelThrows() {
        try {
            slice(Print3DSettings(), 15f) { true }
            fail("باید SliceCancelled پرتاب می‌شد")
        } catch (_: SliceCancelled) {
        }
    }

    @Test
    fun slicer_higherInfillUsesMoreFilament() {
        val low = Print3DSettings().apply { infillPct = 10 }
        val high = Print3DSettings().apply { infillPct = 60 }
        val a = slice(low, 20f).first.filamentMm
        val b = slice(high, 20f).first.filamentMm
        assertTrue("۶۰٪ باید بیش از ۱۰٪ مصرف کند ($a / $b)", b > a * 1.2)
    }

    @Test
    fun slicer_layerStatsAreMonotonic() {
        val r = slice(Print3DSettings(), 10f).first
        for (i in 1 until r.layerSeconds.size) {
            assertTrue(r.layerSeconds[i] >= r.layerSeconds[i - 1])
            assertTrue(r.layerFilamentMm[i] >= r.layerFilamentMm[i - 1] - 1e-6)
        }
    }

    // ---------------------------------------------------------------- جهت‌یابی خودکار

    @Test
    fun autoOrient_cubeStaysACube() {
        val r = AutoOrient.best(meshOf(cubeTris(10f)), 45)
        assertEquals(12, r.mesh.count)
        assertTrue(abs(r.mesh.sizeX - 10f) < 0.01f && abs(r.mesh.sizeY - 10f) < 0.01f && abs(r.mesh.sizeZ - 10f) < 0.01f)
    }

    // ---------------------------------------------------------------- تخمین

    @Test
    fun estimator_cubeFitsBedAndHasPositiveUsage() {
        val m = meshOf(cubeTris(20f))
        val st = MeshIO.stats(m)
        assertTrue(abs(st.volumeMm3 - 8000.0) < 1.0)
        val e = Estimator3D.estimate(st, Print3DSettings())
        assertTrue(e.fitsBed)
        assertTrue(e.grams > 0.0 && e.seconds > 0.0)
    }
}
