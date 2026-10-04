package com.example.persianfontkeyboard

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
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
    }

    private val scripts = AncientScript.values()

    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var note: TextView
    private lateinit var spinner: Spinner
    private lateinit var typeface: Typeface
    private lateinit var appKeyboard: CustomKeyboardView
    private lateinit var appKeyboardContainer: View
    private lateinit var appKeyboardButton: Button
    private lateinit var appKeyboardInfo: TextView
    private lateinit var appKeyboardScroll: android.widget.ScrollView
    private var appKeyboardVisible = false

    private var lastResult: String = ""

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

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_script_converter)

        typeface = loadTypeface()

        input = findViewById(R.id.converterInput)
        output = findViewById(R.id.converterOutput)
        note = findViewById(R.id.converterNote)
        spinner = findViewById(R.id.converterScript)
        appKeyboard = findViewById(R.id.converterAppKeyboard)
        appKeyboardContainer = findViewById(R.id.converterKeyboardContainer)
        appKeyboardButton = findViewById(R.id.btnConverterAppKeyboard)
        appKeyboardInfo = findViewById(R.id.converterKeyboardInfo)
        appKeyboardScroll = findViewById(R.id.converterKeyboardScroll)

        // ارتفاع صفحه‌محور: کیبورد فضای متناسبی می‌گیرد و همهٔ ردیف‌های Unicode اسکرول‌پذیر می‌مانند.
        appKeyboardScroll.layoutParams = appKeyboardScroll.layoutParams.apply {
            height = (resources.displayMetrics.heightPixels * 0.40f).toInt().coerceAtLeast(260)
        }

        output.typeface = typeface
        // کادر ورودی عمداً با فونت پیش‌فرض سیستم نمایش داده می‌شود؛ فقط «نتیجه» و کیبورد از فونت اپلیکیشن استفاده می‌کنند.
        input.typeface = Typeface.DEFAULT
        applyAppTextStyle()
        appKeyboard.setFontTypeface(typeface)
        appKeyboardContainer.visibility = View.GONE
        appKeyboardButton.setOnClickListener { toggleAppKeyboard() }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            scripts.map { it.title }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter

        // آخرین دبیره‌ی انتخاب‌شده و حالت فیلتر به خاطر سپرده می‌شوند
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        spinner.setSelection(prefs.getInt(KEY_LAST_SCRIPT, 0).coerceIn(0, scripts.size - 1))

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
                if (filterSource) "فیلتر روشن شد: در کارت فقط متن دبیره دیده می‌شود"
                else "فیلتر خاموش شد: نام فارسی/لاتین هم در کارت می‌آید",
                Toast.LENGTH_SHORT
            ).show()
        }
        findViewById<Button>(R.id.btnCommonWords).setOnClickListener { showCommonWords() }
        findViewById<Button>(R.id.btnConverterShare).setOnClickListener { shareResultText() }

        findViewById<Button>(R.id.btnConverterCopy).setOnClickListener { copyResult() }
        findViewById<Button>(R.id.btnConverterInsert).setOnClickListener { insertIntoEditor() }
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

        updateOutput()

        // آیتم منوی اصلی: متن ویرایشگر مستقیم بین «متن فارسی / لاتین» و «دبیره‌ی مقصد» پخش می‌شود
        if (intent.getBooleanExtra(EXTRA_AUTO_INSERT, false) && savedInstanceState == null) {
            insertEditorText()
        }
    }

    /** اندازه‌ی فونت و رنگ متن انتخاب‌شده در اپلیکیشن را روی نتیجه، ورودی و کیبورد اعمال می‌کند. */
    private fun applyAppTextStyle() {
        val color = TextColorManager.getColor(this)
        output.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TextSizeManager.get(this))
        output.setTextColor(color)
        input.setTextColor(color)
        appKeyboard.setCharacterTextColor(color)
    }

    override fun onResume() {
        super.onResume()
        if (::output.isInitialized) applyAppTextStyle()
    }

    private fun loadTypeface(): Typeface {
        val names = listOfNotNull(FontManager.getSelectedFontFile(this), FALLBACK_FONT)
        for (name in names) {
            try {
                return Typeface.createFromAsset(assets, "fonts/$name")
            } catch (_: Exception) {
                // فونت بعدی را امتحان می‌کنیم
            }
        }
        return Typeface.DEFAULT
    }


    private fun toggleAppKeyboard() {
        appKeyboardVisible = !appKeyboardVisible
        appKeyboardContainer.visibility = if (appKeyboardVisible) View.VISIBLE else View.GONE
        input.showSoftInputOnFocus = !appKeyboardVisible
        appKeyboardButton.text = if (appKeyboardVisible) "بستن کیبورد اپلیکیشن" else "استفاده از کیبورد اپلیکیشن"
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
        val fontFile = FontManager.getSelectedFontFile(this) ?: FALLBACK_FONT
        Thread {
            val blocks = try {
                val bytes = assets.open("fonts/$fontFile").use { it.readBytes() }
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
                        appKeyboardInfo.text = "خط: $scriptName (${scriptIndex + 1}/$totalScripts)" +
                            appKeyboard.currentScriptNote().let { if (it.isNotEmpty()) "\n$it" else "" }
                    }
                }
                if (blocks.isEmpty()) {
                    Toast.makeText(this, "حروف فونت انتخاب‌شده خوانده نشد؛ فونت برنامه را بررسی کنید", Toast.LENGTH_LONG).show()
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
        in 0x10B00..0x10B3F -> AncientScript.AVESTAN
        in 0x10B40..0x10B5F -> AncientScript.INSCR_PARTHIAN
        in 0x10B60..0x10B7F -> AncientScript.INSCR_PAHLAVI
        in 0x10B80..0x10BAF -> AncientScript.PSALTER_PAHLAVI
        in 0x10AC0..0x10AFF -> AncientScript.MANICHAEAN
        in 0x10840..0x1085F -> AncientScript.IMPERIAL_ARAMAIC
        in 0x0591..0x05C6, in 0x05D0..0x05F2, in 0xE000..0xE1DF, in 0x10BB0..0x10BDF -> AncientScript.BOOK_PAHLAVI
        else -> null
    }

    /**
     * درج متن ویرایشگر اصلی: آن را بین دو بخش پخش می‌کند.
     * هر واژه که نشانه‌ی باستانی داشته باشد به «نتیجه» (دبیره‌ی مقصد) می‌رود و دبیره‌ی مقصد
     * خودکار روی همان دبیره (مثلاً اوستایی) تنظیم می‌شود؛ بقیه‌ی واژه‌ها (فارسی/لاتین)
     * در جای مکان‌نما به کادر «متن فارسی / لاتین (انگلیسی)» درج می‌شوند.
     */
    private fun insertEditorText() {
        val source = intent.getStringExtra(EXTRA_EDITOR_TEXT).orEmpty()
        if (source.isBlank()) {
            Toast.makeText(this, "متنی در ویرایشگر اصلی نیست", Toast.LENGTH_SHORT).show()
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
                    "متن فارسی/لاتین به کادر ورودی و متن دبیره به «نتیجه» رفت"
                ancientLines.isNotEmpty() -> "متن دبیره در «نتیجه» درج شد"
                else -> "متن در کادر ورودی درج شد"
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

    private fun updateOutput() {
        val script = currentScript()
        lastResult = directResult ?: ScriptConverter.convert(input.text.toString(), script)

        output.text = AncientGlyphs.style(this, lastResult) { cp -> selectedCoverage?.contains(cp) ?: true }
        output.textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        output.gravity = if (script.rtl) Gravity.END or Gravity.TOP else Gravity.START or Gravity.TOP

        note.text = if (directResult != null) {
            "این متن دبیره مستقیم از ویرایشگر اصلی درج شده و تبدیل نشده است. برای تبدیل دوباره، در کادر ورودی بنویسید یا دبیره‌ی مقصد را عوض کنید."
        } else if (script == AncientScript.OLD_PERSIAN) {
             "فارسی و لاتین هر دو پشتیبانی می‌شوند. برای لاتین آوانویسی علمی بهتر است: a/i/u واکه‌اند؛ a کوتاه معمولاً در نشانهٔ همخوان نهفته است (k = ka). u واکه و v همخوان است. š/sh = ش، θ/th = ث، x/kh = خ، č/ch = چ. e و o واکهٔ مستقل پارسی باستان نیستند و در آوانویسی علمی معمولاً با i و u بازنمایی می‌شوند. املای انگلیسی مثل Cyrus دقیق نیست؛ kuūruūš یا kuūruūsh بنویسید. " +
             "یادتان باشد در پارسی باستان /h/ پیش از /u/ معمولاً نوشته نمی‌شود؛ یعنی به‌جای 𐏃𐎢 تنها 𐎢 می‌آید. این قاعده در فونت یا اپلیکیشن اعمال نشده است، پس برای راحتی در نوشتن نام‌هایتان، هنگام نوشتن واژگان پارسی باستان لازم است خودتان آن را اعمال کنید."
        } else if (script == AncientScript.BOOK_PAHLAVI) {
            "ورودی فارسی و لاتین هر دو حرف‌به‌حرف به پهلوی کتابی (از راست به چپ) تبدیل می‌شوند. دوحرفی‌های لاتین sh، kh، gh، zh و ch یک حرف حساب می‌شوند. e و E به حرف «هِ» (هزوارش)، x و kh به خ، q و gh به غیمِل، c به چ، i به ی و o و u و w و v و r و n به واو می‌روند. ه، ح و h حرف ساخته‌شده‌ی «الف با کامای پایین»، و گ، ج، ژ، خ، ف، ی، د حرف‌های ساخته‌شده‌ی خودشان را می‌گیرند. از حرف‌هایی که چند شکل یکسان دارند فقط نخستین به کار می‌رود و نشانه‌های غیررسمی و بی‌نام در تبدیل نمی‌آیند. نتیجه تقریبی و غیردستورمند است؛ جزئیات هر حرف در جدول آموزشی آمده."
        } else if (script.isPhonemic) {
            "فارسی و لاتین هر دو به آوا تبدیل می‌شوند. برای لاتین می‌توانید آوانویسی علمی اوستایی بنویسید (ā ī ū š ž č θ γ) یا حرف‌های ساده مثل ahura mazda. نتیجه تقریبی است، نه تصحیح تاریخی واژه‌ها."
        } else {
            "فارسی و لاتین هر دو حرف‌به‌حرف به این دبیره آبجدی برمی‌گردند. در لاتین sh=ش، kh=خ، gh=غ، zh=ژ، ch=چ، و واکه‌ها با ا/ی/و نوشته می‌شوند. نتیجه تقریبی است."
        }
    }

    private fun applyFilterButtonStyle() {
        if (filterSource) {
            filterButton.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2E7D32"))
            filterButton.setTextColor(Color.WHITE)
            filterButton.text = "فیلتر متن اولیه ✓"
        } else {
            filterButton.backgroundTintList = filterDefaultTint
            filterDefaultTextColors?.let { filterButton.setTextColor(it) }
            filterButton.text = "فیلتر متن اولیه"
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
            Toast.makeText(this, "ابتدا متنی بنویسید", Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, lastResult)
        }
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری متن"))
    }

    private fun copyResult() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, "ابتدا متنی بنویسید", Toast.LENGTH_SHORT).show()
            return
        }
        val clip = ClipData.newPlainText("dabireh", lastResult)
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        Toast.makeText(this, "نتیجه کپی شد", Toast.LENGTH_SHORT).show()
    }

    private fun insertIntoEditor() {
        if (lastResult.isBlank()) {
            Toast.makeText(this, "ابتدا متنی بنویسید", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_TEXT, lastResult))
        finish()
    }

    // ---------------------------------------------------------------------------------
    // کارت اسم
    // ---------------------------------------------------------------------------------

    private fun chooseNameCardStyle() {
        val persianName = input.text.toString().trim()
        if (lastResult.isBlank() || (persianName.isEmpty() && directResult == null)) {
            Toast.makeText(this, "ابتدا نام را بنویسید", Toast.LENGTH_SHORT).show()
            return
        }

        val styles = NameCardRenderer.Style.values()
        AlertDialog.Builder(this)
            .setTitle("سبک کارت")
            .setItems(styles.map { it.title }.toTypedArray()) { _, which ->
                createNameCard(styles[which], persianName)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun createNameCard(style: NameCardRenderer.Style, persianName: String) {
        try {
            val script = currentScript()
            val cardTypeface = AncientGlyphs.typefaceFor(this, lastResult, typeface) { cp ->
                selectedCoverage?.contains(cp) ?: true
            }
            val bitmap = NameCardRenderer.render(
                scriptTitle = script.title,
                ancientText = lastResult,
                persianName = persianName.take(60),
                ancientTypeface = cardTypeface,
                style = style,
                rtl = script.rtl,
                // همان اندازه‌ی فونت اپلیکیشن، به نسبت عرض بوم
                sizeFraction = TextSizeManager.widthFraction(this),
                // با «فیلتر متن اولیه» نام فارسی/لاتین و عنوان از کارت حذف می‌شود
                scriptOnly = filterSource
            )

            if (style.transparent) {
                // استیکر واقعی: WebP شفاف ۵۱۲×۵۱۲
                val file = StickerUtils.saveSticker(this, bitmap)
                bitmap.recycle()
                Toast.makeText(this, "استیکر WebP ذخیره شد و در «عکس‌های ذخیره‌شده» هست", Toast.LENGTH_LONG).show()
                startActivity(StickerUtils.shareIntent(this, file))
            } else {
                val file = uniqueFile("namecard")
                FileOutputStream(file).use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                }
                bitmap.recycle()

                Toast.makeText(this, "عکس ذخیره شد و در «عکس‌های ذخیره‌شده» هست", Toast.LENGTH_LONG).show()
                share(file)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "ساخت کارت ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun uniqueFile(prefix: String): File {
        val dir = getExternalFilesDir(null) ?: filesDir
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        var file = File(dir, "${prefix}_$stamp.png")
        var counter = 1
        while (file.exists()) {
            file = File(dir, "${prefix}_${stamp}_$counter.png")
            counter++
        }
        return file
    }

    private fun share(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری"))
    }
}
