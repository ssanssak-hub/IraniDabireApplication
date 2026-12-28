package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.GlyphLearning
import com.example.persianfontkeyboard.InscriptionReader
import android.graphics.Bitmap
import com.example.persianfontkeyboard.glyphrender.GlyphClusters
import com.example.persianfontkeyboard.glyphrender.ReadResult
import com.example.persianfontkeyboard.glyphrender.RenderScript
import com.example.persianfontkeyboard.glyphrender.ScanLetter
import com.example.persianfontkeyboard.glyphrender.ScanTextReader
import com.example.persianfontkeyboard.glyphrender.ScanWordInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «عکس کتیبه» و «جستجو با عکس کتیبه» (دو حالت یک صفحه، متصل به «ترجمه با واقعیت افزوده»).
 *
 *  • عکس را از گالری بدهید یا بگیرید؛ نشانه‌ها خوانده می‌شوند و هر نشانه قابل اصلاح یا حذف است.
 *  • حالت «عکس کتیبه»: متن خوانده‌شده ترجمه می‌شود (منبع: دیکشنری آفلاین/آنلاین/هوش مصنوعی/همه)، با کپی و دانلود.
 *  • حالت «جستجو با عکس کتیبه»: واژه‌های نزدیک در دیکشنری‌ها (و در صورت انتخاب منبع، آنلاین و هوش مصنوعی) پیشنهاد می‌شوند.
 *  • هر اصلاح و تأیید شما شکل نشانه را یاد می‌گیرد و خواندن‌های بعدی (از جمله دوربین زنده) دقیق‌تر می‌شود.
 */
class InscriptionSearchActivity : ScanBaseActivity() {

    companion object {
        const val EXTRA_MODE = "scan_mode"
        const val EXTRA_IMAGE_URI = "scan_image_uri"
        const val EXTRA_SCRIPT = "scan_script"
        private const val PREF_SCRIPT = "insc_script"
        /** علامت سطرهایی که کاربر خودش با کیبورد افزوده است. */
        private const val CUSTOM_NOTE = "افزوده‌شده توسط کاربر"
    }

    override val feature: ScanFeature by lazy {
        if (intent.getStringExtra(EXTRA_MODE) == ScanFeature.INSCRIPTION_PHOTO.key) ScanFeature.INSCRIPTION_PHOTO
        else ScanFeature.INSCRIPTION_SEARCH
    }

    override fun screenTitle(): String = feature.title

    private lateinit var repo: DictionaryRepository
    private lateinit var tf: android.graphics.Typeface
    private lateinit var scriptBtn: Button
    private lateinit var out: LinearLayout

    private var script = AncientScript.OLD_PERSIAN

    /** خط عمومی انتخاب‌شده (لاتین یا فارسی/عربی)؛ null = یکی از دبیره‌های باستانی ([script]). */
    private var gscript: RenderScript? = null
    private var textBmp: Bitmap? = null
    private var textRead: ReadResult? = null
    private var textEdited: String? = null
    private var textTransBox: LinearLayout? = null
    private var textOutcome: SmartTranslateEngine.Outcome? = null
    private var textOutcomeKey = ""
    private var textAutoDone = false

    private fun curTitle(): String = gscript?.title ?: script.title

    private fun applyScriptId(id: String?) {
        val rs = RenderScript.byId(id) ?: return
        val a = rs.ancient
        if (a != null) { script = a; gscript = null } else gscript = rs
    }
    private var result: InscriptionReader.Result? = null
    private var sel = IntArray(0)
    private val removed = HashSet<Int>()
    private val ignored = HashSet<Int>()
    private var words: List<WordEntity> = emptyList()

    // ترجمه (حالت عکس کتیبه)
    private var translationBox: LinearLayout? = null
    private var translateJob: Job? = null
    private var outcome: SmartTranslateEngine.Outcome? = null
    private var outcomeKey = ""
    private var translating = false
    private var autoTranslate = false

    // یادگیری ضمنی: هر ترکیب انتخاب فقط یک‌بار تأیید می‌شود
    private var confirmedSig = ""

