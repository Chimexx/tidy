package com.chimezie.tidy.core

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

/** Every file and folder found in one look over the storage. Hidden ones and other apps' own are left out. */
class Survey(val files: List<FileItem>, val folders: List<String>) {
    /** The same number for the same files, so that nothing is worked out again when nothing has changed. */
    val mark: Long = files.fold(folders.hashCode().toLong()) { h, f -> ((h * 31 + f.path.hashCode()) * 31 + f.size) * 31 + f.modified }

    companion object {
        private const val DEEPEST = 13

        fun of(roots: List<File>, stop: () -> Boolean = { false }): Survey {
            val files = ArrayList<FileItem>(); val folders = ArrayList<String>()
            for (root in roots) {
                val top = root.toPath(); val apps = top.resolve("Android")
                // One question to the disk for each file. Asking for its kind, size and date one by one takes four times as long.
                Files.walkFileTree(top, emptySet(), DEEPEST + 1, object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(dir: Path, a: BasicFileAttributes): FileVisitResult {
                        if (stop()) return FileVisitResult.TERMINATE
                        if (dir == top) return FileVisitResult.CONTINUE
                        if (dir == apps || dir.fileName.toString().startsWith(".")) return FileVisitResult.SKIP_SUBTREE
                        folders += dir.toString()
                        return FileVisitResult.CONTINUE
                    }
                    override fun visitFile(f: Path, a: BasicFileAttributes): FileVisitResult {
                        if (a.isRegularFile && !Skip.file(f.fileName.toString())) files += FileItem(f.toString(), a.size(), a.lastModifiedTime().toMillis())
                        return FileVisitResult.CONTINUE
                    }
                    // A folder that is closed, or that went away part way through, is passed over.
                    override fun visitFileFailed(f: Path, x: IOException) = FileVisitResult.CONTINUE
                    override fun postVisitDirectory(dir: Path, x: IOException?) = FileVisitResult.CONTINUE
                })
            }
            return Survey(files, folders)
        }
    }
}

/** What each file's contents came to, so a large file is only read again once it changes. */
class Sums(private val file: File) {
    private val known: ConcurrentHashMap<String, String> by lazy {
        ConcurrentHashMap<String, String>().also { m -> if (file.exists()) runCatching { file.forEachLine { l -> Line.parse(l).let { if (it.size == 2) m[it[0]] = it[1] } } } }
    }

    /** [work] gives null when it was stopped or the file couldn't be read, which is not remembered. */
    fun of(f: FileItem, part: String, work: () -> String?): String? {
        val key = "$part|${f.size}|${f.modified}|${f.path}"
        known[key]?.let { return it }
        val sum = work() ?: return null
        known[key] = sum
        synchronized(this) { runCatching { file.parentFile?.mkdirs(); file.appendText(Line.of(key, sum) + "\n") } }
        return sum
    }
}
