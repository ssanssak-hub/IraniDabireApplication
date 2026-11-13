package com.example.persianfontkeyboard

import java.text.Normalizer
import java.util.Locale

/**
 * یک سطر از جدول آموزشی دبیره ایرانی.
 * ستون‌ها (از چپ به راست): کاراکتر، نمایشگر، معادل لاتین، معادل عربی، توضیح، نام کاراکتر.
 *
 * [key] هم «کاراکتر» است (با فونت پیش‌فرض اپلیکیشن کشیده می‌شود) و هم «نمایشگر»
 * (کلیدی که کاربر می‌زند؛ با فونت گوشی نشان داده می‌شود).
 * [showKey] فقط وقتی پر است که خودِ کلید در فونت گوشی دیده نمی‌شود (مثل U+2000 که فاصله است).
 */
data class IraniEntry(
    val key: String,
    val latin: String,
    val arabic: String,
    val note: String,
    val name: String,
    val section: String? = null,
    val showKey: String? = null
) {
    val shownKey: String get() = showKey ?: key
}

object IraniDabireh {

    val HISTORY: String get() =
        AppLang.t("این دبیره برای زبان‌های ایرانی از هفته اول اردیبهشت ۱۳۹۴ تا اردیبهشت ۱۳۹۶ ساخته شده است. ", "This script was made for Iranian languages from the first week of Ordibehesht 1394 to Ordibehesht 1396 (Solar Hijri).") +
            AppLang.t("این دبیره از چپ به راست نوشته می‌شود، منفصل و فاقد قانون و مقررات و دقیقترین خط حهان است. ", "This script is written left to right, is separate-letter, has no rules or regulations, and is the most precise script in the world.") +
            AppLang.t("این دبیره همانند هام دبیره یا پهلوی کتابی فاقد یونیکد جهانی است و هنگام کپی به خارج از برنامه ", "Like Ham-Dabireh or Book Pahlavi, this script has no universal Unicode, and when copied outside the app ") +
            AppLang.t("که فونت پیش‌فرض اپلیکیشن در آن نصب نیست، کاراکترهای دبیره ایرانی نمایش داده نمی‌شود.", "to a place where the app's default font isn't installed, the Iranian-script characters aren't displayed.") +
            AppLang.t("برای متمایز کردن حرف «ی» از حرف «ایـ» و همچنین حرف «و» (صامت) از «او» (مصوت)، قبل از آن‌ها از علامت ▶┊◀ در کیبورد گوشی استفاده کنید. ", "To tell the letter «ی» from «ایـ», and the consonant «و» from the vowel «او», use the ▶┊◀ mark before them in the phone keyboard. ") +
            AppLang.t("برای تبدیل درست و دقیق، از دبیره لاتین استفاده کنید.", "For correct and precise conversion, use Latin script.")
    
    val BOTTOM_NOTE: String get() =
        AppLang.t("با لمس هر سطر، کاراکتر کپی می‌شود. ستون «کاراکتر» با فونت پیش‌فرض اپلیکیشن و ستون «نمایشگر» ", "Tapping any row copies the character. The “Character” column is shown with the app's default font and the “Display” column ") +
            AppLang.t("(کلیدی که باید بزنید) با فونت گوشی نمایش داده می‌شود.", "(the key you must press) is shown with the phone's font.")

    val PDF_FOOTER: String get() = AppLang.t("این فایل توسط اپلیکیشن دبیره ایرانی ساخته شده است.", "This file was made by the Iranian Script app.")

    val entries: List<IraniEntry> by lazy { build() }

    private const val EMPTY_NAME = "()"

