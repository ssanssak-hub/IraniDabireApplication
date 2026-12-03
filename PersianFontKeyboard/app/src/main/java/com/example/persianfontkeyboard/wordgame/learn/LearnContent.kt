package com.example.persianfontkeyboard.wordgame.learn

/** یک واژه برای آموزش: فارسی، دبیره ایرانی (کلیدها) و لاتین. اگر لاتین نیامده باشد از دبیره ساخته می‌شود. */
data class LearnWord(
    val fa: String,
    val keys: String,
    val latin: String = DabirehCore.keysToLatin(keys)
)

/** یک تکه از یک سطر آموزشی؛ [dabireh] = با فونت پیش‌فرض اپلیکیشن، وگرنه با فونت پیش‌فرض گوشی. */
data class Piece(val text: String, val dabireh: Boolean = false)

data class InfoLine(val pieces: List<Piece>, val bold: Boolean = false)

private fun t(text: String, bold: Boolean = false) = InfoLine(listOf(Piece(text)), bold)
private fun mix(vararg p: Piece) = InfoLine(p.toList())
private fun d(text: String) = Piece(text, true)
private fun f(text: String) = Piece(text, false)

enum class StageKind { LETTERS, WORDS, INFO }

data class Stage(
    val id: String,
    /** شمارهٔ گام (۱، ۲ یا ۳) */
    val step: Int,
    val title: String,
    val intro: List<InfoLine>,
    val kind: StageKind,
    val words: List<LearnWord> = emptyList(),
    /** تعداد پرسش‌ها (۰ = به اندازهٔ واژه‌ها) */
    val count: Int = 0,
    /** در بازیِ گزینه‌ای، دو نگارشِ دبیره (درست و نادرست) نشان داده شود */
    val chooseSpelling: Boolean = false,
    val showWordList: Boolean = false,
    val zalToggle: Boolean = false,
    val kgToggle: Boolean = false
)

object LearnContent {

    private fun w(fa: String, keys: String, latin: String) = LearnWord(fa, keys, latin)
    private fun w(fa: String, keys: String) = LearnWord(fa, keys)

    // ------------------------------------------------------------------ گام نخستین: g و ɟ ، k و c
    val g11 = listOf(
        w("گور", "gur", "gur"), w("گاری", "gari", "gāri"), w("گاز", "gaz", "gāz"),
        w("گوسفند", "gusfAnd", "gusfand"), w("گوز", "guz", "guz"), w("گوه", "gUh", "goh"),
        w("گول", "gul", "gul"), w("گُل", "gUl", "gol"), w("گُسَست", "gUsAst", "gosast"),
        w("گُم", "gUm", "gom"), w("گُمان", "gUman", "gomān"), w("گلستان", "gUlIstan", "golestān"),
        w("گوش", "guo", "guš"), w("گال", "gal", "gāl"), w("آب گوره", "abgurI", "ābgure"),
        w("گاو", "gaV", "gāv"), w("بگو", "bIgu", "begu"), w("رهگذر", "rAhgUZAr", "rahgoðar"),
        w("گلاب", "gUlab", "golāb"), w("گفت", "gUft", "goft")
    )
    val g31 = listOf(
        w("گچ", "GAc", "ɟač"), w("گله", "GAlI", "ɟale"), w("گَرد", "GArd", "ɟard"),
        w("سگ", "sAG", "saɟ"), w("زندگی", "zIndIGi", "zendeɟi"), w("گیلان", "Gilan", "ɟilān"),
        w("گیره", "GirI", "ɟire"), w("اگر", "AGAr", "aɟar"), w("گِل", "GIl", "ɟel"),
        w("لگد", "lAGAd", "laɟad"), w("گلاویز", "GAlaViz", "ɟalāviz"), w("گرداب", "GIrdab", "ɟerdāb"),
        w("چنگ", "cAnG", "čanɟ"), w("تنگ", "tAnG", "tanɟ"), w("کونگ فو", "kUnGfU", "konɟfo"),
        w("سنگ", "sAnG", "sanɟ"), w("گرم", "GArm", "ɟarm"), w("بزرگ", "bUzUrG", "bozorɟ"),
        w("مگر", "mAGAr", "maɟar"), w("شلنگ", "oIlAnG", "šelanɟ")
    )
    val k6 = listOf(
        w("کار", "kar", "kār"), w("کام", "kam", "kām"), w("کود", "kud", "kud"),
        w("کودک", "kudAK", "kudac"), w("کُس", "kUs", "kos"), w("کوه", "kuh", "kuh"),
        w("شکوفه", "oIkufI", "šekufe"), w("شکار", "oIkar", "šekār"), w("کوشک", "kuok", "kušk"),
        w("کوتاه", "kutah", "kutāh"), w("کوچک", "kucAK", "kučac"), w("سکوت", "sIkut", "sekut"),
        w("کاه", "kah", "kāh"), w("کمیته", "kUmitI", "komite"), w("کفر", "kUfr", "kofr"),
        w("دکان", "dUkan", "dokān"), w("شکایت", "oIkayAt", "šekāyat"), w("کاسه", "kasI", "kāse"),
        w("کوسه", "kusI", "kuse"), w("بکن", "bIkUn", "bekon")
    )
    val k30 = listOf(
        w("کله", "KAlI", "cale"), w("کیر", "Kir", "cir"), w("کمان", "KAman", "camān"),
        w("کم", "KAm", "cam"), w("کرد", "KArd", "card"), w("کبود", "KAbud", "cabud"),
        w("کش", "KAo", "caš"), w("کرم", "KIrm", "cerm"), w("کمر", "KAmAr", "camar"),
        w("کی", "Ki", "ci"), w("کِی", "KIy", "cey"), w("چَک", "cAK", "čac"),
        w("شک", "oAK", "šac"), w("کشاله", "KIoalI", "cešāle"), w("لک لک", "lAKlAK", "laclac"),
        w("فکر", "fIKr", "fecr"), w("قلک", "qUlAK", "qolac"), w("کتمان", "KItman", "cetmān"),
        w("شرکت", "oIrKAt", "šercat"), w("اسکله", "IsKIlI", "escele")
    )

