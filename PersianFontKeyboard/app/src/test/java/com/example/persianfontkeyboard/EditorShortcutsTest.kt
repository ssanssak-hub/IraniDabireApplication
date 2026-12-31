package com.example.persianfontkeyboard

import android.text.InputType
import android.view.KeyEvent
import com.example.persianfontkeyboard.physical.EditorAction
import com.example.persianfontkeyboard.physical.EditorShortcuts
import com.example.persianfontkeyboard.physical.PersianTargetRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorShortcutsTest {

    @Test
    fun undoRedo() {
        assertEquals(EditorAction.UNDO, EditorShortcuts.actionFor(KeyEvent.KEYCODE_Z, ctrl = true, shift = false, alt = false))
        assertEquals(EditorAction.REDO, EditorShortcuts.actionFor(KeyEvent.KEYCODE_Z, ctrl = true, shift = true, alt = false))
        assertEquals(EditorAction.REDO, EditorShortcuts.actionFor(KeyEvent.KEYCODE_Y, ctrl = true, shift = false, alt = false))
    }

    @Test
    fun plainAndAlt() {
        assertEquals(EditorAction.DELETE, EditorShortcuts.actionFor(KeyEvent.KEYCODE_DEL, false, false, false))
        assertNull(EditorShortcuts.actionFor(KeyEvent.KEYCODE_Z, false, false, false))
        assertNull(EditorShortcuts.actionFor(KeyEvent.KEYCODE_Z, true, false, true))
    }

    @Test
    fun passwordAndEmailStayLatin() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(PersianTargetRule.accepts(text))
        assertTrue(PersianTargetRule.accepts(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(PersianTargetRule.accepts(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(PersianTargetRule.accepts(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(PersianTargetRule.accepts(InputType.TYPE_CLASS_NUMBER))
    }
}
