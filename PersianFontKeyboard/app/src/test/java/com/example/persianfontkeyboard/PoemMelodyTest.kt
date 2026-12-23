package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class PoemMelodyTest {
    @Test fun longSyllables() {
        assertEquals(listOf(true), PoemMelody.syllables("ما"))
        assertEquals(listOf(false), PoemMelody.syllables("دل"))
        assertEquals(0, PoemMelody.syllables("  ، ").size)
    }
}