    private fun build(): List<IraniEntry> {
        val e = ArrayList<IraniEntry>()
        var pending: String? = AppLang.t("حروف دبیره ایرانی", "Iranian script letters")

        fun add(key: String, latin: String, arabic: String, note: String, name: String, showKey: String? = null) {
            e.add(IraniEntry(key, latin, arabic, note, name, pending, showKey))
            pending = null
        }

        fun typed(type: String, expl: String): String = if (expl.isEmpty()) type else "$type – $expl"

        // مصوت
        fun v(key: String, latin: String, arabic: String, name: String = EMPTY_NAME, expl: String = "") =
            add(key, latin, arabic, typed(AppLang.t("مصوت", "Vowel"), expl), name)

        // صامت
        fun c(key: String, latin: String, arabic: String, name: String = EMPTY_NAME, expl: String = "") =
            add(key, latin, arabic, typed(AppLang.t("صامت", "Consonant"), expl), name)

        v("A", "a", "أ، اَ، َ", "آی")
        v("a", "ɑ, ɒ", "آ، ا", AppLang.t("دیفالت", "Default"))
        v("\u0131", "\u028C", "آ، ا", expl = AppLang.t("آ کوتاه", "Short ā"))
        c("B", "β", "ڤ")
        c("b", "b", "ب", "بیت")
        v("C", "ü", "و")
        c("c", "ʧ, č, ch, ç", "چ", "شی")
        c("\u0237", "\u02A6, t\u0361s", "چ", expl = AppLang.t("نوعی دیگر از حرف چ", "Another form of the letter چ"))
        c("D", "đ, ɖ, δ", "ڎ، ڌ", "دِئلیت", expl = AppLang.t("د خفیف ، دال زاگرسی", "Light d, Zagros d"))
        c("d", "d", "د", "دِد")
        v("E", "ey, ei", "اِی، ِی")
        c("e", "zh, ž", "ژ")
        v("F", "ɪ", "ای", expl = "ایـ کوتاه")
        c("f", "f", "ف")
        c("G", "ɟ, ĝ", "گ", expl = AppLang.t("گ پسین در واژه: گرم", "Back g as in the word: گرم (garm)"))
        c("g", "g", "گ", expl = AppLang.t("گ پیشین در واژه: گاری", "Front g as in the word: گاری (gari)"))
        c("H", "ħ, h", "ح")
        c("h", "h", "ه", "هاش")
        v("I", "e", "إ، ِ")
        v("i", "i", "ای، ی")
        v("J", "ai, ay", "أی، َی")
        c("j", "j, ĵ", "ج")
        c("\u1FD7", "d\u0361z, \u02A3", "ج", expl = AppLang.t("نوعی دیگر از حرف ج", "Another form of the letter ج"))
        c("K", "c, k, kʲ", "ک", expl = AppLang.t("ک پسین در واژه: کَرد", "Back k as in the word: کَرد (kard)"))
        c("k", "k", "ک", expl = AppLang.t("ک پیشین در واژه: کوروش", "Front k as in the word: کوروش (Kurosh)"))
        c("L", "lʲ, ɫ, ʎ, l", "ڵ")
        c("l", "l", "ل")
        v("M", "əw", "او")
        c("m", "m", "م")
        c("N", "ŋ", "نڳ، نگ", "آنڳتی")
        c("n", "n", "ن")
        v("O", "ö", "و، ُ")
        c("o", "sh, š", "ش")
        c("P", "', ’", "ئ، ء")
        c("p", "p", "پ")
        v("Q", "ɑ", "آء، اء")
        c("q", "gh, q", "ق")
        c("R", "r", "رّ")
        c("r", "r", "ر")
        c("S", "θ, th", "ث")
        c("s", "s", "س")
        c("T", "t", "ط")
        c("t", "t", "ت")
        v("U", "o", "اُ، ُ")
        v("u", "u", "او، و")
        c("V", "v", "و")
        c("v", "w", "و")
        v("W", "ə", "اِ، ِ")
        c("w", "gh, ğ", "غ")
        v("X", "ī", "ایئ، ایء، یئ")
        c("x", "kh, x", "خ")
        c("Y", "y", "ی")
        c("y", "y", "ی")
        c("Z", "đ, ð, dh", "ذ", expl = AppLang.t("ذ زاگرسی", "Zagros ذ"))
        c("z", "z", "ز")
        v("\u028B", "ū", "اوئ، اوء")
        c("#", "d", "ظ")
        c("\u028A", "z", "ض")
        c("&", "y\u02E0, \u00FF, \u0265", "ی", expl = AppLang.t("ی خفیف", "Light ی"))
        c("*", "\u2018, ʕ", "ع")
        v("@", "ā, aː", "اَ، َ", expl = AppLang.t("اَ / فاتحه کشیده", "Long a / long fatha"))
        v("\\", "ē, ê", "إئ، إء، ِئ")
        v("^", "ȫ", "اُئ، ُئ")
        
        // --- اضافه شدن کاراکترهای یونانی ν و ω ---
        v("ν", "aw", "اَو، َو", expl = "آو")
        v("ω", "ō, oː", "اُئ، ُئ", expl = AppLang.t("او کشیده", "Long او"))
        // -------------------------------------------

        // --- اضافه شدن کاراکترهای یونانی Ϊ و Κ ---
        v("Ϊ", "ə̄, əː", "اِ، ِ", expl = AppLang.t("واکهٔ اِ مرکزی کشیده", "Long central vowel e"))
        v("Κ", "ɪ̄, ɪː", "ای، ی", expl = AppLang.t("واکهٔ اِ پیشین کشیده", "Long front vowel e"))
        // -------------------------------------------

        // ----- حروف ویژهٔ دبیره ایرانی برای زبان‌شناسی -----
        // این چهار حرف معادلی در خط‌های دیگر ندارند و فقط در جدول می‌آیند؛ در هیچ تبدیلی به کار نمی‌روند
        // (فهرست‌شان در [LINGUISTIC_ONLY] است تا تبدیل معکوس هم از آن‌ها استفاده نکند).
        pending = AppLang.t("حروف ویژهٔ دبیره ایرانی (زبان‌شناسی؛ در تبدیل به کار نمی‌روند)", "Special Iranian-script letters (linguistics; not used in conversion)")
        c("\u029C", "(t)", "ت", expl = AppLang.t("ت ناخوانا، کاربرد در زبان‌شناسی", "Unreadable ت, used in linguistics"))
        c("\u0283", "(r)", "ر", expl = AppLang.t("ر ناخوانا، کاربرد در زبان‌شناسی", "Unreadable ر, used in linguistics"))
        c("\u044B", "(n)", "ن", expl = AppLang.t("ن ناخوانا، کاربرد در زبان‌شناسی", "Unreadable ن, used in linguistics"))
        c("\u0265", "nb", "نب", expl = AppLang.t("کاربرد در شناسی نب←مب : انبار", "Used in linguistics, nb→mb: anbar"))

        // ----- نشانه‌های ویژهٔ پارسی باستان (معادل دبیره ایرانیِ نشانه‌های هجایی) -----
        pending = AppLang.t("معادل نشانه‌های ویژهٔ پارسی باستان", "Equivalents of special Old Persian signs")
        fun op(key: String, latin: String, arabic: String, cp: Int) =
            add(key, latin, arabic, AppLang.t("هجا – معادل نشانهٔ پارسی باستان U+", "Syllable – equivalent of the Old Persian sign U+") + String.format(Locale.US, "%04X", cp) + " ($latin)", EMPTY_NAME)
        op("\u1FCA", "ku", "کُ", 0x103A4)
        op("\u1F6C", "gu", "گُ", 0x103A6)
        op("\u1F3E", "ji", "جِ", 0x103AA)
        op("\u026E", "tu", "تُ", 0x103AC)
        op("\u01BF", "di", "دِ", 0x103AE)
        op("\u04ED", "du", "دُ", 0x103AF)
        op("\u1F9D", "nu", "نُ", 0x103B5)
        op("\u0563", "mi", "مِ", 0x103B7)
        op("\u039E", "mu", "مُ", 0x103B8)
        op("\u1FB3", "vi", "وِ", 0x103BB)
        op("\u0438", "ru", "رُ", 0x103BD)
        op("\u1F88", "\u00E7", "—", 0x103C2)

        // ----- نشانه‌های ویژهٔ اوستایی -----
        pending = AppLang.t("معادل نشانه‌های ویژهٔ اوستایی", "Equivalents of special Avestan signs")
        fun av(key: String, latin: String, arabic: String, cp: Int, vowel: Boolean = false) =
            add(
                key, latin, arabic,
                typed(if (vowel) AppLang.t("مصوت", "Vowel") else AppLang.t("صامت", "Consonant"), AppLang.t("معادل نشانهٔ اوستایی U+", "Equivalent of the Avestan sign U+") + String.format(Locale.US, "%04X", cp) + " ($latin)"),
                EMPTY_NAME
            )
        av("\u0490", "\u00E5", "—", 0x10B02, vowel = true)
        av("\u0407", "\u0101\u030A", "—", 0x10B03, vowel = true)
        av("\u0548", "\u0105", "—", 0x10B04, vowel = true)
        av("\u056C", "\u0105\u0307", "—", 0x10B05, vowel = true)
        av("\u1F03", "x\u02B8", "—", 0x10B12)
        av("\u03E3", "x\u1D5B", "—", 0x10B13)
        av("\u01BD", "\u0121", "—", 0x10B15)
        av("\u04C6", "\u1E6F", "—", 0x10B1D)
        av("\u04F3", "\u014B\u02B8", "—", 0x10B23)
        av("\u1F9E", "\u014B\u1D5B", "—", 0x10B24)
        av("\u028D", "\u0144", "—", 0x10B26)
        av("\u0503", "\u1E47", "—", 0x10B27)
        av("\u056E", "m\u0328", "—", 0x10B29)
        av("\u057B", "\u1E8F", "—", 0x10B2A)
        av("\u1FE4", "\u0161\u0301", "—", 0x10B33)
        av("\u021D", "\u1E63\u030C", "—", 0x10B34)
        av("\u1FB2", "y", "ی", 0xFBCE)

        val faDigits = "۰۱۲۳۴۵۶۷۸۹"
        val arDigits = "٠١٢٣٤٥٦٧٨٩"
        fun digitArabic(d: Int): String = "${faDigits[d]}، ${arDigits[d]}"

        // اعداد رسمی
        pending = AppLang.t("اعداد رسمی در دبیره ایرانی", "Official numbers in the Iranian script")
        for (d in 0..9) {
            add(d.toString(), d.toString(), digitArabic(d), AppLang.t("عدد رسمی", "Official number"), EMPTY_NAME)
        }

        // اعداد در حالت خوش‌نویسی
        pending = AppLang.t("اعداد در حالت خوش‌نویسی", "Numbers in calligraphic style")
        val calli = listOf(
            "\u0559", "1", "\u0393", "\u0386", "\u1FDE", "5", "\u055E", "7", "8", "\u055C"
        )
        for (d in 0..9) {
            val k = calli[d]
            val code = "U+" + String.format(Locale.US, "%04X", k.codePointAt(0))
            add(k, d.toString(), digitArabic(d), AppLang.t("عدد خوش‌نویسی – $code", "Calligraphic number – $code"), EMPTY_NAME)
        }

        // اعداد دیجیتالی (هفت‌قطعه‌ای) U+2000 تا U+200A
        pending = AppLang.t("اعداد دیجیتالی (هفت‌قطعه‌ای / seven segments)", "Digital numbers (seven-segment)")
        for (d in 0..10) {
            val cp = 0x2000 + d
            val code = "U+" + String.format(Locale.US, "%04X", cp)
            val digit = if (d <= 9) d else 9
            val note = if (d <= 9) AppLang.t("عدد دیجیتالی (هفت‌قطعه‌ای) – $code", "Digital number (seven-segment) – $code")
            else AppLang.t("عدد ۹ غیررسمی (دیجیتالی) – $code", "Unofficial number 9 (digital) – $code")
            add(String(Character.toChars(cp)), digit.toString(), digitArabic(digit), note, EMPTY_NAME, showKey = code)
        }

        // دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک): حروف روی بلوک Georgian Supplement (U+2D00 تا U+2D27)
        pending = AppLang.t("دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک)", "Iranian script seven-segment digital (Sync)")
        for ((cp, latin, arabic) in IraniSync.TABLE) {
            val code = "U+" + String.format(Locale.US, "%04X", cp)
            add(
                String(Character.toChars(cp)), latin, arabic,
                AppLang.t("دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک) – $code", "Iranian script seven-segment digital (Sync) – $code"), EMPTY_NAME, showKey = code
            )
        }
        return e
    }

