package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.max

/**
 * «ذخیره ثابت» و «ذخیره متحرک» ویرایشگر اصلی؛ همان خروجی‌های «طراحی آزاد» برای متن ویرایشگر.
 *
 * قالب‌هایی که ویرایشگر اصلی از قبل دارد دوباره اینجا نیامده‌اند (PNG ← دکمهٔ «ذخیره عکس»؛ استیکر ثابت WebP ← منوی
 * «ساخت استیکر»؛ PDF / DOCX / QR). پس:
 *  ▪ ثابت: JPEG، WebP، PNG شفاف، PSD لایه‌دار (فتوشاپ)، AI لایه‌دار (ایلستریتور)
 *  ▪ متحرک (با افکت متحرک متن): MP4، GIF، استیکر متحرک (WebP ۵۱۲ شفاف)، WebP متحرک
 */
class TextSaveExport(
    private val activity: AppCompatActivity,
    private val text: () -> String,
    private val typeface: () -> Typeface,
    private val sizePx: () -> Float,
    private val color: () -> Int,
    private val newFile: (prefix: String, ext: String) -> File,
    /** (فایل، نوع MIME، آیا چاپ/اشتراک عکس‌وار نشان داده شود) */
    private val share: (File, String, Boolean) -> Unit,
    /** متن زندهٔ ویرایشگر همراه بلوک‌های قلم/سبک/طراحی (برای خروجیِ دقیقاً مثل طراحی آزاد). */
    private val richSource: (() -> CharSequence)? = null
) {
    private fun rich(): Boolean = richSource?.invoke()?.let { RichTextExport.hasRich(it) } == true

    /** نسخهٔ مستقلِ متن و بلوک‌ها که نخ پس‌زمینه با خیال راحت از آن می‌خواند. */
    private fun richSnapshot(): CharSequence? = richSource?.invoke()?.let { SpannableStringBuilder(it) }

    private enum class Static { JPEG, WEBP, PNG, PSD, AI }

    @Volatile private var working = false
    private var busyDialog: AlertDialog? = null

    private fun toast(msg: String, long: Boolean = false) =
        Toast.makeText(activity, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun hasText(): Boolean {
        if (text().isBlank()) {
            toast(AppLang.t("ابتدا متنی بنویسید", "First write some text"))
            return false
        }
        return true
    }

    private fun begin(msg: String): Boolean {
        if (working) return false
        working = true
        busyDialog = AlertDialog.Builder(activity)
            .setMessage(msg)
            .setView(ProgressBar(activity).apply { isIndeterminate = true })
            .setCancelable(false)
            .showStyled()
        return true
    }

    private fun end() {
        working = false
        try { busyDialog?.dismiss() } catch (_: Exception) { }
        busyDialog = null
    }

    private fun done(file: File, mime: String, printable: Boolean) {
        end()
        if (activity.isFinishing || activity.isDestroyed) return
        toast(AppLang.t("ذخیره شد:\n${file.absolutePath}", "Saved:\n${file.absolutePath}"), long = true)
        share(file, mime, printable)
    }

    private fun failed(e: Throwable) {
        end()
        if (activity.isFinishing || activity.isDestroyed) return
        val msg = if (e is OutOfMemoryError) {
            AppLang.t("حافظه کافی نیست؛ متن کوتاه‌تر یا ساده‌تر را امتحان کنید", "Not enough memory; try shorter or simpler text")
        } else {
            e.message ?: AppLang.t("ذخیره ناموفق بود", "Saving failed")
        }
        toast(msg, long = true)
    }

    // ───────────────────────────── ذخیره ثابت ─────────────────────────────

    fun saveStatic() {
        if (!hasText()) return
        val items = arrayOf(
            "JPEG",
            "WebP",
            AppLang.t("PNG شفاف (بدون پس‌زمینه)", "Transparent PNG (no background)"),
            AppLang.t("PSD — فتوشاپ (لایه‌دار)", "PSD — Photoshop (layered)"),
            AppLang.t("AI — ایلاستریتور (لایه‌دار)", "AI — Illustrator (layered)")
        )
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ذخیره ثابت", "Save static"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> TextExportDialogs.chooseBackground(activity, "export_bg_jpeg") { runStatic(Static.JPEG, it) }
                    1 -> TextExportDialogs.chooseBackground(activity, "export_bg_webp", { runStatic(Static.WEBP, null) }) { runStatic(Static.WEBP, it) }
                    2 -> runStatic(Static.PNG, null)
                    3 -> TextExportDialogs.chooseBackground(activity, "export_bg_psd", { runStatic(Static.PSD, null) }) { runStatic(Static.PSD, it) }
                    else -> TextExportDialogs.chooseBackground(activity, "export_bg_ai", { runStatic(Static.AI, null) }) { runStatic(Static.AI, it) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun runStatic(kind: Static, bg: ExportBg?) {
        if (!begin(AppLang.t("در حال ساخت تصویر…", "Creating the image…"))) return
        val t = text()
        val tf = typeface()
        val px = sizePx()
        val c = color()
        val snap = if (rich()) richSnapshot() else null
        thread {
            var layers: ExportUtils.TextLayers? = null
            try {
                val l = if (snap != null) RichTextExport.renderLayers(activity, snap, tf, px, c, bg)
                else ExportUtils.renderTextLayers(activity, t, tf, px, c, bg)
                layers = l
                val file: File
                val mime: String
                when (kind) {
                    Static.JPEG -> {
                        file = newFile("text_export", "jpg"); mime = "image/jpeg"
                        FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.JPEG)
                    }
                    Static.WEBP -> {
                        file = newFile("text_export", "webp"); mime = "image/webp"
                        FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.WEBP)
                    }
                    Static.PNG -> {
                        file = newFile("text_export_transparent", "png"); mime = "image/png"
                        FreeDesignExporter.saveStatic(l.merged, file, FreeDesignExporter.StaticFormat.PNG)
                    }
                    Static.PSD -> {
                        file = newFile("text_export", "psd"); mime = "application/octet-stream"
                        try {
                            val psd = PsdWriter(l.width, l.height)
                            l.background?.let { psd.addLayer(AppLang.t("پس‌زمینه", "Background"), 0, 0, l.width, l.height, pixels(it), 255, true) }
                            psd.addLayer(AppLang.t("متن", "Text"), 0, 0, l.width, l.height, pixels(l.text), 255, true)
                            BufferedOutputStream(FileOutputStream(file)).use { psd.write(it, pixels(l.merged)) }
                        } catch (e: Throwable) {
                            file.delete(); throw e
                        }
                    }
                    else -> { // Static.AI
                        file = newFile("text_export", "ai"); mime = "application/illustrator"
                        try {
                            // واحد صفحه = پیکسل تصویر (مثل خروجی لایه‌دار طراحی آزاد)
                            val ai = AiPdfWriter(l.width.toFloat(), l.height.toFloat())
                            ai.setTitle(file.nameWithoutExtension)
                            val w = l.width.toFloat()
                            val h = l.height.toFloat()
                            l.background?.let { ai.addImageLayer(AppLang.t("پس‌زمینه", "Background"), 0f, 0f, w, h, l.width, l.height, pixels(it), true) }
                            ai.addImageLayer(AppLang.t("متن", "Text"), 0f, 0f, w, h, l.width, l.height, pixels(l.text), true)
                            BufferedOutputStream(FileOutputStream(file)).use { ai.write(it) }
                        } catch (e: Throwable) {
                            file.delete(); throw e
                        }
                    }
                }
                activity.runOnUiThread { done(file, mime, kind == Static.JPEG || kind == Static.WEBP || kind == Static.PNG) }
            } catch (e: Throwable) {
                activity.runOnUiThread { failed(e) }
            } finally {
                layers?.recycle()
            }
        }
    }

    // ───────────────────────────── ذخیره متحرک ─────────────────────────────

    fun saveAnimated() {
        if (!hasText()) return
        // متنِ دارای بلوکِ قلم/سبک/طراحی: خود بلوک‌ها متحرک‌اند؛ افکتِ جداگانه لازم نیست
        if (rich()) { chooseAnimFormat(null); return }
        val prefs = activity.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        TextEffectPickerDialog.show(
            activity,
            TextEffectCatalog.fromName(prefs.getString("save_anim_fx", null)),
            text(), typeface(), color(), false
        ) { fx, _ ->
            if (!TextFxMotion.isMotion(fx)) {
                toast(AppLang.t("برای خروجی متحرک یک افکتِ دارای حرکت انتخاب کنید", "For animated output, choose an effect that moves"))
                return@show
            }
            prefs.edit().putString("save_anim_fx", fx.name).apply()
            chooseAnimFormat(fx)
        }
    }

    private fun chooseAnimFormat(fx: SubtitleEffect?) {
        val baseItems = arrayOf(
            AppLang.t("فیلم MP4", "MP4 video"),
            AppLang.t("گیف GIF", "GIF"),
            AppLang.t("استیکر متحرک (WebP ۵۱۲ شفاف)", "Animated sticker (WebP 512 transparent)"),
            AppLang.t("WebP متحرک", "Animated WebP")
        )
        // «فقط صدا» وقتی متن بلوک قلم/طراحی دارد
        val items = if (rich()) baseItems + AppLang.t("فقط صدای قلم‌ها (M4A)", "Pen sounds only (M4A)") else baseItems
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ذخیره متحرک", "Save animated"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> TextExportDialogs.chooseBackground(activity, "anim_bg_mp4") { runAnim(fx, FreeDesignExporter.AnimFormat.MP4, it) }
                    1 -> TextExportDialogs.chooseBackground(activity, "anim_bg_gif") { runAnim(fx, FreeDesignExporter.AnimFormat.GIF, it) }
                    2 -> runAnim(fx, FreeDesignExporter.AnimFormat.STICKER, null)
                    4 -> runSoundOnly()
                    else -> TextExportDialogs.chooseBackground(activity, "anim_bg_webp", { runAnim(fx, FreeDesignExporter.AnimFormat.WEBP, null) }) {
                        runAnim(fx, FreeDesignExporter.AnimFormat.WEBP, it)
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** فقط ترک صدای قلم‌های متن (M4A)؛ برای وقتی که خروجی ویدیو نمی‌خواهید یا GIF/WebP می‌گیرید. */
    private fun runSoundOnly() {
        val snap = richSnapshot()
        val ev = if (snap == null) emptyList() else PenSoundMixer.eventsForRichText(activity, snap, 3000L)
        if (!PenSoundMixer.hasAnySound(activity, ev)) {
            toast(AppLang.t("قلم‌ها یا طراحی‌های این متن صدایی ندارند", "The pens or designs in this text have no sound"), long = true)
            return
        }
        val total = maxOf(1500L, ev.maxOf { it.startMs + it.durationMs }).coerceAtMost(30_000L)
        if (!begin(AppLang.t("در حال ساخت فایل صدا…", "Creating the sound file…"))) return
        thread {
            try {
                val file = newFile("text_sound", "m4a")
                val ok = PenSoundMixer.exportAudioOnly(activity, ev, total, file)
                activity.runOnUiThread {
                    if (ok) done(file, "audio/mp4", false)
                    else failed(IllegalStateException(AppLang.t("ساخت فایل صدا ناموفق بود", "Creating the sound file failed")))
                }
            } catch (e: Throwable) {
                activity.runOnUiThread { failed(e) }
            }
        }
    }

    private fun runAnim(fx: SubtitleEffect?, kind: FreeDesignExporter.AnimFormat, bg: ExportBg?) {
        if (!begin(AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…"))) return
        val t = text()
        val tf = typeface()
        val px = sizePx()
        val c = color()
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val snap = if (fx == null) richSnapshot() else null
        thread {
            val frames = ArrayList<Bitmap>()
            var use: List<Bitmap> = frames
            try {
                if (fx == null) RichTextExport.renderFrames(activity, frames, snap ?: t, tf, px, c, bg, sticker, FPS)
                else renderFrames(frames, t, tf, px, c, fx, bg, sticker)
                use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames
                val (ext, mime) = when (kind) {
                    FreeDesignExporter.AnimFormat.MP4 -> "mp4" to "video/mp4"
                    FreeDesignExporter.AnimFormat.GIF -> "gif" to "image/gif"
                    else -> "webp" to "image/webp"
                }
                val file = newFile(if (sticker) "text_sticker_anim" else "text_anim", ext)
                if (kind == FreeDesignExporter.AnimFormat.GIF) {
                    try {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, FPS, file, kind)
                    } catch (_: Exception) {
                        FreeDesignExporter.saveAnimatedGif(use, FPS, file)
                    }
                } else {
                    FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, FPS, file, kind)
                }
                // صدای قلم‌ها روی ویدیوی MP4 (فقط متنِ دارای بلوک قلم/طراحی)
                if (kind == FreeDesignExporter.AnimFormat.MP4 && fx == null && snap != null) {
                    try {
                        val totalMs = use.size * 1000L / FPS
                        val ev = PenSoundMixer.eventsForRichText(activity, snap, totalMs)
                        if (ev.isNotEmpty()) PenSoundMixer.muxIntoVideo(activity, file, ev, totalMs)
                    } catch (_: Throwable) {}
                }
                activity.runOnUiThread { done(file, mime, false) }
            } catch (e: Throwable) {
                activity.runOnUiThread { failed(e) }
            } finally {
                frames.forEach { if (!it.isRecycled) it.recycle() }
                if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    /**
     * فریم‌های ورود افکت را در [out] می‌ریزد. متن با همان چیدمان «ذخیره عکس» (پس‌زمینه‌دار) یا چسبیده به متن (شفاف)
     * کشیده می‌شود؛ عرض خروجی حداکثر ۷۲۰ پیکسل (استیکر ۱۰۲۴) و ابعاد زوج است (لازم MP4).
     */
    private fun renderFrames(out: MutableList<Bitmap>, text: String, tf: Typeface, sizePx: Float, color: Int, fx: SubtitleEffect, bg: ExportBg?, sticker: Boolean) {
        val ink = if (bg != null) ExportBackgrounds.inkFor(bg, color) else color
        val paint = ExportUtils.buildTextPaint(tf, sizePx).apply {
            this.color = ink
            letterSpacing = TextFxStatic.extraLetterSpacing(fx)
        }
        val safe = if (text.isEmpty()) " " else text
        // جای کافی برای افکت‌هایی که بیرون از کادر متن می‌کشند (چکیدن، پرتاب، …)
        val pad = (sizePx * TextFxStatic.overflow(fx)).toInt().coerceIn(24, 600)
        val ins = bg?.let { ExportBackgrounds.insets(it, ExportUtils.PAGE_WIDTH) }

        val layout: StaticLayout
        val baseW: Int
        val baseH: Int
        val left: Float
        val top: Float
        if (ins == null) {
            val maxW = ExportUtils.PAGE_WIDTH - 160
            val wide = ExportUtils.buildStaticLayout(safe, paint, maxW)
            var tw = 1f
            for (i in 0 until wide.lineCount) tw = max(tw, wide.getLineWidth(i))
            layout = ExportUtils.buildStaticLayout(safe, paint, (ceil(tw.toDouble()).toInt() + 4).coerceIn(1, maxW))
            baseW = layout.width + pad * 2
            baseH = layout.height + pad * 2
            left = pad.toFloat()
            top = pad.toFloat()
        } else {
            layout = ExportUtils.buildStaticLayout(safe, paint, ExportUtils.PAGE_WIDTH - ins.side * 2)
            baseW = ExportUtils.PAGE_WIDTH
            var h = layout.height + ins.top + ins.bottom + pad
            if (bg != ExportBg.WHITE) h = max(h, (ExportUtils.PAGE_WIDTH * 0.62f).toInt())
            baseH = h
            left = ins.side.toFloat()
            top = ins.top + max(0f, (baseH - ins.top - ins.bottom - layout.height) / 2f)
        }

        val k = minOf(1f, (if (sticker) 1024f else 720f) / baseW)
        val rw = (baseW * k).toInt().and(1.inv()).coerceAtLeast(2)
        val rh = (baseH * k).toInt().and(1.inv()).coerceAtLeast(2)
        val sx = rw / baseW.toFloat()
        val sy = rh / baseH.toFloat()

        // پس‌زمینهٔ تزئینی گران است؛ یک بار کشیده و در هر فریم کپی می‌شود
        val back: Bitmap? = if (bg == null) null else Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888).also {
            val bc = Canvas(it)
            bc.scale(sx, sy)
            ExportBackgrounds.draw(activity, bc, baseW, baseH, bg)
        }
        try {
            val duration = TextFxMotion.exportDurationMs(fx).coerceAtLeast(600L)
            val byTime = (duration / 1000f * FPS).toInt().coerceIn(8, if (sticker) 48 else 96)
            val byMem = (120_000_000L / (rw.toLong() * rh * 4)).toInt().coerceAtLeast(8)
            val count = minOf(byTime, byMem)
            for (i in 0 until count) {
                val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                out.add(bmp)
                val cv = Canvas(bmp)
                if (back != null) cv.drawBitmap(back, 0f, 0f, null)
                cv.scale(sx, sy)
                cv.translate(left, top)
                TextFxStatic.draw(cv, layout, fx, ink, sizePx, 0, i * duration / (count - 1), false)
            }
        } finally {
            back?.recycle()
        }
    }

    private companion object {
        const val FPS = 12
    }
}
