package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** آزمون نویسنده‌های PSD / AI / DOCX (بدون نیاز به اندروید). */
class LayeredFormatWritersTest {

    @Test
    fun psdHasHeaderAndLayerCount() {
        val w = 8
        val h = 6
        val px = IntArray(w * h) { 0xFF336699.toInt() }
        val psd = PsdWriter(w, h)
        psd.addLayer("پس‌زمینه", 0, 0, w, h, px, 255, true)
        psd.addLayer("Box", 2, 1, 3, 2, IntArray(6) { 0x80FF0000.toInt() }, 255, true)
        val out = ByteArrayOutputStream()
        psd.write(out, px)
        val b = out.toByteArray()
        assertEquals("8BPS", String(b, 0, 4, Charsets.US_ASCII))
        assertEquals(1, ((b[4].toInt() and 255) shl 8) or (b[5].toInt() and 255)) // نسخه
        assertEquals(2, psd.layerCount())
    }

    @Test
    fun aiIsPdfWithLayers() {
        val ai = AiPdfWriter(100f, 80f)
        ai.addImageLayer("L1", 0f, 0f, 100f, 80f, 2, 2, IntArray(4) { 0xFFFFFFFF.toInt() }, true)
        val s = AiPdfWriter.Shape()
        s.addPolyline(floatArrayOf(0f, 0f, 50f, 50f), false)
        ai.addVectorLayer("Line", s, true)
        val out = ByteArrayOutputStream()
        ai.write(out)
        val text = String(out.toByteArray(), Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-"))
        assertTrue(text.contains("/OCProperties"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
    }

    @Test
    fun docxContainsRequiredParts() {
        val out = ByteArrayOutputStream()
        DocxWriter.writeText(out, "سلام\nدنیا & <test>", "Vazirmatn", 18f, 0x000000, true, "t")
        val names = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z ->
            while (true) names.add((z.nextEntry ?: break).name)
        }
        assertTrue(names.contains("[Content_Types].xml"))
        assertTrue(names.contains("word/document.xml"))
        assertTrue(names.contains("_rels/.rels"))
    }
}
