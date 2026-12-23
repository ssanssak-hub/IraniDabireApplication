package com.example.persianfontkeyboard.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.example.persianfontkeyboard.dictionary.OfflineTalarMedia
import java.io.File
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream
import java.util.zip.ZipInputStream

/** هر نوع فایلی را به متن برای مدل تبدیل می‌کند. خط اول همیشه نام و اندازهٔ فایل است. فقط از نخ پس‌زمینه. */
object AttachReader {
    /** متنی که به مدل داده می‌شود و (برای عکس و فیلم) نسخهٔ کوچک تصویر. */
    class Attachment(val text: String, val image: String?)

    fun read(c: Context, uri: Uri, progress: (String) -> Unit): Attachment {
        var name = uri.lastPathSegment.orEmpty()
        var size = -1L
        c.contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) {
                it.getColumnIndex(OpenableColumns.DISPLAY_NAME).let { i -> if (i >= 0) name = it.getString(i) ?: name }
                it.getColumnIndex(OpenableColumns.SIZE).let { i -> if (i >= 0 && !it.isNull(i)) size = it.getLong(i) }
            }
        }
        val type = c.contentResolver.getType(uri).orEmpty()
        val head = name + (if (size >= 0) " (${maxOf(1, size / 1024)} کیلوبایت)" else "")
        var image: String? = null
        val body = runCatching {
            when {
                type.startsWith("image/") -> { image = saveImage(c, decode(c, uri)); ocr(c, image!!) }
                type.startsWith("audio/") || type.startsWith("video/") -> {
                    if (type.startsWith("video/")) image = runCatching { frame(c, uri) }.getOrNull()
                    if (type.startsWith("audio/")) image = runCatching { AudioWav.make(c, uri) }.getOrNull()
                    speech(c, uri, name, progress)
                }
                else -> document(c, uri, type)
            }
        }.getOrElse { "(خواندن ناموفق بود: ${it.message})" }.trim()
        return Attachment(head + "\n" + body.ifEmpty { "(محتوای این فایل برای مدل خواندنی نیست؛ فقط نام و نوع آن معلوم است: $type)" }, image)
    }

    private fun decode(c: Context, uri: Uri): Bitmap {
        fun open() = c.contentResolver.openInputStream(uri)!!
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = 1
        while (maxOf(o.outWidth, o.outHeight) / o.inSampleSize > 1600) o.inSampleSize *= 2
        o.inJustDecodeBounds = false
        val bitmap = open().use { BitmapFactory.decodeStream(it, null, o) }!!
        val turn = open().use { ExifInterface(it).rotationDegrees }
        return if (turn == 0) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
    }

    private fun saveImage(c: Context, bitmap: Bitmap): String {
        val dir = File(c.noBackupFilesDir, "assistant_media").apply { mkdirs() }
        val file = File(dir, "${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file.path
    }

    private fun frame(c: Context, uri: Uri): String {
        val m = MediaMetadataRetriever()
        try {
            m.setDataSource(c, uri)
            return saveImage(c, m.getFrameAtTime(1_000_000)!!)
        } finally { m.release() }
    }

    private fun ocr(c: Context, image: String): String {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val text = try { Tasks.await(client.process(InputImage.fromFilePath(c, Uri.fromFile(File(image))))).text } finally { client.close() }
        return "تصویر پیوست است." + if (text.isBlank()) "" else " نوشته‌های لاتین داخل آن:\n$text"
    }

    /** گفتار داخل فایل با همان «موتور تبدیل صدا به متن» برنامه (فارسی هم). */
    private fun speech(c: Context, uri: Uri, name: String, progress: (String) -> Unit): String {
        val temp = File(c.cacheDir, "assistant_in." + name.substringAfterLast('.', "bin"))
        try {
            c.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
            val said = OfflineTalarMedia.transcribe(c, temp, OfflineTalarMedia.SttCancel()) { p, _ -> progress("تبدیل گفتار به متن: $p٪") }
            return if (said.isBlank()) "(گفتاری تشخیص داده نشد)" else "متن گفتار داخل فایل:\n$said"
        } finally { temp.delete() }
    }

    private fun document(c: Context, uri: Uri, type: String): String {
        fun open() = c.contentResolver.openInputStream(uri)!!
        if (type == "application/pdf") {
            PDFBoxResourceLoader.init(c.applicationContext)
            return open().use { input -> PDDocument.load(input).use { PDFTextStripper().apply { endPage = 50 }.getText(it) } }
        }
        val start = ByteArray(4096)
        val n = open().use { it.read(start) }.coerceAtLeast(0)
        fun isTar(b: ByteArray) = b.size > 262 && String(b, 257, 5) == "ustar"
        if (n > 1 && start[0] == '7'.code.toByte() && start[1] == 'z'.code.toByte()) return sevenZip(c, uri)
        if (n > 3 && String(start, 0, 4) == "Rar!") return rar(c, uri)
        if (isTar(start)) return open().use(::tarText)
        if (n > 1 && start[0] == 0x1f.toByte() && start[1] == 0x8b.toByte()) {
            val head = ByteArray(512)
            java.util.zip.GZIPInputStream(open()).use { java.io.DataInputStream(it).runCatching { readFully(head) } }
            if (isTar(head)) return java.util.zip.GZIPInputStream(open()).use(::tarText)
        }
        return when {
            n > 1 && start[0] == 'P'.code.toByte() && start[1] == 'K'.code.toByte() -> open().use(::zipText)
            n > 1 && start[0] == 0x1f.toByte() && start[1] == 0x8b.toByte() -> open().use { limited(java.util.zip.GZIPInputStream(it)) }
            (0 until n).any { start[it] == 0.toByte() } -> open().use(::strings)
            else -> open().use { limited(it) }
        }
    }

    /** فایل دودویی (doc و xls قدیمی، apk و …): فقط رشته‌های خواندنی آن. */
    private fun strings(input: InputStream): String {
        val bytes = ByteArray(1_000_000)
        var n = 0
        while (n < bytes.size) { val r = input.read(bytes, n, bytes.size - n); if (r < 0) break; n += r }
        fun find(s: String) = Regex("[\\p{L}\\p{N}\\p{P} \u200c]{5,}").findAll(s).map { it.value.trim() }
            .filter { v -> v.count { it in 'a'..'z' || it in 'A'..'Z' || it in '\u0600'..'\u06FF' } > v.length / 2 }
        val found = (find(String(bytes, 0, n, Charsets.UTF_8)) + find(String(bytes, 0, n, Charsets.UTF_16LE))).joinToString("\n").take(20_000)
        return if (found.isBlank()) "" else "فایل دودویی است؛ نوشته‌های خواندنی آن:\n$found"
    }

    private fun tarText(input: InputStream): String {
        val out = StringBuilder()
        val tar = org.apache.commons.compress.archivers.tar.TarArchiveInputStream(input)
        var count = 0
        while (out.length < 200_000 && count++ < 300) {
            val e = tar.nextEntry ?: break
            out.append("• ").append(e.name).append('\n')
            if (!e.isDirectory && e.name.substringAfterLast('.').lowercase() in TEXT) out.append(limited(tar, 20_000)).append('\n')
        }
        return out.toString()
    }

    /** فقط فهرست؛ چیزی از حالت فشرده خارج نمی‌شود. RAR5 پشتیبانی نمی‌شود. */
    private fun rar(c: Context, uri: Uri): String {
        val temp = File(c.cacheDir, "assistant_in.rar")
        try {
            c.contentResolver.openInputStream(uri)!!.use { i -> temp.outputStream().use { i.copyTo(it) } }
            return com.github.junrar.Archive(temp).use { a ->
                "فهرست فایل‌های داخل rar:\n" + a.fileHeaders.take(300).joinToString("\n") { "• ${it.fileName}" }
            }
        } finally { temp.delete() }
    }

    private fun sevenZip(c: Context, uri: Uri): String {
        val temp = File(c.cacheDir, "assistant_in.7z")
        try {
            c.contentResolver.openInputStream(uri)!!.use { i -> temp.outputStream().use { i.copyTo(it) } }
            return org.apache.commons.compress.archivers.sevenz.SevenZFile.builder().setFile(temp).setMaxMemoryLimitKb(65_536).get().use { z ->
                "فهرست فایل‌های داخل 7z:\n" + z.entries.take(300).joinToString("\n") { "• ${it.name}" }
            }
        } finally { temp.delete() }
    }

    /** docx، pptx، xlsx و odt متن خودشان را می‌دهند؛ zip معمولی فهرست فایل‌ها و متن فایل‌های متنی را. */
    fun zipText(input: InputStream): String {
        val office = StringBuilder()
        val plain = StringBuilder()
        val zip = ZipInputStream(input)
        var count = 0
        while (office.length + plain.length < 400_000 && count < 300) {
            val entry = zip.nextEntry ?: break
            if (entry.isDirectory) continue
            count++
            val n = entry.name
            if (n == "word/document.xml" || n == "xl/sharedStrings.xml" || n == "content.xml" || n.matches(Regex("ppt/slides/slide\\d+\\.xml"))) {
                office.append(ChatLogic.plain(limited(zip, 400_000).replace(Regex("</(w:p|a:p|text:p|si)>"), "\n"))).append('\n')
            } else {
                plain.append("• ").append(n).append('\n')
                if (n.substringAfterLast('.').lowercase() in TEXT) plain.append(limited(zip, 20_000)).append('\n')
            }
        }
        return (if (office.isNotEmpty()) office else plain).toString()
    }

    private val TEXT = setOf("txt", "md", "json", "xml", "csv", "html", "css", "js", "ts", "kt", "java", "py", "c", "cpp", "h", "gradle", "yml", "yaml", "srt", "vtt", "ini", "log", "sh", "xhtml", "dart", "swift", "rs", "go", "php", "sql")

    /** سقف نویسه‌ها تا فایل بزرگ حافظه را پر نکند. جریان را نمی‌بندد. */
    fun limited(input: InputStream, max: Int = 400_000): String {
        val reader = input.reader()
        val out = StringBuilder()
        val buffer = CharArray(8192)
        while (out.length < max) {
            val n = reader.read(buffer)
            if (n < 0) break
            out.append(buffer, 0, n)
        }
        return out.toString()
    }
}
