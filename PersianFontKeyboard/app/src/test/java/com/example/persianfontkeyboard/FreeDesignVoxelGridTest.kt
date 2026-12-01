package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** قلم وکسل: خانه‌های شبکه باید هم‌اندازه، بدون تکرار و لبه‌به‌لبه (بی‌شکاف) باشند. */
class FreeDesignVoxelGridTest {

    private fun cellsOf(xs: FloatArray, ys: FloatArray, c: Float) =
        FreeDesignVoxelGrid.cells(xs, ys, xs.size, c)

    /** هر دو خانهٔ پشت‌سرهم باید دقیقاً یک خانه (نه قطری، نه پرش) از هم فاصله داشته باشند. */
    private fun assertEdgeConnected(cells: IntArray) {
        var i = 2
        while (i + 1 < cells.size) {
            val dx = Math.abs(cells[i] - cells[i - 2])
            val dy = Math.abs(cells[i + 1] - cells[i - 1])
            assertEquals("خانهٔ ${i / 2} با قبلی لبه‌به‌لبه نیست", 1, dx + dy)
            i += 2
        }
    }

    /** کل مجموعهٔ خانه‌ها باید یک تکهٔ ۴-همسایه باشد (برای مسیرهایی که از خودشان رد می‌شوند هم). */
    private fun assertSingleComponent(cells: IntArray) {
        val left = HashSet<Pair<Int, Int>>()
        var i = 0
        while (i + 1 < cells.size) {
            left.add(cells[i] to cells[i + 1])
            i += 2
        }
        if (left.isEmpty()) return
        val stack = ArrayList<Pair<Int, Int>>()
        val first = left.first()
        left.remove(first)
        stack.add(first)
        while (stack.isNotEmpty()) {
            val (x, y) = stack.removeAt(stack.size - 1)
            for (q in listOf(x + 1 to y, x - 1 to y, x to y + 1, x to y - 1)) {
                if (left.remove(q)) stack.add(q)
            }
        }
        assertTrue("خانه‌ها چند تکه شده‌اند (شکاف)", left.isEmpty())
    }

    @Test
    fun singlePointGivesOneCell() {
        val cells = cellsOf(floatArrayOf(25f), floatArrayOf(13f), 10f)
        assertEquals(listOf(2, 1), cells.toList())
    }

    @Test
    fun emptyOrInvalidGivesNoCells() {
        assertEquals(0, FreeDesignVoxelGrid.cells(FloatArray(0), FloatArray(0), 0, 10f).size)
        assertEquals(0, cellsOf(floatArrayOf(Float.NaN), floatArrayOf(1f), 10f).size)
        assertEquals(0, cellsOf(floatArrayOf(1f), floatArrayOf(1f), 0f).size)
    }

    @Test
    fun nanPointsAreSkipped() {
        val cells = cellsOf(floatArrayOf(5f, Float.NaN, 45f), floatArrayOf(5f, 5f, 5f), 10f)
        assertEquals(listOf(0, 0, 1, 0, 2, 0, 3, 0, 4, 0), cells.toList())
    }

    @Test
    fun horizontalLineFillsEveryCellWithoutGap() {
        // یک جهش بلند (۱۰۰ پیکسل) نباید خانه‌ای جا بیندازد
        val cells = cellsOf(floatArrayOf(5f, 105f), floatArrayOf(5f, 5f), 10f)
        assertEquals(11, cells.size / 2)
        assertEdgeConnected(cells)
    }

    @Test
    fun noDuplicateCellsWhenPathRetraces() {
        val cells = cellsOf(floatArrayOf(5f, 55f, 5f), floatArrayOf(5f, 5f, 5f), 10f)
        val keys = HashSet<Pair<Int, Int>>()
        var i = 0
        while (i + 1 < cells.size) {
            assertTrue("خانهٔ تکراری", keys.add(cells[i] to cells[i + 1]))
            i += 2
        }
    }

    @Test
    fun diagonalPathIsEdgeConnected() {
        val xs = FloatArray(40) { 3f + it * 7f }
        val ys = FloatArray(40) { 3f + it * 7f }
        val cells = cellsOf(xs, ys, 10f)
        assertTrue(cells.size / 2 > 20)
        assertEdgeConnected(cells)
    }

    @Test
    fun curvedPathIsEdgeConnected() {
        val xs = FloatArray(120) { 10f + it * 3f }
        val ys = FloatArray(120) { 100f + 60f * Math.sin(it / 9.0).toFloat() }
        assertEdgeConnected(cellsOf(xs, ys, 12f))
    }

    @Test
    fun selfCrossingPathStaysOnePiece() {
        // مارپیچ/هشتی که چند بار از خانه‌های قبلی می‌گذرد: خانهٔ میانیِ تکراری حذف می‌شود ولی شکافی نمی‌ماند
        val xs = FloatArray(300) { 200f + 150f * Math.sin(it / 10.0).toFloat() * Math.cos(it / 30.0).toFloat() }
        val ys = FloatArray(300) { 200f + 120f * Math.sin(it / 10.0).toFloat() * Math.sin(it / 30.0).toFloat() }
        assertSingleComponent(cellsOf(xs, ys, 12f))
    }

    @Test
    fun randomJumpyPathsStayOnePiece() {
        val rnd = java.util.Random(7)
        repeat(200) {
            val n = 1 + rnd.nextInt(40)
            val xs = FloatArray(n) { -200f + rnd.nextFloat() * 600f }
            val ys = FloatArray(n) { -200f + rnd.nextFloat() * 600f }
            assertSingleComponent(cellsOf(xs, ys, floatArrayOf(6f, 9f, 27f, 40f)[rnd.nextInt(4)]))
        }
    }

    @Test
    fun negativeCoordinatesUseFloorNotTruncation() {
        val cells = cellsOf(floatArrayOf(-1f), floatArrayOf(-11f), 10f)
        assertEquals(listOf(-1, -2), cells.toList())
    }

    @Test
    fun cellSizeGrowsOnlyForVeryLongPaths() {
        assertEquals(27f, FreeDesignVoxelGrid.cellSize(30f, 500f), 0.001f)
        assertEquals(6f, FreeDesignVoxelGrid.cellSize(2f, 100f), 0.001f)
        assertEquals(20f, FreeDesignVoxelGrid.cellSize(10f, 6000f), 0.001f)
    }
}
