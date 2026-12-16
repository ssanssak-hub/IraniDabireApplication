package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SatDiagnoseTest {

    @Test
    fun severityPrefersFailOverWarnOverOk() {
        assertEquals(0, SatDiagnoseLogic.severity(emptyList()))
        assertEquals(0, SatDiagnoseLogic.severity(listOf(SatDiagLevel.OK, SatDiagLevel.INFO)))
        assertEquals(1, SatDiagnoseLogic.severity(listOf(SatDiagLevel.OK, SatDiagLevel.WARN)))
        assertEquals(2, SatDiagnoseLogic.severity(listOf(SatDiagLevel.WARN, SatDiagLevel.FAIL, SatDiagLevel.OK)))
    }

    @Test
    fun formatShowsIconTitleAndIndentedDetail() {
        val text = SatDiagnoseLogic.format(
            listOf(
                SatDiagStep(SatDiagLevel.OK, "first"),
                SatDiagStep(SatDiagLevel.FAIL, "second", "line1\nline2")
            )
        )
        val lines = text.lines()
        assertEquals("✅ first", lines[0])
        assertEquals("❌ second", lines[1])
        assertEquals("    line1", lines[2])
        assertEquals("    line2", lines[3])
        assertTrue(lines.size == 4)
    }
}
