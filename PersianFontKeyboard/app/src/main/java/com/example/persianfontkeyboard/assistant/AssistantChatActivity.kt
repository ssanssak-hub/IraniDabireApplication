package com.example.persianfontkeyboard.assistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.util.Linkify
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.ThemeManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** گفت‌وگو با مدل نصب‌شده روی گوشی، با پیوست فایل و جستجوی وب اختیاری. */
class AssistantChatActivity : ComponentActivity() {
    /** گفت‌وگو و فایل پیوست روی گوشی می‌ماند (بدون پشتیبان‌گیری ابری)، حتی با بستن صفحه. */
    private companion object {
        val history = ArrayList<Pair<String, String>>()
        @Volatile var file: String? = null
        @Volatile var chat = 0      // «گفت‌وگوی تازه» پاسخ‌های در راه را دور می‌ریزد
        @Volatile var stopped = false
        var loaded = false

        fun store(c: android.content.Context) = java.io.File(c.noBackupFilesDir, "assistant_chat.json")

        @Synchronized fun load(c: android.content.Context) {
            if (loaded) return
            loaded = true
            runCatching {
                val json = org.json.JSONObject(store(c).readText())
                val turns = json.getJSONArray("turns")
                for (i in 0 until turns.length()) history.add(turns.getJSONArray(i).getString(0) to turns.getJSONArray(i).getString(1))
                file = json.optString("file").ifEmpty { null }
            }
        }

        @Synchronized fun save(c: android.content.Context) {
            runCatching {
                val turns = org.json.JSONArray()
                history.forEach { turns.put(org.json.JSONArray().put(it.first).put(it.second)) }
                val temp = java.io.File(c.noBackupFilesDir, "assistant_chat.tmp")
                temp.writeText(org.json.JSONObject().put("turns", turns).put("file", file.orEmpty()).toString())
                temp.renameTo(store(c))
            }
        }
    }
    private lateinit var log: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::attach) }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = AppLang.t("گفت‌وگو با دستیار", "Chat with the assistant")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setPadding(24, 24, 24, 24) }
        fun row() = LinearLayout(this).also { root.addView(it) }
        fun button(r: LinearLayout, text: String, action: () -> Unit) =
            Button(this).also { it.text = text; it.setOnClickListener { action() }; r.addView(it) }

        val top = row()
        val web = CheckBox(this).apply { text = AppLang.t("جستجوی وب", "Web search") }
        top.addView(web)
        button(top, AppLang.t("مدل", "Model")) { AiModelUi.show(this) }
        button(top, AppLang.t("گفت‌وگوی تازه", "New chat")) { chat++; synchronized(history) { history.clear() }; file = null; save(this); log.removeAllViews(); status.text = "" }
        val whole = CheckBox(this).apply { text = AppLang.t("خواندن کل فایل (کندتر)", "Read the whole file (slower)") }
        root.addView(whole)
        status = TextView(this).also { root.addView(it) }
        web.setOnCheckedChangeListener { _, on ->
            status.text = if (on) "پرسش شما (نه فایل) به DuckDuckGo، Bing یا ویکی‌پدیا فرستاده می‌شود" else ""
        }
        log = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { addView(log) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val input = EditText(this).apply { hint = AppLang.t("پیام…", "Message…"); maxLines = 4 }
        root.addView(input)
        val bar = row().apply { tag = "voice_mic_row" }
        button(bar, "📎") { pick.launch(arrayOf("text/*", "application/pdf", "application/json",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }
        lateinit var send: Button
        send = button(bar, AppLang.t("ارسال", "Send")) {
            val question = input.text.toString().trim()
            if (question.isNotEmpty()) {
                input.setText("")
                send.isEnabled = false
                ask(question, web.isChecked, whole.isChecked) { send.isEnabled = true }
            }
        }
        button(bar, AppLang.t("توقف خواندن", "Stop reading")) { stopped = true }
        setContentView(root)
        load(applicationContext)
        history.forEach { bubble("🧑 ${it.first}"); bubble("🤖 ${it.second}") }
        if (file != null) status.text = "📎 فایل قبلی پیوست است"
    }

    private fun bubble(text: String) = TextView(this).apply {
        this.text = text; textSize = 16f; setPadding(16, 12, 16, 12)
        setTextIsSelectable(true); Linkify.addLinks(this, Linkify.WEB_URLS)
        this@AssistantChatActivity.log.addView(this)
        this@AssistantChatActivity.scroll.post { this@AssistantChatActivity.scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun ask(question: String, web: Boolean, whole: Boolean, done: () -> Unit) {
        bubble("🧑 $question")
        val reply = bubble("…")
        val past = synchronized(history) { history.map { it.first to it.second.substringBefore("\n\nمنابع:") } }
        val id = chat
        stopped = false
        val attached = file
        val app = applicationContext
        // جستجو روی نخ جدا، تا صف مدل معطل اینترنت نماند
        Thread {
            var note = ""
            val hits = if (!web) emptyList() else try { search(question) } catch (_: Exception) { note = "\n(جستجوی وب ممکن نشد؛ اینترنت گوشی را بررسی کنید)"; emptyList() }
            val sources = if (hits.isEmpty()) "" else "\n\nمنابع:\n" + hits.joinToString("\n") { "${it.title}\n${it.url}" }
            AiRuntime.executor.execute {
                val answer = if (!AiModel.file(app).exists()) {
                    // بدون مدل هم نتایج وب دیده می‌شود
                    if (hits.isEmpty()) "مدلی نصب نیست؛ دکمهٔ «مدل» را بزنید."
                    else hits.joinToString("\n\n") { "${it.title}\n${it.snippet}" }
                } else try {
                    fun show(text: String) = runOnUiThread { if (!isDestroyed) reply.text = "🤖 $text" }
                    val material = if (!whole || attached == null) attached else ChatLogic.condense(attached, { stopped || id != chat }) { part, i, n ->
                        show("خواندن فایل: بخش $i از $n")
                        ChatLogic.clean(AiRuntime.ask(app, ChatLogic.SYSTEM, "نکته‌های مهم این متن را برای پرسش «${question.take(300)}» در چند خط کوتاه بنویس:\n$part"))
                    }
                    ChatLogic.clean(AiRuntime.ask(app, ChatLogic.SYSTEM, ChatLogic.prompt(past, question, material, hits)) { show(ChatLogic.clean(it)) })
                        .ifEmpty { "مدل جوابی نداد." }
                } catch (t: Throwable) { "خطا: ${t.message}" }
                if (id == chat) { synchronized(history) { history.add(question to "$answer$note$sources") }; save(app) }
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    reply.text = "🤖 $answer$note$sources"
                    Linkify.addLinks(reply, Linkify.WEB_URLS)
                    done()
                }
            }
        }.start()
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
                file = text.ifEmpty { null }
                save(applicationContext)
                status.text = if (text.isEmpty()) "متنی از این فایل خوانده نشد"
                    else "📎 فایل پیوست شد (${text.length} نویسه؛ بخش‌های مرتبط با پرسش به مدل داده می‌شود)"
            }
        }.start()
    }
}
