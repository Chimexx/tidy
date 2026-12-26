package com.chimezie.tidy

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chimezie.tidy.core.placeName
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
import com.chimezie.tidy.ui.Screen
import com.chimezie.tidy.ui.Sheet
import com.chimezie.tidy.ui.SortUi
import com.chimezie.tidy.ui.SourceUi
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.Theme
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
sealed interface Ask {
    data object Access : Ask
    data object Notify : Ask
    data object Tree : Ask
    data object Buzz : Ask
    data class View(val path: String) : Ask
    data class Share(val path: String) : Ask
}

class TidyModel(private val e: Engine, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis, private val showFor: Long = 1_300) : ViewModel(), Do {
    private val state = MutableStateFlow(Ui(screen = if (e.store.setUp) Screen.HOME else Screen.WELCOME))
    val ui: StateFlow<Ui> = state.asStateFlow()
    private val asks = MutableSharedFlow<Ask>(extraBufferCapacity = 8)
    val ask = asks.asSharedFlow()

    private val it get() = state.value
    private fun set(f: (Ui) -> Ui) = state.update(f)
    private fun ask(a: Ask) { asks.tryEmit(a) }
    private fun background(block: suspend () -> Unit): Job = viewModelScope.launch(io) { try { block() } catch (x: CancellationException) { throw x } catch (x: Exception) { Log.w("Tidy", "background work failed", x); set { it.copy(busy = false) }; toast("Something changed while Tidy was looking. Try again.") } }

    // ---- what the current sort is made of
    private data class Work(val origin: Screen, val title: String, val source: String, val look: Look, val jobs: List<Pair<Sorter.Job, String>>, val keepId: String?)
    private var work: Work? = null
    private var session: Long? = null
    @Volatile private var stop = false
    private var undo: (() -> Unit)? = null
    private var confirmed: (() -> Unit)? = null
    private var named: ((String) -> Unit)? = null
    private var chosen: ((String) -> Unit)? = null
    private var file: FileItem? = null
    private var artist: String? = null
    private var draft: Rule? = null
    private var inboxSession: Long? = null
    private val filed = ArrayList<Pair<String, String>>()
    private val skipped = HashSet<String>()
    private var index: List<FileItem> = emptyList()
    private var scan: Job? = null; private var deep: Job? = null; private var finding: Job? = null; private var toasting: Job? = null; private var counting: Job? = null; private var learning: Job? = null

    private fun basics() = set { u ->
        val s = e.store
        u.copy(
            theme = s.theme, access = e.access, setup = s.setUp, rules = s.rules, whenAuto = s.whenAuto, switches = s.switches, tidyAll = Switch.TIDY in s.switches, folders = e.dests.map { it.look },
            sources = e.sources.map { d -> val old = u.sources.firstOrNull { it.id == d.id }; SourceUi(d.id, d.look, old?.count ?: 0, old?.sub ?: "Looking…", d.id in s.picked, d.id in s.auto) },
            sessions = e.history.all(), now = now(), genres = u.genres.ifEmpty { genreLooks.map { GroupUi(it, emptyList(), sub = "To ${e.genrePath(it.name)}") } },
        )
    }

    /** Call when the app comes to the front. */
    fun resumed() { basics(); if (e.store.setUp && it.screen != Screen.SORTING) refresh() else if (it.screen == Screen.ACCESS && e.access) go(Screen.PICK) }

    // ---- looking

    private fun files(n: Int, one: String = "file") = "%,d %s".format(n, if (n == 1) one else one + "s")

    fun refresh() {
        scan?.cancel()
        if (!e.access) { basics(); return }
        set { it.copy(busy = true) }
        scan = background {
            val left = ArrayList<FileItem>()
            for (d in e.sources) {
                val on = d.id in e.store.picked
                val n: Int; val sub: String
                if (on) { val p = e.plan(d); n = p.matches.size; sub = if (n == 0) "All sorted" else "%,d to sort".format(n); if (d.inbox) left += p.unsorted }
                else { n = e.waiting(d).size; sub = files(n) }
                set { u -> u.copy(sources = u.sources.map { if (it.id == d.id) it.copy(count = n, sub = if (d.copy && on && n > 0) "%,d to copy".format(n) else sub) else it }) }
            }
            val inbox = left.filter { it.path !in skipped }.sortedByDescending { it.modified }
            set { it.copy(inbox = inbox, bins = bins(inbox), busy = false, trash = e.trash.list(), sessions = e.history.all(), now = now()) }
        }
        deep?.cancel()
        deep = background { scan?.join(); look() }
    }

