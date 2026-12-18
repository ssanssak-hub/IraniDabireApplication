package com.example.persianfontkeyboard.glyphrender

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AiPdfWriter
import com.example.persianfontkeyboard.AnimExportSettings
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.ExportBackgrounds
import com.example.persianfontkeyboard.ExportBg
import com.example.persianfontkeyboard.FreeDesignExporter
import com.example.persianfontkeyboard.PsdWriter
import com.example.persianfontkeyboard.TextExportDialogs
import com.example.persianfontkeyboard.showStyled
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

/**
 * خروجی‌های «رندر خودکار» — همان مجموعهٔ خروجی‌های ویرایشگر اصلی:
 * ثابت (SVG، PNG شفاف، JPEG، WebP، PDF برداری، PSD و AI لایه‌دار) و متحرک (MP4، GIF، WebP، APNG، استیکر، ZIP فریم‌ها)
 * با پس‌زمینه‌های مشترک و تنظیمات مشترکِ مدت زمان ([AnimExportSettings]).
 */
object GlyphMediaExport {

    private const val BASE_W = 1080

    private enum class Static { PNG, JPEG, WEBP, PDF, PSD, AI }

    fun showDialog(activity: Activity, w: RenderedWord) {
        val items = arrayOf(
            AppLang.t("— ثابت —", "— Static —"),
            AppLang.t("SVG برداری (کل واژه)", "Vector SVG (whole word)"),
            AppLang.t("SVG برداری (حرف‌به‌حرف)", "Vector SVG (letter by letter)"),
            AppLang.t("PNG شفاف", "PNG transparent"),
            AppLang.t("JPEG (با پس‌زمینه)", "JPEG (with background)"),
            AppLang.t("WebP (با پس‌زمینه)", "WebP (with background)"),
            AppLang.t("PDF برداری (با پس‌زمینه)", "Vector PDF (with background)"),
            AppLang.t("PSD — فتوشاپ (لایه‌دار)", "PSD — Photoshop (layered)"),
            AppLang.t("AI — ایلاستریتور (لایه‌دار)", "AI — Illustrator (layered)"),
            AppLang.t("— متحرک (ظاهر شدن حرف‌به‌حرف) —", "— Animated (letter by letter) —"),
            AppLang.t("MP4 ویدیو", "MP4 video"),
            AppLang.t("GIF", "GIF"),
            AppLang.t("WebP متحرک", "Animated WebP"),
            AppLang.t("APNG (شفاف)", "APNG (transparent)"),
            AppLang.t("استیکر متحرک", "Animated sticker"),
            AppLang.t("ZIP فریم‌ها (PNG)", "ZIP of frames (PNG)")
        )
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ذخیرهٔ رندر خودکار", "Save the automatic render"))
            .setItems(items) { _, i ->
                val stamp = System.currentTimeMillis()
                when (i) {
                    1 -> shareBytes(activity, "glyph_render_$stamp.svg", "image/svg+xml", GlyphExport.svgWhole(w).toByteArray(Charsets.UTF_8))
                    2 -> shareBytes(activity, "glyph_letters_$stamp.svg", "image/svg+xml", GlyphExport.svgLetters(w).toByteArray(Charsets.UTF_8))
                    3 -> runStatic(activity, w, Static.PNG, null)
                    4 -> chooseBg(activity, false) { runStatic(activity, w, Static.JPEG, it) }
                    5 -> chooseBg(activity, true) { runStatic(activity, w, Static.WEBP, it) }
                    6 -> chooseBg(activity, true) { runStatic(activity, w, Static.PDF, it) }
                    7 -> chooseBg(activity, true) { runStatic(activity, w, Static.PSD, it) }
                    8 -> chooseBg(activity, true) { runStatic(activity, w, Static.AI, it) }
                    10 -> chooseBg(activity, false) { runAnim(activity, w, FreeDesignExporter.AnimFormat.MP4, it, false) }
                    11 -> chooseBg(activity, true) { runAnim(activity, w, FreeDesignExporter.AnimFormat.GIF, it, false) }
                    12 -> chooseBg(activity, true) { runAnim(activity, w, FreeDesignExporter.AnimFormat.WEBP, it, false) }
                    13 -> runAnim(activity, w, FreeDesignExporter.AnimFormat.APNG, null, false)
                    14 -> runAnim(activity, w, FreeDesignExporter.AnimFormat.STICKER, null, false)
                    15 -> chooseBg(activity, true) { runAnim(activity, w, FreeDesignExporter.AnimFormat.GIF, it, true) }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** انتخاب پس‌زمینه از همان پنجرهٔ ویرایشگر اصلی (تصاویر و طرح‌های مشترک هم در آن هست). */
    private fun chooseBg(activity: Activity, allowTransparent: Boolean, onBg: (ExportBg?) -> Unit) {
        TextExportDialogs.chooseBackground(
            activity, "export_bg_glyph",
            if (allowTransparent) ({ onBg(null) }) else null
        ) { onBg(it) }
    }

    // ------------------------------------------------------------------ چیدمان و رسم

    private class Layout(val baseW: Int, val baseH: Int, val box: RectF, val ink: Int, val bg: ExportBg?)

    private fun layoutFor(w: RenderedWord, bg: ExportBg?): Layout {
        val b = w.wholeBounds
        val aspect = b.height() / max(b.width(), 1f)
        if (bg == null) {
            val m = BASE_W * 0.04f
            val tw = BASE_W - 2 * m
            val th = (tw * aspect).coerceIn(BASE_W * 0.08f, BASE_W * 0.9f)
            val h = (th + 2 * m).toInt()
            return Layout(BASE_W, h, RectF(m, m, BASE_W - m, h - m), Color.BLACK, null)
        }
        val ins = ExportBackgrounds.insets(bg, BASE_W)
        val tw = (BASE_W - ins.side * 2).toFloat()
        val th = (tw * aspect).coerceIn(BASE_W * 0.08f, BASE_W * 0.5f)
        var h = (th + ins.top + ins.bottom).toInt()
        if (bg != ExportBg.WHITE) h = max(h, (BASE_W * 0.62f).toInt())
        val top = ins.top + max(0f, (h - ins.top - ins.bottom - th) / 2f)
        return Layout(BASE_W, h, RectF(ins.side.toFloat(), top, BASE_W - ins.side.toFloat(), top + th), ExportBackgrounds.inkFor(bg, Color.BLACK), bg)
    }

    private class Layers(val back: Bitmap?, val text: Bitmap, val merged: Bitmap) {
        fun recycle() { if (merged !== text) merged.recycle(); text.recycle(); back?.recycle() }
    }

    private fun renderLayers(ctx: Context, w: RenderedWord, bg: ExportBg?): Layers {
        val lay = layoutFor(w, bg)
        val text = Bitmap.createBitmap(lay.baseW, lay.baseH, Bitmap.Config.ARGB_8888)
        GlyphRenderEngine.drawWord(Canvas(text), w, lay.box, lay.ink)
        if (bg == null) return Layers(null, text, text)
        val back = Bitmap.createBitmap(lay.baseW, lay.baseH, Bitmap.Config.ARGB_8888)
        ExportBackgrounds.draw(ctx, Canvas(back), lay.baseW, lay.baseH, bg)
        val merged = back.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(merged).drawBitmap(text, 0f, 0f, null)
        return Layers(back, text, merged)
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    // ------------------------------------------------------------------ ثابت

    private fun runStatic(activity: Activity, w: RenderedWord, kind: Static, bg: ExportBg?) {
        val loading = progress(activity, AppLang.t("در حال ساخت خروجی…", "Creating the output…"))
        thread {
            var layers: Layers? = null
            try {
                val stamp = System.currentTimeMillis()
                val dir = File(activity.cacheDir, "glyph_export").apply { mkdirs() }
                val lay = layoutFor(w, bg)
                val file: File
                val mime: String
                if (kind == Static.PDF) {
                    file = File(dir, "glyph_render_$stamp.pdf"); mime = "application/pdf"
                    val doc = PdfDocument()
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(lay.baseW, lay.baseH, 1).create())
                    if (bg != null) ExportBackgrounds.draw(activity, page.canvas, lay.baseW, lay.baseH, bg)
                    GlyphRenderEngine.drawWord(page.canvas, w, lay.box, lay.ink)
                    doc.finishPage(page)
                    FileOutputStream(file).use { doc.writeTo(it) }
                    doc.close()
                } else {
                    val l = renderLayers(activity, w, bg)
                    layers = l
                    when (kind) {
                        Static.PNG -> {
                            file = File(dir, "glyph_render_$stamp.png"); mime = "image/png"
                            FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.PNG)
                        }
                        Static.JPEG -> {
                            file = File(dir, "glyph_render_$stamp.jpg"); mime = "image/jpeg"
                            FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.JPEG)
                        }
                        Static.WEBP -> {
                            file = File(dir, "glyph_render_$stamp.webp"); mime = "image/webp"
                            FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.WEBP)
                        }
                        Static.PSD -> {
                            file = File(dir, "glyph_render_$stamp.psd"); mime = "application/octet-stream"
                            val psd = PsdWriter(l.merged.width, l.merged.height)
                            l.back?.let { psd.addLayer(AppLang.t("پس‌زمینه", "Background"), 0, 0, it.width, it.height, pixels(it), 255, true) }
                            psd.addLayer(AppLang.t("رندر", "Render"), 0, 0, l.text.width, l.text.height, pixels(l.text), 255, true)
                            BufferedOutputStream(FileOutputStream(file)).use { psd.write(it, pixels(l.merged)) }
                        }
                        else -> {
                            file = File(dir, "glyph_render_$stamp.ai"); mime = "application/illustrator"
                            val ww = l.merged.width.toFloat()
                            val hh = l.merged.height.toFloat()
                            val ai = AiPdfWriter(ww, hh)
                            ai.setTitle(file.nameWithoutExtension)
                            l.back?.let { ai.addImageLayer(AppLang.t("پس‌زمینه", "Background"), 0f, 0f, ww, hh, it.width, it.height, pixels(it), true) }
                            ai.addImageLayer(AppLang.t("رندر", "Render"), 0f, 0f, ww, hh, l.text.width, l.text.height, pixels(l.text), true)
                            BufferedOutputStream(FileOutputStream(file)).use { ai.write(it) }
                        }
                    }
                }
                activity.runOnUiThread { loading.dismiss(); shareFile(activity, file, mime) }
            } catch (e: Throwable) {
                activity.runOnUiThread { loading.dismiss(); failed(activity, e) }
            } finally {
                layers?.recycle()
            }
        }
    }

