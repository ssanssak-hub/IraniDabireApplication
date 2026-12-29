package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeakingVoiceTest {
    @Test
    fun parsesCommandsOnlyOnFullMatch() {
        assertEquals(SpeakingVoice.Command.DELETE_WORD, SpeakingVoice.parse("پاک كن."))
        assertEquals(SpeakingVoice.Command.READ_SENTENCE, SpeakingVoice.parse("جمله آخر"))
        assertNull(SpeakingVoice.parse("دیروز خانه را پاک کن"))
    }

    @Test
    fun textHelpers() {
        assertEquals("دوم", SpeakingVoice.lastSentence("اول. دوم؟ "))
        assertEquals("سلام".length, SpeakingVoice.lastWordStart("سلام دنیا "))
        assertEquals(2, SpeakingVoice.wordCount(" سلام  دنیا "))
    }
}

class SpeakingVoiceEditTest {
    @Test
    fun replaceAndSpell() {
        assertEquals("علی" to "رضا", SpeakingVoice.parseReplace("علی را با رضا جایگزین کن."))
        assertNull(SpeakingVoice.parseReplace("علی آمد"))
        assertEquals("د، ر", SpeakingVoice.spell("در"))
        assertEquals(listOf("یک", "دو"), SpeakingVoice.sentences("یک. دو!"))
    }
}
