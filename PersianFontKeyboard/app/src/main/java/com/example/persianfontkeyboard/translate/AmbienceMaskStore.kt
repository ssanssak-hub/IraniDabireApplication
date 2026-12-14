package com.example.persianfontkeyboard.translate

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/**
 * ذخیره‌گاه ماسک «گفتار/محیط» یک فیلم.
 *
 * همهٔ ماسک در حافظه نگه داشته می‌شود (حدود ۴۱ بایت برای هر ۱۶ میلی‌ثانیه؛ یعنی کمتر از ۲۰ مگابایت برای فیلم دو ساعته)
 * تا نخ پخش صدا هرگز مجبور به خواندن از دیسک نشود. همان داده در یک فایل پراکنده (sparse) هم نوشته می‌شود
 * تا دفعهٔ بعد که همان فیلم با همان مدل باز شد، پردازش از همان‌جا ادامه یابد.
 *
 * قاب‌های ساخته‌نشده بایت «معتبر» صفر دارند (جای خالی فایل پراکنده هم صفر است).
 * نوشتن فقط از یک نخ و خواندن از هر نخ دیگری ایمن است.
 */
class AmbienceMaskStore(private val file: File?) : AmbienceGainSource {

    private val rec = AmbienceBands.REC
    private val pages = ConcurrentHashMap<Int, ByteArray>()
    private val ioLock = Any()
    private var raf: RandomAccessFile? = null

    /** شمارندهٔ نسخه برای دیده‌شدن نوشته‌های نخ ساخت در نخ پخش. */
    @Volatile private var version = 0

    /** تعداد قاب‌های معتبر. */
    @Volatile var validFrames = 0
        private set

    /** بزرگ‌ترین شمارهٔ قابی که معتبر است (یا -1). */
    @Volatile var lastFrame = -1
        private set

    companion object {
        const val PAGE_FRAMES = 1024
        private const val HEADER = 16
        private val MAGIC = byteArrayOf('D'.code.toByte(), 'S'.code.toByte(), 'M'.code.toByte(), '1'.code.toByte())
        const val FRAMES_PER_SEC = AmbienceBands.RATE.toDouble() / AmbienceBands.HOP

        /** زمان (ثانیه) مرکز قاب k. */
        fun frameCenterSec(k: Int): Double = (k.toDouble() * AmbienceBands.HOP + AmbienceBands.FFT / 2.0) / AmbienceBands.RATE

        /** نخستین قابی که مرکزش در زمان [sec] یا پس از آن است. */
        fun frameAtSec(sec: Double): Int = Math.max(0, Math.ceil((sec * AmbienceBands.RATE - AmbienceBands.FFT / 2.0) / AmbienceBands.HOP).toInt())
    }

    private fun page(p: Int, create: Boolean): ByteArray? {
        val got = pages[p]
        if (got != null || !create) return got
        return pages.computeIfAbsent(p) { ByteArray(PAGE_FRAMES * rec) }
    }

    /** خواندن فایل ذخیره‌شدهٔ قبلی (روی نخ پس‌زمینه). فایل نامعتبر نادیده گرفته می‌شود. */
    fun load() {
        val f = file ?: return
        if (!f.isFile || f.length() <= HEADER) return
        try {
            java.io.RandomAccessFile(f, "r").use { r ->
                val head = ByteArray(HEADER)
                r.readFully(head)
                for (i in 0 until 4) if (head[i] != MAGIC[i]) return
                if ((head[4].toInt() and 255) != AmbienceBands.BANDS) return
                val total = ((r.length() - HEADER) / rec).toInt()
                val buf = ByteArray(PAGE_FRAMES * rec)
                var frame = 0
                var valid = 0
                var last = -1
                while (frame < total) {
                    val n = Math.min(PAGE_FRAMES, total - frame)
                    r.seek(HEADER.toLong() + frame.toLong() * rec)
                    r.readFully(buf, 0, n * rec)
                    var any = false
                    for (i in 0 until n) {
                        if (buf[i * rec].toInt() == 1) {
                            any = true
                            valid++
                            last = frame + i
                        }
                    }
                    if (any) System.arraycopy(buf, 0, page(frame / PAGE_FRAMES, true)!!, 0, n * rec)
                    frame += n
                }
                validFrames = valid
                lastFrame = last
                version++
            }
        } catch (_: Throwable) {
            pages.clear()
            validFrames = 0
            lastFrame = -1
        }
    }

