package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.EngineHealth
import com.example.persianfontkeyboard.translate.FileJobStore
import com.example.persianfontkeyboard.translate.FileTranslateFormats
import com.example.persianfontkeyboard.translate.Placeholders
import com.example.persianfontkeyboard.translate.TranslateUsage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** حفظ متغیرها، کنار گذاشتن موقت موتور، ذخیرهٔ کار، و قالب‌های strings.xml و PO. */
class TranslateGuardsTest {

    @Test
    fun placeholdersSurviveARoundTripEvenWhenEngineAddsSpaces() {
        val src = "Hello %1\$s, you have {count} <b>new</b> items &amp; 100%% done ${'$'}{x}"
        val p = Placeholders.protect(src)
        assertFalse(p.text.contains("%1\$s") || p.text.contains("{count}") || p.text.contains("<b>"))
        assertEquals(src, Placeholders.restore(p.text, p.items).text)
        // موتورها گاهی فاصله و حروف را عوض می‌کنند
        val mangled = p.text.replace("Px0k", "px 0 K")
        val r = Placeholders.restore(mangled, p.items)
        assertTrue(r.complete)
        assertTrue(r.text.contains("%1\$s"))
    }

    @Test
    fun lostPlaceholderIsReported() {
        val p = Placeholders.protect("Hi %s and %d")
        val r = Placeholders.restore(p.text.replace("Px1k", ""), p.items)
        assertFalse(r.complete)
    }

    @Test
    fun plainTextHasNoPlaceholders() {
        val p = Placeholders.protect("just text, 50% off")
        assertTrue(p.items.isEmpty())
    }

    @Test
    fun engineIsPausedOnlyForLimitOrKeyErrors() {
        EngineHealth.reset()
        EngineHealth.fail("microsoft", "Microsoft: HTTP 500", now = 1_000)
        assertFalse(EngineHealth.cooling("microsoft", now = 1_001))
        EngineHealth.fail("microsoft", "Microsoft: rate limit (429)", now = 1_000)
        assertTrue(EngineHealth.cooling("microsoft", now = 1_000 + 4 * 60_000))
        assertFalse(EngineHealth.cooling("microsoft", now = 1_000 + 6 * 60_000))
        EngineHealth.fail("microsoft", "HTTP 401", now = 0)
        EngineHealth.ok("microsoft")
        assertFalse(EngineHealth.cooling("microsoft", now = 1))
    }

    @Test
    fun usageMonthKeyAndEstimate() {
        assertEquals("2026-12", TranslateUsage.monthKey(1_796_600_000_000L))
        assertEquals(1000L, TranslateUsage.estimateChars("pdf", 8000))
        assertEquals(600L, TranslateUsage.estimateChars("json", 1000))
    }

    @Test
    fun jobStoreSavesAndLoadsPiecesAndKeyIsStable() {
        val root = File.createTempFile("jobs", "").apply { delete(); mkdirs(); deleteOnExit() }
        val key = FileJobStore.keyOf(listOf("a.txt:10", "b.txt:20"), "auto", listOf("fa", "de"), false)
        assertEquals(key, FileJobStore.keyOf(listOf("a.txt:10", "b.txt:20"), "auto", listOf("fa", "de"), false))
        assertFalse(key == FileJobStore.keyOf(listOf("a.txt:10", "b.txt:20"), "auto", listOf("fa"), false))
        val store = FileJobStore(root, key)
        store.save(FileTranslateFormats.Piece("a.txt", "fa", "سلام"))
        val back = FileJobStore(root, key).load()
        assertEquals("سلام", back["a.txt\u0000fa"]!!.text)
        store.clear()
        assertTrue(FileJobStore(root, key).load().isEmpty())
    }

    @Test
    fun androidXmlKeepsStructureAndEscapesApostrophes() = runBlocking {
        val xml = """<resources>
    <string name="hello">Hello world</string>
    <string name="keep" translatable="false">Do not touch</string>
    <string name="n">123</string>
    <string name="t">It\'s fine &amp; good</string>
</resources>"""
        val out = FileTranslateFormats.translateAndroidXml(xml) { it.uppercase().replace("'", "'") }
        assertTrue(out.contains("""<string name="hello">HELLO WORLD</string>"""))
        assertTrue(out.contains("Do not touch"))
        assertTrue(out.contains("""<string name="n">123</string>"""))
        assertTrue(out.contains("""IT\'S FINE &amp; GOOD"""))
    }

    @Test
    fun poFileTranslatesMsgidIntoMsgstrAndKeepsHeaderAndPlurals() = runBlocking {
        val po = "msgid \"\"\nmsgstr \"\"\n\"Content-Type: text/plain; charset=UTF-8\\n\"\n\n" +
            "#: a.c:1\nmsgid \"Open file\"\nmsgstr \"\"\n\n" +
            "msgid \"One\"\nmsgid_plural \"Many\"\nmsgstr[0] \"\"\n"
        val out = FileTranslateFormats.translatePo(po) { it.uppercase() }
        assertTrue(out.contains("msgstr \"OPEN FILE\""))
        assertTrue(out.contains("Content-Type"))
        assertTrue(out.contains("msgstr[0] \"\""))
    }

    @Test
    fun mergeXmlAndPoDeduplicate() {
        val a = "<resources>\n<string name=\"x\">1</string>\n</resources>"
        val b = "<resources>\n<string name=\"x\">2</string>\n<string name=\"y\">3</string>\n</resources>"
        val m = FileTranslateFormats.mergeXml(listOf("a.xml" to a, "b.xml" to b))
        assertEquals(1, Regex("name=\"x\"").findAll(m).count())
        assertTrue(m.contains("name=\"y\""))
        val p1 = "msgid \"\"\nmsgstr \"\"\n\"Content-Type: x\\n\"\n\nmsgid \"A\"\nmsgstr \"a\""
        val p2 = "msgid \"\"\nmsgstr \"\"\n\"Content-Type: x\\n\"\n\nmsgid \"A\"\nmsgstr \"a\"\n\nmsgid \"B\"\nmsgstr \"b\""
        val mp = FileTranslateFormats.mergePo(listOf(p1, p2))
        assertEquals(1, Regex("Content-Type").findAll(mp).count())
        assertEquals(1, Regex("msgid \"A\"").findAll(mp).count())
        assertTrue(mp.contains("msgid \"B\""))
    }
}
