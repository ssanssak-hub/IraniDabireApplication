package com.example.persianfontkeyboard

import androidx.activity.ComponentActivity
import com.example.persianfontkeyboard.assistant.AssistantCore
import com.example.persianfontkeyboard.assistant.DictationTarget
import com.example.persianfontkeyboard.assistant.VoiceCommand
import com.example.persianfontkeyboard.assistant.VoiceScreen
import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.io.File

/** «ساخت آهنگ و نما با ابزارها» */
class ComposerStudioActivity : ComponentActivity(), VoiceScreen {
    private val DEFAULT_FONT = "https://raw.githubusercontent.com/mrbumpy409/GeneralUser-GS/" +
        "97049183643d5fc5a9322a69c5b09efb667c6c3a/GeneralUser-GS.sf2"
    private val engine = ComposerEngine()
    @Volatile private var inst = Inst.PIANO
    private var scale = 0
    private var octave = 0
    private var backing: MediaPlayer? = null
    private var backingFile: File? = null
    private lateinit var pad: InstrumentView
    private var instrumentSpinner: Spinner? = null
    private lateinit var tempoBar: SeekBar
    private lateinit var toolsScroll: ScrollView
    private var timeline: TimelineDialog? = null
    private val lessonHandler = android.os.Handler(android.os.Looper.getMainLooper())
    // از دستور صوتیِ «برو به ساخت آهنگ» مسیر کتابخانه فرستاده نمی‌شود؛ همان پوشهٔ استودیو
    private val libraryDir get() = intent.getStringExtra("import_dir")?.let { File(it) }
        ?: File(getExternalFilesDir(null) ?: filesDir, "audio_sources")

