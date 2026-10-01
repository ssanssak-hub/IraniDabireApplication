package com.example.persianfontkeyboard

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
                "واکه‌ی کوتاه a معمولاً در نشانه‌ی همخوان نهفته است: k به‌صورت ka، d به‌صورت da خوانده می‌شود؛ برای همین پس از همخوان، a معمولاً نشانه‌ی جدا نمی‌خواهد. برای i و u فقط بعضی همخوان‌ها نشانه‌ی ویژه دارند: d/di/du، j/ji، m/mi/mu، v/vi، k/ku، g/gu، t/tu، n/nu و r/ru. در دیگر همخوان‌ها، i یا u پس از همخوان با نشانه‌ی واکه‌ی جدا نوشته می‌شود. واکه‌های مستقل a، i و u نشانه‌های جداگانه دارند. این خط املای آواییِ یک‌به‌یک نیست؛ برای لاتین از آوانویسی علمی (مانند š، θ، ç و v) استفاده کنید؛ w، e، o، gh و zh نشانه‌ی مستقل پارسی باستان نیستند."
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
                "چند حرف در آن یکی شده‌اند: «و، ع، ر» یک نشانه دارند و «م، ق» هم یک نشانه."
    ),
    PSALTER_PAHLAVI(
        "پهلوی کتابی (زبوری)", true,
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
    );

    /** آیا تبدیل این دبیره بر پایه‌ی آوا (و نه حرف‌به‌حرف) انجام می‌شود؟ */
    val isPhonemic: Boolean
        get() = this == OLD_PERSIAN || this == AVESTAN
}

