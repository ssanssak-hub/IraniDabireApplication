package com.example.persianfontkeyboard

/**
 * تبدیل معکوس: متن دبیره‌ی باستانی را به آوانویسی لاتین و فارسی برمی‌گرداند.
 *
 * جدول معکوس از خودِ مبدل رو‌به‌جلو ساخته می‌شود (هر حرف لاتین و فارسی را تبدیل می‌کنیم و
 * نتیجه را به‌عنوان کلید برعکس می‌گذاریم)؛ پس همیشه با قاعده‌های فعلی تبدیل متن هم‌خوان است
 * و با تغییر جدول‌ها خودکار به‌روز می‌شود.
 *
 * بعضی نشانه‌ها چند خوانش دارند (مثلاً در پهلوی کتابی یک شکل برای w و r و n). این‌ها در خروجی
 * «همهٔ خوانش‌ها» به‌شکل (w/r/n) نشان داده می‌شوند و در خروجی ساده نخستین خوانش می‌آید.
 */
object ScriptReverse {

    data class Result(
        /** آوانویسی لاتین با نخستین خوانشِ هر نشانه. */
        val latin: String,
        /** آوانویسی فارسی با نخستین خوانشِ هر نشانه. */
        val persian: String,
        /** لاتین با همهٔ خوانش‌ها: (a/b). */
        val latinAll: String,
        /** فارسی با همهٔ خوانش‌ها: (ا/ب). */
        val persianAll: String,
        /** تعداد نشانه‌های باستانی که در جدول نبودند و با «؟» نشان داده شدند. */
        val unknown: Int,
        /** آیا حداقل یک نشانه بیش از یک خوانش داشت؟ */
        val ambiguous: Boolean,
        /**
         * معادل دبیره ایرانی (با نخستین خوانشِ هر نشانه). برای پارسی باستان و اوستایی از جدول صریح
         * [IraniDabireh.ancientEquivalent] می‌آید (هر نشانه یک کاراکتر)؛ برای بقیه از خوانش لاتین.
         * در این حالت ā برابر «آ» است. با فونت پیش‌فرض اپلیکیشن نمایش داده شود.
         */
        val irani: String = ""
    )

    private class Reading(val latin: MutableList<String> = ArrayList(), val persian: MutableList<String> = ArrayList())

    private class Table(val map: Map<String, Reading>, val maxLen: Int)

    private val cache = HashMap<AncientScript, Table>()

    // ترتیبِ اولویت: نخستین خوانش «خوانش اصلی» است.
    private val LATIN_CONSONANTS = listOf(
        "ʾ", "ʿ", "b", "p", "t", "θ", "j", "č", "c", "x", "d", "z", "ž", "s", "š", "γ", "f", "q", "k", "g",
        "l", "m", "w", "r", "n", "v", "y", "h", "ḥ", "ṣ", "ṭ"
    )
    private val LATIN_VOWELS = listOf("a", "ā", "i", "ī", "u", "ū", "e", "ē", "o", "ō")
    private val LATIN_DIGRAPHS = listOf("sh", "kh", "gh", "zh", "ch", "th")
    private val PERSIAN_LETTERS = listOf(
        "ا", "آ", "ب", "پ", "ت", "ث", "ج", "چ", "ح", "خ", "د", "ذ", "و", "ر", "ز", "ژ", "س", "ش",
        "ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ک", "گ", "ل", "م", "ن", "ه", "ی", "ء"
    )
    private val CV_VOWELS = listOf("a", "i", "u")

    private fun latinCandidates(script: AncientScript): List<String> {
        val out = ArrayList<String>()
        if (script == AncientScript.OLD_PERSIAN) {
            // شبه‌هجایی: نخست هجاها (ka، di، ...) تا نشانه‌ی هجایی به‌صورت هجا خوانده شود
            for (c in LATIN_CONSONANTS) for (v in CV_VOWELS) out.add(c + v)
            for (c in LATIN_DIGRAPHS) for (v in CV_VOWELS) out.add(c + v)
            out.addAll(LATIN_VOWELS)
            out.addAll(LATIN_CONSONANTS)
        } else if (script.isPhonemic) {
            out.addAll(LATIN_VOWELS)
            out.addAll(LATIN_CONSONANTS)
            out.addAll(LATIN_DIGRAPHS)
        } else {
            // آبجدی: همخوان‌ها نخست، سپس واکه‌ها
            out.addAll(LATIN_CONSONANTS)
            out.addAll(LATIN_VOWELS)
            out.addAll(LATIN_DIGRAPHS)
        }
        return out
    }

    private fun isSingleGlyph(s: String): Boolean {
        if (s.isEmpty() || s.isBlank()) return false
        val n = s.codePointCount(0, s.length)
        return n in 1..2
    }

    private fun table(script: AncientScript): Table = synchronized(cache) {
        cache.getOrPut(script) { buildTable(script) }
    }

