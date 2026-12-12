package com.example.persianfontkeyboard.mediatext

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.MediaExport
import com.example.persianfontkeyboard.showStyled
import java.io.File

/**
 * پنجرهٔ مشترک «خروجی گرفتن از متن/زیرنویس»؛ هم در «تبدیل چندرسانه به متن» و هم در «پخش زنده فیلم» (ترجمهٔ زنده) باز می‌شود
 * تا هر دو دقیقاً یک امکانات داشته باشند:
 *  ▪ قالب: SRT، VTT، SBV، LRC، متن ساده، CSV، JSON و PDF
 *  ▪ متن: فقط اصلی، فقط ترجمه، یا هر دو
 *  ▪ زمان هر متن در فایل بیاید یا نه (در قالب‌های زیرنویس زمان لازم است و حذف‌شدنی نیست)
 *  ▪ ذخیره در پوشهٔ دانلودها، اشتراک‌گذاری، و (فقط پخش زنده) استفاده در همان پلیر
 */
object TranscriptExportUi {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun appTypeface(c: Context): Typeface = try {
        FontManager.getSelectedDesignFontFile(c)?.let { FontManager.createTypeface(c, it) } ?: Typeface.DEFAULT
    } catch (_: Throwable) {
        Typeface.DEFAULT
    }

    private fun formatTitle(f: OutFormat): String = when (f) {
        OutFormat.SRT -> AppLang.t("SRT — زیرنویس (رایج‌ترین)", "SRT — subtitles (most common)")
        OutFormat.VTT -> AppLang.t("VTT — زیرنویس وب", "VTT — web subtitles")
        OutFormat.SBV -> AppLang.t("SBV — زیرنویس یوتیوب", "SBV — YouTube subtitles")
        OutFormat.LRC -> AppLang.t("LRC — متن آهنگ (موسیقی)", "LRC — lyrics (music)")
        OutFormat.TXT -> AppLang.t("TXT — متن ساده", "TXT — plain text")
        OutFormat.CSV -> AppLang.t("CSV — جدول (اکسل)", "CSV — table (Excel)")
        OutFormat.JSON -> "JSON"
        OutFormat.PDF -> AppLang.t("PDF — سند", "PDF — document")
    }

    /** فایل خروجی را در حافظهٔ موقت می‌سازد. روی نخ پس‌زمینه صدا بزنید (PDF سنگین است). */
    fun buildFile(ctx: Context, baseName: String, lines: List<TLine>, fmt: OutFormat, mode: TextMode, withTimes: Boolean, suffix: String = ""): File {
        val dir = File(ctx.cacheDir, "media_text_export").apply { mkdirs() }
        val f = File(dir, TranscriptFormats.fileName(baseName, fmt, suffix))
        if (fmt == OutFormat.PDF) {
            val times = TranscriptFormats.effectiveTimes(fmt, withTimes)
            TranscriptPdf.write(baseName.substringBeforeLast('.'), lines, mode, times, appTypeface(ctx), f)
        } else {
            f.writeText(TranscriptFormats.render(lines, fmt, mode, withTimes), Charsets.UTF_8)
        }
        return f
    }

