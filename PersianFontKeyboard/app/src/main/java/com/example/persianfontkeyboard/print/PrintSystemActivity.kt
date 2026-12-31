package com.example.persianfontkeyboard.print

import com.example.persianfontkeyboard.physical.showPersian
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
import com.example.persianfontkeyboard.AppLang

/**
 * «سامانه چاپگری»: چاپ تک‌بعدی (بارکد/برچسب)، دوبعدی (PDF/عکس/متن/QR/صفحهٔ تست)، سه‌بعدی (STL) و برش/حکاکی لیزری (G-code).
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
    /** آخرین فایل‌های بازشده، برای بازیابی پس از بسته‌شدن صفحه توسط سیستم. */
    private var lastModelUri: Uri? = null
    private var lastLaserFileUri: Uri? = null
    /** مسیر مدل STL که از بیرون (مثلاً طراحی آزاد) فرستاده شده و بعد از ساخت صفحه بارگذاری می‌شود. */
    private var pendingModelPath: String? = null
    private var restoreModelUri: Uri? = null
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

    // ----- برش و حکاکی لیزری -----
    private lateinit var sl: LaserSettings
    private var laserUri: Uri? = null
    private var laserFileText: String? = null
    private var laserFileName: String = ""
    private var laserMesh: Mesh? = null
    private var laserGray: GrayImage? = null
    private var laserGrayKey = ""
    private var laserResult: LaserResult? = null
    @Volatile private var laserGenId = 0
    @Volatile private var laserCancel = false
    private var laserView: LaserPreviewView? = null
    private var laserInfo: TextView? = null
    private var pendingLaserFile: Uri? = null
    private var pendingLaserModel: String? = null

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
            batchLabel?.text = AppLang.t("${batchUris.size} فایل در فهرست دسته‌ای", "${batchUris.size} files in the batch list")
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
            srcLabel?.text = AppLang.t("فایل: ${FontManager.queryDisplayName(this, u) ?: u.lastPathSegment}", "File: ${FontManager.queryDisplayName(this, u) ?: u.lastPathSegment}")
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
            srcLabel?.text = AppLang.t("${l.size} عکس انتخاب شد", "${l.size} photos selected")
            sheetIndex = 0
            scheduleRefresh()
        }
    }
    private val pickModel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) loadModel(u)
    }
    private val pickLaserImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persist(u)
            laserUri = u
            sl.source = LaserSource.IMAGE
            sl.mode = LaserPlan.effMode(sl)
            laserReset()
        }
    }
    private val pickLaserPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persist(u)
            laserUri = u
            sl.source = LaserSource.PDF
            sl.mode = LaserPlan.effMode(sl)
            laserReset()
        }
    }
    private val pickLaserFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { persist(u); loadLaserFile(u) }
    }
    private val pickLaserModel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) loadLaserModel(u)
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
        sl = PrintStore.loadLaser(this)
        kind = PrintStore.lastKind(this)
        textFont = getSharedPreferences("print_system_prefs", MODE_PRIVATE).getString("text_font", null)
        readIncomingIntent()
        savedInstanceState?.let { restoreSelection(it) }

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
        pendingLaserFile?.let { u -> pendingLaserFile = null; loadLaserFile(u) }
        restoreModelUri?.let { u -> restoreModelUri = null; loadModel(u) }
        pendingLaserModel?.let { path ->
            pendingLaserModel = null
            val f = java.io.File(path)
            if (f.exists()) loadLaserModel(Uri.fromFile(f))
        }
    }

    /** اگر سیستم صفحه را ببندد و دوباره بسازد، بخش و فایل‌های انتخاب‌شده حفظ می‌شوند. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("kind", kind.name)
        outState.putString("source2d", source2d.name)
        outState.putString("pdfUri", pdfUri?.toString())
        outState.putString("modelUri", lastModelUri?.toString())
        outState.putString("laserFileUri", lastLaserFileUri?.toString())
        outState.putString("laserUri", laserUri?.toString())
        // فهرست خیلی بزرگ از سقف حجم Bundle بیشتر می‌شود
        if (imageUris.size <= 500) outState.putStringArrayList("imageUris", ArrayList(imageUris.map { it.toString() }))
    }

    private fun restoreSelection(b: Bundle) {
        PrintKind.values().firstOrNull { it.name == b.getString("kind") }?.let { kind = it }
        Source2D.values().firstOrNull { it.name == b.getString("source2d") }?.let { source2d = it }
        b.getString("pdfUri")?.let { pdfUri = Uri.parse(it) }
        b.getString("laserUri")?.let { laserUri = Uri.parse(it) }
        // بارگذاری پس از ساخته‌شدن صفحه انجام می‌شود (در انتهای onCreate)
        b.getString("modelUri")?.let { restoreModelUri = Uri.parse(it) }
        b.getString("laserFileUri")?.let {
            lastLaserFileUri = Uri.parse(it)
            // خواندن فایل لیزر به تب لیزر می‌رود؛ پس فقط وقتی کاربر همان‌جا بوده بازیابی می‌شود
            if (kind == PrintKind.LASER && (sl.source == LaserSource.SVG || sl.source == LaserSource.DXF || sl.source == LaserSource.GCODE)) pendingLaserFile = lastLaserFileUri
        }
        b.getStringArrayList("imageUris")?.let { l -> imageUris = l.map { Uri.parse(it) } }
    }

    override fun onDestroy() {
        super.onDestroy()
        // بدون این صفحه دکمهٔ توقف در دسترس نیست؛ ارسال به لیزر متوقف می‌شود
        laserCancel = true
        handler.removeCallbacksAndMessages(null)
        val ps = previewSrc
        executor.execute { try { ps?.close() } catch (_: Exception) {} }
        executor.shutdown()
    }

    @Suppress("DEPRECATION")
    private fun readIncomingIntent() {
        var i = intent ?: return
        // از بیرون (هر چیزی جز نام خود صفحه) فقط اشتراک/باز کردنِ استاندارد پذیرفته می‌شود
        if (i.component?.className != PrintSystemActivity::class.java.name) i = ExternalPrintIntent.clean(i, packageName)
        i.getStringExtra(PrintHelper.EXTRA_LASER_IMAGE)?.let {
            laserUri = Uri.parse(it); sl.source = LaserSource.IMAGE; sl.imageUse = ImageUse.RASTER; sl.mode = LaserMode.RASTER; kind = PrintKind.LASER
        }
        i.getStringExtra(PrintHelper.EXTRA_LASER_PDF)?.let {
            laserUri = Uri.parse(it); sl.source = LaserSource.PDF; sl.imageUse = ImageUse.RASTER; sl.mode = LaserMode.RASTER; kind = PrintKind.LASER
        }
        i.getStringExtra(PrintHelper.EXTRA_LASER_FILE)?.let {
            pendingLaserFile = Uri.parse(it); kind = PrintKind.LASER
        }
        i.getStringExtra(PrintHelper.EXTRA_LASER_MODEL)?.let {
            pendingLaserModel = it; kind = PrintKind.LASER
        }
        i.getStringExtra(PrintHelper.EXTRA_LASER_TEXT)?.let {
            sl.text = it; sl.source = LaserSource.TEXT; sl.mode = LaserMode.FILL; kind = PrintKind.LASER
        }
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
                mime.contains("svg") || data.toString().lowercase(Locale.US).endsWith(".svg") -> { kind = PrintKind.LASER; pendingLaserFile = data }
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
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_print)
            setColorFilter(col(R.attr.appToolbarText))
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(6) })
        bar.addView(TextView(this).apply {
            text = AppLang.t("سامانه چاپگری", "Printing system")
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
        bar.addView(small(AppLang.t("پریست‌ها", "Presets")) { showPresets() }, LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(3) })
        bar.addView(small(AppLang.t("تاریخچه", "History")) { showHistory() }, LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(3) })
        bar.addView(small(AppLang.t("بازنشانی", "Reset")) { confirmReset() }, LinearLayout.LayoutParams(-2, dp(34)))
        return bar
    }

    private fun buildTabs(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        val items = listOf(
            Triple(PrintKind.D1, AppLang.t("تک‌بعدی", "1D"), R.drawable.ic_print_1d),
            Triple(PrintKind.D2, AppLang.t("دوبعدی", "2D"), R.drawable.ic_print_2d),
            Triple(PrintKind.D3, AppLang.t("سه‌بعدی", "3D"), R.drawable.ic_print_3d),
            Triple(PrintKind.LASER, AppLang.t("لیزر", "Laser"), R.drawable.ic_print_laser)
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
        row.addView(accentBtn(AppLang.t("صف چاپ و وضعیت", "Print queue and status"), col(R.attr.appPrimary)) { PrintJobTracker.show(this) }, LinearLayout.LayoutParams(0, -2, 1f))
        updateProfileLabel()
        val col2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col2.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(2), dp(8), dp(2)) }
        row2.addView(accentBtn(AppLang.t("چاپ دوبارهٔ آخرین کار", "Reprint the last job"), col(R.attr.appPrimary)) { reprintLast() }, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = dp(4) })
        row2.addView(accentBtn(AppLang.t("گزارش خطا", "Error report"), col(R.attr.appPrimary)) { PrintLog.show(this) }, LinearLayout.LayoutParams(0, -2, 1f))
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
        if (js == null) { Toast.makeText(this, AppLang.t("هنوز کاری چاپ نشده است", "Nothing has been printed yet"), Toast.LENGTH_SHORT).show(); return }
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
            Toast.makeText(this, AppLang.t("بازیابی آخرین کار ممکن نشد", "Couldn't restore the last job"), Toast.LENGTH_LONG).show()
        }
    }

    private fun updateProfileLabel() {
        profileBtn?.text = AppLang.t("چاپگر: ", "Printer: ") + (PrintProfiles.active(this) ?: AppLang.t("عمومی", "General")) + " ▾"
    }

    private fun showProfiles() {
        val names = PrintProfiles.names(this)
        val active = PrintProfiles.active(this)
        val items = ArrayList<String>()
        items.add(AppLang.t("➕ ذخیرهٔ تنظیمات فعلی به‌عنوان چاپگر جدید…", "➕ Save the current settings as a new printer…"))
        items.add(AppLang.t("○ بدون چاپگر (تنظیمات عمومی)", "○ No printer (general settings)"))
        if (names.isNotEmpty()) items.add(AppLang.t("✏ تغییر نام / 🗑 حذف…", "✏ Rename / 🗑 Delete…"))
        for (n in names) items.add((if (n == active) "✔ " else "● ") + n)
        val base = if (names.isNotEmpty()) 3 else 2
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("چاپگرها (هر چاپگر تنظیمات خودش را نگه می‌دارد)", "Printers (each printer keeps its own settings)"))
            .setItems(items.toTypedArray()) { _, i ->
                when {
                    i == 0 -> askProfileName()
                    i == 1 -> { PrintProfiles.setActive(this, null); updateProfileLabel() }
                    i == 2 && names.isNotEmpty() -> manageProfile(names)
                    else -> applyProfile(names[i - base])
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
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
        Toast.makeText(this, AppLang.t("تنظیمات چاپگر «$name» اعمال شد", "Settings of printer “$name” applied"), Toast.LENGTH_SHORT).show()
    }

    private fun askProfileName() {
        val e = EditText(this)
        e.hint = AppLang.t("نام چاپگر (مثلاً چاپگر خانه، برچسب‌زن)", "Printer name (for example Home printer, label maker)")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("چاپگر جدید", "New printer"))
            .setView(e)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) {
                    PrintProfiles.save(this, n, s2d, lbl)
                    PrintProfiles.setActive(this, n)
                    updateProfileLabel()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun manageProfile(names: List<String>) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کدام چاپگر؟", "Which printer?"))
            .setItems(names.toTypedArray()) { _, i ->
                val n = names[i]
                AlertDialog.Builder(this)
                    .setTitle(n)
                    .setItems(arrayOf(AppLang.t("تغییر نام", "Rename"), AppLang.t("حذف", "Delete"))) { _, w ->
                        if (w == 1) {
                            PrintProfiles.delete(this, n)
                            updateProfileLabel()
                        } else {
                            val e = EditText(this)
                            e.setText(n)
                            AlertDialog.Builder(this)
                                .setTitle(AppLang.t("نام جدید", "New name"))
                                .setView(e)
                                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                                    PrintProfiles.rename(this, n, e.text.toString().trim())
                                    updateProfileLabel()
                                }
                                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                                .showPersian()
                        }
                    }
                    .setNegativeButton(AppLang.t("بستن", "Close"), null)
                    .showPersian()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun updateTabs() {
        val order = listOf(PrintKind.D1, PrintKind.D2, PrintKind.D3, PrintKind.LASER)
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
        btnPrint = accentBtn(AppLang.t("چاپ", "Print")) { doPrint() }
        btnPrint.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_print, 0, 0, 0)
        btnPrint.compoundDrawables[0]?.setTint(col(R.attr.appToolbarText))
        btnSave = accentBtn(AppLang.t("ذخیره PDF", "Save PDF"), col(R.attr.appPrimary)) { doSave() }
        bar.addView(btnPrint, LinearLayout.LayoutParams(0, -2, 1.4f).apply { marginEnd = dp(6) })
        bar.addView(btnSave, LinearLayout.LayoutParams(0, -2, 1f))
        return bar
    }

    private fun showKind() {
        content.removeAllViews()
        previewImage = null; previewInfo = null; previewInk = null; suggestBox = null; sliceBox = null; meshView = null; estimateText = null; modelInfo = null; srcLabel = null; laserView = null; laserInfo = null
        updateTabs()
        when (kind) {
            PrintKind.D2 -> { btnSave.text = AppLang.t("ذخیره PDF", "Save PDF"); btnSave.visibility = View.VISIBLE; build2D() }
            PrintKind.D1 -> { btnSave.text = AppLang.t("ذخیره PDF", "Save PDF"); btnSave.visibility = View.VISIBLE; build1D() }
            PrintKind.D3 -> { btnSave.text = AppLang.t("پروفایل اسلایسر", "Slicer profile"); btnSave.visibility = View.VISIBLE; build3D() }
            PrintKind.LASER -> { btnSave.text = AppLang.t("ذخیره G-code", "Save G-code"); btnSave.visibility = View.VISIBLE; buildLaser() }
        }
        btnPrint.text = when (kind) {
            PrintKind.D3 -> AppLang.t("ارسال برای چاپ", "Send to print")
            PrintKind.LASER -> AppLang.t("ارسال به دستگاه", "Send to machine")
            else -> AppLang.t("چاپ", "Print")
        }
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
            text = AppLang.t("؟", "?")
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(col(R.attr.appToolbarText))
            background = roundBg(col(R.attr.appPrimary), col(R.attr.appPrimary), 13)
            setOnClickListener {
                AlertDialog.Builder(this@PrintSystemActivity)
                    .setTitle(label.take(70))
                    .setMessage(h)
                    .setPositiveButton(AppLang.t("فهمیدم", "Got it"), null)
                    .showPersian()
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
            PrintKind.LASER -> PrintStore.saveLaser(this, sl)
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
        row.addView(accentBtn(AppLang.t("اعمال پیشنهاد", "Apply suggestion")) {
            sug.apply(s2d)
            changed()
            suggestDismissed = key
            previewKey = ""
            showKind()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row.addView(accentBtn(AppLang.t("نادیده بگیر", "Ignore"), col(R.attr.appPrimary)) {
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
        card(AppLang.t("۱) منبع چاپ", "1) Print source"), true) { p ->
            spin(p, AppLang.t("چه چیزی چاپ شود؟", "What should be printed?"), Source2D.values(), { it.title }, source2d) {
                source2d = it; previewKey = ""; sheetIndex = 0; showKind()
            }
            srcLabel = tv("", 12f, true)
            when (source2d) {
                Source2D.PDF -> {
                    btn(p, AppLang.t("انتخاب فایل PDF", "Choose a PDF file")) { pickPdf.launch(arrayOf("application/pdf")) }
                    btn(p, AppLang.t("انتخاب از PDFهای ذخیره‌شده در برنامه", "Choose from PDFs saved in the app")) { pickSaved(".pdf") { u -> pdfUri = u; previewKey = ""; srcLabel?.text = AppLang.t("فایل: ${u.lastPathSegment}", "File: ${u.lastPathSegment}"); scheduleRefresh() } }
                    srcLabel?.text = pdfUri?.let { AppLang.t("فایل: ${FontManager.queryDisplayName(this, it) ?: it.lastPathSegment}", "File: ${FontManager.queryDisplayName(this, it) ?: it.lastPathSegment}") } ?: AppLang.t("هنوز فایلی انتخاب نشده", "No file chosen yet")
                    p.addView(srcLabel)
                }
                Source2D.IMAGE -> {
                    btn(p, AppLang.t("اسکن سند با دوربین / ویرایش و صاف‌کردن عکس سند", "Scan a document with the camera / edit and straighten a document photo")) { scanLauncher.launch(Intent(this, ScanEditorActivity::class.java)) }
                    btn(p, AppLang.t("انتخاب عکس‌ها از گالری / فایل‌ها", "Choose photos from the gallery / files")) { pickImages.launch(arrayOf("image/*")) }
                    btn(p, AppLang.t("انتخاب از عکس‌های ذخیره‌شده در برنامه", "Choose from images saved in the app")) { pickSaved(".png") { u -> imageUris = listOf(u); previewKey = ""; srcLabel?.text = AppLang.t("۱ عکس انتخاب شد", "1 photo selected"); scheduleRefresh() } }
                    srcLabel?.text = if (imageUris.isEmpty()) AppLang.t("هنوز عکسی انتخاب نشده", "No photo chosen yet") else AppLang.t("${imageUris.size} عکس انتخاب شده", "${imageUris.size} photos selected")
                    p.addView(srcLabel)
                }
                Source2D.TEXT -> {
                    val te = edit(p, AppLang.t("متن", "Text"), textValue, true) { textValue = it; previewKey = "" }
                    btn(p, AppLang.t("چسباندن از کلیپ‌بورد", "Paste from the clipboard")) {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
                        if (!t.isNullOrBlank()) te.setText(t) else Toast.makeText(this, AppLang.t("کلیپ‌بورد خالی است", "The clipboard is empty"), Toast.LENGTH_SHORT).show()
                    }
                    btn(p, AppLang.t("انتخاب فونت متن", "Choose the text font")) {
                        FontManager.showFontPickerDialog(this, false) { name ->
                            textFont = name
                            getSharedPreferences("print_system_prefs", MODE_PRIVATE).edit().putString("text_font", name).apply()
                            previewKey = ""; scheduleRefresh()
                        }
                    }
                }
                Source2D.CODE -> {
                    val kinds = CodeKind.values().filter { it.is2D }.toTypedArray()
                    spin(p, AppLang.t("نوع کد", "Code type"), kinds, { it.title }, CodeDrawer.kindOf(s2d.code2dKind, CodeKind.QR_CODE)) { s2d.code2dKind = it.name; previewKey = "" }
                    edit(p, AppLang.t("متن / نشانی کد", "Text / code address"), s2d.code2dText, true) { s2d.code2dText = it; previewKey = "" }
                    seek(p, AppLang.t("اندازهٔ کد", "Code size"), 10, 180, s2d.code2dSizeMm.toInt(), "mm") { s2d.code2dSizeMm = it.toFloat(); previewKey = "" }
                }
                Source2D.FORM -> buildFormUi(p)
                Source2D.WEB -> {
                    edit(p, AppLang.t("نشانی صفحه (مثلاً https://example.com)", "Page address (for example https://example.com)"), s2d.webUrl, false) { s2d.webUrl = it }
                    note(p, AppLang.t("صفحهٔ وب با موتور چاپ خود مرورگر چاپ می‌شود تا متن و چیدمان حفظ شود. پیش‌نمایش و ذخیرهٔ PDF برای وب وجود ندارد؛ مستقیم چاپ کنید (در پنجرهٔ چاپ، «ذخیره به‌عنوان PDF» هم هست).", "The web page is printed with the browser's own print engine so the text and layout are kept. There is no preview or PDF saving for the web; print directly (the print window also has “Save as PDF”)."))
                }
                Source2D.TEST -> note(p, AppLang.t("یک برگهٔ تست شامل رنگ‌های CMYK/RGB، طیف خاکستری، خطوط ریز، ستارهٔ وضوح و شبکهٔ هم‌ترازی چاپ می‌شود؛ برای بررسی سلامت چاپگر و تنظیمات.", "A test sheet is printed containing CMYK/RGB colors, a gray scale, fine lines, a resolution star and an alignment grid; for checking the printer's health and settings."))
            }
            if (source2d == Source2D.PDF || source2d == Source2D.IMAGE || source2d == Source2D.TEXT || source2d == Source2D.CODE) {
                btn(p, AppLang.t("برش / حکاکی لیزری این منبع", "Laser cut / engrave this source")) { laserFrom2D() }
            }
        }
        previewCard()
        card(AppLang.t("۲) کاغذ، جهت و دورو", "2) Paper, orientation and duplex"), true) { p ->
            spin(p, AppLang.t("اندازهٔ کاغذ", "Paper size"), PaperSize.values(), { it.title }, s2d.paper) { s2d.paper = it; previewKey = "" }
            num(p, AppLang.t("عرض دلخواه (mm) — فقط برای «اندازهٔ دلخواه»", "Custom width (mm) — only for “Custom size”"), s2d.customWmm) { s2d.customWmm = it; previewKey = "" }
            num(p, AppLang.t("ارتفاع دلخواه (mm)", "Custom height (mm)"), s2d.customHmm) { s2d.customHmm = it; previewKey = "" }
            spin(p, AppLang.t("جهت کاغذ", "Paper orientation"), OrientationMode.values(), { it.title }, s2d.orientation) { s2d.orientation = it }
            spin(p, AppLang.t("چاپ دورو", "Duplex printing"), DuplexChoice.values(), { it.title }, s2d.duplex) { s2d.duplex = it }
            btn(p, AppLang.t("چاپ دورو دستی (ویزارد دو مرحله‌ای برای چاپگرهای یک‌رو)", "Manual duplex printing (two-step wizard for single-sided printers)")) { doManualDuplex() }
            sw(p, AppLang.t("چاپ برداری PDF (متن تیز و بدون سقف وضوح)", "Vector PDF printing (sharp text, no resolution cap)"), s2d.vectorPassThrough) { s2d.vectorPassThrough = it }
            note(p, AppLang.t("در حالت برداری، PDF اصلی بدون تبدیل به تصویر فرستاده می‌شود. فقط وقتی فعال می‌شود که اندازهٔ صفحه‌های PDF با کاغذ بخواند و تنظیماتی مثل مقیاس، واترمارک، چند‌صفحه‌ای، محدودهٔ صفحه و اصلاح رنگ خاموش باشد؛ حاشیه و مقیاس سامانه در این حالت اعمال نمی‌شود.", "In vector mode, the original PDF is sent without converting to an image. It only activates when the PDF pages' size matches the paper and settings like scale, watermark, multi-page, page range and color correction are off; the system's margin and scale don't apply in this mode."))
        }
        card(AppLang.t("۳) رنگ و کیفیت", "3) Color and quality"), true) { p ->
            spin(p, AppLang.t("حالت رنگ", "Color mode"), ColorMode.values(), { it.title }, s2d.colorMode) { s2d.colorMode = it }
            spin(p, AppLang.t("کیفیت (وضوح)", "Quality (resolution)"), Quality.values(), { it.title }, s2d.quality) { s2d.quality = it }
            seek(p, AppLang.t("آستانهٔ سیاه‌وسفید / Dither", "Black-and-white threshold / Dither"), 20, 235, s2d.threshold, "") { s2d.threshold = it }
            seek(p, AppLang.t("شدت کم‌جوهر", "Low-ink strength"), 0, 70, s2d.inkSaverPct, AppLang.t("٪", "%")) { s2d.inkSaverPct = it }
            note(p, AppLang.t("در سیاه‌وسفید و خاکستری تا ۶۰۰ dpi (روی A4) واقعی است. در رنگی به‌خاطر حافظهٔ گوشی حدود ۴۴۰ dpi؛ برای PDF از «چاپ برداری» استفاده کنید تا محدودیتی نباشد.", "In black-and-white and grayscale it's real up to 600 dpi (on A4). In color, because of the phone's memory, about 440 dpi; for PDFs use “Vector printing” to have no limit."))
            num(p, AppLang.t("هزینهٔ تقریبی یک برگه با پوشش کامل (برای نمایش برآورد هزینه؛ ۰ = خاموش)", "Approximate cost of one sheet with full coverage (to show a cost estimate; 0 = off)"), s2d.inkCostFullPage) { s2d.inkCostFullPage = it }
        }
        card(AppLang.t("۴) اصلاح تصویر", "4) Image correction"), false) { p ->
            seek(p, AppLang.t("روشنایی", "Brightness"), -100, 100, s2d.brightness, "") { s2d.brightness = it }
            seek(p, AppLang.t("کنتراست", "Contrast"), -100, 100, s2d.contrast, "") { s2d.contrast = it }
            seek(p, AppLang.t("اشباع رنگ", "Saturation"), -100, 100, s2d.saturation, "") { s2d.saturation = it }
            spin(p, AppLang.t("چرخش محتوا", "Rotate content"), arrayOf(0, 90, 180, 270), { AppLang.t("$it درجه", "$it degrees") }, ((s2d.rotateDeg % 360) + 360) % 360) { s2d.rotateDeg = it }
            sw(p, AppLang.t("وارونه (منفی)", "Inverted (negative)"), s2d.invert) { s2d.invert = it }
            sw(p, AppLang.t("آینه‌ای (برای کاغذ انتقال/اتو)", "Mirrored (for transfer/iron-on paper)"), s2d.mirror) { s2d.mirror = it }
        }
        card(AppLang.t("۴ب) تنظیم رنگ چاپگر (کالیبراسیون)", "4b) Printer color adjustment (calibration)"), false) { p ->
            note(p, AppLang.t("اگر رنگ خروجی چاپگر با صفحهٔ نمایش فرق دارد، با «صفحهٔ تست چاپگر» مقایسه کنید و اینجا اصلاح کنید.", "If the printer's output color differs from the screen, compare with the “Printer test page” and correct it here."))
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun preset(name: String, r: Int, g: Int, b: Int, gm: Int) {
                row.addView(accentBtn(name, col(R.attr.appPrimary)) {
                    s2d.calR = r; s2d.calG = g; s2d.calB = b; s2d.calGamma = gm
                    changed(); showKind()
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }
            preset(AppLang.t("بدون اصلاح (پیش‌فرض)", "No correction (default)"), 0, 0, 0, 0)
            preset(AppLang.t("چاپ زرد می‌زند", "Print looks yellowish"), 0, 0, 8, 0)
            preset(AppLang.t("چاپ سرخ می‌زند", "Print looks reddish"), -8, 0, 0, 0)
            preset(AppLang.t("چاپ سبز می‌زند", "Print looks greenish"), 0, -8, 0, 0)
            preset(AppLang.t("چاپ تیره است", "Print is dark"), 0, 0, 0, 20)
            preset(AppLang.t("چاپ کم‌رنگ است", "Print is light"), 0, 0, 0, -20)
            p.addView(row)
            seek(p, AppLang.t("قرمز", "Red"), -30, 30, s2d.calR, AppLang.t("٪", "%")) { s2d.calR = it }
            seek(p, AppLang.t("سبز", "Green"), -30, 30, s2d.calG, AppLang.t("٪", "%")) { s2d.calG = it }
            seek(p, AppLang.t("آبی", "Blue"), -30, 30, s2d.calB, AppLang.t("٪", "%")) { s2d.calB = it }
            seek(p, AppLang.t("گاما (روشنی نیمه‌تن‌ها)", "Gamma (midtone brightness)"), -50, 50, s2d.calGamma, "") { s2d.calGamma = it }
            if (s2d.curvePts == null || s2d.curvePts.size != 5) s2d.curvePts = intArrayOf(0, 64, 128, 192, 255)
            note(p, AppLang.t("منحنی رنگ: خروجی برای ورودی ۰٪، ۲۵٪، ۵۰٪، ۷۵٪ و ۱۰۰٪. حالت خطی = ۰، ۶۴، ۱۲۸، ۱۹۲، ۲۵۵.", "Color curve: output for input 0%, 25%, 50%, 75% and 100%. Linear = 0, 64, 128, 192, 255."))
            val curveNames = listOf(AppLang.t("سایه‌ها (ورودی ۰٪)", "Shadows (input 0%)"), AppLang.t("ورودی ۲۵٪", "Input 25%"), AppLang.t("ورودی ۵۰٪", "Input 50%"), AppLang.t("ورودی ۷۵٪", "Input 75%"), AppLang.t("هایلایت‌ها (ورودی ۱۰۰٪)", "Highlights (input 100%)"))
            for (i in 0 until 5) seek(p, AppLang.t("منحنی — ${curveNames[i]}", "Curve — ${curveNames[i]}"), 0, 255, s2d.curvePts[i], "") { s2d.curvePts[i] = it }
            val crow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, pts) in listOf(AppLang.t("خطی", "Linear") to intArrayOf(0, 64, 128, 192, 255), AppLang.t("کنتراست S", "S contrast") to intArrayOf(0, 40, 128, 215, 255), AppLang.t("روشن‌کردن سایه‌ها", "Lighten shadows") to intArrayOf(20, 85, 140, 200, 255), AppLang.t("تخت", "Flat") to intArrayOf(25, 80, 128, 176, 230))) {
                crow.addView(accentBtn(name, col(R.attr.appPrimary)) { s2d.curvePts = pts.copyOf(); changed(); showKind() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
            }
            p.addView(crow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            btn(p, AppLang.t("ذخیرهٔ این تنظیم رنگ به‌عنوان پروفایل رنگ…", "Save this color adjustment as a color profile…")) { askColorProfile() }
            btn(p, AppLang.t("بارگذاری یا حذف پروفایل رنگ…", "Load or delete a color profile…")) { pickColorProfile() }
        }
        card(AppLang.t("۵) جانمایی و مقیاس", "5) Layout and scale"), false) { p ->
            spin(p, AppLang.t("مقیاس", "Scale"), ScaleMode.values(), { it.title }, s2d.scaleMode) { s2d.scaleMode = it }
            seek(p, AppLang.t("درصد دلخواه", "Custom percent"), 10, 400, s2d.customScalePct, AppLang.t("٪", "%")) { s2d.customScalePct = it }
            spin(p, AppLang.t("ترازبندی", "Alignment"), AlignMode.values(), { it.title }, s2d.align) { s2d.align = it }
            spin(p, AppLang.t("چند صفحه در یک برگه", "Several pages on one sheet"), SheetLayout.values(), { it.title }, s2d.layout) { s2d.layout = it; sheetIndex = 0 }
            seek(p, AppLang.t("تکرار هر صفحه یا عکس (مثلاً برای عکس پاسپورتی)", "Repeat each page or photo (for example passport photos)"), 1, 60, s2d.repeatEach, "×") { s2d.repeatEach = it }
            num(p, AppLang.t("عرض خانهٔ ثابت (mm) — برای «چیدمان با اندازهٔ ثابت»", "Fixed cell width (mm) — for “Fixed-size layout”"), s2d.fixedWmm) { s2d.fixedWmm = it }
            num(p, AppLang.t("ارتفاع خانهٔ ثابت (mm)", "Fixed cell height (mm)"), s2d.fixedHmm) { s2d.fixedHmm = it }
            val prow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, wh) in listOf(AppLang.t("پاسپورتی ۳×۴", "Passport 3×4") to (30f to 40f), AppLang.t("۳٫۵×۴٫۵", "3.5×4.5") to (35f to 45f), AppLang.t("۴×۶", "4×6") to (40f to 60f), AppLang.t("۲×۳", "2×3") to (20f to 30f))) {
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
            note(p, AppLang.t("دکمه‌های بالا عکس انتخاب‌شده را به تعداد جای موجود روی برگه تکرار می‌کنند (چیدمان ثابت + پر کردن خانه‌ها).", "The buttons above repeat the chosen photo as many times as fits on the sheet (fixed layout + filling the cells)."))
            seek(p, AppLang.t("فاصلهٔ بین صفحه‌ها", "Space between pages"), 0, 20, s2d.cellGapMm.toInt(), "mm") { s2d.cellGapMm = it.toFloat() }
            sw(p, AppLang.t("کادر دور هر صفحه", "Border around each page"), s2d.cellBorder) { s2d.cellBorder = it }
            sw(p, AppLang.t("کتابچهٔ راست‌به‌چپ (فارسی)", "Right-to-left booklet (Persian)"), s2d.bookletRtl) { s2d.bookletRtl = it }
        }
        card(AppLang.t("۶) حاشیه‌ها و صحافی", "6) Margins and binding"), false) { p ->
            seek(p, AppLang.t("حاشیهٔ بالا", "Top margin"), 0, 50, s2d.marginTopMm.toInt(), "mm") { s2d.marginTopMm = it.toFloat() }
            seek(p, AppLang.t("حاشیهٔ پایین", "Bottom margin"), 0, 50, s2d.marginBottomMm.toInt(), "mm") { s2d.marginBottomMm = it.toFloat() }
            seek(p, AppLang.t("حاشیهٔ چپ", "Left margin"), 0, 50, s2d.marginLeftMm.toInt(), "mm") { s2d.marginLeftMm = it.toFloat() }
            seek(p, AppLang.t("حاشیهٔ راست", "Right margin"), 0, 50, s2d.marginRightMm.toInt(), "mm") { s2d.marginRightMm = it.toFloat() }
            seek(p, AppLang.t("فضای صحافی", "Binding space"), 0, 30, s2d.gutterMm.toInt(), "mm") { s2d.gutterMm = it.toFloat() }
            sw(p, AppLang.t("آینه‌کردن فضای صحافی در چاپ دورو", "Mirror the binding space in duplex printing"), s2d.mirrorGutter) { s2d.mirrorGutter = it }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((name, v) in listOf(AppLang.t("بدون", "None") to 0f, AppLang.t("باریک", "Narrow") to 5f, AppLang.t("معمولی", "Normal") to 10f, AppLang.t("پهن", "Wide") to 20f)) {
                row.addView(accentBtn(name, col(R.attr.appPrimary)) {
                    s2d.marginTopMm = v; s2d.marginBottomMm = v; s2d.marginLeftMm = v; s2d.marginRightMm = v
                    changed(); showKind()
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3) })
            }
            p.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        card(AppLang.t("۷) انتخاب صفحه‌ها", "7) Page selection"), false) { p ->
            edit(p, AppLang.t("محدودهٔ صفحه‌ها (مثلاً ۱ تا ۳، ۵، ۷- یا آخر؛ خالی = همه)", "Page range (for example 1-3, 5, 7- or end; empty = all)"), s2d.rangeText, false) { s2d.rangeText = it; sheetIndex = 0 }
            spin(p, AppLang.t("فرد / زوج (چاپ دورو دستی)", "Odd / even (manual duplex)"), PageSel.values(), { it.title }, s2d.pageSel) { s2d.pageSel = it }
            sw(p, AppLang.t("معکوس (از آخر به اول)", "Reverse (last to first)"), s2d.reverse) { s2d.reverse = it }
        }
        card(AppLang.t("۸) پوستر (تصویر بزرگ روی چند برگه)", "8) Poster (a large image on several sheets)"), false) { p ->
            seek(p, AppLang.t("تعداد ستون", "Number of columns"), 1, 6, s2d.posterCols, "") { s2d.posterCols = it; sheetIndex = 0 }
            seek(p, AppLang.t("تعداد ردیف", "Number of rows"), 1, 6, s2d.posterRows, "") { s2d.posterRows = it; sheetIndex = 0 }
            seek(p, AppLang.t("هم‌پوشانی برای چسباندن", "Overlap for gluing"), 0, 30, s2d.posterOverlapMm.toInt(), "mm") { s2d.posterOverlapMm = it.toFloat() }
            sw(p, AppLang.t("خط راهنمای چسباندن و شمارهٔ تکه", "Gluing guide lines and piece number"), s2d.posterGuides) { s2d.posterGuides = it }
            note(p, AppLang.t("برای فعال‌شدن، ستون یا ردیف را بیشتر از ۱ بگذارید و «چند صفحه در برگه» را روی ۱ نگه دارید.", "To enable it, set columns or rows above 1 and keep “Several pages per sheet” at 1."))
        }
        card(AppLang.t("۹) سرصفحه، پاصفحه و واترمارک", "9) Header, footer and watermark"), false) { p ->
            note(p, AppLang.t("نشانه‌های قابل استفاده: {page} شمارهٔ برگه · {pages} تعداد برگه · {shamsi} تاریخ شمسی · {shamsi_long} تاریخ کامل شمسی · {time} ساعت (وقت تهران) · {date} تاریخ میلادی · {title} عنوان", "Usable tokens: {page} sheet number · {pages} number of sheets · {shamsi} Solar Hijri date · {shamsi_long} full Solar Hijri date · {time} time (Tehran time) · {date} Gregorian date · {title} title"))
            edit(p, AppLang.t("سرصفحه", "Header"), s2d.headerText, false) { s2d.headerText = it }
            sw(p, AppLang.t("تبدیل همهٔ ارقام به فارسی", "Convert all digits to Persian"), s2d.persianDigits) { s2d.persianDigits = it }
            edit(p, AppLang.t("پاصفحه", "Footer"), s2d.footerText, false) { s2d.footerText = it }
            sw(p, AppLang.t("شمارهٔ صفحه", "Page number"), s2d.pageNumbers) { s2d.pageNumbers = it }
            edit(p, AppLang.t("متن واترمارک", "Watermark text"), s2d.watermarkText, false) { s2d.watermarkText = it }
            seek(p, AppLang.t("شفافیت واترمارک", "Watermark opacity"), 3, 60, s2d.watermarkOpacity, AppLang.t("٪", "%")) { s2d.watermarkOpacity = it }
            seek(p, AppLang.t("زاویهٔ واترمارک", "Watermark angle"), 0, 90, s2d.watermarkAngle, "°") { s2d.watermarkAngle = it }
            seek(p, AppLang.t("اندازهٔ واترمارک", "Watermark size"), 20, 160, s2d.watermarkSizePt, "pt") { s2d.watermarkSizePt = it }
            sw(p, AppLang.t("علامت برش گوشه‌ها", "Corner crop marks"), s2d.cropMarks) { s2d.cropMarks = it }
            sw(p, AppLang.t("کادر دور صفحه", "Border around the page"), s2d.pageBorder) { s2d.pageBorder = it }
        }
        card(AppLang.t("۱۰) چاپ دسته‌ای و زمان‌بندی", "10) Batch printing and scheduling"), false) { p ->
            note(p, AppLang.t("چند فایل (PDF و عکس) را در یک فهرست بگذارید و همه را با تنظیمات فعلی پشت‌سرهم چاپ کنید. بعد از هر فایل، پرسیده می‌شود ادامه بدهد یا نه.", "Put several files (PDF and photos) in a list and print them all one after another with the current settings. After each file you're asked whether to continue."))
            btn(p, AppLang.t("افزودن فایل‌ها به فهرست دسته‌ای", "Add files to the batch list")) { pickBatch.launch(arrayOf("application/pdf", "image/*")) }
            val bl = tv(if (batchUris.isEmpty()) AppLang.t("فهرست خالی است", "The list is empty") else AppLang.t("${batchUris.size} فایل در فهرست دسته‌ای", "${batchUris.size} files in the batch list"), 12f, true)
            batchLabel = bl
            p.addView(bl)
            btn(p, AppLang.t("چاپ همهٔ فهرست (پشت‌سرهم)", "Print the whole list (one after another)")) { runBatch(0) }
            btn(p, AppLang.t("پاک‌کردن فهرست", "Clear the list")) { batchUris.clear(); batchLabel?.text = AppLang.t("فهرست خالی است", "The list is empty") }
            note(p, AppLang.t("چاپ زمان‌بندی‌شده: اندروید اجازهٔ چاپ بی‌صدا نمی‌دهد؛ در ساعت دلخواه اعلانی می‌آید و با لمس آن، فایل فعلی (PDF یا عکس) آمادهٔ چاپ باز می‌شود.", "Scheduled printing: Android doesn't allow silent printing; at the time you choose a notification appears and tapping it opens the current file (PDF or photo) ready to print."))
            btn(p, AppLang.t("تنظیم یادآور چاپ برای فایل فعلی…", "Set a print reminder for the current file…")) { askReminder() }
            btn(p, AppLang.t("لغو همهٔ یادآورهای چاپ", "Cancel all print reminders")) { PrintReminder.cancelAll(this); Toast.makeText(this, AppLang.t("یادآورها لغو شد", "Reminders were canceled"), Toast.LENGTH_SHORT).show() }
        }
        if (source2d == Source2D.TEXT) {
            card(AppLang.t("۱۱) تنظیمات متن", "11) Text settings"), true) { p ->
                seek(p, AppLang.t("اندازهٔ متن", "Text size"), 6, 40, s2d.textSizePt.toInt(), "pt") { s2d.textSizePt = it.toFloat(); previewKey = "" }
                seekF(p, AppLang.t("فاصلهٔ خطوط", "Line spacing"), 0.9f, 2.5f, 0.05f, s2d.textLineSpacing, "×") { s2d.textLineSpacing = it }
                spin(p, AppLang.t("جهت متن", "Text direction"), TextDir.values(), { it.title }, s2d.textDir) { s2d.textDir = it }
                spin(p, AppLang.t("تراز متن", "Text alignment"), TextAlignMode.values(), { it.title }, s2d.textAlign) { s2d.textAlign = it }
            }
        }
    }

    private fun previewCard() {
        card(AppLang.t("پیش‌نمایش", "Preview"), true) { p ->
            val img = ZoomImageView(this)
            previewImage = img
            p.addView(img, LinearLayout.LayoutParams(-1, dp(340)).apply { topMargin = dp(6) })
            val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            nav.addView(accentBtn(AppLang.t("◂ قبلی", "◂ Previous"), col(R.attr.appPrimary)) {
                if (sheetIndex > 0) { sheetIndex--; refreshPreview() }
            })
            val info = tv("", 12f)
            info.gravity = Gravity.CENTER
            previewInfo = info
            nav.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            nav.addView(accentBtn(AppLang.t("بعدی ▸", "Next ▸"), col(R.attr.appPrimary)) {
                if (sheetIndex < sheetTotal - 1) { sheetIndex++; refreshPreview() }
            })
            p.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            p.addView(tv(AppLang.t("با دو انگشت زوم کنید، با یک انگشت جابه‌جا کنید، دو بار لمس = اندازهٔ اولیه", "Zoom with two fingers, move with one finger, double tap = original size"), 10.5f, true))
            val ink = tv("", 11.5f, true)
            previewInk = ink
            p.addView(ink, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
    }

    private fun buildFormUi(p: LinearLayout) {
        val tpl = FormTemplates.byId(s2d.formTemplate)
        spin(p, AppLang.t("قالب آماده", "Ready-made template"), FormTemplates.all.toTypedArray(), { it.title }, tpl) { s2d.formTemplate = it.id; previewKey = ""; showKind() }
        for (f in tpl.fields) {
            edit(p, f.label, s2d.formValues[f.key] ?: f.def, f.multiline) { s2d.formValues[f.key] = it; previewKey = "" }
        }
        seek(p, AppLang.t("تعداد برگه با شماره‌گذاری خودکار", "Number of sheets with automatic numbering"), 1, 200, s2d.formCopies, "") { s2d.formCopies = it; previewKey = "" }
        edit(p, AppLang.t("شمارهٔ شروع", "Start number"), s2d.formStart.toString(), false) { t -> t.trim().toLongOrNull()?.let { s2d.formStart = it; previewKey = "" } }
        seek(p, AppLang.t("گام افزایش شماره", "Number step"), 1, 20, s2d.formStep, "") { s2d.formStep = it; previewKey = "" }
        seek(p, AppLang.t("تعداد ارقام شماره (با صفر پر می‌شود؛ ۰ = بدون)", "Number of digits (zero-padded; 0 = none)"), 0, 8, s2d.formDigits, "") { s2d.formDigits = it; previewKey = "" }
        note(p, AppLang.t("در متن‌ها می‌توانید {n} (شمارهٔ سریال) و {shamsi} (تاریخ امروز) بنویسید. بلیط، کارت و برچسب روی هر برگه چند عدد دارند و شماره‌ها در همهٔ خانه‌ها و برگه‌ها پشت‌سرهم ادامه پیدا می‌کنند.", "In the texts you can write {n} (serial number) and {shamsi} (today's date). Tickets, cards and labels have several items per sheet, and the numbers continue one after another in all cells and sheets."))
    }

    private fun pageWh(s: PrintSettings): FloatArray = floatArrayOf(s.paperWmm() * 72f / 25.4f, s.paperHmm() * 72f / 25.4f)

    private fun makeSource(s: PrintSettings): PageSource = when (source2d) {
        Source2D.PDF -> PdfSource(this, pdfUri ?: throw IllegalStateException(AppLang.t("ابتدا یک فایل PDF انتخاب کنید", "First choose a PDF file")))
        Source2D.IMAGE -> {
            if (imageUris.isEmpty()) throw IllegalStateException(AppLang.t("ابتدا عکس انتخاب کنید", "First choose a photo"))
            ImageSource(this, imageUris)
        }
        Source2D.TEXT -> {
            if (textValue.isBlank()) throw IllegalStateException(AppLang.t("متنی برای چاپ وارد نشده است", "No text has been entered to print"))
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
        Source2D.WEB -> throw IllegalStateException(AppLang.t("برای صفحهٔ وب پیش‌نمایش و ذخیرهٔ PDF وجود ندارد؛ با دکمهٔ «چاپ» مستقیم چاپ کنید.", "There is no preview or PDF saving for a web page; print directly with the “Print” button."))
    }

    private fun jobTitle(): String = when (kind) {
        PrintKind.D1 -> AppLang.t("برچسب‌های ${lbl.kind.title}", "${lbl.kind.title} labels")
        PrintKind.D3 -> mesh?.name ?: AppLang.t("مدل سه‌بعدی", "3D model")
        PrintKind.LASER -> AppLang.t("کار لیزری (${sl.source.name})", "Laser job (${sl.source.name})")
        PrintKind.D2 -> when (source2d) {
            Source2D.PDF -> pdfUri?.let { FontManager.queryDisplayName(this, it) } ?: "PDF"
            Source2D.IMAGE -> if (imageUris.size == 1) AppLang.t("عکس", "Photo") else AppLang.t("${imageUris.size} عکس", "${imageUris.size} photos")
            Source2D.TEXT -> AppLang.t("متن", "Text")
            Source2D.CODE -> AppLang.t("کد ${s2d.code2dKind}", "${s2d.code2dKind} code")
            Source2D.TEST -> AppLang.t("صفحهٔ تست چاپگر", "Printer test page")
            Source2D.FORM -> FormTemplates.byId(s2d.formTemplate).title
            Source2D.WEB -> AppLang.t("صفحهٔ وب", "Web page")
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
            PrintKind.LASER -> laserPreview()
        }
    }

    private fun preview2D() {
        if (previewImage == null) return
        val s = s2d.copy()
        val my = ++gen
        val idx = sheetIndex
        val key = "$source2d|$pdfUri|${imageUris.joinToString()}|${textValue.hashCode()}|$textFont|${s.code2dText}|${s.code2dKind}|${s.code2dSizeMm}|${s.paper}|${s.customWmm}|${s.customHmm}|${s.formTemplate}|${s.formValues}|${s.formCopies}|${s.formStart}|${s.formStep}|${s.formDigits}|${s.webUrl}|${s.textSizePt}|${s.textLineSpacing}|${s.textDir}|${s.textAlign}|${s.persianDigits}"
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
                    inkText = AppLang.t("پوشش تقریبی جوهر این برگه — C ${pc(ink[0])}٪ · M ${pc(ink[1])}٪ · Y ${pc(ink[2])}٪ · K ${pc(ink[3])}٪", "Approximate ink coverage of this sheet — C ${pc(ink[0])}% · M ${pc(ink[1])}% · Y ${pc(ink[2])}% · K ${pc(ink[3])}%")
                    if (s.inkCostFullPage > 0f) {
                        val avg = (ink[0] + ink[1] + ink[2] + ink[3]) / 4f
                        inkText += AppLang.t("\nهزینهٔ تخمینی همین برگه: ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage)} · کل ($count برگه، با فرض مشابه): ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage * count)}", "\nEstimated cost of this sheet: ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage)} · total ($count sheets, assuming similar): ${String.format(Locale.US, "%.2f", avg * s.inkCostFullPage * count)}")
                    }
                    inkText += "\n" + (if (s.passThroughEligible() && source2d == Source2D.PDF) AppLang.t("حالت چاپ: PDF برداری (در صورت هم‌اندازه بودن صفحه‌ها با کاغذ)", "Print mode: vector PDF (if the pages match the paper size)") else AppLang.t("حالت چاپ: تصویری (${s.quality.dpi} dpi)", "Print mode: image (${s.quality.dpi} dpi)"))
                }
            } catch (e: Throwable) {
                err = e.message ?: AppLang.t("پیش‌نمایش ساخته نشد", "The preview couldn't be created")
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
                previewInfo?.text = if (e != null) e else AppLang.t("برگهٔ ${sheetIndex + 1} از $c", "Sheet ${sheetIndex + 1} of $c")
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
                previewInfo?.text = if (e != null) "⚠ $e" else AppLang.t("برگهٔ ${sheetIndex + 1} از $c", "Sheet ${sheetIndex + 1} of $c")
            }
        }
    }

    // =============================================================================
    //  چاپ تک‌بعدی (بارکد و برچسب)
    // =============================================================================

    private fun build1D() {
        card(AppLang.t("۱) داده و نوع بارکد", "1) Data and barcode type"), true) { p ->
            val kinds = CodeKind.values().filter { !it.is2D }.toTypedArray()
            spin(p, AppLang.t("نوع بارکد", "Barcode type"), kinds, { it.title }, if (lbl.kind.is2D) CodeKind.CODE_128 else lbl.kind) { lbl.kind = it }
            note(p, AppLang.t("الگوی داده: ${lbl.kind.hint}", "Data pattern: ${lbl.kind.hint}"))
            sw(p, AppLang.t("تولید ردیفی (سریال)", "Sequential generation (serial)"), lbl.serial) { lbl.serial = it }
            edit(p, AppLang.t("متن برچسب‌ها (هر خط یک برچسب) — وقتی سریال خاموش است", "Label texts (one label per line) — when serial is off"), lbl.data, true) { lbl.data = it }
            edit(p, AppLang.t("پیشوند سریال", "Serial prefix"), lbl.prefix, false) { lbl.prefix = it }
            edit(p, AppLang.t("پسوند سریال", "Serial suffix"), lbl.suffix, false) { lbl.suffix = it }
            // عدد صحیح بلند؛ Float شماره‌های بزرگ (مثل بارکد ۱۳ رقمی) را خراب می‌کرد
            edit(p, AppLang.t("شمارهٔ شروع", "Start number"), lbl.serialStart.toString(), false) { t -> t.trim().toLongOrNull()?.let { lbl.serialStart = it } }
            seek(p, AppLang.t("تعداد برچسب سریال", "Number of serial labels"), 1, 500, lbl.serialCount, "") { lbl.serialCount = it }
            seek(p, AppLang.t("گام افزایش", "Step"), 1, 100, lbl.serialStep, "") { lbl.serialStep = it }
            seek(p, AppLang.t("تعداد ارقام (با صفر پر می‌شود؛ ۰ = بدون)", "Number of digits (zero-padded; 0 = none)"), 0, 16, lbl.serialDigits, "") { lbl.serialDigits = it }
            seek(p, AppLang.t("تعداد نسخه از هر برچسب", "Copies of each label"), 1, 50, lbl.copies, "") { lbl.copies = it }
            edit(p, AppLang.t("عنوان بالای برچسب (اختیاری، مثلاً نام کالا)", "Title above the label (optional, for example product name)"), lbl.caption, false) { lbl.caption = it }
            btn(p, AppLang.t("حکاکی لیزری این بارکد / برچسب", "Laser-engrave this barcode / label")) { laserFromLabels() }
        }
        previewCard()
        card(AppLang.t("۲) اندازه و چیدمان برچسب", "2) Label size and layout"), true) { p ->
            btn(p, AppLang.t("قالب: برچسب ۶۲×۲۹ (رول)", "Template: label 62×29 (roll)")) { lbl.mode = LabelMode.PER_PAGE; lbl.labelWmm = 62f; lbl.labelHmm = 29f; changed(); showKind() }
            btn(p, AppLang.t("قالب: برچسب ارسال ۱۰۰×۱۵۰", "Template: shipping label 100×150")) { lbl.mode = LabelMode.PER_PAGE; lbl.labelWmm = 100f; lbl.labelHmm = 150f; changed(); showKind() }
            btn(p, AppLang.t("قالب: A4 برچسبی ۳×۸ (۶۴×۳۳)", "Template: A4 label sheet 3×8 (64×33)")) {
                lbl.mode = LabelMode.SHEET; lbl.paper = PaperSize.A4; lbl.cols = 3; lbl.rows = 8
                lbl.labelWmm = 64f; lbl.labelHmm = 33f; lbl.gapXmm = 2.5f; lbl.gapYmm = 0f
                lbl.sheetMarginLeftMm = 8f; lbl.sheetMarginTopMm = 15f; changed(); showKind()
            }
            spin(p, AppLang.t("نحوهٔ چاپ", "Print method"), LabelMode.values(), { it.title }, lbl.mode) { lbl.mode = it; sheetIndex = 0 }
            num(p, AppLang.t("عرض برچسب (mm)", "Label width (mm)"), lbl.labelWmm) { lbl.labelWmm = it }
            num(p, AppLang.t("ارتفاع برچسب (mm)", "Label height (mm)"), lbl.labelHmm) { lbl.labelHmm = it }
            spin(p, AppLang.t("کاغذ (حالت برگه‌ای)", "Paper (sheet mode)"), PaperSize.values().filter { it != PaperSize.CUSTOM }.toTypedArray(), { it.title }, lbl.paper) { lbl.paper = it }
            seek(p, AppLang.t("تعداد ستون (برگه‌ای)", "Number of columns (sheet)"), 1, 12, lbl.cols, "") { lbl.cols = it }
            seek(p, AppLang.t("تعداد ردیف (برگه‌ای)", "Number of rows (sheet)"), 1, 30, lbl.rows, "") { lbl.rows = it }
            seek(p, AppLang.t("خانه‌های استفاده‌شدهٔ برگهٔ اول (رد شوند)", "Used cells on the first sheet (skip)"), 0, (lbl.cols * lbl.rows - 1).coerceAtLeast(1), lbl.skipCells, "") { lbl.skipCells = it }
            seekF(p, AppLang.t("فاصلهٔ افقی", "Horizontal gap"), 0f, 20f, 0.5f, lbl.gapXmm, "mm") { lbl.gapXmm = it }
            seekF(p, AppLang.t("فاصلهٔ عمودی", "Vertical gap"), 0f, 20f, 0.5f, lbl.gapYmm, "mm") { lbl.gapYmm = it }
            seek(p, AppLang.t("حاشیهٔ بالای برگه", "Sheet top margin"), 0, 40, lbl.sheetMarginTopMm.toInt(), "mm") { lbl.sheetMarginTopMm = it.toFloat() }
            seek(p, AppLang.t("حاشیهٔ چپ برگه", "Sheet left margin"), 0, 40, lbl.sheetMarginLeftMm.toInt(), "mm") { lbl.sheetMarginLeftMm = it.toFloat() }
        }
        card(AppLang.t("۳) ظاهر بارکد", "3) Barcode look"), false) { p ->
            sw(p, AppLang.t("نمایش متن زیر بارکد", "Show text under the barcode"), lbl.showText) { lbl.showText = it }
            seek(p, AppLang.t("اندازهٔ متن", "Text size"), 5, 24, lbl.textSizePt.toInt(), "pt") { lbl.textSizePt = it.toFloat() }
            seek(p, AppLang.t("ارتفاع میله‌ها", "Bar height"), 20, 100, lbl.barHeightPct, AppLang.t("٪", "%")) { lbl.barHeightPct = it }
            seek(p, AppLang.t("حاشیهٔ خالی دو طرف (ماژول)", "Quiet zone on both sides (modules)"), 0, 12, lbl.quietModules, "") { lbl.quietModules = it }
            sw(p, AppLang.t("کادر دور برچسب", "Border around the label"), lbl.border) { lbl.border = it }
            sw(p, AppLang.t("چرخش ۹۰ درجه", "Rotate 90 degrees"), lbl.rotate90) { lbl.rotate90 = it }
            spin(p, AppLang.t("حالت رنگ چاپگر", "Printer color mode"), arrayOf(ColorMode.BW, ColorMode.COLOR), { it.title }, lbl.colorMode) { lbl.colorMode = it }
        }
    }

    // =============================================================================
    //  چاپ سه‌بعدی
    // =============================================================================

    private fun build3D() {
        card(AppLang.t("۱) مدل سه‌بعدی", "1) 3D model"), true) { p ->
            btn(p, AppLang.t("انتخاب فایل مدل (STL / OBJ)", "Choose a model file (STL / OBJ)")) { pickModel.launch(arrayOf("*/*")) }
            modelInfo = tv("", 12f, true)
            p.addView(modelInfo)
            val mv = MeshView(this)
            meshView = mv
            p.addView(mv, LinearLayout.LayoutParams(-1, dp(300)).apply { topMargin = dp(8) })
            seek(p, AppLang.t("مقیاس", "Scale"), 5, 400, s3d.scalePct, AppLang.t("٪", "%")) { s3d.scalePct = it }
            spin(p, AppLang.t("چرخش حول محور Z", "Rotation around the Z axis"), arrayOf(0, 90, 180, 270), { AppLang.t("$it درجه", "$it degrees") }, ((s3d.rotateZ % 360) + 360) % 360) { s3d.rotateZ = it }
            note(p, AppLang.t("مدل باید روی صفحه قرار بگیرد؛ اسلایسر لایه‌بندی نهایی را انجام می‌دهد. این بخش پروفایل، تخمین و ارسال را فراهم می‌کند.", "The model must sit on the bed; the slicer does the final layering. This section provides profile, estimate and sending."))
        }
        card(AppLang.t("۲) تخمین زمان، مصرف و هزینه", "2) Time, usage and cost estimate"), true) { p ->
            estimateText = tv("", 12.5f)
            p.addView(estimateText)
        }
        card(AppLang.t("۳) کیفیت و ماده", "3) Quality and material"), true) { p ->
            spin(p, AppLang.t("پریست کیفیت", "Quality preset"), Quality3D.values(), { it.title }, Quality3D.STANDARD) { s3d.applyQuality(it); changed(); showKind() }
            spin(p, AppLang.t("جنس فیلامنت (دما و فن را خودکار تنظیم می‌کند)", "Filament type (sets temperature and fan automatically)"), Material3D.values(), { it.title }, s3d.material) { s3d.material = it; s3d.applyMaterialDefaults(); changed(); showKind() }
            seekF(p, AppLang.t("ارتفاع لایه", "Layer height"), 0.04f, 0.6f, 0.02f, s3d.layerHeight, "mm") { s3d.layerHeight = it }
            seekF(p, AppLang.t("ارتفاع لایهٔ اول", "First layer height"), 0.1f, 0.5f, 0.02f, s3d.firstLayerHeight, "mm") { s3d.firstLayerHeight = it }
            seekF(p, AppLang.t("قطر نازل", "Nozzle diameter"), 0.2f, 1.2f, 0.1f, s3d.nozzle, "mm") { s3d.nozzle = it }
        }
        card(AppLang.t("۴) دیواره و پرکننده", "4) Walls and infill"), false) { p ->
            seek(p, AppLang.t("تعداد دیواره", "Number of walls"), 1, 10, s3d.walls, "") { s3d.walls = it }
            seek(p, AppLang.t("لایه‌های بالا", "Top layers"), 0, 15, s3d.topLayers, "") { s3d.topLayers = it }
            seek(p, AppLang.t("لایه‌های پایین", "Bottom layers"), 0, 15, s3d.bottomLayers, "") { s3d.bottomLayers = it }
            seek(p, AppLang.t("درصد پرکننده", "Infill percent"), 0, 100, s3d.infillPct, AppLang.t("٪", "%")) { s3d.infillPct = it }
            spin(p, AppLang.t("الگوی پرکننده", "Infill pattern"), InfillPattern.values(), { it.title }, s3d.infillPattern) { s3d.infillPattern = it }
        }
        card(AppLang.t("۵) سرعت و دما", "5) Speed and temperature"), false) { p ->
            seek(p, AppLang.t("سرعت چاپ", "Print speed"), 10, 300, s3d.printSpeed, "mm/s") { s3d.printSpeed = it }
            seek(p, AppLang.t("سرعت لایهٔ اول", "First layer speed"), 5, 100, s3d.firstLayerSpeed, "mm/s") { s3d.firstLayerSpeed = it }
            seek(p, AppLang.t("سرعت حرکت بدون چاپ", "Travel speed"), 50, 400, s3d.travelSpeed, "mm/s") { s3d.travelSpeed = it }
            seek(p, AppLang.t("دمای نازل", "Nozzle temperature"), 160, 320, s3d.nozzleTemp, "°C") { s3d.nozzleTemp = it }
            seek(p, AppLang.t("دمای صفحه", "Bed temperature"), 0, 120, s3d.bedTemp, "°C") { s3d.bedTemp = it }
            seek(p, AppLang.t("سرعت فن", "Fan speed"), 0, 100, s3d.fanPct, AppLang.t("٪", "%")) { s3d.fanPct = it }
        }
        card(AppLang.t("۶) پس‌کشی و پیشرفته", "6) Retraction and advanced"), false) { p ->
            seekF(p, AppLang.t("فاصلهٔ پس‌کشی", "Retraction distance"), 0f, 8f, 0.2f, s3d.retractionMm, "mm") { s3d.retractionMm = it }
            seek(p, AppLang.t("سرعت پس‌کشی", "Retraction speed"), 10, 100, s3d.retractionSpeed, "mm/s") { s3d.retractionSpeed = it }
            sw(p, AppLang.t("بالا بردن نازل هنگام حرکت (Z-hop)", "Lift the nozzle when moving (Z-hop)"), s3d.zHop) { s3d.zHop = it }
            sw(p, AppLang.t("اتوکشی سطح بالا (Ironing)", "Top surface ironing"), s3d.ironing) { s3d.ironing = it }
        }
        card(AppLang.t("۷) ساپورت و چسبندگی", "7) Support and adhesion"), false) { p ->
            spin(p, AppLang.t("ساپورت", "Support"), SupportMode.values(), { it.title }, s3d.support) { s3d.support = it }
            seek(p, AppLang.t("زاویهٔ ساپورت", "Support angle"), 20, 80, s3d.supportAngle, "°") { s3d.supportAngle = it }
            spin(p, AppLang.t("چسبندگی به صفحه", "Bed adhesion"), AdhesionMode.values(), { it.title }, s3d.adhesion) { s3d.adhesion = it }
            seekF(p, AppLang.t("عرض لبه (Brim)", "Brim width"), 1f, 15f, 0.5f, s3d.brimMm, "mm") { s3d.brimMm = it }
        }
        card(AppLang.t("۸) چاپگر و فیلامنت", "8) Printer and filament"), false) { p ->
            edit(p, AppLang.t("نام چاپگر", "Printer name"), s3d.printerName, false) { s3d.printerName = it }
            seek(p, AppLang.t("صفحهٔ چاپ X", "Print bed X"), 50, 600, s3d.bedX, "mm") { s3d.bedX = it }
            seek(p, AppLang.t("صفحهٔ چاپ Y", "Print bed Y"), 50, 600, s3d.bedY, "mm") { s3d.bedY = it }
            seek(p, AppLang.t("ارتفاع چاپ Z", "Print height Z"), 50, 700, s3d.bedZ, "mm") { s3d.bedZ = it }
            spin(p, AppLang.t("قطر فیلامنت", "Filament diameter"), arrayOf(1.75f, 2.85f), { "$it mm" }, s3d.filamentDiameter) { s3d.filamentDiameter = it }
            num(p, AppLang.t("قیمت هر کیلو فیلامنت", "Filament price per kg"), s3d.pricePerKg) { s3d.pricePerKg = it }
        }
        card(AppLang.t("۹) ارسال مستقیم به OctoPrint (اختیاری)", "9) Send directly to OctoPrint (optional)"), false) { p ->
            edit(p, AppLang.t("نشانی (مثلاً http://192.168.1.50)", "Address (for example http://192.168.1.50)"), s3d.octoUrl, false) { s3d.octoUrl = it }
            edit(p, AppLang.t("کلید API", "API key"), s3d.octoKey, false) { s3d.octoKey = it }
            sw(p, AppLang.t("بعد از ارسال، چاپ را شروع کن", "Start printing after sending"), s3d.octoStartPrint) { s3d.octoStartPrint = it }
            btn(p, AppLang.t("نمایش وضعیت و کنترل چاپ (پیشرفت، دما، توقف، لغو)", "Show status and print control (progress, temperature, pause, cancel)")) { OctoMonitor.show(this, s3d.octoUrl, s3d.octoKey, sliceResult) }
        }
        card(AppLang.t("۱۰) تعمیر مش و اسلایسر داخلی (ساخت G-code)", "10) Mesh repair and built-in slicer (G-code generation)"), true) { p ->
            note(p, AppLang.t("اسلایسر داخلی: دیواره، پرکننده، سقف و کف جامد، دورخط/لبه، ساپورت ساده، پس‌کشی و Z-hop را می‌سازد و پیش‌نمایش لایه‌به‌لایه می‌دهد. اگر مدل سوراخ دارد اول «تعمیر مش» را بزنید. برای استفاده از ساپورت، در بخش ۷ آن را روشن کنید.", "The built-in slicer creates walls, infill, solid top and bottom, outline/brim, simple support, retraction and Z-hop, and gives a layer-by-layer preview. If the model has holes, tap “Repair mesh” first. To use support, turn it on in section 7."))
            btn(p, AppLang.t("بررسی سلامت مش", "Check mesh health")) { analyzeMesh() }
            btn(p, AppLang.t("تعمیر خودکار مش (سوراخ، جهت وجه‌ها، مثلث خراب)", "Auto-repair mesh (holes, face direction, broken triangles)")) { repairMesh() }
            btn(p, AppLang.t("چرخاندن خودکار مدل برای کمترین ساپورت", "Auto-rotate the model for the least support")) { autoOrientMesh() }
            btn(p, AppLang.t("برش لایه‌ای لیزری از این مدل (ورق + G-code)", "Laser layer cut from this model (sheet + G-code)")) { laserFromModel() }
            seek(p, AppLang.t("جریان فیلامنت (Flow)", "Filament flow"), 80, 120, s3d.flowPct, AppLang.t("٪", "%")) { s3d.flowPct = it }
            edit(p, AppLang.t("G-code شروع (متغیرها: {bed} {nozzle} {nozzle_first} {bedX} {bedY})", "Start G-code (variables: {bed} {nozzle} {nozzle_first} {bedX} {bedY})"), s3d.startGcode, true) { s3d.startGcode = it }
            edit(p, AppLang.t("G-code پایان", "End G-code"), s3d.endGcode, true) { s3d.endGcode = it }
            btn(p, AppLang.t("برش و ساخت G-code", "Slice and build G-code")) { startSlice() }
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            sliceBox = box
            p.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            sliceResult?.let { renderSliceResult(it) }
        }
        mesh?.let { applyMeshToUi() }
    }

    private fun autoOrientMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, AppLang.t("در حال ارزیابی جهت‌ها…", "Evaluating orientations…"), Toast.LENGTH_SHORT).show()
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
                    AlertDialog.Builder(this).setTitle(AppLang.t("جهت‌یابی خودکار", "Auto-orientation")).setMessage(r.text).setPositiveButton(AppLang.t("باشه", "OK"), null).showPersian()
                }
            } catch (e: Throwable) {
                PrintLog.e(this, "autoOrient", e)
                handler.post { Toast.makeText(this, e.message ?: AppLang.t("جهت‌یابی ناموفق بود", "Auto-orientation failed"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun analyzeMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, AppLang.t("در حال بررسی مش…", "Checking the mesh…"), Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val r = MeshRepair.analyze(m)
                handler.post {
                    val b = AlertDialog.Builder(this).setTitle(AppLang.t("سلامت مش", "Mesh health")).setMessage(r.describe()).setNegativeButton(AppLang.t("بستن", "Close"), null)
                    if (!r.watertight) b.setPositiveButton(AppLang.t("تعمیر خودکار", "Auto-repair")) { _, _ -> repairMesh() }
                    b.showPersian()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: AppLang.t("بررسی ناموفق بود", "The check failed"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun repairMesh() {
        val m = mesh
        if (m == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, AppLang.t("در حال تعمیر مش…", "Repairing the mesh…"), Toast.LENGTH_SHORT).show()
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
                        .setTitle(AppLang.t("نتیجهٔ تعمیر", "Repair result"))
                        .setMessage(res.log.joinToString("\n") { "• $it" } + "\n\n" + res.after.describe())
                        .setPositiveButton(AppLang.t("باشه", "OK"), null)
                        .showPersian()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: AppLang.t("تعمیر ناموفق بود", "The repair failed"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun startSlice() {
        val m = mesh
        if (m == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        val st = s3d.copy()
        sliceCancel = false
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        val msg = tv(AppLang.t("آماده‌سازی…", "Preparing…"), 13f)
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            addView(msg)
            addView(bar)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("برش مدل", "Slice the model"))
            .setView(holder)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> sliceCancel = true }
            .showPersian()
        val dir = getExternalFilesDir(null) ?: filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = m.name.substringBeforeLast('.').ifBlank { "model" }
        val file = File(dir, "${base}_$stamp.gcode")
        executor.execute {
            try {
                val r = Slicer3D.slice(m, st, file, { k, n, label ->
                    if (k % 3 == 0 || k == n - 1) handler.post {
                        msg.text = AppLang.t("$label: ${k + 1} از $n", "$label: ${k + 1} of $n")
                        bar.max = n
                        bar.progress = k
                    }
                }, { sliceCancel })
                handler.post {
                    dlg.dismiss()
                    sliceResult = r
                    renderSliceResult(r)
                    PrintStore.addHistory(this, jobTitle(), PrintKind.D3, AppLang.t("G-code · ${r.layers} لایه", "G-code · ${r.layers} layers"))
                }
            } catch (c: SliceCancelled) {
                try { file.delete() } catch (_: Exception) {}
                handler.post { dlg.dismiss(); Toast.makeText(this, AppLang.t("برش لغو شد", "Slicing was canceled"), Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                PrintLog.e(this, "slice", e)
                handler.post {
                    dlg.dismiss()
                    Toast.makeText(this, AppLang.t("برش ناموفق بود: ${e.message ?: e.javaClass.simpleName}", "Slicing failed: ${e.message ?: e.javaClass.simpleName}"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun renderSliceResult(r: SliceResult?) {
        val box = sliceBox ?: return
        box.removeAllViews()
        if (r == null) return
        val sb = StringBuilder()
        sb.append(AppLang.t("✔ ${r.layers} لایه · زمان تقریبی ${Estimator3D.formatDuration(r.seconds)}\n", "✔ ${r.layers} layers · approximate time ${Estimator3D.formatDuration(r.seconds)}\n"))
        sb.append(AppLang.t("فیلامنت: ${String.format(Locale.US, "%.2f", r.filamentMm / 1000.0)} متر ≈ ${fmt(r.grams)} گرم\n", "Filament: ${String.format(Locale.US, "%.2f", r.filamentMm / 1000.0)} m ≈ ${fmt(r.grams)} g\n"))
        sb.append(AppLang.t("فایل: ${r.file.absolutePath}", "File: ${r.file.absolutePath}"))
        for (w in r.warnings) sb.append("\n⚠ ").append(w)
        box.addView(tv(sb.toString(), 12f))
        val view = GcodePreviewView(this)
        view.setData(r.preview, r.bedX, r.bedY)
        box.addView(view, LinearLayout.LayoutParams(-1, dp(320)).apply { topMargin = dp(8) })
        val zt = tv("", 11.5f, true)
        val seek = SeekBar(this)
        seek.max = Math.max(0, view.layerCount() - 1)
        seek.progress = seek.max
        fun label(i: Int) { zt.text = AppLang.t("ارتفاع ${String.format(Locale.US, "%.2f", view.layerZ(i))} mm — لایهٔ نمایشی ${i + 1} از ${view.layerCount()}", "Height ${String.format(Locale.US, "%.2f", view.layerZ(i))} mm — preview layer ${i + 1} of ${view.layerCount()}") }
        label(seek.progress)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) { view.setLayer(pr); label(pr) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(zt)
        box.addView(seek)
        box.addView(tv(AppLang.t("رنگ‌ها: نارنجی دیوارهٔ بیرونی · زرد دیوارهٔ داخلی · آبی پرکنندهٔ جامد (سقف/کف) · سبز پرکنندهٔ کم‌تراکم · بنفش دورخط/لبه · خاکستری ساپورت", "Colors: orange outer wall · yellow inner wall · blue solid infill (top/bottom) · green sparse infill · purple outline/brim · gray support"), 10.5f, true))
        box.addView(tv(AppLang.t("نمودار مصرف تجمعی فیلامنت بر حسب زمان چاپ", "Cumulative filament usage chart versus print time"), 11.5f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val chart = MiniChartView(this)
        chart.setData(r.layerSeconds, r.layerFilamentMm)
        box.addView(chart, LinearLayout.LayoutParams(-1, dp(150)))
        btn(box, AppLang.t("اشتراک فایل G-code", "Share the G-code file")) { shareFile(r.file, "text/plain") }
        btn(box, AppLang.t("ارسال G-code به OctoPrint", "Send G-code to OctoPrint")) {
            val send = {
                executor.execute {
                    val err = OctoPrintClient.upload(s3d.octoUrl, s3d.octoKey, r.file, s3d.octoStartPrint)
                    handler.post { Toast.makeText(this, err ?: AppLang.t("✔ G-code به OctoPrint ارسال شد", "✔ G-code was sent to OctoPrint"), Toast.LENGTH_LONG).show() }
                }
            }
            if (!s3d.octoStartPrint) send()
            else AlertDialog.Builder(this)
                .setTitle(AppLang.t("چاپ همین حالا شروع می‌شود", "Printing will start now"))
                .setMessage((listOf(AppLang.t("صفحهٔ چاپگر خالی و آماده است؟", "Is the printer bed clear and ready?")) + r.warnings.map { "⚠ $it" }).joinToString("\n\n"))
                .setPositiveButton(AppLang.t("ارسال و شروع", "Send and start")) { _, _ -> send() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }
    }

    private fun loadModel(u: Uri) {
        lastModelUri = u
        modelInfo?.text = AppLang.t("در حال خواندن مدل…", "Reading the model…")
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
        modelInfo?.text = AppLang.t("${m.name}\n${st.triangles} مثلث · ابعاد ${fmt(st.sizeX)}×${fmt(st.sizeY)}×${fmt(st.sizeZ)} mm · حجم ${fmt(st.volumeMm3 / 1000.0)} cm³", "${m.name}\n${st.triangles} triangles · size ${fmt(st.sizeX)}×${fmt(st.sizeY)}×${fmt(st.sizeZ)} mm · volume ${fmt(st.volumeMm3 / 1000.0)} cm³")
        update3D()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun update3D() {
        meshView?.setBed(s3d.bedX, s3d.bedY)
        meshView?.setTransform(s3d.scalePct, s3d.rotateZ)
        val et = estimateText ?: return
        val st = stats
        if (st == null) {
            et.text = AppLang.t("ابتدا یک مدل انتخاب کنید.", "First choose a model.")
            return
        }
        val e = Estimator3D.estimate(st, s3d)
        val sb = StringBuilder()
        sb.append(AppLang.t("ابعاد نهایی: ${fmt(e.sizeX)}×${fmt(e.sizeY)}×${fmt(e.sizeZ)} mm  ${if (e.fitsBed) "✔ جا می‌شود" else "✘ جا نمی‌شود"}\n", "Final size: ${fmt(e.sizeX)}×${fmt(e.sizeY)}×${fmt(e.sizeZ)} mm  ${if (e.fitsBed) "✔ fits" else "✘ doesn't fit"}\n"))
        sb.append(AppLang.t("تعداد لایه: ${e.layers}\n", "Layers: ${e.layers}\n"))
        sb.append(AppLang.t("زمان تقریبی: ${Estimator3D.formatDuration(e.seconds)}\n", "Approximate time: ${Estimator3D.formatDuration(e.seconds)}\n"))
        sb.append(AppLang.t("مصرف فیلامنت: ${fmt(e.grams)} گرم (${String.format(Locale.US, "%.1f", e.meters)} متر)\n", "Filament usage: ${fmt(e.grams)} g (${String.format(Locale.US, "%.1f", e.meters)} m)\n"))
        sb.append(AppLang.t("هزینهٔ ماده: ${String.format(Locale.US, "%.2f", e.cost)}", "Material cost: ${String.format(Locale.US, "%.2f", e.cost)}"))
        for (w in e.warnings) sb.append("\n⚠ ").append(w)
        sb.append(AppLang.t("\n(تخمین ساده است؛ عدد دقیق را اسلایسر می‌دهد.)", "\n(This is a simple estimate; the slicer gives the exact number.)"))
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
            startActivity(Intent.createChooser(i, AppLang.t("اشتراک‌گذاری", "Share")))
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("اشتراک‌گذاری ممکن نشد", "Sharing wasn't possible"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun send3D() {
        if (mesh == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ارسال برای چاپ سه‌بعدی", "Send to 3D printing"))
            .setItems(arrayOf(AppLang.t("ارسال مستقیم به OctoPrint", "Send directly to OctoPrint"), AppLang.t("اشتراک STL آماده (به اسلایسر / برنامهٔ چاپگر)", "Share the ready STL (to a slicer / printer app)"), AppLang.t("ذخیره و اشتراک پروفایل اسلایسر (.ini)", "Save and share the slicer profile (.ini)"))) { _, w ->
                when (w) {
                    0 -> executor.execute {
                        val f = try { exportStlFile() } catch (e: Exception) { null }
                        val err = if (f == null) AppLang.t("ساخت فایل STL ناموفق بود", "Creating the STL file failed") else OctoPrintClient.upload(s3d.octoUrl, s3d.octoKey, f, s3d.octoStartPrint)
                        handler.post {
                            Toast.makeText(this, err ?: if (s3d.octoStartPrint) AppLang.t("✔ فایل STL ارسال شد. STL باید اول اسلایس شود؛ چاپ خودکار شروع نمی‌شود.", "✔ STL sent. It has to be sliced first; printing does not start by itself.") else AppLang.t("✔ با موفقیت به OctoPrint ارسال شد", "✔ Sent to OctoPrint successfully"), Toast.LENGTH_LONG).show()
                            if (err == null) PrintStore.addHistory(this, jobTitle(), PrintKind.D3, "OctoPrint · ${s3d.material.title}")
                        }
                    }
                    1 -> executor.execute {
                        val f = try { exportStlFile() } catch (e: Exception) { null }
                        handler.post {
                            if (f != null) { shareFile(f, "application/octet-stream"); PrintStore.addHistory(this, jobTitle(), PrintKind.D3, AppLang.t("اشتراک STL", "Share STL")) }
                            else Toast.makeText(this, AppLang.t("ساخت فایل STL ناموفق بود", "Creating the STL file failed"), Toast.LENGTH_SHORT).show()
                        }
                    }
                    else -> saveProfile()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun saveProfile() {
        try {
            val dir = getExternalFilesDir(null) ?: filesDir
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(dir, "print_profile_$stamp.ini")
            f.writeText(SlicerProfile.toIni(s3d))
            Toast.makeText(this, AppLang.t("پروفایل ذخیره شد:\n${f.absolutePath}", "Profile saved:\n${f.absolutePath}"), Toast.LENGTH_LONG).show()
            shareFile(f, "text/plain")
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("ذخیرهٔ پروفایل ناموفق بود", "Saving the profile failed"), Toast.LENGTH_SHORT).show()
        }
    }

    // =============================================================================
    //  چاپ و ذخیرهٔ PDF
    // =============================================================================

    private fun doPrint() {
        when (kind) {
            PrintKind.D3 -> send3D()
            PrintKind.LASER -> laserSend()
            PrintKind.D1 -> PrintHelper.printLabels(this, lbl.copy(), jobTitle())
            PrintKind.D2 -> {
                saveLastJob()
                if (source2d == Source2D.WEB) {
                    PrintHelper.printWeb(this, s2d.webUrl, s2d.copy(), AppLang.t("صفحهٔ وب", "Web page"))
                    return
                }
                try {
                    val s = s2d.copy()
                    val src = makeSource(s)
                    PrintHelper.printSource(this, src, s, jobTitle(), source2d == Source2D.IMAGE, { makeSource(s) })
                } catch (e: Exception) {
                    Toast.makeText(this, e.message ?: AppLang.t("چاپ ممکن نشد", "Printing wasn't possible"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun askColorProfile() {
        val e = EditText(this)
        e.hint = AppLang.t("نام پروفایل رنگ (مثلاً کاغذ گلاسه)", "Color profile name (for example glossy paper)")
        AlertDialog.Builder(this).setTitle(AppLang.t("ذخیرهٔ پروفایل رنگ", "Save color profile")).setView(e)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) { ColorProfiles.save(this, n, s2d); Toast.makeText(this, AppLang.t("پروفایل رنگ ذخیره شد", "Color profile saved"), Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun pickColorProfile() {
        val names = ColorProfiles.names(this)
        if (names.isEmpty()) { Toast.makeText(this, AppLang.t("هنوز پروفایل رنگی ذخیره نشده", "No color profile has been saved yet"), Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle(AppLang.t("پروفایل رنگ", "Color profile")).setItems(names.toTypedArray()) { _, i ->
            val n = names[i]
            AlertDialog.Builder(this).setTitle(n)
                .setItems(arrayOf(AppLang.t("اعمال", "Apply"), AppLang.t("حذف", "Delete"))) { _, w ->
                    if (w == 0) { if (ColorProfiles.load(this, n, s2d)) { changed(); showKind() } }
                    else { ColorProfiles.delete(this, n) }
                }.setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
        }.setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
    }

    private fun runBatch(i: Int) {
        if (i >= batchUris.size) {
            Toast.makeText(this, if (batchUris.isEmpty()) AppLang.t("فهرست خالی است", "The list is empty") else AppLang.t("چاپ دسته‌ای تمام شد", "Batch printing finished"), Toast.LENGTH_SHORT).show()
            return
        }
        val u = batchUris[i]
        val s = s2d.copy()
        val lowered = u.toString().lowercase(Locale.US)
        val isPdf = (try { contentResolver.getType(u) } catch (_: Exception) { null } ?: "").contains("pdf") || lowered.endsWith(".pdf")
        val make: () -> PageSource = { if (isPdf) PdfSource(this, u) else ImageSource(this, listOf(u)) }
        val name = (FontManager.queryDisplayName(this, u) ?: AppLang.t("فایل ${i + 1}", "File ${i + 1}")) + " (${i + 1}/${batchUris.size})"
        val src = try { make() } catch (e: Exception) {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("«$name» باز نشد", "“$name” couldn't be opened"))
                .setMessage(e.message ?: "")
                .setPositiveButton(AppLang.t("رد شدن و ادامه", "Skip and continue")) { _, _ -> runBatch(i + 1) }
                .setNegativeButton(AppLang.t("توقف", "Stop"), null)
                .showPersian()
            return
        }
        PrintHelper.printSource(this, src, s, name, !isPdf, make) {
            if (i + 1 < batchUris.size && !isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("فایل بعدی", "Next file"))
                    .setMessage(AppLang.t("پنجرهٔ چاپ «$name» بسته شد. فایل بعدی چاپ شود؟", "The print window for “$name” was closed. Print the next file?"))
                    .setPositiveButton(AppLang.t("بله، ادامه", "Yes, continue")) { _, _ -> runBatch(i + 1) }
                    .setNegativeButton(AppLang.t("توقف", "Stop"), null)
                    .showPersian()
            }
        }
    }

    private fun askReminder() {
        val uriStr: List<String>
        val isPdf: Boolean
        if (source2d == Source2D.PDF && pdfUri != null) {
            uriStr = listOf(pdfUri.toString()); isPdf = true
        } else if (source2d == Source2D.IMAGE && imageUris.isNotEmpty()) {
            uriStr = imageUris.map { it.toString() }; isPdf = false
        } else {
            Toast.makeText(this, AppLang.t("یادآور فقط برای فایل PDF یا عکس انتخاب‌شده ممکن است", "A reminder is only possible for a chosen PDF or photo file"), Toast.LENGTH_LONG).show()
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
                val app = applicationContext
                Thread {
                    val ok = PrintReminder.schedule(app, delay, title, uriStr, isPdf)
                    val hm = String.format(Locale.US, "%02d:%02d", h, m)
                    runOnUiThread {
                        Toast.makeText(app, if (ok) AppLang.t("یادآور برای ساعت $hm تنظیم شد", "Reminder set for $hm")
                            else AppLang.t("فایل خوانده نشد؛ یادآور تنظیم نشد", "Couldn't read the file; no reminder set"), Toast.LENGTH_LONG).show()
                    }
                }.start()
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
        if (kind == PrintKind.LASER) {
            laserSave()
            return
        }
        if (kind == PrintKind.D3) {
            // پروفایل اسلایسر فقط از تنظیمات ساخته می‌شود و به مدل نیاز ندارد
            saveProfile()
            return
        }
        if (kind == PrintKind.D2 && source2d == Source2D.WEB) {
            Toast.makeText(this, AppLang.t("برای صفحهٔ وب ذخیرهٔ PDF از داخل پنجرهٔ چاپ ممکن است (ذخیره به‌عنوان PDF)", "For a web page, saving a PDF is possible from inside the print window (Save as PDF)"), Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, AppLang.t("در حال ساخت PDF…", "Creating the PDF…"), Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(this, AppLang.t("PDF ذخیره شد ($sheets برگه):\n${out.absolutePath}", "PDF saved ($sheets sheets):\n${out.absolutePath}"), Toast.LENGTH_LONG).show()
                    shareFile(out, "application/pdf")
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, AppLang.t("ذخیره ممکن نشد: ${e.message}", "Saving wasn't possible: ${e.message}"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun pickSaved(ext: String, onPick: (Uri) -> Unit) {
        val dir = getExternalFilesDir(null)
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(ext) }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            Toast.makeText(this, AppLang.t("فایلی پیدا نشد", "No file found"), Toast.LENGTH_SHORT).show()
            return
        }
        val shown = files.take(60)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("انتخاب فایل", "Choose file"))
            .setItems(shown.map { it.name }.toTypedArray()) { _, i -> onPick(Uri.fromFile(shown[i])) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    // =============================================================================
    //  برش و حکاکی لیزری (G-code برای لیزر دیود، CO2 و روترهای CNC)
    // =============================================================================

    private fun nameOf(u: Uri): String =
        (FontManager.queryDisplayName(this, u) ?: u.lastPathSegment ?: "").lowercase(Locale.US)

    private fun laserReset() {
        laserResult = null
        previewKey = ""
        showKind()
    }

    private fun loadLaserFile(u: Uri) {
        lastLaserFileUri = u
        val name = nameOf(u)
        Toast.makeText(this, AppLang.t("در حال خواندن فایل…", "Reading the file…"), Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val t = LaserAndroid.readText(this, u)
                handler.post {
                    laserFileText = t
                    laserFileName = name
                    val head = t.trimStart().take(400)
                    // پسوند ممکن است با حروف بزرگ باشد؛ پسوند G-code بر محتوا مقدم است
                    val low = name.lowercase(Locale.US)
                    val isGcode = listOf(".gcode", ".gco", ".nc", ".ngc").any { low.endsWith(it) }
                    sl.source = when {
                        isGcode -> LaserSource.GCODE
                        low.endsWith(".svg") || head.startsWith("<") -> LaserSource.SVG
                        low.endsWith(".dxf") || (head.contains("SECTION") && !head.contains("G21")) -> LaserSource.DXF
                        else -> LaserSource.GCODE
                    }
                    sl.mode = LaserPlan.effMode(sl)
                    kind = PrintKind.LASER
                    PrintStore.saveKind(this, kind)
                    PrintStore.saveLaser(this, sl)
                    laserReset()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: AppLang.t("خواندن فایل ممکن نشد", "Reading the file wasn't possible"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun loadLaserModel(u: Uri) {
        Toast.makeText(this, AppLang.t("در حال خواندن مدل…", "Reading the model…"), Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val m = MeshIO.load(this, u)
                handler.post {
                    laserMesh = m
                    sl.source = LaserSource.MODEL
                    sl.mode = LaserMode.CUT
                    kind = PrintKind.LASER
                    PrintStore.saveKind(this, kind)
                    PrintStore.saveLaser(this, sl)
                    laserReset()
                }
            } catch (e: Throwable) {
                handler.post { Toast.makeText(this, e.message ?: AppLang.t("خواندن مدل ممکن نشد", "Reading the model wasn't possible"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    /** از تب‌های دیگر به تب لیزر می‌رود. */
    private fun gotoLaser() {
        kind = PrintKind.LASER
        PrintStore.saveKind(this, kind)
        PrintStore.saveLaser(this, sl)
        laserReset()
    }

    private fun laserFromModel() {
        val m = mesh
        if (m == null) { Toast.makeText(this, AppLang.t("ابتدا یک مدل انتخاب کنید", "First choose a model"), Toast.LENGTH_SHORT).show(); return }
        laserMesh = m
        sl.source = LaserSource.MODEL
        sl.mode = LaserMode.CUT
        gotoLaser()
    }

    private fun laserFromLabels() {
        val items = lbl.items()
        sl.source = LaserSource.CODE
        sl.mode = LaserMode.FILL
        sl.codeKind = lbl.kind.name
        if (lbl.serial) {
            sl.codeText = lbl.prefix + "{n}" + lbl.suffix
            sl.serialStart = lbl.serialStart
            sl.serialStep = lbl.serialStep
            sl.serialDigits = lbl.serialDigits
            val n = lbl.serialCount.coerceIn(1, 500)
            sl.arrCols = Math.min(n, 5)
            sl.arrRows = Math.min(50, (n + sl.arrCols - 1) / sl.arrCols)
        } else {
            sl.codeText = items.firstOrNull() ?: ""
            sl.arrCols = 1
            sl.arrRows = 1
            if (items.size > 1) Toast.makeText(this, AppLang.t("فقط اولین برچسب منتقل شد؛ برای چندتا از «تولید ردیفی» استفاده کنید", "Only the first label was transferred; use “Sequential generation” for several"), Toast.LENGTH_LONG).show()
        }
        gotoLaser()
    }

    private fun laserFrom2D() {
        when (source2d) {
            Source2D.PDF -> {
                val u = pdfUri
                if (u == null) { Toast.makeText(this, AppLang.t("ابتدا PDF انتخاب کنید", "First choose a PDF"), Toast.LENGTH_SHORT).show(); return }
                laserUri = u; sl.source = LaserSource.PDF; sl.imageUse = ImageUse.RASTER; sl.mode = LaserMode.RASTER
            }
            Source2D.IMAGE -> {
                if (imageUris.isEmpty()) { Toast.makeText(this, AppLang.t("ابتدا عکس انتخاب کنید", "First choose a photo"), Toast.LENGTH_SHORT).show(); return }
                laserUri = imageUris[0]; sl.source = LaserSource.IMAGE; sl.imageUse = ImageUse.RASTER; sl.mode = LaserMode.RASTER
            }
            Source2D.TEXT -> {
                if (textValue.isBlank()) { Toast.makeText(this, AppLang.t("ابتدا متن بنویسید", "First write some text"), Toast.LENGTH_SHORT).show(); return }
                sl.text = textValue; sl.source = LaserSource.TEXT; sl.mode = LaserMode.FILL
            }
            Source2D.CODE -> {
                if (s2d.code2dText.isBlank()) { Toast.makeText(this, AppLang.t("ابتدا متن کد را بنویسید", "First write the code text"), Toast.LENGTH_SHORT).show(); return }
                sl.codeText = s2d.code2dText; sl.codeKind = s2d.code2dKind; sl.codeSizeMm = s2d.code2dSizeMm.coerceIn(10f, 180f)
                sl.source = LaserSource.CODE; sl.mode = LaserMode.FILL
            }
            else -> { Toast.makeText(this, AppLang.t("این منبع برای لیزر قابل‌استفاده نیست", "This source can't be used for the laser"), Toast.LENGTH_SHORT).show(); return }
        }
        gotoLaser()
    }

    private fun buildLaser() {
        sl.mode = LaserPlan.effMode(sl)
        val src = sl.source
        val rasterUse = (src == LaserSource.IMAGE || src == LaserSource.PDF) && sl.imageUse == ImageUse.RASTER
        val vectorJob = src != LaserSource.TEST && src != LaserSource.GCODE
        val mode = sl.mode

        card(AppLang.t("۱) منبع کار", "1) Job source"), true) { p ->
            spin(p, AppLang.t("چه چیزی برش یا حکاکی شود؟", "What should be cut or engraved?"), LaserSource.values(), { it.title }, sl.source) {
                sl.source = it; sl.mode = LaserPlan.effMode(sl); laserReset()
            }
            val lb = tv("", 12f, true)
            when (src) {
                LaserSource.IMAGE -> {
                    btn(p, AppLang.t("انتخاب عکس از گالری / فایل‌ها", "Choose a photo from the gallery / files")) { pickLaserImage.launch(arrayOf("image/*")) }
                    btn(p, AppLang.t("انتخاب از عکس‌های ذخیره‌شده در برنامه", "Choose from images saved in the app")) { pickSaved(".png") { u -> laserUri = u; laserReset() } }
                    spin(p, AppLang.t("نحوهٔ استفاده از عکس", "How to use the photo"), ImageUse.values(), { it.title }, sl.imageUse) {
                        sl.imageUse = it; sl.mode = LaserPlan.effMode(sl); laserReset()
                    }
                    lb.text = laserUri?.let { AppLang.t("فایل: ${nameOf(it)}", "File: ${nameOf(it)}") } ?: AppLang.t("هنوز عکسی انتخاب نشده", "No photo chosen yet")
                    p.addView(lb)
                }
                LaserSource.PDF -> {
                    btn(p, AppLang.t("انتخاب فایل PDF", "Choose a PDF file")) { pickLaserPdf.launch(arrayOf("application/pdf")) }
                    btn(p, AppLang.t("انتخاب از PDFهای ذخیره‌شده در برنامه", "Choose from PDFs saved in the app")) { pickSaved(".pdf") { u -> laserUri = u; laserReset() } }
                    spin(p, AppLang.t("نحوهٔ استفاده از صفحه", "How to use the page"), ImageUse.values(), { it.title }, sl.imageUse) {
                        sl.imageUse = it; sl.mode = LaserPlan.effMode(sl); laserReset()
                    }
                    lb.text = laserUri?.let { AppLang.t("فایل: ${nameOf(it)} (فقط صفحهٔ اول)", "File: ${nameOf(it)} (first page only)") } ?: AppLang.t("هنوز فایلی انتخاب نشده", "No file chosen yet")
                    p.addView(lb)
                }
                LaserSource.SVG, LaserSource.DXF, LaserSource.GCODE -> {
                    btn(p, AppLang.t("انتخاب فایل (SVG / DXF / G-code)", "Choose a file (SVG / DXF / G-code)")) { pickLaserFile.launch(arrayOf("*/*")) }
                    lb.text = if (laserFileText != null) AppLang.t("فایل: $laserFileName", "File: $laserFileName") else AppLang.t("هنوز فایلی انتخاب نشده", "No file chosen yet")
                    p.addView(lb)
                    if (src == LaserSource.SVG) note(p, AppLang.t("اندازهٔ SVG طبق واحدهای خود فایل (mm، cm، in، px) خوانده می‌شود. متن را در برنامهٔ طراحی به مسیر تبدیل کنید.", "The SVG size is read from the file's own units (mm, cm, in, px). Convert text to paths in your design app."))
                    if (src == LaserSource.DXF) note(p, AppLang.t("خطوط، چندخطی‌ها، دایره‌ها و قوس‌ها خوانده می‌شوند. واحد فایل از سرصفحهٔ DXF تشخیص داده می‌شود.", "Lines, polylines, circles and arcs are read. The unit is detected from the DXF header."))
                    if (src == LaserSource.GCODE) note(p, AppLang.t("فایل G-code آماده همان‌طور که هست ارسال می‌شود؛ فقط می‌توانید سرعت و توان را به‌صورت درصدی کم یا زیاد کنید.", "The ready G-code is sent as it is; you can only raise or lower speed and power by a percentage."))
                }
                LaserSource.TEXT -> {
                    edit(p, AppLang.t("متن (برای شماره‌گذاری خودکار {n} بنویسید)", "Text (write {n} for automatic numbering)"), sl.text, true) { sl.text = it }
                    btn(p, AppLang.t("انتخاب فونت متن", "Choose the text font")) {
                        FontManager.showFontPickerDialog(this, false) { name ->
                            textFont = name
                            getSharedPreferences("print_system_prefs", MODE_PRIVATE).edit().putString("text_font", name).apply()
                            scheduleRefresh()
                        }
                    }
                    seekF(p, AppLang.t("اندازهٔ فونت", "Font size"), 3f, 200f, 1f, sl.textHeightMm.coerceIn(3f, 200f), "mm") { sl.textHeightMm = it }
                    spin(p, AppLang.t("تراز متن", "Text align"), LaserAlign.values(), { it.title }, sl.textAlign) { sl.textAlign = it }
                    seekF(p, AppLang.t("فاصلهٔ خطوط متن", "Text row spacing"), 0.8f, 2.5f, 0.05f, sl.textLineSpacing.coerceIn(0.8f, 2.5f), "×") { sl.textLineSpacing = it }
                    note(p, AppLang.t("برای برش، حروف تو‌خالی (مثل «ه» و «م») جزیره‌های داخلی دارند؛ ترتیب «اول داخلی‌ها» آن‌ها را درست می‌برد. برای حکاکی حالت «پر کردن» را بزنید.", "When cutting, letters with holes have inner islands; the “inner first” order cuts them properly. For engraving choose “Fill”."))
                }
                LaserSource.SHAPE -> {
                    spin(p, AppLang.t("نوع شکل", "Shape type"), ShapeKind.values(), { it.title }, sl.shape) { sl.shape = it }
                    seekF(p, AppLang.t("عرض شکل", "Shape width"), 2f, 500f, 1f, sl.shapeW.coerceIn(2f, 500f), "mm") { sl.shapeW = it }
                    seekF(p, AppLang.t("ارتفاع شکل", "Shape height"), 2f, 500f, 1f, sl.shapeH.coerceIn(2f, 500f), "mm") { sl.shapeH = it }
                    seekF(p, AppLang.t("شعاع گوشه (مستطیل گوشه‌گرد)", "Corner radius (rounded rectangle)"), 0f, 100f, 0.5f, sl.shapeRadius.coerceIn(0f, 100f), "mm") { sl.shapeRadius = it }
                    seek(p, AppLang.t("تعداد ضلع یا پرهٔ ستاره", "Number of sides or star points"), 3, 40, sl.shapeSides, "") { sl.shapeSides = it }
                    seekF(p, AppLang.t("نسبت داخلی (ستاره و حلقه)", "Inner ratio (star and ring)"), 0.1f, 0.95f, 0.05f, sl.shapeRatio.coerceIn(0.1f, 0.95f), "") { sl.shapeRatio = it }
                }
                LaserSource.CODE -> {
                    spin(p, AppLang.t("نوع کد", "Code type"), CodeKind.values(), { it.title }, CodeDrawer.kindOf(sl.codeKind, CodeKind.QR_CODE)) { sl.codeKind = it.name }
                    edit(p, AppLang.t("متن کد (برای شماره‌گذاری خودکار {n} بنویسید)", "Code text (write {n} for automatic numbering)"), sl.codeText, true) { sl.codeText = it }
                    seekF(p, AppLang.t("پهنای کد", "Code width"), 5f, 200f, 1f, sl.codeSizeMm.coerceIn(5f, 200f), "mm") { sl.codeSizeMm = it }
                    seekF(p, AppLang.t("ارتفاع میله‌ها (بارکد تک‌بعدی)", "Bar height (1D barcode)"), 3f, 100f, 1f, sl.codeBarHeightMm.coerceIn(3f, 100f), "mm") { sl.codeBarHeightMm = it }
                    note(p, AppLang.t("کد با حالت «پر کردن» حکاکی می‌شود. برای بارکد خواندنی، فاصلهٔ خطوط را کمتر از یک‌سوم کوچک‌ترین ماژول بگذارید و روی نمونه آزمایش کنید.", "The code is engraved in “Fill” mode. For a scannable barcode keep the line interval below a third of the smallest module and test on a sample."))
                }
                LaserSource.MODEL -> {
                    btn(p, AppLang.t("انتخاب مدل (STL / OBJ)", "Choose a model (STL / OBJ)")) { pickLaserModel.launch(arrayOf("*/*")) }
                    lb.text = laserMesh?.let { AppLang.t("${it.name} · ابعاد ${fmt(it.sizeX.toDouble())}×${fmt(it.sizeY.toDouble())}×${fmt(it.sizeZ.toDouble())} mm", "${it.name} · size ${fmt(it.sizeX.toDouble())}×${fmt(it.sizeY.toDouble())}×${fmt(it.sizeZ.toDouble())} mm") }
                        ?: AppLang.t("هنوز مدلی انتخاب نشده (یا در تب سه‌بعدی مدل را بارگذاری و «برش لایه‌ای لیزری» را بزنید)", "No model chosen yet (or load a model in the 3D tab and tap “Laser layer cut”)")
                    p.addView(lb)
                    seekF(p, AppLang.t("ضخامت ورق (ماده)", "Sheet thickness (material)"), 0.5f, 20f, 0.1f, sl.modelThickMm.coerceIn(0.5f, 20f), "mm") { sl.modelThickMm = it }
                    seekF(p, AppLang.t("فاصلهٔ لایه‌ها روی ورق", "Gap between layers on the sheet"), 0f, 20f, 0.5f, sl.modelGapMm.coerceIn(0f, 20f), "mm") { sl.modelGapMm = it }
                    sw(p, AppLang.t("حکاکی شمارهٔ هر لایه", "Engrave each layer's number"), sl.modelLabels) { sl.modelLabels = it }
                    note(p, AppLang.t("مدل از ارتفاع به لایه‌هایی به ضخامت ورق بریده می‌شود و هر لایه روی ورق چیده می‌شود. بعد از برش، لایه‌ها را به ترتیب شماره روی هم بچسبانید. اندازهٔ مدل را در بخش «اندازه» تغییر دهید.", "The model is sliced by height into layers the thickness of the sheet and each layer is laid out on the sheet. After cutting, glue the layers on top of each other in number order. Change the model size in the “Size” section."))
                }
                LaserSource.TEST -> {
                    spin(p, AppLang.t("نوع تست", "Test type"), TestKind.values(), { it.title }, sl.testKind) { sl.testKind = it }
                    seek(p, AppLang.t("تعداد ستون‌ها (سرعت‌های مختلف)", "Number of columns (different speeds)"), 1, 10, sl.testCols, "") { sl.testCols = it }
                    seek(p, AppLang.t("تعداد ردیف‌ها (توان‌های مختلف)", "Number of rows (different powers)"), 1, 10, sl.testRows, "") { sl.testRows = it }
                    seek(p, AppLang.t("کمترین توان تست (٪)", "Test lowest power (%)"), 1, 100, sl.testPowerMin, "") { sl.testPowerMin = it }
                    seek(p, AppLang.t("بیشترین توان تست (٪)", "Test highest power (%)"), 1, 100, sl.testPowerMax, "") { sl.testPowerMax = it }
                    seek(p, AppLang.t("کمترین سرعت تست (mm/min)", "Test lowest speed (mm/min)"), 50, 30000, sl.testSpeedMin, "") { sl.testSpeedMin = it }
                    seek(p, AppLang.t("بیشترین سرعت تست (mm/min)", "Test highest speed (mm/min)"), 50, 30000, sl.testSpeedMax, "") { sl.testSpeedMax = it }
                    seekF(p, AppLang.t("اندازهٔ هر خانهٔ تست", "Size of each test cell"), 4f, 30f, 1f, sl.testCellMm.coerceIn(4f, 30f), "mm") { sl.testCellMm = it }
                    note(p, AppLang.t("روی یک تکه از همان ماده‌ای که می‌خواهید کار کنید، جدول را بسوزانید: توان به‌صورت ردیف (بالا کم، پایین زیاد) و سرعت به‌صورت ستون است. بهترین خانه را انتخاب و همان توان و سرعت را در کار اصلی بگذارید.", "Burn the grid on a scrap of the same material: power is by row (low at the top, high at the bottom) and speed by column. Pick the best cell and use that power and speed in the real job."))
                }
            }
        }

        card(AppLang.t("پیش‌نمایش مسیرها و تخمین", "Toolpath preview and estimate"), true) { p ->
            val v = LaserPreviewView(this)
            laserView = v
            p.addView(v, LinearLayout.LayoutParams(-1, dp(340)).apply { topMargin = dp(6) })
            val sb = SeekBar(this)
            sb.max = 1000
            sb.progress = 1000
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, pr: Int, fromUser: Boolean) { v.setProgress(pr / 1000f) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            p.addView(tv(AppLang.t("شبیه‌سازی: لغزنده را بکشید تا ترتیب حرکت هد دیده شود", "Simulation: drag the slider to see the head's order of movement"), 11f, true))
            p.addView(sb)
            p.addView(tv(AppLang.t("رنگ‌ها: قرمز برش · نارنجی خط/نشان‌گذاری · آبی پر کردن · سبز تصویر · خاکستری حرکت بدون لیزر · نشانهٔ سبز = مبدأ دستگاه", "Colors: red cut · orange line/marking · blue fill · green image · gray moves without laser · green mark = machine origin"), 10.5f, true))
            val tr = Switch(this)
            tr.text = AppLang.t("نمایش حرکت‌های بدون لیزر", "Show moves without laser")
            tr.setTextColor(col(R.attr.appText))
            tr.isChecked = true
            tr.setOnCheckedChangeListener { _, b -> v.setShowTravel(b) }
            p.addView(tr, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            btn(p, AppLang.t("بازنشانی نما", "Reset the view")) { v.resetView() }
            val info = tv("", 12f)
            laserInfo = info
            p.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            laserResult?.let { v.setData(it.preview, sl.bedX, sl.bedY); info.text = laserSummary(it) }
        }

        if (src == LaserSource.GCODE) {
            card(AppLang.t("۲) تنظیم G-code آماده", "2) Adjust the ready G-code"), true) { p ->
                seek(p, AppLang.t("ضریب سرعت (٪)", "Speed multiplier (%)"), 10, 300, sl.gcodeFeedPct, "") { sl.gcodeFeedPct = it }
                seek(p, AppLang.t("ضریب توان (٪)", "Power multiplier (%)"), 10, 200, sl.gcodePowerPct, "") { sl.gcodePowerPct = it }
                note(p, AppLang.t("همهٔ مقدارهای F و S فایل در این درصد ضرب می‌شوند. توان بیش از حد مجاز دستگاه را خودتان کنترل کنید.", "All F and S values in the file are multiplied by this percentage. You are responsible for staying within the machine's power limit."))
            }
        } else if (vectorJob) {
            card(AppLang.t("۲) نوع کار", "2) Kind of work"), true) { p ->
                val modes: Array<LaserMode> = if (rasterUse) arrayOf(LaserMode.RASTER, LaserMode.RASTER_CUT) else arrayOf(LaserMode.CUT, LaserMode.LINE, LaserMode.FILL, LaserMode.FILL_CUT)
                if (src == LaserSource.MODEL) {
                    note(p, AppLang.t("مدل سه‌بعدی همیشه «برش خطوط» است.", "A 3D model is always “Cut outlines”."))
                } else {
                    spin(p, AppLang.t("کار روی هندسه", "Work on the geometry"), modes, { it.title }, sl.mode) { sl.mode = it; laserReset() }
                }
            }
        }

        val needCut = src == LaserSource.MODEL || (src == LaserSource.TEST && sl.testKind == TestKind.GRID_CUT) ||
            (vectorJob && (mode == LaserMode.CUT || mode == LaserMode.FILL_CUT || mode == LaserMode.RASTER_CUT))
        val needEng = src == LaserSource.TEST || (src == LaserSource.MODEL && sl.modelLabels) ||
            (vectorJob && (mode == LaserMode.LINE || mode == LaserMode.FILL || mode == LaserMode.FILL_CUT || mode == LaserMode.RASTER || mode == LaserMode.RASTER_CUT))
        if (needCut && src != LaserSource.TEST) {
            card(AppLang.t("۳) برش", "3) Cutting"), true) { p ->
                seek(p, AppLang.t("توان برش (٪)", "Cut power (%)"), 1, 100, sl.cutPowerPct, "") { sl.cutPowerPct = it }
                seek(p, AppLang.t("سرعت برش (mm/min)", "Cut speed (mm/min)"), 20, 6000, sl.cutSpeed, "") { sl.cutSpeed = it }
                seek(p, AppLang.t("تعداد پاس برش", "Number of cut passes"), 1, 20, sl.passes, "") { sl.passes = it }
                spin(p, AppLang.t("حالت جبران کرف (پهنای پرتو)", "Kerf compensation mode (beam width)"), KerfMode.values(), { it.title }, sl.kerfMode) { sl.kerfMode = it }
                seekF(p, AppLang.t("مقدار کرف", "Kerf width"), 0.05f, 1f, 0.05f, sl.kerfMm.coerceIn(0.05f, 1f), "mm") { sl.kerfMm = it }
                seek(p, AppLang.t("تعداد پل‌های نگهدارنده در هر شکل", "Number of holding tabs per shape"), 0, 12, sl.tabCount, "") { sl.tabCount = it }
                seekF(p, AppLang.t("پهنای هر پل", "Width of each tab"), 0.3f, 5f, 0.1f, sl.tabWidthMm.coerceIn(0.3f, 5f), "mm") { sl.tabWidthMm = it }
                seekF(p, AppLang.t("برش اضافه در انتهای مسیر بسته", "Overcut at the end of a closed path"), 0f, 3f, 0.1f, sl.overcutMm.coerceIn(0f, 3f), "mm") { sl.overcutMm = it }
                spin(p, AppLang.t("ترتیب برش", "Cut order"), OrderMode.values(), { it.title }, sl.order) { sl.order = it }
                seekF(p, AppLang.t("وصل‌کردن سر مسیرهای نزدیک به هم", "Join path ends that are close"), 0f, 0.5f, 0.01f, sl.joinTolMm.coerceIn(0f, 0.5f), "mm") { sl.joinTolMm = it }
            }
        }
        if (needEng) {
            card(AppLang.t("۴) حکاکی و پر کردن", "4) Engraving and fill"), true) { p ->
                seek(p, AppLang.t("توان حکاکی (٪)", "Engraving power (%)"), 1, 100, sl.engPowerPct, "") { sl.engPowerPct = it }
                seek(p, AppLang.t("سرعت حکاکی (mm/min)", "Engraving speed (mm/min)"), 100, 30000, sl.engSpeed, "") { sl.engSpeed = it }
                seekF(p, AppLang.t("فاصلهٔ خطوط", "Line interval"), 0.03f, 1f, 0.01f, sl.lineIntervalMm.coerceIn(0.03f, 1f), "mm") { sl.lineIntervalMm = it }
                if (!rasterUse) {
                    seek(p, AppLang.t("زاویهٔ خط‌خطی", "Hatch angle"), 0, 175, sl.fillAngle, "°") { sl.fillAngle = it }
                    sw(p, AppLang.t("خط‌خطی متقاطع (دو جهت)", "Cross hatching (two directions)"), sl.crossHatch) { sl.crossHatch = it }
                }
                sw(p, AppLang.t("حرکت دوطرفه (رفت و برگشت)", "Bidirectional movement (back and forth)"), sl.bidirectional) { sl.bidirectional = it }
                seekF(p, AppLang.t("اضافه‌روی (Overscan)", "Overscan"), 0f, 10f, 0.5f, sl.overscanMm.coerceIn(0f, 10f), "mm") { sl.overscanMm = it }
                seek(p, AppLang.t("تعداد دفعات حکاکی", "Number of engraving passes"), 1, 10, sl.fillPasses, "") { sl.fillPasses = it }
            }
        }
        if (src == LaserSource.TEST) {
            card(AppLang.t("۳) برچسب‌های عددی تست", "3) Test number labels"), false) { p ->
                seek(p, AppLang.t("توان حکاکی (٪)", "Engraving power (%)"), 1, 100, sl.engPowerPct, "") { sl.engPowerPct = it }
                seek(p, AppLang.t("سرعت حکاکی (mm/min)", "Engraving speed (mm/min)"), 100, 30000, sl.engSpeed, "") { sl.engSpeed = it }
                seekF(p, AppLang.t("فاصلهٔ خطوط", "Line interval"), 0.03f, 1f, 0.01f, sl.lineIntervalMm.coerceIn(0.03f, 1f), "mm") { sl.lineIntervalMm = it }
                note(p, AppLang.t("این تنظیم‌ها برای نوشتن اعداد کنار جدول و خط‌خطی خانه‌ها به کار می‌رود.", "These settings are used for writing the numbers beside the grid and for hatching the cells."))
            }
        }
        if (src == LaserSource.IMAGE || src == LaserSource.PDF) {
            card(AppLang.t("۵) تصویر", "5) Image"), true) { p ->
                seekF(p, AppLang.t("عرض تصویر روی ماده", "Image width on the material"), 5f, 600f, 1f, sl.imageWmm.coerceIn(5f, 600f), "mm") { sl.imageWmm = it }
                if (rasterUse) {
                    spin(p, AppLang.t("روش تبدیل تصویر", "Image conversion method"), RasterMode.values(), { it.title }, sl.rasterMode) { sl.rasterMode = it }
                    seek(p, AppLang.t("حداقل توان تصویر (٪) — روشن‌ترین نقطهٔ حکاکی‌شده", "Image minimum power (%) — the lightest engraved point"), 0, 100, sl.rasterMinPct, "") { sl.rasterMinPct = it }
                    seek(p, AppLang.t("روشنایی", "Brightness"), -100, 100, sl.brightness, "") { sl.brightness = it }
                    seek(p, AppLang.t("کنتراست", "Contrast"), -100, 100, sl.contrast, "") { sl.contrast = it }
                    seek(p, AppLang.t("گاما", "Gamma"), -50, 50, sl.gamma, "") { sl.gamma = it }
                    seek(p, AppLang.t("آستانه (حالت‌های سیاه‌وسفید و نقطه‌چین)", "Threshold (black-and-white and dither modes)"), 20, 235, sl.threshold, "") { sl.threshold = it }
                } else {
                    seek(p, AppLang.t("آستانهٔ ردیابی (تیره‌تر از این = داخل شکل)", "Trace threshold (darker than this = inside the shape)"), 20, 235, sl.traceThreshold, "") { sl.traceThreshold = it }
                    seekF(p, AppLang.t("ساده‌سازی خطوط (بیشتر = نرم‌تر و کم‌نقطه‌تر)", "Path simplification (higher = smoother, fewer points)"), 0.3f, 4f, 0.1f, sl.traceSmooth.coerceIn(0.3f, 4f), "px") { sl.traceSmooth = it }
                    seek(p, AppLang.t("حذف لکه‌های کوچک (مساحت نقطه)", "Remove small specks (area in pixels)"), 0, 500, sl.traceSpeckle, "") { sl.traceSpeckle = it }
                }
                sw(p, AppLang.t("وارونه‌کردن تصویر (سفید ↔ سیاه)", "Invert the image (white ↔ black)"), sl.invertImage) { sl.invertImage = it }
                sw(p, AppLang.t("برعکس‌کردن چپ و راست (حکاکی پشت شیشه)", "Flip left and right (engraving the back of glass)"), sl.imageMirror) { sl.imageMirror = it }
                spin(p, AppLang.t("چرخش تصویر", "Rotate the image"), arrayOf(0, 90, 180, 270), { AppLang.t("$it درجه", "$it degrees") }, ((sl.imageRotate % 360) + 360) % 360) { sl.imageRotate = it }
            }
        }
        if (vectorJob && !rasterUse) {
            card(AppLang.t("۶) اندازه و چرخش", "6) Size and rotation"), false) { p ->
                seek(p, AppLang.t("اندازهٔ کار (٪)", "Job size (%)"), 5, 800, sl.scalePct, "") { sl.scalePct = it }
                spin(p, AppLang.t("چرخش کار", "Rotate the job"), arrayOf(0, 90, 180, 270), { AppLang.t("$it درجه", "$it degrees") }, ((sl.rotateDeg % 360) + 360) % 360) { sl.rotateDeg = it }
                sw(p, AppLang.t("آینهٔ چپ‌وراست", "Mirror left-right"), sl.mirrorX) { sl.mirrorX = it }
                sw(p, AppLang.t("آینهٔ بالا‌پایین", "Mirror top-bottom"), sl.mirrorY) { sl.mirrorY = it }
            }
        }
        if (src != LaserSource.TEST && src != LaserSource.GCODE) {
            card(AppLang.t("۷) تکرار و شماره‌گذاری خودکار", "7) Repeat and automatic numbering"), false) { p ->
                seek(p, AppLang.t("تعداد ستون‌ها", "Number of columns"), 1, 30, sl.arrCols, "") { sl.arrCols = it }
                seek(p, AppLang.t("تعداد ردیف‌ها", "Number of rows"), 1, 30, sl.arrRows, "") { sl.arrRows = it }
                seekF(p, AppLang.t("فاصلهٔ افقی بین نسخه‌ها", "Horizontal gap between copies"), 0f, 50f, 0.5f, sl.arrGapX.coerceIn(0f, 50f), "mm") { sl.arrGapX = it }
                seekF(p, AppLang.t("فاصلهٔ عمودی بین نسخه‌ها", "Vertical gap between copies"), 0f, 50f, 0.5f, sl.arrGapY.coerceIn(0f, 50f), "mm") { sl.arrGapY = it }
                edit(p, AppLang.t("شمارهٔ شروع {n}", "Start number {n}"), sl.serialStart.toString(), false) { t -> t.trim().toLongOrNull()?.let { sl.serialStart = it } }
                seek(p, AppLang.t("گام افزایش {n}", "Step of {n}"), 1, 100, sl.serialStep, "") { sl.serialStep = it }
                seek(p, AppLang.t("صفرهای پیش از شماره {n} (۰ = بدون)", "Leading zeros of {n} (0 = none)"), 0, 10, sl.serialDigits, "") { sl.serialDigits = it }
                note(p, AppLang.t("در متن و کد می‌توانید {n} بنویسید؛ هر نسخه شمارهٔ بعدی را می‌گیرد (مثلاً ۲۴ قطعه با شمارهٔ ۰۰۰۱ تا ۰۰۲۴).", "In text and codes you can write {n}; each copy gets the next number (for example 24 parts numbered 0001 to 0024)."))
            }
        }

        card(AppLang.t("۸) دستگاه و جای کار روی میز", "8) Machine and job position on the bed"), false) { p ->
            note(p, AppLang.t("⚠ ایمنی: همیشه از عینک ایمنی مخصوص طول‌موج لیزر استفاده کنید، هنگام کار از دستگاه دور نشوید، کپسول آتش‌نشانی نزدیک باشد و فقط موادی را بسوزانید که دود سمی ندارند (PVC و چرم مصنوعی ممنوع). تنظیم‌های آماده فقط نقطهٔ شروع‌اند؛ همیشه با «تست متریال» امتحان کنید.", "⚠ Safety: always wear eye protection rated for the laser's wavelength, never leave the machine running unattended, keep a fire extinguisher nearby and only burn materials that give no toxic fumes (no PVC or vinyl). Ready-made settings are only a starting point; always try them with the “Material test”."))
            spin(p, AppLang.t("گویش G-code دستگاه", "G-code dialect"), GcodeDialect.values(), { it.title }, sl.dialect) { sl.dialect = it; sl.applyDialectDefaults(); laserReset() }
            seek(p, AppLang.t("پهنای میز دستگاه (X)", "Machine bed width (X)"), 20, 1500, sl.bedX, "mm") { sl.bedX = it }
            seek(p, AppLang.t("عمق میز دستگاه (Y)", "Machine bed depth (Y)"), 20, 1500, sl.bedY, "mm") { sl.bedY = it }
            num(p, AppLang.t("بیشینهٔ مقدار S (GRBL معمولاً ۱۰۰۰ — Marlin ۲۵۵ — Smoothie ۱)", "Max S value (GRBL usually 1000 — Marlin 255 — Smoothie 1)"), sl.maxS.toFloat()) { sl.maxS = it.toInt().coerceAtLeast(1) }
            sw(p, AppLang.t("توان پویا (M4) — توان با سرعت واقعی هد هماهنگ می‌شود", "Dynamic power (M4) — power follows the head's real speed"), sl.dynamicPower) { sl.dynamicPower = it }
            spin(p, AppLang.t("مبدأ کار", "Job origin"), OriginMode.values(), { it.title }, sl.originMode) { sl.originMode = it }
            sw(p, AppLang.t("کار وسط میز قرار بگیرد", "Center the job on the bed"), sl.centerOnBed) { sl.centerOnBed = it }
            num(p, AppLang.t("فاصلهٔ کار از مبدأ در جهت X (mm)", "Job distance from origin along X (mm)"), sl.offsetX) { sl.offsetX = it }
            num(p, AppLang.t("فاصلهٔ کار از مبدأ در جهت Y (mm)", "Job distance from origin along Y (mm)"), sl.offsetY) { sl.offsetY = it }
            sw(p, AppLang.t("برعکس بودن جهت محور X دستگاه", "Flip the machine's X axis direction"), sl.invertX) { sl.invertX = it }
            sw(p, AppLang.t("برعکس بودن جهت محور Y دستگاه (مبدأ بالا-چپ)", "Flip the machine's Y axis direction (origin top-left)"), sl.invertY) { sl.invertY = it }
            seek(p, AppLang.t("سرعت جابه‌جایی بدون لیزر", "Rapid move speed (laser off)"), 500, 30000, sl.travelSpeed, "mm/min") { sl.travelSpeed = it }
            sw(p, AppLang.t("ابتدا هد به خانه برود (Home)", "Home the head first"), sl.homeFirst) { sl.homeFirst = it }
            sw(p, AppLang.t("هوای فشرده روشن شود (M8)", "Turn on the air assist (M8)"), sl.airAssist) { sl.airAssist = it }
            sw(p, AppLang.t("در پایان به مبدأ برگردد", "Return to the origin at the end"), sl.returnToOrigin) { sl.returnToOrigin = it }
            sw(p, AppLang.t("دستگاه محور Z دارد (فوکوس خودکار هر پاس)", "The machine has a Z axis (focus for each pass)"), sl.zAxis) { sl.zAxis = it }
            num(p, AppLang.t("ارتفاع فوکوس Z (mm)", "Z focus height (mm)"), sl.zFocus) { sl.zFocus = it }
            num(p, AppLang.t("پایین‌رفتن Z در هر پاس (mm)", "Z drop per pass (mm)"), sl.zPerPass) { sl.zPerPass = it }
            sw(p, AppLang.t("توضیح‌ها در فایل G-code نوشته شود", "Write comments in the G-code file"), sl.addComments) { sl.addComments = it }
            edit(p, AppLang.t("G-code آغاز لیزر (متغیرها: {bedX} {bedY})", "Laser start G-code (variables: {bedX} {bedY})"), sl.startGcode, true) { sl.startGcode = it }
            edit(p, AppLang.t("G-code پایان لیزر", "Laser end G-code"), sl.endGcode, true) { sl.endGcode = it }
        }

        card(AppLang.t("۹) ارسال به دستگاه", "9) Sending to the machine"), false) { p ->
            note(p, AppLang.t("راه‌ها: ۱) اشتراک / ذخیرهٔ فایل G-code و بردن آن با کارت حافظه یا برنامهٔ فرستندهٔ G-code، ۲) ارسال مستقیم از راه Wi-Fi برای GRBL/FluidNC (پورت تلنت)، ۳) آپلود به OctoPrint.", "Ways: 1) share / save the G-code file and carry it with a memory card or a G-code sender app, 2) send directly over Wi-Fi for GRBL/FluidNC (telnet port), 3) upload to OctoPrint."))
            edit(p, AppLang.t("نشانی Wi-Fi دستگاه (مثلاً 192.168.1.60)", "Machine Wi-Fi address (for example 192.168.1.60)"), sl.tcpHost, false) { sl.tcpHost = it }
            num(p, AppLang.t("درگاه (پورت) — FluidNC معمولاً ۲۳", "Port — FluidNC usually 23"), sl.tcpPort.toFloat()) { sl.tcpPort = it.toInt().coerceIn(1, 65535) }
            edit(p, AppLang.t("نشانی OctoPrint (اختیاری)", "OctoPrint address (optional)"), sl.octoUrl, false) { sl.octoUrl = it }
            edit(p, AppLang.t("کلید API OctoPrint", "OctoPrint API key"), sl.octoKey, false) { sl.octoKey = it }
            sw(p, AppLang.t("بعد از ارسال، کار را شروع کن", "Start the job after sending"), sl.octoStart) { sl.octoStart = it }
            seekF(p, AppLang.t("توان قاب (٪) — ۰ یعنی لیزر خاموش و فقط حرکت", "Frame power (%) — 0 means laser off, movement only"), 0f, 5f, 0.5f, sl.framePowerPct.coerceIn(0f, 5f), "%") { sl.framePowerPct = it }
            btn(p, AppLang.t("اجرای قاب کار (برای جا انداختن ماده)", "Run the job frame (to position the material)")) { laserFrame() }
            btn(p, AppLang.t("ارسال از راه Wi-Fi", "Send over Wi-Fi")) { laserWifi() }
            btn(p, AppLang.t("آپلود به OctoPrint", "Upload to OctoPrint")) { laserOcto() }
            btn(p, AppLang.t("ذخیره و اشتراک فایل G-code", "Save and share the G-code file")) { doSave() }
        }
    }

    private fun fmtMeters(mm: Double): String = String.format(Locale.US, "%.2f m", mm / 1000.0)

    private fun laserSummary(r: LaserResult): String {
        val sb = StringBuilder()
        sb.append(AppLang.t("✔ ${r.lines} خط G-code · زمان تقریبی ${Estimator3D.formatDuration(r.seconds)}\n", "✔ ${r.lines} G-code lines · approximate time ${Estimator3D.formatDuration(r.seconds)}\n"))
        sb.append(AppLang.t("طول برش: ${fmtMeters(r.cutMm)} · حکاکی: ${fmtMeters(r.engraveMm)} · حرکت بدون لیزر: ${fmtMeters(r.rapidMm)}\n", "Cut length: ${fmtMeters(r.cutMm)} · engraving: ${fmtMeters(r.engraveMm)} · moves without laser: ${fmtMeters(r.rapidMm)}\n"))
        val b = r.bbox
        sb.append(AppLang.t("اندازهٔ کار: ${fmt((b[2] - b[0]).toDouble())}×${fmt((b[3] - b[1]).toDouble())} mm — از X=${fmt(b[0].toDouble())} Y=${fmt(b[1].toDouble())} تا X=${fmt(b[2].toDouble())} Y=${fmt(b[3].toDouble())}", "Job size: ${fmt((b[2] - b[0]).toDouble())}×${fmt((b[3] - b[1]).toDouble())} mm — from X=${fmt(b[0].toDouble())} Y=${fmt(b[1].toDouble())} to X=${fmt(b[2].toDouble())} Y=${fmt(b[3].toDouble())}"))
        for (w in r.warnings) sb.append("\n⚠ ").append(w)
        sb.append(AppLang.t("\n(زمان تخمینی است؛ شتاب دستگاه در نظر گرفته نشده.)", "\n(The time is an estimate; machine acceleration isn't included.)"))
        return sb.toString()
    }

    /** G-code می‌سازد (و در صورت دادن فایل، در آن می‌نویسد). روی ریسمان پس‌زمینه صدا بزنید. */
    private fun laserCompute(st: LaserSettings, file: File?): LaserResult {
        if (st.source == LaserSource.GCODE) {
            val t = laserFileText ?: throw IllegalStateException(AppLang.t("ابتدا یک فایل G-code انتخاب کنید.", "First choose a G-code file."))
            // متن SVG یا DXF نباید به‌عنوان دستور به دستگاه فرستاده شود
            if (t.trimStart().startsWith("<") || (t.contains("SECTION") && t.contains("ENTITIES")))
                throw IllegalStateException(AppLang.t("این فایل G-code نیست (SVG یا DXF است). نوع منبع را درست انتخاب کنید.", "This isn't a G-code file (it's SVG or DXF). Choose the right source type."))
            val text = LGcode.overrides(t, st.gcodeFeedPct, st.gcodePowerPct)
            val ps = LGcode.parse(text)
            file?.writeText(text)
            var a = Float.MAX_VALUE
            var b = Float.MAX_VALUE
            var c = -Float.MAX_VALUE
            var d = -Float.MAX_VALUE
            val data = ps.data
            for (i in 0 until data.n) {
                if (data.type[i].toInt() == 0) continue
                for (k in 0 until 2) {
                    val x = data.xy[i * 4 + k * 2]
                    val y = data.xy[i * 4 + k * 2 + 1]
                    if (x < a) a = x
                    if (y < b) b = y
                    if (x > c) c = x
                    if (y > d) d = y
                }
            }
            if (a > c) { a = 0f; b = 0f; c = 0f; d = 0f }
            return LaserResult(ps.lines, ps.seconds, ps.cutMm, 0.0, ps.rapidMm, floatArrayOf(a, b, c, d), data, ps.warnings, file)
        }
        val inp = LaserInput()
        when (st.source) {
            LaserSource.IMAGE, LaserSource.PDF -> {
                val u = laserUri ?: throw IllegalStateException(AppLang.t("ابتدا یک عکس یا PDF انتخاب کنید.", "First choose a photo or PDF."))
                val pdf = st.source == LaserSource.PDF
                val key = u.toString() + "|" + pdf
                var g = laserGray
                if (g == null || key != laserGrayKey) {
                    g = LaserAndroid.loadGray(this, u, pdf)
                    laserGray = g
                    laserGrayKey = key
                }
                inp.gray = g
            }
            LaserSource.SVG -> inp.svgText = laserFileText ?: throw IllegalStateException(AppLang.t("ابتدا یک فایل SVG انتخاب کنید.", "First choose an SVG file."))
            LaserSource.DXF -> inp.dxfText = laserFileText ?: throw IllegalStateException(AppLang.t("ابتدا یک فایل DXF انتخاب کنید.", "First choose a DXF file."))
            LaserSource.TEXT -> inp.textBuilder = LaserAndroid.textBuilder(PrintHelper.fontTypeface(this, textFont))
            LaserSource.MODEL -> inp.mesh = laserMesh
            else -> {}
        }
        val warn = ArrayList<String>()
        val ops = LaserPlan.ops(st, inp, warn)
        val r = LaserGen.generate(ops, st, file)
        if (warn.isEmpty()) return r
        val all = ArrayList<String>(r.warnings)
        all.addAll(warn)
        return LaserResult(r.lines, r.seconds, r.cutMm, r.engraveMm, r.rapidMm, r.bbox, r.preview, all, r.file)
    }

    private fun laserPreview() {
        val v = laserView ?: return
        val my = ++laserGenId
        val st = sl.copy()
        laserInfo?.text = AppLang.t("در حال ساخت مسیرها…", "Building the toolpaths…")
        executor.execute {
            if (my != laserGenId) return@execute
            try {
                val r = laserCompute(st, null)
                handler.post {
                    if (my != laserGenId || isFinishing || isDestroyed) return@post
                    laserResult = r
                    v.setData(r.preview, st.bedX, st.bedY)
                    laserInfo?.text = laserSummary(r)
                }
            } catch (e: Throwable) {
                handler.post {
                    if (my == laserGenId && !isFinishing && !isDestroyed) {
                        laserResult = null
                        v.setData(null, st.bedX, st.bedY)
                        laserInfo?.text = "⚠ " + (e.message ?: e.javaClass.simpleName)
                    }
                }
            }
        }
    }

    /** فایل G-code نهایی را می‌سازد و بعد [then] را روی رشتهٔ اصلی صدا می‌زند. */
    private fun laserExport(then: (File, LaserResult) -> Unit) {
        val st = sl.copy()
        Toast.makeText(this, AppLang.t("در حال ساخت G-code…", "Building the G-code…"), Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val dir = getExternalFilesDir(null) ?: filesDir
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val f = File(dir, "laser_$stamp.${st.dialect.ext}")
                val r = laserCompute(st, f)
                handler.post {
                    if (isFinishing || isDestroyed) return@post
                    laserResult = r
                    then(f, r)
                }
            } catch (e: Throwable) {
                PrintLog.e(this, "laser", e)
                handler.post { Toast.makeText(this, AppLang.t("ساخت G-code ناموفق بود: ${e.message ?: e.javaClass.simpleName}", "Building the G-code failed: ${e.message ?: e.javaClass.simpleName}"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun laserSave() {
        laserExport { f, r ->
            Toast.makeText(this, AppLang.t("G-code ذخیره شد:\n${f.absolutePath}", "G-code saved:\n${f.absolutePath}"), Toast.LENGTH_LONG).show()
            PrintStore.addHistory(this, jobTitle(), PrintKind.LASER, AppLang.t("G-code · ${r.lines} خط · ${sl.dialect.name}", "G-code · ${r.lines} lines · ${sl.dialect.name}"))
            shareFile(f, "text/plain")
        }
    }

    private fun laserSend() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ارسال کار لیزری", "Send the laser job"))
            .setItems(arrayOf(
                AppLang.t("ارسال مستقیم از راه Wi-Fi", "Send directly over Wi-Fi"),
                AppLang.t("آپلود به OctoPrint", "Upload to OctoPrint"),
                AppLang.t("ذخیره و اشتراک فایل G-code", "Save and share the G-code file"),
                AppLang.t("اجرای قاب کار (بدون برش)", "Run the job frame (no cutting)")
            )) { _, w ->
                when (w) {
                    0 -> laserWifi()
                    1 -> laserOcto()
                    2 -> laserSave()
                    else -> laserFrame()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun laserWifi() {
        if (sl.tcpHost.isBlank()) {
            Toast.makeText(this, AppLang.t("نشانی Wi-Fi دستگاه را در بخش «ارسال به دستگاه» بنویسید", "Enter the machine's Wi-Fi address in the “Sending to the machine” section"), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("شروع کار لیزری؟", "Start the laser job?"))
            .setMessage(AppLang.t("پیش از شروع مطمئن شوید: ماده درست جا افتاده، فوکوس تنظیم است، عینک ایمنی دارید و کسی کنار دستگاه نیست. هر لحظه می‌توانید «لغو» را بزنید.", "Before starting make sure: the material is positioned, the focus is set, you wear eye protection and nobody is near the machine. You can tap “Cancel” at any moment."))
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> laserExport { f, r -> laserStream(f, r) } }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun laserStream(f: File, r: LaserResult) {
        laserCancel = false
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        val msg = tv(AppLang.t("در حال اتصال…", "Connecting…"), 13f)
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            addView(msg)
            addView(bar)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("ارسال به دستگاه", "Sending to the machine"))
            .setView(holder)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو و توقف", "Cancel and stop")) { _, _ -> laserCancel = true }
            .showPersian()
        val host = sl.tcpHost
        val port = sl.tcpPort
        val grbl = sl.dialect == GcodeDialect.GRBL
        // چرخاندن گوشی نباید صفحه را از نو بسازد و دکمهٔ توقف را ببرد
        val oldOrientation = requestedOrientation
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
        Thread {
            val lines = LaserLink.readLines(f)
            val err = LaserLink.stream(host, port, lines, grbl, { a, b ->
                handler.post {
                    msg.text = AppLang.t("ارسال شد: $a از $b خط", "Sent: $a of $b lines")
                    bar.max = b
                    bar.progress = a
                }
            }, { laserCancel })
            handler.post {
                try { dlg.dismiss() } catch (_: Exception) {}
                if (isFinishing || isDestroyed) return@post
                requestedOrientation = oldOrientation
                if (err == null) {
                    Toast.makeText(this, AppLang.t("✔ همهٔ خط‌ها به دستگاه رسید", "✔ All lines reached the machine"), Toast.LENGTH_LONG).show()
                    PrintStore.addHistory(this, jobTitle(), PrintKind.LASER, AppLang.t("Wi-Fi · ${r.lines} خط", "Wi-Fi · ${r.lines} lines"))
                } else {
                    AlertDialog.Builder(this).setTitle(AppLang.t("ارسال کامل نشد", "Sending didn't finish")).setMessage(err).setPositiveButton(AppLang.t("باشه", "OK"), null).showPersian()
                }
            }
        }.start()
    }

    private fun laserOcto() {
        if (sl.octoUrl.isBlank()) {
            Toast.makeText(this, AppLang.t("نشانی و کلید OctoPrint را در بخش «ارسال به دستگاه» بنویسید", "Enter the OctoPrint address and key in the “Sending to the machine” section"), Toast.LENGTH_LONG).show()
            return
        }
        val url = sl.octoUrl
        val key = sl.octoKey
        val start = sl.octoStart
        val send: () -> Unit = { laserExport { f, r ->
            Thread {
                val err = OctoPrintClient.upload(url, key, f, start)
                handler.post {
                    Toast.makeText(this, err ?: AppLang.t("✔ G-code به OctoPrint ارسال شد", "✔ G-code was sent to OctoPrint"), Toast.LENGTH_LONG).show()
                    if (err == null) PrintStore.addHistory(this, jobTitle(), PrintKind.LASER, "OctoPrint · ${r.lines}")
                }
            }.start()
        } }
        // با «شروع خودکار» دستگاه فوراً روشن می‌شود؛ اول تأیید گرفته می‌شود
        if (!start) send()
        else AlertDialog.Builder(this)
            .setTitle(AppLang.t("کار لیزری همین حالا شروع می‌شود", "The laser job will start now"))
            .setMessage(AppLang.t("ماده درست جا افتاده، فوکوس تنظیم است، عینک ایمنی دارید و کسی مراقب دستگاه است؟", "Is the material positioned, the focus set, are you wearing eye protection and is someone watching the machine?"))
            .setPositiveButton(AppLang.t("ارسال و شروع", "Send and start")) { _, _ -> send() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun laserFrame() {
        val r = laserResult
        if (r == null) {
            Toast.makeText(this, AppLang.t("ابتدا صبر کنید تا پیش‌نمایش ساخته شود", "First wait for the preview to be built"), Toast.LENGTH_SHORT).show()
            return
        }
        val txt = LaserGen.frame(sl, r.bbox)
        if (sl.tcpHost.isNotBlank()) {
            val host = sl.tcpHost
            val port = sl.tcpPort
            val grbl = sl.dialect == GcodeDialect.GRBL
            Toast.makeText(this, AppLang.t("قاب کار به دستگاه فرستاده شد", "The job frame was sent to the machine"), Toast.LENGTH_SHORT).show()
            Thread {
                val err = LaserLink.stream(host, port, LaserLink.linesOf(txt), grbl, { _, _ -> }, { false })
                if (err != null) handler.post { Toast.makeText(this, err, Toast.LENGTH_LONG).show() }
            }.start()
        } else {
            try {
                val f = File(cacheDir, "laser_frame.${sl.dialect.ext}")
                f.writeText(txt)
                shareFile(f, "text/plain")
            } catch (e: Exception) {
                Toast.makeText(this, AppLang.t("ساخت فایل قاب ممکن نشد", "Creating the frame file wasn't possible"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // =============================================================================
    //  پریست‌ها، تاریخچه، بازنشانی
    // =============================================================================

    private fun builtinPresets(): List<Pair<String, () -> Unit>> = when (kind) {
        PrintKind.D2 -> listOf(
            AppLang.t("متعادل (پیش‌فرض)", "Balanced (default)") to { s2d = PrintSettings() },
            AppLang.t("پیش‌نویس و کم‌جوهر", "Draft and low ink") to { s2d = PrintSettings().apply { quality = Quality.DRAFT; colorMode = ColorMode.INK_SAVER; inkSaverPct = 45 } },
            AppLang.t("سند سیاه‌وسفید دورو", "Duplex black-and-white document") to { s2d = PrintSettings().apply { colorMode = ColorMode.GRAY; duplex = DuplexChoice.LONG } },
            AppLang.t("عکس باکیفیت بدون حاشیه", "High-quality borderless photo") to { s2d = PrintSettings().apply { quality = Quality.HIGH; scaleMode = ScaleMode.FILL; marginTopMm = 0f; marginBottomMm = 0f; marginLeftMm = 0f; marginRightMm = 0f } },
            AppLang.t("فشرده: ۴ صفحه در برگه", "Compact: 4 pages per sheet") to { s2d = PrintSettings().apply { layout = SheetLayout.UP4; colorMode = ColorMode.GRAY; cellBorder = true } },
            AppLang.t("کتابچهٔ فارسی", "Persian booklet") to { s2d = PrintSettings().apply { layout = SheetLayout.BOOKLET; bookletRtl = true; duplex = DuplexChoice.SHORT } }
        )
        PrintKind.D1 -> listOf(
            AppLang.t("پیش‌فرض (۶۲×۲۹ Code128)", "Default (62×29 Code128)") to { lbl = LabelSettings() },
            AppLang.t("ارسال ۱۰۰×۱۵۰", "Shipping 100×150") to { lbl = LabelSettings().apply { labelWmm = 100f; labelHmm = 150f; textSizePt = 14f } },
            AppLang.t("A4 برچسبی ۳×۸", "A4 label sheet 3×8") to { lbl = LabelSettings().apply { mode = LabelMode.SHEET; cols = 3; rows = 8; labelWmm = 64f; labelHmm = 33f; sheetMarginTopMm = 15f } }
        )
        PrintKind.D3 -> listOf(
            AppLang.t("استاندارد PLA", "Standard PLA") to { s3d = Print3DSettings() },
            AppLang.t("پیش‌نویس سریع", "Quick draft") to { s3d = Print3DSettings().apply { applyQuality(Quality3D.DRAFT); infillPct = 10; walls = 2 } },
            AppLang.t("ریز و دقیق", "Fine and precise") to { s3d = Print3DSettings().apply { applyQuality(Quality3D.FINE); infillPct = 25 } },
            AppLang.t("محکم (PETG)", "Strong (PETG)") to { s3d = Print3DSettings().apply { material = Material3D.PETG; applyMaterialDefaults(); walls = 4; infillPct = 40 } },
            AppLang.t("انعطاف‌پذیر (TPU)", "Flexible (TPU)") to { s3d = Print3DSettings().apply { material = Material3D.TPU; applyMaterialDefaults(); printSpeed = 25; retractionMm = 0.5f } }
        )
        PrintKind.LASER -> listOf(
            AppLang.t("پیش‌فرض (GRBL، میز ۴۰۰×۴۰۰)", "Default (GRBL, 400×400 bed)") to { sl = LaserSettings().also { it.source = sl.source; it.mode = sl.mode; it.imageUse = sl.imageUse; it.text = sl.text; it.codeText = sl.codeText; it.codeKind = sl.codeKind } },
            AppLang.t("حکاکی عکس روی چوب (دیود ۵ تا ۱۰ وات)", "Photo engraving on wood (5–10 W diode)") to { sl = sl.copy().also { it.imageUse = ImageUse.RASTER; it.rasterMode = RasterMode.FLOYD; it.engPowerPct = 40; it.engSpeed = 3000; it.lineIntervalMm = 0.1f } },
            AppLang.t("برش تخته سه‌لایی ۳ میلی‌متر (دیود ۱۰ وات)", "Cutting 3 mm plywood (10 W diode)") to { sl = sl.copy().also { it.cutPowerPct = 100; it.cutSpeed = 250; it.passes = 3; it.airAssist = true } },
            AppLang.t("برش اکریلیک ۳ میلی‌متر (CO2 ۴۰ وات)", "Cutting 3 mm acrylic (40 W CO2)") to { sl = sl.copy().also { it.dialect = GcodeDialect.SMOOTHIE; it.applyDialectDefaults(); it.bedX = 300; it.bedY = 200; it.cutPowerPct = 70; it.cutSpeed = 600; it.passes = 1; it.engPowerPct = 25; it.engSpeed = 6000 } },
            AppLang.t("CNC 3018 با ماژول لیزر (GRBL)", "CNC 3018 with a laser module (GRBL)") to { sl = sl.copy().also { it.dialect = GcodeDialect.GRBL; it.applyDialectDefaults(); it.bedX = 300; it.bedY = 180; it.homeFirst = true } },
            AppLang.t("پرینتر Marlin با ماژول لیزر", "Marlin printer with a laser module") to { sl = sl.copy().also { it.dialect = GcodeDialect.MARLIN; it.applyDialectDefaults(); it.bedX = 220; it.bedY = 220 } },
            AppLang.t("تست متریال (جدول توان × سرعت)", "Material test (power × speed grid)") to { sl = sl.copy().also { it.source = LaserSource.TEST } }
        )
    }

    private fun currentJson(): String = when (kind) {
        PrintKind.D2 -> PrintStore.gson.toJson(s2d)
        PrintKind.D1 -> PrintStore.gson.toJson(lbl)
        PrintKind.D3 -> PrintStore.gson.toJson(s3d)
        PrintKind.LASER -> PrintStore.gson.toJson(sl)
    }

    private fun applyJson(json: String) {
        try {
            when (kind) {
                PrintKind.D2 -> s2d = PrintStore.gson.fromJson(json, PrintSettings::class.java)
                PrintKind.D1 -> lbl = PrintStore.gson.fromJson(json, LabelSettings::class.java)
                PrintKind.D3 -> s3d = PrintStore.gson.fromJson(json, Print3DSettings::class.java)
                PrintKind.LASER -> sl = PrintStore.gson.fromJson(json, LaserSettings::class.java)
            }
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("پریست خوانده نشد", "The preset couldn't be read"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPresets() {
        val built = builtinPresets()
        val users = PrintStore.presetNames(this, kind)
        val labels = ArrayList<String>()
        labels.add(AppLang.t("💾 ذخیرهٔ تنظیمات فعلی به‌عنوان پریست…", "💾 Save the current settings as a preset…"))
        if (users.isNotEmpty()) labels.add(AppLang.t("🗑 حذف یک پریست کاربر…", "🗑 Delete a user preset…"))
        for (b in built) labels.add("★ ${b.first}")
        for (u in users) labels.add("● $u")
        val base = if (users.isNotEmpty()) 2 else 1
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پریست‌های ${kind.short}", "${kind.short} presets"))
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
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun afterPreset() {
        when (kind) {
            PrintKind.D2 -> PrintStore.save2D(this, s2d)
            PrintKind.D1 -> PrintStore.saveLabel(this, lbl)
            PrintKind.D3 -> PrintStore.save3D(this, s3d)
            PrintKind.LASER -> PrintStore.saveLaser(this, sl)
        }
        laserResult = null
        previewKey = ""
        showKind()
    }

    private fun askPresetName() {
        val e = EditText(this)
        e.hint = AppLang.t("نام پریست", "Preset name")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیرهٔ پریست", "Save preset"))
            .setView(e)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) {
                    PrintStore.savePreset(this, kind, n, currentJson())
                    Toast.makeText(this, AppLang.t("پریست «$n» ذخیره شد", "Preset “$n” saved"), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun askDeletePreset(users: List<String>) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف کدام پریست؟", "Which preset to delete?"))
            .setItems(users.toTypedArray()) { _, i ->
                PrintStore.deletePreset(this, kind, users[i])
                Toast.makeText(this, AppLang.t("حذف شد", "Deleted"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun showHistory() {
        val h = PrintStore.history(this)
        if (h.isEmpty()) {
            Toast.makeText(this, AppLang.t("هنوز چیزی چاپ نشده است", "Nothing has been printed yet"), Toast.LENGTH_SHORT).show()
            return
        }
        val df = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val lines = h.map { "${df.format(Date(it.time))}  [${it.kind}]\n${it.title}\n${it.detail}" }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تاریخچهٔ چاپ", "Print history"))
            .setItems(lines.toTypedArray(), null)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("پاک کردن تاریخچه", "Clear history")) { _, _ -> PrintStore.clearHistory(this) }
            .showPersian()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("بازنشانی", "Reset"))
            .setMessage(AppLang.t("همهٔ تنظیمات ${kind.short} به پیش‌فرض برگردد؟", "Reset all ${kind.short} settings to default?"))
            .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ ->
                when (kind) {
                    PrintKind.D2 -> s2d = PrintSettings()
                    PrintKind.D1 -> lbl = LabelSettings()
                    PrintKind.D3 -> s3d = Print3DSettings()
                    PrintKind.LASER -> sl = LaserSettings()
                }
                afterPreset()
            }
            .setNegativeButton(AppLang.t("خیر", "No"), null)
            .showPersian()
    }
}
