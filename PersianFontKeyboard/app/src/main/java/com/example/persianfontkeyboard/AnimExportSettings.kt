package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ScrollView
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


    /** ابزارهایی که پنجرهٔ مشترک به [Hooks.extraView] می‌دهد. */
    class Ctl(
        /** پیش‌نمایش و هشدار حافظه را دوباره حساب کن. */
        val refresh: () -> Unit,
        /** تنظیمات خروجی (مدت، نرخ فریم، مکث، کشیدن) را در پنجره اعمال کن. */
        val applyOpts: (Opts) -> Unit
    )

    /**
     * افزونه‌های اختیاری پنجرهٔ تنظیمات:
     * [sizing]/[sizingProvider] برای هشدار حافظه (provider هر بار اندازهٔ تازه را می‌دهد)،
     * [preview] برای پیش‌نمایشِ پخش‌شونده پیش از ساخت (روی نخ پس‌زمینه: پیشرفت ۰..۱، بیشینهٔ ضلع ← بیت‌مپ)،
     * [extraView] برای گزینه‌های ویژهٔ هر بخش، و [extraState]/[applyExtra] برای ذخیره و برگرداندن
     * همان گزینه‌ها در «قالب من».
     */
    class Hooks(
        val sizing: Sizing? = null,
        val sizingProvider: (() -> Sizing)? = null,
        val preview: ((progress: Float, maxSide: Int) -> Bitmap?)? = null,
        val extraView: ((Ctl) -> android.view.View)? = null,
        val extraState: (() -> Map<String, String>)? = null,
        val applyExtra: ((Map<String, String>) -> Unit)? = null
    )

    // ------------------------------------------------------------------ پیش‌تنظیم‌ها

    /** پیش‌تنظیم‌های آمادهٔ خروجی: با یک لمس مدت، نرخ فریم و مکث تنظیم می‌شود. */
    enum class Preset { STORY, TELEGRAM_STICKER, LIGHT_GIF, HIGH_QUALITY }

    /** تنظیمات هر پیش‌تنظیم؛ [naturalMs] مدت طبیعی انیمیشن است (برای کوتاه‌کردن تا سقف). */
    fun presetOpts(p: Preset, naturalMs: Long): Opts = when (p) {
        // استوری اینستاگرام: ۶ ثانیه، ۳۰ فریم (انیمیشن با سرعت عادی و سپس مکث روی نتیجه)
        Preset.STORY -> Opts(durationMs = 6_000L, fps = 30, holdMs = 0L, fit = false)
        // استیکر تلگرام: حداکثر ۳ ثانیه؛ طولانی‌تر از آن روی ۳ ثانیه فشرده می‌شود
        Preset.TELEGRAM_STICKER ->
            if (naturalMs > 3_000L) Opts(3_000L, 15, 0L, true) else Opts(0L, 15, 0L, false)
        // GIF سبک برای چت: نرخ فریم کم و حداکثر ۳ ثانیه
        Preset.LIGHT_GIF ->
            if (naturalMs > 3_000L) Opts(3_000L, 12, 0L, true) else Opts(0L, 12, 0L, false)
        // کیفیت بالا: روان‌ترین حرکت و نیم‌ثانیه مکث روی نتیجه
        Preset.HIGH_QUALITY -> Opts(0L, 30, 500L, false)
    }

    fun presetTitle(p: Preset): String = when (p) {
        Preset.STORY -> AppLang.t("📱 استوری اینستاگرام (۶ ثانیه، ۳۰ فریم)", "📱 Instagram story (6 s, 30 fps)")
        Preset.TELEGRAM_STICKER -> AppLang.t("✈ استیکر تلگرام (حداکثر ۳ ثانیه)", "✈ Telegram sticker (max 3 s)")
        Preset.LIGHT_GIF -> AppLang.t("💬 GIF سبک چت", "💬 Light chat GIF")
        Preset.HIGH_QUALITY -> AppLang.t("✨ کیفیت بالا", "✨ High quality")
    }

    // ------------------------------------------------------------------ محافظت در برابر کمبود حافظه

    /** اندازهٔ منبع و سقف عرض خروجی، برای پیش‌بینی حافظهٔ لازم پیش از شروع ساخت. */
    class Sizing(val srcW: Int, val srcH: Int, val maxW: Int, val sticker: Boolean = false)

    /** [fits] اگر با حافظهٔ آزاد جا می‌شود؛ وگرنه [suggestion] (در صورت وجود) تنظیمی است که جا می‌شود. */
    class MemoryAdvice(
        val neededBytes: Long,
        val availableBytes: Long,
        val fits: Boolean,
        val suggestion: Opts?,
        /** وضوح برای صرفه‌جویی کمتر از اندازهٔ دلخواه می‌شود (هرچند جا می‌شود). */
        val resolutionReduced: Boolean
    )

    /** نسبتی از حافظهٔ آزاد که اجازهٔ مصرف داریم (باقی برای رابط و کدکننده). */
    const val SAFE_FRACTION = 0.7

    /** حافظهٔ لازم برای نگه‌داشتن همهٔ فریم‌ها هم‌زمان (+ پس‌زمینه و فریم کاری)؛ استیکر نسخهٔ برش‌خورده هم می‌سازد. */
    fun neededBytes(plan: Plan, sticker: Boolean): Long {
        val frame = plan.width.toLong() * plan.height * 4L
        return frame * (plan.count + 2L) * (if (sticker) 2L else 1L)
    }

    /** حافظهٔ آزادِ باقی‌ماندهٔ پشتهٔ برنامه (بایت). */
    fun heapAvailable(): Long {
        val rt = Runtime.getRuntime()
        return (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())).coerceAtLeast(0L)
    }

    fun checkMemory(o: Opts, naturalMs: Long, speed: Float, sz: Sizing, available: Long = heapAvailable()): MemoryAdvice {
        fun planOf(x: Opts) = plan(x, naturalMs, speed, sz.srcW, sz.srcH, sz.maxW, sz.sticker)
        val budget = (available * SAFE_FRACTION).toLong()
        val base = planOf(o)
        val s0 = if (sz.srcW > sz.maxW) sz.maxW / sz.srcW.toFloat() else 1f
        val wantW = (sz.srcW * s0).toInt().and(1.inv()).coerceAtLeast(2)
        val reduced = base.width < wantW
        val need = neededBytes(base, sz.sticker)
        if (need <= budget) return MemoryAdvice(need, available, true, null, reduced)

        // پیشنهاد: اول نرخ فریم کمتر با همان مدت، بعد مدت کوتاه‌تر (با فشردن انیمیشن تا بریده نشود)
        val spd = if (speed > 0.01f) speed.toDouble() else 1.0
        val baseDur = if (o.durationMs > 0) o.durationMs else max(600L, (max(naturalMs, 400L) / spd).toLong())
        for (factor in doubleArrayOf(1.0, 0.75, 0.5, 0.35)) {
            for (f in FPS_CHOICES.sortedDescending().filter { it <= o.fps }) {
                if (factor == 1.0 && f == o.fps) continue
                val cand = if (factor == 1.0) o.copy(fps = f)
                else o.copy(fps = f, durationMs = max(600L, (baseDur * factor).toLong()), fit = true)
                if (neededBytes(planOf(cand), sz.sticker) <= budget) {
                    return MemoryAdvice(need, available, false, cand, reduced)
                }
            }
        }
        return MemoryAdvice(need, available, false, null, reduced)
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
     * [hooks] (اختیاری): پیش‌نمایش سه‌فریمی، هشدار حافظه و گزینه‌های ویژهٔ هر بخش.
     * دکمه‌های پیش‌تنظیم و گزینهٔ امضا همیشه هستند.
     */
    fun buildFields(
        activity: Activity,
        naturalMs: Long,
        speed: Float,
        hooks: Hooks? = null,
        onChange: () -> Unit = {}
    ): Pair<LinearLayout, () -> Opts> {
        val cur = load(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val autoSec = max(0.6, naturalMs / 1000.0 / (if (speed > 0.01f) speed else 1f))

        var readFn: (() -> Opts)? = null
        val memText = TextView(activity).apply { textSize = 12f; setPadding(0, dp(6), 0, dp(2)); visibility = android.view.View.GONE }
        val memBtn = Button(activity).apply { visibility = android.view.View.GONE }
        var applyOpts: (Opts) -> Unit = {}

        fun updateMemory() {
            val sz = hooks?.sizingProvider?.invoke() ?: hooks?.sizing ?: return
            val o = readFn?.invoke() ?: return
            val adv = checkMemory(o, naturalMs, speed, sz)
            val mb = { b: Long -> (b / (1024 * 1024)).toInt() }
            when {
                !adv.fits -> {
                    memText.visibility = android.view.View.VISIBLE
                    memText.setTextColor(0xFFD32F2F.toInt())
                    val sug = adv.suggestion
                    memText.text = AppLang.t(
                        "⚠ حافظهٔ دستگاه برای این تنظیمات کافی نیست (لازم ≈ ${mb(adv.neededBytes)} مگابایت، آزاد ≈ ${mb(adv.availableBytes)}).",
                        "⚠ Not enough device memory for these settings (needs ≈ ${mb(adv.neededBytes)} MB, free ≈ ${mb(adv.availableBytes)})."
                    ) + if (sug == null) AppLang.t(" مدت یا نرخ فریم را خیلی کمتر کنید.", " Lower the duration or frame rate a lot.") else ""
                    if (sug != null) {
                        memBtn.visibility = android.view.View.VISIBLE
                        val sec = if (sug.durationMs > 0) "%.1f".format(java.util.Locale.US, sug.durationMs / 1000.0) else "%.1f".format(java.util.Locale.US, autoSec)
                        memBtn.text = AppLang.t("اعمال پیشنهاد: ${sug.fps} فریم/ثانیه، $sec ثانیه", "Apply suggestion: ${sug.fps} fps, $sec s")
                        memBtn.setOnClickListener { applyOpts(sug) }
                    } else memBtn.visibility = android.view.View.GONE
                }
                adv.resolutionReduced -> {
                    memText.visibility = android.view.View.VISIBLE
                    memText.setTextColor(0xFFB26A00.toInt())
                    memText.text = AppLang.t(
                        "ℹ برای صرفه‌جویی در حافظه، وضوح تصویر کمی کم می‌شود؛ مدت یا نرخ فریم کمتر وضوح بیشتری می‌دهد.",
                        "ℹ The image resolution is lowered to save memory; a shorter duration or lower frame rate keeps it sharper."
                    )
                    memBtn.visibility = android.view.View.GONE
                }
                else -> { memText.visibility = android.view.View.GONE; memBtn.visibility = android.view.View.GONE }
            }
        }
        val changed = { updateMemory(); onChange() }

        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { changed() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }

        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun label(t: String) = TextView(activity).apply {
            text = t; textSize = 13f; setPadding(0, dp(8), 0, dp(2))
        }

        // ---- پیش‌نمایش پخش‌شونده (حلقه)
        val prov = hooks?.preview
        var previewSeq = 0
        var frames: List<Bitmap> = emptyList()
        var frameIdx = 0
        var loopRunning = false
        var loopDelay = 100L
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val loopView = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0x22888888)
        }
        val tick = object : Runnable {
            override fun run() {
                if (!loopRunning || frames.isEmpty()) return
                loopView.setImageBitmap(frames[frameIdx])
                frameIdx = (frameIdx + 1) % frames.size
                handler.postDelayed(this, loopDelay)
            }
        }
        fun kick() { handler.removeCallbacks(tick); if (loopRunning) handler.post(tick) }
        fun refreshPreview() {
            if (prov == null) return
            val my = ++previewSeq
            Thread {
                val n = 20
                val hold = 6
                val list = ArrayList<Bitmap>()
                try {
                    for (i in 0 until n + hold) {
                        val pr = if (i < n) (i + 1) / n.toFloat() else 1f
                        prov(pr, 320)?.let { list.add(it) }
                    }
                } catch (_: Throwable) {
                    // کمبود حافظه یا خطا: همان فریم‌هایی که ساخته شد نشان داده می‌شود
                }
                activity.runOnUiThread {
                    if (my == previewSeq && list.isNotEmpty()) {
                        frames = list
                        frameIdx = 0
                        loopDelay = (min(naturalMs, 3500L) / n).coerceIn(60L, 170L)
                        kick()
                    }
                }
            }.start()
        }
        if (prov != null) {
            root.addView(TextView(activity).apply {
                text = AppLang.t("پیش‌نمایش زنده (پیش از ساخت)", "Live preview (before creating)")
                textSize = 12f
            })
            root.addView(loopView, LinearLayout.LayoutParams(-1, dp(160)))
            loopView.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) { loopRunning = true; kick() }
                override fun onViewDetachedFromWindow(v: android.view.View) { loopRunning = false; handler.removeCallbacks(tick) }
            })
        }

        // ---- پیش‌تنظیم‌ها
        root.addView(label(AppLang.t("پیش‌تنظیم‌های آماده (یک لمس)", "Ready presets (one tap)")))
        val presetBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(presetBox)

        root.addView(memText)
        root.addView(memBtn)

        // ---- گزینه‌های ویژهٔ هر بخش (مثل سبک انیمیشن)
        hooks?.extraView?.let { build -> root.addView(build(Ctl(refresh = { refreshPreview(); updateMemory() }, applyOpts = { o -> applyOpts(o) }))) }

        // ---- امضا
        val sigCb = CheckBox(activity).apply {
            textSize = 13f
            isChecked = ExportSignature.load(activity).enabled
        }
        fun sigLabel() {
            val c = ExportSignature.load(activity)
            val what = when {
                c.text.isNotBlank() && ExportSignature.hasLogo(activity) -> "«${c.text.trim()}» + " + AppLang.t("لوگو", "logo")
                c.text.isNotBlank() -> "«${c.text.trim()}»"
                ExportSignature.hasLogo(activity) -> AppLang.t("لوگو", "logo")
                else -> ""
            }
            sigCb.text = AppLang.t("✍ امضا روی خروجی", "✍ Signature on the output") + if (what.isNotEmpty()) " — $what" else ""
        }
        sigLabel()
        sigCb.setOnClickListener {
            val c = ExportSignature.load(activity)
            val want = sigCb.isChecked
            if (want && c.text.isBlank() && !ExportSignature.hasLogo(activity)) {
                sigCb.isChecked = false
                ExportSignature.showSettings(activity) { sigCb.isChecked = ExportSignature.load(activity).enabled; sigLabel(); refreshPreview() }
            } else {
                ExportSignature.save(activity, c.copy(enabled = want))
                refreshPreview()
            }
        }
        val sigBtn = Button(activity).apply {
            text = AppLang.t("تنظیم امضا…", "Signature settings…")
            setOnClickListener {
                ExportSignature.showSettings(activity) { sigCb.isChecked = ExportSignature.load(activity).enabled; sigLabel(); refreshPreview() }
            }
        }
        root.addView(sigCb)
        root.addView(sigBtn)

        // ---- قالب‌های من
        root.addView(label(AppLang.t("قالب‌های من", "My templates")))
        val tplRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun afterTemplateApplied() {
            sigCb.isChecked = ExportSignature.load(activity).enabled
            sigLabel(); refreshPreview(); updateMemory()
        }
        val tplSave = Button(activity).apply {
            text = AppLang.t("💾 ذخیرهٔ تنظیمات فعلی…", "💾 Save current settings…"); textSize = 11f; isAllCaps = false
            setOnClickListener {
                val et = EditText(activity).apply { setSingleLine(); hint = AppLang.t("نام قالب (مثلاً استوری من)", "Template name (e.g. My story)") }
                val box = LinearLayout(activity).apply { setPadding(dp(20), dp(12), dp(20), dp(4)); addView(et, LinearLayout.LayoutParams(-1, -2)) }
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("ذخیره به‌عنوان قالب", "Save as template"))
                    .setView(box)
                    .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                        val name = ExportTemplates.cleanName(et.text.toString())
                        val o = readFn?.invoke()
                        if (name.isEmpty() || o == null) return@setPositiveButton
                        val vals = ExportTemplates.capture(activity, o, hooks?.extraState?.invoke() ?: emptyMap())
                        ExportTemplates.save(activity, ExportTemplates.upsert(ExportTemplates.load(activity), ExportTemplates.Template(name, vals)))
                        android.widget.Toast.makeText(activity, AppLang.t("قالب «$name» ذخیره شد", "Template \"$name\" saved"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
                    .showStyled()
            }
        }
        val tplLoad = Button(activity).apply {
            text = AppLang.t("📂 قالب‌ها…", "📂 Templates…"); textSize = 11f; isAllCaps = false
            setOnClickListener {
                val list = ExportTemplates.load(activity)
                if (list.isEmpty()) {
                    android.widget.Toast.makeText(activity, AppLang.t("هنوز قالبی ذخیره نشده است", "No template saved yet"), android.widget.Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("قالب‌های من", "My templates"))
                    .setItems(list.map { it.name }.toTypedArray()) { _, i ->
                        val t = list[i]
                        AlertDialog.Builder(activity)
                            .setTitle(t.name)
                            .setItems(arrayOf(AppLang.t("اعمال", "Apply"), AppLang.t("حذف", "Delete"))) { _, which ->
                                if (which == 0) {
                                    ExportTemplates.applyShared(activity, t.values)
                                    hooks?.applyExtra?.invoke(ExportTemplates.extrasOf(t.values))
                                    applyOpts(ExportTemplates.mapToOpts(t.values, readFn?.invoke() ?: cur))
                                    afterTemplateApplied()
                                } else {
                                    ExportTemplates.save(activity, ExportTemplates.remove(ExportTemplates.load(activity), t.name))
                                }
                            }
                            .setNegativeButton(AppLang.t("بستن", "Close"), null)
                            .showStyled()
                    }
                    .setNegativeButton(AppLang.t("بستن", "Close"), null)
                    .showStyled()
            }
        }
        tplRow.addView(tplSave, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        tplRow.addView(tplLoad, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        root.addView(tplRow)

        // ---- مدت و نرخ فریم و مکث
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
        fpsGroup.setOnCheckedChangeListener { _, _ -> changed() }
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
            setOnCheckedChangeListener { _, _ -> changed() }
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
        readFn = read
        applyOpts = { o ->
            durEt.setText(if (o.durationMs > 0) "%.1f".format(java.util.Locale.US, o.durationMs / 1000.0) else "")
            holdEt.setText("%.1f".format(java.util.Locale.US, o.holdMs / 1000.0))
            val idx = FPS_CHOICES.indexOf(o.fps).let { if (it < 0) 1 else it }
            fpsGroup.check(ids[idx])
            fitCb.isChecked = o.fit
            changed()
        }

        // دکمه‌های پیش‌تنظیم (دو در هر ردیف)
        val presets = Preset.values()
        var rowBox: LinearLayout? = null
        for ((i, pr) in presets.withIndex()) {
            if (i % 2 == 0) {
                rowBox = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                presetBox.addView(rowBox)
            }
            val b = Button(activity).apply {
                text = presetTitle(pr); textSize = 11f; isAllCaps = false
                setOnClickListener { applyOpts(presetOpts(pr, naturalMs)) }
            }
            rowBox!!.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }

        updateMemory()
        refreshPreview()
        return root to read
    }

    /** پنجرهٔ مستقلِ تنظیمات؛ پس از «ادامه» تنظیمات ذخیره و [onDone] صدا زده می‌شود. */
    fun show(activity: Activity, naturalMs: Long, speed: Float = 1f, hooks: Hooks? = null, onCancel: (() -> Unit)? = null, onDone: (Opts) -> Unit) {
        val d = activity.resources.displayMetrics.density
        val (fields, read) = buildFields(activity, naturalMs, speed, hooks)
        val holder = LinearLayout(activity).apply {
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
            addView(fields, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات خروجی متحرک", "Animated export settings"))
            .setView(ScrollView(activity).apply { addView(holder) })
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val o = read()
                save(activity, o)
                onDone(o)
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> onCancel?.invoke() }
            .showStyled()
            .setOnCancelListener { onCancel?.invoke() }
    }
}
