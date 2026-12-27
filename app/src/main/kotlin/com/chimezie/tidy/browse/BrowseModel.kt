package com.chimezie.tidy.browse

import android.content.ClipData
import android.content.ClipboardManager
import android.os.FileObserver
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.archive.Archives
import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.core.browse.Made
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.core.view.Json
import com.chimezie.tidy.core.view.Opens
import com.chimezie.tidy.core.view.TextDoc
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Entry
import com.chimezie.tidy.core.browse.FileOps
import com.chimezie.tidy.core.browse.Listing
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.Outcome
import com.chimezie.tidy.core.browse.Paths
import com.chimezie.tidy.core.browse.Rail
import com.chimezie.tidy.core.browse.Request
import com.chimezie.tidy.core.browse.SortBy
import com.chimezie.tidy.core.browse.Tabs
import com.chimezie.tidy.core.isWhatsApp
import com.chimezie.tidy.core.trail
import com.chimezie.tidy.core.weigh
import com.chimezie.tidy.data.Engine
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.Toast
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What only the screen on top can do. */
sealed interface BrowseAsk {
    data class View(val path: String) : BrowseAsk
    data class Share(val paths: List<String>) : BrowseAsk
    data object Notify : BrowseAsk
}

/** As long as a page takes to slide in, in milliseconds. */
private const val SETTLED = 400L

