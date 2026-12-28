package com.example.persianfontkeyboard.assistant

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog

/** جای آیکون میکروفون و صفحه‌هایی که در آن‌ها دیده می‌شود. جا به‌صورت نسبت ذخیره می‌شود تا با چرخش گوشی درست بماند. */
object MicPlacement {
    private fun p(c: Context) = c.getSharedPreferences("voice_mic", Context.MODE_PRIVATE)
    /** گفت‌وگو همیشه آیکون دارد تا راه برگشت به تنظیمات بسته نشود. */
    private const val ALWAYS = "AssistantChatActivity"

    private fun page(a: Activity) = a.javaClass.simpleName
    // «پیش‌فرض» برای همهٔ صفحه‌ها (حتی آن‌هایی که در فهرست نیستند) و مجموعهٔ استثناها
    private fun defaultOn(c: Context) = !p(c).getBoolean("allHidden", false)
    private fun exceptions(c: Context): Set<String> = p(c).getStringSet("hidden", emptySet()).orEmpty()
    private fun shownOn(c: Context, name: String) = name == ALWAYS || (defaultOn(c) != (name in exceptions(c)))
    private fun setShownOn(c: Context, name: String, on: Boolean) =
        p(c).edit().putStringSet("hidden", if (on == defaultOn(c)) exceptions(c) - name else exceptions(c) + name).apply()
    fun shown(a: Activity) = shownOn(a, page(a))
    fun setShown(a: Activity, on: Boolean) = setShownOn(a, page(a), on)
    fun setShownEverywhere(c: Context, on: Boolean) =
        p(c).edit().putBoolean("allHidden", !on).remove("hidden").apply()

    fun locked(c: Context) = p(c).getBoolean("locked", false)
    fun setLocked(c: Context, on: Boolean) = p(c).edit().putBoolean("locked", on).apply()

    private fun key(a: Activity) = if (p(a).getBoolean("perPage", false)) "pos_${page(a)}" else "pos"
    private fun position(a: Activity): Pair<Float, Float>? = p(a).getString(key(a), null)?.split(':')?.let {
        val x = it.getOrNull(0)?.toFloatOrNull() ?: return null
        val y = it.getOrNull(1)?.toFloatOrNull() ?: return null
        x to y
    }
    private fun save(a: Activity, x: Float, y: Float) =
        p(a).edit().putString(key(a), "${x.coerceIn(0f, 1f)}:${y.coerceIn(0f, 1f)}").apply()

    fun reset(a: Activity, everywhere: Boolean) {
        val e = p(a).edit()
        if (everywhere) p(a).all.keys.filter { it == "pos" || it.startsWith("pos_") }.forEach { e.remove(it) }
        else e.remove(key(a))
        e.apply()
    }

