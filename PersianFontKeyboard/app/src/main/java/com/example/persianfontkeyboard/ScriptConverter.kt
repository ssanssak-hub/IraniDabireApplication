package com.example.persianfontkeyboard

import java.text.Normalizer
import java.util.Locale

/** یک سطر از جدول آموزشی: خود نشانه، معادل لاتین، معادل فارسی و توضیح کوتاه. */
data class AlphaEntry(
    val cp: Int,
    val latin: String,
    val persian: String,
    val note: String = ""
)

/**
 * دبیره‌هایی که فونت برنامه (irani_dAbirI.ttf) برایشان گلیف دارد.
 * rtl: جهت نوشتن؛ history: توضیح کوتاه تاریخی برای صفحه‌ی آموزشی.
 */
enum class AncientScript(
    val title: String,
    val rtl: Boolean,
    val history: String
) {
    OLD_PERSIAN(
        "پارسی باستان (میخی هخامنشی)", false,
        "خط میخی پارسی باستان را معمولاً به زمان داریوش یکم هخامنشی (حدود ۵۲۰ پیش از میلاد) نسبت می‌دهند و بیشتر در سنگ‌نبشته‌های شاهی به کار رفته است. " +
                "شبه‌هجایی است: ۳۶ نشانه‌ی آوایی، ۸ واژه‌نگار، یک جداکننده‌ی واژه و چند نشانه‌ی عدد دارد و از چپ به راست نوشته می‌شود. " +
                "واکه‌ی کوتاه a معمولاً در نشانه‌ی همخوان نهفته است: k به‌صورت ka، d به‌صورت da خوانده می‌شود؛ برای همین پس از همخوان، a معمولاً نشانه‌ی جدا نمی‌خواهد. برای i و u فقط بعضی همخوان‌ها نشانه‌ی ویژه دارند: da/di/du، ja/ji، ma/mi/mu، va/vi، ka/ku، ga/gu، ta/tu، na/nu و ra/ru. در دیگر همخوان‌ها، i یا u پس از همخوان با نشانه‌ی واکه‌ی جدا نوشته می‌شود. واکه‌های مستقل a، i و u نشانه‌های جداگانه دارند. این خط املای آواییِ یک‌به‌یک نیست؛ برای لاتین از آوانویسی علمی (مانند š، θ، ç و v) استفاده کنید؛ w، e، o، gh و zh نشانه‌ی مستقل پارسی باستان نیستند."
    ),
    AVESTAN(
        "اوستایی", true,
        "خط اوستایی را در دوره‌ی ساسانی (تقریباً سده‌ی چهارم تا ششم میلادی) برای ثبت دقیق تلفظ متن‌های اوستا ساختند. " +
                "حرف‌های جداگانه‌ی فراوانی برای واکه‌ها و همخوان‌ها دارد (بیش از پنجاه نشانه) و از راست به چپ نوشته می‌شود."
    ),
    INSCR_PARTHIAN(
        "پارتی سنگ‌نبشته‌ای", true,
        "پارتی سنگ‌نبشته‌ای از خط‌های برآمده از آرامی است و در دوره‌ی اشکانی و آغاز دوره‌ی ساسانی (برای نمونه سنگ‌نبشته‌ی سه‌زبانه‌ی شاپور یکم) دیده می‌شود. " +
                "از راست به چپ نوشته می‌شود و بیشتر همخوان‌ها و چند حرف واکه‌نما را می‌نویسد."
    ),
    INSCR_PAHLAVI(
        "پهلوی سنگ‌نبشته‌ای", true,
        "پهلوی سنگ‌نبشته‌ای (پارسی میانه) در سنگ‌نبشته‌ها و سکه‌های آغاز دوره‌ی ساسانی دیده می‌شود. از آرامی برآمده و از راست به چپ نوشته می‌شود. " +
                "در آن چند حرف در نوشتار یکی شده‌اند، ولی این ادغام‌ها در پهلوی زبوری آشکارترند."
    ),
    PSALTER_PAHLAVI(
        "پهلوی زبوری", true,
        "پهلوی زبوری نام خطی است که در بخشی از یک زبور پهلوی کهن (یافت‌شده در تورفان) دیده می‌شود و مسیحیان شرق آن را به کار می‌بردند. " +
                "شکلش به سریانی نزدیک است و از راست به چپ نوشته می‌شود. «و، ع، ر» و «م، ق» در آن یکی‌اند و برای «ط» نشانه‌ی جدا ندارد."
    ),
    MANICHAEAN(
        "مانوی", true,
        "مانی (سده‌ی سوم میلادی) این خط را با الهام از خط سریانی برای نوشتن متن‌های دینی مانوی ساخت. " +
                "متن‌های مانوی به پارسی میانه، پارتی و سغدی در آن نوشته شده‌اند. از راست به چپ نوشته می‌شود و برای آواهایی مانند β، γ و ž حرف‌های جداگانه دارد."
    ),
    IMPERIAL_ARAMAIC(
        "آرامی (امپراتوری)", true,
        "آرامی امپراتوری زبان و خط دیوانی هخامنشیان بود و در سراسر شاهنشاهی به کار می‌رفت؛ خط‌های پارتی و پهلوی از آن برآمده‌اند. " +
                "۲۲ حرف دارد، فقط همخوان‌ها را می‌نویسد و از راست به چپ است."
    ),
    BOOK_PAHLAVI(
        "پهلوی کتابی", true,
        "پهلوی کتابی خطی پیوسته و برآمده از آرامی است که پارسی میانه را در کتاب‌های دینی و ادبی (بیشتر زرتشتی) با آن می‌نوشتند. " +
                "از راست به چپ نوشته می‌شود و چون چند حرف در آن هم‌ریخت شده‌اند، خواندنش دشوارتر از پهلوی زبوری است. " +
                "در فونت این برنامه نشانه‌های آن روی جای حرف‌های عبری (که ذاتاً راست‌به‌چپ‌اند) و بخش کاربر-خصوصی ساخته شده‌اند؛ " +
                "پس در این دبیره نشانهٔ عبری واقعی نیست. نشانه‌ها جدا از هم نمایش داده می‌شوند و پیوستگی خودکار ندارند."
    );

    /**
     * آیا تبدیل این دبیره بر پایه‌ی آوا انجام می‌شود؟
     * پارسی باستان شبه‌هجایی است و کاملاً یک‌به‌یک آوایی نیست، ولی نسبت به خط‌های همخوان‌محور
     * (پارتی، پهلوی، آرامی) رفتار آوایی‌تری دارد. اوستایی دقیقاً آوایی است.
     */
    val isPhonemic: Boolean
        get() = this == OLD_PERSIAN || this == AVESTAN
}

