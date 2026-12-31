package com.example.persianfontkeyboard.physical

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.showStyled

/**
 * «پشتیبانی از کیبورد و ماوس فیزیکی»: کیبورد و ماوسِ بلوتوثی، وای‌فای/بی‌سیم و USB OTG.
 * کیبورد فیزیکی جای کیبورد اپلیکیشن و کیبورد گوشی می‌نشیند و ماوس جای لمس انگشت است (با نشانگر).
 * همین تنظیم‌ها در تالار کتیبه‌ها (VR) هم اعمال می‌شود.
 */
class PhysicalInputActivity : BaseDictActivity(), PhysicalInputManager.Listener {

    override fun screenTitle(): String = AppLang.t("پشتیبانی از کیبورد و ماوس فیزیکی", "Physical keyboard & mouse support")

    private lateinit var statusLabel: TextView
    private lateinit var layoutBtn: android.widget.Button
    private lateinit var switchBtn: android.widget.Button
    private lateinit var pointerBtn: android.widget.Button
    private lateinit var styleBtn: android.widget.Button
    private lateinit var colorBtn: android.widget.Button
    private lateinit var padLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)

        // معرفی + کلید اصلی
        val intro = card()
        intro.addView(label(AppLang.t("⌨🖱 کیبورد و ماوس فیزیکی", "⌨🖱 Physical keyboard & mouse"), 16f, bold = true))
        intro.addView(
            label(
                AppLang.t(
                    "کیبورد و ماوس بلوتوثی، بی‌سیم (گیرندهٔ USB یا برنامه‌های کیبورد/ماوس از راه وای‌فای) و USB با کابل OTG پشتیبانی می‌شوند. با کیبورد فیزیکی، کیبورد اپلیکیشن و کیبورد گوشی کنار می‌رود و ماوس جای لمس انگشت است و نشانگرش دیده می‌شود. در تالار کتیبه‌ها (VR) هم کار می‌کنند.",
                    "Bluetooth, wireless (USB receiver or keyboard/mouse-over-Wi-Fi apps) and wired USB OTG devices are supported. With a physical keyboard the on-screen keyboards step aside; the mouse replaces finger touch and its pointer is shown. Both also work in the Inscription Hall (VR)."
                ), 12.5f, secondary = true
            ), lp(4)
        )
        intro.addView(check(AppLang.t("فعال بودن پشتیبانی از کیبورد و ماوس فیزیکی", "Physical keyboard & mouse support enabled"),
            PhysicalInputPrefs.enabled(this)) { PhysicalInputPrefs.setEnabled(this, it); PhysicalInputHook.onDevicesChanged() }, lp(8))
        content.addView(intro, lp(6))

        // وضعیت دستگاه‌ها
        val st = card()
        st.addView(label(AppLang.t("دستگاه‌های وصل‌شده", "Connected devices"), 14f, bold = true))
        statusLabel = label("", 12.5f)
        st.addView(statusLabel, lp(4))
        st.addView(button(AppLang.t("🔵 جفت‌کردن بلوتوث", "🔵 Pair Bluetooth"), filled = false) {
            openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
        }, lp(8))
        st.addView(button(AppLang.t("⌨ تنظیمات کیبورد فیزیکی سیستم", "⌨ System physical-keyboard settings"), filled = false) {
            openSettings(Settings.ACTION_HARD_KEYBOARD_SETTINGS)
        }, lp(4))
        st.addView(label(
            AppLang.t(
                "USB / OTG: کابل OTG یا گیرندهٔ بی‌سیم ۲٫۴ گیگاهرتزی را بزنید؛ خودکار شناخته می‌شود. وای‌فای: برنامه‌های «کیبورد و ماوس از راه وای‌فای» یک دستگاه ورودی مجازی می‌سازند که اینجا هم دیده و پشتیبانی می‌شود.",
                "USB / OTG: plug in an OTG cable or a 2.4 GHz receiver; it is detected automatically. Wi-Fi: keyboard/mouse-over-Wi-Fi apps create a virtual input device that is detected and supported here too."
            ), 12f, secondary = true
        ), lp(6))
        content.addView(st, lp(8))

        // کیبورد
        val kb = card()
        kb.addView(label(AppLang.t("کیبورد", "Keyboard"), 14f, bold = true))
        kb.addView(check(AppLang.t("چیدمان فارسی روی کیبورد فیزیکی (استاندارد ISIRI 9147)", "Persian layout on the physical keyboard (ISIRI 9147 standard)"),
            PhysicalInputPrefs.persianLayout(this)) { PhysicalInputPrefs.setPersianLayout(this, it); refresh() }, lp(6))
        layoutBtn = button("", filled = false) { toggleLanguage() }
        kb.addView(layoutBtn, lp(6))
        switchBtn = button("", filled = false) { chooseSwitch() }
        kb.addView(switchBtn, lp(4))
        kb.addView(check(AppLang.t("Shift + Space = نیم‌فاصله (ZWNJ)", "Shift + Space = zero-width non-joiner (ZWNJ)"),
            PhysicalInputPrefs.zwnjOnShiftSpace(this)) { PhysicalInputPrefs.setZwnjOnShiftSpace(this, it) }, lp(6))
        kb.addView(check(AppLang.t("ارقام فارسی (۱۲۳) به‌جای لاتین (123)", "Persian digits (۱۲۳) instead of Latin (123)"),
            PhysicalInputPrefs.persianDigits(this)) { PhysicalInputPrefs.setPersianDigits(this, it) }, lp(6))
        kb.addView(check(AppLang.t("با تایپ یا وصل شدن کیبورد فیزیکی، کیبورد اپلیکیشن و کیبورد گوشی خودکار بسته شوند", "Hide the app keyboard and the phone keyboard automatically when a physical keyboard is used"),
            PhysicalInputPrefs.hideSoftKeyboards(this)) { PhysicalInputPrefs.setHideSoftKeyboards(this, it); PhysicalInputHook.onDevicesChanged() }, lp(6))
        kb.addView(check(AppLang.t("با عوض شدن زبان پیام کوتاه نشان بده", "Show a short message when the language changes"),
            PhysicalInputPrefs.toastOnSwitch(this)) { PhysicalInputPrefs.setToastOnSwitch(this, it) }, lp(6))
        kb.addView(label(
            AppLang.t(
                "نکته: چیدمان فارسی روی صفحه‌های برنامه و کادر «متن روی عکس» کار می‌کند؛ بیشتر پنجره‌های کوچک دیگر همان چیدمان سیستم را دارند. کادرهای رمز، ایمیل و نشانی وب لاتین می‌مانند. اندروید Ctrl+Space را خودش برای عوض کردن کیبورد می‌گیرد؛ اگر کار نکرد Alt+Shift را بگذارید.",
                "Note: the Persian layout applies on the app's screens and in the “Text on photo” box; most other small dialogs keep the system layout. Password, e-mail and URL fields stay Latin. Android itself takes Ctrl+Space to switch keyboards; if it doesn't work, use Alt+Shift."
            ), 12f, secondary = true
        ), lp(6))
        content.addView(kb, lp(8))

        // ماوس
        val ms = card()
        ms.addView(label(AppLang.t("ماوس", "Mouse"), 14f, bold = true))
        ms.addView(label(
            AppLang.t(
                "ماوس در همهٔ صفحه‌ها جای لمس انگشت است: کلیک چپ = لمس، کشیدن = اسکرول، چرخ = اسکرول، کلیک راست = بازگشت (در استودیو ویرایش نگاره منوی لایه و در قلم نوری جابه‌جایی بوم). نشانگر همیشه دیده می‌شود.",
                "The mouse replaces finger touch on every screen: left click = tap, drag/wheel = scroll, right click = back (layer menu in the image studio, canvas pan in the stylus system). The pointer is always shown."
            ), 12f, secondary = true
        ), lp(4))
        pointerBtn = button("", filled = false) { choosePointer() }
        ms.addView(pointerBtn, lp(6))
        content.addView(ms, lp(8))

        // میان‌برهای ویرایشگرها
        val sc = card()
        sc.addView(label(AppLang.t("استودیو ویرایش نگاره و سامانه قلم نوری", "Image studio and stylus system"), 14f, bold = true))
        sc.addView(button(AppLang.t("⌨ راهنمای میان‌برهای کیبورد و ماوس", "⌨ Keyboard and mouse shortcuts"), filled = false) {
            ShortcutHelp.show(this)
        }, lp(6))
        content.addView(sc, lp(8))

        // تالار VR
        val vr = card()
        vr.addView(label(AppLang.t("تالار کتیبه‌ها (VR)", "Inscription Hall (VR)"), 14f, bold = true))
        vr.addView(check(AppLang.t("کیبورد و ماوس فیزیکی در تالار VR", "Physical keyboard & mouse in the VR hall"),
            PhysicalInputPrefs.vrEnabled(this)) { PhysicalInputPrefs.setVrEnabled(this, it) }, lp(6))
        vr.addView(check(AppLang.t("کلیدهای میان‌بر تالار (W A S D، Q E، Shift، فاصله، Esc، اعداد…)", "Hall shortcut keys (W A S D, Q E, Shift, Space, Esc, digits…)"),
            PhysicalInputPrefs.vrKeys(this)) { PhysicalInputPrefs.setVrKeys(this, it) }, lp(6))
        vr.addView(check(AppLang.t("با ورود به تالار، ماوس مستقیم نگاه را بچرخاند (قفل نشانگر؛ Tab یا کلیک وسط = برگشت)", "Start in mouse-look: the mouse turns the view directly (pointer locked; Tab or middle click toggles)"),
            PhysicalInputPrefs.vrStartMouseLook(this)) { PhysicalInputPrefs.setVrStartMouseLook(this, it) }, lp(6))
        vr.addView(check(AppLang.t("هدست OpenXR: ماوس نشانگر شناور دارد", "OpenXR headset: the mouse has a floating pointer"),
            PhysicalInputPrefs.vrXrMouseAim(this)) { PhysicalInputPrefs.setVrXrMouseAim(this, it) }, lp(6))
        vr.addView(check(AppLang.t("چرخ ماوس = راه رفتن جلو و عقب", "Mouse wheel = walk forward/back"),
            PhysicalInputPrefs.vrWheelWalk(this)) { PhysicalInputPrefs.setVrWheelWalk(this, it) }, lp(6))
        vr.addView(check(AppLang.t("چرخ ماوس برعکس", "Invert the mouse wheel"),
            PhysicalInputPrefs.vrWheelInvert(this)) { PhysicalInputPrefs.setVrWheelInvert(this, it) }, lp(6))
        vr.addView(check(AppLang.t("ماوس چپ‌دست (دکمهٔ راست = انتخاب، چپ = بستن کارت)", "Left-handed mouse (right button = select, left = close card)"),
            PhysicalInputPrefs.vrSwapButtons(this)) { PhysicalInputPrefs.setVrSwapButtons(this, it) }, lp(6))
        vr.addView(check(AppLang.t("حرکت عمودی ماوس برعکس", "Invert vertical mouse movement"),
            PhysicalInputPrefs.vrInvertY(this)) { PhysicalInputPrefs.setVrInvertY(this, it) }, lp(6))
        vr.addView(slider(AppLang.t("حساسیت ماوس (۱ تا ۱۰)", "Mouse sensitivity (1–10)"), 1, 10, PhysicalInputPrefs.vrSensitivity(this)) {
            PhysicalInputPrefs.setVrSensitivity(this, it)
        }, lp(6))
        styleBtn = button("", filled = false) { chooseStyle() }
        vr.addView(styleBtn, lp(6))
        colorBtn = button("", filled = false) { chooseColor() }
        vr.addView(colorBtn, lp(4))
        vr.addView(slider(AppLang.t("اندازهٔ نشانگر (۱ تا ۱۰)", "Pointer size (1–10)"), 1, 10, PhysicalInputPrefs.vrCursorSize(this)) {
            PhysicalInputPrefs.setVrCursorSize(this, it)
        }, lp(6))
        vr.addView(label(
            AppLang.t(
                "کلیدها: W A S D یا جهت‌ها حرکت • Q E چرخش • Shift دویدن • فاصله یا Enter انتخاب • ۱ تا ۹ و ۰ باز کردن لوح • Esc بستن کارت یا خروج • Tab نگاه با ماوس • R تنظیم دوبارهٔ جهت • T تم • G آب‌وهوا • M نقشه • P پنل • F علاقه‌مندی • H راهنما.\nماوس: کلیک چپ انتخاب • کشیدن چرخش • چرخ راه رفتن • کلیک راست بستن کارت • کلیک وسط نگاه با ماوس.",
                "Keys: W A S D or arrows move • Q E turn • Shift run • Space/Enter select • 1–9 and 0 open a plaque • Esc close card/exit • Tab mouse-look • R recenter • T theme • G weather • M map • P panel • F favorite • H help.\nMouse: left click select • drag to look • wheel to walk • right click closes card • middle click mouse-look."
            ), 12f, secondary = true
        ), lp(8))
        content.addView(vr, lp(8))

        // آزمایش
        val test = card()
        test.addView(label(AppLang.t("آزمایش", "Test"), 14f, bold = true))
        val box = input(AppLang.t("اینجا با کیبورد فیزیکی بنویسید…", "Type here with the physical keyboard…"), 2)
        test.addView(box, lp(6))
        padLabel = label(AppLang.t("ماوس را روی این کادر حرکت دهید، کلیک کنید یا چرخ را بچرخانید.", "Move the mouse over this box, click, or scroll the wheel."), 12.5f, center = true)
        padLabel.minimumHeight = dp(90)
        padLabel.gravity = android.view.Gravity.CENTER
        padLabel.background = roundBg(color(com.example.persianfontkeyboard.R.attr.appBackground), color(com.example.persianfontkeyboard.R.attr.appSecondaryText), 10)
        padLabel.setOnGenericMotionListener { _, ev -> padMotion(ev); true }
        padLabel.setOnTouchListener { _, ev -> padMotion(ev); true }
        test.addView(padLabel, lp(8))
        content.addView(test, lp(8))

        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        PhysicalInputManager.addListener(this)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        PhysicalInputManager.removeListener(this)
    }

    override fun onDevicesChanged() {
        runOnUiThread { refresh() }
    }

    // ───────────── ابزارها ─────────────

    private fun check(text: String, value: Boolean, onChange: (Boolean) -> Unit): CheckBox = CheckBox(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(textColor())
        isChecked = value
        setOnCheckedChangeListener { _, on -> onChange(on) }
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

    private fun openSettings(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: Throwable) {
            toast(AppLang.t("این تنظیم روی این دستگاه باز نشد.", "Couldn't open this setting on this device."))
        }
    }

    private fun refresh() {
        val list = PhysicalInputManager.devices(this)
        statusLabel.text = if (list.isEmpty()) {
            AppLang.t("هیچ کیبورد یا ماوس فیزیکی وصل نیست.", "No physical keyboard or mouse is connected.")
        } else {
            list.joinToString("\n") { d ->
                val kind = when {
                    d.isKeyboard && d.isMouse -> "⌨🖱"
                    d.isKeyboard -> "⌨"
                    else -> "🖱"
                }
                "$kind ${d.name}\n    ${PhysicalInputManager.linkTitle(d.link)}"
            }
        }
        layoutBtn.text = AppLang.t("زبان نوشتن الان: ", "Typing language now: ") +
            if (PhysicalInputPrefs.persianActive(this)) AppLang.t("فارسی", "Persian") else AppLang.t("انگلیسی", "English")
        layoutBtn.isEnabled = PhysicalInputPrefs.persianLayout(this)
        switchBtn.text = AppLang.t("میان‌بر تعویض زبان: ", "Language switch shortcut: ") +
            PhysicalInputPrefs.switchTitle(PhysicalInputPrefs.switchShortcut(this))
        pointerBtn.text = AppLang.t("شکل نشانگر ماوس: ", "Mouse pointer shape: ") +
            PhysicalInputPrefs.pointerShapeTitle(PhysicalInputPrefs.pointerShape(this))
        styleBtn.text = AppLang.t("شکل نشانگر در تالار VR: ", "Pointer shape in the VR hall: ") +
            PhysicalInputPrefs.cursorStyleTitle(PhysicalInputPrefs.vrCursorStyle(this))
        colorBtn.text = AppLang.t("رنگ نشانگر در تالار VR: ", "Pointer colour in the VR hall: ") +
            PhysicalInputPrefs.cursorColorTitle(PhysicalInputPrefs.vrCursorColor(this))
    }

    private fun toggleLanguage() {
        PhysicalInputPrefs.setPersianActive(this, !PhysicalInputPrefs.persianActive(this))
        refresh()
    }

    private fun chooseSwitch() {
        val all = SwitchShortcut.values().toList()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("میان‌بر تعویض زبان", "Language switch shortcut"))
            .setSingleChoiceItems(
                all.map { PhysicalInputPrefs.switchTitle(it) }.toTypedArray(),
                all.indexOf(PhysicalInputPrefs.switchShortcut(this))
            ) { d, i ->
                PhysicalInputPrefs.setSwitchShortcut(this, all[i]); d.dismiss(); refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun choosePointer() {
        val all = listOf(0, 1, 2, 3)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("شکل نشانگر ماوس", "Mouse pointer shape"))
            .setSingleChoiceItems(
                all.map { PhysicalInputPrefs.pointerShapeTitle(it) }.toTypedArray(),
                PhysicalInputPrefs.pointerShape(this)
            ) { d, i ->
                PhysicalInputPrefs.setPointerShape(this, all[i]); d.dismiss(); refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun chooseStyle() {
        val all = VrCursorStyle.values().toList()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("شکل نشانگر در تالار VR", "Pointer shape in the VR hall"))
            .setSingleChoiceItems(
                all.map { PhysicalInputPrefs.cursorStyleTitle(it) }.toTypedArray(),
                all.indexOf(PhysicalInputPrefs.vrCursorStyle(this))
            ) { d, i ->
                PhysicalInputPrefs.setVrCursorStyle(this, all[i]); d.dismiss(); refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun chooseColor() {
        val n = VrCursorPalette.colors.size
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رنگ نشانگر در تالار VR", "Pointer colour in the VR hall"))
            .setSingleChoiceItems(
                Array(n) { PhysicalInputPrefs.cursorColorTitle(it) },
                PhysicalInputPrefs.vrCursorColor(this)
            ) { d, i ->
                PhysicalInputPrefs.setVrCursorColor(this, i); d.dismiss(); refresh()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun padMotion(ev: MotionEvent) {
        val tool = when (ev.getToolType(0)) {
            MotionEvent.TOOL_TYPE_MOUSE -> AppLang.t("ماوس", "mouse")
            MotionEvent.TOOL_TYPE_FINGER -> AppLang.t("انگشت", "finger")
            MotionEvent.TOOL_TYPE_STYLUS -> AppLang.t("قلم", "stylus")
            else -> "?"
        }
        val b = ev.buttonState
        val buttons = buildString {
            if ((b and MotionEvent.BUTTON_PRIMARY) != 0) append(AppLang.t(" چپ", " left"))
            if ((b and MotionEvent.BUTTON_SECONDARY) != 0) append(AppLang.t(" راست", " right"))
            if ((b and MotionEvent.BUTTON_TERTIARY) != 0) append(AppLang.t(" وسط", " middle"))
        }
        val scroll = if (ev.actionMasked == MotionEvent.ACTION_SCROLL) {
            AppLang.t("\nچرخ: ", "\nWheel: ") + ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
        } else ""
        padLabel.text = AppLang.t("ورودی: ", "Input: ") + tool +
            "\nx=${ev.x.toInt()}  y=${ev.y.toInt()}" +
            (if (buttons.isNotEmpty()) AppLang.t("\nدکمه:", "\nButtons:") + buttons else "") + scroll
    }
}
