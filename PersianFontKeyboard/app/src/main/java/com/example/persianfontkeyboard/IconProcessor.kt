package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.caverock.androidsvg.SVG
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * تبدیل هر عکس به «PNG ۵۱۲×۵۱۲ کم‌حجم بدون افت اضافه» — همان منطق tools/IconOptimizer.java ولی روی گوشی.
 *
 * فرمت‌ها: png / jpg / webp / gif (فریم اول) / bmp / ico / heic / heif / avif (بسته به اندروید) و svg / svgz (برداری؛ مستقیم در اندازهٔ نهایی رسم می‌شود).
 *  - عکس غیرمربع بدون کشیدگی و برش وسط بوم شفاف می‌نشیند.
 *  - PNG که از قبل N×N باشد بازنمونه‌برداری نمی‌شود (کیفیت دقیقاً حفظ می‌شود).
 *  - کم‌حجم‌سازی: پیکسل نامرئی صفر، پالت ≤۲۵۶ رنگ یا RGB/RGBA، فیلتر تطبیقی + Deflate سطح ۹؛
 *    نتیجه بازخوانی و پیکسل‌به‌پیکسل مقایسه می‌شود.
 */
object IconProcessor {

    const val DEFAULT_SIZE = 512
    const val MAX_INPUT_BYTES = 30L * 1024L * 1024L
    private const val MAX_DECODE_PIXELS = 48_000_000L

    val IMAGE_EXT: Set<String> = setOf(
        "png", "jpg", "jpeg", "jpe", "jfif", "webp", "gif", "bmp", "ico", "heic", "heif", "avif", "svg", "svgz"
    )

    class Result(
        val png: ByteArray,
        val inputBytes: Int,
        val srcWidth: Int,
        val srcHeight: Int,
        val resized: Boolean,
        val format: String
    )

    class ProcessException(message: String, cause: Throwable? = null) : Exception(message, cause)

    // ------------------------------------------------------------------ تشخیص فرمت

    fun extOf(name: String): String {
        val n = name.substringAfterLast('/').substringAfterLast('\\')
        val i = n.lastIndexOf('.')
        return if (i < 0) "" else n.substring(i + 1).lowercase(Locale.ROOT)
    }

    fun isImageName(name: String): Boolean = extOf(name) in IMAGE_EXT

    fun sniff(b: ByteArray): String {
        fun at(i: Int): Int = if (i < b.size) b[i].toInt() and 0xFF else -1
        return when {
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 -> "png"
            at(0) == 0xFF && at(1) == 0xD8 -> "jpg"
            at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 -> "gif"
            at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
                at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50 -> "webp"
            at(0) == 0x42 && at(1) == 0x4D -> "bmp"
            at(0) == 0 && at(1) == 0 && at(2) == 1 && at(3) == 0 -> "ico"
            at(4) == 0x66 && at(5) == 0x74 && at(6) == 0x79 && at(7) == 0x70 -> "heif"
            at(0) == 0x50 && at(1) == 0x4B && (at(2) == 3 || at(2) == 5) -> "zip"
            at(0) == 0x1F && at(1) == 0x8B -> "gzip"
            looksSvg(b) -> "svg"
            else -> "unknown"
        }
    }

    private fun looksSvg(b: ByteArray): Boolean {
        val head = String(b, 0, min(b.size, 4096), Charsets.UTF_8).lowercase(Locale.ROOT)
        return head.contains("<svg")
    }

    private fun gunzip(b: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(b)).use { gz ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = gz.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_INPUT_BYTES) throw ProcessException(AppLang.t("فایل بیش از حد بزرگ است", "The file is too large"))
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun unsupported(kind: String = "") = ProcessException(
        AppLang.t(
            "فرمت این عکس روی این گوشی پشتیبانی نمی‌شود${if (kind.isNotEmpty()) " ($kind)" else ""}",
            "This image format isn't supported on this phone${if (kind.isNotEmpty()) " ($kind)" else ""}"
        )
    )

    // ------------------------------------------------------------------ تبدیل اصلی

    /** هر عکس (غیر zip) ← PNG size×size. size=0 یعنی فقط تبدیل به PNG و کم‌حجم‌سازی. */
    fun toIcon(bytes: ByteArray, size: Int = DEFAULT_SIZE): Result {
        if (bytes.isEmpty()) throw ProcessException(AppLang.t("فایل خالی است", "The file is empty"))
        if (bytes.size > MAX_INPUT_BYTES) throw ProcessException(AppLang.t("فایل بیش از حد بزرگ است", "The file is too large"))
        var data = bytes
        var kind = sniff(data)
        if (kind == "gzip") {
            data = try { gunzip(data) } catch (e: ProcessException) { throw e } catch (e: Exception) { throw unsupported("gzip") }
            kind = sniff(data)
            if (kind != "svg") throw unsupported("gzip")
        }
        return when (kind) {
            "zip" -> throw ProcessException(AppLang.t("این فایل zip است", "This is a zip file"))
            "unknown" -> throw unsupported()
            "svg" -> fromSvg(data, bytes.size, if (size > 0) size else DEFAULT_SIZE)
            else -> fromRaster(data, bytes.size, kind, size)
        }
    }

