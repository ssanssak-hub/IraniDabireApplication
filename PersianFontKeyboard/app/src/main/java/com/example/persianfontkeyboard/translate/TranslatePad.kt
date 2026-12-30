package com.example.persianfontkeyboard.translate

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.AddEditWordActivity
import com.example.persianfontkeyboard.dictionary.SttDialog
import com.example.persianfontkeyboard.dictionary.WordDetailActivity
import com.example.persianfontkeyboard.dictionary.ThemedSpinnerAdapter
import com.example.persianfontkeyboard.dictionary.VoiceInputButtons
import com.example.persianfontkeyboard.dictionary.WrapLayout
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.withContext

/**
 * صفحهٔ کار مترجم: انتخاب زبان مبدأ/مقصد، جعبهٔ متن، نتیجه و دکمه‌ها (کپی، خواندن، ⭐، جایگزین/افزودن، مقایسه، اصلاح).
 * هم داخل صفحهٔ «موتور ترجمه» و هم داخل پنجرهٔ سریع آیکون‌های ترجمه استفاده می‌شود.
 *
 * «ترجمهٔ لحظه‌ای»: وقتی روشن باشد ([TranslateSettings.liveTyping])، با هر تغییر متن مبدأ (پس از چند صدم ثانیه مکث)
 * خودکار ترجمه می‌شود و لازم نیست دکمهٔ «ترجمه» زده شود. ترجمه‌های نیمه‌کاره در تاریخچه ذخیره نمی‌شوند.
 *
 * @param place شناسهٔ جایی که صدا زده شده (برای زبان مقصد اختصاصی هر بخش؛ «engine» = خود صفحهٔ موتور ترجمه)
 * @param target اگر داده شود، دکمه‌های «جایگزین کردن / افزودن» نتیجه را در همین کادر می‌نویسند
 * @param stt اگر داده شود، میکروفون و بلندگو زیر کادر متن می‌آید
 * @param saveLangChoice انتخاب زبان‌ها در تنظیمات کلی ذخیره شود؟ (فقط در صفحهٔ موتور ترجمه)
 */
