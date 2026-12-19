package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** تشخیص خانوادهٔ مدل (Piper، VITS، Kokoro، Matcha، Kitten) از روی محتوای پوشه. */
class TtsKindDetectTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun model(name: String, vararg files: String, dirs: List<String> = emptyList()): File {
        val d = tmp.newFolder(name)
        files.forEach { File(d, it).writeText("x") }
        dirs.forEach { File(d, it).mkdirs() }
        return d
    }

    @Test
    fun kokoro_hasVoicesBin() {
        val d = model("kokoro-en-v0_19", "model.onnx", "voices.bin", "tokens.txt", dirs = listOf("espeak-ng-data"))
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.KOKORO, f.kind)
        assertNotNull(f.voices)
        assertTrue(PiperLocal.usable(f))
    }

    @Test
    fun kitten_detectedFromName() {
        val d = model("kitten-nano-en-v0_1-fp16", "model.fp16.onnx", "voices.bin", "tokens.txt", dirs = listOf("espeak-ng-data"))
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.KITTEN, f.kind)
        assertTrue(PiperLocal.usable(f))
    }

    @Test
    fun matcha_withVocoderInsideFolder() {
        val d = model(
            "matcha-icefall-en_US-ljspeech", "model-steps-3.onnx", "hifigan_v2.onnx", "tokens.txt", "lexicon.txt",
            dirs = listOf("espeak-ng-data")
        )
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.MATCHA, f.kind)
        assertEquals("model-steps-3.onnx", f.onnx.name)
        assertEquals("hifigan_v2.onnx", f.vocoder!!.name)
        assertTrue(PiperLocal.usable(f))
    }

    @Test
    fun matcha_withoutVocoder_isNotUsableYet() {
        val d = model("matcha-icefall-zh-baker", "model-steps-3.onnx", "tokens.txt", "lexicon.txt")
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.MATCHA, f.kind)
        assertNull(f.vocoder)
        assertFalse(PiperLocal.usable(f))
    }

    @Test
    fun genericVits_withLexiconAndRuleFsts() {
        val d = model("vits-zh-aishell3", "vits-aishell3.onnx", "tokens.txt", "lexicon.txt", "phone.fst", "date.fst")
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.VITS, f.kind)
        assertNull(f.data)
        assertNotNull(f.lexicon)
        assertEquals(listOf("date.fst", "phone.fst"), f.ruleFsts.map { it.name })
        assertTrue(PiperLocal.usable(f))
    }

    @Test
    fun piper_needsEspeakData() {
        val withData = model("vits-piper-fa_IR-gyro-medium", "fa_IR-gyro-medium.onnx", "tokens.txt", dirs = listOf("espeak-ng-data"))
        assertEquals(PiperLocal.Kind.PIPER, PiperLocal.locate(withData)!!.kind)
        assertTrue(PiperLocal.usable(PiperLocal.locate(withData)))
    }

    @Test
    fun kokoroMultiLang_collectsLexiconsFstsAndDict() {
        val d = model(
            "kokoro-multi-lang-v1_1", "model.onnx", "voices.bin", "tokens.txt",
            "lexicon-us-en.txt", "lexicon-gb-en.txt", "lexicon-zh.txt", "date-zh.fst", "number-zh.fst", "phone-zh.fst",
            dirs = listOf("espeak-ng-data", "dict")
        )
        val f = PiperLocal.locate(d)!!
        assertEquals(PiperLocal.Kind.KOKORO, f.kind)
        assertNotNull(f.dictDir)
        assertEquals(3, f.ruleFsts.size)
        // us-en را نگه می‌داریم و gb-en را کنار می‌گذاریم (دوتایی دادنشان تلفظ را قاطی می‌کند)
        assertEquals(listOf("lexicon-us-en.txt", "lexicon-zh.txt"), PiperLocal.chooseLexicons(f.lexicons).map { it.name })
    }

    @Test
    fun chooseLexicons_keepsEverythingWhenNoUsEnglish() {
        val a = tmp.newFile("lexicon-gb-en.txt")
        val b = tmp.newFile("lexicon-zh.txt")
        assertEquals(listOf(a, b), PiperLocal.chooseLexicons(listOf(a, b)))
    }

    @Test
    fun vitsWithFarRules_areCollected() {
        val d = model("vits-zh-hf-fanchen-C", "model.onnx", "tokens.txt", "lexicon.txt", "rule.far", "phone.fst")
        val f = PiperLocal.locate(d)!!
        assertEquals(listOf("rule.far"), f.ruleFars.map { it.name })
        assertEquals(listOf("phone.fst"), f.ruleFsts.map { it.name })
    }

    @Test
    fun pickModel_prefersModelOnnxVariants() {
        val d = model("m", "a.onnx", "model.int8.onnx", "tokens.txt")
        assertEquals("model.int8.onnx", PiperLocal.locate(d)!!.onnx.name)
    }

    @Test
    fun usable_nullIsFalse() {
        assertFalse(PiperLocal.usable(null))
    }
}
