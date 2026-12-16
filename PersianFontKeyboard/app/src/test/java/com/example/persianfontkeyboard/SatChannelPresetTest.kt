package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatChannelPresetTest {
    @Test fun roundTrip() {
        val m = mapOf(
            "alarabiya" to SatChannelPreset("dub", "ar", "fa"),
            "bbc" to SatChannelPreset("subtitle")
        )
        val back = SatChannelPresetCodec.decode(SatChannelPresetCodec.encode(m))
        assertEquals(m, back)
    }

    @Test fun invalidEntriesAreDropped() {
        val back = SatChannelPresetCodec.decode("""{"a":{"m":"bogus"},"b":{"m":"learn","f":"en"},"c":5}""")
        assertEquals(setOf("b"), back.keys)
        assertEquals("en", back["b"]!!.from)
        assertEquals("", back["b"]!!.to)
        assertTrue(SatChannelPresetCodec.decode("garbage").isEmpty())
        assertTrue(SatChannelPresetCodec.decode(null).isEmpty())
    }

    @Test fun modesMatchSettingsPresets() {
        assertTrue(SatChannelPresetCodec.isValidMode("dub"))
        assertFalse(SatChannelPresetCodec.isValidMode(""))
        assertEquals(listOf("off", "subtitle", "dub", "learn"), SatChannelPresetCodec.modes)
    }
}
