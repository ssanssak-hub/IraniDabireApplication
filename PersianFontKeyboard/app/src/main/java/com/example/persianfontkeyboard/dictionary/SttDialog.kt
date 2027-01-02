package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/**
 * پنجرهٔ «بگویید تا بنویسم»: ضبط (با پایان خودکار هنگام سکوت) ← تشخیص با [SttEngine] ← انتخاب نتیجه.
 * در هر صفحه‌ای که موتور گفتار (تبدیل متن به صدا) به کار رفته، همین پنجره برای ورودی صوتی هم به کار می‌رود.
 *
 * باید هنگام ساخت صفحه (مثلاً به‌صورت property) ساخته شود: `private val stt = SttDialog(this)`،
 * چون درخواست اجازهٔ میکروفون پیش از شروع صفحه ثبت می‌شود.
 */
class SttDialog(private val act: ComponentActivity) {

    class Pick(val text: String, val word: WordEntity?, val source: Int, val ownScript: Boolean = false) {
        /** متنی که برای جستجو مناسب‌تر است (آوانگاری واژه، وگرنه خود واژه). */
        val searchText: String get() = word?.let { it.phonetic.ifBlank { it.term } } ?: text
    }

    private var pendingStart: (() -> Unit)? = null

    /** جلسهٔ بی‌پنجره‌ای که در حال اجراست؛ با شروع جلسهٔ تازه بسته می‌شود. */
    private var quietSession: Session? = null