    /** جای آیکون را طبق تنظیمات می‌چیند؛ [row] نوار بالای صفحه است (اگر دارد). */
    fun place(a: Activity, mic: View, row: LinearLayout?, enabled: Boolean) {
        val content = a.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout
        val floating = content != null && (row == null || position(a) != null)
        val parent: ViewGroup = if (floating) content!! else row ?: return
        val dp = a.resources.displayMetrics.density
        val size = (listOf(40, 48, 60)[p(a).getInt("size", 1).coerceIn(0, 2)] * dp).toInt()
        if (mic.parent !== parent) {
            (mic.parent as? ViewGroup)?.removeView(mic)
            if (floating) parent.addView(mic, FrameLayout.LayoutParams(size, size))
            else parent.addView(mic, minOf(1, parent.childCount), LinearLayout.LayoutParams((34 * dp).toInt(), (34 * dp).toInt()))
        }
        // آیکونِ داخل نوار وقتی دستیار خاموش است هم می‌ماند (راه رسیدن به تنظیمات)
        mic.visibility = if (shown(a) && (enabled || !floating)) View.VISIBLE else View.GONE
        mic.alpha = p(a).getInt("opacity", 100) / 100f
        if (!floating) { mic.translationX = 0f; mic.translationY = 0f; mic.background = null; mic.setOnTouchListener(null); return }
        val theme = com.example.persianfontkeyboard.ThemeManager.let { m -> m.currentTheme(a).run { if (m.isDark(a)) darkSwatch else lightSwatch } }
        mic.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(theme[1]); setStroke((2 * dp).toInt(), theme[3])
        }
        drag(a, mic)
        fun apply() {
            val at = position(a)
            val lp = FrameLayout.LayoutParams(size, size)
            if (at == null) lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            else {
                lp.gravity = Gravity.TOP or Gravity.LEFT
                lp.leftMargin = (at.first * (parent.width - size).coerceAtLeast(0)).toInt()
                lp.topMargin = (at.second * (parent.height - size).coerceAtLeast(0)).toInt()
            }
            mic.translationX = 0f
            mic.translationY = 0f
            mic.layoutParams = lp
        }
        parent.post { if (mic.parent === parent) apply() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun drag(a: Activity, mic: View) {
        var startX = 0f
        var startY = 0f
        var moving = false
        val slop = ViewConfiguration.get(a).scaledTouchSlop
        mic.setOnTouchListener { v, e ->
            val parent = v.parent as? View ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = e.rawX; startY = e.rawY; moving = false; false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - startX
                    val dy = e.rawY - startY
                    if (!moving && !locked(a) && kotlin.math.hypot(dx, dy) > slop) {
                        moving = true
                        v.cancelLongPress()
                        v.isPressed = false
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (moving) {
                        v.translationX = dx.coerceIn(-v.left.toFloat(), (parent.width - v.right).toFloat().coerceAtLeast(-v.left.toFloat()))
                        v.translationY = dy.coerceIn(-v.top.toFloat(), (parent.height - v.bottom).toFloat().coerceAtLeast(-v.top.toFloat()))
                    }
                    moving
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moving) return@setOnTouchListener false
                    val w = (parent.width - v.width).coerceAtLeast(1)
                    val h = (parent.height - v.height).coerceAtLeast(1)
                    var x = (v.left + v.translationX) / w
                    val y = (v.top + v.translationY) / h
                    if (p(a).getBoolean("snap", false)) x = if (x < 0.5f) 0f else 1f
                    save(a, x, y)
                    val lp = v.layoutParams as FrameLayout.LayoutParams
                    lp.gravity = Gravity.TOP or Gravity.LEFT
                    lp.leftMargin = (x.coerceIn(0f, 1f) * w).toInt()
                    lp.topMargin = (y.coerceIn(0f, 1f) * h).toInt()
                    v.translationX = 0f
                    v.translationY = 0f
                    v.layoutParams = lp
                    moving = false
                    true
                }
                else -> false
            }
        }
    }

    fun settings(a: Activity, changed: () -> Unit) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun label(t: String) = box.addView(TextView(a).apply { text = t })
        fun check(t: String, value: Boolean, set: (Boolean) -> Unit) = box.addView(CheckBox(a).apply {
            text = t; isChecked = value
            setOnCheckedChangeListener { _, on -> set(on); changed() }
        })
        fun button(t: String, run: () -> Unit) = box.addView(Button(a).apply { text = t; setOnClickListener { run(); changed() } })
        // گفت‌وگو همیشه آیکون دارد؛ تیکِ «این صفحه» آنجا بی‌اثر است
        val here = if (page(a) == ALWAYS) null else CheckBox(a).apply {
            text = "آیکون در این صفحه دیده شود"; isChecked = shown(a)
            setOnCheckedChangeListener { _, on -> setShown(a, on); changed() }
            box.addView(this)
        }
        fun refreshed() { here?.isChecked = shown(a); changed() }
        button("✅ نمایش در همهٔ صفحه‌ها") { setShownEverywhere(a, true); here?.isChecked = true }
        button("🚫 مخفی در همهٔ صفحه‌ها") { setShownEverywhere(a, false); here?.isChecked = false }
        button("انتخاب صفحه‌ها…") { pages(a, ::refreshed) }
        check("🔒 قفل جای آیکون", locked(a)) { setLocked(a, it) }
        check("جای جداگانه برای هر صفحه", p(a).getBoolean("perPage", false)) { p(a).edit().putBoolean("perPage", it).apply() }
        check("چسبیدن به لبهٔ صفحه", p(a).getBoolean("snap", false)) { p(a).edit().putBoolean("snap", it).apply() }
        label("اندازه (کوچک تا بزرگ)")
        fun slider(max: Int, value: Int, set: (Int) -> Unit) = box.addView(SeekBar(a).apply {
            this.max = max; progress = value
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) { if (user) { set(v); changed() } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        slider(2, p(a).getInt("size", 1)) { p(a).edit().putInt("size", it).apply() }
        label("پررنگی")
        slider(70, p(a).getInt("opacity", 100) - 30) { p(a).edit().putInt("opacity", it + 30).apply() }
        button("✋ شناور کردن و جابه‌جایی با انگشت") {
            setLocked(a, false)
            if (position(a) == null) save(a, 0f, 0.5f)
            Toast.makeText(a, "این پنجره را ببندید و آیکون را بکشید", Toast.LENGTH_LONG).show()
        }
        button("بازنشانی جای این صفحه") { reset(a, false) }
        button("بازنشانی همه‌جا") { reset(a, true) }
        AlertDialog.Builder(a).setTitle("آیکون میکروفون").setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton("باشه", null).show()
    }

    private fun pages(a: Activity, changed: () -> Unit) {
        val list = RoutineUi.PAGES.map { it.first.substringAfterLast('.') to it.second }.filter { it.first != ALWAYS }
        val checked = BooleanArray(list.size) { shownOn(a, list[it].first) }
        AlertDialog.Builder(a).setTitle("آیکون در کدام صفحه‌ها باشد؟")
            .setMultiChoiceItems(list.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("ذخیره") { _, _ ->
                list.forEachIndexed { i, pg -> setShownOn(a, pg.first, checked[i]) }
                changed()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
