package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.inputmethod.InputMethodManager
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.widget.RadioGroup
import com.example.persianfontkeyboard.dictionary.AddEditWordActivity
import com.example.persianfontkeyboard.dictionary.DictionaryConnector
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.dictionary.ExportFormat
import com.example.persianfontkeyboard.dictionary.KeyboardSuggest
import com.example.persianfontkeyboard.wordgame.learn.LearnConverterExport
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * تبدیل متن فارسی به دبیره‌های باستانی، با امکان کپی، درج در ویرایشگر اصلی،
 * ساخت «کارت اسم» (یا استیکر شفاف) و رفتن به جدول الفبای همان دبیره.
 */
class ScriptConverterActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_TEXT = "initial_text"
        const val EXTRA_RESULT_TEXT = "result_text"
        // متن فعلی ویرایشگر اصلی؛ با آیتم منوی «درج متن در تبدیل متن به دبیره‌های باستانی» فرستاده می‌شود
        const val EXTRA_EDITOR_TEXT = "editor_text"
        const val EXTRA_AUTO_INSERT = "auto_insert_editor_text"
        private const val FALLBACK_FONT = "irani_dAbirI.ttf"
        private const val PREFS = "converter_prefs"
        private const val KEY_FILTER_SOURCE = "filter_source_text"
        private const val KEY_LAST_SCRIPT = "last_script_index"
        private const val KEY_SIMPLIFY_DIPHTHONGS = "irani_simplify_diphthongs"
        private const val KEY_BOOK_BUILT_LETTERS = "book_pahlavi_built_letters"
        private const val KEY_BOOK_RULES = "book_pahlavi_apply_rules"
        private const val KEY_BOOK_ALT = "book_pahlavi_alt_letters"
        // «مخفی‌کردن گزینه‌های دبیره» (دبیرهٔ ایرانی / پهلوی کتابی)؛ هر کدام جدا ذخیره می‌شود
        private const val KEY_OPTS_HIDDEN_IRANI = "irani_options_hidden"
        private const val KEY_OPTS_HIDDEN_BOOK = "book_pahlavi_options_hidden"
        private const val KEY_TEXT_SIZE = "converter_text_size_sp"
        private const val KEY_INPUT_APP_FONT = "input_use_app_font"
        private const val KEY_LIVE_ON = "live_translate_on"
        private const val KEY_LIVE_LANG = "live_translate_lang"
    }

    private val scripts = AncientScript.values()

    // ورودی صوتی؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = com.example.persianfontkeyboard.dictionary.SttDialog(this)

    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var note: TextView
    private lateinit var spinner: Spinner
    private lateinit var typeface: Typeface
    private lateinit var appKeyboard: CustomKeyboardView
    private var suggestAttached = false
    private lateinit var appKeyboardContainer: View
    private lateinit var appKeyboardButton: Button
    private lateinit var appKeyboardInfo: TextView
    private lateinit var appKeyboardScroll: android.widget.ScrollView
    private var appKeyboardVisible = false

    private var lastResult: String = ""

    // گزینهٔ «ساده‌سازی مصوت‌های مرکب» (فقط وقتی دبیرهٔ مقصد ایرانی است دیده می‌شود؛ پیش‌فرض: روشن)
    private var simplifyDiphthongs = true
    private lateinit var simplifyBox: CheckBox

    // گزینهٔ «استفاده از حروف ساخته‌شده» (فقط وقتی دبیرهٔ مقصد پهلوی کتابی است دیده می‌شود؛ پیش‌فرض: خاموش)
    private var bookBuiltLetters = false
    private lateinit var bookBuiltBox: CheckBox
    private lateinit var bookBuiltHint: TextView

    // گزینهٔ «اعمال قوانین خط پهلوی کتابی» (فقط وقتی دبیرهٔ مقصد پهلوی کتابی است؛ پیش‌فرض: خاموش)
    private var bookRules = false
    private lateinit var bookRulesBox: CheckBox
    private lateinit var bookRulesHint: TextView

    // گزینهٔ «استفاده از حروف جایگزین» (فقط وقتی دبیرهٔ مقصد پهلوی کتابی است؛ پیش‌فرض: خاموش)
    private var bookAlt = false
    private lateinit var bookAltBox: CheckBox
    private lateinit var bookAltHint: TextView

    // «مخفی/آشکارکردن گزینه‌های دبیره»: برای دبیرهٔ ایرانی و پهلوی کتابی (هر کدام جدا به خاطر سپرده می‌شود)
    private lateinit var optionsToggle: TextView
    private var iraniOptionsHidden = false
    private var bookOptionsHidden = false

    // اتصال به فرهنگ واژگان: 0 = فقط قواعد، 1..3 = حالت‌های واژه‌نامه
    private var dictMode = 0
    private var dictJob: Job? = null

    // متن دبیره‌ی باستانی که مستقیم از ویرایشگر اصلی درج شده (بدون تبدیل)؛ تا وقتی null نباشد در «نتیجه» دیده می‌شود
    private var directResult: String? = null
    private var directScriptIndex: Int = -1
    private var internalChange = false

    // «فیلتر متن اولیه»: اگر روشن باشد در خروجی کارت فقط متن دبیره‌ی مقصد دیده می‌شود
    private lateinit var filterButton: Button
    private var filterSource = false
    private var filterDefaultTint: ColorStateList? = null
    private var filterDefaultTextColors: ColorStateList? = null

    // نشانه‌هایی که فونت انتخاب‌شده واقعاً دارد (بعد از خواندن فونت پر می‌شود)
    @Volatile private var selectedCoverage: Set<Int>? = null

    // سایز فونت کل صفحه (کادر متن فارسی/لاتین و نمایش دبیرهٔ مقصد)
    private var converterTextSizeSp = TextSizeManager.DEFAULT_SP
    private lateinit var sizeValueLabel: TextView

    // «نمایش با فونت پیش‌فرض اپلیکیشن» برای کادر متن فارسی/لاتین
    private var inputUseAppFont = false

    // «نمایش با دبیره ایرانی (سینک)»
    private var syncSettings = IraniSyncSettings()
    private lateinit var syncPanel: IraniSyncPanel
    private lateinit var syncController: IraniSyncController
    private val baseFace: Typeface? by lazy { AncientGlyphs.baseTypeface(this) }
    // وضعیت فعلیِ کادر نمایش؛ برای اینکه فقط هنگام تغییر حالت، فونت و اتصال به منو عوض شود
    private var outputInSync = false
    private var outputMenuUnbound = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_script_converter)
        MainMenuApply.attach(this, MenuTarget.SCRIPT_CONVERTER)

        typeface = loadTypeface()
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        converterTextSizeSp = prefs.getFloat(KEY_TEXT_SIZE, TextSizeManager.get(this))
            .coerceAtLeast(TextSizeManager.MIN_SP)

        input = findViewById(R.id.converterInput)
        output = findViewById(R.id.converterOutput)
        syncSettings = IraniSyncStore.load(this)
        syncController = IraniSyncController(this, output)
        note = findViewById(R.id.converterNote)
        spinner = findViewById(R.id.converterScript)
        appKeyboard = findViewById(R.id.converterAppKeyboard)
        appKeyboardContainer = findViewById(R.id.converterKeyboardContainer)
        appKeyboardButton = findViewById(R.id.btnConverterAppKeyboard)
        appKeyboardInfo = findViewById(R.id.converterKeyboardInfo)
        ScriptPickerBar.attach(appKeyboardInfo, appKeyboard)
        appKeyboardScroll = findViewById(R.id.converterKeyboardScroll)

        // ارتفاع صفحه‌محور: کیبورد فضای متناسبی می‌گیرد و همهٔ ردیف‌های Unicode اسکرول‌پذیر می‌مانند.
        appKeyboardScroll.layoutParams = appKeyboardScroll.layoutParams.apply {
            height = (resources.displayMetrics.heightPixels * 0.40f).toInt().coerceAtLeast(260)
        }

        output.typeface = typeface
        // کادر «متن فارسی / لاتین» به‌طور پیش‌فرض با فونت معمول سیستم است تا خواناتر بماند؛
        // با گزینهٔ «نمایش با فونت پیش‌فرض اپلیکیشن» زیر کادر، با فونت اپلیکیشن نشان داده می‌شود.
        applyAppTextStyle()
        // ظاهر «تنظیمات منو اصلی» روی کادر ورودی و کادر نمایش دبیره (فونت دبیره حفظ می‌شود)
        inputUseAppFont = prefs.getBoolean(KEY_INPUT_APP_FONT, false)
        applyInputFont()
        val inputFontBox = findViewById<CheckBox>(R.id.converterInputAppFont)
        inputFontBox.isChecked = inputUseAppFont
        inputFontBox.setOnCheckedChangeListener { _, checked ->
            inputUseAppFont = checked
            prefs.edit().putBoolean(KEY_INPUT_APP_FONT, checked).apply()
            applyInputFont()
        }

        // سایز فونت (زیر دکمهٔ «استفاده از کیبورد اپلیکیشن»): هم کادر ورودی و هم نمایش دبیره
        sizeValueLabel = findViewById(R.id.converterFontSizeValue)
        val sizeBar = findViewById<SeekBar>(R.id.converterFontSizeSeekBar)
        sizeBar.progress = converterTextSizeSp.toInt().coerceIn(0, sizeBar.max)
        sizeValueLabel.text = converterTextSizeSp.toInt().toString()
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                converterTextSizeSp = progress.coerceAtLeast(TextSizeManager.MIN_SP.toInt()).toFloat()
                sizeValueLabel.text = converterTextSizeSp.toInt().toString()
                prefs.edit().putFloat(KEY_TEXT_SIZE, converterTextSizeSp).apply()
                applyConverterSize()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        MainMenuApply.bindBox(output, MenuTarget.SCRIPT_CONVERTER, keepFont = true)
        MainMenuApply.bindKeyboard(appKeyboard, MenuTarget.SCRIPT_CONVERTER)
        (output.parent as? android.view.ViewGroup)?.let {
            MainMenuApply.addApplyButton(it, MenuTarget.SCRIPT_CONVERTER, it.indexOfChild(output) + 1)
        }
        appKeyboard.setFontTypeface(typeface)
        appKeyboardContainer.visibility = View.GONE
        appKeyboardButton.setOnClickListener { toggleAppKeyboard() }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            scripts.map { it.displayTitle }   // نام دبیره به زبان برنامه
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter

        // آخرین دبیره‌ی انتخاب‌شده و حالت فیلتر به خاطر سپرده می‌شوند
        spinner.setSelection(prefs.getInt(KEY_LAST_SCRIPT, 0).coerceIn(0, scripts.size - 1))

        // گزینهٔ «ساده‌سازی مصوت‌های مرکب» درست زیر انتخاب دبیرهٔ مقصد
        simplifyDiphthongs = prefs.getBoolean(KEY_SIMPLIFY_DIPHTHONGS, true)
        simplifyBox = CheckBox(this).apply {
            text = AppLang.t("ساده‌سازی مصوت‌های مرکب", "Simplify diphthongs")
            textSize = 12f
            isChecked = simplifyDiphthongs
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            typeface = Typeface.DEFAULT   // گزینه‌ها با فونت پیش‌فرض گوشی
            visibility = View.GONE
            setOnCheckedChangeListener { _, checked ->
                simplifyDiphthongs = checked
                prefs.edit().putBoolean(KEY_SIMPLIFY_DIPHTHONGS, checked).apply()
                updateOutput()
            }
        }
        (spinner.parent as? android.view.ViewGroup)?.let { parent ->
            parent.addView(simplifyBox, parent.indexOfChild(spinner) + 1)
        }

        // گزینهٔ «استفاده از حروف ساخته‌شده» برای پهلوی کتابی، درست زیر انتخاب دبیرهٔ مقصد
        bookBuiltLetters = prefs.getBoolean(KEY_BOOK_BUILT_LETTERS, false)
        bookBuiltBox = CheckBox(this).apply {
            text = AppLang.t("استفاده از حروف ساخته‌شده", "Use constructed letters")
            textSize = 12f
            isChecked = bookBuiltLetters
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            typeface = Typeface.DEFAULT   // گزینه‌ها با فونت پیش‌فرض گوشی
            visibility = View.GONE
            setOnCheckedChangeListener { _, checked ->
                bookBuiltLetters = checked
                prefs.edit().putBoolean(KEY_BOOK_BUILT_LETTERS, checked).apply()
                updateOutput()
            }
        }
        bookBuiltHint = TextView(this).apply {
            text = AppLang.t("به‌جای حرف‌های هم‌ریخت، برای ی، گ، خ، ژ، ذ، ه، ح، د، ج و ف حرف ساخته‌شدهٔ جدول آموزشی نوشته می‌شود.", "𝐈𝐧𝐬𝐭𝐞𝐚𝐝 𝐨𝐟 𝐭𝐡𝐞 𝐦𝐞𝐫𝐠𝐞𝐝 (𝐡𝐨𝐦𝐨𝐠𝐫𝐚𝐩𝐡) 𝐥𝐞𝐭𝐭𝐞𝐫𝐬, 𝐟𝐨𝐫 ʃ،ی، the 𝐜𝐨𝐧𝐬𝐭𝐫𝐮𝐜𝐭𝐞𝐝 𝐥𝐞𝐭𝐭𝐞𝐫 𝐟𝐫𝐨𝐦 𝐭𝐡𝐞 𝐥𝐞𝐚𝐫𝐧𝐢𝐧𝐠 𝐭𝐚𝐛𝐥𝐞 𝐢𝐬 𝐰𝐫𝐢𝐭𝐭𝐞𝐧.")
            textSize = 10.5f
            typeface = this@ScriptConverterActivity.typeface   // توضیح گزینه‌ها با فونت پیش‌فرض اپلیکیشن
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            val d = resources.displayMetrics.density
            setPadding((32 * d).toInt(), 0, (8 * d).toInt(), (4 * d).toInt())
            textDirection = AppLang.textDirection
            visibility = View.GONE
        }
        (simplifyBox.parent as? android.view.ViewGroup)?.let { parent ->
            val at = parent.indexOfChild(simplifyBox) + 1
            parent.addView(bookBuiltBox, at)
            parent.addView(bookBuiltHint, at + 1)
        }

        // گزینهٔ «اعمال قوانین خط پهلوی کتابی»، زیر گزینهٔ حروف ساخته‌شده
        bookRules = prefs.getBoolean(KEY_BOOK_RULES, false)
        bookRulesBox = CheckBox(this).apply {
            text = AppLang.t("اعمال قوانین خط پهلوی کتابی", "𝐀𝐩𝐩𝐥𝐲 𝐁𝐨𝐨𝐤 𝐏𝐚𝐡𝐥𝐚𝐯𝐢 𝐬𝐜𝐫𝐢𝐩𝐭 𝐫𝐮𝐥𝐞𝐬")
            textSize = 12f
            isChecked = bookRules
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            typeface = Typeface.DEFAULT   // گزینه‌ها با فونت پیش‌فرض گوشی
            visibility = View.GONE
            setOnCheckedChangeListener { _, checked ->
                bookRules = checked
                prefs.edit().putBoolean(KEY_BOOK_RULES, checked).apply()
                updateOutput()
            }
        }
        bookRulesHint = TextView(this).apply {
            // توضیحات گزینه‌های پهلوی کتابی با فونت پیش‌فرض اپلیکیشن نمایش داده می‌شوند
            typeface = this@ScriptConverterActivity.typeface
            text = rulesHintText()
            textSize = 10.5f
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            val d = resources.displayMetrics.density
            setPadding((32 * d).toInt(), 0, (8 * d).toInt(), (4 * d).toInt())
            textDirection = AppLang.textDirection
            visibility = View.GONE
        }
        (bookBuiltHint.parent as? android.view.ViewGroup)?.let { parent ->
            val at = parent.indexOfChild(bookBuiltHint) + 1
            parent.addView(bookRulesBox, at)
            parent.addView(bookRulesHint, at + 1)
        }

        // گزینهٔ «استفاده از حروف جایگزین»، زیر گزینهٔ اعمال قوانین
        bookAlt = prefs.getBoolean(KEY_BOOK_ALT, false)
        bookAltBox = CheckBox(this).apply {
            text = AppLang.t("استفاده از حروف جایگزین", "𝐔𝐬𝐞 𝐚𝐥𝐭𝐞𝐫𝐧𝐚𝐭𝐢𝐯𝐞 𝐥𝐞𝐭𝐭𝐞𝐫𝐬")
            textSize = 12f
            isChecked = bookAlt
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            typeface = Typeface.DEFAULT   // گزینه‌ها با فونت پیش‌فرض گوشی
            visibility = View.GONE
            setOnCheckedChangeListener { _, checked ->
                bookAlt = checked
                prefs.edit().putBoolean(KEY_BOOK_ALT, checked).apply()
                bookRulesHint.text = rulesHintText()
                updateOutput()
            }
        }
        bookAltHint = TextView(this).apply {
            typeface = this@ScriptConverterActivity.typeface
            text = AppLang.t("به‌جای حرف ג از ץ، به‌جای ה از ׳، به‌جای נ از ף و به‌جای ן از ״ استفاده می‌شود.", "𝐈𝐧𝐬𝐭𝐞𝐚𝐝 𝐨𝐟 𝐭𝐡𝐞 𝐥𝐞𝐭𝐭𝐞𝐫 γ، λ 𝐢𝐬 𝐮𝐬𝐞𝐝; 𝐢𝐧𝐬𝐭𝐞𝐚𝐝 𝐨𝐟 ’، ה; 𝐢𝐧𝐬𝐭𝐞𝐚𝐝 𝐨𝐟 ך، ך; 𝐚𝐧𝐝 𝐢𝐧𝐬𝐭𝐞𝐚𝐝 𝐨𝐟 “، ן.")
            textSize = 10.5f
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appText))
            val d = resources.displayMetrics.density
            setPadding((32 * d).toInt(), 0, (8 * d).toInt(), (4 * d).toInt())
            textDirection = AppLang.textDirection
            visibility = View.GONE
        }
        (bookRulesHint.parent as? android.view.ViewGroup)?.let { parent ->
            val at = parent.indexOfChild(bookRulesHint) + 1
            parent.addView(bookAltBox, at)
            parent.addView(bookAltHint, at + 1)
        }

        // «نمایش با دبیره ایرانی (سینک)» و تنظیمات زیرش (فقط وقتی دبیرهٔ مقصد ایرانی است دیده می‌شود)
        syncPanel = IraniSyncPanel(this, syncSettings) { newSettings ->
            syncSettings = newSettings
            IraniSyncStore.save(this, newSettings)
            if (::spinner.isInitialized) applyOutput(currentScript())
        }
        syncPanel.root.visibility = View.GONE
        (simplifyBox.parent as? android.view.ViewGroup)?.let { parent ->
            parent.addView(syncPanel.root, parent.indexOfChild(simplifyBox) + 1)
        }

        // «مخفی‌کردن / نمایش گزینه‌ها» برای دبیرهٔ ایرانی و پهلوی کتابی (درست زیر انتخاب دبیرهٔ مقصد)
        iraniOptionsHidden = prefs.getBoolean(KEY_OPTS_HIDDEN_IRANI, false)
        bookOptionsHidden = prefs.getBoolean(KEY_OPTS_HIDDEN_BOOK, false)
        optionsToggle = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.DEFAULT
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appPrimary))
            val d = resources.displayMetrics.density
            setPadding((4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
            textDirection = AppLang.textDirection
            visibility = View.GONE
            setOnClickListener {
                when (currentScript()) {
                    AncientScript.IRANI -> {
                        iraniOptionsHidden = !iraniOptionsHidden
                        prefs.edit().putBoolean(KEY_OPTS_HIDDEN_IRANI, iraniOptionsHidden).apply()
                    }
                    AncientScript.BOOK_PAHLAVI -> {
                        bookOptionsHidden = !bookOptionsHidden
                        prefs.edit().putBoolean(KEY_OPTS_HIDDEN_BOOK, bookOptionsHidden).apply()
                    }
                    else -> return@setOnClickListener
                }
                updateOptionsVisibility(currentScript())
            }
        }
        (spinner.parent as? android.view.ViewGroup)?.let { parent ->
            parent.addView(optionsToggle, parent.indexOfChild(spinner) + 1)
        }

        intent.getStringExtra(EXTRA_INITIAL_TEXT)?.let { input.setText(it) }

        findViewById<ImageButton>(R.id.btnBackConverter).setOnClickListener { finish() }

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                // کاربر دبیره‌ی دیگری انتخاب کرد: متن مستقیمِ درج‌شده دیگر به این دبیره تعلق ندارد
                if (directResult != null && position != directScriptIndex) {
                    directResult = null
                    directScriptIndex = -1
                }
                prefs.edit().putInt(KEY_LAST_SCRIPT, position).apply()
                updateOutput()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                // تایپ کاربر در کادر ورودی یعنی دوباره باید از روی ورودی تبدیل شود
                if (!internalChange && directResult != null) {
                    directResult = null
                    directScriptIndex = -1
                }
                updateOutput()
            }
        })

        configureAppKeyboard()
        setupDictionaryIntegration(prefs)

        filterButton = findViewById(R.id.btnFilterSource)
        filterDefaultTint = filterButton.backgroundTintList
        filterDefaultTextColors = filterButton.textColors
        filterSource = prefs.getBoolean(KEY_FILTER_SOURCE, false)
        applyFilterButtonStyle()
        filterButton.setOnClickListener {
            filterSource = !filterSource
            prefs.edit().putBoolean(KEY_FILTER_SOURCE, filterSource).apply()
            applyFilterButtonStyle()
            Toast.makeText(
                this,
                if (filterSource) AppLang.t("فیلتر روشن شد: در کارت فقط متن دبیره دیده می‌شود", "Filter on: the card shows only the script text")
                else AppLang.t("فیلتر خاموش شد: نام فارسی/لاتین هم در کارت می‌آید", "Filter off: the Persian/Latin name also appears on the card"),
                Toast.LENGTH_SHORT
            ).show()
        }
        findViewById<Button>(R.id.btnCommonWords).setOnClickListener { showCommonWords() }
        findViewById<Button>(R.id.btnConverterShare).setOnClickListener { shareResultText() }

        findViewById<Button>(R.id.btnConverterCopy).setOnClickListener { copyResult() }
        findViewById<Button>(R.id.btnConverterInsert).setOnClickListener { insertIntoEditor() }

        // نوشتن با دست‌خط (زیر کادر فارسی / لاتین): متن تشخیص‌داده‌شده یا واژهٔ پیشنهادی در محل مکان‌نما درج می‌شود
        findViewById<Button>(R.id.btnConverterHandwriting).apply {
            com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(this@ScriptConverterActivity, this, com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_CONVERTER)
            text = AppLang.t("✍ دست‌خط", "✍ Handwriting")
            contentDescription = AppLang.t("نوشتن با دست‌خط", "Write by handwriting")
            setOnClickListener {
                com.example.persianfontkeyboard.handwriting.HandwritingPad.show(
                    this@ScriptConverterActivity,
                    com.example.persianfontkeyboard.handwriting.HandwritingPad.Target(
                        source = com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_CONVERTER,
                        fields = { listOf(input) },
                        insert = { piece ->
                            // واژهٔ دبیره‌ای (مثلاً پهلوی کتابی) به «نتیجه» می‌رود و با فونت اپلیکیشن دیده می‌شود
                            if (hasAncientChars(piece)) {
                                val wrapped = if (piece.contains('\u202E')) piece else BookPahlavi.forInsert(piece)
                                insertMixedText(wrapped, showEmptyToast = false)
                            } else {
                                val e = input.text
                                val lo = minOf(input.selectionStart, input.selectionEnd).coerceAtLeast(0).coerceAtMost(e.length)
                                val hi = maxOf(input.selectionStart, input.selectionEnd).coerceAtLeast(lo).coerceAtMost(e.length)
                                e.replace(lo, hi, piece)
                                input.setSelection((lo + piece.length).coerceAtMost(input.length()))
                            }
                        },
                        currentText = {
                            val a = input.selectionStart.coerceAtLeast(0)
                            val b = input.selectionEnd.coerceAtLeast(0)
                            if (a != b) input.text.substring(minOf(a, b), maxOf(a, b)) else ""
                        }
                    )
                )
            }
        }

        // موتور تبدیل صدا به متن: متن گفته‌شده در محل مکان‌نمای کادر فارسی / لاتین نوشته می‌شود
        findViewById<Button>(R.id.btnConverterListen).apply {
            text = AppLang.t("🎤 بگویید تا بنویسم", "🎤 Speak and I'll write")
            contentDescription = AppLang.t("موتور تبدیل صدا به متن", "Speech to text")
            setOnClickListener {
                SpeechQuick.listen(this@ScriptConverterActivity, speechInput, ownScript = true) { spoken ->
                    // واژهٔ شناخته‌شده با خط خودش (مثلاً پهلوی کتابی) به «نتیجه» می‌رود و با فونت اپلیکیشن دیده می‌شود؛
                    // کادر ورودی فونت سیستم دارد و آن نویسه‌ها را نشان نمی‌دهد
                    if (hasAncientChars(spoken)) {
                        val wrapped = if (spoken.contains('\u202E')) spoken else BookPahlavi.forInsert(spoken)
                        insertMixedText(wrapped, showEmptyToast = false)
                        return@listen
                    }
                    val e = input.text
                    val lo = minOf(input.selectionStart, input.selectionEnd).coerceAtLeast(0).coerceAtMost(e.length)
                    val hi = maxOf(input.selectionStart, input.selectionEnd).coerceAtLeast(lo).coerceAtMost(e.length)
                    e.replace(lo, hi, spoken)
                    input.setSelection((lo + spoken.length).coerceAtMost(input.length()))
                }
            }
        }

        // موتور گفتار: متن کادر (انتخاب‌شده یا همه) خوانده می‌شود؛ اگر کادر خالی بود، آوانویسی لاتین دبیرهٔ مقصد
        findViewById<Button>(R.id.btnConverterSpeak).apply {
            text = AppLang.t("🔊 خواندن متن", "🔊 Read the text")
            contentDescription = AppLang.t("موتور گفتار", "Speech engine")
            setOnClickListener {
                val t = SpeechQuick.textOf(input).ifBlank { lastResult }
                SpeechQuick.speak(this@ScriptConverterActivity, t)
            }
        }
        findViewById<Button>(R.id.btnConverterToFreeDesign).setOnClickListener { sendToFreeDesign() }
        // خروجی عکس / PDF / DOCX از متن دبیره؛ همان توابع ExportUtils و همان پنجره‌های ویرایشگر اصلی
        findViewById<Button>(R.id.btnConverterExportImage).setOnClickListener { exportResultImage() }
        findViewById<Button>(R.id.btnConverterExportPdf).setOnClickListener { exportResultPdf() }
        findViewById<Button>(R.id.btnConverterExportDocx).setOnClickListener { exportResultDocx() }
        addTableExportButton()
        findViewById<Button>(R.id.btnNameCard).setOnClickListener { chooseNameCardStyle() }
        findViewById<Button>(R.id.btnConverterSavedImages).setOnClickListener {
            startActivity(
                Intent(this, SavedFilesActivity::class.java)
                    .putExtra(SavedFilesActivity.EXTRA_FILE_TYPE, SavedFilesActivity.TYPE_IMAGE)
            )
        }
        findViewById<Button>(R.id.btnConverterAlphabet).setOnClickListener {
            startActivity(
                Intent(this, AlphabetTableActivity::class.java)
                    .putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, spinner.selectedItemPosition)
            )
        }

        findViewById<Button>(R.id.btnConverterCompare).setOnClickListener {
            startActivity(
                Intent(this, ScriptCompareActivity::class.java)
                    .putExtra(ScriptCompareActivity.EXTRA_TEXT, input.text.toString().trim().take(80))
            )
        }
        findViewById<Button>(R.id.btnConverterSearch).setOnClickListener {
            startActivity(
                Intent(this, AlphabetTableActivity::class.java)
                    .putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, spinner.selectedItemPosition)
                    .putExtra(AlphabetTableActivity.EXTRA_START_SEARCH, true)
            )
        }
        findViewById<Button>(R.id.btnConverterReverse).setOnClickListener { showReverseDialog() }
        findViewById<Button>(R.id.btnConverterQuiz).setOnClickListener {
            startActivity(Intent(this, QuizActivity::class.java))
        }
        findViewById<Button>(R.id.btnConverterDailyWord).setOnClickListener {
            startActivity(Intent(this, DailyWordActivity::class.java))
        }
        findViewById<Button>(R.id.btnConverterReview).setOnClickListener {
            startActivity(Intent(this, ReviewCardsActivity::class.java))
        }

        setupLiveTranslation(prefs)

        updateOutput()

        // آیتم منوی اصلی: متن ویرایشگر مستقیم بین «متن فارسی / لاتین» و «دبیره‌ی مقصد» پخش می‌شود
        if (intent.getBooleanExtra(EXTRA_AUTO_INSERT, false) && savedInstanceState == null) {
            insertEditorText()
        }
    }

    /** اندازه‌ی فونت و رنگ متن انتخاب‌شده در اپلیکیشن را روی نتیجه، ورودی و کیبورد اعمال می‌کند. */
    private fun applyAppTextStyle() {
        val color = TextColorManager.getColor(this)
        applyConverterSize()
        output.setTextColor(color)
        input.setTextColor(color)
        appKeyboard.setCharacterTextColor(color)
    }

    /** سایز فونت صفحه را روی کادر ورودی و کادر نمایش دبیره می‌نشاند. */
    private fun applyConverterSize() {
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, converterTextSizeSp)
        // اگر «تنظیمات منو اصلی» اندازهٔ این کادر را خودش مدیریت می‌کند، نسبت آن حفظ می‌شود (نگهبان منو)
        output.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, converterTextSizeSp)
        applyLiveSize()
    }

    /** فونت کادر متن فارسی/لاتین: فونت اپلیکیشن (اگر گزینه روشن باشد) یا فونت معمول سیستم. */
    private fun applyInputFont() {
        MainMenuApply.bindBox(input, MenuTarget.SCRIPT_CONVERTER, keepFont = inputUseAppFont)
        input.typeface = if (inputUseAppFont) typeface else Typeface.DEFAULT
    }

    /** توضیح سه گزینهٔ پهلوی کتابی همیشه با فونت پیش‌فرض اپلیکیشن نشان داده می‌شود. */
    private fun applyBookHintFont() {
        val tf = typeface
        if (::bookBuiltHint.isInitialized) bookBuiltHint.typeface = tf
        if (::bookRulesHint.isInitialized) bookRulesHint.typeface = tf
        if (::bookAltHint.isInitialized) bookAltHint.typeface = tf
    }

    override fun onResume() {
        super.onResume()
        if (::output.isInitialized) {
            applyAppTextStyle()
            applyBookHintFont()
            if (::spinner.isInitialized && ::syncController.isInitialized) applyOutput(currentScript())
        }
    }

    override fun onPause() {
        if (::syncController.isInitialized) syncController.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::syncController.isInitialized) syncController.stop()
        super.onDestroy()
    }

    private fun loadTypeface(): Typeface {
        val names = listOfNotNull(FontManager.getSelectedFontFile(this), FALLBACK_FONT)
        for (name in names) {
            val tf = FontManager.createTypefaceOrNull(this, name)
            if (tf != null) return tf
            // فونت بعدی را امتحان می‌کنیم
        }
        return Typeface.DEFAULT
    }


    private fun toggleAppKeyboard() {
        appKeyboardVisible = !appKeyboardVisible
        appKeyboardContainer.visibility = if (appKeyboardVisible) View.VISIBLE else View.GONE
        input.showSoftInputOnFocus = !appKeyboardVisible
        appKeyboardButton.text = if (appKeyboardVisible) AppLang.t("بستن کیبورد اپلیکیشن", "Close app keyboard") else AppLang.t("استفاده از کیبورد اپلیکیشن", "Use app keyboard")
        if (appKeyboardVisible) {
            input.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(input.windowToken, 0)
        } else {
            input.requestFocus()
        }
    }

    private fun configureAppKeyboard() {
        appKeyboard.setFontTypeface(typeface)
        if (!suggestAttached) {
            suggestAttached = true
            KeyboardSuggest.attach(this, appKeyboard) { input }
        }
        val fontFile = FontManager.getSelectedFontFile(this) ?: FALLBACK_FONT
        Thread {
            val blocks = try {
                val bytes = FontManager.readFontBytes(this, fontFile)
                val supported = FontUnicodeReader.getSupportedCodePoints(bytes)
                selectedCoverage = supported
                UnicodeScripts.buildScripts(supported)
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                updateOutput()
                appKeyboard.setScripts(blocks)
                appKeyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) = replaceSelection(text)
                    override fun onBackspace() {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        if (start != end) input.text.delete(minOf(start, end), maxOf(start, end))
                        else if (start > 0) {
                            // دبیره‌های باستانی خارج از BMP‌اند (جفت surrogate)؛ باید یک کدپوینت کامل حذف شود.
                            val book = BookPahlavi.deleteStart(input.text, start)
                            val prev = if (book >= 0) book else Character.offsetByCodePoints(input.text, start, -1)
                            input.text.delete(prev, start)
                        }
                    }
                    override fun onEnter() {
                        val at = input.selectionStart.coerceAtLeast(0)
                        input.text.insert(at, "\n")
                    }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        appKeyboardInfo.text = AppLang.t("خط: $scriptName (${scriptIndex + 1}/$totalScripts)", "Script: ${ScriptNames.block(scriptName)} (${scriptIndex + 1}/$totalScripts)") +
                            appKeyboard.currentScriptNote().let { if (it.isNotEmpty()) "\n$it" else "" }
                    }
                }
                if (blocks.isEmpty()) {
                    Toast.makeText(this, AppLang.t("حروف فونت انتخاب‌شده خوانده نشد؛ فونت برنامه را بررسی کنید", "The letters of the selected font couldn't be read; check the app's font"), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun replaceSelection(text: String) {
        val start = input.selectionStart.coerceAtLeast(0)
        val end = input.selectionEnd.coerceAtLeast(0)
        val left = minOf(start, end)
        input.text.replace(left, maxOf(start, end), text)
        input.setSelection((left + text.length).coerceAtMost(input.length()))
    }

    private fun currentScript(): AncientScript =
        if (directResult != null && directScriptIndex in scripts.indices) scripts[directScriptIndex]
        else scripts[spinner.selectedItemPosition.coerceIn(0, scripts.size - 1)]

    /** دبیره‌ی باستانیِ یک کدپوینت، یا null اگر نویسه‌ی باستانی نیست. */
    private fun scriptOf(cp: Int): AncientScript? = when (cp) {
        in 0x103A0..0x103DF -> AncientScript.OLD_PERSIAN
        in 0x10B00..0x10B3F, 0xFBCE -> AncientScript.AVESTAN
        in 0x10B40..0x10B5F -> AncientScript.INSCR_PARTHIAN
        in 0x10B60..0x10B7F -> AncientScript.INSCR_PAHLAVI
        in 0x10B80..0x10BAF -> AncientScript.PSALTER_PAHLAVI
        in 0x10AC0..0x10AFF -> AncientScript.MANICHAEAN
        in 0x10840..0x1085F -> AncientScript.IMPERIAL_ARAMAIC
        in 0x10F00..0x10F2F -> AncientScript.OLD_SOGDIAN
        in 0x10F30..0x10F6F -> AncientScript.SOGDIAN
        in 0x10FB0..0x10FDF -> AncientScript.CHORASMIAN
        in 0x10FE0..0x10FFF -> AncientScript.ELYMAIC
        in 0x0591..0x05C6, in 0x05D0..0x05F2, in 0xE000..0xE1DF, in 0x10BB0..0x10BDF -> AncientScript.BOOK_PAHLAVI
        else -> null
    }

    /**
     * درج متن ویرایشگر اصلی: آن را بین دو بخش پخش می‌کند.
     * هر واژه که نشانه‌ی باستانی داشته باشد به «نتیجه» (دبیره‌ی مقصد) می‌رود و دبیره‌ی مقصد
     * خودکار روی همان دبیره (مثلاً اوستایی) تنظیم می‌شود؛ بقیه‌ی واژه‌ها (فارسی/لاتین)
     * در جای مکان‌نما به کادر «متن فارسی / لاتین (انگلیسی)» درج می‌شوند.
     */
    private fun hasAncientChars(t: String): Boolean {
        var k = 0
        while (k < t.length) {
            val cp = t.codePointAt(k)
            if (scriptOf(cp) != null) return true
            k += Character.charCount(cp)
        }
        return false
    }

    private fun insertEditorText() = insertMixedText(intent.getStringExtra(EXTRA_EDITOR_TEXT).orEmpty())

    private fun insertMixedText(source: String, showEmptyToast: Boolean = true) {
        if (source.isBlank()) {
            if (showEmptyToast) Toast.makeText(this, AppLang.t("متنی در ویرایشگر اصلی نیست", "There is no text in the main editor"), Toast.LENGTH_SHORT).show()
            return
        }

        val ancientLines = ArrayList<String>()
        val otherLines = ArrayList<String>()
        val counts = HashMap<AncientScript, Int>()
        val whitespace = Regex("\\s+")

        for (line in source.lines()) {
            val ancient = ArrayList<String>()
            val other = ArrayList<String>()
            for (token in line.trim().split(whitespace)) {
                if (token.isEmpty()) continue
                var hasAncient = false
                var k = 0
                while (k < token.length) {
                    val cp = token.codePointAt(k)
                    scriptOf(cp)?.let { sc ->
                        counts[sc] = (counts[sc] ?: 0) + 1
                        hasAncient = true
                    }
                    k += Character.charCount(cp)
                }
                if (hasAncient) ancient.add(token) else other.add(token)
            }
            if (ancient.isNotEmpty()) ancientLines.add(ancient.joinToString(" "))
            if (other.isNotEmpty()) otherLines.add(other.joinToString(" "))
        }

        internalChange = true
        try {
            if (otherLines.isNotEmpty()) insertIntoInput(otherLines.joinToString("\n"))

            val dominant = counts.maxByOrNull { it.value }?.key
            if (ancientLines.isNotEmpty() && dominant != null) {
                directResult = ancientLines.joinToString("\n")
                directScriptIndex = scripts.indexOf(dominant)
                spinner.setSelection(directScriptIndex)
            } else {
                directResult = null
                directScriptIndex = -1
            }
        } finally {
            internalChange = false
        }
        updateOutput()

        Toast.makeText(
            this,
            when {
                ancientLines.isNotEmpty() && otherLines.isNotEmpty() ->
                    AppLang.t("متن فارسی/لاتین به کادر ورودی و متن دبیره به «نتیجه» رفت", "The Persian/Latin text went to the input box and the script text to “Result”")
                ancientLines.isNotEmpty() -> AppLang.t("متن دبیره در «نتیجه» درج شد", "The script text was inserted into “Result”")
                else -> AppLang.t("متن در کادر ورودی درج شد", "The text was inserted into the input box")
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    /** متن را در جای مکان‌نمای کادر ورودی (یا انتهای آن) درج می‌کند و در صورت نیاز خط تازه می‌گذارد. */
    private fun insertIntoInput(text: String) {
        val len = input.length()
        val selStart = input.selectionStart
        val selEnd = input.selectionEnd
        val left = if (selStart < 0) len else minOf(selStart, selEnd).coerceIn(0, len)
        val right = if (selStart < 0) len else maxOf(selStart, selEnd).coerceIn(0, len)
        val before = if (left > 0) input.text[left - 1] else '\n'
        val piece = if (before.isWhitespace()) text else "\n$text"
        input.text.replace(left, right, piece)
        input.setSelection((left + piece.length).coerceAtMost(input.length()))
    }

    private fun setupDictionaryIntegration(prefs: android.content.SharedPreferences) {
        val parent = note.parent as? android.view.ViewGroup ?: return
        val idx = parent.indexOfChild(note)
        dictMode = prefs.getInt("dict_mode", 0).coerceIn(0, DictionaryConnector.MODE_TITLES.size - 1)
        val label = TextView(this).apply {
            text = AppLang.t("منبع تبدیل (فرهنگ واژگان)", "Conversion source (dictionary)")
            textSize = 11f
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appSecondaryText))
            setPadding(0, 16, 0, 2)
        }
        val modeAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, DictionaryConnector.MODE_TITLES)
        modeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        val modeSpinner = Spinner(this).apply {
            adapter = modeAdapter
            setSelection(dictMode)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    if (position != dictMode) {
                        dictMode = position
                        prefs.edit().putInt("dict_mode", position).apply()
                        updateOutput()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        val addButton = Button(this).apply {
            text = AppLang.t("ثبت این واژه در فرهنگ واژگان", "Add this word to the dictionary")
            isAllCaps = false
            setOnClickListener { addToDictionary() }
        }
        parent.addView(label, idx)
        parent.addView(modeSpinner, idx + 1)
        parent.addView(addButton, idx + 2)
    }

    private fun addToDictionary() {
        val script = currentScript()
        val raw = input.text.toString().trim()
        val term = when {
            directResult != null -> directResult.orEmpty()
            dictMode == DictionaryConnector.MODE_PHONETIC -> withBookRules(script, ScriptConverter.convert(raw, script, simplifyDiphthongs, bookBuiltLetters))
            else -> lastResult
        }.trim()
        if (term.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, AddEditWordActivity::class.java)
                .putExtra(AddEditWordActivity.EXTRA_TERM, term)
                .putExtra(AddEditWordActivity.EXTRA_PHONETIC, if (directResult != null) "" else raw)
                .putExtra(AddEditWordActivity.EXTRA_SCRIPT_INDEX, spinner.selectedItemPosition)
        )
    }

    private fun updateOutput() {
        val script = currentScript()
        updateOptionsVisibility(script)
        if (directResult == null && dictMode != DictionaryConnector.MODE_RULES) {
            dictJob?.cancel()
            val text = input.text.toString()
            val mode = dictMode
            dictJob = lifecycleScope.launch {
                lastResult = withBookRules(script, DictionaryConnector.convert(this@ScriptConverterActivity, text, script, mode, simplifyDiphthongs, bookBuiltLetters))
                applyOutput(script)
            }
            return
        }
        lastResult = directResult
            ?: withBookRules(script, ScriptConverter.convert(input.text.toString(), script, simplifyDiphthongs, bookBuiltLetters))
        applyOutput(script)
    }

    /**
     * گزینه‌های ویژهٔ دبیره را نشان یا پنهان می‌کند:
     *  ▪ دبیرهٔ ایرانی: «ساده‌سازی مصوت‌های مرکب» و پنل «دبیره ایرانی (سینک)»
     *  ▪ پهلوی کتابی: حروف ساخته‌شده، قوانین خط، حروف جایگزین (و توضیح هرکدام)
     * کاربر با لمس «مخفی‌کردن گزینه‌ها» آن‌ها را جمع می‌کند و با «نمایش گزینه‌ها» دوباره می‌آورد؛
     * پنهان‌بودن فقط ظاهر صفحه را کوتاه می‌کند و تنظیمات روشن/خاموشِ گزینه‌ها همچنان اعمال می‌شود.
     */
    private fun updateOptionsVisibility(script: AncientScript) {
        val isIrani = script == AncientScript.IRANI
        val isBook = script == AncientScript.BOOK_PAHLAVI
        val hidden = (isIrani && iraniOptionsHidden) || (isBook && bookOptionsHidden)

        val irani = if (isIrani && !hidden) View.VISIBLE else View.GONE
        val book = if (isBook && !hidden) View.VISIBLE else View.GONE

        if (::optionsToggle.isInitialized) {
            optionsToggle.visibility = if (isIrani || isBook) View.VISIBLE else View.GONE
            val name = script.displayTitle
            optionsToggle.text = if (hidden) {
                AppLang.t("▾ نمایش گزینه‌های $name", "▾ Show $name options")
            } else {
                AppLang.t("▴ مخفی‌کردن گزینه‌های $name", "▴ Hide $name options")
            }
        }
        if (::simplifyBox.isInitialized) simplifyBox.visibility = irani
        if (::syncPanel.isInitialized) syncPanel.root.visibility = irani
        if (::bookBuiltBox.isInitialized) {
            bookBuiltBox.visibility = book
            bookBuiltHint.visibility = book
        }
        if (::bookRulesBox.isInitialized) {
            bookRulesBox.visibility = book
            bookRulesHint.visibility = book
        }
        if (::bookAltBox.isInitialized) {
            bookAltBox.visibility = book
            bookAltHint.visibility = book
        }
    }

    /** متن توضیح گزینهٔ «اعمال قوانین خط پهلوی کتابی»؛ با روشن بودن حروف جایگزین، به‌جای ה حرف ׳ افزوده می‌شود. */
    private fun rulesHintText(): String {
        val added = if (bookAlt) "׳" else "ה"
        return AppLang.t("اگر واژه‌ای به ח ה ׳ ختم شود و پس از آن فاصله بزنید، حرف $added به‌طور خودکار به پایان همان واژه افزوده می‌شود.", "𝐈𝐟 𝐚 𝐰𝐨𝐫𝐝 𝐞𝐧𝐝𝐬 𝐢𝐧 ’ ה ה 𝐚𝐧𝐝 𝐲𝐨𝐮 𝐩𝐫𝐞𝐬𝐬 𝐬𝐩𝐚𝐜𝐞 𝐚𝐟𝐭𝐞𝐫 𝐢𝐭, 𝐭𝐡𝐞 𝐥𝐞𝐭𝐭𝐞𝐫 ה 𝐢𝐬 𝐚𝐮𝐭𝐨𝐦𝐚𝐭𝐢𝐜𝐚𝐥𝐥𝐲 𝐚𝐝𝐝𝐞𝐝 𝐭𝐨 𝐭𝐡𝐞 𝐞𝐧𝐝 𝐨𝐟 𝐭𝐡𝐚𝐭 𝐰𝐨𝐫𝐝.")
    }

    /**
     * اگر دبیرهٔ مقصد پهلوی کتابی باشد: با «اعمال قوانین خط پهلوی کتابی» قاعدهٔ پایانی (ה، یا ׳ اگر حروف جایگزین
     * روشن است) اعمال می‌شود و با «استفاده از حروف جایگزین» ג ה נ ן به ץ ׳ ף ״ بدل می‌شوند.
     */
    private fun withBookRules(script: AncientScript, text: String): String {
        if (script != AncientScript.BOOK_PAHLAVI) return text
        var out = text
        if (bookRules) out = BookPahlavi.applyOrthographyRules(out, bookAlt)
        if (bookAlt) out = BookPahlavi.applyAlternates(out)
        return out
    }

    /** آیا نمایش با «دبیره ایرانی (سینک)» روشن است؟ */
    private fun syncActive(script: AncientScript = currentScript()): Boolean =
        script == AncientScript.IRANI && syncSettings.enabled

    /** متنی که کاربر می‌بیند (و کپی/اشتراک/درج می‌شود): سینک یا دبیرهٔ معمولی. */
    private fun shownText(): String =
        if (syncActive()) IraniSync.toSync(lastResult) else lastResult

    private fun applyOutput(script: AncientScript) {
        val sync = syncActive(script)
        val custom = sync && !syncSettings.useDefault
        val shown = if (sync) IraniSync.toSync(lastResult) else lastResult

        // «تنظیم سفارشی» رنگ و افکت خودش را دارد؛ پس ظاهر منوی اصلی از این کادر جدا می‌شود
        if (custom && !outputMenuUnbound) {
            MainMenuApply.unbindBox(output)
            outputMenuUnbound = true
        } else if (!custom && outputMenuUnbound) {
            syncController.stop()
            outputMenuUnbound = false
            output.setTextColor(TextColorManager.getColor(this))
            MainMenuApply.bindBox(output, MenuTarget.SCRIPT_CONVERTER, keepFont = true)
        }
        // نشانه‌های سینک فقط در فونت پایهٔ برنامه هست؛ پس در این حالت همیشه با فونت پایه کشیده می‌شود
        if (sync != outputInSync) {
            output.typeface = if (sync) (baseFace ?: typeface) else typeface
            outputInSync = sync
        }

        output.text = when {
            custom -> shown
            sync -> AncientGlyphs.styleAll(this, shown)
            script == AncientScript.IRANI -> AncientGlyphs.styleAll(this, lastResult)
            else -> AncientGlyphs.style(this, lastResult) { cp -> selectedCoverage?.contains(cp) ?: true }
        }
        output.textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        TextSettingsApplier.apply(output, TextSettings.load(this))
        output.gravity = output.gravity or Gravity.TOP
        if (!MainMenuApply.ownsSize(output)) {
            output.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, converterTextSizeSp)
        }
        if (custom) {
            // تنظیمات متن span می‌گذارد؛ در حالت سفارشی فقط رنگ و افکت خودِ سینک باید اثر کند
            output.text = shown
            syncController.applyCustom(syncSettings, shown)
        }

        note.text = if (directResult != null) {
            AppLang.t("این متن دبیره مستقیم از ویرایشگر اصلی درج شده و تبدیل نشده است. برای تبدیل دوباره، در کادر ورودی بنویسید یا دبیره‌ی مقصد را عوض کنید.", "This script text was inserted directly from the main editor and hasn't been converted. To convert again, write in the input box or change the target script.")
        } else if (script == AncientScript.OLD_PERSIAN) {
             AppLang.t("فارسی و لاتین هر دو پشتیبانی می‌شوند. برای لاتین آوانویسی علمی بهتر است: a/i/u واکه‌اند؛ a کوتاه معمولاً در نشانهٔ همخوان نهفته است (k = ka). u واکه و v همخوان است. š/sh = ش، θ/th = ث، x/kh = خ، č/ch = چ. e و o واکهٔ مستقل پارسی باستان نیستند و در آوانویسی علمی معمولاً با i و u بازنمایی می‌شوند. املای انگلیسی مثل Cyrus دقیق نیست؛ kuūruūš یا kuūruūsh بنویسید. ", "Both Persian and Latin are supported. For Latin, scholarly transliteration is better: a/i/u are vowels; a short a is usually inherent in the consonant sign (k = ka). u is a vowel and v a consonant. š/sh = ش، θ/th = ث، x/kh = خ، č/ch = چ. e and o are not independent Old Persian vowels and are usually represented by i and u in scholarly transliteration. English spellings like Cyrus are not accurate; write kuūruūš or kuūruūsh. ") +
             AppLang.t("یادتان باشد در پارسی باستان /h/ پیش از /u/ معمولاً نوشته نمی‌شود؛ یعنی به‌جای 𐏃𐎢 تنها 𐎢 می‌آید. این قاعده در فونت یا اپلیکیشن اعمال نشده است، پس برای راحتی در نوشتن نام‌هایتان، هنگام نوشتن واژگان پارسی باستان لازم است خودتان آن را اعمال کنید.", "Remember that in Old Persian /h/ before /u/ is usually not written; that is, instead of 𐏃𐎢 only 𐎢 appears. This rule isn't applied in the font or the app, so to make writing your names easier you need to apply it yourself when writing Old Persian words.")
        } else if (script == AncientScript.BOOK_PAHLAVI) {
            AppLang.t("ورودی فارسی و لاتین هر دو حرف‌به‌حرف به پهلوی کتابی (از راست به چپ) تبدیل می‌شوند. sh و gh و ch یک حرف حساب می‌شوند. ", "Persian and Latin input are both converted letter by letter into Book Pahlavi (right to left). sh, gh and ch count as one letter. ") +
            AppLang.t("e و E به حرف «هِ» (هزوارش)، q به غیمِل و c به چ می‌روند؛ و و ر ن ع w v r n o u با واو نوشته می‌شوند (ر با لامِذ).\n", "e and E go to the letter “He” (heterogram), q to Gimel and c to چ; و و ر ن ع w v r n o u are written with Waw (r with Lamed).\n") +
            (if (bookBuiltLetters) {
                AppLang.t("«استفاده از حروف ساخته‌شده» روشن است: به‌جای حرف هم‌ریخت، حرف ساخته‌شدهٔ جدول آموزشی (بخش «حرف‌های ساخته‌شده») نوشته می‌شود: ", "“Use constructed letters” is on: instead of the merged letter, the constructed letter from the learning table (“Constructed letters” section) is written: ") +
                        AppLang.t("ی (y i)، گ (g)، خ (kh x)، ژ (zh ž)، ذ (th dh ð)، ه و ح (h)، د (d)، ج (j) و ف (f). ", "ی (y i)، گ (g)، خ (kh x)، ژ (zh ž)، ذ (th dh ð)، ه and ح (h)، د (d)، ج (j) and ف (f). ") +
                        AppLang.t("در لاتین، th و dh فقط در همین حالت یک حرف (ذ) حساب می‌شوند. باقی حرف‌ها مثل پیش نوشته می‌شوند.", "In Latin, th and dh count as one letter (ذ) only in this mode. The other letters are written as before.")
            } else {
                AppLang.t("«استفاده از حروف ساخته‌شده» خاموش است: فقط حرف‌هایی به کار می‌روند که در جدول آموزشی «✓ در تبدیل» دارند و به‌جای حرف‌های ساخته‌شده، حرف هم‌ریخت می‌آید: ", "“Use constructed letters” is off: only letters that have “✓ in conversion” in the learning table are used, and the merged letter appears instead of the constructed ones: ") +
                        AppLang.t("g و d و j و y و گ و د و ج و ی با گیمل نو، خ و ه و ح (x، kh، h) با الف، ژ و ذ با زَین و ف با پِ. ", "g, d, j, y and گ، د، ج، ی with the new Gimel, خ، ه، ح (x, kh, h) with Alef, ژ and ذ with Zayin and ف with Pe. ") +
                        AppLang.t("برای دیدن این حرف‌ها با شکل خودشان، گزینهٔ بالا را روشن کنید.", "To see these letters in their own form, turn on the option above.")
            }) +
            (if (bookRules) AppLang.t("\n«اعمال قوانین خط پهلوی کتابی» روشن است: به واژه‌ای که به ח ה ׳ ختم شود و پس از آن فاصله بزنید، ${if (bookAlt) "׳" else "ה"} افزوده می‌شود.", "\n“Apply Book Pahlavi script rules” is on: if a word ends in ח ה ׳ and you press space after it, ${if (bookAlt) "׳" else "ה"} is added.") else "") +
            (if (bookAlt) AppLang.t("\n«استفاده از حروف جایگزین» روشن است: به‌جای ג از ץ، به‌جای ה از ׳، به‌جای נ از ף و به‌جای ן از ״ استفاده می‌شود.", "\n“Use alternative letters” is on: instead of ג, ץ is used; instead of ה, ׳; instead of נ, ף; and instead of ן, ״.") else "") +
            AppLang.t("\nحرف‌های ساخته‌شدهٔ دیگر و نشانه‌های دستی و غیررسمی در تبدیل نمی‌آیند. نتیجه تقریبی و غیردستورمند است.", "\nOther constructed letters and manual or unofficial signs don't appear in the conversion. The result is approximate and not rule-based.")
        } else if (script == AncientScript.IRANI) {
            AppLang.t("ورودی فارسی و لاتین هر دو به دبیره ایرانی (از چپ به راست) تبدیل می‌شوند. در لاتین: sh=ش، ch=چ، zh=ژ، kh=خ، gh=غ، th=ث، dh=ذ، aa=ā، w=و (v و w جدا هستند)؛ a و e و o واکه‌های کوتاه‌اند و ā ī ū ē ö ü š ž č θ ð ŋ β ə و … هم پذیرفته می‌شوند. در فارسی اگر اعراب (َ ِ ُ) نوشته شده باشد تبدیل می‌شود و «و» و «ی» بر پایهٔ جایگاهشان در واژه واکه یا همخوان گرفته می‌شوند؛ پس نتیجه تقریبی است. اعداد به اعداد رسمی دبیره ایرانی می‌روند. اگر «ساده‌سازی مصوت‌های مرکب» تیک داشته باشد، مصوت‌های مرکب (ei/ey، ai/ay، aw، əw) با همان حالتی که نوشته‌اید می‌آیند (مثلاً ei ← e + i)؛ اگر تیک نداشته باشد هر کدام به کاراکتر یگانهٔ خودش می‌روند (مثلاً ei ← E). متن خروجی فقط با فونت پیش‌فرض اپلیکیشن درست دیده می‌شود و هنگام کپی به بیرون از برنامه، به شکل نویسه‌های معمولی (لاتین و …) دیده می‌شود.", "Persian and Latin input are both converted into Iranian script (left to right). In Latin: sh=ش، ch=چ، zh=ژ، kh=خ، gh=غ، th=ث، dh=ذ، aa=ā، w=و (v and w are separate); a, e and o are short vowels, and ā ī ū ē ö ü š ž č θ ð ŋ β ə and so on are accepted too. In Persian, if diacritics (َ ِ ُ) are written they are converted, and “و” and “ی” are taken as vowel or consonant based on their position in the word; so the result is approximate. Numbers go to the official Iranian-script numbers. If “Simplify diphthongs” is ticked, diphthongs (ei/ey, ai/ay, aw, əw) appear the way you wrote them (for example ei → e + i); if not ticked each goes to its own single character (for example ei → E). The output text is only displayed correctly with the app's default font, and when copied outside the app it appears as ordinary characters (Latin and so on).") +
            if (syncSettings.enabled) AppLang.t("\n«دبیره ایرانی (سینک)» دیجیتالی هفت‌قطعه‌ای است و حروف کمتری دارد؛ پس چند حرف روی یک نشانه می‌نشینند (مثلاً ذ، ز، ض، ظ همگی یک نشانه‌اند). ارقام هم به ارقام دیجیتالی می‌روند.", "\n“Iranian script (Sync)” is a seven-segment digital script and has fewer letters; so several letters sit on one sign (for example ذ، ز، ض، ظ are all one sign). Digits also go to digital digits.") else ""
        } else if (script.isPhonemic) {
            AppLang.t("فارسی و لاتین هر دو به آوا تبدیل می‌شوند. برای لاتین می‌توانید آوانویسی علمی اوستایی بنویسید (ā ī ū š ž č θ γ) یا حرف‌های ساده مثل ahura mazda. نتیجه تقریبی است، نه تصحیح تاریخی واژه‌ها.", "Persian and Latin are both converted to sounds. For Latin you can write the scholarly Avestan transliteration (ā ī ū š ž č θ γ) or simple letters like ahura mazda. The result is approximate, not a historical correction of the words.")
        } else {
            AppLang.t("فارسی و لاتین هر دو حرف‌به‌حرف به این دبیره آبجدی برمی‌گردند. در لاتین sh=ش، kh=خ، gh=غ، zh=ژ، ch=چ، و واکه‌ها با ا/ی/و نوشته می‌شوند. نتیجه تقریبی است.", "Persian and Latin are both converted letter by letter into this abjad script. In Latin sh=ش، kh=خ، gh=غ، zh=ژ، ch=چ, and vowels are written with ا/ی/و. The result is approximate.")
        }
        updateLivePanel()
    }

    // ------------------------------------------------------------------
    // ترجمهٔ زنده (زیر کادر «نمایش متن به دبیره خواسته شده»)
    // ------------------------------------------------------------------

    private class LiveViews(
        val button: Button,
        val panel: View,
        val converted: TextView,
        val info: TextView,
        val faBox: View,
        val fa: TextView,
        val enBox: View,
        val en: TextView,
        val note: TextView
    )

    private var live: LiveViews? = null
    private var liveOn = false
    // 0 = فارسی و انگلیسی هر دو، 1 = فقط فارسی، 2 = فقط انگلیسی
    private var liveLang = 0
    private var liveJob: Job? = null
    private var liveDefaultTint: ColorStateList? = null
    private var liveDefaultTextColors: ColorStateList? = null

    // «ترجمهٔ آنلاین تقریبی» (فقط با لمس دکمه؛ از راه Worker)
    private var liveOnlineBtn: Button? = null
    private var liveOnlineBox: View? = null
    private var liveOnlineText: TextView? = null
    private var liveOnlineFor: String? = null
    private var liveOnlineResult: OnlineTranslator.Result? = null
    private var liveOnlineJob: Job? = null

    private fun setupLiveTranslation(prefs: android.content.SharedPreferences) {
        val v = LiveViews(
            button = findViewById(R.id.btnLiveTranslate),
            panel = findViewById(R.id.liveTranslatePanel),
            converted = findViewById(R.id.liveConvertedText),
            info = findViewById(R.id.liveDetectInfo),
            faBox = findViewById(R.id.liveFaBox),
            fa = findViewById(R.id.liveFaText),
            enBox = findViewById(R.id.liveEnBox),
            en = findViewById(R.id.liveEnText),
            note = findViewById(R.id.liveNote)
        )
        live = v
        liveOn = prefs.getBoolean(KEY_LIVE_ON, false)
        liveLang = prefs.getInt(KEY_LIVE_LANG, 0).coerceIn(0, 2)
        liveDefaultTint = v.button.backgroundTintList
        liveDefaultTextColors = v.button.textColors

        // متن تبدیل‌شده با فونت اپلیکیشن؛ ترجمه‌ها با فونت پیش‌فرض گوشی
        v.converted.typeface = typeface
        v.fa.typeface = Typeface.DEFAULT
        v.en.typeface = Typeface.DEFAULT
        for (tv in listOf(v.converted, v.fa, v.en)) {
            MainMenuApply.bindBox(tv, MenuTarget.SCRIPT_CONVERTER, keepFont = true)
        }
        liveOnlineBtn = findViewById(R.id.btnLiveOnline)
        liveOnlineBox = findViewById(R.id.liveOnlineBox)
        liveOnlineText = findViewById<TextView>(R.id.liveOnlineText).also {
            it.typeface = Typeface.DEFAULT
            MainMenuApply.bindBox(it, MenuTarget.SCRIPT_CONVERTER, keepFont = true)
        }
        liveOnlineBtn?.setOnClickListener { requestOnlineTranslation() }
        applyLiveSize()

        val group = findViewById<RadioGroup>(R.id.liveLangGroup)
        group.check(
            when (liveLang) {
                1 -> R.id.liveLangFa
                2 -> R.id.liveLangEn
                else -> R.id.liveLangBoth
            }
        )
        group.setOnCheckedChangeListener { _, checkedId ->
            liveLang = when (checkedId) {
                R.id.liveLangFa -> 1
                R.id.liveLangEn -> 2
                else -> 0
            }
            prefs.edit().putInt(KEY_LIVE_LANG, liveLang).apply()
            applyLiveLangVisibility()
        }
        v.button.setOnClickListener {
            liveOn = !liveOn
            prefs.edit().putBoolean(KEY_LIVE_ON, liveOn).apply()
            updateLivePanel()
        }
        applyLiveLangVisibility()
        updateLivePanel()
    }

    /** سایز فونت صفحه: متن تبدیل‌شده هم‌اندازهٔ کادر اصلی؛ ترجمه‌ها کمی کوچک‌تر. */
    private fun applyLiveSize() {
        val v = live ?: return
        if (!MainMenuApply.ownsSize(v.converted)) {
            v.converted.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, converterTextSizeSp)
        }
        v.converted.setTextColor(TextColorManager.getColor(this))
        val small = (converterTextSizeSp * 0.7f).coerceAtLeast(13f)
        for (tv in listOfNotNull(v.fa, v.en, liveOnlineText)) {
            if (!MainMenuApply.ownsSize(tv)) {
                tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, small)
            }
        }
    }

    private fun applyLiveLangVisibility() {
        val v = live ?: return
        v.faBox.visibility = if (liveLang != 2) View.VISIBLE else View.GONE
        v.enBox.visibility = if (liveLang != 1) View.VISIBLE else View.GONE
        renderOnlineResult()
    }

    /** درخواست ترجمهٔ آنلاین تقریبی برای متن فعلی (فقط وقتی کاربر دکمه را بزند). */
    private fun requestOnlineTranslation() {
        val btn = liveOnlineBtn ?: return
        val text = lastResult
        if (text.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        val d = LiveTranslator.detect(text, currentScript())
        liveOnlineJob?.cancel()
        btn.isEnabled = false
        btn.text = AppLang.t("در حال ترجمه…", "Translating…")
        liveOnlineJob = lifecycleScope.launch {
            try {
                val r = OnlineTranslator.translate(text, d.script, d.languageName)
                liveOnlineResult = r
                liveOnlineFor = text
                renderOnlineResult()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(
                    this@ScriptConverterActivity,
                    AppLang.t("ترجمهٔ آنلاین انجام نشد: ", "Online translation failed: ") + (e.message ?: AppLang.t("خطای نامشخص", "Unknown error")),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                btn.isEnabled = true
                btn.text = AppLang.t("ترجمهٔ آنلاین تقریبی (هوش مصنوعی)", "Approximate online translation (AI)")
            }
        }
    }

    /** نتیجهٔ آنلاین فقط برای همان متنی که ترجمه شده دیده می‌شود و طبق گزینهٔ فارسی/انگلیسی/هر دو فیلتر می‌شود. */
    private fun renderOnlineResult() {
        val box = liveOnlineBox ?: return
        val tv = liveOnlineText ?: return
        val r = liveOnlineResult
        if (r == null || liveOnlineFor != lastResult) {
            box.visibility = View.GONE
            return
        }
        val parts = ArrayList<String>()
        if (liveLang != 2) parts.add(AppLang.t("فارسی: ", "Persian: ") + r.persian.ifBlank { "—" })
        if (liveLang != 1) parts.add("English: " + r.english.ifBlank { "—" })
        val conf = when (r.confidence) {
            "high" -> AppLang.t("زیاد", "High")
            "medium" -> AppLang.t("متوسط", "Medium")
            "low" -> AppLang.t("کم", "Low")
            else -> ""
        }
        if (conf.isNotEmpty()) parts.add(AppLang.t("اطمینان مدل (خودگزارش): $conf", "Model confidence (self-reported): $conf"))
        tv.text = parts.joinToString("\n\n")
        box.visibility = View.VISIBLE
    }

    private fun updateLiveButtonStyle() {
        val b = live?.button ?: return
        if (liveOn) {
            b.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2E7D32"))
            b.setTextColor(Color.WHITE)
            b.text = AppLang.t("ترجمه زنده ✓", "Live translation ✓")
        } else {
            b.backgroundTintList = liveDefaultTint
            liveDefaultTextColors?.let { b.setTextColor(it) }
            b.text = AppLang.t("ترجمه زنده", "Live translation")
        }
    }

    /** کادر ترجمهٔ زنده را با آخرین نتیجهٔ تبدیل به‌روز می‌کند (فقط وقتی باز باشد کار می‌کند). */
    private fun updateLivePanel() {
        val v = live ?: return
        updateLiveButtonStyle()
        v.panel.visibility = if (liveOn) View.VISIBLE else View.GONE
        if (!liveOn) {
            liveJob?.cancel()
            return
        }

        // ۱) متن تبدیل‌شده با فونت اپلیکیشن (همان چیزی که در کادر بالا دیده می‌شود)
        val script = currentScript()
        val sync = syncActive(script)
        val shown = if (sync) IraniSync.toSync(lastResult) else lastResult
        v.converted.typeface = if (sync) (baseFace ?: typeface) else typeface
        v.converted.text = if (sync || script == AncientScript.IRANI) {
            AncientGlyphs.styleAll(this, shown)
        } else {
            AncientGlyphs.style(this, shown) { cp -> selectedCoverage?.contains(cp) ?: true }
        }
        v.converted.textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        renderOnlineResult()

        // ۲) تشخیص خط و زبان + ترجمهٔ فارسی/انگلیسی (فونت پیش‌فرض گوشی)
        liveJob?.cancel()
        if (lastResult.isBlank()) {
            v.info.text = AppLang.t("برای ترجمه، متنی بنویسید.", "Write some text to translate.")
            v.fa.text = ""
            v.en.text = ""
            v.note.text = ""
            hwHolder?.let { it.removeAllViews(); it.visibility = View.GONE }
            return
        }
        if (v.info.text.isNullOrEmpty()) v.info.text = AppLang.t("در حال تشخیص و ترجمه…", "Detecting and translating…")
        val text = lastResult
        val source = if (directResult == null) input.text.toString() else null
        liveJob = lifecycleScope.launch {
            delay(250)   // تا پایان تایپ صبر می‌کنیم تا دیتابیس بی‌دلیل پرسیده نشود
            val result = LiveTranslator.translate(this@ScriptConverterActivity, text, source, script)
            showLiveResult(result)
        }
    }

    private var hwHolder: LinearLayout? = null

    /** دست‌خط واژه (اگر کاربر یا دیگران ثبت کرده‌اند) زیر کادر ترجمهٔ انگلیسی، همراه توضیح. */
    private fun showHandwritingUnderTranslation(v: LiveViews) {
        if (hwHolder == null) {
            val parent = v.enBox.parent as? LinearLayout ?: return
            hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = (8 * resources.displayMetrics.density).toInt()
            parent.addView(hwHolder, parent.indexOfChild(v.enBox) + 1, lp)
        }
        val holder = hwHolder ?: return
        com.example.persianfontkeyboard.handwriting.HandwritingUi.fillText(
            this, holder, listOf(lastResult, input.text.toString()),
            com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.TRANSLATION,
            120,
            AppLang.t("دست‌خط ثبت‌شدهٔ این واژه؛ به‌صورت شکل برداری (نه عکس) ذخیره شده است. برای دیدن نوشتن زنده، آن را لمس کنید.", "The saved handwriting of this word; it is stored as a vector shape (not a photo). Tap it to see the live writing.")
        )
    }

    private fun showLiveResult(r: LiveTranslator.Result) {
        val v = live ?: return
        val d = r.detection
        val how = when {
            d.auto -> AppLang.t("(تشخیص خودکار)", "(automatic detection)")
            d.script == AncientScript.BOOK_PAHLAVI || d.script == AncientScript.IRANI ->
                AppLang.t("(این دبیره یونی‌کد اختصاصی ندارد؛ بر پایهٔ دبیرهٔ مقصد و دیکشنری‌های برنامه)", "(this script has no dedicated Unicode; based on the target script and the app's dictionaries)")
            else -> AppLang.t("(بر پایهٔ دبیرهٔ مقصد انتخاب‌شده)", "(based on the chosen target script)")
        }
        v.info.text = AppLang.t("خط: ${d.script.displayTitle} $how\nزبان: ${d.languageName}", "Script: ${d.script.displayTitle} $how\nLanguage: ${d.languageName}")
        v.fa.text = r.persian
        v.en.text = r.english
        showHandwritingUnderTranslation(v)
        v.note.text = when {
            r.error != null -> AppLang.t("ترجمه انجام نشد: ${r.error}", "Translation failed: ${r.error}")
            r.total == 0 -> ""
            r.found == 0 ->
                AppLang.t("هیچ‌یک از واژه‌ها در دیکشنری‌های برنامه پیدا نشد؛ آوانویسی آن‌ها داخل ‹ › آمده است. ", "None of the words were found in the app's dictionaries; their transcription is shown inside ‹ ›. ") +
                    AppLang.t("با «ثبت این واژه در فرهنگ واژگان» می‌توانید واژه را اضافه کنید.", "With “Add this word to the dictionary” you can add the word.")
            else ->
                AppLang.t("${r.found} از ${r.total} واژه در فرهنگ واژگان پیدا شد. ترجمه واژه‌به‌واژه و از روی دیکشنری‌های ", "${r.found} of ${r.total} words were found in the dictionary. The translation is word by word and from the app's dictionaries ") +
                    AppLang.t("برنامه است (برای این زبان‌های باستانی مترجم ماشینی وجود ندارد)؛ واژه‌های نایافته به‌صورت ", "(there is no machine translator for these ancient languages); words not found are shown as ") +
                    AppLang.t("آوانویسی داخل ‹ › آمده‌اند.", "transcription inside ‹ ›.")
        }
    }

    private fun applyFilterButtonStyle() {
        if (filterSource) {
            filterButton.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2E7D32"))
            filterButton.setTextColor(Color.WHITE)
            filterButton.text = AppLang.t("فیلتر متن اولیه ✓", "Source text filter ✓")
        } else {
            filterButton.backgroundTintList = filterDefaultTint
            filterDefaultTextColors?.let { filterButton.setTextColor(it) }
            filterButton.text = AppLang.t("فیلتر متن اولیه", "Source text filter")
        }
    }

    private fun showCommonWords() {
        CommonWordsDialog(
            activity = this,
            script = currentScript(),
            typeface = typeface,
            covers = { cp -> selectedCoverage?.contains(cp) ?: true },
            onInsert = { word -> insertWord(word) }
        ).show()
    }

    /** واژه را در جای مکان‌نما درج می‌کند و در صورت نیاز یک فاصله‌ی جداکننده می‌گذارد. */
    private fun insertWord(word: String) {
        val pos = input.selectionStart.coerceAtLeast(0).coerceAtMost(input.length())
        val before = if (pos > 0) input.text[pos - 1] else ' '
        replaceSelection(if (before.isWhitespace()) word else " $word")
    }

    private fun shareResultText() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shownText())
        }
        startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری متن", "Share text")))
    }

    private fun copyResult() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        val clip = ClipData.newPlainText("dabireh", shownText())
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        Toast.makeText(this, AppLang.t("نتیجه کپی شد", "Result copied"), Toast.LENGTH_SHORT).show()
    }

    private fun insertIntoEditor() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_TEXT, shownText()))
        finish()
    }

    /** نتیجهٔ تبدیل (متن دبیرهٔ مقصد) را همراه با دبیرهٔ انتخاب‌شده به طراحی آزاد می‌فرستد. */
    private fun sendToFreeDesign() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, FreeDesignActivity::class.java)
                .putExtra(FreeDesignActivity.EXTRA_TEXT, shownText().take(2000))
                .putExtra(FreeDesignActivity.EXTRA_SCRIPT, currentScript().name)
        )
    }

    // ---------------------------------------------------------------------------------
    // تبدیل معکوس
    // ---------------------------------------------------------------------------------

    /**
     * متن دبیره‌ی باستانی را (پیش‌فرض: همان «نتیجه») به آوانویسی لاتین و فارسی برمی‌گرداند.
     * می‌شود هر متن دبیره‌ی دیگری را هم در کادر چسباند. نشانه‌های چندخوانشی در حالت
     * «همهٔ خوانش‌ها» به‌شکل (a/b) دیده می‌شوند.
     */
    private fun showReverseDialog() {
        val script = currentScript()
        val pad = (14 * resources.displayMetrics.density).toInt()
        val gap = (8 * resources.displayMetrics.density).toInt()
        val glyphFace = AncientGlyphs.baseTypeface(this) ?: typeface

        fun title(text: String) = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            textDirection = AppLang.textDirection
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(title(AppLang.t("متن دبیره (${script.displayTitle})", "Script text (${script.displayTitle})")))
        val src = EditText(this).apply {
            typeface = glyphFace
            textSize = 20f
            minLines = 2
            gravity = Gravity.TOP
            textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            hint = AppLang.t("متن دبیره را اینجا بچسبانید", "Paste the script text here")
            setText(lastResult)
        }
        root.addView(src, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val allBox = CheckBox(this).apply { text = AppLang.t("نمایش همهٔ خوانش‌ها (برای نشانه‌های چندخوانشی)", "Show all readings (for multi-reading signs)") }
        root.addView(allBox)

        root.addView(title(AppLang.t("آوانویسی لاتین", "Latin transcription")).apply { setPadding(0, gap, 0, 0) })
        val latinOut = TextView(this).apply {
            textSize = 16f
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_LTR
        }
        root.addView(latinOut)

        root.addView(title(AppLang.t("آوانویسی فارسی", "Persian transcription")).apply { setPadding(0, gap, 0, 0) })
        val persianOut = TextView(this).apply {
            textSize = 16f
            setTextIsSelectable(true)
            textDirection = AppLang.textDirection
        }
        root.addView(persianOut)

        // دبیره ایرانی: با فونت پیش‌فرض اپلیکیشن (همان فونت کادر بالا) کشیده می‌شود
        root.addView(title(AppLang.t("دبیره ایرانی", "Iranian script")).apply { setPadding(0, gap, 0, 0) })
        val iraniOut = TextView(this).apply {
            typeface = glyphFace
            textSize = 20f
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_LTR
        }
        root.addView(iraniOut)
        val copyIraniBtn = Button(this).apply {
            text = AppLang.t("کپی دبیره ایرانی", "Copy Iranian script")
            textSize = 11f
            minHeight = 0
        }
        root.addView(copyIraniBtn)

        val infoOut = TextView(this).apply {
            textSize = 11.5f
            setPadding(0, gap, 0, 0)
            textDirection = AppLang.textDirection
        }
        root.addView(infoOut)

        var latest = ScriptReverse.Result("", "", "", "", 0, false)
        fun refresh() {
            latest = ScriptReverse.reverse(src.text.toString(), script)
            latinOut.text = if (allBox.isChecked) latest.latinAll else latest.latin
            persianOut.text = if (allBox.isChecked) latest.persianAll else latest.persian
            iraniOut.text = latest.irani
            infoOut.text = buildString {
                append(AppLang.t("آوانویسی تقریبی است و املای تاریخی واژه را تضمین نمی‌کند.", "Transcription is approximate and doesn't guarantee the word's historical spelling."))
                if (latest.ambiguous && !allBox.isChecked) append(AppLang.t("\nبعضی نشانه‌ها چند خوانش دارند؛ «همهٔ خوانش‌ها» را روشن کنید.", "\nSome signs have several readings; turn on “All readings”."))
                if (latest.unknown > 0) append(AppLang.t("\n${latest.unknown} نشانه شناخته نشد و با «؟» آمده است.", "\n${latest.unknown} signs weren't recognized and are shown with “?”."))
            }
        }
        src.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        allBox.setOnCheckedChangeListener { _, _ -> refresh() }
        refresh()

        fun copy(text: String, what: String) {
            if (text.isBlank()) {
                Toast.makeText(this, AppLang.t("چیزی برای کپی نیست", "There is nothing to copy"), Toast.LENGTH_SHORT).show()
                return
            }
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("dabireh", text))
            Toast.makeText(this, AppLang.t("$what کپی شد", "$what copied"), Toast.LENGTH_SHORT).show()
        }

        copyIraniBtn.setOnClickListener { copy(latest.irani, AppLang.t("متن دبیره ایرانی", "Iranian script text")) }

        val scroll = ScrollView(this)
        scroll.addView(root)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تبدیل معکوس", "Reverse conversion"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("کپی لاتین", "Copy Latin"), null)
            .setNeutralButton(AppLang.t("کپی فارسی", "Copy Persian"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
            .also { dialog ->
                dialog.setOnShowListener {
                    // دکمه‌ها دیالوگ را نمی‌بندند تا بشود هر دو را کپی کرد
                    dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                        copy(if (allBox.isChecked) latest.latinAll else latest.latin, AppLang.t("آوانویسی لاتین", "Latin transcription"))
                    }
                    dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                        copy(if (allBox.isChecked) latest.persianAll else latest.persian, AppLang.t("آوانویسی فارسی", "Persian transcription"))
                    }

                }
            }
            .showPersian()
    }

    // ---------------------------------------------------------------------------------
    // کارت (اسم، تبریک، دعوت‌نامه، پس‌زمینه) با خروجی PNG / PDF / SVG
    // ---------------------------------------------------------------------------------

    private fun chooseNameCardStyle() {
        val persianName = input.text.toString().trim()
        if (lastResult.isBlank() || (persianName.isEmpty() && directResult == null)) {
            Toast.makeText(this, AppLang.t("ابتدا نام را بنویسید", "First write the name"), Toast.LENGTH_SHORT).show()
            return
        }

        val templates = NameCardRenderer.Template.values()
        val styles = NameCardRenderer.Style.values()
        val formats = NameCardRenderer.Format.values()
        val pad = (14 * resources.displayMetrics.density).toInt()
        val gap = (6 * resources.displayMetrics.density).toInt()

        fun spinnerOf(items: List<String>): Spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@ScriptConverterActivity, android.R.layout.simple_spinner_item, items)
                .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }
        fun title(text: String) = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            textDirection = AppLang.textDirection
            setPadding(0, gap * 2, 0, 0)
        }

        val templateSpinner = spinnerOf(templates.map { it.title })
        val styleSpinner = spinnerOf(styles.map { it.title })
        val formatSpinner = spinnerOf(formats.map { it.title })
        val messageTitle = title(AppLang.t("متن پیام (اختیاری)", "Message text (optional)"))
        val messageInput = EditText(this).apply {
            textDirection = AppLang.textDirection
            textSize = 14f
            minLines = 2
            gravity = Gravity.TOP
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val stickerNote = TextView(this).apply {
            text = AppLang.t("سبک استیکر همیشه تصویر WebP شفاف ۵۱۲×۵۱۲ می‌سازد؛ قالب و فرمت را نادیده می‌گیرد.", "The sticker style always makes a transparent 512×512 WebP image; it ignores the template and format.")
            textSize = 11.5f
            textDirection = AppLang.textDirection
            setPadding(0, gap * 2, 0, 0)
            visibility = View.GONE
        }

        fun refreshVisibility() {
            val t = templates[templateSpinner.selectedItemPosition.coerceAtLeast(0)]
            val sticker = styles[styleSpinner.selectedItemPosition.coerceAtLeast(0)].transparent
            val hasMessage = t.defaultMessage != null && !sticker
            messageTitle.visibility = if (hasMessage) View.VISIBLE else View.GONE
            messageInput.visibility = if (hasMessage) View.VISIBLE else View.GONE
            stickerNote.visibility = if (sticker) View.VISIBLE else View.GONE
            templateSpinner.isEnabled = !sticker
            formatSpinner.isEnabled = !sticker
        }
        templateSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                messageInput.setText(templates[position].defaultMessage.orEmpty())
                refreshVisibility()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        styleSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = refreshVisibility()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(title(AppLang.t("قالب", "Template")).apply { setPadding(0, 0, 0, 0) })
            addView(templateSpinner)
            addView(title(AppLang.t("سبک رنگ", "Color style")))
            addView(styleSpinner)
            addView(title(AppLang.t("فرمت خروجی", "Output format")))
            addView(formatSpinner)
            addView(messageTitle)
            addView(messageInput)
            addView(stickerNote)
        }
        refreshVisibility()

        val scroll = ScrollView(this)
        scroll.addView(root)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ساخت کارت", "Create card"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("ساخت", "Create")) { _, _ ->
                createNameCard(
                    style = styles[styleSpinner.selectedItemPosition.coerceAtLeast(0)],
                    persianName = persianName,
                    template = templates[templateSpinner.selectedItemPosition.coerceAtLeast(0)],
                    format = formats[formatSpinner.selectedItemPosition.coerceAtLeast(0)],
                    message = messageInput.text.toString().trim().take(200)
                )
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun createNameCard(
        style: NameCardRenderer.Style,
        persianName: String,
        template: NameCardRenderer.Template,
        format: NameCardRenderer.Format,
        message: String
    ) {
        try {
            val script = currentScript()
            val cardText = shownText()
            val cardTypeface = if (syncActive()) {
                baseFace ?: typeface
            } else {
                AncientGlyphs.typefaceFor(this, lastResult, typeface) { cp ->
                    selectedCoverage?.contains(cp) ?: true
                }
            }
            val name = persianName.take(60)
            // همان سایز فونت این صفحه، به نسبت عرض بوم
            val sizeFraction = converterTextSizeSp /
                resources.configuration.screenWidthDp.toFloat().coerceAtLeast(240f)

            if (style.transparent) {
                // استیکر واقعی: WebP شفاف ۵۱۲×۵۱۲
                val bitmap = NameCardRenderer.render(
                    scriptTitle = script.title, ancientText = cardText, persianName = name,
                    ancientTypeface = cardTypeface, style = style, rtl = script.rtl,
                    sizeFraction = sizeFraction, scriptOnly = filterSource
                )
                val file = StickerUtils.saveSticker(this, bitmap)
                bitmap.recycle()
                Toast.makeText(this, AppLang.t("استیکر WebP ذخیره شد و در «عکس‌های ذخیره‌شده» هست", "WebP sticker saved and is in “Saved images”"), Toast.LENGTH_LONG).show()
                com.example.persianfontkeyboard.print.PrintHelper.showShareOrPrint(this, file) { startActivity(StickerUtils.shareIntent(this, file)) }
                return
            }

            when (format) {
                NameCardRenderer.Format.PNG -> {
                    val bitmap = NameCardRenderer.render(
                        scriptTitle = script.title, ancientText = cardText, persianName = name,
                        ancientTypeface = cardTypeface, style = style, rtl = script.rtl,
                        sizeFraction = sizeFraction,
                        // با «فیلتر متن اولیه» نام فارسی/لاتین و عنوان از کارت حذف می‌شود
                        scriptOnly = filterSource, template = template, message = message
                    )
                    val file = uniqueFile("namecard", "png")
                    FileOutputStream(file).use { out ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bitmap.recycle()
                    Toast.makeText(this, AppLang.t("عکس ذخیره شد و در «عکس‌های ذخیره‌شده» هست", "Image saved and is in “Saved images”"), Toast.LENGTH_LONG).show()
                    share(file, "image/png")
                }
                NameCardRenderer.Format.PDF -> {
                    val file = uniqueFile("namecard", "pdf")
                    NameCardRenderer.renderPdf(
                        file, script.title, cardText, name, cardTypeface, style, script.rtl,
                        sizeFraction, filterSource, template, message
                    )
                    Toast.makeText(this, AppLang.t("پی‌دی‌اف ذخیره شد و در «پی‌دی‌اف‌های ذخیره‌شده» هست", "PDF saved and is in “Saved PDFs”"), Toast.LENGTH_LONG).show()
                    share(file, "application/pdf")
                }
                NameCardRenderer.Format.SVG -> {
                    val svg = NameCardRenderer.renderSvg(
                        script.title, cardText, name, cardTypeface, style, script.rtl,
                        sizeFraction, filterSource, template, message
                    )
                    val file = uniqueFile("namecard", "svg")
                    file.writeText(svg, Charsets.UTF_8)
                    Toast.makeText(this, AppLang.t("فایل SVG ذخیره شد", "SVG file saved"), Toast.LENGTH_LONG).show()
                    // SVG مستقیم چاپ نمی‌شود؛ برای چاپ، همان کارت با همین تنظیمات به تصویر تبدیل و چاپ می‌شود
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle(AppLang.t("«${file.name}» آماده است", "“${file.name}” is ready"))
                        .setItems(arrayOf(AppLang.t("اشتراک‌گذاری / ارسال", "Share / send"), AppLang.t("چاپ (تبدیل به تصویر)", "Print (convert to image)"))) { _, which ->
                            if (which == 0) {
                                share(file, "image/svg+xml")
                            } else {
                                try {
                                    val printBmp = NameCardRenderer.render(
                                        scriptTitle = script.title, ancientText = cardText, persianName = name,
                                        ancientTypeface = cardTypeface, style = style, rtl = script.rtl,
                                        sizeFraction = sizeFraction, scriptOnly = filterSource,
                                        template = template, message = message
                                    )
                                    com.example.persianfontkeyboard.print.PrintHelper.onPrintBitmapClicked(this, printBmp, AppLang.t("کارت نام", "Name card"))
                                } catch (e: Exception) {
                                    Toast.makeText(this, AppLang.t("آماده‌سازی چاپ ناموفق بود: ${e.message}", "Preparing the print failed: ${e.message}"), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showPersian()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("ساخت کارت ناموفق بود: ${e.message}", "Creating the card failed: ${e.message}"), Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------------------------
    // خروجی عکس / PDF / DOCX از متن دبیره (همان خروجی‌های ویرایشگر اصلی)
    // ---------------------------------------------------------------------------------

    /** همان فونتی که نتیجه با آن دیده می‌شود (مثل کارت اسم): اگر فونت انتخاب‌شده نشانه‌ای را نداشته باشد، فونت پایه. */
    private fun resultExportTypeface(): Typeface =
        if (syncActive()) {
            baseFace ?: typeface
        } else {
            AncientGlyphs.typefaceFor(this, lastResult, typeface) { cp -> selectedCoverage?.contains(cp) ?: true }
        }

    private fun resultExportSizePx(): Float = converterTextSizeSp * resources.displayMetrics.density

    /** متن قابل خروجی؛ اگر هنوز نتیجه‌ای نیست null (و پیام نشان داده می‌شود). */
    private fun resultExportText(): String? {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return null
        }
        return shownText()
    }

    private fun exportResultImage() {
        val text = resultExportText() ?: return
        TextExportDialogs.chooseBackground(this) { bg ->
            try {
                val file = uniqueFile("dabireh", "png")
                ExportUtils.exportTextToImage(
                    text, resultExportTypeface(), resultExportSizePx(), TextColorManager.getColor(this), file, bg, this
                )
                Toast.makeText(this, AppLang.t("عکس ذخیره شد:\n${file.absolutePath}", "Image saved:\n${file.absolutePath}"), Toast.LENGTH_LONG).show()
                share(file, "image/png")
            } catch (e: Exception) {
                Toast.makeText(this, AppLang.t("خطا در ساخت عکس: ${e.message}", "Error creating image: ${e.message}"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun exportResultPdf() {
        val text = resultExportText() ?: return
        TextExportDialogs.chooseBackground(this) { bg ->
            try {
                val file = uniqueFile("dabireh", "pdf")
                ExportUtils.exportTextToPdf(
                    this, text, resultExportTypeface(), resultExportSizePx(), TextColorManager.getColor(this), file, bg
                )
                Toast.makeText(this, AppLang.t("فایل PDF ذخیره شد:\n${file.absolutePath}", "PDF file saved:\n${file.absolutePath}"), Toast.LENGTH_LONG).show()
                share(file, "application/pdf")
            } catch (e: Exception) {
                Toast.makeText(this, AppLang.t("خطا در ساخت PDF: ${e.message}", "Error creating PDF: ${e.message}"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun exportResultDocx() {
        val text = resultExportText() ?: return
        TextExportDialogs.chooseDocxMode(
            this,
            onEditable = {
                try {
                    val file = uniqueFile("dabireh", "docx")
                    ExportUtils.exportTextToDocx(
                        text,
                        ExportUtils.fontFamilyOf(this, FontManager.getSelectedFontFile(this)),
                        converterTextSizeSp,
                        TextColorManager.getColor(this),
                        file
                    )
                    Toast.makeText(this, AppLang.t("فایل DOCX ذخیره شد:\n${file.absolutePath}", "DOCX file saved:\n${file.absolutePath}"), Toast.LENGTH_LONG).show()
                    share(file, DocxWriter.MIME)
                } catch (e: Exception) {
                    Toast.makeText(this, AppLang.t("خطا در ساخت DOCX: ${e.message}", "Error creating DOCX: ${e.message}"), Toast.LENGTH_LONG).show()
                }
            },
            onPicture = {
                TextExportDialogs.chooseBackground(this, "export_bg_docx") { bg ->
                    try {
                        val file = uniqueFile("dabireh", "docx")
                        ExportUtils.exportTextToDocxImages(
                            this, text, resultExportTypeface(), resultExportSizePx(), TextColorManager.getColor(this), file, bg
                        )
                        Toast.makeText(this, AppLang.t("فایل DOCX ذخیره شد:\n${file.absolutePath}", "DOCX file saved:\n${file.absolutePath}"), Toast.LENGTH_LONG).show()
                        share(file, DocxWriter.MIME)
                    } catch (e: Exception) {
                        Toast.makeText(this, AppLang.t("خطا در ساخت DOCX: ${e.message}", "Error creating DOCX: ${e.message}"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    // ---------------------------------------------------------------------------------
    // خروجی جدول (Excel / CSV / JSON / SQLite / PDF / Word) با خروجی‌گیرهای فرهنگ واژگان
    // ---------------------------------------------------------------------------------

    /** دکمهٔ «خروجی جدول» درست زیر ردیف دکمه‌های PDF / DOCX / عکس. */
    private fun addTableExportButton() {
        val docxBtn = findViewById<Button>(R.id.btnConverterExportDocx)
        val rowView = docxBtn.parent as? ViewGroup ?: return
        val column = rowView.parent as? LinearLayout ?: return
        val btn = Button(this).apply {
            text = AppLang.t("خروجی جدول: Excel، CSV، JSON، SQLite …", "Table export: Excel, CSV, JSON, SQLite …")
            textSize = 11f
            minHeight = 0
            isAllCaps = false
            setTextColor(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appAccent))
            ContextCompat.getDrawable(this@ScriptConverterActivity, R.drawable.ic_btn_xlsx)?.mutate()?.let { d ->
                DrawableCompat.setTint(d, ThemeManager.themeColor(this@ScriptConverterActivity, R.attr.appOnAccent))
                setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
                compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener { showTableExportDialog() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = (6 * resources.displayMetrics.density).toInt() }
        column.addView(btn, column.indexOfChild(rowView) + 1, lp)
    }

    /** نتیجهٔ تبدیل را واژه‌به‌واژه با متن ورودی جفت می‌کند؛ اگر شمار واژه‌ها برابر نبود، یک سطر برای کل متن. */
    private fun tableRows(): List<LearnConverterExport.Row> {
        val script = currentScript()
        val result = lastResult.trim()
        if (result.isEmpty()) return emptyList()
        val source = if (directResult != null) "" else input.text.toString().trim()
        val ws = Regex("\\s+")
        fun arabic(t: String) = t.any { it in '\u0600'..'\u06FF' }
        fun row(res: String, inp: String): LearnConverterExport.Row =
            if (script == AncientScript.IRANI) {
                LearnConverterExport.Row(
                    term = inp.ifBlank { res },
                    phonetic = if (inp.isNotBlank() && !arabic(inp)) inp else "",
                    farsi = "",
                    iranian = res,
                    script = script.title
                )
            } else {
                LearnConverterExport.Row(
                    term = res,
                    phonetic = if (inp.isNotBlank() && !arabic(inp)) inp else "",
                    farsi = if (arabic(inp)) inp else "",
                    script = script.title
                )
            }
        val rw = result.split(ws).filter { it.isNotEmpty() }
        val sw = source.split(ws).filter { it.isNotEmpty() }
        if (sw.isNotEmpty() && rw.size == sw.size) return rw.indices.map { row(rw[it], sw[it]) }
        val rl = result.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val sl = source.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (sl.isNotEmpty() && rl.size == sl.size) return rl.indices.map { row(rl[it], sl[it]) }
        return listOf(row(result, source))
    }

    private fun showTableExportDialog() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        val formats = LearnConverterExport.FORMATS
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("خروجی جدول (مثل فرهنگ واژگان)", "Table export (like the dictionary)"))
            .setItems(formats.map { LearnConverterExport.title(it) }.toTypedArray()) { _, which -> exportTable(formats[which]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun exportTable(format: ExportFormat) {
        val rows = tableRows()
        if (rows.isEmpty()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            try {
                val file = LearnConverterExport.write(this@ScriptConverterActivity, rows, format)
                Toast.makeText(
                    this@ScriptConverterActivity,
                    AppLang.t("${rows.size} واژه در فایل ${format.ext.uppercase()} ذخیره شد", "${rows.size} words were saved in the ${format.ext.uppercase()} file"),
                    Toast.LENGTH_LONG
                ).show()
                share(file, format.mime)
            } catch (e: Exception) {
                Toast.makeText(
                    this@ScriptConverterActivity,
                    AppLang.t("خروجی ساخته نشد: ${e.message}", "The export failed: ${e.message}"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun uniqueFile(prefix: String, extension: String): File {
        val dir = getExternalFilesDir(null) ?: filesDir
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        var file = File(dir, "${prefix}_$stamp.$extension")
        var counter = 1
        while (file.exists()) {
            file = File(dir, "${prefix}_${stamp}_$counter.$extension")
            counter++
        }
        return file
    }

    private fun share(file: File, mime: String) {
        if (mime == "application/pdf" || mime == "image/png") {
            com.example.persianfontkeyboard.print.PrintHelper.showShareOrPrint(this, file) { doShare(file, mime) }
        } else {
            doShare(file, mime)
        }
    }

    private fun doShare(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری", "Share")))
    }
}
