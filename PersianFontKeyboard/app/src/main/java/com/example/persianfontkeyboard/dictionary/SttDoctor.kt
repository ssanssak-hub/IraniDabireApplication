package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.TinyAsrNative
import com.example.persianfontkeyboard.WhisperNative
import kotlin.concurrent.thread
import kotlin.math.abs

/** عیب‌یابی موتورهای تبدیل صدا به متن: بررسی فایل‌ها، آزمایش واقعی با صدای کاربر و رفع خودکار. */
object SttDoctor {
    private const val SECONDS = 5
    private const val SENTENCE = "امروز هوا آفتابی است و من کتاب می‌خوانم"

    private class Result(val e: SpeechPacks.Engine, val ok: Boolean, val ms: Long, val score: Int?)

    fun open(a: Activity, code: String) {
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7412)
            return
        }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("عیب‌یابی موتورها", "Engine diagnostics"))
            .setMessage(AppLang.t(
                "پس از زدن «شروع»، $SECONDS ثانیه یک جملهٔ کامل به زبان انتخاب‌شده بلند و واضح بگویید. همهٔ موتورها با همین صدا آزمایش می‌شوند.",
                "After “Start”, say a full sentence clearly for $SECONDS seconds. Every engine is tested with it."))
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> run(a, code, null, null) }
            .setNegativeButton(AppLang.t("ابزارها", "Tools")) { _, _ -> tools(a, code) }
            .apply {
                if (code == "fa") setNeutralButton(AppLang.t("آزمون دقت", "Accuracy test")) { _, _ ->
                    AlertDialog.Builder(a)
                        .setTitle(AppLang.t("این جمله را بخوانید", "Read this sentence"))
                        .setMessage(SENTENCE)
                        .setPositiveButton(AppLang.t("ضبط", "Record")) { _, _ -> run(a, code, SENTENCE, null) }
                        .show()
                }
            }
            .show()
    }

    private fun run(a: Activity, code: String, expected: String?, saved: ShortArray?) {
        val view = TextView(a).apply {
            setPadding(40, 30, 40, 30)
            textSize = 13f
            setTextIsSelectable(true)
        }
        val level = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val levelText = TextView(a).apply { setPadding(40, 0, 40, 0) }
        val actions = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val body = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(level); addView(levelText); addView(view); addView(actions)
        }
        val dialog = AlertDialog.Builder(a)
            .setTitle(AppLang.t("گزارش عیب‌یابی", "Diagnostic report"))
            .setView(ScrollView(a).apply { addView(body) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setCancelable(false)
            .show()
        val c = a.applicationContext
        val report = StringBuilder()
        fun log(s: String) {
            report.appendLine(s)
            val now = report.toString()
            a.runOnUiThread { view.text = now }
        }
        fun button(title: String, action: (Button) -> Unit) {
            actions.addView(Button(a).apply {
                text = title
                isAllCaps = false
                setOnClickListener { action(this) }
            })
        }
        log("${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} | ${Build.SUPPORTED_ABIS.firstOrNull()} | $code")
        thread {
            val results = ArrayList<Result>()
            val broken = ArrayList<SpeechPacks.Engine>()
            var audio = saved
            try {
                SttRecognizers.release()
                log(AppLang.t("🎙 در حال ضبط… صحبت کنید", "🎙 Recording… speak now"))
                val pcm = saved ?: record { p ->
                    a.runOnUiThread {
                        level.progress = p
                        levelText.text = when {
                            p < 5 -> AppLang.t("ضعیف", "Too quiet")
                            p > 95 -> AppLang.t("خیلی بلند", "Too loud")
                            else -> AppLang.t("مناسب", "Good")
                        }
                    }
                }
                audio = pcm
                val peak = pcm.maxOfOrNull { abs(it.toInt()) } ?: 0
                log(AppLang.t("بلندترین سطح صدا: ", "Peak level: ") + "${peak * 100 / 32768}%")
                if (peak < 1000) log(AppLang.t("⚠ صدا خیلی ضعیف است؛ میکروفون و فاصله را بررسی کنید", "⚠ Very weak audio; check the microphone and distance"))

                log("\ntinyasr: " + if (TinyAsrNative.available) "✓" else "✗ " + AppLang.t("در این نسخه ساخته نشده", "not built into this version"))
                log("Whisper: " + if (WhisperNative.available) "✓" else "✗")
                var engines = SpeechPacks.all(c).filter { it.kind != SpeechPacks.Kind.VAD }

                // رفع خودکار: نبودِ silero_vad.onnx
                if (engines.any { it.kind == SpeechPacks.Kind.TINYASR } && SpeechPacks.vadFile(c) == null) {
                    log(AppLang.t("⚠ silero_vad.onnx نیست؛ در حال دانلود…", "⚠ silero_vad.onnx missing; downloading…"))
                    val r = SpeechPacks.download(c, SpeechPacks.SILERO_URL, { _, _ -> }, { false })
                    log((if (r.ok) "✓ " else "✗ ") + r.message)
                    engines = SpeechPacks.all(c).filter { it.kind != SpeechPacks.Kind.VAD }
                }

                var good = 0
                for (e in engines) {
                    log("\n▶ ${e.title} (${SpeechPacks.kindLabel(e.kind)}، ${SpeechPacks.sizeLabel(e.sizeBytes)})")
                    val why = SpeechPacks.problem(c, e)
                    if (why != null || !e.usable) {
                        log("✗ " + (why ?: e.note))
                        log(SttExtras.hint(why ?: e.note))
                        broken.add(e)
                        continue
                    }
                    if (e.langs.isNotEmpty() && code != "auto" && code !in e.langs) {
                        log(AppLang.t("— رد شد: این مدل زبان انتخاب‌شده را ندارد", "— skipped: model lacks the selected language"))
                        continue
                    }
                    val start = System.currentTimeMillis()
                    val (text, error) = SttRecognizers.test(c, e, code, pcm)
                    val time = "${(System.currentTimeMillis() - start) / 1000f}s"
                    if (!text.isNullOrBlank()) {
                        good++
                        log("✓ $time: $text")
                        val score = expected?.let { similarity(it, text) }
                        if (score != null) log(AppLang.t("دقت: ", "Accuracy: ") + "$score%")
                        SttExtras.addHistory(c, code, e.title, System.currentTimeMillis() - start, score)
                        results.add(Result(e, true, System.currentTimeMillis() - start, score))
                    } else {
                        broken.add(e)
                        log(SttExtras.hint(error ?: ""))
                        log("✗ $time: " + (error ?: AppLang.t("خروجی خالی (فایل مدل را حذف و دوباره دانلود کنید)", "empty output (delete and re-download the model)")))
                    }
                }
                SttRecognizers.release()
                log("\n" + AppLang.t("پایان. موتورهای سالم: ", "Done. Working engines: ") + good)
            } catch (t: Throwable) {
                log("✗ ${t.message ?: t.javaClass.simpleName}")
            }
            a.runOnUiThread {
                if (!dialog.isShowing) return@runOnUiThread
                val heard = audio
                // بهترین: بیشترین دقت، سپس سریع‌ترین
                val best = results.sortedWith(compareByDescending<Result> { it.score ?: 0 }.thenBy { it.ms }).firstOrNull()
                if (best != null) button(AppLang.t("⭐ پیش‌فرض این زبان: ", "⭐ Default for this language: ") + best.e.title) {
                    SttExtras.setLangDefault(c, code, best.e.id)
                    // اگر کاربر موتورها را دستی تیک زده، این موتور هم افزوده شود
                    SttSettings.packSelection(c)?.let { sel -> SttSettings.setPackSelection(c, sel + best.e.id) }
                    it.text = AppLang.t("پیش‌فرض شد ✓", "Set as default ✓")
                    it.isEnabled = false
                }
                for (e in broken) {
                    val url = SpeechPacks.sourceUrl(c, e.id) ?: continue
                    button(AppLang.t("⬇ دانلود دوباره: ", "⬇ Download again: ") + e.title) { b ->
                        b.isEnabled = false
                        SttExtras.resourceWarning(c)?.let { log(it) }
                        thread {
                            SttRecognizers.release()
                            val r = SpeechPacks.download(c, url, { done, total ->
                                if (total > 0) a.runOnUiThread { b.text = "${done * 100 / total}% ${e.title}" }
                            }, { !dialog.isShowing })
                            a.runOnUiThread { b.text = r.message; b.isEnabled = !r.ok }
                        }
                    }
                }
                if (heard != null) {
                    button(AppLang.t("▶ پخش صدای آزمایش", "▶ Play the recording")) { play(heard) }
                    button(AppLang.t("💾 ذخیرهٔ صدا", "💾 Save the recording")) {
                        val file = File(c.getExternalFilesDir(null) ?: c.filesDir, "stt_test_${System.currentTimeMillis()}.wav")
                        runCatching { saveWav(file, heard) }
                            .onSuccess { _ -> it.text = file.absolutePath }
                            .onFailure { err -> it.text = err.message }
                    }
                    button(AppLang.t("🔇 آزمایش با کاهش نویز", "🔇 Test with noise reduction")) {
                        dialog.dismiss()
                        run(a, code, expected, SttExtras.denoise(heard))
                    }
                    button(AppLang.t("🔁 آزمایش دوباره با همین صدا", "🔁 Test again with this audio")) {
                        dialog.dismiss()
                        run(a, code, expected, heard)
                    }
                }
                button(AppLang.t("📋 کپی گزارش", "📋 Copy report")) {
                    val cm = a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("stt", report.toString()))
                }
                button(AppLang.t("📤 اشتراک گزارش", "📤 Share report")) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report.toString())
                    a.startActivity(Intent.createChooser(send, null))
                }
            }
        }
    }

    private fun tools(a: Activity, code: String) {
        val items = arrayOf(
            AppLang.t("بررسی سلامت فایل‌ها (بدون ضبط)", "Check model files (no recording)"),
            AppLang.t("تاریخچهٔ آزمایش‌ها", "Test history"),
            AppLang.t("حذف پیش‌فرض این زبان", "Clear this language's default"))
        AlertDialog.Builder(a).setItems(items) { _, i ->
            when (i) {
                0 -> health(a, code)
                1 -> AlertDialog.Builder(a)
                    .setTitle(items[1])
                    .setMessage(SttExtras.history(a).joinToString("\n").ifBlank { "—" })
                    .setPositiveButton(AppLang.t("بستن", "Close"), null)
                    .setNeutralButton(AppLang.t("پاک کردن", "Clear")) { _, _ -> SttExtras.clearHistory(a) }
                    .show()
                else -> SttExtras.setLangDefault(a, code, null)
            }
        }.show()
    }

    /** بارگذاری هر مدل با یک ثانیه سکوت؛ «گفتاری نبود» یعنی مدل سالم است. */
    private fun health(a: Activity, code: String) {
        val view = TextView(a).apply { setPadding(40, 30, 40, 30) }
        AlertDialog.Builder(a)
            .setView(ScrollView(a).apply { addView(view) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
        val c = a.applicationContext
        val report = StringBuilder()
        fun log(s: String) {
            report.appendLine(s)
            val now = report.toString()
            a.runOnUiThread { view.text = now }
        }
        thread {
            try {
                SttExtras.resourceWarning(c)?.let { log(it) }
                for (e in SpeechPacks.all(c).filter { it.usable }) {
                    var why = SpeechPacks.problem(c, e)
                    if (why == null) {
                        val error = SttRecognizers.test(c, e, code, ShortArray(PcmDecoder.RATE)).second
                        if (error != null && "گفتاری" !in error && "no speech" !in error) why = error
                    }
                    log((if (why == null) "✓ " else "✗ ") + e.title + " (" + SpeechPacks.sizeLabel(e.sizeBytes) + ")")
                    why?.let { log("$it\n${SttExtras.hint(it)}") }
                }
                SttRecognizers.release()
                log(AppLang.t("پایان بررسی", "Check finished"))
            } catch (t: Throwable) {
                log("✗ ${t.message}")
            }
        }
    }

    private fun similarity(x: String, y: String): Int {
        fun norm(t: String) = t.replace('ي', 'ی').replace('ك', 'ک').filter { it.isLetterOrDigit() }
        val s = norm(x)
        val t = norm(y)
        var row = IntArray(t.length + 1) { it }
        for (i in 1..s.length) {
            val next = IntArray(t.length + 1)
            next[0] = i
            for (j in 1..t.length) {
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (s[i - 1] == t[j - 1]) 0 else 1)
            }
            row = next
        }
        return (100 - row[t.length] * 100 / maxOf(s.length, t.length, 1)).coerceAtLeast(0)
    }

    private fun play(pcm: ShortArray) {
        thread {
            runCatching {
                val track = AudioTrack(
                    AudioManager.STREAM_MUSIC, PcmDecoder.RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, pcm.size * 2, AudioTrack.MODE_STATIC
                )
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(pcm.size * 1000L / PcmDecoder.RATE + 300)
                track.release()
            }
        }
    }

    private fun saveWav(file: File, pcm: ShortArray) {
        val data = pcm.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(1).putInt(PcmDecoder.RATE).putInt(PcmDecoder.RATE * 2)
        b.putShort(2).putShort(16).put("data".toByteArray()).putInt(data)
        for (v in pcm) b.putShort(v)
        file.writeBytes(b.array())
    }

    @SuppressLint("MissingPermission")
    private fun record(onLevel: (Int) -> Unit): ShortArray {
        val rate = PcmDecoder.RATE
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate))
        val out = ShortArray(rate * SECONDS)
        var n = 0
        try {
            r.startRecording()
            while (n < out.size) {
                val got = r.read(out, n, minOf(1600, out.size - n))
                if (got <= 0) break
                var peak = 0
                for (i in n until n + got) peak = maxOf(peak, abs(out[i].toInt()))
                onLevel(peak * 100 / 32768)
                n += got
            }
        } finally {
            r.release()
        }
        check(n > 0) { AppLang.t("ضبط صدا ناموفق بود", "recording failed") }
        return out.copyOf(n)
    }
}
