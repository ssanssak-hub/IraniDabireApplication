package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.FileTranslateFormats
import com.example.persianfontkeyboard.translate.FileTranslateFormats.Piece
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** قالب‌دانی «ترجمهٔ فایل‌ها»: srt، json، شکستن متن و ساخت خروجی (جدا یا ادغام‌شده). */
class FileTranslateFormatsTest {

    private val upper: suspend (String) -> String = { it.uppercase() }

    @Test
    fun srtKeepsIndexesAndTimesAndTranslatesOnlyText() = runBlocking {
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nhello\nworld\n\n2\n00:00:03,000 --> 00:00:04,000\n♪♪\n"
        val out = FileTranslateFormats.translateSrt(srt, upper)
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nHELLO\nWORLD\n\n2\n00:00:03,000 --> 00:00:04,000\n♪♪\n", out)
    }

    @Test
    fun jsonTranslatesValuesButNotKeysUrlsNumbersOrMetadata() = runBlocking {
        val json = """{"title":"hello","url":"https://x.io","n":5,"nested":{"msg":"good day"},"list":["one",""],"@title":{"description":"meta"}}"""
        val o = JSONObject(FileTranslateFormats.translateJson(json, upper))
        assertEquals("HELLO", o.getString("title"))
        assertEquals("https://x.io", o.getString("url"))
        assertEquals(5, o.getInt("n"))
        assertEquals("GOOD DAY", o.getJSONObject("nested").getString("msg"))
        assertEquals("ONE", o.getJSONArray("list").getString(0))
        assertEquals("meta", o.getJSONObject("@title").getString("description"))
    }

    @Test
    fun worthTranslatingSkipsNoise() {
        assertFalse(FileTranslateFormats.worthTranslating("123"))
        assertFalse(FileTranslateFormats.worthTranslating("a"))
        assertFalse(FileTranslateFormats.worthTranslating("https://example.com"))
        assertTrue(FileTranslateFormats.worthTranslating("سلام دنیا"))
    }

    @Test
    fun splitTextBreaksOnParagraphsAndReflowJoinsBrokenLines() {
        val text = (1..6).joinToString("\n\n") { "p$it " + "x".repeat(900) }
        val parts = FileTranslateFormats.splitText(text, 2500)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 2500 + 900 })
        assertEquals("one two three\n\nfour five", FileTranslateFormats.reflow("one\ntwo\nthree\n\nfour\nfive"))
    }

    @Test
    fun outputExtensions() {
        assertEquals("md", FileTranslateFormats.outExt("pdf", false))
        assertEquals("srt", FileTranslateFormats.outExt("srt", false))
        assertEquals("txt", FileTranslateFormats.outExt("srt", true))
        assertEquals("json", FileTranslateFormats.outExt("json", true))
        assertEquals("txt", FileTranslateFormats.outExt("weird", false))
    }

    @Test
    fun assembleWithoutMergeMakesOneFilePerFileAndLanguage() {
        val out = FileTranslateFormats.assemble(
            listOf(Piece("a.txt", "fa", "A-fa"), Piece("a.txt", "de", "A-de"), Piece("b.pdf", "fa", "B-fa")), merge = false
        )
        assertEquals(listOf("a.fa.txt", "a.de.txt", "b.fa.md"), out.map { it.first })
    }

    @Test
    fun assembleWithMergeMakesOneFilePerFormatAndLanguage() {
        val out = FileTranslateFormats.assemble(
            listOf(
                Piece("a.txt", "fa", "A"), Piece("b.txt", "fa", "B"), Piece("c.txt", "de", "C"),
                Piece("x.json", "fa", """{"k":"v"}"""), Piece("y.json", "fa", """{"k":"w"}""")
            ),
            merge = true
        )
        assertEquals(setOf("merged_txt.fa.txt", "merged_txt.de.txt", "merged_json.fa.json"), out.map { it.first }.toSet())
        val txt = out.first { it.first == "merged_txt.fa.txt" }.second
        assertTrue(txt.contains("=== a.txt ===") && txt.contains("=== b.txt ==="))
        val j = JSONObject(out.first { it.first == "merged_json.fa.json" }.second)
        assertEquals("v", j.getJSONObject("x.json").getString("k"))
        assertEquals("w", j.getJSONObject("y.json").getString("k"))
    }

    @Test
    fun duplicateOutputNamesGetNumberedSuffix() {
        val out = FileTranslateFormats.uniqueNames(listOf("a.fa.txt" to "1", "a.fa.txt" to "2", "a.fa.txt" to "3"))
        assertEquals(listOf("a.fa.txt", "a.fa_2.txt", "a.fa_3.txt"), out.map { it.first })
    }
}
