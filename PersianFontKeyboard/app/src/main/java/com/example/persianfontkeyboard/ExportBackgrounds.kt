package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * پس‌زمینه‌های «خروجی PDF / عکس» ویرایشگر اصلی.
 * [WHITE] همان پس‌زمینهٔ سفید پیشین است؛ بقیه کتیبه‌ای و تاریخی‌اند و بیشترشان با کد کشیده می‌شوند
 * (بدون فایل تصویری). فقط «طومار فروهر» از دو نوار تصویری در `assets/export_bg/` استفاده می‌کند.
 */
enum class ExportBg(
    val id: String,
    private val titleFa: String,
    private val titleEn: String,
    /** رنگ اصلی پس‌زمینه؛ برای سنجش خوانایی متن. */
    val base: Int,
    /** رنگ مرکب پیش‌فرض، اگر رنگ انتخابی کاربر روی این پس‌زمینه خوانا نباشد. */
    val ink: Int
) {
    WHITE("white", "سفید ساده", "Plain white", Color.WHITE, Color.BLACK),
    FARAVAHAR("faravahar", "طومار فروهر (کتیبه)", "Faravahar scroll", Color.rgb(224, 166, 92), Color.rgb(38, 22, 10)),
    PARCHMENT("parchment", "طومار کهن با قاب", "Old parchment with frame", Color.rgb(232, 206, 150), Color.rgb(60, 36, 16)),
    STONE("stone", "سنگ‌نبشته", "Stone inscription", Color.rgb(170, 164, 152), Color.rgb(35, 32, 28)),
    CLAY("clay", "لوح گلی", "Clay tablet", Color.rgb(196, 142, 96), Color.rgb(58, 30, 14)),
    LAPIS("lapis", "لاجورد و زر", "Lapis and gold", Color.rgb(24, 38, 92), Color.rgb(240, 208, 120));

    val title: String get() = AppLang.t(titleFa, titleEn)

    companion object {
        fun byId(id: String?): ExportBg = values().firstOrNull { it.id == id } ?: WHITE
    }
}

object ExportBackgrounds {

    class Insets(val top: Int, val bottom: Int, val side: Int)

    private const val BAND_TOP_W = 1774f
    private const val BAND_TOP_H = 200f
    private const val BAND_BOT_H = 181f

    private val bandCache = HashMap<String, Bitmap?>()

