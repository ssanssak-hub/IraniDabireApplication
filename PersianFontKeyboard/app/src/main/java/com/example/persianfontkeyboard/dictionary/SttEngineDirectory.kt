package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.TinyAsrNative
import com.example.persianfontkeyboard.VoskRuntime
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.AsrModelSources
import com.example.persianfontkeyboard.translate.SherpaModels

/**
 * «فهرست موتورهای پشتیبانی‌شده»: همهٔ موتورهایی که این برنامه می‌تواند با آن‌ها صدا را به متن تبدیل کند،
 * با وضعیت (روی این دستگاه / در این بیلد کار می‌کند یا نه)، آخرین انتشار مخزنشان و دو دکمه:
 *  • دانلود آخرین مدل‌ها: فهرست زندهٔ همان موتور را باز می‌کند (تازه‌ترین‌ها اول) و از همان‌جا دانلود می‌شود؛
 *  • مخزن / سایت: صفحهٔ رسمی موتور را در مرورگر باز می‌کند.
 * با زدن روی خود کارت هم همان کارِ دکمهٔ اول انجام می‌شود (اگر دانلود داخلی نداشت، مخزن باز می‌شود).
 */
object SttEngineDirectory {

    /** کارهایی که صفحهٔ موتور STT برای هر موتور انجام می‌دهد. */
    class Actions(
        /** فهرست مدل‌های Vosk و Whisper (دانلود و مدیریت). */
        val voskWhisper: () -> Unit,
        /** فهرست زندهٔ مدل‌های tinyasr. */
        val tinyasr: () -> Unit,
        /** «مدل‌های گفتاری بیشتر»: sherpa-onnx، Hugging Face، سرویس ابری. */
        val extBrowser: () -> Unit,
        /** دانلود silero_vad.onnx. */
        val silero: () -> Unit
    )

    private class Info(
        val icon: String,
        val title: String,
        val about: String,
        val formats: String,
        /** true = کار می‌کند، false = در این بیلد/دستگاه نه، null = وابسته به بیلد نیست */
        val works: Boolean?,
        val worksNote: String,
        val repoUrl: String,
        val repoLabel: String,
        /** مخزن گیت‌هاب برای خواندن آخرین انتشار: owner/repo */
        val github: String?,
        val downloadLabel: String?,
        val download: (() -> Unit)?,
        /** دکمهٔ اضافهٔ کارت (مثلاً نصب/حذف موتور جداشدنی Vosk) */
        val extraLabel: String? = null,
        val extra: (() -> Unit)? = null
    )

