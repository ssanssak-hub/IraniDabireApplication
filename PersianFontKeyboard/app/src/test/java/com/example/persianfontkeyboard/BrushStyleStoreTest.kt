package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** سبک ذخیره‌شده فقط ظاهر را می‌برد؛ متن، اندازه، جا و چرخش نباید جابه‌جا شوند. */
class BrushStyleStoreTest {

    private fun styled() = FreeDesignTextObject(
        id = 1L, text = "الف", x = 5f, y = 6f, scale = 2f, rotation = 45f,
        color = 0xFFAA0000.toInt(), alpha = 180, curveAngle = 25f, fxName = "NONE",
        brush = BrushTextSpec("marker", widthMul = 2f), pathKind = "hill", pathAmp = 0.8f
    )

    @Test
    fun styleJsonDropsTextSizeAndRotation() {
        val j = BrushStyleStore.styleJsonOf(styled())
        assertFalse(j.has("text"))
        assertFalse(j.has("scale"))
        assertFalse(j.has("rd"))
        assertTrue(j.has("brush"))
        assertEquals("hill", j.optString("pk"))
    }

    @Test
    fun applyCopiesLookButKeepsTextAndGeometry() {
        val saved = BrushStyleStore.Saved(1L, "test", BrushStyleStore.styleJsonOf(styled()))
        val target = FreeDesignTextObject(id = 9L, text = "ب", x = 100f, y = 200f, scale = 1f, rotation = 10f)
        BrushStyleStore.applyTo(target, saved)
        assertEquals("ب", target.text)
        assertEquals(100f, target.x, 0.001f)
        assertEquals(1f, target.scale, 0.001f)
        assertEquals(10f, target.rotation, 0.001f)
        assertEquals(0xFFAA0000.toInt(), target.color)
        assertEquals(180, target.alpha)
        assertEquals(25f, target.curveAngle, 0.001f)
        assertEquals("hill", target.pathKind)
        assertEquals(0.8f, target.pathAmp, 0.001f)
        assertNotNull(target.brush)
        assertEquals("marker", target.brush!!.penId)
        assertEquals(2f, target.brush!!.widthMul, 0.001f)
    }
}
