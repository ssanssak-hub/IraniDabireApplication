package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.content.Context
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * استخراج پالت رنگی غالب از عکس کاربر برای رنگ متن/قلم.
 */
object ColorPaletteExtractor {

    data class Swatch(val color: Int, val population: Int)

    fun extractFromUri(context: Context, uri: Uri, maxColors: Int = 6): List<Int> {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return emptyList()
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            val maxDim = 180
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) sample *= 2
            val bmp = android.graphics.BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: return emptyList()
            try {
                extract(bmp, maxColors)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun extract(bitmap: Bitmap, maxColors: Int = 6): List<Int> {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return emptyList()
        // quantize to 5 bits per channel buckets
        val counts = HashMap<Int, Int>(256)
        val stepX = max(1, w / 48)
        val stepY = max(1, h / 48)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bitmap.getPixel(x, y)
                val a = Color.alpha(c)
                if (a < 40) { x += stepX; continue }
                val r = Color.red(c) shr 3
                val g = Color.green(c) shr 3
                val b = Color.blue(c) shr 3
                // skip near-gray ultra-dark/light for better accents
                val key = (r shl 10) or (g shl 5) or b
                counts[key] = (counts[key] ?: 0) + 1
                x += stepX
            }
            y += stepY
        }
        val swatches = counts.entries.map { (key, pop) ->
            val r = ((key shr 10) and 31) * 8 + 4
            val g = ((key shr 5) and 31) * 8 + 4
            val b = (key and 31) * 8 + 4
            Swatch(Color.rgb(r, g, b), pop)
        }.sortedByDescending { it.population }

        val result = ArrayList<Int>()
        for (s in swatches) {
            if (result.any { colorDistance(it, s.color) < 48 }) continue
            // prefer non-near-white/black slightly for text usability, but still allow them
            result.add(s.color or 0xFF000000.toInt())
            if (result.size >= maxColors) break
        }
        return result
    }

    private fun colorDistance(a: Int, b: Int): Double {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return sqrt((dr * dr + dg * dg + db * db).toDouble())
    }

    /** برای متن روی پس‌زمینه روشن/تیره، نزدیک‌ترین رنگ با کنتراست قابل قبول. */
    fun bestTextOn(bg: Int, palette: List<Int>): Int {
        if (palette.isEmpty()) return if (luma(bg) > 140) Color.BLACK else Color.WHITE
        return palette.maxByOrNull { abs(luma(it) - luma(bg)) } ?: palette.first()
    }

    private fun luma(c: Int): Double =
        0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
}
