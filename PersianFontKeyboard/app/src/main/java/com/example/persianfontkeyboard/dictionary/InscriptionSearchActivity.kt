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
    private var result: InscriptionReader.Result? = null
    private var sel = IntArray(0)
    private val removed = HashSet<Int>()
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
        val saved = getSharedPreferences("dictionary_prefs", MODE_PRIVATE).getString(PREF_SCRIPT, null)
        AncientScript.values().firstOrNull { it.name == saved }?.let { script = it }
        intent.getStringExtra(EXTRA_SCRIPT)?.let { n ->
            AncientScript.values().firstOrNull { it.name == n }?.let { script = it }
        }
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
        scriptBtn = button(AppLang.t("دبیره: ${script.title}", "Script: ${script.title}"), filled = false) { chooseScript() }
        content.addView(scriptBtn, lp(8))
        content.addView(buildSourceButton { onSourceChanged() }, lp(4))
        content.addView(buildFontToggle { if (result != null) render() }, lp(2))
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
        if (result != null) {
            autoTranslate = feature == ScanFeature.INSCRIPTION_PHOTO
            render()
        }
    }

    // ───────────────────────── دبیره و دوربین ─────────────────────────

    private fun chooseScript() {
        val all = AncientScript.values()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("دبیرهٔ کتیبه", "Inscription script"))
            .setItems(all.map { it.title }.toTypedArray()) { _, i ->
                script = all[i]
                scriptBtn.text = AppLang.t("دبیره: ${script.title}", "Script: ${script.title}")
                getSharedPreferences("dictionary_prefs", MODE_PRIVATE).edit().putString(PREF_SCRIPT, script.name).apply()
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

    private fun analyze(uri: Uri) {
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
        val r = result ?: return
        out.removeAllViews()
        translationBox = null
        out.addView(ImageView(this).apply {
            setImageBitmap(r.preview)
            adjustViewBounds = true
            maxHeight = dp(180)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(-1, -2))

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
                    val t = AppLang.t("${w.term}   ${w.farsi}   (${h.percent}٪ شباهت)   · آفلاین", "${w.term}   ${w.farsi}   (${h.percent}% similarity)   · offline")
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
            if (offlineHits == 0) {
                holder.addView(
                    label(
                        if (src.offline) AppLang.t("در فرهنگ‌های آفلاین شما چیزی شبیه این نیست.", "There is nothing like this in your offline dictionaries.") else AppLang.t("برای این واژه در منبع انتخاب‌شده نتیجه‌ای هنوز نیست.", "There's no result yet for this word in the chosen source."),
                        12f, secondary = true
                    ), lp(4)
                )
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
            c.addView(
                label(AppLang.t("${best.entry.latin} · ${(best.score * 100).toInt()}٪", "${best.entry.latin} · ${(best.score * 100).toInt()}%"), 9.5f, secondary = true, center = true),
                LinearLayout.LayoutParams(-2, -2)
            )
        }
        c.setOnClickListener { showAlternatives(i) }
        return c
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
                    text = AppLang.t("${c.entry.latin} / ${c.entry.persian}   (${(c.score * 100).toInt()}٪)", "${c.entry.latin} / ${c.entry.persian}   (${(c.score * 100).toInt()}%)") +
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