/**
 * تبدیل تقریبی متن فارسی یا لاتین به دبیره‌های باستانی.
 *
 * ورودی می‌تواند فارسی، آوانویسی لاتین، یا مخلوط هر دو باشد.
 * دبیره‌های آبجدی (آرامی، پارتی، پهلوی، مانوی) حرف‌به‌حرف و با واکه‌نما تبدیل می‌شوند.
 * پارسی باستان و اوستایی بر پایه‌ی آوا ساخته می‌شوند.
 * این یک تبدیل نمایشی و تقریبی است، نه آوانویسی تاریخیِ دقیق.
 */
object ScriptConverter {

    // ---------------------------------------------------------------------------------
    // جدول حرف‌های سامی
    // ---------------------------------------------------------------------------------

    private val SEM_ORDER = listOf(
        "A", "B", "G", "D", "HE", "W", "Z", "H", "TT", "Y", "K",
        "L", "M", "N", "S", "AY", "P", "SD", "Q", "R", "SH", "T"
    )

    private val SEM_NAME = mapOf(
        "A" to "aleph", "B" to "beth", "G" to "gimel", "D" to "daleth", "HE" to "he",
        "W" to "waw", "Z" to "zayin", "H" to "heth", "TT" to "teth", "Y" to "yodh",
        "K" to "kaph", "L" to "lamedh", "M" to "mem", "N" to "nun", "S" to "samekh",
        "AY" to "ayin", "P" to "pe", "SD" to "sadhe", "Q" to "qoph", "R" to "resh",
        "SH" to "shin", "T" to "taw",
        "J" to "zhayin", "JY" to "jayin", "C" to "jhayin", "GH" to "ghimel", "X" to "xaph", "F" to "fe"
    )

    private val SEM_LATIN = mapOf(
        "A" to "ʾ", "B" to "b", "G" to "g", "D" to "d", "HE" to "h",
        "W" to "w", "Z" to "z", "H" to "ḥ", "TT" to "ṭ", "Y" to "y",
        "K" to "k", "L" to "l", "M" to "m", "N" to "n", "S" to "s",
        "AY" to "ʿ", "P" to "p", "SD" to "ṣ", "Q" to "q", "R" to "r",
        "SH" to "š", "T" to "t",
        "J" to "ž", "JY" to "ǰ", "C" to "č", "GH" to "γ", "X" to "x", "F" to "f"
    )

    private val SEM_PERSIAN = mapOf(
        "A" to "ا", "B" to "ب", "G" to "ج / گ", "D" to "د", "HE" to "ه",
        "W" to "و", "Z" to "ز", "H" to "ح", "TT" to "ط", "Y" to "ی",
        "K" to "ک", "L" to "ل", "M" to "م", "N" to "ن", "S" to "س",
        "AY" to "ع", "P" to "پ / ف", "SD" to "ص / چ", "Q" to "ق", "R" to "ر",
        "SH" to "ش", "T" to "ت",
        "J" to "ژ", "JY" to "ج", "C" to "چ", "GH" to "غ", "X" to "خ", "F" to "ف"
    )

    private val MANICHAEAN_EXTRAS = listOf("J", "JY", "C", "GH", "X", "F")

    /** اگر دبیره‌ای حرف مستقیم نداشته باشد، به نزدیک‌ترین حرف می‌افتیم. */
    private val FALLBACK = mapOf(
        "JY" to "G", "C" to "SD", "J" to "Z", "GH" to "G", "X" to "H", "F" to "P", "TT" to "T"
    )

    private fun sequential(base: Int): Map<String, Int> =
        SEM_ORDER.withIndex().associate { (i, id) -> id to (base + i) }

    private val TABLE_ARAMAIC: Map<String, Int> = sequential(0x10840)

    private val TABLE_PARTHIAN: Map<String, Int> = sequential(0x10B40)

    private val TABLE_PAHLAVI_INSC: Map<String, Int> = mapOf(
        "A" to 0x10B60, "B" to 0x10B61, "G" to 0x10B62, "D" to 0x10B63, "HE" to 0x10B64,
        "W" to 0x10B65, "Z" to 0x10B66, "H" to 0x10B67, "TT" to 0x10B68, "Y" to 0x10B69,
        "K" to 0x10B6A, "L" to 0x10B6B, "M" to 0x10B6C, "N" to 0x10B6D, "S" to 0x10B6E,
        "AY" to 0x10B65, "P" to 0x10B6F, "SD" to 0x10B70, "Q" to 0x10B6C, "R" to 0x10B65,
        "SH" to 0x10B71, "T" to 0x10B72
    )

    private val TABLE_PAHLAVI_PSALTER: Map<String, Int> = mapOf(
        "A" to 0x10B80, "B" to 0x10B81, "G" to 0x10B82, "D" to 0x10B83, "HE" to 0x10B84,
        "W" to 0x10B85, "Z" to 0x10B86, "H" to 0x10B87, "TT" to 0x10B91, "Y" to 0x10B88,
        "K" to 0x10B89, "L" to 0x10B8A, "M" to 0x10B8B, "N" to 0x10B8C, "S" to 0x10B8D,
        "AY" to 0x10B85, "P" to 0x10B8E, "SD" to 0x10B8F, "Q" to 0x10B8B, "R" to 0x10B85,
        "SH" to 0x10B90, "T" to 0x10B91
    )