    private fun band(ctx: Context?, name: String): Bitmap? {
        ctx ?: return null
        return synchronized(bandCache) {
            bandCache.getOrPut(name) {
                try {
                    ctx.applicationContext.assets.open("export_bg/$name").use { BitmapFactory.decodeStream(it) }
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    /** حاشیه‌هایی که متن باید از لبهٔ صفحه فاصله بگیرد تا روی قاب و نوارها نیفتد. */
    fun insets(bg: ExportBg, w: Int): Insets = when (bg) {
        ExportBg.WHITE -> Insets(80, 80, 80)
        ExportBg.FARAVAHAR -> Insets(
            (w * BAND_TOP_H / BAND_TOP_W + w * 0.03f).toInt(),
            (w * BAND_BOT_H / BAND_TOP_W + w * 0.03f).toInt(),
            (w * 0.09f).toInt()
        )
        ExportBg.PARCHMENT -> (w * 0.11f).toInt().let { Insets(it, it, it) }
        ExportBg.STONE -> (w * 0.08f).toInt().let { Insets(it, it, it) }
        ExportBg.CLAY -> (w * 0.10f).toInt().let { Insets(it, it, it) }
        ExportBg.LAPIS -> (w * 0.12f).toInt().let { Insets(it, it, it) }
    }

    // ------------------------------------------------------------------ رنگ مرکب

    private fun lum(c: Int): Double {
        fun ch(v: Int): Double {
            val x = v / 255.0
            return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
    }

    private fun contrast(a: Int, b: Int): Double {
        val l1 = lum(a)
        val l2 = lum(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    /** رنگ متن روی این پس‌زمینه: رنگ کاربر اگر خوانا بود، وگرنه مرکب مناسب همان پس‌زمینه. */
    fun inkFor(bg: ExportBg, userColor: Int): Int {
        if (bg == ExportBg.WHITE) return ExportUtils.readableOnWhite(userColor)
        val opaque = Color.rgb(Color.red(userColor), Color.green(userColor), Color.blue(userColor))
        return if (contrast(opaque, bg.base) >= 4.0) opaque else bg.ink
    }

    // ------------------------------------------------------------------ رسم

    fun draw(ctx: Context?, canvas: Canvas, w: Int, h: Int, bg: ExportBg) {
        canvas.drawColor(bg.base)
        if (bg == ExportBg.WHITE) return
        val rnd = Random(bg.id.hashCode().toLong())
        grain(canvas, w, h, bg, rnd)
        blotches(canvas, w, h, bg, rnd)
        when (bg) {
            ExportBg.FARAVAHAR -> bands(ctx, canvas, w, h)
            ExportBg.PARCHMENT -> parchmentFrame(canvas, w, h)
            ExportBg.STONE -> stoneDetails(canvas, w, h, rnd)
            ExportBg.CLAY -> clayDetails(canvas, w, h)
            ExportBg.LAPIS -> lapisDetails(canvas, w, h, rnd)
            else -> Unit
        }
        vignette(canvas, w, h, bg)
    }

    /** نمای کوچک برای پنجرهٔ انتخاب. */
    fun thumbnail(ctx: Context?, bg: ExportBg, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        draw(ctx, cv, w, h, bg)
        val ins = insets(bg, w)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg.ink; alpha = 200 }
        val bar = max(2f, h * 0.045f)
        var y = ins.top + h * 0.06f
        val widths = floatArrayOf(0.95f, 0.8f, 0.9f, 0.55f)
        val avail = w - 2f * ins.side
        for (f in widths) {
            if (y + bar > h - ins.bottom) break
            val rw = avail * f
            cv.drawRoundRect(RectF(w - ins.side - rw, y, w - ins.side.toFloat(), y + bar), bar / 2, bar / 2, ink)
            y += bar * 2.1f
        }
        return bmp
    }

    private fun grain(canvas: Canvas, w: Int, h: Int, bg: ExportBg, rnd: Random) {
        val scale = if (bg == ExportBg.STONE) 3 else 5
        val nw = max(2, w / scale)
        val nh = max(2, h / scale)
        val strength = when (bg) {
            ExportBg.STONE -> 80
            ExportBg.CLAY -> 60
            ExportBg.LAPIS -> 34
            else -> 44
        }
        val px = IntArray(nw * nh)
        for (i in px.indices) {
            val a = (rnd.nextFloat() * strength).toInt()
            px[i] = if (rnd.nextBoolean()) Color.argb(a, 255, 255, 255) else Color.argb(a, 0, 0, 0)
        }
        val noise = Bitmap.createBitmap(px, nw, nh, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(noise, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        noise.recycle()
    }

    private fun blotches(canvas: Canvas, w: Int, h: Int, bg: ExportBg, rnd: Random) {
        val dark = when (bg) {
            ExportBg.FARAVAHAR, ExportBg.PARCHMENT -> Color.rgb(120, 70, 20)
            ExportBg.STONE -> Color.rgb(50, 50, 50)
            ExportBg.CLAY -> Color.rgb(90, 45, 20)
            else -> Color.rgb(90, 110, 190)
        }
        val n = (w.toDouble() * h / (900.0 * 900.0) * 12).toInt().coerceIn(6, 40)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until n) {
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * h
            val r = w * (0.06f + rnd.nextFloat() * 0.16f)
            val a = 18 + rnd.nextInt(34)
            p.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(Color.argb(a, Color.red(dark), Color.green(dark), Color.blue(dark)), Color.argb(0, Color.red(dark), Color.green(dark), Color.blue(dark))),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r, p)
        }
    }

    private fun vignette(canvas: Canvas, w: Int, h: Int, bg: ExportBg) {
        val edge = when (bg) {
            ExportBg.LAPIS -> Color.argb(110, 0, 0, 20)
            ExportBg.STONE -> Color.argb(100, 20, 20, 20)
            else -> Color.argb(95, 70, 36, 8)
        }
        val r = hypot(w.toFloat(), h.toFloat()) / 2f
        val p = Paint().apply {
            shader = RadialGradient(
                w / 2f, h / 2f, r,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edge),
                floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    // ---- طومار فروهر: نوار بالا و پایین از عکس کتیبه

    private fun bands(ctx: Context?, canvas: Canvas, w: Int, h: Int) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        band(ctx, "faravahar_top.webp")?.let { b ->
            val bh = (w * b.height / b.width.toFloat()).toInt()
            canvas.drawBitmap(b, null, Rect(0, 0, w, bh), p)
        }
        band(ctx, "faravahar_bottom.webp")?.let { b ->
            val bh = (w * b.height / b.width.toFloat()).toInt()
            canvas.drawBitmap(b, null, Rect(0, h - bh, w, h), p)
        }
    }

    // ---- طومار کهن با قاب

    private fun parchmentFrame(canvas: Canvas, w: Int, h: Int) {
        val brown = Color.argb(210, 105, 62, 24)
        val m1 = w * 0.045f
        val m2 = m1 + w * 0.016f
        val thick = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = brown; strokeWidth = w * 0.006f }
        val thin = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = brown; strokeWidth = w * 0.002f }
        canvas.drawRect(m1, m1, w - m1, h - m1, thick)
        canvas.drawRect(m2, m2, w - m2, h - m2, thin)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brown }
        val r = w * 0.0085f
        for (cx in floatArrayOf(m2, w - m2)) for (cy in floatArrayOf(m2, h - m2)) canvas.drawCircle(cx, cy, r, dot)
        // لوزی میانی بالا و پایین
        for (cy in floatArrayOf(m1, h - m1)) {
            val d = w * 0.014f
            val path = Path().apply {
                moveTo(w / 2f, cy - d); lineTo(w / 2f + d, cy); lineTo(w / 2f, cy + d); lineTo(w / 2f - d, cy); close()
            }
            canvas.drawPath(path, dot)
        }
    }

    // ---- سنگ‌نبشته

    private fun stoneDetails(canvas: Canvas, w: Int, h: Int, rnd: Random) {
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(95, 30, 30, 30); strokeCap = Paint.Cap.ROUND }
        val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(55, 255, 255, 255); strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 7) {
            var x = rnd.nextFloat() * w
            var y = rnd.nextFloat() * h
            var ang = rnd.nextFloat() * 6.2831f
            val path = Path().apply { moveTo(x, y) }
            val steps = 14 + rnd.nextInt(12)
            for (s in 0 until steps) {
                ang += (rnd.nextFloat() - 0.5f) * 1.1f
                val len = w * (0.012f + rnd.nextFloat() * 0.02f)
                x += kotlin.math.cos(ang) * len
                y += kotlin.math.sin(ang) * len
                path.lineTo(x, y)
            }
            dark.strokeWidth = w * (0.0012f + rnd.nextFloat() * 0.0016f)
            light.strokeWidth = dark.strokeWidth
            canvas.drawPath(path, dark)
            canvas.save(); canvas.translate(dark.strokeWidth * 1.2f, dark.strokeWidth * 1.2f)
            canvas.drawPath(path, light)
            canvas.restore()
        }
        // قاب کنده‌کاری‌شده
        val m = w * 0.04f
        val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(150, 35, 32, 28); strokeWidth = w * 0.005f }
        val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(70, 255, 255, 255); strokeWidth = w * 0.002f }
        canvas.drawRect(m, m, w - m, h - m, outer)
        canvas.drawRect(m + w * 0.004f, m + w * 0.004f, w - m + w * 0.004f, h - m + w * 0.004f, hi)
        canvas.drawRect(m + w * 0.02f, m + w * 0.02f, w - m - w * 0.02f, h - m - w * 0.02f, Paint(outer).apply { strokeWidth = w * 0.002f })
    }

