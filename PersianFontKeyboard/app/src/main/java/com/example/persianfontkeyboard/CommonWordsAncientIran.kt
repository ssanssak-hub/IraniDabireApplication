package com.example.persianfontkeyboard

/**
 * واژگان کاربردی چهار دبیرهٔ سامی‌تبار ایرانی که پیش‌تر واژه نداشتند:
 * سغدی باستان، سغدی، خوارزمی و الیمایی.
 *
 * ▪ «input» نوشتار همخوانیِ لاتین است (همان که ScriptConverter به نشانه‌های دبیره تبدیل می‌کند)؛
 *   چون این دبیره‌ها آبجدی‌اند، واکه‌ها در آن نیامده‌اند (مثلاً βγ = βāγ).
 * ▪ «latin» خوانش/آوانویسی برای نمایش است و «meaning» معنی فارسی.
 * ▪ املای این واژه‌ها تقریبی و آموزشی است و برای کار پژوهشی باید با منابع تخصصی سنجیده شود.
 */
object CommonWordsAncientIran {

    private fun list(script: AncientScript, vararg rows: Triple<String, String, String>): List<CommonWord> =
        rows.map { (input, latin, meaning) -> CommonWord(script, input, latin, meaning) }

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
        Triple("δyn", "δēn", "دین")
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
        Triple("pwt", "put", "بت، بودا")
    )

    private val CHORASMIAN_WORDS: List<CommonWord> = list(
        AncientScript.CHORASMIAN,
        Triple("xwʾrzm", "Xwārazm", "خوارزم"),
        Triple("xwtʾw", "xwatāw", "سرور، شاه"),
        Triple("kʾt", "kāθ", "شهر، دیه"),
        Triple("mʾx", "māx", "ماه"),
        Triple("nʾm", "nām", "نام"),
        Triple("bʾγ", "bāγ", "خدا، ایزد"),
        Triple("sʾl", "sāl", "سال"),
        Triple("rwʾn", "ruwān", "روان، جان"),
        Triple("dyn", "dēn", "دین"),
        Triple("brʾt", "brāt", "برادر")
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
        Triple("bgʾ", "bagā", "ایزد")
    )

    /** واژه‌های این چهار دبیره؛ برای دبیره‌های دیگر فهرست تهی برمی‌گردد. */
    fun forScript(script: AncientScript): List<CommonWord> = when (script) {
        AncientScript.OLD_SOGDIAN -> OLD_SOGDIAN_WORDS
        AncientScript.SOGDIAN -> SOGDIAN_WORDS
        AncientScript.CHORASMIAN -> CHORASMIAN_WORDS
        AncientScript.ELYMAIC -> ELYMAIC_WORDS
        else -> emptyList()
    }
}
