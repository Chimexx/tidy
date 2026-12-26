package com.chimezie.tidy.core.browse

/** Two tabs shown at once, by their ids. Whichever of them is the current tab is the one being used. */
data class Split(val first: Int, val second: Int) {
    init { require(first != second) }

    operator fun contains(id: Int) = id == first || id == second
    fun other(id: Int) = if (id == first) second else first

    /** After the tabs changed: a tab brought to the front takes the place of [was], the one in use before. Null once only one is left. */
    fun after(tabs: Tabs, was: Int): Split? {
        val now = tabs.current.id
        val next = when { now in this -> this; was == first -> Split(now, second); else -> Split(first, now) }
        return next.takeIf { s -> tabs.list.any { it.id == s.first } && tabs.list.any { it.id == s.second } }
    }
}
