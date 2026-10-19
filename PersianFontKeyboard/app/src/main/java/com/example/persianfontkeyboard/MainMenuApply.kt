package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.util.WeakHashMap

/**
 * اعمال ظاهر «منو اصلی» (فونت، رنگ، افکت، سایه، جعبه، حرکت) روی بخش‌هایی که کاربر در
 * «تنظیمات منو اصلی ← محل‌های اعمال» تیک زده است ([MenuTarget]).
 *
 * اصول:
 *  ▪ اگر بخشی تیک نخورده باشد، هیچ تغییری در آن بخش داده نمی‌شود (پیش‌فرض: فقط منو اصلی).
 *  ▪ ظاهر اصلیِ هر متن پیش از تغییر ذخیره می‌شود و با غیرفعال‌کردن یا بازنشانی، کامل برمی‌گردد.
 *  ▪ فونت فقط روی متن‌هایی با فونت پیش‌فرض سیستم اعمال می‌شود؛ متن‌هایی که برنامه برایشان فونت
 *    ویژه گذاشته (فونت دبیره‌ها، فونت انتخابی کاربر، کادرهای تایپ) دست‌نخورده می‌مانند تا حروف
 *    باستانی خراب نشوند.
 *  ▪ افکت‌های متحرک فقط در «منو اصلی متحرک» اجرا می‌شوند، روی متن‌های کوتاه و با سقف تعداد،
 *    تا برنامه سنگین نشود؛ با تغییر متن از طرف برنامه خودکار متوقف و دوباره شروع می‌شوند.
 *  ▪ ✨ کادر اصلی صفحه (textDisplay) هنگام عدم فوکوس (کیبورد بسته) انیمیشن می‌گیرد، اما هنگام
 *    تایپ (فوکوس) انیمیشن متوقف می‌شود تا مکان‌نما نپرد و تایپ روان بماند.
 */
object MainMenuApply {

    /**
     * برچسبی که روی متن‌های سفیدِ سربرگ‌های رنگی و دکمه‌های پر گذاشته می‌شود تا رنگ منو روی آن‌ها
     * اعمال نشود و خوانایی‌شان روی پس‌زمینهٔ رنگی از بین نرود (بقیهٔ ظاهر منو همچنان اعمال می‌شود).
     */
    const val KEEP_COLOR = "main_menu_keep_color"

    private const val MAX_FX = 24
    private const val MAX_FX_TEXT_LEN = 90
    private const val DEBOUNCE_MS = 48L

    // ------------------------------------------------------------------
    // ذخیرهٔ ظاهر اصلی
    // ------------------------------------------------------------------

    private class Saved(tv: TextView) {
        var typeface: Typeface? = tv.typeface
        var sizePx: Float = tv.textSize
        var colors: ColorStateList = tv.textColors
        var shadowR: Float = tv.shadowRadius
        var shadowDx: Float = tv.shadowDx
        var shadowDy: Float = tv.shadowDy
        var shadowColor: Int = tv.shadowColor
        val paintFlags: Int = tv.paintFlags
        var letterSpacing: Float = tv.letterSpacing
        val shader: Shader? = tv.paint.shader
        val background: Drawable? = tv.background
        var boxApplied = false

        var applied = false
        var appliedTypeface: Typeface? = null
        var appliedSizePx = 0f
        var appliedColors: ColorStateList? = null
        var appliedShadowR = 0f
        var appliedLetterSpacing = 0f
    }

    private class FullInfo(val animate: Boolean)
    private val full = WeakHashMap<TextView, FullInfo>()

    private val saved = WeakHashMap<TextView, Saved>()
    private val styledGen = WeakHashMap<TextView, Int>()
    private val fontCache = HashMap<String, Typeface>()

    @Volatile
    private var gen = 1

    private class Fx(var title: String) {
        var animator: Animator? = null
        var pending: Runnable? = null
        var cancelled = false
        var muted = false
        var watcher: TextWatcher? = null
        var attachListener: View.OnAttachStateChangeListener? = null
    }

    private val fxMap = WeakHashMap<TextView, Fx>()

    // ------------------------------------------------------------------
    // ورودی‌های عمومی
    // ------------------------------------------------------------------

