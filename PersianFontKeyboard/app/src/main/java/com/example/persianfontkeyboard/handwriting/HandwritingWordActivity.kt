package com.example.persianfontkeyboard.handwriting

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.FreeDesignGalleryActivity
import com.example.persianfontkeyboard.GlideSettings
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.dictionary.ShareContent
import com.example.persianfontkeyboard.dictionary.ShareOptionsStore
import com.example.persianfontkeyboard.dictionary.WordShare
import com.example.persianfontkeyboard.dictionary.WordDetailActivity
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.stylus.InkPoint
import com.example.persianfontkeyboard.stylus.StylusHandwriting
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** ساخت واژه با دست‌خط: املا را تایپ می‌کنی، با طراحی آزاد می‌نویسی، زیرش همهٔ نگارش‌ها نشان داده می‌شود. */
class HandwritingWordActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_ID = "hw_id"
        const val EXTRA_WORD_ID = "hw_word_id"
        const val EXTRA_TERM = "hw_term"
        const val EXTRA_DATA = "hw_data"
    }

    private lateinit var repo: HandwritingRepository
    private lateinit var termBox: EditText
    private lateinit var farsiBox: EditText
    private lateinit var phoneticBox: EditText
    private lateinit var phonemicBox: EditText
    private lateinit var kb: AppKeyboardAttach
    /** نگارش‌هایی که کاربر دستی تصحیح کرده (خالی = خودکار). */
    private var overrides = WordOverrides()
    private lateinit var scriptSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private lateinit var hwView: HandwritingView
    private lateinit var infoBox: LinearLayout
    private lateinit var statusLabel: TextView
    private val scriptOptions = WordForms.scriptOptions()
    private var currentId: String? = null
    private var infoJob: Job? = null
    private var lastInfo: WordInfo? = null

    override fun screenTitle(): String = AppLang.t("ساخت واژه با دست‌خط", "Create a word with handwriting")

    private val designLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data?.getStringExtra(FreeDesignActivity.EXTRA_HANDWRITING_DATA)
            if (r.resultCode == RESULT_OK && data != null) setShape(HandwritingCodec.decode(data))
        }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val path = r.data?.getStringExtra(FreeDesignActivity.EXTRA_PROJECT)
            if (r.resultCode == RESULT_OK && path != null) {
                val s = HandwritingCodec.fromProjectDir(File(path))
                if (s == null) toast(AppLang.t("در این طراحی ضربهٔ قلمی پیدا نشد.", "No pen stroke was found in this design.")) else setShape(s)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = HandwritingRepository.get(this)
        addBarAction(AppLang.t("تنظیمات", "Settings")) { HandwritingUi.showSettingsDialog(this) }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        termBox = input(AppLang.t("واژه (املا) را بنویسید", "Write the word (spelling)")).apply { textSize = 22f; typeface = glyphTypeface }
        farsiBox = input(AppLang.t("معنی فارسی (اختیاری)", "Persian meaning (optional)"))
        phoneticBox = input(AppLang.t("آوانویسی لاتین (اختیاری)", "Latin transcription (optional)")).apply { typeface = Typeface.DEFAULT }
        // واج‌نویسی: با خط لاتین نوشته و با فونت پیش‌فرض گوشی نمایش داده می‌شود
        phonemicBox = input(AppLang.t("واج‌نویسی با خط لاتین (اختیاری)", "Phonemic spelling in Latin (optional)")).apply { typeface = Typeface.DEFAULT }
        scriptSpinner = spinner(scriptOptions)
        langSpinner = spinner(listOf(AppLang.t("— خودکار —", "— Automatic —")) + languageLabels())

        kb = AppKeyboardAttach(this, root, listOf(termBox, farsiBox, phoneticBox, phonemicBox))
        content.addView(kb.toggleButton(), lp(0))
        content.addView(
            CheckBox(this).apply {
                text = AppLang.t("تایپ کشیدنی (Swipe) در کیبورد اپلیکیشن", "Swipe typing in the app keyboard")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = GlideSettings.enabled(this@HandwritingWordActivity)
                setOnCheckedChangeListener { _, v -> GlideSettings.setEnabled(this@HandwritingWordActivity, v) }
            }, lp(2)
        )

        fun field(t: String, v: View, top: Int = 10) {
            content.addView(label(t, 11.5f, secondary = true), lp(top))
            content.addView(v, lp(3))
        }
        field(AppLang.t("واژه *", "Word *"), termBox)
        field(AppLang.t("خط واژه", "Word script"), scriptSpinner)
        field(AppLang.t("زبان واژه", "Word language"), langSpinner)
        field(AppLang.t("معنی فارسی (اختیاری)", "Persian meaning (optional)"), farsiBox)
        field(AppLang.t("آوانویسی لاتین (اختیاری)", "Latin transcription (optional)"), phoneticBox)
        field(AppLang.t("واج‌نویسی (با خط لاتین، اختیاری)", "Phonemic spelling (in Latin, optional)"), phonemicBox)

        content.addView(label(AppLang.t("دست‌خط شما", "Your handwriting"), 11.5f, secondary = true), lp(14))
        hwView = HandwritingView(this).apply {
            placeholder = AppLang.t("هنوز دست‌خطی نیست؛ «نوشتن با طراحی آزاد» را بزنید", "There is no handwriting yet; tap “Write with Free Design”")
            useOriginalColors = HandwritingSettings.originalColors(this@HandwritingWordActivity)
            background = roundBg(color(R.attr.appSurface), color(R.attr.appSecondaryText), 12)
            setOnClickListener { play() }
        }
        content.addView(hwView, LinearLayout.LayoutParams(-1, dp(210)).apply { topMargin = dp(3) })

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(button(AppLang.t("✍ نوشتن با طراحی آزاد", "✍ Write with Free Design")) { openFreeDesign() }, lp(0, 1f))
        row1.addView(button(AppLang.t("▶ پخش", "▶ Play"), filled = false) { hwView.play() }, lp(0, 1f))
        content.addView(row1, lp(4))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(button(AppLang.t("📂 از طراحی ذخیره‌شده", "📂 From a saved design"), filled = false) { pickFromGallery() }, lp(0, 1f))
        row2.addView(button(AppLang.t("🗑 پاک کردن", "🗑 Clear"), filled = false) { setShape(null) }, lp(0, 1f))
        content.addView(row2, lp(0))
        content.addView(
            button(AppLang.t("🔤 تشخیص دست‌خط و نوشتن واژه", "🔤 Recognize the handwriting as the word"), filled = false) { recognizeHandwriting() },
            lp(4)
        )

        content.addView(label(AppLang.t("اطلاعات واژه", "Word information"), 14f, bold = true), lp(16))
        infoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(infoBox, lp(4))

        statusLabel = label("", 11.5f, secondary = true)
        content.addView(statusLabel, lp(12))
        content.addView(button(AppLang.t("💾 ذخیره دست‌خط", "💾 Save handwriting")) { save(false) }, lp(6))
        content.addView(button(AppLang.t("📚 ثبت در دیکشنری", "📚 Record in the dictionary"), filled = false) { registerInDict() }, lp(4))
        content.addView(button(AppLang.t("🖼 کارت تصویری برای اشتراک", "🖼 Image card to share"), filled = false) { shareDialog(ShareOptionsStore.KIND_CARD) }, lp(4))
        content.addView(button(AppLang.t("📄 PDF برای اشتراک", "📄 PDF to share"), filled = false) { shareDialog(ShareOptionsStore.KIND_PDF) }, lp(4))
        content.addView(button(AppLang.t("☁ ارسال به دیکشنری آنلاین (فایربیس)", "☁ Send to the online dictionary (Firebase)"), filled = false) { sendCloud() }, lp(4))

        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = refreshInfo()
        }
        termBox.addTextChangedListener(watcher)
        phoneticBox.addTextChangedListener(watcher)
        phonemicBox.addTextChangedListener(watcher)
        farsiBox.addTextChangedListener(watcher)
        val sel = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                // با تغییر خط واژه، کیبورد اپلیکیشن هم خطِ مربوطه را نشان می‌دهد
                kb.preferScript(scriptTitle())
                refreshInfo()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        scriptSpinner.onItemSelectedListener = sel
        langSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshInfo()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        kb.preferScript(scriptTitle())

        loadIncoming()
    }

    private fun loadIncoming() {
        val id = intent.getStringExtra(EXTRA_ID)
        val wordId = intent.getStringExtra(EXTRA_WORD_ID)
        val term = intent.getStringExtra(EXTRA_TERM)
        val data = intent.getStringExtra(EXTRA_DATA)
        lifecycleScope.launch {
            if (id != null) {
                repo.byId(id)?.let { h ->
                    currentId = if (h.origin == HwOrigin.MINE) h.id else null
                    termBox.setText(h.term)
                    farsiBox.setText(h.farsi)
                    phoneticBox.setText(h.phonetic)
                    phonemicBox.setText(h.phonemic)
                    overrides = WordOverrides(h.latinWriting, h.arabicWriting, h.iranianWriting)
                    val i = scriptOptions.indexOf(h.script)
                    if (i >= 0) scriptSpinner.setSelection(i)
                    HandwritingCodec.decode(h.data)?.let { setShape(it) }
                }
            } else if (wordId != null) {
                val w = com.example.persianfontkeyboard.dictionary.DictionaryRepository.get(this@HandwritingWordActivity).word(wordId)
                if (w != null) {
                    termBox.setText(w.term)
                    farsiBox.setText(w.farsi)
                    phoneticBox.setText(w.phonetic)
                    phonemicBox.setText(w.phonemic)
                    val i = scriptOptions.indexOf(w.script)
                    if (i >= 0) scriptSpinner.setSelection(i)
                    repo.forWord(w)?.let { h ->
                        if (h.origin == HwOrigin.MINE) {
                            currentId = h.id
                            overrides = WordOverrides(h.latinWriting, h.arabicWriting, h.iranianWriting)
                        }
                        HandwritingCodec.decode(h.data)?.let { setShape(it) }
                    }
                }
            } else if (term != null) {
                termBox.setText(term)
            }
            if (data != null) HandwritingCodec.decode(data)?.let { setShape(it) }
            refreshInfo()
        }
    }

    private fun setShape(s: HandwritingShape?) {
        hwView.setShape(s)
        if (s != null) hwView.play(1200)
    }

    private fun scriptTitle(): String = scriptOptions.getOrNull(scriptSpinner.selectedItemPosition).orEmpty()
    private fun languageId(): String {
        val i = langSpinner.selectedItemPosition - 1
        return LanguageCatalog.all.getOrNull(i)?.id.orEmpty()
    }

    private fun openFreeDesign() {
        if (!HandwritingSettings.allowFreeDesign(this)) {
            toast(AppLang.t("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.", "Taking handwriting from Free Design is off in settings."))
            return
        }
        val term = termBox.text.toString().trim()
        if (term.isEmpty()) {
            toast(AppLang.t("اول واژه را بنویسید.", "First write the word."))
            return
        }
        val i = Intent(this, FreeDesignActivity::class.java)
            .putExtra(FreeDesignActivity.EXTRA_HANDWRITING_WORD, term)
        hwView.getShape()?.let { i.putExtra(FreeDesignActivity.EXTRA_HANDWRITING_PRELOAD, HandwritingCodec.encode(it)) }
        designLauncher.launch(i)
    }

    /** دست‌خط کشیده‌شده را (ML Kit) به متن تبدیل می‌کند و در کادر «واژه» می‌گذارد. */
    private fun recognizeHandwriting() {
        val shape = hwView.getShape()
        if (shape == null) {
            toast(AppLang.t("هنوز دست‌خطی نیست.", "There is no handwriting yet."))
            return
        }
        var t = 0L
        val strokes = shape.strokes.map { st ->
            val list = ArrayList<InkPoint>()
            var i = 0
            while (i + 1 < st.pts.size) {
                list.add(InkPoint(st.pts[i], st.pts[i + 1], 0.5f, t))
                t += 12L
                i += 2
            }
            t += 250L
            list
        }
        StylusHandwriting.recognizeStrokes(
            this, strokes, shape.w.toInt().coerceAtLeast(1), shape.h.toInt().coerceAtLeast(1)
        ) { text ->
            termBox.setText(text)
            termBox.setSelection(termBox.text.length)
            toast(AppLang.t("واژه نوشته شد؛ در صورت نیاز ویرایشش کنید.", "Word filled in; edit it if needed."))
        }
    }

    private fun pickFromGallery() {
        if (!HandwritingSettings.allowFreeDesign(this)) {
            toast(AppLang.t("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.", "Taking handwriting from Free Design is off in settings."))
            return
        }
        galleryLauncher.launch(Intent(this, FreeDesignGalleryActivity::class.java))
    }

    private fun refreshInfo() {
        infoJob?.cancel()
        infoJob = lifecycleScope.launch {
            delay(250)
            val info = WordForms.resolve(this@HandwritingWordActivity, termBox.text.toString(), scriptTitle(), languageId())
            lastInfo = info
            val w = info.word
            if (w != null) {
                if (farsiBox.text.isBlank() && w.farsi.isNotBlank()) farsiBox.setText(w.farsi)
            }
            renderInfo(mergedInfo(info))
        }
    }

    /** اطلاعات خودکار + تصحیح‌های دستی کاربر + واج‌نویسیِ فرم. */
    private fun mergedInfo(base: WordInfo): WordInfo {
        val ph = phoneticBox.text.toString().trim().ifBlank { base.phoneticLatin }
        val phonemic = phonemicBox.text.toString().trim().ifBlank { base.phonemic }
        val farsi = farsiBox.text.toString().trim().ifBlank { base.farsi }
        return WordInfo(
            base.term, base.scriptTitle, base.ancient, base.latin, base.arabic, base.irani,
            base.languageName, ph, base.dictionaryName, farsi, base.english, base.partOfSpeech, base.word, phonemic
        ).withOverrides(overrides)
    }

    /**
     * یک سطر اطلاعات. اگر [onEdit] داده شود دکمهٔ «ویرایش» کنار عنوان می‌آید
     * تا کاربر نگارشِ نادرستِ خودکار را تصحیح کند. [edited] یعنی مقدار دستی است.
     */
    private fun addRow(
        title: String, value: String, tf: Typeface, size: Float = 18f,
        onEdit: (() -> Unit)? = null, edited: Boolean = false
    ) {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        head.addView(
            label(if (edited) AppLang.t("$title  (ویرایش‌شده)", "$title  (edited)") else title, 11f, secondary = true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        if (onEdit != null) {
            head.addView(TextView(this).apply {
                text = AppLang.t("✎ ویرایش", "✎ Edit")
                textSize = 12f
                setTextColor(color(R.attr.appAccent))
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener { onEdit() }
            }, LinearLayout.LayoutParams(-2, -2))
        }
        infoBox.addView(head, lp(8))
        infoBox.addView(
            TextView(this).apply {
                text = if (value.isBlank()) "—" else value
                typeface = tf
                textSize = size
                setTextColor(textColor())
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = roundBg(color(R.attr.appSurface))
            }, lp(2)
        )
    }

    /** پنجرهٔ تصحیح یک نگارش؛ «بازگشت به خودکار» تصحیح را برمی‌دارد. */
    private fun editWriting(title: String, auto: String, current: String, tf: Typeface, size: Float, onSave: (String) -> Unit) {
        val box = input(title).apply {
            typeface = tf
            textSize = size
            setText(current.ifBlank { auto })
            setSelection(text.length)
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(18), dp(10), dp(18), dp(4))
            addView(box, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ویرایش $title", "Edit $title"))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ -> onSave(box.text.toString().trim()); refreshInfo() }
            .setNeutralButton(AppLang.t("بازگشت به خودکار", "Back to automatic")) { _, _ -> onSave(""); refreshInfo() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun renderInfo(i: WordInfo) {
        infoBox.removeAllViews()
        if (i.term.isEmpty()) {
            infoBox.addView(label(AppLang.t("واژه را بنویسید تا اطلاعاتش اینجا بیاید.", "Write the word and its information will appear here."), 12f, secondary = true))
            return
        }
        val phone = Typeface.DEFAULT
        val auto = lastInfo
        // املای واژه و دبیرهٔ ایرانی با فونت پیش‌فرض اپلیکیشن؛ لاتین، عربی و واج‌نویسی با فونت گوشی
        addRow(AppLang.t("خط اصلی — ${i.scriptTitle.ifBlank { "نامشخص" }}", "Main script — ${i.scriptTitle.ifBlank { "Unknown" }}"), i.term, glyphTypeface, 24f)
        addRow(
            AppLang.t("خط لاتین", "Latin script"), i.latin, phone,
            onEdit = { editWriting(AppLang.t("خط لاتین", "Latin script"), auto?.latin.orEmpty(), overrides.latin, phone, 18f) { overrides = overrides.copy(latin = it) } },
            edited = overrides.latin.isNotBlank()
        )
        addRow(
            AppLang.t("خط عربی", "Arabic script"), i.arabic, phone,
            onEdit = { editWriting(AppLang.t("خط عربی", "Arabic script"), auto?.arabic.orEmpty(), overrides.arabic, phone, 18f) { overrides = overrides.copy(arabic = it) } },
            edited = overrides.arabic.isNotBlank()
        )
        addRow(
            AppLang.t("دبیره ایرانی", "Iranian Script"), i.irani, glyphTypeface, 24f,
            onEdit = { editWriting(AppLang.t("دبیره ایرانی", "Iranian Script"), auto?.irani.orEmpty(), overrides.irani, glyphTypeface, 24f) { overrides = overrides.copy(irani = it) } },
            edited = overrides.irani.isNotBlank()
        )
        addRow(AppLang.t("زبان واژه", "Word language"), i.languageName, phone, 15f)
        addRow(AppLang.t("آوانویسی (لاتین)", "Transcription (Latin)"), i.phoneticLatin, phone)
        addRow(AppLang.t("واج‌نویسی (لاتین)", "Phonemic spelling (Latin)"), i.phonemic, phone)
        if (i.farsi.isNotBlank()) addRow(AppLang.t("معنی فارسی", "Persian meaning"), i.farsi, phone, 15f)
        if (i.english.isNotBlank()) addRow(AppLang.t("معنی انگلیسی", "English meaning"), i.english, phone, 15f)
        if (i.partOfSpeech.isNotBlank()) addRow(AppLang.t("نوع واژه", "Word type"), i.partOfSpeech, phone, 15f)
        addRow(AppLang.t("نام دیکشنری", "Dictionary name"), if (i.dictionaryName.isBlank()) AppLang.t("هنوز در هیچ دیکشنری نیست", "It isn't in any dictionary yet") else i.dictionaryName, phone, 15f)
    }

    /** اطلاعات نهایی با مقدارهای دستی فرم. */
    private suspend fun finalInfo(): WordInfo =
        mergedInfo(WordForms.resolve(this, termBox.text.toString(), scriptTitle(), languageId()))

    private fun shareDialog(kind: String) {
        if (termBox.text.isBlank()) { toast(AppLang.t("اول واژه را بنویسید.", "First write the word.")); return }
        WordShare.showDialog(this, kind) {
            val info = finalInfo()
            ShareContent.fromInfo(info, hwView.getShape(), key = info.term + "|" + info.scriptTitle, phonetic = info.phoneticLatin)
        }
    }

    private fun save(silent: Boolean, then: (suspend (HandwritingEntity, WordInfo) -> Unit)? = null) {
        val shape = hwView.getShape()
        if (termBox.text.isBlank()) { toast(AppLang.t("واژه را بنویسید.", "Write the word.")); return }
        if (shape == null) { toast(AppLang.t("هنوز دست‌خطی نیست.", "There is no handwriting yet.")); return }
        lifecycleScope.launch {
            val info = finalInfo()
            val h = runSafely { repo.saveMine(currentId, info, HandwritingCodec.encode(shape), languageId(), overrides) }
                .getOrElse { toast(AppLang.t("ذخیره ناموفق بود: ${it.message}", "Saving failed: ${it.message}")); return@launch }
            currentId = h.id
            // هر دست‌خطِ واژه با دست‌خط، در «دست‌خط‌های سریع ذخیره‌شده» هم می‌ماند
            HandwritingQuick.saveData(this@HandwritingWordActivity, info.term, HandwritingCodec.encode(shape), HandwritingQuick.SRC_WORD_HW)
            statusLabel.text = AppLang.t("ذخیره شد ✓", "Saved ✓")
            if (!silent) toast(AppLang.t("دست‌خط ذخیره شد.", "Handwriting saved."))
            then?.invoke(h, info)
        }
    }

    private fun registerInDict() {
        if (!HandwritingSettings.allowSendToDictionary(this)) { toast(AppLang.t("ارسال به دیکشنری در تنظیمات خاموش است.", "Sending to the dictionary is off in settings.")); return }
        save(true) { h, info ->
            runSafely { repo.registerInDictionary(h, info, languageId(), null) }
                .onSuccess { w ->
                    toast(AppLang.t("در دیکشنری ثبت شد.", "Recorded in the dictionary."))
                    // املای واژه با فونت پیش‌فرض اپلیکیشن نشان داده می‌شود
                    val msg = LinearLayout(this@HandwritingWordActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(22), dp(12), dp(22), dp(4))
                        addView(TextView(this@HandwritingWordActivity).apply {
                            text = AppLang.t("دست‌خط به این واژه وصل شد:", "The handwriting was attached to this word:")
                            textSize = 13f
                        })
                        addView(TextView(this@HandwritingWordActivity).apply {
                            text = w.term
                            typeface = glyphTypeface
                            textSize = 30f
                            gravity = android.view.Gravity.CENTER
                            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                            setPadding(0, dp(10), 0, dp(6))
                        })
                    }
                    AlertDialog.Builder(this@HandwritingWordActivity)
                        .setTitle(AppLang.t("ثبت شد", "Recorded"))
                        .setView(msg)
                        .setPositiveButton(AppLang.t("باز کردن واژه", "Open the word")) { _, _ ->
                            startActivity(Intent(this@HandwritingWordActivity, WordDetailActivity::class.java)
                                .putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
                }
                .onFailure { toast(AppLang.t("ثبت ناموفق بود: ${it.message}", "Recording failed: ${it.message}")) }
        }
    }

    private fun sendCloud() {
        if (!HandwritingSettings.allowSendToDictionary(this)) { toast(AppLang.t("ارسال به دیکشنری در تنظیمات خاموش است.", "Sending to the dictionary is off in settings.")); return }
        if (!AuthRepository.isSignedIn()) { toast(AppLang.t("برای ارسال، اول وارد حساب کاربری شوید (فرهنگ واژگان ← حساب).", "To send, first sign in to your account (Dictionary → Account).")); return }
        save(true) { h, _ ->
            runSafely { HandwritingRemote.submit(h) }
                .onSuccess { st ->
                    repo.update(h.copy(cloudId = h.id, cloudStatus = st, updatedAt = System.currentTimeMillis()))
                    statusLabel.text = if (st == "approved") AppLang.t("منتشر شد ✓", "Published ✓") else AppLang.t("ارسال شد؛ منتظر تأیید ادمین ⏳", "Sent; waiting for admin approval ⏳")
                    toast(statusLabel.text.toString())
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}
