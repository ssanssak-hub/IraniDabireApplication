package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * دکمهٔ شناور ✍ و پنهان/آشکار کردن دکمه‌های ✍.
 * هر دکمهٔ ✍ برنامه با [attach] ثبت می‌شود؛ دکمهٔ شناور همان دکمه را «می‌زند».
 */
object ScreenInkFab {

    private const val PREFS = "screen_ink_fab"

    fun attach(act: AppCompatActivity, opener: View, source: String) {
        val add = {
            val root = opener.rootView as? FrameLayout
            if (root != null) hostOf(act, root).add(opener, source)
        }
        opener.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { add() }
            override fun onViewDetachedFromWindow(v: View) {}
        })
        if (opener.isAttachedToWindow) add()
    }

    private fun hostOf(act: AppCompatActivity, root: FrameLayout): Host {
        for (i in 0 until root.childCount) (root.getChildAt(i).tag as? Host)?.let { return it }
        return Host(act, root)
    }

    private class Opener(val view: WeakReference<View>, val source: String)

    private class Host(val act: AppCompatActivity, val root: FrameLayout) {
        private val d = act.resources.displayMetrics.density
        private val size = (46 * d).toInt()
        private val prefs = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private val openers = ArrayList<Opener>()
        /** دکمه‌هایی که خودمان پنهان کرده‌ایم (تا فقط همان‌ها دوباره آشکار شوند). */
        private val hidden = java.util.WeakHashMap<View, Boolean>()
        private var fx = prefs.getFloat("x", 0.03f)
        private var fy = prefs.getFloat("y", 0.45f)

        private val button = TextView(act)

        init {
            button.apply {
                tag = this@Host
                text = "✍"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(ThemeManager.themeColor(act, R.attr.appAccent))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ThemeManager.themeColor(act, R.attr.appSurface))
                    setStroke((1.5f * d).toInt(), ThemeManager.themeColor(act, R.attr.appAccent))
                }
                elevation = 6 * d
                contentDescription = AppLang.t("نوشتن روی صفحه", "Write on the screen")
                visibility = View.GONE
            }
            val slop = ViewConfiguration.get(act).scaledTouchSlop
            var downX = 0f
            var downY = 0f
            var startX = 0f
            var startY = 0f
            var dragged = false
            button.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY
                        startX = v.translationX; startY = v.translationY
                        dragged = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!dragged && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) dragged = true
                        if (dragged) {
                            val w = (root.width - size).coerceAtLeast(1)
                            val h = (root.height - size).coerceAtLeast(1)
                            fx = ((startX + e.rawX - downX) / w).coerceIn(0f, 1f)
                            fy = ((startY + e.rawY - downY) / h).coerceIn(0f, 1f)
                            place()
                        }
                    }
                    MotionEvent.ACTION_UP ->
                        if (dragged) prefs.edit().putFloat("x", fx).putFloat("y", fy).apply() else v.performClick()
                }
                true
            }
            button.setOnClickListener { current()?.view?.get()?.performClick() }
            root.addView(button, FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT))
            root.viewTreeObserver.addOnPreDrawListener(ViewTreeObserver.OnPreDrawListener { update(); true })
            // پس از بستن تنظیمات، صفحه دوباره رسم شود تا وضعیت تازه دیده شود
            root.viewTreeObserver.addOnWindowFocusChangeListener { root.invalidate() }
        }

        fun add(view: View, source: String) {
            openers.removeAll { it.view.get() == null || it.view.get() === view }
            openers.add(Opener(WeakReference(view), source))
            root.invalidate()
        }

        private fun current(): Opener? = openers.firstOrNull {
            val v = it.view.get()
            v != null && v.isAttachedToWindow && v.rootView === root && v.isShown
        }

        private fun place() {
            val x = fx * (root.width - size).coerceAtLeast(0)
            val y = fy * (root.height - size).coerceAtLeast(0)
            if (button.translationX != x) button.translationX = x
            if (button.translationY != y) button.translationY = y
        }

        private fun update() {
            val enabled = HandwritingSettings.handwritingEnabled(act)
            for (o in openers) {
                val v = o.view.get() ?: continue
                if (!enabled && v.visibility == View.VISIBLE) {
                    hidden[v] = true
                    v.visibility = View.GONE
                } else if (enabled && hidden.remove(v) != null) v.visibility = View.VISIBLE
            }
            val o = current()
            val show = o != null && enabled && HandwritingSettings.screenFab(act) &&
                HandwritingSettings.padOffMode(act) == HandwritingSettings.OFF_SCREEN &&
                !HandwritingSettings.padShownFor(act, o.source) && !ScreenInk.isActive(root)
            val vis = if (show) View.VISIBLE else View.GONE
            if (button.visibility != vis) button.visibility = vis
            if (show) place()
        }
    }
}
