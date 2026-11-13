package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.File
import java.io.IOException
import java.util.UUID
import com.example.persianfontkeyboard.AppLang

/**
 * ذخیرهٔ فایل‌های صوتی دستی واژه‌ها (ضبط‌شده، انتخاب‌شده از حافظه یا ساخته‌شده با موتور گفتار)
 * در پوشهٔ خصوصی برنامه (files/word_audio). در دیتابیس فقط «نام فایل» نگه داشته می‌شود.
 */
object AudioStore {
    const val MAX_LOCAL_BYTES = 3L * 1024 * 1024

    /** سقف جاسازی صدا در فایل JSON / اشتراک‌گذاری (هر واژه). */
    const val EMBED_FILE_BYTES = 1024 * 1024

    /** سقف جاسازی صدا در پشتیبان ابری (هر قطعه کمتر از ۲۵۰ هزار نویسه است). */
    const val EMBED_CLOUD_BYTES = 120 * 1024

    private fun dir(c: Context) = File(c.filesDir, "word_audio").apply { mkdirs() }

    fun file(c: Context, name: String): File? {
        if (name.isBlank()) return null
        val f = File(dir(c), File(name).name)
        return if (f.exists() && f.isFile) f else null
    }

    fun exists(c: Context, name: String): Boolean = file(c, name) != null

    private fun cleanExt(ext: String?): String {
        val e = ext.orEmpty().lowercase().filter { it.isLetterOrDigit() }.take(5)
        return e.ifEmpty { "m4a" }
    }

    private fun newName(ext: String?) = "v_${UUID.randomUUID()}.${cleanExt(ext)}"

    /** فایل موقت (در کش) برای ضبط یا دریافت پیش از ذخیرهٔ نهایی. */
    fun tempFile(c: Context, ext: String): File =
        File(c.cacheDir, "voice_tmp_${System.currentTimeMillis()}_${(0..999).random()}.${cleanExt(ext)}")

    /** فایل موقت را به ذخیرهٔ دائمی می‌برد و نام نهایی را برمی‌گرداند. */
    fun adopt(c: Context, tmp: File): String {
        val name = newName(tmp.extension)
        val dst = File(dir(c), name)
        if (!tmp.renameTo(dst)) {
            tmp.copyTo(dst, overwrite = true)
            tmp.delete()
        }
        return name
    }

    private fun extFromMime(mime: String): String? = when (mime.lowercase()) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac", "audio/aacp" -> "m4a"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/amr" -> "amr"
        "audio/3gpp" -> "3gp"
        "audio/webm" -> "webm"
        "audio/flac", "audio/x-flac" -> "flac"
        else -> null
    }

    /** فایل انتخاب‌شده از حافظه را در کش کپی می‌کند (حداکثر ۳ مگابایت) و آن را بررسی می‌کند. */
    fun importUri(c: Context, uri: Uri): File {
        val mime = c.contentResolver.getType(uri).orEmpty()
        val ext = extFromMime(mime)
            ?: uri.lastPathSegment?.substringAfterLast('.', "")?.takeIf { it.length in 2..4 }
            ?: "m4a"
        val tmp = tempFile(c, ext)
        var total = 0L
        val input = c.contentResolver.openInputStream(uri) ?: throw IOException(AppLang.t("فایل خوانده نشد.", "The file couldn't be read."))
        input.use { ins ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_LOCAL_BYTES) {
                        out.close()
                        tmp.delete()
                        throw IOException(AppLang.t("حجم فایل صوتی بیش از ۳ مگابایت است.", "The audio file is larger than 3 MB."))
                    }
                    out.write(buf, 0, n)
                }
            }
        }
        if (durationMs(tmp) <= 0L) {
            tmp.delete()
            throw IOException(AppLang.t("این فایل، صوت معتبری نیست.", "This file isn't valid audio."))
        }
        return tmp
    }

    fun durationMs(f: File): Long = try {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            r.release()
        }
    } catch (e: Exception) {
        0L
    }

    fun delete(c: Context, name: String) {
        if (name.isBlank()) return
        File(dir(c), File(name).name).delete()
    }

    /** نسخهٔ مستقل از یک فایل صوتی (برای کپی واژه/دیکشنری)؛ اگر فایل نبود رشتهٔ خالی. */
    fun duplicate(c: Context, name: String): String {
        val src = file(c, name) ?: return ""
        val dstName = newName(src.extension)
        return try {
            src.copyTo(File(dir(c), dstName), overwrite = false)
            dstName
        } catch (e: Exception) {
            ""
        }
    }

    /** فایل‌هایی که به هیچ واژه‌ای وصل نیستند و بیش از یک روز از ساختشان گذشته پاک می‌شوند. */
    fun cleanOrphans(c: Context, keep: Set<String>) {
        val cutoff = System.currentTimeMillis() - 24L * 3600 * 1000
        dir(c).listFiles()?.forEach { if (it.name !in keep && it.lastModified() < cutoff) it.delete() }
        c.cacheDir.listFiles()?.forEach {
            if (it.name.startsWith("voice_tmp_") && it.lastModified() < cutoff) it.delete()
        }
    }

    /** (پسوند، Base64) برای جاسازی در JSON؛ اگر فایل نبود یا بزرگ‌تر از limit بود null. */
    fun embed(c: Context, name: String, limit: Int): Pair<String, String>? {
        val f = file(c, name) ?: return null
        if (f.length() > limit) return null
        return try {
            cleanExt(f.extension) to Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    /** فایل صوتی دانلودشده را (اگر خالی یا بزرگ‌تر از سقف نباشد) به ذخیرهٔ دائمی کپی می‌کند؛ نام فایل یا "". */
    fun importFile(c: Context, src: File): String {
        if (!src.isFile || src.length() <= 0L || src.length() > MAX_LOCAL_BYTES) return ""
        val name = newName(src.extension)
        return try {
            src.copyTo(File(dir(c), name), overwrite = false)
            name
        } catch (e: Exception) {
            ""
        }
    }

    /** صدای جاسازی‌شده در JSON را ذخیره می‌کند و نام فایل را برمی‌گرداند (در خطا رشتهٔ خالی). */
    fun saveEmbedded(c: Context, ext: String?, b64: String?): String {
        if (b64.isNullOrBlank()) return ""
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            if (bytes.isEmpty() || bytes.size > MAX_LOCAL_BYTES) return ""
            val name = newName(ext)
            File(dir(c), name).writeBytes(bytes)
            name
        } catch (e: Exception) {
            ""
        }
    }
}
