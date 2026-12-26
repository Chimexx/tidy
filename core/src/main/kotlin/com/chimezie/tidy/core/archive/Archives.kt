package com.chimezie.tidy.core.archive

import com.chimezie.tidy.core.Mover
import com.chimezie.tidy.core.Names
import com.chimezie.tidy.core.NoSpace
import com.chimezie.tidy.core.Stopped
import com.chimezie.tidy.core.Watch
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile

/** One thing inside an archive. [path] uses "/" and never starts or ends with one. */
data class Packed(val path: String, val folder: Boolean, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
}

enum class Packing(val label: String, val ext: String) { ZIP("ZIP", "zip"), SEVEN("7z", "7z") }

/** Looking inside, unpacking and packing. Every failure says why in words that can be shown as they are. */
object Archives {
    private const val LOCKED = "This archive needs a password, which Tidy can’t open yet"

    private fun interface Each {
        /** [open] gives the file's bytes, and only works while this call is running. Return false to stop reading. */
        fun entry(item: Packed, open: () -> InputStream): Boolean
    }

    /** Names inside an archive are untrusted: one that would climb out of its folder is left out. */
    private fun clean(name: String): String? {
        val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        return if (parts.isEmpty() || ".." in parts) null else parts.joinToString("/")
    }

    private fun walk(file: File, each: Each) {
        val n = file.name.lowercase()
        try {
            when {
                n.endsWith(".zip") -> ZipFile.builder().setFile(file).get().use { zip ->
                    for (e in zip.entries.asSequence()) {
                        val path = clean(e.name) ?: continue
                        if (e.isUnixSymlink) continue
                        val item = Packed(path, e.isDirectory, e.size.coerceAtLeast(0), e.time)
                        if (!each.entry(item) { if (e.generalPurposeBit.usesEncryption()) throw IOException(LOCKED) else zip.getInputStream(e) }) return
                    }
                }
                n.endsWith(".7z") -> SevenZFile.builder().setFile(file).get().use { seven ->
                    while (true) {
                        val e = seven.nextEntry ?: break
                        val path = clean(e.name.orEmpty()) ?: continue
                        val item = Packed(path, e.isDirectory, e.size, if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0)
                        val body = object : InputStream() {
                            override fun read() = seven.read()
                            override fun read(b: ByteArray, off: Int, len: Int) = seven.read(b, off, len)
                        }
                        if (!each.entry(item) { body }) return
                    }
                }
                else -> FileInputStream(file).buffered().use { raw ->
                    val tar = TarArchiveInputStream(if (n.endsWith("gz")) GZIPInputStream(raw) else raw)
                    while (true) {
                        val e = tar.nextEntry ?: break
                        val path = clean(e.name) ?: continue
                        if (!e.isFile && !e.isDirectory) continue
                        if (!each.entry(Packed(path, e.isDirectory, e.size, e.modTime.time)) { tar }) return
                    }
                }
            }
        } catch (_: PasswordRequiredException) {
            throw IOException(LOCKED)
        } catch (x: IllegalArgumentException) {
            throw IOException("${file.name} is damaged or isn’t an archive", x)
        }
    }

    /** Everything inside, with a row for each folder even where the archive doesn't name it. */
    fun list(file: File, limit: Int = 20_000): List<Packed> {
        val found = LinkedHashMap<String, Packed>()
        walk(file) { item, _ ->
            var parent = item.path.substringBeforeLast('/', "")
            while (parent.isNotEmpty() && parent !in found) { found[parent] = Packed(parent, true, 0, item.modified); parent = parent.substringBeforeLast('/', "") }
            found[item.path] = item
            found.size < limit
        }
        return found.values.toList()
    }

    /** The name without its archive ending, which is what the unpacked folder is called. */
    fun stem(name: String): String {
        val cut = if (name.lowercase().endsWith(".tar.gz")) name.dropLast(7) else name.substringBeforeLast('.')
        return cut.trim().trimStart('.').ifEmpty { "Unpacked" }
    }

