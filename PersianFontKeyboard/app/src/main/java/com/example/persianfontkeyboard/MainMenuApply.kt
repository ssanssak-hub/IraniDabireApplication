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
 *  ▪ افکت‌های متحرک (افکت‌های زیرنویس) فقط در «منو اصلی متحرک» اجرا می‌شوند، روی متن‌های کوتاه و
 *    با سقف تعداد، تا برنامه سنگین نشود؛ با تغییر متن از طرف برنامه خودکار متوقف و دوباره شروع می‌شوند.
 */
object MainMenuApply {

    /**
     * برچسبی که روی متن‌های سفیدِ سربرگ‌های رنگی و دکمه‌های پر گذاشته می‌شود تا رنگ منو روی آن‌ها
     * اعمال نشود و خوانایی‌شان روی پس‌زمینهٔ رنگی از بین نرود (بقیهٔ ظاهر منو همچنان اعمال می‌شود).
     */
    const val KEEP_COLOR = "main_menu_keep_color"

    private const val MAX_FX = 24
    private const val MAX_FX_TEXT_LEN = 90
    private const val DEBOUNCE_MS = 160L

    // ------------------------------------------------------------------
    // ذخیرهٔ ظاهر اصلی
    // ------------------------------------------------------------------

    private class Saved(tv: TextView) {
        val typeface: Typeface? = tv.typeface
        val sizePx: Float = tv.textSize
        val colors: ColorStateList = tv.textColors
        val shadowR: Float = tv.shadowRadius
        val shadowDx: Float = tv.shadowDx
        val shadowDy: Float = tv.shadowDy
        val shadowColor: Int = tv.shadowColor
        val paintFlags: Int = tv.paintFlags
        val letterSpacing: Float = tv.letterSpacing
        val shader: Shader? = tv.paint.shader
        val background: Drawable? = tv.background
        var boxApplied = false
    }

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

    /** بعد از هر تغییر تنظیمات منو صدا زده می‌شود (از [MainMenuStyler.refresh]). */
    fun onSettingsChanged(activity: Activity) {
        gen++
        fontCache.clear()
        syncTextFrame(activity)
    }

    /** آیا [target] الان باید ظاهر منو را بگیرد؟ */
    fun isOn(context: Context, target: MenuTarget): Boolean =
        MainMenuSettings.isTargetOn(context, target)