    // ------------------------------------------------------------------ متحرک

    /** مدت طبیعیِ انیمیشن: حدود نیم‌ثانیه برای هر حرف + مکثِ نمایش. */
    private fun naturalMs(w: RenderedWord): Long = (900L + 450L * w.glyphs.size).coerceIn(1500L, 7000L)

    private fun ease(x: Float): Float { val c = x.coerceIn(0f, 1f); return 1f - (1f - c) * (1f - c) * (1f - c) }

    /** رسم واژه در پیشرفت [p] (۰..۱): حروف یکی‌یکی از پایین بالا می‌آیند و پدیدار می‌شوند. */
    private fun drawProgress(canvas: Canvas, w: RenderedWord, box: RectF, ink: Int, p: Float) {
        if (w.isEmpty) return
        val b = w.wholeBounds
        val s = min(box.width() / b.width(), box.height() / b.height())
        val dx = box.left + (box.width() - b.width() * s) / 2f - b.left * s
        val dy = box.top + (box.height() - b.height() * s) / 2f - b.top * s
        val order = GlyphRenderEngine.visualOrder(w)
        val n = max(1, order.size)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(s, s)
        for ((k, g) in order.withIndex()) {
            val start = k.toFloat() / n * 0.6f
            val u = ease((p - start) / 0.4f)
            if (u <= 0f) continue
            paint.alpha = (255 * u).toInt().coerceIn(0, 255)
            val gb = g.bounds
            canvas.save()
            val pop = 0.82f + 0.18f * u
            canvas.translate(gb.centerX(), gb.centerY() + (1f - u) * b.height() * 0.18f)
            canvas.scale(pop, pop)
            canvas.translate(-gb.centerX(), -gb.centerY())
            g.draw(canvas, paint)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun runAnim(activity: Activity, w: RenderedWord, kind: FreeDesignExporter.AnimFormat, bgIn: ExportBg?, zip: Boolean) {
        if (w.isEmpty) return
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val bg = if (sticker || kind == FreeDesignExporter.AnimFormat.APNG) null else bgIn
        val natural = naturalMs(w)
        AnimExportSettings.show(activity, natural) { opts ->
            val lay = layoutFor(w, bg)
            val plan = AnimExportSettings.plan(opts, natural, 1f, lay.baseW, lay.baseH, if (sticker) 1024 else 720, sticker)
            val fps = plan.fps
            val loading = progress(activity, AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…"))
            thread {
                val frames = ArrayList<Bitmap>()
                var use: List<Bitmap> = frames
                try {
                    val sx = plan.width / lay.baseW.toFloat()
                    val sy = plan.height / lay.baseH.toFloat()
                    val back: Bitmap? = if (bg == null) null else Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888).also {
                        val bc = Canvas(it); bc.scale(sx, sy)
                        ExportBackgrounds.draw(activity, bc, lay.baseW, lay.baseH, bg)
                    }
                    try {
                        for (i in 0 until plan.count) {
                            val bmp = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
                            frames.add(bmp)
                            val cv = Canvas(bmp)
                            if (back != null) cv.drawBitmap(back, 0f, 0f, null)
                            cv.scale(sx, sy)
                            drawProgress(cv, w, lay.box, lay.ink, plan.timeAt(i).toFloat() / natural)
                        }
                    } finally { back?.recycle() }
                    if (frames.isNotEmpty()) repeat(plan.holdFrames) { frames.add(frames.last()) }
                    use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames

                    val dir = File(activity.cacheDir, "glyph_export").apply { mkdirs() }
                    val stamp = System.currentTimeMillis()
                    val file: File
                    val mime: String
                    if (zip) {
                        file = File(dir, "glyph_frames_$stamp.zip"); mime = "application/zip"
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(file))).use { z ->
                            z.putNextEntry(ZipEntry("info.txt"))
                            z.write("fps=$fps\nframes=${use.size}\n".toByteArray(Charsets.UTF_8)); z.closeEntry()
                            use.forEachIndexed { i, b ->
                                z.putNextEntry(ZipEntry("frame_%04d.png".format(i)))
                                b.compress(Bitmap.CompressFormat.PNG, 100, z); z.closeEntry()
                            }
                        }
                    } else {
                        val ext = when (kind) {
                            FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                            FreeDesignExporter.AnimFormat.GIF -> "gif"
                            FreeDesignExporter.AnimFormat.APNG -> "png"
                            else -> "webp"
                        }
                        mime = when (kind) {
                            FreeDesignExporter.AnimFormat.MP4 -> "video/mp4"
                            FreeDesignExporter.AnimFormat.GIF -> "image/gif"
                            FreeDesignExporter.AnimFormat.APNG -> "image/png"
                            else -> "image/webp"
                        }
                        file = File(dir, (if (sticker) "glyph_sticker_" else "glyph_anim_") + "$stamp.$ext")
                        if (kind == FreeDesignExporter.AnimFormat.APNG) {
                            FreeDesignExporter.saveAnimatedApng(use, fps, file)
                        } else if (kind == FreeDesignExporter.AnimFormat.GIF) {
                            try { FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, fps, file, kind) }
                            catch (_: Exception) { FreeDesignExporter.saveAnimatedGif(use, fps, file) }
                        } else {
                            FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, fps, file, kind)
                        }
                    }
                    activity.runOnUiThread { loading.dismiss(); shareFile(activity, file, mime) }
                } catch (e: OutOfMemoryError) {
                    activity.runOnUiThread {
                        loading.dismiss()
                        Toast.makeText(activity, AppLang.t("حافظه کافی نیست؛ مدت یا نرخ فریم را کمتر کنید", "Not enough memory; lower the duration or frame rate"), Toast.LENGTH_LONG).show()
                    }
                } catch (e: Throwable) {
                    activity.runOnUiThread { loading.dismiss(); failed(activity, e) }
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                    if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }
    }

    // ------------------------------------------------------------------ کمکی

    private fun progress(activity: Activity, msg: String): AlertDialog =
        AlertDialog.Builder(activity).setMessage(msg).setCancelable(false).create().also { it.show() }

    private fun failed(ctx: Context, e: Throwable) {
        Toast.makeText(ctx, e.message ?: AppLang.t("خروجی ساخته نشد.", "The export couldn't be created."), Toast.LENGTH_LONG).show()
    }

    private fun shareBytes(ctx: Context, name: String, mime: String, bytes: ByteArray) {
        try {
            val dir = File(ctx.cacheDir, "glyph_export").apply { mkdirs() }
            val f = File(dir, name)
            f.writeBytes(bytes)
            shareFile(ctx, f, mime)
        } catch (e: Throwable) {
            failed(ctx, e)
        }
    }

    private fun shareFile(ctx: Context, f: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, AppLang.t("ذخیره یا اشتراک رندر", "Save or share the render"))
            if (ctx !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (e: Throwable) {
            failed(ctx, e)
        }
    }
}
