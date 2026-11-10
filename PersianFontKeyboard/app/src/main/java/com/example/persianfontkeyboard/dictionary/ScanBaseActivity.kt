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

/**
 * پایهٔ مشترک سه بخش «ترجمه با واقعیت افزوده»، «عکس کتیبه» و «جستجو با عکس کتیبه»:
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
        else -> Intent(this, InscriptionSearchActivity::class.java)
            .putExtra(InscriptionSearchActivity.EXTRA_MODE, f.key)
    }

    protected fun buildModeBar(): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val shortTitles = mapOf(
            ScanFeature.AR_LIVE to "📷 ترجمه AR",
            ScanFeature.INSCRIPTION_PHOTO to "🗿 عکس کتیبه",
            ScanFeature.INSCRIPTION_SEARCH to "🔎 جستجو با عکس کتیبه"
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
            b.setPadding(dp(4), 0, dp(4), 0)
            row.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
        }
        return row
    }

    // ───────────────────────── منبع ترجمه و فونت ─────────────────────────

    protected fun buildSourceButton(onChanged: () -> Unit): Button {
        lateinit var b: Button
        fun caption() = "منبع ترجمه: " + ScanPrefs.source(this, feature).title
        b = button(caption(), filled = false) {
            val all = TranslationSource.values()
            val cur = ScanPrefs.source(this, feature)
            AlertDialog.Builder(this)
                .setTitle("منبع ترجمه — ${feature.title}")
                .setSingleChoiceItems(all.map { it.title }.toTypedArray(), all.indexOf(cur)) { d, i ->
                    ScanPrefs.setSource(this, feature, all[i])
                    b.text = caption()
                    d.dismiss()
                    onChanged()
                }
                .setNegativeButton("بستن", null)
                .showStyled()
        }
        return b
    }

    protected fun buildFontToggle(onChanged: () -> Unit): CheckBox {
        val act = this
        return CheckBox(this).apply {
            text = "نمایش حروف با فونت پیش‌فرض اپلیکیشن"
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

    // ───────────────────────── کپی و دانلود ─────────────────────────

    protected fun copyText(labelText: String, text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(labelText, text))
        toast("کپی شد.")
    }

    protected fun exportContent(
        original: String, translation: String, words: List<SmartTranslateEngine.WordGloss>, scriptTitle: String
    ): String {
        val sb = StringBuilder()
        if (scriptTitle.isNotBlank()) sb.append("دبیره/زبان: ").append(scriptTitle).append("\n\n")
        sb.append("متن اصلی:\n").append(original).append("\n\n")
        sb.append("ترجمه:\n").append(translation).append("\n")
        val lines = words.filter { it.fa.isNotBlank() }
        if (lines.isNotEmpty()) {
            sb.append("\nواژه‌به‌واژه:\n")
            for (w in lines) {
                sb.append(w.src).append("  ←  ").append(w.fa)
                if (w.phonetic.isNotBlank()) sb.append("  [").append(w.phonetic).append("]")
                sb.append("  (").append(w.origin.fa).append(")\n")
            }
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
            toast("ذخیرهٔ فایل انجام نشد.")
            return
        }
        if (MediaExport.isSupported() && MediaExport.saveToDownloads(this, f, "text/plain")) {
            toast("ذخیره شد: Downloads/DabireIrani/${f.name}")
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "ذخیره یا اشتراک‌گذاری"))
        } catch (_: Exception) {
            toast("ذخیرهٔ فایل انجام نشد.")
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
        row1.addView(small("کپی متن اصلی") { copyText("original", original()); onUsed() }, lp(0, 1f))
        row1.addView(small("کپی ترجمه") { copyText("translation", translation()); onUsed() }, lp(0, 1f))
        row1.addView(small("کپی هر دو") {
            copyText("both", original() + "\n\n" + translation()); onUsed()
        }, lp(0, 1f))
        col.addView(row1, lp(6))
        col.addView(button("⬇ دانلود (متن اصلی / ترجمه / هر دو)", filled = false) {
            AlertDialog.Builder(this)
                .setTitle("دانلود فایل متنی")
                .setItems(arrayOf("فقط متن اصلی", "فقط ترجمه", "هر دو همراه واژه‌به‌واژه")) { _, i ->
                    when (i) {
                        0 -> downloadText("matn_asli", original())
                        1 -> downloadText("tarjome", translation())
                        else -> downloadText("matn_va_tarjome", exportContent(original(), translation(), words(), scriptTitle))
                    }
                    onUsed()
                }
                .setNegativeButton("انصراف", null)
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
        c.addView(label("متن اصلی", 11.5f, secondary = true))
        c.addView(TextView(this).apply {
            textSize = if (script != null) 26f else 18f
            setTextColor(textColor())
            textDirection = if (script != null && !script.rtl) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_FIRST_STRONG
            applyScanFont(this, res.original, script)
        }, lp(2))

        if (!res.found) {
            c.addView(label("برای این متن ترجمه‌ای پیدا نشد.", 13.5f, bold = true), lp(10))
            c.addView(
                label("منبع ترجمه را عوض کنید (مثلاً «همهٔ منابع»)، یا خودتان ترجمه را بنویسید تا یاد گرفته شود.", 12f, secondary = true),
                lp(2)
            )
        } else {
            c.addView(label("ترجمه  —  منبع: ${res.origin.fa}", 11.5f, secondary = true), lp(10))
            c.addView(label(res.translation, 17f, bold = true), lp(2))
        }
        res.aiError?.let { c.addView(label("هوش مصنوعی: $it", 11.5f, secondary = true), lp(4)) }

        val known = res.words.filter { it.fa.isNotBlank() }
        if (known.size > 1 || (known.size == 1 && known[0].src != res.original)) {
            c.addView(label("واژه‌به‌واژه", 11.5f, secondary = true), lp(10))
            for (w in known) {
                val conf = if (w.confidence < 0.99f) "  ~${(w.confidence * 100).toInt()}٪" else ""
                c.addView(
                    label("${w.src}  ←  ${w.fa}${if (w.phonetic.isNotBlank()) "  [${w.phonetic}]" else ""}   (${w.origin.fa}$conf)", 12.5f),
                    lp(3)
                )
            }
        }

        c.addView(
            buildExportRow({ res.original }, { res.translation }, { res.words }, scriptTitle) {
                if (res.found) TranslationMemory.bump(this, scriptKey, res.original)
            }
        )

        // ویرایش ترجمه ← یادگیری
        val edit = input("ترجمهٔ درست را اینجا بنویسید (یاد گرفته می‌شود)").apply { setText(res.translation) }
        c.addView(edit, lp(10))
        c.addView(button("ثبت اصلاح و یادگیری", filled = false) {
            val t = edit.text.toString().trim()
            if (t.isEmpty() || res.original.isBlank()) {
                toast("ترجمه خالی است.")
            } else {
                TranslationMemory.correct(this, scriptKey, res.original, t)
                SmartTranslateEngine.invalidate()
                toast("یاد گرفته شد؛ دفعهٔ بعد همین ترجمه می‌آید.")
                onCorrected()
            }
        }, lp(4))
        return c
    }

    // ───────────────────────── آمار یادگیری ─────────────────────────

    protected fun showLearningDialog() {
        AlertDialog.Builder(this)
            .setTitle("یادگیری موتور")
            .setMessage(TranslationMemory.summary(this))
            .setPositiveButton("بستن", null)
            .setNeutralButton("فایل یادگیری") { _, _ -> showLearningFileMenu() }
            .setNegativeButton("پاک کردن یادگیری") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("پاک کردن یادگیری؟")
                    .setMessage("همهٔ ترجمه‌های ذخیره‌شده، اصلاح‌ها و نمونه‌های شکل نشانه‌ها پاک می‌شود.")
                    .setPositiveButton("پاک شود") { _, _ ->
                        TranslationMemory.reset(this)
                        SmartTranslateEngine.invalidate()
                        toast("یادگیری پاک شد.")
                    }
                    .setNegativeButton("انصراف", null)
                    .showStyled()
            }
            .showStyled()
    }

    // ───────────────────────── فایل یادگیری ─────────────────────────

    private fun showLearningFileMenu() {
        AlertDialog.Builder(this)
            .setTitle("فایل یادگیری")
            .setItems(
                arrayOf(
                    "💾 ذخیره یادگیری من در فایل",
                    "📤 فرستادن فایل یادگیری به دیگران",
                    "📥 استفاده از فایل یادگیری دیگران",
                    "☁️ فایل‌های من در مخزن عمومی (گیت‌هاب)",
                    "🌐 یادگیری دیگران در مخزن عمومی",
                    "↩️ ادغام‌های من (بازگردانی)"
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
            .setNegativeButton("انصراف", null)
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
            toast(if (ok) "یادگیری در فایل ذخیره شد." else "ذخیرهٔ فایل انجام نشد.")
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
            if (file == null) { toast("ساخت فایل انجام نشد."); return@launch }
            try {
                val uri = FileProvider.getUriForFile(this@ScanBaseActivity, "$packageName.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, "فرستادن فایل یادگیری"))
            } catch (_: Throwable) {
                toast("اشتراک‌گذاری انجام نشد.")
            }
        }
    }

    private fun confirmImportLearning(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle("استفاده از فایل یادگیری")
            .setMessage(
                "ترجمه‌ها، اصلاح‌ها و شکل نشانه‌های این فایل با یادگیری شما ادغام می‌شود. " +
                    "اصلاح‌های دستیِ خودتان تغییر نمی‌کند. فقط فایل‌های افراد مطمئن را بگیرید."
            )
            .setPositiveButton("ادغام کن") { _, _ -> importLearningFrom(uri) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun importLearningFrom(uri: android.net.Uri) {
        lifecycleScope.launch {
            val result = withContext<Result<LearningExchange.ImportResult>>(Dispatchers.IO) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(LearningExchange.MAX_BYTES + 1) }
                        ?: throw IllegalArgumentException("فایل باز نشد.")
                    if (bytes.size > LearningExchange.MAX_BYTES) throw IllegalArgumentException("فایل خیلی بزرگ است.")
                    Result.success(LearningExchange.importJson(this@ScanBaseActivity, String(bytes, Charsets.UTF_8)))
                } catch (e: IllegalArgumentException) {
                    Result.failure(e)
                } catch (e: Throwable) {
                    Result.failure(IllegalArgumentException("فایل خوانده نشد."))
                }
            }
            result.onSuccess { r ->
                toast(
                    if (r.total == 0) "چیز تازه‌ای در این فایل نبود."
                    else "اضافه شد: ${r.translations} ترجمه، ${r.ocrFixes} اصلاح متن، ${r.glyphs} نمونه شکل نشانه."
                )
            }.onFailure { toast(it.message ?: "بارگذاری انجام نشد.") }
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
