package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ساخت «استیکر واقعی»: تصویر WebP، دقیقاً ۵۱۲×۵۱۲، با پس‌زمینه‌ی شفاف و حجم کمتر از ۱۰۰ کیلوبایت
 * (قالبی که تلگرام، سیگنال، کیبوردهای استیکر و ابزارهای ساخت بسته‌ی استیکر می‌پذیرند).
 */
object StickerUtils {

    const val SIDE = 512
    const val MAX_BYTES = 100 * 1024
    const val FOLDER = "Stickers"
    const val MIME = "image/webp"

    /** هر تصویر شفاف را بدون کشیدگی در وسط بوم ۵۱۲×۵۱۲ شفاف می‌گذارد (در صورت نیاز کوچک می‌کند). */
    fun fitToSticker(source: Bitmap, margin: Int = 16): Bitmap {
        val out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val avail = (SIDE - margin * 2).toFloat()
        val scale = minOf(avail / source.width, avail / source.height, 1f)
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(source, w, h, true) else source
        canvas.drawBitmap(scaled, (SIDE - w) / 2f, (SIDE - h) / 2f, null)
        if (scaled !== source) scaled.recycle()
        return out
    }

    private fun encode(bitmap: Bitmap): ByteArray {
        fun lossy(q: Int): ByteArray {
            val bos = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            val format = Bitmap.CompressFormat.WEBP
            bitmap.compress(format, q, bos)
            return bos.toByteArray()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, bos)
            if (bos.size() <= MAX_BYTES) return bos.toByteArray()
        }
        var quality = 95
        var data = lossy(quality)
        while (data.size > MAX_BYTES && quality > 10) {
            quality -= 10
            data = lossy(quality)
        }
        return data
    }

    /** استیکر را در پوشه‌ی Stickers ذخیره می‌کند و فایل را برمی‌گرداند. */
    fun saveSticker(context: Context, bitmap: Bitmap): File {
        val sticker = if (bitmap.width == SIDE && bitmap.height == SIDE) bitmap else fitToSticker(bitmap)
        val parent = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(parent, FOLDER)
        if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException(AppLang.t("پوشه‌ی ذخیره‌سازی ساخته نشد", "The storage folder wasn't created"))
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        var file = File(dir, "sticker_512x512_$stamp.webp")
        var counter = 1
        while (file.exists()) {
            file = File(dir, "sticker_512x512_${stamp}_$counter.webp")
            counter++
        }
        val data = encode(sticker)
        file.writeBytes(data)
        if (sticker !== bitmap) sticker.recycle()
        return file
    }

    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, AppLang.t("اشتراک‌گذاری استیکر", "Share sticker"))
    }
}
