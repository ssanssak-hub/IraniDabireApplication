package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.FreeDesignGalleryActivity
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.handwriting.HandwritingCodec
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingSettings
import com.example.persianfontkeyboard.handwriting.HandwritingView
import com.example.persianfontkeyboard.handwriting.HwOrigin
import com.example.persianfontkeyboard.handwriting.WordForms
import com.example.persianfontkeyboard.handwriting.WordOverrides
import kotlinx.coroutines.launch
import java.util.UUID
import com.example.persianfontkeyboard.showStyled

/** فرم افزودن / ویرایش واژه (فیلدهای اجباری و اختیاری مطابق سند). */
class AddEditWordActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_WORD_ID = "word_id"
        const val EXTRA_DICT_ID = "dict_id"
        const val EXTRA_TERM = "term"
        const val EXTRA_PHONETIC = "phonetic"
        const val EXTRA_PREFILL_JSON = "prefill_json"
        const val EXTRA_SCRIPT_INDEX = "script_index"
        /** پیش‌پر کردن خط (متن) و زبان؛ برای تکمیل واژگان سریع. */
        const val EXTRA_SCRIPT_TEXT = "script_text"
        const val EXTRA_LANG_ID = "lang_id"
        private const val PREFS = "dictionary_prefs"
    }

    private lateinit var repo: DictionaryRepository
    private lateinit var dictSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private lateinit var posSpinner: Spinner
    private lateinit var termBox: EditText
    private lateinit var farsiBox: EditText
    private lateinit var englishBox: EditText
    private lateinit var phoneticBox: EditText
    private lateinit var scriptBox: EditText
    private lateinit var etymologyBox: EditText
    private lateinit var notesBox: EditText
    private lateinit var examplesBox: EditText
    private lateinit var synonymsBox: EditText
    private lateinit var antonymsBox: EditText
    private lateinit var tagsBox: EditText
    private lateinit var keywordsBox: EditText
    private lateinit var audioBox: EditText
    private lateinit var imageBox: EditText
    private lateinit var iranianBox: EditText
    private lateinit var showIranianCheck: CheckBox

    // نگارش لاتین / عربی (فونت گوشی)، واج‌نویسی لاتین (فونت گوشی) و دست‌خط واژه
    private lateinit var latinBox: EditText
    private lateinit var arabicBox: EditText
    private lateinit var phonemicBox: EditText
    private lateinit var hwView: HandwritingView
    private lateinit var showHandwritingCheck: CheckBox
    private lateinit var appKeyboard: AppKeyboardAttach
    private val hwRepo by lazy { HandwritingRepository.get(this) }
    private var currentHwId: String? = null
    private var hwChanged = false
    private val designLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data?.getStringExtra(FreeDesignActivity.EXTRA_HANDWRITING_DATA)
            if (r.resultCode == RESULT_OK && data != null) setHandwriting(HandwritingCodec.decode(data))
        }
    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val path = r.data?.getStringExtra(FreeDesignActivity.EXTRA_PROJECT)
            if (r.resultCode == RESULT_OK && path != null) {
                val s = HandwritingCodec.fromProjectDir(File(path))
                if (s == null) toast("در این طراحی ضربهٔ قلمی پیدا نشد.") else setHandwriting(s)
            }
        }

    // منبع واژه (کتاب + صفحه + پیوند به کتابخانه) و هم‌ریشه‌ها
    private lateinit var sourceBookBox: EditText
    private lateinit var sourcePageBox: EditText
    private lateinit var sourceLinkLabel: TextView
    private var sourceKey: String = ""
    private var settingSource = false
    private lateinit var cognateBox: LinearLayout
    private class CognateRow(val view: LinearLayout, val lang: EditText, val form: EditText, val note: EditText)
    private val cognateRows = ArrayList<CognateRow>()

    // صدای دستی
    private lateinit var voiceStatus: TextView
    private lateinit var recordBtn: Button
    private val recorder by lazy { VoiceRecorder(this) }
    private val audio by lazy { AudioHelper(this) }
    private var newVoiceFile: File? = null
    private var removeVoice = false
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (recorder.isRecording) {
                updateVoiceStatus()
                ticker.postDelayed(this, 300)
            }
        }
    }
    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startRecording()
            else toast("بدون اجازهٔ میکروفون نمی‌توان ضبط کرد؛ می‌توانید فایل صوتی انتخاب کنید.")
        }
    private val pickAudio =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importAudio(uri)
        }
    private lateinit var submitCheck: CheckBox
    private lateinit var customBox: LinearLayout
    private val customInputs = LinkedHashMap<String, EditText>()
    private var pendingCustom: Map<String, String> = emptyMap()
    private lateinit var targetBox: LinearLayout
    private lateinit var targetModeSpinner: Spinner
    private lateinit var pubDictSpinner: Spinner
    private var pubDicts: List<RemoteDictionary> = emptyList()
    private var pubLoaded = false

    private var dicts: List<DictionaryEntity> = emptyList()
    private var editing: WordEntity? = null
    private var selectedScript: AncientScript? = null

    override fun screenTitle(): String =
        if (intent.hasExtra(EXTRA_WORD_ID)) "ویرایش واژه" else "افزودن واژه"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.isFillViewport = false
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun field(title: String, box: android.view.View, top: Int = 10) {
            content.addView(label(title, 11.5f, secondary = true), lp(top))
            content.addView(box, lp(3))
        }

        dictSpinner = spinner(listOf("…"))
        langSpinner = spinner(languageLabels())
        posSpinner = spinner(listOf("— نامشخص —") + PartsOfSpeech.all)

        termBox = input("واژه به خط اصلی (اجباری)").apply { textSize = 22f; typeface = glyphTypeface }
        farsiBox = input("ترجمهٔ فارسی (اجباری)")
        englishBox = input("ترجمهٔ انگلیسی")
        phoneticBox = input("آوانگاری (مثلاً adam)")
        scriptBox = scriptCombo("دبیره (خط) — از فهرست انتخاب کنید یا خط تازه بنویسید")
        etymologyBox = input("ریشه‌شناسی")
        notesBox = input("یادداشت", 2)
        examplesBox = input("مثال‌ها (هر مثال در یک خط)", 3)
        synonymsBox = input("مترادف‌ها (با ویرگول جدا کنید)")
        antonymsBox = input("متضادها (با ویرگول جدا کنید)")
        tagsBox = input("برچسب‌ها (با ویرگول جدا کنید)")
        keywordsBox = input("کلمات کلیدی اضافهٔ جستجو (اختیاری)")
        audioBox = input("نشانی فایل صوتی تلفظ (https، اختیاری)")
        imageBox = input("نشانی تصویر مرتبط (https، اختیاری)")
        // نگارش با دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه نمایش داده می‌شود
        iranianBox = input("نگارش با دبیرهٔ ایرانی (اختیاری)").apply { textSize = 22f; typeface = glyphTypeface }
        // لاتین، عربی و واج‌نویسی: با فونت پیش‌فرض گوشی
        latinBox = input("نگارش به خط لاتین (اختیاری؛ خالی = خودکار)").apply { typeface = Typeface.DEFAULT }
        arabicBox = input("نگارش به خط عربی (اختیاری؛ خالی = خودکار)").apply { typeface = Typeface.DEFAULT }
        phonemicBox = input("واج‌نویسی با خط لاتین (اختیاری)").apply { typeface = Typeface.DEFAULT }
        showHandwritingCheck = CheckBox(this).apply {
            text = "نمایش دست‌خط کنار آیکون بلندگو در کادر این واژه"
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = true
        }
        showIranianCheck = CheckBox(this).apply {
            text = "نمایش نگارش دبیرهٔ ایرانی همراه این واژه"
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = true
        }

        appKeyboard = AppKeyboardAttach(
            this, root,
            listOf(
                termBox, farsiBox, englishBox, phoneticBox, scriptBox,
                etymologyBox, notesBox, examplesBox, synonymsBox, antonymsBox, tagsBox, keywordsBox,
                audioBox, imageBox, iranianBox, latinBox, arabicBox, phonemicBox
            )
        )
        // کیبورد اپلیکیشن با باز شدن، اول خطِ همین واژه را نشان می‌دهد
        scriptBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = appKeyboard.preferScript(s?.toString()?.trim())
        })
        // دو گزینهٔ «کیبورد اپلیکیشن» و «کیبورد گوشی»؛ اطلاعات خط بالای کیبورد اپلیکیشن نشان داده می‌شود
        content.addView(appKeyboard.selector(), lp(0))
        // کادرهای ویرایش: پیش‌فرض با فونت اپلیکیشن؛ با این گزینه با فونت گوشی
        // (کادرهای لاتین، عربی، واج‌نویسی و نشانی‌ها همیشه با فونت گوشی می‌مانند؛
        //  آوانگاری، ترجمهٔ انگلیسی و ریشه‌شناسی هم همیشه فونت گوشی؛ نگارش دبیرهٔ ایرانی همیشه فونت اپلیکیشن)
        val fontBoxes = listOf(
            termBox, farsiBox, englishBox, phoneticBox, scriptBox, etymologyBox, notesBox,
            examplesBox, synonymsBox, antonymsBox, tagsBox, keywordsBox, iranianBox
        )
        fun applyEditFont() {
            for (b in fontBoxes) {
                when {
                    // نگارش با دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض اپلیکیشن (مستقل از انتخاب کاربر)
                    b === iranianBox -> lockFace(b, glyphTypeface, 22f)
                    // آوانگاری، ترجمهٔ انگلیسی و ریشه‌شناسی: همیشه با فونت پیش‌فرض گوشی
                    b === phoneticBox || b === englishBox || b === etymologyBox ->
                        lockFace(b, Typeface.DEFAULT, 15f)
                    b === termBox -> DictFontPrefs.apply(b, 16f, 22f)
                    else -> DictFontPrefs.apply(b, 14f, 15f)
                }
            }
        }
        content.addView(DictFontPrefs.checkBox(this) { applyEditFont() }, lp(0))
        applyEditFont()
        field("ذخیره در دیکشنری", dictSpinner, 10)
        field("زبان *", langSpinner)
        field("واژه *", termBox)

        val scriptRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scriptRow.addView(button("انتخاب دبیره", filled = false) { pickScript() }, LinearLayout.LayoutParams(0, -2, 1f))
        scriptRow.addView(
            button("ساخت خط از آوانگاری", filled = false) { convertFromPhonetic() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(scriptRow, lp(4))
        content.addView(
            label(
                "متن باستانی را می‌توانید از ویرایشگر اصلی یا مبدل برنامه کپی و اینجا بچسبانید. " +
                    "در دبیره‌های آبجدی (پهلوی، آرامی…) ممکن است «ساخت خط» به اسکلت همخوانی نیاز داشته باشد.",
                10.5f, secondary = true
            ),
            lp(2)
        )

        field("ترجمهٔ فارسی *", farsiBox)
        field("دبیره (خط) *", scriptBox)
        field("آوانگاری", phoneticBox)
        field("نگارش با دبیرهٔ ایرانی", iranianBox)
        content.addView(button("کپی از آوانگاری", filled = false) { iranianBox.setText(phoneticBox.text) }, lp(4))
        content.addView(showIranianCheck, lp(2))
        field("نگارش به خط لاتین", latinBox)
        field("نگارش به خط عربی", arabicBox)
        content.addView(button("پر کردن خودکار نگارش‌های خالی از روی واژه", filled = false) { fillWritingsAuto() }, lp(4))
        field("واج‌نویسی (با خط لاتین)", phonemicBox)

        // ─── دست‌خط واژه (برای واژهٔ تازه و واژه‌های ساخته‌شده) ───
        content.addView(label("دست‌خط واژه", 11.5f, secondary = true), lp(12))
        hwView = HandwritingView(this).apply {
            placeholder = "هنوز دست‌خطی نیست؛ «نوشتن با طراحی آزاد» را بزنید"
            useOriginalColors = HandwritingSettings.originalColors(this@AddEditWordActivity)
            background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface), color(com.example.persianfontkeyboard.R.attr.appSecondaryText), 12)
            setOnClickListener { play() }
        }
        content.addView(hwView, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(3) })
        val hwRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hwRow1.addView(button("✍ نوشتن با طراحی آزاد") { openFreeDesign() }, LinearLayout.LayoutParams(0, -2, 1f))
        hwRow1.addView(button("▶ پخش", filled = false) { hwView.play() }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hwRow1, lp(4))
        val hwRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hwRow2.addView(button("📂 از طراحی ذخیره‌شده", filled = false) { pickFromGallery() }, LinearLayout.LayoutParams(0, -2, 1f))
        hwRow2.addView(button("🗑 پاک کردن", filled = false) { setHandwriting(null) }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hwRow2, lp(0))
        content.addView(showHandwritingCheck, lp(2))
        content.addView(
            label(
                "دست‌خط اسکن و به‌صورت شکل برداری ذخیره می‌شود (نه عکس) و با رنگ تم برنامه نمایش داده می‌شود.",
                10.5f, secondary = true
            ),
            lp(2)
        )
        field("ترجمهٔ انگلیسی", englishBox)
        field("نوع واژه", posSpinner)
        field("ریشه‌شناسی", etymologyBox)

        // ─── هم‌ریشه‌ها (سیر تاریخی واژه در زبان‌ها و دوره‌ها) ───
        content.addView(label("هم‌ریشه‌ها در زبان‌ها و دوره‌های دیگر", 11.5f, secondary = true), lp(10))
        cognateBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(cognateBox, lp(3))
        content.addView(button("➕ افزودن شکل هم‌ریشه", filled = false) { addCognateRow(null) }, lp(4))
        content.addView(
            label(
                "مثلاً برای «اسب»: پارسی باستان aspa ← پارسی میانه asp ← فارسی نو اسب. " +
                    "اگر هر شکل خودش در دیکشنری باشد، در جزئیات واژه با یک لمس باز می‌شود و با جستجوی آن شکل، این واژه هم پیدا می‌شود.",
                10.5f, secondary = true
            ),
            lp(2)
        )

        // ─── منبع واژه ───
        content.addView(label("منبع واژه", 11.5f, secondary = true), lp(12))
        sourceBookBox = input("نام کتاب یا منبع")
        content.addView(sourceBookBox, lp(3))
        sourcePageBox = input("شمارهٔ صفحه (اختیاری)").apply { inputType = InputType.TYPE_CLASS_NUMBER }
        content.addView(sourcePageBox, lp(6))
        sourceLinkLabel = label("", 10.5f, secondary = true)
        content.addView(sourceLinkLabel, lp(4))
        content.addView(button("📚 انتخاب کتاب از کتابخانه", filled = false) { pickSource() }, lp(4))
        sourceBookBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                // با ویرایش دستیِ نام کتاب، پیوند قبلی به کتابخانه قطع می‌شود
                if (!settingSource && sourceKey.isNotEmpty()) sourceKey = ""
                updateSourceLabel()
            }
        })
        field("یادداشت", notesBox)
        field("مثال‌ها", examplesBox)
        field("مترادف‌ها", synonymsBox)
        field("متضادها", antonymsBox)
        field("برچسب‌ها", tagsBox)
        customBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(customBox, lp(10))
        field("کلمات کلیدی جستجو", keywordsBox)
        content.addView(label("صدای تلفظ", 11.5f, secondary = true), lp(10))
        content.addView(audioBox, lp(3))
        voiceStatus = label("", 11.5f, secondary = true)
        content.addView(voiceStatus, lp(6))
        recordBtn = button("⏺ ضبط صدا") { toggleRecord() }
        val voiceRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceRow1.addView(recordBtn, LinearLayout.LayoutParams(0, -2, 1f))
        voiceRow1.addView(
            button("انتخاب فایل صوتی", filled = false) { pickAudio.launch(arrayOf("audio/*")) },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(voiceRow1, lp(2))
        val voiceRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceRow2.addView(button("▶ پخش", filled = false) { playVoice() }, LinearLayout.LayoutParams(0, -2, 1f))
        voiceRow2.addView(button("🗑 حذف صدای دستی", filled = false) { deleteVoice() }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(voiceRow2, lp(0))
        content.addView(button("🗣 ساخت صدا با موتور گفتار (از آوانگاری)", filled = false) { makeMachineVoice() }, lp(0))
        content.addView(
            label(
                "صدای دستی همراه واژه ذخیره می‌شود و در جستجو و جزئیات با نماد 🔊 پخش می‌شود. " +
                    "اگر هم لینک و هم صدای دستی باشد، صدای دستی اول پخش می‌شود.",
                10.5f, secondary = true
            ),
            lp(2)
        )
        field("تصویر", imageBox)

        submitCheck = CheckBox(this).apply {
            text = "ارسال برای نمایش عمومی (پس از بررسی ادمین)"
            textSize = 12.5f
            setTextColor(textColor())
        }
        content.addView(submitCheck, lp(14))
        targetBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        targetModeSpinner = spinner(
            listOf("استخر مشترک (واژگان عمومی برنامه)", "یک دیکشنری عمومی مشخص", "هر دو: استخر مشترک + دیکشنری مشخص")
        )
        pubDictSpinner = spinner(listOf("— دیکشنری عمومی —"))
        pubDictSpinner.visibility = android.view.View.GONE
        targetBox.addView(label("ارسال به", 11.5f, secondary = true), lp(4))
        targetBox.addView(targetModeSpinner, lp(3))
        targetBox.addView(pubDictSpinner, lp(6))
        content.addView(targetBox, lp(4))
        submitCheck.setOnCheckedChangeListener { _, on ->
            targetBox.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
            if (on) ensurePubDicts()
        }
        targetModeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                pubDictSpinner.visibility = if (pos == 0) android.view.View.GONE else android.view.View.VISIBLE
                if (pos != 0) ensurePubDicts()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) = Unit
        }
        content.addView(
            label("ارسال نیاز به ورود به حساب دارد. واژهٔ شما همیشه در دیکشنری محلی خودتان هم ذخیره می‌شود.", 10.5f, secondary = true),
            lp(0)
        )
        content.addView(button("ذخیره") { save() }, lp(14))

        lifecycleScope.launch { loadData() }
    }

    private suspend fun loadData() {
        dicts = repo.editableDictionaries()
        dictSpinner.adapter = ThemedSpinnerAdapter(
            this, dicts.map { it.name }, textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface)
        )

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wordId = intent.getStringExtra(EXTRA_WORD_ID)
        val w = if (wordId != null) repo.word(wordId) else null
        editing = w

        if (w != null) {
            dictSpinner.setSelection(dicts.indexOfFirst { it.id == w.dictionaryId }.coerceAtLeast(0))
            langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == w.language }.coerceAtLeast(0))
            termBox.setText(w.term)
            farsiBox.setText(w.farsi)
            englishBox.setText(w.english)
            phoneticBox.setText(w.phonetic)
            scriptBox.setText(w.script)
            posSpinner.setSelection(PartsOfSpeech.all.indexOf(w.partOfSpeech) + 1)
            etymologyBox.setText(w.etymology)
            notesBox.setText(w.notes)
            examplesBox.setText(w.examples.joinToString("\n"))
            synonymsBox.setText(w.synonyms.joinToString("، "))
            antonymsBox.setText(w.antonyms.joinToString("، "))
            tagsBox.setText(w.tags.joinToString("، "))
            audioBox.setText(w.audioUrl)
            imageBox.setText(w.imageUrl)
            iranianBox.setText(w.iranianWriting)
            showIranianCheck.isChecked = w.showIranian
            latinBox.setText(w.latinWriting)
            arabicBox.setText(w.arabicWriting)
            phonemicBox.setText(w.phonemic)
            showHandwritingCheck.isChecked = w.showHandwriting
            // دست‌خطِ این واژه (اگر دارد) برای ویرایش یا افزودن دست‌خط تازه
            runSafely { hwRepo.forWord(w) }.getOrNull()?.let { h ->
                currentHwId = if (h.origin == HwOrigin.MINE) h.id else null
                HandwritingCodec.decode(h.data)?.let { hwView.setShape(it) }
            }
            fillSourceAndCognates(w)
            val auto = TextNormalizer.autoTerms(w).toSet()
            keywordsBox.setText(w.searchTerms.filter { it !in auto }.joinToString("، "))
            selectedScript = AncientScript.values().firstOrNull { it.title == w.script }
            pendingCustom = w.customValues()
            submitCheck.isEnabled = false
            submitCheck.text = "ارسال عمومی فقط هنگام افزودن واژهٔ جدید ممکن است"
        } else {
            val wantedDict = intent.getStringExtra(EXTRA_DICT_ID).orEmpty()
            val di = dicts.indexOfFirst { it.id == wantedDict }
            if (di >= 0) dictSpinner.setSelection(di)
            val lastLang = prefs.getString("last_language", "old_persian")
            langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == lastLang }.coerceAtLeast(0))
            intent.getStringExtra(EXTRA_TERM)?.let { termBox.setText(it) }
            scriptBox.setText(LanguageCatalog.all[langSpinner.selectedItemPosition].script)
            intent.getStringExtra(EXTRA_PHONETIC)?.takeIf { it.isNotBlank() }?.let { phoneticBox.setText(it) }
            intent.getStringExtra(EXTRA_PREFILL_JSON)?.let { js ->
                val pre = try { com.google.gson.Gson().fromJson(js, WordEntity::class.java) } catch (e: Exception) { null }
                if (pre != null) {
                    fillFrom(pre)
                    submitCheck.isChecked = true
                }
            }
            intent.getStringExtra(EXTRA_LANG_ID)?.takeIf { it.isNotBlank() }?.let { id ->
                val li = LanguageCatalog.all.indexOfFirst { it.id == id }
                if (li >= 0) langSpinner.setSelection(li)
            }
            intent.getStringExtra(EXTRA_SCRIPT_TEXT)?.takeIf { it.isNotBlank() }?.let { t ->
                scriptBox.setText(t)
                selectedScript = AncientScript.values().firstOrNull { it.title == t }
            }
            val si = intent.getIntExtra(EXTRA_SCRIPT_INDEX, -1)
            val all = AncientScript.values()
            if (si in all.indices) {
                selectedScript = all[si]
                scriptBox.setText(all[si].title)
                langSpinner.setSelection(
                    LanguageCatalog.all.indexOfFirst { it.id == repo.languageIdFor(all[si]) }.coerceAtLeast(0)
                )
            }
        }
        dictSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) = rebuildCustom()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) = Unit
        }
        rebuildCustom()
        updateVoiceStatus()
        loadScriptChoices()
    }

    // ------------------------------------------------------------------ صدای دستی

    private fun currentVoiceFile(): File? =
        newVoiceFile ?: if (removeVoice) null else AudioStore.file(this, editing?.audioPath.orEmpty())

    private fun secs(ms: Long) = String.format(java.util.Locale.US, "%.1f", ms / 1000.0)

    private fun updateVoiceStatus() {
        voiceStatus.text = when {
            recorder.isRecording -> "در حال ضبط… ${secs(recorder.elapsedMs())} از ${VoiceRecorder.MAX_MS / 1000} ثانیه"
            newVoiceFile != null -> "صدای جدید (با «ذخیره» نگه داشته می‌شود): ${secs(AudioStore.durationMs(newVoiceFile!!))} ثانیه"
            currentVoiceFile() != null -> "صدای ذخیره‌شده: ${secs(AudioStore.durationMs(currentVoiceFile()!!))} ثانیه"
            else -> "صدای دستی ندارد؛ می‌توانید ضبط کنید، فایل انتخاب کنید، با موتور گفتار بسازید یا لینک بنویسید."
        }
    }

    private fun toggleRecord() {
        if (recorder.isRecording) {
            stopRecording()
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startRecording()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecording() {
        audio.stop()
        try {
            recorder.onAutoStop = { stopRecording() }
            recorder.start()
            recordBtn.text = "⏹ توقف ضبط"
            ticker.post(tick)
            updateVoiceStatus()
        } catch (e: Exception) {
            toast("ضبط شروع نشد؛ شاید برنامهٔ دیگری از میکروفون استفاده می‌کند.")
        }
    }

    private fun stopRecording() {
        ticker.removeCallbacks(tick)
        val f = recorder.stop()
        recordBtn.text = "⏺ ضبط صدا"
        if (f == null) {
            toast("ضبط خیلی کوتاه بود یا ناموفق شد.")
            updateVoiceStatus()
        } else {
            setNewVoice(f)
        }
    }

    private fun setNewVoice(f: File) {
        newVoiceFile?.delete()
        newVoiceFile = f
        removeVoice = false
        updateVoiceStatus()
    }

    private fun importAudio(uri: android.net.Uri) {
        lifecycleScope.launch {
            runSafely { withContext(Dispatchers.IO) { AudioStore.importUri(this@AddEditWordActivity, uri) } }
                .onSuccess { setNewVoice(it) }
                .onFailure { toast(it.message ?: "فایل صوتی خوانده نشد.") }
        }
    }

    private fun playVoice() {
        val f = currentVoiceFile()
        val url = audioBox.text.toString().trim()
        when {
            f != null -> audio.playFile(f, { toast(it) })
            url.startsWith("https://") -> audio.playUrl(url, { toast(it) })
            else -> toast("صدایی برای پخش نیست.")
        }
    }

    private fun deleteVoice() {
        newVoiceFile?.delete()
        newVoiceFile = null
        removeVoice = true
        updateVoiceStatus()
    }

    /** تلفظ ماشینی (با تنظیمات «موتور گفتار») را به یک فایل صوتی تبدیل می‌کند تا همراه واژه بماند. */
    private fun makeMachineVoice() {
        val plan = SpeechSettings.plan(this, phoneticBox.text.toString(), farsiBox.text.toString())
        val tmp = AudioStore.tempFile(this, "wav")
        toast("در حال ساخت صدا…")
        audio.synthesizeToFile(plan, tmp) { ok, err ->
            if (ok && tmp.exists() && tmp.length() > 0 && tmp.length() <= AudioStore.MAX_LOCAL_BYTES) {
                setNewVoice(tmp)
            } else {
                tmp.delete()
                toast(err ?: "صدا ساخته نشد.")
            }
        }
    }

    override fun onDestroy() {
        ticker.removeCallbacks(tick)
        recorder.cancel()
        audio.release()
        newVoiceFile?.delete()
        super.onDestroy()
    }

    // ───────────────────────── منبع و هم‌ریشه‌ها ─────────────────────────

    private fun fillSourceAndCognates(w: WordEntity) {
        settingSource = true
        sourceBookBox.setText(w.sourceBook)
        sourcePageBox.setText(if (w.sourcePage > 0) w.sourcePage.toString() else "")
        sourceKey = w.sourceKey
        settingSource = false
        updateSourceLabel()
        cognateBox.removeAllViews()
        cognateRows.clear()
        w.cognateList().forEach { addCognateRow(it) }
    }

    private fun updateSourceLabel() {
        sourceLinkLabel.text = when {
            sourceKey.isNotEmpty() ->
                "🔗 به کتاب کتابخانه وصل است؛ در جزئیات واژه با یک لمس همان صفحه باز می‌شود."
            !sourceBookBox.text.isNullOrBlank() ->
                "فقط متن است. با «انتخاب کتاب از کتابخانه» می‌توانید آن را به کتاب وصل کنید."
            else -> ""
        }
    }

    private fun pickSource() {
        lifecycleScope.launch {
            val list = runSafely { LibraryBridge.choices(this@AddEditWordActivity) }.getOrDefault(emptyList())
            if (list.isEmpty()) {
                toast("کتابخانه خالی است؛ ابتدا از «کتابخانه» کتاب اضافه یا از مخزن گیت‌هاب دانلود کنید.")
                return@launch
            }
            val labels = list.map { (if (it.downloaded) "📗 " else "☁ ") + it.title }.toTypedArray()
            AlertDialog.Builder(this@AddEditWordActivity)
                .setTitle("کتاب منبع")
                .setItems(labels) { _, i ->
                    settingSource = true
                    sourceBookBox.setText(list[i].title)
                    sourceKey = list[i].key
                    settingSource = false
                    updateSourceLabel()
                }
                .setNegativeButton("انصراف", null)
                .showStyled()
        }
    }

    private fun addCognateRow(c: Cognate?) {
        val lang = input("زبان / دوره (مثلاً پارسی میانه)")
        val form = input("شکل واژه (مثلاً asp)")
        val note = input("توضیح (اختیاری)")
        lang.setText(c?.language.orEmpty())
        form.setText(c?.form.orEmpty())
        note.setText(c?.note.orEmpty())
        val row = card()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(lang, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button("زبان‌ها", filled = false) { pickCognateLanguage(lang) }, LinearLayout.LayoutParams(-2, -2))
        row.addView(top, lp(0))
        row.addView(form, lp(4))
        row.addView(note, lp(4))
        row.addView(button("🗑 حذف این مورد", filled = false) {
            cognateBox.removeView(row)
            cognateRows.removeAll { it.view === row }
        }, lp(4))
        cognateBox.addView(row, lp(6))
        cognateRows.add(CognateRow(row, lang, form, note))
    }

    private fun pickCognateLanguage(target: EditText) {
        val all = LanguageCatalog.all
        AlertDialog.Builder(this)
            .setTitle("زبان")
            .setItems(all.map { it.fa }.toTypedArray()) { _, i -> target.setText(all[i].fa) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun readCognates(): List<Cognate> =
        cognateRows.map {
            Cognate(it.lang.text.toString().trim(), it.form.text.toString().trim(), it.note.text.toString().trim())
        }.filter { it.form.isNotEmpty() }

    /** پرکردن فرم از یک واژهٔ ردشده برای اصلاح و ارسال دوباره. */
    private fun fillFrom(w: WordEntity) {
        termBox.setText(w.term)
        farsiBox.setText(w.farsi)
        englishBox.setText(w.english)
        phoneticBox.setText(w.phonetic)
        scriptBox.setText(w.script)
        langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == w.language }.coerceAtLeast(0))
        posSpinner.setSelection(PartsOfSpeech.all.indexOf(w.partOfSpeech) + 1)
        etymologyBox.setText(w.etymology)
        notesBox.setText(w.notes)
        examplesBox.setText(w.examples.joinToString("\n"))
        synonymsBox.setText(w.synonyms.joinToString("، "))
        antonymsBox.setText(w.antonyms.joinToString("، "))
        tagsBox.setText(w.tags.joinToString("، "))
        audioBox.setText(w.audioUrl)
        imageBox.setText(w.imageUrl)
        iranianBox.setText(w.iranianWriting)
        showIranianCheck.isChecked = w.showIranian || w.iranianWriting.isBlank()
        latinBox.setText(w.latinWriting)
        arabicBox.setText(w.arabicWriting)
        phonemicBox.setText(w.phonemic)
        showHandwritingCheck.isChecked = w.showHandwriting
        fillSourceAndCognates(w)
        selectedScript = AncientScript.values().firstOrNull { it.title == w.script }
        pendingCustom = w.customValues()
    }

    /** ورودی فیلدهای سفارشی دیکشنریِ انتخاب‌شده (مقدارهای واردشده هنگام تغییر دیکشنری حفظ می‌شوند). */
    private fun rebuildCustom() {
        val keep = HashMap<String, String>(pendingCustom)
        customInputs.forEach { (k, e) -> keep[k] = e.text.toString() }
        pendingCustom = keep
        customBox.removeAllViews()
        customInputs.clear()
        val d = dicts.getOrNull(dictSpinner.selectedItemPosition) ?: return
        val fields = CustomFieldsJson.parseFields(d.customFields)
        if (fields.isEmpty()) return
        customBox.addView(label("فیلدهای سفارشی این دیکشنری", 12.5f, bold = true))
        for (f in fields) {
            val e = input("${f.name} (${CustomFieldsJson.typeTitle(f.type)})").apply {
                if (f.type == "number") {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                }
                setText(keep[f.name].orEmpty())
            }
            customInputs[f.name] = e
            customBox.addView(label(f.name, 11.5f, secondary = true), lp(8))
            customBox.addView(e, lp(3))
        }
    }

    private fun ensurePubDicts() {
        if (pubLoaded) return
        lifecycleScope.launch {
            runSafely { RemoteDictionaries.list() }
                .onSuccess {
                    pubDicts = it
                    pubLoaded = true
                    pubDictSpinner.adapter = ThemedSpinnerAdapter(
                        this@AddEditWordActivity,
                        if (it.isEmpty()) listOf("هنوز دیکشنری عمومی‌ای منتشر نشده") else it.map { d -> d.name },
                        textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface)
                    )
                }
                .onFailure { toast("فهرست دیکشنری‌های عمومی دریافت نشد: ${friendlyError(it)}") }
        }
    }

    /** فونت و اندازهٔ یک کادر را قفل می‌کند؛ انتخاب «فونت گوشی» روی آن اثر ندارد. */
    private fun lockFace(b: EditText, face: Typeface, sp: Float) {
        val sel = b.selectionStart
        b.typeface = face
        b.textSize = sp
        if (sel in 0..b.length()) b.setSelection(sel)
    }

    /**
     * کادر دبیره (خط): با لمس، فهرست دبیره‌های موجود باز می‌شود تا کاربر یکی را بردارد
     * (با تایپ هم فهرست فیلتر می‌شود)؛ و اگر خط تازه‌ای می‌خواهد، همان را در کادر می‌نویسد.
     */
    private fun scriptCombo(hint: String): AutoCompleteTextView = AutoCompleteTextView(this).apply {
        this.hint = hint
        setHintTextColor(color(com.example.persianfontkeyboard.R.attr.appSecondaryText))
        setTextColor(textColor())
        textSize = 14f
        textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG_RTL
        gravity = android.view.Gravity.START or android.view.Gravity.TOP
        background = roundBg(
            color(com.example.persianfontkeyboard.R.attr.appSurface),
            color(com.example.persianfontkeyboard.R.attr.appSecondaryText), 10
        )
        setPadding(dp(12), dp(10), dp(12), dp(10))
        inputType = InputType.TYPE_CLASS_TEXT
        setSingleLine(true)
        threshold = 0
        setDropDownBackgroundDrawable(roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface), 0, 8))
        // پیکان کوچک که نشان بدهد کادر فهرست دارد
        val arrow = androidx.core.content.ContextCompat.getDrawable(context, android.R.drawable.arrow_down_float)?.mutate()
        arrow?.setTint(textColor())
        setCompoundDrawablesRelativeWithIntrinsicBounds(arrow, null, null, null)
        compoundDrawablePadding = dp(6)
        fun openAll() {
            val a = adapter ?: return
            // با متن فعلی فیلتر نشود: همهٔ دبیره‌ها دیده شوند
            (a as? android.widget.Filterable)?.filter?.filter(null) { if (isAttachedToWindow) showDropDown() }
        }
        setOnClickListener { openAll() }
        setOnItemClickListener { _, _, pos, _ ->
            val t = adapter.getItem(pos)?.toString().orEmpty()
            selectedScript = AncientScript.values().firstOrNull { it.title == t }
        }
    }

    /** فهرست دبیره‌های قابل‌انتخاب: دبیره‌های برنامه + دبیرهٔ زبان‌ها + دبیره‌هایی که کاربر قبلاً نوشته. */
    private suspend fun loadScriptChoices() {
        val out = LinkedHashSet<String>()
        AncientScript.values().forEach { out.add(it.title) }
        LanguageCatalog.all.forEach { l ->
            if (l.script.isNotBlank()) out.add(l.script)
            l.scripts.forEach { if (it.isNotBlank()) out.add(it) }
        }
        runSafely { repo.scripts() }.getOrNull()?.forEach { if (it.isNotBlank()) out.add(it.trim()) }
        dicts.forEach { if (it.script.isNotBlank()) out.add(it.script.trim()) }
        val fg = textColor()
        val bg = color(com.example.persianfontkeyboard.R.attr.appSurface)
        val ad = object : android.widget.ArrayAdapter<String>(
            this, android.R.layout.simple_dropdown_item_1line, out.toList()
        ) {
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View =
                (super.getView(position, convertView, parent) as TextView).apply {
                    setTextColor(fg); setBackgroundColor(bg); textSize = 13f
                    textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG_RTL
                }
        }
        (scriptBox as AutoCompleteTextView).setAdapter(ad)
    }

    private fun pickScript() {
        val scripts = AncientScript.values()
        val names = (scripts.map { it.title } + "سایر (خودم می‌نویسم)").toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("انتخاب دبیره")
            .setItems(names) { _, i ->
                if (i < scripts.size) {
                    selectedScript = scripts[i]
                    scriptBox.setText(scripts[i].title)
                } else {
                    selectedScript = null
                    scriptBox.requestFocus()
                }
            }
            .showStyled()
    }

    private fun convertFromPhonetic() {
        val s = selectedScript
        val ph = phoneticBox.text.toString().trim()
        when {
            s == null -> toast("اول «انتخاب دبیره» را بزنید و یکی از دبیره‌های برنامه را برگزینید.")
            ph.isEmpty() -> toast("اول آوانگاری (لاتین) را بنویسید.")
            else -> {
                val out = try { ScriptConverter.convert(ph, s) } catch (e: Exception) { "" }
                if (out.isBlank()) toast("تبدیل ممکن نشد.") else termBox.setText(out)
            }
        }
    }

    // ------------------------------------------------------------------ دست‌خط واژه

    private fun setHandwriting(s: com.example.persianfontkeyboard.handwriting.HandwritingShape?) {
        hwView.setShape(s)
        hwChanged = true
        if (s != null) hwView.play(1200)
    }

    private fun openFreeDesign() {
        if (!HandwritingSettings.allowFreeDesign(this)) {
            toast("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.")
            return
        }
        val term = termBox.text.toString().trim()
        if (term.isEmpty()) {
            toast("اول واژه را بنویسید.")
            return
        }
        val i = Intent(this, FreeDesignActivity::class.java)
            .putExtra(FreeDesignActivity.EXTRA_HANDWRITING_WORD, term)
        hwView.getShape()?.let { i.putExtra(FreeDesignActivity.EXTRA_HANDWRITING_PRELOAD, HandwritingCodec.encode(it)) }
        designLauncher.launch(i)
    }

    private fun pickFromGallery() {
        if (!HandwritingSettings.allowFreeDesign(this)) {
            toast("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.")
            return
        }
        galleryLauncher.launch(Intent(this, FreeDesignGalleryActivity::class.java))
    }

    /** دست‌خط فرم را (در صورت تغییر) به همین واژه وصل می‌کند؛ با «پاک کردن»، دست‌خط خودِ کاربر حذف می‌شود. */
    private suspend fun saveHandwriting(word: WordEntity, langId: String) {
        if (!hwChanged) return
        val shape = hwView.getShape()
        val existing = currentHwId
        if (shape == null) {
            if (existing != null) {
                runSafely { hwRepo.delete(existing) }
                currentHwId = null
            }
            return
        }
        runSafely {
            val info = WordForms.resolve(this, word.term, word.script, word.language, word)
                .let { base ->
                    com.example.persianfontkeyboard.handwriting.WordInfo(
                        base.term, base.scriptTitle, base.ancient, base.latin, base.arabic, base.irani,
                        base.languageName, word.phonetic.ifBlank { base.phoneticLatin }, base.dictionaryName,
                        word.farsi, word.english, word.partOfSpeech, word, word.phonemic
                    )
                }
            val h = hwRepo.saveMine(
                existing, info, HandwritingCodec.encode(shape), langId,
                WordOverrides(word.latinWriting, word.arabicWriting, word.iranianWriting)
            )
            // پیوند با واژه (wordId) و نام دیکشنری
            hwRepo.update(h.copy(wordId = word.id, dictionaryName = info.dictionaryName))
            currentHwId = h.id
        }
    }

    /** نگارش‌های خالی (لاتین، عربی، دبیرهٔ ایرانی) را از روی واژه و خط آن پر می‌کند؛ پس از آن قابل ویرایش‌اند. */
    private fun fillWritingsAuto() {
        val term = termBox.text.toString().trim()
        if (term.isEmpty()) { toast("اول واژه را بنویسید."); return }
        val langId = LanguageCatalog.all.getOrNull(langSpinner.selectedItemPosition)?.id.orEmpty()
        lifecycleScope.launch {
            val info = runSafely { WordForms.resolve(this@AddEditWordActivity, term, scriptBox.text.toString().trim(), langId) }
                .getOrElse { toast("تبدیل ممکن نشد."); return@launch }
            if (latinBox.text.isBlank()) latinBox.setText(info.latin)
            if (arabicBox.text.isBlank()) arabicBox.setText(info.arabic)
            if (iranianBox.text.isBlank()) iranianBox.setText(info.irani)
            toast("نگارش‌های خالی پر شد؛ اگر اشتباه بود خودتان تصحیح کنید.")
        }
    }

    private fun csv(box: EditText): List<String> =
        box.text.toString().split(',', '،', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun save() {
        val term = termBox.text.toString().trim()
        val farsi = farsiBox.text.toString().trim()
        val script = scriptBox.text.toString().trim()
        if (term.isEmpty()) { termBox.error = "واژه را بنویسید"; return }
        if (farsi.isEmpty()) { farsiBox.error = "ترجمهٔ فارسی را بنویسید"; return }
        if (script.isEmpty()) { scriptBox.error = "دبیره را مشخص کنید"; return }
        val dict = dicts.getOrNull(dictSpinner.selectedItemPosition)
        if (dict == null) { toast("دیکشنری انتخاب نشده است."); return }
        val audio = audioBox.text.toString().trim()
        val image = imageBox.text.toString().trim()
        if (audio.isNotEmpty() && !audio.startsWith("https://")) { audioBox.error = "نشانی باید با https:// شروع شود"; return }
        if (image.isNotEmpty() && !image.startsWith("https://")) { imageBox.error = "نشانی باید با https:// شروع شود"; return }
        if (submitCheck.isChecked && submitCheck.isEnabled && targetModeSpinner.selectedItemPosition != 0 &&
            pubDicts.isEmpty()
        ) {
            toast("دیکشنری عمومی‌ای برای انتخاب نیست؛ فقط «استخر مشترک» را برگزینید.")
            return
        }
        if (submitCheck.isChecked && submitCheck.isEnabled && !AuthRepository.isSignedIn()) {
            toast("برای ارسال عمومی باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }

        val lang = LanguageCatalog.all[langSpinner.selectedItemPosition]
        val old = editing
        val now = System.currentTimeMillis()
        val pos = if (posSpinner.selectedItemPosition == 0) "" else PartsOfSpeech.all[posSpinner.selectedItemPosition - 1]
        val word = WordEntity(
            id = old?.id ?: UUID.randomUUID().toString(),
            dictionaryId = dict.id,
            term = term,
            farsi = farsi,
            english = englishBox.text.toString().trim(),
            phonetic = phoneticBox.text.toString().trim(),
            language = lang.id,
            script = script,
            partOfSpeech = pos,
            etymology = etymologyBox.text.toString().trim(),
            notes = notesBox.text.toString().trim(),
            examples = examplesBox.text.toString().split('\n').map { it.trim() }.filter { it.isNotEmpty() },
            synonyms = csv(synonymsBox),
            antonyms = csv(antonymsBox),
            tags = csv(tagsBox),
            audioUrl = audio,
            imageUrl = image,
            audioPath = old?.audioPath.orEmpty(),
            iranianWriting = iranianBox.text.toString().trim(),
            showIranian = showIranianCheck.isChecked,
            latinWriting = latinBox.text.toString().trim(),
            arabicWriting = arabicBox.text.toString().trim(),
            phonemic = phonemicBox.text.toString().trim(),
            showHandwriting = showHandwritingCheck.isChecked,
            sourceBook = sourceBookBox.text.toString().trim(),
            sourceKey = if (sourceBookBox.text.isNullOrBlank()) "" else sourceKey,
            sourcePage = sourcePageBox.text.toString().trim().toIntOrNull()?.coerceIn(0, 100000) ?: 0,
            cognates = CognateJson.toJson(readCognates()),
            status = "approved",
            contributorId = AuthRepository.currentUser()?.uid ?: "local",
            createdAt = old?.createdAt ?: now,
            updatedAt = now,
            custom = CustomFieldsJson.valuesToJson(
                pendingCustom.filterKeys { it !in customInputs.keys } +
                    customInputs.mapValues { it.value.text.toString().trim() }
            )
        ).reindexed(csv(keywordsBox))

        lifecycleScope.launch {
            val isDup = repo.hasDuplicate(dict.id, word.termKey, word.id)
            if (isDup) {
                AlertDialog.Builder(this@AddEditWordActivity)
                    .setMessage("این واژه از قبل در این دیکشنری هست. باز هم ذخیره شود؟")
                    .setPositiveButton("ذخیره") { _, _ -> lifecycleScope.launch { commit(word, lang.id) } }
                    .setNegativeButton("انصراف", null)
                    .showStyled()
            } else {
                commit(word, lang.id)
            }
        }
    }

    private suspend fun commit(input: WordEntity, langId: String) {
        var word = input
        // صدای دستی: فایل جدید جایگزین قبلی می‌شود یا صدای قبلی حذف می‌شود
        val oldAudio = editing?.audioPath.orEmpty()
        val pending = newVoiceFile
        if (pending != null && pending.exists()) {
            val name = AudioStore.adopt(this, pending)
            newVoiceFile = null
            if (oldAudio.isNotBlank()) AudioStore.delete(this, oldAudio)
            word = word.copy(audioPath = name)
        } else if (removeVoice && oldAudio.isNotBlank()) {
            AudioStore.delete(this, oldAudio)
            word = word.copy(audioPath = "")
        }
        repo.saveWord(word)
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last_language", langId).apply()
        saveHandwriting(word, langId)
        // واژهٔ کامل شد: نسخهٔ ناقصش در «واژگان سریع» دیگر لازم نیست
        runSafely { QuickWords.deleteByTermKey(this, word.termKey) }
        com.example.persianfontkeyboard.SwipeLexicon.ensureLoaded(this, force = true)

        if (submitCheck.isChecked && submitCheck.isEnabled) {
            val admin = AuthRepository.isAdmin()
            val dictId = pubDicts.getOrNull(pubDictSpinner.selectedItemPosition)?.id.orEmpty()
            val targets = when (targetModeSpinner.selectedItemPosition) {
                0 -> listOf("")
                1 -> listOf(dictId)
                else -> listOf("", dictId)
            }
            val remaining = ArrayList(targets)
            var status = ""
            var failure: Throwable? = null
            for (t in targets) {
                val r = runSafely { DictionaryRemote.submitWord(word, admin, t) }
                if (r.isSuccess) {
                    status = r.getOrNull().orEmpty()
                    remaining.remove(t)
                } else {
                    failure = r.exceptionOrNull()
                    break
                }
            }
            val err = failure
            if (err == null) {
                toast(if (status == "approved") "واژه منتشر شد" else "واژه برای بررسی ارسال شد")
            } else {
                val uid = AuthRepository.currentUser()?.uid
                if (uid != null && DictionaryRemote.isOffline(err)) {
                    SyncQueue.add(this, word, uid, remaining)
                    SyncQueue.schedule(this)
                    toast("اینترنت نبود؛ واژه در دیکشنری شما ذخیره شد و در صف ارسال ماند. با وصل‌شدن اینترنت خودکار ارسال می‌شود.")
                } else {
                    toast("در دیکشنری شما ذخیره شد، اما ارسال عمومی نشد: ${friendlyError(err)}")
                }
            }
        } else {
            toast("ذخیره شد")
        }
        finish()
    }
}
