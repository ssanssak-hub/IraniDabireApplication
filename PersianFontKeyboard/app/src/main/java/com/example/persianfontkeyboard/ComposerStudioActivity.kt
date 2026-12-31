package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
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
    private companion object { var crashWatched = false }
    private val DEFAULT_FONT = "https://raw.githubusercontent.com/mrbumpy409/GeneralUser-GS/" +
        "97049183643d5fc5a9322a69c5b09efb667c6c3a/GeneralUser-GS.sf2"
    private val engine = ComposerEngine()
    @Volatile private var inst = Inst.PIANO
    private var scale = 0
    private var octave = 0
    private var backing: MediaPlayer? = null
    private var backingFile: File? = null
    private lateinit var pad: InstrumentView
    private var chords = false
    private lateinit var lights: LightShowView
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
        pad = InstrumentView(this, { inst }, { scales[scale].second }, { octave }) { i, p, v ->
            // آکورد تک‌انگشتی: سوم و پنجم از روی گام
            val notes = if (chords && p.size == 1 && i != Inst.DRUMS)
                listOf(p[0], p[0] + if (((p[0] - 56).toInt() * 2).mod(24) in scales[scale].second) 4 else 3, p[0] + 7) else p
            lastPitch = p[0]
            notes.forEach { engine.hit(i, it, v) }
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
        val saved = Inst.values().map { it to fontPrefs().getString("sfz_${it.name}", null) }
        Thread { saved.forEach { (i, path) -> if (path != null) loadSfz(i, path) } }.start()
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
        button(bar, "💡 نور") { lights.showSettings() }
        button(bar, "✨ امکانات") { showExtras() }
        button(bar, "🌟 بیشتر") { showMore() }
        root.addView(toolsScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addSizedPad(root)
        setContentView(root)
        watchCrashes()
        lights = LightShowView(this, { projectName() }, { engine.playFrame() }, { engine.bpm }, { engine.notes().maxOfOrNull { it.frame } ?: 0L })
        addContentView(lights, android.view.ViewGroup.LayoutParams(-1, -1))
    }

    /** اندازهٔ ساز (درصد عرض و ارتفاع) و قفل آن؛ ذخیره می‌شود. */
    private fun addSizedPad(root: LinearLayout) {
        val prefs = getSharedPreferences("composer_ui", Context.MODE_PRIVATE)
        var wide = prefs.getInt("w", 100); var high = prefs.getInt("h", 100); var locked = prefs.getBoolean("lock", false)
        val bar = LinearLayout(this); root.addView(bar)
        val box = android.widget.FrameLayout(this)
        fun apply() {
            if (box.width == 0 || box.height == 0) return
            wide = prefs.getInt("w", 100); high = prefs.getInt("h", 100)
            val players = if (second == null) 1 else 2
            fun params(side: Int) = android.widget.FrameLayout.LayoutParams(box.width * wide / 100, box.height * high / 100 / players,
                side or android.view.Gravity.CENTER_HORIZONTAL)
            pad.layoutParams = params(android.view.Gravity.BOTTOM)
            second?.layoutParams = params(android.view.Gravity.TOP)
        }
        padBox = box; relayout = { apply() }
        val sizing = ArrayList<Button>()
        fun add(label: String, onClick: (Button) -> Unit) = Button(this).also { b ->
            b.text = label; b.minWidth = 0; b.minimumWidth = 0
            b.setOnClickListener { onClick(b) }
            bar.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        fun resize(dw: Int, dh: Int) {
            wide = (wide + dw).coerceIn(50, 100); high = (high + dh).coerceIn(40, 100)
            prefs.edit().putInt("w", wide).putInt("h", high).apply(); apply()
        }
        sizing += add("↔ −") { resize(-10, 0) }
        sizing += add("↔ +") { resize(10, 0) }
        sizing += add("↕ −") { resize(0, -10) }
        sizing += add("↕ +") { resize(0, 10) }
        fun showLock(b: Button) { b.text = if (locked) "🔒 قفل" else "🔓 آزاد"; sizing.forEach { it.isEnabled = !locked } }
        showLock(add("") { locked = !locked; prefs.edit().putBoolean("lock", locked).apply(); showLock(it) })
        // پدال ساستین؛ قفل ابعاد روی آن اثری ندارد
        add("🦶 پدال") { b ->
            engine.sustain = !engine.sustain
            b.text = if (engine.sustain) "🦶 پدال ✓" else "🦶 پدال"
        }
        box.addView(pad)
        root.addView(SeekBar(this).apply { // نوار جابه‌جایی کلاویه
            max = 14; progress = 7
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    if (u && !prefs.getBoolean("lock", false)) pad.scroll = p - 7
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        box.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) box.post { apply() }
        }
        root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun showExtras() {
        val items = arrayOf("🎹 آکورد تک‌انگشتی: " + if (chords) "روشن" else "خاموش", "🎮 بازی ریتم با آهنگ همین پروژه",
            "🔁 لوپ زنده (بزن / لایه بعد)", "⏹ پایان لوپ", "🎬 ساخت ویدیوی نما", "🔍 تعداد کلیدهای پیانو")
        android.app.AlertDialog.Builder(this).setItems(items) { _, i ->
            when (i) {
                0 -> chords = !chords
                1 -> {
                    val mine = engine.notes().filter { it.inst == inst }
                    if (mine.isEmpty()) toast("اول با همین ساز چیزی ضبط کنید")
                    else { halt(); pad.startGame(mine.map { it.frame * 1000 / 44100 to it.pitch }) }
                }
                2 -> {
                    // بار اول ضبط پایه؛ بار دوم همان تکرار می‌شود و روی آن لایه می‌گذارید
                    if (engine.recording && !engine.loop) {
                        engine.stop(); engine.loop = true
                        val count = engine.countIn; engine.countIn = false; engine.record(); engine.countIn = count
                        toast("لوپ شد؛ ساز را عوض کنید و لایه اضافه کنید")
                    } else if (!engine.recording) { engine.loop = false; engine.record(); toast("پایه را بزنید و دوباره «لوپ زنده» را انتخاب کنید") }
                }
                3 -> { engine.stop(); engine.loop = false }
                4 -> makeVideo()
                else -> {
                    val counts = arrayOf("5", "8", "11", "14")
                    if (getSharedPreferences("composer_ui", Context.MODE_PRIVATE).getBoolean("lock", false)) { toast("اول قفل ابعاد را باز کنید"); return@setItems }
                    android.app.AlertDialog.Builder(this).setItems(counts) { _, c -> pad.whiteCount = counts[c].toInt() }.showPersian()
                }
            }
        }.showPersian()
    }

    /** آهنگ پخش می‌شود، از ساز و نور عکس گرفته می‌شود و با صدا ویدیو می‌شود. */
    private fun makeVideo() {
        if (filming) return
        val notes = engine.notes()
        if (notes.isEmpty()) { toast("اول چیزی ضبط کنید"); return }
        halt()
        filming = true; window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dir = File(cacheDir, "nama").apply { deleteRecursively(); mkdirs() }
        val length = notes.maxOf { it.frame } * 1000 / 44100 + 2000
        val w = pad.width / 2 * 2; val h = pad.height / 2 * 2
        val stage = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(stage)
        val bitmap = android.graphics.Bitmap.createBitmap(720, if (story) 1280 else 720, android.graphics.Bitmap.Config.ARGB_8888)
        val out = android.graphics.Canvas(bitmap)
        val art = backdrop?.let { name -> assets.open("export_bg/$name").use { android.graphics.BitmapFactory.decodeStream(it) } }
        val lines = poem.lines().filter { it.isNotBlank() }
        val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER; color = android.graphics.Color.WHITE
            setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
            if (nastaliq) typeface = android.graphics.Typeface.createFromAsset(assets, "fonts/irani_dAbirI.ttf")
        }
        fun write(text: String, y: Float, size: Float) {
            pen.textSize = size
            pen.textSize = size * minOf(1f, 660f / pen.measureText(text))
            out.drawText(text, 360f, y, pen)
        }
        fun compose(t: Long) {
            val tall = bitmap.height.toFloat()
            out.drawColor(android.graphics.Color.rgb(20, 16, 32))
            art?.let { out.drawBitmap(it, null, android.graphics.RectF(0f, 0f, 720f, 720f * it.height / it.width), null) }
            val scaleBy = minOf(720f / w, tall * 0.62f / h)
            val top = (tall - h * scaleBy) / 2
            out.drawBitmap(stage, null, android.graphics.RectF(360 - w * scaleBy / 2, top, 360 + w * scaleBy / 2, top + h * scaleBy), null)
            if (videoTitle.isNotBlank()) write(videoTitle, tall * 0.11f, 52f)
            if (lines.isNotEmpty()) write(lines[(t * lines.size / length).toInt().coerceAtMost(lines.lastIndex)], tall * 0.91f, 46f)
        }
        toast("در حال ضبط نما؛ صفحه را باز نگه دارید")
        val oldLoop = engine.loop; engine.loop = false
        engine.play()
        val start = System.currentTimeMillis()
        var count = 0
        fun finish() {
            engine.stop(); engine.loop = oldLoop
            filming = false; window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Thread {
                val ok = try {
                    val wav = File(dir, "a.wav"); engine.exportWav(wav)
                    val out = File(getExternalFilesDir(null) ?: filesDir, "nama_${System.currentTimeMillis()}.mp4")
                    com.arthenica.ffmpegkit.FFmpegKit.execute("-y -framerate 10 -i \"${dir.path}/%05d.jpg\" -i \"${wav.path}\" -c:v mpeg4 -q:v 4 -pix_fmt yuv420p -c:a aac -shortest \"${out.path}\"")
                    if (out.length() > 0 && android.os.Build.VERSION.SDK_INT >= 29) {
                        val values = android.content.ContentValues().apply {
                            put("_display_name", out.name); put("mime_type", "video/mp4"); put("relative_path", "Movies/Nama")
                        }
                        val uri = contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
                        contentResolver.openOutputStream(uri)!!.use { o -> out.inputStream().use { it.copyTo(o) } }
                        "ویدیو در گالری (Movies/Nama) ذخیره شد"
                    } else if (out.length() > 0) "ذخیره شد: ${out.path}" else "ساخت ویدیو ممکن نشد"
                } catch (_: Throwable) { "ساخت ویدیو ممکن نشد" }
                dir.deleteRecursively()
                runOnUiThread { toast(ok) }
            }.start()
        }
        fun frame() {
            if (isDestroyed) return
            val t = System.currentTimeMillis() - start
            stage.eraseColor(0); pad.draw(canvas)
            val at = IntArray(2); val from = IntArray(2); pad.getLocationInWindow(at); lights.getLocationInWindow(from)
            canvas.save(); canvas.translate((from[0] - at[0]).toFloat(), (from[1] - at[1]).toFloat()); lights.draw(canvas); canvas.restore()
            compose(t)
            // اگر گوشی عقب بماند، همان تصویر تکرار می‌شود تا با صدا هم‌زمان بماند
            while (count <= t / 100) File(dir, "%05d.jpg".format(java.util.Locale.US, count++)).outputStream()
                .use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
            if (t < length && hasWindowFocus()) pad.postDelayed({ frame() }, 100) else finish()
        }
        frame()
    }

    private var second: InstrumentView? = null
    private var padBox: android.widget.FrameLayout? = null
    private var relayout: () -> Unit = {}
    private var lessonDone: (() -> Unit)? = null
    private var lastPitch = 60f
    private val band = android.os.Handler(android.os.Looper.getMainLooper())
    private var bandOn = false
    private var poem = ""
    private var videoTitle = ""
    private var story = true
    private var nastaliq = true
    private var backdrop: String? = "faravahar_top.webp"

    private fun dialog(title: String, items: List<String>, pick: (Int) -> Unit) {
        android.app.AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> pick(i) }.showPersian()
    }
    private fun ask(title: String, old: String, done: (String) -> Unit) {
        val input = EditText(this).apply { setText(old) }
        android.app.AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("ثبت") { _, _ -> done(input.text.toString()) }.showPersian()
    }

    private fun showMore() = dialog("بیشتر", listOf("📚 درس قدم‌به‌قدم دستگاه", "🥁 همراه‌نواز: " + if (bandOn) "خاموش کن" else "روشن کن",
        "📝 شعر و عنوان ویدیو", "🖼 قالب ویدیو", "🔔 ساخت زنگ گوشی", "👥 دو نفره", "💾 چیدمان‌ها", "❓ راهنما")) { i ->
        when (i) {
            0 -> showLessons()
            1 -> toggleBand()
            2 -> ask("عنوان آهنگ", videoTitle) { videoTitle = it; ask("شعر (هر مصرع در یک خط)", poem) { p -> poem = p } }
            3 -> dialog("قالب", listOf("استوری", "مربع", "پس‌زمینه: فروهر بالا", "پس‌زمینه: فروهر پایین", "پس‌زمینه ساده", "خط ایرانی / خط معمولی")) { c ->
                when (c) {
                    0 -> story = true; 1 -> story = false
                    2 -> backdrop = "faravahar_top.webp"; 3 -> backdrop = "faravahar_bottom.webp"
                    4 -> backdrop = null; else -> nastaliq = !nastaliq
                }
                toast("برای ساخت: ✨ امکانات ← ویدیوی نما")
            }
            4 -> ask("زنگ از ثانیهٔ چندم شروع شود؟ (طول ۳۰ ثانیه)", "0") { makeRingtone(it.toIntOrNull() ?: 0) }
            5 -> if (second != null) { second?.releaseAll(); padBox?.removeView(second); second = null; relayout() }
                else dialog("ساز نفر دوم", Inst.values().map { it.fa }) { n ->
                    val other = Inst.values()[n]
                    second = InstrumentView(this, { other }, { scales[scale].second }, { octave }) { ins, p, v -> p.forEach { engine.hit(ins, it, v) } }
                        .apply { rotation = 180f }
                    padBox?.addView(second); relayout()
                }
            6 -> showPresets()
            else -> showHelp()
        }
    }

    private fun showLessons() {
        val prefs = getSharedPreferences("composer_lessons", Context.MODE_PRIVATE)
        dialog("دستگاه", scales.indices.map { scales[it].first + "  " + "★".repeat(prefs.getInt("s$it", 0)) }) { n ->
            scale = n; pad.invalidate() // گام همین درس
            val up = scales[n].second.map { lessonBase() + it / 2f }
            dialog("مرحله", listOf("۱) بالا رفتن در گام", "۲) بالا و پایین", "۳) ملودی")) { level ->
                startLesson(when (level) { 0 -> up; 1 -> up + up.reversed(); else -> Practice.melody(scales[n].second, lessonBase()) })
                lessonDone = { prefs.edit().putInt("s$n", maxOf(prefs.getInt("s$n", 0), level + 1)).apply() }
            }
        }
    }

    /** تنبک و دف با سرعت پروژه؛ بیس دنبال آخرین نتی که زده‌اید می‌رود. */
    private fun toggleBand() {
        bandOn = !bandOn
        band.removeCallbacksAndMessages(null)
        if (!bandOn) return
        var step = 0
        var next = android.os.SystemClock.uptimeMillis()
        fun tick() {
            val s = step++ % 8
            if (s % 2 == 0) engine.hit(Inst.DRUMS, if (s % 4 == 0) 63f else 64f, 0.8f)
            if (s == 4) engine.hit(Inst.DRUMS, 65f, 0.7f)
            if (s == 3 || s == 7) engine.hit(Inst.DRUMS, 66f, 0.5f)
            if (s % 4 == 0) engine.hit(Inst.BASS, 36f + lastPitch.toInt().mod(12), 0.7f)
            next += 30_000L / engine.bpm
            band.postAtTime({ tick() }, next)
        }
        tick()
    }

    private fun stopBand() { bandOn = false; band.removeCallbacksAndMessages(null) }

    private var filming = false
    /** خطایی که برنامه را می‌بندد ذخیره می‌شود و دفعهٔ بعد برای کپی نشان داده می‌شود. */
    private fun watchCrashes() {
        val file = File(filesDir, "composer_crash.txt")
        if (file.exists()) {
            val report = file.readText().take(4000)
            file.delete()
            android.app.AlertDialog.Builder(this).setTitle("برنامه دفعهٔ قبل با خطا بسته شد").setMessage(report)
                .setPositiveButton("کپی متن خطا") { _, _ ->
                    (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
                }
                .setNegativeButton("بستن", null).showPersian()
        }
        if (crashWatched) return
        crashWatched = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                file.writeText("Android ${android.os.Build.VERSION.SDK_INT}, ${android.os.Build.MODEL}\n" + android.util.Log.getStackTraceString(error))
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, error)
        }
    }

    private fun showHelp() {
        android.app.AlertDialog.Builder(this).setTitle("راهنمای ساز").setMessage(
            "• ↔ ↕ اندازهٔ ساز، 🔒 قفل، 🦶 پدال\n" +
            "• نوار بالای ساز: جابه‌جایی کلاویه\n" +
            "• 💡 نور: برای هر پروژه جدا\n" +
            "• ✨ امکانات: آکورد، بازی ریتم، لوپ، ویدیو، تعداد کلید\n" +
            "• 🌟 بیشتر: درس، همراه‌نواز، شعر، قالب، زنگ، دو نفره، چیدمان\n" +
            "• دکمهٔ توقف، همراه‌نواز را هم متوقف می‌کند")
            .setPositiveButton("باشه", null).showPersian()
    }

    private fun makeRingtone(from: Int) {
        if (engine.notes().isEmpty()) { toast("اول چیزی ضبط کنید"); return }
        halt()
        Thread {
            val msg = try {
                val wav = File(cacheDir, "ring.wav"); engine.exportWav(wav)
                val file = File(getExternalFilesDir(null) ?: filesDir, "ring_${System.currentTimeMillis()}.m4a")
                com.arthenica.ffmpegkit.FFmpegKit.execute("-y -ss ${from.coerceAtLeast(0)} -i \"${wav.path}\" -t 30 -c:a aac \"${file.path}\"")
                wav.delete()
                check(file.length() > 1000)
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val values = android.content.ContentValues().apply {
                        put("_display_name", file.name); put("mime_type", "audio/mp4"); put("relative_path", "Ringtones"); put("is_ringtone", true)
                    }
                    val uri = contentResolver.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
                    contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
                    "ذخیره شد؛ در تنظیمات صدای گوشی انتخابش کنید"
                } else "ذخیره شد: ${file.path}"
            } catch (_: Throwable) { "ساخت زنگ ممکن نشد (ثانیهٔ شروع را بررسی کنید)" }
            runOnUiThread { toast(msg) }
        }.start()
    }

    private fun showPresets() {
        val store = getSharedPreferences("composer_presets", Context.MODE_PRIVATE)
        val names = store.all.keys.sorted()
        dialog("چیدمان‌ها", listOf("➕ ذخیرهٔ وضعیت فعلی") + names) { i ->
            val ui = getSharedPreferences("composer_ui", Context.MODE_PRIVATE)
            val light = getSharedPreferences("composer_lights", Context.MODE_PRIVATE)
            val prefix = projectName() + "|"
            if (i == 0) ask("نام چیدمان", "چیدمان ${names.size + 1}") { name ->
                val json = org.json.JSONObject().put("w", ui.getInt("w", 100)).put("h", ui.getInt("h", 100))
                    .put("keys", pad.whiteCount).put("scroll", pad.scroll).put("inst", inst.ordinal)
                val l = org.json.JSONObject()
                light.all.forEach { (k, v) -> if (k.startsWith(prefix)) l.put(k.removePrefix(prefix), v) }
                store.edit().putString(name, json.put("light", l).toString()).apply()
            } else {
                val json = org.json.JSONObject(store.getString(names[i - 1], "{}")!!)
                selectInstrument(Inst.values()[json.optInt("inst")])
                if (!ui.getBoolean("lock", false)) {
                    ui.edit().putInt("w", json.optInt("w", 100)).putInt("h", json.optInt("h", 100)).apply()
                    pad.whiteCount = json.optInt("keys", 8); pad.scroll = json.optInt("scroll"); relayout()
                }
                json.optJSONObject("light")?.let { l ->
                    val edit = light.edit()
                    l.keys().forEach { edit.putInt(prefix + it, l.getInt(it)) }
                    edit.apply()
                }
            }
        }
    }

    private fun startRecord() {
        engine.record()
        val wait = if (engine.countIn) engine.barFrames() * 1000 / 44100 else 0L
        pad.postDelayed({ if (engine.recording) startBacking() }, wait)
    }
    private fun playAll() { engine.play(); startBacking() }
    private fun halt() { stopBand(); finishVocal(); engine.stop(); stopBacking() }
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
                    }.showPersian()
            }.showPersian()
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
            .showPersian()
    }

    private fun releaseAll() { if (::pad.isInitialized) pad.releaseAll(); second?.releaseAll() }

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
            }.showPersian()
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
            .showPersian()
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
                        .setPositiveButton("دانلود") { _, _ -> download(input.text.toString().trim()) }.showPersian()
                }
                3 -> startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*"), 9)
                else -> selectFont(items[i])
            }
        }.showPersian()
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
        engine.mixer.sfz[i.ordinal] = try { path?.let { SfzBank(File(it)) } } catch (_: Throwable) { null }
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
                    }.showPersian()
            }
            .setNeutralButton("حذف SFZ این ساز") { _, _ ->
                fontPrefs().edit().remove("sfz_${who.name}").apply(); loadSfz(who, null)
            }.showPersian()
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
                toast("در حال خواندن ساز…")
                Thread {
                    val bank = try { SfzBank(files[i]) } catch (_: Throwable) { null }
                    if (bank != null) {
                        engine.mixer.sfz[who.ordinal] = bank
                        fontPrefs().edit().putString("sfz_${who.name}", files[i].path).apply()
                    }
                    runOnUiThread { toast(if (bank != null) "آماده شد" else "این فایل SFZ پشتیبانی نشد") }
                }.start()
            }.showPersian()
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
            }.showPersian()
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
            }.showPersian()
    }

    private fun chooseExport() {
        android.app.AlertDialog.Builder(this)
            .setItems(arrayOf("قالب خروجی استودیو (استریو)", "WAV تک‌کاناله", "WAV استریو", "MP3 استریو")) { _, i ->
                if (i == 1) export(false) else exportStereo(i == 3, studio = i == 0)
            }
            .showPersian()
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
        lessonDone = null; lesson = notes; lessonAt = 0; pad.target = notes.firstOrNull()
        toast("کلید سبز را بزنید")
    }

    private fun nextLesson() {
        lessonAt++
        pad.target = lesson.getOrNull(lessonAt)
        if (pad.target == null) { toast("آفرین! تمرین تمام شد"); lessonDone?.invoke(); lessonDone = null }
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
            }.showPersian()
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
        }.showPersian()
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
        midiOut.start(); engine.onSound = { n ->
            midiOut.play(n)
            pad.post {
                if (n.inst == inst) pad.flash(n.pitch)
                lights.hit(n.pitch)
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onPause() {
        lessonHandler.removeCallbacksAndMessages(null); timeline?.pause(); saveTempo()
        lights.torch(false); band.removeCallbacksAndMessages(null); bandOn = false; engine.onSound = null; midiOut.stop(); midi.stop(); finishVocal(); releaseAll(); stopBacking(); engine.release()
        try { engine.save(projectFile()) } catch (_: Exception) {}
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocus(focus)
        super.onPause()
    }
}
