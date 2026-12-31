package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * جدول آموزشی دبیره‌ها: برای هر دبیره یک توضیح کوتاه تاریخی و سپس نشانه‌ها
 * همراه با معادل لاتین و فارسی. با لمس هر سطر، آن نشانه کپی می‌شود.
 */
class AlphabetTableActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SCRIPT_INDEX = "script_index"
        const val EXTRA_START_SEARCH = "start_search"

        /** از «ترجمه AR»، «عکس کتیبه» و «جستجو با عکس کتیبه»: متنِ خوانده‌شده و خط آن؛ در پنل «رندر خودکار» جدول گذاشته می‌شود. */
        const val EXTRA_RENDER_TEXT = "render_text"
        const val EXTRA_RENDER_SCRIPT = "render_script"

        /** قانون واکه‌ها در پارسی باستان؛ هم در صفحه و هم در PDF می‌آید. */
        val OLD_PERSIAN_RULES: String get() = AppLang.t("قانون واکه‌ها در پارسی باستان: a کوتاه معمولاً در نشانهٔ همخوان نهفته است؛ بنابراین k معمولاً ka خوانده می‌شود و برای ka نشانهٔ جداگانهٔ a نمی‌آید. واکه‌های مستقل a، i و u نشانه‌های جدا دارند. تنها برخی همخوان‌ها نشانه‌های ویژهٔ i یا u دارند (مانند di/du، ji، mi/mu، vi، ku، gu، tu، nu و ru). در بقیهٔ موارد، i یا u پس از همخوان با نشانهٔ واکهٔ جدا نوشته می‌شود. u واکه است و با v همخوان یکی نیست؛ w، e و o در این آوانویسی نشانهٔ مستقل پارسی باستان ندارند. این توضیح قاعده‌ای آموزشی است؛ املای واژه‌های تاریخی باید جداگانه بررسی شود. نکته اگر حرف 𐏃  پیش از حرف 𐎢 بکار برود حرف 𐏃 حذف می‌شود . برای حروف صامت که دارای حرف مصوت ویژه هستند ابتدا حرف را ساده بنویسید سپس مصوت رو بنویسید اگر پس از حرف مصوت بخواهید دوباره همان مصوت را بنویسید باید دوبار آن را بنویسید یا از حالت bar استفاده کنید. برای مثال برای نوشتن نام کوروش دو شکل کلی نوشتار دارد: kuuuruuush /kuūruūsh / kuuuruuuš /kuūruūš. حالت بار با تکرار مصوت های خط میخی پارسی باستان: ā=aa, ī=ii, ū=uu", "Vowel rule in Old Persian: a short a is usually inherent in the consonant sign; so k is usually read as ka and no separate sign for a comes with ka. The independent vowels a, i and u have separate signs. Only some consonants have special i or u signs (such as di/du, ji, mi/mu, vi, ku, gu, tu, nu and ru). In the other cases, i or u after a consonant is written with a separate vowel sign. u is a vowel and isn't the same as the consonant v; w, e and o have no independent Old Persian sign in this transcription. This explanation is a learning rule; the spelling of historical words must be checked separately. Note: if the letter 𐏃 comes before the letter 𐎢, the letter 𐏃 is dropped. For consonants that have a special vowel sign, first write the plain consonant and then the vowel; if after a vowel you want the same vowel again, write it twice or use the bar mode. For example, the name Cyrus has two general spellings: kuuuruuush / kuūruūsh / kuuuruuuš / kuūruūš. Bar mode repeats the vowels of Old Persian cuneiform: ā=aa, ī=ii, ū=uu")

        /** راهنمای پهلوی کتابی؛ هم در صفحه و هم در PDF می‌آید. */
        val BOOK_PAHLAVI_GUIDE: String get() = AppLang.t("راهنمای پهلوی کتابی: نشانه‌ها روی جای حرف‌های عبری (U+05C6 و U+05D0 تا U+05F2) و نشانه‌های ترکیبی عبری ساخته شده‌اند و چون این بلوک ذاتاً راست‌به‌چپ است، متن از راست به چپ نمایش داده می‌شود. نشانهٔ U+05C7 از آنِ خط عبری است و در این جدول نیست. ستون‌های «لاتین» و «فارسی» کاربرد حرف را نشان می‌دهند و ستون «توضیح» نام حرف و اینکه در تبدیل متن به کار می‌رود یا نه. تبدیل متن فقط از حرف‌های «✓ در تبدیل» استفاده می‌کند؛ از نشانه‌های هم‌شکل فقط نخستین به کار می‌رود. حرف‌های ساخته‌شده (بخش «حرف‌های ساخته‌شده»: ی، گ، خ، ژ، ذ، ه، ح، د، ج، ف) هر کدام از یک حرف + یک نشانه ساخته شده‌اند (د یک نویسهٔ یگانه است). در «تبدیل متن»، وقتی دبیرهٔ مقصد پهلوی کتابی است، گزینهٔ «استفاده از حروف ساخته‌شده» هست: اگر خاموش باشد (پیش‌فرض) این حروف با حرف هم‌ریخت اصلی‌شان نوشته می‌شوند (مثلاً گ و د و ج و ی با گیمل نو، خ و ه و ح با الف، ژ و ذ با زَین، ف با پِ)؛ اگر روشن باشد، همین حرف‌های ساخته‌شدهٔ جدول به‌جایشان می‌آید. در لاتین با گزینهٔ روشن: y/i = ی، g = گ، kh/x = خ، zh/ž = ژ، th/dh/ð = ذ، h = ه ح، d = د، j = ج، f = ف. حرف ساخته‌شدهٔ دستی (ק + מ) و نشانه‌های دستی در تبدیل خودکار نمی‌آیند و برای نمایش و تایپ دستی‌اند. در لاتین، نویسه‌های ' و ´ و ` معادل حرف ה (واو، U+05D4) هستند و در تبدیل متن به همین حرف می‌روند (پیش‌تر ' با الف نوشته می‌شد؛ برای الف از ʾ یا ’ استفاده کنید). با لمس هر سطر، همان نویسه یا دنبالهٔ نویسه‌ها کپی می‌شود (نشانه‌های دستی بدون دایرهٔ نقطه‌چین کپی می‌شوند). این دبیره دستورمند نیست؛ نشانه‌ها جدا از هم دیده می‌شوند و پیوستگی خودکار ندارند.", "Book Pahlavi guide: the signs are built on the places of Hebrew letters (U+05C6 and U+05D0 to U+05F2) and Hebrew combining marks, and because this block is inherently right-to-left, the text is shown right to left. The sign U+05C7 belongs to the Hebrew script and isn't in this table. The “Latin” and “Persian” columns show how the letter is used, and the “Description” column gives the letter's name and whether it's used in text conversion. Text conversion only uses the letters marked “✓ in conversion”; of look-alike signs only the first is used. The constructed letters (the “Constructed letters” section: ی، گ، خ، ژ، ذ، ه، ح، د، ج، ف) are each built from one letter + one mark (د is a single character). In “Convert text”, when the target script is Book Pahlavi, there's the option “Use constructed letters”: when it's off (default) these letters are written with their original homograph letter (for example گ and د and ج and ی with the new Gimel, خ and ه and ح with Alef, ژ and ذ with Zayin, ف with Pe); when it's on, the constructed letters of the table come in their place. In Latin with the option on: y/i = ی, g = گ, kh/x = خ, zh/ž = ژ, th/dh/ð = ذ, h = ه ح, d = د, j = ج, f = ف. The manually constructed letter (ק + מ) and manual signs don't appear in automatic conversion and are for display and manual typing. In Latin, the characters ' and ´ and ` are equivalent to the letter ה (Waw, U+05D4) and go to this letter in text conversion (previously ' was written with Alef; for Alef use ʾ or ’). Tapping any row copies that character or sequence of characters (manual signs are copied without the dotted circle). This script isn't a grammatical one; the signs are seen separately and have no automatic joining.")

        /** عنوان ستون معادل دبیره ایرانی در جدول دبیره‌های دیگر. */
        const val IRAN_COLUMN_TITLE = "دبیره ایرانی"

        val COMMON_BOTTOM_NOTE: String get() = AppLang.t("معادل فارسی تقریبی است و برای یادگیری و نمایش ساخته شده؛ آوانویسی دقیق تاریخی نیست. ستون «دبیره ایرانی» معادل هر نشانه را با دبیره ایرانی (فونت پیش‌فرض اپلیکیشن) نشان می‌دهد و در پارسی باستان و اوستایی برای هر نشانه فقط یک کاراکتر دارد. در این ستون ā برابر «آ» است (کاراکتر a دبیره ایرانی)؛ اما در تبدیل متن لاتین به دبیره ایرانی ā برابر اَ کشیده (@) است. با لمس هر سطر، نشانه کپی می‌شود.", "The Persian equivalent is approximate and made for learning and display; it isn't an exact historical transcription. The “Iranian script” column shows the equivalent of each sign in Iranian script (the app's default font) and has only one character per sign in Old Persian and Avestan. In this column ā equals “آ” (the a character of Iranian script); but in converting Latin text to Iranian script, ā equals long a (@). Tapping any row copies the sign.")
    }

    private lateinit var content: LinearLayout

    /** حرف‌های متنِ رندر (از سه بخش اسکن)؛ سطرهای همین حرف‌ها در جدول رنگی می‌شوند. */
    private val highlightLetters: Set<String> by lazy {
        com.example.persianfontkeyboard.glyphrender.GlyphClusters
            .split(com.example.persianfontkeyboard.glyphrender.GlyphClusters.clean(intent.getStringExtra(EXTRA_RENDER_TEXT).orEmpty()))
            .map { it.text }.toSet()
    }
    // فونت پایه‌ی همراه برنامه گلیف‌های Unicode دبیره‌های باستانی را دارد؛
    // فونت انتخابی کاربر ممکن است این محدوده‌ها را نداشته باشد.
    private var glyphTypeface: Typeface = Typeface.DEFAULT

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)

    /** رنگ متنی که کاربر با دکمه‌ی «رنگ متن» انتخاب کرده؛ روی همه‌ی متن‌های جدول اعمال می‌شود. */
    private fun userTextColor(): Int = TextColorManager.getColor(this)

    // ---------------------------------------------------------------------------------
    // اندازهٔ خودکار فونت: نوشتهٔ هر خانه باید کامل در خانه‌اش جا شود. پهنای هر ستون از پهنای جدول و وزن ستون
    // (وزن پایه × ضریبی که کاربر با «ستون‌ها» گذاشته) به‌دست می‌آید؛ پس با تغییر اندازهٔ ستون‌ها فونت هم دوباره تنظیم می‌شود.
    // ---------------------------------------------------------------------------------
    private val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    /** پهنای قابل استفادهٔ جدول (px)؛ پیش از اولین چیدمان از پهنای صفحه تخمین زده می‌شود. */
    private fun tableWidthPx(): Int {
        val w = if (::content.isInitialized && content.width > 0) {
            content.width - content.paddingLeft - content.paddingRight
        } else {
            resources.displayMetrics.widthPixels - dp(20)
        }
        return w.coerceAtLeast(dp(120))
    }

    /** پهنای جدولی که آخرین بار با آن ساخته شده؛ اگر پهنای واقعی فرق کند (چرخش، چندپنجره‌ای) جدول دوباره ساخته می‌شود. */
    private var builtTableWidth = 0

    /**
     * اندازهٔ فونت (sp) یک خانه: [base] اگر جا شود، وگرنه کوچک‌ترین اندازه‌ای که نوشته کامل در خانه جا شود.
     * @param share سهم پهنای این ستون از کل سطر (۰ تا ۱)
     */
    private fun fitCellSize(text: String, share: Float, base: Float, bold: Boolean, glyph: Boolean): Float {
        val avail = (tableWidthPx() * share - dp(8)) * 0.96f // ۴dp حاشیهٔ هر طرف + کمی ایمنی
        measurePaint.typeface = when {
            glyph -> glyphTypeface
            bold -> Typeface.DEFAULT_BOLD
            else -> Typeface.DEFAULT
        }
        val min = if (glyph) base * 0.5f else (base * 0.65f).coerceAtLeast(6.5f)
        val dm = resources.displayMetrics
        return TableFit.fitSize(text, avail, base, min, if (glyph) 2 else 4) { t, sp ->
            measurePaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
            measurePaint.measureText(t)
        }
    }

    private var shownScript: AncientScript? = null
    private var searchQuery = ""
    private lateinit var searchBox: android.widget.EditText

    override fun onResume() {
        super.onResume()
        // اگر رنگ متن عوض شده باشد، جدول دوباره با رنگ جدید ساخته می‌شود
        if (::content.isInitialized) refreshContent()
    }

    
    private var currentScript: AncientScript = AncientScript.OLD_PERSIAN

    private val glyphMatchLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult
            Toast.makeText(this, AppLang.t("در حال مقایسه با جدول حروف…", "Comparing with the letter table…"), Toast.LENGTH_SHORT).show()
            val tf = glyphTypeface
            val script = currentScript
            val appCtx = applicationContext
            Thread {
                val matches = GlyphPhotoMatcher.matchFromUri(
                    appCtx, uri, tf, script, topK = 6
                )
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    showGlyphMatches(matches)
                }
            }.start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        glyphTypeface = try {
            FontManager.createTypefaceOrNull(this, AncientGlyphs.BASE_FONT) ?: Typeface.DEFAULT
        } catch (_: Exception) {
            Typeface.DEFAULT
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }

        // نوار بالا: دکمهٔ بازگشت و عنوان ثابت‌اند؛ دکمه‌های کار (PDF، Word، Excel، CSV، …) چون زیاد شده‌اند
        // در یک نوار افقی اسکرول‌شونده‌اند و با کشیدن به چپ و راست دیده می‌شوند.
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        val back = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("جدول آموزشی دبیره‌ها", "Script learning table")
                MainMenuApply.keepColor(this)
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setSingleLine(true)
                setPadding(dp(8), 0, dp(8), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun action(label: String, desc: String?, bold: Boolean, onClick: () -> Unit) {
            actions.addView(
                TextView(this).apply {
                    text = label
                    MainMenuApply.keepColor(this)
                    setTextColor(color(R.attr.appToolbarText))
                    textSize = 11f
                    if (bold) setTypeface(Typeface.DEFAULT_BOLD)
                    setSingleLine(true)
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    if (desc != null) contentDescription = desc
                    setOnClickListener { onClick() }
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        action("PDF", AppLang.t("خروجی PDF از جدول این دبیره", "PDF output of this script's table"), true) { exportCurrentScriptPdf() }
        action("DOCX", AppLang.t("خروجی Word (docx) از جدول این دبیره", "Word (docx) output of this script's table"), true) {
            exportCurrentScriptFile(AlphabetTableExport.Format.DOCX)
        }
        action("XLSX", AppLang.t("خروجی Excel (xlsx) از جدول این دبیره", "Excel (xlsx) output of this script's table"), true) {
            exportCurrentScriptFile(AlphabetTableExport.Format.XLSX)
        }
        action("CSV", AppLang.t("خروجی CSV از جدول این دبیره", "CSV output of this script's table"), true) {
            exportCurrentScriptFile(AlphabetTableExport.Format.CSV)
        }
        action(AppLang.t("عکس→نویسه", "Photo→character"), null, false) {
            AlertDialog.Builder(this@AlphabetTableActivity)
                .setTitle(AppLang.t("تشخیص نویسه از عکس", "Recognize a character from a photo"))
                .setMessage(AppLang.t("عکس واضح از یک نویسه بگیرید یا از گالری انتخاب کنید. مقایسه با جدول دبیرهٔ فعلی انجام می‌شود (تشخیص تقریبی است).", "Take a clear photo of one character or choose it from the gallery. It's compared with the current script's table (recognition is approximate)."))
                .setPositiveButton(AppLang.t("انتخاب عکس", "Choose photo")) { _, _ ->
                    glyphMatchLauncher.launch("image/*")
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }
        action(AppLang.t("رندر حروف", "Render letters"), AppLang.t("شکل رندرشدهٔ خودکار همهٔ حروف این دبیره", "Automatically rendered shape of all letters of this script"), false) {
            val letters = ScriptConverter.alphabet(currentScript).filter { it.show == null }.map { it.text }.distinct().take(200)
            com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.showAllLetters(
                this@AlphabetTableActivity, com.example.persianfontkeyboard.glyphrender.RenderScript.of(currentScript), letters
            )
        }
        action(AppLang.t("تمرین حروف", "Practice letters"), AppLang.t("کشیدن حرف با انگشت و سنجش شباهت با رندر خودکار", "Draw a letter with your finger and measure its similarity to the automatic render"), false) {
            val letters = ScriptConverter.alphabet(currentScript).filter { it.show == null }.map { it.text }.distinct().take(200)
            if (letters.isNotEmpty()) com.example.persianfontkeyboard.glyphrender.GlyphPractice.show(
                this@AlphabetTableActivity, com.example.persianfontkeyboard.glyphrender.RenderScript.of(currentScript), letters.first(), letters
            )
        }
        action(AppLang.t("برگهٔ تمرین PDF", "PDF practice sheet"), AppLang.t("برگهٔ چاپی تمرین حروف با راهنمای کم‌رنگ‌شونده", "Printable letter practice sheet with a fading guide"), false) {
            com.example.persianfontkeyboard.glyphrender.PracticeSheetUi.show(this@AlphabetTableActivity, com.example.persianfontkeyboard.glyphrender.RenderScript.of(currentScript))
        }
        action(AppLang.t("مرور حروف", "Review letters"), AppLang.t("مرور فاصله‌دار حرف‌های ضعیف شما", "Spaced review of your weak letters"), false) {
            com.example.persianfontkeyboard.glyphrender.ReviewUi.start(this@AlphabetTableActivity)
        }
        action(AppLang.t("ستون‌ها", "Columns"), AppLang.t("تنظیم اندازهٔ ستون‌های جدول", "Adjust the table's column sizes"), true) { showColumnWidthDialog() }
        // فایل‌های PDF ذخیره‌شده (کتاب‌های ایمپورت‌شده و دانلودشده) در کتابخانهٔ برنامه
        action(AppLang.t("فایل‌های PDF", "PDF files"), AppLang.t("باز کردن فایل‌های PDF ذخیره‌شده", "Open saved PDF files"), true) {
            startActivity(
                com.example.persianfontkeyboard.library.presentation.LibraryActivity.intent(
                    this@AlphabetTableActivity
                )
            )
        }
        val actionsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            // لبهٔ محو‌شونده نشان می‌دهد که نوار به هر دو طرف (چپ و راست) اسکرول می‌شود
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(16))
            addView(actions, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        bar.addView(actionsScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // انتخاب دبیره
        val scripts = AncientScript.values()
        val spinner = Spinner(this)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, scripts.map { it.title })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val startIndex = intent.getIntExtra(EXTRA_SCRIPT_INDEX, 0).coerceIn(0, scripts.size - 1)
        spinner.setSelection(startIndex)
        val spinnerParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        spinnerParams.setMargins(dp(10), dp(8), dp(10), dp(4))
        root.addView(spinner, spinnerParams)

        // جست‌وجو در همهٔ دبیره‌ها (حرف لاتین یا فارسی، نام نشانه، یا خودِ نشانه) و واژگان
        searchBox = android.widget.EditText(this).apply {
            hint = AppLang.t("جست‌وجو در همهٔ دبیره‌ها: ش، sh، alef، یا خود نشانه", "Search all scripts: ش, sh, alef, or the sign itself")
            textDirection = AppLang.textDirection
            textSize = 13f
            setSingleLine(true)
            setTextColor(userTextColor())
            setHintTextColor(color(R.attr.appSecondaryText))
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(
            searchBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(10), 0, dp(10), dp(4)) }
        )

        // محتوای اسکرول‌شونده
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(16))
        }
        // اگر پهنای واقعی جدول با پهنای تخمینیِ هنگام ساخت فرق کرد، یک بار جدول با اندازهٔ درست ساخته می‌شود
        content.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            if (right - left > 0 && builtTableWidth != 0 && tableWidthPx() != builtTableWidth) {
                content.post { if (!isFinishing) refreshContent() }
            }
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.ALPHABET_TABLE)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentScript = scripts[position]
                showScript(scripts[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                searchQuery = s?.toString().orEmpty().trim()
                refreshContent()
            }
        })
        showScript(scripts[startIndex])
        if (intent.getBooleanExtra(EXTRA_START_SEARCH, false)) searchBox.requestFocus()
    }

    private fun refreshContent() {
        if (searchQuery.isNotEmpty()) showSearch(searchQuery) else shownScript?.let { showScript(it) }
    }

    private fun tokens(s: String): List<String> =
        s.lowercase().split(Regex("[\\s/،,()·]+")).filter { it.isNotEmpty() && it != "—" }

    /** آیا یک ردیف جدول با عبارت جست‌وجو می‌خواند؟ توکن دقیق، یا (برای عبارت‌های دوحرفی به بالا) شامل‌بودن. */
    private fun entryMatches(e: AlphaEntry, q: String): Boolean {
        val ql = q.lowercase()
        if (e.text == q || (q.length >= 1 && e.text.contains(q))) return true
        if (tokens(e.latin).contains(ql) || tokens(e.persian).contains(ql)) return true
        if (ql.length >= 2) {
            if (e.latin.lowercase().contains(ql) || e.persian.contains(q)) return true
            if (e.note.lowercase().contains(ql)) return true
        }
        return false
    }

    private fun showSearch(q: String) {
        content.removeAllViews()
        builtTableWidth = tableWidthPx()
        var total = 0
        for (script in AncientScript.values()) {
            val hits = ScriptConverter.alphabet(script).filter { it.show == null && entryMatches(it, q) }
            if (hits.isEmpty()) continue
            total += hits.size
            content.addView(
                TextView(this).apply {
                    text = script.title
                    setTextColor(userTextColor())
                    textSize = 12f
                    setTypeface(Typeface.DEFAULT_BOLD)
                    textDirection = AppLang.textDirection
                    setPadding(dp(8), dp(12), dp(8), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            for (e in hits) {
                content.addView(
                    buildRow(
                        e.display, e.latin, e.persian, e.note, header = false, cp = e.text,
                        iran = if (script == AncientScript.IRANI) e.text else IraniDabireh.equivalentForGlyph(script, e.text, e.latin)
                    )
                )
            }
        }

        // واژگان کاربردی که لاتین یا معنی‌شان با عبارت می‌خواند (حداکثر ۳۰ مورد)
        val words = ArrayList<CommonWord>()
        val ql = q.lowercase()
        if (ql.length >= 2) {
            for (script in AncientScript.values()) {
                for (w in CommonWords.forScript(script)) {
                    if (w.latin.lowercase().contains(ql) || (w.meaning.contains(q) || w.localMeaning.contains(q))) words.add(w)
                    if (words.size >= 30) break
                }
                if (words.size >= 30) break
            }
        }
        if (words.isNotEmpty()) {
            total += words.size
            content.addView(
                TextView(this).apply {
                    text = AppLang.t("واژگان کاربردی", "Useful words")
                    setTextColor(userTextColor())
                    textSize = 12f
                    setTypeface(Typeface.DEFAULT_BOLD)
                    textDirection = AppLang.textDirection
                    setPadding(dp(8), dp(12), dp(8), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            for (w in words) {
                val glyph = w.converted()
                content.addView(
                    buildRow(
                        glyph, w.latin, w.localMeaning, w.script.title, header = false, cp = glyph,
                        iran = IraniDabireh.equivalentFor(w.latin)
                    )
                )
            }
        }

        if (total == 0) {
            content.addView(
                TextView(this).apply {
                    text = AppLang.t("چیزی پیدا نشد. یک حرف (مثل ش یا sh)، نام نشانه (مثل alef) یا خود نشانه را امتحان کنید.", "Nothing found. Try a letter (like ش or sh), a sign name (like alef) or the sign itself.")
                    setTextColor(userTextColor())
                    textSize = 12.5f
                    textDirection = AppLang.textDirection
                    setPadding(dp(8), dp(16), dp(8), 0)
                }
            )
        }
        MainMenuApply.restyle(content, MenuTarget.ALPHABET_TABLE)
    }

    private fun showScript(script: AncientScript) {
        shownScript = script
        content.removeAllViews()
        builtTableWidth = tableWidthPx()

        // توضیح تاریخی
        content.addView(
            TextView(this).apply {
                text = script.history
                setTextColor(userTextColor())
                textSize = 12f
                setLineSpacing(0f, 1.25f)
                textDirection = AppLang.textDirection
                setPadding(dp(8), dp(8), dp(8), dp(10))
                setBackgroundColor(color(R.attr.appSurface))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // پنل رندر خودکار حروف (متن بنویسید یا از بخش‌های اسکن بیاید)
        val panelScript = com.example.persianfontkeyboard.glyphrender.RenderScript.byId(intent.getStringExtra(EXTRA_RENDER_SCRIPT))
            ?.takeIf { it.ancient == null || it.ancient == script }
            ?: com.example.persianfontkeyboard.glyphrender.RenderScript.of(script)
        content.addView(
            com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.tablePanel(this, panelScript, intent.getStringExtra(EXTRA_RENDER_TEXT).orEmpty()),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(6) }
        )

        if (script == AncientScript.IRANI) {
            addIraniTable()
            content.addView(
                TextView(this).apply {
                    text = IraniDabireh.BOTTOM_NOTE
                    setTextColor(userTextColor())
                    textSize = 10f
                    textDirection = AppLang.textDirection
                    setPadding(dp(8), dp(12), dp(8), 0)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            MainMenuApply.restyle(content, MenuTarget.ALPHABET_TABLE)
            return
        }

        // سرستون‌ها
        content.addView(
            buildRow(AppLang.t("نشانه", "Sign"), AppLang.t("لاتین", "Latin"), AppLang.t("فارسی (تقریبی)", "Persian (approx.)"), AppLang.t("توضیح", "Description"), header = true, cp = null, iran = IRAN_COLUMN_TITLE)
        )

        for (entry in ScriptConverter.alphabet(script)) {
            if (entry.section != null) {
                content.addView(
                    TextView(this).apply {
                        text = entry.section
                        setTextColor(userTextColor())
                        textSize = 12f
                        setTypeface(Typeface.DEFAULT_BOLD)
                        textDirection = AppLang.textDirection
                        setPadding(dp(8), dp(12), dp(8), dp(4))
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            content.addView(
                buildRow(
                    entry.display,
                    entry.latin,
                    entry.persian,
                    entry.note,
                    header = false,
                    cp = entry.text,
                    // ستون «دبیره ایرانی»: برای پارسی باستان و اوستایی از جدول صریح (یک کاراکتر برای هر نشانه)،
                    // برای بقیه خودکار از ستون لاتین و قواعد دبیره ایرانی ساخته می‌شود
                    iran = IraniDabireh.equivalentForGlyph(script, entry.text, entry.latin)
                )
            )
        }

        if (script == AncientScript.OLD_PERSIAN) {
            content.addView(
                TextView(this).apply {
                    text = OLD_PERSIAN_RULES
                    setTextColor(userTextColor())
                    textSize = 12f
                    setLineSpacing(0f, 1.2f)
                    textDirection = AppLang.textDirection
                    setPadding(dp(10), dp(12), dp(10), dp(10))
                    setBackgroundColor(color(R.attr.appSurface))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            )
        }

        if (script == AncientScript.BOOK_PAHLAVI) {
            content.addView(
                TextView(this).apply {
                    text = BOOK_PAHLAVI_GUIDE
                    setTextColor(userTextColor())
                    textSize = 12f
                    setLineSpacing(0f, 1.2f)
                    textDirection = AppLang.textDirection
                    setPadding(dp(10), dp(12), dp(10), dp(10))
                    setBackgroundColor(color(R.attr.appSurface))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            )
        }

        content.addView(
            TextView(this).apply {
                text = COMMON_BOTTOM_NOTE
                setTextColor(userTextColor())
                textSize = 10f
                textDirection = AppLang.textDirection
                setPadding(dp(8), dp(12), dp(8), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        MainMenuApply.restyle(content, MenuTarget.ALPHABET_TABLE)
    }

    // ---------------------------------------------------------------------------------
    // جدول دبیره ایرانی: کاراکتر | نمایشگر | معادل لاتین | معادل عربی | توضیح | نام کاراکتر (از چپ به راست)
    // ---------------------------------------------------------------------------------

    // ---------------------------------------------------------------------------------
    // اندازهٔ ستون‌ها: بر اساس «عنوان ستون» ذخیره می‌شود، نه شمارهٔ ستون؛ پس هر ستونی که بعداً به هر جدولی
    // (مثلاً «نمایشگر» در جدول دبیره‌های دیگر) اضافه شود، خودکار در همین پنجره می‌آید و اندازه‌اش اعمال می‌شود.
    // ---------------------------------------------------------------------------------
    private val colPrefs by lazy { getSharedPreferences("alphabet_table_cols", MODE_PRIVATE) }

    /** ضریب پهنای یک ستون (۰٫۴ تا ۳)؛ پیش‌فرض ۱. */
    private fun colMult(title: String): Float = colPrefs.getFloat("w|$title", 1f).coerceIn(0.4f, 3f)

    private val otherHeaders = listOf(AppLang.t("نشانه", "Sign"), IRAN_COLUMN_TITLE, AppLang.t("لاتین", "Latin"), AppLang.t("فارسی (تقریبی)", "Persian (approx.)"), AppLang.t("توضیح", "Description"))
    private val otherWeights = listOf(0.9f, 0.9f, 1.1f, 1.2f, 1.4f)

    /** عنوان ستون‌های جدولی که الان نشان داده می‌شود. */
    private fun currentHeaders(): List<String> =
        if (currentScript == AncientScript.IRANI) iraniHeaders else otherHeaders

    private fun showColumnWidthDialog() {
        val titles = currentHeaders()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        box.addView(TextView(this).apply {
            text = AppLang.t("پهنای هر ستون را جدا تنظیم کنید. اندازه‌ها برای همهٔ جدول‌ها و خروجی PDF اعمال و ذخیره می‌شود. اندازهٔ فونت هر ستون خودکار با پهنای آن تنظیم می‌شود تا نوشته‌ها کامل در خانه‌شان جا شوند.", "Set the width of each column separately. The sizes apply to all tables and PDF output and are saved. Each column's font size adjusts automatically to its width so the text fits fully in its cell.")
            textSize = 11f
        })
        for (title in titles) {
            val pct0 = (colMult(title) * 100).toInt()
            val label = TextView(this).apply {
                text = AppLang.t("$title: ${TehranTime.faDigits(pct0.toString())}٪", "$title: ${TehranTime.faDigits(pct0.toString())}%")
                textSize = 13f
                setPadding(0, dp(10), 0, dp(2))
            }
            val bar = SeekBar(this).apply {
                max = 260 // ۴۰٪ تا ۳۰۰٪
                progress = (pct0 - 40).coerceIn(0, 260)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        label.text = AppLang.t("$title: ${TehranTime.faDigits((p + 40).toString())}٪", "$title: ${TehranTime.faDigits((p + 40).toString())}%")
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        colPrefs.edit().putFloat("w|$title", ((sb?.progress ?: 60) + 40) / 100f).apply()
                        refreshContent()
                    }
                })
            }
            box.addView(label)
            box.addView(bar)
        }
        AlertDialog.Builder(this).setTitle(AppLang.t("اندازهٔ ستون‌ها", "Column sizes"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("تمام", "Done"), null)
            .setNeutralButton(AppLang.t("بازنشانی", "Reset")) { _, _ ->
                val e = colPrefs.edit()
                titles.forEach { e.remove("w|$it") }
                e.apply()
                refreshContent()
            }
            .showPersian()
    }

    private val iraniWeights = listOf(0.8f, 0.8f, 1.2f, 1.2f, 1.7f, 1.0f)
    private val iraniHeaders = listOf(AppLang.t("کاراکتر", "Character"), AppLang.t("نمایشگر", "Display"), AppLang.t("معادل لاتین", "Latin equivalent"), AppLang.t("معادل عربی", "Arabic equivalent"), AppLang.t("توضیح", "Description"), AppLang.t("نام کاراکتر", "Character name"))

    private fun addIraniTable() {
        content.addView(buildIraniRow(iraniHeaders, header = true, copy = null))
        for (e in IraniDabireh.entries) {
            if (e.section != null) {
                content.addView(
                    TextView(this).apply {
                        text = e.section
                        setTextColor(userTextColor())
                        textSize = 12f
                        setTypeface(Typeface.DEFAULT_BOLD)
                        textDirection = AppLang.textDirection
                        setPadding(dp(8), dp(12), dp(8), dp(4))
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            content.addView(
                buildIraniRow(
                    listOf(e.key, e.shownKey, e.latin, e.arabic, e.note, e.name),
                    header = false,
                    copy = e.key
                )
            )
        }
    }

    private fun buildIraniRow(cells: List<String>, header: Boolean, copy: String?): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(if (header) color(R.attr.appToolbar) else color(R.attr.appSurface))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        val textAttr = if (header) R.attr.appToolbarText else R.attr.appText
        val weights = cells.indices.map { iraniWeights[it] * colMult(iraniHeaders[it]) }
        val weightSum = weights.sum()
        for (idx in cells.indices) {
            // ستون ۰ (کاراکتر) با فونت پیش‌فرض اپلیکیشن؛ بقیه با فونت گوشی
            val glyph = !header && idx == 0
            val size = if (header) 10.5f else when (idx) {
                0 -> 26f
                1 -> 15f
                2 -> 13f
                3 -> 14f
                4 -> 10f
                else -> 11f
            }
            val attr = if (!header && idx == 4) R.attr.appSecondaryText else textAttr
            val tv = cell(cells[idx], weights[idx], size, header, glyph, attr, weightSum)
            if (!header) {
                tv.textDirection = if (idx <= 2) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
            }
            row.addView(tv)
        }
        if (!header && copy != null) {
            row.setOnClickListener {
                val clip = ClipData.newPlainText("dabireh", copy)
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                Toast.makeText(this, AppLang.t("کاراکتر کپی شد", "Character copied"), Toast.LENGTH_SHORT).show()
            }
        }
        return row
    }

    // ---------------------------------------------------------------------------------
    // خروجی PDF برای هر دبیره (همان ساختار صفحه؛ بدون کادر جست‌وجو)
    // ---------------------------------------------------------------------------------

    /**
     * ساختار جدول یک دبیره؛ منبع داده‌ی هر چهار خروجی (PDF، Word، Excel، CSV).
     * @param copyable اگر true ستون «نشانه» همان نویسه‌ای است که با لمس هر سطر کپی می‌شود (بدون دایرهٔ نقطه‌چینِ نمایشی)؛
     *   برای Excel و CSV که دادهٔ قابل استفادهٔ دوباره‌اند. PDF و Word خودِ نمایش صفحه را می‌آورند.
     */
    private fun buildPdfSpec(script: AncientScript, copyable: Boolean = false): TablePdfExporter.Spec {
        val rows = ArrayList<TablePdfExporter.Row>()
        val notes = ArrayList<CharSequence>()
        if (script == AncientScript.IRANI) {
            for (e in IraniDabireh.entries) {
                if (e.section != null) rows.add(TablePdfExporter.Row(e.section, null))
                rows.add(
                    TablePdfExporter.Row(
                        null,
                        listOf(e.key, e.shownKey, e.latin, e.arabic, e.note, e.name)
                    )
                )
            }
            notes.add(IraniDabireh.BOTTOM_NOTE)
            return TablePdfExporter.Spec(
                title = script.title,
                intro = script.history,
                headers = iraniHeaders,
                weights = iraniWeights.mapIndexed { i, w -> w * colMult(iraniHeaders[i]) },
                glyphColumns = setOf(0),
                ltrColumns = setOf(1, 2),
                rows = rows,
                notes = notes,
                footer = IraniDabireh.PDF_FOOTER
            )
        }
        for (entry in ScriptConverter.alphabet(script)) {
            if (entry.section != null) rows.add(TablePdfExporter.Row(entry.section, null))
            rows.add(
                TablePdfExporter.Row(
                    null,
                    listOf(if (copyable) entry.text else entry.display, IraniDabireh.equivalentForGlyph(script, entry.text, entry.latin), entry.latin, entry.persian, entry.note)
                )
            )
        }
        if (script == AncientScript.OLD_PERSIAN) notes.add(OLD_PERSIAN_RULES)
        if (script == AncientScript.BOOK_PAHLAVI) notes.add(BOOK_PAHLAVI_GUIDE)
        notes.add(COMMON_BOTTOM_NOTE)
        return TablePdfExporter.Spec(
            title = script.title,
            intro = script.history,
            headers = listOf(AppLang.t("نشانه", "Sign"), IRAN_COLUMN_TITLE, AppLang.t("لاتین", "Latin"), AppLang.t("فارسی (تقریبی)", "Persian (approx.)"), AppLang.t("توضیح", "Description")),
            weights = otherWeights.mapIndexed { i, w -> w * colMult(otherHeaders[i]) },
            // ستون‌های ۰ (نشانه) و ۱ (دبیره ایرانی) با فونت پیش‌فرض اپلیکیشن کشیده می‌شوند
            glyphColumns = setOf(0, 1),
            ltrColumns = setOf(2),
            rows = rows,
            notes = notes,
            footer = IraniDabireh.PDF_FOOTER
        )
    }

    private fun exportCurrentScriptPdf() {
        val script = currentScript
        val spec = buildPdfSpec(script)
        val appCtx = applicationContext
        val glyphTf = glyphTypeface
        val dir = getExternalFilesDir(null) ?: filesDir
        Toast.makeText(this, AppLang.t("در حال ساخت PDF…", "Creating the PDF…"), Toast.LENGTH_SHORT).show()
        Thread {
            try {
                if (!dir.exists()) dir.mkdirs()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(dir, "dabireh_${script.name.lowercase(Locale.US)}_$stamp.pdf")
                // نشانه‌های باستانی داخل متن (مثلاً در راهنمای پارسی باستان) با فونت پایهٔ برنامه کشیده می‌شوند
                TablePdfExporter.export(spec, glyphTf, file) { AncientGlyphs.style(appCtx, it) { false } }
                runOnUiThread { if (!isFinishing) com.example.persianfontkeyboard.print.PrintHelper.showShareOrPrint(this, file) { sharePdf(file) } }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing) Toast.makeText(this, AppLang.t("ساخت PDF ناموفق بود", "Creating the PDF failed"), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun sharePdf(file: File) =
        shareFile(file, "application/pdf", AppLang.t("ارسال یا ذخیره PDF", "Send or save PDF"))

    private fun shareFile(file: File, mime: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, chooserTitle))
    }

    /**
     * خروجی Word (docx)، Excel (xlsx) یا CSV از جدول دبیرهٔ فعلی؛ همان سرستون‌ها و ردیف‌های PDF
     * و همان ستون‌هایی که با «ستون‌ها» تنظیم شده‌اند. پس از ساخت، پنجرهٔ ارسال/ذخیره باز می‌شود.
     */
    private fun exportCurrentScriptFile(format: AlphabetTableExport.Format) {
        val script = currentScript
        // Word مثل PDF خودِ نمایش صفحه را می‌آورد؛ Excel و CSV دادهٔ قابل استفادهٔ دوباره‌اند (نویسهٔ کپی‌شدنی)
        val spec = buildPdfSpec(script, copyable = format != AlphabetTableExport.Format.DOCX)
        val rtl = AppLang.isRtl
        val sectionHeader = AppLang.t("بخش", "Section")
        val dir = getExternalFilesDir(null) ?: filesDir
        val label = when (format) {
            AlphabetTableExport.Format.DOCX -> "Word"
            AlphabetTableExport.Format.XLSX -> "Excel"
            AlphabetTableExport.Format.CSV -> "CSV"
        }
        Toast.makeText(this, AppLang.t("در حال ساخت فایل $label…", "Creating the $label file…"), Toast.LENGTH_SHORT).show()
        Thread {
            try {
                if (!dir.exists()) dir.mkdirs()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(dir, "dabireh_${script.name.lowercase(Locale.US)}_$stamp.${format.ext}")
                try {
                    file.outputStream().use { AlphabetTableExport.write(format, it, spec, rtl, sectionHeader) }
                } catch (e: Exception) {
                    file.delete() // فایل نیمه‌کاره نماند
                    throw e
                }
                runOnUiThread {
                    if (!isFinishing) {
                        shareFile(file, format.mime, AppLang.t("ارسال یا ذخیره فایل $label", "Send or save the $label file"))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing) {
                        Toast.makeText(this, AppLang.t("ساخت فایل $label ناموفق بود", "Creating the $label file failed"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }.start()
    }

    /**
     * @param size اندازهٔ دلخواه (sp)؛ اگر نوشته در خانه جا نشود خودکار کوچک‌تر می‌شود ([fitCellSize]).
     * @param rowWeightSum مجموع وزن ستون‌های همین سطر، برای حساب‌کردن پهنای این ستون
     */
    private fun cell(text: String, weight: Float, size: Float, bold: Boolean, useFont: Boolean, attr: Int, rowWeightSum: Float): TextView =
        TextView(this).apply {
            // نشانه‌های پهلوی کتابی که داخل متن توضیح آمده‌اند (مثل ק + מ) همیشه با فونت پیش‌فرض اپلیکیشن کشیده می‌شوند
            this.text = if (useFont) text else AncientGlyphs.style(this@AlphabetTableActivity, text) { false }
            if (attr == R.attr.appToolbarText) MainMenuApply.keepColor(this)
            // سرستون روی نوار تیره است و رنگ تم را نگه می‌دارد؛ بقیه‌ی سلول‌ها رنگ متن انتخاب‌شده را می‌گیرند
            setTextColor(if (attr == R.attr.appToolbarText) color(attr) else userTextColor())
            textSize = fitCellSize(text, weight / rowWeightSum, size, bold, useFont)
            gravity = Gravity.CENTER
            if (useFont) {
                setTypeface(glyphTypeface)
            } else if (bold) {
                setTypeface(Typeface.DEFAULT_BOLD)
            }
            textDirection = if (useFont) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }

    private fun buildRow(
        glyph: String,
        latin: String,
        persian: String,
        note: String,
        header: Boolean,
        cp: String?,
        iran: String? = null
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(
                if (header) color(R.attr.appToolbar)
                else if (cp != null && cp in highlightLetters) (color(R.attr.appAccent) and 0x00FFFFFF) or 0x55000000
                else color(R.attr.appSurface)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }

        val textAttr = if (header) R.attr.appToolbarText else R.attr.appText
        // وزن هر ستون = وزن پایه × ضریبی که کاربر برای «عنوان همان ستون» تنظیم کرده
        fun w(idx: Int) = otherWeights[idx] * colMult(otherHeaders[idx])
        // مجموع وزن ستون‌های همین سطر (ستون «دبیره ایرانی» همیشه نیست) برای حساب پهنای هر ستون
        val sum = w(0) + (if (iran != null) w(1) else 0f) + w(2) + w(3) + w(4)
        row.addView(cell(glyph, w(0), if (header) 11f else 28f, header, !header, textAttr, sum))
        // ستون «دبیره ایرانی»: متنِ ردیف‌ها با فونت پیش‌فرض اپلیکیشن کشیده می‌شود
        if (iran != null) {
            row.addView(cell(iran, w(1), if (header) 11f else 24f, header, !header, textAttr, sum))
        }
        row.addView(cell(latin, w(2), if (header) 11f else 14f, header, false, textAttr, sum))
        row.addView(cell(persian, w(3), if (header) 11f else 15f, header, false, textAttr, sum))
        row.addView(cell(note, w(4), if (header) 11f else 10f, header, false, if (header) textAttr else R.attr.appSecondaryText, sum))

        if (!header && cp != null) {
            row.setOnClickListener {
                val clip = ClipData.newPlainText("dabireh", cp)
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                Toast.makeText(this, AppLang.t("نشانه کپی شد", "Sign copied"), Toast.LENGTH_SHORT).show()
            }
        }
        return row
    }

    /**
     * نتیجهٔ «عکس→نویسه»: خودِ نویسه‌ها با فونت پیش‌فرض اپلیکیشن کشیده می‌شوند،
     * ولی معادل لاتین و فارسی (و درصد و نام دبیره) مثل پیش از این با فونت گوشی نشان داده می‌شوند.
     */
    private fun showGlyphMatches(matches: List<GlyphPhotoMatcher.Match>) {
        if (matches.isEmpty()) {
            Toast.makeText(this, AppLang.t("نتیجه‌ای پیدا نشد", "No result found"), Toast.LENGTH_SHORT).show()
            return
        }
        val appGlyphFont = glyphTypeface
        val adapter = object : ArrayAdapter<GlyphPhotoMatcher.Match>(
            this, android.R.layout.simple_list_item_1, matches
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val ctx = parent.context
                val m = getItem(position)!!
                val pct = (m.score * 100).toInt()

                val tv = android.util.TypedValue()
                ctx.theme.resolveAttribute(android.R.attr.textColorPrimary, tv, true)
                val primary = if (tv.resourceId != 0) androidx.core.content.ContextCompat.getColor(ctx, tv.resourceId) else tv.data
                ctx.theme.resolveAttribute(android.R.attr.textColorSecondary, tv, true)
                val secondary = if (tv.resourceId != 0) androidx.core.content.ContextCompat.getColor(ctx, tv.resourceId) else tv.data

                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }
                // نویسهٔ پیداشده: فونت پیش‌فرض اپلیکیشن
                row.addView(
                    TextView(ctx).apply {
                        text = m.entry.display
                        typeface = appGlyphFont
                        textSize = 28f
                        gravity = Gravity.CENTER
                        textDirection = View.TEXT_DIRECTION_LTR
                        setTextColor(primary)
                    },
                    LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT)
                )
                // معادل لاتین و فارسی: فونت گوشی
                val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                info.addView(
                    TextView(ctx).apply {
                        text = "${m.entry.latin} / ${m.entry.persian}"
                        typeface = Typeface.DEFAULT
                        textSize = 15f
                        textDirection = AppLang.textDirection
                        setTextColor(primary)
                    }
                )
                info.addView(
                    TextView(ctx).apply {
                        text = AppLang.t("(${pct}٪) — ${m.script.title}", "(${pct}%) — ${m.script.title}")
                        typeface = Typeface.DEFAULT
                        textSize = 11f
                        textDirection = AppLang.textDirection
                        setTextColor(secondary)
                    }
                )
                row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                return row
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نزدیک‌ترین نویسه‌ها", "Closest characters"))
            .setAdapter(adapter) { _, which ->
                val m = matches[which]
                val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("glyph", m.entry.text))
                Toast.makeText(this, AppLang.t("کپی شد: ${m.entry.display}", "Copied: ${m.entry.display}"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

}
