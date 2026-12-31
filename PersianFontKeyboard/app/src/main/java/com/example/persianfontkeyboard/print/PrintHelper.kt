package com.example.persianfontkeyboard.print

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.graphics.Typeface
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.FontManager
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * نقطهٔ ورود ساده‌ی «سامانه چاپگری» برای همهٔ بخش‌های برنامه.
 * از هر جای برنامه (PDF، عکس، متن …) فقط یکی از توابع این شیء را صدا بزنید.
 */
object PrintHelper {

    const val EXTRA_PDF = "print_pdf_uri"
    const val EXTRA_IMAGES = "print_image_uris"
    const val EXTRA_TEXT = "print_text"
    const val EXTRA_TITLE = "print_title"
    const val EXTRA_KIND = "print_kind"
    const val EXTRA_MODEL = "print_model_path"
    const val EXTRA_LASER_IMAGE = "print_laser_image"
    const val EXTRA_LASER_PDF = "print_laser_pdf"
    const val EXTRA_LASER_FILE = "print_laser_file"
    const val EXTRA_LASER_MODEL = "print_laser_model"
    const val EXTRA_LASER_TEXT = "print_laser_text"

    // ---------------- ساخت ویژگی‌های چاپ ----------------

    fun attributes2D(s: PrintSettings, firstAspect: Float): PrintAttributes {
        val landscape = when (s.orientation) {
            OrientationMode.PORTRAIT -> false
            OrientationMode.LANDSCAPE -> true
            OrientationMode.AUTO -> when {
                s.layout == SheetLayout.BOOKLET || s.layout == SheetLayout.UP2 -> true
                s.posterCols * s.posterRows > 1 || s.layout == SheetLayout.FIXED -> false
                else -> firstAspect > 1.02f
            }
        }
        val mono = s.colorMode == ColorMode.GRAY || s.colorMode == ColorMode.BW || s.colorMode == ColorMode.DITHER
        val duplex = when {
            s.duplex == DuplexChoice.LONG -> PrintAttributes.DUPLEX_MODE_LONG_EDGE
            s.duplex == DuplexChoice.SHORT -> PrintAttributes.DUPLEX_MODE_SHORT_EDGE
            s.layout == SheetLayout.BOOKLET -> PrintAttributes.DUPLEX_MODE_SHORT_EDGE
            else -> PrintAttributes.DUPLEX_MODE_NONE
        }
        val dpi = s.quality.dpi
        return PrintAttributes.Builder()
            .setMediaSize(s.mediaSize(landscape))
            .setResolution(PrintAttributes.Resolution("dabireh_res", "$dpi dpi", dpi, dpi))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .setColorMode(if (mono) PrintAttributes.COLOR_MODE_MONOCHROME else PrintAttributes.COLOR_MODE_COLOR)
            .setDuplexMode(duplex)
            .build()
    }

    fun attributesLabel(l: LabelSettings): PrintAttributes {
        val ms = if (l.mode == LabelMode.PER_PAGE) {
            PrintAttributes.MediaSize(
                "dabireh_label", AppLang.t("برچسب", "Label"),
                PaperSize.mmToMils(l.labelWmm.coerceIn(10f, 600f)), PaperSize.mmToMils(l.labelHmm.coerceIn(8f, 600f))
            )
        } else {
            PrintAttributes.MediaSize(
                "dabireh_${l.paper.name}", l.paper.title,
                PaperSize.mmToMils(l.paper.wMm), PaperSize.mmToMils(l.paper.hMm)
            )
        }
        val mono = l.colorMode != ColorMode.COLOR
        return PrintAttributes.Builder()
            .setMediaSize(ms)
            .setResolution(PrintAttributes.Resolution("dabireh_lbl", "300 dpi", 300, 300))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .setColorMode(if (mono) PrintAttributes.COLOR_MODE_MONOCHROME else PrintAttributes.COLOR_MODE_COLOR)
            .build()
    }

    // ---------------- چاپ ----------------

