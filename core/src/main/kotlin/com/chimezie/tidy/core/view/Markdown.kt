package com.chimezie.tidy.core.view

/** A run of words that look alike. */
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val struck: Boolean = false, val link: String? = null)

sealed interface Block {
    data class Heading(val level: Int, val text: List<Span>) : Block
    data class Para(val text: List<Span>) : Block
    /** [mark] is a number like "2." or null for a dot. [done] is set for a tick-box line. */
    data class Item(val depth: Int, val mark: String?, val done: Boolean?, val text: List<Span>) : Block
    data class Code(val text: String) : Block
    data class Quote(val text: List<Span>) : Block
    data class Grid(val head: List<String>, val rows: List<List<String>>) : Block
    data object Rule : Block
}

/** The parts of Markdown that notes and read-me files use. */
object Markdown {
    private val heading = Regex("""^(#{1,6})\s+(.*?)\s*#*$""")
    private val item = Regex("""^(\s*)(?:[-*+]|(\d{1,9}[.)]))\s+(?:\[([ xX])]\s+)?(.*)$""")
    private val rule = Regex("""^\s{0,3}(?:(?:-\s*){3,}|(?:\*\s*){3,}|(?:_\s*){3,})$""")
    private val divider = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$""")
    private val inline = Regex("""`([^`]+)`|\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|\*([^*\s][^*]*?)\*|(?<![\p{L}\p{N}])_([^_]+?)_(?![\p{L}\p{N}])|!?\[([^\]]*)]\(([^)\s]+)[^)]*\)""")

    fun read(text: String): List<Block> {
        val lines = text.split('\n'); val out = ArrayList<Block>(); val para = StringBuilder(); val quote = StringBuilder()
        fun flush() {
            if (para.isNotEmpty()) { out += Block.Para(spans(para.toString())); para.clear() }
            if (quote.isNotEmpty()) { out += Block.Quote(spans(quote.toString())); quote.clear() }
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]; val trimmed = line.trim()
            val h = heading.matchEntire(trimmed); val l = item.matchEntire(line)
            when {
                trimmed.startsWith("```") || trimmed.startsWith("~~~") -> {
                    flush()
                    val fence = trimmed.take(3); val code = ArrayList<String>()
                    while (++i < lines.size && !lines[i].trim().startsWith(fence)) code += lines[i]
                    out += Block.Code(code.joinToString("\n"))
                }
                trimmed.isEmpty() -> flush()
                h != null -> { flush(); out += Block.Heading(h.groupValues[1].length, spans(h.groupValues[2])) }
                rule.matches(line) -> { flush(); out += Block.Rule }
                l != null -> {
                    flush()
                    val (indent, number, box, words) = l.destructured
                    out += Block.Item(indent.replace("\t", "  ").length / 2, number.ifEmpty { null }, box.ifEmpty { null }?.let { it != " " }, spans(words))
                }
                trimmed.startsWith(">") -> { if (para.isNotEmpty()) flush(); if (quote.isNotEmpty()) quote.append(' '); quote.append(trimmed.removePrefix(">").trim()) }
                trimmed.startsWith("|") && i + 1 < lines.size && divider.matches(lines[i + 1]) -> {
                    flush()
                    val head = cells(trimmed); val rows = ArrayList<List<String>>()
                    i += 1
                    while (i + 1 < lines.size && lines[i + 1].trim().startsWith("|")) { val r = cells(lines[++i].trim()); rows += List(head.size) { r.getOrElse(it) { "" } } }
                    out += Block.Grid(head, rows)
                }
                else -> { if (quote.isNotEmpty()) flush(); if (para.isNotEmpty()) para.append(' '); para.append(trimmed) }
            }
            i++
        }
        flush()
        return out
    }

    private fun cells(line: String) = line.removePrefix("|").removeSuffix("|").split('|').map { c -> spans(c.trim()).joinToString("") { it.text } }

    fun spans(text: String, base: Span = Span("")): List<Span> {
        val out = ArrayList<Span>(); var from = 0
        for (m in inline.findAll(text)) {
            if (m.range.first > from) out += base.copy(text = text.substring(from, m.range.first))
            val g = m.groups
            when {
                g[1] != null -> out += base.copy(text = g[1]!!.value, code = true)
                g[2] != null || g[3] != null -> out += spans((g[2] ?: g[3])!!.value, base.copy(bold = true))
                g[4] != null -> out += spans(g[4]!!.value, base.copy(struck = true))
                g[5] != null || g[6] != null -> out += spans((g[5] ?: g[6])!!.value, base.copy(italic = true))
                else -> out += base.copy(text = g[7]!!.value.ifEmpty { g[8]!!.value }, link = g[8]!!.value)
            }
            from = m.range.last + 1
        }
        if (from < text.length) out += base.copy(text = text.substring(from))
        return out
    }
}
