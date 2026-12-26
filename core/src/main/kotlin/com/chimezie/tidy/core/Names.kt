package com.chimezie.tidy.core

object Names {
    /** "(1)", " - Copy", " copy" and " - Copy (2)" just before the extension. "Part 2" and "~2" are left alone. */
    private val tail = Regex("""(?:\s*\(\d{1,3}\)|\s*-\s*copy|\s+copy)+$""", RegexOption.IGNORE_CASE)

    fun split(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
    }

    /** The clean name, or null when there is nothing to drop or nothing would be left. */
    fun tidy(name: String): String? {
        val (stem, ext) = split(name)
        val clean = stem.replace(tail, "").trimEnd()
        return if (clean == stem || clean.isBlank()) null else clean + ext
    }

    fun dropped(name: String): String = tail.find(split(name).first)?.value?.trim().orEmpty()

    /** First free name: "a.pdf", "a (2).pdf", "a (3).pdf"… */
    fun free(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val (stem, ext) = split(name)
        var n = 2
        while (taken("$stem ($n)$ext")) n++
        return "$stem ($n)$ext"
    }

    private val illegal = Regex("""[\\/:*?"<>|\x00-\x1f]""")

    fun safeFolder(name: String): String? =
        name.replace(illegal, "").trim().trim('.').take(80).ifBlank { null }

    /** A typed file name, keeping the original extension if the person dropped it. */
    fun rename(old: String, typed: String): String? {
        val clean = typed.replace(illegal, "").trim().ifBlank { return null }
        val ext = split(old).second
        return if (ext.isNotEmpty() && !clean.endsWith(ext, ignoreCase = true)) clean + ext else clean
    }
}
