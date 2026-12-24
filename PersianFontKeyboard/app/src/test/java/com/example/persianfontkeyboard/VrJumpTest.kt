package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrJump
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VrJumpTest {
    @Test fun displayCaseIsSolid() {
        val p = com.example.persianfontkeyboard.dictionary.vr.VrCharacters.pushOutOfCase(1.5f, 7f)
        assertEquals(1.4f, p[0], 0f)
    }

    @Test fun jumpStartsAndEndsOnFloor() {
        assertEquals(0f, VrJump.height(0f), 0f)
        assertEquals(0f, VrJump.height(VrJump.SECONDS), 0f)
        assertTrue(VrJump.height(VrJump.SECONDS / 2) > 0.7f)
    }
}
