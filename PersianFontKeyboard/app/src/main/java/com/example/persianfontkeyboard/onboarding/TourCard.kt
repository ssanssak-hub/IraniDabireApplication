package com.example.persianfontkeyboard.onboarding

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.persianfontkeyboard.R
import kotlin.math.abs
import com.example.persianfontkeyboard.AppLang

/**
 * کارت راهنمای «تور آموزشی اولیه» با ظاهر مدرن و متحرک.
 *
 * در یک پنجرهٔ جدا (Dialog غیرمسدودکننده) نشان داده می‌شود، پس هم روی خود صفحه و هم روی
 * پنجره‌های بازِ آن دیده می‌شود و لمس بیرون از کارت به صفحهٔ زیر می‌رسد.
 *
 * ظاهر: رنگ‌ها از «تم اپلیکیشن»؛ فونت، رنگ، اندازه و سبک متن از «تنظیمات متن» ([style])؛
 * جلوه‌ها ([fancy]): قاب با ستارهٔ دنباله‌دار، ذره‌های درخشان، نشان ضربان‌دار، درخشش عبوری،
 * ظاهر شدن کلمه‌به‌کلمه، ورود فنری و نوار شمارش معکوس درخشان.
 * رفتار: لمس کارت یا «فهمیدم» آن را می‌بندد؛ با کشیدن به کنار (یا به سمت لبهٔ صفحه) هم بسته می‌شود؛
 * تا وقتی انگشت روی کارت است شمارش معکوس می‌ایستد.
 *
 * @param durationMs مدت نمایش؛ ۰ یعنی بی‌نهایت (تا بستن دستی).
 * @param onNever اگر null نباشد، دکمهٔ «دیگر نشان نده» نمایش داده می‌شود.
 */
