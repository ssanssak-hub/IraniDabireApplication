package com.example.persianfontkeyboard.wordgame.learn

import com.example.persianfontkeyboard.physical.showPersian
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import com.example.persianfontkeyboard.dictionary.ExportFormat
import com.example.persianfontkeyboard.dictionary.SttDialog
import com.example.persianfontkeyboard.handwriting.HandwritingPad
import com.example.persianfontkeyboard.handwriting.HandwritingQuick
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.ui.ConfettiView
import com.example.persianfontkeyboard.wordgame.ui.GameStyle
import kotlinx.coroutines.launch

/** تکه‌ای از متن را با فونت دلخواه (فونت اپلیکیشن) می‌کشد؛ TypefaceSpan پیش از API 28 این امکان را ندارد. */
private class FontSpan(private val tf: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(p: TextPaint) { p.typeface = tf }
    override fun updateMeasureState(p: TextPaint) { p.typeface = tf }
}

/**
 * «آموزش دبیره ایرانی» داخل «بازی واژگان و آموزش دبیره ایرانی»:
 * گام‌های آموزشی pdf کتابخانه با پرسش، پاسخ به سبک بازی یا با نوشتن، و مبدل خط به خط.
 */
class IraniLearnActivity : AppCompatActivity() {

    companion object {
        /** مبدل خط به خط با این متن باز می‌شود (دستیار و گفت‌وگو). */
        const val EXTRA_CONVERTER_TEXT = "converter_text"
    }

    private enum class Screen { HOME, INTRO, QUIZ, RESULT, CONVERTER }

    private lateinit var st: GameStyle
    private lateinit var col: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var titleView: TextView
    private lateinit var kb: AppKeyboardAttach
    private lateinit var answerBox: EditText
    private lateinit var convBox: EditText
    private var appTf: Typeface = Typeface.DEFAULT

    private var screen = Screen.HOME
    private var lexicon: LearnLexicon = LearnLexicon.EMPTY
    private var stage: Stage? = null
    private var isPractice = false
    private var questions: List<Question> = emptyList()
    private var qi = 0
    private var correct = 0
    private var answered = false
    private var lastOk = false
    private var kbChoice = 0
    private var showTable = false
    /** شمار پاسخ‌های درستِ پیاپی در همین مرحله (برای جلوهٔ ویژه) */
    private var streak = 0
    private lateinit var confetti: ConfettiView
    private var countAnim: ValueAnimator? = null

    // مبدل
    private var convSource = 0
    private var updating = false
    private var convWatcher: TextWatcher? = null
    private var outD: TextView? = null
    private var outL: TextView? = null
    private var outP: TextView? = null
    private var convStatus: TextView? = null
    private var convAdvice: TextView? = null
    private var convRules: TextView? = null
    private var convChoices: LinearLayout? = null
    /** گزینش واژه‌های دوگانه فقط برای همین متن (شمارهٔ مورد ← گزینه). */
    private val picks = HashMap<Int, Int>()
    private var picksText = ""
    private var reportWords: List<Pair<String, String>> = emptyList()
    private var doubles: List<DabirehWords.Pick> = emptyList()

