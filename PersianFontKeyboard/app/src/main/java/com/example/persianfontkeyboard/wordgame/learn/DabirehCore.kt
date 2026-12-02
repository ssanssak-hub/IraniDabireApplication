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
    fun keysToLatin(keys: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < keys.length) {
            if (keys[i].isWhitespace()) { sb.append(keys[i]); i++; continue }
            var j = i
            while (j < keys.length && !keys[j].isWhitespace()) j++
            sb.append(wordKeysToLatin(keys.substring(i, j)))
            i = j
        }
        return sb.toString()
    }

    private fun wordKeysToLatin(w: String): String {
        if (w == "P") return "o"
        val sb = StringBuilder()
        for ((idx, c) in w.withIndex()) {
            if (c == 'P') {
                if (idx == w.length - 1 && idx > 0) {
                    sb.append(if (isKeyVowel(w[idx - 1])) "-ye" else "-e")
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
        val w = w0.replace("Iy", "E").replace("Uv", "^")
        val sb = StringBuilder()
        var k = 0
        // واو معادله: «خ» آغازین پیش از ا / ُ ← «خو»
        if (w.length > 2 && w[0] == 'x' && (w[1] == 'a' || w[1] == 'U')) { sb.append("خو"); k = 1; if (w[1] == 'U') k = 2 }
        else if (w.startsWith("xio")) { sb.append("خوی"); k = 2 }
        var idx = k
        if (k == 1) { /* پس از «خو» خودِ a را ادامه می‌دهیم */ }
        while (idx < w.length) {
            val c = w[idx]
            val start = idx == 0
            val last = idx == w.length - 1
            when (c) {
                'a' -> sb.append(if (start) "آ" else "ا")
                'A', 'U' -> if (start) sb.append("ا")
                'I' -> if (start) sb.append("ا") else if (last || (idx == w.length - 2 && w[idx + 1] == 'P')) sb.append("ه")
                'u' -> sb.append(if (start) "او" else "و")
                'i' -> sb.append(if (start) "ای" else "ی")
                'E' -> sb.append(if (start) "ای" else "ی")
                '^' -> sb.append(if (start) "او" else "و")
                'P' -> if (last && idx > 0) {
                    val prev = w[idx - 1]
                    if (isKeyVowel(prev) && prev != 'A' && prev != 'U') sb.append("ی") else sb.append("\u0650")
                } else sb.append("ء")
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
    fun persianToKeys(persian: String, zalRule: Boolean = true): String {
        val sb = StringBuilder()
        var i = 0
        val s = persian
        while (i < s.length) {
            if (s[i].isWhitespace()) { sb.append(s[i]); i++; continue }
            var j = i
            while (j < s.length && !s[j].isWhitespace()) j++
            sb.append(persianWordToKeys(s.substring(i, j), zalRule))
            i = j
        }
        return sb.toString()
    }

    private fun persianWordToKeys(raw: String, zalRule: Boolean): String {
        if (raw == "و") return "P"
        val rawNorm = stripMarks(raw)
        val keepZal = !zalRule || zalStems.any { rawNorm.contains(it) }
        val w = normalizePersian(raw).replace("\u0640", "")
        val n = w.length
        val out = ArrayList<String>()
        fun prevLetter(idx: Int): Char? { var k = idx - 1; while (k >= 0 && stripMarks(w[k].toString()).isEmpty()) k--; return if (k >= 0) w[k] else null }
        fun nextLetter(idx: Int): Char? { var k = idx + 1; while (k < n && stripMarks(w[k].toString()).isEmpty()) k++; return if (k < n) w[k] else null }
        var i = 0
        // واو معادله
        if (n > 2 && w[0] == 'خ' && w[1] == 'و') {
            val nx = w[2]
            out.add("x")
            i = 2
            if (nx != 'ا' && nx != 'ی') out.add("U")
        }
        while (i < n) {
            val c = w[i]
            when (c) {
                'آ' -> out.add("a")
                'ا' -> {
                    val nx = if (i + 1 < n) w[i + 1] else null
                    if (i == 0 && nx == 'ی') { out.add("i"); i++ }
                    else if (i == 0 && nx == 'و') { out.add("u"); i++ }
                    else if (i == 0) out.add("A") else out.add("a")
                }
                'أ' -> out.add("A")
                'إ' -> out.add("I")
                'ء' -> out.add("P")
                'ی' -> {
                    val pv = prevLetter(i); val nx = nextLetter(i)
                    val cons = pv == null || (isVowelLetter(pv) && pv != 'ی') || (nx != null && isVowelLetter(nx) && nx != 'ی')
                    out.add(if (cons) "y" else "i")
                }
                'و' -> {
                    val pv = prevLetter(i)
                    out.add(if (pv == null || isVowelLetter(pv)) "V" else "u")
                }
                '\u064E' -> out.add("A")
                '\u0650' -> out.add("I")
                '\u064F' -> out.add("U")
                '\u0651' -> if (out.isNotEmpty()) out.add(out.last())
                '\u0652', '\u0670' -> {}
                'ه' -> {
                    val pv = prevLetter(i)
                    val finalH = i == n - 1 && n > 1 && w != "به" && !isVowelLetter(pv)
                    out.add(if (finalH) "I" else "h")
                }
                'ذ' -> out.add(if (keepZal) "Z" else "z")
                'ب' -> out.add("b"); 'پ' -> out.add("p"); 'ت' -> out.add("t"); 'ج' -> out.add("j")
                'چ' -> out.add("c"); 'خ' -> out.add("x"); 'د' -> out.add("d"); 'ر' -> out.add("r")
                'ز' -> out.add("z"); 'ژ' -> out.add("e"); 'س' -> out.add("s"); 'ش' -> out.add("o")
                'غ' -> out.add("w"); 'ف' -> out.add("f"); 'ق' -> out.add("q"); 'ک' -> out.add("k")
                'گ' -> out.add("g"); 'ل' -> out.add("l"); 'م' -> out.add("m"); 'ن' -> out.add("n")
                else -> if (stripMarks(c.toString()).isNotEmpty()) out.add(c.toString())
            }
            i++
        }
        return applyKaelil(chooseBackFront(out)).joinToString("")
    }

    /** k/g ← k,g یا K,G بر پایهٔ مصوت پسین (وگرنه پیشین). */
    private fun chooseBackFront(keys: List<String>): List<String> {
        val res = keys.toMutableList()
        for (i in res.indices) {
            val k = res[i]
            if (k != "k" && k != "g" && k != "K" && k != "G") continue
            var front = true
            val nx = res.getOrNull(i + 1)?.firstOrNull()
            val pv = res.getOrNull(i - 1)?.firstOrNull()
            val decide: Char? = when {
                nx != null && nx in vowelKeys && nx != 'u' -> nx
                pv != null && pv in vowelKeys && pv != 'u' -> pv
                else -> null
            }
            if (decide != null) front = decide == 'a' || decide == 'U'
            res[i] = if (front) k.lowercase() else k.uppercase()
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
