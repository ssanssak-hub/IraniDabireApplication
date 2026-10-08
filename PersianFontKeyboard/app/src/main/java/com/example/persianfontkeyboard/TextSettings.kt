package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.widget.EditText
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Button
import androidx.appcompat.app.AlertDialog

/** تنظیمات مشترک متن در ویرایشگر اصلی، تبدیل دبیره و طراحی آزاد. */
data class TextSettings(
    val alignment: Int = 0, // 0 auto/right, 1 center, 2 left, 3 justify
    val lineSpacing: Float = 0f,
    val lineNumbering: Boolean = false,
    val effect: Int = 0, // normal, bold, italic, bold+italic, underline, strike
    val shadow: Boolean = false,
    val shadowRadius: Float = 5f,
    val shadowDx: Float = 2f,
    val shadowDy: Float = 2f,
    val shadowColor: Int = Color.DKGRAY,
    val fancyScale: Int = 0 // none, centerLarge, centerSmall, wave, crown
) {
    companion object {
        private const val PREFS = "text_settings"
        private const val A = "alignment"
        private const val LS = "line_spacing"
        private const val LN = "line_numbering"
        private const val EF = "effect"
        private const val SH = "shadow"
        private const val SR = "shadow_radius"
        private const val DX = "shadow_dx"
        private const val DY = "shadow_dy"
        private const val SC = "shadow_color"
        private const val FS = "fancy_scale"

        fun load(context: Context): TextSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return TextSettings(
                alignment = p.getInt(A, 0), lineSpacing = p.getFloat(LS, 0f),
                lineNumbering = p.getBoolean(LN, false), effect = p.getInt(EF, 0),
                shadow = p.getBoolean(SH, false), shadowRadius = p.getFloat(SR, 5f),
                shadowDx = p.getFloat(DX, 2f), shadowDy = p.getFloat(DY, 2f),
                shadowColor = p.getInt(SC, Color.DKGRAY), fancyScale = p.getInt(FS, 0)
            )
        }

        fun save(context: Context, s: TextSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(A, s.alignment).putFloat(LS, s.lineSpacing)
                .putBoolean(LN, s.lineNumbering).putInt(EF, s.effect)
                .putBoolean(SH, s.shadow).putFloat(SR, s.shadowRadius)
                .putFloat(DX, s.shadowDx).putFloat(DY, s.shadowDy)
                .putInt(SC, s.shadowColor).putInt(FS, s.fancyScale).apply()
        }

        fun alignmentGravity(s: TextSettings): Int = when (s.alignment) {
            1 -> Gravity.CENTER_HORIZONTAL
            2 -> Gravity.START
            3 -> Gravity.FILL_HORIZONTAL
            else -> Gravity.END
        }

        fun alignmentLabel(s: TextSettings) = when (s.alignment) {
            1 -> "وسط"
            2 -> "چپ"
            3 -> "دوطرفه"
            else -> "راست"
        }

        fun effectLabel(s: TextSettings) = when (s.effect) {
            1 -> "ضخیم"
            2 -> "ایتالیک"
            3 -> "ضخیم + ایتالیک"
            4 -> "زیرخط"
            5 -> "خط‌خورده"
            else -> "معمولی"
        }

        fun fancyLabel(s: TextSettings) = when (s.fancyScale) {
            1 -> "وسط کلمه بزرگ‌تر"
            2 -> "وسط کلمه کوچک‌تر"
            3 -> "موجی"
            4 -> "تاج کلاسیک"
            else -> "معمولی"
        }
    }
}

/** افکت فانتزی با حفظ متن واقعی و بدون تغییر محتوای آن. */
private class FancyScaleSpan(private val scale: Float) : RelativeSizeSpan(scale)

object TextSettingsApplier {
    fun apply(view: TextView, settings: TextSettings) {
        view.gravity = view.gravity and Gravity.VERTICAL_GRAVITY_MASK or TextSettings.alignmentGravity(settings)
        view.setLineSpacing(settings.lineSpacing, 1f)
        view.setShadowLayer(
            if (settings.shadow) settings.shadowRadius else 0f,
            if (settings.shadow) settings.shadowDx else 0f,
            if (settings.shadow) settings.shadowDy else 0f,
            settings.shadowColor
        )
        val base = when (settings.effect) {
            1 -> Typeface.BOLD
            2 -> Typeface.ITALIC
            3 -> Typeface.BOLD_ITALIC
            else -> Typeface.NORMAL
        }
        view.setTypeface(view.typeface ?: Typeface.DEFAULT, base)
        applySpans(view, settings)
    }

    fun applySpansTo(text: Spannable, settings: TextSettings) {
        applySpansInternal(text, settings)
    }

    private fun applySpans(view: TextView, settings: TextSettings) {
        val e: Spannable = when (val value = view.text) {
            is Spannable -> value
            else -> android.text.SpannableStringBuilder(value)
        }
        if (view.text !is Spannable) view.text = e
        applySpansInternal(e, settings)
    }

