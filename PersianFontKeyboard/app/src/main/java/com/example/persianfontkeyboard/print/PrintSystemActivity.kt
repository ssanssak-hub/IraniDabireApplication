package com.example.persianfontkeyboard.print

import android.Manifest
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.Calendar
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * «سامانه چاپگری»: چاپ تک‌بعدی (بارکد/برچسب)، دوبعدی (PDF/عکس/متن/QR/صفحهٔ تست) و سه‌بعدی (STL).
 * همهٔ تنظیمات پیش‌فرض حرفه‌ای دارند، قابل تغییرند، خودکار ذخیره می‌شوند و پریست و بازنشانی دارند.
 */
class PrintSystemActivity : AppCompatActivity() {

    private lateinit var kind: PrintKind
    private lateinit var s2d: PrintSettings
    private lateinit var lbl: LabelSettings
    private lateinit var s3d: Print3DSettings

    private lateinit var content: LinearLayout
    private lateinit var tabs: List<Button>
    private lateinit var btnPrint: Button
    private lateinit var btnSave: Button

    private var source2d = Source2D.PDF
    private var pdfUri: Uri? = null
    private var imageUris: List<Uri> = emptyList()
    private var textValue = ""
    private var textFont: String? = null
    private var srcLabel: TextView? = null

    private var previewImage: ImageView? = null
    private var previewInfo: TextView? = null
    private var previewInk: TextView? = null
    private var suggestBox: LinearLayout? = null
    private var suggestKey = ""
    private var suggestDismissed = ""
    private var sheetIndex = 0
    private var sheetTotal = 0
    private var gen = 0
    private var previewSrc: PageSource? = null
    private var previewKey = ""

    private var mesh: Mesh? = null
    /** مسیر مدل STL که از بیرون (مثلاً طراحی آزاد) فرستاده شده و بعد از ساخت صفحه بارگذاری می‌شود. */
    private var pendingModelPath: String? = null
    private var stats: MeshStats? = null
    private var meshView: MeshView? = null
    private var estimateText: TextView? = null
    private var sliceResult: SliceResult? = null
    private var sliceBox: LinearLayout? = null
    @Volatile private var sliceCancel = false
    private var modelInfo: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val refreshRunnable = Runnable { refreshPreview() }

