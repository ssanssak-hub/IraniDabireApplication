package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * متن زندهٔ یک وویس یا موسیقی هم‌زمان با پخش (برای «کپشن زنده» زیر فایل).
 *
 * صدا یک بار با FFmpeg به PCM ‏۱۶kHz تبدیل می‌شود و به همان تشخیص‌گر جریانیِ ضبط ([OfflineTalarLiveStt]) داده می‌شود؛
 * خوراندن به جایگاه پخش ([TalarAudio]) گره خورده است، پس متن تقریباً هم‌زمان با آنچه شنیده می‌شود پیش می‌رود.
 * اگر پخش متوقف شد یا کاربر کشید جلو، بقیهٔ فایل بی‌صدا و سریع خوانده می‌شود تا متن کامل شود.
 *
 * @param onChange متن عوض شد (نخ اصلی)
 * @param onFinished متن کامل شد؛ رشتهٔ خالی = چیزی شناخته نشد (نخ اصلی)
 * @param onFail شروع نشد یا شکست خورد (نخ اصلی)
 */
class OfflineTalarAudioLive(
    private val ctx: Context,
    private val file: File,
    private val fid: String,
    private val speechCode: String,
    private val onChange: () -> Unit,
    private val onFinished: (String) -> Unit,
    private val onFail: (String) -> Unit
) {
    private companion object {
        const val RATE = 16_000
        const val CHUNK = 1_600                  // ۱۰۰ میلی‌ثانیه
        const val LOOKAHEAD_SAMPLES = 4_800L     // ۳۰۰ میلی‌ثانیه جلوتر از جایگاه پخش
        const val MAX_PENDING = 40
    }

    @Volatile private var cancelled = false
    private var stt: OfflineTalarLiveStt? = null
    private var pcm: File? = null

    /** متن فعلی (نهایی + نیمه‌کاره) برای نمایش. */
    val buffer: LiveTextBuffer? get() = stt?.buffer

    /** false = هیچ موتور زنده‌ای نصب نیست (صدا زننده به روش فایل برمی‌گردد). */
    fun start(): Boolean {
        val s = OfflineTalarLiveStt.open(ctx, speechCode) ?: return false
        stt = s
        s.onChange = { if (!cancelled) onChange() }
        s.onError = { msg -> if (!cancelled) { cancel(); onFail(msg) } }
        // نخ جدا: خوراندن هم‌زمان با پخش دقیقه‌ها طول می‌کشد و نباید صف کارهای دیگر («تبدیل صدا به متن» و …) را ببندد
        Thread({ run(s) }, "talar-audio-live").apply { isDaemon = true }.start()
        return true
    }

    fun cancel() {
        cancelled = true
        try { stt?.cancel() } catch (_: Throwable) { }
        pcm?.delete()
    }

    private fun fail(msg: String) {
        if (cancelled) return
        cancel()
        android.os.Handler(android.os.Looper.getMainLooper()).post { onFail(msg) }
    }

    private fun run(s: OfflineTalarLiveStt) {
        val out = File(ctx.cacheDir, "talar_live_${System.nanoTime()}.pcm")
        pcm = out
        try {
            val session = FFmpegKit.execute("-y -i \"${file.absolutePath}\" -vn -ac 1 -ar $RATE -f s16le \"${out.absolutePath}\"")
            if (cancelled) return
            if (!ReturnCode.isSuccess(session.returnCode) || out.length() < CHUNK * 2L) {
                fail(AppLang.t("خواندن صدای این فایل ممکن نشد.", "Couldn't read this file's audio."))
                return
            }
            feedLoop(s, out)
        } catch (t: Throwable) {
            fail(t.message ?: AppLang.t("خواندن صدا ناموفق بود.", "Reading the audio failed."))
        } finally {
            out.delete()
        }
    }

    private fun feedLoop(s: OfflineTalarLiveStt, f: File) {
        val totalSamples = f.length() / 2
        val bytes = ByteArray(CHUNK * 2)
        var cursor = 0L
        RandomAccessFile(f, "r").use { raf ->
            while (!cancelled && cursor < totalSamples) {
                // صف تشخیص‌گر پر است: کمی صبر (حافظه پر نشود)
                if (s.pendingChunks() > MAX_PENDING) { sleep(25); continue }
                val synced = TalarAudio.fid == fid && TalarAudio.playing
                if (synced) {
                    val target = TalarAudio.position().toLong() * (RATE / 1000) + LOOKAHEAD_SAMPLES
                    if (cursor >= target) { sleep(40); continue }
                } else {
                    sleep(2)
                }
                raf.seek(cursor * 2)
                val want = minOf(bytes.size.toLong(), (totalSamples - cursor) * 2).toInt()
                val n = raf.read(bytes, 0, want)
                if (n <= 1) break
                val shorts = ShortArray(n / 2)
                ByteBuffer.wrap(bytes, 0, n - (n % 2)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                s.feed(shorts)
                cursor += shorts.size
            }
        }
        if (cancelled) return
        s.finish { if (!cancelled) onFinished(s.buffer.text()) }
    }

    private fun sleep(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) { cancelled = true }
    }
}
