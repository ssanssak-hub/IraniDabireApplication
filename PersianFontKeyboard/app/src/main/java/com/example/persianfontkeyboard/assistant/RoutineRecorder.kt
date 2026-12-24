package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import android.widget.EditText
import android.widget.Toast

/** «یادگیری با انجام دادن»: لمس دکمه‌ها و متن‌های نوشته‌شده به قدم تبدیل می‌شوند. پنجره‌های محاوره‌ای ضبط نمی‌شوند. */
object RoutineRecorder {
    var active = false
        private set
    private val steps = ArrayList<String>()
    private var startPage = ""
    private var field: java.lang.ref.WeakReference<EditText>? = null
    private var before = ""

    private fun page(a: Activity) = a.javaClass.name.removePrefix("com.example.persianfontkeyboard.")

    fun start(act: Activity) {
        AssistantHost.stopRun()
        steps.clear()
        field = null
        startPage = page(act)
        active = true
        attach(act)
    }

    fun attach(act: Activity) {
        if (!active) return
        val original = act.window.callback
        if (original !is Tap) act.window.callback = Tap(act, original)
        bar(act)
    }

    private fun bar(act: Activity) = AssistantHost.showBar(act, "⏺ ضبط (${steps.size} قدم)", listOf(
        "↩ برگشت" to { flush(); add(act, "برگرد"); @Suppress("DEPRECATION") act.onBackPressed() },
        "✔ تمام" to { finish(act) },
        "✖" to { active = false; AssistantHost.removeBar(act) }
    ))

    private fun add(act: Activity, step: String) {
        if (steps.size < 30) steps.add(step) else Toast.makeText(act, "حداکثر ۳۰ قدم", Toast.LENGTH_SHORT).show()
        bar(act)
    }

    /** متنی که در کادر فعال نوشته شده یک قدم «بنویس» می‌شود. گذرواژه ضبط نمی‌شود. */
    fun flush() {
        val box = field?.get() ?: return
        field = null
        val kind = box.inputType and InputType.TYPE_MASK_VARIATION
        val secret = box.transformationMethod is android.text.method.PasswordTransformationMethod ||
            kind == InputType.TYPE_TEXT_VARIATION_PASSWORD
        val now = box.text.toString()
        if (!active || secret || now == before) return
        val added = (if (now.startsWith(before)) now.substring(before.length) else now).replace('\n', ' ').trim()
        if (added.isNotEmpty() && steps.size < 30) steps.add("بنویس $added")
    }

    private fun watch(act: Activity) {
        val box = act.currentFocus as? EditText ?: return
        if (field?.get() === box) return
        field = java.lang.ref.WeakReference(box)
        before = box.text.toString()
    }

    private fun finish(act: Activity) {
        flush()
        active = false
        AssistantHost.removeBar(act)
        if (steps.isEmpty()) { Toast.makeText(act, "چیزی ضبط نشد", Toast.LENGTH_SHORT).show(); return }
        RoutineUi.edit(act, null, emptyList(), emptyList(), Routine("", page = startPage, steps = steps.toList()))
    }

    private class Tap(private val act: Activity, private val next: Window.Callback) : Window.Callback by next {
        private var x = 0f
        private var y = 0f

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (active) {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { x = e.x; y = e.y; watch(act) }
                val slop = ViewConfiguration.get(act).scaledTouchSlop
                if (e.actionMasked == MotionEvent.ACTION_UP && kotlin.math.hypot(e.x - x, e.y - y) <= slop) record(e.x.toInt(), e.y.toInt())
            }
            val handled = next.dispatchTouchEvent(e)
            if (active && e.actionMasked == MotionEvent.ACTION_UP) act.window.decorView.post { watch(act) }
            return handled
        }

        private fun record(x: Int, y: Int) {
            val label = ScreenNumbers(act).labelAt(x, y) ?: return
            flush()
            if (label.isEmpty()) Toast.makeText(act, "این دکمه نام ندارد و ضبط نشد", Toast.LENGTH_SHORT).show()
            else add(act, "$label را بزن")
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (active && e.keyCode == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_UP) { flush(); add(act, "برگرد") }
            return next.dispatchKeyEvent(e)
        }
    }
}
