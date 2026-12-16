package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SatLangCheckTest {

    private fun v(model: String, lang: String) = SatLangCheck.check(model, lang).verdict

    @Test
    fun languageCodesAreReadFromModelNames() {
        assertEquals(setOf("en", "fa"), SatLangCheck.langsFromModelId("en-fa.tzf"))
        assertEquals(setOf("en"), SatLangCheck.langsFromModelId("sherpa:zipformer-en-2023"))
        assertTrue(SatLangCheck.langsFromModelId("small-model").isEmpty())
    }

    @Test
    fun matchingLanguageIsOk() {
        assertEquals(SatLangCheck.Verdict.OK, v("en-fa.tzf", "fa"))
        assertEquals(SatLangCheck.Verdict.OK, v("sherpa:zipformer-ar-small", "ar-SA"))
        assertEquals(SatLangCheck.Verdict.OK, v("sherpa:zipformer-fa", "prs"))
    }

    @Test
    fun differentLanguageIsMismatch() {
        val r = SatLangCheck.check("sherpa:zipformer-en-2023", "fa")
        assertEquals(SatLangCheck.Verdict.MISMATCH, r.verdict)
        assertEquals(setOf("en"), r.modelLangs)
        assertEquals("fa", r.expected)
    }

    @Test
    fun multilingualModelsNeverWarn() {
        assertEquals(SatLangCheck.Verdict.OK, v("whisper-small", "fa"))
        assertEquals(SatLangCheck.Verdict.OK, v("http:openai", "ar"))
        assertTrue(SatLangCheck.isMultilingual("sherpa:sense-voice-zh-en"))
    }

    @Test
    fun unsureCasesDoNotWarn() {
        assertEquals(SatLangCheck.Verdict.UNKNOWN, v("", "fa"))
        assertEquals(SatLangCheck.Verdict.UNKNOWN, v("sherpa:zipformer-en", "auto"))
        assertEquals(SatLangCheck.Verdict.UNKNOWN, v("vosk-model-small-en-us-0.15", "fa"))
        assertEquals(SatLangCheck.Verdict.UNKNOWN, v("mystery-model", "fa"))
    }

    @Test
    fun normalizeLang() {
        assertEquals("", SatLangCheck.normalizeLang("auto"))
        assertEquals("", SatLangCheck.normalizeLang(" "))
        assertEquals("ar", SatLangCheck.normalizeLang("AR_sa"))
        assertEquals("fa", SatLangCheck.normalizeLang("prs"))
        assertFalse(SatLangCheck.normalizeLang("fa-IR").contains('-'))
    }
}
