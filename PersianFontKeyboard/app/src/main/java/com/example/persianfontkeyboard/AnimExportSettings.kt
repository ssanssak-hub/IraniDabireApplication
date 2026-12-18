package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * تنظیمات مشترکِ خروجی متحرک برای هر سه بخش: ویرایشگر اصلی، طراحی آزاد و رندر خودکار.
 *
 * مدت زمان دلخواه، نرخ فریم، مکث پایانی و «کشیدن انیمیشن روی مدت انتخابی» در یک جا نگه داشته می‌شود
 * و فریم‌ها بر اساس حافظه کوچک می‌شوند (به‌جای فشرده‌کردن زمان یا محدودکردن مدت).
 */
object AnimExportSettings {

    private const val PREFS = "anim_export_settings"
    private const val MEMORY_BUDGET_BYTES = 150L * 1024 * 1024
    private const val MAX_FRAMES = 1800
    private const val MAX_STICKER_FRAMES = 120

    /** [durationMs] صفر = خودکار؛ [holdMs] مکث روی فریم آخر (پیش‌فرض صفر تا تصویر «یخ» نزند). */
    data class Opts(val durationMs: Long, val fps: Int, val holdMs: Long, val fit: Boolean)

    /**
     * طرح ساخت فریم‌ها. [timeScale] = چند میلی‌ثانیهٔ زمانِ انیمیشن به‌ازای هر میلی‌ثانیهٔ فیلم.
     */
    data class Plan(
        val count: Int,
        val holdFrames: Int,
        val width: Int,
        val height: Int,
        val fps: Int,
        val timeScale: Double
    ) {
        /** زمان انیمیشن برای فریم شمارهٔ [i]. */
        fun timeAt(i: Int): Long = (i * 1000.0 / fps * timeScale).toLong()
        /** طول کل فیلم (میلی‌ثانیه) با احتساب مکث. */
        val totalMs: Long get() = (count + holdFrames) * 1000L / fps
        val animMs: Long get() = count * 1000L / fps
    }

    val FPS_CHOICES = intArrayOf(8, 12, 15, 24, 30)

    fun load(ctx: Context): Opts {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Opts(
            durationMs = p.getLong("duration_ms", 0L).coerceIn(0L, 120_000L),
            fps = p.getInt("fps", 12).let { if (it in FPS_CHOICES) it else 12 },
            holdMs = p.getLong("hold_ms", 0L).coerceIn(0L, 5_000L),
            fit = p.getBoolean("fit", false)
        )
    }

