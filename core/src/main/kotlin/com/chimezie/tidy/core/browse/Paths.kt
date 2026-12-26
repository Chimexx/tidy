package com.chimezie.tidy.core.browse

import java.io.File

/**
 * Reads a path as a person might paste it: in full, from the phone's storage down, with the /sdcard
 * short form, as a file:// address or as the app writes it ("Phone › Download"). Null unless it names
 * something inside one of [drives], the first of which is the phone's own storage.
 */
object Paths {
    fun resolve(text: String, drives: List<String>): File? {
        val phone = drives.firstOrNull() ?: return null
        var t = text.trim().trim('"', '\'').trim().removePrefix("file://")
        if (t.isEmpty() || '\n' in t) return null
        if ('›' in t) t = t.split('›').map { it.trim() }.filter { it.isNotEmpty() }.let { if (it.firstOrNull() == "Phone") it.drop(1) else it }.joinToString("/")
        for (short in listOf("/sdcard", "/storage/self/primary", "/storage/emulated/0")) if (t == short || t.startsWith("$short/")) { t = phone + t.removePrefix(short); break }
        val f = File(if (t.startsWith("/")) t else "$phone/$t").normalize()
        return f.takeIf { drives.any { d -> f.path == d || f.path.startsWith("$d/") } && f.exists() }
    }
}