    private fun fromRaster(data: ByteArray, inputBytes: Int, kind: String, size: Int): Result {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) throw unsupported(kind)
        val sameSize = size <= 0 || (w == size && h == size)

        // PNG ۱۶بیتی که از قبل هم‌اندازه است: دست نمی‌خورد (تبدیل به ۸بیت افت دارد)
        if (kind == "png" && sameSize && pngBitDepth(data) > 8) {
            return Result(data, inputBytes, w, h, false, kind)
        }

        val px: IntArray
        val ow: Int
        val oh: Int
        if (sameSize) {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = false
            }
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: throw unsupported(kind)
            px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            ow = bmp.width
            oh = bmp.height
            bmp.recycle()
        } else {
            var sample = 1
            while ((w.toLong() / sample) * (h.toLong() / sample) > MAX_DECODE_PIXELS) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inSampleSize = sample
            }
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: throw unsupported(kind)
            px = fitToSquare(bmp, size)
            ow = size
            oh = size
            bmp.recycle()
        }
        for (i in px.indices) if ((px[i] ushr 24) == 0) px[i] = 0

        val better = encode(px, ow, oh)
        if (kind == "png" && sameSize && better.size >= inputBytes) {
            return Result(data, inputBytes, w, h, false, kind) // از قبل بهینه است
        }
        return Result(better, inputBytes, w, h, !sameSize, kind)
    }

    private fun fromSvg(data: ByteArray, inputBytes: Int, size: Int): Result {
        val bmp = renderSvg(data, size)
        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, 0, 0, size, size)
        bmp.recycle()
        for (i in px.indices) if ((px[i] ushr 24) == 0) px[i] = 0
        return Result(encode(px, size, size), inputBytes, size, size, true, "svg")
    }

    /** SVG را برداری و مستقیم در بوم s×s (بدون کشیدگی، وسط‌چین) رسم می‌کند. */
    private fun renderSvg(data: ByteArray, s: Int): Bitmap {
        val svg = try {
            SVG.getFromInputStream(ByteArrayInputStream(data))
        } catch (e: Exception) {
            throw ProcessException(AppLang.t("فایل SVG معتبر نیست", "The SVG file isn't valid"), e)
        }
        if (svg.documentViewBox == null) {
            val dw = svg.documentWidth
            val dh = svg.documentHeight
            if (dw > 0f && dh > 0f) svg.setDocumentViewBox(0f, 0f, dw, dh) else svg.setDocumentViewBox(0f, 0f, 512f, 512f)
        }
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        try {
            svg.renderToCanvas(Canvas(bmp), RectF(0f, 0f, s.toFloat(), s.toFloat()))
        } catch (e: Throwable) {
            bmp.recycle()
            throw ProcessException(AppLang.t("رسم SVG ناموفق بود", "Couldn't render the SVG"), e)
        }
        return bmp
    }

    /** پیش‌نمایش کوچک برای فهرست/گفتگو (نه برای ذخیره). null = ناموفق. */
    fun preview(bytes: ByteArray, px: Int): Bitmap? {
        return try {
            var data = bytes
            var kind = sniff(data)
            if (kind == "gzip") {
                data = gunzip(data)
                kind = sniff(data)
            }
            when (kind) {
                "svg" -> renderSvg(data, px)
                "zip", "unknown", "gzip" -> null
                else -> {
                    val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(data, 0, data.size, b)
                    if (b.outWidth <= 0 || b.outHeight <= 0) return null
                    var sample = 1
                    while (max(b.outWidth, b.outHeight) / (sample * 2) >= px) sample *= 2
                    BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun pngBitDepth(b: ByteArray): Int = if (b.size > 24) b[24].toInt() and 0xFF else 8

    // ------------------------------------------------------------------ تغییر اندازه

    /** عکس را بدون کشیدگی و بدون برش داخل بوم شفاف s×s می‌گذارد (کوچک‌کردن مرحله‌ای نیمه‌نیمه + فیلتر نهایی). */
    private fun fitToSquare(src0: Bitmap, s: Int): IntArray {
        val src = if (src0.config == Bitmap.Config.ARGB_8888) src0
        else (src0.copy(Bitmap.Config.ARGB_8888, false) ?: throw unsupported())
        val w = src.width
        val h = src.height
        val nw: Int
        val nh: Int
        if (abs(w - h) <= max(w, h) * 0.01) {
            nw = s; nh = s
        } else if (w > h) {
            nw = s; nh = max(1, Math.round(h.toDouble() * s / w).toInt())
        } else {
            nh = s; nw = max(1, Math.round(w.toDouble() * s / h).toInt())
        }

        var cur = src
        var cw = w
        var ch = h
        val halve = Paint(Paint.FILTER_BITMAP_FLAG)
        while (cw / 2 >= nw && ch / 2 >= nh) {
            val tw = cw / 2
            val th = ch / 2
            val next = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            Canvas(next).drawBitmap(cur, Rect(0, 0, cw, ch), Rect(0, 0, tw, th), halve)
            if (cur !== src) cur.recycle()
            cur = next
            cw = tw
            ch = th
        }
        val canvasBmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val x = (s - nw) / 2
        val y = (s - nh) / 2
        Canvas(canvasBmp).drawBitmap(
            cur, Rect(0, 0, cw, ch), Rect(x, y, x + nw, y + nh),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        if (cur !== src) cur.recycle()
        if (src !== src0) src.recycle()
        val out = IntArray(s * s)
        canvasBmp.getPixels(out, 0, s, 0, 0, s, s)
        canvasBmp.recycle()
        return out
    }

    // ------------------------------------------------------------------ PNG encoder (پورت IconOptimizer.java)

    fun encode(px: IntArray, w: Int, h: Int): ByteArray {
        var alpha = false
        for (v in px) if ((v ushr 24) != 255) { alpha = true; break }
        val pal = LinkedHashMap<Int, Int>()
        var fits = true
        for (v in px) {
            if (!pal.containsKey(v)) {
                if (pal.size >= 256) { fits = false; break }
                pal[v] = pal.size
            }
        }
        val palPng: ByteArray? = if (fits) encodePalette(px, w, h, pal) else null
        val tc = encodeTrueColor(px, w, h, alpha)
        val best: ByteArray = if (palPng == null || tc.size < palPng.size) tc else palPng
        return if (verify(best, px, w, h)) best else fallbackPng(px, w, h)
    }

    private fun verify(png: ByteArray, px: IntArray, w: Int, h: Int): Boolean {
        return try {
            val o = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = false
            }
            val bmp = BitmapFactory.decodeByteArray(png, 0, png.size, o) ?: return false
            if (bmp.width != w || bmp.height != h) { bmp.recycle(); return false }
            val back = IntArray(w * h)
            bmp.getPixels(back, 0, w, 0, 0, w, h)
            bmp.recycle()
            for (i in px.indices) {
                val a = back[i] ushr 24
                val b = if (a == 0) 0 else back[i]
                if (b != px[i]) return false
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun fallbackPng(px: IntArray, w: Int, h: Int): ByteArray {
        val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun encodePalette(px: IntArray, w: Int, h: Int, pal: LinkedHashMap<Int, Int>): ByteArray {
        val n = pal.size
        val bits = if (n <= 2) 1 else if (n <= 4) 2 else if (n <= 16) 4 else 8
        val rowBytes = (w * bits + 7) / 8
        val raw = ByteArray(h * rowBytes)
        for (y in 0 until h) {
            val base = y * rowBytes
            for (x in 0 until w) {
                val idx = pal[px[y * w + x]]!!
                if (bits == 8) raw[base + x] = idx.toByte()
                else {
                    val bitPos = x * bits
                    val at = base + (bitPos shr 3)
                    raw[at] = (raw[at].toInt() or (idx shl (8 - bits - (bitPos and 7)))).toByte()
                }
            }
        }
        val plte = ByteArray(n * 3)
        val trns = ByteArray(n)
        var anyAlpha = false
        var i = 0
        for (c in pal.keys) {
            plte[i * 3] = (c shr 16).toByte()
            plte[i * 3 + 1] = (c shr 8).toByte()
            plte[i * 3 + 2] = c.toByte()
            trns[i] = (c ushr 24).toByte()
            if ((c ushr 24) != 255) anyAlpha = true
            i++
        }
        var tl = n
        while (tl > 0 && trns[tl - 1] == 255.toByte()) tl--
        val out = ByteArrayOutputStream()
        header(out, w, h, bits, 3)
        chunk(out, "PLTE", plte, plte.size)
        if (anyAlpha && tl > 0) chunk(out, "tRNS", trns, tl)
        val z = compress(raw, rowBytes, h, 1)
        chunk(out, "IDAT", z, z.size)
        chunk(out, "IEND", ByteArray(0), 0)
        return withSig(out)
    }

    private fun encodeTrueColor(px: IntArray, w: Int, h: Int, alpha: Boolean): ByteArray {
        val bpp = if (alpha) 4 else 3
        val rowBytes = w * bpp
        val raw = ByteArray(h * rowBytes)
        var o = 0
        for (v in px) {
            raw[o++] = (v shr 16).toByte()
            raw[o++] = (v shr 8).toByte()
            raw[o++] = v.toByte()
            if (alpha) raw[o++] = (v ushr 24).toByte()
        }
        val out = ByteArrayOutputStream()
        header(out, w, h, 8, if (alpha) 6 else 2)
        val z = compress(raw, rowBytes, h, bpp)
        chunk(out, "IDAT", z, z.size)
        chunk(out, "IEND", ByteArray(0), 0)
        return withSig(out)
    }

    private fun header(out: ByteArrayOutputStream, w: Int, h: Int, depth: Int, colorType: Int) {
        val b = ByteArray(13)
        putInt(b, 0, w); putInt(b, 4, h)
        b[8] = depth.toByte(); b[9] = colorType.toByte()
        chunk(out, "IHDR", b, 13)
    }

    /** فیلتر تطبیقی (کمترین مجموع قدر مطلق) + Deflate سطح ۹؛ از دو راهبرد، کوچک‌تر. */
    private fun compress(raw: ByteArray, rowBytes: Int, h: Int, bpp: Int): ByteArray {
        val filtered = ByteArray(h * (rowBytes + 1))
        val cand = Array(5) { ByteArray(rowBytes) }
        for (y in 0 until h) {
            val rs = y * rowBytes
            var bestScore = Long.MAX_VALUE
            var bestF = 0
            for (f in 0 until 5) {
                var score = 0L
                for (i in 0 until rowBytes) {
                    val x = raw[rs + i].toInt() and 255
                    val a = if (i >= bpp) raw[rs + i - bpp].toInt() and 255 else 0
                    val b = if (y > 0) raw[rs - rowBytes + i].toInt() and 255 else 0
                    val c = if (y > 0 && i >= bpp) raw[rs - rowBytes + i - bpp].toInt() and 255 else 0
                    val pred = when (f) {
                        0 -> 0
                        1 -> a
                        2 -> b
                        3 -> (a + b) shr 1
                        else -> {
                            val p = a + b - c
                            val pa = abs(p - a)
                            val pb = abs(p - b)
                            val pc = abs(p - c)
                            if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                        }
                    }
                    val d = (x - pred) and 255
                    cand[f][i] = d.toByte()
                    score += if (d < 128) d else 256 - d
                }
                if (score < bestScore) { bestScore = score; bestF = f }
            }
            val fo = y * (rowBytes + 1)
            filtered[fo] = bestF.toByte()
            System.arraycopy(cand[bestF], 0, filtered, fo + 1, rowBytes)
        }
        val a = deflate(filtered, Deflater.DEFAULT_STRATEGY)
        val b = deflate(filtered, Deflater.FILTERED)
        return if (b.size < a.size) b else a
    }

    private fun deflate(data: ByteArray, strategy: Int): ByteArray {
        val d = Deflater(9)
        d.setStrategy(strategy)
        d.setInput(data)
        d.finish()
        val o = ByteArrayOutputStream(data.size / 2 + 64)
        val buf = ByteArray(65536)
        while (!d.finished()) {
            val n = d.deflate(buf)
            o.write(buf, 0, n)
        }
        d.end()
        return o.toByteArray()
    }

    private fun withSig(body: ByteArrayOutputStream): ByteArray {
        val sig = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        val b = body.toByteArray()
        val r = ByteArray(sig.size + b.size)
        System.arraycopy(sig, 0, r, 0, sig.size)
        System.arraycopy(b, 0, r, sig.size, b.size)
        return r
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray, len: Int) {
        val l = ByteArray(4)
        putInt(l, 0, len)
        out.write(l)
        val t = type.toByteArray(Charsets.ISO_8859_1)
        out.write(t)
        out.write(data, 0, len)
        val crc = CRC32()
        crc.update(t)
        crc.update(data, 0, len)
        val c = ByteArray(4)
        putInt(c, 0, crc.value.toInt())
        out.write(c)
    }

    private fun putInt(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 24).toByte(); b[o + 1] = (v ushr 16).toByte(); b[o + 2] = (v ushr 8).toByte(); b[o + 3] = v.toByte()
    }
}
