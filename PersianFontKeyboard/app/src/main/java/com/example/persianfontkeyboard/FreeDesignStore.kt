package com.example.persianfontkeyboard

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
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
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun isVideo(file: File): Boolean {
        val m = mime(file)
        return m.startsWith("video/") || file.extension.equals("gif", true)
    }

    fun createShareArchive(context: Context, files: List<File>): File {
        if (files.isEmpty()) throw IllegalArgumentException("No files")
        val shareDir = File(dir(context), ".shared").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val archive = File(shareDir, "designs_shared_$stamp.zip")
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            files.forEachIndexed { index, file ->
                if (!file.exists()) return@forEachIndexed
                val baseName = sanitizeArchiveName(
                    if (file.isDirectory && FreeDesignProject.isProject(file))
                        FreeDesignProject.getName(file) else file.name
                ).ifEmpty { "design_$index" }
                if (file.isDirectory) {
                    file.walkTopDown().filter { it.isFile }.forEach { child ->
                        val rel = child.relativeTo(file).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry("$baseName/$rel"))
                        child.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                } else {
                    zip.putNextEntry(ZipEntry(baseName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return archive
    }

    private fun sanitizeArchiveName(value: String): String =
        value.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)

    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime(file)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "اشتراک‌گذاری طراحی")
    }

    fun viewIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
