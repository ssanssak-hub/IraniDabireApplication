package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SpeechPacks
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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * ترجمهٔ صدای فیلم، با دو روش ورودی صدا:
 *
 *   الف) «هم‌زمان با پخش»: صدای پخش‌شده ([LiveAudioTap])
 *   ب) «جلوتر از پخش»: صدای دیکودشده از خود فایل ([LookAheadAudioFeeder])
 *
 *   ورودی → تشخیص گفتار (Vosk / Whisper / sherpa-onnx / سرویس سازگار با OpenAI) → خط‌های زمان‌دار
 *   → «موتور ترجمه» ([TranslateEngine]) → [track]
 *
 * زمان هر خط بر پایهٔ ساعت خودِ فیلم است (نه ساعت دیوار)، پس با مکث، پرش و تغییر سرعت پخش درست می‌ماند.
 * در روش «هم‌زمان» اگر پردازش از پخش عقب بماند، قدیمی‌ترین صدا کنار گذاشته می‌شود. در روش
 * «جلوتر» هیچ صدایی کنار گذاشته نمی‌شود (فشار معکوس در [LookAheadAudioFeeder]).
 *
 * ترجمهٔ هر خط با «زمینهٔ دو جملهٔ قبلی» ([TranslateContext]) انجام می‌شود و اگر خطا بدهد با تأخیر
 * فزاینده دوباره امتحان می‌شود ([TranslateRetry]).
 */
