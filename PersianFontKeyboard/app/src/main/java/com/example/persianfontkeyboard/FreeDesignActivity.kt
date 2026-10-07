package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.sin
import kotlin.random.Random

/**
 * طراحی آزاد.
 *
 * ارتقاها نسبت به نسخهٔ قبل:
 *  - پاک‌کن، حالت تقارن، پیش‌نمایش واقعی هر قلم
 *  - حروف با ترتیب دلخواه و تکراری (مثلاً «آآ») + نوشتن متن با تبدیل خودکار به دبیره
 *  - ذخیرهٔ «پروژهٔ قابل ویرایش» و بازکردن دوبارهٔ آن از گالری
 *  - پیش‌نویس خودکار؛ با بسته‌شدن ناگهانی برنامه طراحی از بین نمی‌رود
 *  - خروجی PNG شفاف، استیکر ثابت و متحرک (WebP واقعی)، کیفیت ۱× یا ۲×
 *  - ذخیره در گالری گوشی، هشدار خروج بدون ذخیره
 *  - ساخت خروجی متحرک روی ترد پس‌زمینه، بدون مکث‌های طولانی و با ماندن فریم آخر
 */
class FreeDesignActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PROJECT = "free_design_project_dir"
        private const val PREFS = "free_design_prefs"
        private const val KEY_SCALE = "export_scale"
    }

    private lateinit var canvas: FreeDesignCanvasView
    private lateinit var scriptStrip: LinearLayout
    private lateinit var penRow: LinearLayout
    private lateinit var sliderCol: LinearLayout
    private lateinit var actionRow: LinearLayout

    private var designModeScript = true
    private var selectedScript: AncientScript = AncientScript.OLD_PERSIAN
    private val letters = ArrayList<String>()
    private var playSpeed = 1f
    private var playing = false
    private val handler = Handler(Looper.getMainLooper())
    private var playRunnable: Runnable? = null
    private var lastSaved: File? = null

    private var dirty = false
    private var bgChanged = false
    private var projectDir: File? = null
    private var projectName: String = "طراحی بدون نام"
    private var exportScale = 1

    private var playBtn: ImageButton? = null
    private var moveBtn: ImageButton? = null
    private var symBtn: Button? = null
    private val penViews = LinkedHashMap<String, Pair<View, ImageView>>()
    private val penPreviews = HashMap<String, Bitmap>()

    private val pickBg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadBackground(uri)
    }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val path = r.data?.getStringExtra(EXTRA_PROJECT)
            if (r.resultCode == RESULT_OK && path != null) {
                confirmDiscardThen { openProject(File(path)) }
            }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun markDirty() { dirty = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_free_design)

        canvas = findViewById(R.id.designCanvas)
        scriptStrip = findViewById(R.id.scriptStripInner)
        penRow = findViewById(R.id.penRow)
        sliderCol = findViewById(R.id.sliderCol)
        actionRow = findViewById(R.id.actionRow)

        exportScale = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_SCALE, 1).coerceIn(1, 2)

        findViewById<ImageButton>(R.id.btnBackFree).setOnClickListener { tryExit() }
        findViewById<ImageButton>(R.id.btnMore).setOnClickListener { showMoreMenu() }
        findViewById<ImageButton>(R.id.btnGallery).setOnClickListener {
            galleryLauncher.launch(Intent(this, FreeDesignGalleryActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnShare).setOnClickListener { shareLastOrPrompt() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { tryExit() }
        })

        canvas.letterTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        canvas.letterColor = TextColorManager.getColor(this)
        val sizeSp = TextSizeManager.get(this)
        canvas.letterSizePx = sizeSp * resources.displayMetrics.scaledDensity * 2.4f
        canvas.bgColor = color(R.attr.appSurface)
        canvas.useDefaultPenStyle = true
        canvas.penStyle = PenColorStyle.solid(TextColorManager.getColor(this))
        canvas.penSize = 18f * resources.displayMetrics.density / 2.4f + 12f
        canvas.onStrokesChanged = { markDirty() }
        canvas.onLettersMoved = { markDirty() }

        buildScriptStrip()
        buildPens()
        buildSliders()
        buildActions()
        applyMode()

        val projectPath = intent.getStringExtra(EXTRA_PROJECT)
        if (projectPath != null) {
            openProject(File(projectPath))
        } else if (savedInstanceState == null && FreeDesignStore.hasDraft(this)) {
            askRestoreDraft()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isFinishing && dirty) saveDraft()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPlay()
    }

    // ---------- خروج و پیش‌نویس ----------

    private fun hasContent(): Boolean =
        canvas.hasInk() || letters.isNotEmpty() || canvas.bgBitmap != null

    private fun finishClean() {
        FreeDesignStore.clearDraft(this)
        finish()
    }

    private fun tryExit() {
        if (!dirty || !hasContent()) {
            finishClean()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("خروج از طراحی")
            .setMessage("تغییرات ذخیره‌نشده دارید. چه کنیم؟")
            .setPositiveButton("ذخیرهٔ پروژه و خروج") { _, _ -> saveProject { finishClean() } }
            .setNeutralButton("خروج بدون ذخیره") { _, _ -> finishClean() }
            .setNegativeButton("ادامهٔ طراحی", null)
            .show()
    }

    /** اگر تغییر ذخیره‌نشده هست، قبل از جایگزینی طراحی فعلی می‌پرسد. */
    private fun confirmDiscardThen(action: () -> Unit) {
        if (!dirty || !hasContent()) {
            action()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("طراحی فعلی")
            .setMessage("طراحی فعلی ذخیره نشده است.")
            .setPositiveButton("ذخیره و ادامه") { _, _ -> saveProject { action() } }
            .setNeutralButton("ادامه بدون ذخیره") { _, _ -> action() }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun snapshotStrokes(): List<DesignStroke> =
        canvas.strokes.map { it.copy(points = it.points.toMutableList()) }

    private fun saveDraft() {
        if (!hasContent() || canvas.width <= 0 || canvas.height <= 0) return
        val strokes = snapshotStrokes()
        val bg = canvas.bgBitmap
        val dir = FreeDesignStore.draftDir(this)
        val mode = designModeScript
        val script = selectedScript
        val list = letters.toList()
        val writeBg = bgChanged || !File(dir, FreeDesignProject.BG_NAME).exists()
        thread {
            try {
                FreeDesignProject.write(dir, canvas, mode, script, list, strokes, bg, writeBg, null, false)
                FreeDesignProject.writeName(dir, "پیش‌نویس")
            } catch (_: Exception) {
            }
        }
    }

    private fun askRestoreDraft() {
        AlertDialog.Builder(this)
            .setTitle("پیش‌نویس ذخیره‌نشده")
            .setMessage("طراحی قبلی شما ذخیره نشده بود. ادامه می‌دهید؟")
            .setCancelable(false)
            .setPositiveButton("ادامهٔ طراحی قبلی") { _, _ ->
                openProject(FreeDesignStore.draftDir(this), isDraft = true)
            }
            .setNegativeButton("طراحی جدید") { _, _ -> FreeDesignStore.clearDraft(this) }
            .show()
    }

    // ---------- پروژه ----------

    private fun openProject(dir: File, isDraft: Boolean = false) {
        stopPlay()
        val ok = FreeDesignProject.load(dir, canvas) { loaded ->
            designModeScript = loaded.designMode
            selectedScript = loaded.script
            letters.clear()
            letters.addAll(loaded.letters)
            applyMode()
            buildScriptStrip()
            refreshPenSelection()
            buildSliders()
            buildActions()
            dirty = isDraft
            bgChanged = true
        }
        if (!ok) {
            Toast.makeText(this, "باز کردن پروژه ممکن نشد", Toast.LENGTH_SHORT).show()
            return
        }
        projectDir = if (isDraft) null else dir
        projectName = if (isDraft) "پیش‌نویس" else (FreeDesignProject.readName(dir) ?: "طراحی بدون نام")
    }

    private fun saveProject(afterSave: (() -> Unit)? = null) {
        if (canvas.width <= 0 || canvas.height <= 0) {
            Toast.makeText(this, "بوم هنوز آماده نیست", Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasContent()) {
            Toast.makeText(this, "چیزی برای ذخیره نیست", Toast.LENGTH_SHORT).show()
            return
        }
        stopPlay()
        if (projectDir == null) {
            askProjectName { name ->
                saveProjectNamed(name, afterSave)
            }
            return
        }
        saveProjectNamed(projectName, afterSave)
    }

    private fun askProjectName(after: (String) -> Unit) {
        val input = EditText(this).apply {
            setSingleLine(true)
            hint = "مثلاً طراحی نوروزی"
            setText(projectName.takeUnless { it == "طراحی بدون نام" } ?: "")
            setSelection(text.length)
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }
        AlertDialog.Builder(this)
            .setTitle("نام پروژه")
            .setMessage("یک نام برای طراحی ذخیره‌شده انتخاب کنید.")
            .setView(input)
            .setPositiveButton("ذخیره") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "طراحی بدون نام" }
                after(name)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun saveProjectNamed(name: String, afterSave: (() -> Unit)? = null) {
        val dir = projectDir ?: FreeDesignStore.newProjectDir(this)
        projectName = name.trim().ifEmpty { "طراحی بدون نام" }
        val strokes = snapshotStrokes()
        val bg = canvas.bgBitmap
        val writeBg = bgChanged || projectDir == null
        val list = letters.toList()
        val mode = designModeScript
        val script = selectedScript
        val thumb = try {
            canvas.renderFinal(360f / canvas.width)
        } catch (_: Throwable) {
            null
        }
        val loading = progress("در حال ذخیرهٔ پروژه…")
        thread {
            val ok = try {
                FreeDesignProject.write(dir, canvas, mode, script, list, strokes, bg, writeBg, thumb, false).also { ok ->
                    if (ok) FreeDesignProject.writeName(dir, projectName)
                }
            } catch (_: Exception) {
                false
            }
            thumb?.recycle()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                loading.dismiss()
                if (ok) {
                    projectDir = dir
                    bgChanged = false
                    dirty = false
                    FreeDesignStore.clearDraft(this)
                    Toast.makeText(this, "پروژه ذخیره شد؛ از «طراحی‌های ذخیره‌شده» قابل ویرایش است", Toast.LENGTH_LONG).show()
                    afterSave?.invoke()
                } else {
                    Toast.makeText(this, "ذخیرهٔ پروژه ناموفق بود", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun newDesign() {
        confirmDiscardThen {
            stopPlay()
            canvas.clearInk()
            letters.clear()
            canvas.letterOffsetX = 0f
            canvas.letterOffsetY = 0f
            canvas.bgBitmap = null
            canvas.bgColor = color(R.attr.appSurface)
            canvas.bgAlpha = 255
            canvas.symmetry = FreeDesignCanvasView.Symmetry.OFF
            projectDir = null
            projectName = "طراحی بدون نام"
            lastSaved = null
            dirty = false
            bgChanged = true
            FreeDesignStore.clearDraft(this)
            applyMode()
            buildScriptStrip()
            buildSliders()
            buildActions()
        }
    }

    // ---------- منوی گزینه‌ها ----------

    private fun showMoreMenu() {
        val scaleLabel = if (exportScale == 2) "کیفیت خروجی: بالا (۲×)" else "کیفیت خروجی: معمولی (۱×)"
        val items = arrayOf(
            "طراحی جدید",
            "ذخیرهٔ پروژه (قابل ویرایش بعدی)",
            "ذخیرهٔ آخرین خروجی در گالری گوشی",
            scaleLabel,
            "تنظیمات بیشتر (شفافیت قلم، فاصلهٔ حروف)"
        )
        AlertDialog.Builder(this)
            .setTitle("گزینه‌ها")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> newDesign()
                    1 -> saveProject()
                    2 -> lastSaved?.let { saveToPhone(it) }
                        ?: Toast.makeText(this, "هنوز خروجی‌ای ذخیره نکرده‌اید", Toast.LENGTH_SHORT).show()
                    3 -> {
                        exportScale = if (exportScale == 2) 1 else 2
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_SCALE, exportScale).apply()
                        Toast.makeText(
                            this,
                            if (exportScale == 2) "کیفیت بالا (۲×) فعال شد" else "کیفیت معمولی (۱×) فعال شد",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    else -> showAdvancedDialog()
                }
            }
            .show()
    }

    private fun showAdvancedDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        fun addBar(label: String, max: Int, value: Int, onChange: (Int) -> Unit) {
            box.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(color(R.attr.appText))
                setPadding(0, dp(8), 0, 0)
            })
            box.addView(SeekBar(this).apply {
                this.max = max
                progress = value.coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) onChange(p)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            })
        }
        addBar("شفافیت قلم", 255, canvas.penAlpha) { canvas.penAlpha = it.coerceAtLeast(10) }
        addBar("فاصلهٔ حروف", 100, (canvas.letterGap * 100).toInt()) {
            canvas.letterGap = it / 100f
            markDirty()
        }
        AlertDialog.Builder(this)
            .setTitle("تنظیمات بیشتر")
            .setView(box)
            .setPositiveButton("بستن", null)
            .show()
    }

    // ---------- نوار مدل / دبیره / حروف ----------

    private fun buildScriptStrip() {
        scriptStrip.removeAllViews()
        scriptStrip.addView(chip("مدل دبیره", designModeScript) {
            designModeScript = true
            applyMode()
            buildScriptStrip()
        })
        scriptStrip.addView(chip("مدل آزاد", !designModeScript) {
            designModeScript = false
            applyMode()
            buildScriptStrip()
        })
        if (designModeScript) {
            scriptStrip.addView(chip(selectedScript.title, true) { showScriptPicker() })
            scriptStrip.addView(chip(letterChipLabel(), letters.isNotEmpty()) { showLetterPicker() })
            scriptStrip.addView(chip("نوشتن متن", false) { showTypeTextDialog() })
        }
    }

    private fun letterChipLabel(): String =
        if (letters.isEmpty()) "انتخاب حرف" else "حروف (${letters.size})"

    private fun applyMode() {
        canvas.scriptMode = designModeScript
        canvas.rtlLetters = selectedScript.rtl
        canvas.letters = if (designModeScript) letters.toList() else emptyList()
        findViewById<HorizontalScrollView>(R.id.scriptStrip).visibility = View.VISIBLE
        canvas.invalidate()
    }

    private fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(if (selected) color(R.attr.appAccent) else color(R.attr.appBackground))
            setStroke(dp(1), color(R.attr.appAccent))
        }
        return TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(if (selected) color(R.attr.appOnAccent) else color(R.attr.appText))
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = bg
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
            maxLines = 1
        }
    }

    private fun showScriptPicker() {
        val scripts = AncientScript.values()
        AlertDialog.Builder(this)
            .setTitle("انتخاب دبیره")
            .setItems(scripts.map { it.title }.toTypedArray()) { _, which ->
                selectedScript = scripts[which]
                letters.clear()
                canvas.rtlLetters = selectedScript.rtl
                canvas.letterOffsetX = 0f
                canvas.letterOffsetY = 0f
                markDirty()
                applyMode()
                buildScriptStrip()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    /**
     * انتخاب حرف به‌صورت «لمس برای افزودن»: هر لمس یک حرف به انتهای ردیف اضافه می‌کند،
     * پس حرف تکراری و ترتیب دلخواه ممکن است.
     */
    private fun showLetterPicker() {
        val entries = ScriptConverter.alphabet(selectedScript).filter { it.show == null }
        val working = ArrayList(letters)
        val tf = canvas.letterTypeface

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val preview = TextView(this).apply {
            textSize = 26f
            typeface = tf
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setTextColor(color(R.attr.appText))
            textDirection = if (selectedScript.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(color(R.attr.appBackground))
                setStroke(dp(1), color(R.attr.appAccent))
            }
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        fun updatePreview() {
            preview.text = if (working.isEmpty()) "" else working.joinToString("")
            preview.hint = "حروف را لمس کنید"
        }
        updatePreview()
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))

        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        toolRow.addView(Button(this).apply {
            text = "حذف آخرین"
            isAllCaps = false
            setOnClickListener {
                if (working.isNotEmpty()) working.removeAt(working.lastIndex)
                updatePreview()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow.addView(Button(this).apply {
            text = "پاک‌کردن همه"
            isAllCaps = false
            setOnClickListener {
                working.clear()
                updatePreview()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(toolRow)

        val grid = GridLayout(this).apply { columnCount = 5 }
        for (e in entries) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(6), dp(6), dp(6))
                isClickable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), color(R.attr.appSecondaryText))
                }
                setOnClickListener {
                    working.add(e.text)
                    updatePreview()
                }
            }
            cell.addView(TextView(this).apply {
                text = e.display
                textSize = 24f
                typeface = tf
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appText))
            })
            cell.addView(TextView(this).apply {
                text = e.persian
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appSecondaryText))
                maxLines = 1
            })
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            grid.addView(cell, lp)
        }
        box.addView(ScrollView(this).apply { addView(grid) }, LinearLayout.LayoutParams(-1, dp(320)))

        AlertDialog.Builder(this)
            .setTitle(selectedScript.title)
            .setView(box)
            .setPositiveButton("تأیید") { _, _ ->
                letters.clear()
                letters.addAll(working)
                markDirty()
                applyMode()
                buildScriptStrip()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    /** متن فارسی/لاتین را می‌گیرد، با همان مبدل برنامه به دبیره برمی‌گرداند و حروفش را روی بوم می‌گذارد. */
    private fun showTypeTextDialog() {
        val input = EditText(this).apply {
            hint = "واژه را فارسی یا لاتین بنویسید"
            setSingleLine(true)
        }
        val box = LinearLayout(this).apply {
            setPadding(dp(18), dp(8), dp(18), dp(0))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("نوشتن با ${selectedScript.title}")
            .setView(box)
            .setPositiveButton("تأیید") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isEmpty()) return@setPositiveButton
                val converted = try {
                    ScriptConverter.convert(raw, selectedScript)
                } catch (_: Exception) {
                    ""
                }
                val glyphs = splitClusters(converted)
                if (glyphs.isEmpty()) {
                    Toast.makeText(this, "این متن به دبیره تبدیل نشد", Toast.LENGTH_SHORT).show()
                } else {
                    letters.clear()
                    letters.addAll(glyphs.take(40))
                    markDirty()
                    applyMode()
                    buildScriptStrip()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    /** هر نویسه به‌همراه نشانه‌های ترکیبی‌اش یک «حرف» حساب می‌شود. */
    private fun splitClusters(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val len = Character.charCount(cp)
            val piece = text.substring(i, i + len)
            val type = Character.getType(cp)
            val isMark = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()
            when {
                isMark && out.isNotEmpty() -> out[out.size - 1] = out[out.size - 1] + piece
                Character.isWhitespace(cp) -> if (out.isNotEmpty() && out.last() != " ") out.add(" ")
                else -> out.add(piece)
            }
            i += len
        }
        while (out.isNotEmpty() && out.last() == " ") out.removeAt(out.lastIndex)
        return out
    }

    // ---------- قلم‌ها ----------

    private fun penPreview(pen: DesignPen): Bitmap {
        penPreviews[pen.id]?.let { return it }
        val w = dp(64)
        val h = dp(34)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (pen.kind == PenKind.ERASER) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFECEFF1.toInt()
                style = Paint.Style.STROKE
                strokeWidth = h * 0.42f
                strokeCap = Paint.Cap.ROUND
            }
            c.drawLine(w * 0.24f, h / 2f, w * 0.76f, h / 2f, p)
        } else {
            val pts = ArrayList<StrokePoint>()
            val n = 28
            for (i in 0..n) {
                val t = i / n.toFloat()
                pts.add(
                    StrokePoint(
                        w * 0.14f + t * w * 0.72f,
                        h / 2f + sin(t * 2f * Math.PI).toFloat() * h * 0.2f,
                        i * 14L
                    )
                )
            }
            FreeDesignPens.draw(c, pts, pen, pen.preview, h * 0.2f, 255, Random(7))
        }
        penPreviews[pen.id] = bmp
        return bmp
    }

    private fun buildPens() {
        penRow.removeAllViews()
        penViews.clear()
        for (pen in FreeDesignPens.all) {
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), 0, dp(4), 0)
            }
            val img = ImageView(this).apply {
                setImageBitmap(penPreview(pen))
                setPadding(dp(2), dp(2), dp(2), dp(2))
                contentDescription = pen.title
            }
            wrap.addView(img, LinearLayout.LayoutParams(dp(68), dp(38)))
            wrap.addView(TextView(this).apply {
                text = pen.title
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appSecondaryText))
                maxLines = 1
            })
            wrap.setOnClickListener {
                canvas.pen = pen
                canvas.tool = FreeDesignCanvasView.Tool.DRAW
                updateMoveButton()
                refreshPenSelection()
            }
            penViews[pen.id] = wrap to img
            penRow.addView(wrap)
        }
        refreshPenSelection()
    }

    private fun refreshPenSelection() {
        for ((id, pair) in penViews) {
            val selected = canvas.pen.id == id
            pair.second.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0xFF9EAAB3.toInt())
                setStroke(dp(2), if (selected) color(R.attr.appAccent) else Color.TRANSPARENT)
            }
        }
    }

    // ---------- اسلایدرها ----------

    private fun buildSliders() {
        sliderCol.removeAllViews()
        fun row(label: String, max: Int, value: Int, onChange: (Int) -> Unit) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            line.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(color(R.attr.appSecondaryText))
                minWidth = dp(78)
            })
            val bar = SeekBar(this).apply {
                this.max = max
                progress = value.coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) onChange(p)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            line.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
            sliderCol.addView(line)
        }
        row("ضخامت قلم", 80, canvas.penSize.toInt().coerceIn(2, 80)) {
            canvas.penSize = it.coerceAtLeast(2).toFloat()
        }
        row("پررنگی حروف", 255, canvas.letterAlpha) {
            canvas.letterAlpha = it
            markDirty()
        }
        row("پررنگی پس‌زمینه", 255, canvas.bgAlpha) {
            canvas.bgAlpha = it
            markDirty()
        }
        row("اندازه حروف", 160, (canvas.letterSizePx / resources.displayMetrics.scaledDensity).toInt().coerceIn(16, 160)) {
            canvas.letterSizePx = it.coerceAtLeast(16) * resources.displayMetrics.scaledDensity
            markDirty()
        }
    }

    // ---------- اکشن‌ها ----------

    private fun updateMoveButton() {
        val moving = canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS
        moveBtn?.setColorFilter(if (moving) color(R.attr.appAccent) else color(R.attr.appToolbarText))
    }

    private fun symmetryLabel(): String = when (canvas.symmetry) {
        FreeDesignCanvasView.Symmetry.OFF -> "تقارن: خاموش"
        FreeDesignCanvasView.Symmetry.HORIZONTAL -> "تقارن: چپ‌وراست"
        FreeDesignCanvasView.Symmetry.VERTICAL -> "تقارن: بالا‌پایین"
        FreeDesignCanvasView.Symmetry.QUAD -> "تقارن: چهارگانه"
    }

    private fun cycleSymmetry() {
        val all = FreeDesignCanvasView.Symmetry.values()
        canvas.symmetry = all[(canvas.symmetry.ordinal + 1) % all.size]
        symBtn?.text = symmetryLabel()
    }

    private fun buildActions() {
        actionRow.removeAllViews()
        fun iconBtn(src: Int, desc: String, onClick: () -> Unit): ImageButton {
            val b = ImageButton(this).apply {
                setImageResource(src)
                contentDescription = desc
                setBackgroundResource(android.R.color.transparent)
                setColorFilter(color(R.attr.appToolbarText))
                setOnClickListener { onClick() }
            }
            actionRow.addView(b, LinearLayout.LayoutParams(dp(42), dp(42)))
            return b
        }
        fun textBtn(label: String, onClick: () -> Unit): Button {
            val b = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 11f
                setTextColor(color(R.attr.appToolbarText))
                minWidth = 0
                minHeight = 0
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener { onClick() }
            }
            actionRow.addView(b, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(4) })
            return b
        }
        iconBtn(android.R.drawable.ic_menu_revert, "واگرد") { canvas.undo() }
        iconBtn(android.R.drawable.ic_menu_rotate, "بازگرد") { canvas.redo() }
        iconBtn(android.R.drawable.ic_menu_delete, "پاک‌کن همه") { confirmClear() }
        playBtn = iconBtn(
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            "پخش"
        ) { togglePlay() }
        textBtn("سرعت ${speedLabel()}") { cycleSpeed() }
        moveBtn = iconBtn(android.R.drawable.ic_menu_edit, "جابه‌جایی حروف") {
            canvas.tool = if (canvas.tool == FreeDesignCanvasView.Tool.DRAW)
                FreeDesignCanvasView.Tool.MOVE_LETTERS else FreeDesignCanvasView.Tool.DRAW
            updateMoveButton()
            Toast.makeText(
                this,
                if (canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS) "حروف را بکشید" else "حالت نقاشی",
                Toast.LENGTH_SHORT
            ).show()
        }
        updateMoveButton()
        symBtn = textBtn(symmetryLabel()) { cycleSymmetry() }
        textBtn("رنگ قلم") { pickPenColor() }
        textBtn("رنگ حروف") { pickLetterColor() }
        textBtn("پس‌زمینه") { pickBackground() }
        textBtn("ذخیره ثابت") { saveStatic() }
        textBtn("ذخیره متحرک") { saveAnimated() }
    }

    private fun speedLabel(): String = when {
        playSpeed <= 0.26f -> "0.25x"
        playSpeed <= 0.6f -> "0.5x"
        playSpeed <= 1.1f -> "1x"
        playSpeed <= 2.1f -> "2x"
        else -> "4x"
    }

    private fun cycleSpeed() {
        playSpeed = when {
            playSpeed <= 0.26f -> 0.5f
            playSpeed <= 0.6f -> 1f
            playSpeed <= 1.1f -> 2f
            playSpeed <= 2.1f -> 4f
            else -> 0.25f
        }
        buildActions()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("پاک کردن طراحی")
            .setMessage("همهٔ ضربه‌های نقاشی پاک شود؟ حروف و پس‌زمینه می‌مانند.")
            .setPositiveButton("پاک کن") { _, _ -> canvas.clearInk() }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun togglePlay() {
        if (playing) {
            stopPlay()
            return
        }
        if (!canvas.hasInk()) {
            Toast.makeText(this, "ابتدا چیزی بکشید", Toast.LENGTH_SHORT).show()
            return
        }
        playing = true
        canvas.playing = true
        playBtn?.setImageResource(android.R.drawable.ic_media_pause)
        val duration = canvas.durationMs().coerceAtLeast(400L)
        val start = SystemClock.uptimeMillis()
        val tick = object : Runnable {
            override fun run() {
                val elapsed = ((SystemClock.uptimeMillis() - start) * playSpeed).toLong()
                if (elapsed >= duration) {
                    stopPlay()
                    return
                }
                canvas.playbackCutoff = elapsed
                canvas.invalidate()
                handler.postDelayed(this, 16)
            }
        }
        playRunnable = tick
        handler.post(tick)
    }

    private fun stopPlay() {
        playRunnable?.let { handler.removeCallbacks(it) }
        playRunnable = null
        playing = false
        if (::canvas.isInitialized) {
            canvas.playing = false
            canvas.playbackCutoff = null
            canvas.invalidate()
        }
        playBtn?.setImageResource(android.R.drawable.ic_media_play)
    }

    private fun pickPenColor() {
        val current = if (canvas.useDefaultPenStyle) null else canvas.penStyle
        FreeDesignColorDialog.show(
            this,
            FreeDesignColorDialog.Mode.PEN,
            current
        ) { style, _ ->
            if (style == null) {
                canvas.useDefaultPenStyle = true
            } else {
                canvas.useDefaultPenStyle = false
                canvas.penStyle = style
            }
            markDirty()
            canvas.invalidate()
        }
    }

    private fun pickLetterColor() {
        FreeDesignColorDialog.show(
            this,
            FreeDesignColorDialog.Mode.LETTER,
            PenColorStyle.solid(canvas.letterColor)
        ) { style, _ ->
            val selected = style ?: return@show
            if (selected.isSolid()) {
                canvas.letterColor = selected.color
                markDirty()
                canvas.invalidate()
            }
        }
    }

    private fun pickBackground() {
        val items = arrayOf("رنگ / گرادیان پس‌زمینه", "عکس از گالری", "حذف عکس پس‌زمینه")
        AlertDialog.Builder(this)
            .setTitle("پس‌زمینهٔ نمایش")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> FreeDesignColorDialog.show(
                        this,
                        FreeDesignColorDialog.Mode.BACKGROUND,
                        canvas.bgStyle,
                        canvas.bgDir
                    ) { style, dir ->
                        val selected = style ?: PenColorStyle.solid(color(R.attr.appSurface))
                        canvas.bgBitmap = null
                        canvas.bgStyle = selected
                        canvas.bgDir = dir
                        bgChanged = true
                        markDirty()
                        canvas.invalidate()
                    }
                    1 -> pickBg.launch("image/*")
                    2 -> {
                        canvas.bgBitmap = null
                        bgChanged = true
                        markDirty()
                        canvas.invalidate()
                    }
                }
            }
            .show()
    }

    private fun loadBackground(uri: Uri) {
        thread {
            val bmp = decodeScaled(uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    Toast.makeText(this, "خواندن عکس ممکن نشد", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                canvas.bgBitmap = bmp
                bgChanged = true
                markDirty()
                canvas.invalidate()
            }
        }
    }

    private fun decodeScaled(uri: Uri, maxDim: Int = 1600): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
            val opt = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) } ?: return null
            val orientation = try {
                contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.setScale(1f, -1f)
                else -> return decoded
            }
            val rot = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            if (rot !== decoded) decoded.recycle()
            rot
        } catch (_: Exception) { null }
    }

    // ---------- خروجی‌ها ----------

    private fun canvasReady(): Boolean {
        if (canvas.width <= 0 || canvas.height <= 0) {
            Toast.makeText(this, "بوم هنوز آماده نیست", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    /** کادر دور بخش‌های غیرشفاف تصویر (برای بریدن حاشیهٔ خالی استیکر). */
    private fun contentBounds(bmp: Bitmap): Rect? {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if ((row[x] ushr 24) > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val pad = (minOf(w, h) * 0.03f).toInt().coerceAtLeast(4)
        return Rect(
            (minX - pad).coerceAtLeast(0),
            (minY - pad).coerceAtLeast(0),
            (maxX + pad + 1).coerceAtMost(w),
            (maxY + pad + 1).coerceAtMost(h)
        )
    }

    private fun cropTo(bmp: Bitmap, r: Rect): Bitmap =
        Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height())

    private fun saveStatic() {
        val formats = arrayOf(
            "PNG",
            "JPEG",
            "WebP",
            "PNG شفاف (بدون پس‌زمینه)",
            "استیکر ثابت (WebP ۵۱۲×۵۱۲ شفاف)"
        )
        AlertDialog.Builder(this)
            .setTitle("ذخیره ثابت")
            .setItems(formats) { _, which -> exportStatic(which) }
            .show()
    }

    private fun exportStatic(which: Int) {
        if (!canvasReady()) return
        stopPlay()
        val loading = progress("در حال ساخت تصویر…")
        val scale = exportScale.toFloat()
        thread {
            var bmp: Bitmap? = null
            try {
                val file: File
                when (which) {
                    0, 1, 2 -> {
                        bmp = canvas.renderFinal(scale)
                        val (fmt, ext) = when (which) {
                            0 -> FreeDesignExporter.StaticFormat.PNG to "png"
                            1 -> FreeDesignExporter.StaticFormat.JPEG to "jpg"
                            else -> FreeDesignExporter.StaticFormat.WEBP to "webp"
                        }
                        file = FreeDesignStore.newFile(this, "design", ext)
                        FreeDesignExporter.saveStatic(bmp, file, fmt)
                    }
                    3 -> {
                        bmp = canvas.renderFinal(scale, transparent = true)
                        file = FreeDesignStore.newFile(this, "design_transparent", "png")
                        FreeDesignExporter.saveStatic(bmp, file, FreeDesignExporter.StaticFormat.PNG)
                    }
                    else -> {
                        val full = canvas.renderFinal(2f, transparent = true)
                        val box = contentBounds(full)
                        bmp = if (box != null) {
                            val cropped = cropTo(full, box)
                            full.recycle()
                            cropped
                        } else full
                        file = StickerUtils.saveSticker(this, bmp)
                    }
                }
                runOnUiThread { exportDone(loading, file) }
            } catch (e: OutOfMemoryError) {
                runOnUiThread { exportFailed(loading, "حافظه کافی نیست؛ کیفیت خروجی را روی «معمولی» بگذارید") }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: "ذخیره ناموفق بود") }
            } finally {
                bmp?.recycle()
            }
        }
    }

    private fun saveAnimated() {
        val formats = arrayOf("فیلم MP4", "گیف GIF", "استیکر متحرک (WebP ۵۱۲ شفاف)", "WebP متحرک")
        AlertDialog.Builder(this)
            .setTitle("ذخیره متحرک")
            .setItems(formats) { _, which ->
                val kind = when (which) {
                    0 -> FreeDesignExporter.AnimFormat.MP4
                    1 -> FreeDesignExporter.AnimFormat.GIF
                    2 -> FreeDesignExporter.AnimFormat.STICKER
                    else -> FreeDesignExporter.AnimFormat.WEBP
                }
                exportAnimated(kind)
            }
            .show()
    }

    private fun exportAnimated(kind: FreeDesignExporter.AnimFormat) {
        if (!canvasReady()) return
        if (!canvas.hasInk()) {
            Toast.makeText(this, "برای خروجی متحرک ابتدا چیزی بکشید", Toast.LENGTH_SHORT).show()
            return
        }
        stopPlay()
        val loading = progress("در حال ساخت فایل متحرک…")
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        thread {
            var frames: List<Bitmap> = emptyList()
            var use: List<Bitmap> = emptyList()
            try {
                frames = captureFrames(12, sticker)
                if (frames.isEmpty()) throw IllegalStateException("فریمی ساخته نشد")
                use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames
                val ext = when (kind) {
                    FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                    FreeDesignExporter.AnimFormat.GIF -> "gif"
                    else -> "webp"
                }
                val prefix = if (sticker) "sticker" else "anim"
                val file = FreeDesignStore.newFile(this, prefix, ext)
                if (kind == FreeDesignExporter.AnimFormat.GIF) {
                    try {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, 12, file, kind)
                    } catch (_: Exception) {
                        FreeDesignExporter.saveAnimatedGif(use, 12, file)
                    }
                } else {
                    FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, 12, file, kind)
                }
                runOnUiThread { exportDone(loading, file) }
            } catch (e: OutOfMemoryError) {
                runOnUiThread { exportFailed(loading, "حافظه کافی نیست؛ طراحی کوتاه‌تر یا ساده‌تر را امتحان کنید") }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: "ساخت فایل ناموفق بود") }
            } finally {
                frames.forEach { if (!it.isRecycled) it.recycle() }
                if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    /** فریم‌ها روی ترد پس‌زمینه ساخته می‌شوند؛ ترد اصلی قفل نمی‌شود. */
    private fun captureFrames(fps: Int, sticker: Boolean): List<Bitmap> {
        val w = canvas.width.coerceAtLeast(1)
        val h = canvas.height.coerceAtLeast(1)
        val maxW = if (sticker) 1024 else 720
        val scale = if (w > maxW) maxW / w.toFloat() else 1f
        val rw = (w * scale).toInt().and(1.inv()).coerceAtLeast(2)
        val rh = (h * scale).toInt().and(1.inv()).coerceAtLeast(2)
        val duration = canvas.durationMs().coerceAtLeast(600L)
        val maxCount = if (sticker) 48 else 96
        val count = ((duration / playSpeed) / 1000f * fps).toInt().coerceIn(8, maxCount)

        // برای استیکر همهٔ فریم‌ها به یک کادر مشترک (بر پایهٔ فریم آخر) بریده می‌شوند.
        var box: Rect? = null
        if (sticker) {
            val last = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            canvas.renderAt(Long.MAX_VALUE, last, true)
            box = contentBounds(last)
            last.recycle()
        }

        val out = ArrayList<Bitmap>(count + fps)
        for (i in 0 until count) {
            val t = if (count == 1) duration else (i * duration / (count - 1))
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            canvas.renderAt(t, bmp, sticker)
            val b = box
            if (b != null) {
                val cropped = cropTo(bmp, b)
                bmp.recycle()
                out.add(cropped)
            } else {
                out.add(bmp)
            }
        }
        // فریم آخر کمی می‌ماند تا طراحی کامل دیده شود.
        val hold = if (sticker) fps / 2 else fps
        if (out.isNotEmpty()) repeat(hold) { out.add(out.last()) }
        return out
    }

    private fun exportDone(loading: AlertDialog, file: File) {
        if (isFinishing || isDestroyed) return
        loading.dismiss()
        lastSaved = file
        val where = if (file.parentFile?.name == StickerUtils.FOLDER) "پوشهٔ استیکرها" else "«طراحی‌های ذخیره‌شده»"
        AlertDialog.Builder(this)
            .setTitle("ذخیره شد")
            .setMessage("${file.name}\nدر $where هم دیده می‌شود.")
            .setPositiveButton("اشتراک‌گذاری") { _, _ -> shareFile(file) }
            .setNeutralButton("ذخیره در گالری گوشی") { _, _ -> saveToPhone(file) }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun exportFailed(loading: AlertDialog, message: String) {
        if (isFinishing || isDestroyed) return
        loading.dismiss()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun saveToPhone(file: File) {
        if (!file.exists()) {
            Toast.makeText(this, "فایل پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }
        val ok = FreeDesignStore.saveToPhone(this, file)
        Toast.makeText(
            this,
            if (ok) "در گالری گوشی (پوشهٔ DabireIrani) ذخیره شد"
            else "در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گالری استفاده کنید",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun shareFile(file: File) {
        try {
            val intent = if (file.parentFile?.name == StickerUtils.FOLDER)
                StickerUtils.shareIntent(this, file) else FreeDesignStore.shareIntent(this, file)
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun progress(msg: String): AlertDialog {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        box.addView(ProgressBar(this))
        box.addView(TextView(this).apply {
            text = msg
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
            setTextColor(color(R.attr.appText))
        })
        return AlertDialog.Builder(this).setView(box).setCancelable(false).show()
    }

    private fun shareLastOrPrompt() {
        val file = lastSaved
        if (file != null && file.exists()) {
            shareFile(file)
        } else {
            AlertDialog.Builder(this)
                .setTitle("اشتراک")
                .setMessage("ابتدا طراحی را ذخیره کنید، سپس می‌توانید آن را به اشتراک بگذارید.")
                .setPositiveButton("ذخیره ثابت") { _, _ -> saveStatic() }
                .setNeutralButton("ذخیره متحرک") { _, _ -> saveAnimated() }
                .setNegativeButton("انصراف", null)
                .show()
        }
    }
}
