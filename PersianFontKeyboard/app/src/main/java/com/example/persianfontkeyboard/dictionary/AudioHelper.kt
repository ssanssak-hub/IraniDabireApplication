package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.security.MessageDigest
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioFx
import com.example.persianfontkeyboard.AudioFxLibrary

/**
 * پخش تلفظ واژه. ترتیب: فایل صوتی دستی (ضبط/انتخاب‌شده) ← نشانی صوتی https ← موتور گفتار گوشی.
 * تنظیمات موتور گفتار (موتور، صدا، سرعت، زیر و بمی، زبان خواندن آوانگاری) از [SpeechSettings] خوانده می‌شود.
 */
class AudioHelper(private val ctx: Context) {
    /**
     * قلاب پیشرفتِ خواندن برای هایلایت کلمه: [onRange] از موتور گوشی (بازهٔ نویسه‌های در حال گفته‌شدن، دقیق) و
     * [onTime] از پخش فایل صدای موتورهای عصبی/افکت (جایگاه و طول، میلی‌ثانیه). هر دو روی نخ اصلی صدا زده می‌شوند.
     */
    class SpeakHook(val onRange: ((Int, Int) -> Unit)? = null, val onTime: ((Int, Int) -> Unit)? = null)

    @Volatile private var hook: SpeakHook? = null
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializing = false
    private var engineInUse = ""
    private val waiting = ArrayList<() -> Unit>()
    private var initError = ""
    private val utteranceDone = ConcurrentHashMap<String, (Boolean) -> Unit>()

