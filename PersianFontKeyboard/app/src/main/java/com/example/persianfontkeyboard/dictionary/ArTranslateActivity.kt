package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.InscriptionReader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «ترجمه با واقعیت افزوده»: دوربین را روی حروف، واژه‌ها یا کتیبه‌ها بگیرید؛ ترجمه همان لحظه روی تصویر می‌آید.
 *
 *  • دبیره‌های باستانی فرهنگ واژگان: با همان موتور خواندن کتیبه (و آنچه از اصلاح‌های شما یاد گرفته).
 *  • خط لاتین (انگلیسی/آوانگاری): با ML Kit روی گوشی.
 *  • هر خط و زبان دیگر: با دکمهٔ «تشخیص دقیق» تصویر را هوش مصنوعی می‌خواند و ترجمه می‌کند.
 * ترجمه از «منبع ترجمه»ی انتخابی می‌آید. در حالت زنده فقط دیکشنری‌ها (سریع و رایگان) به‌کار می‌روند؛ با
 * «ثابت کردن» همهٔ منبع‌های انتخاب‌شده، از جمله هوش مصنوعی، اجرا می‌شود.
 */
class ArTranslateActivity : ScanBaseActivity() {

    override val feature = ScanFeature.AR_LIVE
    override fun screenTitle(): String = AppLang.t("ترجمه با واقعیت افزوده (AR)", "Augmented reality (AR) translation")

    companion object {
        private const val KIND_ANCIENT = 0
        private const val KIND_LATIN = 1
        private const val KIND_AI = 2
        private const val KIND_PA = 3
    }

    private class Target(val id: String, val title: String, val script: AncientScript?, val kind: Int)

    /** یک سطر/واژهٔ خوانده‌شده روی تصویر. */
    private class Line(
        val rect: RectF,
        val tokens: List<SmartTranslateEngine.TokenInput>,
        var outcome: SmartTranslateEngine.Outcome
    ) {
        val original: String get() = outcome.original.ifBlank { tokens.joinToString(" ") { it.text } }
        val translation: String get() = outcome.translation
    }

    private val targets: List<Target> by lazy {
        listOf(Target("latin", AppLang.t("لاتین / انگلیسی و آوانگاری (ML Kit)", "Latin / English and transcription (ML Kit)"), null, KIND_LATIN)) +
            Target("persian_arabic", AppLang.t("فارسی / عربی (هوش مصنوعی؛ با دکمهٔ تشخیص دقیق)", "Persian / Arabic (AI; with the precise-detect button)"), null, KIND_PA) +
            AncientScript.values().map { Target("anc:" + it.name, it.title, it, KIND_ANCIENT) } +
            Target("ai", AppLang.t("هر خط یا زبان دیگر (هوش مصنوعی؛ با دکمهٔ تشخیص دقیق)", "Any script or other language (AI; with the precise-detect button)"), null, KIND_AI)
    }
    private var target: Target = Target("latin", "", null, KIND_LATIN)

    private lateinit var previewView: PreviewView
    private lateinit var overlay: ArOverlayView
    private lateinit var statusLabel: TextView
    private lateinit var targetBtn: Button
    private lateinit var freezeBtn: Button
    private lateinit var fixBtn: Button
    private lateinit var origView: TextView
    private lateinit var transView: TextView
    private lateinit var infoView: TextView
    private lateinit var statsView: TextView
    private lateinit var torchBtn: Button

    private var camera: Camera? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    @Volatile private var busy = false
    @Volatile private var frozen = false
    private var lastRun = 0L
    private var torchOn = false

    private var lines: List<Line> = emptyList()
    private var shownSig = ""
    @Volatile private var lastFrame: Bitmap? = null
    private var lastRoi: Rect? = null
    private val gate = ArDetect.FrameGate()
    private val stabilizer = ArDetect.Stabilizer()
    private lateinit var detectBtn: Button
    private lateinit var modeHint: TextView
    /** تعداد فریم‌هایی که برای دکمهٔ «تشخیص» هنوز باید گرفته شود؛ تیزترین آن‌ها خوانده می‌شود. */
    @Volatile private var captureLeft = 0
    private var captureBest: Bitmap? = null
    private var captureSharp = -1f
    private var aiOutcome: SmartTranslateEngine.Outcome? = null

