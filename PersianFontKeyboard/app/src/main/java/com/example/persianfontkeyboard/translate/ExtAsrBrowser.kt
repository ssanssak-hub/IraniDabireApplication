package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.physical.showPersian
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import java.util.concurrent.atomic.AtomicBoolean

/**
 * مرورگر «مدل‌های گفتاری بیشتر»: آخرین نسخه‌های sherpa-onnx از GitHub، جست‌وجو در Hugging Face،
 * مدیریت نصب‌شده‌ها، و تنظیم سرویس ابری/سرور (REST شبیه OpenAI یا WebSocket مثل WhisperLiveKit).
 *
 * این مرورگر از «ترجمهٔ زنده» به صفحهٔ «موتور تبدیل صدا به متن» منتقل شد ([com.example.persianfontkeyboard.dictionary.SttEngineActivity]).
 * مدل‌هایی که اینجا نصب می‌شوند در فهرست «مدل تشخیص گفتار» ترجمهٔ زنده دیده می‌شوند.
 */
object ExtAsrBrowser {

    fun show(act: AppCompatActivity, onChanged: () -> Unit) {
        val rt = SherpaModels.runtimeAvailable()
        val items = arrayOf(
            AppLang.t("📦 مدل‌های رسمی sherpa-onnx (GitHub)…", "📦 Official sherpa-onnx models (GitHub)…"),
            AppLang.t("🤗 جست‌وجو در Hugging Face…", "🤗 Search Hugging Face…"),
            AppLang.t("🗂 مدل‌های نصب‌شده…", "🗂 Installed models…"),
            AppLang.t("☁ سرویس ابری / سرور (OpenAI یا WhisperLiveKit)…", "☁ Cloud service / server (OpenAI or WhisperLiveKit)…")
        )
        val title = AppLang.t("مدل‌های گفتاری بیشتر", "More speech models") +
            if (rt) "" else AppLang.t(" — ⚠ موتور sherpa در این بیلد نیست", " — ⚠ no sherpa engine in this build")
        AlertDialog.Builder(act)
            .setTitle(title)
            .setItems(items) { _, w ->
                when (w) {
                    0 -> loadAndPick(act, AppLang.t("مدل‌های sherpa-onnx", "sherpa-onnx models"), "", onChanged) { SherpaModels.githubEntries() }
                    1 -> hfSearch(act, onChanged)
                    2 -> installedList(act, onChanged)
                    else -> cloudDialog(act, onChanged)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun toast(act: AppCompatActivity, s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    private fun dp(act: AppCompatActivity, v: Int) = (v * act.resources.displayMetrics.density).toInt()

    private fun prompt(act: AppCompatActivity, title: String, hint: String, onOk: (String) -> Unit) {
        val et = EditText(act).apply {
            this.hint = hint
            setSingleLine()
            val p = dp(act, 20)
            setPadding(p, p / 2, p, p / 2)
        }
        AlertDialog.Builder(act).setTitle(title).setView(et)
            .setPositiveButton(AppLang.t("برو", "Go")) { _, _ -> onOk(et.text.toString().trim()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    /** فهرست را روی نخ پس‌زمینه می‌خواند، با فیلتر متنی، و انتخاب یکی را به نصب می‌برد. */
    private fun loadAndPick(
        act: AppCompatActivity, title: String, preFilter: String, onChanged: () -> Unit,
        loader: () -> List<SherpaModels.Entry>
    ) {
        toast(act, AppLang.t("در حال خواندن فهرست…", "Loading the list…"))
        Thread {
            val list = try {
                loader()
            } catch (e: Exception) {
                act.runOnUiThread { toast(act, AppLang.t("خواندن فهرست ناموفق بود: ", "Couldn't load the list: ") + e.message) }
                return@Thread
            }
            act.runOnUiThread {
                if (list.isEmpty()) {
                    toast(act, AppLang.t("موردی پیدا نشد.", "Nothing found."))
                } else {
                    prompt(
                        act, title + " (" + list.size + ")",
                        AppLang.t("فیلتر: fa، sense، whisper، parakeet… (خالی = همه)", "Filter: fa, sense, whisper, parakeet… (empty = all)")
                    ) { f ->
                        val q = f.lowercase().ifEmpty { preFilter }
                        val shown = list.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.lang == q }.take(200)
                        pick(act, title, shown, onChanged)
                    }
                }
            }
        }.start()
    }

    private fun label(e: SherpaModels.Entry): String {
        val mb = if (e.sizeBytes > 0) " · ${e.sizeBytes / 1_048_576L} MB" else ""
        val lang = if (e.lang.isNotBlank()) " · ${e.lang}" else ""
        return e.title + lang + mb
    }

    private fun pick(act: AppCompatActivity, title: String, list: List<SherpaModels.Entry>, onChanged: () -> Unit) {
        if (list.isEmpty()) {
            toast(act, AppLang.t("موردی با این فیلتر پیدا نشد.", "Nothing matches this filter."))
            return
        }
        AlertDialog.Builder(act).setTitle(title)
            .setItems(list.map { label(it) }.toTypedArray()) { _, w -> confirmInstall(act, list[w], onChanged) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun hfSearch(act: AppCompatActivity, onChanged: () -> Unit) {
        prompt(
            act, AppLang.t("جست‌وجو در Hugging Face", "Search Hugging Face"),
            AppLang.t("مثلاً sherpa-onnx shenava، moonshine، qwen3-asr", "e.g. sherpa-onnx shenava, moonshine, qwen3-asr")
        ) { q ->
            if (q.isEmpty()) return@prompt
            loadAndPick(act, "Hugging Face", "", onChanged) { SherpaModels.hfEntries(q) }
        }
    }

    private fun confirmInstall(act: AppCompatActivity, e: SherpaModels.Entry, onChanged: () -> Unit) {
        val already = SherpaModels.isInstalled(act, e)
        val warn = if (SherpaModels.runtimeAvailable()) "" else
            "\n\n" + AppLang.t("⚠ موتور sherpa در این نسخه نیست؛ مدل نصب می‌شود ولی اجرا نمی‌شود.", "⚠ This build has no sherpa engine; the model installs but can't run.")
        val note = "\n\n" + AppLang.t(
            "نوع مدل از نام فایل‌هایش تشخیص داده می‌شود (حدس است)؛ مدل‌هایی که در نامشان streaming دارند (نه non-streaming) با تشخیص‌گر جریانی و بقیه با تشخیص‌گر دسته‌ای اجرا می‌شوند. مجوز مدل را خودتان بررسی کنید.",
            "The model type is guessed from its file names; models with “streaming” in their name (not “non-streaming”) run with the streaming recognizer and the rest with the batch one. Check the model's license yourself."
        )
        AlertDialog.Builder(act).setTitle(label(e))
            .setMessage(
                (if (already) AppLang.t("این مدل نصب است؛ دوباره نصب شود؟", "Already installed; install again?") else AppLang.t("نصب شود؟", "Install?")) + warn + note
            )
            .setPositiveButton(AppLang.t("نصب", "Install")) { _, _ -> runInstall(act, e, onChanged) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun runInstall(act: AppCompatActivity, e: SherpaModels.Entry, onChanged: () -> Unit) {
        val tv = TextView(act).apply {
            text = AppLang.t("در حال شروع…", "Starting…")
            val p = dp(act, 20)
            setPadding(p, p, p, p)
        }
        val stop = AtomicBoolean(false)
        val dlg = AlertDialog.Builder(act).setTitle(e.title).setView(tv).setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> stop.set(true) }
            .create()
        dlg.showPersian()
        Thread {
            val err = SherpaModels.install(act, e, { d, t ->
                act.runOnUiThread {
                    tv.text = if (t > 0) AppLang.t("دانلود: ${d * 100 / t}٪ (${d / 1_048_576L} از ${t / 1_048_576L} مگابایت)", "Downloading: ${d * 100 / t}% (${d / 1_048_576L} of ${t / 1_048_576L} MB)")
                    else AppLang.t("دانلود: ${d / 1_048_576L} مگابایت", "Downloading: ${d / 1_048_576L} MB")
                }
            }, { stop.get() })
            act.runOnUiThread {
                dlg.dismiss()
                toast(act, err ?: AppLang.t("مدل نصب شد. در «ترجمهٔ زنده ← مدل تشخیص گفتار» انتخابش کنید.", "Model installed. Pick it in “Live translation → Speech recognition model”."))
                onChanged()
            }
        }.start()
    }

    private fun installedList(act: AppCompatActivity, onChanged: () -> Unit) {
        val list = SherpaModels.installed(act)
        if (list.isEmpty()) {
            toast(act, AppLang.t("هنوز مدل sherpa نصب نشده است.", "No sherpa model is installed yet."))
            return
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("نصب‌شده‌ها (لمس = حذف)", "Installed (tap = delete)"))
            .setItems(list.map { it.title }.toTypedArray()) { _, w ->
                AlertDialog.Builder(act).setTitle(list[w].title)
                    .setMessage(AppLang.t("این مدل حذف شود؟", "Delete this model?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        SherpaModels.delete(act, list[w])
                        onChanged()
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showPersian()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun cloudDialog(act: AppCompatActivity, onChanged: () -> Unit) {
        fun field(hint: String, value: String, secret: Boolean = false) = EditText(act).apply {
            this.hint = hint
            setText(value)
            setSingleLine()
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val url = field("URL: https://api.openai.com/v1  |  ws://host:8000", LiveTranslateSettings.httpAsrUrl(act))
        val model = field(AppLang.t("Model (فقط برای REST؛ مثلاً gpt-4o-transcribe)", "Model (REST only, e.g. gpt-4o-transcribe)"), LiveTranslateSettings.httpAsrModel(act))
        val key = field("API key / token", LiveTranslateSettings.httpAsrKey(act), secret = true)
        val note = TextView(act).apply {
            text = AppLang.t(
                "⚠ صدای فیلم به این سرویس فرستاده می‌شود و ممکن است هزینه داشته باشد.\n" +
                    "• آدرس https://…: REST شبیه OpenAI (/audio/transcriptions) — GPT-4o Transcribe، Groq، سرور خودمانی Whisper، بخش REST در WhisperLiveKit.\n" +
                    "• آدرس ws:// یا wss://: WebSocket زندهٔ WhisperLiveKit (مسیر /asr). سرور باید با گزینهٔ --pcm-input اجرا شود؛ نام مدل لازم نیست.\n" +
                    "• Amazon Transcribe پشتیبانی نمی‌شود.\n" +
                    "کلید رمزنگاری‌شده ذخیره می‌شود. برای غیرفعال‌کردن، آدرس را خالی کنید.",
                "⚠ The movie's audio is sent to this service and may cost money.\n" +
                    "• https://… URL: OpenAI-style REST (/audio/transcriptions) — GPT-4o Transcribe, Groq, your own Whisper server, WhisperLiveKit's REST part.\n" +
                    "• ws:// or wss:// URL: WhisperLiveKit live WebSocket (/asr). Start the server with --pcm-input; the model name isn't needed.\n" +
                    "• Amazon Transcribe isn't supported.\n" +
                    "The key is stored encrypted. Clear the URL to disable."
            )
            textSize = 12f
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(act, 20)
            setPadding(p, p / 2, p, p / 2)
            addView(url); addView(model); addView(key); addView(note)
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("سرویس ابری / سرور", "Cloud service / server"))
            .setView(android.widget.ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                LiveTranslateSettings.setHttpAsr(act, url.text.toString().trim(), model.text.toString().trim(), key.text.toString().trim())
                onChanged()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }
}
