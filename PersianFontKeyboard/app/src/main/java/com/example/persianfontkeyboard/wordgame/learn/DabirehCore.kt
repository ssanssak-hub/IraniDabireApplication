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
    fun normalizePersian(s: String, keepHamza: Boolean = false): String {
        val sb = StringBuilder(s.length)
        for (ch in Normalizer.normalize(s, Normalizer.Form.NFC)) {
            sb.append(
                when (ch) {
                    'ص', 'ث' -> 'س'
                    'ع', 'ؤ' -> if (keepHamza) 'ع' else 'ء'
                    'ئ' -> if (keepHamza) 'ئ' else 'ء'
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
     * رفتار ک و گ با مصوتی که **بعد** از آن‌ها می‌آید (مصوت پیشین اثری ندارد):
     *  • پیش از u، o، ow، ā ← k / g  (سِکوت = sIkut)
     *  • پیش از a، e، ey، i  ← c / ɟ  (کلید دبیره K / G)
     * اگر واژهٔ لاتین خلاف این باشد و کاربر اجازه داده باشد، اصلاح می‌شود.
     */
    fun fixBackFrontLatin(s: String, typing: Boolean = false): String {
        val a = s.toCharArray()
        for (i in a.indices) {
            val low = a[i].lowercaseChar()
            if (low !in frontGroup && low !in backGroup) continue
            var end = i + 1
            while (end < a.size && s[end].lowercaseChar() == low) end++
            val nx = s.getOrNull(end)?.lowercaseChar()
            // پایان واژه یا پیش از همخوان (نه در آغاز واژه) ← c / ɟ
            val closed = if (nx == null || !nx.isLetter()) true
                else nx !in latinVowels && s.getOrNull(i - 1)?.isLetter() == true
            // هنگام تایپ، واپسین حرف دست نمی‌خورد تا kh ← x و gh ← ğ خراب نشود
            if (typing && end == a.size) continue
            if (low in frontGroup && (closed || nx in setOf('a', 'e', 'i'))) {
                a[i] = if (low == 'k') 'c' else 'ɟ'
            } else if (low in backGroup && !closed && nx in setOf('o', 'u', 'ā')) {
                a[i] = if (low == 'c') 'k' else 'g'
            }
        }
        return String(a)
    }

    private val latinVowels = setOf('a', 'ā', 'e', 'i', 'o', 'u')

    /**
     * قاعدهٔ جایگاه برای کلیدهای آماده (مثل واژه‌های فرهنگ واژگان):
     * ک / گ در پایان واژه یا پیش از همخوان (نه در آغاز واژه) همیشه K / G است.
     */
    fun closedKg(keys: String): String = keyWord.replace(keys) { m ->
        val w = m.value
        val a = w.toCharArray()
        for (i in a.indices) {
            if (w[i] != 'k' && w[i] != 'g') continue
            var end = i + 1
            while (end < w.length && w[end] == w[i]) end++
            val nx = w.getOrNull(end)
            // P پایانی = کسرهٔ اضافه (مصوت e)
            val vowelNext = nx != null && (nx in vowelKeys || (nx == 'P' && end == w.length - 1))
            if (nx == null || (!vowelNext && i > 0)) a[i] = w[i].uppercaseChar()
        }
        String(a)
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
            .replace(Regex("-y?e(?!\\p{L})", RegexOption.IGNORE_CASE), "’")
            .replace(Regex("(?<=\\s)(?:o|va)(?=\\s)", RegexOption.IGNORE_CASE), "’") // «va / o» تنها میان دو واژه = واو عطف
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
        return keyWord.replace(out.toString()) { placeP(it.value) }
    }

    /** قاعدهٔ جایگاه P برای کلیدهای ساخته‌شده از لاتین: آغاز و میان دو مصوت حذف؛ پایان و P تنها می‌ماند. */
    private fun placeP(w: String): String {
        if (w.length < 2) return w
        return w.filterIndexed { i, c ->
            c != 'P' || (i > 0 && (i == w.length - 1 || !(w[i - 1] in vowelKeys && w[i + 1] in vowelKeys)))
        }
    }

    // ------------------------------------------------------------------ کلید دبیره ← لاتین
    private val keyToLatin: Map<Char, String> = letters.filter { it.key.length == 1 }.associate { it.key[0] to it.latin }

    private fun isKeyVowel(c: Char?) = c != null && c in vowelKeys

    /** دبیره ایرانی ← لاتین. P پایانی ← کسرهٔ اضافه (-e / -ye)، P تنها ← o (واو عطف)، P میانی ← ’. */
    fun endsWithHamza(word: String): Boolean = stripMarks(word).let { it.endsWith('ء') || it.endsWith('ئ') }

    /** مانند [keysToLatin] برای یک واژه؛ اگر واژهٔ فارسی به ء / ئ ختم شود، P پایانی ’ است نه کسرهٔ اضافه. */
    fun latinFor(keys: String, persianWord: String, ezafe: Boolean = false): String =
        if (keys.length > 1 && keys.endsWith("P") && endsWithHamza(persianWord)) keysToLatin(keys.dropLast(1), ezafe) + APOS
        else keysToLatin(keys, ezafe)

    fun keysToLatin(keys: String, ezafe: Boolean = false): String {
        return keyWord.replace(keys) { wordKeysToLatin(it.value, ezafe) }
    }

    private fun wordKeysToLatin(w: String, ezafe: Boolean): String {
        if (w == "P") return if (vavAsO) "o" else "va"
        val sb = StringBuilder()
        for ((idx, c) in w.withIndex()) {
            if (c == 'P') {
                if (idx == w.length - 1 && idx > 0) {
                    // با قاعدهٔ «ی» میانجی خط تیره نمی‌آید: xāneye ، kuye
                    val end = if (isKeyVowel(w[idx - 1])) "ye" else "e"
                    sb.append(if (ezafe) end else "-$end")
                } else if (idx > 0) sb.append(APOS)   // P آغاز واژه خوانده نمی‌شود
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
        return keyWord.replace(keys) { wordKeysToPersian(it.value) }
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
        // واو معدوله: «خ» آغازین پیش از ا / ُ ← «خو»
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
                } else if (idx > 0) sb.append("ء")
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
        persian: String, zalRule: Boolean = true, igiAll: Boolean = igiDefault,
        uvDamma: Boolean = uvDefault, exceptions: Map<String, String> = emptyMap(), ezafe: Boolean = false, shenase: Boolean = false
    ): String {
        val sb = StringBuilder()
        var i = 0
        // «خواجه گی» (با فاصله) مثل «خواجه‌گی» است: یک واژه با پسوند گی
        val s = persian.replace(Regex("ه[ \\t]+گی(?![\\u0600-\\u06FF])"), "ه\u200Cگی")
        val text = markYe(if (shenase) joinShenase(s) else s, exceptions).let { if (ezafe) markEzafe(it) else it }
        val tokens = faWord.findAll(text).toList()
        val doubles = DabirehWords.resolve(tokens.map { it.value.removeSuffix(EZAFE.toString()).removeSuffix(YE.toString()) })
        for ((index, m) in tokens.withIndex()) {
            sb.append(punct(text.substring(i, m.range.first)))
            val token = m.value
            val base = token.removeSuffix(EZAFE.toString()).removeSuffix(YE.toString())
            // استثناهای شخصی کاربر بر همهٔ قاعده‌ها مقدم‌اند
            val own = if (exceptions.isEmpty()) null else exceptions[canonPersian(base)]
            sb.append(withEzafe(own ?: doubles[index]?.keys ?: wordWithShenase(base, shenase, zalRule, igiAll, uvDamma), token))
            i = m.range.last + 1
        }
        sb.append(punct(text.substring(i)))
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
    fun markEzafe(s: String): String {
        val t = heYe.replace(s, "ه$EZAFE")
        return vowelYe.replace(t) { m ->
            val word = t.substring(0, m.range.last + 1).takeLastWhile { !it.isWhitespace() }
            if (isNeverP(word)) m.value else m.value + EZAFE
        }
    }

    /** واژه‌هایی که «ی» پایانی‌شان جزو خود واژه است و هرگز P (لاتین e) نمی‌گیرند؛ کسرهٔ نوشته‌شده پس از «ی» مثل قبل P است. */
    private val neverPWords = setOf("کوی", "خوی", "هوی", "جوی", "گوی", "شوی", "پوی", "روی")

    /** پایان «ـِی» (مِی، کِی) */
    private val kasraYeEnd = Regex("\u0650[\u064B-\u0652]*[یي]$")

    private fun isNeverP(word: String): Boolean {
        val last = word.substringAfterLast('\u200C')
        return kasraYeEnd.containsMatchIn(last) || canonPersian(last.trim { !it.isLetter() }) in neverPWords
    }

    /** افزودن P به کلید واژهٔ نشانه‌دار («برای» و «های» خودشان پایان درست دارند). */
    fun withEzafe(keys: String, word: String): String =
        if (!(word.endsWith(EZAFE) || word.endsWith(YE)) || keys.endsWith("P") || stripMarks(word.dropLast(1)) == "برای") keys else keys + "P"

    /** واژه‌های پرکاربرد با اعراب درست، تا لازم نباشد کاربر اعراب بنویسد. */
    val defaultKnown = mapOf(
        "من" to "mAn", "شما" to "oUma", "تو" to "tU", "سخت" to "sAxt", "نه" to "nA", "بله" to "bAlI",
        "بکن" to "bIkUn", "است" to "Ast", "هست" to "hAst", "کرد" to "KArd", "گفت" to "gUft", "از" to "Az",
        "بست" to "bAst", "رفت" to "rAft", "آمد" to "amAd", "خدا" to "xUda"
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
        val w = normalizePersian(word)
        if (!anyMark.containsMatchIn(word)) userKnown[w]?.let { return it }
        // فهرست واژه‌های سه‌خطی پیش از قاعده‌ها
        DabirehWords.keysFor(word)?.let { return it }
        if (anyMark.containsMatchIn(word)) return null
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

    private const val KASRA_END = "Pe"

    // ------------------------------------------------------------------ گزینه‌های مشترک مبدل و دستیار صوتی
    /** از [LearnSettings.loadRules] پر می‌شوند تا مبدل و دستیار صوتی همیشه یکسان باشند. */
    var igiDefault = false
    var uvDefault = true
    var manSuffix = false
    var dropYe = true
    var ezafeDefault = false
    var shenaseDefault = false
    var fixKgDefault = false
    /** لاتینِ واو عطف: false = va ، true = o */
    var vavAsO = false
    var sharedExceptions: Map<String, String> = emptyMap()

    /** یک واژهٔ فارسی-عربی (با اعراب و نشانه‌های درونی)؛ علائم نگارشی جزو آن نیستند. */
    val faWord = Regex("[\u0621-\u065F\u0670\u067E\u0686\u0698\u06A9\u06AF\u06C0\u06C1\u06BE\u06CC\u06D5\u06A4\u06B5\u068E\u068C\u06B3\u200C\u200D$YE$EZAFE$JOIN]+")
    private const val PUNCT = "\\s.,;:!?()\\[\\]{}«»\"،؛؟…—\\-"
    /** یک واژهٔ دبیره (کلیدها)، جدا از فاصله و علائم نگارشی. */
    val keyWord = Regex("[^$PUNCT]+")

    fun punct(s: String): String = s.replace('،', ',').replace('؛', ';').replace('؟', '?')

    private val latinRun = Regex("(?:(?![\\u0600-\\u06FF])[\\p{L}\\p{M}’'‘`ʾʿ])+(?:-y?e(?!\\p{L}))?")
    private val plainLatin = Regex("[a-zāâÂšžčğɟĝðA-Z’'‘`ʾʿ-]+")
    /** حرف‌هایی که فقط مبدل جدول دبیره ایرانی می‌شناسد (ڤ ڵ ڎ ڌ ڳ، تنوین، کشیده). */
    private val tableOnly = Regex("[\u06A4\u06B5\u068E\u068C\u06B3\u064B-\u064D\u0640]")

    /**
     * متن آمیخته (فارسی، لاتین، نشانه‌ها) ← دبیره ایرانی با قاعده‌های مبدل خط به خط.
     * واژه‌هایی که بیرون از ۳۶ حرف مبدل‌اند (کلیدهای مستقیم با حرف بزرگ، θ ، ڤ …) و نشانه‌ها و رقم‌ها به [fallback] می‌روند.
     */
    fun convertText(text: String, simpleDiphthongs: Boolean, fallback: (String) -> String): String {
        // قاعده‌های چندواژه‌ای پیش از تکه‌کردن متن اجرا می‌شوند
        var t = Normalizer.normalize(text, Normalizer.Form.NFC)
        if (shenaseDefault) t = joinShenase(t)
        t = markYe(t, sharedExceptions)
        if (ezafeDefault) t = markEzafe(t)
        t = t.replace(Regex("(?<=\\s)(?:o|va)(?=\\s)", RegexOption.IGNORE_CASE), "’")
        val out = StringBuilder()
        var last = 0
        val runs = (faWord.findAll(t) + latinRun.findAll(t)).sortedBy { it.range.first }
        for (m in runs) {
            if (m.range.first < last) continue
            if (m.range.first > last) out.append(fallback(t.substring(last, m.range.first)))
            val v = m.value
            out.append(
                when {
                    faWord.matches(v) ->
                        if (tableOnly.containsMatchIn(v)) fallback(v.filter { it != YE && it != EZAFE && it != JOIN })
                        else persianToKeys(v, exceptions = sharedExceptions, shenase = shenaseDefault)
                    v == "’" -> "P"
                    // حرف بزرگ در میانهٔ واژه یعنی کلید مستقیم دبیره
                    plainLatin.matches(v) && v.drop(1).none { it.isUpperCase() } && (v.length > 1 || !v[0].isUpperCase()) -> {
                        val n = normalizeLatin(v)
                        latinToKeys(if (fixKgDefault) fixBackFrontLatin(n) else n, simpleDiphthongs)
                    }
                    else -> fallback(v)
                }
            )
            last = m.range.last + 1
        }
        if (last < t.length) out.append(fallback(t.substring(last)))
        return out.toString()
    }

    /** واژه‌هایی که «مان» پایانی‌شان پسوند نیست (فهرست پیش‌فرض). */
    val defaultNotMan = ("زمان آسمان کمان فرمان ایمان امان همان گمان آرمان درمان پیمان مهمان قهرمان سامان دامان " +
        "سلمان عثمان عمان کرمان ترکمان لقمان رحمان نریمان ترجمان شادمان سازمان ریسمان دودمان چمان یزدمان " +
        "بمان نمان میمان نمیمان دمان رمان همزمان بیکران").split(' ')

    /** واژه‌هایی که «ی» پایانی‌شان جزو خود واژه است (کوی) یا «و» پیش از آن همخوان است (پهلوی). */
    val defaultKeepYe = ("کوی قوی پهلوی دهلوی مولوی موسوی علوی رضوی نبوی صفوی غزنوی هروی مانوی معنوی دنیوی اخروی " +
        "ثانوی لغوی عیسوی مرتضوی مصطفوی فرانسوی مینوی نحوی بدوی کروی").split(' ')

    private var notManSuffix: Set<String> = defaultNotMan.map { canonPersian(it) }.toSet()
    private var keepYe: Set<String> = defaultKeepYe.map { canonPersian(it) }.toSet()

    /** فهرست‌های استثنای کاربر؛ «برای» همیشه استثناست. */
    fun setRuleLists(notMan: Collection<String>, ye: Collection<String>) {
        notManSuffix = notMan.map { canonPersian(it) }.toSet()
        keepYe = ye.map { canonPersian(it) }.toSet()
    }

    private fun isKeepYe(word: String): Boolean =
        canonPersian(word).let { it == "برای" || it in keepYe } || canonPersian(word.substringAfterLast('\u200C')) in keepYe

    private fun isManSuffix(bare: String): Boolean {
        val w = canonPersian(bare)
        if (w.length < 4 || !w.endsWith("مان")) return false
        return listOf(w, w.removePrefix("هم"), w.removePrefix("بی"), w.removePrefix("نا")).none { it in notManSuffix }
    }

    // ------------------------------------------------------------------ حذف «ی» پس از مصوت (خدای ما ← xUdaP ma)
    /** نشانهٔ «ی حذف‌شده»؛ مانند [EZAFE] به P می‌رود، ولی متن فارسی آن همان «ی» است. */
    const val YE = '\uE004'

    private const val MARKS = "[\u064B-\u0652]*"
    private val yeWord = Regex("[\u0621-\u0655\u067E\u0686\u0698\u06A9\u06AF\u06CC\u200C]+")
    // اندروید (ICU) در پس‌نگری طول بی‌کران (* یا +) را نمی‌پذیرد و کل کلاس از کار می‌افتد
    private val yeEnd = Regex("(?<=$LETTER[\\u064B-\\u0652]{0,8})([اآو]$MARKS)[یي](\u0650?)$")
    // «ی» پیش از این واژه‌ها نشانهٔ اضافه نیست (چای را، چای و قند)
    private val yeNext = Regex("^[ \\t]+(?!(?:و|را|که|است|هم|نیز|از|به|در|با|تا)(?!$LETTER))$LETTER")

    /** «ی» پایانی پس از مصوت را (پیش از واژهٔ بعد، یا با کسرهٔ نوشته‌شده) با [YE] جایگزین می‌کند. */
    fun markYe(s: String, exceptions: Map<String, String> = emptyMap()): String {
        if (!dropYe) return s
        val joined = joinSpacedYe(s)
        return yeWord.replace(joined) { m ->
            val word = m.value
            val end = yeEnd.find(word)
            when {
                end == null || canonPersian(word) in exceptions -> word
                isNeverP(word) || isKeepYe(word) -> word
                end.groupValues[2].isEmpty() && !yeNext.containsMatchIn(joined.substring(m.range.last + 1)) -> word
                else -> word.substring(0, end.range.first) + end.groupValues[1] + YE
            }
        }
    }

    // «خانه ی ما» و «خانه یِ ما» (و خدا ی ما) یکسان‌اند
    private val spacedYe = Regex("(?<=[هاو])(?:[ \\t]+|\u200C)[یي]\u0650?(?=[ \\t]+$LETTER)")

    /** «ی» جدانوشتهٔ میانجی (با کسره یا بی آن) به واژهٔ پیشین می‌چسبد. */
    fun joinSpacedYe(s: String): String = if (dropYe) spacedYe.replace(s, YE.toString()) else s

    /** دو «ی» در ورودی فارسی-عربی ← iy و در خروجی فارسی-عربی یک «ی». */
    var yyDefault = true

    private val doubleYe = Regex("(?<![اآوی\\s])(?<=[\u0628-\u06CC])یی(?![ی])")

    /** خروجی فارسی-عربی: «یی» پس از همخوان یک «ی» می‌شود؛ تغییر و واژه‌های فهرست دست نمی‌خورند. */
    fun persianShown(text: String): String {
        if (!yyDefault) return text
        return faWord.replace(text) { m ->
            val w = m.value
            if (taghyirRe.containsMatchIn(w) || DabirehWords.keysFor(w) != null) w else doubleYe.replace(w, "ی")
        }
    }

    /** نشانگر موقت واژهٔ «تغییر» (استثنا: tAPwir). */
    private const val TAGHYIR = '\uE001'
    private val taghyirRe = Regex("ت[\u064B-\u0652]*غ[\u064B-\u0652]*ی[\u064B-\u0652]*ی[\u064B-\u0652]*ر")

    /**
     * فارسی ← دبیره ایرانی (تقریبی؛ مصوت‌های کوتاه اگر نوشته نشده باشند حدس زده نمی‌شوند). قاعده‌ها:
     *  • واو معدوله (در هر جای واژه، پس واژه‌هایی که این واژه‌ها را دارند هم اسکلت‌شان می‌ماند):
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
        var w = normalizePersian(raw, keepHamza = true).replace("\u0640", "")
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
                    // واو معدوله: خوا ← xa ، خوی ← xi ، خو+دیگر ← xU (هر جای واژه)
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
                'آ' -> if (i == 0 || w[i - 1] == ZWNJ) out.add("a") else { out.add("P"); out.add("a") }
                'ا' -> {
                    val nx = if (i + 1 < n) w[i + 1] else null
                    if (i == 0 && nx == 'ی' && !hasShadda(i + 1)) { out.add("i"); i++ }
                    else if (i == 0 && nx == 'و' && !hasShadda(i + 1)) { out.add("u"); i++ }
                    else if (i == 0 && (nx == FATHA || nx == KASRA || nx == DAMMA)) { /* الفِ حامل مصوت: خودِ نشانه مصوت را می‌نویسد */ }
                    else if (i == 0) out.add("A") else out.add("a")
                }
                'أ' -> out.add("A")
                'إ' -> out.add("I")
                // ئ / ء در پایان واژه P می‌ماند؛ در آغاز و میانه پیرو قاعدهٔ جایگاه P است
                'ء', 'ئ' -> out.add(if (stripMarks(w.substring(i + 1)).isEmpty()) "P!" else "P")
                'ع', 'ؤ' -> out.add("P")
                'ی' -> {
                    val pm = if (i > 0) w[i - 1] else null
                    if (hasShadda(i)) {
                        out.add("y")                           // «یّ» همخوان است
                    } else if (pm == KASRA) {
                        out.add("y")                           // ـِی ← Iy
                    } else if (i + 1 < n && w[i + 1] == 'ی' && !hasShadda(i + 1)) {
                        val pl = prevLetter(i)
                        // پس از ا / و (پاییز، زیبایی) ← yi ؛ پس از همخوان یا در آغاز ← iy
                        if (pl == 'ا' || pl == 'آ' || pl == 'و') { out.add("y"); out.add("i") } else { out.add("i"); out.add("y") }
                        i++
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
                // کسرهٔ پایان واژه (ـِ) ← P ؛ در میانهٔ واژه ← I
                KASRA -> {
                    var j = i + 1
                    while (j < n && w[j] in '\u064B'..'\u0652') j++
                    out.add(if (out.isNotEmpty() && (j >= n || w[j] == ZWNJ && j == n - 1)) KASRA_END else "I")
                }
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
        if (manSuffix && isManSuffix(stripMarks(w)) && out.size > 3 && out.takeLast(3) == listOf("m", "a", "n")) {
            // پسوند مان: پس از همخوان «e» افزوده می‌شود (Iman ، لاتین emān)
            val before = out[out.size - 4]
            if (before != "P!" && before.first() !in vowelKeys) out.add(out.size - 3, "I")
        }
        return applyKaelil(chooseBackFront(out)).joinToString("") { if (it == "P!" || it == KASRA_END) "P" else it }
    }

    /**
     * گزینش k,g یا K,G (لاتین c,ɟ) برای ک و گ. کلیدها: a = ā ، A = a ، I = e ، U = o ، u = u ، i = i.
     *  • پیش از مصوت، فقط همان مصوتِ **بعد** تعیین‌کننده است:
     *      ā، o، ow، u ← k,g   (کار kar ، سِکوت sIkut ، گُل gUl)
     *      a، e، ey، i ← K,G   (کَم KAm ، سِکه sIKI ، گیر Gir)
     *  • پایان واژه ← همیشه K,G (سَگ sAG، پاک paK، سنگ snG)
     *  • پیش از همخوان ← K,G (اَکبَر AKbAr، میان دو همخوان هم)؛ تنها در آغاز واژه پیش از همخوان k,g می‌ماند.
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
            // کسرهٔ پایانی (P) از نظر آوایی همان e است
            val nx = if (keys.getOrNull(end) == KASRA_END) 'I' else keys.getOrNull(end)?.firstOrNull()
            val back = when {
                nx == null -> false
                nx !in vowelKeys -> pv == null
                else -> nx == 'a' || nx == 'U' || nx == 'u'
            }
            for (j in i until end) res[j] = if (back) k else k.uppercase()
            i = end
        }
        return res
    }

    /**
     * کئلیل (ء / P): در آغاز واژه و میان دو مصوت نوشته نمی‌شود؛ P تنها (واو عطف) می‌ماند.
     * ع و ؤ پایانی هم نوشته نمی‌شوند (P پایانی یعنی کسرهٔ اضافه یا ء/ئ که با نشانهٔ "P!" می‌آید).
     */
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
    /** برای هر ک/گ در [keys] می‌گوید چرا این‌طور نوشته شده است. */
    fun kgReasons(keys: String): List<String> = keys.indices.filter { keys[it] in "kgKG" }.map { i ->
        val c = keys[i]
        when (keys.getOrNull(i + 1)) {
            'a', 'U', 'u' -> "«$c»: مصوتِ بعدش ā، o یا u است"
            'A', 'I', 'i' -> "«$c»: مصوتِ بعدش a، e یا i است"
            else -> "«$c»: در پایان واژه و پیش از همخوان K/G نوشته می‌شود (جز آغاز واژه)"
        }
    }

    fun explainRules(
        persian: String, igiAll: Boolean = false, uvDamma: Boolean = true,
        exceptions: Map<String, String> = emptyMap(), maxLines: Int = 10
    ): List<String> {
        val lines = ArrayList<String>()
        val seen = HashSet<String>()
        fun add(l: String) { if (lines.size < maxLines && seen.add(l)) lines.add(l) }
        val words = faWord.findAll(persian).map { it.value }.distinct().toList()
        for (word in words) {
            val canon = canonPersian(word)
            if (exceptions.containsKey(canon)) { add("📌 $word: استثنای شما ← ${exceptions[canon]}"); continue }
            val w = normalizePersian(word).replace("\u0640", "")
            val bare = stripMarks(w)
            ambiguousPairs.entries.firstOrNull { e -> e.value.any { canonPersian(it) == canon } }?.let { e ->
                add("⚠ ${e.value.joinToString(" و ")} هر دو ${e.key} نوشته می‌شوند؛ «$word» را تنها از روی دبیره نمی‌توان تشخیص داد.")
            }
            if (taghyirRe.containsMatchIn(w)) add("$word: تغییر ← tAPwir (استثنا)")
            if (Regex("خ\u064F?و.").containsMatchIn(w)) add("$word: واو معدوله (خوا ← xa ، خوی ← xi ، خو ← xU)")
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
                else add("$word: پایان «گی» ← Gi (برای IGi «شناخت خودکار پسوند ـِگی» را روشن کنید)")
            }
            if (markYe("$word ما", exceptions).contains(YE) || markYe(word, exceptions).contains(YE))
                add("$word: «ی» پس از مصوت پیش از واژهٔ بعد حذف می‌شود و P می‌آید")
            if (w.endsWith("\u0650")) add("$word: کسرهٔ پایانی ← P")
            if ('ئ' in word || 'ء' in word) add("$word: ئ / ء ← P در میانه و پایان واژه (نه در آغاز و میان دو مصوت)")
            if (manSuffix && isManSuffix(bare)) add("$word: پسوند مان ← Iman (لاتین emān)")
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