    /** همان جدول به شکل ردیف‌های عمومی برنامه (برای جست‌وجو، آزمون و تشخیص از عکس). */
    fun alphabetEntries(): List<AlphaEntry> = entries.map { en ->
        AlphaEntry(
            cp = en.key.codePointAt(0),
            latin = en.latin,
            persian = en.arabic,
            note = if (en.name == EMPTY_NAME) en.note else en.note + AppLang.t(" – نام: ", " – name: ") + en.name,
            section = en.section
        )
    }

    // ---------------------------------------------------------------------------------
    // معادل دبیره ایرانی برای حرف‌های دبیره‌های دیگر (ستون «دبیره ایرانی» در جدول آموزشی)
    // ---------------------------------------------------------------------------------

    /** کلید همهٔ کاراکترهایی که همین الان در جدول دبیره ایرانی هستند (خودکار از [entries] ساخته می‌شود). */
    private val validKeys: Set<String> by lazy { entries.map { it.key }.toSet() }

    /**
     * حروف مخصوص زبان‌شناسی که فقط در جدول دبیره ایرانی می‌آیند و در هیچ تبدیلی
     * (لاتین ← ایرانی، معکوس، دبیره‌های باستانی ← ایرانی) به کار نمی‌روند.
     */
    val LINGUISTIC_ONLY: Set<String> = setOf("\u029C", "\u0283", "\u044B", "\u0265")

