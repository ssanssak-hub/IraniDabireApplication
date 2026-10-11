package com.example.persianfontkeyboard.dictionary

data class Language(
    val id: String,
    val fa: String,
    val en: String,
    val group: String,
    val rtl: Boolean,
    val script: String
)

/** فهرست زبان‌ها (برگرفته از سند مشخصات). شناسه‌ها یکتا و پایدارند؛ در دیتابیس ذخیره می‌شوند. */
object LanguageCatalog {

    const val G_ANCIENT_IRAN = "زبان‌های باستانی ایران و فلات"
    const val G_NEAR_EAST = "بین‌النهرین و خاور نزدیک"
    const val G_SEMITIC_EGYPT = "سامی و مصری"
    const val G_MODERN_IRANIAN = "زبان‌های امروزی ایرانی"
    const val G_MODERN_OTHER = "غیرایرانیِ رایج در ایران"

    private const val CUNEIFORM = "میخی"
    private const val PERSO_ARABIC = "فارسی-عربی"

    private fun l(id: String, fa: String, en: String, g: String, rtl: Boolean, script: String) =
        Language(id, fa, en, g, rtl, script)

    val all: List<Language> = listOf(
        l("old_persian", "پارسی باستان", "Old Persian", G_ANCIENT_IRAN, false, "میخی پارسی باستان"),
        l("middle_persian", "پارسی میانه / پهلوی", "Middle Persian", G_ANCIENT_IRAN, true, "پهلوی"),
        l("parthian", "پارتی / اشکانی", "Parthian", G_ANCIENT_IRAN, true, "پارتی سنگ‌نبشته‌ای"),
        l("sogdian", "سغدی", "Sogdian", G_ANCIENT_IRAN, true, "سغدی"),
        l("khwarezmian", "خوارزمی", "Khwarezmian", G_ANCIENT_IRAN, true, "خوارزمی"),
        l("bactrian", "بلخی / باکتریایی", "Bactrian", G_ANCIENT_IRAN, false, "یونانی-بلخی"),
        l("scythian", "سکایی", "Scythian", G_ANCIENT_IRAN, true, ""),
        l("avestan", "اوستایی", "Avestan", G_ANCIENT_IRAN, true, "اوستایی"),
        l("median", "مادی", "Median", G_ANCIENT_IRAN, false, ""),
        l("elamite", "عیلامی", "Elamite", G_ANCIENT_IRAN, false, CUNEIFORM),
        l("kassite", "کاسی", "Kassite", G_ANCIENT_IRAN, false, CUNEIFORM),
        l("manichaean", "مانوی", "Manichaean", G_ANCIENT_IRAN, true, "مانوی"),

        l("sumerian", "سومری", "Sumerian", G_NEAR_EAST, false, CUNEIFORM),
        l("akkadian", "اکدی", "Akkadian", G_NEAR_EAST, false, CUNEIFORM),
        l("babylonian", "بابلی", "Babylonian", G_NEAR_EAST, false, CUNEIFORM),
        l("assyrian", "آشوری", "Assyrian", G_NEAR_EAST, false, CUNEIFORM),
        l("hittite", "هیتی", "Hittite", G_NEAR_EAST, false, CUNEIFORM),
        l("urartian", "اورارتویی", "Urartian", G_NEAR_EAST, false, CUNEIFORM),
        l("phoenician", "فنیقی", "Phoenician", G_NEAR_EAST, true, "فنیقی"),
        l("ugaritic", "اوگاریتی", "Ugaritic", G_NEAR_EAST, false, "میخی اوگاریتی"),

        l("aramaic", "آرامی", "Aramaic", G_SEMITIC_EGYPT, true, "آرامی امپراتوری"),
        l("syriac", "سریانی", "Syriac", G_SEMITIC_EGYPT, true, "سریانی"),
        l("ancient_hebrew", "عبری باستان", "Ancient Hebrew", G_SEMITIC_EGYPT, true, "عبری"),
        l("arabic", "عربی", "Arabic", G_SEMITIC_EGYPT, true, "عربی"),
        l("ancient_egyptian", "مصری باستان", "Ancient Egyptian", G_SEMITIC_EGYPT, false, "هیروگلیف"),
        l("coptic", "قبطی", "Coptic", G_SEMITIC_EGYPT, false, "قبطی"),

        l("persian", "فارسی معیار", "Persian", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("kurdish_kurmanji", "کردی کرمانجی", "Kurdish Kurmanji", G_MODERN_IRANIAN, false, "لاتین"),
        l("kurdish_sorani", "کردی سورانی", "Kurdish Sorani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("zazaki", "زازاکی", "Zazaki", G_MODERN_IRANIAN, false, "لاتین"),
        l("gorani", "گورانی", "Gorani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("hawrami", "هورامی", "Hawrami", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("luri_bakhtiari", "لری بختیاری", "Bakhtiari Luri", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("luri_south", "لری ثلاثی", "Southern Luri", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("laki", "لکی", "Laki", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("baluchi", "بلوچی", "Baluchi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("gilaki", "گیلکی", "Gilaki", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("mazandarani", "مازندرانی / طبری", "Mazandarani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("talysh", "تالشی", "Talysh", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("tati", "تاتی", "Tati", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("pashto", "پشتو", "Pashto", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("ossetian", "آسی / اوستی", "Ossetian", G_MODERN_IRANIAN, false, "سیریلیک"),
        l("sistani", "سیستانی", "Sistani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("natanzi", "نطنزی", "Natanzi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("naini", "نائینی", "Naini", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("yazdi", "یزدی", "Yazdi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("kermani", "کرمانی", "Kermani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("semnani", "سمنانی", "Semnani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("raji", "راجی", "Raji", G_MODERN_IRANIAN, true, PERSO_ARABIC),

        l("azerbaijani", "ترکی آذربایجانی", "Azerbaijani", G_MODERN_OTHER, true, PERSO_ARABIC),
        l("turkmen", "ترکمنی", "Turkmen", G_MODERN_OTHER, false, "لاتین"),
        l("qashqai", "قشقایی", "Qashqai", G_MODERN_OTHER, true, PERSO_ARABIC),
        l("khuzestani_arabic", "عربی خوزستانی", "Khuzestani Arabic", G_MODERN_OTHER, true, "عربی"),
        l("armenian", "ارمنی", "Armenian", G_MODERN_OTHER, false, "ارمنی"),
        l("neo_assyrian", "آشوری نو", "Neo-Aramaic Assyrian", G_MODERN_OTHER, true, "سریانی"),
        l("georgian", "گرجی", "Georgian", G_MODERN_OTHER, false, "گرجی")
    )

    val groups: List<String> = all.map { it.group }.distinct()

    fun byId(id: String?): Language? = all.firstOrNull { it.id == id }

    /**
     * شناسهٔ زبان را از متن آزاد پیدا می‌کند؛ مثلاً از «Old Persian - پارسی باستان».
     * اگر چند زبان جور شد، بلندترین نام برنده است (تا «Old Persian» بر «Persian» غلبه کند).
     */
    fun find(text: String?): Language? {
        if (text.isNullOrBlank()) return null
        byId(text.trim())?.let { return it }
        val t = TextNormalizer.normalize(text)
        var best: Language? = null
        var bestLen = 0
        for (lang in all) {
            for (name in listOf(lang.fa, lang.en)) {
                val n = TextNormalizer.normalize(name)
                if (n.isNotEmpty() && t.contains(n) && n.length > bestLen) {
                    best = lang
                    bestLen = n.length
                }
            }
        }
        return best
    }

    /** نام نمایشی فارسی؛ اگر در فهرست نبود همان متن. */
    fun displayName(idOrText: String?): String =
        if (idOrText.isNullOrBlank()) "" else (find(idOrText)?.fa ?: idOrText)

    /** قالب سند: «English - فارسی» (همان که در Firestore ذخیره می‌شود). */
    fun label(id: String): String = byId(id)?.let { "${it.en} - ${it.fa}" } ?: id
}

object PartsOfSpeech {
    val all = listOf(
        "اسم", "فعل", "صفت", "ضمیر", "قید", "حرف اضافه", "حرف ربط",
        "عدد", "پیشوند", "پسوند", "حرف ندا", "نام کس", "نام جا", "سایر"
    )
}
