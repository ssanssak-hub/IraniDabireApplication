package com.example.persianfontkeyboard.mediatext

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * ساخت «فایل صوتی دوبله» از ترجمهٔ فیلم: هر جملهٔ ترجمه‌شده با «موتور گفتار» فرهنگ واژگان خوانده می‌شود و سر زمان
 * گفتار اصلی خودش روی یک خط زمان می‌نشیند (جمله‌ای که از بازه بلندتر باشد تا ۱٫۵× تندتر خوانده می‌شود و روی بعدی نمی‌افتد).
 * خروجی یک WAV هم‌طول فیلم است که می‌شود ذخیره یا روی فیلم گذاشت.
 * [start] از نخ اصلی صدا زده می‌شود؛ کار در نخ پس‌زمینه انجام می‌شود و [onDone] روی نخ اصلی می‌آید.
 */
class DubRenderer(private val ctx: Context) {

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false
    @Volatile var running = false
        private set
    private var helper: AudioHelper? = null

    fun cancel() {
        cancelled = true
        try { helper?.stop() } catch (_: Throwable) { }
    }

    fun start(
        cues: List<TLine>,
        lang: String,
        onProgress: (done: Int, total: Int) -> Unit,
        onDone: (File?, String?) -> Unit
    ) {
        val lines = cues.filter { !it.translated.isNullOrBlank() }.sortedBy { it.start }
        if (lines.isEmpty()) {
            onDone(null, AppLang.t("ترجمه‌ای برای دوبله نیست", "There's no translation to dub"))
            return
        }
        cancelled = false
        running = true
        val h = AudioHelper(ctx).also { helper = it }
        val dir = File(ctx.cacheDir, "live_dub_render").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 6L * 3600 * 1000) it.deleteRecursively() }
        val job = File(dir, "job_${System.currentTimeMillis()}").apply { mkdirs() }

        fun finish(f: File?, err: String?) {
            running = false
            main.post {
                try { h.release() } catch (_: Throwable) { }
                helper = null
                onDone(f, err)
            }
        }

        Thread {
            try {
                val clips = ArrayList<File?>()
                for ((i, l) in lines.withIndex()) {
                    if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return@Thread }
                    main.post { onProgress(i, lines.size) }
                    val f = File(job, "c_$i.wav")
                    val latch = CountDownLatch(1)
                    var ok = false
                    val text = l.translated!!.replace('\n', ' ').replace('♪', ' ').trim()
                    main.post {
                        try {
                            h.synthesizeToFile(SpeechSettings.Plan(text, lang, lang == "fa"), f, false) { r, _ -> ok = r; latch.countDown() }
                        } catch (_: Throwable) { latch.countDown() }
                    }
                    if (!latch.await(120, TimeUnit.SECONDS)) ok = false
                    clips.add(if (ok && f.isFile && f.length() > 100) f else null)
                }
                if (clips.all { it == null }) { finish(null, AppLang.t("موتور گفتار هیچ جمله‌ای نساخت؛ تنظیمات «موتور گفتار» را بررسی کنید.", "The speech engine produced nothing; check the Speech engine settings.")); return@Thread }
                main.post { onProgress(lines.size, lines.size) }

                // قالب هدف از نخستین تکهٔ درست؛ تکه‌های ناهمخوان با FFmpeg به همان قالب برمی‌گردند
                val first = clips.firstNotNullOf { it }.let { WavTools.readInfo(it) }
                val rate = first?.rate ?: 24000
                val block = 2
                val durs = DoubleArray(lines.size) { i -> clips[i]?.let { WavTools.readInfo(it)?.seconds ?: probeSeconds(it) } ?: 0.0 }
                val placed = DubMath.place(DoubleArray(lines.size) { lines[it].start }, durs)

                val pcm = File(job, "timeline.pcm")
                var written = 0L
                pcm.outputStream().buffered().use { os ->
                    val zero = ByteArray(64 * 1024)
                    fun silence(samples: Long) {
                        var left = samples * block
                        while (left > 0) { val n = minOf(left, zero.size.toLong()).toInt(); os.write(zero, 0, n); left -= n }
                        written += samples
                    }
                    for (i in lines.indices) {
                        if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return@Thread }
                        val c = clips[i] ?: continue
                        val pos = Math.round(placed[i].start * rate)
                        if (pos > written) silence(pos - written)
                        var src = c
                        val info = WavTools.readInfo(c)
                        val tempo = placed[i].tempo
                        if (info == null || info.rate != rate || info.channels != 1 || info.bits != 16 || tempo > 1.001) {
                            val o = File(job, "n_$i.wav")
                            val af = if (tempo > 1.001) "-af atempo=${String.format(java.util.Locale.US, "%.3f", tempo)} " else ""
                            val r = FFmpegKit.execute("-y -i \"${c.absolutePath}\" $af-ar $rate -ac 1 -c:a pcm_s16le \"${o.absolutePath}\"")
                            if (!ReturnCode.isSuccess(r.returnCode) || !o.isFile) continue
                            src = o
                        }
                        val si = WavTools.readInfo(src) ?: continue
                        RandomAccessFile(src, "r").use { raf ->
                            raf.seek(si.dataOffset)
                            val buf = ByteArray(64 * 1024)
                            var left = si.dataLength
                            while (left > 0) {
                                val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                                if (n < 0) break
                                os.write(buf, 0, n)
                                left -= n
                            }
                            written += (si.dataLength - left) / block
                        }
                    }
                }
                val out = File(job, "dub.wav")
                out.outputStream().buffered().use { os ->
                    os.write(WavTools.header(1, rate, 16, written * block))
                    pcm.inputStream().use { it.copyTo(os) }
                }
                pcm.delete()
                finish(out, null)
            } catch (t: Throwable) {
                finish(null, t.message ?: t.javaClass.simpleName)
            }
        }.start()
    }

    private fun probeSeconds(f: File): Double = try {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            (r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
        } finally { r.release() }
    } catch (_: Throwable) { 0.0 }
}