    fun firstAspect(src: PageSource): Float {
        return try {
            if (src.pageCount <= 0) 0.7f else {
                val n = src.naturalSize(0)
                n[0] / n[1]
            }
        } catch (_: Exception) {
            0.7f
        }
    }

    fun printSource(
        activity: Activity, src: PageSource, s: PrintSettings, title: String, isPhoto: Boolean,
        remake: (() -> PageSource)? = null, onDone: (() -> Unit)? = null
    ): Boolean {
        return try {
            var aspect = firstAspect(src)
            val rot = ((s.rotateDeg % 360) + 360) % 360
            if (rot == 90 || rot == 270) aspect = 1f / aspect
            val renderer = RasterSheetRenderer(src, s.copy(), title)
            val type = if (isPhoto) PrintDocumentInfo.CONTENT_TYPE_PHOTO else PrintDocumentInfo.CONTENT_TYPE_DOCUMENT
            var passFile: File? = null
            var passSizes: List<FloatArray>? = null
            if (src is PdfSource && s.passThroughEligible()) {
                passFile = src.asFile()
                if (passFile != null) passSizes = src.pageSizes()
            }
            val adapter = SheetPrintAdapter(activity, title, renderer, type, onDone, passFile, passSizes)
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val job = pm.print(title, adapter, attributes2D(s, aspect))
            val retry: ((Activity) -> Unit)? = if (remake == null) null else { act ->
                try {
                    printSource(act, remake(), s, title, isPhoto, remake, null)
                } catch (e: Exception) {
                    Toast.makeText(act, e.message ?: AppLang.t("تلاش دوباره ممکن نشد", "Retrying wasn't possible"), Toast.LENGTH_LONG).show()
                }
            }
            PrintJobTracker.track(job, title, PrintKind.D2, retry)
            PrintStore.addHistory(activity, title, PrintKind.D2, "${s.paper.title} · ${s.colorMode.title} · ${s.quality.dpi}dpi")
            true
        } catch (e: Exception) {
            PrintLog.e(activity, "printSource", e, null, s)
            Toast.makeText(activity, AppLang.t("چاپ شروع نشد: ${e.message}", "Printing didn't start: ${e.message}"), Toast.LENGTH_LONG).show()
            try { src.close() } catch (_: Exception) {}
            false
        }
    }

