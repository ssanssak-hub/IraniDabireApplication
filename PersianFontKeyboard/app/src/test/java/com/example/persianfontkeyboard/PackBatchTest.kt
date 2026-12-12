package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.PackBatch
import com.example.persianfontkeyboard.translate.PackParsed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** افزودن گروهی فایل‌های زبان: سقف ۱۰۰ فایل، ریشهٔ نام، جفت‌کردن و ادغام هم‌فرمت‌ها. */
class PackBatchTest {

    private fun keys(name: String, vararg kv: Pair<String, String>) =
        PackBatch.Named(name, PackParsed.Keys(linkedMapOf(*kv), null))

    private val langs = setOf("en", "fa")

    @Test
    fun limitCapsAtOneHundred() {
        val (kept, dropped) = PackBatch.limit((1..120).toList())
        assertEquals(100, kept.size)
        assertEquals(20, dropped)
        val (k2, d2) = PackBatch.limit((1..100).toList())
        assertEquals(100, k2.size)
        assertEquals(0, d2)
    }

    @Test
    fun stemDropsLanguageTokens() {
        assertEquals("strings", PackBatch.stem("values-fa_strings.xml", langs))
        assertEquals("strings", PackBatch.stem("strings_en.xml", langs))
        assertEquals("", PackBatch.stem("en.json", langs))
        // «my» (برمه‌ای) زبان انتخاب‌شده نیست؛ بخشی از نام فایل می‌ماند
        assertEquals("my_strings", PackBatch.stem("my_strings_en.json", langs))
    }

    @Test
    fun pairsSameNamedFilesWithoutMerge() {
        val out = PackBatch.build(
            listOf(keys("menu_en.json", "a" to "Hello", "b" to "Bye"), keys("help_en.json", "x" to "Help")),
            listOf(keys("help_fa.json", "x" to "کمک"), keys("menu_fa.json", "a" to "سلام", "b" to "خداحافظ")),
            "en", "fa", merge = false
        )
        assertEquals(2, out.packs.size)
        assertTrue(out.warnings.isEmpty())
        val menu = out.packs.first { it.name.startsWith("menu_en") }
        assertEquals(listOf("Hello" to "سلام", "Bye" to "خداحافظ"), menu.items)
    }

    @Test
    fun lonelyFilesArePairedEvenWithDifferentNames() {
        val out = PackBatch.build(listOf(keys("en.json", "a" to "Hi")), listOf(keys("fa.json", "a" to "درود")), "en", "fa", merge = false)
        assertEquals(listOf("Hi" to "درود"), out.packs.single().items)
    }

    @Test
    fun unmatchedFilesAreReported() {
        val out = PackBatch.build(
            listOf(keys("a_en.json", "k" to "One"), keys("b_en.json", "k" to "Two")),
            listOf(keys("a_fa.json", "k" to "یک")),
            "en", "fa", merge = false
        )
        assertEquals(1, out.packs.size)
        assertEquals(listOf(PackBatch.Kind.NO_MATCH_TARGET), out.warnings.map { it.kind })
        assertEquals("b_en.json", out.warnings.single().name)
    }

    @Test
    fun mergeJoinsSameFormatFilesPerLanguageIntoOnePack() {
        val src = listOf(keys("one_en.json", "a" to "Hello"), keys("two_en.json", "b" to "Bye"), keys("three_en.json", "c" to "Yes"))
        val dst = listOf(keys("one_fa.json", "a" to "سلام"), keys("two_fa.json", "b" to "خداحافظ"), keys("three_fa.json", "c" to "بله"))
        val out = PackBatch.build(src, dst, "en", "fa", merge = true)
        val p = out.packs.single()
        assertEquals("merged-json", p.name)
        assertEquals(6, p.sources)
        assertEquals(setOf("Hello" to "سلام", "Bye" to "خداحافظ", "Yes" to "بله"), p.items.toSet())
    }

