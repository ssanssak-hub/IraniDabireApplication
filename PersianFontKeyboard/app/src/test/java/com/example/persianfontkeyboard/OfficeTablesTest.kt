package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** خواندن و نوشتن جدول در Excel (xlsx) و Word (docx) بدون کتابخانهٔ بیرونی. */
class OfficeTablesTest {

    private val rows = listOf(
        listOf("term", "farsi", "english", "notes"),
        listOf("دبیره", "نوشتار", "script", "خط اول\nخط دوم"),
        listOf("=SUM(1)", "فرمول نیست", "a & b <c> \"q\"", "tab\tinside"),
        listOf("x", "", "", "ok 😀")
    )

    private fun xlsxBytes(r: List<List<String>> = rows): ByteArray =
        ByteArrayOutputStream().also { OfficeTables.writeXlsx(it, "دیکشنری: تست؟", r, true) }.toByteArray()

    private fun docxBytes(r: List<List<String>> = rows): ByteArray =
        ByteArrayOutputStream().also { DocxWriter.writeTable(it, "عنوان", "۳ واژه", r, null, true) }.toByteArray()

    @Test fun xlsxRoundTrip() {
        assertEquals(rows, OfficeTables.readXlsx(ByteArrayInputStream(xlsxBytes())))
    }

    @Test fun docxTableRoundTrip() {
        val back = OfficeTables.readDocx(ByteArrayInputStream(docxBytes())).table
        assertEquals(rows, back)
    }

    @Test fun detectTellsXlsxFromDocx() {
        assertEquals(OfficeTables.Kind.XLSX, OfficeTables.detect(ByteArrayInputStream(xlsxBytes())))
        assertEquals(OfficeTables.Kind.DOCX, OfficeTables.detect(ByteArrayInputStream(docxBytes())))
        assertEquals(OfficeTables.Kind.OTHER, OfficeTables.detect(ByteArrayInputStream("{\"words\":[]}".toByteArray())))
        assertEquals(OfficeTables.Kind.OTHER, OfficeTables.detect(ByteArrayInputStream(ByteArray(0))))
    }

    @Test fun formulaLookingTextStaysText() {
        val back = OfficeTables.readXlsx(ByteArrayInputStream(xlsxBytes()))
        assertEquals("=SUM(1)", back[2][0])
    }

    @Test fun headerOnlyTemplateIsValid() {
        val header = listOf(listOf("term", "farsi"))
        assertEquals(header, OfficeTables.readXlsx(ByteArrayInputStream(xlsxBytes(header))))
        assertEquals(header, OfficeTables.readDocx(ByteArrayInputStream(docxBytes(header))).table)
    }

    @Test fun docxWithoutTableGivesParagraphs() {
        val out = ByteArrayOutputStream()
        // سند متنی ویرایشگر اصلی (بدون جدول)
        DocxWriter.writeText(out, "واژه = معنی\nword\tmeaning", "Tahoma", 12f, 0, true, "")
        val c = OfficeTables.readDocx(ByteArrayInputStream(out.toByteArray()))
        assertTrue(c.table.isEmpty())
        assertEquals(listOf("واژه = معنی", "word\tmeaning"), c.paragraphs)
    }

    @Test fun garbageIsRejectedNotCrashed() {
        var failed = false
        try {
            OfficeTables.readXlsx(ByteArrayInputStream("not a zip".toByteArray()))
        } catch (e: java.io.IOException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test fun largeTableKeepsAllRows() {
        val big = ArrayList<List<String>>()
        big.add(listOf("term", "farsi"))
        for (i in 1..5000) big.add(listOf("w$i", "m$i"))
        assertEquals(big, OfficeTables.readXlsx(ByteArrayInputStream(xlsxBytes(big))))
        assertEquals(big, OfficeTables.readDocx(ByteArrayInputStream(docxBytes(big))).table)
    }
}
