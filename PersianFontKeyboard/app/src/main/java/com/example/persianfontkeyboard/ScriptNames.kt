package com.example.persianfontkeyboard

/**
 * نام نمایشیِ دبیره‌ها به زبان برنامه.
 *
 * [AncientScript.title] و نام دبیره‌ای که در فرهنگ واژگان ذخیره می‌شود «کلید» هستند و عوض نمی‌شوند؛
 * فقط متنی که روی صفحه دیده می‌شود با [ScriptNames.label] به انگلیسی برمی‌گردد
 * (تا وقتی زبان برنامه انگلیسی است، فهرست‌ها نیمه‌فارسی نباشند).
 */
object ScriptNames {

    private val EN: Map<String, String> = mapOf(
        "اوستایی" to "Avestan",
        "پارتی سنگ‌نبشته‌ای" to "Inscriptional Parthian",
        "پهلوی سنگ‌نبشته‌ای" to "Inscriptional Pahlavi",
        "پهلوی زبوری" to "Psalter Pahlavi",
        "مانوی" to "Manichaean",
        "پهلوی کتابی" to "Book Pahlavi",
        "سغدی باستان" to "Old Sogdian",
        "سغدی" to "Sogdian",
        "خوارزمی" to "Chorasmian (Khwarezmian)",
        "الیمایی" to "Elymaic",
        "دبیره ایرانی" to "Iranian script (Irani Dabireh)",
        "پارسی باستان (میخی هخامنشی)" to "Old Persian (Achaemenid cuneiform)",
        "آرامی (امپراتوری)" to "Aramaic (Imperial)",
        // دبیره‌هایی که در فهرست زبان‌ها آمده‌اند
        "میخی پارسی باستان" to "Old Persian cuneiform",
        "میخی اوگاریتی" to "Ugaritic cuneiform",
        "میخی" to "Cuneiform",
        "پهلوی" to "Pahlavi",
        "یونانی-بلخی" to "Greco-Bactrian",
        "فنیقی" to "Phoenician",
        "آرامی امپراتوری" to "Imperial Aramaic",
        "آرامی" to "Aramaic",
        "سریانی" to "Syriac",
        "عبری" to "Hebrew",
        "عربی" to "Arabic",
        "هیروگلیف" to "Hieroglyphs",
        "قبطی" to "Coptic",
        "فارسی-عربی" to "Perso-Arabic",
        "لاتین" to "Latin",
        "سیریلیک" to "Cyrillic",
        "ارمنی" to "Armenian",
        "گرجی" to "Georgian"
    )

