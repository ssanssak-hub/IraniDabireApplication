package com.example.persianfontkeyboard

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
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
 * زیرنویس با فونت انتخابی کاربر، مستقیماً روی فریم‌های ویدیو چسبانده می‌شود
 * (Hardsub) — یعنی برخلاف زیرنویس نرم (srt/ass جدا)، روی هر پخش‌کننده‌ای با
 * همان شکل دقیق فونت دیده می‌شود، چون دیگر بخشی از خود تصویر ویدیوست.
 *
 * این کار از طریق FFmpeg (فیلتر ass که با کتابخانه‌ی libass کار می‌کند) انجام
 * می‌شود؛ ویدیوی خروجی باید کامل رمزگشایی/رمزگذاری شود، پس روی فیلم‌های طولانی
 * ممکن است چند دقیقه طول بکشد.
 */
class SubtitleBurnActivity : AppCompatActivity() {

    private val subtitleLines = mutableListOf<SubtitleLine>()
    private lateinit var adapter: SubtitleLineAdapter

    private var videoUri: Uri? = null
    private var videoPath: String? = null
    private var videoDurationSeconds: Double = 0.0
    private var fontFamilyName: String = "sans-serif"
    private var ffmpegSessionId: Long? = null
    private var selectedEffect: SubtitleEffect = SubtitleEffect.NONE

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadVideo(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_subtitle_burn)

        prepareSelectedFontForFfmpeg()

