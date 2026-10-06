package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import android.graphics.Matrix
import java.io.File
import kotlin.concurrent.thread

class FreeDesignActivity : AppCompatActivity() {

    private lateinit var canvas: FreeDesignCanvasView
    private lateinit var scriptStrip: LinearLayout
    private lateinit var penRow: LinearLayout
    private lateinit var sliderCol: LinearLayout
    private lateinit var actionRow: LinearLayout

    private var designModeScript = true
    private var selectedScript: AncientScript = AncientScript.OLD_PERSIAN
    private val selectedGlyphs = LinkedHashSet<String>()
    private var playSpeed = 1f
    private var playing = false
    private val handler = Handler(Looper.getMainLooper())
    private var playRunnable: Runnable? = null
    private var lastSaved: File? = null
    private var selectedPenView: View? = null

    private val pickBg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadBackground(uri)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_free_design)

        canvas = findViewById(R.id.designCanvas)
        scriptStrip = findViewById(R.id.scriptStripInner)
        penRow = findViewById(R.id.penRow)
        sliderCol = findViewById(R.id.sliderCol)
        actionRow = findViewById(R.id.actionRow)

        findViewById<ImageButton>(R.id.btnBackFree).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnGallery).setOnClickListener {
            startActivity(Intent(this, FreeDesignGalleryActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnShare).setOnClickListener { shareLastOrPrompt() }

        canvas.letterTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        canvas.letterColor = TextColorManager.getColor(this)
        val sizeSp = TextSizeManager.get(this)
        canvas.letterSizePx = sizeSp * resources.displayMetrics.scaledDensity * 2.4f
        canvas.bgColor = color(R.attr.appSurface)
        canvas.penColor = TextColorManager.getColor(this)
        canvas.penSize = 18f * resources.displayMetrics.density / 2.4f + 12f
        canvas.onStrokesChanged = { /* no-op, buttons stay enabled */ }

        buildScriptStrip()
        buildPens()
        buildSliders()
        buildActions()
        applyMode()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPlay()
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
            scriptStrip.addView(chip(letterChipLabel(), selectedGlyphs.isNotEmpty()) { showLetterPicker() })
        }
    }

    private fun letterChipLabel(): String =
        if (selectedGlyphs.isEmpty()) "انتخاب حرف"
        else "حروف (${selectedGlyphs.size})"

    private fun applyMode() {
        canvas.scriptMode = designModeScript
        canvas.rtlLetters = selectedScript.rtl
        canvas.letters = if (designModeScript) selectedGlyphs.toList() else emptyList()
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
                selectedGlyphs.clear()
                canvas.rtlLetters = selectedScript.rtl
                canvas.letterOffsetX = 0f
                canvas.letterOffsetY = 0f
                applyMode()
                buildScriptStrip()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showLetterPicker() {
        val entries = ScriptConverter.alphabet(selectedScript).filter { it.show == null }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        box.addView(TextView(this).apply {
            text = "یک یا چند حرف را انتخاب کنید"
            setTextColor(color(R.attr.appSecondaryText))
            textSize = 12f
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(0, 0, 0, dp(8))
        })
        val grid = GridLayout(this).apply { columnCount = 5 }
        val checks = ArrayList<Pair<CheckBox, String>>()
        val tf = canvas.letterTypeface
        for (e in entries) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            val cb = CheckBox(this).apply {
                text = e.display
                textSize = 22f
                typeface = tf
                isChecked = selectedGlyphs.contains(e.text)
            }
            val cap = TextView(this).apply {
                text = e.persian
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appSecondaryText))
                maxLines = 1
            }
            cell.addView(cb)
            cell.addView(cap)
            grid.addView(cell)
            checks.add(cb to e.text)
        }
        val scroll = ScrollView(this).apply { addView(grid) }
        box.addView(scroll, LinearLayout.LayoutParams(-1, dp(360)))
        AlertDialog.Builder(this)
            .setTitle(selectedScript.title)
            .setView(box)
            .setPositiveButton("تأیید") { _, _ ->
                selectedGlyphs.clear()
                for ((cb, glyph) in checks) if (cb.isChecked) selectedGlyphs.add(glyph)
                applyMode()
                buildScriptStrip()
            }
            .setNeutralButton("پاک‌کردن") { _, _ ->
                selectedGlyphs.clear()
                applyMode()
                buildScriptStrip()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // ---------- قلم‌ها ----------

    private fun buildPens() {
        penRow.removeAllViews()
        for (pen in FreeDesignPens.all) {
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), 0, dp(4), 0)
            }
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pen.preview)
                    setStroke(dp(2), if (canvas.pen.id == pen.id) color(R.attr.appAccent) else Color.TRANSPARENT)
                }
            }
            wrap.addView(dot, LinearLayout.LayoutParams(dp(34), dp(34)))
            wrap.addView(TextView(this).apply {
                text = pen.title
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(color(R.attr.appSecondaryText))
                maxLines = 1
            })
            wrap.setOnClickListener {
                canvas.pen = pen
                selectedPenView = wrap
                buildPens()
            }
            if (canvas.pen.id == pen.id) selectedPenView = wrap
            penRow.addView(wrap)
        }
    }

    // ---------- اسلایدرها ----------

    private lateinit var letterAlphaBar: SeekBar
    private lateinit var bgAlphaBar: SeekBar
    private lateinit var sizeBar: SeekBar
    private lateinit var letterSizeBar: SeekBar

    private fun buildSliders() {
        sliderCol.removeAllViews()
        fun row(label: String, max: Int, value: Int, onChange: (Int) -> Unit): SeekBar {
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
                progress = value
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { onChange(p) }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            line.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
            sliderCol.addView(line)
            return bar
        }
        sizeBar = row("ضخامت قلم", 80, canvas.penSize.toInt().coerceIn(2, 80)) {
            canvas.penSize = it.coerceAtLeast(2).toFloat()
        }
        letterAlphaBar = row("پررنگی حروف", 255, canvas.letterAlpha) {
            canvas.letterAlpha = it
            canvas.invalidate()
        }
        bgAlphaBar = row("پررنگی پس‌زمینه", 255, canvas.bgAlpha) {
            canvas.bgAlpha = it
            canvas.invalidate()
        }
        letterSizeBar = row("اندازه حروف", 160, (canvas.letterSizePx / resources.displayMetrics.scaledDensity).toInt().coerceIn(16, 160)) {
            canvas.letterSizePx = it.coerceAtLeast(16) * resources.displayMetrics.scaledDensity
        }
    }

    // ---------- اکشن‌ها ----------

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
        fun textBtn(label: String, onClick: () -> Unit) {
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
        }
        iconBtn(android.R.drawable.ic_menu_revert, "واگرد") { canvas.undo() }
        iconBtn(android.R.drawable.ic_menu_rotate, "بازگرد") { canvas.redo() }
        iconBtn(android.R.drawable.ic_menu_delete, "پاک‌کن همه") { confirmClear() }
        iconBtn(android.R.drawable.ic_media_play, "پخش") { togglePlay() }
        textBtn("سرعت ${speedLabel()}") { cycleSpeed() }
        iconBtn(android.R.drawable.ic_menu_edit, "جابه‌جایی حروف") {
            canvas.tool = if (canvas.tool == FreeDesignCanvasView.Tool.DRAW)
                FreeDesignCanvasView.Tool.MOVE_LETTERS else FreeDesignCanvasView.Tool.DRAW
            Toast.makeText(
                this,
                if (canvas.tool == FreeDesignCanvasView.Tool.MOVE_LETTERS) "حروف را بکشید" else "حالت نقاشی",
                Toast.LENGTH_SHORT
            ).show()
        }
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
        val duration = canvas.durationMs().coerceAtLeast(400L)
        val start = SystemClock.uptimeMillis()
        val tick = object : Runnable {
            override fun run() {
                val elapsed = ((SystemClock.uptimeMillis() - start) * playSpeed).toLong()
                if (elapsed >= duration) {
                    canvas.playbackCutoff = null
                    canvas.playing = false
                    playing = false
                    canvas.invalidate()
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
        canvas.playing = false
        canvas.playbackCutoff = null
        canvas.invalidate()
    }

    private fun pickPenColor() {
        TextColorManager.showPicker(this, canvas.penColor) { c ->
            canvas.penColor = c
        }
    }

    private fun pickLetterColor() {
        TextColorManager.showPicker(this, canvas.letterColor) { c ->
            canvas.letterColor = c
            canvas.invalidate()
        }
    }

    private fun pickBackground() {
        val items = arrayOf("رنگ پس‌زمینه", "عکس از گالری", "حذف عکس پس‌زمینه")
        AlertDialog.Builder(this)
            .setTitle("پس‌زمینهٔ نمایش")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> TextColorManager.showPicker(this, canvas.bgColor) { c ->
                        canvas.bgColor = c
                        canvas.invalidate()
                    }
                    1 -> pickBg.launch("image/*")
                    2 -> {
                        canvas.bgBitmap = null
                        canvas.invalidate()
                    }
                }
            }
            .show()
    }

    private fun loadBackground(uri: Uri) {
        thread {
            val bmp = decodeScaled(uri) ?: return@thread
            runOnUiThread {
                canvas.bgBitmap = bmp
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
                else -> return decoded
            }
            val rot = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            if (rot !== decoded) decoded.recycle()
            rot
        } catch (_: Exception) { null }
    }

    // ---------- ذخیره ----------

    private fun captureFinal(): Bitmap? {
        if (canvas.width <= 0 || canvas.height <= 0) {
            Toast.makeText(this, "بوم هنوز آماده نیست", Toast.LENGTH_SHORT).show()
            return null
        }
        return canvas.renderFinal()
    }

    private fun saveStatic() {
        val formats = arrayOf("PNG", "JPEG", "WebP")
        AlertDialog.Builder(this)
            .setTitle("ذخیره ثابت")
            .setItems(formats) { _, which ->
                val bmp = captureFinal() ?: return@setItems
                val (fmt, ext) = when (which) {
                    0 -> FreeDesignExporter.StaticFormat.PNG to "png"
                    1 -> FreeDesignExporter.StaticFormat.JPEG to "jpg"
                    else -> FreeDesignExporter.StaticFormat.WEBP to "webp"
                }
                try {
                    val file = FreeDesignStore.newFile(this, "design", ext)
                    FreeDesignExporter.saveStatic(bmp, file, fmt)
                    lastSaved = file
                    Toast.makeText(this, "ذخیره شد", Toast.LENGTH_SHORT).show()
                    startActivity(FreeDesignStore.shareIntent(this, file))
                } catch (e: Exception) {
                    Toast.makeText(this, e.message ?: "ذخیره ناموفق بود", Toast.LENGTH_LONG).show()
                } finally {
                    bmp.recycle()
                }
            }
            .show()
    }

    private fun saveAnimated() {
        val formats = arrayOf("فیلم MP4", "گیف GIF", "استیکر متحرک (GIF ۵۱۲)", "WebP متحرک")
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
        val loading = progress("در حال ساخت فایل متحرک…")
        thread {
            try {
                val frames = captureFrames(12)
                if (frames.isEmpty()) throw IllegalStateException("فریمی ساخته نشد")
                val use = if (kind == FreeDesignExporter.AnimFormat.STICKER)
                    FreeDesignExporter.stickerFrames(frames) else frames
                val ext = when (kind) {
                    FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                    FreeDesignExporter.AnimFormat.WEBP -> "webp"
                    else -> "gif"
                }
                val prefix = if (kind == FreeDesignExporter.AnimFormat.STICKER) "sticker" else "anim"
                val file = FreeDesignStore.newFile(this, prefix, ext)
                if (kind == FreeDesignExporter.AnimFormat.GIF || kind == FreeDesignExporter.AnimFormat.STICKER) {
                    try {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, 12, file, kind)
                    } catch (_: Exception) {
                        FreeDesignExporter.saveAnimatedGif(use, 12, file)
                    }
                } else {
                    FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, 12, file, kind)
                }
                lastSaved = file
                frames.forEach { it.recycle() }
                if (use !== frames) use.forEach { it.recycle() }
                runOnUiThread {
                    loading.dismiss()
                    Toast.makeText(this, "ذخیره شد", Toast.LENGTH_SHORT).show()
                    startActivity(FreeDesignStore.shareIntent(this, file))
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading.dismiss()
                    Toast.makeText(this, e.message ?: "ساخت فایل ناموفق بود", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun captureFrames(fps: Int): List<Bitmap> {
        val w = canvas.width.coerceAtLeast(1)
        val h = canvas.height.coerceAtLeast(1)
        val maxW = 720
        val scale = if (w > maxW) maxW / w.toFloat() else 1f
        val rw = (w * scale).toInt().and(1.inv()).coerceAtLeast(2)
        val rh = (h * scale).toInt().and(1.inv()).coerceAtLeast(2)
        val duration = canvas.durationMs().coerceAtLeast(600L)
        val count = ((duration / playSpeed) / 1000f * fps).toInt().coerceIn(8, 96)
        val out = ArrayList<Bitmap>(count)
        for (i in 0 until count) {
            val t = if (count == 1) duration else (i * duration / (count - 1))
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            runOnUiThreadSync { canvas.renderAt(t, bmp) }
            out.add(bmp)
        }
        return out
    }

    private fun runOnUiThreadSync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val lock = Object()
        var done = false
        handler.post {
            try { block() } finally {
                synchronized(lock) { done = true; lock.notifyAll() }
            }
        }
        synchronized(lock) {
            while (!done) lock.wait()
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
            startActivity(FreeDesignStore.shareIntent(this, file))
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
