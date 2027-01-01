package com.chimezie.tidy

import com.chimezie.tidy.ui.IconStyle
import com.chimezie.tidy.core.weigh
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.Watch
import com.chimezie.tidy.browse.Moving
import com.chimezie.tidy.core.Narrow
import com.chimezie.tidy.core.Inside
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chimezie.tidy.ui.SpotUi
import com.chimezie.tidy.ui.Picker
import com.chimezie.tidy.ui.DraftUi
import com.chimezie.tidy.ui.ChatUi
import com.chimezie.tidy.ui.By
import com.chimezie.tidy.data.customSource
import com.chimezie.tidy.core.isWhatsApp
import com.chimezie.tidy.core.Merge
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.core.trail
import com.chimezie.tidy.core.Duplicates
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Genres
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.MemeGuess
import com.chimezie.tidy.core.Names
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.RuleEngine
import com.chimezie.tidy.core.Session
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.Song
import com.chimezie.tidy.core.Sorter
import com.chimezie.tidy.core.Source
import com.chimezie.tidy.core.Special
import com.chimezie.tidy.core.Trashed
import com.chimezie.tidy.data.AutoSort
import com.chimezie.tidy.data.Backup
import com.chimezie.tidy.data.Calm
import com.chimezie.tidy.ui.EmptyUi
import com.chimezie.tidy.ui.TypeUi
import com.chimezie.tidy.data.Engine
import com.chimezie.tidy.data.Seen
import com.chimezie.tidy.data.genreLooks
import com.chimezie.tidy.data.memesLook
import com.chimezie.tidy.data.songsLook
import com.chimezie.tidy.ui.ArtistUi
import com.chimezie.tidy.ui.Do
import com.chimezie.tidy.ui.DupeUi
import com.chimezie.tidy.ui.GroupUi
import com.chimezie.tidy.ui.Look
import com.chimezie.tidy.ui.MemeUi
import com.chimezie.tidy.ui.Paper
import com.chimezie.tidy.ui.Place
import com.chimezie.tidy.ui.Screen
import com.chimezie.tidy.ui.Sheet
import com.chimezie.tidy.ui.SortUi
import com.chimezie.tidy.ui.SourceUi
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.TextSize
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.ui.Toast
import com.chimezie.tidy.ui.Ui
import com.chimezie.tidy.ui.When
import com.chimezie.tidy.ui.newName
import java.io.File
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Things only an Activity can do. */
/** More than anyone scrolls through. */
private const val MOST_HITS = 300
/** How long the screen gets to itself after the app comes back, in milliseconds. */
private const val CALM = 600L
/** A file newer than this may not have finished arriving, in milliseconds. */
private const val ARRIVING = 60_000L

sealed interface Ask {
    data object Access : Ask
    data object Notify : Ask
    data object Buzz : Ask
    data class Save(val name: String, val text: String) : Ask
    data object Load : Ask
    data class View(val path: String) : Ask
    data object Speak : Ask
    data class Share(val path: String) : Ask
    data class To(val place: Place) : Ask
}

