package com.example.persianfontkeyboard.wordgame.learn

import com.example.persianfontkeyboard.assistant.DabirehBridgeParse
import com.example.persianfontkeyboard.assistant.DabirehBridgeParse.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DabirehWordsTest {
    private fun keys(s: String) = DabirehCore.persianToKeys(s)

    @Test fun listedWords() {
        listOf(
            "خواجه" to "xajI", "سیاوش" to "siyaVAo", "سیاست" to "siyasAt", "سیاه" to "siyah", "سؤال" to "sUal", "سوال" to "sUal",
            "مؤثر" to "mUAsIr", "تعیین" to "tAPyin", "تَعیین" to "tAPyin", "پاییز" to "payiz", "کوی" to "kuy", "جوی" to "juy",
            "رویِ" to "ruyI", "روی" to "ruyI", "خوی" to "xUy", "خود" to "xUd", "پهلوی" to "pAhlAvi", "پهلویِ" to "pAhluyP"
        ).forEach { (fa, k) -> assertEquals(fa, k, keys(fa)) }
    }

    @Test fun userChoosesHomograph() {
        DabirehWords.choice = mapOf("خود" to 1, "روی" to 1, "خوی" to 1)
        try {
            assertEquals("xud", keys("خود")); assertEquals("ruy", keys("روی")); assertEquals("xuy", keys("خوی"))
        } finally { DabirehWords.choice = emptyMap() }
    }

    @Test fun spacedYeWithOrWithoutKasraIsTheSame() {
        assertEquals(keys("خانه ی ما"), keys("خانه یِ ما"))
        assertEquals("xanIP ma", keys("خانه یِ ما"))
    }

    @Test fun doubleYeShownAsOneButListedWordsKept() {
        assertEquals("تغییر تعیین پاییز زیبایی", DabirehCore.persianShown("تغییر تعیین پاییز زیبایی"))
        assertEquals("سیاه", DabirehCore.persianShown("سییاه"))
        assertEquals("zibayi", keys("زیبایی"))
    }

    @Test fun assistantCommands() {
        assertEquals(listOf(Action.Convert("خواب", listOf("IRANI", "LATIN", "AVESTAN"))),
            DabirehBridgeParse.parse("خواب را به دبیره ایرانی، لاتین و اوستایی بنویس"))
        assertEquals(listOf(Action.OpenTable("AVESTAN")), DabirehBridgeParse.parse("جدول آموزشی دبیره اوستایی را باز کن"))
        assertEquals(listOf(Action.OpenConverter("سیاوش")), DabirehBridgeParse.parse("«سیاوش» را در مبدل خط به خط باز کن"))
        assertEquals(2, DabirehBridgeParse.parse("خرد را به لاتین بنویس و بعد آن را به پهلوی بنویس")?.size)
        assertNull(DabirehBridgeParse.parse("هوا چطور است"))
        assertNull(DabirehBridgeParse.parse("سلام را به پهلوی بنویس"))
    }

    @Test fun neighboursChooseTheHomograph() {
        assertEquals("xUy", keys("شهر خوی").substringAfter(' '))
        assertEquals("ruy", keys("فلز روی").substringAfter(' '))
        assertEquals(listOf(1, 0), DabirehWords.resolve(listOf("خوی", "و", "و", "و", "خوی"), mapOf(0 to 1)).filterNotNull().map { it.option })
    }

    @Test fun quizAnswersMatchTheGuess() {
        DabirehWords.quiz.forEach { q ->
            val words = DabirehCore.faWord.findAll(q.sentence).map { it.value }.toList()
            val pick = DabirehWords.resolve(words).filterNotNull().first()
            if (pick.sure && pick.word != "خود") assertEquals(q.sentence, q.answer, pick.option)
        }
    }

    @Test fun csvRoundTripSkipsBadRows() {
        val words = listOf("خواجه" to "xajI", "خوی" to "xuy")
        assertEquals(words, DabirehCsv.read(DabirehCsv.write(words)).words)
        assertEquals(1, DabirehCsv.read("abc,def").skipped)
    }
}
