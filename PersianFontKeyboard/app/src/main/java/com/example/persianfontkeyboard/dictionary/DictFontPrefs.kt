package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Typeface
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.TextColorManager

/**
 * انتخاب فونت متن‌هایی که کاربر در فرهنگ واژگان می‌نویسد یا می‌بیند
 * (جستجوی واژه، ارسال نظر، نظرهای کاربران، تالار گفتگو، ویرایش واژه).
 *
 *  - حالت پیش‌فرض: فونت پیش‌فرض اپلیکیشن
 *  - اگر «استفاده از فونت پیش‌فرض گوشی» روشن شود: فونت سیستم گوشی
 *
 * این انتخاب یکی است و در همهٔ این صفحه‌ها یکسان اعمال می‌شود.
 */
object DictFontPrefs {

    private const val PREFS = "dict_ui_prefs"
    private const val KEY_PHONE_FONT = "use_phone_font"

    fun usePhoneFont(c: Context): Boolean =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PHONE_FONT, false)

    fun setUsePhoneFont(c: Context, on: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PHONE_FONT, on).apply()
    }

    /** فونت فعلی: فونت پیش‌فرض اپلیکیشن، یا فونت سیستم گوشی اگر کاربر آن را خواسته باشد. */
    fun typeface(c: Context): Typeface =
        if (usePhoneFont(c)) Typeface.DEFAULT else (AncientGlyphs.baseTypeface(c) ?: Typeface.DEFAULT)

    /** فقط فونت را روی view می‌گذارد (اندازهٔ متن دست‌نخورده می‌ماند). */
    fun applyFace(tv: TextView) {
        val sel = (tv as? EditText)?.selectionStart ?: -1
        tv.typeface = typeface(tv.context)
        if (tv is EditText && sel in 0..tv.length()) tv.setSelection(sel)
    }

    /**
     * فونت و اندازهٔ متن را با انتخاب کاربر تنظیم می‌کند.
     * فونت‌های خط‌های باستانی ریزتر هستند، پس در حالت فونت اپلیکیشن می‌شود اندازهٔ بزرگ‌تری داد.
     */
    fun apply(tv: TextView, phoneSp: Float, appSp: Float = phoneSp) {
        val phone = usePhoneFont(tv.context)
        val sel = (tv as? EditText)?.selectionStart ?: -1
        tv.typeface = typeface(tv.context)
        tv.textSize = if (phone) phoneSp else appSp
        if (tv is EditText && sel in 0..tv.length()) tv.setSelection(sel)
    }

    /** چک‌باکس «استفاده از فونت پیش‌فرض گوشی»؛ با هر تغییر، [onChange] صدا زده می‌شود. */
    fun checkBox(act: AppCompatActivity, onChange: () -> Unit): CheckBox = CheckBox(act).apply {
        text = com.example.persianfontkeyboard.AppLang.t("استفاده از فونت پیش‌فرض گوشی", "Use the phone's default font")
        textSize = 12f
        setTextColor(TextColorManager.getColor(act))
        isChecked = usePhoneFont(act)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        setOnCheckedChangeListener { _, on ->
            setUsePhoneFont(act, on)
            onChange()
        }
    }
}