    // ثبت درخواست اجازه باید پیش از شروع صفحه انجام شود. وقتی پنجره بعد از شروع صفحه ساخته شود
    // (مثلاً از دکمهٔ میکروفون کیبورد اپ)، ثبت شدنی نیست و به‌جایش اجازه با ActivityCompat خواسته می‌شود.
    private val micPermission: androidx.activity.result.ActivityResultLauncher<String>? = try {
        act.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            val go = pendingStart
            pendingStart = null
            if (ok) go?.invoke()
            else Toast.makeText(
                act,
                AppLang.t("بدون اجازهٔ میکروفون نمی‌توان صدا را شنید.", "Without microphone permission the voice can't be heard."),
                Toast.LENGTH_LONG
            ).show()
        }
    } catch (_: IllegalStateException) {
        null
    }

    /**
     * @param languageId زبان گفتار (پیش‌فرض: تنظیمات)؛ @param scriptKey خط خروجی (پیش‌فرض: تنظیمات)
     * @param preClip اگر فایل صوتی داده شود، ضبط نمی‌شود و همان فایل تشخیص داده می‌شود
     * @param practiceWord اگر داده شود، حالت تمرین تلفظ است: تلفظ کاربر با تلفظ این واژه سنجیده می‌شود
     */
    fun show(
        languageId: String? = null,
        scriptKey: String? = null,
        dictId: String? = null,
        preClip: File? = null,
        practiceWord: WordEntity? = null,
        ownScript: Boolean? = null,
        onPick: ((Pick) -> Unit)? = null
    ) {
        val open = { Session(languageId, scriptKey, dictId, preClip, practiceWord, ownScript, onPick).start() }
        val granted = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (preClip != null || granted) {
            open()
        } else {
            val launcher = micPermission
            if (launcher != null) {
                pendingStart = open
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                androidx.core.app.ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 7421)
                Toast.makeText(
                    act,
                    AppLang.t("اجازهٔ میکروفون را بدهید و دوباره دکمهٔ میکروفون را بزنید.", "Allow the microphone, then tap the microphone button again."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private inner class Session(
        languageId: String?,
        scriptKey: String?,
        dictId: String?,
        private val preClip: File?,
        private val practiceWord: WordEntity?,
        ownScript: Boolean?,
        private val onPick: ((Pick) -> Unit)?
    ) {
        private val handler = Handler(Looper.getMainLooper())
        private val params = SttParams.fromSettings(act, languageId, scriptKey, dictId, ownScript)
        private val lang = SttLanguages.byId(params.langId)
        private val recorder = VoiceRecorder(act)
        private var audio: AudioHelper? = null
        private var job: Job? = null
        private var sr: SpeechRecognizer? = null
        private var dialog: AlertDialog? = null
        private var recording = false
        private var spoke = false
        private var lastLoud = 0L
        private var ownedClip: File? = null
        /** حالت بی‌پنجره: ضبط و تشخیص بدون پنجره (تنظیم «نمایش پنجره» خاموش است). */
        private var quiet = false
        private var toastObj: Toast? = null

        private val fg = TextColorManager.getColor(act)
        private val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        private val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        private val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        private val onAccent = ThemeManager.themeColor(act, R.attr.appOnAccent)

        private lateinit var status: TextView
        private lateinit var meter: ProgressBar
        private lateinit var recBtn: Button
        private lateinit var results: LinearLayout

        private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        private fun text(s: CharSequence, sp: Float, bold: Boolean = false, sec: Boolean = false): TextView = TextView(act).apply {
            text = s
            textSize = sp
            setTextColor(if (sec) secondary else fg)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            textDirection = AppLang.textDirection
        }

        private fun btn(s: CharSequence, filled: Boolean, onClick: () -> Unit): Button = Button(act).apply {
            text = s
            textSize = 12.5f
            isAllCaps = false
            if (filled) {
                setTextColor(onAccent)
                backgroundTintList = ColorStateList.valueOf(accent)
            } else {
                setTextColor(fg)
                backgroundTintList = ColorStateList.valueOf(surface)
            }
            setOnClickListener { onClick() }
        }

        fun start() {
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(8))
            }
            val scriptTitle = if (params.ownScript) AppLang.t("خط خودِ واژه", "the word's own script") else SttScripts.title(params.scriptKey)
            val info = AppLang.t("زبان: ${lang.title}  ·  خط: $scriptTitle", "Language: ${lang.title}  ·  Script: $scriptTitle")
            box.addView(text(info, 11f, sec = true))
            status = text("", 15f, bold = true).apply { gravity = Gravity.CENTER_HORIZONTAL }
            box.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            meter = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
            box.addView(meter, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(10) })
            recBtn = btn(AppLang.t("🎙 شروع", "🎙 Start"), true) { onRecClick() }
            if (preClip == null) box.addView(recBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            results = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            box.addView(results, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(btn(AppLang.t("⚙ تنظیمات", "⚙ Settings"), false) {
                act.startActivity(Intent(act, SttEngineActivity::class.java))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (practiceWord == null && SttSettings.useSystem(act) && SpeechRecognizer.isRecognitionAvailable(act)) {
                row.addView(btn(AppLang.t("🌐 با تشخیص‌دهندهٔ گوشی", "🌐 With the phone recognizer"), false) { startSystem() }, LinearLayout.LayoutParams(0, -2, 1.3f))
            }
            box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

            if (practiceWord == null && preClip == null) {
                box.addView(android.widget.CheckBox(act).apply {
                    text = AppLang.t("دیگر این پنجره را نشان نده", "Don't show this window again")
                    textSize = 12f
                    setTextColor(fg)
                    setOnCheckedChangeListener { _, on ->
                        SttSettings.setShowDialog(act, !on)
                        if (on) Toast.makeText(
                            act,
                            AppLang.t("از «تنظیمات ← موتور تبدیل صدا به متن» دوباره روشن می‌شود.", "You can turn it back on in “Settings → Speech-to-text engine”."),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }

            if (practiceWord == null && preClip == null && !SttSettings.showDialog(act)) {
                startQuiet()
                return
            }
            val scroll = ScrollView(act).apply { addView(box) }
            dialog = AlertDialog.Builder(act)
                .setTitle(if (practiceWord != null) AppLang.t("🎤 سنجش تلفظ", "🎤 Pronunciation check") else AppLang.t("🎤 بگویید تا بنویسم", "🎤 Speak and I'll write"))
                .setView(scroll)
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .setOnDismissListener { cleanup() }
                .showStyled()

            if (preClip != null) process(preClip) else startRecording()
        }

        // ---------------------------------------------------------------- حالت بی‌پنجره

        private fun say(msg: String) {
            if (!SttSettings.quietToast(act) && (msg.startsWith("🎙") || msg.startsWith("⏳") || msg.startsWith("🌐"))) return
            toastObj?.cancel()
            toastObj = Toast.makeText(act, msg, Toast.LENGTH_SHORT).also { it.show() }
        }

        private fun startQuiet() {
            quiet = true
            quietSession?.cleanup()
            quietSession = this
            // وضعیت‌ها به‌جای پنجره، پیام کوتاه می‌شوند
            status.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    val t = s?.toString().orEmpty()
                    if (t.isNotBlank()) say(t)
                }
            })
            startRecording()
        }

        private fun endQuiet() {
            cleanup()
            if (quietSession === this) quietSession = null
        }

        private fun pickCandidate(c: SttCandidate) {
            onPick?.invoke(Pick(c.text, c.word, c.source, params.ownScript && c.word != null))
        }

        private fun handleQuiet(o: SttOutcome) {
            if (o.error != null) {
                status.text = o.error
                endQuiet()
                return
            }
            val idx = SttQuietPolicy.visible(o.candidates.map { it.score }, SttSettings.quietMinShow(act), SttSettings.quietMaxOptions(act))
            val list = idx.map { o.candidates[it] }
            if (list.isEmpty()) {
                status.text = AppLang.t("چیزی پیدا نشد؛ دوباره بگویید.", "Nothing was found; say it again.")
                endQuiet()
                return
            }
            if (SttQuietPolicy.autoPick(SttSettings.quietMode(act), SttSettings.quietMinAuto(act), list[0].score)) {
                pickCandidate(list[0])
                status.text = "✅ ${list[0].text}  ${(list[0].score * 100).toInt()}٪"
                endQuiet()
                return
            }
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(4))
            }
            val meta = SttSettings.quietMeta(act)
            for (c in list) {
                box.addView(candidateButton(c, c === list.first() && o.confident, meta) {
                    pickCandidate(c)
                    dialog?.dismiss()
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            dialog = AlertDialog.Builder(act)
                .setTitle(AppLang.t("🎤 نتیجه را انتخاب کنید", "🎤 Choose a result"))
                .setView(ScrollView(act).apply { addView(box) })
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .setNeutralButton(AppLang.t("پنجرهٔ کامل", "Full window")) { _, _ ->
                    SttSettings.setShowDialog(act, true)
                    Toast.makeText(act, AppLang.t("از دفعهٔ بعد پنجرهٔ کامل نشان داده می‌شود.", "The full window will be shown next time."), Toast.LENGTH_SHORT).show()
                }
                .setOnDismissListener { endQuiet() }
                .showStyled()
        }

        private fun onRecClick() {
            if (recording) stopAndProcess() else startRecording()
        }

        private var noiseFloor = Int.MAX_VALUE

        private val tick = object : Runnable {
            override fun run() {
                if (!recording) return
                val lvl = recorder.level()
                meter.progress = (lvl / 330).coerceAtMost(100)
                val now = SystemClock.elapsedRealtime()
                // maxAmplitude در اولین پرسش صفر است و کف نویز حساب نمی‌شود
                if (lvl > 0) noiseFloor = minOf(noiseFloor, lvl)
                if (lvl > VoiceRecorder.speechThreshold(noiseFloor)) {
                    spoke = true
                    lastLoud = now
                }
                val el = recorder.elapsedMs()
                if ((spoke && now - lastLoud > 1100 && el > 600) || (!spoke && el > 6000)) {
                    stopAndProcess()
                    return
                }
                handler.postDelayed(this, 90)
            }
        }

        private fun startRecording() {
            destroySystem()
            job?.cancel()
            results.removeAllViews()
            audio?.stop()
            try {
                recorder.onAutoStop = { stopAndProcess() }
                recorder.start()
                recording = true
                spoke = false
                noiseFloor = Int.MAX_VALUE
                lastLoud = SystemClock.elapsedRealtime()
                status.text = AppLang.t("🎙 گوش می‌دهم… واژه را بگویید", "🎙 Listening… say the word")
                recBtn.text = AppLang.t("⏹ پایان", "⏹ Stop")
                handler.post(tick)
            } catch (e: Exception) {
                status.text = AppLang.t("ضبط شروع نشد؛ شاید برنامهٔ دیگری از میکروفون استفاده می‌کند.", "Recording didn't start; maybe another app is using the microphone.")
            }
        }

        private fun stopAndProcess() {
            if (!recording) return
            recording = false
            handler.removeCallbacks(tick)
            meter.progress = 0
            recBtn.text = AppLang.t("🔁 دوباره", "🔁 Again")
            val f = recorder.stop()
            if (f == null) {
                status.text = AppLang.t("ضبط خیلی کوتاه بود؛ دوباره بگویید.", "The recording was too short; say it again.")
                return
            }
            ownedClip?.delete()
            ownedClip = f
            process(f)
        }

        private fun process(f: File) {
            status.text = AppLang.t("⏳ در حال تشخیص…", "⏳ Recognizing…")
            results.removeAllViews()
            job?.cancel()
            job = act.lifecycleScope.launch {
                try {
                    val pw = practiceWord
                    if (pw != null) {
                        showPractice(pw, SttEngine.compare(act, f, pw))
                    } else {
                        val out = SttEngine.recognize(act, f, params) { st -> act.runOnUiThread { if (dialog?.isShowing == true) status.text = st } }
                        showOutcome(out)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    status.text = AppLang.t("تشخیص ناموفق بود: ${e.message}", "Recognition failed: ${e.message}")
                }
            }
        }

        private fun badge(src: Int) = when (src) {
            SttEngine.SRC_VOICE -> "🎙"
            SttEngine.SRC_TTS -> "🔈"
            SttEngine.SRC_MODEL -> "🧠"
            SttEngine.SRC_AI -> "✨"
            else -> "🌐"
        }

        /** دکمهٔ یک نتیجه؛ [meta] = نمایش درصد مطابقت، منبع و معنی. */
        private fun candidateButton(c: SttCandidate, primary: Boolean, meta: Boolean, onClick: () -> Unit): Button {
            val meaning = c.word?.let { AppLang.t(it.farsi, it.english.ifBlank { it.farsi }) }.orEmpty()
            val pct = (c.score * 100).toInt()
            val sb = StringBuilder(c.text)
            if (meta) {
                sb.append("\n").append(badge(c.source)).append(" ").append(pct).append("٪")
                if (c.word == null) sb.append("  ").append(AppLang.t("(متن شنیده‌شده)", "(heard text)"))
                if (meaning.isNotBlank()) sb.append("  ·  ").append(meaning)
            } else if (meaning.isNotBlank()) {
                sb.append("\n").append(meaning)
            }
            // خودِ واژه (یا واژه‌های پیداشده) همیشه با «فونت پیش‌فرض اپلیکیشن» نشان داده می‌شود.
            // قبلاً از DictFontPrefs.typeface() استفاده می‌شد که اگر تیک «استفاده از فونت پیش‌فرض گوشی»
            // روشن بود فونت سیستم را می‌داد و نشانه‌های دبیره (مثل پهلوی کتابی روی بلوک عبری) با
            // گلیف‌های عبری سیستم دیده می‌شد. فقط خط اول (خود واژه) فونت اپلیکیشن می‌گیرد؛
            // درصد، منبع و معنی با فونت عادی می‌مانند.
            val useAppFont = c.word != null || params.ownScript || SttScripts.ancient(params.scriptKey) != null
            val label: CharSequence = if (useAppFont) {
                android.text.SpannableString(sb.toString()).apply {
                    val end = c.text.length.coerceAtMost(length)
                    if (end > 0) {
                        val face = com.example.persianfontkeyboard.AncientGlyphs.baseTypeface(act) ?: android.graphics.Typeface.DEFAULT
                        setSpan(AppFaceSpan(face), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        // فونت‌های دبیره‌های باستانی ریزترند؛ کمی بزرگ‌تر خوانده شوند
                        setSpan(android.text.style.RelativeSizeSpan(1.25f), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            } else sb.toString()
            val b = btn(label, primary, onClick)
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            return b
        }

        private fun showOutcome(o: SttOutcome) {
            if (quiet) {
                handleQuiet(o)
                return
            }
            results.removeAllViews()
            if (o.error != null) {
                status.text = o.error
                return
            }
            status.text = AppLang.t("نتیجه را برای نوشتن انتخاب کنید:", "Choose a result to write:")
            for (c in o.candidates) {
                val b = candidateButton(c, c === o.candidates.first() && o.confident, true) {
                    pickCandidate(c)
                    dialog?.dismiss()
                }
                results.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            if (o.steps.isNotEmpty()) {
                results.addView(text(o.steps.joinToString("  ·  "), 10.5f, sec = true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }

        private fun showPractice(w: WordEntity, r: PracticeResult) {
            results.removeAllViews()
            val s = r.similarity
            if (s == null) {
                status.text = AppLang.t(
                    "تلفظ مرجعی برای مقایسه نیست. برای این واژه صدا ضبط کنید یا آوانگاری بنویسید.",
                    "There's no reference pronunciation to compare with. Record audio for this word or write a transcription."
                )
            } else {
                val pct = (s * 100).toInt()
                val kind = if (r.reference == SttEngine.SRC_VOICE) AppLang.t("صدای ضبط‌شدهٔ واژه", "the word's recorded voice") else AppLang.t("تلفظ ماشینی", "the machine pronunciation")
                val advice = when {
                    pct >= 75 -> AppLang.t("عالی! بسیار نزدیک است.", "Great! Very close.")
                    pct >= 50 -> AppLang.t("خوب است؛ یک بار دیگر آهسته‌تر و واضح‌تر امتحان کنید.", "Good; try once more, slower and clearer.")
                    else -> AppLang.t("هنوز فرق دارد؛ تلفظ مرجع را گوش دهید و دوباره بگویید.", "Still different; listen to the reference and say it again.")
                }
                status.text = AppLang.t("شباهت تلفظ شما: ${pct}٪ (با $kind)\n$advice", "Your pronunciation similarity: $pct% (with $kind)\n$advice")
            }
            if (r.heard.isNotBlank()) {
                results.addView(text(AppLang.t("موتور شنید: ${r.heard}", "The engine heard: ${r.heard}"), 12f, sec = true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            }
            results.addView(btn(AppLang.t("🔊 گوش دادن به تلفظ مرجع", "🔊 Listen to the reference"), false) {
                val h = audio ?: AudioHelper(act).also { audio = it }
                h.playWord(w, { Toast.makeText(act, it, Toast.LENGTH_LONG).show() })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }

        // ---------------------------------------------------------------- تشخیص‌دهندهٔ خود گوشی (زنده)

        private fun systemError(code: Int): String = when (code) {
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                AppLang.t("تشخیص‌دهندهٔ گوشی به اینترنت دسترسی ندارد.", "The phone recognizer can't reach the internet.")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                AppLang.t("اجازهٔ میکروفون داده نشده است.", "Microphone permission is missing.")
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                AppLang.t("تشخیص‌دهنده مشغول است؛ چند لحظه بعد دوباره.", "The recognizer is busy; try again in a moment.")
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                AppLang.t("چیزی شنیده نشد؛ بلندتر و واضح‌تر بگویید.", "Nothing was heard; speak louder and more clearly.")
            else -> AppLang.t("تشخیص‌دهندهٔ گوشی خطا داد (کد $code).", "The phone recognizer failed (code $code).")
        }

        private fun destroySystem() {
            try { sr?.destroy() } catch (_: Throwable) { }
            sr = null
        }

        private fun startSystem() {
            if (recording) {
                recording = false
                handler.removeCallbacks(tick)
                recorder.cancel()
            }
            job?.cancel()
            destroySystem()
            audio?.stop()
            results.removeAllViews()
            recBtn.text = AppLang.t("🔁 دوباره", "🔁 Again")
            val r = SpeechRecognizer.createSpeechRecognizer(act)
            sr = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { status.text = AppLang.t("🌐 بگویید…", "🌐 Speak…") }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rms: Float) { meter.progress = ((rms + 2f) * 8f).toInt().coerceIn(0, 100) }
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() { meter.progress = 0; status.text = AppLang.t("⏳ در حال تشخیص…", "⏳ Recognizing…") }
                override fun onError(error: Int) {
                    meter.progress = 0
                    status.text = systemError(error)
                }
                override fun onResults(b: Bundle?) {
                    val list = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    job = act.lifecycleScope.launch {
                        try {
                            val out = SttEngine.fromTexts(act, list, params)
                            val extra = if (out.candidates.none { it.word == null } && list.isNotEmpty())
                                out.candidates + SttCandidate(SttScripts.forText(list[0], params.scriptKey), null, SttEngine.SRC_SYSTEM, 0.3f)
                            else out.candidates
                            showOutcome(SttOutcome(extra, list.firstOrNull().orEmpty(), out.steps, if (extra.isEmpty()) out.error else null))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            status.text = e.message.orEmpty()
                        }
                    }
                }
                override fun onPartialResults(p: Bundle?) = Unit
                override fun onEvent(t: Int, p: Bundle?) = Unit
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                if (lang.recog != "auto") putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.recog)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            }
            try {
                r.startListening(i)
            } catch (e: Throwable) {
                status.text = AppLang.t("تشخیص‌دهندهٔ گوشی شروع نشد.", "The phone recognizer didn't start.")
            }
        }

        fun cleanup() {
            handler.removeCallbacks(tick)
            recording = false
            recorder.cancel()
            job?.cancel()
            destroySystem()
            audio?.release()
            audio = null
            ownedClip?.delete()
            ownedClip = null
        }
    }
}

/** فونت داده‌شده را فقط روی بخشی از متن می‌گذارد (بدون دست‌زدن به بقیهٔ متن). */
private class AppFaceSpan(private val face: android.graphics.Typeface) : android.text.style.MetricAffectingSpan() {
    override fun updateDrawState(tp: android.text.TextPaint) { tp.typeface = face }
    override fun updateMeasureState(tp: android.text.TextPaint) { tp.typeface = face }
}
