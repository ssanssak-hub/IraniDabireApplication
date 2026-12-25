package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.wordgame.learn.DabirehCore
import java.text.Normalizer
import java.util.Locale

/** یک سطر از جدول آموزشی: خود نشانه، معادل لاتین، معادل فارسی و توضیح کوتاه. */
data class AlphaEntry(
    val cp: Int,
    val latin: String,
    val persian: String,
    val note: String = "",
    /** اگر نشانه از چند نویسه ساخته می‌شود (حرف + نشانه)، دنباله‌ی کامل اینجاست و کپی هم همین است. */
    val seq: String? = null,
    /** فقط برای نمایش در جدول (مثلاً نشانه‌ی ترکیبی روی دایره‌ی نقطه‌چین)؛ کپی همان cp/seq است. */
    val show: String? = null,
    /** اگر پر باشد، پیش از این سطر یک عنوان بخش نشان داده می‌شود. */
    val section: String? = null
) {
    val text: String get() = seq ?: String(Character.toChars(cp))
    val display: String get() = show ?: text
}

/**
 * دبیره‌هایی که فونت برنامه (irani_dAbirI.ttf) برایشان گلیف دارد.
 * rtl: جهت نوشتن؛ history: توضیح کوتاه تاریخی برای صفحه‌ی آموزشی.
 */
enum class AncientScript(
    val title: String,
    val rtl: Boolean,
    val history: String
) {
    OLD_PERSIAN(
        AppLang.t("پارسی باستان (میخی هخامنشی)", "Old Persian (Achaemenid cuneiform)"), false,
        AppLang.t("خط میخی پارسی باستان را معمولاً به زمان داریوش یکم هخامنشی (حدود ۵۲۰ پیش از میلاد) نسبت می‌دهند و بیشتر در سنگ‌نبشته‌های شاهی به کار رفته است. ", "Old Persian cuneiform is usually attributed to the time of Darius I the Achaemenid (about 520 BCE) and was used mostly in royal inscriptions. ") +
                AppLang.t("شبه‌هجایی است: ۳۶ نشانه‌ی آوایی، ۸ واژه‌نگار، یک جداکننده‌ی واژه و چند نشانه‌ی عدد دارد و از چپ به راست نوشته می‌شود. ", "It is semi-syllabic: 36 phonetic signs, 8 logograms, one word divider and several number signs, and it is written left to right.") +
                AppLang.t("واکه‌ی کوتاه a معمولاً در نشانه‌ی همخوان نهفته است: k به‌صورت ka، d به‌صورت da خوانده می‌شود؛ برای همین پس از همخوان، a معمولاً نشانه‌ی جدا نمی‌خواهد. برای i و u فقط بعضی همخوان‌ها نشانه‌ی ویژه دارند: da/di/du، ja/ji، ma/mi/mu، va/vi، ka/ku، ga/gu، ta/tu، na/nu و ra/ru. در دیگر همخوان‌ها، i یا u پس از همخوان با نشانه‌ی واکه‌ی جدا نوشته می‌شود. واکه‌های مستقل a، i و u نشانه‌های جداگانه دارند. این خط املای آواییِ یک‌به‌یک نیست؛ برای لاتین از آوانویسی علمی (مانند š، θ، ç و v) استفاده کنید؛ w، e، o، gh و zh نشانه‌ی مستقل پارسی باستان نیستند.", "The short vowel a is usually inherent in the consonant sign: k is read ka and d is read da; so after a consonant, a usually needs no separate sign. For i and u only some consonants have special signs: da/di/du, ja/ji, ma/mi/mu, va/vi, ka/ku, ga/gu, ta/tu, na/nu and ra/ru. For other consonants, i or u after a consonant is written with a separate vowel sign. The independent vowels a, i and u have their own signs. This script isn't a one-to-one phonetic spelling; for Latin use scholarly transliteration (like š, θ, ç and v); w, e, o, gh and zh are not independent Old Persian signs.")
    ),
    AVESTAN(
        "اوستایی", true,
        AppLang.t("خط اوستایی را در دوره‌ی ساسانی (تقریباً سده‌ی چهارم تا ششم میلادی) برای ثبت دقیق تلفظ متن‌های اوستا ساختند. ", "The Avestan script was created in the Sasanian period (roughly the 4th to 6th century CE) to record the pronunciation of Avestan texts precisely. ") +
                AppLang.t("حرف‌های جداگانه‌ی فراوانی برای واکه‌ها و همخوان‌ها دارد (بیش از پنجاه نشانه) و از راست به چپ نوشته می‌شود.", "It has many separate letters for vowels and consonants (more than fifty signs) and is written right to left.")
    ),
    INSCR_PARTHIAN(
        "پارتی سنگ‌نبشته‌ای", true,
        AppLang.t("پارتی سنگ‌نبشته‌ای از خط‌های برآمده از آرامی است و در دوره‌ی اشکانی و آغاز دوره‌ی ساسانی (برای نمونه سنگ‌نبشته‌ی سه‌زبانه‌ی شاپور یکم) دیده می‌شود. ", "Inscriptional Parthian is a script derived from Aramaic and is seen in the Arsacid period and the beginning of the Sasanian period (for example the trilingual inscription of Shapur I). ") +
                AppLang.t("از راست به چپ نوشته می‌شود و بیشتر همخوان‌ها و چند حرف واکه‌نما را می‌نویسد.", "It is written right to left and writes most consonants and a few vowel-like letters.")
    ),
    INSCR_PAHLAVI(
        "پهلوی سنگ‌نبشته‌ای", true,
        AppLang.t("پهلوی سنگ‌نبشته‌ای (پارسی میانه) در سنگ‌نبشته‌ها و سکه‌های آغاز دوره‌ی ساسانی دیده می‌شود. از آرامی برآمده و از راست به چپ نوشته می‌شود. ", "Inscriptional Pahlavi (Middle Persian) is seen in inscriptions and coins of the early Sasanian period. It derives from Aramaic and is written right to left. ") +
                AppLang.t("در آن چند حرف در نوشتار یکی شده‌اند، ولی این ادغام‌ها در پهلوی زبوری آشکارترند.", "In it several letters have merged in writing, but these mergers are clearer in Psalter Pahlavi.")
    ),
    PSALTER_PAHLAVI(
        "پهلوی زبوری", true,
        AppLang.t("پهلوی زبوری نام خطی است که در بخشی از یک زبور پهلوی کهن (یافت‌شده در تورفان) دیده می‌شود و مسیحیان شرق آن را به کار می‌بردند. ", "Psalter Pahlavi is the name of a script seen in part of an old Pahlavi Psalter (found in Turfan) and used by Eastern Christians. ") +
                AppLang.t("شکلش به سریانی نزدیک است و از راست به چپ نوشته می‌شود. «و، ع، ر» و «م، ق» در آن یکی‌اند و برای «ط» نشانه‌ی جدا ندارد.", "Its shape is close to Syriac and it is written right to left. “w, ʿ, r” and “m, q” are the same in it, and it has no separate sign for “ṭ”.")
    ),
    MANICHAEAN(
        "مانوی", true,
        AppLang.t("مانی (سده‌ی سوم میلادی) این خط را با الهام از خط سریانی برای نوشتن متن‌های دینی مانوی ساخت. ", "Mani (3rd century CE) created this script, inspired by the Syriac script, to write Manichaean religious texts. ") +
                AppLang.t("متن‌های مانوی به پارسی میانه، پارتی و سغدی در آن نوشته شده‌اند. از راست به چپ نوشته می‌شود و برای آواهایی مانند β، γ و ž حرف‌های جداگانه دارد.", "Manichaean texts in Middle Persian, Parthian and Sogdian are written in it. It is written right to left and has separate letters for sounds like β, γ and ž.")
    ),
    IMPERIAL_ARAMAIC(
        AppLang.t("آرامی (امپراتوری)", "Aramaic (Imperial)"), true,
        AppLang.t("آرامی امپراتوری زبان و خط دیوانی هخامنشیان بود و در سراسر شاهنشاهی به کار می‌رفت؛ خط‌های پارتی و پهلوی از آن برآمده‌اند. ", "Imperial Aramaic was the official language and script of the Achaemenids and was used throughout the empire; the Parthian and Pahlavi scripts derive from it. ") +
                AppLang.t("۲۲ حرف دارد، فقط همخوان‌ها را می‌نویسد و از راست به چپ است.", "It has 22 letters, writes only consonants and is right to left.")
    ),
    BOOK_PAHLAVI(
        "پهلوی کتابی", true,
        AppLang.t("پهلوی کتابی خطی پیوسته و برآمده از آرامی است که پارسی میانه را در کتاب‌های دینی و ادبی (بیشتر زرتشتی) با آن می‌نوشتند. ", "Book Pahlavi is a cursive script derived from Aramaic in which Middle Persian was written in religious and literary (mostly Zoroastrian) books. ") +
                AppLang.t("از راست به چپ نوشته می‌شود و چون چند حرف در آن هم‌ریخت شده‌اند (مثلاً یک شکل برای g و d و y و j)، خواندنش دشوار است. ", "It is written right to left and, because several letters have become identical in shape (for example one shape for g, d, y and j), it is hard to read. ") +
                AppLang.t("در این برنامه علاوه بر حرف‌های اصلی، چند حرف ساخته‌شده برای فارسی (ی، گ، خ، ژ، ذ، ه، ح، د، ج، ف) هم از ترکیب یک حرف با یک نشانهٔ نقطه‌ای (یا یک نویسهٔ ویژه) ساخته شده است. ", "In this app, besides the main letters, several constructed letters for Persian (ی، گ، خ، ژ، ذ، ه، ح، د، ج، ف) are also made by combining a letter with a dot mark (or a special character). ") +
                AppLang.t("در «تبدیل متن» به‌طور پیش‌فرض فقط حرف‌های اصلی به کار می‌روند: «خ» با همان حرفی نوشته می‌شود که برای «ء، ا، ه، ح» به کار می‌رود، «ف» با حرف «پ»، «ژ» و «ذ» با حرف «ز» و «ر» با حرف «ل». ", "In “Convert text” by default only the main letters are used: “خ” is written with the same letter used for “ء، ا، ه، ح”, “ف” with the letter “پ”, “ژ” and “ذ” with the letter “ز” and “ر” with the letter “ل”. ") +
                AppLang.t("اگر در «تبدیل متن» گزینهٔ «استفاده از حروف ساخته‌شده» را روشن کنید، به‌جای آن‌ها برای ی، گ، خ، ژ، ذ، ه، ح، د، ج و ف همان حرف‌های ساخته‌شدهٔ جدول (بخش «حرف‌های ساخته‌شده») نوشته می‌شود؛ «ر» همچنان با لامِذ می‌آید. ", "If you turn on the “Use constructed letters” option in “Convert text”, the table's constructed letters (section “Constructed letters”) are written instead for ی، گ، خ، ژ، ذ، ه، ح، د، ج and ف; “ر” still comes with Lamedh. ") +
                AppLang.t("نشانه‌های این دبیره در فونت برنامه روی جای حرف‌های عبری (و نشانه‌های ترکیبی عبری) ساخته شده‌اند؛ پس نویسهٔ عبری واقعی نیستند.", "The signs of this script are built in the app's font on the places of Hebrew letters (and Hebrew combining marks); so they are not real Hebrew characters.") +
                AppLang.t("در این اپلیکیشن تلاش شده هم پهلوی نسخی/کتابی بصورت دستورمند و هم به گونه آزاد پشتیبانی شود گرچه گونه دیتور من. بصورت کامل همه نگاره های نویسه پهلوی نسخی را پشتیبانی نمیکند برای این کار از نشانه های دستی و حالت بی دستور بکار ببرید. در این اپلیکشین پهلوی نسخی با دو گونه نگاره نمایش پاده شده است.", "This app tries to support both Book Pahlavi in a rule-based way and in a free form, although the editor's variant isn't complete. It doesn't fully support every Book Pahlavi glyph; for that, use the manual signs and the rule-free mode. In this app Book Pahlavi is shown with two glyph variants.")
    ),
    OLD_SOGDIAN(
        "سغدی باستان", true,
        AppLang.t("سغدی باستان کهن‌ترین گونهٔ خط سغدی است و در «نامه‌های کهن» (حدود ۳۱۲ تا ۳۱۳ میلادی؛ یافته‌ی اورل استاین نزدیک دون‌هوانگ) و نیز سنگ‌نبشته‌هایی مانند کولتوبه در قزاقستان و دره‌ی سند بالایی دیده می‌شود. ", "Old Sogdian is the oldest variety of the Sogdian script and is seen in the “Ancient Letters” (about 312 to 313 CE; found by Aurel Stein near Dunhuang) and also in inscriptions such as Kultobe in Kazakhstan and the upper Indus valley. ") +
                AppLang.t("از آرامی برآمده و مانند عبری یک آبجد «جدانویس» است: حرف‌ها به هم نمی‌چسبند و از راست به چپ نوشته می‌شود. ", "It derives from Aramaic and, like Hebrew, is a “separate-letter” abjad: letters don't join and it is written right to left. ") +
                AppLang.t("چند حرف (الف، بِت، هِ، نون، صادِ، تاو) شکل پایانیِ ویژه دارند. در یونی‌کد ۲۹ حرف، ۱۰ نشانه‌ی عدد و کسر و یک هزوارش دارد و حروف دال، قاف و طِت در آن نیامده‌اند.", "Several letters (Aleph, Beth, He, Nun, Sadhe, Taw) have a special final form. In Unicode it has 29 letters, 10 number and fraction signs and one heterogram, and the letters Daleth, Qoph and Teth don't appear in it.")
    ),
    SOGDIAN(
        "سغدی", true,
        AppLang.t("خط سغدی از سریانی (و در پایان از آرامی) برآمده و از حدود سده‌ی دوم تا دوازدهم میلادی در آسیای میانه، از مرز ایران تا چین، برای نوشتن زبان سغدی به کار می‌رفت. ", "The Sogdian script derives from Syriac (and ultimately from Aramaic) and from about the 2nd to the 12th century CE was used in Central Asia, from the Iranian border to China, to write the Sogdian language. ") +
                AppLang.t("از راست به چپ نوشته می‌شود؛ حرف‌های اصلی‌اش (۱۷ همخوان) در آغاز، میان و پایان واژه شکل‌های دیگر می‌گیرند و واکه‌ها را با الف، یاء و واو می‌نویسد. ", "It is written right to left; its 17 main consonants take different shapes at the start, middle and end of a word, and it writes vowels with Aleph, Yodh and Waw. ") +
                AppLang.t("بیشتر نشانه‌ها برای واج‌های واکدار و بی‌واک یک حرف‌اند (مثلاً «δ» و «θ» هر دو با لامِذ). ", "Most signs are one letter for voiced and voiceless sounds (for example “δ” and “θ” both with Lamedh). ") +
                AppLang.t("سه گونهٔ اصلی دارد: سغدی کهن، خط سوترا (متن‌های بودایی) و خط شتاب‌نویس. متن‌های بودایی، مانوی و مسیحی، نامه‌ها، سکه‌ها و اسناد (مانند اسناد کوه مُغ) با آن نوشته شده‌اند و دبیره‌ی اویغوری و از آن مغولی از آن برآمده‌اند. ", "It has three main varieties: Old Sogdian, the Sutra script (Buddhist texts) and the cursive script. Buddhist, Manichaean and Christian texts, letters, coins and documents (such as the Mount Mug documents) are written in it, and the Uyghur script and, from it, the Mongolian script derive from it. ") +
                AppLang.t("در یونی‌کد هر حرف یک بار و به شکل جدا ثبت شده و چسباندن حرف‌ها به فونت و موتور نمایش بستگی دارد.", "In Unicode each letter is registered once in separate form, and joining the letters depends on the font and the rendering engine.")
    ),
    CHORASMIAN(
        "خوارزمی", true,
        AppLang.t("خط خوارزمی (کوراسمی) خطی راست‌به‌چپ و برآمده از آرامی امپراتوری است که زبان خوارزمی را در خوارزم (بخش‌هایی از ازبکستان و ترکمنستان امروزی) با آن می‌نوشتند. ", "The Khwarezmian (Chorasmian) script is a right-to-left script derived from Imperial Aramaic in which the Khwarezmian language was written in Khwarezm (parts of today's Uzbekistan and Turkmenistan). ") +
                AppLang.t("نمونه‌های آن بر سکه‌ها، استخوان‌دان‌ها و اسناد چوبی و چرمی (مانند توک‌قلعه) دیده می‌شود و تا سده‌ی هشتم میلادی، تا آمدن خط تازی، به کار می‌رفت. ", "Examples are seen on coins, ossuaries and wooden and leather documents (such as Toprak-Kala) and it was used until the 8th century CE, until the Arabic script arrived. ") +
                AppLang.t("۲۱ حرف و ۷ نشانه‌ی عدد دارد: از ۲۲ حرف آرامی، «طِت، صادِ و قاف» همتایی ندارند و الف و واو هر کدام یک شکل دوم هم دارند. ", "It has 21 letters and 7 number signs: of the 22 Aramaic letters, “Teth, Sadhe and Qoph” have no counterpart, and Aleph and Waw each have a second form. ") +
                AppLang.t("نام سنتی حرف‌های خوارزمی ثبت نشده است؛ نام‌ها در این جدول از همتای آرامی‌شان گرفته شده‌اند.", "The traditional names of the Khwarezmian letters aren't recorded; the names in this table are taken from their Aramaic counterparts.")
    ),
    ELYMAIC(
        "الیمایی", true,
        AppLang.t("خط الیمایی گونه‌ای از خط آرامی است که در شاهک‌نشین الیمایس (خوزستان امروزی) از سده‌ی دوم پیش از میلاد تا آغاز سده‌ی سوم میلادی بر سکه‌ها و سنگ‌نبشته‌ها (مانند تنگ سروک) به کار رفته است. ", "The Elymaic script is a variety of the Aramaic script used on coins and inscriptions (such as Tang-e Sarvak) in the Elymais kingdom (today's Khuzestan) from the 2nd century BCE to the beginning of the 3rd century CE. ") +
                AppLang.t("از آرامی برآمده، یک آبجد راست‌به‌چپ و جدانویس است (حرف‌ها به هم نمی‌چسبند) و هر ۲۲ حرف آرامی را دارد. ", "It derives from Aramaic, is a right-to-left, separate-letter abjad (letters don't join) and has all 22 Aramaic letters. ") +
                AppLang.t("نام اصلی این خط معلوم نیست؛ نام‌های حرف‌ها در این جدول همان نام‌های آرامی‌اند. پیوندواژه‌ی «زین-یود» برای هزوارش در یونی‌کد جدا ثبت شده است.", "The original name of this script is unknown; the letter names in this table are the Aramaic names. The joiner “Zayin-Yodh” for the heterogram is registered separately in Unicode.")
    ),
    IRANI(
        "دبیره ایرانی", false,
        IraniDabireh.HISTORY
    );

    /**
     * آیا تبدیل این دبیره بر پایه‌ی آوا انجام می‌شود؟
     * پارسی باستان شبه‌هجایی است و کاملاً یک‌به‌یک آوایی نیست، ولی نسبت به خط‌های همخوان‌محور
     * (پارتی، پهلوی، آرامی) رفتار آوایی‌تری دارد. اوستایی دقیقاً آوایی است.
     */
    val isPhonemic: Boolean
        get() = this == OLD_PERSIAN || this == AVESTAN
}

