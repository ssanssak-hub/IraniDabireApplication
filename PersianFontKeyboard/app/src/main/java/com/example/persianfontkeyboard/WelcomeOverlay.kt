package com.example.persianfontkeyboard

import android.animation.Animator
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

/** ابزارهای ظاهری مشترک بین پیام خوش‌آمدگویی و پنجرهٔ تنظیمات (هم‌رنگ با تم برنامه). */
internal object WelcomeUi {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun themeColor(context: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) ContextCompat.getColor(context, tv.resourceId) else tv.data
        } else fallback
    }

    fun surface(context: Context): Int =
        themeColor(context, R.attr.appSurface, Color.WHITE)

    fun text(context: Context): Int =
        themeColor(context, R.attr.appText, 0xFF1B1B1B.toInt())

    fun secondary(context: Context): Int =
        themeColor(context, R.attr.appSecondaryText, 0xFF888888.toInt())

    fun primary(context: Context): Int =
        themeColor(context, R.attr.appPrimary, 0xFF2E7D32.toInt())

    fun accent(context: Context): Int =
        themeColor(context, R.attr.appAccent, primary(context))

    fun rounded(context: Context, fill: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(context, radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(context, 1), strokeColor)
        }

    fun withAlpha(color: Int, alpha: Int): Int = ColorUtils.setAlphaComponent(color, alpha)
}

/**
 * پیام خوش‌آمدگویی هنگام باز شدن برنامه.
 *
 * آیکون برنامه با افکت‌های تصادفیِ خود اپلیکیشن (کم‌شفاف) حرکت می‌کند و زیرش سه جمله
 * (فارسی، دبیرهٔ ایرانی، انگلیسی) با نام کاربر نمایش داده می‌شود. بعد از [WelcomeConfig.durationSec]
 * ثانیه خودکار بسته می‌شود؛ با لمس بیرون از کارت هم بسته می‌شود.
 */
object WelcomeOverlay {

    private const val OVERLAY_TAG = "welcome_overlay_root"
    private const val NOTE_REDISPLAY_MS = 4500L

    /** هنگام ورود به برنامه صدا زده می‌شود؛ اگر پیام فعال و سهمیهٔ دفعات تمام نشده باشد نشان می‌دهد. */
    fun showIfNeeded(activity: Activity) {
        if (!WelcomeSettings.shouldShow(activity)) return
        WelcomeSettings.incrementShown(activity)
        show(activity, WelcomeSettings.load(activity))
    }

    /** پیش‌نمایش (از پنجرهٔ تنظیمات): بدون شمارش دفعات و حتی اگر پیام غیرفعال باشد. */
    fun showPreview(activity: Activity, config: WelcomeConfig) {
        show(activity, config)
    }

    fun show(activity: Activity, cfg: WelcomeConfig) {
        if (activity.isFinishing || activity.isDestroyed) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        content.findViewWithTag<View>(OVERLAY_TAG)?.let { content.removeView(it) }

        val handler = Handler(Looper.getMainLooper())
        val ui = WelcomeUi
        val surface = ui.surface(activity)
        val textColor = ui.text(activity)
        val accent = ui.accent(activity)

        val userTf = WelcomeFonts.userTypeface(activity)
        val dabireTf = WelcomeFonts.dabireTypeface(activity)

        val root = FrameLayout(activity).apply {
            tag = OVERLAY_TAG
            isClickable = true
            isFocusable = true
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            alpha = 0f
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(activity, 20), ui.dp(activity, 22), ui.dp(activity, 20), ui.dp(activity, 14))
            background = ui.rounded(activity, ui.withAlpha(surface, 245), 22, ui.withAlpha(accent, 90))
            isClickable = true // لمس روی کارت، پیام را نمی‌بندد
        }

