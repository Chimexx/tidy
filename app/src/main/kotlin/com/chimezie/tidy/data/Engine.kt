package com.chimezie.tidy.data

import com.chimezie.tidy.browse.Drives
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.ui.SpotUi
import com.chimezie.tidy.core.isWhatsApp
import com.chimezie.tidy.core.Merge
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.ArtistMemory
import com.chimezie.tidy.core.Artists
import com.chimezie.tidy.core.Facts
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Genres
import com.chimezie.tidy.core.History
import com.chimezie.tidy.core.MemeGuess
import com.chimezie.tidy.core.Mover
import com.chimezie.tidy.core.Plan
import com.chimezie.tidy.core.RuleEngine
import com.chimezie.tidy.core.Skip
import com.chimezie.tidy.core.Sorter
import com.chimezie.tidy.core.Source
import com.chimezie.tidy.core.Trash
import com.chimezie.tidy.core.browse.Transfer
import com.chimezie.tidy.ui.Look
import com.chimezie.tidy.ui.Switch
import java.io.File
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONException

/** The one place that touches files. Shared by the screens and the background sort, which take [lock] in turn. */
class Engine(
    val context: Context, val root: File = Environment.getExternalStorageDirectory(),
    private val hasAccess: () -> Boolean = { Environment.isExternalStorageManager() }, val lookup: GenreLookup = GenreLookup(),
    /** The top of each memory card and USB stick plugged in now. */
    val cards: () -> List<File> = { emptyList() },
) {
    val store = Store(context)
    private val dir = File(context.filesDir, "tidy")
    val history = History(File(dir, "history"))
    private val mover = Mover()
    val trash = Trash(File(root, ".TidyTrash"), mover, cards)
    val sorter = Sorter(mover, trash, history)
    val transfer = Transfer(mover, trash, history)
    val media = Media(dir)
    val artists = ArtistMemory(File(dir, "artists"))
    val lock = ReentrantLock(true)
    private val copiedFile = File(dir, "copied")

    val access: Boolean get() = hasAccess()

    // ---- places

    @Volatile private var known: Pair<Long, List<File>>? = null
    /** The cards, asked for again every few seconds at most, since listing files needs them over and over. */
    private fun mounted(): List<File> {
        known?.let { (at, l) -> if (System.nanoTime() - at < 3_000_000_000L) return l }
        return cards().also { known = System.nanoTime() to it }
    }

    /** The card a file or folder is on, or null when it's on the phone. */
    private fun cardOf(path: String): File? = mounted().firstOrNull { path == it.path || path.startsWith(it.path + "/") }

    /** A folder by the path Tidy knows it by: from the top of the phone's storage, or the whole path without its first "/" on a card. */
    fun at(path: String): File = cardOf("/$path")?.let { File("/$path") } ?: File(root, path)
    /** The other way round. */
    fun rel(path: String): String = path.removePrefix(root.path).trim('/')

    /** Where a source's files are. The camera and downloads may be on a card as well as the phone. */
    private fun placesOf(s: SourceDef): List<File> = s.dirs.flatMap { d -> listOf(at(d)) + if (s.id.startsWith("x:") || s.id == WHATSAPP) emptyList() else mounted().map { File(it, d) } }

    /** Where [dest] puts a file. One on a card stays on that card, unless the person chose an exact folder. */
    fun dirFor(f: FileItem, dest: String): File {
        val card = cardOf(f.path)
        return if (card == null || dest.startsWith("/") || dest in store.genreFolders) dirOf(dest) else File(card, pathOf(dest)).takeIf { cardOf("/${pathOf(dest)}") == null } ?: dirOf(dest)
    }

    val sources: List<SourceDef> get() = builtInSources + store.customSources.map(::customSource)
    /** Folders the person already has that do the same job as one of Tidy's, by name. Tidy uses theirs rather than making another. */
    @Volatile private var theirs: Map<String, String> = emptyMap()
    val dests: List<DestDef> get() = (builtInDests + store.customDests.map(::customDest)).map { d -> theirs[d.look.name]?.let { d.copy(path = it) } ?: d }

    /** Looks over the phone for folders that already suit each kind of file and each genre. */
    fun meet(spots: List<SpotUi> = folders()) {
        val out = HashMap<String, String>()
        fun plain(n: String) = n.lowercase().filter { it.isLetterOrDigit() }.removeSuffix("s")
        val spots = spots.filter { cardOf("/${it.path}") == null }
        // Another app's folder, or one being sorted from, is never taken for a place to sort into.
        val from = sources.flatMap { it.dirs }.toSet(); val usual = setOf("Documents", "Pictures", "Movies", "Music", "DCIM", "Download")
        for (d in builtInDests) if (!File(root, d.path).isDirectory) spots.filter { it.path !in from && ('/' !in it.path || it.path.substringBefore('/') in usual) && plain(it.path.substringAfterLast('/')) == plain(d.look.name) }.maxByOrNull { it.files }?.let { out[d.look.name] = it.path }
        for (g in Genres.all) if (!File(root, "Music/$g").isDirectory) {
            spots.map { it to Genres.fit(g, it.path.substringAfterLast('/')) }.filter { (s, k) -> k > 0 && (s.path.startsWith("Music/") || File(root, s.path).listFiles().orEmpty().any { Kind.of(it.name) == Kind.MUSIC }) }
                .maxWithOrNull(compareBy({ it.second }, { it.first.path.startsWith("Music/") }, { it.first.files }))?.let { out["genre:$g"] = it.first.path }
        }
        theirs = out
    }
    fun source(id: String) = sources.firstOrNull { it.id == id }
    fun isGenre(name: String) = name in Genres.all
    fun genrePath(g: String) = store.genreFolders[g] ?: theirs["genre:$g"] ?: "Music/$g"
    /** Whether songs of this genre have anywhere to go: a folder the person chose, or one already on the phone. */
    fun hasHome(g: String) = g in store.genreFolders || "genre:$g" in theirs || File(root, "Music/$g").isDirectory
    /** The path a destination stands for. One starting with "/" is a folder that was already on the phone. */
    fun pathOf(dest: String): String = if (dest.startsWith("/")) dest.drop(1) else if (isGenre(dest)) genrePath(dest) else dests.firstOrNull { it.look.name == dest }?.path ?: "Documents/$dest"
    fun dirOf(dest: String): File = at(pathOf(dest))
    /** The other way round: a folder Tidy already has a name for goes by that name. */
    fun destAt(path: String): String = dests.firstOrNull { it.path == path }?.look?.name ?: Genres.all.firstOrNull { it == path.substringAfterLast('/') && genrePath(it) == path } ?: "/$path"
    fun sourceAt(path: String): String = builtInSources.firstOrNull { it.id != WHATSAPP && path in it.dirs }?.id ?: "x:$path"

    /** How to draw a folder, whether it is a genre, somewhere files go, or somewhere they come from. */
    fun look(name: String): Look = plainLook(name).let { it.copy(path = pathOf(name)) }
    private fun plainLook(name: String): Look = if (name.startsWith("/")) spotLook(name.drop(1)) else genreLooks.firstOrNull { it.name == name } ?: dests.firstOrNull { it.look.name == name }?.look
        ?: sources.firstOrNull { it.look.name == name }?.look ?: when (name) { "Songs" -> songsLook; "Duplicates" -> dupesLook; else -> customDest(name).look }

    /** A folder on the phone, drawn the way Tidy draws it everywhere else if it's one it knows. */
    private fun spotLook(path: String): Look {
        val at = destAt(path)
        val known = if (!at.startsWith("/")) look(at) else builtInSources.firstOrNull { it.id != WHATSAPP && path in it.dirs }?.look
        return known?.copy(name = folderLook(path).name, icon = null, id = "/$path") ?: folderLook(path)
    }

    val place get() = dests.map { it.path }.plus(Genres.all.map(::genrePath)).plus(store.rules.filter { it.dest.startsWith("/") }.map { pathOf(it.dest) }).let { all -> HomePlace(root) { all } }

    // ---- listing

    private fun list(d: File): List<FileItem> = d.listFiles().orEmpty().filter { it.isFile && !Skip.file(it.name) }.map(FileItem::of)

    /** Files waiting in a source. WhatsApp files that were copied before are left out. */
    fun waiting(s: SourceDef, now: Long = System.currentTimeMillis()): List<FileItem> {
        val copied = if (s.copy) copiedBefore() else emptySet()
        val targets = (dests.map { File(root, it.path).path } + Genres.all.filter(::hasHome).map { dirOf(it).path }).toSet() - placesOf(s).map { it.path }.toSet()
        return placesOf(s).filter { it.isDirectory && (s.id.startsWith("x:") || it.path !in targets) }.flatMap(::list).filter { !Skip.settling(it, now) && it.path !in copied }
    }

    private fun copiedBefore(): Set<String> = history.all().flatMap { it.entries }.filter { it.act == Act.COPY && !it.undone }.map { it.from }.toSet() + copiedLog()
    private fun copiedLog(): Set<String> = if (copiedFile.exists()) copiedFile.readLines().toSet() else emptySet()

    /** Every file the person could see, leaving out other apps' folders except WhatsApp's. */
    fun everything(stop: () -> Boolean = { false }): List<FileItem> {
        val out = ArrayList<FileItem>()
        fun walk(d: File, depth: Int) {
            if (depth > 12 || stop()) return
            for (f in d.listFiles().orEmpty()) {
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) { if (!(depth == 0 && f.name == "Android")) walk(f, depth + 1) }
                else if (f.isFile && !Skip.file(f.name)) out += FileItem.of(f)
            }
        }
        walk(root, 0)
        mounted().forEach { walk(it, 0) }
        for (p in builtInSources.first { it.id == "whatsapp" }.dirs) if (p.startsWith("Android/")) out += list(File(root, p))
        return out
    }

    /** Folders already on the phone that hold files or could take some, leaving out other apps' own. */
    fun folders(): List<SpotUi> {
        val out = ArrayList<SpotUi>()
        fun walk(d: File, path: String, depth: Int): Int {
            val at = out.size; var n = 0; var deep = 0
            for (f in d.listFiles().orEmpty().sortedBy { it.name.lowercase() }) {
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) { val p = if (path.isEmpty()) f.name else "$path/${f.name}"; if (p != "Android" && !p.endsWith("/Android") && !isWhatsApp(f.path + "/") && depth < 10) deep += walk(f, p, depth + 1) }
                else if (f.isFile && !Skip.file(f.name)) n++
            }
            if (path.isNotEmpty()) out.add(at, SpotUi(spotLook(path), path, n, n + deep))
            return n + deep
        }
        walk(root, "", 0)
        for (card in mounted()) walk(card, card.path.drop(1), 0)
        // The phone makes plenty of folders nobody uses, so empty ones go last.
        return out.sortedBy { it.all == 0 }
    }

    /** What's in one folder right now, including files that only just arrived. */
    fun inside(path: String, deep: Boolean = false): List<FileItem> = Merge.files(at(path), deep = deep).map(FileItem::of)

    /** The phone's own folders, which stay even when a merge empties them. */
    val fixed get() = (listOf("DCIM", "DCIM/Camera", "Pictures", "Movies", "Music", "Documents", "Download", "Ringtones", "Alarms", "Notifications", "Podcasts", "Audiobooks", "Recordings") + sources.flatMap { it.dirs }).flatMap { d -> listOf(at(d)) + mounted().map { File(it, d) } }.map { it.path }.toSet() + mounted().map { it.path }

    /** Folders with nothing in them, on the phone and on any card. */
    fun empties(): List<File> = (listOf(root) + mounted()).flatMap { Merge.empties(it, fixed) }

    // ---- rules

    fun genreOf(f: FileItem): String? {
        val t = media.tune(f) ?: return null
        return t.artist?.let(artists::genre) ?: t.genre?.let(Genres::map)
    }

    val facts = object : Facts {
        // A genre with no folder yet leaves its songs for the person to place.
        override fun genre(item: FileItem) = genreOf(item)?.takeIf(::hasHome)
        override fun isMeme(item: FileItem) = media.picture(item)?.meme == MemeGuess.LIKELY && item.path !in store.notMemes
        override fun seconds(item: FileItem) = media.tune(item)?.seconds
    }

    fun plan(s: SourceDef): Plan {
        // WhatsApp only follows rules made for it, never the ones for any folder.
        val p = RuleEngine.plan(waiting(s), s.id, if (s.id == WHATSAPP) store.rules.filter { it.source == WHATSAPP } else store.rules, facts)
        // A file already in the right folder has nowhere to go.
        return p.copy(matches = p.matches.filter { File(it.item.folder) != dirFor(it.item, it.dest) })
    }

    // ---- changing things

    fun jobs(files: List<Pair<FileItem, String>>, copy: Boolean) = files.map { (f, dest) -> Sorter.Job(File(f.path), dirFor(f, dest), copy) }

    fun copies(s: SourceDef) = s.copy && Switch.WHATSAPP in store.switches
    fun copies(f: FileItem) = Switch.WHATSAPP in store.switches && isWhatsApp(f.path)

    /** Lets Gallery, music players and the rest see what changed. */
    fun announce(files: List<File>) {
        val paths = files.map { it.path }.filter { !it.contains("/.TidyTrash/") }.distinct()
        for (some in paths.chunked(500)) runCatching { MediaScannerConnection.scanFile(context, some.toTypedArray(), null, null) }
    }

    /** Sorts every folder the person has left to Tidy. Returns how many files moved. */
    fun auto(stop: () -> Boolean = { false }): Int {
        if (!access) return 0
        meet()
        var moved = 0
        for (s in sources.filter { it.id in store.auto && it.id in store.picked }) {
            if (stop()) break
            lock.withLock {
                val plan = plan(s)
                if (plan.matches.isNotEmpty()) {
                    val copy = copies(s); val n = plan.matches.size
                    val r = sorter.run("$n new ${if (n == 1) "file" else "files"} ${if (copy) "copied" else "moved"}", s.look.name, jobs(plan.matches.map { it.item to it.dest }, copy), auto = true, stop = stop)
                    announce(r.touched)
                    moved += r.done
                }
            }
        }
        return moved
    }

    enum class Learned { ALL, OFFLINE, LATER }

    /** Looks up artists the app hasn't met. When the services ask it to slow down, it waits and carries on, [rounds] times at most. */
    fun learn(songs: List<FileItem>, stop: () -> Boolean, rounds: Int = 1, each: (Int) -> Unit = {}): Learned {
        if (Switch.ONLINE !in store.switches) return Learned.ALL
        var new = songs.mapNotNull(media::tune).filter { t -> t.artist != null && t.genre?.let(Genres::map) == null && artists.shouldSearch(t.artist) }.groupBy { Artists.key(it.artist!!) }.values.toList()
        for (round in 1..rounds) {
            val later = ArrayList<List<Tune>>()
            for ((i, t) in new.withIndex()) {
                if (stop()) return Learned.LATER
                each(new.size - i + later.size)
                val a = t[0].artist!!
                val g = try { lookup.find(a, t.firstOrNull { it.title.isNotBlank() }?.title) } catch (_: GenreLookup.Busy) { later += t; continue } catch (_: IOException) { return Learned.OFFLINE } catch (_: JSONException) { null }
                artists.remember(a, g, if (g == null) Source.NOTHING else Source.ONLINE)
            }
            if (later.isEmpty()) return Learned.ALL
            new = later
            if (round < rounds) { each(new.size); if (!lookup.rest(stop)) return Learned.LATER }
        }
        return Learned.LATER
    }

    fun housekeeping(now: Long = System.currentTimeMillis()) = lock.withLock {
        if (access) trash.purge(now)
        // Old sorts drop out of History, but WhatsApp files copied then mustn't be copied again.
        val old = history.all().filter { now - it.id > 30 * History.DAY }.flatMap { it.entries }.filter { it.act == Act.COPY && !it.undone }.map { it.from } - copiedLog()
        if (old.isNotEmpty()) runCatching { copiedFile.parentFile?.mkdirs(); copiedFile.appendText(old.joinToString("\n", postfix = "\n")) }
        history.prune(now)
    }

    companion object {
        const val WHATSAPP = "whatsapp"
        @Volatile private var one: Engine? = null
        private fun make(c: Context): Engine { val drives = Drives(c); return Engine(c, cards = { drives.all().filter { it.removable }.map { File(it.path) } }) }

        fun get(c: Context): Engine = one ?: synchronized(this) { one ?: make(c.applicationContext).also { one = it } }
        fun isLarge(f: FileItem, now: Long) = f.size >= 100_000_000L && now - f.modified > 182L * History.DAY && !f.path.contains("/Android/")
    }
}
