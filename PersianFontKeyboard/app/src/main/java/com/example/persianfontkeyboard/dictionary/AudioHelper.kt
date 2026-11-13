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
import com.example.persianfontkeyboard.AppLang

/**
 * پخش تلفظ واژه. ترتیب: فایل صوتی دستی (ضبط/انتخاب‌شده) ← نشانی صوتی https ← موتور گفتار گوشی.
 * تنظیمات موتور گفتار (موتور، صدا، سرعت، زیر و بمی، زبان خواندن آوانگاری) از [SpeechSettings] خوانده می‌شود.
 */
class AudioHelper(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializing = false
    private var engineInUse = ""
    private val waiting = ArrayList<() -> Unit>()
    private val utteranceDone = ConcurrentHashMap<String, (Boolean) -> Unit>()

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
        onDone: ((Boolean) -> Unit)? = null
    ) {
        val f = AudioStore.file(ctx, w.audioPath)
        when {
            f != null -> playFile(f, onError, slow, onDone)
            w.audioUrl.startsWith("https://") -> playUrl(w.audioUrl, onError, slow, onDone)
            else -> speakWord(w, onError, slow, onDone)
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
                }
                setOnCompletionListener { mp ->
                    // اگر در این فاصله پخش دیگری شروع شده، این تماس دیگر معتبر نیست
                    val mine = player === mp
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
        onDone: ((Boolean) -> Unit)? = null
    ) {
        if (plan == null) {
            onError(AppLang.t("برای تلفظ ماشینی، آوانگاری یا ترجمهٔ فارسی لازم است.", "Machine pronunciation needs a transcription or a Persian translation."))
            onDone?.invoke(false)
            return
        }
        stopPlayer()
        // پخش تازه، تماس‌های پایان پخش‌های قبلیِ قطع‌شده را بی‌اثر می‌کند
        dropPlaybackCallbacks()
        withTts({ msg -> onError(msg); onDone?.invoke(false) }) { t ->
            val err = applyVoice(t, plan)
            if (err != null) {
                onError(err)
                onDone?.invoke(false)
                return@withTts
            }
            val rate = (SpeechSettings.rate(ctx) * (if (slow) 0.6f else 1f)).coerceIn(0.2f, 2.5f)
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
    fun synthesizeToFile(plan: SpeechSettings.Plan?, out: File, onResult: (Boolean, String?) -> Unit) {
        if (plan == null) {
            onResult(false, AppLang.t("برای ساخت صدا، آوانگاری یا ترجمهٔ فارسی لازم است.", "Creating audio needs a transcription or a Persian translation."))
            return
        }
        withTts({ onResult(false, it) }) { t ->
            val err = applyVoice(t, plan)
            if (err != null) {
                onResult(false, err)
                return@withTts
            }
            t.setSpeechRate(SpeechSettings.rate(ctx).coerceIn(0.2f, 2.5f))
            t.setPitch(SpeechSettings.pitch(ctx))
            val id = "syn_${System.nanoTime()}"
            utteranceDone[id] = { ok -> onResult(ok, if (ok) null else AppLang.t("ساخت فایل صوتی ناموفق بود.", "Creating the audio file failed.")) }
            if (t.synthesizeToFile(plan.text, null, out, id) == TextToSpeech.ERROR) {
                utteranceDone.remove(id)
                onResult(false, AppLang.t("موتور گفتار فایل صوتی نساخت.", "The speech engine didn't create an audio file."))
            }
        }
    }

    /** صدا/زبان را روی موتور اعمال می‌کند؛ در خطا پیام فارسی برمی‌گرداند. */
    private fun applyVoice(t: TextToSpeech, plan: SpeechSettings.Plan): String? {
        val voiceName = if (plan.farsi) SpeechSettings.voiceFarsi(ctx) else SpeechSettings.voiceLatin(ctx)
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
        override fun onDone(utteranceId: String?) = finish(utteranceId, true)

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String?) = finish(utteranceId, false)
        override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId, false)

        private fun finish(id: String?, ok: Boolean) {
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
        waiting.add { tts?.let(block) }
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
                    waiting.clear()
                    shutdownTts()
                    if (wanted.isNotEmpty()) {
                        SpeechSettings.setEngine(ctx, "")
                        onError(AppLang.t("موتور گفتار انتخاب‌شده اجرا نشد و به موتور پیش‌فرض برگشت؛ دوباره امتحان کنید.", "The chosen speech engine didn't run and went back to the default engine; try again."))
                    } else {
                        onError(AppLang.t("موتور گفتار گوشی در دسترس نیست.", "The phone's speech engine isn't available."))
                    }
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
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopPlayer()
        shutdownTts()
        waiting.clear()
        utteranceDone.clear()
    }

    companion object {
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
