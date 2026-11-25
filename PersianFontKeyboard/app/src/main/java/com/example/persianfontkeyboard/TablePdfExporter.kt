package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

/**
 * ساخت PDF از صفحهٔ جدول آموزشی یک دبیره، با همان ساختار صفحه:
 * عنوان، توضیح خط، سرستون‌ها، ردیف‌ها (با عنوان بخش‌ها)، توضیحات پایانی و در آخر جملهٔ برنامه.
 * کادر جست‌وجو در PDF نمی‌آید. ستون‌های «نشانه/کاراکتر» با فونت پایهٔ برنامه و بقیه با فونت گوشی کشیده می‌شوند.
 */
object TablePdfExporter {

    /** یا عنوان بخش ([section]) یا یک ردیف داده ([cells]). */
    class Row(val section: String?, val cells: List<String>?)

    class Spec(
        val title: String,
        val intro: CharSequence,
        /** سرستون‌ها از چپ به راست. */
        val headers: List<String>,
        val weights: List<Float>,
        /** شمارهٔ ستون‌هایی که با فونت پایهٔ برنامه کشیده می‌شوند. */
        val glyphColumns: Set<Int>,
        /** شمارهٔ ستون‌هایی که چپ‌به‌راست (لاتین) نوشته می‌شوند. */
        val ltrColumns: Set<Int>,
        val rows: List<Row>,
        val notes: List<CharSequence>,
        val footer: String
    )

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 32
    private const val CELL_PAD = 4

    private class Writer(val doc: PdfDocument) {
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var pageNo = 0
        var y = MARGIN.toFloat()
        val bottom = (PAGE_H - MARGIN).toFloat()
        var onNewPage: (() -> Unit)? = null

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            page = p
            canvas = p.canvas
            canvas?.drawColor(Color.WHITE)
            y = MARGIN.toFloat()
        }

