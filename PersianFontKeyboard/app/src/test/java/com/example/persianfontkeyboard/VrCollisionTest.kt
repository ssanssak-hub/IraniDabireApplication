package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrCharacters
import org.junit.Assert.assertEquals
import org.junit.Test

class VrCollisionTest {
    private val people = listOf(floatArrayOf(0f, 0f))

    @Test fun pushesToEdge() {
        assertEquals(VrCharacters.BODY_RADIUS, VrCharacters.pushOutOfPeople(0.1f, 0f, people)[0], 1e-4f)
        assertEquals(VrCharacters.BODY_RADIUS, VrCharacters.pushOutOfPeople(0f, 0f, people)[0], 1e-4f)
        assertEquals(2f, VrCharacters.pushOutOfPeople(2f, 0f, people)[0], 0f)
    }

    @Test fun walkersStayInHall() {
        for (s in 0..600) assert(kotlin.math.abs(VrCharacters.walker(s % 2, s.toFloat())[1]) <= 7.001f)
    }
}
