package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import com.example.persianfontkeyboard.tvradio.TvRadioModule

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
    /** فقط کد خود برنامه پر می‌کند؛ برنامه‌های دیگر نمی‌توانند پرسشِ خودکار بفرستند. */
    companion object { var pendingPrompt: String? = null }

    private var tutor: String? = null

    private val addKnowledge = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        status.text = "افزودن به پوشهٔ دانش…"
        Thread {
            val done = uris.count { u -> runCatching { Knowledge.add(applicationContext, AttachReader.read(applicationContext, u) {}) }.isSuccess }
            runOnUiThread { status.text = "$done فایل به پوشهٔ دانش اضافه شد" }
        }.start()
    }

    private fun dialog() = android.app.AlertDialog.Builder(this)

    private fun knowledgeMenu() {
        val files = Knowledge.files(this)
        dialog().setTitle("پوشهٔ دانش (برای حذف، فایل را لمس کنید)")
            .setItems(files.map { it.name }.toTypedArray()) { _, i -> files[i].delete(); knowledgeMenu() }
            .setPositiveButton("افزودن فایل") { _, _ -> addKnowledge.launch(arrayOf("*/*")) }
            .setNegativeButton("بستن", null).show()
    }

    private fun pinMenu() {
        val pins = ChatPrefs.pins(this)
        if (pins.isEmpty()) { status.text = "پاسخی سنجاق نشده"; return }
        dialog().setTitle("پاسخ‌های سنجاق‌شده").setItems(pins.map { it.take(60).replace('\n', ' ') }.toTypedArray()) { _, i ->
            dialog().setMessage(pins[i]).setPositiveButton("کپی") { _, _ -> copy(pins[i]) }
                .setNeutralButton("برداشتن سنجاق") { _, _ -> ChatPrefs.pin(this, pins[i], false) }.show()
        }.show()
    }

    private fun followRow(items: List<String>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = FOLLOW }
        row.addView(TextView(this).apply { text = "پیشنهاد بعدی:"; textSize = 12f; setTextColor(faded) })
        val horizontal = ChatSettings.int(this, "suggestLayout", 0) == 1
        val box = if (horizontal) LinearLayout(this) else row
        if (horizontal) row.addView(HorizontalScrollView(this).apply { addView(box); isHorizontalScrollBarEnabled = false })
        items.forEach { q ->
            box.addView(pill("↩ $q") { if (working == null) ask(q) },
                LinearLayout.LayoutParams(-2, -2).apply { setMargins(px(3), px(3), px(3), px(3)) })
        }
        clearFollowUps()
        log.addView(row)
        toBottom()
    }

    private fun clearFollowUps() {
        for (i in log.childCount - 1 downTo 0) if (log.getChildAt(i).tag == FOLLOW) log.removeViewAt(i)
    }

    private fun suggest(question: String, answer: String) {
        if (!AiOnline.ready(this)) { followRow(ChatBlocks.followUps(question)); return }
        val chat = ChatStore.current
        val size = chat.turns.size
        status.text = "در حال ساختن پیشنهادها…"
        AiRuntime.executor.execute {
            val lines = runCatching {
                ChatLogic.clean(AiOnline.ask(applicationContext, ChatLogic.SYSTEM,
                    "کاربر پرسید: ${question.take(300)}\nسه درخواست کوتاه بعدی که به کار او می‌آید بنویس، هر کدام در یک خط و بدون شماره.\nپاسخ قبلی:\n" + answer.take(900)))
            }.getOrDefault("").lines().map { it.trim().trimStart('-', '•', '*', ' ') }.filter { it.length > 5 }.take(3)
            runOnUiThread {
                if (isDestroyed || chat !== ChatStore.current || chat.turns.size != size || working != null) return@runOnUiThread
                status.text = ""
                followRow(lines.ifEmpty { ChatBlocks.followUps(question) })
            }
        }
    }

    private val meeting = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { attach(listOf(it), "از این ضبط یک خلاصهٔ کوتاه، سپس نکته‌های مهم، تصمیم‌ها و فهرست کارها (با مسئول و مهلت، اگر گفته شده) را بنویس. چیزی از خودت اضافه نکن.") }
    }

    private fun startTutor() {
        val langs = listOf("انگلیسی" to "en-US", "عربی" to "ar-SA", "فرانسوی" to "fr-FR", "آلمانی" to "de-DE", "ترکی" to "tr-TR")
        android.app.AlertDialog.Builder(this).setTitle("کدام زبان را تمرین می‌کنیم؟")
            .setItems(langs.map { it.first }.toTypedArray()) { _, i ->
                ChatStore.new(); show()
                tutor = langs[i].first
                voice.stop(); voice.lang = langs[i].second; voice.toggle()
                status.text = "حالت معلم ${langs[i].first}؛ برای خروج، از منوی + دوباره بزنید"
            }.showPersian()
    }

    /** گفت‌وگویی که اکنون روی صفحه است (برای پیش‌نویس). */
    private var shown: ChatStore.Chat? = null
    private var filter = ""
    private var password = ""

    private val backupTo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val secret = password
        password = ""
        if (uri == null || secret.isEmpty()) return@registerForActivityResult
        status.text = "در حال رمز کردن…"
        Thread {
            val result = runCatching {
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(ChatBackup.export(applicationContext, secret)) }
            }
            runOnUiThread { status.text = if (result.isSuccess) "پشتیبان ذخیره شد" else "پشتیبان ذخیره نشد: ${result.exceptionOrNull()?.message}" }
        }.start()
    }

    private val restoreFrom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        askPassword("گذرواژهٔ پشتیبان", confirm = false) { secret ->
            status.text = "در حال بازیابی…"
            Thread {
                val result = runCatching {
                    val bytes = contentResolver.openInputStream(uri)!!.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(65_536)
                        while (true) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            require(out.size() <= ChatBackup.MAX_BYTES) { "فایل بیش از حد بزرگ است" }
                        }
                        out.toByteArray()
                    }
                    ChatBackup.restore(applicationContext, bytes, secret)
                }
                runOnUiThread {
                    status.text = result.fold({ "$it گفت‌وگو بازیابی شد" }, { "بازیابی نشد: ${it.message}" })
                }
            }.start()
        }
    }

    private fun askPassword(title: String, confirm: Boolean, done: (String) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(24), px(8), px(24), 0) }
        fun field(hintText: String) = EditText(this).apply {
            hint = hintText; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            box.addView(this)
        }
        val first = field("گذرواژه")
        val second = if (confirm) field("تکرار گذرواژه") else null
        dialog().setTitle(title).setView(box)
            .setMessage(if (confirm) "اگر گذرواژه را فراموش کنید، پشتیبان باز نمی‌شود. فایل‌های پیوست داخل آن نیستند." else null)
            .setPositiveButton("ادامه") { _, _ ->
                val value = first.text.toString()
                when {
                    confirm && value.length < 6 -> status.text = "گذرواژه دست‌کم ۶ نویسه باشد"
                    second != null && second.text.toString() != value -> status.text = "دو گذرواژه یکی نیستند"
                    value.isNotEmpty() -> done(value)
                }
            }
            .setNegativeButton("لغو", null).show()
    }

    private fun startTemp() {
        ChatStore.new()
        ChatStore.current.temp = true
        show()
    }

    /** نسخه‌ای از گفت‌وگو تا همین نوبت؛ اصلی دست نمی‌خورد. */
    private fun branch(last: Int) {
        val from = ChatStore.current
        if (working != null || last !in from.turns.indices) return
        ChatStore.keep(from)
        ChatStore.new()
        val chat = ChatStore.current
        chat.turns.addAll(from.turns.subList(0, last + 1))
        from.files.forEach { (i, v) -> if (i <= last) chat.files[i] = v }
        chat.file = from.file; chat.image = from.image; chat.media = from.media
        chat.folder = from.folder; chat.tags = from.tags
        chat.temp = from.temp
        chat.branch = true
        ChatStore.save(applicationContext)
        show()
        status.text = "🌿 شاخهٔ تازه؛ گفت‌وگوی قبلی سر جایش است"
    }

    /** در منوی انتخاب متنِ پاسخ، «دربارهٔ این بپرس» می‌افزاید. */
    private fun askAbout(view: TextView) {
        view.customSelectionActionModeCallback = object : android.view.ActionMode.Callback {
            override fun onCreateActionMode(mode: android.view.ActionMode, menu: android.view.Menu): Boolean {
                menu.add(0, 9200, 0, "دربارهٔ این بپرس")
                return true
            }
            override fun onPrepareActionMode(mode: android.view.ActionMode, menu: android.view.Menu) = false
            override fun onActionItemClicked(mode: android.view.ActionMode, item: android.view.MenuItem): Boolean {
                if (item.itemId != 9200) return false
                val a = minOf(view.selectionStart, view.selectionEnd).coerceAtLeast(0)
                val b = maxOf(view.selectionStart, view.selectionEnd).coerceAtMost(view.text.length)
                if (b > a) {
                    input.setText("دربارهٔ این بخش «${view.text.substring(a, b).trim().take(500)}»: ")
                    input.setSelection(input.text.length)
                    input.requestFocus()
                }
                mode.finish()
                return true
            }
            override fun onDestroyActionMode(mode: android.view.ActionMode) {}
        }
    }

    private fun compare() {
        val question = input.text.toString().trim().ifEmpty { ChatStore.current.turns.lastOrNull()?.first.orEmpty() }
        if (question.isEmpty()) { status.text = "اول پرسش را بنویسید"; return }
        if (working != null) return
        val chat = ChatStore.current
        val past = chat.turns.map { it.first to it.second.substringBefore("\n\nمنابع:") }
        ChatCompare.show(this, question, past,
            start = { working = it; sendState(true) },
            end = { if (working === it) { working = null; sendState(false) } },
            use = { answer ->
                if (chat === ChatStore.current) {
                    // اگر دکمه پیش از پایان مدل دوم زده شود، مدل دوم لغو شده است
                    working = null; sendState(false)
                    input.setText("")
                    local(question, answer)
                }
            })
    }

    private fun organize(chat: ChatStore.Chat, done: () -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(24), px(8), px(24), 0) }
        val folders = ChatStore.chats.map { it.folder }.filter { it.isNotEmpty() }.distinct()
        val folder = AutoCompleteTextView(this).apply {
            hint = "پوشه (خالی = بدون پوشه)"; setText(chat.folder); threshold = 0; maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT
            setAdapter(ArrayAdapter(this@AssistantChatActivity, android.R.layout.simple_dropdown_item_1line, folders))
            setOnClickListener { showDropDown() }
            box.addView(this)
        }
        val tags = EditText(this).apply { hint = "برچسب‌ها، با ویرگول"; setText(chat.tags); box.addView(this) }
        dialog().setTitle("پوشه و برچسب").setView(box)
            .setPositiveButton("ذخیره") { _, _ ->
                chat.folder = folder.text.toString().trim().take(30)
                chat.tags = tags.text.toString().trim().take(120)
                ChatStore.save(applicationContext)
                done()
            }
            .setNegativeButton("لغو", null).show()
    }

    private val MINE = Any()
    private val FOLLOW = Any()
    /** درخواست ویرایشگر است و پاسخش باید خودکار برگردد. */
    private var autoReturn = false
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var log: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var send: ImageButton
    private lateinit var modelPill: TextView
    private lateinit var greeting: LinearLayout
    private lateinit var fileChip: TextView
    private var web: Boolean
        get() = ChatSettings.flag(this, "web", false)
        set(value) = ChatSettings.set(this, "web", value)
    private var whole = false
    private var actions: Boolean
        get() = ChatSettings.flag(this, "actions", true)
        set(value) = ChatSettings.set(this, "actions", value)
    /** پاسخی که در حال ساخت است؛ null یعنی مدل آزاد است. */
    private var working: AtomicBoolean? = null

    private fun cameraUri() = androidx.core.content.FileProvider.getUriForFile(
        this, "$packageName.fileprovider", java.io.File(cacheDir, "assistant_camera.jpg"))
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) attach(listOf(cameraUri())) }
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) shoot() }
    private fun shoot() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            cameraPermission.launch(android.Manifest.permission.CAMERA)
        else runCatching { camera.launch(cameraUri()) }.onFailure { status.text = "برنامهٔ دوربین پیدا نشد" }
    }

    /** از منوی انتخاب متنِ ویرایشگر باز شده است (فقط از خود برنامه). */
    private val fromEditor get() = callingActivity?.packageName == packageName && intent.hasExtra("editor_text")

    private fun editorRequest() {
        if (!fromEditor) return
        val text = intent.getStringExtra("editor_text").orEmpty().take(6000)
        val order = intent.getStringExtra("editor_order").orEmpty()
        ChatStore.new(); show()
        if (order.isEmpty()) { input.setText("\n\n$text"); input.setSelection(0); input.requestFocus() }
        else if (!ChatSettings.flag(this, "starAutoSend", true)) { input.setText("$order\n$text"); input.requestFocus() }
        else if (working == null) {
            autoReturn = ChatSettings.int(this, "apply", ChatSettings.APPLY_ASK) != ChatSettings.APPLY_ASK
            ask("$order فقط متن نهایی را بده:\n$text")
        }
    }

    private fun prompts() = getSharedPreferences("assistant_prompts", MODE_PRIVATE).getStringSet("list", null)?.sorted()
        ?: listOf("یک نامهٔ اداری بنویس دربارهٔ ", "این متن را غلط‌گیری کن: ", "این متن را خلاصه کن: ")

    private fun savePrompts(list: List<String>) =
        getSharedPreferences("assistant_prompts", MODE_PRIVATE).edit().putStringSet("list", list.toSet()).apply()

    /** دستورهای آماده؛ با نوشتن «/» یا از دکمهٔ ＋ باز می‌شود. */
    private fun promptMenu() {
        val list = prompts()
        val menu = PopupMenu(this, input)
        list.forEach { p -> menu.menu.add(p).setOnMenuItemClickListener { input.setText(p); input.setSelection(p.length); true } }
        menu.menu.add("＋ افزودن دستور").setOnMenuItemClickListener {
            val box = EditText(this)
            android.app.AlertDialog.Builder(this).setTitle("دستور تازه").setView(box)
                .setPositiveButton("ذخیره") { _, _ -> box.text.toString().trim().let { if (it.isNotEmpty()) savePrompts(list + it) } }
                .setNegativeButton("لغو", null).showPersian()
            true
        }
        menu.menu.add("حذف دستور…").setOnMenuItemClickListener {
            android.app.AlertDialog.Builder(this).setTitle("کدام حذف شود؟")
                .setItems(list.toTypedArray()) { _, i -> savePrompts(list - list[i]) }.showPersian()
            true
        }
        menu.show()
    }

    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) attach(uris.take(8)) }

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
                    if (!TvRadioModule.handles(this@AssistantChatActivity, name)) startActivity(Intent().setClassName(this@AssistantChatActivity, "com.example.persianfontkeyboard.$name")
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

    override fun onStop() {
        voice.stop(); voiceMessage.cancel(); speakNext = false
        ChatStore.save(applicationContext)
        super.onStop()
    }

    private val dark by lazy { ThemeManager.isDark(this) }
    private fun tone(light: Long, night: Long) = (if (dark) night else light).toInt()
    private val swatch by lazy { ThemeManager.currentTheme(this).let { if (dark) it.darkSwatch else it.lightSwatch } }
    private val page by lazy { swatch[0] }
    private val surface by lazy { swatch[1] }
    private val ink by lazy { tone(0xFF28261F, 0xFFEDE9E0) }
    private val faded by lazy { tone(0xFF77726A, 0xFFA8A297) }
    private val accent by lazy { swatch[3] }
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
            text = "$hello ${ChatSettings.name(this@AssistantChatActivity)}\nچطور کمکتان کنم؟"; textSize = 28f; setTextColor(ink); gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.SERIF
            setPadding(0, 0, 0, px(20))
        })
        listOf(
            "✍️ کمک در نوشتن" to "کمکم کن یک متن بنویسم دربارهٔ ",
            "🌐 ترجمه" to "این متن را به انگلیسی ترجمه کن: ",
            "💡 ایده‌پردازی" to "چند ایده بده برای ",
            "📄 خلاصهٔ فایل" to "",
            "🪄 ساخت پرامپت" to "یک پرامپت حرفه‌ای و کامل، آمادهٔ کپی، بنویس برای: ",
            "📋 برنامه‌ریزی" to "یک برنامهٔ مرحله‌به‌مرحله بده برای: "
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
        listOf("این تصویر را توضیح بده", "نکته‌های مهم فایل را فهرست کن", "ادامه بده", "این را به میخی بنویس", "خلاصه کن", "ساده‌تر توضیح بده", "به انگلیسی ترجمه کن", "برو به تلویزیون", "باتری چقدره").forEach { text ->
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
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                shown?.draft = s?.toString().orEmpty().take(8000)
                if (s?.toString() == "/" && input.isAttachedToWindow) promptMenu()
            }
        })
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        composer.addView(bar)
        lateinit var plus: ImageButton
        plus = icon(R.drawable.ic_ai_plus, "پیوست و ابزارها", ink) { tools(plus) }
        bar.addView(plus)
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // دکمهٔ دستیار صوتی (AssistantHost) اینجا می‌نشیند
        bar.addView(LinearLayout(this).apply { tag = "voice_mic_row"; gravity = Gravity.CENTER_VERTICAL })
        bar.addView(pill("🎤 وویس") { if (working == null) { voice.stop(); SpeechQuick.stop(); voiceMessage.toggle() } })
        bar.addView(icon(R.drawable.ic_ai_wave, "گفت‌وگوی صوتی") { voice.toggle() })
        send = icon(R.drawable.ic_ai_send, "ارسال", if (dark) page else surface, 42) {
            val running = working
            if (running != null) running.set(true)
            else { speakNext = false; submit(input.text.toString().trim()) }
        }.apply { background = shape(accent, 21) }
        bar.addView(send)
        setContentView(root)
        show()
        val auto = pendingPrompt; pendingPrompt = null
        if (savedInstanceState == null && auto != null) { ChatStore.new(); show(); ask(auto) }
        if (savedInstanceState == null) { shared(); editorRequest(); if (intent.getBooleanExtra("start_voice", false)) send.post { voice.toggle() } }
        send.post { if (ChatSettings.name(this).isBlank()) ChatSettings.requireName(this) { refreshGreeting() } }
    }

    private fun refreshGreeting() {
        (greeting.getChildAt(0) as? TextView)?.let {
            it.text = "${it.text.toString().substringBefore('\n').trim()} ${ChatSettings.name(this)}\nچطور کمکتان کنم؟"
        }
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
        item("گرفتن عکس با دوربین") { shoot() }
        item("🕶 گفت‌وگوی موقت", ChatStore.current.temp) { if (ChatStore.current.temp) { ChatStore.new(); show() } else startTemp() }
        item("⚖ مقایسهٔ دو مدل") { compare() }
        item("💾 پشتیبان‌گیری رمزدار") {
            askPassword("پشتیبان‌گیری", confirm = true) { password = it; backupTo.launch("dabireh-chats.dbchat") }
        }
        item("♻ بازیابی پشتیبان") { restoreFrom.launch(arrayOf("*/*")) }
        item("🔎 جستجو در همین گفت‌وگو") { findInChat() }
        item("📄 PDF کل گفت‌وگو") { exportChat() }
        item("✨ کار با کل گفت‌وگو…") { wholeChat() }
        item("🌍 زبان پاسخ", ChatSettings.int(this, "answerLang", 0) != 0) { answerLanguage() }
        item("📚 پوشهٔ دانش من") { knowledgeMenu() }
        item("📌 پاسخ‌های سنجاق‌شده") { pinMenu() }
        item("📌 سنجاق این گفت‌وگو", ChatStore.current.pinned) { ChatStore.current.pinned = !ChatStore.current.pinned; ChatStore.save(applicationContext) }
        item("🎭 شخصیت دستیار") {
            dialog().setSingleChoiceItems(ChatPrefs.PERSONAS.map { it.first }.toTypedArray(), ChatPrefs.persona(this)) { d, i -> ChatPrefs.setPersona(this, i); d.dismiss() }.show()
        }
        item("📝 خلاصهٔ وویس یا جلسه") { meeting.launch(arrayOf("audio/*", "video/*")) }
        item("🎓 معلم زبان صوتی", tutor != null) {
            if (tutor == null) startTutor() else { tutor = null; voice.stop(); voice.lang = "fa-IR"; status.text = "" }
        }
        item("همیشه پاسخ را بلند بخوان", autoRead) { getSharedPreferences("assistant_voice", MODE_PRIVATE).edit().putBoolean("auto", !autoRead).apply() }
        item("جستجو در مرورگر گوشی") {
            val q = input.text.toString().trim().ifEmpty { ChatStore.current.turns.lastOrNull()?.first.orEmpty() }
            if (q.isEmpty()) status.text = "اول پرسش را بنویسید"
            else runCatching {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
            }.onFailure { status.text = "مرورگری پیدا نشد" }
        }
        item("دستورهای آماده  /") { promptMenu() }
        item("🧠 پژوهش عمیق (چندمرحله‌ای، کندتر)", deep) {
            deep = !deep
            status.text = if (deep) "پژوهش عمیق روشن است؛ پاسخ چند برابر بیشتر طول می‌کشد" else ""
        }
        item("جستجوی وب", web) {
            web = !web
            status.text = if (web) "پرسش شما (نه فایل) جستجو و صفحه‌های نتیجه با اینترنت گوشی باز می‌شوند" else ""
        }
        item("اجرای دستورها", actions) { actions = !actions }
        item("خواندن کل فایل", whole) { whole = !whole }
        item("مدل‌های هوش مصنوعی") { AiModelUi.show(this) }
        item("☁ مدل آنلاین (کلید شخصی)", AiOnline.enabled(this)) { AiOnline.settings(this) }
        item("🪄 ساخت پرامپت حرفه‌ای") { input.setText("یک پرامپت حرفه‌ای و کامل، آمادهٔ کپی، بنویس برای: "); input.setSelection(input.text.length) }
        item("تنظیمات گفت‌وگو") { options() }
        menu.show()
    }

    private fun showModel() {
        val id = AiModel.activeId(this)
        modelPill.text = when {
            !AiModel.isInstalled(this, id) -> "انتخاب مدل ▾"
            AiModel.isCustom(id) -> "${AiModel.customName(this, id).take(24)} ▾"
            else -> "${AiModel.title(id)} ▾"
        }
    }

    private fun showFile() {
        val file = ChatStore.current.file.takeIf { ChatStore.current.pending }
        fileChip.visibility = if (file == null) View.GONE else View.VISIBLE
        fileChip.text = "${file?.lineSequence()?.first()?.take(80)}   ✕"
        val thumb = ChatStore.current.image?.takeIf { file != null }?.let {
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
        if (shown !== chat) {
            val old = shown
            shown = chat
            if (old != null) { ChatStore.keep(old); ChatStore.save(applicationContext) }
            input.setText(chat.draft)
            input.setSelection(input.text.length)
        }
        greeting.visibility = if (chat.turns.isEmpty()) View.VISIBLE else View.GONE
        chat.turns.forEachIndexed { i, turn ->
            chat.files[i]?.let { fileCard(it) }
            bubble(turn.first, true); answer(bubble("", false), turn.second)
        }
        status.text = if (chat.temp) "🕶 گفت‌وگوی موقت؛ ذخیره نمی‌شود" else ""
        showModel()
        showFile()
    }

    private fun bubble(text: String, mine: Boolean): TextView {
        greeting.visibility = View.GONE
        if (mine) clearFollowUps()
        val view = TextView(this).apply {
            this.text = if (mine) text else styled(text); tag = text; textSize = chatSize(); setTextColor(ink); setLineSpacing(0f, 1.25f)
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
            else { setTextIsSelectable(true); askAbout(this); setPadding(px(6), px(8), px(6), px(4)) }
        }
        val place = LinearLayout.LayoutParams(if (mine) -2 else -1, -2).apply {
            gravity = if (mine) Gravity.RIGHT else Gravity.LEFT
            setMargins(if (mine) px(48) else 0, px(8), 0, px(2))
        }
        log.addView(view, place)
        toBottom()
        return view
    }

    private var reading = false

    /** «نشانی\tنام» برای هر فیلم یا صدا؛ اگر دسترسی ماندگار نشود، نسخه‌ای در برنامه نگه داشته می‌شود. */
    private fun keepMedia(uri: Uri): String? {
        var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
        runCatching { contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) ?: name
        } }
        val type = runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty()
        val known = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "ts", "m4v", "flv", "mp3", "m4a", "ogg", "opus", "wav", "aac", "flac")
        if (!type.startsWith("video/") && !type.startsWith("audio/") && name.substringAfterLast('.', "").lowercase() !in known) return null
        val label = name.replace('\n', ' ').replace('\t', ' ')
        val kept = runCatching { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        val copy = if (kept) null else runCatching {
            val dir = java.io.File(noBackupFilesDir, "assistant_video").apply { mkdirs() }
            val file = java.io.File(dir, "${System.nanoTime()}.${name.substringAfterLast('.', "mp4").take(5)}")
            contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            file.path
        }.getOrNull()
        return "${copy ?: uri}\t$label"
    }

    private fun fileCard(info: String) {
        greeting.visibility = View.GONE
        val name = info.substringBefore('\n')
        val parts = info.split('\n')
        val list = parts.drop(2).filter { it.isNotEmpty() }.map { it.substringBefore('\t') to it.substringAfter('\t', name) }
        val media = list.firstOrNull()?.first
        val details = {
            val chat = ChatStore.current
            val current = chat.file?.takeIf { it.lineSequence().first().take(80) == name }
            val box = dialog().setTitle(name)
                .setMessage(current?.take(4000) ?: "متن این فایل دیگر در حافظهٔ گفت‌وگو نیست.")
                .setPositiveButton("بستن", null)
            if (current != null) box.setNeutralButton("حذف از حافظهٔ گفت‌وگو") { _, _ ->
                chat.file = null; chat.image = null; chat.media = null; chat.pending = false
                ChatStore.save(applicationContext); showFile()
            }
            box.show()
            Unit
        }
        val card = ChatCards.file(this, ink, surface, name, parts.getOrNull(1)?.ifEmpty { null }) {
            if (media != null) play(media, name) else details()
        }
        if (media != null) card.setOnLongClickListener { details(); true }
        log.addView(card, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.RIGHT; setMargins(px(48), px(8), 0, px(2)) })
        val actions = LinearLayout(this)
        list.forEachIndexed { i, (uri, title) ->
            actions.addView(pill(if (list.size == 1) "▶ پخش، زیرنویس و دوبله" else "▶ ${i + 1}. ${title.take(24)}") { play(uri, title) })
            if (uri.startsWith("content:")) actions.addView(pill("↗ برنامهٔ دیگر") { openOutside(uri) })
        }
        fun quick(label: String, prompt: String) = actions.addView(pill(label) {
            if (working != null) return@pill
            if (ChatStore.current.file?.lineSequence()?.first()?.take(80) != name) {
                status.text = "متن این فایل دیگر در حافظهٔ گفت‌وگو نیست"; return@pill
            }
            val old = whole; whole = true; ask(prompt); whole = old
        })
        quick("📝 خلاصه", "این فایل را کامل خلاصه کن.")
        quick("📌 نکته‌ها", "نکته‌های مهم این فایل را فهرست کن.")
        quick("🌍 ترجمه", "متن این فایل را روان به فارسی ترجمه کن؛ اگر فارسی است به انگلیسی.")
        val strip = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(actions) }
        log.addView(strip, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.RIGHT })
        toBottom()
    }

    /** برای قالبی که پخش‌کنندهٔ برنامه باز نمی‌کند. */
    private fun openOutside(uri: String) {
        val parsed = Uri.parse(uri)
        runCatching {
            val view = android.content.Intent(android.content.Intent.ACTION_VIEW)
                .setDataAndType(parsed, contentResolver.getType(parsed) ?: "video/*")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(android.content.Intent.createChooser(view, "باز کردن با"))
        }.onFailure { status.text = "فایل باز نشد؛ دوباره پیوستش کنید" }
    }

    /** همان پخش‌کنندهٔ «استودیو فیلم، زیرنویس و دوبله» با همهٔ تنظیماتش. */
    private fun play(uri: String, title: String) {
        voice.stop()
        val player = com.example.persianfontkeyboard.LiveMoviePlayerActivity::class.java
        val local = uri.startsWith("/")
        runCatching {
            startActivity(android.content.Intent(this, player)
                .putExtra(com.example.persianfontkeyboard.LiveMoviePlayerActivity.EXTRA_MODE, if (local) com.example.persianfontkeyboard.LiveMoviePlayerActivity.MODE_FILE else com.example.persianfontkeyboard.LiveMoviePlayerActivity.MODE_URI)
                .putExtra(if (local) com.example.persianfontkeyboard.LiveMoviePlayerActivity.EXTRA_FILE else com.example.persianfontkeyboard.LiveMoviePlayerActivity.EXTRA_URI, uri)
                .putExtra(com.example.persianfontkeyboard.LiveMoviePlayerActivity.EXTRA_TITLE, title))
        }.onFailure { status.text = "فایل باز نشد؛ دوباره پیوستش کنید" }
    }

    private fun chatSize() = listOf(14f, 16f, 19f)[ChatSettings.int(this, "textSize", 1).coerceIn(0, 2)]

    /** متن ساده و تمیز پاسخ، بدون منابع و مراحل. */
    private fun plain(full: String) = Markdown.parse(ChatCards.parse(full).body).text.trim()

    /** بدنهٔ پاسخ دیده می‌شود؛ مراحل و منابع جمع‌شده می‌مانند. */
    private fun answer(reply: TextView, full: String) {
        val a = ChatCards.parse(full)
        reply.tag = full
        val segments = ChatBlocks.split(a.body)
        val first = segments.firstOrNull()?.takeIf { !it.isBlock }
        reply.text = styled(first?.text ?: if (segments.isEmpty()) a.body else "")
        reply.visibility = if (first == null && segments.isNotEmpty()) View.GONE else View.VISIBLE
        Linkify.addLinks(reply, Linkify.WEB_URLS)
        cite(reply, a.sources)
        if (a.steps.isNotEmpty() && ChatSettings.flag(this, "showSteps", true)) {
            val panel = ChatCards.Panel(this, ink)
            panel.title("✓ ${a.steps.size} مرحله")
            val spent = a.steps.last().substringAfter("آماده شد در ", "")
            if (spent.isNotEmpty()) panel.time = "⏱ $spent"
            a.steps.forEach { panel.add(it) }
            if (ChatSettings.flag(this, "stepsOpen", false)) panel.open()
            log.addView(panel.view, log.indexOfChild(reply))
        }
        segments.drop(if (first == null) 0 else 1).forEach { s ->
            val view = if (s.isBlock) ChatCards.block(this, ink, surface, s.label, s.text, listOf<Pair<String, () -> Unit>>(
                "📋 کپی" to { copy(s.text) }, "📝 به ویرایشگر" to { toEditor(s.text) }))
            else TextView(this).apply {
                text = styled(s.text); textSize = chatSize(); setTextColor(ink); setTextIsSelectable(true)
                setLinkTextColor(accent); Linkify.addLinks(this, Linkify.WEB_URLS); setPadding(px(6), px(6), px(6), px(4))
                cite(this, a.sources)
                askAbout(this)
            }
            log.addView(view, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, px(4), 0, px(4)) })
        }
        if (a.sources.isNotEmpty()) log.addView(ChatCards.sources(this, ink, a.sources))
        answerActions(reply)
    }

    /** شمارهٔ [n] در متن، منبع همان شماره را باز می‌کند. */
    private fun cite(view: TextView, sources: List<Pair<String, String>>) {
        val text = android.text.SpannableString(view.text)
        var any = false
        Regex("\\[([0-9۰-۹]{1,2})]").findAll(text).forEach { m ->
            val n = m.groupValues[1].map { Character.digit(it, 10) }.fold(0) { all, d -> all * 10 + d }
            val url = sources.getOrNull(n - 1)?.second ?: return@forEach
            text.setSpan(android.text.style.URLSpan(url), m.range.first, m.range.last + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            any = true
        }
        if (!any) return
        view.text = text
        view.movementMethod = android.text.method.LinkMovementMethod.getInstance()
    }

    private fun sendBack(text: String, keep: Boolean) {
        setResult(RESULT_OK, android.content.Intent().putExtra("result", text).putExtra("keep", keep))
        finish()
    }

    /** ارسال پاسخ به ویرایشگر اصلی برنامه. */
    private fun toEditor(text: String) {
        voice.stop()
        val names = if (fromEditor) arrayOf("جایگزین متن من", "متن من بماند و زیر آن اضافه شود")
            else arrayOf("در جای مکان‌نما", "به انتهای متن", "جایگزین کل متن")
        dialog().setTitle("ارسال به ویرایشگر اصلی").setItems(names) { _, i ->
            if (fromEditor) sendBack(text, i == 1) else KeyboardAi.send(this, i, text)
        }.show()
    }

    private fun toBottom() = scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }

    private fun answerActions(reply: TextView) {
        val row = LinearLayout(this)
        fun small(res: Int, description: String, action: () -> Unit) = row.addView(icon(res, description, size = 38, action = action))
        fun answerText() = plain(reply.tag as? String ?: "")
        small(R.drawable.ic_ai_edit, "ارسال به ویرایشگر") { toEditor(answerText()) }
        val extras = LinearLayout(this)
        extras.addView(pill("📝 ارسال به ویرایشگر") { toEditor(answerText()) })
        extras.addView(pill("🏺 خط باستانی") {
            voice.stop()
            AncientWrite.show(this, answerText(), listOf("📝 ارسال به ویرایشگر" to { r: String -> toEditor(r) }))
        })
        if (fromEditor) extras.addView(pill("🔍 تغییرها") {
            val changes = KeyboardAi.colored(intent.getStringExtra("editor_text").orEmpty(), answerText())
            dialog().setTitle("تغییرها نسبت به متن شما").setMessage(changes ?: "متن برای مقایسه بلند است")
                .setPositiveButton("بستن", null).show()
        })
        extras.addView(pill("📌 سنجاق") { ChatPrefs.pin(this, answerText(), true); status.text = "سنجاق شد" })
        extras.addView(pill("📖 خواندن و نقل‌قول") {
            voice.stop()
            SentenceReader.show(this, answerText()) { q -> input.setText("دربارهٔ این بخش «$q»: "); input.setSelection(input.text.length); input.requestFocus() }
        })
        extras.addView(pill("🔁 پاسخ دوباره") { regenerate(reply) })
        extras.addView(pill("✨ تغییر پاسخ") { rewrite(reply) })
        extras.addView(pill("🌿 شاخه") { branch(ChatStore.current.turns.indexOfFirst { it.second == reply.tag }) })
        extras.addView(pill("💡 پرسش بعدی") {
            if (working == null) suggest(ChatStore.current.turns.lastOrNull()?.first.orEmpty(), answerText())
        })
        log.addView(HorizontalScrollView(this).apply { addView(extras) })
        // مدل یک بار دیگر جواب خودش را می‌سنجد و بهترش می‌کند
        row.addView(pill("🔍 بازبینی") {
            if (working == null) ask("پاسخ قبلی‌ات را با دقت بازبینی کن؛ اشتباه‌ها و کمبودهایش را درست کن و فقط پاسخ بهترشده را بنویس.")
        })
        small(R.drawable.ic_ai_pdf, "PDF کن") { AnswerExport.pdf(this, answerText()) }
        small(R.drawable.ic_ai_image, "عکس‌نوشته بساز") { AnswerExport.card(this, answerText()) }
        small(R.drawable.ic_ai_copy, "کپی پاسخ") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("answer", answerText()))
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
        }
        val code = Markdown.codeBlocks(reply.tag as? String ?: "")
        if (code.isNotEmpty()) small(R.drawable.ic_ai_code, "کپی کد") { copy(code) }
        small(R.drawable.ic_ai_share, "اشتراک پاسخ") { share(answerText()) }
        small(R.drawable.ic_ai_speak, "خواندن پاسخ") { SpeechQuick.speak(this, answerText()) }
        small(R.drawable.ic_ai_stop, "قطع خواندن") { SpeechQuick.stop() }
        small(R.drawable.ic_ai_retry, "پاسخ دوبارهٔ آخرین پرسش") { regenerate(reply) }
        log.addView(HorizontalScrollView(this).apply { addView(row); isHorizontalScrollBarEnabled = false })
        val last = ChatStore.current.turns.lastOrNull()
        if (ChatSettings.int(this, "suggest", 1) != 0 && last != null && last.second == reply.tag) followRow(ChatBlocks.followUps(last.first))
        toBottom()
    }

    /** فقط آخرین پاسخ؛ فایلِ همان پیام هم دوباره فرستاده می‌شود. */
    private fun regenerate(reply: TextView) {
        val chat = ChatStore.current
        val last = chat.turns.lastOrNull()
        if (working != null || reading || last == null || last.second != reply.tag) {
            status.text = "فقط آخرین پاسخ را می‌توان دوباره ساخت"
            return
        }
        val index = chat.turns.lastIndex
        if (chat.file != null && chat.files[index]?.substringBefore('\n') == chat.file?.lineSequence()?.first()?.take(80)) chat.pending = true
        if (chat.pending) chat.files.remove(index)
        chat.turns.removeAt(index)
        show(); ask(last.first)
    }

    private fun share(text: String) =
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    private fun finishTurn(chat: ChatStore.Chat, question: String, answer: String) {
        chat.turns.add(question to answer)
        ChatStore.save(applicationContext)
        if (!isDestroyed) voice.answered(answer, speakNext || autoRead)
        speakNext = false
    }

    private fun local(question: String, answer: String) {
        bubble(question, true)
        answer(bubble("", false), answer)
        finishTurn(ChatStore.current, question, answer)
    }

    private fun submit(question: String) {
        if (working != null) return
        if (reading) { status.text = "فایل هنوز در حال خواندن است…"; return }
        val pending = ChatStore.current.pending
        if (question.isEmpty() && !pending) return
        if (ChatSettings.name(this).isBlank()) {
            input.setText(question)
            ChatSettings.requireName(this) { refreshGreeting(); submit(question) }
            return
        }
        input.setText("")
        // پیام همراه فایل همیشه به مدل می‌رود
        if (pending) { ask(question.ifEmpty { "این فایل را بررسی کن و خلاصه‌اش را بگو." }); return }
        if (tutor != null) { ask(question); return }
        (QuickCalc.answer(question) ?: QuickDate.answer(question))?.let { local(question, it); return }
        if (actions) QuickReminder.run(this, question)?.let { local(question, it); return }
        DabirehBridge.run(this, question, ChatStore.current.turns.lastOrNull()?.second?.let { ChatCards.parse(it).body })?.let {
            local(question, it)
            return
        }
        DabirehWrite.handle(applicationContext, question)?.let { local(question, it.message); return }
        ScriptRequest.answer(question, ChatStore.current.turns.lastOrNull()?.second?.let { ChatCards.parse(it).body })?.let {
            local(question, it)
            return
        }
        Regex("^(?:یادت باشه|یادت باشد|به خاطر بسپار)(?: که)?[\\s:،]+(.+)$", RegexOption.DOT_MATCHES_ALL).find(question)?.let {
            if (ChatStore.current.temp) { local(question, "در گفت‌وگوی موقت چیزی به حافظه سپرده نمی‌شود."); return }
            ChatStore.remember(applicationContext, it.groupValues[1].trim())
            local(question, "یادم می‌ماند. از ⚙️ می‌توانید ببینید یا پاک کنید.")
            return
        }
        com.example.persianfontkeyboard.translate.AiTranslateCommand.parse(question)?.let { r ->
            val chat = ChatStore.current
            status.text = "در حال ترجمه…"
            Thread {
                val out = com.example.persianfontkeyboard.translate.AiTranslateCommand.run(applicationContext, r)
                runOnUiThread { if (!isDestroyed && chat === ChatStore.current) { status.text = ""; local(question, out) } }
            }.start()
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
            .setPositiveButton("بله") { _, _ -> run() }.setNegativeButton("نه", null).showPersian()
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

    private var deep: Boolean
        get() = ChatSettings.flag(this, "deep", false)
        set(value) = ChatSettings.set(this, "deep", value)

    /** پرسش را به چند گام می‌شکند و برای هر گام یادداشت می‌سازد (از وب یا خود مدل). فقط روی نخ مدل. */
    private fun research(app: android.content.Context, question: String, useWeb: Boolean, stopped: () -> Boolean,
                         sources: MutableList<String>, progress: (String) -> Unit): String {
        fun model(prompt: String) = ChatLogic.clean(AiOnline.ask(app, ChatLogic.SYSTEM, prompt, stopped))
        progress("🧠 برنامه‌ریزی…")
        val steps = model("برای پاسخ به این پرسش سه زیرپرسش کوتاه بنویس، هر کدام در یک خط و بدون توضیح:\n${question.take(500)}")
            .lines().map { it.trim().trimStart('-', '•', '*', '.', ')', ' ', '1', '2', '3', '۱', '۲', '۳').trim() }
            .filter { it.length > 5 }.take(3)
        val notes = StringBuilder()
        steps.forEachIndexed { i, step ->
            if (stopped()) return notes.toString()
            progress("🔎 گام ${i + 1} از ${steps.size}: $step")
            val hits = if (useWeb) runCatching { search(step).take(4) }.getOrDefault(emptyList()) else emptyList()
            hits.forEach { sources.add("${it.title}\n${it.url}") }
            val note = if (hits.isNotEmpty()) hits.joinToString(" ") { it.snippet.take(150) }
                else model("در حداکثر سه جمله پاسخ بده:\n$step")
            notes.append("• ").append(step).append(": ").append(note.take(300)).append('\n')
        }
        return notes.toString()
    }

    private fun ask(question: String, useSearch: Boolean = true) {
        if (ChatSettings.name(this).isBlank()) {
            input.setText(question)
            ChatSettings.requireName(this, cancelled = { autoReturn = false }) { input.setText(""); refreshGreeting(); ask(question, useSearch) }
            return
        }
        val returning = autoReturn
        autoReturn = false
        val app = applicationContext
        val chat = ChatStore.current
        val cancel = AtomicBoolean(false)
        working = cancel
        sendState(true)
        val fresh = chat.pending
        if (fresh) {
            val info = chat.file.orEmpty().lineSequence().first().take(80) + "\n" + chat.image.orEmpty() + "\n" + chat.media.orEmpty()
            chat.files[chat.turns.size] = info
            chat.pending = false
            fileCard(info); showFile()
        }
        bubble(question, true)
        val reply = bubble("در حال فکر کردن…", false)
        val steps = java.util.Collections.synchronizedList(mutableListOf<String>())
        var live: ChatCards.Panel? = null
        fun step(text: String) {
            steps.add(text.replace('\n', ' '))
            runOnUiThread {
                if (isDestroyed || reply.parent !== log) return@runOnUiThread
                if (!ChatSettings.flag(app, "showSteps", true)) return@runOnUiThread
                val panel = live ?: ChatCards.Panel(this, ink).also { live = it; log.addView(it.view, log.indexOfChild(reply))
                    if (ChatSettings.flag(app, "stepsOpen", false)) it.open()
                }
                panel.title("⏳ $text"); panel.add(text); toBottom()
            }
        }
        val thinking = android.animation.ObjectAnimator.ofFloat(reply, "alpha", 1f, 0.3f).apply {
            duration = 650; repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE; start()
        }
        val begun = android.os.SystemClock.elapsedRealtime()
        fun seconds() = (android.os.SystemClock.elapsedRealtime() - begun) / 1000
        ticker.post(object : Runnable {
            override fun run() {
                if (working !== cancel || isDestroyed) return
                val clock = "⏱ ${seconds()} ثانیه"
                // اگر نمایش مراحل خاموش باشد پنلی نیست و زمان بالا می‌ماند
                live?.let { it.time = clock } ?: run { status.text = clock }
                ticker.postDelayed(this, 1000)
            }
        })
        step("📩 پیام شما دریافت شد")
        step("🧩 بررسی درخواست و سابقهٔ گفت‌وگو")
        if (AiOnline.enabled(app)) step("☁ مدل آنلاین: ${AiOnline.host(app)}")
        val past = chat.turns.map { it.first to it.second.substringBefore("\n\nمنابع:") }
        val attached = chat.file
        val image = chat.image
        val name = if (AiModel.isCustom(AiModel.activeId(app))) AiModel.customName(app) else ""
        // فقط Gemma صدا را هم مستقیم می‌شنود؛ مدل‌های دیگر متن گفتار را می‌گیرند
        val sees = image != null && ModelInfo.seesImages(AiModel.activeId(app), name) &&
            !(image.endsWith(".wav") && "fastvlm" in name.lowercase())
        val useWeb = web && tutor == null && useSearch
        val readWhole = whole
        val useDeep = deep && useSearch
        val language = answerLanguages.getOrNull(ChatSettings.int(app, "answerLang", 0))?.takeIf { it != "خودکار" && tutor == null }
        val online = AiOnline.enabled(app) && !sees
        val budget = if (online) 24_000 else AiModel.contextChars(app) * listOf(2, 3, 4)[ChatStore.memoryLevel(app).coerceIn(0, 2)] / 4
        val memory = ChatStore.memory(app)
        val system = ChatLogic.SYSTEM + ChatSettings.system(app) + (if (tutor == null) ChatPrefs.PERSONAS[ChatPrefs.persona(app)].second else "") + (tutor?.let { " تو معلم زبان $it هستی. کوتاه و به همان زبان گفت‌وگو کن، اگر کاربر غلط داشت با یک توضیح کوتاه فارسی درستش کن و با یک پرسش ادامه بده." } ?: "") + listOf("", " پاسخ معمولی و روشن بده.", " پاسخ کامل، مرحله‌به‌مرحله و با مثال بده.")[ChatStore.style(app).coerceIn(0, 2)] + DabirehBridge.knowledge(app, question) + (language?.let { " همیشه به زبان $it پاسخ بده." } ?: "")
        // جستجو روی نخ جدا، تا صف مدل معطل اینترنت نماند
        Thread {
            var note = ""
            if (fresh) step("📎 خواندن فایل پیوست")
            if (useWeb) step("🌐 جستجوی وب: ${ChatLogic.searchQuery(question, past.lastOrNull()?.first).take(80)}")
            val hits = if (!useWeb) emptyList() else try { search(ChatLogic.searchQuery(question, past.lastOrNull()?.first)) } catch (_: Exception) { note = "\n(جستجوی وب ممکن نشد؛ اینترنت گوشی را بررسی کنید)"; emptyList() }
            val sources = if (hits.isEmpty()) "" else "\n\nمنابع:\n" + hits.withIndex().joinToString("\n") { "[${it.index + 1}] ${it.value.title}\n${it.value.url}" }
            if (hits.isNotEmpty()) step("📚 ${hits.size} منبع بررسی شد")
            AiRuntime.executor.execute {
                var partial = ""
                var good = false
                val extra = mutableListOf<String>()
                fun progress(text: String) {
                    runOnUiThread { if (!isDestroyed) { thinking.cancel(); reply.alpha = 1f; reply.text = styled(text); toBottom() } }
                }
                val answer = if (!AiOnline.ready(app)) {
                    // بدون مدل هم راهنمای برنامه و نتایج وب دیده می‌شود
                    Guide.answer(AssistantCore.normalize(question), "")
                        ?: if (hits.isEmpty()) "مدلی نصب نیست؛ دکمهٔ «مدل‌ها» را بزنید."
                        else hits.joinToString("\n\n") { "${it.title}\n${it.snippet}" }
                } else try {
                    val material = if (!readWhole || attached == null) attached else ChatLogic.condense(attached, { cancel.get() }) { part, i, n ->
                        step("📄 خواندن فایل: بخش $i از $n")
                        ChatLogic.clean(AiOnline.ask(app, ChatLogic.SYSTEM, "نکته‌های مهم این متن را برای پرسش «${question.take(300)}» در چند خط کوتاه بنویس:\n$part"))
                    }
                    val notes = if (!useDeep) "" else research(app, question, useWeb, { cancel.get() }, extra, ::step)
                    val base = if (notes.isEmpty()) material else "یادداشت‌های پژوهش:\n$notes\n${material.orEmpty()}"
                    val known = if (tutor != null) null else runCatching { Knowledge.find(app, question) }.getOrNull()
                    if (known != null) note += "\n(از پوشهٔ دانش: ${known.first.joinToString("، ")})"
                    val context = if (known == null) base else "${known.second}\n${base.orEmpty()}"
                    if (known != null) step("📚 استفاده از پوشهٔ دانش")
                    step("✍️ نوشتن پاسخ")
                    fun generate(limit: Int) = ChatLogic.clean(AiOnline.ask(app, system,
                        ChatLogic.prompt(past, question, context, hits, memory, limit), { cancel.get() }, {
                        partial = ChatLogic.clean(it)
                        progress(partial)
                    }, if (sees) listOf(image!!) else emptyList()))
                    val text = if (cancel.get()) "" else try { generate(budget) } catch (t: Exception) {
                        // پرسش در حافظهٔ مدل جا نشده باشد، با حافظهٔ کمتر دوباره
                        if (partial.isNotEmpty() || cancel.get()) throw t
                        generate(budget / 2)
                    }
                    good = text.isNotEmpty() && !cancel.get()
                    text.ifEmpty { if (cancel.get()) "متوقف شد" else "مدل جوابی نداد." }
                } catch (t: Throwable) { partial.ifEmpty { "خطا: ${t.message}\nاز «مدل‌ها ← عیب‌یابی» بررسی کنید." } }
                val more = extra.distinct().filter { it !in sources }
                val list = listOf(sources.removePrefix("\n\nمنابع:\n"), more.joinToString("\n")).filter { it.isNotEmpty() }.joinToString("\n")
                val done = synchronized(steps) { steps.toList() } + "✅ آماده شد در ${seconds()} ثانیه"
                val full = "$answer$note" + if (list.isEmpty() && done.isEmpty()) "" else
                    "\n\nمنابع:\n$list" + if (done.isEmpty()) "" else "\n\nمراحل:\n" + done.joinToString("\n")
                runOnUiThread {
                    if (chat === ChatStore.current || chat in ChatStore.chats) finishTurn(chat, question, full)
                    if (working === cancel) { working = null; sendState(false) }
                    if (isDestroyed) return@runOnUiThread
                    thinking.cancel(); reply.alpha = 1f
                    if (reply.parent === log) {
                        live?.let { log.removeView(it.view) }
                        answer(reply, full)
                        status.text = if (ChatSettings.flag(app, "showSteps", true)) "" else "زمان پاسخ: ${seconds()} ثانیه"
                        if (returning && good && chat === ChatStore.current && fromEditor)
                            sendBack(plain(full), ChatSettings.int(app, "apply", 0) == ChatSettings.APPLY_KEEP)
                        else if (good && ChatSettings.int(app, "suggest", 1) == 2) suggest(question, plain(full))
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
        // فیلترها پایین‌تر ساخته می‌شوند
        var refreshFilters: () -> Unit = {}
        fun render() {
            list.removeAllViews()
            val q = search.text.toString().trim()
            val found = ChatStore.chats.filter { c ->
                (filter.isEmpty() || filter == "📁" + c.folder || c.tagList().any { filter == "#$it" }) &&
                    (q.isEmpty() || c.turns.any { q in it.first || q in it.second } || q in c.name || q in c.draft || q in c.folder || q in c.tags)
            }.sortedByDescending { it.pinned }
            if (found.isEmpty()) list.addView(TextView(this).apply { text = "گفت‌وگویی نیست"; setTextColor(faded); setPadding(px(12), px(12), px(12), 0) })
            found.forEach { chat ->
                list.addView(TextView(this).apply {
                    text = (if (chat.pinned) "📌 " else "") + chat.title(); textSize = 15f; setTextColor(ink); maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(px(12), px(12), px(12), px(12))
                    if (chat === ChatStore.current) background = shape(surface, 14)
                    setOnClickListener { ChatStore.open(chat); ChatStore.save(applicationContext); panel.dismiss(); show() }
                    setOnLongClickListener {
                        val menu = PopupMenu(this@AssistantChatActivity, this)
                        menu.menu.add("اشتراک").setOnMenuItemClickListener {
                            share(chat.turns.joinToString("\n\n") { "🧑 ${it.first}\n🤖 ${plain(it.second)}" }); true
                        }
                        menu.menu.add("✏️ تغییر نام").setOnMenuItemClickListener {
                            rename(chat) { render() }; true
                        }
                        menu.menu.add("📁 پوشه و برچسب").setOnMenuItemClickListener {
                            organize(chat) { refreshFilters(); render() }; true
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
        val filters = LinearLayout(this)
        fun renderFilters() {
            filters.removeAllViews()
            val all = ChatStore.chats.map { it.folder }.filter { it.isNotEmpty() }.distinct().map { "📁$it" } +
                ChatStore.chats.flatMap { it.tagList() }.distinct().map { "#$it" }
            if (filter !in all) filter = ""
            if (all.isEmpty()) return
            (listOf("") + all).forEach { key ->
                filters.addView(pill(key.ifEmpty { "همه" }) { filter = key; renderFilters(); render() }.apply {
                    if (filter == key) { background = shape(accent, 20); setTextColor(page) }
                }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(px(3), 0, px(3), px(6)) })
            }
        }
        refreshFilters = { renderFilters() }
        renderFilters()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = render()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        box.addView(TextView(this).apply {
            text = "دستیار هوشمند"; textSize = 22f; setTextColor(ink); typeface = android.graphics.Typeface.SERIF
            setPadding(px(12), 0, px(12), px(12))
        })
        fun entry(res: Int, label: String, color: Int, action: () -> Unit) = box.addView(TextView(this).apply {
            text = label; textSize = 16f; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12), px(12), px(12), px(12)); compoundDrawablePadding = px(14)
            val mark = getDrawable(res)!!.mutate().apply { setTint(color) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(mark, null, null, null)
            setOnClickListener { panel.dismiss(); action() }
        })
        entry(R.drawable.ic_ai_new, "گفت‌وگوی تازه", accent) { ChatStore.new(); show() }
        entry(R.drawable.ic_ai_models, "مدل‌ها", ink) { AiModelUi.show(this) }
        entry(R.drawable.ic_ai_settings, "تنظیمات", ink) { options() }
        box.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, px(10), 0, px(10)) })
        box.addView(HorizontalScrollView(this).apply { addView(filters); isHorizontalScrollBarEnabled = false })
        box.addView(TextView(this).apply { text = "اخیر"; textSize = 12f; setTextColor(faded); setPadding(px(12), 0, px(12), px(4)) })
        box.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        render()
        panel.setContentView(box)
        panel.show()
        box.translationX = resources.displayMetrics.widthPixels * 0.82f
        box.animate().translationX(0f).setDuration(220).start()
        panel.window?.apply {
            setBackgroundDrawable(shape(page, 0))
            setGravity(Gravity.RIGHT)
            setLayout((resources.displayMetrics.widthPixels * 0.82).toInt(), -1)
        }
    }

    private fun options() = ChatSettings.show(this, removeFile = {
        ChatStore.current.file = null; ChatStore.current.image = null; ChatStore.save(applicationContext); showFile()
    }) {
        refreshGreeting()
        if (working == null && !isDestroyed && ChatStore.current.turns.isNotEmpty()) show()
    }

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        return try { c.inputStream.use { AttachReader.limited(it) } } finally { c.disconnect() }
    }

    /** خود گوشی سه نتیجهٔ اول را باز می‌کند و بخش مرتبط متن صفحه را برمی‌دارد، نه فقط خلاصهٔ موتور جستجو. */
    private fun readPages(hits: List<ChatLogic.Hit>, query: String): List<ChatLogic.Hit> {
        val pages = java.util.concurrent.ConcurrentHashMap<Int, String>()
        val threads = hits.take(if (hits.size > 20) 12 else 8).mapIndexed { i, hit ->
            Thread {
                runCatching {
                    // صفحه‌های این سه منبع متن مفیدی ندارند؛ همان خلاصه می‌ماند
                    check(hit.url.startsWith("https://") && listOf("news.google.com", "github.com/", "huggingface.co/").none { it in hit.url })
                    val c = URL(hit.url).openConnection() as HttpURLConnection
                    c.connectTimeout = 6_000; c.readTimeout = 6_000
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                    try {
                        check(c.contentType.orEmpty().startsWith("text/html"))
                        val html = c.inputStream.use { AttachReader.limited(it, 400_000) }
                            .replace(Regex("(?is)<(script|style|nav|header|footer)\\b.*?</\\1>"), " ")
                        val text = ChatLogic.plain(html.replace(Regex("(?i)</(p|div|li|h\\d)>"), "\n"))
                            .replace(Regex("\\s+"), " ")
                        if (text.length > 200) pages[i] = ChatLogic.excerpt(text, query, 2000)
                    } finally { c.disconnect() }
                }
            }.apply { isDaemon = true; start() }
        }
        val deadline = System.currentTimeMillis() + 12_000
        threads.forEach { it.join(maxOf(1L, deadline - System.currentTimeMillis())) }
        return hits.mapIndexed { i, h -> pages[i]?.let { ChatLogic.Hit(h.title, h.url, it) } ?: h }
    }

    /** DuckDuckGo، سپس Bing، سپس ویکی‌پدیای فارسی و انگلیسی؛ اولین منبعی که جواب بدهد. */
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ChatLogic.Hit>>>()

    private fun search(query: String): List<ChatLogic.Hit> {
        val limit = ChatSettings.sources(this)
        val key = "$limit|$query"
        searchCache[key]?.let { if (System.currentTimeMillis() - it.first < 300_000) return it.second }
        val q = URLEncoder.encode(query.take(200), "UTF-8")
        fun wiki(lang: String): List<ChatLogic.Hit> {
            val found = org.json.JSONObject(download("https://$lang.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=10&srsearch=$q"))
                .getJSONObject("query").getJSONArray("search")
            return (0 until found.length()).map {
                val o = found.getJSONObject(it)
                val title = o.getString("title")
                ChatLogic.Hit(title, "https://$lang.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8"), ChatLogic.plain(o.getString("snippet")))
            }
        }
        // گیت‌هاب و هاگینگ‌فیس فقط وقتی نامشان آمده باشد و تنها با واژه‌های لاتین پرسش
        val low = query.lowercase()
        val wantsGit = listOf("github", "گیت هاب", "گیت‌هاب", "گیتهاب", "مخزن").any { it in low }
        val wantsHf = listOf("hugging", "هاگینگ", "هگینگ").any { it in low }
        val latin = Regex("[A-Za-z0-9_.+-]{2,}").findAll(query).map { it.value }
            .filter { it.lowercase() !in setOf("github", "hugging", "face", "huggingface") }.toList()
        fun github(): List<ChatLogic.Hit> {
            if (!wantsGit || latin.isEmpty()) return emptyList()
            val term = URLEncoder.encode(latin.joinToString(" "), "UTF-8")
            val items = org.json.JSONObject(download("https://api.github.com/search/repositories?per_page=3&q=$term")).getJSONArray("items")
            return (0 until items.length()).map {
                val o = items.getJSONObject(it)
                ChatLogic.Hit("GitHub: " + o.getString("full_name"), o.getString("html_url"),
                    "ستاره: ${o.optInt("stargazers_count")}. ${if (o.isNull("description")) "" else o.optString("description")}")
            }
        }
        fun huggingFace(): List<ChatLogic.Hit> {
            if (!wantsHf || latin.isEmpty()) return emptyList()
            val term = URLEncoder.encode(latin.maxByOrNull { it.length }!!, "UTF-8")
            val items = org.json.JSONArray(download("https://huggingface.co/api/models?limit=3&sort=downloads&search=$term"))
            return (0 until items.length()).map {
                val o = items.getJSONObject(it)
                val id = o.getString("id")
                ChatLogic.Hit("Hugging Face: $id", "https://huggingface.co/$id",
                    "دانلود: ${o.optInt("downloads")}. نوع: ${o.optString("pipeline_tag")}")
            }
        }
        // مقاله‌های علمی؛ فقط برای واژه‌های لاتین
        fun crossref(): List<ChatLogic.Hit> {
            if (latin.isEmpty()) return emptyList()
            val term = URLEncoder.encode(latin.joinToString(" "), "UTF-8")
            val items = org.json.JSONObject(download("https://api.crossref.org/works?rows=5&select=title,URL&query=$term"))
                .getJSONObject("message").getJSONArray("items")
            return (0 until items.length()).mapNotNull {
                val o = items.getJSONObject(it)
                val title = o.optJSONArray("title")?.optString(0).orEmpty()
                if (title.isEmpty()) null else ChatLogic.Hit("مقاله: $title", o.getString("URL"), title)
            }
        }
        // هر منبع هم‌زمان؛ خرابی یکی جلوی بقیه را نمی‌گیرد
        val sources = listOf<() -> List<ChatLogic.Hit>>(
            { ChatLogic.parseDuckDuckGo(download("https://html.duckduckgo.com/html/?q=$q")) },
            { ChatLogic.parseBing(download("https://www.bing.com/search?format=rss&q=$q")) },
            { wiki("fa") }, { wiki("en") }, ::github, ::huggingFace, ::crossref,
            { ChatLogic.parseBing(download("https://www.bing.com/search?format=rss&first=11&q=$q")) },
            { ChatLogic.parseBing(download("https://news.google.com/rss/search?hl=en-US&gl=US&ceid=US:en&q=$q"))
                .map { ChatLogic.Hit(it.title, it.url, it.title) } },
            { ChatLogic.parseBing(download("https://news.google.com/rss/search?hl=fa&gl=IR&ceid=IR:fa&q=$q"))
                .map { ChatLogic.Hit(it.title, it.url, it.title) } }
        )
        val results = java.util.concurrent.ConcurrentHashMap<Int, List<ChatLogic.Hit>>()
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Exception>()
        val threads = sources.mapIndexed { i, source ->
            Thread { try { results[i] = source() } catch (e: Exception) { failures.add(e) } }.apply { isDaemon = true; start() }
        }
        val deadline = System.currentTimeMillis() + 16_000
        threads.forEach { it.join(maxOf(1L, deadline - System.currentTimeMillis())) }
        // نشانی تکراری یک بار؛ نتیجه‌ای که واژه‌های بیشتری از پرسش دارد و منبع‌های بیشتری آورده‌اندش بالاتر
        val words = query.split(Regex("\\s+")).filter { it.length > 2 }
        val all = sources.indices.flatMap { results[it].orEmpty().mapIndexed { rank, hit -> rank to hit } }
        val best = all.groupBy { it.second.url.substringAfter("://").removePrefix("www.").trimEnd('/') }.values
            .sortedByDescending { same ->
                val hit = same.first().second
                words.count { (hit.title + " " + hit.snippet).contains(it, ignoreCase = true) } * 3 +
                    same.size * 4 - same.minOf { it.first } +
                    if (hit.title.startsWith("GitHub: ") || hit.title.startsWith("Hugging Face: ")) 100 else 0
            }.take(limit).map { it.first().second }
        if (best.isEmpty()) failures.peek()?.let { throw it }
        return readPages(best, query).also { if (it.isNotEmpty()) searchCache[key] = System.currentTimeMillis() to it }
    }

    /** فایل یا متنی که از برنامهٔ دیگر فرستاده شده؛ چیزی خودکار ارسال نمی‌شود. */
    private fun shared() {
        val many = intent?.action == android.content.Intent.ACTION_SEND_MULTIPLE
        if (!many && intent?.action != android.content.Intent.ACTION_SEND) return
        @Suppress("DEPRECATION")
        val uris: List<Uri> = (if (many) intent.getParcelableArrayListExtra<Uri>(android.content.Intent.EXTRA_STREAM).orEmpty()
            else listOfNotNull(intent.getParcelableExtra<Uri>(android.content.Intent.EXTRA_STREAM)))
            // فقط content از برنامه‌های دیگر؛ فایل‌های خصوصی خود برنامه خوانده نمی‌شود
            .filter { it.scheme == "content" && it.authority?.substringAfter('@')?.startsWith(packageName) != true }.take(8)
        val text = intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()
        ChatStore.new(); show()
        if (uris.isNotEmpty()) attach(uris)
        if (text != null) input.setText(text.take(8000))
    }

    private fun attach(uris: List<Uri>, then: String? = null) {
        status.text = "در حال خواندن فایل…"
        reading = true
        val chat = ChatStore.current
        Thread {
            val results = uris.mapNotNull { uri ->
                runCatching { AttachReader.read(applicationContext, uri) { p -> runOnUiThread { status.text = p } } }.getOrNull()
            }
            val media = uris.mapNotNull { keepMedia(it) }.joinToString("\n")
            runOnUiThread {
                reading = false
                if (isDestroyed) return@runOnUiThread
                if (results.isEmpty()) { status.text = "فایل خوانده نشد"; return@runOnUiThread }
                // سهم هر فایل برابر است تا فایل بزرگ بقیه را بیرون نکند؛ نام همه در خط اول می‌آید
                chat.file = if (results.size == 1) results[0].text else
                    "${results.size} فایل: " + results.joinToString("، ") { it.text.substringBefore('\n') } + "\n\n" +
                        results.joinToString("\n\n") { "### " + it.text.take(400_000 / results.size) }
                chat.image = results.firstNotNullOfOrNull { it.image }
                chat.pending = true
                chat.media = media.ifEmpty { null }
                ChatStore.save(applicationContext)
                status.text = if (results.size < uris.size) "بعضی فایل‌ها خوانده نشدند" else ""
                showFile()
                if (then != null && chat === ChatStore.current && working == null) {
                    if ("متن گفتار داخل فایل:" !in chat.file.orEmpty()) status.text = "گفتاری تشخیص داده نشد؛ موتور «تبدیل صدا به متن» را بررسی کنید"
                    else { val old = whole; whole = true; ask(then); whole = old }
                }
            }
        }.start()
    }

    private var speakNext = false
    private val voiceMessage by lazy { VoiceMessage(this, { status.text = it }) { said -> speakNext = true; submit(said) } }
    private val autoRead get() = getSharedPreferences("assistant_voice", MODE_PRIVATE).getBoolean("auto", false)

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
    private fun plainTurns() = ChatStore.current.turns.map { it.first to plain(it.second) }

    private fun findInChat() {
        val box = EditText(this).apply { hint = "واژه یا عبارت"; maxLines = 1; inputType = InputType.TYPE_CLASS_TEXT }
        dialog().setTitle("🔎 جستجو در همین گفت‌وگو").setView(box).setPositiveButton("جستجو") { _, _ ->
            val found = ChatTools.search(plainTurns(), box.text.toString())
            if (found.isEmpty()) Toast.makeText(this, "چیزی پیدا نشد", Toast.LENGTH_SHORT).show()
            else dialog().setTitle("نتیجه‌ها").setItems(found.map { it.snippet }.toTypedArray()) { _, i -> jumpTo(found[i].turn) }
                .setNegativeButton("بستن", null).show()
        }.setNegativeButton("لغو", null).show()
    }

    /** به پیام کاربر در نوبتِ [turn] می‌رود. */
    private fun jumpTo(turn: Int) {
        val view = (0 until log.childCount).map { log.getChildAt(it) }.filter { it.tag == MINE }.getOrNull(turn) ?: return
        scroll.post {
            val place = android.graphics.Rect()
            view.getDrawingRect(place)
            scroll.offsetDescendantRectToMyCoords(view, place)
            scroll.scrollTo(0, place.top)
        }
    }

    private fun exportChat() {
        val chat = ChatStore.current
        if (chat.turns.isEmpty()) { Toast.makeText(this, "گفت‌وگو خالی است", Toast.LENGTH_SHORT).show(); return }
        AnswerExport.pdf(this, ChatTools.transcript(chat.title(), plainTurns()))
    }

    private fun rewrite(reply: TextView) {
        if (working != null || ChatStore.current.turns.lastOrNull()?.second != reply.tag) {
            status.text = "فقط آخرین پاسخ را می‌توان تغییر داد"
            return
        }
        dialog().setTitle("✨ پاسخ را…").setItems(ChatTools.REWRITES.map { it.first }.toTypedArray()) { _, i ->
            if (working == null) ask(ChatTools.REWRITES[i].second)
        }.show()
    }

    private fun rename(chat: ChatStore.Chat, done: () -> Unit) {
        val box = EditText(this).apply { hint = "خالی = عنوان خودکار"; setText(chat.name); maxLines = 1; inputType = InputType.TYPE_CLASS_TEXT }
        dialog().setTitle("نام گفت‌وگو").setView(box).setPositiveButton("ذخیره") { _, _ ->
            chat.name = box.text.toString().trim().take(60)
            ChatStore.save(applicationContext)
            done()
        }.setNegativeButton("لغو", null).show()
    }

    private fun wholeChat() {
        if (ChatStore.current.turns.isEmpty()) { status.text = "هنوز گفت‌وگویی نیست"; return }
        // جستجوی وب برای این درخواست‌ها بی‌معنی است
        fun request(prompt: String) { if (working == null && !reading) ask(prompt, useSearch = false) }
        fun transcript() = plainTurns().joinToString("\n\n") { "🧑 ${it.first}\n🤖 ${it.second}" }
        val actions = listOf<Pair<String, () -> Unit>>(
            "📝 خلاصهٔ گفت‌وگو" to { request("این گفت‌وگو را در چند نکتهٔ کوتاه خلاصه کن.") },
            "✅ فهرست کارها" to { request("از این گفت‌وگو فهرست کارهایی را که باید انجام دهم بنویس. اگر کاری نیست، همین را بگو.") },
            "🎓 آزمون از گفت‌وگو" to { request("از مطالب این گفت‌وگو سه پرسش برای سنجش یادگیری من بساز و پاسخ‌ها را ننویس تا خودم جواب بدهم.") },
            "📤 اشتراک متن کامل" to { share(transcript().takeLast(100_000)) },
            "📋 کپی متن کامل" to { copy(transcript().takeLast(100_000)) },
            "📊 آمار گفت‌وگو" to {
                val turns = plainTurns()
                fun words(t: String) = t.split(Regex("\\s+")).count { it.isNotEmpty() }
                dialog().setTitle("📊 آمار گفت‌وگو").setMessage(
                    "پرسش‌ها: ${turns.size}\nواژه‌های شما: ${turns.sumOf { words(it.first) }}\nواژه‌های دستیار: ${turns.sumOf { words(it.second) }}")
                    .setPositiveButton("بستن", null).show()
            }
        )
        dialog().setTitle("کار با کل گفت‌وگو").setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }.show()
    }

    private val answerLanguages = listOf("خودکار", "فارسی", "انگلیسی", "عربی", "کردی", "ترکی استانبولی")

    private fun answerLanguage() {
        dialog().setTitle("🌍 زبان پاسخ")
            .setSingleChoiceItems(answerLanguages.toTypedArray(), ChatSettings.int(this, "answerLang", 0)) { d, i ->
                ChatSettings.set(this, "answerLang", i); d.dismiss()
            }.show()
    }

    private fun messageMenu(view: View, text: String, index: Int) {
        val menu = PopupMenu(this, view)
        menu.menu.add("کپی").setOnMenuItemClickListener { copy(text); true }
        menu.menu.add("🌿 شاخه از اینجا").setOnMenuItemClickListener { branch(index); true }
        menu.menu.add("ویرایش و ارسال دوباره").setOnMenuItemClickListener {
            val turns = ChatStore.current.turns
            if (working == null && index < turns.size) {
                turns.subList(index, turns.size).clear()
                val chat = ChatStore.current
                chat.pending = chat.files[index]?.substringBefore('\n') == chat.file?.lineSequence()?.first()?.take(80) && chat.file != null
                chat.files.keys.removeAll { it >= index }
                ChatStore.save(applicationContext)
                show()
                input.setText(text); input.setSelection(text.length); input.requestFocus()
            }
            true
        }
        menu.show()
    }
}
