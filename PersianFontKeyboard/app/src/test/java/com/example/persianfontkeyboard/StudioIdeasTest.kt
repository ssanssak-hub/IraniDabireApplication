package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.stylus.StrokeStore
import com.example.persianfontkeyboard.stylus.SymmetryMode
import com.example.persianfontkeyboard.stylus.mirrorCoord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioIdeasTest {

    @Test
    fun symmetry() {
        assertEquals(0, SymmetryMode.NONE.mirrors().size)
        assertEquals(3, SymmetryMode.QUAD.mirrors().size)
        assertEquals(SymmetryMode.NONE, SymmetryMode.QUAD.next())
        assertEquals(90f, mirrorCoord(10f, 100f, true), 0f)
    }

    @Test
    fun mirroredStrokesUndoTogether() {
        val s = StrokeStore<String>()
        s.add("a")
        s.addAll(listOf("b", "c"))
        assertTrue(s.undo())
        assertEquals(listOf("a"), s.items)
        assertTrue(s.redo())
        assertEquals(listOf("a", "b", "c"), s.items)
    }

    @Test
    fun projectNamesAreSafe() {
        val n = ImageProjectNames.sanitize("../a/b:c", "x")
        assertFalse(n.contains('/') || n.startsWith("."))
        assertEquals("x", ImageProjectNames.sanitize("  ", "x"))
        assertEquals("_draft_", ImageProjectNames.sanitize("_draft", "x"))
        assertEquals("پوستر نوروز", ImageProjectNames.sanitize("پوستر نوروز", "x"))
    }
}
