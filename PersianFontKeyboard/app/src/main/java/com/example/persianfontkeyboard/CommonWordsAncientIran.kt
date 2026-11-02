package com.example.persianfontkeyboard

/**
 * واژگان کاربردی هشت دبیره که در فهرست اصلی واژه نداشتند:
 * پارسی باستان (میخی، ۱۰۰ واژه)، مانوی، پارتی سنگ‌نبشته‌ای، پهلوی سنگ‌نبشته‌ای (پارسی میانه/پارتی)
 * و چهار دبیرهٔ سامی‌تبار ایرانی (سغدی باستان، سغدی، خوارزمی و الیمایی).
 *
 * ▪ مانوی، پارتی و پهلوی سنگ‌نبشته‌ای: «input» نوشتار همخوانیِ لاتین با نشانه‌های ʾ، y، w است (بدون a و e و o؛
 *   مبدل a را الف می‌گیرد) و «latin» خوانش پارسی میانه یا پارتی. هزوارش‌ها (مثل MLKʾ) نیامده‌اند.
 *   در پارتی و پهلوی سنگ‌نبشته‌ای حرف‌های x، č، f، ž و γ نشانهٔ جدا ندارند و به نزدیک‌ترین حرف می‌افتند.
 *   املا تقریبی و آموزشی است و با واژه‌نامه‌های مکنزی و بویس باید سنجیده شود.
 *
 * ▪ پارسی باستان: «input» و «latin» هر دو آوانگاریِ علمیِ سنگ‌نبشته‌های هخامنشی‌اند (š، θ، ç، č، ā، ī، ū)
 *   و ScriptConverter آن را به نشانه‌های میخی (U+103A0 تا U+103C3) تبدیل می‌کند. ā با نشانهٔ «a» پس از همخوان
 *   و ai/au با نشانهٔ i/u نوشته می‌شود. «latin» شکل ریشه/حالتِ آمده در سنگ‌نبشته است
 *   (مثلاً būmiš حالت فاعلی، xšaçam حالت مفعولی) و در «meaning» معنی فارسی آمده است.
 *   واژه‌ها از واژگان کنت (Kent، Old Persian) و سنگ‌نبشته‌های داریوش و خشایارشا (DB، DNa، XPh) برداشته شده‌اند.
 *
 * ▪ «input» نوشتار همخوانیِ لاتین است (همان که ScriptConverter به نشانه‌های دبیره تبدیل می‌کند)؛
 *   چون این دبیره‌ها آبجدی‌اند، واکه‌ها در آن نیامده‌اند (مثلاً βγ = βāγ).
 * ▪ «latin» خوانش/آوانویسی برای نمایش است و «meaning» معنی فارسی.
 * ▪ املای این واژه‌ها تقریبی و آموزشی است و برای کار پژوهشی باید با منابع تخصصی سنجیده شود.
 * ▪ واژه‌های افزوده‌شده در نسخهٔ ۲ بذر دیکشنری از منابع زیر برداشته شده‌اند:
 *   سغدی: واژه‌نامهٔ سغدی (قریب؛ و گزیدهٔ «A Compendious Sogdian Dictionary»)؛ شناسهٔ «βγpʾwr» از ویکی‌واژه.
 *   خوارزمی: هزوارش‌های آرامیِ ŠNT («سال»، خوانده‌شده sarδ)، MLKʾ («شاه») و NPŠY («خود»، xudāk) که در
 *   نوشته‌های خط خوارزمی به‌کار رفته‌اند (مکنزی).
 *   الیمایی: افسانهٔ سکهٔ کامناسکیرس اُرُد، «kbnškyr wrwd MLKʾ BR wrwd MLKʾ» (هنینگ ۱۹۵۲).
 *   سغدی باستان: همان واژه‌های هستهٔ سغدی با املای دبیرهٔ کهن.
 */
object CommonWordsAncientIran {

    private fun list(script: AncientScript, vararg rows: Triple<String, String, String>): List<CommonWord> =
        rows.map { (input, latin, meaning) -> CommonWord(script, input, latin, meaning) }

