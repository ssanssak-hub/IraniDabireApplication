package com.example.persianfontkeyboard.translate

import android.content.Context
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.tasks.await

/**
 * تشخیص زبان متن (آفلاین): اول از روی خط نوشتار (کره‌ای، ژاپنی، فارسی/عربی، باستانی …)،
 * و برای خط لاتین و سیریلیک با مدل تشخیص زبان ML Kit که همراه برنامه است.
 */
object TranslateDetect {

    private val client by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.35f).build()
        )
    }

    private fun isAncient(cp: Int): Boolean =
        cp in 0x103A0..0x103DF || cp in 0x10B00..0x10BAF || cp in 0x10AC0..0x10AFF ||
            cp in 0x10840..0x1085F || cp in 0x10F00..0x10FFF || cp == 0xFBCE

    /** کد زبان تشخیص‌داده‌شده؛ برای متن باستانی [TranslateLangs.ANCIENT]. هیچ‌وقت خالی برنمی‌گردد. */
    suspend fun detect(ctx: Context, text: String): String {
        val sample = text.take(600)
        var letters = 0
        var ancient = 0
        var arabic = 0
        var latin = 0
        var cyrillic = 0
        var hangul = 0
        var kana = 0
        var han = 0
        var other: Character.UnicodeScript? = null
        var otherCount = 0
        var i = 0
        while (i < sample.length) {
            val cp = sample.codePointAt(i)
            i += Character.charCount(cp)
            if (!Character.isLetter(cp)) continue
            letters++
            if (isAncient(cp)) {
                ancient++
                continue
            }
            when (val sc = Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.ARABIC -> arabic++
                Character.UnicodeScript.LATIN -> latin++
                Character.UnicodeScript.CYRILLIC -> cyrillic++
                Character.UnicodeScript.HANGUL -> hangul++
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> kana++
                Character.UnicodeScript.HAN -> han++
                else -> {
                    if (other == sc) otherCount++ else if (otherCount == 0) {
                        other = sc
                        otherCount = 1
                    }
                }
            }
        }
        if (letters == 0) return fallback()
        if (ancient * 10 >= letters * 3) return TranslateLangs.ANCIENT
        if (hangul > letters / 3) return "ko"
        if (kana > 0 && kana + han > letters / 3) return "ja"
        if (han > letters / 3) return "zh"
        if (arabic > letters / 2) return arabicScriptLang(sample)
        val scriptLang = when (other) {
            Character.UnicodeScript.GREEK -> "el"
            Character.UnicodeScript.HEBREW -> "he"
            Character.UnicodeScript.THAI -> "th"
            Character.UnicodeScript.DEVANAGARI -> "hi"
            Character.UnicodeScript.BENGALI -> "bn"
            Character.UnicodeScript.TAMIL -> "ta"
            Character.UnicodeScript.TELUGU -> "te"
            Character.UnicodeScript.KANNADA -> "kn"
            Character.UnicodeScript.GUJARATI -> "gu"
            Character.UnicodeScript.GEORGIAN -> "ka"
            Character.UnicodeScript.ARMENIAN -> "hy"
            else -> null
        }
        if (scriptLang != null && otherCount > letters / 3) return scriptLang
        if (latin + cyrillic > 0) {
            return try {
                val tag = client.identifyLanguage(sample).await()
                if (tag == "und" || tag.isBlank()) fallbackLatin(cyrillic > latin) else tag.substringBefore('-')
            } catch (_: Throwable) {
                fallbackLatin(cyrillic > latin)
            }
        }
        return fallback()
    }

    private fun fallback(): String = TranslateSettings.defaultTarget().let { if (it == "fa") "en" else "fa" }

    private fun fallbackLatin(cyr: Boolean): String = if (cyr) "ru" else "en"

    /** فارسی، عربی یا اردو از روی حرف‌های ویژه. */
    private fun arabicScriptLang(s: String): String {
        var fa = 0
        var ar = 0
        var ur = 0
        // حرف‌های ویژهٔ کردی سورانی
        if (s.count { it in "ڵڕۆێ" } >= 2) return "ckb"
        for (ch in s) {
            when (ch) {
                'پ', 'چ', 'ژ', 'گ', 'ک', 'ی', '\u200c', 'ۀ' -> fa++
                'ك', 'ي', 'ة', 'ى' -> ar++
                'ٹ', 'ڈ', 'ڑ', 'ں', 'ھ', 'ے', 'ہ' -> ur++
                in '۰'..'۹' -> fa++
            }
        }
        return when {
            ur > 0 && ur >= fa -> "ur"
            fa > 0 && fa >= ar -> "fa"
            ar > 0 -> "ar"
            else -> "fa"
        }
    }
}