    fun onSettingsChanged(activity: Activity) {
        gen++
        fontCache.clear()
        syncTextFrame(activity)
    }

    fun markFull(vararg views: TextView, animate: Boolean = true) {
        for (v in views) full[v] = FullInfo(animate)
    }

    fun restyleViews(target: MenuTarget, vararg views: TextView) {
        for (v in views) {
            styledGen.remove(v)
            styleTree(v, target)
        }
    }

    fun restyle(root: View, target: MenuTarget) {
        walk(root) { styledGen.remove(it) }
        styleTree(root, target)
    }

    fun unstyle(vararg views: TextView) {
        for (v in views) {
            if (saved.containsKey(v)) restore(v)
            styledGen.remove(v)
            full.remove(v)
        }
    }

    fun isOn(context: Context, target: MenuTarget): Boolean =
        MainMenuSettings.isTargetOn(context, target)

    fun attach(activity: Activity, target: MenuTarget) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        attachView(content, target)
    }

    fun attachView(root: ViewGroup, target: MenuTarget) {
        if (!isOn(root.context, target)) return
        val handler = Handler(Looper.getMainLooper())
        var pending = false
        val run = Runnable {
            pending = false
            styleTree(root, target)
        }
        val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            if (!pending) {
                pending = true
                handler.postDelayed(run, DEBOUNCE_MS)
            }
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(run)
                try {
                    root.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
                } catch (_: Exception) {}
                root.removeOnAttachStateChangeListener(this)
            }
        })
        root.post { styleTree(root, target) }
    }

    fun show(dialog: Dialog, target: MenuTarget) {
        dialog.show()
        style(dialog, target)
    }

    fun style(dialog: Dialog, target: MenuTarget) {
        val decor = dialog.window?.decorView as? ViewGroup ?: return
        attachView(decor, target)
    }

    // ------------------------------------------------------------------
    // پیمایش و استایل
    // ------------------------------------------------------------------

    fun styleTree(root: View, target: MenuTarget) {
        val pair = MainMenuSettings.targetConfig(root.context, target)
        if (pair == null) {
            restoreTree(root)
            return
        }
        val mode = pair.first
        val cfg = pair.second
        val animate = mode == MainMenuMode.ANIMATED && MainMenuEffects.subtitleOf(cfg.textEffectId) != null
        var position = 0
        walk(root) { tv ->
            if (styledGen[tv] == gen) return@walk
            styledGen[tv] = gen
            val p = position++
            try {
                applyStatic(tv, cfg, p)
                if (animate) startFx(tv, cfg, p) else stopFx(tv)
            } catch (_: Exception) {}
        }
    }

    private fun restoreTree(root: View) {
        walk(root) { tv ->
            if (saved.containsKey(tv)) restore(tv)
            styledGen.remove(tv)
        }
    }

    private fun walk(v: View, block: (TextView) -> Unit) {
        if (v is TextView) block(v)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i), block)
        }
    }

    private val systemFaces: Set<Typeface> by lazy {
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Typeface, Boolean>())
        val names = arrayOf(
            null, "sans-serif", "sans-serif-medium", "sans-serif-light", "sans-serif-thin",
            "sans-serif-black", "sans-serif-condensed", "sans-serif-condensed-light", "serif", "monospace"
        )
        for (n in names) for (st in 0..3) {
            try {
                out.add(if (n == null) Typeface.create(Typeface.DEFAULT, st) else Typeface.create(n, st))
            } catch (_: Exception) {}
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            for (w in 100..900 step 100) for (italic in booleanArrayOf(false, true)) {
                try {
                    out.add(Typeface.create(Typeface.DEFAULT, w, italic))
                } catch (_: Exception) {}
            }
        }
        out
    }

    private fun isDefaultFace(t: Typeface?): Boolean =
        t == null || t == Typeface.DEFAULT || t == Typeface.DEFAULT_BOLD ||
            t == Typeface.SANS_SERIF || t == Typeface.SERIF || t == Typeface.MONOSPACE ||
            systemFaces.contains(t)

    private fun menuTypeface(context: Context, file: String): Typeface? =
        fontCache.getOrPut(file) {
            try {
                FontManager.createTypeface(context, file)
            } catch (_: Exception) {
                return null
            }
        }

    private fun rotated(colors: IntArray, shift: Int): IntArray {
        if (colors.size < 2) return colors
        val n = colors.size
        return IntArray(n) { colors[(it + shift) % n] }
    }

    private fun syncBaseline(tv: TextView, s: Saved) {
        if (!s.applied) return
        if (tv.typeface !== s.appliedTypeface) s.typeface = tv.typeface
        if (kotlin.math.abs(tv.textSize - s.appliedSizePx) > 0.5f) s.sizePx = tv.textSize
        if (tv.textColors !== s.appliedColors) s.colors = tv.textColors
        if (tv.shadowRadius != s.appliedShadowR) {
            s.shadowR = tv.shadowRadius
            s.shadowDx = tv.shadowDx
            s.shadowDy = tv.shadowDy
            s.shadowColor = tv.shadowColor
        }
        if (tv.letterSpacing != s.appliedLetterSpacing) s.letterSpacing = tv.letterSpacing
    }

    private fun resetToSaved(tv: TextView, s: Saved) {
        TextSettingsApplier.setSizeFactor(tv, 1f)
        TextSettingsApplier.setMenuColor(tv, null)
        s.applied = false
        tv.setTypeface(s.typeface)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.sizePx)
        tv.setTextColor(s.colors)
        tv.setShadowLayer(s.shadowR, s.shadowDx, s.shadowDy, s.shadowColor)
        tv.paintFlags = s.paintFlags
        tv.letterSpacing = s.letterSpacing
        tv.paint.shader = s.shader
        if (s.boxApplied) {
            tv.background = s.background
            s.boxApplied = false
        }
    }

    private fun restore(tv: TextView) {
        stopFx(tv)
        val s = saved.remove(tv) ?: return
        resetToSaved(tv, s)
        tv.invalidate()
    }

    private fun applyStatic(tv: TextView, cfg: MainMenuConfig, position: Int) {
        val ctx = tv.context
        val density = ctx.resources.displayMetrics.density
        val isEdit = tv is EditText
        val isFull = full.containsKey(tv)
        val s = saved.getOrPut(tv) { Saved(tv) }
        syncBaseline(tv, s)
        resetToSaved(tv, s)

        val orig = s.typeface
        val fontFile = cfg.fontFile?.takeIf { it.isNotBlank() }
        val menuFace = if (fontFile != null && (isFull || (!isEdit && isDefaultFace(orig))))
            menuTypeface(ctx, fontFile) else null
        val base = menuFace ?: orig
        if (menuFace != null || cfg.bold) {
            val bold = cfg.bold || orig?.isBold == true
            tv.setTypeface(base, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        if (!isEdit || isFull) {
            val factor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f)
            if (kotlin.math.abs(factor - 1f) > 0.01f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.sizePx * factor)
                if (isFull) TextSettingsApplier.setSizeFactor(tv, factor)
            }
        }

        val filledButton = tv is Button && tv.backgroundTintList != null
        val colorMode = if (tv.tag == KEEP_COLOR || filledButton) MenuColorMode.THEME_SYNC else cfg.colorMode
        when (colorMode) {
            MenuColorMode.THEME_SYNC -> {}
            MenuColorMode.SOLID -> {
                tv.setTextColor(cfg.solidColor)
                if (isFull) TextSettingsApplier.setMenuColor(tv, cfg.solidColor)
            }
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE -> {
                val colors = rotated(MainMenuStyler.gradientColors(cfg), position)
                tv.setTextColor(colors.first())
                val w = if (isFull) ctx.resources.displayMetrics.widthPixels.toFloat()
                else tv.paint.measureText(tv.text?.toString().orEmpty()).coerceAtLeast(1f)
                tv.paint.shader = LinearGradient(
                    0f, 0f, w.coerceAtLeast(1f), 0f, colors, null,
                    if (isFull) Shader.TileMode.MIRROR else Shader.TileMode.CLAMP
                )
            }
        }

        if (cfg.textEffectId.startsWith(MainMenuSettings.PREFIX_TEXT)) {
            MainMenuEffects.applyTextEffect(tv, cfg.textEffectId, MainMenuStyler.accentColor(ctx, cfg, position), density)
        }
        if (cfg.shadowSize > 0) {
            val r = cfg.shadowSize * 1.6f * density
            tv.setShadowLayer(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
        }
        if (cfg.boxEnabled) {
            val canBox = if (isFull) true
            else !isEdit && tv !is Button && !tv.isClickable && tv.background == null
            if (canBox) {
                s.boxApplied = true
                if (isFull && (tv.paddingLeft + tv.paddingRight + tv.paddingTop + tv.paddingBottom) == 0) {
                    val pad = (8 * density).toInt()
                    tv.setPadding(pad, pad, pad, pad)
                }
                tv.background = GradientDrawable().apply {
                    cornerRadius = 8f * density
                    setColor(Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0))
                }
            }
        }

        s.appliedTypeface = tv.typeface
        s.appliedSizePx = tv.textSize
        s.appliedColors = tv.textColors
        s.appliedShadowR = tv.shadowRadius
        s.appliedLetterSpacing = tv.letterSpacing
        s.applied = true
        tv.invalidate()
    }

    // ------------------------------------------------------------------
    // افکت متحرک روی متن (فقط منو اصلی متحرک)
    // ------------------------------------------------------------------

    private fun startFx(tv: TextView, cfg: MainMenuConfig, position: Int) {
        val effect = MainMenuEffects.subtitleOf(cfg.textEffectId) ?: return
        
        // ✨ تغییر ۱: اجازه دادن به انیمیشن برای کادر اصلی متن (textDisplay)
        if (tv is EditText && tv.id != R.id.textDisplay) return
        // اگر کادر اصلی در حال فوکوس است، انیمیشن متحرک اجرا نشود
        if (tv.id == R.id.textDisplay && tv.hasFocus()) return

        if (full[tv]?.animate == false) return
        stopFx(tv)
        val len = tv.text?.length ?: 0
        if (len == 0 || len > MAX_FX_TEXT_LEN) return
        if (fxMap.size >= MAX_FX) return

        val state = Fx(tv.text.toString())
        fxMap[tv] = state
        val startedAt = SystemClock.uptimeMillis()
        val limitMs = cfg.durationSec * 1000L
        val gap = (1500L * 100L / cfg.speedPercent.coerceAtLeast(1)).coerceIn(300L, 6000L)

        fun schedule(delayMs: Long, block: () -> Unit) {
            val r = Runnable { block() }
            state.pending = r
            tv.postDelayed(r, delayMs)
        }

        fun launch(first: Boolean) {
            if (state.cancelled || !tv.isAttachedToWindow) return
            if (limitMs > 0L && SystemClock.uptimeMillis() - startedAt > limitMs) {
                stopFx(tv)
                return
            }
            state.muted = true
            tv.text = state.title
            state.muted = false
            WelcomeIconEffects.reset(tv, 1f)
            val a = WelcomeTextEffects.build(tv, effect)
            if (first) a.startDelay = position * 70L
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (state.cancelled || state.animator !== animation) return
                    state.animator = null
                    schedule(gap) { launch(false) }
                }
            })
            state.animator = a
            a.start()
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (state.muted || state.cancelled || e == null) return
                val now = e.toString()
                if (now == state.title) return
                state.title = now
                state.pending?.let { tv.removeCallbacks(it) }
                state.pending = null
                val a = state.animator
                state.animator = null
                if (a != null) {
                    state.muted = true
                    a.cancel()
                    if (tv.text.toString() != now) {
                        tv.removeTextChangedListener(this)
                        tv.text = now
                        tv.addTextChangedListener(this)
                    }
                    state.muted = false
                    WelcomeIconEffects.reset(tv, 1f)
                }
                if (now.isEmpty() || now.length > MAX_FX_TEXT_LEN) return
                schedule(400L) { launch(false) }
            }
        }
        tv.addTextChangedListener(watcher)
        state.watcher = watcher

        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                stopFx(tv)
            }
        }
        tv.addOnAttachStateChangeListener(attach)
        state.attachListener = attach

        launch(true)
    }

    private fun stopFx(tv: TextView) {
        val st = fxMap.remove(tv) ?: return
        st.cancelled = true
        st.pending?.let { tv.removeCallbacks(it) }
        st.pending = null
        st.muted = true
        st.animator?.cancel()
        st.animator = null
        st.watcher?.let { tv.removeTextChangedListener(it) }
        st.attachListener?.let { tv.removeOnAttachStateChangeListener(it) }
        val cur = tv.text
        if (cur is Spanned && cur.toString() == st.title &&
            cur.getSpans(0, cur.length, ForegroundColorSpan::class.java).isNotEmpty()
        ) {
            tv.text = st.title
        }
        st.muted = false
        WelcomeIconEffects.reset(tv, 1f)
    }

    // ------------------------------------------------------------------
    // متن‌هایی که روی بوم کشیده می‌شوند
    // ------------------------------------------------------------------

    class PaintLook(
        val typeface: Typeface?,
        val bold: Boolean,
        val solidColor: Int?,
        val gradient: IntArray?,
        val shadowRadius: Float
    )

    fun paintLook(context: Context, target: MenuTarget): PaintLook? {
        val cfg = MainMenuSettings.targetConfig(context, target)?.second ?: return null
        val density = context.resources.displayMetrics.density
        val face = cfg.fontFile?.takeIf { it.isNotBlank() }?.let { menuTypeface(context, it) }
        val solid = if (cfg.colorMode == MenuColorMode.SOLID) cfg.solidColor else null
        val gradient = if (cfg.colorMode == MenuColorMode.RAINBOW || cfg.colorMode == MenuColorMode.PALETTE)
            MainMenuStyler.gradientColors(cfg) else null
        val shadow = if (cfg.shadowSize > 0) cfg.shadowSize * 1.6f * density else 0f
        return PaintLook(face, cfg.bold, solid, gradient, shadow)
    }

    fun applyToSubtitleStyle(context: Context, style: SubtitleStyle): Boolean {
        val cfg = MainMenuSettings.targetConfig(context, MenuTarget.SUBTITLE_LOOK)?.second ?: return false
        when (cfg.colorMode) {
            MenuColorMode.THEME_SYNC -> {}
            MenuColorMode.SOLID -> style.textColor = cfg.solidColor
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE ->
                style.textColor = MainMenuStyler.gradientColors(cfg).first()
        }
        if (cfg.bold) style.bold = true
        if (cfg.shadowSize > 0) style.shadowSize = cfg.shadowSize.coerceIn(0, 8)
        if (cfg.boxEnabled) {
            style.boxEnabled = true
            style.boxColor = Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0)
        }
        MainMenuEffects.subtitleOf(cfg.textEffectId)?.let { style.effect = it }
        return true
    }

    fun menuFontFile(context: Context, target: MenuTarget): String? =
        MainMenuSettings.targetConfig(context, target)?.second?.fontFile?.takeIf { it.isNotBlank() }

    // ------------------------------------------------------------------
    // کادر متن صفحهٔ اصلی (EditText بالای برنامه)
    // ------------------------------------------------------------------

    private class FrameGuard(val et: EditText) {
        lateinit var saved: Saved
        var appTypeface: Typeface? = null
        var appColors: ColorStateList? = null
        var ourTypeface: Typeface? = null
        var colorOverridden = false
        var preDraw: ViewTreeObserver.OnPreDrawListener? = null
        var gradientAnim: ValueAnimator? = null
        var gradient: LinearGradient? = null
        var gradientW = -1
        var boxDrawable: Drawable? = null
        var sizeFactor = 1f
        
        // ✨ موارد جدید برای مدیریت انیمیشن کادر اصلی:
        var focusListener: View.OnFocusChangeListener? = null
        var isAnimatingMainText = false
        var savedSelectionStart = 0
        var savedSelectionEnd = 0
    }

    private val guards = WeakHashMap<EditText, FrameGuard>()

    fun syncTextFrame(activity: Activity) {
        val et = activity.findViewById<EditText>(R.id.textDisplay) ?: return
        detachGuard(et)
        val pair = MainMenuSettings.targetConfig(activity, MenuTarget.TEXT_FRAME) ?: return
        val mode = pair.first
        val cfg = pair.second
        val density = activity.resources.displayMetrics.density

        val g = FrameGuard(et)
        g.saved = Saved(et)
        g.appTypeface = et.typeface
        g.appColors = et.textColors
        guards[et] = g

        val needTypeface = !cfg.fontFile.isNullOrBlank() || cfg.bold
        val gradientMode = cfg.colorMode == MenuColorMode.RAINBOW || cfg.colorMode == MenuColorMode.PALETTE
        val wantsTx = cfg.textEffectId.startsWith(MainMenuSettings.PREFIX_TEXT)
        val spacingFx = cfg.textEffectId == "tx:spaced"
        
        // ✨ بررسی اینکه آیا منو روی حالت متحرک است یا خیر
        val fxEffect = if (mode == MainMenuMode.ANIMATED) MainMenuEffects.subtitleOf(cfg.textEffectId) else null

        g.sizeFactor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f)
            .let { if (kotlin.math.abs(it - 1f) < 0.01f) 1f else it }
        TextSettingsApplier.setSizeFactor(et, g.sizeFactor)
        TextSettingsApplier.setMenuColor(et, if (cfg.colorMode == MenuColorMode.SOLID) cfg.solidColor else null)
        if (cfg.boxEnabled) {
            g.boxDrawable = GradientDrawable().apply {
                cornerRadius = 8f * density
                setColor(Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0))
            }
        }

        fun assertLook(): Boolean {
            var changed = false
            if (g.sizeFactor != 1f) {
                val wantSp = TextSizeManager.get(activity) * g.sizeFactor
                val wantPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, wantSp, activity.resources.displayMetrics)
                if (kotlin.math.abs(et.textSize - wantPx) > 0.5f) {
                    et.setTextSize(TypedValue.COMPLEX_UNIT_SP, wantSp)
                    changed = true
                }
            }
            val box = g.boxDrawable
            if (box != null && et.background !== box) {
                et.background = box
                changed = true
            }
            if (needTypeface && et.typeface !== g.ourTypeface) {
                g.appTypeface = et.typeface
                val menuFace = cfg.fontFile?.takeIf { it.isNotBlank() }?.let { menuTypeface(activity, it) }
                g.ourTypeface = Typeface.create(
                    menuFace ?: g.appTypeface ?: Typeface.DEFAULT,
                    if (cfg.bold) Typeface.BOLD else Typeface.NORMAL
                )
                et.typeface = g.ourTypeface
                changed = true
            }
            if (cfg.colorMode == MenuColorMode.SOLID && et.currentTextColor != cfg.solidColor) {
                g.appColors = et.textColors
                g.colorOverridden = true
                et.setTextColor(cfg.solidColor)
            }
            if (gradientMode && !g.isAnimatingMainText) { // ✨ فقط وقتی انیمیشن غیرفعال است شیدر اعمال شود
                val w = (et.width - et.paddingLeft - et.paddingRight).coerceAtLeast(1)
                if (g.gradient == null || g.gradientW != w || et.paint.shader == null) {
                    val colors = MainMenuStyler.gradientColors(cfg)
                    g.gradient = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.MIRROR)
                    g.gradientW = w
                    et.paint.shader = g.gradient
                }
            }
            if (wantsTx && !spacingFx) {
                val want = when (cfg.textEffectId) {
                    "tx:underline" -> et.paintFlags and Paint.UNDERLINE_TEXT_FLAG != 0
                    else -> et.shadowRadius > 0f
                }
                if (!want) {
                    MainMenuEffects.applyTextEffect(
                        et, cfg.textEffectId, MainMenuStyler.accentColor(activity, cfg, 0), density
                    )
                }
            }
            if (cfg.shadowSize > 0 && et.shadowRadius <= 0f) {
                val r = cfg.shadowSize * 1.6f * density
                et.setShadowLayer(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
            }
            return changed
        }

        // ✨ تابع جدید برای مدیریت وضعیت فوکوس و انیمیشن
        fun applyState() {
            if (fxEffect != null && !et.hasFocus()) {
                if (!g.isAnimatingMainText) {
                    g.isAnimatingMainText = true
                    g.savedSelectionStart = et.selectionStart
                    g.savedSelectionEnd = et.selectionEnd
                    et.paint.shader = null // شیدر گرادیان را برمی‌داریم تا افکت متحرک دیده شود
                    startFx(et, cfg, 0)
                }
            } else {
                if (g.isAnimatingMainText) {
                    g.isAnimatingMainText = false
                    stopFx(et)
                    try {
                        // بازگرداندن استایل‌های متن (مثل زیرخط، هایلایت)
                        TextSettingsApplier.apply(et, TextSettings.load(activity))
                    } catch (_: Exception) {}
                    
                    // بازگرداندن مکان‌نما (Cursor) به جای قبلی
                    if (g.savedSelectionStart >= 0 && g.savedSelectionStart <= et.text.length) {
                        et.setSelection(
                            g.savedSelectionStart.coerceAtMost(et.text.length), 
                            g.savedSelectionEnd.coerceAtMost(et.text.length)
                        )
                    }
                }
                if (!et.hasFocus()) {
                    assertLook()
                }
            }
        }

        // اتصال شنوندهٔ فوکوس
        g.focusListener?.let { et.onFocusChangeListener = null }
        g.focusListener = View.OnFocusChangeListener { _, _ -> applyState() }
        et.onFocusChangeListener = g.focusListener

        // اجرای اولیه
        applyState()

        if (cfg.colorMode == MenuColorMode.SOLID) {
            try {
                TextSettingsApplier.apply(et, TextSettings.load(activity))
            } catch (_: Exception) {}
        }
        
        val listener = ViewTreeObserver.OnPreDrawListener {
            var changed = false
            try {
                if (!g.isAnimatingMainText) { // ✨ وقتی در حال انیمیشن است، استایل ثابت را دستکاری نکن
                    changed = assertLook()
                }
            } catch (_: Exception) {}
            !changed
        }
        g.preDraw = listener
        et.viewTreeObserver.addOnPreDrawListener(listener)

        // مدیریت گرادیان متحرک (وقتی کیبورد بسته است)
        if (mode == MainMenuMode.ANIMATED && gradientMode) {
            val period = (5000L * 100L / cfg.speedPercent.coerceAtLeast(1)).coerceIn(1500L, 20000L)
            val limitMs = cfg.durationSec * 1000L
            val startedAt = SystemClock.uptimeMillis()
            val m = Matrix()
            g.gradientAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = period
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    if (g.isAnimatingMainText) return@addUpdateListener // در حین انیمیشن شیدر را تغییر نده
                    val gr = g.gradient ?: return@addUpdateListener
                    if (limitMs > 0L && SystemClock.uptimeMillis() - startedAt > limitMs) {
                        cancel()
                        return@addUpdateListener
                    }
                    m.setTranslate(g.gradientW * 2f * (it.animatedValue as Float), 0f)
                    gr.setLocalMatrix(m)
                    et.invalidate()
                }
            }
            if (et.isAttachedToWindow) g.gradientAnim?.start()
            et.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (guards[et] === g) g.gradientAnim?.takeIf { !it.isStarted }?.start()
                }

                override fun onViewDetachedFromWindow(v: View) {
                    g.gradientAnim?.cancel()
                }
            })
        }
        et.invalidate()
    }

    private fun detachGuard(et: EditText) {
        val g = guards.remove(et) ?: return
        g.preDraw?.let {
            try {
                et.viewTreeObserver.removeOnPreDrawListener(it)
            } catch (_: Exception) {}
        }
        g.gradientAnim?.cancel()
        g.focusListener?.let { et.onFocusChangeListener = null } // ✨ حذف شنونده فوکوس
        if (g.isAnimatingMainText) {
            stopFx(et) // ✨ توقف انیمیشن در صورت جداشدن ویو
        }
        
        TextSettingsApplier.setSizeFactor(et, 1f)
        TextSettingsApplier.setMenuColor(et, null)
        if (g.sizeFactor != 1f) et.setTextSize(TypedValue.COMPLEX_UNIT_SP, TextSizeManager.get(et.context))
        if (g.boxDrawable != null && et.background === g.boxDrawable) et.background = g.saved.background
        if (g.ourTypeface != null && et.typeface === g.ourTypeface) et.typeface = g.appTypeface
        if (g.colorOverridden && g.appColors != null) et.setTextColor(g.appColors)
        val s = g.saved
        et.setShadowLayer(s.shadowR, s.shadowDx, s.shadowDy, s.shadowColor)
        et.paintFlags = s.paintFlags
        et.paint.shader = s.shader
        et.letterSpacing = s.letterSpacing
        try {
            TextSettingsApplier.apply(et, TextSettings.load(et.context))
        } catch (_: Exception) {}
        et.invalidate()
    }
}
