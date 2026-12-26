package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrChannelPresetTest {
    @Test fun roundTrip() {
        val m = mapOf(
            "alarabiya" to TvrChannelPreset("dub", "ar", "fa"),
            "bbc" to TvrChannelPreset("subtitle")
        )
        val back = TvrChannelPresetCodec.decode(TvrChannelPresetCodec.encode(m))
        assertEquals(m, back)
    }

    @Test fun invalidEntriesAreDropped() {
        val back = TvrChannelPresetCodec.decode("""{"a":{"m":"bogus"},"b":{"m":"learn","f":"en"},"c":5}""")
        assertEquals(setOf("b"), back.keys)
        assertEquals("en", back["b"]!!.from)
        assertEquals("", back["b"]!!.to)
        assertTrue(TvrChannelPresetCodec.decode("garbage").isEmpty())
        assertTrue(TvrChannelPresetCodec.decode(null).isEmpty())
    }

    @Test fun modesMatchSettingsPresets() {
        assertTrue(TvrChannelPresetCodec.isValidMode("dub"))
        assertFalse(TvrChannelPresetCodec.isValidMode(""))
        assertEquals(listOf("off", "subtitle", "dub", "learn"), TvrChannelPresetCodec.modes)
    }
}
