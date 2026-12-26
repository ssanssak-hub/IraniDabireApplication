package com.example.persianfontkeyboard

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

/**
 * «پخش زنده فیلم» — صفحهٔ اصلی.
 *
 * کاربر لینک مستقیم فیلم را می‌دهد یا فیلمی از گوشی می‌ردارد و سه راه دارد:
 *  ۱) پخش زنده (استریم، بدون دانلود)
 *  ۲) دانلود و تماشا همزمان (بخش دانلودشده را همان لحظه می‌بیند)
 *  ۳) فقط دانلود (صبر می‌کند)
 * دانلودها اینجا با نوار پیشرفت، درصد، حجم دانلودشده/باقی‌مانده، سرعت و زمان باقی‌مانده نمایش داده می‌شوند و
 * توقف، ادامه و لغو دارند. فیلم‌های کامل‌شده در «فیلم‌های ساخته‌شده» (استودیوی زیرنویس) هم دیده می‌شوند.
 */
class LiveMovieActivity : AppCompatActivity(), MovieDownloadManager.Listener {

    private enum class Mode { STREAM, WATCH_WHILE_DOWNLOADING, DOWNLOAD_ONLY }

    private class RowViews(
        val box: LinearLayout,
        val title: TextView,
        val status: TextView,
        val bar: ProgressBar,
        val stats: TextView,
        val btnToggle: Button,
        val btnCancel: Button,
        val btnWatch: Button,
        val btnMore: Button
    )

    private val qualityHeights = intArrayOf(0, 720, 480, 360)

    private lateinit var root: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var headersInput: EditText
    private lateinit var sourceInfo: TextView
    private lateinit var qualitySpinner: Spinner
    private lateinit var btnStream: Button
    private lateinit var btnWatch: Button
    private lateinit var btnDownload: Button
    private lateinit var listBox: LinearLayout
    private lateinit var emptyText: TextView
    private val rows = HashMap<String, RowViews>()

    private var localUri: Uri? = null
    private var localName: String = ""

