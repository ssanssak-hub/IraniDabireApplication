package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/**
 * نشانه‌های دبیره‌های باستانی همیشه با گلیف خودِ همان Unicode (از فونت پایه‌ی برنامه) کشیده می‌شوند؛
 * حتی اگر فونت انتخاب‌شده این محدوده‌ها را نداشته باشد (که اندروید آن‌وقت به فونت‌های سیستم می‌افتد).
 * بقیه‌ی نویسه‌ها با فونت انتخاب‌شده‌ی برنامه نمایش داده می‌شوند و تغییری نمی‌کنند.
 */
object AncientGlyphs {

    const val BASE_FONT = "irani_dAbirI.ttf"

    private class FontSpan(private val tf: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) { tp.typeface = tf }
        override fun updateMeasureState(tp: TextPaint) { tp.typeface = tf }
    }

    fun baseTypeface(context: Context): Typeface? = try {
        Typeface.createFromAsset(context.assets, "fonts/$BASE_FONT")
    } catch (_: Exception) {
        null
    }

    /** نشانه‌های پهلوی کتابی روی بلوک عبری؛ همیشه با فونت پایه کشیده می‌شوند (نه با حرف‌های عبریِ فونت‌های دیگر). */
    fun isBookHebrew(cp: Int): Boolean = cp in 0x0591..0x05C6 || cp in 0x05D0..0x05F2

    private fun needsBase(cp: Int, covers: (Int) -> Boolean): Boolean =
        isAncient(cp) && (isBookHebrew(cp) || !covers(cp))

    /**
     * بلوک‌های دبیره‌های باستانی و میانه‌ی ایرانی که در برنامه تبدیل می‌شوند.
     * شامل هر سه بخش پهلوی کتابی: بخش یک (استاندارد)، بخش دو (PUA) و بخش سه (روی بلوک عربی).
     */
    fun isAncient(cp: Int): Boolean =
        isBookHebrew(cp) ||
        cp in 0x103A0..0x103DF ||  // پارسی باستان
            cp in 0x10840..0x1085F ||  // آرامی امپراتوری
            cp in 0x10B00..0x10BDF ||  // اوستایی + پارتی + پهلوی سنگ‌نبشته‌ای + پهلوی زبوری + پهلوی کتابی (بخش یک)
            cp in 0x10AC0..0x10AFF ||  // مانوی
            cp in 0xE000..0xE1DF   ||  // پهلوی کتابی بخش دو (بخش کاربر-خصوصی)
            cp in 0xFC92..0xFDAB       // پهلوی کتابی بخش سه (روی بلوک عربی)

    /**
     * نشانه‌های باستانی‌ای را که فونت انتخاب‌شده ندارد (covers=false) با فونت پایه می‌کشد.
     * هر دنباله‌ی پیوسته (با فاصله‌های میانی) فقط یک Span می‌گیرد تا شکل‌دهی حروف چسبان
     * (مانند مانوی و پهلوی زبوری) بین Spanهای جدا شکسته نشود.
     * اگر فونت انتخاب‌شده همه‌ی نشانه‌ها را دارد، متن بدون هیچ تغییری برمی‌گردد.
     */
    fun style(context: Context, text: CharSequence, covers: (Int) -> Boolean): CharSequence {
        var needs = false
        var k = 0
        while (k < text.length) {
            val cp = Character.codePointAt(text, k)
            if (needsBase(cp, covers)) { needs = true; break }
            k += Character.charCount(cp)
        }
        if (!needs) return text
        val base = baseTypeface(context) ?: return text

        val s = SpannableString(text)
        var runStart = -1
        var runEnd = -1
        var i = 0
        fun close() {
            if (runStart >= 0) {
                s.setSpan(FontSpan(base), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                runStart = -1
            }
        }
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val len = Character.charCount(cp)
            when {
                needsBase(cp, covers) -> {
                    if (runStart < 0) runStart = i
                    runEnd = i + len
                }
                runStart >= 0 && (cp == 0x20 || cp == 0x200C) -> { /* فاصله‌ی میان یک دنباله */ }
                else -> close()
            }
            i += len
        }
        close()
        return s
    }

    /** اگر فونت انتخاب‌شده نشانه‌ای از متن را نداشته باشد، فونت پایه؛ وگرنه همان فونت (برای کارت اسم و استیکر). */
    fun typefaceFor(context: Context, text: String, selected: Typeface, covers: (Int) -> Boolean): Typeface {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (needsBase(cp, covers)) return baseTypeface(context) ?: selected
            i += Character.charCount(cp)
        }
        return selected
    }
}
