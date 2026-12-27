package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.os.SystemClock
import java.util.Random
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * صدای تالار: صدای قدم‌ها (هماهنگ با حرکت و آب‌وهوا و جنس کف)، صدای محیط هر آب‌وهوا و رعدِ هم‌زمان با برق.
 *
 * همهٔ صداها با [VrSoundBank] و [VrAmbience] ساخته می‌شوند (بدون فایل صوتی) و یک نخ جداگانه آن‌ها را در
 * یک [AudioTrack] استریم می‌ریزد. رندرر در لحظهٔ دیدنِ قدم [step] و در لحظهٔ برق [thunder] را صدا می‌زند،
 * پس صدا و تصویر هم‌گام می‌مانند. مجوز اضافه لازم نیست.
 */
class VrAudio(context: Context? = null) {

    private val appContext: Context? = context?.applicationContext

    companion object {
        const val RATE = 22050
        private const val BLOCK = 512
        private const val MAX_VOICES = 10
    }

    /** قدم‌ها و صدای محیط جدا خاموش/روشن می‌شوند؛ [volume] بلندی کلی (۰..۱). */
    @Volatile var stepsEnabled = true
    @Volatile var ambienceEnabled = true
    /** صدای نفس (آرام هنگام ایستادن، نفس‌نفس هنگام راه رفتن). */
    @Volatile var breathEnabled = true
    @Volatile var volume = 0.8f
    /** بلندی صدای نفس (۰..۱) جدا از بلندی قدم و محیط؛ کاربر در تنظیمات تالار عوضش می‌کند. */
    @Volatile var breathVolume = 0.7f

    private class Voice(val data: FloatArray, var pos: Int, val gl: Float, val gr: Float)
    private class Trigger(val data: FloatArray, val gain: Float, val pan: Float)
    /** رعد با تأخیر (نور زودتر از صدا می‌رسد؛ برق دورتر = رعد دیرتر). */
    private class Delayed(val dueMs: Long, val trigger: Trigger)

    private val delayed = ConcurrentLinkedQueue<Delayed>()
    @Volatile private var moving = false
    /** دویدن (سرعت متوسط و تند)؛ هنگام دویدن نفس‌نفس می‌آید و قدم‌ها صدای دویدن دارند. */
    @Volatile private var runMode = false
    @Volatile private var stepSamples: VrStepSamples? = null
    @Volatile private var lastMoveMs = 0L
    @Volatile private var night = 0f

    private val queue = ConcurrentLinkedQueue<Trigger>()
    private val rnd = Random()

    @Volatile private var weather = VrWeather.CLEAR
    @Volatile private var exposure = 1f
    @Volatile private var running = true
    @Volatile private var paused = false
    @Volatile private var bank: VrSoundBank? = null

    private var foot = false
    private var variant = 0
    private var thunderIdx = 0
    private val thread: Thread

    init {
        thread = Thread({ loop() }, "VrAudio").also {
            it.isDaemon = true
            it.start()
        }
    }

    /** آب‌وهوا و پوشش سقف (۱ = آسمان باز، کمتر = زیر سقف). هر فریم صدا زدنش ارزان است. */
    fun setEnvironment(w: VrWeather, exposure: Float, night: Float = 0f) {
        weather = w
        this.exposure = exposure
        this.night = night
    }

    /** بیننده در حال راه رفتن است؟ (هر فریم صدا زده می‌شود؛ لرزش کوتاه با تأخیر نرم صاف می‌شود.) */
    fun setMoving(m: Boolean) {
        if (m) lastMoveMs = SystemClock.uptimeMillis()
        moving = m
    }

    /** دویدن یا قدم زدن (هر فریم صدا زده می‌شود). */
    fun setRunning(r: Boolean) { runMode = r }

    /**
     * یک قدم؛ [onCarpet] = زیر پا فرش است، [isRunning] = دویدن (صدای برگ) و گرنه قدم زدن (کفش روی چوب).
     * از نخ رندرر در لحظهٔ قدم صدا زده می‌شود.
     */
    fun step(onCarpet: Boolean, isRunning: Boolean = false) {
        if (!running || paused || !stepsEnabled) return
        val b = bank ?: return
        val mix = VrStepSounds.mix(weather, onCarpet, exposure)
        foot = !foot
        val pan = if (foot) -0.18f else 0.18f
        val v = variant++
        val g = 0.85f + 0.15f * rnd.nextFloat()
        // نمونهٔ ضبط‌شده اگر بود؛ وگرنه همان قدم ساخته‌شده
        val rec = stepSamples?.pick(isRunning, onCarpet, rnd)
        queue.add(Trigger(if (rec != null && rec.isNotEmpty()) rec else b.step(mix.base, v), mix.baseGain * g, pan))
        val l = mix.layer
        if (l != null && mix.layerGain > 0.02f) queue.add(Trigger(b.step(l, v + 1), mix.layerGain * g, pan))
    }