class TourCard(
    val activity: Activity,
    private val entry: TourEntry,
    private val durationMs: Long,
    private val showProgress: Boolean,
    private val atTop: Boolean,
    private val counterText: String?,
    private val fancy: Boolean,
    private val style: OnboardingTextStyle.Style?,
    private val onNever: (() -> Unit)?,
    private val onClosed: () -> Unit,
    private val target: View? = null
) {

    private val handler = Handler(Looper.getMainLooper())
    private var dialog: Dialog? = null
    private var cardView: View? = null
    private var aurora: AuroraFrame? = null
    private var sparkles: SparkleView? = null
    private var badge: BadgeView? = null
    private var bar: GlowBarView? = null
    private var timer: ValueAnimator? = null
    private val running = ArrayList<Animator>()
    private var closing = false
    private var held = false
    private var spotlight: TourSpotlight? = null
    private var finished = false

    private fun dp(v: Int) = OnboardingUi.dp(activity, v)

    private fun themed(attr: Int, fallback: Int) = OnboardingUi.themed(activity, attr, fallback)

    /** کارت را نشان می‌دهد؛ اگر صفحه در حال بسته‌شدن باشد false. */
    fun show(): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        return try {
            val root = build()
            val d = Dialog(activity)
            d.requestWindowFeature(Window.FEATURE_NO_TITLE)
            d.setContentView(root)
            d.setCancelable(false)
            d.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.addFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                )
                w.setLayout(fitWidth(), ViewGroup.LayoutParams.WRAP_CONTENT)
                w.setGravity((if (atTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL)
            }
            dialog = d
            d.show()
            animateIn()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** عرض پنجره به اندازهٔ متن: متن کوتاه = کارت جمع‌وجور، متن بلند = تا عرض صفحه (حداکثر ۴۶۰dp). */
    private fun fitWidth(): Int {
        val max = minOf(activity.resources.displayMetrics.widthPixels, dp(460))
        var text = 0f
        revealTarget?.let { body -> entry.text.split('\n').forEach { text = maxOf(text, body.paint.measureText(it)) } }
        titleLabel?.let { text = maxOf(text, it.paint.measureText(entry.title)) }
        // حاشیهٔ بیرونی ۲×۱۴ + حاشیهٔ داخلی ۲×۱۴ + نشان ۵۶ + فاصله ۱۲ + اندکی اطمینان
        val forText = text.toInt() + dp(128)
        // دکمه‌های پایین هرگز فشرده یا بریده نشوند
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val forActions = entranceViews.lastOrNull()?.let {
            it.measure(unspecified, unspecified)
            it.measuredWidth + dp(28 + 16)
        } ?: 0
        return maxOf(forText, forActions).coerceAtMost(max)
    }

    fun dismiss(animated: Boolean) {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        stopAll()
        val c = cardView
        if (animated && c != null && c.isAttachedToWindow) {
            val shift = dp(26).toFloat() * (if (atTop) -1f else 1f)
            c.animate().alpha(0f).translationY(c.translationY + shift).scaleX(0.95f).scaleY(0.95f)
                .setDuration(200).withEndAction { finish() }.start()
            handler.postDelayed({ finish() }, 340)
        } else {
            finish()
        }
    }

    private fun stopAll() {
        timer?.cancel()
        timer = null
        for (a in running) a.cancel()
        running.clear()
        aurora?.stopEffects()
        sparkles?.stop()
        badge?.stop()
        spotlight?.stop()
        spotlight = null
    }

    private fun finish() {
        if (finished) return
        finished = true
        stopAll()
        val d = dialog
        try {
            if (d != null && d.isShowing) d.dismiss()
        } catch (_: Exception) {
        }
        dialog = null
        onClosed()
    }

    // ------------------------------------------------------------ ساخت ظاهر

    private fun build(): View {
        val accent = themed(R.attr.appAccent, 0xFF6C4CF1.toInt())
        val onAccent = themed(R.attr.appOnAccent, Color.WHITE)
        val surface = themed(R.attr.appSurface, Color.WHITE)
        val themeText = themed(R.attr.appText, 0xFF1B1B1F.toInt())
        val textColor = OnboardingTextStyle.color(style, themeText)
        val subColor = themed(R.attr.appSecondaryText, 0xFF6B6B76.toInt())

        val pad = dp(14)
        val root = FrameLayout(activity).apply {
            layoutDirection = AppLang.layoutDirection
            setPadding(pad, pad, pad, pad)
            clipChildren = false
            clipToPadding = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(pad, pad + bars.top, pad, pad + bars.bottom)
            insets
        }

        val radius = OnboardingUi.dpf(activity, 22f)
        val frame = AuroraFrame(activity, accent, radius, fancy).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    ColorUtils.blendARGB(surface, accent, 0.10f),
                    surface,
                    ColorUtils.blendARGB(surface, accent, 0.05f)
                )
            ).apply { cornerRadius = radius }
            elevation = OnboardingUi.dpf(activity, 14f)
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            contentDescription = entry.title + AppLang.t("؛ ", "; ") + entry.text
        }
        aurora = frame
        cardView = frame

        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // ---- بالا: نشان + عنوان و متن
        val top = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(14), dp(14), dp(14), dp(6))
        }
        val badgeView = BadgeView(activity, entry.icon.ifBlank { "💡" }, accent, fancy)
        badge = badgeView
        top.addView(badgeView, LinearLayout.LayoutParams(dp(56), dp(56)))

        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val titleView = TextView(activity).apply {
            text = entry.title
            setTextColor(textColor)
            textDirection = AppLang.textDirection
            gravity = Gravity.START
        }
        OnboardingTextStyle.apply(titleView, style, 15.5f, bold = true)
        col.addView(
            titleView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val bodyColor = ColorUtils.setAlphaComponent(textColor, 0xEA)
        val bodyView = TextView(activity).apply {
            setTextColor(bodyColor)
            setLineSpacing(0f, 1.3f)
            textDirection = AppLang.textDirection
            gravity = Gravity.START
        }
        OnboardingTextStyle.apply(bodyView, style, 13.5f)
        bodyView.text = entry.text
        val bodyHolder: View = if (entry.text.length > 320) {
            MaxHeightScrollView(activity, dp(210)).apply {
                isVerticalScrollBarEnabled = false
                addView(bodyView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        } else {
            bodyView
        }
        col.addView(
            bodyHolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        )
        top.addView(
            col,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        )
        content.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- پایین: فهمیدم | شمارنده | دیگر نشان نده
        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(12))
        }
        val okBtn = TextView(activity).apply {
            text = AppLang.t("فهمیدم", "Got it")
            setTextColor(onAccent)
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(9), dp(22), dp(9))
            background = GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                intArrayOf(accent, ColorUtils.blendARGB(accent, Color.WHITE, 0.28f))
            ).apply { cornerRadius = OnboardingUi.dpf(activity, 22f) }
            isClickable = true
            setOnClickListener { dismiss(true) }
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }
                false
            }
        }
        OnboardingTextStyle.apply(okBtn, style, 13f, bold = true, align = false)
        okBtn.gravity = Gravity.CENTER
        actions.addView(
            okBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val chip = TextView(activity).apply {
            text = counterText ?: ""
            setTextColor(subColor)
            gravity = Gravity.CENTER
            if (!counterText.isNullOrEmpty()) {
                setPadding(dp(10), dp(3), dp(10), dp(3))
                background = OnboardingUi.rounded(activity, ColorUtils.setAlphaComponent(accent, 0x1C), 12f)
            }
        }
        OnboardingTextStyle.apply(chip, style, 10.5f, align = false)
        chip.gravity = Gravity.CENTER
        actions.addView(
            View(activity),
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        actions.addView(
            chip,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        actions.addView(
            View(activity),
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        if (onNever != null) {
            val never = TextView(activity).apply {
                text = AppLang.t("دیگر نشان نده", "Don't show again")
                setTextColor(subColor)
                paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                setPadding(dp(6), dp(8), dp(6), dp(8))
                isClickable = true
                setOnClickListener {
                    onNever.invoke()
                    dismiss(true)
                }
            }
            OnboardingTextStyle.apply(never, style, 11.5f, align = false)
            actions.addView(
                never,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        content.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- نوار شمارش معکوس درخشان
        if (showProgress && durationMs > 0L) {
            val b = GlowBarView(activity, accent)
            bar = b
            content.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)))
        }

        frame.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (fancy) {
            val sp = SparkleView(activity, accent)
            sparkles = sp
            frame.addView(sp, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        attachGestures(frame)

        root.addView(frame, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // نگه‌داشتن نماها برای انیمیشن ورود
        entranceViews = listOf(titleView, bodyHolder, actions)
        revealTarget = bodyView
        titleLabel = titleView
        revealColor = bodyColor
        return root
    }

    private var entranceViews: List<View> = emptyList()
    private var revealTarget: TextView? = null
    private var titleLabel: TextView? = null
    private var revealColor = Color.BLACK

    // ------------------------------------------------------------ انیمیشن‌ها

    private fun animateIn() {
        val c = cardView ?: return
        val dir = if (atTop) -1f else 1f
        c.alpha = 0f
        c.translationY = dp(40) * dir
        c.scaleX = 0.9f
        c.scaleY = 0.9f
        if (fancy) {
            c.cameraDistance = 9000f * activity.resources.displayMetrics.density
            c.rotationX = 38f * dir
            c.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) // تنظیم لمسی گوشی رعایت می‌شود
        }
        c.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).rotationX(0f).setDuration(520)
            .setInterpolator(OvershootInterpolator(1.05f)).start()

        target?.takeIf { it.isShown }?.let {
            spotlight = TourSpotlight(it, activity.window.decorView, themed(R.attr.appAccent, 0xFF6C4CF1.toInt()))
                .also { s -> s.start() }
        }

        if (fancy) {
            badge?.let { b ->
                running.add(ValueAnimator.ofFloat(0f, -dp(3).toFloat()).apply {
                    duration = 1100L
                    startDelay = 700L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    addUpdateListener { b.translationY = it.animatedValue as Float }
                    start()
                })
            }
            aurora?.startEffects()
            aurora?.playShimmer(330)
            sparkles?.start()
            badge?.let { b ->
                b.start()
                b.scaleX = 0f
                b.scaleY = 0f
                b.animate().scaleX(1f).scaleY(1f).setStartDelay(140).setDuration(520)
                    .setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            // عنوان، متن و دکمه‌ها پله‌پله بالا می‌آیند
            var delay = 190L
            for ((i, v) in entranceViews.withIndex()) {
                if (i == 1) continue // متن را جدا (کلمه‌به‌کلمه) ظاهر می‌کنیم
                v.alpha = 0f
                v.translationY = dp(10) * dir
                v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(320)
                    .setInterpolator(DecelerateInterpolator()).start()
                delay += 120L
            }
            startReveal(300L)
        }
        handler.postDelayed({ startTimer() }, if (fancy) 700L else 250L)
    }

    private fun startReveal(delayMs: Long) {
        val tv = revealTarget ?: return
        val text = entry.text
        val sp = SpannableString(text)
        val spans = ArrayList<FadeSpan>()
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && text[i].isWhitespace()) i++
            val st = i
            while (i < n && !text[i].isWhitespace()) i++
            if (i > st) {
                val f = FadeSpan(revealColor)
                sp.setSpan(f, st, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spans.add(f)
            }
        }
        val cnt = spans.size
        if (cnt == 0) return
        tv.setText(sp, TextView.BufferType.SPANNABLE)
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delayMs
            duration = (cnt * 55L).coerceIn(380L, 1000L)
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val head = (a.animatedValue as Float) * (cnt + 3)
                for (k in 0 until cnt) spans[k].alpha = ((head - k) / 3f).coerceIn(0f, 1f)
                tv.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    for (f in spans) f.alpha = 1f
                    tv.invalidate()
                }
            })
        }
        // پیش از شروع، همهٔ کلمه‌ها نامرئی‌اند
        for (f in spans) f.alpha = 0f
        running.add(anim)
        anim.start()
    }

    private fun startTimer() {
        if (closing || durationMs <= 0L) return
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            handler.postDelayed({ dismiss(false) }, durationMs)
            return
        }
        val t = ValueAnimator.ofFloat(0f, 1f)
        t.duration = durationMs
        t.interpolator = LinearInterpolator()
        t.addUpdateListener { bar?.progress = 1f - (it.animatedValue as Float) }
        t.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled) dismiss(true)
            }
        })
        timer = t
        t.start()
        if (held) t.pause() // انگشت پیش از شروع شمارش روی کارت بوده
    }

    // ------------------------------------------------------------ حرکات لمسی

    /** لمس = بستن؛ کشیدن به کنار (یا به سمت لبهٔ صفحه) = کنار زدن؛ نگه‌داشتن = توقف شمارش. */
    private fun attachGestures(card: View) {
        val slop = ViewConfiguration.get(activity).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var axis = 0 // ۰ نامشخص، ۱ افقی، ۲ عمودی
        card.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    axis = 0
                    held = true
                    timer?.pause()
                    if (fancy && v.width > 0 && v.height > 0) {
                        val tiltY = (e.x / v.width - 0.5f) * 10f
                        val tiltX = (0.5f - e.y / v.height) * 10f
                        v.animate().rotationX(tiltX).rotationY(tiltY).setStartDelay(0).setDuration(120).start()
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (axis == 0 && (abs(dx) > slop || abs(dy) > slop)) {
                        axis = if (abs(dx) >= abs(dy)) 1 else 2
                    }
                    if (axis == 1) {
                        v.translationX = dx
                        v.alpha = (1f - abs(dx) / (v.width * 0.9f)).coerceIn(0.2f, 1f)
                    } else if (axis == 2) {
                        val toward = if (atTop) dy < 0f else dy > 0f
                        v.translationY = if (toward) dy else dy * 0.2f
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    held = false
                    timer?.resume()
                    v.animate().rotationX(0f).rotationY(0f).setStartDelay(0).setDuration(160).start()
                    if (e.actionMasked == MotionEvent.ACTION_CANCEL) {
                        // لمسِ لغوشده نباید کارت را ببندد
                        v.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(220).start()
                    } else if (axis == 0) {
                        dismiss(true)
                    } else {
                        val farX = abs(v.translationX) > v.width * 0.33f
                        val farY = abs(v.translationY) > v.height * 0.45f
                        if (axis == 1 && farX) {
                            val to = (if (v.translationX > 0f) 1f else -1f) * v.width * 1.1f
                            v.animate().translationX(to).alpha(0f).setDuration(200)
                                .setInterpolator(LinearInterpolator()).withEndAction { dismiss(false) }.start()
                        } else if (axis == 2 && farY) {
                            val to = (if (atTop) -1f else 1f) * v.height * 1.4f
                            v.animate().translationY(to).alpha(0f).setDuration(200)
                                .setInterpolator(LinearInterpolator()).withEndAction { dismiss(false) }.start()
                        } else {
                            v.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(220)
                                .setInterpolator(OvershootInterpolator(1.2f)).start()
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }
}
