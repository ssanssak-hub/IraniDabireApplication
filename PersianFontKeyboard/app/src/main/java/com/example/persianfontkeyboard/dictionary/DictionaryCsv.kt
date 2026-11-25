package com.example.persianfontkeyboard.dictionary

/**
 * ورود و خروجی جدول‌های دیکشنری: CSV (جداکنندهٔ , ; یا Tab به‌صورت خودکار از سطر اول تشخیص داده می‌شود)
 * و همان جدول در Excel (.xlsx) و Word (.docx). همهٔ این قالب‌ها یک «جدول» از رشته‌ها هستند:
 * سطر اول سرستون، بقیه واژه‌ها؛ [parseTable] و [toRows] مشترک‌اند.
 */
object DictionaryCsv {

    private val COLUMNS = listOf(
        "term", "farsi", "english", "phonetic", "language", "script",
        "partOfSpeech", "etymology", "notes", "examples", "synonyms", "antonyms", "tags", "iranianWriting"
    )

    /** نام‌های جایگزین سرستون (فارسی و انگلیسی) برای هر ستون؛ مقایسه بدون حساسیت به حروف، فاصله و نیم‌فاصله. */
    private val ALIASES: Map<String, List<String>> = mapOf(
        "term" to listOf("term", "word", "headword", "entry", "واژه", "کلمه", "لغت", "واژه اصلی", "سرواژه"),
        "farsi" to listOf("farsi", "persian", "meaning", "translation", "فارسی", "معنی", "معنا", "ترجمه", "برابر فارسی"),
        "english" to listOf("english", "انگلیسی", "برابر انگلیسی"),
        "phonetic" to listOf("phonetic", "pronunciation", "آوانگاری", "تلفظ", "آوا"),
        "language" to listOf("language", "lang", "زبان"),
        "script" to listOf("script", "دبیره", "خط", "نوشتار"),
        "partOfSpeech" to listOf("partOfSpeech", "part of speech", "pos", "نقش دستوری", "نقش واژه", "نوع واژه", "نقش"),
        "etymology" to listOf("etymology", "ریشه", "ریشه شناسی", "ریشه‌شناسی"),
        "notes" to listOf("notes", "note", "یادداشت", "یادداشت‌ها", "توضیح", "توضیحات"),
        "examples" to listOf("examples", "example", "مثال", "مثال‌ها", "نمونه"),
        "synonyms" to listOf("synonyms", "synonym", "مترادف", "مترادف‌ها"),
        "antonyms" to listOf("antonyms", "antonym", "متضاد", "متضادها"),
        "tags" to listOf("tags", "tag", "برچسب", "برچسب‌ها"),
        "iranianWriting" to listOf("iranianWriting", "iranian writing", "نگارش ایرانی", "دبیره ایرانی", "نگارش با دبیره ایرانی")
    )

    /** سرستون را برای مقایسه یکسان می‌کند: حروف کوچک، بدون فاصله/خط‌تیره/زیرخط/نیم‌فاصله/کشیده، ي و ك عربی ← ی و ک. */
    private fun normHeader(s: String): String =
        s.trim().lowercase()
            .replace('ي', 'ی').replace('ك', 'ک')
            .filterNot { it.isWhitespace() || it == '_' || it == '-' || it == '.' || it == '\u200c' || it == '\u0640' || it == '\uFEFF' }

