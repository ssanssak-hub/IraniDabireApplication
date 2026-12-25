package com.example.persianfontkeyboard.wordgame.learn

import java.text.Normalizer

/**
 * یک اژم (حرف) از جدول ۳۶ حرفیِ pdf کتابخانه («گام نخستین»).
 * [key] همان کلیدی است که کاربر می‌زند و با فونت پیش‌فرض اپلیکیشن به شکل دبیره ایرانی دیده می‌شود.
 * [arabic] شکل‌های فارسی-عربی (نخستین شکل نمایش داده می‌شود)، [latin] واج‌نویسی لاتین.
 */
data class DLetter(
    val num: Int,
    val key: String,
    val latin: String,
    val arabic: List<String>,
    val name: String
) {
    val shownArabic: String get() = arabic.first()
}

/**
 * هستهٔ سامانهٔ تبدیل خط به خطِ دبیره ایرانی ⇄ لاتین ⇄ فارسی-عربی.
 * فقط از ۳۶ حرف جدول استفاده می‌کند و هیچ وابستگی به اندروید ندارد (قابل آزمون است).
 */
object DabirehCore {

    // ------------------------------------------------------------------ جدول ۳۶ حرف (ترتیب pdf)
    val letters: List<DLetter> = listOf(
        DLetter(1, "a", "ā", listOf("ا", "آ"), "ɑi"),
        DLetter(2, "b", "b", listOf("ب"), "bit"),
        DLetter(3, "f", "f", listOf("ف"), "fɑi"),
        DLetter(4, "e", "ž", listOf("ژ"), "id"),
        DLetter(5, "s", "s", listOf("س"), "sis"),
        DLetter(6, "k", "k", listOf("ک"), "kɑ"),
        DLetter(7, "x", "x", listOf("خ"), "kei"),
        DLetter(8, "t", "t", listOf("ت"), "ted"),
        DLetter(9, "h", "h", listOf("ه"), "hɑš"),
        DLetter(10, "d", "d", listOf("د"), "ded"),
        DLetter(11, "g", "g", listOf("گ"), "eč"),
        DLetter(12, "o", "š", listOf("ش"), "šet"),
        DLetter(13, "q", "q", listOf("ق"), "cep"),
        DLetter(14, "w", "ğ", listOf("غ"), "ɟim"),
        DLetter(15, "z", "z", listOf("ز"), "izi"),
        DLetter(16, "n", "n", listOf("ن"), "now"),
        DLetter(17, "r", "r", listOf("ر"), "eir"),
        DLetter(18, "m", "m", listOf("م"), "ɑm"),
        DLetter(19, "v", "w", listOf("و"), "rond"),
        DLetter(20, "j", "j", listOf("ج"), "get"),
        DLetter(21, "u", "u", listOf("او"), "rul"),
        DLetter(22, "V", "v", listOf("و"), "wov"),
        DLetter(23, "i", "i", listOf("ایـ", "ای"), "yu"),
        DLetter(24, "l", "l", listOf("ل"), "lel"),
        DLetter(25, "y", "y", listOf("ی"), "ei"),
        DLetter(26, "c", "č", listOf("چ"), "ši"),
        DLetter(27, "p", "p", listOf("پ"), "ɑf"),
        DLetter(28, "Z", "ð", listOf("ذ"), "m(t)od"),
        DLetter(29, "P", "’", listOf("ء"), "cēlil"),
        DLetter(30, "K", "c", listOf("ک"), "cyu"),
        DLetter(31, "G", "ɟ", listOf("گ"), "ij"),
        DLetter(32, "A", "a", listOf("اَ", "أ"), "difɑlt"),
        DLetter(33, "I", "e", listOf("اِ"), "wɑi"),
        DLetter(34, "U", "o", listOf("اُ"), "rōle"),
        DLetter(35, "E", "ey", listOf("اِی"), "nyu"),
        DLetter(36, "^", "ow", listOf("اُو"), "ova")
    )

    val allKeys: Set<String> = letters.map { it.key }.toSet()
    val vowelKeys: Set<Char> = setOf('a', 'A', 'I', 'U', 'u', 'i', 'E', '^')

    /** حرف‌های ۳۵ و ۳۶ که در دبیره ایرانی (دوبلهٔ همگانی) به کار نمی‌روند. */
    val unusedNums = setOf(35, 36)

    fun byKey(k: String): DLetter? = letters.firstOrNull { it.key == k }
    fun byNum(n: Int): DLetter = letters.first { it.num == n }

    // ------------------------------------------------------------------ نرمال‌سازی
    private const val APOS = '\u2019'

    /**
     * تبدیل‌های خودکار لاتین: sh→š ch→č ai→ay ei→ey gh→ğ kh→x zh→ž (و dh→ð، aa→ā).
     * بزرگی/کوچکیِ بقیهٔ متن دست‌نخورده می‌ماند.
     */
    fun normalizeLatin(s: String): String {
        var t = Normalizer.normalize(s, Normalizer.Form.NFC)
        t = t.replace('\u2018', APOS).replace('\'', APOS).replace('\u02BE', APOS).replace('\u02BF', APOS).replace('`', APOS)
        val pairs = listOf(
            "sh" to "š", "ch" to "č", "ai" to "ay", "ei" to "ey", "gh" to "ğ",
            "kh" to "x", "zh" to "ž", "dh" to "ð", "aa" to "ā"
        )
        for ((from, to) in pairs) {
            t = t.replace(Regex(from, RegexOption.IGNORE_CASE), to)
        }
        return t.replace('â', 'ā').replace('ĝ', 'ɟ').replace('Â', 'ā')
    }

