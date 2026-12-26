package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.BookPahlavi
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.SttQuietPolicy
import com.example.persianfontkeyboard.dictionary.WordDetailActivity
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.stylus.InkPoint
import com.example.persianfontkeyboard.stylus.StylusRecognizer
import kotlinx.coroutines.launch

/**
 * «✍ نوشتن با دست‌خط» — کادر مشترک برای ویرایشگر اصلی، کادر جستجوی واژگان، کادر فارسی/لاتین مبدل
 * و کیبورد اپلیکیشن در صفحه‌های فرهنگ واژگان.
 *
 * کاربر با قلم نوری یا انگشت می‌نویسد و:
 *  ۱) متنِ تشخیص‌داده‌شده (ML Kit؛ فارسی، انگلیسی، عربی) را در کادر مقصد درج می‌کند؛
 *  ۲) خودِ دست‌خط (شکل برداری، نه عکس) با دست‌خط‌های موجود در فرهنگ‌های آفلاین و آنلاین تطبیق داده می‌شود
 *     و واژه‌های مشابه، مثل «پیشنهاد واژه هنگام تایپ»، پیشنهاد می‌شوند؛
 *  ۳) دست‌خط را می‌تواند به «واژه با دست‌خط» بفرستد یا مستقیم به فرهنگ واژگان (و در صورت تمایل آنلاین) اضافه کند.
 *
 * کاربر می‌تواند پنجره را برای همه‌جا یا فقط برای یک بخش غیرفعال کند. در آن صورت [show] بسته به
 * [HandwritingSettings.padOffMode] فقط پیام کوتاه می‌دهد، «نوار کوچک نوشتن» را باز می‌کند، یا می‌پرسد.
 */
object HandwritingPad {

    /** مقصدِ نوشته: هر صفحه این سه تابع را می‌دهد. */
    class Target(
        /** متن را در محل مکان‌نمای کادر مقصد درج می‌کند. */
        val insert: (String) -> Unit,
        /** متن فعلی/انتخاب‌شدهٔ کادر؛ اگر چیزی تشخیص داده نشد، پیش‌فرضِ «واژه» می‌شود. */
        val currentText: () -> String = { "" },
        /** جایی که نوشته می‌شود؛ منبعِ دست‌خط سریع ([HandwritingQuick.SRC_EDITOR] و ...). */
        val source: String = HandwritingQuick.SRC_PAD,
        /** کادرهای متنی مقصد؛ برای پاک‌کردن، فاصله، نشانه‌ها و برگرداندن در «نوشتن روی صفحه». */
        val fields: () -> List<EditText> = { emptyList() },
        /** نمایی در همان پنجرهٔ مقصد (برای دیالوگ‌ها)؛ null = صفحهٔ اصلی Activity. */
        val anchor: () -> View? = { null },
        /** «نوشتن روی صفحه» تا وقتی درست است که این برقرار باشد. */
        val alive: () -> Boolean = { fields().let { f -> f.isEmpty() || f.any { it.isShown } } },
        /** پس از یک درج بسته شود (مثلاً پاسخ یک پرسش). */
        val once: Boolean = false
    )

    /** برچسب ذخیره‌شدهٔ «پهلوی کتابی» در فهرست زبان‌ها (کد پیشین «he» حفظ شده است). */
    const val PAHLAVI_LANG = "he"
    /** عنوان همین خط در فرهنگ واژگان. */
    const val PAHLAVI_SCRIPT = "پهلوی کتابی"
    /** نشانه‌هایی که بدون کیبورد می‌شود زد. */
    val MARKS = listOf(".", "،", ",", "-", "(", ")", "؟", "!", ":")

    private const val PREFS = "handwriting_prefs"
    private const val KEY_LANG = "pad_lang"
    private const val IDLE_MS = 900L

