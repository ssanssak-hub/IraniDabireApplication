package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.*
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.ImageTextEditorActivity
import java.io.File

/** خروجی پاسخ چت: PDF یا عکس‌نوشته. */
object AnswerExport {
    private fun layout(text: CharSequence, size: Float, width: Int, color: Int) =
        StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color }, width).build()

    private fun uri(act: Activity, file: File) = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", file)

    fun pdf(act: Activity, text: String) {
        val all = layout(text, 14f, 515, Color.BLACK)
        val doc = PdfDocument()
        var line = 0
        var page = 1
        while (line < all.lineCount) {
            val top = all.getLineTop(line)
            var end = line + 1
            while (end < all.lineCount && all.getLineBottom(end) - top <= 762) end++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, page++).create())
            p.canvas.translate(40f, 40f)
            p.canvas.clipRect(0, 0, 515, all.getLineBottom(end - 1) - top)
            p.canvas.translate(0f, -top.toFloat())
            all.draw(p.canvas)
            doc.finishPage(p)
            line = end
        }
        val file = File(act.cacheDir, "answer.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri(act, file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    /** کارت متنی می‌سازد و در ویرایشگر «نوشتن روی تصویر» باز می‌کند. */
    fun card(act: Activity, text: String) {
        val body = layout(text.take(600), 48f, 920, Color.WHITE)
        val h = maxOf(1080, body.height + 160)
        val bitmap = Bitmap.createBitmap(1080, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(30, 42, 70))
        canvas.translate(80f, (h - body.height) / 2f)
        body.draw(canvas)
        val file = File(act.cacheDir, "card.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        act.startActivity(Intent(act, ImageTextEditorActivity::class.java)
            .putExtra(ImageTextEditorActivity.EXTRA_IMAGE_URI, uri(act, file).toString())
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
