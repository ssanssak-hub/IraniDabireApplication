package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.PackArchive
import com.example.persianfontkeyboard.translate.PackBatch
import com.example.persianfontkeyboard.translate.PackClean
import com.example.persianfontkeyboard.translate.PackFuzzy
import com.example.persianfontkeyboard.translate.PackLang
import com.example.persianfontkeyboard.translate.PackLfs
import com.example.persianfontkeyboard.translate.PackParsed
import com.example.persianfontkeyboard.translate.PackStream
import com.example.persianfontkeyboard.translate.PackText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackExtrasTest {

    private fun dir(): File = Files.createTempDirectory("packx").toFile().apply { deleteOnExit() }

    // ───── تشخیص زبان ─────

    @Test
    fun detectsScripts() {
        assertEquals("fa", PackLang.detect("سلام دنیا، حال شما چطور است؟"))
        assertEquals("ar", PackLang.detect("مرحبا بالعالم كيف الحال"))
        assertEquals("en", PackLang.detect("Hello world, how are you"))
        assertEquals("ru", PackLang.detect("Привет мир как дела"))
        assertEquals("zh", PackLang.detect("你好世界你好吗"))
        assertEquals("ja", PackLang.detect("こんにちは世界"))
        assertNull(PackLang.detect("12 34 !!"))
    }

    @Test
    fun detectPairKeepsExplicitAndDropsAmbiguousGuess() {
        assertEquals("en" to "fa", PackLang.detectPair(listOf("cat" to "گربه", "dog" to "سگ"), null, null))
        // هر دو لاتین: حدس نمی‌زنیم
        assertEquals((null as String?) to (null as String?), PackLang.detectPair(listOf("cat" to "chat"), null, null))
        // زبان صریحِ فایل می‌ماند
        assertEquals("fa" to "en", PackLang.detectPair(listOf("سلام" to "hello"), "fa", "en"))
    }

    @Test
    fun batchLangFallsBackToContent() {
        val files = listOf(
            PackBatch.Named("a.json", PackParsed.Keys(linkedMapOf("k" to "Hello world"), null)),
            PackBatch.Named("b.json", PackParsed.Keys(linkedMapOf("k" to "سلام دنیا"), null)),
            PackBatch.Named("c.json", PackParsed.Keys(linkedMapOf("k" to "Good bye"), null))
        )
        val auto = PackBatch.autoAssign(files)
        assertEquals("en", auto.from)
        assertEquals("fa", auto.to)
    }

    // ───── پاک‌سازی ─────

    @Test
    fun cleanStripsTagsAndDropsJunk() {
        assertEquals("Hello world" to "سلام دنیا", PackClean.clean("<b>Hello</b>  world", "سلام <i>دنیا</i>"))
        assertEquals("a < b and c > d", PackClean.clean("a < b and c > d", "x y")!!.first)
        assertNull(PackClean.clean("same", "same"))
        assertNull(PackClean.clean("123", "456"))
        assertNull(PackClean.clean("", "x"))
        assertNull(PackClean.clean("a".repeat(300), "b"))
    }

    // ───── آرشیو ─────

    @Test
    fun zipExpandsOnlyAcceptedFilesAndReportsTheRest() {
        val d = dir()
        val z = File(d, "a.zip")
        ZipOutputStream(z.outputStream()).use { o ->
            o.putNextEntry(ZipEntry("d/en-fa.tsv")); o.write("cat\tگربه\ndog\tسگ\n".toByteArray()); o.closeEntry()
            o.putNextEntry(ZipEntry("readme.pdf")); o.write(byteArrayOf(1, 2)); o.closeEntry()
            o.putNextEntry(ZipEntry("big.tsv")); o.write(ByteArray(5000) { 65 }); o.closeEntry()
        }
        val ex = PackArchive.expand(z, "a.zip", File(d, "out"), { it.substringAfterLast('.') in setOf("tsv", "txt") }, 1000)
        assertEquals(listOf("en-fa.tsv"), ex.files.map { it.second })
        assertEquals(2, ex.skipped.size)
        assertTrue(ex.files[0].first.readText().contains("گربه"))
    }

    @Test
    fun gzExpandsToInnerName() {
        val d = dir()
        val g = File(d, "x.tsv.gz")
        GZIPOutputStream(g.outputStream()).use { it.write("a\tb\n".toByteArray()) }
        val ex = PackArchive.expand(g, "x.tsv.gz", File(d, "out"), { true }, 1000)
        assertEquals("x.tsv", ex.files.single().second)
        assertEquals("a\tb\n", ex.files.single().first.readText())
    }

    @Test
    fun brokenArchiveThrows() {
        val d = dir()
        val bad = File(d, "bad.gz").apply { writeText("not gzip") }
        val r = try { PackArchive.expand(bad, "bad.gz", File(d, "o"), { true }, 1000); false } catch (e: java.io.IOException) { true }
        assertTrue(r)
        assertTrue(PackArchive.isArchive("A.ZIP"))
        assertFalse(PackArchive.isArchive("a.tsv"))
    }

    // ───── LFS ─────

    @Test
    fun lfsPointerBecomesMediaUrl() {
        assertTrue(PackLfs.isPointer("version https://git-lfs.github.com/spec/v1\noid sha256:ab\nsize 5"))
        assertFalse(PackLfs.isPointer("cat\tگربه"))
        assertEquals(
            "https://media.githubusercontent.com/media/persiannlp/parsinlu/master/data/x.tsv",
            PackLfs.mediaUrl("https://raw.githubusercontent.com/persiannlp/parsinlu/master/data/x.tsv")
        )
        assertNull(PackLfs.mediaUrl("https://example.com/x.tsv"))
    }

    // ───── جستجوی تقریبی ─────

    @Test
    fun fuzzyScoresAndPicks() {
        assertTrue(PackFuzzy.score("how are you today", "how are you") > 0.8)
        assertEquals(0.0, PackFuzzy.score("cat", "dog"), 0.0)
        assertEquals("X", PackFuzzy.pick("how are you today", listOf("how are you today friend" to "X", "cat dog" to "Y"), 0.7))
        assertNull(PackFuzzy.pick("completely different words", listOf("how are you" to "X"), 0.7))
        assertEquals("50\\%\\_a", PackFuzzy.likeEscape("50%_a"))
        assertEquals("friend", PackFuzzy.longestToken("hi my friend"))
    }

    // ───── خواندن جریانی ─────

    @Test
    fun streamsDelimitedFileAndSkipsHeader() {
        val t = File(dir(), "big.tsv")
        t.writeText("en\tfa\n" + (1..1000).joinToString("\n") { "word$it\tکلمه$it" } + "\n")
        var n = 0
        PackStream.delimited(t) { _, _ -> n++; true }
        assertEquals(1000, n)
        var m = 0
        PackStream.delimited(t) { _, _ -> m++; m < 10 }
        assertEquals(10, m)
    }

    @Test
    fun alignsTwoLineFilesSkippingBlankLines() {
        val d = dir()
        val a = File(d, "a.txt").apply { writeText("one\n\nthree\n") }
        val b = File(d, "b.txt").apply { writeText("یک\n\nسه\n") }
        val got = ArrayList<Pair<String, String>>()
        PackStream.aligned(a, b) { s, t -> got.add(s to t); true }
        assertEquals(listOf("one" to "یک", "three" to "سه"), got)
    }

    @Test
    fun planReadsHeaderLanguages() {
        val plan = PackText.planDelimited(listOf("English,Persian", "hi,سلام"))
        assertTrue(plan.skipHeader)
        assertEquals("en", plan.from)
        assertEquals("fa", plan.to)
        assertNotNull(PackText.pairOfCells(plan.cut("hi,سلام")))
        assertNull(PackText.pairOfCells(listOf("only")))
    }
}
