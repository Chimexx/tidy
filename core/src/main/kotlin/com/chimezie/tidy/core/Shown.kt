package com.chimezie.tidy.core

/** Easier names to read in a list. The files themselves keep the names they have. */
object Shown {
    private const val SITE = """(?:www\.)?[\w-]+(?:\.[\w-]+)*\.(?:com|net|org|co|io|tv|me|info|biz|xyz|site|online|to|cc|in|ng|uk|ws|lol|vip|club|app|dev|fun|pw|live)"""
    /** A website in brackets, or one in front with a dash after it. */
    private val tag = Regex("""[\s._-]*[\[({]\s*$SITE\s*[])}]""", RegexOption.IGNORE_CASE)
    private val lead = Regex("""^(?:www\.[\w-]+\.\w{2,6})[\s._]*-[\s._]*""", RegexOption.IGNORE_CASE)
    /** What release names carry besides the title. The picture size stays, since it tells two copies apart. */
    private val noise = Regex(
        """(?<![\p{L}\p{N}])(?:WEB[ ._-]?DL|WEB[ ._-]?Rip|WEB|HDRip|BluRay|Blu-Ray|BRRip|BDRip|DVDRip|HDTV|HDTS|HDCAM|REMUX|[xh][ .]?26[45]|HEVC|AVC|10bit|8bit|HDR10?|AAC(?:[ .]?\d[ .]\d)?|E?AC3|DDP?\+?(?:[ .]?\d[ .]\d)?|DTS(?:-HD)?|ESubs?|MSubs?|AMZN|NF|DSNP|HMAX|ATVP|PROPER|REPACK)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )
    private val episode = Regex("""(?i)(?<![\p{L}\p{N}])s\d{1,2}[ ._]?e\d{1,3}(?![\p{L}\p{N}])""")

    /** The name to show for [name], or null when it is fine as it is. */
    fun of(name: String): String? {
        // The dot is what says a file is hidden.
        if (name.startsWith(".")) return null
        val stem = Names.split(name).first
        var s = stem.replace(tag, " ").replace(lead, "")
        if (Kind.of(name) == Kind.VIDEO && (s.count { it == '.' || it == '_' } >= 2 && ' ' !in stem || episode.containsMatchIn(s))) {
            // A dot between two digits may be a date or a title such as 12.12.12.
            s = s.replace(noise, " ").replace('_', ' ').replace(Regex("""(?<!\d)\.|\.(?!\d)"""), " ")
        }
        if (s == stem) return null
        s = s.replace(Regex("""\(\s*\)|\[\s*]"""), " ").replace(Regex("""\s{2,}"""), " ").trim(' ', '-', '.', '_')
        return s.takeIf { it.isNotBlank() && it != stem }
    }

    /** Shown names for a folder, by real name. Two files that would look the same keep their real names. */
    fun of(names: Collection<String>): Map<String, String> {
        val out = names.mapNotNull { n -> of(n)?.let { n to it } }.toMap()
        val twice = names.groupingBy { (out[it] ?: it).lowercase() to it.substringAfterLast('.').lowercase() }.eachCount()
        return out.filter { (n, s) -> twice[s.lowercase() to n.substringAfterLast('.').lowercase()] == 1 }
    }
}
