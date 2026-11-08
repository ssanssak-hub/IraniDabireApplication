package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.SpannableString
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.widget.EditText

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
        FontManager.createTypefaceOrNull(context, BASE_FONT) // نسخهٔ به‌روزشدهٔ دانلودی، وگرنه فایل داخل APK
    } catch (_: Exception) {
        null
    }

    /** نشانه‌های پهلوی کتابی روی بلوک عبری؛ همیشه با فونت پایه کشیده می‌شوند (نه با حرف‌های عبریِ فونت‌های دیگر). */
    fun isBookHebrew(cp: Int): Boolean = cp in 0x0591..0x05C6 || cp in 0x05D0..0x05F4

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
            cp in 0x10F00..0x10F6F ||  // سغدی باستان + سغدی
            cp in 0x10FB0..0x10FFF ||  // خوارزمی + الیمایی
            cp in 0xE000..0xE1DF   ||  // پهلوی کتابی بخش دو (بخش کاربر-خصوصی)
            cp in 0xFC92..0xFDAB ||    // پهلوی کتابی بخش سه (روی بلوک عربی)
            cp == 0xFBCE               // حرف نوین اوستایی (برای y)

    /**
     * دبیره ایرانی روی کدپوینت‌های لاتین/یونانی/ارمنی ساخته شده و فقط با فونت پایه‌ی برنامه درست دیده می‌شود؛
     * پس کل متن (بدون توجه به فونت انتخاب‌شده) با فونت پایه کشیده می‌شود.
     */
    fun styleAll(context: Context, text: CharSequence): CharSequence {
        if (text.isEmpty()) return text
        val base = baseTypeface(context) ?: return text
        val s = SpannableString(text)
        s.setSpan(FontSpan(base), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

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

    /**
     * نشانگر مخصوص [keepAncientFont]: فقط همین spanها پاک و دوباره ساخته می‌شوند تا spanهای دیگر
     * (کیبورد، تنظیمات متن) خراب نشوند.
     */
    private class ScriptRunSpan(private val tf: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) { tp.typeface = tf }
        override fun updateMeasureState(tp: TextPaint) { tp.typeface = tf }
    }

    /** دنباله‌های پیوستهٔ نشانه‌های باستانی (با فاصله و ZWNJ میانی) به‌صورت [شروع، پایان). */
    private fun ancientRuns(text: CharSequence): List<IntArray> {
        val out = ArrayList<IntArray>()
        var runStart = -1
        var runEnd = -1
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val len = Character.charCount(cp)
            when {
                isAncient(cp) -> {
                    if (runStart < 0) runStart = i
                    runEnd = i + len
                }
                runStart >= 0 && (cp == 0x20 || cp == 0x200C) -> { /* فاصلهٔ میان یک دنباله */ }
                else -> if (runStart >= 0) { out.add(intArrayOf(runStart, runEnd)); runStart = -1 }
            }
            i += len
        }
        if (runStart >= 0) out.add(intArrayOf(runStart, runEnd))
        return out
    }

    /**
     * وقتی فونتِ کلِ یک کادر با «فونت منو» عوض می‌شود، نشانه‌های باستانی همچنان باید با فونت دبیره
     * کشیده شوند (فونت منو آن‌ها را ندارد و اندروید به فونت سیستم می‌افتد). این تابع فقط دنباله‌های
     * باستانی را با [scriptFace] می‌کشد و بقیهٔ نویسه‌ها (فارسی، لاتین، عدد) را به فونت کادر می‌سپارد.
     * [covers] مشخص می‌کند فونت [scriptFace] کدام نشانه‌ها را دارد؛ برای بقیه فونت پایه به کار می‌رود.
     */
    fun styleKeepScript(
        context: Context,
        text: CharSequence,
        scriptFace: Typeface,
        covers: (Int) -> Boolean
    ): CharSequence {
        val runs = ancientRuns(text)
        if (runs.isEmpty()) return text
        val base = baseTypeface(context)
        val s = SpannableString(text)
        for (r in runs) {
            var needBase = false
            var k = r[0]
            while (k < r[1]) {
                val cp = Character.codePointAt(text, k)
                if (needsBase(cp, covers)) { needBase = true; break }
                k += Character.charCount(cp)
            }
            s.setSpan(FontSpan(if (needBase) (base ?: scriptFace) else scriptFace), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return s
    }

    /**
     * همان کار [styleKeepScript] برای کادرِ قابل‌ویرایش: با هر تغییر متن، دنباله‌های باستانی با
     * فونتِ برگردانده‌شده از [faceFor] کشیده می‌شوند. [faceFor] متن همان دنباله را می‌گیرد.
     * اگر دوباره صدا زده شود، ناظر قبلی همین کادر جایگزین می‌شود (ناظر تکراری ساخته نمی‌شود).
     */
    fun keepAncientFont(et: EditText, faceFor: (String) -> Typeface?) {
        keepers.remove(et)?.let { et.removeTextChangedListener(it) }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (e == null) return
                refreshKeeper(e, faceFor)
            }
        }
        keepers[et] = watcher
        et.addTextChangedListener(watcher)
        et.text?.let { refreshKeeper(it, faceFor) }
    }

    /** ناظر [keepAncientFont] را برمی‌دارد و spanهای ساخته‌شده را پاک می‌کند. */
    fun releaseAncientFont(et: EditText) {
        keepers.remove(et)?.let { et.removeTextChangedListener(it) }
        val e = et.text ?: return
        e.getSpans(0, e.length, ScriptRunSpan::class.java).forEach { e.removeSpan(it) }
    }

    private val keepers = java.util.WeakHashMap<EditText, TextWatcher>()

    private fun refreshKeeper(e: Editable, faceFor: (String) -> Typeface?) {
        e.getSpans(0, e.length, ScriptRunSpan::class.java).forEach { e.removeSpan(it) }
        for (r in ancientRuns(e)) {
            val face = faceFor(e.subSequence(r[0], r[1]).toString()) ?: continue
            e.setSpan(ScriptRunSpan(face), r[0], r[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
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
