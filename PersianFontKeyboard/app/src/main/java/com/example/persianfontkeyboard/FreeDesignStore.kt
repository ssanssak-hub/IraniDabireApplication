package com.example.persianfontkeyboard

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object FreeDesignStore {

    const val FOLDER = "FreeDesigns"

    fun dir(context: Context): File {
        val parent = context.getExternalFilesDir(null) ?: context.filesDir
        val d = File(parent, FOLDER)
        if (!d.exists()) d.mkdirs()
        return d
    }

    // ---------- پروژه‌های قابل ویرایش و پیش‌نویس ----------

    private const val PROJECTS = "Projects"

    fun projectsDir(context: Context): File {
        val d = File(dir(context), PROJECTS)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun newProjectDir(context: Context): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        var d = File(projectsDir(context), "project_$stamp")
        var n = 1
        while (d.exists()) {
            d = File(projectsDir(context), "project_${stamp}_$n")
            n++
        }
        d.mkdirs()
        return d
    }

    fun listProjects(context: Context): List<File> =
        projectsDir(context).listFiles { f -> FreeDesignProject.isProject(f) }
            ?.sortedByDescending { File(it, FreeDesignProject.JSON_NAME).lastModified() } ?: emptyList()

    fun draftDir(context: Context): File = File(context.filesDir, "free_design_draft")

    fun hasDraft(context: Context): Boolean = FreeDesignProject.isProject(draftDir(context))

    fun clearDraft(context: Context) {
        draftDir(context).deleteRecursively()
    }

    /** کپی فایل خروجی در گالری گوشی (Pictures/Movies › DabireIrani). فقط اندروید ۱۰ به بالا. */
    fun saveToPhone(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val mime = mime(file)
        val video = mime.startsWith("video/")
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val root = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$root/DabireIrani")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return false
        return try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                resolver.delete(uri, null, null)
                false
            } else {
                out.use { o -> file.inputStream().use { it.copyTo(o) } }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            }
        } catch (_: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            false
        }
    }

    fun newFile(context: Context, prefix: String, ext: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val d = dir(context)
        var f = File(d, "${prefix}_$stamp.$ext")
        var n = 1
        while (f.exists()) {
            f = File(d, "${prefix}_${stamp}_$n.$ext")
            n++
        }
        return f
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun mime(file: File): String {
        val ext = file.extension.lowercase(Locale.US)
        return when (ext) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "zip" -> "application/zip"
            "psd" -> "image/vnd.adobe.photoshop"
            "ai" -> "application/illustrator"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun isVideo(file: File): Boolean {
        val m = mime(file)
        return m.startsWith("video/") || file.extension.equals("gif", true)
    }

    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime(file)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, AppLang.t("اشتراک‌گذاری طراحی", "Share design"))
    }

    /** اشتراک چند فایل خروجی با هم (پروژه‌ها شامل نمی‌شوند). */
    fun shareMultipleIntent(context: Context, files: List<File>): Intent {
        val uris = ArrayList<android.net.Uri>()
        for (f in files) {
            uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
        }
        val allImages = files.all { mime(it).startsWith("image/") }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (allImages) "image/*" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, AppLang.t("اشتراک‌گذاری طراحی‌ها", "Share designs"))
    }

    /** حذف نویسه‌های ممنوع در نام فایل. */
    fun cleanName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), " ").replace(Regex("\\s+"), " ").trim().take(60)

    /** تغییر نام یک خروجی (پسوند حفظ می‌شود). نتیجه: فایل جدید یا null اگر ممکن نبود. */
    fun renameFile(file: File, newBaseName: String): File? {
        val base = cleanName(newBaseName)
        if (base.isEmpty()) return null
        val ext = file.extension
        val target = File(file.parentFile, if (ext.isEmpty()) base else "$base.$ext")
        if (target.exists() && target.absolutePath != file.absolutePath) return null
        return if (file.renameTo(target)) target else null
    }

    fun viewIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // ---------- اشتراک‌گذاری گروهی با ساخت فایل ZIP ----------

    /**
     * چند فایل یا پوشهٔ پروژه را در یک فایل ZIP بسته‌بندی می‌کند و مسیر آن را برمی‌گرداند.
     * فایل ZIP داخل cacheDir/share ساخته می‌شود تا از طریق FileProvider قابل اشتراک باشد.
     * @throws Exception اگر ساخت ZIP ناموفق باشد.
     */
    fun createShareArchive(context: Context, files: List<File>): File {
        require(files.isNotEmpty()) { AppLang.t("فهرست فایل‌ها خالی است", "The file list is empty") }

        val shareDir = File(context.cacheDir, "share").apply {
            if (!exists()) mkdirs()
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val zip = File(shareDir, "DabireIrani_$stamp.zip")
        if (zip.exists()) zip.delete()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zip))).use { out ->
            val usedNames = HashSet<String>()
            for (f in files) {
                if (f.isDirectory) {
                    // پروژه: کل محتوا با پیشوند نام پوشه
                    val rootName = uniqueEntryName(f.name, usedNames)
                    val base = f.toPath()
                    f.walkTopDown().filter { it.isFile }.forEach { child ->
                        val relative = base.relativize(child.toPath()).toString().replace(File.separatorChar, '/')
                        val entryName = "$rootName/$relative"
                        out.putNextEntry(ZipEntry(entryName))
                        child.inputStream().use { it.copyTo(out) }
                        out.closeEntry()
                    }
                } else if (f.isFile) {
                    val entryName = uniqueEntryName(f.name, usedNames)
                    out.putNextEntry(ZipEntry(entryName))
                    f.inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
        return zip
    }

    private fun uniqueEntryName(raw: String, used: MutableSet<String>): String {
        var name = raw.ifBlank { "file" }
        if (used.add(name)) return name
        var i = 1
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        while (true) {
            val candidate = "${base}_$i$ext"
            if (used.add(candidate)) return candidate
            i++
        }
    }
}
