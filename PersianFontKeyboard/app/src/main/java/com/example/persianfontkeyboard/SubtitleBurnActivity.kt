package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * استودیوی زیرنویس Native اندروید.
 *
 * قابلیت‌ها: پیش‌نمایش ویدئو، Timeline، ورود SRT، افزودن/ویرایش/حذف خط،
 * افکت، کیفیت خروجی و Hardsub با FFmpeg. فونت همیشه از فونت انتخاب‌شده‌ی
 * خود اپ و از assets/fonts می‌آید؛ هیچ فونت Grok/Web در خروجی استفاده نمی‌شود.
 */
class SubtitleBurnActivity : AppCompatActivity() {
    private val subtitleLines = mutableListOf<SubtitleLine>()
    private lateinit var adapter: SubtitleLineAdapter
    private var videoUri: Uri? = null
    private var videoPath: String? = null
    private var videoDurationSeconds = 0.0
    private var fontFamilyName = "sans-serif"
    private var ffmpegSessionId: Long? = null
    private var selectedEffect = SubtitleEffect.NONE
    private var selectedQuality = "اصل"
    private var selectedFontFile: String? = null

    private lateinit var videoPreview: VideoView
    private lateinit var previewSubtitle: TextView
    private lateinit var timeline: SeekBar
    private val previewHandler = Handler(Looper.getMainLooper())

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadVideo(uri)
    }
    private val pickSrtLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importSrt(uri)
    }

    private val previewTicker = object : Runnable {
        override fun run() {
            if (::videoPreview.isInitialized && videoPreview.isPlaying) {
                val ms = videoPreview.currentPosition
                timeline.progress = ms
                updatePreviewSubtitle(ms / 1000.0)
            }
            previewHandler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_subtitle_burn)
        videoPreview = findViewById(R.id.videoPreview)
        previewSubtitle = findViewById(R.id.previewSubtitle)
        timeline = findViewById(R.id.subtitleTimeline)

        prepareSelectedFontForFfmpeg()
        configurePreview()

        findViewById<ImageButton>(R.id.btnBackSubtitle).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnPickVideo).setOnClickListener { pickVideoLauncher.launch("video/*") }
        findViewById<Button>(R.id.btnImportSrt).setOnClickListener { pickSrtLauncher.launch("text/*") }
        findViewById<Button>(R.id.btnAddLine).setOnClickListener { showLineDialog(null) }
        findViewById<Button>(R.id.btnStartBurn).setOnClickListener { startBurning() }
        findViewById<Button>(R.id.btnChooseFont).setOnClickListener {
            FontManager.showFontPickerDialog(this) { chosen ->
                selectedFontFile = chosen
                prepareSelectedFontForFfmpeg()
                updatePreviewTypeface()
                Toast.makeText(this, "فونت زیرنویس روی ${FontManager.displayName(chosen)} تنظیم شد", Toast.LENGTH_SHORT).show()
            }
        }

        adapter = SubtitleLineAdapter(
            onEdit = { index -> showLineDialog(index) },
            onDelete = { index ->
                subtitleLines.removeAt(index)
                adapter.submitList(subtitleLines.toList())
                updatePreviewSubtitle(videoPreview.currentPosition / 1000.0)
            }
        )
        findViewById<RecyclerView>(R.id.recyclerSubtitleLines).apply {
            layoutManager = LinearLayoutManager(this@SubtitleBurnActivity)
            adapter = this@SubtitleBurnActivity.adapter
        }
        setupEffectSpinner()
        setupQualitySpinner()
        previewHandler.post(previewTicker)
    }

    private fun configurePreview() {
        videoPreview.setOnPreparedListener { mp ->
            mp.isLooping = false
            timeline.max = mp.duration.coerceAtLeast(1)
            updatePreviewTypeface()
        }
        videoPreview.setOnCompletionListener { timeline.progress = timeline.max; updatePreviewSubtitle(videoDurationSeconds) }
        timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && ::videoPreview.isInitialized) {
                    videoPreview.seekTo(progress)
                    updatePreviewSubtitle(progress / 1000.0)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        findViewById<Button>(R.id.btnPlayPause).setOnClickListener {
            if (videoPreview.isPlaying) videoPreview.pause() else videoPreview.start()
        }
        updatePreviewTypeface()
    }

    private fun updatePreviewTypeface() {
        try {
            val file = selectedFontFile ?: FontManager.getSelectedFontFile(this)
            if (file != null) previewSubtitle.typeface = Typeface.createFromAsset(assets, "fonts/$file")
        } catch (_: Exception) { previewSubtitle.typeface = Typeface.DEFAULT }
    }

    private fun updatePreviewSubtitle(seconds: Double) {
        val cue = subtitleLines.firstOrNull { seconds >= it.startSeconds && seconds <= it.endSeconds }
        previewSubtitle.text = cue?.text ?: ""
    }

    private fun setupEffectSpinner() {
        val effects = SubtitleEffect.values()
        val spinner = findViewById<Spinner>(R.id.spinnerEffect)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, effects.map { it.displayName }).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { selectedEffect = effects[position] }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }

    private fun setupQualitySpinner() {
        val values = listOf("اصل", "480p", "720p", "1080p")
        val spinner = findViewById<Spinner>(R.id.spinnerQuality)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, values).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { selectedQuality = values[position] }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }

    private fun prepareSelectedFontForFfmpeg() {
        try {
            val fontFile = selectedFontFile ?: FontManager.getSelectedFontFile(this) ?: return
            selectedFontFile = fontFile
            val fontBytes = assets.open("fonts/$fontFile").use { it.readBytes() }
            val fontsDir = File(filesDir, "ffmpeg_fonts").apply { mkdirs() }
            File(fontsDir, fontFile).writeBytes(fontBytes)
            fontFamilyName = FontNameReader.readFamilyName(fontBytes) ?: fontFile.substringBeforeLast(".")
            findViewById<TextView>(R.id.selectedFontText)?.text = "فونت: ${FontManager.displayName(fontFile)} (فونت خود اپ)"
            updatePreviewTypeface()
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در آماده‌سازی فونت: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadVideo(uri: Uri) {
        videoUri = uri
        try {
            videoPath = copyVideoToLocalFile(uri)
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoPath)
            videoDurationSeconds = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            retriever.release()
            findViewById<TextView>(R.id.videoPathText).text = "فیلم: ${File(videoPath!!).name}"
            videoPreview.setVideoPath(videoPath)
            videoPreview.start()
        } catch (e: Exception) {
            Toast.makeText(this, "بارگذاری فیلم ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun copyVideoToLocalFile(uri: Uri): String {
        val inputDir = File(cacheDir, "input_videos").apply { mkdirs() }
        val destFile = File(inputDir, "input_${System.currentTimeMillis()}.mp4")
        contentResolver.openInputStream(uri)?.use { input -> destFile.outputStream().use { output -> input.copyTo(output) } }
        return destFile.absolutePath
    }

    private fun importSrt(uri: Uri) {
        try {
            val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val parsed = SrtSubtitleParser.parse(content)
            if (parsed.isEmpty()) {
                Toast.makeText(this, "فایل SRT قابل خواندن نیست", Toast.LENGTH_LONG).show()
                return
            }
            subtitleLines.clear()
            subtitleLines.addAll(parsed)
            adapter.submitList(subtitleLines.toList())
            updatePreviewSubtitle(videoPreview.currentPosition / 1000.0)
            Toast.makeText(this, "${parsed.size} خط زیرنویس وارد شد", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در ورود SRT: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showLineDialog(editIndex: Int?) {
        val view = layoutInflater.inflate(R.layout.dialog_subtitle_line, null)
        val editText = view.findViewById<EditText>(R.id.editSubtitleText)
        val editStart = view.findViewById<EditText>(R.id.editStartTime)
        val editEnd = view.findViewById<EditText>(R.id.editEndTime)
        val customKeyboard = view.findViewById<CustomKeyboardView>(R.id.subtitleKeyboard)

        editText.showSoftInputOnFocus = false
        editText.typeface = currentAppTypeface()
        customKeyboard.setFontTypeface(currentAppTypeface())
        loadKeyboardForFont(customKeyboard, editText)

        if (editIndex != null) {
            val line = subtitleLines[editIndex]
            editText.setText(line.text)
            editStart.setText(AssSubtitleBuilder.formatForDisplay(line.startSeconds))
            editEnd.setText(AssSubtitleBuilder.formatForDisplay(line.endSeconds))
        }

        AlertDialog.Builder(this)
            .setTitle(if (editIndex != null) "ویرایش خط زیرنویس" else "خط زیرنویس جدید")
            .setView(view)
            .setPositiveButton("ذخیره") { _, _ ->
                val text = editText.text.toString().trim()
                val start = AssSubtitleBuilder.parseTimeInput(editStart.text.toString())
                val end = AssSubtitleBuilder.parseTimeInput(editEnd.text.toString())
                if (text.isEmpty() || start == null || end == null || end <= start) {
                    Toast.makeText(this, "متن و زمان‌های معتبر وارد کنید", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (editIndex != null) subtitleLines[editIndex] = SubtitleLine(text, start, end)
                else subtitleLines.add(SubtitleLine(text, start, end))
                subtitleLines.sortBy { it.startSeconds }
                adapter.submitList(subtitleLines.toList())
                updatePreviewSubtitle(videoPreview.currentPosition / 1000.0)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun currentAppTypeface(): Typeface {
        return try {
            val file = FontManager.getSelectedFontFile(this)
            if (file != null) Typeface.createFromAsset(assets, "fonts/$file") else Typeface.DEFAULT
        } catch (_: Exception) { Typeface.DEFAULT }
    }

    private fun loadKeyboardForFont(keyboard: CustomKeyboardView, target: EditText) {
        val file = FontManager.getSelectedFontFile(this) ?: return
        Thread {
            val scripts = try {
                val bytes = assets.open("fonts/$file").use { it.readBytes() }
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) { emptyList() }
            Handler(Looper.getMainLooper()).post {
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) {
                        val start = target.selectionStart.coerceAtLeast(0)
                        val end = target.selectionEnd.coerceAtLeast(0)
                        target.text.replace(minOf(start, end), maxOf(start, end), text)
                        target.setSelection((minOf(start, end) + text.length).coerceAtMost(target.length()))
                    }
                    override fun onBackspace() {
                        val start = target.selectionStart
                        val end = target.selectionEnd
                        if (start != end) target.text.delete(minOf(start, end), maxOf(start, end))
                        else if (start > 0) target.text.delete(start - 1, start)
                    }
                    override fun onEnter() { target.text.insert(target.selectionStart.coerceAtLeast(0), "\n") }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {}
                }
            }
        }.start()
    }

    private fun startBurning() {
        val inputPath = videoPath
        if (inputPath == null) { Toast.makeText(this, "ابتدا یک فیلم انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        if (subtitleLines.isEmpty()) { Toast.makeText(this, "حداقل یک خط زیرنویس اضافه کنید", Toast.LENGTH_SHORT).show(); return }
        try {
            val assContent = AssSubtitleBuilder.build(subtitleLines, fontFamilyName, selectedEffect)
            val assFile = File(cacheDir, "subtitle_${System.currentTimeMillis()}.ass")
            AssSubtitleBuilder.writeToFile(assContent, assFile)
            val outputFile = timestampedFile("video_subtitled", "mp4")
            val fontsDir = File(filesDir, "ffmpeg_fonts")
            FFmpegKitConfig.setFontDirectoryList(this, listOf(fontsDir.absolutePath, "/system/fonts"), emptyMap())

            val videoFilter = buildVideoFilter(assFile, fontsDir)
            val command = "-y -i \"$inputPath\" -vf \"$videoFilter\" -c:v mpeg4 -q:v 3 -c:a copy \"${outputFile.absolutePath}\""
            setProcessingUiState(true)
            val session = FFmpegKit.executeAsync(command, { completedSession ->
                runOnUiThread {
                    setProcessingUiState(false)
                    if (ReturnCode.isSuccess(completedSession.returnCode)) {
                        Toast.makeText(this, "زیرنویس با موفقیت روی فیلم چسبانده شد", Toast.LENGTH_LONG).show()
                        shareVideo(outputFile)
                    } else if (ReturnCode.isCancel(completedSession.returnCode)) Toast.makeText(this, "پردازش لغو شد", Toast.LENGTH_SHORT).show()
                    else Toast.makeText(this, "پردازش ناموفق بود. لاگ FFmpeg را بررسی کنید", Toast.LENGTH_LONG).show()
                }
            }, { }, { statistics: Statistics ->
                if (videoDurationSeconds > 0) {
                    val processedSeconds = statistics.time / 1000.0
                    val percent = ((processedSeconds / videoDurationSeconds) * 100).toInt().coerceIn(0, 100)
                    runOnUiThread {
                        findViewById<ProgressBar>(R.id.burnProgressBar).progress = percent
                        findViewById<TextView>(R.id.burnStatusText).text = "در حال پردازش... $percent٪"
                    }
                }
            })
            ffmpegSessionId = session.sessionId
        } catch (e: Exception) { setProcessingUiState(false); Toast.makeText(this, "خطا: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun buildVideoFilter(assFile: File, fontsDir: File): String {
        val ass = "ass=${escapeForFilterPath(assFile.absolutePath)}:fontsdir=${escapeForFilterPath(fontsDir.absolutePath)}"
        return when (selectedQuality) {
            "480p" -> "$ass,scale=w=854:h=480:force_original_aspect_ratio=decrease,pad=854:480:(ow-iw)/2:(oh-ih)/2"
            "720p" -> "$ass,scale=w=1280:h=720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2"
            "1080p" -> "$ass,scale=w=1920:h=1080:force_original_aspect_ratio=decrease,pad=1920:1080:(ow-iw)/2:(oh-ih)/2"
            else -> ass
        }
    }

    private fun escapeForFilterPath(path: String): String = path.replace("\\", "\\\\").replace(":", "\\:")

    private fun setProcessingUiState(processing: Boolean) {
        findViewById<ProgressBar>(R.id.burnProgressBar).visibility = if (processing) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.burnStatusText).apply { visibility = if (processing) View.VISIBLE else View.GONE; text = "در حال پردازش... 0٪" }
        findViewById<Button>(R.id.btnStartBurn).isEnabled = !processing
        findViewById<Button>(R.id.btnPickVideo).isEnabled = !processing
        findViewById<Button>(R.id.btnImportSrt).isEnabled = !processing
        findViewById<Button>(R.id.btnAddLine).isEnabled = !processing
    }

    private fun shareVideo(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فیلم"))
    }

    private fun timestampedFile(prefix: String, ext: String): File {
        val dir = getExternalFilesDir(null) ?: filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "${prefix}_${stamp}.${ext}")
    }

    override fun onDestroy() {
        previewHandler.removeCallbacks(previewTicker)
        ffmpegSessionId?.let { FFmpegKit.cancel(it) }
        super.onDestroy()
    }
}