    // ------------------------------------------------------------------ گام سوم
    val zal = listOf(
        w("آذر", "aZAr", "āðar"), w("آذین", "aZin", "āðin"), w("آذربایجان", "aZArbayjan", "āðarbāyjān"),
        w("کاغذ", "kawAZ", "kāğað"), w("پاذیذ", "paZiZ", "pāðið"), w("گذر", "gUZAr", "goðar"),
        w("گذار", "gUZar", "goðār"), w("گذاشت", "gUZaot", "goðāšt"), w("گذشت", "gUZAot", "goðašt"),
        w("چذابه", "cAZabI", "čaðābe"), w("پذیر", "pAZir", "paðir"), w("ذرخش", "ZArxIo", "ðarxeš")
    )

    val kaelil = listOf(
        w("مفعول", "mAfPul"), w("مسعود", "mAsPud"), w("مسئول", "mAsPul"), w("بقعه", "bUqPI"),
        w("جمعه", "jUmPI"), w("قرآن", "qUrPan"), w("ارعاب", "IrPab"), w("معدوم", "mAPdum"),
        w("اَفعال", "AfPal"), w("إفعال", "IfPal"), w("دفعه", "dAfPI"), w("اعتماد", "IPtImad"),
        w("اعتراض", "IPtIraz"), w("اِعمال", "IPmal"), w("سعدی", "sAPdi"), w("استعداد", "IstIPdad"),
        w("رأفت", "rAPfAt"), w("مرعوب", "mArPub"), w("تعریب", "tAPrib"), w("تأثیر", "tAPsir"),
        w("ملعون", "mAlPun"), w("اعلان", "IPlan"), w("اعلام", "IPlam"), w("ائتلاف", "IPtIlaf"),
        w("معشوق", "mAPouq"), w("ضعف", "zAPf"), w("تعمیر", "tAPmir"), w("سعی", "sAPy"),
        w("تفعیل", "tAfPil")
    )

    val ezafe = listOf(
        w("دلِ من", "dIlP mAn"), w("گُلِ ما", "gUlP ma"), w("آرزوی محال", "arIzuP mAhal"),
        w("داغِ جانسوز", "dawP jansuz"), w("خاکِ گور", "xaKP gur"), w("کتابِ جنگل", "KItabP jAnGAl"),
        w("خدای مرگ", "xUdaP mArG"), w("آغوشِ باز", "awUoP baz"), w("جوانِ ناکام", "jAVanP nakam"),
        w("سودای تو", "sUvdaP tU"), w("فاصله ی برزخ", "fasIlIP bArzAx"), w("ساعتِ خواب", "saAtP xab"),
        w("خرناسِ گرگ", "xUrnasP gUrG"), w("نابودیِ شما", "nabudiP oUma"), w("مرکزِ کانون", "mArKAzP kanun"),
        w("قانونِ اساسی", "qanunP Asasi"), w("اراذلِ شهر", "ArazIlP oAhr"), w("زنگ آهن", "zAnGP ahAn"),
        w("سفیدیِ برف", "sIfidiP bArf"), w("پتکِ سفت", "pUtKP sIft"), w("دفترِ کار", "dAftArP kar"),
        w("پیشوای دینِ خدا", "pioVaP dinP xUda"), w("خواهرِ زیبای داریوش", "xahArP zibaP daryuo"),
        w("کوروشِ بزرگِ پارسیان", "kurUoP bUzUrGP parsian")
    )

