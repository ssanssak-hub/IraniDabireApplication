package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBlocksTest {
    @Test fun splitsTextCodeAndTable() {
        val parts = ChatBlocks.split("مقدمه\n```prompt\nسلام\n```\nپایان\n|a|b|\n|1|2|")
        assertEquals(listOf(false, true, false, true), parts.map { it.isBlock })
        assertEquals("سلام", parts[1].text)
        assertEquals("prompt", parts[1].label)
    }

    @Test fun unclosedFenceStillBecomesBlock() {
        assertTrue(ChatBlocks.split("```\nx = 1").single().isBlock)
    }

    @Test fun followUpsMatchRequest() {
        assertEquals(3, ChatBlocks.followUps("این را ترجمه کن").size)
        assertTrue(ChatBlocks.followUps("این را ترجمه کن")[0].startsWith("ترجمه"))
    }
}
