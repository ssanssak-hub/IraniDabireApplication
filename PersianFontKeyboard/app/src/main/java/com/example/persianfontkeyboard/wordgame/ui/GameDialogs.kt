package com.example.persianfontkeyboard.wordgame.ui

import android.view.View
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import kotlinx.coroutines.launch

private fun content(st: GameStyle): LinearLayout = LinearLayout(st.ctx).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(st.dp(18), st.dp(12), st.dp(18), st.dp(8))
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    setBackgroundColor(st.surface)
}

private fun switchRow(st: GameStyle, title: String, on: Boolean, onChange: (Boolean) -> Unit): SwitchCompat =
    SwitchCompat(st.ctx).apply {
        text = title
        textSize = 13f
        setTextColor(st.text)
        isChecked = on
        minHeight = st.dp(48)
        setOnCheckedChangeListener { _: CompoundButton, v: Boolean -> onChange(v) }
    }

private fun radios(st: GameStyle, options: List<String>, selected: Int, onPick: (Int) -> Unit): RadioGroup =
    RadioGroup(st.ctx).apply {
        orientation = RadioGroup.VERTICAL
        options.forEachIndexed { i, t ->
            addView(RadioButton(st.ctx).apply {
                id = View.generateViewId()
                text = t
                textSize = 13f
                setTextColor(st.text)
                minHeight = st.dp(44)
                isChecked = i == selected
                setOnClickListener { onPick(i) }
            })
        }
    }

/** تنظیمات بازی: فونت، روش ساخت واژه، سرنخ، اندازهٔ مهره، لرزش، زمان‌سنج و جلوه‌های تصویری. */
object GameSettingsDialog {
    fun show(a: AppCompatActivity, onChanged: () -> Unit) {
        val st = GameStyle(a)
        val box = content(st)
        box.addView(st.label("فونت حروف", 13.5f, bold = true))
        box.addView(radios(st, listOf("فونت برنامه (دبیره‌ها؛ پیشنهادی)", "فونت پیش‌فرض گوشی"), GameSettings.fontMode(a)) {
            GameSettings.setFontMode(a, it); onChanged()
        })
        box.addView(st.label("روش ساخت واژه", 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf("لمس مهره‌ها به ترتیب", "وصل‌کردن مهره‌ها با کشیدن انگشت (مناسب خط‌های پیوسته)"), GameSettings.inputMode(a)) {
            GameSettings.setInputMode(a, it); onChanged()
        })
        box.addView(st.label("سرنخ اصلی مرحله", 13.5f, bold = true), st.lp(10))
        box.addView(radios(st, listOf("خودکار (آوانگاری اگر بود)", "معنی", "آوانگاری"), GameSettings.clueMode(a)) {
            GameSettings.setClueMode(a, it); onChanged()
        })
        box.addView(st.label("اندازهٔ حروف روی مهره‌ها", 13.5f, bold = true), st.lp(10))
        box.addView(SeekBar(a).apply {
            max = 60
            progress = GameSettings.tileScalePercent(a) - 80
            contentDescription = "اندازهٔ حروف"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) { GameSettings.setTileScalePercent(a, 80 + p); onChanged() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        box.addView(switchRow(st, "لرزش هنگام درست/غلط", GameSettings.haptics(a)) { GameSettings.setHaptics(a, it) }, st.lp(6))
        box.addView(switchRow(st, "نمایش زمان‌سنج", GameSettings.showTimer(a)) { GameSettings.setShowTimer(a, it); onChanged() })
        box.addView(switchRow(st, "جلوه‌های تصویری (انیمیشن مهره‌ها و کاغذرنگی)", GameSettings.effects(a)) { GameSettings.setEffects(a, it); onChanged() })
        box.addView(st.button("تنظیمات تیک واژه‌ها (درست ✓ / خطا ✗)", filled = false) {
            WordMarkSettingsDialog.show(a) { onChanged() }
        }, st.lp(8))
        AlertDialog.Builder(a)
            .setTitle("تنظیمات بازی واژگان")
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton("بستن", null)
            .show()
    }
}

/**
 * تنظیم تیک واژه‌ها؛ از همهٔ بخش‌ها (بازی، کارت‌های مرور، واژهٔ روز، کوییز، فرهنگ واژگان) باز می‌شود.
 * خاموش‌بودن یعنی هم ثبت و هم نمایش تیک متوقف می‌شود.
 */
object WordMarkSettingsDialog {
    fun show(a: AppCompatActivity, onChanged: () -> Unit = {}) {
        val st = GameStyle(a)
        val box = content(st)
        val sourceSwitches = ArrayList<SwitchCompat>()
        fun refreshEnabled(on: Boolean) = sourceSwitches.forEach { it.isEnabled = on }

        box.addView(st.label("کنار هر واژه‌ای که تمرین کرده‌اید، تیک «درست» یا «خطا» ثبت می‌شود.", 12f, dim = true))
        box.addView(switchRow(st, "ثبت و نمایش تیک واژه‌ها", WordMarkSettings.enabled(a)) {
            WordMarkSettings.setEnabled(a, it); refreshEnabled(it); onChanged()
        }, st.lp(6))
        box.addView(st.label("بخش‌هایی که تیک دارند", 13f, bold = true), st.lp(8))
        for (s in WordMarkSettings.SOURCES) {
            val sw = switchRow(st, s.title, WordMarkSettings.sourceEnabled(a, s.id)) {
                WordMarkSettings.setSourceEnabled(a, s.id, it); onChanged()
            }
            sw.isEnabled = WordMarkSettings.enabled(a)
            sourceSwitches.add(sw)
            box.addView(sw)
        }
        box.addView(st.label("نوع تیک‌های نمایش‌داده‌شده", 13f, bold = true), st.lp(8))
        box.addView(switchRow(st, "✓ درست", WordMarkSettings.showCorrect(a)) { WordMarkSettings.setShowCorrect(a, it); onChanged() })
        box.addView(switchRow(st, "✗ خطا", WordMarkSettings.showWrong(a)) { WordMarkSettings.setShowWrong(a, it); onChanged() })

        val counts: TextView = st.label("", 12f, dim = true)
        box.addView(counts, st.lp(8))
        a.lifecycleScope.launch {
            try {
                val (ok, bad) = WordMarks.counts(a)
                counts.text = "تیک‌های ذخیره‌شده: $ok درست، $bad خطا"
            } catch (e: Exception) {
                counts.text = ""
            }
        }
        box.addView(st.button("پاک‌کردن همهٔ تیک‌ها", filled = false) {
            AlertDialog.Builder(a)
                .setMessage("همهٔ تیک‌های درست و خطا پاک شود؟ این کار برگشت‌پذیر نیست.")
                .setPositiveButton("پاک کن") { _, _ ->
                    a.lifecycleScope.launch { WordMarks.clearAll(a); counts.text = "تیک‌های ذخیره‌شده: ۰"; onChanged() }
                }
                .setNegativeButton("انصراف", null)
                .show()
        }, st.lp(8))
        AlertDialog.Builder(a)
            .setTitle("تیک واژه‌ها")
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton("بستن", null)
            .show()
    }
}