    private val OLD_PERSIAN_WORDS: List<CommonWord> = list(
        AncientScript.OLD_PERSIAN,
        // ----- ایزد و شاه و نام‌های بزرگ -----
        Triple("Auramazdā", "Auramazdā", "اهورامزدا"),
        Triple("Dārayavauš", "Dārayavauš", "داریوش (شاه هخامنشی)"),
        Triple("Xšayāršā", "Xšayāršā", "خشایارشا (شاه هخامنشی)"),
        Triple("Kuruš", "Kuruš", "کوروش (شاه هخامنشی)"),
        Triple("Kabūjiya", "Kabūjiya", "کمبوجیه (شاه هخامنشی)"),
        Triple("Vištāspa", "Vištāspa", "ویشتاسپ (پدر داریوش)"),
        Triple("Haxāmanišiya", "Haxāmanišiya", "هخامنشی"),
        Triple("baga", "baga", "ایزد، خدا"),
        // ----- سرزمین‌ها و شهرها -----
        Triple("Pārsa", "Pārsa", "پارس"),
        Triple("Māda", "Māda", "ماد"),
        Triple("Bābiruš", "Bābiruš", "بابل"),
        Triple("Mudrāya", "Mudrāya", "مصر"),
        Triple("Aθurā", "Aθurā", "آشور"),
        Triple("Hagmatāna", "Hagmatāna", "هگمتانه (همدان)"),
        Triple("Bāxtriš", "Bāxtriš", "باختر (بلخ)"),
        Triple("dahyāva", "dahyāva", "کشورها، سرزمین‌ها"),
        Triple("būmiš", "būmiš", "زمین"),
        Triple("asmānam", "asmānam", "آسمان"),
        // ----- شاهی و قانون و مردم -----
        Triple("xšāyaθiya", "xšāyaθiya", "شاه"),
        Triple("xšāyaθiyānām", "xšāyaθiyānām", "شاهان (حالت اضافه؛ «شاهِ شاهان»)"),
        Triple("xšaçam", "xšaçam", "پادشاهی"),
        Triple("dātam", "dātam", "قانون، داد"),
        Triple("kāra", "kāra", "سپاه، مردم"),
        Triple("hainā", "hainā", "سپاه دشمن"),
        Triple("hamaranam", "hamaranam", "نبرد، جنگ"),
        Triple("martiya", "martiya", "مرد، انسان"),
        Triple("ariya", "ariya", "آریایی"),
        // ----- خانواده و نام -----
        Triple("nāma", "nāma", "نام"),
        Triple("pitā", "pitā", "پدر"),
        Triple("brātā", "brātā", "برادر"),
        Triple("puça", "puça", "پسر"),
        Triple("aspa", "aspa", "اسب"),
        // ----- ویژگی‌ها و ارزش‌ها -----
        Triple("vazraka", "vazraka", "بزرگ"),
        Triple("rāsta", "rāsta", "راست، درست"),
        Triple("drauga", "drauga", "دروغ"),
        // ----- ضمیر و واژه‌های دستوری -----
        Triple("adam", "adam", "من"),
        Triple("θuvam", "θuvam", "تو"),
        Triple("uta", "uta", "و"),
        Triple("θātiy", "θātiy", "می‌گوید"),
        Triple("vašnā", "vašnā", "به خواست، به یاری"),
        // ----- افزودهٔ نسخهٔ ۴ -----
        Triple("Ariyāramna", "Ariyāramna", "آریارمنه (نیای داریوش)"),
        Triple("Aršāma", "Aršāma", "ارشام (نیای داریوش)"),
        Triple("Gaumāta", "Gaumāta", "گئوماته (مغ شورشی)"),
        Triple("Bardiya", "Bardiya", "بردیا (برادر کمبوجیه)"),
        Triple("Uvaxštra", "Uvaxštra", "هووخشتره (کیاخسار)"),
        Triple("Parθava", "Parθava", "پارت (پرثوه)"),
        Triple("Katpatuka", "Katpatuka", "کاپادوکیه"),
        Triple("Ūja", "Ūja", "خوزستان (عیلام)"),
        Triple("Armina", "Armina", "ارمنستان"),
        Triple("Harauvatiš", "Harauvatiš", "رخج (ارغنداب)"),
        Triple("hadiš", "hadiš", "کاخ، نشیمن"),
        Triple("mātā", "mātā", "مادر"),
        Triple("ima", "ima", "این"),
        Triple("ava", "ava", "آن"),
        Triple("kāma", "kāma", "خواست، آرزو"),
        Triple("astiy", "astiy", "است"),
        Triple("amiy", "amiy", "هستم"),
        Triple("akunavam", "akunavam", "کردم"),
        Triple("pasāva", "pasāva", "سپس، پس از آن"),
        Triple("avadā", "avadā", "آنجا"),
        Triple("hamiçiya", "hamiçiya", "شورشی، یاغی"),
        Triple("ayadanā", "ayadanā", "پرستشگاه‌ها"),
        Triple("gāθu", "gāθu", "جایگاه، تخت"),
        Triple("rauta", "rauta", "رود"),
        Triple("mazdā", "mazdā", "مزدا، دانا"),
        Triple("hašiya", "hašiya", "راستین، درست"),
        Triple("dušiyāra", "dušiyāra", "قحطی، سال بد"),
        Triple("maθišta", "maθišta", "بزرگ‌ترین"),
        Triple("avaθā", "avaθā", "چنین، بدین‌گونه"),
        Triple("paruv", "paruv", "بسیار"),
        // ----- افزودهٔ نسخهٔ ۵ -----
        Triple("Haraiva", "Haraiva", "هرات (هریوه)"),
        Triple("Suguda", "Suguda", "سغد"),
        Triple("Yauna", "Yauna", "یونان، یونانیان"),
        Triple("Sparda", "Sparda", "سارد (لیدیه)"),
        Triple("Gadāra", "Gadāra", "گندهارا"),
        Triple("Zraka", "Zraka", "زرنگ (سیستان)"),
        Triple("Sakā", "Sakā", "سکاها"),
        Triple("Kūšiyā", "Kūšiyā", "کوشیان (اتیوپی)"),
        Triple("Putāya", "Putāya", "لیبی"),
        Triple("Maka", "Maka", "مکران"),
        Triple("Hiduš", "Hiduš", "هند، سند"),
        Triple("Arabāya", "Arabāya", "عربستان"),
        Triple("Margu", "Margu", "مرو (مرگیانا)"),
        Triple("Uvārazmīy", "Uvārazmīy", "خوارزم"),
        Triple("Vahyazdāta", "Vahyazdāta", "وهیزداته (شورشی پارس)"),
        Triple("Fravartiš", "Fravartiš", "فرورتیش (شورشی ماد)"),
        Triple("aniya", "aniya", "دیگر"),
        Triple("yadiy", "yadiy", "اگر"),
        Triple("naiy", "naiy", "نه، نیست"),
        Triple("hacā", "hacā", "از"),
        Triple("abiy", "abiy", "به سوی"),
        Triple("pariy", "pariy", "پیرامون، به"),
        Triple("raučah", "raučah", "روز"),
        Triple("xšapa", "xšapa", "شب"),
        Triple("māha", "māha", "ماه"),
        Triple("θardam", "θardam", "سال"),
        Triple("dārayāmiy", "dārayāmiy", "نگه می‌دارم"),
        Triple("aiva", "aiva", "یک"),
        Triple("duva", "duva", "دو"),
        Triple("daça", "daça", "ده")
    )

