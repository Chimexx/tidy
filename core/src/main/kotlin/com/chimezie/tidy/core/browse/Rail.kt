package com.chimezie.tidy.core.browse

/** Places take you somewhere; actions work on the files you've marked. */
enum class RailGroup { PLACES, ACTIONS }

/** Everything that can sit on the side bar. */
enum class RailItem(val group: RailGroup, val label: String) {
    HOME(RailGroup.PLACES, "Home"),
    PHONE(RailGroup.PLACES, "Phone storage"),
    DOWNLOADS(RailGroup.PLACES, "Downloads"),
    IMAGES(RailGroup.PLACES, "Images"),
    VIDEOS(RailGroup.PLACES, "Videos"),
    AUDIO(RailGroup.PLACES, "Audio"),
    DOCUMENTS(RailGroup.PLACES, "Documents"),
    SEARCH(RailGroup.PLACES, "Search"),
    TRASH(RailGroup.PLACES, "Trash"),
    NEW(RailGroup.ACTIONS, "New folder or file"),
    SELECT(RailGroup.ACTIONS, "Select all"),
    COPY(RailGroup.ACTIONS, "Copy"),
    MOVE(RailGroup.ACTIONS, "Move"),
    PASTE(RailGroup.ACTIONS, "Paste here"),
    SEND(RailGroup.ACTIONS, "Send"),
    RENAME(RailGroup.ACTIONS, "Rename"),
    PACK(RailGroup.ACTIONS, "Compress"),
    DELETE(RailGroup.ACTIONS, "Delete"),
    MORE(RailGroup.ACTIONS, "Details and more"),
    SORT(RailGroup.ACTIONS, "Sort this folder"),
}

/**
 * The side bar as the person has arranged it. [order] holds every item, so one that's switched off keeps
 * its place; [off] are the ones switched off. Places always sit above actions.
 */
data class Rail(val order: List<RailItem>, val off: Set<RailItem>, val on: Boolean = true, val right: Boolean = false) {
    val shown: List<RailItem> get() = order.filter { it !in off }

    fun group(g: RailGroup) = order.filter { it.group == g }

    fun toggle(i: RailItem) = copy(off = if (i in off) off - i else off + i)

    /** Moves an item [by] places among those of its own group. */
    fun move(i: RailItem, by: Int): Rail {
        val mine = group(i.group).toMutableList()
        val from = mine.indexOf(i)
        val to = (from + by).coerceIn(0, mine.size - 1)
        if (from == to) return this
        mine.add(to, mine.removeAt(from))
        return copy(order = RailGroup.entries.flatMap { g -> if (g == i.group) mine else group(g) })
    }

    /** Whether marked files can be copied, moved, sent and deleted from the bar alone. */
    val carriesMarked: Boolean get() = on && listOf(RailItem.COPY, RailItem.MOVE, RailItem.SEND, RailItem.DELETE, RailItem.MORE).all { it !in off }

    fun save() = listOf(if (on) "on" else "off", if (right) "right" else "left", order.joinToString(",") { it.name }, off.joinToString(",") { it.name }).joinToString("\n")

    companion object {
        val standard = Rail(
            RailItem.entries,
            setOf(RailItem.PHONE, RailItem.VIDEOS, RailItem.AUDIO, RailItem.DOCUMENTS, RailItem.TRASH, RailItem.SELECT, RailItem.RENAME, RailItem.SORT),
        )

        /** Reads a saved bar. Items added in a later version join their group, switched off. */
        fun read(text: String?): Rail {
            val lines = text?.split('\n') ?: return standard
            if (lines.size < 4) return standard
            fun items(line: String) = line.split(',').mapNotNull { n -> RailItem.entries.firstOrNull { it.name == n } }.distinct()
            val kept = items(lines[2])
            val new = RailItem.entries - kept.toSet()
            val order = RailGroup.entries.flatMap { g -> (kept + new).filter { it.group == g } }
            return Rail(order, items(lines[3]).toSet() + new, lines[0] != "off", lines[1] == "right")
        }
    }
}
