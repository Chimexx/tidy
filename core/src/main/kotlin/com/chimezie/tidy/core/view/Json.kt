package com.chimezie.tidy.core.view

/** Checks and lays out JSON. Numbers and strings are kept exactly as written; only the spacing changes. */
object Json {
    class Bad(val line: Int) : Exception("Not valid JSON: check line $line")

    fun pretty(text: String): String = Reader(text).run { val out = StringBuilder(); space(); value(out, 0); space(); if (at < text.length) fail(); out.toString() }

    /** Null when [text] is good JSON, otherwise what is wrong with it. */
    fun problem(text: String): String? = if (text.isBlank()) null else try { pretty(text); null } catch (x: Bad) { x.message }

    private class Reader(val s: String) {
        var at = 0
        fun fail(): Nothing = throw Bad(s.take(at.coerceAtMost(s.length)).count { it == '\n' } + 1)
        fun space() { while (at < s.length && s[at] in " \t\n\r") at++ }
        private fun peek() = if (at < s.length) s[at] else fail()

        fun value(out: StringBuilder, depth: Int) {
            if (depth > 200) fail()
            when (peek()) {
                '{' -> block(out, depth, '}') { string(out); space(); if (peek() != ':') fail(); at++; space(); out.append(": "); value(out, depth + 1) }
                '[' -> block(out, depth, ']') { value(out, depth + 1) }
                '"' -> string(out)
                else -> {
                    val m = plain.matchAt(s, at) ?: fail()
                    out.append(m.value); at += m.value.length
                }
            }
        }

        private fun block(out: StringBuilder, depth: Int, close: Char, item: () -> Unit) {
            out.append(s[at++]); space()
            if (peek() == close) { out.append(s[at++]); return }
            while (true) {
                out.append('\n').append("  ".repeat(depth + 1))
                item(); space()
                if (peek() == ',') { out.append(s[at++]); space(); continue }
                if (peek() != close) fail()
                out.append('\n').append("  ".repeat(depth)).append(s[at++]); return
            }
        }

        private fun string(out: StringBuilder) {
            if (peek() != '"') fail()
            val from = at++
            while (true) {
                val ch = peek()
                if (ch == '"') break
                if (ch < ' ') fail()
                if (ch == '\\') { at++; if (peek() !in "\"\\/bfnrtu") fail() }
                at++
            }
            out.append(s, from, ++at)
        }
    }

    private val plain = Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?|true|false|null""")
}
