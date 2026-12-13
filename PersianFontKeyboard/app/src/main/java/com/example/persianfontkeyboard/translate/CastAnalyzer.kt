package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.Uri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.math.max

/** تحلیل صدای فیلم: تشخیص گوینده‌ها (مرد/زن/همین‌طور کاراکترها) از روی فایل یا بازهٔ زمانی. */
object CastAnalyzer {

    private fun esc(s: String) = s.replace("\"", "\\\"")

    /** ورودی قابل خواندن برای FFmpeg از مسیر، file://، content:// یا لینک. */
    fun ffInput(ctx: Context, ref: String): String? {
        if (ref.startsWith("content://")) return try { FFmpegKitConfig.getSafParameterForRead(ctx, Uri.parse(ref)) } catch (_: Throwable) { null }
        if (ref.startsWith("file://")) return Uri.parse(ref).path
        return ref
    }

    private fun readShorts(f: File): ShortArray {
        val b = f.readBytes()
        val out = ShortArray(b.size / 2)
        ByteBuffer.wrap(b, 0, out.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    /** نمایهٔ یک بازهٔ زمانی (مسدودکننده؛ روی نخ پس‌زمینه). */
    fun analyzeSegment(ctx: Context, ref: String, start: Double, end: Double): VoiceProfile? {
        val input = ffInput(ctx, ref) ?: return null
        val s = max(0.0, start - 0.05)
        val dur = (end - start).coerceIn(0.5, 20.0) + 0.1
        val tmp = File(ctx.cacheDir, "cast_seg_${System.nanoTime()}.pcm")
        try {
            val cmd = String.format(Locale.US, "-y -ss %.3f -t %.3f -i \"%s\" -vn -map 0:a:0? -ac 1 -ar 8000 -f s16le \"%s\"", s, dur, esc(input), tmp.absolutePath)
            val r = FFmpegKit.execute(cmd)
            if (!ReturnCode.isSuccess(r.returnCode) || tmp.length() < 4000) return null
            val pcm = readShorts(tmp)
            return CastDsp.analyze(pcm, 0, pcm.size)
        } catch (_: Throwable) {
            return null
        } finally {
            tmp.delete()
        }
    }

    /**
     * تحلیل کل فیلم: ۱) صدا به PCM ۸ کیلوهرتز ۲) بخش‌بندی گفتار با انرژی ۳) نمایه هر بخش و خوشه‌بندی گوینده‌ها.
     * مسدودکننده؛ روی نخ پس‌زمینه صدا بزنید. درصد پیشرفت به [onProgress] می‌رسد.
     */
    fun analyzeFile(ctx: Context, ref: String, durationSec: Double, onProgress: (Int) -> Unit, cancelled: () -> Boolean): CastRoster? {
        val input = ffInput(ctx, ref) ?: return null
        val tmp = File(ctx.cacheDir, "cast_full_${System.nanoTime()}.pcm")
        try {
            onProgress(0)
            val latch = CountDownLatch(1)
            var ok = false
            val cmd = "-y -i \"${esc(input)}\" -vn -map 0:a:0? -ac 1 -ar 8000 -f s16le \"${tmp.absolutePath}\""
            val session = FFmpegKit.executeAsync(cmd, { s ->
                ok = ReturnCode.isSuccess(s.returnCode) && tmp.length() > 16000
                latch.countDown()
            }, { }, { st ->
                if (durationSec > 1.0) onProgress(((st.time / 1000.0) / durationSec * 60).toInt().coerceIn(0, 60))
            })
            while (!latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (cancelled()) { FFmpegKit.cancel(session.sessionId); return null }
            }
            if (!ok || cancelled()) return null

            // گذر ۱: بلندی هر ۲۰ میلی‌ثانیه
            val chunkFrames = 500
            var db = FloatArray(1 shl 16)
            var n = 0
            RandomAccessFile(tmp, "r").use { raf ->
                val bytes = ByteArray(chunkFrames * CastDsp.VAD_HOP * 2)
                while (true) {
                    val r = raf.read(bytes)
                    if (r < CastDsp.VAD_HOP * 2) break
                    val sh = ShortArray(r / 2)
                    ByteBuffer.wrap(bytes, 0, sh.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(sh)
                    val part = CastDsp.frameDb(sh)
                    if (n + part.size > db.size) db = db.copyOf(max(db.size * 2, n + part.size))
                    System.arraycopy(part, 0, db, n, part.size)
                    n += part.size
                    if (cancelled()) return null
                }
            }
            val spans = CastDsp.speechSegments(db.copyOf(n))
            val roster = CastRoster()
            val limited = if (spans.size > 5000) spans.sortedByDescending { it.end - it.start }.take(5000).sortedBy { it.start } else spans
            RandomAccessFile(tmp, "r").use { raf ->
                for ((i, sp) in limited.withIndex()) {
                    if (cancelled()) return null
                    val a = (sp.start * CastDsp.RATE).toLong() * 2
                    val len = ((sp.end - sp.start) * CastDsp.RATE).toInt().coerceAtMost(CastDsp.RATE * 14) * 2
                    if (len < 1600) continue
                    val buf = ByteArray(len)
                    raf.seek(a)
                    val got = raf.read(buf)
                    if (got < 1600) continue
                    val sh = ShortArray(got / 2)
                    ByteBuffer.wrap(buf, 0, sh.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(sh)
                    val prof = CastDsp.analyze(sh, 0, sh.size, 16)
                    roster.assign(prof, sp.start, sp.end)
                    if (i % 20 == 0) onProgress(60 + (i * 40 / max(1, limited.size)))
                }
            }
            roster.finalizeCast()
            onProgress(100)
            return roster
        } catch (_: Throwable) {
            return null
        } finally {
            tmp.delete()
        }
    }
}

/** تحلیل خودکار صداها همین که دانلود فیلم تمام شد (در پس‌زمینه، با اولویت پایین، نه با بانری کم). */
object CastDownloadHook {
    private val bg = Executors.newSingleThreadExecutor { r ->
        Thread(r, "cast-download").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }

    fun onCompleted(ctx: Context, file: File) {
        val app = ctx.applicationContext
        if (!CastSettings.enabled(app) || !CastSettings.onDownload(app)) return
        bg.execute {
            try {
                if (!AheadPowerPolicy.allowed(app, wifiOnly = false, pauseOnLowBattery = true)) return@execute
                val key = CastStore.keyOfPath(file.absolutePath)
                if (CastStore.load(app, key) != null) return@execute
                val r = CastAnalyzer.analyzeFile(app, file.absolutePath, 0.0, { }, { false }) ?: return@execute
                CastStore.save(app, key, r)
            } catch (_: Throwable) {
            }
        }
    }
}