class LiveCaptionEngine(
    private val app: Context,
    private val scope: CoroutineScope,
    /** موقعیت فعلی پخش (میلی‌ثانیه)؛ فقط روی نخ اصلی صدا زده می‌شود. */
    private val positionMs: () -> Long
) : LiveAudioTap.Listener, LiveRecognizer.Listener, LookAheadAudioFeeder.Sink {

    class Config(
        /** مدل Vosk/Whisper؛ وقتی [ext] داریم می‌تواند null باشد. */
        val model: SpeechModels.Model?,
        /** زبان گفتار: کد زبان یا [TranslateLangs.AUTO]. برای Vosk از مدل گرفته می‌شود. */
        val speechLang: String,
        val target: String,
        val maxChars: Int = 42,
        /** false = بدون ترجمه (حالت «هر زبانی»): همان متن اصلی نشان داده می‌شود. */
        val translate: Boolean = true,
        /** مدل sherpa-onnx یا سرویس سازگار با OpenAI به‌جای مدل Vosk/Whisper. */
        val ext: ExtAsr? = null,
        /** فایل موتور «تبدیل صدا به متن» (Vosk / Whisper / tinyasr افزوده‌شده توسط کاربر). */
        val pack: SpeechPacks.Engine? = null
    ) {
        val modelId: String get() = ext?.id ?: pack?.let { LiveSpeechSources.PACK_PREFIX + it.id } ?: model?.id ?: ""
    }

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

    /** تأخیرهای اخیر (تشخیص + ترجمه) برای محاسبهٔ بافر پویا. */
    val latency = LatencyTracker()

    /** متن نیمه‌کارهٔ گفتار (فوری، ترجمه‌نشده). */
    @Volatile var partial: String = ""
        private set
    /** آخرین زمان پخش که نخ اصلی گزارش کرده (ثانیه)؛ از onTick به‌روز می‌شود. */
    @Volatile var playheadSec: Double = 0.0
    @Volatile var lastError: String? = null
        private set
    @Volatile var statusText: String = ""
        private set
    @Volatile var running = false
        private set
    @Volatile var configured: Config? = null
        private set

    /** زبان اصلی گفتار؛ [TranslateLangs.AUTO] یعنی نامشخص. */
    @Volatile var sourceLang: String = TranslateLangs.AUTO
        private set

    /** تا کجای فیلم (ثانیه) صدا به تشخیص‌گر داده شده است. */
    @Volatile var processedUntilSec: Double = 0.0
        private set

    /** آیا صدا از دیکودرِ جلوتر از پخش می‌آید؟ */
    @Volatile var aheadMode = false
        private set

    val pendingTranslations: Int get() = pending.get()

    /** روی نخ اصلی: یک خط تازه ترجمه شد. */
    @Volatile var onTranslated: ((LiveCue) -> Unit)? = null
    /** روی نخ اصلی: وضعیت یا خطا عوض شد. */
    @Volatile var onStatus: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val queue = LinkedBlockingQueue<Item>()
    private val queuedSamples = AtomicLong(0)
    private val epochBase = ConcurrentHashMap<Int, Double>()
    private val sem = Semaphore(2)
    private val pending = AtomicInteger(0)
    private var worker: Thread? = null
    private var recognizer: LiveRecognizer? = null

    /**
     * شمارندهٔ نسل نخ کارگر. با stop() و start() پشت‌سرهم، `running` دوباره true می‌شد و نخ قدیمیِ هنوز زنده
     * (مثلاً وسط رمزگشایی بومی که قطع‌شدنی نیست) به حلقه برمی‌گشت و هم‌زمان با نخ تازه از یک صف می‌خواند و
     * یک مدل دوم را در حافظه نگه می‌داشت. حالا هر نخ فقط تا وقتی نسل خودش جاری است کار می‌کند.
     */
    @Volatile private var generation = 0

    /** دو جملهٔ اخیر برای زمینهٔ ترجمه؛ با پرش یا شروع مجدد پاک می‌شود چون زمینه از جای دیگر است. */
    private val recent = ArrayList<String>()

    private fun clearRecent() = synchronized(recent) { recent.clear() }

    // اندازه‌گیری تأخیر: زمان دیواریِ رسیدن صدای هر ثانیهٔ فیلم به تشخیص‌گر
    private val marks = ArrayList<DoubleArray>()
    private var lastMarkSec = -1
    private val fedWall = ConcurrentHashMap<Long, Long>()

    // وضعیت نخ کارگر
    private var curEpoch = Int.MIN_VALUE
    private var segStartSample = 0L
    private var segBaseSec = 0.0
    private var fallbackBase = 0.0
    private var failedTranslations = 0
    private var lastStatusPost = 0L

    // ─────────── چرخهٔ حیات ───────────

    /**
     * شروع. اگر مدل آماده نباشد، متن خطا برمی‌گردد (وگرنه null).
     * [ahead] = true: صدا از [LookAheadAudioFeeder] می‌آید و [tap] لازم نیست.
     */
    fun start(tap: LiveAudioTap?, config: Config, ahead: Boolean = false): String? {
        if (running) stop()
        val ext = config.ext
        val model = config.model
        val pack = config.pack
        if (pack != null) {
            if (!java.io.File(pack.path).exists()) {
                return AppLang.t("فایل «${pack.title}» پیدا نشد.", "The file “${pack.title}” wasn't found.")
            }
        } else if (ext == null) {
            if (model == null) return AppLang.t("مدلی انتخاب نشده است.", "No model is selected.")
            if (!SpeechModels.isInstalled(app, model)) {
                return AppLang.t("مدل «${model.title}» نصب نیست.", "The model “${model.title}” isn't installed.")
            }
        }
        configured = config
        lastError = null
        partial = ""
        queue.clear()
        queuedSamples.set(0)
        epochBase.clear()
        fedWall.clear()
        clearRecent()
        synchronized(marks) { marks.clear() }
        lastMarkSec = -1
        curEpoch = Int.MIN_VALUE
        failedTranslations = 0
        aheadMode = ahead
        val chosen = config.speechLang.takeIf { it != "auto" && it.isNotBlank() }
        // زبان اصلی: برای Vosk از خود مدل، برای sherpa از زبان مدل، وگرنه از انتخاب کاربر
        sourceLang = when {
            ext is ExtAsr.Sherpa -> ext.entry.lang.ifBlank { chosen ?: TranslateLangs.AUTO }
            ext != null -> chosen ?: TranslateLangs.AUTO
            pack != null && pack.kind == SpeechPacks.Kind.VOSK -> pack.langs.firstOrNull() ?: chosen ?: TranslateLangs.AUTO
            pack != null -> chosen ?: TranslateLangs.AUTO
            model != null && model.engine == SpeechModels.Engine.VOSK -> SpeechModels.langOf(model).ifBlank { "en" }
            else -> chosen ?: TranslateLangs.AUTO
        }
        val myGen = ++generation
        running = true
        setStatus(AppLang.t("در حال بارگذاری مدل گفتار…", "Loading the speech model…"))
        if (ahead) {
            tap?.listener = null
        } else {
            // پایهٔ زمانِ دورهٔ نخست؛ بقیه از onFlush می‌آیند
            epochBase[0] = positionMs() / 1000.0
            tap?.listener = this
        }
        worker = Thread({ runWorker(config, myGen) }, "live-caption").also {
            it.isDaemon = true
            it.start()
        }
        return null
    }

    fun stop() {
        running = false
        generation++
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
        processedUntilSec = 0.0
        clearRecent()
    }

    /** خطِ از پیش پردازش‌شده (از ذخیرهٔ قبلی همین فیلم) را بدون هیچ پردازشی می‌افزاید. */
    fun addCached(start: Double, end: Double, original: String, translated: String?) {
        val cue = track.add(start, end, original)
        cue.translated = translated
    }

    /** هنگام شروع مجدد از جای دیگری از فیلم، پیشرفت پردازش از همان‌جا شمارش می‌شود. */
    fun resetProgress(sec: Double) {
        processedUntilSec = sec
    }

    /** چند ثانیه صدا همین الان در صف پردازش مانده ([LookAheadAudioFeeder.Sink]). */
    override fun queuedSeconds(): Double = queuedSamples.get().toDouble() / RATE

    // ─────────── ورودی صدا: روش «جلوتر از پخش» ───────────

    override fun aheadReset() {
        queue.clear()
        queuedSamples.set(0)
        clearRecent()
    }

    override fun aheadFlush(epoch: Int, baseSec: Double) {
        if (!running) return
        epochBase[epoch] = baseSec
        processedUntilSec = baseSec
        clearRecent()
        queue.offer(Item.Flush(epoch))
    }

    override fun aheadPcm(epoch: Int, startSample: Long, pcm: ShortArray) {
        if (!running) return
        queuedSamples.addAndGet(pcm.size.toLong())
        queue.offer(Item.Pcm(epoch, startSample, pcm))
    }

    // ─────────── ورودی صدا: روش «هم‌زمان با پخش» (نخ پخش) ───────────

    override fun onPcm(epoch: Int, startSample: Long, pcm: ShortArray) {
        if (!running) return
        queuedSamples.addAndGet(pcm.size.toLong())
        queue.offer(Item.Pcm(epoch, startSample, pcm))
    }

    override fun onFlush(epoch: Int) {
        if (!running) return
        clearRecent()
        queue.offer(Item.Flush(epoch))
        // موقعیت پخش را فقط نخ اصلی می‌تواند بخواهد؛ پس از پرش، همان نقطهٔ تازه است
        main.post { epochBase[epoch] = positionMs() / 1000.0 }
    }

    // ─────────── نخ کارگر ───────────

    private fun runWorker(config: Config, myGen: Int) {
        var rec: LiveRecognizer? = null
        try {
            rec = createRecognizer(config)
            if (generation != myGen) return          // در حین بارگذاری مدل، stop()/start() تازه‌ای آمده
            recognizer = rec
            rec.listener = this
            setStatus(AppLang.t("🎙 در حال گوش دادن به صدای فیلم…", "🎙 Listening to the movie's audio…"))
            var expected = -1L
            var dropping = false
            while (running && generation == myGen) {
                val polled: Item? = try {
                    queue.poll(250, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    null
                }
                val item = polled ?: continue
                if (generation != myGen) break
                when (item) {
                    is Item.Flush -> {
                        rec.restart()
                        curEpoch = item.epoch
                        expected = -1L
                    }
                    is Item.Pcm -> {
                        val left = queuedSamples.addAndGet(-item.pcm.size.toLong())
                        val lag = left.toDouble() / RATE
                        if (!aheadMode) {
                            if (dropping) {
                                if (lag <= LOW_LAG_SEC) dropping = false
                            } else if (lag > HIGH_LAG_SEC) {
                                dropping = true
                            }
                            if (dropping) {
                                expected = -1L          // شکاف: تشخیص‌گر دوباره شروع می‌شود
                                continue
                            }
                        }
                        if (item.epoch != curEpoch || item.startSample != expected) {
                            rec.restart()
                            curEpoch = item.epoch
                            segStartSample = item.startSample
                            // اگر پایهٔ زمانِ این دوره هنوز نرسیده، نخستین نمونه روی «اکنون» می‌گذاریم
                            fallbackBase = playheadSec - item.startSample.toDouble() / RATE
                        }
                        expected = item.startSample + item.pcm.size
                        val base = epochBase[curEpoch] ?: fallbackBase
                        segBaseSec = base + segStartSample.toDouble() / RATE
                        rec.feed(item.pcm)
                        val fedUntil = base + (item.startSample + item.pcm.size).toDouble() / RATE
                        processedUntilSec = fedUntil
                        markFed(fedUntil)
                        if (aheadMode) postAheadStatus() else postLagStatus(lag)
                    }
                }
            }
            if (generation == myGen) rec.restart()      // نخ قدیمی خط‌های کهنه به مسیر تازه نریزد
        } catch (_: InterruptedException) {
            // توقف عادی
        } catch (t: Throwable) {
            if (running && generation == myGen) {
                lastError = when (t) {
                    is OutOfMemoryError -> AppLang.t("حافظهٔ دستگاه کافی نبود؛ مدل کوچک‌تری انتخاب کنید.", "The device memory wasn't enough; choose a smaller model.")
                    else -> t.message ?: t.javaClass.simpleName
                }
                setStatus(AppLang.t("⚠ تشخیص گفتار متوقف شد: ", "⚠ Speech recognition stopped: ") + lastError)
                // صدای صف‌شده را رها کن تا خوراک‌دهندهٔ «جلوتر از پخش» پشت صف پر گیر نکند
                queue.clear()
                queuedSamples.set(0)
            }
        } finally {
            try {
                rec?.close()
            } catch (_: Throwable) {
            }
            if (recognizer === rec) recognizer = null
            // با خطا هم باید running=false شود: کنترلر فقط با «lastError != null && !running» می‌فهمد موتور مرده است.
            // پیش‌تر در حالت خطا true می‌ماند و پخش فیلم تا پایان بافر اولیه (۴۵ تا ۳۰۰ ثانیه) متوقف می‌ماند.
            if (generation == myGen) running = false
        }
    }

    private fun createRecognizer(config: Config): LiveRecognizer {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        config.pack?.let { return PackRecognizers.create(app, it, config.speechLang, threads, config.maxChars) }
        when (val ext = config.ext) {
            is ExtAsr.Sherpa -> return SherpaModels.createRecognizer(app, ext.entry, config.speechLang, threads, config.maxChars)
            is ExtAsr.Http -> {
                val lang = config.speechLang.ifBlank { "auto" }
                return HttpAsrRecognizer(ext.url, ext.key, ext.model, lang, lang == "fa", config.maxChars)
            }
            null -> {}
        }
        val model = config.model ?: throw IllegalStateException("no model")
        val path = SpeechModels.target(app, model).absolutePath
        return if (model.engine == SpeechModels.Engine.VOSK) {
            VoskLiveRecognizer(path, persian = SpeechModels.langOf(model) == "fa", maxChars = config.maxChars)
        } else {
            val lang = config.speechLang.ifBlank { "auto" }
            WhisperLiveRecognizer(path, lang, threads, persian = lang == "fa", maxChars = config.maxChars)
        }
    }

    private fun markFed(mediaEnd: Double) {
        val s = mediaEnd.toInt()
        if (s == lastMarkSec) return
        lastMarkSec = s
        synchronized(marks) {
            marks.add(doubleArrayOf(mediaEnd, System.currentTimeMillis().toDouble()))
            if (marks.size > 400) marks.removeAt(0)
        }
    }

    private fun fedWallOf(mediaEnd: Double): Long? = synchronized(marks) {
        var found: Long? = null
        for (m in marks) {
            if (m[0] >= mediaEnd) {
                found = m[1].toLong()
                break
            }
        }
        found ?: marks.lastOrNull()?.get(1)?.toLong()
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

    private fun postAheadStatus() {
        val now = System.currentTimeMillis()
        if (now - lastStatusPost < 1500) return
        lastStatusPost = now
        setStatus(AppLang.t("🎙 پیش‌پردازش جلوتر از پخش فعال است", "🎙 Look-ahead processing is on"))
    }

    private fun setStatus(text: String) {
        statusText = text
        val cb = onStatus ?: return
        main.post { cb() }
    }

    // ─────────── خروجی تشخیص‌گر (نخ کارگر) ───────────

    override fun onPartial(text: String) {
        partial = text
    }

    override fun onFinal(lines: List<SubtitleLine>) {
        partial = ""
        val cfg = configured
        // مدل‌های شبیه Whisper (و سرویس/sherpa) در سکوت متن ساختگی تولید می‌کنند
        val dropHallucinations = cfg != null &&
            (cfg.ext != null || cfg.model?.engine == SpeechModels.Engine.WHISPER || cfg.pack?.kind == SpeechPacks.Kind.WHISPER) &&
            LiveTranslateSettings.hallucinationFilter(app)
        for (l in lines) {
            val text = SubtitleSegmenter.clean(l.text, false)
            if (text.isBlank()) continue
            if (dropHallucinations && AsrHallucinationFilter.isLikelyHallucination(text, l.endSeconds - l.startSeconds)) continue
            val start = segBaseSec + l.startSeconds
            val end = segBaseSec + l.endSeconds
            val cue = track.add(start, end, text)
            fedWallOf(end)?.let { fedWall[cue.id] = it }
            // جمله‌های قبلی را پیش از افزودن جملهٔ جاری برمی‌داریم
            val prev = synchronized(recent) {
                val copy = ArrayList(recent)
                recent.add(text)
                while (recent.size > TranslateContext.MAX_PREVIOUS) recent.removeAt(0)
                copy
            }
            translate(cue, prev)
        }
    }

    private fun noteLatency(cue: LiveCue) {
        val fed = fedWall.remove(cue.id) ?: return
        latency.record((System.currentTimeMillis() - fed) / 1000.0)
    }

    private fun translate(cue: LiveCue, previous: List<String>) {
        val config = configured ?: return
        val from = sourceLang
        val to = config.target
        if (!config.translate || from == to) {
            cue.translated = cue.original
            noteLatency(cue)
            return
        }
        pending.incrementAndGet()
        scope.launch(Dispatchers.IO) {
            try {
                if (!running) return@launch
                try {
                    val wrapped = TranslateContext.wrap(previous, cue.original)
                    val r = TranslateRetry.run(
                        isActive = { running },
                        onRetry = { n, t ->
                            lastError = t.message ?: t.javaClass.simpleName
                            setStatus(AppLang.t("⚠ ترجمه ناموفق بود؛ تلاش مجدد ($n)…", "⚠ Translation failed; retrying ($n)…"))
                        }
                    ) {
                        sem.withPermit {
                            TranslateEngine.translate(app, wrapped.text, from, to, useHistory = true, record = false, live = true)
                        }
                    }
                    var text = r.text
                    if (wrapped.previousCount > 0) {
                        // اگر موتور جداکننده را حفظ نکرد، همان جمله را تنها ترجمه می‌کنیم
                        text = TranslateContext.unwrap(text, wrapped.previousCount)
                            ?: sem.withPermit {
                                TranslateEngine.translate(app, cue.original, from, to, useHistory = true, record = false, live = true).text
                            }
                    }
                    cue.translated = text
                    // اگر ترجمه دیر رسید، دست‌کم به اندازهٔ زمان خواندن روی صفحه بماند
                    cue.showUntil = max(cue.end + 0.3, playheadSec + CaptionMix.readSeconds(text))
                    failedTranslations = 0
                    noteLatency(cue)
                    val cb = onTranslated
                    if (cb != null) main.post { cb(cue) }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    failedTranslations++
                    fedWall.remove(cue.id)
                    lastError = (t as? TranslateEngine.Failure)?.details?.firstOrNull() ?: t.message ?: t.javaClass.simpleName
                    cue.showUntil = max(cue.end + 0.3, playheadSec + CaptionMix.readSeconds(cue.original))
                    if (failedTranslations in 1..3 || failedTranslations % 10 == 0) {
                        setStatus(AppLang.t("⚠ ترجمه ناموفق بود: ", "⚠ Translation failed: ") + lastError)
                    }
                }
            } finally {
                pending.decrementAndGet()
            }
        }
    }

    /** خط‌های ساخته‌شده برای ذخیره به SRT. [translated] = ترجمه، [bilingual] = ترجمه بالا و اصل پایین. */
    fun exportLines(translated: Boolean, bilingual: Boolean): List<SubtitleLine> =
        track.snapshot().map {
            val text = if (translated) CaptionMix.forExport(it.original, it.translated, bilingual) else it.original
            SubtitleLine(text, it.start, it.end)
        }

    /** خط‌های ساخته‌شده با متن اصلی و ترجمه (برای پنجرهٔ مشترک خروجی). */
    fun exportPairs(): List<com.example.persianfontkeyboard.mediatext.TLine> =
        track.snapshot().map { com.example.persianfontkeyboard.mediatext.TLine(it.start, it.end, it.original, it.translated) }
}
