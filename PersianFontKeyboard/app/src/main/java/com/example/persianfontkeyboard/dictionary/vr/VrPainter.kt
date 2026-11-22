package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.example.persianfontkeyboard.AppLang
import java.util.Random

/**
 * نقاشی بافت‌های (تکسچر) تالار با Canvas: لوح‌های سنگی کتیبه، لوح بزرگ ورودی، تابلوی خروج و کارت ترجمه.
 * همهٔ بافت‌ها ۱۰۲۴×۵۱۲ هستند (توان دو، برای میپ‌مپ و کیفیت بهتر از دور).
 */
object VrPainter {

    const val W = 1024
    const val H = 512

    private const val INK = 0xFF2A1B10.toInt()
    private const val GOLD = 0xFFC9A24B.toInt()

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, rtl: Boolean): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.12f)
            .setIncludePad(false)
            .setTextDirection(if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .build()

    /** متن را آن‌قدر کوچک می‌کند تا در کادر جا شود. */
    private fun fit(
        text: CharSequence, paint: TextPaint, width: Int, maxH: Int,
        startSize: Float, minSize: Float, rtl: Boolean
    ): StaticLayout {
        var size = startSize
        while (true) {
            paint.textSize = size
            val l = layout(text, paint, width, rtl)
            if (l.height <= maxH || size <= minSize) return l
            size *= 0.92f
        }
    }

    private fun drawCentered(c: Canvas, l: StaticLayout, width: Int, cx: Float, cy: Float) {
        c.save()
        c.translate(cx - width / 2f, cy - l.height / 2f)
        l.draw(c)
        c.restore()
    }

    private fun digits(n: Int): String {
        val s = n.toString()
        if (!AppLang.isPersian) return s
        val sb = StringBuilder()
        for (ch in s) sb.append(if (ch in '0'..'9') ('۰' + (ch - '0')) else ch)
        return sb.toString()
    }

    // ───────────────────────── لوح سنگی ─────────────────────────

    private fun stoneSlab(c: Canvas, seed: Long, accent: Int) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xFFB9A07A.toInt(), 0xFF8C744F.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val rnd = Random(seed)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 900) {
            val dark = rnd.nextBoolean()
            dot.color = if (dark) 0x22000000 else 0x22FFFFFF
            c.drawCircle(rnd.nextFloat() * W, rnd.nextFloat() * H, 1f + rnd.nextFloat() * 2.4f, dot)
        }
        // لکه‌های کهنگی در لبه‌ها
        val vig = Paint().apply {
            shader = RadialGradient(
                W / 2f, H / 2f, W * 0.62f,
                intArrayOf(0x00000000, 0x00000000, 0x55301C0C), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), vig)
        // ترک‌های ظریف
        val crack = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f; color = 0x33301C0C }
        for (i in 0 until 4) {
            var x = rnd.nextFloat() * W
            var y = if (rnd.nextBoolean()) 0f else H.toFloat()
            val dir = if (y == 0f) 1f else -1f
            for (s in 0 until 7) {
                val nx = x + (rnd.nextFloat() - 0.5f) * 90f
                val ny = y + dir * (20f + rnd.nextFloat() * 28f)
                c.drawLine(x, y, nx, ny, crack)
                x = nx; y = ny
            }
        }
        // لبهٔ برآمده و کادر حکاکی‌شده
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        edge.strokeWidth = 14f; edge.color = 0x66000000
        c.drawRect(7f, 7f, W - 7f, H - 7f, edge)
        edge.strokeWidth = 4f; edge.color = 0x55FFFFFF
        c.drawRect(15f, 15f, W - 15f, H - 15f, edge)
        edge.strokeWidth = 6f; edge.color = accent
        c.drawRoundRect(RectF(34f, 34f, W - 34f, H - 34f), 14f, 14f, edge)
        edge.strokeWidth = 2f; edge.color = 0x55000000
        c.drawRoundRect(RectF(46f, 46f, W - 46f, H - 46f), 10f, 10f, edge)
        // گوی‌های گوشه
        val rose = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }
        for (p in listOf(34f to 34f, W - 34f to 34f, 34f to H - 34f, W - 34f to H - 34f)) c.drawCircle(p.first, p.second, 9f, rose)
    }

    /** یک لوح کتیبه: متن (با دبیرهٔ انتخابی) حکاکی‌شده روی سنگ. */
    fun panel(
        text: CharSequence, tf: Typeface, number: Int, total: Int, mine: Boolean
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        stoneSlab(c, 1000L + number, if (mine) GOLD else 0x66402818)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf }
        val width = W - 220
        val l = fit(text, paint, width, H - 190, 190f, 44f, rtl = false)
        // حکاکی: برجستگی روشن زیر سایه
        paint.color = 0x77FFFFFF
        drawCentered(c, l, width, W / 2f + 3f, H / 2f - 6f + 3f)
        paint.color = INK
        drawCentered(c, l, width, W / 2f, H / 2f - 6f)

        val cap = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD; textSize = 26f; color = 0x99402818.toInt(); textAlign = Paint.Align.CENTER
        }
        c.drawText(digits(number) + " / " + digits(total), W / 2f, H - 62f, cap)
        return bmp
    }

    // ───────────────────────── لوح بزرگ ورودی ─────────────────────────

    fun grand(scriptTitle: String, history: String, appTf: Typeface): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        stoneSlab(c, 77L, GOLD)
        val rtl = AppLang.isPersian
        val width = W - 200

        val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; isFakeBoldText = true }
        val title = AppLang.t("تالار کتیبه‌ها — ", "Hall of inscriptions — ") + scriptTitle
        val hl = fit(title, head, width, 130, 58f, 30f, rtl)
        head.color = 0x77FFFFFF; drawCentered(c, hl, width, W / 2f + 2f, 112f + 2f)
        head.color = INK; drawCentered(c, hl, width, W / 2f, 112f)

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD; strokeWidth = 4f }
        c.drawLine(W * 0.28f, 188f, W * 0.72f, 188f, line)
        c.drawCircle(W / 2f, 188f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })

        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFF3A2814.toInt() }
        val bl = fit(snippet(history), body, width, 190, 31f, 20f, rtl)
        drawCentered(c, bl, width, W / 2f, 300f)

        val hint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFF5A3A18.toInt(); isFakeBoldText = true }
        val hh = fit(
            AppLang.t(
                "به هر لوح نگاه کنید و کمی صبر کنید تا ترجمه‌اش بیاید؛ برای رفتن به کنار لوح، روی دایرهٔ کف نگاه کنید.",
                "Look at any plaque and wait a moment for its translation; to walk beside one, look at the circle on the floor."
            ), hint, width, 80, 26f, 18f, rtl
        )
        drawCentered(c, hh, width, W / 2f, 438f)
        return bmp
    }

    private fun snippet(history: String): String {
        val h = history.trim()
        if (h.length <= 250) return h
        val cut = h.substring(0, 250)
        val dot = cut.lastIndexOf('.')
        return if (dot > 120) cut.substring(0, dot + 1) else cut.trimEnd() + "…"
    }

    // ───────────────────────── تابلوی خروج ─────────────────────────

    fun exitSign(appTf: Typeface): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xFF3A2416.toInt(), 0xFF22140B.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 10f; color = GOLD }
        c.drawRoundRect(RectF(24f, 24f, W - 24f, H - 24f), 28f, 28f, edge)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFFFFE9B0.toInt(); isFakeBoldText = true }
        val l = fit(AppLang.t("خروج از تالار", "Leave the hall"), p, W - 200, 150, 110f, 40f, AppLang.isPersian)
        drawCentered(c, l, W - 200, W / 2f, H / 2f - 30f)
        val sub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFFC9B58A.toInt(); textSize = 34f }
        val sl = fit(AppLang.t("نگاه کنید و صبر کنید", "Look and wait"), sub, W - 200, 60, 34f, 22f, AppLang.isPersian)
        drawCentered(c, sl, W - 200, W / 2f, H - 120f)
        return bmp
    }

    // ───────────────────────── کارت ترجمه ─────────────────────────

    /**
     * کارت ترجمه زیر لوح. [original] متن لوح؛ [primary] ترجمهٔ اصلی؛ [secondary] خط کمکی (آوانگاری / انگلیسی)؛
     * [origin] منبع ترجمه. [state]: ۰ = آماده، ۱ = در حال ترجمه، ۲ = پیدا نشد.
     */
    fun card(
        original: CharSequence, originalTf: Typeface, primary: String, secondary: String,
        origin: String, appTf: Typeface, state: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(8f, 8f, W - 8f, H - 8f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xF2271B12.toInt(), 0xF2140D08.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(rect, 40f, 40f, bg)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = GOLD }
        c.drawRoundRect(rect, 40f, 40f, edge)
        edge.strokeWidth = 2f; edge.color = 0x55C9A24B
        c.drawRoundRect(RectF(24f, 24f, W - 24f, H - 24f), 30f, 30f, edge)

        val rtl = AppLang.isPersian
        val width = W - 140

        val op = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = originalTf; color = 0xFFFFE9B0.toInt() }
        val ol = fit(original, op, width, 130, 84f, 34f, rtl = false)
        drawCentered(c, ol, width, W / 2f, 96f)

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88C9A24B.toInt(); strokeWidth = 3f }
        c.drawLine(W * 0.2f, 176f, W * 0.8f, 176f, line)

        val mainText = when (state) {
            1 -> AppLang.t("در حال ترجمه…", "Translating…")
            2 -> AppLang.t("ترجمه‌ای پیدا نشد", "No translation was found")
            else -> primary.ifBlank { "؟" }
        }
        val pp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = appTf; isFakeBoldText = true
            color = if (state == 2) 0xFFFFB300.toInt() else 0xFFFFFFFF.toInt()
        }
        val pl = fit(mainText, pp, width, 170, 62f, 28f, rtl)
        drawCentered(c, pl, width, W / 2f, 276f)

        if (state == 2) {
            val hp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFFD7C7A6.toInt() }
            val hl = fit(
                AppLang.t(
                    "منبع ترجمه را در صفحهٔ تالار عوض کنید (مثلاً «همهٔ منابع»).",
                    "Change the translation source on the hall screen (for example “All sources”)."
                ), hp, width, 90, 28f, 18f, rtl
            )
            drawCentered(c, hl, width, W / 2f, 392f)
        } else if (secondary.isNotBlank() && state == 0) {
            val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = 0xFFD7C7A6.toInt() }
            val sl = fit(secondary, sp, width, 80, 32f, 20f, rtl)
            drawCentered(c, sl, width, W / 2f, 386f)
        }
        if (origin.isNotBlank() && state == 0) {
            val gp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = appTf; color = 0xFF9E8F72.toInt(); textSize = 24f; textAlign = Paint.Align.CENTER
            }
            c.drawText(origin, W / 2f, H - 36f, gp)
        }
        return bmp
    }
}
