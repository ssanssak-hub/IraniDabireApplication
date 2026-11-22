package com.example.persianfontkeyboard

import android.content.Context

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
    val PRIVATE_RANGE = 0xE000..0xE39E
    val ARABIC_RANGE  = 0xFC8A..0xFDAB

    private const val RLO = '\u202E'
    private const val PDF = '\u202C'

    /** یادداشت زیر نام خط در کیبورد. */
    val NOTE: String
        get() = AppLang.t(
            "دبیره پهلوی با دو نوع فونت نمایش داده می‌شود و دستورمند نیست.",
            "Pahlavi script is shown with two kinds of font and is not rule-based."
        )

    /** واژه‌ای که به ח (U+05D7)، ה (U+05D4) یا ׳ (U+05F3) ختم شده و پس از آن فاصله آمده است. */
    private val FINAL_LETTER_RULE = Regex("([\u05D7\u05D4\u05F3])(?= )")

    /**
     * «قوانین خط پهلوی کتابی» در تبدیل متن: وقتی واژه‌ای به یکی از سه نویسهٔ ח ה ׳ ختم شود و کاربر
     * پس از آن فاصله بزند، در پایان همان واژه نویسهٔ ה به‌طور خودکار افزوده می‌شود.
     * واژهٔ پایانیِ متن تا وقتی فاصله‌ای پس از آن نیامده دست‌نخورده می‌ماند.
     * این تابع روی نتیجهٔ تازهٔ تبدیل اجرا می‌شود، پس با هر بار تبدیل دوباره افزوده نمی‌شود.
     */
    fun applyOrthographyRules(text: String, alternates: Boolean = false): String =
        FINAL_LETTER_RULE.replace(text, "\$1" + (if (alternates) "\u05F3" else "\u05D4"))

    /**
     * «استفاده از حروف جایگزین»: در خروجی تبدیل به پهلوی کتابی، یک‌به‌یک (بدون زنجیره‌ای شدن)
     *  ג ← ץ ، ה ← ׳ ، נ ← ף ، ן ← ״
     */
    private val ALTERNATES: Map<Char, Char> = mapOf(
        '\u05D2' to '\u05E5',
        '\u05D4' to '\u05F3',
        '\u05E0' to '\u05E3',
        '\u05DF' to '\u05F4'
    )

    fun applyAlternates(text: String): String {
        if (text.none { it in ALTERNATES }) return text
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(ALTERNATES[ch] ?: ch)
        return sb.toString()
    }

    /** تنظیم چک‌باکس «استفاده از حروف جایگزین» در صفحهٔ تبدیل متن (پیش‌فرض: خاموش). */
    private const val KEY_ALTERNATES = "book_pahlavi_alt_letters"

    fun alternatesEnabled(context: Context): Boolean =
        context.getSharedPreferences(RULES_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALTERNATES, false)

    /** نویسه‌ای که پس از ח ה ׳ و زدن فاصله افزوده می‌شود: ה، یا اگر حروف جایگزین روشن باشد ׳. */
    fun finalLetter(context: Context): String = if (alternatesEnabled(context)) "\u05F3" else FINAL_LETTER

    /** همان تنظیمی که چک‌باکس «اعمال قوانین خط پهلوی کتابی» در صفحهٔ تبدیل متن ذخیره می‌کند. */
    private const val RULES_PREFS = "converter_prefs"
    private const val KEY_RULES = "book_pahlavi_apply_rules"

    /** نویسه‌ای که پس از ח ה ׳ و زدن فاصله افزوده می‌شود. */
    const val FINAL_LETTER = "\u05D4"

    /** آیا گزینهٔ «اعمال قوانین خط پهلوی کتابی» روشن است؟ */
    fun rulesEnabled(context: Context): Boolean =
        context.getSharedPreferences(RULES_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_RULES, false)

    /** روشن/خاموش‌کردن «اعمال قوانین خط پهلوی کتابی» (همان تنظیم چک‌باکس صفحهٔ تبدیل متن). */
    fun setRulesEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(RULES_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RULES, on).apply()
    }

    /** روشن/خاموش‌کردن «استفاده از حروف جایگزین» (همان تنظیم چک‌باکس صفحهٔ تبدیل متن). */
    fun setAlternatesEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(RULES_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ALTERNATES, on).apply()
    }

    /** آیا این نویسه یکی از ח ה ׳ است (پایان واژه‌ای که با زدن فاصله ה می‌گیرد)؟ */
    fun needsFinalLetter(ch: Char): Boolean = ch == '\u05D7' || ch == '\u05D4' || ch == '\u05F3'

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