/**
 * تبدیل تقریبی متن فارسی یا لاتین به دبیره‌های باستانی.
 *
 * ورودی می‌تواند فارسی، آوانویسی لاتین، یا مخلوط هر دو باشد.
 * دبیره‌های آبجدی (آرامی، پارتی، پهلوی، مانوی) حرف‌به‌حرف و با واکه‌نما تبدیل می‌شوند.
 * پارسی باستان و اوستایی بر پایه‌ی آوا ساخته می‌شوند.
 * این یک تبدیل نمایشی و تقریبی است، نه آوانویسی تاریخیِ دقیق.
 */
object ScriptConverter {

    // ---------------------------------------------------------------------------------
    // جدول حرف‌های سامی
    // ---------------------------------------------------------------------------------

    private val SEM_ORDER = listOf(
        "A", "B", "G", "D", "HE", "W", "Z", "H", "TT", "Y", "K",
        "L", "M", "N", "S", "AY", "P", "SD", "Q", "R", "SH", "T"
    )

    private val SEM_NAME = mapOf(
        "A" to "aleph", "B" to "beth", "G" to "gimel", "D" to "daleth", "HE" to "he",
        "W" to "waw", "Z" to "zayin", "H" to "heth", "TT" to "teth", "Y" to "yodh",
        "K" to "kaph", "L" to "lamedh", "M" to "mem", "N" to "nun", "S" to "samekh",
        "AY" to "ayin", "P" to "pe", "SD" to "sadhe", "Q" to "qoph", "R" to "resh",
        "SH" to "shin", "T" to "taw",
        "J" to "zhayin", "JY" to "jayin", "C" to "jhayin", "GH" to "ghimel", "X" to "xaph", "F" to "fe"
    )

    private val SEM_LATIN = mapOf(
        "A" to "ʾ", "B" to "b", "G" to "g", "D" to "d", "HE" to "h",
        "W" to "w", "Z" to "z", "H" to "ḥ", "TT" to "ṭ", "Y" to "y",
        "K" to "k", "L" to "l", "M" to "m", "N" to "n", "S" to "s",
        "AY" to "ʿ", "P" to "p", "SD" to "ṣ", "Q" to "q", "R" to "r",
        "SH" to "š", "T" to "t",
        "J" to "ž", "JY" to "ǰ", "C" to "č", "GH" to "γ", "X" to "x", "F" to "f"
    )

    private val SEM_PERSIAN = mapOf(
        "A" to "ا", "B" to "ب", "G" to "ج / گ", "D" to "د", "HE" to "ه",
        "W" to "و", "Z" to "ز", "H" to "ح", "TT" to "ط", "Y" to "ی",
        "K" to "ک", "L" to "ل", "M" to "م", "N" to "ن", "S" to "س",
        "AY" to "ع", "P" to "پ / ف", "SD" to "ص / چ", "Q" to "ق", "R" to "ر",
        "SH" to "ش", "T" to "ت",
        "J" to "ژ", "JY" to "ج", "C" to "چ", "GH" to "غ", "X" to "خ", "F" to "ف"
    )

    private val MANICHAEAN_EXTRAS = listOf("J", "JY", "C", "GH", "X", "F")

    /** اگر دبیره‌ای حرف مستقیم نداشته باشد، به نزدیک‌ترین حرف می‌افتیم. */
    private val FALLBACK = mapOf(
        "JY" to "G", "C" to "SD", "J" to "Z", "GH" to "G", "X" to "H", "F" to "P", "TT" to "T",
        // زنجیرهٔ جایگزینی برای دبیره‌هایی که حرف‌های کمتری دارند (سغدی، خوارزمی، ...)
        "SD" to "S", "Q" to "K", "DH" to "D"
    )

    private fun sequential(base: Int): Map<String, Int> =
        SEM_ORDER.withIndex().associate { (i, id) -> id to (base + i) }

    private val TABLE_ARAMAIC: Map<String, Int> = sequential(0x10840)

    private val TABLE_PARTHIAN: Map<String, Int> = sequential(0x10B40)

    private val TABLE_PAHLAVI_INSC: Map<String, Int> = mapOf(
        "A" to 0x10B60, "B" to 0x10B61, "G" to 0x10B62, "D" to 0x10B63, "HE" to 0x10B64,
        "W" to 0x10B65, "Z" to 0x10B66, "H" to 0x10B67, "TT" to 0x10B68, "Y" to 0x10B69,
        "K" to 0x10B6A, "L" to 0x10B6B, "M" to 0x10B6C, "N" to 0x10B6D, "S" to 0x10B6E,
        "AY" to 0x10B65, "P" to 0x10B6F, "SD" to 0x10B70, "Q" to 0x10B6C, "R" to 0x10B65,
        "SH" to 0x10B71, "T" to 0x10B72
    )

    private val TABLE_PAHLAVI_PSALTER: Map<String, Int> = mapOf(
        "A" to 0x10B80, "B" to 0x10B81, "G" to 0x10B82, "D" to 0x10B83, "HE" to 0x10B84,
        "W" to 0x10B85, "Z" to 0x10B86, "H" to 0x10B87, "TT" to 0x10B91, "Y" to 0x10B88,
        "K" to 0x10B89, "L" to 0x10B8A, "M" to 0x10B8B, "N" to 0x10B8C, "S" to 0x10B8D,
        "AY" to 0x10B85, "P" to 0x10B8E, "SD" to 0x10B8F, "Q" to 0x10B8B, "R" to 0x10B85,
        "SH" to 0x10B90, "T" to 0x10B91
    )

    private val TABLE_MANICHAEAN: Map<String, Int> = mapOf(
        "A" to 0x10AC0, "B" to 0x10AC1, "G" to 0x10AC3, "D" to 0x10AC5, "HE" to 0x10AC6,
        "W" to 0x10AC7, "Z" to 0x10AC9, "H" to 0x10ACD, "TT" to 0x10ACE, "Y" to 0x10ACF,
        "K" to 0x10AD0, "L" to 0x10AD3, "M" to 0x10AD6, "N" to 0x10AD7, "S" to 0x10AD8,
        "AY" to 0x10AD9, "P" to 0x10ADB, "SD" to 0x10ADD, "Q" to 0x10ADE, "R" to 0x10AE1,
        "SH" to 0x10AE2, "T" to 0x10AE4,
        "J" to 0x10ACA, "JY" to 0x10ACB, "C" to 0x10ACC, "GH" to 0x10AC4, "X" to 0x10AD1, "F" to 0x10ADC
    )

    // سغدی (U+10F30..): کلیدهای هم‌ارزِ اضافه (D، DH، Q، X، JY، L ...) فقط برای تبدیل متن‌اند.
    private val TABLE_SOGDIAN: Map<String, Int> = mapOf(
        "A" to 0x10F30, "B" to 0x10F31, "G" to 0x10F32, "HE" to 0x10F33, "W" to 0x10F34,
        "Z" to 0x10F35, "H" to 0x10F36, "X" to 0x10F36, "Y" to 0x10F37, "K" to 0x10F38,
        "Q" to 0x10F38, "DH" to 0x10F39, "M" to 0x10F3A, "N" to 0x10F3B, "S" to 0x10F3C,
        "AY" to 0x10F3D, "P" to 0x10F3E, "SD" to 0x10F3F, "JY" to 0x10F3F, "R" to 0x10F40,
        "SH" to 0x10F41, "T" to 0x10F42, "D" to 0x10F42, "TT" to 0x10F42, "F" to 0x10F43,
        "L" to 0x10F44
    )

