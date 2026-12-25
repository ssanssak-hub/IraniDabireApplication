package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.persianfontkeyboard.R

/** منطق و صدای پرش. */
internal object VrJump {
    const val SECONDS = 0.65f
    private const val HEIGHT = 0.8f
    private var pool: SoundPool? = null
    private var sound = 0

    fun height(t: Float): Float {
        val p = t / SECONDS
        return if (p <= 0f || p >= 1f) 0f else 4f * HEIGHT * p * (1f - p)
    }

    fun load(context: Context) {
        release()
        pool = SoundPool.Builder().setMaxStreams(2)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()).build()
            .also { sound = it.load(context, R.raw.vr_jump, 1) }
    }

    fun playSound() { pool?.play(sound, 1f, 1f, 1, 0, 1f) }

    fun release() { pool?.release(); pool = null }
}
