package com.example.persianfontkeyboard

import android.content.Context

/**
 * یک واژهٔ کاربردی/معروف برای یک دبیره.
 *
 * latin: شکل لاتین که در بخش «لاتین» نشان داده می‌شود.
 * input: متنی که به تبدیل‌گر داده می‌شود (برای دبیره‌های آبجدی همان «اسکلت همخوانی» واژه است؛
 *        برای پارسی باستان و اوستایی همان شکل لاتین).
 * نتیجهٔ دبیره همیشه با همان منطق تبدیل صفحه (ScriptConverter) ساخته می‌شود.
 */
data class CommonWord(
    val script: AncientScript,
    val latin: String,
    val meaning: String,
    val input: String
) {
    val key: String get() = "${script.name}:$input"

    fun converted(): String = ScriptConverter.convert(input, script)
}

/** علاقه‌مندی‌های واژگان (برای هر دبیره جدا) در SharedPreferences. */
object WordFavorites {
    private const val PREFS = "converter_prefs"

    private fun prefKey(script: AncientScript) = "fav_words_${script.name}"

    fun get(context: Context, script: AncientScript): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(prefKey(script), emptySet())
            ?.toSet() ?: emptySet()

    /** برمی‌گرداند آیا واژه بعد از این تغییر در علاقه‌مندی‌هاست. */
    fun toggle(context: Context, word: CommonWord): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = HashSet(get(context, word.script))
        val nowFav = if (set.contains(word.key)) {
            set.remove(word.key)
            false
        } else {
            set.add(word.key)
            true
        }
        prefs.edit().putStringSet(prefKey(word.script), set).apply()
        return nowFav
    }
}

/**
 * فهرست پیش‌فرض واژگان مهم هر دبیره (چند ده واژه برای هر کدام).
 *
 * قالب هر خط: «شکل لاتین|معنی» یا «شکل لاتین|معنی|ورودی تبدیل‌گر».
 * ورودی جدا فقط برای دبیره‌های آبجدی است که واکه‌های کوتاه در املایشان نوشته نمی‌شوند.
 * املای دبیره‌های آبجدی ساده‌شده و نمایشی است، نه املای تاریخی دقیق.
 */
object CommonWords {

    private val cache = HashMap<AncientScript, List<CommonWord>>()

    fun forScript(script: AncientScript): List<CommonWord> = synchronized(cache) {
        cache.getOrPut(script) { parse(script, rawFor(script)) }
    }

    private fun rawFor(script: AncientScript): String = when (script) {
        AncientScript.OLD_PERSIAN -> OLD_PERSIAN
        AncientScript.AVESTAN -> AVESTAN
        AncientScript.INSCR_PARTHIAN -> PARTHIAN
        AncientScript.INSCR_PAHLAVI -> MIDDLE_PERSIAN
        AncientScript.PSALTER_PAHLAVI -> MIDDLE_PERSIAN
        AncientScript.MANICHAEAN -> MANICHAEAN
        AncientScript.IMPERIAL_ARAMAIC -> ARAMAIC
        AncientScript.BOOK_PAHLAVI -> BOOK_PAHLAVI
        AncientScript.IRANI -> ""
    }

    private fun parse(script: AncientScript, raw: String): List<CommonWord> =
        raw.lines().mapNotNull { line ->
            val parts = line.trim().split("|").map { it.trim() }
            when {
                parts.size == 2 && parts[0].isNotEmpty() ->
                    CommonWord(script, parts[0], parts[1], parts[0])
                parts.size == 3 && parts[0].isNotEmpty() && parts[2].isNotEmpty() ->
                    CommonWord(script, parts[0], parts[1], parts[2])
                else -> null
            }
        }.distinctBy { it.key }