    /** The folders most likely to be wanted for what's waiting. */
    private fun bins(inbox: List<FileItem>): List<Look> {
        val recent = filed.map { it.second }.reversed()
        val music = inbox.firstOrNull()?.kind == Kind.MUSIC
        return (recent + listOf("Receipts", "Work", if (music) "Music" else "Images", if (music) "Gospel" else "Music")).distinct().take(4).map(e::look)
    }

    private val notSongs = listOf("ringtones", "notifications", "alarms", "recordings", "voice recorder", "call", "audiobooks", "podcasts", "whatsapp")

    private suspend fun look() {
        // This run's own job. The field may still hold the one it replaced.
        val job = currentCoroutineContext()[Job]
        fun off() = job?.isActive == false
        val all = e.everything(::off); index = all
        if (it.screen == Screen.SEARCH) search(it.query)
        val t = now()
        set { it.copy(large = all.filter { f -> Engine.isLarge(f, t) }.sortedByDescending { f -> f.size }) }

        songs(all)
        if (off()) return

        val same = Duplicates.identical(all, e.place, cancelled = ::off)
        val seen = ArrayList<Seen>()
        for (f in all) { if (off()) return; if (f.kind == Kind.IMAGE) e.media.picture(f)?.let(seen::add) }
        memes(seen)
        val near = Duplicates.similar(seen.map { it.picture }, same, ::off)
        val twins = Duplicates.songs(all.filter { it.kind == Kind.MUSIC }.mapNotNull(e.media::tune).filter { it.artist != null && it.seconds > 0 }.map { Song(it.item, it.artist!!, it.title, it.seconds, it.kbps) }, same)
        if (off()) return
        // WhatsApp needs its own copies, so they are never the ones offered up.
        fun safe(g: com.chimezie.tidy.core.Group) = g.versions.filterIndexed { i, _ -> i != (g.keep ?: -1) }.none { e.copies(it.item) }
        val groups = (near + twins).filter { safe(it) || it.keep == null } + same.filter(::safe)
        set { u -> val old = u.dupes.orEmpty().associateBy { it.group }; u.copy(dupes = groups.map { old[it] ?: DupeUi(it, it.keep, Switch.TIDY in e.store.switches) }) }
        // Someone may have come to the page this fills in.
        learn(all)
    }

    private fun candidates(all: List<FileItem>): List<FileItem> {
        val homes = Genres.all.map { e.dirOf(it).path }.toSet()
        return all.filter { f -> f.kind == Kind.MUSIC && f.folder !in homes && !e.copies(f) && notSongs.none { f.folder.contains(it, true) } }.filter { f -> e.media.tune(f)?.seconds.let { it == null || it == 0 || it >= 60 } }
    }

    private fun songs(all: List<FileItem>) {
        val list = candidates(all)
        val by = list.groupBy(e::genreOf)
        val lost = by[null].orEmpty().groupBy { e.media.tune(it)?.artist }
        set { u ->
            val kept = u.artists.filter { it.genre != null && it.name !in lost.keys }
            u.copy(
                songs = list.size,
                genres = genreLooks.map { l -> val f = by[l.name].orEmpty(); GroupUi(l, f, u.genres.firstOrNull { it.look.name == l.name }?.on ?: true, sub = (if (f.isEmpty()) "To " else "${files(f.size, "song")}, to ") + e.genrePath(l.name)) }.sortedByDescending { it.count },
                artists = (lost.map { (a, f) -> ArtistUi(a, f.size, null, androidx.compose.ui.graphics.Color.Gray) }.sortedByDescending { it.songs } + kept),
            )
        }
    }