    @Test
    fun mergeKeepsCollidingKeysWithDifferentTextUnderStemPrefix() {
        val merged = PackBatch.mergeMaps(
            listOf(keys("a_en.json", "title" to "Alpha"), keys("b_en.json", "title" to "Beta")), langs
        )
        assertEquals("Alpha", merged["title"])
        assertEquals("Beta", merged["b::title"])
    }

    @Test
    fun mergeReportsFormatPresentOnOneSideOnly() {
        val out = PackBatch.build(listOf(keys("a_en.json", "k" to "x")), listOf(keys("a_fa.xml", "k" to "ی")), "en", "fa", merge = true)
        assertTrue(out.packs.isEmpty())
        assertEquals(setOf(PackBatch.Kind.NO_TARGET, PackBatch.Kind.NO_SOURCE), out.warnings.map { it.kind }.toSet())
    }

    @Test
    fun bilingualFilesAreReversedWhenTheyDeclareTheOppositeDirection() {
        val rev = PackBatch.Named("x.tsv", PackParsed.Pairs(listOf("سلام" to "Hello"), "fa", "en"))
        val fwd = PackBatch.Named("y.tsv", PackParsed.Pairs(listOf("Bye" to "خداحافظ"), "en", "fa"))
        val out = PackBatch.build(listOf(rev, fwd), emptyList(), "en", "fa", merge = true)
        val p = out.packs.single()
        assertEquals("merged-tsv", p.name)
        assertEquals(listOf("Hello" to "سلام", "Bye" to "خداحافظ"), p.items)
    }
    @Test
    fun autoAssignPairsManyLanguageFilesByNameAndLanguage() {
        val files = listOf(
            keys("menu_en.json", "a" to "Hello", "b" to "Bye"),
            keys("menu_fa.json", "a" to "سلام", "b" to "خداحافظ"),
            keys("help_en.json", "x" to "Help"),
            keys("help_fa.json", "x" to "کمک"),
            keys("extra_en.json", "q" to "Yes")
        )
        val auto = PackBatch.autoAssign(files)
        assertEquals("en", auto.from)
        assertEquals("fa", auto.to)
        assertEquals(2, auto.packs.size)
        assertTrue(auto.unassigned.isEmpty())
        // فایل بدون همتا گزارش می‌شود، خطا نیست
        assertEquals(PackBatch.Kind.NO_MATCH_TARGET, auto.warnings.single().kind)
    }

    @Test
    fun autoAssignLeavesFilesWithUnknownLanguageUnassigned() {
        val auto = PackBatch.autoAssign(listOf(keys("train.json", "a" to "x"), keys("dev.json", "a" to "y"), keys("test.json", "a" to "z")))
        assertTrue(auto.packs.isEmpty())
        assertEquals(3, auto.unassigned.size)
    }

    @Test
    fun looksLikeSourceTextTellsSentencesFromIds() {
        assertTrue(PackBatch.looksLikeSourceText(mapOf("good morning" to "صبح بخیر", "thank you" to "ممنون")))
        assertTrue(!PackBatch.looksLikeSourceText(mapOf("app.title" to "x", "menu[0].name" to "y", "ok_button" to "z")))
    }

    @Test
    fun singleWordKeysAreADictionaryNotIdentifiers() {
        // واژه‌نامهٔ حرف‌به‌حرف (A.json … Z.json): کلیدها واژهٔ تکِ انگلیسی‌اند
        assertTrue(PackBatch.looksLikeSourceText(mapOf("apple" to "سیب", "good morning" to "صبح بخیر", "book" to "کتاب")))
        // camelCase، زیرخط و حرف‌وعدد شناسه‌اند
        assertTrue(!PackBatch.looksLikeSourceText(mapOf("okButton" to "x", "appName" to "y", "item2" to "z")))
        assertTrue(!PackBatch.looksLikeSourceText(mapOf("app_name" to "x", "ok_button" to "y")))
    }
}
