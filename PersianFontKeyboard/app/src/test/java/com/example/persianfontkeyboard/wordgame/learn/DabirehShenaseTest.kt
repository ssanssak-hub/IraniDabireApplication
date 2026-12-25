package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Test

class DabirehShenaseTest {
    private fun keys(s: String) = DabirehCore.persianToKeys(s, shenase = true)

    @Test fun knownWords() {
        assertEquals("mAn oUma KArd amAd", DabirehCore.persianToKeys("من شما کرد آمد"))
        assertEquals("card", DabirehCore.keysToLatin("KArd"))
    }

    @Test fun endings() {
        assertEquals("rAftAm", keys("رفتم"))
        assertEquals("rAftAnd", keys("رفتند"))
        assertEquals("rAftIim", keys("رفته ایم"))
        assertEquals("rAftIim", keys("رفته\u200Cایم"))
        assertEquals("bAstIAnd", keys("بسته اند"))
    }
}

class DabirehVerbsTest {
    @Test fun forms() {
        assertEquals("mirAftAm", DabirehVerbs.forms["میرفتم"])
        assertEquals("bIkUn", DabirehVerbs.forms["بکن"])
        assertEquals("bIya", DabirehVerbs.forms["بیا"])
    }
}