    // ---------------------------------------------------------------------------------
    // پارسی باستان
    // ---------------------------------------------------------------------------------
    private const val OLD_PERSIAN = """
Auramazdā|اهورامزدا
baga|خدا (بَغ)
Dārayavauš|داریوش
Xšayāršā|خشایارشا
Kuūruūš|کورش
Kambūjiya|کمبوجیه
Haxāmaniš|هخامنش
Pārsa|پارس
Māda|ماد
Bābiruūš|بابل
Mudrāya|مصر
Armina|ارمنستان
Sparda|لیدیا (سارد)
Yauna|یونان (یونیان)
Gandāra|گندار
Sakā|سکاها
Hinduū|هند
Bāxtriīš|باختر
Parθava|پارت
Haraiva|هرات
Aθurā|آشور
xšāyaθiya|شاه
xšāyaθiya xšāyaθiyānām|شاهنشاه (شاهِ شاهان)
xšāyaθiya vazrka|شاه بزرگ
dahyāuš|کشور، سرزمین
xšaçam|پادشاهی
adam|من
ahmiy|هستم
hya|که، آن‌که
tya|آنچه
ima|این
uta|و
naiy|نه
θātiy|می‌گوید
vašnā|به خواست
paruv|پیش‌تر
haca|از
pasāva|سپس
vispa|همه
pitā|پدر
brātā|برادر
puça|پسر
martiya|مرد، انسان
kāra|سپاه، مردم
viθ|خاندان
vazrka|بزرگ
naiba|زیبا
xšapā|شب
māha|ماه
θarda|سال
nāma|نام
diīpi|نبشته، کتیبه
būmiīm|زمین
asman|آسمان
drauga|دروغ
rāsta|راست
dāta|قانون
dauštar|دوست
hamaranam|نبرد
jīva|زنده
apadāna|کاخ
hadiš|کاخ، سرای
"""

    // ---------------------------------------------------------------------------------
    // اوستایی
    // ---------------------------------------------------------------------------------
    private const val AVESTAN = """
ahura|اهورا، خداوند
mazdā|مزدا، دانا
ahura mazdā|اهورامزدا
aša|اشه، راستی و نظم
druj|دروغ
vohu manō|وهومن، اندیشهٔ نیک
spəntā|مقدس
aməša spəntā|امشاسپندان
spənta mainyu|سپنتامینو
angra mainyu|اهریمن
zaraθuštra|زرتشت
gāθā|گاهان، سرود
yasna|یسنا، ستایش
yašt|یشت، سرود ستایش
haoma|هوم
mainyu|مینو، روان
daēnā|دین، وجدان
humata|اندیشهٔ نیک
hūxta|گفتار نیک
hvarštā|کردار نیک
ātar|آتش
āp|آب
zam|زمین
asman|آسمان
miθra|میترا
anāhitā|ناهید
ārmaiti|آرمیتی
haurvatāt|خرداد، رسایی
amərətāt|امرداد، بی‌مرگی
xšaθra|شهریور، شهریاری
airya|آریایی
airyana vaējah|ایران‌ویج
vīra|مرد، دلیر
ratu|سالار، داور
dāta|قانون
nāman|نام
pitar|پدر
mātar|مادر
brātar|برادر
gaēθā|جهان مادی
raocah|روشنایی
yazata|ایزد
daēva|دیو
mazdayasna|مزداپرست
vərəθraγna|بهرام، پیروزی
"""

