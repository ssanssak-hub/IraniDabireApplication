package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.puzzle.PuzzleModel
import com.example.persianfontkeyboard.wordgame.puzzle.PuzzleShapes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class PuzzleModelTest {

    @Test fun scrambleIsValidAndUnsolved() {
        for (m in PuzzleModel.values()) for (n in 2..12) {
            val p = m.scramble(n, Random(n.toLong()))
            assertEquals(m.count(n), p.size)
            assertTrue(m.isValid(n, p))
            assertFalse(m.isSolved(p))
        }
    }

    @Test fun outlinesArePolygonsNearTheirCell() {
        for (m in PuzzleModel.values()) for (i in 0 until m.cols(4) * m.rows(4)) {
            val o = PuzzleShapes.outline(m, i, 4)
            assertTrue(o.size >= 6 && o.size % 2 == 0)
            assertTrue(o.all { it in -.3f..1.3f })
        }
    }

    @Test fun neighbouringJigsawEdgesInterlock() {
        fun pts(i: Int, dx: Float, dy: Float) = PuzzleShapes.outline(PuzzleModel.JIGSAW, i, 3).toList().chunked(2)
            .map { (x, y) -> Math.round((x + dx) * 1000) to Math.round((y + dy) * 1000) }.toSet()
        // درز افقی مجاور و درز عمودی مجاور باید نقطه‌های مشترک فراوان (کل دندانه) داشته باشند
        assertTrue(pts(0, 0f, 0f).intersect(pts(1, 1f, 0f)).size > 10)
        assertTrue(pts(0, 0f, 0f).intersect(pts(3, 0f, 1f)).size > 10)
    }
}
