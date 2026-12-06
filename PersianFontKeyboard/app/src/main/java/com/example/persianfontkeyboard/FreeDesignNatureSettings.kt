package com.example.persianfontkeyboard

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * تنظیمات مشترک قلم‌های طبیعت (باران، برف، طوفان، برگ، شاخه، شکوفه، پاییز و باد).
 * مقدارها در SharedPreferences ذخیره می‌شوند و [FreeDesignNatureArt] هنگام رسم آن‌ها را می‌خواند.
 * توجه: تنظیمات برای کل بوم است، پس ضربه‌های قبلی هم هنگام رسم دوباره با مقدار تازه کشیده می‌شوند.
 */
object FreeDesignNatureSettings {

    private const val PREFS = "free_design_nature_settings"

    /** شدت بارش: ۰٫۳ (نم‌نم) تا ۲٫۲ (رگبار). */
    @Volatile var rainIntensity: Float = 1f

    /** زاویهٔ باد (شیب بارش و جهت وزش): منفی = به چپ. */
    @Volatile var wind: Float = 0.17f

    /** تراکم سرشاخه‌ها و برگ‌ها: ۰٫۵ تا ۲. */
    @Volatile var density: Float = 1f

    /** فصل درخت: ۰ خودکار، ۱ بهار، ۲ تابستان، ۳ پاییز، ۴ زمستان. */
    @Volatile var season: Int = 0

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        rainIntensity = p.getFloat("rain", 1f).coerceIn(0.3f, 2.2f)
        wind = p.getFloat("wind", 0.17f).coerceIn(-0.5f, 0.6f)
        density = p.getFloat("density", 1f).coerceIn(0.5f, 2f)
        season = p.getInt("season", 0).coerceIn(0, 4)
        loaded = true
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("rain", rainIntensity).putFloat("wind", wind)
            .putFloat("density", density).putInt("season", season).apply()
    }

    private fun slider(
        context: Context, parent: LinearLayout, title: String, min: Float, max: Float,
        value: Float, onChange: (Float) -> Unit
    ) {
        val dp = context.resources.displayMetrics.density
        val label = TextView(context).apply { text = title; setPadding(0, (10 * dp).toInt(), 0, 0) }
        val bar = SeekBar(context).apply {
            this.max = 100
            progress = (((value - min) / (max - min)) * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) onChange(min + (max - min) * p / 100f)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        parent.addView(label)
        parent.addView(bar)
    }

    fun showDialog(context: Context, onChanged: () -> Unit) {
        load(context)
        val dp = context.resources.displayMetrics.density
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (8 * dp).toInt(), (20 * dp).toInt(), (8 * dp).toInt())
        }
        slider(context, box, AppLang.t("شدت باران و برف (نم‌نم تا رگبار)", "Rain / snow intensity (drizzle to downpour)"), 0.3f, 2.2f, rainIntensity) { rainIntensity = it }
        slider(context, box, AppLang.t("باد (چپ تا راست)", "Wind (left to right)"), -0.5f, 0.6f, wind) { wind = it }
        slider(context, box, AppLang.t("تراکم شاخه و برگ", "Branch and leaf density"), 0.5f, 2f, density) { density = it }
        box.addView(TextView(context).apply {
            text = AppLang.t("فصل درخت", "Tree season")
            setPadding(0, (14 * dp).toInt(), 0, 0)
        })
        val names = arrayOf(
            AppLang.t("خودکار", "Auto"), AppLang.t("بهار", "Spring"), AppLang.t("تابستان", "Summer"),
            AppLang.t("پاییز", "Autumn"), AppLang.t("زمستان", "Winter")
        )
        val group = RadioGroup(context).apply { orientation = RadioGroup.VERTICAL }
        for ((i, n) in names.withIndex()) {
            group.addView(RadioButton(context).apply { id = 1000 + i; text = n; isChecked = (i == season) })
        }
        group.setOnCheckedChangeListener { _, id -> season = (id - 1000).coerceIn(0, 4) }
        box.addView(group)
        val scroll = ScrollView(context).apply { addView(box) }
        AlertDialog.Builder(context)
            .setTitle(AppLang.t("تنظیمات قلم‌های طبیعت", "Nature pen settings"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ -> save(context); onChanged() }
            .setNeutralButton(AppLang.t("پیش‌فرض", "Defaults")) { _, _ ->
                rainIntensity = 1f; wind = 0.17f; density = 1f; season = 0
                save(context); onChanged()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> loaded = false; load(context) }
            .show()
    }
}
