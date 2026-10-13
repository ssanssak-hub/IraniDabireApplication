package com.example.persianfontkeyboard.dictionary

/** ورود و خروجی CSV (جداکنندهٔ , ; یا Tab به‌صورت خودکار از سطر اول تشخیص داده می‌شود). */
object DictionaryCsv {

    private val COLUMNS = listOf(
        "term", "farsi", "english", "phonetic", "language", "script",
        "partOfSpeech", "etymology", "notes", "examples", "synonyms", "antonyms", "tags", "iranianWriting"
    )

    fun parse(text: String): List<WordJson> {
        val rows = parseRows(text)
        if (rows.size < 2) return emptyList()
        val header = rows[0].map { it.trim().lowercase() }
        fun idx(name: String) = header.indexOf(name.lowercase())
        if (idx("term") < 0) return emptyList()

        fun cell(r: List<String>, name: String): String? {
            val i = idx(name)
            return if (i in r.indices) r[i].trim().ifEmpty { null } else null
        }
        fun list(r: List<String>, name: String): List<String>? =
            cell(r, name)?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }

        val customCols = header.mapIndexedNotNull { i, h ->
            if (h.startsWith("custom:")) i to rows[0][i].trim().substring(7).trim() else null
        }.filter { it.second.isNotEmpty() }

        return rows.drop(1).filter { r -> r.any { it.isNotBlank() } }.map { r ->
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

    fun toCsv(words: List<WordEntity>): String {
        val sb = StringBuilder()
        val customKeys = words.flatMap { it.customValues().keys }.distinct()
        sb.append((COLUMNS + customKeys.map { "custom:$it" }).joinToString(",")).append("\r\n")
        for (w in words) {
            val cells = listOf(
                w.term, w.farsi, w.english, w.phonetic, LanguageCatalog.label(w.language), w.script,
                w.partOfSpeech, w.etymology, w.notes,
                w.examples.joinToString(" | "), w.synonyms.joinToString(" | "),
                w.antonyms.joinToString(" | "), w.tags.joinToString(" | "), w.iranianWriting
            ) + customKeys.map { w.customValues()[it].orEmpty() }
            sb.append(cells.joinToString(",") { esc(it) }).append("\r\n")
        }
        return sb.toString()
    }
}
