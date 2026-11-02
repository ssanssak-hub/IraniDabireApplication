package com.example.persianfontkeyboard

/**
 * ۱۰۰ واژهٔ پارسی میانه (پهلوی) که هر کدام با چهار دبیره نمایش داده می‌شوند:
 * پهلوی کتابی، مانوی، پارتی سنگ‌نبشته‌ای و پهلوی سنگ‌نبشته‌ای.
 *
 * برای هر واژه این‌ها نگهداری می‌شود:
 *  ▪ «آوانویسی» (transcription): خوانش لاتین با نشانه‌های ā ē ī ō ū š č ž x γ (شیوهٔ مکنزی)
 *  ▪ «واج‌نویسی» (phonemic): واج‌های واژه میان دو خط مورب و با نمادهای IPA، مثل /maːdar/
 *      (a ā i ī u ū ē ō؛ č=tʃ، š=ʃ، ž=ʒ، j=dʒ، y=j، γ=ɣ)
 *  ▪ «نویسه‌گردانی» (transliteration) هر دبیره: دنبالهٔ همخوان‌ها و واکه‌نماها (ʾ y w ...) که
 *      ScriptConverter به نشانه‌های همان دبیره تبدیل می‌کند (همان «input» در [CommonWord]).
 *
 * ▪ مانوی به‌شیوهٔ آوایی‌تر می‌نویسد (d، x، č، ž، γ نشانهٔ جدا دارند) و ā آغازین را ʾʾ می‌نویسد.
 * ▪ پارتی و پهلوی سنگ‌نبشته‌ای x، č، ž، γ و f نشانهٔ جدا ندارند و مبدل آن‌ها را به نزدیک‌ترین
 *   حرف می‌اندازد (x←ḥ، č←ṣ، ž←z، γ←g، f←p)؛ ā آغازین یک ʾ می‌گیرد.
 * ▪ پهلوی کتابی: d پس از ʾ y w با t نوشته می‌شود (مثلاً mʾtr = mādar)؛ g و d و y و j یک شکل دارند،
 *   r و l یک شکل، w و n یک شکل؛ پس املای کتابی ناگزیر نارساتر از مانوی است.
 * ▪ در دبیرهٔ پارتی همان واژه‌های پارسی میانه با حرف‌های پارتی نوشته می‌شوند (برای سنجش دبیره‌ها)؛
 *   واژهٔ خود زبان پارتی گاهی فرق دارد (مثلاً puhr به‌جای pus).
 * ▪ هزوارش‌ها (مثل MLKʾ) نیامده‌اند؛ املا آموزشی و تقریبی است و برای کار پژوهشی باید با
 *   «A Concise Pahlavi Dictionary» (مکنزی) و واژه‌نامه‌های بویس و دورکین‌مایسترارنست سنجیده شود.
 */
object CommonWordsPahlavi {

    /** یک واژه با املای هر چهار دبیره. */
    class Entry(
        /** آوانویسی لاتین (transcription) */
        val latin: String,
        /** واج‌نویسی میان دو خط مورب (phonemic) */
        val phonemic: String,
        /** معنی فارسی */
        val meaning: String,
        /** نویسه‌گردانی برای پهلوی کتابی */
        val book: String,
        /** نویسه‌گردانی برای مانوی */
        val manichaean: String,
        /** نویسه‌گردانی برای پارتی سنگ‌نبشته‌ای */
        val parthian: String,
        /** نویسه‌گردانی برای پهلوی سنگ‌نبشته‌ای */
        val pahlavi: String
    ) {
        /** نویسه‌گردانی واژه برای یک دبیره؛ برای دبیرهٔ پشتیبانی‌نشده خالی. */
        fun inputFor(script: AncientScript): String = when (script) {
            AncientScript.BOOK_PAHLAVI -> book
            AncientScript.MANICHAEAN -> manichaean
            AncientScript.INSCR_PARTHIAN -> parthian
            AncientScript.INSCR_PAHLAVI -> pahlavi
            else -> ""
        }

        /** شکل واژه به خط یک دبیره (با همان مبدل صفحهٔ تبدیل). */
        fun glyphs(script: AncientScript): String = try {
            ScriptConverter.convert(inputFor(script), script)
        } catch (e: Exception) {
            ""
        }
    }

    /** چهار دبیره‌ای که این فهرست برایشان ساخته شده، به ترتیب نمایش. */
    val SCRIPTS: List<AncientScript> = listOf(
        AncientScript.BOOK_PAHLAVI,
        AncientScript.MANICHAEAN,
        AncientScript.INSCR_PARTHIAN,
        AncientScript.INSCR_PAHLAVI
    )

