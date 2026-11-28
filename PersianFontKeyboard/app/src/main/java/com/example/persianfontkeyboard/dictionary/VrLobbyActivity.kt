package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.view.InputDevice
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.CheckBox
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.vr.VrDevice
import com.example.persianfontkeyboard.dictionary.vr.VrHallActivity
import com.example.persianfontkeyboard.dictionary.vr.VrPanelSpec
import com.example.persianfontkeyboard.dictionary.vr.VrPrefs
import com.example.persianfontkeyboard.dictionary.vr.VrTheme
import com.example.persianfontkeyboard.dictionary.vr.VrWeather
import com.example.persianfontkeyboard.showStyled

/**
 * «تالار VR» — گام بعدی AR: به‌جای گرفتن دوربین روی کتیبه، در یک کتابخانهٔ باستانی سه‌بعدی راه بروید
 * و کتیبه‌ها را از نزدیک بخوانید. این صفحه تنظیم‌ها را می‌گیرد و وارد تالار می‌کند.
 */
class VrLobbyActivity : ScanBaseActivity() {

    override val feature = ScanFeature.VR_HALL
    override fun screenTitle(): String = AppLang.t("تالار کتیبه‌ها (VR)", "Inscription hall (VR)")

    private lateinit var scriptBtn: android.widget.Button
    private lateinit var modeBtn: android.widget.Button
    private lateinit var themeBtn: android.widget.Button
    private lateinit var themeDesc: android.widget.TextView
    private lateinit var weatherBtn: android.widget.Button
    private lateinit var bestLabel: android.widget.TextView
    private lateinit var mineLabel: android.widget.TextView
    private lateinit var deviceLabel: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("یادگیری", "Learning")) { showLearningDialog() }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        content.addView(buildModeBar())

        // معرفی
        val intro = card()
        intro.addView(label(AppLang.t("🏛 تالار کتیبه‌های سه‌بعدی", "🏛 3D inscription hall"), 16f, bold = true))
        intro.addView(
            label(
                AppLang.t(
                    "وارد یک کتابخانهٔ باستانی شوید، میان ستون‌ها راه بروید و کتیبه‌ها را از نزدیک بخوانید. به هر لوح نگاه کنید و کمی صبر کنید (یا آن را لمس کنید) تا با همان موتور ترجمهٔ AR و حافظهٔ یادگیرنده ترجمه شود. می‌توانید کتیبه‌هایی را که با دوربین اسکن کرده‌اید هم روی دیوار ببینید.",
                    "Enter an ancient library, walk between the columns and read the inscriptions up close. Look at any plaque and wait a moment (or tap it) to translate it with the same engine and learning memory as AR translation. You can also see inscriptions you scanned with the camera on the wall."
                ), 12.5f, secondary = true
            ), lp(4)
        )
        content.addView(intro, lp(6))

        // دبیره و حالت نمایش
        val set = card()
        scriptBtn = button("", filled = false) { chooseScript() }
        set.addView(scriptBtn)
        modeBtn = button("", filled = false) { chooseMode() }
        set.addView(modeBtn, lp(6))
        themeBtn = button("", filled = false) { chooseTheme() }
        set.addView(themeBtn, lp(6))
        themeDesc = label("", 12f, secondary = true)
        set.addView(themeDesc, lp(2))
        set.addView(buildSourceButton { }, lp(6))
        set.addView(
            label(
                AppLang.t(
                    "فونت‌ها: خود واژه با فونت پیش‌فرض اپلیکیشن و ترجمهٔ زیر آن با فونت پیش‌فرض گوشی نشان داده می‌شود.",
                    "Fonts: the word itself uses the app's default font and the translation under it uses the phone's default font."
                ), 12f, secondary = true
            ), lp(6)
        )
        content.addView(set, lp(8))

        // تنظیم‌های عینک
        val vr = card()
        vr.addView(label(AppLang.t("تنظیم‌های حالت عینک", "Headset-mode settings"), 14f, bold = true))
        vr.addView(slider(AppLang.t("شدت اعوجاج عدسی", "Lens distortion"), 0, 12, (VrPrefs.lens(this) * 10).toInt()) { v ->
            VrPrefs.setLens(this, v / 10f)
        }, lp(6))
        vr.addView(slider(AppLang.t("فاصلهٔ دو چشم (میلی‌متر)", "Eye distance (mm)"), 50, 75, VrPrefs.ipdMm(this)) { v ->
            VrPrefs.setIpdMm(this, v)
        }, lp(6))
        vr.addView(slider(AppLang.t("مدت نگاه برای انتخاب (دهم ثانیه)", "Gaze time to select (tenths of a second)"), 6, 30, (VrPrefs.dwellMs(this) / 100L).toInt()) { v ->
            VrPrefs.setDwellMs(this, v * 100)
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("راه رفتن آزاد با جوی‌استیک یا دسته (خاموش = فقط پرش با دایره‌های کف؛ برای کسانی که زود دچار حالت تهوع می‌شوند بهتر است)", "Free walking with the stick or a gamepad (off = floor-circle jumps only; better if you get motion sick easily)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.freeWalk(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setFreeWalk(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t(
                "رفتن با نگاه به کف: به هر نقطهٔ کف نگاه کنید و ثابت بمانید تا به آنجا بروید (حالت عینک)",
                "Gaze-to-walk: look at any floor spot and hold still to glide there (headset mode)"
            )
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.gazeFloor(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setGazeFloor(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t(
                "راه رفتن خودکار: لمس صفحه یا دکمهٔ دسته (وقتی به چیزی نگاه نمی‌کنید) = راه رفتن به سمت نگاه؛ دوباره لمس = ایستادن (حالت عینک)",
                "Auto-walk: tap the screen or a gamepad button (when not looking at anything) = walk where you look; tap again = stop (headset mode)"
            )
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.autoWalk(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setAutoWalk(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(slider(AppLang.t("سرعت راه رفتن (دهم متر بر ثانیه)", "Walking speed (tenths of m/s)"), 8, 40, VrPrefs.walkSpeedDm(this)) { v ->
            VrPrefs.setWalkSpeedDm(this, v)
        }, lp(6))
        weatherBtn = button("", filled = false) { chooseWeather() }
        vr.addView(weatherBtn, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("چرخهٔ خودکار روز و شب (هر ۴ دقیقه یک شبانه‌روز)", "Automatic day/night cycle (one day every 4 minutes)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.envAuto(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setEnvAuto(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(slider(AppLang.t("ساعت شروع (یا ساعت ثابت): ۰ تا ۲۳", "Start hour (or fixed hour): 0–23"), 0, 23, VrPrefs.timeHour(this)) { v ->
            VrPrefs.setTimeHour(this, v)
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("نقشهٔ کوچک و ردیاب مکان (ثابت بالای صفحه)", "Mini-map and location tracker (fixed at the top of the screen)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.minimap(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setMinimap(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("راهنمای صوتی: خواندن آوانگاری و ترجمه با صدای گوشی", "Voice guide: read the phonetics and translation aloud")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.voice(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setVoice(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("صدای قدم‌ها و محیط (باد، باران، رعد)", "Footsteps and ambience (wind, rain, thunder)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.sfx(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setSfx(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("لرزش ملایم سر هنگام قدم زدن (نمایش عادی)", "Gentle head bob while walking (normal view)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.headBob(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setHeadBob(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(slider(AppLang.t("بلندی صدای قدم و محیط (۰ تا ۱۰۰)", "Footstep and ambience volume (0–100)"), 0, 100, VrPrefs.sfxVolume(this)) { v ->
            VrPrefs.setSfxVolume(this, v)
        }, lp(6))
        vr.addView(CheckBox(this).apply {
            text = AppLang.t("صدای نفس (نفس کشیدن هنگام ایستادن، نفس‌نفس هنگام راه رفتن)", "Breathing sound (calm breathing when standing, panting when walking)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = VrPrefs.breath(this@VrLobbyActivity)
            setOnCheckedChangeListener { _, on -> VrPrefs.setBreath(this@VrLobbyActivity, on) }
        }, lp(6))
        vr.addView(slider(AppLang.t("بلندی صدای نفس و نفس‌نفس (۰ تا ۱۰۰)", "Breathing and panting volume (0–100)"), 0, 100, VrPrefs.breathVolume(this)) { v ->
            VrPrefs.setBreathVolume(this, v)
        }, lp(6))
        bestLabel = label("", 12.5f, secondary = true)
        vr.addView(bestLabel, lp(6))
        // تنظیم‌های حالت واقعی OpenXR (فقط روی هدست‌ها)
        if (VrDevice.supportsOpenXr(this)) {
            vr.addView(CheckBox(this).apply {
                text = AppLang.t(
                    "حالت واقعی (OpenXR): چرخش پله‌ای ۳۰ درجه با استیک راست (خاموش = چرخش نرم؛ برای بیشتر افراد پله‌ای راحت‌تر است)",
                    "Real mode (OpenXR): 30° snap turning with the right stick (off = smooth turning; snap is more comfortable for most people)"
                )
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = VrPrefs.xrSnapTurn(this@VrLobbyActivity)
                setOnCheckedChangeListener { _, on -> VrPrefs.setXrSnapTurn(this@VrLobbyActivity, on) }
            }, lp(6))
        }
        content.addView(vr, lp(8))

        // کتیبه‌های من
        val mine = card()
        mineLabel = label("", 12.5f)
        mine.addView(mineLabel)
        mine.addView(button(AppLang.t("➕ افزودن کتیبهٔ دلخواه", "➕ Add my own inscription"), filled = false) { addMine() }, lp(6))
        mine.addView(button(AppLang.t("🗑 پاک کردن کتیبه‌های من", "🗑 Clear my inscriptions"), filled = false) {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("پاک کردن کتیبه‌های من؟", "Clear my inscriptions?"))
                .setPositiveButton(AppLang.t("پاک شود", "Clear")) { _, _ -> VrPrefs.clearMine(this); refresh() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }, lp(4))
        content.addView(mine, lp(8))

        // وضعیت دستگاه
        val dev = card()
        deviceLabel = label("", 12f, secondary = true)
        dev.addView(deviceLabel)
        content.addView(dev, lp(8))

        content.addView(button(AppLang.t("🚪 ورود به تالار", "🚪 Enter the hall")) {
            startActivity(VrDevice.hallIntent(this))
        }, lp(12))

        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun slider(title: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cap = label("", 12f, secondary = true)
        fun show(v: Int) { cap.text = "$title: $v" }
        show(value.coerceIn(min, max))
        box.addView(cap)
        box.addView(SeekBar(this).apply {
            this.max = max - min
            progress = value.coerceIn(min, max) - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    show(min + p)
                    if (fromUser) onChange(min + p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        return box
    }

    private fun refresh() {
        scriptBtn.text = AppLang.t("دبیرهٔ تالار: ", "Hall script: ") + VrPrefs.script(this).title
        val xrOn = VrDevice.supportsOpenXr(this) && VrPrefs.immersive(this)
        modeBtn.text = AppLang.t("نمایش: ", "View: ") + when {
            xrOn -> AppLang.t("واقعی ۳بعدی (OpenXR)", "Real 3D (OpenXR)")
            VrPrefs.stereo(this) -> AppLang.t("حالت عینک (دو چشمی)", "Headset mode (stereo)")
            else -> AppLang.t("عادی (تمام‌صفحه)", "Normal (full screen)")
        }
        val th = VrPrefs.theme(this)
        themeBtn.text = AppLang.t("تم تالار: ", "Hall theme: ") + th.title
        themeDesc.text = th.description
        weatherBtn.text = AppLang.t("آب‌وهوای تالار: ", "Hall weather: ") + VrPrefs.weather(this).title
        bestLabel.text = AppLang.t(
            "بازی «لوح درست را پیدا کن»: بلور سبز کنار ورودی • بهترین امتیاز: ", "Game “find the right plaque”: green crystal by the entrance • best score: "
        ) + VrPrefs.bestScore(this)
        val n = VrPrefs.mine(this).size
        mineLabel.text = AppLang.t("کتیبه‌های من روی دیوار: $n (از بخش AR یا دستی؛ حداکثر ۶ تا در هر ورود)", "My inscriptions on the wall: $n (from AR or added by hand; up to 6 per visit)")

        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null || sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
        val pad = InputDevice.getDeviceIds().any { id ->
            val s = InputDevice.getDevice(id)?.sources ?: 0
            (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        }
        val sb = StringBuilder()
        sb.append(AppLang.t("حسگر چرخش سر: ", "Head rotation sensor: ")).append(if (gyro) "✓" else "✗").append("\n")
        sb.append(AppLang.t("دستهٔ بازی: ", "Gamepad: ")).append(if (pad) AppLang.t("وصل است ✓", "connected ✓") else AppLang.t("وصل نیست", "not connected")).append("\n\n")
        if (VrDevice.supportsOpenXr(this)) {
            sb.append(AppLang.t(
                "هدست شناسایی شد (مثل Meta Quest). با «واقعی ۳بعدی (OpenXR)» کاملاً غوطه‌ور وارد تالار می‌شوید و با دو چشم و ردیابی کامل سر و بدن می‌بینید. استیک چپ = راه رفتن، استیک راست = چرخش، ماشه یا A/X = انتخاب لوح یا رفتن به دایرهٔ کف، B/Y = بستن کارت ترجمه. اگر دسته‌ای نبود، نگاه کنید و صبر کنید. اگر OpenXR راه نیفتد، خودکار تالار عادی (پنجرهٔ ۲بعدی) باز می‌شود.",
                "Headset detected (like Meta Quest). “Real 3D (OpenXR)” puts you fully inside the hall with true stereo and full head tracking. Left stick = walk, right stick = turn, trigger or A/X = select a plaque or jump to a floor circle, B/Y = close the translation card. Without controllers, look and wait. If OpenXR can't start, the normal hall (2D window) opens automatically."
            ))
        } else {
            sb.append(AppLang.t(
                "برای عینک گوشی‌محور: «حالت عینک» را بگذارید، گوشی را افقی در عینک بگذارید؛ با نگاه کردن و چند ثانیه صبر، انتخاب می‌شود. راه رفتن: ۱) به هر نقطهٔ کف نگاه کنید و ثابت بمانید تا بروید؛ ۲) لمس صفحه (یا دکمهٔ دسته) وقتی به چیزی نگاه نمی‌کنید = راه رفتن خودکار به سمت نگاه، لمس دوباره = ایستادن؛ ۳) دکمهٔ صدا بالا/پایین = جلو/عقب. نگه‌داشتن صفحه = تنظیم دوبارهٔ جهت. به بلور کنار ورودی نگاه کنید تا تم تالار عوض شود.",
                "For a phone-based headset: choose “Headset mode” and put the phone in landscape in the viewer; looking and waiting selects. To walk: 1) look at any floor spot and hold still to glide there; 2) tap the screen (or a gamepad button) while not looking at anything = auto-walk where you look, tap again = stop; 3) volume up/down = forward/back. Press and hold the screen = recenter. Look at the crystal by the entrance to change the hall theme."
            ))
        }
        deviceLabel.text = sb.toString()
    }

    private fun chooseScript() {
        val all = AncientScript.values()
        val cur = VrPrefs.script(this)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("دبیرهٔ تالار", "Hall script"))
            .setSingleChoiceItems(all.map { it.title }.toTypedArray(), all.indexOf(cur)) { d, i ->
                VrPrefs.setScript(this, all[i])
                d.dismiss()
                refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun chooseWeather() {
        val all = VrWeather.values()
        val cur = VrPrefs.weather(this)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("آب‌وهوای تالار", "Hall weather"))
            .setSingleChoiceItems(all.map { it.title }.toTypedArray(), all.indexOf(cur)) { d, i ->
                VrPrefs.setWeather(this, all[i])
                d.dismiss()
                refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun chooseTheme() {
        val all = VrTheme.values()
        val cur = VrPrefs.theme(this)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تم تالار", "Hall theme"))
            .setSingleChoiceItems(all.map { it.title + "\n" + it.description }.toTypedArray(), all.indexOf(cur)) { d, i ->
                VrPrefs.setTheme(this, all[i])
                d.dismiss()
                refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun chooseMode() {
        // کد حالت‌ها: ۰ عادی، ۱ عینک گوشی‌محور (Cardboard)، ۲ واقعی OpenXR (فقط هدست‌ها)
        val xr = VrDevice.supportsOpenXr(this)
        val modes = if (xr) listOf(2, 0, 1) else listOf(0, 1)
        val label = { m: Int ->
            when (m) {
                2 -> AppLang.t("واقعی ۳بعدی (OpenXR؛ هدست Meta Quest) — پیشنهادی", "Real 3D (OpenXR; Meta Quest headset) — recommended")
                0 -> AppLang.t("عادی (تمام‌صفحه؛ گوشی و پنجرهٔ ۲بعدی هدست)", "Normal (full screen; phone and headset 2D window)")
                else -> AppLang.t("حالت عینک (دو چشمی؛ گوشی در عینک)", "Headset mode (stereo; phone in a viewer)")
            }
        }
        val cur = if (xr && VrPrefs.immersive(this)) 2 else if (VrPrefs.stereo(this)) 1 else 0
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نوع نمایش", "View type"))
            .setSingleChoiceItems(modes.map(label).toTypedArray(), modes.indexOf(cur)) { d, i ->
                val m = modes[i]
                VrPrefs.setImmersive(this, m == 2)
                if (m != 2) VrPrefs.setStereo(this, m == 1)
                d.dismiss()
                refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun addMine() {
        val script = VrPrefs.script(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        val o = input(AppLang.t("متن کتیبه (با دبیرهٔ ${script.title})", "Inscription text (in ${script.title})"))
        val t = input(AppLang.t("ترجمه (اختیاری)", "Translation (optional)"))
        box.addView(o, lp(8))
        box.addView(t, lp(8))
        val dialogView = KeyboardDialogs.wrap(this, box, listOf(o, t), script.title, listOf(o))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن کتیبه", "Add an inscription"))
            .setView(dialogView)
            .setPositiveButton(AppLang.t("ثبت", "Save")) { _, _ ->
                val text = o.text.toString().trim()
                if (text.isNotEmpty()) {
                    VrPrefs.addMine(this, listOf(VrPanelSpec(text, script.name, t.text.toString().trim(), "", "", true)))
                    refresh()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