    private var captureUri: Uri? = null

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) analyze(uri)
        }

    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) captureUri?.let { analyze(it) }
        }

    private val camPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) launchCapture()
            else toast(AppLang.t("برای گرفتن عکس اجازهٔ دوربین لازم است؛ می‌توانید عکس را از گالری انتخاب کنید.", "Camera permission is needed to take a photo; you can choose a photo from the gallery."))
        }

    private val scriptKey: String get() = script.name

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        tf = com.example.persianfontkeyboard.AncientGlyphs.baseTypeface(this) ?: android.graphics.Typeface.DEFAULT
        applyScriptId(getSharedPreferences("dictionary_prefs", MODE_PRIVATE).getString(PREF_SCRIPT, null))
        intent.getStringExtra(EXTRA_SCRIPT)?.let { applyScriptId(it) }
        addBarAction(AppLang.t("یادگیری", "Learning")) { showLearningDialog() }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(buildModeBar(), lp(0))
        content.addView(
            label(
                if (feature == ScanFeature.INSCRIPTION_PHOTO)
                    AppLang.t("عکس کتیبه را بدهید؛ نشانه‌ها خوانده و متن ترجمه می‌شود. نشانهٔ اشتباه را لمس و اصلاح کنید تا موتور یاد بگیرد.", "Give a photo of an inscription; the signs are read and the text translated. Tap a wrong sign and correct it so the engine learns.")
                else
                    AppLang.t("عکس کتیبه را بدهید؛ نشانه‌ها خوانده می‌شوند و واژه‌های نزدیک پیشنهاد می‌شوند. بهترین نتیجه: عکس نزدیک، نور یکنواخت و فقط یک یا چند سطر.", "Give a photo of an inscription; the signs are read and nearby words are suggested. Best result: a close photo, even light and only one or a few lines."),
                12.5f, secondary = true
            ),
            lp(10)
        )
        scriptBtn = button(AppLang.t("خط: ${curTitle()}", "Script: ${curTitle()}"), filled = false) { chooseScript() }
        content.addView(scriptBtn, lp(8))
        content.addView(buildSourceButton { onSourceChanged() }, lp(4))
        content.addView(buildFontToggle { if (result != null || textRead != null) render() }, lp(2))
        content.addView(android.widget.CheckBox(this).apply {
            text = AppLang.t("🪄 بهبود عکس پیش از خواندن (روشنایی یکنواخت، کنتراست، صاف‌کردن کجی)", "🪄 Enhance the photo before reading (even light, contrast, straighten)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = ScanPrefs.enhancePhoto(this@InscriptionSearchActivity)
            setOnCheckedChangeListener { _, on ->
                ScanPrefs.setEnhancePhoto(this@InscriptionSearchActivity, on)
                lastUri?.let { analyze(it) }
            }
        }, lp(2))
        content.addView(android.widget.CheckBox(this).apply {
            text = AppLang.t("🧹 لکه‌ها، خط‌ها و شکل‌هایی که حرف نیستند نادیده گرفته شوند", "🧹 Ignore specks, lines and shapes that aren't letters")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = ArDetect.cleanShapes(this@InscriptionSearchActivity)
            setOnCheckedChangeListener { _, on ->
                ArDetect.setCleanShapes(this@InscriptionSearchActivity, on)
                lastUri?.let { analyze(it) }
            }
        }, lp(2))
        val pickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pickRow.addView(button(AppLang.t("🖼 انتخاب عکس", "🖼 Choose photo")) { pickImage.launch("image/*") }, lp(0, 1f))
        pickRow.addView(button(AppLang.t("📷 گرفتن عکس", "📷 Take photo")) { captureClicked() }, lp(0, 1f))
        content.addView(pickRow, lp(6))
        out = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(out, lp(10))

        intent.getStringExtra(EXTRA_IMAGE_URI)?.let { analyze(Uri.parse(it)) }
    }

    private fun onSourceChanged() {
        outcome = null
        outcomeKey = ""
        textOutcome = null
        textOutcomeKey = ""
        textAutoDone = false
        if (result != null || textRead != null) {
            autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
            render()
        }
    }

    // ───────────────────────── دبیره و دوربین ─────────────────────────

    private fun chooseScript() {
        val all = RenderScript.all()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("خط یا دبیرهٔ نوشته", "Script of the writing"))
            .setItems(all.map { it.title }.toTypedArray()) { _, i ->
                applyScriptId(all[i].id)
                scriptBtn.text = AppLang.t("خط: ${curTitle()}", "Script: ${curTitle()}")
                getSharedPreferences("dictionary_prefs", MODE_PRIVATE).edit().putString(PREF_SCRIPT, all[i].id).apply()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun captureClicked() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchCapture()
        } else {
            camPerm.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCapture() {
        try {
            val f = File(cacheDir, "insc_capture.jpg")
            if (!f.exists()) f.createNewFile()
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            captureUri = uri
            takePhoto.launch(uri)
        } catch (_: Exception) {
            toast(AppLang.t("دوربین باز نشد؛ عکس را از گالری انتخاب کنید.", "The camera didn't open; choose a photo from the gallery."))
        }
    }

    // ───────────────────────── تحلیل عکس ─────────────────────────

    private var lastUri: Uri? = null

    private fun analyze(uri: Uri) {
        lastUri = uri
        if (gscript != null) { analyzeText(uri); return }
        textRead = null
        out.removeAllViews()
        translateJob?.cancel()
        outcome = null; outcomeKey = ""; confirmedSig = ""
        out.addView(label(AppLang.t("در حال خواندن نشانه‌ها از عکس…", "Reading the signs from the photo…"), 13f, center = true, secondary = true), lp(16))
        val sc = script
        lifecycleScope.launch {
            val res = runSafely {
                withContext(Dispatchers.Default) { InscriptionReader.read(applicationContext, uri, tf, sc) }
            }.getOrNull()
            if (res == null) {
                out.removeAllViews()
                out.addView(label(AppLang.t("عکس خوانده نشد؛ عکس دیگری را امتحان کنید.", "The photo couldn't be read; try another photo."), 13f, center = true), lp(16))
                return@launch
            }
            words = runSafely { repo.wordsForScript(sc) }.getOrNull().orEmpty()
            result = res
            sel = IntArray(res.items.size)
            removed.clear()
            ignored.clear()
            if (ArDetect.cleanShapes(applicationContext)) {
                // شکل‌هایی که به هیچ حرفی شبیه نیستند کنار می‌روند (قابل بازگرداندن)
                res.items.indices.filterTo(ignored) { (res.items[it].cands.firstOrNull()?.score ?: 0f) < 0.40f }
                removed.addAll(ignored)
            }
            autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
            render()
        }
    }

    // ───────────────────────── گروه‌بندی و متن ─────────────────────────

    private fun groups(): List<List<Int>> {
        val r = result ?: return emptyList()
        return InscriptionGrouping.groups(r.items, sel, removed, script.rtl)
    }

    /** امتیاز خوانشِ نشانهٔ انتخاب‌شدهٔ هر نشانهٔ نگه‌داشته‌شده (برای آمار اطمینان). */
    private fun signScores(): FloatArray {
        val r = result ?: return FloatArray(0)
        val list = ArrayList<Float>()
        for (i in r.items.indices) {
            if (i in removed) continue
            val cand = r.items[i].cands.getOrNull(sel[i]) ?: continue
            list.add(cand.score)
        }
        return list.toFloatArray()
    }

    private fun textOf(g: List<Int>) = InscriptionGrouping.textOf(result!!.items, sel, g)
    private fun latinOf(g: List<Int>) = InscriptionGrouping.latinOf(result!!.items, sel, g)

    // ───────────────────────── یادگیری ─────────────────────────

    private fun selectionSig(): String = sel.indices.filter { it !in removed }.joinToString(",") { "$it:${sel[it]}" }

    /** کاربر نتیجه را پذیرفته (کپی، دانلود، باز کردن واژه…)؛ شکل نشانه‌های انتخاب‌شده تأیید و یاد گرفته می‌شود. */
    private fun confirmAll() {
        val r = result ?: return
        val sig = selectionSig()
        if (sig == confirmedSig) return
        confirmedSig = sig
        val sc = script
        for (i in r.items.indices) {
            if (i in removed) continue
            val item = r.items[i]
            val e = item.cands.getOrNull(sel[i])?.entry ?: continue
            GlyphLearning.learn(this, sc, e.text, item.grid, item.aspect, 1)
        }
    }

    private fun applyChoice(i: Int, which: Int) {
        val r = result ?: return
        val item = r.items[i]
        if (which != sel[i]) {
            val newE = item.cands[which].entry
            val oldE = item.cands.getOrNull(sel[i])?.entry
            GlyphLearning.learn(this, script, newE.text, item.grid, item.aspect, 2)
            if (oldE != null) GlyphLearning.unlearn(this, script, oldE.text, item.grid, item.aspect)
            sel[i] = which
            confirmedSig = ""
            outcome = null; outcomeKey = ""
            SmartTranslateEngine.invalidate()
        }
        render()
    }

    // ───────────────────────── ترجمه (حالت عکس کتیبه) ─────────────────────────

    private fun currentKey(): String = groups().joinToString(" ") { textOf(it) }

    private fun runTranslation() {
        val r = result ?: return
        val gs = groups()
        if (gs.isEmpty()) return
        val key = currentKey()
        val tokens = InscriptionGrouping.toTokens(r.items, sel, gs)
        val src = ScanPrefs.source(this, feature)
        val lang = repo.languageIdFor(script)
        translateJob?.cancel()
        translating = true
        fillTranslationBox()
        translateJob = lifecycleScope.launch {
            val oc = SmartTranslateEngine.translate(
                this@InscriptionSearchActivity, tokens, script, lang, src, true, script.title
            )
            translating = false
            outcome = oc
            outcomeKey = key
            fillTranslationBox()
        }
    }

    private fun fillTranslationBox() {
        val box = translationBox ?: return
        box.removeAllViews()
        val oc = outcome
        when {
            translating -> box.addView(
                label(AppLang.t("در حال ترجمه با «${ScanPrefs.source(this, feature).title}»…", "Translating with “${ScanPrefs.source(this, feature).title}”…"), 13f, center = true, secondary = true), lp(8)
            )
            oc != null && outcomeKey == currentKey() -> box.addView(
                buildResultCard(oc, script, scriptKey, script.title) { runTranslation() }, lp(8)
            )
            else -> box.addView(button(AppLang.t("🌐 ترجمهٔ متن (${ScanPrefs.source(this, feature).title})", "🌐 Translate text (${ScanPrefs.source(this, feature).title})")) { runTranslation() }, lp(8))
        }
    }

    // ───────────────────────── نمایش ─────────────────────────

    private fun render() {
        if (gscript != null) { renderText(); return }
        val r = result ?: return
        out.removeAllViews()
        translationBox = null
        out.addView(ImageView(this).apply {
            setImageBitmap(r.preview)
            adjustViewBounds = true
            maxHeight = dp(180)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(-1, -2))

        if (ignored.isNotEmpty()) {
            out.addView(button(AppLang.t("↩ بازگرداندن ${ignored.size} شکل نادیده‌گرفته‌شده", "↩ Restore ${ignored.size} ignored shapes"), filled = false) {
                removed.removeAll(ignored)
                ignored.clear()
                render()
            }, lp(6))
        }

        if (r.items.isEmpty()) {
            out.addView(
                label(AppLang.t("نشانه‌ای شناسایی نشد. عکس نزدیک‌تر و با نور یکنواخت‌تر بگیرید و فقط خود نوشته را در کادر بگذارید.", "No sign was recognized. Take a closer photo with more even light and put only the writing itself in the frame."), 13f, center = true),
                lp(14)
            )
            return
        }

        out.addView(label(AppLang.t("نشانه‌های شناسایی‌شده (برای اصلاح یا حذف، هر نشانه را لمس کنید)", "Recognized signs (tap each sign to correct or remove it)"), 11.5f, secondary = true), lp(10))
        val lines = r.items.indices.filter { it !in removed }.groupBy { r.items[it].line }
        for ((_, idxs) in lines) {
            val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for (i in idxs) row.addView(chip(i), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
            hs.addView(row)
            out.addView(hs, lp(6))
        }

        val gs = groups()
        if (gs.isEmpty()) return
        val fullText = gs.joinToString("  ") { textOf(it) }
        val fullLatin = gs.joinToString("  ") { latinOf(it) }
        out.addView(label(AppLang.t("متن خوانده‌شده", "Text read"), 11.5f, secondary = true), lp(14))
        out.addView(TextView(this).apply {
            textSize = 28f
            textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appText))
            applyScanFont(this, fullText, script)
        }, lp(2))
        out.addView(label(fullLatin, 13f, secondary = true).apply { textDirection = View.TEXT_DIRECTION_LTR }, lp(2))

        // آمار متن (واژه، حرف، حرف‌های تکراری، اطمینان خوانش)؛ مشترک با ترجمه AR
        out.addView(buildStatsCard(fullText, script, signScores()), lp(10))
        out.addView(tableButton(RenderScript.of(script)) { fullText }, lp(6))
        if (compareEnabled()) renderCompare(gs)

        if (feature == ScanFeature.INSCRIPTION_PHOTO) {
            renderPhotoMode()
        } else {
            renderSearchMode(gs, fullText, fullLatin)
        }
    }

    private fun renderPhotoMode() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        out.addView(box, lp(6))
        translationBox = box
        fillTranslationBox()
        if (autoTranslate && !translating && outcomeKey != currentKey()) {
            autoTranslate = false
            runTranslation()
        }
    }

    private fun renderSearchMode(gs: List<List<Int>>, fullText: String, fullLatin: String) {
        val src = ScanPrefs.source(this, feature)
        val r = result!!
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("کپی متن", "Copy text"), filled = false) { copyText("inscription", fullText); confirmAll() }, lp(0, 1f))
        row.addView(button(AppLang.t("کپی آوانگاری", "Copy transcription"), filled = false) { copyText("latin", fullLatin); confirmAll() }, lp(0, 1f))
        row.addView(button(AppLang.t("⬇ دانلود", "⬇ Download"), filled = false) {
            val stats = ScanStats.plainReport(ScanStats.analyze(fullText, script), ScanStats.quality(signScores()))
            downloadText(
                "katibe",
                AppLang.t("دبیره: ${script.title}\n\nمتن:\n$fullText\n\nآوانگاری:\n$fullLatin\n", "Script: ${script.title}\n\nText:\n$fullText\n\nTranscription:\n$fullLatin\n") + "\n" + stats
            )
            confirmAll()
        }, lp(0, 1f))
        out.addView(row, lp(4))
        // موتور ترجمه: کل متن خوانده‌شده را با دیکشنری‌های دبیره‌ها و موتورهای ترجمه برمی‌گرداند
        if (com.example.persianfontkeyboard.translate.TranslateSettings.placeEnabled(this, "insc_search")) {
            out.addView(
                button(AppLang.t("🌐 ترجمهٔ کل متن با موتور ترجمه", "🌐 Translate the whole text with the translation engine"), filled = false) {
                    com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, fullText.ifBlank { fullLatin }, "insc_search")
                },
                lp(4)
            )
        }

        for ((n, g) in gs.withIndex()) {
            val text = textOf(g)
            val latin = latinOf(g)
            out.addView(TextView(this).apply {
                textSize = 13.5f
                setTextColor(textColor())
                applyScanFont(this, AppLang.t("واژهٔ ${n + 1}:  $text   $latin", "Word ${n + 1}:  $text   $latin"), script)
            }, lp(14))

            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            out.addView(holder, lp(2))
            val slots = InscriptionGrouping.slotsOf(r.items, sel, g)

            var offlineHits = 0
            if (src.offline) {
                val hits = InscriptionSearch.rank(words, slots)
                offlineHits = hits.size
                for ((hi, h) in hits.withIndex()) {
                    val w = h.word
                    val cf = com.example.persianfontkeyboard.glyphrender.Confidence.name(this, h.percent / 100f)
                    val t = AppLang.t("${w.term}   ${w.farsi}   (${h.percent}٪ شباهت · $cf)   · آفلاین", "${w.term}   ${w.farsi}   (${h.percent}% similarity · $cf)   · offline")
                    holder.addView(button(t, filled = false) {
                        confirmAll()
                        TranslationMemory.remember(
                            this, scriptKey, text, w.farsi.ifBlank { w.english }, w.english, w.phonetic, w.id, "OFFLINE"
                        )
                        lifecycleScope.launch {
                            runSafely {
                                SearchRanker.get(applicationContext).learn(latin, hits.map { it.word }, hi, repo.favoriteIds())
                            }
                        }
                        startActivity(Intent(this, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                    }, lp(4))
                }
            }
            if (src.online) loadOnline(holder, text, latin)
            if (src.ai) {
                holder.addView(button(AppLang.t("🤖 معنی با هوش مصنوعی", "🤖 Meaning with AI"), filled = false) {
                    askAi(holder, g, text)
                }, lp(4))
            }
            var emptyNote: View? = null
            // تطبیق شکلی با فرهنگ آفلاین وقتی تطبیق متنی کم‌نتیجه است
            if (src.offline && offlineHits < 3) {
                val shapeLetters = g.map { i -> ScanLetter(textOf(listOf(i)), r.items[i].crop, r.items[i].box) }
                val skip = HashSet<String>()
                if (src.offline) InscriptionSearch.rank(words, slots).forEach { skip.add(it.word.id) }
                lifecycleScope.launch {
                    val mr = runSafely {
                        com.example.persianfontkeyboard.glyphrender.ShapeDictMatch.match(applicationContext, RenderScript.of(script), words, shapeLetters, skip)
                    }.getOrNull()
                    val sh = mr?.hits.orEmpty()
                    if (sh.isNotEmpty()) {
                        emptyNote?.let { holder.removeView(it) }
                        for (h in sh) {
                            val w = h.word
                            val pc = (h.score * 100).toInt().coerceIn(1, 99)
                            val conf = com.example.persianfontkeyboard.glyphrender.Confidence.name(this@InscriptionSearchActivity, h.score)
                            val mem = if (h.remembered) AppLang.t(" ★ از انتخاب پیشین شما", " ★ from your earlier choice") else ""
                            holder.addView(button(AppLang.t("${w.term}   ${w.farsi}   (${pc}٪ شباهت شکل · $conf)$mem   · آفلاین", "${w.term}   ${w.farsi}   (${pc}% shape similarity · $conf)$mem   · offline"), filled = false) {
                                confirmAll()
                                // یادگیری: شکل این اسکن ← این واژه (دفعهٔ بعد بالاتر می‌آید)
                                mr?.query?.let { q ->
                                    com.example.persianfontkeyboard.glyphrender.ShapeWordMemory.learn(applicationContext, RenderScript.of(script).id, q, w.id, w.term)
                                }
                                startActivity(Intent(this@InscriptionSearchActivity, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                            }, lp(4))
                        }
                    }
                }
            }
            if (offlineHits == 0) {
                emptyNote = label(
                        if (src.offline) AppLang.t("در فرهنگ‌های آفلاین شما چیزی شبیه این نیست.", "There is nothing like this in your offline dictionaries.") else AppLang.t("برای این واژه در منبع انتخاب‌شده نتیجه‌ای هنوز نیست.", "There's no result yet for this word in the chosen source."),
                        12f, secondary = true
                    )
                holder.addView(emptyNote, lp(4))
                holder.addView(button(AppLang.t("➕ افزودن این واژه به فرهنگ", "➕ Add this word to the dictionary"), filled = false) {
                    confirmAll()
                    startActivity(
                        Intent(this, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_TERM, text)
                            .putExtra(AddEditWordActivity.EXTRA_PHONETIC, latin)
                            .putExtra(AddEditWordActivity.EXTRA_SCRIPT_INDEX, AncientScript.values().indexOf(script))
                    )
                }, lp(4))
            }
        }
    }

    /** واژه‌های تأییدشدهٔ آنلاین؛ به کش آفلاین اضافه می‌شوند تا دفعهٔ بعد بدون اینترنت هم پیدا شوند. */
    private fun loadOnline(holder: LinearLayout, text: String, latin: String) {
        lifecycleScope.launch {
            val found = ArrayList<WordEntity>()
            for (q in listOf(text, latin).filter { it.isNotBlank() }.distinct()) {
                val list = runSafely {
                    kotlinx.coroutines.withTimeoutOrNull(6_000) { DictionaryRemote.searchApproved(q, 6) }
                }.getOrNull().orEmpty()
                for (w in list) if (found.none { it.id == w.id }) found.add(w)
            }
            if (found.isEmpty() || !holder.isAttachedToWindow) return@launch
            runSafely { repo.cacheRemote(found) }
            for (w in found.take(4)) {
                holder.addView(button(AppLang.t("${w.term}   ${w.farsi}   · آنلاین", "${w.term}   ${w.farsi}   · online"), filled = false) {
                    confirmAll()
                    TranslationMemory.remember(
                        this@InscriptionSearchActivity, scriptKey, text, w.farsi.ifBlank { w.english },
                        w.english, w.phonetic, w.id, "ONLINE"
                    )
                    startActivity(Intent(this@InscriptionSearchActivity, WordDetailActivity::class.java)
                        .putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                }, lp(4))
            }
        }
    }

    private fun askAi(holder: LinearLayout, g: List<Int>, text: String) {
        val r = result ?: return
        val tokens = InscriptionGrouping.toTokens(r.items, sel, listOf(g))
        val note = label(AppLang.t("هوش مصنوعی در حال بررسی…", "The AI is checking…"), 12f, secondary = true)
        holder.addView(note, lp(4))
        lifecycleScope.launch {
            val oc = SmartTranslateEngine.translate(
                this@InscriptionSearchActivity, tokens, script, repo.languageIdFor(script),
                TranslationSource.AI, true, script.title
            )
            note.text = if (oc.found) "🤖 $text  ←  ${oc.translation}   (${oc.origin.fa})"
            else (oc.aiError ?: AppLang.t("هوش مصنوعی معنایی پیدا نکرد.", "The AI found no meaning."))
            if (oc.found) confirmAll()
        }
    }

    // ───────────────────────── رندر و مقایسهٔ شکل حروف (دبیره‌های باستانی) ─────────────────────────

    private fun renderCompare(gs: List<List<Int>>) {
        val r = result ?: return
        val rs = RenderScript.of(script)
        out.addView(label(AppLang.t("🔬 رندر و مقایسهٔ شکل حروف", "🔬 Letter shape render and comparison"), 14f, bold = true), lp(14))
        out.addView(
            label(AppLang.t("شکل حروف اسکن‌شده با رندر خودکار (و دست‌خط شما، اگر برای واژه ثبت کرده باشید) مقایسه می‌شود.", "The scanned letter shapes are compared with the automatic render (and your handwriting, if you saved one for the word)."), 11.5f, secondary = true),
            lp(2)
        )
        for (g in gs.take(6)) {
            val letters = g.map { i -> ScanLetter(textOf(listOf(i)), r.items[i].crop, r.items[i].box) }
            out.addView(compareCard(ScanWordInput(textOf(g), rs, null, letters)) { localIdx, newText ->
                // حرف پیشنهادی جایگزین خوانش فعلی می‌شود (و برای یادگیری تطبیق‌دهنده ثبت می‌شود)
                g.getOrNull(localIdx)?.let { applyCustomGlyph(it, newText) }
            }, lp(8))
        }
        if (gs.size > 6) out.addView(label(AppLang.t("… و ${gs.size - 6} واژهٔ دیگر (برای سبک ماندن صفحه نشان داده نشد)", "… and ${gs.size - 6} more words (not shown to keep the page light)"), 11.5f, secondary = true), lp(4))
    }

    // ───────────────────────── خط لاتین و فارسی/عربی ─────────────────────────

    private fun analyzeText(uri: Uri) {
        val gs = gscript ?: return
        out.removeAllViews()
        translateJob?.cancel()
        result = null
        textEdited = null; textOutcome = null; textOutcomeKey = ""; textAutoDone = false
        val progress = label(AppLang.t("در حال خواندن متن از عکس…", "Reading the text from the photo…"), 13f, center = true, secondary = true)
        out.addView(progress, lp(16))
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { ScanTextReader.decode(applicationContext, uri) }
            if (bmp == null) {
                out.removeAllViews()
                out.addView(label(AppLang.t("عکس خوانده نشد؛ عکس دیگری را امتحان کنید.", "The photo couldn't be read; try another photo."), 13f, center = true), lp(16))
                return@launch
            }
            var rd: ReadResult = if (gs.isLatin) {
                ScanTextReader.readLatin(bmp)
            } else {
                // فارسی/عربی: هوش مصنوعی اگر در «منبع ترجمه» روشن است؛ وگرنه (یا اگر چیزی نخواند) حدس آفلاین از روی فرهنگ‌ها
                var r: ReadResult? = null
                if (ScanPrefs.source(this@InscriptionSearchActivity, feature).ai) r = ScanTextReader.readWithAi(this@InscriptionSearchActivity, bmp, gs)
                if (r == null || r.isEmpty) {
                    progress.text = AppLang.t("هوش مصنوعی در دسترس نیست؛ حدس آفلاین از روی فرهنگ‌های شما…", "AI isn't available; offline guess from your dictionaries…")
                    r = ScanTextReader.readOffline(this@InscriptionSearchActivity, bmp, gs) { pct ->
                        runOnUiThread { progress.text = AppLang.t("حدس آفلاین از روی فرهنگ‌های شما… ٪$pct", "Offline guess from your dictionaries… $pct%") }
                    }
                }
                r!!
            }
            textBmp = rd.image ?: bmp
            textRead = rd
            autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
            render()
        }
    }

    private fun renderText() {
        val gs = gscript ?: return
        val rd = textRead ?: return
        out.removeAllViews()
        textTransBox = null
        textBmp?.let { b ->
            out.addView(ImageView(this).apply {
                setImageBitmap(b)
                adjustViewBounds = true
                maxHeight = dp(180)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(-1, -2))
        }
        if (rd.isEmpty && textEdited == null) {
            out.addView(label(rd.error ?: AppLang.t("متنی خوانده نشد. عکس نزدیک‌تر و با نور یکنواخت‌تر بگیرید، یا متن را خودتان بنویسید.", "No text was read. Take a closer photo with more even light, or type the text yourself."), 13f, center = true), lp(14))
        }
        val shown = textEdited ?: rd.text
        out.addView(label(AppLang.t("متن خوانده‌شده (قابل ویرایش)", "Text read (editable)"), 11.5f, secondary = true), lp(10))
        val box = input(AppLang.t("متن را اینجا بنویسید یا اصلاح کنید", "Write or correct the text here"), 3).apply {
            setText(shown)
            typeface = gs.typeface(this@InscriptionSearchActivity, renderTypeface(gs))
            textDirection = if (gs.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }
        out.addView(box, lp(2))
        out.addView(button(AppLang.t("✔ اعمال ویرایش", "✔ Apply the edit"), filled = false) {
            textEdited = box.text.toString().trim()
            textOutcome = null; textOutcomeKey = ""; textAutoDone = false
            autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
            render()
        }, lp(4))
        // حدس آفلاین: برای هر واژه چند پیشنهاد از فرهنگ‌های کاربر
        if (rd.alts.isNotEmpty()) {
            out.addView(label(AppLang.t(
                "🔎 حدس آفلاین از روی فرهنگ‌های شما (بدون هوش مصنوعی). فقط واژه‌های فرهنگ‌هایتان پیدا می‌شود و ممکن است اشتباه باشد؛ هر واژه را بررسی و پیشنهاد درست را انتخاب کنید.",
                "🔎 Offline guess from your dictionaries (no AI). It only finds words in your dictionaries and may be wrong; check each word and pick the right suggestion."
            ), 11.5f, secondary = true), lp(8))
            for ((i, w) in rd.words.withIndex()) {
                val cands = rd.alts[i].orEmpty()
                val flow = com.example.persianfontkeyboard.dictionary.WrapLayout(this).apply { hSpacing = dp(6); vSpacing = dp(4) }
                flow.addView(label(AppLang.t("واژه ${i + 1}:", "Word ${i + 1}:"), 12f, secondary = true))
                if (cands.isEmpty()) flow.addView(label(AppLang.t("پیشنهادی نیست", "no suggestion"), 12f, secondary = true))
                for (c in cands.take(4)) {
                    flow.addView(button("${c.text} ٪${MaskOpsPct.of(c.score)}", filled = false) {
                        textEdited = rd.words.mapIndexed { j, x -> if (j == i) c.text else (GlyphClusters.words(shown).getOrNull(j) ?: x.text) }.joinToString(" ")
                        textOutcome = null; textOutcomeKey = ""; textAutoDone = false
                        autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
                        render()
                    })
                }
                out.addView(flow, lp(2))
            }
        }

        val text = shown.trim()
        val words = GlyphClusters.words(text)
        if (words.isEmpty()) return
        out.addView(buildStatsCard(text, null), lp(10))
        out.addView(tableButton(gs) { text }, lp(6))
        if (compareEnabled()) renderTextCompare(gs, rd, text, words)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("کپی متن", "Copy text"), filled = false) { copyText("scan_text", text) }, lp(0, 1f))
        row.addView(button(AppLang.t("⬇ دانلود", "⬇ Download"), filled = false) {
            downloadText("matn_aks", AppLang.t("خط: ${gs.title}\n\nمتن:\n$text\n", "Script: ${gs.title}\n\nText:\n$text\n"))
        }, lp(0, 1f))
        out.addView(row, lp(4))
        if (com.example.persianfontkeyboard.translate.TranslateSettings.placeEnabled(this, "insc_search")) {
            out.addView(button(AppLang.t("🌐 ترجمهٔ کل متن با موتور ترجمه", "🌐 Translate the whole text with the translation engine"), filled = false) {
                com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, text, "insc_search")
            }, lp(4))
        }

        if (feature == ScanFeature.INSCRIPTION_PHOTO) {
            val tb = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            out.addView(tb, lp(6))
            textTransBox = tb
            fillTextTransBox(text)
            if (autoTranslate && !translating && textOutcomeKey != text) {
                autoTranslate = false
                runTextTranslation(text)
            }
        } else {
            renderTextSearch(gs, words)
        }
    }

    private fun renderTextCompare(gs: RenderScript, rd: ReadResult, text: String, words: List<String>) {
        out.addView(label(AppLang.t("🔬 رندر و مقایسهٔ شکل حروف", "🔬 Letter shape render and comparison"), 14f, bold = true), lp(14))
        val tf = renderTypeface(gs)
        val bmp = textBmp
        val sameWords = rd.words.size == words.size
        if (sameWords && bmp != null && rd.words.all { it.box != null }) {
            for ((i, w) in words.withIndex().take(6)) {
                val crop = ScanTextReader.crop(bmp, rd.words[i].box)
                out.addView(compareCard(ScanWordInput(w, gs, wordImage = crop, typeface = tf)), lp(8))
            }
            if (words.size > 6) out.addView(label(AppLang.t("… و ${words.size - 6} واژهٔ دیگر", "… and ${words.size - 6} more words"), 11.5f, secondary = true), lp(4))
        } else if (textEdited == null && rd.lines.size == 1 && bmp != null && rd.alts.isEmpty()) {
            // هوش مصنوعی کادر واژه‌ها را نمی‌دهد؛ یک سطر را با کل تصویر مقایسه می‌کنیم
            out.addView(compareCard(ScanWordInput(text, gs, wordImage = bmp, typeface = tf)), lp(8))
        } else {
            out.addView(label(AppLang.t("مقایسه با اسکن فقط برای متن خوانده‌شدهٔ بدون ویرایش و تک‌سطری (یا لاتین با کادر واژه‌ها) ممکن است؛ رندر خودکار واژه‌ها:", "Comparison with the scan works only for unedited single-line text (or Latin with word boxes); automatic render of the words:"), 11.5f, secondary = true), lp(2))
            for (w in words.take(4)) out.addView(compareCard(ScanWordInput(w, gs, typeface = tf)), lp(8))
        }
    }

    private fun runTextTranslation(text: String) {
        val gs = gscript ?: return
        val src = ScanPrefs.source(this, feature)
        translateJob?.cancel()
        translating = true
        fillTextTransBox(text)
        translateJob = lifecycleScope.launch {
            val oc = SmartTranslateEngine.translatePlain(this@InscriptionSearchActivity, text, null, gs.id, src, true, gs.title)
            translating = false
            textOutcome = oc
            textOutcomeKey = text
            fillTextTransBox(text)
        }
    }

    private fun fillTextTransBox(text: String) {
        val gs = gscript ?: return
        val box = textTransBox ?: return
        box.removeAllViews()
        val oc = textOutcome
        when {
            translating -> box.addView(label(AppLang.t("در حال ترجمه با «${ScanPrefs.source(this, feature).title}»…", "Translating with “${ScanPrefs.source(this, feature).title}”…"), 13f, center = true, secondary = true), lp(8))
            oc != null && textOutcomeKey == text -> box.addView(
                buildResultCard(oc, null, "lang:" + gs.id, gs.title) { runTextTranslation(text) }, lp(8)
            )
            else -> box.addView(button(AppLang.t("🌐 ترجمهٔ متن (${ScanPrefs.source(this, feature).title})", "🌐 Translate text (${ScanPrefs.source(this, feature).title})")) { runTextTranslation(text) }, lp(8))
        }
    }

    private fun renderTextSearch(gs: RenderScript, words: List<String>) {
        val src = ScanPrefs.source(this, feature)
        for (wd in words.take(8)) {
            out.addView(TextView(this).apply {
                textSize = 13.5f
                setTextColor(textColor())
                typeface = gs.typeface(this@InscriptionSearchActivity, renderTypeface(gs))
                text = AppLang.t("واژه:  $wd", "Word:  $wd")
            }, lp(14))
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            out.addView(holder, lp(2))
            if (src.offline) {
                lifecycleScope.launch {
                    val list = runSafely {
                        repo.search(wd, "", "", "", 6, 0, DictionaryRepository.SORT_RELEVANCE)
                    }.getOrNull().orEmpty()
                    if (list.isEmpty()) {
                        holder.addView(label(AppLang.t("در فرهنگ‌های آفلاین شما چیزی شبیه این نیست.", "There is nothing like this in your offline dictionaries."), 12f, secondary = true), lp(4))
                    }
                    for (w in list) {
                        holder.addView(button(AppLang.t("${w.term}   ${w.farsi}   · آفلاین", "${w.term}   ${w.farsi}   · offline"), filled = false) {
                            startActivity(Intent(this@InscriptionSearchActivity, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                        }, lp(4))
                    }
                }
            }
            if (src.online) loadOnline(holder, wd, wd)
            if (src.ai || src.engine) {
                val one = if (src.ai) TranslationSource.AI else TranslationSource.ENGINE
                holder.addView(button(if (src.ai) AppLang.t("🤖 معنی با هوش مصنوعی", "🤖 Meaning with AI") else AppLang.t("🌐 معنی با موتور ترجمه", "🌐 Meaning with the translation engine"), filled = false) {
                    val note = label(AppLang.t("در حال بررسی…", "Checking…"), 12f, secondary = true)
                    holder.addView(note, lp(4))
                    lifecycleScope.launch {
                        val oc = SmartTranslateEngine.translatePlain(this@InscriptionSearchActivity, wd, null, gs.id, one, true, gs.title)
                        note.text = if (oc.found) "$wd  ←  ${oc.translation}   (${oc.origin.fa})" else (oc.aiError ?: AppLang.t("معنایی پیدا نشد.", "No meaning found."))
                    }
                }, lp(4))
            }
            holder.addView(button(AppLang.t("➕ افزودن این واژه به فرهنگ", "➕ Add this word to the dictionary"), filled = false) {
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_TERM, wd)
                        .putExtra(AddEditWordActivity.EXTRA_SCRIPT_TEXT, gs.scriptTitle)
                )
            }, lp(4))
        }
    }

    private fun chip(i: Int): LinearLayout {
        val r = result!!
        val item = r.items[i]
        val best = item.cands.getOrNull(sel[i])
        val c = card()
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(ImageView(this).apply {
            setImageBitmap(item.crop)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        if (best != null) {
            c.addView(TextView(this).apply {
                textSize = 26f
                gravity = Gravity.CENTER
                setTextColor(color(com.example.persianfontkeyboard.R.attr.appText))
                applyScanFont(this, best.entry.display, script)
            }, LinearLayout.LayoutParams(-2, -2))
            val cf = com.example.persianfontkeyboard.glyphrender.Confidence.name(this, best.score)
            c.addView(
                label(AppLang.t("${best.entry.latin} · ${(best.score * 100).toInt()}٪ · $cf", "${best.entry.latin} · ${(best.score * 100).toInt()}% · $cf"), 9.5f, secondary = true, center = true),
                LinearLayout.LayoutParams(-2, -2)
            )
            // پیشنهاد تقسیم: فقط برای دبیره‌های منفصل، نشانهٔ پهن و کم‌اطمینان (دبیره‌های متصل هرگز برش نمی‌خورند)
            if (!com.example.persianfontkeyboard.glyphrender.ScriptJoining.isJoined(script) && best.score < 0.6f && item.aspect > 1.15f) {
                c.addView(TextView(this).apply {
                    text = AppLang.t("✂ چند حرف؟", "✂ Several letters?")
                    textSize = 9.5f
                    gravity = Gravity.CENTER
                    setTextColor(color(com.example.persianfontkeyboard.R.attr.appAccent))
                    setOnClickListener { showSplit(i) }
                }, LinearLayout.LayoutParams(-2, -2))
            }
        }
        c.setOnClickListener { showAlternatives(i) }
        return c
    }

    /** پیشنهاد تقسیم یک نشانه به دو حرف؛ فقط با تأیید کاربر و فقط برای دبیره‌های منفصل. */
    private fun showSplit(i: Int) {
        val r = result ?: return
        val item = r.items.getOrNull(i) ?: return
        val opts = InscriptionReader.splitOptions(applicationContext, item, tf, script)
        if (opts.isEmpty()) {
            toast(AppLang.t("پیشنهاد تقسیمی نبود؛ شاید این نشانه یک حرف است.", "No split was suggested; this may be a single letter."))
            return
        }
        val base = item.cands.firstOrNull()?.score ?: 0f
        val adapter = object : ArrayAdapter<InscriptionReader.SplitOption>(this, android.R.layout.simple_list_item_1, opts) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val o = getItem(position)!!
                return TextView(parent.context).apply {
                    textSize = 18f
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                    textDirection = View.TEXT_DIRECTION_LTR
                    val txt = "${o.left.cands[0].entry.display} + ${o.right.cands[0].entry.display}\n" +
                        AppLang.t("میانگین ${(o.avg * 100).toInt()}٪ ← نشانهٔ کامل ${(base * 100).toInt()}٪", "average ${(o.avg * 100).toInt()}% ← whole sign ${(base * 100).toInt()}%")
                    applyScanFont(this, txt, script)
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تقسیم نشانه به دو حرف؟", "Split this sign into two letters?"))
            .setAdapter(adapter) { _, which -> applySplit(i, opts[which]) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun applySplit(i: Int, opt: InscriptionReader.SplitOption) {
        val r = result ?: return
        val items = r.items.toMutableList()
        items[i] = opt.left
        items.add(i + 1, opt.right)
        val newSel = IntArray(items.size)
        for (k in sel.indices) { if (k < i) newSel[k] = sel[k] else if (k > i) newSel[k + 1] = sel[k] }
        val shifted = removed.map { if (it > i) it + 1 else it }
        removed.clear(); removed.addAll(shifted)
        val moved = ignored.map { if (it > i) it + 1 else it }
        ignored.clear(); ignored.addAll(moved)
        result = InscriptionReader.Result(r.preview, items, r.width, r.height)
        sel = newSel
        confirmedSig = ""
        outcome = null; outcomeKey = ""
        SmartTranslateEngine.invalidate()
        render()
    }

    private fun showAlternatives(i: Int) {
        val cands = result!!.items[i].cands
        if (cands.isEmpty()) return
        val adapter = object : ArrayAdapter<InscriptionReader.Cand>(this, android.R.layout.simple_list_item_1, cands) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val c = getItem(position)!!
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }
                row.addView(TextView(parent.context).apply {
                    textSize = 28f
                    gravity = Gravity.CENTER
                    applyScanFont(this, c.entry.display, script)
                }, LinearLayout.LayoutParams(dp(56), -2))
                row.addView(TextView(parent.context).apply {
                    text = AppLang.t("${c.entry.latin} / ${c.entry.persian}   (${(c.score * 100).toInt()}٪ · ${com.example.persianfontkeyboard.glyphrender.Confidence.name(this@InscriptionSearchActivity, c.score)})", "${c.entry.latin} / ${c.entry.persian}   (${(c.score * 100).toInt()}% · ${com.example.persianfontkeyboard.glyphrender.Confidence.name(this@InscriptionSearchActivity, c.score)})") +
                        (if (c.entry.note == CUSTOM_NOTE) "  ✎" else "") +
                        if (position == sel[i]) "  ✓" else ""
                    textSize = 14f
                    textDirection = AppLang.textDirection
                }, LinearLayout.LayoutParams(0, -2, 1f))
                return row
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("این نشانه کدام است؟ (اصلاح شما یاد گرفته می‌شود)", "Which sign is this? (your correction is learned)"))
            .setAdapter(adapter) { _, which -> applyChoice(i, which) }
            .setPositiveButton(AppLang.t("➕ حرف دیگر", "➕ Another letter")) { _, _ -> addCustomGlyph(i) }
            .setNeutralButton(AppLang.t("حذف این نشانه", "Remove this sign")) { _, _ ->
                removed.add(i)
                confirmedSig = ""
                outcome = null; outcomeKey = ""
                render()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /**
     * کاربر علاوه بر حرف‌های پیشنهادی، خودش با کیبورد اپلیکیشن (یا کیبورد گوشی) نشانه را می‌نویسد.
     * حرف نوشته‌شده به ابتدای گزینه‌های همین نشانه اضافه و انتخاب می‌شود و شکل نشانه برای آن یاد گرفته می‌شود.
     */
    private fun addCustomGlyph(i: Int) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        val box = input(AppLang.t("نشانه یا حرف را بنویسید (با کیبورد اپلیکیشن)", "Write the sign or letter (with the app keyboard)"))
        form.addView(label(AppLang.t("اگر حرف درست بین گزینه‌ها نبود، آن را اینجا بنویسید؛ دفعهٔ بعد برای این شکل پیشنهاد می‌شود.", "If the right letter wasn't among the options, write it here; next time it's suggested for this shape."), 12f, secondary = true))
        form.addView(box, lp(8))
        val view = KeyboardDialogs.wrap(this, form, listOf(box), script.title, listOf(box))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن حرف دیگر", "Add another letter"))
            .setView(view)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ -> applyCustomGlyph(i, box.text.toString()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun applyCustomGlyph(i: Int, raw: String) {
        val r = result ?: return
        val typed = raw.trim().replace("\\s+".toRegex(), "")
        if (typed.isEmpty()) { toast(AppLang.t("حرفی نوشته نشد.", "No letter was written.")); return }
        val item = r.items[i]
        val existing = item.cands.indexOfFirst { it.entry.text == typed || it.entry.display == typed }
        if (existing >= 0) { applyChoice(i, existing); return }

        // اگر در جدول الفبای این دبیره باشد همان سطر (با معادل لاتین و فارسی) برداشته می‌شود
        val fromTable = com.example.persianfontkeyboard.ScriptConverter.alphabet(script)
            .firstOrNull { it.text == typed || it.display == typed }
        val entry = fromTable ?: run {
            val rd = com.example.persianfontkeyboard.ScriptReverse.readingsOf(typed, script)
            com.example.persianfontkeyboard.AlphaEntry(
                cp = typed.codePointAt(0),
                latin = rd?.first?.firstOrNull().orEmpty(),
                persian = rd?.second?.firstOrNull().orEmpty(),
                note = CUSTOM_NOTE,
                seq = if (typed.codePointCount(0, typed.length) > 1) typed else null
            )
        }
        val oldE = item.cands.getOrNull(sel[i])?.entry
        item.cands = listOf(InscriptionReader.Cand(entry, 1f)) + item.cands
        sel[i] = 0
        GlyphLearning.learn(this, script, entry.text, item.grid, item.aspect, 2)
        if (oldE != null && oldE.text != entry.text) GlyphLearning.unlearn(this, script, oldE.text, item.grid, item.aspect)
        confirmedSig = ""
        outcome = null; outcomeKey = ""
        SmartTranslateEngine.invalidate()
        render()
    }
}

/** درصد ۱..۹۹ برای نمایش در دکمه‌های پیشنهاد. */
private object MaskOpsPct {
    fun of(score: Float): Int = com.example.persianfontkeyboard.glyphrender.MaskOps.percent(score)
}
