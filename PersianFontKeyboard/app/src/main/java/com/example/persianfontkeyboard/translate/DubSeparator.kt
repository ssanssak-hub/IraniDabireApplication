package com.example.persianfontkeyboard.translate

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * جداکنندهٔ پس‌زمینهٔ «دوبلهٔ پیشرفته»: صدای ۱۶ کیلوهرتز فیلم را که [LookAheadAudioFeeder] جلوتر از پخش دیکود می‌کند
 * تکه‌تکه (۱۰ ثانیه + ۱ ثانیه زمینهٔ قبلی) به مدل «فقط گفتار» می‌دهد و ماسک آن را در [AmbienceMaskStore] می‌گذارد.
 *
 * همهٔ کارِ سنگین روی نخ دیکود feeder انجام می‌شود (همان نخی که سرعتش را هم کنترل می‌کند)؛ به نخ اصلی کاری ندارد.
 */
class DubSeparator(
    private val store: AmbienceMaskStore,
    private val denoiser: SpeechDenoiser
) : LookAheadAudioFeeder.Sink {

    private val builder = AmbienceMaskBuilder()
    private val denoiseLock = Any()

    private var epoch = -1
    private var absNext = 0L          // شمارهٔ مطلق نمونهٔ بعدیِ مورد انتظار
    private var ctx = FloatArray(0)   // زمینهٔ قبلی (برای گرم شدن مدل)
    private var pend = FloatArray(NEW_SAMPLES + 4096)
    private var pendLen = 0
    private var pendAbs = 0L          // شمارهٔ مطلق اولین نمونهٔ pend
    private var nextFrame = 0

    @Volatile var failure: String? = null
        private set

    @Volatile var processedSeconds = 0.0
        private set

    override fun aheadReset() {
        resetBuffers()
    }

    override fun aheadFlush(epoch: Int, baseSec: Double) {
        this.epoch = epoch
        resetBuffers()
        absNext = (baseSec * AmbienceBands.RATE).roundToLong()
        pendAbs = absNext
        nextFrame = Math.floorDiv(absNext + AmbienceBands.HOP - 1, AmbienceBands.HOP.toLong()).toInt()
    }

    override fun aheadPcm(epoch: Int, startSample: Long, pcm: ShortArray) {
        if (epoch != this.epoch || failure != null) return
        if (pcm.isEmpty()) return
        // فاصله یا برگشت در زمان: از نو
        val expected = pendAbs + pendLen
        if (pendLen == 0 && ctx.isEmpty()) {
            // شروع دوره
        } else if (absNext != expected) {
            resetBuffers()
            pendAbs = absNext
        }
        var i = 0
        while (i < pcm.size) {
            val room = pend.size - pendLen
            if (room <= 0) {
                processBlock(false)
                continue
            }
            val n = min(room, pcm.size - i)
            for (j in 0 until n) pend[pendLen + j] = pcm[i + j] / 32768f
            pendLen += n
            absNext += n
            i += n
            if (pendLen >= NEW_SAMPLES) processBlock(false)
        }
    }

    override fun queuedSeconds(): Double = pendLen.toDouble() / AmbienceBands.RATE

    /** پردازش باقی‌ماندهٔ کوتاه‌تر از یک تکه (پایان فیلم). */
    fun flushTail() {
        if (pendLen >= AmbienceBands.FFT) processBlock(true)
    }

    private fun resetBuffers() {
        ctx = FloatArray(0)
        pendLen = 0
    }

    private fun processBlock(tail: Boolean) {
        val n = pendLen
        if (n < AmbienceBands.FFT) return
        val ctxLen = ctx.size
        val x = FloatArray(ctxLen + n)
        System.arraycopy(ctx, 0, x, 0, ctxLen)
        System.arraycopy(pend, 0, x, ctxLen, n)
        val blockAbs = pendAbs - ctxLen
        try {
            val out = synchronized(denoiseLock) { denoiser.run(x, AmbienceBands.RATE) }
            val s = toRate(out, x.size)
            val m = builder.compute(x, s, x.size, blockAbs, nextFrame)
            if (m != null) {
                store.put(m.firstFrame, m.frames, m.data)
                nextFrame = m.firstFrame + m.frames
                processedSeconds = (nextFrame.toLong() * AmbienceBands.HOP + AmbienceBands.FFT).toDouble() / AmbienceBands.RATE
            }
        } catch (t: Throwable) {
            failure = t.message ?: t.javaClass.simpleName
            return
        }
        // زمینهٔ بعدی: آخرین ثانیهٔ همین تکه
        val keep = min(CTX_SAMPLES, x.size)
        ctx = x.copyOfRange(x.size - keep, x.size)
        pendAbs += n
        pendLen = 0
        if (tail) ctx = FloatArray(0)
    }

    /** خروجی مدل را به ۱۶ کیلوهرتز و دقیقاً [len] نمونه می‌رساند. */
    private fun toRate(o: DenoiseOut, len: Int): FloatArray {
        val src = o.samples
        val res = FloatArray(len)
        if (src.isEmpty()) return res
        if (o.rate == AmbienceBands.RATE) {
            System.arraycopy(src, 0, res, 0, min(len, src.size))
            return res
        }
        val ratio = o.rate.toDouble() / AmbienceBands.RATE
        for (i in 0 until len) {
            val p = i * ratio
            val a = p.toInt()
            if (a >= src.size - 1) {
                res[i] = src[max(0, src.size - 1)]
            } else {
                val f = (p - a).toFloat()
                res[i] = src[a] * (1f - f) + src[a + 1] * f
            }
        }
        return res
    }

    fun release() {
        synchronized(denoiseLock) { denoiser.release() }
    }

    private companion object {
        const val NEW_SAMPLES = 10 * AmbienceBands.RATE
        const val CTX_SAMPLES = AmbienceBands.RATE
    }
}
