package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * «تم متحرک» — قلم‌های متحرک طراحی آزاد به‌عنوان تم اپلیکیشن.
 *
 * ▪ تم متحرک یک لایهٔ زنده روی تم رنگی و حالت روشن/تیرهٔ انتخاب‌شده است؛ یعنی همهٔ
 *   تنظیمات تم ثابت (حالت روشن/تیره، پالت رنگی، پس‌زمینه) همچنان اعمال می‌شوند.
 * ▪ فهرست قلم‌ها همیشه زنده از FreeDesignPens.all خوانده می‌شود (هر قلمی که با
 *   شناسهٔ anim_ شروع شود). پس قلمِ تازه‌اضافه‌شده خودکار در فهرست تم می‌آید، قلمِ
 *   حذف‌شده یا ادغام‌شده خودکار به قلم هم‌ارزش (یا اولین قلم متحرک) تبدیل می‌شود و
 *   تغییر رنگ/نوع/عنوان یک قلم بلافاصله روی تم دیده می‌شود. گزینهٔ «همهٔ قلم‌ها» هم
 *   خودکار بین همهٔ قلم‌های متحرکِ موجود می‌چرخد.
 */
object AnimatedThemeManager {

    enum class ColorMode(val title: String) {
        PEN("رنگ خود قلم"),
        THEME("رنگ اصلی تم رنگی"),
        RAINBOW("رنگین‌کمانی (چرخان)")
    }

    enum class PathStyle(val title: String) {
        WAVES("موج‌های افقی"),
        SPIRAL("مارپیچ چرخان"),
        WANDER("پرسه (منحنی لیساژو)"),
        FRAME("قاب دور صفحه (کم‌مزاحم برای متن)")
    }

    /** شناسهٔ ویژه: همهٔ قلم‌های متحرک به‌ترتیب و خودکار. */
    const val ALL_PENS = "__all_animated__"

    data class Settings(
        val intensity: Int,
        val speedPercent: Int,
        val sizeDp: Int,
        val lines: Int,
        val colorMode: ColorMode,
        val path: PathStyle,
        val fps: Int,
        val showOnEditors: Boolean,
        val pauseInPowerSave: Boolean,
        val cycleSeconds: Int
    )

    private const val PREFS = "app_prefs"
    private const val K_ENABLED = "anim_theme_enabled"
    private const val K_PEN = "anim_theme_pen_id"
    private const val K_INTENSITY = "anim_theme_intensity"
    private const val K_SPEED = "anim_theme_speed"
    private const val K_SIZE = "anim_theme_size"
    private const val K_LINES = "anim_theme_lines"
    private const val K_COLOR_MODE = "anim_theme_color_mode"
    private const val K_PATH = "anim_theme_path"
    private const val K_FPS = "anim_theme_fps"
    private const val K_EDITORS = "anim_theme_on_editors"
    private const val K_POWER_SAVE = "anim_theme_pause_power_save"
    private const val K_CYCLE = "anim_theme_cycle_seconds"

    private const val OVERLAY_TAG = "persian_animated_theme_overlay"
    private const val PREVIEW_BG = 0xFF1B1630.toInt()
    private const val PREVIEW_FRAME = 0xFFE040FB.toInt()

    @Volatile
    private var lifecycleRegistered = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------
    // وضعیت و تنظیمات
    // ------------------------------------------------------------------

    fun isEnabled(c: Context): Boolean = prefs(c).getBoolean(K_ENABLED, false)

    fun storedPenId(c: Context): String = prefs(c).getString(K_PEN, ALL_PENS) ?: ALL_PENS

    fun save(c: Context, enabled: Boolean, penId: String) {
        prefs(c).edit().putBoolean(K_ENABLED, enabled).putString(K_PEN, penId).apply()
    }

    fun settings(c: Context): Settings {
        val p = prefs(c)
        return Settings(
            intensity = p.getInt(K_INTENSITY, 40).coerceIn(5, 100),
            speedPercent = p.getInt(K_SPEED, 100).coerceIn(25, 300),
            sizeDp = p.getInt(K_SIZE, 10).coerceIn(3, 40),
            lines = p.getInt(K_LINES, 3).coerceIn(1, 8),
            colorMode = runCatching {
                ColorMode.valueOf(p.getString(K_COLOR_MODE, ColorMode.PEN.name) ?: ColorMode.PEN.name)
            }.getOrDefault(ColorMode.PEN),
            path = runCatching {
                PathStyle.valueOf(p.getString(K_PATH, PathStyle.WAVES.name) ?: PathStyle.WAVES.name)
            }.getOrDefault(PathStyle.WAVES),
            fps = p.getInt(K_FPS, 20).coerceIn(8, 40),
            showOnEditors = p.getBoolean(K_EDITORS, false),
            pauseInPowerSave = p.getBoolean(K_POWER_SAVE, true),
            cycleSeconds = p.getInt(K_CYCLE, 12).coerceIn(3, 120)
        )
    }

