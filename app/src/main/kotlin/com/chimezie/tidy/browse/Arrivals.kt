package com.chimezie.tidy.browse

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import com.chimezie.tidy.core.Names
import java.io.File
import java.io.IOException
import java.io.InputStream

/** One file handed over by another app. [place] is set when it is a file on this phone that can be used as it is. */
class Arrival(val name: String, val place: File? = null, val open: () -> InputStream?)

/** What another app sent. [look] when it asked for the file to be shown, rather than shared it. */
class Arrivals(val files: List<Arrival>, val look: Boolean) {
    companion object {
        /** Null when the intent isn't about files. */
        fun of(context: Context, intent: Intent, root: File): Arrivals? {
            val look = intent.action == Intent.ACTION_VIEW
            val uris = when (intent.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> return null
            }.filter { it.scheme == "content" || it.scheme == "file" }
            if (uris.isNotEmpty()) return Arrivals(uris.map { from(context, it, intent.type, root) }, look)
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            if (look || text.isNullOrEmpty()) return null
            val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(60)
            return Arrivals(listOf(Arrival(safe("${title?.ifBlank { null } ?: "Shared text"}.txt")) { text.byteInputStream() }), false)
        }

        private fun from(context: Context, uri: Uri, type: String?, root: File): Arrival {
            val place = place(context, uri, root)
            if (place != null) return Arrival(place.name, place) { place.inputStream() }
            val told = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            var name = safe(told ?: uri.lastPathSegment.orEmpty())
            if ('.' !in name) {
                val kind = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: type
                MimeTypeMap.getSingleton().getExtensionFromMimeType(kind)?.let { name = "$name.$it" }
            }
            return Arrival(name) {
                // A bare path could point at Tidy's own private files, so only paths on the shared storage are followed.
                if (uri.scheme == "file") throw IOException("That file is out of reach")
                context.contentResolver.openInputStream(uri)
            }
        }

        /** The real file behind an address, when it is one on the phone's storage or a card. */
        private fun place(context: Context, uri: Uri, root: File): File? = runCatching {
            val path = when {
                uri.scheme == "file" -> uri.path
                uri.authority == "com.android.externalstorage.documents" -> DocumentsContract.getDocumentId(uri).let { id ->
                    val drive = id.substringBefore(':'); if (drive == "primary") "${root.path}/${id.substringAfter(':')}" else "/storage/$drive/${id.substringAfter(':')}"
                }
                uri.authority == "media" -> @Suppress("DEPRECATION") context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                else -> null
            } ?: return null
            val f = File(path).canonicalFile
            f.takeIf { (it.startsWith(root.canonicalFile) || it.startsWith(File("/storage"))) && it.isFile && it.canRead() }
        }.getOrNull()

        /** The other app chooses this name, so it is never allowed to reach outside the folder it's put in. */
        internal fun safe(name: String): String {
            val plain = name.substringAfterLast('/').replace(Regex("""[\\/:*?"<>|\x00-\x1f]"""), " ").trim()
            val (stem, ext) = Names.split(plain)
            return if (plain.trim('.', ' ').isEmpty()) "Shared file" else stem.take(80) + ext.take(20)
        }
    }
}