    fun save(ctx: Context, o: Opts) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("duration_ms", o.durationMs).putInt("fps", o.fps)
            .putLong("hold_ms", o.holdMs).putBoolean("fit", o.fit).apply()
    }

    /**
     * @param naturalMs مدت طبیعی انیمیشن (بدون سرعت پخش)
     * @param speed سرعت پخش (۱ = عادی)
     * @param srcW/srcH اندازهٔ منبع؛ [maxW] حداکثر عرض خروجی
     */
    fun plan(o: Opts, naturalMs: Long, speed: Float, srcW: Int, srcH: Int, maxW: Int, sticker: Boolean = false): Plan {
        val spd = if (speed > 0.01f) speed.toDouble() else 1.0
        val nat = max(naturalMs, 400L)
        val autoMs = max(600L, (nat / spd).toLong())
        val dur = if (o.durationMs > 0) o.durationMs else autoMs
        val fps = if (sticker) min(o.fps, 15) else o.fps
        val cap = if (sticker) MAX_STICKER_FRAMES else MAX_FRAMES
        var count = (dur / 1000.0 * fps).roundToInt().coerceIn(4, cap)

        val s0 = if (srcW > maxW) maxW / srcW.toFloat() else 1f
        var rw = (srcW * s0).toInt().and(1.inv()).coerceAtLeast(2)
        var rh = (srcH * s0).toInt().and(1.inv()).coerceAtLeast(2)
        fun bytes() = rw.toLong() * rh * 4L * count
        if (bytes() > MEMORY_BUDGET_BYTES) {
            val f = sqrt(MEMORY_BUDGET_BYTES.toDouble() / bytes())
            rw = (rw * f).toInt().and(1.inv()).coerceAtLeast(2)
            rh = (rh * f).toInt().and(1.inv()).coerceAtLeast(2)
        }
        // اگر حتی با کوچک‌ترین اندازهٔ معقول جا نشد، تعداد فریم کم می‌شود (آخرین راه)
        while (bytes() > MEMORY_BUDGET_BYTES && count > 8) count = (count * 0.9).toInt().coerceAtLeast(8)

        val timeScale = if (o.durationMs > 0 && o.fit) nat.toDouble() / dur else spd
        val hold = (o.holdMs / 1000.0 * fps).roundToInt().coerceAtLeast(0)
        return Plan(count, hold, rw, rh, fps, timeScale)
    }

    /**
     * فیلدهای تنظیمات (مدت، نرخ فریم، مکث، کشیدن) به‌صورت یک View؛ [read] مقدار فعلی را می‌خواند.
     * [onChange] هنگام هر تغییر صدا زده می‌شود (برای به‌روزکردن تخمین حجم).
     */
    fun buildFields(activity: Activity, naturalMs: Long, speed: Float, onChange: () -> Unit = {}): Pair<LinearLayout, () -> Opts> {
        val cur = load(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val autoSec = max(0.6, naturalMs / 1000.0 / (if (speed > 0.01f) speed else 1f))
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { onChange() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }

        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun label(t: String) = TextView(activity).apply {
            text = t; textSize = 13f; setPadding(0, dp(8), 0, dp(2))
        }

        root.addView(label(AppLang.t(
            "مدت زمان (ثانیه) — خالی یا ۰ = خودکار (%.1f ثانیه)".format(autoSec),
            "Duration (seconds) — empty or 0 = auto (%.1f s)".format(autoSec)
        )))
        val durEt = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            if (cur.durationMs > 0) setText("%.1f".format(java.util.Locale.US, cur.durationMs / 1000.0))
            hint = "%.1f".format(java.util.Locale.US, autoSec)
            gravity = Gravity.CENTER
            addTextChangedListener(watcher)
        }
        root.addView(durEt)

        root.addView(label(AppLang.t("نرم‌بودن حرکت (فریم در ثانیه)", "Motion smoothness (frames per second)")))
        val fpsGroup = RadioGroup(activity).apply { orientation = RadioGroup.HORIZONTAL }
        val ids = ArrayList<Int>()
        for (f in FPS_CHOICES) {
            val rb = RadioButton(activity).apply {
                text = f.toString(); textSize = 12f; id = android.view.View.generateViewId()
                isChecked = f == cur.fps
            }
            ids.add(rb.id); fpsGroup.addView(rb)
        }
        fpsGroup.setOnCheckedChangeListener { _, _ -> onChange() }
        root.addView(fpsGroup)

        root.addView(label(AppLang.t("مکث روی فریم آخر (ثانیه، ۰ = بدون مکث)", "Hold on last frame (seconds, 0 = none)")))
        val holdEt = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("%.1f".format(java.util.Locale.US, cur.holdMs / 1000.0)); gravity = Gravity.CENTER
            addTextChangedListener(watcher)
        }
        root.addView(holdEt)

        val fitCb = CheckBox(activity).apply {
            text = AppLang.t(
                "انیمیشن را روی همین مدت بکش/فشرده کن (سرعت تغییر می‌کند)",
                "Stretch/compress the animation to this duration (changes speed)"
            )
            textSize = 12f
            isChecked = cur.fit
            setOnCheckedChangeListener { _, _ -> onChange() }
        }
        root.addView(fitCb)

        val read: () -> Opts = {
            val sec = durEt.text.toString().replace('٫', '.').toDoubleOrNull() ?: 0.0
            val hold = holdEt.text.toString().replace('٫', '.').toDoubleOrNull() ?: 0.0
            val idx = ids.indexOf(fpsGroup.checkedRadioButtonId).let { if (it < 0) 1 else it }
            Opts(
                durationMs = (sec * 1000).toLong().coerceIn(0L, 120_000L),
                fps = FPS_CHOICES[idx],
                holdMs = (hold * 1000).toLong().coerceIn(0L, 5_000L),
                fit = fitCb.isChecked
            )
        }
        return root to read
    }

    /** پنجرهٔ مستقلِ تنظیمات؛ پس از «ادامه» تنظیمات ذخیره و [onDone] صدا زده می‌شود. */
    fun show(activity: Activity, naturalMs: Long, speed: Float = 1f, onDone: (Opts) -> Unit) {
        val d = activity.resources.displayMetrics.density
        val (fields, read) = buildFields(activity, naturalMs, speed)
        val holder = LinearLayout(activity).apply {
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
            addView(fields, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات خروجی متحرک", "Animated export settings"))
            .setView(holder)
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val o = read()
                save(activity, o)
                onDone(o)
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
    }
}
