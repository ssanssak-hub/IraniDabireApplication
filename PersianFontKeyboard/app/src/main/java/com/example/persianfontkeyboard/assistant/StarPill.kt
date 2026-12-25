package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/**
 * پیام کوچک پایین صفحه، شبیه پیام‌های خود اندروید.
 * داخل همان صفحه کشیده می‌شود (مجوز نمی‌خواهد)، بالای کیبورد می‌ماند و فوکوس را از متن نمی‌گیرد.
 */
class StarPill private constructor(private val act: Activity, private val view: TextView) {
    private val handler = Handler(Looper.getMainLooper())
    private var closed = false
    /** چند واژهٔ آخرِ جوابی که دارد نوشته می‌شود. */
    var preview = ""
        set(value) { field = value; refresh?.invoke() }
    /** تعداد درخواست‌های در صف. */
    var waiting = 0
        set(value) { field = value; refresh?.invoke() }
    private var refresh: (() -> Unit)? = null
    private var lift = 0

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        (view.parent as? ViewGroup)?.removeView(view)
    }

    /** هر ثانیه متن و جای پیام تازه می‌شود؛ [text] تهی یعنی پایان. */
    private fun every(text: (Long) -> String?) {
        val start = System.currentTimeMillis()
        refresh = { if (!closed) text((System.currentTimeMillis() - start) / 1000)?.let { view.text = it } }
        handler.post(object : Runnable {
            override fun run() {
                if (closed) return
                val line = if (act.isDestroyed) null else text((System.currentTimeMillis() - start) / 1000)
                if (line == null) { close(); return }
                view.text = line
                place()
                handler.postDelayed(this, 1000)
            }
        })
    }

    private fun place() {
        val parent = view.parent as? View ?: return
        val visible = Rect().also { parent.getWindowVisibleDisplayFrame(it) }
        val at = IntArray(2).also { parent.getLocationOnScreen(it) }
        val covered = (at[1] + parent.height - visible.bottom).coerceAtLeast(0)
        val params = view.layoutParams as FrameLayout.LayoutParams
        val bottom = covered + ((32 + 56 * lift) * act.resources.displayMetrics.density).toInt()
        if (params.bottomMargin != bottom) { params.bottomMargin = bottom; view.layoutParams = params }
    }

    companion object {
        fun digits(n: Long) = n.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

        private fun create(act: Activity, click: (StarPill) -> Unit): StarPill? {
            val root = act.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout ?: return null
            val dp = act.resources.displayMetrics.density
            val view = TextView(act).apply {
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding((18 * dp).toInt(), (10 * dp).toInt(), (18 * dp).toInt(), (10 * dp).toInt())
                background = GradientDrawable().apply { setColor(0xEE323232.toInt()); cornerRadius = 24 * dp }
                elevation = 8 * dp
                isFocusable = false
                gravity = Gravity.CENTER
                maxLines = 2
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
            }
            val pill = StarPill(act, view)
            view.setOnClickListener { click(pill) }
            root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            return pill
        }

        /** ثانیه‌شمار انتظار؛ لمس آن کار را لغو می‌کند. اگر صفحه بسته شود هم [cancel] صدا زده می‌شود. */
        fun timer(act: Activity, cancel: () -> Unit): StarPill? {
            val pill = create(act) { it.close(); cancel() } ?: return null
            pill.every { s ->
                "✨ ⏱ ${digits(s)} ثانیه" + (if (pill.waiting > 0) " (+${digits(pill.waiting.toLong())} در صف)" else "") +
                    "   ✕" + (if (pill.preview.isNotEmpty()) "\n…${pill.preview}" else "")
            }
            // صفحه پیش از رسیدن جواب بسته شود
            pill.view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) {
                    if (!pill.closed) { pill.close(); cancel() }
                }
            })
            return pill
        }

        /** گزارش کوتاه؛ با لمس بسته می‌شود و خودش هم ناپدید می‌شود. */
        fun report(act: Activity, line: String, lift: Int) {
            val pill = create(act) { it.close() } ?: return
            pill.lift = lift
            pill.every { s -> if (s >= 4) null else "$line   ✕" }
        }

        /** «بازگرداندن» چندثانیه‌ای که خودش ناپدید می‌شود. */
        fun undo(act: Activity, lift: Int = 0, undo: () -> Unit) {
            val pill = create(act) { it.close(); undo() } ?: return
            pill.lift = lift
            pill.every { s -> if (s >= 5) null else "↩ بازگرداندن   ${digits(5 - s)}" }
        }
    }
}
