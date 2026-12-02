package com.example.persianfontkeyboard.library.data.storage

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.persianfontkeyboard.library.domain.model.LibraryException
import com.example.persianfontkeyboard.library.sync.PdfSync
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.example.persianfontkeyboard.AppLang

data class StoredPdf(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
    val pageCount: Int
)

/**
 * فایل‌های ایمپورت/دانلود ابتدا با نام UUID در context.filesDir/pdfs/ ساخته می‌شوند (موقت)،
 * سپس با [publishToSaved] به پوشهٔ مشترک «پی‌دی‌اف‌های ذخیره‌شده» (getExternalFilesDir) می‌روند.
 * رکورد «فایل‌های من» و فهرست «پی‌دی‌اف‌های ذخیره‌شده» هر دو به همان یک فایل اشاره می‌کنند
 * (نگاه کنید به PdfSync): حذف یا تغییر نام از هر طرف، روی هر دو اثر می‌گذارد.
 */
@Singleton
class PdfFileStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.filesDir, "pdfs").apply { mkdirs() }

    fun newPdfFile(): File = File(dir, "${UUID.randomUUID()}.pdf")

    /** کپی فایل انتخاب‌شده با SAF به حافظهٔ خصوصی و بررسی اینکه PDF سالم است. */
    fun copyFromUri(uri: Uri): StoredPdf {
        val name = queryDisplayName(uri) ?: "PDF"
        val dest = newPdfFile()
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw LibraryException(AppLang.t("امکان خواندن فایل انتخاب‌شده نیست.", "The chosen file can't be read."))
            input.use { src -> dest.outputStream().use { out -> src.copyTo(out) } }
            return inspect(dest, name)
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
    }

    /**
     * بررسی سلامت PDF با PdfRenderer و خواندن تعداد صفحات.
     * PDF رمزدار رد نمی‌شود: با تعداد صفحهٔ ۰ ثبت می‌شود و هنگام باز کردن در خواننده، رمز پرسیده می‌شود
     * (بعد از وارد کردن رمز درست، تعداد واقعی صفحه‌ها ذخیره می‌شود).
     */
    fun inspect(file: File, suggestedName: String): StoredPdf {
        var encrypted = false
        val pages = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val renderer = PdfRenderer(pfd)
                try {
                    renderer.pageCount
                } finally {
                    renderer.close()
                }
            }
        } catch (e: SecurityException) {
            encrypted = true
            0
        } catch (e: Exception) {
            throw LibraryException(AppLang.t("فایل انتخاب‌شده یک PDF معتبر نیست.", "The chosen file isn't a valid PDF."))
        }
        if (pages <= 0 && !encrypted) throw LibraryException(AppLang.t("این PDF صفحه‌ای ندارد.", "This PDF has no pages."))
        return StoredPdf(file, cleanName(suggestedName), file.length(), pages)
    }

    /** اثر انگشت SHA-256 محتوای فایل؛ برای جلوگیری از افزودن چندبارهٔ یک PDF. */
    fun sha256(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * فایل را از مسیر موقت به پوشهٔ مشترک «پی‌دی‌اف‌های ذخیره‌شده» می‌برد تا هم در «فایل‌های من»
     * و هم در «پی‌دی‌اف‌های ذخیره‌شدهٔ» منوی اصلی دیده شود. نام خوانا و یکتا می‌گیرد.
     */
    fun publishToSaved(src: File, displayName: String): File {
        val dest = PdfSync.uniqueFile(PdfSync.savedDir(context), PdfSync.safeName(displayName))
        src.copyTo(dest, overwrite = false)
        if (src.absolutePath != dest.absolutePath) src.delete()
        return dest
    }

    fun delete(path: String) {
        runCatching { File(path).delete() }
    }

    private fun cleanName(raw: String): String {
        val trimmed = raw.trim()
        val noExt = if (trimmed.endsWith(".pdf", ignoreCase = true)) trimmed.dropLast(4) else trimmed
        return noExt.ifBlank { "PDF" }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
    } catch (e: Exception) {
        null
    }
}
