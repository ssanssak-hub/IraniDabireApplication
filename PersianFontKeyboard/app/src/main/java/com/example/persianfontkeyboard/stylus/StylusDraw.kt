package com.example.persianfontkeyboard.stylus

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** رسم کاغذ و تصویر پس‌زمینهٔ صفحه (مشترک بین نمایش، خروجی تصویر و PDF). */
object StylusPaper {

    private val paperPaint = Paint()
    private val linePaint = Paint().apply { strokeWidth = 2f; style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    fun paperColor(type: Int): Int = when (type) {
        1 -> 0xFFFBF5E6.toInt()
        4 -> 0xFF1E1E22.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    /** کاغذ (رنگ + خط‌ها) روی بوم [w]×[h]. */
    fun draw(c: Canvas, type: Int, w: Int, h: Int) {
        paperPaint.color = paperColor(type)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paperPaint)
        linePaint.color = if (type == 4) 0x33FFFFFF else 0x2A3B6EA5
        when (type) {
            2 -> {
                var y = 160f
                while (y < h) {
                    c.drawLine(0f, y, w.toFloat(), y, linePaint)
                    y += 64f
                }
            }
            3 -> {
                var y = 64f
                while (y < h) {
                    c.drawLine(0f, y, w.toFloat(), y, linePaint)
                    y += 64f
                }
                var x = 64f
                while (x < w) {
                    c.drawLine(x, 0f, x, h.toFloat(), linePaint)
                    x += 64f
                }
            }
        }
    }

    /** تصویر را بدون کشیدگی و وسط‌چین در صفحه می‌گذارد. */
    fun drawFit(c: Canvas, bmp: Bitmap, w: Int, h: Int) {
        val s = min(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
        val dw = bmp.width * s
        val dh = bmp.height * s
        dst.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        c.drawBitmap(bmp, null, dst, bitmapPaint)
    }
}

/**
 * بافت دانه‌دار مداد و قلم‌مو: یک کاشی کوچک نویز که با رنگ قلم ساخته و به‌صورت [BitmapShader] تکرار
 * می‌شود. چون کاشی در مختصات صفحه است، بازسازی (برگرداندن/جلو بردن) دقیقاً همان دانه‌ها را می‌سازد.
 */
object StylusTexture {

    private const val TILE = 128
    private val cache = HashMap<Long, BitmapShader>()

    fun shaderFor(pen: StylusPenType, color: Int, texture: Float): BitmapShader? {
        if (texture < 0.02f) return null
        if (pen != StylusPenType.PENCIL && pen != StylusPenType.BRUSH) return null
        val level = (texture * 10f).toInt().coerceIn(1, 10)
        val key = ((color.toLong() and 0xFFFFFFFFL) shl 8) or (level.toLong() shl 1) or
            (if (pen == StylusPenType.PENCIL) 0L else 1L)
        return cache.getOrPut(key) {
            val bmp = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888)
            val rnd = Random(level * 7919 + if (pen == StylusPenType.PENCIL) 1 else 2)
            val strength = level / 10f
            val rgb = color and 0x00FFFFFF
            val px = IntArray(TILE * TILE)
            if (pen == StylusPenType.PENCIL) {
                // دانهٔ ریز و ناهمگون مثل گرافیت روی کاغذ زبر
                for (i in px.indices) {
                    val n = rnd.nextFloat().pow(1.6f)
                    val a = (255 * (1f - strength * 0.8f * n)).toInt().coerceIn(30, 255)
                    px[i] = (a shl 24) or rgb
                }
            } else {
                // نوارهای ریز عمودی/افقی مثل موی قلم‌مو خشک (سلول‌های ۲×۲)
                val cells = TILE / 2
                val grid = FloatArray(cells * cells) { rnd.nextFloat() }
                for (y in 0 until TILE) for (x in 0 until TILE) {
                    val g = grid[(y / 2) * cells + (x / 2)]
                    val streak = 0.5f + 0.5f * ((x * 13 % 7) / 6f)
                    val a = (255 * (1f - strength * 0.5f * g * streak)).toInt().coerceIn(60, 255)
                    px[y * TILE + x] = (a shl 24) or rgb
                }
            }
            bmp.setPixels(px, 0, TILE, 0, 0, TILE, TILE)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}
