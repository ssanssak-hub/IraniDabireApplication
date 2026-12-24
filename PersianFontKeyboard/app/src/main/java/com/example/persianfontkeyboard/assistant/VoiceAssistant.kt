package com.example.persianfontkeyboard.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.SttRecognizers
import com.example.persianfontkeyboard.security.AppLock

/** دکمه ← ضبط تا سکوت ← تشخیص روی گوشی ← دستور. صدا ذخیره و ارسال نمی‌شود. */
class VoiceAssistant(
    private val act: Activity,
    private val onState: (listening: Boolean) -> Unit,
    private val core: AssistantCore,
    private val showDialog: (String?) -> Unit
) {
    @Volatile private var session = 0
    private var busy = false
    private var continuous = false
    private var emptyCount = 0
    private var lastUsed = 0L
    private val gate = WakeGate()
    private var ttsReady = false
    // همهٔ کار با میکروفون فقط روی همین نخ
    private val audioThread = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var openMic: AudioRecord? = null
    private var after: (() -> Unit)? = null
    private var tts: TextToSpeech? = null
    private var confirmDialog: AlertDialog? = null

    private fun ensureVoice() {
        if (tts != null || !AssistantPrefs.flag(act, "speak", false)) return
        tts = TextToSpeech(act.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) act.runOnUiThread { prepareVoice() }
        }
    }

    private fun prepareVoice() {
        val tts = tts ?: return
        ttsReady = tts.setLanguage(java.util.Locale("fa", "IR")) >= TextToSpeech.LANG_AVAILABLE
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = done(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = done(id)
            private fun done(id: String?) = act.runOnUiThread {
                if (id == session.toString()) after?.also { after = null }?.invoke()
            }
        })
    }

    private fun allowed() =
        ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askPermission() {
        ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 7431)
        say("اجازهٔ میکروفون را بدهید", "Allow the microphone")
    }

    fun toggle() {
        if (busy) { muted = true; cancel(); say("لغو شد", "Cancelled"); return }
        if (!allowed()) { askPermission(); return }
        muted = false
        withModel(true) { start(AssistantPrefs.flag(act, "continuous", false)) }
    }

    /** شروع خودکار حالت مداوم هنگام بازگشت به صفحه (اجازه را خودش نمی‌خواهد). */
    fun resume() {
        if (!busy && !muted && allowed() && AssistantPrefs.flag(act, "enabled", false) && AssistantPrefs.flag(act, "continuous", false)) withModel(false) { if (!busy) start(true) }
    }

    private fun start(loop: Boolean) {
        // پشت صفحهٔ قفل هیچ دستوری اجرا نمی‌شود
        if (AppLock.isLocked(act)) return
        ensureVoice()
        continuous = loop
        busy = true
        emptyCount = 0
        lastUsed = SystemClock.elapsedRealtime()
        gate.word = AssistantPrefs.wakeWord(act)
        listen(++session)
    }

    /** آموزش؛ از تنظیمات یا بار اول. */
    fun tutorial() {
        if (!allowed()) { askPermission(); return }
        if (AppLock.isLocked(act)) return
        muted = false
        cancel()
        withModel(true) { practise() }
    }

    private fun practise() {
        ensureVoice()
        continuous = AssistantPrefs.flag(act, "continuous", false)
        busy = true
        lastUsed = SystemClock.elapsedRealtime()
        AssistantPrefs.set(act, "tutorialDone", true)
        answer(core.startTutorial(), null, ++session)
    }

    /** بدون مدل فارسی هیچ دستوری کار نمی‌کند؛ پیش از شروع بررسی می‌شود. */
    private fun withModel(explain: Boolean, then: () -> Unit) {
        val id = session
        audioThread.execute {
            val found = runCatching { SttRecognizers.pickEngine(act.applicationContext, "fa") != null }.getOrDefault(true)
            act.runOnUiThread {
                if (id != session || act.isFinishing) return@runOnUiThread
                if (found) then() else if (explain) AssistantUi.modelMissing(act)
            }
        }
    }

    /** یک جمله ضبط می‌کند و فقط نتیجه را نشان می‌دهد؛ هیچ دستوری اجرا نمی‌شود. */
    fun testMic() {
        if (!allowed()) { askPermission(); return }
        if (AppLock.isLocked(act)) return
        cancel()
        withModel(true) {
            continuous = false
            busy = true
            val id = ++session
            onState(true)
            say("یک جمله بگویید…", "Say a sentence…")
            audioThread.execute {
                if (id != session) return@execute
                val result = runCatching {
                    val pcm = record(id)
                    if (pcm == null) null else SttRecognizers.transcribe(act.applicationContext, "fa", pcm).orEmpty().trim()
                }
                act.runOnUiThread {
                    if (id != session) return@runOnUiThread
                    cancel()
                    val text = result.getOrNull()
                    AssistantUi.answer(act, when {
                        result.isFailure -> "میکروفون یا موتور گفتار خطا داد: ${result.exceptionOrNull()?.message}"
                        text == null -> "صدایی ضبط نشد. میکروفون را بررسی کنید یا بلندتر بگویید."
                        text.isEmpty() -> "صدا ضبط شد، ولی مدل گفتار چیزی تشخیص نداد."
                        else -> "شنیدم: «$text»\n" + (core.match(text)?.let { "دستور: $it" } ?: "دستوری برای این جمله پیدا نشد.")
                    })
                }
            }
        }
    }

    private fun listen(id: Int) {
        if (id != session) return
        if (continuous && SystemClock.elapsedRealtime() - lastUsed > AssistantPrefs.offMinutes(act) * 60_000L) {
            muted = true; cancel(); say("به‌خاطر سکوت خاموش شدم", "Turned off after silence"); return
        }
        onState(true)
        if (!continuous) say("گوش می‌دهم…", "Listening…")
        audioThread.execute {
            if (id != session) return@execute
            val result = runCatching {
                val pcm = record(id)
                if (pcm == null || id != session) null
                else SttRecognizers.transcribe(act.applicationContext, "fa", pcm).orEmpty()
            }
            act.runOnUiThread { if (id == session) heard(result, id) }
        }
    }

    private fun heard(result: Result<String?>, id: Int) {
        if (AppLock.isLocked(act)) { cancel(); return }
        val text = result.getOrNull()?.trim()
        if (result.isFailure) { cancel(); say("خطا در میکروفون یا موتور گفتار", "Microphone or speech engine error"); return }
        if (text.isNullOrEmpty()) {
            if (text != null && !continuous) {
                muted = true; cancel(); say("متنی تشخیص داده نشد؛ موتور گفتار فارسی نصب است؟", "No text recognised. Is a Persian speech model installed?")
            } else if (continuous) { core.dropPending(); listen(id) }
            else { cancel(); say("صدایی نشنیدم", "I heard nothing") }
            return
        }
        emptyCount = 0
        dismissConfirm()
        val command = if (!continuous) text else gate.accept(text, SystemClock.elapsedRealtime(), core.inConversation)
        if (command == null) {
            // دستور درست بدون کلمهٔ بیدارباش بی‌صدا دور ریخته نشود
            if (core.match(text) != null) say("اول «${gate.word}» را بگویید", "Say the wake word first")
            listen(id); return
        }
        lastUsed = SystemClock.elapsedRealtime()
        val context = act.applicationContext
        // ترجمه پیش از فرمان‌های دیگر بررسی می‌شود؛ هنگام املا یا تأیید، جمله دستور حساب نمی‌شود
        val translate = if (core.inConversation) null else com.example.persianfontkeyboard.translate.AiTranslateCommand.parse(command)
        if (translate != null) {
            Thread {
                val out = com.example.persianfontkeyboard.translate.AiTranslateCommand.run(context, translate)
                act.runOnUiThread { if (!act.isDestroyed) answer(Reply(out), text, id) }
            }.start()
            return
        }
        val reply = if (command.isEmpty()) Reply("بله؟", true) else core.handle(command)
        if (reply.unknown && AssistantPrefs.flag(context, "useModel", false) && AiModel.file(context).exists()) askModel(command, reply, text, id)
        else answer(reply, text, id)
    }

    /** مدل در پس‌زمینه؛ اگر خطا یا خروجی نامعتبر داد همان «نفهمیدم» می‌ماند. */
    private fun askModel(command: String, fallback: Reply, heard: String, id: Int) {
        val context = act.applicationContext
        val choices = AiEval.shortlist(command, core.modelChoices())
        say("دارم فکر می‌کنم…", "Thinking…")
        AiRuntime.executor.execute {
            val picked = runCatching {
                AiEval.commandId(AiRuntime.ask(context, AiEval.commandPrompt(choices), command), choices.keys)
            }.getOrNull()
            act.runOnUiThread {
                if (id == session && !AppLock.isLocked(act)) answer(picked?.let { core.suggest(it, command) } ?: fallback, heard, id)
            }
        }
    }

    /** پاسخ را نشان می‌دهد و می‌خواند؛ گوش‌دادن بعدی پس از تمام‌شدن صدا، تا صدای خودش را نشنود. */
    private fun answer(reply: Reply, heard: String?, id: Int) {
        if (id != session) return
        if (reply.stop) muted = true
        Toast.makeText(act, (if (heard == null) "" else "🎙 «$heard»\n") + reply.message, Toast.LENGTH_LONG).show()
        val next: () -> Unit = {
            if (id == session) {
                if (!reply.stop && (continuous || reply.listenAgain) && !act.isFinishing) listen(id) else cancel()
            }
        }
        if (reply.showHelp || reply.dialog != null) showDialog(reply.dialog)
        // تأیید با دکمه: اگر «بله» شنیده نشود هم کار گم نمی‌شود
        dismissConfirm()
        reply.confirm?.let { showConfirm(reply.message, it) }
        onState(true)
        val speak = ttsReady && AssistantPrefs.flag(act, "speak", false) && reply.message != "…" && reply.message.isNotEmpty()
        if (speak) {
            audioThread.execute(::closeMic)
            after = next
            if (tts?.speak(reply.message, TextToSpeech.QUEUE_FLUSH, null, id.toString()) != TextToSpeech.SUCCESS) next()
        } else next()
    }

    private fun showConfirm(question: String, run: () -> Reply) {
        if (act.isFinishing) return
        // صفحه‌ای که پوستهٔ سازگار ندارد فقط با صدا تأیید می‌گیرد
        confirmDialog = runCatching { AlertDialog.Builder(act).setMessage(question.removeSuffix(" بله یا نه"))
            .setPositiveButton("بله") { _, _ ->
                confirmDialog = null
                cancel()
                if (!AppLock.isLocked(act)) {
                    val result = run().message
                    if (result.isNotEmpty()) Toast.makeText(act, result, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("نه") { _, _ -> confirmDialog = null; cancel() }
            .show() }.getOrNull()
    }

    private fun dismissConfirm() {
        confirmDialog?.let { runCatching { it.dismiss() } }
        confirmDialog = null
    }

    fun cancel() {
        session++
        busy = false
        after = null
        core.reset()
        tts?.stop()
        onState(false)
        if (!audioThread.isShutdown) audioThread.execute(::closeMic)
    }

    private fun closeMic() {
        openMic?.let { runCatching { it.stop() }; it.release() }
        openMic = null
    }

    fun release() { dismissConfirm(); cancel(); audioThread.shutdown(); tts?.shutdown() }

    private companion object {
        /** کاربر (یا سکوت) خاموشش کرده؛ تا لمس دوبارهٔ 🎙 خودبه‌خود روشن نمی‌شود. */
        var muted = false
    }

    private fun say(fa: String, en: String) = Toast.makeText(act, AppLang.t(fa, en), Toast.LENGTH_SHORT).show()

    /** تا ۱٫۲ ثانیه سکوت پس از حرف (حداکثر ۱۲ ثانیه)؛ null یعنی گفتاری نبود. */
    @SuppressLint("MissingPermission")
    private fun record(id: Int): ShortArray? {
        val rate = 16_000
        // اگر بخش دیگری دارد ضبط می‌کند، کنار بکش
        val audio = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun othersRecording() = audio.activeRecordingConfigurations.size > (if (openMic == null) 0 else 1)
        if (othersRecording()) { closeMic(); Thread.sleep(1500); return null }
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // بافر ۸ ثانیه‌ای: حرفِ هنگام تبدیل جملهٔ قبلی هم نگه داشته می‌شود
        val rec = openMic ?: AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate * 16))
            .also { openMic = it }
        val all = ShortArray(rate * 12)
        var n = 0
        var floor = Double.MAX_VALUE
        val levels = ArrayList<Pair<Int, Double>>()
        var lastVoice = -1
        try {
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) rec.startRecording()
            while (id == session && n < all.size) {
                val got = rec.read(all, n, minOf(1600, all.size - n))
                if (got <= 0) error("read $got")
                var sum = 0.0
                for (i in n until n + got) sum += all[i].toDouble() * all[i]
                val rms = kotlin.math.sqrt(sum / got)
                n += got
                if (othersRecording()) { lastVoice = -1; closeMic(); break }
                // کف نویز = آرام‌ترین تکه تا این لحظه؛ تکه‌های قبلی هم دوباره سنجیده می‌شوند،
                // تا اگر کاربر بلافاصله حرف زد، حرفش از دست نرود
                levels.add(n to rms)
                floor = minOf(floor, rms)
                val threshold = maxOf(300.0, minOf(floor, 2000.0) * 2.5)
                lastVoice = levels.lastOrNull { it.second > threshold }?.first ?: -1
                if (lastVoice > 0 && n - lastVoice > rate * 12 / 10) break
                if (lastVoice < 0 && n > rate * 5) break
            }
        } catch (t: Throwable) {
            closeMic()
            throw t
        }
        if (!continuous) closeMic()
        return if (lastVoice < 0) null else all.copyOf(n)
    }
}