class TidyModel(private val e: Engine, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis, private val showFor: Long = 1_300,
    /** For the long looks through pictures, songs and copies. */
    private val calm: CoroutineDispatcher = if (io === Dispatchers.IO) Calm else io,
) : ViewModel(), Do {
    private val state = MutableStateFlow(Ui(screen = if (!e.store.setUp) Screen.WELCOME else if (e.store.reopen) Screen.BROWSE else Screen.HOME))
    val ui: StateFlow<Ui> = state.asStateFlow()
    private val asks = MutableSharedFlow<Ask>(extraBufferCapacity = 8)
    val ask = asks.asSharedFlow()

    private val it get() = state.value
    private fun set(f: (Ui) -> Ui) = state.update(f)
    private fun ask(a: Ask) { asks.tryEmit(a) }
    private fun background(on: CoroutineDispatcher = io, block: suspend () -> Unit): Job = viewModelScope.launch(on) { try { block() } catch (x: CancellationException) { throw x } catch (x: Exception) { Log.w("Tidy", "background work failed", x); set { it.copy(busy = false) }; toast("Something changed while Tidy was looking. Try again.") } }

    // ---- what the current sort is made of
    private data class Work(val origin: Screen, val title: String, val source: String, val look: Look, val jobs: List<Pair<Sorter.Job, String>>, val keepId: String?, val done: String, val offer: Rule? = null, val from: List<String> = emptyList(), val after: (() -> Unit)? = null)
    private var work: Work? = null
    private var session: Long? = null
    @Volatile private var stop = false
    private var undo: (() -> Unit)? = null
    private var confirmed: (() -> Unit)? = null
    private var named: ((String) -> Unit)? = null
    private var chosen: ((String) -> Unit)? = null
    private var file: FileItem? = null
    private var artist: String? = null
    private var original: Rule? = null
    private var clashing: Set<Sorter.Job> = emptySet()
    private var inboxSession: Long? = null
    private data class Filed(val name: String, val ext: String, val dest: String)
    private val filed = ArrayList<Filed>()
    private val skipped = HashSet<String>()
    private var index: List<FileItem> = emptyList()
    private var scan: Job? = null; private var checking: Job? = null; private var deep: Job? = null; private var finding: Job? = null; private var toasting: Job? = null; private var counting: Job? = null; private var learning: Job? = null

    private fun basics() = set { u ->
        val s = e.store
        u.copy(
            root = e.root.path, theme = s.theme, accent = s.accent, header = s.header, folderStyle = IconStyle.of(s.folderStyle), fileStyle = IconStyle.of(s.fileStyle), darkGrey = s.darkGrey, textSize = s.textSize, showHidden = s.hidden, reopen = s.reopen, onClash = s.onClash, access = e.access, setup = s.setUp, rules = s.rules, whenAuto = s.whenAuto, switches = s.switches, tidyAll = Switch.TIDY in s.switches, folders = e.dests.map { it.look }, chats = chats(),
            sources = e.sources.map { d -> val old = u.sources.firstOrNull { it.id == d.id }; SourceUi(d.id, d.look, old?.count ?: 0, old?.sub ?: "Looking…", d.id in s.picked, d.id in s.auto, if (d.id.startsWith("x:")) trail(d.dirs[0].substringBeforeLast('/', "")) else "") },
            // The sessions come from disk the first time, which the look that follows takes care of.
            sessions = if (e.history.ready) e.history.all() else u.sessions, now = now(), genres = u.genres.ifEmpty { genreLooks.map { grp(it.name, emptyList()) } },
        )
    }

    /** Call when the app comes to the front. */
    fun resumed() { basics(); if (e.store.setUp && it.screen != Screen.SORTING) check() else if (it.screen == Screen.ACCESS && e.access) go(Screen.PICK) }

    // ---- looking

    /** What the phone held when it was last sorted through, and when that was. */
    @Volatile private var seen: Pair<Long, Long>? = null

    private fun files(n: Int, one: String = "file") = "%,d %s".format(n, if (n == 1) one else one + "s")

    /** Coming back to the app. Most times nothing has changed, and then everything already on show is left as it is. */
    private fun check() {
        if (!e.access) { basics(); return }
        // The first look is still going, and will see whatever is there.
        if (scan?.isActive == true) return
        checking?.cancel()
        checking = background(calm) {
            delay(CALM)
            val now = e.survey(Engine.RECENT); val (mark, at) = seen ?: return@background again()
            // A file that was still arriving then may be ready to sort now.
            if (now.mark != mark || now.files.any { it.modified > at - ARRIVING }) again()
            else if (deep?.isActive != true) { if (it.dupes == null) dig() else if (it.genreNote.isNotEmpty()) learn(now.files) }
        }
    }

    /** Looks at everything again, whatever was known before. Call after anything has been changed. */
    fun refresh() { e.forget(); again() }

    private fun again() {
        scan?.cancel()
        if (!e.access) { basics(); return }
        set { it.copy(busy = true) }
        scan = background {
            val at = System.currentTimeMillis()
            val all = e.survey(Engine.RECENT)
            e.meet(e.folders(all))
            val left = ArrayList<FileItem>()
            for (d in e.sources) {
                currentCoroutineContext().ensureActive()
                val on = d.id in e.store.picked
                val n: Int; val sub: String
                if (on) { val p = e.plan(d); n = p.matches.size; sub = if (n == 0) "All sorted" else "%,d to sort".format(n); if (d.inbox) left += p.unsorted }
                else { n = e.waiting(d).size; sub = files(n) }
                set { u -> u.copy(sources = u.sources.map { if (it.id == d.id) it.copy(count = n, sub = if (d.copy && on && n > 0) "%,d to copy".format(n) else sub) else it }) }
            }
            val inbox = left.filter { it.path !in skipped }.sortedByDescending { it.modified }
            set { it.copy(inbox = inbox, bins = bins(inbox), busy = false, trash = e.trash.list(), sessions = e.history.all(), now = now()) }
            seen = all.mark to at
        }
        dig()
    }

    /** The slow part: copies, songs, memes and the rest. */
    private fun dig() {
        deep?.cancel()
        deep = background(calm) { scan?.join(); look() }
    }

    /** The folders most likely to be wanted for the file on top: where others like it went, then what suits its type. */
    private fun bins(inbox: List<FileItem>): List<Look> {
        val f = inbox.firstOrNull() ?: return emptyList()
        val usual = when (f.kind) {
            Kind.PDF -> listOf("PDFs", "Receipts", "Work"); Kind.DOC -> listOf("Work", "/Documents", "Receipts"); Kind.IMAGE -> listOf("Images", "Memes", "Receipts")
            Kind.VIDEO -> listOf("Videos", "/DCIM", "Work"); Kind.MUSIC -> listOf("Music") + Genres.all.filter(e::hasHome); Kind.APP -> listOf("Apps", "/Download", "Work")
            else -> listOf("Work", "/Documents", "/Download")
        }
        val ruled = e.store.rules.filter { f.kind in it.kinds && it.source != Engine.WHATSAPP && it.special == Special.NONE }.map { it.dest }
        return (filed.filter { it.ext == f.ext }.map { it.dest }.reversed() + ruled + usual).distinct().filter { e.dirFor(f, it).path != f.folder }.take(3).map(e::look)
    }

    private val notSongs = listOf("ringtones", "notifications", "alarms", "recordings", "voice recorder", "call", "audiobooks", "podcasts", "whatsapp")

    private suspend fun look() {
        // This run's own job. The field may still hold the one it replaced.
        val job = currentCoroutineContext()[Job]
        fun off() = job?.isActive == false
        val all = e.survey(Engine.RECENT, ::off).files
        if (off()) return
        index = all
        if (it.screen == Screen.SEARCH) search(it.query)
        val t = now()
        set { it.copy(large = all.filter { f -> Engine.isLarge(f, t) }.sortedByDescending { f -> f.size }) }

        findEmpties()
        set { it.copy(untidy = all.count { f -> Names.tidy(f.name) != null && !isWhatsApp(f.path) }.takeIf { n -> n > 0 }) }

        songs(all)
        if (off()) return

        val same = Duplicates.identical(all, e.place, sums = e.sums, cancelled = ::off)
        val seen = ArrayList<Seen>()
        for (f in all) { if (off()) return; if (f.kind == Kind.IMAGE) e.media.picture(f)?.let(seen::add) }
        memes(seen)
        val near = Duplicates.similar(seen.map { it.picture }, same, ::off)
        val twins = Duplicates.songs(all.filter { it.kind == Kind.MUSIC }.mapNotNull(e.media::tune).filter { it.artist != null && it.seconds > 0 }.map { Song(it.item, it.artist!!, it.title, it.seconds, it.kbps) }, same)
        if (off()) return
        // WhatsApp needs its own copies, so they are never the ones offered up.
        fun safe(g: com.chimezie.tidy.core.Group) = g.versions.filterIndexed { i, _ -> i != (g.keep ?: -1) }.none { isWhatsApp(it.item.path) }
        val groups = (near + twins).filter { safe(it) || it.keep == null } + same.filter(::safe)
        set { u -> val old = u.dupes.orEmpty().associateBy { it.group }; u.copy(dupes = groups.map { old[it] ?: DupeUi(it, it.keep, Switch.TIDY in e.store.switches) }) }
        // Someone may have come to the page this fills in.
        learn(all)
    }

    private fun candidates(all: List<FileItem>): List<FileItem> {
        // Songs loose in Music itself still want sorting, even when one genre is kept there.
        val homes = Genres.all.filter(e::hasHome).map { e.dirOf(it).path }.toSet() - File(e.root, "Music").path
        return all.filter { f -> f.kind == Kind.MUSIC && f.folder !in homes && !isWhatsApp(f.path) && notSongs.none { f.folder.contains(it, true) } }.filter { f -> e.media.tune(f)?.seconds.let { it == null || it == 0 || it >= 60 } }
    }

    private fun songs(all: List<FileItem>) {
        val list = candidates(all)
        val by = list.groupBy(e::genreOf)
        val lost = by[null].orEmpty().groupBy { e.media.tune(it)?.artist }
        set { u ->
            val kept = u.artists.filter { it.genre != null && it.name !in lost.keys }
            u.copy(
                songs = list.size,
                genres = genreLooks.map { l -> val f = by[l.name].orEmpty().filter { x -> !e.hasHome(l.name) || x.folder != e.dirFor(x, l.name).path }; grp(l.name, f, "song").copy(on = u.genres.firstOrNull { it.look.name == l.name }?.on ?: true, open = u.genres.firstOrNull { it.look.name == l.name }?.open ?: false) }.sortedByDescending { it.count },
                artists = (lost.map { (a, f) -> ArtistUi(a, f.size, null, androidx.compose.ui.graphics.Color.Gray) }.sortedByDescending { it.songs } + kept),
            )
        }
    }

    /** A folder's whole path in words, from its place on disk. */
    private fun where(folder: String) = trail(e.rel(folder))
    private fun from(l: List<FileItem>): String { val d = l.groupingBy { it.folder }.eachCount().entries.sortedByDescending { it.value }; return when (d.size) { 0 -> ""; 1 -> where(d[0].key); 2 -> "${where(d[0].key)} and ${where(d[1].key)}"; else -> "${where(d[0].key)} and ${files(d.size - 1, "other folder")}" } }
    private fun grp(id: String, l: List<FileItem>, one: String = "file") = GroupUi(e.look(id), l, sub = files(l.size, one), from = from(l), to = trail(e.pathOf(id)), home = !e.isGenre(id) || e.hasHome(id), new = !e.dirOf(id).isDirectory)

    private fun learn(all: List<FileItem>) {
        if (learning?.isActive == true) return
        learning = background(calm) {
            val me = currentCoroutineContext()[Job]
            val done = e.learn(candidates(all), { me?.isActive == false }, rounds = 30) { left -> set { it.copy(genreNote = "Looking up ${files(left, "artist")}…") }; if (left % 5 == 0) songs(all) }
            set { it.copy(genreNote = when (done) { Engine.Learned.ALL -> ""; Engine.Learned.OFFLINE -> "Offline. Some artists will wait."; else -> "Some artists will be looked up later." }) }
            songs(all)
        }
    }

    private fun memes(seen: List<Seen>) {
        val home = e.dirOf("Memes").path; val no = e.store.notMemes
        val copied = e.history.all().flatMap { it.entries }.filter { it.act == com.chimezie.tidy.core.Act.COPY && !it.undone }.map { it.from }.toSet()
        // Pictures in WhatsApp stay out of this unless the person has set WhatsApp up, and then they are only ever copied.
        val chat = Engine.WHATSAPP in e.store.picked && Switch.WHATSAPP in e.store.switches
        val left = seen.filter { (chat || !isWhatsApp(it.picture.item.path)) && it.meme != MemeGuess.NO && it.picture.item.folder != home && it.picture.item.path !in no && it.picture.item.path !in copied }.sortedByDescending { it.picture.item.modified }
        fun ui(s: Seen, i: Int, on: Boolean) = MemeUi(s.picture.item, on, Paper.entries[Paper.MEME1.ordinal + i % 6])
        val likely = left.filter { it.meme == MemeGuess.LIKELY }.mapIndexed { i, s -> ui(s, i, true) }; val maybe = left.filter { it.meme == MemeGuess.MAYBE }.mapIndexed { i, s -> ui(s, i, false) }
        set { u ->
            val was = (u.memes + u.maybe).associate { it.item.path to it.on }
            u.copy(memes = likely.map { it.copy(on = was[it.item.path] ?: true) }, maybe = maybe.map { it.copy(on = was[it.item.path] ?: false) }, memeSummary = when { likely.isEmpty() && maybe.isEmpty() -> "None found"; maybe.isEmpty() -> files(likely.size, "picture"); else -> "${files(likely.size, "picture")}, ${"%,d".format(maybe.size)} to check" })
        }
    }

    // ---- getting around

    /** The top page that Settings, search and large files were opened from. */
    private var under = Screen.HOME
    /** Duplicates were opened from the cleaning page, so back leads there. */
    private var cleaning = false

    override fun go(s: Screen) {
        if (s in setOf(Screen.SETTINGS, Screen.SEARCH, Screen.LARGE) && it.screen in setOf(Screen.HOME, Screen.SORT, Screen.BROWSE, Screen.CLEAN)) under = it.screen
        if (s == Screen.DUPES) cleaning = it.screen == Screen.CLEAN
        when (s) {
            Screen.PREVIEW -> it.preview?.let { p -> openSource(p.id) }
            Screen.HISTORY -> set { it.copy(screen = s, sessions = e.history.all(), now = now()) }
            Screen.TYPES -> { set { it.copy(screen = s, sheet = null, typed = emptySet(), found = null) }; loadTypes() }
            Screen.EMPTY -> { set { it.copy(screen = s, sheet = null, spared = emptySet()) }; background { findEmpties() } }
            Screen.MERGE -> { set { it.copy(screen = s, marked = emptySet(), spots = null) }; loadSpots() }
            Screen.TRASH -> { set { it.copy(screen = s, sheet = null) }; background { val t = e.trash.list(); set { it.copy(trash = t, now = now()) } } }
            Screen.INBOX -> set { it.copy(screen = s, sheet = null, picked = emptySet()) }
            Screen.LARGE, Screen.SEARCH -> { set { it.copy(screen = s, picked = emptySet()) }; if (s == Screen.SEARCH) search(it.query) }
            else -> set { it.copy(screen = s, sheet = null) }
        }
    }

    override fun back() = when (it.screen) {
        Screen.INBOX -> if (it.picked.isNotEmpty()) set { it.copy(picked = emptySet()) } else go(Screen.SORT)
        Screen.ACCESS -> go(Screen.WELCOME)
        Screen.PICK -> go(if (e.store.setUp) Screen.SETTINGS else Screen.ACCESS)
        Screen.AUTO, Screen.TRASH, Screen.WHATSAPP -> go(Screen.SETTINGS)
        Screen.EDIT -> { val once = it.edit?.once == true && original == null && !fromRules; go(if (once) Screen.SORT else Screen.RULES) }
        Screen.FILES -> go(Screen.EDIT)
        Screen.FOUND -> set { it.copy(screen = Screen.TYPES, picked = emptySet()) }
        Screen.FOLDERS -> { chosen = null; set { it.copy(screen = it.picker?.back ?: Screen.SORT) } }
        Screen.SESSION -> go(Screen.HISTORY)
        Screen.CLEAN_APPS -> go(Screen.CLEAN)
        Screen.CLEAN_SETUP -> go(Screen.SETTINGS)
        Screen.DUPES -> go(if (cleaning) Screen.CLEAN else Screen.SORT)
        Screen.ARTISTS -> go(Screen.GENRES)
        Screen.SORTING -> stop()
        Screen.LOOK -> go(Screen.SETTINGS)
        Screen.SETTINGS, Screen.SEARCH, Screen.LARGE -> go(under)
        Screen.BROWSE, Screen.SORT, Screen.HISTORY, Screen.HOME -> go(Screen.HOME)
        else -> go(Screen.SORT)
    }

    override fun access() = ask(Ask.Access)
    override fun closeSheet() { confirmed = null; set { it.copy(sheet = null) } }

    private fun toast(text: String, back: (() -> Unit)? = null) {
        undo = back
        val t = Toast(text, back != null, System.nanoTime())
        set { it.copy(toast = t, sheet = null) }
        toasting?.cancel()
        toasting = viewModelScope.launch { delay(5_000); set { u -> if (u.toast?.id == t.id) u.copy(toast = null) else u } }
    }

    override fun undoToast() { val u = undo; undo = null; set { it.copy(toast = null) }; u?.invoke() }

    // ---- sorting a folder

    /** The rules of the source this folder belongs to, or of the folder itself. */
    override fun sortFolder(path: String) {
        val rel = e.rel(path)
        if (rel.isEmpty()) return toast("Open a folder to sort what’s in it")
        go(Screen.SORT)
        openSource(e.sourceAt(rel))
    }

    override fun tidyNames() {
        val found = index.filter { Names.tidy(it.name) != null && !isWhatsApp(it.path) }
        if (found.isEmpty()) return toast("Every name is already tidy")
        confirmed = {
            background {
                var done = 0
                e.lock.withLock {
                    var session: Long? = null
                    for (f in found) {
                        val file = File(f.path)
                        val to = File(file.parentFile, Names.tidy(f.name) ?: continue)
                        if (to.exists()) continue
                        val id = session ?: e.history.start("Names tidied", "files", false, now()).also { session = it }
                        if (e.sorter.rename(file, to.name, into = id) != null) { done++; e.announce(listOf(file, to)) }
                    }
                }
                set { it.copy(sessions = e.history.all()) }
                toast(if (done == 0) "Those names are already taken" else "${files(done, "name")} tidied")
                refresh()
            }
        }
        val eg = found.first().name
        set { it.copy(sheet = Sheet.Confirm("Tidy ${files(found.size, "name")}?", "For example, $eg becomes ${Names.tidy(eg)}. A name that is already taken is left alone.", "Tidy names")) }
    }

    override fun openSource(id: String) {
        val d = e.source(id) ?: return
        set { it.copy(opening = id) }
        background {
            val p = e.plan(d)
            delay(if (showFor > 0) 300 else 0)
            set { u -> u.copy(opening = null, screen = if (p.matches.isEmpty()) Screen.SORT else Screen.PREVIEW, preview = u.sources.firstOrNull { it.id == id }, copies = e.copies(d), groups = p.groups.map { (n, f) -> grp(n, f) }) }
            if (p.matches.isEmpty()) { toast("${d.look.name} is already sorted"); refresh() }
        }
    }

    override fun toggleGroup(name: String) = set { u -> if (u.screen == Screen.GENRES) u.copy(genres = u.genres.map { if (it.look.id == name) it.copy(on = !it.on) else it }) else u.copy(groups = u.groups.map { if (it.look.id == name) it.copy(on = !it.on) else it }) }
    override fun expand(name: String) {
        fun flip(l: List<GroupUi>) = l.map { it.copy(open = it.look.id == name && !it.open) }
        set { u -> if (u.screen == Screen.GENRES) u.copy(genres = flip(u.genres)) else u.copy(groups = flip(u.groups)) }
    }

    /** Changes where a group goes, now and from here on. */
    override fun retarget(id: String) {
        if (it.screen == Screen.GENRES) return pickGenreFolder(id)
        val g = it.groups.firstOrNull { it.look.id == id } ?: return; val source = it.preview?.id
        choose("${g.look.name} go to", like = g.files) { d ->
            if (d == id) return@choose
            val before = e.store.rules; val genres = e.store.genreFolders
            if (e.isGenre(id)) e.store.genreFolders += id to e.pathOf(d) else saveRules(before.map { if (it.dest == id && it.special != Special.GENRE && (it.source == null || it.source == source)) it.copy(dest = d) else it })
            val to = if (e.isGenre(id)) id else d
            set { u -> val rest = u.groups.filter { it.look.id != id && it.look.id != to }; val all = g.files + (if (to != id) u.groups.firstOrNull { it.look.id == to }?.files.orEmpty() else emptyList()); val go = all.filter { it.folder != e.dirFor(it, to).path }; u.copy(groups = (rest + grp(to, go).copy(on = true)).filter { it.count > 0 }.sortedByDescending { it.count }) }
            toast("${g.look.name} now go to ${trail(e.pathOf(d))}") { saveRules(before); e.store.genreFolders = genres; source?.let(::openSource) }
        }
    }

    override fun sort() {
        val u = it
        val w = when (u.screen) {
            Screen.PREVIEW -> u.preview?.let { s -> Work(u.screen, "${s.look.name} ${if (u.copies) "copied" else "sorted"}", s.look.name, s.look, u.groups.filter { it.on }.flatMap { g -> e.jobs(g.files.map { it to g.look.id }, u.copies).map { it to g.look.id } }, s.id, title(s.look)) }
            Screen.GENRES -> Work(u.screen, "Songs sorted", "Songs", songsLook, u.genres.filter { it.on && it.home }.flatMap { g -> e.jobs(g.files.map { it to g.look.id }, false).map { it to g.look.id } }, null, title(songsLook))
            Screen.MEMES -> {
                e.store.notMemes += u.memes.filter { !it.on }.map { it.item.path }
                Work(u.screen, "Memes sorted", "Memes", memesLook, (u.memes + u.maybe).filter { it.on }.map { m -> Sorter.Job(File(m.item.path), e.dirFor(m.item, "Memes"), e.copies(m.item)) to "Memes" }, null, title(memesLook))
            }
            else -> null
        } ?: return
        begin(w)
    }

    /** Asks about any names that are taken, then moves. */
    private fun begin(w: Work) {
        if (w.jobs.isEmpty()) return
        work = w
        background {
            val taken = Merge.clashes(w.jobs.map { it.first })
            clashing = taken.map { it.first }.toSet()
            if (taken.isEmpty()) return@background run(w.jobs)
            val dests = w.jobs.filter { it.first in clashing }.map { it.second }.distinct()
            set { it.copy(sheet = Sheet.Clash(taken.map { (j, n) -> j.name to n }, dests.singleOrNull()?.let { d -> e.look(d).name } ?: "any folder")) }
        }
    }

    override fun clash(keepBoth: Boolean) {
        val w = work ?: return
        set { it.copy(sheet = null) }
        background { run(if (keepBoth) w.jobs else w.jobs.filter { it.first !in clashing }) }
    }

    private fun title(l: Look) = "${l.name} ${if (l === songsLook || l === memesLook) "are" else "is"} sorted"

    private suspend fun run(jobs: List<Pair<Sorter.Job, String>>, resume: Boolean = false) {
        val w = work ?: return
        if (jobs.isEmpty()) { toast("Nothing left to move"); return }
        work = w.copy(jobs = if (resume) w.jobs else jobs)
        stop = false
        val base = if (resume) it.sort?.moved ?: 0 else 0
        val got = LinkedHashMap<String, Int>()
        if (resume) it.sort?.into?.forEach { got[it.look.id] = it.count } else { session = null; jobs.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }.forEach { got[it.key] = 0 } }
        val names = java.util.IdentityHashMap<Sorter.Job, String>().apply { jobs.forEach { put(it.first, it.second) } }
        fun into() = got.map { (n, k) -> GroupUi(e.look(n), emptyList(), count = k, open = k > 0, to = trail(e.pathOf(n))) }
        val copied = jobs.all { it.first.copy }
        set { it.copy(screen = Screen.SORTING, sheet = null, sort = SortUi(w.look, w.done, base + jobs.size, base, into(), copied, auto = w.keepId != null && w.keepId in e.store.auto, canKeep = w.keepId != null, offer = w.offer?.let { "${it.title} to ${e.look(it.dest).name}" })) }
        val began = System.currentTimeMillis(); var shown = 0L
        val r = withContext(io) {
            e.lock.withLock {
                e.sorter.run(w.title, w.source, jobs.map { it.first }, into = session, stop = { stop }) { n, j ->
                    got.merge(names[j] ?: "", 1, Int::plus)
                    val t = System.currentTimeMillis()
                    if (t - shown > 50) { shown = t; set { it.copy(sort = it.sort?.copy(moved = base + n, into = into())) } }
                    // A handful of files would be over before the eye could follow.
                    if (jobs.size < 40 && showFor > 0) Thread.sleep(showFor / jobs.size.coerceAtLeast(8))
                }
            }
        }
        session = r.session
        e.announce(r.touched)
        (showFor - (System.currentTimeMillis() - began)).let { if (it > 0) delay(it) }
        set { it.copy(sort = it.sort?.copy(moved = base + r.done, into = into(), full = r.end == Sorter.End.FULL, failed = r.failed.size), screen = if (r.end == Sorter.End.DONE) Screen.DONE else Screen.STOPPED) }
        if (r.end == Sorter.End.DONE) w.after?.invoke()
        if (r.end == Sorter.End.DONE && Switch.HAPTICS in e.store.switches) ask(Ask.Buzz)
        refresh()
    }

    override fun stop() { stop = true }
    override fun resume() { val w = work ?: return; background { run(w.jobs.filter { (j, _) -> j.from.exists() && !doneAlready(j) }, resume = true) } }
    private fun doneAlready(j: Sorter.Job) = session?.let(e.history::get)?.entries?.any { it.from == j.from.path && !it.undone } == true

    override fun undoSort() {
        val id = session ?: return go(Screen.SORT)
        val origin = work?.origin ?: Screen.SORT
        background {
            val r = e.lock.withLock { e.sorter.undo(id) }
            e.announce(r.touched)
            if (origin == Screen.PREVIEW) it.preview?.let { p -> openSource(p.id) } else set { it.copy(screen = Screen.SORT) }
            told(r, "Put back"); refresh()
        }
    }

    private fun told(r: Sorter.Result, done: String) = toast(if (r.failed.isEmpty()) "${files(r.done)} ${done.lowercase()}" else "${files(r.done)} ${done.lowercase()}. ${r.failed.size} couldn’t be found.")

    override fun keepSorted() { val id = work?.keepId ?: return; autoSource(id); set { it.copy(sort = it.sort?.copy(auto = id in e.store.auto)) } }

    // ---- unsorted

    override fun file(bin: Int) {
        val f = it.inbox.firstOrNull() ?: return
        if (bin >= it.bins.size) choose("Move it to", like = listOf(f)) { d -> fileTo(f, d) } else fileTo(f, it.bins[bin].id)
    }

    override fun alike() = set { it.copy(alike = !it.alike) }

    private fun fileTo(f: FileItem, dest: String) {
        val all = it.alike && f.ext.isNotEmpty()
        fileTo(if (all) it.inbox.filter { x -> x.ext == f.ext } else listOf(f), dest, if (all) f.ext else null)
    }

    /** Moves files out of Unsorted. With [always], files with that ending go there from now on too. */
    private fun fileTo(list: List<FileItem>, dest: String, always: String? = null) {
        val name = trail(e.pathOf(dest)); val go = list.filter { it.folder != e.dirFor(it, dest).path }
        if (go.isEmpty()) { toast(if (list.size == 1) "It’s already in $name" else "They’re already in $name"); return }
        background {
            val one = go.size == 1 && always == null
            val id = if (!one) e.history.start("${files(go.size)} moved", "Downloads", false, now()) else inboxSession ?: e.history.start("Unsorted filed", "Downloads", false, now()).also { inboxSession = it }
            val r = e.lock.withLock { e.sorter.run("", "", e.jobs(go.map { it to dest }, false), into = id) }
            e.announce(r.touched)
            if (r.done == 0) { toast(if (r.end == Sorter.End.FULL) "Not enough space to move that" else if (go.size == 1) "${go[0].name} is no longer there" else "Those files are no longer there"); drop(go.filter { !File(it.path).exists() }); return@background }
            go.forEach { filed += Filed(it.name, it.ext, dest) }
            lately(dest)
            drop(go.filter { !File(it.path).exists() })
            if (one) set { it.copy(filed = it.filed + 1) }
            val before = e.store.rules
            // Last, so it only takes what no other rule wants.
            if (always != null) saveRules(before + Rule("r${now()}", ".$always files", dest, exts = setOf(always)))
            val at = e.history.get(id)!!.entries.lastIndex
            toast(if (one) "Moved to $name" else "${files(r.done)} moved to $name") {
                background {
                    val b = e.lock.withLock { if (one) e.sorter.undo(id, at) else e.sorter.undo(id) }
                    if (always != null) saveRules(before)
                    if (one) set { it.copy(filed = (it.filed - 1).coerceAtLeast(0)) }
                    repeat(go.size) { filed.removeLastOrNull() }
                    e.announce(b.touched); told(b, "Put back"); refresh()
                }
            }
            val word = if (always != null) null else RuleEngine.sharedWord(filed.filter { it.dest == dest }.takeLast(if (one) 2 else go.size).map { it.name })?.takeIf { w -> it.rules.none { r -> r.words.any { it.equals(w, true) } } }
            if (word != null) set { it.copy(sheet = Sheet.Suggest(word, dest)) }
        }
    }

    /** Takes files off the page once they've gone. */
    private fun drop(gone: List<FileItem>) = set { u -> val g = gone.toSet(); val left = u.inbox.filter { it !in g }; u.copy(inbox = left, bins = bins(left), alike = false, picked = u.picked - gone.map { it.path }.toSet(), sessions = e.history.all()) }

    /** Everything goes to Trash with an Undo, so nothing needs asking first. */
    private fun remove(list: List<FileItem>) {
        if (list.isEmpty()) return
        background {
            val r = e.lock.withLock { e.sorter.trash(list.map { File(it.path) }, if (list.size == 1) "File deleted" else "${files(list.size)} deleted", placeName(list[0].folder)) }
            e.announce(r.touched)
            val gone = list.filter { !File(it.path).exists() }
            drop(gone)
            set { u -> u.copy(hits = u.hits - gone.toSet(), found = u.found?.minus(gone.toSet()), large = u.large?.minus(gone.toSet()), trash = e.trash.list(), groups = u.groups.map { g -> if (g.files.any { it in gone }) g.with(g.files - gone.toSet()) else g }.filter { it.count > 0 }) }
            if (it.screen == Screen.PREVIEW && it.groups.isEmpty()) go(Screen.SORT)
            toast(if (r.done == 0) "Those files are no longer there" else if (r.done == 1) "Moved to Trash" else "${files(r.done)} moved to Trash", if (r.done == 0) null else ({
                background { val b = e.lock.withLock { e.sorter.undo(r.session) }; e.announce(b.touched); told(b, "Put back"); if (it.screen == Screen.PREVIEW) it.preview?.let { p -> openSource(p.id) }; refresh() }
                Unit
            }))
            refresh()
        }
    }

    override fun inboxView() = set { it.copy(single = !it.single, picked = emptySet(), alike = false) }
    override fun tick(files: List<FileItem>, on: Boolean) = set { val p = files.map { f -> f.path }.toSet(); it.copy(picked = if (on) it.picked + p else it.picked - p) }
    private fun ticked() = it.inbox.filter { f -> f.path in it.picked }
    override fun moveTicked() { val l = ticked(); if (l.isNotEmpty()) choose(if (l.size == 1) "Move it to" else "Move ${files(l.size)} to", like = l) { d -> fileTo(l, d) } }
    override fun deleteTicked() = remove(ticked())
    override fun deleteTop() = remove(it.inbox.take(1))
    override fun peekDelete() {
        val f = it.peek ?: return
        set { it.copy(peek = null, sheet = null) }
        if (isWhatsApp(f.path)) { file = f; trashFile() } else remove(listOf(f))
    }

    override fun skip() { val f = it.inbox.firstOrNull() ?: return; skipped += f.path; set { val l = it.inbox - f; it.copy(inbox = l, bins = bins(l), alike = false) } }

    override fun undoInbox() {
        val id = inboxSession ?: return
        background { val r = e.lock.withLock { e.sorter.undo(id) }; e.announce(r.touched); inboxSession = null; filed.clear(); set { it.copy(filed = 0) }; told(r, "Put back"); refresh() }
    }

    override fun acceptSuggestion() {
        val s = it.sheet as? Sheet.Suggest ?: return
        saveRules(listOf(Rule("r${now()}", "Files named “${s.word}”", s.dest, words = listOf(s.word))) + e.store.rules)
        set { it.copy(sheet = null) }; toast("Rule added"); refresh()
    }

    // ---- rules

    private fun saveRules(r: List<Rule>) {
        e.store.rules = r
        // WhatsApp is looked at only while a rule made for it is on.
        val chat = r.any { it.source == Engine.WHATSAPP && it.enabled }
        if (chat != Engine.WHATSAPP in e.store.picked) e.store.picked = if (chat) e.store.picked + Engine.WHATSAPP else e.store.picked - Engine.WHATSAPP
        set { it.copy(rules = r) }; basics()
    }

    private var fromRules = false
    private fun sourceLook(id: String): Look = (e.source(id) ?: customSource(id.removePrefix("x:"))).look.copy(id = id, path = if (id.startsWith("x:")) id.drop(2) else "")

    override fun editRule(i: Int?) {
        val r = i?.let { n -> it.rules.getOrNull(n) }
        original = r; fromRules = true
        val d = if (r == null) DraftUi(kinds = setOf(Kind.PDF), from = sourceLook("downloads")) else DraftUi(
            index = i, by = when { r.exts.isNotEmpty() -> By.EXT; r.words.isNotEmpty() -> By.NAME; r.kinds.isNotEmpty() -> By.KIND; else -> By.ALL },
            kinds = r.kinds, exts = r.exts, word = r.words.joinToString(", "), fixed = if (r.special != Special.NONE || r.minSeconds > 0 || r.source == Engine.WHATSAPP || r.words.size > 1) r.title else null,
            from = r.source?.let(::sourceLook), to = if (r.special == Special.GENRE) null else e.look(r.dest), toGenre = r.special == Special.GENRE,
        )
        set { it.copy(edit = d, screen = Screen.EDIT, sheet = null) }
        count()
    }

    override fun moveFiles() { original = null; fromRules = false; set { it.copy(edit = DraftUi(once = true, by = By.ALL), screen = Screen.EDIT, sheet = null) } }

    override fun moveFrom(id: String) { moveFiles(); edit { it.copy(from = sourceLook(id)) } }

    private fun edit(f: (DraftUi) -> DraftUi) { set { u -> u.copy(edit = u.edit?.let(f)) }; count() }

    /** The rule this draft describes. */
    private fun rule(d: DraftUi): Rule {
        val o = original
        val dest = if (d.toGenre) o?.dest ?: "Music" else d.to?.id ?: ""
        if (d.fixed != null && o != null) return o.copy(dest = dest, source = d.from?.id)
        val words = if (d.by == By.NAME) d.word.split(",").map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
        val title = when (d.by) {
            By.ALL, By.FILES -> "Everything in ${d.from?.name.orEmpty()}"
            By.KIND -> when (val k = d.kinds.firstOrNull()) { Kind.IMAGE -> "Photos and pictures"; Kind.APP -> "App installers"; null -> ""; else -> k.label }
            By.EXT -> d.exts.sorted().joinToString(", ") { ".$it" } + " files"
            By.NAME -> "Files named “${words.joinToString("” or “")}”"
        }
        return Rule(o?.id ?: "r${now()}", title, dest, if (d.by == By.KIND) d.kinds else emptySet(), words, d.from?.id, enabled = o?.enabled ?: true, exts = if (d.by == By.EXT) d.exts else emptySet())
    }

    private fun dirs(id: String) = e.source(id)?.dirs ?: listOf(id.removePrefix("x:"))

    /** Finds what the draft would take, so the person sees real files before deciding. */
    private fun count() {
        counting?.cancel()
        counting = background {
            val d = it.edit ?: return@background
            if (d.by == By.FILES) { set { u -> u.copy(edit = u.edit?.copy(matches = d.files.filter { f -> d.to == null || f.folder != e.dirFor(f, d.to.id).path })) }; return@background }
            val from = d.from
            val near = if (from != null) dirs(from.id).flatMap { e.inside(it) } else emptyList()
            val pool: List<Pair<FileItem, String>> = when {
                d.once && from == null -> emptyList()
                d.once -> (if (d.deep) dirs(from!!.id).flatMap { e.inside(it, true) } else near).map { it to from!!.id }
                from?.id == Engine.WHATSAPP -> e.waiting(e.source(from.id)!!).map { it to from.id }
                from != null -> near.map { it to from.id }
                else -> e.sources.filter { it.id in e.store.picked && it.id != Engine.WHATSAPP }.flatMap { s -> e.waiting(s).map { it to s.id } }
            }
            val deeper = if (d.once && from != null) dirs(from.id).sumOf { e.inside(it, true).size } - near.size else 0
            val target = d.to?.let { e.dirOf(it.id).path }
            val r = listOf(rule(d).copy(enabled = true))
            val hits = if (!d.narrowed) emptyList() else pool.filter { (f, s) -> f.folder != target && !(d.once && target != null && f.path.startsWith("$target/")) && RuleEngine.match(f, s, r, e.facts) != null }.map { it.first }.sortedByDescending { it.modified }
            val ends = pool.filter { it.first.ext.isNotEmpty() }.groupingBy { it.first.ext }.eachCount().toList().sortedByDescending { it.second }.take(12)
            fun DraftUi.asked() = copy(matches = null, endings = emptyList(), inside = 0, keep = false)
            set { u -> if (u.edit?.asked() != d.asked()) u else u.copy(edit = u.edit.copy(matches = hits, endings = ends, inside = deeper)) }
        }
    }

    override fun ruleBy(b: By) {
        if (b != By.FILES) return edit { it.copy(by = b, exts = if (b == By.EXT) it.exts else emptySet(), kinds = if (b == By.KIND && it.kinds.isEmpty()) setOf(Kind.PDF) else it.kinds) }
        val from = it.edit?.from?.let { dirs(it.id).firstOrNull { p -> e.at(p).isDirectory } }
        set { u -> u.copy(screen = Screen.FILES, opened = emptyMap(), start = from, query = "", narrow = Narrow(), hits = emptyList(), picked = u.edit?.files.orEmpty().map { it.path }.toSet()) }
        from?.let(::open); loadSpots()
    }

    override fun open(path: String) { background { val l = e.inside(path).sortedByDescending { it.modified }; set { it.copy(opened = it.opened + (path to l)) } } }
    override fun tickFolder(path: String, on: Boolean) { background { val l = e.inside(path, true).map { it.path }.toSet(); set { it.copy(picked = if (on) it.picked + l else it.picked - l) } } }
    override fun ruleKind(k: Kind) = edit { it.copy(kinds = setOf(k)) }
    override fun ruleExt(x: String?) {
        if (x != null) return edit { it.copy(exts = if (x in it.exts) it.exts - x else it.exts + x) }
        named = { t -> val n = t.trim().trimStart('*', '.').lowercase(); if (n.isEmpty() || n.any { !it.isLetterOrDigit() }) toast("Type an ending such as pdf or docx") else edit { it.copy(exts = it.exts + n) } }
        set { it.copy(sheet = Sheet.Name("File ending", "Add", "")) }
    }
    override fun ruleWord(w: String) = edit { it.copy(word = w.take(60)) }
    override fun ruleDeep() = edit { it.copy(deep = !it.deep) }
    override fun ruleKeep() = set { u -> u.copy(edit = u.edit?.copy(keep = !u.edit.keep)) }
    override fun ruleTo() = choose("Move them to") { n -> edit { it.copy(to = e.look(n), toGenre = false) } }
    override fun ruleFrom() = choose("Look in", from = true, any = it.edit?.once == false) { n -> edit { it.copy(from = if (n.isEmpty()) null else sourceLook(n), files = emptyList(), by = if (it.by == By.FILES || (n.isEmpty() && it.by == By.ALL)) By.KIND else it.by, kinds = it.kinds.ifEmpty { setOf(Kind.PDF) }, deep = false) } }

    override fun useFiles() {
        val list = it.picked.map(::File).filter { it.isFile }.map(FileItem::of).sortedByDescending { it.modified }; if (list.isEmpty()) return
        edit { it.copy(files = list, by = if (it.once) By.FILES else it.by) }
        val ends = list.map { it.ext }.filter { it.isNotEmpty() }.distinct()
        val sheet = if (it.edit?.once == true) null else Sheet.Like(list.size, if (ends.size in 1..3) ends.joinToString(", ") { ".$it" } else "", RuleEngine.sharedWord(list.map { it.name }))
        set { it.copy(screen = Screen.EDIT, sheet = sheet) }
    }

    /** What a rule should learn from the files that were picked. */
    override fun likeThese(b: By) {
        val s = it.sheet as? Sheet.Like ?: return
        set { it.copy(sheet = null) }
        edit { d -> when (b) { By.EXT -> d.copy(by = b, exts = d.files.map { it.ext }.filter { it.isNotEmpty() }.toSet()); By.NAME -> d.copy(by = b, word = s.word.orEmpty()); else -> d.copy(by = By.FILES, once = true) } }
    }

    override fun saveRule() {
        val d = it.edit ?: return
        if (!d.ready) return
        if (d.once) return moveNow(d)
        keepRule(d); go(Screen.RULES); toast(if (d.index == null) "Rule added" else "Rule saved"); refresh()
    }

    private fun keepRule(d: DraftUi) {
        val r = rule(d).let { if (original != null && same(it, original!!)) it.copy(title = original!!.title) else it }
        watch(listOfNotNull(d.from?.id))
        val all = e.store.rules
        saveRules(if (d.index == null) listOf(r) + all else all.map { if (it.id == r.id) r else it })
    }
    private fun same(a: Rule, b: Rule) = a.kinds == b.kinds && a.words == b.words && a.exts == b.exts && (!a.everything || a.source == b.source)

    private fun moveNow(d: DraftUi) {
        val to = d.to ?: return; val list = d.matches.orEmpty(); val target = e.dirOf(to.id)
        val bases = d.from?.let { f -> dirs(f.id).map { e.at(it) } }.orEmpty()
        val jobs = list.map { f -> val at = File(f.path); val base = if (d.deep) bases.firstOrNull { f.path.startsWith(it.path + "/") } else null; Sorter.Job(at, if (base != null) Merge.place(at, base, target) else target, e.copies(f)) to to.id }
        if (d.keep && d.by != By.FILES) keepRule(d)
        begin(Work(Screen.SORT, "Files moved", to.id, to, jobs, null, there(list.size, to), if (d.keep && d.by != By.FILES) null else if (d.by == By.FILES) offer(list, to.id) else rule(d), if (d.by == By.FILES) list.map { it.folder }.distinct() else emptyList()))
    }

    private fun there(n: Int, to: Look) = if (n == 1) "It’s in ${to.name}" else "They’re in ${to.name}"

    /** The rule that would do this move again: the same endings, from the same folder when there was only one. */
    private fun offer(list: List<FileItem>, to: String): Rule? {
        val ends = list.map { it.ext }.toSet(); if (ends.isEmpty() || ends.size > 6 || "" in ends) return null
        val from = list.map { it.folder }.distinct().map { e.sourceAt(e.rel(it)) }.distinct()
        return Rule("r${now()}", ends.sorted().joinToString(", ") { ".$it" } + " files", to, source = from.singleOrNull(), exts = ends)
    }

    /** Folders a rule should watch have to be among the ones Tidy looks in. */
    private fun watch(ids: List<String>) {
        for (id in ids.filter { it != Engine.WHATSAPP && it != "x:" }) { if (e.source(id) == null) e.store.customSources += id.removePrefix("x:"); e.store.picked += id }
    }

    /** Keeps the move just made as a rule, or takes that back. */
    override fun saveOffer() {
        val w = work ?: return; val r = w.offer ?: return; val on = it.sort?.offered != true
        if (on) {
            val homes = (e.dests.map { it.path } + Genres.all.filter(e::hasHome).map(e::genrePath)).toSet()
            val from = w.from.map { e.rel(it) }.filter { it.isNotEmpty() && it !in homes }
            watch(listOfNotNull(r.source) + if (r.source == null) from.take(12).map(e::sourceAt) else emptyList())
            saveRules(listOf(r) + e.store.rules.filter { it.id != r.id })
        } else saveRules(e.store.rules.filter { it.id != r.id })
        set { it.copy(sort = it.sort?.copy(offered = on)) }; refresh()
    }

    // ---- every file of a type

    private fun loadTypes() { background {
        index = e.everything()
        val by = index.filter { it.ext.isNotEmpty() && it.ext.length <= 8 && !isWhatsApp(it.path) }.groupBy { it.ext }
        val l = by.map { (x, f) -> TypeUi(x, Kind.of("a.$x"), f.size, f.sumOf { it.size }, f.map { it.folder }.distinct().size) }.sortedByDescending { it.files }
        set { it.copy(types = l, typed = it.typed.filter { x -> x in by }.toSet()) }
    } }
    override fun pickType(ext: String) = set { it.copy(typed = if (ext in it.typed) it.typed - ext else it.typed + ext) }

    /** Everything is ticked except what's already in a folder Tidy sorts into. */
    override fun showTypes() {
        val want = it.typed; if (want.isEmpty()) return
        val homes = (e.dests.map { it.path } + Genres.all.map(e::genrePath) + e.store.rules.map { e.pathOf(it.dest) }).map { e.at(it).path }.filter { it != File(e.root, "Music").path }.toSet()
        val l = index.filter { it.ext in want && !isWhatsApp(it.path) }.sortedByDescending { it.modified }
        set { it.copy(screen = Screen.FOUND, found = l, filedIn = homes, picked = l.filter { it.folder !in homes }.map { it.path }.toSet()) }
    }
    private fun chosenFound() = it.found.orEmpty().filter { f -> f.path in it.picked }
    override fun moveFound() {
        val l = chosenFound(); if (l.isEmpty()) return
        choose("Move ${files(l.size)} to", like = l) { d ->
            val go = l.filter { it.folder != e.dirFor(it, d).path }; val to = e.look(d)
            if (go.isEmpty()) toast("They’re already in ${to.name}") else begin(Work(Screen.SORT, "Files moved", d, to, e.jobs(go.map { it to d }, false).map { it to d }, null, there(go.size, to), offer(go, d), go.map { it.folder }.distinct()))
        }
    }
    override fun deleteFound() = remove(chosenFound())

    // ---- empty folders

    private fun findEmpties() {
        val l = e.empties().map { d -> val p = e.rel(d.path); EmptyUi(p, e.look("/$p"), d.walkTopDown().count { it.isDirectory } - 1) }
        set { it.copy(empties = l, spared = it.spared.filter { p -> l.any { it.path == p } }.toSet()) }
    }
    override fun spare(path: String?) = set { it.copy(spared = if (path == null) (if (it.spared.isEmpty()) it.empties.orEmpty().map { it.path }.toSet() else emptySet()) else if (path in it.spared) it.spared - path else it.spared + path) }
    override fun clearEmpties() {
        val l = it.empties.orEmpty().filter { x -> x.path !in it.spared }; if (l.isEmpty()) return
        confirmed = { background {
            val gone = l.flatMap { Merge.clear(e.at(it.path)) }
            findEmpties()
            set { it.copy(screen = Screen.SORT) }
            toast("${files(gone.size, "folder")} removed") { background { gone.forEach { File(it).mkdirs() }; findEmpties(); toast("Folders put back") } }
        } }
        set { it.copy(sheet = Sheet.Confirm("Remove ${files(l.sumOf { it.inside + 1 }, "folder")}?", "They have nothing in them. An app that needs one will make it again.", "Remove")) }
    }

    // ---- taking rules elsewhere

    override fun exportRules() = ask(Ask.Save("Tidy rules.json", Backup.write(e.store)))
    override fun importRules() = ask(Ask.Load)
    /** The answers to [Ask.Save] and [Ask.Load]. */
    fun saved(ok: Boolean) = toast(if (ok) "${files(e.store.rules.size, "rule")} exported" else "That couldn’t be saved there")
    fun loaded(text: String?) {
        val b = text?.let(Backup::read) ?: return toast("That isn’t a Tidy rules file")
        fun Rule.what() = copy(id = "", title = "", enabled = true)
        val have = e.store.rules.map { it.what() }.toSet(); val new = b.rules.filter { it.what() !in have }
        if (new.isEmpty()) return toast("You already have these rules")
        confirmed = {
            val before = e.store.rules; val ids = before.map { it.id }.toSet()
            e.store.customDests = (e.store.customDests + b.dests).distinct(); e.store.genreFolders = b.genres + e.store.genreFolders
            watch(new.mapNotNull { it.source }.filter { s -> s.startsWith("x:") || e.source(s) != null }.distinct())
            saveRules(before + new.mapIndexed { i, r -> if (r.id in ids) r.copy(id = "r${now()}-$i") else r })
            toast("${files(new.size, "rule")} added") { saveRules(before); refresh() }; refresh()
        }
        set { it.copy(sheet = Sheet.Confirm("Add ${files(new.size, "rule")}?", "They go below the rules you already have, so yours still come first.", "Add rules")) }
    }

    override fun deleteRule() { val d = original ?: return; val old = e.store.rules; saveRules(old.filter { it.id != d.id }); go(Screen.RULES); toast("Rule deleted") { saveRules(old); refresh() }; refresh() }
    override fun raiseRule() { val d = original ?: return; val l = e.store.rules.toMutableList(); val i = l.indexOfFirst { it.id == d.id }; if (i > 0) { l.add(i - 1, l.removeAt(i)); saveRules(l) }; go(Screen.RULES); refresh() }
    override fun toggleRule(i: Int) { val r = e.store.rules; saveRules(r.mapIndexed { n, x -> if (n == i) x.copy(enabled = !x.enabled) else x }); refresh() }

    // ---- choosing folders

    /** Opens the folder list and comes back with the one chosen: a destination's id, or a source's when [from]. */
    private fun choose(title: String, from: Boolean = false, any: Boolean = false, like: List<FileItem> = emptyList(), offer: List<Look> = emptyList(), then: (String) -> Unit) {
        val base = when (like.map { it.kind }.distinct().singleOrNull()) { Kind.MUSIC -> "Music"; Kind.VIDEO -> "Movies"; Kind.IMAGE -> "Pictures"; else -> "Documents" }
        extra = offer.filter { !e.dirOf(it.id).isDirectory }
        chosen = then
        set { it.copy(screen = Screen.FOLDERS, sheet = null, opened = emptyMap(), start = null, near = if (from) emptyList() else near(like), picker = Picker(title, from, any, if (it.screen == Screen.FOLDERS) it.picker?.back ?: Screen.SORT else it.screen, base)) }
        loadSpots()
    }
    private var extra: List<Look> = emptyList()
    private fun loadSpots() { background { val l = e.folders(); e.meet(l); set { it.copy(spots = l, fresh = extra + e.dests.filter { d -> !e.at(d.path).isDirectory }.map { d -> e.look(d.look.id) }) } } }

    /** Folders used lately, then ones that suit the files. */
    private fun near(like: List<FileItem>): List<Look> = (e.store.recent + bins(like).map { it.id } + listOf("Work", "Images", "Music", "PDFs")).distinctBy { e.pathOf(it) }.filter { d -> like.isEmpty() || like.any { it.folder != e.dirFor(it, d).path } }.take(6).map(e::look)
    private fun lately(dest: String) { e.store.recent = (listOf(dest) + e.store.recent).distinct() }

    private fun picked(id: String) {
        val f = chosen ?: return; chosen = null
        if (it.picker?.from == false && id.isNotEmpty()) lately(id)
        set { it.copy(screen = it.picker?.back ?: Screen.SORT, sheet = null) }; f(id)
    }
    override fun chooseFolder(name: String) = picked(if (name.startsWith("/")) e.destAt(name.drop(1)) else name)
    override fun chooseSource(id: String?) = picked(when { id == null -> ""; id.startsWith("/") -> e.sourceAt(id.drop(1)); else -> id })

    // ---- merging folders

    override fun mark(id: String) = set { it.copy(marked = if (id in it.marked) it.marked - id else it.marked + id) }
    private fun marked() = it.spots.orEmpty().filter { s -> s.look.id in it.marked }

    override fun merge() {
        val l = marked(); if (l.size < 2) return
        mergeTo(l, l.maxBy { it.all }.path)
    }
    private fun mergeTo(l: List<SpotUi>, into: String) { background { val n = Merge.jobs(l.map { e.at(it.path) }, e.at(into)).size; set { it.copy(sheet = Sheet.MergeInto(l, "/$into", n)) } } }
    override fun mergeInto(id: String?) {
        val s = it.sheet as? Sheet.MergeInto ?: return
        if (id != null) mergeTo(s.folders, id.drop(1)) else choose("Merge into") { mergeTo(s.folders, e.pathOf(it)) }
    }

    override fun mergeNow() {
        val s = it.sheet as? Sheet.MergeInto ?: return
        val from = s.folders.map { e.at(it.path) }; val into = e.at(s.into.drop(1)); val id = e.destAt(s.into.drop(1)); val keep = e.fixed
        val jobs = Merge.jobs(from, into).map { it to id }
        if (jobs.isEmpty()) { Merge.clean(from, into, keep); toast("Folders merged"); go(Screen.SORT); return }
        set { it.copy(sheet = null) }
        begin(Work(Screen.SORT, "Folders merged", id, e.look(id), jobs, null, "Folders are merged") { Merge.clean(from, into, keep) })
    }

    // ---- WhatsApp, set up by hand

    private val chatKinds = mapOf(Kind.IMAGE to "/Pictures/WhatsApp copies", Kind.VIDEO to "/Movies/WhatsApp copies", Kind.DOC to "/Documents/WhatsApp copies", Kind.MUSIC to "/Music/WhatsApp copies")
    private fun chats() = chatKinds.map { (k, to) -> val r = e.store.rules.firstOrNull { it.id == "wa-$k" }; ChatUi(k, r?.enabled == true, e.look(r?.dest ?: to)) }
    private fun chatRule(k: Kind, f: (Rule) -> Rule) {
        val all = e.store.rules; val id = "wa-$k"
        val r = all.firstOrNull { it.id == id } ?: Rule(id, "WhatsApp ${if (k == Kind.MUSIC) "audio" else k.label.lowercase()}", chatKinds.getValue(k), if (k == Kind.DOC) setOf(Kind.DOC, Kind.PDF) else setOf(k), source = Engine.WHATSAPP, enabled = false)
        saveRules(if (all.any { it.id == id }) all.map { if (it.id == id) f(r) else it } else all + f(r)); refresh()
    }
    override fun chat(k: Kind) = chatRule(k) { it.copy(enabled = !it.enabled) }
    override fun chatFolder(k: Kind) = choose("Copy ${if (k == Kind.MUSIC) "audio" else k.label.lowercase()} to") { d -> chatRule(k) { it.copy(dest = d, enabled = true) } }

    // ---- looking inside a file

    override fun peek(f: FileItem?) = set { it.copy(peek = f) }

    override fun peekOpen() { it.peek?.let { ask(Ask.View(it.path)) } }

    override fun peekMove() {
        val f = it.peek ?: return
        set { it.copy(peek = null, sheet = null) }
        when (it.screen) {
            Screen.INBOX -> choose("Move it to", like = listOf(f)) { d -> fileTo(listOf(f), d) }
            // Nothing has moved yet, so this only changes where it will go.
            Screen.PREVIEW -> choose("Move it to", like = listOf(f)) { d -> set { u ->
                val rest = u.groups.map { g -> if (f in g.files) g.with(g.files - f) else g }.filter { it.files.isNotEmpty() }
                u.copy(groups = if (e.dirFor(f, d).path == f.folder) rest else if (rest.any { it.look.id == d }) rest.map { if (it.look.id == d) it.with(listOf(f) + it.files) else it } else rest + grp(d, listOf(f)))
            } }
            else -> { file = f; move() }
        }
    }
    private fun GroupUi.with(l: List<FileItem>) = grp(look.id, l).copy(on = on, open = open)

    // ---- history

    override fun openSession(s: Session) = set { it.copy(session = s, screen = Screen.SESSION) }
    private fun sessions(id: Long) = set { it.copy(sessions = e.history.all(), session = e.history.get(id) ?: it.session, now = now()) }
    override fun undoSession(s: Session) { background { val r = e.lock.withLock { if (s.undone) e.sorter.redo(s.id) else e.sorter.undo(s.id) }; e.announce(r.touched); sessions(s.id); told(r, if (s.undone) "Moved again" else "Put back"); refresh() } }
    override fun undoEntry(i: Int) { val s = it.session ?: return; background { val r = e.lock.withLock { if (s.entries[i].undone) e.sorter.redo(s.id, i) else e.sorter.undo(s.id, i) }; e.announce(r.touched); sessions(s.id); if (r.done == 0) toast("${s.entries[i].name} couldn’t be found"); refresh() } }

    // ---- songs and memes

    override fun pickGenreFolder(genre: String) {
        choose("$genre goes to", like = index.filter { it.kind == Kind.MUSIC }.take(1), offer = listOf(genreLooks.first { it.name == genre }.copy(id = "/Music/$genre", path = "Music/$genre"))) { n -> e.store.genreFolders += genre to e.pathOf(n); set { u -> u.copy(genres = u.genres.map { g -> if (g.look.name == genre) grp(genre, g.files, "song").copy(on = true, open = g.open) else g }) }; background { songs(index) } }
    }

    override fun chooseArtist(a: ArtistUi) { artist = a.name; set { it.copy(sheet = Sheet.Genre(a.name)) } }

    override fun setGenre(genre: String) {
        val a = artist
        set { u -> u.copy(sheet = null, artists = u.artists.map { if (it.name == a) it.copy(genre = genre, color = e.look(genre).color) else it }) }
        if (a == null) { toast("Songs with no artist can’t be remembered. Move them by hand."); set { u -> u.copy(artists = u.artists.map { if (it.name == null) it.copy(genre = null) else it }) }; return }
        background { e.artists.remember(a, genre, Source.YOU); songs(index) }
    }

    override fun memeTab(maybe: Boolean) = set { it.copy(maybeTab = maybe) }
    override fun toggleMeme(m: MemeUi) {
        fun flip(l: List<MemeUi>) = l.map { if (it.item.path == m.item.path) it.copy(on = !it.on) else it }
        set { u -> u.copy(memes = flip(u.memes), maybe = flip(u.maybe)) }
    }

    // ---- search and one file

    override fun search(q: String) {
        val n = it.narrow
        val words = q.lowercase().split(" ").filter { w -> w.isNotEmpty() }
        val any = words.isNotEmpty() || n.any
        set { it.copy(query = q, searches = e.store.searches, finding = any, hits = if (any) it.hits else emptyList()) }
        finding?.cancel()
        if (!any) return
        finding = background {
            if (index.isEmpty() && e.access) index = e.everything()
            val time = now()
            val pool = index.filter { f -> n.holds(f, time) }.sortedByDescending { it.modified }
            val named = pool.filter { f -> val name = f.name.lowercase(); words.all { it in name } }.take(MOST_HITS)
            fun show(l: List<FileItem>, done: Boolean) = set { u -> if (u.query == q && u.narrow == n) u.copy(hits = l, finding = !done) else u }
            val deeper = n.inside && words.isNotEmpty()
            show(named, !deeper)
            if (!deeper) return@background
            // Names show at once; files whose words match are added as they are read.
            val out = ArrayList(named); val have = named.mapTo(HashSet()) { it.path }; var told = 0L
            for (f in pool) {
                if (!currentCoroutineContext().isActive || out.size >= MOST_HITS) break
                if (f.path !in have && Inside.has(f, words)) out += f
                if (System.nanoTime() - told > 300_000_000L) { told = System.nanoTime(); show(out.toList(), false) }
            }
            show(out.toList(), true)
        }
    }

    override fun narrow(n: Narrow) { set { it.copy(narrow = n) }; search(it.query) }
    override fun searchFor(q: String) { set { it.copy(asked = it.asked + 1) }; search(q); keepSearch() }

    override fun keepSearch() {
        val q = it.query.trim().ifEmpty { return }
        e.store.searches = listOf(q) + e.store.searches.filter { old -> !old.equals(q, true) }
        set { it.copy(searches = e.store.searches) }
    }

    override fun forgetSearch(q: String) { e.store.searches -= q; set { it.copy(searches = e.store.searches) } }
    override fun forgetSearches() { e.store.searches = emptyList(); set { it.copy(searches = emptyList()) } }
    override fun speak() { ask(Ask.Speak) }

    override fun openFile(f: FileItem) { if (it.screen == Screen.SEARCH) keepSearch(); file = f; set { it.copy(sheet = Sheet.File(f, "${Sizes.text(f.size)}, in ${where(f.folder)}")) } }
    override fun view() { file?.let { ask(Ask.View(it.path)) }; closeSheet() }
    override fun share() { file?.let { ask(Ask.Share(it.path)) }; closeSheet() }

    private fun changed(id: Long, r: Sorter.Result, text: String) {
        e.announce(r.touched)
        index = e.everything(); search(it.query)
        toast(text) { background { val b = e.lock.withLock { e.sorter.undo(id) }; e.announce(b.touched); index = e.everything(); search(it.query); told(b, "Put back"); refresh() } }
        refresh()
    }

    override fun move() {
        val f = file ?: return
        choose("Move to", like = listOf(f)) { n -> background { val r = e.lock.withLock { e.sorter.run("File moved", placeName(f.folder), e.jobs(listOf(f to n), e.copies(f))) }; if (r.done == 1) changed(r.session, r, "${if (e.copies(f)) "Copied" else "Moved"} to ${trail(e.pathOf(n))}") else toast(if (r.end == Sorter.End.FULL) "Not enough space to move that" else "That file is no longer there") } }
    }

    override fun rename() {
        val f = file ?: return
        if (isWhatsApp(f.path)) { toast("A new name would break it in WhatsApp. Move a copy out first."); return }
        named = { t ->
            background {
                val n = Names.rename(f.name, t); val id = e.history.start("File renamed", placeName(f.folder), false, now())
                val to = n?.let { e.lock.withLock { e.sorter.rename(File(f.path), it, into = id) } }
                if (to == null) toast(if (n == f.name) "That’s already its name" else "That name is already taken") else changed(id, Sorter.Result(id, 1, emptyList(), Sorter.End.DONE, listOf(File(f.path), to)), "Renamed")
            }
        }
        set { it.copy(sheet = Sheet.Name("Rename file", "Rename", Names.split(f.name).first)) }
    }

    override fun trashFile() {
        val f = file ?: return
        confirmed = { background { val r = e.lock.withLock { e.sorter.trash(listOf(File(f.path)), "File removed", placeName(f.folder)) }; if (r.done == 1) { set { it.copy(large = it.large?.minus(f)) }; changed(r.session, r, "Moved to Trash") } else toast("That file is no longer there") } }
        set { it.copy(sheet = Sheet.Confirm("Move this file to Trash?", (if (isWhatsApp(f.path)) "It will stop opening in your WhatsApp chat. " else "") + "You can restore it for 30 days.", "Move to Trash")) }
    }

    override fun newFolder() { named = ::makeFolder; set { it.copy(sheet = Sheet.Name("New folder", "Create folder", "")) } }

    override fun makeFolder(name: String) {
        val n = Names.safeFolder(name)
        if (n == null) { toast("Pick a name with letters or numbers"); return }
        val base = it.picker?.base ?: "Documents"
        if (base != "Documents") return picked("/$base/$n")
        if (e.dests.none { it.look.name.equals(n, true) } && !e.isGenre(n)) e.store.customDests += n
        set { it.copy(folders = e.dests.map { it.look }) }
        picked(e.dests.firstOrNull { it.look.name.equals(n, true) }?.look?.id ?: Genres.all.firstOrNull { it.equals(n, true) } ?: n)
    }

    override fun typed(s: String) = set { u -> (u.sheet as? Sheet.Name)?.let { u.copy(sheet = it.copy(text = s.take(120))) } ?: u }
    override fun submitName() { val t = (it.sheet as? Sheet.Name)?.text?.trim().orEmpty(); if (t.isEmpty()) return; val f = named; named = null; set { it.copy(sheet = null) }; f?.invoke(t) }

    // ---- duplicates and large files

    private fun dupe(i: Int, f: (DupeUi) -> DupeUi) = set { u -> u.copy(dupes = u.dupes?.mapIndexed { n, d -> if (n == i) f(d) else d }) }
    override fun toggleDupe(i: Int) { val d = it.dupes?.getOrNull(i) ?: return; if (d.keep == null && d.group.keep == null) compare(i) else dupe(i) { it.copy(keep = if (it.keep == null) it.group.keep else null) } }
    override fun compare(i: Int) = set { it.copy(sheet = Sheet.Compare(i)) }
    override fun keep(i: Int, version: Int?) = dupe(i) { it.copy(keep = version) }
    override fun tidyAll() = set { u -> u.copy(tidyAll = !u.tidyAll, dupes = u.dupes?.map { it.copy(tidy = !u.tidyAll) }) }
    override fun tidyOne(i: Int) { dupe(i) { it.copy(tidy = !it.tidy) }; set { u -> u.copy(tidyAll = u.dupes.orEmpty().any { it.newName != null }) } }

    override fun acceptDupes() {
        val all = it.dupes.orEmpty().filter { it.keep != null }; val gone = all.flatMap { it.gone }; val names = all.count { it.newName != null }
        if (gone.isEmpty()) return
        confirmed = {
            background {
                val id = e.history.start("Duplicates removed", "Duplicates", false, now())
                val touched = ArrayList<File>(); var n = 0; var missed = 0
                e.lock.withLock {
                    for (d in all) {
                        // The one being kept has to be there still, or nothing is removed.
                        val keep = File(d.kept!!.path)
                        if (!keep.isFile || keep.length() != d.kept!!.size) { missed += d.gone.size; continue }
                        val r = e.sorter.trash(d.gone.map { File(it.path) }, "", "", into = id)
                        n += r.done; missed += r.failed.size; touched += r.touched
                        d.newName?.let { new -> e.sorter.rename(keep, new, into = id)?.let { touched += keep; touched += it } }
                    }
                }
                e.announce(touched)
                set { u -> u.copy(dupes = u.dupes?.filter { it.keep == null }, screen = Screen.SORT, sessions = e.history.all()) }
                toast(if (missed == 0) "${files(n).replace("file", "copy").replace("copys", "copies")} removed" else "$n removed. $missed had changed, so they stay.") { background { val b = e.lock.withLock { e.sorter.undo(id) }; e.announce(b.touched); told(b, "Put back"); refresh() } }
                refresh()
            }
        }
        set { it.copy(sheet = Sheet.Confirm("Remove ${gone.size}${if (names > 0) " and tidy ${files(names, "name")}" else ""}?", (if (gone.size == 1) "It stays in Trash for 30 days." else "They stay in Trash for 30 days.") + if (names > 0) " Undo brings back the old names too." else "", if (names > 0) "Remove and tidy" else "Move to Trash")) }
    }

    override fun togglePick(f: FileItem) = set { it.copy(picked = if (f.path in it.picked) it.picked - f.path else it.picked + f.path) }

    override fun removeLarge() {
        val sel = it.large.orEmpty().filter { f -> f.path in it.picked }
        if (sel.isEmpty()) return
        confirmed = {
            background {
                val r = e.lock.withLock { e.sorter.trash(sel.map { File(it.path) }, "Large files removed", placeName(sel[0].folder)) }
                e.announce(r.touched)
                set { it.copy(large = it.large.orEmpty() - sel.toSet(), picked = emptySet(), screen = Screen.SORT) }
                toast("${files(r.done)} moved to Trash") { background { val b = e.lock.withLock { e.sorter.undo(r.session) }; e.announce(b.touched); told(b, "Put back"); refresh() } }
                refresh()
            }
        }
        set { it.copy(sheet = Sheet.Confirm("Move ${files(sel.size)} to Trash?", "This frees ${Sizes.text(sel.sumOf { it.size })} once Trash is emptied. You can restore them for 30 days.", "Move to Trash")) }
    }

    override fun sure(s: Sheet.Confirm, yes: () -> Unit) { confirmed = yes; set { it.copy(sheet = s) } }
    override fun place(p: Place) = ask(Ask.To(p))
    override fun confirm() { val f = confirmed; confirmed = null; set { it.copy(sheet = null) }; f?.invoke() }

    // ---- settings

    override fun theme(t: Theme) { e.store.theme = t; basics() }
    override fun accent(name: String) { e.store.accent = name; basics() }
    override fun header(name: String) { e.store.header = name; basics() }
    override fun folderStyle(s: IconStyle) { e.store.folderStyle = s.name; set { it.copy(folderStyle = s) } }
    override fun fileStyle(s: IconStyle) { e.store.fileStyle = s.name; set { it.copy(fileStyle = s) } }
    override fun darkGrey(on: Boolean) { e.store.darkGrey = on; basics() }
    override fun textSize(s: TextSize) { e.store.textSize = s; basics() }
    override fun showHiddenByDefault() { e.store.hidden = !e.store.hidden; basics() }
    override fun reopenTabs() { e.store.reopen = !e.store.reopen; basics() }
    override fun clashDefault() { e.store.onClash = OnClash.entries[(e.store.onClash.ordinal + 1) % OnClash.entries.size]; basics() }

    override fun switch(s: Switch) {
        val on = s in e.store.switches
        if (s == Switch.WHATSAPP && on) {
            confirmed = { e.store.switches -= s; basics(); refresh() }
            set { it.copy(sheet = Sheet.Confirm("Move instead of copy?", "Photos, videos and files you move will no longer open inside WhatsApp.", "Move them")) }
            return
        }
        if (s == Switch.SUMMARY && !on && !AutoSort.canNotify(e.context)) { ask(Ask.Notify); return }
        e.store.switches = if (on) e.store.switches - s else e.store.switches + s
        basics()
        if (s == Switch.WHATSAPP) refresh()
        if (s == Switch.ONLINE && !on) learn(index)
        if (s == Switch.TIDY) set { u -> u.copy(dupes = u.dupes?.map { it.copy(tidy = !on) }) }
    }

    /** The answer to [Ask.Notify]. */
    fun notifyAllowed(yes: Boolean) { if (yes) { e.store.switches += Switch.SUMMARY; basics() } else toast("Allow notifications for Tidy in Android’s settings first") }

    override fun auto(w: When) { e.store.whenAuto = w; basics(); AutoSort.schedule(e.context, e.store) }
    override fun autoSource(id: String) {
        val live = id in e.store.auto && e.store.whenAuto != When.OFF
        e.store.auto = if (live) e.store.auto - id else e.store.auto + id
        if (!live && e.store.whenAuto == When.OFF) e.store.whenAuto = When.ARRIVE
        basics(); AutoSort.schedule(e.context, e.store)
    }

    override fun pickSource(id: String) { e.store.picked = if (id in e.store.picked) e.store.picked - id else e.store.picked + id; basics() }
    override fun addSource() = choose("Which folder gets messy?", from = true) { id ->
        if (e.source(id) == null) e.store.customSources += id.removePrefix("x:")
        e.store.picked += id
        basics(); refresh()
    }

    override fun pickDone() {
        val first = !e.store.setUp
        e.store.setUp = true; set { it.copy(setup = true, screen = if (first) Screen.HOME else Screen.SETTINGS) }
        AutoSort.schedule(e.context, e.store); refresh()
    }

    override fun restore(t: Trashed) { background { runCatching { e.lock.withLock { e.trash.restore(t) } }.onSuccess { f -> e.announce(listOf(f)); toast("Restored to ${placeName(f.parent.orEmpty())}") }.onFailure { toast("That couldn’t be restored") }; val l = e.trash.list(); set { it.copy(trash = l) }; refresh() } }

    @Volatile private var stopEmptying = false
    override fun stopEmptying() { stopEmptying = true }

    override fun emptyTrash() {
        val n = it.trash.size
        confirmed = { background {
            stopEmptying = false
            val total = e.trash.list().sumOf { weigh(it.file) }; val label = files(n); var done = 0L; var told = now()
            val watch = object : Watch {
                override fun stopped() = stopEmptying
                override fun wrote(bytes: Long) {
                    done += bytes
                    // Most of the time it's over before there is anything worth showing.
                    if (now() - told > 400) { told = now(); set { it.copy(emptying = Moving(Op.MOVE, "$label for good", "", "", done, total, null, 0, false, 0, "Deleting", true)) } }
                }
            }
            try { e.lock.withLock { e.trash.empty(watch) } } finally { val l = e.trash.list(); set { it.copy(trash = l, emptying = null) } }
            toast(if (stopEmptying) "Stopped. ${files(it.trash.size)} still in Trash." else "$label deleted")
        } }
        set { it.copy(sheet = Sheet.Confirm("Delete ${files(n)} for good?", "${if (n == 1) "It" else "They"} can’t be restored after this.", "Delete for good")) }
    }

    fun look(name: String): Look = e.look(name)

    // Last on purpose: this starts work on other threads, which must find everything above ready.
    init { basics(); if (e.store.setUp) refresh() }
}