    private fun learn(all: List<FileItem>) {
        if (learning?.isActive == true) return
        learning = background {
            val me = currentCoroutineContext()[Job]
            val done = e.learn(candidates(all), { me?.isActive == false }, rounds = 30) { left -> set { it.copy(genreNote = "Looking up ${files(left, "artist")}…") }; if (left % 5 == 0) songs(all) }
            set { it.copy(genreNote = when (done) { Engine.Learned.ALL -> ""; Engine.Learned.OFFLINE -> "Offline. Some artists will wait."; else -> "Some artists will be looked up later." }) }
            songs(all)
        }
    }

    private fun memes(seen: List<Seen>) {
        val home = e.dirOf("Memes").path; val no = e.store.notMemes
        val copied = e.history.all().flatMap { it.entries }.filter { it.act == com.chimezie.tidy.core.Act.COPY && !it.undone }.map { it.from }.toSet()
        val left = seen.filter { it.meme != MemeGuess.NO && it.picture.item.folder != home && it.picture.item.path !in no && it.picture.item.path !in copied }.sortedByDescending { it.picture.item.modified }
        fun ui(s: Seen, i: Int, on: Boolean) = MemeUi(s.picture.item, on, Paper.entries[Paper.MEME1.ordinal + i % 6])
        val likely = left.filter { it.meme == MemeGuess.LIKELY }.mapIndexed { i, s -> ui(s, i, true) }; val maybe = left.filter { it.meme == MemeGuess.MAYBE }.mapIndexed { i, s -> ui(s, i, false) }
        set { u ->
            val was = (u.memes + u.maybe).associate { it.item.path to it.on }
            u.copy(memes = likely.map { it.copy(on = was[it.item.path] ?: true) }, maybe = maybe.map { it.copy(on = was[it.item.path] ?: false) }, memeSummary = when { likely.isEmpty() && maybe.isEmpty() -> "None found"; maybe.isEmpty() -> files(likely.size, "picture"); else -> "${files(likely.size, "picture")}, ${"%,d".format(maybe.size)} to check" })
        }
    }

    // ---- getting around

    override fun go(s: Screen) {
        when (s) {
            Screen.PREVIEW -> it.preview?.let { p -> openSource(p.id) }
            Screen.HISTORY -> set { it.copy(screen = s, sessions = e.history.all(), now = now()) }
            Screen.TRASH -> background { val t = e.trash.list(); set { it.copy(screen = s, trash = t, now = now()) } }
            Screen.LARGE, Screen.SEARCH -> { set { it.copy(screen = s, picked = emptySet()) }; if (s == Screen.SEARCH) search(it.query) }
            else -> set { it.copy(screen = s, sheet = null) }
        }
    }

    override fun back() = when (it.screen) {
        Screen.ACCESS -> go(Screen.WELCOME)
        Screen.PICK -> go(if (e.store.setUp) Screen.SETTINGS else Screen.ACCESS)
        Screen.AUTO, Screen.TRASH -> go(Screen.SETTINGS)
        Screen.SESSION -> go(Screen.HISTORY)
        Screen.ARTISTS -> go(Screen.GENRES)
        Screen.SORTING -> stop()
        else -> go(Screen.HOME)
    }

    override fun access() = ask(Ask.Access)
    override fun closeSheet() { confirmed = null; draft = null; set { it.copy(sheet = null) } }

    private fun toast(text: String, back: (() -> Unit)? = null) {
        undo = back
        val t = Toast(text, back != null, System.nanoTime())
        set { it.copy(toast = t, sheet = null) }
        toasting?.cancel()
        toasting = viewModelScope.launch { delay(5_000); set { u -> if (u.toast?.id == t.id) u.copy(toast = null) else u } }
    }

    override fun undoToast() { val u = undo; undo = null; set { it.copy(toast = null) }; u?.invoke() }

    // ---- sorting a folder

