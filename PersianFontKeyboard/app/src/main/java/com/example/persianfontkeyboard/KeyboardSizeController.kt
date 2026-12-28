package com.example.persianfontkeyboard

import android.app.Activity
import android.graphics.Color
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * تغییر ابعاد کیبورد اپلیکیشن در صفحهٔ اصلی (مثل حالت یک‌دستی کیبوردهای اندروید، ولی پیشرفته‌تر):
 *
 *  • کشیدن دستگیرهٔ بالای کیبورد: بالا/پایین = ارتفاع، چپ/راست = عرض (هر بار فقط یک محور، تا لرزش انگشت
 *    ابعاد را خراب نکند). هنگام کشیدن، ابعاد به مقادیر گرد (۳۰٪، ۴۰٪، ۵۰٪ …) می‌چسبند و گوشی کمی می‌لرزد.
 *  • دوبار لمس دستگیره: جابه‌جایی سریع بین «اندازهٔ پیش‌فرض» و «اندازهٔ دلخواه قبلی».
 *  • اندازه‌های آماده (فشرده / متعادل / بزرگ) در پنجرهٔ تنظیمات.
 *  • جای کیبورد: چپ / وسط / راست (در حالت افقی، کنار کادر متن در سمت چپ یا راست صفحه می‌نشیند).
 *  • چیدمان خودکار: تعداد ستون‌ها و ارتفاع کلیدها با عرض تازه هماهنگ می‌شود ([CustomKeyboardView.setSizing]).
 *  • قفل: وقتی روشن است کشیدن، دکمه‌ها و اسلایدرهای تنظیمات هیچ تغییری نمی‌دهند.
 *  • نوار کنترل بعد از چند ثانیه بی‌کاری به یک خط نازک جمع می‌شود و با لمس دوباره باز می‌شود.
 *
 * هیچ‌چیز در [MainActivity] یا فایل‌های XML عوض نشده؛ این کنترلر با [KeyboardSizeHook] به صفحهٔ اصلی وصل می‌شود
 * و نوار کنترل را خودش بالای کیبورد می‌گذارد.
 * ارتفاع پیش‌فرض کیبورد در حالت عمودی ۳۰٪ است ([DEFAULT_VERTICAL_HEIGHT_PCT]) تا کادر متن جای بیشتری داشته باشد.
 * پنل کیبورد در حالت عمودی زیر کادر متن و در حالت افقی کنار آن است؛ هر دو حالت پشتیبانی می‌شوند.
 */
