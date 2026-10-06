package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FreeDesignStore {

    const val FOLDER = "FreeDesigns"

    fun dir(context: Context): File {
        val parent = context.getExternalFilesDir(null) ?: context.filesDir
        val d = File(parent, FOLDER)
        if (!d.exists()) d.mkdirs()
        return d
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