    /** نام گروه‌های کیبورد (بلوک‌های یونی‌کد) در فونت برنامه. */
    private val BLOCKS_EN: Map<String, String> = mapOf(
        "کنترل‌ها و قالب‌بندی" to "Controls and formatting",
        "دبیره ایرانی پایه" to "Iranian script (base)",
        "کنترل‌های C1" to "C1 controls",
        "لاتین / Latin" to "Latin",
        "عربی / فارسی" to "Arabic / Persian",
        "IPA+لاتین‌مکمل۱" to "IPA + Latin-1 Supplement",
        "نشانه‌ها" to "Marks",
        "لاتین گسترش‌یافته A-E" to "Latin Extended A–E",
        "دبیره ایرانی ادامه ۱" to "Iranian script (cont. 1)",
        "دبیره ایرانی ادامه ۲" to "Iranian script (cont. 2)",
        "دبیره ایرانی ادامه ۳" to "Iranian script (cont. 3)",
        "دبیره ایرانی ادامه ۴" to "Iranian script (cont. 4)",
        "ایرانی ادامه ۵" to "Iranian script (cont. 5)",
        "دبیره ایرانی «سینک دیجیتالی هفت‌قطعه‌ای»" to "Iranian script (Sync, seven-segment digital)",
        "پاراگراف+علائم عمومی+ارز" to "Paragraph + general punctuation + currency",
        "تزئینات نمادین" to "Ornamental dingbats",
        "حروف‌مانند و شکل‌های عددی" to "Letterlike symbols and number forms",
        "فلش،متفرقه و ریاضی" to "Arrows, misc. and math",
        "پارسی باستان (خط میخی هخامنشی)" to "Old Persian (Achaemenid cuneiform)",
        "پهلوی کتابی دستورمند" to "Book Pahlavi (rule-based)",
        "پهلوی کتابی بی دستور" to "Book Pahlavi (free form)",
        "مانوی" to "Manichaean",
        "تلفیق مانوی و پهلوی کتابی" to "Manichaean + Book Pahlavi combined",
        "پهلوی زبوری" to "Psalter Pahlavi",
        "پارتی سنگ‌نبشته‌ای" to "Inscriptional Parthian",
        "پهلوی سنگ‌نبشته‌ای" to "Inscriptional Pahlavi",
        "سغدی باستان" to "Old Sogdian",
        "سغدی" to "Sogdian",
        "خوارزمی" to "Chorasmian",
        "خوارزمی دستورمند" to "Chorasmian (rule-based)",
        "اوستایی" to "Avestan",
        "الیمایی" to "Elymaic",
        "عیلامی خطی" to "Linear Elamite",
        "آرامی (امپراتوری)" to "Aramaic (Imperial)",
        "سریانی" to "Syriac",
        "دِواناگری" to "Devanagari",
        "بنگالی" to "Bengali",
        "گورموخی" to "Gurmukhi",
        "گجراتی" to "Gujarati",
        "تامیلی" to "Tamil",
        "تلوگو" to "Telugu",
        "کانادا" to "Kannada",
        "مالایالام" to "Malayalam",
        "سینهالی" to "Sinhala",
        "تایلندی" to "Thai",
        "تبتی" to "Tibetan",
        "میانماری" to "Myanmar",
        "گرجی" to "Georgian",
        "اوگام" to "Ogham",
        "گلاگولیتی" to "Glagolitic",
        "اوگاریتی" to "Ugaritic",
        "خط میخی" to "Cuneiform",
        "اعداد و نشانه‌های میخی" to "Cuneiform numbers and punctuation",
        "هیروگلیف مصری" to "Egyptian hieroglyphs",
        "مکمل باموم" to "Bamum Supplement",
        "ترکیبی نشانه‌ها مکمل" to "Combining marks supplement",
        "ودایی" to "Vedic",
        "جعبه و شکل‌های هندسی" to "Box drawing and geometric shapes",
        "حروف چینی" to "Chinese characters (CJK)",
        "حروف چینی توسعه A" to "CJK Extension A",
        "هیرگانا" to "Hiragana",
        "کاتاکانا" to "Katakana",
        "کره‌ای" to "Korean",
        "کاراکترهای خصوصی BMP" to "Private use (BMP)",
        "فرم‌های عرضه الفبایی" to "Alphabetic presentation forms",
        "علائم تصویری" to "Pictographic symbols",
        "حروف چینی توسعه B" to "CJK Extension B",
        "کاراکترهای خصوصی Plane 15" to "Private use (Plane 15)",
        "کاراکترهای خصوصی Plane 16" to "Private use (Plane 16)"
    )

    /** نام گروه کیبورد برای نمایش به زبان برنامه؛ ناشناخته‌ها دست‌نخورده برمی‌گردند. */
    @JvmStatic
    fun block(name: String): String = if (AppLang.isEnglish) (BLOCKS_EN[name.trim()] ?: EN[name.trim()] ?: name) else name

    /** نام دبیره (کلید ذخیره‌شده) به زبان فعلی برنامه؛ ناشناخته‌ها دست‌نخورده برمی‌گردند. */
    @JvmStatic
    fun label(title: String): String = if (AppLang.isEnglish) (EN[title.trim()] ?: title) else title
}

/** نام دبیره برای نمایش روی صفحه (به زبان برنامه). */
val AncientScript.displayTitle: String get() = ScriptNames.label(title)