    fun lastLang(c: Context): String =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANG, StylusRecognizer.FA) ?: StylusRecognizer.FA

    fun saveLang(c: Context, tag: String) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANG, tag).apply()

    private fun toast(c: Context, fa: String, en: String) =
        Toast.makeText(c, AppLang.t(fa, en), Toast.LENGTH_SHORT).show()

    /** فقط در ویرایشگر متن، نویسه‌های PUA پهلوی مثل کیبورد راست‌به‌چپ پیچیده می‌شوند (جستجو و پاسخ بازی خام می‌مانند). */
    fun forField(target: Target, text: String): String =
        if (target.source == HandwritingQuick.SRC_EDITOR) BookPahlavi.forInsert(text) else text

    /** آیا پنجرهٔ کامل نوشتن با دست‌خط (به‌طور کلی) فعال است؟ */
    fun isEnabled(c: Context): Boolean = HandwritingSettings.padWindowEnabled(c)

    /** آیا پنجرهٔ کامل برای این بخش ([source]) فعال است؟ */
    fun isEnabled(c: Context, source: String): Boolean = HandwritingSettings.padShownFor(c, source)

    /**
     * ورودی همهٔ آیکون‌های ✍. اگر پنجره برای این بخش فعال باشد پنجرهٔ کامل باز می‌شود؛ وگرنه
     * طبق [HandwritingSettings.padOffMode]: پیام کوتاه، نوار کوچک نوشتن، یا فهرست پرسش.
     */
    fun show(act: AppCompatActivity, target: Target) {
        if (blocked(act)) return
        if (HandwritingSettings.padShownFor(act, target.source)) {
            showImpl(act, target, false)
            return
        }
        when (HandwritingSettings.padOffMode(act)) {
            HandwritingSettings.OFF_SCREEN -> ScreenInk.toggle(act, target)
            HandwritingSettings.OFF_COMPACT -> showImpl(act, target, true)
            HandwritingSettings.OFF_MENU -> showOffMenu(act, target)
            else -> toast(
                act,
                "پنجرهٔ «نوشتن با دست‌خط» غیرفعال است. از «واژه با دست‌خط ← تنظیمات» می‌توانید دوباره روشنش کنید.",
                "The “Write by handwriting” window is disabled. You can turn it back on in “Word in handwriting → Settings”."
            )
        }
    }

    /** پنجرهٔ کامل را یک‌بار و بدون توجه به غیرفعال بودن باز می‌کند. */
    fun showOnce(act: AppCompatActivity, target: Target) = showImpl(act, target, false)

    /** نوار کوچک نوشتن را (بدون توجه به غیرفعال بودن پنجرهٔ کامل) باز می‌کند. */
    fun showCompact(act: AppCompatActivity, target: Target) = showImpl(act, target, true)

    private fun blocked(act: AppCompatActivity): Boolean {
        if (HandwritingSettings.handwritingEnabled(act)) return false
        toast(
            act,
            "نوشتن با دست‌خط خاموش است؛ از «ساخت دستخط شخصی ← تنظیمات» روشنش کنید.",
            "Handwriting input is off; turn it on in “Create Personal Handwriting → Settings”."
        )
        return true
    }

    private fun showOffMenu(act: AppCompatActivity, target: Target) {
        val items = arrayOf(
            AppLang.t("باز کردن یک‌بار (پنجرهٔ کامل)", "Open once (full window)"),
            AppLang.t("نوار کوچک نوشتن", "Small writing bar"),
            AppLang.t("تنظیمات واژه با دست‌خط", "Word-handwriting settings"),
            AppLang.t("نوشتن روی صفحه", "Write on the screen")
        )
        AlertDialog.Builder(act)
            .setTitle("✍️ " + AppLang.t("پنجرهٔ نوشتن با دست‌خط غیرفعال است", "The handwriting window is disabled"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showImpl(act, target, false)
                    1 -> showImpl(act, target, true)
                    3 -> ScreenInk.start(act, target)
                    else -> HandwritingUi.showSettingsDialog(act)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showImpl(act: AppCompatActivity, target: Target, compact: Boolean) {
        if (blocked(act)) return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val handler = Handler(Looper.getMainLooper())

        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val onAccent = ThemeManager.themeColor(act, R.attr.appOnAccent)
        val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        val textCol = TextColorManager.getColor(act)
        val glyphTf: Typeface = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT

        var lang = lastLang(act)
        var recognizer: StylusRecognizer? = null
        var ready = false
        var alive = true
        var seq = 0
        var recognized: List<String> = emptyList()
        var chosenTerm = ""
        var selected: HwSuggestion? = null
        var lastList: List<HwSuggestion> = emptyList()
        var scriptFilter = ""
        // دست‌خط‌های سریعِ ذخیره‌شده از همین نوشتن (برای جایگزینی وقتی کاربر واژهٔ دیگری را از پیشنهادها می‌زند)
        var quickIds: List<String> = emptyList()
        // در نوار کوچک، پس از تطبیق، «حالت بی‌پنجره» (نوشتن خودکار بهترین نتیجه) اینجا اجرا می‌شود
        var quietApply: (List<HwSuggestion>, List<String>) -> Unit = { _, _ -> }
        lateinit var dialog: AlertDialog

        // ----------------------------------------------------------------- اجزای صفحه
        val status = TextView(act).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(8), 0, dp(4))
            textDirection = AppLang.textDirection
        }
        val recBox = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val sugBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val sugTitle = TextView(act).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(0, dp(10), 0, dp(4))
            textDirection = AppLang.textDirection
            visibility = View.GONE
        }

        fun smallButton(text: String, on: Boolean = false, onClick: () -> Unit) = Button(act).apply {
            this.text = text
            textSize = 12f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(if (on) onAccent else textCol)
            backgroundTintList = ColorStateList.valueOf(if (on) accent else surface)
            setOnClickListener { onClick() }
        }

        fun roundBg(fill: Int, stroke: Int, w: Int = 1) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(10).toFloat()
            setStroke(dp(w), stroke)
        }

        val canvasView = InkCanvas(
            act,
            inkColor = textCol,
            lineColor = secondary,
            hint = AppLang.t("اینجا بنویسید", "Write here")
        ).apply { setBackgroundColor(surface) }

        fun pickTerm(): String =
            chosenTerm.ifBlank { recognized.firstOrNull().orEmpty() }.ifBlank { target.currentText().trim() }

        /** واژهٔ نوشته‌شده را همراه خودِ دست‌خط، خودکار در «دست‌خط‌های سریع ذخیره‌شده» نگه می‌دارد. */
        fun noteWritten(text: String) {
            val strokes = canvasView.snapshot()
            val replace = quickIds
            act.lifecycleScope.launch {
                val ids = HandwritingQuick.saveWritten(act, text, strokes, 3.2f * d, textCol, target.source, replace)
                if (ids.isNotEmpty()) quickIds = ids
            }
        }

        /** پس از درج یک واژه: اگر کاربر «بستن خودکار» را روشن کرده باشد پنجره بسته می‌شود. */
        fun afterInsert() {
            if (HandwritingSettings.padAutoClose(act)) dialog.dismiss()
        }

        // ----------------------------------------------------------------- متن تشخیص‌داده‌شده
        fun showRecognized(list: List<String>) {
            recBox.removeAllViews()
            for (t in list.take(6)) {
                recBox.addView(
                    smallButton(t) {
                        chosenTerm = t
                        target.insert(forField(target, t))
                        noteWritten(t)
                        status.text = AppLang.t("درج شد و در دست‌خط‌های سریع ذخیره شد. می‌توانید واژهٔ بعدی را بنویسید.", "Inserted and saved to quick handwritings. You can write the next word.")
                        afterInsert()
                    },
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
                )
            }
        }

        // ----------------------------------------------------------------- پیشنهادهای تطبیق دست‌خط
        fun sourceLabel(s: HwSuggestion) = when (s.source) {
            HwSuggestion.SRC_OFFLINE -> AppLang.t("دست‌خط روی گوشی", "On-device handwriting")
            HwSuggestion.SRC_QUICK -> AppLang.t("دست‌خط سریع ذخیره‌شده", "Saved quick handwriting")
            HwSuggestion.SRC_ONLINE -> AppLang.t("دست‌خط آنلاین", "Online handwriting")
            HwSuggestion.SRC_GLYPH -> AppLang.t("شکل نگارش واژه (تقریبی)", "Word shape (approximate)")
            else -> AppLang.t("فرهنگ واژگان", "Dictionary")
        }

        fun suggestionRow(s: HwSuggestion, refresh: () -> Unit): View {
            val isSel = selected?.let { it.term == s.term } == true
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = roundBg(surface, if (isSel) accent else secondary, if (isSel) 2 else 1)
            }
            s.shape?.let { sh ->
                row.addView(
                    object : View(act) {
                        override fun onDraw(c: Canvas) {
                            val m = 4f * d
                            HandwritingRender.draw(c, sh, RectF(m, m, width - m, height - m), textCol)
                        }
                    },
                    LinearLayout.LayoutParams(dp(84), dp(48)).apply { marginEnd = dp(8) }
                )
            }
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(act).apply {
                text = s.term
                textSize = 18f
                setTextColor(textCol)
                typeface = if (WordForms.hasLatin(s.term) || WordForms.hasArabicScript(s.term)) Typeface.DEFAULT else glyphTf
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            })
            val meaning = s.meaning.let { if (it.length > 30) it.take(30) + "…" else it }
            col.addView(TextView(act).apply {
                text = (if (meaning.isNotBlank()) "$meaning • " else "") + sourceLabel(s)
                textSize = 11f
                setTextColor(secondary)
                textDirection = AppLang.textDirection
            })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(act).apply {
                text = (if (s.source == HwSuggestion.SRC_GLYPH) "≈" else "") + "${s.percent}%"
                textSize = 12f
                setTextColor(if (s.source == HwSuggestion.SRC_DICT) secondary else accent)
                setPadding(dp(6), 0, dp(2), 0)
            })
            row.setOnClickListener {
                selected = s
                chosenTerm = s.term
                target.insert(forField(target, s.term))
                noteWritten(s.term)
                status.text = AppLang.t("درج شد و در دست‌خط‌های سریع ذخیره شد. برای دیدن جزئیات واژه، آن را نگه دارید.", "Inserted and saved to quick handwritings. Press and hold a word to see its details.")
                refresh()
                afterInsert()
            }
            row.setOnLongClickListener {
                val w = s.word
                if (w != null) {
                    act.startActivity(Intent(act, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                } else {
                    toast(act, "این واژه هنوز در فرهنگ واژگان نیست.", "This word isn't in the dictionary yet.")
                }
                true
            }
            return row
        }

        fun showSuggestions(list: List<HwSuggestion>) {
            lastList = list
            sugBox.removeAllViews()
            if (list.isEmpty()) {
                sugTitle.visibility = View.GONE
                return
            }
            sugTitle.visibility = View.VISIBLE
            sugTitle.text = AppLang.t(
                "واژه‌های مشابه (تطبیق دست‌خط با فرهنگ‌های آفلاین و آنلاین):",
                "Similar words (handwriting matched against offline and online dictionaries):"
            )
            for (s in list) {
                sugBox.addView(
                    suggestionRow(s) { showSuggestions(lastList) },
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }
                )
            }
        }

        fun startMatch(token: Int, texts: List<String>) {
            val shape = canvasView.toShape(textCol, 3.2f * d) ?: return
            status.text = AppLang.t("در حال تطبیق با دست‌خط‌های موجود…", "Matching with existing handwritings…")
            act.lifecycleScope.launch {
                val list = runSafely {
                    HandwritingMatcher.match(
                        act, shape, texts, HandwritingSettings.padMatchOnline(act),
                        scriptFilter = if (lang == PAHLAVI_LANG) PAHLAVI_SCRIPT else scriptFilter,
                        excludeIds = quickIds.toSet()
                    )
                }.getOrNull().orEmpty()
                if (!alive || token != seq) return@launch
                showSuggestions(list)
                status.text = if (list.isEmpty()) {
                    AppLang.t("واژهٔ مشابهی پیدا نشد؛ متن تشخیص‌داده‌شده را بزنید یا دوباره بنویسید.", "No similar word was found; tap the recognized text or write again.")
                } else {
                    AppLang.t("یکی را لمس کنید تا درج شود:", "Tap one to insert it:")
                }
                if (compact) quietApply(list, texts)
            }
        }

        fun runNow() {
            if (!canvasView.hasInk) return
            val token = ++seq
            val strokes = canvasView.snapshot()
            val w = canvasView.width.coerceAtLeast(1)
            val h = canvasView.height.coerceAtLeast(1)
            val wantMatch = HandwritingSettings.padMatch(act) || lang == PAHLAVI_LANG
            fun after(texts: List<String>) {
                if (!alive || token != seq) return
                recognized = texts
                showRecognized(texts)
                if (wantMatch) startMatch(token, texts)
                else {
                    status.text = if (texts.isEmpty()) AppLang.t("متنی تشخیص داده نشد.", "Nothing recognized.")
                    else AppLang.t("یکی را لمس کنید تا درج شود:", "Tap one to insert it:")
                    if (compact) quietApply(emptyList(), texts)
                }
            }
            val r = recognizer
            if (r != null && ready) {
                status.text = AppLang.t("در حال تشخیص…", "Recognizing…")
                r.recognize(strokes, w, h, onResult = { after(it) }, onError = { after(emptyList()) })
            } else {
                // مدل زبان هنوز آماده نیست: تطبیق شکل بدون نیاز به مدل کار می‌کند
                after(emptyList())
            }
        }

        val recRunnable = Runnable { runNow() }

        fun prepare() {
            ready = false
            recognizer?.close()
            recognizer = null
            if (lang == PAHLAVI_LANG) {
                status.text = AppLang.t(
                    "پهلوی کتابی: بنویسید؛ شکل نوشته با واژه‌های همین خط تطبیق داده می‌شود.",
                    "Book Pahlavi: write; the shape is matched against words of this script."
                )
                if (canvasView.hasInk) runNow()
                return
            }
            val r = StylusRecognizer(lang)
            recognizer = r
            r.prepare(
                onDownloading = {
                    if (alive) status.text = AppLang.t(
                        "دانلود مدل زبان (فقط بار اول، به اینترنت نیاز دارد)… تطبیق شکل بدون آن هم کار می‌کند.",
                        "Downloading the language model (first time only, needs internet)… shape matching works without it."
                    )
                },
                onReady = {
                    if (alive && recognizer === r) {
                        ready = true
                        status.text = AppLang.t("بنویسید؛ بعد از کمی مکث تشخیص و تطبیق انجام می‌شود.", "Write; recognition and matching run after a short pause.")
                        if (canvasView.hasInk) runNow()
                    }
                },
                onError = { why ->
                    if (alive && recognizer === r) {
                        status.text = if (why == "language") AppLang.t(
                            "برای این زبان مدل تشخیص متن نیست؛ تطبیق شکل با نگارش واژه‌های فرهنگ کار می‌کند.",
                            "No text-recognition model exists for this language; matching against the dictionary's written forms still works."
                        ) else AppLang.t(
                            "تشخیص متن آماده نشد (بار اول اینترنت لازم است)، ولی تطبیق شکل دست‌خط کار می‌کند.",
                            "Text recognition isn't ready (internet is needed the first time), but handwriting shape matching still works."
                        )
                    }
                }
            )
        }

        fun clearAll() {
            seq++
            handler.removeCallbacks(recRunnable)
            canvasView.clear()
            quickIds = emptyList()
            recognized = emptyList()
            chosenTerm = ""
            selected = null
            recBox.removeAllViews()
            showSuggestions(emptyList())
        }

        // «حالت بی‌پنجره» نوار کوچک: فهرست برای انتخاب / نوشتن خودکار اگر مطابقت کافی بود / همیشه بهترین نتیجه
        quietApply = { list, texts ->
            val mode = HandwritingSettings.padQuietMode(act)
            if (mode != SttQuietPolicy.ASK) {
                val best = list.firstOrNull()
                val term = best?.term ?: texts.firstOrNull()
                val score = if (best != null) best.percent.toFloat() / 100f else 0f
                if (term != null && term.isNotBlank() &&
                    SttQuietPolicy.autoPick(mode, HandwritingSettings.padQuietMinAuto(act), score)
                ) {
                    target.insert(forField(target, term))
                    noteWritten(term)
                    clearAll()
                    status.text = AppLang.t(
                        "«$term» نوشته و در دست‌خط‌های سریع ذخیره شد. واژهٔ بعدی را بنویسید.",
                        "“$term” was written and saved to quick handwritings. Write the next word."
                    )
                    afterInsert()
                }
            }
        }

        canvasView.onStrokeStart = {
            handler.removeCallbacks(recRunnable)
            quickIds = emptyList()
        }
        canvasView.onStrokeEnd = { handler.postDelayed(recRunnable, IDLE_MS) }

        // ----------------------------------------------------------------- ارسال دست‌خط
        fun sendToWordScreen() {
            val shape = canvasView.toShape(textCol, 3.2f * d)
            if (shape == null) { toast(act, "هنوز دست‌خطی ننوشته‌اید.", "You haven't written anything yet."); return }
            val term = pickTerm()
            if (term.isNotBlank()) noteWritten(term)
            val i = Intent(act, HandwritingWordActivity::class.java)
                .putExtra(HandwritingWordActivity.EXTRA_DATA, HandwritingCodec.encode(shape))
            val w = selected?.word
            if (w != null && WordForms.termKey(w.term) == WordForms.termKey(term)) {
                i.putExtra(HandwritingWordActivity.EXTRA_WORD_ID, w.id)
            } else if (term.isNotBlank()) {
                i.putExtra(HandwritingWordActivity.EXTRA_TERM, term)
            }
            act.startActivity(i)
            dialog.dismiss()
        }

        fun guessScript(t: String): String = when {
            WordForms.hasArabicScript(t) -> WordForms.SCRIPT_PERSIAN_ARABIC
            WordForms.hasLatin(t) -> WordForms.SCRIPT_LATIN
            else -> WordForms.SCRIPT_OTHER
        }

        fun addToDictionary() {
            val shape = canvasView.toShape(textCol, 3.2f * d)
            if (shape == null) { toast(act, "هنوز دست‌خطی ننوشته‌اید.", "You haven't written anything yet."); return }
            if (!HandwritingSettings.allowSendToDictionary(act)) {
                toast(act, "ارسال به دیکشنری در تنظیمات واژه با دست‌خط خاموش است.", "Sending to the dictionary is off in the word-handwriting settings.")
                return
            }
            val box = EditText(act).apply {
                hint = AppLang.t("واژه (املا)", "Word (spelling)")
                textSize = 20f
                typeface = glyphTf
                setText(pickTerm())
                setSelection(text.length)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            }
            val signedIn = AuthRepository.isSignedIn()
            val cloud = CheckBox(act).apply {
                text = AppLang.t("همزمان به دیکشنری آنلاین (فایربیس) هم فرستاده شود", "Also send to the online dictionary (Firebase)")
                textSize = 12.5f
                isEnabled = signedIn
                isChecked = false
            }
            val wrap = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(10), dp(20), dp(4))
                addView(TextView(act).apply {
                    text = AppLang.t(
                        "دست‌خط شما (نه عکس) برای این واژه ذخیره می‌شود. اگر واژه در فرهنگ واژگان باشد دست‌خط به همان وصل می‌شود، وگرنه واژهٔ تازه ساخته می‌شود.",
                        "Your handwriting (not a photo) is saved for this word. If the word is in the dictionary the handwriting is attached to it; otherwise a new word is created."
                    )
                    textSize = 12f
                    setTextColor(secondary)
                })
                addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                addView(cloud)
                if (!signedIn) addView(TextView(act).apply {
                    text = AppLang.t("برای ارسال آنلاین اول وارد حساب شوید (فرهنگ واژگان ← حساب).", "To send online, first sign in (Dictionary → Account).")
                    textSize = 11f
                    setTextColor(secondary)
                })
            }
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("افزودن دست‌خط به فرهنگ واژگان", "Add handwriting to the dictionary"))
                .setView(wrap)
                .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                    val term = box.text.toString().trim()
                    if (term.isEmpty()) { toast(act, "واژه را بنویسید.", "Write the word."); return@setPositiveButton }
                    noteWritten(term)
                    val hintWord = selected?.word?.takeIf { WordForms.termKey(it.term) == WordForms.termKey(term) }
                    act.lifecycleScope.launch {
                        val repo = HandwritingRepository.get(act)
                        val scriptHint = hintWord?.script?.takeIf { it.isNotBlank() } ?: guessScript(term)
                        val info = runSafely { WordForms.resolve(act, term, scriptHint, "", hintWord) }.getOrNull()
                        if (info == null) { toast(act, "ثبت ناموفق بود.", "Recording failed."); return@launch }
                        val h = runSafely { repo.saveMine(null, info, HandwritingCodec.encode(shape), "") }.getOrNull()
                        if (h == null) { toast(act, "ذخیره ناموفق بود.", "Saving failed."); return@launch }
                        val reg = runSafely { repo.registerInDictionary(h, info, "", null) }
                        if (reg.isFailure) {
                            Toast.makeText(act, AppLang.t("ذخیره شد ولی ثبت در فرهنگ ناموفق بود: ", "Saved, but recording in the dictionary failed: ") + (reg.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        var msg = AppLang.t("دست‌خط به واژه «$term» در فرهنگ واژگان اضافه شد.", "Handwriting was added to the word “$term” in the dictionary.")
                        if (cloud.isChecked && signedIn) {
                            val st = runSafely { HandwritingRemote.submit(h) }
                            st.onSuccess { s ->
                                repo.update(h.copy(cloudId = h.id, cloudStatus = s, updatedAt = System.currentTimeMillis()))
                                msg += if (s == "approved") AppLang.t(" و آنلاین منتشر شد.", " and published online.") else AppLang.t(" و برای تأیید ادمین فرستاده شد.", " and sent for admin approval.")
                            }.onFailure { msg += " (" + friendlyError(it) + ")" }
                        }
                        Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }

        // ----------------------------------------------------------------- غیرفعال کردن پنجره
        fun confirmDisableWindow() {
            val label = HandwritingQuick.sourceLabel(target.source)
            val items = arrayOf(
                AppLang.t("فقط برای «$label»", "Only for “$label”"),
                AppLang.t("همه‌جا", "Everywhere")
            )
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("غیرفعال کردن پنجرهٔ نوشتن با دست‌خط", "Disable the handwriting window"))
                .setItems(items) { _, which ->
                    if (which == 0) HandwritingSettings.setPadPlaceEnabled(act, target.source, false)
                    else HandwritingSettings.setPadWindowEnabled(act, false)
                    toast(
                        act,
                        "پنجره غیرفعال شد. از «واژه با دست‌خط ← تنظیمات ← کادر نوشتن با دست‌خط» دوباره روشنش کنید.",
                        "The window was disabled. Turn it back on in “Word in handwriting → Settings → Handwriting pad”."
                    )
                    dialog.dismiss()
                    if (HandwritingSettings.padOffMode(act) == HandwritingSettings.OFF_SCREEN) {
                        target.anchor().let { a ->
                            (a ?: act.window.decorView).post { ScreenInk.start(act, target) }
                        }
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }

        // ----------------------------------------------------------------- چیدمان
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }

        // زبان تشخیص متن
        val langRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val langButtons = ArrayList<Pair<String, Button>>()
        fun styleLangs() {
            for ((tag, b) in langButtons) {
                val on = tag == lang
                b.setTextColor(if (on) onAccent else textCol)
                b.backgroundTintList = ColorStateList.valueOf(if (on) accent else surface)
            }
        }
        val langs = listOf(
            AppLang.t("فارسی", "Persian") to StylusRecognizer.FA,
            "English" to StylusRecognizer.EN,
            AppLang.t("عربی", "Arabic") to StylusRecognizer.AR
        )
        var afterLang: () -> Unit = {}
        for ((title, tag) in langs) {
            val b = smallButton(title) {
                lang = tag
                saveLang(act, tag)
                styleLangs()
                afterLang()
                prepare()
            }
            langButtons += tag to b
            langRow.addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        val moreLangs = listOf(
            AppLang.t("پهلوی کتابی", "Book Pahlavi") to PAHLAVI_LANG, "Русский" to "ru", "Ελληνικά" to "el", "हिन्दी" to "hi",
            "中文" to "zh-Hans-CN", "日本語" to "ja", "한국어" to "ko", "Türkçe" to "tr",
            "Deutsch" to "de", "Français" to "fr", "Español" to "es", "Italiano" to "it",
            "Português" to "pt", "Nederlands" to "nl", "Polski" to "pl", "Українська" to "uk",
            "Հայերեն" to "hy", "ქართული" to "ka", "اردو" to "ur", "Azərbaycanca" to "az",
            "Oʻzbekcha" to "uz", "ไทย" to "th", "Tiếng Việt" to "vi"
        )
        lateinit var moreBtn: Button
        fun styleMore() {
            val quick = langs.any { it.second == lang }
            val label = moreLangs.firstOrNull { it.second == lang }?.first
            moreBtn.text = "🌐 " + (label ?: AppLang.t("زبان‌ها", "Languages"))
            moreBtn.setTextColor(if (!quick) onAccent else textCol)
            moreBtn.backgroundTintList = ColorStateList.valueOf(if (!quick) accent else surface)
        }
        moreBtn = smallButton("🌐") {
            val names = moreLangs.map { it.first }.toTypedArray()
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("زبان تشخیص متن", "Text-recognition language"))
                .setItems(names) { _, which ->
                    lang = moreLangs[which].second
                    saveLang(act, lang)
                    styleLangs()
                    styleMore()
                    prepare()
                }
                .showStyled()
        }
        langRow.addView(moreBtn, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        afterLang = { styleMore() }
        styleMore()
        styleLangs()
        box.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(langRow)
        })

        // فیلتر دبیره/خط برای تطبیق شکل (همهٔ خط‌ها و زبان‌های فرهنگ واژگان)
        lateinit var scriptBtn: Button
        fun styleScript() {
            val on = scriptFilter.isNotEmpty()
            scriptBtn.text = "🔤 " + (if (on) scriptFilter else AppLang.t("همهٔ زبان‌ها و خط‌ها", "All languages & scripts"))
            scriptBtn.setTextColor(if (on) onAccent else textCol)
            scriptBtn.backgroundTintList = ColorStateList.valueOf(if (on) accent else surface)
        }
        scriptBtn = smallButton("🔤") {
            act.lifecycleScope.launch {
                val scripts = runSafely { com.example.persianfontkeyboard.dictionary.DictionaryRepository.get(act).scripts() }
                    .getOrNull().orEmpty()
                val names = (listOf(AppLang.t("همهٔ زبان‌ها و خط‌ها", "All languages & scripts")) + scripts).toTypedArray()
                AlertDialog.Builder(act)
                    .setTitle(AppLang.t("محدود کردن تطبیق به یک خط", "Limit matching to one script"))
                    .setItems(names) { _, which ->
                        scriptFilter = if (which == 0) "" else scripts[which - 1]
                        styleScript()
                        if (canvasView.hasInk) { handler.removeCallbacks(recRunnable); runNow() }
                    }
                    .showStyled()
            }
        }
        styleScript()
        // در نوار کوچک، دکمهٔ فیلتر خط نیست
        if (!compact) box.addView(scriptBtn, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })

        box.addView(canvasView, LinearLayout.LayoutParams(-1, dp(if (compact) 130 else 190)).apply { topMargin = dp(8) })

        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun gap() = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        actions.addView(smallButton("↶") {
            canvasView.undo()
            quickIds = emptyList()
            handler.removeCallbacks(recRunnable)
            if (canvasView.hasInk) handler.postDelayed(recRunnable, 300L) else clearAll()
        }, gap())
        actions.addView(smallButton("🗑") { clearAll() }, gap())
        actions.addView(smallButton("␣ " + AppLang.t("فاصله", "Space")) { target.insert(" ") }, gap())
        actions.addView(smallButton("🔍 " + AppLang.t("تشخیص", "Recognize")) {
            handler.removeCallbacks(recRunnable)
            runNow()
        }, gap())
        // در نوار کوچک، راه سریع رسیدن به تنظیمات (برای روشن کردن دوبارهٔ پنجرهٔ کامل)
        if (compact) actions.addView(smallButton("⚙") { HandwritingUi.showSettingsDialog(act) }, gap())
        box.addView(actions, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })

        val marks = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        for (m in MARKS) {
            marks.addView(smallButton(m) { target.insert(m) }.apply {
                textSize = 16f
                textDirection = View.TEXT_DIRECTION_LTR
            }, LinearLayout.LayoutParams(dp(44), -2).apply { marginEnd = dp(4) })
        }
        box.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(marks)
        })

        box.addView(status)
        box.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(recBox)
        })
        box.addView(sugTitle)
        box.addView(sugBox)

        if (!compact) {
            // ارسال خودِ دست‌خط
            box.addView(TextView(act).apply {
                text = AppLang.t("ارسال خودِ دست‌خط (نه عکس):", "Send the handwriting itself (not a photo):")
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, dp(12), 0, dp(4))
                textDirection = AppLang.textDirection
            })
            val sendRow = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            sendRow.addView(smallButton("📝 " + AppLang.t("به «واژه با دست‌خط»", "To “Word in handwriting”"), true) { sendToWordScreen() },
                LinearLayout.LayoutParams(-1, -2))
            sendRow.addView(smallButton("📚 " + AppLang.t("به فرهنگ واژگان (برای این واژه)", "To the dictionary (for this word)")) { addToDictionary() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            box.addView(sendRow)

            box.addView(TextView(act).apply {
                textSize = 11f
                setTextColor(secondary)
                setPadding(0, dp(10), 0, 0)
                textDirection = AppLang.textDirection
                text = AppLang.t(
                    "تشخیص متن فقط برای فارسی، انگلیسی و عربی است؛ برای دبیره‌های باستانی، تطبیق شکل دست‌خط با دست‌خط‌های ذخیره‌شدهٔ همان واژه‌ها پیشنهاد می‌دهد. تنظیمات: «واژه با دست‌خط» ← تنظیمات.",
                    "Text recognition covers Persian, English and Arabic only; for ancient scripts, shape matching suggests words from saved handwritings. Settings: “Word in handwriting” → Settings."
                )
            })

            // غیرفعال کردن این پنجره (مثل «نمایش پنجره» در موتور تبدیل صدا به متن) + میان‌بر تنظیمات
            val footer = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            footer.addView(
                smallButton("🚫 " + AppLang.t("غیرفعال کردن این پنجره", "Disable this window")) { confirmDisableWindow() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
            )
            footer.addView(smallButton("⚙") { HandwritingUi.showSettingsDialog(act) }, LinearLayout.LayoutParams(-2, -2))
            box.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        dialog = AlertDialog.Builder(act)
            .setTitle(
                if (compact) "✍️ " + AppLang.t("نوشتن سریع با دست‌خط", "Quick handwriting")
                else "✍️ " + AppLang.t("نوشتن با دست‌خط", "Write by handwriting")
            )
            .setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog.setOnDismissListener {
            alive = false
            seq++
            handler.removeCallbacks(recRunnable)
            recognizer?.close()
            recognizer = null
        }
        dialog.showStyled()
        status.text = AppLang.t("آماده‌سازی…", "Preparing…")
        prepare()
    }

    /** بوم نوشتن: ضربه‌ها را با زمان و فشار نگه می‌دارد و به شکل برداری تبدیل می‌کند. */
    private class InkCanvas(
        context: Context,
        private val inkColor: Int,
        private val lineColor: Int,
        private val hint: String
    ) : View(context) {

        private val strokes = ArrayList<ArrayList<InkPoint>>()
        private var current: ArrayList<InkPoint>? = null
        private val d = resources.displayMetrics.density

        var onStrokeStart: (() -> Unit)? = null
        var onStrokeEnd: (() -> Unit)? = null

        val hasInk: Boolean get() = strokes.isNotEmpty()

        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 3.2f * d
            color = inkColor
        }
        private val guide = Paint().apply {
            color = lineColor
            alpha = 90
            strokeWidth = 1.5f * d
        }
        private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            alpha = 140
            textAlign = Paint.Align.CENTER
            textSize = 16f * resources.displayMetrics.scaledDensity
        }

        fun snapshot(): List<List<InkPoint>> = strokes.map { it.toList() }

        /** شکل برداریِ دست‌خط نوشته‌شده (با ضخامت [widthPx])؛ null اگر چیزی نوشته نشده. */
        fun toShape(color: Int, widthPx: Float): HandwritingShape? =
            if (strokes.isEmpty()) null else HandwritingCodec.fromInk(snapshot(), widthPx, color)

        fun clear() {
            strokes.clear()
            current = null
            invalidate()
        }

        fun undo() {
            if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
            invalidate()
        }

        private fun point(e: MotionEvent, h: Int): InkPoint {
            val hist = h >= 0
            val x = if (hist) e.getHistoricalX(0, h) else e.x
            val y = if (hist) e.getHistoricalY(0, h) else e.y
            val t = if (hist) e.getHistoricalEventTime(h) else e.eventTime
            val p = if (hist) e.getHistoricalPressure(0, h) else e.pressure
            return InkPoint(x, y, p.coerceIn(0f, 1f), t)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val s = ArrayList<InkPoint>()
                    s.add(point(e, -1))
                    current = s
                    onStrokeStart?.invoke()
                }
                MotionEvent.ACTION_MOVE -> {
                    val s = current ?: return true
                    for (h in 0 until e.historySize) s.add(point(e, h))
                    s.add(point(e, -1))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val s = current
                    if (s != null) {
                        if (e.actionMasked == MotionEvent.ACTION_UP) s.add(point(e, -1))
                        strokes.add(s)
                    }
                    current = null
                    onStrokeEnd?.invoke()
                }
            }
            invalidate()
            return true
        }

        private fun pathOf(pts: List<InkPoint>): Path {
            val path = Path()
            if (pts.isEmpty()) return path
            path.moveTo(pts[0].x, pts[0].y)
            if (pts.size == 1) {
                path.lineTo(pts[0].x + 0.1f, pts[0].y)
                return path
            }
            for (i in 1 until pts.size - 1) {
                val mx = (pts[i].x + pts[i + 1].x) / 2f
                val my = (pts[i].y + pts[i + 1].y) / 2f
                path.quadTo(pts[i].x, pts[i].y, mx, my)
            }
            path.lineTo(pts.last().x, pts.last().y)
            return path
        }

        override fun onDraw(c: Canvas) {
            val gy = height * 0.72f
            c.drawLine(12f * d, gy, width - 12f * d, gy, guide)
            if (strokes.isEmpty() && current == null) {
                c.drawText(hint, width / 2f, height / 2f, hintPaint)
            }
            for (s in strokes) c.drawPath(pathOf(s), ink)
            current?.let { c.drawPath(pathOf(it), ink) }
        }
    }
}
