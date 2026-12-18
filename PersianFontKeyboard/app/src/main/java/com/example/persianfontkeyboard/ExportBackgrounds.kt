package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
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
 * [WHITE] همان پس‌زمینهٔ سفید پیشین است؛ بقیه کتیبه‌ای و تاریخی‌اند (فروهر، طومار، سنگ‌نبشته، لوح گلی، لاجورد، پاپیروس، تخت‌جمشید، کاشی صفوی، تذهیب، پوست‌نوشته) و بیشترشان با کد کشیده می‌شوند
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
    LAPIS("lapis", "لاجورد و زر", "Lapis and gold", Color.rgb(24, 38, 92), Color.rgb(240, 208, 120)),
    PAPYRUS("papyrus", "پاپیروس مصری", "Egyptian papyrus", Color.rgb(222, 196, 130), Color.rgb(52, 36, 16)),
    PERSEPOLIS("persepolis", "تخت‌جمشید (سنگ ماسه‌ای)", "Persepolis sandstone", Color.rgb(196, 170, 132), Color.rgb(44, 32, 22)),
    TILEWORK("tilework", "کاشی‌کاری صفوی", "Safavid tilework", Color.rgb(22, 92, 110), Color.rgb(248, 236, 196)),
    ILLUMINATED("illuminated", "نسخهٔ خطی تذهیب‌شده", "Illuminated manuscript", Color.rgb(246, 236, 208), Color.rgb(34, 26, 18)),
    LEATHER("leather", "پوست‌نوشتهٔ کهن", "Ancient leather scroll", Color.rgb(156, 108, 68), Color.rgb(250, 236, 205)),

    /** تصویر یا طرح آماده‌ای که از کتابخانهٔ مشترک ([SharedBackgrounds]) انتخاب شده است. */
    SHARED("shared", "تصویر / طرح مشترک", "Shared image / design", Color.WHITE, Color.BLACK);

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
        ExportBg.PAPYRUS -> (w * 0.09f).toInt().let { Insets(it, it, it) }
        ExportBg.PERSEPOLIS -> (w * 0.16f).toInt().let { Insets(it, it, (w * 0.10f).toInt()) }
        ExportBg.TILEWORK -> (w * 0.15f).toInt().let { Insets(it, it, it) }
        ExportBg.ILLUMINATED -> Insets((w * 0.22f).toInt(), (w * 0.12f).toInt(), (w * 0.12f).toInt())
        ExportBg.LEATHER -> (w * 0.10f).toInt().let { Insets(it, it, it) }
        ExportBg.SHARED -> (w * 0.08f).toInt().let { Insets(it, it, it) }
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
        if (bg == ExportBg.SHARED) {
            return if (contrast(opaque, SharedBackgrounds.baseColor()) >= 4.0) opaque else SharedBackgrounds.inkColor()
        }
        return if (contrast(opaque, bg.base) >= 4.0) opaque else bg.ink
    }

    // ------------------------------------------------------------------ رسم

    fun draw(ctx: Context?, canvas: Canvas, w: Int, h: Int, bg: ExportBg) {
        if (bg == ExportBg.SHARED) {
            SharedBackgrounds.drawSelected(ctx, canvas, w, h)
            return
        }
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
            ExportBg.PAPYRUS -> papyrusDetails(canvas, w, h, rnd)
            ExportBg.PERSEPOLIS -> persepolisDetails(canvas, w, h)
            ExportBg.TILEWORK -> tileDetails(canvas, w, h)
            ExportBg.ILLUMINATED -> illuminatedDetails(canvas, w, h)
            ExportBg.LEATHER -> leatherDetails(canvas, w, h, rnd)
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
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (bg == ExportBg.SHARED) SharedBackgrounds.inkColor() else bg.ink; alpha = 200 }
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
            ExportBg.TILEWORK -> 16
            ExportBg.ILLUMINATED -> 26
            ExportBg.LEATHER -> 70
            ExportBg.PERSEPOLIS -> 72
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
            ExportBg.PAPYRUS -> Color.rgb(130, 90, 30)
            ExportBg.PERSEPOLIS -> Color.rgb(90, 62, 34)
            ExportBg.TILEWORK -> Color.rgb(8, 40, 60)
            ExportBg.ILLUMINATED -> Color.rgb(170, 120, 50)
            ExportBg.LEATHER -> Color.rgb(60, 32, 14)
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
            ExportBg.TILEWORK -> Color.argb(90, 0, 20, 40)
            ExportBg.LEATHER -> Color.argb(130, 40, 20, 6)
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

    // ------------------------------------------------------------------ ابزارهای مشترک نقش‌ها

    /** ستارهٔ هشت‌پر (دو مربعِ چرخیده)؛ نقش اصلی کاشی‌کاری. */
    private fun star8(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        val path = Path()
        for (k in 0 until 16) {
            val ang = k * Math.PI / 8 - Math.PI / 2
            val rad = if (k % 2 == 0) r else r * 0.7f
            val x = cx + (kotlin.math.cos(ang) * rad).toFloat()
            val y = cy + (kotlin.math.sin(ang) * rad).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    /** گل‌سرخیِ هشت‌پر (نقش تخت‌جمشید و تذهیب). */
    private fun rosette(canvas: Canvas, cx: Float, cy: Float, r: Float, petal: Int, center: Int, petals: Int = 8) {
        val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = petal; strokeWidth = max(1f, r * 0.12f) }
        for (k in 0 until petals) {
            val ang = k * 2 * Math.PI / petals
            canvas.drawCircle(cx + (kotlin.math.cos(ang) * r * 0.62f).toFloat(), cy + (kotlin.math.sin(ang) * r * 0.62f).toFloat(), r * 0.34f, pp)
        }
        val cp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = center }
        canvas.drawCircle(cx, cy, r * 0.26f, cp)
    }

    /** لبهٔ ناهموار و پاره‌پارهٔ کاغذ/پوست: نوار تیره‌ای که لبه‌ها را می‌پوشاند. */
    private fun rawEdge(canvas: Canvas, w: Int, h: Int, color: Int, maxInset: Float, rnd: Random) {
        val step = w * 0.02f
        val inner = Path()
        var x = 0f
        inner.moveTo(0f, rnd.nextFloat() * maxInset)
        while (x < w) { x += step; inner.lineTo(min(x, w.toFloat()), rnd.nextFloat() * maxInset) }
        var y = 0f
        while (y < h) { y += step; inner.lineTo(w - rnd.nextFloat() * maxInset, min(y, h.toFloat())) }
        x = w.toFloat()
        while (x > 0) { x -= step; inner.lineTo(max(x, 0f), h - rnd.nextFloat() * maxInset) }
        y = h.toFloat()
        while (y > 0) { y -= step; inner.lineTo(rnd.nextFloat() * maxInset, max(y, 0f)) }
        inner.close()
        inner.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        inner.fillType = Path.FillType.EVEN_ODD
        canvas.drawPath(inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    // ---- پاپیروس مصری

    private fun papyrusDetails(canvas: Canvas, w: Int, h: Int, rnd: Random) {
        val fiber = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        var y = 0f
        while (y < h) {
            fiber.color = if (rnd.nextBoolean()) Color.argb(36, 255, 240, 190) else Color.argb(30, 110, 76, 30)
            fiber.strokeWidth = max(1f, w * (0.0012f + rnd.nextFloat() * 0.0016f))
            canvas.drawLine(0f, y, w.toFloat(), y + w * 0.002f * (rnd.nextFloat() - 0.5f), fiber)
            y += w * (0.004f + rnd.nextFloat() * 0.007f)
        }
        val seam = Paint().apply { color = Color.argb(42, 90, 60, 24); strokeWidth = max(1f, w * 0.0016f) }
        var x = w * (0.14f + rnd.nextFloat() * 0.1f)
        while (x < w) {
            canvas.drawLine(x, 0f, x, h.toFloat(), seam)
            x += w * (0.22f + rnd.nextFloat() * 0.18f)
        }
        rawEdge(canvas, w, h, Color.argb(120, 80, 52, 18), w * 0.014f, rnd)
    }

    // ---- تخت‌جمشید: سنگ ماسه‌ای با نوار گل‌سرخ‌های هخامنشی

    private fun persepolisDetails(canvas: Canvas, w: Int, h: Int) {
        val dark = Color.argb(150, 60, 42, 26)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = dark; strokeWidth = w * 0.0025f }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(34, 60, 42, 26) }
        val bandH = w * 0.075f
        val left = w * 0.05f
        val right = w - w * 0.05f
        for (top in booleanArrayOf(true, false)) {
            val y0 = if (top) w * 0.035f else h - w * 0.035f - bandH
            canvas.drawRect(left, y0, right, y0 + bandH, fill)
            canvas.drawRect(left, y0, right, y0 + bandH, line)
            val n = 9
            val sp = (right - left) / n
            for (i in 0 until n) rosette(canvas, left + sp * (i + 0.5f), y0 + bandH / 2f, bandH * 0.40f, dark, dark)
        }
        // ستون‌های شیاردار دو کنار
        val flute = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(90, 60, 42, 26); strokeWidth = max(1f, w * 0.0018f) }
        val top = w * 0.035f + bandH + w * 0.02f
        val bottom = h - w * 0.035f - bandH - w * 0.02f
        for (side in floatArrayOf(w * 0.035f, w - w * 0.035f)) {
            for (k in -1..1) canvas.drawLine(side + k * w * 0.007f, top, side + k * w * 0.007f, bottom, flute)
        }
    }

    // ---- کاشی‌کاری صفوی: حاشیهٔ لاجوردی با ستارهٔ هشت‌پر

    private fun tileDetails(canvas: Canvas, w: Int, h: Int) {
        val cream = Color.rgb(244, 230, 186)
        val lapis = Color.rgb(20, 40, 110)
        val m = w * 0.035f
        val bw = w * 0.07f
        val ring = Path().apply {
            addRect(m, m, w - m, h - m, Path.Direction.CW)
            addRect(m + bw, m + bw, w - m - bw, h - m - bw, Path.Direction.CW)
            fillType = Path.FillType.EVEN_ODD
        }
        canvas.drawPath(ring, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lapis })
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cream; strokeWidth = max(1f, w * 0.0028f) }
        canvas.drawRect(m, m, w - m, h - m, edge)
        canvas.drawRect(m + bw, m + bw, w - m - bw, h - m - bw, edge)
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cream }
        val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 150, 160) }
        val step = bw * 1.15f
        val r = bw * 0.40f
        fun star(cx: Float, cy: Float) {
            star8(canvas, cx, cy, r, starPaint)
            canvas.drawCircle(cx, cy, r * 0.28f, eye)
        }
        var cx = m + bw / 2f
        while (cx <= w - m - bw / 2f + 1f) {
            star(cx, m + bw / 2f)
            star(cx, h - m - bw / 2f)
            cx += step
        }
        var cy = m + bw / 2f + step
        while (cy <= h - m - bw * 1.2f) {
            star(m + bw / 2f, cy)
            star(w - m - bw / 2f, cy)
            cy += step
        }
        // مشبک بسیار کم‌رنگ در متن
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(26, 244, 230, 186) }
        val g = w * 0.06f
        var yy = m + bw + g
        while (yy < h - m - bw - g / 2) {
            var xx = m + bw + g
            while (xx < w - m - bw - g / 2) {
                canvas.drawCircle(xx, yy, max(1f, w * 0.0025f), dot)
                xx += g
            }
            yy += g
        }
    }

    // ---- نسخهٔ خطی تذهیب‌شده

    private fun illuminatedDetails(canvas: Canvas, w: Int, h: Int) {
        val gold = Color.rgb(200, 154, 56)
        val lapis = Color.rgb(28, 48, 120)
        val red = Color.rgb(150, 40, 36)
        val m = w * 0.04f
        fun frame(inset: Float, color: Int, sw: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; this.color = color; strokeWidth = sw }
            canvas.drawRect(m + inset, m + inset, w - m - inset, h - m - inset, p)
        }
        frame(0f, gold, w * 0.007f)
        frame(w * 0.014f, lapis, w * 0.004f)
        frame(w * 0.026f, gold, w * 0.002f)
        val r = w * 0.04f
        for (cx in floatArrayOf(m, w - m)) for (cy in floatArrayOf(m, h - m)) {
            canvas.drawCircle(cx, cy, r * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 236, 208) })
            rosette(canvas, cx, cy, r, lapis, gold)
        }
        for (cy in floatArrayOf(h / 2f)) for (cx in floatArrayOf(m, w - m)) {
            canvas.drawCircle(cx, cy, r * 0.55f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 236, 208) })
            rosette(canvas, cx, cy, r * 0.55f, red, gold, 6)
        }
        // سرلوح
        val top = m + w * 0.05f
        val band = RectF(w * 0.2f, top, w * 0.8f, top + w * 0.075f)
        canvas.drawRoundRect(band, w * 0.02f, w * 0.02f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lapis })
        canvas.drawRoundRect(band, w * 0.02f, w * 0.02f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = gold; strokeWidth = w * 0.004f })
        val dia = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
        val d = w * 0.011f
        for (i in 0 until 9) {
            val cx = band.left + band.width() * (i + 1) / 10f
            val cy = band.centerY()
            val path = Path().apply { moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close() }
            canvas.drawPath(path, dia)
        }
    }

    // ---- پوست‌نوشتهٔ کهن

    private fun leatherDetails(canvas: Canvas, w: Int, h: Int, rnd: Random) {
        rawEdge(canvas, w, h, Color.argb(150, 40, 22, 8), w * 0.022f, rnd)
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(70, 40, 20, 8); strokeCap = Paint.Cap.ROUND }
        val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(45, 255, 220, 170); strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 9) {
            val x0 = rnd.nextFloat() * w
            val y0 = rnd.nextFloat() * h
            val path = Path().apply {
                moveTo(x0, y0)
                quadTo(x0 + (rnd.nextFloat() - 0.5f) * w * 0.4f, y0 + (rnd.nextFloat() - 0.5f) * w * 0.2f,
                    x0 + (rnd.nextFloat() - 0.5f) * w * 0.5f, y0 + (rnd.nextFloat() - 0.5f) * w * 0.3f)
            }
            dark.strokeWidth = w * (0.002f + rnd.nextFloat() * 0.003f)
            light.strokeWidth = dark.strokeWidth
            canvas.drawPath(path, dark)
            canvas.save(); canvas.translate(dark.strokeWidth * 1.3f, dark.strokeWidth * 1.3f)
            canvas.drawPath(path, light)
            canvas.restore()
        }
        val m = w * 0.05f
        val stitch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(160, 236, 205, 150)
            strokeWidth = max(1.5f, w * 0.003f)
            pathEffect = DashPathEffect(floatArrayOf(w * 0.02f, w * 0.014f), 0f)
        }
        canvas.drawRect(m, m, w - m, h - m, stitch)
    }
}