        findViewById<ImageButton>(R.id.btnBackSubtitle).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnPickVideo).setOnClickListener { pickVideoLauncher.launch("video/*") }

        adapter = SubtitleLineAdapter(
            onEdit = { index -> showLineDialog(index) },
            onDelete = { index ->
                subtitleLines.removeAt(index)
                adapter.submitList(subtitleLines.toList())
            }
        )
        findViewById<RecyclerView>(R.id.recyclerSubtitleLines).apply {
            layoutManager = LinearLayoutManager(this@SubtitleBurnActivity)
            adapter = this@SubtitleBurnActivity.adapter
        }

        findViewById<Button>(R.id.btnAddLine).setOnClickListener { showLineDialog(null) }
        findViewById<Button>(R.id.btnStartBurn).setOnClickListener { startBurning() }

        setupEffectSpinner()
    }

    private fun setupEffectSpinner() {
        val effects = SubtitleEffect.values()
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, effects.map { it.displayName })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)

        findViewById<Spinner>(R.id.spinnerEffect).apply {
            this.adapter = adapter
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedEffect = effects[position]
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
        }
    }

    /**
     * فونت انتخابی از assets در یک فایل واقعی روی حافظه کپی می‌شود (چون FFmpeg
     * برخلاف اپلیکیشن اندروید، نمی‌تواند مستقیم از AssetManager بخواند)، و نام
     * خانواده‌ی واقعی‌اش برای تطبیق دقیق در فایل .ass استخراج می‌شود.
     */
    private fun prepareSelectedFontForFfmpeg() {
        try {
            val fontFile = FontManager.getSelectedFontFile(this) ?: return
            val fontBytes = assets.open("fonts/$fontFile").use { it.readBytes() }

            val fontsDir = File(filesDir, "ffmpeg_fonts").apply { mkdirs() }
            val destFile = File(fontsDir, fontFile)
            destFile.writeBytes(fontBytes)

            fontFamilyName = FontNameReader.readFamilyName(fontBytes)
                ?: fontFile.substringBeforeLast(".")
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در آماده‌سازی فونت: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadVideo(uri: Uri) {
        videoUri = uri
        try {
            val resolvedPath = copyVideoToLocalFile(uri)
            videoPath = resolvedPath

            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(resolvedPath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            videoDurationSeconds = durationMs / 1000.0
            retriever.release()

            findViewById<TextView>(R.id.videoPathText).text = "فیلم انتخاب‌شده: ${File(resolvedPath).name}"
        } catch (e: Exception) {
            Toast.makeText(this, "بارگذاری فیلم ناموفق بود: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** FFmpeg به یک مسیر فایل واقعی نیاز دارد، نه یک content:// Uri */
    private fun copyVideoToLocalFile(uri: Uri): String {
        val inputDir = File(cacheDir, "input_videos").apply { mkdirs() }
        val destFile = File(inputDir, "input_${System.currentTimeMillis()}.mp4")
        contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output -> input.copyTo(output) }
        }
        return destFile.absolutePath
    }

    private fun showLineDialog(editIndex: Int?) {
        val view = layoutInflater.inflate(R.layout.dialog_subtitle_line, null)
        val editText = view.findViewById<EditText>(R.id.editSubtitleText)
        val editStart = view.findViewById<EditText>(R.id.editStartTime)
        val editEnd = view.findViewById<EditText>(R.id.editEndTime)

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
                    Toast.makeText(this, "متن و زمان‌های معتبر (پایان بزرگ‌تر از شروع) وارد کنید", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (editIndex != null) {
                    subtitleLines[editIndex] = SubtitleLine(text, start, end)
                } else {
                    subtitleLines.add(SubtitleLine(text, start, end))
                }
                adapter.submitList(subtitleLines.toList())
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun startBurning() {
        val inputPath = videoPath
        if (inputPath == null) {
            Toast.makeText(this, "ابتدا یک فیلم انتخاب کنید", Toast.LENGTH_SHORT).show()
            return
        }
        if (subtitleLines.isEmpty()) {
            Toast.makeText(this, "حداقل یک خط زیرنویس اضافه کنید", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val assContent = AssSubtitleBuilder.build(subtitleLines, fontFamilyName, selectedEffect)
            val assFile = File(cacheDir, "subtitle_${System.currentTimeMillis()}.ass")
            AssSubtitleBuilder.writeToFile(assContent, assFile)

            val outputFile = timestampedFile("video_subtitled", "mp4")
            val fontsDir = File(filesDir, "ffmpeg_fonts")

            // اندروید فونت‌کانفیگ پیش‌فرض ندارد؛ بدون این خط، FFmpeg نمی‌تواند
            // فونت انتخابی را برای زیرنویس پیدا کند (طبق مستندات کتابخانه).
            FFmpegKitConfig.setFontDirectoryList(
                this,
                listOf(fontsDir.absolutePath, "/system/fonts"),
                emptyMap()
            )

            // فیلتر ass زیرنویس را می‌چسباند. صدا بدون تغییر کپی می‌شود (copy) تا سریع‌تر انجام شود.
            val command = "-y -i \"$inputPath\" " +
                "-vf \"ass=${escapeForFilterPath(assFile.absolutePath)}:fontsdir=${escapeForFilterPath(fontsDir.absolutePath)}\" " +
                "-c:v mpeg4 -q:v 3 -c:a copy \"${outputFile.absolutePath}\""

            setProcessingUiState(true)

            val session = FFmpegKit.executeAsync(
                command,
                { completedSession ->
                    runOnUiThread {
                        setProcessingUiState(false)
                        if (ReturnCode.isSuccess(completedSession.returnCode)) {
                            Toast.makeText(this, "زیرنویس با موفقیت روی فیلم چسبانده شد", Toast.LENGTH_LONG).show()
                            shareVideo(outputFile)
                        } else if (ReturnCode.isCancel(completedSession.returnCode)) {
                            Toast.makeText(this, "پردازش لغو شد", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "پردازش ناموفق بود. جزئیات در لاگ FFmpeg", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                { /* لاگ خطوط FFmpeg؛ فعلاً نیازی به نمایششان نیست */ },
                { statistics: Statistics ->
                    if (videoDurationSeconds > 0) {
                        val processedSeconds = statistics.time / 1000.0
                        val percent = ((processedSeconds / videoDurationSeconds) * 100).toInt().coerceIn(0, 100)
                        runOnUiThread {
                            findViewById<ProgressBar>(R.id.burnProgressBar).progress = percent
                            findViewById<TextView>(R.id.burnStatusText).text = "در حال پردازش... $percent٪"
                        }
                    }
                }
            )
            ffmpegSessionId = session.sessionId
        } catch (e: Exception) {
            setProcessingUiState(false)
            Toast.makeText(this, "خطا: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun escapeForFilterPath(path: String): String {
        // FFmpeg filtergraph نیاز دارد ':' و '\' داخل مسیر escape شوند
        return path.replace("\\", "\\\\").replace(":", "\\:")
    }

    private fun setProcessingUiState(processing: Boolean) {
        findViewById<ProgressBar>(R.id.burnProgressBar).visibility = if (processing) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.burnStatusText).apply {
            visibility = if (processing) View.VISIBLE else View.GONE
            text = "در حال پردازش... 0٪"
        }
        findViewById<Button>(R.id.btnStartBurn).isEnabled = !processing
        findViewById<Button>(R.id.btnPickVideo).isEnabled = !processing
        findViewById<Button>(R.id.btnAddLine).isEnabled = !processing
    }

    private fun shareVideo(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فیلم"))
    }

    private fun timestampedFile(prefix: String, ext: String): File {
        val dir = getExternalFilesDir(null) ?: filesDir
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "${prefix}_${stamp}.${ext}")
    }

    override fun onDestroy() {
        super.onDestroy()
        ffmpegSessionId?.let { FFmpegKit.cancel(it) }
    }
}
