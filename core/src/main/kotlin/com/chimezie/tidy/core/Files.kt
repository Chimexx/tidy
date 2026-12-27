package com.chimezie.tidy.core

import java.io.File
import java.util.Locale

enum class Kind(val label: String) {
    PDF("PDFs"), DOC("Documents"), IMAGE("Images"), VIDEO("Videos"), MUSIC("Music"), APP("Apps"), ARCHIVE("Archives"), OTHER("Other files");

    companion object {
        private val byExtension: Map<String, Kind> = buildMap {
            put("pdf", PDF)
            "doc docx odt rtf txt md csv xls xlsx ods ppt pptx odp epub".split(" ").forEach { put(it, DOC) }
            "jpg jpeg png webp gif heic heif bmp tif tiff avif".split(" ").forEach { put(it, IMAGE) }
            "mp4 mov mkv webm avi 3gp m4v wmv flv".split(" ").forEach { put(it, VIDEO) }
            "mp3 m4a wav flac ogg opus aac wma amr".split(" ").forEach { put(it, MUSIC) }
            "apk apks xapk apkm".split(" ").forEach { put(it, APP) }
            "zip rar 7z tar gz".split(" ").forEach { put(it, ARCHIVE) }
        }

        fun of(name: String): Kind = byExtension[name.substringAfterLast('.', "").lowercase(Locale.ROOT)] ?: OTHER
    }
}

data class FileItem(val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
    val kind: Kind get() = Kind.of(name)
    val ext: String get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    companion object {
        fun of(file: File): FileItem = runCatching { java.nio.file.Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java) }.getOrNull()
            ?.let { FileItem(file.path, it.size(), it.lastModifiedTime().toMillis()) } ?: FileItem(file.path, file.length(), file.lastModified())
    }
}

/** Files that are still being written, or that belong to another app's bookkeeping, are never touched. */
object Skip {
    private val partial = listOf(".crdownload", ".part", ".partial", ".tmp", ".download", ".opdownload", Mover.PART)

    fun file(name: String): Boolean =
        name.startsWith(".") || partial.any { name.lowercase(Locale.ROOT).endsWith(it) }

    /** A file changed in the last [settleMs] may still be arriving. */
    fun settling(item: FileItem, now: Long, settleMs: Long = 60_000): Boolean = now - item.modified in 0 until settleMs
}

object Sizes {
    fun text(bytes: Long): String = when {
        bytes < 1_000 -> "$bytes B"
        bytes < 1_000_000 -> "${bytes / 1_000} KB"
        bytes < 10_000_000 -> trim(bytes / 1_000_000.0) + " MB"
        bytes < 1_000_000_000 -> "${Math.round(bytes / 1_000_000.0)} MB"
        else -> trim(bytes / 1_000_000_000.0) + " GB"
    }

    private fun trim(v: Double) = String.format(Locale.ROOT, "%.1f", v).removeSuffix(".0")
}

/** WhatsApp opens photos and videos from its own folders, so a file taken out of them stops opening in the chat. */
fun isWhatsApp(path: String): Boolean = "/com.whatsapp" in path || "/WhatsApp/Media/" in path || "/WhatsApp Business/Media/" in path

/** Where Android puts a memory card or a USB stick. The phone's own storage is under "emulated". */
private val card = Regex("^/?storage/(?!emulated(?:/|$)|self(?:/|$))[^/]+")

/** A folder's whole path the way a person would say it: "VidMate › Video". [path] is relative to the phone's storage. */
fun trail(path: String): String = when {
    card.containsMatchIn(path) -> path.replace(card, "").trim('/').let { if (it.isEmpty()) "SD card" else "SD card › ${trail(it)}" }
    isWhatsApp("/$path/") -> "WhatsApp"
    path.isBlank() -> "Phone storage"
    else -> path.trim('/').split('/').joinToString(" › ") { placeName(it) }
}

/** What to call a folder: the names people know rather than the ones on disk. */
fun placeName(folder: String): String = when (val n = folder.trimEnd('/').substringAfterLast('/')) {
    "Download" -> "Downloads"
    "0", "" -> "Phone storage"
    else -> if (isWhatsApp("$folder/")) "WhatsApp" else n
}
