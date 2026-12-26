package com.chimezie.tidy.core.view

import java.util.Locale

/** What Tidy can show itself. Everything else goes to another app. */
enum class Opens {
    TEXT, TABLE, PDF, ARCHIVE;

    companion object {
        private val text = "txt json md markdown log xml ini yml yaml toml conf cfg properties srt vtt html htm css js ts kt kts java py rb sh c h cpp gradle env".split(" ").toSet()

        fun of(name: String): Opens? {
            val n = name.lowercase(Locale.ROOT)
            val ext = n.substringAfterLast('.', "")
            return when {
                ext in text || n == ".nomedia" -> TEXT
                ext == "csv" || ext == "tsv" -> TABLE
                ext == "pdf" -> PDF
                ext == "zip" || ext == "7z" || ext == "tar" || ext == "tgz" || n.endsWith(".tar.gz") -> ARCHIVE
                else -> null
            }
        }
    }
}
