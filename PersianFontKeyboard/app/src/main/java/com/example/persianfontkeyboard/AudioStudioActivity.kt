package com.example.persianfontkeyboard

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * استودیوی تنظیم آهنگ.
 *
 *  - کتابخانه: موسیقی‌های بی‌کلام پیش‌فرض (ساخته‌شده بدون FFmpeg) + آهنگ‌های واردشده (ماندگار).
 *  - پخش‌کنندهٔ کامل: پخش/توقف، قبلی/بعدی، نوار زمان، سرعت، حالت‌های تکرار، تایمر خواب.
 *  - ۵۰ افکت متفاوت با پیش‌نمایش زنده + بیس، ویرایزر و ریورب دستی.
 *  - ابزارها (با FFmpeg): برش با محو، میکس با تنظیم بلندی هر آهنگ، چسباندن با کراس‌فید،
 *    تکرار، سرعت و گام، بلندی و نرمال‌سازی، معکوس، اعمال افکت؛ خروجی m4a / mp3 / wav.
 */
class AudioStudioActivity : AppCompatActivity() {

    private class Track(val file: File, var title: String, val builtin: Boolean, var durationMs: Long)

    companion object {
        @Volatile private var generating = false
        private const val PREFS = "audio_studio"
        private const val KEY_ORDER = "order"
        private const val KEY_FORMAT = "format"
    }

    private val ui = Handler(Looper.getMainLooper())
    private val tracks = ArrayList<Track>()
    private val checked = HashSet<String>()

    private var player: MediaPlayer? = null
    private var prepared = false
    private var paramsDirty = false
    private var currentIndex = -1
    private var fx: AudioFx = AudioFxLibrary.none
    private var manualBass = 0
    private var manualVirt = 0
    private var manualReverb = -1
    private var volume = 0.7f
    private var userSpeed = 1f
    private var repeatMode = 2 // 0 یک بار، 1 تکرار یک آهنگ، 2 تکرار همه، 3 تصادفی
    private var sleepRunnable: Runnable? = null

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverbFx: PresetReverb? = null

    private var runningSession: Long? = null

    private lateinit var root: LinearLayout
    private lateinit var libraryBox: LinearLayout
    private lateinit var nowTitle: TextView
    private lateinit var timeLabel: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var playButton: Button
    private lateinit var effectLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var sleepLabel: TextView
    private lateinit var bassSeek: SeekBar
    private lateinit var virtSeek: SeekBar
    private lateinit var reverbSpinner: Spinner

    private var userSeeking = false