    // ---------------------------------------------------------------------------------
    // پارسی میانه (برای پهلوی سنگ‌نبشته‌ای و پهلوی زبوری)
    // ---------------------------------------------------------------------------------
    private const val MIDDLE_PERSIAN = """
šāh|شاه|šāh
šāhān šāh|شاهنشاه|šāhān šāh
šahr|کشور، شهر|šhr
ērān|ایران|ʾyrʾn
ērānšahr|ایران‌شهر|ʾyrʾnšhr
anērān|غیر ایران|ʾnʾyrʾn
ohrmazd|اورمزد|ʾwhrmzd
ahriman|اهریمن|ʾhrmn
yazd|ایزد، خدا|yzd
bag|بغ، خدا|bg
dēn|دین|dyn
nām|نام|nām
pidar|پدر|pdr
mādar|مادر|mādr
brād|برادر|brād
xwahar|خواهر|xwāhr
pus|پسر|pws
duxt|دختر|dwxt
zan|زن|zn
mard|مرد|mrd
mānag|خانه|mānk
šab|شب|šb
māh|ماه|māh
sāl|سال|sāl
xwaršēd|خورشید|xwršyt
āb|آب|āp
ātaxš|آتش|ʾtxš
zamīg|زمین|zmyk
āsmān|آسمان|āsmān
wuzurg|بزرگ|wzrk
nēk|نیک|nyk
wad|بد|wt
rāst|راست|rāst
drōg|دروغ|drwg
kār|کار|kār
gāh|جایگاه|gās
dād|داد|dāt
xrad|خرد|xrt
gyān|جان|gyān
tan|تن|tn
mēnōg|مینوی، نادیدنی|mynwk
gētīg|مادی، گیتیایی|gytyk
pad|به، در|pt
ardaxšīr|اردشیر|ʾrthštr
šābuhr|شاپور|šʾpwhr
kerdīr|کرتیر|krtyr
sāsān|ساسان|sʾsʾn
pārs|پارس|pʾrs
mihr|مهر|mtr
anāhīd|ناهید|ʾnʾhyt
"""

    // ---------------------------------------------------------------------------------
    // پهلوی کتابی (همان پارسی میانه، با چند واژهٔ افزوده)
    // ---------------------------------------------------------------------------------
    private const val BOOK_PAHLAVI = """
šāh|شاه|šʾh
šāhān šāh|شاهنشاه|šʾhʾn šʾh
šahr|کشور، شهر|štr
ērān|ایران|ʾyrʾn
ērānšahr|ایران‌شهر|ʾyrʾnštr
anērān|غیر ایران|ʾnʾyrʾn
ohrmazd|اورمزد|ʾwhrmzd
ahriman|اهریمن|ʾhrmn
yazd|ایزد، خدا|yzd
bag|بغ، خدا|bg
dēn|دین|dyn
nām|نام|nʾm
pidar|پدر|pdr
mādar|مادر|mʾtr
brād|برادر|brʾt
xwahar|خواهر|xwʾhr
pus|پسر|pws
duxt|دختر|dwxt
zan|زن|zn
mard|مرد|mrd
mānag|خانه|mʾnk
šab|شب|šp
māh|ماه|mʾh
sāl|سال|sʾl
xwaršēd|خورشید|xwlšyt
āb|آب|ʾp
ātaxš|آتش|ʾtxš
zamīg|زمین|zmyk
āsmān|آسمان|ʾsmʾn
wuzurg|بزرگ|wzlk
nēk|نیک|nyk
wad|بد|wt
rāst|راست|rʾst
drōg|دروغ|drwg
kār|کار|kʾl
gāh|جایگاه|gʾs
dād|داد|dʾt
xrad|خرد|xrt
gyān|جان|gyʾn
tan|تن|tn
mēnōg|مینوی، نادیدنی|mynwk
gētīg|مادی، گیتیایی|gytyk
pad|به، در|pt
ardaxšīr|اردشیر|ʾrthštr
šābuhr|شاپور|šʾpwhr
kerdīr|کرتیر|krtyr
sāsān|ساسان|sʾsʾn
pārs|پارس|pʾrs
mihr|مهر|mtr
anāhīd|ناهید|ʾnʾhyt
ruwān|روان، جان|rwʾn
yazdān|ایزدان|yzdʾn
ērānīg|ایرانی|ʾyrʾnyk
dēnīg|دینی، مزدیسنی|dynyk
hamāg|همه|hmʾk
hazār|هزار|hzʾl
"""

