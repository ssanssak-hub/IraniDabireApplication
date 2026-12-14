package com.example.persianfontkeyboard.translate

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * «شنود» صدای فیلم: یک AudioProcessor ِ بی‌اثر روی صدای پخش‌شده (هیچ تغییری در صدا نمی‌دهد)
 * که یک رونوشت تک‌کاناله ۱۶ کیلوهرتزی از همان چیزی که پخش می‌شود به [listener] می‌دهد.
 *
 * چون از خروجی خود پلیر می‌خواند، برای هر منبعی کار می‌کند (لینک زنده، فایل، دانلودِ در جریان)
 * و به میکروفون و مجوز ضبط صدا نیازی ندارد. با پرش در فیلم یا تغییر قالب صدا، [Listener.onFlush]
 * صدا زده می‌شود و «دورهٔ» (epoch) تازه‌ای شروع می‌شود.
 *
 * هر خطایی که در شنود رخ دهد بلعیده می‌شود تا هرگز پخش فیلم را خراب نکند.
 */
@OptIn(UnstableApi::class)
class LiveAudioTap : BaseAudioProcessor() {

    interface Listener {
        /** روی نخ پخش صدا صدا زده می‌شود؛ باید سریع برگردد. [startSample] شمارش نمونه‌های ۱۶kHz از آغاز همین دوره است. */
        fun onPcm(epoch: Int, startSample: Long, pcm: ShortArray)

        /** پرش یا شروع دورهٔ تازه؛ روی نخ پخش صدا صدا زده می‌شود. */
        fun onFlush(epoch: Int)
    }

    @Volatile
    var listener: Listener? = null

    private var converter: PcmResampler16k? = null
    private var epoch = 0
    private var samples = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // قالب‌های ناشناخته: پردازنده غیرفعال می‌شود و پخش دست‌نخورده می‌ماند (هرگز استثنا نمی‌اندازیم)
        val ok = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> true
            else -> false
        }
        return if (ok && inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..16) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        val f = inputAudioFormat
        converter = try {
            val bytes = when (f.encoding) {
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_24BIT -> 3
                else -> 4
            }
            PcmResampler16k(f.sampleRate, f.channelCount, bytes, f.encoding == C.ENCODING_PCM_FLOAT)
                .takeIf { it.supported() }
        } catch (_: Throwable) {
            null
        }
        epoch++
        samples = 0L
        try {
            listener?.onFlush(epoch)
        } catch (_: Throwable) {
        }
    }

    override fun onReset() {
        converter = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val l = listener
        val conv = converter
        if (l != null && conv != null) {
            try {
                val pcm = conv.convert(inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN))
                if (pcm.isNotEmpty()) {
                    l.onPcm(epoch, samples, pcm)
                    samples += pcm.size
                }
            } catch (_: Throwable) {
            }
        }
        // عبور بدون تغییر
        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }
}

/**
 * سازندهٔ رندرر که [LiveAudioTap] را در زنجیرهٔ صدا می‌گذارد؛ جای `DefaultRenderersFactory(this)`.
 * اگر [swap] داده شود («دوبلهٔ پیشرفته»)، بعد از شنود در زنجیره می‌آید و زمان فیلم هر بافر به آن داده می‌شود.
 */
@OptIn(UnstableApi::class)
class LiveRenderersFactory(
    context: Context,
    private val tap: LiveAudioTap,
    private val swap: AmbienceSwapProcessor? = null
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink? {
        val chain: Array<AudioProcessor> = if (swap != null) arrayOf(tap, swap) else arrayOf(tap)
        val base = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setAudioProcessors(chain)
            .build()
        return if (swap != null) AmbienceAudioSink(base, swap) else base
    }
}
