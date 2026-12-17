package com.example.persianfontkeyboard.dictionary

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.DubSepModels
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.SherpaDiagnostics
import com.example.persianfontkeyboard.translate.SpeechDenoiserFactory
import kotlin.concurrent.thread

/**
 * بخش «جداسازی صدا برای دوبلهٔ پیشرفته» در صفحهٔ «موتور گفتار»:
 * توضیح کاربرد، فهرست مدل‌ها با دانلود/حذف/انتخاب، وارد کردن فایل ONNX از گوشی و دانلود از نشانی دلخواه
 * (همان سبک دانلود و انتخاب فایل مدل صدا).
 */
class DubSepPanel(
    private val act: AppCompatActivity,
    /** باز کردن انتخاب‌گر فایل؛ نتیجه را صفحه به [onFilePicked] می‌دهد. */
    private val requestPickFile: () -> Unit
) {
    val view: LinearLayout = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

    private val status: TextView
    private val list: LinearLayout
    private var cancelBtn: Button
    @Volatile private var busy = false
    @Volatile private var cancel = false

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = ThemeManager.themeColor(act, attr)

    private fun label(text: CharSequence, sp: Float = 11f, bold: Boolean = false, secondary: Boolean = true) = TextView(act).apply {
        this.text = text
        textSize = sp
        setTextColor(if (secondary) color(R.attr.appSecondaryText) else TextColorManager.getColor(act))
        textDirection = AppLang.textDirection
        setLineSpacing(0f, 1.2f)
        if (bold) setTypeface(Typeface.DEFAULT_BOLD)
    }

    private fun button(text: String, filled: Boolean = true, onClick: () -> Unit) = Button(act).apply {
        this.text = text
        textSize = 12.5f
        isAllCaps = false
        if (filled) {
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
        } else {
            setTextColor(TextColorManager.getColor(act))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appSurface))
        }
        setOnClickListener { onClick() }
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top) }

    init {
        view.addView(
            label(
                AppLang.t(
                    "برای دوبلهٔ پیشرفته در «ترجمهٔ زنده»: این مدل فقط صدای گفتار بازیگر را از صدای فیلم تشخیص می‌دهد تا هنگام دوبله، گفتار اصلی کم شود ولی صدای محیط (ماشین، پرنده، موسیقی) بماند. بدون این مدل، دوبله مثل قبل با کم‌کردن یا قطع صدای اصلی کار می‌کند.",
                    "For advanced dubbing in “Live translation”: this model detects only the actor's speech in the movie sound so the original speech is lowered while the ambience (cars, birds, music) stays. Without it, dubbing works as before by lowering or muting the original sound."
                )
            )
        )
        view.addView(
            button(AppLang.t("ℹ این بخش برای چیست؟", "ℹ What is this for?"), false) { showHelp() },
            lp(4)
        )
        status = label("", 11f)
        view.addView(status, lp(6))
        list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        view.addView(list, lp(4))
        view.addView(button(AppLang.t("📂 انتخاب فایل مدل از گوشی (onnx)", "📂 Choose a model file from the phone (onnx)"), false) {
            if (!busy) requestPickFile()
        }, lp(6))
        view.addView(button(AppLang.t("⬇ دانلود از نشانی دلخواه (onnx)", "⬇ Download from a custom link (onnx)"), false) { askUrl() }, lp(4))
        cancelBtn = button(AppLang.t("لغو دانلود", "Cancel download"), false) { cancel = true }.apply { visibility = View.GONE }
        view.addView(cancelBtn, lp(4))
        view.addView(button(AppLang.t("🧪 آزمایش مدل فعال", "🧪 Test the active model"), false) { testActive() }, lp(4))
        view.addView(button(AppLang.t("🔍 عیب‌یابی موتور گفتار", "🔍 Diagnose the speech engine"), false) { showDiagnostics() }, lp(4))
        refresh()
    }

    fun refresh() {
        list.removeAllViews()
        val have = DubSepModels.installed(act)
        val sel = DubSepModels.selected(act)
        val engineOk = SpeechDenoiserFactory.available()
        // علت به زبان ساده (جزئیات فنی در «عیب‌یابی موتور گفتار»)
        val why = SpeechDenoiserFactory.unavailableReason() ?: ""
        status.text = when {
            !engineOk -> AppLang.t(
                "⚠ بخش جداسازی گفتار روی این نصب کار نمی‌کند: ",
                "⚠ Speech separation can't run on this install: "
            ) + why + "\n" + AppLang.t(
                "تشخیص گفتار و صدای گوشی ممکن است جداگانه کار کنند. مدل را می‌توانید همین حالا نصب کنید؛ برای دیدن دلیل دقیق «عیب‌یابی موتور گفتار» را بزنید.",
                "Recognition and the phone voice may still work separately. You can install a model now; tap “Diagnose the speech engine” for the exact reason."
            )
            !SpeechDenoiserFactory.dpdfnetSupported() -> AppLang.t(
                "⚠ نسخهٔ sherpa-onnx همراه این بیلد مدل‌های DPDFNet را پشتیبانی نمی‌کند؛ فقط مدل GTCRN (سبک) کار می‌کند. برای DPDFNet نسخهٔ جدیدتر برنامه را نصب کنید.",
                "⚠ The sherpa-onnx version bundled in this build doesn't support DPDFNet models; only the light GTCRN model works. Install a newer app version for DPDFNet."
            ) + (if (sel != null) "\n" + AppLang.t("مدل فعال: ", "Active model: ") + sel.title else "")
            sel == null -> AppLang.t("هنوز مدلی نصب نیست.", "No model is installed yet.")
            else -> AppLang.t("مدل فعال: ", "Active model: ") + sel.title
        }
        for (e in DubSepModels.catalog) {
            val inst = have.firstOrNull { it.id == e.id }
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(color(R.attr.appSurface))
                    cornerRadius = dp(12).toFloat()
                }
            }
            card.addView(label((if (inst != null) "✅ " else "") + e.title, 12.5f, true, false))
            card.addView(label(e.note + " (" + DubSepModels.sizeLabel(e.sizeBytes) + ")", 10.5f))
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            if (inst == null) {
                row.addView(button(AppLang.t("⬇ دانلود", "⬇ Download")) { download(e) }, LinearLayout.LayoutParams(0, -2, 1f))
            } else {
                if (sel?.id != inst.id) {
                    row.addView(button(AppLang.t("فعال کن", "Use this"), false) {
                        LiveTranslateSettings.setAdvModelId(act, inst.id)
                        refresh()
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                row.addView(button(AppLang.t("🗑 حذف", "🗑 Delete"), false) {
                    DubSepModels.delete(act, inst.id)
                    refresh()
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            card.addView(row, lp(4))
            list.addView(card, lp(6))
        }
        // مدل‌های واردشده (خارج از فهرست)
        for (m in have.filter { h -> DubSepModels.catalog.none { it.id == h.id } }) {
            val card = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            card.addView(label("✅ " + m.title, 12f, true, false))
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            if (sel?.id != m.id) row.addView(button(AppLang.t("فعال کن", "Use this"), false) {
                LiveTranslateSettings.setAdvModelId(act, m.id)
                refresh()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("🗑 حذف", "🗑 Delete"), false) {
                DubSepModels.delete(act, m.id)
                refresh()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(row, lp(2))
            list.addView(card, lp(6))
        }
    }

    private fun download(e: DubSepModels.Entry) = runDownload { cancelled, progress ->
        DubSepModels.download(act, e, progress, cancelled)
    }

    private fun askUrl() {
        val field = EditText(act).apply {
            hint = "https://…/model.onnx"
            setSingleLine(true)
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("نشانی فایل مدل (onnx)", "Model file link (onnx)"))
            .setMessage(AppLang.t(
                "مدل باید از نوع GTCRN یا DPDFNet برای sherpa-onnx باشد؛ اگر «gtcrn» در نام فایل باشد به‌عنوان GTCRN و در غیر این صورت DPDFNet امتحان می‌شود.",
                "The model must be a GTCRN or DPDFNet model for sherpa-onnx; “gtcrn” in the file name means GTCRN, otherwise DPDFNet is tried."
            ))
            .setView(field)
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ ->
                val u = field.text.toString().trim()
                if (u.startsWith("https://") || u.startsWith("http://")) {
                    val name = u.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').ifBlank { "model" }
                    runDownload { cancelled, progress -> DubSepModels.downloadUrl(act, "custom_$name", u, progress, cancelled) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runDownload(job: (cancelled: () -> Boolean, progress: (Long, Long) -> Unit) -> String?) {
        if (busy) return
        busy = true
        cancel = false
        cancelBtn.visibility = View.VISIBLE
        status.text = AppLang.t("در حال دانلود…", "Downloading…")
        thread(isDaemon = true) {
            val err = job({ cancel }, { done, total ->
                act.runOnUiThread {
                    status.text = if (total > 0) AppLang.t(
                        "دانلود: ${DubSepModels.sizeLabel(done)} از ${DubSepModels.sizeLabel(total)} (${done * 100 / total}٪)",
                        "Download: ${DubSepModels.sizeLabel(done)} of ${DubSepModels.sizeLabel(total)} (${done * 100 / total}%)"
                    ) else AppLang.t("دانلود: ${DubSepModels.sizeLabel(done)}", "Download: ${DubSepModels.sizeLabel(done)}")
                }
            })
            act.runOnUiThread {
                busy = false
                cancelBtn.visibility = View.GONE
                refresh()
                if (err != null) status.text = err
            }
        }
    }

    /** نتیجهٔ انتخاب‌گر فایل. */
    fun onFilePicked(uri: Uri) {
        if (busy) return
        busy = true
        status.text = AppLang.t("در حال وارد کردن مدل…", "Importing the model…")
        thread(isDaemon = true) {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.onnx"
            try {
                act.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.takeIf { n -> n.isNotBlank() }?.let { n -> name = n }
                }
            } catch (_: Throwable) {
            }
            val err: String? = try {
                val s = act.contentResolver.openInputStream(uri)
                if (s == null) AppLang.t("فایل باز نشد.", "Couldn't open the file.") else s.use { DubSepModels.importStream(act, name, it) }
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                busy = false
                refresh()
                status.text = err ?: AppLang.t("مدل وارد شد.", "The model was imported.")
            }
        }
    }

    /** مدل فعال را بار می‌کند و روی یک ثانیه صدای آزمایشی اجرا می‌کند. */
    private fun testActive() {
        if (busy) return
        val sel = DubSepModels.selected(act)
        if (sel == null) {
            status.text = AppLang.t("ابتدا یک مدل نصب کنید.", "Install a model first.")
            return
        }
        busy = true
        status.text = AppLang.t("در حال آزمایش مدل…", "Testing the model…")
        thread(isDaemon = true) {
            val r = SpeechDenoiserFactory.selfTest(sel.file, sel.kind, 2)
            act.runOnUiThread {
                busy = false
                status.text = (if (r.ok) "✅ " else "❌ ") + sel.title + "\n" + r.message
            }
        }
    }

    /** گزارش بخش‌به‌بخش: معماری گوشی، پل‌ها، کلاس‌های sherpa، کتابخانهٔ بومی، DPDFNet، مدل‌های نصب‌شده. */
    private fun showDiagnostics() {
        val text = SherpaDiagnostics.report(act)
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("عیب‌یابی موتور گفتار", "Speech engine diagnostics"))
            .setMessage(text)
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .setNeutralButton(AppLang.t("کپی گزارش", "Copy report")) { _, _ ->
                try {
                    val cm = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("speech-engine-report", text))
                } catch (_: Throwable) {
                }
            }
            .showStyled()
    }

    private fun showHelp() {
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("جداسازی صدا برای دوبلهٔ پیشرفته", "Voice separation for advanced dubbing"))
            .setMessage(
                AppLang.t(
                    "وقتی در «ترجمهٔ زنده» گزینهٔ «دوبلهٔ پیشرفته» روشن است، برنامه صدای فیلم را جلوتر از پخش با این مدل بررسی می‌کند و تشخیص می‌دهد کدام بخش از صدا گفتار است.\n\n" +
                        "هنگام پخش، فقط همان بخش گفتار کم می‌شود و صدای ماشین، پرنده و موسیقی می‌ماند؛ بعد صدای دوبله روی آن پخش می‌شود. چیزی در فایل فیلم عوض نمی‌شود.\n\n" +
                        "• مدل سبک‌تر سریع‌تر است و مدل دقیق‌تر گفتار را تمیزتر جدا می‌کند ولی کندتر است.\n" +
                        "• فقط برای فایل محلی، دانلودشده یا لینک مستقیم کار می‌کند.\n" +
                        "• مدل‌ها داخل برنامه نیستند و هر زمان می‌توانید حذفشان کنید.\n" +
                        "• جداسازی کامل نیست: مدل برای حذف نویز گفتار ساخته شده و ممکن است ته‌مانده‌ای از گفتار بماند.",
                    "When “Advanced dubbing” is on in “Live translation”, the app analyzes the movie sound ahead of playback with this model to find which part is speech.\n\n" +
                        "During playback only that speech part is lowered while cars, birds and music stay; the dub voice plays over it. Nothing in the movie file changes.\n\n" +
                        "• The lighter model is faster; the accurate one separates speech more cleanly but is slower.\n" +
                        "• Works for local files, downloads and direct links only.\n" +
                        "• Models aren't bundled with the app and can be deleted any time.\n" +
                        "• Separation isn't perfect: the model is built for speech denoising, so a trace of speech may remain."
                )
            )
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
    }
}
