package com.example.persianfontkeyboard.library.sync

import android.app.Application
import android.content.Context
import android.os.Environment
import android.os.FileObserver
import com.example.persianfontkeyboard.library.data.local.PdfDao
import com.example.persianfontkeyboard.library.data.local.PdfEntity
import com.example.persianfontkeyboard.library.data.storage.BuiltInBooks
import com.example.persianfontkeyboard.library.data.storage.PdfFileStorage
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PdfSyncEntryPoint {
    fun pdfDao(): PdfDao
    fun pdfStorage(): PdfFileStorage
}

/**
 * همگام‌سازی خودکار «پی‌دی‌اف‌های ذخیره‌شده» (منوی اصلی) با «فایل‌های من» (کتابخانهٔ فرهنگ واژگان).
 *
 * هر دو فهرست به **یک فایل فیزیکی مشترک** در پوشهٔ ذخیره‌شده‌ها (getExternalFilesDir) اشاره می‌کنند:
 *  • PDF تازه در پوشه (از هر بخش اپ، از خروجی‌ها، یا ایمپورت کتابخانه) → رکورد «فایل‌های من» ساخته می‌شود.
 *  • PDF اضافه‌شده به «فایل‌های من» (گوشی، لینک، گیت‌هاب) → همان فایل در «ذخیره‌شده‌ها» هم دیده می‌شود.
 *  • حذف از هر طرف → فایل و رکورد (و هایلایت‌ها) هر دو حذف می‌شوند.
 *  • تغییر نام از هر طرف → نام فایل و رکورد با هم عوض می‌شود (پیشرفت مطالعه و هایلایت‌ها می‌مانند).
 *  • جایگزین شدن محتوای فایل (ساخت دوبارهٔ PDF با همان نام) → اندازه و تعداد صفحه به‌روز می‌شود.
 * رکوردهای قدیمیِ کتابخانه (فایل UUID در حافظهٔ خصوصی) یک‌بار به پوشهٔ مشترک منتقل می‌شوند.
 */
object PdfSync {

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private var observer: FileObserver? = null
    private val bad = HashSet<String>()

    @Volatile private var appCtx: Context? = null

    // ───────────────────────── مسیر و نام ─────────────────────────

    fun savedDir(ctx: Context): File =
        (ctx.getExternalFilesDir(null) ?: ctx.filesDir).apply { if (!exists()) mkdirs() }

    fun isPdf(f: File): Boolean = f.isFile && f.name.endsWith(".pdf", ignoreCase = true)