    // سغدی باستان (U+10F00..): شکل‌های پایانی در تبدیل متن به کار نمی‌روند.
    private val TABLE_OLD_SOGDIAN: Map<String, Int> = mapOf(
        "A" to 0x10F00, "B" to 0x10F02, "G" to 0x10F04, "HE" to 0x10F05, "W" to 0x10F07,
        "Z" to 0x10F08, "H" to 0x10F09, "X" to 0x10F09, "Y" to 0x10F0A, "K" to 0x10F0B,
        "Q" to 0x10F0B, "L" to 0x10F0C, "DH" to 0x10F0C, "M" to 0x10F0D, "N" to 0x10F0E,
        "S" to 0x10F11, "AY" to 0x10F12, "P" to 0x10F14, "SD" to 0x10F15, "JY" to 0x10F15,
        "R" to 0x10F18, "SH" to 0x10F19, "T" to 0x10F1A, "D" to 0x10F1A, "TT" to 0x10F1A
    )

    // خوارزمی (U+10FB0..): طِت، صادِ و قاف ندارد؛ با جایگزینی‌های FALLBACK نوشته می‌شوند.
    private val TABLE_CHORASMIAN: Map<String, Int> = mapOf(
        "A" to 0x10FB0, "B" to 0x10FB2, "G" to 0x10FB3, "D" to 0x10FB4, "HE" to 0x10FB5,
        "W" to 0x10FB6, "Z" to 0x10FB8, "H" to 0x10FB9, "Y" to 0x10FBA, "K" to 0x10FBB,
        "L" to 0x10FBC, "M" to 0x10FBD, "N" to 0x10FBE, "S" to 0x10FBF, "AY" to 0x10FC0,
        "P" to 0x10FC1, "R" to 0x10FC2, "SH" to 0x10FC3, "T" to 0x10FC4
    )

    // الیمایی (U+10FE0..): هر ۲۲ حرف آرامی.
    private val TABLE_ELYMAIC: Map<String, Int> = mapOf(
        "A" to 0x10FE0, "B" to 0x10FE1, "G" to 0x10FE2, "D" to 0x10FE3, "HE" to 0x10FE4,
        "W" to 0x10FE5, "Z" to 0x10FE6, "H" to 0x10FE7, "TT" to 0x10FE8, "Y" to 0x10FE9,
        "K" to 0x10FEA, "L" to 0x10FEB, "M" to 0x10FEC, "N" to 0x10FED, "S" to 0x10FEE,
        "AY" to 0x10FEF, "P" to 0x10FF0, "SD" to 0x10FF1, "Q" to 0x10FF2, "R" to 0x10FF3,
        "SH" to 0x10FF4, "T" to 0x10FF5
    )

    private fun abjadTable(script: AncientScript): Map<String, Int> = when (script) {
        AncientScript.IMPERIAL_ARAMAIC -> TABLE_ARAMAIC
        AncientScript.INSCR_PARTHIAN -> TABLE_PARTHIAN
        AncientScript.INSCR_PAHLAVI -> TABLE_PAHLAVI_INSC
        AncientScript.PSALTER_PAHLAVI -> TABLE_PAHLAVI_PSALTER
        AncientScript.MANICHAEAN -> TABLE_MANICHAEAN
        AncientScript.SOGDIAN -> TABLE_SOGDIAN
        AncientScript.OLD_SOGDIAN -> TABLE_OLD_SOGDIAN
        AncientScript.CHORASMIAN -> TABLE_CHORASMIAN
        AncientScript.ELYMAIC -> TABLE_ELYMAIC
        else -> TABLE_ARAMAIC
    }

    /** حرف فارسی ← حرف سامی (برای دبیره‌های آبجدی) */
    private val PERSIAN_TO_SEM: Map<Char, String> = mapOf(
        'ا' to "A", 'آ' to "A", 'ء' to "A", 'ئ' to "Y", 'ؤ' to "W",
        'ب' to "B", 'پ' to "P", 'ت' to "T", 'ث' to "S", 'ج' to "JY", 'چ' to "C",
        'ح' to "H", 'خ' to "X", 'د' to "D", 'ذ' to "DH", 'ر' to "R", 'ز' to "Z",
        'ژ' to "J", 'س' to "S", 'ش' to "SH", 'ص' to "SD", 'ض' to "SD", 'ط' to "TT",
        'ظ' to "TT", 'ع' to "AY", 'غ' to "GH", 'ف' to "F", 'ق' to "Q", 'ک' to "K",
        'گ' to "G", 'ل' to "L", 'م' to "M", 'ن' to "N", 'و' to "W", 'ه' to "HE", 'ی' to "Y"
    )

    // ---------------------------------------------------------------------------------
    // جدول‌های آوایی (پارسی باستان و اوستایی)
    // ---------------------------------------------------------------------------------

