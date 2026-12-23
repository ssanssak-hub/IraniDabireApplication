package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.dictionary.InscriptionSearchActivity
import com.example.persianfontkeyboard.dictionary.StudyActivity
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.ScriptConverterActivity
import com.example.persianfontkeyboard.wordgame.learn.IraniLearnActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.ThemeManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

/** گفت‌وگو با مدل روی گوشی: چند گفت‌وگو، حافظه، پیوست فایل، جستجوی وب و اجرای دستورهای برنامه. */
class AssistantChatActivity : ComponentActivity() {
    private lateinit var log: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var send: Button
    private lateinit var web: CheckBox
    private lateinit var whole: CheckBox
    private lateinit var actions: CheckBox
    /** پاسخی که در حال ساخت است؛ null یعنی مدل آزاد است. */
    private var working: AtomicBoolean? = null

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::attach) }

    private val none: () -> String = { "" }

    /** همان دستورهای دستیار صوتی؛ اینجا فقط برای پیدا کردن دستور از روی جمله. */
    private val mainCommands by lazy {
        mainScreenCommands(none, none, none, none, none, none, none, none, none, none, none, none)
    }
    private val commands by lazy {
        AssistantCore(object : DictationTarget {
            override fun insert(text: String, glue: Boolean) {}
            override fun undo() = false
        }).apply {
            register("main", mainCommands)
            register(AssistantCore.GLOBAL, globalCommands(
                open = { name ->
                    startActivity(Intent().setClassName(this@AssistantChatActivity, "com.example.persianfontkeyboard.$name")
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    "باز کردم"
                },
                back = none, showNumbers = none, hideNumbers = none
            ) + deviceCommands(this@AssistantChatActivity))
            screen = "main"
            learned = PrefShortcuts(this@AssistantChatActivity, "voice_learned")
        }
    }

    private val voice by lazy { VoiceChat(this) { submit(it) } }

    override fun onStop() { voice.stop(); super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = AppLang.t("گفت‌وگو با هوش مصنوعی", "AI chat")
        ChatStore.load(applicationContext)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setPadding(24, 24, 24, 24) }
        fun row() = LinearLayout(this).also { root.addView(it) }
        fun button(r: LinearLayout, text: String, weight: Float = 0f, action: () -> Unit) =
            Button(this).also {
                it.text = text; it.setOnClickListener { action() }
                r.addView(it, LinearLayout.LayoutParams(if (weight > 0) 0 else -2, -2, weight))
            }

        val top = row()
        button(top, AppLang.t("مدل‌ها", "Models"), 1f) { AiModelUi.show(this) }
        button(top, AppLang.t("گفت‌وگوها", "Chats"), 1f) { chatList() }
        button(top, AppLang.t("تازه", "New"), 1f) { ChatStore.new(); show() }
        button(top, "⚙️", 1f) { options() }

        button(row(), "🗣 گفت‌وگوی صوتی") { voice.toggle() }
        fun check(r: LinearLayout, text: String, on: Boolean) =
            CheckBox(this).also { it.text = text; it.isChecked = on; r.addView(it) }
        val toggles = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply { addView(toggles) })
        actions = check(toggles, AppLang.t("اجرای دستورها", "Run commands"), true)
        web = check(toggles, AppLang.t("جستجوی وب", "Web search"), false)
        whole = check(toggles, AppLang.t("خواندن کل فایل", "Whole file"), false)
        status = TextView(this).also { root.addView(it) }
        web.setOnCheckedChangeListener { _, on ->
            status.text = if (on) "پرسش شما (نه فایل) به DuckDuckGo، Bing یا ویکی‌پدیا فرستاده می‌شود" else ""
        }
        log = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { addView(log) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val chips = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply { addView(chips) })
        listOf("ادامه بده", "خلاصه کن", "ساده‌تر توضیح بده", "به انگلیسی ترجمه کن", "برو به ماهواره", "باتری چقدره").forEach { text ->
            button(chips, text) { submit(text) }
        }

        input = EditText(this).apply {
            hint = AppLang.t("پیام…", "Message…"); maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        root.addView(input)
        val bar = row().apply { tag = "voice_mic_row" }
        button(bar, "📎") { pick.launch(arrayOf("text/*", "application/pdf", "application/json",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }
        send = button(bar, AppLang.t("ارسال", "Send"), 1f) {
            val running = working
            if (running != null) running.set(true)
            else submit(input.text.toString().trim())
        }
        setContentView(root)
        show()
    }

    override fun onDestroy() {
        voice.release()
        working?.set(true)
        super.onDestroy()
    }

    private fun show() {
        working?.set(true)
        log.removeAllViews()
        val chat = ChatStore.current
        chat.turns.forEach { bubble(it.first, true); answerActions(bubble(it.second, false)) }
        status.text = when {
            chat.file != null -> "📎 فایل پیوست است (${chat.file?.length} نویسه)"
            AiModel.isInstalled(this, AiModel.activeId(this)) -> "مدل فعال: ${AiModel.title(AiModel.activeId(this))}"
            else -> "مدلی نصب نیست؛ «مدل‌ها» را بزنید"
        }
    }

    private fun bubble(text: String, mine: Boolean): TextView {
        val view = TextView(this).apply {
            this.text = text; textSize = 16f; setPadding(28, 18, 28, 18)
            setTextIsSelectable(true); Linkify.addLinks(this, Linkify.WEB_URLS)
            background = GradientDrawable().apply {
                cornerRadius = 32f
                setColor(if (mine) 0x403D6BFF else 0x28888888)
            }
        }
        val place = LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (mine) Gravity.RIGHT else Gravity.LEFT
            setMargins(if (mine) 64 else 0, 8, if (mine) 0 else 64, 8)
        }
        log.addView(view, place)
        toBottom()
        return view
    }

    private fun toBottom() = scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }

    private fun answerActions(reply: TextView) {
        val row = LinearLayout(this)
        fun small(text: String, description: String, action: () -> Unit) = row.addView(TextView(this).apply {
            this.text = text; textSize = 18f; setPadding(24, 4, 24, 12)
            contentDescription = description
            setOnClickListener { action() }
        })
        small("✍️", "بگذار در متن") {
            AssistantHost.runOnMain(this, null, reply.text.toString().substringBefore("\n\nمنابع:"))
        }
        fun answerText() = reply.text.toString().substringBefore("\n\nمنابع:")
        small("PDF", "PDF کن") { AnswerExport.pdf(this, answerText()) }
        small("🖼", "عکس‌نوشته بساز") { AnswerExport.card(this, answerText()) }
        small("📋", "کپی پاسخ") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("answer", reply.text))
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
        }
        small("📤", "اشتراک پاسخ") { share(reply.text.toString()) }
        small("🔊", "خواندن پاسخ") { SpeechQuick.speak(this, reply.text.toString()) }
        small("⏹", "قطع خواندن") { SpeechQuick.stop() }
        small("🔁", "پاسخ دوبارهٔ آخرین پرسش") {
            if (working == null) ChatStore.current.turns.lastOrNull()?.first?.let { q ->
                ChatStore.current.turns.removeAt(ChatStore.current.turns.lastIndex)
                show()
                submit(q)
            }
        }
        log.addView(row)
        toBottom()
    }

    private fun share(text: String) =
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    private fun finishTurn(chat: ChatStore.Chat, question: String, answer: String) {
        chat.turns.add(question to answer)
        ChatStore.save(applicationContext)
        if (!isDestroyed) voice.answered(answer)
    }

    private fun local(question: String, answer: String) {
        bubble(question, true)
        answerActions(bubble(answer, false))
        finishTurn(ChatStore.current, question, answer)
    }

    private fun submit(question: String) {
        if (question.isEmpty() || working != null) return
        input.setText("")
        ScriptRequest.answer(question, ChatStore.current.turns.lastOrNull()?.second)?.let {
            local(question, it)
            return
        }
        Regex("^(?:یادت باشه|یادت باشد|به خاطر بسپار)(?: که)?[\\s:،]+(.+)$", RegexOption.DOT_MATCHES_ALL).find(question)?.let {
            ChatStore.remember(applicationContext, it.groupValues[1].trim())
            local(question, "یادم می‌ماند. از ⚙️ می‌توانید ببینید یا پاک کنید.")
            return
        }
        if (actions.isChecked && runCommand(question)) return
        if (features(question)) return
        Regex("^معنی(?:ِ)?\\s+(?:واژه |کلمه )?(.+?)(?:\\s+(?:چیست|چیه|یعنی چه))?[؟?]?$").find(question)?.let { lookUp(question, it.groupValues[1]); return }
        ask(question)
    }

    /** اگر پیام یک دستور برنامه باشد واقعاً انجامش می‌دهد. */
    private fun runCommand(question: String): Boolean {
        // «بنویس …» در گفت‌وگو یعنی از مدل بخواه؛ فقط با نام بردن از متن، در صفحهٔ اصلی نوشته می‌شود
        Regex("^(?:در صفحه اصلی|تو صفحه اصلی|در متن|تو متن) بنویس(?: که)?[\\s:،]+(.+)$", RegexOption.DOT_MATCHES_ALL).find(question)?.let {
            local(question, "در صفحهٔ اصلی می‌نویسم")
            AssistantHost.runOnMain(this, null, it.groupValues[1].trim())
            return true
        }
        val n = AssistantCore.normalize(question)
        if (Guide.isQuestion(n) || n.split(' ').size > 10) return false
        val command = commands.resolve(question) ?: return false
        if (command.id in setOf("back", "numbers", "hideNumbers", "hello", "thanks")) return false
        val onMain = mainCommands.any { it.id == command.id }
        fun run() {
            if (onMain) {
                local(question, "در صفحهٔ اصلی انجام می‌دهم: «${command.example}»")
                AssistantHost.runOnMain(this, command.id)
            } else local(question, runCatching(command.run).getOrElse { "انجام نشد: ${it.message}" })
        }
        if (command.sensitive) AlertDialog.Builder(this).setMessage("«${command.example}» انجام شود؟")
            .setPositiveButton("بله") { _, _ -> run() }.setNegativeButton("نه", null).show()
        else run()
        return true
    }

    /** اول فرهنگ واژگان خود برنامه؛ اگر واژه نبود، مدل. */
    private fun lookUp(question: String, word: String) {
        lifecycleScope.launch {
            val found = runCatching { DictionaryRepository.get(applicationContext).search(word, "", "", "", 5, 0) }.getOrDefault(emptyList())
            if (found.isEmpty()) ask(question)
            else local(question, "از فرهنگ واژگان برنامه:\n" + found.joinToString("\n") {
                listOf(it.term, it.phonetic, it.farsi).filter { s -> s.isNotBlank() }.joinToString(" — ")
            })
        }
    }

    /** وصل کردن گفت‌وگو به بخش‌های موجود برنامه. */
    private fun features(question: String): Boolean {
        val q = question.trim().trimEnd('؟', '?', '.', '!')
        val name = Regex("^(?:اسم|نام) من (.+?) (?:را |رو )?به خط باستانی(?: بنویس)?$").find(q)?.groupValues?.get(1)
        val root = Regex("^ریشه(?:ٔ|‌ی| ی)?\\s+(?:واژه |کلمه )?(.+?)(?:\\s+(?:چیست|چیه))?$").find(q)?.groupValues?.get(1)
        val repo = DictionaryRepository.get(applicationContext)
        val seal = Regex("^(?:اسم|نام) من (.+?) (?:را |رو )?(?:مهر|سنگ.?نبشته|کتیبه) کن$").find(q)?.groupValues?.get(1)
        when {
            seal != null -> {
                local(question, "طراحی آزاد را با نام شما به خط پهلوی باز کردم.")
                startActivity(Intent(this, FreeDesignActivity::class.java)
                    .putExtra(FreeDesignActivity.EXTRA_TEXT, ScriptConverter.convert(seal, AncientScript.INSCR_PAHLAVI)))
            }
            q.contains("خواندن کتیبه") || q.contains("کتیبه را بخوان") || q.contains("عکس کتیبه") -> {
                local(question, "جستجو با عکس کتیبه را باز کردم.")
                startActivity(Intent(this, InscriptionSearchActivity::class.java))
            }
            q.contains("مرور اشتباه") || q.contains("درس خط") -> {
                local(question, "بخش تمرین را باز کردم.")
                startActivity(Intent(this, StudyActivity::class.java))
            }
            name != null -> {
                local(question, "مبدل خط را با نام شما باز کردم.")
                startActivity(Intent(this, ScriptConverterActivity::class.java).putExtra(ScriptConverterActivity.EXTRA_INITIAL_TEXT, name))
            }
            q.contains("امتحان بگیر") || q.contains("آزمون خط") -> {
                local(question, "بخش آموزش دبیره را باز کردم.")
                startActivity(Intent(this, IraniLearnActivity::class.java))
            }
            root != null -> lifecycleScope.launch {
                val words = runCatching { repo.search(root, "", "", "", 5, 0) }.getOrDefault(emptyList()).filter { it.etymology.isNotBlank() }
                if (words.isEmpty()) local(question, "در فرهنگ واژگان برنامه ریشه‌ای برای «$root» ثبت نشده.")
                else local(question, words.joinToString("\n\n") { "${it.term}: ${it.etymology}" })
            }
            q.startsWith("واژه امروز") || q.startsWith("واژهٔ امروز") -> lifecycleScope.launch {
                val pool = runCatching { repo.search("", "", "", "", 2000, 0) }.getOrDefault(emptyList())
                if (pool.isEmpty()) local(question, "فرهنگ واژگان هنوز واژه‌ای ندارد.")
                else {
                    val w = pool[(System.currentTimeMillis() / 86_400_000 % pool.size).toInt()]
                    local(question, "واژهٔ امروز: ${w.term}\n${w.farsi}\n${ScriptConverter.convert(w.term, AncientScript.INSCR_PAHLAVI)}")
                }
            }
            else -> return false
        }
        return true
    }

    private fun ask(question: String) {
        val app = applicationContext
        val chat = ChatStore.current
        val cancel = AtomicBoolean(false)
        working = cancel
        send.text = AppLang.t("توقف", "Stop")
        bubble(question, true)
        val reply = bubble("در حال فکر کردن…", false)
        val past = chat.turns.map { it.first to it.second.substringBefore("\n\nمنابع:") }
        val attached = chat.file
        val useWeb = web.isChecked
        val readWhole = whole.isChecked
        val budget = AiModel.contextChars(app) * listOf(2, 3, 4)[ChatStore.memoryLevel(app).coerceIn(0, 2)] / 4
        val memory = ChatStore.memory(app)
        val system = ChatLogic.SYSTEM + listOf("", " پاسخ معمولی و روشن بده.", " پاسخ کامل، مرحله‌به‌مرحله و با مثال بده.")[ChatStore.style(app).coerceIn(0, 2)]
        // جستجو روی نخ جدا، تا صف مدل معطل اینترنت نماند
        Thread {
            var note = ""
            val hits = if (!useWeb) emptyList() else try { search(question) } catch (_: Exception) { note = "\n(جستجوی وب ممکن نشد؛ اینترنت گوشی را بررسی کنید)"; emptyList() }
            val sources = if (hits.isEmpty()) "" else "\n\nمنابع:\n" + hits.joinToString("\n") { "${it.title}\n${it.url}" }
            AiRuntime.executor.execute {
                val start = System.currentTimeMillis()
                var partial = ""
                fun progress(text: String) {
                    runOnUiThread { if (!isDestroyed) { reply.text = text; toBottom() } }
                }
                val answer = if (!AiModel.file(app).exists()) {
                    // بدون مدل هم راهنمای برنامه و نتایج وب دیده می‌شود
                    Guide.answer(AssistantCore.normalize(question), "")
                        ?: if (hits.isEmpty()) "مدلی نصب نیست؛ دکمهٔ «مدل‌ها» را بزنید."
                        else hits.joinToString("\n\n") { "${it.title}\n${it.snippet}" }
                } else try {
                    val material = if (!readWhole || attached == null) attached else ChatLogic.condense(attached, { cancel.get() }) { part, i, n ->
                        progress("خواندن فایل: بخش $i از $n")
                        ChatLogic.clean(AiRuntime.ask(app, ChatLogic.SYSTEM, "نکته‌های مهم این متن را برای پرسش «${question.take(300)}» در چند خط کوتاه بنویس:\n$part"))
                    }
                    fun generate(limit: Int) = ChatLogic.clean(AiRuntime.ask(app, system,
                        ChatLogic.prompt(past, question, material, hits, memory, limit), { cancel.get() }) {
                        partial = ChatLogic.clean(it)
                        progress(partial)
                    })
                    val text = if (cancel.get()) "" else try { generate(budget) } catch (t: Exception) {
                        // پرسش در حافظهٔ مدل جا نشده باشد، با حافظهٔ کمتر دوباره
                        if (partial.isNotEmpty() || cancel.get()) throw t
                        generate(budget / 2)
                    }
                    text.ifEmpty { if (cancel.get()) "متوقف شد" else "مدل جوابی نداد." }
                } catch (t: Throwable) { partial.ifEmpty { "خطا: ${t.message}\nاز «مدل‌ها ← عیب‌یابی» بررسی کنید." } }
                val full = "$answer$note$sources"
                runOnUiThread {
                    if (chat === ChatStore.current || chat in ChatStore.chats) finishTurn(chat, question, full)
                    if (working === cancel) { working = null; send.text = AppLang.t("ارسال", "Send") }
                    if (isDestroyed) return@runOnUiThread
                    reply.text = full
                    Linkify.addLinks(reply, Linkify.WEB_URLS)
                    if (reply.parent === log) {
                        answerActions(reply)
                        status.text = "زمان پاسخ: ${(System.currentTimeMillis() - start) / 1000} ثانیه"
                    }
                }
            }
        }.start()
    }

    private fun chatList() {
        val all = ChatStore.chats.toList()
        val d = AlertDialog.Builder(this).setTitle("گفت‌وگوها").setPositiveButton("بستن", null)
        if (all.isEmpty()) d.setMessage("هنوز گفت‌وگویی ذخیره نشده")
        else d.setItems(all.map { (if (it === ChatStore.current) "● " else "") + it.title() }.toTypedArray()) { _, i ->
            val chat = all[i]
            AlertDialog.Builder(this).setMessage(chat.title())
                .setPositiveButton("باز کردن") { _, _ -> ChatStore.open(chat); ChatStore.save(applicationContext); show() }
                .setNeutralButton("اشتراک") { _, _ -> share(chat.turns.joinToString("\n\n") { "🧑 ${it.first}\n🤖 ${it.second}" }) }
                .setNegativeButton("حذف") { _, _ -> ChatStore.delete(chat); ChatStore.save(applicationContext); show() }
                .show()
        }
        d.show()
    }

    private fun options() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun choice(title: String, names: List<String>, selected: Int, save: (Int) -> Unit) {
            box.addView(TextView(this).apply { text = title; setPadding(0, 24, 0, 0) })
            val group = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
            names.forEachIndexed { i, name ->
                val radio = RadioButton(this).apply { text = name; id = View.generateViewId(); setOnClickListener { save(i) } }
                group.addView(radio)
                if (i == selected) group.check(radio.id)
            }
            box.addView(group)
        }
        choice("حافظهٔ گفت‌وگو (بیشتر = کندتر)", listOf("کم", "متوسط", "زیاد"), ChatStore.memoryLevel(this)) { ChatStore.setMemoryLevel(applicationContext, it) }
        choice("طول پاسخ", listOf("کوتاه", "معمولی", "کامل"), ChatStore.style(this)) { ChatStore.setStyle(applicationContext, it) }
        box.addView(TextView(this).apply { text = "حافظهٔ ماندگار (در همهٔ گفت‌وگوها):"; setPadding(0, 24, 0, 0) })
        val memory = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            hint = "مثلاً: اسم من سارا است"
            setText(ChatStore.memory(this@AssistantChatActivity))
        }
        box.addView(memory)
        box.addView(Button(this).apply {
            text = "برداشتن فایل پیوست"
            setOnClickListener { ChatStore.current.file = null; ChatStore.save(applicationContext); status.text = "فایل برداشته شد" }
        })
        AlertDialog.Builder(this).setTitle("تنظیمات گفت‌وگو").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("ذخیره") { _, _ -> ChatStore.setMemory(applicationContext, memory.text.toString().trim()) }
            .setNegativeButton("بستن", null).show()
    }

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        return try { c.inputStream.use { limited(it) } } finally { c.disconnect() }
    }

    /** DuckDuckGo، سپس Bing، سپس ویکی‌پدیای فارسی و انگلیسی؛ اولین منبعی که جواب بدهد. */
    private fun search(query: String): List<ChatLogic.Hit> {
        val q = URLEncoder.encode(query.take(200), "UTF-8")
        fun wiki(lang: String): List<ChatLogic.Hit> {
            val found = org.json.JSONObject(download("https://$lang.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=4&srsearch=$q"))
                .getJSONObject("query").getJSONArray("search")
            return (0 until found.length()).map {
                val o = found.getJSONObject(it)
                val title = o.getString("title")
                ChatLogic.Hit(title, "https://$lang.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8"), ChatLogic.plain(o.getString("snippet")))
            }
        }
        var failure: Exception? = null
        for (source in listOf<() -> List<ChatLogic.Hit>>(
            { ChatLogic.parseDuckDuckGo(download("https://html.duckduckgo.com/html/?q=$q")) },
            { ChatLogic.parseBing(download("https://www.bing.com/search?format=rss&q=$q")) },
            { wiki("fa") }, { wiki("en") }
        )) {
            try { source().let { if (it.isNotEmpty()) return it } } catch (e: Exception) { failure = e }
        }
        failure?.let { throw it }
        return emptyList()
    }

    /** حداکثر ۴۰۰ هزار نویسه، تا فایل بزرگ حافظه را پر نکند. */
    private fun limited(input: InputStream, max: Int = 400_000): String {
        val reader = input.reader()
        val out = StringBuilder()
        val buffer = CharArray(8192)
        while (out.length < max) {
            val n = reader.read(buffer)
            if (n < 0) break
            out.append(buffer, 0, n)
        }
        return out.toString()
    }

    private fun read(uri: Uri): String {
        val type = contentResolver.getType(uri).orEmpty()
        return contentResolver.openInputStream(uri)!!.use { input ->
            when {
                type == "application/pdf" -> {
                    PDFBoxResourceLoader.init(applicationContext)
                    PDDocument.load(input).use { PDFTextStripper().apply { endPage = 50 }.getText(it) }
                }
                "wordprocessingml" in type -> {
                    val zip = java.util.zip.ZipInputStream(input)
                    while (zip.nextEntry?.also { if (it.name == "word/document.xml") return@use ChatLogic.plain(limited(zip, 2_000_000).replace("</w:p>", "\n")) } != null) {}
                    ""
                }
                else -> limited(input)
            }
        }
    }

    private fun attach(uri: Uri) {
        status.text = "در حال خواندن فایل…"
        Thread {
            val text = try { read(uri).trim() } catch (_: Throwable) { "" }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                ChatStore.current.file = text.ifEmpty { null }
                ChatStore.save(applicationContext)
                status.text = if (text.isEmpty()) "متنی از این فایل خوانده نشد"
                    else "📎 فایل پیوست شد (${text.length} نویسه؛ بخش‌های مرتبط با پرسش به مدل داده می‌شود)"
            }
        }.start()
    }
}