    fun safeName(raw: String): String {
        var s = raw.trim()
        if (s.endsWith(".pdf", ignoreCase = true)) s = s.dropLast(4)
        s = s.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]+"), "_").trim().trim('.').take(80).trim()
        return s.ifBlank { "PDF" }
    }

    fun uniqueFile(dir: File, base: String): File {
        var f = File(dir, "$base.pdf")
        var n = 2
        while (f.exists()) {
            f = File(dir, "$base ($n).pdf")
            n++
        }
        return f
    }

    /** تغییر نام فایل روی دیسک (نام یکتا می‌شود)؛ فایل جدید را برمی‌گرداند. */
    fun renameOnDisk(file: File, newName: String): File {
        val clean = safeName(newName)
        if (file.nameWithoutExtension == clean) return file
        val dest = uniqueFile(file.parentFile ?: file.absoluteFile.parentFile!!, clean)
        if (!file.renameTo(dest)) {
            file.copyTo(dest, overwrite = false)
            file.delete()
        }
        return dest
    }

    private fun entry(ctx: Context): PdfSyncEntryPoint =
        EntryPointAccessors.fromApplication(ctx.applicationContext, PdfSyncEntryPoint::class.java)

    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock { block() }

    // ───────────────────────── شروع و زمان‌بندی ─────────────────────────

    /** یک‌بار هنگام بالا آمدن برنامه: دیده‌بان پوشه + همگام‌سازی اول. */
    fun start(app: Application) {
        appCtx = app
        try {
            val dir = savedDir(app)
            val mask = FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_FROM or
                FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE
            @Suppress("DEPRECATION")
            val o = object : FileObserver(dir.path, mask) {
                override fun onEvent(event: Int, path: String?) {
                    if (path != null && path.endsWith(".pdf", ignoreCase = true)) requestSync()
                }
            }
            o.startWatching()
            observer = o
        } catch (_: Throwable) {
        }
        requestSync(delayMs = 1500)
    }

    /** همگام‌سازی را (با تأخیر کوتاه و ادغام درخواست‌های پشت‌سرهم) در پس‌زمینه اجرا می‌کند. */
    fun requestSync(ctx: Context? = null, delayMs: Long = 500) {
        val c = ctx?.applicationContext ?: appCtx ?: return
        if (appCtx == null) appCtx = c
        synchronized(this) {
            pending?.cancel()
            pending = scope.launch {
                delay(delayMs)
                reconcile(c)
            }
        }
    }

    // ───────────────────────── خروجی‌های برنامه ─────────────────────────

    /**
     * کپی یک PDF ساخته‌شده (مثلاً خروجی فرهنگ واژگان یا اشتراک واژه) در «پی‌دی‌اف‌های ذخیره‌شده».
     * با همان نام قبلی، فایل جایگزین (ویرایش) می‌شود. سپس «فایل‌های من» خودکار به‌روز می‌شود.
     */
    fun saveCopy(ctx: Context, src: File, desiredName: String): File? {
        return try {
            val dir = savedDir(ctx)
            val dest = File(dir, safeName(desiredName) + ".pdf")
            if (src.absoluteFile != dest.absoluteFile) src.copyTo(dest, overwrite = true)
            requestSync(ctx, 0)
            dest
        } catch (_: Throwable) {
            null
        }
    }

    // ───────────────────────── عملیات از «ذخیره‌شده‌ها» ─────────────────────────

    /** حذف فایل و رکورد کتابخانهٔ آن با هم. */
    suspend fun deleteSaved(ctx: Context, file: File): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dao = entry(ctx).pdfDao()
            val rec = dao.all().firstOrNull { File(it.filePath).absolutePath == file.absolutePath }
            if (rec?.source == BuiltInBooks.SOURCE) return@withContext false
            val ok = !file.exists() || file.delete()
            if (ok && rec != null) dao.deleteById(rec.id)
            ok
        }
    }

    /** تغییر نام فایل و رکورد کتابخانهٔ آن با هم. */
    suspend fun renameSaved(ctx: Context, file: File, newName: String): Result<File> = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val dao = entry(ctx).pdfDao()
                val rec = dao.all().firstOrNull { File(it.filePath).absolutePath == file.absolutePath }
                if (rec?.source == BuiltInBooks.SOURCE) {
                    return@withContext Result.failure<File>(IllegalStateException("built-in book"))
                }
                val dest = renameOnDisk(file, newName)
                if (rec != null) dao.updateNameAndPath(rec.id, dest.nameWithoutExtension, dest.absolutePath)
                Result.success(dest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // ───────────────────────── تطبیق ─────────────────────────

    suspend fun reconcile(ctx: Context) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    doReconcile(ctx.applicationContext)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun mounted(dir: File, ctx: Context): Boolean {
        if (dir.absolutePath.startsWith(ctx.filesDir.absolutePath)) return true
        return try {
            Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
        } catch (_: Throwable) {
            true
        }
    }

    private suspend fun doReconcile(app: Context) {
        val ep = entry(app)
        val dao = ep.pdfDao()
        val storage = ep.pdfStorage()
        // کتاب داخلی اپلیکیشن (حذف‌نشدنی): مستقل از پوشهٔ «ذخیره‌شده‌ها»، همیشه اول تضمین می‌شود
        BuiltInBooks.ensure(app, dao, storage)
        val dir = savedDir(app)
        val listing = dir.listFiles() ?: return          // پوشه خوانده نشد → هیچ حذفی انجام نشود
        if (!mounted(dir, app)) return
        val legacyDir = File(app.filesDir, "pdfs")
        val now = System.currentTimeMillis()
        var retry = false

        // ۱) رکوردهای قدیمی (فایل UUID در حافظهٔ خصوصی) → انتقال به پوشهٔ مشترک
        for (r in dao.all()) {
            val f = File(r.filePath)
            if (f.exists() && f.parentFile?.absolutePath == legacyDir.absolutePath) {
                val dest = uniqueFile(dir, safeName(r.name))
                try {
                    f.copyTo(dest, overwrite = false)
                    dao.updatePath(r.id, dest.absolutePath, dest.length())
                    f.delete()
                } catch (_: Exception) {
                    dest.delete()
                }
            }
        }

        val records = dao.all()
        val files = (dir.listFiles() ?: listing).filter { isPdf(it) }
        val knownPaths = records.map { File(it.filePath).absolutePath }.toHashSet()

        // ۲) فایل حذف‌شده ← رکورد حذف؛ فایل تغییرنام‌یافته (هم‌اندازه) ← همان رکورد با نام/مسیر تازه
        val orphans = records.filter { it.source != BuiltInBooks.SOURCE && !File(it.filePath).exists() }
        val newFiles = files.filter { it.absolutePath !in knownPaths }.toMutableList()
        val handled = HashSet<Long>()
        for (o in orphans) {
            val sameSizeOrphans = orphans.count { it.sizeBytes == o.sizeBytes }
            val cands = newFiles.filter { it.length() == o.sizeBytes }
            if (sameSizeOrphans == 1 && cands.size == 1) {
                val nf = cands[0]
                dao.updateNameAndPath(o.id, nf.nameWithoutExtension, nf.absolutePath)
                newFiles.remove(nf)
                handled.add(o.id)
            }
        }
        for (o in orphans) if (o.id !in handled) dao.deleteById(o.id)

        // ۳) فایل تازه ← رکورد تازه در «فایل‌های من»
        for (f in newFiles) {
            if (now - f.lastModified() < 1500 || f.length() == 0L) { retry = true; continue }
            val key = f.absolutePath + ":" + f.lastModified() + ":" + f.length()
            if (key in bad) continue
            try {
                val st = storage.inspect(f, f.nameWithoutExtension)
                dao.insert(
                    PdfEntity(
                        name = st.displayName,
                        source = "LOCAL",
                        filePath = f.absolutePath,
                        sizeBytes = st.sizeBytes,
                        pageCount = st.pageCount,
                        addedAt = now
                    )
                )
            } catch (_: Exception) {
                bad.add(key)
            }
        }

        // ۴) محتوای فایل عوض شده (جایگزینی/ویرایش) ← اندازه و تعداد صفحه به‌روز
        for (r in records) {
            if (r.id in handled || r.source == BuiltInBooks.SOURCE) continue
            val f = File(r.filePath)
            if (!f.exists() || f.length() == r.sizeBytes) continue
            if (now - f.lastModified() < 1500) { retry = true; continue }
            try {
                val st = storage.inspect(f, r.name)
                dao.updateMeta(r.id, st.sizeBytes, st.pageCount, r.lastPage.coerceIn(0, st.pageCount - 1))
            } catch (_: Exception) {
            }
        }

        if (retry) requestSync(delayMs = 1800)
    }
}
