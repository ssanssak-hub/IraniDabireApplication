package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.ScanFeature
import com.example.persianfontkeyboard.dictionary.ScanPrefs
import com.example.persianfontkeyboard.dictionary.SmartTranslateEngine
import com.example.persianfontkeyboard.physical.PhysicalInputActivity
import com.example.persianfontkeyboard.physical.PhysicalInputManager
import com.example.persianfontkeyboard.physical.PhysicalInputPrefs
import com.example.persianfontkeyboard.physical.VrPhysicalInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * «تالار کتیبه‌ها»: یک تالار کتابخانهٔ باستانی سه‌بعدی که کتیبه‌ها روی دیوارش‌اند.
 * به هر لوح نگاه کنید (یا لمسش کنید) تا با همان موتور ترجمهٔ AR و حافظهٔ یادگیرنده ترجمه شود.
 *
 * دو حالت نمایش: «عادی» (تمام‌صفحه، برای گوشی و پنجرهٔ ۲بعدی هدست‌ها) و «عینک» (دو چشمی با اعوجاج عدسی
 * و ردیابی سر، برای عینک‌های گوشی‌محور و مشابه Cardboard).
 */
class VrHallActivity : AppCompatActivity(), VrHallRenderer.Listener, SensorEventListener {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: VrHallRenderer
    private lateinit var controls: VrControlView
    private lateinit var actionRow: LinearLayout
    private lateinit var extras: VrExtras
    private lateinit var album: VrAlbum
    private lateinit var stereoExitBtn: TextView
    private val hudViews = HashMap<String, View>()

    private class HudAction(val id: String, val label: () -> String, val run: () -> Unit)

    private val cameras = listOf("اول‌شخص", "اکشن", "روبه‌رو", "از بالا")

    private val actions by lazy {
        listOf(
            HudAction("mode", { AppLang.t("🥽 حالت عینک", "🥽 Headset mode") }) { toggleMode() },
            HudAction("extras", { "✨ امکانات" }) { extras.menu() },
            HudAction("charter", { "📜 منشور کوروش" }) { showCyrusInfo() },
            HudAction("camera", { "🎥 دوربین: ${cameras[renderer.cameraMode]}" }) { renderer.cameraMode = (renderer.cameraMode + 1) % cameras.size },
            HudAction("hero", { "👑 ${VrHero.values()[renderer.hero].title}" }) { nextHero() },
            HudAction("run", { if (renderer.running) "🏃 دویدن" else "🚶 راه‌رفتن" }) { renderer.running = !renderer.running },
            HudAction("album", { "🖼 آلبوم عکس" }) { album.show() },
            HudAction("jump", { "⤒ پرش" }) { doJump() }
        )
    }
    private lateinit var more: VrMore
    private lateinit var plus: VrPlus
    private lateinit var hud: FrameLayout
    private lateinit var hintView: TextView
    private lateinit var modeBtn: TextView
    private lateinit var exitBtn: TextView
    private lateinit var settingsBtn: TextView
    private lateinit var topStart: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var panelHost: android.widget.ScrollView
    private lateinit var miniMap: VrMiniMapView
    private val panelRows = ArrayList<Pair<TextView, () -> String>>()
    private lateinit var audio: VrAudio
    private lateinit var phys: VrPhysicalInput

    private lateinit var content: VrHallContent
    private var stereo = false