    // ---- لوح گلی

    private fun clayDetails(canvas: Canvas, w: Int, h: Int) {
        val m = w * 0.03f
        val rr = w * 0.04f
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(170, 92, 48, 22); strokeWidth = w * 0.014f }
        val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(80, 255, 225, 180); strokeWidth = w * 0.004f }
        canvas.drawRoundRect(RectF(m, m, w - m, h - m), rr, rr, edge)
        canvas.drawRoundRect(RectF(m + w * 0.012f, m + w * 0.012f, w - m - w * 0.012f, h - m - w * 0.012f), rr, rr, hi)
        // خط‌کشی‌های کم‌رنگ لوح
        val line = Paint().apply { color = Color.argb(45, 70, 36, 14); strokeWidth = max(1f, w * 0.0015f) }
        val gap = w * 0.075f
        var y = w * 0.10f + gap
        while (y < h - w * 0.10f) {
            canvas.drawLine(w * 0.08f, y, w - w * 0.08f, y, line)
            y += gap
        }
    }

    // ---- لاجورد و زر

    private fun lapisDetails(canvas: Canvas, w: Int, h: Int, rnd: Random) {
        val gold = Color.rgb(214, 170, 70)
        // ذره‌های زر روی لاجورد
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 230, 190, 90) }
        val count = (w.toDouble() * h / (900.0 * 900.0) * 150).toInt().coerceIn(60, 500)
        for (i in 0 until count) {
            canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 0.8f + rnd.nextFloat() * 1.8f, sp)
        }
        val g = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.008f
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), gold, Color.rgb(246, 220, 140), Shader.TileMode.MIRROR)
        }
        val gThin = Paint(g).apply { strokeWidth = w * 0.003f }
        val m = w * 0.04f
        canvas.drawRect(m, m, w - m, h - m, g)
        val m2 = w * 0.065f
        canvas.drawRect(m2, m2, w - m2, h - m2, gThin)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
        val d = w * 0.024f
        for (cx in floatArrayOf(m, w - m)) for (cy in floatArrayOf(m, h - m)) {
            val path = Path().apply {
                moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
            }
            canvas.drawPath(path, fill)
        }
    }
}
