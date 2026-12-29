package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvrExtraToolsTest {
    @Test
    fun favoritesRoundTrip() {
        val text = TvrExtraTools.encodeFavorites(listOf("b", "a"))
        assertEquals(listOf("a", "b"), TvrExtraTools.decodeFavorites(text.replace("\n", "\r\n")))
        assertNull(TvrExtraTools.decodeFavorites("hello"))
    }
}
