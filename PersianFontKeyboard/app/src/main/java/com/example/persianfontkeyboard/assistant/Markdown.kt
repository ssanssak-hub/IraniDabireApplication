package com.example.persianfontkeyboard.assistant

/** مارک‌داون ساده (تیتر، پررنگ، کد، فهرست) بدون وابستگی؛ متن تمیز و بازه‌های قالب را می‌دهد. */
object Markdown {
    enum class Kind { BOLD, CODE, HEADING }
    class Span(val start: Int, val end: Int, val kind: Kind)
    class Result(val text: String, val spans: List<Span>)

    private val fence = Regex("(?s)```[^\\n]*\\n(.*?)(?:```|$)")
    private val inline = Regex("\\*\\*(.+?)\\*\\*|`([^`\\n]+)`")

    fun codeBlocks(source: String) = fence.findAll(source).joinToString("\n\n") { it.groupValues[1].trimEnd() }

    fun parse(source: String): Result {
        val out = StringBuilder()
        val spans = ArrayList<Span>()
        fun add(text: String, kind: Kind?) {
            if (kind != null) spans.add(Span(out.length, out.length + text.length, kind))
            out.append(text)
        }
        fun prose(block: String) = block.split('\n').forEachIndexed { i, raw ->
            if (i > 0) out.append('\n')
            val heading = raw.startsWith("#")
            val line = if (heading) raw.trimStart('#').trim() else raw.replace(Regex("^(\\s*)[*-] "), "$1• ")
            val from = out.length
            var last = 0
            inline.findAll(line).forEach {
                add(line.substring(last, it.range.first), null)
                if (it.groups[1] != null) add(it.groupValues[1], Kind.BOLD) else add(it.groupValues[2], Kind.CODE)
                last = it.range.last + 1
            }
            add(line.substring(last), null)
            if (heading) spans.add(Span(from, out.length, Kind.HEADING))
        }
        var last = 0
        fence.findAll(source).forEach {
            prose(source.substring(last, it.range.first))
            add(it.groupValues[1].trimEnd(), Kind.CODE)
            last = it.range.last + 1
        }
        prose(source.substring(last))
        return Result(out.toString(), spans)
    }
}
