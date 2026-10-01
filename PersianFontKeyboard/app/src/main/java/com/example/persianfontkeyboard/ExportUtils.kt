package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import java.io.File
import java.io.FileOutputStream

/**
 * این توابع متن را دقیقاً با همان فونت انتخاب‌شده (نه فونت پیش‌فرض سیستم)
 * روی PDF یا تصویر رسم می‌کنند، با پشتیبانی درست از راست‌به‌چپ فارسی.
 */
object ExportUtils {

    private const val PAGE_WIDTH = 1240   // تقریباً A4 در 150dpi
    private const val PAGE_HEIGHT = 1754
    private const val MARGIN = 80

    private fun buildTextPaint(typeface: android.graphics.Typeface, textSizePx: Float): TextPaint {
        return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.color = Color.BLACK
        }
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val builder = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL)
            .setLineSpacing(1.15f, 1.15f)
            .setIncludePad(false)
        return builder.build()
    }

    /** خروجی گرفتن متن به یک فایل PDF (با صفحه‌بندی خودکار در صورت طولانی بودن متن) */
    fun exportTextToPdf(
        context: Context,
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        outFile: File
    ) {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = textColor
        }
        val contentWidth = PAGE_WIDTH - MARGIN * 2
        val fullLayout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, contentWidth)

        val document = PdfDocument()
        var lineIndex = 0
        var pageNumber = 1

        while (lineIndex < fullLayout.lineCount) {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.translate(MARGIN.toFloat(), MARGIN.toFloat())

            var y = 0f
            val maxY = (PAGE_HEIGHT - MARGIN * 2).toFloat()
            while (lineIndex < fullLayout.lineCount) {
                val lineTop = fullLayout.getLineTop(lineIndex).toFloat()
                val lineBottom = fullLayout.getLineBottom(lineIndex).toFloat()
                val lineHeight = lineBottom - lineTop
                if (y + lineHeight > maxY && y > 0f) break

                val lineStart = fullLayout.getLineStart(lineIndex)
                val lineEnd = fullLayout.getLineEnd(lineIndex)
                val lineText = text.substring(
                    lineStart.coerceAtMost(text.length),
                    lineEnd.coerceAtMost(text.length)
                )
                val lineLayout = buildStaticLayout(lineText, paint, contentWidth)
                canvas.save()
                canvas.translate(0f, y)
                lineLayout.draw(canvas)
                canvas.restore()

                y += lineHeight
                lineIndex++
            }

            canvas.restore()
            document.finishPage(page)
            pageNumber++
        }

        FileOutputStream(outFile).use { fos ->
            document.writeTo(fos)
        }
        document.close()
    }

    /** خروجی گرفتن متن به یک فایل تصویر PNG با اندازه‌ی متناسب با محتوا */
    fun exportTextToImage(
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        outFile: File
    ) {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = textColor
        }
        val width = PAGE_WIDTH
        val contentWidth = width - MARGIN * 2
        val layout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, contentWidth)
        val height = layout.height + MARGIN * 2

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(MARGIN.toFloat(), MARGIN.toFloat())
        layout.draw(canvas)
        canvas.restore()

        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
    }
    /**
     * PNG با پس‌زمینه‌ی کاملاً شفاف و اندازه‌ی چسبیده به متن (برای استیکر، استوری و ویرایشگرهای عکس).
     * رنگ متن همان رنگ انتخاب‌شده است؛ حاشیه‌ی کمی دور متن می‌ماند تا لبه‌ها بریده نشوند.
     */
    fun exportTextToTransparentPng(
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        outFile: File
    ) {
        val bitmap = renderTransparentBitmap(text, typeface, textSizePx, textColor)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
    }

    /** همان بوم شفاف چسبیده به متن، به‌صورت Bitmap (برای ساخت استیکر WebP). */
    fun renderTransparentBitmap(
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int
    ): Bitmap {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = textColor
        }
        val safeText = if (text.isEmpty()) " " else text
        val maxWidth = PAGE_WIDTH - MARGIN * 2
        val wide = buildStaticLayout(safeText, paint, maxWidth)

        var textWidth = 1f
        for (i in 0 until wide.lineCount) {
            textWidth = maxOf(textWidth, wide.getLineWidth(i))
        }
        // چند پیکسل اضافه تا خطی که دقیقاً جا می‌شود، در عرض جدید شکسته نشود
        val layoutWidth = (Math.ceil(textWidth.toDouble()).toInt() + 4).coerceIn(1, maxWidth)
        val layout = buildStaticLayout(safeText, paint, layoutWidth)

        val pad = 32
        val bitmap = Bitmap.createBitmap(layoutWidth + pad * 2, layout.height + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // هیچ رنگ پس‌زمینه‌ای کشیده نمی‌شود؛ Bitmap از ابتدا شفاف است
        canvas.save()
        canvas.translate(pad.toFloat(), pad.toFloat())
        layout.draw(canvas)
        canvas.restore()
        return bitmap
    }
}