    private val importCsv = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        val parsed = text?.let { DabirehCsv.read(it) }
        parsed?.words?.forEach { LearnSettings.setException(this, it.first, it.second) }
        android.widget.Toast.makeText(this, if (parsed == null) "فایل خوانده نشد" else "${parsed.words.size} واژه وارد شد؛ ${parsed.skipped} سطر نادرست بود", android.widget.Toast.LENGTH_LONG).show()
        if (screen == Screen.CONVERTER) runConvert(false)
    }
    private val exportCsv = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)!!.use { it.write(("\uFEFF" + DabirehCsv.write(LearnSettings.exceptions(this))).toByteArray()) }
        }.isSuccess
        android.widget.Toast.makeText(this, if (ok) "ذخیره شد" else "ذخیره نشد", android.widget.Toast.LENGTH_SHORT).show()
    }
    private var exportStatus: TextView? = null
    private var convRows: List<LearnConverterExport.Row> = emptyList()

    // موتور تبدیل صدا به متن (همان SttDialog فرهنگ واژگان)؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = SttDialog(this)

    private fun dp(v: Int) = st.dp(v)

    override fun onDestroy() {
        countAnim?.cancel()
        super.onDestroy()
    }

    // ================================================================== ساخت صفحه
    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        st = GameStyle(this)
        appTf = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.background)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(st.color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        titleView = TextView(this).apply {
            text = AppLang.t("آموزش دبیره ایرانی", "Learn the Iranian script")
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), 0, dp(8), 0)
        }
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = AppLang.t("⚙ تنظیمات", "⚙ Settings")
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 12.5f
            minHeight = dp(44)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { showSettings() }
        })
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        scroll = ScrollView(this)
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        answerBox = makeEditor(false)
        convBox = makeEditor(true)
        // کیبورد اپلیکیشن + کیبورد گوشی؛ کاربر با دکمه‌های دوگانه یکی را برمی‌گزیند
        kb = AppKeyboardAttach(this, root, listOf(answerBox, convBox), suggestions = false)
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.WORD_GAME)
        // لایهٔ کاغذرنگی روی کل صفحه (لمس را مصرف نمی‌کند)
        confetti = ConfettiView(this)
        addContentView(confetti, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    Screen.HOME -> finish()
                    Screen.QUIZ, Screen.RESULT, Screen.INTRO -> if (stage != null && screen == Screen.QUIZ) showIntro(stage!!) else showHome()
                    Screen.CONVERTER -> showHome()
                }
            }
        })
        showHome()
        intent.getStringExtra(EXTRA_CONVERTER_TEXT)?.let {
            convSource = if (it.isBlank() || DabirehCore.isArabicScript(it)) 1 else 0
            updating = true
            convBox.setText(it)
            updating = false
            showConverter()
        }
    }

    override fun onResume() {
        super.onResume()
        // همگام‌سازی با فرهنگ واژگان: هر بار که صفحه باز می‌شود دوباره خوانده می‌شود
        lifecycleScope.launch {
            lexicon = LearnLexicon.load(this@IraniLearnActivity)
            if (screen == Screen.HOME) showHome()
        }
    }

    /** کادر نوشتن به سبک کادر ویرایشگر اصلی (بدون آیکون و نوار ابزار). */
    private fun makeEditor(multi: Boolean): EditText = EditText(this).apply {
        textSize = 22f
        setTextColor(st.text)
        background = st.roundBg(st.surface, st.secondary, 10)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        if (multi) {
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        } else {
            setSingleLine(true)
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
    }

    private fun detach(v: View) { (v.parent as? ViewGroup)?.removeView(v) }

    private fun clear(newScreen: Screen, title: String) {
        screen = newScreen
        titleView.text = title
        convWatcher?.let { convBox.removeTextChangedListener(it) }
        convWatcher = null
        countAnim?.cancel(); countAnim = null
        kb.closeAll()
        detach(answerBox); detach(convBox); detach(kb.selector())
        col.removeAllViews()
        scroll.post { scroll.scrollTo(0, 0) }
    }

    private fun add(v: View, top: Int = 0) = col.addView(v, st.lp(top))

    // ================================================================== نمایش متن آموزشی
    /**
     * متن را به SpannableStringBuilder می‌افزاید؛ هر «کلید دبیره» (حرف بزرگ لاتین مثل Z ، P ، G یا ^) میان متن
     * با فونت پیش‌فرض اپلیکیشن کشیده می‌شود و بقیهٔ متن با فونت پیش‌فرض گوشی می‌ماند. هر کلید جدا درون یک جزیرهٔ
     * چپ‌به‌راست قرار می‌گیرد تا در متن راست‌به‌چپ جابه‌جا یا برعکس نشود.
     */
    private fun appendKeyAware(sb: SpannableStringBuilder, text: String) {
        for (g in KeyText.split(text)) {
            if (!g.key) { sb.append(g.text); continue }
            sb.append('\u2066')
            val s0 = sb.length
            sb.append(g.text)
            sb.setSpan(FontSpan(appTf), s0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(1.25f), s0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append('\u2069')
        }
    }

    /** متن توضیح با کلیدهای دبیره به فونت اپلیکیشن (برای برچسب‌ها و راهنماها). */
    private fun styleKeys(text: String): CharSequence {
        if (!KeyText.hasKeys(text)) return text
        return SpannableStringBuilder().also { appendKeyAware(it, text) }
    }

    /** برچسب توضیحی که حرف‌های بزرگ لاتین (کلیدهای دبیره) در آن با فونت اپلیکیشن دیده می‌شوند. */
    private fun rich(text: String, sp: Float = 13f, bold: Boolean = false, center: Boolean = false, dim: Boolean = false): TextView =
        st.label(styleKeys(text), sp, bold, center, dim)

    private fun infoView(line: InfoLine): TextView {
        val rtl = line.pieces.firstOrNull()?.let { DabirehCore.isArabicScript(it.text) } ?: true
        val sb = SpannableStringBuilder()
        for (p in line.pieces) {
            if (p.dabireh) {
                // نمونهٔ دبیره: همیشه با فونت اپلیکیشن (در جزیرهٔ چپ‌به‌راست اگر متن راست‌به‌چپ است)
                val wrap = rtl && p.text.isNotBlank() && !DabirehCore.isArabicScript(p.text)
                if (wrap) sb.append('\u2066')
                val s0 = sb.length
                sb.append(p.text)
                sb.setSpan(FontSpan(appTf), s0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(1.35f), s0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (wrap) sb.append('\u2069')
            } else {
                // متن توضیح: فونت گوشی، جز کلیدهای دبیره (حرف بزرگ لاتین) که با فونت اپلیکیشن کشیده می‌شوند
                val wrap = rtl && p.text.isNotBlank() && !DabirehCore.isArabicScript(p.text)
                if (wrap) sb.append('\u2066')
                appendKeyAware(sb, p.text)
                if (wrap) sb.append('\u2069')
            }
        }
        return TextView(this).apply {
            text = sb
            textSize = 13.5f
            setTextColor(st.text)
            textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            if (!rtl) gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(0f, 1.25f)
            if (line.bold) setTypeface(Typeface.DEFAULT_BOLD)
        }
    }

    private fun dabirehText(text: String, sp: Float): TextView = TextView(this).apply {
        this.text = text
        textSize = sp
        typeface = appTf
        setTextColor(st.text)
        gravity = Gravity.CENTER
        textDirection = View.TEXT_DIRECTION_LTR
    }

    private fun phoneText(text: String, sp: Float, rtl: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = sp
        typeface = Typeface.DEFAULT
        setTextColor(st.text)
        gravity = Gravity.CENTER
        textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    }

    private fun wordRow(w: LearnWord): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        row.addView(dabirehText(w.keys, 20f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
        row.addView(phoneText(w.latin, 14f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(phoneText(w.fa, 15f, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun tableView(): View {
        val card = st.card()
        for (l in DabirehCore.letters) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setPadding(0, dp(2), 0, dp(2))
            }
            row.addView(phoneText("${l.num}", 13f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.6f))
            row.addView(dabirehText(l.key, 22f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(phoneText(l.shownArabic, 18f, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(phoneText(l.latin, 16f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)
        }
        return card
    }

    // ================================================================== صفحهٔ اصلی
    /** کارت‌های توضیحی (گام ۴ و ۵: واژه‌نامه و دبیره ایرانی) همیشه باز هستند و قفل مرحله‌ها روی آن‌ها اثر ندارد. */
    private fun stageUnlocked(i: Int): Boolean =
        LearnContent.stages[i].step >= 4 ||
            !LearnSettings.lockStages(this) || i == 0 || LearnSettings.passed(this, LearnContent.stages[i - 1].id)

    private fun showHome() {
        clear(Screen.HOME, AppLang.t("آموزش دبیره ایرانی", "Learn the Iranian script"))
        stage = null
        add(st.label(AppLang.t("آموزش دبیره ایرانی", "Learn the Iranian script"), 20f, bold = true))
        add(
            rich(
                "گام‌ها بر پایهٔ pdf کتابخانهٔ اپلیکیشن چیده شده‌اند و درون هر گام از آسان به سخت می‌روند. شکل واژه‌های دبیره ایرانی با فونت پیش‌فرض اپلیکیشن و لاتین و فارسی-عربی با فونت پیش‌فرض گوشی نشان داده می‌شود.",
                12.5f, dim = true
            ), 4
        )
        add(st.label(AppLang.t("فرهنگ واژگان: ${lexicon.size} واژهٔ دارای دبیره ایرانی همگام شد.", "Dictionary: ${lexicon.size} words with Iranian script synced."), 11.5f, dim = true), 4)
        add(st.button(AppLang.t("🔁 مبدل خط به خط (دبیره ایرانی ⇄ لاتین ⇄ فارسی-عربی)", "🔁 Script converter")) { showConverter() }, 10)

        var lastStep = 0
        val stages = LearnContent.stages
        stages.forEachIndexed { i, s ->
            if (s.step != lastStep) {
                if (lastStep == 1 && s.step == 3) addStep2Card()
                lastStep = s.step
                add(st.label(
                    when (s.step) {
                        1 -> LearnContent.STEP_TITLE_1
                        2 -> LearnContent.STEP_TITLE_2
                        3 -> LearnContent.STEP_TITLE_3
                        4 -> LearnContent.STEP_TITLE_4
                        else -> LearnContent.STEP_TITLE_5
                    },
                    14f, bold = true
                ), 18)
            }
            add(stageCard(s, stageUnlocked(i)), 8)
        }
        val due = DabirehLeitner.due(this)
        add(st.label("📦 جعبهٔ لایتنر", 14f, bold = true), 18)
        if (due.isEmpty()) add(st.label(
            if (DabirehLeitner.size(this) == 0) "واژه‌هایی که اشتباه پاسخ دهید این‌جا برای مرور می‌آیند."
            else "امروز واژه‌ای برای مرور نیست (${DabirehLeitner.size(this)} واژه در جعبه).", 12f, dim = true), 8)
        else add(st.button("مرور ${due.size} واژه") {
            val s = Stage("leitner", 0, "جعبهٔ لایتنر", emptyList(), StageKind.WORDS, due, 20)
            stage = s; isPractice = true; startStage(s)
        }, 8)

        val pw = lexicon.practiceWords()
        add(st.label("تمرین آزاد", 14f, bold = true), 18)
        if (pw.size >= 4) {
            val s = Stage("practice", 0, "تمرین آزاد با واژه‌های فرهنگ واژگان (${pw.size} واژه)", emptyList(), StageKind.WORDS, pw, 20)
            add(stageCard(s, true), 8)
        } else {
            add(st.label("هنوز واژهٔ کافی با نگارش دبیره ایرانی (فقط از ۳۶ حرف جدول) در فرهنگ واژگان نیست؛ با افزودن واژه، این بخش خودکار باز می‌شود.", 12f, dim = true), 8)
        }
    }

    private fun addStep2Card() {
        add(st.label(LearnContent.STEP_TITLE_2, 14f, bold = true), 18)
        val c = st.card()
        c.addView(st.label(LearnContent.STEP2_TEXT, 12.5f))
        add(c, 8)
    }

    private fun stageCard(s: Stage, unlocked: Boolean): View {
        val best = LearnSettings.bestPercent(this, s.id)
        val done = LearnSettings.passed(this, s.id)
        val card = st.elevatedCard()
        card.alpha = if (unlocked) 1f else 0.55f
        val mark = when { !unlocked -> "🔒 "; done -> "✅ "; else -> "▫ " }
        card.addView(st.label(mark + s.title, 13.5f, bold = true))
        val sub = when {
            !unlocked -> "پس از گذراندن مرحلهٔ پیش از این باز می‌شود."
            s.kind == StageKind.INFO && s.step >= 4 -> if (done) "خوانده شد" else "برای دیدن توضیح لمس کنید"
            s.kind == StageKind.INFO -> if (done) "خوانده شد" else "آموزش (بدون پرسش)"
            best >= 0 -> "بهترین درصد: $best٪" + if (done) " · قبول" else ""
            else -> "هنوز انجام نشده"
        }
        card.addView(st.label(sub, 11.5f, dim = true), st.lp(3))
        if (unlocked) card.setOnClickListener { showIntro(s) }
        card.isClickable = unlocked
        return card
    }

    // ================================================================== معرفی مرحله
    private fun showIntro(s: Stage) {
        clear(Screen.INTRO, s.title)
        stage = s
        isPractice = s.id == "practice"
        add(st.label(s.title, 18f, bold = true))
        for (line in s.intro) add(infoView(line), 8)

        if (s.kind == StageKind.LETTERS) {
            add(st.button(if (showTable) "پنهان‌کردن جدول ۳۶ حرف" else "نمایش جدول ۳۶ حرف (برای یادگیری پیش از پرسش)", false) {
                showTable = !showTable; showIntro(s)
            }, 10)
            if (showTable) add(tableView(), 6)
        }
        if (s.kgToggle) {
            add(switchRow("اصلاح خودکار k، g و c، ɟ (فقط با اجازهٔ شما)", LearnSettings.autoFixKg(this)) { LearnSettings.setAutoFixKg(this, it) }, 10)
            add(rich("اگر روشن باشد و در مبدل لاتین اشتباه بنویسید، خودکار درست می‌شود (مثلاً پس از k و g حرف a یا e یا i بیاید، به c و ɟ تبدیل می‌شود).", 11.5f, dim = true), 2)
        }
        if (s.zalToggle) {
            add(rich("در مبدل خط به خط، وقتی خط ورودی فارسی-عربی باشد این دستور همیشه خودکار اعمال می‌شود و نوشتهٔ فارسی-عربی شما تغییر نمی‌کند.", 11.5f, dim = true), 10)
        }
        if (s.showWordList && s.words.isNotEmpty()) {
            add(st.label("واژه‌ها (دبیره ایرانی · لاتین · فارسی-عربی)", 13f, bold = true), 14)
            val card = st.card()
            for (w in s.words) card.addView(wordRow(w))
            add(card, 6)
        }
        if (s.kind == StageKind.INFO) {
            add(st.button("فهمیدم ✓") { LearnSettings.markDone(this, s.id); showHome() }, 16)
        } else {
            add(st.button("شروع پرسش‌ها") { startStage(s) }, 16)
        }
        add(st.button("بازگشت به فهرست گام‌ها", false) { showHome() }, 6)
    }

    private fun switchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit): SwitchCompat = SwitchCompat(this).apply {
        text = label
        textSize = 12.5f
        setTextColor(st.text)
        isChecked = on
        minHeight = dp(44)
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    // ================================================================== پرسش‌ها
    private fun startStage(s: Stage) {
        val cfg = LearnSettings.config(this)
        questions = when (s.kind) {
            StageKind.LETTERS -> LearnQuiz.letterQuiz(cfg)
            StageKind.WORDS -> if (s.id != "leitner") LearnQuiz.wordQuiz(s.words, cfg, s.count, s.chooseSpelling) else {
                // چند واژهٔ دیگر هم فقط برای گزینه‌های نادرست
                val due = DabirehLeitner.due(this).shuffled().take(s.count)
                val keys = due.map { it.keys }.toSet()
                val others = lexicon.practiceWords().filter { it.keys !in keys }.shuffled().take(8)
                LearnQuiz.wordQuiz(due + others, cfg, 0, false).filter { q ->
                    (if (q.shownScript == 0) q.shown else q.acceptD.firstOrNull()) in keys
                }
            }
            StageKind.INFO -> emptyList()
        }
        if (questions.isEmpty()) { Toast.makeText(this, "پرسشی برای این مرحله نیست.", Toast.LENGTH_SHORT).show(); return }
        qi = 0; correct = 0; streak = 0; answered = false
        renderQuestion()
    }

    private fun scriptTitle(q: Question): String = when (q.ans) {
        Ans.DABIREH -> "دبیره ایرانی"
        Ans.PERSIAN, Ans.BOTH -> "فارسی / عربی"
        Ans.LATIN -> "لاتین"
    }

    private fun promptText(q: Question): String {
        val isLetter = q.letterNum != 0
        val what = if (isLetter) "حرف" else "واژه"
        return when (q.ans) {
            Ans.DABIREH -> "این $what را با دبیره ایرانی بنویسید:"
            Ans.PERSIAN -> "این $what با فارسی-عربی چگونه نوشته می‌شود؟"
            Ans.LATIN -> "این $what با لاتین چگونه نوشته می‌شود؟"
            Ans.BOTH -> "فارسی-عربی و لاتین این $what چیست؟ (هر دو)"
        }
    }

    private fun renderQuestion() {
        val s = stage ?: return
        val q = questions[qi]
        clear(Screen.QUIZ, s.title)
        add(st.label("پرسش ${qi + 1} از ${questions.size} · درست‌ها: $correct", 12f, dim = true, center = true))
        val head = st.elevatedCard()
        head.addView(st.label(promptText(q), 13f, center = true, dim = true))
        val shownTv = if (q.shownScript == 0) dabirehText(q.shown, 40f) else phoneText(q.shown, 34f, q.shownScript == 1)
        head.addView(shownTv, st.lp(8))
        if (q.shownAlt.isNotBlank()) head.addView(phoneText(q.shownAlt, 16f, DabirehCore.isArabicScript(q.shownAlt)), st.lp(2))
        add(head, 8)

        if (answered) { renderFeedback(q); return }

        val typing = LearnSettings.inputMode(this) == 1
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeRow.addView(modeButton("🎮 به سبک بازی", !typing) { LearnSettings.setInputMode(this, 0); renderQuestion() }, st.lp(0, 1f))
        modeRow.addView(modeButton("⌨ نوشتن", typing) { LearnSettings.setInputMode(this, 1); renderQuestion() }, st.lp(0, 1f))
        add(modeRow, 10)
        if (typing) renderTyping(q) else renderGame(q)
        add(st.button("رد کردن (نادرست حساب می‌شود)", false) { submit("", "", "") }, 10)
    }

    private fun modeButton(label: String, active: Boolean, onClick: () -> Unit): Button =
        st.button(label, active, onClick)

    // ---- پاسخ به سبک بازی
    private var built = StringBuilder()
    private var usedTiles = BooleanArray(0)
    private var pickP = ""
    private var pickL = ""

    private fun tile(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 26f
        typeface = appTf
        setTextColor(st.text)
        gravity = Gravity.CENTER
        textDirection = View.TEXT_DIRECTION_LTR
        minWidth = dp(48)
        minHeight = dp(52)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        background = st.roundBg(st.surface, st.secondary, 10)
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun grid(views: List<View>, perRow: Int): LinearLayout {
        val g = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        views.chunked(perRow).forEach { chunk ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (v in chunk) r.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            g.addView(r)
        }
        return g
    }

    private fun choiceButton(text: String, rtl: Boolean, selected: Boolean, onClick: () -> Unit): Button =
        st.button(text, selected, onClick).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT
            textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }

    private fun renderGame(q: Question) {
        when (q.ans) {
            Ans.DABIREH -> when {
                q.choicesD.isNotEmpty() -> {
                    add(st.label("کدام نگارش درست است؟", 12.5f, center = true), 10)
                    add(grid(q.choicesD.map { c -> tile(c) { submit(c, "", "") }.apply { textSize = 28f } }, 1), 4)
                }
                q.sequence -> renderTiles(q)
                else -> {
                    add(st.label("حرف درست را بزنید:", 12.5f, center = true), 10)
                    add(grid(q.tiles.map { c -> tile(c) { submit(c, "", "") } }, 4), 4)
                }
            }
            Ans.PERSIAN -> {
                for (c in q.choicesP) add(choiceButton(c, true, false) { submit("", c, "") }, 6)
            }
            Ans.LATIN -> {
                for (c in q.choicesL) add(choiceButton(c, false, false) { submit("", "", c) }, 6)
            }
            Ans.BOTH -> {
                pickP = ""; pickL = ""
                add(st.label("فارسی-عربی:", 12.5f, bold = true), 10)
                val pBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val lBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                fun fillP() {
                    pBox.removeAllViews()
                    for (c in q.choicesP) pBox.addView(choiceButton(c, true, c == pickP) { pickP = c; fillP() }, st.lp(4))
                }
                fun fillL() {
                    lBox.removeAllViews()
                    for (c in q.choicesL) lBox.addView(choiceButton(c, false, c == pickL) { pickL = c; fillL() }, st.lp(4))
                }
                fillP(); fillL()
                add(pBox, 2)
                add(st.label("لاتین:", 12.5f, bold = true), 10)
                add(lBox, 2)
                add(st.button("✓ بررسی") { submit("", pickP, pickL) }, 10)
            }
        }
    }

    /** ساختن واژه با مهره‌ها. */
    private fun renderTiles(q: Question) {
        built = StringBuilder()
        usedTiles = BooleanArray(q.tiles.size)
        val out = dabirehText("", 30f).apply {
            minHeight = dp(56)
            background = st.roundBg(st.surface, st.accent, 12)
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        add(st.label("حرف‌ها را به ترتیب بزنید:", 12.5f, center = true), 10)
        add(out, 4)
        val tileHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refill() {
            tileHolder.removeAllViews()
            val views = q.tiles.mapIndexed { i, c ->
                tile(c) {
                    if (!usedTiles[i]) { usedTiles[i] = true; built.append(c); out.text = built.toString(); refill() }
                }.apply { alpha = if (usedTiles[i]) 0.25f else 1f }
            }
            tileHolder.addView(grid(views, 6))
        }
        refill()
        add(tileHolder, 6)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(st.button("⌫", false) {
            if (built.isNotEmpty()) {
                val last = built.last().toString()
                built.setLength(built.length - 1)
                for (i in q.tiles.indices.reversed()) if (usedTiles[i] && q.tiles[i] == last) { usedTiles[i] = false; break }
                out.text = built.toString(); refill()
            }
        }, st.lp(0, 1f))
        row.addView(st.button("پاک‌کردن", false) { usedTiles = BooleanArray(q.tiles.size); built = StringBuilder(); out.text = ""; refill() }, st.lp(0, 1f))
        row.addView(st.button("✓ بررسی") { submit(built.toString(), "", "") }, st.lp(0, 1f))
        add(row, 8)
    }

    // ---- پاسخ با نوشتن (کادر ویرایشگر + کیبورد اپلیکیشن یا گوشی)
    private fun renderTyping(q: Question) {
        val hint = when (q.ans) {
            Ans.DABIREH -> if (q.sequence) "واژه را با دبیره ایرانی بنویسید (کلیدها را بزنید؛ مثلاً gUl)." else "حرف را با دبیره ایرانی بنویسید."
            Ans.PERSIAN -> "پاسخ را با خط فارسی-عربی بنویسید."
            Ans.LATIN -> "پاسخ را با لاتین بنویسید. sh→š و ch→č و ... خودکار انجام می‌شود."
            Ans.BOTH -> "هر دو را بنویسید و با فاصله جدا کنید: یکی فارسی-عربی و یکی لاتین."
        }
        add(rich(hint, 12f, dim = true, center = true), 10)
        answerBox.setText("")
        answerBox.typeface = if (q.ans == Ans.DABIREH) appTf else Typeface.DEFAULT
        answerBox.textDirection = if (q.ans == Ans.PERSIAN) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_FIRST_STRONG
        detach(answerBox); detach(kb.selector())
        add(answerBox, 6)
        answerBox.setOnEditorActionListener { _, _, _ -> submitTyped(q); true }
        add(kb.selector(), 6)
        add(st.button("✓ بررسی") { submitTyped(q) }, 8)
        kb.preferScript(scriptTitle(q))
        if (kbChoice == 0) kb.useAppKeyboard() else kb.usePhoneKeyboard()
        answerBox.requestFocus()
    }

    private fun submitTyped(q: Question) {
        val typed = answerBox.text.toString()
        if (typed.isBlank()) return
        kbChoice = if (kb.isAppKeyboardVisible()) 0 else 1
        val (d, p, l) = LearnQuiz.splitTyped(q, typed)
        submit(d, p, l)
    }

    private fun submit(d: String, p: String, l: String) {
        val q = questions[qi]
        if (answered) return
        lastOk = LearnQuiz.check(q, d, p, l, LearnSettings.config(this))
        if (lastOk) { correct++; streak++ } else streak = 0
        val keys = if (q.shownScript == 0) q.shown else q.acceptD.firstOrNull()
        if (q.letterNum == 0) (stage?.words.orEmpty().firstOrNull { it.keys == keys })?.let { DabirehLeitner.record(this, it, lastOk) }
        answered = true
        renderQuestion()
    }

    // ------------------------------------------------------------------ جلوه‌های درست و غلط
    private fun effectsOn(): Boolean = GameSettings.effects(this)

    /** لرزش گوشی هنگام پاسخ (همان تنظیمِ «لرزش هنگام درست/غلط» بازی واژگان). */
    private fun buzz(ok: Boolean) {
        if (!GameSettings.haptics(this)) return
        val kind = if (ok) {
            if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
        } else {
            if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        }
        window.decorView.performHapticFeedback(kind)
    }

    private fun popIn(v: View, delay: Long = 0L, from: Float = 0.8f) {
        v.scaleX = from; v.scaleY = from; v.alpha = 0f
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay).setDuration(380)
            .setInterpolator(OvershootInterpolator(2.2f)).start()
    }

    private fun shakeView(v: View, delay: Long = 0L) {
        ObjectAnimator.ofFloat(v, "translationX", 0f, 24f, -24f, 18f, -18f, 9f, -9f, 0f).apply {
            duration = 460; startDelay = delay
        }.start()
    }

    /** کارت بازخورد با قاب و رنگ‌مایهٔ سبز (درست) یا قرمز (نادرست). */
    private fun feedbackCard(ok: Boolean): LinearLayout {
        val tint = if (ok) st.green else st.red
        return st.elevatedCard().apply {
            background = GradientDrawable().apply {
                setColor(ColorUtils.blendARGB(st.surface, tint, 0.14f))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(3), tint)
            }
        }
    }

    private val praise = listOf("درست!", "آفرین!", "عالی!", "بسیار خوب!", "دقیقاً درست!")

    private fun renderFeedback(q: Question) {
        val ok = lastOk
        val tint = if (ok) st.green else st.red
        val card = feedbackCard(ok)
        val badge = TextView(this).apply {
            text = if (ok) "✓" else "✗"
            textSize = 54f
            includeFontPadding = false
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(tint)
            gravity = Gravity.CENTER
        }
        card.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(
            st.label(if (ok) praise[(qi + correct) % praise.size] else "نادرست", 18f, bold = true, center = true).apply { setTextColor(tint) },
            st.lp(2)
        )
        if (ok && streak >= 3) {
            card.addView(
                st.chip("🔥 $streak درست پیاپی", st.orange, Color.WHITE, 12.5f),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6)
                }
            )
        }
        if (!ok) {
            card.addView(st.label("پاسخ درست:", 12f, dim = true, center = true), st.lp(6))
            val ct = q.correctText()
            card.addView(if (q.ans == Ans.DABIREH) dabirehText(ct, 30f) else phoneText(ct, 22f, q.ans == Ans.PERSIAN), st.lp(2))
        }
        if (q.letterNum != 0) {
            val l = DabirehCore.byNum(q.letterNum)
            card.addView(st.label("حرف ${l.num} · نام: ${l.name}", 12f, dim = true, center = true), st.lp(6))
            card.addView(dabirehText(l.key, 34f), st.lp(2))
            card.addView(phoneText("${l.shownArabic}  ·  ${l.latin}", 18f), st.lp(2))
            if (l.num in DabirehCore.unusedNums) {
                // «Iy» و «Uv» کلیدهای دبیره‌اند و با فونت اپلیکیشن کشیده می‌شوند
                card.addView(rich("این حرف در دبیره ایرانی به کار نمی‌رود؛ به‌جای آن «${if (l.num == 35) "Iy" else "Uv"}» نوشته می‌شود.", 12f, center = true, dim = true), st.lp(4))
            }
        } else if (q.ans == Ans.DABIREH && q.acceptD.isNotEmpty()) {
            val keys = q.acceptD.first()
            card.addView(phoneText(DabirehCore.keysToLatin(keys), 16f), st.lp(6))
        }
        add(card, 12)
        val last = qi == questions.size - 1
        add(st.button(if (last) "دیدن نتیجه" else "پرسش بعدی") {
            answered = false
            if (last) showResult() else { qi++; renderQuestion() }
        }, 12)

        // جلوهٔ ویژه (قابل‌خاموش در تنظیمات جلوه‌های بازی واژگان)؛ لرزش گوشی جدا کنترل می‌شود
        buzz(ok)
        if (effectsOn()) {
            card.post {
                if (ok) {
                    popIn(card)
                    popIn(badge, delay = 140L, from = 0.2f)
                    val n = if (streak >= 3) 90 else 45
                    confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange), n)
                } else {
                    shakeView(card)
                    shakeView(badge, delay = 80L)
                }
            }
        }
    }

    private fun starsFor(r: QuizResult): Int = when {
        r.percent >= 90 -> 3
        r.percent >= 70 -> 2
        r.passed -> 1
        else -> 0
    }

    private fun showResult() {
        val s = stage ?: return
        val cfg = LearnSettings.config(this)
        val r = QuizResult(correct, questions.size, cfg)
        if (!isPractice) LearnSettings.record(this, s.id, r.percent, r.passed)
        clear(Screen.RESULT, s.title)
        val card = feedbackCard(r.passed)
        val title = st.label(if (r.passed) "🎉 قبول شدید" else "این بار قبول نشدید", 20f, bold = true, center = true)
        card.addView(title)
        val stars = starsFor(r)
        val starsTv = TextView(this).apply {
            text = st.stars(stars)
            textSize = 34f
            setTextColor(st.gold)
            gravity = Gravity.CENTER
        }
        card.addView(starsTv, st.lp(4))
        card.addView(st.label("درست: ${r.correct} از ${r.total}", 14f, center = true), st.lp(8))
        val percentTv = st.label("درصد: ${r.percent}٪ (حداقل برای قبولی: ${cfg.minPercent}٪)", 13f, center = true)
        card.addView(percentTv, st.lp(4))
        val scoreTv = st.label("نمره: ${r.score} از ${cfg.maxScore}", 13f, center = true)
        card.addView(scoreTv, st.lp(4))
        add(card)
        val stages = LearnContent.stages
        val idx = stages.indexOfFirst { it.id == s.id }
        if (r.passed && !isPractice && idx in 0 until stages.size - 1) {
            add(st.button("مرحلهٔ بعد: ${stages[idx + 1].title}") { showIntro(stages[idx + 1]) }, 14)
        }
        add(st.button("دوباره", false) { startStage(s) }, 8)
        add(st.button("بازگشت به فهرست گام‌ها", false) { showHome() }, 8)

        buzz(r.passed)
        if (effectsOn()) {
            card.post {
                popIn(card, from = 0.9f)
                // ستاره‌ها یکی‌یکی؛ درصد و نمره از صفر بالا می‌روند
                starsTv.text = "☆☆☆"
                var shown = 0
                fun lightNext() {
                    if (shown >= stars) return
                    shown++
                    starsTv.text = st.stars(shown)
                    starsTv.scaleX = 1.5f; starsTv.scaleY = 1.5f
                    starsTv.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(3f)).start()
                    starsTv.postDelayed({ lightNext() }, 330L)
                }
                starsTv.postDelayed({ lightNext() }, 350L)
                countAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 900L
                    addUpdateListener {
                        val f = it.animatedValue as Float
                        percentTv.text = "درصد: ${Math.round(r.percent * f)}٪ (حداقل برای قبولی: ${cfg.minPercent}٪)"
                        scoreTv.text = "نمره: ${Math.round(r.score * f)} از ${cfg.maxScore}"
                    }
                    start()
                }
                if (r.passed) confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange, st.red), if (stars >= 3) 140 else 90)
                else shakeView(card)
            }
        }
    }

    // ================================================================== تنظیمات
    private fun showSettings() {
        val lay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        fun lab(t: String) = st.label(t, 12.5f, bold = true).also { lay.addView(it, st.lp(10)) }
        lab("خط پرسش")
        val spQ = st.spinner(listOf("دبیره ایرانی", "فارسی-عربی", "لاتین", "تصادفی"))
        spQ.setSelection(LearnSettings.qScript(this)); lay.addView(spQ, st.lp(4))
        lab("پاسخ به پرسشِ دبیره ایرانی")
        val spA = st.spinner(listOf("فارسی-عربی", "لاتین", "هر دو"))
        spA.setSelection(LearnSettings.aScript(this)); lay.addView(spA, st.lp(4))
        lab("شیوهٔ پاسخ")
        val spI = st.spinner(listOf("به سبک بازی واژگان (مهره و گزینه)", "نوشتن (کادر ویرایشگر + کیبورد)"))
        spI.setSelection(LearnSettings.inputMode(this)); lay.addView(spI, st.lp(4))
        lab("حداقل درصد برای رفتن به مرحلهٔ بعد")
        val eMin = numberBox(LearnSettings.minPercent(this)); lay.addView(eMin, st.lp(4))
        lab("نمرهٔ کل (حداکثر)")
        val eMax = numberBox(LearnSettings.maxScore(this)); lay.addView(eMax, st.lp(4))
        val sLock = switchRow("قفل‌بودن مرحله‌های بعدی", LearnSettings.lockStages(this)) {}
        val sLoose = switchRow("در لاتین نبودن نشانهٔ بلندی (ā ← a) خطا نباشد", LearnSettings.looseLatin(this)) {}
        val sUv = switchRow("ـُو ← Uv (نُو ← nUv)", LearnSettings.uvRule(this)) {}
        val sIgi = switchRow("شناخت خودکار پسوند ـِگی/IGi", LearnSettings.igiRule(this)) {}
        val sMan = switchRow("شناخت پسوند مان", LearnSettings.manRule(this)) {}
        val sYe = switchRow("حذف «ی» پس از مصوت (خدای ما ← xUdaP ma)", LearnSettings.dropYeRule(this)) {}
        val sKg = switchRow("ویرایش خودکار واژم‌های ک،گ (k,K,g,G)", LearnSettings.autoFixKg(this)) {}
        for (v in listOf(sLock, sLoose, sIgi, sMan, sYe, sUv, sKg)) lay.addView(v, st.lp(8))
        AlertDialog.Builder(this)
            .setTitle("تنظیمات آموزش")
            .setView(ScrollView(this).also { it.addView(lay) })
            .setPositiveButton("ذخیره") { _, _ ->
                LearnSettings.setQScript(this, spQ.selectedItemPosition)
                LearnSettings.setAScript(this, spA.selectedItemPosition)
                LearnSettings.setInputMode(this, spI.selectedItemPosition)
                LearnSettings.setMinPercent(this, eMin.text.toString().toIntOrNull() ?: 50)
                LearnSettings.setMaxScore(this, eMax.text.toString().toIntOrNull() ?: 100)
                LearnSettings.setLockStages(this, sLock.isChecked)
                LearnSettings.setLooseLatin(this, sLoose.isChecked)
                LearnSettings.setIgiRule(this, sIgi.isChecked)
                LearnSettings.setUvRule(this, sUv.isChecked)
                LearnSettings.setAutoFixKg(this, sKg.isChecked)
                LearnSettings.setManRule(this, sMan.isChecked)
                LearnSettings.setDropYeRule(this, sYe.isChecked)
                LearnSettings.loadRules(this)
                if (screen == Screen.HOME) showHome()
            }
            .setNeutralButton("پاک‌کردن پیشرفت") { _, _ -> LearnSettings.resetProgress(this); if (screen == Screen.HOME) showHome() }
            .setNegativeButton("بستن", null)
            .showPersian()
    }

    private fun numberBox(v: Int): EditText = EditText(this).apply {
        setText(v.toString())
        inputType = InputType.TYPE_CLASS_NUMBER
        setTextColor(st.text)
        textSize = 16f
    }

    // ================================================================== مبدل خط به خط
    private fun showConverter() {
        clear(Screen.CONVERTER, AppLang.t("مبدل خط به خط", "Script converter"))
        add(st.label("مبدل خط به خط", 18f, bold = true))
        add(rich("تبدیل دبیره ایرانی ⇄ لاتین ⇄ فارسی-عربی فقط با ۳۶ حرف جدول و هماهنگ با فرهنگ واژگان. هنگام نوشتن، تبدیل‌های sh→š ، ch→č ، ai→ay ، ei→ey ، gh→ğ ، kh→x ، zh→ž و ص ث←س ، ع←ء ، ظ ض←ز ، ح←ه خودکار انجام می‌شود. «-e» پایان واژه در لاتین کسرهٔ اضافه (کئلیل) می‌شود. اگر خطی که می‌نویسید فارسی-عربی باشد، خروجی فارسی-عربی دقیقاً همان است که نوشته‌اید و هیچ قانونی روی آن اعمال نمی‌شود.", 12f, dim = true), 4)

        add(st.label("خطی که می‌نویسید:", 12.5f, bold = true), 10)
        val sp = st.spinner(listOf("لاتین", "فارسی-عربی", "دبیره ایرانی"))
        sp.setSelection(convSource)
        add(sp, 4)

        convAdvice = st.label(
            "💡 برای تبدیل بهتر خط به خط، متن فارسی-عربی را اعراب‌گذاری کنید (ـَ ـِ ـُ ـّ). بدون اعراب، مصوت‌های کوتاه و قاعدهٔ K و G درست تشخیص داده نمی‌شوند.",
            12.5f, bold = true
        ).also { it.visibility = if (convSource == 1) View.VISIBLE else View.GONE; add(it, 6) }

        applyConvFont()
        detach(convBox)
        add(convBox, 8)
        detach(kb.selector())
        add(kb.selector(), 6)
        add(convToolsRow(), 6)

        // گزینه‌ها در یک دستهٔ قابل مخفی‌کردن؛ متن‌شان با فونت پیش‌فرض اپلیکیشن
        val options = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun option(label: String, on: Boolean, save: (Boolean) -> Unit, rewrite: Boolean = false) {
            val row = switchRow(label, on) { save(it); runConvert(rewrite) }
            row.typeface = appTf
            options.addView(row, st.lp(2))
        }
        option("ویرایش خودکار واژم‌های ک،گ (k,K,g,G)", LearnSettings.autoFixKg(this), { LearnSettings.setAutoFixKg(this, it) }, rewrite = true)
        option("شناخت خودکار پسوند ـِگی/IGi", LearnSettings.igiRule(this), { LearnSettings.setIgiRule(this, it) })
        option("شناخت پسوند مان", LearnSettings.manRule(this), { LearnSettings.setManRule(this, it) })
        option("حذف «ی» پس از مصوت (خدای ما ← xUdaP ma)", LearnSettings.dropYeRule(this), { LearnSettings.setDropYeRule(this, it) })
        option("واو عطف در لاتین: 𝐨 (خاموش : 𝐯𝐚 )", LearnSettings.vavAsO(this), { LearnSettings.setVavAsO(this, it) })
        option("دو «ی» ← iy ؛ خروجی فارسی با یک «ی» (بجز تغییر)", LearnSettings.yyRule(this), { LearnSettings.setYyRule(this, it) })
        option("ـُو ← Uv (مثلاً نُو ← nUv)", LearnSettings.uvRule(this), { LearnSettings.setUvRule(this, it) })
        option("«ی» میانجی ← P (خانه‌ی ما ← xanIP ma)", LearnSettings.ezafeRule(this), { LearnSettings.setEzafeRule(this, it) })
        option("تشخیص شناسه (رفتم ← rAftAm ، رفته ایم ← rAftIim)", LearnSettings.shenaseRule(this), { LearnSettings.setShenaseRule(this, it) })
        fun toggleText() = if (LearnSettings.optionsHidden(this)) "👁 نمایش گزینه‌ها" else "🙈 مخفی‌کردن گزینه‌ها"
        options.visibility = if (LearnSettings.optionsHidden(this)) View.GONE else View.VISIBLE
        lateinit var toggle: Button
        toggle = st.button(toggleText(), false) {
            val hide = !LearnSettings.optionsHidden(this)
            LearnSettings.setOptionsHidden(this, hide)
            options.visibility = if (hide) View.GONE else View.VISIBLE
            toggle.text = toggleText()
        }
        // راهنما، استثناها و ابزارها هم با همین دکمه آشکار و پنهان می‌شوند
        val guide = st.button("❔ راهنمای حرف P", false) { showPGuide() }
        guide.isAllCaps = false
        guide.text = withAppP("❔ راهنمای حرف P")
        options.addView(guide, st.lp(4))
        options.addView(st.button("📝 استثناهای «مان»", false) { showRuleListDialog(true) }, st.lp(4))
        options.addView(st.button("📝 استثناهای حذف «ی»", false) { showRuleListDialog(false) }, st.lp(4))
        options.addView(st.button("✍ ویرایشگر واژه‌ها (CSV)") {
            DabirehExtras.editor(this, appTf, { importCsv.launch("*/*") }, { exportCsv.launch("dabireh-words.csv") }) { runConvert(false) }
        }, st.lp(4))
        options.addView(st.button("🎯 آزمون واژه‌های دوگانه") { DabirehExtras.quiz(this, appTf) }, st.lp(4))
        options.addView(st.label("برای ثبت استثنا، روی هر واژه در خروجی دبیره بزنید.", 11.5f, dim = true), st.lp(4))
        options.addView(st.button("🧰 ابزارهای دبیره (واژه‌ها، حدسی‌ها، پشتیبان، شنیداری)") { DabirehTools.show(this, convBox.text.toString()) { runConvert(false) } }, st.lp(4))
        options.addView(st.button("📌 استثناهای من (واژه‌هایی که همیشه به شکل دلخواه من نوشته شوند)") { showExceptionsDialog() }, st.lp(4))
        add(toggle, 8)
        add(options, 2)

        convStatus = st.label("", 11.5f, dim = true).also { add(it, 6) }
        convChoices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { add(it, 4) }
        convRules = st.label("", 12f).also { add(it, 4) }
        outD = outCard("دبیره ایرانی (فونت اپلیکیشن)", true)
        outL = outCard("لاتین", false, speakable = true)
        outP = outCard("فارسی-عربی", false, speakable = true)
        add(st.button("⚠ این غلط است", false) {
            DabirehExtras.report(this, appTf, reportWords) { runConvert(false) }
        }, 6)
        addExportCard()

        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos != convSource) {
                    convSource = pos
                    applyConvFont()
                    kb.preferScript(convKeyboardTitle())
                    runConvert(true)
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (!updating) runConvert(true) }
        }
        convWatcher = w
        convBox.addTextChangedListener(w)
        kb.preferScript(convKeyboardTitle())
        kb.useAppKeyboard()
        runConvert(false)
    }

    private fun convKeyboardTitle() = when (convSource) { 0 -> "لاتین"; 1 -> "فارسی / عربی"; else -> "دبیره ایرانی" }

    private fun applyConvFont() {
        convBox.typeface = if (convSource == 2) appTf else Typeface.DEFAULT
        convBox.textDirection = if (convSource == 1) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    }

    private fun outCard(label: String, dabireh: Boolean, speakable: Boolean = false): TextView {
        val card = st.card()
        card.addView(st.label(label, 12f, bold = true))
        val tv = TextView(this).apply {
            textSize = if (dabireh) 24f else 20f
            typeface = if (dabireh) appTf else Typeface.DEFAULT
            setTextColor(st.text)
            if (dabireh) movementMethod = LinkMovementMethod.getInstance() else setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            minHeight = dp(40)
        }
        card.addView(tv, st.lp(4))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(st.button("📋 رونوشت", false) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("text", tv.text))
            Toast.makeText(this, "رونوشت شد", Toast.LENGTH_SHORT).show()
        }, st.lp(0, 1f))
        if (speakable) {
            // موتور گفتار: متن همین کادر (فارسی یا لاتین) با تنظیمات «موتور گفتار» فرهنگ واژگان خوانده می‌شود
            row.addView(
                iconButton(AppLang.t("بخوان", "Read"), R.drawable.ic_btn_speak, false) {
                    SpeechQuick.speak(this, tv.text.toString())
                },
                st.lp(0, 1f).apply { marginStart = dp(6) }
            )
        }
        card.addView(row, st.lp(4))
        add(card, 8)
        return tv
    }

    // ================================================================== دست‌خط / گفتار / صدا به متن
    /** دکمه با آیکون (همان آیکون‌های دکمه‌های بالای صفحهٔ اصلی) و برچسب؛ [res] = 0 یعنی بدون آیکون. */
    private fun iconButton(label: String, res: Int, filled: Boolean = true, onClick: () -> Unit): Button =
        st.button(label, filled, onClick).apply {
            contentDescription = label
            if (res != 0) {
                ContextCompat.getDrawable(this@IraniLearnActivity, res)?.mutate()?.let { d ->
                    DrawableCompat.setTint(d, if (filled) st.onAccent else st.text)
                    setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
                    compoundDrawablePadding = dp(6)
                }
            }
        }

    /** سه موتور فرهنگ واژگان کنار کادر نوشتن مبدل: دست‌خط، تبدیل صدا به متن و گفتار. */
    private fun convToolsRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val handButton = iconButton(AppLang.t("دست‌خط", "Handwriting"), R.drawable.ic_btn_handwriting) { openHandwriting() }
        com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(this, handButton, HandwritingQuick.SRC_CONVERTER)
        row.addView(handButton, st.lp(0, 1f))
        row.addView(
            iconButton(AppLang.t("بگویید", "Listen"), R.drawable.ic_btn_mic) { listenToWrite() },
            st.lp(0, 1f).apply { marginStart = dp(6) }
        )
        row.addView(
            iconButton(AppLang.t("بخوان", "Speak"), R.drawable.ic_btn_speak) { speakInput() },
            st.lp(0, 1f).apply { marginStart = dp(6) }
        )
        return row
    }

    /**
     * متنی که از دست‌خط یا صدا می‌آید (فارسی یا لاتین) به خطِ انتخاب‌شدهٔ کادر نوشتن برگردانده می‌شود،
     * با همان مبدل صفحه؛ مثلاً وقتی «دبیره ایرانی» انتخاب است، واژهٔ فارسی به نشانه‌های دبیره تبدیل می‌شود.
     */
    private fun adaptIncoming(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return try {
            val arabic = DabirehCore.isArabicScript(t)
            val zal = true // متن فارسی-عربی همیشه با دستور ذ تبدیل می‌شود
            when (convSource) {
                0 -> if (arabic) DabirehCore.keysToLatin(p2k(DabirehCore.normalizePersian(t, keepHamza = true), zal), LearnSettings.ezafeRule(this)) else t
                1 -> if (arabic) t else DabirehCore.keysToPersian(DabirehCore.latinToKeys(DabirehCore.normalizeLatin(t)))
                else -> if (arabic) p2k(DabirehCore.normalizePersian(t, keepHamza = true), zal)
                else DabirehCore.latinToKeys(DabirehCore.normalizeLatin(t))
            }
        } catch (_: Throwable) {
            t
        }
    }

    /** متن را در جای مکان‌نمای کادر نوشتن می‌گذارد (جایگزین بخش انتخاب‌شده)؛ تبدیل زنده خودکار انجام می‌شود. */
    private fun insertIntoConv(piece: String) {
        if (piece.isEmpty()) return
        val e = convBox.text
        val a = convBox.selectionStart.coerceAtLeast(0)
        val b = convBox.selectionEnd.coerceAtLeast(0)
        val lo = minOf(a, b).coerceAtMost(e.length)
        val hi = maxOf(a, b).coerceAtLeast(lo).coerceAtMost(e.length)
        val sep = if (lo > 0 && !e[lo - 1].isWhitespace()) " " else ""
        val out = sep + piece
        e.replace(lo, hi, out)
        convBox.setSelection((lo + out.length).coerceAtMost(convBox.length()))
    }

    private fun openHandwriting() {
        HandwritingPad.show(
            this,
            HandwritingPad.Target(
                insert = { piece -> insertIntoConv(adaptIncoming(piece)) },
                currentText = {
                    val a = convBox.selectionStart.coerceAtLeast(0)
                    val b = convBox.selectionEnd.coerceAtLeast(0)
                    if (a != b) convBox.text.substring(minOf(a, b), maxOf(a, b)) else ""
                },
                source = HandwritingQuick.SRC_CONVERTER,
                fields = { listOf(convBox) }
            )
        )
    }

    private fun listenToWrite() {
        SpeechQuick.listen(this, speechInput, ownScript = false) { spoken -> insertIntoConv(adaptIncoming(spoken)) }
    }

    /** خواندن کادر نوشتن؛ اگر دبیره ایرانی نوشته شده باشد (که صدا ندارد) نگارش فارسی-عربی آن خوانده می‌شود. */
    private fun speakInput() {
        val text = if (convSource == 2) outP?.text?.toString().orEmpty() else SpeechQuick.textOf(convBox)
        SpeechQuick.speak(this, text)
    }

    // ================================================================== خروجی (با خروجی‌گیرهای فرهنگ واژگان)
    private fun addExportCard() {
        val card = st.card()
        card.addView(st.label(AppLang.t("خروجی گرفتن", "Export"), 12f, bold = true))
        card.addView(
            st.label(
                AppLang.t(
                    "با همان خروجی‌گیرهای فرهنگ واژگان: PDF و Word و Excel و CSV و JSON و SQLite. PDF دبیره ایرانی را با فونت اپلیکیشن در خودِ فایل می‌گذارد؛ در فایل‌های دیگر نگارش دبیره ایرانی به‌صورت نویسه‌های معمولی ذخیره می‌شود و فقط با فونت اپلیکیشن به شکل دبیره دیده می‌شود.",
                    "Uses the same exporters as the dictionary: PDF, Word, Excel, CSV, JSON and SQLite. The PDF embeds the Iranian script with the app font; in the other files the Iranian-script writing is stored as ordinary characters and is only displayed as the script with the app font."
                ),
                11f, dim = true
            ), st.lp(2)
        )
        val fmts = LearnConverterExport.FORMATS
        for (chunk in fmts.chunked(3)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { i, f ->
                row.addView(
                    iconButton(LearnConverterExport.title(f), LearnConverterExport.icon(f)) { exportAs(f) },
                    st.lp(0, 1f).apply { if (i > 0) marginStart = dp(6) }
                )
            }
            card.addView(row, st.lp(6))
        }
        exportStatus = st.label("", 11.5f, dim = true).also { card.addView(it, st.lp(6)) }
        add(card, 8)
    }

    private fun exportAs(format: ExportFormat) {
        val rows = convRows
        if (rows.isEmpty()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        exportStatus?.text = AppLang.t("در حال ساخت فایل ${LearnConverterExport.title(format)}…", "Creating the ${LearnConverterExport.title(format)} file…")
        lifecycleScope.launch {
            try {
                val file = LearnConverterExport.write(this@IraniLearnActivity, rows, format)
                exportStatus?.text = AppLang.t("${rows.size} واژه در فایل ${format.ext.uppercase()} ذخیره شد.", "${rows.size} words were saved in the ${format.ext.uppercase()} file.")
                shareFile(file, format.mime)
            } catch (e: Exception) {
                exportStatus?.text = ""
                Toast.makeText(
                    this@IraniLearnActivity,
                    AppLang.t("خروجی ساخته نشد: ", "The export failed: ") + (e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun shareFile(file: java.io.File, mime: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری / ذخیره", "Share / save")))
    }

    /** فارسی ← کلید دبیره با گزینه‌ها و استثناهای شخصی کاربر. */
    private fun p2k(t: String, zal: Boolean): String {
        LearnSettings.loadRules(this)
        return DabirehCore.persianToKeys(t, zal, LearnSettings.igiRule(this), LearnSettings.uvRule(this), LearnSettings.exceptionMap(this), LearnSettings.ezafeRule(this), LearnSettings.shenaseRule(this))
    }

    /** استثناهای شخصی: واژه‌ای که کاربر می‌خواهد همیشه به شکل دلخواه او نوشته شود. */
    private fun showExceptionsDialog(word: String = "", spelled: String = "") {
        val ctx = this
        val lay = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 8) }
        val eFa = EditText(ctx).apply { hint = "واژهٔ فارسی-عربی (مثلاً رنگی)"; textDirection = View.TEXT_DIRECTION_RTL; setSingleLine() }
        val eKeys = EditText(ctx).apply {
            hint = "نگارش دبیره با کلیدها (مثلاً rAnGi)"; textDirection = View.TEXT_DIRECTION_LTR; setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val msg = TextView(ctx).apply { textSize = 12f }
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun refresh() {
            list.removeAllViews()
            val all = LearnSettings.exceptions(ctx)
            if (all.isEmpty()) list.addView(TextView(ctx).apply { text = "هنوز استثنایی ثبت نکرده‌اید."; textSize = 12f })
            for ((fa, k) in all) {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(TextView(ctx).apply { text = "$fa  ←  $k"; textSize = 14f }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(Button(ctx).apply {
                    text = "حذف"
                    setOnClickListener { LearnSettings.removeException(ctx, fa); refresh(); runConvert(false) }
                })
                list.addView(row)
            }
        }
        val addBtn = Button(ctx).apply {
            text = "افزودن"
            setOnClickListener {
                val fa = eFa.text.toString().trim()
                val k = eKeys.text.toString().trim()
                when {
                    fa.isEmpty() || k.isEmpty() -> msg.text = "هر دو کادر را پر کنید."
                    fa.contains(Regex("\\s")) || k.contains(Regex("\\s")) -> msg.text = "فقط یک واژه (بدون فاصله) بنویسید."
                    !DabirehCore.usesOnly36(k) -> msg.text = "نگارش دبیره باید فقط با حرف‌های ۳۶گانهٔ جدول باشد."
                    else -> {
                        LearnSettings.setException(ctx, fa, k)
                        eFa.setText(""); eKeys.setText("")
                        msg.text = "ثبت شد ✓"
                        refresh(); runConvert(false)
                    }
                }
            }
        }
        lay.addView(TextView(ctx).apply { text = "واژه‌هایی که اینجا ثبت کنید همیشه با نگارشِ شما به دبیره ایرانی تبدیل می‌شوند و بر همهٔ قاعده‌ها مقدم‌اند."; textSize = 12f })
        eFa.setText(word); eKeys.setText(spelled)
        // «چرا این‌طور نوشت؟» برای واژه‌ای که لمس شده است
        if (word.isNotEmpty()) {
            val why = DabirehCore.explainRules(word, LearnSettings.igiRule(ctx), LearnSettings.uvRule(ctx), LearnSettings.exceptionMap(ctx))
                .filterNot { it.contains("ک / گ") } + DabirehCore.kgReasons(spelled)
            lay.addView(TextView(ctx).apply {
                textSize = 13f
                text = "چرا «$spelled»؟\n" +
                    (if (why.isEmpty()) "قاعدهٔ ویژه‌ای ندارد؛ حرف به حرف نوشته شده است." else why.joinToString("\n") { "• $it" }) +
                    "\nاگر درست نیست، شکل درست را در کادر دوم بنویسید و «افزودن» را بزنید.\n"
            })
        }
        lay.addView(eFa); lay.addView(eKeys); lay.addView(addBtn); lay.addView(msg); lay.addView(list)
        refresh()
        AlertDialog.Builder(ctx).setTitle("استثناهای من").setView(ScrollView(ctx).also { it.addView(lay) }).setPositiveButton("بستن", null).showPersian()
    }

    /** خروجی دبیره؛ لمس هر واژه پنجرهٔ ثبت استثنا را با همان واژه باز می‌کند. */
    private fun showTappable(tv: TextView, keys: String, triples: List<Triple<String, String, String>>) {
        val out = SpannableString(keys)
        var from = 0
        var seen = 0
        for ((k, _, fa) in triples) {
            val nth = if (convSource == 1 && DabirehCore.canonPersian(fa) in DabirehWords.homographs) seen++ else -1
            val at = if (k.isEmpty()) -1 else keys.indexOf(k, from)
            if (at < 0) continue
            from = at + k.length
            if (fa.isBlank()) continue
            out.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    if (nth >= 0) chooseDouble(nth, DabirehCore.canonPersian(fa)) else showExceptionsDialog(DabirehCore.stripMarks(fa), k)
                }
                override fun updateDrawState(ds: TextPaint) {} // ظاهر متن تغییر نمی‌کند
            }, at, from, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        tv.text = out
    }

    /** ویرایش فهرست استثناهای «مان» ([man]) یا «ی». */
    private fun showRuleListDialog(man: Boolean) {
        val box = EditText(this).apply {
            setText(LearnSettings.ruleList(this@IraniLearnActivity, man).joinToString("\n"))
            textDirection = View.TEXT_DIRECTION_RTL
            minLines = 6; maxLines = 12
            setTextColor(st.text)
        }
        AlertDialog.Builder(this)
            .setTitle(if (man) "واژه‌هایی که «مان» پسوندشان نیست" else "واژه‌هایی که «ی» پایانی‌شان می‌ماند")
            .setMessage("هر خط یک واژه؛ واژه اضافه یا پاک کنید.")
            .setView(box)
            .setPositiveButton("ذخیره") { _, _ -> LearnSettings.setRuleList(this, man, box.text.toString()); runConvert(false) }
            .setNeutralButton("پیش‌فرض") { _, _ ->
                LearnSettings.setRuleList(this, man, (if (man) DabirehCore.defaultNotMan else DabirehCore.defaultKeepYe).joinToString(" "))
                runConvert(false)
            }
            .setNegativeButton("لغو", null).showPersian()
    }

    /** حرف P در برچسب با فونت پیش‌فرض اپلیکیشن (دبیره ایرانی). */
    private fun withAppP(label: String): CharSequence = SpannableStringBuilder(label).also { sb ->
        val at = label.lastIndexOf('P')
        if (at >= 0) sb.setSpan(FontSpan(appTf), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** متن راهنما؛ هر چه میان {} است کلید دبیره است و با فونت پیش‌فرض اپلیکیشن کشیده می‌شود. */
    private fun dabirehMarked(text: String): CharSequence {
        val sb = SpannableStringBuilder()
        var last = 0
        for (m in Regex("\\{([^}]*)\\}").findAll(text)) {
            sb.append(text, last, m.range.first).append('\u2066')
            val from = sb.length
            sb.append(m.groupValues[1])
            sb.setSpan(FontSpan(appTf), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(1.35f), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append('\u2069')
            last = m.range.last + 1
        }
        return sb.append(text, last, text.length)
    }

    private fun showPGuide() {
        val text = "آغاز واژه: نوشته و خوانده نمی‌شود (’ab ← {Ab})\n\n" +
            "میان واژه: ء یا ع (سَعد ← {sAPd})\n\n" +
            "میان دو مصوت: نوشته نمی‌شود (sā’at ← {saAt})\n\n" +
            "پایان واژه: کسرهٔ اضافه (کتابِ ← {ktabP})، و ء / ئ پایانی (جُزء ← {jUzP})\n\n" +
            "تنها میان دو فاصله: واو عطف (من و تو ← {mAn P tU})؛ لاتین va یا o\n\n" +
            "استثنا: «ی» پایانی در واژه‌های «ـِی» (مِی، کِی) و در خوی، کوی، هوی {P} نمی‌گیرد.\n\n" +
            "کوی {kuy} ، جوی {juy} ، گوی {guy} ، شوی {ouy} ، پوی {puy}\n\n" +
            "روی (رویِ) {ruyI} ؛ روی که فلز است {ruy}\n\n" +
            "خوی که شهر است {xUy} ؛ خوی به معنی عرق و سرشت {xuy}\n\n" +
            "پهلوی {pAhlAVi} ؛ پهلویِ {pAhluP}"
        val tv = st.label(dabirehMarked(text), 14f).apply { setPadding(dp(18), dp(10), dp(18), dp(10)) }
        AlertDialog.Builder(this).setTitle(withAppP("راهنمای حرف P"))
            .setView(ScrollView(this).also { it.addView(tv) })
            .setPositiveButton("بستن", null).showPersian()
    }

    /** برای هر مورد واژهٔ دوگانه: دکمهٔ گزینش همان مورد. */
    private fun showChoices() {
        val box = convChoices ?: return
        box.removeAllViews()
        doubles.forEachIndexed { n, d ->
            val option = DabirehWords.homographs.getValue(d.word)[d.option]
            val ask = if (d.sure) "" else "❓ مطمئن نیستم؛ "
            box.addView(st.button("$ask«${d.word}»${if (doubles.size > 1) " (${n + 1})" else ""}: ${option.meaning} (${option.latin}) — تغییر", false) {
                chooseDouble(n, d.word)
            }.apply { isAllCaps = false }, st.lp(2))
        }
    }

    private fun chooseDouble(n: Int, word: String) {
        val options = DabirehWords.homographs[word] ?: return
        val labels = options.map { o ->
            SpannableStringBuilder("${o.meaning}  —  ${o.latin}  —  ").also { sb ->
                val from = sb.length
                sb.append(o.keys)
                sb.setSpan(FontSpan(appTf), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } as CharSequence
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("کدام «$word»؟ (فقط همین مورد)")
            .setItems(labels) { _, i -> picks[n] = i; runConvert(false) }
            .setNeutralButton("همیشه…") { _, _ ->
                AlertDialog.Builder(this).setTitle("پیش‌فرض همیشگی «$word»")
                    .setItems(labels) { _, i -> LearnSettings.setHomograph(this, word, i); picks.remove(n); runConvert(false) }.showPersian()
            }
            .setNegativeButton("لغو", null).showPersian()
    }

    /** تبدیل خودکار هنگام نوشتن؛ [rewrite] = تبدیل‌های خودکار را در خودِ کادر هم بنویس. */
    private fun runConvert(rewrite: Boolean) {
        LearnSettings.loadKnown(this)
        var text = convBox.text.toString()
        val fixKg = LearnSettings.autoFixKg(this)
        if (rewrite) {
            val fixed = when (convSource) {
                0 -> DabirehCore.normalizeLatin(text).let { if (fixKg) DabirehCore.fixBackFrontLatin(it, typing = true) else it }
                // فارسی-عربی: آنچه کاربر می‌نویسد هرگز در کادر بازنویسی نمی‌شود (هیچ قانونی روی ورودی اعمال نمی‌شود)
                1 -> text
                else -> text
            }
            if (fixed != text) {
                // جای مکان‌نما حفظ می‌شود (پیش‌تر پس از هر تبدیل خودکار به پایان متن می‌پرید)
                val caret = convBox.selectionStart.let { if (it < 0) text.length else it }
                val newCaret = (caret + (fixed.length - text.length)).coerceIn(0, fixed.length)
                updating = true
                convBox.setText(fixed)
                convBox.setSelection(newCaret)
                updating = false
                text = fixed
            }
        }
        val ownExc = LearnSettings.exceptionMap(this)
        var matched = 0
        var total = 0
        val word = DabirehCore.keyWord
        val keys: String
        val latin: String
        val persian: String
        // سه نگارشِ هر واژه کنار هم (برای خروجی): واژه‌به‌واژه ساخته می‌شود تا اگر یک واژهٔ فرهنگ واژگان
        // خودش چند بخش باشد (مثلاً «آب گوره»)، ردیف‌های خروجی جابه‌جا یا در یک سطر درازِ بریده‌شده جمع نشوند.
        val triples = ArrayList<Triple<String, String, String>>()
        when (convSource) {
            0 -> {
                val lat = DabirehCore.normalizeLatin(text).let { if (fixKg) DabirehCore.fixBackFrontLatin(it) else it }
                val split = Regex("[\\s.,;:!?()«»\"،؛؟…]+")
                val typed = lat.split(split).filter { it.isNotEmpty() }
                // اول فهرست واژه‌ها، بعد قاعده‌ها
                var ki = 0
                val base = DabirehCore.latinToKeys(lat)
                val aligned = word.findAll(base).count() == typed.size
                keys = word.replace(base) { m -> val i = ki++; (if (aligned) DabirehWords.keysForLatin(typed[i]) else null) ?: m.value }
                latin = lat
                val per = ArrayList<String>()
                persian = word.replace(keys) { m ->
                    total++
                    val e = (if (m.value == "P") null else lexicon.byKeys(m.value))
                    val listed = DabirehWords.faFor(m.value)
                    val fa = if (listed != null) { matched++; listed } else if (e != null && e.fa.isNotBlank()) { matched++; e.fa } else DabirehCore.keysToPersian(m.value)
                    per.add(fa)
                    fa
                }
                val kw = word.findAll(keys).map { it.value }.toList()
                val lw = lat.split(Regex("[\\s.,;:!?()«»\"،؛؟…]+")).filter { it.isNotEmpty() }
                kw.forEachIndexed { i, k ->
                    triples.add(Triple(k, if (lw.size == kw.size) lw[i] else DabirehCore.keysToLatin(k), per[i]))
                }
            }
            1 -> {
                // ورودی فارسی-عربی: خروجی فارسی-عربی دقیقاً همان متنی است که کاربر نوشته (بدون نرمال‌سازی و بدون هیچ قانونی).
                // فقط برای ساختن دبیره و لاتین از نسخهٔ نرمال‌شده استفاده می‌شود.
                val raw = text
                val ez = LearnSettings.ezafeRule(this)
                val sh = LearnSettings.shenaseRule(this)
                val join = { x: String -> if (sh) DabirehCore.joinShenase(x) else x }
                val per = DabirehCore.markYe(join(DabirehCore.normalizePersian(raw, keepHamza = true)), ownExc)
                    .let { if (ez) DabirehCore.markEzafe(it) else it }
                val pw = DabirehCore.faWord.findAll(DabirehCore.joinSpacedYe(join(raw)).let { if (ez) DabirehCore.markEzafe(it) else it })
                    .map { it.value.removeSuffix(DabirehCore.EZAFE.toString()).removeSuffix(DabirehCore.YE.toString()).replace(DabirehCore.JOIN, '\u200C') }.toList()
                val kl = ArrayList<String>()
                if (picksText != raw) { picks.clear(); picksText = raw }
                val resolved = DabirehWords.resolve(pw, picks)
                doubles = resolved.filterNotNull()
                var wi = 0
                keys = DabirehCore.punct(DabirehCore.faWord.replace(per) { m ->
                    total++
                    val base = m.value.removeSuffix(DabirehCore.EZAFE.toString()).removeSuffix(DabirehCore.YE.toString())
                    val own = ownExc[DabirehCore.canonPersian(base)]
                    val double = resolved.getOrNull(wi++)?.keys
                    val listed = if (own != null) null else double ?: DabirehCore.knownKeys(base, sh) ?: DabirehWords.lessonKeys(base)
                    val e = if (own != null || listed != null) null else lexicon.byPersian(base)
                    val k = if (own != null) { matched++; own } else if (listed != null) { matched++; listed } else if (e != null) { matched++; e.keys } else p2k(base, true) // دستور ذ برای ورودی فارسی-عربی همیشه اعمال می‌شود
                    DabirehCore.withEzafe(k, m.value).also { kl.add(it) }
                })
                persian = DabirehCore.persianShown(raw)
                val lw = kl.mapIndexed { i, k -> DabirehWords.latinFor(k) ?: DabirehCore.latinFor(k, pw.getOrElse(i) { "" }, ez) }
                var li = 0
                latin = DabirehCore.punct(DabirehCore.faWord.replace(per) { lw.getOrElse(li++) { "" } })
                kl.forEachIndexed { i, k -> triples.add(Triple(k, lw[i], pw.getOrElse(i) { "" })) }
            }
            else -> {
                keys = text
                val ll = ArrayList<String>()
                val pl = ArrayList<String>()
                latin = word.replace(keys) { m ->
                    total++
                    val e = (if (m.value == "P") null else lexicon.byKeys(m.value))
                    val l = DabirehWords.latinFor(m.value) ?: if (e != null) { matched++; e.latin } else DabirehCore.keysToLatin(m.value)
                    ll.add(l)
                    l
                }
                persian = word.replace(keys) { m ->
                    val e = (if (m.value == "P") null else lexicon.byKeys(m.value))
                    val fa = DabirehWords.faFor(m.value) ?: if (e != null && e.fa.isNotBlank()) e.fa else DabirehCore.keysToPersian(m.value)
                    pl.add(fa)
                    fa
                }
                word.findAll(keys).map { it.value }.toList().forEachIndexed { i, k -> triples.add(Triple(k, ll[i], pl[i])) }
            }
        }
        convAdvice?.visibility = if (convSource == 1) View.VISIBLE else View.GONE
        outD?.let { showTappable(it, keys, triples) }
        outL?.text = latin
        outP?.text = persian
        convRows = LearnConverterExport.rowsOf(triples)
        reportWords = triples.map { it.third to it.first }
        if (convSource != 1) doubles = emptyList()
        showChoices()
        convRules?.text = if (convSource == 1) {
            DabirehCore.explainRules(DabirehCore.normalizePersian(text, keepHamza = true), LearnSettings.igiRule(this), LearnSettings.uvRule(this), ownExc)
                .joinToString("\n")
        } else ""
        convStatus?.text = when {
            total == 0 -> ""
            convSource == 0 -> "لاتین ← دبیره دقیق است؛ فارسی-عربی از فرهنگ واژگان ($matched از $total واژه) یا به‌صورت تقریبی ساخته شد."
            convSource == 1 && matched == total -> "همهٔ واژه‌ها از فهرست واژه‌ها یا فرهنگ واژگان برداشته شد ✓"
            convSource == 1 -> "$matched از $total واژه در فرهنگ واژگان بود؛ بقیه با فهرست واژه‌ها و قاعده‌ها به دبیره و لاتین تبدیل شد."
            matched == total -> "همهٔ واژه‌ها با فرهنگ واژگان همگام شد ✓"
            else -> "$matched از $total واژه در فرهنگ واژگان بود؛ بقیه تقریبی تبدیل شد (بدون اعراب، مصوت‌های کوتاه حدسی است). برای تبدیل دقیق از لاتین استفاده کنید."
        }
    }
}
