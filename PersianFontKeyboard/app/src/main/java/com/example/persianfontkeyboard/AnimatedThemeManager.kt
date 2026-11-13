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
 *
 * ▪ «تم متحرک سه‌بعدی» ([Variant.THREE_D]) دقیقاً همین تم است (همان قوانین، همان تنظیمات،
 *   همان مسیرها و رنگ‌ها) با این تفاوت که فقط از قلم‌های سه‌بعدیِ طراحی آزاد استفاده می‌کند.
 *   فهرست آن هم زنده از FreeDesignPens.all ساخته می‌شود (هر قلمی که نوعش سه‌بعدی باشد
 *   یا شناسه‌اش با anim_3d_ شروع شود)؛ پس افزودن/حذف/ادغام هر قلم سه‌بعدی خودکار اعمال
 *   می‌شود. تنظیمات و قلم انتخابی هر نوع جدا ذخیره می‌شود و فقط یکی از آن‌ها فعال است.
 */
object AnimatedThemeManager {

    enum class ColorMode(val title: String) {
        PEN(AppLang.t("رنگ خود قلم", "The pen's own color")),
        THEME(AppLang.t("رنگ اصلی تم رنگی", "Main color of the color theme")),
        RAINBOW(AppLang.t("رنگین‌کمانی (چرخان)", "Rainbow (rotating)"))
    }

    enum class PathStyle(val title: String) {
        WAVES(AppLang.t("موج‌های افقی", "Horizontal waves")),
        SPIRAL(AppLang.t("مارپیچ چرخان", "Rotating spiral")),
        WANDER(AppLang.t("پرسه (منحنی لیساژو)", "Wandering (Lissajous curve)")),
        FRAME(AppLang.t("قاب دور صفحه (کم‌مزاحم برای متن)", "Frame around the page (least disruptive for text)"))
    }

    /** شناسهٔ ویژه: همهٔ قلم‌های متحرک به‌ترتیب و خودکار. */
    const val ALL_PENS = "__all_animated__"

    /** شناسهٔ ویژه: همهٔ قلم‌های سه‌بعدی متحرک به‌ترتیب و خودکار (تم متحرک سه‌بعدی). */
    const val ALL_PENS_3D = "__all_animated_3d__"

    /**
     * نوع تم متحرک. هر نوع تنظیمات، قلم انتخابی و لایهٔ خودش را دارد؛ فقط فهرست قلم‌ها فرق می‌کند.
     */
    enum class Variant(
        val keyPrefix: String,
        val allId: String,
        val themeName: String,
        val allPensName: String,
        val penTitlePrefix: String,
        val overlayTag: String
    ) {
        NORMAL(
            "anim_theme_", AnimatedThemeManager.ALL_PENS,
            AppLang.t("تم متحرک", "Animated theme"), AppLang.t("همهٔ قلم‌های متحرک", "All animated pens"), AppLang.t("متحرک: ", "Animated: "),
            "persian_animated_theme_overlay"
        ),
        THREE_D(
            "anim3d_theme_", AnimatedThemeManager.ALL_PENS_3D,
            AppLang.t("تم متحرک سه‌بعدی", "3D animated theme"), AppLang.t("همهٔ قلم‌های متحرک سه‌بعدی", "All 3D animated pens"), AppLang.t("سه‌بعدی: ", "3D: "),
            "persian_animated_theme_3d_overlay"
        );

        fun shortTitle(title: String): String = title.removePrefix(penTitlePrefix)
    }

    /** آیا این شناسه «همهٔ قلم‌ها» (در هر یک از دو نوع تم) است؟ */
    fun isAllId(id: String): Boolean = id == ALL_PENS || id == ALL_PENS_3D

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
    // پسوند کلیدها؛ کلید نهایی = پیشوند نوع تم + پسوند (برای تم متحرک معمولی همان کلیدهای قبلی)
    private const val K_ENABLED = "enabled"
    private const val K_PEN = "pen_id"
    private const val K_INTENSITY = "intensity"
    private const val K_SPEED = "speed"
    private const val K_SIZE = "size"
    private const val K_LINES = "lines"
    private const val K_COLOR_MODE = "color_mode"
    private const val K_PATH = "path"
    private const val K_FPS = "fps"
    private const val K_EDITORS = "on_editors"
    private const val K_POWER_SAVE = "pause_power_save"
    private const val K_CYCLE = "cycle_seconds"

