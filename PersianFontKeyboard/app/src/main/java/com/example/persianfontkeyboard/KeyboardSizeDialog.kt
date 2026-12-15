package com.example.persianfontkeyboard

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import kotlin.math.roundToInt

/**
 * پنجرهٔ «ابعاد کیبورد اپلیکیشن»: اندازه‌های آماده (فشرده / متعادل / بزرگ)، عرض، ارتفاع، اندازهٔ کلید،
 * جای کیبورد (چپ/وسط/راست)، چیدمان خودکار، نوار کنترل، جمع‌شدن خودکار نوار و قفل ابعاد.
 * همچنین گزینهٔ «نمایش متن ویرایشگر اصلی با فونت گوشی».
 *
 * پنجره بالای صفحه و بدون تیره‌کردن پس‌زمینه باز می‌شود تا کاربر هنگام حرکت دادن اسلایدرها،
 * تغییر کیبورد را زنده ببیند. وقتی قفل روشن است، همهٔ کنترل‌های تغییر ابعاد غیرفعال می‌شوند.
 */
object KeyboardSizeDialog {

    private class SliderRow(
        val bar: SeekBar,
        val label: TextView,
        val min: Int,
        val format: (Int) -> String
    ) {
        fun set(v: Int) {
            bar.progress = (v - min).coerceIn(0, bar.max)
            label.text = format(bar.progress + min)
        }
    }

    fun show(activity: Activity, c: KeyboardSizeController) {
        val s = c.settings
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        // هنگام همانگ‌سازی رابط با مقدارها، شنونده‌ها نباید دوباره تغییری ثبت کنند
        var syncing = false
        var resync: () -> Unit = {}
        var dialogRef: AlertDialog? = null

        val col = LinearLayout(activity)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(4))
        col.layoutDirection = AppLang.layoutDirection

        val info = TextView(activity)
        info.textSize = 12f
        info.text = (if (c.isVertical) AppLang.t("نمایهٔ فعلی: حالت عمودی", "Current profile: portrait")
        else AppLang.t("نمایهٔ فعلی: حالت افقی", "Current profile: landscape")) + "\n" +
                AppLang.t(
                    "تغییرها همان لحظه روی کیبورد اعمال می‌شود و چیدمان کلیدها خودکار تنظیم می‌شود. برای هر جهت صفحه، ابعاد جدا ذخیره می‌شود.",
                    "Changes apply to the keyboard instantly and the key layout adjusts automatically. Each screen orientation keeps its own size."
                )
        col.addView(info)

        // ---- اندازه‌های آماده ----
        val presetLabel = TextView(activity)
        presetLabel.textSize = 13f
        presetLabel.setPadding(0, dp(12), 0, 0)
        presetLabel.text = AppLang.t("اندازهٔ آماده", "Quick sizes")
        col.addView(presetLabel)

