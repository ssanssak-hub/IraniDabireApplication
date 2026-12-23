package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import kotlin.math.ceil
import kotlin.math.max

/**
 * خروجی (ثابت و متحرک) متنِ ویرایشگر اصلی وقتی بلوک‌های «متن با قلم / سبک / طراحی» دارد.
 *
 * خروجی‌های ساده (ExportUtils / TextFxStatic) فقط نویسه‌ها را رسم می‌کنند و قلم، سبک، متریال، منحنی، مسیر و چرخشِ
 * بلوک‌ها را نمی‌شناسند. اینجا متن با همان بلوک‌ها (نسخهٔ مستقل برای خروجی) چیده می‌شود و هر فریم با ساعتِ ثابت
 * رسم می‌شود؛ پس خروجی دقیقاً همان چیزی است که در طراحی آزاد و ویرایشگر دیده می‌شود.
 */
object RichTextExport {

    /** آیا متن بلوکِ قلم/سبک یا طراحی دارد؟ */
    fun hasRich(t: CharSequence?): Boolean {
        if (t !is Spanned) return false
        return t.getSpans(0, t.length, BrushTextBlockSpan::class.java).isNotEmpty() ||
            t.getSpans(0, t.length, DesignBlockSpan::class.java).isNotEmpty() ||
            t.getSpans(0, t.length, GifSpan::class.java).isNotEmpty()
    }

    class Doc(
        val layout: StaticLayout, val brush: List<BrushTextBlockSpan>, val design: List<DesignBlockSpan>,
        val gifs: List<GifSpan> = emptyList()
    ) {
        /** بیشترین مدت انیمیشن بین بلوک‌ها (۰ = همه ثابت). */
        fun durationMs(): Long = maxOf(
            brush.maxOfOrNull { it.exportDurationMs() } ?: 0L,
            design.maxOfOrNull { it.exportDurationMs() } ?: 0L,
            gifs.maxOfOrNull { it.durationMs() } ?: 0L
        )

        fun setClock(ms: Long) {
            for (b in brush) b.exportClock = ms
            for (d in design) d.exportClock = ms
            for (g in gifs) g.exportClock = ms
        }
    }

