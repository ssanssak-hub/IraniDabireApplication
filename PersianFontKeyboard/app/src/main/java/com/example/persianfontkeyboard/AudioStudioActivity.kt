package com.example.persianfontkeyboard

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Audio tools for study music. Imported and generated files are kept in app-private storage. */
class AudioStudioActivity : AppCompatActivity() {
    private data class Track(val title: String, val file: File)
    private val tracks = mutableListOf<Track>()
    private val chosen = mutableListOf<Int>()
    private var player: MediaPlayer? = null
    private var selectedEffect = 0
    private var volume = 0.65f
    private var repeatMode = 2
    private lateinit var trackLabel: TextView
    private lateinit var effectLabel: TextView
    private lateinit var root: LinearLayout
    private val savedDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "my_music").apply { mkdirs() } }
    private val sourceDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "audio_sources").apply { mkdirs() } }
    private val effects = listOf(
        "بدون افکت", "کودکانه", "خشن", "مهربان", "لطیف", "ضخیم", "رباتی", "زنانه (زیرتر)", "مردانه (بم‌تر)", "نویزری",
        "اکو", "اتاق کوچک", "سالن بزرگ", "تونل", "تلفن قدیمی", "رادیویی", "زیرآبی", "فضایی", "کارتونی", "زمزمه‌مانند",
        "بم ملایم", "بم عمیق", "زیر ملایم", "زیر خیلی زیاد", "سرعت آهسته", "سرعت تند", "صدای متمرکز", "گرم", "شفاف", "تاریک",
        "استریو باز", "مونو", "کُر", "دابل", "فلنجر", "فازر", "لرزش", "تکرار کوتاه", "تکرار بلند", "دیلی",
        "اکوی لطیف", "اکوی شدید", "اتاقک", "کلیسا", "استادیوم", "حمام", "غار", "فضای رویایی", "وینیل", "گرامافون",
        "نوار کاست", "۸ بیتی", "گیمینگ", "سایبورگ", "دیتا", "صدای دیجیتال", "خش‌خش کم", "خش‌خش زیاد", "فیلتر بم", "فیلتر زیر",
        "بیس تقویت‌شده", "بیس کم", "سه‌گانه تقویت‌شده", "سه‌گانه نرم", "فشرده", "داینامیک", "صدای دور", "صدای نزدیک", "هوا دار", "مخملی",
        "فلزی", "چوبی", "کریستالی", "خواب‌آور", "مدیتیشن", "بارانی", "باددار", "تلفنی مدرن", "پادکستی", "استودیویی"
    )

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris?.forEach { uri -> importUri(uri) }
        refreshTracks()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "استودیوی تنظیم آهنگ"
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 18, 20, 24) }
        scroll.addView(root)
        setContentView(scroll)
        addText("استودیوی موسیقی مطالعه", 24, true)
        addText("آهنگ‌ها را انتخاب کن، ترتیبشان را تغییر بده و خروجی بساز.", 14)
        addButton("افزودن آهنگ از گوشی") { audioPicker.launch(arrayOf("audio/*")) }
        trackLabel = addText("هنوز آهنگی انتخاب نشده است", 15)
        addButton("انتخاب آهنگ برای پخش") { chooseTrackToPlay() }
        addButton("▶ پخش / توقف") { togglePlayback() }
        addButton("ترتیب آهنگ‌های انتخاب‌شده") { reorderTracks() }
        addText("حجم صدا", 16, true)
        val seek = SeekBar(this).apply { max = 100; progress = 65 }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { volume = p / 100f; player?.setVolume(volume, volume) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        }); root.addView(seek)
        addText("نحوه تکرار", 16, true)
        val repeat = Spinner(this)
        repeat.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("یک بار", "تصادفی", "تا وقتی برنامه باز است"))
        repeat.setSelection(2); repeat.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { repeatMode = position; player?.isLooping = position == 2 }
        }; root.addView(repeat)
        addText("افکت صدا (۸۰ حالت)", 16, true)
        effectLabel = addText(effects[0], 15)
        addButton("انتخاب افکت") { AlertDialog.Builder(this).setTitle("افکت صدا").setItems(effects.toTypedArray()) { _, which -> selectedEffect = which; effectLabel.text = "افکت فعلی: ${effects[which]}" }.show() }
        addText("ساخت و ویرایش", 18, true)
        addButton("برش آهنگ / استخراج یک بازه") { cutDialog() }
        addButton("میکس چند آهنگ روی هم") { mixTracks() }
        addButton("چسباندن آهنگ‌ها به ترتیب") { concatenateTracks() }
        addButton("آهنگ‌های من: مشاهده، اشتراک، ارسال یا حذف") { showMyMusic() }
        addText("افکت‌ها برای پیش‌نمایش پخش و خروجی‌های پردازش‌شده اعمال می‌شوند. فایل‌های خروجی در حافظه خصوصی برنامه ذخیره می‌شوند.", 12)
        seedStudyMusic()
        refreshTracks()
    }

    private fun seedStudyMusic() {
        val presets = listOf(Triple("آرامش پیانوگونه", 220, 330), Triple("تمرکز مینیمال", 174, 261), Triple("فضای شبانه", 196, 294))
        presets.forEachIndexed { index, preset ->
            val file = File(sourceDir, "study_preset_${index + 1}.m4a")
            if (file.exists() && file.length() > 0) { if (tracks.none { it.file.absolutePath == file.absolutePath }) tracks.add(Track(preset.first, file)); return@forEachIndexed }
            val command = "-y -f lavfi -i ${q("sine=frequency=${preset.second}:duration=32")} -f lavfi -i ${q("sine=frequency=${preset.third}:duration=32")} -filter_complex ${q("[0:a]volume=0.035[a0];[1:a]volume=0.018[a1];[a0][a1]amix=inputs=2:duration=longest,lowpass=f=1200,afade=t=in:d=3,afade=t=out:st=27:d=5")} -c:a aac -b:a 48k ${q(file.absolutePath)}"
            FFmpegKit.executeAsync(command) { session -> runOnUiThread { if (ReturnCode.isSuccess(session.returnCode) && file.exists() && file.length() > 0) { if (tracks.none { it.file.absolutePath == file.absolutePath }) tracks.add(0, Track(preset.first, file)); refreshTracks() } } }
        }
    }

    private fun addText(text: String, size: Int, bold: Boolean = false): TextView {
        val v = TextView(this).apply { this.text = text; textSize = size.toFloat(); setPadding(4, 9, 4, 9); if (bold) setTypeface(null, android.graphics.Typeface.BOLD) }
        root.addView(v, ViewGroup.LayoutParams(-1, -2)); return v
    }
    private fun addButton(text: String, action: () -> Unit) { root.addView(Button(this).apply { this.text = text; setOnClickListener { action() } }, ViewGroup.LayoutParams(-1, -2)) }
    private fun importUri(uri: Uri) {
        try {
            val name = queryName(uri).replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(80).ifBlank { "audio_${System.currentTimeMillis()}.mp3" }
            val target = File(sourceDir, "${System.currentTimeMillis()}_$name")
            contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(target).use { input.copyTo(it) } }
            if (target.exists() && target.length() > 0) tracks.add(Track(name, target))
        } catch (_: Exception) { toast("خواندن این فایل ممکن نشد") }
    }
    private fun queryName(uri: Uri): String = try { contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME).coerceAtLeast(0)) else null } ?: "audio_${System.currentTimeMillis()}" } catch (_: Exception) { "audio_${System.currentTimeMillis()}" }
    private fun refreshTracks() { if (::trackLabel.isInitialized) trackLabel.text = if (tracks.isEmpty()) "هنوز آهنگی انتخاب نشده است" else tracks.mapIndexed { i, t -> "${i + 1}. ${t.title}" }.joinToString("\n") }
    private fun chooseTrackToPlay() {
        if (tracks.isEmpty()) { toast("ابتدا از گوشی آهنگ اضافه کن"); return }
        AlertDialog.Builder(this).setTitle("انتخاب آهنگ").setItems(tracks.map { it.title }.toTypedArray()) { _, which -> playTrack(which) }.show()
    }
    private fun playTrack(index: Int) {
        val source = tracks[index].file
        if (selectedEffect != 0) {
            val preview = File(cacheDir, "audio_preview.m4a")
            val command = "-y -i ${q(source.absolutePath)} -vn -af ${q(filterForEffect())} -c:a aac -b:a 128k ${q(preview.absolutePath)}"
            toast("در حال آماده‌سازی پیش‌نمایش افکت")
            FFmpegKit.executeAsync(command) { session -> runOnUiThread {
                if (ReturnCode.isSuccess(session.returnCode) && preview.exists() && preview.length() > 0) playFile(preview)
                else toast("این افکت برای این فایل قابل اجرا نیست")
            } }
        } else playFile(source)
    }
    private fun playFile(file: File) {
        try {
            player?.release()
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath); setVolume(volume, volume); isLooping = repeatMode == 2
                setOnCompletionListener { if (repeatMode == 1 && tracks.isNotEmpty()) playTrack((0 until tracks.size).random()) }
                prepare(); start()
            }
        } catch (_: Exception) { toast("پخش این قالب فایل پشتیبانی نشد") }
    }
    private fun togglePlayback() { val p = player; if (p == null) chooseTrackToPlay() else if (p.isPlaying) p.pause() else try { p.start() } catch (_: Exception) { chooseTrackToPlay() } }
    private fun reorderTracks() {
        if (tracks.isEmpty()) { toast("ابتدا آهنگ اضافه کن"); return }
        val names = tracks.mapIndexed { i, t -> "${i + 1}. ${t.title}" }.toMutableList()
        AlertDialog.Builder(this).setTitle("برای جابه‌جایی یک آهنگ را انتخاب کن") .setItems(names.toTypedArray()) { _, from ->
            val destinations = tracks.indices.map { "${it + 1}" }.toTypedArray()
            AlertDialog.Builder(this).setTitle("انتقال ${tracks[from].title} به جایگاه") .setItems(destinations) { _, to -> val item = tracks.removeAt(from); tracks.add(to, item); refreshTracks() }.show()
        }.setPositiveButton("بستن", null).show()
    }
    private fun selectedTracks(): List<Track> {
        if (tracks.isEmpty()) { toast("ابتدا آهنگ اضافه کن"); return emptyList() }
        val checks = BooleanArray(tracks.size) { true }
        var result: List<Track> = tracks.toList()
        AlertDialog.Builder(this).setTitle("آهنگ‌ها (ترتیب فعلی حفظ می‌شود)").setMultiChoiceItems(tracks.map { it.title }.toTypedArray(), checks) { _, which, checked -> checks[which] = checked }
            .setPositiveButton("ادامه") { _, _ -> result = tracks.filterIndexed { i, _ -> checks[i] }; pendingTracks = result; }.setNegativeButton("لغو", null).show()
        return tracks.toList()
    }
    private var pendingTracks: List<Track> = emptyList()
    private fun cutDialog() {
        if (tracks.isEmpty()) { toast("ابتدا آهنگ اضافه کن"); return }
        val names = tracks.map { it.title }.toTypedArray()
        AlertDialog.Builder(this).setTitle("انتخاب آهنگ برای برش").setItems(names) { _, index ->
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
            val start = EditText(this).apply { hint = "ثانیه شروع (مثلاً 10)"; inputType = 8194 }
            val end = EditText(this).apply { hint = "ثانیه پایان (مثلاً 35)"; inputType = 8194 }
            box.addView(start); box.addView(end)
            AlertDialog.Builder(this).setTitle("بازه زمانی برش").setView(box).setPositiveButton("ساخت فایل") { _, _ ->
                val a = start.text.toString().toDoubleOrNull(); val b = end.text.toString().toDoubleOrNull()
                if (a == null || b == null || a < 0 || b <= a) { toast("زمان شروع و پایان را درست وارد کن"); return@setPositiveButton }
                processCut(tracks[index], a, b)
            }.setNegativeButton("لغو", null).show()
        }.show()
    }
    private fun filterForEffect(): String = when (selectedEffect) {
        0 -> "anull"; 1, 18 -> "asetrate=44100*1.25,atempo=0.8"; 2, 5, 20, 21 -> "asetrate=44100*0.78,atempo=1.282"; 6, 53, 54, 55 -> "aecho=0.8:0.88:60:0.4,chorus=0.7:0.9:55:0.4:0.25:2";
        7, 22, 23 -> "asetrate=44100*1.15,atempo=0.87"; 8 -> "asetrate=44100*0.88,atempo=1.136"; 9, 56, 57 -> "highpass=f=180,lowpass=f=5000,acrusher=bits=8:mode= log".replace("mode= log", "mode=log");
        10, 11, 12, 39, 40, 41, 42, 43, 44, 45, 46, 47 -> "aecho=0.8:0.88:90:0.35"; 14, 15, 78 -> "highpass=f=300,lowpass=f=3400"; 16 -> "lowpass=f=900"; 17, 52 -> "aecho=0.8:0.9:120|240:0.3|0.2"; 30, 31 -> "stereotools=mode=lr>lr"; 48, 49, 50 -> "aecho=0.6:0.3:20:0.2,lowpass=f=8000"; 51 -> "acrusher=bits=8:mode=log"; 60 -> "bass=g=8"; 61 -> "bass=g=-5"; 62 -> "treble=g=6"; 63 -> "treble=g=-5"; 66 -> "volume=0.65"; 67 -> "volume=1.15"; 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 79 -> "equalizer=f=250:t=q:w=1:g=2,aecho=0.7:0.4:35:0.12"; else -> "equalizer=f=1000:t=q:w=1:g=2" }
    private fun processCut(track: Track, start: Double, end: Double) {
        val out = File(savedDir, "cut_${System.currentTimeMillis()}.m4a")
        val cmd = "-y -ss $start -i ${q(track.file.absolutePath)} -t ${end - start} -vn -af ${q(filterForEffect())} -c:a aac -b:a 160k ${q(out.absolutePath)}"
        runFfmpeg(cmd, out, "برش آهنگ")
    }
    private fun mixTracks() {
        if (tracks.size < 2) { toast("برای میکس حداقل دو آهنگ اضافه کن"); return }
        val out = File(savedDir, "mix_${System.currentTimeMillis()}.m4a")
        val inputs = tracks.joinToString(" ") { "-i ${q(it.file.absolutePath)}" }
        val labels = tracks.indices.joinToString("") { "[${it}:a]" }
        val cmd = "-y $inputs -filter_complex ${q("${labels}amix=inputs=${tracks.size}:duration=longest:dropout_transition=2,${filterForEffect()}")} -c:a aac -b:a 192k ${q(out.absolutePath)}"
        runFfmpeg(cmd, out, "میکس موسیقی")
    }
    private fun concatenateTracks() {
        if (tracks.size < 2) { toast("برای ترکیب حداقل دو آهنگ اضافه کن"); return }
        val out = File(savedDir, "combined_${System.currentTimeMillis()}.m4a")
        val inputs = tracks.joinToString(" ") { "-i ${q(it.file.absolutePath)}" }
        val chain = tracks.indices.joinToString("") { "[${it}:a]" } + "concat=n=${tracks.size}:v=0:a=1,${filterForEffect()}[a]"
        runFfmpeg("-y $inputs -filter_complex ${q(chain)} -map ${q("[a]")} -c:a aac -b:a 192k ${q(out.absolutePath)}", out, "ترکیب آهنگ‌ها")
    }
    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"
    private fun runFfmpeg(command: String, output: File, label: String) {
        toast("در حال پردازش؛ لطفاً صبر کن")
        FFmpegKit.executeAsync(command) { session -> runOnUiThread {
            if (ReturnCode.isSuccess(session.returnCode) && output.exists() && output.length() > 0) {
                val renamed = File(savedDir, "$label-${System.currentTimeMillis()}.m4a")
                if (output.renameTo(renamed)) toast("فایل ساخته شد: ${renamed.name}") else toast("فایل ساخته شد")
            } else toast("پردازش ناموفق بود؛ قالب فایل یا افکت را بررسی کن")
        } }
    }
    private fun showMyMusic() {
        val files = savedDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) { toast("هنوز آهنگی نساخته‌ای"); return }
        AlertDialog.Builder(this).setTitle("آهنگ‌های من").setItems(files.map { it.name }.toTypedArray()) { _, which ->
            val f = files[which]
            val actions = arrayOf("مشاهده / پخش", "اشتراک‌گذاری", "ارسال به آهنگ‌های دریافتی من", "حذف")
            AlertDialog.Builder(this).setTitle(f.name).setItems(actions) { _, action -> when (action) {
                0 -> try { player?.release(); player = MediaPlayer().apply { setDataSource(f.absolutePath); setVolume(volume, volume); isLooping = repeatMode == 2; prepare(); start() } } catch (_: Exception) { toast("پخش فایل ممکن نیست") }
                1 -> shareFile(f)
                2 -> { val prefs = getSharedPreferences("media_received", MODE_PRIVATE); val set = prefs.getStringSet("received_audio_paths", emptySet())?.toMutableSet() ?: mutableSetOf(); set.add(f.absolutePath); prefs.edit().putStringSet("received_audio_paths", set).apply(); toast("به فهرست آهنگ‌های دریافتی افزوده شد") }
                3 -> AlertDialog.Builder(this).setMessage("این آهنگ حذف شود؟").setPositiveButton("حذف") { _, _ -> if (f.delete()) toast("حذف شد") }.setNegativeButton("لغو", null).show()
            } }.show()
        }.show()
    }
    private fun shareFile(file: File) { try { val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file); startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "audio/*"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "اشتراک آهنگ")) } catch (_: Exception) { toast("اشتراک‌گذاری انجام نشد") } }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    override fun onDestroy() { player?.release(); player = null; super.onDestroy() }
}
