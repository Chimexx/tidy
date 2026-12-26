package com.chimezie.tidy.core.view

import com.chimezie.tidy.core.Mover
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** A text file as read, with what is needed to write it back the way it was. */
data class TextDoc(val text: String, val charset: Charset, val mark: ByteArray, val windows: Boolean) {
    fun bytes(edited: String): ByteArray = mark + (if (windows) edited.replace("\n", "\r\n") else edited).toByteArray(charset)

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)

    companion object {
        private val marks = listOf(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) to Charsets.UTF_8,
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE,
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE,
        )

        /** Null when the bytes aren't text, so nothing gets rewritten as something it isn't. */
        fun read(bytes: ByteArray): TextDoc? {
            val found = marks.firstOrNull { (m, _) -> bytes.size >= m.size && m.indices.all { bytes[it] == m[it] } }
            val mark = found?.first ?: ByteArray(0)
            if (found == null && bytes.any { it == 0.toByte() }) return null
            val body = ByteBuffer.wrap(bytes, mark.size, bytes.size - mark.size)
            // Older files that aren't UTF-8 are read as Latin-1, which keeps every byte as it was.
            val (charset, raw) = found?.let { it.second to decode(body, it.second) }
                ?: decode(body.duplicate(), Charsets.UTF_8)?.let { Charsets.UTF_8 to it }
                ?: (Charsets.ISO_8859_1 to decode(body, Charsets.ISO_8859_1))
            if (raw == null) return null
            val windows = "\r\n" in raw
            return TextDoc(if (windows) raw.replace("\r\n", "\n") else raw, charset, mark, windows)
        }

        private fun decode(b: ByteBuffer, c: Charset): String? = try {
            c.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(b).toString()
        } catch (_: CharacterCodingException) { null }

        /** Writes beside the file and swaps it in, so a failed save leaves the old one whole. */
        fun save(to: File, bytes: ByteArray) {
            val part = File(to.parentFile, ".${to.name}${Mover.PART}")
            try {
                part.writeBytes(bytes)
                if (!part.renameTo(to)) throw IOException("${to.name} couldn’t be saved")
            } finally { part.delete() }
        }
    }
}
