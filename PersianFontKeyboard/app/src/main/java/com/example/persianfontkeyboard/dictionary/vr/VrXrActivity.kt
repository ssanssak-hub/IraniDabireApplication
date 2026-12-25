package com.example.persianfontkeyboard.dictionary.vr

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.physical.VrPhysicalInput

/**
 * «تالار کتیبه‌ها» در حالت واقعیِ OpenXR: روی Meta Quest و هدست‌های OpenXR به‌صورت تمام‌غوطه‌ور (۳بعدی واقعی با
 * ردیابی ۶‌درجه‌آزادی، دو چشم، دسته‌ها) اجرا می‌شود. اگر OpenXR در دسترس نباشد، خودکار به تالار عادی برمی‌گردد.
 *
 * ورودی‌ها: استیک چپ = راه رفتن، استیک راست = چرخش، ماشه یا A/X = انتخاب (لوح یا نقطهٔ کف)، B/Y = بستن کارت.
 * بدون دسته: نگاه کن و صبر کن.
 */
class VrXrActivity : AppCompatActivity(), VrHallRenderer.Listener, VrXrRunner.Callback {

    private lateinit var renderer: VrHallRenderer
    private lateinit var content: VrHallContent
    private lateinit var status: TextView
    private var runner: VrXrRunner? = null
    private lateinit var audio: VrAudio
    private var fellBack = false
    private lateinit var phys: VrPhysicalInput

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        renderer = VrHallRenderer(this)
        renderer.art = VrCharacters.loadArt(this)
        VrJump.load(this)
        renderer.setTheme(VrPrefs.theme(this))
        renderer.setWeather(VrPrefs.weather(this))
        renderer.setEnv(VrPrefs.envAuto(this), VrPrefs.timeHour(this))
        renderer.setMinimap(VrPrefs.minimap(this))
        renderer.setWalkSpeed(VrPrefs.walkSpeedDm(this) / 10f)
        renderer.setFreeWalk(VrPrefs.freeWalk(this))
        renderer.setDwell(VrPrefs.dwellMs(this))
        renderer.xrSnapTurn = VrPrefs.xrSnapTurn(this)
        content = VrHallContent(this, renderer)
        audio = VrAudio(this).also {
            it.stepsEnabled = VrPrefs.sfx(this)
            it.ambienceEnabled = VrPrefs.sfx(this)
            it.breathEnabled = VrPrefs.breath(this)
            it.breathVolume = VrPrefs.breathVolume(this) / 100f
            it.volume = VrPrefs.sfxVolume(this) / 100f
        }
        renderer.setAudio(audio)

        // این صفحه روی هدست در فضای سه‌بعدی نمایش داده می‌شود؛ فقط روی گوشی (اگر کسی اشتباهاً باز کند) دیده می‌شود
        status = TextView(this).apply {
            text = AppLang.t("در حال ورود به تالار واقعی (OpenXR)…", "Entering the real VR hall (OpenXR)…")
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        val rootView = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(status, FrameLayout.LayoutParams(-1, -1))
        }
        setContentView(rootView)

        // کیبورد و ماوس فیزیکی (بلوتوثی، بی‌سیم، USB OTG): ماوس نشانگر شناور نسبت به جهت سر دارد
        phys = VrPhysicalInput(this, renderer, true, object : VrPhysicalInput.Host {
            override fun exitHall() { finish() }
        })
        phys.attach(rootView)

        content.load()
    }

    override fun onResume() {
        super.onResume()
        phys.applyPrefs()
        audio.resume()
        if (fellBack) return
        runner = VrXrRunner(this, renderer, this).also { it.start() }
    }

    override fun onPause() {
        super.onPause()
        phys.releaseKeys()
        phys.setCapture(false)
        audio.pause()
        runner?.stop()
        runner = null
    }

    override fun onDestroy() {
        super.onDestroy()
        content.close()
        audio.release()
        renderer.release()
    }

    // ───────── کیبورد و ماوس فیزیکی ─────────

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && phys.onBack(event)) return true
        val first = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_BUTTON_L1 -> { if (first) renderer.cameraMode = (renderer.cameraMode + 1) % 4; return true }
            KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_BUTTON_SELECT -> { if (first) renderer.hero = (renderer.hero + 1) % VrHero.values().size; return true }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_B -> { if (first && renderer.jump()) VrJump.playSound(); return true }
        }
        if (phys.onKeyDown(keyCode, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (phys.onKeyUp(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (phys.onGenericMotion(event)) return true
        return super.onGenericMotionEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (phys.onTouchLike(event)) return true
        return super.onTouchEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        phys.onWindowFocus(hasFocus)
    }

    override fun onPointerCaptureChanged(hasCapture: Boolean) {
        super.onPointerCaptureChanged(hasCapture)
        phys.onPointerCaptureChanged(hasCapture)
    }

    // ───────── VrXrRunner.Callback (نخ VrXr) ─────────

    override fun onXrReady() {
        runOnUiThread { status.text = AppLang.t("تالار آماده است", "The hall is ready") }
    }

    override fun onXrFailed(message: String) {
        runOnUiThread { fallBack(message) }
    }

    override fun onXrFinished() {
        runOnUiThread { finish() }
    }

    // ───────── VrHallRenderer.Listener (نخ VrXr) ─────────

    override fun onSlotSelected(slot: Int) {
        runOnUiThread { content.showCard(slot) }
    }

    /** بلور تم لمس شد: تم تازه را ذخیره و لوح‌ها را با رنگ‌های آن دوباره می‌کشیم. */
    override fun onThemeChanged(theme: VrTheme) {
        VrPrefs.setTheme(this, theme)
        runOnUiThread { content.applyTheme(theme) }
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
        runOnUiThread { fallBack(message) }
    }

    /** OpenXR روی این دستگاه راه نیفتاد؛ همان تالار را به‌صورت عادی (۲بعدی/تمام‌صفحه) باز می‌کنیم. */
    private fun fallBack(message: String) {
        if (fellBack || isFinishing) return
        fellBack = true
        runner?.stop()
        runner = null
        Toast.makeText(
            this,
            AppLang.t("حالت واقعی VR راه نیفتاد؛ تالار عادی باز می‌شود. ", "Real VR couldn't start; opening the normal hall. ") + message,
            Toast.LENGTH_LONG
        ).show()
        startActivity(Intent(this, VrHallActivity::class.java))
        finish()
    }
}