    /** واو عطف و ربط: از واژه‌های بالا ساخته شده. */
    val vavAtf = listOf(
        w("گاز و گل", "gaz P gUl"), w("کار و کام", "kar P kam"), w("کود و کاه", "kud P kah"),
        w("گل و کوه", "gUl P kuh"), w("گور و گاو", "gur P gaV"), w("دل و گل", "dIl P gUl")
    )

    val vavMoadele = listOf(
        w("خواهر", "xahAr"), w("خواب", "xab"), w("خواه", "xah"), w("خوار", "xar"), w("خوان", "xan"),
        w("خواست", "xast"), w("خویش", "xio"), w("خود", "xUd"), w("خوارزم", "xarAzm"),
        w("خورشید", "xUroid"), w("خور", "xUr"), w("خورد", "xUrd")
    )

    val silentH = listOf(
        w("خانه", "xanI"), w("کاشانه", "kaoanI"), w("ساده", "sadI"), w("گَله", "GAlI"), w("گِله", "GIlI"),
        w("دانه", "danI"), w("رَمه", "rAmI"), w("لَکه", "lAKI"), w("سوخته", "suxtI"), w("باخته", "baxtI"),
        w("گاله", "galI"), w("باله", "balI"), w("هاله", "halI"), w("چاله", "calI"), w("کاله", "kalI"),
        w("کُشته", "kUotI"), w("کِشته", "KIotI"),
        w("خانه ی من", "xanIP mAn"), w("دانه ی گل", "danIP gUl"), w("چاله ی کوه", "calIP kuh")
    )

    val mediator = listOf(
        w("زندگی", "zIndIGi"), w("بستگی", "bAstIGi"), w("دارندگی", "darAndIGi"),
        w("خجستگی", "xUjAstIGi"), w("خانگی", "xanIGi")
    )

