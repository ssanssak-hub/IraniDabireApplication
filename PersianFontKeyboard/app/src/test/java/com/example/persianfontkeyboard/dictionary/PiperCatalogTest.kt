package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.TinyAsrCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون بخش‌های خالصِ فهرست مدل‌ها (بدون شبکه). */
class PiperCatalogTest {

    @Test
    fun parseVoiceId_splitsLanguageSpeakerQuality() {
        assertEquals(Triple("fa_IR", "gyro", "medium"), PiperCatalog.parseVoiceId("fa_IR-gyro-medium"))
        assertEquals(Triple("en_US", "libritts-r", "high"), PiperCatalog.parseVoiceId("en_US-libritts-r-high"))
        assertEquals(Triple("xx", "only", ""), PiperCatalog.parseVoiceId("xx-only"))
    }

    @Test
    fun idFromArchive_acceptsOnlyPiperPackages() {
        assertEquals("fa_IR-gyro-medium", PiperCatalog.idFromArchive("vits-piper-fa_IR-gyro-medium.tar.bz2"))
        assertNull(PiperCatalog.idFromArchive("vits-melo-tts-zh_en.tar.bz2"))
        assertNull(PiperCatalog.idFromArchive("vits-piper-fa_IR-gyro-medium.zip"))
    }

    @Test
    fun tinyAsr_skipsNonModelFiles() {
        assertFalse(TinyAsrCatalog.isModelFile("README.md"))
        assertFalse(TinyAsrCatalog.isModelFile(".gitkeep"))
        assertTrue(TinyAsrCatalog.isModelFile("en-fa.tzf.gz"))
        assertTrue(TinyAsrCatalog.isVadName("silero_vad.onnx.gz"))
        assertFalse(TinyAsrCatalog.isVadName("uz.tzf.gz"))
    }
}
