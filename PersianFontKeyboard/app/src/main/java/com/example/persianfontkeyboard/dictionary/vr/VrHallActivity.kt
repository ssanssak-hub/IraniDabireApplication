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
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var hud: FrameLayout
    private lateinit var hintView: TextView
    private lateinit var modeBtn: TextView
    private lateinit var exitBtn: TextView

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
        exitBtn = pill("✕") { finish() }
        modeBtn = pill("") { toggleMode() }
        hintView = pill("")
        hintView.textSize = 12.5f
        hud.addView(exitBtn, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(12), 0, 0) })
        hud.addView(modeBtn, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(12), dp(12), 0) })
        hud.addView(hintView, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(16), 0, dp(16), dp(16)) })
        setContentView(hud)

        applyMode(first = true)
        content.load()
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
        exitBtn.visibility = chrome
        modeBtn.visibility = chrome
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

    private fun showHint() {
        hintView.text = AppLang.t(
            "با انگشت بچرخید • با جوی‌استیک راه بروید • روی کف بزنید تا بروید • روی کتیبه بزنید تا ترجمه شود • روی بلور کنار ورودی بزنید تا تم عوض شود",
            "Drag to look • use the stick to walk • tap the floor to go • tap an inscription to translate it • tap the crystal by the entrance to change the theme"
        )
        hintView.visibility = View.VISIBLE
        ui.removeCallbacksAndMessages(null)
        if (VrPrefs.seenHelp(this)) ui.postDelayed({ hintView.visibility = View.GONE }, 5000L)
        else {
            VrPrefs.setSeenHelp(this)
            ui.postDelayed({ hintView.visibility = View.GONE }, 9000L)
        }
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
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
        super.onResume()
        glView.onResume()
        if (stereo) startSensor()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
        stopSensor()
        val i = renderer.input
        i.keyForward = false; i.keyBack = false; i.keyLeft = false; i.keyRight = false
        i.touchMoveX = 0f; i.touchMoveY = 0f
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        content.close()
        renderer.release()
    }
}