    override fun openSource(id: String) {
        val d = e.source(id) ?: return
        set { it.copy(opening = id) }
        background {
            val p = e.plan(d)
            delay(if (showFor > 0) 300 else 0)
            set { u -> u.copy(opening = null, screen = if (p.matches.isEmpty()) Screen.HOME else Screen.PREVIEW, preview = u.sources.firstOrNull { it.id == id }, copies = e.copies(d), groups = p.groups.map { (n, f) -> GroupUi(e.look(n), f) }) }
            if (p.matches.isEmpty()) { toast("${d.look.name} is already sorted"); refresh() }
        }
    }

    override fun toggleGroup(name: String) = set { u -> if (u.screen == Screen.GENRES) u.copy(genres = u.genres.map { if (it.look.name == name) it.copy(on = !it.on) else it }) else u.copy(groups = u.groups.map { if (it.look.name == name) it.copy(on = !it.on) else it }) }
    override fun expand(name: String) = set { u -> u.copy(groups = u.groups.map { it.copy(open = it.look.name == name && !it.open) }) }

    override fun sort() {
        val u = it
        val w = when (u.screen) {
            Screen.PREVIEW -> u.preview?.let { s -> Work(u.screen, "${s.look.name} ${if (u.copies) "copied" else "sorted"}", s.look.name, s.look, u.groups.filter { it.on }.flatMap { g -> e.jobs(g.files.map { it to g.look.name }, u.copies).map { it to g.look.name } }, s.id) }
            Screen.GENRES -> Work(u.screen, "Songs sorted", "Songs", songsLook, u.genres.filter { it.on }.flatMap { g -> e.jobs(g.files.map { it to g.look.name }, false).map { it to g.look.name } }, null)
            Screen.MEMES -> {
                e.store.notMemes += u.memes.filter { !it.on }.map { it.item.path }
                Work(u.screen, "Memes sorted", "Memes", memesLook, (u.memes + u.maybe).filter { it.on }.map { m -> Sorter.Job(File(m.item.path), e.dirOf("Memes"), e.copies(m.item)) to "Memes" }, null)
            }
            else -> null
        } ?: return
        if (w.jobs.isEmpty()) return
        work = w
        background {
            val taken = w.jobs.filter { File(it.first.dir, it.first.name).exists() }
            if (taken.isEmpty()) return@background run(w.jobs)
            val names = taken.map { (j, _) -> j.name to Names.free(j.name) { File(j.dir, it).exists() } }
            set { it.copy(sheet = Sheet.Clash(names, taken.map { it.second }.distinct().singleOrNull() ?: "any folder")) }
        }
    }

    override fun clash(keepBoth: Boolean) {
        val w = work ?: return
        set { it.copy(sheet = null) }
        background { run(if (keepBoth) w.jobs else w.jobs.filter { !File(it.first.dir, it.first.name).exists() }) }
    }

    private fun title(l: Look) = "${l.name} ${if (l === songsLook || l === memesLook) "are" else "is"} sorted"

