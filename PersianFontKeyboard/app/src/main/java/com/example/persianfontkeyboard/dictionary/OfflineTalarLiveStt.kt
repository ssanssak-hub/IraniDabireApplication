package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.translate.ExtAsr
import com.example.persianfontkeyboard.translate.LiveRecognizer
import com.example.persianfontkeyboard.translate.LiveSpeechSources
import com.example.persianfontkeyboard.translate.PackRecognizers
import com.example.persianfontkeyboard.translate.SherpaModels
import com.example.persianfontkeyboard.translate.VoskLiveRecognizer
import com.example.persianfontkeyboard.translate.WhisperLiveRecognizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * تبدیل زندهٔ صدا به متن برای پنل میکروفونِ تالار: همان «تشخیص‌گرهای جریانی» که ترجمهٔ زندهٔ استودیو فیلم
 * (زیرنویس و دوبله) به کار می‌برد، با همان موتوری که در «موتور تبدیل صدا به متن» انتخاب شده است.
 *
 * صدا تکه‌تکه با [feed] می‌رسد؛ متن نیمه‌کاره و نهایی در [buffer] جمع می‌شود و [onChange] (روی نخ اصلی) صدا زده می‌شود.
 * بارگذاری مدل ثانیه‌ها طول می‌کشد؛ برای همین روی نخ کارگرِ خودش انجام می‌شود و صدای رسیده تا آن موقع در صف می‌ماند.
 * همهٔ کارهای تشخیص‌گر روی یک نخ‌اند (قرارداد [LiveRecognizer]).
 */
class OfflineTalarLiveStt private constructor(
    private val app: Context,
    private val source: LiveSpeechSources.Source,
    private val speechCode: String
) {
    val buffer = LiveTextBuffer(OfflineTalarProtocol.MAX_TEXT)

    /** روی نخ اصلی: متن عوض شد. */
    var onChange: (() -> Unit)? = null

    /** روی نخ اصلی: موتور بالا نیامد (پیام برای کاربر). پس از آن [feed] بی‌اثر است. */
    var onError: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "talar-live-stt").apply { isDaemon = true } }
    private val posted = AtomicBoolean(false)
    @Volatile private var rec: LiveRecognizer? = null
    @Volatile private var dead = false
    @Volatile private var failed = false

    private val listener = object : LiveRecognizer.Listener {
        override fun onPartial(text: String) {
            buffer.setPartial(text)
            notifyChange()
        }

        override fun onFinal(lines: List<SubtitleLine>) {
            buffer.addFinal(lines.joinToString(" ") { it.text })
            notifyChange()
        }
    }

    private fun notifyChange() {
        // چند تغییر پشت‌سرهم یک بار نمایش داده می‌شود تا نخ اصلی زیر بار نرود
        if (posted.compareAndSet(false, true)) {
            main.post {
                posted.set(false)
                if (!dead) onChange?.invoke()
            }
        }
    }

    private fun begin() {
        exec.execute {
            if (dead) return@execute
            try {
                val r = create()
                r.listener = listener
                if (dead) { try { r.close() } catch (_: Throwable) { }; return@execute }
                rec = r
            } catch (t: Throwable) {
                failed = true
                val msg = t.message ?: AppLang.t("موتور تبدیل صدا به متن بالا نیامد.", "The speech-to-text engine didn't start.")
                main.post { if (!dead) onError?.invoke(msg) }
            }
        }
    }

    private fun create(): LiveRecognizer {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val maxChars = 200   // خط‌ها پس از ساخت به هم می‌چسبند؛ کوتاه‌کردن خط اینجا لازم نیست
        source.pack?.let { return PackRecognizers.create(app, it, speechCode, threads, maxChars) }
        when (val ext = source.ext) {
            is ExtAsr.Sherpa -> return SherpaModels.createRecognizer(app, ext.entry, speechCode, threads, maxChars)
            null -> {}
            else -> throw IllegalStateException(
                AppLang.t("این موتور برای متن زنده روی تالار پشتیبانی نمی‌شود.", "This engine isn't supported for live text in the hall.")
            )
        }
        val model = source.model ?: throw IllegalStateException("no model")
        val path = SpeechModels.target(app, model).absolutePath
        return if (model.engine == SpeechModels.Engine.VOSK) {
            VoskLiveRecognizer(path, persian = SpeechModels.langOf(model) == "fa", maxChars = maxChars)
        } else {
            val lang = speechCode.ifBlank { "auto" }
            WhisperLiveRecognizer(path, lang, threads, persian = lang == "fa", maxChars = maxChars)
        }
    }

    private val pending = java.util.concurrent.atomic.AtomicInteger(0)

    /** تعداد تکه‌های صدای در صفِ پردازش؛ خوراندن فایل با آن کند می‌شود تا صف از حافظه پر نشود. */
    fun pendingChunks(): Int = pending.get()

    /** صدای ۱۶kHz تک‌کاناله؛ از هر نخی. */
    fun feed(pcm: ShortArray) {
        if (dead || failed) return
        pending.incrementAndGet()
        try {
            exec.execute {
                try {
                    val r = rec ?: return@execute
                    if (dead) return@execute
                    try { r.feed(pcm) } catch (_: Throwable) { }
                } finally {
                    pending.decrementAndGet()
                }
            }
        } catch (_: Throwable) {
            pending.decrementAndGet()
        }
    }

    /** هرچه مانده نهایی می‌شود و بعد [done] (روی نخ اصلی). موتور بسته می‌شود. */
    fun finish(done: () -> Unit) {
        try {
            exec.execute {
                try { rec?.restart() } catch (_: Throwable) { }
                try { rec?.close() } catch (_: Throwable) { }
                rec = null
                main.post { if (!dead) done() }
                exec.shutdown()
            }
        } catch (_: Throwable) {
            main.post { if (!dead) done() }
        }
    }

    /** انصراف: کار در جریان قطع و موتور بسته می‌شود؛ هیچ پاسخی دیگر نمی‌آید. */
    fun cancel() {
        dead = true
        try { rec?.abort() } catch (_: Throwable) { }
        try {
            exec.execute {
                try { rec?.close() } catch (_: Throwable) { }
                rec = null
                exec.shutdown()
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        /**
         * موتور زنده را می‌سازد؛ اگر هیچ موتوری روی دستگاه نصب نیست null (پنل به «تبدیل پس از ضبط» برمی‌گردد).
         * انتخاب مثل ترجمهٔ زنده: اول مدل تیک‌خورده در «موتور تبدیل صدا به متن»، بعد هر Vosk/Whisper نصب‌شده.
         */
        fun open(c: Context, speechCode: String): OfflineTalarLiveStt? {
            val app = c.applicationContext
            val src = resolve(app, speechCode) ?: return null
            return OfflineTalarLiveStt(app, src, speechCode).also { it.begin() }
        }

        private fun resolve(c: Context, code: String): LiveSpeechSources.Source? {
            try {
                LiveSpeechSources.sttSelected(c, code)?.let { return LiveSpeechSources.fromEngine(it) }
            } catch (_: Throwable) {
            }
            val installed = try {
                SpeechModels.all.filter { SpeechModels.isInstalled(c, it) && (it.engine != SpeechModels.Engine.WHISPER || WhisperNative.available) }
            } catch (_: Throwable) {
                emptyList()
            }
            val pick = installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK && code != "auto" && it.id.contains("-$code") }
                ?: installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK }
                ?: installed.firstOrNull()
            return pick?.let { LiveSpeechSources.Source(model = it) }
        }
    }
}
