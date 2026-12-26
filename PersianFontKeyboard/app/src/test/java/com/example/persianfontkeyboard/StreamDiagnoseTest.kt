package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDiagnoseTest {

    @Test
    fun severityPrefersFailOverWarnOverOk() {
        assertEquals(0, StreamDiagnoseLogic.severity(emptyList()))
        assertEquals(0, StreamDiagnoseLogic.severity(listOf(StreamDiagLevel.OK, StreamDiagLevel.INFO)))
        assertEquals(1, StreamDiagnoseLogic.severity(listOf(StreamDiagLevel.OK, StreamDiagLevel.WARN)))
        assertEquals(2, StreamDiagnoseLogic.severity(listOf(StreamDiagLevel.WARN, StreamDiagLevel.FAIL, StreamDiagLevel.OK)))
    }

    @Test
    fun formatShowsIconTitleAndIndentedDetail() {
        val text = StreamDiagnoseLogic.format(
            listOf(
                StreamDiagStep(StreamDiagLevel.OK, "first"),
                StreamDiagStep(StreamDiagLevel.FAIL, "second", "line1\nline2")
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
