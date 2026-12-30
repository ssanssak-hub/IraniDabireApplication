package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import com.google.mlkit.nl.translate.TranslateLanguage

/** یک زبان قابل ترجمه. [code] کد ISO (مثل fa، en، ar). */
class TLang(val code: String, val fa: String, val en: String, val rtl: Boolean = false) {
    val name: String get() = if (AppLang.isEnglish) en else fa
}

/**
 * فهرست زبان‌های «موتور ترجمه».
 * زبان‌های دارای بستهٔ آفلاین ML Kit (حدود ۵۹ زبان) + چند زبان اضافه که فقط با موتورهای آنلاین/هوش مصنوعی ترجمه می‌شوند.
 */
object TranslateLangs {

    /** «تشخیص خودکار زبان مبدأ» */
    const val AUTO = "auto"

    /** متن به خط باستانی (از روی بلوک‌های Unicode تشخیص داده می‌شود)؛ با دیکشنری‌های برنامه ترجمه می‌شود. */
    const val ANCIENT = "anc"

    val all: List<TLang> = listOf(
        TLang("fa", "فارسی", "Persian", true),
        TLang("en", "انگلیسی", "English"),
        TLang("ar", "عربی", "Arabic", true),
        TLang("tr", "ترکی استانبولی", "Turkish"),
        TLang("ru", "روسی", "Russian"),
        TLang("de", "آلمانی", "German"),
        TLang("fr", "فرانسوی", "French"),
        TLang("es", "اسپانیایی", "Spanish"),
        TLang("it", "ایتالیایی", "Italian"),
        TLang("pt", "پرتغالی", "Portuguese"),
        TLang("zh", "چینی", "Chinese"),
        TLang("ja", "ژاپنی", "Japanese"),
        TLang("ko", "کره‌ای", "Korean"),
        TLang("hi", "هندی", "Hindi"),
        TLang("ur", "اردو", "Urdu", true),
        TLang("he", "عبری", "Hebrew", true),
        TLang("nl", "هلندی", "Dutch"),
        TLang("pl", "لهستانی", "Polish"),
        TLang("uk", "اوکراینی", "Ukrainian"),
        TLang("el", "یونانی", "Greek"),
        TLang("sv", "سوئدی", "Swedish"),
        TLang("no", "نروژی", "Norwegian"),
        TLang("da", "دانمارکی", "Danish"),
        TLang("fi", "فنلاندی", "Finnish"),
        TLang("cs", "چکی", "Czech"),
        TLang("sk", "اسلواکی", "Slovak"),
        TLang("hu", "مجاری", "Hungarian"),
        TLang("ro", "رومانیایی", "Romanian"),
        TLang("bg", "بلغاری", "Bulgarian"),
        TLang("hr", "کرواتی", "Croatian"),
        TLang("sl", "اسلوونیایی", "Slovenian"),
        TLang("mk", "مقدونی", "Macedonian"),
        TLang("sq", "آلبانیایی", "Albanian"),
        TLang("lt", "لیتوانیایی", "Lithuanian"),
        TLang("lv", "لتونیایی", "Latvian"),
        TLang("et", "استونیایی", "Estonian"),
        TLang("be", "بلاروسی", "Belarusian"),
        TLang("ka", "گرجی", "Georgian"),
        TLang("is", "ایسلندی", "Icelandic"),
        TLang("ga", "ایرلندی", "Irish"),
        TLang("cy", "ولزی", "Welsh"),
        TLang("mt", "مالتی", "Maltese"),
        TLang("ca", "کاتالان", "Catalan"),
        TLang("gl", "گالیسیایی", "Galician"),
        TLang("eo", "اسپرانتو", "Esperanto"),
        TLang("af", "آفریکانس", "Afrikaans"),
        TLang("sw", "سواحیلی", "Swahili"),
        TLang("ht", "کریول هائیتی", "Haitian Creole"),
        TLang("id", "اندونزیایی", "Indonesian"),
        TLang("ms", "مالایی", "Malay"),
        TLang("tl", "تاگالوگ (فیلیپینی)", "Tagalog"),
        TLang("vi", "ویتنامی", "Vietnamese"),
        TLang("th", "تایلندی", "Thai"),
        TLang("bn", "بنگالی", "Bengali"),
        TLang("gu", "گجراتی", "Gujarati"),
        TLang("kn", "کانادا", "Kannada"),
        TLang("mr", "مراتی", "Marathi"),
        TLang("ta", "تامیلی", "Tamil"),
        TLang("te", "تلوگو", "Telugu"),
        // زبان‌های بدون بستهٔ آفلاین ML Kit (آنلاین / هوش مصنوعی)
        TLang("az", "ترکی آذربایجانی", "Azerbaijani"),
        TLang("uz", "ازبکی", "Uzbek"),
        TLang("kk", "قزاقی", "Kazakh"),
        TLang("tk", "ترکمنی", "Turkmen"),
        TLang("ug", "اویغوری", "Uyghur", true),
        TLang("tg", "تاجیکی", "Tajik"),
        TLang("hy", "ارمنی", "Armenian"),
        TLang("ku", "کردی (کرمانجی)", "Kurdish (Kurmanji)"),
        TLang("ckb", "کردی سورانی", "Kurdish (Sorani)", true),
        TLang("ps", "پشتو", "Pashto", true),
        TLang("sd", "سندی", "Sindhi", true),
        TLang("sr", "صربی", "Serbian"),
        TLang("bs", "بوسنیایی", "Bosnian"),
        TLang("la", "لاتین", "Latin"),
        TLang("pa", "پنجابی", "Punjabi"),
        TLang("ml", "مالایالام", "Malayalam"),
        TLang("ne", "نپالی", "Nepali"),
        TLang("si", "سینهالی", "Sinhala"),
        TLang("km", "خمری", "Khmer"),
        TLang("my", "برمه‌ای", "Burmese"),
        TLang("mn", "مغولی", "Mongolian"),
        TLang("am", "امهری", "Amharic"),
        TLang("so", "سومالی", "Somali"),
        TLang("ha", "هوسایی", "Hausa"),
        TLang("yo", "یوروبایی", "Yoruba"),
        TLang("zu", "زولو", "Zulu"),
        TLang("jv", "جاوه‌ای", "Javanese"),
        // زبان‌هایی که مدل آفلاین tinytranslate هم دارد
        TLang("as", "آسامی", "Assamese"),
        TLang("ba", "باشقیری", "Bashkir"),
        TLang("ky", "قرقیزی", "Kyrgyz"),
        TLang("lo", "لائوسی", "Lao"),
        TLang("or", "اوریه", "Odia"),
        TLang("tt", "تاتاری", "Tatar"),
        TLang("yue", "کانتونی", "Cantonese")
    )