    // ---------------------------------------------------------------------------------
    // پارتی
    // ---------------------------------------------------------------------------------
    private const val PARTHIAN = """
aršak|ارشک|ʾršk
parθaw|پارت|prθw
šāhān šāh|شاهنشاه|šāhān šāh
xšahr|کشور|xšhr
aryān|آریایی، ایرانی|ʾryʾn
baγ|بغ، خدا|bγ
yazd|ایزد|yzd
ahurmazd|اهورامزدا|ʾhrmzd
ahrmen|اهریمن|ʾhrmn
mihr|مهر|mhr
pidar|پدر|pdr
mādar|مادر|mādr
brād|برادر|brād
puhr|پسر|pwhr
duxt|دختر|dwxt
xwahr|خواهر|xwāhr
mard|مرد|mrd
nām|نام|nām
rōž|روز|rwž
māh|ماه|māh
āb|آب|ʾb
ādur|آتش|ʾdwr
zamīg|زمین|zmyg
asmān|آسمان|ʾsmʾn
wuzurg|بزرگ|wzrg
ardāw|پاک، درست‌کار|ʾrdʾw
zāwar|نیرو|zāwr
rōšn|روشنایی|rwšn
tārīg|تاریک|tāryg
gyān|جان|gyān
dēn|دین|dyn
kār|کار|kār
gāh|جایگاه|gāh
dād|داد|dād
kirbag|نیکوکاری|krbg
wāxš|گفتار|wāxš
frēstag|فرستاده|prystg
xrad|خرد|xrd
"""

    // ---------------------------------------------------------------------------------
    // مانوی
    // ---------------------------------------------------------------------------------
    private const val MANICHAEAN = """
mānī|مانی|mʾny
frēstag|فرستاده|prystg
yazd|ایزد|yzd
bag|خدا|bg
rōšn|روشنایی|rwšn
tārīg|تاریکی|tāryg
xrad|خرد|xrd
gyān|جان|gyān
tan|تن|tn
dēn|دین|dyn
wahman|وهومن|whmn
ohrmizd|هرمزد (انسان نخستین)|ʾwhrmzd
ahrmen|اهریمن|ʾhrmn
mihr|مهر|mhr
māh|ماه|māh
xwaršēd|خورشید|xwršyd
āb|آب|ʾb
ādur|آتش|ʾdwr
wād|باد|wād
zamīg|زمین|zmyg
asmān|آسمان|ʾsmʾn
nigōšāg|شنونده (مرید)|nygwšʾg
ardāw|پاک|ʾrdʾw
wuzurg|بزرگ|wzrg
kirbag|نیکوکاری|krbg
gēhān|جهان|gyhʾn
mēnōg|مینوی|mynwg
gētīg|مادی|gytyg
nām|نام|nām
šāh|شاه|šāh
pidar|پدر|pdr
mādar|مادر|mādr
brād|برادر|brād
pus|پسر|pws
duxt|دختر|dwxt
rōž|روز|rwž
"""

    // ---------------------------------------------------------------------------------
    // آرامی امپراتوری (نوشتار همخوانی)
    // ---------------------------------------------------------------------------------
    private const val ARAMAIC = """
mlk|پادشاه
br|پسر
byt|خانه
ywm|روز
lyl|شب
šmyn|آسمان‌ها
ʾrʿ|زمین
myn|آب
nwr|آتش
ʾb|پدر
ʾm|مادر
ʾḥ|برادر
bt|دختر
ʾnš|انسان
ʾntt|زن
ʾlh|خدا
šm|نام
dyn|داوری، قانون
ṭb|نیک
rb|بزرگ
ʿm|مردم
mdynh|استان
ksp|سیم، نقره
dhb|زر
ʾgrt|نامه
spr|دبیر
ktb|نوشتن
ḥyl|سپاه، نیرو
šlm|آشتی، سلامت
pḥh|فرماندار
ṣlm|پیکره
yhwd|یهودا
mṣryn|مصر
bbl|بابل
prs|پارس
mdy|ماد
ʾtwr|آشور
ʿlm|جاودانگی
ʾmr|گفتن
ʿbd|کردن، بنده
drywhwš|داریوش
"""
}
