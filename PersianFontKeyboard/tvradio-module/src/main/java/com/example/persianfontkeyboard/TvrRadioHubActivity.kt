package com.example.persianfontkeyboard

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** استان‌ها، ایستگاه‌های من، ساعت زنگ و حالت رانندگی. */
class TvrRadioHubActivity : AppCompatActivity() {
    private var all = emptyList<StreamItem>()
    private var province: String? = null
    private var query = ""
    private var target: LinearLayout? = null
    private var driving = false
    private var map = false
    private var lastShake = 0L
    private val shake = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val g = kotlin.math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / 9.81f
            if (g > 2.7f && !driving && System.currentTimeMillis() - lastShake > 2000) {
                lastShake = System.currentTimeMillis()
                lucky()
            }
        }
        override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
    }
    private lateinit var root: LinearLayout

    private val backup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            val p = RadioStore.prefs(this)
            val json = org.json.JSONObject()
                .put("mine", p.getString("mine", "[]"))
                .put("fm", getSharedPreferences("fm_radio", MODE_PRIVATE).getString("stations", "[]"))
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString().toByteArray()) }
            toast(AppLang.t("پشتیبان ذخیره شد", "Backup saved"))
        } catch (_: Exception) {
            toast(AppLang.t("ذخیره نشد", "Couldn't save"))
        }
    }

    private val restore = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val json = org.json.JSONObject(contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
            val mine = org.json.JSONArray(json.getString("mine"))
            val fm = org.json.JSONArray(json.getString("fm"))
            // ایستگاه‌های فعلی می‌مانند و موردهای پشتیبان به آن‌ها اضافه می‌شوند
            RadioStore.prefs(this).edit().putString("restored", mine.toString()).apply()
            RadioStore.put(this, "mine", (RadioStore.get(this, "mine") + RadioStore.get(this, "restored")).distinctBy { it.name })
            val prefs = getSharedPreferences("fm_radio", MODE_PRIVATE)
            val all = org.json.JSONArray(prefs.getString("stations", "[]"))
            val have = (0 until all.length()).map { all.getJSONObject(it).toString() }.toSet()
            for (i in 0 until fm.length()) if (fm.getJSONObject(i).toString() !in have) all.put(fm.getJSONObject(i))
            prefs.edit().putString("stations", all.toString()).apply()
            toast(AppLang.t("بازیابی شد", "Restored"))
            render()
        } catch (_: Exception) {
            toast(AppLang.t("این فایل پشتیبان رادیو نیست", "Not a radio backup file"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 48) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(root) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        render()
        Thread {
            val items = try { TvrRepo.load(applicationContext, false).items } catch (_: Exception) { emptyList() }
            runOnUiThread { all = items.filter { it.info.category == StreamCategory.RADIO && !it.info.adult }; render() }
        }.start()
    }

    private fun button(label: String, size: Float = 15f, height: Int = -2, hold: (() -> Unit)? = null, click: () -> Unit) {
        (target ?: root).addView(Button(this).apply {
            text = label
            textSize = size
            isAllCaps = false
            setOnClickListener { click() }
            if (hold != null) setOnLongClickListener { hold(); true }
        }, LinearLayout.LayoutParams(-1, height))
    }

    private fun service(action: String, value: Int = 0) {
        RadioStore.start(this, Intent(this, TvrRadioService::class.java).setAction(action).putExtra("i", value))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun render() {
        target = null
        root.removeAllViews()
        if (map) {
            drawMap()
            return
        }
        if (driving) {
            val h = (resources.displayMetrics.heightPixels / 5)
            val name = TextView(this).apply { textSize = 30f; gravity = Gravity.CENTER; text = TvrRadioService.current.ifEmpty { "📻" } }
            root.addView(name)
            fun go(a: String) { service(a); name.postDelayed({ name.text = TvrRadioService.current.ifEmpty { "📻" } }, 500) }
            button("⏭ " + AppLang.t("بعدی", "Next"), 34f, h) { go("next") }
            button("⏯ " + AppLang.t("پخش / توقف", "Play / pause"), 34f, h) {
                if (TvrRadioService.current.isNotEmpty()) go("toggle")
                else if (RadioStore.get(this, "mine").isNotEmpty()) go("mine")
            }
            button("⏮ " + AppLang.t("قبلی", "Previous"), 34f, h) { go("prev") }
            button(AppLang.t("خروج از حالت رانندگی", "Leave driving mode")) { drive(false) }
            return
        }
        RadioStore.get(this, "last").firstOrNull()?.let { last ->
            button("▶ " + last.name, 22f) {
                RadioStore.play(this, listOf(last) + RadioStore.get(this, "mine").filterNot { it.name == last.name }, 0)
            }
        }
        button("😴 " + AppLang.t("تایمر خواب", "Sleep timer")) {
            val minutes = intArrayOf(0, 15, 30, 45, 60, 90)
            val labels = minutes.map { if (it == 0) AppLang.t("خاموش", "Off") else "$it " + AppLang.t("دقیقه", "min") }.toTypedArray()
            AlertDialog.Builder(this).setItems(labels) { _, i ->
                if (TvrRadioService.current.isEmpty()) toast(AppLang.t("اول یک ایستگاه را پخش کنید", "Play a station first"))
                else service("sleep", minutes[i])
            }.showStyled()
        }
        button("⏺ " + AppLang.t("ضبط", "Record")) { recordDialog() }
        val low = RadioStore.prefs(this).getBoolean("low", false)
        val used = if (TvrRadioService.current.isEmpty()) 0L
        else (android.net.TrafficStats.getUidRxBytes(applicationInfo.uid) - TvrRadioService.startBytes) / 1_000_000
        button("📶 " + AppLang.t("کم‌مصرف: ", "Data saver: ") + (if (low) "✓" else "✗") + " · ≈ $used MB") {
            RadioStore.prefs(this).edit().putBoolean("low", !low).apply()
            toast(AppLang.t("از پخش بعدی اعمال می‌شود", "Applies from the next station"))
            render()
        }
        button("👎 " + AppLang.t("ایستگاه خراب است", "Station is broken")) {
            if (TvrRadioService.current.isEmpty()) toast(AppLang.t("اول یک ایستگاه را پخش کنید", "Play a station first"))
            else service("broken")
        }
        button("🎵 " + AppLang.t("این آهنگ چی بود؟", "What was that song?")) {
            val songs = RadioStore.songs(this)
            val d = AlertDialog.Builder(this)
            if (songs.isEmpty()) d.setMessage(AppLang.t("هنوز ایستگاهی نام آهنگ نفرستاده است.", "No station has sent a song title yet."))
            else d.setItems(songs.toTypedArray(), null)
            d.showStyled()
        }
        button("📅 " + AppLang.t("یادآور هفتگی", "Weekly reminder")) { reminderDialog() }
        button("💾 " + AppLang.t("پشتیبان ⭐ و موج‌ها", "Back up stations"), hold = null) {
            val items = arrayOf(AppLang.t("ذخیرهٔ پشتیبان", "Save a backup"), AppLang.t("بازیابی از فایل", "Restore from a file"),
                AppLang.t("پاک کردن فهرست لینک‌های خراب", "Clear the broken-link list"))
            AlertDialog.Builder(this).setItems(items) { _, i ->
                when (i) {
                    0 -> backup.launch("radio-backup.json")
                    1 -> restore.launch(arrayOf("*/*"))
                    else -> RadioStore.prefs(this).edit().remove("bad").apply()
                }
                Unit
            }.showStyled()
        }
        button("⏪ " + AppLang.t("چی گفت؟ (۳۰ ثانیه عقب)", "What did they say? (back 30s)")) {
            if (TvrRadioService.current.isEmpty()) toast(AppLang.t("اول یک ایستگاه را پخش کنید", "Play a station first"))
            else service("back")
        }
        button("🗺 " + AppLang.t("نقشهٔ صوتی ایران", "Sound map of Iran")) { map = true; render() }
        button("🎲 " + AppLang.t("شانسی (یا گوشی را تکان بدهید)", "Lucky (or shake the phone)")) { lucky() }
        button("📝 " + AppLang.t("متن و ترجمهٔ زنده", "Live text and translation")) {
            val item = all.firstOrNull { it.name == TvrRadioService.current }
            if (item == null) toast(AppLang.t("اول یک ایستگاه را پخش کنید", "Play a station first"))
            else {
                service("stop")
                startActivity(Intent(this, TvRadioPlayerActivity::class.java).putExtra(TvRadioPlayerActivity.EXTRA_KEY, item.key))
            }
        }
        button("🧠 " + AppLang.t("ایستگاه من (هوشمند)", "My station (smart)")) {
            if (RadioStore.favoriteNow(this) == null) toast(AppLang.t("هنوز عادت شما را برای این ساعت نمی‌دانم؛ کمی رادیو گوش کنید.", "I don't know your habit for this time yet."))
            else service("smart")
        }
        button("🏘 " + AppLang.t("رادیوی محله (وای‌فای، بدون اینترنت)", "Neighborhood radio")) {
            service("stop")
            startActivity(Intent(this, TvrLanRadioActivity::class.java))
        }
        button("🗂 " + AppLang.t("آرشیو متنی و گوش به زنگ", "Text archive and keyword alert")) {
            startActivity(Intent(this, TvrRadioArchiveActivity::class.java))
        }
        button("🌌 " + AppLang.t("کهکشان رادیو", "Radio galaxy"), 22f) {
            service("stop")
            startActivity(Intent(this, TvrRadioGalaxyActivity::class.java))
        }
        button("🚗 " + AppLang.t("حالت رانندگی", "Driving mode")) { drive(true) }
        val alarm = RadioStore.prefs(this).getInt("alarm", -1)
        val station = RadioStore.get(this, "alarmStation").firstOrNull()?.name
        button("⏰ " + if (alarm < 0) AppLang.t("ساعت زنگ: خاموش", "Alarm: off")
        else AppLang.t("زنگ ", "Alarm ") + "%02d:%02d".format(alarm / 60, alarm % 60) + " · " + station) { alarmDialog() }
        button("📍 " + (province ?: AppLang.t("همهٔ استان‌ها", "All provinces"))) {
            val names = arrayOf(AppLang.t("همه", "All")) + PROVINCES.map { it.first() }
            AlertDialog.Builder(this).setItems(names) { _, i -> province = if (i == 0) null else names[i]; render() }.showStyled()
        }
        button("■ " + AppLang.t("توقف پخش", "Stop")) { service("stop") }
        root.addView(TextView(this).apply {
            text = if (all.isEmpty()) AppLang.t("در حال دریافت رادیوها…", "Loading radios…")
            else AppLang.t("لمس: پخش · نگه داشتن: افزودن/حذف ⭐ (ویجت و رانندگی)", "Tap: play · hold: add/remove ⭐")
        })
        root.addView(EditText(this).apply {
            hint = "🔎 " + AppLang.t("جستجوی ایستگاه", "Search stations")
            setSingleLine(true)
            setText(query)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { query = s.toString(); fillList() }
            })
        })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        target = list
        fillList()
    }

    private fun inProvince(item: StreamItem, words: List<String>) = item.info.origin == StreamOrigin.IRANIAN &&
        words.any { " ${StreamClassifier.norm(item.name)} ".contains(" ${StreamClassifier.norm(it)} ") }

    private fun lucky() {
        val item = all.randomOrNull() ?: return
        RadioStore.play(this, listOf(item.toStation()), 0)
        toast("🎲 " + item.name)
    }

    /** نقشهٔ کاشی‌وار: جای هر استان تقریبی است (غرب سمت چپ). */
    private fun drawMap() {
        button("← " + AppLang.t("برگشت", "Back")) { map = false; render() }
        for (line in MAP.split(";")) {
            val row = LinearLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
            for (name in line.split(",")) row.addView(Button(this).apply {
                text = name
                textSize = 10f
                setPadding(2, 2, 2, 2)
                visibility = if (name.isEmpty()) View.INVISIBLE else View.VISIBLE
                setOnClickListener {
                    val words = PROVINCES.first { it.first() == name }
                    val found = all.filter { inProvince(it, words) }
                    if (found.isEmpty()) toast(AppLang.t("برای این استان ایستگاهی پیدا نشد", "No station found for this province"))
                    else {
                        RadioStore.play(this@TvrRadioHubActivity, found.map { it.toStation() }, 0)
                        toast("📻 " + found.first().name)
                    }
                }
            }, LinearLayout.LayoutParams(0, (64 * resources.displayMetrics.density).toInt(), 1f))
            root.addView(row)
        }
    }

    private fun fillList() {
        val box = target ?: return
        box.removeAllViews()
        val mine = RadioStore.get(this, "mine")
        val words = province?.let { p -> PROVINCES.first { it.first() == p } }
        val q = StreamClassifier.norm(query)
        val shown = all.filter { item ->
            (q.isEmpty() || StreamClassifier.norm(item.name).contains(q)) &&
                (words == null || inProvince(item, words))
        }.sortedByDescending { item -> mine.any { it.name == item.name } }.take(150)
        val queue = shown.map { it.toStation() }
        shown.forEachIndexed { i, item ->
            val star = mine.any { it.name == item.name }
            button((if (star) "⭐ " else "") + item.name, hold = {
                RadioStore.put(this, "mine", if (star) mine.filterNot { it.name == item.name } else mine + item.toStation())
                render()
            }) { RadioStore.play(this, queue, i) }
        }
    }

    private fun reminderDialog() {
        val days = if (AppLang.isEnglish) arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        else arrayOf("یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه")
        val p = RadioStore.prefs(this)
        val used = (0 until RadioStore.REMINDERS).filter { p.getInt("rem$it", -1) >= 0 }
        val rows = used.map { id ->
            val v = p.getInt("rem$id", 0)
            "✕ " + days[v / 10000 - 1] + " %02d:%02d · ".format(v % 10000 / 60, v % 10000 % 60) + RadioStore.get(this, "rem$id").firstOrNull()?.name
        } + ("➕ " + AppLang.t("یادآور تازه (ایستگاه ⭐)", "New reminder (⭐ station)"))
        AlertDialog.Builder(this).setItems(rows.toTypedArray()) { _, row ->
            if (row < used.size) {
                p.edit().remove("rem" + used[row]).apply()
                RadioStore.scheduleReminders(this)
                toast(AppLang.t("یادآور حذف شد", "Reminder removed"))
            } else addReminder(days)
        }.showStyled()
    }

    private fun addReminder(days: Array<String>) {
        val p = RadioStore.prefs(this)
        val id = (0 until RadioStore.REMINDERS).firstOrNull { p.getInt("rem$it", -1) < 0 }
        val mine = RadioStore.get(this, "mine")
        if (id == null) return toast(AppLang.t("حداکثر ۵ یادآور", "5 reminders at most"))
        if (mine.isEmpty()) return toast(AppLang.t("اول یک ایستگاه را ⭐ کنید", "Star a station first"))
        AlertDialog.Builder(this).setItems(mine.map { it.name }.toTypedArray()) { _, s ->
            AlertDialog.Builder(this).setItems(days) { _, d ->
                TimePickerDialog(this, { _, h, m ->
                    RadioStore.put(this, "rem$id", listOf(mine[s]))
                    p.edit().putInt("rem$id", (d + 1) * 10000 + h * 60 + m).apply()
                    if (!RadioStore.scheduleReminders(this) && Build.VERSION.SDK_INT >= 31)
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                    else toast(AppLang.t("یادآور تنظیم شد", "Reminder set"))
                }, 9, 0, true).show()
            }.showStyled()
        }.showStyled()
    }

    private fun recordDialog() {
        val items = arrayOf(
            AppLang.t("ضبط همین ایستگاه (۶۰ دقیقه)", "Record this station (60 min)"),
            AppLang.t("توقف ضبط", "Stop recording"),
            AppLang.t("زمان‌بندی ضبط یک ایستگاه ⭐", "Schedule a ⭐ station"),
            AppLang.t("لغو زمان‌بندی", "Cancel the schedule")
        )
        AlertDialog.Builder(this).setItems(items) { _, i ->
            when (i) {
                0 -> if (TvrRadioService.current.isEmpty()) toast(AppLang.t("اول یک ایستگاه را پخش کنید", "Play a station first"))
                else service("record", 60)
                1 -> if (StreamRecorder.state == StreamRecorder.State.RECORDING) service("recStop")
                2 -> scheduleDialog()
                else -> {
                    RadioStore.prefs(this).edit().remove("recAt").apply()
                    RadioStore.scheduleRecording(this)
                }
            }
            Unit
        }.showStyled()
    }

    private fun scheduleDialog() {
        val mine = RadioStore.get(this, "mine")
        if (mine.isEmpty()) return toast(AppLang.t("اول یک ایستگاه را ⭐ کنید", "Star a station first"))
        AlertDialog.Builder(this).setItems(mine.map { it.name }.toTypedArray()) { _, i ->
            TimePickerDialog(this, { _, h, m ->
                val lengths = intArrayOf(30, 60, 120)
                AlertDialog.Builder(this).setItems(lengths.map { "$it " + AppLang.t("دقیقه", "min") }.toTypedArray()) { _, k ->
                    val t = java.util.Calendar.getInstance().apply {
                        set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, m); set(java.util.Calendar.SECOND, 0)
                        if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_MONTH, 1)
                    }
                    RadioStore.put(this, "recStation", listOf(mine[i]))
                    RadioStore.prefs(this).edit().putLong("recAt", t.timeInMillis).putInt("recMin", lengths[k]).apply()
                    if (!RadioStore.scheduleRecording(this) && Build.VERSION.SDK_INT >= 31)
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                    else toast(AppLang.t("ضبط زمان‌بندی شد", "Recording scheduled"))
                }.showStyled()
            }, 8, 0, true).show()
        }.showStyled()
    }

    private fun drive(on: Boolean) {
        driving = on
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        render()
    }

    private fun alarmDialog() {
        val mine = RadioStore.get(this, "mine")
        if (mine.isEmpty()) {
            Toast.makeText(this, AppLang.t("اول با نگه داشتن روی یک ایستگاه آن را ⭐ کنید", "Star a station first (hold it)"), Toast.LENGTH_LONG).show()
            return
        }
        val items = arrayOf(AppLang.t("خاموش کردن زنگ", "Turn the alarm off")) + mine.map { it.name }
        AlertDialog.Builder(this).setItems(items) { _, i ->
            if (i == 0) {
                RadioStore.prefs(this).edit().remove("alarm").apply()
                RadioStore.schedule(this)
                render()
            } else TimePickerDialog(this, { _, h, m ->
                RadioStore.put(this, "alarmStation", listOf(mine[i - 1]))
                RadioStore.prefs(this).edit().putInt("alarm", h * 60 + m).apply()
                if (!RadioStore.schedule(this) && Build.VERSION.SDK_INT >= 31)
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                if (Build.VERSION.SDK_INT >= 34 && !getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent())
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                render()
            }, 7, 0, true).show()
        }.showStyled()
    }

    override fun onResume() {
        super.onResume()
        RadioStore.schedule(this)
        RadioStore.scheduleRecording(this)
        RadioStore.scheduleReminders(this)
        val sensors = getSystemService(android.hardware.SensorManager::class.java)
        sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(shake, it, android.hardware.SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        getSystemService(android.hardware.SensorManager::class.java).unregisterListener(shake)
        super.onPause()
    }

    private companion object {
        const val MAP = "آذربایجان غربی,آذربایجان شرقی,اردبیل,,,;" +
            "کردستان,زنجان,گیلان,مازندران,گلستان,خراسان شمالی;" +
            "کرمانشاه,همدان,قزوین,البرز,سمنان,خراسان رضوی;" +
            "ایلام,لرستان,مرکزی,تهران,قم,خراسان جنوبی;" +
            "خوزستان,چهارمحال و بختیاری,اصفهان,یزد,,;" +
            ",کهگیلویه و بویراحمد,فارس,کرمان,سیستان و بلوچستان,;" +
            ",,بوشهر,هرمزگان,,"
        /** نام استان و مرکز آن؛ با نام ایستگاه تطبیق داده می‌شود */
        val PROVINCES = ("آذربایجان شرقی,تبریز,سهند;آذربایجان غربی,ارومیه;اردبیل,سبلان;اصفهان;البرز,کرج;ایلام;بوشهر;تهران;" +
            "چهارمحال و بختیاری,شهرکرد;خراسان جنوبی,بیرجند;خراسان رضوی,مشهد;خراسان شمالی,بجنورد;خوزستان,اهواز,آبادان;زنجان;سمنان;" +
            "سیستان و بلوچستان,زاهدان;فارس,شیراز;قزوین;قم;کردستان,سنندج;کرمان;کرمانشاه;کهگیلویه و بویراحمد,یاسوج,دنا;گلستان,گرگان;" +
            "گیلان,رشت,باران;لرستان,خرم آباد;مازندران,ساری,تبرستان;مرکزی,اراک,آفتاب;هرمزگان,بندرعباس,خلیج فارس;همدان;یزد")
            .split(";").map { it.split(",") }
    }
}