        // ---------- آیکون برنامه (کم‌شفاف + افکت تصادفی) ----------
        val icon = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = activity.getString(R.string.app_name)
            try {
                setImageDrawable(activity.packageManager.getApplicationIcon(activity.packageName))
            } catch (_: Exception) {
            }
            alpha = WelcomeIconEffects.BASE_ALPHA
        }
        card.addView(icon, LinearLayout.LayoutParams(ui.dp(activity, 96), ui.dp(activity, 96)).apply {
            bottomMargin = ui.dp(activity, 14)
        })

        // ---------- سه جملهٔ خوش‌آمدگویی ----------
        val size = cfg.fontSizeSp.toFloat()

        fun line(value: String, tf: Typeface, rtl: Boolean): TextView = TextView(activity).apply {
            text = value
            typeface = tf
            textSize = size
            setTextColor(textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setLineSpacing(0f, 1.15f)
            setPadding(0, ui.dp(activity, 5), 0, ui.dp(activity, 5))
        }

        // جملهٔ فارسی و انگلیسی با فونت گوشی/فونت انتخابی کاربر؛ جملهٔ دبیره‌ای با فونت پیش‌فرض برنامه.
        // متن‌ها قابل ویرایش‌اند و {name} و {emoji} در آن‌ها با نام و ایموجی کاربر جایگزین می‌شود.
        val line1 = line(WelcomeSettings.render(cfg.textPersian, cfg.namePersian, cfg.emoji), userTf, true)
        val line2 = line(WelcomeSettings.render(cfg.textDabire, cfg.nameDabire, cfg.emoji), dabireTf, true)
        val line3 = line(WelcomeSettings.render(cfg.textLatin, cfg.nameLatin, cfg.emoji), userTf, false)

        val lines = listOf(line1, line2, line3)
        for (t in lines) {
            t.visibility = View.INVISIBLE // تا لحظهٔ شروع افکتِ خودش دیده نمی‌شود
            card.addView(t, LinearLayout.LayoutParams(-1, -2))
        }

        // ---------- گزینهٔ «نشان نده» ----------
        val divider = View(activity).apply {
            setBackgroundColor(ui.withAlpha(textColor, 40))
        }
        card.addView(divider, LinearLayout.LayoutParams(-1, ui.dp(activity, 1)).apply {
            topMargin = ui.dp(activity, 10)
        })

        val note = TextView(activity).apply {
            textSize = 12f
            setTextColor(accent)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            visibility = View.GONE
            setLineSpacing(0f, 1.15f)
            setPadding(0, ui.dp(activity, 6), 0, 0)
        }

        var dismissed = false
        val dismiss = Runnable {
            if (dismissed) return@Runnable
            dismissed = true
            root.animate().alpha(0f).setDuration(250).withEndAction {
                (root.parent as? ViewGroup)?.removeView(root)
            }.start()
        }

        val checkBox = CheckBox(activity).apply {
            text = "پیام خوش‌آمدگویی را به من نشان نده"
            textSize = 13f
            setTextColor(textColor)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            isChecked = !cfg.enabled
        }
        checkBox.setOnCheckedChangeListener { _, checked ->
            WelcomeSettings.setEnabled(activity, !checked)
            if (checked) {
                val msg = "پیام خوش‌آمدگویی غیرفعال شد. اگر خواستید دوباره فعالش کنید، " +
                    "از منوی اصلی به بخش «نام من و خوش‌آمدگویی» بروید و آن را روشن کنید."
                note.text = msg
                note.visibility = View.VISIBLE
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                // مهلت کافی برای خواندن پیام
                handler.removeCallbacks(dismiss)
                handler.postDelayed(dismiss, NOTE_REDISPLAY_MS)
            } else {
                note.text = "پیام خوش‌آمدگویی دوباره فعال شد."
                note.visibility = View.VISIBLE
            }
        }
        card.addView(checkBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 4) })
        card.addView(note, LinearLayout.LayoutParams(-1, -2))

        val margin = ui.dp(activity, 24)
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            setMargins(margin, margin, margin, margin)
        })

        // لمس بیرون از کارت = بستن زودهنگام
        root.setOnClickListener { handler.removeCallbacks(dismiss); dismiss.run() }

        content.addView(root, FrameLayout.LayoutParams(-1, -1))

        // ---------- شروع انیمیشن‌ها ----------
        val animator = WelcomeIconAnimator(icon)
        val lineAnimators = mutableListOf<Animator>()
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                animator.stop()
                lineAnimators.forEach { it.removeAllListeners(); it.cancel() }
                handler.removeCallbacksAndMessages(null)
            }
        })

        root.animate().alpha(1f).setDuration(250).start()

        // به هر جمله‌ای که افکتش روشن است یک افکت زیرنویسِ تصادفی (متفاوت از بقیه) داده می‌شود؛
        // جمله‌هایی که افکتشان خاموش است بدون افکت و بلافاصله نمایش داده می‌شوند.
        val fxOn = listOf(cfg.fxPersian, cfg.fxDabire, cfg.fxLatin)
        val effects = WelcomeTextEffects.pickDistinct(fxOn.count { it })
        var nextEffect = 0
        lines.forEachIndexed { i, t ->
            if (!fxOn[i]) {
                t.visibility = View.VISIBLE
                return@forEachIndexed
            }
            val fx = effects[nextEffect++]
            handler.postDelayed({
                if (dismissed) return@postDelayed
                WelcomeIconEffects.reset(t, 1f)
                val a = WelcomeTextEffects.build(t, fx)
                lineAnimators.add(a)
                a.start()
                t.visibility = View.VISIBLE
            }, 250L + i * 300L)
        }
        animator.start()

        handler.postDelayed(dismiss, cfg.durationSec * 1000L)
    }
}
