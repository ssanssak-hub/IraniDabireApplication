package com.example.persianfontkeyboard.stylus

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.ImageTextEditorActivity
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.StickerUtils
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.physical.EditorAction
import com.example.persianfontkeyboard.physical.EditorShortcuts
import com.example.persianfontkeyboard.physical.ShortcutHelp
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «سامانه قلم نوری» (Stylus / S-Pen): منوی اصلی ← سامانه قلم نوری.
 *
 *  • نوشتن و نقاشی با حساسیت به فشار، شیب و سرعت؛ ۷ نوع قلم با بافت دانه‌دار برای مداد و قلم‌مو.
 *  • ته قلم، دکمهٔ S-Pen، نشانگر شناور، رد کف دست، حالت انگشت، حالت بدون تأخیر.
 *  • ۴ لایه، چند صفحه (خروجی PDF)، پاک‌کن پیکسلی و خطی، تشخیص و صاف‌کردن شکل، پریست‌های قلم.
 *  • تشخیص دست‌خط فارسی/انگلیسی/عربی به متن و درج در ویرایشگر اصلی.
 *  • ارسال به «طراحی آزاد» و «نوشتن روی عکس»، ساخت استیکر، حاشیه‌نویسی روی عکس/اسکرین‌شات.
 */
class StylusSystemActivity : AppCompatActivity() {

    companion object {
        /** اگر true باشد، متنِ تشخیص‌داده‌شده به ویرایشگر اصلی برمی‌گردد. */
        const val EXTRA_FOR_RESULT = "stylus_for_result"
        const val EXTRA_RESULT_TEXT = "stylus_result_text"

        private val PALETTE = intArrayOf(
            0xFF1A1A1A.toInt(), 0xFF1565C0.toInt(), 0xFFD32F2F.toInt(), 0xFF2E7D32.toInt(),
            0xFFF57C00.toInt(), 0xFF6A1B9A.toInt(), 0xFF5D4037.toInt(), 0xFF00897B.toInt(),
            0xFFC2185B.toInt(), 0xFFFBC02D.toInt(), 0xFF757575.toInt(), 0xFFFFFFFF.toInt()
        )
    }

    private lateinit var s: StylusSettings
    private lateinit var pages: StylusPages
    private lateinit var canvasView: StylusCanvasView
    private lateinit var statsView: TextView
    private lateinit var trayHost: LinearLayout
    private lateinit var undoBtn: TextView
    private lateinit var redoBtn: TextView

    private var forResult = false

    /** آخرین ضربه‌هایی که برای تشخیص فرستاده شد (برای ذخیرهٔ دست‌خط سریع و تطبیق با دست‌خط‌های موجود). */
    private var lastStrokes: List<List<InkPoint>> = emptyList()
    private var pendingImport: Uri? = null

    /** تا صفحه از دیسک نیامده، ذخیره نمی‌شود (وگرنه بومِ خالی روی فایل صفحه نوشته می‌شد). */
    private var pageReady = false
    private var loadGeneration = 0

