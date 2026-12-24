package com.example.persianfontkeyboard.dictionary.vr

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/** منطق و صدای پرش. */
internal object VrJump {
    const val SECONDS = 0.65f
    private const val HEIGHT = 0.8f
    private const val RATE = 22050

    fun height(t: Float): Float {
        val p = t / SECONDS
        return if (p <= 0f || p >= 1f) 0f else 4f * HEIGHT * p * (1f - p)
    }

    /** «بویینگ» کوتاه با زیرشدن صدا. */
    fun samples(): ShortArray {
        val n = RATE / 4
        var phase = 0.0
        return ShortArray(n) { i ->
            val k = i / n.toDouble()
            phase += 2 * PI * (220 + 520 * k) / RATE
            (sin(phase) * (1 - k) * minOf(1.0, i / 200.0) * 12000).toInt().toShort()
        }
    }

    fun playSound() {
        val data = samples()
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(data.size * 2).build()
                .also { it.write(data, 0, data.size); it.play() }
        }.getOrNull() ?: return
        Handler(Looper.getMainLooper()).postDelayed({ track.release() }, 600)
    }
}
