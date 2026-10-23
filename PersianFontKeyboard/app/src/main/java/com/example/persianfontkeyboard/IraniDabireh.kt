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

    const val HISTORY =
        "این دبیره برای زبان‌های ایرانی ساخته و پرداخته شده است. " +
            "این دبیره از چپ به راست نوشته می‌شود، منفصل و فاقد قانون و مقررات است. " +
            "این دبیره همانند هام دبیره یا پهلوی کتابی فاقد یونیکد جهانی است و هنگام کپی به خارج از برنامه " +
            "که فونت پیش‌فرض اپلیکیشن در آن نصب نیست، کاراکترهای دبیره ایرانی نمایش داده نمی‌شود." +
            "برای متمایز کردن حرف «ی» از حرف «ایـ» و همچنین حرف «و» (صامت) از «او» (مصوت)، قبل از آن‌ها از علامت ▶┊◀ در کیبورد گوشی استفاده کنید. " +
            "برای تبدیل درست و دقیق، از دبیره لاتین استفاده کنید."
    
    const val BOTTOM_NOTE =
        "با لمس هر سطر، کاراکتر کپی می‌شود. ستون «کاراکتر» با فونت پیش‌فرض اپلیکیشن و ستون «نمایشگر» " +
            "(کلیدی که باید بزنید) با فونت گوشی نمایش داده می‌شود."

    const val PDF_FOOTER = "این فایل توسط اپلیکیشن دبیره ایرانی ساخته شده است."

    val entries: List<IraniEntry> by lazy { build() }

    private const val EMPTY_NAME = "()"

    private fun build(): List<IraniEntry> {
        val e = ArrayList<IraniEntry>()
        var pending: String? = "حروف دبیره ایرانی"

        fun add(key: String, latin: String, arabic: String, note: String, name: String, showKey: String? = null) {
            e.add(IraniEntry(key, latin, arabic, note, name, pending, showKey))
            pending = null
        }

        fun typed(type: String, expl: String): String = if (expl.isEmpty()) type else "$type – $expl"

        // مصوت
        fun v(key: String, latin: String, arabic: String, name: String = EMPTY_NAME, expl: String = "") =
            add(key, latin, arabic, typed("مصوت", expl), name)

        // صامت
        fun c(key: String, latin: String, arabic: String, name: String = EMPTY_NAME, expl: String = "") =
            add(key, latin, arabic, typed("صامت", expl), name)

        v("A", "a", "أ، اَ، َ", "آی")
        v("a", "ɑ, ɒ", "آ، ا", "دیفالت")
        c("B", "β", "ڤ")
        c("b", "b", "ب", "بیت")
        v("C", "ü", "و")
        c("c", "ʧ, č, ch, ç", "چ", "شی")
        c("D", "đ, ɖ, δ", "ڎ، ڌ", "دِئلیت")
        c("d", "d", "د", "دِد")
        v("E", "ey, ei", "اِی، ِی")
        c("e", "zh, ž", "ژ")
        v("F", "ɪ", "ای", expl = "ایـ کوتاه")
        c("f", "f", "ف")
        c("G", "ɟ, ĝ", "گ", expl = "گ پسین در واژه: گرم")
        c("g", "g", "گ", expl = "گ پیشین در واژه: گاری")
        c("H", "ħ, h", "ح")
        c("h", "h", "ه", "هاش")
        v("I", "e", "إ، ِ")
        v("i", "i", "ای، ی")
        v("J", "ai, ay", "أی، َی")
        c("j", "j, ĵ", "ج")
        c("K", "c, k, kʲ", "ک", expl = "ک پسین در واژه: کوروش")
        c("k", "k", "ک", expl = "ک پیشین در واژه: کتاب")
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
        c("Z", "đ, ð, dh", "ذ")
        c("z", "z", "ز")
        v("\u028B", "ū", "اوئ، اوء")
        c("#", "d", "ظ")
        c("\$", "z", "ض")
        c("&", "y", "ی")
        c("*", "\u2018, ʕ", "ع")
        v("@", "ā, aː", "اَ، َ")
        v("\\", "ē, ê", "إئ، إء، ِئ")
        v("^", "ȫ", "اُئ، ُئ")
        
        // --- اضافه شدن کاراکترهای یونانی ν و ω ---
        v("ν", "aw", "اَو، َو", expl = "آو")
        v("ω", "ō, oː", "اُئ، ُئ", expl = "او کشیده")
        // -------------------------------------------

        // --- اضافه شدن کاراکترهای یونانی Ϊ و Κ ---
        v("Ϊ", "ə̄, əː", "اِ، ِ", expl = "واکهٔ اِ مرکزی کشیده")
        v("Κ", "ɪ̄, ɪː", "ای، ی", expl = "واکهٔ اِ پیشین کشیده")
        // -------------------------------------------

        val faDigits = "۰۱۲۳۴۵۶۷۸۹"
        val arDigits = "٠١٢٣٤٥٦٧٨٩"
        fun digitArabic(d: Int): String = "${faDigits[d]}، ${arDigits[d]}"

        // اعداد رسمی
        pending = "اعداد رسمی در دبیره ایرانی"
        for (d in 0..9) {
            add(d.toString(), d.toString(), digitArabic(d), "عدد رسمی", EMPTY_NAME)
        }

        // اعداد در حالت خوش‌نویسی
        pending = "اعداد در حالت خوش‌نویسی"
        val calli = listOf(
            "\u0559", "1", "\u0393", "\u0386", "\u1FDE", "5", "\u055E", "7", "8", "\u055C"
        )
        for (d in 0..9) {
            val k = calli[d]
            val code = "U+" + String.format(Locale.US, "%04X", k.codePointAt(0))
            add(k, d.toString(), digitArabic(d), "عدد خوش‌نویسی – $code", EMPTY_NAME)
        }

        // اعداد دیجیتالی (هفت‌قطعه‌ای) U+2000 تا U+200A
        pending = "اعداد دیجیتالی (هفت‌قطعه‌ای / seven segments)"
        for (d in 0..10) {
            val cp = 0x2000 + d
            val code = "U+" + String.format(Locale.US, "%04X", cp)
            val digit = if (d <= 9) d else 9
            val note = if (d <= 9) "عدد دیجیتالی (هفت‌قطعه‌ای) – $code"
            else "عدد ۹ غیررسمی (دیجیتالی) – $code"
            add(String(Character.toChars(cp)), digit.toString(), digitArabic(digit), note, EMPTY_NAME, showKey = code)
        }

        // دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک): حروف روی بلوک Georgian Supplement (U+2D00 تا U+2D27)
        pending = "دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک)"
        for ((cp, latin, arabic) in IraniSync.TABLE) {
            val code = "U+" + String.format(Locale.US, "%04X", cp)
            add(
                String(Character.toChars(cp)), latin, arabic,
                "دیجیتالی هفت‌قطعه‌ای دبیره ایرانی (سینک) – $code", EMPTY_NAME, showKey = code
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
            note = if (en.name == EMPTY_NAME) en.note else en.note + " – نام: " + en.name,
            section = en.section
        )
    }

    // ---------------------------------------------------------------------------------
    // معادل دبیره ایرانی برای حرف‌های دبیره‌های دیگر (ستون «دبیره ایرانی» در جدول آموزشی)
    // ---------------------------------------------------------------------------------

    /** کلید همهٔ کاراکترهایی که همین الان در جدول دبیره ایرانی هستند (خودکار از [entries] ساخته می‌شود). */
    private val validKeys: Set<String> by lazy { entries.map { it.key }.toSet() }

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
            val conv = try { convert(token, simplifyDiphthongs = false) } catch (_: Exception) { "" }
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
                found.add(conv)
            } else {
                keyFromTable(token)?.let { found.add(it) }
            }
        }
        return if (found.isEmpty()) "—" else found.joinToString(" ")
    }

    // ---------------------------------------------------------------------------------
    // تبدیل متن فارسی / لاتین به دبیره ایرانی
    // ---------------------------------------------------------------------------------

    private val LATIN_DIGRAPH: Map<String, String> = mapOf(
        "sh" to "o", "ch" to "c", "zh" to "e", "kh" to "x", "gh" to "w",
        "th" to "S", "dh" to "Z",
        "ai" to "J", "ay" to "J", "ei" to "E", "ey" to "E",
        "aa" to "@", "a\u02D0" to "@",
        "k\u02B2" to "K", "l\u02B2" to "L",
        "\u0259w" to "M",
        "aw" to "ν", // اضافه شده برای تبدیل aw به ν
        "ə\u0304" to "Ϊ", "ə\u02D0" to "Ϊ",
        "ɪ\u0304" to "Κ", "ɪ\u02D0" to "Κ"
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
        '\u02A7' to "c", '\u026B' to "L", '\u028E' to "L"
    )

    private val PERSIAN_TO_KEY: Map<Char, String> = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "S", 'ج' to "j", 'چ' to "c",
        'ح' to "H", 'خ' to "x", 'د' to "d", 'ذ' to "Z", 'ر' to "r", 'ز' to "z",
        'ژ' to "e", 'س' to "s", 'ش' to "o", 'ص' to "s", 'ض' to "\$", 'ط' to "T",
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
     */
    fun convert(text: String, simplifyDiphthongs: Boolean = false): String {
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
                    out.append(latinWord(s.substring(i, j), simplifyDiphthongs))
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

    private fun latinWord(raw: String, simplifyDiphthongs: Boolean = false): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            if (i + 1 < raw.length) {
                // بررسی ترکیب‌های دو حرفی بدون حساسیت به بزرگی/کوچکی
                val k = LATIN_DIGRAPH[raw.substring(i, i + 2).lowercase(Locale.ROOT)]
                // با «ساده‌سازی مصوت‌های مرکب» ترکیب‌هایی مثل ei/ai/aw به کاراکتر یگانه نمی‌روند
                if (k != null && !(simplifyDiphthongs && k in COMPOUND_VOWEL_KEYS)) {
                    sb.append(k)
                    i += 2
                    continue
                }
            }
            val ch = raw[i]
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
