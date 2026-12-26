package com.chimezie.tidy.core.browse

/** One open place: a folder's path, or a listing such as "kind:IMAGE". [id] stays with the tab while it moves about. */
data class Tab(val id: Int, val path: String)

/** The open tabs, like a browser's. There is always at least one. */
data class Tabs(val list: List<Tab>, val at: Int) {
    init { require(list.isNotEmpty() && at in list.indices) }

    val current: Tab get() = list[at]
    private val next get() = list.maxOf { it.id } + 1

    fun open(path: String) = Tabs(list + Tab(next, path), list.size)
    fun select(i: Int) = if (i in list.indices) copy(at = i) else this
    fun go(path: String, i: Int = at) = if (i in list.indices) copy(list = list.mapIndexed { n, t -> if (n == i) t.copy(path = path) else t }) else this

    /** Closing the only tab leaves a fresh one at [home]. */
    fun close(i: Int, home: String): Tabs {
        if (i !in list.indices) return this
        val left = list.filterIndexed { n, _ -> n != i }
        if (left.isEmpty()) return Tabs(listOf(Tab(next, home)), 0)
        return Tabs(left, (if (at > i) at - 1 else at).coerceIn(0, left.size - 1))
    }

    /** Back to a single fresh tab at [home]. */
    fun closeAll(home: String) = Tabs(listOf(Tab(next, home)), 0)

    /** Keeps only tab [i]. */
    fun closeOthers(i: Int) = if (i in list.indices) Tabs(listOf(list[i]), 0) else this

    fun save(): String = "$at\n" + list.joinToString("\n") { it.path }

    companion object {
        fun of(path: String) = Tabs(listOf(Tab(1, path)), 0)

        /** Tabs from last time, leaving out places that are no longer there. */
        fun read(text: String?, home: String, there: (String) -> Boolean): Tabs {
            val lines = text?.split('\n').orEmpty()
            val at = lines.firstOrNull()?.toIntOrNull() ?: return of(home)
            val kept = lines.drop(1).withIndex().filter { it.value.isNotEmpty() && there(it.value) }
            if (kept.isEmpty()) return of(home)
            val now = kept.indexOfFirst { it.index == at }.let { if (it >= 0) it else 0 }
            return Tabs(kept.mapIndexed { i, v -> Tab(i + 1, v.value) }, now)
        }
    }
}
