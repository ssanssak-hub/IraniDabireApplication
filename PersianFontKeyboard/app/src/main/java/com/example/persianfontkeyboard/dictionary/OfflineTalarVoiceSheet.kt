package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.WordHighlight
import java.io.File

/**
 * پنل میکروفونِ کادر نوشتنِ «تالار عمومی آفلاین» مثل تلگرام:
 * ضبط صدا با زمان‌سنج و «انصراف»، چیپ‌های ⚙ تنظیمات موتور گفتار و زبان، و دکمهٔ گردِ ارسال.
 * کاربر انتخاب می‌کند چه فرستاده شود: فقط متنِ گفتار، فقط وویس، یا هر دو (وویس با متنش).
 *
 * «فقط متن» و «هر دو»: هم‌زمان با ضبط، گفتار همان لحظه به متن تبدیل می‌شود و در کادر می‌نشیند
 * (همان تشخیص‌گر جریانی ترجمهٔ زندهٔ استودیو فیلم با موتورِ انتخاب‌شده در «موتور تبدیل صدا به متن»؛
 * هایلایت کلمهٔ در حال گفته‌شدن هم از «تنظیمات دوبله و ترجمه» پیروی می‌کند). پس از پایان ضبط متن قابل ویرایش است.
 * «هر دو»: وویس با متنش به‌صورت شرح (کپشن) وویس فرستاده می‌شود. «فقط وویس»: همان وویس.
 *
 * اگر موتور زنده روی دستگاه نباشد یا بالا نیاید، مثل قبل متن پس از پایان ضبط از روی فایل ساخته می‌شود.
 */
