package com.example.persianfontkeyboard.wordgame.learn

import java.text.Normalizer

/**
 * فهرست واژه‌هایی که هر سه نگارش (فارسی-عربی، دبیره ایرانی، لاتین) دارند.
 * مبدل و دستیار «اول» این فهرست را می‌بینند و فقط اگر واژه در آن نبود، قاعده‌ها اجرا می‌شوند.
 * استثناهای شخصی کاربر بر این فهرست مقدم‌اند.
 */
object DabirehWords {

    class Option(val keys: String, val meaning: String, val latin: String = DabirehCore.keysToLatin(keys))

    /** واژه‌های دوگانه؛ گزینهٔ نخست پیش‌فرض است و کاربر می‌تواند دیگری را برگزیند. */
    val homographs: Map<String, List<Option>> by lazy {
        mapOf(
            "خود" to listOf(Option("xUd", "خویشتن، خویش"), Option("xud", "کلاه‌خود")),
            "روی" to listOf(Option("ruyI", "رویِ، چهره"), Option("ruy", "فلز روی")),
            "خوی" to listOf(Option("xUy", "شهر خوی"), Option("xuy", "عرق؛ سرشت")),
            "پهلوی" to listOf(Option("pAhlAVi", "زبان و دوره‌ی پهلوی", "pahlavi"), Option("pAhluP", "پهلویِ (کنارِ)", "pahlu-ye"))
        )
    }

    /** گزینش کاربر (واژه ← شمارهٔ گزینه)؛ از تنظیمات پر می‌شود. */
    var choice: Map<String, Int> = emptyMap()

    class Pick(val word: String, val option: Int, val sure: Boolean, val keys: String)
    class Quiz(val sentence: String, val word: String, val answer: Int)

    /** همنشین‌هایی که نشان می‌دهند کدام گزینه درست است. */
    private val hints: Map<String, List<List<String>>> = mapOf(
        "خود" to listOf(emptyList(), "کلاه زره سپر شمشیر آهنین فولادین جنگاور".split(' ')),
        "روی" to listOf("میز صندلی زمین دیوار سر بام فرش بر".split(' '), "فلز عنصر معدن سرب مس کمبود مکمل آلیاژ قرص".split(' ')),
        "خوی" to listOf("شهر شهرستان فرماندار اهالی بخشدار".split(' '), "عرق سرشت خلق خصلت نیک بد تند".split(' ')),
        "پهلوی" to listOf("زبان خط دوره دودمان متن کتیبه دبیره".split(' '), "من تو او ما شما درد کنار".split(' '))
    )

    /**
     * برای هر واژهٔ دوگانه در [words] گزینه را برمی‌گزیند: گزینش همان مورد ([picks]، به ترتیب واژه‌های دوگانه)
     * ← همنشین‌های نزدیک (دو واژه پیش و پس) ← گزینش همیشگی کاربر.
     */
    fun resolve(words: List<String>, picks: Map<Int, Int> = emptyMap()): List<Pick?> {
        var n = 0
        val plain = words.map { canon(it) }
        return plain.mapIndexed { i, w ->
            val options = homographs[w] ?: return@mapIndexed null
            val nth = n++
            val near = listOf(i - 1, i + 1, i - 2, i + 2).mapNotNull { plain.getOrNull(it) }
            val guess = near.firstNotNullOfOrNull { x ->
                hints[w]?.indexOfFirst { list -> list.any { canon(it) == x } }?.takeIf { it >= 0 }
            } ?: if (w == "پهلوی" && nfc(words[i]).endsWith('\u0650')) 1 else null
            val option = (picks[nth] ?: guess ?: choice[w] ?: 0).coerceIn(0, options.size - 1)
            // «خود» جز در کنار جنگ‌افزار روشن است
            Pick(w, option, nth in picks || guess != null || w == "خود", options[option].keys)
        }
    }

    val quiz: List<Quiz> = listOf(
        Quiz("او خود این کار را کرد.", "خود", 0), Quiz("سرباز زره پوشید و خود بر سر گذاشت.", "خود", 1),
        Quiz("کتاب روی میز است.", "روی", 0), Quiz("روی فلزی است که بدن به آن نیاز دارد.", "روی", 1),
        Quiz("خوی شهری در آذربایجان است.", "خوی", 0), Quiz("خوی از پیشانی‌اش می‌چکید.", "خوی", 1),
        Quiz("او زبان پهلوی می‌خواند.", "پهلوی", 0), Quiz("بیا پهلوی من بنشین.", "پهلوی", 1)
    )

    /** واژه‌های خود کاربر برای وارونهٔ تبدیل (دبیره ← فارسی). */
    var userReverse: Map<String, String> = emptyMap()