    fun saveSettings(c: Context, s: Settings) {
        prefs(c).edit()
            .putInt(K_INTENSITY, s.intensity)
            .putInt(K_SPEED, s.speedPercent)
            .putInt(K_SIZE, s.sizeDp)
            .putInt(K_LINES, s.lines)
            .putString(K_COLOR_MODE, s.colorMode.name)
            .putString(K_PATH, s.path.name)
            .putInt(K_FPS, s.fps)
            .putBoolean(K_EDITORS, s.showOnEditors)
            .putBoolean(K_POWER_SAVE, s.pauseInPowerSave)
            .putInt(K_CYCLE, s.cycleSeconds)
            .apply()
    }

    fun resetSettings(c: Context) {
        prefs(c).edit()
            .remove(K_INTENSITY).remove(K_SPEED).remove(K_SIZE).remove(K_LINES)
            .remove(K_COLOR_MODE).remove(K_PATH).remove(K_FPS)
            .remove(K_EDITORS).remove(K_POWER_SAVE).remove(K_CYCLE)
            .apply()
    }

    // ------------------------------------------------------------------
    // کاتالوگ زندهٔ قلم‌های متحرک
    // ------------------------------------------------------------------

    private var cachedList: List<DesignPen> = emptyList()
    private var cachedKey = 0L

    /**
     * همهٔ قلم‌های متحرکِ فعلیِ طراحی آزاد (بدون پاک‌کن و بدون شناسهٔ تکراری).
     * اگر لیست FreeDesignPens.all تغییر کند، فهرست خودکار دوباره ساخته می‌شود.
     */
    fun animatedPens(): List<DesignPen> {
        val all = FreeDesignPens.all
        // علاوه بر هویت/تعداد، محتوا هم بررسی می‌شود تا ویرایش عنوان، نوع یا رنگ
        // بدون تغییر تعداد قلم‌ها نیز کش را بی‌اعتبار کند.
        var fingerprint = 1125899906842597L
        all.forEach { pen ->
            fingerprint = fingerprint * 31 + pen.id.hashCode()
            fingerprint = fingerprint * 31 + pen.title.hashCode()
            fingerprint = fingerprint * 31 + pen.kind.ordinal
            fingerprint = fingerprint * 31 + pen.preview
        }
        val key = fingerprint xor (all.size.toLong() shl 32)
        val cur = cachedList
        if (cur.isNotEmpty() && key == cachedKey) return cur
        val seen = HashSet<String>()
        val list = all.filter {
            it.kind != PenKind.ERASER && it.id.startsWith("anim_") && seen.add(it.id)
        }
        cachedList = list
        cachedKey = key
        return list
    }

    /**
     * قلم واقعیِ مربوط به شناسهٔ ذخیره‌شده. شناسهٔ حذف‌شده → قلم هم‌ارزش (نگاشت قدیمی
     * FreeDesignPens) → اولین قلم متحرک.
     */
    fun resolvePen(id: String, cycleSeconds: Int, nowMs: Long): DesignPen? {
        val list = animatedPens()
        if (list.isEmpty()) return null
        if (id == ALL_PENS) {
            val interval = cycleSeconds.coerceAtLeast(3) * 1000L
            return list[((nowMs / interval) % list.size).toInt()]
        }
        list.firstOrNull { it.id == id }?.let { return it }
        val alias = FreeDesignPens.byId(id)
        if (alias.kind != PenKind.ERASER && alias.id.startsWith("anim_")) return alias
        return list.first()
    }

    /** در حالت «همهٔ قلم‌ها» هنگام عوض‌شدن قلم، ظاهر شدنش نرم است. */
    fun cycleFade(id: String, cycleSeconds: Int, nowMs: Long): Float {
        if (id != ALL_PENS) return 1f
        val interval = cycleSeconds.coerceAtLeast(3) * 1000L
        return ((nowMs % interval) / 700f).coerceIn(0f, 1f)
    }

    /** اگر قلم ذخیره‌شده دیگر در کاتالوگ نیست، انتخاب را به قلم جایگزین تغییر می‌دهد. */
    fun normalizeStoredPen(c: Context) {
        val id = storedPenId(c)
        if (id == ALL_PENS) return
        val pen = resolvePen(id, 10, 0L) ?: return
        if (pen.id != id) prefs(c).edit().putString(K_PEN, pen.id).apply()
    }

