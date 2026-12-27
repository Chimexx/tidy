package com.chimezie.tidy.browse

import com.chimezie.tidy.core.Line
import com.chimezie.tidy.core.browse.Entry

/** Home as it last looked, kept as text. It is shown at once when the app opens, and brought up to date a moment later. */
internal object LastHome {
    fun write(h: Home): String = (
        h.volumes.map { Line.of("V", it.name, it.path, it.total, it.free, it.removable) } +
            h.recent.map { Line.of("R", it.path, it.size, it.modified) } + h.favourites.map { Line.of("F", it) } + Line.of("N", h.fresh, h.trash)
        ).joinToString("\n")

    fun read(text: String?): Home {
        val all = text.orEmpty().lines().filter { it.isNotEmpty() }.map(Line::parse).groupBy({ it[0] }, { it.drop(1) })
        return runCatching {
            val (fresh, trash) = all["N"]?.first() ?: listOf("0", "0")
            Home(
                all["R"].orEmpty().map { Entry(it[0], false, it[1].toLong(), it[2].toLong()) }, fresh.toInt(), all["F"].orEmpty().map { it[0] },
                all["V"].orEmpty().map { Volume(it[0], it[1], it[2].toLong(), it[3].toLong(), it[4].toBoolean()) }, trash.toLong(),
            )
        }.getOrDefault(Home())
    }
}