    /** حرکات هوایی سامسونگ (Air Actions)؛ فقط وقتی کتابخانهٔ S Pen Remote در برنامه باشد کار می‌کند. */
    private lateinit var air: StylusAirActions

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) importImage(uri, false)
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)
    private fun toast(fa: String, en: String, long: Boolean = false) =
        Toast.makeText(this, AppLang.t(fa, en), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ ساخت صفحه

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        s = StylusPrefs.load(this)
        pages = StylusPages(this)
        air = StylusAirActions(this) { g -> handleAirGesture(g) }
        forResult = intent.getBooleanExtra(EXTRA_FOR_RESULT, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }

        root.addView(buildToolbar(), LinearLayout.LayoutParams(-1, -2))

        statsView = TextView(this).apply {
            textSize = 11f
            setTextColor(color(R.attr.appSecondaryText))
            textDirection = AppLang.textDirection
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setBackgroundColor(color(R.attr.appSurface))
            text = AppLang.t(
                "با قلم نوری روی بوم بکشید؛ فشار، شیب و دکمهٔ قلم اینجا زنده نشان داده می‌شود. برای صاف‌کردن شکل، قلم را در پایان خط نگه دارید.",
                "Draw with your stylus; pressure, tilt and the pen button show here live. Hold the pen at the end of a line to snap shapes."
            )
            maxLines = 2
            visibility = if (s.showLiveStats) View.VISIBLE else View.GONE
        }
        root.addView(statsView, LinearLayout.LayoutParams(-1, -2))

        canvasView = StylusCanvasView(this).apply {
            settings = s
            onLive = { live -> showLive(live) }
            onHistoryChanged = { refreshHistoryButtons() }
            onColorPicked = { c ->
                updateCfg(rebuildTray = true) { it.copy(color = c) }
                toast("رنگ برداشته شد", "Color picked")
            }
            onBlocked = { toast("این لایه مخفی یا قفل است", "This layer is hidden or locked") }
        }
        root.addView(canvasView, LinearLayout.LayoutParams(-1, 0, 1f))

        trayHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        root.addView(trayHost, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.STYLUS_SYSTEM)
        buildTray()

        // عکس/اسکرین‌شاتی که از برنامهٔ دیگر اشتراک شده
        if (savedInstanceState == null && intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            pendingImport = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }
        loadCurrentPage()
        refreshHistoryButtons()
    }

    override fun onStart() {
        super.onStart()
        if (s.airActions) air.start()
    }

    override fun onStop() {
        super.onStop()
        air.stop()
    }

    override fun onPause() {
        super.onPause()
        savePage()
    }

    /** انجام کاری که کاربر برای حرکت هوایی انتخاب کرده است. */
    private fun handleAirGesture(g: AirGesture) {
        if (!s.airActions) return
        val action = when (g) {
            AirGesture.CLICK -> s.airClick
            AirGesture.LEFT -> s.airSwipeLeft
            AirGesture.RIGHT -> s.airSwipeRight
            AirGesture.UP -> s.airSwipeUp
            AirGesture.DOWN -> s.airSwipeDown
        }
        when (action) {
            AirAction.NONE -> return
            AirAction.UNDO -> canvasView.undo()
            AirAction.REDO -> canvasView.redo()
            AirAction.NEXT_COLOR -> {
                val i = PALETTE.indexOf(s.cfg.color)
                val next = PALETTE[(i + 1).mod(PALETTE.size)]
                updateCfg(rebuildTray = true) { it.copy(color = next) }
            }
            AirAction.SIZE_UP -> updateCfg(rebuildTray = true) { it.copy(baseSize = (it.baseSize * 1.25f + 0.5f).coerceIn(1f, 60f)) }
            AirAction.SIZE_DOWN -> updateCfg(rebuildTray = true) { it.copy(baseSize = (it.baseSize / 1.25f - 0.5f).coerceIn(1f, 60f)) }
        }
        if (s.haptics) canvasView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }

    override fun onDestroy() {
        super.onDestroy()
        pages.shutdown()
    }

    private fun barButton(glyph: String, desc: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = glyph
            textSize = 19f
            gravity = Gravity.CENTER
            minWidth = dp(38)
            minHeight = dp(38)
            contentDescription = desc
            setTextColor(color(R.attr.appToolbarText))
            setOnClickListener { onClick() }
        }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("سامانه قلم نوری", "Stylus system")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
                maxLines = 1
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        undoBtn = barButton("↶", AppLang.t("برگرداندن", "Undo")) { canvasView.undo() }
        redoBtn = barButton("↷", AppLang.t("جلو بردن", "Redo")) { canvasView.redo() }
        bar.addView(undoBtn)
        bar.addView(redoBtn)
        bar.addView(barButton("⤢", AppLang.t("نمایش کامل صفحه", "Fit page")) { canvasView.fitToView() })
        bar.addView(barButton("⚙", AppLang.t("تنظیمات قلم", "Pen settings")) { showSettings() })
        bar.addView(barButton("⋮", AppLang.t("بیشتر", "More")) { showMore() })
        return bar
    }

    private fun refreshHistoryButtons() {
        undoBtn.alpha = if (canvasView.canUndo) 1f else 0.35f
        redoBtn.alpha = if (canvasView.canRedo) 1f else 0.35f
    }

    private fun showLive(l: StylusLive) {
        if (!s.showLiveStats) return
        val parts = ArrayList<String>()
        parts += l.tool
        if (l.down) {
            parts += AppLang.t("فشار", "Pressure") + " ${(l.rawPressure * 100).toInt()}% → ${(l.pressure * 100).toInt()}%"
            parts += AppLang.t("شیب", "Tilt") + " ${l.tiltDeg.toInt()}°"
            parts += AppLang.t("سرعت", "Speed") + " ${"%.1f".format(Locale.US, l.speed)}"
        } else {
            parts += AppLang.t("شناور", "Hover") + " ${"%.2f".format(Locale.US, l.hoverDistance)}"
            parts += AppLang.t("شیب", "Tilt") + " ${l.tiltDeg.toInt()}°"
        }
        val btn = (l.buttons and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0
        if (btn) parts += AppLang.t("دکمهٔ قلم ✓", "Pen button ✓")
        statsView.text = parts.joinToString("  ·  ")
    }

    // ------------------------------------------------------------------ ابزار پایین صفحه

    private fun penTitle(p: StylusPenType): String = when (p) {
        StylusPenType.BALLPOINT -> AppLang.t("خودکار", "Ballpoint")
        StylusPenType.FOUNTAIN -> AppLang.t("خودنویس", "Fountain pen")
        StylusPenType.BRUSH -> AppLang.t("قلم‌مو", "Brush")
        StylusPenType.PENCIL -> AppLang.t("مداد", "Pencil")
        StylusPenType.MARKER -> AppLang.t("ماژیک", "Marker")
        StylusPenType.HIGHLIGHTER -> AppLang.t("هایلایتر", "Highlighter")
        StylusPenType.CALLIGRAPHY -> AppLang.t("خوشنویسی", "Calligraphy")
    }

    private fun accentButton(text: String, on: Boolean, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 11.5f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(if (on) color(R.attr.appOnAccent) else textColor())
            backgroundTintList = ColorStateList.valueOf(if (on) color(R.attr.appAccent) else color(R.attr.appBackground))
            setOnClickListener { onClick() }
        }

    private fun toggleEraser(k: EraserKind) {
        canvasView.forceEraser = if (canvasView.forceEraser == k) null else k
        buildTray()
    }

    private fun symmetryTitle(m: SymmetryMode): String = when (m) {
        SymmetryMode.NONE -> AppLang.t("قرینه", "Mirror")
        SymmetryMode.VERTICAL -> AppLang.t("قرینهٔ چپ‌وراست", "Mirror left/right")
        SymmetryMode.HORIZONTAL -> AppLang.t("قرینهٔ بالاوپایین", "Mirror top/bottom")
        SymmetryMode.QUAD -> AppLang.t("قرینهٔ چهارتایی", "Mirror ×4")
    }

    private fun cycleSymmetry() {
        canvasView.symmetry = canvasView.symmetry.next()
        buildTray()
    }

    private fun buildTray() {
        trayHost.removeAllViews()
        val erasing = canvasView.forceEraser != null

        // ردیف ۱: نوع قلم، پاک‌کن‌ها و پریست
        val pens = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (p in StylusPenType.values()) {
            val on = !erasing && p == s.cfg.pen
            pens.addView(
                accentButton(penTitle(p), on) {
                    canvasView.forceEraser = null
                    updateCfg(rebuildTray = true) { c -> c.copy(pen = p) }
                },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
            )
        }
        pens.addView(
            accentButton("🧽 " + AppLang.t("پاک‌کن", "Eraser"), canvasView.forceEraser == EraserKind.PIXEL) {
                toggleEraser(EraserKind.PIXEL)
            },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        )
        pens.addView(
            accentButton("⌫ " + AppLang.t("پاک‌کن خط", "Stroke eraser"), canvasView.forceEraser == EraserKind.STROKE) {
                toggleEraser(EraserKind.STROKE)
            },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        )
        pens.addView(
            accentButton("🪞 " + symmetryTitle(canvasView.symmetry), canvasView.symmetry != SymmetryMode.NONE) { cycleSymmetry() },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        )
        pens.addView(
            accentButton("⭐ " + AppLang.t("پریست", "Presets"), false) { showPresets() },
            LinearLayout.LayoutParams(-2, -2)
        )
        trayHost.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(pens)
        })

        // ردیف ۲: اندازه
        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val label = TextView(this).apply {
            textSize = 12f
            setTextColor(textColor())
            minWidth = dp(74)
            text = AppLang.t("اندازه", "Size") + " ${s.cfg.baseSize.toInt()}"
        }
        sizeRow.addView(label)
        sizeRow.addView(
            SeekBar(this).apply {
                max = 59
                progress = (s.cfg.baseSize.toInt() - 1).coerceIn(0, 59)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val size = (value + 1).toFloat()
                        label.text = AppLang.t("اندازه", "Size") + " ${size.toInt()}"
                        updateCfg { c -> c.copy(baseSize = size) }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        trayHost.addView(sizeRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        // ردیف ۳: رنگ‌ها
        val colors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val accent = color(R.attr.appAccent)
        for (c in PALETTE) {
            val selected = c == s.cfg.color
            colors.addView(
                View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(c)
                        setStroke(dp(if (selected) 3 else 1), if (selected) accent else 0x66808080)
                    }
                    contentDescription = AppLang.t("رنگ", "Color")
                    setOnClickListener {
                        canvasView.forceEraser = null
                        updateCfg(rebuildTray = true) { cfg -> cfg.copy(color = c) }
                    }
                },
                LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                    marginEnd = dp(8)
                    topMargin = dp(4)
                    bottomMargin = dp(2)
                }
            )
        }
        colors.addView(accentButton("🎨", s.cfg.color !in PALETTE) { pickCustomColor() })
        trayHost.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(colors)
        })

        // ردیف ۴: صفحه‌ها و لایه‌ها
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun gap() = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        nav.addView(accentButton("◀", false) { switchPage(pages.index - 1) }, gap())
        nav.addView(
            accentButton(AppLang.t("صفحه", "Page") + " ${pages.index + 1}/${pages.count}", false) { showPages() },
            gap()
        )
        nav.addView(accentButton("▶", false) { switchPage(pages.index + 1) }, gap())
        nav.addView(accentButton("＋", false) { addPage() }, gap())
        for (i in 0 until StylusCanvasView.LAYER_COUNT) {
            val info = canvasView.layers[i]
            val title = AppLang.t("لایه ", "L") + (i + 1) + (if (info.locked) " 🔒" else "")
            val b = accentButton(title, canvasView.activeLayer == i) {
                canvasView.activeLayer = i
                buildTray()
            }
            b.alpha = if (info.visible) 1f else 0.45f
            b.setOnLongClickListener {
                canvasView.setLayerVisible(i, !canvasView.layers[i].visible)
                buildTray()
                true
            }
            nav.addView(b, gap())
        }
        nav.addView(accentButton("⋯", false) { showLayers() }, LinearLayout.LayoutParams(-2, -2))
        trayHost.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(nav)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
    }

    // ------------------------------------------------------------------ ذخیرهٔ تنظیمات

    private fun update(rebuildTray: Boolean = false, f: (StylusSettings) -> StylusSettings) {
        s = f(s)
        StylusPrefs.save(this, s)
        canvasView.settings = s
        statsView.visibility = if (s.showLiveStats) View.VISIBLE else View.GONE
        if (::air.isInitialized) {
            if (s.airActions) air.start() else air.stop()
        }
        if (rebuildTray) buildTray()
    }

    private fun updateCfg(rebuildTray: Boolean = false, f: (StylusConfig) -> StylusConfig) =
        update(rebuildTray) { it.copy(cfg = f(it.cfg)) }

    // ------------------------------------------------------------------ صفحه‌ها

    private fun savePage() {
        if (!::canvasView.isInitialized || !::pages.isInitialized) return
        // صفحهٔ در حال بارگذاری ذخیره نمی‌شود
        if (!pageReady) return
        pages.saveCurrent(
            if (canvasView.isEmpty) null else canvasView.snapshotInk(),
            canvasView.backgroundImage
        )
    }

    private fun loadCurrentPage() {
        pageReady = false
        val generation = ++loadGeneration
        pages.loadCurrent { ink, bg ->
            // اگر در این فاصله صفحه عوض شده، نتیجهٔ قدیمی دور ریخته می‌شود
            if (isFinishing || isDestroyed || generation != loadGeneration) return@loadCurrent
            pageReady = true
            if (ink != null) canvasView.loadBase(ink)
            if (bg != null) canvasView.setBackgroundImage(bg)
            val uri = pendingImport
            if (uri != null) {
                pendingImport = null
                importImage(uri, true)
            }
        }
    }

    private fun switchPage(newIndex: Int) {
        if (newIndex < 0 || newIndex >= pages.count || newIndex == pages.index) return
        savePage()
        pages.goTo(newIndex)
        canvasView.resetDocument()
        loadCurrentPage()
        buildTray()
    }

    private fun addPage() {
        savePage()
        if (!pages.addAfterCurrent()) {
            toast("به بیشترین تعداد صفحه رسیده‌اید", "Page limit reached")
            return
        }
        canvasView.resetDocument()
        // صفحهٔ تازه خالی است؛ بارگذاریِ در راهِ صفحهٔ قبل را باطل کن
        loadGeneration++
        pageReady = true
        buildTray()
    }

    private fun duplicatePage() {
        if (!pageReady) return
        val ink = if (canvasView.isEmpty) null else canvasView.snapshotInk()
        val bg = canvasView.backgroundImage
        if (!pages.duplicateCurrent(ink, bg)) {
            toast("به بیشترین تعداد صفحه رسیده‌اید", "Page limit reached")
            return
        }
        canvasView.resetDocument()
        loadCurrentPage()
        buildTray()
    }

    private fun showPages() {
        val names = Array(pages.count) { i ->
            AppLang.t("صفحه ", "Page ") + (i + 1) + if (i == pages.index) "  ✓" else ""
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("صفحه‌ها", "Pages"))
            .setItems(names) { _, i -> switchPage(i) }
            .setPositiveButton(AppLang.t("صفحهٔ تازه", "New page")) { _, _ -> addPage() }
            .setNeutralButton(AppLang.t("حذف این صفحه", "Delete this page")) { _, _ -> confirmDeletePage() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
    }

    private fun confirmDeletePage() {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این صفحه حذف شود؟ قابل برگشت نیست.", "Delete this page? This can't be undone."))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                pages.deleteCurrent()
                canvasView.resetDocument()
                loadCurrentPage()
                buildTray()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    // ------------------------------------------------------------------ لایه‌ها

    private fun showLayers() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        box.addView(label(
            AppLang.t(
                "لایهٔ بالاتر روی لایهٔ پایین‌تر می‌افتد. پاک‌کن فقط لایهٔ فعال را پاک می‌کند. در نوار پایین، لمس طولانی روی یک لایه آن را نمایان/مخفی می‌کند.",
                "A higher layer sits above a lower one. The eraser only affects the active layer. In the bottom bar, long-press a layer to show/hide it."
            ), 11.5f
        ).apply { setTextColor(color(R.attr.appSecondaryText)) })
        for (i in 0 until StylusCanvasView.LAYER_COUNT) {
            val info = canvasView.layers[i]
            val count = canvasView.layerStrokeCount(i)
            box.addView(
                label(AppLang.t("لایه ", "Layer ") + (i + 1) + "  ($count)", 13.5f, true)
                    .apply { setPadding(0, dp(12), 0, 0) }
            )
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(switchRow(AppLang.t("نمایان", "Visible"), info.visible) { v ->
                canvasView.setLayerVisible(i, v)
                buildTray()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(switchRow(AppLang.t("قفل", "Locked"), info.locked) { v ->
                canvasView.setLayerLocked(i, v)
                buildTray()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(accentButton(AppLang.t("پاک‌کردن", "Clear"), false) {
                if (i == 0 && canvasView.hasSavedInk) {
                    AlertDialog.Builder(this)
                        .setMessage(AppLang.t("نوشته‌های ذخیره‌شدهٔ قبلی هم در این لایه‌اند و پاک کردنشان قابل برگشت نیست. پاک شوند؟", "This layer also holds previously saved ink, which can't be restored once cleared. Clear it?"))
                        .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ ->
                            canvasView.clearLayer(0)
                            canvasView.clearSavedInk()
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showPersian()
                } else {
                    canvasView.clearLayer(i)
                    toast("لایه پاک شد (با «برگرداندن» برمی‌گردد)", "Layer cleared (Undo restores it)")
                }
            })
            box.addView(row)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("لایه‌ها", "Layers"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
    }

    // ------------------------------------------------------------------ پریست‌ها

    private fun showPresets() {
        val list = StylusPresetStore.all(this)
        val names = list.map { (if (it.builtIn) "•  " else "★  ") + it.name }.toTypedArray()
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("پریست‌های قلم", "Pen presets"))
            .setItems(names) { _, i -> applyPreset(list[i]) }
            .setPositiveButton(AppLang.t("ذخیرهٔ قلم فعلی…", "Save current pen…")) { _, _ -> promptSavePreset() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
        dialog.listView?.setOnItemLongClickListener { _, _, pos, _ ->
            val p = list[pos]
            if (p.builtIn) {
                toast("پریست‌های آماده حذف نمی‌شوند", "Built-in presets can't be deleted")
            } else {
                AlertDialog.Builder(this)
                    .setMessage(AppLang.t("پریست «${p.name}» حذف شود؟", "Delete preset “${p.name}”?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        StylusPresetStore.deleteUser(this, p.name)
                        dialog.dismiss()
                        showPresets()
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showPersian()
            }
            true
        }
    }

    /** واسنجی فشار مخصوص هر قلم است؛ پس با پریست عوض نمی‌شود. */
    private fun applyPreset(p: StylusPreset) {
        canvasView.forceEraser = null
        update(rebuildTray = true) {
            it.copy(cfg = p.cfg.copy(curve = it.cfg.curve, customMaxPressure = it.cfg.customMaxPressure))
        }
        toast("پریست «${p.name}» اعمال شد", "Preset “${p.name}” applied")
    }

    private fun promptSavePreset() {
        val input = EditText(this).apply {
            hint = AppLang.t("نام پریست", "Preset name")
            setText(penTitle(s.cfg.pen))
            setSelectAllOnFocus(true)
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیرهٔ پریست", "Save preset"))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    StylusPresetStore.saveUser(this, name, s.cfg)
                    toast("پریست ذخیره شد", "Preset saved")
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    // ------------------------------------------------------------------ پنجرهٔ تنظیمات

    private fun label(text: String, sizeSp: Float = 12.5f, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = AppLang.textDirection
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        }

    private fun section(title: String): TextView =
        label(title, 14f, true).apply {
            setTextColor(color(R.attr.appAccent))
            setPadding(0, dp(16), 0, dp(4))
        }

    /** ردیف دکمه‌های انتخابی؛ ظاهر مورد انتخاب‌شده در جا عوض می‌شود (بدون ساخت دوبارهٔ پنجره). */
    private fun <T> chips(items: List<T>, selected: T, title: (T) -> String, onPick: (T) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val buttons = ArrayList<Pair<T, Button>>()
        var current = selected
        fun style() {
            for ((item, b) in buttons) {
                val on = item == current
                b.setTextColor(if (on) color(R.attr.appOnAccent) else textColor())
                b.backgroundTintList = ColorStateList.valueOf(if (on) color(R.attr.appAccent) else color(R.attr.appBackground))
            }
        }
        for (item in items) {
            val b = Button(this).apply {
                text = title(item)
                textSize = 11.5f
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setOnClickListener {
                    current = item
                    style()
                    onPick(item)
                }
            }
            buttons += item to b
            row.addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        style()
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun switchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit): SwitchCompat =
        SwitchCompat(this).apply {
            this.text = text
            isChecked = checked
            textSize = 12.5f
            setTextColor(textColor())
            setPadding(0, dp(6), 0, dp(6))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }

    private fun sliderRow(
        title: String, min: Float, max: Float, value: Float,
        fmt: (Float) -> String, onChange: (Float) -> Unit
    ): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tv = label("$title: ${fmt(value)}")
        box.addView(tv)
        box.addView(SeekBar(this).apply {
            this.max = 1000
            progress = (((value - min) / (max - min)) * 1000f).toInt().coerceIn(0, 1000)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = min + (max - min) * p / 1000f
                    tv.text = "$title: ${fmt(v)}"
                    onChange(v)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        return box
    }

    private fun pct(v: Float) = "${(v * 100).toInt()}%"

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }

        // --- نوع قلم
        box.addView(section(AppLang.t("نوع قلم", "Pen type")))
        box.addView(chips(StylusPenType.values().toList(), s.cfg.pen, { penTitle(it) }) { p ->
            canvasView.forceEraser = null
            updateCfg(rebuildTray = true) { it.copy(pen = p) }
        })
        box.addView(label(
            AppLang.t(
                "خودنویس و قلم‌مو با فشار ضخیم می‌شوند؛ مداد با شیب قلم سایه می‌زند؛ خوشنویسی نوک تخت دارد؛ ماژیک و هایلایتر نیمه‌شفاف‌اند.",
                "Fountain pen and brush thicken with pressure; the pencil shades with pen tilt; calligraphy has a flat nib; marker and highlighter are translucent."
            ), 11f
        ).apply { setTextColor(color(R.attr.appSecondaryText)); setPadding(0, dp(4), 0, 0) })
        box.addView(sliderRow(AppLang.t("بافت دانه‌دار (مداد و قلم‌مو)", "Grain texture (pencil and brush)"), 0f, 1f, s.cfg.texture, { pct(it) }) { v ->
            updateCfg { it.copy(texture = v) }
        })

        // --- فشار
        box.addView(section(AppLang.t("حساسیت به فشار", "Pressure sensitivity")))
        box.addView(chips(
            listOf(PressureCurve.SOFT, PressureCurve.NORMAL, PressureCurve.FIRM, PressureCurve.CUSTOM), s.cfg.curve,
            {
                when (it) {
                    PressureCurve.SOFT -> AppLang.t("نرم", "Soft")
                    PressureCurve.NORMAL -> AppLang.t("معمولی", "Normal")
                    PressureCurve.FIRM -> AppLang.t("سفت", "Firm")
                    PressureCurve.CUSTOM -> AppLang.t("واسنجی‌شده", "Calibrated")
                }
            }
        ) { c -> updateCfg { it.copy(curve = c) } })
        box.addView(sliderRow(AppLang.t("حساسیت", "Sensitivity"), 0f, 1f, s.cfg.pressureSensitivity, { pct(it) }) { v ->
            updateCfg { it.copy(pressureSensitivity = v) }
        })
        box.addView(sliderRow(AppLang.t("کمترین ضخامت (فشار کم)", "Min width (light touch)"), 0.05f, 1f, s.cfg.minWidthRatio, { pct(it) }) { v ->
            updateCfg { it.copy(minWidthRatio = v) }
        })
        box.addView(sliderRow(AppLang.t("بیشترین ضخامت (فشار کامل)", "Max width (full pressure)"), 1f, 6f, s.cfg.maxWidthRatio, { "%.1f×".format(Locale.US, it) }) { v ->
            updateCfg { it.copy(maxWidthRatio = v) }
        })
        box.addView(
            accentButton(AppLang.t("واسنجی و آزمون فشار…", "Calibrate and test pressure…"), false) { showCalibration() },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) }
        )

        // --- شیب و سرعت و هموارسازی
        box.addView(section(AppLang.t("شیب، سرعت و نرمی خط", "Tilt, speed and smoothing")))
        box.addView(sliderRow(AppLang.t("اثر شیب قلم (مداد و قلم‌مو)", "Tilt effect (pencil and brush)"), 0f, 1f, s.cfg.tiltSensitivity, { pct(it) }) { v ->
            updateCfg { it.copy(tiltSensitivity = v) }
        })
        box.addView(sliderRow(AppLang.t("نازک شدن با سرعت", "Thinning with speed"), 0f, 1f, s.cfg.velocityThinning, { pct(it) }) { v ->
            updateCfg { it.copy(velocityThinning = v) }
        })
        box.addView(sliderRow(AppLang.t("هموارسازی خط", "Line smoothing"), 0f, 0.92f, s.cfg.smoothing, { pct(it / 0.92f) }) { v ->
            updateCfg { it.copy(smoothing = v) }
        })
        box.addView(switchRow(AppLang.t("صاف‌کردن شکل: قلم را در پایان خط نگه دارید تا خط، دایره یا مستطیل درست شود", "Shape snapping: hold the pen at the end of a stroke to get a clean line, circle or rectangle"), s.shapeSnap) { v ->
            update { it.copy(shapeSnap = v) }
        })

        // --- دکمهٔ قلم و پاک‌کن
        box.addView(section(AppLang.t("دکمهٔ کنار قلم (S-Pen) و پاک‌کن", "Pen side button (S-Pen) and eraser")))
        box.addView(chips(
            ButtonAction.values().toList(), s.buttonAction,
            {
                when (it) {
                    ButtonAction.NONE -> AppLang.t("بی‌کار", "None")
                    ButtonAction.ERASER -> AppLang.t("پاک‌کن", "Eraser")
                    ButtonAction.UNDO -> AppLang.t("برگرداندن", "Undo")
                    ButtonAction.PICK_COLOR -> AppLang.t("قطره‌چکان رنگ", "Color picker")
                    ButtonAction.PAN -> AppLang.t("جابه‌جایی بوم", "Pan canvas")
                }
            }
        ) { a -> update { it.copy(buttonAction = a) } })
        box.addView(label(
            AppLang.t(
                "پاک‌کن، قطره‌چکان و جابه‌جایی تا وقتی دکمه را نگه دارید فعال‌اند. «برگرداندن» با هر کلیک دکمه کار می‌کند (حتی در هوا).",
                "Eraser, picker and pan stay active while you hold the button. “Undo” works on every click (even in the air)."
            ), 11f
        ).apply { setTextColor(color(R.attr.appSecondaryText)); setPadding(0, dp(4), 0, 0) })
        box.addView(label(AppLang.t("نوع پاک‌کنِ ته قلم و دکمه:", "Eraser type for the pen end and button:"), 12f)
            .apply { setPadding(0, dp(8), 0, dp(2)) })
        box.addView(chips(
            listOf(EraserKind.PIXEL, EraserKind.STROKE), s.eraserKind,
            {
                when (it) {
                    EraserKind.PIXEL -> AppLang.t("پیکسلی", "Pixel")
                    EraserKind.STROKE -> AppLang.t("خط به خط", "Whole stroke")
                }
            }
        ) { k -> update { it.copy(eraserKind = k) } })
        box.addView(switchRow(AppLang.t("ته قلم پاک‌کن باشد", "Pen eraser end erases"), s.eraserEndEnabled) { v ->
            update { it.copy(eraserEndEnabled = v) }
        })
        box.addView(switchRow(AppLang.t("نشانگر شناور بالای صفحه (Hover)", "Hover cursor above the screen"), s.hoverCursor) { v ->
            update { it.copy(hoverCursor = v) }
        })

        // --- حرکات هوایی سامسونگ
        box.addView(section(AppLang.t("حرکات هوایی سامسونگ (Air Actions)", "Samsung Air Actions")))
        box.addView(switchRow(AppLang.t("فعال بودن حرکات هوایی", "Enable Air Actions"), s.airActions) { v ->
            update { it.copy(airActions = v) }
        })
        box.addView(label(airStatusText(), 11f).apply { setTextColor(color(R.attr.appSecondaryText)); setPadding(0, dp(2), 0, dp(4)) })
        fun airTitle(a: AirAction) = when (a) {
            AirAction.NONE -> AppLang.t("بی‌کار", "None")
            AirAction.UNDO -> AppLang.t("برگرداندن", "Undo")
            AirAction.REDO -> AppLang.t("جلو بردن", "Redo")
            AirAction.NEXT_COLOR -> AppLang.t("رنگ بعدی", "Next color")
            AirAction.SIZE_UP -> AppLang.t("قلم کلفت‌تر", "Thicker pen")
            AirAction.SIZE_DOWN -> AppLang.t("قلم نازک‌تر", "Thinner pen")
        }
        fun airRow(title: String, cur: AirAction, set: (StylusSettings, AirAction) -> StylusSettings) {
            box.addView(label(title, 12f).apply { setPadding(0, dp(6), 0, dp(2)) })
            box.addView(chips(AirAction.values().toList(), cur, { airTitle(it) }) { a -> update { st -> set(st, a) } })
        }
        airRow(AppLang.t("کلیک دکمه در هوا:", "Button click in the air:"), s.airClick) { st, a -> st.copy(airClick = a) }
        airRow(AppLang.t("دکمه را نگه دارید و قلم را به چپ ببرید:", "Hold the button and swipe left:"), s.airSwipeLeft) { st, a -> st.copy(airSwipeLeft = a) }
        airRow(AppLang.t("نگه داشتن دکمه و حرکت به راست:", "Hold the button and swipe right:"), s.airSwipeRight) { st, a -> st.copy(airSwipeRight = a) }
        airRow(AppLang.t("نگه داشتن دکمه و حرکت به بالا:", "Hold the button and swipe up:"), s.airSwipeUp) { st, a -> st.copy(airSwipeUp = a) }
        airRow(AppLang.t("نگه داشتن دکمه و حرکت به پایین:", "Hold the button and swipe down:"), s.airSwipeDown) { st, a -> st.copy(airSwipeDown = a) }

        // --- انگشت
        box.addView(section(AppLang.t("انگشت و کف دست", "Finger and palm")))
        box.addView(chips(
            FingerMode.values().toList(), s.fingerMode,
            {
                when (it) {
                    FingerMode.DRAW -> AppLang.t("می‌کشد", "Draws")
                    FingerMode.PAN -> AppLang.t("فقط جابه‌جایی", "Pan only")
                    FingerMode.IGNORE -> AppLang.t("نادیده", "Ignored")
                }
            }
        ) { m -> update { it.copy(fingerMode = m) } })
        box.addView(switchRow(AppLang.t("رد کف دست (وقتی قلم نزدیک است انگشت نادیده شود)", "Palm rejection (ignore touch while the pen is near)"), s.palmRejection) { v ->
            update { it.copy(palmRejection = v) }
        })
        box.addView(switchRow(AppLang.t("بعد از اولین استفاده از قلم، انگشت دیگر نکشد", "After the pen is used, the finger stops drawing"), s.autoStylusOnly) { v ->
            update { it.copy(autoStylusOnly = v) }
        })

        // --- بوم
        box.addView(section(AppLang.t("بوم", "Canvas")))
        box.addView(chips(
            listOf(0, 1, 2, 3, 4), s.paper,
            {
                when (it) {
                    0 -> AppLang.t("سفید", "White")
                    1 -> AppLang.t("کاغذی", "Paper")
                    2 -> AppLang.t("خط‌دار", "Lined")
                    3 -> AppLang.t("شطرنجی", "Grid")
                    else -> AppLang.t("تیره", "Dark")
                }
            }
        ) { p ->
            update(rebuildTray = true) { st ->
                var c = st.cfg.color
                val dark = p == 4
                if (dark && luminance(c) < 0.2f) c = Color.WHITE
                if (!dark && c == Color.WHITE) c = 0xFF1A1A1A.toInt()
                st.copy(paper = p, cfg = st.cfg.copy(color = c))
            }
        })
        box.addView(switchRow(AppLang.t("نمایش زندهٔ فشار و شیب", "Show live pressure and tilt"), s.showLiveStats) { v ->
            update { it.copy(showLiveStats = v) }
        })
        box.addView(switchRow(AppLang.t("حالت بدون تأخیر (خط سریع‌تر دنبال قلم می‌آید)", "Low-latency mode (ink follows the pen faster)"), s.lowLatency) { v ->
            update { it.copy(lowLatency = v) }
        })
        box.addView(switchRow(AppLang.t("لرزش کوتاه (پاک‌کن و قطره‌چکان)", "Short vibration (eraser and picker)"), s.haptics) { v ->
            update { it.copy(haptics = v) }
        })

        // --- دکمه‌های پایین
        box.addView(
            accentButton(AppLang.t("اطلاعات قلم و دستگاه", "Pen and device info"), false) { showInfo() },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) }
        )

        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("تنظیمات قلم نوری", "Stylus settings"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("بازنشانی همه", "Reset all"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("همهٔ تنظیمات قلم نوری به پیش‌فرض برگردد؟ (پریست‌های شما می‌ماند)", "Reset all stylus settings to defaults? (Your presets are kept)"))
                .setPositiveButton(AppLang.t("بازنشانی", "Reset")) { _, _ ->
                    s = StylusPrefs.reset(this)
                    canvasView.settings = s
                    statsView.visibility = if (s.showLiveStats) View.VISIBLE else View.GONE
                    buildTray()
                    dialog.dismiss()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showPersian()
        }
    }

    private fun luminance(c: Int): Float =
        (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

    // ------------------------------------------------------------------ واسنجی فشار

    private fun showCalibration() {
        val pad = StylusPadView(this).apply {
            curve = s.cfg.curve
            sensitivity = s.cfg.pressureSensitivity
            customMax = s.cfg.customMaxPressure
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }
        box.addView(label(
            AppLang.t(
                "چند بار با قلم، از کم‌فشار تا محکم‌ترین فشار روی این کادر بکشید. بیشینهٔ فشار قلم شما ثبت می‌شود تا با فشار کامل به بیشترین ضخامت برسید.",
                "Draw on this box several times with your pen, from light to your hardest press. Your pen’s maximum pressure is recorded so a full press reaches the maximum width."
            ), 12f
        ))
        box.addView(pad, LinearLayout.LayoutParams(-1, dp(280)).apply { topMargin = dp(8) })

        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("واسنجی و آزمون فشار", "Pressure calibration and test"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیرهٔ واسنجی", "Save calibration"), null)
            .setNeutralButton(AppLang.t("از نو", "Restart"), null)
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { pad.resetTrace() }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (pad.calibrator.count < 8) {
                toast("نمونهٔ کافی نیست؛ چند بار روی کادر بکشید.", "Not enough samples; draw on the box a few times.", true)
                return@setOnClickListener
            }
            val m = pad.calibrator.maxPressure()
            updateCfg { it.copy(curve = PressureCurve.CUSTOM, customMaxPressure = m) }
            toast("ذخیره شد؛ بیشینهٔ فشار ${pct(m)}", "Saved; max pressure ${pct(m)}")
            dialog.dismiss()
        }
    }

    // ------------------------------------------------------------------ اطلاعات قلم

    private fun queryCapabilities(): StylusCapabilities {
        var name = ""
        var pressure = false
        var tilt = false
        var distance = false
        var pMax = 0f
        var found = false
        try {
            for (id in InputDevice.getDeviceIds()) {
                val d = InputDevice.getDevice(id) ?: continue
                if (!d.supportsSource(InputDevice.SOURCE_STYLUS)) continue
                found = true
                if (name.isEmpty()) name = d.name.orEmpty()
                d.getMotionRange(MotionEvent.AXIS_PRESSURE, InputDevice.SOURCE_STYLUS)?.let {
                    pressure = true
                    pMax = it.max
                }
                if (d.getMotionRange(MotionEvent.AXIS_TILT, InputDevice.SOURCE_STYLUS) != null) tilt = true
                if (d.getMotionRange(MotionEvent.AXIS_DISTANCE, InputDevice.SOURCE_STYLUS) != null) distance = true
            }
        } catch (_: Exception) {
        }
        val obs = canvasView.observed()
        return StylusCapabilities(
            hasStylusDevice = found || obs.stylusSeen,
            deviceName = name,
            supportsPressure = pressure || obs.maxPressure > 0f,
            supportsTilt = tilt || obs.tiltSeen,
            supportsDistance = distance || obs.hoverSeen,
            supportsEraserEnd = obs.eraserEndSeen,
            supportsButton = obs.buttonSeen,
            pressureMax = if (pMax > 0f) pMax else obs.maxPressure
        )
    }

    private fun airStatusText(): String = when {
        !s.airActions -> AppLang.t("خاموش است", "turned off")
        else -> when (air.status) {
            StylusAirActions.Status.CONNECTED -> AppLang.t("فعال است (کلیک دکمه و حرکت قلم در هوا)", "active (button click and pen movement in the air)")
            StylusAirActions.Status.CONNECTING -> AppLang.t("در حال اتصال به قلم…", "connecting to the pen…")
            StylusAirActions.Status.NOT_SAMSUNG -> AppLang.t("این گوشی سامسونگ نیست", "this is not a Samsung phone")
            StylusAirActions.Status.NO_SDK -> AppLang.t("کتابخانهٔ S Pen Remote در این نسخهٔ برنامه نیست", "the S Pen Remote library is not included in this build")
            StylusAirActions.Status.UNSUPPORTED -> AppLang.t("قلم یا گوشی از آن پشتیبانی نمی‌کند", "the pen or phone does not support it")
            StylusAirActions.Status.FAILED -> AppLang.t("اتصال به قلم برقرار نشد؛ قلم را نزدیک گوشی ببرید و دوباره باز کنید", "could not connect to the pen; bring it close to the phone and reopen")
            StylusAirActions.Status.IDLE -> AppLang.t("آماده", "ready")
        }
    }

    private fun showInfo() {
        val c = queryCapabilities()
        val spen = try {
            packageManager.hasSystemFeature("com.sec.feature.spen_usp")
        } catch (_: Exception) {
            false
        }
        fun mark(b: Boolean) = if (b) "✓" else "—"
        val sb = StringBuilder()
        sb.append(AppLang.t("دستگاه قلم: ", "Pen device: "))
            .append(if (c.hasStylusDevice) (c.deviceName.ifBlank { AppLang.t("شناسایی شد", "detected") }) else AppLang.t("هنوز شناسایی نشده", "not detected yet"))
            .append('\n')
        if (spen) sb.append(AppLang.t("گوشی دارای S-Pen سامسونگ است\n", "This phone has a Samsung S-Pen\n"))
        sb.append('\n')
        sb.append("${mark(c.supportsPressure)}  ").append(AppLang.t("حساسیت به فشار", "Pressure sensitivity"))
        if (c.pressureMax > 0f) sb.append("  (max ${"%.2f".format(Locale.US, c.pressureMax)})")
        sb.append('\n')
        sb.append("${mark(c.supportsTilt)}  ").append(AppLang.t("شیب قلم", "Pen tilt")).append('\n')
        sb.append("${mark(c.supportsDistance)}  ").append(AppLang.t("شناور (فاصله از صفحه)", "Hover (distance from screen)")).append('\n')
        sb.append("${mark(c.supportsButton)}  ").append(AppLang.t("دکمهٔ کنار قلم", "Side button")).append('\n')
        sb.append("${mark(c.supportsEraserEnd)}  ").append(AppLang.t("ته قلم (پاک‌کن)", "Eraser end")).append('\n')
        sb.append('\n')
        sb.append(
            AppLang.t(
                "علامت — یعنی هنوز در این نشست دیده نشده؛ با قلم روی بوم بکشید، دکمه را بزنید و ته قلم را بزنید، سپس دوباره این پنجره را باز کنید.\n\n",
                "A — means not seen yet in this session; draw with the pen, press the button and use the eraser end, then reopen this window.\n\n"
            )
        )
        sb.append(AppLang.t("حرکات هوایی سامسونگ (Air Actions): ", "Samsung Air Actions: ")).append(airStatusText())
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("اطلاعات قلم و دستگاه", "Pen and device info"))
            .setMessage(sb.toString())
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
    }

    // ------------------------------------------------------------------ بیشتر

    private fun showMore() {
        val items = arrayOf(
            AppLang.t("تشخیص دست‌خط به متن…", "Handwriting to text…"),
            AppLang.t("ارسال به «طراحی آزاد»", "Send to Free Design"),
            AppLang.t("ارسال به «نوشتن روی عکس»", "Send to Write on Image"),
            AppLang.t("ساخت استیکر (۵۱۲×۵۱۲)", "Make a sticker (512×512)"),
            AppLang.t("باز کردن عکس/اسکرین‌شات برای حاشیه‌نویسی…", "Open a photo/screenshot to annotate…"),
            AppLang.t("ذخیره در گالری (با کاغذ)", "Save to gallery (with paper)"),
            AppLang.t("ذخیره در گالری (پس‌زمینهٔ شفاف)", "Save to gallery (transparent)"),
            AppLang.t("اشتراک‌گذاری تصویر", "Share image"),
            AppLang.t("PDF همهٔ صفحه‌ها: ذخیره", "PDF of all pages: save"),
            AppLang.t("PDF همهٔ صفحه‌ها: اشتراک", "PDF of all pages: share"),
            AppLang.t("بزرگ‌نمایی +", "Zoom in +"),
            AppLang.t("کوچک‌نمایی −", "Zoom out −"),
            AppLang.t("پاک کردن کل این صفحه", "Clear this whole page"),
            AppLang.t("تکثیر این صفحه", "Duplicate this page"),
            AppLang.t("کپی تصویر صفحه", "Copy page image"),
            AppLang.t("چسباندن تصویر در پس‌زمینه", "Paste image as background"),
            AppLang.t("⌨ میان‌برهای کیبورد و ماوس", "⌨ Keyboard and mouse shortcuts")
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("سامانه قلم نوری", "Stylus system"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startRecognition()
                    1 -> sendToEditor(true)
                    2 -> sendToEditor(false)
                    3 -> makeSticker()
                    4 -> pickImage.launch("image/*")
                    5 -> saveToGallery(false)
                    6 -> saveToGallery(true)
                    7 -> shareImage()
                    8 -> makePdf(false)
                    9 -> makePdf(true)
                    10 -> canvasView.zoomBy(1.3f)
                    11 -> canvasView.zoomBy(1f / 1.3f)
                    12 -> confirmClear()
                    13 -> duplicatePage()
                    14 -> copyImage()
                    15 -> pasteImage()
                    16 -> ShortcutHelp.show(this, ShortcutHelp.stylus())
                }
            }
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
    }

    private fun nothingToExport(): Boolean {
        val empty = canvasView.isEmpty && canvasView.backgroundImage == null
        if (empty) toast("صفحه خالی است", "The page is empty")
        return empty
    }

    private fun confirmClear() {
        if (canvasView.isEmpty && canvasView.backgroundImage == null) return
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("کل این صفحه (نوشته‌ها و تصویر پس‌زمینه) پاک شود؟ قابل برگشت نیست.", "Clear this whole page (ink and background image)? This can't be undone."))
            .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ ->
                canvasView.clearAll()
                savePage()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    // ------------------------------------------------------------------ رنگ دلخواه، کلیپ‌بورد، کیبورد و ماوس

    private fun pickCustomColor() {
        val input = EditText(this).apply {
            hint = "#1565C0"
            setSingleLine(true)
            setText("#%06X".format(Locale.US, s.cfg.color and 0xFFFFFF))
            setSelectAllOnFocus(true)
            textDirection = View.TEXT_DIRECTION_LTR
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رنگ دلخواه (کد HEX)", "Custom color (HEX code)"))
            .setView(input)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                val raw = input.text.toString().trim()
                val parsed = try {
                    Color.parseColor(if (raw.startsWith("#")) raw else "#$raw") or 0xFF000000.toInt()
                } catch (_: Exception) {
                    null
                }
                if (parsed == null) toast("کد رنگ معتبر نیست", "The color code isn't valid")
                else {
                    canvasView.forceEraser = null
                    updateCfg(rebuildTray = true) { it.copy(color = parsed) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun copyImage() {
        if (nothingToExport()) return
        val bmp = canvasView.exportBitmap(false)
        Thread {
            try {
                val file = cacheFile("Stylus_copy_${stamp()}.png")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                runOnUiThread {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newUri(contentResolver, "stylus", uri))
                    toast("تصویر کپی شد", "Image copied")
                }
            } catch (_: Exception) {
                runOnUiThread { toast("کپی ممکن نشد", "Couldn't copy") }
            }
        }.start()
    }

    private fun pasteImage() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val uri = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).uri else null
        val isImage = uri != null && try {
            contentResolver.getType(uri)?.startsWith("image/") == true
        } catch (_: Exception) {
            false
        }
        if (uri == null || !isImage) toast("تصویری در کلیپ‌بورد نیست", "There is no image on the clipboard")
        else importImage(uri, true)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // کلیک راست ماوس نباید صفحه را ببندد (برای جابه‌جایی بوم است)
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.isFromSource(InputDevice.SOURCE_MOUSE)) return true
        if (event.action == KeyEvent.ACTION_DOWN && handleShortcut(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun handleShortcut(e: KeyEvent): Boolean {
        // PageUp/PageDown اینجا ورق زدن است
        val action = EditorShortcuts.actionFor(e.keyCode, e.isCtrlPressed, e.isShiftPressed, e.isAltPressed) ?: return false
        val once = e.repeatCount == 0
        when (action) {
            EditorAction.UNDO -> canvasView.undo()
            EditorAction.REDO -> canvasView.redo()
            EditorAction.SAVE -> if (once) saveToGallery(false)
            EditorAction.COPY -> if (once) copyImage()
            EditorAction.PASTE -> if (once) pasteImage()
            EditorAction.OPEN -> if (once) pickImage.launch("image/*")
            EditorAction.NEW_PAGE -> if (once) addPage()
            EditorAction.LAYER_UP -> if (once) switchPage(pages.index - 1)
            EditorAction.LAYER_DOWN -> if (once) switchPage(pages.index + 1)
            EditorAction.BIGGER -> updateCfg(rebuildTray = true) { it.copy(baseSize = (it.baseSize + 1f).coerceAtMost(60f)) }
            EditorAction.SMALLER -> updateCfg(rebuildTray = true) { it.copy(baseSize = (it.baseSize - 1f).coerceAtLeast(1f)) }
            EditorAction.ERASER -> if (once) toggleEraser(s.eraserKind)
            EditorAction.FIT -> canvasView.fitToView()
            EditorAction.MIRROR -> if (once) cycleSymmetry()
            EditorAction.HELP -> if (once) ShortcutHelp.show(this, ShortcutHelp.stylus())
            else -> return false
        }
        return true
    }

    // ------------------------------------------------------------------ ذخیره، PDF و اشتراک

    private fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    /** فایل را در گالری (تصویر) یا پوشهٔ دانلودها (PDF) می‌نویسد. */
    private fun writePublic(name: String, mime: String, pdf: Boolean, writer: (OutputStream) -> Unit): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        (if (pdf) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_PICTURES) + "/DabireIrani"
                    )
                }
                val collection = if (pdf) MediaStore.Downloads.EXTERNAL_CONTENT_URI
                else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val uri = contentResolver.insert(collection, values) ?: throw IOException("insert failed")
                val out = contentResolver.openOutputStream(uri) ?: throw IOException("no stream")
                out.use(writer)
            } else {
                val dir = getExternalFilesDir(if (pdf) Environment.DIRECTORY_DOCUMENTS else Environment.DIRECTORY_PICTURES)
                    ?: filesDir
                dir.mkdirs()
                File(dir, name).outputStream().use(writer)
            }
            true
        } catch (_: Exception) {
            false
        }

    private fun cacheFile(name: String): File = File(File(cacheDir, "stylus").apply { mkdirs() }, name)

    private fun saveToGallery(transparent: Boolean) {
        if (nothingToExport()) return
        val bmp = canvasView.exportBitmap(transparent)
        val name = "Stylus_${stamp()}.png"
        Thread {
            val ok = writePublic(name, "image/png", false) { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            runOnUiThread {
                toast(if (ok) "ذخیره شد: $name" else "ذخیره نشد", if (ok) "Saved: $name" else "Couldn't save", true)
            }
        }.start()
    }

    private fun shareImage() {
        if (nothingToExport()) return
        val bmp = canvasView.exportBitmap(false)
        Thread {
            try {
                val file = cacheFile("Stylus_${stamp()}.png")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                runOnUiThread { shareUri(uri, "image/png") }
            } catch (_: Exception) {
                runOnUiThread { toast("اشتراک ممکن نشد", "Couldn't share") }
            }
        }.start()
    }

    private fun shareUri(uri: Uri, mime: String) {
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                AppLang.t("اشتراک‌گذاری", "Share")
            )
        )
    }

    private fun makePdf(share: Boolean) {
        val composite = canvasView.exportBitmap(false)
        val paper = s.paper
        val name = "Stylus_${stamp()}.pdf"
        toast("در حال ساخت PDF…", "Building PDF…")
        Thread {
            try {
                if (share) {
                    val f = cacheFile(name)
                    f.outputStream().use { pages.writePdf(composite, paper, it) }
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                    runOnUiThread { shareUri(uri, "application/pdf") }
                } else {
                    val ok = writePublic(name, "application/pdf", true) { pages.writePdf(composite, paper, it) }
                    runOnUiThread {
                        toast(if (ok) "PDF ذخیره شد: $name" else "ذخیرهٔ PDF ممکن نشد", if (ok) "PDF saved: $name" else "Couldn't save PDF", true)
                    }
                }
            } catch (_: Exception) {
                runOnUiThread { toast("ساخت PDF ممکن نشد", "Couldn't build the PDF") }
            }
        }.start()
    }

    // ------------------------------------------------------------------ ارسال به بخش‌های دیگر

    /** صفحه را (با کاغذ و پس‌زمینه) به «طراحی آزاد» یا «نوشتن روی عکس» می‌فرستد. */
    private fun sendToEditor(freeDesign: Boolean) {
        if (nothingToExport()) return
        val bmp = canvasView.exportBitmap(false)
        Thread {
            try {
                val file = cacheFile("Stylus_send_${stamp()}.png")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                runOnUiThread {
                    val i = if (freeDesign) {
                        Intent(this, FreeDesignActivity::class.java)
                            .putExtra(FreeDesignActivity.EXTRA_IMAGE_URI, uri.toString())
                    } else {
                        Intent(this, ImageTextEditorActivity::class.java)
                            .putExtra(ImageTextEditorActivity.EXTRA_IMAGE_URI, uri.toString())
                    }
                    startActivity(i)
                }
            } catch (_: Exception) {
                runOnUiThread { toast("ارسال ممکن نشد", "Couldn't send") }
            }
        }.start()
    }

    /** فقط ناحیهٔ نوشته‌شده را برش می‌دهد و با سازوکار استیکر برنامه (۵۱۲×۵۱۲) ذخیره و می‌فرستد. */
    private fun makeSticker() {
        val content = canvasView.contentBitmap()
        if (content == null) {
            toast("چیزی نوشته نشده است", "Nothing is drawn yet")
            return
        }
        Thread {
            try {
                val file = StickerUtils.saveSticker(this, content)
                runOnUiThread {
                    toast("استیکر ساخته شد", "Sticker created")
                    startActivity(StickerUtils.shareIntent(this, file))
                }
            } catch (_: Exception) {
                runOnUiThread { toast("ساخت استیکر ممکن نشد", "Couldn't create the sticker") }
            }
        }.start()
    }

    // ------------------------------------------------------------------ عکس برای حاشیه‌نویسی

    private fun decodeScaled(uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            // جهت عکس (EXIF)
            val rot = try {
                contentResolver.openInputStream(uri)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }
            if (rot != 0f) {
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
            }
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > maxDim) {
                val k = maxDim.toFloat() / longest
                bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    /** عکس را زیر لایه‌ها می‌گذارد. اگر صفحه پر باشد و [newPageIfUsed] درست باشد، صفحهٔ تازه باز می‌شود. */
    private fun importImage(uri: Uri, newPageIfUsed: Boolean) {
        Thread {
            val bmp = decodeScaled(uri, 2200)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    toast("عکس باز نشد", "Couldn't open the image")
                    return@runOnUiThread
                }
                if (newPageIfUsed && (!canvasView.isEmpty || canvasView.backgroundImage != null)) addPage()
                canvasView.setBackgroundImage(bmp)
                savePage()
            }
        }.start()
    }

    // ------------------------------------------------------------------ تشخیص دست‌خط

    private fun startRecognition() {
        if (canvasView.inkForRecognition().isEmpty()) {
            toast("روی لایهٔ فعال چیزی نوشته نشده است", "Nothing is written on the active layer")
            return
        }
        val langs = listOf(
            AppLang.t("فارسی", "Persian") to StylusRecognizer.FA,
            "English" to StylusRecognizer.EN,
            AppLang.t("عربی", "Arabic") to StylusRecognizer.AR
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان دست‌خط", "Handwriting language"))
            .setItems(langs.map { it.first }.toTypedArray()) { _, i -> runRecognition(langs[i].second) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)
    }

    /** دست‌خطِ روی صفحه را با «دست‌خط‌های سریع» و دست‌خط‌های دیکشنری‌ها (آفلاین و آنلاین) تطبیق می‌دهد؛ واژه‌های پیشنهادی. */
    private fun matchedTerms(recognized: List<String>, then: (List<String>) -> Unit) {
        val strokes = lastStrokes
        lifecycleScope.launch {
            val shape = com.example.persianfontkeyboard.handwriting.HandwritingCodec.fromInk(strokes, 5f, Color.BLACK)
            val terms = if (shape == null) emptyList() else {
                val hits = try {
                    com.example.persianfontkeyboard.handwriting.HandwritingMatcher.match(
                        this@StylusSystemActivity, shape, recognized,
                        com.example.persianfontkeyboard.handwriting.HandwritingSettings.padMatchOnline(this@StylusSystemActivity),
                        limit = 4
                    )
                } catch (_: Exception) { emptyList() }
                hits.map { it.term }.filter { t -> recognized.none { it == t } }.distinct()
            }
            if (!isFinishing && !isDestroyed) then(terms)
        }
    }

    /** متنِ انتخاب‌شده همراه خودِ دست‌خط، در «دست‌خط‌های سریع ذخیره‌شده» نگه داشته می‌شود. */
    private fun saveQuick(text: String) {
        com.example.persianfontkeyboard.handwriting.HandwritingQuick.saveWrittenAsync(
            this, text, lastStrokes, 5f, Color.BLACK,
            com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_STYLUS
        )
    }

    private fun runRecognition(tag: String) {
        val strokes = canvasView.inkForRecognition()
        lastStrokes = strokes
        val rec = StylusRecognizer(tag)
        val progress = AlertDialog.Builder(this)
            .setMessage(AppLang.t("در حال آماده‌سازی…", "Preparing…"))
            .setCancelable(false)
            .create()
        MainMenuApply.show(progress, MenuTarget.STYLUS_SYSTEM)

        fun fail(msg: String) {
            rec.close()
            if (isFinishing || isDestroyed) return
            progress.dismiss()
            // تشخیص متن نشد؛ هنوز می‌شود دست‌خط را با دست‌خط‌های ذخیره‌شده تطبیق داد
            matchedTerms(emptyList()) { terms ->
                if (terms.isNotEmpty()) showRecognized(terms)
                else toast(
                    "تشخیص ممکن نشد. برای بار اول اینترنت لازم است. ($msg)",
                    "Recognition failed. Internet is needed the first time. ($msg)",
                    true
                )
            }
        }

        rec.prepare(
            onDownloading = {
                if (!isFinishing && !isDestroyed) {
                    progress.setMessage(
                        AppLang.t(
                            "در حال دانلود مدل زبان (فقط بار اول، چند مگابایت)…",
                            "Downloading the language model (first time only, a few MB)…"
                        )
                    )
                }
            },
            onReady = {
                if (!isFinishing && !isDestroyed) {
                    progress.setMessage(AppLang.t("در حال تشخیص دست‌خط…", "Recognizing handwriting…"))
                    rec.recognize(
                        strokes, StylusCanvasView.PAGE_W, StylusCanvasView.PAGE_H,
                        onResult = { list ->
                            rec.close()
                            if (!isFinishing && !isDestroyed) {
                                progress.dismiss()
                                // پیشنهادهای تطبیق دست‌خط (دست‌خط‌های سریع + دیکشنری‌ها) کنار متن تشخیص‌داده‌شده
                                matchedTerms(list) { extra -> showRecognized(list + extra) }
                            }
                        },
                        onError = { fail(it) }
                    )
                } else {
                    rec.close()
                }
            },
            onError = { fail(it) }
        )
    }

    private fun showRecognized(list: List<String>) {
        if (list.isEmpty()) {
            toast("متنی تشخیص داده نشد", "No text was recognized")
            return
        }
        val items = list.toTypedArray()
        val builder = AlertDialog.Builder(this)
            .setTitle(AppLang.t("متن تشخیص‌داده‌شده", "Recognized text"))
            .setSingleChoiceItems(items, 0, null)
            .setPositiveButton(AppLang.t("کپی", "Copy"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
        if (forResult) builder.setNeutralButton(AppLang.t("درج در ویرایشگر", "Insert in editor"), null)
        val dialog = builder.create()
        MainMenuApply.show(dialog, MenuTarget.STYLUS_SYSTEM)

        fun chosen(): String = items[(dialog.listView?.checkedItemPosition ?: 0).coerceIn(0, items.lastIndex)]

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("stylus", chosen()))
            saveQuick(chosen())
            toast("کپی شد", "Copied")
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            saveQuick(chosen())
            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_TEXT, chosen()))
            dialog.dismiss()
            finish()
        }
    }
}
