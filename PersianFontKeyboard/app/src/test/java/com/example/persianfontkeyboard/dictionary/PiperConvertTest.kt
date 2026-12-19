package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PiperConvertTest {
    @get:Rule val tmp = TemporaryFolder()

    private val json = """
        {"audio":{"sample_rate":22050},"espeak":{"voice":"fa"},"num_speakers":1,
         "language":{"name_english":"Persian"},
         "phoneme_id_map":{"_":[0],"^":[1]," ":[3],"a":[14]}}
    """.trimIndent()

    @Test
    fun parseConfig_buildsTokensAndMeta() {
        val m = PiperConvert.parseConfig(json)
        assertEquals(22050, m.sampleRate)
        assertEquals("fa", m.espeakVoice)
        assertEquals("Persian", m.language)
        assertEquals(1, m.numSpeakers)
        val lines = m.tokens.lines()
        assertTrue(lines.contains("_ 0"))
        assertTrue(lines.contains("^ 1"))
        assertTrue(lines.contains("a 14"))
        assertTrue("the space token keeps its two spaces", lines.contains("  3"))
    }

    @Test
    fun parseConfig_rejectsNonEspeakModels() {
        try {
            PiperConvert.parseConfig("""{"phoneme_type":"text","audio":{"sample_rate":1},"espeak":{"voice":"x"},"phoneme_id_map":{}}""")
            fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun metadataBytes_isLengthDelimitedField14() {
        val b = PiperConvert.metadataBytes(listOf("comment" to "piper"))
        // 0x72 = (14 shl 3) or 2؛ بدنه: 0x0A,7,"comment",0x12,5,"piper" = 16 بایت
        assertEquals(0x72, b[0].toInt())
        assertEquals(16, b[1].toInt())
        assertEquals(18, b.size)
        assertEquals(0x0A, b[2].toInt())
        assertEquals(7, b[3].toInt())
        assertEquals("comment", String(b, 4, 7, Charsets.UTF_8))
        assertEquals(0x12, b[11].toInt())
        assertEquals("piper", String(b, 13, 5, Charsets.UTF_8))
    }

    @Test
    fun metadataBytes_usesVarintForLongValues() {
        val long = "x".repeat(200)
        val b = PiperConvert.metadataBytes(listOf("k" to long))
        // طول رکورد = 2 + 1 + 1(مقدار) + 2(طول ۲۰۰ دو بایتی) + 200 ... باید varint دوبایتی باشد
        assertEquals(0x72, b[0].toInt())
        assertTrue((b[1].toInt() and 0x80) != 0)
    }

    @Test
    fun convert_copiesModelAppendsMetadataAndWritesTokens() {
        val onnx = tmp.newFile("fa_IR-test-medium.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val js = tmp.newFile("fa_IR-test-medium.onnx.json").apply { writeText(json) }
        val data = tmp.newFolder("espeak-ng-data").also { File(it, "phontab").writeText("x") }
        val out = File(tmp.root, "out")

        assertNull(PiperConvert.convert(onnx, js, data, out))

        val converted = File(out, "fa_IR-test-medium.onnx").readBytes()
        val extra = PiperConvert.metadataBytes(PiperConvert.metadataFor(PiperConvert.parseConfig(json)))
        assertEquals(3 + extra.size, converted.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), converted.copyOfRange(0, 3))
        assertArrayEquals(extra, converted.copyOfRange(3, converted.size))
        assertTrue(File(out, "tokens.txt").readText().contains("a 14"))
        assertTrue(File(out, "espeak-ng-data/phontab").isFile)
    }
}
