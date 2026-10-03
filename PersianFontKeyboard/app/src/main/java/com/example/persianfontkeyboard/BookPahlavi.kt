package com.example.persianfontkeyboard

/**
 * پهلوی کتابی (Book Pahlavi) در فونت برنامه در دو بخش یونی‌کد ساخته شده است:
 *  - بخش یک: U+10BB0 تا U+10BDF
 *  - بخش دو: U+E000 تا U+E1DF (بخش کاربر-خصوصی)
 * کیبورد این دو بخش را یکپارچه و در یک گروه نشان می‌دهد.
 *
 * پهلوی کتابی از راست به چپ نوشته می‌شود. نویسه‌های بخش یک به‌طور پیش‌فرض
 * راست‌به‌چپ‌اند، اما نویسه‌های بخش خصوصی در یونی‌کد «چپ‌به‌راست» حساب می‌شوند و
 * اگر دست‌کاری نشوند در متن وارونه دیده می‌شوند. پس هنگام درج، هر نویسه‌ی بخش دو با
 * یک جفت RLO/PDF نامرئی راست‌به‌چپ می‌شود و هنگام حذف، همین جفت هم با آن حذف می‌شود.
 */
object BookPahlavi {

    val MAIN_RANGE = 0x10BB0..0x10BDF
    val PRIVATE_RANGE = 0xE000..0xE1DF

    private const val RLO = '\u202E'
    private const val PDF = '\u202C'

    /** یادداشت زیر نام خط در کیبورد. */
    const val NOTE = "دبیره پهلوی با دو نوع  فونت نمایش داده می‌شود."

    fun isPrivatePart(cp: Int): Boolean = cp in PRIVATE_RANGE

    /** متنی که کیبورد باید درج کند: نویسه‌های بخش دو راست‌به‌چپ می‌شوند. */
    fun forInsert(text: String): String {
        if (text.none { it.code in PRIVATE_RANGE }) return text
        val sb = StringBuilder()
        for (ch in text) {
            if (ch.code in PRIVATE_RANGE) sb.append(RLO).append(ch).append(PDF) else sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * اگر درست پیش از مکان‌نما یک نویسه‌ی راست‌به‌چپ‌شده‌ی بخش دو باشد، آغاز آن (RLO) را
     * برمی‌گرداند تا هر سه نویسه با هم حذف شوند؛ وگرنه ‎-1.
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
