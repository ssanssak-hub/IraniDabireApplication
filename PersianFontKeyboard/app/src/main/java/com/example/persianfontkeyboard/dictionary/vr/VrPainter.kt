package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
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
import com.example.persianfontkeyboard.handwriting.HandwritingRender
import com.example.persianfontkeyboard.handwriting.HandwritingShape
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

    // ───────────────────────── نشان فروهر (حرف فونت) ─────────────────────────

    /** دو نشان فروهر در فونت برنامه (U+1CB4 و U+1CB5). */
    const val FARAVAHAR_MAIN = "\u1CB4"
    const val FARAVAHAR_EXIT = "\u1CB5"

    /**
     * یک حرف فروهر را با فونت [tf] (فونت پیش‌فرض برنامه) روی بافت شفاف ۲:۱ می‌کشد؛ رنگ طلایی تم، با سایهٔ تیره
     * تا روی سنگ خوانا بماند. شکل حرف دقیقاً در کادر جا می‌شود (از خطوط خود حرف اندازه گرفته می‌شود).
     */
    fun sigil(tf: Typeface, glyph: String, theme: VrTheme): Bitmap {
        val bw = 1024
        val bh = 512
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 400f; style = Paint.Style.FILL }
        val path = Path()
        p.getTextPath(glyph, 0, glyph.length, 0f, 0f, path)
        val r = RectF()
        path.computeBounds(r, true)
        if (r.width() < 1f || r.height() < 1f) return bmp
        val pad = 14f
        val s = minOf((bw - 2 * pad) / r.width(), (bh - 2 * pad) / r.height())
        c.translate(bw / 2f, bh / 2f)
        c.scale(s, s)
        c.translate(-r.centerX(), -r.centerY())
        p.color = argb(0x000000, 0x99)
        c.save(); c.translate(5f / s, 6f / s); c.drawPath(path, p); c.restore()
        p.color = argb(theme.carpetTrim)
        c.drawPath(path, p)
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

    // ───────────────────────── دکمه‌های کارت (بلندگو و دست‌خط) ─────────────────────────

    /**
     * یک دکمهٔ گرد روی کارت. [kind] = [VrCard.BTN_SPEAKER] یا [VrCard.BTN_HANDWRITING]؛
     * [active] = دکمه روشن است (در حال پخش تلفظ / دست‌خط نمایان است). جای دکمه‌ها از [VrCard] می‌آید
     * تا با ناحیهٔ لمس/نگاه رندرر یکی باشد.
     */
    private fun cardButton(c: Canvas, kind: Int, active: Boolean, theme: VrTheme) {
        val cx = VrCard.buttonCx(kind)
        val cy = VrCard.BTN_CY
        val r = VrCard.BTN_RADIUS
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (active) argb(theme.accent) else argb(theme.accent, 0x30)
        }
        c.drawCircle(cx, cy, r, fill)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f; color = argb(theme.accent)
        }
        c.drawCircle(cx, cy, r, ring)

        val ink = if (active) argb(theme.cardTop) else 0xFFFFFFFF.toInt()
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = r * 0.11f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = ink
        }
        val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }

        if (kind == VrCard.BTN_SPEAKER) {
            // بدنهٔ بلندگو + دو موج صدا
            val body = Path().apply {
                moveTo(cx - 0.46f * r, cy - 0.17f * r)
                lineTo(cx - 0.22f * r, cy - 0.17f * r)
                lineTo(cx + 0.06f * r, cy - 0.44f * r)
                lineTo(cx + 0.06f * r, cy + 0.44f * r)
                lineTo(cx - 0.22f * r, cy + 0.17f * r)
                lineTo(cx - 0.46f * r, cy + 0.17f * r)
                close()
            }
            c.drawPath(body, solid)
            for (k in 1..2) {
                val rr = 0.24f * r * k + 0.06f * r
                c.drawArc(RectF(cx + 0.06f * r - rr, cy - rr, cx + 0.06f * r + rr, cy + rr), -48f, 96f, false, line)
            }
        } else if (kind == VrCard.BTN_TRACE) {
            // نشانگشت روی نقطه‌چین: مشق
            for (k in 0..4) c.drawCircle(cx - 0.44f * r + k * 0.22f * r, cy + 0.36f * r, 0.055f * r, solid)
            c.drawLine(cx + 0.3f * r, cy - 0.45f * r, cx - 0.05f * r, cy + 0.08f * r, Paint(line).apply { strokeWidth = r * 0.24f })
        } else {
            // مداد + خط دست‌نویس زیر آن
            val s2 = 0.70710678f
            val tx = cx - 0.40f * r; val ty = cy + 0.32f * r        // نوک
            val ex = cx + 0.40f * r; val ey = cy - 0.48f * r        // انتهای مداد
            val dx = s2; val dy = -s2                                // جهت نوک ← انتها
            val nx = s2; val ny = s2                                 // عمود بر مداد
            val w = 0.15f * r
            val bx = tx + dx * 0.26f * r; val by = ty + dy * 0.26f * r
            val pen = Path().apply {
                moveTo(tx, ty)
                lineTo(bx + nx * w, by + ny * w)
                lineTo(ex + nx * w, ey + ny * w)
                lineTo(ex - nx * w, ey - ny * w)
                lineTo(bx - nx * w, by - ny * w)
                close()
            }
            c.drawPath(pen, solid)
            val wave = Path().apply {
                moveTo(cx - 0.50f * r, cy + 0.52f * r)
                quadTo(cx - 0.30f * r, cy + 0.34f * r, cx - 0.12f * r, cy + 0.52f * r)
                quadTo(cx + 0.06f * r, cy + 0.70f * r, cx + 0.46f * r, cy + 0.50f * r)
            }
            c.drawPath(wave, line)
        }
    }

    // ───────────────────────── کارت ترجمه ─────────────────────────

    /**
     * کارت ترجمه زیر لوح. [original] واژهٔ لوح که با [originalTf] (فونت پیش‌فرض اپلیکیشن) کشیده می‌شود؛
     * [primary] ترجمهٔ اصلی؛ [secondary] خط کمکی (آوانگاری / انگلیسی)؛ [origin] منبع ترجمه — هر سه
     * با [translationTf] (فونت پیش‌فرض گوشی). [state]: ۰ = آماده، ۱ = در حال ترجمه، ۲ = پیدا نشد.
     *
     * بالای کارت دو دکمه است: بلندگو (چپ، [speaking] = در حال پخش) و دست‌خط (راست).
     * [handMode]: ۰ = ترجمه، ۱ = دست‌خط واژه ([handShape]) به‌جای ترجمهٔ بزرگ، ۲ = واژه دست‌خط اختصاصی ندارد.
     */
    fun card(
        original: CharSequence, originalTf: Typeface, primary: String, secondary: String,
        origin: String, translationTf: Typeface, state: Int, theme: VrTheme = VrTheme.CLASSIC,
        speaking: Boolean = false, handMode: Int = 0, handShape: HandwritingShape? = null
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

        // واژه: میان دو دکمه (پهنای کمتر تا زیر آیکون‌ها نرود)
        val wordW = (VrCard.TEX_W - 2f * (VrCard.TEX_W - VrCard.buttonCx(VrCard.BTN_TRACE) + VrCard.BTN_RADIUS + 12f)).toInt()
        val op = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = originalTf; color = argb(theme.cardOriginal) }
        val ol = fit(original, op, wordW, 130, 84f, 34f, rtl = false)
        drawCentered(c, ol, wordW, W / 2f, 96f)

        cardButton(c, VrCard.BTN_SPEAKER, speaking, theme)
        cardButton(c, VrCard.BTN_HANDWRITING, handMode != 0, theme)
        cardButton(c, VrCard.BTN_TRACE, false, theme)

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

        if (handMode != 0 && state != 1) {
            // حالت دست‌خط: دست‌خط (یا پیام «ندارد») در میانه، ترجمه کوچک‌تر زیرش
            if (handMode == 1 && handShape != null && !handShape.isEmpty) {
                HandwritingRender.draw(c, handShape, RectF(140f, 190f, W - 140f, 340f), argb(theme.cardOriginal))
            } else {
                val mp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = translationTf; isFakeBoldText = true; color = 0xFFFFB300.toInt()
                }
                val ml = fit(AppLang.t("این واژه دست‌خط اختصاصی ندارد", "This word has no dedicated handwriting"), mp, width, 120, 54f, 26f, rtl)
                drawCentered(c, ml, width, W / 2f, 265f)
            }
            drawCentered(c, fit(mainText, pp, width, 80, 46f, 22f, rtl), width, W / 2f, 386f)
        } else {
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
