package com.example.persianfontkeyboard.wordgame

import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.ScriptCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTextTest {

    @Test fun combiningMarkStaysWithItsLetter() {
        assertEquals(2, GameText.split("بَر").size)
    }

    @Test fun arabicAndPersianYehAreTheSameKey() {
        assertEquals(GameText.wordKey("علي"), GameText.wordKey("علی"))
    }

    @Test fun supplementaryCodePointsAreOneUnit() {
        // پارسی باستان (میخی) بیرون از BMP است
        val w = "\uD800\uDFA0\uD800\uDFA1"
        assertEquals(2, GameText.split(w).size)
    }

    @Test fun whitespaceIsDetected() {
        assertTrue(GameText.hasWhitespace("a b"))
        assertFalse(GameText.hasWhitespace("ab"))
    }

    @Test fun scriptProfileRejectsForeignBlock() {
        val arabic = listOf("كتاب", "قلم", "بيت", "نور", "ماه").map { GameText.split(it) }
        val profile = ScriptCompat.profile(arabic)
        assertTrue(profile.accepts(GameText.split("باب")))
        assertFalse(profile.accepts(GameText.split("abc")))
    }
}