    fun printLabels(activity: Activity, l: LabelSettings, title: String): Boolean {
        return try {
            val r = LabelSheetRenderer(l.copy())
            val err = r.firstError()
            if (err != null) {
                Toast.makeText(activity, err, Toast.LENGTH_LONG).show()
                return false
            }
            val adapter = SheetPrintAdapter(activity, title, r, PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val job = pm.print(title, adapter, attributesLabel(l))
            PrintJobTracker.track(job, title, PrintKind.D1) { act -> printLabels(act, l, title) }
            PrintStore.addHistory(activity, title, PrintKind.D1, AppLang.t("${l.kind.title} · ${l.items().size} برچسب", "${l.kind.title} · ${l.items().size} labels"))
            true
        } catch (e: Exception) {
            PrintLog.e(activity, "printLabels", e, null, null)
            Toast.makeText(activity, AppLang.t("چاپ شروع نشد: ${e.message}", "Printing didn't start: ${e.message}"), Toast.LENGTH_LONG).show()
            false
        }
    }

    /** چاپ با تنظیمات ذخیره‌شدهٔ کاربر (چاپ سریع). */
    fun printPdf(activity: Activity, uri: Uri, title: String): Boolean = try {
        printSource(activity, PdfSource(activity, uri), PrintStore.load2D(activity), title, false, { PdfSource(activity, uri) })
    } catch (e: Exception) {
        Toast.makeText(activity, e.message ?: AppLang.t("PDF باز نشد", "The PDF couldn't be opened"), Toast.LENGTH_LONG).show(); false
    }

    fun printImages(activity: Activity, uris: List<Uri>, title: String): Boolean = try {
        printSource(activity, ImageSource(activity, uris), PrintStore.load2D(activity), title, true, { ImageSource(activity, uris) })
    } catch (e: Exception) {
        Toast.makeText(activity, e.message ?: AppLang.t("عکس باز نشد", "The photo couldn't be opened"), Toast.LENGTH_LONG).show(); false
    }

    fun printBitmap(activity: Activity, bmp: Bitmap, title: String): Boolean {
        return try {
            val f = File(activity.cacheDir, "print_bmp_${System.currentTimeMillis()}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            printImages(activity, listOf(Uri.fromFile(f)), title)
        } catch (e: Exception) {
            Toast.makeText(activity, AppLang.t("چاپ تصویر ممکن نشد", "Printing the image wasn't possible"), Toast.LENGTH_LONG).show(); false
        }
    }

    fun printText(activity: Activity, text: String, typeface: Typeface, title: String): Boolean {
        val s = PrintStore.load2D(activity)
        return printSource(activity, TextSource(text, typeface, s), s, title, false)
    }

    /** پیدا کردن Activity از روی هر Context (یا null). */
    fun hostActivity(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    private fun isAnimated(n: String): Boolean =
        n.endsWith(".gif") || n.endsWith(".mp4") || n.endsWith(".webm") || n.endsWith(".mkv") || n.endsWith(".3gp")

    /** برای خروجی‌های متحرک/فیلم: فریم اول (چاپ، ثابت است). */
    private fun firstFrame(file: File): Bitmap? {
        val n = file.name.lowercase(Locale.US)
        return try {
            if (n.endsWith(".gif")) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(file.absolutePath)
                    r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    try { r.release() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun printFile(activity: Activity, file: File, title: String): Boolean {
        val n = file.name.lowercase(Locale.US)
        if (isAnimated(n)) {
            val f = firstFrame(file)
            if (f == null) {
                Toast.makeText(activity, AppLang.t("فریمی برای چاپ از این فایل خوانده نشد", "No frame could be read from this file for printing"), Toast.LENGTH_SHORT).show()
                return false
            }
            Toast.makeText(activity, AppLang.t("از فایل متحرک، فریم اول چاپ می‌شود", "For an animated file, the first frame is printed"), Toast.LENGTH_SHORT).show()
            return printBitmap(activity, f, title)
        }
        val uri = Uri.fromFile(file)
        return when {
            n.endsWith(".pdf") -> printPdf(activity, uri, title)
            n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") -> printImages(activity, listOf(uri), title)
            n.endsWith(".txt") -> printText(activity, file.readText(), Typeface.DEFAULT, title)
            else -> {
                Toast.makeText(activity, AppLang.t("این نوع فایل قابل چاپ نیست", "This file type can't be printed"), Toast.LENGTH_SHORT).show(); false
            }
        }
    }

    // ---------------- باز کردن سامانه ----------------

    fun openSystem(activity: Activity, pdf: Uri? = null, images: List<Uri>? = null, text: String? = null, title: String? = null) {
        val i = Intent(activity, PrintSystemActivity::class.java)
        if (pdf != null) i.putExtra(EXTRA_PDF, pdf.toString())
        if (images != null) i.putStringArrayListExtra(EXTRA_IMAGES, ArrayList(images.map { it.toString() }))
        if (text != null) i.putExtra(EXTRA_TEXT, text)
        if (title != null) i.putExtra(EXTRA_TITLE, title)
        activity.startActivity(i)
    }

    /** باز کردن سامانه روی تب «سه‌بعدی» با یک فایل STL/OBJ که از قبل ساخته شده (مثلاً خروجی طراحی آزاد). */
    fun openModel3D(activity: Activity, file: File, title: String? = null) {
        val i = Intent(activity, PrintSystemActivity::class.java)
        i.putExtra(EXTRA_MODEL, file.absolutePath)
        if (title != null) i.putExtra(EXTRA_TITLE, title)
        activity.startActivity(i)
    }

    /**
     * باز کردن سامانه روی تب «لیزر» (برش و حکاکی لیزری با G-code).
     * فقط یکی از ورودی‌ها را بدهید: عکس، PDF، فایل برداری/G-code (SVG، DXF، gcode)، مدل سه‌بعدی یا متن.
     */
    fun openLaser(activity: Activity, image: Uri? = null, pdf: Uri? = null, file: Uri? = null, model: File? = null, text: String? = null) {
        val i = Intent(activity, PrintSystemActivity::class.java)
        if (image != null) i.putExtra(EXTRA_LASER_IMAGE, image.toString())
        if (pdf != null) i.putExtra(EXTRA_LASER_PDF, pdf.toString())
        if (file != null) i.putExtra(EXTRA_LASER_FILE, file.toString())
        if (model != null) i.putExtra(EXTRA_LASER_MODEL, model.absolutePath)
        if (text != null) i.putExtra(EXTRA_LASER_TEXT, text)
        activity.startActivity(i)
    }

    /** نوع فایل را از پسوند تشخیص می‌دهد و در تب لیزر باز می‌کند. */
    fun openLaserFile(activity: Activity, file: File) {
        val n = file.name.lowercase(Locale.US)
        val u = Uri.fromFile(file)
        when {
            n.endsWith(".pdf") -> openLaser(activity, pdf = u)
            n.endsWith(".svg") || n.endsWith(".dxf") || n.endsWith(".gcode") || n.endsWith(".gco") || n.endsWith(".nc") || n.endsWith(".ngc") -> openLaser(activity, file = u)
            n.endsWith(".stl") || n.endsWith(".obj") -> openLaser(activity, model = file)
            n.endsWith(".txt") -> openLaser(activity, text = try { file.readText() } catch (_: Exception) { "" })
            else -> openLaser(activity, image = u)
        }
    }

    /**
     * هنگام زدن آیکون چاپ: «چاپ سریع»، «تنظیمات پیشرفته» و (اگر [laser] داده شود) «برش / حکاکی لیزری».
     * [advanced] آخرین پارامتر است تا فراخوانی‌های قبلی با لامبدای انتهایی همچنان کار کنند.
     */
    fun showPrintChoice(activity: Activity, title: String, quick: () -> Unit, laser: (() -> Unit)? = null, advanced: () -> Unit) {
        val items = ArrayList<String>()
        items.add(AppLang.t("چاپ سریع (با تنظیمات ذخیره‌شده)", "Quick print (with saved settings)"))
        items.add(AppLang.t("تنظیمات پیشرفتهٔ چاپ (سامانه چاپگری)", "Advanced print settings (printing system)"))
        if (laser != null) items.add(AppLang.t("برش / حکاکی لیزری (CNC، G-code)", "Laser cutting / engraving (CNC, G-code)"))
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("چاپ «$title»", "Print “$title”"))
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> quick()
                    1 -> advanced()
                    else -> laser?.invoke()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    /** نسخهٔ آماده برای فایل: آیکون چاپ را به‌راحتی به هر جا وصل کنید. */
    fun onPrintFileClicked(activity: Activity, file: File, titleOverride: String? = null) {
        val title = titleOverride ?: file.name
        val n = file.name.lowercase(Locale.US)
        if (isAnimated(n)) {
            val f = firstFrame(file)
            if (f == null) {
                Toast.makeText(activity, AppLang.t("فریمی برای چاپ از این فایل خوانده نشد", "No frame could be read from this file for printing"), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(activity, AppLang.t("از فایل متحرک، فریم اول چاپ می‌شود", "For an animated file, the first frame is printed"), Toast.LENGTH_SHORT).show()
                onPrintBitmapClicked(activity, f, title)
            }
            return
        }
        showPrintChoice(activity, title, { printFile(activity, file, title) }, { openLaserFile(activity, file) }) {
            when {
                n.endsWith(".pdf") -> openSystem(activity, pdf = Uri.fromFile(file), title = title)
                n.endsWith(".txt") -> openSystem(activity, text = file.readText(), title = title)
                else -> openSystem(activity, images = listOf(Uri.fromFile(file)), title = title)
            }
        }
    }

    /** نسخهٔ آماده برای بیت‌مپ (طراحی آزاد، نوشتن روی عکس …). */
    fun onPrintBitmapClicked(activity: Activity, bmp: Bitmap, title: String) {
        val laser = {
            try {
                val f = File(activity.cacheDir, "laser_bmp_${System.currentTimeMillis()}.png")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                openLaser(activity, image = Uri.fromFile(f))
            } catch (e: Exception) {
                Toast.makeText(activity, AppLang.t("آماده‌سازی تصویر برای لیزر ممکن نشد", "Preparing the image for the laser wasn't possible"), Toast.LENGTH_LONG).show()
            }
        }
        showPrintChoice(activity, title, { printBitmap(activity, bmp, title) }, laser) {
            try {
                val f = File(activity.cacheDir, "print_bmp_${System.currentTimeMillis()}.png")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                openSystem(activity, images = listOf(Uri.fromFile(f)), title = title)
            } catch (e: Exception) {
                Toast.makeText(activity, AppLang.t("آماده‌سازی تصویر برای چاپ ممکن نشد", "Preparing the image for printing wasn't possible"), Toast.LENGTH_LONG).show()
            }
        }
    }

    /** بعد از ساخت یک فایل: «اشتراک‌گذاری» یا «چاپ». [share] همان کد اشتراک قبلی برنامه است. */
    fun showShareOrPrint(activity: Activity, file: File, share: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("«${file.name}» آماده است", "“${file.name}” is ready"))
            .setItems(arrayOf(AppLang.t("اشتراک‌گذاری / ارسال", "Share / send"), AppLang.t("چاپ", "Print"))) { _, which ->
                if (which == 0) share() else onPrintFileClicked(activity, file)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }

    private fun duplexKey(ctx: Context): String = "duplex_choice_" + (PrintProfiles.active(ctx) ?: "default")

    /** ۰..۳ یا -۱ اگر هنوز یاد گرفته نشده. */
    private fun savedDuplexChoice(ctx: Context): Int =
        ctx.getSharedPreferences("print_system_prefs", Context.MODE_PRIVATE).getInt(duplexKey(ctx), -1)

    private fun saveDuplexChoice(ctx: Context, v: Int) {
        ctx.getSharedPreferences("print_system_prefs", Context.MODE_PRIVATE).edit().putInt(duplexKey(ctx), v).apply()
    }

    private val DUPLEX_ITEMS = arrayOf(
        AppLang.t("لبهٔ بلند — ترتیب معکوس (معمول‌ترین)", "Long edge — reverse order (most common)"),
        AppLang.t("لبهٔ بلند — ترتیب مستقیم", "Long edge — forward order"),
        AppLang.t("لبهٔ کوتاه (تقویم‌وار) — ترتیب معکوس", "Short edge (calendar-style) — reverse order"),
        AppLang.t("لبهٔ کوتاه (تقویم‌وار) — ترتیب مستقیم", "Short edge (calendar-style) — forward order")
    )

    private fun askDuplexFeedback(activity: Activity, which: Int) {
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("نتیجهٔ چاپ دورو چطور بود؟", "How was the duplex print result?"))
            .setMessage(AppLang.t("پاسخ شما ذخیره می‌شود تا دفعهٔ بعد برای همین چاپگر خودکار درست انتخاب شود.", "Your answer is saved so next time the right option is chosen automatically for this printer."))
            .setItems(arrayOf(AppLang.t("درست بود", "It was correct"), AppLang.t("ترتیب صفحه‌ها برعکس شد", "The page order was reversed"), AppLang.t("پشت برگه‌ها سر و ته (وارونه) شد", "The backs of the sheets were upside down"), AppLang.t("هر دو مشکل بود", "Both problems"))) { _, r ->
                var rev = which % 2 == 0
                var short = which >= 2
                if (r == 1 || r == 3) rev = !rev
                if (r == 2 || r == 3) short = !short
                saveDuplexChoice(activity, (if (short) 2 else 0) + (if (rev) 0 else 1))
                Toast.makeText(activity, AppLang.t("ذخیره شد؛ دفعهٔ بعد خودکار اعمال می‌شود", "Saved; it will be applied automatically next time"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("بی‌خیال", "Never mind"), null)
            .show()
    }

    /**
     * ویزارد چاپ دورو دستی: اول صفحه‌های فرد، بعد راهنما برای برگرداندن برگه‌ها و چاپ صفحه‌های زوج.
     * ترتیب و لبهٔ صحافی از دفعهٔ قبل یاد گرفته می‌شود (برای هر چاپگر جدا).
     */
    fun printManualDuplex(activity: Activity, makeSrc: () -> PageSource, s: PrintSettings, title: String, isPhoto: Boolean) {
        val s1 = s.copy()
        s1.pageSel = PageSel.ODD
        s1.reverse = false
        s1.vectorPassThrough = false
        s1.duplex = DuplexChoice.NONE
        val src1 = try { makeSrc() } catch (e: Exception) {
            Toast.makeText(activity, e.message ?: AppLang.t("منبع چاپ آماده نشد", "The print source wasn't ready"), Toast.LENGTH_LONG).show(); return
        }
        printSource(activity, src1, s1, AppLang.t("$title (مرحلهٔ ۱: صفحه‌های فرد)", "$title (step 1: odd pages)"), isPhoto, makeSrc) {
            if (activity.isFinishing || activity.isDestroyed) return@printSource
            fun step2(which: Int) {
                val s2 = s.copy()
                s2.pageSel = PageSel.EVEN
                s2.reverse = (which % 2 == 0)
                s2.vectorPassThrough = false
                s2.duplex = DuplexChoice.NONE
                if (which >= 2) s2.rotateDeg = (((s.rotateDeg % 360) + 360) % 360 + 180) % 360
                try {
                    printSource(activity, makeSrc(), s2, AppLang.t("$title (مرحلهٔ ۲: صفحه‌های زوج)", "$title (step 2: even pages)"), isPhoto, makeSrc) { askDuplexFeedback(activity, which) }
                } catch (e: Exception) {
                    PrintLog.e(activity, "manualDuplex", e, null, s)
                    Toast.makeText(activity, e.message ?: AppLang.t("چاپ ممکن نشد", "Printing wasn't possible"), Toast.LENGTH_LONG).show()
                }
            }
            fun chooser() {
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("مرحلهٔ ۲ از ۲ — صفحه‌های زوج", "Step 2 of 2 — even pages"))
                    .setMessage(AppLang.t("وقتی چاپ صفحه‌های فرد تمام شد، همین دسته برگه را بردارید، برگردانید و دوباره در سینی چاپگر بگذارید. سپس نوع صحافی را انتخاب کنید.\n\nاگر تعداد صفحه‌ها فرد است، اول برگهٔ صفحهٔ آخر را کنار بگذارید.", "When printing the odd pages is finished, take this stack of sheets, flip it and put it back in the printer tray. Then choose the binding type.\n\nIf the page count is odd, set the last page's sheet aside first."))
                    .setItems(DUPLEX_ITEMS) { _, which -> step2(which) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .show()
            }
            val saved = savedDuplexChoice(activity)
            if (saved in 0..3) {
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("مرحلهٔ ۲ از ۲ — صفحه‌های زوج", "Step 2 of 2 — even pages"))
                    .setMessage(AppLang.t("برگه‌ها را برگردانید و دوباره در سینی بگذارید. اگر تعداد صفحه‌ها فرد است، اول برگهٔ صفحهٔ آخر را کنار بگذارید.\n\nبر اساس تجربهٔ دفعهٔ قبل با این چاپگر: ${DUPLEX_ITEMS[saved]}", "Flip the sheets and put them back in the tray. If the page count is odd, set the last page's sheet aside first.\n\nBased on your experience last time with this printer: ${DUPLEX_ITEMS[saved]}"))
                    .setPositiveButton(AppLang.t("ادامه با همین", "Continue with this")) { _, _ -> step2(saved) }
                    .setNeutralButton(AppLang.t("تغییر", "Change")) { _, _ -> chooser() }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .show()
            } else {
                chooser()
            }
        }
    }

    private var webHolder: android.webkit.WebView? = null

    /** چاپ یک صفحهٔ وب با موتور چاپ خود WebView (متن و چیدمان صفحه حفظ می‌شود). */
    fun printWeb(activity: Activity, urlIn: String, s: PrintSettings, title: String): Boolean {
        var url = urlIn.trim()
        if (url.isEmpty()) {
            Toast.makeText(activity, AppLang.t("نشانی صفحه را وارد کنید", "Enter the page address"), Toast.LENGTH_SHORT).show()
            return false
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        val finalUrl = url
        return try {
            val wv = android.webkit.WebView(activity)
            webHolder = wv
            wv.settings.javaScriptEnabled = true
            wv.settings.domStorageEnabled = true
            Toast.makeText(activity, AppLang.t("در حال بارگذاری صفحه…", "Loading the page…"), Toast.LENGTH_SHORT).show()
            var printed = false
            wv.webViewClient = object : android.webkit.WebViewClient() {
                override fun onReceivedError(view: android.webkit.WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                    // فقط خطای خود صفحه؛ خطای یک عکس یا اسکریپت مانع چاپ نمی‌شود
                    if (!request.isForMainFrame || printed) return
                    printed = true
                    Toast.makeText(activity, AppLang.t("صفحهٔ وب باز نشد؛ اتصال و نشانی را بررسی کنید", "The web page couldn't be opened; check the connection and address"), Toast.LENGTH_LONG).show()
                }

                override fun onPageFinished(view: android.webkit.WebView, u: String?) {
                    if (printed) return
                    printed = true
                    try {
                        val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
                        val job = pm.print(title, view.createPrintDocumentAdapter(title), attributes2D(s, 0.7f))
                        PrintJobTracker.track(job, title, PrintKind.D2) { act -> printWeb(act, finalUrl, s, title) }
                        PrintStore.addHistory(activity, title, PrintKind.D2, AppLang.t("صفحهٔ وب · ${s.paper.title}", "Web page · ${s.paper.title}"))
                    } catch (e: Exception) {
                        PrintLog.e(activity, "printWeb", e, null, s)
                        Toast.makeText(activity, AppLang.t("چاپ صفحهٔ وب شروع نشد: ${e.message}", "Printing the web page didn't start: ${e.message}"), Toast.LENGTH_LONG).show()
                    }
                }
            }
            wv.loadUrl(finalUrl)
            true
        } catch (e: Exception) {
            PrintLog.e(activity, "printWeb", e, null, s)
            Toast.makeText(activity, AppLang.t("صفحهٔ وب باز نشد", "The web page couldn't be opened"), Toast.LENGTH_LONG).show()
            false
        }
    }

    // ---------------- ذخیره به PDF ----------------

    fun exportPdf(ctx: Context, r: SheetRenderer, attrs: PrintAttributes, out: File): Int {
        val ms = attrs.mediaSize ?: throw IllegalStateException(AppLang.t("اندازهٔ کاغذ نامشخص", "Paper size unknown"))
        val pw = ms.widthMils * 72f / 1000f
        val ph = ms.heightMils * 72f / 1000f
        r.prepare(pw, ph)
        val n = r.sheetCount
        if (n <= 0) throw IllegalStateException(AppLang.t("صفحه‌ای برای ذخیره نیست", "There is no page to save"))
        val doc = PrintedPdfDocument(ctx, attrs)
        try {
            for (i in 0 until n) {
                val page = doc.startPage(i)
                r.paint(page.canvas, page.info.pageWidth.toFloat(), page.info.pageHeight.toFloat(), i) { false }
                doc.finishPage(page)
                r.afterSheet()
            }
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        return n
    }

    fun newPdfFile(ctx: Context): File {
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "print_$stamp.pdf")
    }

    fun fontTypeface(ctx: Context, fileName: String?): Typeface {
        val f = fileName ?: FontManager.getSelectedFontFile(ctx)
        return FontManager.createTypeface(ctx, f)
    }
}
