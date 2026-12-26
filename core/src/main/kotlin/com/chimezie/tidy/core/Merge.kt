package com.chimezie.tidy.core

import java.io.File

/** Turns several folders into one. Folders inside them keep their names inside the one that stays. */
object Merge {
    /** Every file under [dir], leaving out hidden things, half-finished files and anything in [without]. */
    fun files(dir: File, without: Set<String> = emptySet(), deep: Boolean = true): List<File> {
        val out = ArrayList<File>()
        fun walk(d: File, depth: Int) {
            for (f in d.listFiles().orEmpty().sortedBy { it.name }) {
                if (f.name.startsWith(".") || f.path in without || isWhatsApp(f.path + "/")) continue
                if (f.isDirectory) { if (deep && depth < 12) walk(f, depth + 1) } else if (f.isFile && !Skip.file(f.name)) out += f
            }
        }
        walk(dir, 0)
        return out
    }

    fun jobs(marked: List<File>, into: File): List<Sorter.Job> {
        val all = marked.map { it.path }.toSet() + into.path
        return marked.filter { it.path != into.path }.flatMap { m -> files(m, all).map { f -> Sorter.Job(f, place(f, m, into)) } }
    }

    /** Where [f] goes when what's in [from] moves to [into]. */
    fun place(f: File, from: File, into: File): File = f.parentFile!!.path.removePrefix(from.path).trim('/').let { if (it.isEmpty()) into else File(into, it) }

    /** Removes the folders a merge emptied. One with anything left in it, even something hidden, stays, and so do the phone's own. */
    fun clean(marked: List<File>, into: File, keep: Set<String>): Int {
        var gone = 0
        fun walk(d: File) {
            d.listFiles().orEmpty().filter { it.isDirectory }.forEach(::walk)
            if (d.path != into.path && !into.path.startsWith(d.path + "/") && d.path !in keep && d.listFiles()?.isEmpty() == true && d.delete()) gone++
        }
        marked.filter { it.path != into.path && it.isDirectory }.forEach(::walk)
        return gone
    }

    /** Folders with no file anywhere inside, not even a hidden one. Only the outermost of a nest is given. [keep] is never offered. */
    fun empties(root: File, keep: Set<String>): List<File> {
        val out = ArrayList<File>()
        /** True when [d] holds nothing at all, in which case its parent speaks for it. */
        fun walk(d: File, depth: Int): Boolean {
            val all = d.listFiles() ?: return false
            var bare = true; val found = ArrayList<File>()
            for (f in all) {
                if (!f.isDirectory || depth > 14) { bare = false; continue }
                if (f.name.startsWith(".") || (depth == 0 && f.name == "Android") || isWhatsApp(f.path + "/")) { bare = false; continue }
                if (walk(f, depth + 1)) found += f else bare = false
            }
            if (bare && depth > 0 && d.path !in keep) return true
            out += found
            return false
        }
        walk(root, 0)
        return out.sortedBy { it.path.lowercase() }
    }

    /** Removes [dir] and the empty folders in it. Returns the paths removed, outermost first. Anything that has gained a file since is left. */
    fun clear(dir: File): List<String> {
        val gone = ArrayList<String>()
        fun walk(d: File) { d.listFiles().orEmpty().filter { it.isDirectory }.forEach(::walk); if (d.listFiles()?.isEmpty() == true && d.delete()) gone += d.path }
        walk(dir)
        return gone.reversed()
    }

    /** Jobs whose name is taken, by a file already there or by another job, with the name each will get. */
    fun clashes(jobs: List<Sorter.Job>): List<Pair<Sorter.Job, String>> {
        val used = HashSet<String>()
        return jobs.mapNotNull { j ->
            fun taken(n: String) = File(j.dir, n).path.lowercase() in used || File(j.dir, n).exists()
            val n = Names.free(j.name, ::taken)
            used += File(j.dir, n).path.lowercase()
            if (n == j.name) null else j to n
        }
    }
}
