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
import com.example.persianfontkeyboard.AppLang

/** فرم افزودن / ویرایش واژه (فیلدهای اجباری و اختیاری مطابق سند). */
class AddEditWordActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_WORD_ID = "word_id"
        const val EXTRA_FOCUS_HANDWRITING = "focus_handwriting"
        const val EXTRA_NEXT_IDS = "next_word_ids"
        const val EXTRA_DICT_ID = "dict_id"
        const val EXTRA_TERM = "term"
        const val EXTRA_PHONETIC = "phonetic"
        const val EXTRA_PREFILL_JSON = "prefill_json"
        const val EXTRA_SCRIPT_INDEX = "script_index"
        /** پیش‌پر کردن خط (متن) و زبان؛ برای تکمیل واژگان سریع. */
        const val EXTRA_SCRIPT_TEXT = "script_text"
        const val EXTRA_LANG_ID = "lang_id"
        /** دست‌خط آماده (JSON شکل برداری) برای واژهٔ تازه؛ مثلاً از «دست‌خط‌های سریع ذخیره‌شده». */
        const val EXTRA_HANDWRITING_DATA = "handwriting_data"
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
                if (s == null) toast(AppLang.t("در این طراحی ضربهٔ قلمی پیدا نشد.", "No pen stroke was found in this design.")) else setHandwriting(s)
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
    private val stt = SttDialog(this)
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
            else toast(AppLang.t("بدون اجازهٔ میکروفون نمی‌توان ضبط کرد؛ می‌توانید فایل صوتی انتخاب کنید.", "Recording isn't possible without microphone permission; you can choose an audio file."))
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

    // دیکشنری مشارکتی: اطلاعات، قفل واژه و نقش کاربر
    private lateinit var collabBox: LinearLayout
    private lateinit var collabInfo: TextView
    private lateinit var lockCheck: CheckBox
    private var collabActor: CollabActor? = null
    private var submitDefaultText: CharSequence = ""
    private var editing: WordEntity? = null
    private var selectedScript: AncientScript? = null

    override fun screenTitle(): String =
        if (intent.hasExtra(EXTRA_WORD_ID)) AppLang.t("ویرایش واژه", "Edit word") else AppLang.t("افزودن واژه", "Add word")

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
        posSpinner = spinner(listOf(AppLang.t("— نامشخص —", "— Unknown —")) + PartsOfSpeech.labels)

        termBox = input(AppLang.t("واژه به خط اصلی (اجباری)", "Word in the original script (required)")).apply { textSize = 22f; typeface = glyphTypeface }
        farsiBox = input(AppLang.t("ترجمهٔ فارسی (اجباری)", "Persian translation (required)"))
        englishBox = input(AppLang.t("ترجمهٔ انگلیسی", "English translation"))
        phoneticBox = input(AppLang.t("آوانگاری (مثلاً adam)", "Transcription (for example adam)"))
        scriptBox = scriptCombo(AppLang.t("دبیره (خط) — از فهرست انتخاب کنید یا خط تازه بنویسید", "Script — choose from the list or write a new one"))
        etymologyBox = input(AppLang.t("ریشه‌شناسی", "Etymology"))
        notesBox = input(AppLang.t("یادداشت", "Note"), 2)
        examplesBox = input(AppLang.t("مثال‌ها (هر مثال در یک خط)", "Examples (one example per line)"), 3)
        synonymsBox = input(AppLang.t("مترادف‌ها (با ویرگول جدا کنید)", "Synonyms (separate with commas)"))
        antonymsBox = input(AppLang.t("متضادها (با ویرگول جدا کنید)", "Antonyms (separate with commas)"))
        tagsBox = input(AppLang.t("برچسب‌ها (با ویرگول جدا کنید)", "Tags (separate with commas)"))
        keywordsBox = input(AppLang.t("کلمات کلیدی اضافهٔ جستجو (اختیاری)", "Extra search keywords (optional)"))
        audioBox = input(AppLang.t("نشانی فایل صوتی تلفظ (https، اختیاری)", "Pronunciation audio file address (https, optional)"))
        imageBox = input(AppLang.t("نشانی تصویر مرتبط (https، اختیاری)", "Related image address (https, optional)"))
        // نگارش با دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه نمایش داده می‌شود
        iranianBox = input(AppLang.t("نگارش با دبیرهٔ ایرانی (اختیاری)", "Writing in Iranian script (optional)")).apply { textSize = 22f; typeface = glyphTypeface }
        // لاتین، عربی و واج‌نویسی: با فونت پیش‌فرض گوشی
        latinBox = input(AppLang.t("نگارش به خط لاتین (اختیاری؛ خالی = خودکار)", "Writing in Latin script (optional; empty = automatic)")).apply { typeface = Typeface.DEFAULT }
        arabicBox = input(AppLang.t("نگارش به خط عربی (اختیاری؛ خالی = خودکار)", "Writing in Arabic script (optional; empty = automatic)")).apply { typeface = Typeface.DEFAULT }
        phonemicBox = input(AppLang.t("واج‌نویسی با خط لاتین (اختیاری)", "Phonemic spelling in Latin (optional)")).apply { typeface = Typeface.DEFAULT }
        showHandwritingCheck = CheckBox(this).apply {
            text = AppLang.t("نمایش دست‌خط کنار آیکون بلندگو در کادر این واژه", "Show the handwriting beside the speaker icon in this word's box")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = true
        }
        showIranianCheck = CheckBox(this).apply {
            text = AppLang.t("نمایش نگارش دبیرهٔ ایرانی همراه این واژه", "Show the Iranian-script writing with this word")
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
        field(AppLang.t("ذخیره در دیکشنری", "Save in the dictionary"), dictSpinner, 10)
        collabBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        collabInfo = label("", 11f, secondary = true)
        lockCheck = CheckBox(this).apply {
            text = AppLang.t("🔒 قفل کردن این واژه (دیگران نتوانند ویرایشش کنند)", "🔒 Lock this word (others can't edit it)")
            textSize = 12.5f
            setTextColor(textColor())
            visibility = android.view.View.GONE
        }
        collabBox.addView(collabInfo, lp(0))
        collabBox.addView(lockCheck, lp(2))
        content.addView(collabBox, lp(4))
        field(AppLang.t("زبان *", "Language *"), langSpinner)
        field(AppLang.t("واژه *", "Word *"), termBox)
        content.addView(button(AppLang.t("🎤 گفتن واژه (تبدیل صدا به متن)", "🎤 Say the word (speech to text)"), filled = false) { speakIntoFields(term = true) }, lp(4))

        val scriptRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scriptRow.addView(button(AppLang.t("انتخاب دبیره", "Choose script"), filled = false) { pickScript() }, LinearLayout.LayoutParams(0, -2, 1f))
        scriptRow.addView(
            button(AppLang.t("ساخت خط از آوانگاری", "Build the writing from the transcription"), filled = false) { convertFromPhonetic() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(scriptRow, lp(4))
        content.addView(
            label(
                AppLang.t("متن باستانی را می‌توانید از ویرایشگر اصلی یا مبدل برنامه کپی و اینجا بچسبانید. ", "You can copy ancient text from the main editor or the app's converter and paste it here. ") +
                    AppLang.t("در دبیره‌های آبجدی (پهلوی، آرامی…) ممکن است «ساخت خط» به اسکلت همخوانی نیاز داشته باشد.", "In abjad scripts (Pahlavi, Aramaic…), “Build writing” may need a consonant skeleton."),
                10.5f, secondary = true
            ),
            lp(2)
        )

        field(AppLang.t("ترجمهٔ فارسی *", "Persian translation *"), com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, farsiBox, com.example.persianfontkeyboard.translate.TranslateQuick.crossButton(this, englishBox, farsiBox, "en", "fa", "add_word")))
        field(AppLang.t("دبیره (خط) *", "Script *"), scriptBox)
        field(AppLang.t("آوانگاری", "Transcription"), phoneticBox)
        content.addView(button(AppLang.t("🎤 گفتن آوانگاری", "🎤 Say the transcription"), filled = false) { speakIntoFields(term = false) }, lp(4))
        field(AppLang.t("نگارش با دبیرهٔ ایرانی", "Writing in Iranian script"), iranianBox)
        content.addView(button(AppLang.t("کپی از آوانگاری", "Copy from transcription"), filled = false) { iranianBox.setText(phoneticBox.text) }, lp(4))
        content.addView(showIranianCheck, lp(2))
        field(AppLang.t("نگارش به خط لاتین", "Writing in Latin script"), latinBox)
        field(AppLang.t("نگارش به خط عربی", "Writing in Arabic script"), arabicBox)
        content.addView(button(AppLang.t("پر کردن خودکار نگارش‌های خالی از روی واژه", "Auto-fill the empty writings from the word"), filled = false) { fillWritingsAuto() }, lp(4))
        field(AppLang.t("واج‌نویسی (با خط لاتین)", "Phonemic spelling (in Latin)"), phonemicBox)

        // ─── دست‌خط واژه (برای واژهٔ تازه و واژه‌های ساخته‌شده) ───
        content.addView(label(AppLang.t("دست‌خط واژه", "Word handwriting"), 11.5f, secondary = true), lp(12))
        hwView = HandwritingView(this).apply {
            placeholder = AppLang.t("هنوز دست‌خطی نیست؛ «نوشتن با طراحی آزاد» را بزنید", "There is no handwriting yet; tap “Write with Free Design”")
            useOriginalColors = HandwritingSettings.originalColors(this@AddEditWordActivity)
            background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface), color(com.example.persianfontkeyboard.R.attr.appSecondaryText), 12)
            setOnClickListener { play() }
        }
        content.addView(hwView, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(3) })
        val hwRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hwRow1.addView(button(AppLang.t("✍ نوشتن با طراحی آزاد", "✍ Write with Free Design")) { openFreeDesign() }, LinearLayout.LayoutParams(0, -2, 1f))
        hwRow1.addView(button(AppLang.t("▶ پخش", "▶ Play"), filled = false) { hwView.play() }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hwRow1, lp(4))
        val hwRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hwRow2.addView(button(AppLang.t("📂 از طراحی ذخیره‌شده", "📂 From a saved design"), filled = false) { pickFromGallery() }, LinearLayout.LayoutParams(0, -2, 1f))
        hwRow2.addView(button(AppLang.t("🗑 پاک کردن", "🗑 Clear"), filled = false) { setHandwriting(null) }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hwRow2, lp(0))
        // منبع: «دست‌خط‌های سریع ذخیره‌شده» (واژه‌هایی که پیش‌تر با دست‌خط نوشته‌اید؛ هم‌واژه‌ها اول می‌آیند)
        val hwRow3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hwRow3.addView(button(AppLang.t("⚡ از دست‌خط‌های سریع ذخیره‌شده", "⚡ From saved quick handwritings"), filled = false) {
            com.example.persianfontkeyboard.handwriting.HandwritingQuick.showPicker(this, termBox.text.toString().trim()) { shape, _ ->
                setHandwriting(shape)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hwRow3, lp(0))
        content.addView(showHandwritingCheck, lp(2))
        content.addView(
            label(
                AppLang.t("دست‌خط اسکن و به‌صورت شکل برداری ذخیره می‌شود (نه عکس) و با رنگ تم برنامه نمایش داده می‌شود.", "The handwriting is scanned and saved as a vector shape (not a photo) and shown in the app theme's color."),
                10.5f, secondary = true
            ),
            lp(2)
        )
        field(AppLang.t("ترجمهٔ انگلیسی", "English translation"), com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, englishBox, com.example.persianfontkeyboard.translate.TranslateQuick.crossButton(this, farsiBox, englishBox, "fa", "en", "add_word")))
        field(AppLang.t("نوع واژه", "Word type"), posSpinner)
        field(AppLang.t("ریشه‌شناسی", "Etymology"), etymologyBox)

        // ─── هم‌ریشه‌ها (سیر تاریخی واژه در زبان‌ها و دوره‌ها) ───
        content.addView(label(AppLang.t("هم‌ریشه‌ها در زبان‌ها و دوره‌های دیگر", "Cognates in other languages and periods"), 11.5f, secondary = true), lp(10))
        cognateBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(cognateBox, lp(3))
        content.addView(button(AppLang.t("➕ افزودن شکل هم‌ریشه", "➕ Add a cognate form"), filled = false) { addCognateRow(null) }, lp(4))
        content.addView(
            label(
                AppLang.t("مثلاً برای «اسب»: پارسی باستان aspa ← پارسی میانه asp ← فارسی نو اسب. ", "For example for “horse”: Old Persian aspa → Middle Persian asp → New Persian اسب. ") +
                    AppLang.t("اگر هر شکل خودش در دیکشنری باشد، در جزئیات واژه با یک لمس باز می‌شود و با جستجوی آن شکل، این واژه هم پیدا می‌شود.", "If each form is itself in the dictionary, it opens with one tap in the word's details, and searching that form finds this word too."),
                10.5f, secondary = true
            ),
            lp(2)
        )

        // ─── منبع واژه ───
        content.addView(label(AppLang.t("منبع واژه", "Word source"), 11.5f, secondary = true), lp(12))
        sourceBookBox = input(AppLang.t("نام کتاب یا منبع", "Book or source name"))
        content.addView(sourceBookBox, lp(3))
        sourcePageBox = input(AppLang.t("شمارهٔ صفحه (اختیاری)", "Page number (optional)")).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        content.addView(sourcePageBox, lp(6))
        sourceLinkLabel = label("", 10.5f, secondary = true)
        content.addView(sourceLinkLabel, lp(4))
        content.addView(button(AppLang.t("📚 انتخاب کتاب از کتابخانه", "📚 Choose a book from the library"), filled = false) { pickSource() }, lp(4))
        sourceBookBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                // با ویرایش دستیِ نام کتاب، پیوند قبلی به کتابخانه قطع می‌شود
                if (!settingSource && sourceKey.isNotEmpty()) sourceKey = ""
                updateSourceLabel()
            }
        })
        field(AppLang.t("یادداشت", "Note"), com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, notesBox, com.example.persianfontkeyboard.translate.TranslateQuick.button(this, notesBox, "add_word")))
        field(AppLang.t("مثال‌ها", "Examples"), com.example.persianfontkeyboard.translate.TranslateQuick.withIcon(this, examplesBox, com.example.persianfontkeyboard.translate.TranslateQuick.button(this, examplesBox, "add_word")))
        field(AppLang.t("مترادف‌ها", "Synonyms"), synonymsBox)
        field(AppLang.t("متضادها", "Antonyms"), antonymsBox)
        field(AppLang.t("برچسب‌ها", "Tags"), tagsBox)
        customBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(customBox, lp(10))
        field(AppLang.t("کلمات کلیدی جستجو", "Search keywords"), keywordsBox)
        content.addView(label(AppLang.t("صدای تلفظ", "Pronunciation audio"), 11.5f, secondary = true), lp(10))
        content.addView(audioBox, lp(3))
        voiceStatus = label("", 11.5f, secondary = true)
        content.addView(voiceStatus, lp(6))
        recordBtn = button(AppLang.t("⏺ ضبط صدا", "⏺ Record audio")) { toggleRecord() }
        val voiceRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceRow1.addView(recordBtn, LinearLayout.LayoutParams(0, -2, 1f))
        voiceRow1.addView(
            button(AppLang.t("انتخاب فایل صوتی", "Choose audio file"), filled = false) { pickAudio.launch(arrayOf("audio/*")) },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(voiceRow1, lp(2))
        val voiceRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceRow2.addView(button(AppLang.t("▶ پخش", "▶ Play"), filled = false) { playVoice() }, LinearLayout.LayoutParams(0, -2, 1f))
        voiceRow2.addView(button(AppLang.t("🗑 حذف صدای دستی", "🗑 Remove manual audio"), filled = false) { deleteVoice() }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(voiceRow2, lp(0))
        content.addView(button(AppLang.t("🎤 نوشتن واژه از روی این صدا (تبدیل صدا به متن)", "🎤 Write the word from this audio (speech to text)"), filled = false) {
            val f = currentVoiceFile()
            if (f == null) toast(AppLang.t("اول صدایی ضبط یا انتخاب کنید.", "First record or choose some audio."))
            else speakIntoFields(term = true, clip = f)
        }, lp(0))
        content.addView(button(AppLang.t("🗣 ساخت صدا با موتور گفتار (از آوانگاری)", "🗣 Create audio with the speech engine (from the transcription)"), filled = false) { makeMachineVoice() }, lp(0))
        content.addView(
            label(
                AppLang.t("صدای دستی همراه واژه ذخیره می‌شود و در جستجو و جزئیات با نماد 🔊 پخش می‌شود. ", "The manual audio is saved with the word and played with the 🔊 icon in search and details. ") +
                    AppLang.t("اگر هم لینک و هم صدای دستی باشد، صدای دستی اول پخش می‌شود.", "If there's both a link and manual audio, the manual audio plays first."),
                10.5f, secondary = true
            ),
            lp(2)
        )
        field(AppLang.t("تصویر", "Image"), imageBox)

        submitCheck = CheckBox(this).apply {
            text = AppLang.t("ارسال برای نمایش عمومی (پس از بررسی ادمین)", "Send for public display (after admin review)")
            textSize = 12.5f
            setTextColor(textColor())
        }
        content.addView(submitCheck, lp(14))
        submitDefaultText = submitCheck.text
        targetBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        targetModeSpinner = spinner(
            listOf(AppLang.t("استخر مشترک (واژگان عمومی برنامه)", "Shared pool (the app's public words)"), AppLang.t("یک دیکشنری عمومی مشخص", "A specific public dictionary"), AppLang.t("هر دو: استخر مشترک + دیکشنری مشخص", "Both: shared pool + specific dictionary"))
        )
        pubDictSpinner = spinner(listOf(AppLang.t("— دیکشنری عمومی —", "— Public dictionary —")))
        pubDictSpinner.visibility = android.view.View.GONE
        targetBox.addView(label(AppLang.t("ارسال به", "Send to"), 11.5f, secondary = true), lp(4))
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
            label(AppLang.t("ارسال نیاز به ورود به حساب دارد. واژهٔ شما همیشه در دیکشنری محلی خودتان هم ذخیره می‌شود.", "Sending needs you to sign in. Your word is always saved in your own local dictionary too."), 10.5f, secondary = true),
            lp(0)
        )
        content.addView(button(AppLang.t("ذخیره", "Save")) { save() }, lp(14))

        lifecycleScope.launch { loadData() }
    }

    private suspend fun loadData() {
        dicts = repo.writableDictionaries()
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
            synonymsBox.setText(w.synonyms.joinToString(AppLang.t("، ", ", ")))
            antonymsBox.setText(w.antonyms.joinToString(AppLang.t("، ", ", ")))
            tagsBox.setText(w.tags.joinToString(AppLang.t("، ", ", ")))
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
            // از «+» کارت واژه: صفحه روی بخش دست‌خط می‌رود
            if (intent.getBooleanExtra(EXTRA_FOCUS_HANDWRITING, false)) {
                hwView.postDelayed({
                    hwView.requestRectangleOnScreen(android.graphics.Rect(0, 0, hwView.width, hwView.height), true)
                }, 300L)
            }
            fillSourceAndCognates(w)
            val auto = TextNormalizer.autoTerms(w).toSet()
            keywordsBox.setText(w.searchTerms.filter { it !in auto }.joinToString(AppLang.t("، ", ", ")))
            selectedScript = AncientScript.values().firstOrNull { it.title == w.script }
            pendingCustom = w.customValues()
            submitCheck.isEnabled = false
            submitCheck.text = AppLang.t("ارسال عمومی فقط هنگام افزودن واژهٔ جدید ممکن است", "Public sending is only possible when adding a new word")
        } else {
            val wantedDict = intent.getStringExtra(EXTRA_DICT_ID).orEmpty()
            val di = dicts.indexOfFirst { it.id == wantedDict }
            if (di >= 0) dictSpinner.setSelection(di)
            val lastLang = prefs.getString("last_language", "old_persian")
            langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == lastLang }.coerceAtLeast(0))
            intent.getStringExtra(EXTRA_TERM)?.let { termBox.setText(it) }
            intent.getStringExtra(EXTRA_HANDWRITING_DATA)?.let { d -> HandwritingCodec.decode(d)?.let { setHandwriting(it) } }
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
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                rebuildCustom()
                refreshCollabUi()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) = Unit
        }
        rebuildCustom()
        refreshCollabUi()
        updateVoiceStatus()
        loadScriptChoices()
    }

    /**
     * ورودی صوتی: واژه را می‌گویید (یا از صدای ضبط‌شده خوانده می‌شود) و متن آن در کادر واژه یا آوانگاری می‌نشیند.
     * زبان از زبان انتخاب‌شدهٔ فرم و خط از دبیرهٔ انتخاب‌شده می‌آید.
     */
    private fun speakIntoFields(term: Boolean, clip: File? = null) {
        val langId = LanguageCatalog.all.getOrNull(langSpinner.selectedItemPosition)?.id
        val key = if (term) (selectedScript?.name ?: SttScripts.AUTO) else SttScripts.LATIN
        stt.show(languageId = langId, scriptKey = key, preClip = clip) { pick ->
            if (term) {
                termBox.setText(pick.text)
                val ph = pick.word?.phonetic.orEmpty().ifBlank { if (com.example.persianfontkeyboard.handwriting.WordForms.hasLatin(pick.text)) pick.text else "" }
                if (phoneticBox.text.isNullOrBlank() && ph.isNotBlank()) phoneticBox.setText(ph)
            } else {
                phoneticBox.setText(if (pick.ownScript) pick.searchText else pick.text)
            }
        }
    }

    // ------------------------------------------------------------------ صدای دستی

    private fun currentVoiceFile(): File? =
        newVoiceFile ?: if (removeVoice) null else AudioStore.file(this, editing?.audioPath.orEmpty())

    private fun secs(ms: Long) = String.format(java.util.Locale.US, "%.1f", ms / 1000.0)

    private fun updateVoiceStatus() {
        voiceStatus.text = when {
            recorder.isRecording -> AppLang.t("در حال ضبط… ${secs(recorder.elapsedMs())} از ${VoiceRecorder.MAX_MS / 1000} ثانیه", "Recording… ${secs(recorder.elapsedMs())} of ${VoiceRecorder.MAX_MS / 1000} seconds")
            newVoiceFile != null -> AppLang.t("صدای جدید (با «ذخیره» نگه داشته می‌شود): ${secs(AudioStore.durationMs(newVoiceFile!!))} ثانیه", "New audio (kept with “Save”): ${secs(AudioStore.durationMs(newVoiceFile!!))} seconds")
            currentVoiceFile() != null -> AppLang.t("صدای ذخیره‌شده: ${secs(AudioStore.durationMs(currentVoiceFile()!!))} ثانیه", "Saved audio: ${secs(AudioStore.durationMs(currentVoiceFile()!!))} seconds")
            else -> AppLang.t("صدای دستی ندارد؛ می‌توانید ضبط کنید، فایل انتخاب کنید، با موتور گفتار بسازید یا لینک بنویسید.", "There is no manual audio; you can record, choose a file, create it with the speech engine or write a link.")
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
            recordBtn.text = AppLang.t("⏹ توقف ضبط", "⏹ Stop recording")
            ticker.post(tick)
            updateVoiceStatus()
        } catch (e: Exception) {
            toast(AppLang.t("ضبط شروع نشد؛ شاید برنامهٔ دیگری از میکروفون استفاده می‌کند.", "Recording didn't start; maybe another app is using the microphone."))
        }
    }

    private fun stopRecording() {
        ticker.removeCallbacks(tick)
        val f = recorder.stop()
        recordBtn.text = AppLang.t("⏺ ضبط صدا", "⏺ Record audio")
        if (f == null) {
            toast(AppLang.t("ضبط خیلی کوتاه بود یا ناموفق شد.", "The recording was too short or failed."))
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
                .onFailure { toast(it.message ?: AppLang.t("فایل صوتی خوانده نشد.", "The audio file couldn't be read.")) }
        }
    }

    private fun playVoice() {
        val f = currentVoiceFile()
        val url = audioBox.text.toString().trim()
        when {
            f != null -> audio.playFile(f, { toast(it) })
            url.startsWith("https://") -> audio.playUrl(url, { toast(it) })
            else -> toast(AppLang.t("صدایی برای پخش نیست.", "There is no audio to play."))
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
        toast(AppLang.t("در حال ساخت صدا…", "Creating the audio…"))
        audio.synthesizeToFile(plan, tmp, applyEffect = true) { ok, err ->
            if (ok && tmp.exists() && tmp.length() > 0 && tmp.length() <= AudioStore.MAX_LOCAL_BYTES) {
                setNewVoice(tmp)
            } else {
                tmp.delete()
                toast(err ?: AppLang.t("صدا ساخته نشد.", "The audio couldn't be created."))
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
                AppLang.t("🔗 به کتاب کتابخانه وصل است؛ در جزئیات واژه با یک لمس همان صفحه باز می‌شود.", "🔗 It's linked to a library book; in the word's details, one tap opens that page.")
            !sourceBookBox.text.isNullOrBlank() ->
                AppLang.t("فقط متن است. با «انتخاب کتاب از کتابخانه» می‌توانید آن را به کتاب وصل کنید.", "Text only. With “Choose a book from the library” you can link it to a book.")
            else -> ""
        }
    }

    private fun pickSource() {
        lifecycleScope.launch {
            val list = runSafely { LibraryBridge.choices(this@AddEditWordActivity) }.getOrDefault(emptyList())
            if (list.isEmpty()) {
                toast(AppLang.t("کتابخانه خالی است؛ ابتدا از «کتابخانه» کتاب اضافه یا از مخزن گیت‌هاب دانلود کنید.", "The library is empty; first add a book from the “Library” or download one from the GitHub repository."))
                return@launch
            }
            val labels = list.map { (if (it.downloaded) "📗 " else "☁ ") + it.title }.toTypedArray()
            AlertDialog.Builder(this@AddEditWordActivity)
                .setTitle(AppLang.t("کتاب منبع", "Source book"))
                .setItems(labels) { _, i ->
                    settingSource = true
                    sourceBookBox.setText(list[i].title)
                    sourceKey = list[i].key
                    settingSource = false
                    updateSourceLabel()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    private fun addCognateRow(c: Cognate?) {
        val lang = input(AppLang.t("زبان / دوره (مثلاً پارسی میانه)", "Language / period (for example Middle Persian)"))
        val form = input(AppLang.t("شکل واژه (مثلاً asp)", "Word form (for example asp)"))
        val note = input(AppLang.t("توضیح (اختیاری)", "Description (optional)"))
        lang.setText(c?.language.orEmpty())
        form.setText(c?.form.orEmpty())
        note.setText(c?.note.orEmpty())
        val row = card()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(lang, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button(AppLang.t("زبان‌ها", "Languages"), filled = false) { pickCognateLanguage(lang) }, LinearLayout.LayoutParams(-2, -2))
        row.addView(top, lp(0))
        row.addView(form, lp(4))
        row.addView(note, lp(4))
        row.addView(button(AppLang.t("🗑 حذف این مورد", "🗑 Remove this item"), filled = false) {
            cognateBox.removeView(row)
            cognateRows.removeAll { it.view === row }
        }, lp(4))
        cognateBox.addView(row, lp(6))
        cognateRows.add(CognateRow(row, lang, form, note))
    }

    private fun pickCognateLanguage(target: EditText) {
        val all = LanguageCatalog.all
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان", "Language"))
            .setItems(all.map { it.fa }.toTypedArray()) { _, i -> target.setText(all[i].fa) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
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
        synonymsBox.setText(w.synonyms.joinToString(AppLang.t("، ", ", ")))
        antonymsBox.setText(w.antonyms.joinToString(AppLang.t("، ", ", ")))
        tagsBox.setText(w.tags.joinToString(AppLang.t("، ", ", ")))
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
        customBox.addView(label(AppLang.t("فیلدهای سفارشی این دیکشنری", "This dictionary's custom fields"), 12.5f, bold = true))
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
                        if (it.isEmpty()) listOf(AppLang.t("هنوز دیکشنری عمومی‌ای منتشر نشده", "No public dictionary has been published yet")) else it.map { d -> d.name },
                        textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface)
                    )
                }
                .onFailure { toast(AppLang.t("فهرست دیکشنری‌های عمومی دریافت نشد: ${friendlyError(it)}", "The list of public dictionaries couldn't be received: ${friendlyError(it)}")) }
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
        val names = (scripts.map { it.title } + AppLang.t("سایر (خودم می‌نویسم)", "Other (I'll write it)")).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("انتخاب دبیره", "Choose script"))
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
            s == null -> toast(AppLang.t("اول «انتخاب دبیره» را بزنید و یکی از دبیره‌های برنامه را برگزینید.", "First tap “Choose script” and pick one of the app's scripts."))
            ph.isEmpty() -> toast(AppLang.t("اول آوانگاری (لاتین) را بنویسید.", "First write the transcription (Latin)."))
            else -> {
                val out = try { ScriptConverter.convert(ph, s) } catch (e: Exception) { "" }
                if (out.isBlank()) toast(AppLang.t("تبدیل ممکن نشد.", "The conversion wasn't possible.")) else termBox.setText(out)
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

    private fun pickFromGallery() {
        if (!HandwritingSettings.allowFreeDesign(this)) {
            toast(AppLang.t("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.", "Taking handwriting from Free Design is off in settings."))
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
        if (term.isEmpty()) { toast(AppLang.t("اول واژه را بنویسید.", "First write the word.")); return }
        val langId = LanguageCatalog.all.getOrNull(langSpinner.selectedItemPosition)?.id.orEmpty()
        lifecycleScope.launch {
            val info = runSafely { WordForms.resolve(this@AddEditWordActivity, term, scriptBox.text.toString().trim(), langId) }
                .getOrElse { toast(AppLang.t("تبدیل ممکن نشد.", "The conversion wasn't possible.")); return@launch }
            if (latinBox.text.isBlank()) latinBox.setText(info.latin)
            if (arabicBox.text.isBlank()) arabicBox.setText(info.arabic)
            if (iranianBox.text.isBlank()) iranianBox.setText(info.irani)
            toast(AppLang.t("نگارش‌های خالی پر شد؛ اگر اشتباه بود خودتان تصحیح کنید.", "The empty writings were filled; correct them yourself if they're wrong."))
        }
    }

    /** با انتخاب دیکشنری مشارکتی: توضیح، کلید قفل (فقط سازنده/ادمین اصلی) و بررسی دسترسی ویرایش. */
    private fun refreshCollabUi() {
        val d = dicts.getOrNull(dictSpinner.selectedItemPosition)
        if (d == null || !d.isCollab()) {
            collabBox.visibility = android.view.View.GONE
            lockCheck.visibility = android.view.View.GONE
            collabActor = null
            if (editing == null) {
                submitCheck.isEnabled = true
                submitCheck.text = submitDefaultText
            }
            return
        }
        collabBox.visibility = android.view.View.VISIBLE
        lockCheck.visibility = android.view.View.GONE
        // واژه در دیکشنری مشارکتی همان‌جا برای همه نمایان است؛ ارسال عمومی جدا لازم نیست
        if (editing == null) {
            submitCheck.isChecked = false
            submitCheck.isEnabled = false
            submitCheck.text = AppLang.t("ارسال عمومی جدا لازم نیست؛ واژهٔ دیکشنری مشارکتی همان‌جا برای همه دیده می‌شود", "A separate public sending isn't needed; a collaborative dictionary's word is already visible to everyone there")
        }
        collabInfo.text = AppLang.t(
            "دیکشنری مشارکتی: واژه روی سرور ذخیره می‌شود و برای ذخیره‌کردن به اینترنت و ورود به حساب نیاز دارید.",
            "Collaborative dictionary: the word is saved on the server and saving needs the internet and signing in."
        )
        lifecycleScope.launch {
            val actor = runSafely { CollabRemote.actor(d.ownerId) }.getOrNull() ?: return@launch
            // ممکن است کاربر در این فاصله دیکشنری دیگری را انتخاب کرده باشد
            if (dicts.getOrNull(dictSpinner.selectedItemPosition)?.id != d.id) return@launch
            collabActor = actor
            val w = editing?.takeIf { it.dictionaryId == d.id }
            val canLockAny = actor.isOwner || actor.isSuper
            if (w != null && !CollabPermissions.canEditWord(d.collabOpen, w.collabLocked, w.collabLockRole, actor)) {
                collabInfo.text = if (w.collabLocked)
                    AppLang.t("⚠ این واژه قفل است؛ فقط سازنده یا ادمین اصلی می‌تواند آن را ویرایش کند.", "⚠ This word is locked; only the owner or the main admin can edit it.")
                else AppLang.t("⚠ سازندهٔ دیکشنری ویرایش دیگران را بسته است.", "⚠ The dictionary's owner has closed editing for others.")
                return@launch
            }
            if (w == null && !CollabPermissions.canAddWord(d.collabOpen, actor)) {
                collabInfo.text = AppLang.t("⚠ سازندهٔ دیکشنری افزودن واژه به دیگران را بسته است.", "⚠ The dictionary's owner has closed adding words for others.")
                return@launch
            }
            if (canLockAny) {
                lockCheck.visibility = android.view.View.VISIBLE
                lockCheck.isChecked = w?.collabLocked ?: false
                // قفلِ ادمین اصلی را سازنده نمی‌تواند بردارد
                lockCheck.isEnabled = when {
                    w == null -> true
                    w.collabLocked -> CollabPermissions.canUnlock(w.collabLockRole, actor)
                    else -> CollabPermissions.canLock(false, "", actor)
                }
            }
            if (w != null) {
                val by = listOf(
                    if (w.collabAuthorName.isNotBlank()) AppLang.t("افزوده‌شده توسط ${w.collabAuthorName}", "Added by ${w.collabAuthorName}") else "",
                    if (w.collabEditorName.isNotBlank()) AppLang.t("آخرین ویرایش: ${w.collabEditorName}", "Last edit: ${w.collabEditorName}") else ""
                ).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (by.isNotBlank()) collabInfo.text = collabInfo.text.toString() + "\n" + by
            }
        }
    }

    private fun csv(box: EditText): List<String> =
        box.text.toString().split(',', '،', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun save() {
        val term = termBox.text.toString().trim()
        val farsi = farsiBox.text.toString().trim()
        val script = scriptBox.text.toString().trim()
        if (term.isEmpty()) { termBox.error = AppLang.t("واژه را بنویسید", "Write the word"); return }
        if (farsi.isEmpty()) { farsiBox.error = AppLang.t("ترجمهٔ فارسی را بنویسید", "Write the Persian translation"); return }
        if (script.isEmpty()) { scriptBox.error = AppLang.t("دبیره را مشخص کنید", "Specify the script"); return }
        val dict = dicts.getOrNull(dictSpinner.selectedItemPosition)
        if (dict == null) { toast(AppLang.t("دیکشنری انتخاب نشده است.", "No dictionary is selected.")); return }
        val audio = audioBox.text.toString().trim()
        val image = imageBox.text.toString().trim()
        if (audio.isNotEmpty() && !audio.startsWith("https://")) { audioBox.error = AppLang.t("نشانی باید با https:// شروع شود", "The address must start with https://"); return }
        if (image.isNotEmpty() && !image.startsWith("https://")) { imageBox.error = AppLang.t("نشانی باید با https:// شروع شود", "The address must start with https://"); return }
        if (submitCheck.isChecked && submitCheck.isEnabled && targetModeSpinner.selectedItemPosition != 0 &&
            pubDicts.isEmpty()
        ) {
            toast(AppLang.t("دیکشنری عمومی‌ای برای انتخاب نیست؛ فقط «استخر مشترک» را برگزینید.", "There is no public dictionary to choose; choose only the “Shared pool”."))
            return
        }
        if (submitCheck.isChecked && submitCheck.isEnabled && !AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای ارسال عمومی باید وارد حساب شوید.", "You must sign in for public sending."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }

        val lang = LanguageCatalog.all[langSpinner.selectedItemPosition]
        val old = editing
        if (old != null && old.dictionaryId != dict.id) {
            val oldDict = dicts.firstOrNull { it.id == old.dictionaryId }
            if (dict.isCollab() || oldDict?.isCollab() == true) {
                toast(AppLang.t("واژهٔ دیکشنری مشارکتی را نمی‌توان به دیکشنری دیگر منتقل کرد؛ از «ذخیره در دیکشنری من» (کپی) استفاده کنید.", "A collaborative dictionary's word can't be moved to another dictionary; use “Save in my dictionary” (copy)."))
                return
            }
        }
        if (dict.isCollab() && !AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای نوشتن در دیکشنری مشارکتی باید وارد حساب شوید.", "You must sign in to write in a collaborative dictionary."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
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
                    .setMessage(AppLang.t("این واژه از قبل در این دیکشنری هست. باز هم ذخیره شود؟", "This word already exists in this dictionary. Save anyway?"))
                    .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ -> lifecycleScope.launch { commit(word, lang.id) } }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            } else {
                commit(word, lang.id)
            }
        }
    }

    /** پرسش «ذخیره بدون صدای آنلاین؟»؛ true یعنی ادامه بده. */
    private suspend fun askSaveWithoutOnlineAudio(reason: String): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val dlg = AlertDialog.Builder(this)
                .setTitle(AppLang.t("صدا در دیکشنری مشارکتی ارسال نشد", "The audio wasn't sent to the collaborative dictionary"))
                .setMessage(
                    reason + "\n\n" + AppLang.t(
                        "واژه بدون صدای آنلاین ذخیره شود؟ صدای ضبط‌شده فقط روی همین گوشی می‌ماند و دیگران آن را نمی‌شنوند.",
                        "Save the word without the online audio? The recorded audio stays only on this phone and others won't hear it."
                    )
                )
                .setPositiveButton(AppLang.t("ذخیره بدون صدای آنلاین", "Save without online audio")) { _, _ -> if (cont.isActive) cont.resumeWith(Result.success(true)) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> if (cont.isActive) cont.resumeWith(Result.success(false)) }
                .setOnCancelListener { if (cont.isActive) cont.resumeWith(Result.success(false)) }
                .showStyled()
            cont.invokeOnCancellation { try { dlg.dismiss() } catch (_: Exception) { } }
        }

    private suspend fun commit(input: WordEntity, langId: String) {
        var word = input
        // دیکشنری مشارکتی: اول روی سرور (با بررسی دسترسی و قفل) ذخیره می‌شود؛ اگر نشد، چیزی محلی نوشته نمی‌شود و فرم باز می‌ماند.
        val collabDict = dicts.firstOrNull { it.id == input.dictionaryId }?.takeIf { it.isCollab() }
        if (collabDict != null) {
            val lockVisible = lockCheck.visibility == android.view.View.VISIBLE
            val wantLock = lockVisible && lockCheck.isChecked
            val isNew = editing == null
            // صدا: ضبط/انتخاب تازه (کوتاه، زیر ~۱۸۰ کیلوبایت) داخل خود Firestore ذخیره می‌شود تا همه بشنوند.
            // اگر صدا نشد، می‌پرسیم واژه بدون صدای آنلاین ذخیره شود یا نه (صدا فقط روی همین گوشی می‌ماند).
            var payload: CollabRemote.AudioPayload? = null
            var removeRemoteAudio = false
            var audioLocalOnly = false
            val pendingVoice = newVoiceFile
            if (pendingVoice != null && pendingVoice.exists()) {
                val p = runSafely { CollabRemote.audioPayload(pendingVoice) }
                payload = p.getOrNull()
                if (payload == null) {
                    val why = CollabRemote.errorText(p.exceptionOrNull() ?: IllegalStateException())
                    if (!askSaveWithoutOnlineAudio(why)) return
                    audioLocalOnly = true
                }
            } else if (removeVoice && editing?.collabAudioRev.orEmpty().isNotBlank()) {
                removeRemoteAudio = true
            }
            var saved = runSafely {
                CollabRemote.saveWord(collabDict.remoteId, collabDict.id, input, lockOnCreate = wantLock && isNew, audio = payload, removeAudio = removeRemoteAudio)
            }
            if (saved.isFailure && payload != null) {
                // شاید به‌خاطر صدا بوده؛ فرصت ذخیره بدون صدای آنلاین
                val why = CollabRemote.errorText(saved.exceptionOrNull() ?: IllegalStateException())
                if (!askSaveWithoutOnlineAudio(why)) return
                audioLocalOnly = true
                saved = runSafely {
                    CollabRemote.saveWord(collabDict.remoteId, collabDict.id, input, lockOnCreate = wantLock && isNew)
                }
            }
            val remote = saved.getOrNull()
            if (remote == null) {
                toast(AppLang.t(
                    "در دیکشنری مشارکتی ذخیره نشد: ${CollabRemote.errorText(saved.exceptionOrNull() ?: IllegalStateException())}",
                    "Not saved in the collaborative dictionary: ${CollabRemote.errorText(saved.exceptionOrNull() ?: IllegalStateException())}"
                ))
                return
            }
            // صدای ذخیره‌نشدهٔ آنلاین فقط محلی است؛ شناسهٔ نسخه خالی می‌شود تا همگام‌سازی بعدی آن را با صدای آنلاین اشتباه نگیرد
            word = remote.copy(audioPath = input.audioPath, collabAudioRev = if (audioLocalOnly) "" else remote.collabAudioRev)
            // ویرایش واژهٔ موجود: اگر سازنده/ادمین اصلی وضعیت قفل را عوض کرده باشد
            if (!isNew && lockVisible && lockCheck.isEnabled && remote.collabLocked != wantLock) {
                val l = runSafely { CollabRemote.setLock(collabDict.remoteId, collabDict.id, remote.id, wantLock) }
                val locked = l.getOrNull()
                if (locked != null) word = locked.copy(audioPath = input.audioPath, collabAudioRev = if (audioLocalOnly) "" else locked.collabAudioRev)
                else toast(AppLang.t("واژه ذخیره شد، اما قفل تغییر نکرد: ${CollabRemote.errorText(l.exceptionOrNull() ?: IllegalStateException())}", "The word was saved, but the lock wasn't changed: ${CollabRemote.errorText(l.exceptionOrNull() ?: IllegalStateException())}"))
            }
        }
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

        if (collabDict != null) {
            toast(AppLang.t("در دیکشنری مشارکتی ذخیره شد", "Saved in the collaborative dictionary"))
        } else if (submitCheck.isChecked && submitCheck.isEnabled) {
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
                toast(if (status == "approved") AppLang.t("واژه منتشر شد", "The word was published") else AppLang.t("واژه برای بررسی ارسال شد", "The word was sent for review"))
            } else {
                val uid = AuthRepository.currentUser()?.uid
                if (uid != null && DictionaryRemote.isOffline(err)) {
                    SyncQueue.add(this, word, uid, remaining)
                    SyncQueue.schedule(this)
                    toast(AppLang.t("اینترنت نبود؛ واژه در دیکشنری شما ذخیره شد و در صف ارسال ماند. با وصل‌شدن اینترنت خودکار ارسال می‌شود.", "There was no internet; the word was saved in your dictionary and stays in the sending queue. It's sent automatically when the internet returns."))
                } else {
                    toast(AppLang.t("در دیکشنری شما ذخیره شد، اما ارسال عمومی نشد: ${friendlyError(err)}", "Saved in your dictionary, but public sending failed: ${friendlyError(err)}"))
                }
            }
        } else {
            toast(AppLang.t("ذخیره شد", "Saved"))
        }
        val next = intent.getStringArrayListExtra(EXTRA_NEXT_IDS)
        if (!next.isNullOrEmpty()) {
            startActivity(
                android.content.Intent(this, AddEditWordActivity::class.java)
                    .putExtra(EXTRA_WORD_ID, next.first())
                    .putExtra(EXTRA_FOCUS_HANDWRITING, true)
                    .putStringArrayListExtra(EXTRA_NEXT_IDS, ArrayList(next.drop(1)))
            )
        }
        finish()
    }
}
