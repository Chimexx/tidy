package com.chimezie.tidy.core

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.math.abs

/** What a decoder can tell about a picture. [hash] is a 64-bit fingerprint of how it looks. */
data class Picture(val item: FileItem, val width: Int, val height: Int, val hash: Long, val camera: Boolean, val taken: Long? = null, val edited: Boolean = false) {
    val pixels: Long get() = width.toLong() * height
}

data class Song(val item: FileItem, val artist: String, val title: String, val seconds: Int, val kbps: Int)

data class Version(val item: FileItem, val quality: String)

enum class Why(val text: String) {
    CAMERA("Sharpest, from your camera"), LARGEST("The largest picture"), SOUND("Better sound quality"),
    SORTED("Already in the right folder"), OLDEST("The oldest copy"), CLEANEST("The one with the cleanest name"),
    EDITED("One was edited, so both stay"), BURST("Taken moments apart, so all stay"),
}

/** [keep] is the suggested version's index, or null when the person should decide. */
data class Group(val versions: List<Version>, val keep: Int?, val why: Why, val identical: Boolean)

/** How much a folder suggests that a file belongs where it is. */
fun interface Place { fun rank(item: FileItem): Int }

object Duplicates {
    // ---- identical files

    fun identical(items: List<FileItem>, place: Place, read: (FileItem) -> File = { File(it.path) }, sums: Sums? = null, cancelled: () -> Boolean = { false }): List<Group> {
        fun sum(f: FileItem, limit: Long): String? {
            val work = { runCatching { digest(read(f), limit, cancelled) }.getOrNull() }
            return if (sums == null) work() else sums.of(f, if (limit == HEAD) "start" else "all", work)
        }
        val out = ArrayList<Group>()
        val bySize = items.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }
        for (same in bySize) {
            if (cancelled()) return out
            val byHead = same.groupBy { sum(it, HEAD) }
            for ((head, heads) in byHead) {
                if (head == null || heads.size < 2) continue
                val full = if (same[0].size <= HEAD) mapOf(head to heads) else heads.groupBy { sum(it, Long.MAX_VALUE) }
                for ((sum, copies) in full) if (sum != null && copies.size > 1) out += exact(copies, place)
            }
        }
        return out.sortedByDescending { g -> g.versions[0].item.size * (g.versions.size - 1) }
    }

    private fun exact(copies: List<FileItem>, place: Place): Group {
        val sorted = copies.sortedWith(compareByDescending<FileItem> { place.rank(it) }.thenBy { if (Names.tidy(it.name) != null) 1 else 0 }.thenBy { it.modified }.thenBy { it.path })
        val best = sorted[0]
        val why = when {
            sorted.drop(1).all { place.rank(it) < place.rank(best) } -> Why.SORTED
            sorted.drop(1).any { place.rank(it) == place.rank(best) && Names.tidy(it.name) != null } && Names.tidy(best.name) == null -> Why.CLEANEST
            else -> Why.OLDEST
        }
        return Group(sorted.map { Version(it, Sizes.text(it.size)) }, 0, why, true)
    }

    private fun digest(f: File, limit: Long, cancelled: () -> Boolean): String? {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { i ->
            val buf = ByteArray(1 shl 16)
            var left = limit
            while (left > 0) {
                if (cancelled()) return null
                val n = i.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                left -= n
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private const val HEAD = 65_536L

    // ---- pictures that look the same

    /** Difference hash of a 9×8 grid of brightness values, row by row. */
    fun hash(luma: IntArray): Long {
        require(luma.size == 72)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) h = (h shl 1) or (if (luma[y * 9 + x] > luma[y * 9 + x + 1]) 1L else 0L)
        return h
    }

    /** A flat picture, such as a blank screenshot, looks like every other flat picture. */
    private fun plain(h: Long) = java.lang.Long.bitCount(h).let { it < 6 || it > 58 }

    private val editedName = Regex("""(~\d+|[-_ ]edit(ed)?(\s*\(\d+\))?)$""", RegexOption.IGNORE_CASE)
    fun looksEdited(name: String) = editedName.containsMatchIn(Names.split(name).first)

    fun alike(a: Picture, b: Picture): Boolean {
        if (plain(a.hash) || plain(b.hash)) return false
        val ra = a.width.toDouble() / a.height; val rb = b.width.toDouble() / b.height
        return abs(ra - rb) / maxOf(ra, rb) < 0.03 && java.lang.Long.bitCount(a.hash xor b.hash) <= 4
    }

    fun similar(pictures: List<Picture>, identical: List<Group> = emptyList(), cancelled: () -> Boolean = { false }): List<Group> {
        // Identical copies are already dealt with. Only the one being kept takes part here.
        val gone = identical.flatMap { g -> g.versions.filterIndexed { i, _ -> i != g.keep }.map { it.item.path } }.toSet()
        val p = pictures.filter { it.item.path !in gone && it.width > 0 && it.height > 0 }
        val seen = BooleanArray(p.size)
        val out = ArrayList<Group>()
        for (i in p.indices) {
            if (seen[i]) continue
            if (cancelled()) return out
            // Everything must look like the first one, so a chain of small differences can't join strangers.
            val set = arrayListOf(p[i])
            for (j in i + 1 until p.size) if (!seen[j] && alike(p[i], p[j])) { set += p[j]; seen[j] = true }
            if (set.size > 1) out += judge(set)
        }
        return out.sortedByDescending { g -> g.versions.drop(1).sumOf { it.item.size } }
    }

    private fun judge(set: List<Picture>): Group {
        val s = set.sortedWith(compareByDescending<Picture> { it.camera }.thenByDescending { it.pixels }.thenByDescending { it.item.size }.thenBy { it.item.modified })
        val edited = s.map { it.edited || looksEdited(it.item.name) }
        fun list(label: (Picture, Int) -> String) = s.mapIndexed { i, p -> Version(p.item, label(p, i)) }
        if (edited.any { it }) return Group(list { p, i -> if (edited[i]) "Edited" else if (p.camera) "Original" else "${p.width}×${p.height}" }, null, Why.EDITED, false)
        val shots = s.filter { it.camera }.map { it.taken }
        val apart = shots.size > 1 && (shots.any { it == null } || shots.distinct().size > 1 || s.filter { it.camera }.distinctBy { it.pixels }.size == 1)
        val quality = list { p, _ -> "${p.width}×${p.height}" }
        if (apart) return Group(quality, null, Why.BURST, false)
        return Group(quality, 0, if (s[0].camera && !s[1].camera) Why.CAMERA else Why.LARGEST, false)
    }

    // ---- the same song twice

    fun songs(songs: List<Song>, identical: List<Group> = emptyList()): List<Group> {
        val gone = identical.flatMap { g -> g.versions.filterIndexed { i, _ -> i != g.keep }.map { it.item.path } }.toSet()
        return songs.filter { it.item.path !in gone && it.artist.isNotBlank() && it.title.isNotBlank() }
            .groupBy { Artists.key(it.artist) to Artists.key(it.title) }.values.flatMap { same ->
                val left = same.sortedByDescending { it.kbps }.toMutableList()
                val out = ArrayList<Group>()
                while (left.isNotEmpty()) {
                    val best = left.removeAt(0)
                    // A remix, live take or radio edit has the same name but another length.
                    val twins = left.filter { abs(it.seconds - best.seconds) <= 2 }
                    left.removeAll(twins)
                    if (twins.isNotEmpty()) out += Group((listOf(best) + twins).map { Version(it.item, "${it.kbps} kbps") }, 0, if (twins.all { it.kbps < best.kbps }) Why.SOUND else Why.OLDEST, false)
                }
                out
            }
    }
}
