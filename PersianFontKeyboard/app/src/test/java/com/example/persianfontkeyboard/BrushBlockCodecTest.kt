package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** رفت‌وبرگشت JSON بلوک متنِ با قلم: چرخش، منحنی، مسیر، افکت، قلم و دورخط نباید گم شوند. */
class BrushBlockCodecTest {

    private fun sample() = FreeDesignTextObject(
        id = 7L, text = "سلام", x = 10f, y = 20f, scale = 1.5f, rotation = 30f,
        color = 0xFF112233.toInt(), alpha = 200, outlineWidth = 3f, outlineColor = 0xFF445566.toInt(),
        useShadow = false, curveAngle = 40f, fxName = "NONE",
        brush = BrushTextSpec("marker", BrushTextSpec.MODE_OUTLINE, 1.8f, true),
        pathKind = "wave", pathAmp = 1.5f
    )

    @Test
    fun roundTripKeepsEveryField() {
        val back = BrushBlockCodec.fromJson(BrushBlockCodec.toJson(sample()))
        assertEquals("سلام", back.text)
        assertEquals(1.5f, back.scale, 0.001f)
        assertEquals(30f, back.rotation, 0.001f)
        assertEquals(200, back.alpha)
        assertEquals(0xFF112233.toInt(), back.color)
        assertEquals(3f, back.outlineWidth, 0.001f)
        assertFalse(back.useShadow)
        assertEquals(40f, back.curveAngle, 0.001f)
        assertEquals("wave", back.pathKind)
        assertEquals(1.5f, back.pathAmp, 0.001f)
        val b = back.brush
        assertNotNull(b)
        assertEquals("marker", b!!.penId)
        assertEquals(BrushTextSpec.MODE_OUTLINE, b.mode)
        assertEquals(1.8f, b.widthMul, 0.001f)
        assertTrue(b.under)
    }

    @Test
    fun rotationSurvivesWithoutBrush() {
        val o = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f, rotation = -25f)
        assertEquals(-25f, BrushBlockCodec.fromJson(BrushBlockCodec.toJson(o)).rotation, 0.001f)
    }

    @Test
    fun missingPathKeysMeanNoPath() {
        val o = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f)
        val back = BrushBlockCodec.fromJson(BrushBlockCodec.toJson(o))
        assertEquals("", back.pathKind)
        assertNull(back.brush)
    }

    @Test
    fun plainDetection() {
        val plain = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f)
        assertTrue(BrushBlockCodec.isPlain(plain))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(rotation = 15f)))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(curveAngle = 20f)))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(outlineWidth = 2f)))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(pathKind = "circle")))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(brush = BrushTextSpec("marker"))))
    }

    @Test
    fun narrationSurvivesRoundTrip() {
        val n = TextNarration("narr_123.m4a", 2400L, 1, 0.7f, 150L)
        val o = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f, narration = n)
        val back = BrushBlockCodec.fromJson(BrushBlockCodec.toJson(o)).narration
        assertNotNull(back)
        assertEquals("narr_123.m4a", back!!.file)
        assertEquals(2400L, back.durationMs)
        assertEquals(1, back.source)
        assertEquals(0.7f, back.volume, 0.001f)
        assertEquals(150L, back.offsetMs)
    }

    @Test
    fun noNarrationKeyMeansNoNarration() {
        val o = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f)
        assertNull(BrushBlockCodec.fromJson(BrushBlockCodec.toJson(o)).narration)
    }

    @Test
    fun textWithNarrationIsNotPlain() {
        val plain = FreeDesignTextObject(id = 1L, text = "x", x = 0f, y = 0f)
        assertTrue(BrushBlockCodec.isPlain(plain))
        assertFalse(BrushBlockCodec.isPlain(plain.copy(narration = TextNarration("narr_1.m4a", 1000L, 0))))
    }
}