class OfflineTalarVoiceSheet(
    private val act: AppCompatActivity,
    private val askMicPerm: ((Boolean) -> Unit) -> Unit,
    private val sendVoice: (OfflineAttach, String) -> OfflineTalarEngine.SendResult,
    private val sendText: (String) -> OfflineTalarEngine.SendResult
) {
    /** آیا الان می‌شود فرستاد؟ (تالار آنلاین همیشه true می‌گذارد) */
    var canSend: () -> Boolean = { OfflineTalarEngine.isRunning() }

    private enum class State { RECORDING, TRANSCRIBING, READY }
    private enum class Mode { TEXT, VOICE, BOTH }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = act.getSharedPreferences("talar_voice_ui", android.content.Context.MODE_PRIVATE)

    private var dialog: Dialog? = null
    private var rec: OfflineTalarMedia.VoiceRec? = null          // ضبط‌کنندهٔ قدیمی (فقط اگر ضبط PCM راه نیفتد)
    private var pcmRec: OfflineTalarPcmRecorder? = null
    private var pcmData: ShortArray? = null
    private var live: OfflineTalarLiveStt? = null
    private var liveWarned = false
    private var recorded: File? = null
    private var sttCancel: OfflineTalarMedia.SttCancel? = null
    private var state = State.RECORDING
    private var mode = Mode.VOICE

    private lateinit var field: EditText
    private lateinit var timer: TextView
    private lateinit var dot: View
    private lateinit var fab: ImageView
    private lateinit var hlChip: TextView
    private lateinit var langChip: TextView
    private val modeChips = LinkedHashMap<Mode, TextView>()

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun fg(): Int = TextColorManager.getColor(act)
    private fun sec(): Int = ThemeManager.themeColor(act, R.attr.appSecondaryText)
    private fun accent(): Int = ThemeManager.themeColor(act, R.attr.appAccent)
    private fun onAccent(): Int = ThemeManager.themeColor(act, R.attr.appOnAccent)
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    private fun text(s: String, sp: Float, color: Int = fg(), bold: Boolean = false): TextView = TextView(act).apply {
        this.text = s
        textSize = sp
        setTextColor(color)
        textDirection = AppLang.textDirection
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun chipBg(selected: Boolean) = GradientDrawable().apply {
        setColor(if (selected) accent() else Color.argb(45, 128, 128, 128))
        cornerRadius = dp(20).toFloat()
    }

    // ------------------------------------------------------------------ شروع

    fun show() {
        if (!canSend()) {
            toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
            return
        }
        askMicPerm { ok ->
            if (!ok) toast(AppLang.t("برای ضبط وویس مجوز میکروفون لازم است.", "The microphone permission is needed to record."))
            else open()
        }
    }

    private fun open() {
        if (dialog?.isShowing == true) return
        mode = when (prefs.getInt("mode", 1)) { 0 -> Mode.TEXT; 2 -> Mode.BOTH; else -> Mode.VOICE }
        // ضبط PCM: همان صدا هم وویس می‌شود و هم (در صورت نیاز) زنده به متن تبدیل می‌شود
        val pr = OfflineTalarPcmRecorder(act)
        var started = false
        try {
            pr.start()
            started = true
        } catch (_: Throwable) {
        }
        if (started) {
            pcmRec = pr
            pr.onAutoStop = { if (state == State.RECORDING) onFab() }
        } else {
            // برگشت به ضبط‌کنندهٔ قدیمی: وویس درست کار می‌کند ولی متن پس از پایان ضبط ساخته می‌شود
            pcmRec = null
            val r = OfflineTalarMedia.VoiceRec(act)
            try {
                r.start()
            } catch (e: Exception) {
                toast(AppLang.t("شروع ضبط ممکن نشد.", "Couldn't start recording.") + " " + (e.message ?: ""))
                return
            }
            rec = r
            r.onAutoStop = { if (state == State.RECORDING) onFab() }
        }
        state = State.RECORDING
        recorded = null
        pcmData = null
        live = null
        liveWarned = false

        val d = Dialog(act)
        dialog = d
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setCanceledOnTouchOutside(false)

        val rr = dp(20).toFloat()
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(14))
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(act, R.attr.appSurface))
                cornerRadii = floatArrayOf(rr, rr, rr, rr, 0f, 0f, 0f, 0f)
            }
        }

        // ردیف چیپ‌ها: ⚙ و زبان
        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val gear = text("⚙", 16f, fg(), bold = true).apply {
            gravity = Gravity.CENTER
            background = chipBg(false)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { act.startActivity(Intent(act, SttEngineActivity::class.java)) }
        }
        chips.addView(gear)
        langChip = text("", 13f, fg(), bold = true).apply {
            gravity = Gravity.CENTER
            background = chipBg(false)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { chooseLanguage() }
        }
        chips.addView(langChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        refreshLangChip()
        // ✨ هایلایت کلمهٔ در حال گفته‌شدن؛ همان کلید «تنظیمات دوبله و ترجمه» در استودیو فیلم
        hlChip = text("✨", 16f, fg(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            contentDescription = AppLang.t("هایلایت کلمهٔ در حال گفته‌شدن", "Highlight the word being spoken")
            setOnClickListener {
                val on = !LiveTranslateSettings.highlightEnabled(act)
                LiveTranslateSettings.setHighlightEnabled(act, on)
                refreshHlChip()
                refreshLiveField()
                toast(
                    if (on) AppLang.t("هایلایت روشن شد (تنظیمات دوبله و ترجمه).", "Highlight on (Dubbing & translation settings).")
                    else AppLang.t("هایلایت خاموش شد (تنظیمات دوبله و ترجمه).", "Highlight off (Dubbing & translation settings).")
                )
            }
        }
        chips.addView(hlChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        refreshHlChip()
        root.addView(chips)

        // چه چیزی فرستاده شود
        val modes = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        fun addMode(m: Mode, label: String) {
            val c = text(label, 12.5f, fg(), bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setOnClickListener { setMode(m) }
            }
            modeChips[m] = c
            modes.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        }
        addMode(Mode.TEXT, "💬 " + AppLang.t("فقط متن", "Text only"))
        addMode(Mode.VOICE, "🎙 " + AppLang.t("فقط وویس", "Voice only"))
        addMode(Mode.BOTH, "🎙💬 " + AppLang.t("هر دو", "Both"))
        root.addView(modes, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        // کادر متن
        field = EditText(act).apply {
            setTextColor(fg())
            setHintTextColor(sec())
            textSize = 15f
            textDirection = AppLang.textDirection
            gravity = Gravity.START or Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 5
            filters = arrayOf(InputFilter.LengthFilter(OfflineTalarProtocol.MAX_TEXT))
            isEnabled = false
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.argb(30, 128, 128, 128))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(2), accent())
            }
        }
        root.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        // نوار ضبط + دکمهٔ ارسال
        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { setColor(Color.argb(40, 128, 128, 128)); cornerRadius = dp(26).toFloat() }
        }
        dot = View(act).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(200, 70, 70)) } }
        bar.addView(dot, LinearLayout.LayoutParams(dp(11), dp(11)).apply { marginEnd = dp(10) })
        timer = text(OfflineTalarMedia.durText(0), 15f, fg(), bold = true)
        bar.addView(timer)
        val cancel = text(AppLang.t("انصراف", "Cancel"), 15f, accent(), bold = true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { cleanup(); dialog?.dismiss() }
        }
        bar.addView(cancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // دکمهٔ گرد مثل تلگرام: هواپیمای کاغذی برای ارسال، ✓ برای «پایان ضبط» در حالت متن
        fab = SendIconButton.create(act, 16).apply {
            contentDescription = AppLang.t("ارسال", "Send")
            setOnClickListener { onFab() }
        }
        val bottom = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(bar, LinearLayout.LayoutParams(0, dp(52), 1f))
        bottom.addView(fab, LinearLayout.LayoutParams(dp(60), dp(60)).apply { marginStart = dp(10) })
        root.addView(bottom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        d.setContentView(root)
        d.setOnDismissListener { cleanup() }
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0.35f)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        refreshModeChips()
        updateUi()
        d.show()
        main.post(tick)
        // «فقط متن» یا «هر دو» از همان ثانیهٔ اول زنده به متن تبدیل می‌شود
        startLiveIfNeeded()
    }

    // ------------------------------------------------------------------ نمایش

    private val tick = object : Runnable {
        override fun run() {
            if (dialog?.isShowing != true || state != State.RECORDING) return
            val ms = elapsed()
            timer.text = OfflineTalarMedia.durText(ms)
            dot.alpha = if ((ms / 500) % 2L == 0L) 1f else 0.25f
            main.postDelayed(this, 200L)
        }
    }

    private fun elapsed(): Long = pcmRec?.elapsedMs() ?: rec?.elapsedMs() ?: 0L

    private fun refreshHlChip() {
        val on = LiveTranslateSettings.highlightEnabled(act)
        hlChip.background = chipBg(on)
        hlChip.setTextColor(if (on) onAccent() else fg())
    }

    private fun refreshLangChip() {
        val title = try { SttLanguages.byId(SttSettings.language(act)).title } catch (_: Throwable) { "—" }
        langChip.text = "🌐 " + title.take(16) + " ⌃"
    }

    private fun chooseLanguage() {
        val all = try { SttLanguages.all() } catch (_: Throwable) { emptyList() }
        if (all.isEmpty()) return
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("زبان گفتار", "Speech language"))
            .setItems(all.map { it.title }.toTypedArray()) { _, i ->
                SttSettings.setLanguage(act, all[i].id)
                refreshLangChip()
                // زبان تازه برای متن زنده: موتور از نو (با همهٔ صدای تا اکنون) بالا می‌آید
                if (state == State.RECORDING && live != null) {
                    stopLive()
                    startLiveIfNeeded()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun setMode(m: Mode) {
        mode = m
        prefs.edit().putInt("mode", when (m) { Mode.TEXT -> 0; Mode.VOICE -> 1; Mode.BOTH -> 2 }).apply()
        refreshModeChips()
        if (state == State.RECORDING) {
            if (m == Mode.VOICE) {
                stopLive()
                field.setText("")
            } else {
                startLiveIfNeeded()
            }
        }
        updateUi()
    }

    private fun refreshModeChips() {
        for ((m, c) in modeChips) {
            val sel = m == mode
            c.background = chipBg(sel)
            c.setTextColor(if (sel) onAccent() else fg())
        }
    }

    /** آیکون دکمه و راهنمای کادر، بسته به وضعیت و حالت. */
    private fun updateUi() {
        when (state) {
            State.RECORDING -> {
                fab.setImageResource(if (mode == Mode.VOICE) R.drawable.ic_send_telegram else R.drawable.ic_check_done)
                fab.alpha = 1f
                setFieldEditable(false)
                field.hint = if (mode == Mode.VOICE)
                    AppLang.t("فقط وویس فرستاده می‌شود. برای متن، «هر دو» یا «فقط متن» را بزنید.", "Only the voice message is sent. Pick “Both” or “Text only” for text.")
                else
                    AppLang.t("🎙 بگویید؛ گفتارتان همین‌جا هم‌زمان نوشته می‌شود. با ✓ ضبط تمام می‌شود و می‌توانید ویرایش و ارسال کنید.", "🎙 Speak; your words appear here live. Tap ✓ to stop, then edit and send.")
            }
            State.TRANSCRIBING -> {
                fab.setImageResource(R.drawable.ic_send_telegram)
                fab.alpha = 0.4f
                setFieldEditable(false)
                field.hint = busyHint ?: AppLang.t("⏳ در حال تبدیل گفتار به متن…", "⏳ Turning your speech into text…")
            }
            State.READY -> {
                fab.setImageResource(R.drawable.ic_send_telegram)
                fab.alpha = 1f
                setFieldEditable(true)
                field.hint = AppLang.t("متن را بنویسید یا ویرایش کنید…", "Write or edit the text…")
            }
        }
    }

    private var busyHint: String? = null

    /** در حال ضبط یا پردازش، کادر فقط نمایشی است (رنگ‌ها عادی می‌مانند)؛ بعد از ضبط قابل ویرایش می‌شود. */
    private fun setFieldEditable(on: Boolean) {
        field.isEnabled = true
        field.isFocusable = on
        field.isFocusableInTouchMode = on
        field.isCursorVisible = on
        field.isLongClickable = on
    }

    // ------------------------------------------------------------------ متن زنده

    private fun speechCode(): String = try { SttLanguages.byId(SttSettings.language(act)).recog } catch (_: Throwable) { "auto" }

    /** اگر حالت «متن» یا «هر دو» است و هنوز موتور زنده نداریم، آن را بالا می‌آورد و صدای تا اکنون را به آن می‌دهد. */
    private fun startLiveIfNeeded() {
        val pr = pcmRec ?: return
        if (mode == Mode.VOICE || live != null || state != State.RECORDING) return
        val l = try { OfflineTalarLiveStt.open(act, speechCode()) } catch (_: Throwable) { null }
        if (l == null) {
            if (!liveWarned) {
                liveWarned = true
                toast(AppLang.t(
                    "موتور تبدیل صدا به متن نصب نیست؛ متن پس از پایان ضبط ساخته می‌شود. در ⚙ یک موتور بگیرید تا متن زنده شود.",
                    "No speech-to-text engine is installed; the text is made after you stop. Get one in ⚙ for live text."
                ))
            }
            return
        }
        live = l
        l.onChange = { refreshLiveField() }
        l.onError = { msg ->
            if (live === l) {
                live = null
                pcmRec?.detach()
                if (!liveWarned) {
                    liveWarned = true
                    toast(msg + "\n" + AppLang.t("متن پس از پایان ضبط ساخته می‌شود.", "The text will be made after you stop."))
                }
            }
        }
        pr.attach { pcm -> l.feed(pcm) }
        refreshLiveField()
    }

    private fun stopLive() {
        live?.cancel()
        live = null
        pcmRec?.detach()
    }

    /** متن زنده را در کادر می‌گذارد: نیمه‌کاره کم‌رنگ، و کلمهٔ در حال گفته‌شدن هایلایت (اگر در تنظیمات روشن باشد). */
    private fun refreshLiveField() {
        val l = live ?: return
        if (state != State.RECORDING || dialog?.isShowing != true) return
        val buf = l.buffer
        val txt = buf.text()
        val sb = SpannableStringBuilder(txt)
        buf.partialRange()?.let { sb.setSpan(ForegroundColorSpan(sec()), it[0], it[1].coerceAtMost(txt.length), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        if (LiveTranslateSettings.highlightEnabled(act) && WordHighlight.applies(LiveTranslateSettings.highlightMode(act), true)) {
            buf.currentWordRange()?.let {
                val a = accent()
                sb.setSpan(BackgroundColorSpan(Color.argb(95, Color.red(a), Color.green(a), Color.blue(a))), it[0], it[1].coerceAtMost(txt.length), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), it[0], it[1].coerceAtMost(txt.length), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        field.setText(sb)
        field.setSelection(field.text.length)
    }

    // ------------------------------------------------------------------ دکمهٔ ارسال

    private fun onFab() {
        when (state) {
            State.RECORDING -> {
                main.removeCallbacks(tick)
                val pr = pcmRec
                if (pr != null) stopPcm(pr) else stopLegacy()
            }
            State.READY -> finish()
            State.TRANSCRIBING -> Unit
        }
    }

    /** پایان ضبط PCM: وویس و متن زنده از همان صدا می‌آیند. */
    private fun stopPcm(pr: OfflineTalarPcmRecorder) {
        val pcm = pr.stop()
        if (pcm == null) {
            toast(AppLang.t("ضبط خیلی کوتاه بود؛ دوباره بگویید.", "Too short; try again."))
            // ضبط از نو، با متن زندهٔ تازه
            stopLive()
            field.setText("")
            try {
                pr.start()
                pr.onAutoStop = { if (state == State.RECORDING) onFab() }
                startLiveIfNeeded()
                main.post(tick)
            } catch (_: Throwable) { cleanup(); dialog?.dismiss() }
            return
        }
        pcmData = pcm
        timer.text = OfflineTalarMedia.durText(pcm.size * 1000L / OfflineTalarPcmRecorder.RATE)
        dot.alpha = 1f
        if (mode == Mode.VOICE) {
            // فقط وویس: همان لحظه آماده و فرستاده می‌شود
            stopLive()
            busyState(AppLang.t("⏳ آماده‌سازی وویس…", "⏳ Preparing the voice message…"))
            withVoiceFile(pcm) { f -> if (f != null) sendVoiceFile(f, "") else failVoice() }
            return
        }
        // متن / هر دو: موتور زنده هرچه مانده را نهایی می‌کند
        busyState(AppLang.t("⏳ پایان‌دادن به متن…", "⏳ Finishing the text…"))
        val l = live
        val proceed: () -> Unit = proceed@{
            if (dialog?.isShowing != true || state != State.TRANSCRIBING) return@proceed
            run {
                val liveText = l?.buffer?.text().orEmpty()
                if (liveText.isNotBlank()) {
                    live = null
                    enterReady(liveText)
                } else {
                    // موتور زنده نبود یا چیزی نشنید: مثل قبل، متن از روی فایلِ ضبط‌شده ساخته می‌شود
                    live = null
                    busyHint = null
                    withVoiceFile(pcm) { f -> if (f != null) transcribe(f) else failVoice() }
                }
            }
        }
        if (l != null) l.finish { proceed() } else proceed()
    }

    /** ضبط‌کنندهٔ قدیمی (MediaRecorder): فقط وقتی PCM راه نیفتاده بود. */
    private fun stopLegacy() {
        val f = rec?.stop()
        if (f == null) {
            toast(AppLang.t("ضبط خیلی کوتاه بود؛ دوباره بگویید.", "Too short; try again."))
            try { rec?.start(); main.post(tick) } catch (_: Exception) { cleanup(); dialog?.dismiss() }
            return
        }
        recorded = f
        timer.text = OfflineTalarMedia.durText(durationOf(f))
        dot.alpha = 1f
        if (mode == Mode.VOICE) sendVoiceFile(f, "") else transcribe(f)
    }

    private fun busyState(msg: String) {
        state = State.TRANSCRIBING
        busyHint = msg
        updateUi()
    }

    private fun enterReady(text: String) {
        busyHint = null
        state = State.READY
        updateUi()
        field.setText(text.take(OfflineTalarProtocol.MAX_TEXT))
        field.setSelection(field.text.length)
    }

    private fun failVoice() {
        busyHint = null
        toast(AppLang.t("آماده‌سازی وویس ناموفق بود.", "Preparing the voice message failed."))
        cleanup()
        dialog?.dismiss()
    }

    /** فایل وویس (m4a) را از PCM می‌سازد یا اگر پیش‌تر ساخته شده همان را می‌دهد. [cb] روی نخ اصلی. */
    private fun withVoiceFile(pcm: ShortArray, cb: (File?) -> Unit) {
        recorded?.let { cb(it); return }
        OfflineTalarMedia.io.execute {
            val f = OfflineTalarPcmRecorder.encodeToM4a(act, pcm)
            act.runOnUiThread {
                if (dialog?.isShowing != true) { f?.delete(); return@runOnUiThread }
                if (f != null) recorded = f
                cb(f)
            }
        }
    }

    private fun durationOf(f: File): Long = try {
        val mmr = android.media.MediaMetadataRetriever()
        mmr.setDataSource(f.absolutePath)
        val ms = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        mmr.release()
        ms
    } catch (_: Throwable) {
        0L
    }

    private fun transcribe(f: File) {
        state = State.TRANSCRIBING
        busyHint = null
        updateUi()
        val cancel = OfflineTalarMedia.SttCancel()
        sttCancel = cancel
        OfflineTalarMedia.io.execute {
            var result = ""
            var err: String? = null
            try {
                result = OfflineTalarMedia.transcribe(act, f, cancel) { _, msg ->
                    act.runOnUiThread { if (state == State.TRANSCRIBING && dialog?.isShowing == true) field.hint = "⏳ $msg" }
                }
            } catch (t: Throwable) {
                if (!cancel.cancelled) err = t.message ?: AppLang.t("تبدیل گفتار به متن ناموفق بود.", "Speech to text failed.")
            }
            act.runOnUiThread {
                if (cancel.cancelled || dialog?.isShowing != true) return@runOnUiThread
                state = State.READY
                updateUi()
                if (result.isNotBlank()) {
                    field.setText(result.take(OfflineTalarProtocol.MAX_TEXT))
                    field.setSelection(field.text.length)
                } else {
                    toast(err ?: AppLang.t("گفتاری شناخته نشد؛ می‌توانید متن را بنویسید یا فقط وویس بفرستید.", "No speech was recognized; type the text or send only the voice."))
                }
            }
        }
    }

    private fun finish() {
        val t = field.text.toString().trim()
        when (mode) {
            Mode.TEXT -> {
                if (t.isEmpty()) {
                    toast(AppLang.t("متنی برای ارسال نیست.", "There's no text to send."))
                    return
                }
                if (report(sendText(t))) {
                    cleanup()
                    dialog?.dismiss()
                }
            }
            // «هر دو» = وویس با متنش به‌عنوان شرح (کپشن)؛ «فقط وویس» (اگر در همین مرحله انتخاب شد) = وویس بدون شرح
            Mode.VOICE, Mode.BOTH -> {
                val caption = if (mode == Mode.BOTH) t else ""
                val f = recorded
                val pcm = pcmData
                if (f != null) {
                    sendVoiceFile(f, caption)
                } else if (pcm != null) {
                    busyState(AppLang.t("⏳ آماده‌سازی وویس…", "⏳ Preparing the voice message…"))
                    withVoiceFile(pcm) { file -> if (file != null) sendVoiceFile(file, caption) else failVoice() }
                }
            }
        }
    }

    /** وویس را آماده و می‌فرستد؛ [caption] همان متنِ همراه وویس است. */
    private fun sendVoiceFile(f: File, caption: String) {
        recorded = null          // فایل از این به بعد دست آماده‌سازی است، نه پاک‌سازی پنل
        cleanup()
        dialog?.dismiss()
        OfflineTalarMedia.io.execute {
            try {
                val p = OfflineTalarMedia.prepareVoice(act, f)
                act.runOnUiThread { report(sendVoice(p.att, caption)) }
            } catch (e: Throwable) {
                act.runOnUiThread { toast(e.message ?: AppLang.t("آماده‌سازی وویس ناموفق بود.", "Preparing the voice message failed.")) }
            }
        }
    }

    private fun report(r: OfflineTalarEngine.SendResult): Boolean = when (r) {
        OfflineTalarEngine.SendResult.OK -> true
        OfflineTalarEngine.SendResult.NOT_RUNNING -> {
            toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
            false
        }
        OfflineTalarEngine.SendResult.TOO_FAST -> {
            toast(AppLang.t("کمی آهسته‌تر بفرستید.", "Please send a bit slower."))
            false
        }
        else -> {
            toast(AppLang.t("ارسال نشد.", "Couldn't send."))
            false
        }
    }

    private fun cleanup() {
        main.removeCallbacks(tick)
        sttCancel?.cancelled = true
        sttCancel = null
        stopLive()
        try { pcmRec?.cancel() } catch (_: Throwable) { }
        pcmRec = null
        pcmData = null
        try { rec?.cancel() } catch (_: Throwable) { }
        rec = null
        recorded?.delete()
        recorded = null
    }
}