    // ---------------------------------------------------------------------------------
    // معادل دبیره ایرانی برای نشانه‌های پارسی باستان و اوستایی (ستون «دبیره ایرانی» و تبدیل معکوس)
    //
    // هر نشانه دقیقاً یک کاراکتر دبیره ایرانی دارد (مثلاً 𐎲 ba ← b، 𐎭 da ← d، 𐎮 di ← ƿ، 𐎯 du ← ӭ).
    // نشانه‌هایی که اینجا نیستند از ستون «لاتین» جدول و قواعد [equivalentFor] ساخته می‌شوند.
    // توجه: این جدول‌ها فقط برای «نشانهٔ باستانی ← دبیره ایرانی» است؛ تبدیل لاتین ← پارسی باستان/اوستایی
    // در [ScriptConverter] دست‌نخورده مانده است.
    // ---------------------------------------------------------------------------------

    private val OLD_PERSIAN_TO_IRANI: Map<Int, String> = mapOf(
        // واکه‌های مستقل: ā/a ← a (آ)، i ← i، u ← u
        0x103A0 to "a", 0x103A1 to "i", 0x103A2 to "u",
        0x103A3 to "k", 0x103A4 to "\u1FCA",            // ka، ku
        0x103A5 to "g", 0x103A6 to "\u1F6C",            // ga، gu
        0x103A7 to "x", 0x103A8 to "c",                  // xa، ca
        0x103A9 to "j", 0x103AA to "\u1F3E",            // ja، ji
        0x103AB to "t", 0x103AC to "\u026E",            // ta، tu
        0x103AD to "d", 0x103AE to "\u01BF", 0x103AF to "\u04ED",   // da، di، du
        0x103B0 to "S",                                  // θa
        0x103B1 to "p", 0x103B2 to "b", 0x103B3 to "f",  // pa، ba، fa
        0x103B4 to "n", 0x103B5 to "\u1F9D",            // na، nu
        0x103B6 to "m", 0x103B7 to "\u0563", 0x103B8 to "\u039E",   // ma، mi، mu
        0x103B9 to "y",                                  // ya
        0x103BA to "V", 0x103BB to "\u1FB3",            // va، vi
        0x103BC to "r", 0x103BD to "\u0438",            // ra، ru
        0x103BE to "l", 0x103BF to "s", 0x103C0 to "z",  // la، sa، za
        0x103C1 to "o",                                  // ša
        0x103C2 to "\u1F88",                            // ça
        0x103C3 to "h",                                  // ha
        // گونه‌های دیگر برخی نشانه‌ها (کتیبه‌های خشایارشا و بیستون)
        0x1E85 to "a", 0x1EF2 to "a",                    // گونه‌های نشانهٔ a
        0x1E84 to "\u039E",                             // گونه‌ای از mu
        0x1EA0 to "y"                                    // y در بیستون
    )

    private val AVESTAN_TO_IRANI: Map<Int, String> = mapOf(
        0x10B01 to "a",                                  // ā ← آ
        0x10B02 to "\u0490", 0x10B03 to "\u0407",      // å، ā̊
        0x10B04 to "\u0548", 0x10B05 to "\u056C",      // ą، ą̇
        0x10B12 to "\u1F03", 0x10B13 to "\u03E3",      // xʸ، xᵛ
        0x10B15 to "\u01BD",                            // ġ
        0x10B1C to "Z",                                  // δ
        0x10B1D to "\u04C6",                            // ṯ
        0x10B23 to "\u04F3", 0x10B24 to "\u1F9E",      // ŋʸ، ŋᵛ
        0x10B26 to "\u028D", 0x10B27 to "\u0503",      // ń، ṇ
        0x10B29 to "\u056E",                            // m̨
        0x10B2A to "\u057B",                            // ẏ
        0x10B33 to "\u1FE4", 0x10B34 to "\u021D",      // š́، ṣ̌
        0xFBCE to "\u1FB2"                              // حرف نوین اوستایی برای y
    )

    /**
     * معادل دبیره ایرانیِ یک نشانهٔ باستانی (فقط پارسی باستان و اوستایی)، یا null اگر در جدول صریح نیست.
     * نتیجه همیشه یک کاراکتر است.
     */
    fun ancientEquivalent(script: AncientScript, glyph: String): String? {
        if (glyph.isEmpty() || glyph.codePointCount(0, glyph.length) != 1) return null
        val cp = glyph.codePointAt(0)
        return when (script) {
            AncientScript.OLD_PERSIAN -> OLD_PERSIAN_TO_IRANI[cp]
            AncientScript.AVESTAN -> AVESTAN_TO_IRANI[cp]
            else -> null
        }
    }

    /**
     * ستون «دبیره ایرانی» برای یک سطر جدول: اگر نشانه در جدول صریح بود همان، وگرنه از ستون لاتین.
     * در همهٔ این حالت‌ها ā برابر «آ» است (کاراکتر a دبیره ایرانی)، نه اَ کشیده.
     */
    fun equivalentForGlyph(script: AncientScript, glyph: String, latinCell: String): String =
        ancientEquivalent(script, glyph) ?: equivalentFor(latinCell)

