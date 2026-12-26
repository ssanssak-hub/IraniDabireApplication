package com.example.persianfontkeyboard.assistant

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog

/** آزمون ۵۰ جمله‌ای؛ با بستن پنجره هم ادامه دارد و نتیجه در تاریخچه می‌ماند. */
object AiEvalRun {
    @Volatile var running = false
        private set
    @Volatile var status = ""
        private set
    @Volatile private var stop = false

    fun cancel() { stop = true }

    fun start(context: android.content.Context) {
        if (running) return
        if (!AiModel.file(context).exists()) { status = "اول یک مدل نصب کنید"; return }
        running = true
        stop = false
        status = "بار کردن مدل…"
        AiRuntime.executor.execute {
            val model = AiModel.title(AiModel.activeId(context))
            var right = 0
            var done = 0
            var spent = 0L
            val failures = ArrayList<String>()
            try {
                for ((sentence, label) in AiEval.cases) {
                    if (stop) break
                    val start = System.currentTimeMillis()
                    val raw = AiRuntime.ask(context, AiEval.system, sentence)
                    spent += System.currentTimeMillis() - start
                    done++
                    val got = AiEval.label(ChatLogic.clean(raw))
                    if (got == label) right++
                    else failures.add("$sentence ← باید $label، شد ${got ?: ChatLogic.clean(raw).take(40).ifEmpty { "خالی" }}")
                    status = "آزمون: $done از ${AiEval.cases.size} (درست $right)"
                }
                status = "آزمون تمام شد: درست $right از $done"
            } catch (t: Throwable) {
                status = "آزمون با خطا متوقف شد: ${t.message}"
            }
            if (done > 0) AiData.addRun(context, AiData.Run(AiData.now(), model, right, done, spent / done, failures))
            running = false
        }
    }
}

