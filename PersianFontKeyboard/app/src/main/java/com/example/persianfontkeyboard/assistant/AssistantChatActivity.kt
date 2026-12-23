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
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.ThemeManager
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

/** گفت‌وگو با مدل روی گوشی: چند گفت‌وگو، حافظه، پیوست فایل، جستجوی وب و اجرای دستورهای برنامه. */
class AssistantChatActivity : ComponentActivity() {
    private val MINE = Any()
    private lateinit var log: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var send: ImageButton
    private lateinit var modelPill: TextView
    private lateinit var greeting: LinearLayout
    private lateinit var fileChip: TextView
    private var web = false
    private var whole = false
    private var actions = true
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

    private val dark by lazy { ThemeManager.isDark(this) }
    private fun tone(light: Long, night: Long) = (if (dark) night else light).toInt()
    private val page by lazy { tone(0xFFF5F7F6, 0xFF14191A) }
    private val surface by lazy { tone(0xFFFFFFFF, 0xFF20282A) }
    private val ink by lazy { tone(0xFF172426, 0xFFEAEFEE) }
    private val faded by lazy { tone(0xFF667577, 0xFF97A6A8) }
    private val accent by lazy { tone(0xFF0B7F82, 0xFF3BBFC0) }
    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = px(radius).toFloat() }

    private fun icon(res: Int, description: String, tint: Int = faded, size: Int = 44, action: () -> Unit) =
        ImageButton(this).apply {
            setImageResource(res); setColorFilter(tint); contentDescription = description
            scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(px(10), px(10), px(10), px(10))
            val ripple = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
            setBackgroundResource(ripple.resourceId)
            layoutParams = LinearLayout.LayoutParams(px(size), px(size))
            setOnClickListener { action() }
        }

    private fun pill(text: String, action: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(ink); gravity = Gravity.CENTER
        setPadding(px(14), px(8), px(14), px(8)); background = shape(surface, 20)
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = AppLang.t("گفت‌وگو با هوش مصنوعی", "AI chat")
        ChatStore.load(applicationContext)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(page)
            setPadding(px(12), px(8), px(12), px(8))
        }

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(icon(R.drawable.ic_ai_menu, "گفت‌وگوها", ink) { chatList() })
        modelPill = pill("") { AiModelUi.show(this) }.apply { maxLines = 1 }
        top.addView(FrameLayout(this).apply {
            addView(modelPill, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(icon(R.drawable.ic_ai_new, "گفت‌وگوی تازه", ink) { ChatStore.new(); show() })
        root.addView(top)

        status = TextView(this).apply { textSize = 12f; setTextColor(faded); gravity = Gravity.CENTER }
        root.addView(status)
        log = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        greeting = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(8), 0, px(8), 0) }
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hello = when (hour) { in 5..11 -> "صبح بخیر"; in 12..16 -> "ظهر بخیر"; in 17..20 -> "عصر بخیر"; else -> "شب بخیر" }
        greeting.addView(TextView(this).apply {
            text = "$hello\nچطور کمکتان کنم؟"; textSize = 26f; setTextColor(ink); gravity = Gravity.CENTER
            setPadding(0, 0, 0, px(20))
        })
        listOf(
            "✍️ کمک در نوشتن" to "کمکم کن یک متن بنویسم دربارهٔ ",
            "🌐 ترجمه" to "این متن را به انگلیسی ترجمه کن: ",
            "💡 ایده‌پردازی" to "چند ایده بده برای ",
            "📄 خلاصهٔ فایل" to ""
        ).chunked(2).forEach { pair ->
            val line = LinearLayout(this)
            greeting.addView(line)
            pair.forEach { (label, prompt) ->
                line.addView(pill(label) {
                    if (prompt.isEmpty()) pick.launch(arrayOf("*/*"))
                    else { input.setText(prompt); input.setSelection(prompt.length); input.requestFocus() }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(px(4), px(4), px(4), px(4)) })
            }
        }
        scroll = ScrollView(this).apply { addView(log); isVerticalScrollBarEnabled = false }
        root.addView(FrameLayout(this).apply {
            addView(scroll)
            addView(greeting, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, 0, 1f))

        val chips = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply { addView(chips); isHorizontalScrollBarEnabled = false })
        listOf("ادامه بده", "خلاصه کن", "ساده‌تر توضیح بده", "به انگلیسی ترجمه کن", "برو به ماهواره", "باتری چقدره").forEach { text ->
            chips.addView(pill(text) { submit(text) }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(px(4), px(6), px(4), px(6)) })
        }

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(8), px(6), px(8), px(6))
            background = shape(surface, 28).apply { setStroke(px(1), faded and 0x44FFFFFF) }
        }
        root.addView(composer)
        fileChip = TextView(this).apply {
            textSize = 13f; setTextColor(accent); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            setPadding(px(12), px(6), px(12), px(2))
            setOnClickListener { ChatStore.current.file = null; ChatStore.current.image = null; ChatStore.save(applicationContext); showFile() }
        }
        composer.addView(fileChip)
        input = EditText(this).apply {
            hint = AppLang.t("پیام خود را بنویسید…", "Message…"); maxLines = 5; textSize = 16f
            setTextColor(ink); setHintTextColor(faded); background = null
            setPadding(px(12), px(8), px(12), px(8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        composer.addView(input)
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        composer.addView(bar)
        lateinit var plus: ImageButton
        plus = icon(R.drawable.ic_ai_plus, "پیوست و ابزارها", ink) { tools(plus) }
        bar.addView(plus)
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // دکمهٔ دستیار صوتی (AssistantHost) اینجا می‌نشیند
        bar.addView(LinearLayout(this).apply { tag = "voice_mic_row"; gravity = Gravity.CENTER_VERTICAL })
        bar.addView(icon(R.drawable.ic_ai_wave, "گفت‌وگوی صوتی") { voice.toggle() })
        send = icon(R.drawable.ic_ai_send, "ارسال", if (dark) page else surface, 42) {
            val running = working
            if (running != null) running.set(true)
            else submit(input.text.toString().trim())
        }.apply { background = shape(accent, 21) }
        bar.addView(send)
        setContentView(root)
        show()
    }

    override fun onResume() {
        super.onResume()
        showModel()
    }

    private fun tools(anchor: View) {
        val menu = PopupMenu(this, anchor)
        fun item(title: String, checked: Boolean? = null, action: () -> Unit) {
            val item = menu.menu.add(title)
            if (checked != null) { item.isCheckable = true; item.isChecked = checked }
            item.setOnMenuItemClickListener { action(); true }
        }
        item("پیوست فایل (هر نوع)") { pick.launch(arrayOf("*/*")) }
        item("جستجوی وب", web) {
            web = !web
            status.text = if (web) "پرسش شما (نه فایل) به DuckDuckGo، Bing یا ویکی‌پدیا فرستاده می‌شود" else ""
        }
        item("اجرای دستورها", actions) { actions = !actions }
        item("خواندن کل فایل", whole) { whole = !whole }
        item("مدل‌های هوش مصنوعی") { AiModelUi.show(this) }
        item("تنظیمات گفت‌وگو") { options() }
        menu.show()
    }

    private fun showModel() {
        val id = AiModel.activeId(this)
        modelPill.text = when {
            !AiModel.isInstalled(this, id) -> "انتخاب مدل ▾"
            id == AiModel.CUSTOM -> "${AiModel.customName(this).take(24)} ▾"
            else -> "${AiModel.title(id)} ▾"
        }
    }

    private fun showFile() {
        val file = ChatStore.current.file
        fileChip.visibility = if (file == null) View.GONE else View.VISIBLE
        fileChip.text = "${file?.lineSequence()?.first()?.take(80)}   ✕"
        val thumb = ChatStore.current.image?.let {
            android.graphics.BitmapFactory.decodeFile(it, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
        }?.let { android.graphics.drawable.BitmapDrawable(resources, it).apply { setBounds(0, 0, px(44), px(44)) } }
        fileChip.gravity = Gravity.CENTER_VERTICAL
        fileChip.compoundDrawablePadding = px(8)
        fileChip.setCompoundDrawablesRelative(thumb, null, null, null)
    }

    private fun sendState(busy: Boolean) {
        send.setImageResource(if (busy) R.drawable.ic_ai_stop else R.drawable.ic_ai_send)
        send.contentDescription = if (busy) "توقف" else "ارسال"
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
        greeting.visibility = if (chat.turns.isEmpty()) View.VISIBLE else View.GONE
        chat.turns.forEach { bubble(it.first, true); answerActions(bubble(it.second, false)) }
        status.text = ""
        showModel()
        showFile()
    }

    private fun bubble(text: String, mine: Boolean): TextView {
        greeting.visibility = View.GONE
        val view = TextView(this).apply {
            this.text = if (mine) text else styled(text); tag = text; textSize = 16f; setTextColor(ink); setLineSpacing(0f, 1.25f)
            setLinkTextColor(accent)
            Linkify.addLinks(this, Linkify.WEB_URLS)
            if (mine) {
                setPadding(px(16), px(10), px(16), px(10)); background = shape(surface, 20)
                setOnLongClickListener {
                    // شمارهٔ نوبت = تعداد پیام‌های کاربر پیش از این
                    val turn = (0 until log.indexOfChild(this)).count { log.getChildAt(it).tag == MINE }
                    messageMenu(this, text, turn); true
                }
                tag = MINE
            }
            else { setTextIsSelectable(true); setPadding(px(6), px(8), px(6), px(4)) }
        }
        val place = LinearLayout.LayoutParams(if (mine) -2 else -1, -2).apply {
            gravity = if (mine) Gravity.RIGHT else Gravity.LEFT
            setMargins(if (mine) px(48) else 0, px(8), 0, px(2))
        }
        log.addView(view, place)
        toBottom()
        return view
    }

    private fun toBottom() = scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }

    private fun answerActions(reply: TextView) {
        val row = LinearLayout(this)
        fun small(res: Int, description: String, action: () -> Unit) = row.addView(icon(res, description, size = 38, action = action))
        small(R.drawable.ic_ai_edit, "بگذار در متن") {
            AssistantHost.runOnMain(this, null, reply.text.toString().substringBefore("\n\nمنابع:"))
        }
        fun answerText() = reply.text.toString().substringBefore("\n\nمنابع:")
        small(R.drawable.ic_ai_pdf, "PDF کن") { AnswerExport.pdf(this, answerText()) }
        small(R.drawable.ic_ai_image, "عکس‌نوشته بساز") { AnswerExport.card(this, answerText()) }
        small(R.drawable.ic_ai_copy, "کپی پاسخ") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("answer", reply.text))
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
        }
        val code = Markdown.codeBlocks(reply.tag as? String ?: "")
        if (code.isNotEmpty()) small(R.drawable.ic_ai_code, "کپی کد") { copy(code) }
        small(R.drawable.ic_ai_share, "اشتراک پاسخ") { share(reply.text.toString()) }
        small(R.drawable.ic_ai_speak, "خواندن پاسخ") { SpeechQuick.speak(this, reply.text.toString()) }
        small(R.drawable.ic_ai_stop, "قطع خواندن") { SpeechQuick.stop() }
        small(R.drawable.ic_ai_retry, "پاسخ دوبارهٔ آخرین پرسش") {
            if (working == null) ChatStore.current.turns.lastOrNull()?.first?.let { q ->
                ChatStore.current.turns.removeAt(ChatStore.current.turns.lastIndex)
                show()
                submit(q)
            }
        }
        log.addView(HorizontalScrollView(this).apply { addView(row); isHorizontalScrollBarEnabled = false })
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
        if (actions && runCommand(question)) return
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
        sendState(true)
        bubble(question, true)
        val reply = bubble("در حال فکر کردن…", false)
        val thinking = android.animation.ObjectAnimator.ofFloat(reply, "alpha", 1f, 0.3f).apply {
            duration = 650; repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE; start()
        }
        val past = chat.turns.map { it.first to it.second.substringBefore("\n\nمنابع:") }
        val attached = chat.file
        val image = chat.image
        val name = if (AiModel.activeId(app) == AiModel.CUSTOM) AiModel.customName(app) else ""
        val sees = image != null && ModelInfo.seesImages(AiModel.activeId(app), name)
        val useWeb = web
        val readWhole = whole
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
                    runOnUiThread { if (!isDestroyed) { thinking.cancel(); reply.alpha = 1f; reply.text = styled(text); toBottom() } }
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
                        ChatLogic.prompt(past, question, material, hits, memory, limit), { cancel.get() }, {
                        partial = ChatLogic.clean(it)
                        progress(partial)
                    }, if (sees) listOf(image!!) else emptyList()))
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
                    if (working === cancel) { working = null; sendState(false) }
                    if (isDestroyed) return@runOnUiThread
                    thinking.cancel(); reply.alpha = 1f
                    reply.tag = full
                    reply.text = styled(full)
                    Linkify.addLinks(reply, Linkify.WEB_URLS)
                    if (reply.parent === log) {
                        answerActions(reply)
                        status.text = "زمان پاسخ: ${(System.currentTimeMillis() - start) / 1000} ثانیه"
                    }
                }
            }
        }.start()
    }

    /** پنل کناری گفت‌وگوها با جستجو. */
    private fun chatList() {
        val panel = android.app.Dialog(this)
        panel.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(page); setPadding(px(12), px(16), px(12), px(12))
        }
        val search = EditText(this).apply {
            hint = "جستجو در گفت‌وگوها"; textSize = 15f; setTextColor(ink); setHintTextColor(faded)
            background = shape(surface, 20); setPadding(px(14), px(10), px(14), px(10)); maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            list.removeAllViews()
            val q = search.text.toString().trim()
            val found = ChatStore.chats.filter { c -> q.isEmpty() || c.turns.any { q in it.first || q in it.second } }
            if (found.isEmpty()) list.addView(TextView(this).apply { text = "گفت‌وگویی نیست"; setTextColor(faded); setPadding(px(12), px(12), px(12), 0) })
            found.forEach { chat ->
                list.addView(TextView(this).apply {
                    text = chat.title(); textSize = 15f; setTextColor(ink); maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(px(12), px(12), px(12), px(12))
                    if (chat === ChatStore.current) background = shape(surface, 14)
                    setOnClickListener { ChatStore.open(chat); ChatStore.save(applicationContext); panel.dismiss(); show() }
                    setOnLongClickListener {
                        val menu = PopupMenu(this@AssistantChatActivity, this)
                        menu.menu.add("اشتراک").setOnMenuItemClickListener {
                            share(chat.turns.joinToString("\n\n") { "🧑 ${it.first}\n🤖 ${it.second}" }); true
                        }
                        menu.menu.add("حذف").setOnMenuItemClickListener {
                            val current = chat === ChatStore.current
                            ChatStore.delete(chat); ChatStore.save(applicationContext); render()
                            if (current) show()
                            true
                        }
                        menu.show(); true
                    }
                })
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = render()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        box.addView(pill("＋ گفت‌وگوی تازه") { ChatStore.new(); panel.dismiss(); show() })
        box.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, px(10), 0, px(10)) })
        box.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        render()
        panel.setContentView(box)
        panel.show()
        panel.window?.apply {
            setBackgroundDrawable(shape(page, 0))
            setGravity(Gravity.RIGHT)
            setLayout((resources.displayMetrics.widthPixels * 0.82).toInt(), -1)
        }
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
            setOnClickListener { ChatStore.current.file = null; ChatStore.current.image = null; ChatStore.save(applicationContext); showFile() }
        })
        AlertDialog.Builder(this).setTitle("تنظیمات گفت‌وگو").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("ذخیره") { _, _ -> ChatStore.setMemory(applicationContext, memory.text.toString().trim()) }
            .setNegativeButton("بستن", null).show()
    }

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        return try { c.inputStream.use { AttachReader.limited(it) } } finally { c.disconnect() }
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

    private fun attach(uri: Uri) {
        status.text = "در حال خواندن فایل…"
        val chat = ChatStore.current
        Thread {
            val result = runCatching {
                AttachReader.read(applicationContext, uri) { p -> runOnUiThread { status.text = p } }
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (result == null) { status.text = "فایل خوانده نشد"; return@runOnUiThread }
                chat.file = result.text
                chat.image = result.image
                ChatStore.save(applicationContext)
                status.text = ""
                showFile()
            }
        }.start()
    }

    private fun styled(source: String): CharSequence {
        val parsed = Markdown.parse(source)
        val out = android.text.SpannableString(parsed.text)
        fun set(span: Any, from: Int, to: Int) = out.setSpan(span, from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        parsed.spans.forEach {
            when (it.kind) {
                Markdown.Kind.BOLD -> set(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), it.start, it.end)
                Markdown.Kind.HEADING -> {
                    set(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), it.start, it.end)
                    set(android.text.style.RelativeSizeSpan(1.2f), it.start, it.end)
                }
                Markdown.Kind.CODE -> {
                    set(android.text.style.TypefaceSpan("monospace"), it.start, it.end)
                    set(android.text.style.BackgroundColorSpan(faded and 0x33FFFFFF), it.start, it.end)
                }
            }
        }
        return out
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chat", text))
        Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
    }

    /** نگه‌داشتن پیام خود: کپی، یا ویرایش و فرستادن دوباره از همان‌جا. */
    private fun messageMenu(view: View, text: String, index: Int) {
        val menu = PopupMenu(this, view)
        menu.menu.add("کپی").setOnMenuItemClickListener { copy(text); true }
        menu.menu.add("ویرایش و ارسال دوباره").setOnMenuItemClickListener {
            val turns = ChatStore.current.turns
            if (working == null && index < turns.size) {
                turns.subList(index, turns.size).clear()
                ChatStore.save(applicationContext)
                show()
                input.setText(text); input.setSelection(text.length); input.requestFocus()
            }
            true
        }
        menu.show()
    }
}