    private val MANICHAEAN_WORDS: List<CommonWord> = list(
        AncientScript.MANICHAEAN,
        // ----- ایزدان و آیین مانوی -----
        Triple("ʾwhrmyzd", "Ohrmizd", "اورمزد (انسان نخستین در آیین مانوی)"),
        Triple("ʾhrmyn", "Ahrimen", "اهریمن"),
        Triple("myhr", "Mihr", "مهر (ایزد)"),
        Triple("zrwʾn", "Zurwān", "زروان"),
        Triple("mʾny", "Mānī", "مانی"),
        Triple("xwdʾy", "xwadāy", "خداوند، سرور"),
        Triple("yzd", "yazd", "ایزد"),
        Triple("bg", "bag", "خدا، ایزد"),
        Triple("fryštg", "frēštag", "فرستاده، پیام‌آور"),
        Triple("gyʾn", "gyān", "جان، زندگی"),
        Triple("rwʾn", "ruwān", "روان"),
        Triple("rwšn", "rōšn", "روشنی"),
        Triple("dyn", "dēn", "دین"),
        Triple("ʾnwšg", "anōšag", "جاودان، بی‌مرگ"),
        Triple("ʾrdʾw", "ardāw", "پارسا، راستین"),
        // ----- خانواده و جهان -----
        Triple("nʾm", "nām", "نام"),
        Triple("pydr", "pidar", "پدر"),
        Triple("mʾdr", "mādar", "مادر"),
        Triple("brʾd", "brād", "برادر"),
        Triple("pws", "pus", "پسر"),
        Triple("dwxt", "duxt", "دختر"),
        Triple("zmyg", "zamīg", "زمین"),
        Triple("ʾsmʾn", "asmān", "آسمان"),
        Triple("šhr", "šahr", "شهر، کشور"),
        // ----- ویژگی و گفتار -----
        Triple("wzrg", "wuzurg", "بزرگ"),
        Triple("nwg", "nōg", "نو"),
        Triple("čyš", "čīš", "چیز، چه"),
        Triple("wʾxš", "wāxš", "گفتار، آواز"),
        Triple("rʾst", "rāst", "راست"),
        Triple("drwg", "drōg", "دروغ")
    )

