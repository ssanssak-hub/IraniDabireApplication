package com.example.persianfontkeyboard.mediatext

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import com.example.persianfontkeyboard.translate.CastPlanner
import com.example.persianfontkeyboard.translate.CastRoster
import com.example.persianfontkeyboard.translate.CastSettings
import com.example.persianfontkeyboard.translate.CastWav
import com.example.persianfontkeyboard.translate.DubSyncMath
import com.example.persianfontkeyboard.translate.SyncReport
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * نسخهٔ گوینده‌آگاه و همگام‌تر از [DubRenderer]:
 *  • هر جمله با صدای مرد/زن و افکت همان گوینده خوانده می‌شود؛
 *  • سکوت ابتدا/انتهای هر جمله بریده می‌شود تا اولین هجای صدا روی آغاز گفتار اصلی بنشیند
 *    (آغاز گفتار در صورت وجود تحلیل صدا، به نزدیک‌ترین شروع واقعی گفتار چسبانده می‌شود)؛
 *  • اگر صدا از بازه بلندتر باشد ابتدا با سرعت خواندن بیشترِ خود موتور دوباره ساخته می‌شود،
 *    بعد با atempo کمی تندتر تا در بازه بنشیند؛
 *  • در پایان گزارش همگامی ([report]) ساخته می‌شود.
 * همان نشانی start/cancel مثل [DubRenderer] تا جایگزینی کم‌هزینه باشد.
 */
class CastDubRenderer(private val ctx: Context, private val roster: CastRoster?) {

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false
    @Volatile var running = false
        private set
    @Volatile var report: SyncReport? = null
        private set
    private var helper: AudioHelper? = null

    fun cancel() {
        cancelled = true
        try { helper?.stop() } catch (_: Throwable) { }
    }

    private class Clip(val file: File, val lead: Double, val speech: Double, val tempo: Double, val overflow: Boolean, val refit: Boolean)