    private fun key(v: Variant, suffix: String): String = v.keyPrefix + suffix

    private const val PREVIEW_BG = 0xFF1B1630.toInt()
    private const val PREVIEW_FRAME = 0xFFE040FB.toInt()

    @Volatile
    private var lifecycleRegistered = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------
    // وضعیت و تنظیمات
    // ------------------------------------------------------------------

    fun isEnabled(c: Context, v: Variant = Variant.NORMAL): Boolean =
        prefs(c).getBoolean(key(v, K_ENABLED), false)

    fun storedPenId(c: Context, v: Variant = Variant.NORMAL): String =
        prefs(c).getString(key(v, K_PEN), v.allId) ?: v.allId

    fun save(c: Context, enabled: Boolean, penId: String, v: Variant = Variant.NORMAL) {
        prefs(c).edit()
            .putBoolean(key(v, K_ENABLED), enabled)
            .putString(key(v, K_PEN), penId)
            .apply()
    }

    fun settings(c: Context, v: Variant = Variant.NORMAL): Settings {
        val p = prefs(c)
        return Settings(
            intensity = p.getInt(key(v, K_INTENSITY), 40).coerceIn(5, 100),
            speedPercent = p.getInt(key(v, K_SPEED), 100).coerceIn(25, 300),
            sizeDp = p.getInt(key(v, K_SIZE), 10).coerceIn(3, 40),
            lines = p.getInt(key(v, K_LINES), 3).coerceIn(1, 8),
            colorMode = runCatching {
                ColorMode.valueOf(p.getString(key(v, K_COLOR_MODE), ColorMode.PEN.name) ?: ColorMode.PEN.name)
            }.getOrDefault(ColorMode.PEN),
            path = runCatching {
                PathStyle.valueOf(p.getString(key(v, K_PATH), PathStyle.WAVES.name) ?: PathStyle.WAVES.name)
            }.getOrDefault(PathStyle.WAVES),
            fps = p.getInt(key(v, K_FPS), 20).coerceIn(8, 40),
            showOnEditors = p.getBoolean(key(v, K_EDITORS), false),
            pauseInPowerSave = p.getBoolean(key(v, K_POWER_SAVE), true),
            cycleSeconds = p.getInt(key(v, K_CYCLE), 12).coerceIn(3, 120)
        )
    }

    fun saveSettings(c: Context, s: Settings, v: Variant = Variant.NORMAL) {
        prefs(c).edit()
            .putInt(key(v, K_INTENSITY), s.intensity)
            .putInt(key(v, K_SPEED), s.speedPercent)
            .putInt(key(v, K_SIZE), s.sizeDp)
            .putInt(key(v, K_LINES), s.lines)
            .putString(key(v, K_COLOR_MODE), s.colorMode.name)
            .putString(key(v, K_PATH), s.path.name)
            .putInt(key(v, K_FPS), s.fps)
            .putBoolean(key(v, K_EDITORS), s.showOnEditors)
            .putBoolean(key(v, K_POWER_SAVE), s.pauseInPowerSave)
            .putInt(key(v, K_CYCLE), s.cycleSeconds)
            .apply()
    }

    fun resetSettings(c: Context, v: Variant = Variant.NORMAL) {
        prefs(c).edit()
            .remove(key(v, K_INTENSITY)).remove(key(v, K_SPEED)).remove(key(v, K_SIZE))
            .remove(key(v, K_LINES)).remove(key(v, K_COLOR_MODE)).remove(key(v, K_PATH))
            .remove(key(v, K_FPS)).remove(key(v, K_EDITORS)).remove(key(v, K_POWER_SAVE))
            .remove(key(v, K_CYCLE))
            .apply()
    }

    // ------------------------------------------------------------------
    // کاتالوگ زندهٔ قلم‌های متحرک
    // ------------------------------------------------------------------

    private class CatalogCache {
        var list: List<DesignPen> = emptyList()
        var key = 0L
    }

    private val normalCache = CatalogCache()
    private val threeDCache = CatalogCache()