object AiModelUi {
    fun show(act: ComponentActivity) {
        val app = act.applicationContext
        val box = column(act)
        val specs = AiModel.specs(app)
        box.addView(TextView(act).apply { text = DeviceAdvisor.summary(specs); setTextIsSelectable(true) })
        val info = TextView(act).apply { setPadding(0, 16, 0, 16) }.also { box.addView(it) }
        val wifi = CheckBox(act).apply { text = "دانلود فقط با وای‌فای"; isChecked = true }.also { box.addView(it) }
        var busy = false
        fun run(work: () -> String) {
            if (busy) return
            busy = true
            info.text = "صبر کنید…"
            Thread {
                val result = runCatching(work).getOrElse { "خطا: ${it.message}" }
                act.runOnUiThread { busy = false; info.text = result }
            }.start()
        }

        val best = DeviceAdvisor.recommend(specs, AiModel.ALL, AiModel.installed(app).toSet())
        val updates = ArrayList<() -> Unit>()
        AiModel.ALL.forEach { m ->
            val card = column(act).apply { setPadding(0, 24, 0, 8) }
            box.addView(card)
            val star = if (m === best) "  ⭐ پیشنهاد برای گوشی شما" else ""
            card.addView(TextView(act).apply { text = "${m.tier}: ${m.title}$star"; textSize = 17f; setTypeface(typeface, android.graphics.Typeface.BOLD) })
            val blocked = DeviceAdvisor.blocker(specs, m)
            card.addView(TextView(act).apply { text = "${m.about} • ${DeviceAdvisor.gb(m.bytes)} گیگابایت\n" + ModelInfo.capabilities(m.id, m.title) + if (blocked != null) "\n⛔ $blocked" else if (DeviceAdvisor.compact(specs, m)) "\n⚙️ حالت فشرده: کندتر، با حافظهٔ گفت‌وگوی کوتاه‌تر" else "" })
            val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }.also { card.addView(it) }
            val state = TextView(act).also { card.addView(it) }
            val row = LinearLayout(act).also { card.addView(it) }
            fun button(action: () -> Unit) = Button(act).apply { setOnClickListener { action() } }
                .also { row.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
            val main = button {
                when {
                    AiModel.downloading() == m.id -> info.text = AiModel.pause()
                    AiModel.isInstalled(app, m.id) -> info.text = AiModel.activate(app, m.id)
                    else -> info.text = AiModel.download(app, m, wifi.isChecked)
                }
            }
            val remove = button {
                if (AiModel.isInstalled(app, m.id)) confirm(act, "${m.title} حذف شود؟") { run { AiModel.delete(app, m.id) } }
                else confirm(act, "دانلود ${m.title} لغو و فایل نیمه‌کاره پاک شود؟") { run { AiModel.cancel(app, m) } }
            }
            updates.add {
                val installed = AiModel.isInstalled(app, m.id)
                val active = installed && AiModel.activeId(app) == m.id
                val downloading = AiModel.downloading() == m.id
                val progress = AiModel.progress?.takeIf { it.id == m.id && downloading }
                val done = progress?.done ?: AiModel.partBytes(app, m)
                val total = progress?.total ?: m.bytes
                val permille = if (total > 0) (done * 1000 / total).toInt() else 0
                bar.visibility = if (!installed && (downloading || done > 0)) View.VISIBLE else View.GONE
                bar.progress = permille
                state.text = when {
                    active -> "✅ نصب شده و فعال"
                    installed -> "نصب شده"
                    progress?.verifying == true -> "در حال بررسی سلامت فایل…"
                    downloading -> "${permille / 10}٪ • ${done / 1_000_000} از ${total / 1_000_000} مگابایت" + speed(progress)
                    done > 0 -> "متوقف در ${permille / 10}٪"
                    else -> ""
                }
                main.text = when {
                    downloading -> "توقف"
                    active -> "فعال است"
                    installed -> "استفاده"
                    done > 0 -> "ادامه"
                    else -> "دانلود"
                }
                main.isEnabled = blocked == null && !active && progress?.verifying != true
                remove.text = if (installed) "حذف" else "لغو دانلود"
                remove.visibility = if (installed || downloading || done > 0) View.VISIBLE else View.GONE
            }
        }

        val custom = column(act).also { box.addView(it) }
        var shown = ""
        updates.add {
            val ids = AiModel.installed(app).filter { AiModel.isCustom(it) }
            val active = AiModel.activeId(app)
            val key = "$ids|$active"
            if (key != shown) {
                shown = key
                custom.removeAllViews()
                for (id in ids) {
                    val name = AiModel.customName(app, id)
                    custom.addView(TextView(act).apply {
                        setPadding(0, 24, 0, 0)
                        text = "مدل دستی: $name — ${if (id == active) "✅ فعال" else "نصب شده"}\n" + ModelInfo.capabilities(id, name)
                    })
                    val row = LinearLayout(act).also { custom.addView(it) }
                    fun button(label: String, action: () -> Unit) =
                        row.addView(Button(act).apply { text = label; setOnClickListener { action() } }, LinearLayout.LayoutParams(0, -2, 1f))
                    if (id != active) button("استفاده") { info.text = AiModel.activate(app, id) }
                    button("حذف") { confirm(act, "$name حذف شود؟") { run { AiModel.delete(app, id) } } }
                }
            }
        }

        val pick = act.activityResultRegistry.register("ai_model_pick", ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) run {
                var name = "model"
                act.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) name = it.getString(0) ?: name
                }
                act.contentResolver.openInputStream(uri)!!.use { AiModel.install(app, it, name) }
            }
        }
        val folder = act.activityResultRegistry.register("ai_model_folder", ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) run { AiModel.installFolder(app, uri) }
        }
        fun button(label: String, action: () -> Unit) =
            Button(act).apply { text = label; setOnClickListener { action() } }.also { box.addView(it) }
        button("افزودن مدل (gguf، litertlm، zip، tar.gz، tar.xz، gz)") { pick.launch(arrayOf("*/*")) }
        button("افزودن پوشهٔ مدل ONNX") { folder.launch(null) }
        box.addView(CheckBox(act).apply {
            text = "استفاده از GPU (فقط مدل‌های litertlm؛ آزمایشی)"
            isChecked = AiModel.useGpu(app)
            setOnCheckedChangeListener { _, on -> AiModel.setGpu(app, on) }
        })
        box.addView(CheckBox(act).apply {
            text = "استفاده از NPU (آزمایشی؛ مدل litertlm ساخته‌شده برای تراشهٔ همین گوشی. اگر نشد، خودکار GPU یا CPU)"
            isChecked = AiModel.useNpu(app)
            setOnCheckedChangeListener { _, on -> AiModel.setNpu(app, on) }
        })
        val evalText = TextView(act).also { box.addView(it) }
        val eval = button("") { if (AiEvalRun.running) AiEvalRun.cancel() else AiEvalRun.start(app) }
        button("تاریخچهٔ آزمون‌ها") { history(act) }
        button("عیب‌یابی مدل") { diagnostics(act) }

        val dialog = AlertDialog.Builder(act).setTitle("مدل هوش مصنوعی (روی گوشی)")
            .setView(ScrollView(act).apply { addView(box) }).setPositiveButton("بستن", null).create()
        val handler = Handler(Looper.getMainLooper())
        var lastMessage = AiModel.message
        val tick = object : Runnable {
            override fun run() {
                updates.forEach { it() }
                evalText.text = AiEvalRun.status
                eval.text = if (AiEvalRun.running) "توقف آزمون" else "آزمایش با ۵۰ جمله (چند دقیقه)"
                if (AiModel.message != lastMessage) { lastMessage = AiModel.message; info.text = lastMessage }
                // دانلود فقط تا وقتی برنامه باز است ادامه دارد؛ صفحه خاموش نشود
                if (AiModel.downloading() != null) dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                handler.postDelayed(this, 700)
            }
        }
        dialog.setOnDismissListener { handler.removeCallbacks(tick); pick.unregister(); folder.unregister() }
        info.text = AiModel.message
        dialog.show()
        tick.run()
    }

    private fun speed(p: AiModel.Progress?): String {
        if (p == null || p.bytesPerSecond <= 0) return ""
        val seconds = (p.total - p.done) / p.bytesPerSecond
        val left = if (seconds >= 60) "${seconds / 60} دقیقه" else "$seconds ثانیه"
        return "\n${p.bytesPerSecond / 1000} کیلوبایت در ثانیه • حدود $left مانده"
    }

    private fun column(act: ComponentActivity) = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }

    private fun confirm(act: ComponentActivity, question: String, yes: () -> Unit) {
        AlertDialog.Builder(act).setMessage(question).setPositiveButton("بله") { _, _ -> yes() }.setNegativeButton("نه", null).show()
    }

    private fun share(act: ComponentActivity, text: String) {
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    private fun history(act: ComponentActivity) {
        val runs = AiData.runs(act)
        val d = AlertDialog.Builder(act).setTitle("تاریخچهٔ آزمون ۵۰ جمله").setPositiveButton("بستن", null)
        if (runs.isEmpty()) d.setMessage("هنوز آزمونی انجام نشده")
        else {
            d.setItems(runs.map { it.line() }.toTypedArray()) { _, i ->
                val run = runs[i]
                val text = run.line() + "\n\n" + if (run.failures.isEmpty()) "بدون خطا" else "جمله‌های اشتباه:\n" + run.failures.joinToString("\n\n")
                AlertDialog.Builder(act).setMessage(text).setPositiveButton("بستن", null)
                    .setNeutralButton("اشتراک") { _, _ -> share(act, text) }.show()
            }
            d.setNegativeButton("پاک کردن") { _, _ -> confirm(act, "تاریخچه پاک شود؟") { AiData.clearRuns(act) } }
        }
        d.show()
    }

    private fun report(act: ComponentActivity): String {
        val app = act.applicationContext
        val specs = AiModel.specs(app)
        val lines = ArrayList<String>()
        lines.add(DeviceAdvisor.summary(specs))
        lines.add("نسخهٔ برنامه: " + runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull())
        val installed = AiModel.installed(app)
        lines.add(if (installed.isEmpty()) "❌ هیچ مدلی نصب نیست" else "مدل‌های نصب‌شده: " + installed.joinToString("، ") { AiModel.title(it) } +
            "\nمدل فعال: " + AiModel.title(AiModel.activeId(app)))
        AiRuntime.crashedWhileLoading(app)?.let { lines.add("⚠️ برنامه هنگام بار کردن $it بسته شده؛ مدل سبک‌تر بگیرید و GPU و NPU را خاموش کنید") }
        if (specs.freeRam < 1_000_000_000L) lines.add("⚠️ رم آزاد کم است؛ برنامه‌های دیگر را ببندید")
        if (specs.freeSpace < 500_000_000L) lines.add("⚠️ فضای خالی کم است")
        if (installed.isNotEmpty()) AiModel.plan(app).let {
            lines.add("مدیر منابع: سطح ${it.step} از ۳ • حافظهٔ گفت‌وگو ${it.context} توکن • ${it.threads} رشتهٔ پردازنده")
        }
        lines.add("GPU: " + if (AiModel.useGpu(app)) "روشن" else "خاموش")
        lines.add("NPU: " + if (AiModel.useNpu(app)) "روشن" else "خاموش")
        if (!AssistantPrefs.flag(app, "useModel", false)) lines.add("ℹ️ «استفاده از مدل برای جمله‌های نفهمیده» در تنظیمات دستیار خاموش است")
        lines.add("\nخطاهای اخیر:\n" + AiData.errors(app).ifBlank { "ثبت نشده" })
        return lines.joinToString("\n")
    }

    private fun diagnostics(act: ComponentActivity) {
        val app = act.applicationContext
        val box = column(act)
        val text = TextView(act).apply { setTextIsSelectable(true); this.text = report(act) }
        fun button(label: String, action: () -> Unit) =
            box.addView(Button(act).apply { this.text = label; setOnClickListener { action() } })
        fun result(line: String) { text.text = "$line\n\n${report(act)}" }
        button("بررسی سلامت فایل مدل فعال") {
            text.text = "در حال بررسی…"
            Thread {
                val r = runCatching { AiModel.verify(app, AiModel.activeId(app)) }.getOrElse { "خطا: ${it.message}" }
                act.runOnUiThread { result(r) }
            }.start()
        }
        button("آزمایش پاسخ مدل و سرعت") {
            if (AiEvalRun.running) result("اول آزمون ۵۰ جمله را متوقف کنید")
            else {
                text.text = "بار کردن مدل…"
                AiRuntime.executor.execute {
                    val start = System.currentTimeMillis()
                    val r = runCatching {
                        val answer = ChatLogic.clean(AiRuntime.ask(app, ChatLogic.SYSTEM, "فقط بنویس: سلام /no_think"))
                        check(answer.isNotEmpty()) { "مدل جواب خالی داد" }
                        "✅ مدل جواب داد: ${answer.take(100)}\nزمان: ${(System.currentTimeMillis() - start) / 1000.0} ثانیه"
                    }.getOrElse { "❌ ${it.message}" }
                    act.runOnUiThread { result(r) }
                }
            }
        }
        button("آزاد کردن حافظهٔ مدل") { AiRuntime.executor.execute { AiRuntime.unload(); act.runOnUiThread { result("حافظه آزاد شد") } } }
        button("پاک کردن خطاها") { AiData.clearErrors(app); result("خطاها پاک شد") }
        button("فرستادن گزارش") { share(act, report(act)) }
        box.addView(text)
        AlertDialog.Builder(act).setTitle("عیب‌یابی مدل").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("بستن", null).show()
    }
}
