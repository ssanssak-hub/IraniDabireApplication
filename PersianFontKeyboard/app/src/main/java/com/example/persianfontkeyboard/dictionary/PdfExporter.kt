package com.example.persianfontkeyboard.dictionary

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max
import com.example.persianfontkeyboard.AppLang

data class PdfOptions(
    val title: String,
    val subtitle: String,
    val pageSize: String = "A4",
    val landscape: Boolean = false,
    val fontScale: Int = 1,
    val fields: Set<String>,
    val layout: String = LAYOUT_TABLE,
    val toc: Boolean = true,
    val pageNumbers: Boolean = true,
    val watermark: String = "",
    /** اگر خالی نباشد، QR این لینک روی صفحهٔ اول چاپ می‌شود تا با اسکن آن نسخهٔ زندهٔ دیکشنری گرفته شود. */
    val qrLink: String = "",
    /**
     * true = واژه‌ها به همان ترتیبی که داده شده‌اند چاپ شوند (بدون مرتب‌سازی الفبایی و بدون عنوان‌های حرفی).
     * برای خروجی مبدل خط لازم است؛ وگرنه جملهٔ تبدیل‌شده مثل فرهنگ لغت جابه‌جا و حرف‌به‌حرف دسته‌بندی می‌شد.
     */
    val keepOrder: Boolean = false
) {
    companion object {
        const val LAYOUT_TABLE = "table"
        const val LAYOUT_CARD = "card"
        const val LAYOUT_COMPACT = "compact"
        val FIELD_ORDER = listOf("term", "iranianWriting", "phonetic", "farsi", "english", "partOfSpeech", "notes", "examples", "custom")
        fun fieldTitle(k: String): String = when (k) {
            "term" -> AppLang.t("واژه", "Word")
            "iranianWriting" -> AppLang.t("دبیرهٔ ایرانی", "Iranian script")
            "phonetic" -> AppLang.t("آوانگاری", "Transcription")
            "farsi" -> AppLang.t("ترجمهٔ فارسی", "Persian translation")
            "english" -> AppLang.t("ترجمهٔ انگلیسی", "English translation")
            "partOfSpeech" -> AppLang.t("نوع واژه", "Word type")
            "notes" -> AppLang.t("یادداشت", "Note")
            "examples" -> AppLang.t("مثال‌ها", "Examples")
            "custom" -> AppLang.t("فیلدهای سفارشی", "Custom fields")
            else -> k
        }
    }
}

/**
 * ساخت PDF با PdfDocument خود اندروید: شکل‌دهی درست فارسی/RTL با StaticLayout،
 * و فونت‌ها خودکار در فایل جاسازی (embed) می‌شوند. صفحه‌بندی دو مرحله‌ای است تا فهرست مطالب دقیق باشد.
 */
