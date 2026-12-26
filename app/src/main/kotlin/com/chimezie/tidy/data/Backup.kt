package com.chimezie.tidy.data

import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.Special
import org.json.JSONArray
import org.json.JSONObject

/** Rules as a plain file that can be kept, shared or moved to another phone. */
object Backup {
    data class Saved(val rules: List<Rule>, val sources: List<String>, val dests: List<String>, val genres: Map<String, String>)

    private fun list(l: Collection<Any>) = JSONArray(l.toList())
    private fun JSONObject.strings(k: String): List<String> = optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()

    fun write(s: Store): String = JSONObject().put("app", "Tidy").put("version", 1)
        .put("rules", JSONArray(s.rules.map { r ->
            JSONObject().put("name", r.title).put("to", r.dest).put("from", r.source ?: JSONObject.NULL).put("types", list(r.kinds.map { it.name })).put("endings", list(r.exts)).put("words", list(r.words))
                .put("special", r.special.name).put("minSeconds", r.minSeconds).put("on", r.enabled).put("id", r.id)
        }))
        .put("folders", list(s.customSources)).put("newFolders", list(s.customDests)).put("genreFolders", JSONObject(s.genreFolders as Map<*, *>)).toString(2)

    /** Null when the file isn't one of Tidy's. A rule this version can't understand is left out. */
    fun read(text: String): Saved? = runCatching {
        val o = JSONObject(text)
        if (o.optString("app") != "Tidy") return null
        val a = o.getJSONArray("rules")
        val rules = (0 until a.length()).mapNotNull { i ->
            runCatching {
                val r = a.getJSONObject(i)
                Rule(r.getString("id"), r.getString("name"), r.getString("to"), r.strings("types").map(Kind::valueOf).toSet(), r.strings("words"), if (r.isNull("from")) null else r.getString("from"), Special.valueOf(r.getString("special")), r.getInt("minSeconds"), r.getBoolean("on"), r.strings("endings").toSet())
                    .takeIf { ".." !in it.dest.split("/") && it.dest.isNotBlank() && !(it.everything && it.source == null) }
            }.getOrNull()
        }
        fun safe(l: List<String>) = l.filter { it.isNotBlank() && ".." !in it.split("/") && !it.startsWith("/") && !it.startsWith("Android") }
        val g = o.optJSONObject("genreFolders")
        Saved(rules, safe(o.strings("folders")), safe(o.strings("newFolders")), g?.keys()?.asSequence()?.associateWith { g.getString(it) }?.filterValues { safe(listOf(it)).isNotEmpty() }.orEmpty())
    }.getOrNull()
}
