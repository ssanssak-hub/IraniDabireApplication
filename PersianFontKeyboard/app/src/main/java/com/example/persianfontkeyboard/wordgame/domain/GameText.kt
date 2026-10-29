package com.example.persianfontkeyboard.wordgame.domain

import java.text.Normalizer

/**
 * ابزارهای متنیِ «بازی واژگان»: شکستن واژه به «حرف‌ها» (واحدهای بازی) و نرمال‌سازی برای مقایسه.
 *
 * اصل‌ها:
 *  ▪ هر حرف = یک نویسهٔ پایه + همهٔ نشانه‌های ترکیبی‌اش (اعراب، نقطه‌های عبری، ZWJ/ZWNJ، کشیده).
 *    پس حرفِ «بَ» یک مهرهٔ بازی است نه دو تا.
 *  ▪ کدپوینت‌های بیرون از BMP (پارسی باستان، میخی، هیروگلیف…) با جفت‌های جانشین (surrogate) درست شمرده می‌شوند.
 *  ▪ مقایسه فقط با [unitKey] انجام می‌شود (ی/ک عربی ≡ فارسی، بی‌اعتنا به ZWNJ و کشیده)، اما برای نمایش
 *    همان متن اصلی حرف نگه داشته می‌شود تا شکل‌دهیِ حروف چسبان در فونت خراب نشود.
 *  ▪ هیچ فهرست زبان/خط/واژه‌ای اینجا نیست؛ فقط قاعده‌های عمومی یونیکد.
 */
object GameText {

    /** نویسه‌های کنترل جهت که هیچ‌وقت جزو حرف نیستند و حذف می‌شوند. */
    private fun isDropped(cp: Int): Boolean =
        cp == 0x200E || cp == 0x200F || cp == 0x061C || cp == 0xFEFF ||
            cp in 0x202A..0x202E || cp in 0x2066..0x2069

    /** آیا این نویسه به حرف پیش از خودش می‌چسبد (نشانهٔ ترکیبی، joiner، کشیده، انتخاب‌گر شکل)؟ */
    fun isAttached(cp: Int): Boolean {
        val t = Character.getType(cp)
        return t == Character.NON_SPACING_MARK.toInt() ||
            t == Character.ENCLOSING_MARK.toInt() ||
            t == Character.COMBINING_SPACING_MARK.toInt() ||
            cp == 0x200C || cp == 0x200D || cp == 0x0640 ||
            cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF
    }

    /**
     * آیا نویسهٔ پایه می‌تواند «حرف» یک واژه باشد؟ حرف‌های یونیکد (Lo/Ll/Lu…) و ناحیهٔ کاربر-خصوصی
     * (پهلوی کتابی بخش دو و فونت‌های بدون یونیکد رسمی) پذیرفته می‌شوند؛ رقم و نشانه‌گذاری نه.
     */
    fun isLetterLike(cp: Int): Boolean =
        Character.isLetter(cp) || Character.getType(cp) == Character.PRIVATE_USE.toInt() ||
            isRecentIranianLetter(cp)

    /**
     * حرف‌های سغدی باستان، سغدی، خوارزمی و الیمایی (یونی‌کد ۱۱ تا ۱۳). اندروید ۱۰ و پایین‌تر این
     * کدها را «تخصیص‌نیافته» می‌شناسد و Character.isLetter برایشان false می‌دهد؛ پس واژه‌ها
     * رد می‌شدند. فونت برنامه گلیف‌هایشان را دارد، پس اینجا صریح به‌عنوان حرف پذیرفته می‌شوند.
     */
    private fun isRecentIranianLetter(cp: Int): Boolean =
        cp in 0x10F00..0x10F1C ||   // سغدی باستان
            cp in 0x10F30..0x10F45 ||   // سغدی
            cp in 0x10FB0..0x10FC4 ||   // خوارزمی
            cp in 0x10FE0..0x10FF6      // الیمایی

    fun hasWhitespace(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /** واژه را به حرف‌ها می‌شکند. ورودی خالی/فقط‌کنترل → فهرست خالی. */
    fun split(word: String?): List<String> {
        if (word.isNullOrEmpty()) return emptyList()
        val s = Normalizer.normalize(word.trim(), Normalizer.Form.NFC)
        val out = ArrayList<StringBuilder>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (isDropped(cp)) continue
            if (isAttached(cp) && out.isNotEmpty()) {
                out[out.size - 1].appendCodePoint(cp)
            } else {
                out.add(StringBuilder().appendCodePoint(cp))
            }
        }
        return out.map { it.toString() }
    }

    /** نویسهٔ پایهٔ یک حرف (کدپوینت اول). */
    fun baseCodePoint(unit: String): Int = if (unit.isEmpty()) 0 else unit.codePointAt(0)

    /** کلید مقایسهٔ یک حرف. */
    fun unitKey(unit: String): String {
        val n = Normalizer.normalize(unit, Normalizer.Form.NFC)
        val sb = StringBuilder(n.length)
        var i = 0
        while (i < n.length) {
            val cp = n.codePointAt(i)
            i += Character.charCount(cp)
            when (cp) {
                0x200C, 0x200D, 0x0640 -> Unit
                0x064A, 0x0649 -> sb.append('ی')   // ي ى → ی
                0x0643 -> sb.append('ک')           // ك → ک
                0x0629 -> sb.append('ه')           // ة → ه
                else -> sb.appendCodePoint(Character.toLowerCase(cp))
            }
        }
        return sb.toString()
    }

    /** متن یک حرف برای نمایش روی مهره‌ی جدا (بدون ZWNJ/ZWJ تا شکل منفرد دیده شود). */
    fun displayUnit(unit: String): String =
        unit.replace("\u200C", "").replace("\u200D", "")

    /** کلید یکتا و پایدار یک واژه؛ برای ذخیرهٔ پیشرفت و ثبت تیک. */
    fun wordKey(term: String?): String = split(term).joinToString("\u001F") { unitKey(it) }

    fun wordKey(units: List<String>): String = units.joinToString("\u001F") { unitKey(it) }

    /** آیا دو دنباله از حرف‌ها (از نظر کلید مقایسه) یکی‌اند؟ */
    fun sameUnits(a: List<String>, b: List<String>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) if (unitKey(a[i]) != unitKey(b[i])) return false
        return true
    }

    /** متن کامل یک دنباله از حرف‌ها، با همان نویسه‌های اصلی (برای شکل‌دهی درست حروف چسبان). */
    fun join(units: List<String>): String = units.joinToString("")
}