    private fun infos(a: Actions, act: AppCompatActivity): List<Info> = listOf(
        Info(
            "🟢", "Vosk",
            AppLang.t(
                "سبک، سریع و کم‌تأخیر؛ کاملاً آفلاین. مناسب گوشی‌های ضعیف و ترجمهٔ زنده. دقت متوسط، بدون نقطه‌گذاری.",
                "Light, fast and low-latency; fully offline. Good for weak phones and live translation. Medium accuracy, no punctuation."
            ),
            AppLang.t("مدل: فایل zip (پوشهٔ am)", "Model: a zip file (with an am folder)"),
            VoskRuntime.isAvailable(),
            if (VoskRuntime.isAvailable()) AppLang.t("موتور نصب است", "Engine installed")
            else AppLang.t("موتور نصب نیست؛ با دکمهٔ «دانلود موتور Vosk» نصب کنید (همراه برنامه نیست تا حجم برنامه کم بماند)", "Engine not installed; use “Download the Vosk engine” (it isn't bundled, to keep the app small)"),
            "https://alphacephei.com/vosk/models", AppLang.t("سایت مدل‌های Vosk", "Vosk models site"),
            "alphacep/vosk-api",
            AppLang.t("⬇ دانلود آخرین مدل‌های Vosk", "⬇ Download the latest Vosk models"), a.voskWhisper,
            if (!VoskRuntime.isAvailable()) AppLang.t("⬇ دانلود موتور Vosk", "⬇ Download the Vosk engine")
            else if (VoskRuntime.canRemove()) AppLang.t("🗑 حذف موتور Vosk (آزاد شدن فضا)", "🗑 Remove the Vosk engine (free space)")
            else null,
            if (!VoskRuntime.isAvailable()) ({ VoskRuntime.confirmInstall(act) { show(act, a) } })
            else if (VoskRuntime.canRemove()) ({ VoskRuntime.confirmRemove(act) { show(act, a) } })
            else null
        ),
        Info(
            "🔵", "Whisper (whisper.cpp)",
            AppLang.t(
                "چندزبانه و دقیق‌تر؛ از tiny تا large-v3-turbo. روی گوشی سنگین‌تر و کندتر از Vosk است.",
                "Multilingual and more accurate; from tiny to large-v3-turbo. Heavier and slower than Vosk on a phone."
            ),
            AppLang.t("مدل: فایل ggml (.bin)", "Model: a ggml file (.bin)"),
            WhisperNative.available,
            if (WhisperNative.available) AppLang.t("روی این دستگاه فعال است", "Active on this device")
            else AppLang.t("فقط گوشی‌های ۶۴بیتی ARM", "64-bit ARM phones only"),
            "https://huggingface.co/ggerganov/whisper.cpp/tree/main", AppLang.t("مدل‌ها در Hugging Face", "Models on Hugging Face"),
            "ggml-org/whisper.cpp",
            AppLang.t("⬇ دانلود آخرین مدل‌های Whisper", "⬇ Download the latest Whisper models"), a.voskWhisper
        ),
        Info(
            "🟣", "tinyasr",
            AppLang.t(
                "مدل‌های Zipformer دوزبانه (مثل انگلیسی–فارسی)، حدود ۳۰ مگابایت؛ برای زبان خودشان دقیق‌اند. به silero_vad.onnx هم نیاز دارد.",
                "Bilingual Zipformer models (e.g. English–Persian), about 30 MB each; accurate for their own languages. Needs silero_vad.onnx too."
            ),
            AppLang.t("مدل: فایل .tzf یا .tzf.gz (مجوز GPL-3.0)", "Model: a .tzf or .tzf.gz file (GPL-3.0)"),
            TinyAsrNative.available,
            if (TinyAsrNative.available) AppLang.t("روی این دستگاه فعال است", "Active on this device")
            else AppLang.t("در این بیلد ساخته نشده یا دستگاه ARM64 نیست", "Not built into this version, or the device isn't ARM64"),
            "https://github.com/dkaraush/tinyasr", AppLang.t("مخزن tinyasr", "tinyasr repository"),
            "dkaraush/tinyasr",
            AppLang.t("⬇ دانلود مدل‌های tinyasr (فهرست زنده)", "⬇ Download tinyasr models (live list)"), a.tinyasr
        ),
        Info(
            "🟠", "sherpa-onnx",
            AppLang.t(
                "خانوادهٔ بزرگ مدل‌ها (Whisper، Zipformer، SenseVoice، Parakeet، Paraformer …) با فایل‌های ONNX. دانلود از آخرین نسخه‌های رسمی GitHub.",
                "A large family of models (Whisper, Zipformer, SenseVoice, Parakeet, Paraformer …) as ONNX files. Downloads come from the latest official GitHub releases."
            ),
            AppLang.t("مدل: آرشیو tar.bz2 یا فایل‌های ONNX", "Model: a tar.bz2 archive or ONNX files"),
            SherpaModels.runtimeAvailable(),
            if (SherpaModels.runtimeAvailable()) AppLang.t("روی این بیلد فعال است", "Active in this build")
            else AppLang.t("موتور sherpa در این بیلد نیست؛ مدل‌ها دانلود می‌شوند ولی اجرا نمی‌شوند", "The sherpa engine isn't in this build; models download but won't run"),
            "https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models", AppLang.t("همهٔ مدل‌ها در GitHub", "All models on GitHub"),
            "k2-fsa/sherpa-onnx",
            AppLang.t("⬇ دانلود آخرین مدل‌های sherpa-onnx", "⬇ Download the latest sherpa-onnx models"), a.extBrowser
        ),
        Info(
            "🤗", "Hugging Face",
            AppLang.t(
                "جست‌وجو و دانلود مدل‌های تازه (Shenava، Moonshine، Parakeet، Qwen3-ASR …). فقط مدل‌هایی اجرا می‌شوند که به قالب sherpa-onnx باشند.",
                "Search and download new models (Shenava, Moonshine, Parakeet, Qwen3-ASR …). Only models in the sherpa-onnx format will run."
            ),
            AppLang.t("از «مدل‌های گفتاری بیشتر ← جست‌وجو در Hugging Face»", "Via “More speech models → Search Hugging Face”"),
            null, AppLang.t("وابسته به قالب مدل", "Depends on the model format"),
            "https://huggingface.co/models?pipeline_tag=automatic-speech-recognition&sort=trending", AppLang.t("مدل‌های ASR در Hugging Face", "ASR models on Hugging Face"),
            null,
            AppLang.t("🔎 جست‌وجو در Hugging Face", "🔎 Search Hugging Face"), a.extBrowser
        ),
        Info(
            "☁", AppLang.t("سرویس ابری / سرور", "Cloud service / server"),
            AppLang.t(
                "هر سرویس شبیه OpenAI (/audio/transcriptions؛ مثل GPT-4o Transcribe، Groq، سرور Whisper خودتان) یا سرور WebSocket مثل WhisperLiveKit. صدا به آن سرویس فرستاده می‌شود و ممکن است هزینه داشته باشد.",
                "Any OpenAI-like service (/audio/transcriptions; e.g. GPT-4o Transcribe, Groq, your own Whisper server) or a WebSocket server such as WhisperLiveKit. Audio is sent to that service and may cost money."
            ),
            AppLang.t("نشانی + (کلید) + نام مدل", "URL + (key) + model name"),
            true, AppLang.t("همراه برنامه است", "Built into the app"),
            "https://github.com/QuentinFuxa/WhisperLiveKit", AppLang.t("مخزن WhisperLiveKit", "WhisperLiveKit repository"),
            "QuentinFuxa/WhisperLiveKit",
            AppLang.t("⚙ تنظیم سرویس ابری / سرور", "⚙ Set up a cloud service / server"), a.extBrowser
        ),
        Info(
            "🔧", "Silero VAD",
            AppLang.t(
                "فایل کمکی تشخیص سکوت؛ برای کار کردن مدل‌های tinyasr لازم است.",
                "A helper voice-activity file; needed for tinyasr models to work."
            ),
            AppLang.t("فایل: silero_vad.onnx", "File: silero_vad.onnx"),
            null, AppLang.t("فایل کمکی", "Helper file"),
            "https://github.com/snakers4/silero-vad", AppLang.t("مخزن Silero VAD", "Silero VAD repository"),
            "snakers4/silero-vad",
            AppLang.t("⬇ دانلود silero_vad.onnx", "⬇ Download silero_vad.onnx"), a.silero
        )
    )

