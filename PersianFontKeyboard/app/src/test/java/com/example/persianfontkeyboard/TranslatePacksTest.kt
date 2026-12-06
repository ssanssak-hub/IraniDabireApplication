package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.PackParsed
import com.example.persianfontkeyboard.translate.PackParser
import com.example.persianfontkeyboard.translate.PackText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** بخش‌های خالصِ «بسته‌های ترجمهٔ کاربر»: یکسان‌سازی متن، حدس زبان، خواندن TSV/CSV/JSON و ادغام دو فایل زبان. */
class TranslatePacksTest {

    private fun tmp(name: String, text: String): File =
        File.createTempFile("pack", "_" + name).apply { writeText(text, Charsets.UTF_8); deleteOnExit() }

    @Test
    fun normUnifiesArabicLettersMarksAndEdges() {
        assertEquals(PackText.norm("كتاب"), PackText.norm("کتاب"))
        assertEquals(PackText.norm("علي"), PackText.norm("علی"))
        assertEquals("hello world", PackText.norm("  Hello   World! "))
        assertEquals(PackText.norm("می‌روم"), PackText.norm("میروم"))
        assertEquals("", PackText.norm("..."))
    }

    @Test
    fun guessLangsFromFileNames() {
        assertEquals(listOf("en", "fa"), PackText.guessLangs("en-fa.tsv"))
        assertEquals(listOf("fa"), PackText.guessLangs("values-fa_strings.xml"))
        assertEquals(listOf("en", "fa"), PackText.guessLangs("eng_fas_dictionary.csv"))
    }

    @Test
    fun parsesTabSeparatedPairsAndSkipsComments() {
        val r = PackText.parseDelimited("# comment\nwater\tآب\nfire\tآتش\n", 100)
        assertEquals(listOf("water" to "آب", "fire" to "آتش"), r.items)
    }

    @Test
    fun csvHeaderGivesLanguagesAndQuotesAreHandled() {
        val r = PackText.parseDelimited("en,fa\n\"hello, world\",\"سلام دنیا\"\nsun,خورشید\n", 100)
        assertEquals("en", r.from)
        assertEquals("fa", r.to)
        assertEquals("hello, world" to "سلام دنیا", r.items.first())
        assertEquals(2, r.items.size)
    }

    @Test
    fun equalsSignFormat() {
        val r = PackText.parseDelimited("Cyrus = کوروش\nDarius = داریوش\n", 100)
        assertEquals(2, r.items.size)
        assertEquals("Darius" to "داریوش", r.items[1])
    }

    @Test
    fun jsonArrayOfPairsAndHuggingFaceTranslationObjects() {
        val a = PackParser.parse(tmp("a.json", """[{"src":"cat","dst":"گربه"},{"src":"dog","dst":"سگ"}]"""), "a.json") as PackParsed.Pairs
        assertEquals(2, a.items.size)
        val b = PackParser.parse(tmp("b.json", """[{"translation":{"en":"good","fa":"خوب"}}]"""), "b.json") as PackParsed.Pairs
        assertEquals("good" to "خوب", b.items.first())
        assertEquals("en", b.from)
        assertEquals("fa", b.to)
    }

    @Test
    fun localeFilesAreKeysAndMergeByKey() {
        val en = PackParser.parse(tmp("en.json", """{"app":{"title":"Dictionary","ok":"OK"},"only_en":"x"}"""), "en.json") as PackParsed.Keys
        val fa = PackParser.parse(tmp("fa.json", """{"app":{"title":"فرهنگ واژگان","ok":"باشه"}}"""), "fa.json") as PackParsed.Keys
        assertEquals("Dictionary", en.map["app.title"])
        val merged = PackText.mergeKeys(en.map, fa.map)
        assertEquals(listOf("Dictionary" to "فرهنگ واژگان", "OK" to "باشه"), merged)
    }

    @Test
    fun unescapeHandlesCommonSequences() {
        assertEquals("a\nb", PackText.unescapeC("a\\nb"))
        assertEquals("it's", PackText.unescapeC("it\\'s"))
        assertEquals("ا", PackText.unescapeC("\\u0627"))
    }

    @Test
    fun unknownFormatThrows() {
        var failed = false
        try {
            PackText.parseDelimited("just some words without any separator at all\nanother line here is long\n", 100)
        } catch (e: Throwable) {
            failed = true
        }
        assertTrue(failed)
        assertNull(PackText.langFromWord("zzzz"))
    }
}