    private fun layoutOf(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, ink: Int, width: Int, center: Boolean = false): Doc {
        val sb = SpannableStringBuilder(source.toString())
        val brush = ArrayList<BrushTextBlockSpan>()
        val design = ArrayList<DesignBlockSpan>()
        val gifs = ArrayList<GifSpan>()
        if (source is Spanned) {
            for (s in source.getSpans(0, source.length, GifSpan::class.java)) {
                val st = source.getSpanStart(s); val en = source.getSpanEnd(s)
                if (st < 0 || en <= st) continue
                val c = s.exportCopy(width)
                gifs.add(c)
                sb.setSpan(c, st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            for (s in source.getSpans(0, source.length, BrushTextBlockSpan::class.java)) {
                val st = source.getSpanStart(s); val en = source.getSpanEnd(s)
                if (st < 0 || en <= st) continue
                val c = s.exportCopy(ctx, width)
                brush.add(c)
                sb.setSpan(c, st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            for (s in source.getSpans(0, source.length, DesignBlockSpan::class.java)) {
                val st = source.getSpanStart(s); val en = source.getSpanEnd(s)
                if (st < 0 || en <= st) continue
                val c = s.exportCopy(width)
                design.add(c)
                sb.setSpan(c, st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        val paint = ExportUtils.buildTextPaint(tf, sizePx).apply { color = ink }
        val layout = StaticLayout.Builder.obtain(sb, 0, sb.length, paint, width)
            .setAlignment(if (center) android.text.Layout.Alignment.ALIGN_CENTER else android.text.Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL)
            .setLineSpacing(1.15f, 1.15f)
            .setIncludePad(false)
            .build()
        return Doc(layout, brush, design, gifs)
    }

    /** چیدمان فشرده: ابتدا با پهنای کامل، بعد به اندازهٔ پهن‌ترین خط (مثل خروجی‌های ساده). */
    private fun tightDoc(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, ink: Int, maxW: Int): Doc {
        val wide = layoutOf(ctx, source, tf, sizePx, ink, maxW)
        var tw = 1f
        for (i in 0 until wide.layout.lineCount) tw = max(tw, wide.layout.getLineWidth(i))
        return layoutOf(ctx, source, tf, sizePx, ink, (ceil(tw.toDouble()).toInt() + 4).coerceIn(1, maxW))
    }

    /**
     * هندسهٔ حروفِ قلم‌ها در پس‌زمینه ساخته می‌شود؛ قبل از رسم فریم‌ها باید همه آماده شوند
     * (وگرنه فریم‌های اول به‌جای قلم، متن ساده می‌شوند). فقط روی نخ پس‌زمینه صدا بزنید.
     */
    private fun warmUp(doc: Doc) {
        val scratch = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(scratch)
            doc.setClock(TextFxStatic.REST)
            for (i in 0 until 80) {
                doc.layout.draw(c)
                if (BrushTextGeometry.isIdle()) { doc.layout.draw(c); break }
                try { Thread.sleep(60) } catch (_: InterruptedException) { break }
            }
        } finally {
            scratch.recycle()
        }
    }

    // ───────────────────────────── ثابت ─────────────────────────────

    /** معادل [ExportUtils.renderTextLayers] برای متنِ دارای بلوک. */
    fun renderLayers(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, color: Int, bg: ExportBg?): ExportUtils.TextLayers {
        val ink = if (bg != null) ExportBackgrounds.inkFor(bg, color) else color
        if (bg == null) {
            val doc = tightDoc(ctx, source, tf, sizePx, ink, ExportUtils.PAGE_WIDTH - 160)
            warmUp(doc)
            val pad = 40
            val bmp = Bitmap.createBitmap(doc.layout.width + pad * 2, doc.layout.height + pad * 2, Bitmap.Config.ARGB_8888)
            doc.setClock(TextFxStatic.REST)
            val cv = Canvas(bmp)
            cv.translate(pad.toFloat(), pad.toFloat())
            doc.layout.draw(cv)
            ExportSignature.drawOnBitmap(ctx, bmp)
            return ExportUtils.TextLayers(bmp.width, bmp.height, null, bmp, bmp)
        }
        val ins = ExportBackgrounds.insets(bg, ExportUtils.PAGE_WIDTH)
        val doc = layoutOf(ctx, source, tf, sizePx, ink, ExportUtils.PAGE_WIDTH - ins.side * 2)
        warmUp(doc)
        var height = doc.layout.height + ins.top + ins.bottom
        if (bg != ExportBg.WHITE) height = max(height, (ExportUtils.PAGE_WIDTH * 0.62f).toInt())
        val free = height - ins.top - ins.bottom - doc.layout.height
        val back = Bitmap.createBitmap(ExportUtils.PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        ExportBackgrounds.draw(ctx, Canvas(back), ExportUtils.PAGE_WIDTH, height, bg)
        val front = Bitmap.createBitmap(ExportUtils.PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        doc.setClock(TextFxStatic.REST)
        Canvas(front).apply {
            save()
            translate(ins.side.toFloat(), ins.top + (if (bg != ExportBg.WHITE && free > 0) free / 2f else 0f))
            doc.layout.draw(this)
            restore()
            ExportSignature.draw(ctx, this, ExportUtils.PAGE_WIDTH, height)
        }
        val merged = Bitmap.createBitmap(ExportUtils.PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
        Canvas(merged).apply { drawBitmap(back, 0f, 0f, null); drawBitmap(front, 0f, 0f, null) }
        return ExportUtils.TextLayers(ExportUtils.PAGE_WIDTH, height, back, front, merged)
    }

    // ───────────────────────────── صفحه‌ها (PDF / DOCX) ─────────────────────────────

    /**
     * متن را مثل خروجی PDF ساده به صفحه‌های A4 می‌شکند و هر صفحه را به‌صورت بیت‌مپ به [onPage] می‌دهد
     * (بعد از برگشتنِ [onPage] آزاد می‌شود). بلوک‌ها با موتور طراحی آزاد کشیده می‌شوند.
     * هر صفحه بیت‌مپ است (نه برداری) تا سایه، محو و بافت قلم‌ها در PDF هم عیناً بیاید.
     * فقط روی نخ پس‌زمینه صدا بزنید.
     */
    fun forEachPage(
        ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, color: Int, bg: ExportBg,
        onPage: (Bitmap) -> Unit
    ) {
        val ink = ExportBackgrounds.inkFor(bg, color)
        val ins = ExportBackgrounds.insets(bg, ExportUtils.PAGE_WIDTH)
        val contentW = ExportUtils.PAGE_WIDTH - ins.side * 2
        val doc = layoutOf(ctx, source, tf, sizePx, ink, contentW)
        warmUp(doc)
        doc.setClock(TextFxStatic.REST)
        val lay = doc.layout
        val maxY = (ExportUtils.PAGE_HEIGHT - ins.top - ins.bottom).toFloat()
        var line = 0
        while (line < lay.lineCount) {
            val first = line
            var y = 0f
            while (line < lay.lineCount) {
                val lh = (lay.getLineBottom(line) - lay.getLineTop(line)).toFloat()
                if (y + lh > maxY && y > 0f) break
                y += lh
                line++
            }
            val last = line - 1
            val top = lay.getLineTop(first)
            val bottom = lay.getLineBottom(last)
            val bmp = Bitmap.createBitmap(ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
            try {
                val cv = Canvas(bmp)
                ExportBackgrounds.draw(ctx, cv, ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_HEIGHT, bg)
                cv.save()
                cv.translate(ins.side.toFloat(), (ins.top - top).toFloat())
                cv.clipRect(0f, top.toFloat(), contentW.toFloat(), bottom.toFloat())
                lay.draw(cv)
                cv.restore()
                onPage(bmp)
            } finally {
                bmp.recycle()
            }
        }
    }

    /** PDF با متنِ دارای بلوک (هر صفحه یک تصویر A4 با همان قلم‌ها). */
    fun exportPdf(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, color: Int, bg: ExportBg, out: java.io.File) {
        val pdf = android.graphics.pdf.PdfDocument()
        try {
            var n = 1
            forEachPage(ctx, source, tf, sizePx, color, bg) { bmp ->
                val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_HEIGHT, n++).create())
                page.canvas.drawBitmap(bmp, 0f, 0f, null)
                pdf.finishPage(page)
            }
            java.io.FileOutputStream(out).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    /** DOCX «تصویری» با متنِ دارای بلوک؛ هر صفحه یک عکس A4 (مثل خروجی DOCX تصویریِ ساده). */
    fun exportDocxImages(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, color: Int, bg: ExportBg, out: java.io.File) {
        val pages = ArrayList<ByteArray>()
        forEachPage(ctx, source, tf, sizePx, color, bg) { bmp ->
            val bo = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bo)
            pages.add(bo.toByteArray())
        }
        java.io.FileOutputStream(out).use { DocxWriter.writePageImages(it, pages, ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_HEIGHT, "") }
    }

    // ───────────────────────────── زیرنویس QR ─────────────────────────────

    /**
     * متنِ دارای بلوک را به‌صورت یک تصویرِ شفافِ وسط‌چین می‌کشد (برای نوشتهٔ زیر QR). فقط روی نخ پس‌زمینه صدا بزنید.
     * خودِ QR همچنان متنِ ساده را کد می‌کند (قلم و سبک در داده نمی‌گنجند)؛ فقط نوشتهٔ زیرِ آن زیبا می‌شود.
     */
    fun renderCaption(ctx: Context, source: CharSequence, tf: Typeface, sizePx: Float, ink: Int, widthPx: Int): Bitmap {
        val doc = layoutOf(ctx, source, tf, sizePx, ink, widthPx.coerceAtLeast(64), center = true)
        warmUp(doc)
        doc.setClock(TextFxStatic.REST)
        val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(64), doc.layout.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        doc.layout.draw(Canvas(bmp))
        return bmp
    }

    // ───────────────────────────── متحرک ─────────────────────────────

    /**
     * فریم‌های متحرک را در [out] می‌ریزد (ابعاد زوج برای MP4). اگر هیچ بلوکی متحرک نباشد استثنا می‌دهد.
     * پس‌زمینه و اندازه مثل خروجی متحرک ساده است؛ عرض خروجی حداکثر ۷۲۰ (استیکر ۱۰۲۴) پیکسل.
     */
    fun renderFrames(
        ctx: Context, out: MutableList<Bitmap>, source: CharSequence, tf: Typeface, sizePx: Float, color: Int,
        bg: ExportBg?, sticker: Boolean, fps: Int
    ) {
        val ink = if (bg != null) ExportBackgrounds.inkFor(bg, color) else color
        val pad = (sizePx * 0.6f).toInt().coerceIn(24, 400)
        val ins = bg?.let { ExportBackgrounds.insets(it, ExportUtils.PAGE_WIDTH) }
        val doc: Doc
        val baseW: Int
        val baseH: Int
        val left: Float
        val top: Float
        if (ins == null) {
            doc = tightDoc(ctx, source, tf, sizePx, ink, ExportUtils.PAGE_WIDTH - 160)
            baseW = doc.layout.width + pad * 2
            baseH = doc.layout.height + pad * 2
            left = pad.toFloat(); top = pad.toFloat()
        } else {
            doc = layoutOf(ctx, source, tf, sizePx, ink, ExportUtils.PAGE_WIDTH - ins.side * 2)
            baseW = ExportUtils.PAGE_WIDTH
            var h = doc.layout.height + ins.top + ins.bottom + pad
            if (bg != ExportBg.WHITE) h = max(h, (ExportUtils.PAGE_WIDTH * 0.62f).toInt())
            baseH = h
            left = ins.side.toFloat()
            top = ins.top + max(0f, (baseH - ins.top - ins.bottom - doc.layout.height) / 2f)
        }
        val duration = doc.durationMs()
        if (duration <= 0L) {
            throw IllegalStateException(AppLang.t(
                "هیچ قلم یا افکتِ متحرکی در متن نیست؛ برای خروجی متحرک یک قلم متحرک بگذارید",
                "The text has no animated pen or effect; add an animated pen for animated output"
            ))
        }
        warmUp(doc)

        val plan = AnimExportSettings.plan(
            AnimExportSettings.load(ctx).copy(fps = fps), duration.coerceAtLeast(1200L), 1f,
            baseW, baseH, if (sticker) 1024 else 720, sticker
        )
        val rw = plan.width
        val rh = plan.height
        val sx = rw / baseW.toFloat()
        val sy = rh / baseH.toFloat()
        val back: Bitmap? = if (bg == null) null else Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888).also {
            val bc = Canvas(it)
            bc.scale(sx, sy)
            ExportBackgrounds.draw(ctx, bc, baseW, baseH, bg)
        }
        try {
            val count = plan.count
            for (i in 0 until count) {
                val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                out.add(bmp)
                val cv = Canvas(bmp)
                if (back != null) cv.drawBitmap(back, 0f, 0f, null)
                cv.scale(sx, sy)
                ExportSignature.draw(ctx, cv, baseW, baseH, i.toFloat() / maxOf(1, plan.count - 1))
                cv.translate(left, top)
                doc.setClock(plan.timeAt(i))
                doc.layout.draw(cv)
            }
            if (out.isNotEmpty()) repeat(plan.holdFrames) { out.add(out.last()) }
        } finally {
            back?.recycle()
        }
    }
}