    /** آیا این قلم در فهرست تم از نوع [v] می‌آید؟ */
    private fun belongs(v: Variant, pen: DesignPen): Boolean {
        if (pen.kind == PenKind.ERASER) return false
        return when (v) {
            Variant.NORMAL -> pen.id.startsWith("anim_")
            // هر قلمی که نوعش سه‌بعدی است (حتی قلمِ تازه‌ای که بعداً اضافه شود) یا شناسهٔ anim_3d_ دارد
            // قلم‌های سه‌بعدیِ ثابت (3d_) متحرک نیستند و به فهرست تم‌های متحرک نمی‌آیند
            Variant.THREE_D -> !pen.id.startsWith(FreeDesignPens3DStatic.PREFIX) &&
                (FreeDesignPens3D.isPen3D(pen.kind) || pen.id.startsWith("anim_3d_"))
        }
    }

    /**
     * فهرست قلم‌های تم از نوع [v]، زنده از FreeDesignPens.all (بدون پاک‌کن و بدون شناسهٔ تکراری).
     * اگر لیست FreeDesignPens.all تغییر کند، فهرست خودکار دوباره ساخته می‌شود.
     */
    fun pensFor(v: Variant): List<DesignPen> {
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
        val cache = if (v == Variant.THREE_D) threeDCache else normalCache
        val cur = cache.list
        if (cur.isNotEmpty() && key == cache.key) return cur
        val seen = HashSet<String>()
        val list = all.filter { belongs(v, it) && seen.add(it.id) }
        cache.list = list
        cache.key = key
        return list
    }

    /** همهٔ قلم‌های متحرکِ فعلیِ طراحی آزاد (تم متحرک معمولی). */
    fun animatedPens(): List<DesignPen> = pensFor(Variant.NORMAL)

    /** همهٔ قلم‌های سه‌بعدیِ فعلیِ طراحی آزاد (تم متحرک سه‌بعدی). */
    fun animated3DPens(): List<DesignPen> = pensFor(Variant.THREE_D)

    /**
     * قلم واقعیِ مربوط به شناسهٔ ذخیره‌شده. شناسهٔ حذف‌شده → قلم هم‌ارزش (نگاشت قدیمی
     * FreeDesignPens) → اولین قلمِ فهرست همان نوع تم.
     */
    fun resolvePen(id: String, cycleSeconds: Int, nowMs: Long, v: Variant = Variant.NORMAL): DesignPen? {
        val list = pensFor(v)
        if (list.isEmpty()) return null
        if (id == v.allId) {
            val interval = cycleSeconds.coerceAtLeast(3) * 1000L
            return list[((nowMs / interval) % list.size).toInt()]
        }
        list.firstOrNull { it.id == id }?.let { return it }
        val alias = FreeDesignPens.byId(id)
        if (belongs(v, alias)) return alias
        return list.first()
    }

    /** در حالت «همهٔ قلم‌ها» هنگام عوض‌شدن قلم، ظاهر شدنش نرم است. */
    fun cycleFade(id: String, cycleSeconds: Int, nowMs: Long): Float {
        if (!isAllId(id)) return 1f
        val interval = cycleSeconds.coerceAtLeast(3) * 1000L
        return ((nowMs % interval) / 700f).coerceIn(0f, 1f)
    }

    /** اگر قلم ذخیره‌شده دیگر در کاتالوگ نیست، انتخاب را به قلم جایگزین تغییر می‌دهد. */
    fun normalizeStoredPen(c: Context, v: Variant = Variant.NORMAL) {
        val id = storedPenId(c, v)
        if (id == v.allId) return
        val pen = resolvePen(id, 10, 0L, v) ?: return
        if (pen.id != id) prefs(c).edit().putString(key(v, K_PEN), pen.id).apply()
    }

    fun penTitle(id: String, v: Variant = Variant.NORMAL): String {
        if (id == v.allId) return AppLang.t("${v.allPensName} (چرخشی، خودکار)", "${v.allPensName} (rotating, automatic)")
        return resolvePen(id, 10, 0L, v)?.title?.let { v.shortTitle(it) } ?: "—"
    }

    // ------------------------------------------------------------------
    // لایهٔ تم متحرک روی صفحه‌ها
    // ------------------------------------------------------------------

    private fun isEditorScreen(a: Activity): Boolean =
        a is FreeDesignActivity || a is ImageTextEditorActivity || a is SubtitleBurnActivity