    private val SPLIT_CELL = Regex("[\\s/،,;|]+")
    private val PAREN_PART = Regex("\\([^)]*\\)")

    /** ردیف‌های جدول ایرانی که ستون «لاتین»شان این نشانهٔ لاتین را دارد (اولین مورد). */
    private fun keyFromTable(token: String): String? {
        val t = token.lowercase(Locale.ROOT)
        for (en in entries) {
            val cells = en.latin.split(SPLIT_CELL).filter { it.isNotEmpty() }
            if (cells.any { it == token } ) return en.key
        }
        for (en in entries) {
            val cells = en.latin.split(SPLIT_CELL).filter { it.isNotEmpty() }
            if (cells.any { it.lowercase(Locale.ROOT) == t }) return en.key
        }
        return null
    }

    // ---------------------------------------------------------------------------------
    // حرف‌های تازه فقط برای تبدیل دقیق «لاتین ⇄ ایرانی» هستند.
    // برای دبیره‌های دیگر (جدول‌ها، ستون «دبیره ایرانی»، ترجمه، تبدیل به دبیره‌های باستانی)
    // همان حرفی به کار می‌رود که پیش از این برای ی، آ، ج و چ به کار می‌رفت.
    // ---------------------------------------------------------------------------------

    /** کاراکتر تازه ← کاراکتر معمولی هم‌ارز در دبیره ایرانی (& ← y ، ı ← a ، ῗ ← j ، ȷ ← c). */
    private val EXACT_TO_COMMON: Map<Char, Char> = mapOf(
        '&' to 'y', '\u0131' to 'a', '\u1FD7' to 'j', '\u0237' to 'c'
    )

    private fun toCommonKeys(keys: String): String {
        if (keys.none { it in EXACT_TO_COMMON }) return keys
        val sb = StringBuilder(keys.length)
        for (ch in keys) sb.append(EXACT_TO_COMMON[ch] ?: ch)
        return sb.toString()
    }

    /** نشانه‌های لاتینِ دقیق (yˠ ÿ ɥ ʌ d͡z ʣ t͡s ʦ) ← لاتین معمولی، برای کار با دبیره‌های دیگر. */
    private val PLAIN_LATIN: List<Pair<String, String>> = listOf(
        "d\u0361z" to "j", "d\u035Cz" to "j", "\u02A3" to "j",
        "t\u0361s" to "\u010D", "t\u035Cs" to "\u010D", "\u02A6" to "\u010D",
        "y\u02E0" to "y", "\u00FF" to "y", "\u0265" to "y",
        "\u028C" to "\u0101"
    )

    fun toPlainLatin(text: String): String {
        if (text.isEmpty()) return text
        var t = text
        for ((from, to) in PLAIN_LATIN) if (t.contains(from)) t = t.replace(from, to)
        return t
    }

    /**
     * معادل دبیره ایرانیِ یک سلول «لاتین» از جدول دبیره‌های دیگر (مثلاً "sh š" ← «o»).
     *
     * همهٔ چیز خودکار از دبیره ایرانی گرفته می‌شود و چیزی جداگانه نگه داشته نمی‌شود:
     *  1) هر نشانهٔ لاتین با همان قواعد [convert] تبدیل می‌شود؛
     *  2) اگر نتیجه کاراکتری باشد که در جدول [entries] نیست (مثلاً حرفی از جدول برداشته شده)
     *     دور ریخته می‌شود؛
     *  3) اگر قواعد تبدیل چیزی برای آن نداشتند ولی در ستون «لاتین» یک سطر جدول ایرانی آمده باشد
     *     (مثلاً حرف تازه‌ای که فقط در جدول اضافه شده)، همان سطر به کار می‌رود.
     * اگر معادلی نباشد «—» برمی‌گردد. مصوت‌های مرکب یک‌کاراکتری می‌مانند (مثلاً ai ← J).
     */
    fun equivalentFor(latinCell: String): String {
        val cleaned = latinCell.replace(PAREN_PART, " ")
        val found = LinkedHashSet<String>()
        for (rawToken in cleaned.split(SPLIT_CELL)) {
            if (rawToken.isEmpty() || rawToken == "—" || rawToken == "-") continue
            // حرف بزرگ در جدول دبیره‌های دیگر سبکی است، ولی در دبیره ایرانی حرف بزرگ نشانهٔ دیگری است؛ پس کوچک می‌شود
            val token = rawToken.lowercase(Locale.ROOT)
            val conv = try { convert(token, simplifyDiphthongs = false, ancientA = true) } catch (_: Exception) { "" }
            val convOk = conv.isNotEmpty() && run {
                var ok = true
                var idx = 0
                while (idx < conv.length) {
                    val cp = conv.codePointAt(idx)
                    if (String(Character.toChars(cp)) !in validKeys) { ok = false; break }
                    idx += Character.charCount(cp)
                }
                ok
            }
            if (convOk) {
                found.add(toCommonKeys(conv))
            } else {
                keyFromTable(token)?.let { found.add(toCommonKeys(it)) }
            }
        }
        return if (found.isEmpty()) "—" else found.joinToString(" ")
    }

    // ---------------------------------------------------------------------------------
    // تبدیل متن فارسی / لاتین به دبیره ایرانی
    // ---------------------------------------------------------------------------------

