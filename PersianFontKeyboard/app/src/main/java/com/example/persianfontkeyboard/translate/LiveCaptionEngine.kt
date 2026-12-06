package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * ترجمهٔ لحظه‌ایِ صدای فیلم:
 *
 *   صدای پخش‌شده ([LiveAudioTap])  →  تشخیص گفتار ([VoskLiveRecognizer] / [WhisperLiveRecognizer])
 *   →  خط‌های زمان‌دار  →  «موتور ترجمه» ([TranslateEngine])  →  [track]
 *
 * زمان هر خط بر پایهٔ ساعت خودِ فیلم است (نه ساعت دیوار)، پس با مکث، پرش و تغییر سرعت پخش درست می‌ماند و
 * خط‌هایی که یک بار ساخته شده‌اند با برگشتن به عقب دوباره نمایش داده می‌شوند.
 * اگر پردازش از پخش عقب بماند، قدیمی‌ترین صدا کنار گذاشته می‌شود تا زیرنویس همیشه به «اکنون» نزدیک باشد.
 */
class LiveCaptionEngine(
    private val app: Context,
    private val scope: CoroutineScope,
    /** موقعیت فعلی پخش (میلی‌ثانیه)؛ فقط روی نخ اصلی صدا زده می‌شود. */
    private val positionMs: () -> Long
) : LiveAudioTap.Listener, LiveRecognizer.Listener {

    class Config(
        val model: SpeechModels.Model,
        /** زبان گفتار: کد زبان یا [TranslateLangs.AUTO]. برای Vosk از مدل گرفته می‌شود. */
        val speechLang: String,
        val target: String,
        val maxChars: Int = 42
    )

    private sealed class Item {
        class Pcm(val epoch: Int, val startSample: Long, val pcm: ShortArray) : Item()
        class Flush(val epoch: Int) : Item()
    }

    companion object {
        private const val RATE = 16_000
        private const val HIGH_LAG_SEC = 20
        private const val LOW_LAG_SEC = 3
    }

    val track = LiveTrack()

    /** متن نیمه‌کارهٔ گفتار (فوری، ترجمه‌نشده). */
    @Volatile var partial: String = ""
        private set
    /** آخرین زمان پخش که نخ اصلی گزارش کرده (ثانیه)؛ از [onTick] به‌روز می‌شود. */
    @Volatile var playheadSec: Double = 0.0
    @Volatile var lastError: String? = null
        private set
    @Volatile var statusText: String = ""
        private set
    @Volatile var running = false
        private set
    @Volatile var configured: Config? = null
        private set

    /** روی نخ اصلی: یک خط تازه ترجمه شد. */
    @Volatile var onTranslated: ((LiveCue) -> Unit)? = null
    /** روی نخ اصلی: وضعیت یا خطا عوض شد. */
    @Volatile var onStatus: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val queue = LinkedBlockingQueue<Item>()
    private val queuedSamples = AtomicLong(0)
    private val epochBase = ConcurrentHashMap<Int, Double>()
    private val sem = Semaphore(2)
    private var worker: Thread? = null
    private var recognizer: LiveRecognizer? = null

    // وضعیت نخ کارگر
    private var curEpoch = Int.MIN_VALUE
    private var segStartSample = 0L
    private var segBaseSec = 0.0
    private var fallbackBase = 0.0
    private var fromLang = TranslateLangs.AUTO
    private var failedTranslations = 0
    private var lastStatusPost = 0L

    // ───────────── چرخهٔ حیات ─────────────

    /** شروع. اگر مدل آماده نباشد، متن خطا برمی‌گردد (وگرنه null). تشخیص‌گر روی نخ کارگر بارگذاری می‌شود. */
    fun start(tap: LiveAudioTap, config: Config): String? {
        if (running) stop()
        if (!SpeechModels.isInstalled(app, config.model)) {
            return AppLang.t("مدل «${config.model.title}» نصب نیست.", "The model “${config.model.title}” isn't installed.")
        }
        configured = config
        lastError = null
        partial = ""
        queue.clear()
        queuedSamples.set(0)
        epochBase.clear()
        curEpoch = Int.MIN_VALUE
        failedTranslations = 0
        fromLang = when {
            config.model.engine == SpeechModels.Engine.VOSK -> if (config.model.id.contains("-fa")) "fa" else "en"
            config.speechLang != "auto" && config.speechLang.isNotBlank() -> config.speechLang
            else -> TranslateLangs.AUTO
        }
        running = true
        setStatus(AppLang.t("در حال بارگذاری مدل گفتار…", "Loading the speech model…"))
        // پایهٔ زمانِ دورهٔ نخست؛ بقیه از onFlush می‌آیند
        epochBase[0] = positionMs() / 1000.0
        tap.listener = this
        worker = Thread({ runWorker(config) }, "live-caption").also {
            it.isDaemon = true
            it.start()
        }
        return null
    }

    fun stop() {
        running = false
        try {
            recognizer?.abort()
        } catch (_: Throwable) {
        }
        worker?.interrupt()
        worker = null
        queue.clear()
        queuedSamples.set(0)
        partial = ""
    }

    /** خط‌ها و متن‌های ساخته‌شده را پاک می‌کند (مثلاً با تعویض فیلم). */
    fun clearTrack() {
        track.clear()
        partial = ""
    }

    // ───────────── ورودی صدا (نخ پخش) ─────────────

    override fun onPcm(epoch: Int, startSample: Long, pcm: ShortArray) {
        if (!running) return
        queuedSamples.addAndGet(pcm.size.toLong())
        queue.offer(Item.Pcm(epoch, startSample, pcm))
    }

    override fun onFlush(epoch: Int) {
        if (!running) return
        queue.offer(Item.Flush(epoch))
        // موقعیت پخش را فقط نخ اصلی می‌تواند بخواند؛ پس از پرش، همان نقطهٔ تازه است
        main.post { epochBase[epoch] = positionMs() / 1000.0 }
    }

    // ───────────── نخ کارگر ─────────────

    private fun runWorker(config: Config) {
        var rec: LiveRecognizer? = null
        try {
            rec = createRecognizer(config)
            recognizer = rec
            rec.listener = this
            setStatus(AppLang.t("🎙 در حال گوش دادن به صدای فیلم…", "🎙 Listening to the movie's audio…"))
            var expected = -1L
            var dropping = false
            while (running) {
                val polled: Item? = try {
                    queue.poll(250, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    null
                }
                val item = polled ?: continue
                when (item) {
                    is Item.Flush -> {
                        rec.restart()
                        curEpoch = item.epoch
                        expected = -1L
                    }
                    is Item.Pcm -> {
                        val left = queuedSamples.addAndGet(-item.pcm.size.toLong())
                        val lag = left.toDouble() / RATE
                        if (dropping) {
                            if (lag <= LOW_LAG_SEC) dropping = false
                        } else if (lag > HIGH_LAG_SEC) {
                            dropping = true
                        }
                        if (dropping) {
                            expected = -1L          // شکاف: تشخیص‌گر دوباره شروع می‌شود
                            continue
                        }
                        if (item.epoch != curEpoch || item.startSample != expected) {
                            rec.restart()
                            curEpoch = item.epoch
                            segStartSample = item.startSample
                            // اگر پایهٔ زمانِ این دوره هنوز نرسیده (مثلاً ترجمه وسط پخش روشن شد)، نخستین نمونه را
                            // روی «اکنون» می‌گذاریم؛ وقتی پایهٔ دقیق رسید، خودکار جایگزین می‌شود
                            fallbackBase = playheadSec - item.startSample.toDouble() / RATE
                        }
                        expected = item.startSample + item.pcm.size
                        segBaseSec = (epochBase[curEpoch] ?: fallbackBase) + segStartSample.toDouble() / RATE
                        rec.feed(item.pcm)
                        postLagStatus(lag)
                    }
                }
            }
            rec.restart()
        } catch (ie: InterruptedException) {
            // توقف عادی
        } catch (t: Throwable) {
            if (running) {
                lastError = when (t) {
                    is OutOfMemoryError -> AppLang.t("حافظهٔ دستگاه کافی نبود؛ مدل کوچک‌تری انتخاب کنید.", "The device memory wasn't enough; choose a smaller model.")
                    else -> t.message ?: t.javaClass.simpleName
                }
                setStatus(AppLang.t("⚠ تشخیص گفتار متوقف شد: ", "⚠ Speech recognition stopped: ") + lastError)
            }
        } finally {
            try {
                rec?.close()
            } catch (_: Throwable) {
            }
            if (recognizer === rec) recognizer = null
            if (running && lastError == null) running = false
        }
    }

    private fun createRecognizer(config: Config): LiveRecognizer {
        val path = SpeechModels.target(app, config.model).absolutePath
        return if (config.model.engine == SpeechModels.Engine.VOSK) {
            VoskLiveRecognizer(path, persian = config.model.id.contains("-fa"), maxChars = config.maxChars)
        } else {
            val lang = config.speechLang.ifBlank { "auto" }
            WhisperLiveRecognizer(
                path, lang, Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                persian = lang == "fa", maxChars = config.maxChars
            )
        }
    }

    private fun postLagStatus(lagSec: Double) {
        val now = System.currentTimeMillis()
        if (now - lastStatusPost < 1500) return
        lastStatusPost = now
        val text = if (lagSec > 2.0) {
            AppLang.t("🎙 ترجمهٔ زنده · پردازش ${lagSec.toInt()} ثانیه عقب است (مدل سبک‌تر بردارید)", "🎙 Live translation · processing is ${lagSec.toInt()} s behind (use a lighter model)")
        } else {
            AppLang.t("🎙 ترجمهٔ زنده فعال است", "🎙 Live translation is on")
        }
        setStatus(text)
    }

    private fun setStatus(text: String) {
        statusText = text
        val cb = onStatus ?: return
        main.post { cb() }
    }

    // ───────────── خروجی تشخیص‌گر (نخ کارگر) ─────────────

    override fun onPartial(text: String) {
        partial = text
    }

    override fun onFinal(lines: List<SubtitleLine>) {
        partial = ""
        for (l in lines) {
            val text = SubtitleSegmenter.clean(l.text, false)
            if (text.isBlank()) continue
            val cue = track.add(segBaseSec + l.startSeconds, segBaseSec + l.endSeconds, text)
            translate(cue)
        }
    }

    private fun translate(cue: LiveCue) {
        val config = configured ?: return
        val from = fromLang
        val to = config.target
        if (from == to) {
            cue.translated = cue.original
            return
        }
        scope.launch(Dispatchers.IO) {
            sem.withPermit {
                if (!running) return@withPermit
                try {
                    val r = TranslateEngine.translate(app, cue.original, from, to, useHistory = true, record = false)
                    cue.translated = r.text
                    // اگر ترجمه دیر رسید، دست‌کم به اندازهٔ زمان خواندن روی صفحه بماند
                    cue.showUntil = max(cue.end + 0.3, playheadSec + CaptionMix.readSeconds(r.text))
                    failedTranslations = 0
                    val cb = onTranslated
                    if (cb != null) main.post { cb(cue) }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    failedTranslations++
                    lastError = (t as? TranslateEngine.Failure)?.details?.firstOrNull() ?: t.message ?: t.javaClass.simpleName
                    cue.showUntil = max(cue.end + 0.3, playheadSec + CaptionMix.readSeconds(cue.original))
                    if (failedTranslations in 1..3 || failedTranslations % 10 == 0) {
                        setStatus(AppLang.t("⚠ ترجمه ناموفق بود (متن اصلی نشان داده می‌شود): ", "⚠ Translation failed (the original text is shown): ") + lastError)
                    }
                }
            }
        }
    }

    /** خط‌های ساخته‌شده برای ذخیره به SRT. [translated] = ترجمه، [bilingual] = ترجمه بالا و اصل پایین. */
    fun exportLines(translated: Boolean, bilingual: Boolean): List<SubtitleLine> =
        track.snapshot().map {
            val text = if (translated) CaptionMix.forExport(it.original, it.translated, bilingual) else it.original
            SubtitleLine(text, it.start, it.end)
        }
}
