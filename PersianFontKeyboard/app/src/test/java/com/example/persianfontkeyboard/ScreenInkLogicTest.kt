package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.handwriting.ScreenInkLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenInkLogicTest {

    @Test
    fun alwaysBestPrefersSureMatchThenRecognizedText() {
        val mode = ScreenInkLogic.MODE_ALWAYS_BEST
        assertEquals("آب", ScreenInkLogic.pick(mode, 80, listOf("اب"), listOf("آب" to 0.9f)))
        assertEquals("سلام", ScreenInkLogic.pick(mode, 80, listOf("سلام"), listOf("سال" to 0.35f)))
        assertEquals("سال", ScreenInkLogic.pick(mode, 80, emptyList(), listOf("سال" to 0.35f)))
        assertNull(ScreenInkLogic.pick(mode, 80, emptyList(), emptyList()))
    }

    @Test
    fun otherModesRespectUserSetting() {
        assertNull(ScreenInkLogic.pick(ScreenInkLogic.MODE_ASK, 50, listOf("a"), listOf("b" to 0.99f)))
        assertNull(ScreenInkLogic.pick(ScreenInkLogic.MODE_AUTO_IF_SURE, 80, listOf("a"), listOf("b" to 0.5f)))
        assertEquals("b", ScreenInkLogic.pick(ScreenInkLogic.MODE_AUTO_IF_SURE, 50, listOf("a"), listOf("b" to 0.5f)))
    }

    @Test
    fun spaceOnlyBetweenWords() {
        assertTrue(ScreenInkLogic.needsSpace("سلام", 4))
        assertTrue(ScreenInkLogic.needsSpace("a.", 2))
        assertFalse(ScreenInkLogic.needsSpace("", 0))
        assertFalse(ScreenInkLogic.needsSpace("a ", 2))
        assertFalse(ScreenInkLogic.needsSpace("(", 1))
    }

    @Test
    fun restoreUndoesAnInsert() {
        for ((before, after) in listOf("ab" to "ab cd", "hello" to "heXllo", "one two" to "one 2", "" to "x", "aa" to "aaa")) {
            val r = ScreenInkLogic.restore(before, after)
            assertEquals(before, after.substring(0, r.start) + r.text + after.substring(r.end))
        }
    }
}

class ScreenInkGesturesTest {

    private fun line(vararg v: Int) = FloatArray(v.size) { v[it].toFloat() }

    @Test
    fun scribbleNeedsRepeatedHorizontalReversals() {
        val g = com.example.persianfontkeyboard.handwriting.ScreenInkGestures
        assertTrue(g.isScribble(line(0, 0, 100, 2, 0, 4, 100, 6, 0, 8, 100, 10), 48f))
        // دندانه‌ها: بالا و پایین، ولی همیشه رو به جلو
        assertFalse(g.isScribble(line(100, 0, 80, 20, 60, 0, 40, 20, 20, 0, 0, 20), 48f))
        assertFalse(g.isScribble(line(0, 0, 100, 0, 0, 0, 100, 0, 50, 0), 48f))
    }

    @Test
    fun wordStartRemovesLastWord() {
        val g = com.example.persianfontkeyboard.handwriting.ScreenInkGestures
        assertEquals(4, g.wordStart("one two ", 8))
        assertEquals(0, g.wordStart("one", 3))
        assertEquals(0, g.wordStart("", 0))
    }

    @Test
    fun shapeIgnoresSizeButNotDotPlace() {
        val g = com.example.persianfontkeyboard.handwriting.ScreenInkGestures
        val below = g.feature(listOf(line(0, 10, 50, 10, 100, 10), line(50, 40)))
        val bigger = g.feature(listOf(line(0, 20, 100, 20, 200, 20), line(100, 80)))
        val above = g.feature(listOf(line(0, 40, 50, 40, 100, 40), line(50, 10)))
        assertTrue(g.distance(below, bigger) < 0.02f)
        assertTrue(g.distance(below, above) > g.SAME_SHAPE)
    }
}

class ScreenInkEditingTest {

    private val e = com.example.persianfontkeyboard.handwriting.ScreenInkEditing

    @Test
    fun farStrokeStartsNewWord() {
        val old = floatArrayOf(300f, 100f, 400f, 150f)
        assertTrue(e.isSeparate(old, floatArrayOf(100f, 100f, 180f, 150f), 80f, 110f))
        assertFalse(e.isSeparate(old, floatArrayOf(260f, 100f, 290f, 150f), 80f, 110f))
    }

    @Test
    fun circleAndReturnGestures() {
        val circle = FloatArray(82) { i ->
            val a = 2 * Math.PI * (i / 2) / 40
            if (i % 2 == 0) (100 + 80 * Math.cos(a)).toFloat() else (100 + 30 * Math.sin(a)).toFloat()
        }
        assertTrue(e.isCircle(circle, 60f))
        assertFalse(e.isCircle(floatArrayOf(0f, 0f, 20f, 0f, 40f, 0f, 60f, 0f, 80f, 0f, 90f, 0f, 95f, 0f, 100f, 0f), 60f))
        val enter = floatArrayOf(200f, 0f, 200f, 50f, 200f, 100f, 100f, 100f, 0f, 100f)
        assertTrue(e.isReturn(enter, 60f))
        assertFalse(e.isReturn(floatArrayOf(200f, 0f, 150f, 50f, 100f, 100f, 50f, 150f), 60f))
    }

    @Test
    fun predictsFromHistoryAndText() {
        assertEquals("b", e.predict(mapOf("b" to 3, "c" to 1), "a", "a c a c").first())
        assertEquals(listOf("c"), e.predict(emptyMap(), "a", "a c."))
        assertEquals("hi", e.lastWord("say hi. "))
    }
}
