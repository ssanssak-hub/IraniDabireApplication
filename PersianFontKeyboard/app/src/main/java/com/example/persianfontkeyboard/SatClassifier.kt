package com.example.persianfontkeyboard

import java.util.Locale

/** دستهٔ موضوعی کانال؛ برنامه خودکار کانال‌ها را در این دسته‌ها می‌چیند. */
enum class SatCategory(val id: String, val fa: String, val en: String, val icon: String) {
    NEWS("news", "اخبار", "News", "📰"),
    SPORTS("sports", "ورزشی", "Sports", "⚽"),
    MOVIES("movies", "فیلم و سریال", "Movies & series", "🎬"),
    ENTERTAINMENT("entertainment", "سرگرمی و شو", "Entertainment", "🎭"),
    MUSIC("music", "موسیقی", "Music", "🎵"),
    KIDS("kids", "کودک و انیمیشن", "Kids & animation", "🧸"),
    DOCUMENTARY("documentary", "مستند و طبیعت", "Documentary", "🌍"),
    EDUCATION("education", "آموزشی و علمی", "Education & science", "🎓"),
    RELIGIOUS("religious", "مذهبی و معنوی", "Religious", "🕌"),
    LIFESTYLE("lifestyle", "سبک زندگی (آشپزی، سفر، سلامت)", "Lifestyle (food, travel, health)", "🍳"),
    BUSINESS("business", "اقتصادی", "Business", "💼"),
    PROVINCIAL("provincial", "شبکه‌های استانی", "Provincial", "🗺"),
    RADIO("radio", "رادیو", "Radio", "📻"),
    RADIO_VISUAL("radio_visual", "رادیو تصویری", "Visual radio", "📹"),
    GENERAL("general", "عمومی", "General", "📺"),
    OTHER("other", "سایر", "Other", "📂"),

    /** فقط وقتی بزرگسال حالت ۱۸+ را (با رمز برنامه) روشن کرده باشد کانالی در این دسته می‌آید. */
    ADULT("adult", "۱۸+ (فقط بزرگسالان)", "18+ (adults only)", "🔞");

    fun title(english: Boolean): String = if (english) en else fa
}

/** مبدأ کانال: ایرانی/فارسی‌زبان، افغانستان و تاجیکستان، یا خارجی. */
enum class SatOrigin(val fa: String, val en: String, val icon: String) {
    IRANIAN("ایرانی و فارسی‌زبان", "Iranian & Persian", "🇮🇷"),
    AFGHAN("افغانستان و تاجیکستان", "Afghan & Tajik", "🌄"),
    FOREIGN("خارجی", "Foreign", "🌐");

    fun title(english: Boolean): String = if (english) en else fa
}

data class SatInfo(
    val category: SatCategory,
    val origin: SatOrigin,
    /** کد دو حرفی کشور (حروف کوچک) یا خالی */
    val country: String,
    /** محتوای ۱۸+؛ پیش‌فرض در فهرست نمی‌آید و فقط وقتی بزرگسال آن را (با رمز برنامه) روشن کرده باشد ساخته می‌شود */
    val adult: Boolean
)

/** گروهی از لینک‌های یک کانال (کیفیت‌های مختلف) که با هم یک ردیف در فهرست می‌سازند. */
data class SatItem(
    val key: String,
    val name: String,
    val logo: String,
    val info: SatInfo,
    /** لینک‌ها از بهترین به بدترین؛ حداقل یکی */
    val variants: List<SatChannel>
) {
    val best: SatChannel get() = variants.first()
}

/**
 * دسته‌بندی خودکار کانال‌ها (بدون وابستگی به اندروید؛ با SatClassifierTest آزموده می‌شود).
 *
 * ترتیب تصمیم: ۱) برچسب گروه پلی‌لیست (مثل group-title="News;Business" در iptv-org)
 *  ۲) واژه‌های نام کانال (فارسی و انگلیسی) ۳) در نهایت «عمومی» یا «سایر».
 */
object SatClassifier {

