package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.DictionaryCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** خروجی Word / Excel / CSV از جدول آموزشی دبیره‌ها: هر سه همان جدول PDF هستند. */
class AlphabetTableExportTest {

    private val section = "بخش"

    private fun spec(withSections: Boolean) = TablePdfExporter.Spec(
        title = "پارسی باستان",
        intro = "توضیح تاریخی",
        headers = listOf("نشانه", "لاتین", "توضیح"),
        weights = listOf(1f, 1f, 1f),
        glyphColumns = setOf(0),
        ltrColumns = setOf(1),
        rows = buildList {
            if (withSections) add(TablePdfExporter.Row("واکه‌ها", null))
            add(TablePdfExporter.Row(null, listOf("\uD800\uDFA0", "a", "واکه")))
            add(TablePdfExporter.Row(null, listOf("\uD800\uDFA1", "i", "k, \"q\"\nخط دوم")))
            if (withSections) add(TablePdfExporter.Row("همخوان‌ها", null))
            add(TablePdfExporter.Row(null, listOf("\uD800\uDFA2", "u", "")))
        },
        notes = listOf("قاعدهٔ نوشتن"),
        footer = "این فایل توسط اپلیکیشن دبیره ایرانی ساخته شده است."
    )

    private fun bytes(format: AlphabetTableExport.Format, spec: TablePdfExporter.Spec): ByteArray =
        ByteArrayOutputStream().also { AlphabetTableExport.write(format, it, spec, true, section) }.toByteArray()

    @Test fun sectionsBecomeALastColumnInsteadOfExtraRows() {
        val rows = AlphabetTableExport.tableRows(spec(true), section)
        assertEquals(4, rows.size) // سرستون + ۳ ردیف داده؛ عنوان بخش‌ها ردیف نیستند
        assertEquals(listOf("نشانه", "لاتین", "توضیح", section), rows[0])
        assertEquals(listOf("\uD800\uDFA0", "a", "واکه", "واکه‌ها"), rows[1])
        assertEquals("واکه‌ها", rows[2][3])
        assertEquals("همخوان‌ها", rows[3][3])
    }

    @Test fun tableWithoutSectionsHasNoExtraColumn() {
        val rows = AlphabetTableExport.tableRows(spec(false), section)
        assertEquals(listOf("نشانه", "لاتین", "توضیح"), rows[0])
        assertTrue(rows.all { it.size == 3 })
    }

    @Test fun csvHasBomCrlfAndEscapesCommasQuotesAndNewlines() {
        val raw = bytes(AlphabetTableExport.Format.CSV, spec(false))
        assertEquals(listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), raw.take(3))
        val text = raw.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        assertTrue(text.endsWith("\r\n"))
        assertTrue(text.contains("\"k, \"\"q\"\"\nخط دوم\""))
        // با خوانندهٔ CSV خود برنامه دوباره همان جدول به‌دست می‌آید
        assertEquals(AlphabetTableExport.tableRows(spec(false), section), DictionaryCsvRows.parse(text))
    }

    @Test fun xlsxRoundTripsTheSameTable() {
        val back = OfficeTables.readXlsx(ByteArrayInputStream(bytes(AlphabetTableExport.Format.XLSX, spec(true))))
        assertEquals(AlphabetTableExport.tableRows(spec(true), section), back)
    }

    @Test fun docxRoundTripsTheTableAndKeepsNotesAndFooter() {
        val content = OfficeTables.readDocx(ByteArrayInputStream(bytes(AlphabetTableExport.Format.DOCX, spec(true))))
        assertEquals(AlphabetTableExport.tableRows(spec(true), section), content.table)
        assertTrue(content.paragraphs.contains("پارسی باستان"))
        assertTrue(content.paragraphs.contains("توضیح تاریخی"))
        assertTrue(content.paragraphs.contains("قاعدهٔ نوشتن"))
        assertTrue(content.paragraphs.contains("این فایل توسط اپلیکیشن دبیره ایرانی ساخته شده است."))
    }

    @Test fun dictionaryDocxStillWritesWithoutNotes() {
        // امضای قدیمی writeTable (خروجی فرهنگ واژگان) بدون تغییر کار می‌کند
        val rows = listOf(listOf("term", "farsi"), listOf("a", "آ"))
        val out = ByteArrayOutputStream().also { DocxWriter.writeTable(it, "t", "s", rows, null, true) }
        assertEquals(rows, OfficeTables.readDocx(ByteArrayInputStream(out.toByteArray())).table)
    }

    @Test fun formatsHaveExtensionAndMime() {
        assertEquals("docx", AlphabetTableExport.Format.DOCX.ext)
        assertEquals("xlsx", AlphabetTableExport.Format.XLSX.ext)
        assertEquals("csv", AlphabetTableExport.Format.CSV.ext)
        assertEquals(OfficeTables.DOCX_MIME, AlphabetTableExport.Format.DOCX.mime)
        assertEquals(OfficeTables.XLSX_MIME, AlphabetTableExport.Format.XLSX.mime)
        assertEquals("text/csv", AlphabetTableExport.Format.CSV.mime)
    }

    @Test fun rowsToCsvEscapesLikeTheDictionaryExport() {
        assertEquals("a,\"b,c\",\"d\"\"e\"\r\n", DictionaryCsv.rowsToCsv(listOf(listOf("a", "b,c", "d\"e"))))
    }

    /** خوانندهٔ مستقل CSV (RFC 4180) مخصوص تست؛ تا درستیِ escape بدون وابستگی به کد نویسنده سنجیده شود. */
    private object DictionaryCsvRows {
        fun parse(text: String): List<List<String>> {
            val rows = ArrayList<List<String>>()
            var row = ArrayList<String>()
            val sb = StringBuilder()
            var q = false
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (q) {
                    if (c == '"') { if (i + 1 < text.length && text[i + 1] == '"') { sb.append('"'); i++ } else q = false } else sb.append(c)
                } else when (c) {
                    '"' -> q = true
                    ',' -> { row.add(sb.toString()); sb.setLength(0) }
                    '\n' -> { row.add(sb.toString()); sb.setLength(0); rows.add(row); row = ArrayList() }
                    '\r' -> Unit
                    else -> sb.append(c)
                }
                i++
            }
            return rows
        }
    }
}
