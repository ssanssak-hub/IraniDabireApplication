package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint

/**
 * ساخت «کارت اسم»: نام به یکی از دبیره‌های باستانی، همراه با نام فارسی و نام دبیره.
 * سبک «استیکر شفاف» فقط خود نوشته را روی بوم ۵۱۲×۵۱۲ شفاف می‌کشد (با حاشیه‌ی دورِ نوشته).
 */
object NameCardRenderer {

    enum class Style(
        val title: String,
        val top: Int,
        val bottom: Int,
        val text: Int,
        val accent: Int,
        val transparent: Boolean = false
    ) {
        STONE("سنگ‌نبشته", Color.parseColor("#D9C7A0"), Color.parseColor("#B8A27A"), Color.parseColor("#3B2F1E"), Color.parseColor("#6B5638")),
        GOLD("زرین روی شب", Color.parseColor("#101820"), Color.parseColor("#1B2A38"), Color.parseColor("#E7C873"), Color.parseColor("#E7C873")),
        PAPYRUS("پاپیروس", Color.parseColor("#F3E7C9"), Color.parseColor("#E5D3A3"), Color.parseColor("#4A3520"), Color.parseColor("#8B6B3D")),
        ROYAL("آبی شاهانه", Color.parseColor("#0B2A5B"), Color.parseColor("#16407F"), Color.parseColor("#F4F1E8"), Color.parseColor("#D4AF37")),
        STICKER("استیکر شفاف (۵۱۲×۵۱۲)", Color.TRANSPARENT, Color.TRANSPARENT, Color.parseColor("#222222"), Color.parseColor("#222222"), true)
    }

    private const val W = 1080
    private const val H = 1350

    fun render(
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float = 0f,
        // «فیلتر متن اولیه»: اگر true باشد فقط متن دبیره‌ی مقصد کشیده می‌شود (بدون نام فارسی/لاتین و عنوان)
        scriptOnly: Boolean = false
    ): Bitmap = if (style.transparent) {
        renderSticker(ancientText, ancientTypeface, style, rtl, sizeFraction)
    } else {
        renderCard(scriptTitle, ancientText, persianName, ancientTypeface, style, rtl, sizeFraction, scriptOnly)
    }

    private fun layoutOf(text: String, paint: TextPaint, width: Int, rtl: Boolean): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .build()

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun renderCard(
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float,
        scriptOnly: Boolean
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), style.top, style.bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)

        val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 8f
            color = style.accent
        }
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = style.accent
            alpha = 170
        }
        canvas.drawRect(36f, 36f, W - 36f, H - 36f, outer)
        canvas.drawRect(62f, 62f, W - 62f, H - 62f, inner)
        val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.accent }
        for ((cx, cy) in listOf(62f to 62f, (W - 62f) to 62f, 62f to (H - 62f), (W - 62f) to (H - 62f))) {
            canvas.drawCircle(cx, cy, 11f, corner)
        }

        val contentWidth = W - 2 * 130

        // عنوان دبیره
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accent
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
        }
        if (!scriptOnly) {
            val titleLayout = layoutOf(scriptTitle, titlePaint, contentWidth, true)
            drawLayout(canvas, titleLayout, 130f, 150f)
        }

        // نام به دبیره‌ی باستانی: بزرگ‌ترین اندازه‌ای که در کادر جا شود
        val ancientPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = ancientTypeface
        }
        val text = if (ancientText.isBlank()) " " else ancientText
        // اندازه‌ی شروع = همان اندازه‌ی فونت اپلیکیشن به نسبت عرض بوم؛ فقط اگر جا نشد کوچک‌تر می‌شود
        var size = if (sizeFraction > 0f) (sizeFraction * W).coerceIn(20f, 300f) else 300f
        var ancientLayout = layoutOf(text, ancientPaint.apply { textSize = size }, contentWidth, rtl)
        // در حالت «فقط دبیره» کل کارت به متن مقصد می‌رسد؛ در حالت عادی بالا و پایین برای نام‌ها می‌ماند
        val areaTop = if (scriptOnly) 130f else 260f
        val areaHeight = if (scriptOnly) H - 260f else 700f
        val maxHeight = areaHeight - 60f
        val maxLines = if (scriptOnly) 5 else 3
        while (size > 12f && (ancientLayout.height > maxHeight || ancientLayout.lineCount > maxLines)) {
            size -= 12f
            ancientLayout = layoutOf(text, ancientPaint.apply { textSize = size }, contentWidth, rtl)
        }
        drawLayout(canvas, ancientLayout, 130f, areaTop + (areaHeight - ancientLayout.height) / 2f)

        if (scriptOnly) return bmp

        // خط جداکننده
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accent
            strokeWidth = 3f
        }
        canvas.drawLine(W / 2f - 200f, 1040f, W / 2f + 200f, 1040f, line)

        // نام فارسی
        val faPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = Typeface.DEFAULT_BOLD
        }
        val faText = if (persianName.isBlank()) " " else persianName
        var faSize = 72f
        var faLayout = layoutOf(faText, faPaint.apply { textSize = faSize }, contentWidth, true)
        while (faSize > 34f && faLayout.lineCount > 2) {
            faSize -= 4f
            faLayout = layoutOf(faText, faPaint.apply { textSize = faSize }, contentWidth, true)
        }
        drawLayout(canvas, faLayout, 130f, 1075f)

        // امضای پایین کارت
        val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accent
            alpha = 190
            textSize = 30f
            typeface = Typeface.DEFAULT
        }
        val footLayout = layoutOf("دبیره ایرانی", footPaint, contentWidth, true)
        drawLayout(canvas, footLayout, 130f, 1240f)

        return bmp
    }

    private fun renderSticker(
        ancientText: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float
    ): Bitmap {
        val side = 512
        val pad = 28
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val width = side - 2 * pad
        val text = if (ancientText.isBlank()) " " else ancientText

        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = ancientTypeface
        }
        val stroke = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = ancientTypeface
            this.style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 12f
        }

        var size = if (sizeFraction > 0f) (sizeFraction * side).coerceIn(16f, 220f) else 220f
        var fillLayout = layoutOf(text, fill.apply { textSize = size }, width, rtl)
        while (size > 12f && fillLayout.height > width) {
            size -= 8f
            fillLayout = layoutOf(text, fill.apply { textSize = size }, width, rtl)
        }
        stroke.strokeWidth = (size * 0.08f).coerceIn(4f, 12f)
        val strokeLayout = layoutOf(text, stroke.apply { textSize = size }, width, rtl)

        val top = (side - fillLayout.height) / 2f
        drawLayout(canvas, strokeLayout, pad.toFloat(), top)
        drawLayout(canvas, fillLayout, pad.toFloat(), top)
        return bmp
    }
}