    /** حرف فارسی ← همخوان (شناسه‌های کوچک) */
    private val CONS: Map<Char, String> = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "th", 'ج' to "j", 'چ' to "ch",
        'ح' to "h", 'خ' to "x", 'د' to "d", 'ذ' to "dh", 'ر' to "r", 'ز' to "z",
        'ژ' to "zh", 'س' to "s", 'ش' to "sh", 'ص' to "s", 'ض' to "z", 'ط' to "t",
        'ظ' to "z", 'غ' to "gh", 'ف' to "f", 'ق' to "k", 'ک' to "k", 'گ' to "g",
        'ل' to "l", 'م' to "m", 'ن' to "n"
    )

    private val AV_VOWEL: Map<String, Int> = mapOf(
        "A" to 0x10B00, "AA" to 0x10B01, "E" to 0x10B08, "EE" to 0x10B09,
        "O" to 0x10B0A, "OO" to 0x10B0B, "SCHWA" to 0x10B06,
        "I" to 0x10B0C, "II" to 0x10B0D, "U" to 0x10B0E, "UU" to 0x10B0F
    )

    private val AV_CONS: Map<String, Int> = mapOf(
        "k" to 0x10B10, "x" to 0x10B11, "g" to 0x10B14, "gh" to 0x10B16, "ch" to 0x10B17, "c" to 0x10B17,
        "j" to 0x10B18, "t" to 0x10B19, "th" to 0x10B1A, "d" to 0x10B1B, "dh" to 0x10B1C,
        "p" to 0x10B1E, "f" to 0x10B1F, "b" to 0x10B20, "n" to 0x10B25, "ng" to 0x10B22, "m" to 0x10B28,
        "y" to 0x10B2B, "v" to 0x10B2C, "w" to 0x10B2C, "r" to 0x10B2D, "l" to 0x10B2E, "s" to 0x10B2F,
        "z" to 0x10B30, "sh" to 0x10B31, "zh" to 0x10B32, "h" to 0x10B35, "q" to 0x10B10
    )

    /**
     * [بدون واکه / با «ای» / با «او»]؛ ۰ یعنی نشانه‌ی جدا وجود ندارد.
     * آواهایی که پارسی باستان ندارد به نزدیک‌ترین نشانه می‌افتند (zh→z، gh→g، dh→d، q→k، w→v).
     */
    private fun opSigns(id: String): IntArray {
        val mapped = when (id) {
            "zh" -> "z"; "gh" -> "g"; "dh" -> "d"; "q" -> "k"; "w" -> "v"; "c" -> "ch"
            else -> id
        }
        return when (mapped) {
            "k" -> intArrayOf(0x103A3, 0, 0x103A4)
            "g" -> intArrayOf(0x103A5, 0, 0x103A6)
            "x" -> intArrayOf(0x103A7, 0, 0)
            "ch" -> intArrayOf(0x103A8, 0, 0)
            "j" -> intArrayOf(0x103A9, 0x103AA, 0)
            "t" -> intArrayOf(0x103AB, 0, 0x103AC)
            "d" -> intArrayOf(0x103AD, 0x103AE, 0x103AF)
            "th" -> intArrayOf(0x103B0, 0, 0)
            "p" -> intArrayOf(0x103B1, 0, 0)
            "b" -> intArrayOf(0x103B2, 0, 0)
            "f" -> intArrayOf(0x103B3, 0, 0)
            "n" -> intArrayOf(0x103B4, 0, 0x103B5)
            "m" -> intArrayOf(0x103B6, 0x103B7, 0x103B8)
            "y" -> intArrayOf(0x103B9, 0, 0)
            "v" -> intArrayOf(0x103BA, 0x103BB, 0)
            "r" -> intArrayOf(0x103BC, 0, 0x103BD)
            "l" -> intArrayOf(0x103BE, 0, 0)
            "s" -> intArrayOf(0x103BF, 0, 0)
            "z" -> intArrayOf(0x103C0, 0, 0)
            "sh" -> intArrayOf(0x103C1, 0, 0)
            "ç" -> intArrayOf(0x103C2, 0, 0)
            "h" -> intArrayOf(0x103C3, 0, 0)
            else -> intArrayOf(0, 0, 0)
        }
    }

    private class Tok(val vowel: Boolean, val id: String)

    // ---------------------------------------------------------------------------------
    // API
    // ---------------------------------------------------------------------------------

    /**
     * [simplifyDiphthongs] فقط برای دبیره ایرانی کاربرد دارد: اگر true باشد مصوت‌های مرکب (ei/ey، ai/ay، aw، əw)
     * با همان حالت نوشته‌شده (دو کاراکتر جدا) می‌آیند، نه به‌صورت کاراکتر یگانهٔ E/J/ν/M. پیش‌فرض false است
     * تا بقیهٔ بخش‌های برنامه مثل پیش از این رفتار کنند.
     *
     * [bookBuiltLetters] فقط برای پهلوی کتابی کاربرد دارد: اگر true باشد، به‌جای حرف اصلی هم‌ریخت، حرف‌های ساخته‌شدهٔ
     * جدول آموزشی (ی، گ، خ، ژ، ذ، ه، ح، د، ج، ف) نوشته می‌شوند. پیش‌فرض false است تا رفتار پیشین بماند.
     */
    fun convert(
        text: String,
        script: AncientScript,
        simplifyDiphthongs: Boolean = false,
        bookBuiltLetters: Boolean = false
    ): String {
        if (text.isEmpty()) return ""
        // پهلوی کتابی: اگر کاربر فقط کسره (ِ)، ī، e یا y/Y نوشته باشد، همان‌ها با نویسهٔ ׃ (U+05C3) نشان داده می‌شوند.
        if (script == AncientScript.BOOK_PAHLAVI) bookOnlyKasraLike(text)?.let { return it }
        // حرف‌های دقیق دبیره ایرانی (yˠ ʌ d͡z t͡s ...) فقط در تبدیل لاتین ⇄ ایرانی کاربرد دارند؛
        // برای دبیره‌های دیگر همان حرف معمولی (y، ā، j، č) به کار می‌رود.
        val prepared = prep(if (script == AncientScript.IRANI) text else IraniDabireh.toPlainLatin(text))
        return when (script) {
            AncientScript.OLD_PERSIAN -> convertMixed(
                prepared,
                persian = { renderOldPersian(tokenizePersian(it)) },
                latin = { renderOldPersian(tokenizeLatinPhonemic(it, oldPersian = true)) },
                space = { cp(0x103D0) },
                other = { it.toString() }
            )
            AncientScript.AVESTAN -> convertMixed(
                prepared,
                persian = { renderAvestan(tokenizePersian(it), implicitA = true) },
                latin = { renderAvestan(tokenizeLatinPhonemic(it, oldPersian = false), implicitA = false) },
                space = { " " },
                other = { it.toString() }
            )
            AncientScript.BOOK_PAHLAVI -> convertMixed(
                prepared,
                persian = { bookPersian(it, bookBuiltLetters) },
                latin = { bookLatin(it, bookBuiltLetters) },
                space = { " " },
                other = { it.toString() },
                extraLatin = { it in BOOK_EXTRA_LATIN }
            )
            // دبیره ایرانی: همان قاعده‌ها و گزینه‌های «مبدل خط به خط»
            AncientScript.IRANI -> DabirehCore.convertText(text, simplifyDiphthongs) { IraniDabireh.convert(it, simplifyDiphthongs) }
            else -> convertMixed(
                prepared,
                persian = { convertAbjadPersian(it, script) },
                latin = { convertAbjadLatin(it, script) },
                space = { " " },
                other = { it.toString() }
            )
        }
    }

    /**
     * اگر ورودی فقط از کسره (ِ U+0650)، ī، e، y یا Y (و فاصله) ساخته شده باشد، به‌جای هر یک از آن‌ها
     * نویسهٔ عبری ׃ (U+05C3) برمی‌گردد؛ وگرنه null (تبدیل عادی انجام می‌شود).
     */
    private fun bookOnlyKasraLike(text: String): String? {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        var any = false
        val sb = StringBuilder(nfc.length)
        for (ch in nfc) {
            when {
                ch.isWhitespace() -> sb.append(ch)
                ch == '\u0650' || ch == 'ī' || ch == 'Ī' || ch == 'e' || ch == 'E' || ch == 'y' || ch == 'Y' -> {
                    any = true
                    sb.append('\u05C3')
                }
                else -> return null
            }
        }
        return if (any) sb.toString() else null
    }

    private fun convertMixed(
        text: String,
        persian: (String) -> String,
        latin: (String) -> String,
        space: () -> String,
        other: (Char) -> String,
        extraLatin: (Char) -> Boolean = { false }
    ): String {
        val out = StringBuilder()
        val pWord = StringBuilder()
        val lWord = StringBuilder()
        fun flushP() {
            if (pWord.isNotEmpty()) {
                out.append(persian(pWord.toString()))
                pWord.setLength(0)
            }
        }
        fun flushL() {
            if (lWord.isNotEmpty()) {
                out.append(latin(lWord.toString()))
                lWord.setLength(0)
            }
        }
        for (ch in text) {
            when {
                isMark(ch) || ch == '\u200C' -> continue
                isWordChar(ch) -> {
                    flushL()
                    pWord.append(ch)
                }
                isLatinTokenChar(ch) || extraLatin(ch) -> {
                    flushP()
                    lWord.append(ch)
                }
                else -> {
                    flushP()
                    flushL()
                    if (ch == ' ') out.append(space()) else out.append(other(ch))
                }
            }
        }
        flushP()
        flushL()
        return out.toString()
    }

    private fun prep(text: String): String {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val sb = StringBuilder(nfc.length)
        for (ch in nfc) sb.append(normalize(ch))
        return sb.toString()
    }

    private fun normalize(c: Char): Char = when (c) {
        'ي', 'ى', 'ې' -> 'ی'
        'ك' -> 'ک'
        'ة', 'ۀ' -> 'ه'
        'أ', 'إ', 'ٱ' -> 'ا'
        else -> c
    }

    /** حرف فارسی/عربی یا نشانه‌ی حرکت (نه ارقام و نه نشانه‌های نگارشی) */
    private fun isWordChar(c: Char): Boolean =
        c in '\u0621'..'\u0652' || c == '\u0670' ||
                c == '\u067E' || c == '\u0686' || c == '\u0698' ||
                c == '\u06AF' || c == '\u06A9' || c == '\u06CC' || c == '\u06C0'

    private fun isMark(c: Char): Boolean =
        c in '\u064B'..'\u0652' || c == '\u0670' || c == '\u0640'

    private fun isLatinTokenChar(c: Char): Boolean {
        if (c in 'A'..'Z' || c in 'a'..'z') return true
        if (c == '\'' || c == '’' || c == '\u02BE' || c == '\u02BF' ||
            c == '\u0304' || c == '\u030C' || c == '\u0323'
        ) return true
        return c in "āēīōūəåąčšžθδγβŋʾʿḥṭṣǰçæøÿäöüĀĒĪŌŪƏÅĄČŠŽΘΔΓΒŊḤṬṢÇ"
    }

    private fun cp(code: Int): String = String(intArrayOf(code), 0, 1)

    private fun resolveSem(table: Map<String, Int>, sem: String): Int? {
        var id: String = sem
        repeat(4) {
            table[id]?.let { return it }
            id = FALLBACK[id] ?: return null
        }
        return null
    }

    // ----- پهلوی کتابی (بلوک عبری فونت) -----
    //
    // هر «کلید» یک حرف است و مقدارش رشته‌ی نویسه‌های فونت (یک نویسه یا حرف + نشانه).
    // حرف‌هایی که چند نشانهٔ هم‌شکل دارند (واو سه‌بار، تاو دوبار، سامخ دوبار، گیمل‌ها) فقط با نخستین یا
    // با حرف ساخته‌شده‌ی ساده نوشته می‌شوند. نشانه‌های بی‌نقطه‌ی ✓‌نخورده و نقطه‌دارهای یک‌تکه در تبدیل نیستند.

    /**
     * فقط حرف‌هایی که کاربر ✓ زده در تبدیل می‌آیند. حرف‌های مرکب (حرف + نشانه)، U+05F2 و نشانه‌های ✓‌نخورده
     * به‌طور پیش‌فرض در تبدیل به کار نمی‌روند؛ مگر اینکه گزینهٔ «استفاده از حروف ساخته‌شده» روشن باشد
     * (آن‌وقت [BOOK_BUILT] جای این جدول را برای ی گ خ ژ ذ ه ح د ج ف می‌گیرد). از نشانه‌های هم‌شکل فقط نخستین به کار می‌رود (واو U+05D4، تاو U+05D7، سامخ U+05DD).
     * به‌جای حرف مرکب، حرف اصلی هم‌شکل می‌آید: خ ← الف (مثل ء ا ه ح)، ف ← پ، ژ ← ز، ر ← ل.
     * پس کلیدهای X و F و ZH و R هم‌اکنون به حرف اصلی خودشان می‌روند (X ← U+05D0، F ← پ، ZH ← زَین، R ← لامِذ).
     */
    private val BOOK_LETTERS: Map<String, String> = mapOf(
        "A" to "\u05D0",   // alef: ا ء ' ’
        "H" to "\u05D0",   // ه ح h
        "X" to "\u05D0",   // خ kh x (همان الف؛ حرف مرکب U+05D0 + U+0597 به کار نمی‌رود)
        "B" to "\u05D1",   // bet: ب b
        "G" to "\u05D2",   // گیمل نو (ג): گ g
        "D" to "\u05D2",   // د d
        "J" to "\u05D2",   // ج j
        "Y" to "\u05D2",   // ی y i
        "E" to "\u05C3",   // هِ (هزوارش): e E
        "W" to "\u05D4",   // wāw: و ن ع w v n ‘ ' ´ `
        "Z" to "\u05D5",   // zayin: ز ژ ظ ذ ض z zh ž
        "T" to "\u05D7",   // taw: ت ط t
        "K" to "\u05D9",   // kāp: ک k
        "L" to "\u05DA",   // lāmedh: ل ر l r
        "M" to "\u05DB",   // mēm: م m
        "S" to "\u05DD",   // sāmekh: س ص ث s θ
        "P" to "\u05DE",   // pē: پ ف p f
        "C" to "\u05DF",   // ṣādē: چ c ç
        "SH" to "\u05E0",  // šīn: ش sh š
        "GH" to "\u05E4"   // ghīmēl: غ ق gh q
    )  // توجه: ZH و F کلید جدا ندارند؛ ژ با Z (ز) و ف با P (پ) نوشته می‌شوند

    /**
     * حرف‌های ساخته‌شده (حرف + نشانه) از بخش «حرف‌های ساخته‌شده» جدول آموزشی پهلوی کتابی.
     * فقط وقتی گزینهٔ «استفاده از حروف ساخته‌شده» روشن باشد به‌جای [BOOK_LETTERS] می‌آیند.
     *  ی = U+05D2+U+05C5 | ه ح = U+05D0+U+059B | د = U+05F2 | خ = U+05D0+U+0597 | ج = U+05D2+U+05B4
     *  ژ = U+05D5+U+0592 | گ = U+05D2+U+0594 | ف = U+05DE+U+0597 | ذ = U+05D2+U+0597
     */
    private val BOOK_BUILT: Map<String, String> = mapOf(
        "Y" to "\u05D2\u05C5",
        "H" to "\u05D0\u059B",
        "D" to "\u05F2",
        "X" to "\u05D0\u0597",
        "J" to "\u05D2\u05B4",
        "ZH" to "\u05D5\u0592",
        "G" to "\u05D2\u0594",
        "F" to "\u05DE\u0597",
        "DH" to "\u05D2\u0597"
    )

    /** در حالت حروف ساخته‌شده، این حرف‌های فارسی کلید دیگری می‌گیرند (ژ، ذ و ف دیگر با ز و پ نوشته نمی‌شوند). */
    private val BOOK_PERSIAN_BUILT: Map<Char, String> = mapOf(
        'ژ' to "ZH", 'ذ' to "DH", 'ف' to "F"
    )

    /** همین برای حرف‌های لاتینِ تک‌نویسه. */
    private val BOOK_LATIN_BUILT: Map<Char, String> = mapOf(
        'f' to "F", 'ž' to "ZH", 'ð' to "DH", 'δ' to "DH", 'ḏ' to "DH"
    )

    private fun bookGlyph(key: String, built: Boolean): String? =
        (if (built) BOOK_BUILT[key] else null) ?: BOOK_LETTERS[key]

    private val BOOK_PERSIAN: Map<Char, String> = mapOf(
        'ا' to "A", 'آ' to "A", 'ء' to "A",
        'ه' to "H", 'ح' to "H",
        'ب' to "B", 'پ' to "P", 'ت' to "T", 'ط' to "T",
        'ث' to "S", 'س' to "S", 'ص' to "S",
        'ج' to "J", 'چ' to "C", 'خ' to "X", 'د' to "D",
        'ذ' to "Z", 'ز' to "Z", 'ض' to "Z", 'ظ' to "Z",
        'ن' to "W", 'و' to "W", 'ع' to "W", 'ؤ' to "W", 'ر' to "L",
        'ژ' to "Z", 'ش' to "SH", 'غ' to "GH", 'ق' to "GH", 'ف' to "P",
        'ک' to "K", 'گ' to "G", 'ل' to "L", 'م' to "M", 'ی' to "Y", 'ئ' to "Y", 'إ' to "E"
    )

    private val BOOK_LATIN: Map<Char, String> = mapOf(
        'a' to "A", 'ā' to "A", 'ʾ' to "A", '’' to "A",
        'b' to "B", 'c' to "C", 'ç' to "C", 'č' to "C", 'd' to "D",
        'e' to "E", 'ē' to "E", 'f' to "P", 'g' to "G",
        'γ' to "GH", 'ġ' to "GH", 'ğ' to "GH", 'q' to "GH",
        'h' to "H", 'ḥ' to "H", 'i' to "Y", 'ī' to "Y", 'y' to "Y",
        'j' to "J", 'ǰ' to "J", 'k' to "K", 'l' to "L", 'm' to "M",
        'n' to "W", 'o' to "W", 'ō' to "W", 'u' to "W", 'ū' to "W", 'v' to "W", 'w' to "W", 'r' to "L",
        'ʿ' to "W", '\u2018' to "W", 'ʻ' to "W",
        // ' (U+0027)، ´ (U+00B4) و ` (U+0060) معادل لاتینِ ה (واو، U+05D4)اند
        '\'' to "W", '\u00B4' to "W", '`' to "W",
        'p' to "P", 's' to "S", 'ṣ' to "S", 'θ' to "S", 'š' to "SH",
        't' to "T", 'ṭ' to "T", 'x' to "X", 'z' to "Z", 'ž' to "Z",
        'ẓ' to "Z", 'ż' to "Z", 'ḍ' to "Z", 'ḏ' to "Z", 'ð' to "Z", 'δ' to "Z"
    )

    private const val BOOK_EXTRA_LATIN = "\u2018\u00B4`ʻġğḍẓżḏðĠĞḌẒŻḎÐ"

    private fun bookPersian(word: String, built: Boolean = false): String {
        val sb = StringBuilder()
        for (raw in word) {
            if (isMark(raw)) continue
            val c = normalize(raw)
            val key = (if (built) BOOK_PERSIAN_BUILT[c] else null) ?: BOOK_PERSIAN[c]
            sb.append(if (key == null) raw.toString() else bookGlyph(key, built) ?: raw.toString())
        }
        return sb.toString()
    }

    private fun bookLatin(raw: String, built: Boolean = false): String {
        val s = raw.lowercase(Locale.ROOT)
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val two = if (i + 1 < s.length) s.substring(i, i + 2) else ""
            var key: String? = null
            var n = 1
            when {
                two == "sh" -> { key = "SH"; n = 2 }
                two == "kh" -> { key = "X"; n = 2 }
                two == "gh" -> { key = "GH"; n = 2 }
                two == "zh" -> { key = if (built) "ZH" else "Z"; n = 2 }
                // th و dh (ذ) فقط در حالت حروف ساخته‌شده یک حرف حساب می‌شوند؛ وگرنه t و h جدا می‌مانند
                built && (two == "th" || two == "dh") -> { key = "DH"; n = 2 }
                two == "ch" -> { key = "C"; n = 2 }
                two == "aa" -> { key = "A"; n = 2 }
                two == "ii" -> { key = "Y"; n = 2 }
                two == "ee" -> { key = "E"; n = 2 }
                two == "oo" || two == "uu" -> { key = "W"; n = 2 }
                else -> key = (if (built) BOOK_LATIN_BUILT[ch] else null) ?: BOOK_LATIN[ch]
            }
            // نویسه‌ای که حرف اصلی ندارد همان‌طور که تایپ شده می‌ماند
            if (key != null) sb.append(bookGlyph(key, built) ?: raw.substring(i, i + n))
            i += n
        }
        return sb.toString()
    }

    // ----- دبیره‌های آبجدی -----

    private fun convertAbjadPersian(word: String, script: AncientScript): String {
        val table = abjadTable(script)
        val sb = StringBuilder()
        for (raw in word) {
            if (isMark(raw)) continue
            val c = normalize(raw)
            val sem = PERSIAN_TO_SEM[c]
            if (sem == null) {
                sb.append(raw)
                continue
            }
            val code = resolveSem(table, sem)
            if (code == null) sb.append(c) else sb.appendCodePoint(code)
        }
        return sb.toString()
    }

    private fun convertAbjadLatin(word: String, script: AncientScript): String {
        val table = abjadTable(script)
        val sb = StringBuilder()
        for (sem in tokenizeLatinAbjad(word)) {
            val code = resolveSem(table, sem) ?: continue
            sb.appendCodePoint(code)
        }
        return sb.toString()
    }

    private fun tokenizeLatinAbjad(raw: String): List<String> {
        val s = raw.lowercase(Locale.ROOT)
        val ids = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val two = if (i + 1 < s.length) s.substring(i, i + 2) else ""
            val last = i + 1 >= s.length
            val last2 = i + 2 >= s.length
            when {
                two == "sh" || ch == 'š' -> { ids.add("SH"); i += if (two == "sh") 2 else 1 }
                two == "kh" || ch == 'x' -> { ids.add("X"); i += if (two == "kh") 2 else 1 }
                two == "gh" || ch == 'γ' -> { ids.add("GH"); i += if (two == "gh") 2 else 1 }
                two == "zh" || ch == 'ž' -> { ids.add("J"); i += if (two == "zh") 2 else 1 }
                two == "ch" || ch == 'č' -> { ids.add("C"); i += if (two == "ch") 2 else 1 }
                two == "th" || ch == 'θ' -> { ids.add("T"); i += if (two == "th") 2 else 1 }
                two == "dh" || ch == 'δ' -> { ids.add("DH"); i += if (two == "dh") 2 else 1 }
                ch == 'β' -> { ids.add("B"); i += 1 }
                two == "ph" -> { ids.add("F"); i += 2 }
                two == "aa" || ch == 'ā' -> { ids.add("A"); i += if (two == "aa") 2 else 1 }
                two == "ii" || ch == 'ī' -> { ids.add("Y"); i += if (two == "ii") 2 else 1 }
                two == "uu" || two == "oo" || ch == 'ū' || ch == 'ō' -> {
                    ids.add("W"); i += if (two == "uu" || two == "oo") 2 else 1
                }
                two == "ee" || ch == 'ē' -> { ids.add("Y"); i += if (two == "ee") 2 else 1 }
                ch == 'e' && two == "eh" && last2 -> { ids.add("HE"); i += 2 }
                ch == 'e' && last -> { ids.add("HE"); i += 1 }
                ch == 'a' || ch == 'ʾ' || ch == '\'' || ch == '’' -> { ids.add("A"); i += 1 }
                ch == 'b' -> { ids.add("B"); i += 1 }
                ch == 'c' -> { ids.add("K"); i += 1 }
                ch == 'd' -> { ids.add("D"); i += 1 }
                ch == 'e' -> { ids.add("E"); i += 1 }
                ch == 'f' -> { ids.add("F"); i += 1 }
                ch == 'g' -> { ids.add("G"); i += 1 }
                ch == 'ḥ' -> { ids.add("H"); i += 1 }
                ch == 'h' -> { ids.add("HE"); i += 1 }
                ch == 'i' || ch == 'y' -> { ids.add("Y"); i += 1 }
                ch == 'j' || ch == 'ǰ' -> { ids.add("JY"); i += 1 }
                ch == 'k' -> { ids.add("K"); i += 1 }
                ch == 'l' -> { ids.add("L"); i += 1 }
                ch == 'm' -> { ids.add("M"); i += 1 }
                ch == 'n' -> { ids.add("N"); i += 1 }
                ch == 'o' || ch == 'u' || ch == 'w' || ch == 'v' -> { ids.add("W"); i += 1 }
                ch == 'p' -> { ids.add("P"); i += 1 }
                ch == 'q' -> { ids.add("Q"); i += 1 }
                ch == 'r' -> { ids.add("R"); i += 1 }
                ch == 'ṣ' -> { ids.add("SD"); i += 1 }
                ch == 's' -> { ids.add("S"); i += 1 }
                ch == 'ṭ' -> { ids.add("TT"); i += 1 }
                ch == 't' -> { ids.add("T"); i += 1 }
                ch == 'z' -> { ids.add("Z"); i += 1 }
                ch == 'ʿ' -> { ids.add("AY"); i += 1 }
                else -> i++
            }
        }
        return ids
    }

    // ----- دبیره‌های آوایی -----

    private fun tokenizePersian(word: String): List<Tok> {
        val chars = ArrayList<Char>()
        for (ch in word) {
            val n = normalize(ch)
            if (!isMark(n)) chars.add(n)
        }
        val out = ArrayList<Tok>()
        var i = 0
        while (i < chars.size) {
            val ch = chars[i]
            val nxt = if (i + 1 < chars.size) chars[i + 1] else 0.toChar()
            val prev = out.lastOrNull()
            when (ch) {
                'آ' -> { out.add(Tok(true, "AA")); i++ }
                'ا' -> {
                    // «ای» و «او» فقط در آغاز واژه واکه‌ی بلندند (ایران، اوستا).
                    // در میان واژه معمولاً āya است (خشایار).
                    if (nxt == 'ی' && prev == null) {
                        out.add(Tok(true, "II")); i += 2
                    } else if (nxt == 'و' && prev == null) {
                        out.add(Tok(true, "UU")); i += 2
                    } else {
                        out.add(Tok(true, if (prev == null) "A" else "AA")); i++
                    }
                }
                'و' -> {
                    val silent = i > 0 && chars[i - 1] == 'خ' && nxt == 'ا'
                    if (prev == null || prev.vowel) {
                        out.add(Tok(false, "v")); i++
                    } else if (silent) {
                        i++
                    } else {
                        out.add(Tok(true, "UU")); i++
                    }
                }
                'ی' -> {
                    // «یو» همخوان y + واکه، نه ī + v (داریوش)
                    if (nxt == 'و' || prev == null || prev.vowel) {
                        out.add(Tok(false, "y"))
                    } else {
                        out.add(Tok(true, "II"))
                    }
                    i++
                }
                'ه' -> {
                    val last = i == chars.size - 1
                    out.add(
                        if (last && prev != null && !prev.vowel) Tok(true, "E")
                        else Tok(false, "h")
                    )
                    i++
                }
                'ع', 'ء', 'ئ', 'ؤ' -> i++
                else -> {
                    val id = CONS[ch]
                    if (id != null) out.add(Tok(false, id))
                    i++
                }
            }
        }
        return out
    }

    private fun tokenizeLatinPhonemic(raw: String, oldPersian: Boolean): List<Tok> {
        val s = raw.lowercase(Locale.ROOT)
            .replace("c'", "č")
            .replace("c’", "č")
        val result = ArrayList<Tok>()
        var i = 0
        fun two(): String = if (i + 1 < s.length) s.substring(i, i + 2) else ""
        while (i < s.length) {
            val ch = s[i]
            val t = two()
            when {
                t == "sh" || ch == 'š' -> { result.add(Tok(false, "sh")); i += if (t == "sh") 2 else 1 }
                t == "zh" || ch == 'ž' -> { result.add(Tok(false, "zh")); i += if (t == "zh") 2 else 1 }
                t == "ch" || ch == 'č' -> { result.add(Tok(false, "ch")); i += if (t == "ch") 2 else 1 }
                t == "th" || ch == 'θ' -> { result.add(Tok(false, "th")); i += if (t == "th") 2 else 1 }
                t == "dh" || ch == 'δ' -> { result.add(Tok(false, "dh")); i += if (t == "dh") 2 else 1 }
                t == "gh" || ch == 'γ' -> { result.add(Tok(false, "gh")); i += if (t == "gh") 2 else 1 }
                t == "kh" -> { result.add(Tok(false, "x")); i += 2 }
                t == "ph" -> { result.add(Tok(false, "f")); i += 2 }
                t == "ng" -> { result.add(Tok(false, if (oldPersian) "n" else "ng")); i += 2 }
                t == "aa" || ch == 'ā' -> { result.add(Tok(true, "AA")); i += if (t == "aa") 2 else 1 }
                t == "ii" || ch == 'ī' -> { result.add(Tok(true, "II")); i += if (t == "ii") 2 else 1 }
                t == "uu" || ch == 'ū' -> { result.add(Tok(true, "UU")); i += if (t == "uu") 2 else 1 }
                t == "ee" || ch == 'ē' -> {
                    result.add(Tok(true, if (oldPersian) "I" else "EE"))
                    i += if (t == "ee") 2 else 1
                }
                t == "oo" || ch == 'ō' -> {
                    result.add(Tok(true, if (oldPersian) "U" else "OO"))
                    i += if (t == "oo") 2 else 1
                }
                ch == 'x' -> { result.add(Tok(false, "x")); i++ }
                ch == 'ą' || ch == 'ə' -> { result.add(Tok(true, if (oldPersian) "A" else "SCHWA")); i++ }
                ch == 'a' -> { result.add(Tok(true, "A")); i++ }
                ch == 'i' -> { result.add(Tok(true, "I")); i++ }
                ch == 'u' -> { result.add(Tok(true, "U")); i++ }
                ch == 'e' -> { result.add(Tok(true, if (oldPersian) "I" else "E")); i++ }
                ch == 'o' -> { result.add(Tok(true, if (oldPersian) "U" else "O")); i++ }
                ch == 'ç' || ch == 'ṣ' -> { result.add(Tok(false, if (oldPersian) "ç" else "s")); i++ }
                ch == 'c' -> { result.add(Tok(false, if (oldPersian) "c" else "ch")); i++ }
                ch == 'q' -> { result.add(Tok(false, "k")); i++ }
                ch == 'w' -> { result.add(Tok(false, "v")); i++ }
                ch == 'j' || ch == 'ǰ' -> { result.add(Tok(false, "j")); i++ }
                ch in "bcdfghklmnprstvyz" -> { result.add(Tok(false, ch.toString())); i++ }
                else -> i++
            }
        }
        return result
    }

    private fun renderAvestan(toks: List<Tok>, implicitA: Boolean): String {
        val out = StringBuilder()
        var prevConsonant = false
        for (t in toks) {
            if (!t.vowel) {
                if (implicitA && prevConsonant) out.appendCodePoint(0x10B00)
                val code = AV_CONS[t.id]
                if (code != null) out.appendCodePoint(code)
                prevConsonant = true
            } else {
                out.appendCodePoint(AV_VOWEL[t.id] ?: 0x10B00)
                prevConsonant = false
            }
        }
        return out.toString()
    }

    private fun renderOldPersian(toks: List<Tok>): String {
        val out = StringBuilder()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.vowel) {
                val code = when (t.id) {
                    "I", "II" -> 0x103A1
                    "U", "UU" -> 0x103A2
                    else -> 0x103A0
                }
                out.appendCodePoint(code)
                i++
                continue
            }
            val signs = opSigns(t.id)
            val next = toks.getOrNull(i + 1)
            if (next != null && next.vowel) {
                when (next.id) {
                    "I", "II" -> {
                        if (signs[1] != 0) out.appendCodePoint(signs[1])
                        else {
                            if (signs[0] != 0) out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A1)
                        }
                    }
                    "U", "UU" -> {
                        if (signs[2] != 0) out.appendCodePoint(signs[2])
                        else {
                            if (signs[0] != 0) out.appendCodePoint(signs[0])
                            out.appendCodePoint(0x103A2)
                        }
                    }
                    "AA" -> {
                        if (signs[0] != 0) out.appendCodePoint(signs[0])
                        out.appendCodePoint(0x103A0)
                    }
                    else -> if (signs[0] != 0) out.appendCodePoint(signs[0])
                }
                i += 2
            } else {
                if (signs[0] != 0) out.appendCodePoint(signs[0])
                i++
            }
        }
        return out.toString()
    }

    // ---------------------------------------------------------------------------------
    // جدول آموزشی
    // ---------------------------------------------------------------------------------

    fun alphabet(script: AncientScript): List<AlphaEntry> = when (script) {
        AncientScript.OLD_PERSIAN -> oldPersianAlphabet()
        AncientScript.AVESTAN -> avestanAlphabet()
        AncientScript.MANICHAEAN -> mergedEntries(TABLE_MANICHAEAN, SEM_ORDER + MANICHAEAN_EXTRAS)
        AncientScript.BOOK_PAHLAVI -> bookPahlaviAlphabet()
        AncientScript.IRANI -> IraniDabireh.alphabetEntries()
        AncientScript.OLD_SOGDIAN -> oldSogdianAlphabet()
        AncientScript.SOGDIAN -> sogdianAlphabet()
        AncientScript.CHORASMIAN -> chorasmianAlphabet()
        AncientScript.ELYMAIC -> elymaicAlphabet()
        else -> mergedEntries(abjadTable(script), SEM_ORDER)
    }

    /** حرف‌هایی که در یک دبیره به یک نشانه رسیده‌اند (مثل «و، ع، ر» در پهلوی) در یک سطر می‌آیند. */
    private fun mergedEntries(table: Map<String, Int>, ids: List<String>): List<AlphaEntry> {
        val byCp = LinkedHashMap<Int, MutableList<String>>()
        for (id in ids) {
            val cp = table[id] ?: continue
            byCp.getOrPut(cp) { mutableListOf() }.add(id)
        }
        val result = ArrayList<AlphaEntry>()
        for ((code, group) in byCp) {
            val latin = group.joinToString(" / ") { SEM_LATIN[it] ?: it }
            val persian = group.joinToString(" / ") { SEM_PERSIAN[it] ?: it }
            val note = if (group.size > 1) {
                AppLang.t("یک نشانه برای چند حرف", "One sign for several letters")
            } else {
                SEM_NAME[group[0]] ?: ""
            }
            result.add(AlphaEntry(code, latin, persian, note))
        }
        return result
    }

    /**
     * جدول پهلوی کتابی بر پایهٔ مشخصات خود کاربر: سه بخش (حرف‌های اصلی، حرف‌های ساخته‌شده، نشانه‌های دستی).
     * همهٔ نشانه‌ها نمایش داده می‌شوند، ولی فقط ردیف‌های «✓ در تبدیل» در تبدیل متن به کار می‌روند.
     * U+05C7 (qamats qatan) از آنِ خط عبری است و در جدول نیست.
     * ستون‌ها: لاتین و فارسی = کاربرد حرف؛ توضیح = نام و وضعیت در تبدیل متن.
     */
    private fun bookPahlaviAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String, section: String? = null) {
            e.add(AlphaEntry(code, latin, fa, note, section = section))
        }
        fun mark(code: Int, note: String, section: String? = null) {
            e.add(AlphaEntry(code, "—", "—", note, show = "\u25CC" + String(Character.toChars(code)), section = section))
        }
        val yes = AppLang.t("✓ در تبدیل", "✓ in conversion")
        val no = AppLang.t("در تبدیل نیست", "Not in conversion")

        add(0x05C6, "—", "—", AppLang.t("گیمل ^ دار دوتایی / double gimel ^ — ترکیب دو گیمل ^؛ $no", "Double gimel ^ / double gimel ^ — a combination of two gimel ^; $no"),
            AppLang.t("حرف‌های اصلی (بلوک عبری)", "Main letters (Hebrew block)"))
        add(0x05D0, "h ’ kh x", "ه ح ا ء خ", AppLang.t("اَلِف / aleph — $yes (بدون گزینهٔ «استفاده از حروف ساخته‌شده»، ه ح خ هم با همین حرف نوشته می‌شوند)", "Aleph / aleph — $yes (without the “Use constructed letters” option, ه ح خ are also written with this letter)"))
        add(0x05D1, "b", "ب", AppLang.t("بِت / bet — $yes", "Bet / bet — $yes"))
        add(0x05D2, "g d y j", "گ د ج ی", AppLang.t("گیمِل / gimel — $yes (برای گ د ج ی؛ با گزینهٔ «استفاده از حروف ساخته‌شده»، این چهار حرف به‌جایش حرف ساخته‌شدهٔ خودشان را می‌گیرند؛ با گزینهٔ «استفاده از حروف جایگزین» به‌جای آن ץ نوشته می‌شود)", "Gimel / gimel — $yes (for گ د ج ی; with the “Use constructed letters” option these four letters take their own constructed letter instead; with the “Use alternative letters” option ץ is written instead)"))
        add(0x05D3, "e E", "—", AppLang.t("هِ / hē — فقط در هزوارش‌نویسی؛ ترکیب mn؛ با e/E نشان داده می‌شود؛ $yes", "He / hē — only in heterogram writing; combination mn; shown with e/E; $yes"))
        add(0x05D4, "w v n ‘ ' ´ `", "و ن ع", AppLang.t("واو / wāw — $yes (نخستینِ سه نشانهٔ هم‌شکل؛ «ر» دیگر با این حرف نوشته نمی‌شود، با لامِذ می‌آید؛ نویسه‌های لاتین ' و ´ و ` هم معادل این حرف‌اند)", "Waw / wāw — $yes (the first of three look-alike signs; “ر” is no longer written with this letter, it comes with Lamedh; the Latin characters ' and ´ and ` are equivalent to this letter)"))
        add(0x05F3, "w v n ‘", "و ن ع", AppLang.t("واو / wāw — شکل جایگزین U+05D4 (حالت خوش‌نویسی-هنری)؛ فقط با گزینهٔ «استفاده از حروف جایگزین» در تبدیل می‌آید", "Waw / wāw — alternate form U+05D4 (calligraphic-artistic mode); only comes in conversion with the “Use alternative letters” option"))
        add(0x05D5, "z zh ž", "ز ژ ظ ذ ض", AppLang.t("زَین / zayin — $yes (بدون گزینهٔ «استفاده از حروف ساخته‌شده»، ژ و ذ هم با همین حرف نوشته می‌شوند)", "Zayin / zayin — $yes (without the “Use constructed letters” option, ژ and ذ are also written with this letter)"))
        add(0x05D6, "h", "ه ح", AppLang.t("الف ^ دار / aleph ^ — ویژهٔ ه ح h؛ هم‌ارز U+05D0 + U+059A؛ $no (ترکیب جایش می‌آید)", "Aleph with ^ / aleph ^ — for ه ح h; equivalent to U+05D0 + U+059A; $no (the combination comes in its place)"))
        add(0x05D7, "t", "ت ط", AppLang.t("تاو / taw — $yes (نخستینِ دو نشانهٔ هم‌شکل)", "Taw / taw — $yes (the first of two look-alike signs)"))
        add(0x05D8, "y i", "ی", AppLang.t("گیمل دو نقطه / gimel double dots — هم‌ارز U+05D2 + U+05C5؛ $no (ترکیب جایش می‌آید)", "Gimel with two dots / gimel double dots — equivalent to U+05D2 + U+05C5; $no (the combination comes in its place)"))
        add(0x05D9, "k", "ک", AppLang.t("کاپ / kāp — $yes", "Kap / kāp — $yes"))
        add(0x05DA, "l r", "ل ر", AppLang.t("لامِذ / lāmedh — $yes (ر هم با همین حرف نوشته می‌شود)", "Lamedh / lāmedh — $yes (ر is also written with this letter)"))
        add(0x05DB, "m q", "م ق", AppLang.t("مِم / mēm — $yes (برای م؛ ق و q با غیمِل نوشته می‌شود)", "Mem / mēm — $yes (for م; ق and q are written with Ghimel)"))
        add(0x05DC, "w v n ‘", "و ن ع", AppLang.t("واو / wāw — هم‌شکل U+05D4؛ $no", "Waw / wāw — look-alike of U+05D4; $no"))
        add(0x05DD, "s θ", "س ص ث", AppLang.t("سامِخ / sāmekh — $yes (نخستینِ دو نشانهٔ هم‌شکل)", "Samekh / sāmekh — $yes (the first of two look-alike signs)"))
        add(0x05DE, "p f", "پ ف", AppLang.t("پِ / pē — $yes (بدون گزینهٔ «استفاده از حروف ساخته‌شده»، ف هم با همین حرف نوشته می‌شود)", "Pe / pē — $yes (without the “Use constructed letters” option, ف is also written with this letter)"))
        add(0x05DF, "c ç", "چ", AppLang.t("صادِ / ṣādē — $yes", "Sadhe / ṣādē — $yes"))
        add(0x05F4, "c ç", "چ", AppLang.t("صادِ / ṣādē — شکل جایگزین U+05DF؛ فقط با گزینهٔ «استفاده از حروف جایگزین» در تبدیل می‌آید", "Sadhe / ṣādē — alternate form U+05DF; only comes in conversion with the “Use alternative letters” option"))
        add(0x05E0, "sh š", " ش", AppLang.t("شین کهن / šīn — $yes", "Old Shin / šīn — $yes"))
        add(0x05E1, "t", "ت ط", AppLang.t("تاو / taw — هم‌شکل U+05D7؛ $no", "Taw / taw — look-alike of U+05D7; $no"))
        add(0x05E2, "w v n ‘", "و ن ع", AppLang.t("واو / wāw — هم‌شکل U+05D4؛ $no", "Waw / wāw — look-alike of U+05D4; $no"))
        add(0x05E3, "sh š", "ش", AppLang.t("شین نو / informal šīn — شکل جایگزین U+05E0؛ فقط با گزینهٔ «استفاده از حروف جایگزین» در تبدیل می‌آید", "New Shin / informal šīn — alternate form U+05E0; only comes in conversion with the “Use alternative letters” option"))
        add(0x05E4, "gh q g", "غ ق", AppLang.t("غیمِل / ghīmēl — همان ک / k کهن هم هست؛ $yes (برای غ ق gh q)", "Ghimel / ghīmēl — also the old ک / k; $yes (for غ ق gh q)"))
        add(0x05E5, "g d y j", "گ د ج ی", AppLang.t("گیمِل نو / new gimel — شکل جایگزین U+05D2؛ فقط با گزینهٔ «استفاده از حروف جایگزین» در تبدیل می‌آید", "New Gimel / new gimel — alternate form U+05D2; only comes in conversion with the “Use alternative letters” option"))
        add(0x05E6, "l", "ل", AppLang.t("لامِذ فرعی ۱ / stroked lāmedh — غیررسمی؛ $no", "Secondary Lamedh 1 / stroked lāmedh — informal; $no"))
        add(0x05E7, "s θ", "س ص ث", AppLang.t("سامِخ فرعی / second sāmekh — هم‌شکل سامِخ؛ $no", "Secondary Samekh / second sāmekh — look-alike of Samekh; $no"))
        add(0x05E8, "—", "—", AppLang.t("بی‌نام / unnamed — بدون کاربرد؛ $no", "Unnamed / unnamed — unused; $no"))
        add(0x05E9, "l", "ل", AppLang.t("لامِذ گرده / curled lāmedh — شبیه ل اوستایی؛ غیررسمی؛ $no", "Curled Lamedh / curled lāmedh — like the Avestan ل; informal; $no"))
        add(0x05EA, "l", "ل", AppLang.t("لامِذ خوش‌نویسی / calligraphic lāmedh — غیررسمی؛ $no", "Calligraphic Lamedh / calligraphic lāmedh — informal; $no"))
        add(0x05F0, "l", "ل", AppLang.t("لامِذ فرعی ۲ / stroking lāmedh — غیررسمی، خوش‌نویسی‌گونه؛ $no", "Secondary Lamedh 2 / stroking lāmedh — informal, calligraphic-style; $no"))
        add(0x05C0, "l", "ل", AppLang.t("لامِذ فرعی ۳ / stroked-curled lāmedh — غیررسمی، خوش‌نویسی‌گونه؛ $no", "Secondary Lamedh 3 / stroked-curled lāmedh — informal, calligraphic-style; $no"))
        add(0x05F1, "l", "ل", AppLang.t("لامِذ کهن / old lāmedh — غیررسمی؛ در هزوارش؛ $no", "Old Lamedh / old lāmedh — informal; in heterograms; $no"))
        add(0x05C3, "Y", "إ(ـِ)", AppLang.t("گیمل جدا / separated gimel— کاربرد برای حرف ī؛ همان کسره نقش نمای اضافه است؛ $no", "Separated Gimel / separated gimel— used for the letter ī; the same ezafe marker kasra; $no"))
        e.add(AlphaEntry(0x05F2, "d", "د", AppLang.t("گیمل نو ^ دار / diacritic new gimel — ویژهٔ د d؛ فقط با گزینهٔ «استفاده از حروف ساخته‌شده» در تبدیل می‌آید", "New Gimel with ^ / diacritic new gimel — for د d; only comes in conversion with the “Use constructed letters” option")))

        val opt = AppLang.t("✓ در تبدیل، فقط با گزینهٔ «استفاده از حروف ساخته‌شده»", "✓ in conversion, only with the “Use constructed letters” option")
        fun built(base: Int, mk: Int, latin: String, fa: String, note: String, section: String? = null) {
            val seq = String(Character.toChars(base)) + String(Character.toChars(mk))
            e.add(AlphaEntry(base, latin, fa, note, seq = seq, section = section))
        }
        built(0x05D2, 0x05C5, "y i", "ی", AppLang.t("ی — U+05D2 + U+05C5 (هم‌ارز U+05D8)؛ $opt؛ بدون گزینه، ی با U+05D2 نوشته می‌شود", "ی — U+05D2 + U+05C5 (equivalent to U+05D8); $opt; without the option, ی is written with U+05D2"),
            AppLang.t("حرف‌های ساخته‌شده (حرف + نشانه) — فقط با گزینهٔ «استفاده از حروف ساخته‌شده» در تبدیل متن می‌آیند", "Constructed letters (letter + mark) — only come in text conversion with the “Use constructed letters” option"))
        built(0x05D0, 0x059B, "h", "ه ح", AppLang.t("ه و ح — U+05D0 + U+059B (هم‌ارز U+05D6)؛ $opt؛ بدون گزینه، با U+05D0 نوشته می‌شوند", "ه and ح — U+05D0 + U+059B (equivalent to U+05D6); $opt; without the option, they are written with U+05D0"))
        e.add(AlphaEntry(0x05F2, "d", "د", AppLang.t("د — U+05F2 (یک نویسهٔ یگانه)؛ $opt؛ بدون گزینه، د با U+05D2 نوشته می‌شود", "د — U+05F2 (a single character); $opt; without the option, د is written with U+05D2")))
        built(0x05D0, 0x0597, "kh x", "خ", AppLang.t("خ — U+05D0 + U+0597؛ $opt؛ بدون گزینه، با U+05D0 نوشته می‌شود", "خ — U+05D0 + U+0597; $opt; without the option, it is written with U+05D0"))
        built(0x05D2, 0x05B4, "j", "ج", AppLang.t("ج — U+05D2 + U+05B4؛ $opt؛ بدون گزینه، با U+05D2 نوشته می‌شود", "ج — U+05D2 + U+05B4; $opt; without the option, it is written with U+05D2"))
        built(0x05D5, 0x0592, "zh ž", "ژ", AppLang.t("ژ — U+05D5 + U+0592؛ $opt؛ بدون گزینه، با «ز» (U+05D5) نوشته می‌شود", "ژ — U+05D5 + U+0592; $opt; without the option, it is written with “ز” (U+05D5)"))
        built(0x05D2, 0x0594, "g", "گ", AppLang.t("گ — U+05D2 + U+0594؛ $opt؛ بدون گزینه، با U+05D2 نوشته می‌شود", "گ — U+05D2 + U+0594; $opt; without the option, it is written with U+05D2"))
        built(0x05DE, 0x0597, "f", "ف", AppLang.t("ف — U+05DE + U+0597؛ $opt؛ بدون گزینه، با «پ» (U+05DE) نوشته می‌شود", "ف — U+05DE + U+0597; $opt; without the option, it is written with “پ” (U+05DE)"))
        built(0x05D2, 0x0597, "th dh ð", "ذ", AppLang.t("ذ — U+05D2 + U+0597؛ $opt (در لاتین th و dh و ð)؛ بدون گزینه، با «ز» (U+05D5) نوشته می‌شود", "ذ — U+05D2 + U+0597; $opt (in Latin th and dh and ð); without the option, it is written with “ز” (U+05D5)"))
        // حرف ساخته‌شدهٔ دستی: برای نوشتن آن باید دو حرف ק + מ پشت‌سر هم نوشته شود (با فونت پیش‌فرض اپلیکیشن دیده می‌شود)
        e.add(
            AlphaEntry(
                0x05E7, "—", "—",
                AppLang.t("برای نوشتن این حرف باید این دو حرف را بنویسید: \u05E7 + \u05DE (U+05E7 + U+05DE)؛ $no", "To write this letter you must write these two letters: \u05E7 + \u05DE (U+05E7 + U+05DE); $no"),
                seq = "\u05E7\u05DE"
            )
        )

        mark(0x05BA, AppLang.t("تک نقطه بالا (۱) — U+05BA؛ نشانهٔ ساخت دستی؛ $no", "Single dot above (1) — U+05BA; manual construction mark; $no"), AppLang.t("نشانه‌های دستی برای ساخت حرف‌های نو", "Manual marks for building new letters"))
        mark(0x0597, AppLang.t("تک نقطه بالا (۲) — U+0597؛ نشانهٔ ساخت دستی؛ $no", "Single dot above (2) — U+0597; manual construction mark; $no"))
        mark(0x05B9, AppLang.t("دو نقطه بالا (۱) — U+05B9؛ نشانهٔ ساخت دستی؛ $no", "Two dots above (1) — U+05B9; manual construction mark; $no"))
        mark(0x0594, AppLang.t("دو نقطه بالا (۲) — U+0594؛ نشانهٔ ساخت دستی؛ $no", "Two dots above (2) — U+0594; manual construction mark; $no"))
        mark(0x05A8, AppLang.t("سه نقطه بالا (۱) — U+05A8؛ نشانهٔ ساخت دستی؛ $no", "Three dots above (1) — U+05A8; manual construction mark; $no"))
        mark(0x0592, AppLang.t("سه نقطه بالا (۲) — U+0592؛ نشانهٔ ساخت دستی؛ $no", "Three dots above (2) — U+0592; manual construction mark; $no"))
        mark(0x05BB, AppLang.t("سه نقطه پایین (۱) — U+05BB؛ نشانهٔ ساخت دستی؛ $no", "Three dots below (1) — U+05BB; manual construction mark; $no"))
        mark(0x05A2, AppLang.t("سه نقطه پایین (۲) — U+05A2؛ نشانهٔ ساخت دستی؛ $no", "Three dots below (2) — U+05A2; manual construction mark; $no"))
        mark(0x059A, AppLang.t("کامای پایین (۱) — U+059A؛ نشانهٔ ساخت دستی؛ $no", "Comma below (1) — U+059A; manual construction mark; $no"))
        mark(0x059B, AppLang.t("کامای پایین (۲) — U+059B؛ نشانهٔ ساخت دستی؛ $no", "Comma below (2) — U+059B; manual construction mark; $no"))
        mark(0x05B4, AppLang.t("تک نقطه پایین (۱) — U+05B4؛ نشانهٔ ساخت دستی؛ $no", "Single dot below (1) — U+05B4; manual construction mark; $no"))
        mark(0x05C7, AppLang.t("تک نقطه پایین (۲) — U+05C7؛ نشانهٔ ساخت دستی؛ $no", "Single dot below (2) — U+05C7; manual construction mark; $no"))
        mark(0x05AB, AppLang.t("تک ^ بالا (۱) — U+05AB؛ نشانهٔ ساخت دستی؛ $no", "Single ^ above (1) — U+05AB; manual construction mark; $no"))
        mark(0x05C4, AppLang.t("تک ^ بالا (۲) — U+05C4؛ نشانهٔ ساخت دستی؛ $no", "Single ^ above (2) — U+05C4; manual construction mark; $no"))
        mark(0x05AC, AppLang.t("دو ^ بالا (۱) — U+05AC؛ نشانهٔ ساخت دستی؛ $no", "Double ^ above (1) — U+05AC; manual construction mark; $no"))
        mark(0x05BF, AppLang.t("دو ^ بالا (۲) — U+05BF؛ نشانهٔ ساخت دستی؛ $no", "Double ^ above (2) — U+05BF; manual construction mark; $no"))
        mark(0x05BE, AppLang.t("پیوند کمکی روی خطی— U+05BE؛ نشانهٔ ساخت دستی؛ $no", "Helper link above the line — U+05BE; manual construction mark; $no"))
        mark(0x05B7, AppLang.t("پیوند کمکی زیر خطی— U+05B7؛ نشانهٔ ساخت دستی؛ $no", "Helper link below the line — U+05B7; manual construction mark; $no"))
        return e
    }

    // ---------------------------------------------------------------------------------
    // سغدی باستان، سغدی، خوارزمی، الیمایی
    // نام نویسه‌ها از نام‌های رسمی یونی‌کد و ارزش‌های آوایی از الفبای سغدی و همتای آرامی گرفته شده‌اند.
    // ستون «دبیره ایرانی» خودکار از ستون لاتین ساخته می‌شود.
    // ---------------------------------------------------------------------------------

    private fun cpStr(code: Int): String = String(Character.toChars(code))

    private val SEC_LETTERS: String get() = AppLang.t("حرف‌ها", "Letters")
    private val SEC_FINAL_NOTE: String get() = AppLang.t("شکل پایانی", "Final form")
    private val SEC_MARKS: String get() = AppLang.t("نشانه‌های ترکیبی (روی حرف یا زیر آن می‌نشینند)", "Combining marks (placed on or under a letter)")
    private val SEC_NUMBERS: String get() = AppLang.t("عددها", "Numbers")
    private val SEC_PUNCT: String get() = AppLang.t("نشانه‌های نگارشی", "Punctuation marks")

    private fun oldSogdianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        var first = true
        fun add(code: Int, latin: String, fa: String, note: String, section: String? = null) {
            e.add(AlphaEntry(code, latin, fa, note, section = section))
        }
        fun letter(code: Int, latin: String, fa: String, note: String) {
            add(code, latin, fa, note, if (first) SEC_LETTERS else null)
            first = false
        }
        letter(0x10F00, "ʾ a ā", "ا آ", "اَلِف / aleph")
        letter(0x10F01, "ʾ a ā", "ا آ", AppLang.t("اَلِف پایانی / final aleph — $SEC_FINAL_NOTE", "Final aleph / final aleph — $SEC_FINAL_NOTE"))
        letter(0x10F02, "β b", "ب و", "بِت / beth")
        letter(0x10F03, "β b", "ب و", AppLang.t("بِت پایانی / final beth — $SEC_FINAL_NOTE", "Final beth / final beth — $SEC_FINAL_NOTE"))
        letter(0x10F04, "γ g", "غ گ", "گیمِل / gimel")
        letter(0x10F05, "h", "ه", "هِ / he")
        letter(0x10F06, "h", "ه", AppLang.t("هِ پایانی / final he — $SEC_FINAL_NOTE", "Final he / final he — $SEC_FINAL_NOTE"))
        letter(0x10F07, "w u ū o ō", "و او", "واو / waw")
        letter(0x10F08, "z", "ز", "زَین / zayin")
        letter(0x10F09, "x", "خ", "حِت / heth")
        letter(0x10F0A, "y i ī ē", "ی ای", "یود / yodh")
        letter(0x10F0B, "k", "ک", "کاپ / kaph")
        letter(0x10F0C, "δ θ", "ذ ث", "لامِذ / lamedh")
        letter(0x10F0D, "m", "م", "مِم / mem")
        letter(0x10F0E, "n", "ن", "نون / nun")
        letter(0x10F0F, "n", "ن", AppLang.t("نون پایانی / final nun — $SEC_FINAL_NOTE", "Final nun / final nun — $SEC_FINAL_NOTE"))
        letter(0x10F10, "n", "ن", AppLang.t("نون پایانی با دُم راست / final nun with vertical tail — $SEC_FINAL_NOTE", "Final nun with vertical tail / final nun with vertical tail — $SEC_FINAL_NOTE"))
        letter(0x10F11, "s", "س", "سامِخ / samekh")
        letter(0x10F12, "ʿ", "ع", AppLang.t("عین / ayin — فقط در هزوارش‌های آرامی", "Ayin / ayin — only in Aramaic heterograms"))
        letter(0x10F13, "ʿ", "ع", AppLang.t("عین دیگر / alternate ayin — فقط در هزوارش ʿD", "Alternate ayin / alternate ayin — only in the heterogram ʿD"))
        letter(0x10F14, "p", "پ", "پِ / pe")
        letter(0x10F15, "c", "چ", "صادِ / sadhe")
        letter(0x10F16, "c", "چ", AppLang.t("صادِ پایانی / final sadhe — $SEC_FINAL_NOTE", "Final sadhe / final sadhe — $SEC_FINAL_NOTE"))
        letter(0x10F17, "c", "چ", AppLang.t("صادِ پایانی با دُم راست / final sadhe with vertical tail — $SEC_FINAL_NOTE", "Final sadhe with vertical tail / final sadhe with vertical tail — $SEC_FINAL_NOTE"))
        letter(0x10F18, "r", "ر", AppLang.t("رِش-عین-دالِت / resh-ayin-daleth — یک نشانه برای r و ʿ و d (هزوارش)", "Resh-ayin-daleth / resh-ayin-daleth — one sign for r and ʿ and d (heterogram)"))
        letter(0x10F19, "š sh", "ش", "شین / shin")
        letter(0x10F1A, "t", "ت", "تاو / taw")
        letter(0x10F1B, "t", "ت", "تاو پایانی / final taw — $SEC_FINAL_NOTE")
        letter(0x10F1C, "t", "ت", "تاو پایانی با دُم راست / final taw with vertical tail — $SEC_FINAL_NOTE")

        add(0x10F1D, "1", "یک", "عدد یک / number one", SEC_NUMBERS)
        add(0x10F1E, "2", "دو", "عدد دو / number two")
        add(0x10F1F, "3", "سه", "عدد سه / number three")
        add(0x10F20, "4", "چهار", "عدد چهار / number four")
        add(0x10F21, "5", "پنج", "عدد پنج / number five")
        add(0x10F22, "10", "ده", "عدد ده / number ten")
        add(0x10F23, "20", "بیست", "عدد بیست / number twenty")
        add(0x10F24, "30", "سی", "عدد سی / number thirty")
        add(0x10F25, "100", "صد", "عدد صد / number one hundred")
        add(0x10F26, "½", "نیم", "کسر یک‌دوم / fraction one half")
        add(0x10F27, "ʿD", "—", "پیوندواژه‌ی عین-دالِت / ligature ayin-daleth — هزوارش ʿD", "هزوارش")
        return e
    }

    private fun sogdianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        var first = true
        fun add(code: Int, latin: String, fa: String, note: String, section: String? = null) {
            e.add(AlphaEntry(code, latin, fa, note, section = section))
        }
        fun letter(code: Int, latin: String, fa: String, note: String) {
            add(code, latin, fa, note, if (first) SEC_LETTERS else null)
            first = false
        }
        fun mark(code: Int, note: String, section: String? = null) {
            e.add(AlphaEntry(code, "—", "—", note, show = "\u25CC" + cpStr(code), section = section))
        }
        letter(0x10F30, "ʾ a ā", "ا آ", "اَلِف / aleph — واکه‌ی a، ā یا ə")
        letter(0x10F31, "β b f v", "ب ف و", "بِت / beth")
        letter(0x10F32, "γ x q g", "غ خ ق گ", "گیمِل / gimel")
        letter(0x10F33, "h", "ه", "هِ / he — فقط در پایان واژه (نشانه‌ی a، ā یا بی‌آوا)")
        letter(0x10F34, "w u ū o ō", "و او", "واو / waw")
        letter(0x10F35, "z ž", "ز ژ", "زَین / zayin")
        letter(0x10F36, "x", "خ", "حِت / heth")
        letter(0x10F37, "y i ī ē", "ی ای", "یود / yodh")
        letter(0x10F38, "k g", "ک گ", "کاپ / kaph")
        letter(0x10F39, "δ θ", "ذ ث", "لامِذ / lamedh")
        letter(0x10F3A, "m", "م", "مِم / mem")
        letter(0x10F3B, "n", "ن", "نون / nun")
        letter(0x10F3C, "s", "س", "سامِخ / samekh")
        letter(0x10F3D, "ʿ", "ع", AppLang.t("عین / ayin — فقط در هزوارش‌های آرامی", "Ayin / ayin — only in Aramaic heterograms"))
        letter(0x10F3E, "p b", "پ ب", "پِ / pe")
        letter(0x10F3F, "c č ǰ", "چ ج", "صادِ / sadhe")
        letter(0x10F40, "r", "ر", "رِش-عین / resh-ayin")
        letter(0x10F41, "š sh", "ش", "شین / shin")
        letter(0x10F42, "t d", "ت د", "تاو / taw")
        letter(0x10F43, "f", "ف", "فِت / feth — شکل افزوده‌شده‌ی بِت")
        letter(0x10F44, "l", "ل", "لِش / lesh — «ر قلاب‌دار»")
        add(0x10F45, "š sh", "ش", "شین مستقل / independent shin — نشانه‌ی آوانگار (واژه‌نگار 所 در متن‌های چینی)", "نشانه‌ی آوانگار")

        mark(0x10F46, "نقطه‌ی زیر / dot below — جداسازی حرف‌های همانند و آوانگاری", SEC_MARKS)
        mark(0x10F47, "دو نقطه‌ی زیر / two dots below")
        mark(0x10F48, "نقطه‌ی بالا / dot above")
        mark(0x10F49, "دو نقطه‌ی بالا / two dots above")
        mark(0x10F4A, "خم بالا / curve above")
        mark(0x10F4B, "خم زیر / curve below")
        mark(0x10F4C, "قلاب بالا / hook above")
        mark(0x10F4D, "قلاب زیر / hook below")
        mark(0x10F4E, "قلاب بلند زیر / long hook below")
        mark(0x10F4F, "ر زیر / resh below")
        mark(0x10F50, "خط زیر / stroke below")

        add(0x10F51, "1", "یک", "عدد یک / number one", SEC_NUMBERS)
        add(0x10F52, "10", "ده", "عدد ده / number ten")
        add(0x10F53, "20", "بیست", "عدد بیست / number twenty")
        add(0x10F54, "100", "صد", "عدد صد / number one hundred")

        add(0x10F55, "—", "—", "دو خط عمودی / two vertical bars", SEC_PUNCT)
        add(0x10F56, "—", "—", "دو خط عمودی با نقطه / two vertical bars with dots")
        add(0x10F57, "—", "—", "دایره با نقطه / circle with dot")
        add(0x10F58, "—", "—", "دو دایره با نقطه / two circles with dots")
        add(0x10F59, "—", "—", "نیم‌دایره با نقطه / half circle with dot")
        return e
    }

    /** ردیف جدول از روی شناسه‌ی حرف سامی (SEM_LATIN / SEM_PERSIAN) ساخته می‌شود. */
    private fun semEntry(code: Int, id: String, extra: String = "", section: String? = null): AlphaEntry {
        val name = SEM_NAME[id] ?: ""
        val note = if (extra.isEmpty()) name else "$name — $extra"
        return AlphaEntry(code, SEM_LATIN[id] ?: id, SEM_PERSIAN[id] ?: "—", note, section = section)
    }

    private fun chorasmianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        e.add(semEntry(0x10FB0, "A", section = SEC_LETTERS))
        e.add(AlphaEntry(0x10FB1, "ʾ", "ا", "aleph کوچک / small aleph — شکل پایانی الف"))
        e.add(semEntry(0x10FB2, "B"))
        e.add(semEntry(0x10FB3, "G"))
        e.add(semEntry(0x10FB4, "D"))
        e.add(semEntry(0x10FB5, "HE"))
        e.add(semEntry(0x10FB6, "W"))
        e.add(AlphaEntry(0x10FB7, "w", "و", "waw پیچیده / curled waw — گونه‌ی واو"))
        e.add(semEntry(0x10FB8, "Z"))
        e.add(semEntry(0x10FB9, "H"))
        e.add(semEntry(0x10FBA, "Y"))
        e.add(semEntry(0x10FBB, "K"))
        e.add(semEntry(0x10FBC, "L"))
        e.add(semEntry(0x10FBD, "M"))
        e.add(semEntry(0x10FBE, "N"))
        e.add(semEntry(0x10FBF, "S"))
        e.add(semEntry(0x10FC0, "AY"))
        e.add(semEntry(0x10FC1, "P"))
        e.add(semEntry(0x10FC2, "R"))
        e.add(semEntry(0x10FC3, "SH"))
        e.add(semEntry(0x10FC4, "T"))
        e.add(AlphaEntry(0x10FC5, "1", "یک", "عدد یک / number one", section = SEC_NUMBERS))
        e.add(AlphaEntry(0x10FC6, "2", "دو", "عدد دو / number two"))
        e.add(AlphaEntry(0x10FC7, "3", "سه", "عدد سه / number three"))
        e.add(AlphaEntry(0x10FC8, "4", "چهار", "عدد چهار / number four"))
        e.add(AlphaEntry(0x10FC9, "10", "ده", "عدد ده / number ten"))
        e.add(AlphaEntry(0x10FCA, "20", "بیست", "عدد بیست / number twenty"))
        e.add(AlphaEntry(0x10FCB, "100", "صد", "عدد صد / number one hundred"))
        return e
    }

    private fun elymaicAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        val order = listOf(
            "A", "B", "G", "D", "HE", "W", "Z", "H", "TT", "Y", "K",
            "L", "M", "N", "S", "AY", "P", "SD", "Q", "R", "SH", "T"
        )
        for ((i, id) in order.withIndex()) {
            e.add(semEntry(0x10FE0 + i, id, section = if (i == 0) SEC_LETTERS else null))
        }
        e.add(
            AlphaEntry(
                0x10FF6, "zy", "زی",
                "پیوندواژه‌ی زین-یود / ligature zayin-yodh — هزوارش ZY",
                section = "هزوارش"
            )
        )
        return e
    }

    private fun oldPersianAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(code, latin, fa, note))
        }
        add(0x103A0, "ā,a", "آ،اَ", "واکه")
        add(0x103A1, "i,e", "اِ،ایـ", "واکه")
        add(0x103A2, "u,o", "اُ،او", "واکه")
        add(0x103A3, "ka", "کَ")
        add(0x103A4, "ku", "کُ")
        add(0x103A5, "ga", "گَ")
        add(0x103A6, "gu", "گُ")
        add(0x103A7, "xa", "خَ")
        add(0x103A8, "ca", "چَ")
        add(0x103A9, "ja", "جَ")
        add(0x103AA, "ji", "جِ")
        add(0x103AB, "ta", "تَ")
        add(0x103AC, "tu", "تُ")
        add(0x103AD, "da", "دَ")
        add(0x103AE, "di", "دِ")
        add(0x103AF, "du", "دُ")
        add(0x103B0, "θa", "ثَ")
        add(0x103B1, "pa", "پَ")
        add(0x103B2, "ba", "بَ")
        add(0x103B3, "fa", "فَ")
        add(0x103B4, "na", "نَ")
        add(0x103B5, "nu", "نُ")
        add(0x103B6, "ma", "مَ")
        add(0x103B7, "mi", "مِ")
        add(0x103B8, "mu", "مُ")
        add(0x103B9, "ya", "یَ")
        add(0x103BA, "va", "وَ")
        add(0x103BB, "vi", "وِ")
        add(0x103BC, "ra", "رَ")
        add(0x103BD, "ru", "رُ")
        add(0x103BE, "la", "لَ")
        add(0x103BF, "sa", "سَ")
        add(0x103C0, "za", "زَ")
        add(0x103C1, "ša", "شَ", "نشانه‌ی š")
        add(0x103C2, "ça", "—", "نشانه‌ی ویژه‌ی ç")
        add(0x103C3, "ha", "هَ")
        add(0x103C8, "Auramazdā", "اهورامزدا", "واژه‌نگار")
        add(0x103C9, "Auramazdā (۲)", "اهورامزدا", "واژه‌نگار، شکل دوم")
        add(0x103CA, "Auramazdāha", "اهورامزدا", "واژه‌نگار، حالت اضافی")
        add(0x103CB, "xšāyaθiya", "شاه", "واژه‌نگار")
        add(0x103CC, "dahyāuš", "سرزمین", "واژه‌نگار")
        add(0x103CD, "dahyāuš (۲)", "سرزمین", "واژه‌نگار، شکل دوم")
        add(0x103CE, "baga", "بَغ (خدا)", "واژه‌نگار")
        add(0x103CF, "būmiš", "زمین", "واژه‌نگار")
        add(0x103D0, "·", "فاصله", "جداکننده‌ی واژه")
        add(0x103D1, "۱", "یک", "شماره")
        add(0x103D2, "۲", "دو", "شماره")
        add(0x103D3, "۱۰", "ده", "شماره")
        add(0x103D4, "۲۰", "بیست", "شماره")
        add(0x103D5, "۱۰۰", "صد", "شماره")
        add(0x1E85, "a,ā", "نگاره نادرست 𐎠 در کتیبه خشایار شاه", "واکه")
        add(0x1EF2, "a,ā", "این نویسه تنها یک بار بکار رفته است.", "واکه")
        add(0x1E84, "mu", "گونه ای دیگر از نویسه 𐎸", "گونه ای دیگر از mu")
        add(0x1EA0, "y", "نگاره دیگر واج ی،y در سنگ نبشته بیستون", "واج ی بکار رفته در بیستون")
        add(0x1EA2, ".", "نگاره دیگر واژه جدا کن در سنگ نبشته بیستون", "واژه جدا کن بکار رفته در بیستون")
        return e
    }

    private fun avestanAlphabet(): List<AlphaEntry> {
        val e = ArrayList<AlphaEntry>()
        fun add(code: Int, latin: String, fa: String, note: String = "") {
            e.add(AlphaEntry(code, latin, fa, note))
        }
        add(0x10B00, "a", "اَ", "واکه")
        add(0x10B01, "ā", "آ", "واکه")
        add(0x10B02, "å", "—", "واکه")
        add(0x10B03, "ā̊", "—", "واکه")
        add(0x10B04, "ą", "—", "واکه‌ی خیشومی")
        add(0x10B05, "ą̇", "—", "واکه‌ی خیشومی")
        add(0x10B06, "ə", "—", "واکه")
        add(0x10B07, "ə̄", "—", "واکه")
        add(0x10B08, "e", "اِ / ه‌ی پایانی", "واکه")
        add(0x10B09, "ē", "—", "واکه")
        add(0x10B0A, "o", "—", "واکه")
        add(0x10B0B, "ō", "—", "واکه")
        add(0x10B0C, "i", "اِ", "واکه")
        add(0x10B0D, "ī", "ای", "واکه")
        add(0x10B0E, "u", "اُ", "واکه")
        add(0x10B0F, "ū", "او", "واکه")
        add(0x10B10, "k", "ک / ق")
        add(0x10B11, "x", "خ")
        add(0x10B12, "xʸ", "—")
        add(0x10B13, "xᵛ", "—")
        add(0x10B14, "g", "گ")
        add(0x10B15, "ġ", "—")
        add(0x10B16, "γ", "غ")
        add(0x10B17, "č", "چ")
        add(0x10B18, "ǰ", "ج")
        add(0x10B19, "t", "ت / ط")
        add(0x10B1A, "θ", "ث")
        add(0x10B1B, "d", "د")
        add(0x10B1C, "δ", "ذ")
        add(0x10B1D, "ṯ", "—")
        add(0x10B1E, "p", "پ")
        add(0x10B1F, "f", "ف")
        add(0x10B20, "b", "ب")
        add(0x10B21, "β", "—")
        add(0x10B22, "ŋ", "—")
        add(0x10B23, "ŋʸ", "—")
        add(0x10B24, "ŋᵛ", "—")
        add(0x10B25, "n", "ن")
        add(0x10B26, "ń", "—")
        add(0x10B27, "ṇ", "—")
        add(0x10B28, "m", "م")
        add(0x10B29, "m̨", "—")
        add(0x10B2A, "ẏ", "—")
        add(0x10B2B, "y", "ی (همخوان)")
        add(0x10B2C, "v", "و (همخوان)")
        add(0x10B2D, "r", "ر")
        add(0x10B2E, "l", "ل")
        add(0x10B2F, "s", "س / ص")
        add(0x10B30, "z", "ز / ض / ظ")
        add(0x10B31, "š", "ش")
        add(0x10B32, "ž", "ژ")
        add(0x10B33, "š́", "—")
        add(0x10B34, "ṣ̌", "—")
        add(0x10B35, "h", "ه / ح")
        // حرف نوین اوستایی (روی U+FBCE ساخته شده)؛ فقط در جدول است و تبدیل لاتین ← اوستایی از آن استفاده نمی‌کند
        add(0xFBCE, "y", "ی (همخوان)", "حرف نوین اوستایی برای y")
        return e
    }
}