    private val pickLocal = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            localUri = uri
            localName = displayNameOf(uri)
            urlInput.setText("")
            updateSourceUi()
        }
    }
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // ------------------------------------------------------------------ چرخهٔ حیات

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        MovieDownloadManager.ensure(this)
        buildUi()
        MainMenuApply.attach(this, MenuTarget.SUBTITLE_CREATE)
        // اگر اندروید هنگام باز بودن انتخاب‌گر فایل (یا با چرخش صفحه) این صفحه را از نو بسازد، انتخاب نباید گم شود
        savedInstanceState?.let { st ->
            urlInput.setText(st.getString("url").orEmpty())
            localName = st.getString("local_name").orEmpty()
            localUri = st.getString("local_uri")?.let { Uri.parse(it) }
        }
        updateSourceUi()
        // لینکِ رسیده فقط بار اول پردازش می‌شود تا روی انتخاب ذخیره‌شده ننشیند
        if (savedInstanceState == null) handleIncoming(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("url", urlInput.text.toString())
        outState.putString("local_name", localName)
        outState.putString("local_uri", localUri?.toString())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    /** لینکی که از برنامه‌های دیگر (تلگرام، مرورگر، …) با «اشتراک‌گذاری» یا «باز کردن با» رسیده را در کادر می‌گذارد. */
    private fun handleIncoming(i: Intent?) {
        if (i == null) return
        val url = when (i.action) {
            Intent.ACTION_SEND -> MovieFormat.extractUrl(i.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_VIEW -> i.dataString?.takeIf { MovieFormat.isHttpUrl(it) }
            else -> null
        } ?: return
        localUri = null
        localName = ""
        urlInput.setText(url)
        updateSourceUi()
        toast(AppLang.t("لینک دریافت شد؛ یکی از سه گزینهٔ شروع را بزنید", "Link received; choose one of the three start options"))
        i.action = null
    }

    override fun onStart() {
        super.onStart()
        MovieDownloadManager.addListener(this)
        refreshAll()
    }

    override fun onStop() {
        MovieDownloadManager.removeListener(this)
        super.onStop()
    }

    override fun onDownloadChanged(task: MovieDownload) {
        if (isFinishing || isDestroyed) return
        if (task.state == DlState.CANCELED) {
            rows.remove(task.id)?.let { listBox.removeView(it.box) }
            updateEmpty()
            return
        }
        val row = rows[task.id] ?: createRow(task, atTop = true)
        updateRow(row, task)
        updateEmpty()
    }

    // ------------------------------------------------------------------ ساخت صفحه

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun textColorAttr() = attrColor(R.attr.appText, Color.BLACK)
    private fun secondaryAttr() = attrColor(R.attr.appSecondaryText, Color.GRAY)
    private fun fa() = !AppLang.isEnglish
    private fun num(s: String) = TehranTime.faDigits(s)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun card(title: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(attrColor(R.attr.appSurface, Color.LTGRAY))
            }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(10), dp(6), dp(10), dp(6))
        root.addView(box, lp)
        box.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColorAttr())
            setPadding(0, 0, 0, dp(6))
        })
        return box
    }

    private fun label(parent: LinearLayout, text: String, size: Float = 13f, secondary: Boolean = false): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(if (secondary) secondaryAttr() else textColorAttr())
            setPadding(0, dp(3), 0, dp(3))
        }
        parent.addView(tv)
        return tv
    }

    private fun rowOf(parent: LinearLayout): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        parent.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return r
    }

    private fun smallButton(row: LinearLayout, text: String, size: Float = 12f, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = size
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }
        row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return b
    }

    private fun bigButton(parent: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 14f
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return b
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(attrColor(R.attr.appBackground, Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(attrColor(R.attr.appToolbar, Color.DKGRAY))
        }
        bar.addView(android.widget.ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("پخش زنده فیلم", "Live movie player")
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(attrColor(R.attr.appToolbarText, Color.WHITE))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = AppLang.t("فیلم‌های ساخته‌شده", "Videos created")
            textSize = 11f
            setOnClickListener { startActivity(Intent(this@LiveMovieActivity, SubtitleLibraryActivity::class.java)) }
        })
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(28)) }
        scroll.addView(root)
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(outer)

        buildSourceCard()
        buildOptionsCard()
        buildActionsCard()
        // «پخش زنده شبکه‌های تلویزیونی و رادیویی» و «تنظیمات ترجمه و دوبله» به صفحهٔ «استودیو فیلم، زیرنویس و دوبله»
        // (زیر «پخش زنده فیلم» و بالای «تبدیل چندرسانه به متن») منتقل شدند.
        buildDownloadsCard()
    }

    private fun buildSourceCard() {
        val c = card(AppLang.t("۱) منبع فیلم", "1) Movie source"))
        urlInput = EditText(this).apply {
            hint = AppLang.t("لینک فیلم (mp4، m3u8 …) یا صفحهٔ یوتیوب، آپارات، اینستاگرام", "Movie link (mp4, m3u8 …) or a YouTube, Aparat or Instagram page")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textSize = 13f
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                    if (!s.isNullOrBlank() && localUri != null) {
                        localUri = null
                        localName = ""
                        updateSourceUi()
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        c.addView(urlInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val r = rowOf(c)
        smallButton(r, AppLang.t("چسباندن لینک", "Paste link")) { pasteLink() }
        smallButton(r, AppLang.t("انتخاب فیلم از گوشی", "Choose from phone")) { pickLocal.launch(arrayOf("video/*")) }
        val r2 = rowOf(c)
        smallButton(r2, AppLang.t("🕘 تاریخچهٔ لینک‌ها", "🕘 Link history")) { showHistory() }
        sourceInfo = label(c, "", 12f, secondary = true)
    }

    private fun buildOptionsCard() {
        val c = card(AppLang.t("۲) کیفیت و تنظیمات دانلود", "2) Download quality and options"))
        label(c, AppLang.t("کیفیت فیلم هنگام دانلود:", "Movie quality when downloading:"))
        val items = listOf(
            AppLang.t("اصلی (بدون تغییر)", "Original (unchanged)"),
            AppLang.t("۷۲۰p (کم‌حجم‌تر)", "720p (smaller)"),
            AppLang.t("۴۸۰p (کم‌حجم)", "480p (small)"),
            AppLang.t("۳۶۰p (خیلی کم‌حجم)", "360p (very small)")
        )
        qualitySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@LiveMovieActivity, android.R.layout.simple_spinner_dropdown_item, items)
            setSelection(getSharedPreferences("movie_ui", Context.MODE_PRIVATE).getInt("quality_index", 0).coerceIn(0, items.size - 1))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    getSharedPreferences("movie_ui", Context.MODE_PRIVATE).edit().putInt("quality_index", pos).apply()
                }
            }
        }
        c.addView(qualitySpinner)
        label(
            c,
            AppLang.t(
                "اگر کیفیت پایین‌تر بخواهید، فیلم بعد از پایان دانلود با FFmpeg کوچک می‌شود (تماشای همزمان از فایل اصلی است). فیلمی که از قبل هم‌اندازه یا کوچک‌تر است تغییر نمی‌کند.",
                "If you choose a lower quality, the movie is shrunk with FFmpeg after the download ends (watching while downloading uses the original file). A movie that is already that size or smaller isn't changed."
            ), 11f, secondary = true
        )
        buildAdvancedOptions(c)
        c.addView(CheckBox(this).apply {
            text = AppLang.t("پس از پایان دانلود، خودکار در گالری ذخیره شود", "Automatically save to the gallery after the download ends")
            textSize = 13f
            setTextColor(textColorAttr())
            isChecked = MovieDownloadManager.autoSaveToGallery
            setOnCheckedChangeListener { _, checked -> MovieDownloadManager.autoSaveToGallery = checked }
        })
    }

    private fun optionSpinner(parent: LinearLayout, items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        sp.setSelection(selected.coerceIn(0, items.size - 1))
        sp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) { onSelect(pos) }
        }
        parent.addView(sp)
    }

    private fun buildAdvancedOptions(c: LinearLayout) {
        c.addView(CheckBox(this).apply {
            text = AppLang.t("فقط با وای‌فای دانلود شود (با اینترنت سیم‌کارت صبر می‌کند)", "Download only on Wi-Fi (waits on mobile data)")
            textSize = 13f
            setTextColor(textColorAttr())
            isChecked = MovieDownloadManager.wifiOnly
            setOnCheckedChangeListener { _, checked -> MovieDownloadManager.wifiOnly = checked }
        })
        label(c, AppLang.t("محدودیت سرعت دانلود:", "Download speed limit:"))
        val limits = intArrayOf(0, 256, 512, 1024, 2048)
        optionSpinner(c, listOf(
            AppLang.t("نامحدود", "Unlimited"), "256 KB/s", "512 KB/s", "1 MB/s", "2 MB/s"
        ), limits.indexOf(MovieDownloadManager.speedLimitKBps).coerceAtLeast(0)) { MovieDownloadManager.speedLimitKBps = limits[it] }
        label(c, AppLang.t("تعداد اتصال همزمان (سرعت بیشتر روی سرورهای سازگار):", "Simultaneous connections (faster on compatible servers):"))
        val conns = intArrayOf(1, 2, 4, 8)
        optionSpinner(c, conns.map { TehranTime.faDigits(it.toString()) }, conns.indexOf(MovieDownloadManager.connections).coerceAtLeast(0)) { MovieDownloadManager.connections = conns[it] }
        val dirs = MovieStore.dirs(this)
        label(c, AppLang.t("محل ذخیرهٔ دانلودهای تازه:", "Where to save new downloads:"))
        optionSpinner(c, dirs.mapIndexed { i, d ->
            val name = if (i == 0) AppLang.t("حافظهٔ داخلی گوشی", "Phone storage") else AppLang.t("کارت SD / حافظهٔ دوم", "SD card / second storage")
            TehranTime.faDigits("$name — " + MovieFormat.bytes(d.usableSpace, fa()) + AppLang.t(" خالی", " free"))
        }, MovieStore.selectedIndex(this)) { MovieStore.setSelectedIndex(this, it) }
        label(c, AppLang.t("هدرهای پیشرفته برای لینک‌های محافظت‌شده (اختیاری؛ هر خط «Name: value»، مثل Referer یا Cookie):", "Advanced headers for protected links (optional; one “Name: value” per line, e.g. Referer or Cookie):"), 12f, secondary = true)
        headersInput = EditText(this).apply {
            hint = "Referer: https://example.com/"
            minLines = 2
            maxLines = 5
            textSize = 12f
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        c.addView(headersInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildActionsCard() {
        val c = card(AppLang.t("۳) شروع", "3) Start"))
        btnStream = bigButton(c, "") { go(Mode.STREAM) }
        btnWatch = bigButton(c, "") { go(Mode.WATCH_WHILE_DOWNLOADING) }
        btnDownload = bigButton(c, "") { go(Mode.DOWNLOAD_ONLY) }
        label(
            c,
            AppLang.t(
                "دانلود را می‌توانید هر لحظه متوقف و بعداً ادامه دهید؛ حتی با بستن برنامه، دانلود در پس‌زمینه ادامه می‌یابد.",
                "You can pause a download at any time and continue later; even if you close the app, downloading continues in the background."
            ), 11f, secondary = true
        )
    }

    private fun buildDownloadsCard() {
        val c = card(AppLang.t("دانلودها", "Downloads"))
        emptyText = label(c, AppLang.t("هنوز دانلودی ندارید.", "You have no downloads yet."), 12f, secondary = true)
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ------------------------------------------------------------------ منبع و دستورها

    private fun displayNameOf(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) return it.getString(0)
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment ?: "movie"
    }

    private fun pasteLink() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val txt = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (txt.isEmpty()) toast(AppLang.t("چیزی در کلیپ‌بورد نیست", "The clipboard is empty"))
            else urlInput.setText(txt)
        } catch (_: Exception) {
            toast(AppLang.t("خواندن کلیپ‌بورد ممکن نشد", "Couldn't read the clipboard"))
        }
    }

    private fun updateSourceUi() {
        val local = localUri != null
        sourceInfo.text = if (local) AppLang.t("فیلم انتخاب‌شده از گوشی: $localName", "Movie chosen from the phone: $localName")
        else AppLang.t("لینک را بچسبانید یا فیلمی از گوشی انتخاب کنید.", "Paste a link or choose a movie from the phone.")
        btnStream.text = if (local) AppLang.t("▶  پخش مستقیم از گوشی", "▶  Play directly from the phone")
        else AppLang.t("▶  پخش زنده (استریم، بدون دانلود)", "▶  Live play (stream, no download)")
        btnWatch.text = if (local) AppLang.t("⬇▶  کپی در برنامه و تماشا همزمان", "⬇▶  Copy into the app and watch meanwhile")
        else AppLang.t("⬇▶  دانلود و تماشا همزمان", "⬇▶  Download and watch meanwhile")
        btnDownload.text = if (local) AppLang.t("⬇  فقط کپی در برنامه", "⬇  Only copy into the app")
        else AppLang.t("⬇  فقط دانلود (صبر می‌کنم)", "⬇  Download only (I'll wait)")
    }

    private fun qualityHeight(): Int = qualityHeights.getOrElse(qualitySpinner.selectedItemPosition) { 0 }

    private fun go(mode: Mode) {
        val lu = localUri
        if (lu != null) {
            when (mode) {
                Mode.STREAM -> startActivity(
                    Intent(this, LiveMoviePlayerActivity::class.java)
                        .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_URI)
                        .putExtra(LiveMoviePlayerActivity.EXTRA_URI, lu.toString())
                        .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, localName)
                )
                else -> {
                    val t = MovieDownloadManager.enqueue(lu.toString(), true, localName.substringBeforeLast('.', localName), qualityHeight())
                    afterEnqueue(t, mode)
                }
            }
            return
        }
        val url = urlInput.text.toString().trim()
        if (!MovieFormat.isHttpUrl(url)) {
            toast(AppLang.t("یک لینک http یا https معتبر بنویسید یا فیلمی از گوشی انتخاب کنید", "Enter a valid http or https link or choose a movie from the phone"))
            return
        }
        // لینک صفحهٔ وب (یوتیوب، آپارات، اینستاگرام، …) اول به لینک واقعی فیلم تبدیل می‌شود؛
        // پلیر و دانلودر فقط لینک مستقیم فیلم را می‌فهمند.
        val maxH = if (mode == Mode.STREAM) 0 else qualityHeight()
        resolveThen(url, maxH) { r -> proceedWithResolved(mode, url, r) }
    }

    /** لینک مستقیم است؟ همان لحظه ادامه می‌دهد؛ وگرنه در پس‌زمینه استخراج می‌کند و پنجرهٔ «در حال استخراج» نشان می‌دهد. */
    private fun resolveThen(url: String, maxHeight: Int, done: (MovieLinkResolver.Resolved) -> Unit) {
        val hdr = headersText()
        if (MovieLinkResolver.kindOf(url) == MovieLinkResolver.Kind.DIRECT) {
            done(MovieLinkResolver.Resolved(url, null, hdr, "direct"))
            return
        }
        val msg = TextView(this).apply {
            text = AppLang.t("در حال بررسی لینک…", "Checking the link…")
            textSize = 14f
            setTextColor(textColorAttr())
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        val bar = ProgressBar(this).apply { isIndeterminate = true }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(msg)
            addView(bar)
            setPadding(0, 0, 0, dp(12))
        }
        val canceled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("آماده‌سازی لینک", "Preparing the link"))
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> canceled.set(true) }
            .showStyled()
        val appCtx = applicationContext
        Thread {
            val res: MovieLinkResolver.Resolved? = try {
                MovieLinkResolver.resolve(appCtx, url, hdr, maxHeight) { st -> runOnUiThread { msg.text = st } }
            } catch (e: MovieLinkResolver.ResolveException) {
                runOnUiThread {
                    if (canceled.get() || isFinishing || isDestroyed) return@runOnUiThread
                    runCatching { dlg.dismiss() }
                    showResolveError(e.userMessage())
                }
                null
            } catch (e: Throwable) {
                runOnUiThread {
                    if (canceled.get() || isFinishing || isDestroyed) return@runOnUiThread
                    runCatching { dlg.dismiss() }
                    showResolveError(AppLang.t("استخراج لینک فیلم ناموفق بود: ", "Extracting the movie link failed: ") + (e.message ?: e.javaClass.simpleName))
                }
                null
            }
            if (res != null) runOnUiThread {
                runCatching { dlg.dismiss() }
                if (!canceled.get() && !isFinishing && !isDestroyed) done(res)
            }
        }.start()
    }

    private fun showResolveError(message: String) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("لینک فیلم پیدا نشد", "Couldn't get the movie link"))
            .setMessage(message)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun proceedWithResolved(mode: Mode, originalUrl: String, r: MovieLinkResolver.Resolved) {
        val title = MovieFormat.sanitize(r.title ?: MovieFormat.titleFromUrl(originalUrl))
        if (mode == Mode.STREAM) {
            addHistory(originalUrl)
            startActivity(
                Intent(this, LiveMoviePlayerActivity::class.java)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_STREAM)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_HEADERS, r.headers)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_URL, r.url)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_ORIGIN, if (r.via == "direct") "" else originalUrl)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, title)
            )
            return
        }
        // اگر همین لینک قبلاً دانلود شده یا نیمه‌کاره است، همان را ادامه می‌دهیم
        val existing = MovieDownloadManager.all().firstOrNull { it.source == r.url && it.state != DlState.CANCELED }
        val t = if (existing != null) {
            if (existing.state == DlState.PAUSED || existing.state == DlState.FAILED) MovieDownloadManager.resume(existing.id)
            existing
        } else {
            MovieDownloadManager.enqueue(r.url, false, title, qualityHeight(), r.headers)
        }
        addHistory(originalUrl)
        afterEnqueue(t, mode)
    }

    private fun afterEnqueue(t: MovieDownload, mode: Mode) {
        refreshAll()
        if (mode == Mode.WATCH_WHILE_DOWNLOADING) openPlayer(t)
        else toast(AppLang.t("دانلود شروع شد؛ پیشرفت را در همین صفحه می‌بینید", "The download started; you can follow it on this page"))
    }

    private fun headersText(): String = if (::headersInput.isInitialized) headersInput.text.toString().trim() else ""

    private fun openPlayer(t: MovieDownload) {
        // m3u8/mpd با FFmpeg دانلود می‌شود و در حین دانلود قابل‌پخش نیست؛ پخش زنده + دانلود در پس‌زمینه
        if (t.isAdaptive && t.state != DlState.COMPLETED) {
            startActivity(
                Intent(this, LiveMoviePlayerActivity::class.java)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_STREAM)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_URL, t.source)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_HEADERS, t.headers)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_TASK_ID, t.id)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, t.title)
            )
            return
        }
        startActivity(
            Intent(this, LiveMoviePlayerActivity::class.java)
                .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_TASK)
                .putExtra(LiveMoviePlayerActivity.EXTRA_TASK_ID, t.id)
                .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, t.title)
        )
    }

    // ------------------------------------------------------------------ ردیف دانلودها

    private fun refreshAll() {
        val list = MovieDownloadManager.all().filter { it.state != DlState.CANCELED }
        val ids = list.map { it.id }.toSet()
        rows.keys.filter { it !in ids }.forEach { id -> rows.remove(id)?.let { listBox.removeView(it.box) } }
        // قدیمی‌ترین اول ساخته می‌شود و هر ردیف بالای فهرست می‌نشیند؛ پس تازه‌ترین بالاست
        list.reversed().forEach { t -> if (rows[t.id] == null) createRow(t, atTop = true) }
        list.forEach { t -> rows[t.id]?.let { updateRow(it, t) } }
        updateEmpty()
    }

    private fun updateEmpty() {
        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun createRow(t: MovieDownload, atTop: Boolean): RowViews {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), secondaryAttr())
            }
        }
        val title = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColorAttr())
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        box.addView(title)
        val status = TextView(this).apply { textSize = 12f; setTextColor(secondaryAttr()) }
        box.addView(status)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply { topMargin = dp(6); bottomMargin = dp(4) })
        val stats = TextView(this).apply { textSize = 12f; setTextColor(textColorAttr()) }
        box.addView(stats)
        val r = rowOf(box)
        val toggle = smallButton(r, "", 11f) { onToggle(t.id) }
        val cancel = smallButton(r, "", 11f) { onCancel(t.id) }
        val watch = smallButton(r, "", 11f) { MovieDownloadManager.get(t.id)?.let { openPlayer(it) } }
        val more = smallButton(r, "⋯", 14f) { MovieDownloadManager.get(t.id)?.let { showMore(it) } }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, dp(4), 0, dp(4))
        if (atTop) listBox.addView(box, 0, lp) else listBox.addView(box, lp)
        val row = RowViews(box, title, status, bar, stats, toggle, cancel, watch, more)
        rows[t.id] = row
        return row
    }

    private fun updateRow(v: RowViews, t: MovieDownload) {
        val fa = fa()
        v.title.text = t.title
        val done = t.downloadedBytes
        val total = t.totalBytes
        val pct = t.percent()
        v.status.text = when (t.state) {
            DlState.QUEUED -> AppLang.t("در صف…", "Queued…")
            DlState.DOWNLOADING -> t.note ?: if (t.isLocal) AppLang.t("در حال کپی…", "Copying…") else AppLang.t("در حال دانلود…", "Downloading…")
            DlState.PAUSED -> AppLang.t("متوقف شد — می‌توانید ادامه دهید", "Paused — you can continue")
            DlState.PROCESSING -> AppLang.t("در حال تبدیل به کیفیت ${num(t.qualityHeight.toString())}p …", "Converting to ${t.qualityHeight}p …")
            DlState.COMPLETED -> AppLang.t("کامل شد ✓", "Completed ✓")
            DlState.FAILED -> AppLang.t("ناموفق: ", "Failed: ") + (t.error ?: "")
            DlState.CANCELED -> ""
        }
        // نوار پیشرفت
        when {
            t.state == DlState.PROCESSING -> { v.bar.isIndeterminate = false; v.bar.progress = t.processPercent * 10 }
            t.state == DlState.COMPLETED -> { v.bar.isIndeterminate = false; v.bar.progress = 1000 }
            total > 0 -> { v.bar.isIndeterminate = false; v.bar.progress = ((done.toDouble() / total) * 1000).toInt().coerceIn(0, 1000) }
            t.state == DlState.DOWNLOADING -> v.bar.isIndeterminate = true
            else -> { v.bar.isIndeterminate = false; v.bar.progress = 0 }
        }
        // آمار: درصد • دانلودشده از کل • باقی‌مانده • سرعت • زمان مانده
        val parts = mutableListOf<String>()
        when (t.state) {
            DlState.COMPLETED -> {
                parts.add(MovieFormat.bytes(if (total > 0) total else done, fa))
                parts.add(t.ext.uppercase())
            }
            DlState.PROCESSING -> parts.add("${t.processPercent}%")
            else -> {
                if (total > 0) parts.add("$pct%")
                parts.add(MovieFormat.bytes(done, fa) + (if (total > 0) AppLang.t(" از ", " of ") + MovieFormat.bytes(total, fa) else ""))
                if (total > 0) parts.add(AppLang.t("باقی‌مانده ", "remaining ") + MovieFormat.bytes(total - done, fa))
                if (t.state == DlState.DOWNLOADING) {
                    parts.add(MovieFormat.speed(t.speedBps, fa))
                    parts.add(MovieFormat.eta(t.etaSeconds(), fa))
                }
            }
        }
        v.stats.text = num(parts.joinToString("  •  "))

        // دکمه‌ها
        when (t.state) {
            DlState.COMPLETED -> {
                v.btnToggle.visibility = View.GONE
                v.btnCancel.visibility = View.GONE
                v.btnWatch.text = AppLang.t("▶ پخش", "▶ Play")
            }
            DlState.PROCESSING -> {
                v.btnToggle.visibility = View.VISIBLE
                v.btnToggle.text = AppLang.t("رد کردن تبدیل", "Skip conversion")
                v.btnCancel.visibility = View.GONE
                v.btnWatch.text = AppLang.t("▶ تماشا", "▶ Watch")
            }
            DlState.PAUSED, DlState.FAILED -> {
                v.btnToggle.visibility = View.VISIBLE
                v.btnToggle.text = AppLang.t("▶ ادامه", "▶ Resume")
                v.btnCancel.visibility = View.VISIBLE
                v.btnCancel.text = AppLang.t("✕ لغو", "✕ Cancel")
                v.btnWatch.text = AppLang.t("👁 تماشا", "👁 Watch")
            }
            else -> {
                v.btnToggle.visibility = View.VISIBLE
                v.btnToggle.text = AppLang.t("⏸ توقف", "⏸ Pause")
                v.btnCancel.visibility = View.VISIBLE
                v.btnCancel.text = AppLang.t("✕ لغو", "✕ Cancel")
                v.btnWatch.text = AppLang.t("👁 تماشا", "👁 Watch")
            }
        }
        v.btnWatch.isEnabled = t.state == DlState.COMPLETED || t.downloadedBytes > 0 || t.state == DlState.DOWNLOADING || t.state == DlState.QUEUED
    }

    private fun onToggle(id: String) {
        val t = MovieDownloadManager.get(id) ?: return
        when (t.state) {
            DlState.PAUSED, DlState.FAILED -> MovieDownloadManager.resume(id)
            DlState.DOWNLOADING, DlState.QUEUED, DlState.PROCESSING -> MovieDownloadManager.pause(id)
            else -> {}
        }
    }

    private fun onCancel(id: String) {
        val t = MovieDownloadManager.get(id) ?: return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("لغو دانلود", "Cancel download"))
            .setMessage(AppLang.t("دانلود «${t.title}» لغو و بخش دانلودشده پاک شود؟", "Cancel the download of “${t.title}” and delete what was downloaded?"))
            .setPositiveButton(AppLang.t("لغو دانلود", "Cancel download")) { _, _ -> MovieDownloadManager.cancel(id) }
            .setNegativeButton(AppLang.t("ادامه می‌دهم", "Keep it"), null)
            .showStyled()
    }

    private fun showMore(t: MovieDownload) {
        val completed = t.state == DlState.COMPLETED
        val items = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        if (completed) {
            items.add(AppLang.t("ذخیره در گالری گوشی", "Save to the phone gallery")); actions.add { saveToGallery(t) }
            items.add(AppLang.t("اشتراک‌گذاری", "Share")); actions.add { share(t) }
            items.add(AppLang.t("حذف از فهرست (فیلم می‌ماند)", "Remove from list (keep the movie)")); actions.add { MovieDownloadManager.remove(t.id, false) }
            items.add(AppLang.t("حذف فیلم از گوشی", "Delete the movie from the phone")); actions.add { confirmDelete(t) }
        } else {
            if (!t.isLocal) {
                items.add(AppLang.t("کپی لینک", "Copy link")); actions.add {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("link", t.source))
                    toast(AppLang.t("لینک کپی شد", "Link copied"))
                }
            }
            items.add(AppLang.t("لغو و پاک‌کردن", "Cancel and delete")); actions.add { onCancel(t.id) }
        }
        AlertDialog.Builder(this)
            .setTitle(t.title)
            .setItems(items.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun fileOf(t: MovieDownload): File? = t.finalPath?.let { File(it) }?.takeIf { it.exists() }

    private fun saveToGallery(t: MovieDownload) {
        val f = fileOf(t) ?: return
        if (!MediaExport.isSupported()) {
            toast(AppLang.t("ذخیرهٔ مستقیم در گالری از اندروید ۱۰ به بالا ممکن است؛ از «اشتراک‌گذاری» استفاده کنید", "Direct saving to the gallery needs Android 10 or later; use “Share”"))
            return
        }
        toast(AppLang.t("در حال ذخیره…", "Saving…"))
        Thread {
            val ok = MediaExport.saveVideoToGallery(this, f, MovieStore.mimeOf(f))
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                toast(if (ok) AppLang.t("فیلم در گالری (پوشهٔ Movies/DabireIrani) ذخیره شد", "The movie was saved in the gallery (Movies/DabireIrani folder)") else AppLang.t("ذخیره در گالری ناموفق بود", "Saving to the gallery failed"))
            }
        }.start()
    }

    private fun share(t: MovieDownload) {
        val f = fileOf(t) ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = MovieStore.mimeOf(f)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, AppLang.t("اشتراک‌گذاری فیلم", "Share video")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"))
        }
    }

    private fun confirmDelete(t: MovieDownload) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف فیلم", "Delete video"))
            .setMessage(AppLang.t("آیا از حذف «${t.title}» از گوشی مطمئن هستید؟", "Are you sure you want to delete “${t.title}” from the phone?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> MovieDownloadManager.remove(t.id, true) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ تاریخچهٔ لینک‌ها

    private fun historyPrefs() = getSharedPreferences("movie_ui", Context.MODE_PRIVATE)

    private fun readHistory(): MutableList<String> {
        val out = mutableListOf<String>()
        try {
            val a = org.json.JSONArray(historyPrefs().getString("history", "[]"))
            for (k in 0 until a.length()) out.add(a.getString(k))
        } catch (_: Exception) {
        }
        return out
    }

    private fun addHistory(url: String) {
        val h = readHistory()
        h.remove(url)
        h.add(0, url)
        val a = org.json.JSONArray()
        h.take(30).forEach { a.put(it) }
        historyPrefs().edit().putString("history", a.toString()).apply()
    }

    private fun showHistory() {
        val h = readHistory()
        if (h.isEmpty()) {
            toast(AppLang.t("تاریخچه خالی است", "The history is empty"))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تاریخچهٔ لینک‌ها", "Link history"))
            .setItems(h.map { MovieFormat.titleFromUrl(it) + "\n" + it.take(60) }.toTypedArray()) { _, which ->
                localUri = null
                localName = ""
                urlInput.setText(h[which])
                updateSourceUi()
            }
            .setNeutralButton(AppLang.t("پاک کردن تاریخچه", "Clear history")) { _, _ -> historyPrefs().edit().remove("history").apply() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
