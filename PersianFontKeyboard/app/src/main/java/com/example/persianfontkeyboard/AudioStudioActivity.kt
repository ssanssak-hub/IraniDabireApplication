package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
 *  - زمان قطع شدن را کاربر انتخاب می‌کند و می‌تواند از این صفحه خارج شود بدون اینکه آهنگ قطع شود.
 *  - بیش از ۶۰ افکت متفاوت با پیش‌نمایش زنده + بیس، ویرایزر ۵ باندی، گام، تقویت بلندی و ریورب دستی.
 *  - تنظیمات صدا ماندگار است؛ تکرار A-B، محو خودکار، تایمر خواب با کاهش تدریجی صدا.
 *  - ابزارها (با FFmpeg): برش با محو، میکس با تنظیم بلندی هر آهنگ، چسباندن با کراس‌فید،
 *    تکرار، سرعت و گام، بلندی و نرمال‌سازی، معکوس، اعمال افکت؛ خروجی m4a / mp3 / wav.
 *
 *  این Activity فقط UI است؛ موتور پخش در [StudioPlayback] (object مستقل) زندگی می‌کند.
 */
class AudioStudioActivity : AppCompatActivity() {

    private class Track(val file: File, var title: String, val builtin: Boolean, var durationMs: Long)

    companion object {
        @Volatile private var generating = false
        private const val PREFS = "audio_studio"
        private const val KEY_ORDER = "order"
        private const val KEY_FORMAT = "format"
    }

    private val tracks = ArrayList<Track>()
    private val checked = HashSet<String>()
    private var libraryReady = false

    // ✅ فقط از طریق APIهای StudioPlayback دسترسی داریم، نه MediaPlayer مستقیم
    private var currentIndex: Int
        get() = StudioPlayback.index
        set(value) { StudioPlayback.setIndex(value) }

    private var fx: AudioFx = AudioFxLibrary.none
    private var manualBass = 0
    private var manualVirt = 0
    private var manualReverb = -1
    private var volume = 0.7f
    private var userSpeed = 1f
    private var repeatMode = 2 // 0 یک بار، 1 تکرار یک آهنگ، 2 تکرار همه، 3 تصادفی

    private val speedValues = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private var speedIdx = 2
    private var userPitchSemis = 0
    private val manualEq = FloatArray(5)
    private var loudGain = 0
    private var autoFade = false
    private var cancelPending = false

    private var runningSession: Long? = null

    private lateinit var root: LinearLayout
    private lateinit var libraryBox: LinearLayout
    private lateinit var nowTitle: TextView
    private lateinit var timeLabel: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var playButton: Button
    private lateinit var effectLabel: TextView
    private lateinit var chooseFxButton: Button
    private lateinit var statusLabel: TextView
    private lateinit var sleepLabel: TextView
    private lateinit var policyLabel: TextView
    private lateinit var bassSeek: SeekBar
    private lateinit var virtSeek: SeekBar
    private lateinit var reverbSpinner: Spinner
    private lateinit var abLabel: TextView
    private lateinit var pitchLabel: TextView
    private lateinit var loudLabel: TextView
    private lateinit var pitchSeek: SeekBar
    private lateinit var loudSeek: SeekBar
    private val eqSeeks = arrayOfNulls<SeekBar>(5)