    fun supports(script: AncientScript): Boolean = script in SCRIPTS

    private fun e(
        latin: String, phonemic: String, meaning: String,
        book: String, manichaean: String, parthian: String, pahlavi: String
    ) = Entry(latin, phonemic, meaning, book, manichaean, parthian, pahlavi)

    /** ۱۰۰ واژه (ایزدان و آیین، طبیعت، خانواده، تن، جای‌ها و نام‌ها، ویژگی‌ها، ضمیر، شمار، زمان و گفتار). */
    val ENTRIES: List<Entry> = listOf(
        e("Ohrmazd", "/ohrmazd/", "اورمزد (خدای بزرگ)",
          "ʾwhrmzd", "ʾwhrmyzd", "ʾwhrmyzd", "ʾwhrmzd"),
        e("Ahreman", "/ahreman/", "اهریمن",
          "ʾhrmn", "ʾhrmyn", "ʾhrmyn", "ʾhrmyn"),
        e("yazd", "/jazd/", "ایزد",
          "yzd", "yzd", "yzd", "yzd"),
        e("bag", "/bag/", "خدا، بغ",
          "bg", "bg", "bg", "bg"),
        e("dēn", "/deːn/", "دین، وجدان",
          "dyn", "dyn", "dyn", "dyn"),
        e("Mihr", "/mihr/", "مهر (ایزد پیمان و دوستی)",
          "myhr", "myhr", "myhr", "myhr"),
        e("ādur", "/aːdur/", "آتش، آذر",
          "ʾtwr", "ʾdwr", "ʾdwr", "ʾtwr"),
        e("ruwān", "/ruwaːn/", "روان، جان",
          "rwʾn", "rwʾn", "rwʾn", "rwʾn"),
        e("gyān", "/gjaːn/", "جان، زندگی",
          "gyʾn", "gyʾn", "gyʾn", "gyʾn"),
        e("rōšn", "/roːʃn/", "روشنی",
          "rwšn", "rwšn", "rwšn", "rwšn"),
        e("Zurwān", "/zurwaːn/", "زروان (خدای زمان)",
          "zrwʾn", "zrwʾn", "zrwʾn", "zrwʾn"),
        e("xwadāy", "/xwadaːj/", "خداوند، سرور",
          "xwtʾy", "xwdʾy", "xwdʾy", "xwdʾy"),
        e("frēštag", "/freːʃtag/", "فرستاده، پیام‌آور",
          "fryštg", "fryštg", "fryštg", "fryštg"),
        e("anōšag", "/anoːʃag/", "جاودان، بی‌مرگ",
          "ʾnwšg", "ʾnwšg", "ʾnwšg", "ʾnwšg"),
        e("mēnōg", "/meːnoːg/", "مینو، جهان روحانی",
          "mynwg", "mynwg", "mynwg", "mynwg"),
        e("gētīg", "/geːtiːg/", "گیتی، جهان مادی",
          "gytyg", "gytyg", "gytyg", "gytyg"),
        e("asmān", "/asmaːn/", "آسمان",
          "ʾsmʾn", "ʾsmʾn", "ʾsmʾn", "ʾsmʾn"),
        e("zamīg", "/zamiːg/", "زمین",
          "zmyg", "zmyg", "zmyg", "zmyg"),
        e("māh", "/maːh/", "ماه",
          "mʾh", "mʾh", "mʾh", "mʾh"),
        e("xwar", "/xwar/", "خورشید",
          "xwr", "xwr", "xwr", "xwr"),
        e("stārag", "/staːrag/", "ستاره",
          "stʾrg", "stʾrg", "stʾrg", "stʾrg"),
        e("āb", "/aːb/", "آب",
          "ʾb", "ʾʾb", "ʾb", "ʾb"),
        e("wād", "/waːd/", "باد",
          "wʾt", "wʾd", "wʾd", "wʾd"),
        e("xāk", "/xaːk/", "خاک",
          "xʾk", "xʾk", "xʾk", "xʾk"),
        e("kōf", "/koːf/", "کوه",
          "kwf", "kwf", "kwf", "kwf"),
        e("rōd", "/roːd/", "رود",
          "rwt", "rwd", "rwd", "rwd"),
        e("asp", "/asp/", "اسب",
          "ʾsp", "ʾsp", "ʾsp", "ʾsp"),
        e("gāw", "/gaːw/", "گاو",
          "gʾw", "gʾw", "gʾw", "gʾw"),
        e("gurg", "/gurg/", "گرگ",
          "gwrg", "gwrg", "gwrg", "gwrg"),
        e("pidar", "/pidar/", "پدر",
          "pytr", "pydr", "pydr", "pydr"),
        e("mādar", "/maːdar/", "مادر",
          "mʾtr", "mʾdr", "mʾdr", "mʾdr"),
        e("brād", "/braːd/", "برادر",
          "brʾt", "brʾd", "brʾd", "brʾd"),
        e("xwahar", "/xwahar/", "خواهر",
          "xwʾhr", "xwʾhr", "xwʾhr", "xwʾhr"),
        e("pus", "/pus/", "پسر",
          "pws", "pws", "pws", "pws"),
        e("duxt", "/duxt/", "دختر",
          "dwxt", "dwxt", "dwxt", "dwxt"),
        e("zan", "/zan/", "زن",
          "zn", "zn", "zn", "zn"),
        e("mard", "/mard/", "مرد",
          "mrd", "mrd", "mrd", "mrd"),
        e("dōst", "/doːst/", "دوست",
          "dwst", "dwst", "dwst", "dwst"),
        e("dušman", "/duʃman/", "دشمن",
          "dwšmn", "dwšmn", "dwšmn", "dwšmn"),
        e("šāh", "/ʃaːh/", "شاه",
          "šʾh", "šʾh", "šʾh", "šʾh"),
        e("sar", "/sar/", "سر",
          "sr", "sr", "sr", "sr"),
        e("dast", "/dast/", "دست",
          "dst", "dst", "dst", "dst"),
        e("pāy", "/paːj/", "پا",
          "pʾt", "pʾd", "pʾd", "pʾd"),
        e("čašm", "/tʃaʃm/", "چشم",
          "čšm", "čšm", "čšm", "čšm"),
        e("xōn", "/xoːn/", "خون",
          "xwn", "xwn", "xwn", "xwn"),
        e("šahr", "/ʃahr/", "شهر، کشور",
          "šhr", "šhr", "šhr", "šhr"),
        e("xānag", "/xaːnag/", "خانه",
          "xʾng", "xʾng", "xʾng", "xʾng"),
        e("rāh", "/raːh/", "راه",
          "rʾh", "rʾh", "rʾh", "rʾh"),
        e("Ērān", "/eːraːn/", "ایران، ایرانیان",
          "ʾyrʾn", "ʾyrʾn", "ʾyrʾn", "ʾyrʾn"),
        e("Anērān", "/aneːraːn/", "انیران، غیرایرانیان",
          "ʾnyrʾn", "ʾnyrʾn", "ʾnyrʾn", "ʾnyrʾn"),
        e("Ērānšahr", "/eːraːnʃahr/", "ایرانشهر",
          "ʾyrʾnštr", "ʾyrʾnšhr", "ʾyrʾnšhr", "ʾyrʾnštr"),
        e("Pārs", "/paːrs/", "پارس",
          "pʾrs", "pʾrs", "pʾrs", "pʾrs"),
        e("Xwarāsān", "/xwaraːsaːn/", "خراسان",
          "xwrʾsʾn", "xwrʾsʾn", "xwrʾsʾn", "xwrʾsʾn"),
        e("Ardašīr", "/ardaʃiːr/", "اردشیر",
          "ʾrdšyr", "ʾrdšyr", "ʾrdšyr", "ʾrdšyr"),
        e("Šābuhr", "/ʃaːbuhr/", "شاپور",
          "šʾpwhr", "šʾpwhr", "šʾpwhr", "šʾpwhr"),
        e("Pābag", "/paːbag/", "پاپک",
          "pʾpk", "pʾpk", "pʾpk", "pʾpk"),
        e("Sāsān", "/saːsaːn/", "ساسان",
          "sʾsʾn", "sʾsʾn", "sʾsʾn", "sʾsʾn"),
        e("Kerdīr", "/kerdiːr/", "کرتیر (موبد بزرگ)",
          "krtyr", "krtyr", "krtyr", "krtyr"),
        e("mowbed", "/mowbed/", "موبد",
          "mgwpt", "mgwpt", "mgwpt", "mgwpt"),
        e("wuzurg", "/wuzurg/", "بزرگ",
          "wzrg", "wzrg", "wzrg", "wzrg"),
        e("nōg", "/noːg/", "نو",
          "nwg", "nwg", "nwg", "nwg"),
        e("nēk", "/neːk/", "نیک",
          "nyg", "nyg", "nyg", "nyg"),
        e("wad", "/wad/", "بد",
          "wt", "wd", "wd", "wd"),
        e("rāst", "/raːst/", "راست",
          "rʾst", "rʾst", "rʾst", "rʾst"),
        e("drōg", "/droːg/", "دروغ",
          "drwg", "drwg", "drwg", "drwg"),
        e("spēd", "/speːd/", "سپید",
          "spyt", "spyd", "spyd", "spyd"),
        e("siyāh", "/sijaːh/", "سیاه",
          "syʾh", "syʾh", "syʾh", "syʾh"),
        e("dūr", "/duːr/", "دور",
          "dwr", "dwr", "dwr", "dwr"),
        e("dānāg", "/daːnaːg/", "دانا",
          "dʾnʾg", "dʾnʾg", "dʾnʾg", "dʾnʾg"),
        e("xrad", "/xrad/", "خرد",
          "xrd", "xrd", "xrd", "xrd"),
        e("man", "/man/", "من",
          "mn", "mn", "mn", "mn"),
        e("tō", "/toː/", "تو",
          "tw", "tw", "tw", "tw"),
        e("ōy", "/oːj/", "او",
          "ʾwy", "ʾwy", "ʾwy", "ʾwy"),
        e("amā", "/amaː/", "ما",
          "ʾmʾ", "ʾmʾ", "ʾmʾ", "ʾmʾ"),
        e("ēn", "/eːn/", "این",
          "ʾyn", "ʾyn", "ʾyn", "ʾyn"),
        e("ud", "/ud/", "و",
          "ʾwt", "ʾwd", "ʾwd", "ʾwd"),
        e("pad", "/pad/", "به، در، با",
          "pd", "pd", "pd", "pd"),
        e("az", "/az/", "از",
          "ʾz", "ʾz", "ʾz", "ʾz"),
        e("ō", "/oː/", "به، سوی",
          "ʾw", "ʾw", "ʾw", "ʾw"),
        e("abāg", "/abaːg/", "با، همراه",
          "ʾbʾg", "ʾbʾg", "ʾbʾg", "ʾbʾg"),
        e("ēw", "/eːw/", "یک",
          "ʾyw", "ʾyw", "ʾyw", "ʾyw"),
        e("dō", "/doː/", "دو",
          "dw", "dw", "dw", "dw"),
        e("čahār", "/tʃahaːr/", "چهار",
          "čhʾr", "čhʾr", "čhʾr", "čhʾr"),
        e("panj", "/pandʒ/", "پنج",
          "pnj", "pnj", "pnj", "pnj"),
        e("šaš", "/ʃaʃ/", "شش",
          "šš", "šš", "šš", "šš"),
        e("haft", "/haft/", "هفت",
          "hft", "hft", "hft", "hft"),
        e("hašt", "/haʃt/", "هشت",
          "hšt", "hšt", "hšt", "hšt"),
        e("nō", "/noː/", "نه (عدد ۹)",
          "nw", "nw", "nw", "nw"),
        e("wīst", "/wiːst/", "بیست",
          "wyst", "wyst", "wyst", "wyst"),
        e("sad", "/sad/", "صد",
          "sd", "sd", "sd", "sd"),
        e("hazār", "/hazaːr/", "هزار",
          "hzʾr", "hzʾr", "hzʾr", "hzʾr"),
        e("rōz", "/roːz/", "روز",
          "rwz", "rwz", "rwz", "rwz"),
        e("šab", "/ʃab/", "شب",
          "šb", "šb", "šb", "šb"),
        e("sāl", "/saːl/", "سال",
          "sʾl", "sʾl", "sʾl", "sʾl"),
        e("nām", "/naːm/", "نام",
          "nʾm", "nʾm", "nʾm", "nʾm"),
        e("wāxš", "/waːxʃ/", "گفتار، آواز",
          "wʾxš", "wʾxš", "wʾxš", "wʾxš"),
        e("dād", "/daːd/", "داد، قانون",
          "dʾt", "dʾd", "dʾd", "dʾd"),
        e("čīš", "/tʃiːʃ/", "چیز",
          "čyš", "čyš", "čyš", "čyš"),
        e("dīdan", "/diːdan/", "دیدن",
          "dytn", "dydn", "dydn", "dydn"),
        e("būdan", "/buːdan/", "بودن",
          "bwtn", "bwdn", "bwdn", "bwdn")
    )

    /** واژه‌های یک دبیره برای «واژگان کاربردی»، واژهٔ روز، آزمون و کارت‌های مرور. */
    fun forScript(script: AncientScript): List<CommonWord> {
        if (!supports(script)) return emptyList()
        return ENTRIES.map { CommonWord(script, it.inputFor(script), it.latin, it.meaning, it.phonemic) }
    }
}
