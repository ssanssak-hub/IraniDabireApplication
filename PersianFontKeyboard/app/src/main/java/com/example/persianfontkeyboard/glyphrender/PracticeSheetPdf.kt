package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AppLang
import java.io.File


/**
 * برگهٔ تمرین PDF: برای هر حرف یک ردیف با شکل رندرشدهٔ حرف و چند خانهٔ تمرین با راهنمای کم‌رنگ‌شونده
 * (از پررنگ تا خالی) و خط‌کش‌های سه‌گانه. شکل‌ها برداری‌اند و چاپ تیز می‌دهند.
 */
object PracticeSheetPdf {
    private const val PW = 595
    private const val PH = 842
    private const val MARGIN = 36f
    private const val ROW_H = 68f
    private const val LABEL_W = 70f
    private const val CELLS = 7
    private val ALPHAS = intArrayOf(120, 90, 66, 46, 30, 18, 0)

    /** تعداد ردیف در هر صفحه. */
    fun rowsPerPage(): Int = ((PH - 2 * MARGIN - 40f) / ROW_H).toInt()

    fun build(ctx: Context, script: RenderScript, letters: List<String>, title: String): File? {
        val list = letters.map { GlyphClusters.clean(it) }.filter { it.isNotEmpty() }.distinct()
        if (list.isEmpty()) return null
        val doc = PdfDocument()
        try {
            val per = rowsPerPage()
            val pages = (list.size + per - 1) / per
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 13f }
            val rule = Paint().apply { color = 0xFFBDBDBD.toInt(); strokeWidth = 0.6f; style = Paint.Style.STROKE }
            val frame = Paint().apply { color = 0xFF9E9E9E.toInt(); strokeWidth = 0.8f; style = Paint.Style.STROKE }
            for (pg in 0 until pages) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PW, PH, pg + 1).create())
                val c = page.canvas
                c.drawText(title, MARGIN, MARGIN + 6f, text)
                text.textSize = 9f
                c.drawText("${pg + 1} / $pages", PW - MARGIN - 30f, PH - 18f, text)
                text.textSize = 13f
                var y = MARGIN + 28f
                for (i in pg * per until minOf(list.size, (pg + 1) * per)) {
                    val letter = list[i]
                    val rw = GlyphRenderEngine.render(ctx, letter, script)
                    // خانهٔ برچسب: خود حرف و معادل لاتین
                    c.drawRect(MARGIN, y, MARGIN + LABEL_W - 6f, y + ROW_H - 6f, frame)
                    if (rw != null) GlyphRenderEngine.drawWord(c, rw, RectF(MARGIN + 6f, y + 6f, MARGIN + LABEL_W - 12f, y + ROW_H - 22f), Color.BLACK, 40f)
                    val lat = GlyphRenderUi.latinOf(letter, script)
                    if (lat.isNotBlank() && lat != letter) {
                        text.textSize = 9f
                        c.drawText(lat, MARGIN + 8f, y + ROW_H - 10f, text)
                        text.textSize = 13f
                    }
                    val cw = (PW - 2 * MARGIN - LABEL_W) / CELLS
                    for (k in 0 until CELLS) {
                        val x0 = MARGIN + LABEL_W + k * cw
                        val box = RectF(x0, y, x0 + cw - 4f, y + ROW_H - 6f)
                        c.drawRect(box, frame)
                        for (f in floatArrayOf(0.22f, 0.5f, 0.78f)) c.drawLine(box.left, box.top + box.height() * f, box.right, box.top + box.height() * f, rule)
                        if (rw != null && ALPHAS[k] > 0) {
                            GlyphRenderEngine.drawWord(c, rw, RectF(box.left + 5f, box.top + 5f, box.right - 5f, box.bottom - 5f), Color.argb(ALPHAS[k], 0, 0, 0), 60f)
                        }
                    }
                    y += ROW_H
                }
                doc.finishPage(page)
            }
            val dir = File(ctx.cacheDir, "glyph_export").apply { mkdirs() }
            val f = File(dir, "practice_sheet_${System.currentTimeMillis()}.pdf")
            f.outputStream().use { doc.writeTo(it) }
            return f
        } catch (_: Throwable) {
            return null
        } finally {
            doc.close()
        }
    }

    /** ساخت و اشتراک‌گذاری (ذخیره از منوی اشتراک سیستم). */
    fun buildAndShare(ctx: Context, script: RenderScript, letters: List<String>) {
        val f = build(ctx, script, letters, AppLang.t("برگهٔ تمرین — ", "Practice sheet — ") + script.title)
        if (f == null) {
            Toast.makeText(ctx, AppLang.t("برگهٔ تمرین ساخته نشد.", "The practice sheet couldn't be created."), Toast.LENGTH_LONG).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val ch = Intent.createChooser(send, AppLang.t("ذخیره یا چاپ برگهٔ تمرین", "Save or print the practice sheet"))
            if (ctx !is android.app.Activity) ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(ch)
        } catch (_: Throwable) {
            Toast.makeText(ctx, AppLang.t("اشتراک‌گذاری انجام نشد.", "Sharing wasn't possible."), Toast.LENGTH_LONG).show()
        }
    }

}