    private fun applySpansInternal(e: Spannable, settings: TextSettings) {
        e.getSpans(0, e.length, FancyScaleSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, UnderlineSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, StrikethroughSpan::class.java).forEach { e.removeSpan(it) }
        if (settings.effect == 4 && e.isNotEmpty()) e.setSpan(UnderlineSpan(), 0, e.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (settings.effect == 5 && e.isNotEmpty()) e.setSpan(StrikethroughSpan(), 0, e.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (settings.fancyScale == 0 || e.isEmpty()) return
        val text = e.toString()
        var start = 0
        while (start < text.length) {
            while (start < text.length && text[start].isWhitespace()) start++
            if (start >= text.length) break
            var end = start
            while (end < text.length && !text[end].isWhitespace()) end++
            val len = end - start
            if (len >= 2) {
                val mid = start + len / 2
                when (settings.fancyScale) {
                    1 -> e.setSpan(FancyScaleSpan(1.38f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    2 -> e.setSpan(FancyScaleSpan(0.72f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    3 -> {
                        e.setSpan(FancyScaleSpan(1.22f), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (len > 2) e.setSpan(FancyScaleSpan(1.38f), mid, mid + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        e.setSpan(FancyScaleSpan(1.22f), end - 1, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    4 -> e.setSpan(FancyScaleSpan(1.55f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            start = end
        }
    }

    fun showDialog(activity: androidx.appcompat.app.AppCompatActivity, onApplied: (TextSettings) -> Unit) {
        var s = TextSettings.load(activity)
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 4, 18, 4) }
        fun title(t: String) = TextView(activity).apply { text = t; textSize = 12f; setPadding(0, 10, 0, 4) }

        box.addView(title("تراز متن"))
        val align = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("راست", "وسط", "چپ", "دوطرفه").forEachIndexed { i, label ->
            align.addView(Button(activity).apply {
                text = label; isAllCaps = false
                setOnClickListener { s = s.copy(alignment = i); align.childrenButtons().forEachIndexed { j, b -> b.alpha = if (j == i) 1f else .55f } }
                alpha = if (i == s.alignment) 1f else .55f
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(align)

        box.addView(title("فاصله بین خطوط"))
        val spacing = SeekBar(activity).apply { max = 40; progress = (s.lineSpacing * 4f).toInt().coerceIn(0, 40) }
        val spacingLabel = TextView(activity).apply { text = "${s.lineSpacing.toInt()}dp"; textSize = 11f }
        spacing.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar, p: Int, fromUser: Boolean) { s = s.copy(lineSpacing = p / 4f); spacingLabel.text = "${s.lineSpacing}dp" }
            override fun onStartTrackingTouch(b: SeekBar) {}
            override fun onStopTrackingTouch(b: SeekBar) {}
        })
        box.addView(spacing); box.addView(spacingLabel)

        box.addView(title("افکت متن"))
        box.addView(Button(activity).apply {
            text = TextSettings.effectLabel(s); isAllCaps = false
            setOnClickListener {
                val next = (s.effect + 1) % 6; s = s.copy(effect = next); text = TextSettings.effectLabel(s)
            }
        })
        box.addView(title("افکت فانتزی اندازه حروف"))
        box.addView(Button(activity).apply {
            text = TextSettings.fancyLabel(s); isAllCaps = false
            setOnClickListener {
                val next = (s.fancyScale + 1) % 5; s = s.copy(fancyScale = next); text = TextSettings.fancyLabel(s)
            }
        })
        box.addView(title("سایه"))
        box.addView(Button(activity).apply {
            text = if (s.shadow) "سایه: روشن" else "سایه: خاموش"; isAllCaps = false
            setOnClickListener { s = s.copy(shadow = !s.shadow); text = if (s.shadow) "سایه: روشن" else "سایه: خاموش" }
        })
        box.addView(Button(activity).apply {
            text = "شدت و جهت سایه"; isAllCaps = false
            setOnClickListener {
                val next = if (s.shadowRadius >= 10f) 2f else s.shadowRadius + 2f
                s = s.copy(shadowRadius = next, shadowDx = next / 2f, shadowDy = next / 2f)
                ToastCompat.show(activity, "سایه: شعاع ${next.toInt()}px")
            }
        })
        box.addView(Button(activity).apply {
            text = if (s.lineNumbering) "شماره‌گذاری خطوط: روشن" else "شماره‌گذاری خطوط: خاموش"; isAllCaps = false
            setOnClickListener { s = s.copy(lineNumbering = !s.lineNumbering); text = if (s.lineNumbering) "شماره‌گذاری خطوط: روشن" else "شماره‌گذاری خطوط: خاموش" }
        })

        AlertDialog.Builder(activity).setTitle("تنظیمات متن").setView(box)
            .setPositiveButton("اعمال") { _, _ -> TextSettings.save(activity, s); onApplied(s) }
            .setNegativeButton("انصراف", null).show()
    }

    private fun LinearLayout.childrenButtons(): List<Button> = (0 until childCount).mapNotNull { getChildAt(it) as? Button }
}

private object ToastCompat {
    fun show(context: Context, message: String) = android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}
