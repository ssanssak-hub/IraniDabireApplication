package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTextTest {

    private fun keys(s: String) = KeyText.split(s).filter { it.key }.map { it.text }

    @Test fun capitalKeyInParenthesesIsAKey() {
        assertEquals(listOf("Z"), keys("فقط واژه‌های زیر با حرف «ذ» (Z) نوشته می‌شوند."))
        assertEquals(listOf("P"), keys("با کئلیل (P) نوشته می‌شود."))
    }

    @Test fun lowercasePhoneticLettersStayInPhoneFont() {
        assertTrue(keys("پس از g و k فقط u، o، ow، ā می‌آید.").isEmpty())
        assertTrue(keys("حرف ۱۱ (g) و حرف ۳۱ (ɟ)").isEmpty())
    }

    @Test fun mixedCaseKeyWordIsOneKey() {
        assertEquals(listOf("xahAr"), keys("خواهر ← xahAr"))
        assertEquals(listOf("gUl"), keys("مثلاً gUl"))
    }

    @Test fun spaceSeparatedRunIsOnePiece() {
        assertEquals(listOf("gaz P gUl"), keys("نمونه: gaz P gUl"))
    }

    @Test fun caretIsAKey() {
        assertEquals(listOf("^"), keys("حرف ۳۶ (^)"))
    }

    @Test fun formatNamesAreNeverKeys() {
        assertTrue(keys("PDF و Word و Excel و CSV و JSON و SQLite").isEmpty())
    }

    @Test fun englishTextIsUntouched() {
        assertTrue(keys("Learn the Iranian script").isEmpty())
        assertEquals(1, KeyText.split("Learn the Iranian script").size)
    }

    @Test fun segmentsJoinBackToTheInput() {
        val s = "حرف «ذ» (Z) و «ک» (K) و gaz P gUl و خواب"
        assertEquals(s, KeyText.split(s).joinToString("") { it.text })
    }
}