    private lateinit var sensorMgr: SensorManager
    private var rotSensor: Sensor? = null
    private var sensorOn = false
    private val rawRot = FloatArray(16)
    private val remapped = FloatArray(16)
    private val headOut = FloatArray(16)
    // ENU (x شرق، y شمال، z بالا) ← دستگاه مختصات صحنه (x راست، y بالا، z به سمت بیننده)
    private val enuFromScene = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 0f, 1f)

    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goImmersive()

        stereo = VrPrefs.stereo(this)

        sensorMgr = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotSensor = sensorMgr.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorMgr.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        renderer = VrHallRenderer(this)
        content = VrHallContent(this, renderer)
        renderer.lowGraphics = getSharedPreferences("vr_gfx", android.content.Context.MODE_PRIVATE).getBoolean("low", false)
        renderer.setTheme(VrPrefs.theme(this))
        renderer.setWeather(VrPrefs.weather(this))
        renderer.setEnv(VrPrefs.envAuto(this), VrPrefs.timeHour(this))
        renderer.setMinimap(VrPrefs.minimap(this))
        renderer.setGazeFloorMove(VrPrefs.gazeFloor(this))
        renderer.setAutoWalkEnabled(VrPrefs.autoWalk(this))
        renderer.setWalkSpeed(VrPrefs.walkSpeedDm(this) / 10f)
        renderer.setLensStrength(VrPrefs.lens(this))
        renderer.setIpdMeters(VrPrefs.ipdMm(this) / 1000f)
        renderer.setDwell(VrPrefs.dwellMs(this))
        renderer.setFreeWalk(VrPrefs.freeWalk(this))
        renderer.setHeadTrackingAvailable(rotSensor != null)
        renderer.setHeadBob(VrPrefs.headBob(this))

        // صدای قدم‌ها و محیط (باد، باران، رعد) با آب‌وهوای تالار هم‌گام است
        audio = VrAudio(this).also {
            it.stepsEnabled = VrPrefs.sfx(this)
            it.ambienceEnabled = VrPrefs.sfx(this)
            it.breathEnabled = VrPrefs.breath(this)
            it.breathVolume = VrPrefs.breathVolume(this) / 100f
            it.volume = VrPrefs.sfxVolume(this) / 100f
        }
        renderer.setAudio(audio)

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            preserveEGLContextOnPause = true
        }
        controls = VrControlView(this, renderer)

        hud = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.BLACK)
            addView(glView, FrameLayout.LayoutParams(-1, -1))
            addView(controls, FrameLayout.LayoutParams(-1, -1))
        }
        // کیبورد و ماوس فیزیکی (بلوتوثی، بی‌سیم، USB OTG)
        phys = VrPhysicalInput(this, renderer, false, object : VrPhysicalInput.Host {
            override fun exitHall() { finish() }
            override fun togglePanel() { if (!stereo) this@VrHallActivity.togglePanel() }
            override fun toggleMap() { this@VrHallActivity.toggleMap() }
            override fun cycleTheme() { this@VrHallActivity.cycleTheme() }
            override fun cycleWeather() { this@VrHallActivity.cycleWeather() }
            override fun showHelp() { showPhysicalHelp() }
            override fun favorite() { content.favoriteCurrent() }
        })
        phys.attach(controls)
        controls.onMiddleClick = { phys.toggleCapture() }
        controls.onFingerTouch = { renderer.input.hoverX = -1f; renderer.input.hoverY = -1f }
        exitBtn = pill("✕") { finish() }
        settingsBtn = pill("⚙") { togglePanel() }
        topStart = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(exitBtn)
            addView(settingsBtn, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        }
        modeBtn = pill("") { toggleMode() }
        VrJump.load(this)
        renderer.art = VrCharacters.loadArt(this)
        extras = VrExtras(this, renderer, glView, hud)
        more = VrMore(this, renderer, extras) { t -> renderer.setTheme(t); onThemeChanged(t) }
        extras.more = more
        extras.learning = listOf<Pair<String, () -> Unit>>(
            "☀️ نشانهٔ روز" to { content.signOfDay() },
            "📓 دفترچهٔ مشق" to { content.traceNotebook() },
            "🗝 گنج‌یابی نشانه (شروع/توقف)" to { content.toggleHunt() },
            "🎓 گواهی بازدید" to { extras.certificate(content.visitedCount, content.plaqueCount, VrTrace.practised(this)) })
        val guide = getSharedPreferences("vr_guide", android.content.Context.MODE_PRIVATE)
        if (!guide.getBoolean("seen", false)) {
            guide.edit().putBoolean("seen", true).apply()
            extras.showGuide()
        }
        plus = VrPlus(this, renderer, more) { renderer.setTheme(VrTheme.PERSEPOLIS); onThemeChanged(VrTheme.PERSEPOLIS) }
        more.plus = plus
        album = VrAlbum(this, extras)
        more.openAlbum = { album.show() }
        actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        for (action in actions.filter { it.id != "mode" }) {
            val v: View = if (action.id == "jump") {
                VrJumpButton(this).apply { setOnClickListener { doJump() } }
            } else {
                pill(action.label()) { action.run(); refreshPanel() }
            }
            val size = if (action.id == "jump") dp(60) else -2
            actionRow.addView(v, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(8) })
            hudViews[action.id] = v
        }
        hud.addView(actionRow, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(16), dp(24)) })
        // در حالت عینک: برگشت به نمای عادی، در نوار سیاهِ میان دو چشم
        stereoExitBtn = pill("🖥") { toggleMode() }.apply { contentDescription = AppLang.t("نمایش عادی", "Normal view") }
        hud.addView(stereoExitBtn, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(0, dp(8), 0, 0) })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (stereo) toggleMode() else finish() }
        })
        hintView = pill("")
        hintView.textSize = 12.5f
        miniMap = VrMiniMapView(this, renderer)
        panel = buildPanel()
        hud.addView(topStart, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(12), 0, 0) })
        // نقشهٔ کوچک ثابت بالای صفحه (وسط)
        hud.addView(miniMap, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(0, dp(8), 0, 0) })
        panel.visibility = View.VISIBLE
        panelHost = android.widget.ScrollView(this).apply {
            addView(panel)
            visibility = View.GONE
            isVerticalScrollBarEnabled = false
        }
        hud.addView(panelHost, FrameLayout.LayoutParams(dp(290), -1, Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(64), 0, dp(12)) })
        hud.addView(modeBtn, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(12), dp(12), 0) })
        // پنل ⚙ باید روی دکمه‌ها و نقشه باشد
        panelHost.bringToFront()
        hud.addView(hintView, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(16), 0, dp(16), dp(16)) })
        setContentView(hud)

        applyMode(first = true)
        content.load()
        if (!VrPrefs.mapHintSeen(this) && VrPrefs.minimap(this)) {
            VrPrefs.setMapHintSeen(this)
            Toast.makeText(this, AppLang.t("نکته: نقشه را نگه دارید و به جای دلخواه بکشید؛ همان‌جا ثابت می‌ماند.", "Tip: hold the map and drag it anywhere; it stays where you leave it."), Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun pill(text: String, click: (() -> Unit)? = null): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 14f
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = dp(20).toFloat() }
        if (click != null) setOnClickListener { click() }
    }

    private fun goImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
        phys.onWindowFocus(hasFocus)
    }

    override fun onPointerCaptureChanged(hasCapture: Boolean) {
        super.onPointerCaptureChanged(hasCapture)
        phys.onPointerCaptureChanged(hasCapture)
    }

    // ───────────────────────── حالت نمایش ─────────────────────────

    private fun toggleMode() {
        stereo = !stereo
        VrPrefs.setStereo(this, stereo)
        applyMode(first = false)
    }

    private fun applyMode(first: Boolean) {
        renderer.setVrMode(stereo)
        controls.vrMode = stereo
        controls.lookEnabled = !stereo || rotSensor == null
        modeBtn.text = if (stereo) AppLang.t("🖥 نمایش عادی", "🖥 Normal view") else AppLang.t("🥽 حالت عینک", "🥽 Headset mode")
        val chrome = if (stereo) View.GONE else View.VISIBLE
        topStart.visibility = chrome
        actionRow.visibility = chrome
        stereoExitBtn.visibility = if (stereo) View.VISIBLE else View.GONE
        applyHudButtons()
        miniMap.visibility = if (!stereo && VrPrefs.minimap(this)) View.VISIBLE else View.GONE
        if (stereo) panelHost.visibility = View.GONE
        if (stereo) {
            hintView.visibility = View.GONE
            startSensor()
            if (rotSensor == null && !first) {
                Toast.makeText(this, AppLang.t("این دستگاه حسگر چرخش ندارد؛ با کشیدن انگشت بچرخید.", "This device has no rotation sensor; drag to look around."), Toast.LENGTH_LONG).show()
            }
        } else {
            stopSensor()
            showHint()
        }
    }

    private fun showPhysicalHelp() {
        hintView.text = AppLang.t(
            "کیبورد: W A S D حرکت • Q E چرخش • Shift دویدن • فاصله/Enter انتخاب • ۱ تا ۹ و ۰ باز کردن لوح • Esc بستن کارت/خروج • Tab نگاه با ماوس • R تنظیم جهت • T تم • G آب‌وهوا • M نقشه • P پنل ⚙ • F علاقه‌مندی\nماوس: کلیک چپ انتخاب • کشیدن چرخش • چرخ راه رفتن • کلیک راست بستن کارت • کلیک وسط نگاه با ماوس",
            "Keyboard: W A S D move • Q E turn • Shift run • Space/Enter select • 1–9 and 0 open a plaque • Esc close card/exit • Tab mouse-look • R recenter • T theme • G weather • M map • P panel ⚙ • F favorite\nMouse: left click select • drag to look • wheel to walk • right click closes the card • middle click mouse-look"
        )
        hintView.visibility = View.VISIBLE
        ui.removeCallbacksAndMessages(null)
        ui.postDelayed({ hintView.visibility = View.GONE }, 12000L)
    }

    private fun showHint() {
        hintView.text = AppLang.t(
            "با انگشت بچرخید • با جوی‌استیک راه بروید • روی کف بزنید تا بروید • روی کتیبه بزنید تا ترجمه شود • تم، آب‌وهوا، بازی و صدا از دکمهٔ ⚙ بالا",
            "Drag to look • use the stick to walk • tap the floor to go • tap an inscription to translate it • theme, weather, game and sound are under the ⚙ button"
        )
        hintView.visibility = View.VISIBLE
        ui.removeCallbacksAndMessages(null)
        if (VrPrefs.seenHelp(this)) ui.postDelayed({ hintView.visibility = View.GONE }, 5000L)
        else {
            VrPrefs.setSeenHelp(this)
            ui.postDelayed({ hintView.visibility = View.GONE }, 9000L)
        }
    }

    // ───────────────────────── پنل تنظیمات ⚙ (نمایش عادی) ─────────────────────────
    //
    // در نمایش عادی دیگر بلور و برچسبِ شناور روی ستون‌ها نیست؛ همهٔ تنظیم‌ها اینجاست.
    // (در حالت عینک و OpenXR بلورها می‌مانند، ولی برچسبشان فقط وقتی دیده می‌شود که به آن نگاه کنید.)

    private fun buildPanel(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xE6101420.toInt()); cornerRadius = dp(18).toFloat() }
            setPadding(dp(10), dp(4), dp(10), dp(10))
            visibility = View.GONE
        }
        col.addView(TextView(this).apply {
            text = AppLang.t("☑ = دکمه روی صفحهٔ بازی هم باشد", "☑ = also show the button on screen")
            setTextColor(0xFFD4AF37.toInt()); textSize = 12f; setPadding(dp(4), dp(8), dp(4), 0)
        })
        for (action in actions) addActionRow(col, action)
        addRow(col, { AppLang.t("تم: ", "Theme: ") + renderer.currentTheme().title }) { cycleTheme() }
        addRow(col, { AppLang.t("آب‌وهوا: ", "Weather: ") + renderer.currentWeather().title }) { cycleWeather() }
        addRow(col, {
            if (content.gameRunning) AppLang.t("بازی: توقف", "Game: stop") else AppLang.t("بازی: شروع", "Game: start")
        }) { content.onOrb(2) }
        addRow(col, {
            if (content.huntRunning) AppLang.t("گنج‌یابی نشانه: توقف", "Sign hunt: stop") else AppLang.t("گنج‌یابی نشانه: شروع", "Sign hunt: start")
        }) { content.toggleHunt() }
        addRow(col, { AppLang.t("📓 دفترچهٔ مشق", "📓 Tracing notebook") }) { content.traceNotebook() }
        addRow(col, {
            AppLang.t("گرافیک: ", "Graphics: ") + if (renderer.lowGraphics) AppLang.t("سبک", "light") else AppLang.t("کامل", "full")
        }) {
            renderer.lowGraphics = !renderer.lowGraphics
            getSharedPreferences("vr_gfx", android.content.Context.MODE_PRIVATE).edit().putBoolean("low", renderer.lowGraphics).apply()
        }
        addRow(col, {
            if (content.tourRunning) AppLang.t("تور راهنما: توقف", "Guided tour: stop") else AppLang.t("تور راهنما: شروع", "Guided tour: start")
        }) { content.toggleTour() }
        addRow(col, { AppLang.t("⭐ ذخیرهٔ لوح بازشده در علاقه‌مندی‌ها", "⭐ Save the open plaque to favorites") }) {
            if (!content.favoriteCurrent()) {
                Toast.makeText(this, AppLang.t("اول روی یک لوح بزنید تا باز شود.", "Tap a plaque first to open it."), Toast.LENGTH_SHORT).show()
            }
        }
        addRow(col, {
            AppLang.t("لرزش سر هنگام قدم: ", "Head bob: ") + if (VrPrefs.headBob(this)) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) {
            val on = !VrPrefs.headBob(this)
            VrPrefs.setHeadBob(this, on)
            renderer.setHeadBob(on)
        }
        addRow(col, {
            AppLang.t("راهنمای صوتی: ", "Voice guide: ") + if (content.voiceOn) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) { content.onOrb(3) }
        addRow(col, {
            AppLang.t("صدای قدم و محیط: ", "Footsteps & ambience: ") + if (VrPrefs.sfx(this)) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) { toggleSfx() }
        addRow(col, {
            AppLang.t("صدای نفس: ", "Breathing sound: ") + if (VrPrefs.breath(this)) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) {
            val on = !VrPrefs.breath(this)
            VrPrefs.setBreath(this, on)
            audio.breathEnabled = on
        }
        addRow(col, {
            AppLang.t("بلندی صدای نفس: ", "Breathing volume: ") + VrPrefs.breathVolume(this) + "%"
        }) {
            val steps = intArrayOf(0, 20, 40, 60, 80, 100)
            val cur = VrPrefs.breathVolume(this)
            val next = steps.firstOrNull { it > cur } ?: steps[0]
            VrPrefs.setBreathVolume(this, next)
            audio.breathVolume = next / 100f
        }
        addRow(col, {
            AppLang.t("نقشه: ", "Map: ") + if (VrPrefs.minimap(this)) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) { toggleMap() }
        addRow(col, {
            AppLang.t("اندازهٔ نقشه: ", "Map size: ") + when (VrPrefs.mapSize(this)) {
                0 -> AppLang.t("کوچک", "small")
                1 -> AppLang.t("متوسط", "medium")
                else -> AppLang.t("بزرگ", "large")
            }
        }) { miniMap.setSizeIndex(VrMapLayout.nextSize(VrPrefs.mapSize(this))) }
        addRow(col, {
            AppLang.t("کیبورد و ماوس فیزیکی: ", "Physical keyboard & mouse: ") +
                if (PhysicalInputPrefs.enabled(this) && PhysicalInputPrefs.vrEnabled(this)) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) {
            val on = !(PhysicalInputPrefs.enabled(this) && PhysicalInputPrefs.vrEnabled(this))
            if (on) PhysicalInputPrefs.setEnabled(this, true)
            PhysicalInputPrefs.setVrEnabled(this, on)
            if (!on) { phys.releaseKeys(); phys.setCapture(false) }
        }
        addRow(col, {
            AppLang.t("نگاه با ماوس (Tab): ", "Mouse-look (Tab): ") + if (phys.isCaptured()) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        }) {
            if (!PhysicalInputManager.hasMouse(this)) {
                Toast.makeText(this, AppLang.t("ماوسی وصل نیست.", "No mouse is connected."), Toast.LENGTH_SHORT).show()
            } else {
                phys.toggleCapture()
            }
        }
        addRow(col, { AppLang.t("⌨ راهنمای کلیدها و ماوس (H)", "⌨ Keyboard & mouse help (H)") }) { showPhysicalHelp() }
        addRow(col, { AppLang.t("⚙ تنظیمات کیبورد و ماوس فیزیکی…", "⚙ Physical keyboard & mouse settings…") }) {
            startActivity(android.content.Intent(this, PhysicalInputActivity::class.java))
        }
        addRow(col, { AppLang.t("↺ بازگرداندن نقشه به جای اول", "↺ Put the map back in its place") }) {
            miniMap.resetPosition()
            Toast.makeText(this, AppLang.t("نقشه به وسطِ بالا برگشت. برای جابه‌جایی، نقشه را نگه دارید و بکشید.", "The map is back at the top center. To move it, hold it and drag."), Toast.LENGTH_SHORT).show()
        }
        return col
    }

    private fun addRow(parent: LinearLayout, text: () -> String, click: () -> Unit) {
        val tv = pill(text()) { click(); refreshPanel() }
        tv.textSize = 13.5f
        parent.addView(tv, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        panelRows.add(tv to text)
    }

    private fun addActionRow(parent: LinearLayout, action: HudAction) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tv = pill(action.label()) {
            if (action.id != "camera" && action.id != "hero" && action.id != "run" && action.id != "jump") panelHost.visibility = View.GONE
            action.run(); refreshPanel()
        }
        tv.textSize = 13.5f
        val pin = pill("") {
            val ids = VrPrefs.hudButtons(this)
            VrPrefs.setHudButtons(this, if (action.id in ids) ids - action.id else ids + action.id)
            applyHudButtons(); refreshPanel()
        }
        row.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(pin, LinearLayout.LayoutParams(dp(48), -2).apply { leftMargin = dp(6) })
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        panelRows.add(tv to action.label)
        panelRows.add(pin to { if (action.id in VrPrefs.hudButtons(this)) "☑" else "☐" })
    }

    private fun applyHudButtons() {
        val ids = VrPrefs.hudButtons(this)
        for ((id, v) in hudViews) v.visibility = if (id in ids) View.VISIBLE else View.GONE
        modeBtn.visibility = if (!stereo && "mode" in ids) View.VISIBLE else View.GONE
    }

    private fun refreshPanel() {
        for ((tv, f) in panelRows) tv.text = f()
        for (a in actions) (hudViews[a.id] as? TextView)?.text = a.label()
    }

    private fun togglePanel() {
        if (panelHost.visibility == View.VISIBLE) {
            panelHost.visibility = View.GONE
        } else {
            refreshPanel()
            panelHost.visibility = View.VISIBLE
        }
    }

    private fun cycleTheme() {
        val next = renderer.currentTheme().next()
        renderer.setTheme(next)
        onThemeChanged(next)
    }

    private fun cycleWeather() {
        val next = renderer.currentWeather().next()
        renderer.setWeather(next)
        onWeatherChanged(next)
    }

    private fun toggleSfx() {
        val on = !VrPrefs.sfx(this)
        VrPrefs.setSfx(this, on)
        audio.stepsEnabled = on
        audio.ambienceEnabled = on
    }

    private fun toggleMap() {
        val on = !VrPrefs.minimap(this)
        VrPrefs.setMinimap(this, on)
        renderer.setMinimap(on)
        miniMap.visibility = if (on && !stereo) View.VISIBLE else View.GONE
    }

    // ───────────────────────── حسگر چرخش سر ─────────────────────────

    private fun startSensor() {
        val s = rotSensor ?: return
        if (sensorOn) return
        sensorOn = sensorMgr.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    private fun stopSensor() {
        if (!sensorOn) return
        sensorMgr.unregisterListener(this)
        sensorOn = false
    }

    @Suppress("DEPRECATION")
    private fun displayRotation(): Int =
        if (Build.VERSION.SDK_INT >= 30) (display?.rotation ?: Surface.ROTATION_0) else windowManager.defaultDisplay.rotation

    override fun onSensorChanged(e: SensorEvent) {
        val v = if (e.values.size > 4) e.values.copyOf(4) else e.values
        try {
            SensorManager.getRotationMatrixFromVector(rawRot, v)
        } catch (_: Throwable) {
            return
        }
        when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(rawRot, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remapped)
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(rawRot, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remapped)
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(rawRot, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remapped)
            else -> System.arraycopy(rawRot, 0, remapped, 0, 16)
        }
        // آرایهٔ حسگر ردیف‌مبناست؛ در OpenGL ستون‌مبنا خوانده می‌شود و همان «جهان←دستگاه» (ماتریس نما) می‌شود.
        Matrix.multiplyMM(headOut, 0, remapped, 0, enuFromScene, 0)
        renderer.setHeadRotation(headOut)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // ───────────────────────── ترجمهٔ لوح انتخاب‌شده ─────────────────────────

    override fun onSlotSelected(slot: Int) {
        runOnUiThread { content.showCard(slot) }
    }

    /** بلور تم لمس شد: تم تازه را ذخیره و لوح‌ها را با رنگ‌های آن دوباره می‌کشیم. */
    override fun onThemeChanged(theme: VrTheme) {
        VrPrefs.setTheme(this, theme)
        runOnUiThread {
            content.applyTheme(theme)
            if (!stereo) Toast.makeText(this, AppLang.t("تم: ", "Theme: ") + theme.title, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onWeatherChanged(weather: VrWeather) {
        VrPrefs.setWeather(this, weather)
        runOnUiThread { content.onWeather(weather) }
    }

    override fun onInfo(kind: Int) {
        runOnUiThread {
            val (title, body) = VrInfo.cards[kind]
            android.app.AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("باشه", null).show()
        }
    }

    override fun onAlbum() {
        runOnUiThread { album.show() }
    }

    override fun onOrbPressed(index: Int) {
        runOnUiThread { content.onOrb(index) }
    }

    /** دکمهٔ بلندگو (تلفظ) یا دست‌خط روی کارت ترجمه. */
    override fun onCardButton(index: Int) {
        runOnUiThread { content.onCardButton(index) }
    }

    override fun onExitRequested() {
        runOnUiThread { finish() }
    }

    override fun onGlError(message: String) {
        runOnUiThread {
            Toast.makeText(this, AppLang.t("نمایش سه‌بعدی روی این دستگاه راه نیفتاد: ", "3D view couldn't start on this device: ") + message, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    // ───────────────────────── کلید و دستهٔ بازی ─────────────────────────

    private fun doJump() { if (renderer.jump()) VrJump.playSound() }

    private fun nextHero() {
        renderer.hero = (renderer.hero + 1) % VrHero.values().size
        if (renderer.cameraMode == 0) renderer.cameraMode = 1
    }

    private fun showCyrusInfo() {
        android.app.AlertDialog.Builder(this)
            .setTitle("استوانهٔ کوروش (منشور حقوق بشر)")
            .setMessage("استوانه‌ای از گِل پخته به درازای حدود ۲۳ سانتی‌متر، با خط میخی و زبان اکدی بابلی، که پس از گشودن بابل در سال ۵۳۹ پیش از میلاد به فرمان کوروش بزرگ نوشته شد.\n\n" +
                "ترجمهٔ بخش‌های اصلی (سطرهای ۲۰ تا ۳۶):\n" + VrCharacters.CHARTER_TEXT + "\n\n" +
                "بسیاری آن را نخستین منشور حقوق بشر می‌خوانند، هرچند برخی تاریخ‌دانان آن را بیانیهٔ شاهانه به سنت میان‌رودان می‌دانند.\n\n" +
                "این استوانه در ۱۸۷۹ در بابل (نه تخت جمشید) پیدا شد و اکنون در موزهٔ بریتانیاست؛ آنچه در تالار می‌بینید بازسازی نمادین است. در تم تخت جمشید، کمی جلوتر از نقطهٔ شروع و سمت راست قرار دارد.")
            .setPositiveButton("بستن", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VrAlbum.SAVE && resultCode == RESULT_OK) data?.data?.let { album.onSaveTarget(it) }
        if (requestCode == VrMore.VOICE && resultCode == RESULT_OK) {
            data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { more.ask(it) }
        }
        if ((requestCode == VrPlus.PICK || requestCode == VrPlus.IMPORT) && resultCode == RESULT_OK) {
            data?.data?.let { plus.onResult(requestCode, it) }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_C || keyCode == KeyEvent.KEYCODE_BUTTON_L1) {
            if (event.repeatCount == 0) renderer.cameraMode = (renderer.cameraMode + 1) % 4
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_H || keyCode == KeyEvent.KEYCODE_BUTTON_SELECT) {
            if (event.repeatCount == 0) nextHero()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.repeatCount == 0) doJump()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && phys.onBack(event)) return true
        if (phys.onKeyDown(keyCode, event)) return true
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (event.repeatCount == 0) renderer.requestSelect()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_X -> {
                renderer.requestRecenter()
                return true
            }
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> { renderer.input.keyForward = true; return true }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> { renderer.input.keyBack = true; return true }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { renderer.input.keyLeft = true; return true }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { renderer.input.keyRight = true; return true }
            KeyEvent.KEYCODE_VOLUME_UP -> if (stereo) { renderer.input.keyForward = true; return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (stereo) { renderer.input.keyBack = true; return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (phys.onKeyUp(keyCode)) return true
        when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> renderer.input.keyForward = false
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> renderer.input.keyBack = false
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> renderer.input.keyLeft = false
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> renderer.input.keyRight = false
            KeyEvent.KEYCODE_VOLUME_UP -> if (stereo) { renderer.input.keyForward = false; return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (stereo) { renderer.input.keyBack = false; return true }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun dead(v: Float): Float = if (abs(v) < 0.15f) 0f else v

    override fun onGenericMotionEvent(ev: MotionEvent): Boolean {
        if (phys.onGenericMotion(ev)) return true
        if ((ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK && ev.action == MotionEvent.ACTION_MOVE) {
            val inp = renderer.input
            inp.padMoveX = dead(ev.getAxisValue(MotionEvent.AXIS_X))
            inp.padMoveY = -dead(ev.getAxisValue(MotionEvent.AXIS_Y))
            var rx = ev.getAxisValue(MotionEvent.AXIS_Z)
            var ry = ev.getAxisValue(MotionEvent.AXIS_RZ)
            if (abs(rx) < 0.15f && abs(ry) < 0.15f) {
                rx = ev.getAxisValue(MotionEvent.AXIS_RX)
                ry = ev.getAxisValue(MotionEvent.AXIS_RY)
            }
            inp.padTurnX = dead(rx)
            inp.padLookY = -dead(ry)
            return true
        }
        return super.onGenericMotionEvent(ev)
    }

    // ───────────────────────── چرخهٔ زندگی ─────────────────────────

    override fun onResume() {
        extras.resume()
        more.resume()
        super.onResume()
        glView.onResume()
        phys.applyPrefs()
        controls.swapButtons = PhysicalInputPrefs.vrSwapButtons(this)
        audio.resume()
        if (stereo) startSensor()
    }

    override fun onPause() {
        extras.pause()
        more.pause()
        super.onPause()
        glView.onPause()
        audio.pause()
        stopSensor()
        phys.releaseKeys()
        phys.setCapture(false)
        val i = renderer.input
        i.keyForward = false; i.keyBack = false; i.keyLeft = false; i.keyRight = false
        i.touchMoveX = 0f; i.touchMoveY = 0f
    }

    override fun onDestroy() {
        VrJump.release()
        extras.destroy()
        plus.leave()
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        content.close()
        audio.release()
        renderer.release()
    }
}
