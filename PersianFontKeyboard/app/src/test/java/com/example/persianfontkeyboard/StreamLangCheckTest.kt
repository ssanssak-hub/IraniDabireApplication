package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLangCheckTest {

    private fun v(model: String, lang: String) = StreamLangCheck.check(model, lang).verdict

    @Test
    fun languageCodesAreReadFromModelNames() {
        assertEquals(setOf("en", "fa"), StreamLangCheck.langsFromModelId("en-fa.tzf"))
        assertEquals(setOf("en"), StreamLangCheck.langsFromModelId("sherpa:zipformer-en-2023"))
        assertTrue(StreamLangCheck.langsFromModelId("small-model").isEmpty())
    }

    @Test
    fun matchingLanguageIsOk() {
        assertEquals(StreamLangCheck.Verdict.OK, v("en-fa.tzf", "fa"))
        assertEquals(StreamLangCheck.Verdict.OK, v("sherpa:zipformer-ar-small", "ar-SA"))
        assertEquals(StreamLangCheck.Verdict.OK, v("sherpa:zipformer-fa", "prs"))
    }

    @Test
    fun differentLanguageIsMismatch() {
        val r = StreamLangCheck.check("sherpa:zipformer-en-2023", "fa")
        assertEquals(StreamLangCheck.Verdict.MISMATCH, r.verdict)
        assertEquals(setOf("en"), r.modelLangs)
        assertEquals("fa", r.expected)
    }

    @Test
    fun multilingualModelsNeverWarn() {
        assertEquals(StreamLangCheck.Verdict.OK, v("whisper-small", "fa"))
        assertEquals(StreamLangCheck.Verdict.OK, v("http:openai", "ar"))
        assertTrue(StreamLangCheck.isMultilingual("sherpa:sense-voice-zh-en"))
    }

    @Test
    fun unsureCasesDoNotWarn() {
        assertEquals(StreamLangCheck.Verdict.UNKNOWN, v("", "fa"))
        assertEquals(StreamLangCheck.Verdict.UNKNOWN, v("sherpa:zipformer-en", "auto"))
        assertEquals(StreamLangCheck.Verdict.UNKNOWN, v("vosk-model-small-en-us-0.15", "fa"))
        assertEquals(StreamLangCheck.Verdict.UNKNOWN, v("mystery-model", "fa"))
    }

    @Test
    fun normalizeLang() {
        assertEquals("", StreamLangCheck.normalizeLang("auto"))
        assertEquals("", StreamLangCheck.normalizeLang(" "))
        assertEquals("ar", StreamLangCheck.normalizeLang("AR_sa"))
        assertEquals("fa", StreamLangCheck.normalizeLang("prs"))
        assertFalse(StreamLangCheck.normalizeLang("fa-IR").contains('-'))
    }
}