    private val GROUP_MAP = mapOf(
        "news" to SatCategory.NEWS, "weather" to SatCategory.NEWS, "legislative" to SatCategory.NEWS,
        "sport" to SatCategory.SPORTS, "sports" to SatCategory.SPORTS,
        "movies" to SatCategory.MOVIES, "movie" to SatCategory.MOVIES, "series" to SatCategory.MOVIES, "classic" to SatCategory.MOVIES,
        "entertainment" to SatCategory.ENTERTAINMENT, "comedy" to SatCategory.ENTERTAINMENT, "family" to SatCategory.ENTERTAINMENT,
        "music" to SatCategory.MUSIC,
        "kids" to SatCategory.KIDS, "animation" to SatCategory.KIDS, "children" to SatCategory.KIDS,
        "documentary" to SatCategory.DOCUMENTARY, "culture" to SatCategory.DOCUMENTARY, "nature" to SatCategory.DOCUMENTARY,
        "education" to SatCategory.EDUCATION, "science" to SatCategory.EDUCATION,
        "religious" to SatCategory.RELIGIOUS, "religion" to SatCategory.RELIGIOUS,
        "lifestyle" to SatCategory.LIFESTYLE, "cooking" to SatCategory.LIFESTYLE, "travel" to SatCategory.LIFESTYLE,
        "outdoor" to SatCategory.LIFESTYLE, "relax" to SatCategory.LIFESTYLE, "auto" to SatCategory.LIFESTYLE,
        "shop" to SatCategory.LIFESTYLE, "fashion" to SatCategory.LIFESTYLE, "food" to SatCategory.LIFESTYLE,
        "business" to SatCategory.BUSINESS, "economy" to SatCategory.BUSINESS,
        "general" to SatCategory.GENERAL,
        "provincial" to SatCategory.PROVINCIAL, "irib provincial networks" to SatCategory.PROVINCIAL,
        "شبکه‌های استانی" to SatCategory.PROVINCIAL, "شبکه های استانی" to SatCategory.PROVINCIAL, "استانی" to SatCategory.PROVINCIAL
    )

    private val ADULT = Regex("""\b(xxx|porn\w*|adults?|18\+|erotic\w*|hustler|playboy|sexy?)\b""", RegexOption.IGNORE_CASE)

    /** حروف مخصوص اردو و پشتو؛ نامی که این‌ها را دارد فارسی حساب نمی‌شود */
    private const val NON_PERSIAN_LETTERS = "ٹڈڑےںھہٸټډړږښځڅېۍ"

    private val PERSIAN_NAME_WORDS = listOf(
        "persian", "farsi", "\\biran", "irib", "irinn", "manoto", "gem tv", "gemtv", "tapesh", "avang", "\\bpmc\\b",
        "radio farda", "kayhan", "ifilm", "namayesh", "nasim", "pouya", "pooya", "mostanad", "tamasha", "press tv", "presstv",
        "hispan tv", "hispantv", "negah", "sahar tv", "jame jam", "jamejam", "ofogh", "varzesh", "amoozesh", "amouzesh", "salamat"
    ).map { Regex(it) }

    private val AFGHAN_NAME_WORDS = listOf(
        "tolo", "ariana", "aryana", "shamshad", "lemar", "afghan", "kabul", "\\brta\\b", "tajik", "dushanbe", "safina", "jahonnamo", "sinamo", "pashto", "dari\\b"
    ).map { Regex(it) }

    private val PERSIAN_LANG = setOf("fas", "fa", "per", "pes", "persian", "farsi")
    private val AFGHAN_LANG = setOf("prs", "dari", "pus", "ps", "pashto", "tgk", "tajik")

