package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** تنظیم خودکار اندازهٔ فونت خانه‌های جدول دبیره‌ها (بدون اندروید؛ پهنای هر نویسه = نصف اندازهٔ فونت). */
class TableFitTest {

    private val measure: (String, Float) -> Float = { t, size -> t.length * size * 0.5f }

    @Test fun textThatFitsKeepsTheBaseSize() {
        assertEquals(14f, TableFit.fitSize("abc", 100f, 14f, 6f, 4, measure), 0.001f)
    }

    @Test fun longWordShrinksUntilItFitsTheCell() {
        val word = "abcdefghij" // ۱۰ نویسه: پهنا = ۵ × اندازه
        val size = TableFit.fitSize(word, 40f, 14f, 6f, 4, measure)
        assertTrue("size=$size", size in 7.5f..8f)
        assertTrue(measure(word, size) <= 40f)
    }

    @Test fun manyWordsShrinkToStayWithinMaxLines() {
        val text = "aa bb cc dd ee ff"
        val size = TableFit.fitSize(text, 20f, 10f, 4f, 2, measure)
        val lines = TableFit.lineCount(listOf(text.split(" ")), 20f, size, measure)
        assertTrue("size=$size lines=$lines", lines <= 2)
        assertTrue("size=$size", size > 4f)
    }

    @Test fun wordWiderThanCellEvenAtMinimumGivesMinimum() {
        assertEquals(4f, TableFit.fitSize("x".repeat(100), 10f, 10f, 4f, 4, measure), 0.001f)
    }

    @Test fun ifMaxLinesIsImpossibleButWordsFitKeepTheLargestReadableSize() {
        // ۳۰ واژه در یک خط هیچ‌وقت جا نمی‌شود؛ ولی همهٔ واژه‌ها با اندازهٔ پایه جا می‌شوند، پس به کمینه نمی‌رویم
        val text = List(30) { "a" }.joinToString(" ")
        assertEquals(10f, TableFit.fitSize(text, 10f, 10f, 4f, 1, measure), 0.001f)
    }

    @Test fun blankTextAndDegenerateRanges() {
        assertEquals(10f, TableFit.fitSize("", 10f, 10f, 4f, 4, measure), 0.001f)
        assertEquals(10f, TableFit.fitSize("   ", 10f, 10f, 4f, 4, measure), 0.001f)
        assertEquals(4f, TableFit.fitSize("abc", 0f, 10f, 4f, 4, measure), 0.001f)
        assertEquals(4f, TableFit.fitSize("abc", 5f, 4f, 4f, 4, measure), 0.001f)
    }

    @Test fun eachParagraphCountsAsItsOwnLine() {
        assertEquals(3, TableFit.lineCount(listOf(listOf("aa"), listOf("bb"), listOf("cc")), 100f, 10f, measure))
    }

    @Test fun narrowerColumnNeverGetsALargerFont() {
        var prev = 0f
        for (avail in listOf(20f, 30f, 40f, 60f, 80f, 120f)) {
            val size = TableFit.fitSize("abcdefghij klmno", avail, 14f, 6f, 4, measure)
            assertTrue("avail=$avail size=$size prev=$prev", size >= prev)
            prev = size
        }
    }

    @Test fun sizeNeverLeavesTheAllowedRange() {
        for (avail in listOf(5f, 17f, 33f, 90f)) {
            val size = TableFit.fitSize("alpha beta gamma delta", avail, 12f, 6.5f, 3, measure)
            assertTrue("avail=$avail size=$size", size in 6.5f..12f)
        }
    }
}
