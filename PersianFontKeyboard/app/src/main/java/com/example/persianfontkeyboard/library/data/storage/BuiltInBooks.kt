package com.example.persianfontkeyboard.library.data.storage

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.library.data.local.PdfDao
import com.example.persianfontkeyboard.library.data.local.PdfEntity
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * کتاب‌های داخلیِ اپلیکیشن در «فایل‌های من» (کتابخانهٔ فرهنگ واژگان).
 *
 *  • فایل PDF داخل assets اپلیکیشن است و در حافظهٔ خصوصی (filesDir/builtin) کپی می‌شود؛
 *    پس در «پی‌دی‌اف‌های ذخیره‌شده» (منوی اصلی) دیده نمی‌شود و از آنجا هم حذف‌شدنی نیست.
 *  • رکورد آن با منبع [SOURCE] ثبت می‌شود و خواندنش با همان خوانندهٔ PDF خود اپلیکیشن است.
 *  • حذف و تغییر نام در رابط و در لایهٔ داده بسته است. اگر به هر دلیلی (پاک‌کردن داده، به‌روزرسانی)
 *    رکورد یا فایل از بین برود، [ensure] در همگام‌سازی بعدی خودکار دوباره می‌سازدش؛
 *    پیشرفت مطالعه و هایلایت‌ها تا وقتی رکورد هست حفظ می‌شوند.
 */
object BuiltInBooks {

    /** مقدار ستون source در دیتابیس (PdfSource.BUILTIN.name) */
    const val SOURCE = "BUILTIN"
    private const val KEY = "builtin:iranian-script-guide"
    private const val ASSET = "library/iranian_script_guide.pdf"
    private const val DIR = "builtin"
    private const val FILE = "iranian_script_guide.pdf"

    private fun displayName(): String = AppLang.t(
        "آموزش نوشتن فارسی با دبیره ایرانی (حرفه‌ای)",
        "Writing Persian with the Iranian script (professional guide)"
    )

    /** رکورد و فایل کتاب داخلی را (در صورت نبودن یا ناقص‌بودن) می‌سازد. بی‌خطر و چندبار قابل‌صدازدن. */
    suspend fun ensure(ctx: Context, dao: PdfDao, storage: PdfFileStorage) {
        try {
            val app = ctx.applicationContext
            val dir = File(app.filesDir, DIR).apply { mkdirs() }
            val dest = File(dir, FILE)

            val assetLen = runCatching { app.assets.open(ASSET).use { it.available().toLong() } }
                .getOrDefault(-1L)
            var copied = false
            if (!dest.exists() || dest.length() == 0L || (assetLen > 0 && dest.length() != assetLen)) {
                val tmp = File(dir, "$FILE.tmp")
                app.assets.open(ASSET).use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                copied = true
            }

            val name = displayName()
            val records = dao.all().filter { it.source == SOURCE || it.remoteKey == KEY }
            val keep = records.firstOrNull()
            records.drop(1).forEach { dao.deleteById(it.id) } // نسخهٔ تکراری نباشد

            if (keep == null) {
                val st = storage.inspect(dest, name)
                dao.insert(
                    PdfEntity(
                        name = name,
                        source = SOURCE,
                        filePath = dest.absolutePath,
                        sizeBytes = st.sizeBytes,
                        pageCount = st.pageCount,
                        addedAt = System.currentTimeMillis(),
                        remoteKey = KEY
                    )
                )
                return
            }
            if (keep.name != name || keep.filePath != dest.absolutePath) {
                dao.updateNameAndPath(keep.id, name, dest.absolutePath)
            }
            if (copied || keep.sizeBytes != dest.length() || keep.pageCount <= 0) {
                val st = storage.inspect(dest, name)
                dao.updateMeta(keep.id, st.sizeBytes, st.pageCount, keep.lastPage.coerceIn(0, st.pageCount - 1))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // کتاب داخلی نباید همگام‌سازی بقیهٔ فایل‌ها را خراب کند؛ دفعهٔ بعد دوباره تلاش می‌شود
        }
    }
}