    private val byCode: Map<String, TLang> = all.associateBy { it.code }

    fun find(code: String?): TLang? = if (code == null) null else byCode[code]

    /** نام قابل نمایش زبان (به زبان برنامه). */
    fun nameOf(code: String?): String = when (code) {
        null, "" -> ""
        AUTO -> AppLang.t("تشخیص خودکار", "Auto-detect")
        ANCIENT -> AppLang.t("خط باستانی", "Ancient script")
        else -> find(code)?.name ?: code
    }

    /** نام انگلیسی زبان (برای دستور هوش مصنوعی). */
    fun englishName(code: String): String = when (code) {
        AUTO -> "the source language (detect it automatically)"
        ANCIENT -> "an ancient Iranian language"
        else -> find(code)?.en ?: code
    }

    fun isRtl(code: String): Boolean = find(code)?.rtl ?: false

    /** آیا بستهٔ آفلاین ML Kit برای این زبان وجود دارد؟ */
    fun hasOfflinePack(code: String): Boolean = try {
        TranslateLanguage.fromLanguageTag(code) != null
    } catch (_: Throwable) {
        false
    }

    /** زبان‌های دارای بستهٔ آفلاین، به ترتیب فهرست. */
    fun offlinePackLanguages(): List<TLang> = all.filter { hasOfflinePack(it.code) }

    /** فهرست مبدأ: «تشخیص خودکار» + همهٔ زبان‌ها. */
    fun sourceCodes(): List<String> = listOf(AUTO) + all.map { it.code }

    fun targetCodes(): List<String> = all.map { it.code }
}
