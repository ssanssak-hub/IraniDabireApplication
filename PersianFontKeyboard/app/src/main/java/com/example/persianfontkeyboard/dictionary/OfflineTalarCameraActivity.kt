package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import java.io.File

/**
 * دوربین فیلمِ «تالار عمومی آفلاین»: ضبط تا ۶۰ ثانیه با دوربین جلو/عقب، و انتخاب «شکل» فیلم
 * (دایره، مربع، مثلث، لوزی، پنج‌ضلعی، شش‌ضلعی، هشت‌ضلعی، ستاره، قلب …) پیش از ارسال.
 * فیلم برای شکل‌دار بودن مربع (۴۸۰×۴۸۰) بریده می‌شود و شکل با فیلم می‌رود تا گیرنده در همان شکل ببیندش.
 * پس از ضبط: پیش‌نمایش در همان شکل، ضبط دوباره، ارسال، یا بازکردن در «استودیو فیلم، زیرنویس و دوبله».
 */
class OfflineTalarCameraActivity : AppCompatActivity() {

    /** نتیجه: فایل فیلم آمادهٔ ارسال و شمارهٔ شکل؛ یا null. */
    class Contract : ActivityResultContract<Unit, Pair<File, Int>?>() {
        override fun createIntent(context: Context, input: Unit): Intent = Intent(context, OfflineTalarCameraActivity::class.java)
        override fun parseResult(resultCode: Int, intent: Intent?): Pair<File, Int>? {
            if (resultCode != Activity.RESULT_OK || intent == null) return null
            val f = File(intent.getStringExtra(RESULT_FILE) ?: return null)
            return if (f.isFile && f.length() > 0L) f to intent.getIntExtra(RESULT_SHAPE, 0) else null
        }
    }

    companion object {
        const val RESULT_FILE = "file"
        const val RESULT_SHAPE = "shape"
        private const val MAX_MS = 60_000L
        private const val MIN_MS = 800L
        private const val PREFS = "talar_camera"
    }

    private enum class Mode { LIVE, RECORDING, REVIEW, PROCESSING }

    private var mode = Mode.LIVE
    private var shape = 1
    private var selector = CameraSelector.DEFAULT_BACK_CAMERA
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var discardOnFinalize = false
    private var torchOn = false
    private var elapsedMs = 0L
    private var raw: File? = null

    private lateinit var holder: FrameLayout
    private lateinit var stage: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var mask: OfflineTalarShapes.MaskView
    private lateinit var timer: TextView
    private lateinit var hint: TextView
    private lateinit var flipBtn: TextView
    private lateinit var torchBtn: TextView
    private lateinit var recordBtn: RecordButton
    private lateinit var liveControls: FrameLayout
    private lateinit var reviewControls: LinearLayout
    private lateinit var shapeRow: LinearLayout
    private lateinit var busy: FrameLayout

    private var reviewTv: TextureView? = null
    private var reviewMp: MediaPlayer? = null
    private var reviewSurface: Surface? = null
    private var videoW = 0
    private var videoH = 0

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private val accent get() = Color.rgb(255, 191, 54)

