package com.example.persianfontkeyboard.dictionary

import android.content.Context
import java.io.File
import java.io.InputStream

/**
 * فایل‌های پیوست «تالار عمومی آفلاین» روی حافظهٔ داخلی برنامه (files/talar_files).
 * نام هر فایل همان شناسهٔ فایل ([OfflineAttach.fid]) است؛ پسوند در نام پیوست می‌ماند.
 * فایل‌هایی که دیگر هیچ پیام یا «ذخیره‌شده»ای به آن‌ها اشاره نمی‌کند پاک می‌شوند.
 */
object OfflineTalarFiles {

    private const val DIR = "talar_files"
    private const val TMP_SUFFIX = ".part"

    /** بیشترین حجم کل فایل‌های نگهداری‌شده؛ بیشتر از آن قدیمی‌ترین‌ها (غیر ذخیره‌شده) پاک می‌شوند. */
    private const val MAX_TOTAL_BYTES = 400L * 1024 * 1024

    private fun dir(c: Context): File = File(c.applicationContext.filesDir, DIR).apply { mkdirs() }

    /** مسیر نهایی فایل؛ فقط برای شناسهٔ معتبر. */
    fun fileFor(c: Context, fid: String): File? {
        if (!OfflineTalarProtocol.isValidFileId(fid)) return null
        return File(dir(c), fid)
    }

    fun tempFor(c: Context, fid: String): File? {
        if (!OfflineTalarProtocol.isValidFileId(fid)) return null
        return File(dir(c), fid + TMP_SUFFIX)
    }

    /** فایل کامل و آمادهٔ استفاده، یا null. */
    fun get(c: Context, fid: String): File? = fileFor(c, fid)?.takeIf { it.isFile && it.length() > 0L }

    fun has(c: Context, fid: String): Boolean = get(c, fid) != null

    /** فایلی از بیرون (مثلاً ضبط‌شده) را با شناسهٔ [fid] در ذخیرهٔ تالار می‌گذارد. */
    fun adopt(c: Context, fid: String, src: File): File? {
        val dst = fileFor(c, fid) ?: return null
        return try {
            if (!src.renameTo(dst)) {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
            dst
        } catch (_: Exception) {
            dst.delete()
            null
        }
    }

    /**
     * جریان ورودی را در ذخیرهٔ تالار می‌نویسد؛ اگر از [maxBytes] بیشتر شد یا اندازه با [expected] نخواند، دور ریخته می‌شود.
     * [onProgress] با تعداد بایت‌های خوانده‌شده صدا زده می‌شود (روی همان نخ).
     * @return فایل نهایی یا null
     */
    fun receive(c: Context, fid: String, input: InputStream, expected: Long, maxBytes: Long, onProgress: (Long) -> Unit): File? {
        val tmp = tempFor(c, fid) ?: return null
        val dst = fileFor(c, fid) ?: return null
        var total = 0L
        try {
            tmp.outputStream().use { out ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes || total > expected) throw java.io.IOException("too big")
                    out.write(buf, 0, n)
                    onProgress(total)
                }
            }
            if (total != expected) {
                tmp.delete()
                return null
            }
            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            return dst
        } catch (_: Exception) {
            tmp.delete()
            return null
        } finally {
            try { input.close() } catch (_: Exception) { }
        }
    }

    /** کپی یک جریان محلی (فایل انتخاب‌شده) در ذخیرهٔ تالار؛ اندازه از [maxBytes] بیشتر شد null. */
    fun copyIn(c: Context, fid: String, input: InputStream, maxBytes: Long): File? {
        val tmp = tempFor(c, fid) ?: return null
        val dst = fileFor(c, fid) ?: return null
        var total = 0L
        try {
            tmp.outputStream().use { out ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw java.io.IOException("too big")
                    out.write(buf, 0, n)
                }
            }
            if (total == 0L) {
                tmp.delete()
                return null
            }
            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            return dst
        } catch (_: Exception) {
            tmp.delete()
            return null
        } finally {
            try { input.close() } catch (_: Exception) { }
        }
    }

    /** فایل‌های بی‌صاحب و بخش‌های نیمه‌کاره را پاک می‌کند؛ اگر حجم از سقف گذشت قدیمی‌ترین‌های بی‌پیام را هم. */
    fun cleanOrphans(c: Context, referenced: Set<String>) {
        val files = dir(c).listFiles() ?: return
        val now = System.currentTimeMillis()
        // پیوست‌های محلیِ تالار آنلاین هم صاحب دارند
        @Suppress("NAME_SHADOWING")
        val referenced = referenced + TalarLocalOutbox.referencedFileIds(c) + SavedLocal.referencedFileIds(c)
        for (f in files) {
            if (f.name.endsWith(TMP_SUFFIX)) {
                if (now - f.lastModified() > 10 * 60 * 1000L) f.delete()
            } else if (f.name !in referenced) {
                f.delete()
            }
        }
        var total = 0L
        val left = (dir(c).listFiles() ?: return).filter { !it.name.endsWith(TMP_SUFFIX) }
        left.forEach { total += it.length() }
        if (total > MAX_TOTAL_BYTES) {
            for (f in left.sortedBy { it.lastModified() }) {
                if (total <= MAX_TOTAL_BYTES) break
                total -= f.length()
                f.delete()
            }
        }
    }

    fun clearAll(c: Context) {
        val keep = TalarLocalOutbox.referencedFileIds(c) + SavedLocal.referencedFileIds(c)
        dir(c).listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }
}
