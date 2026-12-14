package com.example.persianfontkeyboard.glyphrender

/**
 * بخش «خالص» موتور رندر حروف (بدون وابستگی به اندروید؛ تست واحد دارد):
 * پاک‌سازی نویسه‌های کنترل جهت، تقسیم واژه به «حرف» (خوشهٔ نویسه) و تشخیص جهت اجرای متن.
 *
 * یک «حرف» = یک نویسه + همهٔ نشانه‌های ترکیبی (اعراب، نقطه‌های پهلوی کتابی روی بلوک عبری و …)
 * و نویسه‌های اتصال (ZWJ / ZWNJ) و انتخابگرهای شکل (VS) که به آن چسبیده‌اند.
 */
object GlyphClusters {

    /** یک حرف: بازهٔ نویسه‌ها در متن پاک‌شده (اندیس UTF-16؛ [start] شامل، [end] غیرشامل). */
    class Cluster(val start: Int, val end: Int, val text: String)

    /** نویسه‌های کنترل جهت و نشانه‌های نامرئی که شکلی ندارند و باید پیش از رندر حذف شوند. */
    fun isIgnorable(cp: Int): Boolean =
        cp == 0x200E || cp == 0x200F ||            // LRM / RLM
            cp in 0x202A..0x202E ||                // LRE RLE PDF LRO RLO
            cp in 0x2066..0x2069 ||                // LRI RLI FSI PDI
            cp == 0x061C ||                        // ALM
            cp == 0xFEFF                           // BOM / ZWNBSP

    /** متن را از نویسه‌های کنترل جهت پاک و فاصله‌های دو سر را برمی‌دارد. */
    fun clean(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (!isIgnorable(cp)) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString().trim()
    }

    /** نشانه‌ای که به نویسهٔ پیش از خود می‌چسبد (حرف جدا نیست). */
    fun isAttaching(cp: Int): Boolean {
        if (cp == 0x200D || cp == 0x200C) return true                  // ZWJ / ZWNJ
        if (cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF) return true // انتخابگر شکل
        return when (Character.getType(cp)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt() -> true
            else -> false
        }
    }

    fun isSpace(cp: Int): Boolean = Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    /**
     * [text] باید پیش‌تر با [clean] پاک شده باشد. فاصله‌ها حرف حساب نمی‌شوند (در خروجی نیستند)،
     * ولی بازهٔ حرف‌ها همچنان به اندیس‌های متن اصلی اشاره می‌کند.
     */
    fun split(text: String): List<Cluster> {
        val out = ArrayList<Cluster>()
        var i = 0
        var curStart = -1
        var curEnd = -1
        fun flush() {
            if (curStart >= 0) out.add(Cluster(curStart, curEnd, text.substring(curStart, curEnd)))
            curStart = -1
            curEnd = -1
        }
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            when {
                isSpace(cp) -> flush()
                isAttaching(cp) && curStart >= 0 -> curEnd = i + n
                else -> {
                    flush()
                    curStart = i
                    curEnd = i + n
                }
            }
            i += n
        }
        flush()
        return out
    }

    /** مثل قاعدهٔ پیش‌فرض Paint/TextView: جهت را نخستین نویسهٔ «قوی» تعیین می‌کند. */
    fun firstStrongRtl(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.getDirectionality(cp)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                else -> {}
            }
            i += Character.charCount(cp)
        }
        return false
    }

    /** واژه‌های یک متن (جداشده با فاصله و سطر نو). */
    fun words(text: String): List<String> =
        clean(text).split(Regex("\\s+")).filter { it.isNotBlank() }

    /** آیا متن فقط نویسه‌های لاتین (و نشانه‌گذاری/عدد) دارد؟ */
    fun looksLatin(text: String): Boolean {
        var letters = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetter(cp)) {
                if (Character.UnicodeScript.of(cp) != Character.UnicodeScript.LATIN) return false
                letters++
            }
            i += Character.charCount(cp)
        }
        return letters > 0
    }

    /** آیا متن نویسه‌های فارسی/عربی دارد و بقیهٔ حرف‌هایش لاتین نیست؟ */
    fun looksPersianArabic(text: String): Boolean {
        var arabic = 0
        var other = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetter(cp)) {
                if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC) arabic++ else other++
            }
            i += Character.charCount(cp)
        }
        return arabic > 0 && other == 0
    }
}
