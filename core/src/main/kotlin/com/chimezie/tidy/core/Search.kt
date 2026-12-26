package com.chimezie.tidy.core

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipFile

/** How recently a file changed. */
enum class Age(val label: String) {
    TODAY("Today"), YESTERDAY("Yesterday"), WEEK("Past 7 days"), MONTH("Past 30 days");

    fun holds(then: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val day = Instant.ofEpochMilli(then).atZone(zone).toLocalDate(); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (this) {
            TODAY -> day == today
            YESTERDAY -> day == today.minusDays(1)
            WEEK -> day > today.minusDays(7)
            MONTH -> day > today.minusDays(30)
        }
    }
}

/** The sorts of file search offers, each with the endings people look for. */
enum class Sort(val label: String, private val kinds: Set<Kind>, val formats: List<String>) {
    IMAGE("Image", setOf(Kind.IMAGE), listOf("jpg", "png", "gif", "webp", "heic")),
    VIDEO("Video", setOf(Kind.VIDEO), listOf("mp4", "mkv", "avi", "mov", "3gp", "webm")),
    AUDIO("Audio", setOf(Kind.MUSIC), listOf("mp3", "m4a", "wav", "flac", "ogg", "opus")),
    DOCUMENT("Document", setOf(Kind.PDF, Kind.DOC), listOf("pdf", "docx", "xlsx", "pptx", "txt", "csv")),
    APP("App file", setOf(Kind.APP), listOf("apk", "apks", "xapk")),
    COMPRESSED("Compressed", setOf(Kind.ARCHIVE), listOf("zip", "rar", "7z", "tar"));

    fun holds(f: FileItem) = f.kind in kinds
}

/** What a search is narrowed to. */
data class Narrow(val age: Age? = null, val sort: Sort? = null, val format: String? = null, val inside: Boolean = false) {
    /** True when these alone are enough to list files, with nothing typed. */
    val any: Boolean get() = age != null || sort != null

    fun holds(f: FileItem, now: Long): Boolean =
        (age == null || age.holds(f.modified, now)) && (sort == null || sort.holds(f)) && (format == null || (if (f.ext == "jpeg") "jpg" else f.ext) == format)
}

/** The words inside a file, for the kinds that have words. */
object Inside {
    private const val MOST = 2_000_000
    private val plain = "txt md markdown json csv tsv log xml html htm yml yaml ini conf srt vtt rtf kt java js ts py sh css".split(" ").toSet()
    private val office = mapOf("docx" to "word/document", "xlsx" to "xl/sharedStrings", "pptx" to "ppt/slides/slide", "odt" to "content", "ods" to "content", "odp" to "content")

    fun readable(f: FileItem) = (f.ext in plain && f.size <= MOST) || (f.ext in office && f.size <= 20L * MOST)

    /** True when every one of [words], given in lower case, is somewhere in the file. */
    fun has(f: FileItem, words: List<String>): Boolean {
        if (!readable(f)) return false
        val text = try { (if (f.ext in office) office(f) else File(f.path).readText()).lowercase(Locale.ROOT) } catch (_: IOException) { return false } catch (_: IllegalArgumentException) { return false }
        return words.all { it in text }
    }

    private fun office(f: FileItem): String = ZipFile(f.path).use { zip ->
        val start = office.getValue(f.ext); val out = StringBuilder()
        for (part in zip.entries()) {
            if (!part.name.startsWith(start) || !part.name.endsWith(".xml")) continue
            // Read by the limit and not by the size the file claims, which may be a lie.
            val bytes = ByteArray(64 * 1024)
            zip.getInputStream(part).use { from ->
                val all = java.io.ByteArrayOutputStream()
                while (all.size() < 4 * MOST) { val n = from.read(bytes); if (n < 0) break; all.write(bytes, 0, n) }
                // A paragraph or a cell ends a word; styling in the middle of one doesn't.
                out.append(all.toString("UTF-8").replace(Regex("</(?:w:p|a:p|si|text:p|text:h)>"), " ").replace(Regex("<[^>]*>"), "")).append(' ')
            }
            if (out.length > 4 * MOST) break
        }
        out.toString().replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
    }
}
