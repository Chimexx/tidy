package com.chimezie.tidy.core.browse

import com.chimezie.tidy.core.Names
import java.io.File
import java.io.IOException

/** Making and renaming. Every failure says why in words that can be shown as they are. */
object FileOps {
    private val illegal = Regex("""[\\/:*?"<>|\x00-\x1f]""")

    /** What is wrong with a typed name, or null when it can be used. */
    fun problem(name: String): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Type a name"
            n == "." || n == ".." -> "That name is taken by Android"
            illegal.containsMatchIn(n) -> "A name can’t use \\ / : * ? \" < > |"
            n.toByteArray().size > 255 -> "That name is too long"
            else -> null
        }
    }

    private fun target(dir: File, name: String): File {
        problem(name)?.let { throw IOException(it) }
        return File(dir, name.trim())
    }

    fun folder(dir: File, name: String): File = target(dir, name).also {
        if (it.exists()) throw IOException("${it.name} is already here")
        if (!it.mkdir()) throw IOException("Android won’t allow a folder here")
    }

    fun file(dir: File, name: String, bytes: ByteArray = ByteArray(0)): File {
        val wanted = target(dir, name)
        val to = File(dir, Names.free(wanted.name) { File(dir, it).exists() })
        if (!to.createNewFile()) throw IOException("Android won’t allow a file here")
        to.writeBytes(bytes)
        return to
    }

    fun rename(f: File, name: String): File {
        val to = target(f.parentFile!!, name)
        if (to.path == f.path) return f
        // Changing only the capitals finds the file itself on Android's storage, which is fine.
        if (to.exists() && !to.path.equals(f.path, ignoreCase = true)) throw IOException("${to.name} is already here")
        if (!f.renameTo(to)) throw IOException("${f.name} couldn’t be renamed")
        return to
    }
}
