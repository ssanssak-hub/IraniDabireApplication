package com.example.persianfontkeyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.navigation.NavigationView
import java.util.WeakHashMap

/**
 * اعمال «تنظیمات منو اصلی» روی منوی کناری (NavigationView) برنامه.
 *
 * ▪ فقط روی همین منو اثر دارد؛ هیچ بخش دیگری از برنامه تغییر نمی‌کند.
 * ▪ منوی خود برنامه و آیتم‌هایش (شناسه‌ها، میانبرها و کلیک‌ها) همان‌طور که بود می‌ماند؛
 *   فقط ظاهر ردیف‌ها (اندازه، فونت، رنگ، آیکون و …) و مخفی بودن آیتم‌ها عوض می‌شود.
 * ▪ ردیف‌های منو را RecyclerView داخل NavigationView بازیافت می‌کند؛ برای همین استایل
 *   هنگام «اتصال هر ردیف به صفحه» اعمال می‌شود تا با اسکرول هم از بین نرود.
 */
object MainMenuStyler {

    private class Stock(
        val verticalPadding: Int,
        val iconTint: ColorStateList?,
        val textColor: ColorStateList?
    )

    /** وضعیت فعلیِ هر منو؛ null یعنی ظاهر پیش‌فرض برنامه. */
    private class Live(var mode: MainMenuMode?, var cfg: MainMenuConfig?) {
        var running = false
        var startMs = 0L
        /** ساعت انیمیشن (میلی‌ثانیه، با اعمال سرعت)؛ بعد از پایان زمان اجرا روی آخرین قاب می‌ماند. */
        var clockMs = 0L
        var ticker: Runnable? = null
        var drawer: DrawerLayout? = null
        var nav: View? = null
    }

    /** وضعیت افکت متنیِ در حال اجرا روی یک ردیف. */
    private class TextFx(val title: String) {
        var animator: Animator? = null
        var pending: Runnable? = null
        var cancelled = false
    }

    private val textFx = WeakHashMap<TextView, TextFx>()
    private val drawerHooks = WeakHashMap<DrawerLayout, Boolean>()

    private val stocks = WeakHashMap<NavigationView, Stock>()
    private val lives = WeakHashMap<RecyclerView, Live>()
    private val hooks = WeakHashMap<RecyclerView, RecyclerView.OnChildAttachStateChangeListener>()
    private val decorations = WeakHashMap<RecyclerView, RecyclerView.ItemDecoration>()

    /** پس از هر تغییر تنظیمات (یا هنگام ساخت صفحه) صدا زده می‌شود. */
    fun refresh(activity: Activity) {
        // ظاهر منو روی بخش‌های دیگری که کاربر تیک زده (مثل کادر متن صفحهٔ اصلی)
        MainMenuApply.onSettingsChanged(activity)
        val nv = activity.findViewById<NavigationView>(R.id.navigationView) ?: return
        apply(activity, nv, 0)
    }

    private fun apply(activity: Activity, nv: NavigationView, attempt: Int) {
        val stock = stocks.getOrPut(nv) {
            Stock(nv.itemVerticalPadding, nv.itemIconTintList, nv.itemTextColor)
        }
        val active = MainMenuSettings.activeConfig(activity)
        val mode = active?.first
        val cfg = active?.second

        // ۱) آیتم‌های مخفی‌شده
        val menu = nv.menu
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val name = MainMenuSettings.entryName(activity, item.itemId)
            val hide = cfg != null && name != null &&
                name in cfg.hiddenItems && name !in MainMenuSettings.PROTECTED_ITEMS
            if (item.isVisible == hide) item.isVisible = !hide
        }

        // ۲) فاصلهٔ ردیف‌ها
        nv.itemVerticalPadding = stock.verticalPadding +
            if (cfg == null) 0 else WelcomeUi.dp(activity, cfg.itemPaddingDp)