    private val savedDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "my_music").apply { mkdirs() } }
    private val importDir by lazy { File(getExternalFilesDir(null) ?: filesDir, "audio_sources").apply { mkdirs() } }
    private val defaultDir by lazy { File(filesDir, "default_music").apply { mkdirs() } }
    private val bundledDir by lazy { File(filesDir, "bundled_music").apply { mkdirs() } }

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) importUris(uris)
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val playbackUi = object : StudioPlayback.Ui {
        override fun onProgress() { renderProgress() }
        override fun onState() { renderState() }
    }

    // ---------------------------------------------------------------------------------
    // ساخت صفحه
    // ---------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = AppLang.t("استودیوی تنظیم آهنگ", "Audio studio")
        AudioFxLibrary.attach(applicationContext)
        loadSettings()
        buildUi()
        StudioPlayback.ui = playbackUi
        loadTracksAsync()
        renderState()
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
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(attrColor(R.attr.appToolbar, Color.DKGRAY))
        }
        val back = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("استودیوی موسیقی و تنظیم آهنگ", "Music and audio studio")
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
        val c = card(AppLang.t("پخش‌کننده", "Player"))
        nowTitle = label(c, AppLang.t("آهنگی انتخاب نشده است", "No song selected"), 15f)
        nowTitle.setTypeface(null, Typeface.BOLD)
        seekBar = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = StudioPlayback.durationMs()
                        if (dur > 0L) timeLabel.text = fmt(dur * p / 1000L) + " / " + fmt(dur)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) { StudioPlayback.setUserSeeking(true) }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    StudioPlayback.seekFraction((s?.progress ?: 0) / 1000f)
                    StudioPlayback.setUserSeeking(false)
                }
            })
        }
        c.addView(seekBar)
        timeLabel = label(c, AppLang.t("۰:۰۰ / ۰:۰۰", "0:00 / 0:00"), 12f)
        timeLabel.gravity = Gravity.CENTER

        val r = rowOf(c)
        smallButton(r, AppLang.t("قبلی", "Previous")) { stepTrack(-1) }
        playButton = smallButton(r, AppLang.t("پخش", "Play")) { togglePlay() }
        smallButton(r, AppLang.t("توقف", "Stop")) { stopPlayback() }
        smallButton(r, AppLang.t("بعدی", "Next")) { stepTrack(1) }

        val r2 = rowOf(c)
        smallButton(r2, AppLang.t("۱۰ ثانیه عقب", "Back 10 seconds")) { seekBy(-10_000) }
        smallButton(r2, AppLang.t("۱۰ ثانیه جلو", "Forward 10 seconds")) { seekBy(10_000) }

        abLabel = label(c, AppLang.t("تکرار بخش A-B: خاموش", "A-B section repeat: off"), 12f)
        abLabel.setTextColor(secondaryColor())
        val r3 = rowOf(c)
        smallButton(r3, AppLang.t("نقطهٔ A", "Point A")) { setAbPoint(true) }
        smallButton(r3, AppLang.t("نقطهٔ B", "Point B")) { setAbPoint(false) }
        smallButton(r3, AppLang.t("حذف A-B", "Clear A-B")) { clearAb() }

        label(c, AppLang.t("حجم صدا", "Volume"))
        c.addView(SeekBar(this).apply {
            max = 100
            progress = (volume * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    volume = p / 100f
                    applyVolume()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
            })
        })

        c.addView(CheckBox(this).apply {
            text = AppLang.t("محو خودکار ابتدا و انتهای هر آهنگ (انتقال نرم)", "Auto fade at the start and end of each song (smooth transition)")
            setTextColor(textColor())
            textSize = 13f
            isChecked = autoFade
            setOnCheckedChangeListener { _, on ->
                autoFade = on
                applyVolume()
                saveSettings()
            }
        })

        label(c, AppLang.t("سرعت پخش", "Playback speed"))
        val speeds = listOf(AppLang.t("۰٫۵×", "0.5×"), AppLang.t("۰٫۷۵×", "0.75×"), AppLang.t("۱× (عادی)", "1× (normal)"), AppLang.t("۱٫۲۵×", "1.25×"), AppLang.t("۱٫۵×", "1.5×"), AppLang.t("۲×", "2×"))
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item, speeds)
            setSelection(speedIdx)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    speedIdx = position
                    userSpeed = speedValues[position]
                    refreshPlaybackParams()
                    saveSettings()
                }
            }
        })

        label(c, AppLang.t("حالت تکرار", "Repeat mode"))
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("یک بار پخش", "Play once"), AppLang.t("تکرار همین آهنگ", "Repeat this song"), AppLang.t("تکرار همهٔ آهنگ‌ها", "Repeat all songs"), AppLang.t("پخش تصادفی", "Shuffle"))
            )
            setSelection(repeatMode)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    repeatMode = position
                    saveSettings()
                    StudioPlayback.syncLooping()
                }
            }
        })

        sleepLabel = label(c, AppLang.t("تایمر خواب: خاموش", "Sleep timer: off"), 12f)
        button(c, AppLang.t("تایمر خواب (توقف خودکار پخش)", "Sleep timer (auto-stop playback)")) { showSleepTimer() }

        label(c, AppLang.t("کی پخش قطع شود؟", "When should playback stop?"))
        policyLabel = label(c, "", 12f)
        policyLabel.setTextColor(secondaryColor())
        button(c, AppLang.t("انتخاب زمان قطع شدن آهنگ", "Choose when the song stops")) { showStopPolicy() }
        label(c, AppLang.t("پخش را بزن و از این صفحه خارج شو. اگر گزینهٔ بالا «فقط همین صفحه» نباشد، آهنگ قطع نمی‌شود و می‌توانی با بقیهٔ برنامه کار کنی. تایمر خواب اگر روشن باشد زودتر قطع می‌کند.", "Start playback and leave this screen. Unless the option above is “Only this screen”, the song doesn't stop and you can use the rest of the app. If the sleep timer is on, it stops sooner."), 11f)
            .setTextColor(secondaryColor())
        renderPolicy()
    }

    private fun buildEffectCard() {
        val c = card(AppLang.t("افکت صدا (پیش‌نمایش زنده)", "Audio effect (live preview)"))
        effectLabel = label(c, AppLang.t("افکت فعلی: ${fx.title}", "Current effect: ${fx.title}"), 14f)
        chooseFxButton = button(c, fxButtonText()) { showEffectPicker() }
        button(c, AppLang.t("➕ افزودن افکت جدید", "➕ Add a new effect")) {
            AudioFxUi.showCreate(this) { f -> applyPickedEffect(f) }
        }
        button(c, AppLang.t("💾 ذخیرهٔ تنظیمات فعلی به‌عنوان افکت", "💾 Save the current settings as an effect")) { saveCurrentAsEffect() }
        label(c, AppLang.t("افکت‌هایی که اینجا اضافه می‌کنی خودکار در «فرهنگ واژگان ← موتور گفتار ← افکت صدا» هم اضافه می‌شوند و برعکس.", "Effects you add here are automatically added to “Dictionary → Speech engine → Sound effect” too, and vice versa."), 11f)
            .setTextColor(secondaryColor())
        label(c, AppLang.t("افکت‌ها هنگام پخش فوراً شنیده می‌شوند و در خروجی‌هایی که می‌سازی هم اعمال می‌شوند. پیش‌نمایش بعضی افکت‌ها (مثل اکو) روی گوشی تقریبی است و خروجی دقیق‌تر است.", "Effects are heard immediately during playback and also apply to the outputs you make. The preview of some effects (like echo) is approximate on the phone and the output is more accurate."), 11f)
            .setTextColor(secondaryColor())

        label(c, AppLang.t("بیس (تقویت صدای بم)", "Bass (boost low sounds)"))
        bassSeek = SeekBar(this).apply {
            max = 100
            progress = manualBass / 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { manualBass = p * 10; applyEffectSettings() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
            })
        }
        c.addView(bassSeek)

        label(c, AppLang.t("فضای استریو (Virtualizer)", "Stereo space (Virtualizer)"))
        virtSeek = SeekBar(this).apply {
            max = 100
            progress = manualVirt / 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { manualVirt = p * 10; applyEffectSettings() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
            })
        }
        c.addView(virtSeek)

        label(c, AppLang.t("ریورب (پژواک فضا)", "Reverb (room echo)"))
        reverbSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("مطابق افکت", "Match effect")) + AudioFxLibrary.reverbNames
            )
            setSelection((manualReverb + 1).coerceIn(0, AudioFxLibrary.reverbNames.size))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    manualReverb = position - 1
                    applyEffectSettings()
                    saveSettings()
                }
            }
        }
        c.addView(reverbSpinner)

        pitchLabel = label(c, "", 13f)
        pitchSeek = SeekBar(this).apply {
            max = 12
            progress = userPitchSemis + 6
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    userPitchSemis = p - 6
                    updatePitchLabel()
                    if (fromUser) refreshPlaybackParams()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
            })
        }
        c.addView(pitchSeek)
        updatePitchLabel()

        loudLabel = label(c, "", 13f)
        loudSeek = SeekBar(this).apply {
            max = 100
            progress = loudGain
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    loudGain = p
                    updateLoudLabel()
                    if (fromUser) applyEffectSettings()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
            })
        }
        c.addView(loudSeek)
        updateLoudLabel()

        label(c, AppLang.t("اکولایزر دستی (۵ باند)", "Manual equalizer (5 bands)"))
        val eqNames = listOf(AppLang.t("۶۰ هرتز (بم)", "60 Hz (bass)"), AppLang.t("۲۳۰ هرتز", "230 Hz"), AppLang.t("۹۱۰ هرتز (میانه)", "910 Hz (mid)"), AppLang.t("۳٫۶ کیلوهرتز", "3.6 kHz"), AppLang.t("۱۲ کیلوهرتز (زیر)", "12 kHz (treble)"))
        for (i in 0 until 5) {
            label(c, eqNames[i], 12f)
            val sb = SeekBar(this).apply {
                max = 200
                progress = 100 + (manualEq[i] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) { manualEq[i] = (p - 100) / 100f; applyEffectSettings() }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) { saveSettings() }
                })
            }
            eqSeeks[i] = sb
            c.addView(sb)
        }

        button(c, AppLang.t("بازنشانی همهٔ تنظیمات صدا", "Reset all audio settings")) { resetAudioSettings() }
    }

    private fun updatePitchLabel() {
        if (!::pitchLabel.isInitialized) return
        pitchLabel.text = AppLang.t("گام صدا (بدون تغییر سرعت): ", "Pitch (without changing speed): ") + TehranTime.faDigits(userPitchSemis.toString()) + AppLang.t(" نیم‌پرده", " semitones")
    }

    private fun updateLoudLabel() {
        if (!::loudLabel.isInitialized) return
        loudLabel.text = AppLang.t("تقویت بلندی: ", "Loudness boost: ") + TehranTime.faDigits(String.format(Locale.US, "%.1f", loudGain / 10f)) + AppLang.t(" دسی‌بل", " dB")
    }

    private fun resetAudioSettings() {
        fx = AudioFxLibrary.none
        manualBass = 0; manualVirt = 0; manualReverb = -1
        userPitchSemis = 0; loudGain = 0
        for (i in 0 until 5) manualEq[i] = 0f
        bassSeek.progress = 0
        virtSeek.progress = 0
        reverbSpinner.setSelection(0)
        pitchSeek.progress = 6
        loudSeek.progress = 0
        for (i in 0 until 5) eqSeeks[i]?.progress = 100
        effectLabel.text = AppLang.t("افکت فعلی: ${fx.title}", "Current effect: ${fx.title}")
        updatePitchLabel()
        updateLoudLabel()
        applyEffectSettings()
        refreshPlaybackParams()
        saveSettings()
        toast(AppLang.t("تنظیمات صدا بازنشانی شد", "Audio settings were reset"))
    }

    // ---------------------------------------------------------------------------------
    // ذخیره و بازیابی تنظیمات
    // ---------------------------------------------------------------------------------

    private fun loadSettings() {
        val sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fx = AudioFxLibrary.byId(sp.getString("fx", "none"))
        manualBass = sp.getInt("bass", 0).coerceIn(0, 1000)
        manualVirt = sp.getInt("virt", 0).coerceIn(0, 1000)
        manualReverb = sp.getInt("reverb", -1).coerceIn(-1, 6)
        volume = sp.getFloat("vol", 0.7f).coerceIn(0f, 1f)
        speedIdx = sp.getInt("speedIdx", 2).coerceIn(0, speedValues.size - 1)
        userSpeed = speedValues[speedIdx]
        repeatMode = sp.getInt("repeat", 2).coerceIn(0, 3)
        userPitchSemis = sp.getInt("pitch", 0).coerceIn(-6, 6)
        loudGain = sp.getInt("loud", 0).coerceIn(0, 100)
        autoFade = sp.getBoolean("fade", false)
        val eqs = (sp.getString("eq", "") ?: "").split(",")
        for (i in 0 until 5) manualEq[i] = (eqs.getOrNull(i)?.toFloatOrNull() ?: 0f).coerceIn(-1f, 1f)
        // ✅ فقط اگر موتور پخش نصب شده، adopt کن
        if (StudioPlayback.ready()) {
            val live = StudioPlayback.prepared
            StudioPlayback.adopt(currentProfile(), live, live, live)
        }
    }

    private fun saveSettings() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("fx", fx.id)
            .putInt("bass", manualBass)
            .putInt("virt", manualVirt)
            .putInt("reverb", manualReverb)
            .putFloat("vol", volume)
            .putInt("speedIdx", speedIdx)
            .putInt("repeat", repeatMode)
            .putInt("pitch", userPitchSemis)
            .putInt("loud", loudGain)
            .putBoolean("fade", autoFade)
            .putString("eq", manualEq.joinToString(",") { String.format(Locale.US, "%.2f", it) })
            .putInt("stopPolicy", StudioPlayback.policy)
            .apply()
        if (StudioPlayback.ready()) {
            StudioPlayback.adopt(currentProfile(), false, false, false)
        }
    }

    private fun buildLibraryCard() {
        val c = card(AppLang.t("کتابخانهٔ آهنگ‌ها", "Song library"))
        statusLabel = label(c, "", 12f)
        statusLabel.setTextColor(secondaryColor())
        libraryBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(libraryBox)
        button(c, AppLang.t("افزودن آهنگ از گوشی", "Add songs from the phone")) { audioPicker.launch(arrayOf("audio/*")) }
        val r = rowOf(c)
        smallButton(r, AppLang.t("انتخاب همه", "Select all")) { checked.clear(); tracks.forEach { checked.add(it.file.absolutePath) }; refreshLibrary() }
        smallButton(r, AppLang.t("لغو انتخاب", "Deselect")) { checked.clear(); refreshLibrary() }
        smallButton(r, AppLang.t("ساخت دوبارهٔ پیش‌فرض‌ها", "Rebuild the defaults")) { regenerateDefaults() }
        label(c, AppLang.t("برای ویرایش، آهنگ‌ها را تیک بزن. برای پخش، روی نام آهنگ بزن. با دکمهٔ ⋮ می‌توانی تغییر نام، جابه‌جایی، اشتراک یا حذف کنی.", "To edit, tick the songs. To play, tap a song's name. With the ⋮ button you can rename, move, share or delete."), 11f)
            .setTextColor(secondaryColor())
    }

    private fun buildToolsCard() {
        val c = card(AppLang.t("ابزارهای ساخت و ویرایش", "Create and edit tools"))
        button(c, AppLang.t("ساخت آهنگ و نما با ابزارها", "Compose with instruments")) {
            stopPlayback()
            startActivity(android.content.Intent(this, ComposerStudioActivity::class.java).putExtra("import_dir", importDir.path))
        }
        label(c, AppLang.t("قالب خروجی", "Output format"))
        c.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AudioStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("M4A (AAC) — پیشنهادی", "M4A (AAC) — recommended"), "MP3", AppLang.t("WAV (بدون فشرده‌سازی)", "WAV (uncompressed)"))
            )
            setSelection(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_FORMAT, 0).coerceIn(0, 2))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_FORMAT, position).apply()
                }
            }
        })
        button(c, AppLang.t("برش آهنگ + محو ابتدا و انتها", "Trim a song + fade in/out")) { trimDialog() }
        button(c, AppLang.t("میکس چند آهنگ (تنظیم بلندی هر کدام)", "Mix several songs (set each one's volume)")) { mixDialog() }
        button(c, AppLang.t("چسباندن آهنگ‌ها پشت سر هم (با کراس‌فید)", "Join songs one after another (with crossfade)")) { concatDialog() }
        button(c, AppLang.t("تکرار آهنگ (چند بار پشت هم)", "Repeat a song (several times in a row)")) { loopDialog() }
        button(c, AppLang.t("تغییر سرعت و گام", "Change speed and pitch")) { speedPitchDialog() }
        button(c, AppLang.t("بلندی صدا و نرمال‌سازی", "Volume and normalization")) { volumeDialog() }
        button(c, AppLang.t("معکوس‌کردن آهنگ", "Reverse a song")) { reverseDialog() }
        button(c, AppLang.t("اعمال افکت فعلی روی یک آهنگ", "Apply the current effect to a song")) { applyEffectDialog() }
        button(c, AppLang.t("آهنگ‌های من (ساخته‌شده): پخش، اشتراک، ذخیره، حذف", "My songs (made): play, share, save, delete")) { showMyMusic() }
    }

    // ---------------------------------------------------------------------------------
    // کتابخانه
    // ---------------------------------------------------------------------------------

    private fun loadTracksAsync() {
        statusLabel.text = AppLang.t("در حال بارگذاری…", "Loading…")
        Thread {
            copyBundledAssets()
            val found = ArrayList<Track>()
            val retriever = MediaMetadataRetrieverCompat()
            try {
                fun add(f: File, title: String, builtin: Boolean) {
                    var dur = 0L
                    try {
                        dur = retriever.durationOf(f)
                    } catch (_: Exception) {}
                    val saved = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("title_${f.name}", null)
                    found.add(Track(f, saved ?: title, builtin, dur))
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
                retriever.release()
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
                libraryReady = true
                val playingPath = StudioPlayback.currentPath()
                tracks.clear()
                tracks.addAll(found)
                // ✅ استفاده از setIndex
                currentIndex = if (playingPath == null) -1 else tracks.indexOfFirst { it.file.absolutePath == playingPath }
                refreshLibrary()
                startGeneratingMissingDefaults()
                importComposerOutputs()
            }
        }.start()
    }

    /** wrapper کوچک برای MediaMetadataRetriever تا کد تکراری نشود. */
    private class MediaMetadataRetrieverCompat {
        private val r = android.media.MediaMetadataRetriever()
        fun durationOf(f: File): Long {
            r.setDataSource(f.absolutePath)
            return r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        fun release() {
            try { r.release() } catch (_: Exception) {}
        }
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
        statusLabel.text = AppLang.t("در حال ساخت موسیقی‌های پیش‌فرض (۰ از ${TehranTime.faDigits(missing.size.toString())})…", "Creating the default music (0 of ${TehranTime.faDigits(missing.size.toString())})…")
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
                        AppLang.t("در حال ساخت موسیقی‌های پیش‌فرض (${TehranTime.faDigits(d.toString())} از ${TehranTime.faDigits(missing.size.toString())})…", "Creating the default music (${TehranTime.faDigits(d.toString())} of ${TehranTime.faDigits(missing.size.toString())})…")
                    else ""
                    reloadKeepingState()
                }
            }
            generating = false
        }.start()
    }

    private fun reloadKeepingState() {
        val playingPath = StudioPlayback.currentPath()
        val known = tracks.map { it.file.absolutePath }.toHashSet()
        for (id in StudyMusicSynth.IDS) {
            val f = File(defaultDir, "$id.wav")
            if (f.isFile && f.length() > 44 && !known.contains(f.absolutePath)) {
                val pos = min(StudyMusicSynth.IDS.indexOf(id), tracks.size)
                tracks.add(pos, Track(f, StudyMusicSynth.titleOf(id), true, durationOf(f)))
            }
        }
        // ✅ استفاده از setIndex
        currentIndex = if (playingPath == null) -1 else tracks.indexOfFirst { it.file.absolutePath == playingPath }
        refreshLibrary()
    }

    private fun regenerateDefaults() {
        if (generating) { toast(AppLang.t("ساخت موسیقی در حال انجام است", "Music creation is in progress")); return }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ساخت دوبارهٔ موسیقی‌های پیش‌فرض", "Rebuild the default music"))
            .setMessage(AppLang.t("موسیقی‌های پیش‌فرض پاک و دوباره ساخته می‌شوند (حدود چند ثانیه برای هر آهنگ). ادامه می‌دهی؟", "The default music is deleted and rebuilt (about a few seconds per song). Continue?"))
            .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ ->
                stopPlayback()
                defaultDir.listFiles()?.forEach { it.delete() }
                tracks.removeAll { it.file.parentFile?.absolutePath == defaultDir.absolutePath }
                currentIndex = -1
                refreshLibrary()
                startGeneratingMissingDefaults()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun durationOf(f: File): Long {
        val r = MediaMetadataRetrieverCompat()
        return try {
            r.durationOf(f)
        } catch (_: Exception) {
            0L
        } finally {
            r.release()
        }
    }

    private fun saveOrder() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ORDER, tracks.joinToString("\n") { it.file.name }).apply()
    }

    private fun refreshLibrary() {
        if (!::libraryBox.isInitialized) return
        syncQueue()
        libraryBox.removeAllViews()
        if (tracks.isEmpty()) {
            libraryBox.addView(TextView(this).apply {
                text = AppLang.t("هنوز آهنگی نیست. با «افزودن آهنگ از گوشی» آهنگ اضافه کن.", "There is no song yet. Add songs with “Add songs from the phone”.")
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
            row.addView(android.widget.Button(this).apply {
                text = "🎼"
                contentDescription = AppLang.t("بساز روی این آهنگ", "Compose over this song")
                setOnClickListener {
                    stopPlayback()
                    startActivity(android.content.Intent(this@AudioStudioActivity, ComposerStudioActivity::class.java)
                        .putExtra("import_dir", importDir.path).putExtra("backing", t.file.path))
                }
            }, LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT))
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
        val items = arrayOf(AppLang.t("پخش", "Play"), AppLang.t("بالا بردن در لیست", "Move up in the list"), AppLang.t("پایین بردن در لیست", "Move down in the list"), AppLang.t("تغییر نام", "Rename"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("حذف", "Delete"))
        AlertDialog.Builder(this).setTitle(t.title).setItems(items) { _, which ->
            when (which) {
                0 -> playIndex(index)
                1 -> moveTrack(index, index - 1)
                2 -> moveTrack(index, index + 1)
                3 -> renameTrack(t)
                4 -> shareFile(t.file, "audio/*")
                5 -> deleteTrack(index)
            }
        }.showPersian()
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
        AlertDialog.Builder(this).setTitle(AppLang.t("تغییر نام", "Rename")).setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) {
                    t.title = n
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("title_${t.file.name}", n).apply()
                    if (currentIndex in tracks.indices && tracks[currentIndex] === t) nowTitle.text = n
                    refreshLibrary()
                }
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun deleteTrack(index: Int) {
        val t = tracks.getOrNull(index) ?: return
        AlertDialog.Builder(this).setMessage(AppLang.t("«${t.title}» از کتابخانه حذف شود؟", "Delete “${t.title}” from the library?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                if (index == currentIndex) stopPlayback()
                t.file.delete()
                checked.remove(t.file.absolutePath)
                tracks.removeAt(index)
                if (currentIndex > index) currentIndex -= 1
                refreshLibrary()
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun importUris(uris: List<Uri>) {
        statusLabel.text = AppLang.t("در حال افزودن آهنگ‌ها…", "Adding songs…")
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
                toast(if (added.isEmpty()) AppLang.t("هیچ فایل صوتی معتبری اضافه نشد", "No valid audio file was added") else AppLang.t("${TehranTime.faDigits(added.size.toString())} آهنگ اضافه شد", "${TehranTime.faDigits(added.size.toString())} songs added"))
            }
        }.start()
    }

    // ---------------------------------------------------------------------------------
    // پخش — فقط از طریق StudioPlayback
    // ---------------------------------------------------------------------------------

    private fun currentProfile() = StudioPlayback.Profile(
        fx = fx,
        manualBass = manualBass,
        manualVirt = manualVirt,
        manualReverb = manualReverb,
        volume = volume,
        userSpeed = userSpeed,
        repeatMode = repeatMode,
        userPitchSemis = userPitchSemis,
        loudGain = loudGain,
        manualEq = manualEq.copyOf(),
        autoFade = autoFade
    )

    private fun syncQueue() {
        if (!libraryReady) return
        StudioPlayback.setQueue(tracks.map { StudioPlayback.Item(it.file.absolutePath, it.title, it.durationMs) })
    }

    private fun playIndex(i: Int) {
        if (i !in tracks.indices) return
        syncQueue()
        StudioPlayback.adopt(currentProfile(), false, false, false)
        maybeAskNotification()
        StudioPlayback.play(i)
    }

    private fun stepTrack(delta: Int) {
        syncQueue()
        StudioPlayback.adopt(currentProfile(), false, false, false)
        StudioPlayback.step(delta)
    }

    private fun seekBy(deltaMs: Int) = StudioPlayback.seekBy(deltaMs)

    private fun setAbPoint(isA: Boolean) = StudioPlayback.setAb(isA)

    private fun clearAb() = StudioPlayback.clearAb()

    private fun updateAbLabel() {
        if (!::abLabel.isInitialized) return
        abLabel.text = StudioPlayback.abText()
    }

    private fun togglePlay() {
        syncQueue()
        StudioPlayback.adopt(currentProfile(), false, false, false)
        maybeAskNotification()
        StudioPlayback.toggle()
    }

    private fun stopPlayback() = StudioPlayback.stopUser()

    private fun updatePlayButton() {
        if (!::playButton.isInitialized) return
        val next = if (StudioPlayback.isPlaying()) AppLang.t("مکث", "Pause") else AppLang.t("پخش", "Play")
        if (playButton.text != next) playButton.text = next
    }

    private fun renderProgress() {
        if (!::seekBar.isInitialized) return
        updatePlayButton()
        if (StudioPlayback.isUserSeeking()) return
        val dur = StudioPlayback.durationMs()
        val pos = StudioPlayback.positionMs()
        if (dur > 0L) {
            seekBar.progress = (pos * 1000L / dur).toInt().coerceIn(0, 1000)
            timeLabel.text = fmt(pos) + " / " + fmt(dur)
        } else if (!StudioPlayback.prepared) {
            timeLabel.text = AppLang.t("۰:۰۰ / ۰:۰۰", "0:00 / 0:00")
        }
    }

    private fun renderPolicy() {
        if (!::policyLabel.isInitialized) return
        policyLabel.text = AppLang.t("الان: ", "Now: ") + StudioPlayback.policyTitle() + "\n" + StudioPlayback.policyHelp()
    }

    private fun renderState() {
        if (!::nowTitle.isInitialized) return
        val title = StudioPlayback.currentTitle()
        nowTitle.text = title ?: AppLang.t("آهنگی انتخاب نشده است", "No song selected")
        if (::sleepLabel.isInitialized) sleepLabel.text = StudioPlayback.sleepText
        updateAbLabel()
        renderPolicy()
        renderProgress()
        val path = StudioPlayback.currentPath()
        val dur = StudioPlayback.currentDuration()
        if (path != null && dur > 0L) {
            tracks.find { it.file.absolutePath == path }?.let { if (it.durationMs <= 0L) it.durationMs = dur }
        }
        if (libraryReady) refreshLibrary()
    }

    private fun fmt(ms: Long): String {
        val s = max(0L, ms / 1000L)
        return TehranTime.faDigits(String.format(Locale.US, "%d:%02d", s / 60, s % 60))
    }

    private fun showStopPolicy() {
        val labels = arrayOf(
            AppLang.t("فقط تا وقتی این صفحه باز است", "Only while this screen is open"),
            AppLang.t("تا وقتی اپلیکیشن باز است", "While the app is open"),
            AppLang.t("تا وقتی اپلیکیشن کامل بسته شود", "Until the app is fully closed"),
            AppLang.t("تا وقتی خودم آهنگ را قطع کنم", "Until I stop the song myself"),
            AppLang.t("تا پایان همین آهنگ", "Until the end of this song"),
            AppLang.t("تا پایان فهرست پخش", "Until the end of the playlist"),
            AppLang.t("تا خاموش شدن صفحه", "Until the screen turns off")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کی پخش قطع شود؟", "When should playback stop?"))
            .setSingleChoiceItems(labels, StudioPlayback.policy.coerceIn(0, labels.lastIndex)) { d, which ->
                StudioPlayback.setPolicy(which)
                maybeAskNotification()
                renderPolicy()
                d.dismiss()
                toast(StudioPlayback.policyHelp())
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun maybeAskNotification() {
        if (!StudioPlayback.needsNotification()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun applyVolume() {
        StudioPlayback.adopt(currentProfile(), false, false, true)
    }

    private fun refreshPlaybackParams() {
        StudioPlayback.adopt(currentProfile(), false, true, false)
    }

    private fun applyEffectSettings() {
        StudioPlayback.adopt(currentProfile(), true, false, false)
    }

    private fun fxButtonText() = AppLang.t(
        "انتخاب افکت (${TehranTime.faDigits(AudioFxLibrary.all.size.toString())} حالت)",
        "Choose effect (${TehranTime.faDigits(AudioFxLibrary.all.size.toString())} modes)"
    )

    /** افکتی که در فهرست انتخاب شده (یا تازه ساخته شده) را اعمال می‌کند. */
    private fun applyPickedEffect(f: AudioFx) {
        fx = f
        manualBass = 0; manualVirt = 0; manualReverb = -1
        bassSeek.progress = 0; virtSeek.progress = 0; reverbSpinner.setSelection(0)
        effectLabel.text = AppLang.t("افکت فعلی: ${fx.title}", "Current effect: ${fx.title}")
        if (::chooseFxButton.isInitialized) chooseFxButton.text = fxButtonText()
        applyEffectSettings()
        refreshPlaybackParams()
        saveSettings()
        StudioPlayback.notePausedEdits()
    }

    /** افکت و تنظیمات دستیِ فعلی را با یک نام در فهرست مشترک (تنظیم آهنگ + موتور گفتار) ذخیره می‌کند. */
    private fun saveCurrentAsEffect() {
        AudioFxUi.askName(this) { name ->
            val semis = userPitchSemis
            val eq: FloatArray? =
                if (fx.eq != null || manualEq.any { kotlin.math.abs(it) > 0.02f })
                    FloatArray(5) { i -> ((fx.eq?.getOrNull(i) ?: 0f) + manualEq[i]).coerceIn(-1f, 1f) }
                else null
            AudioFxLibrary.addCustom(
                this,
                AudioFxLibrary.makeCustom(
                    title = name,
                    pitch = (fx.pitch * 2.0.pow(semis / 12.0).toFloat()),
                    speed = fx.speed,
                    bass = max(fx.bass, manualBass),
                    virt = max(fx.virt, manualVirt),
                    reverb = if (manualReverb >= 0) manualReverb else fx.reverb,
                    eq = eq,
                    ff = effectChain().ifEmpty { "anull" }
                )
            )
            if (::chooseFxButton.isInitialized) chooseFxButton.text = fxButtonText()
            toast(AppLang.t("«$name» ذخیره شد و در فهرست افکت‌ها و در موتور گفتار هم هست.", "“$name” was saved and is also in the effect list and in the speech engine."))
        }
    }

    override fun onResume() {
        super.onResume()
        // خروجی‌های «ساخت آهنگ»؛ پیش از پایان بارگذاری نه، وگرنه ترتیب ذخیره‌شدهٔ کتابخانه پاک می‌شود
        if (libraryReady) importComposerOutputs()
        // اگر افکت فعلی از «موتور گفتار» حذف شده باشد، بدون افکت می‌شود
        if (::effectLabel.isInitialized) {
            if (fx.id != "none" && AudioFxLibrary.byId(fx.id).id != fx.id) {
                applyPickedEffect(AudioFxLibrary.none)
            } else if (::chooseFxButton.isInitialized) {
                chooseFxButton.text = fxButtonText()
            }
        }
    }

    private fun showEffectPicker() {
        AudioFxUi.pick(
            this, fx.id,
            onPick = { applyPickedEffect(it) },
            onDeleted = { id -> if (id == fx.id) applyPickedEffect(AudioFxLibrary.none) else if (::chooseFxButton.isInitialized) chooseFxButton.text = fxButtonText() }
        )
    }

    private fun effectChain(): String {
        val parts = ArrayList<String>()
        if (fx.ff != "anull") parts.add(fx.ff)
        if (userPitchSemis != 0) {
            val r = 2.0.pow(userPitchSemis / 12.0)
            parts.add(String.format(Locale.US, "aresample=44100,asetrate=%d,aresample=44100", Math.round(44100 * r)))
            parts.add(tempoChain(1.0 / r))
        }
        for (i in 0 until 5) {
            if (kotlin.math.abs(manualEq[i]) > 0.02f) {
                parts.add(String.format(Locale.US, "equalizer=f=%d:t=q:w=1:g=%.1f", AudioFxLibrary.eqFreqs[i], manualEq[i] * 9f))
            }
        }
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
        if (loudGain > 0) parts.add(String.format(Locale.US, "volume=%.1fdB", loudGain / 10f))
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
        val labels = arrayOf(AppLang.t("۵ دقیقه", "5 minutes"), AppLang.t("۱۰ دقیقه", "10 minutes"), AppLang.t("۱۵ دقیقه", "15 minutes"), AppLang.t("۳۰ دقیقه", "30 minutes"), AppLang.t("۴۵ دقیقه", "45 minutes"), AppLang.t("۶۰ دقیقه", "60 minutes"), AppLang.t("تا پایان آهنگ فعلی", "Until the end of the current song"), AppLang.t("زمان دلخواه…", "Custom time…"), AppLang.t("خاموش‌کردن تایمر", "Turn off the timer"))
        val mins = intArrayOf(5, 10, 15, 30, 45, 60, -1, -2, 0)
        AlertDialog.Builder(this).setTitle(AppLang.t("تایمر خواب", "Sleep timer")).setItems(labels) { _, which ->
            when (mins[which]) {
                0 -> StudioPlayback.cancelSleep()
                -1 -> StudioPlayback.sleepAfterThisTrack()
                -2 -> {
                    val input = EditText(this).apply { hint = AppLang.t("دقیقه", "minutes"); setSingleLine(true) }
                    AlertDialog.Builder(this).setTitle(AppLang.t("تایمر دلخواه (دقیقه)", "Custom timer (minutes)")).setView(input)
                        .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ ->
                            val m = parseNumber(input.text.toString())
                            if (m == null || m < 1 || m > 600) toast(AppLang.t("عددی بین ۱ تا ۶۰۰ بنویس", "Enter a number between 1 and 600")) else StudioPlayback.startSleep(m.toInt())
                        }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
                }
                else -> StudioPlayback.startSleep(mins[which])
            }
            if (::sleepLabel.isInitialized) sleepLabel.text = StudioPlayback.sleepText
        }.showPersian()
    }

    // ---------------------------------------------------------------------------------
    // انتخاب آهنگ برای ابزارها
    // ---------------------------------------------------------------------------------

    private fun checkedTracks(): List<Track> = tracks.filter { checked.contains(it.file.absolutePath) }

    private fun pickOne(title: String, onPick: (Track) -> Unit) {
        if (tracks.isEmpty()) { toast(AppLang.t("ابتدا آهنگ اضافه کن", "First add songs")); return }
        val ticked = checkedTracks()
        if (ticked.size == 1) { onPick(ticked[0]); return }
        AlertDialog.Builder(this).setTitle(title)
            .setItems(tracks.map { it.title }.toTypedArray()) { _, i -> onPick(tracks[i]) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun pickMany(title: String, minCount: Int, onPick: (List<Track>) -> Unit) {
        if (tracks.size < minCount) { toast(AppLang.t("برای این ابزار حداقل ${TehranTime.faDigits(minCount.toString())} آهنگ لازم است", "This tool needs at least ${TehranTime.faDigits(minCount.toString())} songs")); return }
        val ticked = checkedTracks()
        if (ticked.size >= minCount) { onPick(ticked); return }
        val flags = BooleanArray(tracks.size) { checked.contains(tracks[it].file.absolutePath) }
        AlertDialog.Builder(this).setTitle(title)
            .setMultiChoiceItems(tracks.map { it.title }.toTypedArray(), flags) { _, i, on -> flags[i] = on }
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val sel = tracks.filterIndexed { i, _ -> flags[i] }
                if (sel.size < minCount) toast(AppLang.t("حداقل ${TehranTime.faDigits(minCount.toString())} آهنگ انتخاب کن", "Choose at least ${TehranTime.faDigits(minCount.toString())} songs")) else onPick(sel)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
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
        pickOne(AppLang.t("آهنگ برای برش", "Song to trim")) { t ->
            val durSec = max(t.durationMs, durationOf(t.file)) / 1000.0
            val box = dialogBox()
            addLabel(box, AppLang.t("طول آهنگ: ${fmt((durSec * 1000).toLong())} — زمان را به‌صورت ثانیه (مثلاً ۳۵) یا دقیقه:ثانیه (مثلاً ۱:۱۵) بنویس.", "Song length: ${fmt((durSec * 1000).toLong())} — write the time as seconds (for example 35) or minutes:seconds (for example 1:15)."))
            addLabel(box, AppLang.t("شروع", "Start"))
            val start = addNumberField(box, AppLang.t("شروع", "Start"), "0")
            addLabel(box, AppLang.t("پایان", "End"))
            val end = addNumberField(box, AppLang.t("پایان", "End"), String.format(Locale.US, "%.1f", durSec))
            // ✅ دیگر به player مستقیم دسترسی نداریم
            val sameAsPlaying = currentIndex in tracks.indices && tracks[currentIndex] === t && StudioPlayback.prepared
            if (sameAsPlaying) {
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                r.addView(Button(this).apply {
                    text = AppLang.t("شروع = موقعیت پخش", "Start = playback position")
                    textSize = 11f
                    setOnClickListener {
                        try { start.setText(String.format(Locale.US, "%.1f", StudioPlayback.positionMs() / 1000.0)) } catch (_: Exception) {}
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(Button(this).apply {
                    text = AppLang.t("پایان = موقعیت پخش", "End = playback position")
                    textSize = 11f
                    setOnClickListener {
                        try { end.setText(String.format(Locale.US, "%.1f", StudioPlayback.positionMs() / 1000.0)) } catch (_: Exception) {}
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                box.addView(r)
            }
            addLabel(box, AppLang.t("محو ابتدا (ثانیه)", "Fade in (seconds)"))
            val fadeIn = addNumberField(box, AppLang.t("محو ابتدا", "Fade in"), "0")
            addLabel(box, AppLang.t("محو انتها (ثانیه)", "Fade out (seconds)"))
            val fadeOut = addNumberField(box, AppLang.t("محو انتها", "Fade out"), "0")
            val applyFx = CheckBox(this).apply { text = AppLang.t("اعمال افکت فعلی (${fx.title})", "Apply the current effect (${fx.title})"); isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle(AppLang.t("برش «${t.title}»", "Trim “${t.title}”")).setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton(AppLang.t("ساخت فایل", "Create file")) { _, _ ->
                    val a = parseSeconds(start.text.toString())
                    val b = parseSeconds(end.text.toString())
                    val fi = parseNumber(fadeIn.text.toString()) ?: 0.0
                    val fo = parseNumber(fadeOut.text.toString()) ?: 0.0
                    if (a == null || b == null || a < 0 || b <= a || (durSec > 0 && a >= durSec)) {
                        toast(AppLang.t("زمان شروع و پایان را درست وارد کن", "Enter the start and end time correctly")); return@setPositiveButton
                    }
                    val d = if (durSec > 0) min(b, durSec) - a else b - a
                    if (d <= 0.05) { toast(AppLang.t("بازهٔ برش خیلی کوتاه است", "The trim range is too short")); return@setPositiveButton }
                    val chain = ArrayList<String>()
                    if (fi > 0) chain.add(String.format(Locale.US, "afade=t=in:st=0:d=%.2f", min(fi, d)))
                    if (fo > 0) chain.add(String.format(Locale.US, "afade=t=out:st=%.2f:d=%.2f", max(0.0, d - fo), min(fo, d)))
                    if (applyFx.isChecked && hasEffect()) chain.add(effectChain())
                    val out = newOutput("cut")
                    val cmd = "-y -ss ${String.format(Locale.US, "%.3f", a)} -t ${String.format(Locale.US, "%.3f", d)} -i ${q(t.file.absolutePath)} -vn" +
                        filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath)
                    runFfmpeg(cmd, out, AppLang.t("برش آهنگ", "Trim a song"), d)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun mixDialog() {
        pickMany(AppLang.t("آهنگ‌ها برای میکس", "Songs to mix"), 2) { sel ->
            val box = dialogBox()
            val bars = ArrayList<SeekBar>()
            sel.forEach { t ->
                addLabel(box, AppLang.t("بلندی «${t.title}»", "Volume of “${t.title}”"))
                val sb = SeekBar(this).apply { max = 150; progress = 100 }
                bars.add(sb)
                box.addView(sb)
            }
            val applyFx = CheckBox(this).apply { text = AppLang.t("اعمال افکت فعلی (${fx.title})", "Apply the current effect (${fx.title})"); isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle(AppLang.t("میکس ${TehranTime.faDigits(sel.size.toString())} آهنگ", "Mix of ${TehranTime.faDigits(sel.size.toString())} songs"))
                .setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton(AppLang.t("ساخت میکس", "Create mix")) { _, _ ->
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
                    runFfmpeg("-y $inputs -filter_complex ${q(sb.toString())} -map ${q("[out]")} ${codecArgs()} ${q(out.absolutePath)}", out, AppLang.t("میکس", "Mix"), total)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun concatDialog() {
        pickMany(AppLang.t("آهنگ‌ها برای چسباندن (به ترتیب لیست)", "Songs to join (in list order)"), 2) { sel ->
            val box = dialogBox()
            addLabel(box, AppLang.t("ترتیب: ", "Order: ") + sel.joinToString(" ← ") { it.title })
            addLabel(box, AppLang.t("کراس‌فید بین آهنگ‌ها (ثانیه؛ ۰ یعنی بدون کراس‌فید)", "Crossfade between songs (seconds; 0 means no crossfade)"))
            val cross = addNumberField(box, AppLang.t("کراس‌فید", "Crossfade"), "3")
            val applyFx = CheckBox(this).apply { text = AppLang.t("اعمال افکت فعلی (${fx.title})", "Apply the current effect (${fx.title})"); isChecked = hasEffect(); visibility = if (hasEffect()) View.VISIBLE else View.GONE }
            box.addView(applyFx)
            AlertDialog.Builder(this).setTitle(AppLang.t("چسباندن آهنگ‌ها", "Join songs")).setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton(AppLang.t("ساخت فایل", "Create file")) { _, _ ->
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
                    runFfmpeg("-y $inputs -filter_complex ${q(sb.toString())} -map ${q("[out]")} ${codecArgs()} ${q(out.absolutePath)}", out, AppLang.t("چسباندن", "Join"), total)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun loopDialog() {
        pickOne(AppLang.t("آهنگ برای تکرار", "Song to repeat")) { t ->
            val box = dialogBox()
            addLabel(box, AppLang.t("چند بار پشت سر هم تکرار شود؟ (۲ تا ۵۰)", "How many times in a row? (2 to 50)"))
            val n = addNumberField(box, AppLang.t("تعداد", "Count"), "3")
            AlertDialog.Builder(this).setTitle(AppLang.t("تکرار «${t.title}»", "Repeat “${t.title}”")).setView(box)
                .setPositiveButton(AppLang.t("ساخت فایل", "Create file")) { _, _ ->
                    val times = (parseNumber(n.text.toString()) ?: 0.0).toInt()
                    if (times < 2 || times > 50) { toast(AppLang.t("عددی بین ۲ تا ۵۰ بنویس", "Enter a number between 2 and 50")); return@setPositiveButton }
                    val out = newOutput("loop")
                    val chain = ArrayList<String>()
                    if (hasEffect()) chain.add(effectChain())
                    val cmd = "-y -stream_loop ${times - 1} -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath)
                    runFfmpeg(cmd, out, AppLang.t("تکرار آهنگ", "Repeat a song"), max(t.durationMs, 1L) / 1000.0 * times)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun speedPitchDialog() {
        pickOne(AppLang.t("آهنگ برای تغییر سرعت/گام", "Song to change speed/pitch")) { t ->
            val box = dialogBox()
            val tempoLabel = addLabel(box, AppLang.t("سرعت: ۱٫۰۰×", "Speed: 1.00×"))
            val tempo = SeekBar(this).apply { max = 150; progress = 50 }
            box.addView(tempo)
            val pitchLabel = addLabel(box, AppLang.t("گام: ۰ نیم‌پرده", "Pitch: 0 semitones"))
            val pitch = SeekBar(this).apply { max = 24; progress = 12 }
            box.addView(pitch)
            fun upd() {
                tempoLabel.text = AppLang.t("سرعت: ", "Speed: ") + TehranTime.faDigits(String.format(Locale.US, "%.2f", 0.5 + tempo.progress / 100.0)) + "×"
                pitchLabel.text = AppLang.t("گام: ", "Pitch: ") + TehranTime.faDigits((pitch.progress - 12).toString()) + AppLang.t(" نیم‌پرده", " semitones")
            }
            val l = object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) = upd()
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            }
            tempo.setOnSeekBarChangeListener(l)
            pitch.setOnSeekBarChangeListener(l)
            addLabel(box, AppLang.t("گام بدون تغییر سرعت عوض می‌شود (مثل بالا و پایین‌بردن صدا).", "Pitch changes without changing speed (like raising and lowering the voice)."))
            AlertDialog.Builder(this).setTitle(AppLang.t("سرعت و گام «${t.title}»", "Speed and pitch of “${t.title}”")).setView(box)
                .setPositiveButton(AppLang.t("ساخت فایل", "Create file")) { _, _ ->
                    val tp = 0.5 + tempo.progress / 100.0
                    val st = pitch.progress - 12
                    if (st == 0 && kotlin.math.abs(tp - 1.0) < 0.001) { toast(AppLang.t("تغییری انتخاب نشده است", "No change selected")); return@setPositiveButton }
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
                    runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, AppLang.t("سرعت و گام", "Speed and pitch"), max(t.durationMs, 1L) / 1000.0 / tp)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun volumeDialog() {
        pickOne(AppLang.t("آهنگ برای تنظیم بلندی", "Song to adjust volume")) { t ->
            val box = dialogBox()
            val gainLabel = addLabel(box, AppLang.t("تقویت یا کاهش: ۰ دسی‌بل", "Boost or reduce: 0 dB"))
            val gain = SeekBar(this).apply { max = 40; progress = 20 }
            box.addView(gain)
            gain.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    gainLabel.text = AppLang.t("تقویت یا کاهش: ", "Boost or reduce: ") + TehranTime.faDigits((p - 20).toString()) + AppLang.t(" دسی‌بل", " dB")
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            val norm = CheckBox(this).apply { text = AppLang.t("نرمال‌سازی هوشمند بلندی (مناسب پخش یکنواخت)", "Smart loudness normalization (good for even playback)"); isChecked = true }
            box.addView(norm)
            AlertDialog.Builder(this).setTitle(AppLang.t("بلندی «${t.title}»", "Volume of “${t.title}”")).setView(box)
                .setPositiveButton(AppLang.t("ساخت فایل", "Create file")) { _, _ ->
                    val db = gain.progress - 20
                    val chain = ArrayList<String>()
                    if (db != 0) chain.add("volume=${db}dB")
                    if (norm.isChecked) chain.add("loudnorm=I=-16:TP=-1.5:LRA=11")
                    if (hasEffect()) chain.add(effectChain())
                    if (chain.isEmpty()) { toast(AppLang.t("تغییری انتخاب نشده است", "No change selected")); return@setPositiveButton }
                    val out = newOutput("volume")
                    runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, AppLang.t("تنظیم بلندی", "Adjust volume"), max(t.durationMs, 1L) / 1000.0)
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
        }
    }

    private fun reverseDialog() {
        pickOne(AppLang.t("آهنگ برای معکوس‌کردن", "Song to reverse")) { t ->
            if (t.durationMs > 15 * 60_000L) { toast(AppLang.t("برای آهنگ‌های بسیار طولانی معکوس‌کردن حافظه زیادی می‌خواهد", "Reversing very long songs needs a lot of memory")); return@pickOne }
            val chain = arrayListOf("areverse")
            if (hasEffect()) chain.add(effectChain())
            val out = newOutput("reverse")
            runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(chain) + " " + codecArgs() + " " + q(out.absolutePath), out, AppLang.t("معکوس", "Reverse"), max(t.durationMs, 1L) / 1000.0)
        }
    }

    private fun applyEffectDialog() {
        if (!hasEffect()) { toast(AppLang.t("ابتدا یک افکت انتخاب کن", "First choose an effect")); return }
        pickOne(AppLang.t("آهنگ برای اعمال افکت", "Song to apply the effect to")) { t ->
            val out = newOutput("fx")
            runFfmpeg("-y -i ${q(t.file.absolutePath)} -vn" + filterArg(listOf(effectChain())) + " " + codecArgs() + " " + q(out.absolutePath), out, AppLang.t("اعمال افکت", "Apply effect"), max(t.durationMs, 1L) / 1000.0)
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
        if (runningSession != null) { toast(AppLang.t("یک پردازش دیگر در حال انجام است", "Another process is running")); return }
        val box = dialogBox()
        val status = TextView(this).apply { text = AppLang.t("در حال انجام: $label…", "In progress: $label…"); textSize = 14f }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = totalSeconds <= 0 }
        box.addView(status)
        box.addView(bar)
        val dlg = AlertDialog.Builder(this).setTitle(AppLang.t("پردازش", "Processing")).setView(box).setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ ->
                val id = runningSession
                if (id != null && id > 0L) FFmpegKit.cancel(id) else cancelPending = true
            }
            .create()
        dlg.showPersian()
        runningSession = -1L
        cancelPending = false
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
                        if (cancelled) toast(AppLang.t("پردازش لغو شد", "Processing was canceled"))
                        else AlertDialog.Builder(this)
                            .setTitle(AppLang.t("پردازش ناموفق بود", "Processing failed"))
                            .setMessage(AppLang.t("قالب فایل یا ترکیب انتخاب‌شده قابل پردازش نبود.\n\nجزئیات فنی:\n$logTail", "The file format or the chosen combination couldn't be processed.\n\nTechnical details:\n$logTail"))
                            .setPositiveButton(AppLang.t("باشه", "OK"), null).showPersian()
                    }
                }
            }, { }, { st: Statistics ->
                if (totalSeconds > 0) {
                    val pct = ((st.time / 1000.0) / totalSeconds * 100.0).toInt().coerceIn(0, 100)
                    runOnUiThread { bar.progress = pct; status.text = AppLang.t("در حال انجام: $label — ${TehranTime.faDigits(pct.toString())}٪", "In progress: $label — ${TehranTime.faDigits(pct.toString())}%") }
                }
            })
            if (runningSession != null) runningSession = session.sessionId
            if (cancelPending) { try { FFmpegKit.cancel(session.sessionId) } catch (_: Exception) {} }
        } catch (e: Throwable) {
            runningSession = null
            try { dlg.dismiss() } catch (_: Exception) {}
            toast(AppLang.t("اجرای پردازش ممکن نشد: ${e.message}", "Starting the process wasn't possible: ${e.message}"))
        }
    }

    private fun onOutputReady(file: File, label: String) {
        val actions = arrayOf(AppLang.t("پخش و افزودن به کتابخانه", "Play and add to the library"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("ذخیره در پوشهٔ Music گوشی", "Save to the phone's Music folder"), AppLang.t("بستن", "Close"))
        AlertDialog.Builder(this).setTitle(AppLang.t("$label انجام شد", "$label done")).setMessage(AppLang.t("فایل: ${file.name}", "File: ${file.name}"))
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> addOutputToLibrary(file, true)
                    1 -> shareFile(file, "audio/*")
                    2 -> saveToMusicFolder(file)
                }
            }.showPersian()
    }

    /** خروجی‌های «ساخت آهنگ» به «آهنگ‌های من» و کتابخانه می‌روند. */
    private fun importComposerOutputs() {
        File(filesDir, "composer_outbox").listFiles()?.forEach { file ->
            // اول جابه‌جا می‌شود تا دوبار پردازش نشود
            val source = File(cacheDir, file.name)
            if (!file.renameTo(source)) return@forEach
            val named = newOutput("composition_" + source.nameWithoutExtension.takeLast(6))
            fun keepOriginal() {
                val copy = File(named.parentFile, named.nameWithoutExtension + "." + source.extension)
                try {
                    source.copyTo(copy, overwrite = true)
                    source.delete()
                    addOutputToLibrary(copy, false)
                } catch (_: Exception) {   // مثلاً حافظه پر است؛ برای بار بعد نگه داشته می‌شود
                    copy.delete(); source.renameTo(file)
                }
            }
            if (!source.name.startsWith("studio_")) keepOriginal()
            else FFmpegKit.executeAsync("-y -i " + q(source.path) + " " + codecArgs() + " " + q(named.path)) { session ->
                runOnUiThread {
                    if (ReturnCode.isSuccess(session.returnCode) && named.length() > 0) {
                        source.delete(); addOutputToLibrary(named, false)
                    } else keepOriginal()
                }
            }
        }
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
            toast(AppLang.t("افزودن به کتابخانه ممکن نشد", "Adding to the library wasn't possible"))
        }
    }

    private fun saveToMusicFolder(file: File) {
        if (Build.VERSION.SDK_INT < 29) {
            toast(AppLang.t("در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گوشی استفاده کن", "On this Android version use “Share” to save to the phone"))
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
            if (uri == null) { toast(AppLang.t("ذخیره ممکن نشد", "Saving wasn't possible")); return }
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            toast(AppLang.t("در پوشهٔ Music/PersianKeyboard ذخیره شد", "Saved in Music/PersianKeyboard"))
        } catch (e: Exception) {
            toast(AppLang.t("ذخیره ناموفق بود", "Saving failed"))
        }
    }

    private fun showMyMusic() {
        val files = (savedDir.listFiles() ?: emptyArray()).filter { it.isFile && it.length() > 0 }.sortedByDescending { it.lastModified() }
        if (files.isEmpty()) { toast(AppLang.t("هنوز آهنگی نساخته‌ای", "You haven't made any song yet")); return }
        AlertDialog.Builder(this).setTitle(AppLang.t("آهنگ‌های من", "My songs")).setItems(files.map { it.name }.toTypedArray()) { _, which ->
            val f = files[which]
            val actions = arrayOf(AppLang.t("پخش و افزودن به کتابخانه", "Play and add to the library"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("ذخیره در پوشهٔ Music گوشی", "Save to the phone's Music folder"), AppLang.t("تغییر نام", "Rename"), AppLang.t("حذف", "Delete"))
            AlertDialog.Builder(this).setTitle(f.name).setItems(actions) { _, action ->
                when (action) {
                    0 -> addOutputToLibrary(f, true)
                    1 -> shareFile(f, "audio/*")
                    2 -> saveToMusicFolder(f)
                    3 -> {
                        val input = EditText(this).apply { setText(f.nameWithoutExtension); setSingleLine(true) }
                        AlertDialog.Builder(this).setTitle(AppLang.t("تغییر نام", "Rename")).setView(input)
                            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                                val n = input.text.toString().trim().replace(Regex("[\\\\/:*?\"<>|']"), "_")
                                if (n.isNotEmpty()) {
                                    val dst = File(savedDir, n + "." + f.extension)
                                    if (dst.exists()) toast(AppLang.t("فایلی با این نام هست", "A file with this name exists")) else if (!f.renameTo(dst)) toast(AppLang.t("تغییر نام ممکن نشد", "Renaming wasn't possible"))
                                }
                            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
                    }
                    4 -> AlertDialog.Builder(this).setMessage(AppLang.t("این آهنگ حذف شود؟", "Delete this song?"))
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> if (f.delete()) toast(AppLang.t("حذف شد", "Deleted")) }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
                }
            }.showPersian()
        }.setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
    }

    private fun shareFile(file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک آهنگ", "Share song")))
        } catch (_: Exception) {
            toast(AppLang.t("اشتراک‌گذاری انجام نشد", "Sharing wasn't possible"))
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        if (StudioPlayback.ui === playbackUi) StudioPlayback.ui = null
        // ✅ فقط اگر واقعاً بسته می‌شود (نه چرخش صفحه)، FFmpeg را لغو کن
        if (!isChangingConfigurations) {
            runningSession?.let { try { FFmpegKit.cancel(it) } catch (_: Exception) {} }
        }
        StudioPlayback.onHostDestroyed(isFinishing, isChangingConfigurations)
        super.onDestroy()
    }
}