    private fun text(s: String, sp: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        if (granted(Manifest.permission.CAMERA)) {
            if (!granted(Manifest.permission.RECORD_AUDIO)) {
                toast(AppLang.t("بدون مجوز میکروفون، فیلم بی‌صدا ضبط می‌شود.", "Without the microphone permission the video is recorded silent."))
            }
            bindCamera()
        } else {
            toast(AppLang.t("برای فیلم‌برداری مجوز دوربین لازم است.", "The camera permission is needed to record."))
            finish()
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ ساخت صفحه

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK
        shape = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("shape", 1).coerceIn(0, OfflineTalarShapes.all.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        // نوار بالا
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val close = text("✕", 22f, bold = true).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }
        top.addView(close)
        timer = text("", 15f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER }
        top.addView(timer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        torchBtn = text("🔦", 20f).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { toggleTorch() }
        }
        flipBtn = text("🔄", 20f).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { flipCamera() }
        }
        top.addView(torchBtn)
        top.addView(flipBtn)
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        hint = text("", 12.5f, Color.argb(200, 255, 255, 255)).apply { gravity = Gravity.CENTER }
        root.addView(hint, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

        // صحنه
        holder = FrameLayout(this)
        stage = FrameLayout(this)
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        stage.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        mask = OfflineTalarShapes.MaskView(this).apply {
            maskColor = Color.BLACK
            outlineColor = accent
        }
        stage.addView(mask, FrameLayout.LayoutParams(-1, -1))
        holder.addView(stage, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        root.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyStage() }

        // چیپ‌های شکل
        shapeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(4))
        }
        val shapeScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(shapeRow)
        }
        root.addView(shapeScroll, LinearLayout.LayoutParams(-1, -2))
        buildShapeChips()

        // کنترل‌ها
        val controls = FrameLayout(this)
        liveControls = FrameLayout(this)
        recordBtn = RecordButton(this).apply { setOnClickListener { onRecordClicked() } }
        liveControls.addView(recordBtn, FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER))
        controls.addView(liveControls, FrameLayout.LayoutParams(-1, dp(104)))

        reviewControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        fun pill(label: String, fill: Boolean, onClick: () -> Unit): TextView = text(label, 14f, if (fill) Color.BLACK else Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(if (fill) accent else Color.argb(60, 255, 255, 255))
                cornerRadius = dp(26).toFloat()
            }
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setOnClickListener { onClick() }
        }
        reviewControls.addView(pill("↩ " + AppLang.t("دوباره", "Retake"), false) { exitReview() },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        reviewControls.addView(pill("➤ " + AppLang.t("ارسال", "Send"), true) { onSend() },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        reviewControls.addView(pill("🎬 " + AppLang.t("استودیو", "Studio"), false) {
            raw?.let { OfflineTalarVideoHub.openStudio(this, it, null) }
        })
        controls.addView(reviewControls, FrameLayout.LayoutParams(-1, dp(104)))
        root.addView(controls, LinearLayout.LayoutParams(-1, -2))

        // نشانهٔ «در حال آماده‌سازی»
        busy = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(190, 0, 0, 0))
            visibility = View.GONE
            isClickable = true
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        col.addView(ProgressBar(this))
        col.addView(text(AppLang.t("در حال آماده‌سازی فیلم…", "Preparing the video…"), 14f).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) })
        busy.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        frame.addView(busy, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (mode) {
                    Mode.REVIEW -> exitReview()
                    Mode.RECORDING -> {
                        discardOnFinalize = true
                        recording?.stop()
                    }
                    Mode.PROCESSING -> Unit
                    Mode.LIVE -> {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    }
                }
            }
        })

        refreshUi()
        if (granted(Manifest.permission.CAMERA)) bindCamera()
        else permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun buildShapeChips() {
        shapeRow.removeAllViews()
        for (s in OfflineTalarShapes.all) {
            val sel = s.id == shape
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
                if (sel) background = GradientDrawable().apply {
                    setColor(Color.argb(70, 255, 191, 54))
                    cornerRadius = dp(14).toFloat()
                }
                val icon = OfflineTalarShapes.IconView(this@OfflineTalarCameraActivity, s.id).apply { color = if (sel) accent else Color.WHITE }
                addView(icon, LinearLayout.LayoutParams(dp(30), dp(30)))
                addView(text(AppLang.t(s.fa, s.en), 11f, if (sel) accent else Color.WHITE, bold = sel).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                })
                setOnClickListener { setShape(s.id) }
            }
            shapeRow.addView(cell, LinearLayout.LayoutParams(dp(64), -2).apply { marginEnd = dp(4) })
        }
    }

    private fun setShape(id: Int) {
        if (mode == Mode.PROCESSING) return
        shape = id
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("shape", id).apply()
        buildShapeChips()
        applyStage()
        refreshUi()
    }

    /** اندازهٔ صحنه: «معمولی» تمام کادر؛ شکل‌دار یک مربع وسط. */
    private fun applyStage() {
        val hw = holder.width
        val hh = holder.height
        if (hw <= 0 || hh <= 0) return
        val side = minOf(hw, hh)
        val w = if (shape == 0) hw else side
        val h = if (shape == 0) hh else side
        val lp = stage.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            lp.gravity = Gravity.CENTER
            stage.layoutParams = lp
        }
        mask.shape = shape
        updateReviewTransform()
    }

    private fun refreshUi() {
        val live = mode == Mode.LIVE || mode == Mode.RECORDING
        liveControls.visibility = if (live) View.VISIBLE else View.GONE
        reviewControls.visibility = if (mode == Mode.REVIEW) View.VISIBLE else View.GONE
        busy.visibility = if (mode == Mode.PROCESSING) View.VISIBLE else View.GONE
        flipBtn.visibility = if (mode == Mode.LIVE) View.VISIBLE else View.GONE
        torchBtn.visibility = if (mode == Mode.LIVE && camera?.cameraInfo?.hasFlashUnit() == true) View.VISIBLE else View.GONE
        recordBtn.recording = mode == Mode.RECORDING
        recordBtn.progress = if (mode == Mode.RECORDING) (elapsedMs.toFloat() / MAX_MS).coerceIn(0f, 1f) else 0f
        hint.text = when (mode) {
            Mode.LIVE -> if (shape == 0) AppLang.t("فیلم معمولی؛ برای فیلم شکل‌دار یکی از شکل‌ها را بزنید. دایره را بزنید تا ضبط شروع شود (تا ۶۰ ثانیه).", "Normal video; pick a shape for a shaped one. Tap the circle to start (up to 60 s).")
            else AppLang.t("فیلم به شکل «${OfflineTalarShapes.name(shape)}» فرستاده می‌شود. دایره را بزنید تا ضبط شروع شود (تا ۶۰ ثانیه).", "The video is sent as a “${OfflineTalarShapes.name(shape)}”. Tap the circle to start (up to 60 s).")
            Mode.RECORDING -> AppLang.t("در حال ضبط… دوباره بزنید تا تمام شود.", "Recording… tap again to stop.")
            Mode.REVIEW -> AppLang.t("پیش‌نمایش؛ شکل را می‌توانید هنوز عوض کنید.", "Preview; you can still change the shape.")
            Mode.PROCESSING -> ""
        }
        timer.text = when (mode) {
            Mode.RECORDING, Mode.REVIEW -> "● " + OfflineTalarMedia.durText(elapsedMs)
            else -> ""
        }
        timer.setTextColor(if (mode == Mode.RECORDING) Color.rgb(255, 90, 90) else Color.WHITE)
    }

    // ------------------------------------------------------------------ دوربین

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.fromOrderedList(
                            listOf(Quality.SD, Quality.HD, Quality.LOWEST),
                            FallbackStrategy.higherQualityOrLowerThan(Quality.SD)
                        )
                    )
                    .build()
                val vc = VideoCapture.withOutput(recorder)
                videoCapture = vc
                p.unbindAll()
                camera = p.bindToLifecycle(this, selector, preview, vc)
                torchOn = false
                refreshUi()
            } catch (t: Throwable) {
                toast(AppLang.t("دوربین باز نشد: ", "Couldn't open the camera: ") + (t.message ?: ""))
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun flipCamera() {
        val p = provider ?: return
        val next = if (selector == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            if (!p.hasCamera(next)) return
        } catch (_: Throwable) {
            return
        }
        selector = next
        bindCamera()
    }

    private fun toggleTorch() {
        val c = camera ?: return
        torchOn = !torchOn
        try { c.cameraControl.enableTorch(torchOn) } catch (_: Throwable) { }
        torchBtn.alpha = if (torchOn) 1f else 0.6f
    }

    // ------------------------------------------------------------------ ضبط

    private fun onRecordClicked() {
        when (mode) {
            Mode.LIVE -> startRecording()
            Mode.RECORDING -> recording?.stop()
            else -> Unit
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        val vc = videoCapture ?: return
        val dir = File(cacheDir, "talar_cam").apply { mkdirs() }
        val old = System.currentTimeMillis() - 30 * 60 * 1000L
        dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        val out = File(dir, "REC_" + System.currentTimeMillis() + ".mp4")
        try {
            val opts = FileOutputOptions.Builder(out)
                .setDurationLimitMillis(MAX_MS)
                .setFileSizeLimit(150L * 1024 * 1024)
                .build()
            var pending = vc.output.prepareRecording(this, opts)
            if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
            discardOnFinalize = false
            elapsedMs = 0L
            recording = pending.start(ContextCompat.getMainExecutor(this)) { ev -> onRecordEvent(ev, out) }
            mode = Mode.RECORDING
            refreshUi()
        } catch (t: Throwable) {
            out.delete()
            toast(AppLang.t("شروع ضبط ممکن نشد: ", "Couldn't start recording: ") + (t.message ?: ""))
        }
    }

    private fun onRecordEvent(ev: VideoRecordEvent, out: File) {
        elapsedMs = ev.recordingStats.recordedDurationNanos / 1_000_000L
        when (ev) {
            is VideoRecordEvent.Status -> {
                recordBtn.progress = (elapsedMs.toFloat() / MAX_MS).coerceIn(0f, 1f)
                timer.text = "● " + OfflineTalarMedia.durText(elapsedMs)
            }
            is VideoRecordEvent.Finalize -> {
                recording = null
                val okError = !ev.hasError() ||
                    ev.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED ||
                    ev.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                when {
                    discardOnFinalize -> {
                        out.delete()
                        discardOnFinalize = false
                        mode = Mode.LIVE
                        refreshUi()
                    }
                    okError && out.isFile && out.length() > 0L && elapsedMs >= MIN_MS -> enterReview(out)
                    else -> {
                        out.delete()
                        toast(
                            if (okError) AppLang.t("فیلم خیلی کوتاه بود؛ دوباره امتحان کنید.", "The video was too short; try again.")
                            else AppLang.t("ضبط ناموفق بود.", "Recording failed.")
                        )
                        mode = Mode.LIVE
                        refreshUi()
                    }
                }
            }
            else -> Unit
        }
    }

    // ------------------------------------------------------------------ پیش‌نمایش

    private fun enterReview(f: File) {
        raw = f
        mode = Mode.REVIEW
        try { provider?.unbindAll() } catch (_: Throwable) { }
        previewView.visibility = View.INVISIBLE
        startReviewPlayer(f)
        refreshUi()
    }

    private fun exitReview() {
        stopReviewPlayer()
        raw?.delete()
        raw = null
        previewView.visibility = View.VISIBLE
        mode = Mode.LIVE
        elapsedMs = 0L
        bindCamera()
        refreshUi()
    }

    private fun startReviewPlayer(f: File) {
        stopReviewPlayer()
        val tv = TextureView(this)
        reviewTv = tv
        stage.addView(tv, 1, FrameLayout.LayoutParams(-1, -1))
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                try {
                    val s = Surface(st)
                    reviewSurface = s
                    reviewMp = MediaPlayer().apply {
                        setDataSource(f.absolutePath)
                        setSurface(s)
                        isLooping = true
                        setOnVideoSizeChangedListener { _, vw, vh ->
                            videoW = vw
                            videoH = vh
                            updateReviewTransform()
                        }
                        setOnPreparedListener { it.start() }
                        prepareAsync()
                    }
                } catch (_: Throwable) {
                    toast(AppLang.t("پیش‌نمایش پخش نشد.", "Couldn't play the preview."))
                }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) { updateReviewTransform() }
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun stopReviewPlayer() {
        try { reviewMp?.release() } catch (_: Throwable) { }
        reviewMp = null
        try { reviewSurface?.release() } catch (_: Throwable) { }
        reviewSurface = null
        reviewTv?.let { stage.removeView(it) }
        reviewTv = null
        videoW = 0
        videoH = 0
    }

    /** شکل‌دار: برش مرکزی (همان که در فیلم نهایی بریده می‌شود)؛ «معمولی»: کل فیلم بدون برش. */
    private fun updateReviewTransform() {
        val tv = reviewTv ?: return
        val w = stage.width
        val h = stage.height
        if (w <= 0 || h <= 0 || videoW <= 0 || videoH <= 0) return
        if (shape > 0) {
            OfflineTalarVideoHub.fillCrop(tv, w, h, videoW, videoH)
        } else {
            val content = videoW.toFloat() / videoH
            val view = w.toFloat() / h
            val m = Matrix()
            if (content > view) m.setScale(1f, view / content, w / 2f, h / 2f)
            else m.setScale(content / view, 1f, w / 2f, h / 2f)
            tv.setTransform(m)
        }
    }

    // ------------------------------------------------------------------ ارسال

    private fun onSend() {
        val src = raw ?: return
        val sh = shape
        mode = Mode.PROCESSING
        stopReviewPlayer()
        refreshUi()
        OfflineTalarMedia.io.execute {
            val out = File(src.parentFile, "MSG_" + System.currentTimeMillis() + ".mp4")
            val ok = transcode(src, out, sh)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when {
                    ok -> {
                        src.delete()
                        finishWith(out, sh)
                    }
                    src.length() <= OfflineTalarProtocol.MAX_FILE_BYTES -> {
                        out.delete()
                        toast(AppLang.t("فشرده‌سازی نشد؛ فیلم اصلی فرستاده می‌شود.", "Couldn't compress; sending the original."))
                        finishWith(src, 0)
                    }
                    else -> {
                        out.delete()
                        toast(AppLang.t("آماده‌سازی فیلم ناموفق بود.", "Preparing the video failed."))
                        mode = Mode.REVIEW
                        startReviewPlayer(src)
                        refreshUi()
                    }
                }
            }
        }
    }

    /** شکل‌دار: مربع ۴۸۰×۴۸۰ (برش مرکزی). معمولی: بیشینه ۷۲۰ پیکسل. برای هر دو حجم محدود می‌شود. */
    private fun transcode(inp: File, out: File, shape: Int): Boolean = try {
        val vf = if (shape > 0) "crop='min(iw,ih)':'min(iw,ih)',scale=480:480,setsar=1" else "scale='min(720,iw)':-2,setsar=1"
        val session = FFmpegKit.executeWithArguments(
            arrayOf(
                "-y", "-i", inp.absolutePath,
                "-vf", vf,
                "-c:v", "mpeg4", "-b:v", "1400k", "-maxrate", "2200k", "-bufsize", "3000k", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-b:a", "96k",
                "-movflags", "+faststart", "-t", "60",
                out.absolutePath
            )
        )
        ReturnCode.isSuccess(session.returnCode) && out.isFile && out.length() > 0L
    } catch (_: Throwable) {
        false
    }

    private fun finishWith(f: File, sh: Int) {
        setResult(Activity.RESULT_OK, Intent().putExtra(RESULT_FILE, f.absolutePath).putExtra(RESULT_SHAPE, sh))
        finish()
    }

    override fun onDestroy() {
        try { recording?.stop() } catch (_: Throwable) { }
        stopReviewPlayer()
        try { provider?.unbindAll() } catch (_: Throwable) { }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ دکمهٔ ضبط

    private class RecordButton(ctx: Context) : View(ctx) {
        var recording = false
            set(v) { field = v; invalidate() }
        var progress = 0f
            set(v) { field = v; invalidate() }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(255, 90, 90); strokeCap = Paint.Cap.ROUND }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.rgb(235, 50, 50) }

        override fun onDraw(c: Canvas) {
            val d = resources.displayMetrics.density
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            ring.strokeWidth = 4f * d
            arc.strokeWidth = 5f * d
            val r = s / 2f - 4f * d
            c.drawCircle(cx, cy, r, ring)
            if (recording && progress > 0f) {
                c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -90f, 360f * progress, false, arc)
            }
            if (recording) {
                val q = s * 0.17f
                c.drawRoundRect(RectF(cx - q, cy - q, cx + q, cy + q), 6f * d, 6f * d, fill)
            } else {
                c.drawCircle(cx, cy, r - 9f * d, fill)
            }
        }
    }
}
