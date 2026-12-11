package com.example.persianfontkeyboard.mediatext

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

/**
 * ساخت PDF از متن استخراج‌شده (با یا بدون زمان؛ متن اصلی، ترجمه یا هر دو).
 * راست‌به‌چپ و چپ‌به‌راست برای هر بند جدا تشخیص داده می‌شود و بندهای بلند در پایان صفحه به صفحهٔ بعد می‌روند.
 */
object TranscriptPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 40

    private class Pager(val doc: PdfDocument) {
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var no = 0
        var y = MARGIN.toFloat()
        val bottom = (PAGE_H - MARGIN - 14).toFloat()
        val footer = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 9f }

        fun newPage() {
            close()
            no++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, no).create())
            page = p
            canvas = p.canvas.also { it.drawColor(Color.WHITE) }
            y = MARGIN.toFloat()
        }

        fun close() {
            val p = page ?: return
            canvas?.drawText(no.toString(), PAGE_W / 2f - 4f, PAGE_H - MARGIN / 2f, footer)
            doc.finishPage(p)
            page = null
        }
    }

    private fun paint(tf: Typeface, sizePt: Float, color: Int, bold: Boolean = false) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
        textSize = sizePt
        this.color = color
    }

    private fun layout(text: String, p: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setLineSpacing(2f, 1f)
            .setIncludePad(false)
            .build()

    /** یک بند را می‌کشد و در صورت نیاز آن را بین صفحه‌ها می‌شکند. */
    private fun draw(pg: Pager, l: StaticLayout, gapAfter: Float) {
        var line = 0
        while (line < l.lineCount) {
            if (pg.page == null) pg.newPage()
            val top = l.getLineTop(line)
            val avail = pg.bottom - pg.y
            var last = line
            while (last < l.lineCount && l.getLineBottom(last) - top <= avail) last++
            if (last == line) {
                if (pg.y > MARGIN.toFloat() + 1f) { pg.newPage(); continue }
                last = line + 1 // حتی در صفحهٔ خالی جا نمی‌شود؛ یک خط را اجباری می‌گذاریم
            }
            val c = pg.canvas!!
            val bottomY = l.getLineBottom(last - 1)
            c.save()
            c.translate(MARGIN.toFloat(), pg.y - top)
            c.clipRect(0f, top.toFloat(), l.width.toFloat(), bottomY.toFloat())
            l.draw(c)
            c.restore()
            pg.y += (bottomY - top)
            line = last
            if (line < l.lineCount) pg.newPage()
        }
        pg.y += gapAfter
    }

    fun write(title: String, lines: List<TLine>, mode: TextMode, withTimes: Boolean, tf: Typeface, out: File) {
        val doc = PdfDocument()
        try {
            val pg = Pager(doc)
            val width = PAGE_W - 2 * MARGIN
            val titleP = paint(tf, 16f, Color.BLACK, bold = true)
            val timeP = paint(Typeface.MONOSPACE, 8.5f, Color.rgb(90, 90, 90))
            val mainP = paint(tf, 12f, Color.BLACK)
            val subP = paint(tf, 10.5f, Color.rgb(85, 85, 85))

            pg.newPage()
            draw(pg, layout(title.ifBlank { "Transcript" }, titleP, width), 14f)

            for (l in lines) {
                val tr = l.translated?.trim().orEmpty()
                val orig = l.original.trim()
                if (orig.isEmpty() && tr.isEmpty()) continue
                if (withTimes) {
                    draw(pg, layout("${TranscriptFormats.clock(l.start)} → ${TranscriptFormats.clock(l.end)}", timeP, width), 1f)
                }
                when (mode) {
                    TextMode.ORIGINAL -> draw(pg, layout(orig, mainP, width), 7f)
                    TextMode.TRANSLATED -> draw(pg, layout(if (tr.isEmpty()) orig else tr, mainP, width), 7f)
                    TextMode.BOTH -> {
                        if (tr.isEmpty() || tr == orig) {
                            draw(pg, layout(orig, mainP, width), 7f)
                        } else {
                            draw(pg, layout(tr, mainP, width), 1f)
                            draw(pg, layout(orig, subP, width), 8f)
                        }
                    }
                }
            }
            pg.close()
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }
}
