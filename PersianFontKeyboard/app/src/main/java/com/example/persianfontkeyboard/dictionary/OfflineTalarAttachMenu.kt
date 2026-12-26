package com.example.persianfontkeyboard.dictionary

import android.app.ProgressDialog
import android.content.Context
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.showStyled
import java.io.File
import java.util.Locale

/**
 * منوی 📎 «تالار عمومی آفلاین» مثل تلگرام: گالری، فایل، مکان، مقاله، مخاطب، موسیقی، چک‌لیست، نظرسنجی و وویس.
 * خودِ ارسال را [send] انجام می‌دهد (پاسخ، @منشن و تیک‌ها در صفحه‌اند).
 *
 * @param pickDocs          انتخابگر فایل سیستم (نوع‌ها، چندتایی؟، نتیجه)
 * @param pickContact       انتخابگر مخاطب گوشی (نام و شماره)
 * @param askLocationPerm   درخواست مجوز مکان
 * @param askMicPerm        درخواست مجوز میکروفون
 * @param composerText      متن فعلی کادر نوشتن (برای شرح زیر پیوست)
 * @param send              یک پیام با پیوست می‌فرستد
 * @param askPerms          درخواست مجوزها برای صفحه‌های گالری، موسیقی، مخاطب و مکان داخل 📎
 * @param takeMedia         باز کردن دوربین؛ پارامتر اول true = فیلم، false = عکس؛ نتیجه Uri یا null
 * @param recordShaped      دوربین برنامه با انتخاب شکل؛ نتیجه فایل فیلم و شمارهٔ شکل یا null
 * @param openVoice         پنل میکروفون (ضبط، متن یا وویس یا هر دو)؛ اگر null باشد پنجرهٔ ساده‌ی قدیمی باز می‌شود
 */