    private fun shouldShow(a: Activity, s: Settings, v: Variant): Boolean {
        if (!isEnabled(a, v)) return false
        // کاربر در «تنظیمات منو اصلی ← اولویت در تداخل» برای این صفحه، ظاهر منو یا انیمیشن خود صفحه را برگزیده است
        if (MenuLookPolicy.themeOverlayHidden(a)) return false
        // تم متحرک معمولی و سه‌بعدی هم‌زمان نمایش داده نمی‌شوند (ThemeManager فقط یکی را روشن می‌کند)
        if (v == Variant.THREE_D && isEnabled(a, Variant.NORMAL)) return false
        // تم چندرسانه‌ای (گیف / استیکر / فیلم) جای تم متحرک را می‌گیرد؛ هر دو هم‌زمان نمایش داده نمی‌شوند
        if (MultimediaThemeManager.isEnabled(a)) return false
        if (pensFor(v).isEmpty()) return false
        if (!s.showOnEditors && isEditorScreen(a)) return false
        return true
    }

    private fun findOverlay(root: ViewGroup, v: Variant): View? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child.tag == v.overlayTag) return child
        }
        return null
    }

    /** لایهٔ تم متحرک (معمولی یا سه‌بعدی) را در صورت فعال بودن به این Activity اضافه یا از آن حذف می‌کند. */
    fun applyToActivity(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        // کاتالوگ مشترک قلم‌ها را پیش از نمایش تم بازیابی کن.
        FreeDesignPens.initialize(activity)
        val decor = activity.window?.decorView as? ViewGroup ?: return
        for (v in Variant.values()) {
            val existing = findOverlay(decor, v)
            if (!shouldShow(activity, settings(activity, v), v)) {
                existing?.let { decor.removeView(it) }
                continue
            }
            if (existing != null) {
                existing.bringToFront()
                continue
            }
            val view = AnimatedThemeView(activity, v).apply {
                tag = v.overlayTag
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
        variant: Variant = Variant.NORMAL,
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
            text = penTitle(current, variant)
        }
        val changeText = TextView(activity).apply {
            text = AppLang.t("انتخاب قلم ›", "Choose pen ›")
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
                showPenChooser(activity, current, variant) { id ->
                    current = id
                    titleView.text = penTitle(id, variant)
                    onPenChosen(id)
                }
            }
        }
        row.addView(previewView, LinearLayout.LayoutParams(pw, ph))
        row.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(changeText)
        box.addView(row)

        box.addView(Button(activity).apply {
            text = AppLang.t("تنظیمات ${variant.themeName}", "${variant.themeName} settings")
            setOnClickListener { showSettings(activity, variant) }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        box.addView(TextView(activity).apply {
            text = if (variant == Variant.THREE_D) {
                AppLang.t("تم متحرک سه‌بعدی روی تم رنگی و حالت روشن/تیره‌ای که پایین انتخاب می‌کنید اعمال می‌شود. ", "The 3D animated theme is applied on the color theme and the light/dark mode you choose below. ") +
                    AppLang.t("با افزودن، حذف یا تغییر هر قلم در قلم‌های متحرک سه‌بعدیِ طراحی آزاد، این فهرست و تم خودکار به‌روز می‌شوند.", "By adding, removing or changing any pen in Free Design's 3D animated pens, this list and the theme update automatically.")
            } else {
                AppLang.t("تم متحرک روی تم رنگی و حالت روشن/تیره‌ای که پایین انتخاب می‌کنید اعمال می‌شود. ", "The animated theme is applied on the color theme and the light/dark mode you choose below. ") +
                    AppLang.t("با افزودن، حذف یا تغییر هر قلم در قلم‌های متحرک طراحی آزاد، این فهرست و تم خودکار به‌روز می‌شوند.", "By adding, removing or changing any pen in Free Design's animated pens, this list and the theme update automatically.")
            }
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
                val pen = resolvePen(current, 3, now, variant)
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
        val variant: Variant,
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
            val id = if (isAll) variant.allId else pens[position - 1].id
            holder.label.text =
                if (isAll) AppLang.t("✨ ${variant.allPensName} (چرخشی و خودکار)", "✨ ${variant.allPensName} (rotating and automatic)")
                else variant.shortTitle(pens[position - 1].title)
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

    fun showPenChooser(
        activity: Activity,
        currentId: String,
        variant: Variant = Variant.NORMAL,
        onPicked: (String) -> Unit
    ) {
        val pens = pensFor(variant)
        if (pens.isEmpty()) {
            Toast.makeText(
                activity,
                if (variant == Variant.THREE_D) AppLang.t("قلم سه‌بعدی برای تم پیدا نشد", "No 3D pen was found for the theme") else AppLang.t("قلم متحرکی برای تم پیدا نشد", "No animated pen was found for the theme"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val d = activity.resources.displayMetrics.density
        var dialogRef: AlertDialog? = null

        val penAdapter = PenAdapter(activity, pens, currentId, variant) { id ->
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
            .setTitle(AppLang.t("انتخاب قلم برای ${variant.themeName} (${pens.size} قلم)", "Choose a pen for ${variant.themeName} (${pens.size} pens)"))
            .setView(holder)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dialogRef = dialog
        dialog.setOnShowListener { handler.post(tick) }
        dialog.setOnDismissListener { handler.removeCallbacks(tick) }
        dialog.showStyled(MenuTarget.THEME_PICKER)
    }

    // ------------------------------------------------------------------
    // دیالوگ تنظیمات تم متحرک
    // ------------------------------------------------------------------

    fun showSettings(activity: Activity, variant: Variant = Variant.NORMAL, onSaved: () -> Unit = {}) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        val cur = settings(activity, variant)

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

        seek(AppLang.t("شدت (شفافیت لایه)", "Intensity (layer opacity)"), 5, 100, intensity, AppLang.t("٪", "%")) { intensity = it }
        seek(AppLang.t("سرعت حرکت", "Motion speed"), 25, 300, speed, AppLang.t("٪", "%")) { speed = it }
        seek(AppLang.t("ضخامت قلم", "Pen thickness"), 3, 40, size, "") { size = it }
        seek(AppLang.t("تعداد خطوط", "Number of lines"), 1, 8, lines, "") { lines = it }
        seek(AppLang.t("مدت نمایش هر قلم در حالت «همهٔ قلم‌ها»", "Display time of each pen in “All pens” mode"), 3, 120, cycle, AppLang.t(" ثانیه", " seconds")) { cycle = it }

        choice(AppLang.t("مسیر حرکت قلم", "Pen motion path"), PathStyle.values().map { it to it.title }, path) { path = it }
        choice(AppLang.t("رنگ قلم", "Pen color"), ColorMode.values().map { it to it.title }, colorMode) { colorMode = it }
        choice(
            AppLang.t("کیفیت حرکت", "Motion quality"),
            listOf(
                12 to AppLang.t("کم‌مصرف (۱۲ فریم در ثانیه)", "Low-usage (12 fps)"),
                20 to AppLang.t("متعادل (۲۰ فریم در ثانیه)", "Balanced (20 fps)"),
                30 to AppLang.t("روان (۳۰ فریم در ثانیه)", "Smooth (30 fps)")
            ),
            if (fps <= 15) 12 else if (fps <= 25) 20 else 30
        ) { fps = it }

        root.addView(CheckBox(activity).apply {
            text = AppLang.t("نمایش روی صفحه‌های ویرایش (طراحی آزاد، نوشتن روی عکس، زیرنویس فیلم)", "Show on editing screens (Free Design, Write on Image, video subtitles)")
            setTextColor(textColor)
            textSize = 13f
            isChecked = onEditors
            setOnCheckedChangeListener { _, v -> onEditors = v }
        })
        root.addView(CheckBox(activity).apply {
            text = AppLang.t("توقف خودکار در حالت صرفه‌جویی باتری", "Pause automatically in battery saver mode")
            setTextColor(textColor)
            textSize = 13f
            isChecked = powerSave
            setOnCheckedChangeListener { _, v -> powerSave = v }
        })

        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات ${variant.themeName}", "${variant.themeName} settings"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                saveSettings(
                    activity,
                    Settings(
                        intensity, speed, size, lines, colorMode, path, fps,
                        onEditors, powerSave, cycle
                    ),
                    variant
                )
                applyToActivity(activity)
                onSaved()
                Toast.makeText(activity, AppLang.t("تنظیمات ${variant.themeName} ذخیره شد", "${variant.themeName} settings saved"), Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(AppLang.t("پیش‌فرض", "Default")) { _, _ ->
                resetSettings(activity, variant)
                applyToActivity(activity)
                onSaved()
                Toast.makeText(activity, AppLang.t("تنظیمات ${variant.themeName} به حالت پیش‌فرض برگشت", "${variant.themeName} settings went back to default"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.THEME_PICKER)
    }
}
