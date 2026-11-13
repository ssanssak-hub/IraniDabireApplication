package com.example.persianfontkeyboard

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.min

/**
 * استخراج صدای فیلم به PCM تک‌کاناله ۱۶ کیلوهرتزی (۱۶ بیتی) برای موتورهای تشخیص گفتار،
 * و خواندن تکه‌تکهٔ آن بدون بارکردن همهٔ صدا در حافظه.
 */
object AudioExtractor {
    const val SAMPLE_RATE = 16000

    class ExtractException(message: String) : Exception(message)

    /** شناسهٔ جلسهٔ FFmpeg که همین الان صدا را استخراج می‌کند (برای لغوِ فقط همین کار). */
    @Volatile
    private var currentSessionId: Long? = null

    /**
     * استخراج صدای جاری را لغو می‌کند. قبلاً از FFmpegKit.cancel() بدون پارامتر استفاده می‌شد که
     * پردازش‌های دیگر (مثلاً ساخت فیلمِ در جریان) را هم متوقف می‌کرد.
     */
    fun cancel() {
        currentSessionId?.let {
            try {
                FFmpegKit.cancel(it)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * صدا را در [out] می‌نویسد (s16le). cleanup=true فیلتر پاک‌سازی (حذف صدای خیلی بم/زیر و یکنواخت‌کردن بلندی) می‌افزاید.
     * همگام اجرا می‌شود؛ برای لغو از FFmpegKit.cancel() استفاده کنید.
     */
    fun extract(video: String, out: File, cleanup: Boolean) {
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        val filter = if (cleanup) "-af \"highpass=f=70,lowpass=f=7600,dynaudnorm=f=200:g=11\" " else ""
        val input = video.replace("\"", "\\\"")
        val output = out.absolutePath.replace("\"", "\\\"")
        val latch = java.util.concurrent.CountDownLatch(1)
        val session = FFmpegKit.executeAsync("-y -i \"$input\" -vn -sn -dn -ac 1 -ar $SAMPLE_RATE $filter-f s16le \"$output\"") { latch.countDown() }
        currentSessionId = session.sessionId
        try {
            latch.await()
        } finally {
            currentSessionId = null
        }
        val rc = session.returnCode
        if (ReturnCode.isCancel(rc)) throw ExtractException(AppLang.t("لغو شد", "Canceled"))
        if (!ReturnCode.isSuccess(rc) || !out.exists() || out.length() < 3200) {
            out.delete()
            throw ExtractException(AppLang.t("از این فیلم صدایی استخراج نشد (فیلم صدا ندارد یا قالبش پشتیبانی نمی‌شود)", "No audio was extracted from this video (it has no sound or its format isn't supported)"))
        }
    }

    /** خواندن نمونه‌های PCM از فایل، با دسترسی تصادفی. */
    class PcmReader(private val file: File) : java.io.Closeable {
        private val raf = RandomAccessFile(file, "r")
        val totalSamples: Long = file.length() / 2

        fun readShorts(start: Long, count: Int): ShortArray {
            val n = min(count.toLong(), totalSamples - start).toInt().coerceAtLeast(0)
            val bytes = ByteArray(n * 2)
            raf.seek(start * 2)
            raf.readFully(bytes)
            val out = ShortArray(n)
            for (i in 0 until n) {
                out[i] = ((bytes[2 * i + 1].toInt() shl 8) or (bytes[2 * i].toInt() and 0xFF)).toShort()
            }
            return out
        }

        fun readFloats(start: Long, count: Int): FloatArray {
            val s = readShorts(start, count)
            val f = FloatArray(s.size)
            for (i in s.indices) f[i] = s[i] / 32768f
            return f
        }

        /**
         * نقطهٔ برش در بازهٔ [windowStart, windowEnd): قاب ۵۰ میلی‌ثانیه‌ای با کم‌ترین انرژی،
         * تا برش میان یک واژه نیفتد.
         */
        fun quietestPoint(windowStart: Long, windowEnd: Long): Long {
            val start = windowStart.coerceIn(0L, totalSamples)
            val end = windowEnd.coerceIn(start, totalSamples)
            if (end - start < 1600) return end
            val shorts = readShorts(start, (end - start).toInt())
            val frame = 800
            var bestIndex = 0
            var bestEnergy = Double.MAX_VALUE
            var i = 0
            while (i + frame <= shorts.size) {
                var e = 0.0
                for (k in i until i + frame) {
                    val v = shorts[k].toDouble()
                    e += v * v
                }
                if (e < bestEnergy) {
                    bestEnergy = e
                    bestIndex = i
                }
                i += frame
            }
            return start + bestIndex + frame / 2
        }

        override fun close() {
            try {
                raf.close()
            } catch (_: Exception) {
            }
        }
    }
}