    private var profileBtn: Button? = null
    private val batchUris = ArrayList<Uri>()
    private var batchLabel: TextView? = null
    private var pendingReminder: (() -> Unit)? = null

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val l = r.data?.getStringArrayListExtra(ScanEditorActivity.EXTRA_RESULT_URIS)
        if (r.resultCode == RESULT_OK && !l.isNullOrEmpty()) {
            imageUris = l.map { Uri.parse(it) }
            source2d = Source2D.IMAGE
            previewKey = ""
            sheetIndex = 0
            showKind()
        }
    }
    private val pickBatch = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        if (!l.isNullOrEmpty()) {
            for (u in l) { persist(u); batchUris.add(u) }
            batchLabel?.text = "${batchUris.size} فایل در فهرست دسته‌ای"
        }
    }
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingReminder?.invoke()
        pendingReminder = null
    }

    private fun persist(u: Uri) {
        try {
            contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }

    private val pickPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persist(u)
            pdfUri = u
            source2d = Source2D.PDF
            previewKey = ""
            srcLabel?.text = "فایل: ${FontManager.queryDisplayName(this, u) ?: u.lastPathSegment}"
            sheetIndex = 0
            scheduleRefresh()
        }
    }
    private val pickImages = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        if (!l.isNullOrEmpty()) {
            for (u in l) persist(u)
            imageUris = l
            source2d = Source2D.IMAGE
            previewKey = ""
            srcLabel?.text = "${l.size} عکس انتخاب شد"
            sheetIndex = 0
            scheduleRefresh()
        }
    }
    private val pickModel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) loadModel(u)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun col(attr: Int): Int = ThemeManager.themeColor(this, attr)

    // =============================================================================
    //  چرخهٔ حیات
    // =============================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        s2d = PrintStore.load2D(this)
        lbl = PrintStore.loadLabel(this)
        s3d = PrintStore.load3D(this)
        kind = PrintStore.lastKind(this)
        textFont = getSharedPreferences("print_system_prefs", MODE_PRIVATE).getString("text_font", null)
        readIncomingIntent()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(col(R.attr.appBackground))
        }
        root.addView(buildTopBar(), LinearLayout.LayoutParams(-1, -2))
        root.addView(buildTabs(), LinearLayout.LayoutParams(-1, -2))
        root.addView(buildActionRow(), LinearLayout.LayoutParams(-1, -2))
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(16))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildBottomBar(), LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.PRINT_SYSTEM)
        showKind()
        pendingModelPath?.let { path ->
            pendingModelPath = null
            val f = java.io.File(path)
            if (f.exists()) loadModel(Uri.fromFile(f))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        val ps = previewSrc
        executor.execute { try { ps?.close() } catch (_: Exception) {} }
        executor.shutdown()
    }

    @Suppress("DEPRECATION")
    private fun readIncomingIntent() {
        val i = intent ?: return
        i.getStringExtra(PrintHelper.EXTRA_MODEL)?.let {
            pendingModelPath = it; kind = PrintKind.D3
        }
        i.getStringExtra(PrintHelper.EXTRA_PDF)?.let {
            pdfUri = Uri.parse(it); source2d = Source2D.PDF; kind = PrintKind.D2
        }
        i.getStringArrayListExtra(PrintHelper.EXTRA_IMAGES)?.let { l ->
            if (l.isNotEmpty()) {
                imageUris = l.map { Uri.parse(it) }; source2d = Source2D.IMAGE; kind = PrintKind.D2
            }
        }
        i.getStringExtra(PrintHelper.EXTRA_TEXT)?.let {
            textValue = it; source2d = Source2D.TEXT; kind = PrintKind.D2
        }
        val data: Uri? = i.data ?: (try {
            i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        } catch (_: Exception) {
            null
        })
        if (data != null) {
            val mime = i.type ?: try { contentResolver.getType(data) } catch (_: Exception) { null } ?: ""
            kind = PrintKind.D2
            when {
                mime.contains("pdf") -> { pdfUri = data; source2d = Source2D.PDF }
                mime.startsWith("image") -> { imageUris = listOf(data); source2d = Source2D.IMAGE }
                else -> {
                    val t = i.getStringExtra(Intent.EXTRA_TEXT)
                    if (t != null) { textValue = t; source2d = Source2D.TEXT }
                }
            }
        } else if (i.action == Intent.ACTION_SEND) {
            i.getStringExtra(Intent.EXTRA_TEXT)?.let {
                kind = PrintKind.D2
                val t = it.trim()
                if ((t.startsWith("http://") || t.startsWith("https://")) && !t.contains(' ') && !t.contains('\n')) {
                    s2d.webUrl = t
                    source2d = Source2D.WEB
                } else {
                    textValue = it
                    source2d = Source2D.TEXT
                }
            }
        }
    }

    // =============================================================================
    //  اسکلت صفحه
    // =============================================================================

    private fun roundBg(color: Int, strokeColor: Int, radius: Int = 12): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(radius).toFloat()
        g.setColor(color)
        g.setStroke(dp(1), strokeColor)
        return g
    }

    private fun accentBtn(text: String, color: Int = col(R.attr.appAccent), onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 12f
            setTextColor(col(R.attr.appToolbarText))
            backgroundTintList = ColorStateList.valueOf(color)
            setOnClickListener { onClick() }
        }
    }

    private fun buildTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(col(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = "بازگشت"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_print)
            setColorFilter(col(R.attr.appToolbarText))
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(6) })
        bar.addView(TextView(this).apply {
            text = "سامانه چاپگری"
            setTextColor(col(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        fun small(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; textSize = 10f; minWidth = 0; minimumWidth = 0
            setTextColor(col(R.attr.appToolbarText))
            backgroundTintList = ColorStateList.valueOf(col(R.attr.appPrimary))
            setOnClickListener { f() }
        }
        bar.addView(small("پریست‌ها") { showPresets() }, LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(3) })
        bar.addView(small("تاریخچه") { showHistory() }, LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(3) })
        bar.addView(small("بازنشانی") { confirmReset() }, LinearLayout.LayoutParams(-2, dp(34)))
        return bar
    }

    private fun buildTabs(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        val items = listOf(
            Triple(PrintKind.D1, "تک‌بعدی", R.drawable.ic_print_1d),
            Triple(PrintKind.D2, "دوبعدی", R.drawable.ic_print_2d),
            Triple(PrintKind.D3, "سه‌بعدی", R.drawable.ic_print_3d)
        )
        val list = ArrayList<Button>()
        for (t in items) {
            val b = Button(this).apply {
                text = t.second
                isAllCaps = false
                textSize = 12f
                setCompoundDrawablesWithIntrinsicBounds(0, t.third, 0, 0)
                setOnClickListener {
                    PrintStore.saveKind(this@PrintSystemActivity, t.first)
                    kind = t.first
                    sheetIndex = 0
                    showKind()
                }
            }
            list.add(b)
            row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
        }
        tabs = list
        return row
    }

    private fun buildActionRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), 0, dp(8), dp(2))
        }
        val pb = accentBtn("", col(R.attr.appPrimary)) { showProfiles() }
        profileBtn = pb
        row.addView(pb, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = dp(4) })
        row.addView(accentBtn("صف چاپ و وضعیت", col(R.attr.appPrimary)) { PrintJobTracker.show(this) }, LinearLayout.LayoutParams(0, -2, 1f))
        updateProfileLabel()
        val col2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col2.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(2), dp(8), dp(2)) }
        row2.addView(accentBtn("چاپ دوبارهٔ آخرین کار", col(R.attr.appPrimary)) { reprintLast() }, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = dp(4) })
        row2.addView(accentBtn("گزارش خطا", col(R.attr.appPrimary)) { PrintLog.show(this) }, LinearLayout.LayoutParams(0, -2, 1f))
        col2.addView(row2)
        return col2
    }

    private fun saveLastJob() {
        try {
            val o = JSONObject()
            o.put("src", source2d.name)
            pdfUri?.let { o.put("pdf", it.toString()) }
            if (imageUris.isNotEmpty()) o.put("imgs", JSONArray(imageUris.map { it.toString() }))
            o.put("text", textValue)
            textFont?.let { o.put("font", it) }
            o.put("s", PrintStore.gson.toJson(s2d))
            getSharedPreferences("print_system_prefs", MODE_PRIVATE).edit().putString("last_job", o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun reprintLast() {
        val js = getSharedPreferences("print_system_prefs", MODE_PRIVATE).getString("last_job", null)
        if (js == null) { Toast.makeText(this, "هنوز کاری چاپ نشده است", Toast.LENGTH_SHORT).show(); return }
        try {
            val o = JSONObject(js)
            source2d = Source2D.valueOf(o.getString("src"))
            pdfUri = o.optString("pdf").takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
            val arr = o.optJSONArray("imgs")
            imageUris = if (arr == null) emptyList() else (0 until arr.length()).map { Uri.parse(arr.getString(it)) }
            textValue = o.optString("text")
            textFont = o.optString("font").takeIf { it.isNotEmpty() }
            s2d = PrintStore.gson.fromJson(o.getString("s"), PrintSettings::class.java)
            kind = PrintKind.D2
            PrintStore.saveKind(this, kind)
            previewKey = ""
            showKind()
            doPrint()
        } catch (e: Exception) {
            PrintLog.e(this, "reprintLast", e)
            Toast.makeText(this, "بازیابی آخرین کار ممکن نشد", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateProfileLabel() {
        profileBtn?.text = "چاپگر: " + (PrintProfiles.active(this) ?: "عمومی") + " ▾"
    }

    private fun showProfiles() {
        val names = PrintProfiles.names(this)
        val active = PrintProfiles.active(this)
        val items = ArrayList<String>()
        items.add("➕ ذخیرهٔ تنظیمات فعلی به‌عنوان چاپگر جدید…")
        items.add("○ بدون چاپگر (تنظیمات عمومی)")
        if (names.isNotEmpty()) items.add("✏ تغییر نام / 🗑 حذف…")
        for (n in names) items.add((if (n == active) "✔ " else "● ") + n)
        val base = if (names.isNotEmpty()) 3 else 2
        AlertDialog.Builder(this)
            .setTitle("چاپگرها (هر چاپگر تنظیمات خودش را نگه می‌دارد)")
            .setItems(items.toTypedArray()) { _, i ->
                when {
                    i == 0 -> askProfileName()
                    i == 1 -> { PrintProfiles.setActive(this, null); updateProfileLabel() }
                    i == 2 && names.isNotEmpty() -> manageProfile(names)
                    else -> applyProfile(names[i - base])
                }
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun applyProfile(name: String) {
        PrintProfiles.load2D(this, name)?.let { s2d = it }
        PrintProfiles.loadLabel(this, name)?.let { lbl = it }
        PrintProfiles.setActive(this, name)
        PrintStore.save2D(this, s2d)
        PrintStore.saveLabel(this, lbl)
        previewKey = ""
        updateProfileLabel()
        showKind()
        Toast.makeText(this, "تنظیمات چاپگر «$name» اعمال شد", Toast.LENGTH_SHORT).show()
    }

    private fun askProfileName() {
        val e = EditText(this)
        e.hint = "نام چاپگر (مثلاً چاپگر خانه، برچسب‌زن)"
        AlertDialog.Builder(this)
            .setTitle("چاپگر جدید")
            .setView(e)
            .setPositiveButton("ذخیره") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) {
                    PrintProfiles.save(this, n, s2d, lbl)
                    PrintProfiles.setActive(this, n)
                    updateProfileLabel()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun manageProfile(names: List<String>) {
        AlertDialog.Builder(this)
            .setTitle("کدام چاپگر؟")
            .setItems(names.toTypedArray()) { _, i ->
                val n = names[i]
                AlertDialog.Builder(this)
                    .setTitle(n)
                    .setItems(arrayOf("تغییر نام", "حذف")) { _, w ->
                        if (w == 1) {
                            PrintProfiles.delete(this, n)
                            updateProfileLabel()
                        } else {
                            val e = EditText(this)
                            e.setText(n)
                            AlertDialog.Builder(this)
                                .setTitle("نام جدید")
                                .setView(e)
                                .setPositiveButton("ذخیره") { _, _ ->
                                    PrintProfiles.rename(this, n, e.text.toString().trim())
                                    updateProfileLabel()
                                }
                                .setNegativeButton("انصراف", null)
                                .show()
                        }
                    }
                    .setNegativeButton("بستن", null)
                    .show()
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun updateTabs() {
        val order = listOf(PrintKind.D1, PrintKind.D2, PrintKind.D3)
        for (i in tabs.indices) {
            val sel = order[i] == kind
            tabs[i].backgroundTintList = ColorStateList.valueOf(if (sel) col(R.attr.appAccent) else col(R.attr.appSurface))
            val tc = if (sel) col(R.attr.appToolbarText) else col(R.attr.appText)
            tabs[i].setTextColor(tc)
            for (d in tabs[i].compoundDrawables) d?.setTint(tc)
        }
    }

    private fun buildBottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(6), dp(10), dp(8))
            setBackgroundColor(col(R.attr.appToolbar))
        }
        btnPrint = accentBtn("چاپ") { doPrint() }
        btnPrint.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_print, 0, 0, 0)
        btnPrint.compoundDrawables[0]?.setTint(col(R.attr.appToolbarText))
        btnSave = accentBtn("ذخیره PDF", col(R.attr.appPrimary)) { doSave() }
        bar.addView(btnPrint, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = dp(6) })
        bar.addView(btnSave, LinearLayout.LayoutParams(0, -2, 1f))
        return bar
    }

    private fun showKind() {
        content.removeAllViews()
        previewImage = null; previewInfo = null; previewInk = null; suggestBox = null; sliceBox = null; meshView = null; estimateText = null; modelInfo = null; srcLabel = null
        updateTabs()
        when (kind) {
            PrintKind.D2 -> { btnSave.text = "ذخیره PDF"; btnSave.visibility = View.VISIBLE; build2D() }
            PrintKind.D1 -> { btnSave.text = "ذخیره PDF"; btnSave.visibility = View.VISIBLE; build1D() }
            PrintKind.D3 -> { btnSave.text = "پروفایل اسلایسر"; btnSave.visibility = View.VISIBLE; build3D() }
        }
        btnPrint.text = if (kind == PrintKind.D3) "ارسال برای چاپ" else "چاپ"
        scheduleRefresh()
    }

    // =============================================================================
    //  ساخت اجزای فرم
    // =============================================================================

    private fun card(title: String, expanded: Boolean, build: (LinearLayout) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(col(R.attr.appSurface), (col(R.attr.appSecondaryText) and 0x00FFFFFF) or 0x44000000)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = TextView(this).apply {
            setTextColor(col(R.attr.appPrimary))
            textSize = 13.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(0, dp(6), 0, dp(6))
        }
        fun setHead() { head.text = (if (body.visibility == View.VISIBLE) "▾  " else "◂  ") + title }
        head.setOnClickListener {
            body.visibility = if (body.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            setHead()
        }
        box.addView(head)
        box.addView(body)
        build(body)
        body.visibility = if (expanded) View.VISIBLE else View.GONE
        setHead()
        content.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return body
    }

    private fun tv(text: String, size: Float = 12f, secondary: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(col(if (secondary) R.attr.appSecondaryText else R.attr.appText))
    }

    private fun helpBadge(label: String): View? {
        val h = PrintHelp.find(label) ?: return null
        return TextView(this).apply {
            text = "؟"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(col(R.attr.appToolbarText))
            background = roundBg(col(R.attr.appPrimary), col(R.attr.appPrimary), 13)
            setOnClickListener {
                AlertDialog.Builder(this@PrintSystemActivity)
                    .setTitle(label.take(70))
                    .setMessage(h)
                    .setPositiveButton("فهمیدم", null)
                    .show()
            }
        }
    }

    private fun labelRow(label: String): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(tv(label), LinearLayout.LayoutParams(0, -2, 1f))
        helpBadge(label)?.let { row.addView(it, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginStart = dp(6) }) }
        return row
    }

    private fun note(p: LinearLayout, text: String) {
        p.addView(tv(text, 11f, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    private fun <T> spin(p: LinearLayout, label: String, values: Array<T>, title: (T) -> String, cur: T, set: (T) -> Unit) {
        p.addView(labelRow(label), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, values.map(title))
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        sp.setSelection(values.indexOf(cur).coerceAtLeast(0))
        var first = true
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                set(values[pos])
                changed()
            }
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        p.addView(sp, LinearLayout.LayoutParams(-1, -2))
    }

    private fun seek(p: LinearLayout, label: String, min: Int, max: Int, value: Int, unit: String, set: (Int) -> Unit) {
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val vt = tv("", 12f, true)
        head.addView(labelRow(label), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(vt)
        p.addView(head, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = (value - min).coerceIn(0, max - min)
        vt.text = "${sb.progress + min} $unit"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                vt.text = "${pr + min} $unit"
                if (fromUser) { set(pr + min); changed() }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        p.addView(sb, LinearLayout.LayoutParams(-1, -2))
    }

    private fun seekF(p: LinearLayout, label: String, min: Float, max: Float, step: Float, value: Float, unit: String, set: (Float) -> Unit) {
        val steps = Math.round((max - min) / step)
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val vt = tv("", 12f, true)
        head.addView(labelRow(label), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(vt)
        p.addView(head, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val sb = SeekBar(this)
        sb.max = steps
        sb.progress = Math.round((value - min) / step).coerceIn(0, steps)
        fun fmt(pr: Int): String = String.format(Locale.US, "%.2f", min + pr * step) + " " + unit
        vt.text = fmt(sb.progress)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) {
                vt.text = fmt(pr)
                if (fromUser) { set(min + pr * step); changed() }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        p.addView(sb, LinearLayout.LayoutParams(-1, -2))
    }

    private fun sw(p: LinearLayout, label: String, checked: Boolean, set: (Boolean) -> Unit) {
        val s = Switch(this)
        s.text = label
        s.setTextColor(col(R.attr.appText))
        s.isChecked = checked
        s.setOnCheckedChangeListener { _, b -> set(b); changed() }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(s, LinearLayout.LayoutParams(0, -2, 1f))
        helpBadge(label)?.let { row.addView(it, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginStart = dp(6) }) }
        p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    private fun edit(p: LinearLayout, label: String, value: String, multi: Boolean, set: (String) -> Unit): EditText {
        p.addView(labelRow(label), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val e = EditText(this)
        e.setText(value)
        e.setTextColor(col(R.attr.appText))
        e.textSize = 13f
        if (multi) {
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            e.minLines = 3
            e.gravity = Gravity.TOP or Gravity.START
        } else {
            e.inputType = InputType.TYPE_CLASS_TEXT
        }
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { set(s?.toString() ?: ""); changed() }
        })
        p.addView(e, LinearLayout.LayoutParams(-1, -2))
        return e
    }

    private fun num(p: LinearLayout, label: String, value: Float, set: (Float) -> Unit) {
        p.addView(labelRow(label), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val e = EditText(this)
        e.setText(if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString())
        e.setTextColor(col(R.attr.appText))
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val v = s?.toString()?.toFloatOrNull()
                if (v != null) { set(v); changed() }
            }
        })
        p.addView(e, LinearLayout.LayoutParams(-1, -2))
    }

    private fun btn(p: LinearLayout, text: String, onClick: () -> Unit) {
        p.addView(accentBtn(text, col(R.attr.appPrimary), onClick), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    private fun changed() {
        when (kind) {
            PrintKind.D2 -> { PrintStore.save2D(this, s2d); PrintProfiles.updateActive(this, s2d, lbl) }
            PrintKind.D1 -> { PrintStore.saveLabel(this, lbl); PrintProfiles.updateActive(this, s2d, lbl) }
            PrintKind.D3 -> { PrintStore.save3D(this, s3d); update3D() }
        }
        scheduleRefresh()
    }

    private fun scheduleRefresh() {
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, 250)
    }

    // =============================================================================
    //  چاپ دوبعدی
    // =============================================================================

    private fun showSuggestion(sug: Suggestion?, key: String) {
        val box = suggestBox ?: return
        box.removeAllViews()
        if (sug == null || key == suggestDismissed) return
        box.background = roundBg(col(R.attr.appSurface), col(R.attr.appAccent))
        box.setPadding(dp(12), dp(8), dp(12), dp(8))
        val t = tv("💡 " + sug.title, 13.5f)
        t.setTypeface(Typeface.DEFAULT_BOLD)
        box.addView(t)
        for (l in sug.lines) box.addView(tv("• $l", 12f, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(accentBtn("اعمال پیشنهاد") {
            sug.apply(s2d)
            changed()
            suggestDismissed = key
            previewKey = ""
            showKind()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row.addView(accentBtn("نادیده بگیر", col(R.attr.appPrimary)) {
            suggestDismissed = key
            box.removeAllViews()
            box.setPadding(0, 0, 0, 0)
            box.background = null
        }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    private fun build2D() {
        val sbox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        suggestBox = sbox
        content.addView(sbox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        card("۱) منبع چاپ", true) { p ->
            spin(p, "چه چیزی چاپ شود؟", Source2D.values(), { it.title }, source2d) {
                source2d = it; previewKey = ""; sheetIndex = 0; showKind()
            }
            srcLabel = tv("", 12f, true)
            when (source2d) {
                Source2D.PDF -> {
                    btn(p, "انتخاب فایل PDF") { pickPdf.launch(arrayOf("application/pdf")) }
                    btn(p, "انتخاب از PDFهای ذخیره‌شده در برنامه") { pickSaved(".pdf") { u -> pdfUri = u; previewKey = ""; srcLabel?.text = "فایل: ${u.lastPathSegment}"; scheduleRefresh() } }
                    srcLabel?.text = pdfUri?.let { "فایل: ${FontManager.queryDisplayName(this, it) ?: it.lastPathSegment}" } ?: "هنوز فایلی انتخاب نشده"
                    p.addView(srcLabel)
                }
                Source2D.IMAGE -> {
                    btn(p, "اسکن سند با دوربین / ویرایش و صاف‌کردن عکس سند") { scanLauncher.launch(Intent(this, ScanEditorActivity::class.java)) }
                    btn(p, "انتخاب عکس‌ها از گالری / فایل‌ها") { pickImages.launch(arrayOf("image/*")) }
                    btn(p, "انتخاب از عکس‌های ذخیره‌شده در برنامه") { pickSaved(".png") { u -> imageUris = listOf(u); previewKey = ""; srcLabel?.text = "۱ عکس انتخاب شد"; scheduleRefresh() } }
                    srcLabel?.text = if (imageUris.isEmpty()) "هنوز عکسی انتخاب نشده" else "${imageUris.size} عکس انتخاب شده"
                    p.addView(srcLabel)
                }
                Source2D.TEXT -> {
                    val te = edit(p, "متن", textValue, true) { textValue = it; previewKey = "" }
                    btn(p, "چسباندن از کلیپ‌بورد") {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
                        if (!t.isNullOrBlank()) te.setText(t) else Toast.makeText(this, "کلیپ‌بورد خالی است", Toast.LENGTH_SHORT).show()
                    }
                    btn(p, "انتخاب فونت متن") {
                        FontManager.showFontPickerDialog(this, false) { name ->
                            textFont = name
                            getSharedPreferences("print_system_prefs", MODE_PRIVATE).edit().putString("text_font", name).apply()
                            previewKey = ""; scheduleRefresh()
                        }
                    }
                }
                Source2D.CODE -> {
                    val kinds = CodeKind.values().filter { it.is2D }.toTypedArray()
                    spin(p, "نوع کد", kinds, { it.title }, CodeDrawer.kindOf(s2d.code2dKind, CodeKind.QR_CODE)) { s2d.code2dKind = it.name; previewKey = "" }
                    edit(p, "متن / نشانی کد", s2d.code2dText, true) { s2d.code2dText = it; previewKey = "" }
                    seek(p, "اندازهٔ کد", 10, 180, s2d.code2dSizeMm.toInt(), "mm") { s2d.code2dSizeMm = it.toFloat(); previewKey = "" }
                }
                Source2D.FORM -> buildFormUi(p)
                Source2D.WEB -> {
                    edit(p, "نشانی صفحه (مثلاً https://example.com)", s2d.webUrl, false) { s2d.webUrl = it }
                    note(p, "صفحهٔ وب با موتور چاپ خود مرورگر چاپ می‌شود تا متن و چیدمان حفظ شود. پیش‌نمایش و ذخیرهٔ PDF برای وب وجود ندارد؛ مستقیم چاپ کنید (در پنجرهٔ چاپ، «ذخیره به‌عنوان PDF» هم هست).")
                }
                Source2D.TEST -> note(p, "یک برگهٔ تست شامل رنگ‌های CMYK/RGB، طیف خاکستری، خطوط ریز، ستارهٔ وضوح و شبکهٔ هم‌ترازی چاپ می‌شود؛ برای بررسی سلامت چاپگر و تنظیمات.")
            }
        }
        previewCard()
        card("۲) کاغذ، جهت و دورو", true) { p ->
            spin(p, "اندازهٔ کاغذ", PaperSize.values(), { it.title }, s2d.paper) { s2d.paper = it; previewKey = "" }
            num(p, "عرض دلخواه (mm) — فقط برای «اندازهٔ دلخواه»", s2d.customWmm) { s2d.customWmm = it; previewKey = "" }
            num(p, "ارتفاع دلخواه (mm)", s2d.customHmm) { s2d.customHmm = it; previewKey = "" }
            spin(p, "جهت کاغذ", OrientationMode.values(), { it.title }, s2d.orientation) { s2d.orientation = it }
            spin(p, "چاپ دورو", DuplexChoice.values(), { it.title }, s2d.duplex) { s2d.duplex = it }
            btn(p, "چاپ دورو دستی (ویزارد دو مرحله‌ای برای چاپگرهای یک‌رو)") { doManualDuplex() }
            sw(p, "چاپ برداری PDF (متن تیز و بدون سقف وضوح)", s2d.vectorPassThrough) { s2d.vectorPassThrough = it }
            note(p, "در حالت برداری، PDF اصلی بدون تبدیل به تصویر فرستاده می‌شود. فقط وقتی فعال می‌شود که اندازهٔ صفحه‌های PDF با کاغذ بخواند و تنظیماتی مثل مقیاس، واترمارک، چند‌صفحه‌ای، محدودهٔ صفحه و اصلاح رنگ خاموش باشد؛ حاشیه و مقیاس سامانه در این حالت اعمال نمی‌شود.")
        }
        card("۳) رنگ و کیفیت", true) { p ->
            spin(p, "حالت رنگ", ColorMode.values(), { it.title }, s2d.colorMode) { s2d.colorMode = it }
            spin(p, "کیفیت (وضوح)", Quality.values(), { it.title }, s2d.quality) { s2d.quality = it }
            seek(p, "آستانهٔ سیاه‌وسفید / Dither", 20, 235, s2d.threshold, "") { s2d.threshold = it }
            seek(p, "شدت کم‌جوهر", 0, 70, s2d.inkSaverPct, "٪") { s2d.inkSaverPct = it }
            note(p, "در سیاه‌وسفید و خاکستری تا ۶۰۰ dpi (روی A4) واقعی است. در رنگی به‌خاطر حافظهٔ گوشی حدود ۴۴۰ dpi؛ برای PDF از «چاپ برداری» استفاده کنید تا محدودیتی نباشد.")
            num(p, "هزینهٔ تقریبی یک برگه با پوشش کامل (برای نمایش برآورد هزینه؛ ۰ = خاموش)", s2d.inkCostFullPage) { s2d.inkCostFullPage = it }
        }
        card("۴) اصلاح تصویر", false) { p ->
            seek(p, "روشنایی", -100, 100, s2d.brightness, "") { s2d.brightness = it }
            seek(p, "کنتراست", -100, 100, s2d.contrast, "") { s2d.contrast = it }
            seek(p, "اشباع رنگ", -100, 100, s2d.saturation, "") { s2d.saturation = it }
            spin(p, "چرخش محتوا", arrayOf(0, 90, 180, 270), { "$it درجه" }, ((s2d.rotateDeg % 360) + 360) % 360) { s2d.rotateDeg = it }
            sw(p, "وارونه (منفی)", s2d.invert) { s2d.invert = it }
            sw(p, "آینه‌ای (برای کاغذ انتقال/اتو)", s2d.mirror) { s2d.mirror = it }
        }
        card("۴ب) تنظیم رنگ چاپگر (کالیبراسیون)", false) { p ->
            note(p, "اگر رنگ خروجی چاپگر با صفحهٔ نمایش فرق دارد، با «صفحهٔ تست چاپگر» مقایسه کنید و اینجا اصلاح کنید.")
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun preset(name: String, r: Int, g: Int, b: Int, gm: Int) {
                row.addView(accentBtn(name, col(R.attr.appPrimary)) {
                    s2d.calR = r; s2d.calG = g; s2d.calB = b; s2d.calGamma = gm
                    changed(); showKind()
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            preset("بدون اصلاح (پیش‌فرض)", 0, 0, 0, 0)
            preset("چاپ زرد می‌زند", 0, 0, 8, 0)
            preset("چاپ سرخ می‌زند", -8, 0, 0, 0)
            preset("چاپ سبز می‌زند", 0, -8, 0, 0)
            preset("چاپ تیره است", 0, 0, 0, 20)
            preset("چاپ کم‌رنگ است", 0, 0, 0, -20)
            p.addView(row)
            seek(p, "قرمز", -30, 30, s2d.calR, "٪") { s2d.calR = it }
            seek(p, "سبز", -30, 30, s2d.calG, "٪") { s2d.calG = it }
            seek(p, "آبی", -30, 30, s2d.calB, "٪") { s2d.calB = it }
            seek(p, "گاما (روشنی نیمه‌تن‌ها)", -50, 50, s2d.calGamma, "") { s2d.calGamma = it }
            if (s2d.curvePts == null || s2d.curvePts.size != 5) s2d.curvePts = intArrayOf(0, 64, 128, 192, 255)
            note(p, "منحنی رنگ: خروجی برای ورودی ۰٪، ۲۵٪، ۵۰٪، ۷۵٪ و ۱۰۰٪. حالت خطی = ۰، ۶۴، ۱۲۸، ۱۹۲، ۲۵۵.")
            val curveNames = listOf("سایه‌ها (ورودی ۰٪)", "ورودی ۲۵٪", "ورودی ۵۰٪", "ورودی ۷۵٪", "هایلایت‌ها (ورودی ۱۰۰٪)")
            for (i in 0 until 5) seek(p, "منحنی — ${curveNames[i]}", 0, 255, s2d.curvePts[i], "") { s2d.curvePts[i] = it }
            val crow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, pts) in listOf("خطی" to intArrayOf(0, 64, 128, 192, 255), "کنتراست S" to intArrayOf(0, 40, 128, 215, 255), "روشن‌کردن سایه‌ها" to intArrayOf(20, 85, 140, 200, 255), "تخت" to intArrayOf(25, 80, 128, 176, 230))) {
                crow.addView(accentBtn(name, col(R.attr.appPrimary)) { s2d.curvePts = pts.copyOf(); changed(); showKind() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
            }
            p.addView(crow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            btn(p, "ذخیرهٔ این تنظیم رنگ به‌عنوان پروفایل رنگ…") { askColorProfile() }
            btn(p, "بارگذاری یا حذف پروفایل رنگ…") { pickColorProfile() }
        }
        card("۵) جانمایی و مقیاس", false) { p ->
            spin(p, "مقیاس", ScaleMode.values(), { it.title }, s2d.scaleMode) { s2d.scaleMode = it }
            seek(p, "درصد دلخواه", 10, 400, s2d.customScalePct, "٪") { s2d.customScalePct = it }
            spin(p, "ترازبندی", AlignMode.values(), { it.title }, s2d.align) { s2d.align = it }
            spin(p, "چند صفحه در یک برگه", SheetLayout.values(), { it.title }, s2d.layout) { s2d.layout = it; sheetIndex = 0 }
            seek(p, "تکرار هر صفحه یا عکس (مثلاً برای عکس پاسپورتی)", 1, 60, s2d.repeatEach, "×") { s2d.repeatEach = it }
            num(p, "عرض خانهٔ ثابت (mm) — برای «چیدمان با اندازهٔ ثابت»", s2d.fixedWmm) { s2d.fixedWmm = it }
            num(p, "ارتفاع خانهٔ ثابت (mm)", s2d.fixedHmm) { s2d.fixedHmm = it }
            val prow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, wh) in listOf("پاسپورتی ۳×۴" to (30f to 40f), "۳٫۵×۴٫۵" to (35f to 45f), "۴×۶" to (40f to 60f), "۲×۳" to (20f to 30f))) {
                prow.addView(accentBtn(name, col(R.attr.appPrimary)) {
                    s2d.layout = SheetLayout.FIXED
                    s2d.fixedWmm = wh.first; s2d.fixedHmm = wh.second
                    s2d.scaleMode = ScaleMode.FILL
                    s2d.cellGapMm = 2f
                    s2d.marginTopMm = 8f; s2d.marginBottomMm = 8f; s2d.marginLeftMm = 8f; s2d.marginRightMm = 8f
                    val cols = Math.floor(((s2d.paperWmm() - 16f + 2f) / (wh.first + 2f)).toDouble()).toInt().coerceAtLeast(1)
                    val rows = Math.floor(((s2d.paperHmm() - 16f + 2f) / (wh.second + 2f)).toDouble()).toInt().coerceAtLeast(1)
                    s2d.repeatEach = (cols * rows).coerceIn(1, 60)
                    s2d.colorMode = ColorMode.COLOR
                    changed(); showKind()
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
            }
            p.addView(prow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            note(p, "دکمه‌های بالا عکس انتخاب‌شده را به تعداد جای موجود روی برگه تکرار می‌کنند (چیدمان ثابت + پر کردن خانه‌ها).")
            seek(p, "فاصلهٔ بین صفحه‌ها", 0, 20, s2d.cellGapMm.toInt(), "mm") { s2d.cellGapMm = it.toFloat() }
            sw(p, "کادر دور هر صفحه", s2d.cellBorder) { s2d.cellBorder = it }
            sw(p, "کتابچهٔ راست‌به‌چپ (فارسی)", s2d.bookletRtl) { s2d.bookletRtl = it }
        }
        card("۶) حاشیه‌ها و صحافی", false) { p ->
            seek(p, "حاشیهٔ بالا", 0, 50, s2d.marginTopMm.toInt(), "mm") { s2d.marginTopMm = it.toFloat() }
            seek(p, "حاشیهٔ پایین", 0, 50, s2d.marginBottomMm.toInt(), "mm") { s2d.marginBottomMm = it.toFloat() }
            seek(p, "حاشیهٔ چپ", 0, 50, s2d.marginLeftMm.toInt(), "mm") { s2d.marginLeftMm = it.toFloat() }
            seek(p, "حاشیهٔ راست", 0, 50, s2d.marginRightMm.toInt(), "mm") { s2d.marginRightMm = it.toFloat() }
            seek(p, "فضای صحافی", 0, 30, s2d.gutterMm.toInt(), "mm") { s2d.gutterMm = it.toFloat() }
            sw(p, "آینه‌کردن فضای صحافی در چاپ دورو", s2d.mirrorGutter) { s2d.mirrorGutter = it }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, v) in listOf("بدون" to 0f, "باریک" to 5f, "معمولی" to 10f, "پهن" to 20f)) {
                row.addView(accentBtn(name, col(R.attr.appPrimary)) {
                    s2d.marginTopMm = v; s2d.marginBottomMm = v; s2d.marginLeftMm = v; s2d.marginRightMm = v
                    changed(); showKind()
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
            }
            p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        card("۷) انتخاب صفحه‌ها", false) { p ->
            edit(p, "محدودهٔ صفحه‌ها (مثلاً ۱-۳، ۵، ۷-۹؛ خالی = همه)", s2d.rangeText, false) { s2d.rangeText = it; sheetIndex = 0 }
            spin(p, "فرد / زوج (چاپ دورو دستی)", PageSel.values(), { it.title }, s2d.pageSel) { s2d.pageSel = it }
            sw(p, "معکوس (از آخر به اول)", s2d.reverse) { s2d.reverse = it }
        }
        card("۸) پوستر (تصویر بزرگ روی چند برگه)", false) { p ->
            seek(p, "تعداد ستون", 1, 6, s2d.posterCols, "") { s2d.posterCols = it; sheetIndex = 0 }
            seek(p, "تعداد ردیف", 1, 6, s2d.posterRows, "") { s2d.posterRows = it; sheetIndex = 0 }
            seek(p, "هم‌پوشانی برای چسباندن", 0, 30, s2d.posterOverlapMm.toInt(), "mm") { s2d.posterOverlapMm = it.toFloat() }
            sw(p, "خط راهنمای چسباندن و شمارهٔ تکه", s2d.posterGuides) { s2d.posterGuides = it }
            note(p, "برای فعال‌شدن، ستون یا ردیف را بیشتر از ۱ بگذارید و «چند صفحه در برگه» را روی ۱ نگه دارید.")
        }
        card("۹) سرصفحه، پاصفحه و واترمارک", false) { p ->
            note(p, "نشانه‌های قابل استفاده: {page} شمارهٔ برگه · {pages} تعداد برگه · {shamsi} تاریخ شمسی · {shamsi_long} تاریخ کامل شمسی · {time} ساعت (وقت تهران) · {date} تاریخ میلادی · {title} عنوان")
            edit(p, "سرصفحه", s2d.headerText, false) { s2d.headerText = it }
            sw(p, "تبدیل همهٔ ارقام به فارسی", s2d.persianDigits) { s2d.persianDigits = it }
            edit(p, "پاصفحه", s2d.footerText, false) { s2d.footerText = it }
            sw(p, "شمارهٔ صفحه", s2d.pageNumbers) { s2d.pageNumbers = it }
            edit(p, "متن واترمارک", s2d.watermarkText, false) { s2d.watermarkText = it }
            seek(p, "شفافیت واترمارک", 3, 60, s2d.watermarkOpacity, "٪") { s2d.watermarkOpacity = it }
            seek(p, "زاویهٔ واترمارک", 0, 90, s2d.watermarkAngle, "°") { s2d.watermarkAngle = it }
            seek(p, "اندازهٔ واترمارک", 20, 160, s2d.watermarkSizePt, "pt") { s2d.watermarkSizePt = it }
            sw(p, "علامت برش گوشه‌ها", s2d.cropMarks) { s2d.cropMarks = it }
            sw(p, "کادر دور صفحه", s2d.pageBorder) { s2d.pageBorder = it }
        }
        card("۱۰) چاپ دسته‌ای و زمان‌بندی", false) { p ->
            note(p, "چند فایل (PDF و عکس) را در یک فهرست بگذارید و همه را با تنظیمات فعلی پشت‌سرهم چاپ کنید. بعد از هر فایل، پرسیده می‌شود ادامه بدهد یا نه.")
            btn(p, "افزودن فایل‌ها به فهرست دسته‌ای") { pickBatch.launch(arrayOf("application/pdf", "image/*")) }
            val bl = tv(if (batchUris.isEmpty()) "فهرست خالی است" else "${batchUris.size} فایل در فهرست دسته‌ای", 12f, true)
            batchLabel = bl
            p.addView(bl)
            btn(p, "چاپ همهٔ فهرست (پشت‌سرهم)") { runBatch(0) }
            btn(p, "پاک‌کردن فهرست") { batchUris.clear(); batchLabel?.text = "فهرست خالی است" }
            note(p, "چاپ زمان‌بندی‌شده: اندروید اجازهٔ چاپ بی‌صدا نمی‌دهد؛ در ساعت دلخواه اعلانی می‌آید و با لمس آن، فایل فعلی (PDF یا عکس) آمادهٔ چاپ باز می‌شود.")
            btn(p, "تنظیم یادآور چاپ برای فایل فعلی…") { askReminder() }
            btn(p, "لغو همهٔ یادآورهای چاپ") { PrintReminder.cancelAll(this); Toast.makeText(this, "یادآورها لغو شد", Toast.LENGTH_SHORT).show() }
        }
        if (source2d == Source2D.TEXT) {
            card("۱۱) تنظیمات متن", true) { p ->
                seek(p, "اندازهٔ متن", 6, 40, s2d.textSizePt.toInt(), "pt") { s2d.textSizePt = it.toFloat(); previewKey = "" }
                seekF(p, "فاصلهٔ خطوط", 0.9f, 2.5f, 0.05f, s2d.textLineSpacing, "×") { s2d.textLineSpacing = it }
                spin(p, "جهت متن", TextDir.values(), { it.title }, s2d.textDir) { s2d.textDir = it }
                spin(p, "تراز متن", TextAlignMode.values(), { it.title }, s2d.textAlign) { s2d.textAlign = it }
            }
        }
    }

    private fun previewCard() {
        card("پیش‌نمایش", true) { p ->
            val img = ZoomImageView(this)
            previewImage = img
            p.addView(img, LinearLayout.LayoutParams(-1, dp(340)).apply { topMargin = dp(6) })
            val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            nav.addView(accentBtn("◂ قبلی", col(R.attr.appPrimary)) {
                if (sheetIndex > 0) { sheetIndex--; refreshPreview() }
            })
            val info = tv("", 12f)
            info.gravity = Gravity.CENTER
            previewInfo = info
            nav.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            nav.addView(accentBtn("بعدی ▸", col(R.attr.appPrimary)) {
                if (sheetIndex < sheetTotal - 1) { sheetIndex++; refreshPreview() }
            })
            p.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            p.addView(tv("با دو انگشت زوم کنید، با یک انگشت جابه‌جا کنید، دو بار لمس = اندازهٔ اولیه", 10.5f, true))
            val ink = tv("", 11.5f, true)
            previewInk = ink
            p.addView(ink, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
    }

    private fun buildFormUi(p: LinearLayout) {
        val tpl = FormTemplates.byId(s2d.formTemplate)
        spin(p, "قالب آماده", FormTemplates.all.toTypedArray(), { it.title }, tpl) { s2d.formTemplate = it.id; previewKey = ""; showKind() }
        for (f in tpl.fields) {
            edit(p, f.label, s2d.formValues[f.key] ?: f.def, f.multiline) { s2d.formValues[f.key] = it; previewKey = "" }
        }
        seek(p, "تعداد برگه با شماره‌گذاری خودکار", 1, 200, s2d.formCopies, "") { s2d.formCopies = it; previewKey = "" }
        num(p, "شمارهٔ شروع", s2d.formStart.toFloat()) { s2d.formStart = it.toLong(); previewKey = "" }
        seek(p, "گام افزایش شماره", 1, 20, s2d.formStep, "") { s2d.formStep = it; previewKey = "" }
        seek(p, "تعداد ارقام شماره (با صفر پر می‌شود؛ ۰ = بدون)", 0, 8, s2d.formDigits, "") { s2d.formDigits = it; previewKey = "" }
        note(p, "در متن‌ها می‌توانید {n} (شمارهٔ سریال) و {shamsi} (تاریخ امروز) بنویسید. بلیط، کارت و برچسب روی هر برگه چند عدد دارند و شماره‌ها در همهٔ خانه‌ها و برگه‌ها پشت‌سرهم ادامه پیدا می‌کنند.")
    }

    private fun pageWh(s: PrintSettings): FloatArray = floatArrayOf(s.paperWmm() * 72f / 25.4f, s.paperHmm() * 72f / 25.4f)

    private fun makeSource(s: PrintSettings): PageSource = when (source2d) {
        Source2D.PDF -> PdfSource(this, pdfUri ?: throw IllegalStateException("ابتدا یک فایل PDF انتخاب کنید"))
        Source2D.IMAGE -> {
            if (imageUris.isEmpty()) throw IllegalStateException("ابتدا عکس انتخاب کنید")
            ImageSource(this, imageUris)
        }
        Source2D.TEXT -> {
            if (textValue.isBlank()) throw IllegalStateException("متنی برای چاپ وارد نشده است")
            TextSource(textValue, PrintHelper.fontTypeface(this, textFont), s)
        }
        Source2D.CODE -> {
            val wh = pageWh(s)
            CodePageSource(s.code2dText, CodeDrawer.kindOf(s.code2dKind, CodeKind.QR_CODE), "M", s.code2dSizeMm, wh[0], wh[1])
        }
        Source2D.TEST -> TestPageSource()
        Source2D.FORM -> {
            val tpl = FormTemplates.byId(s.formTemplate)
            val vals = tpl.fields.associate { it.key to (s.formValues[it.key] ?: it.def) }
            FormSource(tpl, vals, s.formCopies, s.formStart, s.formStep, s.formDigits)
        }
        Source2D.WEB -> throw IllegalStateException("برای صفحهٔ وب پیش‌نمایش و ذخیرهٔ PDF وجود ندارد؛ با دکمهٔ «چاپ» مستقیم چاپ کنید.")
    }

    private fun jobTitle(): String = when (kind) {
        PrintKind.D1 -> "برچسب‌های ${lbl.kind.title}"
        PrintKind.D3 -> mesh?.name ?: "مدل سه‌بعدی"
        PrintKind.D2 -> when (source2d) {
            Source2D.PDF -> pdfUri?.let { FontManager.queryDisplayName(this, it) } ?: "PDF"
            Source2D.IMAGE -> if (imageUris.size == 1) "عکس" else "${imageUris.size} عکس"
            Source2D.TEXT -> "متن"
            Source2D.CODE -> "کد ${s2d.code2dKind}"
            Source2D.TEST -> "صفحهٔ تست چاپگر"
            Source2D.FORM -> FormTemplates.byId(s2d.formTemplate).title
            Source2D.WEB -> "صفحهٔ وب"
        }
    }

    // =============================================================================
    //  پیش‌نمایش
    // =============================================================================

    private fun refreshPreview() {
        when (kind) {
            PrintKind.D2 -> preview2D()
            PrintKind.D1 -> previewLabels()
            PrintKind.D3 -> update3D()
        }
    }

    private fun preview2D() {
        if (previewImage == null) return
        val s = s2d.copy()
        val my = ++gen
        val idx = sheetIndex
        val key = "$source2d|$pdfUri|${imageUris.joinToString()}|${textValue.hashCode()}|$textFont|${s.code2dText}|${s.code2dKind}|${s.code2dSizeMm}|${s.paper}|${s.customWmm}|${s.customHmm}|${s.formTemplate}|${s.formValues}|${s.formCopies}|${s.formStart}|${s.formStep}|${s.formDigits}|${s.webUrl}"
        val title = jobTitle()
        executor.execute {
            var bmp: Bitmap? = null
            var count = 0
            var err: String? = null
            var inkText = ""
            try {
                if (key != previewKey || previewSrc == null) {
                    try { previewSrc?.close() } catch (_: Exception) {}
                    previewSrc = null
                    previewSrc = makeSource(s)
                    previewKey = key
                }
                val src = previewSrc!!
                if (key != suggestKey) {
                    suggestKey = key
                    val sug = try { AutoSuggest.forSource(src, source2d, s, textValue) } catch (_: Throwable) { null }
                    handler.post { showSuggestion(sug, key) }
                }
                var aspect = PrintHelper.firstAspect(src)
                val rot = ((s.rotateDeg % 360) + 360) % 360
                if (rot == 90 || rot == 270) aspect = 1f / aspect
                val ms = PrintHelper.attributes2D(s, aspect).mediaSize!!
                val pw = ms.widthMils * 72f / 1000f
                val ph = ms.heightMils * 72f / 1000f
                val r = RasterSheetRenderer(src, s, title)
                bmp = PreviewRenderer.render(r, pw, ph, idx, 1500)
                count = r.sheetCount
                r.releaseBitmaps()
                if (bmp != null) {
                    val ink = InkEstimator.estimate(bmp)
                    fun pc(v: Float): String = String.format(Locale.US, "%.1f", v * 100f)
                    inkText = "پوشش تقریبی جوهر این برگه — C ${pc(ink[0])}٪ · M ${pc(ink[1])}٪ · Y ${pc(ink[2])}٪ · K ${pc(ink[3])}٪"
                    if (s.inkCostFullPage > 0f) {
                        val avg = (ink[0] + ink[1] + ink[2] + ink[3]) / 4f
                        inkText += "\nهزینهٔ تخمینی همین برگه: ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage)} · کل ($count برگه، با فرض مشابه): ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage * count)}"
                    }
                    inkText += "\n" + (if (s.passThroughEligible() && source2d == Source2D.PDF) "حالت چاپ: PDF برداری (در صورت هم‌اندازه بودن صفحه‌ها با کاغذ)" else "حالت چاپ: تصویری (${s.quality.dpi} dpi)")
                }
            } catch (e: Throwable) {
                err = e.message ?: "پیش‌نمایش ساخته نشد"
            }
            val b = bmp
            val c = count
            val e = err
            val inkMsg = inkText
            handler.post {
                if (my != gen) return@post
                sheetTotal = c
                if (sheetIndex >= c && c > 0) sheetIndex = c - 1
                previewImage?.setImageBitmap(b)
                previewInfo?.text = if (e != null) e else "برگهٔ ${sheetIndex + 1} از $c"
                previewInk?.text = inkMsg
            }
        }
    }

    private fun previewLabels() {
        if (previewImage == null) return
        val l = lbl.copy()
        val my = ++gen
        val idx = sheetIndex
        executor.execute {
            var bmp: Bitmap? = null
            var count = 0
            var err: String? = null
            try {
                val r = LabelSheetRenderer(l)
                err = r.firstError()
                val ms = PrintHelper.attributesLabel(l).mediaSize!!
                bmp = PreviewRenderer.render(r, ms.widthMils * 72f / 1000f, ms.heightMils * 72f / 1000f, idx, 900)
                count = r.sheetCount
            } catch (e: Throwable) {
                err = e.message
            }
            val b = bmp
            val c = count
            val e = err
            handler.post {
                if (my != gen) return@post
                sheetTotal = c
                if (sheetIndex >= c && c > 0) sheetIndex = c - 1
                previewImage?.setImageBitmap(b)
                previewInfo?.text = if (e != null) "⚠ $e" else "برگهٔ ${sheetIndex + 1} از $c"
            }
        }
    }

    // =============================================================================
    //  چاپ تک‌بعدی (بارکد و برچسب)
    // =============================================================================

    private fun build1D() {
        card("۱) داده و نوع بارکد", true) { p ->
            val kinds = CodeKind.values().filter { !it.is2D }.toTypedArray()
            spin(p, "نوع بارکد", kinds, { it.title }, if (lbl.kind.is2D) CodeKind.CODE_128 else lbl.kind) { lbl.kind = it }
            note(p, "الگوی داده: ${lbl.kind.hint}")
            sw(p, "تولید ردیفی (سریال)", lbl.serial) { lbl.serial = it }
            edit(p, "متن برچسب‌ها (هر خط یک برچسب) — وقتی سریال خاموش است", lbl.data, true) { lbl.data = it }
            edit(p, "پیشوند سریال", lbl.prefix, false) { lbl.prefix = it }
            edit(p, "پسوند سریال", lbl.suffix, false) { lbl.suffix = it }
            num(p, "شمارهٔ شروع", lbl.serialStart.toFloat()) { lbl.serialStart = it.toLong() }
            seek(p, "تعداد برچسب سریال", 1, 500, lbl.serialCount, "") { lbl.serialCount = it }
            seek(p, "گام افزایش", 1, 100, lbl.serialStep, "") { lbl.serialStep = it }
            seek(p, "تعداد ارقام (با صفر پر می‌شود؛ ۰ = بدون)", 0, 16, lbl.serialDigits, "") { lbl.serialDigits = it }
            seek(p, "تعداد نسخه از هر برچسب", 1, 50, lbl.copies, "") { lbl.copies = it }
            edit(p, "عنوان بالای برچسب (اختیاری، مثلاً نام کالا)", lbl.caption, false) { lbl.caption = it }
        }
        previewCard()
        card("۲) اندازه و چیدمان برچسب", true) { p ->
            btn(p, "قالب: برچسب ۶۲×۲۹ (رول)") { lbl.mode = LabelMode.PER_PAGE; lbl.labelWmm = 62f; lbl.labelHmm = 29f; changed(); showKind() }
            btn(p, "قالب: برچسب ارسال ۱۰۰×۱۵۰") { lbl.mode = LabelMode.PER_PAGE; lbl.labelWmm = 100f; lbl.labelHmm = 150f; changed(); showKind() }
            btn(p, "قالب: A4 برچسبی ۳×۸ (۶۴×۳۳)") {
                lbl.mode = LabelMode.SHEET; lbl.paper = PaperSize.A4; lbl.cols = 3; lbl.rows = 8
                lbl.labelWmm = 64f; lbl.labelHmm = 33f; lbl.gapXmm = 2.5f; lbl.gapYmm = 0f
                lbl.sheetMarginLeftMm = 8f; lbl.sheetMarginTopMm = 15f; changed(); showKind()
            }
            spin(p, "نحوهٔ چاپ", LabelMode.values(), { it.title }, lbl.mode) { lbl.mode = it; sheetIndex = 0 }
            num(p, "عرض برچسب (mm)", lbl.labelWmm) { lbl.labelWmm = it }
            num(p, "ارتفاع برچسب (mm)", lbl.labelHmm) { lbl.labelHmm = it }
            spin(p, "کاغذ (حالت برگه‌ای)", PaperSize.values().filter { it != PaperSize.CUSTOM }.toTypedArray(), { it.title }, lbl.paper) { lbl.paper = it }
            seek(p, "تعداد ستون (برگه‌ای)", 1, 12, lbl.cols, "") { lbl.cols = it }
            seek(p, "تعداد ردیف (برگه‌ای)", 1, 30, lbl.rows, "") { lbl.rows = it }
            seekF(p, "فاصلهٔ افقی", 0f, 20f, 0.5f, lbl.gapXmm, "mm") { lbl.gapXmm = it }
            seekF(p, "فاصلهٔ عمودی", 0f, 20f, 0.5f, lbl.gapYmm, "mm") { lbl.gapYmm = it }
            seek(p, "حاشیهٔ بالای برگه", 0, 40, lbl.sheetMarginTopMm.toInt(), "mm") { lbl.sheetMarginTopMm = it.toFloat() }
            seek(p, "حاشیهٔ چپ برگه", 0, 40, lbl.sheetMarginLeftMm.toInt(), "mm") { lbl.sheetMarginLeftMm = it.toFloat() }
        }
        card("۳) ظاهر بارکد", false) { p ->
            sw(p, "نمایش متن زیر بارکد", lbl.showText) { lbl.showText = it }
            seek(p, "اندازهٔ متن", 5, 24, lbl.textSizePt.toInt(), "pt") { lbl.textSizePt = it.toFloat() }
            seek(p, "ارتفاع میله‌ها", 20, 100, lbl.barHeightPct, "٪") { lbl.barHeightPct = it }
            seek(p, "حاشیهٔ خالی دو طرف (ماژول)", 0, 12, lbl.quietModules, "") { lbl.quietModules = it }
            sw(p, "کادر دور برچسب", lbl.border) { lbl.border = it }
            sw(p, "چرخش ۹۰ درجه", lbl.rotate90) { lbl.rotate90 = it }
            spin(p, "حالت رنگ چاپگر", arrayOf(ColorMode.BW, ColorMode.COLOR), { it.title }, lbl.colorMode) { lbl.colorMode = it }
        }
    }

    // =============================================================================
    //  چاپ سه‌بعدی
    // =============================================================================

    private fun build3D() {
        card("۱) مدل سه‌بعدی", true) { p ->
            btn(p, "انتخاب فایل مدل (STL / OBJ)") { pickModel.launch(arrayOf("*/*")) }
            modelInfo = tv("", 12f, true)
            p.addView(modelInfo)
            val mv = MeshView(this)
            meshView = mv
            p.addView(mv, LinearLayout.LayoutParams(-1, dp(300)).apply { topMargin = dp(8) })
            seek(p, "مقیاس", 5, 400, s3d.scalePct, "٪") { s3d.scalePct = it }
            spin(p, "چرخش حول محور Z", arrayOf(0, 90, 180, 270), { "$it درجه" }, ((s3d.rotateZ % 360) + 360) % 360) { s3d.rotateZ = it }
            note(p, "مدل باید روی صفحه قرار بگیرد؛ اسلایسر لایه‌بندی نهایی را انجام می‌دهد. این بخش پروفایل، تخمین و ارسال را فراهم می‌کند.")
        }
        card("۲) تخمین زمان، مصرف و هزینه", true) { p ->
            estimateText = tv("", 12.5f)
            p.addView(estimateText)
        }
        card("۳) کیفیت و ماده", true) { p ->
            spin(p, "پریست کیفیت", Quality3D.values(), { it.title }, Quality3D.STANDARD) { s3d.applyQuality(it); changed(); showKind() }
            spin(p, "جنس فیلامنت (دما و فن را خودکار تنظیم می‌کند)", Material3D.values(), { it.title }, s3d.material) { s3d.material = it; s3d.applyMaterialDefaults(); changed(); showKind() }
            seekF(p, "ارتفاع لایه", 0.04f, 0.6f, 0.02f, s3d.layerHeight, "mm") { s3d.layerHeight = it }
            seekF(p, "ارتفاع لایهٔ اول", 0.1f, 0.5f, 0.02f, s3d.firstLayerHeight, "mm") { s3d.firstLayerHeight = it }
            seekF(p, "قطر نازل", 0.2f, 1.2f, 0.1f, s3d.nozzle, "mm") { s3d.nozzle = it }
        }
        card("۴) دیواره و پرکننده", false) { p ->
            seek(p, "تعداد دیواره", 1, 10, s3d.walls, "") { s3d.walls = it }
            seek(p, "لایه‌های بالا", 0, 15, s3d.topLayers, "") { s3d.topLayers = it }
            seek(p, "لایه‌های پایین", 0, 15, s3d.bottomLayers, "") { s3d.bottomLayers = it }
            seek(p, "درصد پرکننده", 0, 100, s3d.infillPct, "٪") { s3d.infillPct = it }
            spin(p, "الگوی پرکننده", InfillPattern.values(), { it.title }, s3d.infillPattern) { s3d.infillPattern = it }
        }
        card("۵) سرعت و دما", false) { p ->
            seek(p, "سرعت چاپ", 10, 300, s3d.printSpeed, "mm/s") { s3d.printSpeed = it }
            seek(p, "سرعت لایهٔ اول", 5, 100, s3d.firstLayerSpeed, "mm/s") { s3d.firstLayerSpeed = it }
            seek(p, "سرعت حرکت بدون چاپ", 50, 400, s3d.travelSpeed, "mm/s") { s3d.travelSpeed = it }
            seek(p, "دمای نازل", 160, 320, s3d.nozzleTemp, "°C") { s3d.nozzleTemp = it }
            seek(p, "دمای صفحه", 0, 120, s3d.bedTemp, "°C") { s3d.bedTemp = it }
            seek(p, "سرعت فن", 0, 100, s3d.fanPct, "٪") { s3d.fanPct = it }
        }
        card("۶) پس‌کشی و پیشرفته", false) { p ->
            seekF(p, "فاصلهٔ پس‌کشی", 0f, 8f, 0.2f, s3d.retractionMm, "mm") { s3d.retractionMm = it }
            seek(p, "سرعت پس‌کشی", 10, 100, s3d.retractionSpeed, "mm/s") { s3d.retractionSpeed = it }
            sw(p, "بالا بردن نازل هنگام حرکت (Z-hop)", s3d.zHop) { s3d.zHop = it }
            sw(p, "اتوکشی سطح بالا (Ironing)", s3d.ironing) { s3d.ironing = it }
        }
        card("۷) ساپورت و چسبندگی", false) { p ->
            spin(p, "ساپورت", SupportMode.values(), { it.title }, s3d.support) { s3d.support = it }
            seek(p, "زاویهٔ ساپورت", 20, 80, s3d.supportAngle, "°") { s3d.supportAngle = it }
            spin(p, "چسبندگی به صفحه", AdhesionMode.values(), { it.title }, s3d.adhesion) { s3d.adhesion = it }
            seekF(p, "عرض لبه (Brim)", 1f, 15f, 0.5f, s3d.brimMm, "mm") { s3d.brimMm = it }
        }
        card("۸) چاپگر و فیلامنت", false) { p ->
            edit(p, "نام چاپگر", s3d.printerName, false) { s3d.printerName = it }
            seek(p, "صفحهٔ چاپ X", 50, 600, s3d.bedX, "mm") { s3d.bedX = it }
            seek(p, "صفحهٔ چاپ Y", 50, 600, s3d.bedY, "mm") { s3d.bedY = it }
            seek(p, "ارتفاع چاپ Z", 50, 700, s3d.bedZ, "mm") { s3d.bedZ = it }
            spin(p, "قطر فیلامنت", arrayOf(1.75f, 2.85f), { "$it mm" }, s3d.filamentDiameter) { s3d.filamentDiameter = it }
            num(p, "قیمت هر کیلو فیلامنت", s3d.pricePerKg) { s3d.pricePerKg = it }
        }
        card("۹) ارسال مستقیم به OctoPrint (اختیاری)", false) { p ->
            edit(p, "نشانی (مثلاً http://192.168.1.50)", s3d.octoUrl, false) { s3d.octoUrl = it }
            edit(p, "کلید API", s3d.octoKey, false) { s3d.octoKey = it }
            sw(p, "بعد از ارسال، چاپ را شروع کن", s3d.octoStartPrint) { s3d.octoStartPrint = it }
            btn(p, "نمایش وضعیت و کنترل چاپ (پیشرفت، دما، توقف، لغو)") { OctoMonitor.show(this, s3d.octoUrl, s3d.octoKey, sliceResult) }
        }
        card("۱۰) تعمیر مش و اسلایسر داخلی (ساخت G-code)", true) { p ->
            note(p, "اسلایسر داخلی: دیواره، پرکننده، سقف و کف جامد، دورخط/لبه، ساپورت ساده، پس‌کشی و Z-hop را می‌سازد و پیش‌نمایش لایه‌به‌لایه می‌دهد. اگر مدل سوراخ دارد اول «تعمیر مش» را بزنید. برای استفاده از ساپورت، در بخش ۷ آن را روشن کنید.")
            btn(p, "بررسی سلامت مش") { analyzeMesh() }
            btn(p, "تعمیر خودکار مش (سوراخ، جهت وجه‌ها، مثلث خراب)") { repairMesh() }
            btn(p, "چرخاندن خودکار مدل برای کمترین ساپورت") { autoOrientMesh() }
            seek(p, "جریان فیلامنت (Flow)", 80, 120, s3d.flowPct, "٪") { s3d.flowPct = it }
            edit(p, "G-code شروع (متغیرها: {bed} {nozzle} {nozzle_first} {bedX} {bedY})", s3d.startGcode, true) { s3d.startGcode = it }
            edit(p, "G-code پایان", s3d.endGcode, true) { s3d.endGcode = it }
            btn(p, "برش و ساخت G-code") { startSlice() }
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            sliceBox = box
            p.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            sliceResult?.let { renderSliceResult(it) }
        }
        mesh?.let { applyMeshToUi() }
    }

    private fun autoOrientMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "در حال ارزیابی جهت‌ها…", Toast.LENGTH_SHORT).show()
        val angle = s3d.supportAngle
        executor.execute {
            try {
                val r = AutoOrient.best(m, angle)
                val st = MeshIO.stats(r.mesh)
                handler.post {
                    mesh = r.mesh
                    stats = st
                    sliceResult = null
                    renderSliceResult(null)
                    applyMeshToUi()
                    AlertDialog.Builder(this).setTitle("جهت‌یابی خودکار").setMessage(r.text).setPositiveButton("باشه", null).show()
                }
            } catch (e: Throwable) {
                PrintLog.e(this, "autoOrient", e)
                handler.post { Toast.makeText(this, e.message ?: "جهت‌یابی ناموفق بود", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun analyzeMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "در حال بررسی مش…", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val r = MeshRepair.analyze(m)
                handler.post {
                    val b = AlertDialog.Builder(this).setTitle("سلامت مش").setMessage(r.describe()).setNegativeButton("بستن", null)
                    if (!r.watertight) b.setPositiveButton("تعمیر خودکار") { _, _ -> repairMesh() }
                    b.show()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: "بررسی ناموفق بود", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun repairMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "در حال تعمیر مش…", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val res = MeshRepair.repair(m, true)
                val st = MeshIO.stats(res.mesh)
                handler.post {
                    mesh = res.mesh
                    stats = st
                    sliceResult = null
                    renderSliceResult(null)
                    applyMeshToUi()
                    AlertDialog.Builder(this)
                        .setTitle("نتیجهٔ تعمیر")
                        .setMessage(res.log.joinToString("\n") { "• $it" } + "\n\n" + res.after.describe())
                        .setPositiveButton("باشه", null)
                        .show()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: "تعمیر ناموفق بود", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun startSlice() {
        val m = mesh
        if (m == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        val st = s3d.copy()
        sliceCancel = false
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        val msg = tv("آماده‌سازی…", 13f)
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            addView(msg)
            addView(bar)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("برش مدل")
            .setView(holder)
            .setCancelable(false)
            .setNegativeButton("لغو") { _, _ -> sliceCancel = true }
            .show()
        val dir = getExternalFilesDir(null) ?: filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = m.name.substringBeforeLast('.').ifBlank { "model" }
        val file = File(dir, "${base}_$stamp.gcode")
        executor.execute {
            try {
                val r = Slicer3D.slice(m, st, file, { k, n, label ->
                    if (k % 3 == 0 || k == n - 1) handler.post {
                        msg.text = "$label: ${k + 1} از $n"
                        bar.max = n
                        bar.progress = k
                    }
                }, { sliceCancel })
                handler.post {
                    dlg.dismiss()
                    sliceResult = r
                    renderSliceResult(r)
                    PrintStore.addHistory(this, jobTitle(), PrintKind.D3, "G-code · ${r.layers} لایه")
                }
            } catch (c: SliceCancelled) {
                try { file.delete() } catch (_: Exception) {}
                handler.post { dlg.dismiss(); Toast.makeText(this, "برش لغو شد", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                PrintLog.e(this, "slice", e)
                handler.post {
                    dlg.dismiss()
                    Toast.makeText(this, "برش ناموفق بود: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun renderSliceResult(r: SliceResult?) {
        val box = sliceBox ?: return
        box.removeAllViews()
        if (r == null) return
        val sb = StringBuilder()
        sb.append("✔ ${r.layers} لایه · زمان تقریبی ${Estimator3D.formatDuration(r.seconds)}\n")
        sb.append("فیلامنت: ${String.format(Locale.US, "%.2f", r.filamentMm / 1000.0)} متر ≈ ${fmt(r.grams)} گرم\n")
        sb.append("فایل: ${r.file.absolutePath}")
        for (w in r.warnings) sb.append("\n⚠ ").append(w)
        box.addView(tv(sb.toString(), 12f))
        val view = GcodePreviewView(this)
        view.setData(r.preview, r.bedX, r.bedY)
        box.addView(view, LinearLayout.LayoutParams(-1, dp(320)).apply { topMargin = dp(8) })
        val zt = tv("", 11.5f, true)
        val seek = SeekBar(this)
        seek.max = Math.max(0, view.layerCount() - 1)
        seek.progress = seek.max
        fun label(i: Int) { zt.text = "ارتفاع ${String.format(Locale.US, "%.2f", view.layerZ(i))} mm — لایهٔ نمایشی ${i + 1} از ${view.layerCount()}" }
        label(seek.progress)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) { view.setLayer(pr); label(pr) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(zt)
        box.addView(seek)
        box.addView(tv("رنگ‌ها: نارنجی دیوارهٔ بیرونی · زرد دیوارهٔ داخلی · آبی پرکنندهٔ جامد (سقف/کف) · سبز پرکنندهٔ کم‌تراکم · بنفش دورخط/لبه · خاکستری ساپورت", 10.5f, true))
        box.addView(tv("نمودار مصرف تجمعی فیلامنت بر حسب زمان چاپ", 11.5f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val chart = MiniChartView(this)
        chart.setData(r.layerSeconds, r.layerFilamentMm)
        box.addView(chart, LinearLayout.LayoutParams(-1, dp(150)))
        btn(box, "اشتراک فایل G-code") { shareFile(r.file, "text/plain") }
        btn(box, "ارسال G-code به OctoPrint") {
            executor.execute {
                val err = OctoPrintClient.upload(s3d.octoUrl, s3d.octoKey, r.file, s3d.octoStartPrint)
                handler.post { Toast.makeText(this, err ?: "✔ G-code به OctoPrint ارسال شد", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun loadModel(u: Uri) {
        modelInfo?.text = "در حال خواندن مدل…"
        executor.execute {
            try {
                val m = MeshIO.load(this, u)
                val st = MeshIO.stats(m)
                handler.post {
                    mesh = m
                    stats = st
                    applyMeshToUi()
                }
            } catch (e: Throwable) {
                handler.post { modelInfo?.text = "⚠ ${e.message}" }
            }
        }
    }

    private fun applyMeshToUi() {
        val m = mesh ?: return
        val st = stats ?: return
        meshView?.setMesh(m)
        modelInfo?.text = "${m.name}\n${st.triangles} مثلث · ابعاد ${fmt(st.sizeX)}×${fmt(st.sizeY)}×${fmt(st.sizeZ)} mm · حجم ${fmt(st.volumeMm3 / 1000.0)} cm³"
        update3D()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun update3D() {
        meshView?.setBed(s3d.bedX, s3d.bedY)
        meshView?.setTransform(s3d.scalePct, s3d.rotateZ)
        val et = estimateText ?: return
        val st = stats
        if (st == null) {
            et.text = "ابتدا یک مدل انتخاب کنید."
            return
        }
        val e = Estimator3D.estimate(st, s3d)
        val sb = StringBuilder()
        sb.append("ابعاد نهایی: ${fmt(e.sizeX)}×${fmt(e.sizeY)}×${fmt(e.sizeZ)} mm  ${if (e.fitsBed) "✔ جا می‌شود" else "✘ جا نمی‌شود"}\n")
        sb.append("تعداد لایه: ${e.layers}\n")
        sb.append("زمان تقریبی: ${Estimator3D.formatDuration(e.seconds)}\n")
        sb.append("مصرف فیلامنت: ${fmt(e.grams)} گرم (${String.format(Locale.US, "%.1f", e.meters)} متر)\n")
        sb.append("هزینهٔ ماده: ${String.format(Locale.US, "%.2f", e.cost)}")
        for (w in e.warnings) sb.append("\n⚠ ").append(w)
        sb.append("\n(تخمین ساده است؛ عدد دقیق را اسلایسر می‌دهد.)")
        et.text = sb.toString()
    }

    private fun exportStlFile(): File? {
        val m = mesh ?: return null
        val f = File(cacheDir, m.name.substringBeforeLast('.').ifBlank { "model" } + "_print.stl")
        MeshIO.writeBinaryStl(m, s3d.scalePct, s3d.rotateZ, f)
        return f
    }

    private fun shareFile(f: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val i = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(i, "اشتراک‌گذاری"))
        } catch (e: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun send3D() {
        if (mesh == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this)
            .setTitle("ارسال برای چاپ سه‌بعدی")
            .setItems(arrayOf("ارسال مستقیم به OctoPrint", "اشتراک STL آماده (به اسلایسر / برنامهٔ چاپگر)", "ذخیره و اشتراک پروفایل اسلایسر (.ini)")) { _, w ->
                when (w) {
                    0 -> executor.execute {
                        val f = try { exportStlFile() } catch (e: Exception) { null }
                        val err = if (f == null) "ساخت فایل STL ناموفق بود" else OctoPrintClient.upload(s3d.octoUrl, s3d.octoKey, f, s3d.octoStartPrint)
                        handler.post {
                            Toast.makeText(this, err ?: "✔ با موفقیت به OctoPrint ارسال شد", Toast.LENGTH_LONG).show()
                            if (err == null) PrintStore.addHistory(this, jobTitle(), PrintKind.D3, "OctoPrint · ${s3d.material.title}")
                        }
                    }
                    1 -> executor.execute {
                        val f = try { exportStlFile() } catch (e: Exception) { null }
                        handler.post {
                            if (f != null) { shareFile(f, "application/octet-stream"); PrintStore.addHistory(this, jobTitle(), PrintKind.D3, "اشتراک STL") }
                            else Toast.makeText(this, "ساخت فایل STL ناموفق بود", Toast.LENGTH_SHORT).show()
                        }
                    }
                    else -> saveProfile()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun saveProfile() {
        try {
            val dir = getExternalFilesDir(null) ?: filesDir
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(dir, "print_profile_$stamp.ini")
            f.writeText(SlicerProfile.toIni(s3d))
            Toast.makeText(this, "پروفایل ذخیره شد:\n${f.absolutePath}", Toast.LENGTH_LONG).show()
            shareFile(f, "text/plain")
        } catch (e: Exception) {
            Toast.makeText(this, "ذخیرهٔ پروفایل ناموفق بود", Toast.LENGTH_SHORT).show()
        }
    }

    // =============================================================================
    //  چاپ و ذخیرهٔ PDF
    // =============================================================================

    private fun doPrint() {
        when (kind) {
            PrintKind.D3 -> send3D()
            PrintKind.D1 -> PrintHelper.printLabels(this, lbl.copy(), jobTitle())
            PrintKind.D2 -> {
                saveLastJob()
                if (source2d == Source2D.WEB) {
                    PrintHelper.printWeb(this, s2d.webUrl, s2d.copy(), "صفحهٔ وب")
                    return
                }
                try {
                    val s = s2d.copy()
                    val src = makeSource(s)
                    PrintHelper.printSource(this, src, s, jobTitle(), source2d == Source2D.IMAGE, { makeSource(s) })
                } catch (e: Exception) {
                    Toast.makeText(this, e.message ?: "چاپ ممکن نشد", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun askColorProfile() {
        val e = EditText(this)
        e.hint = "نام پروفایل رنگ (مثلاً کاغذ گلاسه)"
        AlertDialog.Builder(this).setTitle("ذخیرهٔ پروفایل رنگ").setView(e)
            .setPositiveButton("ذخیره") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) { ColorProfiles.save(this, n, s2d); Toast.makeText(this, "پروفایل رنگ ذخیره شد", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("انصراف", null).show()
    }

    private fun pickColorProfile() {
        val names = ColorProfiles.names(this)
        if (names.isEmpty()) { Toast.makeText(this, "هنوز پروفایل رنگی ذخیره نشده", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("پروفایل رنگ").setItems(names.toTypedArray()) { _, i ->
            val n = names[i]
            AlertDialog.Builder(this).setTitle(n)
                .setItems(arrayOf("اعمال", "حذف")) { _, w ->
                    if (w == 0) { if (ColorProfiles.load(this, n, s2d)) { changed(); showKind() } }
                    else { ColorProfiles.delete(this, n) }
                }.setNegativeButton("بستن", null).show()
        }.setNegativeButton("بستن", null).show()
    }

    private fun runBatch(i: Int) {
        if (i >= batchUris.size) {
            Toast.makeText(this, if (batchUris.isEmpty()) "فهرست خالی است" else "چاپ دسته‌ای تمام شد", Toast.LENGTH_SHORT).show()
            return
        }
        val u = batchUris[i]
        val s = s2d.copy()
        val lowered = u.toString().lowercase(Locale.US)
        val isPdf = (try { contentResolver.getType(u) } catch (_: Exception) { null } ?: "").contains("pdf") || lowered.endsWith(".pdf")
        val make: () -> PageSource = { if (isPdf) PdfSource(this, u) else ImageSource(this, listOf(u)) }
        val name = (FontManager.queryDisplayName(this, u) ?: "فایل ${i + 1}") + " (${i + 1}/${batchUris.size})"
        val src = try { make() } catch (e: Exception) {
            AlertDialog.Builder(this)
                .setTitle("«$name» باز نشد")
                .setMessage(e.message ?: "")
                .setPositiveButton("رد شدن و ادامه") { _, _ -> runBatch(i + 1) }
                .setNegativeButton("توقف", null)
                .show()
            return
        }
        PrintHelper.printSource(this, src, s, name, !isPdf, make) {
            if (i + 1 < batchUris.size && !isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setTitle("فایل بعدی")
                    .setMessage("«$name» تمام شد. فایل بعدی چاپ شود؟")
                    .setPositiveButton("بله، ادامه") { _, _ -> runBatch(i + 1) }
                    .setNegativeButton("توقف", null)
                    .show()
            }
        }
    }

    private fun askReminder() {
        val uriStr: String
        val isPdf: Boolean
        if (source2d == Source2D.PDF && pdfUri != null) {
            uriStr = pdfUri.toString(); isPdf = true
        } else if (source2d == Source2D.IMAGE && imageUris.isNotEmpty()) {
            uriStr = imageUris[0].toString(); isPdf = false
        } else {
            Toast.makeText(this, "یادآور فقط برای فایل PDF یا عکس انتخاب‌شده ممکن است", Toast.LENGTH_LONG).show()
            return
        }
        val now = Calendar.getInstance()
        TimePickerDialog(this, { _, h, m ->
            val t = Calendar.getInstance()
            t.set(Calendar.HOUR_OF_DAY, h)
            t.set(Calendar.MINUTE, m)
            t.set(Calendar.SECOND, 0)
            if (t.timeInMillis <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1)
            val delay = t.timeInMillis - System.currentTimeMillis()
            val title = jobTitle()
            val go = {
                PrintReminder.schedule(this, delay, title, uriStr, isPdf)
                Toast.makeText(this, "یادآور برای ساعت ${String.format(Locale.US, "%02d:%02d", h, m)} تنظیم شد", Toast.LENGTH_LONG).show()
            }
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                pendingReminder = go
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                go()
            }
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
    }

    private fun doManualDuplex() {
        if (kind != PrintKind.D2) return
        val s = s2d.copy()
        PrintHelper.printManualDuplex(this, { makeSource(s) }, s, jobTitle(), source2d == Source2D.IMAGE)
    }

    private fun doSave() {
        if (kind == PrintKind.D3) {
            if (mesh == null) { Toast.makeText(this, "ابتدا یک مدل انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
            saveProfile()
            return
        }
        if (kind == PrintKind.D2 && source2d == Source2D.WEB) {
            Toast.makeText(this, "برای صفحهٔ وب ذخیرهٔ PDF از داخل پنجرهٔ چاپ ممکن است (ذخیره به‌عنوان PDF)", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "در حال ساخت PDF…", Toast.LENGTH_SHORT).show()
        val s = s2d.copy()
        val l = lbl.copy()
        val k = kind
        val title = jobTitle()
        executor.execute {
            try {
                val out = PrintHelper.newPdfFile(this)
                var n = 0
                if (k == PrintKind.D1) {
                    val r = LabelSheetRenderer(l)
                    val err = r.firstError()
                    if (err != null) throw IllegalStateException(err)
                    n = PrintHelper.exportPdf(this, r, PrintHelper.attributesLabel(l), out)
                } else {
                    val src = makeSource(s)
                    var aspect = PrintHelper.firstAspect(src)
                    val rot = ((s.rotateDeg % 360) + 360) % 360
                    if (rot == 90 || rot == 270) aspect = 1f / aspect
                    val r = RasterSheetRenderer(src, s, title)
                    try {
                        n = PrintHelper.exportPdf(this, r, PrintHelper.attributes2D(s, aspect), out)
                    } finally {
                        r.release()
                    }
                }
                val sheets = n
                handler.post {
                    Toast.makeText(this, "PDF ذخیره شد ($sheets برگه):\n${out.absolutePath}", Toast.LENGTH_LONG).show()
                    shareFile(out, "application/pdf")
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, "ذخیره ممکن نشد: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun pickSaved(ext: String, onPick: (Uri) -> Unit) {
        val dir = getExternalFilesDir(null)
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(ext) }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            Toast.makeText(this, "فایلی پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }
        val shown = files.take(60)
        AlertDialog.Builder(this)
            .setTitle("انتخاب فایل")
            .setItems(shown.map { it.name }.toTypedArray()) { _, i -> onPick(Uri.fromFile(shown[i])) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // =============================================================================
    //  پریست‌ها، تاریخچه، بازنشانی
    // =============================================================================

    private fun builtinPresets(): List<Pair<String, () -> Unit>> = when (kind) {
        PrintKind.D2 -> listOf(
            "متعادل (پیش‌فرض)" to { s2d = PrintSettings() },
            "پیش‌نویس و کم‌جوهر" to { s2d = PrintSettings().apply { quality = Quality.DRAFT; colorMode = ColorMode.INK_SAVER; inkSaverPct = 45 } },
            "سند سیاه‌وسفید دورو" to { s2d = PrintSettings().apply { colorMode = ColorMode.GRAY; duplex = DuplexChoice.LONG } },
            "عکس باکیفیت بدون حاشیه" to { s2d = PrintSettings().apply { quality = Quality.HIGH; scaleMode = ScaleMode.FILL; marginTopMm = 0f; marginBottomMm = 0f; marginLeftMm = 0f; marginRightMm = 0f } },
            "فشرده: ۴ صفحه در برگه" to { s2d = PrintSettings().apply { layout = SheetLayout.UP4; colorMode = ColorMode.GRAY; cellBorder = true } },
            "کتابچهٔ فارسی" to { s2d = PrintSettings().apply { layout = SheetLayout.BOOKLET; bookletRtl = true; duplex = DuplexChoice.SHORT } }
        )
        PrintKind.D1 -> listOf(
            "پیش‌فرض (۶۲×۲۹ Code128)" to { lbl = LabelSettings() },
            "ارسال ۱۰۰×۱۵۰" to { lbl = LabelSettings().apply { labelWmm = 100f; labelHmm = 150f; textSizePt = 14f } },
            "A4 برچسبی ۳×۸" to { lbl = LabelSettings().apply { mode = LabelMode.SHEET; cols = 3; rows = 8; labelWmm = 64f; labelHmm = 33f; sheetMarginTopMm = 15f } }
        )
        PrintKind.D3 -> listOf(
            "استاندارد PLA" to { s3d = Print3DSettings() },
            "پیش‌نویس سریع" to { s3d = Print3DSettings().apply { applyQuality(Quality3D.DRAFT); infillPct = 10; walls = 2 } },
            "ریز و دقیق" to { s3d = Print3DSettings().apply { applyQuality(Quality3D.FINE); infillPct = 25 } },
            "محکم (PETG)" to { s3d = Print3DSettings().apply { material = Material3D.PETG; applyMaterialDefaults(); walls = 4; infillPct = 40 } },
            "انعطاف‌پذیر (TPU)" to { s3d = Print3DSettings().apply { material = Material3D.TPU; applyMaterialDefaults(); printSpeed = 25; retractionMm = 0.5f } }
        )
    }

    private fun currentJson(): String = when (kind) {
        PrintKind.D2 -> PrintStore.gson.toJson(s2d)
        PrintKind.D1 -> PrintStore.gson.toJson(lbl)
        PrintKind.D3 -> PrintStore.gson.toJson(s3d)
    }

    private fun applyJson(json: String) {
        try {
            when (kind) {
                PrintKind.D2 -> s2d = PrintStore.gson.fromJson(json, PrintSettings::class.java)
                PrintKind.D1 -> lbl = PrintStore.gson.fromJson(json, LabelSettings::class.java)
                PrintKind.D3 -> s3d = PrintStore.gson.fromJson(json, Print3DSettings::class.java)
            }
        } catch (_: Exception) {
            Toast.makeText(this, "پریست خوانده نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPresets() {
        val built = builtinPresets()
        val users = PrintStore.presetNames(this, kind)
        val labels = ArrayList<String>()
        labels.add("💾 ذخیرهٔ تنظیمات فعلی به‌عنوان پریست…")
        if (users.isNotEmpty()) labels.add("🗑 حذف یک پریست کاربر…")
        for (b in built) labels.add("★ ${b.first}")
        for (u in users) labels.add("● $u")
        val base = if (users.isNotEmpty()) 2 else 1
        AlertDialog.Builder(this)
            .setTitle("پریست‌های ${kind.short}")
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i == 0 -> askPresetName()
                    i == 1 && users.isNotEmpty() -> askDeletePreset(users)
                    i - base < built.size -> { built[i - base].second(); afterPreset() }
                    else -> {
                        val name = users[i - base - built.size]
                        PrintStore.presetJson(this, kind, name)?.let { applyJson(it); afterPreset() }
                    }
                }
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun afterPreset() {
        when (kind) {
            PrintKind.D2 -> PrintStore.save2D(this, s2d)
            PrintKind.D1 -> PrintStore.saveLabel(this, lbl)
            PrintKind.D3 -> PrintStore.save3D(this, s3d)
        }
        previewKey = ""
        showKind()
    }

    private fun askPresetName() {
        val e = EditText(this)
        e.hint = "نام پریست"
        AlertDialog.Builder(this)
            .setTitle("ذخیرهٔ پریست")
            .setView(e)
            .setPositiveButton("ذخیره") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) {
                    PrintStore.savePreset(this, kind, n, currentJson())
                    Toast.makeText(this, "پریست «$n» ذخیره شد", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun askDeletePreset(users: List<String>) {
        AlertDialog.Builder(this)
            .setTitle("حذف کدام پریست؟")
            .setItems(users.toTypedArray()) { _, i ->
                PrintStore.deletePreset(this, kind, users[i])
                Toast.makeText(this, "حذف شد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showHistory() {
        val h = PrintStore.history(this)
        if (h.isEmpty()) {
            Toast.makeText(this, "هنوز چیزی چاپ نشده است", Toast.LENGTH_SHORT).show()
            return
        }
        val df = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val lines = h.map { "${df.format(Date(it.time))}  [${it.kind}]\n${it.title}\n${it.detail}" }
        AlertDialog.Builder(this)
            .setTitle("تاریخچهٔ چاپ")
            .setItems(lines.toTypedArray(), null)
            .setPositiveButton("بستن", null)
            .setNeutralButton("پاک کردن تاریخچه") { _, _ -> PrintStore.clearHistory(this) }
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("بازنشانی")
            .setMessage("همهٔ تنظیمات ${kind.short} به پیش‌فرض برگردد؟")
            .setPositiveButton("بله") { _, _ ->
                when (kind) {
                    PrintKind.D2 -> s2d = PrintSettings()
                    PrintKind.D1 -> lbl = LabelSettings()
                    PrintKind.D3 -> s3d = Print3DSettings()
                }
                afterPreset()
            }
            .setNegativeButton("خیر", null)
            .show()
    }
}
