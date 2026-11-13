package com.example.persianfontkeyboard.wordgame.ui

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import com.example.persianfontkeyboard.wordgame.domain.WordMarkKey
import com.example.persianfontkeyboard.AppLang

/**
 * ابزار مشترک نمایش و ثبت «تیک واژه» برای کارت‌های مرور، واژهٔ روز، کوییز و فرهنگ واژگان.
 * همه‌چیز تابع [WordMarkSettings] است؛ اگر کاربر تیک را خاموش کرده باشد چیزی ثبت یا نشان داده نمی‌شود.
 */
object MarkWidgets {

    /** متن + نشان رنگی تیک در انتها (برای فهرست‌ها). بدون تیک، همان متن برمی‌گردد. */
    fun decorate(ctx: Context, source: String, markKey: String, text: CharSequence): CharSequence {
        val b = WordMarks.badge(ctx, source, markKey) ?: return text
        val sb = SpannableStringBuilder(text)
        val start = sb.length
        sb.append("  ").append(b.text)
        sb.setSpan(ForegroundColorSpan(b.color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun statusText(state: Int): String = when (state) {
        WordMarks.CORRECT -> AppLang.t("✓ آخرین پاسخ شما به این واژه درست بود", "✓ Your last answer to this word was correct")
        WordMarks.WRONG -> AppLang.t("✗ آخرین پاسخ شما به این واژه نادرست بود", "✗ Your last answer to this word was wrong")
        else -> ""
    }

    /** برچسب وضعیت تیک واژه؛ null اگر تیک خاموش است یا واژه هنوز تیک ندارد. */
    fun statusView(ctx: Context, source: String, markKey: String): TextView? {
        val b = WordMarks.badge(ctx, source, markKey) ?: return null
        return TextView(ctx).apply {
            text = statusText(WordMarks.stateOf(markKey))
            textSize = 12f
            setTextColor(b.color)
            gravity = Gravity.CENTER
            textDirection = AppLang.textDirection
            setTypeface(Typeface.DEFAULT_BOLD)
        }
    }

    fun statusView(ctx: Context, source: String, script: String, term: String): TextView? =
        statusView(ctx, source, WordMarkKey.of(script, term))

    /** پیوند «تنظیمات تیک واژه‌ها». */
    fun settingsLink(a: AppCompatActivity, onChanged: () -> Unit = {}): TextView {
        val st = GameStyle(a)
        return TextView(a).apply {
            text = AppLang.t("⚙ تنظیمات تیک واژه‌ها (درست ✓ / خطا ✗)", "⚙ Word tick settings (correct ✓ / wrong ✗)")
            textSize = 12f
            setTextColor(st.secondary)
            gravity = Gravity.CENTER
            minHeight = st.dp(44)
            textDirection = AppLang.textDirection
            setOnClickListener { WordMarkSettingsDialog.show(a, onChanged) }
        }
    }

    /**
     * ردیف خودارزیابی («می‌دانستم ✓ / نمی‌دانستم ✗») برای صفحه‌هایی که پاسخ‌دادنِ خودکار ندارند (واژهٔ روز).
     * اگر تیک این بخش خاموش باشد فقط پیوند تنظیمات نشان داده می‌شود.
     */
    fun selfCheckRow(a: AppCompatActivity, source: String, script: String, term: String): View {
        val st = GameStyle(a)
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val key = WordMarkKey.of(script, term)
        WordMarks.preload(a)
        fun build() {
            box.removeAllViews()
            if (!WordMarkSettings.isActive(a, source)) {
                box.addView(settingsLink(a) { build() })
                return
            }
            statusView(a, source, key)?.let { box.addView(it, st.lp(0)) }
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(st.button(AppLang.t("✗ نمی‌دانستم", "✗ I didn't know"), false) {
                WordMarks.record(a, source, key, false); build()
            }, st.lp(0, 1f))
            row.addView(st.button(AppLang.t("✓ می‌دانستم", "✓ I knew it"), false) {
                WordMarks.record(a, source, key, true); build()
            }, st.lp(0, 1f))
            box.addView(row, st.lp(4))
            box.addView(settingsLink(a) { build() })
        }
        build()
        return box
    }
}