class TranslatePad(
    private val act: Activity,
    private val scope: CoroutineScope,
    private val place: String,
    private val target: EditText? = null,
    private val stt: SttDialog? = null,
    private val saveLangChoice: Boolean = false,
    private val onOpenSettings: (() -> Unit)? = null
) : LinearLayout(act) {

    val sourceBox = EditText(act)
    private val fromSpin = Spinner(act)
    private val toSpin = Spinner(act)
    private val outView = TextView(act)
    private val infoView = TextView(act)
    private val progress = ProgressBar(act)
    private val liveSwitch = SwitchCompat(act)
    private val translateBtn: Button
    private val starBtn: Button
    private val tableBtn: Button

    private val fromCodes = TranslateLangs.sourceCodes()
    private val toCodes = TranslateLangs.targetCodes()
    private var job: Job? = null
    private var last: TranslateEngine.Result? = null
    private var lastSrc: String = ""

    /** وقتی متن یا زبان با کد عوض می‌شود (نه با دست کاربر)، ترجمهٔ لحظه‌ای نباید راه بیفتد. */
    private var muteLive = false

    /** آخرین ترجمهٔ لحظه‌ای انجام‌شده («متن|مبدأ|مقصد») تا همان متن دوباره ترجمه نشود. */
    private var liveKey = ""

    /** کاربر با دست روی انتخاب‌گر زبان زده است؟ (برای فرق گذاشتن با انتخاب برنامه‌ای) */
    private var langTouched = false

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun col(attr: Int): Int = ThemeManager.themeColor(act, attr)
    private fun round(fill: Int, stroke: Int = 0, r: Int = 10): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun btn(text: String, filled: Boolean = false, onClick: () -> Unit): Button = Button(act).apply {
        this.text = text
        textSize = 12f
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        if (filled) {
            setTextColor(col(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(col(R.attr.appAccent))
        } else {
            setTextColor(TextColorManager.getColor(act))
            backgroundTintList = ColorStateList.valueOf(col(R.attr.appSurface))
        }
        setOnClickListener { onClick() }
    }

    private fun wrapRow(): WrapLayout = WrapLayout(act).apply {
        hSpacing = dp(6)
        vSpacing = 0
    }

    private fun fromCode(): String = fromCodes[fromSpin.selectedItemPosition.coerceIn(0, fromCodes.size - 1)]
    private fun toCode(): String = toCodes[toSpin.selectedItemPosition.coerceIn(0, toCodes.size - 1)]

    init {
        orientation = VERTICAL
        layoutDirection = AppLang.layoutDirection
        setPadding(dp(10), dp(6), dp(10), dp(6))
        val txt = TextColorManager.getColor(act)
        val sec = col(R.attr.appSecondaryText)
        val surface = col(R.attr.appSurface)

        // ── زبان‌ها ──
        fromSpin.adapter = ThemedSpinnerAdapter(act, fromCodes.map { TranslateLangs.nameOf(it) }, txt, surface)
        toSpin.adapter = ThemedSpinnerAdapter(act, toCodes.map { TranslateLangs.nameOf(it) }, txt, surface)
        fromSpin.background = round(surface, sec)
        toSpin.background = round(surface, sec)
        fromSpin.setSelection(fromCodes.indexOf(TranslateSettings.from(act)).coerceAtLeast(0))
        toSpin.setSelection(toCodes.indexOf(TranslateSettings.toFor(act, place)).coerceAtLeast(0))
        val touch = View.OnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) langTouched = true
            false
        }
        fromSpin.setOnTouchListener(touch)
        toSpin.setOnTouchListener(touch)
        val listener = { isFrom: Boolean ->
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (saveLangChoice) {
                        if (isFrom) TranslateSettings.setFrom(act, fromCodes[pos]) else TranslateSettings.setTo(act, toCodes[pos])
                    }
                    // تغییر زبان با دست کاربر: اگر ترجمهٔ لحظه‌ای روشن است، همان متن به زبان تازه ترجمه شود
                    if (langTouched) {
                        langTouched = false
                        liveKey = ""
                        scheduleLive()
                    }
                }

                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        fromSpin.onItemSelectedListener = listener(true)
        toSpin.onItemSelectedListener = listener(false)
        val langRow = LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        langRow.addView(fromSpin, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        langRow.addView(btn("⇄") { swapLangs() }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })
        langRow.addView(toSpin, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(langRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // ── متن مبدأ ──
        sourceBox.apply {
            hint = AppLang.t("متنی را بنویسید یا بچسبانید…", "Type or paste text…")
            setHintTextColor(sec)
            setTextColor(txt)
            textSize = 15f
            minLines = 3
            maxLines = 8
            gravity = Gravity.START or Gravity.TOP
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = round(surface, sec)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        // ترجمهٔ لحظه‌ای: با هر تغییر متن (و پس از مکث کوتاه) خودکار ترجمه می‌شود
        sourceBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!muteLive) scheduleLive()
            }
        })
        addView(sourceBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        if (stt != null) {
            addView(VoiceInputButtons.pair(act, stt, sourceBox, 36), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }

        // ── ترجمهٔ لحظه‌ای (بدون زدن دکمه) ──
        liveSwitch.apply {
            text = AppLang.t(
                "⚡ ترجمهٔ لحظه‌ای هنگام نوشتن (بدون زدن دکمهٔ ترجمه)",
                "⚡ Live translation while typing (no need to tap Translate)"
            )
            textSize = 12.5f
            setTextColor(txt)
            isChecked = TranslateSettings.liveTyping(act)
            setOnCheckedChangeListener { _, on ->
                TranslateSettings.setLiveTyping(act, on)
                liveKey = ""
                if (on) {
                    scheduleLive()
                } else {
                    job?.cancel()
                    setBusy(false)
                }
            }
        }
        addView(liveSwitch, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })

        // ── دکمه‌های اصلی ──
        translateBtn = btn(AppLang.t("🌐 ترجمه", "🌐 Translate"), filled = true) { translateNow() }
        starBtn = btn("☆") { toggleStar() }
        val row1 = wrapRow()
        row1.addView(translateBtn, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row1.addView(btn("📋") { copyResult() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row1.addView(btn("🔊") { speakResult() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row1.addView(starBtn, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        addView(row1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        progress.isIndeterminate = true
        progress.visibility = View.GONE
        addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, dp(6)))

        // ── نتیجه ──
        outView.apply {
            textSize = 16f
            setTextColor(txt)
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            gravity = Gravity.START
            setLineSpacing(0f, 1.2f)
            background = round(surface)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(56)
            hint = AppLang.t("ترجمه اینجا نمایش داده می‌شود", "The translation appears here")
            setHintTextColor(sec)
        }
        addView(outView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        infoView.apply {
            textSize = 11f
            setTextColor(sec)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        addView(infoView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })

        // ── جایگزین / افزودن ──
        if (target != null) {
            val row2 = wrapRow()
            row2.addView(btn(AppLang.t("↩ جایگزین کردن متن", "↩ Replace text")) { applyToTarget(false) }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
            row2.addView(btn(AppLang.t("➕ افزودن زیر متن", "➕ Append below")) { applyToTarget(true) }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
            addView(row2, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }

        // ── ابزارهای بیشتر ──
        val row3 = wrapRow()
        row3.addView(btn(AppLang.t("⚖ مقایسهٔ موتورها", "⚖ Compare engines")) { compare() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row3.addView(btn(AppLang.t("✏ اصلاح ترجمه", "✏ Correct")) { correct() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        tableBtn = btn(AppLang.t("🔤 جدول واژه‌به‌واژه", "🔤 Word-by-word table")) { showTable() }
        tableBtn.visibility = View.GONE
        row3.addView(tableBtn, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row3.addView(btn(AppLang.t("🤝 پیشنهاد به همه", "🤝 Suggest to everyone")) { proposeFix() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        row3.addView(btn(AppLang.t("📖 افزودن به واژه‌نامه", "📖 Add to glossary")) { addGlossary() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        if (place != "engine") {
            row3.addView(btn(AppLang.t("⚙ تنظیمات", "⚙ Settings")) { openSettings() }, MarginLayoutParams(MarginLayoutParams.WRAP_CONTENT, MarginLayoutParams.WRAP_CONTENT))
        }
        addView(row3, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
    }

    /** متن مبدأ با کد گذاشته می‌شود؛ ترجمهٔ لحظه‌ای را راه نمی‌اندازد (خود صدازننده تصمیم می‌گیرد). */
    fun setSource(text: String) {
        muteLive = true
        try {
            sourceBox.setText(text)
            sourceBox.setSelection(sourceBox.text.length)
        } finally {
            muteLive = false
        }
    }

    /** نتیجه‌ای که از تاریخچه انتخاب شده بدون ترجمهٔ دوباره نمایش داده شود. */
    fun showEntry(e: TranslateHistory.Entry) {
        muteLive = true
        try {
            sourceBox.setText(e.src)
        } finally {
            muteLive = false
        }
        job?.cancel()
        setBusy(false)
        liveKey = "${e.src.trim()}|${e.from}|${e.to}"
        val r = TranslateEngine.Result(e.out, e.from, e.to, e.engine, TEngineIds.title(e.engine), TEngineIds.isOffline(e.engine), 0, true)
        selectLang(fromSpin, fromCodes, e.from)
        selectLang(toSpin, toCodes, e.to)
        show(e.src, r, speak = false)
    }

    private fun selectLang(sp: Spinner, codes: List<String>, code: String) {
        val i = codes.indexOf(code)
        if (i >= 0) sp.setSelection(i)
    }

    private fun swapLangs() {
        val f = fromCode()
        val t = toCode()
        val detected = last?.from?.takeIf { it != TranslateLangs.ANCIENT && it != TranslateLangs.AUTO }
        val newTo = if (f == TranslateLangs.AUTO || f == TranslateLangs.ANCIENT) (detected ?: "en") else f
        selectLang(fromSpin, fromCodes, t)
        selectLang(toSpin, toCodes, newTo)
        liveKey = ""
        last?.let {
            muteLive = true
            try {
                sourceBox.setText(it.text)
            } finally {
                muteLive = false
            }
            outView.text = ""
            infoView.text = ""
            last = null
            // با ترجمهٔ لحظه‌ای روشن، متن جابه‌جاشده فوراً به زبان تازه ترجمه می‌شود
            scheduleLive()
        }
    }

    private fun setBusy(b: Boolean) {
        progress.visibility = if (b) View.VISIBLE else View.GONE
        translateBtn.isEnabled = !b
    }

    /**
     * ترجمهٔ لحظه‌ای: پس از مکث کوتاه در نوشتن، متن را بی‌صدا ترجمه می‌کند.
     * هر تغییر تازه کار قبلی را لغو می‌کند؛ ترجمه در تاریخچه ذخیره نمی‌شود و نتیجه بلند خوانده نمی‌شود.
     */
    private fun scheduleLive() {
        if (!TranslateSettings.liveTyping(act)) return
        val text = sourceBox.text.toString().trim()
        job?.cancel()
        if (text.isEmpty()) {
            setBusy(false)
            outView.text = ""
            infoView.text = ""
            last = null
            liveKey = ""
            return
        }
        // یک نویسهٔ لاتین تنها معنایی ندارد؛ منتظر نویسه‌های بعدی می‌مانیم
        if (text.length == 1 && text[0].code < 0x2E80) {
            setBusy(false)
            return
        }
        val from = fromCode()
        val to = toCode()
        val key = "$text|$from|$to"
        if (key == liveKey && last != null) {
            setBusy(false)
            return
        }
        job = scope.launch {
            delay(TranslateSettings.liveDelayMs(act))
            setBusy(true)
            try {
                val r = streaming(text, from, to, record = false)
                liveKey = key
                show(text, r, speak = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                showError(f.message.orEmpty(), f.details)
            } catch (e: Throwable) {
                showError(e.message ?: e.javaClass.simpleName, emptyList())
            } finally {
                setBusy(false)
            }
        }
    }

    /** ترجمه با نمایش کلمه‌به‌کلمه (برای موتورهایی که پشتیبانی می‌کنند). */
    private suspend fun streaming(text: String, from: String, to: String, record: Boolean): TranslateEngine.Result {
        val open = AtomicBoolean(true)
        val me = currentCoroutineContext()[Job]
        return try {
            withContext(PartialSink { part -> outView.post { if (open.get() && me?.isActive == true) outView.text = part } }) {
                TranslateEngine.translate(act, text, from, to, record = record)
            }
        } finally {
            open.set(false)
        }
    }

    fun translateNow() {
        val text = sourceBox.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(act, AppLang.t("ابتدا متنی بنویسید.", "Write some text first."), Toast.LENGTH_SHORT).show()
            return
        }
        job?.cancel()
        setBusy(true)
        outView.text = ""
        infoView.text = ""
        job = scope.launch {
            try {
                val r = streaming(text, fromCode(), toCode(), record = true)
                liveKey = "$text|${fromCode()}|${toCode()}"
                show(text, r)
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                showError(f.message.orEmpty(), f.details)
            } catch (e: Throwable) {
                showError(e.message ?: e.javaClass.simpleName, emptyList())
            } finally {
                setBusy(false)
            }
        }
    }

    private fun show(src: String, r: TranslateEngine.Result, speak: Boolean = true) {
        last = r
        lastSrc = src
        outView.text = r.text
        val parts = ArrayList<String>()
        parts.add(TranslateLangs.nameOf(r.from) + " → " + TranslateLangs.nameOf(r.to))
        if (TranslateSettings.showEngineInfo(act)) {
            parts.add(r.engineTitle + if (r.cached || r.engineId == "same") "" else " · ${r.ms} ms")
        }
        infoView.text = parts.joinToString("\n")
        starBtn.text = if (TranslateHistory.isFav(act, src, r.from, r.to)) "⭐" else "☆"
        tableBtn.visibility = if (r.from == TranslateLangs.ANCIENT) View.VISIBLE else View.GONE
        if (speak && TranslateSettings.autoSpeak(act) && r.engineId != "same") SpeechQuick.speak(act, r.text)
    }

    private fun showError(msg: String, details: List<String>) {
        last = null
        tableBtn.visibility = View.GONE
        outView.text = "⚠ " + msg
        infoView.text = details.joinToString("\n")
    }

    private fun copyResult() {
        val r = last ?: return
        (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("translation", r.text))
        Toast.makeText(act, AppLang.t("ترجمه کپی شد.", "Translation copied."), Toast.LENGTH_SHORT).show()
    }

    private fun speakResult() {
        val r = last ?: return
        SpeechQuick.speak(act, r.text)
    }

    private fun toggleStar() {
        val r = last ?: return
        if (TranslateHistory.find(act, lastSrc, r.from, r.to) == null) {
            TranslateHistory.add(act, lastSrc, r.text, r.from, r.to, r.engineId)
        }
        val fav = TranslateHistory.toggleFav(act, lastSrc, r.from, r.to)
        starBtn.text = if (fav) "⭐" else "☆"
    }

    private fun applyToTarget(append: Boolean) {
        val r = last ?: run {
            Toast.makeText(act, AppLang.t("ابتدا ترجمه کنید.", "Translate first."), Toast.LENGTH_SHORT).show()
            return
        }
        val box = target ?: return
        applyText(box, r.text, append)
        Toast.makeText(
            act,
            if (append) AppLang.t("ترجمه زیر متن اضافه شد.", "The translation was appended.")
            else AppLang.t("متن با ترجمه جایگزین شد.", "The text was replaced with the translation."),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openSettings() {
        val cb = onOpenSettings
        if (cb != null) cb() else act.startActivity(Intent(act, TranslateEngineActivity::class.java))
    }

    // ───────── مقایسهٔ موتورها ─────────

    private fun compare() {
        val text = sourceBox.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(act, AppLang.t("ابتدا متنی بنویسید.", "Write some text first."), Toast.LENGTH_SHORT).show()
            return
        }
        job?.cancel()
        setBusy(true)
        job = scope.launch {
            try {
                val c = TranslateEngine.compare(act, text, fromCode(), toCode())
                showComparison(text, c)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                showError(e.message ?: e.javaClass.simpleName, emptyList())
            } finally {
                setBusy(false)
            }
        }
    }

    private fun showComparison(src: String, c: TranslateEngine.Comparison) {
        val txt = TextColorManager.getColor(act)
        val sec = col(R.attr.appSecondaryText)
        val box = LinearLayout(act).apply {
            orientation = VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        var dlg: AlertDialog? = null
        if (c.results.isEmpty()) {
            box.addView(TextView(act).apply {
                text = AppLang.t("هیچ موتوری ترجمه‌ای نداد.", "No engine returned a translation.")
                setTextColor(txt)
            })
        }
        for (r in c.results) {
            val card = LinearLayout(act).apply {
                orientation = VERTICAL
                background = round(col(R.attr.appSurface))
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            card.addView(TextView(act).apply {
                text = r.engineTitle + if (r.ms > 0) " · ${r.ms} ms" else ""
                textSize = 11.5f
                setTextColor(sec)
            })
            card.addView(TextView(act).apply {
                text = r.text
                textSize = 15f
                setTextColor(txt)
                setTextIsSelectable(true)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                gravity = Gravity.START
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
            card.addView(btn(AppLang.t("✔ همین را بپسند و ذخیره کن", "✔ Use and remember this one")) {
                TranslateEngine.remember(act, src, r.text, r.from, r.to)
                last = r
                lastSrc = src
                outView.text = r.text
                infoView.text = TranslateLangs.nameOf(r.from) + " → " + TranslateLangs.nameOf(r.to) + "\n" + AppLang.t("انتخاب شما (ذخیره‌شده)", "Your pick (saved)")
                dlg?.dismiss()
            })
            box.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }
        if (c.failures.isNotEmpty()) {
            box.addView(TextView(act).apply {
                text = c.failures.joinToString("\n")
                textSize = 11f
                setTextColor(sec)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        }
        dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("⚖ مقایسهٔ موتورها", "⚖ Engine comparison"))
            .setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.showStyled()
    }

    // ───────── اصلاح دستی ─────────

    private fun correct() {
        val r = last ?: run {
            Toast.makeText(act, AppLang.t("ابتدا ترجمه کنید.", "Translate first."), Toast.LENGTH_SHORT).show()
            return
        }
        val edit = EditText(act).apply {
            setText(r.text)
            setTextColor(TextColorManager.getColor(act))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            minLines = 3
            gravity = Gravity.START or Gravity.TOP
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("✏ اصلاح ترجمه", "✏ Correct the translation"))
            .setMessage(AppLang.t("دفعهٔ بعد برای همین متن، همین ترجمه نشان داده می‌شود.", "Next time this exact text shows this translation."))
            .setView(edit)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val fixed = edit.text.toString().trim()
                if (fixed.isNotEmpty()) {
                    TranslateEngine.remember(act, lastSrc, fixed, r.from, r.to)
                    last = TranslateEngine.Result(fixed, r.from, r.to, "user", AppLang.t("اصلاح شما (ذخیره‌شده)", "Your correction (saved)"), true, 0, true)
                    outView.text = fixed
                    infoView.text = TranslateLangs.nameOf(r.from) + " → " + TranslateLangs.nameOf(r.to) + "\n" + AppLang.t("اصلاح شما (ذخیره‌شده)", "Your correction (saved)")
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────── جدول واژه‌به‌واژهٔ متن باستانی ─────────

    private fun showTable() {
        val text = lastSrc.ifBlank { sourceBox.text.toString() }
        if (text.isBlank()) return
        job?.cancel()
        setBusy(true)
        job = scope.launch {
            try {
                showTableDialog(AncientWordTable.build(act, text))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                showError(e.message ?: e.javaClass.simpleName, emptyList())
            } finally {
                setBusy(false)
            }
        }
    }

    private fun showTableDialog(tb: AncientWordTable.Table) {
        val txt = TextColorManager.getColor(act)
        val sec = col(R.attr.appSecondaryText)
        val box = LinearLayout(act).apply {
            orientation = VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        val found = tb.rows.count { it.entry != null }
        box.addView(TextView(act).apply {
            text = AppLang.t("${tb.rows.size} واژه · ${found} واژه در فرهنگ پیدا شد", "${tb.rows.size} words · $found found in the dictionaries")
            textSize = 12f
            setTextColor(sec)
        })
        for (r in tb.rows) {
            val card = LinearLayout(act).apply {
                orientation = VERTICAL
                background = round(col(R.attr.appSurface))
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            card.addView(TextView(act).apply {
                text = r.word
                textSize = 22f
                setTextColor(txt)
                typeface = AncientGlyphs.baseTypeface(act) ?: android.graphics.Typeface.DEFAULT
                setTextIsSelectable(true)
            })
            card.addView(TextView(act).apply {
                text = listOf(r.latin, r.persian).filter { it.isNotBlank() }.joinToString("  ·  ")
                textSize = 13f
                setTextColor(sec)
            })
            card.addView(TextView(act).apply {
                text = if (r.entry != null)
                    AppLang.t("فارسی: ", "Persian: ") + r.fa.ifBlank { "—" } + "\n" + AppLang.t("انگلیسی: ", "English: ") + r.en.ifBlank { "—" }
                else AppLang.t("— در فرهنگ‌های شما نیست —", "— not in your dictionaries —")
                textSize = 14f
                setTextColor(txt)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
            val e = r.entry
            card.addView(btn(
                if (e != null) AppLang.t("📖 باز کردن واژه", "📖 Open the word") else AppLang.t("➕ افزودن به فرهنگ", "➕ Add to the dictionary")
            ) {
                if (e != null) {
                    act.startActivity(Intent(act, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, e.id))
                } else {
                    act.startActivity(
                        Intent(act, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_TERM, r.word)
                            .putExtra(AddEditWordActivity.EXTRA_PHONETIC, r.latin)
                            .putExtra(AddEditWordActivity.EXTRA_SCRIPT_INDEX, AncientScript.values().indexOf(tb.script))
                    )
                }
            })
            box.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🔤 جدول واژه‌به‌واژه", "🔤 Word-by-word table"))
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("کپی جدول", "Copy table")) { _, _ ->
                val tsv = tb.rows.joinToString("\n") { listOf(it.word, it.latin, it.persian, it.fa, it.en).joinToString("\t") }
                (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("table", tsv))
                Toast.makeText(act, AppLang.t("جدول کپی شد.", "Table copied."), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ───────── پیشنهاد به همه (تصحیح‌های جامعه) ─────────

    private fun proposeFix() {
        val r = last ?: run {
            Toast.makeText(act, AppLang.t("ابتدا ترجمه کنید.", "Translate first."), Toast.LENGTH_SHORT).show()
            return
        }
        if (r.engineId == "same" || r.from == TranslateLangs.ANCIENT) {
            Toast.makeText(act, AppLang.t("این ترجمه قابل پیشنهاد نیست.", "This translation can't be suggested."), Toast.LENGTH_SHORT).show()
            return
        }
        if (!com.example.persianfontkeyboard.dictionary.AuthRepository.isSignedIn()) {
            Toast.makeText(act, AppLang.t("برای پیشنهاد به همه ابتدا وارد حساب شوید.", "Sign in first to suggest to everyone."), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🤝 پیشنهاد به همه", "🤝 Suggest to everyone"))
            .setMessage(AppLang.t(
                "این ترجمه برای بازبینی ادمین فرستاده می‌شود. اگر تأیید شود، برای همهٔ کاربران نشان داده می‌شود.\n\n${lastSrc.take(200)}\n⇣\n${r.text.take(300)}",
                "This translation is sent for admin review. If approved, everyone will see it.\n\n${lastSrc.take(200)}\n⇣\n${r.text.take(300)}"
            ))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                scope.launch {
                    val ok = CommunityFixes.propose(lastSrc, r.text, r.from, r.to)
                    Toast.makeText(
                        act,
                        if (ok) AppLang.t("ارسال شد؛ پس از تأیید ادمین برای همه فعال می‌شود.", "Sent; it will be active for everyone after admin approval.")
                        else AppLang.t("ارسال نشد (اینترنت یا طول متن).", "Not sent (internet or text length)."),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────── واژه‌نامهٔ اصطلاحات ─────────

    private fun addGlossary() {
        val to = last?.to ?: toCode()
        fun sel(tv: TextView): String {
            val a = tv.selectionStart
            val b = tv.selectionEnd
            return if (a >= 0 && b > a) tv.text.substring(minOf(a, b), maxOf(a, b)) else ""
        }
        val srcSel = sel(sourceBox).ifBlank { sourceBox.text.toString().trim().takeIf { it.length <= 60 }.orEmpty() }
        val dstSel = sel(outView).ifBlank { last?.text?.takeIf { it.length <= 60 }.orEmpty() }
        val srcE = EditText(act).apply { hint = AppLang.t("اصطلاح در متن مبدأ", "Term in the source text"); setText(srcSel); setTextColor(TextColorManager.getColor(act)) }
        val dstE = EditText(act).apply { hint = AppLang.t("معادل ثابت در ${TranslateLangs.nameOf(to)}", "Fixed equivalent in ${TranslateLangs.nameOf(to)}"); setText(dstSel); setTextColor(TextColorManager.getColor(act)) }
        val wrap = LinearLayout(act).apply {
            orientation = VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(srcE)
            addView(dstE)
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("📖 افزودن به واژه‌نامه", "📖 Add to glossary"))
            .setMessage(AppLang.t("از این به بعد این اصطلاح همیشه با همین معادل ترجمه می‌شود.", "From now on this term is always translated with this equivalent."))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                TranslateGlossary.add(act, srcE.text.toString(), dstE.text.toString(), to)
                Toast.makeText(act, AppLang.t("به واژه‌نامه افزوده شد.", "Added to the glossary."), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    fun cancelAll() {
        job?.cancel()
    }

    companion object {
        /** متن را در [box] می‌نویسد؛ اگر بخشی انتخاب شده همان را عوض می‌کند، وگرنه کل متن را (یا در حالت [append] زیر آن). */
        fun applyText(box: EditText, text: String, append: Boolean) {
            val e = box.text ?: return
            if (append) {
                val sep = if (e.isEmpty() || e.endsWith("\n")) "" else "\n"
                e.append(sep).append(text)
            } else {
                val a = box.selectionStart
                val b = box.selectionEnd
                if (a >= 0 && b >= 0 && a != b) e.replace(minOf(a, b), maxOf(a, b), text) else e.replace(0, e.length, text)
            }
        }
    }
}

/** پنجرهٔ سریعی که با لمس آیکون ترجمه باز می‌شود. */
object TranslateSheet {
    fun show(act: Activity, text: String, place: String, target: EditText? = null, autoRun: Boolean = true): AlertDialog? {
        if (act.isFinishing) return null
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val pad = TranslatePad(act, scope, place, target)
        pad.setSource(text)
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🌐 موتور ترجمه", "🌐 Translation engine"))
            .setView(ScrollView(act).apply { addView(pad) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.setOnDismissListener { scope.cancel() }
        dlg.showStyled()
        if (autoRun && text.isNotBlank()) pad.translateNow()
        return dlg
    }
}
