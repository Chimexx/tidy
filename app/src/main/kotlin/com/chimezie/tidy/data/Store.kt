package com.chimezie.tidy.data

import android.content.Context
import com.chimezie.tidy.core.Line
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.RuleEngine
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.When

/** Everything the person has chosen. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("tidy", Context.MODE_PRIVATE)

    private fun put(key: String, v: String) = p.edit().putString(key, v).apply()
    private fun put(key: String, v: Set<String>) = p.edit().putStringSet(key, v.toSet()).apply()
    private fun strings(key: String, default: Set<String>): Set<String> = p.getStringSet(key, null)?.toSet() ?: default
    private fun lines(key: String): List<String> = p.getString(key, null)?.lines()?.filter { it.isNotEmpty() }.orEmpty()

    var setUp: Boolean get() = p.getBoolean("setup", false); set(v) = p.edit().putBoolean("setup", v).apply()
    var theme: Theme get() = Theme.valueOf(p.getString("theme", null) ?: "SYSTEM"); set(v) = put("theme", v.name)
    var whenAuto: When get() = When.valueOf(p.getString("when", null) ?: "ARRIVE"); set(v) = put("when", v.name)
    var picked: Set<String> get() = strings("picked", setOf("downloads", "screenshots", "documents")); set(v) = put("picked", v)
    /** Nothing is sorted by itself until the person has seen a sort and asked for it. */
    var auto: Set<String> get() = strings("auto", emptySet()); set(v) = put("auto", v)
    var switches: Set<Switch>
        get() = strings("switches", setOf("WHATSAPP", "ONLINE", "TIDY", "HAPTICS")).mapNotNull { n -> Switch.entries.firstOrNull { it.name == n } }.toSet()
        set(v) = put("switches", v.map { it.name }.toSet())
    var customSources: List<String> get() = lines("sources"); set(v) = put("sources", v.joinToString("\n"))
    var customDests: List<String> get() = lines("dests"); set(v) = put("dests", v.joinToString("\n"))
    var genreFolders: Map<String, String>
        get() = lines("genres").map(Line::parse).filter { it.size == 2 }.associate { it[0] to it[1] }
        set(v) = put("genres", v.map { Line.of(it.key, it.value) }.joinToString("\n"))
    var rules: List<Rule>
        get() = p.getString("rules", null)?.lines()?.filter { it.isNotEmpty() }?.mapNotNull(RuleEngine::read) ?: RuleEngine.starter
        set(v) = put("rules", v.joinToString("\n", transform = RuleEngine::write))
    /** Where files went lately, newest first. */
    var recent: List<String> get() = lines("recent"); set(v) = put("recent", v.take(8).joinToString("\n"))
    /** Pictures the person has said are not memes, so they aren't offered again. */
    var notMemes: Set<String> get() = strings("notmemes", emptySet()); set(v) = put("notmemes", v)
    var lastSummary: Long get() = p.getLong("summary", 0); set(v) = p.edit().putLong("summary", v).apply()
    var movedSince: Int get() = p.getInt("moved", 0); set(v) = p.edit().putInt("moved", v).apply()

    init {
        // The first version sorted WhatsApp by default. It is now left alone until the person sets it up.
        if (p.getInt("version", 1) < 2) {
            if (p.contains("picked")) picked -= "whatsapp"
            if ("whatsapp" in auto) auto -= "whatsapp"
            if (p.contains("rules")) rules = rules.filter { it.id != "wavideos" }.map { if (it.source == "whatsapp") it.copy(enabled = false) else it }
            p.edit().putInt("version", 2).apply()
        }
    }
}
