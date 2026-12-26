package com.chimezie.tidy.core

enum class Special { NONE, GENRE, MEME }

/**
 * [source] is a source folder's id, or null for any folder. [dest] is a destination's name, or "/" and a path for a folder already on the phone.
 * A rule needs something to match on, or a [source] to take everything from.
 */
data class Rule(
    val id: String,
    val title: String,
    val dest: String,
    val kinds: Set<Kind> = emptySet(),
    val words: List<String> = emptyList(),
    val source: String? = null,
    val special: Special = Special.NONE,
    val minSeconds: Int = 0,
    val enabled: Boolean = true,
    /** Endings without the dot, in lower case. */
    val exts: Set<String> = emptySet(),
) {
    /** Nothing narrows it down, so it takes everything. Only allowed from one chosen folder. */
    val everything get() = kinds.isEmpty() && words.isEmpty() && exts.isEmpty() && special == Special.NONE
}

/** What is known about a file beyond its name. Looked up only when a rule asks. */
interface Facts {
    fun genre(item: FileItem): String? = null
    fun isMeme(item: FileItem): Boolean = false
    fun seconds(item: FileItem): Int? = null

    object None : Facts
}

data class Match(val item: FileItem, val dest: String, val ruleId: String)

data class Plan(val matches: List<Match>, val unsorted: List<FileItem>) {
    /** Biggest group first, so the top of the screen covers most of the files. */
    val groups: List<Pair<String, List<FileItem>>>
        get() = matches.groupBy({ it.dest }, { it.item }).toList().sortedWith(compareByDescending<Pair<String, List<FileItem>>> { it.second.size }.thenBy { it.first })
}

object RuleEngine {
    fun write(r: Rule): String = Line.of(r.id, r.title, r.dest, r.kinds.joinToString(","), r.words.joinToString("|"), r.source.orEmpty(), r.special, r.minSeconds, r.enabled, r.exts.joinToString(","))

    fun read(line: String): Rule? = runCatching {
        val f = Line.parse(line)
        Rule(f[0], f[1], f[2], f[3].split(",").filter { it.isNotEmpty() }.map(Kind::valueOf).toSet(), f[4].split("|").filter { it.isNotEmpty() }, f[5].ifEmpty { null }, Special.valueOf(f[6]), f[7].toInt(), f[8].toBoolean(), f.getOrElse(9) { "" }.split(",").filter { it.isNotEmpty() }.toSet())
    }.getOrNull()

    fun match(item: FileItem, source: String, rules: List<Rule>, facts: Facts = Facts.None): Match? {
        for (r in rules) {
            if (!r.enabled || (r.source != null && r.source != source)) continue
            if (r.everything && r.source == null) continue
            if (r.exts.isNotEmpty() && item.ext !in r.exts) continue
            if (r.kinds.isNotEmpty() && item.kind !in r.kinds) continue
            if (r.words.isNotEmpty() && r.words.none { item.name.contains(it, ignoreCase = true) }) continue
            if (r.minSeconds > 0 && (facts.seconds(item) ?: 0) < r.minSeconds) continue
            when (r.special) {
                Special.NONE -> return Match(item, r.dest, r.id)
                Special.MEME -> if (item.kind == Kind.IMAGE && facts.isMeme(item)) return Match(item, r.dest, r.id)
                Special.GENRE -> if (item.kind == Kind.MUSIC) facts.genre(item)?.let { return Match(item, it, r.id) }
            }
        }
        return null
    }

    fun plan(items: List<FileItem>, source: String, rules: List<Rule>, facts: Facts = Facts.None): Plan {
        val matches = ArrayList<Match>()
        val rest = ArrayList<FileItem>()
        for (item in items) match(item, source, rules, facts)?.let(matches::add) ?: rest.add(item)
        return Plan(matches, rest)
    }

    /** Samsung and Pixel put the app's name in a screenshot's file name, so chats can be told apart. */
    val starter: List<Rule> = listOf(
        Rule("receipts", "Files named “receipt”", "Receipts", words = listOf("receipt")),
        Rule("pdfs", "PDFs", "PDFs", kinds = setOf(Kind.PDF)),
        Rule("chats", "Screenshots of chats", "Chats", kinds = setOf(Kind.IMAGE), words = listOf("_WhatsApp", "_Telegram", "_Messages", "_Messenger", "_Instagram", "_Snapchat"), source = "screenshots"),
        Rule("songs", "Songs, by the artist’s genre", "Music", special = Special.GENRE, source = "downloads"),
        Rule("memes", "Memes", "Memes", special = Special.MEME),
        Rule("pictures", "Photos and pictures", "Images", kinds = setOf(Kind.IMAGE), source = "downloads"),
        Rule("videos", "Videos", "Videos", kinds = setOf(Kind.VIDEO), source = "downloads"),
        Rule("audio", "Audio longer than 1 minute", "Music", kinds = setOf(Kind.MUSIC), minSeconds = 60, source = "downloads", enabled = false),
        Rule("apps", "App installers", "Apps", kinds = setOf(Kind.APP), source = "downloads"),
    )

    private val filler = setOf("img", "image", "vid", "video", "file", "scan", "document", "doc", "final", "copy", "new", "the", "and", "pdf", "screenshot", "download")

    /** A word shared by files the person just filed in the same place, long enough to be worth a rule. */
    fun sharedWord(names: List<String>): String? {
        if (names.size < 2) return null
        fun words(n: String) = Regex("""\p{L}{4,}""").findAll(Names.split(n).first.lowercase()).map { it.value }.filter { it !in filler }.toSet()
        return names.map(::words).reduce { a, b -> a intersect b }.maxWithOrNull(compareBy<String> { it.length }.thenByDescending { it })
    }
}
