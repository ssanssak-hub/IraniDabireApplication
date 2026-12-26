package com.example.persianfontkeyboard.wordgame.learn

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DabirehCoreTest {

    @Test fun tableHasThirtySixDistinctKeys() {
        assertEquals(36, DabirehCore.letters.size)
        assertEquals(36, DabirehCore.letters.map { it.key }.toSet().size)
    }

    @Test fun autoLatinConversions() {
        assertEquals("š č ay ey ğ x ž", DabirehCore.normalizeLatin("sh ch ai ei gh kh zh"))
    }

    @Test fun autoPersianConversions() {
        assertEquals("سسسءززه", DabirehCore.normalizePersian("صثسعظضح"))
    }

    @Test fun latinToDabirehUsesSimpleForms() {
        assertEquals("gUl", DabirehCore.latinToKeys("gol"))
        assertEquals("KIy", DabirehCore.latinToKeys("cey"))
        assertEquals("gUvhAr", DabirehCore.latinToKeys("gowhar"))
    }

    @Test fun keysToLatinMatchesTheExamples() {
        assertEquals("gāv", DabirehCore.keysToLatin("gaV"))
        assertEquals("āðar", DabirehCore.keysToLatin("aZAr"))
        assertEquals("maf’ul", DabirehCore.keysToLatin("mAfPul"))
        assertEquals("del-e man", DabirehCore.keysToLatin("dIlP mAn"))
        assertEquals("gāz va gol", DabirehCore.keysToLatin("gaz P gUl"))
    }

    @Test fun latinRoundTripOverAllContent() {
        for (s in LearnContent.stages) for (w in s.words) {
            assertTrue("${w.fa} ${w.keys}", DabirehCore.usesOnly36(w.keys))
            // نگارش‌های زیباشناختی (ویره سومین) عمداً با خواندارشان فرق دارند
            if (w in LearnContent.aesthetic) continue
            assertTrue("${w.fa}: ${w.keys} vs ${w.latin}", DabirehCore.sameKeys(DabirehCore.latinToKeys(w.latin), w.keys))
        }
    }

    @Test fun backFrontAutoFix() {
        assertEquals("ɟeram", DabirehCore.fixBackFrontLatin("geram"))
        assertEquals("kor", DabirehCore.fixBackFrontLatin("cor"))
        assertEquals("kud", DabirehCore.fixBackFrontLatin("kud"))
    }

    /** ک و گ تنها پیرو مصوتِ بعدشان‌اند، نه مصوت پیشین. */
    @Test fun backFrontFollowsTheNextVowelOnly() {
        assertEquals("sIkut", DabirehCore.persianToKeys("سِکوت"))
        assertEquals("sIgu", DabirehCore.persianToKeys("سِگو"))
        assertEquals("sAkUn", DabirehCore.persianToKeys("سَکُن"))
        assertEquals("sIKI", DabirehCore.persianToKeys("سِکه"))
        assertEquals("sAG", DabirehCore.persianToKeys("سَگ"))
        assertEquals("sIkut", DabirehCore.latinToKeys(DabirehCore.fixBackFrontLatin("sekut")))
        assertEquals("kud", DabirehCore.fixBackFrontLatin("cud"))
        assertEquals("gur", DabirehCore.fixBackFrontLatin("ɟur"))
    }

    @Test fun zalRuleKeepsOnlyListedWords() {
        assertEquals("aZr", DabirehCore.persianToKeys("آذر", true))
        assertTrue(DabirehCore.persianToKeys("ذهن", true).startsWith("z"))
        assertTrue(DabirehCore.persianToKeys("ذهن", false).startsWith("Z"))
    }

    @Test fun waavMoadeleIsDropped() {
        assertEquals("xab", DabirehCore.persianToKeys("خواب"))
        assertEquals("xUd", DabirehCore.persianToKeys("خود"))
    }

    @Test fun kaelilNotBetweenVowelsOrAtEdges() {
        assertFalse(DabirehCore.persianToKeys("عمل").startsWith("P"))
    }

    @Test fun lettersQuizHasThirtySixQuestions() {
        val q = LearnQuiz.letterQuiz(QuizConfig(), Random(1))
        assertEquals(36, q.size)
    }

    @Test fun checkingAnswers() {
        val cfg = QuizConfig()
        val q = LearnQuiz.letterQuiz(QuizConfig(qScript = 0, aScript = 1), Random(2)).first()
        assertTrue(LearnQuiz.check(q, "", "", q.acceptL.first(), cfg))
        assertEquals(100, QuizResult(36, 36, cfg).percent)
        assertTrue(QuizResult(18, 36, cfg).passed)
        assertFalse(QuizResult(17, 36, cfg).passed)
    }
}
