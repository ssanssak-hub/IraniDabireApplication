package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.DocxWriter
import com.example.persianfontkeyboard.OfficeTables
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ورود و خروجی دیکشنری با Excel (.xlsx) و Word (.docx).
 *
 * هر دو همان جدول CSV هستند (سرستون‌ها: term, farsi, english, …؛ فیلدهای سفارشی با پیشوند custom:).
 * پس فایلی که اپ می‌سازد دوباره بی‌کم‌وکاست وارد می‌شود، و جدولی که کاربر خودش در Excel/Word ساخته
 * (حتی با سرستون فارسی مثل «واژه | معنی»، یا بدون سرستون) هم خوانده می‌شود.
 * صدا و تصویر در این قالب‌ها نیست (برای صدا از JSON یا SQLite استفاده کنید).
 */
object DictionaryOffice {

    /** نوع فایل از روی محتوای واقعی (نه پسوند)؛ OTHER یعنی Excel/Word نیست. */
    fun kindOf(ctx: Context, uri: Uri): OfficeTables.Kind = try {
        ctx.contentResolver.openInputStream(uri)?.use { OfficeTables.detect(it) } ?: OfficeTables.Kind.OTHER
    } catch (e: Exception) {
        OfficeTables.Kind.OTHER
    }

    /** واژه‌های یک فایل xlsx یا docx. در صورت ناخواندنی‌بودن استثنا می‌اندازد. */
    fun readWords(ctx: Context, uri: Uri, kind: OfficeTables.Kind): List<WordJson> {
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException(AppLang.t("فایل خوانده نشد.", "The file couldn't be read."))
        return input.use {
            when (kind) {
                OfficeTables.Kind.XLSX -> DictionaryCsv.parseTable(OfficeTables.readXlsx(it), headerless = true)
                OfficeTables.Kind.DOCX -> {
                    val doc = OfficeTables.readDocx(it)
                    val fromTable = DictionaryCsv.parseTable(doc.table, headerless = true)
                    // سند بدون جدول: هر بند «واژه = معنی» (یا با Tab / خط‌تیره / دونقطه)
                    if (fromTable.isNotEmpty()) fromTable
                    else DictionaryCsv.parseTable(DictionaryCsv.tableFromLines(doc.paragraphs))
                }
                else -> throw IllegalArgumentException("not an office file")
            }
        }
    }

    /** نام برگهٔ Excel از روی نام دیکشنری. */
    private fun sheetName(d: DictionaryEntity) = d.name.ifBlank { "Dictionary" }

    fun writeXlsx(d: DictionaryEntity, words: List<WordEntity>, out: OutputStream) {
        // دیکشنری خالی هم مجاز است: فایلِ فقط-سرستون، قالب آمادهٔ پرکردن برای کاربر می‌شود
        OfficeTables.writeXlsx(out, sheetName(d), DictionaryCsv.toRows(words), d.direction != "ltr")
    }

    fun writeDocx(d: DictionaryEntity, words: List<WordEntity>, out: OutputStream) {
        val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date())
        val subtitle = listOf(
            AppLang.t("${words.size} واژه", "${words.size} words"),
            d.authorName, date
        ).filter { it.isNotBlank() }.joinToString("  ·  ")
        // فونت‌های برنامه محافظت‌شده‌اند و در Word گذاشته نمی‌شوند؛ فونت پیش‌فرض Tahoma (مثل خروجی متن ویرایشگر اصلی)
        DocxWriter.writeTable(out, d.name, subtitle, DictionaryCsv.toRows(words, dropEmptyColumns = true), null, d.direction != "ltr")
    }
}
