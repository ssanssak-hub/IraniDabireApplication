package com.example.persianfontkeyboard.mediatext

import org.junit.Assert.assertTrue
import org.junit.Test

class DubDuckTest {
    @Test fun graphDucksOnlyMidBand() {
        val g = DubDuck.graph("1.000", "volume=1.000")
        assertTrue(g.contains("acrossover=split=300 3400"))
        assertTrue(g.contains("[mid][d2]sidechaincompress"))
        assertTrue(g.contains("[lo][midd][hi]amix=inputs=3"))
        assertTrue(g.endsWith("[a]"))
    }
}
