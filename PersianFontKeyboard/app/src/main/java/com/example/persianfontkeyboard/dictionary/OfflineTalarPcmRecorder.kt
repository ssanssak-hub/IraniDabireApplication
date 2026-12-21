package com.example.persianfontkeyboard.dictionary

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.RandomAccessFile

/**
 * ضبط‌کنندهٔ PCM (۱۶ کیلوهرتز، تک‌کاناله) برای پنل میکروفون.
 *
 * فرق با MediaRecorder: صدا همین لحظه در دست برنامه است و می‌شود هم‌زمان به موتور تشخیص گفتار داد
 * (متن زنده)، و همان صدا پس از ضبط به AAC فشرده و به‌صورت وویس فرستاده می‌شود؛ پس «وویس + متن» از یک ضبط می‌آیند.
 * اگر AudioRecord راه نیفتد، [start] استثنا می‌اندازد و پنل به ضبط‌کنندهٔ قدیمی برمی‌گردد.
 */
class OfflineTalarPcmRecorder(private val ctx: Context) {

    companion object {
        const val RATE = 16_000
        private const val CHUNK = 1_600            // ۱۰۰ میلی‌ثانیه
        private const val MIN_MS = 500L

        /** PCM ← m4a (AAC). روی نخ پس‌زمینه صدا بزنید؛ در خطا null. */
        fun encodeToM4a(ctx: Context, pcm: ShortArray): File? {
            val app = ctx.applicationContext
            val wav = File(app.cacheDir, "talar_rec_${System.nanoTime()}.wav")
            val m4a = File(app.cacheDir, "talar_voice_${System.currentTimeMillis()}.m4a")
            try {
                writeWav(wav, pcm)
                val session = FFmpegKit.execute(
                    "-y -i \"${wav.absolutePath}\" -ac 1 -ar $RATE -c:a aac -b:a 32k \"${m4a.absolutePath}\""
                )
                if (ReturnCode.isSuccess(session.returnCode) && m4a.length() > 0) return m4a
            } catch (_: Throwable) {
            } finally {
                wav.delete()
            }
            m4a.delete()
            return null
        }

        private fun writeWav(f: File, pcm: ShortArray) {
            val dataLen = pcm.size * 2
            val buf = java.nio.ByteBuffer.allocate(44 + dataLen).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
            buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            buf.put("data".toByteArray()).putInt(dataLen)
            for (s in pcm) buf.putShort(s)
            RandomAccessFile(f, "rw").use { it.setLength(0); it.write(buf.array()) }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val chunks = ArrayList<ShortArray>()
    private var total = 0L
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var peak = 0
    private var listener: ((ShortArray) -> Unit)? = null

    /** سقف زمان وویس تالار رسید و ضبط خودکار متوقف شد (روی نخ اصلی). */
    var onAutoStop: (() -> Unit)? = null

    val isRecording: Boolean get() = running

    fun elapsedMs(): Long = synchronized(lock) { total * 1000L / RATE }

    /** بلندی لحظه‌ای صدا (۰ تا ۳۲۷۶۷). */
    fun level(): Int = peak

    @SuppressLint("MissingPermission")
    fun start() {
        cancel()
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw IllegalStateException("AudioRecord unsupported")
        val r = AudioRecord(
            MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(min, CHUNK * 2 * 4)
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            try { r.release() } catch (_: Throwable) { }
            throw IllegalStateException("AudioRecord not initialized")
        }
        try {
            r.startRecording()
        } catch (e: Throwable) {
            try { r.release() } catch (_: Throwable) { }
            throw IllegalStateException(e.message ?: "startRecording failed")
        }
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            try { r.release() } catch (_: Throwable) { }
            throw IllegalStateException("Microphone is busy")
        }
        synchronized(lock) { chunks.clear(); total = 0L }
        record = r
        running = true
        val maxSamples = OfflineTalarProtocol.MAX_VOICE_MS * RATE / 1000L
        val t = Thread({
            val buf = ShortArray(CHUNK)
            while (running) {
                val n = try { r.read(buf, 0, buf.size) } catch (_: Throwable) { -1 }
                if (n <= 0) {
                    if (n < 0) break
                    continue
                }
                val c = buf.copyOf(n)
                var pk = 0
                for (v in c) { val a = if (v < 0) -v.toInt() else v.toInt(); if (a > pk) pk = a }
                peak = pk
                var reached = false
                synchronized(lock) {
                    chunks.add(c)
                    total += n
                    listener?.invoke(c)
                    reached = total >= maxSamples
                }
                if (reached) {
                    running = false
                    main.post { onAutoStop?.invoke() }
                }
            }
        }, "talar-pcm-rec")
        thread = t
        t.start()
    }

    /**
     * شنونده را وصل می‌کند و هرچه تا حالا ضبط شده را پشت‌سرهم و به ترتیب به آن می‌دهد؛ سپس صدای تازه هم می‌رسد.
     * (برای وقتی که کاربر وسط ضبط «فقط وویس» را به «متن» عوض می‌کند.) [l] روی نخ ضبط صدا زده می‌شود و باید سبک باشد.
     */
    fun attach(l: (ShortArray) -> Unit) {
        synchronized(lock) {
            for (c in chunks) l(c)
            listener = l
        }
    }

    fun detach() {
        synchronized(lock) { listener = null }
    }

    /** پایان ضبط؛ همهٔ نمونه‌ها را برمی‌گرداند. اگر خیلی کوتاه بود null. */
    fun stop(): ShortArray? {
        running = false
        try { thread?.join(800) } catch (_: InterruptedException) { }
        thread = null
        val r = record
        record = null
        try { r?.stop() } catch (_: Throwable) { }
        try { r?.release() } catch (_: Throwable) { }
        return synchronized(lock) {
            listener = null
            val ms = total * 1000L / RATE
            val out: ShortArray? = if (ms < MIN_MS) {
                null
            } else {
                val a = ShortArray(total.toInt())
                var o = 0
                for (c in chunks) { System.arraycopy(c, 0, a, o, c.size); o += c.size }
                a
            }
            chunks.clear()
            total = 0
            out
        }
    }

    fun cancel() {
        running = false
        try { thread?.join(500) } catch (_: InterruptedException) { }
        thread = null
        val r = record
        record = null
        try { r?.stop() } catch (_: Throwable) { }
        try { r?.release() } catch (_: Throwable) { }
        synchronized(lock) { listener = null; chunks.clear(); total = 0 }
    }
}
