package com.example.persianfontkeyboard.translate

/*
 * سیاست «زبان زیرنویس»؛ بدون وابستگی به اندروید.
 *
 *  • «هر زبانی»: همان متن اصلی، به هر زبانی که باشد، نشان داده می‌شود.
 *  • زبان مشخص + حالت «فقط زبان انتخابی»: فقط متنی نشان داده می‌شود که به همان زبان است
 *    (ترجمهٔ آماده، یا متن اصلی وقتی از قبل به همان زبان است). تا ترجمه نرسیده چیزی نشان داده نمی‌شود.
 *  • زبان مشخص + بدون محدودیت: رفتار قدیمی (تا آماده‌شدن ترجمه، متن اصلی).
 */
object SubtitleLangPolicy {

    /** متنِ قابل نمایش، یا null اگر فعلاً نباید چیزی نشان داد. */
    fun pick(
        original: String,
        translated: String?,
        sourceLang: String?,
        target: String,
        anyLanguage: Boolean,
        strict: Boolean,
        mode: Int
    ): CaptionText? {
        if (anyLanguage) return CaptionText(original, null)
        if (strict) {
            val tr = translated?.trim().orEmpty()
            if (tr.isNotEmpty()) return CaptionText(tr, null)
            if (!sourceLang.isNullOrBlank() && sourceLang == target) return CaptionText(original, null)
            return null
        }
        return CaptionMix.mix(original, translated, mode)
    }

    /** آیا متن نیمه‌کارهٔ گفتار (به زبان اصلی) را می‌شود نشان داد؟ */
    fun canShowPartial(sourceLang: String?, target: String, anyLanguage: Boolean, strict: Boolean): Boolean =
        anyLanguage || !strict || (!sourceLang.isNullOrBlank() && sourceLang == target)
}
