package com.chimezie.tidy.core

import java.io.File
import java.text.Normalizer
import java.util.Locale

object Artists {
    /** The same artist however they are typed: case, accents and punctuation don't count. */
    fun key(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFD).lowercase(Locale.ROOT)
        .replace(Regex("""\p{M}+"""), "").replace("&", " and ").replace(Regex("""^the\s+"""), "").replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

    private val feature = Regex("""\s*[\(\[]?\s*\b(feat\.?|ft\.?|featuring|with)\s.*$""", RegexOption.IGNORE_CASE)
    private val others = Regex("""\s*(,|;|/|\bx\b|\bvs\.?\s|\s&\s)\s*.*$""", RegexOption.IGNORE_CASE)
    private val blank = setOf("", "unknown", "unknown artist", "various artists", "various", "artist", "untitled")
    private val junk = Regex("""\s*[\(\[][^)\]]*(official|audio|video|lyric|prod|\.com|\.ng|mp3|naija|download|hd|visualizer)[^)\]]*[\)\]]|\s*[-_|]?\s*\b(www\.)?[\w-]+\.(com|ng|net|org|co)\b.*$""", RegexOption.IGNORE_CASE)

    /** The lead artist from the tag, or from a name like "03. Artist - Title (Official Audio).mp3". */
    fun lead(tag: String?, fileName: String): String? {
        val t = tag?.trim().orEmpty()
        if (key(t) !in blank && !t.contains(".com", true) && !t.contains(".ng", true)) return trim(t)
        val stem = Names.split(Names.tidy(fileName) ?: fileName).first.replace('_', ' ').replace(junk, "").replace(Regex("""^\d{1,3}\s*[.\-)]\s*"""), "")
        val parts = stem.split(Regex("""\s+[-–—]\s+"""), limit = 2)
        if (parts.size < 2) return null
        return trim(parts[0]).takeIf { key(it) !in blank }
    }

    private fun trim(a: String): String = a.replace(feature, "").let { b -> b.replace(others, "").ifBlank { b } }.trim()

    fun title(tag: String?, fileName: String): String {
        val raw = tag?.takeIf { it.isNotBlank() } ?: Names.split(Names.tidy(fileName) ?: fileName).first.replace('_', ' ').let { s -> s.split(Regex("""\s+[-–—]\s+"""), limit = 2).last() }
        return raw.replace(junk, "").replace(feature, "").trim()
    }
}

object Genres {
    val all = listOf("Afrobeats", "Hip-hop", "Gospel", "R&B", "Amapiano", "Highlife", "Reggae", "Fuji", "Pop")

    // Order matters: "alternative r&b" is R&B before it is anything else, "gospel" wins over "hip hop gospel".
    private val words: List<Pair<String, List<String>>> = listOf(
        "Gospel" to listOf("gospel", "christian", "worship", "praise", "ccm", "inspirational"),
        "Amapiano" to listOf("amapiano", "afropiano", "gqom"),
        "Fuji" to listOf("fuji", "apala", "juju", "sakara", "waka music"),
        "Highlife" to listOf("highlife", "hiplife", "igbo rap highlife", "ogene"),
        "Afrobeats" to listOf("afrobeat", "afro beat", "afro pop", "afropop", "afro fusion", "afro soul", "afroswing", "alte", "naija", "bongo flava", "african", "afro"),
        "R&B" to listOf("r and b", "rnb", "rhythm and blues", "soul", "new jack swing", "funk"),
        "Hip-hop" to listOf("hip hop", "hiphop", "rap", "trap", "drill", "grime"),
        "Reggae" to listOf("reggae", "dancehall", "ragga", "ska", "dub", "rocksteady"),
        "Pop" to listOf("pop"),
    )

    /** One of the app's genres for whatever a service or a tag calls it, or null. */
    fun map(raw: String): String? {
        val k = " " + Artists.key(raw) + " "
        return words.firstOrNull { (_, w) -> w.any { if (it == "pop" || it == "dub" || it == "ska" || it == "rap" || it == "alte") k.contains(" $it ") else k.contains(" $it") } }?.first
    }

    /** What people call the folder for each genre. */
    private val folders = mapOf(
        "Afrobeats" to setOf("afrobeats", "afrobeat", "afro", "afropop", "naija", "nigerian", "naijamusic"), "Hip-hop" to setOf("hiphop", "rap", "rapmusic"), "Gospel" to setOf("gospel", "worship", "praise", "christian"),
        "R&B" to setOf("rnb", "rb", "randb", "rhythmandblues"), "Amapiano" to setOf("amapiano"), "Highlife" to setOf("highlife"), "Reggae" to setOf("reggae", "dancehall"), "Fuji" to setOf("fuji"), "Pop" to setOf("pop", "popmusic"),
    )

    /** How well a folder's name suits a genre: 0 for not at all, more for a closer match. "Hip-hop &RnB" suits two. */
    fun fit(genre: String, folder: String): Int {
        val names = folders[genre] ?: return 0
        val w = Regex("[a-z0-9]+").findAll(folder.lowercase(Locale.ROOT)).map { it.value }.toList()
        if (w.joinToString("") in names) return 3
        for (i in w.indices) for (j in i until minOf(w.size, i + 3)) if (w.subList(i, j + 1).joinToString("") in names) return 2
        // "HipHopRnB" has no gaps to split on, so only names too long to turn up by chance count.
        return if (names.any { it.length >= 6 && it in w.joinToString("") }) 1 else 0
    }

    /** Picks from several names, each with a number of votes. Ties go to the first. */
    fun pick(tags: List<Pair<String, Int>>): String? {
        val score = LinkedHashMap<String, Int>()
        for ((name, votes) in tags) map(name)?.let { score.merge(it, votes.coerceAtLeast(1), Int::plus) }
        return score.maxByOrNull { it.value }?.key
    }
}

enum class Source { YOU, ONLINE, NOTHING }

/** Remembered artists. What the person chose always wins, and "not found" is remembered for a while too. */
class ArtistMemory(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Known(val name: String, val genre: String?, val source: Source, val at: Long)
    private val map = LinkedHashMap<String, Known>()

    init {
        if (file.exists()) file.forEachLine { l ->
            runCatching { Line.parse(l).let { map[it[0]] = Known(it[1], it[2].ifEmpty { null }, Source.valueOf(it[3]), it[4].toLong()) } }
        }
    }

    @Synchronized fun genre(artist: String): String? = map[Artists.key(artist)]?.genre

    /** False once an artist is settled, or was looked for in the last [RETRY_DAYS] days. */
    @Synchronized fun shouldSearch(artist: String): Boolean {
        val k = map[Artists.key(artist)] ?: return true
        return k.genre == null && clock() - k.at > RETRY_DAYS * History.DAY
    }

    @Synchronized fun remember(artist: String, genre: String?, source: Source) {
        val key = Artists.key(artist)
        if (key.isEmpty() || (map[key]?.source == Source.YOU && source != Source.YOU)) return
        val k = Known(artist, genre, source, clock())
        map[key] = k
        file.parentFile?.mkdirs()
        file.appendText(Line.of(key, k.name, k.genre.orEmpty(), k.source, k.at) + "\n")
    }

    companion object { const val RETRY_DAYS = 14 }
}
