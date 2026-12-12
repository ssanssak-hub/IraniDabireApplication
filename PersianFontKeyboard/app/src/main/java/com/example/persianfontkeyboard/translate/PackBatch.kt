package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import java.util.Locale

/**
 * منطق خالصِ «افزودن گروهی فایل‌های زبان» (تا ۱۰۰ فایل برای زبان مبدأ و تا ۱۰۰ فایل برای زبان مقصد).
 * بدون وابستگی به اندروید است تا آزمون واحد بشود؛ صفحهٔ [TranslatePackBatchActivity] فقط فایل می‌خواند و این‌جا را صدا می‌زند.
 *
 * ادغام (merge) = همهٔ فایل‌های هم‌فرمتِ یک زبان (مثلاً چند strings.xml یا چند json) قبل از جفت‌کردن به یک فایل تبدیل شوند.
 * بدون ادغام، هر فایل مبدأ با فایل هم‌نامِ مقصد جفت می‌شود و برای هر جفت یک بسته ساخته می‌شود.
 */
object PackBatch {

    const val MAX_FILES = 100

    /** یک فایل خوانده‌شده با نام نمایشی. */
    class Named(val name: String, val parsed: PackParsed)

    /** یک بستهٔ آمادهٔ افزودن. */
    class Built(val name: String, val items: List<Pair<String, String>>, val sources: Int)

    enum class Kind { EMPTY, NO_SOURCE, NO_TARGET, NO_SHARED_KEYS, NO_MATCH_TARGET, NO_MATCH_SOURCE }

    /** هشدار ساختاریافته (متن محلی‌شده را صفحه می‌سازد). [name] نام فایل یا قالب است. */
    class Warn(val kind: Kind, val name: String)

    class Output(val packs: List<Built>, val warnings: List<Warn>)

    /** پسوند کوچک‌شدهٔ فایل («json»، «xml» …)؛ بدون پسوند = «». */
    fun format(name: String): String =
        if ('.' in name) name.substringAfterLast('.').lowercase(Locale.ROOT) else ""

    /**
     * «ریشهٔ» نام فایل برای جفت‌کردن: بدون پسوند، کوچک‌حرف و بدون نشانهٔ زبان‌های انتخاب‌شده.
     * values-fa_strings.xml و strings_en.xml هر دو می‌شوند «strings».
     */
    fun stem(name: String, langs: Set<String>): String {
        val base = name.substringAfterLast('/').substringBeforeLast('.')
        return base.split(Regex("[^A-Za-z0-9]+"))
            .filter { it.isNotEmpty() }
            .filter { tok -> !(tok.length in 2..3 && PackText.langFromWord(tok) in langs) && !tok.equals("values", true) }
            .joinToString("_") { it.lowercase(Locale.ROOT) }
    }

    /** حداکثر [MAX_FILES] فایل؛ دوم = تعداد فایل‌های اضافه که کنار گذاشته شد. */
    fun <T> limit(files: List<T>): Pair<List<T>, Int> =
        if (files.size <= MAX_FILES) files to 0 else files.take(MAX_FILES) to (files.size - MAX_FILES)

    /**
     * چند نقشهٔ کلید←متن هم‌فرمت را در یکی ادغام می‌کند. فایل‌ها به ترتیب ریشهٔ نام مرتب می‌شوند تا نتیجه پایدار باشد.
     * اگر یک کلید در دو فایل با متن متفاوت بیاید، دومی با پیشوند «ریشه::کلید» نگه داشته می‌شود تا چیزی گم نشود.
     */
    fun mergeMaps(files: List<Named>, langs: Set<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val ordered = files.sortedWith(compareBy({ stem(it.name, langs) }, { it.name }))
        for (f in ordered) {
            val k = f.parsed as? PackParsed.Keys ?: continue
            val st = stem(f.name, langs)
            for ((key, v) in k.map) {
                val have = out[key]
                when {
                    have == null -> out[key] = v
                    have == v -> Unit
                    else -> out[if (st.isEmpty()) "${f.name}::$key" else "$st::$key"] = v
                }
            }
        }
        return out
    }