        val presetRow = LinearLayout(activity)
        presetRow.orientation = LinearLayout.HORIZONTAL
        val presetButtons = ArrayList<Button>()
        val presetNames = listOf(
            AppLang.t("فشرده", "Compact"),
            AppLang.t("متعادل", "Balanced"),
            AppLang.t("بزرگ", "Large")
        )
        for ((i, name) in presetNames.withIndex()) {
            val btn = Button(activity)
            btn.text = name
            btn.setOnClickListener {
                c.applyPreset(i)
                resync()
            }
            presetButtons.add(btn)
            presetRow.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        col.addView(presetRow)

        fun addSlider(
            minV: Int,
            maxV: Int,
            format: (Int) -> String,
            onUser: (Int) -> Unit,
            onStop: () -> Unit
        ): SliderRow {
            val label = TextView(activity)
            label.textSize = 13f
            label.setPadding(0, dp(12), 0, 0)
            val bar = SeekBar(activity)
            bar.max = maxV - minV
            val row = SliderRow(bar, label, minV, format)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = format(progress + minV)
                    if (fromUser && !syncing) onUser(progress + minV)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    onStop()
                }
            })
            col.addView(label)
            col.addView(
                bar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return row
        }

        fun addSwitch(text: String, onChange: (Boolean) -> Unit): SwitchCompat {
            val sw = SwitchCompat(activity)
            sw.text = text
            sw.textSize = 14f
            sw.setPadding(0, dp(10), 0, dp(2))
            sw.setOnCheckedChangeListener { _, checked ->
                if (!syncing) onChange(checked)
            }
            col.addView(sw)
            return sw
        }

        val pct: (Int) -> String = { v -> AppLang.t("${v}٪", "$v%") }
        val wr = c.widthRange()
        val hr = c.heightRange()

        val widthRow = addSlider(
            wr.first, wr.last,
            { v -> AppLang.t("عرض کیبورد: ", "Keyboard width: ") + pct(v) },
            { v -> c.setWidthPct(v.toFloat()) },
            { resync() }
        )
        val heightRow = addSlider(
            hr.first, hr.last,
            { v -> AppLang.t("ارتفاع کیبورد: ", "Keyboard height: ") + pct(v) },
            { v -> c.setHeightPct(v.toFloat()) },
            { resync() }
        )
        val keyRow = addSlider(
            (KeyboardSizeSettings.MIN_KEY_SCALE * 100f).roundToInt(),
            (KeyboardSizeSettings.MAX_KEY_SCALE * 100f).roundToInt(),
            { v -> AppLang.t("اندازهٔ کلیدها: ", "Key size: ") + pct(v) },
            { v -> c.setKeyScale(v / 100f) },
            { resync() }
        )

        // ---- جای کیبورد ----
        val alignLabel = TextView(activity)
        alignLabel.textSize = 13f
        alignLabel.setPadding(0, dp(14), 0, 0)
        alignLabel.text = AppLang.t("جای کیبورد روی صفحه", "Keyboard position on screen")
        col.addView(alignLabel)

        val group = RadioGroup(activity)
        group.orientation = RadioGroup.HORIZONTAL
        // چپ/وسط/راست فیزیکی هستند
        group.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val aligns = listOf(
            AppLang.t("چپ", "Left") to KeyboardSizeSettings.ALIGN_LEFT,
            AppLang.t("وسط", "Center") to KeyboardSizeSettings.ALIGN_CENTER,
            AppLang.t("راست", "Right") to KeyboardSizeSettings.ALIGN_RIGHT
        )
        for ((text, a) in aligns) {
            val rb = RadioButton(activity)
            rb.id = View.generateViewId()
            rb.text = text
            rb.tag = a
            group.addView(rb, RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        group.setOnCheckedChangeListener { g, checkedId ->
            if (!syncing) {
                val a = g.findViewById<RadioButton>(checkedId)?.tag as? Int
                if (a != null) c.setAlignment(a)
            }
        }
        col.addView(group)

        // ---- کلیدها ----
        val autoSwitch = addSwitch(
            AppLang.t("چیدمان خودکار کلیدها (ستون‌ها و اندازه با عرض هماهنگ شود)", "Auto key layout (columns and size follow the width)")
        ) { c.setAutoFit(it) }
        val barSwitch = addSwitch(
            AppLang.t("نمایش نوار کنترل بالای کیبورد", "Show the control bar above the keyboard")
        ) { c.setShowBar(it) }
        val collapseSwitch = addSwitch(
            AppLang.t("جمع‌شدن خودکار نوار کنترل به یک خط نازک", "Auto-collapse the control bar into a thin line")
        ) { c.setAutoCollapse(it) }
        val lockSwitch = addSwitch(
            AppLang.t("🔒 قفل ابعاد (تغییر نکند مگر خودم باز کنم)", "🔒 Lock size (don't change unless I unlock)")
        ) {
            c.setLocked(it)
            resync()
        }

        // ---- فونت متن ویرایشگر اصلی ----
        val phoneFontSwitch = addSwitch(
            AppLang.t("نمایش متن ویرایشگر اصلی با فونت گوشی", "Show main editor text in the phone's font")
        ) {
            s.phoneFontInEditor = it
            MainEditorFont.refresh(activity)
        }
        val phoneFontHint = TextView(activity)
        phoneFontHint.textSize = 11.5f
        phoneFontHint.text = AppLang.t(
            "خاموش: متن با فونت انتخاب‌شدهٔ اپلیکیشن نمایش داده می‌شود. روشن: متن کادر اصلی با فونت پیش‌فرض گوشی نمایش داده می‌شود (خروجی‌ها و کیبورد اپلیکیشن بدون تغییر می‌مانند).",
            "Off: the text uses the app's selected font. On: the main text box uses the phone's default font (exports and the app keyboard are unchanged)."
        )
        col.addView(phoneFontHint)

        val tip = TextView(activity)
        tip.textSize = 11.5f
        tip.setPadding(0, dp(10), 0, 0)
        tip.text = AppLang.t(
            "نکته: دوبار لمس دستگیره، بین اندازهٔ پیش‌فرض و اندازهٔ دلخواه شما جابه‌جا می‌شود. اگر نوار کنترل را پنهان کنید، با نگه داشتن دکمهٔ «بستن کیبورد اپلیکیشن» همین پنجره باز می‌شود.",
            "Tip: double-tapping the handle switches between the default size and your custom size. If you hide the control bar, long-press the “Close app keyboard” button to open this window."
        )
        col.addView(tip)

        fun updateEnabled() {
            val on = !s.locked
            widthRow.bar.isEnabled = on
            heightRow.bar.isEnabled = on
            keyRow.bar.isEnabled = on
            autoSwitch.isEnabled = on
            for (b in presetButtons) b.isEnabled = on
            for (i in 0 until group.childCount) group.getChildAt(i).isEnabled = on
            dialogRef?.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = on
        }

        fun syncUi() {
            syncing = true
            widthRow.set(c.widthPctForUi().roundToInt())
            heightRow.set(c.heightPctForUi().roundToInt())
            keyRow.set((s.keyScale * 100f).roundToInt())
            val a = c.alignForUi()
            for (i in 0 until group.childCount) {
                val rb = group.getChildAt(i) as RadioButton
                if ((rb.tag as? Int) == a) rb.isChecked = true
            }
            lockSwitch.isChecked = s.locked
            autoSwitch.isChecked = s.autoFit
            barSwitch.isChecked = s.showBar
            collapseSwitch.isChecked = s.autoCollapse
            phoneFontSwitch.isChecked = s.phoneFontInEditor
            syncing = false
            updateEnabled()
        }
        resync = { syncUi() }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("ابعاد کیبورد اپلیکیشن", "App keyboard size"))
            .setView(ScrollView(activity).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("بازنشانی", "Reset"), null)
            .create()
        dialogRef = dialog

        dialog.setOnShowListener {
            // «بازنشانی» بدون بسته شدن پنجره کار می‌کند تا نتیجه را همان‌جا ببینید
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                if (s.locked) {
                    c.notifyLocked()
                } else {
                    c.reset()
                    syncUi()
                }
            }
            updateEnabled()
        }

        // بالای صفحه و بدون تیره‌کردن پس‌زمینه؛ کیبورد پایین صفحه را زنده می‌بینید
        dialog.window?.let { w ->
            w.setDimAmount(0f)
            w.setGravity(Gravity.TOP)
        }

        syncUi()
        dialog.show()
    }
}