    fun show(act: AppCompatActivity, actions: Actions) {
        val density = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val body = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        body.addView(TextView(act).apply {
            text = AppLang.t(
                "موتورهایی که این برنامه برایشان پشتیبانی دارد. روی هر کارت بزنید تا فهرست زندهٔ آخرین مدل‌هایش باز شود و از همان‌جا دانلود کنید؛ یا «مخزن» را بزنید تا صفحهٔ رسمی‌اش در مرورگر باز شود. مدل‌های نصب‌شده خودکار در «فایل‌های موتور» و فهرست ترجمهٔ زنده دیده می‌شوند.",
                "The engines this app supports. Tap a card to open the live list of its latest models and download from there; or tap “Repository” to open its official page in the browser. Installed models automatically show up under “Engine files” and in the live translation list."
            )
            textSize = 11.5f
            alpha = 0.8f
        })

        var dlg: AlertDialog? = null
        val tagViews = ArrayList<Pair<Info, TextView>>()

        fun openUrl(url: String) {
            try {
                act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) {
                Toast.makeText(act, AppLang.t("برنامه‌ای برای باز کردن لینک پیدا نشد.", "No app found to open the link."), Toast.LENGTH_LONG).show()
            }
        }

        for (info in infos(actions, act)) {
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.argb(70, 128, 128, 128))
                    setColor(Color.argb(18, 128, 128, 128))
                }
                isClickable = true
                isFocusable = true
            }
            card.addView(TextView(act).apply {
                text = info.icon + " " + info.title
                textSize = 14.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            val status = when (info.works) {
                true -> "✅ "
                false -> "⚠ "
                null -> "ℹ "
            } + info.worksNote
            card.addView(TextView(act).apply { text = status; textSize = 11f; setPadding(0, dp(2), 0, 0) })
            card.addView(TextView(act).apply { text = info.about; textSize = 12f; setPadding(0, dp(4), 0, 0) })
            card.addView(TextView(act).apply { text = info.formats; textSize = 10.5f; alpha = 0.7f; setPadding(0, dp(3), 0, 0) })
            if (info.github != null) {
                val tag = TextView(act).apply {
                    text = AppLang.t("آخرین انتشار مخزن: در حال بررسی…", "Latest repository release: checking…")
                    textSize = 10.5f
                    alpha = 0.7f
                    setPadding(0, dp(2), 0, 0)
                }
                card.addView(tag)
                tagViews.add(info to tag)
            }

            val primary: () -> Unit = {
                val d = info.download
                if (d == null) {
                    openUrl(info.repoUrl)
                } else {
                    dlg?.dismiss()
                    d()
                }
            }
            card.setOnClickListener { primary() }

            val extraAction = info.extra
            val extraLabel = info.extraLabel
            if (extraAction != null && extraLabel != null) {
                // دکمهٔ اضافه (نصب/حذف موتور جداشدنی) در ردیف جدا، تا ردیف دکمه‌های اصلی شلوغ نشود
                card.addView(Button(act).apply {
                    text = extraLabel
                    isAllCaps = false
                    textSize = 12f
                    setOnClickListener {
                        dlg?.dismiss()
                        extraAction()
                    }
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            }
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
            if (info.download != null && info.downloadLabel != null) {
                row.addView(Button(act).apply {
                    text = info.downloadLabel
                    isAllCaps = false
                    textSize = 12f
                    setOnClickListener { primary() }
                }, LinearLayout.LayoutParams(0, -2, 1.4f))
            }
            row.addView(Button(act).apply {
                text = "🔗 " + AppLang.t("مخزن / سایت", "Repository / site")
                isAllCaps = false
                textSize = 12f
                setOnClickListener { openUrl(info.repoUrl) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(row)
            card.addView(TextView(act).apply { text = info.repoLabel; textSize = 10f; alpha = 0.6f })

            body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        val scroll = ScrollView(act).apply { addView(body, -1, -2) }
        dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🧰 موتورهای پشتیبانی‌شده", "🧰 Supported engines"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()

        // آخرین انتشار هر مخزن (بی‌صدا؛ اگر اینترنت نبود یا مخزن انتشار نداشت، همان خط پنهان می‌شود)
        for ((info, tv) in tagViews) {
            val (owner, repo) = info.github!!.split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            Thread {
                val rel = try { AsrModelSources.githubReleases(owner, repo, 1).firstOrNull() } catch (_: Throwable) { null }
                act.runOnUiThread {
                    if (rel == null) {
                        tv.visibility = View.GONE
                    } else {
                        val day = rel.publishedAt.take(10)
                        tv.text = AppLang.t("آخرین انتشار مخزن: ${rel.tag}", "Latest repository release: ${rel.tag}") +
                            if (day.isBlank()) "" else " ($day)"
                    }
                }
            }.start()
        }
    }
}
