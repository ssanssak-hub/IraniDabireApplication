package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.min

/**
 * حالت «کتیبه»: چیدمان ستونی حروف روی پس‌زمینهٔ سنگی با حاشیهٔ تزئینی.
 * خروجی مناسب اشتراک‌گذاری / استوری عمودی.
 */
object InscriptionRenderer {

    data class InscriptionStyle(
        val bgTop: Int = 0xFF3E2723.toInt(),
        val bgBottom: Int = 0xFF5D4037.toInt(),
        val border: Int = 0xFFD7CCC8.toInt(),
        val accent: Int = 0xFFBCAAA4.toInt(),
        val textColor: Int = 0xFFFFF8E1.toInt()
    )

    /**
     * @param text متن (معمولاً دبیره)؛ حرف‌به‌حرف ستونی چیده می‌شود.
     * @param vertical true = ستون عمودی (کتیبه کلاسیک)
     */
    fun render(
        text: String,
        typeface: Typeface,
        width: Int = 720,
        height: Int = 1280,
        visual: InscriptionStyle = InscriptionStyle(),
        vertical: Boolean = true
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width.coerceAtLeast(320), height.coerceAtLeast(480), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // پس‌زمینهٔ سنگی
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                visual.bgTop, visual.bgBottom,
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
        // بافت نقطه‌ای ملایم
        val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x22FFFFFF
            this.style = Paint.Style.FILL
        }
        var i = 0
        while (i < 120) {
            val x = ((i * 97) % 100) / 100f * width
            val y = ((i * 53 + 17) % 100) / 100f * height
            c.drawCircle(x, y, 1.2f + (i % 3), grain)
            i++
        }
        val margin = min(width, height) * 0.08f
        val outer = RectF(margin * 0.55f, margin * 0.55f, width - margin * 0.55f, height - margin * 0.55f)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = margin * 0.18f
            color = visual.border
        }
        c.drawRoundRect(outer, margin * 0.15f, margin * 0.15f, borderPaint)
        val inner = RectF(margin, margin, width - margin, height - margin)
        borderPaint.strokeWidth = margin * 0.06f
        borderPaint.color = visual.accent
        c.drawRoundRect(inner, margin * 0.1f, margin * 0.1f, borderPaint)
        // گوشه‌های تزئینی
        drawCornerOrnament(c, margin, margin, margin * 0.45f, visual.accent, 0)
        drawCornerOrnament(c, width - margin, margin, margin * 0.45f, visual.accent, 1)
        drawCornerOrnament(c, margin, height - margin, margin * 0.45f, visual.accent, 2)
        drawCornerOrnament(c, width - margin, height - margin, margin * 0.45f, visual.accent, 3)

        val cleaned = text.replace("\u202E", "").replace("\u202C", "").trim()
        if (cleaned.isEmpty()) return bmp

        val glyphs = ArrayList<String>()
        var idx = 0
        while (idx < cleaned.length) {
            val cp = cleaned.codePointAt(idx)
            val n = Character.charCount(cp)
            if (!Character.isWhitespace(cp)) glyphs.add(String(Character.toChars(cp)))
            idx += n
        }
        if (glyphs.isEmpty()) return bmp

        val areaW = width - 2 * margin
        val areaH = height - 2 * margin
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            color = visual.textColor
            textAlign = Paint.Align.CENTER
        }

        if (vertical) {
            val cellH = areaH / glyphs.size.coerceAtLeast(1)
            val textSize = min(areaW * 0.55f, cellH * 0.72f)
            paint.textSize = textSize
            val fm = paint.fontMetrics
            val cx = width / 2f
            for ((gi, g) in glyphs.withIndex()) {
                val cy = margin + cellH * (gi + 0.5f) - (fm.ascent + fm.descent) / 2f
                c.drawText(g, cx, cy, paint)
            }
        } else {
            // چند ستون باریک
            val cols = 2
            val perCol = (glyphs.size + cols - 1) / cols
            val colW = areaW / cols
            val cellH = areaH / perCol.coerceAtLeast(1)
            paint.textSize = min(colW * 0.5f, cellH * 0.7f)
            val fm = paint.fontMetrics
            for ((gi, g) in glyphs.withIndex()) {
                val col = gi / perCol
                val row = gi % perCol
                val cx = margin + colW * (col + 0.5f)
                val cy = margin + cellH * (row + 0.5f) - (fm.ascent + fm.descent) / 2f
                c.drawText(g, cx, cy, paint)
            }
        }
        return bmp
    }

    private fun drawCornerOrnament(c: Canvas, x: Float, y: Float, r: Float, color: Int, corner: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.style = Paint.Style.STROKE
            strokeWidth = r * 0.12f
        }
        val path = Path()
        when (corner) {
            0 -> { path.moveTo(x, y + r); path.lineTo(x, y); path.lineTo(x + r, y) }
            1 -> { path.moveTo(x - r, y); path.lineTo(x, y); path.lineTo(x, y + r) }
            2 -> { path.moveTo(x, y - r); path.lineTo(x, y); path.lineTo(x + r, y) }
            else -> { path.moveTo(x - r, y); path.lineTo(x, y); path.lineTo(x, y - r) }
        }
        c.drawPath(path, p)
        c.drawCircle(x, y, r * 0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.style = Paint.Style.FILL
        })
    }
}
