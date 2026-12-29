package com.example.persianfontkeyboard.assistant

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** کارت‌های صفحهٔ گفت‌وگو: فایل ارسال‌شده و بخش‌های بازشوندهٔ «مراحل» و «منابع». */
object ChatCards {
    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun Context.label(t: String, color: Int, size: Float = 14f) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); setPadding(dp(8), dp(6), dp(8), dp(6))
    }

    /** متن ذخیره‌شدهٔ پاسخ = بدنه + منابع + مراحل. */
    class Answer(val body: String, val sources: List<Pair<String, String>>, val steps: List<String>)

    fun parse(full: String): Answer {
        val tail = full.substringAfter("\n\nمنابع:\n", "")
        val lines = tail.substringBefore("\n\nمراحل:\n").lines()
        val sources = lines.indices.filter { it > 0 && lines[it].startsWith("http") }
            .map { lines[it - 1].replace(Regex("^\\[\\d+]\\s*"), "") to lines[it] }
        val steps = tail.substringAfter("\n\nمراحل:\n", "").lines().filter { it.isNotBlank() }
        return Answer(full.substringBefore("\n\nمنابع:\n"), sources, steps)
    }

    class Panel(private val context: Context, private val ink: Int) {
        val view = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private val header = context.label("", ink)
        private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        private var title = ""
        init {
            view.addView(header); view.addView(content)
            header.alpha = 0.7f
            header.setOnClickListener {
                content.visibility = if (content.visibility == View.GONE) View.VISIBLE else View.GONE
                title(title)
            }
        }
        /** زمان پاسخ؛ کنار عنوان پنل نشان داده می‌شود. */
        var time = ""
            set(value) { field = value; title(title) }
        fun title(t: String) {
            title = t
            header.text = listOf(t, time, if (content.visibility == View.GONE) "◂" else "▾").filter { it.isNotEmpty() }.joinToString("  ")
        }
        fun open() { content.visibility = View.VISIBLE; title(title) }
        fun add(text: String, url: String? = null) {
            val row = context.label(text, ink, 13f)
            if (url != null) row.setOnClickListener {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            content.addView(row)
        }
    }

    fun sources(context: Context, ink: Int, list: List<Pair<String, String>>) = Panel(context, ink).apply {
        title("🔗 ${list.size} منبع")
        list.forEachIndexed { i, (name, url) -> add("[${i + 1}] $name\n${Uri.parse(url).host.orEmpty()} ↗", url) }
    }.view

    /** بلوک قابل کپی (پرامپت، کد، نامه، جدول) با اسکرول دوطرفه. */
    fun block(context: Context, ink: Int, surface: Int, label: String, body: String, actions: List<Pair<String, () -> Unit>>) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(surface); cornerRadius = context.dp(14).toFloat() }
            setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(8))
            val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(context.label(label, ink, 12f), LinearLayout.LayoutParams(0, -2, 1f))
            actions.forEach { (name, run) -> head.addView(context.label(name, ink, 13f).apply { setOnClickListener { run() } }) }
            addView(head)
            val code = context.label(body, ink, 13f).apply {
                typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true); setHorizontallyScrolling(true)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            }
            val wide = android.widget.HorizontalScrollView(context).apply { addView(code) }
            val tall = object : android.widget.ScrollView(context) {
                override fun onMeasure(w: Int, h: Int) =
                    super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(context.dp(260), View.MeasureSpec.AT_MOST))
                override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
                    // اسکرول داخل بلوک را صفحهٔ گفت‌وگو نگیرد
                    if (canScrollVertically(1) || canScrollVertically(-1)) parent.requestDisallowInterceptTouchEvent(true)
                    return super.onInterceptTouchEvent(e)
                }
            }
            tall.addView(wide)
            addView(tall)
        }

    fun file(context: Context, ink: Int, surface: Int, name: String, image: String?, open: () -> Unit) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.RIGHT
            background = GradientDrawable().apply { setColor(surface); cornerRadius = context.dp(16).toFloat() }
            setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
            val bitmap = image?.let { BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = 4 }) }
            if (bitmap != null) addView(ImageView(context).apply {
                setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = context.dp(220); maxWidth = context.dp(240)
            })
            addView(context.label("📎 $name", ink))
            setOnClickListener { open() }
        }
}