        // ۳) رنگ‌های سراسری منو (رنگ متن و آیکون)؛ حالت‌های گرادیانی در خود ردیف‌ها اعمال می‌شوند
        when {
            cfg == null || cfg.colorMode == MenuColorMode.THEME_SYNC -> {
                nv.itemTextColor = stock.textColor
                nv.itemIconTintList = stock.iconTint
            }
            cfg.colorMode == MenuColorMode.SOLID -> {
                nv.itemTextColor = ColorStateList.valueOf(cfg.solidColor)
                nv.itemIconTintList = ColorStateList.valueOf(cfg.solidColor)
            }
            else -> {
                val first = gradientColors(cfg).first()
                nv.itemTextColor = ColorStateList.valueOf(first)
                nv.itemIconTintList = ColorStateList.valueOf(first)
            }
        }

        // ۴) ردیف‌ها
        val rv = recyclerOf(nv)
        if (rv == null) {
            // ممکن است منو هنوز ساخته نشده باشد؛ چند بار دیگر تلاش می‌کنیم.
            if (attempt < 5) nv.post { apply(activity, nv, attempt + 1) }
            return
        }
        val live = lives.getOrPut(rv) { Live(null, null) }
        stopAnim(rv)
        live.mode = mode
        live.cfg = cfg
        live.clockMs = 0L
        installHook(rv)
        installPenDecoration(rv)
        restyleChildren(rv)
        rv.invalidateItemDecorations()

