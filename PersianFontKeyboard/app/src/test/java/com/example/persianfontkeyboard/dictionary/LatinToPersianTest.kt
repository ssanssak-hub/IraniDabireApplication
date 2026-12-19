package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatinToPersianTest {

    @Test
    fun longVowelsAndDiacritics() {
        // s + a(کوتاه) + l + aa(بلند) + m
        assertEquals("س\u064Eلام", LatinToPersian.convert("salaam"))
    }

    @Test
    fun digraphs() {
        assertTrue(LatinToPersian.convert("khosh").contains("خ"))
        assertTrue(LatinToPersian.convert("shab").startsWith("ش"))
    }

    @Test
    fun keepsSpacesAndPunctuation() {
        val r = LatinToPersian.convert("ab, cd")
        assertTrue(r.contains(" "))
        assertTrue(r.contains("،"))
    }

    @Test
    fun hasLatinDetects() {
        assertTrue(LatinToPersian.hasLatin("ahura"))
        assertFalse(LatinToPersian.hasLatin("سلام"))
    }
}
