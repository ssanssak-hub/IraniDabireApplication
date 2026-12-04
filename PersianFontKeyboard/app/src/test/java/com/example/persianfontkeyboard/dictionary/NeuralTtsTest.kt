package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص موتورهای عصبی گفتار (Edge / Piper / XTTS)؛ بدون شبکه و بدون اندروید. */
class NeuralTtsTest {

    @Test
    fun secGec_matchesReferenceAndIsStableWithinFiveMinutes() {
        // مقدار مرجع با پیاده‌سازی پایتونِ همان الگوریتم edge-tts محاسبه شده است
        val ref = "42301B335578FEFDAE2637DED1ABD614505D432559EC08032B82048483726AFF"
        assertEquals(ref, NeuralTts.edgeSecGec(1_700_000_000L))
        assertEquals(ref, NeuralTts.edgeSecGec(1_700_000_010L))
        assertFalse(ref == NeuralTts.edgeSecGec(1_700_000_400L))
    }

    @Test
    fun ssml_hasSignedProsodyAndEscapesText() {
        val s = NeuralTts.edgeSsml("a<b & \"c\"", "fa-IR-DilaraNeural", 0.9f, 1.0f)
        assertTrue(s.contains("name='fa-IR-DilaraNeural'"))
        assertTrue(s.contains("rate='-10%'"))
        assertTrue(s.contains("pitch='+0Hz'"))
        assertTrue(s.contains("a&lt;b &amp; &quot;c&quot;"))
    }

    @Test
    fun splitText_keepsEveryChunkWithinLimitAndLosesNothing() {
        val text = (1..300).joinToString(" ") { "کلمه$it." }
        val parts = NeuralTts.splitText(text, 200)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 200 })
        assertEquals(text.replace(" ", ""), parts.joinToString("").replace(" ", ""))
        assertTrue(NeuralTts.splitText("   ").isEmpty())
    }

    @Test
    fun jsonStr_escapesQuotesAndControlChars() {
        assertEquals("\"a\\\"b\\n\\u0001\"", NeuralTts.jsonStr("a\"b\n\u0001"))
    }

    @Test
    fun xttsUrl_getsDefaultPathOnlyWhenBareHost() {
        val bare = NeuralTts.xttsRequest("http://192.168.1.5:8020/", "سلام", "", "fa", 1f)
        assertEquals("http://192.168.1.5:8020/tts_to_audio/", bare.url.toString())
        val custom = NeuralTts.xttsRequest("http://h:1/my/tts", "x", "female", "fa", 1f)
        assertEquals("http://h:1/my/tts", custom.url.toString())
    }

    @Test
    fun piperUrl_withPlaceholderUsesGet() {
        val r = NeuralTts.piperRequest("http://h:5000/?text={text}", "a b", "", 1f)
        assertEquals("GET", r.method)
        assertEquals("http://h:5000/?text=a+b", r.url.toString())
        assertEquals("POST", NeuralTts.piperRequest("http://h:5000", "x", "Nava", 1f).method)
    }

    @Test
    fun badUrl_rejectsNonHttp() {
        assertTrue(NeuralTts.badUrl("ftp://x"))
        assertTrue(NeuralTts.badUrl(""))
        assertFalse(NeuralTts.badUrl("https://example.com"))
    }
}