    private val LATIN_DIGRAPH: Map<String, String> = mapOf(
        "y\u02E0" to "&", // ی خفیف (yˠ)
        "sh" to "o", "ch" to "c", "zh" to "e", "kh" to "x", "gh" to "w",
        "th" to "S", "dh" to "Z",
        "ai" to "J", "ay" to "J", "ei" to "E", "ey" to "E",
        "aa" to "@", "a\u02D0" to "@",
        "k\u02B2" to "K", "l\u02B2" to "L",
        "\u0259w" to "M",
        "aw" to "ν", // اضافه شده برای تبدیل aw به ν
        "ə\u0304" to "Ϊ", "ə\u02D0" to "Ϊ",
        "ɪ\u0304" to "Κ", "ɪ\u02D0" to "Κ",
        // حرف‌های ویژهٔ اوستایی (ترکیب‌های دو نویسه‌ای)
        "x\u02B8" to "\u1F03", "x\u1D5B" to "\u03E3",            // xʸ، xᵛ
        "\u014B\u02B8" to "\u04F3", "\u014B\u1D5B" to "\u1F9E", // ŋʸ، ŋᵛ
        "m\u0328" to "\u056E",                                       // m̨
        "\u0161\u0301" to "\u1FE4", "\u1E63\u030C" to "\u021D", // š́، ṣ̌
        "\u0101\u030A" to "\u0407", "\u0105\u0307" to "\u056C"  // ā̊، ą̇
    )

    /**
     * ترکیب‌های سه‌نویسه‌ای با نشانهٔ پیوند (tie): d͡z ← ῗ (ج دیگر) و t͡s ← ȷ (چ دیگر).
     * نشانهٔ پیوند می‌تواند بالا (U+0361) یا پایین (U+035C) باشد.
     */
    private val LATIN_TRIGRAPH: Map<String, String> = mapOf(
        "d\u0361z" to "\u1FD7", "d\u035Cz" to "\u1FD7",
        "t\u0361s" to "\u0237", "t\u035Cs" to "\u0237"
    )

    private val LATIN_SINGLE: Map<Char, String> = mapOf(
        // حروف بزرگ لاتین (اضافه شده برای حفظ حساسیت به حروف بزرگ/کوچک)
        'A' to "A", 'B' to "B", 'C' to "C", 'D' to "D", 'E' to "E", 'F' to "F",
        'G' to "G", 'H' to "H", 'I' to "I", 'J' to "J", 'K' to "K", 'L' to "L",
        'M' to "M", 'N' to "N", 'O' to "O", 'P' to "P", 'Q' to "Q", 'R' to "R",
        'S' to "S", 'T' to "T", 'U' to "U", 'V' to "V", 'W' to "W", 'X' to "X",
        'Y' to "Y", 'Z' to "Z",

        // حروف کوچک لاتین
        'a' to "A", 'b' to "b", 'c' to "c", 'd' to "d", 'e' to "I", 'f' to "f",
        'g' to "g", 'h' to "h", 'i' to "i", 'j' to "j", 'k' to "k", 'l' to "l",
        'm' to "m", 'n' to "n", 'o' to "U", 'p' to "p", 'q' to "q", 'r' to "r",
        's' to "s", 't' to "t", 'u' to "u", 'v' to "V", 'w' to "v", 'x' to "x",
        'y' to "y", 'z' to "z",
        '\u0101' to "@", '\u0113' to "\\", '\u012B' to "X", '\u016B' to "\u028B", 
        '\u014D' to "ω", // اصلاح شد: ō به ω متصل شد
        '\u00EA' to "\\", '\u00F6' to "O", '\u00FC' to "C",
        // حرف‌های تازهٔ دبیره ایرانی (فقط در تبدیل دقیق لاتین ⇄ ایرانی)
        '\u00FF' to "&", '\u0265' to "&",            // ÿ، ɥ ← ی خفیف
        '\u028C' to "\u0131",                         // ʌ ← آ کوتاه
        '\u02A3' to "\u1FD7", '\u02A6' to "\u0237",  // ʣ ← ج دیگر، ʦ ← چ دیگر
        '\u0161' to "o", '\u017E' to "e", '\u010D' to "c", '\u00E7' to "c",
        '\u01F0' to "j", '\u0135' to "j",
        '\u03B8' to "S", '\u03B4' to "D", '\u00F0' to "Z", '\u0111' to "D", '\u0256' to "D",
        '\u03B3' to "w", '\u011F' to "w",
        '\u014B' to "N", '\u03B2' to "B",
        '\u0251' to "a", '\u0252' to "a", '\u0259' to "W", '\u026A' to "F",
        '\u0127' to "H", '\u1E25' to "H", '\u1E6D' to "T", '\u1E63' to "s",
        '\u0295' to "*", '\u02BF' to "*", '\u2018' to "*",
        '\u02BE' to "P", '\'' to "P", '\u2019' to "P",
        '\u025F' to "G", '\u011D' to "G",
        '\u02A7' to "c", '\u026B' to "L", '\u028E' to "L",
        // حرف‌های ویژهٔ اوستایی
        '\u00E5' to "\u0490", '\u0105' to "\u0548",               // å، ą
        '\u1E6F' to "\u04C6", '\u0121' to "\u01BD",               // ṯ، ġ
        '\u0144' to "\u028D", '\u1E47' to "\u0503", '\u1E8F' to "\u057B"  // ń، ṇ، ẏ
    )

