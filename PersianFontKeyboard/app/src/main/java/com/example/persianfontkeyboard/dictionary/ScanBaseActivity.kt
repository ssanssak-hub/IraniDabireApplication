package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.MediaExport
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * پایهٔ مشترک بخش‌های «ترجمه با واقعیت افزوده»، «عکس کتیبه»، «جستجو با عکس کتیبه» و «تالار VR»:
 * نوار جابه‌جایی بین سه بخش، انتخاب منبع ترجمه، فونت پیش‌فرض اپ، کپی و دانلود، کارت نتیجه و نمایش آمار یادگیری.
 */
abstract class ScanBaseActivity : BaseDictActivity() {

    protected abstract val feature: ScanFeature

    private var appFontTf: Typeface? = null

    // ذخیره و بارگذاری فایل یادگیری
    private val exportLearning =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) writeLearningTo(uri)
        }
    private val importLearning =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) confirmImportLearning(uri)
        }

    // ───────────────────────── ناوبری بین سه بخش ─────────────────────────

    private fun intentFor(f: ScanFeature): Intent = when (f) {
        ScanFeature.AR_LIVE -> Intent(this, ArTranslateActivity::class.java)
        ScanFeature.VR_HALL -> Intent(this, VrLobbyActivity::class.java)
        else -> Intent(this, InscriptionSearchActivity::class.java)
            .putExtra(InscriptionSearchActivity.EXTRA_MODE, f.key)
    }

    protected fun buildModeBar(): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val shortTitles = mapOf(
            ScanFeature.AR_LIVE to AppLang.t("📷 ترجمه AR", "📷 AR translation"),
            ScanFeature.INSCRIPTION_PHOTO to AppLang.t("🗿 عکس کتیبه", "🗿 Inscription photo"),
            ScanFeature.INSCRIPTION_SEARCH to AppLang.t("🔎 جستجو با عکس کتیبه", "🔎 Search by inscription photo"),
            ScanFeature.VR_HALL to AppLang.t("🥽 تالار VR", "🥽 VR hall")
        )
        for (f in ScanFeature.values()) {
            val b = button(shortTitles[f] ?: f.title, filled = f == feature) {
                if (f != feature) {
                    startActivity(intentFor(f))
                    finish()
                }
            }
            b.textSize = 11f
            b.minWidth = 0
            b.minimumWidth = 0
            b.setPadding(dp(10), 0, dp(10), 0)
            row.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
        }
        // چهار بخش دیگر در یک ردیف جا نمی‌شوند؛ ردیف قابل پیمایش است
        val scroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    // ───────────────────────── منبع ترجمه و فونت ─────────────────────────

    protected fun buildSourceButton(onChanged: () -> Unit): Button {
        lateinit var b: Button
        fun caption() = AppLang.t("منبع ترجمه: ", "Translation source: ") + ScanPrefs.source(this, feature).title
        b = button(caption(), filled = false) {
            val all = TranslationSource.values()
            val cur = ScanPrefs.source(this, feature)
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("منبع ترجمه — ${feature.title}", "Translation source — ${feature.title}"))
                .setSingleChoiceItems(all.map { it.title }.toTypedArray(), all.indexOf(cur)) { d, i ->
                    ScanPrefs.setSource(this, feature, all[i])
                    b.text = caption()
                    d.dismiss()
                    onChanged()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
        return b
    }

    protected fun buildFontToggle(onChanged: () -> Unit): CheckBox {
        val act = this
        return CheckBox(this).apply {
            text = AppLang.t("نمایش حروف با فونت پیش‌فرض اپلیکیشن", "Show letters with the app's default font")
            textSize = 12.5f
            setTextColor(act.textColor())
            isChecked = ScanPrefs.useAppFont(act)
            setOnCheckedChangeListener { _, on ->
                ScanPrefs.setUseAppFont(act, on)
                onChanged()
            }
        }
    }

    protected fun appTypeface(): Typeface {
        appFontTf?.let { return it }
        val tf = try {
            FontManager.createTypeface(this, FontManager.getSelectedFontFile(this))
        } catch (_: Throwable) {
            Typeface.DEFAULT
        }
        appFontTf = tf
        return tf
    }

    /** متن را با فونت پیش‌فرض اپ (اگر کاربر خواسته) یا فونت خود دبیره نشان می‌دهد. */
    protected fun applyScanFont(tv: TextView, text: CharSequence, ancient: AncientScript?) {
        if (ScanPrefs.useAppFont(this)) {
            val tf = appTypeface()
            tv.typeface = tf
            val paint = Paint().apply { typeface = tf }
            tv.text = AncientGlyphs.style(this, text) { cp -> paint.hasGlyph(String(Character.toChars(cp))) }
        } else {
            tv.typeface = if (ancient != null) glyphTypeface else Typeface.DEFAULT
            tv.text = text
        }
    }

    // ───────────────────────── رندر خودکار و مقایسهٔ شکل حروف ─────────────────────────

    /** رندر و مقایسهٔ شکل حروف اسکن‌شده روشن است؟ (تنظیم در «تنظیمات واژه با دست‌خط») */
    protected fun compareEnabled(): Boolean =
        com.example.persianfontkeyboard.handwriting.HandwritingSettings.scanCompare(this)

    /** فونت دلخواه برای رندر خطّ عمومی (فونت پیش‌فرض برنامه اگر کاربر خواسته)؛ دبیره‌های باستانی همیشه فونت پایه. */
    protected fun renderTypeface(script: com.example.persianfontkeyboard.glyphrender.RenderScript): Typeface? =
        if (!script.isAncient && ScanPrefs.useAppFont(this)) appTypeface() else null

    /** کارت «رندر و مقایسه»: شکل اسکن‌شده ↔ رندر خودکار ↔ دست‌خط من (اگر دارد)، با دکمهٔ جدول آموزشی. */
    protected fun compareCard(
        input: com.example.persianfontkeyboard.glyphrender.ScanWordInput,
        onReplace: ((Int, String) -> Unit)? = null
    ): View =
        com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.compareCard(
            this, input,
            { sc, text -> com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.openTable(this, sc, text) },
            onReplace
        )

    /** دکمهٔ باز کردن جدول آموزشی دبیره‌ها با رندر خودکار متنِ خوانده‌شده. */
    protected fun tableButton(script: com.example.persianfontkeyboard.glyphrender.RenderScript, text: () -> String): Button =
        button(AppLang.t("📖 جدول آموزشی دبیره", "📖 Script learning table"), filled = false) {
            com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.openTable(this, script, text())
        }

    // ───────────────────────── کپی و دانلود ─────────────────────────

    protected fun copyText(labelText: String, text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(labelText, text))
        toast(AppLang.t("کپی شد.", "Copied."))
    }

    protected fun exportContent(
        original: String, translation: String, words: List<SmartTranslateEngine.WordGloss>, scriptTitle: String
    ): String {
        val sb = StringBuilder()
        if (scriptTitle.isNotBlank()) sb.append(AppLang.t("دبیره/زبان: ", "Script/language: ")).append(scriptTitle).append("\n\n")
        sb.append(AppLang.t("متن اصلی:\n", "Original text:\n")).append(original).append("\n\n")
        sb.append(AppLang.t("ترجمه:\n", "Translation:\n")).append(translation).append("\n")
        val lines = words.filter { it.fa.isNotBlank() }
        if (lines.isNotEmpty()) {
            sb.append(AppLang.t("\nواژه‌به‌واژه:\n", "\nWord by word:\n"))
            for (w in lines) {
                sb.append(w.src).append("  ←  ").append(w.fa)
                if (w.phonetic.isNotBlank()) sb.append("  [").append(w.phonetic).append("]")
                sb.append("  (").append(w.origin.fa).append(")\n")
            }
        }
        // آمار متن (واژه، حرف، حرف تکراری…) همراه فایل
        val st = ScanStats.analyzeForTitle(original, scriptTitle)
        if (!st.isEmpty()) {
            sb.append("\n").append(ScanStats.plainReport(st, null, ScanStats.coverageLine(words), null))
        }
        return sb.toString()
    }

    /** ذخیرهٔ فایل متنی در Downloads/DabireIrani (اندروید ۱۰+) یا اشتراک‌گذاری در نسخه‌های پایین‌تر. */
    protected fun downloadText(baseName: String, content: String) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val f = File(cacheDir, "${baseName}_$stamp.txt")
        try {
            f.writeText(content, Charsets.UTF_8)
        } catch (_: Exception) {
            toast(AppLang.t("ذخیرهٔ فایل انجام نشد.", "Saving the file failed."))
            return
        }
        if (MediaExport.isSupported() && MediaExport.saveToDownloads(this, f, "text/plain")) {
            toast(AppLang.t("ذخیره شد: Downloads/DabireIrani/${f.name}", "Saved: Downloads/DabireIrani/${f.name}"))
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, AppLang.t("ذخیره یا اشتراک‌گذاری", "Save or share")))
        } catch (_: Exception) {
            toast(AppLang.t("ذخیرهٔ فایل انجام نشد.", "Saving the file failed."))
        }
    }

    /** ردیف دکمه‌های کپی و دانلود (متن اصلی، ترجمه یا هر دو). */
    protected fun buildExportRow(
        original: () -> String, translation: () -> String,
        words: () -> List<SmartTranslateEngine.WordGloss>, scriptTitle: String,
        onUsed: () -> Unit = {}
    ): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun small(text: String, click: () -> Unit): Button = button(text, filled = false) { click() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        row1.addView(small(AppLang.t("کپی متن اصلی", "Copy original text")) { copyText("original", original()); onUsed() }, lp(0, 1f))
        row1.addView(small(AppLang.t("کپی ترجمه", "Copy translation")) { copyText("translation", translation()); onUsed() }, lp(0, 1f))
        row1.addView(small(AppLang.t("کپی هر دو", "Copy both")) {
            copyText("both", original() + "\n\n" + translation()); onUsed()
        }, lp(0, 1f))
        col.addView(row1, lp(6))
        col.addView(button(AppLang.t("⬇ دانلود (متن اصلی / ترجمه / هر دو)", "⬇ Download (original / translation / both)"), filled = false) {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("دانلود فایل متنی", "Download text file"))
                .setItems(arrayOf(AppLang.t("فقط متن اصلی", "Original text only"), AppLang.t("فقط ترجمه", "Translation only"), AppLang.t("هر دو همراه واژه‌به‌واژه", "Both with word by word"))) { _, i ->
                    when (i) {
                        0 -> downloadText("matn_asli", original())
                        1 -> downloadText("tarjome", translation())
                        else -> downloadText("matn_va_tarjome", exportContent(original(), translation(), words(), scriptTitle))
                    }
                    onUsed()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }, lp(4))
        return col
    }

    // ───────────────────────── کارت نتیجه ─────────────────────────

    /**
     * کارت نتیجهٔ ترجمه: متن اصلی، ترجمه، منبع، واژه‌به‌واژه، کپی/دانلود و ویرایش ترجمه (که یاد گرفته می‌شود).
     */
    protected fun buildResultCard(
        res: SmartTranslateEngine.Outcome,
        script: AncientScript?,
        scriptKey: String,
        scriptTitle: String,
        onCorrected: () -> Unit = {}
    ): LinearLayout {
        val c = card()
        c.addView(label(AppLang.t("متن اصلی", "Original text"), 11.5f, secondary = true))
        c.addView(TextView(this).apply {
            textSize = if (script != null) 26f else 18f
            setTextColor(textColor())
            textDirection = if (script != null && !script.rtl) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_FIRST_STRONG
            applyScanFont(this, res.original, script)
        }, lp(2))

        if (!res.found) {
            c.addView(label(AppLang.t("برای این متن ترجمه‌ای پیدا نشد.", "No translation was found for this text."), 13.5f, bold = true), lp(10))
            c.addView(
                label(AppLang.t("منبع ترجمه را عوض کنید (مثلاً «همهٔ منابع»)، یا خودتان ترجمه را بنویسید تا یاد گرفته شود.", "Change the translation source (for example “All sources”), or write the translation yourself so it's learned."), 12f, secondary = true),
                lp(2)
            )
        } else {
            c.addView(label(AppLang.t("ترجمه  —  منبع: ${res.origin.fa}", "Translation  —  source: ${res.origin.fa}"), 11.5f, secondary = true), lp(10))
            c.addView(label(res.translation, 17f, bold = true), lp(2))
        }
        res.aiError?.let { c.addView(label(AppLang.t("هوش مصنوعی: $it", "AI: $it"), 11.5f, secondary = true), lp(4)) }

        val known = res.words.filter { it.fa.isNotBlank() }
        if (known.size > 1 || (known.size == 1 && known[0].src != res.original)) {
            c.addView(label(AppLang.t("واژه‌به‌واژه", "Word by word"), 11.5f, secondary = true), lp(10))
            for (w in known) {
                val conf = if (w.confidence < 0.99f) AppLang.t("  ~${(w.confidence * 100).toInt()}٪", "  ~${(w.confidence * 100).toInt()}%") else ""
                c.addView(
                    label("${w.src}  ←  ${w.fa}${if (w.phonetic.isNotBlank()) "  [${w.phonetic}]" else ""}   (${w.origin.fa}$conf)", 12.5f),
                    lp(3)
                )
            }
        }

        ScanStats.coverageLine(res.words)?.let { c.addView(label(it, 11.5f, secondary = true), lp(6)) }

        c.addView(
            buildExportRow({ res.original }, { res.translation }, { res.words }, scriptTitle) {
                if (res.found) TranslationMemory.bump(this, scriptKey, res.original)
            }
        )

        // ویرایش ترجمه ← یادگیری
        val edit = input(AppLang.t("ترجمهٔ درست را اینجا بنویسید (یاد گرفته می‌شود)", "Write the correct translation here (it's learned)")).apply { setText(res.translation) }
        c.addView(edit, lp(10))
        c.addView(button(AppLang.t("ثبت اصلاح و یادگیری", "Save correction and learn"), filled = false) {
            val t = edit.text.toString().trim()
            if (t.isEmpty() || res.original.isBlank()) {
                toast(AppLang.t("ترجمه خالی است.", "The translation is empty."))
            } else {
                TranslationMemory.correct(this, scriptKey, res.original, t)
                SmartTranslateEngine.invalidate()
                toast(AppLang.t("یاد گرفته شد؛ دفعهٔ بعد همین ترجمه می‌آید.", "Learned; next time this translation appears."))
                onCorrected()
            }
        }, lp(4))
        return c
    }

    // ───────────────────────── آمار متن (مشترک بین سه بخش) ─────────────────────────

    /** جزئیات آمار باز است؟ با هر بار ساخته‌شدنِ دوبارهٔ صفحه (مثلاً پس از اصلاح یک نشانه) حفظ می‌شود. */
    private var statsDetailsOpen = false

    private fun statTile(value: String, caption: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = android.view.Gravity.CENTER_HORIZONTAL
        background = roundBg(color(com.example.persianfontkeyboard.R.attr.appBackground), 0, 10)
        setPadding(dp(4), dp(8), dp(4), dp(8))
        addView(TextView(this@ScanBaseActivity).apply {
            text = value
            textSize = 22f
            gravity = android.view.Gravity.CENTER
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appAccent))
            setTypeface(Typeface.DEFAULT_BOLD)
        })
        addView(label(caption, 10.5f, secondary = true, center = true))
    }

    private fun statRow(vararg tiles: LinearLayout): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (t in tiles) {
            addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
    }

    /** یک حرف یا واژه با تعداد دقیقش (مثلاً «𐎠 ×3»)؛ با فونت دبیره یا فونت پیش‌فرض اپ. */
    private fun statChip(key: String, times: Int, script: AncientScript?, size: Float): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        background = roundBg(
            color(com.example.persianfontkeyboard.R.attr.appBackground),
            color(com.example.persianfontkeyboard.R.attr.appSecondaryText), 10
        )
        setPadding(dp(8), dp(3), dp(8), dp(3))
        addView(TextView(this@ScanBaseActivity).apply {
            textSize = size
            setTextColor(textColor())
            applyScanFont(this, key, script)
        })
        addView(TextView(this@ScanBaseActivity).apply {
            text = "×${times}"
            textSize = 12f
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appSecondaryText))
            setPadding(dp(4), 0, 0, 0)
        })
    }

    private fun statFlow(items: List<TextStats.Count>, script: AncientScript?, size: Float): WrapLayout = WrapLayout(this).apply {
        hSpacing = dp(6)
        vSpacing = dp(6)
        for (c in items.take(ScanStats.MAX_CHIPS)) addView(statChip(c.key, c.count, script, size))
    }

    /**
     * کارت «آمار متن»: تعداد واژه‌ها، حرف‌ها و حرف‌های تکراری (با تعداد دقیق هر حرف) و اطلاعات تکمیلی.
     * برای «ترجمه AR»، «عکس کتیبه» و «جستجو با عکس کتیبه» یکسان است.
     *
     * @param script دبیرهٔ باستانی ← شمارش دقیق؛ null ← متن فارسی/لاتین (یکدست‌سازی ی/ي، حروف کوچک و بزرگ…)
     * @param scores امتیاز خوانش هر نشانه (فقط عکس کتیبه) برای نمایش اطمینان و نشانه‌های مشکوک
     * @param gloss واژه‌های ترجمه‌شده برای نمایش پوشش فرهنگ
     * @param inDialog جزئیات همیشه باز است و دکمهٔ باز/بسته نمی‌آید
     */
    protected fun buildStatsCard(
        text: String,
        script: AncientScript?,
        scores: FloatArray? = null,
        gloss: List<SmartTranslateEngine.WordGloss>? = null,
        inDialog: Boolean = false
    ): LinearLayout {
        val c = card()
        c.addView(label(AppLang.t("📊 آمار متن", "📊 Text statistics"), 14f, bold = true))
        val r = ScanStats.analyze(text, script)
        if (r.isEmpty()) {
            c.addView(label(AppLang.t("هنوز متنی برای شمارش نیست.", "There is no text to count yet."), 12.5f, secondary = true), lp(6))
            return c
        }
        val q = ScanStats.quality(scores)
        val coverage = ScanStats.coverageLine(gloss)

        c.addView(
            statRow(
                statTile(r.words.toString(), AppLang.t("واژه", "words")),
                statTile(r.letters.toString(), AppLang.t("حرف", "letters")),
                statTile(r.repeatedLetterKinds.toString(), AppLang.t("حرف تکراری", "repeated letters"))
            ),
            lp(8)
        )
        c.addView(
            statRow(
                statTile(r.uniqueWords.toString(), AppLang.t("واژهٔ یکتا", "unique words")),
                statTile(r.uniqueLetters.toString(), AppLang.t("حرف یکتا", "unique letters")),
                statTile(r.lines.toString(), AppLang.t("سطر", "lines"))
            ),
            lp(6)
        )
        ScanStats.qualityLine(q)?.let { c.addView(label(it, 11.5f, secondary = true), lp(8)) }
        coverage?.let { c.addView(label(it, 11.5f, secondary = true), lp(4)) }

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (inDialog || statsDetailsOpen) View.VISIBLE else View.GONE
        }
        fillStatsDetails(details, r, script, q, coverage)
        if (!inDialog) {
            lateinit var toggle: Button
            fun caption() = if (statsDetailsOpen) AppLang.t("▴ بستن جزئیات", "▴ Hide details")
            else AppLang.t("▾ جزئیات (حرف‌های تکراری، واژه‌ها…)", "▾ Details (repeated letters, words…)")
            toggle = button(caption(), filled = false) {
                statsDetailsOpen = !statsDetailsOpen
                details.visibility = if (statsDetailsOpen) View.VISIBLE else View.GONE
                toggle.text = caption()
            }
            c.addView(toggle, lp(8))
        }
        c.addView(details, lp(4))
        return c
    }

    private fun fillStatsDetails(
        box: LinearLayout, r: TextStats.Result, script: AncientScript?,
        q: TextStats.Quality?, coverage: String?
    ) {
        // ۱) حرف‌های تکراری
        box.addView(label(AppLang.t("حرف‌های تکراری (شمارش دقیق)", "Repeated letters (exact count)"), 12f, bold = true), lp(6))
        box.addView(label(ScanStats.repeatedLettersSentence(r), 12.5f), lp(2))
        val rep = r.repeatedLetters()
        if (rep.isNotEmpty()) box.addView(statFlow(rep, script, 20f), lp(6))
        val single = r.singleLetters()
        if (single.isNotEmpty()) {
            box.addView(
                label(AppLang.t("فقط یک‌بار آمده‌اند (${single.size} حرف)", "Appear only once (${single.size} letters)"), 11.5f, secondary = true),
                lp(8)
            )
            box.addView(statFlow(single, script, 18f), lp(4))
        }
        if (r.adjacentRepeats > 0) {
            box.addView(
                label(
                    AppLang.t(
                        "تکرار پشت‌سرهم: ${r.adjacentRepeats} مورد (یک حرف کنارِ خودش در یک واژه)",
                        "Back-to-back repeats: ${r.adjacentRepeats} (a letter next to itself inside a word)"
                    ),
                    12f, bold = true
                ),
                lp(10)
            )
            box.addView(statFlow(r.adjacentLetters, script, 20f), lp(4))
        }
        val top = r.letterFreq.firstOrNull()
        if (top != null) {
            box.addView(TextView(this).apply {
                textSize = 13f
                setTextColor(textColor())
                applyScanFont(
                    this,
                    AppLang.t("پرتکرارترین حرف:  ", "Most frequent letter:  ") + "${top.key} ×${top.count} (${ScanStats.percent(top.percent)})",
                    script
                )
            }, lp(8))
        }

        // ۲) واژه‌ها
        box.addView(label(AppLang.t("واژه‌ها", "Words"), 12f, bold = true), lp(12))
        box.addView(label(ScanStats.repeatedWordsSentence(r), 12.5f), lp(2))
        val repWords = r.repeatedWords()
        if (repWords.isNotEmpty()) box.addView(statFlow(repWords, script, 16f), lp(6))
        if (r.words > 0) {
            box.addView(
                label(
                    AppLang.t(
                        "میانگین ${ScanStats.decimal(r.averageLettersPerWord)} حرف در هر واژه  ·  تنوع واژگان ${ScanStats.percent(r.wordDiversity * 100)}",
                        "Average ${ScanStats.decimal(r.averageLettersPerWord)} letters per word  ·  word diversity ${ScanStats.percent(r.wordDiversity * 100)}"
                    ),
                    12f, secondary = true
                ),
                lp(6)
            )
            box.addView(TextView(this).apply {
                textSize = 13f
                setTextColor(textColor())
                applyScanFont(
                    this,
                    AppLang.t("بلندترین واژه: ${r.longestWord} (${r.longestLetters} حرف)", "Longest word: ${r.longestWord} (${r.longestLetters} letters)") + "\n" +
                        AppLang.t("کوتاه‌ترین واژه: ${r.shortestWord} (${r.shortestLetters} حرف)", "Shortest word: ${r.shortestWord} (${r.shortestLetters} letters)"),
                    script
                )
            }, lp(4))

            val shown = r.wordList.take(ScanStats.MAX_LISTED_WORDS)
            val list = StringBuilder()
            for ((i, w) in shown.withIndex()) {
                list.append(i + 1).append(") ").append(w.text).append("  —  ")
                    .append(AppLang.t("${w.letters} حرف", "${w.letters} letters")).append('\n')
            }
            if (r.wordList.size > shown.size) list.append("…  (+${r.wordList.size - shown.size})")
            box.addView(label(AppLang.t("واژه‌ها به ترتیب", "Words in order"), 11.5f, secondary = true), lp(8))
            box.addView(TextView(this).apply {
                textSize = 13f
                setTextColor(textColor())
                applyScanFont(this, list.toString().trimEnd(), script)
            }, lp(2))
        }

        // ۳) نویسه‌ها و بقیه
        val more = StringBuilder()
        more.append(AppLang.t("نویسه‌ها: ${r.charsWithSpaces} (بدون فاصله: ${r.charsNoSpaces})", "Characters: ${r.charsWithSpaces} (without spaces: ${r.charsNoSpaces})"))
        if (r.digits > 0 || r.numberTokens > 0) {
            more.append('\n').append(AppLang.t("رقم‌ها: ${r.digits}  ·  عددها: ${r.numberTokens}", "Digits: ${r.digits}  ·  Numbers: ${r.numberTokens}"))
        }
        if (r.punctuation > 0) {
            more.append('\n').append(AppLang.t("نشانه‌گذاری و نمادها: ${r.punctuation}", "Punctuation and symbols: ${r.punctuation}"))
        }
        if (r.dividers > 0) {
            more.append('\n').append(AppLang.t("جداکنندهٔ واژه: ${r.dividers}", "Word dividers: ${r.dividers}"))
        }
        box.addView(label(more.toString(), 12f, secondary = true), lp(10))
        box.addView(label(ScanStats.methodNote(script != null), 11f, secondary = true), lp(8))

        // ۴) کپی و دانلود
        val report = { ScanStats.plainReport(r, q, coverage, script?.title) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("کپی آمار", "Copy statistics"), filled = false) { copyText("stats", report()) }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }, lp(0, 1f))
        row.addView(button(AppLang.t("⬇ دانلود آمار", "⬇ Download statistics"), filled = false) { downloadText("amar_matn", report()) }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }, lp(0, 1f))
        box.addView(row, lp(8))
    }

    /** آمار کامل در یک پنجره؛ برای صفحه‌هایی که جای کمی دارند (مثل دوربین AR). */
    protected fun showStatsDialog(
        text: String,
        script: AncientScript?,
        scores: FloatArray? = null,
        gloss: List<SmartTranslateEngine.WordGloss>? = null
    ) {
        val sv = android.widget.ScrollView(this)
        sv.addView(buildStatsCard(text, script, scores, gloss, inDialog = true), -1, -2)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("آمار متن", "Text statistics"))
            .setView(sv)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ───────────────────────── آمار یادگیری ─────────────────────────

    protected fun showLearningDialog() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("یادگیری موتور", "Engine learning"))
            .setMessage(TranslationMemory.summary(this))
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("فایل یادگیری", "Learning file")) { _, _ -> showLearningFileMenu() }
            .setNegativeButton(AppLang.t("پاک کردن یادگیری", "Clear learning")) { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("پاک کردن یادگیری؟", "Clear learning?"))
                    .setMessage(AppLang.t("همهٔ ترجمه‌های ذخیره‌شده، اصلاح‌ها و نمونه‌های شکل نشانه‌ها پاک می‌شود.", "All saved translations, corrections and sign-shape samples are cleared."))
                    .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ ->
                        TranslationMemory.reset(this)
                        SmartTranslateEngine.invalidate()
                        toast(AppLang.t("یادگیری پاک شد.", "Learning cleared."))
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
            .showStyled()
    }

    // ───────────────────────── فایل یادگیری ─────────────────────────

    private fun showLearningFileMenu() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("فایل یادگیری", "Learning file"))
            .setItems(
                arrayOf(
                    AppLang.t("💾 ذخیره یادگیری من در فایل", "💾 Save my learning to a file"),
                    AppLang.t("📤 فرستادن فایل یادگیری به دیگران", "📤 Send the learning file to others"),
                    AppLang.t("📥 استفاده از فایل یادگیری دیگران", "📥 Use others' learning file"),
                    AppLang.t("☁️ فایل‌های من در مخزن عمومی (گیت‌هاب)", "☁️ My files in the public repository (GitHub)"),
                    AppLang.t("🌐 یادگیری دیگران در مخزن عمومی", "🌐 Others' learning in the public repository"),
                    AppLang.t("↩️ ادغام‌های من (بازگردانی)", "↩️ My merges (undo)")
                )
            ) { _, i ->
                when (i) {
                    4 -> startActivity(Intent(this, LearningBrowseActivity::class.java))
                    5 -> showLearningImports(this)
                    0 -> exportLearning.launch(LearningExchange.suggestedFileName())
                    1 -> shareLearningFile()
                    3 -> startActivity(Intent(this, LearningFilesActivity::class.java))
                    else -> importLearning.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun writeLearningTo(uri: android.net.Uri) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val json = LearningExchange.buildJson(this@ScanBaseActivity)
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Throwable) {
                    false
                }
            }
            toast(if (ok) AppLang.t("یادگیری در فایل ذخیره شد.", "Learning saved to a file.") else AppLang.t("ذخیرهٔ فایل انجام نشد.", "Saving the file failed."))
        }
    }

    private fun shareLearningFile() {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    File(cacheDir, LearningExchange.suggestedFileName()).also {
                        it.writeText(LearningExchange.buildJson(this@ScanBaseActivity), Charsets.UTF_8)
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            if (file == null) { toast(AppLang.t("ساخت فایل انجام نشد.", "Creating the file failed.")); return@launch }
            try {
                val uri = FileProvider.getUriForFile(this@ScanBaseActivity, "$packageName.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, AppLang.t("فرستادن فایل یادگیری", "Send the learning file")))
            } catch (_: Throwable) {
                toast(AppLang.t("اشتراک‌گذاری انجام نشد.", "Sharing failed."))
            }
        }
    }

    private fun confirmImportLearning(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("استفاده از فایل یادگیری", "Use a learning file"))
            .setMessage(
                AppLang.t("ترجمه‌ها، اصلاح‌ها و شکل نشانه‌های این فایل با یادگیری شما ادغام می‌شود. ", "The translations, corrections and sign shapes of this file are merged with your learning. ") +
                    AppLang.t("اصلاح‌های دستیِ خودتان تغییر نمی‌کند. فقط فایل‌های افراد مطمئن را بگیرید.", "Your own manual corrections don't change. Only take files from trusted people.")
            )
            .setPositiveButton(AppLang.t("ادغام کن", "Merge")) { _, _ -> importLearningFrom(uri) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun importLearningFrom(uri: android.net.Uri) {
        lifecycleScope.launch {
            val result = withContext<Result<LearningExchange.ImportResult>>(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(LearningExchange.MAX_BYTES + 1) }
                        ?: throw IllegalArgumentException(AppLang.t("فایل باز نشد.", "The file couldn't be opened."))
                    if (bytes.size > LearningExchange.MAX_BYTES) throw IllegalArgumentException(AppLang.t("فایل خیلی بزرگ است.", "The file is too large."))
                    Result.success(LearningExchange.importJson(this@ScanBaseActivity, String(bytes, Charsets.UTF_8)))
                } catch (e: IllegalArgumentException) {
                    Result.failure(e)
                } catch (e: Throwable) {
                    Result.failure(IllegalArgumentException(AppLang.t("فایل خوانده نشد.", "The file couldn't be read.")))
                }
            }
            result.onSuccess { r ->
                toast(
                    if (r.total == 0) AppLang.t("چیز تازه‌ای در این فایل نبود.", "There was nothing new in this file.")
                    else AppLang.t("اضافه شد: ${r.translations} ترجمه، ${r.ocrFixes} اصلاح متن، ${r.glyphs} نمونه شکل نشانه.", "Added: ${r.translations} translations, ${r.ocrFixes} text corrections, ${r.glyphs} sign-shape samples.")
                )
            }.onFailure { toast(it.message ?: AppLang.t("بارگذاری انجام نشد.", "Loading failed.")) }
        }
    }

    /** خواندن حداکثر [max] بایت از ورودی (readNBytes در همهٔ نسخه‌های اندروید نیست). */
    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < max) {
            val n = read(buf, 0, minOf(buf.size, max - total))
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}