    /**
     * رعد؛ هم‌زمان با برقِ رندرر صدا زده می‌شود. [strength] ۰٫۳۵ (برق دور) .. ۱ (نزدیک): برق نزدیک تقریباً بی‌درنگ و تیز و بلند،
     * برق دور تا حدود ۲٫۵ ثانیه دیرتر و گرفته و آرام‌تر شنیده می‌شود.
     */
    fun thunder(strength: Float = 0.85f) {
        if (!running || paused || !ambienceEnabled) return
        val b = bank ?: return
        val st = strength.coerceIn(0.2f, 1f)
        val d = b.thunderFor(st, thunderIdx)
        thunderIdx++
        val delayMs = (120f + (1f - st) * 2400f + rnd.nextFloat() * 250f).toLong()
        val pan = (rnd.nextFloat() - 0.5f) * 0.7f
        delayed.add(Delayed(SystemClock.uptimeMillis() + delayMs, Trigger(d, 0.45f + 0.5f * st, pan)))
    }

    @Volatile private var lx = 0f
    @Volatile private var lz = 0f
    @Volatile private var lfx = 0f
    @Volatile private var lfz = -1f

    /** آتشدان‌های روشن صحنه (x, y, z)؛ صدای ترق‌وتروق با نزدیک شدن بلندتر می‌شود. */
    @Volatile var fires: List<FloatArray> = emptyList()

    /** جای بیننده و جهت نگاهش (برای جهت‌دار کردن باد و مشعل‌ها). */
    fun setListener(x: Float, z: Float, fx: Float, fz: Float) { lx = x; lz = z; lfx = fx; lfz = fz }

    fun pause() { paused = true; queue.clear(); delayed.clear() }
    fun resume() { paused = false }

    fun release() {
        running = false
        try { thread.interrupt() } catch (_: Throwable) {}
        try { thread.join(250) } catch (_: Throwable) {}
    }