/** The file browser: its tabs, what is picked, and everything done to files from there. */
class BrowseModel(
    private val e: Engine, private val queue: Transfers, private val drives: () -> List<Volume>,
    private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis,
    /** Where deletes run, apart from copies. */
    private val bin: Transfers = queue,
) : ViewModel(), BrowseDo {
    private val root = e.root.path
    private var tabs = if (e.store.reopen) Tabs.read(e.store.tabs, root, ::there) else Tabs.of(root)
    private val state = MutableStateFlow(BrowseUi(root = root, hidden = e.store.hidden, now = minute(), home = if (e.access) LastHome.read(e.store.home) else Home()))
    val ui: StateFlow<BrowseUi> = state.asStateFlow()
    private val asks = MutableSharedFlow<BrowseAsk>(extraBufferCapacity = 8)
    val ask = asks.asSharedFlow()

    private val it get() = state.value
    private fun set(f: (BrowseUi) -> BrowseUi) = state.update(f)
    /** The time to the minute, which is all the rows show. A finer one would have every row drawn again for nothing. */
    private fun minute() = now().let { it - Math.floorMod(it, 60_000L) + 59_999 }

    /** The drives as last seen. Asking Android is slow enough to be felt, so the screen never waits for it. */
    @Volatile private var volumes: List<Volume> = it.home.volumes.ifEmpty { ask() }
    /** Folders whose files have changed. Only the newest matters, and it is read once things settle. */
    private val changes = Channel<String>(Channel.CONFLATED)

    private var loading: Job? = null; private var homing: Job? = null; private var toasting: Job? = null; private var fading: Job? = null
    private var undo: (() -> Unit)? = null
    private var watcher: FileObserver? = null
    private var watched: String? = null
    private var askedToNotify = false

    init {
        set { it.copy(rail = Rail.read(e.store.rail), tabsBottom = e.store.tabsBottom, clean = e.store.clean) }
        show()
        viewModelScope.launch(io) { for (path in changes) { delay(400); reread(path) } }
        viewModelScope.launch { queue.moving.collect { m -> set { u -> u.copy(moving = m, small = u.small && (m != null || u.deleting != null)) } } }
        viewModelScope.launch { queue.done.collect(::finished) }
        if (bin !== queue) {
            viewModelScope.launch { bin.moving.collect { m -> set { u -> u.copy(deleting = m, small = u.small && (m != null || u.moving != null)) } } }
            viewModelScope.launch { bin.done.collect(::finished) }
        }
    }

    private fun there(path: String) = path.startsWith(KIND) || File(path).isDirectory

    private fun work(block: suspend () -> Unit): Job = viewModelScope.launch(io) {
        try { block() } catch (x: CancellationException) { throw x } catch (x: Exception) {
            Log.w("Tidy", "browsing failed", x)
            toast(x.message?.takeIf { x is IOException } ?: "That didn’t work. The folder may have changed.")
        }
    }

    // ---- showing

    /** Call when the app comes to the front, or the hidden-files setting changes. */
    fun refresh() {
        set { it.copy(hidden = e.store.hidden, now = minute()) }
        show()
        home()
    }

    private fun ask() = runCatching(drives).getOrDefault(emptyList()).ifEmpty { listOf(Volume("Phone", root, 0, 0, false)) }

    /** Asks for the drives again. When a card has come or gone, the tabs are drawn again to match. */
    private suspend fun meetDrives() {
        val was = volumes; val v = ask()
        volumes = v
        if (v.map { it.path to it.name } != was.map { it.path to it.name }) withContext(Dispatchers.Main.immediate) { draw() }
    }

    private fun blank(id: Int, path: String): Pane {
        val old = it.panes.firstOrNull { p -> p.id == id && p.path == path }
        val (view, sort) = how(path)
        val crumbs = crumbs(path)
        val drive = volumes.firstOrNull { v -> v.path == path }
        val place = when { path.startsWith(KIND) -> Place.KIND; drive == null -> Place.FOLDER; drive.removable -> Place.CARD; else -> Place.PHONE }
        return Pane(id, path, crumbs.last().first, place, crumbs, old?.rows, old?.closed == true, view, sort)
    }

    private fun crumbs(path: String): List<Pair<String, String>> {
        if (path.startsWith(KIND)) return listOf(Category.of(path).label to path)
        val drive = volumes.filter { path == it.path || path.startsWith(it.path + "/") }.maxByOrNull { it.path.length }
        val base = drive?.path ?: root
        val out = arrayListOf((drive?.name ?: "Phone") to base)
        var at = base
        for (part in path.removePrefix(base).split('/').filter { it.isNotEmpty() }) { at = "$at/$part"; out += part to at }
        return out
    }

    private fun how(path: String): Pair<ViewMode, SortBy> {
        val saved = e.store.views[path]?.split(',')
        val view = ViewMode.entries.firstOrNull { it.name == saved?.getOrNull(0) } ?: if (path == "$KIND${Category.IMAGES.name}") ViewMode.GRID else ViewMode.LIST
        val sort = SortBy.entries.firstOrNull { it.name == saved?.getOrNull(1) } ?: if (path.startsWith(KIND) || path == "$root/Download") SortBy.DATE else SortBy.NAME
        return view to sort
    }

    /** Draws the tabs as they stand, with whatever is already known of their folders. */
    private fun draw() {
        val v = volumes
        // A card that has been taken out leaves its tabs with nothing to show.
        val lost = tabs.list.indices.filter { i -> tabs.list[i].path.let { p -> p.startsWith("/storage/") && v.none { p == it.path || p.startsWith(it.path + "/") } } }
        if (lost.isNotEmpty()) { for (i in lost) tabs = tabs.go(root, i); e.store.tabs = tabs.save(); toast("The card was taken out") }
        set { u -> u.copy(panes = tabs.list.map { t -> blank(t.id, t.path) }, at = tabs.at) }
    }

    /** Draws the tabs, then reads their folders, the one in front first. Nothing here waits for the disk before the screen changes. */
    private fun show() {
        draw()
        loading?.cancel()
        loading = work {
            meetDrives()
            val front = tabs.current
            watch(front.path)
            for (t in listOf(front) + tabs.list.filter { it != front }) { currentCoroutineContext().ensureActive(); read(t.id, t.path) }
        }
    }

    private fun reread(path: String) { for (t in tabs.list) if (t.path == path) read(t.id, path) }

    private fun read(id: Int, path: String) {
        if (!e.access) return
        val (_, sort) = how(path)
        val rows = if (path.startsWith(KIND)) Listing.order(ofKind(Category.of(path)), sort) else Listing.read(File(path), it.hidden, sort)
        // The same list is kept when nothing has changed, so its rows aren't drawn again.
        set { u ->
            val old = u.panes.firstOrNull { it.id == id && it.path == path }
            if (old == null || (old.rows == rows.orEmpty() && old.closed == (rows == null))) u
            else u.copy(panes = u.panes.map { p -> if (p.id == id && p.path == path) p.copy(rows = rows.orEmpty(), closed = rows == null) else p })
        }
    }

    private fun everything(): List<Entry> = e.survey(Engine.RECENT).files.map { Entry(it.path, false, it.size, it.modified) }

    private fun ofKind(c: Category) = everything().filter { Kind.of(it.name) in c.kinds }

    @Synchronized private fun watch(path: String) {
        if (watched == path) return
        watcher?.stopWatching()
        watched = path
        watcher = if (path.startsWith(KIND)) null else object : FileObserver(File(path), CREATE or DELETE or MOVED_FROM or MOVED_TO or CLOSE_WRITE) {
            override fun onEvent(event: Int, name: String?) {
                if (name?.endsWith(com.chimezie.tidy.core.Mover.PART) == true) return
                changes.trySend(path)
            }
        }.also { runCatching { it.startWatching() } }
    }

    override fun onCleared() { watcher?.stopWatching() }

    private fun home() {
        homing?.cancel()
        if (!e.access) return
        homing = work {
            meetDrives()
            val volumes = volumes
            val favourites = favourites().filter { File(it).isDirectory }
            set { u -> u.copy(home = u.home.copy(favourites = favourites, volumes = volumes)) }
            // With something already on show, the long look waits until the page has finished moving.
            if (it.home.recent.isNotEmpty()) delay(SETTLED)
            val all = everything()
            val day = now() - 86_400_000L
            val trash = e.trash.list().sumOf { weigh(it.file) }
            val home = Home(all.sortedByDescending { it.modified }.take(10), all.count { it.modified > day }, favourites, volumes, trash)
            set { u -> u.copy(home = home, now = minute()) }
            e.store.home = LastHome.write(home)
        }
    }

    // ---- tabs

    private fun tabsTo(t: Tabs) {
        tabs = t
        e.store.tabs = t.save()
        set { it.copy(selected = emptySet(), sheet = null, viewers = emptyList()) }
        show()
    }

    override fun openHere(path: String) { tabsTo(tabs.go(path)) }
    override fun openTab(path: String) { tabsTo(tabs.open(path)); set { it.copy(overview = false) } }
    override fun newTab() = openTab(root)

    /** Only brings another tab forward. Its files are already there, so it shows at once and is checked again afterwards. */
    override fun showTab(i: Int) {
        if (i == tabs.at) return set { it.copy(overview = false) }
        tabs = tabs.select(i)
        set { it.copy(at = tabs.at, selected = emptySet(), sheet = null, viewers = emptyList(), overview = false) }
        val front = tabs.current
        loading?.cancel()
        loading = work {
            e.store.tabs = tabs.save()
            watch(front.path)
            for (t in listOf(front) + tabs.list.filter { t -> t != front && it.panes.any { p -> p.id == t.id && p.rows == null } }) read(t.id, t.path)
        }
    }

    override fun closeTab(i: Int) { tabsTo(tabs.close(i, root)) }
    override fun closeAllTabs() { tabsTo(tabs.closeAll(root)); set { it.copy(overview = false) } }
    override fun closeOtherTabs(i: Int) { tabsTo(tabs.closeOthers(i)); set { it.copy(overview = false) } }

    override fun rail(r: Rail) {
        e.store.rail = r.save()
        set { it.copy(rail = r) }
    }

    override fun tabsBottom(on: Boolean) {
        e.store.tabsBottom = on
        set { it.copy(tabsBottom = on, sheet = null) }
    }

    override fun cleanNames(on: Boolean) {
        e.store.clean = on
        set { it.copy(clean = on) }
    }

    override fun overview(on: Boolean) = set { it.copy(overview = on, selected = emptySet(), sheet = null) }

    override fun back(): Boolean {
        val pane = it.pane
        when {
            it.viewer != null -> closeViewer()
            it.sheet != null -> sheet(null)
            it.overview -> overview(false)
            it.selected.isNotEmpty() -> clearSelection()
            pane != null && pane.crumbs.size > 1 -> openHere(pane.crumbs[pane.crumbs.size - 2].second)
            else -> return false
        }
        return true
    }

    // ---- picking

    override fun tap(e: Entry) {
        when {
            it.selected.isNotEmpty() -> hold(e)
            e.folder -> openHere(e.path)
            else -> open(e.path)
        }
    }

    override fun hold(e: Entry) = set { it.copy(selected = if (e.path in it.selected) it.selected - e.path else it.selected + e.path) }
    override fun selectAll() = set { u -> u.copy(selected = u.pane?.rows.orEmpty().map { it.path }.toSet()) }
    override fun clearSelection() = set { it.copy(selected = emptySet()) }

    /** Android and other apps expect these where they are. */
    private fun fixed(path: String) = path.removePrefix("$root/") in setOf("Android", "DCIM", "DCIM/Camera", "Download", "Documents", "Movies", "Music", "Pictures", "Alarms", "Notifications", "Ringtones", "Podcasts", "Audiobooks", "Recordings")

    private fun refused(paths: List<String>): Boolean {
        val f = paths.firstOrNull(::fixed) ?: return false
        toast("Android needs ${f.substringAfterLast('/')} where it is")
        return true
    }

    override fun pickUp(op: Op) {
        hold(op, it.picked.map { it.path })
    }

    private fun hold(op: Op, paths: List<String>) {
        if (paths.isEmpty() || (op == Op.MOVE && refused(paths))) return
        val from = paths.map { it.substringBeforeLast('/') }.distinct()
        set { u -> u.copy(clip = Clip(op, paths, if (from.size == 1) where(from[0]) else Labels.count(from.size, "folder"), Labels.of(paths)), selected = emptySet(), sheet = null) }
    }

    private fun where(folder: String): String {
        val v = volumes.filter { folder == it.path || folder.startsWith(it.path + "/") }.maxByOrNull { it.path.length }
        val rest = folder.removePrefix(v?.path ?: root).trim('/')
        return if (rest.isEmpty()) v?.name ?: "Phone" else trail(rest)
    }

    override fun dropClip() {
        val gone = it.clip?.shared == true
        set { it.copy(clip = null) }
        if (gone) tidyLent()
    }

    override fun paste() {
        val clip = it.clip ?: return
        val pane = it.pane ?: return
        if (pane.place == Place.KIND) return toast("Open a folder to put them in")
        val request = Request(clip.op, clip.paths, pane.path)
        work {
            e.transfer.blocked(request)?.let { why -> toast(why); return@work }
            val clashes = e.transfer.clashes(request)
            if (clashes.isEmpty()) return@work start(request, OnClash.KEEP_BOTH)
            val first = clashes[0]
            val incoming = File(request.sources.first { it.substringAfterLast('/') == first.name })
            val title = if (clashes.size == 1) "${pane.title} already has ${first.name}" else "${pane.title} already has ${clashes.size} of these names"
            val sub = if (clashes.size == 1) "${Sizes.text(weigh(first))} here, ${Sizes.text(weigh(incoming))} coming in" else clashes.take(3).joinToString(", ") { it.name }
            val renamed = com.chimezie.tidy.core.Names.free(first.name) { File(pane.path, it).exists() }
            set { u -> u.copy(sheet = Sheet.Clash(request, title, sub, this.e.store.onClash, if (clashes.size == 1) renamed else "")) }
        }
    }

    override fun clashChoice(c: OnClash) = set { u -> (u.sheet as? Sheet.Clash)?.let { u.copy(sheet = it.copy(choice = c)) } ?: u }

    override fun clashGo() {
        val s = it.sheet as? Sheet.Clash ?: return
        sheet(null)
        work { start(s.request, s.choice) }
    }

    private fun start(r: Request, clash: OnClash) {
        // WhatsApp stops showing a photo that has been moved, so unless the person said otherwise it is copied.
        val keep = if (r.op == Op.MOVE && Switch.WHATSAPP in e.store.switches) r.sources.filter { isWhatsApp(it) } else emptyList()
        val into = where(r.into)
        fun add(op: Op, sources: List<String>) { if (sources.isNotEmpty()) queue.add(Request(op, sources, r.into), clash, Labels.of(sources), into) }
        add(r.op, r.sources - keep.toSet())
        add(Op.COPY, keep)
        set { it.copy(clip = null) }
        if (keep.isNotEmpty()) toast("WhatsApp files are copied, so they stay in the chat")
        if (!askedToNotify) { askedToNotify = true; asks.tryEmit(BrowseAsk.Notify) }
    }

    private fun finished(f: Finished) {
        val o = f.outcome
        e.forget()
        if (f.deleting) return deleted(f)
        val arrived = o.made.map { it.second.path }.toSet()
        set { it.copy(arrived = arrived) }
        fading?.cancel()
        fading = viewModelScope.launch { delay(6_000); set { it.copy(arrived = emptySet()) } }
        show(); home(); tidyLent()
        val (title, text) = Notices.summary(f) ?: run { if (o.session != null) toast("Stopped. ${Labels.count(o.made.size, "item")} done first.", undoing(o.session!!)); return }
        val done = o.end == com.chimezie.tidy.core.browse.End.DONE && o.failed.isEmpty()
        toast(if (done) "$title to ${f.into}" else "$title. $text", o.session?.let(::undoing))
    }

    private fun deleted(f: Finished) {
        val o = f.outcome
        show(); home()
        val gone = Labels.count(o.made.size, "item")
        toast(when {
            o.end == com.chimezie.tidy.core.browse.End.FULL -> "Trash is on the phone, which has no room for this"
            o.end == com.chimezie.tidy.core.browse.End.STOPPED -> if (o.made.isEmpty()) "Nothing deleted" else "Stopped. $gone moved to Trash."
            o.failed.isNotEmpty() -> "${Labels.count(o.failed.size, "item")} couldn’t be deleted"
            else -> "Moved to Trash"
        }, o.session?.takeIf { o.made.isNotEmpty() }?.let(::undoing))
    }

    private fun undoing(session: Long): () -> Unit = {
        work {
            val r = locked { e.sorter.undo(session) }
            e.announce(r.touched)
            show(); home()
            toast(if (r.failed.isEmpty()) "Put back" else "${Labels.count(r.failed.size, "item")} couldn’t be put back")
        }
    }

    // ---- changing

    private fun changed(touched: List<File>) { e.announce(touched); show(); home() }

    override fun trash() { trash(it.picked.map { it.path }) }
    override fun trashOne(e: Entry) = trash(listOf(e.path))

    private fun trash(paths: List<String>) {
        if (paths.isEmpty() || refused(paths)) return
        val label = Labels.of(paths)
        set { it.copy(selected = emptySet(), sheet = null) }
        val files = paths.map(::File)
        val task = Task("Deleting", "deleted", { files.sumOf(::weigh) }, deleting = true) { watch ->
            val r = locked { e.sorter.trash(files, "${label.replaceFirstChar(Char::uppercase)} deleted", "files", watch = watch) }
            Outcome(r.session, r.touched.map { it to it }, r.failed, com.chimezie.tidy.core.browse.End.valueOf(r.end.name), r.touched)
        }
        bin.add(Request(Op.MOVE, paths, paths[0].substringBeforeLast('/')), OnClash.KEEP_BOTH, label, "Trash", task)
    }

    private fun <R> locked(block: () -> R): R { e.lock.lock(); try { return block() } finally { e.lock.unlock() } }

    override fun share() {
        val files = it.picked.filter { !it.folder }.map { it.path }
        if (files.isEmpty()) return toast("Folders can’t be shared. Pick the files inside.")
        asks.tryEmit(BrowseAsk.Share(files))
    }

    override fun openWith(path: String) { sheet(null); asks.tryEmit(BrowseAsk.View(path)) }
    override fun shareOne(path: String) { sheet(null); asks.tryEmit(BrowseAsk.Share(listOf(path))) }

    override fun more() {
        val picked = it.picked
        if (picked.size == 1) return item(picked[0])
        if (picked.isEmpty()) return
        sheet(Sheet.Many(picked.map { it.path }, Labels.of(picked.map { it.path })))
    }

    /** What several things weigh together. */
    private fun sizeOf(paths: List<String>) = work {
        val bytes = paths.sumOf { weigh(File(it)) }
        sheet(Sheet.Details(Labels.of(paths), listOf("Size" to Sizes.text(bytes), "In" to where(paths[0].substringBeforeLast('/')))))
    }

    override fun weighMarked() { (it.sheet as? Sheet.Many)?.let { s -> sizeOf(s.paths) } }

    private fun item(e: Entry) = sheet(Sheet.Item(e, e.folder && e.path in favourites()))

    private fun favourites() = this.e.store.favourites.orEmpty()

    override fun favourite(path: String) {
        val on = path in favourites()
        e.store.favourites = if (on) favourites() - path else favourites() + path
        set { u -> u.copy(home = u.home.copy(favourites = favourites().filter { File(it).isDirectory })) }
        // The picker stays open so several folders can be chosen in one go.
        val picker = it.sheet as? Sheet.Favourites
        if (picker != null) return sheet(picker.copy(chosen = favourites().toSet()))
        sheet(null); home()
        toast(if (on) "Removed from Favourites" else "Added to Favourites")
    }

    override fun chooseFavourites(dir: String?) {
        work {
            val at = dir ?: root
            val folders = File(at).listFiles { f -> f.isDirectory && !f.isHidden }.orEmpty().sortedBy { it.name.lowercase() }.map { it.path }
            sheet(Sheet.Favourites(at, folders, favourites().toSet()))
        }
    }

    override fun details(e: Entry) {
        work {
            val f = File(e.path)
            val inside = if (e.folder) f.walk().drop(1).count() else 0
            val lines = listOfNotNull(
                "Type" to if (e.folder) "Folder" else f.extension.uppercase().ifEmpty { "File" },
                "Size" to Sizes.text(weigh(f)),
                if (e.folder) "Holds" to Labels.count(inside, "item") else null,
                "In" to where(f.parent.orEmpty()),
                "Changed" to SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(f.lastModified())),
            )
            sheet(Sheet.Details(e.name, lines))
        }
    }

    override fun copyOne(e: Entry, op: Op) {
        sheet(null)
        hold(op, listOf(e.path))
    }

    override fun hide(e: Entry) {
        if (refused(listOf(e.path))) return
        sheet(null)
        renameTo(File(e.path), if (e.hidden) e.name.trimStart('.') else ".${e.name}", if (e.hidden) "${e.name} is showing again" else "${e.name} is hidden")
    }

    override fun rename(e: Entry) {
        if (refused(listOf(e.path))) return
        sheet(Sheet.Name(Naming.RENAME, e.name, target = e.path))
    }

    private fun renameTo(f: File, name: String, done: String) = work {
        val problem = FileOps.problem(name)
        val to = File(f.parentFile, name.trim())
        if (problem != null) return@work toast(problem)
        if (to.exists() && !to.path.equals(f.path, ignoreCase = true)) return@work toast("${to.name} is already here")
        var session: Long? = null
        locked {
            val id = e.history.start("${f.name} renamed", "files", false, now())
            if (e.sorter.rename(f, to.name, into = id) != null) session = id
        }
        val id = session ?: return@work toast("${f.name} couldn’t be renamed")
        set { it.copy(selected = emptySet()) }
        changed(listOf(f, to))
        toast(done, undoing(id))
    }

    // ---- making

    override fun naming(kind: Naming) = sheet(Sheet.Name(kind, if (kind == Naming.FOLDER) "New folder" else "Note.txt"))
    override fun typed(text: String) = set { u ->
        when (val s = u.sheet) {
            is Sheet.Name -> u.copy(sheet = s.copy(text = text, problem = null))
            is Sheet.GoTo -> u.copy(sheet = s.copy(text = text, problem = null))
            is Sheet.Pack -> u.copy(sheet = s.copy(name = text, problem = null))
            else -> u
        }
    }

    // ---- paths

    private fun clipboard() = e.context.getSystemService(ClipboardManager::class.java)

    private fun pathIn(text: String) = Paths.resolve(text, volumes.sortedBy { it.removable }.map { it.path })

    override fun actions(e: Entry) = sheet(Sheet.Item(e, false, fromHome = true))

    override fun showInFolder(path: String) {
        openHere(path.substringBeforeLast('/'))
        set { it.copy(arrived = setOf(path)) }
    }

    override fun copyPath(path: String) {
        sheet(null)
        clipboard()?.setPrimaryClip(ClipData.newPlainText("Path", path))
        toast("Path copied")
    }

    /** Starts with the copied path already filled in, when what was copied is one. */
    override fun openPath() {
        val copied = clipboard()?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
        sheet(Sheet.GoTo(if (pathIn(copied) != null) copied.trim() else ""))
    }

    override fun submitPath() {
        val s = it.sheet as? Sheet.GoTo ?: return
        val to = pathIn(s.text) ?: return set { it.copy(sheet = s.copy(problem = "Nothing is at that path")) }
        if (to.isDirectory) return openTab(to.path)
        openTab(to.parent ?: return)
        set { it.copy(arrived = setOf(to.path)) }
    }

    override fun submitName() {
        val s = it.sheet as? Sheet.Name ?: return
        val dir = File(it.pane?.path ?: return)
        FileOps.problem(s.text)?.let { why -> return set { it.copy(sheet = s.copy(problem = why)) } }
        if (s.kind == Naming.RENAME) {
            val f = File(s.target!!)
            sheet(null)
            if (s.text.trim() != f.name) renameTo(f, s.text, "Renamed")
            return
        }
        work {
            try {
                val made = if (s.kind == Naming.FOLDER) FileOps.folder(dir, s.text) else FileOps.file(dir, s.text)
                sheet(null)
                set { it.copy(arrived = setOf(made.path)) }
                changed(listOf(made))
                toast("${made.name} created")
            } catch (x: IOException) { set { it.copy(sheet = s.copy(problem = x.message)) } }
        }
    }

    /** Saves copied text or a picture as a file here. */
    override fun fromClipboard() {
        val dir = File(it.pane?.path ?: return)
        sheet(null)
        val context = e.context
        val item = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val uri = item?.uri
        val text = item?.text?.toString()
        work {
            val made = when {
                uri != null -> {
                    val type = context.contentResolver.getType(uri).orEmpty()
                    if (!type.startsWith("image/")) return@work toast("Only copied text or pictures can be saved")
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@work toast("That picture can’t be read")
                    FileOps.file(dir, "Copied picture.${type.substringAfter('/').substringBefore('+')}", bytes)
                }
                !text.isNullOrEmpty() -> FileOps.file(dir, "Copied text.txt", text.toByteArray())
                else -> return@work toast("Nothing has been copied yet")
            }
            changed(listOf(made))
            toast("${made.name} created")
        }
    }

    // ---- shared by other apps

    private val lent get() = File(e.context.cacheDir, "shared")
    private var receiving = false

    /** Clears out what other apps shared, once nothing is using it. */
    private fun tidyLent() {
        val busy = receiving || it.clip?.shared == true || it.sheet is Sheet.Arrived || queue.moving.value != null || it.viewers.any { v -> v.path in it.lent }
        if (busy || it.lent.isEmpty()) return
        set { it.copy(lent = emptySet()) }
        work { lent.deleteRecursively() }
    }

    /** Takes a copy of what was shared while the other app still allows it, then asks what to do with it. */
    fun receive(sent: Arrivals) {
        val here = sent.files.singleOrNull()?.place
        if (sent.look && here != null) { set { it.copy(sheet = null) }; return open(here.path) }
        receiving = true
        if (sent.files.any { it.place == null }) toast("Getting ${if (sent.files.size == 1) sent.files[0].name else Labels.count(sent.files.size, "file")}")
        work {
            try {
                val dir = File(lent, now().toString()).apply { mkdirs() }
                var missed = 0
                val got = sent.files.mapNotNull { a ->
                    val f = File(dir, com.chimezie.tidy.core.Names.free(a.name) { File(dir, it).exists() })
                    try { (a.open() ?: throw IOException("nothing there")).use { from -> f.outputStream().use { from.copyTo(it) } }; f.path } catch (x: Exception) {
                        if (x is CancellationException) throw x
                        Log.w("Tidy", "couldn't take a shared file", x); f.delete(); missed++; null
                    }
                }
                if (got.isEmpty()) return@work toast("That couldn’t be read. The other app may have closed it.")
                if (missed > 0) toast("${Labels.count(missed, "file")} couldn’t be read") else set { it.copy(toast = null) }
                set { it.copy(lent = it.lent + got) }
                if (sent.look && Opens.of(got[0].substringAfterLast('/')) != null) open(got[0])
                else sheet(Sheet.Arrived(got, Labels.of(got), got.sumOf { File(it).length() }))
            } finally { receiving = false }
        }
    }

    override fun keep(paths: List<String>) = set { it.copy(sheet = null, viewers = emptyList(), selected = emptySet(), clip = Clip(Op.COPY, paths, "Another app", Labels.of(paths), shared = true)) }

    override fun keepInDownloads(paths: List<String>) {
        val into = "$root/Download"
        set { it.copy(sheet = null, viewers = emptyList()) }
        openHere(into)
        work { File(into).mkdirs(); start(Request(Op.COPY, paths, into), OnClash.KEEP_BOTH) }
    }

    // ---- looking at files

    private val peek get() = File(e.context.cacheDir, "peek")

    private fun push(v: Viewer) = set { it.copy(viewers = it.viewers + v, sheet = null) }

    /** Changes the file in front, when it is still the sort asked for. */
    private inline fun <reified V : Viewer> front(crossinline f: (V) -> Viewer) = set { u ->
        val v = u.viewer as? V ?: return@set u
        u.copy(viewers = u.viewers.dropLast(1) + f(v))
    }

    override fun open(path: String) {
        if (Opens.of(path.substringAfterLast('/')) == null) { asks.tryEmit(BrowseAsk.View(path)); return }
        // A file looked at from inside an archive is a temporary copy, so changes to it would be lost.
        val fixed = when { path.startsWith(peek.path + "/") -> "Unpack it to make changes"; path in it.lent -> "Save it to make changes"; else -> null }
        push(Viewer.Loading(path))
        work {
            val read = Viewing.read(File(path), fixed)
            // It may have been closed while still being read.
            set { u -> if ((u.viewer as? Viewer.Loading)?.path != path) u else u.copy(viewers = u.viewers.dropLast(1) + read) }
        }
    }

    private fun pop() {
        set { it.copy(viewers = it.viewers.dropLast(1)) }
        if (it.viewers.isEmpty()) { work { peek.deleteRecursively() }; tidyLent() }
    }

    override fun closeViewer() {
        val v = it.viewer ?: return
        when {
            v is Viewer.Text && v.leaving -> keepEditing()
            v is Viewer.Text && v.changed -> front<Viewer.Text> { it.copy(leaving = true) }
            v is Viewer.Archive && v.choosing -> extractChoice(false)
            v is Viewer.Archive && v.marked.isNotEmpty() -> front<Viewer.Archive> { it.copy(marked = emptySet()) }
            v is Viewer.Archive && v.dir.isNotEmpty() -> archiveDir(v.dir.substringBeforeLast('/', ""))
            else -> pop()
        }
    }

    override fun discard() = pop()
    override fun keepEditing() = front<Viewer.Text> { it.copy(leaving = false) }
    override fun edit(on: Boolean) = front<Viewer.Text> { if (it.readOnly != null) it else it.copy(editing = on) }
    override fun draft(text: String) = front<Viewer.Text> { it.copy(text = text, problem = if (it.json) Json.problem(text) else null) }

    override fun format() = front<Viewer.Text> { v ->
        try { Json.pretty(v.text).let { v.copy(text = it, version = v.version + 1, problem = null) } } catch (x: Json.Bad) { v.copy(problem = x.message) }
    }

    override fun save() {
        val v = it.viewer as? Viewer.Text ?: return
        if (v.readOnly != null || !v.changed) return
        val text = v.text
        work {
            val f = File(v.path)
            try { TextDoc.save(f, v.doc.bytes(text)) } catch (x: IOException) { toast(x.message ?: "It couldn’t be saved"); return@work }
            front<Viewer.Text> { if (it.path == v.path) it.copy(saved = text, leaving = false) else it }
            changed(listOf(f))
            toast("Saved")
        }
    }

    override fun sortTable(column: Int) = front<Viewer.Grid> { v ->
        val up = if (v.sorted == column) !v.ascending else true
        v.copy(sorted = column, ascending = up, rows = v.table.sorted(column, up))
    }

    // ---- archives

    override fun archiveDir(dir: String) = front<Viewer.Archive> { it.copy(dir = dir) }
    override fun archiveMark(path: String) = front<Viewer.Archive> { it.copy(marked = if (path in it.marked) it.marked - path else it.marked + path) }
    override fun extractChoice(on: Boolean) = front<Viewer.Archive> { v ->
        val others = tabs.list.map { it.path }.filter { !it.startsWith(KIND) } + "$root/Download"
        v.copy(choosing = on, places = others.distinct().filter { it != v.path.substringBeforeLast('/') && File(it).isDirectory }.map { it to where(it) })
    }

    /** Looks at one file inside without unpacking the rest. */
    override fun archiveOpen(path: String) {
        val v = it.viewer as? Viewer.Archive ?: return
        toast("Opening ${path.substringAfterLast('/')}")
        work {
            peek.deleteRecursively(); peek.mkdirs()
            val out = File(Archives.extract(File(v.path), peek, setOf(path)), path)
            if (!out.isFile) return@work toast("That file couldn’t be opened")
            open(out.path)
        }
    }

    override fun extract(into: String?) {
        val v = it.viewer as? Viewer.Archive ?: return
        if (into == null && v.path in it.lent) return extractChoice(true)
        val archive = File(v.path)
        val only = v.marked.takeIf { m -> m.isNotEmpty() }
        // Not pop(): that would clear away a shared archive before it has been unpacked.
        set { it.copy(viewers = it.viewers.dropLast(1)) }
        unpack(archive, into ?: archive.parent.orEmpty(), only)
    }

    override fun extractHere(path: String) { sheet(null); unpack(File(path), path.substringBeforeLast('/'), null) }

    private fun unpack(archive: File, into: String, only: Set<String>?) {
        val total = { Archives.list(archive, Int.MAX_VALUE).filter { f -> !f.folder && (only == null || only.any { f.path == it || f.path.startsWith("$it/") }) }.sumOf { it.size } }
        queueMade(Task("Unpacking", "unpacked", total) { watch ->
            Made.run(e.history, "${archive.name} unpacked", archive, now()) { Archives.extract(archive, File(into), only, watch) }
        }, listOf(archive.path), into, archive.name)
    }

    private fun queueMade(task: Task, sources: List<String>, into: String, label: String) {
        queue.add(Request(Op.COPY, sources, into), OnClash.KEEP_BOTH, label, where(into), task)
        if (!askedToNotify) { askedToNotify = true; asks.tryEmit(BrowseAsk.Notify) }
    }

    override fun compress(paths: List<String>) {
        if (paths.isEmpty()) return
        val parent = paths[0].substringBeforeLast('/')
        // Lists such as Images gather files from everywhere, so the archive goes where the first one is.
        val into = it.pane?.takeIf { p -> p.place != Place.KIND }?.path ?: parent
        val name = if (paths.size == 1) File(paths[0]).let { f -> if (f.isDirectory) f.name else f.nameWithoutExtension }.trimStart('.') else placeName(into)
        sheet(Sheet.Pack(paths, into, name.ifEmpty { "Archive" }))
    }

    override fun packAs(kind: Packing) = set { u -> (u.sheet as? Sheet.Pack)?.let { u.copy(sheet = it.copy(kind = kind)) } ?: u }

    override fun packGo() {
        val s = it.sheet as? Sheet.Pack ?: return
        FileOps.problem(s.name)?.let { why -> return set { it.copy(sheet = s.copy(problem = why)) } }
        val name = "${s.name.trim()}.${s.kind.ext}"
        set { it.copy(sheet = null, selected = emptySet()) }
        val sources = s.paths.map(::File)
        queueMade(Task("Packing", "packed", { sources.sumOf(::weigh) }) { watch ->
            Made.run(e.history, "$name packed", sources[0], now()) { Archives.pack(sources, File(s.into), name, s.kind, watch) }
        }, s.paths, s.into, name)
    }

    // ---- view, sheets and messages

    override fun sheet(s: Sheet?) {
        val gone = it.sheet is Sheet.Arrived && s == null
        set { it.copy(sheet = s) }
        if (gone) tidyLent()
    }

    private fun remember(view: ViewMode?, sort: SortBy?) {
        val path = tabs.current.path
        val (v, s) = how(path)
        e.store.views = e.store.views - path + (path to "${(view ?: v).name},${(sort ?: s).name}")
        show()
    }

    override fun view(v: ViewMode) = remember(v, null)
    override fun sort(s: SortBy) = remember(null, s)

    override fun showHidden() {
        e.store.hidden = !e.store.hidden
        set { it.copy(hidden = e.store.hidden, selected = emptySet()) }
        show()
    }

    override fun pauseMoving() = queue.pause()
    override fun resumeMoving() = queue.resume()
    override fun cancelMoving() = queue.cancel()
    override fun cancelDeleting() = bin.cancel()
    override fun shrink(on: Boolean) = set { it.copy(small = on) }

    fun toast(text: String, back: (() -> Unit)? = null) {
        undo = back
        val t = Toast(text, back != null, System.nanoTime())
        set { it.copy(toast = t) }
        toasting?.cancel()
        toasting = viewModelScope.launch { delay(5_000); set { u -> if (u.toast?.id == t.id) u.copy(toast = null) else u } }
    }

    override fun undo() { val u = undo; undo = null; set { it.copy(toast = null) }; u?.invoke() }

    companion object { const val KIND = "kind:" }
}

/** The tiles on Home that list every file of a sort, wherever it is. */
enum class Category(val label: String, val kinds: Set<Kind>) {
    IMAGES("Images", setOf(Kind.IMAGE)), VIDEOS("Videos", setOf(Kind.VIDEO)), AUDIO("Audio", setOf(Kind.MUSIC)),
    DOCUMENTS("Documents", setOf(Kind.PDF, Kind.DOC)), APPS("Apps", setOf(Kind.APP)),
    /** Every file, newest first. */
    RECENT("Recent files", Kind.entries.toSet());

    val path: String get() = BrowseModel.KIND + name

    companion object { fun of(path: String) = entries.first { it.path == path } }
}
