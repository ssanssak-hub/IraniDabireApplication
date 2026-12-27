package com.example.persianfontkeyboard
import android.view.ViewGroup.LayoutParams

import android.content.Context
import android.content.Intent
import com.example.persianfontkeyboard.handwriting.HandwritingCodec
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.sin
import kotlin.random.Random

/**
 * طراحی آزاد — نسخهٔ نهایی با دو دکمهٔ جدا برای قلم‌های ثابت و متحرک.
 */
class FreeDesignActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PROJECT = "free_design_project_dir"
        const val EXTRA_TEXT = "free_design_text"
        /** JSON قلمِ متن (spec، رنگ، سبک) که از ویرایشگر اصلی همراه متن می‌آید تا متن مستقل با همان قلم ساخته شود. */
        const val EXTRA_BRUSH_JSON = "free_design_brush_json"
        /** نشانی (Uri) تصویری که به‌عنوان پس‌زمینه باز شود؛ مثلاً از «سامانه قلم نوری». */
        const val EXTRA_IMAGE_URI = "free_design_image_uri"
        const val EXTRA_SCRIPT = "free_design_script"
        /** حالت «دست‌خط واژه»: بوم تمیز، بدون پیش‌نویس، و آیکون ارسال دست‌خط در نوار بالا. مقدار = واژه (می‌تواند خالی باشد). */
        const val EXTRA_HANDWRITING_WORD = "free_design_handwriting_word"
        /** دست‌خط قبلی (JSON) برای ادامهٔ ویرایش در حالت دست‌خط واژه. */
        const val EXTRA_HANDWRITING_PRELOAD = "free_design_handwriting_preload"
        /** نتیجهٔ ارسال: دست‌خط اسکن‌شده (JSON شکل برداری). */
        const val EXTRA_HANDWRITING_DATA = "free_design_handwriting_data"
        private const val PREFS = "free_design_prefs"
        private const val KEY_SCALE = "export_scale"
        private const val KEY_KB_SCRIPT = "keyboard_last_script"
        private val APP_KEYBOARD_TITLE: String get() = AppLang.t("کیبورد اپلیکیشن", "App keyboard")
        private const val MAX_LETTERS = 200
        private const val KEY_TEXT_APP_KB = "standalone_text_app_keyboard"

        private const val ANIM_FRAME_COLOR = 0xFFE040FB.toInt()
        private const val ANIM_BG_COLOR = 0x332D1052
        private const val PEN3D_FRAME_COLOR = 0xFF29B6F6.toInt()
        private const val PEN3D_STATIC_FRAME_COLOR = 0xFFAB47BC.toInt()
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
    private var moveDrawBtn: ImageButton? = null
    private var rotate3dBtn: ImageButton? = null
    private var eraserBtn: ImageButton? = null
    private var penBeforeEraser: DesignPen? = null

    private var appKeyboardMode = false
    private var handwritingMode = false

    private lateinit var kbPanel: View
    // چیدمان پویای عمودی/افقی (صفحه با چرخش دوباره ساخته نمی‌شود؛ view‌ها جابه‌جا می‌شوند)
    private var splitController: LandscapeSplitController? = null
    private lateinit var kbInfo: TextView
    private lateinit var kbInput: EditText
    private lateinit var kbView: CustomKeyboardView
    private lateinit var kbScroll: ScrollView
    private var kbLoaded = false
    private var kbLoading = false

    private var projectTextSettings = false
    private var kbStartScript: AncientScript? = null
    private var kbBlocks: List<ScriptBlock> = emptyList()

    private var savedPenVisibility = View.GONE
    private var savedSliderVisibility = View.VISIBLE
    private var savedActionVisibility = View.VISIBLE

    private var freeControlsHidden = false
    private var savedFreeScriptVisibility = View.VISIBLE
    private var savedFreePenVisibility = View.GONE
    private var savedFreeSliderVisibility = View.VISIBLE
    private var savedFreeActionVisibility = View.VISIBLE
    private var kbLetterMode = true
    private var kbInternal = false
    private var kbAdvancedTextId: Long? = null
    /** متنِ مستقلِ تازه‌ساخته؛ اگر کاربر چیزی ننوشت و کیبورد را بست، برداشته می‌شود. */
    private var kbNewTextId: Long? = null
    private var kbModeBtn: Button? = null
    private var kbColorBtn: Button? = null
    /** مقدارهای اصلی جعبهٔ ورودی؛ برای برگرداندنش پس از حالت «نامرئی» (متن مستقل). */
    private var kbInputOrigMinHeight = 0
    private var kbInputOrigPad = intArrayOf(0, 0, 0, 0)
    private var kbInputOrigMargins = intArrayOf(0, 0)
    /** کیبورد متن مستقل: true = کیبورد اپلیکیشن، false = کیبورد سیستم؛ انتخاب کاربر ذخیره می‌شود. */
    private var textUseAppKeyboard = true
    private val penViews = LinkedHashMap<String, Pair<View, ImageView>>()
    private val penPreviews = HashMap<String, Bitmap>()

    /** ★ فیلتر نوار قلم: NONE بسته، FIXED قلم‌های ثابت، ANIMATED قلم‌های متحرک. */
    private enum class PenStripFilter { NONE, FIXED, ANIMATED, PEN3D, PEN3D_STATIC, AVESTAN }
    private var penStripFilter = PenStripFilter.NONE
    private val penCatalogChangedListener: () -> Unit = {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (::canvas.isInitialized) {
                val oldId = canvas.pen.id
                val replacement = FreeDesignPens.all.firstOrNull { it.id == oldId }
                    ?: if (oldId.startsWith("anim_")) FreeDesignPens.all.firstOrNull { it.id.startsWith("anim_") }
                    else null
                if (replacement != null && replacement != canvas.pen) {
                    canvas.selectPen(replacement, useDefaultStyle = false)
                    refreshPenSelection()
                }
            }
            if (penStripFilter != PenStripFilter.NONE) buildPens()
        }
    }

    // ---------- پیش‌نمایش زندهٔ قلم‌های متحرک ----------
    private val animPreviewHandler = Handler(Looper.getMainLooper())
    private var animPreviewRunnable: Runnable? = null
    private val animPreviewBitmaps = HashMap<String, Bitmap>()
    private var animPreviewTick: Long = 0L

    // ---------- پیش‌نمایش زندهٔ قلم‌های سه‌بعدی (مدل واقعی در حال چرخش) ----------
    private val pen3dHandler = Handler(Looper.getMainLooper())
    private var pen3dRunnable: Runnable? = null
    private val pen3dBitmaps = HashMap<String, Bitmap>()

    private var materialDialog: FreeDesignMaterialDialog? = null

    private val pickMaterialFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) materialDialog?.onPicked(uris)
    }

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
        FreeDesignPens.initialize(this)
        FreeDesignNatureSettings.load(this)
        FreeDesignPens.addCatalogListener(penCatalogChangedListener)
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_free_design)
        MainMenuApply.attach(this, MenuTarget.FREE_DESIGN_UI)
        FreeDesignBrushAssets.init(this)

        // در حالت افقی بوم کنار ستون ابزارها می‌نشیند (به‌جای اینکه ابزارها کل ارتفاع را بخورند)
        splitController = LandscapeSplitController(
            root = findViewById(R.id.freeDesignRoot),
            main = findViewById(R.id.canvasHost),
            side = listOf(
                findViewById<View>(R.id.freeKbPanel),
                findViewById<View>(R.id.penScroll),
                findViewById<View>(R.id.sliderCol),
                findViewById<View>(R.id.actionScroll)
            ),
            fraction = 0.42f
        ).also { it.sync() }

        canvas = findViewById(R.id.designCanvas)
        FreeDesignMaterials.loadSettings(this).let { canvas.materialEnabled = it.enabled; canvas.materialSpec = it.spec }
        FreeDesignRelief.loadSettings(this).let { canvas.reliefEnabled = it.enabled; canvas.reliefSpec = it.spec }
        scriptStrip = findViewById(R.id.scriptStripInner)
        penRow = findViewById(R.id.penRow)
        sliderCol = findViewById(R.id.sliderCol)
        actionRow = findViewById(R.id.actionRow)
        wirePenSound()

        exportScale = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_SCALE, 1).coerceIn(1, 2)

        findViewById<ImageButton>(R.id.btnBackFree).setOnClickListener { tryExit() }
        findViewById<ImageButton>(R.id.btnToggleFreeDesignControls).setOnClickListener { toggleFreeDesignControls() }
        findViewById<ImageButton>(R.id.btnAnimatedPenSettings).setOnClickListener { showAnimatedPenSettings() }
        findViewById<ImageButton>(R.id.btnMore).setOnClickListener { showMoreMenu() }
        findViewById<ImageButton>(R.id.btnGallery).setOnClickListener {
            galleryLauncher.launch(Intent(this, FreeDesignGalleryActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnShare).setOnClickListener { shareLastOrPrompt() }
        findViewById<ImageButton>(R.id.btnPrintDesign).setOnClickListener { printDesign() }

        handwritingMode = intent.hasExtra(EXTRA_HANDWRITING_WORD)
        if (handwritingMode) {
            val hwWord = intent.getStringExtra(EXTRA_HANDWRITING_WORD).orEmpty()
            // خودِ واژه با فونت پیش‌فرض اپلیکیشن نوشته می‌شود، نه فونت گوشی
            findViewById<TextView>(R.id.freeDesignTitle).text =
                if (hwWord.isBlank()) AppLang.t("دست‌خط واژه", "Word handwriting")
                else com.example.persianfontkeyboard.handwriting.HandwritingUi
                    .labelWithAppFontWord(this, AppLang.t("دست‌خط: ", "Handwriting: "), hwWord)
            findViewById<ImageButton>(R.id.btnSendHandwriting).apply {
                visibility = View.VISIBLE
                setOnClickListener { sendHandwriting() }
            }
        }


        // ★ آیکون‌های واگرد و بازگرد در نوار بالا
        val btnTopUndo = findViewById<ImageButton>(R.id.btnTopUndo)
        val btnTopRedo = findViewById<ImageButton>(R.id.btnTopRedo)

        btnTopUndo.setImageDrawable(
            FreeDesignIcons.icon(
                this,
                FreeDesignIcons.Icon.UNDO,
                color(R.attr.appToolbarText),
                sizeDp = 24
            )
        )
        btnTopRedo.setImageDrawable(
            FreeDesignIcons.icon(
                this,
                FreeDesignIcons.Icon.REDO,
                color(R.attr.appToolbarText),
                sizeDp = 24
            )
        )

        btnTopUndo.setOnClickListener { canvas.undo() }
        btnTopRedo.setOnClickListener { canvas.redo() }

        // ★ نوار بالای پویا: آیکون‌هایی که در پهنای صفحه جا نشوند به منوی «گزینه‌ها» می‌روند
        topBar = FreeDesignTopBar(this, findViewById(R.id.freeTopBar), findViewById(R.id.freeDesignTitle), PREFS)
            .add(FreeDesignTopBar.Item("undo", AppLang.t("واگرد", "Undo"), btnTopUndo, 100))
            .add(FreeDesignTopBar.Item("redo", AppLang.t("بازگرد", "Redo"), btnTopRedo, 90))
            .add(FreeDesignTopBar.Item("send_handwriting", AppLang.t("ارسال دست‌خط به واژه با دست‌خط", "Send handwriting to Word in Handwriting"),
                findViewById(R.id.btnSendHandwriting), 95) { handwritingMode })
            .add(FreeDesignTopBar.Item("share", AppLang.t("اشتراک", "Share"), findViewById(R.id.btnShare), 70))
            .add(FreeDesignTopBar.Item("print", AppLang.t("چاپ", "Print"), findViewById(R.id.btnPrintDesign), 75))
            .add(FreeDesignTopBar.Item("gallery", AppLang.t("طراحی‌های ذخیره‌شده", "Saved designs"), findViewById(R.id.btnGallery), 60))
            .add(FreeDesignTopBar.Item("toggle_controls", AppLang.t("نمایش یا مخفی کردن ابزارهای طراحی", "Show or hide design tools"),
                findViewById(R.id.btnToggleFreeDesignControls), 50))
            .add(FreeDesignTopBar.Item("pen_settings", AppLang.t("تنظیمات قلم متحرک", "Animated pen settings"),
                findViewById(R.id.btnAnimatedPenSettings), 40))
        topBar.refresh()
        
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::kbPanel.isInitialized && kbPanel.visibility == View.VISIBLE) closeKeyboardPanel() else tryExit()
            }
        })

        canvas.letterTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        canvas.letterColor = TextColorManager.getColor(this)
        canvas.textSettings = TextSettings.load(this)
        val sizeSp = TextSizeManager.get(this)
        canvas.letterSizePx = sizeSp * resources.displayMetrics.scaledDensity * 2.4f
        canvas.bgColor = color(R.attr.appSurface)
        canvas.useDefaultPenStyle = true
        canvas.penStyle = PenColorStyle.solid(TextColorManager.getColor(this))
        canvas.penSize = 18f * resources.displayMetrics.density / 2.4f + 12f
        canvas.onStrokesChanged = { markDirty() }
        canvas.onLettersMoved = { markDirty() }
        canvas.onToolChanged = { buildActions() }
        canvas.onMessage = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); buildActions() }
        canvas.onTextTapped = { obj ->
            // وقتی همین متن در حال نوشتن است، لمسش منوی ویرایش نمی‌آورد
            val editingThis = ::kbPanel.isInitialized && kbPanel.visibility == View.VISIBLE && kbAdvancedTextId == obj.id
            if (!editingThis) showTextActions(obj)
        }

        buildScriptStrip()
        // نوار قلم در ابتدا بسته است
        findViewById<View>(R.id.penScroll).visibility = View.GONE
        buildSliders()
        buildActions()
        applyMode()
        setupKeyboardPanel()

        val incomingText = intent.getStringExtra(EXTRA_TEXT)
        val incomingScript = intent.getStringExtra(EXTRA_SCRIPT)
        val incomingBrush = intent.getStringExtra(EXTRA_BRUSH_JSON)
        val applyIncoming: () -> Unit = {
            if (!incomingText.isNullOrBlank()) {
                if (!incomingBrush.isNullOrBlank()) applyIncomingBrushText(incomingText, incomingBrush)
                else applyIncomingText(incomingText, incomingScript)
            }
        }

        val projectPath = intent.getStringExtra(EXTRA_PROJECT)
        if (projectPath != null) {
            openProject(File(projectPath))
        } else if (handwritingMode) {
            preloadHandwriting(intent.getStringExtra(EXTRA_HANDWRITING_PRELOAD))
        } else if (savedInstanceState == null && FreeDesignStore.hasDraft(this)) {
            askRestoreDraft(applyIncoming)
        } else if (savedInstanceState == null) {
            applyIncoming()
        }

        if (savedInstanceState == null) {
            intent.getStringExtra(EXTRA_IMAGE_URI)?.let { loadBackground(Uri.parse(it)) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::canvas.isInitialized && !projectTextSettings) canvas.textSettings = TextSettings.load(this)
        if (::canvas.isInitialized) { canvas.removeCallbacks(ambientPoll); canvas.post(ambientPoll) }
        if (findViewById<View>(R.id.penScroll)?.visibility == View.VISIBLE
            && penStripFilter == PenStripFilter.ANIMATED
        ) startAnimatedPreviews()
        if (findViewById<View>(R.id.penScroll)?.visibility == View.VISIBLE
            && penStripFilter == PenStripFilter.PEN3D
        ) startPen3DPreviews()
    }

    override fun onPause() {
        super.onPause()
        if (::canvas.isInitialized) canvas.removeCallbacks(ambientPoll)
        PenSoundPlayer.stopAmbient(System.identityHashCode(this))
        PenSoundPlayer.stopAll()
        stopAnimatedPreviews()
        stopPen3DPreviews()
    }

    override fun onStop() {
        super.onStop()
        if (!isFinishing && dirty) saveDraft()
    }

    override fun onDestroy() {
        FreeDesignPens.removeCatalogListener(penCatalogChangedListener)
        stopAnimatedPreviews()
        stopPen3DPreviews()
        for (b in animPreviewBitmaps.values) if (!b.isRecycled) b.recycle()
        animPreviewBitmaps.clear()
        for (b in pen3dBitmaps.values) if (!b.isRecycled) b.recycle()
        pen3dBitmaps.clear()
        stopPlay()
        super.onDestroy()
    }

    // ---------- خروج و پیش‌نویس ----------

    private fun hasContent(): Boolean =
        canvas.hasInk() || letters.isNotEmpty() || canvas.bgBitmap != null ||
            canvas.textObjects.isNotEmpty()

    /**
     * «ارسال دست‌خط»: ضربه‌های بوم را اسکن می‌کند (شکل برداری، نه عکس؛ پاک‌کن هم اعمال می‌شود)
     * و به صفحهٔ واژه با دست‌خط برمی‌گرداند.
     */
    private fun sendHandwriting() {
        val shape = HandwritingCodec.fromDesignStrokes(snapshotStrokes())
        if (shape == null) {
            Toast.makeText(this, AppLang.t("هنوز چیزی ننوشته‌اید.", "You haven't written anything yet."), Toast.LENGTH_SHORT).show()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(EXTRA_HANDWRITING_DATA, HandwritingCodec.encode(shape)))
        dirty = false
        finish()
    }

    /** دست‌خط ذخیره‌شده را برای ادامهٔ ویرایش روی بوم می‌گذارد. */
    private fun preloadHandwriting(json: String?) {
        val shape = HandwritingCodec.decode(json) ?: return
        canvas.runWhenSized {
            val cw = canvas.width.toFloat()
            val ch = canvas.height.toFloat()
            val scale = minOf(cw * 0.9f / shape.w, ch * 0.9f / shape.h)
            val ox = (cw - shape.w * scale) / 2f
            val oy = (ch - shape.h * scale) / 2f
            val t0 = android.os.SystemClock.uptimeMillis()
            val list = ArrayList<DesignStroke>()
            for ((i, st) in shape.strokes.withIndex()) {
                val pts = ArrayList<StrokePoint>()
                for (k in 0 until st.pointCount) {
                    pts.add(StrokePoint(ox + st.pts[k * 2] * scale, oy + st.pts[k * 2 + 1] * scale, t0 + i * 400L + k * 8L, 1f))
                }
                list.add(
                    DesignStroke(
                        points = pts, penId = FreeDesignPens.default.id, color = st.color,
                        size = st.width * scale, alpha = canvas.penAlpha, seed = i + 1,
                        startTime = t0 + i * 400L, group = i + 1, layerId = canvas.activeLayerId,
                        style = PenColorStyle.solid(st.color)
                    )
                )
            }
            canvas.replaceStrokes(list)
        }
    }

    private fun finishClean() {
        if (!handwritingMode) FreeDesignStore.clearDraft(this)
        finish()
    }

    private fun tryExit() {
        if (!dirty || !hasContent()) {
            finishClean()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("خروج از طراحی", "Exit design"))
            .setMessage(AppLang.t("تغییرات ذخیره‌نشده دارید. چه کنیم؟", "You have unsaved changes. What should we do?"))
            .setPositiveButton(AppLang.t("ذخیرهٔ پروژه و خروج", "Save project and exit")) { _, _ -> saveProject { finishClean() } }
            .setNeutralButton(AppLang.t("خروج بدون ذخیره", "Exit without saving")) { _, _ -> finishClean() }
            .setNegativeButton(AppLang.t("ادامهٔ طراحی", "Continue designing"), null)
            .showStyled()
    }

    private fun confirmDiscardThen(action: () -> Unit) {
        if (!dirty || !hasContent()) {
            action()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("طراحی فعلی", "Current design"))
            .setMessage(AppLang.t("طراحی فعلی ذخیره نشده است.", "The current design isn't saved."))
            .setPositiveButton(AppLang.t("ذخیره و ادامه", "Save and continue")) { _, _ -> saveProject { action() } }
            .setNeutralButton(AppLang.t("ادامه بدون ذخیره", "Continue without saving")) { _, _ -> action() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun snapshotStrokes(): List<DesignStroke> =
        canvas.strokes.map { it.copy(points = it.points.toMutableList()) }

    private fun saveDraft() {
        if (handwritingMode) return
        if (!hasContent() || canvas.width <= 0 || canvas.height <= 0) return
        val strokes = snapshotStrokes()
        val bg = canvas.bgBitmap
        val dir = FreeDesignStore.draftDir(this)
        val mode = designModeScript
        val script = selectedScript
        val list = letters.toList()
        val writeBg = bgChanged || !File(dir, FreeDesignProject.BG_NAME).exists()
        val appKb = appKeyboardMode
        thread {
            try {
                FreeDesignProject.write(dir, canvas, mode, script, list, strokes, bg, writeBg, null, appKb)
                FreeDesignProject.writeName(dir, AppLang.t("پیش‌نویس", "Draft"))
            } catch (_: Exception) {
            }
        }
    }

    private fun askRestoreDraft(after: (() -> Unit)? = null) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پیش‌نویس ذخیره‌نشده", "Unsaved draft"))
            .setMessage(AppLang.t("طراحی قبلی شما ذخیره نشده بود. ادامه می‌دهید؟", "Your previous design wasn't saved. Continue it?"))
            .setCancelable(false)
            .setPositiveButton(AppLang.t("ادامهٔ طراحی قبلی", "Continue the previous design")) { _, _ ->
                openProject(FreeDesignStore.draftDir(this), isDraft = true, after = after)
            }
            .setNegativeButton(AppLang.t("طراحی جدید", "New design")) { _, _ ->
                FreeDesignStore.clearDraft(this)
                after?.invoke()
            }
            .showStyled()
    }

    // ---------- پروژه ----------

    private fun openProject(dir: File, isDraft: Boolean = false, after: (() -> Unit)? = null) {
        stopPlay()
        closeKeyboardPanel()
        val ok = FreeDesignProject.load(dir, canvas) { loaded ->
            designModeScript = loaded.designMode
            selectedScript = loaded.script
            appKeyboardMode = loaded.useAppFont
            letters.clear()
            letters.addAll(loaded.letters)
            applyMode()
            buildScriptStrip()
            refreshPenSelection()
            buildSliders()
            buildActions()
            dirty = isDraft
            bgChanged = true
            projectTextSettings = true
            after?.invoke()
        }
        if (!ok) {
            Toast.makeText(this, AppLang.t("باز کردن پروژه ممکن نشد", "The project couldn't be opened"), Toast.LENGTH_SHORT).show()
            return
        }
        projectDir = if (isDraft) null else dir
        projectName = if (isDraft) AppLang.t("پیش‌نویس", "Draft") else (FreeDesignProject.readName(dir) ?: "طراحی بدون نام")
    }

    private fun saveProject(afterSave: (() -> Unit)? = null) {
        if (canvas.width <= 0 || canvas.height <= 0) {
            Toast.makeText(this, AppLang.t("بوم هنوز آماده نیست", "The canvas isn't ready yet"), Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasContent()) {
            Toast.makeText(this, AppLang.t("چیزی برای ذخیره نیست", "There is nothing to save"), Toast.LENGTH_SHORT).show()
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
            hint = AppLang.t("مثلاً طراحی نوروزی", "For example a Nowruz design")
            setText(projectName.takeUnless { it == "طراحی بدون نام" } ?: "")
            setSelection(text.length)
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نام پروژه", "Project name"))
            .setMessage(AppLang.t("یک نام برای طراحی ذخیره‌شده انتخاب کنید.", "Choose a name for the saved design."))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "طراحی بدون نام" }
                after(name)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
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
        val appKb = appKeyboardMode
        val loading = progress(AppLang.t("در حال ذخیرهٔ پروژه…", "Saving the project…"))
        thread {
            val ok = try {
                FreeDesignProject.write(dir, canvas, mode, script, list, strokes, bg, writeBg, thumb, appKb).also { ok ->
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
                    Toast.makeText(this, AppLang.t("پروژه ذخیره شد؛ از «طراحی‌های ذخیره‌شده» قابل ویرایش است", "Project saved; you can edit it from “Saved designs”"), Toast.LENGTH_LONG).show()
                    afterSave?.invoke()
                } else {
                    Toast.makeText(this, AppLang.t("ذخیرهٔ پروژه ناموفق بود", "Saving the project failed"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun newDesign() {
        confirmDiscardThen {
            stopPlay()
            closeKeyboardPanel()
            canvas.clearInk()
            canvas.fillBitmap?.takeIf { !it.isRecycled }?.recycle()
            canvas.fillBitmap = null
            canvas.clearAdvancedObjects()
            canvas.clearHistory()
            canvas.resetLayers()
            canvas.resetGuides()
            canvas.aspectRatio = 0f
            canvas.tool = FreeDesignCanvasView.Tool.DRAW
            letters.clear()
            canvas.letterOffsetX = 0f
            canvas.letterOffsetY = 0f
            canvas.bgBitmap = null
            canvas.bgColor = color(R.attr.appSurface)
            canvas.bgAlpha = 255
            canvas.symmetry = FreeDesignCanvasView.Symmetry.OFF
            projectTextSettings = false
            canvas.textSettings = TextSettings.load(this)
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

    private lateinit var topBar: FreeDesignTopBar

    private fun showMoreMenu() {
        val scaleLabel = if (exportScale == 2) AppLang.t("کیفیت خروجی: بالا (۲×)", "Output quality: high (2×)") else AppLang.t("کیفیت خروجی: معمولی (۱×)", "Output quality: normal (1×)")
        // آیکون‌هایی که در نوار بالا جا نشده‌اند (یا کاربر به منو فرستاده) اول لیست می‌آیند
        val entries = ArrayList<Pair<String, () -> Unit>>()
        fun entry(label: String, action: () -> Unit) {
            entries.add(Pair(label, action))
        }
        topBar.overflowItems().forEach { item ->
            entry(item.label) { item.view.performClick() }
        }
        entry(AppLang.t("طراحی جدید", "New design")) { newDesign() }
        entry(AppLang.t("ذخیرهٔ پروژه (قابل ویرایش بعدی)", "Save project (editable later)")) { saveProject() }
        entry(AppLang.t("ذخیرهٔ آخرین خروجی در گالری گوشی", "Save the latest output to the phone gallery")) {
            lastSaved?.let { saveToPhone(it) }
                ?: Toast.makeText(this, AppLang.t("هنوز خروجی‌ای ذخیره نکرده‌اید", "You haven't saved any output yet"), Toast.LENGTH_SHORT).show()
        }
        entry(scaleLabel) {
            exportScale = if (exportScale == 2) 1 else 2
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_SCALE, exportScale).apply()
            Toast.makeText(
                this,
                if (exportScale == 2) AppLang.t("کیفیت بالا (۲×) فعال شد", "High quality (2×) enabled") else AppLang.t("کیفیت معمولی (۱×) فعال شد", "Normal quality (1×) enabled"),
                Toast.LENGTH_SHORT
            ).show()
        }
        entry(AppLang.t("حالت کتیبه (خروجی عمودی سنگی)", "Inscription mode (vertical stone output)")) { showInscriptionDialog() }
        entry(AppLang.t("تنظیمات بیشتر (شفافیت قلم، فاصلهٔ حروف)", "More settings (pen opacity, letter spacing)")) { showAdvancedDialog() }
        entry(AppLang.t("چیدمان نوار بالا (انتخاب آیکون‌های نوار)", "Top bar layout (choose the bar's icons)")) { topBar.showCustomizeDialog() }

        AlertDialog.Builder(this)
            .setTitle(AppLang.t("گزینه‌ها", "Options"))
            .setItems(entries.map { it.first }.toTypedArray()) { _, which -> entries[which].second() }
            .showStyled()
    }

    private fun showInscriptionDialog() {
        val source = when {
            letters.isNotEmpty() -> letters.joinToString("")
            canvas.textObjects.isNotEmpty() -> canvas.textObjects.joinToString("") { it.text }
            else -> ""
        }
        val input = EditText(this).apply {
            hint = AppLang.t("متن کتیبه (دبیره)", "Inscription text (script)")
            setText(source)
            textDirection = AppLang.textDirection
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حالت کتیبه", "Inscription mode"))
            .setView(input)
            .setPositiveButton(AppLang.t("عمودی کلاسیک", "Classic vertical")) { _, _ -> exportInscription(input.text.toString(), true) }
            .setNeutralButton(AppLang.t("دوستونه", "Two columns")) { _, _ -> exportInscription(input.text.toString(), false) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun exportInscription(raw: String, vertical: Boolean) {
        val t = raw.trim()
        if (t.isEmpty()) {
            Toast.makeText(this, AppLang.t("متن خالی است", "The text is empty"), Toast.LENGTH_SHORT).show()
            return
        }
        val tf = canvas.letterTypeface
        val bmp = InscriptionRenderer.render(
            text = t,
            typeface = tf,
            width = 720,
            height = 1280,
            vertical = vertical
        )
        thread {
            try {
                val dir = File(cacheDir, "inscription").apply { mkdirs() }
                val file = File(dir, "katibe_${System.currentTimeMillis()}.png")
                java.io.FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                runOnUiThread {
                    lastSaved = file
                    Toast.makeText(this, AppLang.t("کتیبه ساخته شد", "Inscription created"), Toast.LENGTH_SHORT).show()
                    saveToPhone(file)
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, AppLang.t("خطا در ساخت کتیبه", "Error creating the inscription"), Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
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
        addBar(AppLang.t("شفافیت قلم", "Pen opacity"), 255, canvas.penAlpha) { canvas.penAlpha = it.coerceAtLeast(10) }
        addBar(AppLang.t("فاصلهٔ حروف (صفر = اتصال طبیعی حروف)", "Letter spacing (0 = natural letter joining)"), 100, (canvas.letterGap * 100).toInt()) {
            canvas.letterGap = it / 100f
            markDirty()
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تنظیمات بیشتر", "More settings"))
            .setView(box)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ---------- نوار مدل / دبیره / حروف ----------

    private fun toggleFreeDesignControls() {
        val script = findViewById<View>(R.id.scriptStrip)
        val pens = findViewById<View>(R.id.penScroll)
        val sliders = findViewById<View>(R.id.sliderCol)
        val actions = findViewById<View>(R.id.actionScroll)
        val kbOpen = ::kbPanel.isInitialized && kbPanel.visibility == View.VISIBLE

        if (!freeControlsHidden) {
            // وقتی پنل کیبورد باز است، مقدار واقعی نمایش ابزارها را همان پنل نگه داشته است
            savedFreeScriptVisibility = script.visibility
            savedFreePenVisibility = if (kbOpen) savedPenVisibility else pens.visibility
            savedFreeSliderVisibility = if (kbOpen) savedSliderVisibility else sliders.visibility
            savedFreeActionVisibility = if (kbOpen) savedActionVisibility else actions.visibility
            script.visibility = View.GONE
            pens.visibility = View.GONE
            sliders.visibility = View.GONE
            actions.visibility = View.GONE
            freeControlsHidden = true
        } else {
            script.visibility = savedFreeScriptVisibility
            if (kbOpen) {
                // پنل کیبورد هنوز باز است؛ با بستن آن، ابزارها به حالت قبلی برمی‌گردند
                savedPenVisibility = savedFreePenVisibility
                savedSliderVisibility = savedFreeSliderVisibility
                savedActionVisibility = savedFreeActionVisibility
            } else {
                pens.visibility = savedFreePenVisibility
                sliders.visibility = savedFreeSliderVisibility
                actions.visibility = savedFreeActionVisibility
            }
            freeControlsHidden = false
        }

        val button = findViewById<ImageButton>(R.id.btnToggleFreeDesignControls)
        button.setImageDrawable(
            FreeDesignIcons.icon(
                this,
                if (freeControlsHidden) FreeDesignIcons.Icon.VIEW_OFF else FreeDesignIcons.Icon.VIEW,
                color(R.attr.appToolbarText),
                sizeDp = 24
            )
        )
        button.contentDescription = if (freeControlsHidden)
            AppLang.t("نمایش ابزارهای طراحی", "Show design tools") else AppLang.t("مخفی کردن ابزارهای طراحی", "Hide design tools")
    }

    private fun buildScriptStrip() {
        scriptStrip.removeAllViews()
        scriptStrip.addView(chip(AppLang.t("مدل دبیره", "Script model"), designModeScript) {
            closeKeyboardPanel()
            designModeScript = true
            applyMode()
            buildScriptStrip()
        })
        scriptStrip.addView(chip(AppLang.t("مدل آزاد", "Free model"), !designModeScript) {
            closeKeyboardPanel()
            designModeScript = false
            applyMode()
            buildScriptStrip()
        })
        if (designModeScript) {
            scriptStrip.addView(chip(if (appKeyboardMode) APP_KEYBOARD_TITLE else selectedScript.title, true) { showScriptPicker() })
            scriptStrip.addView(chip(letterChipLabel(), letters.isNotEmpty()) { showLetterPicker() })
            scriptStrip.addView(chip(AppLang.t("نوشتن متن", "Write text"), false) { showTypeTextDialog() })
        }
    }

    private fun letterChipLabel(): String =
        if (letters.isEmpty()) AppLang.t("انتخاب حرف", "Choose letter") else AppLang.t("حروف (${letters.size})", "Letters (${letters.size})")

    private fun computeRtl(): Boolean {
        if (!appKeyboardMode) return selectedScript.rtl
        var strongRtl = false
        var strongLtr = false
        for (cluster in letters) {
            if (cluster.isEmpty()) continue
            val cp = cluster.codePointAt(0)
            if (cp in BookPahlavi.PRIVATE_RANGE) {
                strongRtl = true
                continue
            }
            when (Character.getDirectionality(cp).toInt()) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt() -> strongRtl = true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() -> strongLtr = true
            }
        }
        return when {
            strongRtl -> true
            strongLtr -> false
            else -> if (::kbView.isInitialized) UnicodeScripts.isRtl(kbView.currentScript()) else true
        }
    }

    private fun applyMode() {
        canvas.scriptMode = designModeScript
        canvas.rtlLetters = computeRtl()
        canvas.letters = if (designModeScript) letters.toList() else emptyList()
        if (!freeControlsHidden) {
            findViewById<HorizontalScrollView>(R.id.scriptStrip).visibility = View.VISIBLE
        }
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
        val titles = scripts.map { it.title } + APP_KEYBOARD_TITLE
        val currentIndex = if (appKeyboardMode) scripts.size else scripts.indexOf(selectedScript)
        val shown = titles.mapIndexed { i, s -> if (i == currentIndex) "✓  $s" else s }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("انتخاب دبیره", "Choose script"))
            .setItems(shown.toTypedArray()) { _, which ->
                val doApply = {
                    closeKeyboardPanel()
                    if (which >= scripts.size) {
                        appKeyboardMode = true
                        kbStartScript = null
                    } else {
                        appKeyboardMode = false
                        selectedScript = scripts[which]
                    }
                    letters.clear()
                    canvas.letterOffsetX = 0f
                    canvas.letterOffsetY = 0f
                    markDirty()
                    applyMode()
                    buildScriptStrip()
                }
                val same = if (which >= scripts.size) appKeyboardMode
                else (!appKeyboardMode && selectedScript == scripts[which])
                if (same) return@setItems
                if (letters.isEmpty()) {
                    doApply()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle(AppLang.t("تغییر دبیره", "Change script"))
                        .setMessage(AppLang.t("با عوض‌کردن دبیره، حروف فعلی پاک می‌شوند. ادامه می‌دهید؟", "Changing the script clears the current letters. Continue?"))
                        .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> doApply() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showStyled()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showLetterPicker() {
        if (appKeyboardMode) {
            openKeyboardPanel(letterMode = true)
            return
        }
        val entries = ScriptConverter.alphabet(selectedScript).filter { it.show == null }
        val working = ArrayList(letters)
        val original = letters.toList()
        val wasDirty = dirty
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
        fun updatePreview(applyToCanvas: Boolean = true) {
            preview.text = if (working.isEmpty()) "" else working.joinToString("")
            preview.hint = AppLang.t("حروف را لمس کنید", "Tap the letters")
            if (!applyToCanvas) return
            letters.clear()
            letters.addAll(working)
            markDirty()
            applyMode()
        }
        updatePreview(applyToCanvas = false)
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))

        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        toolRow.addView(Button(this).apply {
            text = AppLang.t("حذف آخرین", "Delete last")
            isAllCaps = false
            setOnClickListener {
                if (working.isNotEmpty()) working.removeAt(working.lastIndex)
                updatePreview()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow.addView(Button(this).apply {
            text = AppLang.t("پاک‌کردن همه", "Clear all")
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

        fun restoreOriginal() {
            letters.clear()
            letters.addAll(original)
            dirty = wasDirty
            applyMode()
            buildScriptStrip()
        }

        AlertDialog.Builder(this)
            .setTitle(selectedScript.title)
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                letters.clear()
                letters.addAll(working)
                markDirty()
                applyMode()
                buildScriptStrip()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> restoreOriginal() }
            .setNeutralButton(AppLang.t("کیبورد اپلیکیشن", "App keyboard")) { _, _ ->
                letters.clear()
                letters.addAll(working)
                switchToAppKeyboard(letterMode = true)
            }
            .setOnCancelListener { restoreOriginal() }
            .showStyled()
    }

    private fun isPlainText(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val us = Character.UnicodeScript.of(cp)
            val ok = us == Character.UnicodeScript.LATIN || us == Character.UnicodeScript.ARABIC ||
                us == Character.UnicodeScript.COMMON || us == Character.UnicodeScript.INHERITED
            if (!ok) return false
            i += Character.charCount(cp)
        }
        return true
    }

    private fun showTypeTextDialog() {
        if (appKeyboardMode) {
            openKeyboardPanel(letterMode = false)
            return
        }
        val input = EditText(this).apply {
            hint = AppLang.t("واژه را فارسی یا لاتین بنویسید", "Write the word in Persian or Latin")
            typeface = canvas.letterTypeface
            textSize = 20f
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.END
            textDirection = AppLang.textDirection
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(0))
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(TextView(this@FreeDesignActivity).apply {
                text = AppLang.t("برای معادل‌سازی دقیق‌تر از خط لاتین استفاده کنید. اگر می‌خواهید مستقیم با نویسه‌های خود دبیره بنویسید، «کیبورد اپلیکیشن» را بزنید.", "For more accurate matching use Latin script. If you want to write directly with the script's own characters, tap “App keyboard”.")
                textSize = 11f
                setTextColor(color(R.attr.appSecondaryText))
                setPadding(0, dp(6), 0, 0)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("نوشتن با ${selectedScript.title}", "Writing with ${selectedScript.title}"))
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "Confirm"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .setNeutralButton(AppLang.t("کیبورد اپلیکیشن", "App keyboard")) { _, _ -> switchToAppKeyboard(letterMode = false) }
            .create()
        dialog.showStyled()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val raw = input.text.toString().trim()
            if (raw.isEmpty()) {
                Toast.makeText(this, AppLang.t("متنی نوشته نشده است", "No text was written"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val converted = if (isPlainText(raw)) {
                try {
                    ScriptConverter.convert(raw, selectedScript)
                } catch (_: Exception) {
                    ""
                }
            } else raw
            val glyphs = splitClusters(converted)
            if (glyphs.isEmpty()) {
                Toast.makeText(this, AppLang.t("این متن به دبیره تبدیل نشد", "This text couldn't be converted to the script"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (glyphs.size > MAX_LETTERS) {
                Toast.makeText(this, AppLang.t("فقط $MAX_LETTERS حرف اول درج شد", "Only the first $MAX_LETTERS letters were inserted"), Toast.LENGTH_SHORT).show()
            }
            if (letters.isEmpty() && canvas.textObjects.isEmpty()) {
                letters.clear()
                letters.addAll(glyphs.take(MAX_LETTERS))
                applyMode()
            } else {
                canvas.addTextObject(converted.take(400))
            }
            markDirty()
            applyMode()
            buildScriptStrip()
            dialog.dismiss()
        }
    }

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
                cp == 0x202E || cp == 0x202C -> Unit
                isMark && out.isNotEmpty() -> out[out.size - 1] = out[out.size - 1] + piece
                cp == '\n'.code -> out.add("\n")
                Character.isWhitespace(cp) -> if (out.isNotEmpty() && out.last() != " " && out.last() != "\n") out.add(" ")
                else -> out.add(piece)
            }
            i += len
        }
        while (out.isNotEmpty() && (out.last() == " " || out.last() == "\n")) out.removeAt(out.lastIndex)
        return out
    }

    // ---------- کیبورد اپلیکیشن ----------

    private fun scriptRanges(script: AncientScript): List<IntRange> = when (script) {
        AncientScript.OLD_PERSIAN -> listOf(0x103A0..0x103DF)
        AncientScript.AVESTAN -> listOf(0x10B00..0x10B3F, 0xFBCE..0xFBCE)
        AncientScript.INSCR_PARTHIAN -> listOf(0x10B40..0x10B5F)
        AncientScript.INSCR_PAHLAVI -> listOf(0x10B60..0x10B7F)
        AncientScript.PSALTER_PAHLAVI -> listOf(0x10B80..0x10BAF)
        AncientScript.MANICHAEAN -> listOf(0x10AC0..0x10AFF)
        AncientScript.IMPERIAL_ARAMAIC -> listOf(0x10840..0x1085F)
        AncientScript.OLD_SOGDIAN -> listOf(0x10F00..0x10F2F)
        AncientScript.SOGDIAN -> listOf(0x10F30..0x10F6F)
        AncientScript.CHORASMIAN -> listOf(0x10FB0..0x10FDF)
        AncientScript.ELYMAIC -> listOf(0x10FE0..0x10FFF)
        AncientScript.BOOK_PAHLAVI -> listOf(BookPahlavi.MAIN_RANGE, BookPahlavi.PRIVATE_RANGE, BookPahlavi.ARABIC_RANGE)
        else -> emptyList()
    }

    private fun blockNameFor(blocks: List<ScriptBlock>, script: AncientScript): String? {
        val ranges = scriptRanges(script)
        if (ranges.isEmpty()) return null
        var best: ScriptBlock? = null
        var bestCount = 0
        for (b in blocks) {
            val n = b.codePoints.count { cp -> ranges.any { cp in it } }
            if (n > bestCount) {
                bestCount = n
                best = b
            }
        }
        return best?.name
    }

    private fun switchToAppKeyboard(letterMode: Boolean) {
        kbStartScript = if (appKeyboardMode) null else selectedScript
        appKeyboardMode = true
        markDirty()
        applyMode()
        buildScriptStrip()
        openKeyboardPanel(letterMode)
    }

    /**
     * ارتفاع ناحیهٔ کیبورد را از ارتفاع «فعلی» صفحه می‌سازد. قبلاً فقط یک‌بار و با ارتفاع حالت
     * عمودی حساب می‌شد و بعد از چرخش همان عدد کهنه می‌ماند.
     */
    private fun applyKeyboardScrollHeight() {
        if (!::kbScroll.isInitialized) return
        val landscape = resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val screenH = resources.displayMetrics.heightPixels
        val target = if (landscape) {
            (screenH * 0.45f).toInt().coerceAtLeast(dp(120))
        } else {
            (screenH * 0.34f).toInt().coerceAtLeast(dp(200))
        }
        val lp = kbScroll.layoutParams
        if (lp.height != target) {
            lp.height = target
            kbScroll.layoutParams = lp
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        splitController?.sync(newConfig)
        applyKeyboardScrollHeight()
    }

    private fun setupKeyboardPanel() {
        kbPanel = findViewById(R.id.freeKbPanel)
        kbInfo = findViewById(R.id.freeKbInfo)
        kbInput = findViewById(R.id.freeKbInput)
        kbView = findViewById(R.id.freeKbView)
        ScriptPickerBar.attach(kbInfo, kbView)
        kbScroll = findViewById(R.id.freeKbScroll)

        applyKeyboardScrollHeight()
        kbInput.typeface = canvas.letterTypeface
        MainMenuApply.keepColor(findViewById(R.id.freeKbDone))
        MainMenuApply.keepColor(findViewById(R.id.freeKbClear))
        MainMenuApply.bindBox(kbInput, MenuTarget.FREE_DESIGN_TEXT, keepFont = true)
        MainMenuApply.bindKeyboard(kbView, MenuTarget.FREE_DESIGN_TEXT)
        (kbPanel as? android.view.ViewGroup)?.let { MainMenuApply.addApplyButton(it, MenuTarget.FREE_DESIGN_TEXT, 0) }
        (kbPanel as? android.view.ViewGroup)?.let { MainMenuApply.attachView(it, MenuTarget.FREE_DESIGN_TEXT) }
        kbInput.showSoftInputOnFocus = false
        kbInputOrigMinHeight = kbInput.minHeight
        kbInputOrigPad = intArrayOf(kbInput.paddingLeft, kbInput.paddingTop, kbInput.paddingRight, kbInput.paddingBottom)
        (kbInput.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let {
            kbInputOrigMargins = intArrayOf(it.topMargin, it.bottomMargin)
        }
        kbView.setFontTypeface(canvas.letterTypeface)
        kbView.setCharacterTextColor(TextColorManager.getColor(this))

        findViewById<Button>(R.id.freeKbDone).setOnClickListener { closeKeyboardPanel() }
        findViewById<Button>(R.id.freeKbClear).setOnClickListener { kbInput.setText("") }

        // فقط هنگام نوشتن «متن مستقل»: انتخاب نوع کیبورد و رنگ متن، بدون هیچ پنجرهٔ جداگانه
        textUseAppKeyboard = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_TEXT_APP_KB, true)
        val clearBtn = findViewById<Button>(R.id.freeKbClear)
        val topRow = clearBtn.parent as android.widget.LinearLayout
        fun panelButton(): Button = Button(this).apply {
            textSize = 11f
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = android.content.res.ColorStateList.valueOf(color(R.attr.appAccent))
            visibility = View.GONE
            MainMenuApply.keepColor(this)
        }
        kbModeBtn = panelButton().also { b ->
            b.setOnClickListener {
                textUseAppKeyboard = !textUseAppKeyboard
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_TEXT_APP_KB, textUseAppKeyboard).apply()
                applyStandaloneKeyboardMode()
            }
            topRow.addView(b, topRow.indexOfChild(clearBtn), android.widget.LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(4) })
        }
        kbColorBtn = panelButton().also { b ->
            b.text = AppLang.t("رنگ متن", "Text color")
            b.setOnClickListener {
                val id = kbAdvancedTextId
                val obj = canvas.textObjects.firstOrNull { it.id == id }
                if (obj != null) pickTextColor(obj)
            }
            topRow.addView(b, topRow.indexOfChild(clearBtn), android.widget.LinearLayout.LayoutParams(-2, dp(34)).apply { marginEnd = dp(4) })
        }

        kbInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (kbInternal) return
                // متن مستقل فقط روی بوم دیده می‌شود و مکان‌نمای جعبه دیده نمی‌شود؛ پس نوشتن همیشه در انتهاست
                if (kbAdvancedTextId != null && kbInput.selectionEnd != kbInput.length()) {
                    kbInput.setSelection(kbInput.length())
                }
                onKeyboardTextChanged()
            }
        })

        kbView.listener = object : CustomKeyboardView.KeyboardListener {
            override fun onCharacter(text: String) = kbInsert(text)
            override fun onBackspace() = kbBackspace()
            override fun onEnter() = kbInsert("\n")
            override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                kbInfo.text = AppLang.t("خط: $scriptName  (${scriptIndex + 1}/$totalScripts)", "Script: ${ScriptNames.block(scriptName)}  (${scriptIndex + 1}/$totalScripts)") +
                    kbView.currentScriptNote().let { if (it.isNotEmpty()) "\n$it" else "" }
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_KB_SCRIPT, scriptName).apply()
                updateKbInputDirection()
            }
        }
    }

    private fun ensureKeyboardLoaded() {
        if (kbLoaded || kbLoading) return
        kbLoading = true
        kbInfo.text = AppLang.t("در حال خواندن فونت...", "Reading the font...")
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_KB_SCRIPT, null)
        val fontNames = listOfNotNull(AncientGlyphs.BASE_FONT, FontManager.getSelectedFontFile(this)).distinct()
        thread {
            var blocks: List<ScriptBlock> = emptyList()
            for (name in fontNames) {
                try {
                    val bytes = FontManager.readFontBytes(this, name)
                    blocks = UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
                    if (blocks.isNotEmpty()) break
                } catch (_: Exception) {
                }
            }
            runOnUiThread {
                kbLoading = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (blocks.isEmpty()) {
                    kbInfo.text = AppLang.t("حروف فونت خوانده نشد", "The font's letters couldn't be read")
                    Toast.makeText(this, AppLang.t("حروف فونت برنامه خوانده نشد", "The app font's letters couldn't be read"), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                kbLoaded = true
                kbBlocks = blocks
                val start = kbStartScript?.let { blockNameFor(blocks, it) }
                kbStartScript = null
                kbView.setScripts(blocks, start ?: saved)
            }
        }
    }

    private fun hideSystemIme() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(kbInput.windowToken, 0)
    }

    private fun updateKbInputDirection() {
        if (kbAdvancedTextId != null && !textUseAppKeyboard) {
            // کیبورد سیستم: جهت را خودِ متن تعیین می‌کند
            kbInput.textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            kbInput.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            return
        }
        val rtl = computeRtl()
        kbInput.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        kbInput.gravity = Gravity.CENTER_VERTICAL or if (rtl) Gravity.END else Gravity.START
    }

    /** پنل کیبورد را نشان می‌دهد و نوارهای پایین را موقتاً می‌بندد؛ مقدار قبلی نگه داشته می‌شود. */
    private fun enterKeyboardPanelLayout() {
        if (kbPanel.visibility != View.VISIBLE) {
            if (freeControlsHidden) {
                savedPenVisibility = savedFreePenVisibility
                savedSliderVisibility = savedFreeSliderVisibility
                savedActionVisibility = savedFreeActionVisibility
            } else {
                savedPenVisibility = findViewById<View>(R.id.penScroll).visibility
                savedSliderVisibility = sliderCol.visibility
                savedActionVisibility = findViewById<View>(R.id.actionScroll).visibility
            }
        }
        kbPanel.visibility = View.VISIBLE
        findViewById<View>(R.id.penScroll).visibility = View.GONE
        sliderCol.visibility = View.GONE
        findViewById<View>(R.id.actionScroll).visibility = View.GONE
    }

    private fun openKeyboardPanel(letterMode: Boolean) {
        stopPlay()
        kbLetterMode = letterMode
        kbAdvancedTextId = null
        kbNewTextId = null
        applyStandaloneKeyboardMode()
        enterKeyboardPanelLayout()

        kbInternal = true
        kbInput.setText(BookPahlavi.forInsert(letters.joinToString("")))
        kbInternal = false
        kbInput.hint = if (letterMode) AppLang.t("حروف را از کیبورد انتخاب کنید", "Choose letters from the keyboard") else AppLang.t("متن را با کیبورد اپلیکیشن بنویسید", "Write the text with the app keyboard")
        updateKbInputDirection()
        kbInput.requestFocus()
        kbInput.setSelection(kbInput.length())
        hideSystemIme()
        ensureKeyboardLoaded()
        val start = kbStartScript
        if (kbLoaded && start != null) {
            blockNameFor(kbBlocks, start)?.let { kbView.setScripts(kbBlocks, it) }
            kbStartScript = null
        }
    }

    private fun closeKeyboardPanel() {
        if (!::kbPanel.isInitialized || kbPanel.visibility != View.VISIBLE) return
        // متنِ تازه‌ای که چیزی در آن نوشته نشد روی بوم نمی‌ماند
        kbNewTextId?.let { newId ->
            if (canvas.textObjects.firstOrNull { it.id == newId }?.text?.isBlank() == true) {
                canvas.discardNewText(newId)
                if (canvas.textObjects.isEmpty() && canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT) {
                    canvas.tool = FreeDesignCanvasView.Tool.DRAW
                    updateMoveButton()
                }
            }
        }
        kbNewTextId = null
        kbModeBtn?.visibility = View.GONE
        kbColorBtn?.visibility = View.GONE
        kbScroll.visibility = View.VISIBLE
        kbInput.showSoftInputOnFocus = false
        kbPanel.visibility = View.GONE
        if (!freeControlsHidden) {
            findViewById<View>(R.id.penScroll).visibility = savedPenVisibility
            sliderCol.visibility = savedSliderVisibility
            findViewById<View>(R.id.actionScroll).visibility = savedActionVisibility
        }
        hideSystemIme()
        kbAdvancedTextId = null
        buildScriptStrip()
    }

    private fun kbRange(): Pair<Int, Int> {
        val len = kbInput.length()
        var a = kbInput.selectionStart
        var b = kbInput.selectionEnd
        if (kbLetterMode || a < 0 || b < 0) {
            a = len
            b = len
        }
        return minOf(a, b).coerceIn(0, len) to maxOf(a, b).coerceIn(0, len)
    }

    private fun kbInsert(text: String) {
        val (left, right) = kbRange()
        kbInput.text.replace(left, right, text)
        kbInput.setSelection((left + text.length).coerceAtMost(kbInput.length()))
    }

    private fun kbBackspace() {
        val e = kbInput.text
        val (left, right) = kbRange()
        if (left != right) {
            e.delete(left, right)
            kbInput.setSelection(left.coerceIn(0, kbInput.length()))
            return
        }
        if (left <= 0) return
        val book = BookPahlavi.deleteStart(e, left)
        var start = if (book >= 0) book else Character.offsetByCodePoints(e, left, -1)
        if (book < 0) {
            while (start > 0) {
                val cp = Character.codePointAt(e, start)
                val type = Character.getType(cp)
                if (type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    cp == 0xFE0F
                ) {
                    start = Character.offsetByCodePoints(e, start, -1)
                } else {
                    break
                }
            }
        }
        e.delete(start, left)
        kbInput.setSelection(start.coerceIn(0, kbInput.length()))
    }

    private fun onKeyboardTextChanged() {
        val glyphs = splitClusters(kbInput.text.toString())
        if (kbAdvancedTextId != null) {
            val text = glyphs.take(MAX_LETTERS).joinToString("")
            if (glyphs.size > MAX_LETTERS) {
                Toast.makeText(this, AppLang.t("حداکثر $MAX_LETTERS حرف", "At most $MAX_LETTERS letters"), Toast.LENGTH_SHORT).show()
                kbInternal = true
                kbInput.setText(BookPahlavi.forInsert(text))
                kbInput.setSelection(kbInput.length())
                kbInternal = false
            }
            canvas.updateTextObject(kbAdvancedTextId!!, text, recordHistory = false)
            markDirty()
            updateKbInputDirection()
            return
        }
        if (glyphs.size > MAX_LETTERS) {
            Toast.makeText(this, AppLang.t("حداکثر $MAX_LETTERS حرف", "At most $MAX_LETTERS letters"), Toast.LENGTH_SHORT).show()
            kbInternal = true
            kbInput.setText(BookPahlavi.forInsert(glyphs.take(MAX_LETTERS).joinToString("")))
            kbInput.setSelection(kbInput.length())
            kbInternal = false
        }
        letters.clear()
        letters.addAll(glyphs.take(MAX_LETTERS))
        markDirty()
        applyMode()
        updateKbInputDirection()
    }

    // ---------- دریافت متن ----------

    private fun ancientScriptOf(cp: Int): AncientScript? = when (cp) {
        in 0x103A0..0x103DF -> AncientScript.OLD_PERSIAN
        in 0x10B00..0x10B3F, 0xFBCE -> AncientScript.AVESTAN
        in 0x10B40..0x10B5F -> AncientScript.INSCR_PARTHIAN
        in 0x10B60..0x10B7F -> AncientScript.INSCR_PAHLAVI
        in 0x10B80..0x10BAF -> AncientScript.PSALTER_PAHLAVI
        in 0x10AC0..0x10AFF -> AncientScript.MANICHAEAN
        in 0x10840..0x1085F -> AncientScript.IMPERIAL_ARAMAIC
        in 0x10F00..0x10F2F -> AncientScript.OLD_SOGDIAN
        in 0x10F30..0x10F6F -> AncientScript.SOGDIAN
        in 0x10FB0..0x10FDF -> AncientScript.CHORASMIAN
        in 0x10FE0..0x10FFF -> AncientScript.ELYMAIC
        in 0x0591..0x05C6, in 0x05D0..0x05F2, in 0xE000..0xE1DF, in 0x10BB0..0x10BDF -> AncientScript.BOOK_PAHLAVI
        else -> null
    }

    private fun dominantAncientScript(text: String): AncientScript? {
        val counts = HashMap<AncientScript, Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            ancientScriptOf(cp)?.let { counts[it] = (counts[it] ?: 0) + 1 }
            i += Character.charCount(cp)
        }
        return counts.maxByOrNull { it.value }?.key
    }

    /** متنِ با قلم از ویرایشگر اصلی: به‌صورت «متن مستقل» با همان قلم، رنگ و سبک ساخته می‌شود. */
    private fun applyIncomingBrushText(text: String, json: String) {
        canvas.post {
            try {
                // همهٔ ویژگی‌های بلوک (قلم، منحنی، افکت، رنگ‌بندی، دورخط…) همراه می‌آید
                val tpl = BrushBlockCodec.fromJson(org.json.JSONObject(json)).let { it.copy(text = text.trim()) }
                if (canvas.width <= 0 || canvas.height <= 0) return@post
                canvas.addTextObjectFrom(tpl)
                PenSoundPlayer.playForBlock(this, tpl)
                markDirty()
                Toast.makeText(this, AppLang.t("متن با قلم در طراحی آزاد درج شد", "The pen text was inserted into Free Design"), Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        }
    }

    /** پیش‌نمایش هر قلم برای پنجرهٔ «اعمال قلم روی متن» (همان تصویرهای نوار قلم). */
    private fun brushPenPreview(pen: DesignPen): Bitmap = when {
        FreeDesignPens3DStatic.has(pen.id) -> renderStatic3DPreview(pen)
        pen.id.startsWith("anim_3d_") -> render3DPreview(pen, SystemClock.uptimeMillis())
        pen.id.startsWith("anim_") -> renderAnimatedPreview(pen, SystemClock.uptimeMillis())
        else -> penPreview(pen)
    }

    /** متن مستقل را همان‌طور که هست (با قلم، رنگ و سبکش) به ویرایشگر اصلیِ صفحهٔ اصلی می‌فرستد. */
    private fun sendTextToMainEditor(obj: FreeDesignTextObject) {
        if (obj.text.isBlank()) {
            Toast.makeText(this, AppLang.t("این متن خالی است", "This text is empty"), Toast.LENGTH_SHORT).show()
            return
        }
        BrushTextEditor.pending = BrushTextEditor.Payload(obj.copy(text = obj.text.trim().take(2000)))
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    /**
     * کل طراحی (ضربه‌ها، شکل‌ها، متن‌های مستقل، متریال و برجستگی) را به‌صورت یک «بلوک طراحی» به ویرایشگر اصلی می‌فرستد.
     * اگر طراحی ضربهٔ متحرک یا متن با افکت دارد، در ویرایشگر هم زنده است.
     */
    private fun sendDesignToMainEditor() {
        if (!canvasReady()) return
        if (!hasContent() && !canvas.hasInk() && canvas.textObjects.isEmpty()) {
            Toast.makeText(this, AppLang.t("ابتدا چیزی بکشید یا بنویسید", "First draw or write something"), Toast.LENGTH_SHORT).show()
            return
        }
        val id = DesignBlockStore.newId()
        val dir = DesignBlockStore.dir(this, id)
        dir.mkdirs()
        val strokes = snapshotStrokes()
        val bg = canvas.bgBitmap
        val mode = designModeScript
        val script = selectedScript
        val list = letters.toList()
        val appKb = appKeyboardMode
        val loading = progress(AppLang.t("در حال آماده‌سازی طراحی…", "Preparing the design…"))
        thread {
            val ok = try {
                FreeDesignProject.write(dir, canvas, mode, script, list, strokes, bg, true, null, appKb)
            } catch (_: Exception) { false }
            runOnUiThread {
                try { loading.dismiss() } catch (_: Exception) {}
                if (!ok) {
                    DesignBlockStore.delete(this, id)
                    Toast.makeText(this, AppLang.t("آماده‌سازی طراحی ناموفق بود", "Preparing the design failed"), Toast.LENGTH_SHORT).show()
                } else {
                    BrushTextEditor.pendingDesign = id
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
            }
        }
    }

    private fun applyIncomingText(text: String, scriptName: String?) {
        stopPlay()
        closeKeyboardPanel()
        val glyphs = splitClusters(text).take(MAX_LETTERS)
        if (glyphs.isEmpty()) {
            Toast.makeText(this, AppLang.t("متنی برای درج نبود", "There was no text to insert"), Toast.LENGTH_SHORT).show()
            return
        }
        val explicit = scriptName?.let { n -> AncientScript.values().firstOrNull { it.name == n } }
        val detected = explicit ?: dominantAncientScript(text)
        designModeScript = true
        if (detected != null) {
            appKeyboardMode = false
            selectedScript = detected
        } else {
            appKeyboardMode = true
        }
        letters.clear()
        letters.addAll(glyphs)
        canvas.letterOffsetX = 0f
        canvas.letterOffsetY = 0f
        markDirty()
        applyMode()
        buildScriptStrip()
        Toast.makeText(this, AppLang.t("متن در طراحی آزاد درج شد", "The text was inserted into Free Design"), Toast.LENGTH_SHORT).show()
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
            val pts = previewPointsFor(w, h)
            FreeDesignPens.draw(c, pts, pen, pen.preview, h * 0.2f, 255, Random(7))
        }
        penPreviews[pen.id] = bmp
        return bmp
    }

    private fun previewPointsFor(w: Int, h: Int): List<StrokePoint> {
        val pts = ArrayList<StrokePoint>(29)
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
        return pts
    }

    private fun renderAnimatedPreview(pen: DesignPen, timeMs: Long): Bitmap {
        val w = dp(64)
        val h = dp(34)
        var bmp = animPreviewBitmaps[pen.id]
        if (bmp == null || bmp.isRecycled || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            animPreviewBitmaps[pen.id] = bmp
        }
        val c = Canvas(bmp)
        c.drawColor(0, PorterDuff.Mode.CLEAR)

        val r = dp(10).toFloat()
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ANIM_BG_COLOR
            style = Paint.Style.FILL
        }
        c.drawRoundRect(rect, r, r, bgPaint)

        val pulse = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(timeMs / 280.0)).toFloat()
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = ANIM_FRAME_COLOR
            alpha = (170 + 85 * pulse).toInt().coerceIn(0, 255)
        }
        c.drawRoundRect(rect, r, r, framePaint)

        val pts = previewPointsFor(w, h)
        val seed = ((timeMs / FreeDesignPens.animSeedStep(pen)).toInt()) xor pen.id.hashCode()
        val lineAlpha = (210 + 45 * pulse).toInt().coerceIn(0, 255)
        FreeDesignPens.animClockMs = timeMs
        try {
            FreeDesignPens.draw(c, pts, pen, pen.preview, h * 0.2f, lineAlpha, Random(seed))
        } finally {
            FreeDesignPens.animClockMs = -1L
        }

        val badgeR = dp(6).toFloat()
        val bx = w - badgeR - dp(2).toFloat()
        val by = badgeR + dp(2).toFloat()

        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ANIM_FRAME_COLOR
            style = Paint.Style.FILL
        }
        c.drawCircle(bx, by, badgeR, badgeBg)

        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1).toFloat()
            color = Color.WHITE
        }
        c.drawCircle(bx, by, badgeR, badgeStroke)

        val tri = Path().apply {
            val tr = badgeR * 0.55f
            moveTo(bx - tr * 0.4f, by - tr)
            lineTo(bx + tr, by)
            lineTo(bx - tr * 0.4f, by + tr)
            close()
        }
        val triPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        c.drawPath(tri, triPaint)

        return bmp
    }

    private fun startAnimatedPreviews() {
        if (animPreviewRunnable != null) return
        val runnable = object : Runnable {
            override fun run() {
                animPreviewTick = SystemClock.uptimeMillis()
                var anyAnim = false
                for ((id, pair) in penViews) {
                    if (!id.startsWith("anim_")) continue
                    val img = pair.second
                    if (img.width == 0) continue
                    anyAnim = true
                    img.setImageBitmap(renderAnimatedPreview(FreeDesignPens.byId(id), animPreviewTick))
                }
                if (anyAnim) animPreviewHandler.postDelayed(this, 70L)
                else animPreviewRunnable = null
            }
        }
        animPreviewRunnable = runnable
        animPreviewHandler.post(runnable)
    }

    private fun stopAnimatedPreviews() {
        animPreviewRunnable?.let { animPreviewHandler.removeCallbacks(it) }
        animPreviewRunnable = null
    }

    /** ★ فهرست قلم‌های هر آیکون؛ هم برای ساخت نوار و هم برای نمایش تعداد استفاده می‌شود. */
    private fun pensForFilter(filter: PenStripFilter): List<DesignPen> = when (filter) {
        PenStripFilter.FIXED -> FreeDesignPens.all.filter {
            it.kind != PenKind.ERASER && !it.id.startsWith("anim_") && !FreeDesignPens3DStatic.has(it.id) &&
            !FreeDesignPensAvestan.owns(it.id)
        }
        PenStripFilter.ANIMATED -> FreeDesignPens.all.filter {
            it.kind != PenKind.ERASER && it.id.startsWith("anim_") && !it.id.startsWith("anim_3d_")
        }
        PenStripFilter.PEN3D -> FreeDesignPens.all.filter { it.id.startsWith("anim_3d_") }
        // ★ قلم‌های سه‌بعدیِ ثابت (قلم‌های Paint 3D و دوازده قلم طراحی و نقاشی: ذغال، پاستل، مرکب، کاردک، ...)
        PenStripFilter.PEN3D_STATIC -> FreeDesignPens.all.filter { FreeDesignPens3DStatic.has(it.id) }
        PenStripFilter.AVESTAN -> FreeDesignPensAvestan.pens
        PenStripFilter.NONE -> emptyList()
    }

    /** ★ با لمس هر آیکون، تعداد قلم‌های همان دسته نشان داده می‌شود. */
    private fun showPenCount(filter: PenStripFilter) {
        val n = pensForFilter(filter).size
        val label = when (filter) {
            PenStripFilter.FIXED -> AppLang.t("قلم ثابت", "Fixed pen")
            PenStripFilter.ANIMATED -> AppLang.t("قلم متحرک", "Animated pen")
            PenStripFilter.PEN3D -> AppLang.t("قلم سه‌بعدی متحرک", "Animated 3D pen")
            PenStripFilter.PEN3D_STATIC -> AppLang.t("قلم سه‌بعدی ثابت", "Fixed 3D pen")
            PenStripFilter.AVESTAN -> AppLang.t("حروف اوستایی", "Avestan letters")
            PenStripFilter.NONE -> return
        }
        val hint = if (filter == PenStripFilter.PEN3D_STATIC) AppLang.t("\nاگر خواستید، رنگ را از آیکون «رنگ قلم» تعیین کنید", "\nIf you wish, set the color with the “Pen color” icon") else ""
        Toast.makeText(this, "${faCount(n)} $label$hint", Toast.LENGTH_SHORT).show()
    }

    /** ★ نوار قلم را بر اساس فیلتر جاری می‌سازد. */
    private fun buildPens() {
        penRow.removeAllViews()
        penViews.clear()
        if (penStripFilter == PenStripFilter.NONE) return

        val pens = pensForFilter(penStripFilter)

        for (pen in pens) {
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), 0, dp(4), 0)
            }
            val isAnimatedPen = pen.id.startsWith("anim_")
            val isStatic3d = FreeDesignPens3DStatic.has(pen.id)
            val is3d = pen.id.startsWith("anim_3d_") || isStatic3d
            val img = ImageView(this).apply {
                setImageBitmap(
                    if (isStatic3d) renderStatic3DPreview(pen)
                    else if (is3d) render3DPreview(pen, SystemClock.uptimeMillis())
                    else if (isAnimatedPen) renderAnimatedPreview(pen, SystemClock.uptimeMillis())
                    else penPreview(pen)
                )
                setPadding(dp(2), dp(2), dp(2), dp(2))
                contentDescription = pen.title
            }
            wrap.addView(img, if (is3d) LinearLayout.LayoutParams(dp(72), dp(64)) else LinearLayout.LayoutParams(dp(68), dp(38)))
            // ★ نام قلم همیشه دیده شود: بدون پیشوند «سه‌بعدی:»، با پهنای ثابت هم‌اندازهٔ تصویر، دو خطی و با «…» در پایان
            //   (پیش‌تر نام‌های بلند یا دارای پیشوند در بعضی قلم‌ها بریده می‌شد و نامی دیده نمی‌شد)
            val labelText = pen.title.substringAfter(": ", pen.title).ifBlank { pen.title }
            val cellW = if (is3d) dp(72) else dp(68)
            wrap.addView(TextView(this).apply {
                text = labelText + if (PenSoundStore.isActive(this@FreeDesignActivity, pen.id)) " 🔊" else ""
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appSecondaryText))
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                contentDescription = pen.title
            }, LinearLayout.LayoutParams(cellW, LinearLayout.LayoutParams.WRAP_CONTENT))
            wrap.setOnClickListener {
                canvas.pen = pen
                getSharedPreferences("free_design_favorites", MODE_PRIVATE).edit().apply {
                    val old = getSharedPreferences("free_design_favorites", MODE_PRIVATE).getStringSet("pens", emptySet())?.toMutableSet() ?: mutableSetOf()
                    old.add(pen.id)
                    putStringSet("pens", old.toList().takeLast(12).toSet())
                }.apply()
                canvas.tool = FreeDesignCanvasView.Tool.DRAW
                updateMoveButton()
                refreshPenSelection()
                updateEraserButton()
            }
            // نگه‌داشتن روی هر قلم (ثابت، متحرک، سه‌بعدی، قلم‌های تازه): صدای همان قلم
            // و حالا: نگه‌داشتن = پیش‌شنیدن صدا (بدون انتخاب قلم)؛ ادامهٔ نگه‌داشتن = پنجرهٔ تنظیم صدا
            PenSoundPreview.attach(this, wrap, { pen.id }) { openPenSound(pen) }
            penViews[pen.id] = wrap to img
            penRow.addView(wrap)
        }
        refreshPenSelection()
    }

    // ---------- ★ قلم‌های سه‌بعدی ثابت ----------

    /**
     * ★ رنگ پیش‌نمایش قلم‌های سه‌بعدیِ ثابت: اگر کاربر از آیکون «رنگ قلم» رنگی انتخاب کرده باشد
     * همان رنگ (برای گرادیان/پالت، رنگ اول)، وگرنه null = رنگ پیش‌فرضِ خود هر قلم.
     */
    private fun staticPreviewColor(): Int? =
        if (canvas.useDefaultPenStyle) null else canvas.penStyle.firstColor()

    /** کلید رنگِ آخرین پیش‌نمایش‌های رسم‌شده؛ برای اینکه فقط وقتی رنگ عوض شد دوباره رسم کنیم. */
    private var staticPreviewKey: Long = -1L

    private fun staticPreviewKeyNow(): Long {
        val c = staticPreviewColor() ?: return 0L
        return (1L shl 32) or (c.toLong() and 0xFFFFFFFFL)
    }

    /** ★ با تغییر «رنگ قلم»، پیش‌نمایش قلم‌های سه‌بعدیِ ثابت در نوار قلم هم با رنگ تازه رسم می‌شود. */
    private fun refreshStaticPenPreviews() {
        if (penStripFilter != PenStripFilter.PEN3D_STATIC) return
        if (staticPreviewKeyNow() == staticPreviewKey) return
        for ((id, pair) in penViews) {
            if (!FreeDesignPens3DStatic.has(id)) continue
            pair.second.setImageBitmap(renderStatic3DPreview(FreeDesignPens.byId(id)))
            pair.second.invalidate()
        }
    }

    /** پیش‌نمایش بدون حرکت برای قلم‌های سه‌بعدیِ ثابت (یک‌بار رسم می‌شود). */
    private fun renderStatic3DPreview(pen: DesignPen): Bitmap {
        staticPreviewKey = staticPreviewKeyNow()
        val w = dp(72)
        val h = dp(64)
        var bmp = pen3dBitmaps[pen.id]
        if (bmp == null || bmp.isRecycled || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            pen3dBitmaps[pen.id] = bmp
        }
        val c = Canvas(bmp)
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        val r = dp(10).toFloat()
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x55101830
            style = Paint.Style.FILL
        })
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = PEN3D_STATIC_FRAME_COLOR
        })
        FreeDesignPens3DStatic.renderPreview(c, pen, w.toFloat(), h.toFloat(), staticPreviewColor())
        val badgeR = dp(7).toFloat()
        val bx = w - badgeR - dp(3).toFloat()
        val by = badgeR + dp(3).toFloat()
        c.drawCircle(bx, by, badgeR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PEN3D_STATIC_FRAME_COLOR
            style = Paint.Style.FILL
        })
        c.drawText("3D", bx, by + dp(3).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(8).toFloat()
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        })
        return bmp
    }

    // ---------- ★ قلم‌های سه‌بعدی ----------

    private fun render3DPreview(pen: DesignPen, timeMs: Long): Bitmap {
        val w = dp(72)
        val h = dp(64)
        var bmp = pen3dBitmaps[pen.id]
        if (bmp == null || bmp.isRecycled || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            pen3dBitmaps[pen.id] = bmp
        }
        val c = Canvas(bmp)
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        val r = dp(10).toFloat()
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x55101830
            style = Paint.Style.FILL
        })
        val pulse = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(timeMs / 320.0)).toFloat()
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = PEN3D_FRAME_COLOR
            alpha = (170 + 85 * pulse).toInt().coerceIn(0, 255)
        })
        FreeDesignPens3DMore.renderPreview(c, pen, w.toFloat(), h.toFloat(), (timeMs % 1_000_000L) / 1000f)
        val badgeR = dp(7).toFloat()
        val bx = w - badgeR - dp(3).toFloat()
        val by = badgeR + dp(3).toFloat()
        c.drawCircle(bx, by, badgeR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PEN3D_FRAME_COLOR
            style = Paint.Style.FILL
        })
        c.drawText("3D", bx, by + dp(3).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(8).toFloat()
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        })
        return bmp
    }

    private val visRect = android.graphics.Rect()

    private fun startPen3DPreviews() {
        if (pen3dRunnable != null) return
        val runnable = object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                var any = false
                for ((id, pair) in penViews) {
                    if (!id.startsWith("anim_3d_")) continue
                    any = true
                    if (!pair.first.getGlobalVisibleRect(visRect)) continue
                    pair.second.setImageBitmap(render3DPreview(FreeDesignPens.byId(id), now))
                }
                if (any) pen3dHandler.postDelayed(this, 50L) else pen3dRunnable = null
            }
        }
        pen3dRunnable = runnable
        pen3dHandler.post(runnable)
    }

    private fun stopPen3DPreviews() {
        pen3dRunnable?.let { pen3dHandler.removeCallbacks(it) }
        pen3dRunnable = null
    }

    /** ★ تغییر فیلتر نوار قلم: همان فیلتر → بستن؛ فیلتر دیگر یا بسته → باز کردن. */
    private fun togglePenStrip(target: PenStripFilter) {
        val strip = findViewById<View>(R.id.penScroll)
        showPenCount(target)
        if (penStripFilter == target) {
            penStripFilter = PenStripFilter.NONE
            strip.visibility = View.GONE
            stopAnimatedPreviews()
            stopPen3DPreviews()
        } else {
            penStripFilter = target
            strip.visibility = View.VISIBLE
            buildPens()
            if (target == PenStripFilter.ANIMATED) startAnimatedPreviews() else stopAnimatedPreviews()
            if (target == PenStripFilter.PEN3D) startPen3DPreviews() else stopPen3DPreviews()
        }
        buildActions()
    }

    private fun showAnimatedPenSettings() {
        val prefs = getSharedPreferences("free_design_animated_pen", MODE_PRIVATE)
        val labels = arrayOf(
            AppLang.t("قلم متحرک برای همیشه ادامه یابد", "Animated pen continues forever"),
            AppLang.t("قلم متحرک پس از چند ثانیه محو شود", "Animated pen fades out after a few seconds"),
            AppLang.t("قلم متحرک پس از چند ثانیه متوقف شود", "Animated pen stops after a few seconds"),
            AppLang.t("پس از چند ثانیه فقط اثر جانبی بماند", "After a few seconds only the side effect remains")
        )
        val modes = arrayOf("forever", "fade", "stop", "trail")
        val selected = modes.indexOf(prefs.getString("mode", "forever")).coerceAtLeast(0)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val radioGroup = android.widget.RadioGroup(this).apply {
            orientation = android.widget.RadioGroup.VERTICAL
        }
        labels.forEachIndexed { index, label ->
            radioGroup.addView(android.widget.RadioButton(this).apply {
                id = 100 + index
                text = label
                textSize = 13f
                isChecked = index == selected
            })
        }
        content.addView(radioGroup)
        content.addView(TextView(this).apply {
            text = AppLang.t("مدت زمان به ثانیه (برای همهٔ قلم‌های متحرک)", "Duration in seconds (for all animated pens)")
            textSize = 13f
            setPadding(0, dp(8), 0, dp(4))
        })
        val secondsInput = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("seconds", 3).toString())
            hint = AppLang.t("۱ تا ۱۲۰ ثانیه", "1 to 120 seconds")
            setSingleLine(true)
        }
        content.addView(secondsInput)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تنظیمات قلم متحرک", "Animated pen settings"))
            .setView(content)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val modeIndex = (radioGroup.checkedRadioButtonId - 100).coerceIn(0, modes.lastIndex)
                val seconds = (secondsInput.text.toString().toIntOrNull() ?: 3).coerceIn(1, 120)
                prefs.edit().putString("mode", modes[modeIndex]).putInt("seconds", seconds).apply()
                canvas.refreshAnimatedPenSettings()
                canvas.invalidate()
                Toast.makeText(this, AppLang.t("تنظیمات قلم متحرک ذخیره شد", "Animated pen settings saved"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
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
        row(AppLang.t("ضخامت قلم", "Pen thickness"), 80, canvas.penSize.toInt().coerceIn(2, 80)) {
            canvas.penSize = it.coerceAtLeast(2).toFloat()
        }
        row(AppLang.t("پررنگی حروف", "Letter boldness"), 255, canvas.letterAlpha) {
            canvas.letterAlpha = it
            markDirty()
        }
        row(AppLang.t("پررنگی پس‌زمینه", "Background boldness"), 255, canvas.bgAlpha) {
            canvas.bgAlpha = it
            markDirty()
        }
        row(AppLang.t("اندازه حروف", "Letter size"), 160, (canvas.letterSizePx / resources.displayMetrics.scaledDensity).toInt().coerceIn(16, 160)) {
            canvas.letterSizePx = it.coerceAtLeast(16) * resources.displayMetrics.scaledDensity
            markDirty()
        }
    }

    // ---------- اکشن‌ها ----------

    private fun setActive(v: View?, active: Boolean) {
        v ?: return
        if (active) {
            v.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(2), color(R.attr.appAccent))
            }
        } else {
            v.setBackgroundResource(android.R.color.transparent)
        }
    }

    private fun updateMoveButton() {
        setActive(moveBtn, canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS || canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT)
        setActive(moveDrawBtn, canvas.tool == FreeDesignCanvasView.Tool.MOVE_DRAWING)
        setActive(rotate3dBtn, canvas.tool == FreeDesignCanvasView.Tool.ROTATE_3D)
    }

    private fun toggleRotate3d() {
        canvas.tool = if (canvas.tool == FreeDesignCanvasView.Tool.ROTATE_3D) FreeDesignCanvasView.Tool.DRAW
        else FreeDesignCanvasView.Tool.ROTATE_3D
        updateMoveButton()
        Toast.makeText(
            this,
            if (canvas.tool == FreeDesignCanvasView.Tool.ROTATE_3D)
                AppLang.t("با یک انگشت در هر جهت بکشید تا قلم‌های سه‌بعدی، شکل‌های سه‌بعدی، قلم‌هایی که «سه‌بعدی‌سازی» دارند و متن‌های مستقلِ با قلم (دوبعدی ثابت یا متحرک) بچرخند؛ با دو انگشت در صفحه می‌چرخند. شروع از روی یک قلم = فقط همان؛ جای خالی = همه. نگه‌داشتن آیکون = بازنشانی", "Drag with one finger in any direction to rotate 3D pens, 3D shapes and pens that have “3D-ification”; with two fingers they rotate on the screen. Starting on a pen = only that one; empty space = all. Holding the icon = reset")
            else AppLang.t("حالت نقاشی", "Drawing mode"),
            Toast.LENGTH_LONG
        ).show()
    }

    private fun toggleMoveDrawing() {
        canvas.tool = if (canvas.tool == FreeDesignCanvasView.Tool.MOVE_DRAWING) FreeDesignCanvasView.Tool.DRAW
        else FreeDesignCanvasView.Tool.MOVE_DRAWING
        updateMoveButton()
        Toast.makeText(
            this,
            if (canvas.tool == FreeDesignCanvasView.Tool.MOVE_DRAWING)
                AppLang.t("یک خط یا شکل را بگیرید و بکشید؛ لمس جای خالی، کل نقاشی را جابه‌جا می‌کند", "Grab a line or shape and drag; touching empty space moves the whole drawing")
            else AppLang.t("حالت نقاشی", "Drawing mode"),
            Toast.LENGTH_LONG
        ).show()
    }

    // ---------- ★ ویرایش و حذف متن مستقل ----------

    /** اگر متنی انتخاب باشد همان؛ اگر فقط یکی باشد همان؛ وگرنه فهرست انتخاب نشان می‌دهد. */
    private fun pickStandaloneText(onPicked: (FreeDesignTextObject) -> Unit) {
        val list = canvas.textObjects.toList()
        if (list.isEmpty()) {
            Toast.makeText(this, AppLang.t("هنوز متن مستقلی روی بوم نیست", "There is no standalone text on the canvas yet"), Toast.LENGTH_SHORT).show()
            return
        }
        val sel = canvas.getSelectedTextObject()
        if (sel != null) {
            onPicked(sel)
            return
        }
        if (list.size == 1) {
            canvas.setSelectedText(list[0].id)
            onPicked(list[0])
            return
        }
        val labels = list.mapIndexed { i, o ->
            "${i + 1}. " + o.text.replace("\n", " ").take(28).ifEmpty { AppLang.t("(خالی)", "(empty)") }
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle(AppLang.t("کدام متن؟", "Which text?"))
            .setItems(labels) { _, w ->
                canvas.setSelectedText(list[w].id)
                onPicked(list[w])
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** افکت متن: روی متن مستقل انتخاب‌شده، متن نوشته‌شدهٔ بوم، یا همهٔ متن‌ها؛ فهرست خودکار از فهرست مرکزی است. */
    private fun showTextFxDialog() {
        TextEffectCatalog.sync(this)
        val items = arrayOf(
            AppLang.t("روی متن مستقلِ انتخاب‌شده", "On the selected standalone text"),
            AppLang.t("روی متن نوشته‌شدهٔ بوم", "On the canvas's written text"),
            AppLang.t("روی همهٔ متن‌ها (مستقل + نوشته‌شده)", "On all texts (standalone + written)")
        )
        AlertDialog.Builder(this).setTitle(AppLang.t("افکت روی کدام متن؟", "Effect on which text?")).setItems(items) { _, which ->
            // برای متن مستقل: اگر یکی انتخاب باشد همان؛ اگر فقط یکی روی بوم باشد خودکار؛ وگرنه فهرست
            if (which == 0) pickStandaloneText { showTextFxPicker(0, it) } else showTextFxPicker(which, null)
        }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun showTextFxPicker(which: Int, sel: FreeDesignTextObject?) {
        val current = if (which == 0) TextEffectCatalog.fromName(sel?.fxName) else canvas.letterFx
        val sample = if (which == 0) sel?.text.orEmpty().ifBlank { AppLang.t("متن نمونه", "Sample text") }
        else AppLang.t("متن نمونه", "Sample text")
        val color = sel?.color ?: canvas.letterColor
        TextEffectPickerDialog.show(this, current, sample, canvas.letterTypeface, color, false) { fx, _ ->
            canvas.applyTextFx(fx, which, sel?.id)
            markDirty()
        }
    }

    private fun editStandaloneText() = pickStandaloneText { showEditTextDialog(it) }

    private fun deleteStandaloneText() = pickStandaloneText { confirmDeleteText(it) }

    /** ویرایش متن مستقل همان‌جا روی بوم و با کیبورد (بدون پنجرهٔ جدا). */
    private fun showEditTextDialog(obj: FreeDesignTextObject) {
        canvas.setSelectedText(obj.id)
        canvas.tool = FreeDesignCanvasView.Tool.SELECT_TEXT
        updateMoveButton()
        openKeyboardForAdvancedText(obj.id, obj.text, isNew = false)
    }

    private fun confirmDeleteText(obj: FreeDesignTextObject) {
        AlertDialog.Builder(this).setTitle(AppLang.t("حذف متن مستقل", "Delete standalone text"))
            .setMessage(AppLang.t("این متن از روی بوم پاک شود؟ (با واگرد برمی‌گردد)", "Remove this text from the canvas? (Undo brings it back)"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                canvas.setSelectedText(obj.id)
                canvas.deleteSelectedText()
                if (canvas.textObjects.isEmpty() && canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT) {
                    canvas.tool = FreeDesignCanvasView.Tool.DRAW
                    updateMoveButton()
                }
                markDirty()
                Toast.makeText(this, AppLang.t("متن حذف شد", "Text deleted"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** لمس دوبارهٔ متنِ انتخاب‌شده: منوی ویرایش / کپی / حذف. */
    private fun showTextActions(obj: FreeDesignTextObject) {
        val items = arrayOf(
            AppLang.t("ویرایش متن", "Edit text"),
            AppLang.t("کپی متن", "Copy text"),
            AppLang.t("حذف متن", "Delete text"),
            AppLang.t("اعمال قلم روی متن", "Apply a pen to the text"),
            AppLang.t("ارسال به ویرایشگر اصلی", "Send to the main editor"),
            AppLang.t("متن روی مسیر", "Text on a path"),
            AppLang.t("ذخیرهٔ سبک این متن", "Save this text's style"),
            AppLang.t("اعمال سبک ذخیره‌شده", "Apply a saved style"),
            AppLang.t("🗣 خوانش متن (صدای من یا موتور گفتار)", "🗣 Text narration (my voice or speech engine)")
        )
        AlertDialog.Builder(this).setTitle(AppLang.t("متن مستقل", "Standalone text")).setItems(items) { _, w ->
            when (w) {
                0 -> showEditTextDialog(obj)
                3 -> {
                    canvas.setSelectedText(obj.id)
                    var first = true
                    val styleHooks = BrushTextPenDialog.StyleHooks(
                        save = { BrushStyleStore.showSaveDialog(this, obj) },
                        pick = { dismiss ->
                            BrushStyleStore.showPicker(this) { saved ->
                                canvas.applyTextStyle(obj.id, saved)
                                markDirty()
                                dismiss()
                            }
                        }
                    )
                    BrushTextPenDialog.show(
                        this, obj.brush, { pen -> brushPenPreview(pen) },
                        if (canvas.materialEnabled) canvas.materialSpec else null,
                        if (canvas.reliefEnabled) canvas.reliefSpec else null,
                        null, styleHooks
                    ) { spec ->
                        // هر تغییر همان لحظه اعمال می‌شود؛ فقط اولین تغییر نقطهٔ واگرد می‌سازد
                        canvas.setTextBrush(obj.id, spec, recordHistory = first)
                        first = false
                        markDirty()
                    }
                }
                4 -> sendTextToMainEditor(obj)
                5 -> {
                    canvas.setSelectedText(obj.id)
                    var firstPath = true
                    TextPathDialog.show(this, obj.pathKind, obj.pathAmp) { kind, amp ->
                        canvas.setTextPath(obj.id, kind, amp, recordHistory = firstPath)
                        firstPath = false
                        markDirty()
                    }
                }
                6 -> BrushStyleStore.showSaveDialog(this, obj)
                7 -> BrushStyleStore.showPicker(this) { saved ->
                    canvas.applyTextStyle(obj.id, saved)
                    markDirty()
                }
                8 -> TextNarrationDialog.show(this, obj.text, obj.narration) { n ->
                    canvas.setTextNarration(obj.id, n)
                    markDirty()
                    if (n != null) Toast.makeText(this, AppLang.t("خوانش با انیمیشن متن پخش می‌شود", "The narration plays with the text animation"), Toast.LENGTH_SHORT).show()
                }
                1 -> {
                    canvas.setSelectedText(obj.id)
                    if (canvas.duplicateSelectedText() != null) {
                        markDirty()
                        Toast.makeText(this, AppLang.t("متن کپی شد", "Text copied"), Toast.LENGTH_SHORT).show()
                    }
                }
                else -> confirmDeleteText(obj)
            }
        }.showStyled()
    }

    private fun updateEraserButton() {
        setActive(eraserBtn, canvas.pen.kind == PenKind.ERASER)
    }

    private fun icon(kind: FreeDesignIcons.Icon, label: String? = null, fill: PenColorStyle? = null) =
        FreeDesignIcons.icon(this, kind, color(R.attr.appToolbarText), label, fill, 26)

    private fun symmetryLabel(): String = when (canvas.symmetry) {
        FreeDesignCanvasView.Symmetry.OFF -> AppLang.t("تقارن: خاموش", "Symmetry: off")
        FreeDesignCanvasView.Symmetry.HORIZONTAL -> AppLang.t("تقارن: چپ‌وراست", "Symmetry: left-right")
        FreeDesignCanvasView.Symmetry.VERTICAL -> AppLang.t("تقارن: بالا‌پایین", "Symmetry: top-bottom")
        FreeDesignCanvasView.Symmetry.QUAD -> AppLang.t("تقارن: چهارگانه", "Symmetry: four-way")
    }

    private fun symmetryIcon(): FreeDesignIcons.Icon = when (canvas.symmetry) {
        FreeDesignCanvasView.Symmetry.OFF -> FreeDesignIcons.Icon.SYM_OFF
        FreeDesignCanvasView.Symmetry.HORIZONTAL -> FreeDesignIcons.Icon.SYM_H
        FreeDesignCanvasView.Symmetry.VERTICAL -> FreeDesignIcons.Icon.SYM_V
        FreeDesignCanvasView.Symmetry.QUAD -> FreeDesignIcons.Icon.SYM_QUAD
    }

    private fun cycleSymmetry() {
        val all = FreeDesignCanvasView.Symmetry.values()
        canvas.symmetry = all[(canvas.symmetry.ordinal + 1) % all.size]
        buildActions()
        Toast.makeText(this, symmetryLabel(), Toast.LENGTH_SHORT).show()
    }

    private fun toggleEraser() {
        if (canvas.pen.kind == PenKind.ERASER) {
            canvas.pen = penBeforeEraser ?: FreeDesignPens.default
        } else {
            penBeforeEraser = canvas.pen
            canvas.pen = FreeDesignPens.byId("eraser")
        }
        canvas.tool = FreeDesignCanvasView.Tool.DRAW
        updateMoveButton()
        refreshPenSelection()
        updateEraserButton()
    }

    /**
     * متن مستقل: بدون پنجره. یک متن خالی با رنگِ «رنگ حروف» وسط بوم ساخته می‌شود و کاربر همان‌جا، با کیبورد
     * اپلیکیشن یا کیبورد سیستم (انتخابش در پنل است)، می‌نویسد و متن زنده با فونت پیش‌فرض اپلیکیشن دیده می‌شود.
     */
    private fun addAdvancedText() {
        if (canvas.width <= 0 || canvas.height <= 0) return
        val shift = (canvas.textObjects.size % 6) * dp(18).toFloat() // متن‌های پشت‌سرهم دقیقاً روی هم نیفتند
        val id = canvas.addTextObject("", canvas.width / 2f + shift, canvas.height / 2f + shift, canvas.letterStyle)
        canvas.tool = FreeDesignCanvasView.Tool.SELECT_TEXT
        updateMoveButton()
        markDirty()
        openKeyboardForAdvancedText(id, "", isNew = true)
    }

    private fun openKeyboardForAdvancedText(id: Long, initialText: String, isNew: Boolean) {
        kbAdvancedTextId = id
        kbNewTextId = if (isNew) id else null
        if (textUseAppKeyboard) {
            appKeyboardMode = true
            kbStartScript = null
        }
        stopPlay()
        kbLetterMode = false
        enterKeyboardPanelLayout()
        // یک نقطهٔ واگرد برای کل نوشتن؛ نه برای هر نویسه (متن تازه نقطهٔ واگرد خودش را هنگام ساخته‌شدن گرفته)
        if (!isNew) canvas.pushObjectHistory()
        kbInternal = true
        kbInput.setText(BookPahlavi.forInsert(initialText))
        kbInput.setSelection(kbInput.length())
        kbInternal = false
        kbInput.hint = AppLang.t("متن را بنویسید", "Write your text")
        applyStandaloneKeyboardMode()
        updateKbInputDirection()
    }

    /**
     * متن مستقل فقط روی بوم نوشته و دیده می‌شود. جعبهٔ ورودی پایین پنل هنوز لازم است (کیبورد سیستم به یک
     * EditText وصل می‌شود و کیبورد اپلیکیشن هم همان را مدل متن می‌گیرد)، پس در این حالت فقط «نامرئی» می‌شود:
     * ارتفاع ۱ پیکسل، شفافیت صفر، بدون حاشیه. در حالت «انتخاب حرف» دوباره عادی و دیدنی می‌شود.
     */
    private fun applyKbInputGhost(ghost: Boolean) {
        val lp = kbInput.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        if (ghost) {
            lp.height = 1
            lp.topMargin = 0
            lp.bottomMargin = 0
            kbInput.minHeight = 0
            kbInput.setPadding(0, 0, 0, 0)
            kbInput.alpha = 0f
        } else {
            lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            lp.topMargin = kbInputOrigMargins[0]
            lp.bottomMargin = kbInputOrigMargins[1]
            kbInput.minHeight = kbInputOrigMinHeight
            kbInput.setPadding(kbInputOrigPad[0], kbInputOrigPad[1], kbInputOrigPad[2], kbInputOrigPad[3])
            kbInput.alpha = 1f
        }
        kbInput.layoutParams = lp
    }

    /** پنل را برای متن مستقل با کیبورد اپلیکیشن یا کیبورد سیستم تنظیم می‌کند. */
    private fun applyStandaloneKeyboardMode() {
        val standalone = kbAdvancedTextId != null
        applyKbInputGhost(standalone)
        kbModeBtn?.apply {
            visibility = if (standalone) View.VISIBLE else View.GONE
            text = if (textUseAppKeyboard) AppLang.t("کیبورد: اپلیکیشن", "Keyboard: app")
            else AppLang.t("کیبورد: سیستم", "Keyboard: system")
        }
        kbColorBtn?.visibility = if (standalone) View.VISIBLE else View.GONE
        if (standalone && !textUseAppKeyboard) {
            kbScroll.visibility = View.GONE
            kbInfo.text = AppLang.t("نوشتن با کیبورد سیستم", "Typing with the system keyboard")
            kbInput.showSoftInputOnFocus = true
            kbInput.requestFocus()
            kbInput.setSelection(kbInput.length())
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            kbInput.post { imm?.showSoftInput(kbInput, InputMethodManager.SHOW_IMPLICIT) }
        } else {
            kbScroll.visibility = View.VISIBLE
            kbInput.showSoftInputOnFocus = false
            hideSystemIme()
            if (standalone) {
                kbInput.requestFocus()
                kbInput.setSelection(kbInput.length())
                if (kbLoaded && kbBlocks.isNotEmpty()) {
                    // برگشت از کیبورد سیستم: برچسب «خط فعلی» دوباره ساخته شود
                    kbView.setScripts(kbBlocks, getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_KB_SCRIPT, null))
                } else {
                    ensureKeyboardLoaded()
                }
            }
        }
        updateKbInputDirection()
    }

    private fun showLayersDialog() {
        val rows = canvas.layers.map { l ->
            val lock = if (l.locked) "🔒" else "🔓"
            val vis = if (l.visible) "◉" else "○"
            "$vis $lock ${l.name}"
        }.toMutableList()
        rows.add(AppLang.t("＋ افزودن لایه", "＋ Add layer"))
        AlertDialog.Builder(this).setTitle(AppLang.t("لایه‌ها", "Layers"))
            .setItems(rows.toTypedArray()) { _, which ->
                if (which == canvas.layers.size) {
                    val input = EditText(this).apply { hint = AppLang.t("نام لایه", "Layer name") }
                    AlertDialog.Builder(this).setTitle(AppLang.t("لایهٔ جدید", "New layer")).setView(input)
                        .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                            val name = input.text.toString().trim().ifEmpty { AppLang.t("لایهٔ جدید", "New layer") }
                            canvas.addLayer(name); markDirty(); buildActions()
                        }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
                } else {
                    val layer = canvas.layers[which]
                    val opts = arrayOf(
                        AppLang.t("فعال‌کردن این لایه", "Activate this layer"),
                        if (layer.visible) AppLang.t("مخفی‌کردن", "Hide") else AppLang.t("نمایش‌دادن", "Show"),
                        if (layer.locked) AppLang.t("بازکردن قفل", "Unlock") else AppLang.t("قفل‌کردن", "Lock"),
                        AppLang.t("بالا بردن لایه", "Move layer up"),
                        AppLang.t("پایین آوردن لایه", "Move layer down"),
                        AppLang.t("🔊 صدای این لایه", "🔊 Sound of this layer")
                    )
                    AlertDialog.Builder(this).setTitle(layer.name).setItems(opts) { _, op ->
                        if (op == 5) {
                            PenSoundTools.pickSoundSource(this, AppLang.t("صدای لایه «${layer.name}»", "Sound of layer “${layer.name}”")) { id ->
                                if (id == null) canvas.layerSounds.remove(layer.id) else canvas.layerSounds[layer.id] = id
                                markDirty()
                            }
                            return@setItems
                        }
                        when (op) {
                            0 -> canvas.activeLayerId = layer.id
                            1 -> canvas.toggleLayerVisible(layer.id)
                            2 -> canvas.toggleLayerLocked(layer.id)
                            3 -> canvas.moveLayer(layer.id, up = true)
                            4 -> canvas.moveLayer(layer.id, up = false)
                        }
                        markDirty(); buildActions()
                    }.showStyled()
                }
            }.setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    /**
     * فهرست شکل و خط. هر ۳۰ شکل دو نسخه دارد: تخت و سه‌بعدی؛ اولین آیتم فهرست بین این دو جابه‌جا می‌شود.
     * شکل سه‌بعدی همان مسیر شکل تخت را دارد ولی حجم می‌گیرد ([FreeDesignShapes3D]).
     */
    private fun showShapeTools(threeD: Boolean = canvas.shape3d) {
        val menu = FreeDesignShapePaths.menu
        val items = ArrayList<String>(menu.size + 1)
        items.add(
            if (threeD) AppLang.t("◀ شکل‌های تخت (${faCount(menu.size)} شکل)", "◀ Flat shapes (${faCount(menu.size)} shapes)")
            else AppLang.t("▶ شکل‌های سه‌بعدی (${faCount(menu.size)} شکل)", "▶ 3D shapes (${faCount(menu.size)} shapes)")
        )
        for (m in menu) items.add(if (threeD) AppLang.t("سه‌بعدی: ${m.second}", "3D: ${m.second}") else m.second)
        val title = if (threeD) AppLang.t("شکل و خط سه‌بعدی (${faCount(menu.size)} شکل)", "3D shape and line (${faCount(menu.size)} shapes)") else AppLang.t("شکل و خط (${faCount(menu.size)} شکل)", "Shape and line (${faCount(menu.size)} shapes)")
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, which ->
            if (which == 0) {
                showShapeTools(!threeD)
                return@setItems
            }
            val type = menu[which - 1].first
            canvas.shape3d = threeD
            canvas.tool = when (type) {
                FreeDesignShapeType.LINE -> FreeDesignCanvasView.Tool.LINE
                FreeDesignShapeType.RECTANGLE -> FreeDesignCanvasView.Tool.RECTANGLE
                FreeDesignShapeType.OVAL -> FreeDesignCanvasView.Tool.OVAL
                FreeDesignShapeType.ARROW -> FreeDesignCanvasView.Tool.ARROW
                else -> { canvas.shapeType = type; FreeDesignCanvasView.Tool.SHAPE }
            }
            Toast.makeText(
                this,
                if (threeD) AppLang.t("شکل سه‌بعدی را با رنگ و متریال فعلی روی بوم بکشید؛ با آیکون چرخش می‌چرخد", "Draw a 3D shape on the canvas with the current color and material; it rotates with the rotation icon") else AppLang.t("شکل را روی بوم بکشید", "Draw the shape on the canvas"),
                Toast.LENGTH_SHORT
            ).show()
            buildActions()
        }.showStyled()
    }

    /** زوم: با دو یا چند انگشت بزرگ/کوچک و جابه‌جا می‌شود؛ وقتی خاموش است چند انگشت همزمان نقاشی می‌کنند. */
    private fun showZoomMenu() {
        val pct = (canvas.zoomScale * 100).toInt()
        val items = arrayOf(
            if (canvas.zoomEnabled) AppLang.t("خاموش‌کردن زوم با انگشت (نقاشی همزمان با چند انگشت)", "Turn off finger zoom (drawing with several fingers at once)")
            else AppLang.t("روشن‌کردن زوم با دو یا چند انگشت", "Turn on zoom with two or more fingers"),
            AppLang.t("زوم ۲ برابر", "Zoom 2×"),
            AppLang.t("زوم ۴ برابر", "Zoom 4×"),
            AppLang.t("بازنشانی زوم (۱۰۰٪)", "Reset zoom (100%)")
        )
        AlertDialog.Builder(this).setTitle(AppLang.t("زوم بوم (${pct}٪)", "Canvas zoom (${pct}%)")).setItems(items) { _, which ->
            when (which) {
                0 -> {
                    canvas.zoomEnabled = !canvas.zoomEnabled
                    Toast.makeText(
                        this,
                        if (canvas.zoomEnabled) AppLang.t("دو یا چند انگشت را روی بوم بگذارید و باز/بسته کنید؛ حرکت دادن انگشت‌ها بوم را جابه‌جا می‌کند", "Put two or more fingers on the canvas and pinch in/out; moving the fingers moves the canvas")
                        else AppLang.t("زوم خاموش شد؛ چند انگشت همزمان نقاشی می‌کنند", "Zoom turned off; several fingers draw at the same time"),
                        Toast.LENGTH_LONG
                    ).show()
                }
                1 -> canvas.zoomTo(2f)
                2 -> canvas.zoomTo(4f)
                else -> canvas.resetZoom()
            }
            buildActions()
        }.showStyled()
    }

    /** ابزار برش: با کشیدن خط برش یا لمس، قلم‌های ثابت، متحرک و سه‌بعدی قطعه‌قطعه می‌شوند. */
    private fun toggleCutTool() {
        val on = canvas.tool != FreeDesignCanvasView.Tool.CUT
        canvas.tool = if (on) FreeDesignCanvasView.Tool.CUT else FreeDesignCanvasView.Tool.DRAW
        updateMoveButton()
        buildActions()
        if (on) Toast.makeText(
            this,
            AppLang.t("انگشت را روی قلم‌ها بکشید تا ببُرد (یا یک نقطه را لمس کنید). بعد با «جابه‌جایی نقاشی» قطعه را ببرید", "Drag your finger over the pens to cut (or touch a point). Then move the piece with “Move drawing”"),
            Toast.LENGTH_LONG
        ).show()
    }

    /** ابزار اتصال: دو قطعه (هم‌قلم یا قلم‌های مختلف) را به هم می‌چسباند؛ یا اتصال را برمی‌دارد. */
    private fun showJoinMenu() {
        val items = arrayOf(AppLang.t("چسباندن دو قطعه (لمس قطعهٔ اول، بعد دوم)", "Join two pieces (touch the first piece, then the second)"), AppLang.t("جدا کردن قطعهٔ متصل (لمس)", "Separate a joined piece (touch)"), AppLang.t("خروج از ابزار اتصال", "Exit the join tool"))
        AlertDialog.Builder(this).setTitle(AppLang.t("اتصال قطعه‌ها", "Join pieces")).setItems(items) { _, which ->
            canvas.resetJoinSelection()
            when (which) {
                0 -> { canvas.joinUnlinkMode = false; canvas.tool = FreeDesignCanvasView.Tool.JOIN }
                1 -> { canvas.joinUnlinkMode = true; canvas.tool = FreeDesignCanvasView.Tool.JOIN }
                else -> canvas.tool = FreeDesignCanvasView.Tool.DRAW
            }
            updateMoveButton()
            buildActions()
        }.showStyled()
    }

    private fun toggleGridGuides() {
        val items = arrayOf(
            if (canvas.showGrid) AppLang.t("خاموش‌کردن گرید", "Turn off grid") else AppLang.t("روشن‌کردن گرید", "Turn on grid"),
            if (canvas.showGuides) AppLang.t("خاموش‌کردن راهنما", "Turn off guide") else AppLang.t("روشن‌کردن راهنما", "Turn on guide"),
            if (canvas.snapToGrid) AppLang.t("خاموش‌کردن چسبیدن به گرید", "Turn off snap to grid") else AppLang.t("روشن‌کردن چسبیدن به گرید", "Turn on snap to grid"),
            AppLang.t("قرار دادن راهنمای مرکزی", "Place the center guide")
        )
        AlertDialog.Builder(this).setTitle(AppLang.t("گرید و خط‌کش راهنما", "Grid and guide ruler")).setItems(items) { _, which ->
            when (which) {
                0 -> canvas.showGrid = !canvas.showGrid
                1 -> canvas.showGuides = !canvas.showGuides
                2 -> canvas.snapToGrid = !canvas.snapToGrid
                3 -> canvas.snapCurrentGuides()
            }
            markDirty(); buildActions()
        }.showStyled()
    }

    private fun showCanvasTemplates() {
        val labels = arrayOf(AppLang.t("صفحه آزاد (پر کردن صفحه)", "Free page (fill the screen)"), AppLang.t("استوری 9:16", "Story 9:16"), AppLang.t("پست مربع 1:1", "Square post 1:1"), AppLang.t("کارت‌پستال 3:2", "Postcard 3:2"), AppLang.t("A4 عمودی", "A4 portrait"))
        val ratios = floatArrayOf(0f, 9f / 16f, 1f, 3f / 2f, 1f / 1.41421356f)
        AlertDialog.Builder(this).setTitle(AppLang.t("اندازهٔ آمادهٔ بوم", "Ready canvas size")).setItems(labels) { _, which ->
            // بوم همیشه داخل فضای موجود جا می‌شود؛ نوارهای ابزار بیرون نمی‌روند
            canvas.aspectRatio = ratios[which]
            if (which in 1..2) {
                canvas.showGuides = true
                canvas.guides.x = canvas.width / 2f
                canvas.guides.y = canvas.height / 2f
                canvas.showGrid = true
                canvas.gridSizePx = (minOf(canvas.width, canvas.height) * 0.08f).coerceAtLeast(24f)
                canvas.invalidate()
                Toast.makeText(this, AppLang.t("حاشیه امن و راهنما برای استوری/پست روشن شد", "Safe margin and guide for story/post turned on"), Toast.LENGTH_SHORT).show()
            }
            markDirty()
        }.showStyled()
    }

    private fun showFavorites() {
        val prefs = getSharedPreferences("free_design_favorites", MODE_PRIVATE)
        val colors = prefs.getStringSet("colors", emptySet())?.toList().orEmpty()
        val pens = prefs.getStringSet("pens", emptySet())?.toList().orEmpty()
        val items = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        for (c in colors) c.toIntOrNull()?.let { colorValue ->
            items.add(AppLang.t("رنگ  ${String.format("#%08X", colorValue)}", "Color  ${String.format("#%08X", colorValue)}"))
            actions.add { canvas.useSampledColor(colorValue); markDirty(); buildActions() }
        }
        for (id in pens) {
            val pen = FreeDesignPens.byId(id)
            items.add(AppLang.t("قلم  ${pen.title}", "Pen  ${pen.title}"))
            actions.add { canvas.pen = pen; canvas.tool = FreeDesignCanvasView.Tool.DRAW; refreshPenSelection(); updateEraserButton() }
        }
        if (items.isEmpty()) items.add(AppLang.t("هنوز مورد محبوبی ذخیره نشده است", "No favorite has been saved yet"))
        AlertDialog.Builder(this).setTitle(AppLang.t("رنگ‌ها و قلم‌های محبوب", "Favorite colors and pens"))
            .setItems(items.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("ذخیرهٔ رنگ فعلی", "Save the current color")) { _, _ ->
                val set = prefs.getStringSet("colors", emptySet())?.toMutableSet() ?: mutableSetOf()
                set.add(canvas.penStyle.color.toString())
                prefs.edit().putStringSet("colors", set.toList().takeLast(16).toSet()).apply()
            }.showStyled()
    }

    private fun buildActions() {
        actionRow.removeAllViews()
        fun iconBtn(
            kind: FreeDesignIcons.Icon,
            desc: String,
            label: String? = null,
            fill: PenColorStyle? = null,
            active: Boolean = false,
            onClick: () -> Unit
        ): ImageButton {
            val b = ImageButton(this).apply {
                setImageDrawable(icon(kind, label, fill))
                contentDescription = desc
                scaleType = ImageView.ScaleType.CENTER
                setBackgroundResource(android.R.color.transparent)
                setOnClickListener { onClick() }
            }
            TooltipCompat.setTooltipText(b, desc)
            if (active) setActive(b, true)
            actionRow.addView(b, LinearLayout.LayoutParams(dp(44), dp(44)))
            return b
        }
        iconBtn(FreeDesignIcons.Icon.UNDO, AppLang.t("واگرد", "Undo")) { canvas.undo() }
        iconBtn(FreeDesignIcons.Icon.REDO, AppLang.t("بازگرد", "Redo")) { canvas.redo() }
        iconBtn(FreeDesignIcons.Icon.EDIT, AppLang.t("متن مستقل", "Standalone text")) { addAdvancedText() }
        iconBtn(FreeDesignIcons.Icon.COPY, AppLang.t("کپی متن انتخاب‌شده", "Copy the selected text")) {
            if (canvas.duplicateSelectedText() != null) {
                markDirty(); Toast.makeText(this, AppLang.t("متن کپی شد", "Text copied"), Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, AppLang.t("ابتدا یک متن مستقل انتخاب کنید", "First select a standalone text"), Toast.LENGTH_SHORT).show()
        }
        iconBtn(FreeDesignIcons.Icon.TEXT_EDIT, AppLang.t("ویرایش متن مستقل", "Edit standalone text")) { editStandaloneText() }
        iconBtn(FreeDesignIcons.Icon.TEXT_DELETE, AppLang.t("حذف متن مستقل", "Delete standalone text")) { deleteStandaloneText() }
        iconBtn(FreeDesignIcons.Icon.TEXT_FX, AppLang.t("افکت متن", "Text effect")) { showTextFxDialog() }
        iconBtn(FreeDesignIcons.Icon.MIRROR, AppLang.t("آینه متن", "Text mirror")) {
            val items = arrayOf(AppLang.t("آینه افقی", "Horizontal mirror"), AppLang.t("آینه عمودی", "Vertical mirror"))
            AlertDialog.Builder(this).setTitle(AppLang.t("آینه متن انتخاب‌شده", "Mirror the selected text")).setItems(items) { _, w ->
                canvas.mirrorSelectedText(horizontal = w == 0)
                markDirty()
            }.showStyled()
        }
        iconBtn(FreeDesignIcons.Icon.CURVE, AppLang.t("قوس متن", "Text arc")) {
            val obj = canvas.getSelectedTextObject()
            if (obj == null) {
                Toast.makeText(this, AppLang.t("ابتدا یک متن مستقل انتخاب کنید", "First select a standalone text"), Toast.LENGTH_SHORT).show()
                return@iconBtn
            }
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
            val label = TextView(this).apply { text = AppLang.t("زاویه قوس: ${obj.curveAngle.toInt()}°", "Arc angle: ${obj.curveAngle.toInt()}°"); textSize = 13f }
            val bar = SeekBar(this).apply {
                max = 360
                progress = (obj.curveAngle + 180f).toInt().coerceIn(0, 360)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        val a = p - 180f
                        label.text = AppLang.t("زاویه قوس: ${a.toInt()}°", "Arc angle: ${a.toInt()}°")
                        if (fromUser) canvas.setSelectedTextCurve(a)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) { markDirty() }
                })
            }
            box.addView(label); box.addView(bar)
            AlertDialog.Builder(this).setTitle(AppLang.t("متن منحنی", "Curved text")).setView(box)
                .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ -> markDirty() }
                .setNeutralButton(AppLang.t("صاف", "Straight")) { _, _ -> canvas.setSelectedTextCurve(0f); markDirty() }
                .showStyled()
        }
        iconBtn(FreeDesignIcons.Icon.SELECT_ALL, AppLang.t("لایه‌ها", "Layers")) { showLayersDialog() }
        iconBtn(FreeDesignIcons.Icon.SHAPES, AppLang.t("شکل‌ها و خط صاف", "Shapes and straight line")) { showShapeTools() }
        iconBtn(
            FreeDesignIcons.Icon.CUT_PEN, AppLang.t("برش قلم‌ها (ثابت، متحرک، سه‌بعدی)", "Cut pens (fixed, animated, 3D)"),
            active = canvas.tool == FreeDesignCanvasView.Tool.CUT
        ) { toggleCutTool() }
        iconBtn(
            FreeDesignIcons.Icon.JOIN_PEN, AppLang.t("اتصال قطعه‌ها و قلم‌ها", "Join pieces and pens"),
            active = canvas.tool == FreeDesignCanvasView.Tool.JOIN
        ) { showJoinMenu() }
        iconBtn(
            FreeDesignIcons.Icon.ZOOM, AppLang.t("زوم با چند انگشت", "Multi-finger zoom"),
            active = canvas.zoomEnabled || canvas.zoomScale > 1f
        ) { showZoomMenu() }
        iconBtn(FreeDesignIcons.Icon.GRID, AppLang.t("گرید و خط‌کش", "Grid and ruler")) { toggleGridGuides() }
        iconBtn(FreeDesignIcons.Icon.TEMPLATE, AppLang.t("قالب اندازهٔ بوم", "Canvas size template")) { showCanvasTemplates() }
        iconBtn(FreeDesignIcons.Icon.FAVORITES, AppLang.t("رنگ‌ها و قلم‌های محبوب", "Favorite colors and pens")) { showFavorites() }
        iconBtn(FreeDesignIcons.Icon.SOUND, AppLang.t("صدای قلم‌ها", "Pen sounds")) {
            PenSoundDialog.showManager(this, canvas.pen.id) { buildPens() }
        }
        iconBtn(FreeDesignIcons.Icon.SOUND, AppLang.t("همگام‌سازی صدا با ضربه‌ها (جلو/عقب، بی‌صدا)", "Sync sound with strokes (shift, mute)")) {
            if (canvasReady()) PenSoundTimelineEditor.show(this, canvas, { markDirty() }) { if (!playing) togglePlay() }
        }
        iconBtn(FreeDesignIcons.Icon.MUTE, AppLang.t("قطع/ادامهٔ صدای زمینه", "Pause/resume ambient sound")) {
            PenSoundDialog.toggleAmbient(this)
        }

        // ★ دو دکمهٔ جدا برای قلم‌های ثابت و متحرک
        iconBtn(
            FreeDesignIcons.Icon.PEN,
            AppLang.t("قلم‌های ثابت", "Fixed pens"),
            active = penStripFilter == PenStripFilter.FIXED
        ) { togglePenStrip(PenStripFilter.FIXED) }

        iconBtn(
            FreeDesignIcons.Icon.ANIMATED_PEN,
            AppLang.t("قلم‌های متحرک", "Animated pens"),
            active = penStripFilter == PenStripFilter.ANIMATED
        ) { togglePenStrip(PenStripFilter.ANIMATED) }

        // ★ دکمهٔ قلم‌های سه‌بعدی متحرک (کنار قلم متحرک)
        iconBtn(
            FreeDesignIcons.Icon.PEN_3D,
            AppLang.t("قلم‌های سه‌بعدی متحرک", "Animated 3D pens"),
            active = penStripFilter == PenStripFilter.PEN3D
        ) { togglePenStrip(PenStripFilter.PEN3D) }

        // ★ دکمهٔ قلم‌های سه‌بعدیِ ثابت (ده قلم Paint 3D؛ بدون حرکت، با رنگ، متریال و چرخش لمسی)
        iconBtn(
            FreeDesignIcons.Icon.PEN_3D_STATIC,
            AppLang.t("قلم‌های سه‌بعدی ثابت", "Fixed 3D pens"),
            active = penStripFilter == PenStripFilter.PEN3D_STATIC
        ) { togglePenStrip(PenStripFilter.PEN3D_STATIC) }

        // ★ دکمهٔ حروف اوستایی: هر حرف یک قلم هوشمند است و شکلش از فونت برنامه می‌آید
        iconBtn(
            FreeDesignIcons.Icon.AVESTAN_PEN,
            AppLang.t("حروف اوستایی", "Avestan letters"),
            active = penStripFilter == PenStripFilter.AVESTAN
        ) { togglePenStrip(PenStripFilter.AVESTAN) }

        // ★ تنظیمات قلم نوری در طراحی آزاد
        iconBtn(
            FreeDesignIcons.Icon.STYLUS,
            AppLang.t("قلم نوری", "Stylus"),
            active = false
        ) { FreeDesignStylusExtras.showSettings(this@FreeDesignActivity) }

        eraserBtn = iconBtn(
            FreeDesignIcons.Icon.ERASER, AppLang.t("پاک‌کن", "Eraser"),
            active = canvas.pen.kind == PenKind.ERASER
        ) { toggleEraser() }
        iconBtn(FreeDesignIcons.Icon.TRASH, AppLang.t("پاک کردن همه جز پس‌زمینه", "Clear everything except the background")) { confirmClear() }
        playBtn = iconBtn(
            if (playing) FreeDesignIcons.Icon.PAUSE else FreeDesignIcons.Icon.PLAY,
            AppLang.t("پخش", "Play")
        ) { togglePlay() }
        iconBtn(FreeDesignIcons.Icon.SPEED, AppLang.t("سرعت پخش (${speedLabel()})", "Playback speed (${speedLabel()})"), label = speedLabel()) { cycleSpeed() }
        moveBtn = iconBtn(
            FreeDesignIcons.Icon.MOVE, AppLang.t("انتخاب و جابه‌جایی متن", "Select and move text"),
            active = canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS || canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT
        ) {
            canvas.tool = if (canvas.textObjects.isNotEmpty()) {
                if (canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT) FreeDesignCanvasView.Tool.DRAW
                else FreeDesignCanvasView.Tool.SELECT_TEXT
            } else {
                if (canvas.tool == FreeDesignCanvasView.Tool.DRAW) FreeDesignCanvasView.Tool.MOVE_LETTERS else FreeDesignCanvasView.Tool.DRAW
            }
            updateMoveButton()
            Toast.makeText(
                this,
                if (canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT) AppLang.t("متن مستقل را لمس کنید؛ دو انگشت برای چرخش و بزرگ‌نمایی", "Touch a standalone text; two fingers to rotate and zoom") else AppLang.t("حالت نقاشی", "Drawing mode"),
                Toast.LENGTH_SHORT
            ).show()
        }
        moveDrawBtn = iconBtn(
            FreeDesignIcons.Icon.MOVE_ART, AppLang.t("جابه‌جایی نقاشی", "Move drawing"),
            active = canvas.tool == FreeDesignCanvasView.Tool.MOVE_DRAWING
        ) { toggleMoveDrawing() }
        rotate3dBtn = iconBtn(
            FreeDesignIcons.Icon.ROTATE_3D, AppLang.t("چرخش با لمس (قلم‌های سه‌بعدی و متن‌های با قلم دوبعدی)", "Rotate by touch (3D pens and text with 2D pens)"),
            active = canvas.tool == FreeDesignCanvasView.Tool.ROTATE_3D
        ) { toggleRotate3d() }
        rotate3dBtn?.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("چرخش همهٔ قلم‌های سه‌بعدی و سه‌بعدی‌شده به حالت اول برگردد؟", "Reset the rotation of all 3D and 3D-ified pens to the original?"))
                .setPositiveButton(AppLang.t("بازنشانی", "Reset")) { _, _ -> canvas.resetRotate3d() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
            true
        }
        iconBtn(symmetryIcon(), symmetryLabel()) { cycleSymmetry() }
        iconBtn(
            FreeDesignIcons.Icon.COLOR_DISC, AppLang.t("رنگ قلم", "Pen color"),
            fill = if (canvas.useDefaultPenStyle) null else canvas.penStyle
        ) { pickPenColor() }
        iconBtn(
            FreeDesignIcons.Icon.MATERIAL,
            AppLang.t("متریال قلم (${if (canvas.materialEnabled) "روشن" else "خاموش"})", "Pen material (${if (canvas.materialEnabled) "On" else "Off"})"),
            active = canvas.materialEnabled
        ) { showMaterialDialog() }
        iconBtn(
            FreeDesignIcons.Icon.RELIEF,
            AppLang.t("سه‌بعدی‌سازی قلم‌ها (${if (canvas.reliefEnabled) "روشن" else "خاموش"})", "3D-ify pens (${if (canvas.reliefEnabled) "On" else "Off"})"),
            active = canvas.reliefEnabled
        ) { showReliefDialog() }
        iconBtn(FreeDesignIcons.Icon.EYEDROPPER, AppLang.t("قطره‌چکان", "Eyedropper")) {
            canvas.tool = FreeDesignCanvasView.Tool.EYEDROPPER
            Toast.makeText(this, AppLang.t("یک نقطه از بوم را لمس کنید", "Touch a point on the canvas"), Toast.LENGTH_SHORT).show()
        }
        iconBtn(FreeDesignIcons.Icon.FILL, AppLang.t("سطل رنگ", "Paint bucket")) {
            canvas.tool = FreeDesignCanvasView.Tool.FILL
            Toast.makeText(this, AppLang.t("نقطهٔ بوم را برای پرکردن لمس کنید", "Touch a point on the canvas to fill"), Toast.LENGTH_SHORT).show()
        }
        iconBtn(
            FreeDesignIcons.Icon.TEXT_COLOR, AppLang.t("رنگ حروف", "Letter color"),
            fill = canvas.letterStyle
        ) { pickLetterColor() }
        iconBtn(
            if (canvas.bgBitmap != null) FreeDesignIcons.Icon.BG_IMAGE else FreeDesignIcons.Icon.BG_COLOR,
            AppLang.t("پس‌زمینه", "Background"),
            fill = canvas.bgStyle
        ) { pickBackground() }
        iconBtn(FreeDesignIcons.Icon.TEMPLATE, AppLang.t("تنظیمات قلم‌های طبیعت (باران، باد، فصل، تراکم)", "Nature pen settings (rain, wind, season, density)")) {
            FreeDesignNatureSettings.showDialog(this) { canvas.invalidate() }
        }
        iconBtn(FreeDesignIcons.Icon.SAVE_IMAGE, AppLang.t("ذخیرهٔ ثابت (تصویر)", "Save static (image)")) { saveStatic() }
        iconBtn(FreeDesignIcons.Icon.SAVE_ANIM, AppLang.t("ذخیرهٔ متحرک", "Save animated")) { saveAnimated() }
        iconBtn(FreeDesignIcons.Icon.EDIT, AppLang.t("ارسال کل طراحی به ویرایشگر اصلی", "Send the whole design to the main editor")) { sendDesignToMainEditor() }
        // ★ اگر رنگ قلم عوض شده باشد، پیش‌نمایش قلم‌های سه‌بعدیِ ثابت هم با همان رنگ تازه می‌شود
        refreshStaticPenPreviews()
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

    /** سطل زباله: همه‌چیز (قلم، رنگ‌ریزی، شکل، متن مستقل، حروف) پاک می‌شود؛ فقط پس‌زمینه می‌ماند. */
    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاک کردن طراحی", "Clear the design"))
            .setMessage(AppLang.t("همه‌چیز پاک شود؟ فقط پس‌زمینه می‌ماند.", "Clear everything? Only the background stays."))
            .setPositiveButton(AppLang.t("پاک کن", "Clear")) { _, _ -> clearEverythingButBackground() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun clearEverythingButBackground() {
        stopPlay()
        closeKeyboardPanel()
        canvas.clearInk()                 // ضربه‌ها، شکل‌ها، رنگ‌ریزی (فیل)
        canvas.clearAdvancedObjects()     // متن‌های مستقل و شکل‌های پیشرفته
        canvas.clearHistory()             // واگرد/بازگرد دیگر چیز پاک‌شده را برنمی‌گرداند
        letters.clear()                   // حروف طراحی
        canvas.letterOffsetX = 0f
        canvas.letterOffsetY = 0f
        if (canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT || canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS) {
            canvas.tool = FreeDesignCanvasView.Tool.DRAW
        }
        // پس‌زمینه (bgBitmap / bgColor / bgAlpha) و لایه‌ها عمداً دست‌نخورده می‌مانند
        markDirty()
        applyMode()
        buildScriptStrip()
        updateMoveButton()
        buildActions()
        canvas.invalidate()
    }

    // ---------- صدای قلم‌ها ----------

    /** رویدادهای کشیدن روی بوم را به موتور صدا وصل می‌کند؛ برای هر قلمی (حتی قلم‌های تازه) خودکار کار می‌کند. */
    private fun wirePenSound() {
        canvas.onPenSoundStart = { key, penId -> PenSoundPlayer.startStroke(this, key, penId) }
        canvas.onPenSoundMove = { key, speed, pressure -> PenSoundPlayer.updateStroke(key, speed, pressure) }
        canvas.onPenSoundEnd = { key -> PenSoundPlayer.endStroke(key) }
        canvas.onPenSoundCancel = { PenSoundPlayer.endAllStrokes() }
    }

    /** صدای زمینه («تا وقتی قلم هست»): دوره‌ای بررسی می‌کند چه قلم‌هایی هنوز روی بوم‌اند. */
    private val ambientPoll = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            try {
                val ids = if (PenSoundStore.hasAmbient(this@FreeDesignActivity)) canvas.soundPensInUse() else emptySet()
                PenSoundPlayer.syncAmbient(this@FreeDesignActivity, System.identityHashCode(this@FreeDesignActivity), ids)
            } catch (_: Throwable) {}
            canvas.postDelayed(this, 700L)
        }
    }

    private fun openPenSound(pen: DesignPen) {
        PenSoundDialog.showForPen(this, pen.id, pen.title) { buildPens() }
    }

    /** فقط ترک صدای طراحی (M4A) برای وقتی که خروجی GIF/WebP گرفته‌اید و صدا را جدا می‌خواهید. */
    private fun exportSoundOnly() {
        if (!canvasReady()) return
        val events = canvas.soundTimeline()
        if (!PenSoundMixer.hasAnySound(this, events)) {
            Toast.makeText(this, AppLang.t("قلم‌های این طراحی صدایی ندارند", "The pens in this design have no sound"), Toast.LENGTH_LONG).show()
            return
        }
        stopPlay()
        val loading = progress(AppLang.t("در حال ساخت فایل صدا…", "Creating the sound file…"))
        val total = (canvas.durationMs().coerceAtLeast(600L) / playSpeed).toLong()
        val scaled = PenSoundMixer.scale(events, 1.0 / playSpeed)
        thread {
            try {
                val file = FreeDesignStore.newFile(this, "design_sound", "m4a")
                val ok = PenSoundMixer.exportAudioOnly(this, scaled, total, file)
                runOnUiThread {
                    if (ok) exportDone(loading, file)
                    else exportFailed(loading, AppLang.t("ساخت فایل صدا ناموفق بود", "Creating the sound file failed"))
                }
            } catch (e: Throwable) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("ساخت فایل صدا ناموفق بود", "Creating the sound file failed")) }
            }
        }
    }

    private fun togglePlay() {
        if (playing) {
            stopPlay()
            return
        }
        if (!canvas.hasInk() && !canvas.hasMotionText()) {
            Toast.makeText(this, AppLang.t("ابتدا چیزی بکشید یا متنِ دارای افکت بنویسید", "First draw something or write text with an effect"), Toast.LENGTH_SHORT).show()
            return
        }
        playing = true
        canvas.playing = true
        playBtn?.setImageDrawable(icon(FreeDesignIcons.Icon.PAUSE))
        // صدای قلم‌ها هم‌زمان با پخش طراحی
        PenSoundPlayer.playTimeline(this, canvas.soundTimeline(), playSpeed)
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
        playBtn?.setImageDrawable(icon(FreeDesignIcons.Icon.PLAY))
        PenSoundPlayer.stopTimeline()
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
            // متنِ وصل‌شده به رنگ قلم، همراه رنگ جدید قلم عوض می‌شود
            canvas.applyPenColorToLinkedTexts()
            getSharedPreferences("free_design_favorites", MODE_PRIVATE).edit().apply {
                val old = getSharedPreferences("free_design_favorites", MODE_PRIVATE).getStringSet("colors", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (canvas.penStyle.isSolid()) old.add(canvas.penStyle.color.toString())
                putStringSet("colors", old.toList().takeLast(16).toSet())
            }.apply()
            markDirty()
            canvas.invalidate()
            buildActions()
        }
    }

    private fun showReliefDialog() {
        FreeDesignReliefDialog(this, canvas, onApplied = { markDirty(); buildActions() }).show()
    }

    private fun showMaterialDialog() {
        val d = FreeDesignMaterialDialog(
            this, canvas,
            requestPick = { pickMaterialFiles.launch(arrayOf("image/*")) },
            onApplied = { buildActions() }
        )
        materialDialog = d
        d.show()
    }

    /** رنگ متنِ مستقل با همان گزینه‌های «رنگ حروف»: تک‌رنگ، رنگین‌کمان، چندرنگی و تصادفی. */
    private fun pickTextColor(obj: FreeDesignTextObject) {
        FreeDesignColorDialog.show(
            this,
            FreeDesignColorDialog.Mode.LETTER,
            obj.style ?: PenColorStyle.solid(obj.color),
            allowDefault = true
        ) { style, _ ->
            // «پیش‌فرض» (style = null): اگر متن قلم دارد، رنگ‌بندی پیش‌فرضِ همان قلم؛ وگرنه رنگ حروف بوم
            val brushSpec = obj.brush
            val selected = style
                ?: if (brushSpec != null) FreeDesignColors.defaultFor(BrushTextRenderer.penFor(brushSpec.penId))
                else canvas.letterStyle
            canvas.setTextStyle(obj.id, selected)
            markDirty()
            canvas.invalidate()
        }
    }

    private fun pickLetterColor() {
        // وقتی یک متن مستقل انتخاب است، رنگ همان متن عوض می‌شود؛ وگرنه رنگ حروفِ خودِ بوم
        val selectedText = if (canvas.tool == FreeDesignCanvasView.Tool.SELECT_TEXT) canvas.getSelectedTextObject() else null
        if (selectedText != null) {
            pickTextColor(selectedText)
            return
        }
        FreeDesignColorDialog.show(
            this,
            FreeDesignColorDialog.Mode.LETTER,
            canvas.letterStyle
        ) { style, _ ->
            // همهٔ گزینه‌های رنگ قلم: تک‌رنگ، رنگین‌کمان، چندرنگی و تصادفی
            val selected = style ?: return@show
            canvas.letterStyle = selected
            markDirty()
            canvas.invalidate()
            buildActions()
        }
    }

    private fun pickBackground() {
        val presetCount = FreeDesignBackgroundPresets.all.size
        val items = arrayOf(
            AppLang.t("رنگ / گرادیان پس‌زمینه", "Background color / gradient"),
            AppLang.t("طرح‌های آماده (${faCount(presetCount)} پس‌زمینه)", "Ready designs (${faCount(presetCount)} backgrounds)"),
            AppLang.t("عکس از گالری", "Photo from the gallery"),
            AppLang.t("تصاویر من و طرح‌های ویرایشگر اصلی (مشترک)", "My images and main editor designs (shared)"),
            AppLang.t("حذف پس‌زمینهٔ عکس/طرح", "Remove the photo/design background")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پس‌زمینهٔ نمایش", "Display background"))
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
                        canvas.bgPresetId = null
                        canvas.bgStyle = selected
                        canvas.bgDir = dir
                        bgChanged = true
                        markDirty()
                        canvas.invalidate()
                        buildActions()
                    }
                    1 -> {
                        Toast.makeText(this, AppLang.t("${faCount(presetCount)} پس‌زمینهٔ آماده", "${faCount(presetCount)} ready backgrounds"), Toast.LENGTH_SHORT).show()
                        FreeDesignBackgroundPicker.show(this) { presetId ->
                        canvas.bgBitmap = null
                        canvas.bgPresetId = presetId
                        bgChanged = true
                        markDirty()
                        canvas.invalidate()
                        buildActions()
                        }
                    }
                    2 -> pickBg.launch("image/*")
                    3 -> SharedBackgrounds.showPicker(this, SharedBackgrounds.Config(
                        title = AppLang.t("تصاویر مشترک", "Shared backgrounds"),
                        showImages = true,
                        showExportDesigns = true,
                        showPresets = false,
                        onImage = { f ->
                            thread {
                                val b = SharedBackgrounds.decode(f)?.copy(Bitmap.Config.ARGB_8888, false)
                                runOnUiThread { if (b != null) applySharedBackground(b) }
                            }
                        },
                        onExportDesign = { bg ->
                            thread {
                                val cw = canvas.width.coerceAtLeast(1)
                                val ch = canvas.height.coerceAtLeast(1)
                                val k = minOf(1f, 1440f / maxOf(cw, ch))
                                val bw = (cw * k).toInt().coerceAtLeast(2)
                                val bh = (ch * k).toInt().coerceAtLeast(2)
                                val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                ExportBackgrounds.draw(this, android.graphics.Canvas(b), bw, bh, bg)
                                runOnUiThread { applySharedBackground(b) }
                            }
                        }
                    ))
                    4 -> {
                        canvas.bgBitmap = null
                        canvas.bgPresetId = null
                        bgChanged = true
                        markDirty()
                        canvas.invalidate()
                        buildActions()
                    }
                }
            }
            .showStyled()
    }

    private fun applySharedBackground(bmp: Bitmap) {
        if (isFinishing || isDestroyed) return
        canvas.bgBitmap = bmp
        canvas.bgPresetId = null
        bgChanged = true
        markDirty()
        canvas.invalidate()
        buildActions()
    }

    private fun loadBackground(uri: Uri) {
        thread {
            val bmp = decodeScaled(uri)
            // هر عکسی که اینجا اضافه شود در کتابخانهٔ مشترک (ویرایشگر اصلی و رندر خودکار) هم می‌آید
            if (bmp != null) SharedBackgrounds.addBitmap(this, bmp)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    Toast.makeText(this, AppLang.t("خواندن عکس ممکن نشد", "Reading the photo wasn't possible"), Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                canvas.bgBitmap = bmp
                canvas.bgPresetId = null
                bgChanged = true
                markDirty()
                canvas.invalidate()
                buildActions()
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
            Toast.makeText(this, AppLang.t("بوم هنوز آماده نیست", "The canvas isn't ready yet"), Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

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
            AppLang.t("PNG شفاف (بدون پس‌زمینه)", "Transparent PNG (no background)"),
            AppLang.t("استیکر ثابت (WebP ۵۱۲×۵۱۲ شفاف)", "Static sticker (WebP 512×512 transparent)"),
            AppLang.t("PSD — فتوشاپ (لایه‌دار)", "PSD — Photoshop (layered)"),
            AppLang.t("AI — ایلاستریتور (لایه‌دار، شکل‌ها برداری)", "AI — Illustrator (layered, shapes as vectors)")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیره ثابت", "Save static"))
            .setItems(formats) { _, which -> exportStatic(which) }
            .showStyled()
    }

    private fun exportStatic(which: Int) {
        if (!canvasReady()) return
        stopPlay()
        val loading = progress(AppLang.t("در حال ساخت تصویر…", "Creating the image…"))
        val scale = exportScale.toFloat()
        thread {
            var bmp: Bitmap? = null
            try {
                val file: File
                when (which) {
                    0, 1, 2 -> {
                        bmp = canvas.renderFinal(scale)
                        ExportSignature.drawOnBitmap(this, bmp)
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
                        ExportSignature.drawOnBitmap(this, bmp)
                        file = FreeDesignStore.newFile(this, "design_transparent", "png")
                        FreeDesignExporter.saveStatic(bmp, file, FreeDesignExporter.StaticFormat.PNG)
                    }
                    5 -> {
                        file = FreeDesignStore.newFile(this, "design", "psd")
                        FreeDesignLayeredExport.exportPsd(canvas, scale, file)
                    }
                    6 -> {
                        file = FreeDesignStore.newFile(this, "design", "ai")
                        FreeDesignLayeredExport.exportAi(canvas, scale, file, file.nameWithoutExtension)
                    }
                    else -> {
                        val full = canvas.renderFinal(2f, transparent = true)
                        val box = contentBounds(full)
                        if (box == null) {
                            full.recycle()
                            throw IllegalStateException(AppLang.t("بوم خالی است؛ چیزی برای ساخت استیکر وجود ندارد", "The canvas is empty; there is nothing to make a sticker from"))
                        }
                        val cropped = cropTo(full, box)
                        full.recycle()
                        bmp = cropped
                        file = StickerUtils.saveSticker(this, bmp)
                    }
                }
                runOnUiThread { exportDone(loading, file) }
            } catch (e: OutOfMemoryError) {
                runOnUiThread { exportFailed(loading, AppLang.t("حافظه کافی نیست؛ کیفیت خروجی را روی «معمولی» بگذارید", "Not enough memory; set the output quality to “Normal”")) }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("ذخیره ناموفق بود", "Saving failed")) }
            } finally {
                bmp?.recycle()
            }
        }
    }

    private fun saveAnimated() {
        val formats = arrayOf(AppLang.t("فیلم MP4", "MP4 video"), AppLang.t("گیف GIF", "GIF"), AppLang.t("استیکر متحرک (WebP ۵۱۲ شفاف)", "Animated sticker (WebP 512 transparent)"), AppLang.t("WebP متحرک", "Animated WebP"), AppLang.t("APNG متحرک (شفاف، بدون افت کیفیت)", "Animated APNG (transparent, lossless)"), AppLang.t("فقط صدای قلم‌ها (M4A)", "Pen sounds only (M4A)"), AppLang.t("🎵 فیلم MP4 با موسیقی پس‌زمینه…", "🎵 MP4 video with background music…"))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیره متحرک", "Save animated"))
            .setItems(formats) { _, which ->
                if (which == 5) { exportSoundOnly(); return@setItems }
                if (which == 6) {
                    if (canvasReady()) PenSoundExportUi.showMusicDialog(this) { music ->
                        exportAnimated(FreeDesignExporter.AnimFormat.MP4, music = music)
                    }
                    return@setItems
                }
                val kind = when (which) {
                    0 -> FreeDesignExporter.AnimFormat.MP4
                    1 -> FreeDesignExporter.AnimFormat.GIF
                    2 -> FreeDesignExporter.AnimFormat.STICKER
                    4 -> FreeDesignExporter.AnimFormat.APNG
                    else -> FreeDesignExporter.AnimFormat.WEBP
                }
                askSoundThenExport(kind)
            }
            .showStyled()
    }

    /**
     * GIF/WebP/APNG صدا ندارند. اگر طراحی صدا دارد، پیشنهاد می‌شود: MP4 صدادار، همان فرمت بی‌صدا،
     * همان فرمت + فایل صدا، یا MP4 کوتاه و بی‌صدا + فایل صدا.
     */
    private fun askSoundThenExport(kind: FreeDesignExporter.AnimFormat) {
        val silentOnly = kind == FreeDesignExporter.AnimFormat.MP4 || kind == FreeDesignExporter.AnimFormat.STICKER
        if (!canvasReady() || !AnimSoundPlan.needsAsk(silentOnly, PenSoundMixer.hasAnySound(this, canvas.soundTimeline()))) {
            exportAnimated(kind)
            return
        }
        fun run(choice: Int) {
            val plan = AnimSoundPlan.plan(choice)
            if (plan.toMp4) exportAnimated(FreeDesignExporter.AnimFormat.MP4, silent = plan.silent, alsoSoundFile = plan.alsoSoundFile)
            else exportAnimated(kind, alsoSoundFile = plan.alsoSoundFile)
        }
        val saved = PenSoundStore.animSoundChoice(this)
        if (AnimSoundPlan.isRemembered(saved)) { run(saved); return }
        val name = when (kind) {
            FreeDesignExporter.AnimFormat.GIF -> "GIF"
            FreeDesignExporter.AnimFormat.APNG -> "APNG"
            else -> "WebP"
        }
        PenSoundExportUi.askAnimSound(this, name) { choice, remember ->
            if (remember) PenSoundStore.setAnimSoundChoice(this, choice)
            run(choice)
        }
    }

    private fun exportAnimated(
        kind: FreeDesignExporter.AnimFormat,
        music: PenMusic? = null,
        silent: Boolean = false,
        alsoSoundFile: Boolean = false
    ) {
        if (!canvasReady()) return
        if (!canvas.hasInk() && !canvas.hasMotionText()) {
            Toast.makeText(this, AppLang.t("برای خروجی متحرک ابتدا چیزی بکشید یا متنِ دارای افکت بنویسید", "For animated output, first draw something or write text with an effect"), Toast.LENGTH_SHORT).show()
            return
        }
        // مدت زمان، نرخ فریم و مکث پایانی را کاربر تعیین می‌کند (مشترک با ویرایشگر اصلی و رندر خودکار)
        val stickerKind = kind == FreeDesignExporter.AnimFormat.STICKER
        val previewDur = canvas.durationMs().coerceAtLeast(600L)
        val hooks = AnimExportSettings.Hooks(
            sizing = AnimExportSettings.Sizing(
                canvas.width.coerceAtLeast(1), canvas.height.coerceAtLeast(1), if (stickerKind) 1024 else 720, stickerKind
            ),
            // پیش‌نمایش پخش‌شونده: همان رسم صحنه در زمان‌های مختلف (روی نخ پس‌زمینه)
            preview = { p, side ->
                val cw = canvas.width.coerceAtLeast(1)
                val ch = canvas.height.coerceAtLeast(1)
                val k = minOf(1f, side / maxOf(cw, ch).toFloat())
                val bmp = Bitmap.createBitmap(maxOf(2, (cw * k).toInt()), maxOf(2, (ch * k).toInt()), Bitmap.Config.ARGB_8888)
                canvas.renderAt((p * previewDur).toLong(), bmp, stickerKind)
                ExportSignature.drawOnBitmap(this, bmp, p)
                bmp
            }
        )
        AnimExportSettings.show(this, canvas.durationMs().coerceAtLeast(600L), playSpeed.toFloat(), hooks) { opts ->
            exportAnimatedRun(kind, music, silent, alsoSoundFile, opts)
        }
    }

    private fun exportAnimatedRun(
        kind: FreeDesignExporter.AnimFormat,
        music: PenMusic?,
        silent: Boolean,
        alsoSoundFile: Boolean,
        opts: AnimExportSettings.Opts
    ) {
        if (!canvasReady()) return
        stopPlay()
        val loading = progress(AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…"))
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val apng = kind == FreeDesignExporter.AnimFormat.APNG
        val soundEvents = canvas.soundTimeline()
        val plan = AnimExportSettings.plan(
            opts, canvas.durationMs().coerceAtLeast(600L), playSpeed.toFloat(),
            canvas.width.coerceAtLeast(1), canvas.height.coerceAtLeast(1),
            if (sticker) 1024 else 720, sticker
        )
        val fps = plan.fps
        thread {
            var frames: List<Bitmap> = emptyList()
            var use: List<Bitmap> = emptyList()
            try {
                // APNG مثل استیکر پس‌زمینهٔ شفاف و برش دور محتوا دارد (ولی به ۵۱۲ کوچک نمی‌شود)
                frames = captureFrames(plan, sticker || apng)
                if (frames.isEmpty()) throw IllegalStateException(AppLang.t("فریمی ساخته نشد", "No frame was created"))
                use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames
                val ext = when (kind) {
                    FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                    FreeDesignExporter.AnimFormat.GIF -> "gif"
                    FreeDesignExporter.AnimFormat.APNG -> "png"
                    else -> "webp"
                }
                val prefix = if (sticker) "sticker" else "anim"
                val file = FreeDesignStore.newFile(this, prefix, ext)
                if (apng) {
                    FreeDesignExporter.saveAnimatedApng(use, fps, file)
                } else if (kind == FreeDesignExporter.AnimFormat.GIF) {
                    try {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                    } catch (_: Exception) {
                        FreeDesignExporter.saveAnimatedGif(use, fps, file)
                    }
                } else {
                    FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                }
                // صدای قلم‌ها روی فیلم MP4: زمان رویدادها با همان مقیاس زمانیِ فریم‌ها تبدیل می‌شود
                val scaledEvents = PenSoundMixer.scale(soundEvents, 1.0 / plan.timeScale)
                if (kind == FreeDesignExporter.AnimFormat.MP4 && !silent && (soundEvents.isNotEmpty() || music != null)) {
                    try {
                        PenSoundMixer.muxIntoVideo(this, file, scaledEvents, plan.totalMs, music)
                    } catch (_: Throwable) {}
                }
                // فایل صدای جدا برای GIF/WebP/APNG یا MP4 بی‌صدا
                var soundFile: File? = null
                if (alsoSoundFile && soundEvents.isNotEmpty()) {
                    try {
                        val sf = FreeDesignStore.newFile(this, "anim_sound", "m4a")
                        if (PenSoundMixer.exportAudioOnly(this, scaledEvents, plan.totalMs, sf)) soundFile = sf
                    } catch (_: Throwable) {}
                }
                val extra = soundFile
                runOnUiThread {
                    exportDone(loading, file)
                    if (extra != null) Toast.makeText(this, AppLang.t("فایل صدای جدا هم ذخیره شد: ${extra.name}", "The separate sound file was saved too: ${extra.name}"), Toast.LENGTH_LONG).show()
                }
            } catch (e: OutOfMemoryError) {
                runOnUiThread { exportFailed(loading, AppLang.t("حافظه کافی نیست؛ طراحی کوتاه‌تر یا ساده‌تر را امتحان کنید", "Not enough memory; try a shorter or simpler design")) }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("ساخت فایل ناموفق بود", "Creating the file failed")) }
            } finally {
                frames.forEach { if (!it.isRecycled) it.recycle() }
                if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    private fun captureFrames(plan: AnimExportSettings.Plan, sticker: Boolean): List<Bitmap> {
        val rw = plan.width
        val rh = plan.height
        val count = plan.count

        var box: Rect? = null
        if (sticker) {
            val last = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            canvas.renderAt(Long.MAX_VALUE, last, true)
            box = contentBounds(last)
            last.recycle()
        }

        val out = ArrayList<Bitmap>(count + plan.holdFrames)
        for (i in 0 until count) {
            // زمانِ واقعی (ثانیه‌ای که کاربر می‌خواهد)؛ دیگر فشرده‌سازیِ ۰..مدت و مکث ثابتِ اجباری نیست
            val t = plan.timeAt(i)
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            canvas.renderAt(t, bmp, sticker)
            val b = box
            val sigProg = i.toFloat() / maxOf(1, count - 1)
            if (b != null) {
                val cropped = cropTo(bmp, b)
                bmp.recycle()
                ExportSignature.drawOnBitmap(this, cropped, sigProg)
                out.add(cropped)
            } else {
                ExportSignature.drawOnBitmap(this, bmp, sigProg)
                out.add(bmp)
            }
        }
        if (out.isNotEmpty()) repeat(plan.holdFrames) { out.add(out.last()) }
        return out
    }

    private fun exportDone(loading: AlertDialog, file: File) {
        if (isFinishing || isDestroyed) return
        loading.dismiss()
        lastSaved = file
        val where = if (file.parentFile?.name == StickerUtils.FOLDER) AppLang.t("پوشهٔ استیکرها", "Stickers folder") else AppLang.t("«طراحی‌های ذخیره‌شده»", "“Saved designs”")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیره شد", "Saved"))
            .setMessage(AppLang.t("${file.name}\nدر $where هم دیده می‌شود.", "${file.name}\nIt also appears in $where."))
            .setPositiveButton(AppLang.t("اشتراک‌گذاری", "Share")) { _, _ -> shareFile(file) }
            .apply {
                // PSD و AI فایل کار حرفه‌ای‌اند؛ گالری گوشی و چاپ مستقیم برایشان معنی ندارد
                val layered = file.extension.equals("psd", true) || file.extension.equals("ai", true) || file.extension.equals("m4a", true)
                if (!layered) {
                    setNeutralButton(AppLang.t("ذخیره در گالری گوشی", "Save to phone gallery")) { _, _ -> saveToPhone(file) }
                    setNegativeButton(AppLang.t("چاپ", "Print")) { _, _ -> com.example.persianfontkeyboard.print.PrintHelper.onPrintFileClicked(this@FreeDesignActivity, file) }
                } else {
                    setNegativeButton(AppLang.t("بستن", "Close"), null)
                }
            }
            .showStyled()
    }

    private fun exportFailed(loading: AlertDialog, message: String) {
        if (isFinishing || isDestroyed) return
        loading.dismiss()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun saveToPhone(file: File) {
        if (!file.exists()) {
            Toast.makeText(this, AppLang.t("فایل پیدا نشد", "File not found"), Toast.LENGTH_SHORT).show()
            return
        }
        val ok = FreeDesignStore.saveToPhone(this, file)
        Toast.makeText(
            this,
            if (ok) AppLang.t("در گالری گوشی (پوشهٔ DabireIrani) ذخیره شد", "Saved to the phone gallery (DabireIrani folder)")
            else AppLang.t("در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گالری استفاده کنید", "On this Android version use “Share” to save to the gallery"),
            Toast.LENGTH_LONG
        ).show()
    }

    private fun shareFile(file: File) {
        try {
            val intent = if (file.parentFile?.name == StickerUtils.FOLDER)
                StickerUtils.shareIntent(this, file) else FreeDesignStore.shareIntent(this, file)
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("اشتراک‌گذاری ممکن نشد", "Sharing wasn't possible"), Toast.LENGTH_SHORT).show()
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
        return AlertDialog.Builder(this).setView(box).setCancelable(false).showStyled()
    }

    /** چاپ طراحی فعلی (بدون نیاز به ذخیره‌کردن). */
    private fun printDesign() {
        if (!canvasReady()) return
        stopPlay()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("چاپ طراحی", "Print design"))
            .setItems(arrayOf(
                AppLang.t("چاپ روی کاغذ (دوبعدی)", "Print on paper (2D)"),
                AppLang.t("چاپ سه‌بعدی (ساخت مدل STL و ارسال به سامانهٔ چاپ)", "3D print (build an STL model and send to the printing system)"),
                AppLang.t("برش / حکاکی لیزری (ساخت G-code برای لیزر و CNC)", "Laser cut / engrave (build G-code for laser and CNC)")
            )) { _, which ->
                when (which) {
                    0 -> printDesign2D()
                    1 -> printDesign3D()
                    else -> printDesignLaser()
                }
            }
            .showStyled()
    }

    /** مدل STL قابل‌چاپ از همین طراحی (قلم‌های سه‌بعدی ثابت و متحرک) می‌سازد و سامانهٔ چاپ سه‌بعدی را باز می‌کند. */
    private fun printDesign3D() {
        if (!canvasReady()) return
        val loading = progress(AppLang.t("در حال ساخت مدل سه‌بعدی…", "Building the 3D model…"))
        thread {
            try {
                val r = FreeDesign3DPrint.export(this, canvas)
                runOnUiThread {
                    loading.dismiss()
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val size = String.format(java.util.Locale.US, "%.0f×%.0f×%.1f", r.widthMm, r.depthMm, r.heightMm)
                    Toast.makeText(
                        this,
                        (if (r.watertight) AppLang.t("مدل سالم و قابل‌چاپ ساخته شد", "A sound, printable model was built") else AppLang.t("مدل ساخته شد؛ پیش از چاپ در سامانه «تعمیر مش» را بزنید", "The model was built; before printing tap “Repair mesh” in the system")) +
                            " ($size mm)",
                        Toast.LENGTH_LONG
                    ).show()
                    com.example.persianfontkeyboard.print.PrintHelper.openModel3D(this, r.file, AppLang.t("طراحی آزاد", "Free Design"))
                }
            } catch (e: Throwable) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("ساخت مدل سه‌بعدی ناموفق بود", "Building the 3D model failed")) }
            }
        }
    }

    /** طراحی فعلی را به‌صورت تصویر به تب «لیزر» سامانهٔ چاپگری می‌فرستد. */
    private fun printDesignLaser() {
        if (!canvasReady()) return
        stopPlay()
        val loading = progress(AppLang.t("در حال آماده‌سازی برای لیزر…", "Preparing for the laser…"))
        thread {
            try {
                val b = canvas.renderFinal(1f)
                val f = File(cacheDir, "laser_design_${System.currentTimeMillis()}.png")
                java.io.FileOutputStream(f).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                runOnUiThread {
                    loading.dismiss()
                    if (!isFinishing && !isDestroyed) com.example.persianfontkeyboard.print.PrintHelper.openLaser(this, image = android.net.Uri.fromFile(f))
                }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("آماده‌سازی برای لیزر ناموفق بود", "Preparing for the laser failed")) }
            }
        }
    }

    private fun printDesign2D() {
        if (!canvasReady()) return
        stopPlay()
        val loading = progress(AppLang.t("در حال آماده‌سازی چاپ…", "Preparing the print…"))
        thread {
            try {
                val b = canvas.renderFinal(1f)
                runOnUiThread {
                    loading.dismiss()
                    if (!isFinishing && !isDestroyed) com.example.persianfontkeyboard.print.PrintHelper.onPrintBitmapClicked(this, b, AppLang.t("طراحی آزاد", "Free Design"))
                }
            } catch (e: Exception) {
                runOnUiThread { exportFailed(loading, e.message ?: AppLang.t("آماده‌سازی چاپ ناموفق بود", "Preparing the print failed")) }
            }
        }
    }

    private fun shareLastOrPrompt() {
        val file = lastSaved
        if (file != null && file.exists()) {
            shareFile(file)
        } else {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("اشتراک", "Share"))
                .setMessage(AppLang.t("ابتدا طراحی را ذخیره کنید، سپس می‌توانید آن را به اشتراک بگذارید.", "First save the design, then you can share it."))
                .setPositiveButton(AppLang.t("ذخیره ثابت", "Save static")) { _, _ -> saveStatic() }
                .setNeutralButton(AppLang.t("ذخیره متحرک", "Save animated")) { _, _ -> saveAnimated() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }
}
