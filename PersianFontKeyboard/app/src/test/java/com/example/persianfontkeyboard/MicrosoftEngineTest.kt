package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.MicrosoftEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** بخش‌های خالصِ موتور مایکروسافت: نشانی درخواست، نگاشت کد زبان و خواندن پاسخ. */
class MicrosoftEngineTest {

    @Test
    fun endpointDefaultsToOfficialServiceAndEncodesLanguages() {
        assertEquals(
            "https://api.cognitive.microsofttranslator.com/translate?api-version=3.0&textType=plain&from=en&to=zh-Hans",
            MicrosoftEngine.endpoint("", "en", "zh")
        )
    }

    @Test
    fun endpointUsesWorkerAddressWithoutDoublingTranslate() {
        val a = MicrosoftEngine.endpoint("https://w.example.workers.dev/", "fa", "en")
        val b = MicrosoftEngine.endpoint("https://w.example.workers.dev/translate", "fa", "en")
        assertEquals("https://w.example.workers.dev/translate?api-version=3.0&textType=plain&from=fa&to=en", a)
        assertEquals(a, b)
    }

    @Test
    fun languageCodesAreMapped() {
        assertEquals("nb", MicrosoftEngine.msCode("no"))
        assertEquals("fil", MicrosoftEngine.msCode("tl"))
        assertEquals("kmr", MicrosoftEngine.msCode("ku"))
        assertEquals("fa", MicrosoftEngine.msCode("fa"))
    }

    @Test
    fun parsesSuccessfulReply() {
        val body = """[{"detectedLanguage":{"language":"en","score":1.0},"translations":[{"text":" سلام ","to":"fa"}]}]"""
        assertEquals("سلام", MicrosoftEngine.parse(200, body))
    }

    @Test
    fun errorReplyBecomesIoExceptionWithServiceMessage() {
        try {
            MicrosoftEngine.parse(500, """{"error":{"code":500000,"message":"Server busy"}}""")
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Server busy"))
        }
    }
}