    private fun createTrack(): AudioTrack? {
        return try {
            val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val bytes = max(if (minBuf > 0) minBuf else 0, BLOCK * 4 * 2)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
            val b = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= 26) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            b.build()
        } catch (_: Throwable) {
            null
        }
    }

    /** برش نرم: صدای بلند را نرم می‌بُرد، صدای معمولی را دست نمی‌زند. */
    private fun limit(x: Float): Float {
        val a = abs(x)
        if (a <= 0.8f) return x
        val v = 0.8f + 0.2f * Math.tanh(((a - 0.8f) / 0.2f).toDouble()).toFloat()
        return if (x < 0f) -v else v
    }

    private fun loop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Throwable) {
        }
        var track: AudioTrack? = null
        try {
            val sounds = VrSoundBank(RATE)
            bank = sounds
            val amb = VrAmbience(RATE)
            val out = createTrack() ?: return
            track = out
            val mono = FloatArray(BLOCK)
            val acc = FloatArray(BLOCK * 2)
            val bus = FloatArray(BLOCK * 2)
            val windB = FloatArray(BLOCK)
            val crackB = FloatArray(BLOCK)
            val breathB = FloatArray(BLOCK)
            val breath = VrBreath(RATE)
            // نفس از روی ضبط‌های واقعی (nafas_keshidan / nafas_nafas_zadan)؛ اگر خوانده نشد، همان نفس ساخته‌شده
            // قدم‌ها: قدم زدن (کفش روی چوب) و دویدن (روی برگ) از روی ضبط‌ها؛ اگر خوانده نشد، قدم‌های ساخته‌شده
            stepSamples = try { appContext?.let { VrStepSampleLoader.load(it, RATE) } } catch (_: Throwable) { null }
            val sampled = try { appContext?.let { VrBreathSamples.load(it, RATE) } } catch (_: Throwable) { null }
            val echo = VrEcho(RATE)
            val pcm = ShortArray(BLOCK * 2)
            val voices = ArrayList<Voice>()
            var playing = false
            var lastW: VrWeather? = null
            var lastEx = -1f
            var lastNight = -1f

            while (running) {
                if (paused) {
                    if (playing) {
                        try { out.pause(); out.flush() } catch (_: Throwable) {}
                        playing = false
                    }
                    voices.clear()
                    queue.clear()
                    delayed.clear()
                    try { Thread.sleep(40) } catch (_: InterruptedException) { break }
                    continue
                }
                if (!playing) {
                    out.play()
                    playing = true
                }

                val w = weather
                val ex = exposure
                val nt = night
                if (w != lastW || abs(ex - lastEx) > 0.01f || abs(nt - lastNight) > 0.02f) {
                    amb.setWeather(w, ex, nt)
                    echo.wet = (0.3f - 0.2f * ex).coerceIn(0.06f, 0.3f)   // تالار سرپوشیده پژواک بیشتری دارد
                    lastW = w; lastEx = ex; lastNight = nt
                }

                // رعدِ منتظر زمان خودش: وقتش که رسید به صف پخش می‌رود
                if (delayed.isNotEmpty()) {
                    val nowMs = SystemClock.uptimeMillis()
                    val iter = delayed.iterator()
                    while (iter.hasNext()) {
                        val dd = iter.next()
                        if (dd.dueMs <= nowMs) { queue.add(dd.trigger); iter.remove() }
                    }
                }

                // نفس: با راه رفتن (با کمی تأخیر برای صاف‌شدن لرزش) نفس‌نفس، و گرنه آرام
                val walking = moving || SystemClock.uptimeMillis() - lastMoveMs < 300L
                val breathOn = breathEnabled && stepsEnabled
                if (sampled != null) {
                    sampled.render(breathB, BLOCK, breathOn && walking && runMode)   // در حالت خاموش هم خستگی فروکش می‌کند
                } else {
                    breath.render(breathB, BLOCK, breathOn && walking)
                }
                if (!breathOn) java.util.Arrays.fill(breathB, 0f)
                val bVol = breathVolume.coerceIn(0f, 1f)

                // صدای محیط (ساعت مشترک با رندرر برای هم‌زمانی تندباد)
                if (ambienceEnabled) {
                    val t = (SystemClock.uptimeMillis() % 1_000_000L) / 1000f
                    amb.render3(mono, windB, crackB, BLOCK, t)
                } else {
                    java.util.Arrays.fill(mono, 0f); java.util.Arrays.fill(windB, 0f); java.util.Arrays.fill(crackB, 0f)
                }
                // باد از سمت در (انتهای ورودی) می‌آید و مشعل از نزدیک‌ترین مشعل
                val px = lx; val pz = lz; val pfx = lfx; val pfz = lfz
                val wp = VrSpatial.pan(px, pz, pfx, pfz, 0f, VrHallLayout.HALF_Z) * 0.6f
                val wg = 0.55f * (0.55f + 0.45f * VrSpatial.gain(kotlin.math.abs(VrHallLayout.HALF_Z - pz), 10f))
                val tc = VrSpatial.nearestTorch(px, pz)
                val cp = VrSpatial.pan(px, pz, pfx, pfz, tc[0], tc[1]) * 0.8f
                var near = 99f
                for (f in fires) near = min(near, kotlin.math.hypot(f[0] - px, f[2] - pz))
                val cg = 0.9f * VrSpatial.gain(tc[2], 3f) + 2.2f * VrSpatial.gain(near, 1.2f)
                for (i in 0 until BLOCK) {
                    val m = mono[i] * 0.55f + breathB[i] * 0.9f * bVol
                    val wv = windB[i] * wg
                    val ck = crackB[i] * cg
                    acc[2 * i] = m + wv * (1f - max(0f, wp)) + ck * (1f - max(0f, cp))
                    acc[2 * i + 1] = m + wv * (1f + min(0f, wp)) + ck * (1f + min(0f, cp))
                    bus[2 * i] = 0f; bus[2 * i + 1] = 0f
                }

                // صداهای تازه (قدم و رعد)
                while (true) {
                    val tr = queue.poll() ?: break
                    if (voices.size >= MAX_VOICES) voices.removeAt(0)
                    val gl = tr.gain * (1f - max(0f, tr.pan))
                    val gr = tr.gain * (1f + min(0f, tr.pan))
                    voices.add(Voice(tr.data, 0, gl, gr))
                }
                var vi = voices.size - 1
                while (vi >= 0) {
                    val v = voices[vi]
                    val n = min(BLOCK, v.data.size - v.pos)
                    for (j in 0 until n) {
                        val s = v.data[v.pos + j]
                        bus[2 * j] += s * v.gl
                        bus[2 * j + 1] += s * v.gr
                    }
                    v.pos += n
                    if (v.pos >= v.data.size) voices.removeAt(vi)
                    vi--
                }

                echo.process(bus, BLOCK)
                for (k in 0 until BLOCK * 2) acc[k] += bus[k]
                val master = volume.coerceIn(0f, 1f)
                for (k in 0 until BLOCK * 2) {
                    val x = limit(acc[k] * master)
                    pcm[k] = (x * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }
                val written = out.write(pcm, 0, pcm.size)
                if (written < 0) break
            }
        } catch (_: Throwable) {
            // صدا اختیاری است؛ اگر دستگاه نتوانست، تالار بی‌صدا ادامه می‌دهد
        } finally {
            bank = null
            stepSamples = null
            try { track?.stop() } catch (_: Throwable) {}
            try { track?.release() } catch (_: Throwable) {}
        }
    }
}
