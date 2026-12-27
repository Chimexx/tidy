package com.chimezie.tidy.core.browse

import com.chimezie.tidy.core.Mover
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/** One row in a folder. [items] is how many things a folder holds, or null when Android won't say. */
data class Entry(val path: String, val folder: Boolean, val size: Long, val modified: Long, val items: Int? = null) {
    val name: String get() = path.substringAfterLast('/')
    val hidden: Boolean get() = name.startsWith(".")
}

enum class SortBy { NAME, DATE, SIZE }

object Listing {
    /** Null when the folder can't be read, which is different from being empty. */
    fun read(dir: File, hidden: Boolean, sort: SortBy): List<Entry>? {
        val all = dir.listFiles() ?: return null
        return order(all.filter { shown(it.name, hidden) }.map { entry(it, hidden) }, sort)
    }

    fun entry(f: File, hidden: Boolean): Entry {
        val a = runCatching { Files.readAttributes(f.toPath(), BasicFileAttributes::class.java) }.getOrNull()
        val folder = a?.isDirectory ?: f.isDirectory
        return Entry(f.path, folder, if (folder) 0 else a?.size() ?: f.length(), a?.lastModifiedTime()?.toMillis() ?: f.lastModified(), if (folder) f.list()?.count { shown(it, hidden) } else null)
    }

    /** Tidy's own half-made copies are never listed, hidden files or not. */
    private fun shown(name: String, hidden: Boolean) = !name.endsWith(Mover.PART) && name != ".TidyTrash" && (hidden || !name.startsWith("."))

    /** Folders first. Newest and largest lead, names run A to Z with numbers in number order. */
    fun order(list: List<Entry>, sort: SortBy): List<Entry> {
        val byName = Comparator<Entry> { a, b -> natural(a.name, b.name) }
        val then: Comparator<Entry> = when (sort) {
            SortBy.NAME -> byName
            SortBy.DATE -> compareByDescending<Entry> { it.modified }.then(byName)
            SortBy.SIZE -> compareByDescending<Entry> { it.size }.then(byName)
        }
        return list.sortedWith(compareByDescending<Entry> { it.folder }.then(then))
    }

    fun natural(a: String, b: String): Int {
        var i = 0; var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                var x = i; while (x < a.length && a[x].isDigit()) x++
                var y = j; while (y < b.length && b[y].isDigit()) y++
                val m = a.substring(i, x).trimStart('0'); val n = b.substring(j, y).trimStart('0')
                val d = if (m.length != n.length) m.length - n.length else m.compareTo(n)
                if (d != 0) return d
                i = x; j = y
            } else {
                val d = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (d != 0) return d
                i++; j++
            }
        }
        val left = (a.length - i) - (b.length - j)
        return if (left != 0) left else a.compareTo(b)
    }
}