    private suspend fun run(jobs: List<Pair<Sorter.Job, String>>, resume: Boolean = false) {
        val w = work ?: return
        if (jobs.isEmpty()) { toast("Nothing left to move"); return }
        work = w.copy(jobs = if (resume) w.jobs else jobs)
        stop = false
        val base = if (resume) it.sort?.moved ?: 0 else 0
        val got = LinkedHashMap<String, Int>()
        if (resume) it.sort?.into?.forEach { got[it.look.name] = it.count } else { session = null; jobs.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }.forEach { got[it.key] = 0 } }
        val names = java.util.IdentityHashMap<Sorter.Job, String>().apply { jobs.forEach { put(it.first, it.second) } }
        fun into() = got.map { (n, k) -> GroupUi(e.look(n), emptyList(), count = k, open = k > 0) }
        val copied = jobs.all { it.first.copy }
        set { it.copy(screen = Screen.SORTING, sheet = null, sort = SortUi(w.look, title(w.look), base + jobs.size, base, into(), copied, auto = w.keepId != null && w.keepId in e.store.auto, canKeep = w.keepId != null)) }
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
        if (r.end == Sorter.End.DONE && Switch.HAPTICS in e.store.switches) ask(Ask.Buzz)
        refresh()
    }

    override fun stop() { stop = true }
    override fun resume() { val w = work ?: return; background { run(w.jobs.filter { (j, _) -> j.from.exists() && !doneAlready(j) }, resume = true) } }
    private fun doneAlready(j: Sorter.Job) = session?.let(e.history::get)?.entries?.any { it.from == j.from.path && !it.undone } == true

    override fun undoSort() {
        val id = session ?: return go(Screen.HOME)
        val origin = work?.origin ?: Screen.HOME
        background {
            val r = e.lock.withLock { e.sorter.undo(id) }
            e.announce(r.touched)
            if (origin == Screen.PREVIEW) it.preview?.let { p -> openSource(p.id) } else set { it.copy(screen = Screen.HOME) }
            told(r, "Put back"); refresh()
        }
    }

    private fun told(r: Sorter.Result, done: String) = toast(if (r.failed.isEmpty()) "${files(r.done)} ${done.lowercase()}" else "${files(r.done)} ${done.lowercase()}. ${r.failed.size} couldn’t be found.")

    override fun keepSorted() { val id = work?.keepId ?: return; autoSource(id); set { it.copy(sort = it.sort?.copy(auto = id in e.store.auto)) } }

    // ---- unsorted

    override fun file(bin: Int) {
        val f = it.inbox.firstOrNull() ?: return; val dest = it.bins.getOrNull(bin)?.name ?: return
        background {
            val id = inboxSession ?: e.history.start("Unsorted filed", "Downloads", false, now()).also { inboxSession = it }
            val r = e.lock.withLock { e.sorter.run("", "", e.jobs(listOf(f to dest), false), into = id) }
            e.announce(r.touched)
            if (r.done == 0) { toast(if (r.end == Sorter.End.FULL) "Not enough space to move that" else "${f.name} is no longer there"); set { it.copy(inbox = it.inbox - f) }; return@background }
            filed += f.name to dest
            val word = RuleEngine.sharedWord(filed.filter { it.second == dest }.takeLast(2).map { it.first })?.takeIf { w -> it.rules.none { r -> r.words.any { it.equals(w, true) } } }
            set { u -> val left = u.inbox - f; u.copy(inbox = left, filed = u.filed + 1, sessions = e.history.all(), sheet = if (word != null) Sheet.Suggest(word, dest) else u.sheet) }
        }
    }

    override fun skip() { val f = it.inbox.firstOrNull() ?: return; skipped += f.path; set { it.copy(inbox = it.inbox - f) } }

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

    private fun saveRules(r: List<Rule>) { e.store.rules = r; set { it.copy(rules = r) } }

    override fun editRule(i: Int?) {
        val r = i?.let { n -> it.rules.getOrNull(n) }
        draft = r ?: Rule("r${now()}", "", "Work", setOf(Kind.PDF), source = "downloads")
        val d = draft!!
        set { it.copy(sheet = Sheet.EditRule(i, d.kinds.firstOrNull(), d.source, if (d.special == Special.GENRE) "" else d.dest, if (d.special != Special.NONE || d.words.isNotEmpty() || d.minSeconds > 0) d.title else null, null)) }
        count()
    }

    private fun edit(f: (Rule) -> Rule) { draft = draft?.let(f); val d = draft ?: return; set { u -> (u.sheet as? Sheet.EditRule)?.let { u.copy(sheet = it.copy(kind = d.kinds.firstOrNull(), source = d.source, dest = if (d.special == Special.GENRE) "" else d.dest)) } ?: u }; count() }

    private fun count() {
        counting?.cancel()
        counting = background {
            val d = draft?.copy(enabled = true) ?: return@background
            val n = e.sources.filter { it.id in e.store.picked && (d.source == null || it.id == d.source) }.sumOf { s -> RuleEngine.plan(e.waiting(s), s.id, listOf(d), e.facts).matches.size }
            set { u -> (u.sheet as? Sheet.EditRule)?.let { u.copy(sheet = it.copy(matches = n)) } ?: u }
        }
    }

    override fun ruleKind(k: Kind) = edit { it.copy(kinds = setOf(k)) }
    override fun ruleSource(id: String?) = edit { it.copy(source = id) }
    override fun ruleDest(name: String?) {
        if (name != null) return edit { it.copy(dest = name) }
        val sheet = it.sheet
        chosen = { n -> set { it.copy(sheet = sheet) }; edit { it.copy(dest = n) } }
        set { it.copy(sheet = Sheet.Folders("Move it to")) }
    }

    override fun saveRule() {
        val s = it.sheet as? Sheet.EditRule ?: return; val d = draft ?: return
        val r = if (s.fixed != null) d else d.copy(title = when (val k = d.kinds.first()) { Kind.IMAGE -> "Photos and pictures"; Kind.APP -> "App installers"; else -> k.label })
        val all = e.store.rules
        saveRules(if (s.index == null) listOf(r) + all else all.map { if (it.id == r.id) r else it })
        closeSheet(); refresh()
    }

    override fun deleteRule() { val d = draft ?: return; val old = e.store.rules; saveRules(old.filter { it.id != d.id }); closeSheet(); toast("Rule deleted") { saveRules(old); refresh() }; refresh() }
    override fun raiseRule() { val d = draft ?: return; val l = e.store.rules.toMutableList(); val i = l.indexOfFirst { it.id == d.id }; if (i > 0) { l.add(i - 1, l.removeAt(i)); saveRules(l) }; closeSheet(); refresh() }
    override fun toggleRule(i: Int) { val r = e.store.rules; saveRules(r.mapIndexed { n, x -> if (n == i) x.copy(enabled = !x.enabled) else x }); refresh() }

    // ---- history

    override fun openSession(s: Session) = set { it.copy(session = s, screen = Screen.SESSION) }
    private fun sessions(id: Long) = set { it.copy(sessions = e.history.all(), session = e.history.get(id) ?: it.session, now = now()) }
    override fun undoSession(s: Session) { background { val r = e.lock.withLock { if (s.undone) e.sorter.redo(s.id) else e.sorter.undo(s.id) }; e.announce(r.touched); sessions(s.id); told(r, if (s.undone) "Moved again" else "Put back"); refresh() } }
    override fun undoEntry(i: Int) { val s = it.session ?: return; background { val r = e.lock.withLock { if (s.entries[i].undone) e.sorter.redo(s.id, i) else e.sorter.undo(s.id, i) }; e.announce(r.touched); sessions(s.id); if (r.done == 0) toast("${s.entries[i].name} couldn’t be found"); refresh() } }

    // ---- songs and memes

    override fun pickGenreFolder(genre: String) {
        chosen = { n -> e.store.genreFolders += genre to (e.dests.firstOrNull { it.look.name == n }?.path ?: "Music/$genre"); set { it.copy(sheet = null) }; background { songs(index) } }
        set { it.copy(sheet = Sheet.Folders("$genre goes to")) }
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
        set { it.copy(query = q) }
        finding?.cancel()
        finding = background {
            if (index.isEmpty() && e.access) { set { it.copy(busy = true) }; index = e.everything(); set { it.copy(busy = false) } }
            val words = q.trim().split(" ").filter { it.isNotEmpty() }; val k = it.filter
            val hits = if (words.isEmpty() && k == null) emptyList() else index.filter { f -> (k == null || f.kind == k) && words.all { f.name.contains(it, true) } }.sortedByDescending { it.modified }.take(300)
            set { u -> if (u.query == q) u.copy(hits = hits) else u }
        }
    }

    override fun filter(k: Kind?) { set { it.copy(filter = k) }; search(it.query) }
    override fun openFile(f: FileItem) { file = f; set { it.copy(sheet = Sheet.File(f, "In ${placeName(f.folder)}, ${Sizes.text(f.size)}")) } }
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
        chosen = { n -> set { it.copy(sheet = null) }; background { val r = e.lock.withLock { e.sorter.run("File moved", placeName(f.folder), e.jobs(listOf(f to n), e.copies(f))) }; if (r.done == 1) changed(r.session, r, "${if (e.copies(f)) "Copied" else "Moved"} to $n") else toast(if (r.end == Sorter.End.FULL) "Not enough space to move that" else "That file is no longer there") } }
        set { it.copy(sheet = Sheet.Folders("Move to")) }
    }

    override fun rename() {
        val f = file ?: return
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
        set { it.copy(sheet = Sheet.Confirm("Move this file to Trash?", "You can restore it for 30 days.", "Move to Trash")) }
    }

    override fun chooseFolder(name: String) { val f = chosen; chosen = null; f?.invoke(name) }

    override fun newFolder() {
        val then = chosen
        named = { t ->
            val n = Names.safeFolder(t)
            if (n == null) toast("Pick a name with letters or numbers") else {
                if (e.dests.none { it.look.name.equals(n, true) } && !e.isGenre(n)) e.store.customDests += n
                set { it.copy(folders = e.dests.map { it.look }) }
                then?.invoke(e.dests.firstOrNull { it.look.name.equals(n, true) }?.look?.name ?: n)
            }
        }
        set { it.copy(sheet = Sheet.Name("New folder", "Create folder", "")) }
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
                set { u -> u.copy(dupes = u.dupes?.filter { it.keep == null }, screen = Screen.HOME, sessions = e.history.all()) }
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
                set { it.copy(large = it.large.orEmpty() - sel.toSet(), picked = emptySet(), screen = Screen.HOME) }
                toast("${files(r.done)} moved to Trash") { background { val b = e.lock.withLock { e.sorter.undo(r.session) }; e.announce(b.touched); told(b, "Put back"); refresh() } }
                refresh()
            }
        }
        set { it.copy(sheet = Sheet.Confirm("Move ${files(sel.size)} to Trash?", "This frees ${Sizes.text(sel.sumOf { it.size })} once Trash is emptied. You can restore them for 30 days.", "Move to Trash")) }
    }

    override fun confirm() { val f = confirmed; confirmed = null; set { it.copy(sheet = null) }; f?.invoke() }

    // ---- settings

    override fun theme(t: Theme) { e.store.theme = t; basics() }

    override fun switch(s: Switch) {
        val on = s in e.store.switches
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
    override fun addSource() = ask(Ask.Tree)

    /** The answer to [Ask.Tree]: a path inside shared storage, or null when it was somewhere else. */
    fun sourceChosen(rel: String?) {
        if (rel.isNullOrBlank() || rel.startsWith("Android")) { toast("Pick a folder on this phone’s own storage"); return }
        val known = e.sources.firstOrNull { rel in it.dirs }
        if (known == null) e.store.customSources += rel
        e.store.picked += known?.id ?: "x:$rel"
        basics(); refresh()
    }

    override fun pickDone() {
        val first = !e.store.setUp
        e.store.setUp = true; set { it.copy(setup = true, screen = if (first) Screen.HOME else Screen.SETTINGS) }
        AutoSort.schedule(e.context, e.store); refresh()
    }

    override fun restore(t: Trashed) { background { runCatching { e.lock.withLock { e.trash.restore(t) } }.onSuccess { f -> e.announce(listOf(f)); toast("Restored to ${placeName(f.parent.orEmpty())}") }.onFailure { toast("That couldn’t be restored") }; val l = e.trash.list(); set { it.copy(trash = l) }; refresh() } }

    override fun emptyTrash() {
        val n = it.trash.size
        confirmed = { background { e.lock.withLock { e.trash.empty() }; val l = e.trash.list(); set { it.copy(trash = l) }; toast("${files(n)} deleted") } }
        set { it.copy(sheet = Sheet.Confirm("Delete ${files(n)} for good?", "${if (n == 1) "It" else "They"} can’t be restored after this.", "Delete for good")) }
    }

    fun look(name: String): Look = e.look(name)

    // Last on purpose: this starts work on other threads, which must find everything above ready.
    init { basics(); if (e.store.setUp) refresh() }
}
