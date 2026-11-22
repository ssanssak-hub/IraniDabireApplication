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

    private lateinit var script: AncientScript
    private var stereo = false
    private var glyphTf: Typeface = Typeface.DEFAULT
    private var appTf: Typeface = Typeface.DEFAULT
    private val specs = arrayOfNulls<VrPanelSpec>(VrHallLayout.TEXT_SLOTS)
    private var transJob: Job? = null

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

        script = VrPrefs.script(this)
        stereo = VrPrefs.stereo(this)
        glyphTf = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        appTf = try {
            FontManager.createTypeface(this, FontManager.getSelectedFontFile(this))
        } catch (_: Throwable) {
            Typeface.DEFAULT
        }

        sensorMgr = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotSensor = sensorMgr.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorMgr.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        renderer = VrHallRenderer(this)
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
        loadContent()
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
            "با انگشت بچرخید • با جوی‌استیک راه بروید • روی دایره‌های کف بزنید تا بروید • روی کتیبه بزنید تا ترجمه شود",
            "Drag to look • use the stick to walk • tap the floor circles to go • tap an inscription to translate it"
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

    // ───────────────────────── محتوای لوح‌ها ─────────────────────────

    private fun hasAncient(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (AncientGlyphs.isAncient(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun panelText(spec: VrPanelSpec): Pair<CharSequence, Typeface> {
        if (spec.scriptName.isBlank()) return spec.text to appTf
        if (ScanPrefs.useAppFont(this)) {
            val paint = Paint().apply { typeface = appTf }
            val styled = AncientGlyphs.style(this, spec.text) { cp -> paint.hasGlyph(String(Character.toChars(cp))) }
            return styled to appTf
        }
        return spec.text to glyphTf
    }

    private suspend fun buildSpecs(): List<VrPanelSpec> {
        val out = ArrayList<VrPanelSpec>()
        out.addAll(VrPrefs.mine(this).take(6))
        val repo = DictionaryRepository.get(this)
        try { repo.ensureSeeded() } catch (e: CancellationException) { throw e } catch (_: Throwable) {}
        val words = try { repo.wordsForScript(script) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
        var cand = words.filter { it.term.isNotBlank() && it.term.length <= 18 && hasAncient(it.term) }
        if (cand.size < 4) cand = words.filter { it.term.isNotBlank() && it.term.length <= 18 }
        for (w in cand.distinctBy { it.term }.shuffled()) {
            if (out.size >= VrHallLayout.TEXT_SLOTS) break
            out.add(VrPanelSpec(w.term, script.name, w.farsi, w.english, w.phonetic))
        }
        return out
    }

    private fun loadContent() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { buildSpecs() }
            withContext(Dispatchers.Default) {
                for ((i, spec) in list.withIndex()) {
                    specs[i] = spec
                    val (txt, tf) = panelText(spec)
                    renderer.setPanelBitmap(i, VrPainter.panel(txt, tf, i + 1, list.size, spec.mine))
                }
                renderer.setPanelBitmap(VrHallLayout.SLOT_GRAND, VrPainter.grand(script.title, script.history, appTf))
                renderer.setPanelBitmap(VrHallLayout.SLOT_EXIT, VrPainter.exitSign(appTf))
            }
            if (list.isEmpty()) {
                Toast.makeText(
                    this@VrHallActivity,
                    AppLang.t("برای این دبیره هنوز واژه‌ای نیست؛ در صفحهٔ تالار، کتیبهٔ دلخواه اضافه کنید.", "There are no words for this script yet; add your own inscription on the hall screen."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // ───────────────────────── ترجمهٔ لوح انتخاب‌شده ─────────────────────────

    override fun onSlotSelected(slot: Int) {
        runOnUiThread { showCard(slot) }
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

    private fun showCard(slot: Int) {
        transJob?.cancel()
        if (slot < 0) { renderer.setCardBitmap(-1, null); return }
        val spec = specs.getOrNull(slot) ?: return
        transJob = lifecycleScope.launch {
            val (txt, tf) = panelText(spec)
            val loading = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, "", "", "", appTf, 1) }
            renderer.setCardBitmap(slot, loading)

            val sc = AncientScript.values().firstOrNull { it.name == spec.scriptName }
            val src = ScanPrefs.source(this@VrHallActivity, ScanFeature.VR_HALL)
            val tokens = spec.text.split(Regex("\\s+")).filter { it.isNotBlank() }.map { SmartTranslateEngine.TokenInput(it) }
            val langId = sc?.let { DictionaryRepository.get(this@VrHallActivity).languageIdFor(it) }.orEmpty()
            val oc = try {
                SmartTranslateEngine.translate(this@VrHallActivity, tokens, sc, langId, src, src.ai, sc?.title.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }

            val gloss = oc?.words?.firstOrNull { it.fa.isNotBlank() || it.en.isNotBlank() }
            val faText = if (oc != null && oc.found) oc.translation else spec.fa
            val enText = gloss?.en?.takeIf { it.isNotBlank() } ?: spec.en
            val phon = gloss?.phonetic?.takeIf { it.isNotBlank() } ?: spec.phonetic
            val primary = if (AppLang.isEnglish) enText.ifBlank { faText } else faText.ifBlank { enText }
            val other = if (AppLang.isEnglish) faText else enText
            val secondary = listOf(if (phon.isBlank()) "" else "[$phon]", if (other == primary) "" else other)
                .filter { it.isNotBlank() }.joinToString("    ")
            val origin = when {
                oc != null && oc.found -> AppLang.t("منبع: ${oc.origin.fa}", "Source: ${oc.origin.fa}")
                primary.isNotBlank() -> AppLang.t("منبع: فرهنگ واژگان", "Source: dictionary")
                else -> ""
            }
            val state = if (primary.isBlank()) 2 else 0
            val bmp = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, primary, secondary, origin, appTf, state) }
            renderer.setCardBitmap(slot, bmp)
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
        transJob?.cancel()
        renderer.release()
    }
}
