package com.example.persianfontkeyboard

/**
 * پهلوی کتابی (Book Pahlavi) در فونت برنامه در سه بخش یونی‌کد ساخته شده است:
 *  - بخش یک: U+10BB0 تا U+10BDF (بلوک استاندارد، RTL ذاتی)
 *  - بخش دو: U+E000 تا U+E1DF (بخش کاربر-خصوصی، PUA)
 *  - بخش سه: U+FC92 تا U+FDAB (Arabic Presentation Forms-A، استاندارد، RTL ذاتی)
 * کیبورد این سه بخش را یکپارچه و در یک گروه نشان می‌دهد، به این ترتیب:
 * بخش یک → بخش دو → بخش سه.
 *
 * پهلوی کتابی از راست به چپ نوشته می‌شود. نویسه‌های بخش یک و سه به‌طور پیش‌فرض
 * راست‌به‌چپ‌اند، اما نویسه‌های بخش خصوصی (بخش دو) در یونی‌کد «چپ‌به‌راست» حساب
 * می‌شوند و اگر دست‌کاری نشوند در متن وارونه دیده می‌شوند. پس هنگام درج، هر نویسه‌ی
 * بخش دو با یک جفت RLO/PDF نامرئی راست‌به‌چپ می‌شود و هنگام حذف، همین جفت هم با آن
 * حذف می‌شود. بخش سه نیازی به این کار ندارد چون RTL ذاتی است.
 */
object BookPahlavi {

    val MAIN_RANGE    = 0x10BB0..0x10BDF
    val PRIVATE_RANGE = 0xE000..0xE1DF
    val ARABIC_RANGE  = 0xFC92..0xFDAB

    private const val RLO = '\u202E'
    private const val PDF = '\u202C'

    /** یادداشت زیر نام خط در کیبورد. */
    const val NOTE = "دبیره پهلوی با دو نوع فونت نمایش داده می‌شود و دستورمند نیست."

    fun isPrivatePart(cp: Int): Boolean = cp in PRIVATE_RANGE
    fun isArabicPart(cp: Int): Boolean  = cp in ARABIC_RANGE

    /**
     * متنی که کیبورد باید درج کند.
     * فقط نویسه‌های بخش دو (PUA) با RLO/PDF پیچیده می‌شوند؛
     * بخش یک و بخش سه RTL ذاتی دارند و دست‌نخورده می‌مانند.
     */
    fun forInsert(text: String): String {
        if (text.none { it.code in PRIVATE_RANGE }) return text
        val sb = StringBuilder()
        for (ch in text) {
            if (ch.code in PRIVATE_RANGE) sb.append(RLO).append(ch).append(PDF) else sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * اگر درست پیش از مکان‌نما یک نویسه‌ی راست‌به‌چپ‌شده‌ی بخش دو (PUA) باشد،
     * آغاز آن (RLO) را برمی‌گرداند تا هر سه نویسه با هم حذف شوند؛ وگرنه ‎-1.
     * نویسه‌های بخش یک و سه مثل نویسه‌های عادی یک‌به‌یک حذف می‌شوند.
     */
    fun deleteStart(text: CharSequence, cursor: Int): Int {
        if (cursor >= 3 &&
            text[cursor - 1] == PDF &&
            text[cursor - 2].code in PRIVATE_RANGE &&
            text[cursor - 3] == RLO
        ) return cursor - 3
        return -1
    }
}