    /** ظاهر منو را روی کل صفحهٔ [activity] اعمال می‌کند (و با ساخته‌شدن نماهای تازه، روی آن‌ها هم). */
    fun attach(activity: Activity, target: MenuTarget) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        attachView(content, target)
    }

    /** ظاهر منو را روی یک بخش از صفحه (کارت، قاب، …) اعمال می‌کند. */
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
                } catch (_: Exception) {
                }
                root.removeOnAttachStateChangeListener(this)
            }
        })
        root.post { styleTree(root, target) }
    }

    /** پنجره را نشان می‌دهد و اگر [target] تیک خورده باشد، ظاهر منو را روی آن اعمال می‌کند. */
    fun show(dialog: Dialog, target: MenuTarget) {
        dialog.show()
        style(dialog, target)
    }

    /** برای پنجره‌ای که قبلاً با show() نشان داده شده. */
    fun style(dialog: Dialog, target: MenuTarget) {
        val decor = dialog.window?.decorView as? ViewGroup ?: return
        attachView(decor, target)
    }

    // ------------------------------------------------------------------
    // پیمایش و استایل
    // ------------------------------------------------------------------

    /** استایل همهٔ متن‌های تازهٔ زیر [root]؛ اگر [target] خاموش باشد، آثار قبلی برمی‌گردد. */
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
            } catch (_: Exception) {
                // یک متن خراب نباید صفحه را از کار بیندازد
            }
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

    private fun isDefaultFace(t: Typeface?): Boolean =
        t == null || t == Typeface.DEFAULT || t == Typeface.DEFAULT_BOLD ||
            t == Typeface.SANS_SERIF || t == Typeface.SERIF || t == Typeface.MONOSPACE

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

    private fun resetToSaved(tv: TextView, s: Saved) {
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

    /** ظاهر ثابت منو (فونت، اندازه، رنگ، افکت متنی ثابت، سایه، جعبه) روی یک متن. */
    private fun applyStatic(tv: TextView, cfg: MainMenuConfig, position: Int) {
        val ctx = tv.context
        val density = ctx.resources.displayMetrics.density
        val isEdit = tv is EditText
        val s = saved.getOrPut(tv) { Saved(tv) }
        resetToSaved(tv, s)

        // فونت: فقط روی متن‌های با فونت پیش‌فرض؛ فونت ویژهٔ برنامه (دبیره‌ها، کادرهای تایپ) حفظ می‌شود
        val orig = s.typeface
        val menuFace = if (!isEdit && isDefaultFace(orig) && !cfg.fontFile.isNullOrBlank())
            menuTypeface(ctx, cfg.fontFile) else null
        val base = menuFace ?: orig
        if (menuFace != null || cfg.bold) {
            val bold = cfg.bold || orig?.isBold == true
            tv.setTypeface(base, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        // اندازه: نسبت به اندازهٔ اصلی هر متن (سلسله‌مراتب عنوان/متن حفظ می‌شود)
        if (!isEdit) {
            val factor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f)
            if (kotlin.math.abs(factor - 1f) > 0.01f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.sizePx * factor)
            }
        }

        // رنگ (متن‌های سفید روی سربرگ رنگی دست‌نخورده می‌مانند)
        val colorMode = if (tv.tag == KEEP_COLOR) MenuColorMode.THEME_SYNC else cfg.colorMode
        when (colorMode) {
            MenuColorMode.THEME_SYNC -> {}
            MenuColorMode.SOLID -> tv.setTextColor(cfg.solidColor)
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE -> {
                val colors = rotated(MainMenuStyler.gradientColors(cfg), position)
                tv.setTextColor(colors.first())
                val w = tv.paint.measureText(tv.text?.toString().orEmpty()).coerceAtLeast(1f)
                tv.paint.shader = LinearGradient(0f, 0f, w, 0f, colors, null, Shader.TileMode.CLAMP)
            }
        }

        // افکت متنی ثابت، سایه و جعبه
        if (cfg.textEffectId.startsWith(MainMenuSettings.PREFIX_TEXT)) {
            MainMenuEffects.applyTextEffect(tv, cfg.textEffectId, MainMenuStyler.accentColor(ctx, cfg, position), density)
        }
        if (cfg.shadowSize > 0) {
            val r = cfg.shadowSize * 1.6f * density
            tv.setShadowLayer(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
        }
        if (cfg.boxEnabled && !isEdit && tv !is Button && !tv.isClickable && tv.background == null) {
            s.boxApplied = true
            tv.background = GradientDrawable().apply {
                cornerRadius = 8f * density
                setColor(Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0))
            }
        }
        tv.invalidate()
    }

    // ------------------------------------------------------------------
    // افکت متحرک روی متن (فقط منو اصلی متحرک)
    // ------------------------------------------------------------------

    private fun startFx(tv: TextView, cfg: MainMenuConfig, position: Int) {
        val effect = MainMenuEffects.subtitleOf(cfg.textEffectId) ?: return
        if (tv is EditText) return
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

        // اگر برنامه خودش متن را عوض کرد (مثلاً خروجی زندهٔ تبدیل)، انیمیشن قدیمی کنار می‌رود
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
    // متن‌هایی که روی بوم کشیده می‌شوند (مثل نام زیر آیکون میانبرها)
    // ------------------------------------------------------------------

    /** ظاهر منو برای متنی که با Paint کشیده می‌شود. */
    class PaintLook(
        val typeface: Typeface?,
        val bold: Boolean,
        val solidColor: Int?,
        val gradient: IntArray?,
        val shadowRadius: Float
    )

    /** ظاهر منو برای [target]؛ null اگر آن محل تیک نخورده باشد. */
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

    // ------------------------------------------------------------------
    // ظاهر زیرنویس فیلم
    // ------------------------------------------------------------------

    /**
     * ظاهر منو را روی [style] (استایل زیرنویس) می‌نشاند: رنگ، ضخامت، سایه، جعبهٔ پس‌زمینه و افکت ورود.
     * @return true اگر محل [MenuTarget.SUBTITLE_LOOK] فعال بود و چیزی اعمال شد.
     */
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

    /** فایل فونتی که در تنظیمات منو انتخاب شده (اگر [target] فعال باشد)؛ در غیر این صورت null. */
    fun menuFontFile(context: Context, target: MenuTarget): String? =
        MainMenuSettings.targetConfig(context, target)?.second?.fontFile?.takeIf { it.isNotBlank() }

    // ------------------------------------------------------------------
    // کادر متن صفحهٔ اصلی (EditText بالای برنامه)
    // ------------------------------------------------------------------

    /**
     * برنامه فونت، رنگ و ... کادر متن را خودش و در لحظه‌های مختلف عوض می‌کند؛ برای همین یک نگهبان
     * سبک پیش از هر رسم، ظاهر منو را دوباره برقرار می‌کند. اندازهٔ متن همیشه دست خود برنامه
     * (اسلایدر اندازه) می‌ماند و فونت/رنگ فقط وقتی عوض می‌شوند که در تنظیمات منو واقعاً چیزی
     * انتخاب شده باشد (فونت منو، رنگ تک‌رنگ).
     */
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

        fun assertLook() {
            // فونت
            if (needTypeface && et.typeface !== g.ourTypeface) {
                g.appTypeface = et.typeface
                val menuFace = cfg.fontFile?.takeIf { it.isNotBlank() }?.let { menuTypeface(activity, it) }
                g.ourTypeface = Typeface.create(
                    menuFace ?: g.appTypeface ?: Typeface.DEFAULT,
                    if (cfg.bold) Typeface.BOLD else Typeface.NORMAL
                )
                et.typeface = g.ourTypeface
            }
            // رنگ تک‌رنگ
            if (cfg.colorMode == MenuColorMode.SOLID && et.currentTextColor != cfg.solidColor) {
                g.appColors = et.textColors
                g.colorOverridden = true
                et.setTextColor(cfg.solidColor)
            }
            // گرادیان رنگ (رنگین‌کمان/پالت)
            if (gradientMode) {
                val w = (et.width - et.paddingLeft - et.paddingRight).coerceAtLeast(1)
                if (g.gradient == null || g.gradientW != w || et.paint.shader == null) {
                    val colors = MainMenuStyler.gradientColors(cfg)
                    g.gradient = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.MIRROR)
                    g.gradientW = w
                    et.paint.shader = g.gradient
                }
            }
            // افکت متنی ثابت (حروف‌باز را رد می‌کنیم؛ فاصلهٔ حروف را خود کاربر در تنظیمات متن می‌دهد)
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
        }

        assertLook()
        val listener = ViewTreeObserver.OnPreDrawListener {
            try {
                assertLook()
            } catch (_: Exception) {
            }
            true
        }
        g.preDraw = listener
        et.viewTreeObserver.addOnPreDrawListener(listener)

        // منو متحرک: رنگ‌های گرادیان متن، آرام در امتداد متن حرکت می‌کنند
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
            } catch (_: Exception) {
            }
        }
        g.gradientAnim?.cancel()
        // فونت و رنگ را به آخرین مقداری که خود برنامه گذاشته برمی‌گردانیم (اندازه هیچ‌وقت عوض نشده بود)
        if (g.ourTypeface != null && et.typeface === g.ourTypeface) et.typeface = g.appTypeface
        // رنگ فقط وقتی برگردانده می‌شود که خود ما آن را تک‌رنگ کرده باشیم (وگرنه رنگ فعلیِ برنامه حفظ می‌شود)
        if (g.colorOverridden && g.appColors != null) et.setTextColor(g.appColors)
        val s = g.saved
        et.setShadowLayer(s.shadowR, s.shadowDx, s.shadowDy, s.shadowColor)
        et.paintFlags = s.paintFlags
        et.paint.shader = s.shader
        et.invalidate()
    }
}