    private val PERSIAN_TO_KEY: Map<Char, String> = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "S", 'ج' to "j", 'چ' to "c",
        'ح' to "H", 'خ' to "x", 'د' to "d", 'ذ' to "Z", 'ر' to "r", 'ز' to "z",
        'ژ' to "e", 'س' to "s", 'ش' to "o", 'ص' to "s", 'ض' to "\u028A", 'ط' to "T",
        'ظ' to "#", 'ع' to "*", 'غ' to "w", 'ف' to "f", 'ق' to "q", 'ک' to "k",
        'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ه' to "h",
        '\u06A4' to "B", '\u06B5' to "L", '\u068E' to "D", '\u068C' to "D", '\u06B3' to "g"
    )

    private fun isPersianChar(c: Char): Boolean =
        c in '\u0621'..'\u0655' || c == '\u0670' ||
            c == '\u067E' || c == '\u0686' || c == '\u0698' || c == '\u06A9' || c == '\u06AF' ||
            c == '\u06CC' || c == '\u06C0' || c == '\u06D5' || c == '\u06A4' || c == '\u06B5' ||
            c == '\u068C' || c == '\u068E' || c == '\u06B3' || c == '\u06C1' || c == '\u06BE'

    private fun isLatinChar(c: Char): Boolean =
        c.isLetter() && !isPersianChar(c) && c.code !in 0x0600..0x06FF && c.code !in 0x0750..0x077F

    /** نشانه‌هایی که درون یک واژهٔ لاتین می‌آیند (آپاستروف، نشانهٔ بلندی، نشانه‌های ترکیبی). */
    private fun isLatinInner(c: Char): Boolean =
        c == '\'' || c == '\u2019' || c == '\u2018' ||
            Character.getType(c) == Character.NON_SPACING_MARK.toInt()

    /**
     * مصوت‌های مرکبی که در دبیره ایرانی یک کاراکتر دارند: E (ei/ey)، J (ai/ay)، M (əw)، ν (aw).
     * این مجموعه مبنای گزینهٔ «ساده‌سازی مصوت‌های مرکب» است. اگر مصوت مرکب تازه‌ای به
     * [LATIN_DIGRAPH] اضافه شود، فقط کافی است کلیدش اینجا هم بیاید.
     */
    private val COMPOUND_VOWEL_KEYS: Set<String> = setOf("E", "J", "M", "ν")

    /**
     * [simplifyDiphthongs] = true: مصوت‌های مرکب با همان حالتی که نوشته شده‌اند (دو کاراکتر جدا) می‌آیند؛
     * مثلاً ei / ey ← «e» + «i» / «e» + «y».
     * [simplifyDiphthongs] = false: هر مصوت مرکب به کاراکتر یگانهٔ خودش می‌رود؛ مثلاً ei / ey ← E.
     *
     * [ancientA]: فقط برای ستون «دبیره ایرانی» جدول دبیره‌های دیگر. اگر true باشد ā (و aa و aː) برابر «آ» یعنی
     * کاراکتر a دبیره ایرانی است. در تبدیل عادی لاتین ← ایرانی (false) ā همان اَ کشیدهٔ «@» می‌ماند.
     */
    fun convert(text: String, simplifyDiphthongs: Boolean = false, ancientA: Boolean = false): String {
        if (text.isEmpty()) return ""
        val s = Normalizer.normalize(text, Normalizer.Form.NFC)
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                isPersianChar(ch) -> {
                    var j = i
                    while (j < s.length && isPersianChar(s[j])) j++
                    out.append(persianWord(s.substring(i, j), simplifyDiphthongs))
                    i = j
                }
                isLatinChar(ch) -> {
                    var j = i
                    while (j < s.length && (isLatinChar(s[j]) || (j > i && isLatinInner(s[j])))) j++
                    // آپاستروف پایان واژه جزو واژه نیست
                    while (j > i + 1 && (s[j - 1] == '\'' || s[j - 1] == '\u2019' || s[j - 1] == '\u2018')) j--
                    out.append(latinWord(s.substring(i, j), simplifyDiphthongs, ancientA))
                    i = j
                }
                else -> {
                    out.append(otherChar(ch))
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun otherChar(c: Char): String = when (c) {
        in '\u06F0'..'\u06F9' -> (c - '\u06F0').toString()
        in '\u0660'..'\u0669' -> (c - '\u0660').toString()
        '\u060C' -> ","
        '\u061F' -> "?"
        '\u061B' -> ";"
        '\u066A' -> "%"
        else -> c.toString()
    }

    private fun latinWord(raw: String, simplifyDiphthongs: Boolean = false, ancientA: Boolean = false): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            // ترکیب‌های سه‌نویسه‌ای (d͡z، t͡s)
            if (!ancientA && i + 2 < raw.length) {
                val tri = raw.substring(i, i + 3).lowercase(Locale.ROOT)
                val tk = LATIN_TRIGRAPH[tri]
                if (tk != null) {
                    sb.append(tk)
                    i += 3
                    continue
                }
            }
            if (i + 1 < raw.length) {
                // بررسی ترکیب‌های دو حرفی بدون حساسیت به بزرگی/کوچکی
                val pair = raw.substring(i, i + 2).lowercase(Locale.ROOT)
                // در دبیره‌های باستانی ā (aa، aː) همان «آ» است
                if (ancientA && (pair == "aa" || pair == "a\u02D0")) {
                    sb.append("a")
                    i += 2
                    continue
                }
                val k = LATIN_DIGRAPH[pair]
                // با «ساده‌سازی مصوت‌های مرکب» ترکیب‌هایی مثل ei/ai/aw به کاراکتر یگانه نمی‌روند
                if (k != null && !(simplifyDiphthongs && k in COMPOUND_VOWEL_KEYS)) {
                    sb.append(k)
                    i += 2
                    continue
                }
            }
            val ch = raw[i]
            if (ancientA && ch == '\u0101') {      // ā ← آ
                sb.append("a")
                i++
                continue
            }
            // بررسی تک حروف با حفظ حساسیت به بزرگی/کوچکی
            sb.append(LATIN_SINGLE[ch] ?: ch.toString())
            i++
        }
        return sb.toString()
    }

    private fun normalizePersian(w: String): String {
        val sb = StringBuilder(w.length)
        for (ch in w) {
            sb.append(
                when (ch) {
                    '\u064A', '\u0649' -> '\u06CC'   // ي ى ← ی
                    '\u0643' -> '\u06A9'             // ك ← ک
                    '\u0629', '\u06C0', '\u06D5', '\u06C1', '\u06BE' -> '\u0647' // ة ۀ ە ہ ھ ← ه
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun isMark(c: Char): Boolean = c in '\u064B'..'\u0655' || c == '\u0670' || c == '\u0640'

    private fun isVowelLetter(c: Char?): Boolean =
        c == 'ا' || c == 'آ' || c == 'و' || c == 'ی'

    /**
     * واژهٔ فارسی/عربی ← دبیره ایرانی.
     * اعراب (َ ِ ُ) اگر نوشته شده باشد تبدیل می‌شود؛ ا+ی در آغاز واژه ← i و ا+و در آغاز واژه ← u.
     * «و» در آغاز واژه یا پس از واکه همخوان (V) و در غیر این صورت واکه (u)؛
     * «ی» در آغاز واژه یا کنار واکه همخوان (y) و در غیر این صورت واکه (i). نتیجه تقریبی است.
     */
    private fun persianWord(raw: String, simplifyDiphthongs: Boolean = false): String {
        val w = normalizePersian(raw)
        val n = w.length
        val sb = StringBuilder()
        var lastKey = ""
        var i = 0

        fun prevLetter(idx: Int): Char? {
            var k = idx - 1
            while (k >= 0 && isMark(w[k])) k--
            return if (k >= 0) w[k] else null
        }

        fun nextLetter(idx: Int): Char? {
            var k = idx + 1
            while (k < n && isMark(w[k])) k++
            return if (k < n) w[k] else null
        }

        fun emit(k: String) {
            sb.append(k)
            lastKey = k
        }

        while (i < n) {
            // --- اولویت دادن به ترکیب‌های «ایـ» و «یـ» برای مصوت i ---
            if (i + 2 < n && w[i] == 'ا' && w[i + 1] == 'ی' && w[i + 2] == '\u0640') {
                emit("i")
                i += 3
                continue
            }
            if (i + 1 < n && w[i] == 'ی' && w[i + 1] == '\u0640') {
                emit("i")
                i += 2
                continue
            }
            // -----------------------------------------------------------
            
            // --- اولویت دادن به ترکیب‌های «اَو» و «َو» برای ν ---
            // (با ساده‌سازی مصوت‌های مرکب: به‌جای ν، «a» کوتاه + «و» همخوان نوشته می‌شود)
            if (i + 2 < n && w[i] == 'ا' && w[i + 1] == '\u064E' && w[i + 2] == 'و') {
                if (simplifyDiphthongs) { emit("A"); emit("V") } else emit("ν")
                i += 3
                continue
            }
            if (i + 1 < n && w[i] == '\u064E' && w[i + 1] == 'و') {
                if (simplifyDiphthongs) { emit("A"); emit("V") } else emit("ν")
                i += 2
                continue
            }
            // -----------------------------------------------------------

            // --- اولویت دادن به ترکیب‌های «اُئ» و «ُئ» برای ω ---
            if (i + 2 < n && w[i] == 'ا' && w[i + 1] == '\u064F' && w[i + 2] == 'ئ') {
                emit("ω")
                i += 3
                continue
            }
            if (i + 1 < n && w[i] == '\u064F' && w[i + 1] == 'ئ') {
                emit("ω")
                i += 2
                continue
            }
            // -----------------------------------------------------------

            val c = w[i]
            when (c) {
                'ا' -> {
                    val nx = if (i + 1 < n) w[i + 1] else null
                    if (i == 0 && nx == 'ی') {
                        emit("i")
                        i++
                    } else if (i == 0 && nx == 'و') {
                        emit("u")
                        i++
                    } else {
                        emit("a")
                    }
                }
                'آ' -> emit("a")
                'أ' -> emit("A")
                'إ' -> emit("I")
                'ء', 'ئ', 'ؤ' -> emit("P")
                'ی' -> {
                    val pv = prevLetter(i)
                    val nx = nextLetter(i)
                    val consonantYe = pv == null ||
                        (pv != null && isVowelLetter(pv) && pv != 'ی') ||
                        (nx != null && isVowelLetter(nx) && nx != 'ی')
                    emit(if (consonantYe) "y" else "i")
                }
                'و' -> {
                    val pv = prevLetter(i)
                    val consonantWaw = pv == null || isVowelLetter(pv)
                    emit(if (consonantWaw) "V" else "u")
                }
                '\u064E' -> emit("A")            // فتحه
                '\u0650' -> emit("I")            // کسره
                '\u064F' -> emit("U")            // ضمه
                '\u064B' -> { emit("A"); emit("n") }   // تنوین فتح
                '\u064D' -> { emit("I"); emit("n") }   // تنوین کسر
                '\u064C' -> { emit("U"); emit("n") }   // تنوین ضم
                '\u0651' -> {                    // تشدید: همخوان پیشین دوباره
                    if (lastKey == "r" && sb.isNotEmpty() && sb[sb.length - 1] == 'r') {
                        sb.setLength(sb.length - 1)
                        emit("R")
                    } else if (lastKey.isNotEmpty()) {
                        sb.append(lastKey)
                    }
                }
                '\u0670' -> emit("@")            // الف خنجری
                '\u0652', '\u0640' -> { /* سکون و کشیده: نادیده */ }
                else -> {
                    val k = PERSIAN_TO_KEY[c]
                    if (k != null) emit(k) else if (!isMark(c)) emit(c.toString())
                }
            }
            i++
        }
        return sb.toString()
    }
}