        fun finish() {
            page?.let { doc.finishPage(it) }
            page = null
        }
    }

    private fun layoutOf(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        align: Layout.Alignment,
        ltr: Boolean
    ): StaticLayout {
        val t: CharSequence = if (text.isEmpty()) " " else text
        return StaticLayout.Builder.obtain(t, 0, t.length, paint, width.coerceAtLeast(1))
            .setAlignment(align)
            .setTextDirection(if (ltr) TextDirectionHeuristics.LTR else TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
    }

    /**
     * اندازهٔ فونت خانه را خودکار کم می‌کند تا نوشته کامل در خانه جا شود (واژه وسط نشکند و خانه از چند خط بیشتر نشود).
     * اگر نیازی به کم‌کردن نباشد خودِ [base] برمی‌گردد. اندازهٔ دلخواه همان اندازهٔ [base] است.
     */
    private fun fitPaint(base: TextPaint, text: CharSequence, availW: Int, glyph: Boolean): TextPaint {
        val max = base.textSize
        val min = if (glyph) max * 0.5f else (max * 0.62f).coerceAtLeast(5.5f)
        val probe = TextPaint(base)
        val size = TableFit.fitSize(
            text.toString(), availW * 0.97f, max, min, if (glyph) 2 else 4
        ) { t, sz ->
            probe.textSize = sz
            probe.measureText(t)
        }
        if (size >= max) return base
        return TextPaint(base).apply { textSize = size }
    }

    private fun textPaint(face: Typeface, sizePt: Float): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = sizePt
            color = Color.BLACK
        }

    /** پاراگراف بلند را در صورت نیاز بین چند صفحه خط‌به‌خط پخش می‌کند. */
    private fun drawParagraph(w: Writer, layout: StaticLayout) {
        val cw = (PAGE_W - 2 * MARGIN).toFloat()
        var line = 0
        while (line < layout.lineCount) {
            val canvas = w.canvas ?: return
            val avail = w.bottom - w.y
            val startTop = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - startTop <= avail) end++
            if (end == line) {
                if (w.y <= MARGIN.toFloat() + 0.5f) {
                    end = line + 1
                } else {
                    w.newPage()
                    w.onNewPage?.invoke()
                    continue
                }
            }
            val h = (layout.getLineBottom(end - 1) - startTop).toFloat()
            canvas.save()
            canvas.clipRect(MARGIN.toFloat(), w.y, MARGIN + cw, w.y + h)
            canvas.translate(MARGIN.toFloat(), w.y - startTop)
            layout.draw(canvas)
            canvas.restore()
            w.y += h
            line = end
            if (line < layout.lineCount) {
                w.newPage()
                w.onNewPage?.invoke()
            }
        }
    }

    fun export(
        spec: Spec,
        glyphFace: Typeface,
        outFile: File,
        styler: (CharSequence) -> CharSequence = { it }
    ) {
        val doc = PdfDocument()
        val w = Writer(doc)
        val cw = PAGE_W - 2 * MARGIN

        val normal = textPaint(Typeface.DEFAULT, 9f)
        val bold = textPaint(Typeface.DEFAULT_BOLD, 9f)
        val small = textPaint(Typeface.DEFAULT, 7.5f)
        val glyph = textPaint(glyphFace, 20f)
        val titlePaint = textPaint(Typeface.DEFAULT_BOLD, 16f)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
            color = Color.rgb(120, 120, 120)
        }
        val headFill = Paint().apply { color = Color.rgb(217, 217, 217) }
        val sectionFill = Paint().apply { color = Color.rgb(238, 238, 238) }

        val totalWeight = spec.weights.sum().let { if (it <= 0f) 1f else it }
        val colW = spec.weights.map { (cw * it / totalWeight) }
        val colX = ArrayList<Float>()
        var acc = MARGIN.toFloat()
        for (cwid in colW) {
            colX.add(acc)
            acc += cwid
        }

        fun drawRow(cells: List<String>, header: Boolean) {
            val layouts = cells.mapIndexed { idx, txt ->
                val isGlyph = !header && idx in spec.glyphColumns
                val paint = when {
                    isGlyph -> glyph
                    header -> bold
                    else -> normal
                }
                val shown: CharSequence = if (isGlyph) txt else styler(txt)
                val availW = (colW[idx] - 2 * CELL_PAD).toInt()
                // اندازهٔ فونت هر خانه خودکار تنظیم می‌شود تا نوشته کامل در خانه جا شود
                layoutOf(
                    shown, fitPaint(paint, shown, availW, isGlyph), availW,
                    Layout.Alignment.ALIGN_CENTER,
                    ltr = isGlyph || (!header && idx in spec.ltrColumns)
                )
            }
            val rowH = (layouts.maxOf { it.height } + 2 * CELL_PAD).toFloat()
            if (w.y + rowH > w.bottom) {
                w.newPage()
                w.onNewPage?.invoke()
            }
            val canvas = w.canvas ?: return
            for (idx in cells.indices) {
                val x = colX[idx]
                if (header) canvas.drawRect(x, w.y, x + colW[idx], w.y + rowH, headFill)
                canvas.drawRect(x, w.y, x + colW[idx], w.y + rowH, line)
                val lay = layouts[idx]
                canvas.save()
                canvas.translate(x + CELL_PAD, w.y + (rowH - lay.height) / 2f)
                lay.draw(canvas)
                canvas.restore()
            }
            w.y += rowH
        }

        fun drawHeader() = drawRow(spec.headers, header = true)

        fun drawSection(text: String) {
            val lay = layoutOf(styler(text), bold, cw - 2 * CELL_PAD, Layout.Alignment.ALIGN_NORMAL, ltr = false)
            val h = (lay.height + 2 * CELL_PAD).toFloat()
            if (w.y + h > w.bottom) {
                w.newPage()
                w.onNewPage?.invoke()
            }
            val canvas = w.canvas ?: return
            canvas.drawRect(MARGIN.toFloat(), w.y, (MARGIN + cw).toFloat(), w.y + h, sectionFill)
            canvas.drawRect(MARGIN.toFloat(), w.y, (MARGIN + cw).toFloat(), w.y + h, line)
            canvas.save()
            canvas.translate((MARGIN + CELL_PAD).toFloat(), w.y + CELL_PAD)
            lay.draw(canvas)
            canvas.restore()
            w.y += h
        }

        // ---- صفحهٔ اول: عنوان و توضیح خط
        w.newPage()
        drawParagraph(w, layoutOf(styler(spec.title), titlePaint, cw, Layout.Alignment.ALIGN_CENTER, ltr = false))
        w.y += 8f
        drawParagraph(w, layoutOf(styler(spec.intro), normal, cw, Layout.Alignment.ALIGN_NORMAL, ltr = false))
        w.y += 10f

        // ---- جدول (سرستون در هر صفحه تکرار می‌شود)
        w.onNewPage = { drawHeader() }
        if (w.y + 60f > w.bottom) w.newPage()
        drawHeader()
        for (row in spec.rows) {
            if (row.section != null) {
                drawSection(row.section)
            } else if (row.cells != null) {
                drawRow(row.cells, header = false)
            }
        }
        w.onNewPage = null
        w.y += 12f

        // ---- توضیحات پایانی
        for (note in spec.notes) {
            drawParagraph(w, layoutOf(styler(note), normal, cw, Layout.Alignment.ALIGN_NORMAL, ltr = false))
            w.y += 8f
        }

        // ---- جملهٔ پایانی هر PDF
        val footLay = layoutOf(spec.footer, small, cw, Layout.Alignment.ALIGN_CENTER, ltr = false)
        w.y += 6f
        if (w.y + footLay.height > w.bottom) w.newPage()
        drawParagraph(w, footLay)

        w.finish()
        FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
        doc.close()
    }
}
