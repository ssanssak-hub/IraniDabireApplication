package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.vr.VrCharacters
import com.example.persianfontkeyboard.dictionary.vr.VrEnvelope
import com.example.persianfontkeyboard.dictionary.vr.VrFeast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VrHallFixesTest {
    @Test fun feastMiddleIsSolid() {
        val p = VrCharacters.pushOutOfFeast(VrFeast.X + 0.5f, VrFeast.Z)
        assertEquals(VrFeast.X + 0.97f, p[0], 1e-4f)
    }

    @Test fun mouthStaysClosedInSilence() {
        val samples = ShortArray(960) { if (it < 480) 0 else 10000 }
        val e = VrEnvelope.of(samples, 16000, 1)
        assertEquals(0f, e[0], 0f)
        assertTrue(e[1] > 0.9f)
    }
}
