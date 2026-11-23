package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * نصب آیکون: (دانلود یا انتخاب از حافظه) ← اگر zip بود انزیپ ← هر تصویر (jpg/svg/webp/…) ← PNG ۵۱۲×۵۱۲ کم‌حجم ← ذخیره.
 */
object IconInstaller {

    private const val MAX_ENTRIES = 600
    private const val MAX_ENTRY_BYTES = 30L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 200L * 1024L * 1024L

    class Outcome(
        val local: IconStore.Local,
        val inBytes: Int,
        val outBytes: Int,
        val updated: Boolean
    )

    class Batch(val done: List<Outcome>, val failed: List<String>)

    // ---------------------------------------------------------------- انزیپ امن

    /** [(مسیر داخل zip، بایت‌ها)] برای تصویرها؛ zip تودرتو تا دو سطح. هرگز فایلی روی دیسک نمی‌نویسد (zip-slip بی‌اثر). */
    fun extractImages(zip: ByteArray, depth: Int = 0): List<Pair<String, ByteArray>> {
        val out = ArrayList<Pair<String, ByteArray>>()
        var total = 0L
        var count = 0
        try {
            ZipInputStream(ByteArrayInputStream(zip)).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (++count > MAX_ENTRIES) break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/')
                    val base = name.substringAfterLast('/')
                    if (name.startsWith("__MACOSX/") || base.startsWith(".")) continue
                    val ext = IconProcessor.extOf(base)
                    val isZip = ext == "zip" && depth < 2
                    if (ext !in IconProcessor.IMAGE_EXT && !isZip) continue
                    val buf = readCapped(zin, MAX_ENTRY_BYTES) ?: continue
                    total += buf.size
                    if (total > MAX_TOTAL_BYTES) break
                    if (isZip) {
                        try { out += extractImages(buf, depth + 1) } catch (_: IconProcessor.ProcessException) {}
                    } else out += name to buf
                }
            }
        } catch (e: ZipException) {
            throw IconProcessor.ProcessException(AppLang.t("فایل ZIP خراب یا رمزدار است", "The ZIP file is corrupt or encrypted"), e)
        }
        return out
    }

    private fun readCapped(input: InputStream, cap: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > cap) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- نصب

    fun installRemote(ctx: Context, item: IconRemote.RemoteItem, onProgress: (Long, Long) -> Unit): Batch {
        val bytes = IconRemote.download(item, onProgress)
        return installBytes(ctx, bytes, item.file, item)
    }

    fun installUri(ctx: Context, uri: Uri): Batch {
        val app = ctx.applicationContext
        var name = uri.lastPathSegment ?: "icon"
        try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { name = it }
            }
        } catch (_: Exception) {
        }
        val bytes = app.contentResolver.openInputStream(uri)?.use { readCapped(it, IconProcessor.MAX_INPUT_BYTES * 3) }
            ?: throw IconProcessor.ProcessException(AppLang.t("فایل خوانده نشد یا بیش از حد بزرگ است", "Couldn't read the file or it's too large"))
        return installBytes(app, bytes, name, null)
    }

    fun installBytes(ctx: Context, bytes: ByteArray, nameHint: String, remote: IconRemote.RemoteItem?): Batch {
        val app = ctx.applicationContext
        val isZip = IconProcessor.sniff(bytes) == "zip"
        val items: List<Pair<String, ByteArray>> = if (isZip) extractImages(bytes) else listOf(nameHint to bytes)
        if (items.isEmpty()) {
            throw IconProcessor.ProcessException(AppLang.t("هیچ عکسی در این بسته پیدا نشد", "No images were found in this package"))
        }
        val done = ArrayList<Outcome>()
        val failed = ArrayList<String>()
        val used = HashSet<String>()
        val isPack = remote?.kind == IconRemote.Kind.PACK
        for ((name, data) in items) {
            val base = name.substringAfterLast('/')
            try {
                val res = IconProcessor.toIcon(data)
                val id = IconStore.uniqueId(IconStore.safeId(base), used)
                val prev = IconStore.get(app, id)
                val member = if (isPack) remote?.members?.firstOrNull { it.id == id } else null
                val remoteVersion = when {
                    member != null -> member.version
                    !isPack && remote != null -> remote.version
                    else -> 0
                }
                // نسخهٔ نامشخص (مخزن بدون manifest یا فایل دستی): شمارندهٔ محلی +۱ با هر تغییر
                val version = if (remoteVersion > 0) remoteVersion else (prev?.version ?: 0) + 1
                val sig = when {
                    member != null && member.sha.isNotEmpty() -> member.sha
                    !isPack && remote != null -> remote.sig
                    else -> IconStore.sha256Hex(data)
                }
                val title = member?.title?.takeIf { it.isNotBlank() }
                    ?: remote?.takeIf { !isPack }?.title
                    ?: base.substringBeforeLast('.', base)
                val source = if (remote != null) "online" else if (isZip) "zip" else "file"
                val local = IconStore.save(
                    app, id, title, res.png, version, sig,
                    remote?.file ?: "", if (isPack) remote!!.id else "", if (isPack) remote!!.sig else "", source
                )
                done += Outcome(local, res.inputBytes, res.png.size, prev != null)
            } catch (e: IconProcessor.ProcessException) {
                failed += "$base: ${e.message}"
            } catch (e: Throwable) {
                failed += "$base: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        if (done.isEmpty()) {
            throw IconProcessor.ProcessException(failed.firstOrNull() ?: AppLang.t("تبدیل ناموفق بود", "Conversion failed"))
        }
        return Batch(done, failed)
    }
}
