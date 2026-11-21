package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * پس‌زمینه‌های آمادهٔ تالار. همه با کد کشیده می‌شوند (بدون فایل تصویر و بدون اینترنت): یک شیب رنگ + یک «کاشی»
 * الگوی کوچک که تکرار می‌شود (مثل الگوهای تلگرام). ادمین اصلی یکی را انتخاب می‌کند و برای همه اعمال می‌شود.
 */
object TalarBackgrounds {

    enum class Pattern { NONE, DOODLE, STARS, GEOMETRIC, WAVES, DOTS }

    class Preset(
        val id: String,
        val fa: String,
        val en: String,
        val colors: IntArray,
        /** 90 = از بالا به پایین؛ هر مقدار دیگر = اریب. */
        val angle: Int,
        val pattern: Pattern,
        val patternColor: Int,
        /** شفافیت الگو ۰..۲۵۵ */
        val patternAlpha: Int
    ) {
        fun title(): String = AppLang.t(fa, en)
    }

    /** شناسهٔ «پیش‌فرض»: بدون پس‌زمینه ویژه؛ رنگ زمینهٔ تم برنامه دیده می‌شود. */
    const val DEFAULT_ID = "app"

    val ALL: List<Preset> = listOf(
        Preset(DEFAULT_ID, "پیش‌فرض (هم‌رنگ تم)", "Default (theme color)", intArrayOf(), 90, Pattern.NONE, 0, 0),
        Preset("tg_day", "روز تلگرامی", "Telegram day",
            intArrayOf(0xFF8FBF86.toInt(), 0xFFD3E39B.toInt()), 90, Pattern.DOODLE, 0xFF2E5A2B.toInt(), 70),
        Preset("tg_sky", "آسمان آبی", "Blue sky",
            intArrayOf(0xFF74B3E8.toInt(), 0xFFDDF0FB.toInt()), 90, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 110),
        Preset("tg_night", "شب تلگرامی", "Telegram night",
            intArrayOf(0xFF0E1A2B.toInt(), 0xFF1E3858.toInt()), 90, Pattern.DOODLE, 0xFF9DB7D8.toInt(), 45),
        Preset("aurora", "شفق", "Aurora",
            intArrayOf(0xFF2A1B5E.toInt(), 0xFF8A3FA6.toInt(), 0xFFE9718E.toInt()), 135, Pattern.STARS, 0xFFFFFFFF.toInt(), 150),
        Preset("turquoise", "فیروزهٔ نیشابور", "Nishapur turquoise",
            intArrayOf(0xFF0A6F6B.toInt(), 0xFF58CDBF.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFFFFF.toInt(), 60),
        Preset("desert", "شن‌های کویر (گره‌چینی)", "Desert sand (girih)",
            intArrayOf(0xFFE6C494.toInt(), 0xFFF7E6C4.toInt()), 135, Pattern.GEOMETRIC, 0xFF8A5A2B.toInt(), 55),
        Preset("forest", "جنگل", "Forest",
            intArrayOf(0xFF1B4528.toInt(), 0xFF5A9B59.toInt()), 90, Pattern.DOODLE, 0xFFD8F0C8.toInt(), 50),
        Preset("sakura", "شکوفه", "Blossom",
            intArrayOf(0xFFF6C4D9.toInt(), 0xFFFDEEF4.toInt()), 90, Pattern.DOTS, 0xFFD6638F.toInt(), 80),
        Preset("ocean", "اقیانوس", "Ocean",
            intArrayOf(0xFF0A2463.toInt(), 0xFF3E92CC.toInt()), 90, Pattern.WAVES, 0xFFFFFFFF.toInt(), 55),
        Preset("paper", "کاغذ کرم", "Cream paper",
            intArrayOf(0xFFF6F0E0.toInt(), 0xFFEADFC3.toInt()), 90, Pattern.DOTS, 0xFF8C7A55.toInt(), 55),
        Preset("wa_green", "سبز واتساپی", "WhatsApp green",
            intArrayOf(0xFFE5DDD5.toInt(), 0xFFD5E8C8.toInt()), 90, Pattern.DOODLE, 0xFF4C7A3F.toInt(), 60),
        Preset("wa_dark", "شب واتساپی", "WhatsApp dark",
            intArrayOf(0xFF0B141A.toInt(), 0xFF16262D.toInt()), 90, Pattern.DOODLE, 0xFF7FA3A8.toInt(), 38),
        Preset("tg_pink", "صورتی تلگرامی", "Telegram pink",
            intArrayOf(0xFFE8A7C8.toInt(), 0xFFF6D6E6.toInt()), 90, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 100),
        Preset("tg_violet", "بنفش تلگرامی", "Telegram violet",
            intArrayOf(0xFF6A4FB3.toInt(), 0xFFB59CE8.toInt()), 135, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 70),
        Preset("sunset", "غروب", "Sunset",
            intArrayOf(0xFFFF7E5F.toInt(), 0xFFFEB47B.toInt(), 0xFFFFE3A3.toInt()), 90, Pattern.STARS, 0xFFFFFFFF.toInt(), 120),
        Preset("midnight", "نیمه‌شب", "Midnight",
            intArrayOf(0xFF020617.toInt(), 0xFF0F2A5C.toInt()), 90, Pattern.STARS, 0xFFFFFFFF.toInt(), 170),
        Preset("lavender", "اسطوخودوس", "Lavender",
            intArrayOf(0xFFD9CCF2.toInt(), 0xFFF2ECFB.toInt()), 90, Pattern.DOTS, 0xFF7B5CC4.toInt(), 70),
        Preset("mint", "نعنایی", "Mint",
            intArrayOf(0xFFBDEBD7.toInt(), 0xFFEAFAF2.toInt()), 90, Pattern.WAVES, 0xFF2E8B6B.toInt(), 60),
        Preset("royal_gold", "طلایی سلطنتی (گره‌چینی)", "Royal gold (girih)",
            intArrayOf(0xFF3B2A12.toInt(), 0xFF9A7220.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFE9A8.toInt(), 55),
        Preset("lapis", "لاجورد (گره‌چینی)", "Lapis (girih)",
            intArrayOf(0xFF0B2A6B.toInt(), 0xFF2F5FC4.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFFFFF.toInt(), 50),
        Preset("cherry", "شیرین‌گیلاس", "Cherry",
            intArrayOf(0xFF7A0F2B.toInt(), 0xFFD6456B.toInt()), 135, Pattern.DOTS, 0xFFFFFFFF.toInt(), 70),
        Preset("slate", "سنگ‌پهن", "Slate",
            intArrayOf(0xFF263238.toInt(), 0xFF455A64.toInt()), 90, Pattern.WAVES, 0xFFFFFFFF.toInt(), 35),
        Preset("discord", "شب دیسکوردی", "Discord night",
            intArrayOf(0xFF2B2D31.toInt(), 0xFF1E1F22.toInt()), 90, Pattern.DOTS, 0xFF5865F2.toInt(), 70),
        Preset("signal", "آبی سیگنالی", "Signal blue",
            intArrayOf(0xFF2C6BED.toInt(), 0xFF7FA8F5.toInt()), 90, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 70),
        Preset("twitter", "آبی شبانه", "Night blue",
            intArrayOf(0xFF15202B.toInt(), 0xFF1E2F42.toInt()), 90, Pattern.WAVES, 0xFF1D9BF0.toInt(), 45),
        Preset("coffee", "قهوه", "Coffee",
            intArrayOf(0xFF3E2A1F.toInt(), 0xFF8B5E3C.toInt()), 90, Pattern.DOTS, 0xFFF1D9BF.toInt(), 55),
        Preset("peach", "هلویی", "Peach",
            intArrayOf(0xFFFFC8A8.toInt(), 0xFFFFEBDD.toInt()), 90, Pattern.DOODLE, 0xFFE2734A.toInt(), 70),
        Preset("lemon", "لیمویی", "Lemon",
            intArrayOf(0xFFFFF3A6.toInt(), 0xFFFFFBDF.toInt()), 90, Pattern.DOTS, 0xFFC9A800.toInt(), 70),
        Preset("galaxy", "کهکشان", "Galaxy",
            intArrayOf(0xFF0B0C2A.toInt(), 0xFF3A1C71.toInt(), 0xFF8E3FA6.toInt()), 135, Pattern.STARS, 0xFFFFFFFF.toInt(), 180),
        Preset("emerald", "زمرد (گره‌چینی)", "Emerald (girih)",
            intArrayOf(0xFF064E3B.toInt(), 0xFF10B981.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFFFFF.toInt(), 50),
        Preset("ruby", "یاقوت (گره‌چینی)", "Ruby (girih)",
            intArrayOf(0xFF5C0A1E.toInt(), 0xFFC2284D.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFD6DE.toInt(), 55),
        Preset("pomegranate", "انار", "Pomegranate",
            intArrayOf(0xFF8E1B3A.toInt(), 0xFFE35D6A.toInt()), 90, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 60),
        Preset("rainy", "روز بارانی", "Rainy day",
            intArrayOf(0xFF9FB4C7.toInt(), 0xFFDCE6EF.toInt()), 90, Pattern.WAVES, 0xFF4A6178.toInt(), 50),
        Preset("glacier", "یخچال", "Glacier",
            intArrayOf(0xFFCFEFFF.toInt(), 0xFFF4FBFF.toInt()), 135, Pattern.STARS, 0xFF5AA9D6.toInt(), 120),
        Preset("saffron", "زعفرانی (گره‌چینی)", "Saffron (girih)",
            intArrayOf(0xFFB45309.toInt(), 0xFFF5B93A.toInt()), 135, Pattern.GEOMETRIC, 0xFFFFF3C4.toInt(), 55),
        Preset("tulip", "لاله", "Tulip",
            intArrayOf(0xFFD7263D.toInt(), 0xFFFF8FA3.toInt()), 90, Pattern.DOODLE, 0xFFFFFFFF.toInt(), 75),
        Preset("polar", "شفق قطبی", "Polar aurora",
            intArrayOf(0xFF03231F.toInt(), 0xFF0F766E.toInt(), 0xFF5EEAD4.toInt()), 135, Pattern.STARS, 0xFFFFFFFF.toInt(), 150),
        Preset("lilac_wave", "موج بنفش", "Lilac wave",
            intArrayOf(0xFF4C1D95.toInt(), 0xFFC084FC.toInt()), 90, Pattern.WAVES, 0xFFFFFFFF.toInt(), 50),
        Preset("amoled", "مشکی ساده", "Plain black",
            intArrayOf(0xFF000000.toInt(), 0xFF0A0A0A.toInt()), 90, Pattern.NONE, 0, 0)
    )

    fun find(id: String?): Preset? = ALL.firstOrNull { it.id == id }

    /** null = پیش‌فرض/ناشناخته (پس‌زمینهٔ تم دیده می‌شود). برای هر فراخوانی Drawable تازه می‌دهد (اندازه‌اش مستقل است). */
    fun drawable(ctx: Context, id: String?): Drawable? {
        val p = find(id) ?: return null
        if (p.id == DEFAULT_ID || p.colors.isEmpty()) return null
        return BgDrawable(p, tileFor(ctx, p))
    }

    // ───────────────────────── کاشی الگو ─────────────────────────

    private val tiles = HashMap<String, Bitmap>()

    private fun tileFor(ctx: Context, p: Preset): Bitmap? {
        if (p.pattern == Pattern.NONE) return null
        val d = ctx.resources.displayMetrics.density
        val key = "${p.id}@$d"
        synchronized(tiles) {
            tiles[key]?.let { return it }
            val t = buildTile(p, d)
            tiles[key] = t
            return t
        }
    }

    private fun buildTile(p: Preset, d: Float): Bitmap {
        val side = when (p.pattern) {
            Pattern.GEOMETRIC -> (4 * 56 * d).toInt()
            Pattern.DOTS -> (8 * 22 * d).toInt()
            else -> (260 * d).toInt()
        }
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.patternColor
            alpha = p.patternAlpha
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * d
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (p.pattern) {
            Pattern.DOODLE -> drawDoodles(c, side, d, ink)
            Pattern.STARS -> drawStars(c, side, d, ink)
            Pattern.GEOMETRIC -> drawGirih(c, side, d, ink)
            Pattern.WAVES -> drawWaves(c, side, d, ink)
            Pattern.DOTS -> drawDots(c, side, d, ink)
            Pattern.NONE -> Unit
        }
        return bmp
    }

    /** شکل‌های کوچک دست‌کشیده در شبکهٔ ۵×۵ (هر شکل کاملاً داخل خانهٔ خودش؛ درز کاشی دیده نمی‌شود). */
    private fun drawDoodles(c: Canvas, side: Int, d: Float, ink: Paint) {
        val rnd = Random(7)
        val n = 5
        val cell = side / n.toFloat()
        for (gy in 0 until n) for (gx in 0 until n) {
            val cx = gx * cell + cell / 2f + (rnd.nextFloat() - 0.5f) * cell * 0.25f
            val cy = gy * cell + cell / 2f + (rnd.nextFloat() - 0.5f) * cell * 0.25f
            val r = cell * (0.20f + rnd.nextFloat() * 0.08f)
            c.save()
            c.rotate(rnd.nextInt(-25, 25).toFloat(), cx, cy)
            when ((gx * 3 + gy * 5 + rnd.nextInt(4)) % 7) {
                0 -> c.drawCircle(cx, cy, r, ink)
                1 -> { c.drawLine(cx - r, cy, cx + r, cy, ink); c.drawLine(cx, cy - r, cx, cy + r, ink) }
                2 -> c.drawPath(starPath(cx, cy, r, r * 0.45f, 5), ink)
                3 -> c.drawPath(heartPath(cx, cy, r), ink)
                4 -> c.drawRoundRect(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f, r * 0.3f, r * 0.3f, ink)
                5 -> c.drawPath(squiggle(cx, cy, r), ink)
                else -> c.drawPath(starPath(cx, cy, r, r * 0.7f, 3), ink)
            }
            c.restore()
        }
    }

    private fun drawStars(c: Canvas, side: Int, d: Float, ink: Paint) {
        val rnd = Random(11)
        val dot = Paint(ink).apply { style = Paint.Style.FILL }
        repeat(60) {
            val x = rnd.nextFloat() * side
            val y = rnd.nextFloat() * side
            c.drawCircle(x, y, (0.6f + rnd.nextFloat() * 1.4f) * d, dot)
        }
        repeat(7) {
            val x = 20 * d + rnd.nextFloat() * (side - 40 * d)
            val y = 20 * d + rnd.nextFloat() * (side - 40 * d)
            val r = (4f + rnd.nextFloat() * 4f) * d
            c.drawLine(x - r, y, x + r, y, ink)
            c.drawLine(x, y - r, x, y + r, ink)
        }
    }

    /** ستارهٔ هشت‌پر (دو مربع ۴۵ درجه) در شبکه + حلقه‌های کوچک در گوشه‌ها — الهام‌گرفته از گره‌چینی. */
    private fun drawGirih(c: Canvas, side: Int, d: Float, ink: Paint) {
        val cell = side / 4f
        for (gy in 0 until 4) for (gx in 0 until 4) {
            val cx = gx * cell + cell / 2f
            val cy = gy * cell + cell / 2f
            val h = cell * 0.30f
            c.save(); c.translate(cx, cy)
            c.drawRect(-h, -h, h, h, ink)
            c.rotate(45f)
            c.drawRect(-h, -h, h, h, ink)
            c.restore()
            c.drawCircle(cx, cy, cell * 0.07f, ink)
            // گوشهٔ مشترک چهار خانه
            c.drawCircle(gx * cell, gy * cell, cell * 0.09f, ink)
        }
    }

    /** موج‌های سینوسی؛ دورهٔ تناوب = عرض کاشی، پس افقی بی‌درز تکرار می‌شود. */
    private fun drawWaves(c: Canvas, side: Int, d: Float, ink: Paint) {
        val rows = 7
        val gap = side / rows.toFloat()
        val amp = gap * 0.22f
        for (r in 0 until rows) {
            val base = gap * r + gap / 2f
            val path = Path()
            var x = 0f
            path.moveTo(0f, base)
            while (x <= side) {
                x += 4f * d
                path.lineTo(x, base + amp * sin(2.0 * PI * (x / side) * 2.0 + r).toFloat())
            }
            c.drawPath(path, ink)
        }
    }

    private fun drawDots(c: Canvas, side: Int, d: Float, ink: Paint) {
        val dot = Paint(ink).apply { style = Paint.Style.FILL }
        val n = 8
        val sp = side / n.toFloat()
        for (row in 0 until n) for (col in 0 until n) {
            val x = col * sp + sp / 2f + if (row % 2 == 1) sp / 2f else 0f
            val y = row * sp + sp / 2f
            val xx = if (x >= side) x - side else x
            c.drawCircle(xx, y, 1.6f * d, dot)
        }
    }

    private fun starPath(cx: Float, cy: Float, outer: Float, inner: Float, points: Int): Path {
        val p = Path()
        val step = PI / points
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outer else inner
            val a = -PI / 2 + i * step
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    private fun heartPath(cx: Float, cy: Float, r: Float): Path {
        val p = Path()
        p.moveTo(cx, cy + r * 0.9f)
        p.cubicTo(cx - r * 1.6f, cy - r * 0.2f, cx - r * 0.7f, cy - r * 1.2f, cx, cy - r * 0.35f)
        p.cubicTo(cx + r * 0.7f, cy - r * 1.2f, cx + r * 1.6f, cy - r * 0.2f, cx, cy + r * 0.9f)
        return p
    }

    private fun squiggle(cx: Float, cy: Float, r: Float): Path {
        val p = Path()
        p.moveTo(cx - r, cy)
        p.quadTo(cx - r * 0.5f, cy - r * 0.9f, cx, cy)
        p.quadTo(cx + r * 0.5f, cy + r * 0.9f, cx + r, cy)
        return p
    }

    // ───────────────────────── Drawable ─────────────────────────

    private class BgDrawable(private val p: Preset, private val tile: Bitmap?) : Drawable() {
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pat = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            if (tile != null) shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }

        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            val colors = if (p.colors.size >= 2) p.colors else intArrayOf(p.colors[0], p.colors[0])
            bg.shader = if (p.angle == 90)
                LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(), colors, null, Shader.TileMode.CLAMP)
            else
                LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }

        override fun draw(canvas: Canvas) {
            canvas.drawRect(bounds, bg)
            if (tile != null) canvas.drawRect(bounds, pat)
        }

        override fun setAlpha(alpha: Int) { bg.alpha = alpha; pat.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { bg.colorFilter = cf; pat.colorFilter = cf }
        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}
