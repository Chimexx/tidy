package com.chimezie.tidy.core.view

/** A comma, semicolon or tab separated table. */
data class Table(val head: List<String>, val rows: List<List<String>>, val more: Boolean = false) {
    val columns: Int get() = head.size

    /** Rows ordered by one column: as numbers where both cells are numbers, otherwise as words. */
    fun sorted(column: Int, ascending: Boolean): List<List<String>> {
        val by = Comparator<List<String>> { a, b ->
            val x = a[column]; val y = b[column]
            val m = number(x); val n = number(y)
            if (m != null && n != null) m.compareTo(n) else x.compareTo(y, ignoreCase = true)
        }
        return rows.sortedWith(if (ascending) by else by.reversed())
    }

    companion object {
        fun number(s: String): Double? = s.trim().replace(",", "").toDoubleOrNull()

        /** The first row is the heading. Short rows are filled out so every row has every column. */
        fun read(text: String, limit: Int = 5_000): Table {
            val mark = separator(text)
            val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val cell = StringBuilder()
            var quoted = false; var i = 0; var more = false
            fun endCell() { row.add(cell.toString()); cell.clear() }
            fun endRow() { endCell(); if (row.size > 1 || row[0].isNotEmpty()) rows.add(row); row = ArrayList() }
            while (i < text.length) {
                val ch = text[i]
                if (quoted) {
                    if (ch != '"') cell.append(ch)
                    else if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ }
                    else quoted = false
                } else when (ch) {
                    '"' -> if (cell.isEmpty()) quoted = true else cell.append(ch)
                    mark -> endCell()
                    '\n' -> endRow()
                    '\r' -> {}
                    else -> cell.append(ch)
                }
                i++
                if (rows.size > limit) { more = true; break }
            }
            if (!more && (cell.isNotEmpty() || row.isNotEmpty())) endRow()
            if (rows.isEmpty()) return Table(emptyList(), emptyList())
            val width = rows.maxOf { it.size }
            val full = rows.map { r -> if (r.size == width) r else r + List(width - r.size) { "" } }
            return Table(full[0], full.drop(1).take(limit), more)
        }

        private fun separator(text: String): Char {
            val first = StringBuilder(); var quoted = false
            for (ch in text) { if (ch == '"') quoted = !quoted else if (!quoted) { if (ch == '\n') break; first.append(ch) } }
            return listOf(',', ';', '\t').maxBy { m -> first.count { it == m } }
        }
    }
}