class OfflineTalarAttachMenu(
    private val act: AppCompatActivity,
    private val pickDocs: (Array<String>, Boolean, (List<Uri>) -> Unit) -> Unit,
    private val pickContact: ((String, String) -> Unit) -> Unit,
    private val askLocationPerm: ((Boolean) -> Unit) -> Unit,
    private val askMicPerm: ((Boolean) -> Unit) -> Unit,
    private val composerText: () -> String,
    private val send: (OfflineAttach, String) -> OfflineTalarEngine.SendResult,
    private val askPerms: (Array<String>, () -> Unit) -> Unit = { _, cb -> cb() },
    private val takeMedia: (Boolean, (Uri?) -> Unit) -> Unit = { _, cb -> cb(null) },
    private val openVoice: (() -> Unit)? = null,
    private val recordShaped: ((File?, Int) -> Unit) -> Unit = { cb -> cb(null, 0) },
    private val canSend: () -> Boolean = { OfflineTalarEngine.isRunning() }
) {
    private val main = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------------ ابزار

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun fg(): Int = TextColorManager.getColor(act)
    private fun sec(): Int = ThemeManager.themeColor(act, R.attr.appSecondaryText)
    private fun accent(): Int = ThemeManager.themeColor(act, R.attr.appAccent)
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    private fun label(s: String, sp: Float = 13f, bold: Boolean = false, color: Int = fg()): TextView = TextView(act).apply {
        text = s
        textSize = sp
        setTextColor(color)
        textDirection = AppLang.textDirection
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun field(hint: String, lines: Int = 1, max: Int = 0): EditText = EditText(act).apply {
        this.hint = hint
        setHintTextColor(sec())
        setTextColor(fg())
        textSize = 14f
        textDirection = AppLang.textDirection
        gravity = Gravity.START or Gravity.TOP
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(ThemeManager.themeColor(act, R.attr.appSurface))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), sec())
        }
        setPadding(dp(12), dp(8), dp(12), dp(8))
        if (lines > 1) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = lines
            maxLines = lines + 6
        } else {
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        if (max > 0) filters = arrayOf(InputFilter.LengthFilter(max))
    }

    private fun column(): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(10), dp(18), dp(4))
    }

    private fun gap(top: Int = 8) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun scroll(v: View): ScrollView = ScrollView(act).apply { addView(v) }

    /** پیام‌کردن نتیجهٔ ارسال یک پیوست؛ true = فرستاده شد. */
    private fun report(r: OfflineTalarEngine.SendResult): Boolean = when (r) {
        OfflineTalarEngine.SendResult.OK -> true
        OfflineTalarEngine.SendResult.NOT_RUNNING -> {
            toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
            false
        }
        OfflineTalarEngine.SendResult.TOO_FAST -> {
            toast(AppLang.t("کمی آهسته‌تر بفرستید.", "Please send a bit slower."))
            false
        }
        else -> {
            toast(AppLang.t("ارسال نشد.", "Couldn't send."))
            false
        }
    }

    private fun requireJoined(): Boolean {
        if (canSend()) return true
        toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
        return false
    }

    // ------------------------------------------------------------------ منوی اصلی 📎

    fun show() {
        if (!requireJoined()) return
        // ترتیب مثل تلگرام؛ نوار پایین به کنار می‌لغزد (نظرسنجی، چک‌لیست و وویس آن‌طرف‌ترند)
        val tabs = listOf(
            OfflineTalarAttachSheet.Tab("🖼", "گالری", "Gallery", page = OfflineTalarAttachSheet.PAGE_GALLERY),
            OfflineTalarAttachSheet.Tab("📁", "فایل", "File", page = OfflineTalarAttachSheet.PAGE_FILE),
            OfflineTalarAttachSheet.Tab("📍", "مکان", "Location", page = OfflineTalarAttachSheet.PAGE_LOCATION),
            OfflineTalarAttachSheet.Tab("📰", "مقاله", "Article", action = { composeArticle() }),
            OfflineTalarAttachSheet.Tab("👤", "مخاطب", "Contact", page = OfflineTalarAttachSheet.PAGE_CONTACT),
            OfflineTalarAttachSheet.Tab("🎵", "موسیقی", "Music", page = OfflineTalarAttachSheet.PAGE_MUSIC),
            OfflineTalarAttachSheet.Tab("✅", "چک‌لیست", "Checklist", action = { composeChecklist() }),
            OfflineTalarAttachSheet.Tab("📊", "نظرسنجی", "Poll", action = { composePoll() }),
            OfflineTalarAttachSheet.Tab("🎙", "وویس", "Voice", action = { recordVoice() })
        )
        val host = object : OfflineTalarAttachSheet.Host {
            override fun pickGallery() = this@OfflineTalarAttachMenu.pickGallery()
            override fun pickInternal() = this@OfflineTalarAttachMenu.pickInternal()
            override fun sendFiles(uris: List<Uri>) = afterPick(uris, if (uris.isNotEmpty() && uris.all { isVideoUri(it) }) null else AttachKind.FILE)
            override fun findLocation(cb: (android.location.Location?) -> Unit) {
                OfflineTalarMedia.currentLocation(act) { loc -> cb(loc) }
            }
            override fun sendLocation(lat: Double, lon: Double) {
                val att = OfflineTalarProtocol.cleanAttach(OfflineAttach(AttachKind.LOCATION, lat = lat, lon = lon))
                if (att == null) toast(AppLang.t("مختصات درست نیست.", "The coordinates aren't valid.")) else sendNow(att)
            }
            override fun editLocation(lat: Double?, lon: Double?) = locationDialog(lat, lon)
            override fun sendContact(name: String, phone: String) = contactDialog(name, phone)
            override fun pickSystemContact() = pickContact { n, p -> contactDialog(n, p) }
        }
        OfflineTalarAttachSheet(
            act = act,
            tabs = tabs,
            askPerms = askPerms,
            takeMedia = takeMedia,
            onPicked = { uris -> afterPick(uris, null) },
            onPickedMusic = { uris -> afterPick(uris, AttachKind.AUDIO) },
            openShapedCamera = { recordShaped { f, shape -> if (f != null) sendShapedVideo(f, shape) } },
            host = host
        ).show()
    }

    // ------------------------------------------------------------------ گالری، موسیقی، فایل

    private fun pickGallery() {
        pickDocs(arrayOf("image/*", "video/*"), true) { uris -> afterPick(uris, null) }
    }

    private fun pickMusic() {
        pickDocs(arrayOf("audio/*"), true) { uris -> afterPick(uris, AttachKind.AUDIO) }
    }

    /** «حافظهٔ داخلی» = انتخابگر فایل سیستم با همهٔ نوع‌ها. */
    private fun pickInternal() {
        pickDocs(arrayOf("*/*"), true) { uris -> afterPick(uris, AttachKind.FILE) }
    }

    /**
     * صفحهٔ «فایل» مثل تلگرام: به‌طور پیش‌فرض خودِ پوشهٔ برنامه (فایل‌های ساخته‌شده و خروجی‌های برنامه)،
     * و کلیدهای گالری، حافظهٔ داخلی (Internal storage) و موسیقی.
     */
    fun showFileChooser() {
        if (!requireJoined()) return
        val root = act.getExternalFilesDir(null) ?: act.filesDir
        var current: File = root
        var dialog: AlertDialog? = null

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(0))
        }
        val tabs = com.example.persianfontkeyboard.dictionary.WrapLayout(act).apply { hSpacing = dp(6); vSpacing = dp(4) }
        fun tab(s: String, sel: Boolean, run: () -> Unit) = label(s, 12.5f, bold = true, color = if (sel) ThemeManager.themeColor(act, R.attr.appOnAccent) else accent()).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (sel) accent() else Color.argb(30, 128, 128, 128))
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { run() }
        }
        tabs.addView(tab("📁 " + AppLang.t("پوشهٔ برنامه", "App folder"), true) { })
        tabs.addView(tab("🖼 " + AppLang.t("گالری", "Gallery"), false) { dialog?.dismiss(); pickGallery() })
        tabs.addView(tab("💾 " + AppLang.t("حافظهٔ داخلی", "Internal storage"), false) { dialog?.dismiss(); pickInternal() })
        tabs.addView(tab("🎵 " + AppLang.t("موسیقی", "Music"), false) { dialog?.dismiss(); pickMusic() })
        box.addView(tabs)

        val path = label("", 11f, color = sec())
        box.addView(path, gap(6))
        val list = ListView(act)
        box.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)).apply { topMargin = dp(4) })
        val empty = label(AppLang.t("این پوشه خالی است.", "This folder is empty."), 13f, color = sec()).apply { gravity = Gravity.CENTER }
        list.emptyView = empty
        box.addView(empty, gap(10))

        class Entry(val file: File?, val title: String)
        var entries: List<Entry> = emptyList()
        fun rel(): String = "…/" + current.relativeTo(root.parentFile ?: root).path

        fun render() {
            val kids = (current.listFiles() ?: emptyArray())
                .filter { !it.name.startsWith(".") && it.name != "talar_files" }
                .sortedWith(compareBy<File>({ !it.isDirectory }, { -it.lastModified() }))
            val out = ArrayList<Entry>()
            if (current != root) out.add(Entry(current.parentFile, "⬆ " + AppLang.t("بالا", "Up")))
            for (f in kids) {
                out.add(Entry(f, if (f.isDirectory) "📂 ${f.name}" else "📄 ${f.name}  ·  ${OfflineTalarMedia.sizeText(f.length())}"))
            }
            entries = out
            path.text = rel()
            list.adapter = ArrayAdapter(act, android.R.layout.simple_list_item_1, out.map { it.title }.toTypedArray())
        }
        list.setOnItemClickListener { _, _, pos, _ ->
            val e = entries.getOrNull(pos) ?: return@setOnItemClickListener
            val f = e.file ?: return@setOnItemClickListener
            if (f.isDirectory) {
                current = f
                render()
            } else {
                dialog?.dismiss()
                afterPick(listOf(Uri.fromFile(f)), AttachKind.FILE)
            }
        }
        render()
        dialog = AlertDialog.Builder(act)
            .setTitle("📁 " + AppLang.t("ارسال فایل", "Send a file"))
            .setView(box)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun isVideoUri(u: Uri): Boolean {
        val mime = try { act.contentResolver.getType(u).orEmpty().lowercase() } catch (_: Throwable) { "" }
        if (mime.startsWith("video/")) return true
        val n = (u.lastPathSegment ?: "").substringAfterLast('.', "").lowercase()
        return n in setOf("mp4", "mkv", "3gp", "webm", "mov")
    }

    /** فیلمِ دوربینِ برنامه را (مربع‌شده) با شکل برگزیده می‌فرستد؛ شکل در فیلد flags پیام می‌ماند. */
    @Suppress("DEPRECATION")
    fun sendShapedVideo(file: File, shape: Int) {
        if (!requireJoined()) return
        val wait = ProgressDialog(act).apply {
            setMessage(AppLang.t("در حال آماده‌سازی فیلم…", "Preparing the video…"))
            setCancelable(false)
            show()
        }
        OfflineTalarMedia.io.execute {
            var att: OfflineAttach? = null
            var err: String? = null
            try {
                val p = OfflineTalarMedia.prepare(act, Uri.fromFile(file), AttachKind.VIDEO, false)
                att = OfflineTalarProtocol.cleanAttach(p.att.copy(mime = "video/mp4", flags = OfflineTalarShapes.withShape(0, shape))) ?: p.att
            } catch (e: OfflineTalarMedia.PrepareError) {
                err = e.message
            } catch (t: Throwable) {
                err = t.message ?: t.javaClass.simpleName
            }
            try { file.delete() } catch (_: Throwable) { }
            act.runOnUiThread {
                try { wait.dismiss() } catch (_: Exception) { }
                val a = att
                if (a == null) toast(err ?: AppLang.t("فیلم آماده نشد.", "The video couldn't be prepared."))
                else sendQueue(listOf(a), "")
            }
        }
    }

    /** پس از برگزیدن فایل‌ها: شرح (اختیاری) و کیفیت، بعد آماده‌سازی و ارسال. */
    private fun afterPick(uris: List<Uri>, forcedKind: String?) {
        if (uris.isEmpty() || !requireJoined()) return
        val picked = uris.take(10)
        val col = column()
        col.addView(label(AppLang.t("${picked.size} مورد برای ارسال", "${picked.size} item(s) to send"), 14f, bold = true))
        val caption = field(AppLang.t("شرح (اختیاری)", "Caption (optional)"), 2, OfflineTalarProtocol.MAX_TEXT)
        caption.setText(composerText())
        col.addView(caption, gap(8))
        val original = CheckBox(act).apply {
            text = AppLang.t("ارسال عکس با کیفیت اصلی (بدون فشرده‌سازی)", "Send photos in original quality (no compression)")
            setTextColor(fg())
            textSize = 12.5f
        }
        if (forcedKind == null) col.addView(original, gap(6))
        val firstVideo = picked.firstOrNull { isVideoUri(it) }
        if (firstVideo != null) {
            col.addView(label("🎬 " + AppLang.t("قبل از ارسال: زیرنویس، دوبله و پخش زنده در استودیو فیلم…", "Before sending: subtitles, dubbing and live play in the video studio…"), 12.5f, bold = true, color = accent()).apply {
                setPadding(0, dp(8), 0, dp(4))
                setOnClickListener { OfflineTalarVideoHub.showHubForUri(act, firstVideo) }
            }, gap(8))
        }
        if (uris.size > picked.size) col.addView(label(AppLang.t("فقط ۱۰ مورد اول فرستاده می‌شود.", "Only the first 10 are sent."), 11f, color = sec()), gap(4))
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ارسال", "Send"))
            .setView(scroll(col))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ -> prepareAndSend(picked, forcedKind, original.isChecked, caption.text.toString()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    @Suppress("DEPRECATION")
    private fun prepareAndSend(uris: List<Uri>, forcedKind: String?, keepOriginal: Boolean, caption: String) {
        val wait = ProgressDialog(act).apply {
            setMessage(AppLang.t("در حال آماده‌سازی فایل‌ها…", "Preparing the files…"))
            setCancelable(false)
            show()
        }
        OfflineTalarMedia.io.execute {
            val ready = ArrayList<OfflineTalarMedia.Prepared>()
            val errors = ArrayList<String>()
            for (u in uris) {
                try {
                    ready.add(OfflineTalarMedia.prepare(act, u, forcedKind, keepOriginal))
                } catch (e: OfflineTalarMedia.PrepareError) {
                    errors.add(e.message ?: "")
                } catch (t: Throwable) {
                    errors.add(t.message ?: t.javaClass.simpleName)
                }
            }
            act.runOnUiThread {
                try { wait.dismiss() } catch (_: Exception) { }
                if (errors.isNotEmpty()) toast(errors.first())
                sendQueue(ready.map { it.att }, caption)
            }
        }
    }

    /** چند پیوست پشت‌سرهم؛ چون بین دو ارسال فاصلهٔ کمی لازم است، هر کدام با تأخیر می‌رود. شرح فقط به اولی می‌چسبد. */
    private fun sendQueue(list: List<OfflineAttach>, caption: String) {
        if (list.isEmpty()) return
        fun step(i: Int, tries: Int) {
            if (i >= list.size) return
            val r = send(list[i], if (i == 0) caption else "")
            when {
                r == OfflineTalarEngine.SendResult.OK -> main.postDelayed({ step(i + 1, 0) }, 1400L)
                r == OfflineTalarEngine.SendResult.TOO_FAST && tries < 6 -> main.postDelayed({ step(i, tries + 1) }, 1300L)
                else -> {
                    report(r)
                    // بقیه رها می‌شوند؛ فایل‌های ارسال‌نشده را پاک‌سازی خودکار برمی‌دارد
                }
            }
        }
        step(0, 0)
    }

    // ------------------------------------------------------------------ مکان

    private fun shareLocation() {
        askLocationPerm { granted ->
            if (!granted) {
                // مجوز نیست: ورود دستی مختصات هنوز ممکن است
                locationDialog(null, null)
                return@askLocationPerm
            }
            toast(AppLang.t("در حال پیدا کردن مکان شما…", "Finding your location…"))
            OfflineTalarMedia.currentLocation(act) { loc -> locationDialog(loc?.latitude, loc?.longitude) }
        }
    }

    private fun locationDialog(lat: Double?, lon: Double?) {
        val col = column()
        col.addView(label(
            if (lat == null) AppLang.t("مکان خودکار پیدا نشد (GPS خاموش یا بی‌مجوز). مختصات را دستی بنویسید.", "Couldn't find the location automatically. Enter the coordinates by hand.")
            else AppLang.t("مکان فعلی شما پیدا شد. می‌توانید نام بگذارید و ارسال کنید.", "Your current location was found. Add a name and send it."),
            12.5f, color = sec()
        ))
        val name = field(AppLang.t("نام مکان (اختیاری)", "Place name (optional)"), 1, 80)
        val desc = field(AppLang.t("توضیح (اختیاری)", "Description (optional)"), 1, 150)
        val la = field(AppLang.t("عرض جغرافیایی", "Latitude"), 1, 14).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        val lo = field(AppLang.t("طول جغرافیایی", "Longitude"), 1, 14).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        if (lat != null && lon != null) {
            la.setText(String.format(Locale.US, "%.6f", lat))
            lo.setText(String.format(Locale.US, "%.6f", lon))
        }
        col.addView(name, gap(8)); col.addView(desc, gap(6)); col.addView(la, gap(6)); col.addView(lo, gap(6))
        AlertDialog.Builder(act)
            .setTitle("📍 " + AppLang.t("ارسال مکان", "Send location"))
            .setView(scroll(col))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val a = la.text.toString().trim().toDoubleOrNull()
                val b = lo.text.toString().trim().toDoubleOrNull()
                val att = if (a != null && b != null) OfflineTalarProtocol.cleanAttach(
                    OfflineAttach(AttachKind.LOCATION, name = name.text.toString(), body = desc.text.toString(), lat = a, lon = b)
                ) else null
                if (att == null) toast(AppLang.t("مختصات درست نیست.", "The coordinates aren't valid."))
                else sendNow(att)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ مخاطب

    private fun shareContact() {
        val opts = arrayOf(
            "📇 " + AppLang.t("انتخاب از مخاطبین گوشی", "Choose from phone contacts"),
            "✍ " + AppLang.t("نوشتن دستی نام و شماره", "Enter name and number by hand")
        )
        AlertDialog.Builder(act)
            .setTitle("👤 " + AppLang.t("ارسال مخاطب", "Send a contact"))
            .setItems(opts) { _, i ->
                if (i == 0) pickContact { n, p -> contactDialog(n, p) } else contactDialog("", "")
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun contactDialog(name: String, phone: String) {
        val col = column()
        col.addView(label(AppLang.t("این مخاطب برای همهٔ افراد تالار فرستاده می‌شود؛ مطمئن شوید صاحب شماره راضی است.", "This contact goes to everyone in the hall; make sure its owner is fine with that."), 12f, color = sec()))
        val n = field(AppLang.t("نام", "Name"), 1, 80).apply { setText(name) }
        val p = field(AppLang.t("شماره", "Number"), 1, 30).apply { inputType = InputType.TYPE_CLASS_PHONE; setText(phone) }
        col.addView(n, gap(8)); col.addView(p, gap(6))
        AlertDialog.Builder(act)
            .setTitle("👤 " + AppLang.t("ارسال مخاطب", "Send a contact"))
            .setView(scroll(col))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val att = OfflineTalarProtocol.cleanAttach(OfflineAttach(AttachKind.CONTACT, name = n.text.toString(), body = p.text.toString()))
                if (att == null) toast(AppLang.t("نام یا شماره لازم است.", "A name or number is required.")) else sendNow(att)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ مقاله

    private fun composeArticle() {
        val col = column()
        val title = field(AppLang.t("عنوان مقاله", "Article title"), 1, OfflineTalarProtocol.MAX_TITLE)
        val body = field(AppLang.t("متن مقاله…", "Article text…"), 8, OfflineTalarProtocol.MAX_ARTICLE_BODY)
        val counter = label("", 11f, color = sec())
        body.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                counter.text = "${s?.length ?: 0} / ${OfflineTalarProtocol.MAX_ARTICLE_BODY}"
            }
            override fun afterTextChanged(e: android.text.Editable?) {}
        })
        col.addView(title); col.addView(body, gap(6)); col.addView(counter, gap(2))

        // ─── هوش مصنوعی مقاله (همان موتور و تنظیمات دکمهٔ ✨ صفحهٔ اصلی) ───
        var aiStop: java.util.concurrent.atomic.AtomicBoolean? = null
        fun ai(order: String, source: String, append: Boolean = false) {
            if (source.isBlank()) {
                toast(AppLang.t("اول عنوان یا متن را بنویسید.", "Write a title or some text first."))
                return
            }
            if (!RewriteAi.ready(act)) return
            aiStop?.set(true)
            val before = body.text.toString()
            val prefix = if (append && before.isNotBlank()) before.trimEnd() + "\n\n" else ""
            counter.text = AppLang.t("⏳ هوش مصنوعی می‌نویسد…", "⏳ AI is writing…")
            aiStop = RewriteAi.run(act, order, source, { part -> body.setText(prefix + part) }) { out, err ->
                if (out != null) body.setText(prefix + out) else {
                    body.setText(before)
                    toast(err ?: "")
                }
                body.setSelection(body.text.length)
            }
        }
        fun source() = body.text.toString().ifBlank { title.text.toString() }
        val tools = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        fun tool(name: String, action: () -> Unit) {
            tools.addView(label("✨ $name", 13f).apply {
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setOnClickListener { action() }
            })
        }
        tool(AppLang.t("نوشتن از عنوان", "Write from title")) {
            ai("دربارهٔ این عنوان یک مقالهٔ فارسی منظم با مقدمه، بدنه و جمع‌بندی بنویس.", title.text.toString())
        }
        tool(AppLang.t("ادامه بده", "Continue")) { ai("ادامهٔ این مقاله را بنویس؛ فقط بخش تازه را بده.", source(), append = true) }
        tool(AppLang.t("بهتر کن", "Improve")) { ai("این متن را روان‌تر و منظم‌تر بازنویسی کن.", body.text.toString()) }
        tool(AppLang.t("اصلاح املا", "Fix")) { ai("فقط غلط‌های املایی، دستوری و نیم‌فاصله‌ها را درست کن.", body.text.toString()) }
        tool(AppLang.t("خلاصه", "Summarize")) { ai("این متن را خلاصه کن.", body.text.toString()) }
        tool(AppLang.t("رسمی", "Formal")) { ai("این متن را رسمی بازنویسی کن.", body.text.toString()) }
        tool(AppLang.t("به انگلیسی", "To English")) { ai("این متن را به انگلیسی ترجمه کن.", body.text.toString()) }
        col.addView(android.widget.HorizontalScrollView(act).apply { addView(tools) }, gap(4))

        AlertDialog.Builder(act)
            .setTitle("📰 " + AppLang.t("نوشتن مقاله", "Write an article"))
            .setView(scroll(col))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val att = OfflineTalarProtocol.cleanAttach(OfflineAttach(AttachKind.ARTICLE, name = title.text.toString(), body = body.text.toString()))
                if (att == null) toast(AppLang.t("متن مقاله خالی است.", "The article is empty.")) else sendNow(att)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .setOnDismissListener { aiStop?.set(true) }
            .showStyled()
    }

    // ------------------------------------------------------------------ چک‌لیست و نظرسنجی

    /** فهرستی از کادرهای متن که کاربر می‌تواند به آن مورد اضافه کند. */
    private fun dynamicFields(col: LinearLayout, hintFa: String, hintEn: String, start: Int, max: Int): List<EditText> {
        val fields = ArrayList<EditText>()
        val holder = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        fun add() {
            if (fields.size >= max) return
            val f = field(AppLang.t("$hintFa ${fields.size + 1}", "$hintEn ${fields.size + 1}"), 1, OfflineTalarProtocol.MAX_ITEM)
            fields.add(f)
            holder.addView(f, gap(6))
        }
        repeat(start) { add() }
        col.addView(holder)
        col.addView(label("➕ " + AppLang.t("مورد تازه", "Add another"), 13f, bold = true, color = accent()).apply {
            setPadding(0, dp(10), 0, dp(4))
            setOnClickListener { if (fields.size < max) add() else toast(AppLang.t("بیشتر نمی‌شود.", "That's the maximum.")) }
        })
        return fields
    }

    private fun composeChecklist() {
        val col = column()
        val title = field(AppLang.t("عنوان چک‌لیست", "Checklist title"), 1, OfflineTalarProtocol.MAX_TITLE)
        col.addView(title)
        col.addView(label(AppLang.t("همهٔ افراد تالار می‌توانند مورد‌ها را تیک بزنند.", "Everyone in the hall can tick the items."), 11.5f, color = sec()), gap(4))
        val items = dynamicFields(col, "مورد", "Item", 3, OfflineTalarProtocol.MAX_CHECK_ITEMS)
        AlertDialog.Builder(act)
            .setTitle("✅ " + AppLang.t("ساخت چک‌لیست", "New checklist"))
            .setView(scroll(col))
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val att = OfflineTalarProtocol.cleanAttach(
                    OfflineAttach(AttachKind.CHECKLIST, name = title.text.toString(), items = items.map { it.text.toString() })
                )
                if (att == null) toast(AppLang.t("دست‌کم یک مورد بنویسید.", "Write at least one item.")) else sendNow(att)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** نظرسنجی مثل تلگرام و با امکانات بیشتر؛ صفحهٔ ساخت در [OfflineTalarPollComposer] است. */
    private fun composePoll() {
        OfflineTalarPollComposer(act) { att -> sendNow(att) }.show()
    }

    private fun sendNow(att: OfflineAttach) {
        report(send(att, ""))
    }

    // ------------------------------------------------------------------ وویس

    private fun recordVoice() {
        val ov = openVoice
        if (ov != null) {
            ov()
            return
        }
        askMicPerm { ok ->
            if (!ok) {
                toast(AppLang.t("برای ضبط وویس مجوز میکروفون لازم است.", "The microphone permission is needed to record."))
                return@askMicPerm
            }
            voiceDialog()
        }
    }

    private fun voiceDialog() {
        val rec = OfflineTalarMedia.VoiceRec(act)
        var recorded: File? = null
        var player: MediaPlayer? = null

        val col = column()
        val timer = label("0:00", 28f, bold = true).apply { gravity = Gravity.CENTER }
        val hint = label(AppLang.t("برای شروع ضبط، دکمه را بزنید.", "Tap the button to start recording."), 12f, color = sec()).apply { gravity = Gravity.CENTER }
        val level = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val mainBtn = label("⏺ " + AppLang.t("شروع ضبط", "Record"), 15f, bold = true, color = ThemeManager.themeColor(act, R.attr.appOnAccent)).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply { setColor(accent()); cornerRadius = dp(24).toFloat() }
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        val listen = label("▶ " + AppLang.t("شنیدن", "Listen"), 13f, bold = true, color = accent()).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(10), dp(10), dp(10), dp(4))
        }
        col.addView(timer); col.addView(level, gap(4)); col.addView(hint, gap(4)); col.addView(mainBtn, gap(10)); col.addView(listen, gap(4))

        val ticker = object : Runnable {
            override fun run() {
                if (rec.isRecording) {
                    timer.text = OfflineTalarMedia.durText(rec.elapsedMs())
                    level.progress = (rec.level() * 100 / 12000).coerceIn(0, 100)
                    this@OfflineTalarAttachMenu.main.postDelayed(this, 150L)
                }
            }
        }
        val dialog = AlertDialog.Builder(act)
            .setTitle("🎙 " + AppLang.t("ضبط وویس", "Record a voice message"))
            .setView(col)
            .setPositiveButton(AppLang.t("ارسال", "Send"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        fun stopRecording() {
            if (!rec.isRecording) return
            recorded = rec.stop()
            mainBtn.text = "🔁 " + AppLang.t("ضبط دوباره", "Record again")
            if (recorded == null) {
                hint.text = AppLang.t("ضبط خیلی کوتاه بود؛ دوباره امتحان کنید.", "Too short; try again.")
                listen.visibility = View.GONE
            } else {
                hint.text = AppLang.t("آمادهٔ ارسال است.", "Ready to send.")
                listen.visibility = View.VISIBLE
            }
            level.progress = 0
        }
        rec.onAutoStop = { stopRecording() }
        mainBtn.setOnClickListener {
            if (rec.isRecording) {
                stopRecording()
            } else {
                try { player?.release() } catch (_: Exception) { }
                player = null
                recorded?.delete()
                recorded = null
                try {
                    rec.start()
                    mainBtn.text = "⏹ " + AppLang.t("پایان ضبط", "Stop")
                    hint.text = AppLang.t("در حال ضبط… (حداکثر ۵ دقیقه)", "Recording… (up to 5 minutes)")
                    listen.visibility = View.GONE
                    this@OfflineTalarAttachMenu.main.post(ticker)
                } catch (e: Exception) {
                    toast(AppLang.t("شروع ضبط ممکن نشد.", "Couldn't start recording.") + " " + (e.message ?: ""))
                }
            }
        }
        listen.setOnClickListener {
            val f = recorded ?: return@setOnClickListener
            try {
                player?.release()
                player = MediaPlayer().apply {
                    setDataSource(f.absolutePath)
                    setOnCompletionListener { listen.text = "▶ " + AppLang.t("شنیدن", "Listen") }
                    prepare()
                    start()
                }
                listen.text = "🔊 …"
            } catch (_: Exception) {
            }
        }
        dialog.setOnDismissListener {
            rec.cancel()
            try { player?.release() } catch (_: Exception) { }
            player = null
        }
        dialog.showStyled()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (rec.isRecording) stopRecording()
            val f = recorded
            if (f == null) {
                toast(AppLang.t("اول صدایی ضبط کنید.", "Record something first."))
                return@setOnClickListener
            }
            recorded = null          // فایل از این به بعد دست آماده‌سازی است، نه پاک‌سازی پنجره
            dialog.dismiss()
            OfflineTalarMedia.io.execute {
                try {
                    val p = OfflineTalarMedia.prepareVoice(act, f)
                    act.runOnUiThread { report(send(p.att, "")) }
                } catch (e: Throwable) {
                    act.runOnUiThread { toast(e.message ?: AppLang.t("آماده‌سازی وویس ناموفق بود.", "Preparing the voice message failed.")) }
                }
            }
        }
    }
}
