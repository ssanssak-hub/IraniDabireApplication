package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

/** ضبط‌کنندهٔ ساده و سبک (AAC تک‌کاناله، حداکثر ۱۵ ثانیه) برای تلفظ واژه. */
class VoiceRecorder(private val ctx: Context) {

    companion object {
        const val MAX_MS = 15_000

        /** آستانهٔ «گفتار» از روی آرام‌ترین سطح شنیده‌شده؛ در اتاق ساکت حساس‌تر و در محیط شلوغ سخت‌گیرتر. */
        fun speechThreshold(noiseFloor: Int): Int = (noiseFloor.coerceIn(500, 2000)) * 3
    }

    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    /** وقتی ضبط به سقف زمان رسید و خودکار متوقف شد (روی نخ اصلی). */
    var onAutoStop: (() -> Unit)? = null

    val isRecording: Boolean get() = rec != null

    fun elapsedMs(): Long = if (rec == null) 0L else SystemClock.elapsedRealtime() - startedAt

    @Suppress("DEPRECATION")
    fun start() {
        cancel()
        val f = AudioStore.tempFile(ctx, "m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(48000)
            r.setMaxDuration(MAX_MS)
            r.setOutputFile(f.absolutePath)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onAutoStop?.invoke()
            }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            try { r.release() } catch (_: Exception) { }
            f.delete()
            throw e
        }
        rec = r
        file = f
        startedAt = SystemClock.elapsedRealtime()
    }

    /** ضبط را تمام می‌کند. فایل را برمی‌گرداند؛ اگر خیلی کوتاه بود یا خطا شد، null. */
    fun stop(): File? {
        val r = rec ?: return null
        rec = null
        val f = file
        file = null
        val tooShort = SystemClock.elapsedRealtime() - startedAt < 400
        try {
            r.stop()
        } catch (e: RuntimeException) {
            try { r.release() } catch (_: Exception) { }
            f?.delete()
            return null
        }
        try { r.release() } catch (_: Exception) { }
        if (tooShort) {
            f?.delete()
            return null
        }
        return f
    }

    /** بلندی صدا از آخرین پرسش (۰ تا ۳۲۷۶۷)؛ برای نمایشگر سطح صدا و پایان خودکار ضبط. */
    fun level(): Int = try { rec?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }

    /** ضبط جاری را بدون ذخیره رها می‌کند. */
    fun cancel() {
        val r = rec ?: return
        rec = null
        try { r.stop() } catch (_: Exception) { }
        try { r.release() } catch (_: Exception) { }
        file?.delete()
        file = null
    }
}
