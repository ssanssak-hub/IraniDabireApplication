package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDiffTest {
    @Test fun rebuildsBothSides() {
        val old = "من به مدرسه میروم هر روز"
        val new = "من هر روز به مدرسه می‌روم."
        val parts = TextDiff.diff(old, new)!!
        assertEquals(old, parts.filter { it.kind != TextDiff.ADDED }.joinToString("") { it.text })
        assertEquals(new, parts.filter { it.kind != TextDiff.REMOVED }.joinToString("") { it.text })
    }

    @Test fun equalTextHasNoChange() {
        assertEquals(listOf(TextDiff.SAME), TextDiff.diff("سلام دنیا", "سلام دنیا")!!.map { it.kind })
    }
}
