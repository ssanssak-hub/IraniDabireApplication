package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AiEvalTest {
    @Test fun evalSet() {
        assertEquals("", 50, AiEval.cases.size)
        assertEquals("", "pdf", AiEval.label("<think>\nquiz\n</think>\nPDF"))
        assertEquals("", "null", AiEval.label("pdf or export").toString())
    }

    @Test fun strictJson() {
        val ids = setOf("farsi")
        assertEquals("", "farsi", AiEval.commandId("{\"command\":\"farsi\"}", ids))
        assertEquals("", "null", AiEval.commandId("حتماً {\"command\":\"farsi\"}", ids).toString())
        assertEquals("", "null", AiEval.commandId("{\"command\":\"rm\"}", ids).toString())
    }
}