    // فواصل بر حسب ربع‌پرده (تقریب رایج دستگاه‌ها)
    private val scales = listOf(
        "کروماتیک" to (0 until 24 step 2).toList(),
        "ماهور" to listOf(0, 4, 8, 10, 14, 18, 22), "شور" to listOf(0, 3, 6, 10, 14, 16, 20),
        "همایون" to listOf(0, 3, 8, 10, 14, 16, 20), "سه‌گاه" to listOf(0, 3, 7, 11, 14, 17, 21),
        "چهارگاه" to listOf(0, 3, 8, 10, 14, 17, 22), "نوا" to listOf(0, 4, 6, 10, 14, 17, 20),
        "راست‌پنجگاه" to listOf(0, 4, 8, 10, 14, 18, 20), "اصفهان" to listOf(0, 4, 6, 10, 14, 17, 22)
    )
    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        title = AppLang.t("ساخت آهنگ و نما با ابزارها", "Compose with instruments")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        fun row() = LinearLayout(this).also { root.addView(it) }
        fun button(r: LinearLayout, text: String, onClick: () -> Unit) = r.addView(Button(this).apply {
            this.text = text; textSize = 12f; setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        fun spinner(r: LinearLayout, items: List<String>, onPick: (Int) -> Unit) = r.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@ComposerStudioActivity, android.R.layout.simple_spinner_dropdown_item, items)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = onPick(i)
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))

        val top = row()
        spinner(top, Inst.values().map { AppLang.t(it.fa, it.en) }) { inst = Inst.values()[it]; pad.invalidate() }
        instrumentSpinner = top.getChildAt(0) as Spinner
        spinner(top, scales.map { it.first }) { scale = it; pad.invalidate() }
        val a = row()
        button(a, "● ضبط") { startRecord() }
        button(a, "▶ پخش") { playAll() }
        button(a, "■ توقف") { halt() }
        button(a, "↶ واگرد") { engine.undo() }
        val b = row()
        button(b, "اکتاو −") { if (octave > -2) octave--; pad.invalidate() }
        button(b, "اکتاو +") { if (octave < 2) octave++; pad.invalidate() }
        button(b, "مترونوم") { engine.metronome = !engine.metronome }
        button(b, "اکو") { engine.mixer.echoAmount = if (engine.mixer.echoAmount > 0f) 0f else 0.2f }
        val tempo = TextView(this).apply { text = "سرعت: ۹۰"; setPadding(24, 0, 24, 0) }
        root.addView(tempo)
        root.addView(SeekBar(this).apply {
            tempoBar = this
            max = 140; progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    engine.bpm = p + 40; tempo.text = "سرعت: " + TehranTime.faDigits((p + 40).toString())
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        val c = row()
        button(c, "آهنگ زمینه") { pickBacking() }
        button(c, "ارسال به استودیو") { chooseExport() }
        button(c, "خروجی MIDI") { export(true) }
        button(row(), "🎼 پیانو‌رول (ویرایش نت‌ها)") { showRoll() }
        button(row(), "🎚 میکسر") { showMixer() }
        val extra = row()
        button(extra, "🥁 ریتم آماده") { showPatterns() }
        extra.addView(CheckBox(this).apply {
            text = "ریز (نگه‌داشتن پد)"
            setOnCheckedChangeListener { _, on -> pad.riz = on; releaseAll() }
        })
        val vocal = row()
        button(vocal, "🎤 ضبط / پایان ضبط خواننده") { toggleVocal() }
        engine.load(projectFile())
        loadTempo()
        loadMixer()
        button(row(), "📁 پروژه‌ها") { showProjects() }
        pad = InstrumentView(this, { inst }, { scales[scale].second }, { octave }) { i, p ->
            p.forEach { engine.hit(i, it) }
            if (pad.target != null && pad.target in p) nextLesson()
        }
        val pro = row()
        button(pro, "🎛 کوک دلخواه") { showTuning() }
        button(pro, "خروجی جدای سازها") { exportStems() }
        loadTuning()
        val temp = applicationContext.cacheDir   // بدون نگه‌داشتن ارجاع به صفحه
        Samples.decode = { source, rate ->
            val raw = File.createTempFile("pcm", ".raw", temp)
            try {
                com.arthenica.ffmpegkit.FFmpegKit.execute("-y -i \"${source.path}\" -f s16le -ac 1 -ar $rate \"${raw.path}\"")
                val bytes = java.nio.ByteBuffer.wrap(raw.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                ShortArray(bytes.remaining()).also { bytes.get(it) }
            } finally { raw.delete() }
        }
        button(row(), "✨ جلوه‌ها و استریو") { showEffects() }
        button(row(), "🛒 فروشگاه ساز") { showStore() }
        button(row(), "📦 ساز SFZ (فایل زیپ) برای ساز فعلی") { showSfz() }
        loadEffects()
        applyLiveFx()
        intent.getStringExtra("backing")?.let { backingFile = File(it); toast("روی این آهنگ بسازید: ● ضبط") }
        val learn = row()
        button(learn, "🎓 آموزش") { startLesson(Practice.melody(scales[scale].second, lessonBase())) }
        button(learn, "🎤 زمزمه به نت") { hum() }
        val more = row()
        button(more, "📖 تمرین دستگاه") { showDastgah() }
        button(more, "🤝 همراهی خودکار") {
            val added = Practice.accompany(engine.notes(), engine.barFrames(), engine.stepFrames(), scales[scale].second.size < 12)
            if (added.isEmpty()) toast("اول یک ملودی ضبط کنید") else { engine.addNotes(added); engine.play() }
        }
        button(row(), "🪶 شعر به آهنگ") {
            PoemMelody.dialog(this) { text ->
                val added = PoemMelody.notes(text, Practice.melody(scales[scale].second, lessonBase()), inst, engine.stepFrames())
                if (added.isNotEmpty()) { engine.addNotes(added); engine.play() }
                added
            }
        }
        button(row(), "🎞 تایم‌لاین، اتوماسیون و Bus") {
            showTimeline()
        }
        fun check(r: LinearLayout, label: String, set: (Boolean) -> Unit) = r.addView(CheckBox(this).apply {
            text = label; setOnCheckedChangeListener { _, on -> set(on) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val opts = row()
        check(opts, "تکرار") { engine.loop = it }
        check(opts, "شمارش") { engine.countIn = it }
        check(opts, "محو") { engine.fade = it }
        val arrange = row()
        spinner(arrange, listOf("۴ ضرب", "۳ ضرب", "۲ ضرب", "۶ ضرب")) { engine.beatsPerBar = listOf(4, 3, 2, 6)[it] }
        button(arrange, "دوبرابر کردن") { engine.duplicate() }
        button(arrange, "طبیعی‌سازی") { engine.humanize() }
        for (i in Inst.values()) loadSfz(i, fontPrefs().getString("sfz_${i.name}", null))
        button(row(), "🎹 صدای واقعی سازها (SoundFont)") { showFonts() }
        selectFont(fontPrefs().getString("file", null))
        val tech = row()
        spinner(tech, listOf("بدون تکنیک", "ویبراتو", "کشیدن سیم (bend)", "اسلاید")) { engine.fx = it }
        button(tech, "🗣 فرمان صوتی") { listen() }
        // تنظیمات اضافه پنهان می‌شوند تا ساز بزرگ دیده شود
        // داخل ScrollView تا همهٔ دکمه‌ها در دسترس بمانند؛ کلید نمایش/پنهان بالای آن است
        val tools = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        (2 until root.childCount).map { root.getChildAt(it) }.forEach { root.removeView(it); tools.addView(it) }
        toolsScroll = ScrollView(this).apply { addView(tools); visibility = View.GONE }
        val bar = row().apply { tag = "voice_mic_row" }   // دکمهٔ دستیار اینجا می‌نشیند، نه روی ساز
        button(bar, "⚙ ابزارها (نمایش / پنهان)") { toggleTools() }
        root.addView(toolsScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun startRecord() {
        engine.record()
        val wait = if (engine.countIn) engine.barFrames() * 1000 / 44100 else 0L
        pad.postDelayed({ if (engine.recording) startBacking() }, wait)
    }
    private fun playAll() { engine.play(); startBacking() }
    private fun halt() { finishVocal(); engine.stop(); stopBacking() }
    private fun toggleTools() {
        toolsScroll.visibility = if (toolsScroll.visibility == View.GONE) View.VISIBLE else View.GONE
    }
    private fun showTimeline() {
        halt()
        timeline = TimelineDialog(this, engine, libraryDir) { applyLiveFx() }.also { it.show() }
    }
    private fun selectInstrument(i: Inst) { inst = i; instrumentSpinner?.setSelection(i.ordinal); pad.invalidate() }

    // ───── دستیار صوتی ─────
    override val voiceTarget = object : DictationTarget {
        override fun insert(text: String, glue: Boolean): Unit = error("در این صفحه متنی نوشته نمی‌شود")
        override fun undo(): Boolean = engine.canUndo().also { if (it) engine.undo() }
    }

    override fun voiceCommands(): List<VoiceCommand> {
        // بدون فاصله مقایسه می‌شود تا «سه‌تار»، «سه تار» و «سهتار» یکی باشند
        fun plain(s: String) = AssistantCore.normalize(s).replace(" ", "")
        fun command(id: String, vararg phrases: String, run: () -> String): VoiceCommand {
            val said = phrases.map { plain(it) }.toSet()
            return VoiceCommand(id, phrases.first(), matches = { _, t -> t.replace(" ", "") in said }, run = run)
        }
        fun tempo(change: Int): String { tempoBar.progress += change; return "سرعت ${engine.bpm}" }
        fun shiftOctave(change: Int): String {
            octave = (octave + change).coerceIn(-2, 2); pad.invalidate(); return "اکتاو $octave"
        }
        return listOf(
            command("record", "ضبط کن", "ضبط", "شروع ضبط") { startRecord(); "ضبط شروع شد" },
            command("play", "پخش کن", "پخش") { playAll(); "پخش شد" },
            command("stop", "توقف کن", "توقف", "قطعش کن") { halt(); "متوقف شد" },
            command("undo", "واگرد", "واگرد کن") { if (voiceTarget.undo()) "واگرد شد" else "چیزی برای واگرد نیست" },
            command("faster", "تندتر", "سریع تر") { tempo(5) },
            command("slower", "کندتر", "آهسته تر") { tempo(-5) },
            command("octaveUp", "اکتاو بالا") { shiftOctave(1) },
            command("octaveDown", "اکتاو پایین") { shiftOctave(-1) },
            command("metronome", "مترونوم") {
                engine.metronome = !engine.metronome
                if (engine.metronome) "مترونوم روشن شد" else "مترونوم خاموش شد"
            },
            command("vocal", "ضبط خواننده", "ضبط صدا", "پایان ضبط خواننده") { toggleVocal(); "باشه" },
            command("tools", "ابزارها", "ابزارها را نشان بده", "ابزارها را ببند") { toggleTools(); "باشه" },
            command("roll", "پیانو رول", "ویرایش نت ها") { showRoll(); "باز کردم" },
            command("mixer", "میکسر") { showMixer(); "باز کردم" },
            command("timeline", "تایم لاین") { showTimeline(); "باز کردم" },
            command("backing", "آهنگ زمینه") { pickBacking(); "انتخاب کنید" },
            command("export", "ارسال به استودیو", "خروجی بگیر") { chooseExport(); "قالب را انتخاب کنید" }
        ) + Inst.values().map { i ->
            val names = listOf(i.fa, "ساز ${i.fa}", "${i.fa} را بیاور", "${i.fa} رو بیار") +
                if (i == Inst.DRUMS) listOf("درام") else emptyList()
            command("inst:${i.name}", *names.toTypedArray()) { selectInstrument(i); "ساز ${i.fa} انتخاب شد" }
        }
    }

    private fun tempoKey() = "bpm_" + projectName()
    private fun saveTempo() = projectPrefs().edit().putInt(tempoKey(), engine.bpm).apply()
    private fun loadTempo() { tempoBar.progress = projectPrefs().getInt(tempoKey(), 90) - 40; engine.bpm = tempoBar.progress + 40 }

    private fun projectPrefs() = getSharedPreferences("composer_projects", Context.MODE_PRIVATE)
    private fun projectName() = projectPrefs().getString("name", "project") ?: "project"
    private fun projectFile(name: String = projectName()) = File(filesDir, "composer_$name.csv")

    private fun openProject(name: String) {
        engine.stop(); stopBacking()
        try {
            engine.save(projectFile())
            saveTempo()
            val f = projectFile(name)
            if (!f.exists()) f.writeText("")
            engine.load(f)
            projectPrefs().edit().putString("name", name).apply()
            loadTempo()
            toast("پروژه: $name")
        } catch (_: Exception) { toast("باز کردن پروژه ممکن نشد") }
    }

    private fun showProjects() {
        val names = (filesDir.listFiles() ?: emptyArray())
            .filter { it.name.startsWith("composer_") && it.name.endsWith(".csv") }
            .map { it.name.removePrefix("composer_").removeSuffix(".csv") }.sorted()
        android.app.AlertDialog.Builder(this)
            .setTitle("پروژه‌ی فعلی: " + projectName())
            .setItems(names.toTypedArray()) { _, i -> openProject(names[i]) }
            .setPositiveButton("پروژه‌ی جدید") { _, _ ->
                val input = EditText(this)
                android.app.AlertDialog.Builder(this).setTitle("نام پروژه").setView(input)
                    .setPositiveButton("ساخت") { _, _ ->
                        val n = input.text.toString().replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40)
                        if (n.isNotEmpty()) openProject(n)
                    }.show()
            }.show()
    }

    private fun mixerPrefs() = getSharedPreferences("composer_mixer", Context.MODE_PRIVATE)

    private fun loadMixer() {
        val p = mixerPrefs(); val m = engine.mixer
        for (i in Inst.values()) {
            m.volume[i.ordinal] = p.getFloat("vol_${i.name}", 1f)
            m.send[i.ordinal] = p.getFloat("send_${i.name}", 1f)
            m.mute[i.ordinal] = p.getBoolean("mute_${i.name}", false)
            m.solo[i.ordinal] = p.getBoolean("solo_${i.name}", false)
        }
    }

    private fun saveMixer() {
        val e = mixerPrefs().edit(); val m = engine.mixer
        for (i in Inst.values()) {
            e.putFloat("vol_${i.name}", m.volume[i.ordinal])
            e.putFloat("send_${i.name}", m.send[i.ordinal])
            e.putBoolean("mute_${i.name}", m.mute[i.ordinal])
            e.putBoolean("solo_${i.name}", m.solo[i.ordinal])
        }
        e.apply()
    }

    private fun showMixer() {
        val m = engine.mixer
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        for (i in Inst.values()) {
            val n = i.ordinal
            val head = LinearLayout(this)
            head.addView(TextView(this).apply { text = AppLang.t(i.fa, i.en); textSize = 15f },
                LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(CheckBox(this).apply {
                text = "قطع"; isChecked = m.mute[n]
                setOnCheckedChangeListener { _, on -> m.mute[n] = on }
            })
            head.addView(CheckBox(this).apply {
                text = "تک"; isChecked = m.solo[n]
                setOnCheckedChangeListener { _, on -> m.solo[n] = on }
            })
            box.addView(head)
            box.addView(TextView(this).apply { text = "سهم اکو (لغزنده‌ی بالا) و بلندی (پایین)" })
            box.addView(SeekBar(this).apply {
                max = 100; progress = (m.send[n] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { m.send[n] = p / 100f }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
            box.addView(SeekBar(this).apply {
                max = 150; progress = (m.volume[n] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { m.volume[n] = p / 100f }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("میکسر")
            .setView(ScrollView(this).apply { addView(box) })
            .setNeutralButton("▶ پخش") { _, _ -> engine.play() }
            .setPositiveButton("بستن", null)
            .setOnDismissListener { saveMixer() }
            .show()
    }

    private fun releaseAll() { if (::pad.isInitialized) pad.releaseAll() }

    /** چهار میزان از ریتم انتخابی به کار اضافه می‌شود. */
    private fun showPatterns() {
        fun hits(pitch: Int, vararg steps: Int) = steps.map { it to pitch }
        val patterns = listOf(
            Triple("پاپ ۴/۴", hits(36, 0, 8) + hits(38, 4, 12) + hits(42, 0, 2, 4, 6, 8, 10, 12, 14), 16),
            Triple("رقص ۴/۴", hits(36, 0, 4, 8, 12) + hits(39, 4, 12) + hits(46, 2, 6, 10, 14), 16),
            Triple("تنبک ۶/۸", hits(63, 0, 6) + hits(64, 2, 4, 8, 10), 12),
            Triple("تنبک ۲/۴", hits(63, 0, 6) + hits(64, 3, 4), 8)
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("ریتم آماده")
            .setItems(patterns.map { it.first }.toTypedArray()) { _, i ->
                engine.addPattern(patterns[i].second, patterns[i].third, 4)
                engine.play(); startBacking()
            }.show()
    }

    private var recorder: android.media.MediaRecorder? = null
    private val vocalTemp get() = File(cacheDir, "vocal.m4a")

    /** صدای خواننده جدا ضبط می‌شود و به کتابخانهٔ استودیو می‌رود. با هدفون بهتر است. */
    @Suppress("DEPRECATION")
    private fun toggleVocal() {
        if (recorder != null) { finishVocal(); engine.stop(); stopBacking(); return }
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(mic), 7); return
        }
        val r = android.media.MediaRecorder()
        try {
            r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(128000)
            r.setOutputFile(vocalTemp.path)
            r.prepare(); r.start()
            recorder = r
            engine.play(); startBacking(); toast("در حال ضبط صدا…")
        } catch (_: Exception) { r.release(); toast("میکروفون در دسترس نیست") }
    }

    private fun finishVocal() {
        val r = recorder ?: return
        recorder = null
        try {
            r.stop()
            val dir = File(filesDir, "composer_outbox").apply { mkdirs() }
            vocalTemp.renameTo(File(dir, "vocal_${System.currentTimeMillis()}.m4a"))
            toast("صدا ضبط شد؛ در کتابخانهٔ استودیو می‌بینی")
        } catch (_: Exception) { toast("ضبط خیلی کوتاه بود") }
        r.release()
    }

    private val midi by lazy {
        MidiInput(this, { n, v, ch -> engine.hit(inst, n.toFloat(), v / 127f, ch) }, { ch, semis -> engine.bend(ch, semis) }, { pedal, pressure ->
            pedal?.let { engine.sustain = it }
            pressure?.let { engine.mixer.pressure = it }
        }, { toast("کیبورد وصل شد: $it") })
    }

    private fun tuningPrefs() = getSharedPreferences("composer_tuning", Context.MODE_PRIVATE)

    private fun loadTuning() {
        val p = tuningPrefs()
        for (i in Inst.values()) for (n in 0..11) engine.mixer.cents[i.ordinal][n] = p.getFloat("${i.name}_$n", 0f)
    }

    private fun showTuning() {
        val who = inst
        if (who == Inst.DRUMS) { toast("درام کوک نمی‌شود"); return }
        val values = engine.mixer.cents[who.ordinal]
        val names = listOf("دو", "دو♯", "ر", "ر♯", "می", "فا", "فا♯", "سل", "سل♯", "لا", "لا♯", "سی")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        val bars = names.mapIndexed { n, name ->
            val label = TextView(this)
            fun show() { label.text = "$name: ${values[n].toInt()} سنت" }
            val bar = SeekBar(this).apply {
                max = 100; progress = values[n].toInt() + 50
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { values[n] = (p - 50).toFloat(); show() }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) { engine.hit(who, 60f + who.shift + n) }
                })
            }
            show(); box.addView(label); box.addView(bar)
            bar
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("کوک " + who.fa)
            .setView(ScrollView(this).apply { addView(box) })
            .setNeutralButton("صفر کردن", null)
            .setPositiveButton("بستن", null)
            .setOnDismissListener {
                val edit = tuningPrefs().edit()
                for (n in 0..11) edit.putFloat("${who.name}_$n", values[n])
                edit.apply()
            }
            .show()
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener { bars.forEach { it.progress = 50 } }
    }

    private fun exportStems() {
        engine.stop(); stopBacking()
        val used = engine.notes().map { it.inst }.distinct()
        if (used.isEmpty()) { toast("اول چیزی ضبط کن"); return }
        val dir = File(getExternalFilesDir(null) ?: filesDir, "stems_${System.currentTimeMillis()}")
        Thread {
            val msg = try {
                dir.mkdirs()
                used.forEach { engine.exportWav(File(dir, "${it.name.lowercase()}.wav"), it) }
                "ذخیره شد: ${dir.path}"
            } catch (_: Exception) { "ذخیره ممکن نشد" }
            runOnUiThread { toast(msg) }
        }.start()
    }

    /** مثال: «سه‌تار»، «ضبط»، «پخش»، «توقف». */
    private fun listen() {
        val request = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
        try { startActivityForResult(request, 8) } catch (_: Exception) { toast("تشخیص گفتار روی گوشی نیست") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 9) {
            val uri = data?.data ?: return
            val raw = FontManager.queryDisplayName(this, uri) ?: "imported.sf2"
            val name = fontName(raw.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_"))
            install(name) { contentResolver.openInputStream(uri) }
            return
        }
        if (requestCode == 10) { data?.data?.let { importSfz(it) }; return }
        if (requestCode != 8) return
        val said = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        fun plain(s: String) = s.replace("\u200c", "").replace(" ", "")
        val text = plain(said)
        // نام بلندتر اول، تا «سه‌تار» با «تار» اشتباه نشود
        val found = Inst.values().sortedByDescending { it.fa.length }.firstOrNull { plain(it.fa) in text }
        if (found != null) {
            inst = found
            instrumentSpinner?.setSelection(found.ordinal); pad.invalidate()
        }
        // منتظر می‌ماند تا صفحه دوباره فعال و موتور صدا روشن شود
        pad.post {
            if ("توقف" in text) { engine.stop(); stopBacking() }
            else if ("ضبط" in text) { engine.record(); startBacking() }
            else if ("پخش" in text) { engine.play(); startBacking() }
        }
        toast(said)
    }

    private fun fontPrefs() = getSharedPreferences("composer_fonts", Context.MODE_PRIVATE)
    private fun fontDir() = File(filesDir, "soundfonts").apply { mkdirs() }

    private fun selectFont(name: String?) {
        fontPrefs().edit().putString("file", name).apply()
        if (name == null) { engine.mixer.font = null; return }
        Thread {
            try { engine.mixer.font = SoundFont(File(fontDir(), name)) }
            catch (_: Exception) { runOnUiThread { toast("این فایل SoundFont باز نشد") } }
        }.start()
    }

    private fun showFonts() {
        val files = (fontDir().listFiles() ?: emptyArray()).filter { it.name.endsWith(".sf2") || it.name.endsWith(".sf3") }.map { it.name }.sorted()
        val items = listOf("صدای ساختگی (بدون فایل)", "دانلود GeneralUser GS (حدود ۳۰ مگابایت، گیت‌هاب)",
            "دانلود از لینک دلخواه (گیت‌هاب، هاگینگ‌فیس…)", "افزودن فایل sf2 یا sf3 از گوشی") + files
        android.app.AlertDialog.Builder(this).setTitle("صدای سازها").setItems(items.toTypedArray()) { _, i ->
            when (i) {
                0 -> selectFont(null)
                1 -> download(DEFAULT_FONT)
                2 -> {
                    val input = EditText(this).apply { hint = "https://….sf2 / .sf3" }
                    android.app.AlertDialog.Builder(this).setTitle("لینک مستقیم").setView(input)
                        .setPositiveButton("دانلود") { _, _ -> download(input.text.toString().trim()) }.show()
                }
                3 -> startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*"), 9)
                else -> selectFont(items[i])
            }
        }.show()
    }

    private fun fetch(url: String): java.io.InputStream =
        java.net.URL(url).openConnection().apply { connectTimeout = 15_000; readTimeout = 30_000 }.getInputStream()

    private fun download(url: String) {
        if (!url.startsWith("https://")) { toast("لینک باید با https شروع شود"); return }
        val name = fontName(url.substringBefore('?').substringAfterLast('/'))
        toast("دانلود شروع شد…")
        install(name) { fetch(url) }
    }

    /** اول در فایل موقت ذخیره و بررسی می‌شود تا فایل ناقص نماند. */
    private fun install(name: String, open: () -> java.io.InputStream?) {
        Thread {
            val temp = File(fontDir(), "$name.part")
            val ok = try {
                open()!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
                SoundFont(temp)
                temp.renameTo(File(fontDir(), name))
            } catch (_: Exception) { false }
            if (!ok) temp.delete()
            runOnUiThread {
                if (ok) { selectFont(name); toast("آماده شد: $name") } else toast("فایل SoundFont معتبر دریافت نشد")
            }
        }.start()
    }

    private fun fontName(raw: String): String {
        val ext = if (raw.lowercase().endsWith(".sf3")) ".sf3" else ".sf2"
        return raw.substringBeforeLast('.').take(60) + ext
    }

    private fun loadSfz(i: Inst, path: String?) {
        engine.mixer.sfz[i.ordinal] = try { path?.let { SfzBank(File(it)) } } catch (_: Exception) { null }
    }

    private fun showSfz() {
        val who = inst
        android.app.AlertDialog.Builder(this).setTitle("SFZ برای " + who.fa)
            .setPositiveButton("انتخاب زیپ") { _, _ ->
                startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*"), 10)
            }
            .setNegativeButton("از لینک زیپ") { _, _ ->
                val input = EditText(this).apply { hint = "https://….zip" }
                android.app.AlertDialog.Builder(this).setTitle("لینک مستقیم زیپ SFZ").setView(input)
                    .setPositiveButton("دانلود") { _, _ ->
                        val url = input.text.toString().trim()
                        if (url.startsWith("https://")) installSfz(who) { fetch(url) }
                        else toast("لینک باید با https شروع شود")
                    }.show()
            }
            .setNeutralButton("حذف SFZ این ساز") { _, _ ->
                fontPrefs().edit().remove("sfz_${who.name}").apply(); loadSfz(who, null)
            }.show()
    }

    private fun importSfz(uri: android.net.Uri) = installSfz(inst) { contentResolver.openInputStream(uri)!! }

    private fun installSfz(who: Inst, open: () -> java.io.InputStream) {
        toast("در حال دریافت و باز کردن زیپ…")
        Thread {
            val dir = File(fontDir(), "sfz_${System.currentTimeMillis()}")
            val msg = try {
                java.util.zip.ZipInputStream(open()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val out = File(dir, entry.name)
                        if (entry.isDirectory || !out.canonicalPath.startsWith(dir.canonicalPath + File.separator)) continue
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
                // فایل‌های ‎_map‎ تکه‌های include هستند، نه ساز کامل
                val found = dir.walk().filter { it.extension.equals("sfz", true) && !it.nameWithoutExtension.endsWith("_map") }
                    .sortedBy { it.name }.toList()
                require(found.isNotEmpty())
                runOnUiThread { pickSfz(who, found) }
                "یک برنامهٔ صدا انتخاب کنید"
            } catch (_: Exception) { dir.deleteRecursively(); "زیپ معتبر SFZ دریافت نشد" }
            runOnUiThread { toast(msg) }
        }.start()
    }

    private fun pickSfz(who: Inst, files: List<File>) {
        if (isFinishing || isDestroyed) return
        android.app.AlertDialog.Builder(this).setTitle("صدای " + who.fa)
            .setItems(files.map { it.nameWithoutExtension }.toTypedArray()) { _, i ->
                try {
                    SfzBank(files[i])
                    fontPrefs().edit().putString("sfz_${who.name}", files[i].path).apply()
                    loadSfz(who, files[i].path); toast("آماده شد")
                } catch (_: Exception) { toast("این فایل SFZ پشتیبانی نشد") }
            }.show()
    }

    private class Pack(val title: String, val url: String, val sfzFor: Inst? = null)

    /** منابع بررسی‌شده با مجوز مشخص. */
    private val packs = listOf(
        Pack("FluidR3Mono GM (SF3، همهٔ سازها، ۱۵ مگابایت، MIT)",
            "https://raw.githubusercontent.com/musescore/MuseScore/2.1/share/sound/FluidR3Mono_GM.sf3"),
        Pack("پیانوی برقی jRhodes3c (SFZ، ۱۸ مگابایت، CC BY 4.0 با ذکر نام J. Learman)",
            "https://codeload.github.com/sfzinstruments/jlearman.jRhodes3c/zip/refs/heads/master", Inst.ELECTRIC),
        Pack("کنترباس Meatbass (SFZ، ۲۵۵ مگابایت، CC0)",
            "https://codeload.github.com/sfzinstruments/karoryfer.meatbass/zip/refs/heads/master", Inst.BASS))

    private fun showStore() {
        android.app.AlertDialog.Builder(this).setTitle("فروشگاه ساز (رایگان)")
            .setItems(packs.map { it.title }.toTypedArray()) { _, i ->
                val pack = packs[i]
                val who = pack.sfzFor
                if (who == null) download(pack.url)
                else installSfz(who) { fetch(pack.url) }
            }.show()
    }

    private fun effectPrefs() = getSharedPreferences("composer_effects", Context.MODE_PRIVATE)

    private fun loadEffects() {
        val p = effectPrefs(); val m = engine.mixer
        m.reverb = p.getFloat("reverb", 0f); m.bass = p.getFloat("bass", 0f)
        m.treble = p.getFloat("treble", 0f); m.compress = p.getBoolean("compress", false)
        for (i in Inst.values()) m.pan[i.ordinal] = p.getFloat("pan_${i.name}", 0f)
    }

    private fun showEffects() {
        val m = engine.mixer; val who = inst
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        fun slider(name: String, min: Int, value: Float, set: (Float) -> Unit) {
            box.addView(TextView(this).apply { text = name })
            box.addView(SeekBar(this).apply {
                max = 100 - min; progress = (value * 100).toInt() - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = set((p + min) / 100f)
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
        }
        slider("ریورب", 0, m.reverb) { m.reverb = it }
        slider("بم", -100, m.bass) { m.bass = it }
        slider("زیر", -100, m.treble) { m.treble = it }
        slider("چپ ↔ راست: " + who.fa + " (خروجی استریو)", -100, m.pan[who.ordinal]) { m.pan[who.ordinal] = it }
        box.addView(CheckBox(this).apply {
            text = "کمپرسور"; isChecked = m.compress
            setOnCheckedChangeListener { _, on -> m.compress = on }
        })
        android.app.AlertDialog.Builder(this).setTitle("جلوه‌ها").setView(box).setPositiveButton("بستن", null)
            .setOnDismissListener {
                effectPrefs().edit().putFloat("reverb", m.reverb).putFloat("bass", m.bass).putFloat("treble", m.treble)
                    .putBoolean("compress", m.compress).putFloat("pan_${who.name}", m.pan[who.ordinal]).apply()
            }.show()
    }

    private fun chooseExport() {
        android.app.AlertDialog.Builder(this)
            .setItems(arrayOf("قالب خروجی استودیو (استریو)", "WAV تک‌کاناله", "WAV استریو", "MP3 استریو")) { _, i ->
                if (i == 1) export(false) else exportStereo(i == 3, studio = i == 0)
            }
            .show()
    }

    private fun exportStereo(mp3: Boolean, studio: Boolean) {
        engine.stop(); stopBacking()
        if (engine.notes().isEmpty()) { toast("اول چیزی ضبط کن"); return }
        toast("در حال ساخت خروجی…")
        Thread {
            val left = File.createTempFile("left", ".wav", cacheDir); val right = File.createTempFile("right", ".wav", cacheDir)
            val result = File(cacheDir, (if (studio) "studio_" else "composition_") + System.currentTimeMillis() + if (mp3) ".mp3" else ".wav")
            val ok = try {
                engine.exportWav(left, side = -1); engine.exportWav(right, side = 1)
                val codec = if (mp3) "-c:a libmp3lame -q:a 2" else "-c:a pcm_s16le"
                com.arthenica.ffmpegkit.FFmpegKit.execute("-y -i \"${left.path}\" -i \"${right.path}\" " +
                    "-filter_complex join=inputs=2:channel_layout=stereo $codec \"${result.path}\"")
                val dir = File(filesDir, "composer_outbox").apply { mkdirs() }
                result.length() > 0 && result.renameTo(File(dir, result.name))
            } catch (_: Exception) { false }
            left.delete(); right.delete()
            runOnUiThread { toast(if (ok) "با برگشت، در کتابخانهٔ استودیو دیده می‌شود" else "ساخت خروجی ممکن نشد") }
        }.start()
    }

    private val midiOut by lazy { MidiOutput(this) }

    /** افکت bus سازها در تایم‌لاین روی نواختن زنده هم اعمال می‌شود. */
    private fun applyLiveFx() {
        val song = Arrangement().apply { load(File(filesDir, "timeline/arrangement.tsv")) }
        engine.mixer.liveFx = song.inserts[0].toSet()
        engine.mixer.liveDelay = song.send[0]
    }

    private var lesson = emptyList<Float>()
    private var lessonAt = 0
    private fun lessonBase() = 60f + inst.shift + 12 * octave

    private fun startLesson(notes: List<Float>) {
        if (inst == Inst.DRUMS) { toast("برای آموزش، یک ساز ملودیک انتخاب کنید"); return }
        lesson = notes; lessonAt = 0; pad.target = notes.firstOrNull()
        toast("کلید سبز را بزنید")
    }

    private fun nextLesson() {
        lessonAt++
        pad.target = lesson.getOrNull(lessonAt)
        if (pad.target == null) toast("آفرین! تمرین تمام شد")
    }

    private fun showDastgah() {
        val about = listOf("برای شروع، همهٔ نیم‌پرده‌ها", "روشن و استوار؛ نزدیک به گام ماژور", "آرام و درون‌گرا، با ربع‌پرده",
            "باشکوه، با فاصلهٔ بزرگ پس از درجهٔ دوم", "محزون و عمیق، با ربع‌پرده", "حماسی و پرشور", "ملایم و آرام",
            "گسترده و متنوع", "لطیف؛ از آوازهای وابسته به همایون")
        val items = scales.mapIndexed { i, s -> s.first + " — " + about[i] }
        android.app.AlertDialog.Builder(this).setTitle("تمرین دستگاه‌ها (فواصل تقریبی)")
            .setItems(items.toTypedArray()) { _, i ->
                scale = i; pad.invalidate()
                val notes = Practice.melody(scales[i].second, lessonBase())
                // نخست نمونه پخش می‌شود (با افکت‌ها)، سپس نوبت کاربر است
                val who = inst
                lessonHandler.removeCallbacksAndMessages(null)
                notes.forEachIndexed { n, p -> lessonHandler.postDelayed({ engine.hit(who, p) }, n * 350L) }
                lessonHandler.postDelayed({ startLesson(notes) }, notes.size * 350L)
            }.show()
    }

    /** هشت ثانیه صدا گرفته و به نت تبدیل می‌شود. */
    @Suppress("MissingPermission")
    private fun hum() {
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(mic), 7); return
        }
        engine.stop(); stopBacking()
        toast("۸ ثانیه زمزمه کنید…")
        val who = if (inst == Inst.DRUMS) Inst.PIANO else inst
        val step = engine.stepFrames()
        Thread {
            val pcm = ShortArray(22050 * 8)
            var filled = 0
            try {
                val rec = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 22050,
                    android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 44100)
                try {
                    rec.startRecording()
                    while (filled < pcm.size) {
                        val n = rec.read(pcm, filled, minOf(2048, pcm.size - filled))
                        if (n <= 0) break
                        filled += n
                    }
                } finally { rec.release() }
            } catch (_: Exception) {}
            val notes = Practice.hum(pcm, 22050, who, step)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (notes.isEmpty()) toast("صدای واضحی شنیده نشد")
                else {
                    engine.addNotes(notes); toast("${notes.size} نت نوشته شد"); engine.play()
                    try { engine.save(projectFile()) } catch (_: Exception) {}
                }
            }
        }.start()
    }

    private fun showRoll() {
        engine.stop(); stopBacking()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val roll = PianoRollView(this, engine) { inst }
        val dialog = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar)
        val modes = listOf("لمس نت: حذف", "لمس نت: طول", "لمس نت: شدت")
        box.addView(Button(this).apply {
            text = modes[0]
            setOnClickListener { roll.mode = (roll.mode + 1) % 3; text = modes[roll.mode] }
        })
        var line = LinearLayout(this)
        listOf<Pair<String, () -> Unit>>(
            "▶" to { engine.play() }, "■" to { engine.stop() }, "↶" to { engine.undo() },
            "کوانتایز" to { engine.quantize() }, "گام −" to { engine.transpose(-1f) },
            "گام +" to { engine.transpose(1f) }, "بستن" to { dialog.dismiss() }
        ).forEachIndexed { i, (text, action) ->
            if (i % 4 == 0) { line = LinearLayout(this); box.addView(line) }
            line.addView(Button(this).apply {
                this.text = text
                setOnClickListener { action(); roll.invalidate() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(roll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(box)
        dialog.setOnDismissListener { engine.stop() }
        dialog.show()
    }

    /** آهنگ‌های کتابخانهٔ استودیو به‌عنوان همراهی. */
    private fun pickBacking() {
        val files = libraryDir.listFiles()?.sortedBy { it.name } ?: emptyList()
        val names = listOf("بدون آهنگ زمینه") + files.map { it.name.substringAfter("__") }
        android.app.AlertDialog.Builder(this).setItems(names.toTypedArray()) { _, i ->
            stopBacking(); backingFile = if (i == 0) null else files[i - 1]
        }.show()
    }

    private fun startBacking() {
        stopBacking()
        val f = backingFile ?: return
        try {
            backing = MediaPlayer().apply { setDataSource(f.path); prepare(); setVolume(0.6f, 0.6f); start() }
        } catch (_: Exception) { toast("این فایل پخش نشد") }
    }

    private fun stopBacking() { backing?.release(); backing = null }

    private fun export(midi: Boolean) {
        engine.stop(); stopBacking()
        if (engine.notes().isEmpty()) { toast("اول چیزی ضبط کن"); return }
        val name = "composition_${System.currentTimeMillis()}"
        Thread {
            val msg = try {
                if (midi) {
                    val f = File(getExternalFilesDir(null) ?: filesDir, "$name.mid")
                    engine.exportMidi(f); "ذخیره شد: ${f.path}"
                } else {
                    val dir = File(filesDir, "composer_outbox").apply { mkdirs() }
                    // اول در حافظهٔ موقت، تا استودیو فایل نیمه‌کاره برندارد
                    val temp = File(cacheDir, "$name.wav")
                    engine.exportWav(temp)
                    check(temp.renameTo(File(dir, temp.name)))
                    "با برگشت، در کتابخانهٔ استودیو دیده می‌شود"
                }
            } catch (_: Exception) { "ذخیره ممکن نشد" }
            runOnUiThread { toast(msg) }
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private val focus = AudioManager.OnAudioFocusChangeListener {
        if (it < 0) { engine.stop(); stopBacking() }
    }

    @Suppress("DEPRECATION")
    override fun onResume() {
        super.onResume()
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        engine.start()
        midi.start()
        midiOut.start(); engine.onSound = { midiOut.play(it) }
    }

    @Suppress("DEPRECATION")
    override fun onPause() {
        lessonHandler.removeCallbacksAndMessages(null); timeline?.pause(); saveTempo()
        engine.onSound = null; midiOut.stop(); midi.stop(); finishVocal(); releaseAll(); stopBacking(); engine.release()
        try { engine.save(projectFile()) } catch (_: Exception) {}
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocus(focus)
        super.onPause()
    }
}