    private val INSCR_PARTHIAN_WORDS: List<CommonWord> = list(
        AncientScript.INSCR_PARTHIAN,
        // ----- مردم و ایزدان -----
        Triple("ʾryʾn", "Aryān", "ایرانیان"),
        Triple("ʾnʾryʾn", "Anaryān", "غیرایرانیان"),
        Triple("xštr", "xšahr", "کشور، شهریاری"),
        Triple("bg", "bag", "خدا، ایزد"),
        Triple("yzd", "yazd", "ایزد"),
        Triple("ʾrdʾw", "ardāw", "پارسا، راستین"),
        // ----- خانواده و ضمیر -----
        Triple("pwhr", "puhr", "پسر"),
        Triple("dwxt", "duxt", "دختر"),
        Triple("mʾd", "mād", "مادر"),
        Triple("brʾd", "brād", "برادر"),
        Triple("pyd", "pid", "پدر"),
        Triple("ʾz", "az", "من"),
        Triple("tw", "tu", "تو"),
        Triple("ʾwd", "ud", "و"),
        Triple("ʾw", "ō", "به"),
        // ----- جهان و ویژگی -----
        Triple("dyn", "dēn", "دین"),
        Triple("nʾm", "nām", "نام"),
        Triple("rwšn", "rōšn", "روشنی"),
        Triple("zmyg", "zamīg", "زمین"),
        Triple("ʾsmʾn", "asmān", "آسمان"),
        Triple("wzrg", "wuzurg", "بزرگ"),
        Triple("nwg", "nōg", "نو"),
        Triple("rʾst", "rāst", "راست"),
        Triple("dʾd", "dād", "داد، قانون"),
        Triple("ʾsp", "asp", "اسب"),
        Triple("mʾh", "māh", "ماه")
    )

    private val INSCR_PAHLAVI_WORDS: List<CommonWord> = list(
        AncientScript.INSCR_PAHLAVI,
        // ----- شاهان و سرزمین (سنگ‌نبشته‌های ساسانی) -----
        Triple("ʾyrʾn", "Ērān", "ایران، ایرانیان"),
        Triple("ʾnyrʾn", "Anērān", "انیران، غیرایرانیان"),
        Triple("ʾyrʾnštr", "Ērānšahr", "ایرانشهر"),
        Triple("bgy", "bay", "سرور، خدا"),
        Triple("yzdʾn", "yazdān", "ایزدان"),
        Triple("mzdysn", "mazdēsn", "مزداپرست"),
        Triple("ʾwhrmzd", "Ohrmazd", "اورمزد"),
        Triple("ʾrdšyr", "Ardašīr", "اردشیر"),
        Triple("šʾpwhr", "Šābuhr", "شاپور"),
        Triple("pʾpk", "Pābag", "پاپک"),
        Triple("sʾsʾn", "Sāsān", "ساسان"),
        Triple("wrhrʾn", "Warahrān", "بهرام"),
        Triple("krtyr", "Kerdīr", "کرتیر (موبد)"),
        Triple("mgwpt", "mowbed", "موبد"),
        Triple("ʾtwr", "ādur", "آتش"),
        // ----- واژه‌های عمومی -----
        Triple("ʾsmʾn", "asmān", "آسمان"),
        Triple("zmyg", "zamīg", "زمین"),
        Triple("wzrg", "wuzurg", "بزرگ"),
        Triple("nwg", "nōg", "نو"),
        Triple("dyn", "dēn", "دین"),
        Triple("rʾst", "rāst", "راست"),
        Triple("drwg", "drōg", "دروغ"),
        Triple("nʾm", "nām", "نام"),
        Triple("pws", "pus", "پسر")
    )

    private val OLD_SOGDIAN_WORDS: List<CommonWord> = list(
        AncientScript.OLD_SOGDIAN,
        Triple("swγδ", "Suγδ", "سغد"),
        Triple("nny", "Nanai", "نانا (ایزدبانو)"),
        Triple("wndʾk", "wandak", "بنده، خدمتکار"),
        Triple("βγ", "βāγ", "خدا، ایزد"),
        Triple("nʾm", "nām", "نام"),
        Triple("ʾʾp", "āp", "آب"),
        Triple("rwʾn", "ruwān", "روان، جان"),
        Triple("mʾx", "māx", "ماه"),
        Triple("ʾzw", "azū", "من"),
        Triple("δyn", "δēn", "دین"),
        Triple("rwč", "rōč", "روز"),
        Triple("xšp", "xšap", "شب"),
        Triple("ʾsp", "asp", "اسب")
    )