    private fun synth(h: AudioHelper, plan: SpeechSettings.Plan, out: File): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        main.post {
            try { h.synthesizeToFile(plan, out, false) { r, _ -> ok = r; latch.countDown() } } catch (_: Throwable) { latch.countDown() }
        }
        if (!latch.await(120, TimeUnit.SECONDS)) ok = false
        return ok && out.isFile && out.length() > 100
    }

    fun start(
        cues: List<TLine>,
        lang: String,
        onProgress: (done: Int, total: Int) -> Unit,
        onDone: (File?, String?) -> Unit
    ) {
        val lines = cues.filter { !it.translated.isNullOrBlank() }.sortedBy { it.start }
        if (lines.isEmpty()) { onDone(null, AppLang.t("ترجمه‌ای برای دوبله نیست", "There's no translation to dub")); return }
        cancelled = false
        running = true
        val h = AudioHelper(ctx).also { helper = it }
        val planner = CastPlanner(ctx)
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
                val snap = roster != null && CastSettings.snapOnset(ctx)
                val starts = DoubleArray(lines.size) { i -> if (snap) roster!!.snapOnset(lines[i].start) else lines[i].start }
                for (i in 1 until starts.size) if (starts[i] < starts[i - 1]) starts[i] = lines[i].start
                val ends = DoubleArray(lines.size) { max(lines[it].end, starts[it] + 0.5) }
                val slots = DubSyncMath.slots(starts, ends)
                val baseRate = SpeechSettings.rate(ctx)
                val clips = arrayOfNulls<Clip>(lines.size)

                for ((i, l) in lines.withIndex()) {
                    if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return@Thread }
                    main.post { onProgress(i, lines.size) }
                    val text = l.translated!!.replace('\n', ' ').replace('♪', ' ').trim()
                    val plan = planner.plan(text, lang, roster?.memberAt(l.start, l.end))
                    val f = File(job, "c_$i.wav")
                    if (!synth(h, plan, f)) continue
                    var tr = CastWav.trim(f) ?: continue
                    var speech = max(0.1, tr.total - tr.lead - tr.tail)
                    val slot = slots[i].length
                    var fit = DubSyncMath.fit(speech, slot, false)
                    var refit = false
                    if (fit.nativeMul > 1.0) {
                        val f2 = File(job, "c_${i}_r.wav")
                        val p2 = SpeechSettings.Plan(plan.text, plan.langTag, plan.farsi, plan.voice, plan.fxId, (baseRate * fit.nativeMul).toFloat())
                        if (synth(h, p2, f2)) {
                            val t2 = CastWav.trim(f2)
                            if (t2 != null && t2.total - t2.lead - t2.tail < speech) {
                                f2.copyTo(f, overwrite = true)
                                tr = t2; speech = max(0.1, t2.total - t2.lead - t2.tail); refit = true
                            }
                        }
                        f2.delete()
                        fit = DubSyncMath.fit(speech, slot, true)
                    }
                    clips[i] = Clip(f, tr.lead, speech, fit.tempo, fit.overflow, refit)
                }
                if (clips.all { it == null }) {
                    finish(null, AppLang.t("موتور گفتار هیچ جمله‌ای نساخت؛ تنظیمات «موتور گفتار» را بررسی کنید.", "The speech engine produced nothing; check the Speech engine settings."))
                    return@Thread
                }
                main.post { onProgress(lines.size, lines.size) }

                val rate = clips.firstNotNullOf { it }.let { CastWav.read(it.file)?.rate ?: 24000 }
                val durs = DoubleArray(lines.size) { i -> clips[i]?.let { it.speech / it.tempo } ?: 0.0 }
                val lay = DubSyncMath.layout(starts, durs)

                val pcm = File(job, "timeline.pcm")
                var written = 0L
                pcm.outputStream().buffered().use { os ->
                    val zero = ByteArray(64 * 1024)
                    fun silence(samples: Long) {
                        var left = samples * 2
                        while (left > 0) { val n = min(left, zero.size.toLong()).toInt(); os.write(zero, 0, n); left -= n }
                        written += samples
                    }
                    for (i in lines.indices) {
                        if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return@Thread }
                        val c = clips[i] ?: continue
                        val pos = Math.round(lay.pos[i] * rate)
                        if (pos > written) silence(pos - written)
                        val info = CastWav.read(c.file) ?: continue
                        var src = c.file
                        var offset = info.dataOffset + Math.round(c.lead * rate) * 2
                        var length = Math.round(c.speech * rate) * 2
                        val direct = c.tempo <= 1.001 && info.rate == rate && info.channels == 1 && info.bits == 16
                        if (!direct) {
                            val o = File(job, "n_$i.wav")
                            val af = if (c.tempo > 1.001) "-af atempo=${String.format(Locale.US, "%.4f", c.tempo)} " else ""
                            val r = FFmpegKit.execute(
                                String.format(Locale.US, "-y -ss %.4f -t %.4f -i \"%s\" %s-ar %d -ac 1 -c:a pcm_s16le \"%s\"", c.lead, c.speech + 0.02, c.file.absolutePath, af, rate, o.absolutePath)
                            )
                            if (!ReturnCode.isSuccess(r.returnCode) || !o.isFile) continue
                            val oi = CastWav.read(o) ?: continue
                            src = o; offset = oi.dataOffset; length = oi.dataLength
                        }
                        RandomAccessFile(src, "r").use { raf ->
                            raf.seek(offset)
                            val buf = ByteArray(64 * 1024)
                            var left = min(length, max(0L, raf.length() - offset))
                            var copied = 0L
                            while (left > 0) {
                                val n = raf.read(buf, 0, min(buf.size.toLong(), left).toInt())
                                if (n < 0) break
                                os.write(buf, 0, n); left -= n; copied += n
                            }
                            written += copied / 2
                        }
                    }
                }
                val out = File(job, "dub.wav")
                out.outputStream().buffered().use { os ->
                    os.write(CastWav.header(rate, written * 2))
                    pcm.inputStream().use { it.copyTo(os) }
                }
                pcm.delete()

                // گزارش همگامی
                var exact = 0; var tempoFit = 0; var refits = 0; var over = 0; var maxDrift = 0.0
                val bad = ArrayList<Pair<Int, Double>>()
                for (i in lines.indices) {
                    val c = clips[i] ?: continue
                    val d = lay.drift[i] + (starts[i] - lines[i].start).let { if (snap) abs(it) else 0.0 }
                    maxDrift = max(maxDrift, lay.drift[i])
                    if (c.refit) refits++
                    if (c.tempo > 1.03) tempoFit++
                    if (c.overflow) over++
                    if (lay.drift[i] <= 0.04 && !c.overflow) exact++ else bad.add(i to (lay.drift[i] + (if (c.overflow) 1.0 else 0.0) + d * 0))
                }
                report = SyncReport(lines.size, exact, tempoFit, refits, over, Math.round(maxDrift * 1000).toInt(), bad.sortedByDescending { it.second }.take(5).map { it.first })
                finish(out, null)
            } catch (t: Throwable) {
                finish(null, t.message ?: t.javaClass.simpleName)
            }
        }.start()
    }
}