    private fun buildTable(script: AncientScript): Table {
        val map = LinkedHashMap<String, Reading>()
        fun add(candidate: String, isPersian: Boolean) {
            val out = try {
                ScriptConverter.convert(candidate, script)
            } catch (_: Exception) {
                return
            }
            // اگر مبدل حرف را بدون تغییر برگرداند (یعنی نشانه‌ای برایش نیست) نادیده می‌گیریم
            if (out == candidate || !isSingleGlyph(out)) return
            val r = map.getOrPut(out) { Reading() }
            val list = if (isPersian) r.persian else r.latin
            if (!list.contains(candidate)) list.add(candidate)
        }
        for (c in latinCandidates(script)) add(c, false)
        // پهلوی کتابی: ' و ´ و ` معادل لاتینِ ה (U+05D4) هستند
        if (script == AncientScript.BOOK_PAHLAVI) for (c in listOf("'", "\u00B4", "`")) add(c, false)
        for (c in PERSIAN_LETTERS) add(c, true)

        // بعضی نشانه‌ها فقط در جدول آموزشی هستند و مبدل به آن‌ها نمی‌رسد؛ از جدول هم خوانش می‌گیریم
        for (e in ScriptConverter.alphabet(script)) {
            if (e.show != null) continue                 // نشانه‌های ترکیبیِ تنها
            val key = e.text
            if (key.isBlank() || map.containsKey(key)) continue
            // حروف مخصوص زبان‌شناسی دبیره ایرانی در هیچ تبدیلی به کار نمی‌روند
            if (script == AncientScript.IRANI && key in IraniDabireh.LINGUISTIC_ONLY) continue
            val r = Reading()
            val l = e.latin.trim()
            val p = e.persian.trim()
            if (l.isNotEmpty() && l != "—") r.latin.addAll(l.split(Regex("[\\s/،,]+")).filter { it.isNotEmpty() && it != "—" })
            if (p.isNotEmpty() && p != "—") r.persian.addAll(p.split(Regex("[\\s/،,]+")).filter { it.isNotEmpty() && it != "—" })
            if (r.latin.isNotEmpty() || r.persian.isNotEmpty()) map[key] = r
        }
        val maxLen = map.keys.maxOfOrNull { it.length } ?: 1
        return Table(map, maxLen)
    }

    private fun joinReadings(list: List<String>, all: Boolean): String = when {
        list.isEmpty() -> "؟"
        !all || list.size == 1 -> list.first()
        else -> "(" + list.take(4).joinToString("/") + ")"
    }

    fun reverse(text: String, script: AncientScript): Result {
        val t = table(script)
        val lat = StringBuilder()
        val per = StringBuilder()
        val latAll = StringBuilder()
        val perAll = StringBuilder()
        val ira = StringBuilder()
        var unknown = 0
        var ambiguous = false

        var i = 0
        while (i < text.length) {
            var matched: Reading? = null
            var matchedLen = 0
            var len = minOf(t.maxLen, text.length - i)
            while (len >= 1) {
                val r = t.map[text.substring(i, i + len)]
                if (r != null) {
                    matched = r
                    matchedLen = len
                    break
                }
                len--
            }
            if (matched != null) {
                // دبیره ایرانی: نخست جدول صریح (پارسی باستان/اوستایی)، سپس نخستین خوانش لاتین
                val glyph = text.substring(i, i + matchedLen)
                val iranPiece = IraniDabireh.ancientEquivalent(script, glyph)
                    ?: matched.latin.firstOrNull()?.let { IraniDabireh.equivalentFor(it) }?.takeIf { it != "—" }
                    ?: "؟"
                // برای خود دبیره ایرانی، نشانه همان است
                ira.append(if (script == AncientScript.IRANI) glyph else iranPiece)
                lat.append(joinReadings(matched.latin, false))
                per.append(joinReadings(matched.persian.ifEmpty { matched.latin }, false))
                latAll.append(joinReadings(matched.latin, true))
                perAll.append(joinReadings(matched.persian.ifEmpty { matched.latin }, true))
                if (matched.latin.size > 1 || matched.persian.size > 1) ambiguous = true
                i += matchedLen
                continue
            }
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val piece = text.substring(i, i + n)
            when {
                cp == 0x103D0 -> {                     // جداکننده‌ی واژه در پارسی باستان
                    lat.append(' '); per.append(' '); latAll.append(' '); perAll.append(' '); ira.append(' ')
                }
                cp in 0x0591..0x05C7 && script == AncientScript.BOOK_PAHLAVI -> {
                    // نشانه‌ی ترکیبیِ بدون پایه: نادیده بگیر
                }
                AncientGlyphs.isAncient(cp) -> {
                    unknown++
                    lat.append('؟'); per.append('؟'); latAll.append('؟'); perAll.append('؟'); ira.append('؟')
                }
                else -> {
                    lat.append(piece); per.append(piece); latAll.append(piece); perAll.append(piece); ira.append(piece)
                }
            }
            i += n
        }
        return Result(
            latin = lat.toString(),
            persian = per.toString(),
            latinAll = latAll.toString(),
            persianAll = perAll.toString(),
            unknown = unknown,
            ambiguous = ambiguous,
            irani = ira.toString()
        )
    }

    /** برای آزمون و نمایش: چند خوانشِ یک نشانه. */
    fun readingsOf(glyph: String, script: AncientScript): Pair<List<String>, List<String>>? =
        table(script).map[glyph]?.let { it.latin.toList() to it.persian.toList() }
}
