package com.example.persianfontkeyboard.dictionary

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.MaxHeightScrollView

/**
 * ابزار مشترک پنجره‌های گفتگو که کادر متنی دارند: بالای فرم دو گزینهٔ «کیبورد اپلیکیشن / کیبورد گوشی»
 * و گزینهٔ «استفاده از فونت پیش‌فرض گوشی» می‌آید و کیبورد اپلیکیشن (با اطلاعات خط بالای آن) زیر فرم می‌نشیند.
 */
object KeyboardDialogs {

    /**
     * [form] فرم عمودی پنجره است که [fields] داخل آن‌اند. خروجی را به `setView` پنجره بدهید.
     * [scriptTitle] عنوان دبیره (اختیاری): کیبورد اپلیکیشن با باز شدن اول همین خط را نشان می‌دهد.
     * [bigFields] کادرهایی که متن دبیره می‌گیرند و در حالت فونت اپلیکیشن درشت‌تر نشان داده می‌شوند.
     */
    fun wrap(
        act: AppCompatActivity,
        form: LinearLayout,
        fields: List<EditText>,
        scriptTitle: String? = null,
        bigFields: List<EditText> = emptyList()
    ): View {
        val outer = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val scroll = MaxHeightScrollView(act).apply {
            maxHeightPx = (act.resources.displayMetrics.heightPixels * 0.42f).toInt()
            addView(form)
        }
        outer.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        val kb = AppKeyboardAttach(act, outer, fields)
        kb.preferScript(scriptTitle)

        fun applyFont() {
            for (f in fields) {
                if (f in bigFields) DictFontPrefs.apply(f, 14f, 22f) else DictFontPrefs.apply(f, 14f, 15f)
            }
        }
        form.addView(kb.selector(), 0, LinearLayout.LayoutParams(-1, -2))
        form.addView(DictFontPrefs.checkBox(act) { applyFont() }, 1)
        applyFont()
        return outer
    }
}
