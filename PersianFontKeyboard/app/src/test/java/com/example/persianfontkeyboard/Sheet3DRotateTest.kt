package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** چرخش «ورق» برای متنِ قلم دوبعدی: اندازهٔ جعبهٔ چرخیده (ماتریس واقعی Android لازم ندارد). */
class Sheet3DRotateTest {

    @Test
    fun identityKeepsTheBox() {
        val b = FreeDesign3DRotate.sheetBounds(FreeDesign3DRotate.identity(), 100f, 50f)
        assertEquals(200f, b[0], 0.01f)
        assertEquals(100f, b[1], 0.01f)
    }

    @Test
    fun quarterTurnInPlaneSwapsWidthAndHeight() {
        val b = FreeDesign3DRotate.sheetBounds(FreeDesign3DRotate.rotZ((Math.PI / 2).toFloat()), 100f, 50f)
        assertEquals(100f, b[0], 0.5f)
        assertEquals(200f, b[1], 0.5f)
    }

    @Test
    fun turningAroundYNarrowsTheSheet() {
        val b = FreeDesign3DRotate.sheetBounds(FreeDesign3DRotate.rotY((Math.PI / 3).toFloat()), 100f, 50f)
        assertTrue("w=${b[0]}", b[0] in 60f..150f)
        // پرسپکتیو لبهٔ نزدیک‌تر را بزرگ‌تر می‌کند، پس بلندی جعبه از ۱۰۰ به حدود ۱۲۴ می‌رسد
        assertEquals(124f, b[1], 2f)
    }

    @Test
    fun edgeOnSheetCollapses() {
        val b = FreeDesign3DRotate.sheetBounds(FreeDesign3DRotate.rotY((Math.PI / 2).toFloat()), 100f, 50f)
        assertTrue("w=${b[0]}", b[0] < 1f)
    }
}