    fun share(act: Activity, f: File, fmt: OutFormat) {
        try {
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = fmt.mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری فایل", "Share the file")))
        } catch (e: Exception) {
            Toast.makeText(act, AppLang.t("اشتراک‌گذاری ناموفق بود: ", "Sharing failed: ") + (e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    /** ذخیره در Download/DabireIrani/Transcripts؛ در اندروید قدیمی‌تر از ۱۰ به اشتراک‌گذاری می‌رود. */
    fun save(act: Activity, f: File, fmt: OutFormat) {
        if (!MediaExport.isSupported()) {
            share(act, f, fmt)
            return
        }
        val ok = try { MediaExport.saveToDownloads(act, f, fmt.mime, "Transcripts") } catch (_: Throwable) { false }
        Toast.makeText(
            act,
            if (ok) AppLang.t("ذخیره شد: پوشهٔ دانلودها ← DabireIrani ← Transcripts", "Saved: Downloads → DabireIrani → Transcripts")
            else AppLang.t("ذخیره ناموفق بود", "Saving failed"),
            Toast.LENGTH_LONG
        ).show()
    }

    /**
     * @param lines خط‌ها (اگر ترجمه دارند [TLine.translated] پر است)
     * @param onUseInPlayer اگر null نباشد، دکمهٔ «استفاده در همین پلیر» با بایت‌های SRT می‌آید
     */
    fun show(
        act: Activity,
        baseName: String,
        lines: List<TLine>,
        suffix: String = "",
        onUseInPlayer: ((ByteArray, String) -> Unit)? = null
    ) {
        if (lines.isEmpty()) {
            Toast.makeText(act, AppLang.t("خطی برای ذخیره نیست.", "There are no lines to save."), Toast.LENGTH_LONG).show()
            return
        }
        val hasTr = TranscriptFormats.hasTranslation(lines)
        val formats = OutFormat.values().toList()
        val modes = if (hasTr) listOf(TextMode.ORIGINAL, TextMode.TRANSLATED, TextMode.BOTH) else listOf(TextMode.ORIGINAL)
        val modeTitles = modes.map {
            when (it) {
                TextMode.ORIGINAL -> AppLang.t("فقط متن اصلی", "Original text only")
                TextMode.TRANSLATED -> AppLang.t("فقط متن ترجمه‌شده", "Translated text only")
                TextMode.BOTH -> AppLang.t("هر دو (ترجمه بالا، اصل پایین)", "Both (translation above, original below)")
            }
        }

        val pad = dp(act, 16)
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, dp(act, 8), pad, 0) }
        fun label(t: String, small: Boolean = false) = TextView(act).apply {
            text = t
            textSize = if (small) 11.5f else 13f
            alpha = if (small) 0.75f else 1f
            setPadding(0, dp(act, 8), 0, dp(act, 2))
        }

        box.addView(label(AppLang.t("${lines.size} خط آماده است", "${lines.size} lines are ready")))
        box.addView(label(AppLang.t("قالب فایل", "File format"), true))
        val spFmt = Spinner(act).apply { adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, formats.map { formatTitle(it) }) }
        box.addView(spFmt)
        box.addView(label(AppLang.t("چه متنی در فایل باشد", "Which text goes into the file"), true))
        val spMode = Spinner(act).apply { adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, modeTitles) }
        if (hasTr) spMode.setSelection(modes.indexOf(TextMode.TRANSLATED).coerceAtLeast(0))
        box.addView(spMode)
        if (!hasTr) {
            box.addView(label(AppLang.t("ترجمه‌ای ساخته نشده؛ برای متن ترجمه‌شده یا دوزبانه ابتدا ترجمه را روشن کنید.", "No translation was made; turn on translation first for translated or bilingual text."), true))
        }
        val cbTimes = CheckBox(act).apply {
            text = AppLang.t("زمان هر متن در فایل بیاید", "Include the time of each line")
            textSize = 13f
            isChecked = true
        }
        box.addView(cbTimes)
        val timesNote = label("", true)
        box.addView(timesNote)
        box.addView(label(AppLang.t("پیش‌نمایش", "Preview"), true))
        val preview = TextView(act).apply {
            textSize = 11.5f
            setTextIsSelectable(true)
            typeface = appTypeface(act)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
        }
        box.addView(preview)

        fun fmt() = formats[spFmt.selectedItemPosition.coerceIn(0, formats.size - 1)]
        fun mode() = modes[spMode.selectedItemPosition.coerceIn(0, modes.size - 1)]
        fun times() = TranscriptFormats.effectiveTimes(fmt(), cbTimes.isChecked)

        fun refresh() {
            val f = fmt()
            if (f.timeRequired) {
                cbTimes.isChecked = true
                cbTimes.isEnabled = false
                timesNote.text = AppLang.t("در قالب‌های زیرنویس زمان همیشه هست و حذف نمی‌شود.", "Subtitle formats always carry the time; it can't be removed.")
            } else {
                cbTimes.isEnabled = true
                timesNote.text = ""
            }
            preview.text = if (f == OutFormat.PDF) {
                AppLang.t("(PDF با همین تنظیمات ساخته می‌شود)\n\n", "(The PDF is built with these settings)\n\n") +
                    TranscriptFormats.render(lines.take(5), OutFormat.TXT, mode(), times())
            } else {
                TranscriptFormats.render(lines.take(6), f, mode(), times()).take(900)
            }
        }
        val onSel = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refresh()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spFmt.onItemSelectedListener = onSel
        spMode.onItemSelectedListener = onSel
        cbTimes.setOnCheckedChangeListener { _, _ -> refresh() }
        refresh()

        val scroll = ScrollView(act).apply { addView(box) }
        val b = AlertDialog.Builder(act)
            .setTitle(AppLang.t("خروجی گرفتن", "Export"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNeutralButton(AppLang.t("اشتراک", "Share"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
        val dialog = b.showStyled()

        fun runWith(action: (File, OutFormat) -> Unit) {
            val f = fmt(); val m = mode(); val t = times()
            Thread {
                val file = try { buildFile(act, baseName, lines, f, m, t, suffix) } catch (e: Throwable) { null }
                act.runOnUiThread {
                    if (file == null) Toast.makeText(act, AppLang.t("ساخت فایل ناموفق بود", "Building the file failed"), Toast.LENGTH_LONG).show()
                    else action(file, f)
                }
            }.start()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener { runWith { file, f -> save(act, file, f) } }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { runWith { file, f -> share(act, file, f) } }

        if (onUseInPlayer != null) {
            val use = android.widget.Button(act).apply {
                text = AppLang.t("▶ استفاده در همین پلیر (SRT)", "▶ Use in this player (SRT)")
                setOnClickListener {
                    val bytes = TranscriptFormats.render(lines, OutFormat.SRT, mode(), true).toByteArray(Charsets.UTF_8)
                    dialog.dismiss()
                    onUseInPlayer(bytes, TranscriptFormats.fileName(baseName, OutFormat.SRT, suffix))
                }
            }
            box.addView(use, 0)
        }
    }
}
