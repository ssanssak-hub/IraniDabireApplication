package com.example.persianfontkeyboard

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File

/**
 * ذخیرهٔ فایل‌های ساخته‌شده در جای عمومی گوشی (گالری / پوشهٔ دانلودها).
 *
 * فیلم‌ها و فایل‌های SRT برنامه در پوشهٔ اختصاصی برنامه ساخته می‌شوند که کاربر از گالری و مدیر فایل
 * آن را نمی‌بیند. این‌جا با MediaStore نسخه‌ای در پوشهٔ عمومی ذخیره می‌شود (نیاز به مجوز ندارد).
 * فقط اندروید ۱۰ و بالاتر؛ در نسخه‌های پایین‌تر false برمی‌گردد و صفحه کاربر را به اشتراک‌گذاری هدایت می‌کند.
 */
object MediaExport {

    private const val FOLDER = "DabireIrani"

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** فیلم را در گالری (پوشهٔ Movies) ذخیره می‌کند. */
    fun saveVideoToGallery(context: Context, src: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return saveQ(context, src, src.name, "video/mp4", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MOVIES)
    }

    /** مثل بالا، ولی با نوع MIME دلخواه (برای فیلم‌های دانلودشدهٔ mkv، webm و ...) و نام فایل واقعی. */
    fun saveVideoToGallery(context: Context, src: File, mime: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return saveQ(context, src, src.name, mime, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MOVIES)
    }

    /** فایل را در پوشهٔ عمومی «دانلودها» ذخیره می‌کند؛ با [subFolder] داخل زیرپوشهٔ آن (Download/DabireIrani/[subFolder]). */
    fun saveToDownloads(context: Context, src: File, mime: String, subFolder: String? = null): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return saveQ(context, src, src.name, mime, MediaStore.Downloads.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_DOWNLOADS, subFolder)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveQ(
        context: Context, src: File, name: String, mime: String, collection: Uri, baseDir: String, subFolder: String? = null
    ): Boolean {
        val resolver = context.contentResolver
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (subFolder.isNullOrBlank()) "$baseDir/$FOLDER" else "$baseDir/$FOLDER/$subFolder"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = resolver.insert(collection, values) ?: return false
            resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } } ?: return false
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (_: Exception) {
            // کپی نیمه‌کاره نباید در گالری بماند
            try {
                uri?.let { resolver.delete(it, null, null) }
            } catch (_: Exception) {
            }
            false
        }
    }
}
