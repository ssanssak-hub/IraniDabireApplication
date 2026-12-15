package com.example.persianfontkeyboard.glyphrender

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import java.util.WeakHashMap

/**
 * فونت پیش‌فرض اپلیکیشن (فونت پایه) برای همهٔ نمایش‌های رندر خودکار در جدول آموزشی دبیره‌ها و فرهنگ واژگان،
 * و اتصال کیبورد اپلیکیشن / کیبورد گوشی به کادرهای متن رندر.
 */
object RenderFont {

    /** فونت پیش‌فرض اپلیکیشن؛ اگر در دسترس نبود فونت سیستم. */
    fun app(ctx: Context): Typeface = AncientGlyphs.baseTypeface(ctx.applicationContext) ?: Typeface.DEFAULT

    /** کل متن با فونت پیش‌فرض اپلیکیشن. */
    fun style(ctx: Context, text: CharSequence): CharSequence = AncientGlyphs.styleAll(ctx, text)

    /** برچسب عادی + نویسه‌ها/حرف‌ها که فقط خودِ آن‌ها با فونت پیش‌فرض اپلیکیشن کشیده می‌شوند. */
    fun label(ctx: Context, prefix: String, letters: String, suffix: String = ""): CharSequence =
        SpannableStringBuilder(prefix).append(style(ctx, letters)).append(suffix)

    // ───────────────────────── کیبوردها ─────────────────────────

    private val attaches = WeakHashMap<Activity, AppKeyboardAttach>()
    private val boxes = WeakHashMap<Activity, EditText>()

    /** کادر متنِ پایدار رندرِ هر صفحه (با عوض‌شدن دبیره دوباره ساخته نمی‌شود تا کیبورد به آن وصل بماند). */
    fun renderBox(act: AppCompatActivity): EditText =
        boxes.getOrPut(act) {
            EditText(act).apply { typeface = app(act) }
        }

    private fun collectEdits(v: View, out: MutableList<EditText>) {
        if (v is EditText) { out.add(v); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) collectEdits(v.getChildAt(i), out)
    }

    /**
     * کیبورد اپلیکیشن و کیبورد گوشی را به کادر رندر و کادرهای متنِ موجود صفحه (مثل جست‌وجو) وصل می‌کند.
     * یک‌بار برای هر صفحه ساخته می‌شود؛ پنل کیبورد پایین صفحه می‌نشیند.
     * @return null اگر صفحه چیدمان ستونی نداشت.
     */
    fun keyboards(act: AppCompatActivity, box: EditText): AppKeyboardAttach? {
        attaches[act]?.let { return it }
        val content = act.findViewById<ViewGroup>(android.R.id.content) ?: return null
        val root = content.getChildAt(0) as? LinearLayout ?: return null
        val inputs = ArrayList<EditText>()
        collectEdits(root, inputs)
        if (inputs.none { it === box }) inputs.add(box)
        val a = AppKeyboardAttach(act, root, inputs)
        attaches[act] = a
        return a
    }
}