    private val SOGDIAN_WORDS: List<CommonWord> = list(
        AncientScript.SOGDIAN,
        Triple("βγ", "βāγ", "خدا، ایزد"),
        Triple("nʾm", "nām", "نام"),
        Triple("ʾʾp", "āp", "آب"),
        Triple("rwʾn", "ruwān", "روان، جان"),
        Triple("δyn", "δēn", "دین"),
        Triple("xšywn", "xšēwan", "شاه، فرمانروا"),
        Triple("swγδ", "Suγδ", "سغد"),
        Triple("mʾx", "māx", "ماه"),
        Triple("βrʾt", "βrāt", "برادر"),
        Triple("rwxšn", "ruxšn", "روشنی"),
        Triple("sʾrδ", "sārδ", "سال"),
        Triple("pwt", "put", "بت، بودا"),
        Triple("ʾsmʾn", "asmān", "آسمان"),
        Triple("ʾsp", "asp", "اسب"),
        Triple("ʾʾγʾz", "āγāz", "آغاز"),
        Triple("δʾy", "δāy", "کنیز، خدمتکار"),
        Triple("mʾsʾk", "māsē", "پیرمرد"),
        Triple("βʾzʾk", "βāzā", "بازو"),
        Triple("ʾnδmʾk", "andamē", "اندام"),
        Triple("ʾnkwšt", "angušt", "انگشت"),
        Triple("rwč", "rōč", "روز"),
        Triple("xšp", "xšap", "شب"),
        Triple("βγpʾwr", "βaγpūr", "پسر خدا (فغفور، شاه چین)"),
        Triple("ʾzw", "azū", "من")
    )

    private val CHORASMIAN_WORDS: List<CommonWord> = list(
        AncientScript.CHORASMIAN,
        Triple("xwʾrzm", "Xwārazm", "خوارزم"),
        Triple("xwtʾw", "xwatāw", "سرور، شاه"),
        Triple("kʾt", "kāθ", "شهر، دیه"),
        Triple("mʾx", "māx", "ماه"),
        Triple("nʾm", "nām", "نام"),
        Triple("bʾγ", "bāγ", "خدا، ایزد"),
        Triple("rwʾn", "ruwān", "روان، جان"),
        Triple("dyn", "dēn", "دین"),
        Triple("brʾt", "brāt", "برادر"),
        Triple("šnt", "sarδ", "سال (هزوارش آرامی)"),
        Triple("mlkʾ", "šah", "شاه (هزوارش آرامی)"),
        Triple("npšy", "xudāk", "خود (هزوارش آرامی)")
    )

    private val ELYMAIC_WORDS: List<CommonWord> = list(
        AncientScript.ELYMAIC,
        Triple("mlkʾ", "malkā", "شاه"),
        Triple("brʾ", "barā", "پسر"),
        Triple("ʾlhʾ", "ʾalāhā", "خدا"),
        Triple("šmʾ", "šmā", "نام"),
        Triple("bytʾ", "baytā", "خانه"),
        Triple("šnt", "šant", "سال"),
        Triple("ʾbʾ", "ʾabā", "پدر"),
        Triple("ywm", "yawm", "روز"),
        Triple("ʾrʿʾ", "ʾarʿā", "زمین"),
        Triple("mʾyʾ", "mayyā", "آب"),
        Triple("nhrʾ", "nahrā", "رود"),
        Triple("bgʾ", "bagā", "ایزد"),
        Triple("br", "bar", "پسر"),
        Triple("kbnškyr", "Kamnaskires", "کامناسکیرس (شاه الیمایس)"),
        Triple("wrwd", "Orōd", "اُرُد (نام شاه)")
    )

    /** واژه‌های این هشت دبیره؛ برای دبیره‌های دیگر فهرست تهی برمی‌گردد. */
    fun forScript(script: AncientScript): List<CommonWord> = when (script) {
        AncientScript.OLD_PERSIAN -> OLD_PERSIAN_WORDS
        AncientScript.MANICHAEAN -> MANICHAEAN_WORDS
        AncientScript.INSCR_PARTHIAN -> INSCR_PARTHIAN_WORDS
        AncientScript.INSCR_PAHLAVI -> INSCR_PAHLAVI_WORDS
        AncientScript.OLD_SOGDIAN -> OLD_SOGDIAN_WORDS
        AncientScript.SOGDIAN -> SOGDIAN_WORDS
        AncientScript.CHORASMIAN -> CHORASMIAN_WORDS
        AncientScript.ELYMAIC -> ELYMAIC_WORDS
        else -> emptyList()
    }
}
