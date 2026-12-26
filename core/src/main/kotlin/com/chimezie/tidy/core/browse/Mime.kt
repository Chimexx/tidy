package com.chimezie.tidy.core.browse

/** Types Android's own table misses on some phones. Without the right one, no app offers to open the file. */
object Mime {
    private val extra = mapOf(
        "apk" to "application/vnd.android.package-archive",
        "md" to "text/markdown", "markdown" to "text/markdown",
        "json" to "application/json",
        "csv" to "text/csv",
        "log" to "text/plain", "ini" to "text/plain", "conf" to "text/plain", "yml" to "text/plain", "yaml" to "text/plain",
        "7z" to "application/x-7z-compressed",
        "rar" to "application/vnd.rar",
        "epub" to "application/epub+zip",
    )

    /** The type for [extension], asking [system] first except for app files, whose type must be exact. */
    fun of(extension: String, system: (String) -> String?): String {
        val e = extension.lowercase()
        if (e == "apk") return extra.getValue(e)
        return system(e) ?: extra[e] ?: "*/*"
    }
}
