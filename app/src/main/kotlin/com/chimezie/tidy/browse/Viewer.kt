package com.chimezie.tidy.browse

import androidx.compose.runtime.Immutable
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.archive.Archives
import com.chimezie.tidy.core.archive.Packed
import com.chimezie.tidy.core.view.Json
import com.chimezie.tidy.core.view.Opens
import com.chimezie.tidy.core.view.Table
import com.chimezie.tidy.core.view.TextDoc
import java.io.File
import java.io.IOException

/** A file being looked at inside Tidy. */
sealed interface Viewer {
    val path: String
    val name: String get() = path.substringAfterLast('/')

    data class Loading(override val path: String) : Viewer
    data class Failed(override val path: String, val why: String) : Viewer
    data class Pdf(override val path: String) : Viewer

    /** [text] is what's on screen and [saved] what's in the file. [version] rises when the text is replaced from outside the field. */
    @Immutable data class Text(
        override val path: String, val doc: TextDoc, val text: String = doc.text, val saved: String = doc.text,
        val editing: Boolean = false, val problem: String? = null, val leaving: Boolean = false, val version: Int = 0,
        /** Why it can only be read, or null when it can be changed. */
        val readOnly: String? = null,
    ) : Viewer {
        val changed: Boolean get() = text != saved
        val json: Boolean get() = path.endsWith(".json", true)
        val markdown: Boolean get() = path.endsWith(".md", true) || path.endsWith(".markdown", true)
    }

    @Immutable data class Grid(override val path: String, val table: Table, val rows: List<List<String>> = table.rows, val sorted: Int? = null, val ascending: Boolean = true) : Viewer

    /** [dir] is the folder inside being shown, empty at the top. [places] are where else it can be unpacked. */
    @Immutable data class Archive(
        override val path: String, val entries: List<Packed>, val dir: String = "", val marked: Set<String> = emptySet(),
        val choosing: Boolean = false, val places: List<Pair<String, String>> = emptyList(),
    ) : Viewer {
        val rows: List<Packed> get() = entries.filter { it.path.substringBeforeLast('/', "") == dir }.sortedWith(compareByDescending<Packed> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
}

/** Reads a file into what is shown for it. Never throws. */
object Viewing {
    private const val TOO_BIG = 4_000_000L
    /** Above this the editor gets slow to type in. */
    private const val EDITABLE = 300_000

    /** [fixed] says why a temporary copy can only be read. */
    fun read(f: File, fixed: String?): Viewer = try {
        when (Opens.of(f.name)) {
            Opens.PDF -> Viewer.Pdf(f.path)
            Opens.ARCHIVE -> Viewer.Archive(f.path, Archives.list(f))
            Opens.TEXT, Opens.TABLE -> words(f, fixed)
            null -> Viewer.Failed(f.path, "Tidy can’t show this sort of file")
        }
    } catch (x: IOException) {
        Viewer.Failed(f.path, x.message ?: "It couldn’t be read")
    } catch (x: RuntimeException) {
        Viewer.Failed(f.path, "It may be damaged")
    } catch (x: OutOfMemoryError) {
        Viewer.Failed(f.path, "It’s too big to show here")
    }

    private fun words(f: File, fixed: String?): Viewer {
        if (f.length() > TOO_BIG) return Viewer.Failed(f.path, "At ${Sizes.text(f.length())} it’s too big to show here")
        val doc = TextDoc.read(f.readBytes()) ?: return Viewer.Failed(f.path, "It isn’t plain text inside")
        if (Opens.of(f.name) == Opens.TABLE) return Viewer.Grid(f.path, Table.read(doc.text))
        val why = when {
            fixed != null -> fixed
            doc.text.length > EDITABLE -> "Too long to edit here, so it’s read only"
            !f.canWrite() -> "Android won’t allow changes to this file"
            else -> null
        }
        val json = f.name.endsWith(".json", true)
        // A file written on one line is laid out for reading; it only changes if it's saved.
        val shown = if (json && '\n' !in doc.text.trim()) runCatching { Json.pretty(doc.text) }.getOrDefault(doc.text) else doc.text
        return Viewer.Text(f.path, doc, shown, shown, problem = if (json) Json.problem(shown) else null, readOnly = why)
    }
}