    // ------------------------------------------------------------------ مرحله‌ها (به ترتیب pdf؛ درون هر گام از آسان به سخت)
    val stages: List<Stage> = listOf(
        Stage(
            "letters36", 1, "اژم‌های ۳۶گانه (کاربرد حرف‌ها)",
            listOf(
                t("باید ۳۶ اژم (حرف) جدول pdf را حدس بزنید: هر اژم برای چه حرفی کاربرد دارد."),
                t("اگر پرسش از دبیره ایرانی باشد، پاسخ شما فارسی-عربی، لاتین یا هر دو است (در تنظیمات تعیین کنید). اگر پرسش فارسی-عربی یا لاتین باشد، پاسخ باید دبیره ایرانی باشد."),
                t("شمار پرسش‌های این مرحله ۳۶ است. حداقل درصد و نمرهٔ قبولی را در تنظیمات تعیین کنید (پیش‌فرض ۵۰ درصد و نمرهٔ کل ۱۰۰).")
            ),
            StageKind.LETTERS
        ),
        Stage(
            "kg_g", 1, "تفاوت حرف ۱۱ (g) با حرف ۳۱ (ɟ)",
            listOf(
                mix(f("حرف ۱۱ ("), d("g"), f(") و حرف ۳۱ ("), d("G"), f(") در خط فارسی-عربی هر دو با «گ» نوشته می‌شوند، ولی در دبیره ایرانی دو حرف جدایند.")),
                mix(f("حرف ۱۱ ("), d("g"), f(") گ پیشین است: گور، گاری، گُل… ؛ حرف ۳۱ ("), d("G"), f(") گ پسین است: گچ، گله، سگ، چنگ…")),
                t("قاعده: پس از g و k فقط u، o، ow، ā می‌آید. پس از c و ɟ فقط u، e، a، ey، i می‌آید.")
            ),
            StageKind.WORDS, g11 + g31, 20, chooseSpelling = true, showWordList = true, kgToggle = true
        ),
        Stage(
            "kg_k", 1, "تفاوت حرف ۶ (k) با حرف ۳۰ (c)",
            listOf(
                mix(f("حرف ۶ ("), d("k"), f(") و حرف ۳۰ ("), d("K"), f(") در خط فارسی-عربی هر دو با «ک» نوشته می‌شوند، ولی در دبیره ایرانی دو حرف جدایند.")),
                mix(f("حرف ۶ ("), d("k"), f(") ک پیشین است: کار، کوه، کوتاه… ؛ حرف ۳۰ ("), d("K"), f(") ک پسین است: کم، کرد، کیر، کش…")),
                t("قاعده: پس از k و g فقط u، o، ow، ā می‌آید. پس از c و ɟ فقط u، e، a، ey، i می‌آید.")
            ),
            StageKind.WORDS, k6 + k30, 20, chooseSpelling = true, showWordList = true, kgToggle = true
        ),
        Stage(
            "vire", 1, "ویره‌های دوم تا پنجم",
            listOf(
                mix(f("ویره نخست: اژم‌های ۳۰ و ۳۱ ("), d("K"), f(" و "), d("G"), f(") اختیاری‌اند و نوشتن‌شان پیشنهاد می‌شود.")),
                t("ویره دوم: از حرف‌های ۳۵ و ۳۶ استفاده نمی‌شود، چون برای دبیره ایرانی (دوبلهٔ همگانی) هستند. شکل هر دو حرف با فونت اپلیکیشن:", true),
                mix(d("E"), f("   "), d("^")),
                mix(d("E"), f(" = "), d("Iy"), f("      "), d("^"), f(" = "), d("Uv")),
                t("ویره سوم: اژم ۱۹ در فارسی افغانستان یک واج است، در حالی که در فارسی ایران و تاجیکستان یک واجگونه است. اژم ۲۲ در ایران و تاجیکستان واج است و در فارسی افغانستان یک واجگونه.", true),
                t("در فارسی معیار در ایران، حرف ۱۹ فقط در ترکیب با o به کار می‌رود، یعنی ترکیب:"),
                mix(f("ow"), f("   /   "), d("Uv")),
                t("ویره چهارم: اژم ۱۳ (ق) در فارسی واج نیست؛ اما چون واژه‌های دارای ق با واژه‌های دارای غ جفت کمینه دارند، برای جلوگیری از کژتابی‌نویسی باید نوشته شود.", true),
                t("ویره پنجم: حرف‌های ح، ع، ظ، ض، ث، ص در فارسی کاربرد ندارند و به واج‌های ساده‌تر تبدیل می‌شوند: ص و ث ← س ، ع ← ء ، ظ و ض ← ز ، ح ← ه. این تبدیل‌ها در مبدل خودکار انجام می‌شود.", true)
            ),
            StageKind.INFO
        ),
        // گام دوم: فقط توضیح؛ در فهرست به‌صورت کارت دیده می‌شود (STEP2_TEXT)
        Stage(
            "zal", 3, "دستور نخست: واژه‌های دارای «ذ»",
            listOf(
                t("فقط واژه‌های زیر و واژه‌هایی که این واژه‌ها در آن‌ها به کار رفته‌اند با حرف «ذ» (Z) نوشته می‌شوند. بقیهٔ حرف‌های فارسی که با «ذ» نوشته می‌شوند، در دبیره ایرانی با «ز» (z) نوشته می‌شوند."),
                t("این قاعده خودکار روی واژه‌ها اعمال می‌شود، ولی می‌توانید آن را خاموش کنید.")
            ),
            StageKind.WORDS, zal, 0, showWordList = true, zalToggle = true
        ),
        Stage(
            "vav_atf", 3, "دستور دوم (الف): واو عطف و ربط",
            listOf(
                t("حرف «و» که میان دو واژه یا دو جمله می‌آید، در دبیره ایرانی با کئلیل (P) نوشته می‌شود."),
                mix(f("نمونه: "), d("gaz P gUl"))
            ),
            StageKind.WORDS, vavAtf, 0, showWordList = true
        ),
        Stage(
            "ezafe", 3, "دستور دوم (ب): کسرهٔ نقش‌نمای اضافه",
            listOf(
                t("کسرهٔ نقش‌نمای اضافه (ـِ) به پایان واژه می‌چسبد و با کئلیل (P) نوشته می‌شود."),
                t("اگر آخرین حرف واژه مصوت باشد، پیش از کسره حرف میانجیِ «ی/y» می‌آید که خوانده می‌شود ولی نوشته نمی‌شود؛ پس کئلیل هم برای کسره و هم برای «ی میانجی + کسره» است."),
                t("پس از کئلیل باید یک واژهٔ مستقل بیاید.")
            ),
            StageKind.WORDS, ezafe, 0, showWordList = true
        ),
        Stage(
            "kaelil", 3, "دستور دوم (ج): ء با کئلیل",
            listOf(
                t("حرف «ع» به «ء» تبدیل می‌شود. ء در آغاز و پایان واژه نوشته نمی‌شود و فقط در میانهٔ واژه می‌آید، به شرطی که میان دو مصوت نباشد. ء با کئلیل (P) نوشته می‌شود."),
                t("خلاصهٔ کاربرد کئلیل: میان واژه = ء ؛ پایان واژه = کسرهٔ نقش‌نما ؛ میان دو واژه = واو عطف و ربط."),
                t("برای نوشتن مصوت‌های کشیده در فارسی معیار از کئلیل استفاده کنید و از حرف‌های مخصوص مصوت کشیده استفاده نکنید.")
            ),
            StageKind.WORDS, kaelil, 0, showWordList = true
        ),
        Stage(
            "vav_moadele", 3, "دستور سوم (الف): واو معادله",
            listOf(
                mix(
                    f("پس از «خ» در برخی واژه‌های بازمانده از پهلوی «و» نوشته می‌شده که امروز تلفظ نمی‌شود. در دبیره ایرانی واو معادله نوشته نمی‌شود (خواهر ← "),
                    d("xahAr"), f("، خواب ← "), d("xab"), f(").")
                ),
                t("دلیل: ناآشنایی فارسی‌زبانان، شکستن قانون نبودن خوشهٔ دوهمخوانی در آغاز واژه، و تلفظ‌ناپذیری برای فارسی‌زبانان.")
            ),
            StageKind.WORDS, vavMoadele, 0, showWordList = true
        ),
        Stage(
            "silent_h", 3, "دستور سوم (ب): «ه» ناخوانا",
            listOf(
                t("در واژه‌هایی که در فارسی با «ه» پایان می‌یابند (جز واژه‌هایی که مصوت + ه دارند و واژهٔ «بِه» که یک میوه است)، آن «ه» ناخواناست و نشانگر ـِ است؛ پس نوشته نمی‌شود: خانه، گَله، دانه، رَمه…"),
                t("اگر به این واژه‌ها کسرهٔ اضافه افزوده شود، کئلیل به آخرشان می‌چسبد: خانه ی من.")
            ),
            StageKind.WORDS, silentH, 0, showWordList = true
        ),
        Stage(
            "mediator", 3, "دستور سوم (ج): حرف‌های میانجی",
            listOf(
                t("حرف‌های میانجی (ک، گ، و، ی) برای فارسی در دبیره ایرانی نوشته نمی‌شوند."),
                t("تنها یک استثنا هست: صفت/اسمی که آخرین حرفش ـِ باشد + «ی» (پسوند اسم‌ساز/صفت‌ساز): زنده+ی ← زندگی، بسته+ی ← بستگی، خانه+ی ← خانگی."),
                t("دلیل: پاک‌کردن گِ میانجی باعث کژتابی خوانی می‌شود؛ زندِئی را نمی‌توان از «زنده‌ای» جدا کرد.")
            ),
            StageKind.WORDS, mediator, 0, showWordList = true
        ),
        Stage(
            "rr", 3, "دستور سوم (د): رّ (rr)",
            listOf(
                t("اگر کاربر حرف «رّ» بنویسد، هم در لاتین و هم در دبیره ایرانی از rr استفاده می‌شود."),
                t("تشدید فقط برای واژه‌های ایرانی نوشته می‌شود. همهٔ واژه‌های عربی باید همان‌گونه که در فارسی گفته می‌شوند نوشته شوند. rr با «ر» کشیده/مشدد (R) یکی نیست.")
            ),
            StageKind.INFO
        )
    )

    const val STEP2_TEXT =
        "گام دوم: این دبیره (خط) هیچ قانون و دستوری ندارد. همهٔ قانون‌ها و دستورهایی که گفته می‌شود برای زبان فارسی است نه برای این دبیره. نیازی به هیچ کاری نیست."

    const val STEP_TITLE_1 = "گام نخستین: آموزش اژم‌ها برای نوشتن زبان فارسی با دبیره ایرانی"
    const val STEP_TITLE_2 = "گام دوم: دستورها و قانون‌های دبیره یا خط"
    const val STEP_TITLE_3 = "گام سوم: دستورها و قانون‌های زبان فارسی و زبان‌های ایرانی برای نوشتن با دبیره ایرانی"
}
