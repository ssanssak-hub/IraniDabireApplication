package com.example.persianfontkeyboard.wordgame.puzzle

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * بارگیری و آماده‌سازی تصویر جورچین (همه‌چیز مربعی ۱۰۸۰×۱۰۸۰ می‌شود).
 * همهٔ تابع‌های این شیء مسدودکننده‌اند و باید در نخ پس‌زمینه (Dispatchers.IO) صدا زده شوند.
 * بدون هیچ کتابخانهٔ بیرونی: HttpURLConnection + BitmapFactory.
 */
object PuzzleImages {
    const val SIDE = 1080
    private const val MAX_BYTES = 30L * 1024 * 1024
    private const val UA = "PersianFontKeyboard-PicturePuzzle/1.0 (Android; https://github.com/ssanssak-hub)"

    private fun cacheDir(c: Context): File = File(c.cacheDir, "puzzle").apply { mkdirs() }

    fun cachedFile(c: Context, img: PuzzleImage): File =
        if (img.isCustom) PuzzleStore.customFile(c, img.id) else File(cacheDir(c), img.id + ".jpg")

    fun isCached(c: Context, img: PuzzleImage): Boolean = cachedFile(c, img).let { it.exists() && it.length() > 0 }

    /** تصویر مربعی آمادهٔ پازل: از حافظهٔ گوشی، یا (بار اول) از اینترنت. */
    @Throws(IOException::class)
    fun load(c: Context, img: PuzzleImage): Bitmap {
        val f = cachedFile(c, img)
        if (f.exists() && f.length() > 0) {
            decodeFile(f)?.let { return squareCrop(it) }
        }
        if (img.isCustom) throw IOException("image file is missing")
        val url = img.directUrl.ifBlank { resolveWikipediaImage(img.wikiTitle) }
        val tmp = File(cacheDir(c), img.id + ".tmp")
        try {
            download(url, tmp)
            val raw = decodeFile(tmp) ?: throw IOException("cannot decode the image")
            val sq = squareCrop(raw)
            save(sq, f)
            return sq
        } finally {
            tmp.delete()
        }
    }

    /** عکس انتخاب‌شده از گالری گوشی. */
    @Throws(IOException::class)
    fun importUri(c: Context, uri: Uri): Bitmap {
        val tmp = File(cacheDir(c), "import.tmp")
        try {
            val input = c.contentResolver.openInputStream(uri) ?: throw IOException("cannot open the picture")
            input.use { i -> tmp.outputStream().use { o -> copyLimited(i, o) } }
            val raw = decodeFile(tmp) ?: throw IOException("cannot decode the image")
            return squareCrop(raw)
        } finally {
            tmp.delete()
        }
    }

    /** عکس از یک پیوند https. */
    @Throws(IOException::class)
    fun importUrl(c: Context, url: String): Bitmap {
        val tmp = File(cacheDir(c), "import.tmp")
        try {
            download(url, tmp)
            val raw = decodeFile(tmp) ?: throw IOException("the link is not an image")
            return squareCrop(raw)
        } finally {
            tmp.delete()
        }
    }

    fun saveCustom(c: Context, id: String, bmp: Bitmap) = save(bmp, PuzzleStore.customFile(c, id))

    /** تصویر کوچک برای فهرست (فقط اگر پیش‌تر روی گوشی ذخیره شده باشد). */
    fun thumb(c: Context, img: PuzzleImage, px: Int): Bitmap? {
        val f = cachedFile(c, img)
        if (!f.exists()) return null
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) {
                null
            } else {
                var s = 1
                while (minOf(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
            }
        } catch (e: Exception) {
            null
        }
    }

    // ───────── ابزارهای درونی ─────────

    private fun resolveWikipediaImage(title: String): String {
        val api = "https://en.wikipedia.org/w/api.php?action=query&format=json&redirects=1" +
            "&prop=pageimages&piprop=thumbnail&pithumbsize=1400&titles=" + URLEncoder.encode(title, "UTF-8")
        val text = httpText(api)
        try {
            val pages = JSONObject(text).getJSONObject("query").getJSONObject("pages")
            val keys = pages.keys()
            while (keys.hasNext()) {
                val src = pages.getJSONObject(keys.next()).optJSONObject("thumbnail")?.optString("source").orEmpty()
                if (src.startsWith("https://")) return src
            }
        } catch (e: Exception) {
            throw IOException("bad response from the image service")
        }
        throw IOException("no image found for $title")
    }

    private fun open(url: String): HttpURLConnection {
        if (!url.startsWith("https://")) throw IOException("only https links are supported")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 25000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", UA)
        return conn
    }

    private fun httpText(url: String): String {
        val conn = open(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, dest: File) {
        val conn = open(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            conn.inputStream.use { i -> dest.outputStream().use { o -> copyLimited(i, o) } }
        } finally {
            conn.disconnect()
        }
    }

    private fun copyLimited(i: InputStream, o: OutputStream) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = i.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) throw IOException("the image is too large")
            o.write(buf, 0, n)
        }
    }

    private fun decodeFile(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        val m = minOf(o.outWidth, o.outHeight)
        while (m / (s * 2) >= SIDE) s *= 2
        val o2 = BitmapFactory.Options().apply {
            inSampleSize = s
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(f.path, o2) ?: return null
        return rotateByExif(bmp, f)
    }

    private fun rotateByExif(b: Bitmap, f: File): Bitmap {
        val o = try {
            ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val m = Matrix()
        when (o) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return b
        }
        return try {
            Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        } catch (e: Exception) {
            b
        }
    }

    /** برش مرکزیِ مربعی و تبدیل به SIDE×SIDE. */
    private fun squareCrop(b: Bitmap): Bitmap {
        val m = minOf(b.width, b.height)
        val x = (b.width - m) / 2
        val y = (b.height - m) / 2
        val crop = if (b.width == m && b.height == m) b else Bitmap.createBitmap(b, x, y, m, m)
        return if (m == SIDE) crop else Bitmap.createScaledBitmap(crop, SIDE, SIDE, true)
    }

    private fun save(b: Bitmap, f: File) {
        f.parentFile?.mkdirs()
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
}
