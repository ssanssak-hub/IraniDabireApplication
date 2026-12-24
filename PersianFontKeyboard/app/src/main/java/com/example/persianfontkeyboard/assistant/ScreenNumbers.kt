package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import android.widget.AbsListView
import android.widget.AdapterView
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** شماره روی گزینه‌های قابل‌لمسِ صفحه و «… را بزن». پنجره‌های محاوره‌ای را پوشش نمی‌دهد. */
class ScreenNumbers(private val act: Activity) {
    private var targets = emptyList<View>()
    private var badgedRoot: View? = null

    /** بالاترین پنجرهٔ برنامه (پنجرهٔ محاوره‌ای هم)؛ پیش از اندروید ۱۰ فقط خود صفحه. */
    private fun topRoot(): View = (if (Build.VERSION.SDK_INT >= 29)
        WindowInspector.getGlobalWindowViews().lastOrNull { it.isShown && it.width > 200 && it.height > 200 } else null)
        ?: act.window.decorView

    fun close(): String {
        val root = topRoot()
        check(root !== act.window.decorView) { "پنجره‌ای باز نیست" }
        hide()
        root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        return "بستم"
    }

    fun scroll(direction: Int): String {
        fun find(v: View): View? = if (v.isShown && v.canScrollVertically(direction)) v
            else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        hide()
        val view = checkNotNull(find(topRoot())) { "جایی برای پیمایش نیست" }
        val step = direction * (view.height * 0.7f).toInt()
        if (view is AbsListView) view.scrollListBy(step) else view.scrollBy(0, step)
        return "باشه"
    }
    private val badges = ArrayList<Drawable>()
    val visible get() = targets.isNotEmpty()

    private fun clickables(v: View, out: MutableList<View>) {
        if (!v.isShown || v.tag == BAR_TAG) return
        if ((v.isClickable || v.parent is AdapterView<*>) && v.isEnabled && v.tag != MIC_TAG && v.getGlobalVisibleRect(Rect())) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) clickables(v.getChildAt(i), out)
    }

    private fun label(v: View): String = (v.contentDescription ?: (v as? TextView)?.text)?.toString()
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).joinToString(" ") { label(g.getChildAt(it)) } }.orEmpty()

    fun show(): String {
        hide()
        val root = topRoot()
        badgedRoot = root
        targets = ArrayList<View>().also { clickables(root, it) }
        val size = 22 * act.resources.displayMetrics.density
        targets.forEachIndexed { i, v ->
            val r = Rect()
            v.getGlobalVisibleRect(r)
            val badge = object : Drawable() {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.6f; textAlign = Paint.Align.CENTER }
                override fun draw(canvas: Canvas) {
                    val x = r.left + size / 2
                    val y = r.top + size / 2
                    paint.color = Color.rgb(200, 30, 30)
                    canvas.drawCircle(x, y, size / 2, paint)
                    paint.color = Color.WHITE
                    canvas.drawText("${i + 1}", x, y + size * 0.2f, paint)
                }
                override fun setAlpha(alpha: Int) {}
                override fun setColorFilter(filter: ColorFilter?) {}
                @Deprecated("Deprecated in Java")
                override fun getOpacity() = PixelFormat.TRANSLUCENT
            }
            badge.setBounds(0, 0, root.width, root.height)
            root.overlay.add(badge)
            badges.add(badge)
        }
        return if (targets.isEmpty()) "گزینه‌ای پیدا نشد" else "شماره را بگویید"
    }

    fun hide(): String {
        badges.forEach { badgedRoot?.overlay?.remove(it) }
        badges.clear()
        targets = emptyList()
        return "بستم"
    }

    private fun all() = ArrayList<View>().also { clickables(topRoot(), it) }

    private fun exact(text: String) =
        if (text.length < 2) null else all().singleOrNull { AssistantCore.normalize(label(it)) == text }

    /** نام دکمه‌های همین صفحه برای «اینجا چی بگم». */
    fun labels(): List<String> = all().map { label(it).trim() }.filter { it.length in 2..30 }.distinct().take(20)

    /** «سه» وقتی شماره‌ها دیده می‌شوند، یا «ذخیره را بزن». */
    fun command(text: String): VoiceCommand? {
        val view = if (visible) spokenNumber(text)?.let { targets.getOrNull(it - 1) } else null
        val target = view ?: Regex("^(.+?) (?:را|رو) بزن$").find(text)?.let { m ->
            all().singleOrNull { AssistantCore.normalize(label(it)) == m.groupValues[1] }
        } ?: exact(text) ?: return null
        val name = label(target).trim()
        // دکمهٔ بی‌نام هم حساس حساب می‌شود
        val risky = name.isEmpty() || Regex("پاک|حذف|ارسال|فرستادن|خرید|خروج|بازنویسی|بازنشانی|delete|send|reset|buy", RegexOption.IGNORE_CASE).containsMatchIn(name)
        return VoiceCommand("tap", "زدن ${name.ifEmpty { "دکمهٔ بی‌نام" }}", risky, { _, _ -> true }) {
            check(target.isShown) { "دکمه دیگر دیده نمی‌شود" }
            hide()
            val list = target.parent as? AdapterView<*>
            if (list != null) {
                val position = list.getPositionForView(target)
                check(list.performItemClick(target, position, list.getItemIdAtPosition(position))) { "گزینه واکنشی نداشت" }
            } else check(target.performClick()) { "دکمه واکنشی نداشت" }
            "زدم"
        }
    }

    /** دکمه‌ای که نامش بیشترین شباهت را با جمله دارد («روی دکمهٔ ذخیره کلیک کن»). */
    fun closest(text: String): VoiceCommand? {
        val filler = setOf("روی", "دکمه", "گزینه", "را", "رو", "بزن", "کلیک", "کن", "انتخاب", "لمس", "فشار", "بده", "لطفا")
        fun pairs(s: String) = s.replace(" ", "").windowed(2).toSet()
        val said = pairs(text.split(' ').filter { it !in filler }.joinToString(" "))
        if (said.size < 2) return null
        val best = all().map { v ->
            val name = pairs(AssistantCore.normalize(label(v)))
            v to 2.0 * said.count { it in name } / (said.size + name.size)
        }.maxByOrNull { it.second }?.takeIf { it.second >= 0.7 } ?: return null
        return command("${AssistantCore.normalize(label(best.first))} را بزن")
    }

    /** نام دکمهٔ زیر انگشت، برای ضبط دستورالعمل؛ "" یعنی دکمهٔ بی‌نام، null یعنی دکمه نیست. */
    fun labelAt(x: Int, y: Int): String? {
        val r = Rect()
        // لمسِ خود آیکون میکروفون یا نوار ضبط قدم نیست
        if (listOf(MIC_TAG, BAR_TAG).any { tag ->
                act.window.decorView.findViewWithTag<View>(tag)?.let { it.getGlobalVisibleRect(r) && r.contains(x, y) } == true
            }) return null
        val v = all().lastOrNull { it !is android.widget.EditText && it !is AdapterView<*> && it.getGlobalVisibleRect(r) && r.contains(x, y) }
            ?: return null
        return label(v).replace('\n', ' ').trim().take(60)
    }

    companion object { const val BAR_TAG = "voice_run_bar"; const val MIC_TAG = "voice_mic" }
}
