package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** آزمون منطق خالص موتورهای عصبی گفتار (Edge / Piper / XTTS)؛ بدون شبکه و بدون اندروید. */
class NeuralTtsTest {

    @Test
    fun secGec_v2_matchesTokenCapturedFromRealEdge() {
        // توکن واقعی ثبت‌شده از مرورگر Edge 155 (rany2/edge-tts#492) برای بازهٔ ۵دقیقه‌ای که با ۱۷۹۱۸۸۸۰۰۰ شروع می‌شود
        val real = "492D7694A183A45E-56E821F95D4579C5B7C7E33DC7303FF379EC36D510213555BBBB9EB17EF15876"
        assertEquals(real, NeuralTts.edgeSecGec(1_791_888_000L))
        // داخل همان بازهٔ ۵دقیقه‌ای توکن ثابت است و در بازهٔ بعد عوض می‌شود
        assertEquals(real, NeuralTts.edgeSecGec(1_791_888_299L))
        assertEquals(
            "6D26B5F5B70269AD-280E82E1BBE24E4E8866E3502EB6277B9436F61ABDC1C224518A038BBD7BBDAD",
            NeuralTts.edgeSecGec(1_791_888_300L)
        )
    }

    @Test
    fun secGec_v2_matchesReferenceImplementationOnOtherTimestamps() {
        // مقادیر مرجع با پورت JS از drm.py (edge-tts 7.3.1) محاسبه شده‌اند
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            NeuralTts.edgeSecGec(1_700_000_000L)
        )
        assertEquals(
            "6520191FED5F7A66-36BF6FECA68DDC10B0395D59BDE082C649CA5136C608D320AF9D7D1FAB073A9C",
            NeuralTts.edgeSecGec(1_796_000_000L)
        )
        assertTrue(Regex("^[0-9A-F]{16}-[0-9A-F]{64}$").matches(NeuralTts.edgeSecGec(1_800_000_123L)))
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
