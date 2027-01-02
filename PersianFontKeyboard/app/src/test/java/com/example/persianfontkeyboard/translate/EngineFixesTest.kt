package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.mediatext.TranscriptFormats
import org.junit.Assert.*
import org.junit.Test

class EngineFixesTest {
    @Test fun glossaryMatchesWholeWords() {
        assertFalse(TranslateGlossary.termRegex("art").containsMatchIn("part"))
        assertTrue(TranslateGlossary.termRegex("کتاب").containsMatchIn("کتاب\u200cها"))
    }

    @Test fun chunkerKeepsSurrogatePairs() {
        val text = "a" + "\uD800\uDFA0".repeat(60)
        val parts = TranslateChunker.split(text, 40)
        assertTrue(parts.none { Character.isHighSurrogate(it.text.last()) })
    }

    @Test fun androidXmlQuotes() {
        val out = kotlinx.coroutines.runBlocking {
            FileTranslateFormats.translateAndroidXml("<string name=\"a\">Hi</string>") { "say \"hi\" <b a=\"1\">x</b>" }
        }
        assertEquals("<string name=\"a\">say \\\"hi\\\" <b a=\"1\">x</b></string>", out)
    }

    @Test fun speechSplitAndCues() {
        assertEquals(listOf("pi is 3.14 today."), TranscriptFormats.splitForSpeech("pi is 3.14 today.", 100))
        assertEquals("a\nb", TranscriptFormats.wrapCue("a\n\nb"))
    }
}
