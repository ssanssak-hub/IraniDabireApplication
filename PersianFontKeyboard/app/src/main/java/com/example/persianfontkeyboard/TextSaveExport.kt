package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import com.arthenica.ffmpegkit.FFmpegKit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import android.text.Spanned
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
import kotlin.math.min

/**
 * «ذخیره ثابت» و «ذخیره متحرک» ویرایشگر اصلی؛ همان خروجی‌های «طراحی آزاد» برای متن ویرایشگر.
 *
 * قالب‌هایی که ویرایشگر اصلی از قبل دارد دوباره اینجا نیامده‌اند (PNG ← دکمهٔ «ذخیره عکس»؛ استیکر ثابت WebP ← منوی
 * «ساخت استیکر»؛ PDF / DOCX / QR). پس:
 *  ▪ ثابت: JPEG، WebP، PNG شفاف، PSD لایه‌دار (فتوشاپ)، AI لایه‌دار (ایلستریتور)
 *  ▪ متحرک (با افکت متحرک متن): MP4، GIF، استیکر متحرک (WebP ۵۱۲ شفاف)، WebP متحرک، APNG متحرک (شفاف)،
 *    MP4 با موسیقی پس‌زمینه، «فقط صدا» و (برای متنِ دارای صدا) پرسشِ چهارگزینه‌ایِ صدا برای GIF/WebP/APNG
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
    private val richSource: (() -> CharSequence)? = null,
    /** اشتراک چند فایل با هم (فیلم/تصویر متحرک + فایل صدای جدا)؛ null = فقط فایل اصلی. */
    private val shareMany: ((List<File>) -> Unit)? = null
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

    @Volatile private var cancelled = false
    @Volatile private var progressProbe: (() -> Int)? = null
    private val ui = Handler(Looper.getMainLooper())
    private var poll: Runnable? = null

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density + 0.5f).toInt()

    /** [cancelable]: دکمهٔ «لغو» و شمارندهٔ فریم‌های ساخته‌شده (برای خروجی‌های متحرک). */
    private fun begin(msg: String, cancelable: Boolean = false): Boolean {
        if (working) return false
        working = true
        cancelled = false
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        box.addView(ProgressBar(activity).apply { isIndeterminate = true })
        val info = TextView(activity).apply { textSize = 12f; gravity = Gravity.CENTER }
        if (cancelable) box.addView(info)
        val b = AlertDialog.Builder(activity).setMessage(msg).setView(box).setCancelable(false)
        if (cancelable) {
            b.setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ ->
                cancelled = true
                try { FFmpegKit.cancel() } catch (_: Throwable) { }
            }
        }
        busyDialog = b.showStyled()
        if (cancelable) {
            val r = object : Runnable {
                override fun run() {
                    val n = progressProbe?.invoke() ?: 0
                    if (n > 0) info.text = AppLang.t("فریم‌های ساخته‌شده: $n", "Frames created: $n")
                    ui.postDelayed(this, 250L)
                }
            }
            poll = r
            ui.postDelayed(r, 250L)
        }
        return true
    }

    private fun checkCancel() {
        if (cancelled) throw java.util.concurrent.CancellationException()
    }

    private fun end() {
        working = false
        poll?.let { ui.removeCallbacks(it) }
        poll = null
        progressProbe = null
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
        val wasCancelled = cancelled || e is java.util.concurrent.CancellationException
        end()
        if (activity.isFinishing || activity.isDestroyed) return
        if (wasCancelled) {
            toast(AppLang.t("ساخت فایل لغو شد", "File creation was cancelled"))
            return
        }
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
        // هر ردیف: عنوان + کاری که انجام می‌دهد (همان فهرستِ «ذخیره متحرک» طراحی آزاد)
        val rows = ArrayList<Pair<String, () -> Unit>>()
        fun row(title: String, action: () -> Unit) { rows.add(title to action) }
        row(AppLang.t("فیلم MP4", "MP4 video")) {
            TextExportDialogs.chooseBackground(activity, "anim_bg_mp4") { runAnim(fx, FreeDesignExporter.AnimFormat.MP4, it) }
        }
        row(AppLang.t("گیف GIF", "GIF")) {
            TextExportDialogs.chooseBackground(activity, "anim_bg_gif") { askSoundThenRun(fx, FreeDesignExporter.AnimFormat.GIF, it) }
        }
        row(AppLang.t("استیکر متحرک (WebP ۵۱۲ شفاف)", "Animated sticker (WebP 512 transparent)")) {
            runAnim(fx, FreeDesignExporter.AnimFormat.STICKER, null)
        }
        row(AppLang.t("WebP متحرک", "Animated WebP")) {
            TextExportDialogs.chooseBackground(activity, "anim_bg_webp", { askSoundThenRun(fx, FreeDesignExporter.AnimFormat.WEBP, null) }) {
                askSoundThenRun(fx, FreeDesignExporter.AnimFormat.WEBP, it)
            }
        }
        row(AppLang.t("APNG متحرک (شفاف، بدون افت کیفیت)", "Animated APNG (transparent, lossless)")) {
            askSoundThenRun(fx, FreeDesignExporter.AnimFormat.APNG, null)
        }
        // «فقط صدا» وقتی متن بلوک قلم/طراحی دارد
        if (rich()) {
            row(AppLang.t("فقط صدای قلم‌ها (M4A)", "Pen sounds only (M4A)")) { runSoundOnly() }
        }
        row(AppLang.t("🎵 فیلم MP4 با موسیقی پس‌زمینه…", "🎵 MP4 video with background music…")) {
            PenSoundExportUi.showMusicDialog(activity) { music ->
                TextExportDialogs.chooseBackground(activity, "anim_bg_mp4") { runAnim(fx, FreeDesignExporter.AnimFormat.MP4, it, music = music) }
            }
        }
        row(AppLang.t("🗣 خوانش کل متن + فیلم MP4…", "🗣 Narrate the whole text + MP4…")) {
            TextNarrationDialog.show(activity, text(), null) { n ->
                if (n != null) {
                    TextExportDialogs.chooseBackground(activity, "anim_bg_mp4") { runAnim(fx, FreeDesignExporter.AnimFormat.MP4, it, narration = n) }
                }
            }
        }
        row(AppLang.t("🗂 ذخیرهٔ فریم‌ها (ZIP از PNG)", "🗂 Save frames (ZIP of PNGs)")) {
            TextExportDialogs.chooseBackground(activity, "anim_bg_frames", { runFramesZip(fx, null) }) { runFramesZip(fx, it) }
        }
        row(AppLang.t("🔊 تنظیمات صدای قلم‌ها (دوباره بپرس…)", "🔊 Pen sound settings (ask again…)")) {
            PenSoundDialog.showSettings(activity)
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ذخیره متحرک", "Save animated"))
            .setItems(rows.map { it.first }.toTypedArray()) { _, which -> rows[which].second() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /**
     * GIF/WebP/APNG صدا ندارند. اگر متن صدا دارد (صدای قلم یا خوانش)، مثل طراحی آزاد چهار راه پیشنهاد می‌شود:
     * MP4 صدادار، همان فرمت بی‌صدا، همان فرمت + فایل صدای جدا، یا MP4 بی‌صدا + فایل صدای جدا.
     * انتخاب را می‌شود یادآوری کرد (همان تنظیمِ طراحی آزاد؛ «دوباره بپرس» در تنظیمات صدای قلم‌ها).
     */
    private fun askSoundThenRun(fx: SubtitleEffect?, kind: FreeDesignExporter.AnimFormat, bg: ExportBg?) {
        val snap = if (fx == null) richSnapshot() else null
        val ev = if (snap == null) emptyList() else PenSoundMixer.eventsForRichText(activity, snap, 3000L)
        if (!AnimSoundPlan.needsAsk(false, PenSoundMixer.hasAnySound(activity, ev))) {
            runAnim(fx, kind, bg)
            return
        }
        // خروجی‌های MP4 پس‌زمینهٔ شفاف ندارند؛ اگر پس‌زمینه «شفاف» انتخاب شده بود برای MP4 یک پس‌زمینه می‌پرسیم
        fun runMp4(silent: Boolean, alsoSoundFile: Boolean) {
            if (bg != null) {
                runAnim(fx, FreeDesignExporter.AnimFormat.MP4, bg, silent = silent, alsoSoundFile = alsoSoundFile)
            } else {
                TextExportDialogs.chooseBackground(activity, "anim_bg_mp4") {
                    runAnim(fx, FreeDesignExporter.AnimFormat.MP4, it, silent = silent, alsoSoundFile = alsoSoundFile)
                }
            }
        }
        fun run(choice: Int) {
            val plan = AnimSoundPlan.plan(choice)
            if (plan.toMp4) runMp4(plan.silent, plan.alsoSoundFile)
            else runAnim(fx, kind, bg, alsoSoundFile = plan.alsoSoundFile)
        }
        val saved = PenSoundStore.animSoundChoice(activity)
        if (AnimSoundPlan.isRemembered(saved)) { run(saved); return }
        val name = when (kind) {
            FreeDesignExporter.AnimFormat.GIF -> "GIF"
            FreeDesignExporter.AnimFormat.APNG -> "APNG"
            else -> "WebP"
        }
        PenSoundExportUi.askAnimSound(activity, name) { choice, remember ->
            if (remember) PenSoundStore.setAnimSoundChoice(activity, choice)
            run(choice)
        }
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

    /** پایان (میلی‌ثانیه) آخرین «خوانش متن» بلوک‌های قلم؛ ۰ اگر خوانشی نباشد. */
    private fun narrationEndMs(source: CharSequence?): Long {
        if (source !is Spanned) return 0L
        var end = 0L
        for (s in source.getSpans(0, source.length, BrushTextBlockSpan::class.java)) {
            val n = s.obj.narration ?: continue
            end = maxOf(end, n.endMs)
        }
        return end.coerceAtMost(MAX_SOUND_MS)
    }

    // ───────────── پنجرهٔ تنظیمات خروجی متحرک: پیش‌نمایش، فریم‌ریت و تخمین حجم/زمان ─────────────

    private fun estimateDurationMs(fx: SubtitleEffect?, snap: CharSequence?): Long {
        var d = 0L
        if (fx != null) d = TextFxMotion.exportDurationMs(fx)
        else if (snap is Spanned) {
            for (s in snap.getSpans(0, snap.length, BrushTextBlockSpan::class.java)) d = maxOf(d, s.exportDurationMs())
            for (s in snap.getSpans(0, snap.length, DesignBlockSpan::class.java)) d = maxOf(d, s.exportDurationMs())
        }
        return d.coerceAtLeast(1200L)
    }

    /** تخمینِ تقریبی: (تعداد فریم، ثانیه، مگابایت). */
    private fun estimate(kind: String, naturalMs: Long, o: AnimExportSettings.Opts): Triple<Int, Float, Float> {
        val sticker = kind == "STICKER"
        val plan = AnimExportSettings.plan(o, naturalMs, 1f, ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_WIDTH, if (sticker) 1024 else 720, sticker)
        val frames = plan.count + plan.holdFrames
        val perFrameKb = when (kind) {
            "APNG", "ZIP" -> 90f
            "GIF" -> 18f
            "WEBP" -> 14f
            "STICKER" -> 10f
            else -> 12f
        }
        return Triple(frames, frames / plan.fps.toFloat(), frames * perFrameKb / 1024f)
    }

    /**
     * پیش از ساخت: پیش‌نمایش، انتخاب فریم‌ریت (سبک ۸ / معمولی ۱۲ / روان ۲۴) و تخمین حجم و زمان.
     * [kind] یکی از MP4، GIF، WEBP، APNG، STICKER، ZIP.
     */
    private fun showAnimOptions(fx: SubtitleEffect?, kind: String, bg: ExportBg?, onGo: (fps: Int) -> Unit) {
        if (working) return
        val snap = if (fx == null) richSnapshot() else null
        val dur = estimateDurationMs(fx, snap)
        val t = text(); val tf = typeface(); val px = sizePx(); val c = color()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        val preview = ImageView(activity).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0x22888888)
        }
        // با افکت: پیش‌نمایش پخش‌شونده در پنجرهٔ مشترک است؛ بدون افکت (متن غنی): پیش‌نمایش ثابت
        if (fx == null) box.addView(preview, LinearLayout.LayoutParams(-1, dp(150)))
        val info = TextView(activity).apply { textSize = 12f; setPadding(0, dp(8), 0, dp(4)) }
        var readOpts: () -> AnimExportSettings.Opts = { AnimExportSettings.load(activity) }
        fun refreshInfo() {
            val (n, sec, mb) = estimate(kind, dur, readOpts())
            val warn = if (mb > 20f) AppLang.t("\nحجم زیاد است؛ نرخ فریم را کمتر کنید.", "\nThis is large; lower the frame rate.") else ""
            info.text = AppLang.t(
                "≈ $n فریم · ≈ ${"%.1f".format(sec)} ثانیه · ≈ ${"%.1f".format(mb)} مگابایت (تخمینی)$warn",
                "≈ $n frames · ≈ ${"%.1f".format(sec)} s · ≈ ${"%.1f".format(mb)} MB (estimate)$warn"
            )
        }
        val sticker0 = kind == "STICKER"
        val (fields, reader) = AnimExportSettings.buildFields(
            activity, dur, 1f,
            AnimExportSettings.Hooks(
                sizing = AnimExportSettings.Sizing(ExportUtils.PAGE_WIDTH, ExportUtils.PAGE_WIDTH, if (sticker0) 1024 else 720, sticker0),
                preview = if (fx != null) ({ p: Float, side: Int ->
                    val tmp = ArrayList<Bitmap>(1)
                    renderFrames(tmp, t, tf, px, c, fx, bg, sticker0, FPS, side, p)
                    tmp.firstOrNull()
                }) else null
            )
        ) { refreshInfo() }
        readOpts = reader
        box.addView(info)
        box.addView(fields, LinearLayout.LayoutParams(-1, -2))
        refreshInfo()
        val scroll = android.widget.ScrollView(activity).apply { addView(box) }

        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات خروجی متحرک", "Animated output options"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("ساخت", "Create")) { _, _ ->
                val o = readOpts()
                AnimExportSettings.save(activity, o)
                onGo(o.fps)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
        // پیش‌نمایشِ ثابت (همان رندر «ذخیره ثابت») روی نخ پس‌زمینه
        if (fx == null) thread {
            var layers: ExportUtils.TextLayers? = null
            try {
                val l = if (snap != null) RichTextExport.renderLayers(activity, snap, tf, px, c, bg)
                else ExportUtils.renderTextLayers(activity, t, tf, px, c, bg)
                layers = l
                val k = minOf(1f, 480f / max(l.merged.width, l.merged.height))
                val small = if (k >= 1f) l.merged.copy(Bitmap.Config.ARGB_8888, false)
                else Bitmap.createScaledBitmap(l.merged, (l.merged.width * k).toInt().coerceAtLeast(1), (l.merged.height * k).toInt().coerceAtLeast(1), true)
                activity.runOnUiThread {
                    if (small != null && dlg.isShowing) preview.setImageBitmap(small)
                }
            } catch (_: Throwable) {
            } finally {
                layers?.recycle()
            }
        }
    }

    /**
     * @param music موسیقی پس‌زمینهٔ فیلم MP4 (null = بدون موسیقی)
     * @param silent MP4 بی‌صدا (بدون صدای قلم و موسیقی)
     * @param alsoSoundFile کنار خروجی، فایل صدای جدا (M4A) هم ساخته شود
     * @param narration خوانشِ کل متن (فقط MP4)؛ هم‌زمان با شروع فیلم پخش می‌شود
     */
    private fun runAnim(
        fx: SubtitleEffect?,
        kind: FreeDesignExporter.AnimFormat,
        bg: ExportBg?,
        music: PenMusic? = null,
        silent: Boolean = false,
        alsoSoundFile: Boolean = false,
        narration: TextNarration? = null
    ) {
        showAnimOptions(fx, kind.name, bg) { fps ->
            runAnimNow(fx, kind, bg, fps, music, silent, alsoSoundFile, narration)
        }
    }

    /** فریم‌های متحرک را (با ریزهٔ افکت یا بلوک‌ها) در [frames] می‌ریزد. */
    private fun renderAnimFrames(
        frames: MutableList<Bitmap>, fx: SubtitleEffect?, snap: CharSequence?,
        t: String, tf: Typeface, px: Float, c: Int, bg: ExportBg?, sticker: Boolean, fps: Int
    ) {
        if (fx == null) RichTextExport.renderFrames(activity, frames, snap ?: t, tf, px, c, bg, sticker, fps)
        else renderFrames(frames, t, tf, px, c, fx, bg, sticker, fps)
    }

    private fun runAnimNow(
        fx: SubtitleEffect?,
        kind: FreeDesignExporter.AnimFormat,
        bg: ExportBg?,
        fps: Int,
        music: PenMusic?,
        silent: Boolean,
        alsoSoundFile: Boolean,
        narration: TextNarration?
    ) {
        if (!begin(AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…"), cancelable = true)) return
        val t = text()
        val tf = typeface()
        val px = sizePx()
        val c = color()
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val apng = kind == FreeDesignExporter.AnimFormat.APNG
        val snap = if (fx == null) richSnapshot() else null
        val extraEv = narration?.let {
            listOf(PenSoundEvent(PenSoundStore.NARRATION_ID, it.offsetMs.coerceAtLeast(0L), it.durationMs, narration = it.file, volume = it.volume))
        } ?: emptyList()
        thread {
            val frames = ArrayList<Bitmap>()
            progressProbe = { frames.size }
            var use: List<Bitmap> = frames
            try {
                renderAnimFrames(frames, fx, snap, t, tf, px, c, bg, sticker, fps)
                checkCancel()
                use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames
                // خوانشِ بلندتر از انیمیشن: آخرین فریم تکرار می‌شود تا فیلم صدادار خوانش را کامل داشته باشد
                val withSound = kind == FreeDesignExporter.AnimFormat.MP4 && !silent
                val narrEnd = maxOf(narrationEndMs(snap), (narration?.endMs ?: 0L).coerceAtMost(MAX_SOUND_MS))
                if (withSound && narrEnd > use.size * 1000L / fps && use.isNotEmpty()) {
                    val want = (narrEnd * fps / 1000L).toInt().coerceAtMost(fps * 30)
                    if (want > use.size) {
                        val padded = ArrayList<Bitmap>(want)
                        padded.addAll(use)
                        val last = use.last()
                        while (padded.size < want) padded.add(last)
                        use = padded
                    }
                }
                val (ext, mime) = when (kind) {
                    FreeDesignExporter.AnimFormat.MP4 -> "mp4" to "video/mp4"
                    FreeDesignExporter.AnimFormat.GIF -> "gif" to "image/gif"
                    FreeDesignExporter.AnimFormat.APNG -> "png" to "image/png"
                    else -> "webp" to "image/webp"
                }
                val file = newFile(if (sticker) "text_sticker_anim" else "text_anim", ext)
                if (apng) {
                    // APNG: شفاف و بدون افت کیفیت (مثل طراحی آزاد؛ بدون وابستگی به FFmpeg)
                    FreeDesignExporter.saveAnimatedApng(use, fps, file)
                } else if (kind == FreeDesignExporter.AnimFormat.GIF) {
                    try {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, fps, file, kind)
                    } catch (e: Exception) {
                        checkCancel()
                        FreeDesignExporter.saveAnimatedGif(use, fps, file)
                    }
                } else {
                    FreeDesignExporter.saveAnimatedWithFfmpeg(activity, use, fps, file, kind)
                }
                checkCancel()
                // صدای قلم‌ها/خوانش (متنِ دارای بلوک قلم/طراحی) و موسیقی روی ویدیوی MP4
                val videoMs = use.size * 1000L / fps
                if (withSound) {
                    try {
                        val ev = (if (fx == null && snap != null) PenSoundMixer.eventsForRichText(activity, snap, videoMs) else emptyList()) + extraEv
                        if (ev.isNotEmpty() || music != null) PenSoundMixer.muxIntoVideo(activity, file, ev, videoMs, music)
                    } catch (_: Throwable) {}
                }
                // فایل صدای جدا برای GIF/WebP/APNG یا MP4 بی‌صدا
                var soundFile: File? = null
                if (alsoSoundFile && (snap != null || extraEv.isNotEmpty())) {
                    try {
                        val soundMs = maxOf(videoMs, narrEnd)
                        val ev = (if (snap != null) PenSoundMixer.eventsForRichText(activity, snap, soundMs) else emptyList()) + extraEv
                        if (ev.isNotEmpty()) {
                            val sf = newFile("text_anim_sound", "m4a")
                            if (PenSoundMixer.exportAudioOnly(activity, ev, soundMs, sf)) soundFile = sf
                        }
                    } catch (_: Throwable) {}
                }
                checkCancel()
                val extra = soundFile
                activity.runOnUiThread {
                    val many = shareMany
                    if (extra != null && many != null) {
                        // فایل اصلی و فایل صدای جدا با هم به اشتراک گذاشته می‌شوند
                        end()
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            toast(AppLang.t("ذخیره شد:\n${file.absolutePath}\n${extra.absolutePath}", "Saved:\n${file.absolutePath}\n${extra.absolutePath}"), long = true)
                            many(listOf(file, extra))
                        }
                    } else {
                        done(file, mime, false)
                        if (extra != null && !activity.isFinishing && !activity.isDestroyed) {
                            toast(AppLang.t("فایل صدای جدا هم ذخیره شد: ${extra.name}", "The separate sound file was saved too: ${extra.name}"), long = true)
                        }
                    }
                }
            } catch (e: Throwable) {
                activity.runOnUiThread { failed(e) }
            } finally {
                frames.forEach { if (!it.isRecycled) it.recycle() }
                if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    /** ذخیرهٔ فریم‌ها: یک ZIP از PNGهای شماره‌دار (برای ادیتور ویدیو یا بازی). */
    private fun runFramesZip(fx: SubtitleEffect?, bg: ExportBg?) {
        showAnimOptions(fx, "ZIP", bg) { fps ->
            if (!begin(AppLang.t("در حال ساخت فریم‌ها…", "Creating the frames…"), cancelable = true)) return@showAnimOptions
            val t = text(); val tf = typeface(); val px = sizePx(); val c = color()
            val snap = if (fx == null) richSnapshot() else null
            thread {
                val frames = ArrayList<Bitmap>()
                progressProbe = { frames.size }
                try {
                    renderAnimFrames(frames, fx, snap, t, tf, px, c, bg, false, fps)
                    checkCancel()
                    val file = newFile("text_frames", "zip")
                    try {
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(file))).use { z ->
                            z.putNextEntry(ZipEntry("info.txt"))
                            z.write("fps=$fps\nframes=${frames.size}\n".toByteArray(Charsets.UTF_8))
                            z.closeEntry()
                            frames.forEachIndexed { i, b ->
                                checkCancel()
                                z.putNextEntry(ZipEntry("frame_%04d.png".format(i)))
                                if (!b.compress(Bitmap.CompressFormat.PNG, 100, z)) throw IllegalStateException(AppLang.t("فشرده‌سازی تصویر ناموفق بود", "Compressing the image failed"))
                                z.closeEntry()
                            }
                        }
                    } catch (e: Throwable) {
                        file.delete(); throw e
                    }
                    activity.runOnUiThread { done(file, "application/zip", false) }
                } catch (e: Throwable) {
                    activity.runOnUiThread { failed(e) }
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }
    }

    /**
     * فریم‌های ورود افکت را در [out] می‌ریزد. متن با همان چیدمان «ذخیره عکس» (پس‌زمینه‌دار) یا چسبیده به متن (شفاف)
     * کشیده می‌شود؛ عرض خروجی حداکثر ۷۲۰ پیکسل (استیکر ۱۰۲۴) و ابعاد زوج است (لازم MP4).
     */
    private fun renderFrames(out: MutableList<Bitmap>, text: String, tf: Typeface, sizePx: Float, color: Int, fx: SubtitleEffect, bg: ExportBg?, sticker: Boolean, fps: Int, previewSide: Int = 0, previewProgress: Float = -1f) {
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

        val duration = TextFxMotion.exportDurationMs(fx).coerceAtLeast(600L)
        if (previewProgress >= 0f) {
            // حالت پیش‌نمایش: فقط یک فریم کوچک در لحظهٔ دلخواه
            val k = min(1f, previewSide / max(baseW, baseH).toFloat())
            val pb = Bitmap.createBitmap(max(2, (baseW * k).toInt()), max(2, (baseH * k).toInt()), Bitmap.Config.ARGB_8888)
            val pc = Canvas(pb)
            pc.scale(k, k)
            if (bg != null) ExportBackgrounds.draw(activity, pc, baseW, baseH, bg)
            ExportSignature.draw(activity, pc, baseW, baseH, previewProgress)
            pc.translate(left, top)
            TextFxStatic.draw(pc, layout, fx, ink, sizePx, 0, (previewProgress * duration).toLong(), false)
            out.add(pb)
            return
        }
        val plan = AnimExportSettings.plan(
            AnimExportSettings.load(activity).copy(fps = fps), duration, 1f, baseW, baseH, if (sticker) 1024 else 720, sticker
        )
        val rw = plan.width
        val rh = plan.height
        val sx = rw / baseW.toFloat()
        val sy = rh / baseH.toFloat()

        // پس‌زمینهٔ تزئینی گران است؛ یک بار کشیده و در هر فریم کپی می‌شود
        val back: Bitmap? = if (bg == null) null else Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888).also {
            val bc = Canvas(it)
            bc.scale(sx, sy)
            ExportBackgrounds.draw(activity, bc, baseW, baseH, bg)
        }
        try {
            val count = plan.count
            for (i in 0 until count) {
                val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                out.add(bmp)
                val cv = Canvas(bmp)
                if (back != null) cv.drawBitmap(back, 0f, 0f, null)
                cv.scale(sx, sy)
                ExportSignature.draw(activity, cv, baseW, baseH, i.toFloat() / maxOf(1, plan.count - 1))
                cv.translate(left, top)
                TextFxStatic.draw(cv, layout, fx, ink, sizePx, 0, plan.timeAt(i), false)
            }
            if (out.isNotEmpty()) repeat(plan.holdFrames) { out.add(out.last()) }
        } finally {
            back?.recycle()
        }
    }

    private companion object {
        const val FPS = 12
        /** سقف طول صدا/خوانشِ ماندگار در فیلم (مثل سقف «فقط صدا»). */
        const val MAX_SOUND_MS = 30_000L
    }
}