    private val harakat = Regex("[\u064B-\u0652\u0670\u0640\u200C\u200D]")

    /** ص ث←س ، ع←ء ، ظ ض←ز ، ح←ه (و ط←ت) و یکسان‌سازی ي ك. */
    fun normalizePersian(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in Normalizer.normalize(s, Normalizer.Form.NFC)) {
            sb.append(
                when (ch) {
                    'ص', 'ث' -> 'س'
                    'ع', 'ؤ', 'ئ' -> 'ء'
                    'ظ', 'ض' -> 'ز'
                    'ح' -> 'ه'
                    'ط' -> 'ت'
                    'ي', 'ى' -> 'ی'
                    'ك' -> 'ک'
                    'ة', 'ۀ', 'ە' -> 'ه'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    fun stripMarks(s: String): String = harakat.replace(s, "")

    // ------------------------------------------------------------------ قاعدهٔ k,g / c,ɟ (لاتین)
    private val frontGroup = setOf('k', 'g')
    private val backGroup = setOf('c', 'ɟ')

    /**
     * k و g بعدشان فقط u، o، ow، ā؛ c و ɟ بعدشان فقط u، e، a، ey، i.
     * اگر پس از k/g یکی از a e i آمد ← c/ɟ؛ اگر پس از c/ɟ یکی از o ā آمد ← k/g. (پس از u تغییری نمی‌کند.)
     * فقط وقتی کاربر اجازه داده باشد به کار برده شود.
     */
    fun fixBackFrontLatin(s: String): String {
        val a = s.toCharArray()
        for (i in 0 until a.size - 1) {
            val ch = a[i]
            val low = ch.lowercaseChar()
            val nx = a[i + 1].lowercaseChar()
            if (low in frontGroup && nx in setOf('a', 'e', 'i')) {
                a[i] = if (low == 'k') 'c' else 'ɟ'
            } else if (low in backGroup && nx in setOf('o', 'ā')) {
                a[i] = if (low == 'c') 'k' else 'g'
            }
        }
        return String(a)
    }

    // ------------------------------------------------------------------ لاتین ← کلید دبیره
    private val latinToKey: Map<Char, String> = mapOf(
        'ā' to "a", 'a' to "A", 'e' to "I", 'o' to "U", 'u' to "u", 'i' to "i",
        'š' to "o", 'ž' to "e", 'č' to "c", 'ğ' to "w", 'x' to "x",
        'w' to "v", 'v' to "V", 'ɟ' to "G", 'c' to "K", 'ð' to "Z", APOS to "P",
        'b' to "b", 'f' to "f", 's' to "s", 'k' to "k", 'g' to "g", 'q' to "q", 't' to "t",
        'h' to "h", 'd' to "d", 'z' to "z", 'n' to "n", 'r' to "r", 'm' to "m", 'j' to "j",
        'y' to "y", 'l' to "l", 'p' to "p"
    )

    /**
     * لاتین (واج‌نویسی) ← دبیره ایرانی.
     * [simple] = true: ey ← «Iy» و ow ← «Uv» (ویرهٔ دوم)؛ false: حرف‌های ۳۵ و ۳۶ (E و ^).
     * «-e» و «-ye» در پایان واژه ← P (کسره نقش‌نمای اضافه).
     * توجه: «av» (a + v) ← «AV»؛ و برعکس AV ← av و ← اَو (فارسی-عربی).
     */
    fun latinToKeys(latin: String, simple: Boolean = true): String {
        val s = normalizeLatin(latin)
            .replace(Regex("-y?e(?=\\s|$)", RegexOption.IGNORE_CASE), "’")
            .replace(Regex("(?<=\\s)o(?=\\s)"), "’") // «o» تنها میان دو واژه = واو عطف
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val low = ch.lowercaseChar()
            if (low == 'e' && i + 1 < s.length && s[i + 1].lowercaseChar() == 'y') {
                out.append(if (simple) "Iy" else "E"); i += 2; continue
            }
            if (low == 'o' && i + 1 < s.length && s[i + 1].lowercaseChar() == 'w') {
                out.append(if (simple) "Uv" else "^"); i += 2; continue
            }
            out.append(latinToKey[low] ?: ch.toString())
            i++
        }
        return out.toString()
    }

    // ------------------------------------------------------------------ کلید دبیره ← لاتین
    private val keyToLatin: Map<Char, String> = letters.filter { it.key.length == 1 }.associate { it.key[0] to it.latin }

    private fun isKeyVowel(c: Char?) = c != null && c in vowelKeys

    /** دبیره ایرانی ← لاتین. P پایانی ← کسرهٔ اضافه (-e / -ye)، P تنها ← o (واو عطف)، P میانی ← ’. */
    fun keysToLatin(keys: String, ezafe: Boolean = false): String {
        val sb = StringBuilder()
        var i = 0
        while (i < keys.length) {
            if (keys[i].isWhitespace()) { sb.append(keys[i]); i++; continue }
            var j = i
            while (j < keys.length && !keys[j].isWhitespace()) j++
            sb.append(wordKeysToLatin(keys.substring(i, j), ezafe))
            i = j
        }
        return sb.toString()
    }

    private fun wordKeysToLatin(w: String, ezafe: Boolean): String {
        if (w == "P") return "o"
        val sb = StringBuilder()
        for ((idx, c) in w.withIndex()) {
            if (c == 'P') {
                if (idx == w.length - 1 && idx > 0) {
                    // با قاعدهٔ «ی» میانجی خط تیره نمی‌آید: xāneye ، kuye
                    val end = if (isKeyVowel(w[idx - 1])) "ye" else "e"
                    sb.append(if (ezafe) end else "-$end")
                } else sb.append(APOS)
            } else sb.append(keyToLatin[c] ?: c.toString())
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ کلید دبیره ← فارسی (تقریبی)
    private val keyToPersianCons: Map<Char, String> = mapOf(
        'b' to "ب", 'f' to "ف", 'e' to "ژ", 's' to "س", 'k' to "ک", 'x' to "خ", 't' to "ت", 'h' to "ه",
        'd' to "د", 'g' to "گ", 'o' to "ش", 'q' to "ق", 'w' to "غ", 'z' to "ز", 'n' to "ن", 'r' to "ر",
        'm' to "م", 'v' to "و", 'j' to "ج", 'V' to "و", 'l' to "ل", 'y' to "ی", 'c' to "چ", 'p' to "پ",
        'Z' to "ذ", 'K' to "ک", 'G' to "گ"
    )

    /** دبیره ایرانی ← فارسی-عربی. مصوت‌های کوتاه نوشته نمی‌شوند؛ نتیجه تقریبی است (فرهنگ واژگان دقیق‌تر است). */
    fun keysToPersian(keys: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < keys.length) {
            if (keys[i].isWhitespace()) { sb.append(keys[i]); i++; continue }
            var j = i
            while (j < keys.length && !keys[j].isWhitespace()) j++
            sb.append(wordKeysToPersian(keys.substring(i, j)))
            i = j
        }
        return sb.toString()
    }

    private fun wordKeysToPersian(w0: String): String {
        if (w0 == "P") return "و"
        // استثنا: tAPwir ← تغییر (دو «ی»)
        val tg = w0.indexOf("tAPwir")
        if (tg >= 0) {
            val pre = w0.substring(0, tg)
            val post = w0.substring(tg + 6)
            return (if (pre.isEmpty()) "" else wordKeysToPersian(pre)) + "تغییر" + (if (post.isEmpty()) "" else wordKeysToPersian(post))
        }
        // iy ← یک «ی» (بجز تغییر)؛ Iy ← E؛ Uv ← ^
        val w = w0.replace("Iy", "E").replace("Uv", "^").replace("iy", "i")
        val sb = StringBuilder()
        var k = 0
        // واو معادله: «خ» آغازین پیش از ا / ُ ← «خو»
        if (w.length > 2 && w[0] == 'x' && (w[1] == 'a' || w[1] == 'U')) { sb.append("خو"); k = 1; if (w[1] == 'U') k = 2 }
        else if (w.startsWith("xio")) { sb.append("خوی"); k = 2 }
        var idx = k
        while (idx < w.length) {
            val c = w[idx]
            val start = idx == 0
            val last = idx == w.length - 1
            when (c) {
                'a' -> sb.append(if (start) "آ" else "ا")
                // AV ← اَو (آغاز واژه) یا ـَو (پس از همخوان): فتحه + «و» همخوان؛ برعکسِ اَو/ـَو ← AV
                'A' -> if (idx + 1 < w.length && w[idx + 1] == 'V') {
                    sb.append(if (start) "ا\u064Eو" else "\u064Eو")
                    idx++
                } else if (start) sb.append("ا")
                'U' -> if (start) sb.append("ا")
                'I' -> if (start) sb.append("ا") else if (last || (idx == w.length - 2 && w[idx + 1] == 'P')) sb.append("ه")
                'u' -> sb.append(if (start) "او" else "و")
                'i' -> sb.append(if (start) "ای" else "ی")
                'E' -> sb.append(if (start) "ای" else "ی")
                '^' -> sb.append(if (start) "او" else "و")
                'P' -> if (last && idx > 0) {
                    val prev = w[idx - 1]
                    if (isKeyVowel(prev) && prev != 'A' && prev != 'U') sb.append("ی") else sb.append("\u0650")
                } else if (idx > 0 && idx + 1 < w.length && w[idx + 1] == 'a') {
                    sb.append("آ"); idx++                       // Pa در میانهٔ واژه ← آ
                } else sb.append("ء")
                'x' -> if (idx > 0 && idx + 1 < w.length && w[idx + 1] == 'U') { sb.append("خو"); idx++ } else sb.append("خ")
                'r' -> if (idx + 1 < w.length && w[idx + 1] == 'r') { sb.append("رّ"); idx++ } else sb.append("ر")
                else -> sb.append(keyToPersianCons[c] ?: c.toString())
            }
            idx++
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ فارسی ← کلید دبیره (تقریبی)
    /** فقط واژه‌هایی که ذ دارند؛ واژه‌هایی که یکی از این‌ها را داشته باشند ذ می‌مانند، بقیه ذ ← ز. */
    val zalStems = listOf("آذر", "آذین", "کاغذ", "پاذیذ", "گذر", "گذار", "گذاشت", "گذشت", "چذابه", "پذیر", "ذرخش")

    private fun isVowelLetter(c: Char?) = c == 'ا' || c == 'آ' || c == 'و' || c == 'ی'

    /** فارسی ← دبیره ایرانی؛ بدون اعراب، مصوت‌های کوتاه حدس زده می‌شوند، پس نتیجه تقریبی است. */
    fun persianToKeys(
        persian: String, zalRule: Boolean = true, igiAll: Boolean = false,
        uvDamma: Boolean = true, exceptions: Map<String, String> = emptyMap(), ezafe: Boolean = false, shenase: Boolean = false
    ): String {
        val sb = StringBuilder()
        var i = 0
        // «خواجه گی» (با فاصله) مثل «خواجه‌گی» است: یک واژه با پسوند گی
        val s = persian.replace(Regex("ه[ \\t]+گی(?![\\u0600-\\u06FF])"), "ه\u200Cگی")
        val text = (if (shenase) joinShenase(s) else s).let { if (ezafe) markEzafe(it) else it }
        while (i < text.length) {
            if (text[i].isWhitespace()) { sb.append(text[i]); i++; continue }
            var j = i
            while (j < text.length && !text[j].isWhitespace()) j++
            val token = text.substring(i, j)
            val base = token.removeSuffix(EZAFE.toString())
            // استثناهای شخصی کاربر بر همهٔ قاعده‌ها مقدم‌اند
            val own = if (exceptions.isEmpty()) null else exceptions[canonPersian(base)]
            sb.append(withEzafe(own ?: wordWithShenase(base, shenase, zalRule, igiAll, uvDamma), token))
            i = j
        }
        return sb.toString()
    }

    const val EZAFE = '\uE002'
    private const val LETTER = "[\u0622-\u063A\u0641-\u064A\u067E\u0686\u0698\u06A9\u06AF\u06CC]"
    private const val NEXT = "(?=[ \\t]+$LETTER)"
    // «خانه ی / خانه‌ی» + واژهٔ بعد
    private val heYe = Regex("ه(?:[ \\t]+|\u200C)[یي]$NEXT")
    // مصوت + «ی» پایانی + واژهٔ بعد (بوی، جای، مِی)
    private val vowelYe = Regex("((?:(?<=$LETTER)[اآو][\u064B-\u0652]*|[\u064E-\u0650])[یي])$NEXT")

    /** قاعدهٔ «ی» میانجی: جای آن نشانه‌گذاری می‌شود؛ بدون واژهٔ بعد اجرا نمی‌شود. */
    fun markEzafe(s: String): String = vowelYe.replace(heYe.replace(s, "ه$EZAFE"), "$1$EZAFE")

    /** افزودن P به کلید واژهٔ نشانه‌دار («برای» و «های» خودشان پایان درست دارند). */
    fun withEzafe(keys: String, word: String): String =
        if (!word.endsWith(EZAFE) || keys.endsWith("P") || stripMarks(word.dropLast(1)) == "برای") keys else keys + "P"

    /** واژه‌های پرکاربرد با اعراب درست، تا لازم نباشد کاربر اعراب بنویسد. */
    val defaultKnown = mapOf(
        "من" to "mAn", "شما" to "oUma", "تو" to "tU", "سخت" to "sAxt", "نه" to "nA", "بله" to "bAlI",
        "بکن" to "bIkUn", "است" to "Ast", "هست" to "hAst", "کرد" to "KArd", "گفت" to "gUft", "از" to "Az",
        "بست" to "bAst", "رفت" to "rAft", "آمد" to "amAd"
    )
    /** فهرست قابل ویرایش کاربر (واژه ← کلید). */
    var userKnown: Map<String, String> = defaultKnown
    private val miSpace = Regex("(?<!$LETTER)(ن?می)[ \\t]+(?=$LETTER)")
    const val JOIN = '\uE003'
    private val shenaseKeys = mapOf("ام" to "Am", "ای" to "i", "ایم" to "im", "اید" to "id", "اند" to "And")
    private val split = Regex("ه(?:[ \\t]+|\u200C)(ایم|اید|اند|ام|ای)(?!$LETTER)")
    private val anyMark = Regex("[\u064B-\u0652]")

    /** «رفته ایم / رفته‌ایم» یک واژه می‌شود. */
    fun joinShenase(s: String): String = split.replace(miSpace.replace(s, "$1\u200C"), "ه$JOIN$1")

    /** کلید واژهٔ آشنا (یا واژهٔ آشنا + شناسه)؛ واژهٔ اعراب‌دار دست کاربر است. */
    fun knownKeys(word: String, shenase: Boolean): String? {
        if (anyMark.containsMatchIn(word)) return null
        val w = normalizePersian(word)
        userKnown[w]?.let { return it }
        if (!shenase) return null
        fun known(x: String) = userKnown[x] ?: DabirehVerbs.forms[x.replace("\u200C", "")]
        known(w)?.let { return it }
        if (JOIN in w) {
            val suffix = shenaseKeys[w.substringAfter(JOIN)] ?: return null
            return known(w.substringBefore(JOIN).dropLast(1))?.let { it + "I" + suffix }
        }
        if (w.endsWith("ند")) known(w.dropLast(2))?.let { return it + "And" }
        if (w.endsWith("م")) known(w.dropLast(1))?.let { return it + "Am" }
        return null
    }

    private fun wordWithShenase(w: String, shenase: Boolean, zalRule: Boolean, igiAll: Boolean, uvDamma: Boolean): String {
        knownKeys(w, shenase)?.let { return it }
        if (shenase && JOIN in w) {
            val stem = persianWordToKeys(w.substringBefore(JOIN), zalRule, igiAll, uvDamma)
            return stem + shenaseKeys[w.substringAfter(JOIN)].orEmpty()
        }
        val keys = persianWordToKeys(w, zalRule, igiAll, uvDamma)
        if (!shenase) return keys
        // «م» و «ند» پایانی پس از همخوان: Am و And (پس از مصوت دست نمی‌خورد: نام)
        val n = when { keys.endsWith("nd") -> 2; keys.endsWith("m") -> 1; else -> return keys }
        val before = keys.getOrNull(keys.length - n - 1) ?: return keys
        return if (before in vowelKeys) keys else keys.dropLast(n) + "A" + keys.takeLast(n)
    }

    private const val ZWNJ = '\u200C'
    private const val FATHA = '\u064E'
    private const val KASRA = '\u0650'
    private const val DAMMA = '\u064F'
    private const val SHADDA = '\u0651'

    /** یونیکد (NFC) تشدید را پس از فتحه/ضمه/کسره می‌گذارد؛ آن را بی‌درنگ پس از همخوان خودش برمی‌گردانیم. */
    private val marksBeforeShadda = Regex("([\\u064B-\\u0650]+)\u0651")
    private fun shaddaFirst(s: String): String = marksBeforeShadda.replace(s) { "\u0651" + it.groupValues[1] }

    /** نشانگر موقت واژهٔ «تغییر» (استثنا: tAPwir). */
    private const val TAGHYIR = '\uE001'
    private val taghyirRe = Regex("ت[\u064B-\u0652]*غ[\u064B-\u0652]*ی[\u064B-\u0652]*ی[\u064B-\u0652]*ر")

    /**
     * فارسی ← دبیره ایرانی (تقریبی؛ مصوت‌های کوتاه اگر نوشته نشده باشند حدس زده نمی‌شوند). قاعده‌ها:
     *  • واو معادله (در هر جای واژه، پس واژه‌هایی که این واژه‌ها را دارند هم اسکلت‌شان می‌ماند):
     *    خوا ← xa ، خوی ← xi ، خو + هر چیز دیگر ← xU؛ مانند خواب xab، خواست xast، خور xUr، خویش xio، خوش xUo.
     *  • «ه» ناخوانا در پایان واژه (یا پیش از نیم‌فاصله) ← I ؛ با فتحه پیش از آن ← Ah ، با ضمه ← Uh ، با کسره ← I
     *    (به ← bI ؛ بِه ← bIh).
     *  • پایان واژه «گی» ← IGi: همیشه برای خواجگی و «ه + گی» (خواجه گی ← xajIGi)، و برای هر واژهٔ گی‌دار
     *    (زندگی، رنگی…) فقط اگر [igiAll] روشن باشد (پیش‌فرض خاموش؛ رنگی ← rnGi).
     *  • ـِی / اِی ← Iy ؛ دو «ی» پشت هم ← iy ؛ اُو و ـُو ← Uv.
     *  • «اَو» و «ـَو» (فتحه + و، در آغاز یا میان واژه) ← AV (لاتین av)؛ مانند اَو AV، نَو nAV.
     *  • آ در میانهٔ واژه ← Pa . پایان «های» ← hayP و پایان «هایی» ← hayi . واژهٔ «تغییر» ← tAPwir.
     */
    private fun persianWordToKeys(raw: String, zalRule: Boolean, igiAll: Boolean = false, uvDamma: Boolean = true): String {
        if (raw == "و") return "P"
        val rawNorm = stripMarks(raw)
        if (rawNorm == "برای") return "bArayI"
        val keepZal = !zalRule || zalStems.any { rawNorm.contains(it) }
        var w = normalizePersian(raw).replace("\u0640", "")
        w = shaddaFirst(taghyirRe.replace(w, TAGHYIR.toString()))
        val suffix = ArrayList<String>()
        if (w.endsWith("هایی")) { suffix.addAll(listOf("h", "a", "y", "i")); w = w.dropLast(4) }
        else if (w.endsWith("های")) { suffix.addAll(listOf("h", "a", "y", "P!")); w = w.dropLast(3) }
        val n = w.length
        val out = ArrayList<String>()
        fun hasShadda(idx: Int) = idx + 1 < n && w[idx + 1] == SHADDA
        // «و» و «ی» تشدیددار همخوان‌اند، نه حرف مصوت
        fun letterAt(k: Int): Char = if (hasShadda(k)) SHADDA else w[k]
        fun prevLetter(idx: Int): Char? { var k = idx - 1; while (k >= 0 && stripMarks(w[k].toString()).isEmpty()) k--; return if (k >= 0) letterAt(k) else null }
        fun nextLetter(idx: Int): Char? { var k = idx + 1; while (k < n && stripMarks(w[k].toString()).isEmpty()) k++; return if (k < n) letterAt(k) else null }
        val isBeh = stripMarks(w) == "به"
        // واژهٔ خواجه/خواجگی همیشه IGi دارد؛ برای بقیه، IGi پس از «ه» همیشه و برای هر واژهٔ گی‌دار فقط اگر کاربر بخواهد ([igiAll])
        val igiForced = rawNorm.contains("خواج")
        var i = 0
        loop@ while (i < n) {
            val c = w[i]
            // اُو (ow) ← Uv
            if (c == 'ا' && i + 2 < n && w[i + 1] == DAMMA && w[i + 2] == 'و' && !hasShadda(i + 2)) {
                out.add("U"); out.add("v"); i += 3; continue@loop
            }
            // ـُو (ضمه + و) ← Uv، در میانه و پایان واژه
            if (uvDamma && c == DAMMA && i + 1 < n && w[i + 1] == 'و' && !hasShadda(i + 1)) {
                out.add("U"); out.add("v"); i += 2; continue@loop
            }
            when (c) {
                TAGHYIR -> { out.addAll(listOf("t", "A", "P", "w", "i", "r")) }
                'خ' -> {
                    // واو معادله: خوا ← xa ، خوی ← xi ، خو+دیگر ← xU (هر جای واژه)
                    var j = i + 1
                    if (j < n && w[j] == DAMMA) j++
                    if (j + 1 < n && w[j] == 'و' && !hasShadda(j)) {
                        val nx2 = w[j + 1]
                        out.add("x")
                        when (nx2) {
                            'ا' -> { i = j + 1; continue@loop }
                            'ی' -> { out.add("i"); i = j + 2; continue@loop }
                            else -> { out.add("U"); i = j + 1; continue@loop }
                        }
                    }
                    out.add("x")
                }
                'آ' -> if (i == 0 || w[i - 1] == ZWNJ) out.add("a") else { out.add("P!"); out.add("a") }
                'ا' -> {
                    val nx = if (i + 1 < n) w[i + 1] else null
                    if (i == 0 && nx == 'ی' && !hasShadda(i + 1)) { out.add("i"); i++ }
                    else if (i == 0 && nx == 'و' && !hasShadda(i + 1)) { out.add("u"); i++ }
                    else if (i == 0 && (nx == FATHA || nx == KASRA || nx == DAMMA)) { /* الفِ حامل مصوت: خودِ نشانه مصوت را می‌نویسد */ }
                    else if (i == 0) out.add("A") else out.add("a")
                }
                'أ' -> out.add("A")
                'إ' -> out.add("I")
                'ء' -> out.add("P")
                'ی' -> {
                    val pm = if (i > 0) w[i - 1] else null
                    if (hasShadda(i)) {
                        out.add("y")                           // «یّ» همخوان است
                    } else if (pm == KASRA) {
                        out.add("y")                           // ـِی ← Iy
                    } else if (i + 1 < n && w[i + 1] == 'ی' && !hasShadda(i + 1)) {
                        out.add("i"); out.add("y"); i++        // دو «ی» پشت هم ← iy
                    } else {
                        val pv = prevLetter(i); val nx = nextLetter(i)
                        val cons = pv == null || (isVowelLetter(pv) && pv != 'ی') || (nx != null && isVowelLetter(nx) && nx != 'ی')
                        out.add(if (cons) "y" else "i")
                    }
                }
                'و' -> {
                    val pv = prevLetter(i)
                    // فتحه + و (اَو، ـَو، نَو) ← «و» همخوان: V  (AV ⇄ av)
                    val afterFatha = i > 0 && w[i - 1] == FATHA
                    out.add(if (hasShadda(i) || afterFatha || pv == null || isVowelLetter(pv)) "V" else "u")
                }
                FATHA -> out.add("A")
                KASRA -> out.add("I")
                DAMMA -> out.add("U")
                // تشدید فقط همخوان را دوبار می‌کند (هرگز مصوت را)
                SHADDA -> out.lastOrNull()?.let { if (it != "P!" && it.first() !in vowelKeys) out.add(it) }
                '\u0652', '\u0670' -> {}
                'ه' -> {
                    val pv = prevLetter(i)
                    var j = i + 1
                    while (j < n && w[j] in '\u064B'..'\u0652') j++
                    val atEnd = j >= n || w[j] == ZWNJ
                    val silent = atEnd && !hasShadda(i) && n > 1 && !isVowelLetter(pv)
                    val restAfter = w.substring(i + 1).replace(ZWNJ.toString(), "")
                    if (restAfter == "گی" && pv != null && !isVowelLetter(pv)) {
                        // «ه» پیش از گی (خواجه‌گی): ناخوانا و جای آن را I در IGi می‌گیرد
                    } else if (silent) {
                        val pm = if (i > 0) w[i - 1] else null
                        when {
                            pm == FATHA || pm == DAMMA -> out.add("h")          // ـَه Ah ، ـُه Uh
                            pm == KASRA -> if (isBeh) out.add("h")              // ـِه I (بِه ← bIh)
                            else -> out.add("I")                                // ه / ـه I
                        }
                    } else out.add("h")
                }
                'گ' -> {
                    // پایان واژه گی ← IGi
                    val afterHe = i >= 1 && (w[i - 1] == 'ه' || (w[i - 1] == ZWNJ && i >= 2 && w[i - 2] == 'ه'))
                    if (i >= 1 && w.substring(i + 1) == "ی" && (igiAll || igiForced || afterHe)) {
                        if (out.lastOrNull() != "I") out.add("I")
                        out.add("G"); out.add("i")
                        i += 2
                        continue@loop
                    }
                    out.add("g")
                }
                'ذ' -> out.add(if (keepZal) "Z" else "z")
                'ب' -> out.add("b"); 'پ' -> out.add("p"); 'ت' -> out.add("t"); 'ج' -> out.add("j")
                'چ' -> out.add("c"); 'د' -> out.add("d"); 'ر' -> out.add("r")
                'ز' -> out.add("z"); 'ژ' -> out.add("e"); 'س' -> out.add("s"); 'ش' -> out.add("o")
                'غ' -> out.add("w"); 'ف' -> out.add("f"); 'ق' -> out.add("q"); 'ک' -> out.add("k")
                'ل' -> out.add("l"); 'م' -> out.add("m"); 'ن' -> out.add("n")
                else -> if (stripMarks(c.toString()).isNotEmpty()) out.add(c.toString())
            }
            i++
        }
        out.addAll(suffix)
        return applyKaelil(chooseBackFront(out)).joinToString("") { if (it == "P!") "P" else it }
    }

    /**
     * گزینش k,g یا K,G (لاتین c,ɟ):
     *  • پس از مصوت و پیش از همخوان یا پایان واژه ← K,G (مانند سَگ sAG، پاک paK).
     *  • پیش از مصوت: ā و o ← k,g ؛ a و e و i ← K,G ؛ پیش از u بر پایهٔ مصوت پیشین.
     * همخوان تشدیددار (kk / gg) یکجا بررسی می‌شود تا هر دو یکسان نوشته شوند.
     */
    private fun chooseBackFront(keys: List<String>): List<String> {
        val res = keys.toMutableList()
        var i = 0
        while (i < keys.size) {
            val k = keys[i]
            if (k != "k" && k != "g") { i++; continue }
            var end = i + 1
            while (end < keys.size && keys[end] == k) end++
            val pv = keys.getOrNull(i - 1)?.firstOrNull()
            // «ey» (I y) و «ow» (U v) نیز مصوت‌اند
            val pv2 = keys.getOrNull(i - 2)
            val afterVowel = pv != null && (pv in vowelKeys || (pv == 'y' && pv2 == "I") || (pv == 'v' && pv2 == "U"))
            val nx = keys.getOrNull(end)?.firstOrNull()
            val back = when {
                nx == null || nx !in vowelKeys -> !afterVowel
                nx != 'u' -> nx == 'a' || nx == 'U'
                pv != null && pv in vowelKeys && pv != 'u' -> pv == 'a' || pv == 'U'
                else -> true
            }
            for (j in i until end) res[j] = if (back) k else k.uppercase()
            i = end
        }
        return res
    }

    /** کئلیل (ء): در آغاز و پایان واژه و میان دو مصوت نوشته نمی‌شود. */
    private fun applyKaelil(keys: List<String>): List<String> {
        val res = ArrayList<String>()
        for (i in keys.indices) {
            if (keys[i] == "P") {
                val pv = keys.getOrNull(i - 1)?.firstOrNull()
                val nx = keys.getOrNull(i + 1)?.firstOrNull()
                if (pv == null || nx == null) continue
                if (pv in vowelKeys && nx in vowelKeys) continue
            }
            res.add(keys[i])
        }
        return res
    }

    // ------------------------------------------------------------------ توضیح قاعده‌های اعمال‌شده و هشدار ابهام

    /** واژه‌های فارسی که نگارش دبیره‌شان یکی است و نمی‌توان فقط از روی دبیره فهمید کدام است. */
    val ambiguousPairs: Map<String, List<String>> = mapOf(
        "xan" to listOf("خان", "خوان"),
        "xar" to listOf("خار", "خوار"),
        "xast" to listOf("خاست", "خواست")
    )

    /**
     * فهرست کوتاه «کدام قاعده روی کدام واژه اعمال شد» و هشدارهای ابهام، برای نمایش زیر خروجی مبدل.
     * فقط برای ورودی فارسی-عربی است. هر خط یک واژه و یک قاعده دارد؛ هشدار با ⚠ شروع می‌شود.
     */
    fun explainRules(
        persian: String, igiAll: Boolean = false, uvDamma: Boolean = true,
        exceptions: Map<String, String> = emptyMap(), maxLines: Int = 10
    ): List<String> {
        val lines = ArrayList<String>()
        val seen = HashSet<String>()
        fun add(l: String) { if (lines.size < maxLines && seen.add(l)) lines.add(l) }
        val words = persian.split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
        for (word in words) {
            val canon = canonPersian(word)
            if (exceptions.containsKey(canon)) { add("📌 $word: استثنای شما ← ${exceptions[canon]}"); continue }
            val w = normalizePersian(word).replace("\u0640", "")
            val bare = stripMarks(w)
            ambiguousPairs.entries.firstOrNull { e -> e.value.any { canonPersian(it) == canon } }?.let { e ->
                add("⚠ ${e.value.joinToString(" و ")} هر دو ${e.key} نوشته می‌شوند؛ «$word» را تنها از روی دبیره نمی‌توان تشخیص داد.")
            }
            if (taghyirRe.containsMatchIn(w)) add("$word: تغییر ← tAPwir (استثنا)")
            if (Regex("خ\u064F?و.").containsMatchIn(w)) add("$word: واو معادله (خوا ← xa ، خوی ← xi ، خو ← xU)")
            if (bare.endsWith("هایی")) add("$word: پایان «هایی» ← hayi")
            else if (bare.endsWith("های")) add("$word: پایان «های» ← hayP")
            // «ه» ناخوانا
            for (heIdx in 1 until w.length) {
                if (w[heIdx] != 'ه') continue
                val atEnd = heIdx == w.length - 1 || w[heIdx + 1] == ZWNJ
                val pv = w.substring(0, heIdx).lastOrNull { stripMarks(it.toString()).isNotEmpty() }
                if (atEnd && bare.length > 1 && !isVowelLetter(pv)) {
                    when (w[heIdx - 1]) {
                        FATHA -> add("$word: ـَه ← Ah")
                        DAMMA -> add("$word: ـُه ← Uh")
                        KASRA -> add(if (bare == "به") "$word: بِه ← bIh (میوه)" else "$word: ـِه ← I")
                        else -> add(if (bare == "به") "$word: به ← bI" else "$word: «ه» ناخوانا ← I")
                    }
                }
            }
            if (bare.endsWith("گی") && bare.length > 2) {
                val afterHe = bare.length > 3 && bare[bare.length - 3] == 'ه'
                if (igiAll || afterHe || bare.contains("خواج")) add("$word: پایان «گی» ← IGi")
                else add("$word: پایان «گی» ← Gi (برای IGi گزینهٔ IGi را روشن کنید)")
            }
            if (w.contains("\u0650ی")) add("$word: ـِی ← Iy")
            if (bare.contains("یی") && !bare.endsWith("هایی") && !taghyirRe.containsMatchIn(w)) add("$word: دو «ی» پشت هم ← iy")
            if (w.indexOf('آ') > 0 && w[w.indexOf('آ') - 1] != ZWNJ) add("$word: آ در میانهٔ واژه ← Pa")
            if (w.contains("ا\u064Fو") || (uvDamma && w.contains("\u064Fو"))) add("$word: ـُو ← Uv")
            if (w.contains("\u064Eو")) add("$word: اَو / ـَو ← AV (لاتین av)")
            if (w.contains(SHADDA)) add("$word: تشدید ← همخوان دوبار نوشته می‌شود")
            if ('ذ' in bare) {
                add(if (zalStems.any { stripMarks(word).contains(it) }) "$word: واژهٔ ذ‌دار فارسی ← ذ می‌ماند (Z / ð)"
                else "$word: در فهرست ذ‌دارهای فارسی نیست ← ذ به ز (z)")
            }
            if (persianWordToKeys(word, true, igiAll, uvDamma).any { it == 'K' || it == 'G' }) add("$word: ک / گ ← K / G (لاتین c / ɟ)")
        }
        return lines
    }

    // ------------------------------------------------------------------ مقایسه (برای تصحیح پاسخ‌ها)
    fun canonKeys(s: String): String =
        s.filter { !it.isWhitespace() }.replace("Iy", "E").replace("Uv", "^")

    fun sameKeys(a: String, b: String): Boolean = canonKeys(a) == canonKeys(b)

    fun canonPersian(s: String): String =
        stripMarks(normalizePersian(s)).filter { !it.isWhitespace() }.replace('آ', 'ا')

    fun samePersian(a: String, b: String): Boolean = canonPersian(a) == canonPersian(b)

    fun canonLatin(s: String, loose: Boolean = true): String {
        var t = normalizeLatin(s).lowercase().filter { !it.isWhitespace() && it != '-' }
        if (loose) t = t.replace('ā', 'a').replace(APOS.toString(), "")
        return t
    }

    fun sameLatin(a: String, b: String, loose: Boolean = true): Boolean = canonLatin(a, loose) == canonLatin(b, loose)

    fun isArabicScript(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

    /** همهٔ کلیدهای یک رشته در ۳۶ حرف جدول هستند؟ (حرف‌های ۳۵ و ۳۶ و فاصله هم پذیرفته می‌شوند.) */
    fun usesOnly36(keys: String): Boolean = keys.all { it.isWhitespace() || it.toString() in allKeys }
}