    private val savedDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "my_music").apply { mkdirs() } }
    private val importDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "audio_sources").apply { mkdirs() } }
    private val defaultDir by lazy { File(filesDir, "default_music").apply { mkdirs() } }
    private val bundledDir by lazy { File(filesDir, "bundled_music").apply { mkdirs() } }

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) importUris(uris)
    }

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            ui.postDelayed(this, 300)
        }
    }

    // ---------------------------------------------------------------------------------
    // ساخت صفحه
    // ---------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = "استودیوی تنظیم آهنگ"
        buildUi()
        loadTracksAsync()
        ui.post(ticker)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun textColor() = attrColor(R.attr.appText, Color.BLACK)
    private fun secondaryColor() = attrColor(R.attr.appSecondaryText, Color.GRAY)

    private fun card(title: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(attrColor(R.attr.appSurface, Color.LTGRAY))
            }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(10), dp(6), dp(10), dp(6))
        root.addView(box, lp)
        box.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColor())
            setPadding(0, 0, 0, dp(6))
        })
        return box
    }

    private fun label(parent: LinearLayout, text: String, size: Float = 13f): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(textColor())
            setPadding(0, dp(3), 0, dp(3))
        }
        parent.addView(tv)
        return tv
    }

    private fun button(parent: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 13f
            setOnClickListener { onClick() }
        }
        parent.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return b
    }

    private fun rowOf(parent: LinearLayout): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        parent.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return r
    }

    private fun smallButton(row: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { onClick() }
        }
        row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return b
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(attrColor(R.attr.appBackground, Color.WHITE))
        }
        // نوار بالا
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(attrColor(R.attr.appToolbar, Color.DKGRAY))
        }
        val back = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "بازگشت"
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(TextView(this).apply {
            text = "استودیوی موسیقی و تنظیم آهنگ"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(attrColor(R.attr.appToolbarText, Color.WHITE))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this).apply { isFillViewport = false }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(24))
        }
        scroll.addView(root)
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(outer)

        buildPlayerCard()
        buildEffectCard()
        buildLibraryCard()
        buildToolsCard()
    }

    private fun buildPlayerCard() {
        val c = card("پخش‌کننده")
        nowTitle = label(c, "آهنگی انتخاب نشده است", 15f)
        nowTitle.setTypeface(null, Typeface.BOLD)
        seekBar = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val mp = player
                        if (mp != null && prepared) {
                            timeLabel.text = fmt((mp.duration.toLong() * p / 1000L)) + " / " + fmt(mp.duration.toLong())
                        }
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) { userSeeking = true }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    val mp = player
                    if (mp != null && prepared) {
                        try { mp.seekTo((mp.duration.toLong() * (s?.progress ?: 0) / 1000L).toInt()) } catch (_: Exception) {}
                    }
                    userSeeking = false
                }
            })
        }
        c.addView(seekBar)
        timeLabel = label(c, "۰:۰۰ / ۰:۰۰", 12f)
        timeLabel.gravity = Gravity.CENTER

        val r = rowOf(c)
        smallButton(r, "قبلی") { stepTrack(-1) }
        playButton = smallButton(r, "پخش") { togglePlay() }
        smallButton(r, "توقف") { stopPlayback() }
        smallButton(r, "بعدی") { stepTrack(1) }

        label(c, "حجم صدا")
        c.addView(SeekBar(this).apply {
            max = 100
            progress = (volume * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    volume = p / 100f
                    try { player?.setVolume(volume, volume) } catch (_: Exception) {}
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        label(c, "سرعت پخش")
        val speeds = listOf("۰٫۵×", "۰٫۷۵×", "۱× (عادی)", "۱٫۲۵×", "۱٫۵×", "۲×")
        val speedValues = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item, speeds)
            setSelection(2)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    userSpeed = speedValues[position]
                    refreshPlaybackParams()
                }
            }
        })

        label(c, "حالت تکرار")
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("یک بار پخش", "تکرار همین آهنگ", "تکرار همهٔ آهنگ‌ها", "پخش تصادفی")
            )
            setSelection(repeatMode)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    repeatMode = position
                    try { player?.isLooping = (position == 1) } catch (_: Exception) {}
                }
            }
        })

        sleepLabel = label(c, "تایمر خواب: خاموش", 12f)
        button(c, "تایمر خواب (توقف خودکار پخش)") { showSleepTimer() }
    }

    private fun buildEffectCard() {
        val c = card("افکت صدا (پیش‌نمایش زنده)")
        effectLabel = label(c, "افکت فعلی: بدون افکت", 14f)
        button(c, "انتخاب افکت (۵۰ حالت)") { showEffectPicker() }
        label(c, "افکت‌ها هنگام پخش فوراً شنیده می‌شوند و در خروجی‌هایی که می‌سازی هم اعمال می‌شوند. پیش‌نمایش بعضی افکت‌ها (مثل اکو) روی گوشی تقریبی است و خروجی دقیق‌تر است.", 11f)
            .setTextColor(secondaryColor())

        label(c, "بیس (تقویت صدای بم)")
        bassSeek = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { manualBass = p * 10; applyEffectSettings() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        c.addView(bassSeek)

        label(c, "فضای استریو (Virtualizer)")
        virtSeek = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { manualVirt = p * 10; applyEffectSettings() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        c.addView(virtSeek)

        label(c, "ریورب (پژواک فضا)")
        reverbSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("مطابق افکت") + AudioFxLibrary.reverbNames
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    manualReverb = position - 1
                    applyEffectSettings()
                }
            }
        }
        c.addView(reverbSpinner)
    }

    private fun buildLibraryCard() {
        val c = card("کتابخانهٔ آهنگ‌ها")
        statusLabel = label(c, "", 12f)
        statusLabel.setTextColor(secondaryColor())
        libraryBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(libraryBox)
        button(c, "افزودن آهنگ از گوشی") { audioPicker.launch(arrayOf("audio/*")) }
        val r = rowOf(c)
        smallButton(r, "انتخاب همه") { checked.clear(); tracks.forEach { checked.add(it.file.absolutePath) }; refreshLibrary() }
        smallButton(r, "لغو انتخاب") { checked.clear(); refreshLibrary() }
        smallButton(r, "ساخت دوبارهٔ پیش‌فرض‌ها") { regenerateDefaults() }
        label(c, "برای ویرایش، آهنگ‌ها را تیک بزن. برای پخش، روی نام آهنگ بزن. با دکمهٔ ⋮ می‌توانی تغییر نام، جابه‌جایی، اشتراک یا حذف کنی.", 11f)
            .setTextColor(secondaryColor())
    }

    private fun buildToolsCard() {
        val c = card("ابزارهای ساخت و ویرایش")
        label(c, "قالب خروجی")
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("M4A (AAC) — پیشنهادی", "MP3", "WAV (بدون فشرده‌سازی)")
            )
            setSelection(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_FORMAT, 0).coerceIn(0, 2))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_FORMAT, position).apply()
                }
            }
        })
        button(c, "برش آهنگ + محو ابتدا و انتها") { trimDialog() }
        button(c, "میکس چند آهنگ (تنظیم بلندی هر کدام)") { mixDialog() }
        button(c, "چسباندن آهنگ‌ها پشت سر هم (با کراس‌فید)") { concatDialog() }
        button(c, "تکرار آهنگ (چند بار پشت هم)") { loopDialog() }
        button(c, "تغییر سرعت و گام") { speedPitchDialog() }
        button(c, "بلندی صدا و نرمال‌سازی") { volumeDialog() }
        button(c, "معکوس‌کردن آهنگ") { reverseDialog() }
        button(c, "اعمال افکت فعلی روی یک آهنگ") { applyEffectDialog() }
        button(c, "آهنگ‌های من (ساخته‌شده): پخش، اشتراک، ذخیره، حذف") { showMyMusic() }
    }

    // ---------------------------------------------------------------------------------
    // کتابخانه
    // ---------------------------------------------------------------------------------

    private fun loadTracksAsync() {
        statusLabel.text = "در حال بارگذاری…"
        Thread {
            copyBundledAssets()
            val found = ArrayList<Track>()
            val retriever = MediaMetadataRetriever()
            try {
                fun add(f: File, title: String, builtin: Boolean) {
                    var dur = 0L
                    try {
                        retriever.setDataSource(f.absolutePath)
                        dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } catch (_: Exception) {
                    }
                    found.add(Track(f, title, builtin, dur))
                }
                for (id in StudyMusicSynth.IDS) {
                    val f = File(defaultDir, "$id.wav")
                    if (f.isFile && f.length() > 44) add(f, StudyMusicSynth.titleOf(id), true)
                }
                (bundledDir.listFiles() ?: emptyArray()).filter { it.isFile }.sortedBy { it.name }.forEach {
                    add(it, it.nameWithoutExtension.replace('_', ' '), true)
                }
                (importDir.listFiles() ?: emptyArray()).filter { it.isFile && it.length() > 0 }.sortedBy { it.name }.forEach {
                    add(it, titleOfImported(it), false)
                }
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
            val order = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ORDER, "")?.split("\n")?.filter { it.isNotEmpty() } ?: emptyList()
            if (order.isNotEmpty()) {
                found.sortBy { t ->
                    val i = order.indexOf(t.file.name)
                    if (i < 0) Int.MAX_VALUE else i
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val playingPath = currentIndex.let { if (it in tracks.indices) tracks[it].file.absolutePath else null }
                tracks.clear()
                tracks.addAll(found)
                currentIndex = if (playingPath == null) -1 else tracks.indexOfFirst { it.file.absolutePath == playingPath }
                refreshLibrary()
                startGeneratingMissingDefaults()
            }
        }.start()
    }

    private fun titleOfImported(f: File): String {
        val n = f.name
        val clean = if (n.contains("__")) n.substringAfter("__") else n
        return clean.substringBeforeLast('.')
    }

    private fun copyBundledAssets() {
        try {
            val names = assets.list("music") ?: return
            for (n in names) {
                val ext = n.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (ext !in listOf("mp3", "m4a", "aac", "ogg", "wav", "flac")) continue
                val dst = File(bundledDir, n)
                if (dst.isFile && dst.length() > 0) continue
                assets.open("music/$n").use { input -> FileOutputStream(dst).use { input.copyTo(it) } }
            }
        } catch (_: Exception) {
        }
    }

    private fun startGeneratingMissingDefaults() {
        val missing = StudyMusicSynth.IDS.filter { id -> val f = File(defaultDir, "$id.wav"); !(f.isFile && f.length() > 44) }
        if (missing.isEmpty() || generating) return
        generating = true
        statusLabel.text = "در حال ساخت موسیقی‌های پیش‌فرض (۰ از ${PersianDigits.toPersian(missing.size.toString())})…"
        val appCtx = applicationContext
        Thread {
            var done = 0
            for (id in missing) {
                try {
                    StudyMusicSynth.renderToWav(id, File(File(appCtx.filesDir, "default_music"), "$id.wav"))
                } catch (_: Throwable) {
                }
                done++
                val d = done
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    statusLabel.text = if (d < missing.size)
                        "در حال ساخت موسیقی‌های پیش‌فرض (${PersianDigits.toPersian(d.toString())} از ${PersianDigits.toPersian(missing.size.toString())})…"
                    else ""
                    reloadKeepingState()
                }
            }
            generating = false
        }.start()
    }

    private fun reloadKeepingState() {
        // فقط آهنگ‌های پیش‌فرض تازه‌ساخته‌شده اضافه می‌شوند تا پخش جاری قطع نشود.
        val playingPath = if (currentIndex in tracks.indices) tracks[currentIndex].file.absolutePath else null
        val known = tracks.map { it.file.absolutePath }.toHashSet()
        for (id in StudyMusicSynth.IDS) {
            val f = File(defaultDir, "$id.wav")
            if (f.isFile && f.length() > 44 && !known.contains(f.absolutePath)) {
                val pos = min(StudyMusicSynth.IDS.indexOf(id), tracks.size)
                tracks.add(pos, Track(f, StudyMusicSynth.titleOf(id), true, durationOf(f)))
            }
        }
        currentIndex = if (playingPath == null) -1 else tracks.indexOfFirst { it.file.absolutePath == playingPath }
        refreshLibrary()
    }

    private fun regenerateDefaults() {
        if (generating) { toast("ساخت موسیقی در حال انجام است"); return }
        AlertDialog.Builder(this)
            .setTitle("ساخت دوبارهٔ موسیقی‌های پیش‌فرض")
            .setMessage("موسیقی‌های پیش‌فرض پاک و دوباره ساخته می‌شوند (حدود چند ثانیه برای هر آهنگ). ادامه می‌دهی؟")
            .setPositiveButton("بله") { _, _ ->
                stopPlayback()
                defaultDir.listFiles()?.forEach { it.delete() }
                tracks.removeAll { it.file.parentFile?.absolutePath == defaultDir.absolutePath }
                currentIndex = -1
                refreshLibrary()
                startGeneratingMissingDefaults()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun durationOf(f: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    private fun saveOrder() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ORDER, tracks.joinToString("\n") { it.file.name }).apply()
    }

    private fun refreshLibrary() {
        if (!::libraryBox.isInitialized) return
        libraryBox.removeAllViews()
        if (tracks.isEmpty()) {
            libraryBox.addView(TextView(this).apply {
                text = "هنوز آهنگی نیست. با «افزودن آهنگ از گوشی» آهنگ اضافه کن."
                textSize = 13f
                setTextColor(secondaryColor())
                setPadding(0, dp(6), 0, dp(6))
            })
            return
        }
        tracks.forEachIndexed { index, t ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val cb = CheckBox(this).apply {
                isChecked = checked.contains(t.file.absolutePath)
                setOnCheckedChangeListener { _, on ->
                    if (on) checked.add(t.file.absolutePath) else checked.remove(t.file.absolutePath)
                }
            }
            row.addView(cb)
            val isCurrent = index == currentIndex
            val name = TextView(this).apply {
                text = (if (isCurrent) "▶ " else "") + t.title + (if (t.durationMs > 0) "  (${fmt(t.durationMs)})" else "")
                textSize = 14f
                setTextColor(textColor())
                if (isCurrent) setTypeface(null, Typeface.BOLD)
                setPadding(dp(4), dp(10), dp(4), dp(10))
                setOnClickListener { playIndex(index) }
            }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val menu = Button(this).apply {
                text = "⋮"
                minWidth = 0
                minimumWidth = 0
                setOnClickListener { trackMenu(index) }
            }
            row.addView(menu, LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT))
            libraryBox.addView(row)
        }
    }

    private fun trackMenu(index: Int) {
        val t = tracks.getOrNull(index) ?: return
        val items = arrayOf("پخش", "بالا بردن در لیست", "پایین بردن در لیست", "تغییر نام", "اشتراک‌گذاری", "حذف")
        AlertDialog.Builder(this).setTitle(t.title).setItems(items) { _, which ->
            when (which) {
                0 -> playIndex(index)
                1 -> moveTrack(index, index - 1)
                2 -> moveTrack(index, index + 1)
                3 -> renameTrack(t)
                4 -> shareFile(t.file, "audio/*")
                5 -> deleteTrack(index)
            }
        }.show()
    }

    private fun moveTrack(from: Int, to: Int) {
        if (from !in tracks.indices || to !in tracks.indices) return
        val t = tracks.removeAt(from)
        tracks.add(to, t)
        if (currentIndex == from) currentIndex = to
        else if (from < currentIndex && to >= currentIndex) currentIndex -= 1
        else if (from > currentIndex && to <= currentIndex) currentIndex += 1
        saveOrder()
        refreshLibrary()
    }

    private fun renameTrack(t: Track) {
        val input = EditText(this).apply { setText(t.title); setSingleLine(true) }
        AlertDialog.Builder(this).setTitle("تغییر نام").setView(input)
            .setPositiveButton("ذخیره") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) { t.title = n; refreshLibrary() }
            }.setNegativeButton("انصراف", null).show()
    }

    private fun deleteTrack(index: Int) {
        val t = tracks.getOrNull(index) ?: return
        AlertDialog.Builder(this).setMessage("«${t.title}» از کتابخانه حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                if (index == currentIndex) stopPlayback()
                t.file.delete()
                checked.remove(t.file.absolutePath)
                tracks.removeAt(index)
                if (currentIndex > index) currentIndex -= 1
                refreshLibrary()
            }.setNegativeButton("انصراف", null).show()
    }

    private fun importUris(uris: List<Uri>) {
        statusLabel.text = "در حال افزودن آهنگ‌ها…"
        Thread {
            val added = ArrayList<Track>()
            for (u in uris) {
                try {
                    val raw = FontManager.queryDisplayName(this, u) ?: "audio"
                    val clean = raw.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(80).ifBlank { "audio" }
                    val target = File(importDir, "${System.currentTimeMillis()}__$clean")
                    val stream = contentResolver.openInputStream(u) ?: continue
                    stream.use { input -> FileOutputStream(target).use { input.copyTo(it) } }
                    if (target.length() > 0) {
                        val dur = durationOf(target)
                        if (dur <= 0L) { target.delete(); continue }
                        added.add(Track(target, titleOfImported(target), false, dur))
                    } else target.delete()
                    Thread.sleep(2)
                } catch (_: Exception) {
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                tracks.addAll(added)
                saveOrder()
                statusLabel.text = ""
                refreshLibrary()
                toast(if (added.isEmpty()) "هیچ فایل صوتی معتبری اضافه نشد" else "${PersianDigits.toPersian(added.size.toString())} آهنگ اضافه شد")
            }
        }.start()
    }

    // ---------------------------------------------------------------------------------
    // پخش
    // ---------------------------------------------------------------------------------

    private fun playIndex(i: Int) {
        if (i !in tracks.indices) return
        releasePlayer()
        currentIndex = i
        val t = tracks[i]
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(t.file.absolutePath)
            mp.setOnPreparedListener { p ->
                if (player !== p) return@setOnPreparedListener
                prepared = true
                attachEffects(p)
                try { p.setVolume(volume, volume) } catch (_: Exception) {}
                p.isLooping = (repeatMode == 1)
                applyPlaybackParams(p)
                paramsDirty = false
                requestFocus()
                p.start()
                if (t.durationMs <= 0L) t.durationMs = p.duration.toLong()
                updatePlayButton()
            }
            mp.setOnCompletionListener { p ->
                if (player === p) onTrackCompleted()
            }
            mp.setOnErrorListener { p, _, _ ->
                if (player === p) {
                    toast("پخش این فایل ممکن نیست")
                    releasePlayer()
                    updatePlayButton()
                }
                true
            }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            try { mp.release() } catch (_: Exception) {}
            player = null
            prepared = false
            toast("پخش این فایل ممکن نیست")
        }
        nowTitle.text = t.title
        refreshLibrary()
        updatePlayButton()
    }

    private fun onTrackCompleted() {
        when (repeatMode) {
            0 -> { updatePlayButton(); try { seekBar.progress = 0 } catch (_: Exception) {} }
            1 -> { /* isLooping کار را انجام می‌دهد */ }
            2 -> stepTrack(1)
            else -> {
                if (tracks.size <= 1) playIndex(currentIndex)
                else {
                    var n = currentIndex
                    while (n == currentIndex) n = (0 until tracks.size).random()
                    playIndex(n)
                }
            }
        }
    }

    private fun stepTrack(delta: Int) {
        if (tracks.isEmpty()) { toast("آهنگی در کتابخانه نیست"); return }
        val base = if (currentIndex in tracks.indices) currentIndex else if (delta > 0) -1 else 0
        val n = ((base + delta) % tracks.size + tracks.size) % tracks.size
        playIndex(n)
    }

    private fun togglePlay() {
        val p = player
        if (p == null || !prepared) {
            if (tracks.isEmpty()) { toast("آهنگی در کتابخانه نیست"); return }
            playIndex(if (currentIndex in tracks.indices) currentIndex else 0)
            return
        }
        try {
            if (p.isPlaying) {
                p.pause()
            } else {
                if (paramsDirty) { applyPlaybackParams(p); paramsDirty = false }
                requestFocus()
                p.start()
            }
        } catch (_: Exception) {
            playIndex(max(currentIndex, 0))
        }
        updatePlayButton()
    }

    private fun stopPlayback() {
        releasePlayer()
        nowTitle.text = if (currentIndex in tracks.indices) tracks[currentIndex].title else "آهنگی انتخاب نشده است"
        seekBar.progress = 0
        timeLabel.text = "۰:۰۰ / ۰:۰۰"
        updatePlayButton()
        refreshLibrary()
    }

    private fun releasePlayer() {
        releaseEffects()
        val p = player
        player = null
        prepared = false
        if (p != null) {
            try { p.setOnCompletionListener(null); p.setOnPreparedListener(null); p.setOnErrorListener(null) } catch (_: Exception) {}
            try { p.stop() } catch (_: Exception) {}
            try { p.release() } catch (_: Exception) {}
        }
    }

    private fun updatePlayButton() {
        if (!::playButton.isInitialized) return
        val p = player
        playButton.text = if (p != null && prepared && try { p.isPlaying } catch (_: Exception) { false }) "مکث" else "پخش"
    }

    private fun updateProgress() {
        val p = player ?: run { updatePlayButton(); return }
        if (!prepared) return
        try {
            val dur = p.duration.toLong()
            val pos = p.currentPosition.toLong()
            if (!userSeeking && dur > 0) {
                seekBar.progress = (pos * 1000L / dur).toInt()
                timeLabel.text = fmt(pos) + " / " + fmt(dur)
            }
            updatePlayButton()
        } catch (_: Exception) {
        }
    }

    private fun requestFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION")
            am.requestAudioFocus({ change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    ui.post { try { player?.pause() } catch (_: Exception) {}; updatePlayButton() }
                }
            }, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        } catch (_: Exception) {
        }
    }

    private fun applyPlaybackParams(p: MediaPlayer) {
        try {
            val params = PlaybackParams()
            params.setSpeed((fx.speed * userSpeed).coerceIn(0.5f, 2.0f))
            params.setPitch(fx.pitch.coerceIn(0.5f, 2.0f))
            p.playbackParams = params
        } catch (_: Exception) {
        }
    }

    private fun refreshPlaybackParams() {
        val p = player ?: return
        if (!prepared) return
        try {
            if (p.isPlaying) applyPlaybackParams(p) else paramsDirty = true
        } catch (_: Exception) {
        }
    }

    private fun fmt(ms: Long): String {
        val s = max(0L, ms / 1000L)
        return PersianDigits.toPersian(String.format(Locale.US, "%d:%02d", s / 60, s % 60))
    }

    // ---------------------------------------------------------------------------------
    // افکت‌های زنده
    // ---------------------------------------------------------------------------------

    private fun attachEffects(p: MediaPlayer) {
        releaseEffects()
        val sid = try { p.audioSessionId } catch (_: Exception) { 0 }
        try { equalizer = Equalizer(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { equalizer = null }
        try { bassBoost = BassBoost(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { bassBoost = null }
        try { virtualizer = Virtualizer(0, sid).also { it.setEnabled(true) } } catch (_: Throwable) { virtualizer = null }
        try {
            val r = PresetReverb(0, 0)
            r.setEnabled(true)
            reverbFx = r
            p.attachAuxEffect(r.id)
            p.setAuxEffectSendLevel(1.0f)
        } catch (_: Throwable) {
            reverbFx = null
        }
        applyEffectSettings()
    }

    private fun releaseEffects() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { virtualizer?.release() } catch (_: Throwable) {}
        try { reverbFx?.release() } catch (_: Throwable) {}
        equalizer = null; bassBoost = null; virtualizer = null; reverbFx = null
    }

    private fun applyEffectSettings() {
        val eqGains = fx.eq
        equalizer?.let { e ->
            try {
                val range = e.bandLevelRange
                val n = e.numberOfBands.toInt()
                for (b in 0 until n) {
                    val frac = if (eqGains == null) 0f
                    else eqGains[(b * (eqGains.size - 1) / max(1, n - 1)).coerceIn(0, eqGains.size - 1)]
                    val level = if (frac >= 0f) frac * range[1] else frac * (-range[0].toInt())
                    e.setBandLevel(b.toShort(), level.toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
            } catch (_: Throwable) {
            }
        }
        val bass = max(fx.bass, manualBass).coerceIn(0, 1000)
        try { bassBoost?.setStrength(bass.toShort()) } catch (_: Throwable) {}
        val virt = max(fx.virt, manualVirt).coerceIn(0, 1000)
        try { virtualizer?.setStrength(virt.toShort()) } catch (_: Throwable) {}
        val reverb = if (manualReverb >= 0) manualReverb else fx.reverb
        try { reverbFx?.preset = reverb.coerceIn(0, 6).toShort() } catch (_: Throwable) {}
    }

    private fun showEffectPicker() {
        val all = AudioFxLibrary.all
        val labels = ArrayList<String>()
        val map = ArrayList<Int>()
        var lastCat = "#"
        all.forEachIndexed { i, f ->
            labels.add((if (f.category != lastCat && f.category.isNotEmpty()) "【${f.category}】  " else "") + f.title)
            if (f.category.isNotEmpty()) lastCat = f.category
            map.add(i)
        }
        val current = all.indexOfFirst { it.id == fx.id }.coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle("انتخاب افکت")
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, which ->
                fx = all[map[which]]
                manualBass = 0; manualVirt = 0; manualReverb = -1
                bassSeek.progress = 0; virtSeek.progress = 0; reverbSpinner.setSelection(0)
                effectLabel.text = "افکت فعلی: ${fx.title}"
                applyEffectSettings()
                refreshPlaybackParams()
                if (player != null && prepared) { val p = player; if (p != null && !p.isPlaying) paramsDirty = true }
                d.dismiss()
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    /** زنجیرهٔ فیلتر FFmpeg برای افکت فعلی + تنظیمات دستی (بدون ویرگول در ابتدا/انتها). خالی یعنی بدون افکت. */
    private fun effectChain(): String {
        val parts = ArrayList<String>()
        if (fx.ff != "anull") parts.add(fx.ff)
        if (manualBass > 0) parts.add(String.format(Locale.US, "bass=g=%.1f:f=100", manualBass / 1000f * 12f))
        if (manualVirt > 0) parts.add(String.format(Locale.US, "extrastereo=m=%.2f", 1f + manualVirt / 1000f * 1.5f))
        val echo = when (manualReverb) {
            1 -> "aecho=0.8:0.85:30|50:0.25|0.18"
            2 -> "aecho=0.8:0.88:45|90:0.3|0.2"
            3 -> "aecho=0.8:0.9:70|140|260:0.32|0.24|0.16"
            4 -> "aecho=0.8:0.9:60|120|220:0.35|0.28|0.2"
            5 -> "aecho=0.8:0.9:60|120|220|380:0.35|0.28|0.2|0.12"
            6 -> "aecho=0.8:0.9:20|35|55:0.45|0.35|0.25"
            else -> ""
        }
        if (echo.isNotEmpty()) parts.add(echo)
        return parts.joinToString(",")
    }

    private fun hasEffect(): Boolean = effectChain().isNotEmpty()

    private fun tempoChain(t: Double): String {
        var rest = t
        val out = ArrayList<String>()
        while (rest > 2.0) { out.add("atempo=2.0"); rest /= 2.0 }
        while (rest < 0.5) { out.add("atempo=0.5"); rest /= 0.5 }
        out.add(String.format(Locale.US, "atempo=%.6f", rest))
        return out.joinToString(",")
    }

    // ---------------------------------------------------------------------------------
    // تایمر خواب
    // ---------------------------------------------------------------------------------

    private fun showSleepTimer() {
        val labels = arrayOf("۵ دقیقه", "۱۰ دقیقه", "۱۵ دقیقه", "۳۰ دقیقه", "۴۵ دقیقه", "۶۰ دقیقه", "خاموش‌کردن تایمر")
        val mins = intArrayOf(5, 10, 15, 30, 45, 60, 0)
        AlertDialog.Builder(this).setTitle("تایمر خواب").setItems(labels) { _, which ->
            sleepRunnable?.let { ui.removeCallbacks(it) }
            sleepRunnable = null
            if (mins[which] == 0) {
                sleepLabel.text = "تایمر خواب: خاموش"
            } else {
                val r = Runnable {
                    try { player?.pause() } catch (_: Exception) {}
                    updatePlayButton()
                    sleepLabel.text = "تایمر خواب: پخش متوقف شد"
                    sleepRunnable = null
                }
                sleepRunnable = r
                ui.postDelayed(r, mins[which] * 60_000L)
                sleepLabel.text = "تایمر خواب: توقف بعد از ${labels[which]}"
            }
        }.show()
    }

    // ---------------------------------------------------------------------------------
    // انتخاب آهنگ برای ابزارها
    // ---------------------------------------------------------------------------------

    private fun checkedTracks(): List<Track> = tracks.filter { checked.contains(it.file.absolutePath) }

    /** برای ابزارهای تک‌آهنگی: اگر دقیقاً یکی تیک خورده همان، وگرنه فهرست انتخاب. */
    private fun pickOne(title: String, onPick: (Track) -> Unit) {
        if (tracks.isEmpty()) { toast("ابتدا آهنگ اضافه کن"); return }
        val ticked = checkedTracks()
        if (ticked.size == 1) { onPick(ticked[0]); return }
        AlertDialog.Builder(this).setTitle(title)
            .setItems(tracks.map { it.title }.toTypedArray()) { _, i -> onPick(tracks[i]) }
            .setNegativeButton("انصراف", null).show()
    }

    /** برای ابزارهای چندآهنگی: آهنگ‌های تیک‌خورده، یا فهرست چندانتخابی. ترتیب = ترتیب کتابخانه. */
    private fun pickMany(title: String, minCount: Int, onPick: (List<Track>) -> Unit) {
        if (tracks.size < minCount) { toast("برای این ابزار حداقل ${PersianDigits.toPersian(minCount.toString())} آهنگ لازم است"); return }
        val ticked = checkedTracks()
        if (ticked.size >= minCount) { onPick(ticked); return }
        val flags = BooleanArray(tracks.size) { checked.contains(tracks[it].file.absolutePath) }
        AlertDialog.Builder(this).setTitle(title)
            .setMultiChoiceItems(tracks.map { it.title }.toTypedArray(), flags) { _, i, on -> flags[i] = on }
            .setPositiveButton("ادامه") { _, _ ->
                val sel = tracks.filterIndexed { i, _ -> flags[i] }
                if (sel.size < minCount) toast("حداقل ${PersianDigits.toPersian(minCount.toString())} آهنگ انتخاب کن") else onPick(sel)
            }
            .setNegativeButton("انصراف", null).show()
    }

    private fun dialogBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(4))
    }

    private fun addLabel(box: LinearLayout, text: String): TextView {
        val tv = TextView(this).apply { this.text = text; textSize = 13f; setPadding(0, dp(8), 0, dp(2)) }
        box.addView(tv)
        return tv
    }

    private fun addNumberField(box: LinearLayout, hint: String, initial: String): EditText {
        val e = EditText(this).apply {
            this.hint = hint
            setText(initial)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        box.addView(e)
        return e
    }

    private fun normalizeDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s.trim()) {
            sb.append(
                when (ch) {
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    '٫', '،' -> '.'
                    '٬' -> ' '
                    else -> ch
                }
            )
        }
        return sb.toString().trim()
    }

    private fun parseSeconds(s: String): Double? = AssSubtitleBuilder.parseTimeInput(normalizeDigits(s))

    private fun parseNumber(s: String): Double? = normalizeDigits(s).toDoubleOrNull()

    // ---------------------------------------------------------------------------------
    // ابزارها
    // ---------------------------------------------------------------------------------

    private fun trimDialog() {
        pickOne("آهنگ برای برش") { t ->
            val durSec = max(t.durationMs, durationOf(t.file)) / 1000.0
            val box = dialogBox()
            addLabel(box, "طول آهنگ: ${fmt((durSec * 1000).toLong())} — زمان را به‌صورت ثانیه (مثلاً ۳۵) یا دقیقه:ثانیه (مثلاً ۱:۱۵) بنویس.")
            addLabel(box, "شروع")
            val start = addNumberField(box, "شروع", "0")
            addLabel(box, "پایان")
            val end = addNumberField(box, "پایان", String.format(Locale.US, "%.1f", durSec))
            val sameAsPlaying = currentIndex in tracks.indices && tracks[currentIndex] === t && prepared
            if (sameAsPlaying) {
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                r.addView(Button(this).apply {
                    text = "شروع = موقعیت پخش"
                    textSize = 11f
                    setOnClickListener { try { start.setText(String.format(Locale.US, "%.1f", (player?.currentPosition ?: 0) / 1000.0)) } catch (_: Exception) {} }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(Button(this).apply {
                    text = "پایان = موقعیت پخش"
                    textSize = 11f
                    setOnClickListener { try { end.setText(String.format(Locale.US, "%.1f", (player?.currentPosition ?: 0) / 1000.0)) } catch (_: Exception) {} }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                box.addView(r)
            }
            addLabel(box, "محو ابتدا (ثانیه)")
            val fadeIn = addNumberField(box, "محو ابتدا", "0")
            addLabel(box, "محو انتها (ثانیه)")
            val fadeOut = addNumberField(box, "محو انتها", "0")
            val applyFx = CheckBox(this).apply { text = "اعمال افکت فعلی (${fx.title})"; isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle("برش «${t.title}»").setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton("ساخت فایل") { _, _ ->
                    val a = parseSeconds(start.text.toString())
                    val b = parseSeconds(end.text.toString())
                    val fi = parseNumber(fadeIn.text.toString()) ?: 0.0
                    val fo = parseNumber(fadeOut.text.toString()) ?: 0.0
                    if (a == null || b == null || a < 0 || b <= a || (durSec > 0 && a >= durSec)) {
                        toast("زمان شروع و پایان را درست وارد کن"); return@setPositiveButton
                    }
                    val d = if (durSec > 0) min(b, durSec) - a else b - a
                    if (d <= 0.05) { toast("بازهٔ برش خیلی کوتاه است"); return@setPositiveButton }
                    val chain = ArrayList<String>()
                    if (fi > 0) chain.add(String.format(Locale.US, "afade=t=in:st=0:d=%.2f", min(fi, d)))
                    if (fo > 0) chain.add(String.format(Locale.US, "afade=t=out:st=%.2f:d=%.2f", max(0.0, d - fo), min(fo, d)))
                    if (applyFx.isChecked && hasEffect()) chain.add(effectChain())
                    val out = newOutput("cut")
                    val cmd = "-y -ss ${String.format(Locale.US, "%.3f", a)} -t ${String.format(Locale.US, "%.3f", d)} -i ${q(t.file.absolutePath)} -vn" +
                        filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath)
                    runFfmpeg(cmd, out, "برش آهنگ", d)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun mixDialog() {
        pickMany("آهنگ‌ها برای میکس", 2) { sel ->
            val box = dialogBox()
            val bars = ArrayList<SeekBar>()
            sel.forEach { t ->
                addLabel(box, "بلندی «${t.title}»")
                val sb = SeekBar(this).apply { max = 150; progress = 100 }
                bars.add(sb)
                box.addView(sb)
            }
            val applyFx = CheckBox(this).apply { text = "اعمال افکت فعلی (${fx.title})"; isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle("میکس ${PersianDigits.toPersian(sel.size.toString())} آهنگ")
                .setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton("ساخت میکس") { _, _ ->
                    val out = newOutput("mix")
                    val sb = StringBuilder()
                    val labels = StringBuilder()
                    sel.forEachIndexed { i, _ ->
                        sb.append(String.format(Locale.US, "[%d:a]%s,volume=%.2f[n%d];", i, NORM, bars[i].progress / 100f, i))
                        labels.append("[n$i]")
                    }
                    sb.append(labels).append(String.format(Locale.US, "amix=inputs=%d:duration=longest:normalize=0", sel.size))
                    if (applyFx.isChecked && hasEffect()) sb.append(",").append(effectChain())
                    sb.append(",").append(LIMITER).append("[out]")
                    val inputs = sel.joinToString(" ") { "-i ${q(it.file.absolutePath)}" }
                    val total = sel.maxOf { max(it.durationMs, 1L) } / 1000.0
                    runFfmpeg("-y $inputs -filter_complex ${q(sb.toString())} -map ${q("[out]")} ${codecArgs()} ${q(out.absolutePath)}", out, "میکس", total)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun concatDialog() {
        pickMany("آهنگ‌ها برای چسباندن (به ترتیب لیست)", 2) { sel ->
            val box = dialogBox()
            addLabel(box, "ترتیب: " + sel.joinToString(" ← ") { it.title })
            addLabel(box, "کراس‌فید بین آهنگ‌ها (ثانیه؛ ۰ یعنی بدون کراس‌فید)")
            val cross = addNumberField(box, "کراس‌فید", "3")
            val applyFx = CheckBox(this).apply { text = "اعمال افکت فعلی (${fx.title})"; isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle("چسباندن آهنگ‌ها").setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton("ساخت فایل") { _, _ ->
                    var c = parseNumber(cross.text.toString()) ?: 0.0
                    val minDur = sel.minOf { if (it.durationMs > 0) it.durationMs else 60_000L } / 1000.0
                    if (c > minDur / 2.0) c = max(0.0, minDur / 2.0 - 0.1)
                    val out = newOutput("combined")
                    val sb = StringBuilder()
                    sel.forEachIndexed { i, _ -> sb.append("[$i:a]$NORM[n$i];") }
                    var last: String
                    if (c >= 0.1) {
                        last = "[n0]"
                        for (i in 1 until sel.size) {
                            sb.append(last).append("[n$i]").append(String.format(Locale.US, "acrossfade=d=%.2f:c1=tri:c2=tri[x%d];", c, i))
                            last = "[x$i]"
                        }
                    } else {
                        sb.append(sel.indices.joinToString("") { "[n$it]" })
                        sb.append("concat=n=${sel.size}:v=0:a=1[x];")
                        last = "[x]"
                    }
                    sb.append(last)
                    if (applyFx.isChecked && hasEffect()) sb.append(effectChain()).append(",")
                    sb.append(LIMITER).append("[out]")
                    val inputs = sel.joinToString(" ") { "-i ${q(it.file.absolutePath)}" }
                    val total = sel.sumOf { max(it.durationMs, 1L) } / 1000.0
                    runFfmpeg("-y $inputs -filter_complex ${q(sb.toString())} -map ${q("[out]")} ${codecArgs()} ${q(out.absolutePath)}", out, "چسباندن", total)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun loopDialog() {
        pickOne("آهنگ برای تکرار") { t ->
            val box = dialogBox()
            addLabel(box, "چند بار پشت سر هم تکرار شود؟ (۲ تا ۵۰)")
            val n = addNumberField(box, "تعداد", "3")
            AlertDialog.Builder(this).setTitle("تکرار «${t.title}»").setView(box)
                .setPositiveButton("ساخت فایل") { _, _ ->
                    val times = (parseNumber(n.text.toString()) ?: 0.0).toInt()
                    if (times < 2 || times > 50) { toast("عددی بین ۲ تا ۵۰ بنویس"); return@setPositiveButton }
                    val out = newOutput("loop")
                    val chain = ArrayList<String>()
                    if (hasEffect()) chain.add(effectChain())
                    val cmd = "-y -stream_loop ${times - 1} -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath)
                    runFfmpeg(cmd, out, "تکرار آهنگ", max(t.durationMs, 1L) / 1000.0 * times)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun speedPitchDialog() {
        pickOne("آهنگ برای تغییر سرعت/گام") { t ->
            val box = dialogBox()
            val tempoLabel = addLabel(box, "سرعت: ۱٫۰۰×")
            val tempo = SeekBar(this).apply { max = 150; progress = 50 } // 0.5..2.0 → 0.5 + p/100
            box.addView(tempo)
            val pitchLabel = addLabel(box, "گام: ۰ نیم‌پرده")
            val pitch = SeekBar(this).apply { max = 24; progress = 12 } // -12..+12
            box.addView(pitch)
            fun upd() {
                tempoLabel.text = "سرعت: " + PersianDigits.toPersian(String.format(Locale.US, "%.2f", 0.5 + tempo.progress / 100.0)) + "×"
                pitchLabel.text = "گام: " + PersianDigits.toPersian((pitch.progress - 12).toString()) + " نیم‌پرده"
            }
            val l = object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) = upd()
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            }
            tempo.setOnSeekBarChangeListener(l)
            pitch.setOnSeekBarChangeListener(l)
            addLabel(box, "گام بدون تغییر سرعت عوض می‌شود (مثل بالا و پایین‌بردن صدا).")
            AlertDialog.Builder(this).setTitle("سرعت و گام «${t.title}»").setView(box)
                .setPositiveButton("ساخت فایل") { _, _ ->
                    val tp = 0.5 + tempo.progress / 100.0
                    val st = pitch.progress - 12
                    if (st == 0 && kotlin.math.abs(tp - 1.0) < 0.001) { toast("تغییری انتخاب نشده است"); return@setPositiveButton }
                    val chain = ArrayList<String>()
                    if (st != 0) {
                        val r = 2.0.pow(st / 12.0)
                        chain.add(String.format(Locale.US, "aresample=44100,asetrate=%d,aresample=44100", Math.round(44100 * r)))
                        chain.add(tempoChain(tp / r))
                    } else {
                        chain.add(tempoChain(tp))
                    }
                    if (hasEffect()) chain.add(effectChain())
                    val out = newOutput("tuned")
                    runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, "سرعت و گام", max(t.durationMs, 1L) / 1000.0 / tp)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun volumeDialog() {
        pickOne("آهنگ برای تنظیم بلندی") { t ->
            val box = dialogBox()
            val gainLabel = addLabel(box, "تقویت یا کاهش: ۰ دسی‌بل")
            val gain = SeekBar(this).apply { max = 40; progress = 20 } // -20..+20
            box.addView(gain)
            gain.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    gainLabel.text = "تقویت یا کاهش: " + PersianDigits.toPersian((p - 20).toString()) + " دسی‌بل"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            val norm = CheckBox(this).apply { text = "نرمال‌سازی هوشمند بلندی (مناسب پخش یکنواخت)"; isChecked = true }
            box.addView(norm)
            AlertDialog.Builder(this).setTitle("بلندی «${t.title}»").setView(box)
                .setPositiveButton("ساخت فایل") { _, _ ->
                    val db = gain.progress - 20
                    val chain = ArrayList<String>()
                    if (db != 0) chain.add("volume=${db}dB")
                    if (norm.isChecked) chain.add("loudnorm=I=-16:TP=-1.5:LRA=11")
                    if (hasEffect()) chain.add(effectChain())
                    if (chain.isEmpty()) { toast("تغییری انتخاب نشده است"); return@setPositiveButton }
                    val out = newOutput("volume")
                    runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, "تنظیم بلندی", max(t.durationMs, 1L) / 1000.0)
                }.setNegativeButton("انصراف", null).show()
        }
    }

    private fun reverseDialog() {
        pickOne("آهنگ برای معکوس‌کردن") { t ->
            if (t.durationMs > 15 * 60_000L) { toast("برای آهنگ‌های بسیار طولانی معکوس‌کردن حافظه زیادی می‌خواهد"); return@pickOne }
            val chain = arrayListOf("areverse")
            if (hasEffect()) chain.add(effectChain())
            val out = newOutput("reverse")
            runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, "معکوس", max(t.durationMs, 1L) / 1000.0)
        }
    }

    private fun applyEffectDialog() {
        if (!hasEffect()) { toast("ابتدا یک افکت انتخاب کن"); return }
        pickOne("آهنگ برای اعمال افکت") { t ->
            val out = newOutput("fx")
            runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(listOf(effectChain())) + " " + codecArgs() + " " + q(out.absolutePath), out, "اعمال افکت", max(t.durationMs, 1L) / 1000.0)
        }
    }

    // ---------------------------------------------------------------------------------
    // اجرای FFmpeg
    // ---------------------------------------------------------------------------------

    private val NORM = "aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo"
    private val LIMITER = "alimiter=limit=0.97:level=0"

    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"

    private fun filterArg(chain: List<String>): String {
        val parts = chain.filter { it.isNotEmpty() }.toMutableList()
        parts.add(LIMITER)
        return " -af " + q(parts.joinToString(","))
    }

    private fun formatIndex(): Int = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_FORMAT, 0).coerceIn(0, 2)

    private fun codecArgs(): String = when (formatIndex()) {
        1 -> "-c:a libmp3lame -q:a 2"
        2 -> "-c:a pcm_s16le"
        else -> "-c:a aac -b:a 192k"
    }

    private fun newOutput(prefix: String): File {
        val ext = when (formatIndex()) { 1 -> "mp3"; 2 -> "wav"; else -> "m4a" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        var f = File(savedDir, "${prefix}_$stamp.$ext")
        var i = 2
        while (f.exists()) { f = File(savedDir, "${prefix}_${stamp}_$i.$ext"); i++ }
        return f
    }

    private fun runFfmpeg(command: String, output: File, label: String, totalSeconds: Double) {
        if (runningSession != null) { toast("یک پردازش دیگر در حال انجام است"); return }
        val box = dialogBox()
        val status = TextView(this).apply { text = "در حال انجام: $label…"; textSize = 14f }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = totalSeconds <= 0 }
        box.addView(status)
        box.addView(bar)
        val dlg = AlertDialog.Builder(this).setTitle("پردازش").setView(box).setCancelable(false)
            .setNegativeButton("لغو") { _, _ -> runningSession?.let { if (it > 0L) FFmpegKit.cancel(it) } }
            .create()
        dlg.show()
        runningSession = -1L
        try {
            val session = FFmpegKit.executeAsync(command, { s ->
                val ok = ReturnCode.isSuccess(s.returnCode) && output.exists() && output.length() > 0
                val cancelled = ReturnCode.isCancel(s.returnCode)
                val logTail = if (!ok && !cancelled) {
                    try { s.allLogsAsString?.takeLast(700) ?: "" } catch (_: Exception) { "" }
                } else ""
                runOnUiThread {
                    runningSession = null
                    try { dlg.dismiss() } catch (_: Exception) {}
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (ok) {
                        onOutputReady(output, label)
                    } else {
                        try { output.delete() } catch (_: Exception) {}
                        if (cancelled) toast("پردازش لغو شد")
                        else AlertDialog.Builder(this)
                            .setTitle("پردازش ناموفق بود")
                            .setMessage("قالب فایل یا ترکیب انتخاب‌شده قابل پردازش نبود.\n\nجزئیات فنی:\n$logTail")
                            .setPositiveButton("باشه", null).show()
                    }
                }
            }, { }, { st: Statistics ->
                if (totalSeconds > 0) {
                    val pct = ((st.time / 1000.0) / totalSeconds * 100.0).toInt().coerceIn(0, 100)
                    runOnUiThread { bar.progress = pct; status.text = "در حال انجام: $label — ${PersianDigits.toPersian(pct.toString())}٪" }
                }
            })
            if (runningSession != null) runningSession = session.sessionId
        } catch (e: Throwable) {
            runningSession = null
            try { dlg.dismiss() } catch (_: Exception) {}
            toast("اجرای پردازش ممکن نشد: ${e.message}")
        }
    }

    private fun onOutputReady(file: File, label: String) {
        val actions = arrayOf("پخش و افزودن به کتابخانه", "اشتراک‌گذاری", "ذخیره در پوشهٔ Music گوشی", "بستن")
        AlertDialog.Builder(this).setTitle("$label انجام شد").setMessage("فایل: ${file.name}")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> addOutputToLibrary(file, true)
                    1 -> shareFile(file, "audio/*")
                    2 -> saveToMusicFolder(file)
                }
            }.show()
    }

    private fun addOutputToLibrary(file: File, play: Boolean) {
        try {
            val target = File(importDir, "${System.currentTimeMillis()}__${file.name}")
            file.copyTo(target, overwrite = true)
            val t = Track(target, file.nameWithoutExtension, false, durationOf(target))
            tracks.add(t)
            saveOrder()
            refreshLibrary()
            if (play) playIndex(tracks.size - 1)
        } catch (_: Exception) {
            toast("افزودن به کتابخانه ممکن نشد")
        }
    }

    private fun saveToMusicFolder(file: File) {
        if (Build.VERSION.SDK_INT < 29) {
            toast("در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گوشی استفاده کن")
            return
        }
        try {
            val mime = when (file.extension.lowercase(Locale.ROOT)) { "mp3" -> "audio/mpeg"; "wav" -> "audio/wav"; else -> "audio/mp4" }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PersianKeyboard")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) { toast("ذخیره ممکن نشد"); return }
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            toast("در پوشهٔ Music/PersianKeyboard ذخیره شد")
        } catch (e: Exception) {
            toast("ذخیره ناموفق بود")
        }
    }

    private fun showMyMusic() {
        val files = (savedDir.listFiles() ?: emptyArray()).filter { it.isFile && it.length() > 0 }.sortedByDescending { it.lastModified() }
        if (files.isEmpty()) { toast("هنوز آهنگی نساخته‌ای"); return }
        AlertDialog.Builder(this).setTitle("آهنگ‌های من").setItems(files.map { it.name }.toTypedArray()) { _, which ->
            val f = files[which]
            val actions = arrayOf("پخش و افزودن به کتابخانه", "اشتراک‌گذاری", "ذخیره در پوشهٔ Music گوشی", "تغییر نام", "حذف")
            AlertDialog.Builder(this).setTitle(f.name).setItems(actions) { _, action ->
                when (action) {
                    0 -> addOutputToLibrary(f, true)
                    1 -> shareFile(f, "audio/*")
                    2 -> saveToMusicFolder(f)
                    3 -> {
                        val input = EditText(this).apply { setText(f.nameWithoutExtension); setSingleLine(true) }
                        AlertDialog.Builder(this).setTitle("تغییر نام").setView(input)
                            .setPositiveButton("ذخیره") { _, _ ->
                                val n = input.text.toString().trim().replace(Regex("[\\\\/:*?\"<>|']"), "_")
                                if (n.isNotEmpty()) {
                                    val dst = File(savedDir, n + "." + f.extension)
                                    if (dst.exists()) toast("فایلی با این نام هست") else if (!f.renameTo(dst)) toast("تغییر نام ممکن نشد")
                                }
                            }.setNegativeButton("انصراف", null).show()
                    }
                    4 -> AlertDialog.Builder(this).setMessage("این آهنگ حذف شود؟")
                        .setPositiveButton("حذف") { _, _ -> if (f.delete()) toast("حذف شد") }
                        .setNegativeButton("انصراف", null).show()
                }
            }.show()
        }.setNegativeButton("بستن", null).show()
    }

    private fun shareFile(file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "اشتراک آهنگ"))
        } catch (_: Exception) {
            toast("اشتراک‌گذاری انجام نشد")
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        ui.removeCallbacks(ticker)
        sleepRunnable?.let { ui.removeCallbacks(it) }
        runningSession?.let { try { FFmpegKit.cancel(it) } catch (_: Exception) {} }
        releasePlayer()
        super.onDestroy()
    }
}