    private val list = """
        خواجه=xajI
        سیاوش=siyaVAo
        سیاست=siyasAt
        اولویت=UvlaViyAt
        سیاه=siyah
        سیه=siyAh
        سوال،سؤال=sUal
        موثر،مؤثر=mUAsIr
        هیئت،هیأت=hIyPAt
        موهبت=mUhIbAt
        تعیین=tAPyin
        تبیین=tAbyin
        تزیین=tAzyin
        تمییز=tAmyiz
        تأیید،تایید=tAPyid
        تخییر=tAxyir
        تقیید=tAqyid
        تشییع=tAoyi
        تضییع=tAzyi
        پاییز=payiz
        پایید=payid
        تخییل=tAxyil
        تطییر=tAtyir
        تشیید=tAoyid
        کوروش=kurUo
        داریوش=daryuo
        پیروی=pIyrAVi
        رویا،رؤیا=rUPya
        مودب،مؤدب=mUAdAb
        موخر،مؤخر=mUAxAr
        کوی=kuy
        جوی=juy
        گوی=guy
        شوی=ouy
        پوی=puy
    """.trimIndent().lines().flatMap { line ->
        val (words, keys) = line.trim().split('=')
        words.split('،').map { it to keys }
    }

    /** برای درس «واژه‌های ویژه»: هر نگارش یک ردیف (شکل‌های گوناگون با / جدا می‌شوند). */
    val entries: List<Pair<String, String>>
        get() = list.groupBy { it.second }.map { (k, v) -> v.joinToString(" / ") { it.first } to k }

    private fun canon(s: String) = DabirehCore.canonPersian(s)
    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

    private val byCanon: Map<String, String> by lazy { list.associate { canon(it.first) to it.second } }

    /** واژه‌های درس‌ها: اعراب‌دارها فقط با همان اعراب؛ بی‌اعراب‌های هم‌شکل و ناهمخوان کنار گذاشته می‌شوند. */
    private val lessonWords: List<LearnWord> by lazy {
        LearnContent.stages.filter { it.id != "vire3" && it.id != "zal" }.flatMap { it.words }
            .filter { ' ' !in it.fa }
    }
    private val lessonExact: Map<String, String> by lazy {
        lessonWords.filter { DabirehCore.stripMarks(it.fa) != it.fa }.associate { nfc(it.fa) to it.keys }
    }
    private val lessonPlain: Map<String, String> by lazy {
        lessonWords.filter { DabirehCore.stripMarks(it.fa) == it.fa }.groupBy { canon(it.fa) }
            .filterValues { v -> v.map { it.keys }.distinct().size == 1 }.mapValues { it.value.first().keys }
    }

    private val hasMark = Regex("[\\u064B-\\u0652]")

    private fun chosen(word: String): String? = homographs[word]?.let { it[(choice[word] ?: 0).coerceIn(0, it.size - 1)].keys }

    /** کلید دبیرهٔ واژهٔ فارسی-عربی از فهرست، یا null. */
    fun keysFor(word: String): String? {
        val c = canon(word)
        val kasra = nfc(word).endsWith('\u0650')
        if (c == "پهلوی" && kasra) return "pAhluP"
        chosen(c)?.let { return it }
        return byCanon[c]?.let { if (kasra && !it.endsWith("P")) it + "P" else it }
    }

    /**
     * واژه‌های درس‌ها (سه‌خطی). فقط مبدل و دستیار از آن‌ها استفاده می‌کنند، نه خودِ قاعده‌ها،
     * تا کلیدهای روشن/خاموشِ قاعده‌ها بی‌اثر نشوند.
     */
    fun lessonKeys(word: String): String? =
        lessonExact[nfc(word)] ?: if (hasMark.containsMatchIn(word)) null else lessonPlain[canon(word)]

    private val reverse: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        lessonWords.forEach { out.putIfAbsent(it.keys, DabirehCore.stripMarks(it.fa)) }
        list.asReversed().forEach { out[it.second] = it.first }
        homographs.forEach { (fa, o) -> o.forEach { out[it.keys] = fa } }
        out
    }

    /** فارسی-عربیِ یک واژهٔ دبیره از فهرست. */
    fun faFor(keys: String): String? = userReverse[keys] ?: reverse[keys]

    private val byLatin: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        list.forEach { out[DabirehCore.canonLatin(DabirehCore.keysToLatin(it.second), false)] = it.second }
        homographs.values.flatten().forEach { out[DabirehCore.canonLatin(it.latin, false)] = it.keys }
        out
    }

    fun keysForLatin(latin: String): String? = byLatin[DabirehCore.canonLatin(latin, false)]

    fun latinFor(keys: String): String? = homographs.values.flatten().firstOrNull { it.keys == keys }?.latin

    /** واژه‌های دوگانه‌ای که در متن آمده‌اند. */
    fun homographsIn(text: String): List<String> =
        DabirehCore.faWord.findAll(text).map { canon(it.value) }.filter { it in homographs }.distinct().toList()
}