/**
 * تبدیل تقریبی متن فارسی به دبیره‌های باستانی.
 *
 * دبیره‌های «آبجدی» (آرامی، پارتی، پهلوی، مانوی) حرف‌به‌حرف و بر پایه‌ی هم‌ردیفی حرف‌های
 * ابجد (ا ب ج د ...) تبدیل می‌شوند. پارسی باستان و اوستایی بر پایه‌ی آوا ساخته می‌شوند.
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

    private fun abjadTable(script: AncientScript): Map<String, Int> = when (script) {
        AncientScript.IMPERIAL_ARAMAIC -> TABLE_ARAMAIC
        AncientScript.INSCR_PARTHIAN -> TABLE_PARTHIAN
        AncientScript.INSCR_PAHLAVI -> TABLE_PAHLAVI_INSC
        AncientScript.PSALTER_PAHLAVI -> TABLE_PAHLAVI_PSALTER
        AncientScript.MANICHAEAN -> TABLE_MANICHAEAN
        else -> TABLE_ARAMAIC
    }

    /** حرف فارسی ← حرف سامی (برای دبیره‌های آبجدی) */
    private val PERSIAN_TO_SEM: Map<Char, String> = mapOf(
        'ا' to "A", 'آ' to "A", 'ء' to "A", 'ئ' to "A", 'ؤ' to "W",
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
        "A" to 0x10B00, "AA" to 0x10B01, "E" to 0x10B08,
        "I" to 0x10B0C, "II" to 0x10B0D, "U" to 0x10B0E, "UU" to 0x10B0F
    )

    private val AV_CONS: Map<String, Int> = mapOf(
        "k" to 0x10B10, "x" to 0x10B11, "g" to 0x10B14, "gh" to 0x10B16, "ch" to 0x10B17,
        "j" to 0x10B18, "t" to 0x10B19, "th" to 0x10B1A, "d" to 0x10B1B, "dh" to 0x10B1C,
        "p" to 0x10B1E, "f" to 0x10B1F, "b" to 0x10B20, "n" to 0x10B25, "m" to 0x10B28,
        "y" to 0x10B2B, "v" to 0x10B2C, "r" to 0x10B2D, "l" to 0x10B2E, "s" to 0x10B2F,
        "z" to 0x10B30, "sh" to 0x10B31, "zh" to 0x10B32, "h" to 0x10B35
    )

    /** [بدون واکه / با «ای» / با «او»]؛ ۰ یعنی نشانه‌ی جدا وجود ندارد. */
    private fun opSigns(id: String): IntArray = when (id) {
        "k" -> intArrayOf(0x103A3, 0, 0x103A4)
        "g" -> intArrayOf(0x103A5, 0, 0x103A6)
        "x" -> intArrayOf(0x103A7, 0, 0)
        "c", "ch" -> intArrayOf(0x103A8, 0, 0)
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
        else -> intArrayOf(0x103A0, 0, 0)
    }

    private class Tok(val vowel: Boolean, val id: String)

    // ---------------------------------------------------------------------------------
    // API
    // ---------------------------------------------------------------------------------

    fun convert(text: String, script: AncientScript): String {
        if (text.isEmpty()) return ""
        // پارسی باستان ورودی لاتین را مستقیم به آوانویسیِ نشانه‌های خودش می‌برد؛
        // هرگز u را به v/w یا حروف لاتین را به‌طور حدسی به فارسی تبدیل نمی‌کنیم.
        if (script == AncientScript.OLD_PERSIAN && containsLatinTransliteration(text)) {
            return convertOldPersianLatin(text)
        }
        return if (script.isPhonemic) convertPhonemic(text, script) else convertAbjad(text, script)
    }

    private fun containsLatinTransliteration(text: String): Boolean =
        text.any { it in 'A'..'Z' || it in 'a'..'z' || it in 'Ā'..'ž' }

    /**
     * آوانویسی لاتینِ پارسی باستان، نه آوانویسی انگلیسی.
     * a/i/u مستقل واکه‌اند؛ همخوان‌ها طبق نشانه‌های واقعی خط نگاشته می‌شوند.
     * u با v یکی نیست و w/e/o/gh/zh عمداً به نشانه‌ی دیگری تبدیل نمی‌شوند.
     */
    private fun convertOldPersianLatin(text: String): String {
        val out = StringBuilder()
        val latinWord = StringBuilder()
        val persianWord = StringBuilder()

        fun flushLatin() {
            if (latinWord.isEmpty()) return
            val toks = tokenizeOldPersianLatin(latinWord.toString())
            if (toks.isNotEmpty()) renderOldPersian(toks, out)
            latinWord.setLength(0)
        }
        fun flushPersian() {
            if (persianWord.isEmpty()) return
            renderOldPersian(tokenize(persianWord.toString()), out)
            persianWord.setLength(0)
        }
        fun flushAll() { flushLatin(); flushPersian() }

        for (ch in text) {
            when {
                isWordChar(ch) -> {
                    flushLatin()
                    persianWord.append(ch)
                }
                isLatinTransliterationChar(ch) || ch == '\'' || ch == '\u0304' -> {
                    flushPersian()
                    latinWord.append(ch)
                }
                else -> {
                    flushAll()
                    when (ch) {
                        ' ' -> out.appendCodePoint(0x103D0)
                        '\t', '\n', '\r' -> out.append(ch)
                        else -> out.append(ch)
                    }
                }
            }
        }
        flushAll()
        return out.toString()
    }

    private fun isLatinTransliterationChar(c: Char): Boolean =
        c.lowercaseChar() in "abcdfghijklmnprstuvxyz" ||
            c in "āĀīĪūŪçÇθΘšŠṣṢčČ"

    private fun tokenizeOldPersianLatin(raw: String): List<Tok> {
        val s = raw.lowercase(Locale.ROOT)
            .replace("c'", "č").replace("c’", "č")
            .replace('ā', 'Ā').replace('ī', 'Ī').replace('ū', 'Ū')
        val result = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val next = s.getOrNull(i + 1)
            when {
                ch == 'Ā' -> { result.add(Tok(true, "AA")); i++ }
                ch == 'Ī' -> { result.add(Tok(true, "II")); i++ }
                ch == 'Ū' -> { result.add(Tok(true, "UU")); i++ }
                ch == 's' && next == 'h' -> { result.add(Tok(false, "sh")); i += 2 }
                ch == 't' && next == 'h' -> { result.add(Tok(false, "th")); i += 2 }
                ch == 'c' && next == 'h' -> { result.add(Tok(false, "ch")); i += 2 }
                ch == 'a' -> { result.add(Tok(true, "A")); i++ }
                ch == 'i' -> { result.add(Tok(true, "I")); i++ }
                ch == 'u' -> { result.add(Tok(true, "U")); i++ }
                ch == 'š' -> { result.add(Tok(false, "sh")); i++ }
                ch == 'θ' -> { result.add(Tok(false, "th")); i++ }
                ch == 'ç' || ch == 'ṣ' -> { result.add(Tok(false, "ç")); i++ }
                ch == 'č' -> { result.add(Tok(false, "ch")); i++ }
                ch == 'x' -> { result.add(Tok(false, "x")); i++ }
                ch == 'c' -> { result.add(Tok(false, "c")); i++ }
                ch == 'j' -> { result.add(Tok(false, "j")); i++ }
                ch == 'v' -> { result.add(Tok(false, "v")); i++ }
                ch == 'y' -> { result.add(Tok(false, "y")); i++ }
                ch == 'z' -> { result.add(Tok(false, "z")); i++ }
                ch == 's' -> { result.add(Tok(false, "s")); i++ }
                ch == 'h' -> { result.add(Tok(false, "h")); i++ }
                ch == 'r' -> { result.add(Tok(false, "r")); i++ }
                ch == 'l' -> { result.add(Tok(false, "l")); i++ }
                ch == 'm' -> { result.add(Tok(false, "m")); i++ }
                ch == 'n' -> { result.add(Tok(false, "n")); i++ }
                ch == 'p' -> { result.add(Tok(false, "p")); i++ }
                ch == 'b' -> { result.add(Tok(false, "b")); i++ }
                ch == 't' -> { result.add(Tok(false, "t")); i++ }
                ch == 'd' -> { result.add(Tok(false, "d")); i++ }
                ch == 'g' -> { result.add(Tok(false, "g")); i++ }
                ch == 'k' -> { result.add(Tok(false, "k")); i++ }
                ch == 'f' -> { result.add(Tok(false, "f")); i++ }
                // e/o/w/gh/zh و حروف دیگر در آوانویسی پارسی باستان نشانه‌ی مستقل ندارند.
                else -> { i++ }
            }
        }
        return result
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

    // ----- دبیره‌های آبجدی -----

    private fun convertAbjad(text: String, script: AncientScript): String {
        val table = abjadTable(script)
        val sb = StringBuilder()
        for (raw in text) {
            if (isMark(raw) || raw == '\u200C') continue
            val c = normalize(raw)
            val sem = PERSIAN_TO_SEM[c]
            if (sem == null) {
                sb.append(raw)
                continue
            }
            val cp = table[sem] ?: FALLBACK[sem]?.let { table[it] }
            if (cp == null) sb.append(c) else sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    // ----- دبیره‌های آوایی -----

    private fun convertPhonemic(text: String, script: AncientScript): String {
        val out = StringBuilder()
        val word = StringBuilder()

        fun flush() {
            if (word.isEmpty()) return
            val toks = tokenize(word.toString())
            if (script == AncientScript.AVESTAN) renderAvestan(toks, out) else renderOldPersian(toks, out)
            word.setLength(0)
        }

        for (ch in text) {
            when {
                isWordChar(ch) -> word.append(ch)
                ch == '\u200C' -> flush()
                ch == ' ' -> {
                    flush()
                    if (script == AncientScript.OLD_PERSIAN) out.appendCodePoint(0x103D0) else out.append(' ')
                }
                else -> {
                    flush()
                    out.append(ch)
                }
            }
        }
        flush()
        return out.toString()
    }

    private fun tokenize(word: String): List<Tok> {
        val out = ArrayList<Tok>()
        for (i in word.indices) {
            val ch = normalize(word[i])
            val prev = out.lastOrNull()
            when (ch) {
                'آ' -> out.add(Tok(true, "AA"))
                'ا' -> out.add(Tok(true, if (prev == null) "A" else "AA"))
                'و' -> {
                    val silent = i > 0 && normalize(word[i - 1]) == 'خ' &&
                            i + 1 < word.length && normalize(word[i + 1]) == 'ا'
                    if (prev == null || prev.vowel) {
                        out.add(Tok(false, "v"))
                    } else if (!silent) {
                        out.add(Tok(true, "UU"))
                    }
                }
                'ی' -> out.add(
                    if (prev == null || prev.vowel) Tok(false, "y") else Tok(true, "II")
                )
                'ه' -> out.add(
                    if (i == word.length - 1 && prev != null && !prev.vowel) Tok(true, "E")
                    else Tok(false, "h")
                )
                'ع', 'ء', 'ئ', 'ؤ' -> {
                }
                '\u064E' -> out.add(Tok(true, "A"))
                '\u0650' -> out.add(Tok(true, "I"))
                '\u064F' -> out.add(Tok(true, "U"))
                '\u0651' -> {
                    if (prev != null && !prev.vowel) out.add(Tok(false, prev.id))
                }
                '\u0670' -> out.add(Tok(true, "AA"))
                else -> {
                    val id = CONS[ch]
                    if (id != null) out.add(Tok(false, id))
                }
            }
        }
        return out
    }

    private fun renderAvestan(toks: List<Tok>, out: StringBuilder) {
        var prevConsonant = false
        for (t in toks) {
            if (!t.vowel) {
                // بین دو همخوان پشت‌سرهم یک «اَ» کوتاه می‌گذاریم تا متن خواناتر شود
                if (prevConsonant) out.appendCodePoint(0x10B00)
                val cp = AV_CONS[t.id]
                if (cp != null) out.appendCodePoint(cp)
                prevConsonant = true
            } else {
                out.appendCodePoint(AV_VOWEL[t.id] ?: 0x10B00)
                prevConsonant = false
            }
        }
    }

    private fun renderOldPersian(toks: List<Tok>, out: StringBuilder) {
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.vowel) {
                val cp = when (t.id) {
                    "I", "II" -> 0x103A1
                    "U", "UU" -> 0x103A2
                    else -> 0x103A0
                }
                out.appendCodePoint(cp)
                i++
                continue
            }
            val signs = opSigns(t.id)
            val next = toks.getOrNull(i + 1)
            if (next != null && next.vowel) {
                when (next.id) {
                    "I", "II" -> {
                        if (signs[1] != 0) {
                            out.appendCodePoint(signs[1])
                        } else {
                            out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A1)
                        }
                    }
                    "U", "UU" -> {
                        if (signs[2] != 0) {
                            out.appendCodePoint(signs[2])
                        } else {
                            out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A2)
                        }
                    }
                    "AA" -> {
                        out.appendCodePoint(signs[0])
                        out.appendCodePoint(0x103A0)
                    }
                    else -> out.appendCodePoint(signs[0])
                }
                i += 2
            } else {
                out.appendCodePoint(signs[0])
                i++
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // جدول آموزشی
    // ---------------------------------------------------------------------------------

    fun alphabet(script: AncientScript): List<AlphaEntry> = when (script) {
        AncientScript.OLD_PERSIAN -> oldPersianAlphabet()
        AncientScript.AVESTAN -> avestanAlphabet()
        AncientScript.MANICHAEAN -> mergedEntries(TABLE_MANICHAEAN, SEM_ORDER + MANICHAEAN_EXTRAS)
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
        for ((cp, group) in byCp) {
            val latin = group.joinToString(" / ") { SEM_LATIN[it] ?: it }
            val persian = group.joinToString(" / ") { SEM_PERSIAN[it] ?: it }
            val note = if (group.size > 1) {
                "یک نشانه برای چند حرف"
            } else {
                SEM_NAME[group[0]] ?: ""
            }
            result.add(AlphaEntry(cp, latin, persian, note))
        }
        return result
    }

    private fun oldPersianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(cp: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(cp, latin, fa, note))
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
        add(0x103D1, "۱", "یک", "عدد")
        add(0x103D2, "۲", "دو", "عدد")
        add(0x103D3, "۱۰", "ده", "عدد")
        add(0x103D4, "۲۰", "بیست", "عدد")
        add(0x103D5, "۱۰۰", "صد", "عدد")
        return e
    }

    private fun avestanAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(cp: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(cp, latin, fa, note))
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