    /** افزودن [count] قاب پشت‌سرهم از قاب [first] (داده: count×REC بایت، بایت اول هر قاب = ۱). */
    fun put(first: Int, count: Int, data: ByteArray) {
        if (first < 0 || count <= 0 || data.size < count * rec) return
        var added = 0
        for (i in 0 until count) {
            val k = first + i
            val pg = page(k / PAGE_FRAMES, true)!!
            val off = (k % PAGE_FRAMES) * rec
            if (pg[off].toInt() != 1) added++
            // اول بهره‌ها، بعد بایت «معتبر» تا خواننده هرگز نیمه‌نوشته نبیند
            System.arraycopy(data, i * rec + 1, pg, off + 1, rec - 1)
            pg[off] = 1
        }
        validFrames += added
        if (first + count - 1 > lastFrame) lastFrame = first + count - 1
        version++
        persist(first, count, data)
    }

    private fun persist(first: Int, count: Int, data: ByteArray) {
        val f = file ?: return
        synchronized(ioLock) {
            try {
                var r = raf
                if (r == null) {
                    f.parentFile?.mkdirs()
                    val fresh = !f.isFile || f.length() < HEADER
                    r = RandomAccessFile(f, "rw")
                    if (fresh) {
                        r.setLength(0)
                        val head = ByteArray(HEADER)
                        System.arraycopy(MAGIC, 0, head, 0, 4)
                        head[4] = AmbienceBands.BANDS.toByte()
                        r.write(head)
                    }
                    raf = r
                }
                r.seek(HEADER.toLong() + first.toLong() * rec)
                r.write(data, 0, count * rec)
            } catch (_: IOException) {
                try { raf?.close() } catch (_: Throwable) {}
                raf = null
            }
        }
    }

    fun isValid(frame: Int): Boolean {
        if (frame < 0) return false
        val pg = pages[frame / PAGE_FRAMES] ?: return false
        return pg[(frame % PAGE_FRAMES) * rec].toInt() == 1
    }

    /**
     * چند ثانیهٔ پشت‌سرهم، از زمان [sec] به بعد، ماسک آماده است (حداکثر [maxSec]).
     * برای نمایش پیشرفتِ آماده‌سازی و پیدا کردن جای ازسرگیری.
     */
    fun coveredSeconds(sec: Double, maxSec: Double): Double {
        val start = frameAtSec(sec)
        val limit = Math.min((maxSec * FRAMES_PER_SEC).toInt() + 1, 1_000_000)
        var n = 0
        while (n < limit && isValid(start + n)) n++
        return n / FRAMES_PER_SEC
    }

    /** آیا برای این لحظه ماسک داریم؟ */
    fun hasAt(sec: Double): Boolean = isValid(frameAtSec(sec))

    override fun bandGains(timeSec: Double, out: FloatArray): Boolean {
        @Suppress("UNUSED_VARIABLE") val v = version
        val pos = timeSec * FRAMES_PER_SEC - (AmbienceBands.FFT / 2.0) / AmbienceBands.HOP
        if (pos < -1.0) return false
        val k0 = floor(pos).toInt()
        val frac = (pos - k0).toFloat()
        val a = frameOffset(k0)
        val b = frameOffset(k0 + 1)
        if (a == null && b == null) return false
        for (i in 0 until AmbienceBands.BANDS) {
            val ga = if (a != null) (a.first[a.second + 1 + i].toInt() and 255) / 255f else -1f
            val gb = if (b != null) (b.first[b.second + 1 + i].toInt() and 255) / 255f else -1f
            out[i] = when {
                ga < 0f -> gb
                gb < 0f -> ga
                else -> ga + (gb - ga) * frac
            }
        }
        return true
    }

    private fun frameOffset(k: Int): Pair<ByteArray, Int>? {
        if (k < 0) return null
        val pg = pages[k / PAGE_FRAMES] ?: return null
        val off = (k % PAGE_FRAMES) * rec
        return if (pg[off].toInt() == 1) pg to off else null
    }

    fun close() {
        synchronized(ioLock) {
            try { raf?.close() } catch (_: Throwable) {}
            raf = null
        }
    }

    fun deleteFile() {
        close()
        try { file?.delete() } catch (_: Throwable) {}
    }
}