    // «افکت صدا»ی موتور گفتار: پخش جدید/توقف، کارهای نیمه‌کارهٔ قبلی را بی‌اثر می‌کند
    @Volatile private var playToken = 0L
    @Volatile private var fxSessionId = 0L
    private val fxDir: File by lazy { File(ctx.cacheDir, "speech_fx").apply { mkdirs() } }
    // موتورهای عصبی (Edge / Piper / XTTS) شبکه‌ای‌اند و نباید روی نخ اصلی اجرا شوند
    private val neuralExec by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }

    init {
        AudioFxLibrary.attach(ctx)
    }

    /** آیا واژه صدای واقعی (دستی یا نشانی https) دارد؟ */
    fun hasVoice(w: WordEntity): Boolean =
        w.audioPath.isNotBlank() || w.audioUrl.startsWith("https://")

    /**
     * پخش هوشمند: صدای دستی، بعد لینک، بعد موتور گفتار. slow = پخش آهسته برای یادگیری تلفظ.
     * onDone (اختیاری): وقتی پخش تمام شد صدا زده می‌شود (روی نخ اصلی؛ true = بی‌خطا). اگر پخش با
     * پخش یا stop() دیگری قطع شود، onDone صدا زده نمی‌شود.
     */
    fun playWord(
        w: WordEntity,
        onError: (String) -> Unit,
        slow: Boolean = false,
        onDone: ((Boolean) -> Unit)? = null,
        speakHook: SpeakHook? = null
    ) {
        hook = speakHook
        val f = AudioStore.file(ctx, w.audioPath)
        // اگر کاربر خواسته باشد، افکتِ موتور گفتار روی صدای ضبط‌شده/لینک هم اعمال می‌شود
        val fx = SpeechSettings.fx(ctx)
        val fxOn = fx.id != "none" && fx.ff != "anull" && SpeechSettings.fxOnRecorded(ctx)
        when {
            f != null ->
                if (fxOn) playSourceWithFx(f.absolutePath, "f|${f.absolutePath}|${f.length()}|${f.lastModified()}", fx, onError, slow, onDone) { playFile(f, onError, slow, onDone) }
                else playFile(f, onError, slow, onDone)
            w.audioUrl.startsWith("https://") ->
                if (fxOn) playSourceWithFx(w.audioUrl, "u|${w.audioUrl}", fx, onError, slow, onDone) { playUrl(w.audioUrl, onError, slow, onDone) }
                else playUrl(w.audioUrl, onError, slow, onDone)
            else -> speakPlan(SpeechSettings.plan(ctx, w.phonetic, w.farsi), onError, slow, onDone, speakHook)
        }
    }

    fun playFile(f: File, onError: (String) -> Unit, slow: Boolean = false, onDone: ((Boolean) -> Unit)? = null) {
        startPlayer(onError, slow, onDone) { it.setDataSource(f.absolutePath) }
    }

    fun playUrl(url: String, onError: (String) -> Unit, slow: Boolean = false, onDone: ((Boolean) -> Unit)? = null) {
        if (!url.startsWith("https://")) {
            onError(AppLang.t("فقط نشانی امن (https) پخش می‌شود.", "Only secure (https) addresses are played."))
            onDone?.invoke(false)
            return
        }
        startPlayer(onError, slow, onDone) { it.setDataSource(url) }
    }

    private fun startPlayer(
        onError: (String) -> Unit,
        slow: Boolean,
        onDone: ((Boolean) -> Unit)?,
        source: (MediaPlayer) -> Unit
    ) {
        stop()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA).build()
                )
                source(this)
                setOnPreparedListener { mp ->
                    if (slow && Build.VERSION.SDK_INT >= 23) {
                        try {
                            mp.playbackParams = mp.playbackParams.setSpeed(0.6f)
                        } catch (_: Exception) {
                        }
                    }
                    mp.start()
                    pollPlayback(mp)
                }
                setOnCompletionListener { mp ->
                    // اگر در این فاصله پخش دیگری شروع شده، این تماس دیگر معتبر نیست
                    val mine = player === mp
                    if (mine) hook = null
                    stopPlayer()
                    if (mine) onDone?.invoke(true)
                }
                setOnErrorListener { mp, _, _ ->
                    val mine = player === mp
                    stopPlayer()
                    if (mine) {
                        onError(AppLang.t("فایل صوتی پخش نشد.", "The audio file couldn't be played."))
                        onDone?.invoke(false)
                    }
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            stopPlayer()
            onError(AppLang.t("فایل صوتی پخش نشد.", "The audio file couldn't be played."))
            onDone?.invoke(false)
        }
    }

    /** هنگام پخش فایل صدا، جایگاه پخش را برای هایلایت کلمه گزارش می‌کند. */
    private fun pollPlayback(mp: MediaPlayer) {
        val cb = hook?.onTime ?: return
        val r = object : Runnable {
            override fun run() {
                if (player !== mp) return
                try {
                    if (mp.isPlaying) cb(mp.currentPosition, mp.duration)
                } catch (_: Exception) {
                    return
                }
                main.postDelayed(this, 70L)
            }
        }
        main.post(r)
    }

    // ------------------------------------------------------------------ موتور گفتار

    fun speakWord(
        w: WordEntity,
        onError: (String) -> Unit,
        slow: Boolean = false,
        onDone: ((Boolean) -> Unit)? = null
    ) = speakPlan(SpeechSettings.plan(ctx, w.phonetic, w.farsi), onError, slow, onDone)

    /** خواندن «ترجمهٔ فارسی» واژه با موتور گفتار (برای پخش پشت‌سرهم: واژه، بعد معنی). */
    fun speakMeaning(w: WordEntity, onError: (String) -> Unit, onDone: ((Boolean) -> Unit)? = null) {
        val text = PhoneticPrep.cleanFarsi(w.farsi.ifBlank { w.english })
        if (text.isBlank()) {
            onDone?.invoke(true)
            return
        }
        val farsi = w.farsi.isNotBlank()
        speakPlan(SpeechSettings.Plan(text, if (farsi) "fa" else "en", farsi), onError, false, onDone)
    }

    fun speakPlan(
        plan: SpeechSettings.Plan?,
        onError: (String) -> Unit,
        slow: Boolean = false,
        onDone: ((Boolean) -> Unit)? = null,
        speakHook: SpeakHook? = null
    ) {
        if (plan == null) {
            onError(AppLang.t("برای تلفظ ماشینی، آوانگاری یا ترجمهٔ فارسی لازم است.", "Machine pronunciation needs a transcription or a Persian translation."))
            onDone?.invoke(false)
            return
        }
        stopPlayer()
        // پخش تازه، تماس‌های پایان پخش‌های قبلیِ قطع‌شده را بی‌اثر می‌کند
        dropPlaybackCallbacks()
        cancelFx()
        hook = speakHook
        val planFx = plan.fxId
        val fx = if (planFx != null) { AudioFxLibrary.attach(ctx); AudioFxLibrary.byId(planFx) } else SpeechSettings.fx(ctx)
        if (fx.id != "none" && fx.ff != "anull") {
            speakWithFx(plan, fx, onError, slow, onDone)
            return
        }
        if (SpeechSettings.isNeural(ctx)) {
            speakNeural(plan, onError, slow, onDone)
            return
        }
        speakSystem(plan, onError, slow, onDone)
    }

    /** پخش با موتور عصبی انتخاب‌شده (با کش)؛ اگر نشد (مثلاً بدون اینترنت)، با موتور گوشی خوانده می‌شود. */
    private fun speakNeural(
        plan: SpeechSettings.Plan,
        onError: (String) -> Unit,
        slow: Boolean,
        onDone: ((Boolean) -> Unit)?
    ) {
        val rate = baseRate(plan).coerceIn(0.2f, 2.5f)
        val token = playToken
        try { tts?.stop() } catch (_: Exception) { }
        val key = sha1("${plan.voice}|${plan.text}|${plan.langTag}|${plan.farsi}|${SpeechSettings.neuralId(ctx, plan)}|$rate|${SpeechSettings.pitch(ctx)}")
        val cached = File(fxDir, "n_$key.wav")
        if (cached.exists() && cached.length() > 44) {
            cached.setLastModified(System.currentTimeMillis())
            playFile(cached, onError, slow, onDone)
            return
        }
        val tmp = File(fxDir, "n_$key.${System.nanoTime()}.part.wav")
        synthRaw(plan, rate, tmp) { ok, err ->
            if (token != playToken) {
                tmp.delete()
                return@synthRaw
            }
            if (!ok || !tmp.renameTo(cached)) {
                tmp.delete()
                onError((err ?: AppLang.t("ساخت صدا ناموفق بود.", "Creating the audio failed.")) +
                    AppLang.t(" با موتور گوشی خوانده شد.", " Read with the phone engine instead."))
                speakSystem(plan, {}, slow, onDone)
                return@synthRaw
            }
            playFile(cached, onError, slow, onDone)
            trimFxCache(cached)
        }
    }

    private fun baseRate(plan: SpeechSettings.Plan): Float = if (plan.rate > 0f) plan.rate else SpeechSettings.rate(ctx)

    private fun speakSystem(
        plan: SpeechSettings.Plan,
        onError: (String) -> Unit,
        slow: Boolean,
        onDone: ((Boolean) -> Unit)?
    ) {
        withTts({ msg -> onError(msg); onDone?.invoke(false) }) { t ->
            val err = applyVoice(t, plan)
            if (err != null) {
                onError(err)
                onDone?.invoke(false)
                return@withTts
            }
            val rate = (baseRate(plan) * (if (slow) 0.6f else 1f)).coerceIn(0.2f, 2.5f)
            t.setSpeechRate(rate)
            t.setPitch(SpeechSettings.pitch(ctx))
            val id = "word_${System.nanoTime()}"
            if (onDone != null) utteranceDone[id] = onDone
            if (t.speak(plan.text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
                utteranceDone.remove(id)
                onError(AppLang.t("پخش با موتور گفتار ناموفق بود.", "Playing with the speech engine failed."))
                onDone?.invoke(false)
            }
        }
    }

    /**
     * تلفظ ماشینی را در یک فایل (WAV) می‌سازد تا مثل صدای ضبط‌شده همراه واژه ذخیره و اشتراک شود.
     * onResult روی نخ اصلی صدا زده می‌شود: (موفق؟، پیام خطا).
     */
    fun synthesizeToFile(
        plan: SpeechSettings.Plan?,
        out: File,
        applyEffect: Boolean = false,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (plan == null) {
            onResult(false, AppLang.t("برای ساخت صدا، آوانگاری یا ترجمهٔ فارسی لازم است.", "Creating audio needs a transcription or a Persian translation."))
            return
        }
        val rate = (if (plan.rate > 0f) plan.rate else SpeechSettings.rate(ctx)).coerceIn(0.2f, 2.5f)
        val planFx = plan.fxId
        val fx = when {
            planFx != null -> { AudioFxLibrary.attach(ctx); AudioFxLibrary.byId(planFx) }
            applyEffect -> SpeechSettings.fx(ctx)
            else -> AudioFxLibrary.none
        }
        if (fx.id != "none" && fx.ff != "anull") {
            renderWithFx(plan, fx, rate, out, -1L) { ok, _, err -> onResult(ok, if (ok) null else err) }
            return
        }
        synthRaw(plan, rate, out, onResult)
    }

    /** تلفظ ماشینی را بدون افکت در یک فایل (WAV) می‌سازد. */
    private fun synthRaw(plan: SpeechSettings.Plan, rate: Float, out: File, onResult: (Boolean, String?) -> Unit) {
        if (SpeechSettings.isNeural(ctx)) {
            val pitch = SpeechSettings.pitch(ctx)
            try {
                neuralExec.execute {
                    val err = NeuralTts.synth(ctx, plan, rate, pitch, out)
                    main.post { onResult(err == null, err) }
                }
            } catch (_: Exception) {
                onResult(false, AppLang.t("ساخت صدا ناموفق بود.", "Creating the audio failed."))
            }
            return
        }
        withTts({ onResult(false, it) }) { t ->
            val err = applyVoice(t, plan)
            if (err != null) {
                onResult(false, err)
                return@withTts
            }
            t.setSpeechRate(rate)
            t.setPitch(SpeechSettings.pitch(ctx))
            val id = "syn_${System.nanoTime()}"
            utteranceDone[id] = { ok -> onResult(ok, if (ok) null else AppLang.t("ساخت فایل صوتی ناموفق بود.", "Creating the audio file failed.")) }
            if (t.synthesizeToFile(plan.text, null, out, id) == TextToSpeech.ERROR) {
                utteranceDone.remove(id)
                onResult(false, AppLang.t("موتور گفتار فایل صوتی نساخت.", "The speech engine didn't create an audio file."))
            }
        }
    }

    // ------------------------------------------------------------------ افکت صدا

    /** پخش با افکتِ انتخاب‌شده برای موتور گفتار: ساخت فایل ← اعمال افکت با FFmpeg ← پخش (با کش). */
    private fun speakWithFx(
        plan: SpeechSettings.Plan,
        fx: AudioFx,
        onError: (String) -> Unit,
        slow: Boolean,
        onDone: ((Boolean) -> Unit)?
    ) {
        val rate = (baseRate(plan) * (if (slow) 0.6f else 1f)).coerceIn(0.2f, 2.5f)
        val token = playToken
        try { tts?.stop() } catch (_: Exception) { }
        val voiceName = if (plan.farsi) SpeechSettings.voiceFarsi(ctx) else SpeechSettings.voiceLatin(ctx)
        val key = sha1("${plan.voice}|${plan.text}|${plan.langTag}|${plan.farsi}|$voiceName|${SpeechSettings.engine(ctx)}|${SpeechSettings.neuralId(ctx, plan)}|$rate|${SpeechSettings.pitch(ctx)}|${fx.id}|${fx.ff}")
        val cached = File(fxDir, "$key.wav")
        if (cached.exists() && cached.length() > 44) {
            cached.setLastModified(System.currentTimeMillis())
            playFile(cached, onError, false, onDone)
            return
        }
        val tmp = File(fxDir, "$key.${System.nanoTime()}.part.wav")
        renderWithFx(plan, fx, rate, tmp, token) { ok, fxApplied, err ->
            if (token != playToken) {
                tmp.delete()
                return@renderWithFx
            }
            if (!ok) {
                tmp.delete()
                onError(err ?: AppLang.t("پخش با موتور گفتار ناموفق بود.", "Playing with the speech engine failed."))
                onDone?.invoke(false)
                return@renderWithFx
            }
            val target: File
            if (fxApplied && tmp.renameTo(cached)) {
                target = cached
            } else {
                target = tmp
                if (!fxApplied) onError(AppLang.t("افکت روی صدا اعمال نشد؛ بدون افکت پخش شد.", "The effect couldn't be applied; played without the effect."))
            }
            playFile(target, onError, false) { good ->
                if (target == tmp) tmp.delete()
                onDone?.invoke(good)
            }
            trimFxCache(target)
        }
    }

    /** آیا افکت باید روی تلفظ ماشینیِ مسیر «تشخیص گفتار» هم اعمال شود؟ (انتخاب کاربر) */
    fun fxOnStt(): Boolean {
        val fx = SpeechSettings.fx(ctx)
        return fx.id != "none" && fx.ff != "anull" && SpeechSettings.fxOnStt(ctx)
    }

    /** صدای ضبط‌شده/لینک را با افکت پردازش می‌کند و می‌پخشد (با کش)؛ اگر نشد، [plain] بدون افکت پخش می‌کند. */
    private fun playSourceWithFx(
        src: String,
        seed: String,
        fx: AudioFx,
        onError: (String) -> Unit,
        slow: Boolean,
        onDone: ((Boolean) -> Unit)?,
        plain: () -> Unit
    ) {
        stopPlayer()
        dropPlaybackCallbacks()
        cancelFx()
        try { tts?.stop() } catch (_: Exception) { }
        val token = playToken
        val cached = File(fxDir, sha1("$seed|${fx.id}|${fx.ff}") + ".wav")
        if (cached.exists() && cached.length() > 44) {
            cached.setLastModified(System.currentTimeMillis())
            playFile(cached, onError, slow, onDone)
            return
        }
        val tmp = File(fxDir, "${cached.nameWithoutExtension}.${System.nanoTime()}.part.wav")
        runFxFfmpeg(src, tmp, fx.ff, token) { ok ->
            if (token != playToken) {
                tmp.delete()
                return@runFxFfmpeg
            }
            if (ok && tmp.renameTo(cached)) {
                playFile(cached, onError, slow, onDone)
                trimFxCache(cached)
            } else {
                tmp.delete()
                onError(AppLang.t("افکت روی صدا اعمال نشد؛ بدون افکت پخش شد.", "The effect couldn't be applied; played without the effect."))
                plain()
            }
        }
    }

    /**
     * تلفظ را می‌سازد و افکت را روی آن اعمال می‌کند؛ فایل نهایی در [out] است. cb روی نخ اصلی صدا زده می‌شود:
     * (موفق؟، افکت اعمال شد؟، پیام خطا). اگر FFmpeg شکست بخورد، صدای بی‌افکت در [out] می‌ماند (fxApplied = false).
     * token ≥ ۰ برای پخش است و با پخش/توقف تازه کهنه می‌شود؛ ۱- یعنی «ساخت فایل» (کهنه نمی‌شود).
     */
    private fun renderWithFx(
        plan: SpeechSettings.Plan,
        fx: AudioFx,
        rate: Float,
        out: File,
        token: Long,
        cb: (Boolean, Boolean, String?) -> Unit
    ) {
        val dir = out.parentFile
        try { dir?.mkdirs() } catch (_: Exception) { }
        val raw = File(dir, "raw_${System.nanoTime()}.wav")
        synthRaw(plan, rate, raw) { ok, err ->
            if (!ok || !raw.exists() || raw.length() == 0L) {
                raw.delete()
                cb(false, false, err)
                return@synthRaw
            }
            if (token >= 0 && token != playToken) {
                raw.delete()
                cb(false, false, null)
                return@synthRaw
            }
            runFxFfmpeg(raw.absolutePath, out, fx.ff, token) { fxOk ->
                if (fxOk) {
                    raw.delete()
                    cb(true, true, null)
                } else if (token >= 0 && token != playToken) {
                    raw.delete()
                    out.delete()
                    cb(false, false, null)
                } else {
                    out.delete()
                    val kept = raw.renameTo(out) || try {
                        raw.copyTo(out, true)
                        raw.delete()
                        true
                    } catch (_: Exception) {
                        false
                    }
                    cb(kept, false, if (kept) null else AppLang.t("ساخت فایل صوتی ناموفق بود.", "Creating the audio file failed."))
                }
            }
        }
    }

    private fun runFxFfmpeg(inp: String, out: File, chain: String, token: Long, done: (Boolean) -> Unit) {
        try {
            val cmd = "-y -i ${shq(inp)} -vn -af ${shq(chain)} -c:a pcm_s16le ${shq(out.absolutePath)}"
            val session = FFmpegKit.executeAsync(cmd) { s ->
                val ok = ReturnCode.isSuccess(s.returnCode) && out.exists() && out.length() > 44
                main.post {
                    if (fxSessionId == s.sessionId) fxSessionId = 0L
                    done(ok)
                }
            }
            if (token >= 0) fxSessionId = session.sessionId
        } catch (_: Throwable) {
            main.post { done(false) }
        }
    }

    /** پردازش‌های نیمه‌کارهٔ افکت را کنار می‌گذارد (پخش جدید، توقف، آزادسازی). */
    private fun cancelFx() {
        playToken++
        val id = fxSessionId
        fxSessionId = 0L
        if (id > 0L) {
            try { FFmpegKit.cancel(id) } catch (_: Throwable) { }
        }
    }

    private fun trimFxCache(keep: File) {
        try {
            val now = System.currentTimeMillis()
            val files = fxDir.listFiles() ?: return
            for (f in files) {
                if (f != keep && (f.name.contains(".part.") || f.name.startsWith("raw_")) && now - f.lastModified() > 10 * 60_000L) f.delete()
            }
            val rest = (fxDir.listFiles() ?: return).filter { it.isFile && it != keep }.sortedByDescending { it.lastModified() }
            if (rest.size > 60) rest.drop(60).forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun shq(v: String): String = "'" + v.replace("'", "'\\''") + "'"

    /** صدا/زبان را روی موتور اعمال می‌کند؛ در خطا پیام فارسی برمی‌گرداند. */
    private fun applyVoice(t: TextToSpeech, plan: SpeechSettings.Plan): String? {
        val voiceName = if (plan.voice.startsWith("sys:")) plan.voice.removePrefix("sys:")
        else if (plan.farsi) SpeechSettings.voiceFarsi(ctx) else SpeechSettings.voiceLatin(ctx)
        if (voiceName.isNotEmpty()) {
            val v = try {
                t.voices?.firstOrNull { it.name == voiceName }
            } catch (e: Exception) {
                null
            }
            if (v != null && t.setVoice(v) == TextToSpeech.SUCCESS) return null
        }
        val r = t.setLanguage(Locale.forLanguageTag(plan.langTag))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (plan.farsi) {
                return AppLang.t("صدای فارسی روی این موتور گفتار نصب نیست. از صفحهٔ «موتور گفتار» داده صدا را نصب کنید ", "The Persian voice isn't installed on this speech engine. Install the voice data from the “Speech engine” page ") +
                    AppLang.t("یا حالت «آوانگاری» را برگزینید.", "or choose “transcription” mode.")
            }
            val r2 = t.setLanguage(Locale.ENGLISH)
            if (r2 == TextToSpeech.LANG_MISSING_DATA || r2 == TextToSpeech.LANG_NOT_SUPPORTED) {
                return AppLang.t("هیچ صدای مناسبی روی موتور گفتار نصب نیست.", "No suitable voice is installed on the speech engine.")
            }
        }
        return null
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        // موتور گوشی (API 26 به بالا) بازهٔ کلمهٔ در حال گفته‌شدن را می‌دهد
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val cb = hook?.onRange ?: return
            main.post { cb(start, end) }
        }

        override fun onDone(utteranceId: String?) = finish(utteranceId, true)

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String?) = finish(utteranceId, false)
        override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId, false)

        private fun finish(id: String?, ok: Boolean) {
            if (id?.startsWith("word_") == true) hook = null
            val cb = id?.let { utteranceDone.remove(it) } ?: return
            main.post { cb(ok) }
        }
    }

    /** موتور را (در صورت نیاز) آماده می‌کند و بعد block را اجرا می‌کند. */
    private fun withTts(onError: (String) -> Unit, block: (TextToSpeech) -> Unit) {
        val wanted = SpeechSettings.engine(ctx)
        if (tts != null && engineInUse != wanted) shutdownTts()
        val ready = tts
        if (ready != null && ttsReady) {
            block(ready)
            return
        }
        waiting.add {
            val t = tts
            if (ttsReady && t != null) block(t) else onError(initError)
        }
        if (ttsInitializing) return
        ttsInitializing = true
        engineInUse = wanted
        val listener = TextToSpeech.OnInitListener { status ->
            main.post {
                ttsInitializing = false
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(progress)
                    val queued = ArrayList(waiting)
                    waiting.clear()
                    queued.forEach { it() }
                } else {
                    // موتور پیش از آماده‌شدن آزاد شده؛ انتخاب کاربر نباید پاک شود
                    if (tts == null) return@post
                    val failed = ArrayList(waiting)
                    waiting.clear()
                    shutdownTts()
                    initError = if (wanted.isNotEmpty()) {
                        SpeechSettings.setEngine(ctx, "")
                        AppLang.t("موتور گفتار انتخاب‌شده اجرا نشد و به موتور پیش‌فرض برگشت؛ دوباره امتحان کنید.", "The chosen speech engine didn't run and went back to the default engine; try again.")
                    } else {
                        AppLang.t("موتور گفتار گوشی در دسترس نیست.", "The phone's speech engine isn't available.")
                    }
                    // همهٔ درخواست‌های منتظر خبر خطا را می‌گیرند، نه فقط اولی
                    failed.forEach { it() }
                }
            }
        }
        tts = if (wanted.isEmpty()) TextToSpeech(ctx.applicationContext, listener)
        else TextToSpeech(ctx.applicationContext, listener, wanted)
    }

    /** فقط تماس‌های پخش واژه حذف می‌شوند، نه تماس‌های «ساخت فایل صوتی». */
    private fun dropPlaybackCallbacks() {
        for (k in utteranceDone.keys.toList()) if (k.startsWith("word_")) utteranceDone.remove(k)
    }

    private fun shutdownTts() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ttsReady = false
        ttsInitializing = false
    }

    private fun stopPlayer() {
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    /** هر صدایی که در حال پخش است را قطع می‌کند (تماس‌های پایانِ پخش دیگر صدا زده نمی‌شوند). */
    fun stop() {
        stopPlayer()
        dropPlaybackCallbacks()
        cancelFx()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        if (neuralExec.isShutdown.not()) neuralExec.shutdown()
        cancelFx()
        stopPlayer()
        shutdownTts()
        waiting.clear()
        utteranceDone.clear()
    }

    companion object {
        private fun fxCacheDir(c: Context): File = File(c.cacheDir, "speech_fx")

        /** (تعداد فایل، مجموع بایت) کش افکت صدا. */
        fun fxCacheInfo(c: Context): Pair<Int, Long> {
            val files = fxCacheDir(c).listFiles()?.filter { it.isFile } ?: return 0 to 0L
            return files.size to files.sumOf { it.length() }
        }

        /** همهٔ فایل‌های کش افکت صدا را پاک می‌کند و تعداد فایل پاک‌شده را برمی‌گرداند. */
        fun clearFxCache(c: Context): Int {
            var n = 0
            fxCacheDir(c).listFiles()?.forEach { f -> if (f.isFile && f.delete()) n++ }
            return n
        }

        /** دریافت تصویر (فقط https، حداکثر ۳ مگابایت) و کوچک‌کردن آن. */
        suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
            if (!url.startsWith("https://")) return@withContext null
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                try {
                    if (conn.responseCode != 200) return@withContext null
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    conn.inputStream.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > 3 * 1024 * 1024) return@withContext null
                        }
                    }
                    val bytes = out.toByteArray()
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}
