package com.example.persianfontkeyboard.dictionary

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import java.io.File

/**
 * پنل میکروفونِ کادر نوشتنِ «تالار عمومی آفلاین» مثل تلگرام:
 * ضبط صدا با زمان‌سنج و «انصراف»، چیپ‌های ⚙ تنظیمات موتور گفتار و زبان، و دکمهٔ گردِ ارسال.
 * کاربر انتخاب می‌کند چه فرستاده شود: فقط متنِ گفتار، فقط وویس، یا هر دو (وویس با متنش).
 *
 * متن با همان «موتور تبدیل صدا به متن» فرهنگ واژگان ساخته می‌شود ([OfflineTalarMedia.transcribe]) که با فایل کار می‌کند؛
 * پس متن پس از پایان ضبط می‌آید (نه هم‌زمان با گفتن)، و پیش از ارسال قابل ویرایش است.
 */
class OfflineTalarVoiceSheet(
    private val act: AppCompatActivity,
    private val askMicPerm: ((Boolean) -> Unit) -> Unit,
    private val sendVoice: (OfflineAttach, String) -> OfflineTalarEngine.SendResult,
    private val sendText: (String) -> OfflineTalarEngine.SendResult
) {
    private enum class State { RECORDING, TRANSCRIBING, READY }
    private enum class Mode { TEXT, VOICE, BOTH }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = act.getSharedPreferences("talar_voice_ui", android.content.Context.MODE_PRIVATE)

    private var dialog: Dialog? = null
    private var rec: OfflineTalarMedia.VoiceRec? = null
    private var recorded: File? = null
    private var sttCancel: OfflineTalarMedia.SttCancel? = null
    private var state = State.RECORDING
    private var mode = Mode.VOICE

    private lateinit var field: EditText
    private lateinit var timer: TextView
    private lateinit var dot: View
    private lateinit var fab: TextView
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
        if (!OfflineTalarEngine.isRunning()) {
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
        val r = OfflineTalarMedia.VoiceRec(act)
        try {
            r.start()
        } catch (e: Exception) {
            toast(AppLang.t("شروع ضبط ممکن نشد.", "Couldn't start recording.") + " " + (e.message ?: ""))
            return
        }
        rec = r
        r.onAutoStop = { if (state == State.RECORDING) onFab() }
        state = State.RECORDING
        recorded = null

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

        fab = text("➤", 24f, onAccent(), bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent()) }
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
    }

    // ------------------------------------------------------------------ نمایش

    private val tick = object : Runnable {
        override fun run() {
            val r = rec
            if (dialog?.isShowing != true || state != State.RECORDING || r == null) return
            timer.text = OfflineTalarMedia.durText(r.elapsedMs())
            dot.alpha = if ((r.elapsedMs() / 500) % 2L == 0L) 1f else 0.25f
            main.postDelayed(this, 200L)
        }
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
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }

    private fun setMode(m: Mode) {
        mode = m
        prefs.edit().putInt("mode", when (m) { Mode.TEXT -> 0; Mode.VOICE -> 1; Mode.BOTH -> 2 }).apply()
        refreshModeChips()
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
                fab.text = if (mode == Mode.VOICE) "➤" else "✓"
                fab.alpha = 1f
                field.hint = if (mode == Mode.VOICE)
                    AppLang.t("فقط وویس فرستاده می‌شود. برای متن، «هر دو» یا «فقط متن» را بزنید.", "Only the voice message is sent. Pick “Both” or “Text only” for text.")
                else
                    AppLang.t("با زدن ✓ ضبط تمام و گفتار به متن تبدیل می‌شود؛ بعد می‌توانید ویرایش و ارسال کنید.", "Tap ✓ to stop and turn your speech into text; then edit and send.")
            }
            State.TRANSCRIBING -> {
                fab.alpha = 0.4f
                field.hint = AppLang.t("⏳ در حال تبدیل گفتار به متن…", "⏳ Turning your speech into text…")
            }
            State.READY -> {
                fab.text = "➤"
                fab.alpha = 1f
                field.hint = AppLang.t("متن را بنویسید یا ویرایش کنید…", "Write or edit the text…")
            }
        }
    }

    // ------------------------------------------------------------------ دکمهٔ ارسال

    private fun onFab() {
        when (state) {
            State.RECORDING -> {
                main.removeCallbacks(tick)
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
            State.READY -> finish()
            State.TRANSCRIBING -> Unit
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
        field.isEnabled = false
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
                field.isEnabled = true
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
        val f = recorded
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
            Mode.VOICE -> if (f != null) sendVoiceFile(f, "")
            Mode.BOTH -> if (f != null) sendVoiceFile(f, t)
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
        try { rec?.cancel() } catch (_: Throwable) { }
        rec = null
        recorded?.delete()
        recorded = null
    }
}
