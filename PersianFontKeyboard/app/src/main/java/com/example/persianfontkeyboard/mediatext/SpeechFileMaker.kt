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

/**
 * تبدیل متن به فایل صوتی با «موتور گفتار» فرهنگ واژگان (موتور گوشی، Edge، Piper یا XTTS؛ همان که در تنظیمات
 * موتور گفتار انتخاب شده). متن به تکه‌های کوتاه شکسته، هر تکه جدا ساخته و در پایان به یک فایل (WAV، MP3 یا M4A) تبدیل می‌شود.
 * مستقیم است: نیازی به گوش‌دادن نیست؛ فقط فایل ساخته می‌شود. صدا زدن [make] از نخ اصلی.
 */
class SpeechFileMaker(private val ctx: Context, private val helper: AudioHelper) {

    enum class Out(val ext: String, val mime: String) {
        WAV("wav", "audio/wav"), MP3("mp3", "audio/mpeg"), M4A("m4a", "audio/mp4")
    }

    class Result(val file: File, val seconds: Double)

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false
    @Volatile private var running = false

    val isRunning: Boolean get() = running

    fun cancel() {
        cancelled = true
        try { helper.stop() } catch (_: Throwable) { }
    }

    /**
     * @param chunks متن‌های کوتاه (از [TranscriptFormats.splitForSpeech])
     * @param langTag برچسب زبان خواندن (fa، en …)
     * @param onProgress (تکهٔ تمام‌شده، کل)
     * @param onDone (نتیجه یا null، پیام خطا) — روی نخ اصلی
     */
    fun make(
        chunks: List<String>,
        langTag: String,
        baseName: String,
        out: Out,
        onProgress: (Int, Int) -> Unit,
        onDone: (Result?, String?) -> Unit
    ) {
        if (chunks.isEmpty()) {
            onDone(null, AppLang.t("متنی برای تبدیل نیست", "There's no text to convert"))
            return
        }
        cancelled = false
        running = true
        val dir = File(ctx.cacheDir, "media_text_speech").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 6L * 3600 * 1000) it.deleteRecursively() }
        val job = File(dir, "job_${System.currentTimeMillis()}").apply { mkdirs() }
        val parts = ArrayList<File>()
        val farsi = langTag == "fa"

        fun finish(r: Result?, err: String?) {
            running = false
            main.post { onDone(r, err) }
        }

        fun assemble() {
            onProgress(chunks.size, chunks.size)
            Thread {
                try {
                    val merged = File(job, "merged.wav")
                    var info = WavTools.merge(parts, merged)
                    if (info == null) {
                        // قالب تکه‌ها یکی نیست (مثلاً یک تکه با موتور دیگر ساخته شده): همه به یک قالب برگردانده می‌شوند
                        val norm = parts.mapIndexed { i, p ->
                            val o = File(job, "norm_$i.wav")
                            val s = FFmpegKit.execute("-y -i \"${p.absolutePath}\" -ar 24000 -ac 1 -c:a pcm_s16le \"${o.absolutePath}\"")
                            if (!ReturnCode.isSuccess(s.returnCode) || !o.isFile) throw IllegalStateException(AppLang.t("یکی‌کردن صداها ناموفق بود", "Joining the audio failed"))
                            o
                        }
                        info = WavTools.merge(norm, merged)
                    }
                    if (info == null) throw IllegalStateException(AppLang.t("یکی‌کردن صداها ناموفق بود", "Joining the audio failed"))
                    val name = TranscriptFormats.fileName(baseName, OutFormat.TXT).substringBeforeLast('.')
                    val final = File(job, "$name.${out.ext}")
                    if (out == Out.WAV) {
                        merged.copyTo(final, overwrite = true)
                    } else {
                        val codec = if (out == Out.MP3) "-c:a libmp3lame -q:a 2" else "-c:a aac -b:a 128k"
                        val s = FFmpegKit.execute("-y -i \"${merged.absolutePath}\" $codec \"${final.absolutePath}\"")
                        if (!ReturnCode.isSuccess(s.returnCode) || final.length() <= 0L) throw IllegalStateException(AppLang.t("تبدیل به ${out.ext} ناموفق بود", "Converting to ${out.ext} failed"))
                    }
                    finish(Result(final, info.seconds), null)
                } catch (t: Throwable) {
                    finish(null, t.message ?: t.javaClass.simpleName)
                }
            }.start()
        }

        fun step(i: Int) {
            if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return }
            if (i >= chunks.size) { assemble(); return }
            onProgress(i, chunks.size)
            val f = File(job, "part_$i.wav")
            helper.synthesizeToFile(SpeechSettings.Plan(chunks[i], langTag, farsi), f, false) { ok, err ->
                if (cancelled) { finish(null, AppLang.t("لغو شد", "Canceled")); return@synthesizeToFile }
                if (!ok || !f.isFile || f.length() < 100) {
                    finish(null, (err ?: AppLang.t("موتور گفتار فایل صوتی نساخت", "The speech engine didn't create an audio file")) + " (${i + 1}/${chunks.size})")
                } else {
                    parts.add(f)
                    step(i + 1)
                }
            }
        }
        step(0)
    }
}