    private val TABLE_MANICHAEAN: Map<String, Int> = mapOf(
        "A" to 0x10AC0, "B" to 0x10AC1, "G" to 0x10AC3, "D" to 0x10AC5, "HE" to 0x10AC6,
        "W" to 0x10AC7, "Z" to 0x10AC9, "H" to 0x10ACD, "TT" to 0x10ACE, "Y" to 0x10ACF,
        "K" to 0x10AD0, "L" to 0x10AD3, "M" to 0x10AD6, "N" to 0x10AD7, "S" to 0x10AD8,
        "AY" to 0x10AD9, "P" to 0x10ADB, "SD" to 0x10ADD, "Q" to 0x10ADE, "R" to 0x10AE1,
        "SH" to 0x10AE2, "T" to 0x10AE4,
        "J" to 0x10ACA, "JY" to 0x10ACB, "C" to 0x10ACC, "GH" to 0x10AC4, "X" to 0x10AD1, "F" to 0x10ADC
    )

    /**
     * پهلوی کتابی روی بلوک عبری (U+05xx). نشانه‌های نقطه‌دار و نشانهٔ ویژه‌ها در تبدیل استفاده نمی‌شوند.
     * حرف‌های he، lamed و ayin در فونت یک شکل‌اند و فقط نخستین (U+05D4) به کار می‌رود.
     * حرف‌هایی که نشانهٔ بدون نقطهٔ جدا ندارند (D, Z, TT, R, SH, T) به نزدیک‌ترین نشانهٔ بدون نقطه می‌افتند.
     */
    private val TABLE_BOOK_PAHLAVI: Map<String, Int> = mapOf(
        "A" to 0x05D0, "B" to 0x05D1, "G" to 0x05D2, "D" to 0x05DB, "HE" to 0x05D4,
        "W" to 0x05D5, "Z" to 0x05D0, "H" to 0x05D7, "TT" to 0x05D2, "Y" to 0x05D9,
        "K" to 0x05DB, "L" to 0x05D4, "M" to 0x05DE, "N" to 0x05E0, "S" to 0x05E1,
        "AY" to 0x05D4, "P" to 0x05E4, "SD" to 0x05E5, "Q" to 0x05E7, "R" to 0x05D5,
        "SH" to 0x05DA, "T" to 0x05D2,
        "J" to 0x05D0, "JY" to 0x05D2, "C" to 0x05E5, "GH" to 0x05D2, "X" to 0x05D7, "F" to 0x05E4
    )

    /** شکل پایانی در پهلوی کتابی: k، m، n و p در پایان واژه (با بیش از یک حرف). */
    private val BOOK_FINAL_FORMS: Map<Int, Int> = mapOf(
        0x05DB to 0x05DA, 0x05DE to 0x05DD, 0x05E0 to 0x05DF, 0x05E4 to 0x05E3
    )

    /** فقط وقتی آخرین حرف سامی واقعاً k، m، n یا p باشد شکل پایانی می‌آید (نه وقتی d به کاف افتاده است). */
    private fun finishAbjad(word: String, script: AncientScript, lastSem: String?): String {
        if (script != AncientScript.BOOK_PAHLAVI || word.length < 2) return word
        if (lastSem != "K" && lastSem != "M" && lastSem != "N" && lastSem != "P") return word
        val fin = BOOK_FINAL_FORMS[word.last().code] ?: return word
        return word.dropLast(1) + fin.toChar()
    }

    private fun abjadTable(script: AncientScript): Map<String, Int> = when (script) {
        AncientScript.BOOK_PAHLAVI -> TABLE_BOOK_PAHLAVI
        AncientScript.IMPERIAL_ARAMAIC -> TABLE_ARAMAIC
        AncientScript.INSCR_PARTHIAN -> TABLE_PARTHIAN
        AncientScript.INSCR_PAHLAVI -> TABLE_PAHLAVI_INSC
        AncientScript.PSALTER_PAHLAVI -> TABLE_PAHLAVI_PSALTER
        AncientScript.MANICHAEAN -> TABLE_MANICHAEAN
        else -> TABLE_ARAMAIC
    }

    /** حرف فارسی ← حرف سامی (برای دبیره‌های آبجدی) */
    private val PERSIAN_TO_SEM: Map<Char, String> = mapOf(
        'ا' to "A", 'آ' to "A", 'ء' to "A", 'ئ' to "Y", 'ؤ' to "W",
        'ب' to "B", 'پ' to "P", 'ت' to "T", 'ث' to "S", 'ج' to "JY", 'چ' to "C",
        'ح' to "H", 'خ' to "X", 'د' to "D", 'ذ' to "D", 'ر' to "R", 'ز' to "Z",
        'ژ' to "J", 'س' to "S", 'ش' to "SH", 'ص' to "SD", 'ض' to "SD", 'ط' to "TT",
        'ظ' to "TT", 'ع' to "AY", 'غ' to "GH", 'ف' to "F", 'ق' to "Q", 'ک' to "K",
        'گ' to "G", 'ل' to "L", 'م' to "M", 'ن' to "N", 'و' to "W", 'ه' to "HE", 'ی' to "Y"
    )

    // ---------------------------------------------------------------------------------
    // جدول‌های آوایی (پارسی باستان و اوستایی)
    // ---------------------------------------------------------------------------------

