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
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AiPdfWriter
import com.example.persianfontkeyboard.AnimExportSettings
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.ExportBackgrounds
import com.example.persianfontkeyboard.ExportBg
import com.example.persianfontkeyboard.ExportSignature
import com.example.persianfontkeyboard.SharedBackgrounds
import com.example.persianfontkeyboard.FreeDesignExporter
import com.example.persianfontkeyboard.PsdWriter
import com.example.persianfontkeyboard.TextExportDialogs
import com.example.persianfontkeyboard.showStyled
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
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

    /** اندازهٔ بوم فعلی (از تنظیمات خوانده می‌شود و در پنجرهٔ تنظیمات عوض می‌شود). */
    @Volatile private var canvasSize: CanvasSize = CanvasSize.AUTO

    private fun setCanvas(ctx: Context, c: CanvasSize) {
        canvasSize = c
        GlyphAnimStyles.saveCanvas(ctx, c)
    }

    private enum class Static { PNG, JPEG, WEBP, PDF, PSD, AI }

    fun showDialog(activity: Activity, w: RenderedWord) {
        canvasSize = GlyphAnimStyles.loadCanvas(activity)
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
            AppLang.t("ZIP فریم‌ها (PNG)", "ZIP of frames (PNG)"),
            AppLang.t("— گروهی —", "— Batch —"),
            AppLang.t("خروجی گروهی چند واژه (ZIP)…", "Batch export of several words (ZIP)…")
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
                    17 -> showBatchDialog(activity, w.script, w.text)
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
        val cs = canvasSize
        if (cs.isFixed) {
            val ins = if (bg != null) ExportBackgrounds.insets(bg, cs.w) else null
            val side = (ins?.side ?: (cs.w * 0.06f).toInt()).toFloat()
            val top = (ins?.top ?: side.toInt()).toFloat()
            val bottom = (ins?.bottom ?: side.toInt()).toFloat()
            val ink = if (bg != null) ExportBackgrounds.inkFor(bg, Color.BLACK) else Color.BLACK
            return Layout(cs.w, cs.h, RectF(side, top, cs.w - side, cs.h - bottom), ink, bg)
        }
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
        val tc = Canvas(text)
        GlyphRenderEngine.drawWord(tc, w, lay.box, lay.ink)
        ExportSignature.draw(ctx, tc, lay.baseW, lay.baseH)
        if (bg == null) return Layers(null, text, text)
        val back = Bitmap.createBitmap(lay.baseW, lay.baseH, Bitmap.Config.ARGB_8888)
        ExportBackgrounds.draw(ctx, Canvas(back), lay.baseW, lay.baseH, bg)
        val merged = back.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(merged).drawBitmap(text, 0f, 0f, null)
        return Layers(back, text, merged)
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    // ------------------------------------------------------------------ ثابت

    /** خروجیِ ساخته‌شده: فایل و نوع MIME. */
    private class Built(val file: File, val mime: String)

    /** ساخت یک خروجی ثابت (روی نخ پس‌زمینه صدا بزنید). [tag] بخشی از نام فایل است. */
    private fun buildStatic(ctx: Context, w: RenderedWord, kind: Static, bg: ExportBg?, dir: File, tag: String): Built {
        var layers: Layers? = null
        try {
            val lay = layoutFor(w, bg)
            if (kind == Static.PDF) {
                val file = File(dir, "glyph_render_$tag.pdf")
                val doc = PdfDocument()
                val page = doc.startPage(PdfDocument.PageInfo.Builder(lay.baseW, lay.baseH, 1).create())
                if (bg != null) ExportBackgrounds.draw(ctx, page.canvas, lay.baseW, lay.baseH, bg)
                GlyphRenderEngine.drawWord(page.canvas, w, lay.box, lay.ink)
                ExportSignature.draw(ctx, page.canvas, lay.baseW, lay.baseH)
                doc.finishPage(page)
                FileOutputStream(file).use { doc.writeTo(it) }
                doc.close()
                return Built(file, "application/pdf")
            }
            val l = renderLayers(ctx, w, bg)
            layers = l
            return when (kind) {
                Static.PNG -> {
                    val file = File(dir, "glyph_render_$tag.png")
                    FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.PNG)
                    Built(file, "image/png")
                }
                Static.JPEG -> {
                    val file = File(dir, "glyph_render_$tag.jpg")
                    FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.JPEG)
                    Built(file, "image/jpeg")
                }
                Static.WEBP -> {
                    val file = File(dir, "glyph_render_$tag.webp")
                    FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.WEBP)
                    Built(file, "image/webp")
                }
                Static.PSD -> {
                    val file = File(dir, "glyph_render_$tag.psd")
                    val psd = PsdWriter(l.merged.width, l.merged.height)
                    l.back?.let { psd.addLayer(AppLang.t("پس‌زمینه", "Background"), 0, 0, it.width, it.height, pixels(it), 255, true) }
                    psd.addLayer(AppLang.t("رندر", "Render"), 0, 0, l.text.width, l.text.height, pixels(l.text), 255, true)
                    BufferedOutputStream(FileOutputStream(file)).use { psd.write(it, pixels(l.merged)) }
                    Built(file, "application/octet-stream")
                }
                else -> {
                    val file = File(dir, "glyph_render_$tag.ai")
                    val ww = l.merged.width.toFloat()
                    val hh = l.merged.height.toFloat()
                    val ai = AiPdfWriter(ww, hh)
                    ai.setTitle(file.nameWithoutExtension)
                    l.back?.let { ai.addImageLayer(AppLang.t("پس‌زمینه", "Background"), 0f, 0f, ww, hh, it.width, it.height, pixels(it), true) }
                    ai.addImageLayer(AppLang.t("رندر", "Render"), 0f, 0f, ww, hh, l.text.width, l.text.height, pixels(l.text), true)
                    BufferedOutputStream(FileOutputStream(file)).use { ai.write(it) }
                    Built(file, "application/illustrator")
                }
            }
        } finally {
            layers?.recycle()
        }
    }

    private fun runStatic(activity: Activity, w: RenderedWord, kind: Static, bg: ExportBg?) {
        val loading = progress(activity, AppLang.t("در حال ساخت خروجی…", "Creating the output…"))
        thread {
            try {
                val dir = File(activity.cacheDir, "glyph_export").apply { mkdirs() }
                val b = buildStatic(activity, w, kind, bg, dir, System.currentTimeMillis().toString())
                activity.runOnUiThread { loading.dismiss(); shareFile(activity, b.file, b.mime) }
            } catch (e: Throwable) {
                activity.runOnUiThread { loading.dismiss(); failed(activity, e) }
            }
        }
    }

    // ------------------------------------------------------------------ متحرک

    private fun naturalMs(w: RenderedWord, style: AnimStyle): Long = GlyphAnimStyles.naturalMs(style, w.glyphs.size)

    /** رسم واژه در پیشرفت [p] (۰..۱) با سبک انتخاب‌شده. */
    private fun drawProgress(canvas: Canvas, w: RenderedWord, box: RectF, ink: Int, p: Float, style: AnimStyle) =
        GlyphAnimStyles.draw(canvas, w, box, ink, p, style)

    private val previewLock = Any()
    private var previewBackKey: String? = null
    private var previewBack: Bitmap? = null

    /** پس‌زمینهٔ کوچک‌شده برای پیش‌نمایش؛ کش می‌شود تا ساخت ده‌ها فریم پیش‌نمایش سنگین نشود. */
    private fun previewBackground(ctx: Context, bg: ExportBg, lay: Layout, pw: Int, ph: Int, k: Float): Bitmap {
        val key = bg.id + "|" + pw + "x" + ph + "|" + SharedBackgrounds.readabilityKey(ctx)
        synchronized(previewLock) {
            previewBack?.let { if (key == previewBackKey && !it.isRecycled) return it }
            val b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.scale(k, k)
            ExportBackgrounds.draw(ctx, c, lay.baseW, lay.baseH, bg)
            previewBack = b
            previewBackKey = key
            return b
        }
    }

    /** یک فریم کوچک برای پیش‌نمایش پیش از ساخت (همان رسم و همان پس‌زمینه و امضای خروجی). */
    private fun previewFrame(ctx: Context, w: RenderedWord, bg: ExportBg?, progress: Float, maxSide: Int): Bitmap {
        val lay = layoutFor(w, bg)
        val k = min(1f, maxSide / max(lay.baseW, lay.baseH).toFloat())
        val pw = max(2, (lay.baseW * k).toInt())
        val ph = max(2, (lay.baseH * k).toInt())
        val bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        if (bg != null) cv.drawBitmap(previewBackground(ctx, bg, lay, pw, ph, k), 0f, 0f, null)
        cv.scale(k, k)
        drawProgress(cv, w, lay.box, lay.ink, progress, GlyphAnimStyles.load(ctx))
        ExportSignature.draw(ctx, cv, lay.baseW, lay.baseH, progress)
        return bmp
    }

    /** پس‌زمینهٔ جاری (قابل تغییر با «قالب من»)؛ برای رندر خودکار و خروجی گروهی. */
    private class BgRef(var bg: ExportBg?)

    /** پل میان قالب و کنترل‌های سبک/بوم برای هم‌گام‌سازی نمایش پس از اعمال قالب. */
    private class StyleUi { var sync: (() -> Unit)? = null }

    private fun allowsBg(kind: FreeDesignExporter.AnimFormat) =
        kind != FreeDesignExporter.AnimFormat.STICKER && kind != FreeDesignExporter.AnimFormat.APNG

    private fun allowsTransparent(kind: FreeDesignExporter.AnimFormat) = kind != FreeDesignExporter.AnimFormat.MP4

    /** سبک انیمیشن، اندازهٔ بوم و دکمه‌های «ساخت برای…» (در پنجرهٔ تنظیمات مشترک). */
    private fun styleChooser(activity: Activity, ctl: AnimExportSettings.Ctl, ui: StyleUi, glyphCount: Int): View {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun label(t: String) = TextView(activity).apply { text = t; textSize = 13f; setPadding(0, dp(8), 0, dp(2)) }

        box.addView(label(AppLang.t("ساخت برای…", "Create for…")))
        val styles = AnimStyle.values()
        val canvases = CanvasSize.values()
        val styleSp = android.widget.Spinner(activity)
        val canvasSp = android.widget.Spinner(activity)
        fun sync() {
            styleSp.setSelection(styles.indexOf(GlyphAnimStyles.load(activity)).coerceAtLeast(0))
            canvasSp.setSelection(canvases.indexOf(canvasSize).coerceAtLeast(0))
        }
        fun platform(title: String, cs: CanvasSize, preset: AnimExportSettings.Preset) = Button(activity).apply {
            text = title; textSize = 11f; isAllCaps = false
            setOnClickListener {
                setCanvas(activity, cs)
                sync()
                val nat = GlyphAnimStyles.naturalMs(GlyphAnimStyles.load(activity), glyphCount)
                ctl.applyOpts(AnimExportSettings.presetOpts(preset, nat))
                ctl.refresh()
            }
        }
        val r1 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val r2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun lp() = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
        r1.addView(platform(AppLang.t("اینستاگرام استوری", "Instagram story"), CanvasSize.STORY, AnimExportSettings.Preset.STORY), lp())
        r1.addView(platform(AppLang.t("اینستاگرام پست", "Instagram post"), CanvasSize.PORTRAIT, AnimExportSettings.Preset.HIGH_QUALITY), lp())
        r2.addView(platform(AppLang.t("استیکر تلگرام", "Telegram sticker"), CanvasSize.STICKER, AnimExportSettings.Preset.TELEGRAM_STICKER), lp())
        r2.addView(platform(AppLang.t("استیکر واتس‌اپ", "WhatsApp sticker"), CanvasSize.STICKER, AnimExportSettings.Preset.TELEGRAM_STICKER), lp())
        box.addView(r1); box.addView(r2)
        box.addView(TextView(activity).apply {
            text = AppLang.t("قالب فایل (مثلاً «استیکر متحرک») را همان منوی ذخیره تعیین می‌کند.", "The file format (e.g. “animated sticker”) is still chosen in the save menu.")
            textSize = 11f
        })

        box.addView(label(AppLang.t("اندازهٔ بوم", "Canvas size")))
        canvasSp.adapter = android.widget.ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, canvases.map { GlyphAnimStyles.canvasTitle(it) })
        canvasSp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (canvases[pos] != canvasSize) { setCanvas(activity, canvases[pos]); ctl.refresh() }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        box.addView(canvasSp)

        box.addView(label(AppLang.t("سبک انیمیشن", "Animation style")))
        styleSp.adapter = android.widget.ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, styles.map { GlyphAnimStyles.title(it) })
        styleSp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (styles[pos] != GlyphAnimStyles.load(activity)) { GlyphAnimStyles.save(activity, styles[pos]); ctl.refresh() }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        box.addView(styleSp)
        ui.sync = { sync() }
        sync()
        return box
    }

    private fun animHooks(activity: Activity, w: RenderedWord, kind: FreeDesignExporter.AnimFormat, bgRef: BgRef, lockBg: Boolean): AnimExportSettings.Hooks {
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val ui = StyleUi()
        fun bgNow() = if (allowsBg(kind)) bgRef.bg else null
        return AnimExportSettings.Hooks(
            sizingProvider = {
                val l = layoutFor(w, bgNow())
                AnimExportSettings.Sizing(l.baseW, l.baseH, if (sticker) 1024 else 720, sticker)
            },
            preview = { p, side -> previewFrame(activity, w, bgNow(), p, side) },
            extraView = { ctl -> styleChooser(activity, ctl, ui, w.glyphs.size) },
            extraState = {
                val m = LinkedHashMap<String, String>()
                m["style"] = GlyphAnimStyles.load(activity).id
                m["canvas"] = canvasSize.id
                m["bg"] = bgRef.bg?.id ?: "transparent"
                SharedBackgrounds.exportSelection(activity)?.let { m["shared_kind"] = it.first; m["shared_id"] = it.second }
                m
            },
            applyExtra = { m ->
                m["style"]?.let { GlyphAnimStyles.save(activity, AnimStyle.byId(it)) }
                m["canvas"]?.let { setCanvas(activity, CanvasSize.byId(it)) }
                val id = m["bg"]
                if (!lockBg && allowsBg(kind) && id != null) {
                    if (id == "transparent") {
                        if (allowsTransparent(kind)) bgRef.bg = null
                    } else {
                        val nb = ExportBg.byId(id)
                        if (nb == ExportBg.SHARED) {
                            val k = m["shared_kind"]
                            val sid = m["shared_id"]
                            if (k != null && sid != null) SharedBackgrounds.restoreExportSelection(activity, k to sid)
                        }
                        bgRef.bg = nb
                    }
                }
                ui.sync?.invoke()
            }
        )
    }

    private fun animExt(kind: FreeDesignExporter.AnimFormat) = when (kind) {
        FreeDesignExporter.AnimFormat.MP4 -> "mp4"
        FreeDesignExporter.AnimFormat.GIF -> "gif"
        FreeDesignExporter.AnimFormat.APNG -> "png"
        else -> "webp"
    }

    private fun animMime(kind: FreeDesignExporter.AnimFormat) = when (kind) {
        FreeDesignExporter.AnimFormat.MP4 -> "video/mp4"
        FreeDesignExporter.AnimFormat.GIF -> "image/gif"
        FreeDesignExporter.AnimFormat.APNG -> "image/png"
        else -> "image/webp"
    }

    /** ساخت یک خروجی متحرک (روی نخ پس‌زمینه صدا بزنید). OutOfMemoryError را به صدازننده می‌دهد. */
    private fun buildAnim(
        ctx: Context, w: RenderedWord, kind: FreeDesignExporter.AnimFormat, bgIn: ExportBg?,
        opts: AnimExportSettings.Opts, style: AnimStyle, zip: Boolean, dir: File, tag: String
    ): Built {
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val bg = if (sticker || kind == FreeDesignExporter.AnimFormat.APNG) null else bgIn
        val natural = naturalMs(w, style)
        val lay = layoutFor(w, bg)
        val plan = AnimExportSettings.plan(opts, natural, 1f, lay.baseW, lay.baseH, if (sticker) 1024 else 720, sticker)
        val fps = plan.fps
        val frames = ArrayList<Bitmap>()
        var use: List<Bitmap> = frames
        try {
            val sx = plan.width / lay.baseW.toFloat()
            val sy = plan.height / lay.baseH.toFloat()
            val back: Bitmap? = if (bg == null) null else Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888).also {
                val bc = Canvas(it); bc.scale(sx, sy)
                ExportBackgrounds.draw(ctx, bc, lay.baseW, lay.baseH, bg)
            }
            try {
                for (i in 0 until plan.count) {
                    val bmp = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
                    frames.add(bmp)
                    val cv = Canvas(bmp)
                    if (back != null) cv.drawBitmap(back, 0f, 0f, null)
                    cv.scale(sx, sy)
                    val prog = (plan.timeAt(i).toFloat() / natural).coerceIn(0f, 1f)
                    drawProgress(cv, w, lay.box, lay.ink, prog, style)
                    ExportSignature.draw(ctx, cv, lay.baseW, lay.baseH, prog)
                }
            } finally { back?.recycle() }
            if (frames.isNotEmpty()) repeat(plan.holdFrames) { frames.add(frames.last()) }
            use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames

            if (zip) {
                val file = File(dir, "glyph_frames_$tag.zip")
                ZipOutputStream(BufferedOutputStream(FileOutputStream(file))).use { z ->
                    z.putNextEntry(ZipEntry("info.txt"))
                    z.write("fps=$fps\nframes=${use.size}\n".toByteArray(Charsets.UTF_8)); z.closeEntry()
                    use.forEachIndexed { i, b ->
                        z.putNextEntry(ZipEntry("frame_%04d.png".format(java.util.Locale.ROOT, i)))
                        b.compress(Bitmap.CompressFormat.PNG, 100, z); z.closeEntry()
                    }
                }
                return Built(file, "application/zip")
            }
            val file = File(dir, (if (sticker) "glyph_sticker_" else "glyph_anim_") + "$tag.${animExt(kind)}")
            if (kind == FreeDesignExporter.AnimFormat.APNG) {
                FreeDesignExporter.saveAnimatedApng(use, fps, file)
            } else if (kind == FreeDesignExporter.AnimFormat.GIF) {
                try { FreeDesignExporter.saveAnimatedWithFfmpeg(ctx, use, fps, file, kind) }
                catch (_: Exception) { FreeDesignExporter.saveAnimatedGif(use, fps, file) }
            } else {
                FreeDesignExporter.saveAnimatedWithFfmpeg(ctx, use, fps, file, kind)
            }
            return Built(file, animMime(kind))
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
            if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun runAnim(activity: Activity, w: RenderedWord, kind: FreeDesignExporter.AnimFormat, bgIn: ExportBg?, zip: Boolean) {
        if (w.isEmpty) return
        val bgRef = BgRef(bgIn)
        val natural = naturalMs(w, GlyphAnimStyles.load(activity))
        AnimExportSettings.show(activity, natural, 1f, animHooks(activity, w, kind, bgRef, false)) { opts ->
            val style = GlyphAnimStyles.load(activity)
            val bg = if (allowsBg(kind)) bgRef.bg else null
            val loading = progress(activity, AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…"))
            thread {
                try {
                    val dir = File(activity.cacheDir, "glyph_export").apply { mkdirs() }
                    val b = buildAnim(activity, w, kind, bg, opts, style, zip, dir, System.currentTimeMillis().toString())
                    activity.runOnUiThread { loading.dismiss(); shareFile(activity, b.file, b.mime) }
                } catch (e: OutOfMemoryError) {
                    activity.runOnUiThread {
                        loading.dismiss()
                        Toast.makeText(activity, AppLang.t("حافظه کافی نیست؛ مدت یا نرخ فریم را کمتر کنید", "Not enough memory; lower the duration or frame rate"), Toast.LENGTH_LONG).show()
                    }
                } catch (e: Throwable) {
                    activity.runOnUiThread { loading.dismiss(); failed(activity, e) }
                }
            }
        }
    }

    // ------------------------------------------------------------------ خروجی گروهی

    /** قالب‌های خروجی گروهی؛ [bgMode]: ۰ = بدون پس‌زمینه، ۱ = پس‌زمینه الزامی، ۲ = پس‌زمینه یا شفاف. */
    private class BatchFmt(
        val fa: String, val en: String,
        val static: Static?, val anim: FreeDesignExporter.AnimFormat?, val svg: Boolean, val bgMode: Int
    )

    private val BATCH_FORMATS = listOf(
        BatchFmt("PNG شفاف", "PNG transparent", Static.PNG, null, false, 0),
        BatchFmt("JPEG (با پس‌زمینه)", "JPEG (with background)", Static.JPEG, null, false, 1),
        BatchFmt("WebP (با پس‌زمینه)", "WebP (with background)", Static.WEBP, null, false, 2),
        BatchFmt("SVG برداری (کل واژه)", "Vector SVG (whole word)", null, null, true, 0),
        BatchFmt("MP4 ویدیو", "MP4 video", null, FreeDesignExporter.AnimFormat.MP4, false, 1),
        BatchFmt("GIF", "GIF", null, FreeDesignExporter.AnimFormat.GIF, false, 2),
        BatchFmt("WebP متحرک", "Animated WebP", null, FreeDesignExporter.AnimFormat.WEBP, false, 2),
        BatchFmt("APNG (شفاف)", "APNG (transparent)", null, FreeDesignExporter.AnimFormat.APNG, false, 0),
        BatchFmt("استیکر متحرک", "Animated sticker", null, FreeDesignExporter.AnimFormat.STICKER, false, 0)
    )

    private fun renderWord(ctx: Context, script: RenderScript, text: String): RenderedWord? =
        GlyphRenderEngine.render(ctx, text, RenderScript.forTerm(text, null) ?: script)

    /**
     * چند واژه را یک‌جا بگیر (هر خط یک واژه) و همه را با یک قالب و یک تنظیمات بساز؛ نتیجه یک ZIP است.
     * [script] خط پیش‌فرض است؛ هر واژه در صورت امکان خط خودش را از روی نویسه‌ها پیدا می‌کند.
     */
    fun showBatchDialog(activity: Activity, script: RenderScript, seed: String = "") {
        canvasSize = GlyphAnimStyles.loadCanvas(activity)
        val d = activity.resources.displayMetrics.density
        val et = EditText(activity).apply {
            setText(seed)
            minLines = 6
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = AppLang.t("هر خط یک واژه یا عبارت", "One word or phrase per line")
        }
        val counter = TextView(activity).apply { textSize = 12f; setPadding(0, (6 * d).toInt(), 0, 0) }
        fun refresh() {
            val n = BatchNames.parseWords(et.text.toString()).size
            counter.text = AppLang.t("$n واژه (حداکثر ${BatchNames.MAX_WORDS})", "$n word(s) (max ${BatchNames.MAX_WORDS})")
        }
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { refresh() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        refresh()
        val holder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
            addView(et, LinearLayout.LayoutParams(-1, -2))
            addView(counter)
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("خروجی گروهی (ZIP)", "Batch export (ZIP)"))
            .setView(holder)
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val words = BatchNames.parseWords(et.text.toString())
                if (words.isEmpty()) Toast.makeText(activity, AppLang.t("واژه‌ای وارد نشده است", "No word entered"), Toast.LENGTH_SHORT).show()
                else chooseBatchFormat(activity, script, words)
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
    }

    private fun chooseBatchFormat(activity: Activity, script: RenderScript, words: List<String>) {
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("قالب خروجی (${words.size} واژه)", "Output format (${words.size} word(s))"))
            .setItems(BATCH_FORMATS.map { AppLang.t(it.fa, it.en) }.toTypedArray()) { _, i ->
                val fmt = BATCH_FORMATS[i]
                if (fmt.bgMode == 0) { startBatch(activity, script, words, fmt, null, null); return@setItems }
                val tags = SharedBackgrounds.allTags(activity)
                val single = { chooseBg(activity, fmt.bgMode == 2) { startBatch(activity, script, words, fmt, it, null) } }
                if (tags.isEmpty()) { single(); return@setItems }
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("پس‌زمینه", "Background"))
                    .setItems(arrayOf(
                        AppLang.t("یک پس‌زمینه برای همه", "One background for all"),
                        AppLang.t("به نوبت از عکس‌های یک برچسب…", "Rotate through the photos of a label…")
                    )) { _, which ->
                        if (which == 0) single() else chooseRotationTag(activity, tags) { files ->
                            startBatch(activity, script, words, fmt, ExportBg.SHARED, files)
                        }
                    }
                    .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
                    .showStyled()
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
    }

    private fun chooseRotationTag(activity: Activity, tags: List<String>, onFiles: (List<File>) -> Unit) {
        val counts = tags.map { it to SharedBackgrounds.list(activity, it) }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("برچسب عکس‌ها", "Photo label"))
            .setItems(counts.map { "${it.first} (${it.second.size})" }.toTypedArray()) { _, i ->
                val files = counts[i].second
                if (files.isEmpty()) Toast.makeText(activity, AppLang.t("عکسی با این برچسب نیست", "No photos with this label"), Toast.LENGTH_SHORT).show()
                else onFiles(files)
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
    }

    private fun startBatch(activity: Activity, script: RenderScript, words: List<String>, fmt: BatchFmt, bg: ExportBg?, rotation: List<File>?) {
        val animKind = fmt.anim
        if (animKind == null) { runBatch(activity, script, words, fmt, bg, null, rotation); return }
        val sample = words.firstNotNullOfOrNull { renderWord(activity, script, it) }
        if (sample == null) {
            Toast.makeText(activity, AppLang.t("هیچ‌کدام از واژه‌ها قابل رندر نبود", "None of the words could be rendered"), Toast.LENGTH_LONG).show()
            return
        }
        // برای پیش‌نمایش، عکس اولِ چرخش انتخاب می‌شود (پس از پایان خروجی به حالت قبل برمی‌گردد)
        val orig = SharedBackgrounds.exportSelection(activity)
        if (rotation != null) SharedBackgrounds.selectExportImage(activity, rotation[0])
        val bgRef = BgRef(bg)
        val natural = naturalMs(sample, GlyphAnimStyles.load(activity))
        AnimExportSettings.show(activity, natural, 1f, animHooks(activity, sample, animKind, bgRef, rotation != null), onCancel = { if (rotation != null) SharedBackgrounds.restoreExportSelection(activity, orig) }) { opts ->
            val finalBg = if (allowsBg(animKind)) bgRef.bg else null
            runBatch(activity, script, words, fmt, finalBg, opts, rotation, orig)
        }
    }

    private fun runBatch(
        activity: Activity, script: RenderScript, words: List<String>, fmt: BatchFmt,
        bg: ExportBg?, opts: AnimExportSettings.Opts?, rotation: List<File>? = null,
        originalSelection: Pair<String, String>? = SharedBackgrounds.exportSelection(activity)
    ) {
        val cancelled = AtomicBoolean(false)
        val loading = AlertDialog.Builder(activity)
            .setMessage(AppLang.t("در حال ساخت…", "Creating…"))
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> cancelled.set(true) }
            .create().also { it.show() }
        val style = GlyphAnimStyles.load(activity)
        thread {
            val failedWords = ArrayList<String>()
            val skippedWords = ArrayList<String>()
            var done = 0
            var zipFile: File? = null
            try {
                val dir = File(activity.cacheDir, "glyph_export").apply { mkdirs() }
                val zf = File(dir, "glyph_batch_${System.currentTimeMillis()}.zip")
                zipFile = zf
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zf))).use { z ->
                    for ((i, text) in words.withIndex()) {
                        if (cancelled.get()) break
                        activity.runOnUiThread {
                            loading.setMessage(AppLang.t("در حال ساخت ${i + 1} از ${words.size}:\n$text", "Creating ${i + 1} of ${words.size}:\n$text"))
                        }
                        if (rotation != null) SharedBackgrounds.selectExportImage(activity, rotation[i % rotation.size])
                        val w = renderWord(activity, script, text)
                        if (w == null || w.isEmpty) { skippedWords.add(text); continue }
                        try {
                            if (fmt.svg) {
                                z.putNextEntry(ZipEntry(BatchNames.entryName(i + 1, words.size, text, "svg")))
                                z.write(GlyphExport.svgWhole(w).toByteArray(Charsets.UTF_8)); z.closeEntry()
                            } else {
                                val tag = "b${System.nanoTime()}"
                                val built = if (fmt.static != null) buildStatic(activity, w, fmt.static, bg, dir, tag)
                                else buildAnim(activity, w, fmt.anim!!, bg, opts ?: AnimExportSettings.load(activity), style, false, dir, tag)
                                try {
                                    z.putNextEntry(ZipEntry(BatchNames.entryName(i + 1, words.size, text, built.file.extension)))
                                    built.file.inputStream().use { it.copyTo(z) }
                                    z.closeEntry()
                                } finally { built.file.delete() }
                            }
                            done++
                        } catch (e: OutOfMemoryError) {
                            failedWords.add(text); System.gc()
                        } catch (e: Throwable) {
                            failedWords.add(text)
                        }
                    }
                    if (failedWords.isNotEmpty() || skippedWords.isNotEmpty()) {
                        z.putNextEntry(ZipEntry("report.txt"))
                        val sb = StringBuilder()
                        if (failedWords.isNotEmpty()) sb.append("failed:\n").append(failedWords.joinToString("\n")).append('\n')
                        if (skippedWords.isNotEmpty()) sb.append("not renderable:\n").append(skippedWords.joinToString("\n")).append('\n')
                        z.write(sb.toString().toByteArray(Charsets.UTF_8)); z.closeEntry()
                    }
                }
                activity.runOnUiThread {
                    loading.dismiss()
                    if (done == 0) {
                        Toast.makeText(activity, AppLang.t(
                            if (cancelled.get()) "لغو شد" else "هیچ خروجی‌ای ساخته نشد",
                            if (cancelled.get()) "Cancelled" else "Nothing was created"
                        ), Toast.LENGTH_LONG).show()
                    } else {
                        val bad = failedWords.size + skippedWords.size
                        Toast.makeText(activity, AppLang.t(
                            "$done از ${words.size} واژه ساخته شد" + if (bad > 0) " ($bad مورد ناموفق در report.txt)" else "",
                            "$done of ${words.size} word(s) created" + if (bad > 0) " ($bad failed, see report.txt)" else ""
                        ), Toast.LENGTH_LONG).show()
                        shareFile(activity, zf, "application/zip")
                    }
                }
            } catch (e: Throwable) {
                activity.runOnUiThread { loading.dismiss(); failed(activity, e) }
            } finally {
                if (rotation != null) SharedBackgrounds.restoreExportSelection(activity, originalSelection)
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
