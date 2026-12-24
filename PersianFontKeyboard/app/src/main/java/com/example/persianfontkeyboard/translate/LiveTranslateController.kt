package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AutoSubtitleActivity
import com.example.persianfontkeyboard.MovieFormat
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SrtSubtitleParser
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.dictionary.SpeechEngineActivity
import com.example.persianfontkeyboard.dictionary.SttEngineActivity
import com.example.persianfontkeyboard.dictionary.WordSearchActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * رابط میان «موتور ترجمه» (بخش فرهنگ واژگان) و پلیر آنلاین فیلم.
 *
 * سه کار می‌کند که هر کدام جدا روشن/خاموش می‌شوند:
 *  ۱) ترجمهٔ فایل زیرنویسِ بارگذاری‌شده، خط‌به‌خط و هم‌زمان با پخش ([LiveSubtitleTranslator])
 *  ۲) شنیدن صدای خودِ فیلم، ساخت زیرنویس و ترجمهٔ آن ([LiveCaptionEngine])
 *  ۳) دوبلهٔ صوتی با موتور گفتار برنامه ([AheadDubber])
 *
 * کارهایی که بر اساس تنظیمات انجام می‌شوند:
 *  • پردازش جلوتر از پخش با بافر پویا L = p95(تأخیر) × ۱٫۵ + حاشیه، بافر اولیه پیش از شروع پخش،
 *    بازسازی بافر با پرش، و ذخیرهٔ نتیجه (کامل یا تدریجی) برای دفعهٔ بعد (فایل‌های محلی/واردشده/دانلودشده و لینک مستقیم).
 *  • زبان زیرنویس: «هر زبانی» یا زبان مشخص (با حالت «فقط همان زبان»).
 *  • فونت و اندازهٔ زیرنویس: اپلیکیشن یا گوشی، با پس‌زمینهٔ اختیاری.
 *  • صدای اصلی فیلم هنگام دوبله: پخش نشود / کم‌صدا / بدون تغییر.
 *  • محدودیت شبکه/باتری: با Wi‑Fi نبودن یا باتری کم، فاصلهٔ پیش‌پردازش به حداقل می‌رسد.
 *  • مدل گفتار: Vosk، Whisper، یا مدل‌های اضافی ([ExtAsr]: sherpa-onnx روی گوشی یا سرویس سازگار با OpenAI).
 *
 * پلیر فقط چند تابع کوچک این کلاس را صدا می‌زند؛ همهٔ منطق و پنجره‌ها این‌جاست.
 */
