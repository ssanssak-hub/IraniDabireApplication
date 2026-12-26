package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatToolsTest {
    private val turns = listOf("سلام" to "درود بر شما", "کتاب چیست؟" to "نوشته‌ای چند برگ")

    @Test fun searchIgnoresArabicLettersAndHalfSpace() {
        assertEquals(listOf(1), ChatTools.search(turns, "كتاب").map { it.turn })
        assertEquals(listOf(1), ChatTools.search(turns, "نوشته ای").map { it.turn })
        assertTrue(ChatTools.search(turns, "  ").isEmpty())
    }

    @Test fun transcriptHasEveryTurn() {
        val text = ChatTools.transcript("عنوان", turns)
        assertTrue(text.startsWith("عنوان"))
        assertTrue("درود بر شما" in text && "کتاب چیست؟" in text)
    }
}
