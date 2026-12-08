package com.example.persianfontkeyboard.wordgame.puzzle

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** رویدادهای جورچین که صدا، لرزش و جلوه دارند. */
enum class PuzzleEvent {
    /** برداشتن تکه (شروع کشیدن) */
    PICK,
    /** انتخاب تکه با لمس */
    SELECT,
    /** گذاشتن تکه (جابه‌جایی عادی) */
    DROP,
    /** چسبیدن تکه به جای درست */
    SNAP,
    /** تکهٔ درست از جایش دور شد، یا جابه‌جایی بی‌نتیجه */
    WRONG,
    /** کامل‌شدن جورچین */
    WIN,
    /** کلیک دکمه‌های کمکی */
    TICK
}

/**
 * صدای جورچین. هیچ فایل صوتی همراه برنامه نیست: صداها هنگام نخستین اجرا با سنتز موج ساخته، در حافظهٔ موقت
 * ذخیره و با SoundPool (کم‌تأخیر و چندصدایی) پخش می‌شوند.
 */
class PuzzleSounds(context: Context) {
    private val app = context.applicationContext
    private val pool: SoundPool
    private val ids = ConcurrentHashMap<PuzzleEvent, Int>()
    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val rnd = java.util.Random()

    @Volatile
    var enabled = true

    @Volatile
    private var released = false

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build()
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
        Thread {
            try {
                load()
            } catch (e: Exception) {
                // بدون صدا ادامه می‌دهیم
            }
        }.start()
    }

    private fun load() {
        val dir = File(app.cacheDir, "puzzle_sfx").apply { mkdirs() }
        for (ev in PuzzleEvent.values()) {
            if (released) return
            val f = File(dir, ev.name.lowercase() + "_v1.wav")
            if (!f.exists() || f.length() < 100L) writeWav(f, synth(ev))
            if (released) return
            ids[ev] = pool.load(f.path, 1)
        }
    }

    fun play(ev: PuzzleEvent) {
        if (!enabled || released) return
        val id = ids[ev] ?: return
        if (!ready.contains(id)) return
        val vol = when (ev) {
            PuzzleEvent.WRONG -> 0.55f
            PuzzleEvent.PICK, PuzzleEvent.SELECT, PuzzleEvent.TICK -> 0.7f
            else -> 1f
        }
        val rate = if (ev == PuzzleEvent.DROP || ev == PuzzleEvent.PICK) 0.94f + rnd.nextFloat() * 0.12f else 1f
        try {
            pool.play(id, vol, vol, 1, 0, rate)
        } catch (e: Exception) {
        }
    }

    fun release() {
        released = true
        try {
            pool.release()
        } catch (e: Exception) {
        }
    }

    // ───────── سنتز صدا ─────────

    private fun synth(ev: PuzzleEvent): FloatArray = when (ev) {
        PuzzleEvent.PICK -> tone(900f, 50, 0.5f, 55f)
        PuzzleEvent.SELECT -> tone(1100f, 45, 0.45f, 60f)
        PuzzleEvent.TICK -> tone(1400f, 30, 0.4f, 90f)
        PuzzleEvent.DROP -> tone(260f, 120, 0.9f, 26f, 0.35f, 140f)
        PuzzleEvent.SNAP -> mix(
            0 to tone(660f, 110, 0.7f, 20f, 0.25f),
            60 to tone(990f, 190, 0.7f, 15f, 0.3f)
        )
        PuzzleEvent.WRONG -> tone(180f, 190, 0.55f, 13f, 0.9f, 105f)
        PuzzleEvent.WIN -> mix(
            0 to tone(523.25f, 260, 0.6f, 9f, 0.3f),
            115 to tone(659.25f, 260, 0.6f, 9f, 0.3f),
            230 to tone(783.99f, 260, 0.6f, 9f, 0.3f),
            345 to tone(1046.5f, 560, 0.6f, 6f, 0.3f)
        )
    }

    private fun tone(f0: Float, ms: Int, vol: Float, decay: Float, h2: Float = 0f, f1: Float = f0): FloatArray {
        val n = SR * ms / 1000
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SR
            val f = f0 + (f1 - f0) * i / n
            ph += 2.0 * PI * f / SR
            val atk = minOf(1f, i / (SR * 0.004f))
            val env = exp(-decay * t) * atk
            out[i] = ((sin(ph) + h2 * sin(2.0 * ph)) / (1f + h2) * env * vol).toFloat()
        }
        return out
    }

    private fun mix(vararg parts: Pair<Int, FloatArray>): FloatArray {
        var len = 0
        for ((off, a) in parts) len = maxOf(len, SR * off / 1000 + a.size)
        val out = FloatArray(len)
        for ((off, a) in parts) {
            val o = SR * off / 1000
            for (i in a.indices) out[o + i] += a[i]
        }
        var peak = 1f
        for (v in out) peak = maxOf(peak, abs(v))
        if (peak > 1f) for (i in out.indices) out[i] /= peak
        return out
    }

    private fun writeWav(f: File, data: FloatArray) {
        val fade = SR / 200   // ۵ میلی‌ثانیه محو پایانی برای جلوگیری از «تق»
        val pcm = ByteArray(data.size * 2)
        for (i in data.indices) {
            var s = data[i].coerceIn(-1f, 1f)
            val left = data.size - 1 - i
            if (left < fade) s *= left.toFloat() / fade
            val v = (s * 32767f * 0.9f).toInt()
            pcm[2 * i] = (v and 0xFF).toByte()
            pcm[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val h = ByteArray(44)
        fun w32(o: Int, v: Int) {
            h[o] = (v and 255).toByte()
            h[o + 1] = ((v shr 8) and 255).toByte()
            h[o + 2] = ((v shr 16) and 255).toByte()
            h[o + 3] = ((v shr 24) and 255).toByte()
        }
        fun w16(o: Int, v: Int) {
            h[o] = (v and 255).toByte()
            h[o + 1] = ((v shr 8) and 255).toByte()
        }
        "RIFF".toByteArray().copyInto(h, 0)
        w32(4, 36 + pcm.size)
        "WAVE".toByteArray().copyInto(h, 8)
        "fmt ".toByteArray().copyInto(h, 12)
        w32(16, 16)
        w16(20, 1)          // PCM
        w16(22, 1)          // تک‌کاناله
        w32(24, SR)
        w32(28, SR * 2)
        w16(32, 2)
        w16(34, 16)
        "data".toByteArray().copyInto(h, 36)
        w32(40, pcm.size)
        FileOutputStream(f).use {
            it.write(h)
            it.write(pcm)
        }
    }

    private companion object {
        const val SR = 22050
    }
}