    private fun pairsOf(f: Named, from: String, to: String): List<Pair<String, String>> {
        val p = f.parsed as? PackParsed.Pairs ?: return emptyList()
        // فایلی که خودش می‌گوید برعکس است (مثلاً fa→en) جهتش را برمی‌گردانیم
        val reversed = p.from != null && p.to != null && p.from == to && p.to == from
        return if (reversed) p.items.map { it.second to it.first } else p.items
    }

    /** متن محلی‌شدهٔ یک هشدار (هم صفحهٔ افزودن گروهی و هم صفحهٔ بسته‌ها استفاده می‌کنند). */
    fun warnText(w: Warn): String = when (w.kind) {
        Kind.EMPTY -> AppLang.t("خالی بود: ", "Empty: ")
        Kind.NO_SOURCE -> AppLang.t("فایل مبدأ ندارد: ", "No source file: ")
        Kind.NO_TARGET -> AppLang.t("فایل مقصد ندارد: ", "No target file: ")
        Kind.NO_SHARED_KEYS -> AppLang.t("کلید مشترک ندارد: ", "No shared keys: ")
        Kind.NO_MATCH_TARGET -> AppLang.t("همتای مقصد پیدا نشد: ", "No target counterpart: ")
        Kind.NO_MATCH_SOURCE -> AppLang.t("همتای مبدأ پیدا نشد: ", "No source counterpart: ")
    } + w.name

    /** نتیجهٔ جداسازی خودکار: بسته‌های ساخته‌شده، هشدارها و فایل‌هایی که زبانشان معلوم نشد. */
    class Auto(val packs: List<Built>, val warnings: List<Warn>, val unassigned: List<Named>, val from: String?, val to: String?)

    /** زبان یک فایل تک‌زبانه: از خود فایل (مثل @@locale)، بعد از نامش، و در آخر از روی خطِ محتوایش. */
    fun langOf(f: Named): String? {
        val k = f.parsed as? PackParsed.Keys
        return k?.lang ?: PackText.guessLangs(f.name).firstOrNull()
            // آخرین راه: از روی خط (فارسی، لاتین …) محتوای فایل
            ?: k?.let { PackLang.detectColumn(it.map.values.take(200).toList()) }
    }

    /**
     * چند فایل تک‌زبانه (بیش از دو تا) را خودکار به «مبدأ» و «مقصد» تقسیم می‌کند:
     * دو زبانی که بیشترین فایل را دارند انتخاب می‌شوند («en» اگر باشد مبدأ است)، فایل‌های هر زبان بر اساس ریشهٔ نام جفت می‌شوند
     * و بقیه (زبان نامشخص یا سوم) در [Auto.unassigned] می‌مانند.
     */
    fun autoAssign(files: List<Named>): Auto {
        val keyed = files.filter { it.parsed is PackParsed.Keys }
        val votes = LinkedHashMap<String, Int>()
        for (f in keyed) langOf(f)?.let { votes[it] = (votes[it] ?: 0) + 1 }
        if (votes.size < 2) return Auto(emptyList(), emptyList(), keyed, null, null)
        val top = votes.entries.sortedByDescending { it.value }.take(2).map { it.key }
        val from = if ("en" in top) "en" else top[0]
        val to = top.first { it != from }
        val src = keyed.filter { langOf(it) == from }
        val dst = keyed.filter { langOf(it) == to }
        val rest = keyed.filter { val l = langOf(it); l != from && l != to }
        val out = build(src, dst, from, to, merge = false)
        return Auto(out.packs, out.warnings, rest, from, to)
    }

    private val SEPARATORS = Regex("[._\\[\\]:/\\\\]")
    private val CAMEL = Regex("[a-z][A-Z]")

    /** شناسهٔ برنامه‌نویسی (app.title، ok_button، okButton، menu[0]، item2) نه واژه یا جمله. */
    private fun idLike(k: String): Boolean =
        k.none { it == ' ' } && (
            SEPARATORS.containsMatchIn(k) || CAMEL.containsMatchIn(k) ||
                (k.any { it.isLetter() } && k.any { it.isDigit() })
            )

    /**
     * آیا کلیدهای این فایل خودشان واژه یا جمله‌اند (مثل {"apple": "سیب"})، نه شناسه‌هایی مثل «app.title»؟
     * واژهٔ تکِ لاتین (apple) شناسه حساب نمی‌شود؛ شناسه نشانهٔ جداکننده، camelCase یا حرف‌وعدد دارد.
     */
    fun looksLikeSourceText(map: Map<String, String>): Boolean {
        if (map.isEmpty()) return false
        val keys = map.keys.take(200)
        return keys.count { !idLike(it) } * 10 >= keys.size * 6
    }

