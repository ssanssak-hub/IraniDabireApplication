package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.dictionary.DictionaryCsv
import java.io.OutputStream

/**
 * خروجی Word (.docx)، Excel (.xlsx) و CSV از «جدول آموزشی دبیره‌ها» (کنار خروجی PDF).
 *
 * همان نویسندگانِ خروجی فرهنگ واژگان به کار می‌روند: [DocxWriter.writeTable]، [OfficeTables.writeXlsx]
 * و [DictionaryCsv.rowsToCsv] (همراه BOM برای Excel). دادهٔ هر چهار خروجی از یک [TablePdfExporter.Spec] می‌آید؛
 * پس PDF، Word، Excel و CSV همیشه همان سرستون‌ها و همان ردیف‌های صفحه را دارند.
 *
 * فونت‌های برنامه محافظت‌شده‌اند و داخل فایل Word/Excel گذاشته نمی‌شوند (مثل خروجی فرهنگ واژگان)؛
 * نشانه‌هایی که یونیکد جهانی دارند با فونت‌های خود دستگاه دیده می‌شوند.
 */
object AlphabetTableExport {

    enum class Format(val ext: String, val mime: String) {
        DOCX("docx", OfficeTables.DOCX_MIME),
        XLSX("xlsx", OfficeTables.XLSX_MIME),
        CSV("csv", "text/csv")
    }

    /** بایت‌اوردر مارک UTF-8؛ Excel بدون آن فارسی CSV را خراب می‌خواند (فرهنگ واژگان هم همین کار را می‌کند). */
    private const val BOM = "\uFEFF"

    /**
     * جدول داده‌ای: سطر اول سرستون‌ها، بعد هر ردیف. عنوان بخش‌ها («حرف‌های ساخته‌شده» و …) ردیف جدا نمی‌شوند
     * (ردیف جدا فیلتر و مرتب‌سازی Excel را خراب می‌کرد)؛ به‌جایش اگر جدول بخش داشته باشد، یک ستون آخر
     * با نام [sectionHeader] اضافه می‌شود که بخشِ هر ردیف را نشان می‌دهد.
     */
    fun tableRows(spec: TablePdfExporter.Spec, sectionHeader: String): List<List<String>> {
        val hasSections = spec.rows.any { it.section != null }
        val out = ArrayList<List<String>>(spec.rows.size + 1)
        out.add(if (hasSections) spec.headers + sectionHeader else spec.headers)
        var section = ""
        for (row in spec.rows) {
            if (row.section != null) {
                section = row.section
                continue
            }
            val cells = row.cells ?: continue
            out.add(if (hasSections) cells + section else cells)
        }
        return out
    }

    /** بندهای توضیح زیر جدول در Word: قاعده‌ها و راهنمای دبیره، سپس جملهٔ پایانی برنامه. */
    fun docxNotes(spec: TablePdfExporter.Spec): List<String> =
        (spec.notes.map { it.toString() } + spec.footer).filter { it.isNotBlank() }

    /** نام برگهٔ Excel؛ نویسنده خودش نویسه‌های ممنوع و طول بیش از ۳۱ را پاک می‌کند. */
    fun sheetName(spec: TablePdfExporter.Spec): String = spec.title.ifBlank { "Table" }

    /**
     * @param rtl جدول راست‌به‌چپ باشد؟ (برای Word و Excel؛ CSV جهت ندارد)
     * @param sectionHeader عنوان ستون «بخش»
     */
    fun write(
        format: Format,
        out: OutputStream,
        spec: TablePdfExporter.Spec,
        rtl: Boolean,
        sectionHeader: String = AppLang.t("بخش", "Section")
    ) {
        val rows = tableRows(spec, sectionHeader)
        when (format) {
            Format.DOCX -> DocxWriter.writeTable(
                out, spec.title, spec.intro.toString(), rows, null, rtl, docxNotes(spec)
            )
            Format.XLSX -> OfficeTables.writeXlsx(out, sheetName(spec), rows, rtl)
            Format.CSV -> {
                out.write((BOM + DictionaryCsv.rowsToCsv(rows)).toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }
}
