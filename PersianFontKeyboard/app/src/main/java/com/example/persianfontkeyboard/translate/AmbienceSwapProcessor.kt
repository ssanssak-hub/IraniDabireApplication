package com.example.persianfontkeyboard.translate

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * «دوبلهٔ پیشرفته»: صدای گفتار بازیگر را از صدای خود پلیر کم می‌کند و صدای محیط (موسیقی، ماشین، پرنده…) را نگه می‌دارد.
 *
 * ماسک را [AmbienceMaskStore] می‌دهد (پیش‌تر با مدل جداسازی ساخته شده). این پردازنده بعد از [LiveAudioTap] در زنجیرهٔ صدا
 * قرار می‌گیرد، پس تشخیص گفتار هنوز صدای اصلی را می‌شنود. وقتی [enabled] خاموش است یا ماسک آن لحظه نیست،
 * صدا بدون هیچ تغییری عبور می‌کند. هر خطایی بلعیده می‌شود تا پخش فیلم هرگز خراب نشود.
 */
@OptIn(UnstableApi::class)
class AmbienceSwapProcessor : BaseAudioProcessor() {

    @Volatile var enabled = false
    @Volatile var source: AmbienceGainSource? = null

    @Volatile private var lastAppliedWall = 0L
    @Volatile private var pendingPtsUs = NONE

    private var stft: AmbienceStft? = null
    private var cursorSec = 0.0
    private var cursorValid = false
    private var wasEnabled = false
    private var fin = FloatArray(0)
    private var fout = FloatArray(0)

    /** آیا در همین چند لحظه ماسک واقعاً روی صدا اعمال شد؟ */
    fun appliedRecently(): Boolean = SystemClock.elapsedRealtime() - lastAppliedWall < 700L

    /** از پوشش [AmbienceAudioSink]: زمان فیلمِ نخستین نمونهٔ بافر بعدی. */
    fun noteBuffer(ptsUs: Long) {
        pendingPtsUs = ptsUs
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val ok = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.sampleRate in 8_000..192_000 && inputAudioFormat.channelCount in 1..8
        return if (ok) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun onFlush() {
        cursorValid = false
        stft = try {
            AmbienceStft(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        } catch (_: Throwable) {
            null
        }
    }

    override fun onReset() {
        stft = null
        cursorValid = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val fmt = inputAudioFormat
        val rate = fmt.sampleRate
        val ch = fmt.channelCount
        val isFloat = fmt.encoding == C.ENCODING_PCM_FLOAT
        val bytesPer = if (isFloat) 4 else 2
        val frames = size / (bytesPer * ch)

        // زمان فیلم برای نخستین نمونهٔ این بافر
        val pend = pendingPtsUs
        var start = cursorSec
        if (pend != NONE) {
            val p = pend / 1_000_000.0
            if (!cursorValid || abs(p - cursorSec) > 0.02) start = p
        }
        cursorSec = start + frames.toDouble() / rate
        cursorValid = true

        val eng = stft
        val src = source
        val active = enabled && src != null && eng != null && frames > 0
        if (!active) {
            wasEnabled = false
            passThrough(inputBuffer, size)
            return
        }
        try {
            if (!wasEnabled) {
                eng!!.reset()
                wasEnabled = true
            }
            val need = frames * ch
            if (fin.size < need) fin = FloatArray(need)
            val outMax = (frames + eng!!.hop) * ch
            if (fout.size < outMax) fout = FloatArray(outMax)
            val rd = inputBuffer.duplicate().order(inputBuffer.order())
            if (isFloat) {
                for (i in 0 until need) fin[i] = rd.getFloat()
            } else {
                for (i in 0 until need) fin[i] = rd.getShort() / 32768f
            }
            val outFrames = eng.process(fin, frames, start, src, fout)
            inputBuffer.position(inputBuffer.limit())
            if (outFrames > 0) {
                val out = replaceOutputBuffer(outFrames * ch * bytesPer)
                val n = outFrames * ch
                if (isFloat) {
                    for (i in 0 until n) out.putFloat(fout[i])
                } else {
                    for (i in 0 until n) {
                        val v = (fout[i] * 32768f).toInt().coerceIn(-32768, 32767)
                        out.putShort(v.toShort())
                    }
                }
                out.flip()
            }
            lastAppliedWall = SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            // خطا: از این به بعد عبور بدون تغییر
            enabled = false
            wasEnabled = false
            if (inputBuffer.hasRemaining()) passThrough(inputBuffer, inputBuffer.remaining())
        }
    }

    private fun passThrough(inputBuffer: ByteBuffer, size: Int) {
        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

/** پوششی دور [AudioSink] که زمان فیلمِ هر بافر را به [AmbienceSwapProcessor] می‌دهد. */
@OptIn(UnstableApi::class)
class AmbienceAudioSink(sink: AudioSink, private val swap: AmbienceSwapProcessor) : ForwardingAudioSink(sink) {
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        swap.noteBuffer(presentationTimeUs)
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }
}
