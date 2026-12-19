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
import kotlin.math.max
import java.io.FileOutputStream

/**
 * این توابع متن را دقیقاً با همان فونت انتخاب‌شده (نه فونت پیش‌فرض سیستم)
 * روی PDF یا تصویر رسم می‌کنند، با پشتیبانی درست از راست‌به‌چپ فارسی.
 */
object ExportUtils {

    internal const val PAGE_WIDTH = 1240   // تقریباً A4 در 150dpi
    internal const val PAGE_HEIGHT = 1754
    private const val MARGIN = 80

    /**
     * PDF و عکسِ این صفحه پس‌زمینهٔ سفید دارند؛ در تم تیره رنگ متن ویرایشگر روشن (مثلاً سفید) است و
     * روی سفید دیده نمی‌شود. اگر رنگ با سفید کنتراست کافی نداشته باشد، همان رنگ (با حفظ رنگمایه) تیره می‌شود.
     */
    fun readableOnWhite(color: Int): Int {
        val opaque = Color.rgb(Color.red(color), Color.green(color), Color.blue(color))
        if (contrastWithWhite(opaque) >= 4.5) return opaque
        val hsv = FloatArray(3)
        Color.colorToHSV(opaque, hsv)
        // سفید و خاکستری‌های روشن (بی‌رنگ) یکراست مشکی می‌شوند
        if (hsv[1] < 0.15f) return Color.BLACK
        var v = hsv[2]
        while (v > 0.05f) {
            v -= 0.05f
            val c = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], v))
            if (contrastWithWhite(c) >= 4.5) return c
        }
        return Color.BLACK
    }

    private fun contrastWithWhite(c: Int): Double {
        fun lin(x: Int): Double {
            val v = x / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        val l = 0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c))
        return 1.05 / (l + 0.05)
    }

    internal fun buildTextPaint(typeface: android.graphics.Typeface, textSizePx: Float): TextPaint {
        return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.color = Color.BLACK
        }
    }

    internal fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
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
        outFile: File,
        background: ExportBg = ExportBg.WHITE
    ) {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = ExportBackgrounds.inkFor(background, textColor)
        }
        val ins = ExportBackgrounds.insets(background, PAGE_WIDTH)
        val contentWidth = PAGE_WIDTH - ins.side * 2
        val fullLayout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, contentWidth)

        val document = PdfDocument()
        var lineIndex = 0
        var pageNumber = 1

        while (lineIndex < fullLayout.lineCount) {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            ExportBackgrounds.draw(context, canvas, PAGE_WIDTH, PAGE_HEIGHT, background)
            canvas.save()
            canvas.translate(ins.side.toFloat(), ins.top.toFloat())

            var y = 0f
            val maxY = (PAGE_HEIGHT - ins.top - ins.bottom).toFloat()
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
            ExportSignature.draw(context, canvas, PAGE_WIDTH, PAGE_HEIGHT)
            document.finishPage(page)
            pageNumber++
        }

        FileOutputStream(outFile).use { fos ->
            document.writeTo(fos)
        }
        document.close()
    }

    /**
     * همان صفحه‌بندی A4 خروجی PDF، ولی هر صفحه یک PNG است (برای DOCX تصویری).
     * هر صفحه بلافاصله فشرده می‌شود تا برای متن‌های طولانی حافظه پر نشود.
     */
    fun renderTextPagesPng(
        context: Context,
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        background: ExportBg = ExportBg.WHITE
    ): List<ByteArray> {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = ExportBackgrounds.inkFor(background, textColor)
        }
        val ins = ExportBackgrounds.insets(background, PAGE_WIDTH)
        val contentWidth = PAGE_WIDTH - ins.side * 2
        val fullLayout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, contentWidth)

        val pages = ArrayList<ByteArray>()
        var lineIndex = 0
        while (lineIndex < fullLayout.lineCount) {
            val bitmap = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                ExportBackgrounds.draw(context, canvas, PAGE_WIDTH, PAGE_HEIGHT, background)
                canvas.save()
                canvas.translate(ins.side.toFloat(), ins.top.toFloat())

                var y = 0f
                val maxY = (PAGE_HEIGHT - ins.top - ins.bottom).toFloat()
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
                ExportSignature.draw(context, canvas, PAGE_WIDTH, PAGE_HEIGHT)

                val bos = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
                pages.add(bos.toByteArray())
            } finally {
                bitmap.recycle()
            }
        }
        return pages
    }

    /**
     * خروجی DOCX «تصویری»: هر صفحه یک عکس A4 با همان فونت و پس‌زمینهٔ انتخاب‌شده (مثل خروجی PDF)؛
     * ظاهر دقیقاً همان است ولی در Word ویرایش‌شدنی نیست.
     */
    fun exportTextToDocxImages(
        context: Context,
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        outFile: File,
        background: ExportBg = ExportBg.WHITE
    ) {
        val pages = renderTextPagesPng(context, text, typeface, textSizePx, textColor, background)
        FileOutputStream(outFile).use { fos ->
            DocxWriter.writePageImages(fos, pages, PAGE_WIDTH, PAGE_HEIGHT, "")
        }
    }

    /**
     * خروجی DOCX «متنی»: متن واقعی و قابل ویرایش در Word با نام فونت، اندازه و رنگ.
     * فایل فونت داخل سند گذاشته نمی‌شود (فونت‌های برنامه محافظت‌شده‌اند)؛ برای دیدن همان ظاهر،
     * فونت باید روی سیستم نصب باشد، وگرنه Word فونت جایگزین نشان می‌دهد.
     * صفحهٔ DOCX سفید است؛ پس رنگ متن مثل PDF/عکس خوانا می‌شود.
     */
    fun exportTextToDocx(
        text: String,
        fontFamily: String?,
        sizePt: Float,
        textColor: Int,
        outFile: File
    ) {
        FileOutputStream(outFile).use { fos ->
            DocxWriter.writeText(fos, text, fontFamily, sizePt, readableOnWhite(textColor), true, "")
        }
    }

    /**
     * نام خانوادهٔ فونتِ فایل (برای نوشتن در DOCX). فقط «نام» خوانده می‌شود؛ بایت‌های فونت جایی ذخیره یا
     * بیرون داده نمی‌شوند.
     */
    fun fontFamilyOf(context: Context, fontFile: String?): String? {
        if (fontFile.isNullOrBlank()) return null
        return try {
            FontNameReader.readFamilyName(FontManager.readFontBytes(context, fontFile))
                ?.takeIf { it.isNotBlank() }
                ?: FontManager.displayName(fontFile)
        } catch (_: Throwable) {
            FontManager.displayName(fontFile)
        }
    }

    /** خروجی گرفتن متن به یک فایل تصویر PNG با اندازه‌ی متناسب با محتوا */
    fun exportTextToImage(
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        outFile: File,
        background: ExportBg = ExportBg.WHITE,
        context: Context? = null
    ) {
        val paint = buildTextPaint(typeface, textSizePx).apply {
            color = ExportBackgrounds.inkFor(background, textColor)
        }
        val width = PAGE_WIDTH
        val ins = ExportBackgrounds.insets(background, width)
        val contentWidth = width - ins.side * 2
        val layout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, contentWidth)
        var height = layout.height + ins.top + ins.bottom
        // پس‌زمینه‌های تزئینی برای متن کوتاه هم باید قاب و نوارشان کامل دیده شود
        if (background != ExportBg.WHITE) height = max(height, (width * 0.62f).toInt())

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        ExportBackgrounds.draw(context, canvas, width, height, background)
        canvas.save()
        // متن کوتاه در میانهٔ قاب می‌نشیند
        val free = height - ins.top - ins.bottom - layout.height
        canvas.translate(ins.side.toFloat(), ins.top + (if (background != ExportBg.WHITE && free > 0) free / 2f else 0f))
        layout.draw(canvas)
        canvas.restore()
        ExportSignature.draw(context, canvas, width, height)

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
        ExportSignature.drawOnBitmap(null, bitmap)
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

    /**
     * استیکر ۵۱۲×۵۱۲ با پس‌زمینهٔ تاریخی ([bg])؛ گوشه‌ها گرد و بیرونشان شفاف است.
     * متن با رنگ مرکب مناسب همان پس‌زمینه، داخل حاشیهٔ امنِ آن و در وسط قرار می‌گیرد.
     */
    fun renderStickerOnBackground(
        context: Context?,
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        bg: ExportBg
    ): Bitmap {
        val side = StickerUtils.SIDE
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // پس‌زمینه با گوشه‌های گرد
        val radius = side * 0.07f
        canvas.save()
        val clip = android.graphics.Path().apply {
            addRoundRect(android.graphics.RectF(0f, 0f, side.toFloat(), side.toFloat()), radius, radius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clip)
        ExportBackgrounds.draw(context, canvas, side, side, bg)
        canvas.restore()

        // متن
        val ink = ExportBackgrounds.inkFor(bg, textColor)
        val ins = ExportBackgrounds.insets(bg, side)
        val availW = (side - ins.side * 2).coerceAtLeast(40).toFloat()
        val availH = (side - ins.top - ins.bottom).coerceAtLeast(40).toFloat()
        val textBmp = renderTransparentBitmap(text, typeface, textSizePx, ink)
        val scale = minOf(availW / textBmp.width, availH / textBmp.height, 2f)
        val w = (textBmp.width * scale).toInt().coerceAtLeast(1)
        val h = (textBmp.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(textBmp, w, h, true)
        val left = ins.side + (availW - w) / 2f
        val top = ins.top + (availH - h) / 2f
        canvas.drawBitmap(scaled, left, top, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        if (scaled !== textBmp) scaled.recycle()
        textBmp.recycle()
        ExportSignature.draw(context, canvas, side, side)
        return out
    }

    /**
     * تصویر نهایی متن (با پس‌زمینهٔ [bg] یا شفاف) و لایه‌های جداگانه‌اش (پس‌زمینه / متن) برای ذخیرهٔ ثابتِ
     * JPEG / WebP / PNG شفاف و PSD / AI. اندازه و چیدمان همان «ذخیره عکس» است. [recycle] همهٔ بیت‌مپ‌ها را آزاد می‌کند.
     */
    class TextLayers(val width: Int, val height: Int, val background: Bitmap?, val text: Bitmap, val merged: Bitmap) {
        fun recycle() {
            if (merged !== text) merged.recycle()
            text.recycle()
            background?.recycle()
        }
    }

    fun renderTextLayers(
        context: Context?,
        text: String,
        typeface: android.graphics.Typeface,
        textSizePx: Float,
        textColor: Int,
        bg: ExportBg?
    ): TextLayers {
        if (bg == null) {
            val t = renderTransparentBitmap(text, typeface, textSizePx, textColor)
            ExportSignature.drawOnBitmap(context, t)
            return TextLayers(t.width, t.height, null, t, t)
        }
        val paint = buildTextPaint(typeface, textSizePx).apply { color = ExportBackgrounds.inkFor(bg, textColor) }
        val ins = ExportBackgrounds.insets(bg, PAGE_WIDTH)
        val layout = buildStaticLayout(if (text.isEmpty()) " " else text, paint, PAGE_WIDTH - ins.side * 2)
        var height = layout.height + ins.top + ins.bottom
        if (bg != ExportBg.WHITE) height = max(height, (PAGE_WIDTH * 0.62f).toInt())
        val free = height - ins.top - ins.bottom - layout.height

        val back = Bitmap.createBitmap(PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        ExportBackgrounds.draw(context, Canvas(back), PAGE_WIDTH, height, bg)
        val front = Bitmap.createBitmap(PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        Canvas(front).apply {
            save()
            translate(ins.side.toFloat(), ins.top + (if (bg != ExportBg.WHITE && free > 0) free / 2f else 0f))
            layout.draw(this)
            restore()
            ExportSignature.draw(context, this, PAGE_WIDTH, height)
        }
        val merged = Bitmap.createBitmap(PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        Canvas(merged).apply {
            drawBitmap(back, 0f, 0f, null)
            drawBitmap(front, 0f, 0f, null)
        }
        return TextLayers(PAGE_WIDTH, height, back, front, merged)
    }
}