    private val PROVINCES = listOf(
        "fars", "khuzestan", "khorasan", "mazandaran", "gilan", "isfahan", "esfahan", "kerman", "kermanshah", "kurdistan",
        "golestan", "hamedan", "hormozgan", "ilam", "lorestan", "markazi", "qom", "qazvin", "semnan", "sistan", "baluchestan",
        "yazd", "zanjan", "azarbaijan", "azerbaijan", "ardabil", "alborz", "bushehr", "chaharmahal", "bakhtiari", "kohgiluyeh",
        "boyer", "ostani", "sahand", "namak", "khazar", "sabalan", "abadan", "aflak", "aftab", "atrak", "hamoon", "dena", "eshragh",
        "baran", "استان", "دنا", "سهند", "نمک", "خزر", "سبلان", "آبادان", "افلاک", "آفتاب", "اترک", "هامون", "اشراق", "باران", "فارس", "خوزستان", "خراسان", "مازندران", "گیلان", "اصفهان", "کرمان", "کرمانشاه", "کردستان",
        "گلستان", "همدان", "هرمزگان", "ایلام", "لرستان", "مرکزی", "قم", "قزوین", "سمنان", "سیستان", "یزد", "زنجان", "آذربایجان",
        "اردبیل", "البرز", "بوشهر", "چهارمحال", "کهگیلویه",
        // تهران و نام شهرهای مرکز استان‌ها که شبکهٔ استانی‌شان با نام شهر شناخته می‌شود
        "tehran", "mashhad", "razavi", "kordestan", "tabriz", "urmia", "urumiyeh", "oroumieh", "rasht", "sari", "gorgan", "shiraz",
        "ahvaz", "ahwaz", "arak", "bandar abbas", "birjand", "bojnord", "sanandaj", "yasuj", "shahrekord", "khorramabad", "zahedan",
        "kish", "makran", "karun", "zagros", "tehran",
        "تهران", "مشهد", "رضوی", "تبریز", "ارومیه", "رشت", "ساری", "گرگان", "شیراز", "اهواز", "اراک", "بندرعباس", "بیرجند",
        "بجنورد", "سنندج", "یاسوج", "شهرکرد", "خرم آباد", "زاهدان", "کیش", "مکران", "کارون", "زاگرس"
    )

    // کلیدواژه‌ها به ترتیب اولویت؛ واژهٔ لاتین کوتاه با مرز واژه (\b) و واژهٔ غیر لاتین با «شامل بودن» سنجیده می‌شود.
    private val NAME_RULES: List<Pair<SatCategory, List<String>>> = listOf(
        SatCategory.RELIGIOUS to listOf(
            "quran", "koran", "قرآن", "قران", "islam", "اسلام", "مذهبی", "معارف", "امام", "حرم", "ahlebait", "ahlulbayt", "ahl al-bayt",
            "makkah", "mecca", "madinah", "madina", "karbala", "kerbala", "church", "christian", "bible", "gospel", "catholic", "ewtn",
            "godtv", "god tv", "jesus", "mosque", "religio", "prayer", "allah", "hussain", "hosein", "masoom", "velayat", "ولایت"
        ),
        SatCategory.KIDS to listOf(
            "kids", "kid ", "child", "cartoon", "toon", "junior", "baby", "nick", "pouya", "pooya", "کودک", "بچه", "کارتون", "انیمیشن",
            "پویا", "animation", "anime", "boomerang", "disney", "cbeebies", "tiny", "yoyo"
        ),
        SatCategory.SPORTS to listOf(
            "sport", "varzesh", "ورزش", "football", "soccer", "futbol", "fifa", "nba", "nfl", "golf", "tennis", "racing", "motorsport",
            "fight", "ufc", "wrestling", "cricket", "eurosport", "bein", "stadium", "olympi", "فوتبال", "arena", "dazn"
        ),
        SatCategory.NEWS to listOf(
            "news", "khabar", "خبر", "irinn", "euronews", "cnn", "bbc world", "bbc persian", "voa", "aljazeera", "al jazeera", "sky news",
            "france ?24", "\\bdw\\b", "\\brt\\b", "press tv", "presstv", "al arabiya", "alarabiya", "al alam", "alalam", "iran international",
            "iranintl", "radio farda", "weather", "هواشناسی", "headline", "nhk world", "trt world", "cgtn", "tolonews", "ariana news", "parliament"
        ),
        SatCategory.MUSIC to listOf(
            "music", "musiq", "موسیقی", "آهنگ", "ترانه", "mtv", "vh1", "hits", "radio", "\\bfm\\b", "clip", "trace", "melody", "karaoke",
            "tapesh", "avang", "\\bpmc\\b", "persian music", "lyrics", "mezzo", "stingray", "rotana"
        ),
        SatCategory.DOCUMENTARY to listOf(
            "documentary", "\\bdocs?\\b", "mostanad", "مستند", "nature", "wild", "history", "discovery", "national geographic", "nat geo",
            "animal planet", "planet", "earth", "طبیعت", "تاریخ"
        ),
        SatCategory.MOVIES to listOf(
            "movie", "film", "cinema", "سینما", "فیلم", "سریال", "series", "drama", "ifilm", "namayesh", "نمایش", "hbo", "amc", "cinemax",
            "telenovela", "novela", "kino", "pelicula", "cine", "serial", "gem tv", "gemtv"
        ),
        SatCategory.EDUCATION to listOf(
            "education", "educational", "learn", "school", "universit", "amoozesh", "amouzesh", "آموزش", "علمی", "science", "stem", "khan",
            "مدرسه", "دانشگاه"
        ),
        SatCategory.BUSINESS to listOf(
            "business", "economy", "economic", "اقتصاد", "finance", "bloomberg", "cnbc", "market", "money", "forex", "stock", "بورس"
        ),
        SatCategory.LIFESTYLE to listOf(
            "cooking", "cook", "food", "chef", "آشپزی", "travel", "سفر", "fashion", "lifestyle", "garden", "health", "salamat", "سلامت",
            "shopping", "shop", "beauty", "wellness", "relax", "outdoor", "fishing", "hunting", "home", "طرز"
        ),
        SatCategory.ENTERTAINMENT to listOf(
            "entertainment", "comedy", "reality", "talk", "variety", "سرگرمی", "طنز", "manoto", "nasim", "tamasha", "talent", "show", "mbc",
            "lifetime"
        )
    )

