package com.example.persianfontkeyboard.translate

import android.graphics.Typeface
import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/**
 * قلمِ دلخواه برای متن زیرنویس (در همهٔ نسخه‌های اندروید؛ TypefaceSpan رسمی فقط از API 28 هست).
 * برای «فونت پیش‌فرض گوشی» از Typeface.DEFAULT استفاده می‌شود.
 */
class SubtitleFontSpan(private val face: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(ds: TextPaint) {
        ds.typeface = face
    }

    override fun updateMeasureState(paint: TextPaint) {
        paint.typeface = face
    }
}
