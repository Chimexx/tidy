package com.chimezie.tidy.core

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.zip.CRC32

class NoSpace(message: String) : IOException(message)

/**
 * Moves and copies that can't lose a file: nothing is ever overwritten, a copy is read back and
 * compared before the original goes, and a half-made copy is never left under a real name.
 */
class Mover(private val freeSpace: (File) -> Long = { it.usableSpace }) {

    /** Returns where the file ended up, which has a number added if the name was taken. */
    fun move(from: File, dir: File, name: String = from.name): File {
        ready(from, dir)
        while (true) {
            val to = File(dir, Names.free(name) { File(dir, it).exists() })
            try {
                // Same storage: a rename. Fails rather than replacing if something appeared meanwhile.
                Files.move(from.toPath(), to.toPath())
                return to
            } catch (_: FileAlreadyExistsException) {
                continue
            } catch (e: IOException) {
                if (!from.exists()) throw e
                val copy = copy(from, dir, name)
                if (!from.delete()) {
                    copy.delete()
                    throw IOException("Couldn’t remove the original of ${from.name}")
                }
                return copy
            }
        }
    }

    fun copy(from: File, dir: File, name: String = from.name): File {
        ready(from, dir)
        val size = from.length()
        if (freeSpace(dir) < size + MARGIN) throw NoSpace("Not enough space for ${from.name}")
        val part = File(dir, ".${System.nanoTime()}$PART")
        try {
            val wrote = CRC32()
            FileInputStream(from).use { i ->
                FileOutputStream(part).use { o ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        wrote.update(buf, 0, n)
                        o.write(buf, 0, n)
                    }
                    o.fd.sync()
                }
            }
            if (part.length() != size || crc(part) != wrote.value) throw IOException("The copy of ${from.name} didn’t match")
            part.setLastModified(from.lastModified())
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
            if (e !is NoSpace && freeSpace(dir) < MARGIN) throw NoSpace("Not enough space for ${from.name}")
            throw e
        } finally {
            part.delete()
        }
    }

    private fun ready(from: File, dir: File) {
        if (!from.isFile) throw IOException("${from.name} is no longer there")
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