    private val CANON: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for ((canon, names) in ALIASES) for (n in names) {
            val k = normHeader(n)
            if (!m.containsKey(k)) m[k] = canon
        }
        m
    }

    /** متن CSV ← واژه‌ها. */
    fun parse(text: String): List<WordJson> = parseTable(parseRows(text))

    /**
     * جدول (سطر اول سرستون) ← واژه‌ها.
     *
     * @param headerless برای Excel و Word: اگر سرستونِ «term/واژه» پیدا نشد، به‌جای شکست، ستون اول را واژه، دوم را معنی
     *   فارسی و سوم را انگلیسی بگیر (جدولی که کاربر خودش بدون سرستون ساخته). اگر بعضی سرستون‌ها شناخته شدند
     *   (مثلاً «معنی»)، همان‌ها حفظ می‌شوند و ستونِ نخستِ شناخته‌نشده واژه است.
     */
    fun parseTable(rows: List<List<String>>, headerless: Boolean = false): List<WordJson> {
        if (rows.isEmpty()) return emptyList()
        val rawHeader = rows[0]
        val colOf = HashMap<String, Int>()
        rawHeader.forEachIndexed { i, h ->
            val canon = CANON[normHeader(h)]
            if (canon != null && !colOf.containsKey(canon)) colOf[canon] = i
        }

        val dataRows: List<List<String>>
        if ("term" in colOf) {
            dataRows = rows.drop(1)
        } else if (!headerless) {
            return emptyList()
        } else if (colOf.isEmpty()) {
            // جدول کاملاً بدون سرستون
            colOf["term"] = 0
            colOf["farsi"] = 1
            colOf["english"] = 2
            dataRows = rows
        } else {
            val used = colOf.values.toSet()
            val termCol = rawHeader.indices.firstOrNull { it !in used } ?: return emptyList()
            colOf["term"] = termCol
            dataRows = rows.drop(1)
        }
        if (dataRows.isEmpty()) return emptyList()

        fun cell(r: List<String>, key: String): String? {
            val i = colOf[key] ?: return null
            return if (i in r.indices) r[i].trim().ifEmpty { null } else null
        }
        fun list(r: List<String>, key: String): List<String>? =
            cell(r, key)?.split('|', '\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null }

        val customCols = rawHeader.mapIndexedNotNull { i, h ->
            if (h.trim().lowercase().startsWith("custom:")) i to h.trim().substring(7).trim() else null
        }.filter { it.second.isNotEmpty() }

        return dataRows.filter { r -> r.any { it.isNotBlank() } }.map { r ->
            WordJson(
                custom = customCols.mapNotNull { (i, name) ->
                    r.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() }?.let { name to it }
                }.toMap().ifEmpty { null },
                term = cell(r, "term"), farsi = cell(r, "farsi"), english = cell(r, "english"),
                phonetic = cell(r, "phonetic"), language = cell(r, "language"), script = cell(r, "script"),
                partOfSpeech = cell(r, "partOfSpeech"), etymology = cell(r, "etymology"), notes = cell(r, "notes"),
                examples = list(r, "examples"), synonyms = list(r, "synonyms"),
                antonyms = list(r, "antonyms"), tags = list(r, "tags"),
                iranianWriting = cell(r, "iranianWriting")
            )
        }
    }

    /**
     * متن آزاد Word (بدون جدول) ← جدول دوستونه «واژه | معنی». هر بند یک واژه است و با اولین جداکنندهٔ
     * Tab، «=»، «–»، «—»، « - » یا «:» به دو نیم می‌شود؛ بندهای بدون جداکننده نادیده گرفته می‌شوند.
     * خروجی سطر اول سرستون دارد و برای [parseTable] آماده است.
     */
    fun tableFromLines(lines: List<String>): List<List<String>> {
        val seps = listOf("\t", "=", " – ", " — ", " - ", ":", "：")
        val out = ArrayList<List<String>>()
        out.add(listOf("term", "farsi"))
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            for (sep in seps) {
                val i = line.indexOf(sep)
                if (i > 0) {
                    val a = line.substring(0, i).trim()
                    val b = line.substring(i + sep.length).trim()
                    if (a.isNotEmpty() && b.isNotEmpty()) out.add(listOf(a, b))
                    break
                }
            }
        }
        return out
    }

    private fun parseRows(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = listOf(',', ';', '\t').maxByOrNull { d -> firstLine.count { it == d } } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    delim -> { row.add(sb.toString()); sb.setLength(0) }
                    '\n' -> {
                        row.add(sb.toString()); sb.setLength(0)
                        rows.add(row); row = ArrayList()
                    }
                    '\r' -> Unit
                    else -> sb.append(c)
                }
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) {
            row.add(sb.toString())
            rows.add(row)
        }
        return rows
    }

    private fun esc(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /**
     * واژه‌ها ← جدول (سطر اول سرستون؛ ستون‌های سفارشی با پیشوند custom:).
     * @param dropEmptyColumns ستون‌هایی که برای همهٔ واژه‌ها خالی‌اند حذف شوند (به‌جز term و farsi)؛
     *   برای Word که صفحه عرض محدود دارد.
     */
    fun toRows(words: List<WordEntity>, dropEmptyColumns: Boolean = false): List<List<String>> {
        val customKeys = words.flatMap { it.customValues().keys }.distinct()
        val header = COLUMNS + customKeys.map { "custom:$it" }
        val rows = ArrayList<List<String>>(words.size + 1)
        for (w in words) {
            val custom = w.customValues()
            rows.add(
                listOf(
                    w.term, w.farsi, w.english, w.phonetic, LanguageCatalog.label(w.language), w.script,
                    w.partOfSpeech, w.etymology, w.notes,
                    w.examples.joinToString(" | "), w.synonyms.joinToString(" | "),
                    w.antonyms.joinToString(" | "), w.tags.joinToString(" | "), w.iranianWriting
                ) + customKeys.map { custom[it].orEmpty() }
            )
        }
        val keep = header.indices.filter { c ->
            !dropEmptyColumns || c < 2 || rows.any { it[c].isNotBlank() }
        }
        return listOf(keep.map { header[it] }) + rows.map { r -> keep.map { r[it] } }
    }

    fun toCsv(words: List<WordEntity>): String = rowsToCsv(toRows(words))

    /**
     * هر جدولی از رشته‌ها ← متن CSV (جداکنندهٔ «,»، پایان سطر CRLF؛ سلول‌های دارای ویرگول، گیومه یا خط‌جدید در گیومه).
     * بایت‌اوردر مارک (BOM) را نمی‌گذارد؛ نویسندهٔ فایل می‌گذارد تا Excel فارسی را درست بخواند.
     */
    fun rowsToCsv(rows: List<List<String>>): String {
        val sb = StringBuilder()
        for (row in rows) sb.append(row.joinToString(",") { esc(it) }).append("\r\n")
        return sb.toString()
    }
}