class KeyboardSizeController(
    private val activity: Activity,
    private val panel: LinearLayout,
    private val keyboard: CustomKeyboardView
) {

    val settings = KeyboardSizeSettings(activity)

    /** true: پنل زیر کادر متن است (حالت عمودی)؛ false: کنار آن است (حالت افقی). */
    var isVertical: Boolean = true
        private set

    private val density = activity.resources.displayMetrics.density

    private fun dp(v: Float): Int = (v * density).roundToInt()

    private var attached = false
    private var parent: LinearLayout? = null

    // مشخصات اصلی پنل در layout؛ با «بازنشانی» یا نبود تنظیم کاربر به همین برمی‌گردد
    private var origWidth = ViewGroup.LayoutParams.MATCH_PARENT
    private var origHeight = 0
    private var origWeight = 1f
    private var origGravity = -1
    private var origIndex = 0

    /** فرزندهای اصلی پنل (کیبورد، نوار میانبر…) و نوار کنترل ما؛ هر چیز دیگر (مثلاً پنل ایموجی) «اضافی» است. */
    private val knownChildren = ArrayList<View>()

    private var bar: LinearLayout? = null
    private var btnLeft: TextView? = null
    private var btnCenter: TextView? = null
    private var btnRight: TextView? = null
    private var btnLock: TextView? = null
    private var grip: TextView? = null
    private val barChips = ArrayList<View>()
    private var accent = 0xFF1E88E5.toInt()

    private var layoutListener: View.OnLayoutChangeListener? = null
    private var lastParentW = -1
    private var lastParentH = -1

    // ---- نوار جمع‌شونده ----
    private var collapsed = false
    private val collapseRunnable = Runnable { setCollapsed(true) }

    // ---- وضعیت کشیدن ----
    private var dragging = false
    private var dragMoved = false
    private var dragAxis = AXIS_NONE
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragStartW = 0
    private var dragStartH = 0
    private var dragSign = 1f
    private var lastSnap = -1f
    private var lastTapAt = 0L

    /** نمایهٔ در حال ویرایش هنگام کشیدن؛ با رها کردن انگشت یک‌بار ذخیره می‌شود. */
    private var liveProfile: KeyboardSizeSettings.Profile? = null

    /** اندازهٔ دلخواهِ قبل از «برگشت به پیش‌فرض» با دوبار لمس؛ برای برگرداندن دوباره. */
    private var stashedProfile: KeyboardSizeSettings.Profile? = null

    private var lastLockedToast = 0L

    // ------------------------------------------------------------------ اتصال

    fun attach() {
        if (attached) return
        val par = panel.parent as? LinearLayout ?: return
        val lp = panel.layoutParams as? LinearLayout.LayoutParams ?: return

        parent = par
        isVertical = par.orientation == LinearLayout.VERTICAL
        origWidth = lp.width
        origHeight = lp.height
        origWeight = lp.weight
        origGravity = lp.gravity
        origIndex = par.indexOfChild(panel)
        for (i in 0 until panel.childCount) knownChildren.add(panel.getChildAt(i))

        val b = buildBar()
        knownChildren.add(b)
        panel.addView(
            b, 0,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        // با عوض شدن اندازهٔ والد (چرخش، چندپنجره‌ای، بسته‌شدن کیبورد گوشی) درصدها دوباره به پیکسل تبدیل می‌شوند
        val ll = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val w = right - left
            val h = bottom - top
            if (w != lastParentW || h != lastParentH) {
                lastParentW = w
                lastParentH = h
                panel.post { applyLayout() }
            }
        }
        layoutListener = ll
        par.addOnLayoutChangeListener(ll)

        // وقتی پنل ایموجی/استیکر داخل پنل کیبورد می‌آید یا می‌رود، حداقل ارتفاع لازم برایش تأمین می‌شود
        panel.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(p: View?, child: View?) {
                panel.post {
                    applyLayout()
                    refreshBar()
                }
            }

            override fun onChildViewRemoved(p: View?, child: View?) {
                panel.post {
                    applyLayout()
                    refreshBar()
                }
            }
        })

        // راه دوم باز کردن تنظیمات (وقتی نوار پنهان است): نگه داشتن دکمهٔ «بستن/استفاده از کیبورد اپلیکیشن»
        activity.findViewById<View>(R.id.btnToggleAppKeyboard)?.setOnLongClickListener {
            openDialog()
            true
        }

        attached = true
        refreshBar()
        scheduleCollapse()
        panel.post { applyLayout() }
        showHintOnce()
    }

    fun detach() {
        if (!attached) return
        attached = false
        panel.removeCallbacks(collapseRunnable)
        layoutListener?.let { parent?.removeOnLayoutChangeListener(it) }
        layoutListener = null
        panel.setOnHierarchyChangeListener(null)
    }

    /** تنظیمات را دوباره روی صفحه اعمال می‌کند (مثلاً پس از برگشتن از صفحهٔ دیگر). */
    fun refresh() {
        panel.post {
            applyLayout()
            refreshBar()
        }
    }

    fun openDialog() {
        KeyboardSizeDialog.show(activity, this)
    }

    /** اولین بار که کیبورد دیده می‌شود، یک راهنمای کوتاه می‌دهد. */
    private fun showHintOnce() {
        if (settings.hintShown) return
        panel.postDelayed({
            if (attached && panel.isShown && !settings.hintShown) {
                settings.hintShown = true
                Toast.makeText(
                    activity,
                    AppLang.t(
                        "ابعاد کیبورد را با دستگیرهٔ بالای آن عوض کنید؛ دوبار لمس: برگشت به اندازهٔ پیش‌فرض",
                        "Resize the keyboard with the handle above it; double-tap it to return to the default size"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }, 1500L)
    }

    // ------------------------------------------------------------------ فرمان‌ها (با رعایت قفل)

    fun setWidthPct(pct: Float) {
        if (blockedByLock()) return
        val par = parent ?: return
        if (par.width <= 0) return
        val lim = limits(par)
        val px = (pct / 100f * par.width).roundToInt().coerceIn(lim.minW, lim.maxW)
        val p = settings.profile(isVertical)
        p.widthPct = px * 100f / par.width
        settings.save(isVertical, p)
        applyLayout()
    }

    fun setHeightPct(pct: Float) {
        if (blockedByLock()) return
        val par = parent ?: return
        if (par.height <= 0) return
        val lim = limits(par)
        val px = (pct / 100f * par.height).roundToInt().coerceIn(lim.minH, lim.maxH)
        val p = settings.profile(isVertical)
        p.heightPct = px * 100f / par.height
        settings.save(isVertical, p)
        applyLayout()
    }

    fun setAlignment(align: Int) {
        if (blockedByLock()) return
        val p = settings.profile(isVertical)
        p.align = align.coerceIn(KeyboardSizeSettings.ALIGN_LEFT, KeyboardSizeSettings.ALIGN_RIGHT)
        settings.save(isVertical, p)
        applyLayout()
        refreshBar()
    }

    fun setKeyScale(scale: Float) {
        if (blockedByLock()) return
        settings.keyScale = scale
        applyLayout()
    }

    fun setAutoFit(on: Boolean) {
        if (blockedByLock()) return
        settings.autoFit = on
        applyLayout()
    }

    /** نمایش یا پنهان‌کردن نوار کنترل؛ این یک ترجیح ظاهری است و با قفل ابعاد منع نمی‌شود. */
    fun setShowBar(on: Boolean) {
        settings.showBar = on
        refreshBar()
    }

    /** جمع‌شدن خودکار نوار کنترل؛ یک ترجیح ظاهری است و با قفل ابعاد منع نمی‌شود. */
    fun setAutoCollapse(on: Boolean) {
        settings.autoCollapse = on
        if (on) {
            scheduleCollapse()
        } else {
            panel.removeCallbacks(collapseRunnable)
            setCollapsed(false)
        }
    }

    fun setLocked(on: Boolean) {
        settings.locked = on
        refreshBar()
        Toast.makeText(
            activity,
            if (on) AppLang.t("ابعاد کیبورد قفل شد؛ تا خودتان قفل را باز نکنید تغییر نمی‌کند.", "Keyboard size locked; it won't change until you unlock it.")
            else AppLang.t("قفل ابعاد باز شد؛ حالا می‌توانید کیبورد را تغییر دهید.", "Size unlocked; you can now resize the keyboard."),
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * اندازهٔ آماده: ۰ = فشرده، ۱ = متعادل، ۲ = بزرگ.
     * عمودی: ارتفاع ۳۰/۴۰/۵۵٪ با عرض کامل؛ افقی: عرض ۴۰/۵۲/۶۲٪ با ارتفاع کامل. اندازهٔ کلیدها هم هماهنگ می‌شود.
     */
    fun applyPreset(index: Int) {
        if (blockedByLock()) return
        val i = index.coerceIn(0, 2)
        val p = settings.profile(isVertical)
        if (isVertical) {
            p.widthPct = 100f
            p.heightPct = when (i) {
                0 -> 30f
                1 -> 40f
                else -> 55f
            }
        } else {
            p.widthPct = when (i) {
                0 -> 40f
                1 -> 52f
                else -> 62f
            }
            p.heightPct = 100f
        }
        settings.keyScale = when (i) {
            0 -> 0.9f
            1 -> 1f
            else -> 1.15f
        }
        settings.save(isVertical, p)
        liveProfile = null
        applyLayout()
        refreshBar()
    }

    /** ابعاد و جای کیبورد این جهت و اندازهٔ کلیدها را به پیش‌فرض برمی‌گرداند. */
    fun reset() {
        if (blockedByLock()) return
        settings.resetProfile(isVertical)
        settings.keyScale = KeyboardSizeSettings.DEFAULT_KEY_SCALE
        liveProfile = null
        applyLayout()
        refreshBar()
    }

    /** دوبار لمس دستگیره: بین «اندازهٔ پیش‌فرض» و «اندازهٔ دلخواهِ قبلی» جابه‌جا می‌شود. */
    private fun toggleDefaultSize() {
        if (blockedByLock()) return
        val cur = settings.profile(isVertical)
        if (cur.isCustom) {
            stashedProfile = cur
            // جای کیبورد (چپ/وسط/راست) حفظ می‌شود؛ فقط عرض و ارتفاع به پیش‌فرض برمی‌گردد
            settings.save(isVertical, KeyboardSizeSettings.Profile(align = cur.align))
            Toast.makeText(
                activity,
                AppLang.t("اندازهٔ پیش‌فرض", "Default size"),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            val back = stashedProfile ?: return
            settings.save(isVertical, back)
            Toast.makeText(
                activity,
                AppLang.t("اندازهٔ دلخواه شما", "Your custom size"),
                Toast.LENGTH_SHORT
            ).show()
        }
        applyLayout()
        refreshBar()
    }

    /** اگر قفل باشد پیام می‌دهد و true برمی‌گرداند. */
    private fun blockedByLock(): Boolean {
        if (!settings.locked) return false
        notifyLocked()
        return true
    }

    fun notifyLocked() {
        val now = SystemClock.uptimeMillis()
        if (now - lastLockedToast < 1500L) return
        lastLockedToast = now
        Toast.makeText(
            activity,
            AppLang.t("ابعاد کیبورد قفل است؛ برای تغییر، اول قفل را باز کنید.", "Keyboard size is locked; unlock it first to change it."),
            Toast.LENGTH_SHORT
        ).show()
    }

    // ------------------------------------------------------------------ مقدارهای نمایشی برای دیالوگ

    fun widthRange(): IntRange = if (isVertical) 35..100 else 25..75

    fun heightRange(): IntRange = if (isVertical) 15..75 else 30..100

    fun alignForUi(): Int = settings.profile(isVertical).align

    fun widthPctForUi(): Float {
        val stored = settings.profile(isVertical).widthPct
        if (stored > 0f) return stored
        val par = parent
        if (par != null && par.width > 0 && panel.width > 0) return panel.width * 100f / par.width
        return if (isVertical) 100f else DEFAULT_LANDSCAPE_WIDTH_PCT
    }

    fun heightPctForUi(): Float {
        val stored = settings.profile(isVertical).heightPct
        if (stored > 0f) return stored
        val par = parent
        if (par != null && par.height > 0 && panel.height > 0) return panel.height * 100f / par.height
        return if (isVertical) DEFAULT_VERTICAL_HEIGHT_PCT else 100f
    }

    // ------------------------------------------------------------------ اعمال چیدمان

    private class Limits(val minW: Int, val maxW: Int, val minH: Int, val maxH: Int)

    private fun activeProfile(): KeyboardSizeSettings.Profile =
        liveProfile ?: settings.profile(isVertical)

    private fun hasExtraChild(): Boolean {
        for (i in 0 until panel.childCount) {
            if (!knownChildren.contains(panel.getChildAt(i))) return true
        }
        return false
    }

    /** کمینه و بیشینهٔ مجاز عرض/ارتفاع پنل؛ تا کادر متن و کلیدها هیچ‌وقت له یا از صفحه بیرون نزنند. */
    private fun limits(par: LinearLayout): Limits {
        if (isVertical) {
            val maxW = par.width
            val minW = min(max(dp(150f), (par.width * 0.35f).roundToInt()), maxW)
            var others = 0
            for (i in 0 until par.childCount) {
                val c = par.getChildAt(i)
                if (c === panel || c.visibility == View.GONE) continue
                val mlp = c.layoutParams as? ViewGroup.MarginLayoutParams
                val margins = (mlp?.topMargin ?: 0) + (mlp?.bottomMargin ?: 0)
                others += if (c.id == R.id.textEditorFrame) margins + dp(MIN_EDITOR_DP) else c.height + margins
            }
            val maxH = max(par.height - others, dp(MIN_PANEL_DP))
            val minH = min(dp(MIN_PANEL_DP), maxH)
            return Limits(minW, maxW, minH, maxH)
        }
        val maxW = max(par.width - dp(180f), dp(150f))
        val minW = min(max(dp(150f), (par.width * 0.25f).roundToInt()), maxW)
        val maxH = par.height
        val minH = min(dp(150f), maxH)
        return Limits(minW, maxW, minH, maxH)
    }

    private fun applyLayout() {
        if (!attached) return
        val par = parent ?: return
        val lp = panel.layoutParams as? LinearLayout.LayoutParams ?: return
        val prof = activeProfile()

        // چیدمان خودکار فقط وقتی کاربر ابعاد یا اندازهٔ کلید را دلخواه کرده فعال است؛ وگرنه رفتار قبلی حفظ می‌شود
        keyboard.setSizing(
            settings.autoFit && (prof.isCustom || settings.keyScale != 1f),
            settings.keyScale
        )

        if (par.width <= 0 || par.height <= 0) return

        val lim = limits(par)
        var w = origWidth
        var h = origHeight
        var weight = origWeight
        var gravity = origGravity

        if (isVertical) {
            if (prof.widthPct > 0f && prof.widthPct < FULL_PCT) {
                w = (prof.widthPct / 100f * par.width).roundToInt().coerceIn(lim.minW, lim.maxW)
                gravity = when (prof.align) {
                    KeyboardSizeSettings.ALIGN_LEFT -> Gravity.LEFT
                    KeyboardSizeSettings.ALIGN_RIGHT -> Gravity.RIGHT
                    else -> Gravity.CENTER_HORIZONTAL
                }
            }
            // ارتفاع: اگر کاربر تعیین نکرده، پیش‌فرض ۳۰٪ (کادر متن بقیهٔ جا را می‌گیرد)
            val hPct = if (prof.heightPct > 0f) prof.heightPct else DEFAULT_VERTICAL_HEIGHT_PCT
            h = (hPct / 100f * par.height).roundToInt().coerceIn(lim.minH, lim.maxH)
            weight = 0f
        } else {
            val wPct = if (prof.widthPct > 0f) prof.widthPct else DEFAULT_LANDSCAPE_WIDTH_PCT
            w = (wPct / 100f * par.width).roundToInt().coerceIn(lim.minW, lim.maxW)
            weight = 0f
            if (prof.heightPct > 0f && prof.heightPct < FULL_PCT) {
                h = (prof.heightPct / 100f * par.height).roundToInt().coerceIn(lim.minH, lim.maxH)
                gravity = Gravity.BOTTOM
            }
        }

        // پنل ایموجی/استیکر باز است: اگر ارتفاع خیلی کم است، موقتاً به اندازهٔ لازم بزرگ می‌شود
        if (h > 0 && hasExtraChild()) {
            h = max(h, min(dp(EMOJI_MIN_DP), lim.maxH))
        }

        var changed = false
        if (lp.width != w) {
            lp.width = w
            changed = true
        }
        if (lp.height != h) {
            lp.height = h
            changed = true
        }
        if (lp.weight != weight) {
            lp.weight = weight
            changed = true
        }
        if (lp.gravity != gravity) {
            lp.gravity = gravity
            changed = true
        }
        if (changed) panel.layoutParams = lp

        if (!isVertical) placePanel(par, prof.align)
    }

    /** در حالت افقی کیبورد را در سمت چپ یا راست صفحه (کنار کادر متن) می‌نشاند؛ «وسط» = جای اصلی layout. */
    private fun placePanel(par: LinearLayout, align: Int) {
        val rtl = par.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val last = par.childCount - 1
        if (last < 0) return
        val target = when (align) {
            KeyboardSizeSettings.ALIGN_LEFT -> if (rtl) last else 0
            KeyboardSizeSettings.ALIGN_RIGHT -> if (rtl) 0 else last
            else -> origIndex.coerceIn(0, last)
        }
        if (par.indexOfChild(panel) == target) return
        val lp = panel.layoutParams
        par.removeView(panel)
        par.addView(panel, target.coerceIn(0, par.childCount), lp)
    }

    // ------------------------------------------------------------------ نوار کنترل

    private fun themeColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        val ok = activity.theme.resolveAttribute(attr, tv, true)
        return if (ok && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            tv.data
        } else {
            fallback
        }
    }

    private fun gripLabel(): String = "↕  ↔   " + AppLang.t("بکشید", "drag")

    private fun buildBar(): LinearLayout {
        val ctx = activity
        val textColor = themeColor(R.attr.appText, 0xFFB0B0B0.toInt())
        val surface = themeColor(R.attr.appSurface, 0xFF2B2B2B.toInt())
        accent = themeColor(R.attr.appPrimary, 0xFF1E88E5.toInt())

        fun chip(label: String, desc: String, onClick: () -> Unit): TextView {
            val t = TextView(ctx)
            t.text = label
            t.textSize = 15f
            t.gravity = Gravity.CENTER
            t.setTextColor(textColor)
            t.minWidth = dp(40f)
            t.minHeight = dp(34f)
            t.contentDescription = desc
            t.isClickable = true
            t.setOnClickListener {
                onClick()
                scheduleCollapse()
            }
            return t
        }

        val left = chip("◀", AppLang.t("کیبورد به سمت چپ", "Keyboard to the left")) {
            setAlignment(KeyboardSizeSettings.ALIGN_LEFT)
        }
        val center = chip("●", AppLang.t("کیبورد وسط", "Keyboard centered")) {
            setAlignment(KeyboardSizeSettings.ALIGN_CENTER)
        }
        val right = chip("▶", AppLang.t("کیبورد به سمت راست", "Keyboard to the right")) {
            setAlignment(KeyboardSizeSettings.ALIGN_RIGHT)
        }
        val lock = chip("🔓", AppLang.t("قفل ابعاد کیبورد", "Lock keyboard size")) {
            setLocked(!settings.locked)
        }
        val gear = chip("⚙", AppLang.t("تنظیمات ابعاد کیبورد", "Keyboard size settings")) {
            openDialog()
        }

        val g = TextView(ctx)
        g.text = gripLabel()
        g.textSize = 11f
        g.gravity = Gravity.CENTER
        g.setTextColor(textColor)
        g.maxLines = 1
        g.ellipsize = TextUtils.TruncateAt.END
        g.contentDescription = AppLang.t(
            "دستگیرهٔ تغییر اندازه: بالا و پایین کشیدن ارتفاع را عوض می‌کند، چپ و راست کشیدن عرض را. دوبار لمس: برگشت به اندازهٔ پیش‌فرض",
            "Resize handle: drag up/down to change height, left/right to change width. Double-tap: back to the default size"
        )
        g.setOnTouchListener { v, e -> onGripTouch(v, e) }

        val b = LinearLayout(ctx)
        b.orientation = LinearLayout.HORIZONTAL
        b.gravity = Gravity.CENTER_VERTICAL
        // چپ/راست دکمه‌ها همیشه فیزیکی است، حتی در رابط راست‌به‌چپ
        b.layoutDirection = View.LAYOUT_DIRECTION_LTR
        b.setBackgroundColor(surface)
        b.setPadding(dp(4f), dp(1f), dp(4f), dp(1f))
        b.addView(left)
        b.addView(center)
        b.addView(right)
        b.addView(g, LinearLayout.LayoutParams(0, dp(34f), 1f))
        b.addView(lock)
        b.addView(gear)

        bar = b
        btnLeft = left
        btnCenter = center
        btnRight = right
        btnLock = lock
        grip = g
        barChips.clear()
        barChips.add(left)
        barChips.add(center)
        barChips.add(right)
        barChips.add(lock)
        barChips.add(gear)
        return b
    }

    private fun refreshBar() {
        val b = bar ?: return
        // وقتی پنل ایموجی/استیکر باز است جایش را کامل به آن می‌دهیم
        val hidden = !settings.showBar || hasExtraChild()
        b.visibility = if (hidden) View.GONE else View.VISIBLE

        val locked = settings.locked
        val a = settings.profile(isVertical).align
        val soft = (accent and 0x00FFFFFF) or 0x55000000

        fun mark(v: TextView?, on: Boolean) {
            if (v == null) return
            v.setBackgroundColor(if (on) soft else Color.TRANSPARENT)
            v.alpha = if (locked) 0.4f else 1f
        }
        mark(btnLeft, a == KeyboardSizeSettings.ALIGN_LEFT)
        mark(btnCenter, a == KeyboardSizeSettings.ALIGN_CENTER)
        mark(btnRight, a == KeyboardSizeSettings.ALIGN_RIGHT)
        btnLock?.text = if (locked) "🔒" else "🔓"
        // قفل همیشه باید واضح و در دسترس باشد
        btnLock?.alpha = 1f
        grip?.alpha = if (locked) 0.4f else 1f
    }

    // ---- جمع‌شدن خودکار نوار ----

    private fun scheduleCollapse() {
        panel.removeCallbacks(collapseRunnable)
        if (attached && settings.autoCollapse) {
            panel.postDelayed(collapseRunnable, COLLAPSE_DELAY_MS)
        }
    }

    private fun expandBar() {
        setCollapsed(false)
        scheduleCollapse()
    }

    /** حالت جمع‌شده: فقط یک خط نازک (دستگیره) می‌ماند و بقیهٔ دکمه‌ها پنهان می‌شوند. */
    private fun setCollapsed(on: Boolean) {
        val g = grip ?: return
        if (collapsed == on) return
        collapsed = on
        for (c in barChips) c.visibility = if (on) View.GONE else View.VISIBLE
        g.text = if (on) "▬▬▬" else gripLabel()
        val glp = g.layoutParams
        if (glp != null) {
            glp.height = if (on) dp(16f) else dp(34f)
            g.layoutParams = glp
        }
    }

    // ---- کشیدن دستگیره ----

    /** عدد را به نزدیک‌ترین مضرب ۱۰ می‌چسباند (اگر نزدیک باشد) و هنگام چسبیدن می‌لرزاند. */
    private fun snap(pct: Float, v: View): Float {
        val target = (pct / 10f).roundToInt() * 10f
        if (abs(pct - target) <= SNAP_TOLERANCE_PCT) {
            if (lastSnap != target) {
                lastSnap = target
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            return target
        }
        lastSnap = -1f
        return pct
    }

    private fun onGripTouch(v: View, e: MotionEvent): Boolean {
        val par = parent ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                panel.removeCallbacks(collapseRunnable)
                dragMoved = false
                dragAxis = AXIS_NONE
                lastSnap = -1f
                dragStartX = e.rawX
                dragStartY = e.rawY
                // با قفل، فقط «لمس ساده» (باز کردن نوار) کار می‌کند؛ کشیدن بی‌اثر است
                dragging = !settings.locked
                if (dragging) {
                    dragStartW = panel.width
                    dragStartH = panel.height
                    // جهتی که کشیدن، عرض را بزرگ می‌کند: لبهٔ آزاد پنل همان سمتی است که به آن نچسبیده
                    dragSign = if (isVertical) {
                        when (settings.profile(true).align) {
                            KeyboardSizeSettings.ALIGN_LEFT -> 1f
                            KeyboardSizeSettings.ALIGN_RIGHT -> -1f
                            else -> 2f
                        }
                    } else {
                        if (panel.left + panel.width / 2 < par.width / 2) 1f else -1f
                    }
                    liveProfile = settings.profile(isVertical)
                }
                v.parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - dragStartX
                val dy = e.rawY - dragStartY
                if (!dragMoved) {
                    val slop = dp(8f)
                    if (abs(dx) < slop && abs(dy) < slop) return true
                    dragMoved = true
                    if (!dragging) {
                        notifyLocked()
                        return true
                    }
                    dragAxis = if (abs(dy) >= abs(dx)) AXIS_VERTICAL else AXIS_HORIZONTAL
                }
                if (!dragging) return true
                val p = liveProfile ?: return true
                val lim = limits(par)
                if (dragAxis == AXIS_VERTICAL) {
                    // پنل به پایین صفحه چسبیده است؛ کشیدن به بالا ارتفاع را زیاد می‌کند
                    val newH = (dragStartH - dy).roundToInt().coerceIn(lim.minH, lim.maxH)
                    p.heightPct = snap(newH * 100f / par.height, v)
                } else {
                    val newW = (dragStartW + dx * dragSign).roundToInt().coerceIn(lim.minW, lim.maxW)
                    p.widthPct = snap(newW * 100f / par.width, v)
                }
                applyLayout()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    liveProfile?.let { settings.save(isVertical, it) }
                }
                dragging = false
                liveProfile = null
                val wasTap = !dragMoved && e.actionMasked == MotionEvent.ACTION_UP
                if (wasTap) onGripTap()
                scheduleCollapse()
                return true
            }
        }
        return false
    }

    /** لمس ساده: نوار جمع‌شده باز می‌شود؛ دوبار لمس پشت‌سرهم: برگشت به پیش‌فرض / اندازهٔ دلخواه. */
    private fun onGripTap() {
        val now = SystemClock.uptimeMillis()
        val isDouble = lastTapAt != 0L && now - lastTapAt < DOUBLE_TAP_MS
        lastTapAt = if (isDouble) 0L else now
        if (collapsed) expandBar()
        if (isDouble) toggleDefaultSize()
    }

    private companion object {
        const val AXIS_NONE = 0
        const val AXIS_VERTICAL = 1
        const val AXIS_HORIZONTAL = 2

        /** عرض/ارتفاعی که از این درصد بیشتر باشد «کامل» حساب می‌شود (یعنی بدون محدودیت). */
        const val FULL_PCT = 99.5f

        /** ارتفاع پیش‌فرض کیبورد در حالت عمودی (درصد از فضای والد)؛ قبلاً حدود ۵۰٪ بود. */
        const val DEFAULT_VERTICAL_HEIGHT_PCT = 30f // اندازهٔ «فشرده»
        const val DEFAULT_LANDSCAPE_WIDTH_PCT = 40f

        /** کمینهٔ ارتفاع پنل کیبورد و کادر متن در حالت عمودی، و ارتفاع لازم برای پنل ایموجی. */
        const val MIN_PANEL_DP = 140f
        const val MIN_EDITOR_DP = 130f
        const val EMOJI_MIN_DP = 280f

        /** فاصلهٔ مجاز (به درصد) برای چسبیدن به مضرب‌های ۱۰ هنگام کشیدن. */
        const val SNAP_TOLERANCE_PCT = 2.5f

        const val DOUBLE_TAP_MS = 350L
        const val COLLAPSE_DELAY_MS = 4000L
    }
}