        // منوی متحرک: با باز شدن منو شروع و با بسته شدن متوقف می‌شود
        val drawer = activity.findViewById<DrawerLayout>(R.id.drawerLayout)
        live.drawer = drawer
        live.nav = nv
        if (drawer != null) {
            installDrawerHook(drawer, nv)
            if (drawer.isDrawerOpen(nv)) startAnim(rv)
        }
    }

    private fun installDrawerHook(drawer: DrawerLayout, nv: NavigationView) {
        if (drawerHooks.containsKey(drawer)) return
        drawerHooks[drawer] = true
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {
                if (drawerView === nv && slideOffset > 0f) recyclerOf(nv)?.let { startAnim(it) }
            }

            override fun onDrawerOpened(drawerView: View) {
                if (drawerView === nv) recyclerOf(nv)?.let { startAnim(it) }
            }

            override fun onDrawerClosed(drawerView: View) {
                if (drawerView === nv) recyclerOf(nv)?.let { stopAnim(it) }
            }
        })
    }

    // ------------------------------------------------------------------
    // انیمیشن منوی متحرک
    // ------------------------------------------------------------------

    private fun startAnim(rv: RecyclerView) {
        val live = lives[rv] ?: return
        val cfg = live.cfg ?: return
        if (live.mode != MainMenuMode.ANIMATED) return
        if (!MainMenuEffects.isAnimated(cfg.effectId) && !MainMenuEffects.isAnimated(cfg.textEffectId)) return
        if (live.running) return
        live.running = true
        live.startMs = SystemClock.uptimeMillis()
        live.clockMs = 0L
        for (i in 0 until rv.childCount) {
            val row = rv.getChildAt(i)
            val tv = firstTextView(row) ?: continue
            startTextFx(rv, live, tv, rv.getChildAdapterPosition(row).coerceAtLeast(0))
        }
        val tick = object : Runnable {
            override fun run() {
                if (!live.running) return
                val elapsed = SystemClock.uptimeMillis() - live.startMs
                val limit = cfg.durationSec * 1000L
                if (limit > 0L && elapsed > limit) {
                    stopAnim(rv)
                    return
                }
                live.clockMs = elapsed * cfg.speedPercent / 100L
                rv.invalidate()
                rv.postDelayed(this, 50L)
            }
        }
        live.ticker = tick
        rv.post(tick)
    }

    private fun stopAnim(rv: RecyclerView) {
        val live = lives[rv] ?: return
        val wasRunning = live.running
        live.running = false
        live.ticker?.let { rv.removeCallbacks(it) }
        live.ticker = null
        for (i in 0 until rv.childCount) firstTextView(rv.getChildAt(i))?.let { stopTextFx(it) }
        if (wasRunning) rv.invalidate()
    }

    private fun startTextFx(rv: RecyclerView, live: Live, tv: TextView, position: Int) {
        val cfg = live.cfg ?: return
        val fx = MainMenuEffects.subtitleOf(cfg.textEffectId) ?: return
        stopTextFx(tv)
        val state = TextFx(tv.text?.toString().orEmpty())
        textFx[tv] = state
        val gap = (1500L * 100L / cfg.speedPercent.coerceAtLeast(1)).coerceIn(300L, 6000L)

        fun launch(first: Boolean) {
            if (state.cancelled || !live.running || !tv.isAttachedToWindow) return
            tv.text = state.title
            WelcomeIconEffects.reset(tv, 1f)
            val a = WelcomeTextEffects.build(tv, fx)
            if (first) a.startDelay = position * 70L
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (state.cancelled) return
                    val r = Runnable { launch(false) }
                    state.pending = r
                    tv.postDelayed(r, gap)
                }
            })
            state.animator = a
            a.start()
        }
        launch(true)
    }

    private fun stopTextFx(tv: TextView) {
        val state = textFx.remove(tv) ?: return
        state.cancelled = true
        state.pending?.let { tv.removeCallbacks(it) }
        state.animator?.cancel()
        tv.text = state.title
        WelcomeIconEffects.reset(tv, 1f)
    }

    private fun recyclerOf(nv: NavigationView): RecyclerView? {
        for (i in 0 until nv.childCount) {
            val child = nv.getChildAt(i)
            if (child is RecyclerView) return child
        }
        return null
    }

    private fun installHook(rv: RecyclerView) {
        if (hooks.containsKey(rv)) return
        val listener = object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                styleRow(rv, view)
            }

            override fun onChildViewDetachedFromWindow(view: View) {
                firstTextView(view)?.let { stopTextFx(it) }
            }
        }
        rv.addOnChildAttachStateChangeListener(listener)
        hooks[rv] = listener
    }

    private fun restyleChildren(rv: RecyclerView) {
        for (i in 0 until rv.childCount) styleRow(rv, rv.getChildAt(i))
    }

    private fun styleRow(rv: RecyclerView, row: View) {
        val live = lives[rv] ?: return
        val tv = firstTextView(row) ?: return
        val position = rv.getChildAdapterPosition(row).coerceAtLeast(0)
        stopTextFx(tv)
        styleText(rv.context, tv, live.cfg, position)
        if (!live.running) {
            val nav = live.nav
            if (nav != null && live.drawer?.isDrawerOpen(nav) == true) startAnim(rv)
        } else {
            startTextFx(rv, live, tv, position)
        }
    }

    private fun firstTextView(v: View): TextView? {
        if (v is TextView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val found = firstTextView(v.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    // ------------------------------------------------------------------
    // قلم طراحی آزاد زیر آیتم‌ها
    // ------------------------------------------------------------------

    private fun installPenDecoration(rv: RecyclerView) {
        if (decorations.containsKey(rv)) return
        val deco = object : RecyclerView.ItemDecoration() {
            // روی ردیف‌ها کشیده می‌شود تا پس‌زمینهٔ ردیف آن را نپوشاند؛ خط در حاشیهٔ پایین ردیف است و روی متن نمی‌افتد.
            override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                drawPens(c, parent)
            }
        }
        rv.addItemDecoration(deco)
        decorations[rv] = deco
    }

    private fun drawPens(c: Canvas, parent: RecyclerView) {
        val cfg = lives[parent]?.cfg ?: return
        if (!cfg.effectId.startsWith(MainMenuSettings.PREFIX_PEN)) return
        val ctx = parent.context
        val pen = MainMenuEffects.penOf(ctx, cfg.effectId) ?: return
        val d = ctx.resources.displayMetrics.density
        val live = lives[parent]
        val clock = if (live?.mode == MainMenuMode.ANIMATED) live.clockMs else -1L
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.height <= 0) continue
            if (firstTextView(child) == null) continue
            val pos = parent.getChildAdapterPosition(child).coerceAtLeast(0)
            MainMenuEffects.drawPenUnderline(
                c, pen, accentColor(ctx, cfg, pos),
                child.left + 14f * d, child.right - 14f * d,
                child.bottom - 5f * d + child.translationY, 2.6f * d, pos * 31 + 7, clock
            )
        }
    }

    /** رنگ اصلی ردیف شمارهٔ [position]؛ برای جلوه‌ها (درخشش، قلم زیر آیتم و …). */
    fun accentColor(context: Context, cfg: MainMenuConfig, position: Int = 0): Int =
        when (cfg.colorMode) {
            MenuColorMode.THEME_SYNC -> ThemeManager.themeColor(context, R.attr.appPrimary)
            MenuColorMode.SOLID -> cfg.solidColor
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE ->
                rotated(gradientColors(cfg), position).first()
        }

    // ------------------------------------------------------------------
    // استایل یک متن (هم برای ردیف‌های منو، هم برای پیش‌نمایش در تنظیمات)
    // ------------------------------------------------------------------

    /** رنگ‌های گرادیان برای حالت‌های «رنگین‌کمان» و «پالت»؛ در بقیهٔ حالت‌ها یک رنگ ساده. */
    fun gradientColors(cfg: MainMenuConfig): IntArray = when (cfg.colorMode) {
        MenuColorMode.RAINBOW -> FreeDesignColors.rainbowStops()
        MenuColorMode.PALETTE -> FreeDesignColors.palette(cfg.paletteId).colors.copyOf()
        MenuColorMode.SOLID -> intArrayOf(cfg.solidColor, cfg.solidColor)
        MenuColorMode.THEME_SYNC -> intArrayOf(0, 0)
    }

    private fun rotated(colors: IntArray, shift: Int): IntArray {
        if (colors.size < 2) return colors
        val n = colors.size
        return IntArray(n) { colors[(it + shift) % n] }
    }

    /**
     * استایل [cfg] را روی [tv] می‌نشاند. اگر [cfg] تهی باشد، فقط آثار جلوه‌های قبلی پاک می‌شود
     * (اندازه و فونت پیش‌فرض را خود منو هنگام اتصال ردیف برمی‌گرداند).
     *
     * @param position شمارهٔ ردیف؛ برای تغییر رنگ هر ردیف در حالت‌های گرادیانی.
     */
    fun styleText(context: Context, tv: TextView, cfg: MainMenuConfig?, position: Int) {
        // پاک‌کردن آثار قبلی (ردیف‌ها بازیافت می‌شوند)
        tv.paint.shader = null
        tv.setShadowLayer(0f, 0f, 0f, 0)
        MainMenuEffects.clearTextEffects(tv)

        if (cfg == null) return

        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, cfg.textSizeSp)
        val base = if (cfg.fontFile.isNullOrBlank()) Typeface.DEFAULT
        else FontManager.createTypeface(context, cfg.fontFile)
        tv.setTypeface(base, if (cfg.bold) Typeface.BOLD else Typeface.NORMAL)

        when (cfg.colorMode) {
            MenuColorMode.THEME_SYNC ->
                tv.setTextColor(ThemeManager.themeColor(context, R.attr.appText))
            MenuColorMode.SOLID ->
                tv.setTextColor(cfg.solidColor)
            MenuColorMode.RAINBOW, MenuColorMode.PALETTE -> {
                val colors = rotated(gradientColors(cfg), position)
                tv.setTextColor(colors.first())
                val width = tv.paint.measureText(tv.text?.toString().orEmpty()).coerceAtLeast(1f)
                tv.paint.shader = LinearGradient(
                    0f, 0f, width, 0f, colors, null, Shader.TileMode.CLAMP
                )
                tintIcon(tv, colors.first())
            }
        }

        val density = context.resources.displayMetrics.density
        if (cfg.textEffectId.startsWith(MainMenuSettings.PREFIX_TEXT)) {
            MainMenuEffects.applyTextEffect(tv, cfg.textEffectId, accentColor(context, cfg, position), density)
        }
        MainMenuEffects.applySubtitleLook(tv, cfg, density)

        if (!cfg.showIcons) {
            tv.setCompoundDrawablesRelative(null, null, null, null)
        }
        tv.invalidate()
    }

    private fun tintIcon(tv: TextView, color: Int) {
        tv.compoundDrawablesRelative.getOrNull(0)?.setTint(color)
    }
}
