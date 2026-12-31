package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.Spannable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LineBackgroundSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

/**
 * اعمال ظاهر «منو اصلی» (فونت، اندازه، ضخامت، رنگ، افکت متن، سایه، جعبهٔ پس‌زمینه، قلم زیر متن، حرکت)
 * روی بخش‌هایی که کاربر در «تنظیمات منو اصلی ← محل‌های اعمال» تیک زده است ([MenuTarget]).
 *
 * دو روش اعمال داریم:
 *
 *  ۱) روش عمومی ([attach] / [attachView] / [show]): همهٔ TextViewهای یک صفحه یا پنجره را می‌پیماید و
 *     استایل می‌کند (جدول آموزشی، تغییرات نسخه، برچسب‌ها، دکمه‌ها و …).
 *
 *  ۲) کادرهای ثبت‌شده ([bindBox]): کادرهای تایپ و نمایش (کادر اصلی صفحهٔ اول، کادر متن فارسی/لاتین،
 *     کادر نمایش دبیره، کادر متن مستقل طراحی آزاد). برنامه فونت، رنگ، اندازه و سایهٔ این کادرها را
 *     خودش و در لحظه‌های مختلف عوض می‌کند؛ برای همین یک نگهبان پیش از هر رسم، ظاهر منو را دوباره
 *     برقرار می‌کند تا هیچ تنظیمی نیمه‌کاره نماند. جعبهٔ پس‌زمینه و قلم زیر متن در این کادرها با
 *     span اعمال می‌شوند و پشت خودِ حروف و زیر هر سطر می‌نشینند.
 *
 * اصول:
 *  ▪ اگر بخشی تیک نخورده باشد، هیچ تغییری در آن بخش داده نمی‌شود (پیش‌فرض: فقط منو اصلی).
 *  ▪ ظاهر اصلیِ هر متن پیش از تغییر ذخیره می‌شود و با غیرفعال‌کردن یا بازنشانی، کامل برمی‌گردد.
 *  ▪ فونت منو فقط روی متن‌هایی با فونت پیش‌فرض سیستم اعمال می‌شود؛ متن‌هایی که برنامه برایشان فونت
 *    ویژه گذاشته (فونت دبیره‌ها در جدول، کادر نمایش دبیره، کادر کیبورد طراحی آزاد) دست‌نخورده می‌مانند
 *    تا حروف باستانی خراب نشوند؛ بقیهٔ تنظیمات (اندازه، رنگ، افکت، سایه، جعبه، قلم) روی آن‌ها هم اعمال می‌شود.
 *  ▪ افکت‌های متحرک زیرنویس فقط در «منو اصلی متحرک» و روی برچسب‌ها اجرا می‌شوند (نه روی کادرهای تایپ و
 *    نتیجه، تا نوشتهٔ کاربر به‌هم نریزد)؛ در کادرها حرکت ملایم رنگ‌ها و قلم متحرک اجرا می‌شود.
 */
object MainMenuApply {

    /**
     * برچسبی که روی متن‌های سفیدِ سربرگ‌های رنگی و دکمه‌های پر گذاشته می‌شود تا رنگ منو روی آن‌ها
     * اعمال نشود و خوانایی‌شان روی پس‌زمینهٔ رنگی از بین نرود (بقیهٔ ظاهر منو همچنان اعمال می‌شود).
     */
    const val KEEP_COLOR = "main_menu_keep_color"

    private const val MAX_FX = 60
    private const val MAX_FX_TEXT_LEN = 400
    private const val MAX_PEN_ANIM = 24
    private const val DEBOUNCE_MS = 160L
    private const val TICK_MS = 50L

    private val keepColorViews: MutableSet<View> =
        java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    /** رنگ منو روی این نما اعمال نشود (مثل متن سفید روی سربرگ رنگی). */
    fun keepColor(v: View?) {
        if (v != null) keepColorViews.add(v)
    }

    private fun isKeepColor(v: View): Boolean = v.tag == KEEP_COLOR || keepColorViews.contains(v)

