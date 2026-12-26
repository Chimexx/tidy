package com.chimezie.tidy.core

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.zip.CRC32

class NoSpace(message: String) : IOException(message)
class Stopped : IOException("Stopped")

/** Follows a long copy. [stopped] is asked often, and may wait there while the person has paused it. */
interface Watch {
    fun stopped(): Boolean = false
    fun file(from: File) {}
    fun wrote(bytes: Long) {}

    object None : Watch
}

/** The bytes in a file, or in everything inside a folder. */
fun weigh(f: File): Long = if (!f.isDirectory) f.length() else f.listFiles().orEmpty().sumOf { if (Files.isSymbolicLink(it.toPath())) 0L else weigh(it) }

/** Whether [f] is [folder] or somewhere inside it. */
fun within(f: File, folder: File): Boolean = f.canonicalPath.let { p -> folder.canonicalPath.let { p == it || p.startsWith(it + File.separator) } }

/**
 * Moves and copies that can't lose a file: nothing is ever overwritten, a copy is read back and
 * compared before the original goes, and a half-made copy is never left under a real name.
 */
class Mover(private val freeSpace: (File) -> Long = { it.usableSpace }) {

    /** Returns where the file or folder ended up, which has a number added if the name was taken. */
    fun move(from: File, dir: File, name: String = from.name, watch: Watch = Watch.None): File {
        ready(from, dir)
        while (true) {
            val to = File(dir, Names.free(name) { File(dir, it).exists() })
            try {
                // Same storage: a rename, so no bytes are read. Fails rather than replacing if something appeared meanwhile.
                val size = if (watch === Watch.None) 0L else weigh(from)
                Files.move(from.toPath(), to.toPath())
                watch.wrote(size)
                return to
            } catch (_: FileAlreadyExistsException) {
                continue
            } catch (e: IOException) {
                if (!from.exists()) throw e
                return across(from, dir, name, watch)
            }
        }
    }

    /** A move to other storage: copy, check, and only then remove what was copied. */
    private fun across(from: File, dir: File, name: String, watch: Watch): File {
        val taken = ArrayList<Pair<File, Long>>()
        val copy = copyTo(from, dir, name, watch, taken)
        // Anything changed or added since it was read stays where it is.
        for ((f, at) in taken.asReversed()) if (f.isDirectory) f.delete() else if (f.lastModified() == at && !f.delete()) {
            if (from.isFile) { copy.delete(); throw IOException("Couldn’t remove the original of ${from.name}") }
        }
        return copy
    }

    fun copy(from: File, dir: File, name: String = from.name, watch: Watch = Watch.None): File = copyTo(from, dir, name, watch, null)

    private fun copyTo(from: File, dir: File, name: String, watch: Watch, taken: MutableList<Pair<File, Long>>?): File {
        ready(from, dir)
        if (from.isDirectory && within(dir, from)) throw IOException("A folder can’t be copied into itself")
        if (freeSpace(dir) < weigh(from) + MARGIN) throw NoSpace("Not enough space for ${from.name}")
        // Built under a hidden name, so a copy that stops part way never shows up as the real thing.
        val part = File(dir, ".${System.nanoTime()}$PART")
        try {
            write(from, part, watch, taken)
            while (true) {
                val to = File(dir, Names.free(name) { File(dir, it).exists() })
                try {
                    Files.move(part.toPath(), to.toPath())
                    return to
                } catch (_: FileAlreadyExistsException) {
                    continue
                }
            }
        } catch (e: IOException) {
            if (e !is NoSpace && e !is Stopped && freeSpace(dir) < MARGIN) throw NoSpace("Not enough space for ${from.name}")
            throw e
        } finally {
            if (part.exists()) part.deleteRecursively()
        }
    }

    private fun write(from: File, to: File, watch: Watch, taken: MutableList<Pair<File, Long>>?) {
        if (watch.stopped()) throw Stopped()
        val changed = from.lastModified()
        taken?.add(from to changed)
        if (from.isDirectory) {
            if (!to.mkdir()) throw IOException("Couldn’t make ${to.name}")
            val inside = from.listFiles() ?: throw IOException("${from.name} can’t be opened")
            // Links are left alone: following one could copy a folder into itself for ever.
            for (f in inside) if (!Files.isSymbolicLink(f.toPath())) write(f, File(to, f.name), watch, taken)
        } else {
            val size = from.length()
            val wrote = CRC32()
            FileInputStream(from).use { i ->
                FileOutputStream(to).use { o ->
                    val buf = ByteArray(1 shl 16)
                    watch.file(from)
                    while (true) {
                        if (watch.stopped()) throw Stopped()
                        val n = i.read(buf)
                        if (n < 0) break
                        wrote.update(buf, 0, n)
                        o.write(buf, 0, n)
                        watch.wrote(n.toLong())
                    }
                    o.fd.sync()
                }
            }
            if (to.length() != size || crc(to) != wrote.value) throw IOException("The copy of ${from.name} didn’t match")
        }
        to.setLastModified(changed)
    }

    private fun ready(from: File, dir: File) {
        if (!from.exists()) throw IOException("${from.name} is no longer there")
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Couldn’t open ${dir.name}")
    }

    private fun crc(f: File): Long {
        val c = CRC32()
        FileInputStream(f).use { i ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                c.update(buf, 0, n)
            }
        }
        return c.value
    }

    companion object {
        const val PART = ".tidypart"
        private const val MARGIN = 5_000_000L
    }
}