    /**
     * Unpacks into a new folder inside [into], so nothing already there is touched. [only] takes just those paths
     * and what is inside them. A half-done folder is removed.
     */
    fun extract(archive: File, into: File, only: Set<String>? = null, watch: Watch = Watch.None): File {
        val wanted = { path: String -> only == null || only.any { path == it || path.startsWith("$it/") } }
        val total = list(archive, Int.MAX_VALUE).filter { !it.folder && wanted(it.path) }.sumOf { it.size }
        if (into.usableSpace in 1 until total) throw NoSpace("Not enough space for that")
        val out = File(into, Names.free(stem(archive.name)) { File(into, it).exists() })
        if (!out.mkdir()) throw IOException("Android won’t allow a folder here")
        var done = false
        try {
            val inside = out.canonicalPath + File.separator
            walk(archive) { item, open ->
                if (watch.stopped()) throw Stopped()
                if (wanted(item.path)) {
                    var to = File(out, item.path)
                    if (!to.canonicalPath.startsWith(inside)) throw IOException("${archive.name} holds a name that isn’t safe")
                    if (item.folder) { if (!to.isDirectory && !to.mkdirs()) throw IOException("${item.name} couldn’t be made") }
                    else {
                        val dir = to.parentFile!!
                        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("${item.name} couldn’t be made")
                        // An archive can hold the same name twice.
                        if (to.exists()) to = File(dir, Names.free(to.name) { File(dir, it).exists() })
                        watch.file(to)
                        to.outputStream().use { pour(open(), it, watch) }
                        if (item.modified > 0) to.setLastModified(item.modified)
                    }
                }
                true
            }
            done = true
            return out
        } finally {
            if (!done) out.deleteRecursively()
        }
    }

    private fun pour(from: InputStream, to: OutputStream, watch: Watch) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            if (watch.stopped()) throw Stopped()
            val n = from.read(buffer)
            if (n < 0) break
            to.write(buffer, 0, n)
            watch.wrote(n.toLong())
        }
    }

    /** Each file and folder to pack, with the name it takes inside. Links aren't followed. */
    private fun gather(sources: List<File>): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        fun add(f: File, name: String) {
            if (Files.isSymbolicLink(f.toPath()) || f.name.endsWith(Mover.PART)) return
            if (f.isDirectory) {
                out += "$name/" to f
                val inside = f.listFiles() ?: throw IOException("Android won’t open ${f.name}")
                inside.sortedBy { it.name }.forEach { add(it, "$name/${it.name}") }
            } else out += name to f
        }
        for (s in sources) add(s, s.name)
        return out
    }

    /** Packs [sources] into a new archive in [into] called [name], numbered if that is taken. */
    fun pack(sources: List<File>, into: File, name: String, kind: Packing, watch: Watch = Watch.None): File {
        val items = gather(sources)
        val part = File(into, ".$name${Mover.PART}")
        try {
            when (kind) {
                Packing.ZIP -> ZipArchiveOutputStream(part).use { zip ->
                    for ((inside, f) in items) {
                        if (watch.stopped()) throw Stopped()
                        val e = ZipArchiveEntry(inside).apply { time = f.lastModified() }
                        zip.putArchiveEntry(e)
                        if (!f.isDirectory) { watch.file(f); FileInputStream(f).use { pour(it, zip, watch) } }
                        zip.closeArchiveEntry()
                    }
                }
                Packing.SEVEN -> SevenZOutputFile(part).use { seven ->
                    for ((inside, f) in items) {
                        if (watch.stopped()) throw Stopped()
                        seven.putArchiveEntry(seven.createArchiveEntry(f, inside.trimEnd('/')))
                        if (!f.isDirectory) {
                            watch.file(f)
                            val sink = object : OutputStream() {
                                override fun write(b: Int) = seven.write(b)
                                override fun write(b: ByteArray, off: Int, len: Int) = seven.write(b, off, len)
                            }
                            FileInputStream(f).use { pour(it, sink, watch) }
                        }
                        seven.closeArchiveEntry()
                    }
                }
            }
            val to = File(into, Names.free(name) { File(into, it).exists() })
            if (!part.renameTo(to)) throw IOException("$name couldn’t be saved")
            return to
        } catch (x: IOException) {
            if (into.usableSpace < 1_000_000) throw NoSpace("Not enough space for that")
            throw x
        } finally {
            part.delete()
        }
    }
}
