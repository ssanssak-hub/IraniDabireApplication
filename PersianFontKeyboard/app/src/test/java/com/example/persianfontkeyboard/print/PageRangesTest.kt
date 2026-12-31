package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Test

class PageRangesTest {
    private fun pages(s: String) = PageRanges.parse(s, 6).map { it + 1 }

    @Test
    fun openAndPersianRanges() {
        assertEquals(listOf(4, 5, 6), pages("4-"))
        assertEquals(listOf(1, 2), pages("-2"))
        assertEquals(listOf(2, 3, 4), pages("۲ تا ۴"))
        assertEquals(listOf(5, 6), pages("۵ تا آخر"))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), pages("1-2000000000"))
    }
}
