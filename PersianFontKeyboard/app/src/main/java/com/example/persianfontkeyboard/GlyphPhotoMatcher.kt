package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * تشخیص سبک نویسه از روی عکس: هر گلیف جدول را رندر می‌کند و با برش عکس
 * با شباهت هیستوگرام لبه‌ای ساده مقایسه می‌کند (بدون مدل سنگین).
 */
object GlyphPhotoMatcher {

    data class Match(
        val entry: AlphaEntry,
        val script: AncientScript,
        val score: Float // 0..1 بالاتر = شبیه‌تر
    )

    fun matchFromUri(
        context: Context,
        uri: Uri,
        typeface: Typeface,
        script: AncientScript? = null,
        topK: Int = 5
    ): List<Match> {
        val bmp = decode(context, uri) ?: return emptyList()
        return try {
            matchBitmap(bmp, typeface, script, topK)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun matchBitmap(
        photo: Bitmap,
        typeface: Typeface,
        script: AncientScript? = null,
        topK: Int = 5
    ): List<Match> {
        val target = normalizeGlyphBitmap(photo, 64)
        val targetFeat = features(target)
        val scripts = if (script != null) listOf(script) else AncientScript.values().toList()
        val results = ArrayList<Match>()
        for (sc in scripts) {
            val entries = ScriptConverter.alphabet(sc).filter { it.show == null }
            for (e in entries) {
                val rendered = renderGlyph(e.display, typeface, 64)
                val feat = features(rendered)
                val score = similarity(targetFeat, feat)
                results.add(Match(e, sc, score))
                if (!rendered.isRecycled) rendered.recycle()
            }
        }
        if (!target.isRecycled && target !== photo) target.recycle()
        return results.sortedByDescending { it.score }.take(topK)
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        return try {
            // خواندن یک‌باره به بایت تا بعضی ContentProviderها دوبار باز نشوند
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val maxDim = 512
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
            android.graphics.BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun renderGlyph(text: String, typeface: Typeface, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            textSize = size * 0.7f
        }
        val fm = p.fontMetrics
        val cy = size / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText(text, size / 2f, cy, p)
        return bmp
    }

    /** برش محتوای غیرسفید و مقیاس به مربع ثابت. */
    private fun normalizeGlyphBitmap(src: Bitmap, size: Int): Bitmap {
        val w = src.width
        val h = src.height
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        val step = max(1, min(w, h) / 128)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = src.getPixel(x, y)
                val lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
                if (lum < 220 && Color.alpha(c) > 40) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }
        if (maxX <= minX || maxY <= minY) {
            return Bitmap.createScaledBitmap(src, size, size, true)
        }
        val pad = ((maxX - minX) * 0.08f).toInt().coerceAtLeast(2)
        minX = (minX - pad).coerceAtLeast(0)
        minY = (minY - pad).coerceAtLeast(0)
        maxX = (maxX + pad).coerceAtMost(w - 1)
        maxY = (maxY + pad).coerceAtMost(h - 1)
        val cropped = Bitmap.createBitmap(src, minX, minY, maxX - minX + 1, maxY - minY + 1)
        val scaled = Bitmap.createScaledBitmap(cropped, size, size, true)
        if (cropped !== src && !cropped.isRecycled) cropped.recycle()
        return scaled
    }

    /** ویژگی ساده: شبکه ۸×۸ میانگین روشنایی + نسبت پیکسل تیره. */
    private fun features(bmp: Bitmap): FloatArray {
        val grid = 8
        val out = FloatArray(grid * grid + 1)
        val cw = bmp.width / grid
        val ch = bmp.height / grid
        var dark = 0
        var total = 0
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                var sum = 0
                var n = 0
                val x0 = gx * cw
                val y0 = gy * ch
                var y = y0
                while (y < y0 + ch && y < bmp.height) {
                    var x = x0
                    while (x < x0 + cw && x < bmp.width) {
                        val c = bmp.getPixel(x, y)
                        val lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
                        sum += lum
                        n++
                        total++
                        if (lum < 140) dark++
                        x++
                    }
                    y++
                }
                out[gy * grid + gx] = if (n == 0) 1f else (sum / n) / 255f
            }
        }
        out[out.lastIndex] = if (total == 0) 0f else dark.toFloat() / total
        return out
    }

    private fun similarity(a: FloatArray, b: FloatArray): Float {
        val n = min(a.size, b.size)
        var sum = 0.0
        for (i in 0 until n) {
            val d = (a[i] - b[i]).toDouble()
            sum += d * d
        }
        val dist = sqrt(sum / n)
        return (1.0 - dist).coerceIn(0.0, 1.0).toFloat()
    }
}
