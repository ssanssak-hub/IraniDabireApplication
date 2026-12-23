package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTest {
    @Test fun stripsMarksAndKeepsCode() {
        val source = "## تیتر\n- **مهم** و `x`\n```kotlin\nval a = 2 * 3 ** 2\n```"
        assertEquals("تیتر\n• مهم و x\nval a = 2 * 3 ** 2", Markdown.parse(source).text)
        assertEquals("val a = 2 * 3 ** 2", Markdown.codeBlocks(source))
    }
}
