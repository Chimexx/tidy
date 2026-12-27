package com.chimezie.tidy.data

import android.content.Context
import com.chimezie.tidy.core.Line
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.RuleEngine
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.ui.TextSize
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.When

/** Everything the person has chosen. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("tidy", Context.MODE_PRIVATE)

    private fun put(key: String, v: String) = p.edit().putString(key, v).apply()
    private fun put(key: String, v: Set<String>) = p.edit().putStringSet(key, v.toSet()).apply()
    private fun strings(key: String, default: Set<String>): Set<String> = p.getStringSet(key, null)?.toSet() ?: default
    /** A setting made of many lines. They are taken apart once and kept until the setting changes, since some are asked for thousands of times in a scan. */
    private inner class Kept<T>(private val key: String, private val read: (List<String>?) -> T) {
        @Volatile private var last: Pair<String?, T>? = null
        fun get(): T {
            val text = p.getString(key, null)
            last?.let { (was, v) -> if (was == text) return v }
            return read(text?.lines()?.filter { it.isNotEmpty() }).also { last = text to it }
        }
    }
    private fun pairs(l: List<String>?): Map<String, String> = l.orEmpty().map(Line::parse).filter { it.size == 2 }.associate { it[0] to it[1] }
    private val keptSources = Kept("sources") { it.orEmpty() }
    private val keptDests = Kept("dests") { it.orEmpty() }
    private val keptGenres = Kept("genres", ::pairs)
    private val keptRules = Kept("rules") { it?.mapNotNull(RuleEngine::read) ?: RuleEngine.starter }
    private val keptViews = Kept("views", ::pairs)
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
    var customSources: List<String> get() = keptSources.get(); set(v) = put("sources", v.joinToString("\n"))
    var customDests: List<String> get() = keptDests.get(); set(v) = put("dests", v.joinToString("\n"))
    var genreFolders: Map<String, String>
        get() = keptGenres.get()
        set(v) = put("genres", v.map { Line.of(it.key, it.value) }.joinToString("\n"))
    var rules: List<Rule>
        get() = keptRules.get()
        set(v) = put("rules", v.joinToString("\n", transform = RuleEngine::write))
    /** Where files went lately, newest first. */
    var recent: List<String> get() = lines("recent"); set(v) = put("recent", v.take(8).joinToString("\n"))
    /** Pictures the person has said are not memes, so they aren't offered again. */
    var notMemes: Set<String> get() = strings("notmemes", emptySet()); set(v) = put("notmemes", v)
    var lastSummary: Long get() = p.getLong("summary", 0); set(v) = p.edit().putLong("summary", v).apply()
    var movedSince: Int get() = p.getInt("moved", 0); set(v) = p.edit().putInt("moved", v).apply()

    // ---- looks

    var accent: String get() = p.getString("accent", null) ?: "Ocean"; set(v) = put("accent", v)
    var header: String get() = p.getString("header", null) ?: "NONE"; set(v) = put("header", v)
    var folderStyle: String? get() = p.getString("folderstyle", null); set(v) = p.edit().putString("folderstyle", v).apply()
    var fileStyle: String? get() = p.getString("filestyle", null); set(v) = p.edit().putString("filestyle", v).apply()
    var darkGrey: Boolean get() = p.getBoolean("darkgrey", false); set(v) = p.edit().putBoolean("darkgrey", v).apply()
    var textSize: TextSize get() = TextSize.entries.firstOrNull { it.name == p.getString("textsize", null) } ?: TextSize.STANDARD; set(v) = put("textsize", v.name)

    // ---- the file browser

    var hidden: Boolean get() = p.getBoolean("hidden", false); set(v) = p.edit().putBoolean("hidden", v).apply()
    var reopen: Boolean get() = p.getBoolean("reopen", false); set(v) = p.edit().putBoolean("reopen", v).apply()
    /** Lists show names without website tags and dots. */
    var clean: Boolean get() = p.getBoolean("clean", true); set(v) = p.edit().putBoolean("clean", v).apply()
    /** What was searched for lately, newest first. */
    var searches: List<String> get() = lines("searches"); set(v) = put("searches", v.take(12).joinToString("\n"))
    var tabsBottom: Boolean get() = p.getBoolean("tabsbottom", false); set(v) = p.edit().putBoolean("tabsbottom", v).apply()
    var onClash: OnClash get() = OnClash.entries.firstOrNull { it.name == p.getString("clash", null) } ?: OnClash.KEEP_BOTH; set(v) = put("clash", v.name)
    var rail: String? get() = p.getString("rail", null); set(v) = p.edit().putString("rail", v).apply()
    var tabs: String? get() = p.getString("tabs", null); set(v) = p.edit().putString("tabs", v).apply()
    /** What Home last showed, so it is there the moment the app opens. */
    var home: String? get() = p.getString("home", null); set(v) = p.edit().putString("home", v).apply()
    var favourites: List<String>?
        get() = if (p.contains("favourites")) lines("favourites") else null
        set(v) = put("favourites", v.orEmpty().joinToString("\n"))
    /** How each folder was last looked at: its path to "VIEW,SORT". */
    var views: Map<String, String>
        get() = keptViews.get()
        set(v) = put("views", v.entries.toList().takeLast(300).joinToString("\n") { Line.of(it.key, it.value) })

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
