package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Test

class LaserOverrideTest {
    @Test
    fun dwellIsNotScaledAsPower() {
        assertEquals("G4 S2\nG1 X1 S50 F500\n", LGcode.overrides("G4 S2\nG1 X1 S100 F1000", 50, 50))
    }
}