@OptIn(UnstableApi::class)
class LiveTranslateController(
    private val act: AppCompatActivity,
    private val player: () -> ExoPlayer?,
    /** خط‌های زیرنویسِ فعلی پلیر (مرتب بر پایهٔ زمان). */
    private val subtitleLines: () -> List<SubtitleLine>,
    private val subtitleDelaySec: () -> Double,
    /** شناسهٔ کوتاه فیلم برای نام فایل‌های ذخیره‌شده. */
    private val keyHash: () -> String,
    /** یک فایل SRT را به‌عنوان زیرنویس فعلی پلیر بارگذاری می‌کند. */
    private val useSrt: (ByteArray, String) -> Unit,
    private val toast: (String) -> Unit
) {
    private val app: Context = act.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tap = LiveAudioTap()
    private val swap = AmbienceSwapProcessor()
    private val adv = AdvancedDub(app, swap)
    private val translator = LiveSubtitleTranslator(app, scope)
    private var engine: LiveCaptionEngine? = null
    private var dubber: AheadDubber? = null
    private var statusView: TextView? = null
    private var dialogRef: android.app.Dialog? = null
    private var advDialogRef: android.app.Dialog? = null

    /**
     * هدرهای HTTP لینک فعلی (مثل Referer یا Cookie)؛ پلیر پیش از پخش مقدار می‌دهد.
     * بدون آن، لینک‌هایی که هدر خاص لازم دارند به روش هم‌زمان با پخش برمی‌گردند.
     */
    @Volatile var requestHeaders: Map<String, String>? = null

    /**
     * نشانی کانال زندهٔ HLS فعلی. پلیر کانال‌ها پیش از پخش مقدار می‌دهد (و برای غیر HLS null می‌گذارد).
     * با این نشانی، «تأخیر عمدی + FFmpeg جدا» ([LiveEdgeSession]) می‌تواند صدا را از لبهٔ زنده بخواند.
     */
    @Volatile var liveEdgeUrl: String? = null

    // ── پردازش جلوتر از پخش ──
    private val dubLatency = LatencyTracker()
    private var feeder: LookAheadAudioFeeder? = null
    private var aheadActive = false
    private var cachedFull = false
    private var cacheSaved = false
    private var fullPass = false
    private var feederUri: Uri? = null
    private var lastSourceUri: Uri? = null
    private var sessionStart = 0.0
    private var lastRestartWall = 0L
    private var lastTickPos = -1.0
    private var lastPreferredLang: String? = null
    @Volatile private var playheadForFeeder = 0.0

    // ── تأخیر عمدی + FFmpeg جدا (کانال‌های زندهٔ HLS) ──
    private val edge = LiveEdgeSession(app, player, engineSink()).also { s ->
        s.onRunning = { onEdgeRunning() }
        s.onFailed = { why -> onEdgeFailed(why) }
    }

    /** موتور هنوز ساخته نشده ممکن است؛ این پل همیشه به موتور فعلی می‌رسد. */
    private fun engineSink(): LookAheadAudioFeeder.Sink = object : LookAheadAudioFeeder.Sink {
        override fun aheadReset() { engine?.aheadReset() }
        override fun aheadFlush(epoch: Int, baseSec: Double) { engine?.aheadFlush(epoch, baseSec) }
        override fun aheadPcm(epoch: Int, startSample: Long, pcm: ShortArray) { engine?.aheadPcm(epoch, startSample, pcm) }
        override fun queuedSeconds(): Double = engine?.queuedSeconds() ?: 0.0
    }

    // ── ذخیرهٔ تدریجی و محدودیت شبکه/باتری ──
    private val partialPlan = PartialCachePlan()
    private var coveredUntil = 0.0
    private var lastSavedCovered = 0.0
    private var powerRestricted = false
    private var lastPowerCheck = 0L

    // ── بافر اولیه پیش از پخش (با پرش هم دوباره ساخته می‌شود) ──
    private var holding = false
    private var holdSinceWall = 0L
    private var holdStartPos = 0.0
    private var holdTarget = 0.0
    private var holdResume = true

    // ─────────── شرط‌های کمکی ───────────

    private fun placeOn() = LiveTranslateSettings.placeEnabled(app)
    private fun anyLang() = LiveTranslateSettings.anyLanguage(app)
    private fun strict() = LiveTranslateSettings.strictLanguage(app) && !anyLang()
    private fun fileOn() = placeOn() && LiveTranslateSettings.fileEnabled(app) && !anyLang()
    private fun audioOn() = placeOn() && LiveTranslateSettings.audioEnabled(app)
    private fun dubOn() = placeOn() && LiveTranslateSettings.dubEnabled(app) && !anyLang()
    /** دوبلهٔ پیشرفته روشن است (دوبلهٔ صوتی هم فعال باشد). */
    private fun advOn() = dubOn() && LiveTranslateSettings.advDub(app)
    private fun dubCap() = if (advOn()) 200 else 40
    private fun aheadWanted() = placeOn() && LiveTranslateSettings.aheadEnabled(app) && (audioOn() || fileOn() || dubOn())

    /** کانال زندهٔ HLS با تأخیر عمدی و FFmpeg جدا پردازش شود؟ */
    private fun edgeWanted() = audioOn() && LiveTranslateSettings.liveEdgeEnabled(app) && !liveEdgeUrl.isNullOrBlank()

    /** بافر اولیه (نگه‌داشتن پلیر تا آماده‌شدن زیرنویس/دوبله) لازم است؟ */
    private fun holdWanted() = aheadWanted() || edge.active

    private fun mediaUri(): Uri? = try {
        player()?.currentMediaItem?.localConfiguration?.uri
    } catch (_: Throwable) {
        null
    }

    /** فاصلهٔ هدف از پخش: L = p95(تشخیص + ترجمه + ساخت صدای دوبله) × ۱٫۵ + حاشیه. با محدودیت شبکه/باتری حداکثر ۱۲ ثانیه. */
    private fun leadSec(): Double {
        val a = engine?.latency?.p95()
        val d = if (dubOn()) dubLatency.p95() else null
        val sum = if (a == null && d == null) null else (a ?: 0.0) + (d ?: 0.0)
        val maxLead = if (advOn()) LookAheadMath.MAX_LEAD_ADVANCED_SEC else LookAheadMath.MAX_LEAD_SEC
        var base = LookAheadMath.leadSeconds(sum, dubOn(), maxLead)
        if (advOn()) base = max(base, LiveTranslateSettings.advMinLeadSec(app).toDouble())
        if (TranslateSettings.localAiFirst(app)) base = max(base, 90.0)
        return if (powerRestricted) min(base, 12.0) else base
    }

    /** p95 تأخیر کل پردازش (تشخیص + ترجمه + ساخت صدای دوبله)؛ null تا وقتی اندازه‌ای نیست. */
    private fun combinedP95(): Double? {
        val a = engine?.latency?.p95()
        val d = if (dubOn()) dubLatency.p95() else null
        return if (a == null && d == null) null else (a ?: 0.0) + (d ?: 0.0)
    }

    /**
     * تنظیم تأخیر عمدی برای ساختن MediaItem کانال زنده (پیش از `prepare`)؛ null یعنی «FFmpeg جدا» لازم نیست
     * و پلیر مثل همیشه نزدیک لبهٔ زنده پخش کند.
     */
    fun liveEdgeLiveConfiguration(): MediaItem.LiveConfiguration? {
        if (!edgeWanted()) return null
        return LiveEdgeSession.liveConfiguration(edge.configuredDelaySec(dubOn(), combinedP95()))
    }

    /** نخستین بار که صدای FFmpeg جدا جاری شد: پلیر تا آماده‌شدن چند ثانیه زیرنویس/دوبله نگه داشته می‌شود. */
    private fun onEdgeRunning() {
        beginHold(seek = false)
    }

    /** «FFmpeg جدا» کار نکرد (بدون FFmpeg، لینک نامناسب، قطع شدن…): به روش هم‌زمان با پخش برمی‌گردیم. */
    private fun onEdgeFailed(why: String) {
        endHold(true)
        edge.goLive()
        val e = engine
        val cfg = e?.configured
        if (e != null && cfg != null && audioOn()) {
            e.clearTrack()
            if (e.start(tap, cfg, false) == null) {
                toast(
                    AppLang.t(
                        "خواندن جدای صدا ممکن نشد ($why)؛ با روش هم‌زمان با پخش ادامه می‌دهیم (زیرنویس چند ثانیه دیرتر می‌رسد).",
                        "Separate audio reading isn't possible ($why); continuing in sync with playback (subtitles arrive a few seconds late)."
                    )
                )
            }
        }
    }

    /** هر ۱۵ ثانیه یک‌بار وضعیت شبکه و باتری را می‌سنجد. */
    private fun refreshPower() {
        val now = System.currentTimeMillis()
        if (now - lastPowerCheck < 15_000L) return
        lastPowerCheck = now
        val scheme = mediaUri()?.scheme?.lowercase()
        val online = scheme == "http" || scheme == "https"
        powerRestricted = !AheadPowerPolicy.allowed(
            app,
            wifiOnly = LiveTranslateSettings.aheadWifiOnly(app) && online,
            pauseOnLowBattery = LiveTranslateSettings.aheadBatteryPause(app)
        )
    }

    private fun clock(sec: Double): String {
        val s = sec.toInt().coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    // ─────────── اتصال به پلیر ───────────

    /** جای `DefaultRenderersFactory(this)` در ساختن ExoPlayer. */
    fun renderersFactory(ctx: Context): DefaultRenderersFactory = LiveRenderersFactory(ctx, tap, swap)

    /** پس از ساخته‌شدن پلیر: حالت‌های روشنِ دفعهٔ قبل دوباره برقرار می‌شوند. */
    fun onPlayerReady() {
        if (!placeOn()) return
        if (advOn()) AdvancedDub.trimCache(app, LiveTranslateSettings.cacheMaxMb(app))
        lastSourceUri = mediaUri()
        lastTickPos = -1.0
        if (audioOn()) startAudio(silent = true)
        beginHold(seek = false)
    }

    /** هر بار که زیرنویسِ پلیر عوض شد (بارگذاری، حذف، فیلم بعدی). */
    fun onSubtitleChanged(lines: List<SubtitleLine>) {
        translator.stop()
        dubber?.reset()
        if (lines.isNotEmpty() && fileOn()) startFile(lines)
    }

    /** فیلم عوض شد: ترک زندهٔ قبلی دیگر به این فیلم تعلق ندارد. */
    fun onSourceChanged() {
        engine?.clearTrack()
        cacheSaved = false
        cachedFull = false
        coveredUntil = 0.0
        lastSavedCovered = 0.0
        partialPlan.reset()
        dubber?.reset()
        adv.stop()
        edge.stop(false, tap)
    }

    /** از ضرباهنگ ۲۰۰ میلی‌ثانیه‌ای پلیر. */
    fun onTick(playerPosSec: Double) {
        if (edge.state != LiveEdgeSession.State.IDLE) edge.tick(dubOn(), combinedP95())
        // در حالت «FFmpeg جدا» محور زمان، ساعت مشترکِ برچسب‌های FFmpeg است نه موقعیت پلیر
        val posSec = if (edge.active) edge.position() else playerPosSec
        val t = posSec - subtitleDelaySec()
        translator.setPlayPosition(t)
        engine?.playheadSec = posSec
        playheadForFeeder = posSec
        if (!placeOn()) return
        refreshPower()
        watchSource()
        val jumped = lastTickPos >= 0.0 && abs(posSec - lastTickPos) > 2.5
        lastTickPos = posSec
        if (jumped) dubber?.onSeek()
        aheadTick(posSec, jumped)
        advTick(posSec)
        holdTick()
        autoBufferTick()
        dubTick(posSec)
    }

    // ─────────── نمایش زیرنویس ───────────

    /** متن نمایشی برای خط [idx] زیرنویس فایل؛ null یعنی فعلاً چیزی نشان داده نشود. */
    fun composeFileCue(idx: Int, original: String): CharSequence? {
        if (!placeOn() || !LiveTranslateSettings.fileEnabled(app) || anyLang()) return styled(original)
        val ready = translator.total == subtitleLines().size
        if (!ready && !strict()) return styled(original)
        val tr = if (ready) translator.translated(idx) else null
        val src = translator.sourceLang.takeIf { it.isNotBlank() && it != TranslateLangs.AUTO }
        val c = SubtitleLangPolicy.pick(
            original, tr, src, LiveTranslateSettings.target(app), false, strict(), LiveTranslateSettings.display(app)
        ) ?: return null
        return styled(build(c))
    }

    /** زیرنویسِ ساخته‌شده از صدای فیلم در لحظهٔ [posSec]، یا نشانهٔ «در حال آماده‌سازی»، یا null. */
    fun liveCaptionAt(playerPosSec: Double): CharSequence? {
        val posSec = if (edge.active) edge.position() else playerPosSec
        val e = engine
        if (e != null && audioOn()) {
            val src = e.sourceLang.takeIf { it.isNotBlank() && it != TranslateLangs.AUTO }
            val target = LiveTranslateSettings.target(app)
            val cue = e.track.cueAt(posSec)
            if (cue != null) {
                val c = SubtitleLangPolicy.pick(
                    cue.original, cue.translated, src, target, anyLang(), strict(), LiveTranslateSettings.display(app)
                )
                if (c != null) return styled(buildLive(c, cue, posSec))
            } else {
                val p = e.partial
                if (p.isNotBlank() && SubtitleLangPolicy.canShowPartial(src, target, anyLang(), strict())) {
                    val s = SpannableString("🎙 $p")
                    s.setSpan(ForegroundColorSpan(0xAAFFFFFF.toInt()), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    s.setSpan(StyleSpan(Typeface.ITALIC), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    return styled(s)
                }
            }
        }
        return holdOverlay()
    }

    fun release() {
        try {
            edge.stop(false, tap)
            tap.listener = null
            feeder?.stop()
            engine?.stop()
            translator.stop()
            dubber?.release()
            adv.release()
        } catch (_: Throwable) {
        }
        scope.cancel()
    }

    // ─────────── ساختن متن ───────────

    /**
     * نشانهٔ کلمه‌های هایلایت‌شدهٔ آخرین زیرنویس زنده؛ ۰ = بدون هایلایت.
     * با عوض‌شدن کلمه فقط رنگ‌ها (span) تغییر می‌کند و متن همان است؛ پس بیننده‌ای که متن را با مقایسهٔ رشته
     * به‌روز می‌کند باید این نشانه را هم بسنجد.
     */
    @Volatile var highlightStamp: Int = 0
        private set

    /** مثل [build]، ولی کلمهٔ در حال گفته‌شده پررنگ (کهربایی)، کلمه‌های گفته‌شده سفید و کلمه‌های بعدی کم‌رنگ می‌شوند. */
    private fun buildLive(c: CaptionText, cue: LiveCue, posSec: Double): CharSequence {
        if (!LiveTranslateSettings.highlightEnabled(app)) {
            highlightStamp = 0
            return build(c)
        }
        val mode = LiveTranslateSettings.highlightMode(app)
        val orig = cue.original.trim()
        val tr = cue.translated?.trim().orEmpty()
        // این بخش متن اصلی است یا ترجمه؟ (null = نامعلوم؛ هایلایت نمی‌شود)
        fun roleOf(t: String): Boolean? {
            val x = t.trim()
            return when {
                x == orig -> true
                tr.isNotEmpty() && x == tr -> false
                else -> null
            }
        }
        val pRole = roleOf(c.primary)
        val second = c.secondary
        val sRole = if (second != null) roleOf(second) else null
        val pHl = pRole != null && WordHighlight.applies(mode, pRole)
        val sHl = sRole != null && WordHighlight.applies(mode, sRole)
        if (!pHl && !sHl) {
            highlightStamp = 0
            return build(c)
        }
        val prog = WordHighlight.progress(posSec, cue.start, cue.end)
        val sb = SpannableStringBuilder(c.primary)
        var pi = -1
        var si = -1
        if (pHl) pi = paintWords(sb, 0, c.primary, prog, 0xFFFFFFFF.toInt(), 0x88FFFFFF.toInt())
        if (second != null) {
            val from = sb.length + 1
            sb.append('\n').append(second)
            sb.setSpan(RelativeSizeSpan(0.78f), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (sHl) {
                si = paintWords(sb, from, second, prog, 0xCCFFFFFF.toInt(), 0x66FFFFFF.toInt())
            } else {
                sb.setSpan(ForegroundColorSpan(0xCCFFFFFF.toInt()), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        highlightStamp = (pi + 2) * 1000 + (si + 2)
        return sb
    }

    /** رنگ هر کلمه را می‌گذارد و نمایهٔ کلمهٔ فعلی را برمی‌گرداند. */
    private fun paintWords(sb: SpannableStringBuilder, offset: Int, text: String, progress: Double, spoken: Int, upcoming: Int): Int {
        val ranges = WordHighlight.wordRanges(text)
        val cur = WordHighlight.currentWord(ranges, progress)
        val now = 0xFFFFD54F.toInt()
        for (i in ranges.indices) {
            val color = if (i < cur) spoken else if (i == cur) now else upcoming
            sb.setSpan(ForegroundColorSpan(color), offset + ranges[i][0], offset + ranges[i][1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return cur
    }

    private fun build(c: CaptionText): CharSequence {
        val second = c.secondary ?: return c.primary
        val sb = SpannableStringBuilder(c.primary)
        val from = sb.length
        sb.append('\n').append(second)
        sb.setSpan(RelativeSizeSpan(0.78f), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(0xCCFFFFFF.toInt()), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    /** ظاهر زیرنویس: فونت (اپلیکیشن یا گوشی)، اندازه و پس‌زمینهٔ اختیاری. */
    private fun styled(t: CharSequence): CharSequence {
        if (t.isEmpty()) return t
        val phone = LiveTranslateSettings.fontMode(app) == LiveTranslateSettings.FONT_PHONE
        val scale = LiveTranslateSettings.captionScale(app)
        val bg = LiveTranslateSettings.captionBackground(app)
        if (!phone && scale == 100 && !bg) return t
        val sb = SpannableStringBuilder(t)
        if (phone) sb.setSpan(SubtitleFontSpan(Typeface.DEFAULT), 0, sb.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        if (scale != 100) sb.setSpan(RelativeSizeSpan(scale / 100f), 0, sb.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        if (bg) sb.setSpan(BackgroundColorSpan(0x99000000.toInt()), 0, sb.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return sb
    }

    // ─────────── ترجمهٔ فایل زیرنویس ───────────

    private fun liveDir(): File = File(app.filesDir, "live_subs").apply { mkdirs() }

    private fun cacheFile(target: String): File = File(liveDir(), "${keyHash()}.$target.tr.srt")

    private fun startFile(lines: List<SubtitleLine>) {
        val target = LiveTranslateSettings.target(app)
        translator.onProgress = { p -> statusView?.text = statusText(p) }
        translator.start(lines, LiveTranslateSettings.fileFrom(app), target, cacheFile(target))
    }

    // ─────────── ترجمهٔ صدای فیلم ───────────

    private fun installedModels(): List<SpeechModels.Model> =
        SpeechModels.all.filter {
            SpeechModels.isInstalled(app, it) && (it.engine != SpeechModels.Engine.WHISPER || WhisperNative.available)
        }

    private fun pickModel(): SpeechModels.Model? {
        val installed = installedModels()
        if (installed.isEmpty()) return null
        SpeechModels.byId(LiveTranslateSettings.modelId(app))?.let { if (it in installed) return it }
        val lang = LiveTranslateSettings.speechLang(app)
        return installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK && lang != "auto" && it.id.contains("-$lang") }
            ?: installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK }
            ?: installed.first()
    }

    /** مدل اضافی (sherpa یا سرویس ابری) که کاربر انتخاب کرده، اگر هنوز قابل استفاده باشد. */
    private fun pickExt(): ExtAsr? = ExtAsrRegistry.byId(app, LiveTranslateSettings.modelId(app))

    /**
     * منبع تشخیص گفتار برای ترجمهٔ زنده، به ترتیب:
     *  ۱) «مدل انتخاب‌شده در موتور تبدیل صدا به متن» (هرچه آنجا تیک خورده یا خودکار)؛
     *  ۲) یک فایل موتور STT که مستقیم از همین فهرست برگزیده شده (مثلاً tinyasr)؛
     *  ۳) مدل اضافی (sherpa / سرویس ابری)؛ ۴) مدل داخلی Vosk / Whisper؛
     *  ۵) در آخر، هر موتوری که در موتور STT قابل استفاده است.
     */
    private fun resolveSource(): LiveSpeechSources.Source? {
        val id = LiveTranslateSettings.modelId(app)
        val lang = LiveTranslateSettings.speechLang(app)
        if (id == LiveSpeechSources.STT_SELECTED) {
            LiveSpeechSources.sttSelected(app, lang)?.let { return LiveSpeechSources.fromEngine(it) }
        } else if (id.startsWith(LiveSpeechSources.PACK_PREFIX)) {
            LiveSpeechSources.livePack(app, id.removePrefix(LiveSpeechSources.PACK_PREFIX))?.let {
                return LiveSpeechSources.Source(pack = it)
            }
        }
        pickExt()?.let { return LiveSpeechSources.Source(ext = it) }
        pickModel()?.let { return LiveSpeechSources.Source(model = it) }
        LiveSpeechSources.sttSelected(app, lang)?.let { return LiveSpeechSources.fromEngine(it) }
        return null
    }

    /** آیا می‌شود صدای این منبع را مستقل از پخش دیکود کرد؟ (فایل محلی/واردشده، لینک مستقیم) */
    private fun canDecodeAhead(uri: Uri): Boolean {
        return when (uri.scheme?.lowercase()) {
            "file", "content" -> true
            "http", "https" -> !MovieFormat.isAdaptive(uri.toString())
            else -> false
        }
    }

    /** نام پایهٔ فایل‌های کش این فیلم با این مدل، زبان گفتار و زبان مقصد. */
    private fun speechStem(cfg: LiveCaptionEngine.Config): String {
        val sig = Integer.toHexString("${cfg.modelId}|${cfg.speechLang}|${cfg.translate}".hashCode())
        val tgt = if (cfg.translate) cfg.target else "any"
        return "${keyHash()}.$tgt.$sig"
    }

    private fun speechCacheFile(cfg: LiveCaptionEngine.Config): File = File(liveDir(), speechStem(cfg) + ".speech.srt")

    private fun addCachedLine(e: LiveCaptionEngine, l: SubtitleLine) {
        val nl = l.text.indexOf('\n')
        val tr = if (nl >= 0) l.text.substring(0, nl) else l.text
        val orig = if (nl >= 0) l.text.substring(nl + 1) else l.text
        e.addCached(l.startSeconds, l.endSeconds, orig, tr)
    }

    private fun tryLoadSpeechCache(e: LiveCaptionEngine, cfg: LiveCaptionEngine.Config): Boolean {
        val f = speechCacheFile(cfg)
        try {
            if (!f.isFile) return false
            val lines = SrtSubtitleParser.parseBytes(f.readBytes())
            if (lines.isEmpty()) return false
            e.clearTrack()
            for (l in lines) addCachedLine(e, l)
            return true
        } catch (_: Exception) {
            return false
        }
    }

    private fun cueLines(cues: List<LiveCue>): List<SubtitleLine> = cues.map { c ->
        val o = c.original.replace('\n', ' ').trim()
        val t = (c.translated ?: c.original).replace('\n', ' ').trim()
        SubtitleLine(t + "\n" + o, c.start, c.end)
    }

    private fun saveSpeechCacheIfDone() {
        if (cacheSaved || !fullPass) return
        val e = engine ?: return
        val f = feeder ?: return
        val cfg = e.configured ?: return
        if (!f.finished || !e.running || e.queuedSeconds() > 0.01 || e.pendingTranslations > 0) return
        if (e.processedUntilSec < f.decodedUntilSec - 0.5) return
        val cues = e.track.snapshot()
        if (cues.isEmpty()) return
        if (cfg.translate && cues.any { it.translated == null }) return
        cacheSaved = true
        val file = speechCacheFile(cfg)
        val stem = speechStem(cfg)
        val dir = liveDir()
        val maxBytes = LiveTranslateSettings.cacheMaxMb(app) * 1024L * 1024L
        scope.launch(Dispatchers.IO) {
            try {
                file.parentFile?.mkdirs()
                file.writeText(SubtitleSegmenter.toSrt(cueLines(cues)), Charsets.UTF_8)
                // نسخهٔ کامل آمد؛ نسخهٔ بخشی دیگر لازم نیست
                SpeechPartialCache.delete(dir, stem)
                CacheJanitor.prune(dir, maxBytes, setOf(file.name))
            } catch (_: Exception) {
            }
        }
    }

    /**
     * ذخیرهٔ تدریجی: هر چند دقیقه نتیجهٔ پیش‌پردازش از ثانیهٔ صفر ذخیره می‌شود. ۱۲ ثانیهٔ آخر کنار گذاشته
     * می‌شود چون ممکن است هنوز در تشخیص‌گر نهایی نشده باشد؛ تا اولین خطِ ترجمه‌نشده هم می‌رود.
     */
    private fun savePartialCacheIfDue() {
        if (!fullPass || cacheSaved || cachedFull) return
        if (!LiveTranslateSettings.partialCache(app)) return
        val e = engine ?: return
        val cfg = e.configured ?: return
        val now = System.currentTimeMillis()
        val until = e.processedUntilSec
        val cues = e.track.snapshot()
        if (!partialPlan.due(until, now, cues.isNotEmpty())) return
        val firstPending = cues.firstOrNull { cfg.translate && it.translated == null }?.start ?: Double.MAX_VALUE
        val covered = min(until - 12.0, firstPending)
        if (covered <= lastSavedCovered + 5.0) return
        val lines = cueLines(cues.filter { it.end <= covered })
        if (lines.isEmpty()) return
        partialPlan.markSaved(until, now)
        lastSavedCovered = covered
        val dir = liveDir()
        val stem = speechStem(cfg)
        val maxBytes = LiveTranslateSettings.cacheMaxMb(app) * 1024L * 1024L
        scope.launch(Dispatchers.IO) {
            try {
                SpeechPartialCache.save(dir, stem, lines, covered)
                CacheJanitor.prune(dir, maxBytes, setOf("$stem.part.srt", "$stem.part.meta"))
            } catch (_: Exception) {
            }
        }
    }

    private fun clearSpeechCache() {
        val dir = liveDir()
        val prefix = keyHash() + "."
        dir.listFiles()?.filter {
            it.name.startsWith(prefix) &&
                (it.name.endsWith(".speech.srt") || it.name.endsWith(".part.srt") || it.name.endsWith(".part.meta"))
        }?.forEach { it.delete() }
        cacheSaved = false
        cachedFull = false
        coveredUntil = 0.0
        lastSavedCovered = 0.0
        partialPlan.reset()
    }

    private fun startAudio(silent: Boolean): Boolean {
        val src = resolveSource()
        if (src == null) {
            if (!silent) toast(AppLang.t("برای تشخیص صدا باید یک مدل گفتار نصب باشد (از «موتور تبدیل صدا به متن» هم می‌توانید دانلود کنید).", "A speech model must be installed for speech recognition (you can also download one in the “Speech-to-text engine”)."))
            return false
        }
        val e = engine ?: LiveCaptionEngine(app, scope) { player()?.currentPosition ?: 0L }.also {
            engine = it
            it.onStatus = { statusView?.text = statusText(translator.progress()) }
        }
        val cfg = LiveCaptionEngine.Config(
            src.model, LiveTranslateSettings.speechLang(app), LiveTranslateSettings.target(app),
            translate = !anyLang(), ext = src.ext, pack = src.pack
        )
        feeder?.stop()
        // نتیجهٔ پیش‌پردازش‌شدهٔ کامل از دفعهٔ قبل
        if (tryLoadSpeechCache(e, cfg)) {
            cachedFull = true
            aheadActive = false
            return true
        }
        cachedFull = false
        coveredUntil = 0.0
        lastSavedCovered = 0.0
        partialPlan.reset()
        val uri = mediaUri()
        val edgeMode = edgeWanted() && uri != null
        val ahead = !edgeMode && LiveTranslateSettings.aheadEnabled(app) && uri != null && canDecodeAhead(uri)
        val err = e.start(if (ahead || edgeMode) null else tap, cfg, ahead || edgeMode)
        if (err != null) {
            if (!silent) toast(err)
            return false
        }
        if (edgeMode) {
            // کانال زندهٔ HLS: پلیر عقب‌تر از لبهٔ زنده پخش می‌شود و یک FFmpeg جدا صدا را از لبهٔ زنده می‌خواند
            aheadActive = false
            e.resetProgress(0.0)
            edge.arm(liveEdgeUrl ?: "", requestHeaders, tap)
            return true
        }
        if (ahead) {
            val pos = (player()?.currentPosition ?: 0L) / 1000.0
            val f = feeder ?: LookAheadAudioFeeder(app, e, { playheadForFeeder }, { leadSec() }).also { feeder = it }
            var from = pos
            // ذخیرهٔ بخشی دفعهٔ قبل: خط‌ها آماده‌اند و پردازش از همان‌جا ادامه می‌یابد
            val part = if (LiveTranslateSettings.partialCache(app)) SpeechPartialCache.load(liveDir(), speechStem(cfg)) else null
            if (part != null) {
                e.clearTrack()
                for (l in part.lines) addCachedLine(e, l)
                coveredUntil = part.coveredUntil
                lastSavedCovered = part.coveredUntil
                if (pos <= coveredUntil) from = coveredUntil
            }
            sessionStart = from
            fullPass = (coveredUntil <= 0.0 && pos <= 2.0) || (coveredUntil > 0.0 && pos <= coveredUntil)
            cacheSaved = false
            feederUri = uri
            lastSourceUri = uri
            playheadForFeeder = pos
            lastRestartWall = System.currentTimeMillis()
            val lang = player()?.audioFormat?.language
            lastPreferredLang = lang
            e.resetProgress(from)
            f.start(uri, requestHeaders, from, lang)
            aheadActive = true
        } else {
            aheadActive = false
        }
        return true
    }

    private fun stopAudio() {
        edge.stop(!edgeWanted(), tap)
        tap.listener = null
        feeder?.stop()
        engine?.stop()
        aheadActive = false
    }

    // ─────────── پردازش جلوتر از پخش ───────────

    /** منبع پخش عوض شد (فیلم بعدی، پایان دانلود، تبدیل به پخش زنده): چندرانه از نو می‌سازیم. */
    private fun watchSource() {
        val uri = mediaUri() ?: return
        val prev = lastSourceUri
        lastSourceUri = uri
        if (prev == null || prev == uri) return
        if (audioOn()) {
            stopAudio()
            startAudio(silent = true)
            if (aheadActive) beginHold(seek = true)
        } else if (engine != null) {
            // پیش‌تنظیم کانال تازه تشخیص صدا را خاموش کرده است
            stopAudio()
            if (!holdWanted()) endHold(true)
        }
    }

    private fun aheadTick(pos: Double, jumped: Boolean) {
        if (!aheadActive || cachedFull) return
        val e = engine ?: return
        val f = feeder ?: return
        val now = System.currentTimeMillis()

        // دیکود جلوتر از پخش نشد: به روش هم‌زمان با پخش برمی‌گردیم
        val err = f.error
        if (err != null && !f.active && !f.finished) {
            aheadActive = false
            val cfg = e.configured
            if (cfg != null && e.start(tap, cfg, false) == null) {
                toast(AppLang.t("پیش‌پردازش این منبع ممکن نشد — با روش هم‌زمان با پخش ادامه می‌دهیم.", "Look-ahead isn't possible for this source — continuing in sync with playback."))
            }
            return
        }

        // پرش به عقب، یا پخش از جلوی بخشِ پردازش‌شده رد شده → از جای تازه می‌سازیم.
        // پرش به عقب درون بخشی که از کش آمده، نیازی به پردازش مجدد ندارد.
        val frontier = max(e.processedUntilSec, sessionStart)
        val back = pos < sessionStart - 0.75 && pos >= coveredUntil
        val far = pos > frontier + 6.0
        if ((back || far) && now - lastRestartWall > 3000L) {
            fullPass = false
            restartAhead(pos, hold = jumped)
            return
        }

        // کاربر مسیر صدا (زبان) را عوض کرده؟
        val cur = player()?.audioFormat?.language
        if (cur != null && cur != lastPreferredLang) {
            lastPreferredLang = cur
            val chosen = f.chosenLanguage
            if (chosen != null && !LookAheadAudioFeeder.sameLang(cur, chosen)) {
                fullPass = false
                restartAhead(pos, hold = true)
                return
            }
        }
        saveSpeechCacheIfDone()
        savePartialCacheIfDue()
    }

    /** دوبلهٔ پیشرفته: جداسازی صدای فیلم جلوتر از پخش (فقط با مدل نصب‌شده و منبع قابل دیکود). */
    private fun advTick(pos: Double) {
        if (!advOn() || !LiveTranslateSettings.advSeparation(app)) {
            adv.stop()
            return
        }
        val uri = mediaUri()
        adv.tick(
            uri, requestHeaders, pos, player()?.audioFormat?.language,
            keyHash(), uri != null && canDecodeAhead(uri), leadSec()
        )
    }

    private fun restartAhead(pos: Double, hold: Boolean) {
        val e = engine ?: return
        val f = feeder ?: return
        val uri = mediaUri() ?: return
        lastRestartWall = System.currentTimeMillis()
        f.stop()
        e.aheadReset()
        e.resetProgress(pos)
        feederUri = uri
        sessionStart = pos
        f.start(uri, requestHeaders, pos, lastPreferredLang ?: player()?.audioFormat?.language)
        if (hold) beginHold(seek = true)
    }

    // ─────────── بافر اولیه پیش از پخش ───────────

    private fun beginHold(seek: Boolean) {
        if (!holdWanted()) return
        val p = player() ?: return
        val edgeMode = edge.active
        val full = if (edgeMode) edgePreroll() else LookAheadMath.prerollSeconds(dubOn(), LiveTranslateSettings.prerollMode(app))
        holdTarget = if (seek && !edgeMode) max(10.0, full / 3.0) else full
        // در حالت FFmpeg جدا، «موقعیت» همان ساعت مشترک است نه موقعیت پلیر
        holdStartPos = if (edgeMode) edge.position() else p.currentPosition / 1000.0
        holdSinceWall = System.currentTimeMillis()
        if (!holding) {
            holdResume = if (seek) p.playWhenReady else true
            holding = true
            toast(
                AppLang.t(
                    "در حال آماده‌سازی زیرنویس/دوبلهٔ چند ثانیهٔ جلوتر؛ پخش خودکار شروع می‌شود. برای شروع فوری، دکمهٔ پخش را بزنید.",
                    "Preparing subtitles/dubbing a little ahead; playback starts automatically. Press play to start right away."
                )
            )
        }
        p.playWhenReady = false
    }

    /** چند ثانیه زیرنویس/دوبله پیش از شروعِ پخش آماده شود: زیرنویس ۱۰ تا ۱۵ ثانیه، دوبله حدود ۳۰ ثانیه (حداکثر نصفِ تأخیرِ پلیر). */
    private fun edgePreroll(): Double {
        val delay = edge.currentDelaySec() ?: 30.0
        val want = if (dubOn()) 30.0 else 12.0
        return min(want, max(6.0, delay * 0.5))
    }

    private fun endHold(resume: Boolean) {
        if (!holding) return
        holding = false
        val p = player() ?: return
        if (resume && act.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) p.playWhenReady = holdResume
    }

    private var lastAutoBuffer = 0L

    /** پخش زنده با مدل محلی: اگر ترجمه از بافر عقب بیفتد، پخش کوتاه مکث می‌کند تا بافر بزرگ‌تر شود. */
    private fun autoBufferTick() {
        if (!edge.active || holding || System.currentTimeMillis() - lastAutoBuffer < 60_000 || !TranslateSettings.localAiFirst(app)) return
        val latency = engine?.latency?.p95() ?: return
        val delay = edge.currentDelaySec() ?: return
        val p = player() ?: return
        if (!p.playWhenReady || !p.isPlaying) return
        // از پنجرهٔ زندهٔ کانال بیرون نزنیم
        val cap = edge.windowText()?.toIntOrNull()?.let { it - 8.0 } ?: 45.0
        val extra = min(min(latency * 1.5 + 8.0, cap) - delay, 45.0)
        if (extra < 3.0) return
        lastAutoBuffer = System.currentTimeMillis()
        p.playWhenReady = false
        toast(AppLang.t("برای همگام‌شدن ترجمه، ${extra.toInt()} ثانیه بافر می‌گیرم", "Buffering ${extra.toInt()}s to sync the translation"))
        act.window.decorView.postDelayed({
            if (player() === p && act.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) p.playWhenReady = true
        }, (extra * 1000).toLong())
    }

    private fun holdTick() {
        if (!holding) return
        val p = player()
        if (p == null) {
            holding = false
            return
        }
        if (!holdWanted()) {
            endHold(true)
            return
        }
        // کاربر خودش دکمهٔ پخش را زده → بدون انتظار شروع می‌شود
        if (p.playWhenReady) {
            holding = false
            return
        }
        val waited = (System.currentTimeMillis() - holdSinceWall) / 1000.0
        val veryLong = LiveTranslateSettings.prerollMode(app) == LookAheadMath.PREROLL_VERY_LONG
        val maxWait = if (edge.active) 40.0 else if (veryLong) (if (dubOn()) 300.0 else 90.0) else if (dubOn()) 90.0 else 45.0
        val e = engine
        val engineFailed = e != null && audioOn() && !cachedFull && e.lastError != null && !e.running
        if (engineFailed) feeder?.stop()      // موتور مرده است؛ دیکود بی‌فایدهٔ فایل ادامه نیابد
        if (readiness(holdStartPos, holdTarget) >= 1.0 || waited >= maxWait || engineFailed) endHold(true)
    }

    private fun holdOverlay(): CharSequence? {
        if (!holding) return null
        val pct = (readiness(holdStartPos, holdTarget) * 100).toInt()
        return AppLang.t("⏳ آماده‌سازی زیرنویس/دوبله… $pct٪", "⏳ Preparing subtitles/dubbing… $pct%")
    }

    /** چقدر از [target] ثانیهٔ پس از [startPos] آماده است (۰ تا ۱). */
    private fun readiness(startPos: Double, target: Double): Double {
        var r = 1.0
        val e = engine
        if (e != null && audioOn() && !cachedFull && (aheadActive || edge.active)) {
            val f = feeder
            val done = f != null && f.finished && e.queuedSeconds() <= 0.01
            if (!done) {
                var a = LookAheadMath.readiness(e.processedUntilSec, startPos, target)
                if (e.pendingTranslations > 3) a = min(a, 0.95)
                r = min(r, a)
            }
        }
        if (fileOn()) r = min(r, fileReadiness(startPos, target))
        if (dubOn()) r = min(r, dubReadiness(startPos, target))
        if (advOn() && adv.wanted()) r = min(r, adv.readiness(startPos, target))
        return r
    }

    private fun fileReadiness(startPos: Double, target: Double): Double {
        val ls = subtitleLines()
        if (ls.isEmpty()) return 1.0
        if (translator.progress().failed >= 3) return 1.0
        if (translator.total != ls.size) return 0.0
        val delay = subtitleDelaySec()
        var i = SubtitleLookup.firstIndexFrom(ls, startPos - delay)
        var n = 0
        var k = 0
        while (i < ls.size && ls[i].startSeconds + delay <= startPos + target) {
            n++
            if (translator.translated(i) != null) k++
            i++
        }
        return if (n == 0) 1.0 else k.toDouble() / n
    }

    private fun dubReadiness(startPos: Double, target: Double): Double {
        val items = dubItems(startPos).filter { it.start <= startPos + target }
        if (items.isEmpty()) return 1.0
        val d = dubber ?: return 0.0
        val k = items.count { d.isReady(it.key) || d.isFailed(it.key) }
        return k.toDouble() / items.size
    }

    // ─────────── دوبله ───────────

    /** جمله‌های مترجم‌شدهٔ نزدیک به جلوی موقعیت [pos] (برای پیش‌ساخت و پخش دوبله). */
    private fun dubItems(pos: Double): List<AheadDubber.Item> {
        val horizon = pos + max(leadSec(), 30.0)
        val out = ArrayList<AheadDubber.Item>()
        val ls = subtitleLines()
        val delay = subtitleDelaySec()
        if (LiveTranslateSettings.fileEnabled(app) && ls.isNotEmpty()) {
            if (translator.total == ls.size) {
                var i = SubtitleLookup.firstIndexFrom(ls, pos - delay - 1.0)
                while (i < ls.size && ls[i].startSeconds + delay <= horizon && out.size < dubCap()) {
                    val tr = translator.translated(i)
                    if (tr != null && tr.trim() != ls[i].text.trim()) {
                        out.add(AheadDubber.Item("f$i", ls[i].startSeconds + delay, ls[i].endSeconds + delay, tr))
                    }
                    i++
                }
            }
            return out
        }
        val e = engine ?: return out
        for (c in e.track.snapshot()) {
            if (c.start < pos - 1.0) continue
            if (c.start > horizon) break
            val tr = c.translated ?: continue
            if (tr.trim() == c.original.trim()) continue
            out.add(AheadDubber.Item("c${c.id}", c.start, c.end, tr))
            if (out.size >= dubCap()) break
        }
        return out
    }

    /** ترجمه‌های آمادهٔ فیلم (جمله‌های ترجمه‌شده) و زبان مقصد، برای ساخت فایل دوبله؛ null اگر چیزی نیست. */
    fun dubSource(): Pair<List<com.example.persianfontkeyboard.mediatext.TLine>, String>? {
        if (LiveTranslateSettings.anyLanguage(app)) return null
        val lists = ArrayList<List<com.example.persianfontkeyboard.mediatext.TLine>>()
        engine?.takeIf { it.track.size > 0 }?.let { lists.add(it.exportPairs()) }
        if (translator.total > 0 && translator.progress().done > 0) lists.add(translator.exportPairs())
        val ok = lists.map { l -> l.filter { !it.translated.isNullOrBlank() && it.translated.trim() != it.original.trim() } }
            .maxByOrNull { it.size } ?: return null
        return if (ok.isEmpty()) null else ok to LiveTranslateSettings.target(app)
    }

    private fun dubTick(posSec: Double) {
        if (!dubOn()) return
        val p = player() ?: return
        val d = dubber ?: AheadDubber(
            app,
            { v -> player()?.volume = v * com.example.persianfontkeyboard.mediatext.AudioMix.originalFactor },
            // با دوبلهٔ پیشرفته و ماسک آماده، صدای پلیر همان صدای محیط است و نباید قطع یا کم شود
            { if (adv.active()) LiveTranslateSettings.advAmbienceLevel(app) else LiveTranslateSettings.originalLevel(app) },
            { LiveTranslateSettings.dubFit(app) },
            // سرعت خواندن دوبله = سرعت پخش فیلم × ضریب انتخابی کاربر
            { (player()?.playbackParameters?.speed ?: 1f) * LiveTranslateSettings.dubSpeed(app) },
            { sec -> dubLatency.record(sec) },
            { if (advOn()) 1000 else 300 }
        ).also { dubber = it }
        d.update(posSec, p.isPlaying, dubItems(posSec), LiveTranslateSettings.target(app))
    }

    // ─────────── پنجرهٔ «ترجمهٔ زنده» ───────────

    private fun statusText(p: LiveSubtitleTranslator.Progress): String {
        val parts = ArrayList<String>()
        if (fileOn() && p.total > 0) parts.add(LiveSubtitleTranslator.describe(p))
        engine?.takeIf { audioOn() }?.let { e ->
            if (cachedFull) {
                parts.add(AppLang.t("از پیش‌پردازشِ ذخیره‌شدهٔ همین فیلم استفاده می‌شود.", "Using the saved pre-processing of this movie."))
            } else {
                if (e.statusText.isNotBlank()) parts.add(e.statusText)
                if (aheadActive) {
                    parts.add(
                        AppLang.t(
                            "پیش‌پردازش: تا ${clock(e.processedUntilSec)} آماده است (فاصلهٔ هدف ${leadSec().toInt()} ثانیه).",
                            "Look-ahead: ready up to ${clock(e.processedUntilSec)} (target lead ${leadSec().toInt()} s)."
                        )
                    )
                    if (coveredUntil > 0.0) {
                        parts.add(AppLang.t("از ذخیرهٔ قبلی تا ${clock(coveredUntil)} آماده بود.", "Resumed from a previous save up to ${clock(coveredUntil)}."))
                    }
                    if (powerRestricted) {
                        parts.add(AppLang.t("به‌دلیل شبکه/باتری، فاصلهٔ پیش‌پردازش کم شده است.", "Look-ahead distance is reduced because of network/battery."))
                    }
                } else if (LiveTranslateSettings.aheadEnabled(app) && !edgeWanted()) {
                    parts.add(AppLang.t("پیش‌پردازش برای این منبع ممکن نیست؛ هم‌زمان با پخش.", "Look-ahead isn't possible for this source; running in sync with playback."))
                }
                edge.statusText().takeIf { it.isNotBlank() }?.let { parts.add(it) }
            }
        }
        dubber?.takeIf { dubOn() }?.let {
            parts.add(AppLang.t("دوبله: ${it.readyCount} جمله آمادهٔ پخش.", "Dubbing: ${it.readyCount} lines ready."))
        }
        adv.status().takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (holding) parts.add(AppLang.t("⏳ پخش بعد از آماده‌سازی بافر شروع می‌شود.", "⏳ Playback starts once the buffer is ready."))
        return parts.joinToString("\n").ifBlank { AppLang.t("هیچ ترجمهٔ زنده‌ای روشن نیست.", "No live translation is on.") }
    }

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 12.5f, bold: Boolean = false, top: Int = 12): TextView =
        TextView(act).apply {
            this.text = text
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(top) }
        }

    private fun spinner(items: List<String>, selected: Int): Spinner =
        Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_item, items)
                .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(selected.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {}
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

    private fun switch(text: String, on: Boolean): SwitchCompat =
        SwitchCompat(act).apply {
            this.text = text
            isChecked = on
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }

    private fun button(text: String, onClick: () -> Unit): Button =
        Button(act).apply {
            this.text = text
            textSize = 12.5f
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        }

    /** محور زمانی برچسب خط‌های زنده برای [playerPosSec] (در حالت «FFmpeg جدا»: ساعت مشترک FFmpeg). */
    fun liveTimelineSec(playerPosSec: Double): Double = if (edge.active) edge.position() else playerPosSec

    /** خط‌های ساخته‌شده از صدای کانال تا الان (برای ذخیرهٔ زیرنویس هنگام ضبط)؛ خالی اگر تشخیص صدا روشن نیست. */
    fun liveCuesSnapshot(): List<LiveCue> = if (audioOn()) engine?.track?.snapshot().orEmpty() else emptyList()

    /** بعد از عوض شدن تنظیمات از بیرون (مثل پیش‌تنظیم کانال) بی‌صدا اعمال می‌شود. */
    fun applySettingsNow() {
        if (!placeOn()) {
            translator.stop()
            stopAudio()
            dubber?.stop()
            endHold(false)
            return
        }
        dubber?.invalidate()
        adv.stop()
        translator.stop()
        if (audioOn()) {
            stopAudio()
            if (startAudio(silent = true) && aheadActive) beginHold(seek = true)
        } else {
            stopAudio()
        }
        if (!dubOn()) dubber?.stop()
        if (!holdWanted()) endHold(true)
    }

    fun showDialog() {
        if (act.isFinishing) return
        val placeOn = placeOn()
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        if (!placeOn) {
            box.addView(label(
                AppLang.t(
                    "ترجمهٔ این بخش در صفحهٔ «موتور ترجمه» خاموش است. آن‌جا «پخش زنده فیلم» را روشن کنید.",
                    "Translation for this part is off in the “Translation engine” page. Turn on “Live movie player” there."
                ), 12.5f, top = 0
            ))
        }

        box.addView(label(
            AppLang.t(
                "ترجمه با «موتور ترجمه» برنامه انجام می‌شود (ترتیب موتورها، حالت آفلاین/آنلاین/هوش مصنوعی، واژه‌نامه و اصلاح‌های شما همان‌جا تنظیم می‌شود). صدای دوبله با «موتور گفتار» برنامه ساخته می‌شود (صدا، سرعت و لحن از همان‌جا تنظیم می‌شود؛ ضریب سرعت دوبله را همین‌جا هم می‌توان تنظیم کرد).",
                "Translation uses the app's “Translation engine” (engine order, offline/online/AI mode, glossary and your corrections are set there). Dubbing voice comes from the app's “Speech engine” (voice, rate and pitch are set there; a dubbing speed multiplier can be set here too)."
            ), 11.5f, top = 0
        ))

        val swFile = switch(AppLang.t("ترجمهٔ زیرنویسِ بارگذاری‌شده (خط‌به‌خط، هم‌زمان با پخش)", "Translate the loaded subtitle (line by line, while playing)"), LiveTranslateSettings.fileEnabled(app))
        val swAudio = switch(AppLang.t("شنیدن صدای فیلم و ترجمهٔ لحظه‌ای (بدون فایل زیرنویس)", "Listen to the movie's audio and translate instantly (no subtitle file)"), LiveTranslateSettings.audioEnabled(app))
        val swDub = switch(AppLang.t("دوبلهٔ صوتی: خواندن ترجمه با موتور گفتار (صدای دوبله پیش‌فرض پخش می‌شود)", "Voice dubbing: read the translation with the speech engine (the dub voice plays by default)"), LiveTranslateSettings.dubEnabled(app))
        box.addView(swFile)
        box.addView(swAudio)
        box.addView(swDub)
        // ── دوبلهٔ پیشرفته ──
        val swAdv = switch(
            AppLang.t(
                "🎬 دوبلهٔ پیشرفته: بافر خیلی بلند و (با مدل جداسازی) حذف گفتار بازیگر با نگه‌داشتن صدای ماشین، پرنده و موسیقی",
                "🎬 Advanced dubbing: very long buffer and (with a separation model) removing the actor's speech while keeping cars, birds and music"
            ),
            LiveTranslateSettings.advDub(app)
        )
        box.addView(swAdv)
        box.addView(button(AppLang.t("⚙ تنظیمات دوبلهٔ پیشرفته…", "⚙ Advanced dubbing settings…")) { showAdvDialog() })

        // ── زبان زیرنویس ──
        val targets = TranslateLangs.targetCodes()
        box.addView(label(AppLang.t("زبان زیرنویس", "Subtitle language"), bold = true))
        val langItems = listOf(AppLang.t("🌍 هر زبانی (همان زبانی که هست؛ بدون ترجمه)", "🌍 Any language (as it is; no translation)")) +
            targets.map { TranslateLangs.nameOf(it) }
        val curLang = if (LiveTranslateSettings.anyLanguage(app)) 0 else targets.indexOf(LiveTranslateSettings.target(app)).let { if (it < 0) 1 else it + 1 }
        val spLang = spinner(langItems, curLang)
        box.addView(spLang)
        val swStrict = switch(
            AppLang.t("فقط به همان زبان نشان بده (زیرنویس به زبان دیگر دیده نشود)", "Show only that language (never a subtitle in another language)"),
            LiveTranslateSettings.strictLanguage(app)
        )
        box.addView(swStrict)

        // ── فونت و ظاهر زیرنویس ──
        box.addView(label(AppLang.t("فونت زیرنویس", "Subtitle font"), bold = true))
        val spFont = spinner(
            listOf(
                AppLang.t("فونت پیش‌فرض اپلیکیشن", "App's default font"),
                AppLang.t("فونت پیش‌فرض گوشی", "Phone's default font")
            ),
            LiveTranslateSettings.fontMode(app)
        )
        box.addView(spFont)
        val scales = listOf(80, 100, 125, 150)
        box.addView(label(AppLang.t("اندازهٔ زیرنویس", "Subtitle size"), bold = true, top = 8))
        val spScale = spinner(
            listOf(
                AppLang.t("کوچک", "Small"), AppLang.t("معمولی", "Normal"),
                AppLang.t("بزرگ", "Large"), AppLang.t("خیلی بزرگ", "Extra large")
            ),
            scales.indexOfFirst { it >= LiveTranslateSettings.captionScale(app) }.let { if (it < 0) scales.size - 1 else it }
        )
        box.addView(spScale)
        val swBg = switch(AppLang.t("پس‌زمینهٔ تیره پشت زیرنویس", "Dark background behind subtitles"), LiveTranslateSettings.captionBackground(app))
        box.addView(swBg)

        // ── صدای اصلی هنگام دوبله ──
        box.addView(label(AppLang.t("صدای اصلی فیلم هنگام دوبله", "Original movie sound during dubbing"), bold = true))
        val spOrig = spinner(
            listOf(
                AppLang.t("پخش نشود (فقط در جمله‌های دوبله‌شده بی‌صدا؛ موسیقی و افکت می‌ماند)", "Don't play (silent only during dubbed lines; music and effects stay)"),
                AppLang.t("پخش شود؛ کم‌صدا هنگام دوبله", "Play, lowered during dubbing"),
                AppLang.t("پخش شود بدون کم‌کردن", "Play without lowering")
            ),
            LiveTranslateSettings.originalAudio(app)
        )
        box.addView(spOrig)
        val swFit = switch(
            AppLang.t("دوبلهٔ بلند را کمی تندتر بخوان تا در بازهٔ گفتار اصلی بیاید (تا ۱٫۲۵×)", "Speak long dub lines slightly faster to fit the original slot (up to 1.25×)"),
            LiveTranslateSettings.dubFit(app)
        )
        box.addView(swFit)
        val dubSpeeds = listOf(0.8f, 1.0f, 1.2f, 1.4f)
        box.addView(label(AppLang.t("سرعت خواندن دوبله", "Dubbing speed"), bold = true, top = 8))
        val spDubSpeed = spinner(
            listOf(
                AppLang.t("آهسته (۰٫۸×)", "Slow (0.8×)"), AppLang.t("معمولی (۱×)", "Normal (1×)"),
                AppLang.t("تند (۱٫۲×)", "Fast (1.2×)"), AppLang.t("خیلی تند (۱٫۴×)", "Very fast (1.4×)")
            ),
            dubSpeeds.indexOfFirst { it >= LiveTranslateSettings.dubSpeed(app) - 0.01f }.let { if (it < 0) dubSpeeds.size - 1 else it }
        )
        box.addView(spDubSpeed)

        // ── پردازش جلوتر از پخش ──
        box.addView(label(AppLang.t("پردازش جلوتر از پخش", "Look-ahead processing"), bold = true))
        val swAhead = switch(
            AppLang.t("صدا را پیش از پخش پردازش کن (بافر پویا؛ برای فایل محلی، واردشده، دانلودشده و لینک مستقیم)", "Process the audio ahead of playback (dynamic buffer; for local, imported, downloaded files and direct links)"),
            LiveTranslateSettings.aheadEnabled(app)
        )
        box.addView(swAhead)
        box.addView(label(AppLang.t("بافر اولیه پیش از شروع پخش", "Initial buffer before playback starts"), bold = true, top = 8))
        val spPreroll = spinner(
            listOf(
                AppLang.t("خودکار (زیرنویس ۳۰ ثانیه، دوبله ۹۰ ثانیه)", "Auto (subtitles 30 s, dubbing 90 s)"),
                AppLang.t("کم (شروع سریع‌تر)", "Short (faster start)"),
                AppLang.t("زیاد (پخش رانده‌تر)", "Long (smoother playback)"),
                AppLang.t("خیلی بلند (دوبله ۶۰۰ ثانیه؛ شروع دیرتر، پخش بسیار روان)", "Very long (dubbing 600 s; later start, very smooth playback)")
            ),
            LiveTranslateSettings.prerollMode(app)
        )
        box.addView(spPreroll)
        val swPartial = switch(AppLang.t("ذخیرهٔ تدریجی پیش‌پردازش (دفعهٔ بعد از همان‌جا ادامه می‌یابد)", "Save look-ahead progress (resume next time)"), LiveTranslateSettings.partialCache(app))
        box.addView(swPartial)
        val swWifi = switch(AppLang.t("پیش‌پردازش دور فقط روی Wi‑Fi (برای لینک‌های اینترنتی)", "Far look-ahead on Wi‑Fi only (for online links)"), LiveTranslateSettings.aheadWifiOnly(app))
        box.addView(swWifi)
        val swBattery = switch(AppLang.t("با باتری کم (۱۵٪ و کم‌تر) فاصلهٔ پیش‌پردازش را کم کن", "Shorten look-ahead on low battery (15% or less)"), LiveTranslateSettings.aheadBatteryPause(app))
        box.addView(swBattery)
        // ── کانال زنده: تأخیر عمدی و هم‌ترازی (فقط وقتی کانال HLS زنده است) ──
        var swEdge: SwitchCompat? = null
        var spEdgeDelay: Spinner? = null
        var spEdgeSync: Spinner? = null
        var swAutoSync: SwitchCompat? = null
        if (!liveEdgeUrl.isNullOrBlank()) {
            box.addView(label(AppLang.t("📡 کانال زنده: تأخیر عمدی + FFmpeg جدا", "📡 Live channel: deliberate delay + separate FFmpeg"), bold = true))
            swEdge = switch(AppLang.t("پلیر را عقب‌تر ببر و صدا را با FFmpeg جدا بخوان", "Delay the player and read the audio with a separate FFmpeg"), LiveTranslateSettings.liveEdgeEnabled(app))
            box.addView(swEdge)
            box.addView(label(AppLang.t("تأخیر پلیر از پخش زنده", "Player delay behind live"), bold = true, top = 8))
            spEdgeDelay = spinner(LiveEdgeUi.delayLabels(), LiveEdgeUi.delayIndex(LiveTranslateSettings.liveEdgeDelaySec(app)))
            box.addView(spEdgeDelay)
            swAutoSync = switch(
                AppLang.t("هم‌ترازی خودکار زیرنویس/دوبله با صدای شبکه (پیش‌فرض)", "Automatic subtitle/dubbing sync with the channel's audio (default)"),
                LiveTranslateSettings.liveEdgeAutoSync(app)
            )
            box.addView(swAutoSync)
            box.addView(label(AppLang.t("جابه‌جایی دستی زیرنویس/دوبله (علاوه بر حالت خودکار؛ برای تنظیم دقیق‌تر)", "Manual subtitle/dubbing shift (on top of auto mode, for fine tuning)"), bold = true, top = 8))
            spEdgeSync = spinner(LiveEdgeUi.syncLabels(), LiveEdgeUi.syncIndex(LiveTranslateSettings.liveEdgeSyncMs(app)))
            box.addView(spEdgeSync)
        }
        val swHall = switch(AppLang.t("حذف متن‌های ساختگی Whisper در سکوت یا موسیقی", "Drop Whisper's made-up text during silence or music"), LiveTranslateSettings.hallucinationFilter(app))
        box.addView(swHall)
        val cacheSizes = listOf(100, 300, 1000, 3000)
        box.addView(label(AppLang.t("سقف حجم ذخیرهٔ پیش‌پردازش", "Pre-processing storage limit"), bold = true, top = 8))
        val spCache = spinner(
            cacheSizes.map { if (it >= 1000) "${it / 1000} GB" else "$it MB" },
            cacheSizes.indexOfFirst { it >= LiveTranslateSettings.cacheMaxMb(app) }.let { if (it < 0) cacheSizes.size - 1 else it }
        )
        box.addView(spCache)

        val sources = TranslateLangs.sourceCodes()
        box.addView(label(AppLang.t("زبان زیرنویسِ فایل", "Subtitle file language"), bold = true))
        val spFrom = spinner(sources.map { TranslateLangs.nameOf(it) }, sources.indexOf(LiveTranslateSettings.fileFrom(app)).coerceAtLeast(0))
        box.addView(spFrom)

        val speechLangs = listOf("auto", "fa", "en", "ar", "tr", "ru", "de", "fr", "es", "it", "pt", "zh", "ja", "ko", "hi", "ur", "nl", "pl", "uk", "el")
        box.addView(label(AppLang.t("زبان گفتار فیلم (برای مدل‌های Whisper و مدل‌های چندزبانه)", "Movie speech language (for Whisper and multilingual models)"), bold = true))
        val spSpeech = spinner(speechLangs.map { TranslateLangs.nameOf(it) }, speechLangs.indexOf(LiveTranslateSettings.speechLang(app)).coerceAtLeast(0))
        box.addView(spSpeech)

        // ── مدل تشخیص گفتار: «همان مدل موتور تبدیل صدا به متن» یا یک مدل مستقل از فهرست ──
        // فهرست: گزینهٔ پیوند به موتور STT + مدل‌های داخلی (Vosk/Whisper) + فایل‌های افزوده‌شده در موتور STT
        // (tinyasr و …) + مدل‌های اضافی (sherpa، سرویس ابری) که در موتور STT نصب می‌شوند.
        val models = installedModels()
        val packs = LiveSpeechSources.livePacks(app)
        val exts = ExtAsrRegistry.installed(app)
        val speechCode = LiveTranslateSettings.speechLang(app)
        val sttEngineNow = LiveSpeechSources.sttSelected(app, speechCode)
        val hasAnyModel = models.isNotEmpty() || packs.isNotEmpty() || exts.isNotEmpty() || sttEngineNow != null
        val modelIds = listOf(LiveSpeechSources.STT_SELECTED) +
            models.map { it.id } + packs.map { LiveSpeechSources.PACK_PREFIX + it.id } + exts.map { it.id }
        val modelTitles = listOf(LiveSpeechSources.sttSelectedTitle(app, speechCode)) +
            models.map { it.title } + packs.map { LiveSpeechSources.packTitle(it) } + exts.map { it.title }
        box.addView(label(AppLang.t("مدل تشخیص گفتار", "Speech recognition model"), bold = true))
        val spModel: Spinner? = if (hasAnyModel) {
            val curId = LiveTranslateSettings.modelId(app).takeIf { it in modelIds }
                ?: pickModel()?.id
                ?: LiveSpeechSources.STT_SELECTED
            spinner(modelTitles, modelIds.indexOf(curId).coerceAtLeast(0)).also { box.addView(it) }
        } else {
            box.addView(label(
                AppLang.t(
                    "هیچ مدل گفتاری نصب نیست. یک مدل (مثلاً Vosk فارسی، Whisper یا tinyasr) را یک‌بار دانلود کنید؛ بعد از آن تشخیص صدا بدون اینترنت کار می‌کند (فقط خودِ ترجمه اگر آنلاین باشد اینترنت می‌خواهد).",
                    "No speech model is installed. Download a model (e.g. Persian Vosk, Whisper or tinyasr) once; after that recognition works offline (only the translation needs internet if you use an online engine)."
                ), 11.5f, top = 4
            ))
            box.addView(button(AppLang.t("⬇ دانلود مدل گفتار", "⬇ Download a speech model")) {
                act.startActivity(Intent(act, AutoSubtitleActivity::class.java))
            })
            null
        }
        box.addView(label(
            AppLang.t(
                "«مدل انتخاب‌شده در موتور تبدیل صدا به متن» یعنی هر مدلی که در صفحهٔ آن موتور تیک زده‌اید (یا همه، در حالت خودکار) به زبان گفتار فیلم می‌خورد. یا یک مدل را از همین فهرست مستقل انتخاب کنید.",
                "“Model chosen in the Speech-to-text engine” uses whatever is ticked on that engine's page (or all of them in automatic mode) for the movie's speech language. Or pick one model from this list independently."
            ), 11f, top = 4
        ))
        // دانلود و مدیریت مدل‌ها، «مدل‌های گفتاری بیشتر» (sherpa-onnx، Hugging Face، سرویس ابری) و انتخاب فایل‌ها حالا آنجاست
        box.addView(button(AppLang.t("🎤 مدیریت و دانلود مدل‌ها در «موتور تبدیل صدا به متن»…", "🎤 Manage and download models in the “Speech-to-text engine”…")) {
            // پنجره بسته می‌شود تا هنگام برگشت و باز کردن دوباره، فهرست مدل‌ها تازه باشد
            dialogRef?.dismiss()
            act.startActivity(Intent(act, SttEngineActivity::class.java))
        })

        box.addView(label(AppLang.t("نمایش (وقتی «فقط همان زبان» خاموش است)", "Display (when “Show only that language” is off)"), bold = true))
        val spDisplay = spinner(
            listOf(
                AppLang.t("فقط ترجمه", "Translation only"),
                AppLang.t("دوزبانه (ترجمه + متن اصلی)", "Bilingual (translation + original)"),
                AppLang.t("فقط متن اصلی", "Original only")
            ),
            LiveTranslateSettings.display(app)
        )
        box.addView(spDisplay)

        val swHl = switch(
            AppLang.t("✨ هایلایت کلمهٔ در حال گفته‌شدن (مثل تلگرام)", "✨ Highlight the word being spoken (like Telegram)"),
            LiveTranslateSettings.highlightEnabled(app)
        )
        box.addView(swHl)
        val spHl = spinner(
            listOf(
                AppLang.t("هایلایت: فقط روی ترجمه", "Highlight: translation only"),
                AppLang.t("هایلایت: فقط روی متنِ تبدیل‌شدهٔ صدا (متن اصلی)", "Highlight: speech-to-text (original) only"),
                AppLang.t("هایلایت: روی هر دو", "Highlight: both")
            ),
            LiveTranslateSettings.highlightMode(app)
        )
        box.addView(spHl)

        val status = label(statusText(translator.progress()), 11.5f, top = 12)
        statusView = status
        box.addView(status)

        box.addView(button(AppLang.t("💾 ذخیره یا استفاده از زیرنویس ساخته‌شده…", "💾 Save or use the generated subtitle…")) { showExportDialog() })
        box.addView(button(AppLang.t("📖 واژه‌های این زیرنویس در فرهنگ واژگان…", "📖 Words of this subtitle in the dictionary…")) { showWordsDialog() })
        box.addView(button(AppLang.t("🧹 پاک‌کردن پیش‌پردازش ذخیره‌شدهٔ این فیلم", "🧹 Clear this movie's saved pre-processing")) {
            clearSpeechCache()
            toast(AppLang.t("پیش‌پردازش ذخیره‌شده پاک شد.", "Saved pre-processing was cleared."))
        })
        box.addView(button(AppLang.t("⚙ تنظیمات «موتور ترجمه»", "⚙ “Translation engine” settings")) {
            act.startActivity(Intent(act, TranslateEngineActivity::class.java))
        })
        box.addView(button(AppLang.t("🌐 صفحهٔ کامل تنظیمات ترجمه و دوبله (پیش‌تنظیم‌ها، ضبط، موتورها)", "🌐 Full Translation and dubbing settings page (presets, recording, engines)")) {
            dialogRef?.dismiss()
            act.startActivity(Intent(act, TranslateDubSettingsActivity::class.java))
        })

        val scroll = ScrollView(act).apply { addView(box) }
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                val li = spLang.selectedItemPosition
                if (li <= 0) {
                    LiveTranslateSettings.setAnyLanguage(app, true)
                } else {
                    LiveTranslateSettings.setAnyLanguage(app, false)
                    LiveTranslateSettings.setTarget(app, targets[(li - 1).coerceIn(0, targets.size - 1)])
                }
                LiveTranslateSettings.setStrictLanguage(app, swStrict.isChecked)
                LiveTranslateSettings.setFontMode(app, spFont.selectedItemPosition)
                LiveTranslateSettings.setCaptionScale(app, scales[spScale.selectedItemPosition.coerceIn(0, scales.size - 1)])
                LiveTranslateSettings.setCaptionBackground(app, swBg.isChecked)
                LiveTranslateSettings.setOriginalAudio(app, spOrig.selectedItemPosition)
                LiveTranslateSettings.setDubFit(app, swFit.isChecked)
                LiveTranslateSettings.setDubSpeed(app, dubSpeeds[spDubSpeed.selectedItemPosition.coerceIn(0, dubSpeeds.size - 1)])
                LiveTranslateSettings.setAheadEnabled(app, swAhead.isChecked)
                LiveTranslateSettings.setPrerollMode(app, spPreroll.selectedItemPosition)
                LiveTranslateSettings.setPartialCache(app, swPartial.isChecked)
                LiveTranslateSettings.setAheadWifiOnly(app, swWifi.isChecked)
                LiveTranslateSettings.setAheadBatteryPause(app, swBattery.isChecked)
                LiveTranslateSettings.setHallucinationFilter(app, swHall.isChecked)
                swEdge?.let { LiveTranslateSettings.setLiveEdgeEnabled(app, it.isChecked) }
                swAutoSync?.let { LiveTranslateSettings.setLiveEdgeAutoSync(app, it.isChecked) }
                spEdgeDelay?.let { LiveTranslateSettings.setLiveEdgeDelaySec(app, LiveEdgeUi.delayValues()[it.selectedItemPosition.coerceIn(0, LiveEdgeUi.delayValues().size - 1)]) }
                spEdgeSync?.let { LiveTranslateSettings.setLiveEdgeSyncMs(app, LiveEdgeUi.syncChoicesMs[it.selectedItemPosition.coerceIn(0, LiveEdgeUi.syncChoicesMs.size - 1)]) }
                LiveTranslateSettings.setCacheMaxMb(app, cacheSizes[spCache.selectedItemPosition.coerceIn(0, cacheSizes.size - 1)])
                LiveTranslateSettings.setFileFrom(app, sources[spFrom.selectedItemPosition.coerceIn(0, sources.size - 1)])
                LiveTranslateSettings.setSpeechLang(app, speechLangs[spSpeech.selectedItemPosition.coerceIn(0, speechLangs.size - 1)])
                LiveTranslateSettings.setDisplay(app, spDisplay.selectedItemPosition)
                LiveTranslateSettings.setHighlightEnabled(app, swHl.isChecked)
                LiveTranslateSettings.setHighlightMode(app, spHl.selectedItemPosition)
                spModel?.let { LiveTranslateSettings.setModelId(app, modelIds[it.selectedItemPosition.coerceIn(0, modelIds.size - 1)]) }
                LiveTranslateSettings.setFileEnabled(app, swFile.isChecked)
                LiveTranslateSettings.setAudioEnabled(app, swAudio.isChecked)
                LiveTranslateSettings.setAdvDub(app, swAdv.isChecked)
                // دوبلهٔ پیشرفته بر پایهٔ دوبلهٔ صوتی است
                LiveTranslateSettings.setDubEnabled(app, swDub.isChecked || swAdv.isChecked)
                lastPowerCheck = 0L
                applyState()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        dialogRef = dlg
        dlg.setOnDismissListener {
            statusView = null
            if (dialogRef === dlg) dialogRef = null
        }
    }

    /** پنجرهٔ تنظیمات «دوبلهٔ پیشرفته». */
    private fun showAdvDialog() {
        if (act.isFinishing) return
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        box.addView(label(
            AppLang.t(
                "دوبلهٔ پیشرفته بافر را بلندتر می‌کند (تا ۶۰۰ ثانیه جلوتر، تا ۲۰۰ جمله، تا ۱۰۰۰ فایل صدا در کش) و اگر مدل جداسازی نصب باشد، گفتار بازیگر را از صدای فیلم کم می‌کند و صدای محیط را نگه می‌دارد. این فقط برای فایل محلی، دانلودشده و لینک مستقیم ممکن است.",
                "Advanced dubbing makes the buffer longer (up to 600 s ahead, 200 lines, 1000 cached audio files) and, if a separation model is installed, lowers the actor's speech while keeping the ambience. It works for local files, downloads and direct links only."
            ), 11.5f, top = 0
        ))
        val swSep = switch(
            AppLang.t("جداسازی گفتار بازیگر از صدای محیط (نیازمند مدل)", "Separate the actor's speech from the ambience (needs a model)"),
            LiveTranslateSettings.advSeparation(app)
        )
        box.addView(swSep)
        val models = DubSepModels.installed(app)
        val cur = DubSepModels.selected(app)
        box.addView(label(AppLang.t("مدل جداسازی", "Separation model"), bold = true))
        val spModel: Spinner? = if (models.isNotEmpty()) {
            spinner(models.map { it.title }, models.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0)).also { box.addView(it) }
        } else {
            box.addView(label(
                AppLang.t("هیچ مدلی نصب نیست؛ بدون مدل فقط بافر بلند کار می‌کند و دوبلهٔ معمولی صدای اصلی را کم یا قطع می‌کند.", "No model is installed; without one only the long buffer applies and regular dubbing lowers or mutes the original sound."),
                11.5f, top = 4
            ))
            null
        }
        box.addView(button(AppLang.t("🎬 دانلود و مدیریت مدل‌ها در «موتور گفتار»…", "🎬 Download and manage models in “Speech engine”…")) {
            advDialogRef?.dismiss()
            act.startActivity(Intent(act, SpeechEngineActivity::class.java))
        })
        val levels = listOf(1.0f, 0.8f, 0.6f, 0.4f)
        box.addView(label(AppLang.t("بلندی صدای محیط زیر دوبله", "Ambience volume under the dub"), bold = true))
        val spLevel = spinner(
            listOf("100٪", "80٪", "60٪", "40٪"),
            levels.indexOfFirst { it <= LiveTranslateSettings.advAmbienceLevel(app) + 0.01f }.let { if (it < 0) levels.size - 1 else it }
        )
        box.addView(spLevel)
        val mins = listOf(0, 60, 120, 300, 600)
        box.addView(label(AppLang.t("حداقل فاصلهٔ پیش‌پردازش (حالت خودکار کمتر از این نمی‌شود)", "Minimum look-ahead (automatic mode never goes below this)"), bold = true))
        val spMin = spinner(
            listOf(
                AppLang.t("خاموش", "Off"), AppLang.t("۱ دقیقه", "1 minute"), AppLang.t("۲ دقیقه", "2 minutes"),
                AppLang.t("۵ دقیقه", "5 minutes"), AppLang.t("۱۰ دقیقه", "10 minutes")
            ),
            mins.indexOfFirst { it >= LiveTranslateSettings.advMinLeadSec(app) }.let { if (it < 0) mins.size - 1 else it }
        )
        box.addView(spMin)
        box.addView(label(
            AppLang.t(
                "بافر بزرگ‌تر یعنی باتری، ترافیک ترجمه و مصرف موتور گفتار بیشتر؛ با پرش در فیلم بخشی از آن هدر می‌رود. «بافر اولیهٔ خیلی بلند» را در پنجرهٔ ترجمهٔ زنده انتخاب کنید.",
                "A bigger buffer means more battery, translation traffic and speech-engine use, and part of it is wasted when you seek. Pick “Very long” for the initial buffer in the Live translation window."
            ), 11f, top = 8
        ))
        box.addView(button(AppLang.t("🧹 پاک‌کردن جداسازی ذخیره‌شدهٔ این فیلم", "🧹 Clear this movie's saved separation")) {
            adv.clearCurrent()
            toast(AppLang.t("جداسازی ذخیره‌شده پاک شد.", "Saved separation was cleared."))
        })
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🎬 دوبلهٔ پیشرفته", "🎬 Advanced dubbing"))
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                LiveTranslateSettings.setAdvSeparation(app, swSep.isChecked)
                spModel?.let { LiveTranslateSettings.setAdvModelId(app, models[it.selectedItemPosition.coerceIn(0, models.size - 1)].id) }
                LiveTranslateSettings.setAdvAmbienceLevel(app, levels[spLevel.selectedItemPosition.coerceIn(0, levels.size - 1)])
                LiveTranslateSettings.setAdvMinLeadSec(app, mins[spMin.selectedItemPosition.coerceIn(0, mins.size - 1)])
                adv.stop()
                lastPowerCheck = 0L
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        advDialogRef = dlg
        dlg.setOnDismissListener { if (advDialogRef === dlg) advDialogRef = null }
    }

    /** تنظیمات ذخیره‌شده را روی کارها اعمال می‌کند. */
    private fun applyState() {
        if (!placeOn()) {
            translator.stop()
            stopAudio()
            dubber?.stop()
            endHold(false)
            toast(AppLang.t("ترجمهٔ «پخش زنده فیلم» در موتور ترجمه خاموش است.", "“Live movie player” translation is off in the Translation engine."))
            return
        }
        dubber?.invalidate()
        adv.stop()
        val lines = subtitleLines()
        if (LiveTranslateSettings.fileEnabled(app) && !anyLang()) {
            if (lines.isEmpty()) {
                toast(AppLang.t("برای ترجمهٔ فایل، ابتدا یک زیرنویس بارگذاری کنید (منوی زیرنویس).", "To translate a file, load a subtitle first (Subtitles menu)."))
            } else {
                startFile(lines)
            }
        } else {
            translator.stop()
        }
        if (LiveTranslateSettings.audioEnabled(app)) {
            stopAudio()
            if (!startAudio(silent = false)) {
                LiveTranslateSettings.setAudioEnabled(app, false)
            } else if (aheadActive) {
                beginHold(seek = true)
            }
        } else {
            stopAudio()
        }
        if (LiveTranslateSettings.dubEnabled(app) && anyLang()) {
            toast(AppLang.t("دوبله فقط با یک زبان مقصد مشخص کار می‌کند؛ برای «هر زبانی» غیرفعال است.", "Dubbing needs a specific target language; it's inactive for “any language”."))
        }
        if (!dubOn()) dubber?.stop()
        if (!holdWanted()) endHold(true)
    }

    // ─────────── ذخیره، استفاده و اشتراک زیرنویس ───────────

    private fun showExportDialog() {
        val items = ArrayList<String>()
        val sources = ArrayList<() -> List<com.example.persianfontkeyboard.mediatext.TLine>>()
        val names = ArrayList<String>()
        fun add(title: String, name: String, src: () -> List<com.example.persianfontkeyboard.mediatext.TLine>) {
            items.add(title); names.add(name); sources.add(src)
        }
        val e = engine
        if (translator.total > 0 && translator.progress().done > 0) {
            add(AppLang.t("زیرنویس فایل (اصلی و ترجمه)", "Subtitle file (original and translation)"), "subtitle") { translator.exportPairs() }
        }
        if (e != null && e.track.size > 0) {
            add(AppLang.t("صدای فیلم ← متن (تا اینجا؛ اصلی و ترجمه)", "Movie audio → text (so far; original and translation)"), "speech") { e.exportPairs() }
        }
        if (items.isEmpty()) {
            toast(AppLang.t("هنوز زیرنویسی ساخته یا ترجمه نشده است.", "No subtitle has been generated or translated yet."))
            return
        }
        val open = { lines: List<com.example.persianfontkeyboard.mediatext.TLine>, kind: String ->
            // پنجرهٔ مشترک: قالب‌های SRT/VTT/SBV/LRC/TXT/CSV/JSON/PDF، با یا بدون زمان، اصلی/ترجمه/هر دو
            com.example.persianfontkeyboard.mediatext.TranscriptExportUi.show(act, keyHash(), lines, kind) { bytes, name ->
                // فایل ساخته‌شده خودش زیرنویس نهایی است؛ دیگر نباید دوباره ترجمه شود
                LiveTranslateSettings.setFileEnabled(app, false)
                translator.stop()
                useSrt(bytes, name)
            }
        }
        if (items.size == 1) {
            open(sources[0](), names[0])
            return
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("کدام زیرنویس؟", "Which subtitle?"))
            .setItems(items.toTypedArray()) { _, which -> open(sources[which](), names[which]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun shareSrt(bytes: ByteArray, name: String) {
        try {
            val dir = File(app.cacheDir, "live_export").apply { mkdirs() }
            val f = File(dir, name)
            f.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(act, "${app.packageName}.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری فایل SRT", "Share the SRT file")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"))
        }
    }

    // ─────────── واژه‌های خط فعلی ← فرهنگ واژگان ───────────

    /** متن اصلیِ خطی که الان روی صفحه است. */
    private fun currentOriginal(): String {
        val pos = (player()?.currentPosition ?: 0L) / 1000.0
        val ls = subtitleLines()
        val idx = SubtitleLookup.cueIndexAt(ls, pos - subtitleDelaySec())
        if (idx >= 0) return ls[idx].text
        engine?.track?.cueAt(pos)?.let { return it.original }
        return engine?.partial.orEmpty()
    }

    private fun showWordsDialog() {
        val text = currentOriginal()
        val words = Regex("[\\p{L}\\p{N}’'\\-]{2,}").findAll(text).map { it.value.trim('-', '\'', '’') }
            .filter { it.length >= 2 }.distinct().toList()
        if (words.isEmpty()) {
            toast(AppLang.t("همین الان زیرنویسی روی صفحه نیست؛ پخش را روی یک خط نگه دارید و دوباره امتحان کنید.", "There's no subtitle on screen right now; pause on a line and try again."))
            return
        }
        player()?.pause()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("یک واژه را انتخاب کنید", "Choose a word"))
            .setItems(words.toTypedArray()) { _, which -> wordActions(words[which]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun wordActions(word: String) {
        AlertDialog.Builder(act)
            .setTitle(word)
            .setItems(
                arrayOf(
                    AppLang.t("📖 جست‌وجو در فرهنگ واژگان", "📖 Search the dictionary"),
                    AppLang.t("🌐 ترجمهٔ سریع با موتور ترجمه", "🌐 Quick translation with the Translation engine")
                )
            ) { _, which ->
                if (which == 0) {
                    act.startActivity(Intent(act, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_QUERY, word))
                } else {
                    TranslateQuick.translateText(act, word, LiveTranslateSettings.PLACE)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
