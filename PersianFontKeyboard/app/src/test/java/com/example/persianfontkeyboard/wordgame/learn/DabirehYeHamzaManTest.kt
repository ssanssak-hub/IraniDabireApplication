package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Test

class DabirehYeHamzaManTest {
    private fun k(fa: String) = DabirehCore.persianToKeys(fa)

    @Test fun yeAfterVowelIsDropped() {
        assertEquals("xUdaP ma", k("خُدای ما"))
        assertEquals("xUdaP", k("خُدایِ"))
        assertEquals("xodā-ye", DabirehCore.keysToLatin(k("خُدایِ")))
        assertEquals("kuy", k("کوی"))
        assertEquals(false, k("کوی ما").startsWith("kuP"))
        assertEquals(false, k("چای را").startsWith("caP"))
        assertEquals("caP", k("چای سرد").substringBefore(' '))
    }

    @Test fun finalKasraIsP() {
        assertEquals("ktabP", k("کتابِ"))
        assertEquals("sAGP", k("سَگِ"))
        assertEquals("xanIP", k("خانهِ"))
    }

    @Test fun hamzaIsP() {
        val keys = k("جُزء")
        assertEquals("jUzP", keys)
        assertEquals("joz’", DabirehCore.latinFor(keys, "جُزء"))
        assertEquals(true, k("رئیس").contains('P'))
        assertEquals(true, DabirehCore.persianToKeys(DabirehCore.normalizePersian("رئیس", keepHamza = true)).contains('P'))
    }

    @Test fun manSuffix() {
        DabirehCore.manSuffix = true
        try {
            assertEquals("sAxtIman", k("سَختمان"))
            assertEquals("emān", DabirehCore.keysToLatin(k("سَختمان")).takeLast(4))
            assertEquals("zAman", k("زَمان"))
        } finally { DabirehCore.manSuffix = false }
        assertEquals("sAxtman", k("سَختمان"))
    }
}

class DabirehPPositionTest {
    private fun conv(s: String) = DabirehCore.convertText(s, true) { it }

    @Test fun positionOfP() {
        assertEquals("Ab", DabirehCore.latinToKeys("’ab"))
        assertEquals("sAPd", DabirehCore.latinToKeys("sa’d"))
        assertEquals("saAt", DabirehCore.latinToKeys("sā’at"))
        assertEquals(false, DabirehCore.persianToKeys("ئیلام").startsWith("P"))
        assertEquals("jUzP", DabirehCore.persianToKeys("جُزء"))
        assertEquals("P", DabirehCore.persianToKeys("و"))
    }

    @Test fun vavChoice() {
        assertEquals("gaz P gUl", DabirehCore.latinToKeys("gāz va gol"))
        assertEquals("va", DabirehCore.keysToLatin("P"))
        DabirehCore.vavAsO = true
        try { assertEquals("o", DabirehCore.keysToLatin("P")) } finally { DabirehCore.vavAsO = false }
        assertEquals("و", DabirehCore.keysToPersian("P"))
    }

    @Test fun mixedTextUsesConverterRules() {
        assertEquals("xUdaP ma", conv("خُدای ما"))
        assertEquals("ktabP، mAn.", conv("کتابِ، مَن."))
        assertEquals("ktab P", conv("کتاب و"))
        assertEquals("kItabP", conv("ketāb-e"))
    }
}

class DabirehPunctuationAndListsTest {
    @Test fun punctuationDoesNotBreakRules() {
        assertEquals("ktabP, mAn.", DabirehCore.persianToKeys("کتابِ، مَن."))
        assertEquals("xanI.", DabirehCore.persianToKeys("خانه."))
        assertEquals("ktāb-e, man.", DabirehCore.keysToLatin("ktabP, mAn."))
        assertEquals("ktabP, mAn.", DabirehCore.latinToKeys("ketāb-e, man.").replace("kI", "k"))
    }

    @Test fun exceptionListsMatchAllSpellings() {
        assertEquals(false, DabirehCore.markYe(DabirehCore.normalizePersian("صفوی ما", keepHamza = true)).contains(DabirehCore.YE))
        DabirehCore.manSuffix = true
        try {
            assertEquals(false, DabirehCore.persianToKeys("رحمان").contains("I"))
            DabirehCore.setRuleLists(DabirehCore.defaultNotMan + "کتابمان", DabirehCore.defaultKeepYe + "جای")
            assertEquals("ktabman", DabirehCore.persianToKeys("کتابمان"))
            assertEquals("jay ma", DabirehCore.persianToKeys("جای ما"))
        } finally {
            DabirehCore.manSuffix = false
            DabirehCore.setRuleLists(DabirehCore.defaultNotMan, DabirehCore.defaultKeepYe)
        }
    }
}
