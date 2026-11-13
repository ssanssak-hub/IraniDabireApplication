package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.ObjectAnimator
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
import android.view.animation.LinearInterpolator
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
 * آیکون برنامه با افکت‌های تصادفیِ خود اپلیکیشن (کم‌شفاف) حرکت می‌کند و زیرش تا پنج جمله
 * (فارسی، دبیرهٔ ایرانی، انگلیسی، پارسی باستان، پهلوی کتابی؛ به انتخاب کاربر) با نام کاربر نمایش داده می‌شود. بعد از [WelcomeConfig.durationSec]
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

        fun tag(value: String): TextView = TextView(activity).apply {
            text = value
            textSize = 10.5f
            setTextColor(ui.withAlpha(accent, 200))
            gravity = Gravity.CENTER
            textDirection = AppLang.textDirection
            setPadding(ui.dp(activity, 10), ui.dp(activity, 1), ui.dp(activity, 10), ui.dp(activity, 1))
            background = ui.rounded(activity, ui.withAlpha(accent, 28), 10)
        }

        // پنج جمله: فارسی، دبیرهٔ ایرانی، لاتین، پارسی باستان، پهلوی کتابی.
        // جمله‌های فارسی و انگلیسی با فونت گوشی/فونت انتخابی کاربر؛ جمله‌های دبیره‌ای (ایرانی، پارسی باستان،
        // پهلوی) با فونت پیش‌فرض برنامه. {name} و {emoji} در هر جمله با نام و ایموجی جایگزین می‌شود.
        class LineSpec(
            val label: String, val text: String, val tf: Typeface, val rtl: Boolean,
            val fx: Boolean, val visible: Boolean
        )

        val allSpecs = listOf(
            LineSpec(AppLang.t("فارسی", "Persian"), WelcomeSettings.render(cfg.textPersian, cfg.namePersian, cfg.emoji),
                userTf, true, cfg.fxPersian, cfg.showPersian),
            LineSpec(AppLang.t("دبیرهٔ ایرانی", "Iranian Script"), WelcomeSettings.render(cfg.textDabire, cfg.nameDabire, cfg.emoji),
                dabireTf, true, cfg.fxDabire, cfg.showDabire),
            LineSpec("English", WelcomeSettings.render(cfg.textLatin, cfg.nameLatin, cfg.emoji),
                userTf, false, cfg.fxLatin, cfg.showLatin),
            LineSpec(AppLang.t("پارسی باستان", "Old Persian"), WelcomeSettings.render(cfg.textOldPersian, cfg.nameOldPersian, cfg.emoji),
                dabireTf, false, cfg.fxOldPersian, cfg.showOldPersian),
            LineSpec(AppLang.t("پهلوی کتابی", "Book Pahlavi"), WelcomeSettings.render(cfg.textPahlavi, cfg.namePahlavi, cfg.emoji),
                dabireTf, true, cfg.fxPahlavi, cfg.showPahlavi)
        ).filter { it.visible } +
            // خط‌های دلخواه (زبان و خط به انتخاب کاربر) همیشه با فونت پیش‌فرض برنامه
            cfg.customLines.filter { it.enabled && it.text.isNotBlank() }.map { cl ->
                val sc = WelcomeScripts.byKey(cl.scriptKey)
                LineSpec(
                    WelcomeScripts.labelOf(cl),
                    WelcomeSettings.render(cl.text, cl.name.ifBlank { cfg.namePersian }, cfg.emoji),
                    dabireTf, sc?.rtl ?: false, cl.fx, true
                )
            }
        val specs = allSpecs
            // اگر کاربر همهٔ خط‌ها را خاموش کرده باشد، دست‌کم جملهٔ فارسی نشان داده می‌شود.
            .ifEmpty {
                listOf(
                    LineSpec(AppLang.t("فارسی", "Persian"), WelcomeSettings.render(cfg.textPersian, cfg.namePersian, cfg.emoji),
                        userTf, true, cfg.fxPersian, true)
                )
            }

        val lines = ArrayList<TextView>()
        val tags = ArrayList<TextView>()
        for (sp in specs) {
            val t = line(sp.text, sp.tf, sp.rtl)
            t.visibility = View.INVISIBLE // تا لحظهٔ شروع افکتِ خودش دیده نمی‌شود
            lines.add(t)
            val lab = tag(sp.label)
            lab.visibility = View.INVISIBLE
            tags.add(lab)
            if (cfg.showLabels) {
                card.addView(lab, LinearLayout.LayoutParams(-2, -2).apply {
                    topMargin = ui.dp(activity, 4)
                    gravity = Gravity.CENTER_HORIZONTAL
                })
            }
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
            textDirection = AppLang.textDirection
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
            text = AppLang.t("پیام خوش‌آمدگویی را به من نشان نده", "Don't show me the welcome message")
            textSize = 13f
            setTextColor(textColor)
            layoutDirection = AppLang.layoutDirection
            textDirection = AppLang.textDirection
            isChecked = !cfg.enabled
        }
        checkBox.setOnCheckedChangeListener { _, checked ->
            WelcomeSettings.setEnabled(activity, !checked)
            if (checked) {
                val msg = AppLang.t("پیام خوش‌آمدگویی غیرفعال شد. اگر خواستید دوباره فعالش کنید، ", "The welcome message was disabled. If you want to enable it again, ") +
                    AppLang.t("از منوی اصلی به بخش «نام من و خوش‌آمدگویی» بروید و آن را روشن کنید.", "go to “My name and welcome” in the main menu and turn it on.")
                note.text = msg
                note.visibility = View.VISIBLE
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                // مهلت کافی برای خواندن پیام
                handler.removeCallbacks(dismiss)
                handler.postDelayed(dismiss, NOTE_REDISPLAY_MS)
            } else {
                note.text = AppLang.t("پیام خوش‌آمدگویی دوباره فعال شد.", "The welcome message was enabled again.")
                note.visibility = View.VISIBLE
            }
        }
        card.addView(checkBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(activity, 4) })
        card.addView(note, LinearLayout.LayoutParams(-1, -2))

        // ---------- نوار زمانِ باقی‌مانده ----------
        val bar = View(activity).apply {
            background = ui.rounded(activity, ui.withAlpha(accent, 170), 2)
            pivotX = 0f
            visibility = if (cfg.showProgress) View.VISIBLE else View.GONE
        }
        card.addView(bar, LinearLayout.LayoutParams(-1, ui.dp(activity, 3)).apply {
            topMargin = ui.dp(activity, 8)
        })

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
        val fxOn = specs.map { it.fx }
        val effects = WelcomeTextEffects.pickDistinct(fxOn.count { it })
        var nextEffect = 0
        lines.forEachIndexed { i, t ->
            val fx = if (fxOn[i]) effects.getOrNull(nextEffect++) ?: effects.firstOrNull() else null
            if (fx == null) {
                t.visibility = View.VISIBLE
                tags[i].visibility = View.VISIBLE
                return@forEachIndexed
            }
            handler.postDelayed({
                if (dismissed) return@postDelayed
                WelcomeIconEffects.reset(t, 1f)
                val a = WelcomeTextEffects.build(t, fx)
                lineAnimators.add(a)
                a.start()
                t.visibility = View.VISIBLE
                tags[i].visibility = View.VISIBLE
            }, 250L + i * 300L)
        }
        if (cfg.showProgress) {
            val pa = ObjectAnimator.ofFloat(bar, "scaleX", 1f, 0f).apply {
                duration = cfg.durationSec * 1000L
                interpolator = LinearInterpolator()
            }
            lineAnimators.add(pa)
            pa.start()
        }
        animator.start()

        handler.postDelayed(dismiss, cfg.durationSec * 1000L)
    }
}
