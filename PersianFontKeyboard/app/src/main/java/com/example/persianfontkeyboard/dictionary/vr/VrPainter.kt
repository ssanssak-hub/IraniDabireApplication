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
 * همهٔ بافت‌ها ۱۰۲۴×۵۱۲ هستند (توان دو، برای میپ‌مپ و کیفیت بهتر از دور). رنگ‌ها از [VrTheme] می‌آیند.
 *
 * فونت‌ها: خودِ واژهٔ کتیبه با فونت پیش‌فرض اپلیکیشن کشیده می‌شود (فونتی که از بیرون می‌آید)؛
 * ترجمه و متن‌های زیر واژه در کارت با فونت پیش‌فرض گوشی ([Typeface.DEFAULT]).
 */
object VrPainter {

    const val W = 1024
    const val H = 512

    private fun argb(rgb: Int, a: Int = 0xFF): Int = (a shl 24) or (rgb and 0xFFFFFF)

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

    private fun stoneSlab(c: Canvas, seed: Long, accent: Int, theme: VrTheme) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), argb(theme.slabTop), argb(theme.slabBottom), Shader.TileMode.CLAMP)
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

    /** یک لوح کتیبه: متن (با فونت پیش‌فرض اپلیکیشن) حکاکی‌شده روی سنگ. */
    fun panel(
        text: CharSequence, tf: Typeface, number: Int, total: Int, mine: Boolean,
        theme: VrTheme = VrTheme.CLASSIC
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        stoneSlab(c, 1000L + number, if (mine) argb(theme.accent) else argb(theme.slabAccent, 0x66), theme)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf }
        val width = W - 220
        val l = fit(text, paint, width, H - 190, 190f, 44f, rtl = false)
        // حکاکی: برجستگی/سایه در کنار متن اصلی
        paint.color = argb(theme.slabEmboss, 0x77)
        drawCentered(c, l, width, W / 2f + 3f, H / 2f - 6f + 3f)
        paint.color = argb(theme.slabInk)
        drawCentered(c, l, width, W / 2f, H / 2f - 6f)

        val cap = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD; textSize = 26f; color = argb(theme.slabInk, 0x99); textAlign = Paint.Align.CENTER
        }
        c.drawText(digits(number) + " / " + digits(total), W / 2f, H - 62f, cap)
        return bmp
    }

    // ───────────────────────── لوح بزرگ ورودی ─────────────────────────

    fun grand(scriptTitle: String, history: String, appTf: Typeface, theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        stoneSlab(c, 77L, argb(theme.accent), theme)
        val rtl = AppLang.isPersian
        val width = W - 200

        val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; isFakeBoldText = true }
        val title = AppLang.t("تالار کتیبه‌ها — ", "Hall of inscriptions — ") + scriptTitle
        val hl = fit(title, head, width, 130, 58f, 30f, rtl)
        head.color = argb(theme.slabEmboss, 0x77); drawCentered(c, hl, width, W / 2f + 2f, 112f + 2f)
        head.color = argb(theme.slabInk); drawCentered(c, hl, width, W / 2f, 112f)

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(theme.accent); strokeWidth = 4f }
        c.drawLine(W * 0.28f, 188f, W * 0.72f, 188f, line)
        c.drawCircle(W / 2f, 188f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(theme.accent) })

        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = argb(theme.slabInk, 0xE6) }
        val bl = fit(snippet(history), body, width, 190, 31f, 20f, rtl)
        drawCentered(c, bl, width, W / 2f, 300f)

        val hint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = argb(theme.slabInk); isFakeBoldText = true }
        val hh = fit(
            AppLang.t(
                "به لوح نگاه کنید و صبر کنید تا ترجمه بیاید • به هر نقطهٔ کف نگاه کنید تا بروید • لمس صفحه/دکمه = راه رفتن خودکار • به بلور کنار ورودی نگاه کنید تا تالار عوض شود.",
                "Look at a plaque and wait for its translation • look at any floor spot to walk there • tap the screen/button = auto-walk • look at the crystal by the entrance to change the hall."
            ), hint, width, 96, 26f, 16f, rtl
        )
        drawCentered(c, hh, width, W / 2f, 428f)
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

    fun exitSign(appTf: Typeface, theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), argb(theme.cardTop), argb(theme.cardBottom), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 10f; color = argb(theme.accent) }
        c.drawRoundRect(RectF(24f, 24f, W - 24f, H - 24f), 28f, 28f, edge)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = argb(theme.cardOriginal); isFakeBoldText = true }
        val l = fit(AppLang.t("خروج از تالار", "Leave the hall"), p, W - 200, 150, 110f, 40f, AppLang.isPersian)
        drawCentered(c, l, W - 200, W / 2f, H / 2f - 30f)
        val sub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = appTf; color = argb(theme.cardSecondary); textSize = 34f }
        val sl = fit(AppLang.t("نگاه کنید و صبر کنید", "Look and wait"), sub, W - 200, 60, 34f, 22f, AppLang.isPersian)
        drawCentered(c, sl, W - 200, W / 2f, H - 120f)
        return bmp
    }

    // ───────────────────────── تابلوی بازی و پیام‌ها (HUD) ─────────────────────────

    /** تابلوی شناور جلوی بیننده: [title] خط کوچک بالا، [body] متن بزرگ، [footer] خط پایین. فونت [tf] = فونت گوشی. */
    fun hud(title: String, body: String, footer: String, tf: Typeface, theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(8f, 8f, W - 8f, H - 8f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), argb(theme.cardTop, 0xEB), argb(theme.cardBottom, 0xEB), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(rect, 44f, 44f, bg)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = argb(theme.accent) }
        c.drawRoundRect(rect, 44f, 44f, edge)
        val rtl = AppLang.isPersian
        val width = W - 140

        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; color = argb(theme.cardSecondary) }
        drawCentered(c, fit(title, tp, width, 70, 40f, 22f, rtl), width, W / 2f, 62f)
        val bp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; isFakeBoldText = true; color = 0xFFFFFFFF.toInt() }
        drawCentered(c, fit(body, bp, width, 230, 96f, 32f, rtl), width, W / 2f, 240f)
        if (footer.isNotBlank()) {
            val fp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; color = argb(theme.cardOriginal) }
            drawCentered(c, fit(footer, fp, width, 100, 40f, 20f, rtl), width, W / 2f, 420f)
        }
        return bmp
    }

    /** برچسب شناور بالای هر بلور (۵۱۲×۱۲۸): نوار رنگی [accent] + متن. */
    fun orbLabel(text: String, accent: Int, tf: Typeface, theme: VrTheme = VrTheme.CLASSIC): Bitmap {
        val bmp = Bitmap.createBitmap(512, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(4f, 4f, 508f, 124f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(theme.cardTop, 0xD8) }
        c.drawRoundRect(rect, 28f, 28f, bg)
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(accent) }
        c.drawRoundRect(RectF(4f, 4f, 26f, 124f), 12f, 12f, bar)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = argb(accent, 0xAA) }
        c.drawRoundRect(rect, 28f, 28f, edge)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; isFakeBoldText = true; color = argb(theme.cardOriginal) }
        val w = 512 - 90
        drawCentered(c, fit(text, p, w, 100, 44f, 18f, AppLang.isPersian), w, 270f, 64f)
        return bmp
    }

    // ───────────────────────── کارت ترجمه ─────────────────────────

    /**
     * کارت ترجمه زیر لوح. [original] واژهٔ لوح که با [originalTf] (فونت پیش‌فرض اپلیکیشن) کشیده می‌شود؛
     * [primary] ترجمهٔ اصلی؛ [secondary] خط کمکی (آوانگاری / انگلیسی)؛ [origin] منبع ترجمه — هر سه
     * با [translationTf] (فونت پیش‌فرض گوشی). [state]: ۰ = آماده، ۱ = در حال ترجمه، ۲ = پیدا نشد.
     */
    fun card(
        original: CharSequence, originalTf: Typeface, primary: String, secondary: String,
        origin: String, translationTf: Typeface, state: Int, theme: VrTheme = VrTheme.CLASSIC
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(8f, 8f, W - 8f, H - 8f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), argb(theme.cardTop, 0xF2), argb(theme.cardBottom, 0xF2), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(rect, 40f, 40f, bg)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = argb(theme.accent) }
        c.drawRoundRect(rect, 40f, 40f, edge)
        edge.strokeWidth = 2f; edge.color = argb(theme.accent, 0x55)
        c.drawRoundRect(RectF(24f, 24f, W - 24f, H - 24f), 30f, 30f, edge)

        val rtl = AppLang.isPersian
        val width = W - 140

        val op = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = originalTf; color = argb(theme.cardOriginal) }
        val ol = fit(original, op, width, 130, 84f, 34f, rtl = false)
        drawCentered(c, ol, width, W / 2f, 96f)

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(theme.accent, 0x88); strokeWidth = 3f }
        c.drawLine(W * 0.2f, 176f, W * 0.8f, 176f, line)

        val mainText = when (state) {
            1 -> AppLang.t("در حال ترجمه…", "Translating…")
            2 -> AppLang.t("ترجمه‌ای پیدا نشد", "No translation was found")
            else -> primary.ifBlank { "؟" }
        }
        val pp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = translationTf; isFakeBoldText = true
            color = if (state == 2) 0xFFFFB300.toInt() else 0xFFFFFFFF.toInt()
        }
        val pl = fit(mainText, pp, width, 170, 62f, 28f, rtl)
        drawCentered(c, pl, width, W / 2f, 276f)

        if (state == 2) {
            val hp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = translationTf; color = argb(theme.cardSecondary) }
            val hl = fit(
                AppLang.t(
                    "منبع ترجمه را در صفحهٔ تالار عوض کنید (مثلاً «همهٔ منابع»).",
                    "Change the translation source on the hall screen (for example “All sources”)."
                ), hp, width, 90, 28f, 18f, rtl
            )
            drawCentered(c, hl, width, W / 2f, 392f)
        } else if (secondary.isNotBlank() && state == 0) {
            val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = translationTf; color = argb(theme.cardSecondary) }
            val sl = fit(secondary, sp, width, 80, 32f, 20f, rtl)
            drawCentered(c, sl, width, W / 2f, 386f)
        }
        if (origin.isNotBlank() && state == 0) {
            val gp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = translationTf; color = argb(theme.cardMuted); textSize = 24f; textAlign = Paint.Align.CENTER
            }
            c.drawText(origin, W / 2f, H - 36f, gp)
        }
        return bmp
    }
}