    fun penTitle(id: String): String {
        if (id == ALL_PENS) return "همهٔ قلم‌های متحرک (چرخشی، خودکار)"
        return resolvePen(id, 10, 0L)?.title?.removePrefix("متحرک: ") ?: "—"
    }

    // ------------------------------------------------------------------
    // لایهٔ تم متحرک روی صفحه‌ها
    // ------------------------------------------------------------------

    private fun isEditorScreen(a: Activity): Boolean =
        a is FreeDesignActivity || a is ImageTextEditorActivity || a is SubtitleBurnActivity

    private fun shouldShow(a: Activity, s: Settings): Boolean {
        if (!isEnabled(a)) return false
        // تم چندرسانه‌ای (گیف / استیکر / فیلم) جای تم متحرک را می‌گیرد؛ هر دو هم‌زمان نمایش داده نمی‌شوند
        if (MultimediaThemeManager.isEnabled(a)) return false
        if (animatedPens().isEmpty()) return false
        if (!s.showOnEditors && isEditorScreen(a)) return false
        return true
    }

    private fun findOverlay(root: ViewGroup): View? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child.tag == OVERLAY_TAG) return child
        }
        return null
    }

    /** لایهٔ تم متحرک را (در صورت فعال بودن) به این Activity اضافه یا از آن حذف می‌کند. */
    fun applyToActivity(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        // کاتالوگ مشترک قلم‌ها را پیش از نمایش تم بازیابی کن.
        FreeDesignPens.initialize(activity)
        val decor = activity.window?.decorView as? ViewGroup ?: return
        val existing = findOverlay(decor)
        if (!shouldShow(activity, settings(activity))) {
            existing?.let { decor.removeView(it) }
            return
        }
        if (existing != null) {
            existing.bringToFront()
            return
        }
        val view = AnimatedThemeView(activity).apply {
            tag = OVERLAY_TAG
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        decor.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /** توسط ThemeManager.apply برای همهٔ Activityها یک‌بار ثبت می‌شود. */
    fun ensureLifecycle(context: Context) {
        FreeDesignPens.initialize(context)
        if (lifecycleRegistered) return
        val app = context.applicationContext as? Application ?: return
        lifecycleRegistered = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                activity.window?.decorView?.post { applyToActivity(activity) }
            }

            override fun onActivityResumed(activity: Activity) {
                applyToActivity(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    // ------------------------------------------------------------------
    // بخش «تم متحرک» داخل دیالوگ تم اپلیکیشن
    // ------------------------------------------------------------------

    /**
     * کادر انتخاب قلم + دکمهٔ تنظیمات؛ ThemeManager آن را زیر «نوع تم» می‌گذارد.
     * @param onPenChosen  هر بار کاربر قلم (یا «همهٔ قلم‌ها») را انتخاب کرد صدا زده می‌شود.
     */
    fun buildPickerSection(
        activity: Activity,
        initialPenId: String,
        onPenChosen: (String) -> Unit
    ): View {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        var current = initialPenId

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }

        val pw = dp(72)
        val ph = dp(38)
        val previewBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val previewView = ImageView(activity).apply { setImageBitmap(previewBmp) }
        val titleView = TextView(activity).apply {
            setTextColor(textColor)
            textSize = 14f
            setPadding(dp(10), 0, dp(10), 0)
            text = penTitle(current)
        }
        val changeText = TextView(activity).apply {
            text = "انتخاب قلم ›"
            setTextColor(ThemeManager.themeColor(activity, R.attr.appPrimary))
            textSize = 13f
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), secondary)
            }
            setOnClickListener {
                showPenChooser(activity, current) { id ->
                    current = id
                    titleView.text = penTitle(id)
                    onPenChosen(id)
                }
            }
        }
        row.addView(previewView, LinearLayout.LayoutParams(pw, ph))
        row.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(changeText)
        box.addView(row)

        box.addView(Button(activity).apply {
            text = "تنظیمات تم متحرک"
            setOnClickListener { showSettings(activity) }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = "تم متحرک روی تم رنگی و حالت روشن/تیره‌ای که پایین انتخاب می‌کنید اعمال می‌شود. " +
                "با افزودن، حذف یا تغییر هر قلم در قلم‌های متحرک طراحی آزاد، این فهرست و تم خودکار به‌روز می‌شوند."
            setTextColor(secondary)
            textSize = 11f
            setPadding(0, dp(6), 0, 0)
        })

        // پیش‌نمایش زنده تا وقتی دیالوگ باز است
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                if (!box.isAttachedToWindow) return
                val now = SystemClock.uptimeMillis()
                val pen = resolvePen(current, 3, now)
                if (pen != null) {
                    AnimatedThemeRenderer.drawPreview(
                        Canvas(previewBmp), pw, ph, pen, now,
                        PREVIEW_BG, PREVIEW_FRAME, dp(8).toFloat()
                    )
                    previewView.setImageBitmap(previewBmp)
                }
                handler.postDelayed(this, 80L)
            }
        }
        box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                handler.removeCallbacks(tick)
                handler.post(tick)
            }

            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(tick)
            }
        })
        return box
    }

    // ------------------------------------------------------------------
    // دیالوگ انتخاب قلم (پیش‌نمایش زندهٔ همهٔ قلم‌های متحرک)
    // ------------------------------------------------------------------

    private class PenViewHolder(
        val card: LinearLayout,
        val image: ImageView,
        val label: TextView
    ) : RecyclerView.ViewHolder(card) {
        var bitmap: Bitmap? = null
        var pen: DesignPen? = null
        var isAll = false
    }

    private class PenAdapter(
        val activity: Activity,
        val pens: List<DesignPen>,
        val currentId: String,
        val onPick: (String) -> Unit
    ) : RecyclerView.Adapter<PenViewHolder>() {

        private val d = activity.resources.displayMetrics.density
        private fun dp(v: Int) = (v * d).toInt()
        private val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        private val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        private val primary = ThemeManager.themeColor(activity, R.attr.appPrimary)

        override fun getItemCount(): Int = pens.size + 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PenViewHolder {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
            }
            val image = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_XY }
            val label = TextView(activity).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(textColor)
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(image, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ))
            card.addView(label, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            return PenViewHolder(card, image, label)
        }

        override fun onBindViewHolder(holder: PenViewHolder, position: Int) {
            val isAll = position == 0
            holder.isAll = isAll
            holder.pen = if (isAll) null else pens[position - 1]
            val id = if (isAll) ALL_PENS else pens[position - 1].id
            holder.label.text =
                if (isAll) "✨ همهٔ قلم‌های متحرک (چرخشی و خودکار)"
                else pens[position - 1].title.removePrefix("متحرک: ")
            if (holder.bitmap == null) {
                holder.bitmap = Bitmap.createBitmap(dp(150), dp(56), Bitmap.Config.ARGB_8888)
            }
            holder.card.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(if (id == currentId) 2 else 1), if (id == currentId) primary else secondary)
            }
            holder.card.setOnClickListener { onPick(id) }
        }

        override fun onViewRecycled(holder: PenViewHolder) {
            holder.bitmap = null
            holder.image.setImageDrawable(null)
        }

        fun render(h: PenViewHolder, now: Long) {
            val bmp = h.bitmap ?: return
            if (bmp.isRecycled || pens.isEmpty()) return
            val pen = if (h.isAll) pens[((now / 1500L) % pens.size).toInt()] else (h.pen ?: return)
            AnimatedThemeRenderer.drawPreview(
                Canvas(bmp), bmp.width, bmp.height, pen, now,
                PREVIEW_BG, PREVIEW_FRAME, dp(8).toFloat()
            )
            h.image.setImageBitmap(bmp)
        }
    }

    fun showPenChooser(activity: Activity, currentId: String, onPicked: (String) -> Unit) {
        val pens = animatedPens()
        if (pens.isEmpty()) {
            Toast.makeText(activity, "قلم متحرکی برای تم پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }
        val d = activity.resources.displayMetrics.density
        var dialogRef: AlertDialog? = null

        val penAdapter = PenAdapter(activity, pens, currentId) { id ->
            onPicked(id)
            dialogRef?.dismiss()
        }
        val rv = RecyclerView(activity).apply {
            layoutManager = GridLayoutManager(activity, 2).also { lm ->
                lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int = if (position == 0) 2 else 1
                }
            }
            this.adapter = penAdapter
            setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
            clipToPadding = false
        }
        // AlertDialog اندازهٔ view سفارشی را خودش تعیین می‌کند؛ پس حداقل ارتفاع را از قاب بیرونی می‌دهیم
        val holder = android.widget.FrameLayout(activity).apply {
            minimumHeight = (activity.resources.displayMetrics.heightPixels * 0.55f).toInt()
            addView(
                rv,
                android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                for (i in 0 until rv.childCount) {
                    val vh = rv.getChildViewHolder(rv.getChildAt(i)) as? PenViewHolder ?: continue
                    penAdapter.render(vh, now)
                }
                handler.postDelayed(this, 90L)
            }
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle("انتخاب قلم برای تم متحرک (${pens.size} قلم)")
            .setView(holder)
            .setNegativeButton("انصراف", null)
            .create()
        dialogRef = dialog
        dialog.setOnShowListener { handler.post(tick) }
        dialog.setOnDismissListener { handler.removeCallbacks(tick) }
        dialog.show()
    }

    // ------------------------------------------------------------------
    // دیالوگ تنظیمات تم متحرک
    // ------------------------------------------------------------------

    fun showSettings(activity: Activity, onSaved: () -> Unit = {}) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        val cur = settings(activity)

        var intensity = cur.intensity
        var speed = cur.speedPercent
        var size = cur.sizeDp
        var lines = cur.lines
        var colorMode = cur.colorMode
        var path = cur.path
        var fps = cur.fps
        var onEditors = cur.showOnEditors
        var powerSave = cur.pauseInPowerSave
        var cycle = cur.cycleSeconds

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        fun seek(label: String, lo: Int, hi: Int, value: Int, unit: String, onChange: (Int) -> Unit) {
            val tv = TextView(activity).apply {
                setTextColor(textColor)
                textSize = 13f
                text = "$label: $value$unit"
                setPadding(0, dp(10), 0, 0)
            }
            val bar = SeekBar(activity)
            bar.max = hi - lo
            bar.progress = (value - lo).coerceIn(0, hi - lo)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + lo
                    tv.text = "$label: $v$unit"
                    onChange(v)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            root.addView(tv)
            root.addView(bar)
        }

        fun <T> choice(title: String, items: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
            root.addView(TextView(activity).apply {
                text = title
                setTextColor(secondary)
                textSize = 12f
                setPadding(0, dp(14), 0, dp(2))
            })
            val group = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
            val ids = ArrayList<Pair<Int, T>>()
            items.forEach { (value, text) ->
                val rb = RadioButton(activity).apply {
                    id = View.generateViewId()
                    this.text = text
                    setTextColor(textColor)
                    textSize = 13f
                }
                group.addView(rb)
                ids.add(rb.id to value)
                if (value == selected) rb.isChecked = true
            }
            group.setOnCheckedChangeListener { _, checkedId ->
                ids.firstOrNull { it.first == checkedId }?.let { onPick(it.second) }
            }
            root.addView(group)
        }

        seek("شدت (شفافیت لایه)", 5, 100, intensity, "٪") { intensity = it }
        seek("سرعت حرکت", 25, 300, speed, "٪") { speed = it }
        seek("ضخامت قلم", 3, 40, size, "") { size = it }
        seek("تعداد خطوط", 1, 8, lines, "") { lines = it }
        seek("مدت نمایش هر قلم در حالت «همهٔ قلم‌ها»", 3, 120, cycle, " ثانیه") { cycle = it }

        choice("مسیر حرکت قلم", PathStyle.values().map { it to it.title }, path) { path = it }
        choice("رنگ قلم", ColorMode.values().map { it to it.title }, colorMode) { colorMode = it }
        choice(
            "کیفیت حرکت",
            listOf(
                12 to "کم‌مصرف (۱۲ فریم در ثانیه)",
                20 to "متعادل (۲۰ فریم در ثانیه)",
                30 to "روان (۳۰ فریم در ثانیه)"
            ),
            if (fps <= 15) 12 else if (fps <= 25) 20 else 30
        ) { fps = it }

        root.addView(CheckBox(activity).apply {
            text = "نمایش روی صفحه‌های ویرایش (طراحی آزاد، نوشتن روی عکس، زیرنویس فیلم)"
            setTextColor(textColor)
            textSize = 13f
            isChecked = onEditors
            setOnCheckedChangeListener { _, v -> onEditors = v }
        })
        root.addView(CheckBox(activity).apply {
            text = "توقف خودکار در حالت صرفه‌جویی باتری"
            setTextColor(textColor)
            textSize = 13f
            isChecked = powerSave
            setOnCheckedChangeListener { _, v -> powerSave = v }
        })

        AlertDialog.Builder(activity)
            .setTitle("تنظیمات تم متحرک")
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton("ذخیره") { _, _ ->
                saveSettings(
                    activity,
                    Settings(
                        intensity, speed, size, lines, colorMode, path, fps,
                        onEditors, powerSave, cycle
                    )
                )
                applyToActivity(activity)
                onSaved()
                Toast.makeText(activity, "تنظیمات تم متحرک ذخیره شد", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("پیش‌فرض") { _, _ ->
                resetSettings(activity)
                applyToActivity(activity)
                onSaved()
                Toast.makeText(activity, "تنظیمات تم متحرک به حالت پیش‌فرض برگشت", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