class PdfExporter(
    private val opts: PdfOptions,
    private val glyph: Typeface,
    private val body: Typeface,
    /** فونت نگارش دبیرهٔ ایرانی (همیشه فونت پیش‌فرض برنامه). */
    private val iranian: Typeface = glyph
) {
    private val pw: Int
    private val ph: Int
    private val margin = 36
    private val bottom = if (opts.pageNumbers) 44 else 36
    private val base: Float = floatArrayOf(9f, 11f, 13f)[opts.fontScale.coerceIn(0, 2)]
    private val contentW: Int

    init {
        val (w, h) = when (opts.pageSize) {
            "A5" -> 420 to 595
            "Letter" -> 612 to 792
            else -> 595 to 842
        }
        pw = if (opts.landscape) h else w
        ph = if (opts.landscape) w else h
        contentW = pw - 2 * margin
    }

    private val rtl: TextDirectionHeuristic = TextDirectionHeuristics.RTL
    private val firstStrong: TextDirectionHeuristic = TextDirectionHeuristics.FIRSTSTRONG_RTL

    private fun paint(tf: Typeface, size: Float, bold: Boolean = false, color: Int = Color.BLACK) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
            textSize = size
            this.color = color
        }

    private fun layoutOf(
        text: String,
        p: TextPaint,
        width: Int,
        align: Layout.Alignment,
        dir: TextDirectionHeuristic = firstStrong,
        maxLines: Int = Int.MAX_VALUE
    ): StaticLayout {
        val t = if (text.length > 1500) text.take(1500) + "…" else text
        return StaticLayout.Builder.obtain(t, 0, t.length, p, width.coerceAtLeast(12))
            .setAlignment(align)
            .setTextDirection(dir)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.15f)
            .setMaxLines(maxLines.coerceAtLeast(1))
            .setEllipsize(if (maxLines == Int.MAX_VALUE) null else TextUtils.TruncateAt.END)
            .build()
    }

    /** بیشترین ارتفاعی که یک ردیف می‌تواند داشته باشد؛ بلندتر از آن بریده می‌شود تا هرگز از صفحه بیرون نزند. */
    private fun maxRowHeight(): Float = ph - bottom - margin - 48f

    /** اگر [l] از [limit] بلندتر است، با «…» در پایان به‌اندازهٔ جا کوتاه‌شده را با [rebuild] می‌سازد. */
    private fun clamp(l: StaticLayout, limit: Float, rebuild: (Int) -> StaticLayout): StaticLayout {
        if (l.height <= limit) return l
        val lh = l.height.toFloat() / l.lineCount.coerceAtLeast(1)
        return rebuild(((limit / lh).toInt()).coerceAtLeast(1))
    }

    private fun faDigits(n: Int): String =
        n.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

    private fun groupKey(w: WordEntity): String {
        if (opts.keepOrder) return ""
        val src = w.phonetic.ifBlank { w.farsi }
        val n = TextNormalizer.normalize(src)
        val c = n.firstOrNull { it.isLetter() } ?: return "#"
        return c.uppercaseChar().toString()
    }

    private fun sortKey(w: WordEntity): String =
        TextNormalizer.normalize(w.phonetic.ifBlank { w.farsi })

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.6f
        color = Color.rgb(150, 150, 150)
    }
    private val fillPaint = Paint().apply { color = Color.rgb(235, 235, 235) }

    private inner class Pager(val doc: PdfDocument?, startNo: Int) {
        var pageNo = startNo - 1
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun newPage() {
            finish()
            pageNo++
            if (doc != null) {
                val p = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
                page = p
                canvas = p.canvas
                decorate(p.canvas, pageNo)
            }
            y = margin.toFloat()
        }

        fun finish() {
            page?.let { doc?.finishPage(it) }
            page = null
            canvas = null
        }

        fun ensure(h: Float) {
            if (y + h > ph - bottom) newPage()
        }
    }

    private fun decorate(c: Canvas, no: Int) {
        if (opts.watermark.isNotBlank()) {
            val p = paint(body, 54f, true, Color.argb(40, 0, 0, 0)).apply { textAlign = Paint.Align.CENTER }
            c.save()
            c.rotate(-35f, pw / 2f, ph / 2f)
            c.drawText(opts.watermark, pw / 2f, ph / 2f, p)
            c.restore()
        }
        if (opts.pageNumbers) {
            val p = paint(body, 9f, color = Color.DKGRAY).apply { textAlign = Paint.Align.CENTER }
            c.drawText(faDigits(no), pw / 2f, ph - 20f, p)
        }
    }

    private fun draw(pg: Pager, l: StaticLayout, x: Float, y: Float) {
        val c = pg.canvas ?: return
        c.save()
        c.translate(x, y)
        l.draw(c)
        c.restore()
    }

    // ------------------------------------------------------------------ ستون‌ها

    private class Col(val key: String, val weight: Float)

    private fun tableCols(): List<Col> {
        val f = opts.fields
        val list = ArrayList<Col>()
        if (opts.layout == PdfOptions.LAYOUT_COMPACT) {
            if ("term" in f) list.add(Col("term", 1f))
            if ("iranianWriting" in f) list.add(Col("iranian", 1f))
            list.add(Col("text", 3f))
            return list
        }
        if ("term" in f) list.add(Col("term", 1.2f))
        if ("iranianWriting" in f) list.add(Col("iranian", 1.2f))
        if ("phonetic" in f) list.add(Col("phonetic", 1f))
        if ("farsi" in f) list.add(Col("farsi", 1.6f))
        if ("english" in f) list.add(Col("english", 1.2f))
        if (f.any { it == "partOfSpeech" || it == "notes" || it == "examples" || it == "custom" }) list.add(Col("details", 1.6f))
        if (list.isEmpty()) list.add(Col("term", 1f))
        return list
    }

    private fun details(w: WordEntity): String {
        val f = opts.fields
        val parts = ArrayList<String>()
        if ("partOfSpeech" in f && w.partOfSpeech.isNotBlank()) parts.add(w.partOfSpeech)
        if ("notes" in f && w.notes.isNotBlank()) parts.add(w.notes)
        if ("examples" in f) w.examples.forEach { parts.add("• $it") }
        if ("custom" in f) w.customValues().forEach { (k, v) -> parts.add("$k: $v") }
        return parts.joinToString("\n")
    }

    private fun cellText(w: WordEntity, key: String): String = when (key) {
        "term" -> w.term
        "iranian" -> w.iranianWriting
        "phonetic" -> w.phonetic
        "farsi" -> w.farsi
        "english" -> w.english
        "details" -> details(w)
        else -> {
            val f = opts.fields
            listOfNotNull(
                w.phonetic.takeIf { "phonetic" in f && it.isNotBlank() },
                w.farsi.takeIf { "farsi" in f && it.isNotBlank() },
                w.english.takeIf { "english" in f && it.isNotBlank() },
                details(w).replace("\n", " ").takeIf { it.isNotBlank() }
            ).joinToString(" — ")
        }
    }

    // ------------------------------------------------------------------ بدنه

    private fun render(pg: Pager, words: List<WordEntity>, groups: MutableMap<String, Int>?) {
        pg.newPage()
        val cols = tableCols()
        val total = cols.sumOf { it.weight.toDouble() }.toFloat()
        val colW = cols.map { (contentW * it.weight / total).toInt() }
        val pad = 4
        val bodyPaint = paint(body, base)
        val headPaint = paint(body, base, bold = true)
        val groupPaint = paint(body, base * 1.1f, bold = true, color = Color.rgb(90, 90, 90))
        val isTable = opts.layout != PdfOptions.LAYOUT_CARD

        fun headerRow() {
            if (opts.layout != PdfOptions.LAYOUT_TABLE) return
            val ls = cols.mapIndexed { i, c ->
                layoutOf(
                    when (c.key) {
                        "details" -> AppLang.t("جزئیات", "Details")
                        "iranian" -> PdfOptions.fieldTitle("iranianWriting")
                        else -> PdfOptions.fieldTitle(c.key)
                    }, headPaint, colW[i] - 2 * pad, Layout.Alignment.ALIGN_CENTER, rtl)
            }
            val h = ls.maxOf { it.height } + 2f * pad
            pg.ensure(h)
            val canvas = pg.canvas
            var x = (pw - margin).toFloat()
            for (i in cols.indices) {
                x -= colW[i]
                canvas?.drawRect(RectF(x, pg.y, x + colW[i], pg.y + h), fillPaint)
                canvas?.drawRect(RectF(x, pg.y, x + colW[i], pg.y + h), borderPaint)
                draw(pg, ls[i], x + pad, pg.y + pad)
            }
            pg.y += h
        }

        if (isTable) headerRow()
        var lastGroup = ""
        for (w in words) {
            val g = groupKey(w)
            val gl = layoutOf("‹ $g ›", groupPaint, contentW, Layout.Alignment.ALIGN_CENTER, rtl)
            if (g.isNotEmpty() && g != lastGroup) {
                pg.ensure(gl.height + 60f)
                if (pg.y == margin.toFloat() && isTable && lastGroup.isNotEmpty()) headerRow()
                draw(pg, gl, margin.toFloat(), pg.y + 2)
                pg.y += gl.height + 6f
                groups?.putIfAbsent(g, pg.pageNo)
                lastGroup = g
            }
            if (isTable) {
                val rowLimit = maxRowHeight() - 2f * pad
                fun buildCell(i: Int, c: Col, maxLines: Int): StaticLayout = when (c.key) {
                    "term" -> layoutOf(
                        w.term, paint(glyph, base * 1.7f), colW[i] - 2 * pad, Layout.Alignment.ALIGN_CENTER,
                        if (WordFormat.isRtl(w)) rtl else TextDirectionHeuristics.LTR, maxLines
                    )
                    "iranian" -> layoutOf(
                        w.iranianWriting, paint(iranian, base * 1.5f), colW[i] - 2 * pad, Layout.Alignment.ALIGN_CENTER,
                        TextDirectionHeuristics.FIRSTSTRONG_LTR, maxLines
                    )
                    "phonetic", "english" -> layoutOf(cellText(w, c.key), bodyPaint, colW[i] - 2 * pad, Layout.Alignment.ALIGN_CENTER, firstStrong, maxLines)
                    else -> layoutOf(cellText(w, c.key), bodyPaint, colW[i] - 2 * pad, Layout.Alignment.ALIGN_NORMAL, firstStrong, maxLines)
                }
                val ls = cols.mapIndexed { i, c ->
                    clamp(buildCell(i, c, Int.MAX_VALUE), rowLimit) { n -> buildCell(i, c, n) }
                }
                val h = ls.maxOf { it.height } + 2f * pad
                if (pg.y + h > ph - bottom) {
                    pg.newPage()
                    headerRow()
                }
                val canvas = pg.canvas
                var x = (pw - margin).toFloat()
                for (i in cols.indices) {
                    x -= colW[i]
                    canvas?.drawRect(RectF(x, pg.y, x + colW[i], pg.y + h), borderPaint)
                    draw(pg, ls[i], x + pad, pg.y + pad)
                }
                pg.y += h
            } else {
                drawCard(pg, w, pad)
            }
        }
        pg.finish()
    }

    private fun drawCard(pg: Pager, w: WordEntity, pad: Int) {
        val inner = contentW - 4 * pad
        val termL = if ("term" in opts.fields)
            layoutOf(
                w.term, paint(glyph, base * 2.2f), inner, Layout.Alignment.ALIGN_NORMAL,
                if (WordFormat.isRtl(w)) rtl else TextDirectionHeuristics.LTR
            ) else null
        val iranL = if ("iranianWriting" in opts.fields && w.iranianWriting.isNotBlank())
            layoutOf(w.iranianWriting, paint(iranian, base * 1.6f), inner, Layout.Alignment.ALIGN_NORMAL, TextDirectionHeuristics.FIRSTSTRONG_LTR)
        else null
        val lines = ArrayList<String>()
        for (k in PdfOptions.FIELD_ORDER) {
            if (k == "term" || k == "iranianWriting" || k !in opts.fields) continue
            val v = if (k == "examples") w.examples.joinToString("  |  ")
            else if (k == "custom") w.customValues().entries.joinToString("  |  ") { "${it.key}: ${it.value}" }
            else when (k) {
                "phonetic" -> w.phonetic
                "farsi" -> w.farsi
                "english" -> w.english
                "partOfSpeech" -> w.partOfSpeech
                else -> w.notes
            }
            if (v.isNotBlank()) lines.add("${PdfOptions.fieldTitle(k)}: $v")
        }
        val infoText = lines.joinToString("\n")
        val usedH = (termL?.height ?: 0) + (iranL?.height ?: 0) + 16f * pad
        val infoL = if (lines.isEmpty()) null
        else clamp(
            layoutOf(infoText, paint(body, base), inner, Layout.Alignment.ALIGN_NORMAL, rtl),
            (maxRowHeight() - usedH).coerceAtLeast(base * 3)
        ) { n -> layoutOf(infoText, paint(body, base), inner, Layout.Alignment.ALIGN_NORMAL, rtl, n) }
        val h = (termL?.height ?: 0) + (iranL?.height ?: 0) + (infoL?.height ?: 0) + 3f * pad +
            (if (termL != null && infoL != null) 4f else 0f) + (if (iranL != null) 4f else 0f)
        pg.ensure(h + 6f)
        val c = pg.canvas
        val left = margin.toFloat()
        c?.drawRoundRect(RectF(left, pg.y, left + contentW, pg.y + h), 6f, 6f, borderPaint)
        var yy = pg.y + pad * 1.5f
        if (termL != null) {
            draw(pg, termL, left + 2 * pad, yy)
            yy += termL.height + 4f
        }
        if (iranL != null) {
            draw(pg, iranL, left + 2 * pad, yy)
            yy += iranL.height + 4f
        }
        if (infoL != null) draw(pg, infoL, left + 2 * pad, yy)
        pg.y += h + 6f
    }

    // ------------------------------------------------------------------ صفحهٔ عنوان + فهرست

    private fun drawTitlePage(doc: PdfDocument, total: Int, groups: Map<String, Int>) {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, 1).create())
        val c = page.canvas
        decorate(c, 1)
        var y = margin + 40f
        fun center(text: String, size: Float, bold: Boolean, color: Int = Color.BLACK) {
            val l = layoutOf(text, paint(body, size, bold, color), contentW, Layout.Alignment.ALIGN_CENTER, firstStrong)
            c.save(); c.translate(margin.toFloat(), y); l.draw(c); c.restore()
            y += l.height + 8f
        }
        center(opts.title, base * 2.6f, true)
        if (opts.subtitle.isNotBlank()) center(opts.subtitle, base * 1.2f, false, Color.DKGRAY)
        center(AppLang.t("${faDigits(total)} واژه", "${faDigits(total)} words"), base * 1.1f, false, Color.DKGRAY)

        // QR لینک دیکشنری، پایین صفحهٔ اول؛ فهرست مطالب بالاتر از آن می‌ماند
        var reserved = 0f
        if (opts.qrLink.isNotBlank()) {
            try {
                val side = minOf(150f, contentW / 3f)
                val bmp = DictionaryLink.qrBitmap(opts.qrLink, 480)
                val capL = layoutOf(
                    AppLang.t("برای گرفتن نسخهٔ زندهٔ این دیکشنری، QR را در برنامهٔ «دبیره ایرانی» اسکن کنید", "To get the live version of this dictionary, scan the QR in the “Iranian Script” app"),
                    paint(body, base * 0.9f, false, Color.DKGRAY), contentW, Layout.Alignment.ALIGN_CENTER, rtl
                )
                val top = ph - bottom - side - capL.height - 14f
                val left = (pw - side) / 2f
                val qp = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
                c.drawBitmap(bmp, null, RectF(left, top, left + side, top + side), qp)
                c.save(); c.translate(margin.toFloat(), top + side + 6f); capL.draw(c); c.restore()
                reserved = side + capL.height + 24f
                bmp.recycle()
            } catch (e: Exception) {
                reserved = 0f
            }
        }
        if (opts.toc && groups.isNotEmpty()) {
            y += 18f
            center(AppLang.t("فهرست مطالب", "Table of contents"), base * 1.5f, true)
            val tp = paint(body, base * 1.1f)
            val numP = paint(body, base * 1.1f).apply { textAlign = Paint.Align.LEFT }
            for ((g, p) in groups) {
                if (y + base * 2 > ph - bottom - reserved) break
                val l = layoutOf(g, tp, contentW / 2, Layout.Alignment.ALIGN_NORMAL, rtl)
                c.save(); c.translate(pw - margin - contentW / 2f, y); l.draw(c); c.restore()
                c.drawText(faDigits(p), margin + contentW / 2f - 40f, y + base * 1.1f, numP)
                y += l.height + 4f
            }
        }
        doc.finishPage(page)
    }

    /** PDF را روی out می‌نویسد و تعداد صفحه‌ها را برمی‌گرداند. */
    fun export(words: List<WordEntity>, out: OutputStream): Int {
        val sorted = if (opts.keepOrder) words else words.sortedWith(compareBy<WordEntity>({ groupKey(it) }, { sortKey(it) }))
        val groups = LinkedHashMap<String, Int>()
        render(Pager(null, 2), sorted, groups)         // مرحلهٔ ۱: فقط شماره‌ی صفحه‌ها
        val doc = PdfDocument()
        try {
            drawTitlePage(doc, sorted.size, groups)
            val pager = Pager(doc, 2)
            render(pager, sorted, null)
            doc.writeTo(out)
            return pager.pageNo
        } finally {
            doc.close()
        }
    }
}

object PdfSaver {
    /** فایل را در Documents/فرهنگ‌واژگان ذخیره می‌کند و مسیر قابل‌خواندن را برمی‌گرداند. */
    fun saveToDocuments(ctx: Context, src: File, name: String): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/فرهنگ‌واژگان")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: throw IOException(AppLang.t("ساخت فایل در Documents ممکن نشد.", "Creating the file in Documents wasn't possible."))
            ctx.contentResolver.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
                ?: throw IOException(AppLang.t("نوشتن فایل ممکن نشد.", "Writing the file wasn't possible."))
            return "Documents/فرهنگ‌واژگان/$name"
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "فرهنگ‌واژگان")
        dir.mkdirs()
        val dst = File(dir, name)
        src.copyTo(dst, overwrite = true)
        return dst.absolutePath
    }
}