    private val camPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else statusLabel.text = AppLang.t("برای ترجمهٔ AR باید اجازهٔ دوربین را بدهید. دکمهٔ «اجازهٔ دوربین» را بزنید.", "For AR translation you must grant camera permission. Tap the “Camera permission” button.")
        }

    // ───────────────────────── ساخت صفحه ─────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.persianfontkeyboard.translate.AiLocalEngine.warm(this)
        addBarAction(AppLang.t("یادگیری", "Learning")) { showLearningDialog() }

        val savedId = ScanPrefs.arTarget(this)
        target = targets.firstOrNull { it.id == savedId } ?: targets.first()

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(2))
        }
        top.addView(buildModeBar())
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        targetBtn = button(AppLang.t("خط: ${target.title}", "Script: ${target.title}"), filled = false) { chooseTarget() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        val srcBtn = buildSourceButton { rerunForCurrent() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        row.addView(targetBtn, lp(0, 1f))
        row.addView(srcBtn, lp(0, 1f))
        top.addView(row, lp(4))
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        row2.addView(buildFontToggle { applyFontEverywhere() }, LinearLayout.LayoutParams(0, -2, 1f))
        torchBtn = button(AppLang.t("🔦 چراغ", "🔦 Light"), filled = false) { toggleTorch() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        row2.addView(torchBtn, LinearLayout.LayoutParams(-2, -2))
        top.addView(row2, lp(2))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        // دوربین + لایهٔ AR
        val frame = FrameLayout(this)
        previewView = PreviewView(this)
        frame.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        overlay = ArOverlayView(this)
        frame.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.setOnTouchListener { v, ev ->
            if (ev.action == MotionEvent.ACTION_UP) {
                val i = overlay.hit(ev.x, ev.y)
                if (i >= 0 && i < lines.size) editLine(i) else focusAt(ev.x, ev.y)
                v.performClick()
            }
            true
        }
        statusLabel = label("", 12f, center = true).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0x99000000.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        frame.addView(statusLabel, FrameLayout.LayoutParams(-1, -2, android.view.Gravity.TOP))
        detectBtn = button(AppLang.t("📸 تشخیص کن", "📸 Detect")) { startCapture() }
        val arRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeHint = label("", 11.5f, secondary = true)
        val settingsBtn = button(AppLang.t("⚙ تنظیمات تشخیص", "⚙ Detection settings"), filled = false) {
            ArDetect.showSettings(this) { onDetectSettingsChanged() }
        }.apply { textSize = 11.5f; minWidth = 0; minimumWidth = 0 }
        arRow.addView(detectBtn, lp(0, 1f))
        arRow.addView(settingsBtn, lp(0, 1f))
        top.addView(arRow, lp(2))
        top.addView(modeHint, lp(0))
        val zoom = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) camera?.cameraControl?.setLinearZoom(p / 100f)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        frame.addView(zoom, FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM).apply {
            setMargins(dp(24), 0, dp(24), dp(4))
        })
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // پنل نتیجه
        val panelH = (resources.displayMetrics.heightPixels * 0.34f).toInt()
        val sv = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
            setBackgroundColor(color(com.example.persianfontkeyboard.R.attr.appSurface))
        }
        sv.addView(panel, ViewGroupLp.matchWrap())
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        freezeBtn = button(AppLang.t("⏸ ثابت کردن", "⏸ Freeze")) { toggleFreeze() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        val preciseBtn = button(AppLang.t("✨ تشخیص دقیق (AI)", "✨ Precise detection (AI)"), filled = false) { preciseWithAi() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        fixBtn = button(AppLang.t("✏ اصلاح نشانه‌ها", "✏ Correct signs"), filled = false) { openInPhotoMode() }.apply {
            textSize = 11.5f; minWidth = 0; minimumWidth = 0
        }
        btnRow.addView(freezeBtn, lp(0, 1f))
        btnRow.addView(preciseBtn, lp(0, 1f))
        btnRow.addView(fixBtn, lp(0, 1f))
        panel.addView(btnRow)
        panel.addView(
            button(AppLang.t("🥽 ببر به تالار VR", "🥽 Take to the VR hall"), filled = false) { sendToVr() }.apply {
                textSize = 11.5f; minWidth = 0; minimumWidth = 0
            },
            lp(4)
        )
        // موتور ترجمه: متن خوانده‌شده (وگرنه ترجمهٔ فعلی) را به زبان دلخواه ترجمه می‌کند
        if (com.example.persianfontkeyboard.translate.TranslateSettings.placeEnabled(this, "ar")) {
            panel.addView(
                button(AppLang.t("🌐 ترجمه با موتور ترجمه", "🌐 Translate with the translation engine"), filled = false) {
                    com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, currentOriginal().ifBlank { currentTranslation() }, "ar")
                }.apply { textSize = 11.5f; minWidth = 0; minimumWidth = 0 },
                lp(4)
            )
        }
        panel.addView(
            button(AppLang.t("🤖 پرسیدن از هوش مصنوعی", "🤖 Ask the AI"), filled = false) { askAi() }.apply { textSize = 11.5f; minWidth = 0; minimumWidth = 0 },
            lp(4)
        )
        // رندر خودکار و مقایسهٔ شکل حروف + جدول آموزشی دبیره‌ها
        panel.addView(
            button(AppLang.t("🔬 رندر و مقایسهٔ شکل حروف", "🔬 Letter shape render and comparison"), filled = false) { showCompare() }.apply {
                textSize = 11.5f; minWidth = 0; minimumWidth = 0
            },
            lp(4)
        )
        panel.addView(
            button(AppLang.t("📖 جدول آموزشی دبیره", "📖 Script learning table"), filled = false) {
                val rs = currentRenderScript() ?: com.example.persianfontkeyboard.glyphrender.RenderScript.PERSIAN_ARABIC
                com.example.persianfontkeyboard.glyphrender.GlyphRenderUi.openTable(this, rs, currentOriginal())
            }.apply { textSize = 11.5f; minWidth = 0; minimumWidth = 0 },
            lp(4)
        )
        panel.addView(
            button(AppLang.t("🔎 حدس آفلاین فارسی/عربی (از فرهنگ‌ها)", "🔎 Offline Persian/Arabic guess (from dictionaries)"), filled = false) { showOfflineGuess() }.apply {
                textSize = 11.5f; minWidth = 0; minimumWidth = 0
            },
            lp(4)
        )
        infoView = label("", 11.5f, secondary = true)
        panel.addView(infoView, lp(6))
        origView = TextView(this).apply {
            textSize = 20f
            setTextColor(textColor())
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        panel.addView(origView, lp(4))
        transView = label("", 16f, bold = true)
        panel.addView(transView, lp(4))
        // خلاصهٔ آمار متن؛ با لمس آن، آمار کامل (حرف‌های تکراری، واژه‌ها…) باز می‌شود
        statsView = label("", 12.5f, bold = true).apply {
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appAccent))
            setPadding(0, dp(6), 0, dp(6))
            visibility = View.GONE
            setOnClickListener { showStatsDialog(currentOriginal(), target.script, null, currentWords()) }
        }
        panel.addView(statsView, lp(2))
        panel.addView(
            buildExportRow(
                { currentOriginal() }, { currentTranslation() },
                { currentWords() }, target.title
            ) {
                lines.forEach { if (it.outcome.found) TranslationMemory.bump(this, scriptKey(), it.original) }
            },
            lp(6)
        )
        root.addView(sv, LinearLayout.LayoutParams(-1, panelH))

        updateTargetUi()
        updateModeHint()
        applyFontEverywhere()
        statusLabel.text = AppLang.t("دوربین را روی متن بگیرید…", "Point the camera at text…")

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            statusLabel.text = AppLang.t("برای ترجمهٔ AR اجازهٔ دوربین لازم است.", "Camera permission is needed for AR translation.")
            camPerm.launch(Manifest.permission.CAMERA)
        }
    }

    private object ViewGroupLp {
        fun matchWrap() = FrameLayout.LayoutParams(-1, -2)
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
        try { recognizer.close() } catch (_: Throwable) {}
    }

    // ───────────────────────── تنظیم‌ها ─────────────────────────

    private fun isAiKind(): Boolean = target.kind == KIND_AI || target.kind == KIND_PA

    /** خط رندر هدف فعلی؛ برای «هر خط» از روی متن خوانده‌شده حدس زده می‌شود. */
    private fun currentRenderScript(): com.example.persianfontkeyboard.glyphrender.RenderScript? {
        val rs = com.example.persianfontkeyboard.glyphrender.RenderScript
        return when (target.kind) {
            KIND_ANCIENT -> target.script?.let { rs.of(it) }
            KIND_LATIN -> rs.LATIN
            KIND_PA -> rs.PERSIAN_ARABIC
            else -> rs.forTerm(currentOriginal(), null)
        }
    }

    private fun scriptKey(): String = target.script?.name ?: ("lang:" + target.id)

    private fun langId(): String =
        target.script?.let { DictionaryRepository.get(this).languageIdFor(it) } ?: ""

    private fun chooseTarget() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("دبیره یا زبانِ روبه‌روی دوربین", "The script or language in front of the camera"))
            .setItems(targets.map { it.title }.toTypedArray()) { _, i ->
                target = targets[i]
                ScanPrefs.setArTarget(this, target.id)
                resetState()
                updateTargetUi()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun updateTargetUi() {
        targetBtn.text = AppLang.t("خط: ${target.title}", "Script: ${target.title}")
        fixBtn.visibility = if (target.kind == KIND_ANCIENT) View.VISIBLE else View.GONE
        overlay.setFrame(0, 0, null)
        statusLabel.text = when (target.kind) {
            KIND_AI, KIND_PA -> AppLang.t("دوربین را روی متن بگیرید و «تشخیص دقیق (AI)» را بزنید.", "Point the camera at text and tap “Precise detection (AI)”.")
            else -> AppLang.t("دوربین را روی متن بگیرید…", "Point the camera at text…")
        }
    }

    private fun applyFontEverywhere() {
        overlay.labelTypeface = if (ScanPrefs.useAppFont(this)) appTypeface() else android.graphics.Typeface.DEFAULT
        refreshPanel()
    }

    private fun updateModeHint() {
        modeHint.text = if (ArDetect.auto(this)) AppLang.t("حالت خودکار: کادر را روی نوشته نگه دارید، یا «تشخیص کن» را بزنید.", "Automatic: keep the box on the writing, or tap “Detect”.")
        else AppLang.t("حالت دستی: فقط با «تشخیص کن» خوانده می‌شود.", "Manual: reads only when you tap “Detect”.")
    }

    private fun onDetectSettingsChanged() {
        if (frozen) toggleFreeze()
        resetState()
        updateTargetUi()
        updateModeHint()
    }

    private fun focusAt(x: Float, y: Float) {
        val point = previewView.meteringPointFactory.createPoint(x, y)
        camera?.cameraControl?.startFocusAndMetering(androidx.camera.core.FocusMeteringAction.Builder(point).build())
    }

    /** دکمهٔ «تشخیص کن»: چند فریم می‌گیرد، تیزترین را می‌خواند و تصویر را ثابت می‌کند. */
    private fun startCapture() {
        if (frozen) toggleFreeze()
        resetState()
        captureBest = null
        captureSharp = -1f
        captureLeft = 4
        statusLabel.text = AppLang.t("گوشی را ثابت نگه دارید…", "Hold the phone still…")
    }

    private fun resetState() {
        stabilizer.reset()
        lines = emptyList(); shownSig = ""; aiOutcome = null
        overlay.setLabels(emptyList())
        refreshPanel()
    }

    private fun toggleTorch() {
        torchOn = !torchOn
        camera?.cameraControl?.enableTorch(torchOn)
        torchBtn.text = if (torchOn) AppLang.t("🔦 روشن", "🔦 On") else AppLang.t("🔦 چراغ", "🔦 Light")
    }

    // ───────────────────────── دوربین ─────────────────────────

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val res = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()
                val preview = Preview.Builder().setResolutionSelector(res).build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(res)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy -> onProxy(proxy) }
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                statusLabel.text = AppLang.t("دوربین باز نشد: ${e.message ?: ""}", "The camera didn't open: ${e.message ?: ""}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun onProxy(proxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val capturing = captureLeft > 0
        // حالت AI و حالت دستی: فقط آخرین فریم نگه داشته می‌شود
        val passive = isAiKind() || !ArDetect.auto(this)
        val interval = if (capturing) 120L else if (passive) 400L else if (target.kind == KIND_ANCIENT) 600L else 500L
        if (frozen || busy || now - lastRun < interval) {
            proxy.close()
            return
        }
        lastRun = now
        val bmp = try { proxy.toBitmap() } catch (_: Throwable) { null }
        val rot = proxy.imageInfo.rotationDegrees
        proxy.close()
        if (bmp == null) return
        val up = try { rotate(bmp, rot) } catch (_: Throwable) { return }
        if (capturing) {
            val q = gate.check(up, ArDetect.roi(this, up.width, up.height))
            if (q.sharpness > captureSharp) { captureSharp = q.sharpness; captureBest = up }
            if (--captureLeft > 0) return
            val best = captureBest ?: up
            captureBest = null
            lastFrame = best
            if (isAiKind()) {
                runOnUiThread { preciseWithAi() }
            } else {
                busy = true
                lifecycleScope.launch(Dispatchers.Default) {
                    try { processFrame(best, oneShot = true) } catch (_: Throwable) {} finally { busy = false }
                }
            }
            return
        }
        lastFrame = up
        if (passive) return
        busy = true
        lifecycleScope.launch(Dispatchers.Default) {
            try {
                val quality = gate.check(up, ArDetect.roi(this@ArTranslateActivity, up.width, up.height))
                if (ArDetect.qualityGate(this@ArTranslateActivity) && quality.problem != ArDetect.Problem.NONE) {
                    withContext(Dispatchers.Main) {
                        if (!frozen && captureLeft == 0) {
                            showFrameBox(up)
                            statusLabel.text = ArDetect.message(quality.problem)
                        }
                        Unit
                    }
                } else processFrame(up, oneShot = false)
            } catch (_: Throwable) {
            } finally {
                busy = false
            }
        }
    }

    private fun rotate(bmp: Bitmap, deg: Int): Bitmap {
        if (deg == 0) return bmp
        val m = Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun roiFor(w: Int, h: Int): Rect = ArDetect.roi(this, w, h)

    private fun showFrameBox(up: Bitmap) {
        lastRoi = roiFor(up.width, up.height)
        overlay.setFrame(up.width, up.height, lastRoi?.let { RectF(it) })
    }

    // ───────────────────────── پردازش فریم ─────────────────────────

    private suspend fun processFrame(up: Bitmap, oneShot: Boolean) {
        val src = ScanPrefs.source(this, feature)
        val found: List<Line> = when (target.kind) {
            KIND_ANCIENT -> readAncient(up, src, oneShot)
            KIND_LATIN -> readLatin(up, src, oneShot)
            else -> emptyList()
        }
        withContext(Dispatchers.Main) {
            if (frozen) return@withContext
            showFrameBox(up)
            val sig = found.joinToString(" ") { it.original }
            if (oneShot) {
                if (found.isEmpty()) {
                    statusLabel.text = AppLang.t("حرفی پیدا نشد؛ نزدیک‌تر بگیرید یا سخت‌گیری را کمتر کنید.", "No letters found; move closer or lower the strictness.")
                    return@withContext
                }
                accept(found, sig)
                toggleFreeze()
                return@withContext
            }
            if (!ArDetect.auto(this@ArTranslateActivity) || captureLeft > 0) return@withContext
            val votes = ArDetect.votes(this@ArTranslateActivity)
            when (stabilizer.offer(sig, votes)) {
                ArDetect.Step.ACCEPT -> accept(found, sig)
                ArDetect.Step.PENDING -> statusLabel.text = AppLang.t("در حال بررسی… ${stabilizer.count} از $votes", "Checking… ${stabilizer.count} of $votes")
                ArDetect.Step.CLEAR -> {
                    shownSig = ""
                    lines = emptyList()
                    overlay.setLabels(emptyList())
                    statusLabel.text = AppLang.t("متنی دیده نشد؛ کادر را روی نوشته ببرید.", "No text seen; move the box onto the writing.")
                    refreshPanel()
                }
                ArDetect.Step.KEEP -> {}
            }
            Unit
        }
    }

    private fun accept(found: List<Line>, sig: String) {
        val isNew = shownSig.isEmpty() || ArDetect.Stabilizer.similarity(shownSig, sig) < 0.7f
        lines = found
        overlay.setLabels(found.map { ArOverlayView.Label(it.rect, it.translation, it.outcome.found) })
        statusLabel.text = AppLang.t("✓ تشخیص داده شد؛ برای ترجمهٔ کامل «ثابت کردن» را بزنید.", "✓ Detected; tap “Freeze” for a full translation.")
        if (isNew) {
            shownSig = sig
            refreshPanel()
            if (ArDetect.vibrate(this)) overlay.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private suspend fun readAncient(up: Bitmap, src: TranslationSource, oneShot: Boolean): List<Line> {
        val script = target.script ?: return emptyList()
        val roi = roiFor(up.width, up.height)
        if (roi.width() < 20 || roi.height() < 20) return emptyList()
        val crop = Bitmap.createBitmap(up, roi.left, roi.top, roi.width(), roi.height())
        val res = InscriptionReader.readBitmap(this, crop, glyphTypeface, script, 6, 720)
        // صدها تکه یعنی بافت و شلوغی، نه نوشته
        if (res.items.isEmpty() || res.width == 0 || res.items.size > 80) return emptyList()
        val min = ArDetect.minGlyph(this, oneShot)
        val weak = res.items.indices.filter { (res.items[it].cands.firstOrNull()?.score ?: 0f) < min }.toSet()
        val good = res.items.size - weak.size
        if (good < ArDetect.minLetters(this) || good * 2 < res.items.size) return emptyList()
        val sel = IntArray(res.items.size)
        val gs = InscriptionGrouping.groups(res.items, sel, weak, script.rtl)
        val f = crop.width / res.width.toFloat()
        val lang = langId()
        val out = ArrayList<Line>()
        for (g in gs.take(12)) {
            val tokens = InscriptionGrouping.toTokens(res.items, sel, listOf(g))
            val r = RectF()
            var first = true
            for (i in g) {
                val b = res.items[i].box
                val rr = RectF(roi.left + b.left * f, roi.top + b.top * f, roi.left + b.right * f, roi.top + b.bottom * f)
                if (first) { r.set(rr); first = false } else r.union(rr)
            }
            val oc = SmartTranslateEngine.translate(this, tokens, script, lang, src, allowAi = false, scriptTitle = script.title)
            out.add(Line(r, tokens, oc))
        }
        return out
    }

    private suspend fun readLatin(up: Bitmap, src: TranslationSource, oneShot: Boolean): List<Line> {
        val text = recognizer.process(InputImage.fromBitmap(up, 0)).await()
        val roi = roiFor(up.width, up.height)
        val min = ArDetect.minLatin(this, oneShot)
        val letters = ArDetect.minLetters(this)
        val out = ArrayList<Line>()
        for (block in text.textBlocks) for (ln in block.lines) {
            val t = ln.text.trim()
            val box = ln.boundingBox ?: continue
            if (!roi.contains(box.centerX(), box.centerY())) continue
            val confidence = ln.confidence
            if (confidence > 0f && confidence < min) continue
            if (box.height() < up.height * 0.015f || !ArDetect.looksLikeText(t, letters)) continue
            val tokens = t.split(Regex("\\s+")).filter { it.isNotBlank() }.map { SmartTranslateEngine.TokenInput(it) }
            val oc = SmartTranslateEngine.translate(this, tokens, null, "", src, allowAi = false)
            out.add(Line(RectF(box), tokens, oc))
            if (out.size >= 10) return out
        }
        return out
    }

    // ───────────────────────── ثابت کردن و ترجمهٔ کامل ─────────────────────────

    private fun toggleFreeze() {
        if (frozen) {
            frozen = false
            aiOutcome = null
            freezeBtn.text = AppLang.t("⏸ ثابت کردن", "⏸ Freeze")
            statusLabel.text = AppLang.t("دوربین را روی متن بگیرید…", "Point the camera at text…")
            shownSig = ""; stabilizer.reset()
            return
        }
        frozen = true
        freezeBtn.text = AppLang.t("▶ ادامه", "▶ Resume")
        statusLabel.text = AppLang.t("ثابت شد؛ برچسب‌ها را لمس کنید تا اصلاح شوند.", "Frozen; tap the labels to correct them.")
        rerunForCurrent()
    }

    /** ترجمهٔ کامل (با هوش مصنوعی اگر در منبع روشن است) برای آنچه روی صفحه ثابت است. */
    private fun rerunForCurrent() {
        if (!frozen) { SmartTranslateEngine.invalidate(); return }
        val snapshot = lines
        if (snapshot.isEmpty()) return
        val src = ScanPrefs.source(this, feature)
        infoView.text = AppLang.t("در حال ترجمه با ${src.title}…", "Translating with ${src.title}…")
        lifecycleScope.launch {
            val script = target.script
            val lang = langId()
            for (l in snapshot) {
                l.outcome = SmartTranslateEngine.translate(
                    this@ArTranslateActivity, l.tokens, script, lang, src, true, script?.title ?: ""
                )
            }
            if (frozen) {
                lines = snapshot
                overlay.setLabels(snapshot.map { ArOverlayView.Label(it.rect, it.translation, it.outcome.found) })
                refreshPanel()
            }
        }
    }

    private fun preciseWithAi() {
        val src = ScanPrefs.source(this, feature)
        if (!src.ai) {
            toast(AppLang.t("برای تشخیص دقیق، در «منبع ترجمه» هوش مصنوعی یا «همهٔ منابع» را انتخاب کنید.", "For precise detection, choose AI or “All sources” in “Translation source”."))
            return
        }
        val frame = lastFrame
        if (frame == null) { toast(AppLang.t("هنوز تصویری از دوربین نرسیده است.", "No image has arrived from the camera yet.")); return }
        frozen = true
        freezeBtn.text = AppLang.t("▶ ادامه", "▶ Resume")
        statusLabel.text = AppLang.t("هوش مصنوعی در حال خواندن تصویر…", "The AI is reading the image…")
        val roi = if (target.kind == KIND_ANCIENT) roiFor(frame.width, frame.height) else null
        lifecycleScope.launch {
            val jpeg = withContext(Dispatchers.Default) { toJpeg(frame, roi, 1280) }
            val oc = SmartTranslateEngine.readImageWithAi(
                this@ArTranslateActivity, jpeg, target.script?.title ?: (if (target.kind == KIND_PA) com.example.persianfontkeyboard.handwriting.WordForms.SCRIPT_PERSIAN_ARABIC else AppLang.t("هر خط و زبان", "Any script and language")), scriptKey()
            )
            aiOutcome = oc
            lines = emptyList()
            overlay.setLabels(emptyList())
            statusLabel.text = if (oc.found) AppLang.t("نتیجهٔ هوش مصنوعی آماده است.", "The AI result is ready.") else (oc.aiError ?: AppLang.t("هوش مصنوعی چیزی نخواند.", "The AI didn't read anything."))
            refreshPanel()
        }
    }

    private fun toJpeg(bmp: Bitmap, roi: Rect?, maxDim: Int): ByteArray {
        var b = if (roi != null && roi.width() > 20 && roi.height() > 20)
            Bitmap.createBitmap(bmp, roi.left, roi.top, roi.width(), roi.height()) else bmp
        val m = max(b.width, b.height)
        if (m > maxDim) {
            val s = maxDim / m.toFloat()
            b = Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
        }
        val bos = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 82, bos)
        return bos.toByteArray()
    }

    // ───────────────────────── رندر و مقایسهٔ شکل حروف ─────────────────────────

    /** آنچه روی تصویر ثابت‌شده خوانده شده را با رندر خودکار (و دست‌خط شخصی) مقایسه می‌کند. */
    private fun showCompare() {
        if (!compareEnabled()) {
            toast(AppLang.t("رندر و مقایسه در «تنظیمات واژه با دست‌خط» خاموش است.", "Render and comparison is off in “Word handwriting settings”."))
            return
        }
        if (!frozen) toggleFreeze()
        val frame = lastFrame
        val rs = currentRenderScript()
        if (frame == null || rs == null || currentOriginal().isBlank()) {
            toast(AppLang.t("هنوز متنی خوانده نشده است؛ دوربین را روی نوشته بگیرید.", "No text has been read yet; point the camera at the writing."))
            return
        }
        val tf = renderTypeface(rs)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val ai = aiOutcome
        if (ai != null) {
            val ls = ai.original.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (ls.size == 1) {
                val box = if (target.kind == KIND_ANCIENT) roiFor(frame.width, frame.height) else null
                val img = if (box != null) com.example.persianfontkeyboard.glyphrender.ScanTextReader.crop(frame, box, 0f) else frame
                col.addView(compareCard(com.example.persianfontkeyboard.glyphrender.ScanWordInput(ls[0], rs, wordImage = img, typeface = tf)), lp(6))
            } else {
                for (l in ls.take(4)) col.addView(compareCard(com.example.persianfontkeyboard.glyphrender.ScanWordInput(l, rs, typeface = tf)), lp(6))
            }
        } else {
            for (l in lines.take(6)) {
                val r = l.rect
                val box = Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                val img = com.example.persianfontkeyboard.glyphrender.ScanTextReader.crop(frame, box)
                col.addView(compareCard(com.example.persianfontkeyboard.glyphrender.ScanWordInput(l.original, rs, wordImage = img, typeface = tf)), lp(6))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رندر و مقایسهٔ شکل حروف", "Letter shape render and comparison"))
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** حدس آفلاین (بدون هوش مصنوعی) برای فارسی/عربی روی فریم ثابت‌شده: واژه‌های فرهنگ‌های شما را پیشنهاد می‌دهد. */
    private fun showOfflineGuess() {
        if (!frozen) toggleFreeze()
        val frame = lastFrame
        if (frame == null) {
            toast(AppLang.t("هنوز تصویری نیست؛ دوربین را روی نوشته بگیرید.", "No image yet; point the camera at the writing."))
            return
        }
        val note = TextView(this).apply {
            text = AppLang.t("در حال حدس آفلاین از روی فرهنگ‌های شما…", "Offline guess from your dictionaries…")
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("حدس آفلاین فارسی/عربی", "Offline Persian/Arabic guess"))
            .setView(ScrollView(this).apply { addView(note) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.showPersian()
        lifecycleScope.launch {
            val rs = com.example.persianfontkeyboard.glyphrender.RenderScript.PERSIAN_ARABIC
            val rd = com.example.persianfontkeyboard.glyphrender.ScanTextReader.readOffline(this@ArTranslateActivity, frame, rs)
            val sb = StringBuilder()
            if (rd.isEmpty) {
                sb.append(AppLang.t("نوشته‌ای در تصویر پیدا نشد.", "No writing found in the image."))
            } else {
                sb.append(AppLang.t("این فقط یک حدس شکلی است و فقط واژه‌های فرهنگ‌های شما را می‌یابد. هر واژه را بررسی کنید.\n\n", "This is only a shape-based guess and finds only words in your dictionaries. Check each word.\n\n"))
                for ((i, w) in rd.words.withIndex()) {
                    val c = rd.alts[i].orEmpty()
                    sb.append(AppLang.t("واژه ${i + 1}: ", "Word ${i + 1}: "))
                    sb.append(if (c.isEmpty()) AppLang.t("پیشنهادی نیست", "no suggestion") else c.take(4).joinToString("  ·  ") { x -> "${x.text} ٪${com.example.persianfontkeyboard.glyphrender.MaskOps.percent(x.score)}" })
                    sb.append('\n')
                }
            }
            note.text = sb.toString()
        }
    }

    // ───────────────────────── اتصال به تالار VR ─────────────────────────

    /** آنچه الان خوانده شده را به «کتیبه‌های من» می‌افزاید و تالار VR را باز می‌کند تا روی دیوار دیده شود. */
    private fun askAi() {
        val text = currentOriginal().ifBlank { currentTranslation() }.take(6000)
        if (text.isBlank()) { android.widget.Toast.makeText(this, "هنوز نوشته‌ای خوانده نشده", android.widget.Toast.LENGTH_SHORT).show(); return }
        val orders = listOf("ترجمه کن" to "این متن را به فارسی ترجمه کن", "خلاصه کن" to "این متن را خلاصه کن", "توضیح بده" to "این متن را ساده توضیح بده")
        android.app.AlertDialog.Builder(this).setItems(orders.map { it.first }.toTypedArray()) { _, i ->
            com.example.persianfontkeyboard.assistant.AssistantChatActivity.pendingPrompt = "${orders[i].second}:\n$text"
            startActivity(android.content.Intent(this, com.example.persianfontkeyboard.assistant.AssistantChatActivity::class.java))
        }.showPersian()
    }

    private fun sendToVr() {
        val scriptName = target.script?.name ?: ""
        val items = ArrayList<com.example.persianfontkeyboard.dictionary.vr.VrPanelSpec>()
        val ai = aiOutcome
        if (ai != null && ai.original.isNotBlank()) {
            items.add(com.example.persianfontkeyboard.dictionary.vr.VrPanelSpec(ai.original, scriptName, ai.translation, "", "", true))
        } else {
            for (l in lines) {
                if (l.original.isBlank()) continue
                items.add(com.example.persianfontkeyboard.dictionary.vr.VrPanelSpec(l.original, scriptName, l.translation, "", "", true))
            }
        }
        if (items.isEmpty()) {
            toast(AppLang.t("هنوز متنی خوانده نشده است؛ دوربین را روی کتیبه بگیرید.", "No text has been read yet; point the camera at an inscription."))
            return
        }
        com.example.persianfontkeyboard.dictionary.vr.VrPrefs.addMine(this, items)
        startActivity(Intent(this, VrLobbyActivity::class.java))
    }

    // ───────────────────────── اتصال به حالت عکس کتیبه ─────────────────────────

    /** فریم را برای اصلاح نشانه‌ها و یادگیری به «عکس کتیبه» می‌دهد. */
    private fun openInPhotoMode() {
        val script = target.script ?: return
        val frame = lastFrame
        if (frame == null) { toast(AppLang.t("هنوز تصویری از دوربین نرسیده است.", "No image has arrived from the camera yet.")); return }
        val roi = lastRoi ?: roiFor(frame.width, frame.height)
        lifecycleScope.launch {
            val f = withContext(Dispatchers.Default) {
                val file = File(cacheDir, "ar_capture.jpg")
                file.writeBytes(toJpeg(frame, roi, 1600))
                file
            }
            startActivity(
                Intent(this@ArTranslateActivity, InscriptionSearchActivity::class.java)
                    .putExtra(InscriptionSearchActivity.EXTRA_MODE, ScanFeature.INSCRIPTION_PHOTO.key)
                    .putExtra(InscriptionSearchActivity.EXTRA_IMAGE_URI, android.net.Uri.fromFile(f).toString())
                    .putExtra(InscriptionSearchActivity.EXTRA_SCRIPT, script.name)
            )
        }
    }

    // ───────────────────────── پنل و اصلاح ─────────────────────────

    private fun currentOriginal(): String =
        aiOutcome?.original ?: lines.joinToString("\n") { it.original }

    private fun currentTranslation(): String =
        aiOutcome?.translation ?: lines.joinToString("\n") { it.translation.ifBlank { AppLang.t("؟", "?") } }

    private fun currentWords(): List<SmartTranslateEngine.WordGloss> =
        aiOutcome?.words ?: lines.flatMap { it.outcome.words }

    private fun refreshPanel() {
        applyScanFont(origView, currentOriginal(), target.script)
        val tr = currentTranslation()
        transView.text = if (tr.isBlank()) "" else tr
        val ai = aiOutcome
        infoView.text = when {
            ai != null -> AppLang.t("منبع: هوش مصنوعی (تشخیص دقیق)", "Source: AI (precise detection)")
            lines.isEmpty() -> ""
            else -> {
                val origins = lines.map { it.outcome.origin.fa }.distinct().joinToString(AppLang.t("، ", ", "))
                AppLang.t("منبع: $origins", "Source: $origins")
            }
        }
        val st = ScanStats.analyze(currentOriginal(), target.script)
        if (st.isEmpty()) {
            statsView.visibility = View.GONE
        } else {
            statsView.visibility = View.VISIBLE
            statsView.text = "📊 " + ScanStats.summaryLine(st) + AppLang.t("   (لمس برای جزئیات)", "   (tap for details)")
        }
    }

    private fun editLine(i: Int) {
        val l = lines.getOrNull(i) ?: return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        val o = input(AppLang.t("متن اصلی (درست)", "Original text (correct)")).apply { setText(l.original) }
        val t = input(AppLang.t("ترجمهٔ درست", "Correct translation")).apply { setText(l.translation) }
        box.addView(label(AppLang.t("اگر متن اشتباه خوانده شده یا ترجمه درست نیست، اصلاح کنید؛ دفعهٔ بعد خودکار اعمال می‌شود.", "If the text was misread or the translation isn't right, correct it; next time it's applied automatically."), 12f, secondary = true))
        box.addView(o, lp(8))
        box.addView(t, lp(8))
        // کیبورد اپلیکیشن / کیبورد گوشی و گزینهٔ فونت گوشی؛ اطلاعات خط بالای کیبورد اپلیکیشن
        val dialogView = KeyboardDialogs.wrap(this, box, listOf(o, t), target.script?.title, listOf(o))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اصلاح و یادگیری", "Correct and learn"))
            .setView(dialogView)
            .setPositiveButton(AppLang.t("ثبت", "Save")) { _, _ ->
                val newO = o.text.toString().trim()
                val newT = t.text.toString().trim()
                if (newO.isNotEmpty() && newO != l.original) TranslationMemory.learnOcrFix(this, l.original, newO)
                if (newO.isNotEmpty() && newT.isNotEmpty()) TranslationMemory.correct(this, scriptKey(), newO, newT)
                SmartTranslateEngine.invalidate()
                toast(AppLang.t("یاد گرفته شد.", "Learned."))
                shownSig = ""; stabilizer.reset()
                if (frozen) rerunForCurrent()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