    /**
     * ساخت بسته‌ها.
     * @param src فایل‌های زبان مبدأ  @param dst فایل‌های زبان مقصد
     * @param merge فایل‌های هم‌فرمت هر زبان پیش از جفت‌کردن در یکی ادغام شوند؟
     */
    fun build(src: List<Named>, dst: List<Named>, from: String, to: String, merge: Boolean): Output {
        val packs = ArrayList<Built>()
        val warn = ArrayList<Warn>()
        val langs = setOf(from, to)

        // ── فایل‌هایی که خودشان جفت (مبدأ، مقصد) دارند: TSV، CSV، TMX، PO …
        val bilingual = (src + dst).filter { it.parsed is PackParsed.Pairs }
        if (merge) {
            for ((fmt, group) in bilingual.groupBy { format(it.name) }.toSortedMap()) {
                val items = group.flatMap { pairsOf(it, from, to) }
                if (items.isEmpty()) warn.add(Warn(Kind.EMPTY, "." + fmt)) else packs.add(Built("merged-" + fmt.ifEmpty { "txt" }, items, group.size))
            }
        } else {
            for (f in bilingual) {
                val items = pairsOf(f, from, to)
                if (items.isEmpty()) warn.add(Warn(Kind.EMPTY, f.name)) else packs.add(Built(f.name.substringBeforeLast('.'), items, 1))
            }
        }

        // ── فایل‌های تک‌زبانه (کلید ← متن) که باید با فایل زبان مقابل جفت شوند
        val sk = src.filter { it.parsed is PackParsed.Keys }
        val dk = dst.filter { it.parsed is PackParsed.Keys }
        if (sk.isEmpty() && dk.isEmpty()) return Output(packs, warn)

        if (merge) {
            val sf = sk.groupBy { format(it.name) }
            val df = dk.groupBy { format(it.name) }
            for (fmt in (sf.keys + df.keys).toSortedSet()) {
                val a = sf[fmt]
                val b = df[fmt]
                if (a == null || b == null) {
                    warn.add(Warn(if (a == null) Kind.NO_SOURCE else Kind.NO_TARGET, "." + fmt))
                    continue
                }
                val items = PackText.mergeKeys(mergeMaps(a, langs), mergeMaps(b, langs))
                if (items.isEmpty()) warn.add(Warn(Kind.NO_SHARED_KEYS, "." + fmt)) else packs.add(Built("merged-" + fmt.ifEmpty { "txt" }, items, a.size + b.size))
            }
            return Output(packs, warn)
        }

        // بدون ادغام: جفت‌کردن با ریشهٔ نام (و هم‌فرمت بودن)، بعد با ریشهٔ نام تنها، بعد تک‌مانده‌ها
        val freeD = ArrayList(dk)
        val pairs = ArrayList<Pair<Named, Named>>()
        val leftS = ArrayList<Named>()
        for (a in sk) {
            val sa = stem(a.name, langs)
            val m = freeD.firstOrNull { stem(it.name, langs) == sa && format(it.name) == format(a.name) }
                ?: freeD.firstOrNull { stem(it.name, langs) == sa }
            if (m != null) {
                freeD.remove(m)
                pairs.add(a to m)
            } else leftS.add(a)
        }
        if (leftS.size == 1 && freeD.size == 1) {
            pairs.add(leftS[0] to freeD[0])
            leftS.clear()
            freeD.clear()
        }
        for (x in leftS) warn.add(Warn(Kind.NO_MATCH_TARGET, x.name))
        for (x in freeD) warn.add(Warn(Kind.NO_MATCH_SOURCE, x.name))
        for ((a, b) in pairs) {
            val items = PackText.mergeKeys((a.parsed as PackParsed.Keys).map, (b.parsed as PackParsed.Keys).map)
            if (items.isEmpty()) warn.add(Warn(Kind.NO_SHARED_KEYS, a.name + " + " + b.name))
            else packs.add(Built(a.name.substringBeforeLast('.') + " + " + b.name.substringBeforeLast('.'), items, 2))
        }
        return Output(packs, warn)
    }
}