    private val skipViews: MutableSet<View> =
        java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    /**
     * این متن هیچ‌وقت توسط ظاهر منو دست نمی‌خورد (فونت، رنگ، اندازه، سایه و … همان که برنامه گذاشته می‌ماند).
     * برای پیش‌نمایش‌هایی که خودشان نمایشگر یک تنظیم کاربرند (پیش‌نمایش «تنظیمات متن»، پیش‌نمایش زیرنویس)
     * لازم است؛ وگرنه ظاهر منو پیش‌نمایش را عوض می‌کرد و پیش‌نمایش دیگر نتیجهٔ واقعی را نشان نمی‌داد.
     */
    fun skip(v: View?) {
        if (v == null) return
        skipViews.add(v)
        if (v is TextView && saved.containsKey(v)) restore(v)
    }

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
        for (tv in bindings.keys.toList()) syncBox(tv)
        syncKeyboards()
        updateApplyButtons()
    }

    // ------------------------------------------------------------------
    // «اعمال ظاهر منو روی متن» (کامل، با فونت روی حروف باستانی)
    // ------------------------------------------------------------------

    private val forcedTargets = HashSet<String>()
    private val roots = WeakHashMap<ViewGroup, MenuTarget>()

    /**
     * نماهایی (دکمه، آیکون بالای صفحه، …) که «اعمال ظاهر منو روی متن» را روشن/خاموش می‌کنند.
     * [onState] نباید خودِ نما یا صفحه را در خود نگه دارد (WeakHashMap)؛ نما به‌عنوان ورودی می‌آید.
     */
    private class ApplyBind(
        val target: MenuTarget,
        val hideWhenOff: Boolean,
        val onState: (View, Boolean) -> Unit
    )

    private val applyViews = WeakHashMap<View, ApplyBind>()

    private fun updateApplyButtons() {
        for (v in applyViews.keys.toList()) {
            val b = applyViews[v] ?: continue
            if (b.hideWhenOff) v.visibility = if (isOn(v.context, b.target)) View.VISIBLE else View.GONE
            b.onState(v, isForced(b.target))
        }
    }

    fun isForced(target: MenuTarget): Boolean = target.key in forcedTargets

    /**
     * اعمال کامل برای یک محل را روشن/خاموش می‌کند و همه‌چیز (کادرها، کیبورد، متن‌ها) را تازه می‌کند.
     * روشن‌شدن: ظاهر کامل (با فونت روی حروف باستانی) می‌نشیند و افکت حرکتی به تعداد دفعاتِ تنظیمات منو
     * (یا «همیشه») اجرا می‌شود. خاموش‌شدن = توقف: هر افکتِ در حال اجرا قطع و متن به حالت اول برمی‌گردد.
     */
    fun toggleForce(target: MenuTarget) {
        val nowOn = forcedTargets.add(target.key)
        if (!nowOn) {
            forcedTargets.remove(target.key)
            stopTarget(target)
        }
        gen++
        for (tv in bindings.keys.toList()) if (bindings[tv]?.target == target) syncBox(tv)
        syncKeyboards()
        for ((root, t) in roots.entries.toList()) if (t == target) styleTree(root, t)
        updateApplyButtons()
        if (nowOn) playTarget(target)
    }

    /**
     * کلیک روی «اعمال ظاهر منو روی متن» (دکمه، آیکون بالای صفحه یا میانبر): اعمال یا توقف.
     * اگر آن محل در «تنظیمات منو اصلی» تیک نخورده باشد، راهنمایی کوتاه نشان می‌دهد.
     * @return true اگر اعمال یا توقف انجام شد.
     */
    fun pressApply(context: Context, target: MenuTarget): Boolean {
        if (!isOn(context, target)) {
            val themeWins = MainMenuSettings.isTargetTicked(context, target) &&
                MenuLookPolicy.stored(context, target) == LookPriority.THEME
            Toast.makeText(
                context,
                if (themeWins)
                    AppLang.t("برای «${target.title}» اولویت روی «تم اپلیکیشن» است؛ آن را در «تنظیمات منو اصلی ← اولویت در تداخل» عوض کنید", "For “${target.title}” the priority is on “App theme”; change it in “Main menu settings → Conflict priority”")
                else
                    AppLang.t("ابتدا در «تنظیمات منو اصلی» یک منو را اعمال کنید و در بخش «محل‌های اعمال ظاهر منو»، «${target.title}» را تیک بزنید", "First apply a menu in “Main menu settings” and tick “${target.title}” in the “Where the menu look applies” section"),
                Toast.LENGTH_LONG
            ).show()
            return false
        }
        toggleForce(target)
        Toast.makeText(
            context,
            if (isForced(target)) AppLang.t("ظاهر منو روی متن اعمال شد", "The menu look was applied to the text") else AppLang.t("اعمال ظاهر منو متوقف و برداشته شد", "Applying the menu look was stopped and removed"),
            Toast.LENGTH_SHORT
        ).show()
        return true
    }

    /**
     * نمای دلخواه [view] را به «اعمال ظاهر منو روی متن» وصل می‌کند: کلیک = اعمال / توقف، نگه‌داشتن = پخش دوبارهٔ افکت.
     * @param hideWhenOff اگر true باشد، وقتی [target] در تنظیمات منو تیک نخورده نما پنهان می‌شود.
     */
    fun bindApplyView(view: View, target: MenuTarget, hideWhenOff: Boolean, onState: (View, Boolean) -> Unit) {
        applyViews[view] = ApplyBind(target, hideWhenOff, onState)
        if (hideWhenOff) view.visibility = if (isOn(view.context, target)) View.VISIBLE else View.GONE
        onState(view, isForced(target))
        view.setOnClickListener { pressApply(view.context, target) }
        view.setOnLongClickListener {
            playTarget(target)
            true
        }
    }

    /** افکت‌های حرکتیِ در حال اجرای یک محل (روی متن و کیبورد) را قطع می‌کند. */
    fun stopTarget(target: MenuTarget) {
        for (tv in bindings.keys.toList()) {
            if (bindings[tv]?.target != target) continue
            val p = plays[tv] ?: continue
            stopPlay(tv, if (p.rewrites) p.snapshot else null)
        }
        for (kb in keyboards.keys.toList()) if (keyboards[kb] == target) kb.stopLookMotion()
    }

    // ------------------------------------------------------------------
    // افکت حرکتی روی متنی که کاربر نوشته (کادرهای تایپ و نمایش؛ فقط منو متحرک)
    // ------------------------------------------------------------------

    private class Play(val snapshot: CharSequence, val full: String, val rewrites: Boolean, var remaining: Int) {
        var animator: Animator? = null
        var watcher: TextWatcher? = null
        var next: Runnable? = null
        var finished = false
    }

    private val plays = WeakHashMap<TextView, Play>()

    /**
     * افکت متن آیتم‌ها را روی متن همهٔ کادرهای [target] و حرکت ظاهر منو را روی کیبوردهای آن اجرا می‌کند؛
     * هر کدام به تعدادِ «تعداد اعمال» در تنظیمات منو اصلی (پیش‌فرض ۱ بار؛ «همیشه» تا توقف).
     */
    fun playTarget(target: MenuTarget) {
        for (tv in bindings.keys.toList()) if (bindings[tv]?.target == target) playTextEffect(tv)
        playKeyboards(target)
    }

    private fun playKeyboards(target: MenuTarget) {
        for (kb in keyboards.keys.toList()) {
            if (keyboards[kb] != target) continue
            val pair = MainMenuSettings.targetConfig(kb.context, target)
            if (pair != null && pair.first == MainMenuMode.ANIMATED) {
                kb.playLookMotion(pair.second.keyboardApplyTimes)
            } else {
                kb.stopLookMotion()
            }
        }
    }

    /** متن و spanهای ذخیره‌شده را (با حفظ مکان‌نما) به‌جای متن فعلی می‌گذارد. */
    private fun restoreText(tv: TextView, text: CharSequence) {
        val sel = (tv as? EditText)?.selectionStart ?: -1
        tv.setText(text, TextView.BufferType.SPANNABLE)
        if (tv is EditText && sel >= 0) tv.setSelection(sel.coerceIn(0, tv.text.length))
    }

    /**
     * افکت‌های تایپ‌رایتر، کلمه‌به‌کلمه و کارائوکه متن را موقتاً بازنویسی می‌کنند؛ پس متن و spanهای آن
     * ذخیره می‌شود و بعد از پایان افکت دقیقاً برمی‌گردد. اگر کاربر وسط افکت چیزی تایپ کند، افکت
     * قطع می‌شود و نوشتهٔ کاربر حفظ می‌شود. افکت‌های دیگر (محو، بزرگ‌نمایی و …) متن را دست نمی‌زنند.
     *
     * افکت به تعداد «تعداد اعمال روی متن» ([MainMenuConfig.textApplyTimes]) پشت‌سرهم تکرار می‌شود؛
     * اگر «همیشه» انتخاب شده باشد تا [stopTarget] (دکمهٔ توقف) یا تایپ کاربر ادامه دارد.
     */
    fun playTextEffect(tv: TextView) {
        val b = boxes[tv] ?: return
        if (b.mode != MainMenuMode.ANIMATED || b.suspended) return
        val fx = MainMenuEffects.subtitleOf(b.cfg.textEffectId) ?: return
        val full = tv.text?.toString().orEmpty()
        if (full.isEmpty() || full.length > 1500) return
        stopPlay(tv, null)
        val rewrites = fx == SubtitleEffect.TYPEWRITER || fx == SubtitleEffect.WORD_BY_WORD ||
            fx == SubtitleEffect.KARAOKE
        val times = b.cfg.textApplyTimes
        val play = Play(
            android.text.SpannableStringBuilder(tv.text), full, rewrites,
            if (times == MainMenuSettings.APPLY_ALWAYS) Int.MAX_VALUE else times.coerceAtLeast(1)
        )
        plays[tv] = play

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (play.finished || e == null || e.toString() == play.full) return
                val now = android.text.SpannableStringBuilder(e)
                tv.post { stopPlay(tv, now) }
            }
        }
        play.watcher = watcher
        tv.addTextChangedListener(watcher)

        // فاصلهٔ بین دو بار اجرا؛ با سرعت منو هماهنگ است
        val gapMs = (500L * 100L / b.cfg.speedPercent.coerceAtLeast(1)).coerceIn(200L, 2500L)

        fun round() {
            if (play.finished || plays[tv] !== play) return
            val a = WelcomeTextEffects.build(tv, fx)
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (play.finished || play.animator !== animation) return
                    play.animator = null
                    if (play.remaining != Int.MAX_VALUE) play.remaining--
                    if (play.remaining <= 0 || !tv.isAttachedToWindow) {
                        // آخرین بار: افکت تمام شد و متن دقیقاً به حالت اول برمی‌گردد
                        stopPlay(tv, if (rewrites) play.snapshot else null)
                        return
                    }
                    if (rewrites) restoreText(tv, play.snapshot) else WelcomeIconEffects.reset(tv, 1f)
                    val r = Runnable { round() }
                    play.next = r
                    tv.postDelayed(r, gapMs)
                }
            })
            play.animator = a
            a.start()
        }
        round()
    }

    /** افکت را قطع می‌کند و در صورت نیاز [restore] را (با حفظ مکان‌نما) به‌جای متن می‌گذارد. */
    private fun stopPlay(tv: TextView, restore: CharSequence?) {
        val play = plays.remove(tv) ?: return
        play.finished = true
        play.next?.let { tv.removeCallbacks(it) }
        play.next = null
        play.watcher?.let { tv.removeTextChangedListener(it) }
        play.animator?.cancel()
        WelcomeIconEffects.reset(tv, 1f)
        if (restore != null) restoreText(tv, restore)
    }

    /**
     * دکمهٔ «اعمال ظاهر منو روی متن» را در [container] می‌گذارد (فقط اگر [target] تیک خورده باشد).
     * کاربر بعد از نوشتن متن آن را می‌زند تا ظاهر منو کامل (با فونت) روی کادرها و کیبورد همان بخش بنشیند.
     */
    fun addApplyButton(container: ViewGroup, target: MenuTarget, index: Int = -1) {
        val ctx = container.context
        val btn = Button(ctx)
        btn.isAllCaps = false
        btn.textSize = 12f
        keepColor(btn)
        // کلیک: اعمال / توقف؛ نگه‌داشتن دکمه: افکت حرکتی دوباره روی متن اجرا می‌شود
        bindApplyView(btn, target, hideWhenOff = true) { v, forced ->
            (v as Button).text = if (forced) AppLang.t("برداشتن ظاهر کامل منو از متن", "Remove the whole menu look from the text") else AppLang.t("اعمال ظاهر منو روی متن", "Apply the menu look to text")
        }
        val horizontal = container is android.widget.LinearLayout &&
            container.orientation == android.widget.LinearLayout.HORIZONTAL
        val lp = android.widget.LinearLayout.LayoutParams(
            if (horizontal) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val at = if (index in 0..container.childCount) index else container.childCount
        if (container is android.widget.LinearLayout) container.addView(btn, at, lp) else container.addView(btn, at)
    }

    // ------------------------------------------------------------------
    // کیبورد اپلیکیشن
    // ------------------------------------------------------------------

    private val keyboards = WeakHashMap<CustomKeyboardView, MenuTarget>()

    /** ظاهر منو روی کلیدهای کیبورد اپلیکیشن هم اعمال می‌شود (اگر [target] تیک خورده باشد). */
    fun bindKeyboard(kb: CustomKeyboardView, target: MenuTarget) {
        keyboards[kb] = target
        syncKeyboard(kb, target)
    }

    private fun syncKeyboards() {
        for ((kb, t) in keyboards.entries.toList()) syncKeyboard(kb, t)
    }

    /**
     * ظاهر کامل منو را روی کیبورد می‌نشاند: فونت، اندازه، ضخامت، رنگ و گرادیان، سایه و افکت‌های متنی،
     * جعبهٔ پشت حروف، قلم زیر کلیدها؛ و در «منو اصلی متحرک» حرکت رنگ، قلم متحرک و افکت ورود روی نویسه‌ها
     * (با دکمهٔ اعمال، به تعداد «تعداد اعمال روی کیبورد»).
     */
    private fun syncKeyboard(kb: CustomKeyboardView, target: MenuTarget) {
        val pair = MainMenuSettings.targetConfig(kb.context, target)
        if (pair == null) {
            kb.setMenuLook(null)
            kb.stopLookMotion()
            return
        }
        val mode = pair.first
        val cfg = pair.second
        val ctx = kb.context
        val d = kb.resources.displayMetrics.density
        val animated = mode == MainMenuMode.ANIMATED
        val face = cfg.fontFile?.takeIf { it.isNotBlank() }?.let { menuTypeface(ctx, it) }
        val accent = MainMenuStyler.accentColor(ctx, cfg, 0)
        val shadow = shadowFor(cfg, accent, d)
        val pen = if (cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) MainMenuEffects.penOf(ctx, cfg.effectId) else null
        kb.setMenuLook(
            CustomKeyboardView.MenuLook(
                face = face,
                bold = cfg.bold,
                solid = if (cfg.colorMode == MenuColorMode.SOLID) cfg.solidColor else null,
                gradient = if (cfg.colorMode == MenuColorMode.RAINBOW || cfg.colorMode == MenuColorMode.PALETTE)
                    MainMenuStyler.gradientColors(cfg) else null,
                shadowRadius = shadow?.r ?: 0f,
                sizeFactor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f),
                fontOnKeys = isForced(target),
                shadowDx = shadow?.dx ?: 0f,
                shadowDy = shadow?.dy ?: 0f,
                shadowColor = shadow?.color ?: 0,
                underline = cfg.textEffectId == "tx:underline",
                spaced = cfg.textEffectId == "tx:spaced",
                boxColor = if (cfg.boxEnabled) boxColor(cfg) else 0,
                pen = pen,
                penColor = accent,
                keyEffect = if (animated) MainMenuEffects.subtitleOf(cfg.textEffectId) else null,
                animated = animated,
                speedPercent = cfg.speedPercent
            )
        )
        // حرکت فقط وقتی «اعمال» روشن است ادامه دارد؛ با توقف (یا منوی ثابت) قطع می‌شود
        if (!(animated && isForced(target))) kb.stopLookMotion()
    }

    private fun keyboardOpen(tv: TextView, target: MenuTarget): Boolean {
        if (keyboards.entries.any { it.value == target && it.key.isShown }) return true
        val insets = androidx.core.view.ViewCompat.getRootWindowInsets(tv) ?: return false
        return insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
    }

    /** کادر اصلی در حالت «کیبوردها بسته» وقتی کاربر آن گزینه را خاموش کرده، ظاهر منو را نمی‌گیرد. */
    private fun shouldSuspend(tv: TextView, target: MenuTarget, cfg: MainMenuConfig): Boolean =
        target == MenuTarget.TEXT_FRAME && !cfg.frameWhenClosed && !isForced(target) &&
            !keyboardOpen(tv, target)

    /** آیا [target] الان باید ظاهر منو را بگیرد؟ */
    fun isOn(context: Context, target: MenuTarget): Boolean =
        MainMenuSettings.isTargetOn(context, target)

    /** صفحه‌هایی که با [attach] به یک محل ([MenuTarget]) وصل شده‌اند؛ برای «اولویت در تداخل» و پنجره‌های درون آن صفحه. */
    private val screenTargets = WeakHashMap<Activity, MenuTarget>()

    /** محلی که [activity] با [attach] به آن وصل شده؛ null اگر وصل نشده باشد. */
    fun screenTarget(activity: Activity): MenuTarget? = screenTargets[activity]

    /** محل صفحه‌ای که [context] (یا Context پوشاننده‌اش) متعلق به آن است. */
    fun screenTarget(context: Context): MenuTarget? {
        var c: Context? = context
        while (c is android.content.ContextWrapper) {
            if (c is Activity) return screenTargets[c]
            c = c.baseContext
        }
        return null
    }

    /** ظاهر منو را روی کل صفحهٔ [activity] اعمال می‌کند (و با ساخته‌شدن نماهای تازه، روی آن‌ها هم). */
    fun attach(activity: Activity, target: MenuTarget) {
        // حتی اگر الان تیک نخورده باشد، صفحه ثبت می‌شود تا با تیک‌زدن بعدی و پنجره‌های درونش درست کار کند
        screenTargets[activity] = target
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
        roots[root] = target
        root.post { styleTree(root, target) }
    }

    /**
     * بلافاصله (بدون انتظار برای چیدمان بعدی) متن‌های تازهٔ زیر [root] را استایل می‌کند؛ برای
     * محتوایی که برنامه خودش دوباره می‌سازد (مثل جدول آموزشی با هر بار عوض‌شدن دبیره)، تا حتی
     * یک قاب هم بدون ظاهر منو دیده نشود.
     */
    fun restyle(root: View, target: MenuTarget) {
        styleTree(root, target)
    }

    /** پنجره را نشان می‌دهد و اگر [target] تیک خورده باشد، ظاهر منو را روی آن اعمال می‌کند. */
    fun show(dialog: Dialog, target: MenuTarget) {
        dialog.show()
        style(dialog, target)
        com.example.persianfontkeyboard.physical.PhysicalInputHook.attachDialog(dialog)
    }

    /** برای پنجره‌ای که قبلاً با show() نشان داده شده. */
    fun style(dialog: Dialog, target: MenuTarget) {
        val decor = dialog.window?.decorView as? ViewGroup ?: return
        // همین حالا هم اعمال می‌شود تا قاب اول پنجره بدون ظاهر منو نمایش داده نشود
        styleTree(decor, target)
        attachView(decor, target)
    }

    // ------------------------------------------------------------------
    // پیمایش و استایل عمومی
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
            // کادرهای ثبت‌شده را نگهبان خودشان استایل می‌کند
            if (boxes.containsKey(tv)) return@walk
            // پیش‌نمایش‌هایی که با skip() کنار گذاشته شده‌اند
            if (skipViews.contains(tv)) return@walk
            if (styledGen[tv] == gen) return@walk
            styledGen[tv] = gen
            val p = position++
            try {
                applyStatic(tv, mode, cfg, p, isForced(target))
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

    /**
     * فونت پیش‌فرض سیستم؟ متن‌های ضخیمی که با Typeface.create(Typeface.DEFAULT, BOLD) ساخته شده‌اند
     * شیء جدا (از کش) هستند و با مقایسهٔ ساده با DEFAULT_BOLD برابر نمی‌شوند؛ برای همین سبک‌های کش‌شده هم
     * بررسی می‌شوند تا فونت منو روی عنوان‌ها و متن‌های ضخیم هم اعمال شود.
     */
    private fun isDefaultFace(t: Typeface?): Boolean {
        if (t == null) return true
        if (t == Typeface.DEFAULT || t == Typeface.DEFAULT_BOLD || t == Typeface.SANS_SERIF ||
            t == Typeface.SERIF || t == Typeface.MONOSPACE
        ) return true
        val st = t.style
        return t === Typeface.create(Typeface.DEFAULT, st) || t === Typeface.create(Typeface.SANS_SERIF, st)
    }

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

    private fun boxColor(cfg: MainMenuConfig): Int =
        Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0)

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
        removePen(tv)
        val s = saved.remove(tv) ?: return
        resetToSaved(tv, s)
        tv.invalidate()
    }

    private class Shadow(val r: Float, val dx: Float, val dy: Float, val color: Int)

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /** سایهٔ نهایی منو؛ «سایهٔ متن» بر سایهٔ افکت متنی می‌چربد (مثل ترتیب اعمال در منو). */
    private fun shadowFor(cfg: MainMenuConfig, accent: Int, d: Float): Shadow? {
        if (cfg.shadowSize > 0) {
            val r = cfg.shadowSize * 1.6f * d
            return Shadow(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
        }
        return when (cfg.textEffectId) {
            "tx:shadow" -> Shadow(3f * d, 1.5f * d, 1.5f * d, 0xAA000000.toInt())
            "tx:soft_shadow" -> Shadow(8f * d, 0f, 2f * d, 0x66000000)
            "tx:glow" -> Shadow(8f * d, 0f, 0f, withAlpha(accent, 170))
            "tx:neon" -> Shadow(16f * d, 0f, 0f, accent)
            "tx:emboss" -> Shadow(1f * d, 1.2f * d, 1.2f * d, 0x99FFFFFF.toInt())
            else -> null
        }
    }

    /** ظاهر ثابت منو (فونت، اندازه، رنگ، افکت متنی ثابت، سایه، جعبه، قلم) روی یک متن. */
    private fun applyStatic(tv: TextView, mode: MainMenuMode, cfg: MainMenuConfig, position: Int, forced: Boolean = false) {
        val ctx = tv.context
        val density = ctx.resources.displayMetrics.density
        val isEdit = tv is EditText
        val s = saved.getOrPut(tv) { Saved(tv) }
        resetToSaved(tv, s)
        removePen(tv)

        // فونت: فقط روی متن‌های با فونت پیش‌فرض؛ فونت ویژهٔ برنامه (دبیره‌ها) حفظ می‌شود
        val orig = s.typeface
        val menuFace = if ((forced || isDefaultFace(orig)) && !cfg.fontFile.isNullOrBlank())
            menuTypeface(ctx, cfg.fontFile) else null
        val base = menuFace ?: orig
        if (menuFace != null || cfg.bold) {
            val bold = cfg.bold || orig?.isBold == true
            tv.setTypeface(base, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        // اندازه: نسبت به اندازهٔ اصلی هر متن (سلسله‌مراتب عنوان/متن حفظ می‌شود)
        val factor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f)
        if (abs(factor - 1f) > 0.01f) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.sizePx * factor)
        }

        // رنگ (متن‌های سفید روی سربرگ رنگی دست‌نخورده می‌مانند)
        val colorMode = if (isKeepColor(tv)) MenuColorMode.THEME_SYNC else cfg.colorMode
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

        // افکت متنی ثابت، سایه
        if (cfg.textEffectId.startsWith(MainMenuSettings.PREFIX_TEXT)) {
            MainMenuEffects.applyTextEffect(tv, cfg.textEffectId, MainMenuStyler.accentColor(ctx, cfg, position), density)
        }
        if (cfg.shadowSize > 0) {
            val r = cfg.shadowSize * 1.6f * density
            tv.setShadowLayer(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
        }

        val plain = !isEdit && tv !is Button && !tv.isClickable

        // جعبهٔ پس‌زمینه: روی متن‌های بدون پس‌زمینه یا با پس‌زمینهٔ تک‌رنگ (کارت‌ها و خانه‌های جدول)
        if (cfg.boxEnabled && plain) {
            val bg = tv.background
            if (bg == null || bg is ColorDrawable) {
                val boxDrawable = GradientDrawable().apply {
                    cornerRadius = 8f * density
                    setColor(boxColor(cfg))
                }
                s.boxApplied = true
                tv.background = if (bg == null) boxDrawable else LayerDrawable(arrayOf(bg, boxDrawable))
            }
        }

        // قلم زیر متن
        if (plain && cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) {
            addPen(tv, mode, cfg, position)
        }
        tv.invalidate()
    }

    // ------------------------------------------------------------------
    // قلم زیر متن‌های عمومی (ViewOverlay)
    // ------------------------------------------------------------------

    private class PenOverlay(tv: TextView, val pen: DesignPen, val color: Int, val seed: Int) : Drawable() {
        private val ref = WeakReference(tv)
        var animated = false
        var clockMs = -1L
        var startMs = 0L
        var limitMs = 0L
        var speed = 100L

        override fun draw(canvas: Canvas) {
            val v = ref.get() ?: return
            if (v.width <= 0 || v.height <= 0 || v.text.isNullOrEmpty()) return
            val d = v.resources.displayMetrics.density
            MainMenuEffects.drawPenUnderline(
                canvas, pen, color, 10f * d, v.width - 10f * d, v.height - 3f * d, 2.2f * d, seed, clockMs
            )
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Suppress("DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private val overlayPens = WeakHashMap<TextView, PenOverlay>()
    private val tickHandler = Handler(Looper.getMainLooper())
    private var ticking = false

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var alive = false
            for (v in overlayPens.keys.toList()) {
                val ov = overlayPens[v] ?: continue
                if (!ov.animated) continue
                if (!v.isAttachedToWindow) {
                    // پنجره‌ها همان لحظهٔ show() هنوز به صفحه وصل نشده‌اند؛ چرخهٔ حرکت نباید همین‌جا بایستد
                    if (now - ov.startMs < 2000L) alive = true
                    continue
                }
                val elapsed = now - ov.startMs
                if (ov.limitMs > 0L && elapsed > ov.limitMs) {
                    ov.animated = false
                    v.invalidate()
                    continue
                }
                ov.clockMs = elapsed * ov.speed / 100L
                v.invalidate()
                alive = true
            }
            if (alive) tickHandler.postDelayed(this, TICK_MS) else ticking = false
        }
    }

    /**
     * قلم‌های متحرکی که الان واقعاً زنده‌اند (نمای وصل‌شده به صفحه، یا تازه ساخته‌شده). نماهای پنجره‌ها و
     * صفحه‌های بسته‌شده تا پاک‌شدن از حافظه در نقشه می‌مانند و نباید سهمیهٔ صفحهٔ بعدی را بخورند.
     */
    private fun liveAnimatedPens(): Int {
        val now = SystemClock.uptimeMillis()
        return overlayPens.keys.toList().count { v ->
            val ov = overlayPens[v]
            ov != null && ov.animated && (v.isAttachedToWindow || now - ov.startMs < 2000L)
        }
    }

    private fun ensureTicker() {
        if (!ticking) {
            ticking = true
            tickHandler.postDelayed(tick, TICK_MS)
        }
    }

    private fun addPen(tv: TextView, mode: MainMenuMode, cfg: MainMenuConfig, position: Int) {
        val ctx = tv.context
        val pen = MainMenuEffects.penOf(ctx, cfg.effectId) ?: return
        val ov = PenOverlay(tv, pen, MainMenuStyler.accentColor(ctx, cfg, position), position * 31 + 7)
        val wantsAnim = mode == MainMenuMode.ANIMATED &&
            cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN + "anim_")
        if (wantsAnim && liveAnimatedPens() < MAX_PEN_ANIM) {
            ov.animated = true
            ov.startMs = SystemClock.uptimeMillis()
            ov.limitMs = cfg.durationSec * 1000L
            ov.speed = cfg.speedPercent.coerceAtLeast(1).toLong()
            ov.clockMs = 0L
        }
        tv.overlay.add(ov)
        overlayPens[tv] = ov
        if (ov.animated) ensureTicker()
    }

    private fun removePen(tv: TextView) {
        val ov = overlayPens.remove(tv) ?: return
        try {
            tv.overlay.remove(ov)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------
    // افکت متحرک روی متن (فقط منو اصلی متحرک؛ فقط برچسب‌ها)
    // ------------------------------------------------------------------

    /** افکتی که منتظر وصل‌شدن نمای خود به صفحه است (مثلاً متن‌های پنجره، همان لحظهٔ show()). */
    private class PendingFx(var cfg: MainMenuConfig, var position: Int)

    private val pendingFx = WeakHashMap<TextView, PendingFx>()

    /** تعداد افکت‌هایی که روی نماهای زندهٔ صفحه در حال اجرا هستند. */
    private fun liveFxCount(): Int = fxMap.keys.toList().count { it.isAttachedToWindow }

    private fun startFx(tv: TextView, cfg: MainMenuConfig, position: Int) {
        val effect = MainMenuEffects.subtitleOf(cfg.textEffectId) ?: return
        if (tv is EditText) return
        if (!tv.isAttachedToWindow) {
            // در پنجره‌ها، styleTree همان لحظهٔ show() صدا زده می‌شود و نماها هنوز وصل نشده‌اند؛ اگر همین‌جا
            // برگردیم، افکت هرگز شروع نمی‌شود. پس بعد از وصل‌شدن (با آخرین تنظیمات) شروع می‌شود.
            val waiting = pendingFx[tv]
            if (waiting != null) {
                waiting.cfg = cfg
                waiting.position = position
                return
            }
            pendingFx[tv] = PendingFx(cfg, position)
            tv.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    tv.removeOnAttachStateChangeListener(this)
                    val p = pendingFx.remove(tv) ?: return
                    if (styledGen[tv] == gen && saved.containsKey(tv)) startFx(tv, p.cfg, p.position)
                }

                override fun onViewDetachedFromWindow(v: View) {}
            })
            return
        }
        stopFx(tv)
        val len = tv.text?.length ?: 0
        if (len == 0 || len > MAX_FX_TEXT_LEN) return
        if (liveFxCount() >= MAX_FX) return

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
        pendingFx.remove(tv)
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
        // افکت ورودِ زیرنویس را کاربر خودش در ساخت زیرنویس انتخاب کرده؛ افکت منو فقط وقتی جای آن
        // می‌نشیند که اولویت روی «ظاهر منو اصلی» (یا هر سه) باشد، نه «خود این بخش».
        if (MenuLookPolicy.menuMotionAllowed(context, MenuTarget.SUBTITLE_LOOK)) {
            MainMenuEffects.subtitleOf(cfg.textEffectId)?.let { style.effect = it }
        }
        return true
    }

    /** فایل فونتی که در تنظیمات منو انتخاب شده (اگر [target] فعال باشد)؛ در غیر این صورت null. */
    fun menuFontFile(context: Context, target: MenuTarget): String? =
        MainMenuSettings.targetConfig(context, target)?.second?.fontFile?.takeIf { it.isNotBlank() }

    // ------------------------------------------------------------------
    // کادرهای ثبت‌شده (کادر تایپ و نمایش) با نگهبان
    // ------------------------------------------------------------------

    private class Binding(val target: MenuTarget, val keepFont: Boolean)

    /** هر نگهبان فقط ارجاع ضعیف به نما دارد تا صفحه از حافظه آزاد شود. */
    private class Box(
        tv: TextView,
        val keepFont: Boolean,
        val mode: MainMenuMode,
        val cfg: MainMenuConfig
    ) {
        val ref = WeakReference(tv)
        val saved = Saved(tv)
        var appTypeface: Typeface? = tv.typeface
        var ourTypeface: Typeface? = null
        var appColors: ColorStateList = tv.textColors
        var colorOverridden = false
        var appSizePx: Float = tv.textSize
        var ourSizePx: Float = -1f
        var preDraw: ViewTreeObserver.OnPreDrawListener? = null
        var watcher: TextWatcher? = null
        var attach: View.OnAttachStateChangeListener? = null
        var gradient: LinearGradient? = null
        var gradientW = -1
        var gradientAnim: ValueAnimator? = null
        var pen: DesignPen? = null
        var penColor = 0
        var penClock = -1L
        var penAnimated = false
        var penStartMs = 0L
        var penTick: Runnable? = null
        var target: MenuTarget = MenuTarget.TEXT_FRAME
        var suspended = false
    }

    /** جعبهٔ پشت حروف (مثل جعبهٔ زیرنویس)؛ تمام متن را می‌پوشاند و با تایپ بزرگ می‌شود. */
    private class BoxSpan(color: Int) : BackgroundColorSpan(color)

    /** قلم زیر هر سطر؛ در مختصات خودِ متن رسم می‌شود و با اسکرول و شکستن سطرها هم‌گام است. */
    private class PenLineSpan(private val box: Box) : LineBackgroundSpan {
        override fun drawBackground(
            canvas: Canvas, paint: Paint, left: Int, right: Int, top: Int, baseline: Int,
            bottom: Int, text: CharSequence, start: Int, end: Int, lineNumber: Int
        ) {
            val pen = box.pen ?: return
            val d = (box.ref.get()?.resources?.displayMetrics?.density) ?: return
            MainMenuEffects.drawPenUnderline(
                canvas, pen, box.penColor, left + 2f * d, right - 2f * d, bottom - 2f * d, 2.2f * d,
                lineNumber * 31 + 7, box.penClock
            )
        }
    }

    private val bindings = WeakHashMap<TextView, Binding>()
    private val boxes = WeakHashMap<TextView, Box>()

    /**
     * کادر [tv] را برای [target] ثبت می‌کند. اگر آن محل در تنظیمات منو تیک خورده باشد، ظاهر منو
     * (فونت، اندازه، ضخامت، رنگ، افکت، سایه، جعبه، قلم) روی آن اعمال و همیشه حفظ می‌شود.
     *
     * @param keepFont برای کادرهایی که حروف باستانی دارند: فونت خودِ برنامه می‌ماند و بقیهٔ ظاهر اعمال می‌شود.
     */
    fun bindBox(tv: TextView, target: MenuTarget, keepFont: Boolean = false) {
        bindings[tv] = Binding(target, keepFont)
        syncBox(tv)
    }

    fun unbindBox(tv: TextView) {
        bindings.remove(tv)
        detachBox(tv)
    }

    /** کادر اصلی صفحهٔ اول (بالای کیبورد برنامه). */
    fun syncTextFrame(activity: Activity) {
        val et = activity.findViewById<EditText>(R.id.textDisplay) ?: return
        bindings[et] = Binding(MenuTarget.TEXT_FRAME, false)
        syncBox(et)
    }

    /** آیا نگهبان، اندازهٔ این کادر را خودش (نسبت به اندازهٔ برنامه) تنظیم کرده است؟ */
    fun ownsSize(tv: TextView): Boolean = boxes[tv]?.let { it.ourSizePx > 0f } == true

    private fun syncBox(tv: TextView) {
        detachBox(tv)
        val b = bindings[tv] ?: return
        val pair = MainMenuSettings.targetConfig(tv.context, b.target) ?: return
        // اگر پیش‌تر با روش عمومی استایل شده بود، اول به حالت اصلی برگردد
        if (saved.containsKey(tv)) restore(tv)
        attachBox(tv, b, pair.first, pair.second)
    }

    private fun attachBox(tv: TextView, bind: Binding, mode: MainMenuMode, cfg: MainMenuConfig) {
        val ctx = tv.context
        val box = Box(tv, bind.keepFont && !isForced(bind.target), mode, cfg)
        boxes[tv] = box
        box.target = bind.target
        if (shouldSuspend(tv, bind.target, cfg)) {
            // کیبوردها بسته‌اند و کاربر اعمال در این حالت را نخواسته؛ فقط منتظر باز شدن کیبورد می‌مانیم
            box.suspended = true
            val l = ViewTreeObserver.OnPreDrawListener {
                val v = box.ref.get()
                if (v != null && boxes[v] === box && !shouldSuspend(v, bind.target, cfg)) v.post { syncBox(v) }
                true
            }
            box.preDraw = l
            tv.viewTreeObserver.addOnPreDrawListener(l)
            return
        }

        if (cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) {
            box.pen = MainMenuEffects.penOf(ctx, cfg.effectId)
            box.penColor = MainMenuStyler.accentColor(ctx, cfg, 0)
            box.penAnimated = box.pen != null && mode == MainMenuMode.ANIMATED &&
                cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN + "anim_")
        }

        // جعبه و قلم با span روی متن می‌نشینند؛ متن باید Spannable باشد
        if ((cfg.boxEnabled || box.pen != null) && tv.text !is Spannable) {
            tv.setText(tv.text, TextView.BufferType.SPANNABLE)
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (e != null) ensureSpans(box, e)
            }
        }
        tv.addTextChangedListener(watcher)
        box.watcher = watcher

        assertBox(box, tv)
        (tv.text as? Spannable)?.let { ensureSpans(box, it) }

        val listener = ViewTreeObserver.OnPreDrawListener {
            val v = box.ref.get()
            if (v == null) true else try {
                if (box.target == MenuTarget.TEXT_FRAME && shouldSuspend(v, box.target, box.cfg)) {
                    v.post { syncBox(v) }
                    return@OnPreDrawListener true
                }
                // اگر چیدمان‌ساز (فونت/اندازه) عوض شد، این رسم لغو می‌شود تا قابِ نیمه‌کاره دیده نشود
                !assertBox(box, v)
            } catch (_: Exception) {
                true
            }
        }
        box.preDraw = listener
        tv.viewTreeObserver.addOnPreDrawListener(listener)

        val gradientMode = cfg.colorMode == MenuColorMode.RAINBOW || cfg.colorMode == MenuColorMode.PALETTE
        if (mode == MainMenuMode.ANIMATED && gradientMode) startGradientAnim(box, tv)
        startBoxPenTick(box, tv)

        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (boxes[tv] !== box) return
                box.gradientAnim?.takeIf { !it.isStarted }?.start()
                startBoxPenTick(box, tv)
            }

            override fun onViewDetachedFromWindow(v: View) {
                box.gradientAnim?.cancel()
                box.penTick?.let { tv.removeCallbacks(it) }
                box.penTick = null
            }
        }
        box.attach = attach
        tv.addOnAttachStateChangeListener(attach)
        tv.invalidate()
    }

    /**
     * ظاهر منو را روی کادر برقرار می‌کند و هر چیزی که برنامه عوض کرده باشد را دوباره درست می‌کند.
     * @return true اگر چیزی که چیدمان را عوض می‌کند (فونت، اندازه، فاصلهٔ حروف) تغییر کرد.
     */
    private fun assertBox(b: Box, tv: TextView): Boolean {
        val cfg = b.cfg
        val ctx = tv.context
        val density = ctx.resources.displayMetrics.density
        var layoutChanged = false

        // ---- فونت و ضخامت ----
        val wantFace = !b.keepFont && !cfg.fontFile.isNullOrBlank()
        if ((wantFace || cfg.bold) && !isOurs(b, tv.typeface)) {
            val app = tv.typeface
            b.appTypeface = app
            val menuFace = if (wantFace) menuTypeface(ctx, cfg.fontFile) else null
            val style = (app?.style ?: 0) and Typeface.ITALIC or (if (cfg.bold) Typeface.BOLD else Typeface.NORMAL)
            val face = Typeface.create(menuFace ?: app ?: Typeface.DEFAULT, style)
            b.ourTypeface = face
            tv.typeface = face
            layoutChanged = true
        }

        // ---- اندازه (نسبت به اندازهٔ خود برنامه؛ اسلایدر اندازه همچنان کار می‌کند) ----
        val factor = (cfg.textSizeSp / MainMenuSettings.DEFAULT_TEXT_SP).coerceIn(0.6f, 2f)
        if (abs(factor - 1f) > 0.01f) {
            val cur = tv.textSize
            if (abs(cur - b.ourSizePx) > 0.5f) {
                b.appSizePx = cur
                b.ourSizePx = cur * factor
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, b.ourSizePx)
                layoutChanged = true
            }
        }

        // ---- رنگ ----
        val keep = isKeepColor(tv)
        if (!keep && cfg.colorMode == MenuColorMode.SOLID && tv.currentTextColor != cfg.solidColor) {
            b.appColors = tv.textColors
            b.colorOverridden = true
            tv.setTextColor(cfg.solidColor)
        }
        if (!keep && (cfg.colorMode == MenuColorMode.RAINBOW || cfg.colorMode == MenuColorMode.PALETTE)) {
            val w = (tv.width - tv.paddingLeft - tv.paddingRight).coerceAtLeast(1)
            if (b.gradient == null || b.gradientW != w || tv.paint.shader == null) {
                val colors = MainMenuStyler.gradientColors(cfg)
                b.gradient = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.MIRROR)
                b.gradientW = w
                tv.paint.shader = b.gradient
            }
        }

        // ---- سایه و افکت‌های متنی ثابت ----
        val accent = MainMenuStyler.accentColor(ctx, cfg, 0)
        val shadow = shadowFor(cfg, accent, density)
        if (shadow != null &&
            (tv.shadowRadius != shadow.r || tv.shadowDx != shadow.dx ||
                tv.shadowDy != shadow.dy || tv.shadowColor != shadow.color)
        ) {
            tv.setShadowLayer(shadow.r, shadow.dx, shadow.dy, shadow.color)
        }
        if (cfg.textEffectId == "tx:underline" && tv.paintFlags and Paint.UNDERLINE_TEXT_FLAG == 0) {
            tv.paintFlags = tv.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        }
        // اگر کاربر در تنظیمات متن فاصلهٔ حروف داده باشد، همان می‌ماند
        if (cfg.textEffectId == "tx:spaced" && tv.letterSpacing == 0f) {
            tv.letterSpacing = 0.12f
            layoutChanged = true
        }
        return layoutChanged
    }

    /** فونتی که خودمان گذاشته‌ایم یا نسخهٔ ضخیم/ایتالیکِ آن (که تنظیمات متنِ برنامه از آن می‌سازد). */
    private fun isOurs(b: Box, t: Typeface?): Boolean {
        val ours = b.ourTypeface ?: return false
        if (t == null) return false
        return t === ours || t === Typeface.create(ours, t.style)
    }

    /** جعبه و قلم زیر هر سطر را روی کل متن می‌نشاند (با هر تغییر متن دوباره بررسی می‌شود). */
    private fun ensureSpans(b: Box, sp: Spannable) {
        val len = sp.length

        val boxSpans = sp.getSpans(0, len, BoxSpan::class.java)
        if (b.cfg.boxEnabled) {
            val have = boxSpans.firstOrNull()
            for (i in 1 until boxSpans.size) sp.removeSpan(boxSpans[i])
            if (have == null || sp.getSpanStart(have) != 0 || sp.getSpanEnd(have) != len) {
                if (have != null) sp.removeSpan(have)
                sp.setSpan(BoxSpan(boxColor(b.cfg)), 0, len, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
        } else {
            for (s in boxSpans) sp.removeSpan(s)
        }

        val penSpans = sp.getSpans(0, len, PenLineSpan::class.java)
        if (b.pen != null) {
            val have = penSpans.firstOrNull()
            for (i in 1 until penSpans.size) sp.removeSpan(penSpans[i])
            if (have == null || sp.getSpanStart(have) != 0 || sp.getSpanEnd(have) != len) {
                if (have != null) sp.removeSpan(have)
                sp.setSpan(PenLineSpan(b), 0, len, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
        } else {
            for (s in penSpans) sp.removeSpan(s)
        }
    }

    /** منو متحرک: رنگ‌های گرادیان متن، آرام در امتداد متن حرکت می‌کنند. */
    private fun startGradientAnim(b: Box, tv: TextView) {
        val cfg = b.cfg
        val period = (5000L * 100L / cfg.speedPercent.coerceAtLeast(1)).coerceIn(1500L, 20000L)
        val limitMs = cfg.durationSec * 1000L
        val startedAt = SystemClock.uptimeMillis()
        val m = Matrix()
        val ref = b.ref
        b.gradientAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = period
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val v = ref.get()
                val gr = b.gradient
                if (v == null || gr == null) return@addUpdateListener
                if (limitMs > 0L && SystemClock.uptimeMillis() - startedAt > limitMs) {
                    cancel()
                    return@addUpdateListener
                }
                m.setTranslate(b.gradientW * 2f * (it.animatedValue as Float), 0f)
                gr.setLocalMatrix(m)
                v.invalidate()
            }
        }
        if (tv.isAttachedToWindow) b.gradientAnim?.start()
    }

    /** قلم متحرک زیر سطرهای کادر؛ با زمان اجرا و سرعت تنظیمات منو. */
    private fun startBoxPenTick(b: Box, tv: TextView) {
        if (!b.penAnimated || b.pen == null || b.penTick != null) return
        if (b.penClock >= 0L && b.cfg.durationSec > 0 && b.penClock >= b.cfg.durationSec * 1000L) return
        b.penStartMs = SystemClock.uptimeMillis()
        val limit = b.cfg.durationSec * 1000L
        val speed = b.cfg.speedPercent.coerceAtLeast(1).toLong()
        val r = object : Runnable {
            override fun run() {
                val v = b.ref.get() ?: return
                if (boxes[v] !== b || !v.isAttachedToWindow) {
                    b.penTick = null
                    return
                }
                val el = SystemClock.uptimeMillis() - b.penStartMs
                if (limit > 0L && el > limit) {
                    b.penTick = null
                    v.invalidate()
                    return
                }
                b.penClock = el * speed / 100L
                v.invalidate()
                v.postDelayed(this, TICK_MS)
            }
        }
        b.penTick = r
        tv.post(r)
    }

    private fun detachBox(tv: TextView) {
        val b = boxes.remove(tv) ?: return
        b.preDraw?.let {
            try {
                tv.viewTreeObserver.removeOnPreDrawListener(it)
            } catch (_: Exception) {
            }
        }
        b.watcher?.let { tv.removeTextChangedListener(it) }
        b.attach?.let { tv.removeOnAttachStateChangeListener(it) }
        b.gradientAnim?.cancel()
        b.penTick?.let { tv.removeCallbacks(it) }
        b.penTick = null

        (tv.text as? Spannable)?.let { sp ->
            for (s in sp.getSpans(0, sp.length, BoxSpan::class.java)) sp.removeSpan(s)
            for (s in sp.getSpans(0, sp.length, PenLineSpan::class.java)) sp.removeSpan(s)
        }

        // فونت، اندازه و رنگ به آخرین مقداری که خود برنامه گذاشته برمی‌گردد
        if (b.ourTypeface != null && isOurs(b, tv.typeface)) tv.typeface = b.appTypeface
        if (b.ourSizePx > 0f && abs(tv.textSize - b.ourSizePx) < 0.5f) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, b.appSizePx)
        }
        if (b.colorOverridden) tv.setTextColor(b.appColors)
        val s = b.saved
        tv.setShadowLayer(s.shadowR, s.shadowDx, s.shadowDy, s.shadowColor)
        tv.paintFlags = s.paintFlags
        tv.letterSpacing = s.letterSpacing
        tv.paint.shader = s.shader
        tv.invalidate()
    }
}