    private val COMPILED: List<Pair<SatCategory, List<Regex>>> by lazy {
        NAME_RULES.map { (cat, words) -> cat to words.filter { it.isNotBlank() }.map { toRegex(it) } }
    }

    private fun toRegex(word: String): Regex {
        val ascii = word.all { it.code < 128 }
        // واژهٔ لاتین ساده: مرز واژه فقط در ابتدا (تا «sports» و «sportv» با «sport» هم بخورد)
        return if (ascii && !word.contains('\\') && !word.contains('?')) Regex("\\b" + Regex.escape(word.trim()))
        else Regex(word)
    }

    /** یکسان‌سازی حروف عربی/فارسی و فاصله‌ها برای سنجش واژه‌ها */
    fun norm(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s.lowercase(Locale.ROOT)) {
            sb.append(
                when (ch) {
                    'ي', 'ى' -> 'ی'
                    'ك' -> 'ک'
                    'ة' -> 'ه'
                    '\u200c', '_', '-' -> ' '
                    else -> ch
                }
            )
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun isAdult(ch: SatChannel): Boolean {
        if (ADULT.containsMatchIn(ch.rawName) || ADULT.containsMatchIn(ch.group)) return true
        val g = ch.group.lowercase(Locale.ROOT)
        return g.contains("xxx") || g.contains("بزرگسال")
    }

    private fun categoryFromGroup(group: String): SatCategory? {
        var weak: SatCategory? = null
        for (part in group.split(';', ',', '/', '|')) {
            val k = norm(part)
            if (k.isEmpty()) continue
            val c = GROUP_MAP[k] ?: GROUP_MAP[k.removeSuffix("s")] ?: continue
            if (c == SatCategory.GENERAL) weak = c else return c
        }
        return weak
    }

    private fun categoryFromName(nameNorm: String): SatCategory? {
        for ((cat, regs) in COMPILED) {
            if (regs.any { it.containsMatchIn(nameNorm) }) return cat
        }
        return null
    }

    private fun hasPersianLetters(s: String): Boolean {
        if (s.any { NON_PERSIAN_LETTERS.indexOf(it) >= 0 }) return false
        return s.any { it == 'پ' || it == 'چ' || it == 'ژ' || it == 'گ' || it == 'ی' || it == 'ک' }
    }

    fun originOf(ch: SatChannel, nameNorm: String, sourceHint: SatOrigin?): SatOrigin {
        val country = ch.country
        if (country == "ir") return SatOrigin.IRANIAN
        if (country == "af" || country == "tj") return SatOrigin.AFGHAN
        val langs = ch.language.lowercase(Locale.ROOT).split(',', ';', '/', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (langs.any { it in AFGHAN_LANG }) return SatOrigin.AFGHAN
        if (langs.any { it in PERSIAN_LANG }) return SatOrigin.IRANIAN
        if (AFGHAN_NAME_WORDS.any { it.containsMatchIn(nameNorm) }) return SatOrigin.AFGHAN
        if (hasPersianLetters(ch.rawName) || PERSIAN_NAME_WORDS.any { it.containsMatchIn(nameNorm) }) return SatOrigin.IRANIAN
        return sourceHint ?: SatOrigin.FOREIGN
    }

    fun classify(ch: SatChannel, sourceHint: SatOrigin? = ch.hint): SatInfo {
        val n = norm(ch.rawName)
        val origin = originOf(ch, n, sourceHint)
        val adult = isAdult(ch)
        var cat = categoryFromGroup(ch.group)
        val weakGeneral = cat == SatCategory.GENERAL
        if (cat == null || weakGeneral) {
            categoryFromName(n)?.let { cat = it }
        }
        if (origin == SatOrigin.IRANIAN && (cat == null || cat == SatCategory.GENERAL) &&
            PROVINCES.any { n.contains(it) } && (n.contains("irib") || n.contains("ostani") || n.contains("استان") || n.contains("صداوسیما") || n.contains("سیمای") || n.contains("شبکه") || ch.country == "ir")
        ) cat = SatCategory.PROVINCIAL
        if (cat == null) {
            cat = if (n.contains("irib") || n.contains("صداوسیما") || n.contains("شبکه") || n.contains("سیمای")) SatCategory.GENERAL else SatCategory.OTHER
        }
        SatRadio.category(ch, n)?.let { cat = it }
        // کانال ۱۸+ همیشه در دستهٔ «۱۸+» می‌نشیند (این دسته فقط وقتی حالت ۱۸+ با رمز روشن باشد پدیدار می‌شود)
        if (adult) cat = SatCategory.ADULT
        return SatInfo(cat!!, origin, ch.country, adult)
    }

    /** کلید یکتای «کانال» برای ادغام کیفیت‌های مختلف: tvg-id بدون پسوند «@SD»، وگرنه نام نرمال‌شده */
    fun keyOf(ch: SatChannel): String {
        // رادیوی صوتی هرگز با شبکهٔ تلویزیونی هم‌نام یکی نمی‌شود؛ همان رادیو از چند منبع یک ردیف (با لینک پشتیبان) است
        if (SatRadio.category(ch, norm(ch.rawName)) == SatCategory.RADIO) {
            return "radio:" + norm(ch.name).filter { it.isLetterOrDigit() }.ifEmpty { ch.id }
        }
        val id = ch.tvgId.substringBefore('@').trim().lowercase(Locale.ROOT)
        if (id.isNotEmpty()) return id
        return norm(ch.name).filter { it.isLetterOrDigit() }.ifEmpty { ch.id }
    }

    /**
     * فهرست کانال‌ها را تمیز می‌کند: کانال‌های ۱۸+ حذف می‌شوند (مگر [includeAdult])، لینک‌های یک کانال با هم یک ردیف می‌شوند
     * (بهترین کیفیت اول) و ردیف‌ها بر پایهٔ نام مرتب می‌شوند.
     */
    fun buildItems(channels: List<SatChannel>, sourceHint: SatOrigin? = null, includeAdult: Boolean = false): List<SatItem> {
        val groups = LinkedHashMap<String, MutableList<SatChannel>>()
        val infos = HashMap<String, SatInfo>()
        for (ch in channels) {
            val info = classify(ch, sourceHint ?: ch.hint)
            if (info.adult && !includeAdult) continue
            val key = keyOf(ch)
            groups.getOrPut(key) { ArrayList() }.add(ch)
            val old = infos[key]
            // اگر لینک‌های یک کانال برچسب‌های متفاوت دارند، برچسب دقیق‌تر (غیر از عمومی/سایر) برنده است
            if (old == null || (old.category == SatCategory.OTHER || old.category == SatCategory.GENERAL) &&
                info.category != SatCategory.OTHER && info.category != SatCategory.GENERAL
            ) infos[key] = info
        }
        val items = ArrayList<SatItem>(groups.size)
        for ((key, list) in groups) {
            val sorted = list.distinctBy { it.url }
                .sortedWith(compareBy<SatChannel> { it.geoBlocked }.thenByDescending { if (it.height == 0) 1 else it.height }.thenBy { it.not247 })
            val first = sorted.first()
            items.add(
                SatItem(
                    key = key,
                    name = first.name,
                    logo = sorted.firstOrNull { it.logo.isNotBlank() }?.logo.orEmpty(),
                    info = infos.getValue(key),
                    variants = sorted
                )
            )
        }
        return items.sortedWith(compareBy({ it.info.origin.ordinal }, { it.name.lowercase(Locale.ROOT) }))
    }

    private val COUNTRY_NAMES: Map<String, Pair<String, String>> = mapOf(
        "ir" to ("ایران" to "Iran"), "af" to ("افغانستان" to "Afghanistan"), "tj" to ("تاجیکستان" to "Tajikistan"),
        "us" to ("آمریکا" to "United States"), "uk" to ("بریتانیا" to "United Kingdom"), "gb" to ("بریتانیا" to "United Kingdom"),
        "de" to ("آلمان" to "Germany"), "fr" to ("فرانسه" to "France"), "it" to ("ایتالیا" to "Italy"), "es" to ("اسپانیا" to "Spain"),
        "tr" to ("ترکیه" to "Türkiye"), "ru" to ("روسیه" to "Russia"), "cn" to ("چین" to "China"), "jp" to ("ژاپن" to "Japan"),
        "kr" to ("کره جنوبی" to "South Korea"), "in" to ("هند" to "India"), "pk" to ("پاکستان" to "Pakistan"), "ae" to ("امارات" to "UAE"),
        "sa" to ("عربستان" to "Saudi Arabia"), "iq" to ("عراق" to "Iraq"), "sy" to ("سوریه" to "Syria"), "lb" to ("لبنان" to "Lebanon"),
        "eg" to ("مصر" to "Egypt"), "qa" to ("قطر" to "Qatar"), "kw" to ("کویت" to "Kuwait"), "bh" to ("بحرین" to "Bahrain"),
        "om" to ("عمان" to "Oman"), "jo" to ("اردن" to "Jordan"), "ps" to ("فلسطین" to "Palestine"), "il" to ("اسرائیل" to "Israel"),
        "az" to ("آذربایجان" to "Azerbaijan"), "am" to ("ارمنستان" to "Armenia"), "ge" to ("گرجستان" to "Georgia"), "kz" to ("قزاقستان" to "Kazakhstan"),
        "uz" to ("ازبکستان" to "Uzbekistan"), "tm" to ("ترکمنستان" to "Turkmenistan"), "ca" to ("کانادا" to "Canada"), "au" to ("استرالیا" to "Australia"),
        "se" to ("سوئد" to "Sweden"), "nl" to ("هلند" to "Netherlands"), "be" to ("بلژیک" to "Belgium"), "ch" to ("سوئیس" to "Switzerland"),
        "at" to ("اتریش" to "Austria"), "br" to ("برزیل" to "Brazil"), "mx" to ("مکزیک" to "Mexico"), "ar" to ("آرژانتین" to "Argentina"),
        "ua" to ("اوکراین" to "Ukraine"), "pl" to ("لهستان" to "Poland"), "gr" to ("یونان" to "Greece"), "ma" to ("مراکش" to "Morocco"),
        "dz" to ("الجزایر" to "Algeria"), "tn" to ("تونس" to "Tunisia"), "ly" to ("لیبی" to "Libya"), "ye" to ("یمن" to "Yemen")
    )

    fun countryName(code: String, english: Boolean): String {
        if (code.isBlank()) return if (english) "Unknown" else "نامشخص"
        val p = COUNTRY_NAMES[code.lowercase(Locale.ROOT)] ?: return code.uppercase(Locale.ROOT)
        return if (english) p.second else p.first
    }
}