    /** حرف فارسی ← همخوان (شناسه‌های کوچک) */
    private val CONS: Map<Char, String> = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "th", 'ج' to "j", 'چ' to "ch",
        'ح' to "h", 'خ' to "x", 'د' to "d", 'ذ' to "dh", 'ر' to "r", 'ز' to "z",
        'ژ' to "zh", 'س' to "s", 'ش' to "sh", 'ص' to "s", 'ض' to "z", 'ط' to "t",
        'ظ' to "z", 'غ' to "gh", 'ف' to "f", 'ق' to "k", 'ک' to "k", 'گ' to "g",
        'ل' to "l", 'م' to "m", 'ن' to "n"
    )

    private val AV_VOWEL: Map<String, Int> = mapOf(
        "A" to 0x10B00, "AA" to 0x10B01, "E" to 0x10B08, "EE" to 0x10B09,
        "O" to 0x10B0A, "OO" to 0x10B0B, "SCHWA" to 0x10B06,
        "I" to 0x10B0C, "II" to 0x10B0D, "U" to 0x10B0E, "UU" to 0x10B0F
    )

    private val AV_CONS: Map<String, Int> = mapOf(
        "k" to 0x10B10, "x" to 0x10B11, "g" to 0x10B14, "gh" to 0x10B16, "ch" to 0x10B17, "c" to 0x10B17,
        "j" to 0x10B18, "t" to 0x10B19, "th" to 0x10B1A, "d" to 0x10B1B, "dh" to 0x10B1C,
        "p" to 0x10B1E, "f" to 0x10B1F, "b" to 0x10B20, "n" to 0x10B25, "ng" to 0x10B22, "m" to 0x10B28,
        "y" to 0x10B2B, "v" to 0x10B2C, "w" to 0x10B2C, "r" to 0x10B2D, "l" to 0x10B2E, "s" to 0x10B2F,
        "z" to 0x10B30, "sh" to 0x10B31, "zh" to 0x10B32, "h" to 0x10B35, "q" to 0x10B10
    )

    /**
     * [بدون واکه / با «ای» / با «او»]؛ ۰ یعنی نشانه‌ی جدا وجود ندارد.
     * آواهایی که پارسی باستان ندارد به نزدیک‌ترین نشانه می‌افتند (zh→z، gh→g، dh→d، q→k، w→v).
     */
    private fun opSigns(id: String): IntArray {
        val mapped = when (id) {
            "zh" -> "z"; "gh" -> "g"; "dh" -> "d"; "q" -> "k"; "w" -> "v"; "c" -> "ch"
            else -> id
        }
        return when (mapped) {
            "k" -> intArrayOf(0x103A3, 0, 0x103A4)
            "g" -> intArrayOf(0x103A5, 0, 0x103A6)
            "x" -> intArrayOf(0x103A7, 0, 0)
            "ch" -> intArrayOf(0x103A8, 0, 0)
            "j" -> intArrayOf(0x103A9, 0x103AA, 0)
            "t" -> intArrayOf(0x103AB, 0, 0x103AC)
            "d" -> intArrayOf(0x103AD, 0x103AE, 0x103AF)
            "th" -> intArrayOf(0x103B0, 0, 0)
            "p" -> intArrayOf(0x103B1, 0, 0)
            "b" -> intArrayOf(0x103B2, 0, 0)
            "f" -> intArrayOf(0x103B3, 0, 0)
            "n" -> intArrayOf(0x103B4, 0, 0x103B5)
            "m" -> intArrayOf(0x103B6, 0x103B7, 0x103B8)
            "y" -> intArrayOf(0x103B9, 0, 0)
            "v" -> intArrayOf(0x103BA, 0x103BB, 0)
            "r" -> intArrayOf(0x103BC, 0, 0x103BD)
            "l" -> intArrayOf(0x103BE, 0, 0)
            "s" -> intArrayOf(0x103BF, 0, 0)
            "z" -> intArrayOf(0x103C0, 0, 0)
            "sh" -> intArrayOf(0x103C1, 0, 0)
            "ç" -> intArrayOf(0x103C2, 0, 0)
            "h" -> intArrayOf(0x103C3, 0, 0)
            else -> intArrayOf(0, 0, 0)
        }
    }

    private class Tok(val vowel: Boolean, val id: String)

    // ---------------------------------------------------------------------------------
    // API
    // ---------------------------------------------------------------------------------

    fun convert(text: String, script: AncientScript): String {
        if (text.isEmpty()) return ""
        val prepared = prep(text)
        return when (script) {
            AncientScript.OLD_PERSIAN -> convertMixed(
                prepared,
                persian = { renderOldPersian(tokenizePersian(it)) },
                latin = { renderOldPersian(tokenizeLatinPhonemic(it, oldPersian = true)) },
                space = { cp(0x103D0) },
                other = { it.toString() }
            )
            AncientScript.AVESTAN -> convertMixed(
                prepared,
                persian = { renderAvestan(tokenizePersian(it), implicitA = true) },
                latin = { renderAvestan(tokenizeLatinPhonemic(it, oldPersian = false), implicitA = false) },
                space = { " " },
                other = { it.toString() }
            )
            else -> convertMixed(
                prepared,
                persian = { convertAbjadPersian(it, script) },
                latin = { convertAbjadLatin(it, script) },
                space = { " " },
                other = { it.toString() }
            )
        }
    }

    private fun convertMixed(
        text: String,
        persian: (String) -> String,
        latin: (String) -> String,
        space: () -> String,
        other: (Char) -> String
    ): String {
        val out = StringBuilder()
        val pWord = StringBuilder()
        val lWord = StringBuilder()
        fun flushP() {
            if (pWord.isNotEmpty()) {
                out.append(persian(pWord.toString()))
                pWord.setLength(0)
            }
        }
        fun flushL() {
            if (lWord.isNotEmpty()) {
                out.append(latin(lWord.toString()))
                lWord.setLength(0)
            }
        }
        for (ch in text) {
            when {
                isMark(ch) || ch == '\u200C' -> continue
                isWordChar(ch) -> {
                    flushL()
                    pWord.append(ch)
                }
                isLatinTokenChar(ch) -> {
                    flushP()
                    lWord.append(ch)
                }
                else -> {
                    flushP()
                    flushL()
                    if (ch == ' ') out.append(space()) else out.append(other(ch))
                }
            }
        }
        flushP()
        flushL()
        return out.toString()
    }

    private fun prep(text: String): String {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val sb = StringBuilder(nfc.length)
        for (ch in nfc) sb.append(normalize(ch))
        return sb.toString()
    }

    private fun normalize(c: Char): Char = when (c) {
        'ي', 'ى', 'ې' -> 'ی'
        'ك' -> 'ک'
        'ة', 'ۀ' -> 'ه'
        'أ', 'إ', 'ٱ' -> 'ا'
        else -> c
    }

    /** حرف فارسی/عربی یا نشانه‌ی حرکت (نه ارقام و نه نشانه‌های نگارشی) */
    private fun isWordChar(c: Char): Boolean =
        c in '\u0621'..'\u0652' || c == '\u0670' ||
                c == '\u067E' || c == '\u0686' || c == '\u0698' ||
                c == '\u06AF' || c == '\u06A9' || c == '\u06CC' || c == '\u06C0'

    private fun isMark(c: Char): Boolean =
        c in '\u064B'..'\u0652' || c == '\u0670' || c == '\u0640'

    private fun isLatinTokenChar(c: Char): Boolean {
        if (c in 'A'..'Z' || c in 'a'..'z') return true
        if (c == '\'' || c == '’' || c == '\u02BE' || c == '\u02BF' ||
            c == '\u0304' || c == '\u030C' || c == '\u0323'
        ) return true
        return c in "āēīōūəåąčšžθδγŋʾʿḥṭṣǰçæøÿäöüĀĒĪŌŪƏÅĄČŠŽΘΔΓŊḤṬṢÇ"
    }

    private fun cp(code: Int): String = String(intArrayOf(code), 0, 1)

    private fun resolveSem(table: Map<String, Int>, sem: String): Int? =
        table[sem] ?: FALLBACK[sem]?.let { table[it] }

    // ----- دبیره‌های آبجدی -----

    private fun convertAbjadPersian(word: String, script: AncientScript): String {
        val table = abjadTable(script)
        val sb = StringBuilder()
        var lastSem: String? = null
        for (raw in word) {
            if (isMark(raw)) continue
            val c = normalize(raw)
            val sem = PERSIAN_TO_SEM[c]
            if (sem == null) {
                sb.append(raw)
                lastSem = null
                continue
            }
            val code = resolveSem(table, sem)
            if (code == null) { sb.append(c); lastSem = null } else { sb.appendCodePoint(code); lastSem = sem }
        }
        return finishAbjad(sb.toString(), script, lastSem)
    }

    private fun convertAbjadLatin(word: String, script: AncientScript): String {
        val table = abjadTable(script)
        val sb = StringBuilder()
        var lastSem: String? = null
        for (sem in tokenizeLatinAbjad(word)) {
            val code = resolveSem(table, sem) ?: continue
            sb.appendCodePoint(code)
            lastSem = sem
        }
        return finishAbjad(sb.toString(), script, lastSem)
    }

    private fun tokenizeLatinAbjad(raw: String): List<String> {
        val s = raw.lowercase(Locale.ROOT)
        val ids = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val two = if (i + 1 < s.length) s.substring(i, i + 2) else ""
            val last = i + 1 >= s.length
            val last2 = i + 2 >= s.length
            when {
                two == "sh" || ch == 'š' -> { ids.add("SH"); i += if (two == "sh") 2 else 1 }
                two == "kh" || ch == 'x' -> { ids.add("X"); i += if (two == "kh") 2 else 1 }
                two == "gh" || ch == 'γ' -> { ids.add("GH"); i += if (two == "gh") 2 else 1 }
                two == "zh" || ch == 'ž' -> { ids.add("J"); i += if (two == "zh") 2 else 1 }
                two == "ch" || ch == 'č' -> { ids.add("C"); i += if (two == "ch") 2 else 1 }
                two == "th" || ch == 'θ' -> { ids.add("T"); i += if (two == "th") 2 else 1 }
                two == "dh" || ch == 'δ' -> { ids.add("D"); i += if (two == "dh") 2 else 1 }
                two == "ph" -> { ids.add("F"); i += 2 }
                two == "aa" || ch == 'ā' -> { ids.add("A"); i += if (two == "aa") 2 else 1 }
                two == "ii" || ch == 'ī' -> { ids.add("Y"); i += if (two == "ii") 2 else 1 }
                two == "uu" || two == "oo" || ch == 'ū' || ch == 'ō' -> {
                    ids.add("W"); i += if (two == "uu" || two == "oo") 2 else 1
                }
                two == "ee" || ch == 'ē' -> { ids.add("Y"); i += if (two == "ee") 2 else 1 }
                ch == 'e' && two == "eh" && last2 -> { ids.add("HE"); i += 2 }
                ch == 'e' && last -> { ids.add("HE"); i += 1 }
                ch == 'a' || ch == 'ʾ' || ch == '\'' || ch == '’' -> { ids.add("A"); i += 1 }
                ch == 'b' -> { ids.add("B"); i += 1 }
                ch == 'c' -> { ids.add("K"); i += 1 }
                ch == 'd' -> { ids.add("D"); i += 1 }
                ch == 'e' -> { ids.add("Y"); i += 1 }
                ch == 'f' -> { ids.add("F"); i += 1 }
                ch == 'g' -> { ids.add("G"); i += 1 }
                ch == 'ḥ' -> { ids.add("H"); i += 1 }
                ch == 'h' -> { ids.add("HE"); i += 1 }
                ch == 'i' || ch == 'y' -> { ids.add("Y"); i += 1 }
                ch == 'j' || ch == 'ǰ' -> { ids.add("JY"); i += 1 }
                ch == 'k' -> { ids.add("K"); i += 1 }
                ch == 'l' -> { ids.add("L"); i += 1 }
                ch == 'm' -> { ids.add("M"); i += 1 }
                ch == 'n' -> { ids.add("N"); i += 1 }
                ch == 'o' || ch == 'u' || ch == 'w' || ch == 'v' -> { ids.add("W"); i += 1 }
                ch == 'p' -> { ids.add("P"); i += 1 }
                ch == 'q' -> { ids.add("Q"); i += 1 }
                ch == 'r' -> { ids.add("R"); i += 1 }
                ch == 'ṣ' -> { ids.add("SD"); i += 1 }
                ch == 's' -> { ids.add("S"); i += 1 }
                ch == 'ṭ' -> { ids.add("TT"); i += 1 }
                ch == 't' -> { ids.add("T"); i += 1 }
                ch == 'z' -> { ids.add("Z"); i += 1 }
                ch == 'ʿ' -> { ids.add("AY"); i += 1 }
                else -> i++
            }
        }
        return ids
    }

    // ----- دبیره‌های آوایی -----

    private fun tokenizePersian(word: String): List<Tok> {
        val chars = ArrayList<Char>()
        for (ch in word) {
            val n = normalize(ch)
            if (!isMark(n)) chars.add(n)
        }
        val out = ArrayList<Tok>()
        var i = 0
        while (i < chars.size) {
            val ch = chars[i]
            val nxt = if (i + 1 < chars.size) chars[i + 1] else 0.toChar()
            val prev = out.lastOrNull()
            when (ch) {
                'آ' -> { out.add(Tok(true, "AA")); i++ }
                'ا' -> {
                    // «ای» و «او» فقط در آغاز واژه واکه‌ی بلندند (ایران، اوستا).
                    // در میان واژه معمولاً āya است (خشایار).
                    if (nxt == 'ی' && prev == null) {
                        out.add(Tok(true, "II")); i += 2
                    } else if (nxt == 'و' && prev == null) {
                        out.add(Tok(true, "UU")); i += 2
                    } else {
                        out.add(Tok(true, if (prev == null) "A" else "AA")); i++
                    }
                }
                'و' -> {
                    val silent = i > 0 && chars[i - 1] == 'خ' && nxt == 'ا'
                    if (prev == null || prev.vowel) {
                        out.add(Tok(false, "v")); i++
                    } else if (silent) {
                        i++
                    } else {
                        out.add(Tok(true, "UU")); i++
                    }
                }
                'ی' -> {
                    // «یو» همخوان y + واکه، نه ī + v (داریوش)
                    if (nxt == 'و' || prev == null || prev.vowel) {
                        out.add(Tok(false, "y"))
                    } else {
                        out.add(Tok(true, "II"))
                    }
                    i++
                }
                'ه' -> {
                    val last = i == chars.size - 1
                    out.add(
                        if (last && prev != null && !prev.vowel) Tok(true, "E")
                        else Tok(false, "h")
                    )
                    i++
                }
                'ع', 'ء', 'ئ', 'ؤ' -> i++
                else -> {
                    val id = CONS[ch]
                    if (id != null) out.add(Tok(false, id))
                    i++
                }
            }
        }
        return out
    }

    private fun tokenizeLatinPhonemic(raw: String, oldPersian: Boolean): List<Tok> {
        val s = raw.lowercase(Locale.ROOT)
            .replace("c'", "č")
            .replace("c’", "č")
        val result = ArrayList<Tok>()
        var i = 0
        fun two(): String = if (i + 1 < s.length) s.substring(i, i + 2) else ""
        while (i < s.length) {
            val ch = s[i]
            val t = two()
            when {
                t == "sh" || ch == 'š' -> { result.add(Tok(false, "sh")); i += if (t == "sh") 2 else 1 }
                t == "zh" || ch == 'ž' -> { result.add(Tok(false, "zh")); i += if (t == "zh") 2 else 1 }
                t == "ch" || ch == 'č' -> { result.add(Tok(false, "ch")); i += if (t == "ch") 2 else 1 }
                t == "th" || ch == 'θ' -> { result.add(Tok(false, "th")); i += if (t == "th") 2 else 1 }
                t == "dh" || ch == 'δ' -> { result.add(Tok(false, "dh")); i += if (t == "dh") 2 else 1 }
                t == "gh" || ch == 'γ' -> { result.add(Tok(false, "gh")); i += if (t == "gh") 2 else 1 }
                t == "kh" -> { result.add(Tok(false, "x")); i += 2 }
                t == "ph" -> { result.add(Tok(false, "f")); i += 2 }
                t == "ng" -> { result.add(Tok(false, if (oldPersian) "n" else "ng")); i += 2 }
                t == "aa" || ch == 'ā' -> { result.add(Tok(true, "AA")); i += if (t == "aa") 2 else 1 }
                t == "ii" || ch == 'ī' -> { result.add(Tok(true, "II")); i += if (t == "ii") 2 else 1 }
                t == "uu" || ch == 'ū' -> { result.add(Tok(true, "UU")); i += if (t == "uu") 2 else 1 }
                t == "ee" || ch == 'ē' -> {
                    result.add(Tok(true, if (oldPersian) "I" else "EE"))
                    i += if (t == "ee") 2 else 1
                }
                t == "oo" || ch == 'ō' -> {
                    result.add(Tok(true, if (oldPersian) "U" else "OO"))
                    i += if (t == "oo") 2 else 1
                }
                ch == 'x' -> { result.add(Tok(false, "x")); i++ }
                ch == 'ą' || ch == 'ə' -> { result.add(Tok(true, if (oldPersian) "A" else "SCHWA")); i++ }
                ch == 'a' -> { result.add(Tok(true, "A")); i++ }
                ch == 'i' -> { result.add(Tok(true, "I")); i++ }
                ch == 'u' -> { result.add(Tok(true, "U")); i++ }
                ch == 'e' -> { result.add(Tok(true, if (oldPersian) "I" else "E")); i++ }
                ch == 'o' -> { result.add(Tok(true, if (oldPersian) "U" else "O")); i++ }
                ch == 'ç' || ch == 'ṣ' -> { result.add(Tok(false, if (oldPersian) "ç" else "s")); i++ }
                ch == 'c' -> { result.add(Tok(false, if (oldPersian) "c" else "ch")); i++ }
                ch == 'q' -> { result.add(Tok(false, "k")); i++ }
                ch == 'w' -> { result.add(Tok(false, "v")); i++ }
                ch == 'j' || ch == 'ǰ' -> { result.add(Tok(false, "j")); i++ }
                ch in "bcdfghklmnprstvyz" -> { result.add(Tok(false, ch.toString())); i++ }
                else -> i++
            }
        }
        return result
    }

    private fun renderAvestan(toks: List<Tok>, implicitA: Boolean): String {
        val out = StringBuilder()
        var prevConsonant = false
        for (t in toks) {
            if (!t.vowel) {
                if (implicitA && prevConsonant) out.appendCodePoint(0x10B00)
                val code = AV_CONS[t.id]
                if (code != null) out.appendCodePoint(code)
                prevConsonant = true
            } else {
                out.appendCodePoint(AV_VOWEL[t.id] ?: 0x10B00)
                prevConsonant = false
            }
        }
        return out.toString()
    }

    private fun renderOldPersian(toks: List<Tok>): String {
        val out = StringBuilder()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.vowel) {
                val code = when (t.id) {
                    "I", "II" -> 0x103A1
                    "U", "UU" -> 0x103A2
                    else -> 0x103A0
                }
                out.appendCodePoint(code)
                i++
                continue
            }
            val signs = opSigns(t.id)
            val next = toks.getOrNull(i + 1)
            if (next != null && next.vowel) {
                when (next.id) {
                    "I", "II" -> {
                        if (signs[1] != 0) out.appendCodePoint(signs[1])
                        else {
                            if (signs[0] != 0) out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A1)
                        }
                    }
                    "U", "UU" -> {
                        if (signs[2] != 0) out.appendCodePoint(signs[2])
                        else {
                            if (signs[0] != 0) out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A2)
                        }
                    }
                    "AA" -> {
                        if (signs[0] != 0) out.appendCodePoint(signs[0])
                        out.appendCodePoint(0x103A0)
                    }
                    else -> if (signs[0] != 0) out.appendCodePoint(signs[0])
                }
                i += 2
            } else {
                if (signs[0] != 0) out.appendCodePoint(signs[0])
                i++
            }
        }
        return out.toString()
    }

    // ---------------------------------------------------------------------------------
    // جدول آموزشی
    // ---------------------------------------------------------------------------------

    fun alphabet(script: AncientScript): List<AlphaEntry> = when (script) {
        AncientScript.OLD_PERSIAN -> oldPersianAlphabet()
        AncientScript.AVESTAN -> avestanAlphabet()
        AncientScript.MANICHAEAN -> mergedEntries(TABLE_MANICHAEAN, SEM_ORDER + MANICHAEAN_EXTRAS)
        AncientScript.BOOK_PAHLAVI -> bookPahlaviAlphabet()
        else -> mergedEntries(abjadTable(script), SEM_ORDER)
    }

    /** حرف‌هایی که در یک دبیره به یک نشانه رسیده‌اند (مثل «و، ع، ر» در پهلوی) در یک سطر می‌آیند. */
    private fun mergedEntries(table: Map<String, Int>, ids: List<String>): List<AlphaEntry> {
        val byCp = LinkedHashMap<Int, MutableList<String>>()
        for (id in ids) {
            val cp = table[id] ?: continue
            byCp.getOrPut(cp) { mutableListOf() }.add(id)
        }
        val result = ArrayList<AlphaEntry>()
        for ((code, group) in byCp) {
            val latin = group.joinToString(" / ") { SEM_LATIN[it] ?: it }
            val persian = group.joinToString(" / ") { SEM_PERSIAN[it] ?: it }
            val note = if (group.size > 1) {
                "یک نشانه برای چند حرف"
            } else {
                SEM_NAME[group[0]] ?: ""
            }
            result.add(AlphaEntry(code, latin, persian, note))
        }
        return result
    }

    /**
     * جدول پهلوی کتابی: همهٔ نشانه‌های فونت روی بلوک عبری، به‌جز U+05C7 که از آنِ خط عبری است.
     * نام هر سطر همان نام حرف سامی است که نشانه روی جایش نشسته است.
     */
    private fun bookPahlaviAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(code, latin, fa, note))
        }
        val dotted = "نقطه‌دار؛ در تبدیل متن استفاده نمی‌شود"
        add(0x05C6, "—", "—", "نشانهٔ ویژه با دو علامت بالا؛ در تبدیل متن استفاده نمی‌شود")
        add(0x05D0, "ʾ / ā", "ا / آ", "alef")
        add(0x05D1, "b", "ب", "bet؛ کشیدهٔ بلند به چپ دارد")
        add(0x05D2, "g / ǰ", "گ / ج", "gimel")
        add(0x05D3, "d", "د", "dalet؛ $dotted (به‌جایش کاف)")
        add(0x05D4, "h", "ه", "he؛ هم‌شکل lamed و ayin (در تبدیل فقط این به کار می‌رود)")
        add(0x05D5, "w / ū / ō", "و", "vav")
        add(0x05D6, "z", "ز", "zayin؛ $dotted (به‌جایش alef)")
        add(0x05D7, "ḥ / x", "ح / خ", "het؛ هم‌شکل samekh")
        add(0x05D8, "ṭ", "ط", "tet؛ $dotted (به‌جایش gimel)")
        add(0x05D9, "y / ī", "ی", "yod")
        add(0x05DA, "k", "ک", "kaf پایانی؛ در پایان واژه")
        add(0x05DB, "k", "ک", "kaf")
        add(0x05DC, "l", "ل", "lamed؛ هم‌شکل he و ayin")
        add(0x05DD, "m", "م", "mem پایانی؛ در پایان واژه")
        add(0x05DE, "m", "م", "mem")
        add(0x05DF, "n", "ن", "nun پایانی؛ در پایان واژه")
        add(0x05E0, "n", "ن", "nun")
        add(0x05E1, "s", "س", "samekh؛ هم‌شکل het")
        add(0x05E2, "ʿ", "ع", "ayin؛ هم‌شکل he و lamed")
        add(0x05E3, "p / f", "پ / ف", "pe پایانی؛ در پایان واژه")
        add(0x05E4, "p / f", "پ / ف", "pe")
        add(0x05E5, "ṣ / č", "ص / چ", "tsadi پایانی")
        add(0x05E6, "ṣ / č", "ص / چ", "tsadi؛ $dotted (به‌جایش tsadi پایانی)")
        add(0x05E7, "q", "ق", "qof")
        add(0x05E8, "r", "ر", "resh؛ $dotted (به‌جایش vav)")
        add(0x05E9, "š", "ش", "shin؛ $dotted (به‌جایش kaf پایانی)")
        add(0x05EA, "t", "ت", "tav؛ $dotted (به‌جایش gimel)")
        add(0x05F0, "—", "—", "نشانهٔ ویژه (double vav)؛ $dotted")
        add(0x05F1, "—", "—", "نشانهٔ ویژه (vav-yod)؛ $dotted")
        add(0x05F2, "—", "—", "نشانهٔ ویژه (double yod)؛ ارزش آوایی مشخص ندارد و در تبدیل متن نیست")
        return e
    }

    private fun oldPersianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(code, latin, fa, note))
        }
        add(0x103A0, "a", "اَ", "واکه")
        add(0x103A1, "i", "اِ", "واکه")
        add(0x103A2, "u", "اُ", "واکه")
        add(0x103A3, "ka", "کَ")
        add(0x103A4, "ku", "کُ")
        add(0x103A5, "ga", "گَ")
        add(0x103A6, "gu", "گُ")
        add(0x103A7, "xa", "خَ")
        add(0x103A8, "ca", "چَ")
        add(0x103A9, "ja", "جَ")
        add(0x103AA, "ji", "جِ")
        add(0x103AB, "ta", "تَ")
        add(0x103AC, "tu", "تُ")
        add(0x103AD, "da", "دَ")
        add(0x103AE, "di", "دِ")
        add(0x103AF, "du", "دُ")
        add(0x103B0, "θa", "ثَ")
        add(0x103B1, "pa", "پَ")
        add(0x103B2, "ba", "بَ")
        add(0x103B3, "fa", "فَ")
        add(0x103B4, "na", "نَ")
        add(0x103B5, "nu", "نُ")
        add(0x103B6, "ma", "مَ")
        add(0x103B7, "mi", "مِ")
        add(0x103B8, "mu", "مُ")
        add(0x103B9, "ya", "یَ")
        add(0x103BA, "va", "وَ")
        add(0x103BB, "vi", "وِ")
        add(0x103BC, "ra", "رَ")
        add(0x103BD, "ru", "رُ")
        add(0x103BE, "la", "لَ")
        add(0x103BF, "sa", "سَ")
        add(0x103C0, "za", "زَ")
        add(0x103C1, "ša", "شَ", "نشانه‌ی š")
        add(0x103C2, "ça", "—", "نشانه‌ی ویژه‌ی ç")
        add(0x103C3, "ha", "هَ")
        add(0x103C8, "Auramazdā", "اهورامزدا", "واژه‌نگار")
        add(0x103C9, "Auramazdā (۲)", "اهورامزدا", "واژه‌نگار، شکل دوم")
        add(0x103CA, "Auramazdāha", "اهورامزدا", "واژه‌نگار، حالت اضافی")
        add(0x103CB, "xšāyaθiya", "شاه", "واژه‌نگار")
        add(0x103CC, "dahyāuš", "سرزمین", "واژه‌نگار")
        add(0x103CD, "dahyāuš (۲)", "سرزمین", "واژه‌نگار، شکل دوم")
        add(0x103CE, "baga", "بَغ (خدا)", "واژه‌نگار")
        add(0x103CF, "būmiš", "زمین", "واژه‌نگار")
        add(0x103D0, "·", "فاصله", "جداکننده‌ی واژه")
        add(0x103D1, "۱", "یک", "شماره")
        add(0x103D2, "۲", "دو", "شماره")
        add(0x103D3, "۱۰", "ده", "شماره")
        add(0x103D4, "۲۰", "بیست", "شماره")
        add(0x103D5, "۱۰۰", "صد", "شماره")
        return e
    }

    private fun avestanAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(code, latin, fa, note))
        }
        add(0x10B00, "a", "اَ", "واکه")
        add(0x10B01, "ā", "آ", "واکه")
        add(0x10B02, "å", "—", "واکه")
        add(0x10B03, "ā̊", "—", "واکه")
        add(0x10B04, "ą", "—", "واکه‌ی خیشومی")
        add(0x10B05, "ą̇", "—", "واکه‌ی خیشومی")
        add(0x10B06, "ə", "—", "واکه")
        add(0x10B07, "ə̄", "—", "واکه")
        add(0x10B08, "e", "اِ / ه‌ی پایانی", "واکه")
        add(0x10B09, "ē", "—", "واکه")
        add(0x10B0A, "o", "—", "واکه")
        add(0x10B0B, "ō", "—", "واکه")
        add(0x10B0C, "i", "اِ", "واکه")
        add(0x10B0D, "ī", "ای", "واکه")
        add(0x10B0E, "u", "اُ", "واکه")
        add(0x10B0F, "ū", "او", "واکه")
        add(0x10B10, "k", "ک / ق")
        add(0x10B11, "x", "خ")
        add(0x10B12, "xʸ", "—")
        add(0x10B13, "xᵛ", "—")
        add(0x10B14, "g", "گ")
        add(0x10B15, "ġ", "—")
        add(0x10B16, "γ", "غ")
        add(0x10B17, "č", "چ")
        add(0x10B18, "ǰ", "ج")
        add(0x10B19, "t", "ت / ط")
        add(0x10B1A, "θ", "ث")
        add(0x10B1B, "d", "د")
        add(0x10B1C, "δ", "ذ")
        add(0x10B1D, "ṯ", "—")
        add(0x10B1E, "p", "پ")
        add(0x10B1F, "f", "ف")
        add(0x10B20, "b", "ب")
        add(0x10B21, "β", "—")
        add(0x10B22, "ŋ", "—")
        add(0x10B23, "ŋʸ", "—")
        add(0x10B24, "ŋᵛ", "—")
        add(0x10B25, "n", "ن")
        add(0x10B26, "ń", "—")
        add(0x10B27, "ṇ", "—")
        add(0x10B28, "m", "م")
        add(0x10B29, "m̨", "—")
        add(0x10B2A, "ẏ", "—")
        add(0x10B2B, "y", "ی (همخوان)")
        add(0x10B2C, "v", "و (همخوان)")
        add(0x10B2D, "r", "ر")
        add(0x10B2E, "l", "ل")
        add(0x10B2F, "s", "س / ص")
        add(0x10B30, "z", "ز / ض / ظ")
        add(0x10B31, "š", "ش")
        add(0x10B32, "ž", "ژ")
        add(0x10B33, "š́", "—")
        add(0x10B34, "ṣ̌", "—")
        add(0x10B35, "h", "ه / ح")
        return e
    }
}
