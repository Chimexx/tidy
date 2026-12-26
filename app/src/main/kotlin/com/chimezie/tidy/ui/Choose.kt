package com.chimezie.tidy.ui

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import com.chimezie.tidy.core.FileItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.placeName

/** One page for moving files now and for making a rule: where from, where to, and which files. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPage(ui: Ui, on: Do) {
    val d = ui.edit ?: return
    val hits = d.matches; val n = hits?.size ?: 0
    val action = when {
        !d.once -> "Save rule"
        d.from == null && d.by != By.FILES -> "Pick a folder to look in"; d.to == null -> "Pick where they go"
        !d.narrowed -> "Pick which files"; hits == null -> "Looking…"; n == 0 -> "No files to move"; else -> "Move ${files(n)}"
    }
    Page(on::back, if (d.once) "Move files" else if (d.index == null) "New rule" else "Edit rule", if (d.once) "Pick a folder, then where the files go." else "Files that match go where you choose.", action, d.ready, on::saveRule) {
        item {
            Row(Modifier.padding(top = 8.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                End("From", d.from, if (d.once) "Choose" else "Any folder", on::ruleFrom)
                Icon(Ic.GO, 22.dp, c.mute)
                if (d.toGenre) End("To", Look("By genre", androidx.compose.ui.graphics.Color(0xFFFF4F8B), List(3) { Paper.AUD }), "") {} else End("To", d.to, "Choose", on::ruleTo)
            }
            Head("Which files")
            if (d.fixed != null) Row(Modifier.padding(top = 10.dp)) { Pill(d.fixed, true) {} }
            else {
                FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (b in By.entries) if (b != By.ALL || d.once || d.from != null) Pill(b.label, d.by == b, pad = 14.dp) { on.ruleBy(b) } }
                val soft = c.fill
                when (d.by) {
                    By.KIND -> FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (k in listOf(Kind.PDF, Kind.IMAGE, Kind.VIDEO, Kind.MUSIC, Kind.DOC, Kind.APP, Kind.ARCHIVE)) Pick(k.label, k in d.kinds) { on.ruleKind(k) } }
                    By.EXT -> {
                        Sub("The last part of the name. Pick one or more.", Modifier.padding(top = 16.dp, bottom = 10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((x, k) in d.exts.filter { e -> d.endings.none { it.first == e } }.map { it to 0 } + d.endings) Pick(if (k > 0) ".$x $k" else ".$x", x in d.exts) { on.ruleExt(x) }
                            Pick("Other", false) { on.ruleExt(null) }
                        }
                    }
                    By.NAME -> {
                        Sub("A word in the file’s name, such as invoice.", Modifier.padding(top = 16.dp, bottom = 10.dp))
                        Field(d.word, on::ruleWord, Modifier.fillMaxWidth().background(soft, RoundedCornerShape(20.dp)).padding(18.dp, 17.dp), "Type a word")
                    }
                    By.FILES -> if (d.index == null) Sub("Picked files move once.", Modifier.padding(top = 16.dp))
                    By.ALL -> {}
                }
            }
            if (d.once && (d.inside > 0 || d.deep) && d.by != By.FILES) Row3(Modifier.padding(top = 14.dp).tap(sink = 1f, onClick = on::ruleDeep), 10.dp) { Words("Include folders inside", "${files(d.inside)} more", weight = 500); Toggle(d.deep, "Include folders inside", on::ruleDeep) }
            if (d.once && d.by != By.FILES) Row3(Modifier.tap(sink = 1f, onClick = on::ruleKeep), 10.dp) { Words("Do this from now on", "Saves it as a rule", weight = 500); Toggle(d.keep, "Do this from now on", on::ruleKeep) }
            if (d.index != null) Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp)) { if (d.index > 0) Soft("Move up", Modifier.weight(1f), 50.dp, on::raiseRule); Soft("Delete rule", Modifier.weight(1f), 50.dp, on::deleteRule) }
            if (hits != null && d.narrowed && (d.from != null || !d.once || d.by == By.FILES)) Head(if (n == 0) "No files match right now" else "${files(n)} ${if (n == 1) "matches" else "match"} right now")
        }
        items(hits.orEmpty().take(60), { it.path }) { f -> Row3(Modifier.tap { on.peek(f) }, 10.dp) { Thumb(f, Modifier.size(40.dp, 48.dp)); Words(f.name, "${Sizes.text(f.size)}, in ${where(f.folder)}", weight = 500); Icon(if (f.kind == Kind.MUSIC) Ic.PLAY else Ic.EYE, 20.dp, c.mute) } }
        if (n > 60) item { T("and ${n - 60} more", Modifier.padding(top = 14.dp), 15.sp, 500) }
    }
}

@Composable
private fun RowScope.End(label: String, l: Look?, none: String, go: () -> Unit) = Column(
    Modifier.weight(1f).semantics { contentDescription = "$label ${l?.name ?: none}" }.tap(onClick = go).background(c.fill, RoundedCornerShape(24.dp)).padding(14.dp, 14.dp, 14.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    T(label, Modifier.padding(bottom = 8.dp), 15.sp, 500, c.mute)
    if (l != null) Folder(l.color, 8.6.dp, l.papers) else Dashed(86.dp, 67.dp, icon = Ic.FOLDER)
    T(l?.name ?: none, Modifier.padding(top = 10.dp), weight = 600)
    if (l != null && '/' in l.path) Sub("In " + com.chimezie.tidy.core.trail(l.path.substringBeforeLast('/')), lines = 3)
}

/** A smaller choice under the main ones, blue so the two rows read apart. */
@Composable
private fun Pick(text: String, on: Boolean, go: () -> Unit) = Box(Modifier.height(40.dp).semantics { contentDescription = text }.tap(onClick = go).background(if (on) c.accent else c.fill, RoundedCornerShape(14.dp)), Alignment.Center) { T(text, Modifier.padding(horizontal = 13.dp), 15.sp, 600, if (on) androidx.compose.ui.graphics.Color.White else c.ink) }

@Composable
private fun Filter(text: String, hint: String, change: (String) -> Unit) = Row(Modifier.padding(vertical = 8.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Icon(Ic.SEARCH, 20.dp, c.mute); Field(text, change, Modifier.weight(1f).padding(vertical = 15.dp), hint)
}

private fun List<SpotUi>.like(q: String) = q.trim().let { t -> if (t.isEmpty()) this else filter { it.path.contains(t, true) || it.look.name.contains(t, true) } }

@Composable
private fun SpotRow(s: SpotUi, modifier: Modifier, count: Int, end: @Composable () -> Unit = {}) = Row3(modifier, 11.dp) { Folder(s.look.color, 5.dp, if (count > 0) s.look.papers else emptyList()); Words(s.look.name, "${s.place}, ${if (count == 0) "empty" else files(count)}"); end() }

private sealed interface Node { val key: String
    data class Dir(val s: SpotUi, val depth: Int, val open: Boolean, val kids: Int, val top: Boolean) : Node { override val key get() = "d/" + s.path }
    data class Leaf(val f: FileItem, val depth: Int) : Node { override val key get() = "f/" + f.path }
    data class Note(val text: String, val path: String, val depth: Int) : Node { override val key get() = "n/$path" }
}

/** Lays the folders out as a tree, with what's inside each open one beneath it. */
private fun nodes(spots: List<SpotUi>, roots: List<SpotUi>, open: Set<String>, inside: Map<String, List<FileItem>>, most: Int): List<Node> {
    val kids = spots.groupBy { it.path.substringBeforeLast('/', "") }; val out = ArrayList<Node>()
    fun add(s: SpotUi, depth: Int) {
        val under = kids[s.path].orEmpty().sortedWith(compareBy({ it.all == 0 }, { it.look.name.lowercase() })); val o = s.path in open
        out += Node.Dir(s, depth, o, under.size, depth == 0)
        if (!o) return
        under.forEach { add(it, depth + 1) }
        val f = inside[s.path]
        if (f == null) { if (s.files > 0) out += Node.Note("Looking…", s.path, depth + 1) }
        else { f.take(most).forEach { out += Node.Leaf(it, depth + 1) }; if (f.size > most) out += Node.Note("and ${files(f.size - most, "more file")}", s.path, depth + 1) else if (f.isEmpty() && under.isEmpty()) out += Node.Note("Nothing in here", s.path, depth + 1) }
    }
    roots.forEach { add(it, 0) }
    return out.distinctBy { it.key }
}

@Composable
private fun DirRow(n: Node.Dir, search: Boolean, modifier: Modifier, tap: () -> Unit, end: @Composable () -> Unit) {
    val turn by animateFloatAsState(if (n.open) 90f else 0f, spring(.7f, 500f), label = "open"); val s = n.s
    Row(modifier.padding(start = 12.dp + 18.dp * n.depth, end = 20.dp).semantics { stateDescription = if (n.open) "Open" else "Closed" }.tap(sink = .99f, onClick = tap).padding(vertical = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Ic.NEXT, 18.dp, if (s.all > 0 || n.kids > 0) c.ink else c.off, 2.2f, Modifier.rotate(turn))
        Folder(s.look.color, 4.6.dp, if (s.all > 0) s.look.papers else emptyList())
        Words(s.look.name, if (search && n.top) "${s.place}, ${if (s.all == 0) "empty" else files(s.all)}" else if (s.all == 0) "Empty" else if (n.kids > 0) "${files(n.kids, "folder")}, ${files(s.all)}" else files(s.all))
        end()
    }
}

/** The page the folder tree lives on: a search bar that never moves, and the tree under it. */
@Composable
private fun TreePage(ui: Ui, on: Do, title: String, hint: String, most: Int, dirs: (SpotUi) -> Boolean, search: ((String) -> Unit)? = null, top: LazyListScope.() -> Unit = {}, last: LazyListScope.(String) -> Unit = {}, end: @Composable (SpotUi) -> Unit, leaf: @Composable (FileItem, Modifier) -> Unit, bottom: (@Composable BoxScope.(Backdrop) -> Unit)? = null) {
    var q by remember { mutableStateOf("") }; val b = rememberBackdrop(); val asked = q.trim()
    val up = remember(ui.start) { ui.start?.split("/")?.runningReduce { a, x -> "$a/$x" }?.toSet().orEmpty() }
    var open by remember(ui.start) { mutableStateOf(up) }
    val spots = remember(ui.spots) { ui.spots.orEmpty().filter(dirs) }
    // The tops of the tree: the phone's own folders, and each card.
    val all = remember(spots) { spots.mapTo(HashSet()) { it.path } }
    val roots = if (asked.isEmpty()) spots.filter { it.path.substringBeforeLast('/', "") !in all }.sortedWith(compareBy({ it.all == 0 }, { it.look.name.lowercase() }))
    else spots.filter { it.look.name.contains(asked, true) || it.path.substringAfterLast('/').contains(asked, true) }.sortedWith(compareBy({ it.all == 0 }, { !it.look.name.startsWith(asked, true) }, { it.look.name.lowercase() }))
    val list = nodes(spots, roots, open, ui.opened, most); val state = rememberLazyListState()
    LaunchedEffect(asked) { state.scrollToItem(0) }
    Box(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.fillMaxSize().behindGlass(b).background(c.bg).statusBarsPadding(), state, PaddingValues(0.dp, 86.dp, 0.dp, if (bottom != null) 150.dp else 60.dp)) {
            item("title") { Title(title, Modifier.padding(20.dp, 0.dp), 22f); if (asked.isEmpty()) Sub("Tap a folder to open it.", Modifier.padding(20.dp, 6.dp, 20.dp, 4.dp)) }
            if (asked.isEmpty()) top()
            if (ui.spots == null) item("wait") { Sub("Looking…", Modifier.padding(20.dp, 14.dp)) }
            items(list, { it.key }) { n ->
                when (n) {
                    is Node.Dir -> DirRow(n, asked.isNotEmpty(), Modifier.animateItem(), { open = if (n.open) open - n.s.path else open + n.s.path; if (!n.open) on.open(n.s.path) }) { end(n.s) }
                    is Node.Leaf -> leaf(n.f, Modifier.animateItem().padding(start = 40.dp + 18.dp * n.depth, end = 20.dp))
                    is Node.Note -> Sub(n.text, Modifier.animateItem().padding(40.dp + 18.dp * n.depth, 8.dp, 20.dp, 10.dp))
                }
            }
            last(asked)
        }
        Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth().height(56.dp).glass(b, 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).semantics { contentDescription = "Back" }.tap(sink = .9f, onClick = on::back), Alignment.Center) { Icon(Ic.BACK, 24.dp) }
            Field(q, { q = it; search?.invoke(it) }, Modifier.weight(1f).padding(vertical = 17.dp), hint)
            if (q.isNotEmpty()) Box(Modifier.size(52.dp, 56.dp).semantics { contentDescription = "Clear" }.tap(sink = .9f) { q = ""; search?.invoke("") }, Alignment.Center) { Icon(Ic.CLOSE, 20.dp) } else Box(Modifier.size(52.dp, 56.dp), Alignment.Center) { Icon(Ic.SEARCH, 20.dp, c.mute) }
        }
        bottom?.invoke(this, b)
    }
}

/** A file shown so the person can tell they've found the right folder. */
@Composable
private fun Glance(f: FileItem, modifier: Modifier, on: Do) = Row(modifier.fillMaxWidth().semantics { contentDescription = "Look inside ${f.name}" }.tap(sink = .99f) { on.peek(f) }.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Thumb(f, Modifier.size(34.dp, 40.dp), 7.dp, 6.dp); Sub(f.name, Modifier.weight(1f)) }

/** Choosing one folder. Opening a folder shows what's in it, and only Choose picks it. */
@Composable
fun FoldersPage(ui: Ui, on: Do) {
    val p = ui.picker ?: return
    fun choose(id: String) { if (p.from) on.chooseSource(id) else on.chooseFolder(id) }
    TreePage(ui, on, p.title, "Find a folder", 6, { !p.from || it.all > 0 },
        top = {
            if (p.from && p.any) item("any") { Row3(Modifier.padding(horizontal = 20.dp).tap { on.chooseSource(null) }, 11.dp) { Dashed(50.dp, 39.dp, icon = Ic.SEARCH); Words("Any folder", "All the folders Tidy sorts") } }
            if (!p.from) item("near") {
                Row(Modifier.padding(16.dp, 14.dp, 16.dp, 14.dp)) {
                    for (l in ui.near.take(4)) Column(Modifier.weight(1f).semantics { contentDescription = "Suggested ${l.name}" }.tap { on.chooseFolder(l.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Folder(l.color, 6.2.dp, l.papers); Label(l.name, Modifier.padding(3.dp, 8.dp, 3.dp, 0.dp), 14f) }
                    Column(Modifier.weight(1f).tap(onClick = on::newFolder), horizontalAlignment = Alignment.CenterHorizontally) { Dashed(62.dp, 48.dp); Label("New", Modifier.padding(3.dp, 8.dp, 3.dp, 0.dp), 14f) }
                }
            }
        },
        last = { q ->
            if (!p.from) {
                items(ui.fresh.filter { it.name.contains(q, true) }, { "new/" + it.id }) { l -> Row(Modifier.padding(start = 40.dp, end = 20.dp).padding(vertical = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Folder(l.color, 4.6.dp, emptyList()); Words(l.name, if (l.path.isEmpty()) "Tidy will create it" else "New, in " + com.chimezie.tidy.core.trail(l.path.substringBeforeLast('/', ""))); Choose(l.name) { on.chooseFolder(l.id) } } }
                if (q.isNotEmpty() && ui.spots.orEmpty().none { it.look.name.equals(q, true) } && ui.fresh.none { it.name.equals(q, true) }) item("make") { Row3(Modifier.padding(horizontal = 20.dp).tap { on.makeFolder(q) }, 11.dp) { Dashed(50.dp, 39.dp); Words("Create “$q”", "A new folder in ${p.base}") } }
            } else if (q.isNotEmpty() && ui.spots.orEmpty().none { it.all > 0 && it.look.name.contains(q, true) }) item("none") { Sub("No folder has that name", Modifier.padding(20.dp, 14.dp)) }
        },
        end = { s -> Choose(s.look.name) { choose(s.look.id) } }, leaf = { f, m -> Glance(f, m, on) })
}

@Composable
private fun Choose(name: String, go: () -> Unit) = Box(Modifier.height(40.dp).semantics { contentDescription = "Choose $name" }.tap(onClick = go).background(c.fill, RoundedCornerShape(20.dp)), Alignment.Center) { T("Choose", Modifier.padding(horizontal = 14.dp), 15.sp, 600) }

/** Ticking files anywhere on the phone, or whole folders at once. */
@Composable
fun FilesPage(ui: Ui, on: Do) {
    val n = ui.picked.size
    val counts = remember(ui.picked) { HashMap<String, Int>().apply { for (p in ui.picked) { var d = p.substringBeforeLast('/', ""); while (d.isNotEmpty()) { merge(d, 1, Int::plus); d = d.substringBeforeLast('/', "") } } } }
    fun ticked(s: SpotUi) = counts[ui.root + "/" + s.path] ?: 0
    @Composable fun file(f: FileItem, m: Modifier) { val o = f.path in ui.picked; Row(m.fillMaxWidth().tap(sink = .99f) { on.togglePick(f) }.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }) { Thumb(f, Modifier.size(42.dp, 50.dp)) }; Words(f.name, Sizes.text(f.size), weight = 500); Check(o, "Pick ${f.name}") { on.togglePick(f) } } }
    val hits = ui.hits.filter { !com.chimezie.tidy.core.isWhatsApp(it.path) }
    TreePage(ui, on, "Pick files", "Find a file or folder", 300, { it.all > 0 }, on::search,
        last = { q -> if (q.isNotEmpty()) { if (hits.isNotEmpty()) item("files") { T("Files", Modifier.padding(20.dp, 22.dp, 20.dp, 4.dp), 19.sp, 600) }; items(hits, { "h/" + it.path }) { f -> file(f, Modifier.padding(horizontal = 20.dp)) } } },
        end = { s -> val k = ticked(s); if (k in 1 until s.all) Sub("$k ticked"); Check(k > 0 && k >= s.all, "Pick everything in ${s.look.name}") { on.tickFolder(s.path, k < s.all) } }, leaf = { f, m -> file(f, m) },
        bottom = { b -> BottomGlass(b) { Floating(if (n == 0) "Tick some files" else "Use ${files(n)}", enabled = n > 0, onClick = on::useFiles) } })
}

/** Every ending on the phone. Pick one or a few, then see where those files are. */
@Composable
fun TypesPage(ui: Ui, on: Do) {
    val all = ui.types; val sel = all.orEmpty().filter { it.ext in ui.typed }; val n = sel.sumOf { it.files }
    Page(on::back, "Sort by type", "Finds them in every folder.", if (sel.isEmpty()) "Pick a type" else "Show ${files(n)}", sel.isNotEmpty(), on::showTypes) {
        if (all == null) item { Sub("Looking…", Modifier.padding(top = 10.dp)) }
        val kinds = all.orEmpty().groupBy { it.kind }.toList().sortedByDescending { (_, l) -> l.sumOf { it.files } }
        for ((k, l) in kinds) {
            item("k/$k") { Head(k.label, 22.dp) }
            items(l, { it.ext }) { t -> val o = t.ext in ui.typed
                Row3(Modifier.semantics { stateDescription = if (o) "Selected" else "Not selected" }.tap(sink = .99f) { on.pickType(t.ext) }, 9.dp) { PaperCard(k.paper, 36.dp, 44.dp, 7.dp, 8.dp); Words(".${t.ext}", "${files(t.files)} in ${files(t.folders, "folder")}, ${Sizes.text(t.bytes)}"); Check(o, "Pick .${t.ext}") { on.pickType(t.ext) } }
            }
        }
    }
}

/** Where a folder sits, so two with the same name can be told apart. */
private fun within(dir: String, root: String) = dir.removePrefix(root).trim('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "Phone storage" else "In " + it.split("/").joinToString(", ") { p -> placeName(p) } }

@Composable
fun FoundPage(ui: Ui, on: Do) {
    val all = ui.found.orEmpty(); val n = all.count { it.path in ui.picked }; val by = all.groupBy { it.folder }.toList().sortedByDescending { it.second.size }
    var open by remember { mutableStateOf(if (by.size == 1) setOf(by[0].first) else emptySet()) }
    Page(on::back, "${"%,d".format(all.size)} ${ui.typed.sorted().joinToString(", ") { ".$it" }}", "Untick anything that should stay.", if (n == 0) "Tick some files" else "Move ${files(n)}", n > 0, on::moveFound, second = if (n > 0) "Delete" to on::deleteFound else null) {
        for ((dir, l) in by) {
            val k = l.count { it.path in ui.picked }; val o = dir in open
            item("d/$dir") {
                Row3(Modifier.semantics { stateDescription = if (o) "Open" else "Closed" }.tap(sink = .99f) { open = if (o) open - dir else open + dir }, 10.dp, line = !o) {
                    val turn by animateFloatAsState(if (o) 90f else 0f, spring(.7f, 500f), label = "open")
                    Icon(Ic.NEXT, 18.dp, c.ink, 2.2f, Modifier.rotate(turn)); Words(placeName(dir), "${within(dir, ui.root)}, " + if (dir in ui.filedIn) "already sorted" else if (k in 1 until l.size) "$k of ${l.size}" else files(l.size)); Check(k == l.size, "Pick everything in ${placeName(dir)}") { on.tick(l, k < l.size) }
                }
            }
            if (o) items(l.take(400), { it.path }) { f -> val t = f.path in ui.picked
                Row(Modifier.animateItem().fillMaxWidth().tap(sink = .99f) { on.togglePick(f) }.padding(start = 32.dp).padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }) { Thumb(f, Modifier.size(42.dp, 50.dp)) }; Words(shownName(f), Sizes.text(f.size), weight = 500); Check(t, "Pick ${f.name}") { on.togglePick(f) } }
            }
        }
    }
}

@Composable
fun EmptyPage(ui: Ui, on: Do) {
    val all = ui.empties; val sel = all.orEmpty().filter { it.path !in ui.spared }; val n = sel.sumOf { it.inside + 1 }
    Page(on::back, if (all == null) "Looking…" else if (all.isEmpty()) "No empty folders" else files(all.sumOf { it.inside + 1 }, "empty folder"), if (all.isNullOrEmpty()) null else "Nothing is in them, not even hidden files.", if (all.isNullOrEmpty()) null else if (n == 0) "Tick some folders" else "Remove ${files(n, "folder")}", n > 0, on::clearEmpties) {
        if (!all.isNullOrEmpty()) {
            item("all") { Row(Modifier.fillMaxWidth().tap(sink = .99f) { on.spare(null) }, verticalAlignment = Alignment.CenterVertically) { T(if (ui.spared.isEmpty()) "Untick all" else "Tick all", Modifier.weight(1f), weight = 600); Check(ui.spared.isEmpty(), "Tick all") { on.spare(null) } } }
            items(all, { it.path }) { x -> val o = x.path !in ui.spared; Row3(Modifier.animateItem().tap(sink = .99f) { on.spare(x.path) }, 10.dp) { Folder(x.look.color, 5.dp, emptyList()); Words(x.look.name, x.path.substringBeforeLast('/', "").let { p -> if (p.isEmpty()) "Phone storage" else p.replace("/", ", ") } + if (x.inside > 0) ", ${x.inside} more inside" else ""); Check(o, "Tick ${x.look.name}") { on.spare(x.path) } } }
        }
    }
}

@Composable
fun MergePage(ui: Ui, on: Do) {
    var q by remember { mutableStateOf("") }
    val n = ui.marked.size
    Page(on::back, "Merge folders", "Tick the ones to combine.", if (n < 2) "Pick at least two folders" else "Merge ${files(n, "folder")}", n >= 2, on::merge) {
        item { if (ui.spots == null) Sub("Looking…") else if (ui.spots.size > 6 || q.isNotEmpty()) Filter(q, "Find a folder") { q = it } }
        items(ui.spots.orEmpty().like(q), { it.path }) { s -> SpotRow(s, Modifier.tap(sink = .99f) { on.mark(s.look.id) }, s.all) { Check(s.look.id in ui.marked, "Mark ${s.look.name}") { on.mark(s.look.id) } } }
    }
}

/** Off until the person sets it up, because moving these files breaks them inside WhatsApp. */
@Composable
fun WhatsAppPage(ui: Ui, on: Do) = Page(on::back, "WhatsApp", if (ui.chats.none { it.on }) "Left alone until you choose something." else "New files are copied when you sort.".let { if (Switch.WHATSAPP in ui.switches) it else it.replace("copied", "moved") }) {
    item {
        Column(Modifier.padding(top = 6.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 16.dp)) {
            T("Why it’s off", weight = 600)
            Sub("WhatsApp opens photos and videos from its own folders. If they move, they stop opening in your chats. Tidy can make copies instead, which use extra space.", Modifier.padding(top = 4.dp), lines = 6)
        }
        Head("What to copy".let { if (Switch.WHATSAPP in ui.switches) it else "What to move" }, 28.dp)
    }
    items(ui.chats, { it.kind }) { x ->
        val name = if (x.kind == Kind.MUSIC) "Audio" else x.kind.label
        Row3(pad = 11.dp) { Row(Modifier.weight(1f).semantics { contentDescription = "Choose a folder for $name" }.tap { on.chatFolder(x.kind) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Folder(x.to.color, 5.6.dp, if (x.on) x.to.papers else emptyList()); Words(name, "To ${x.to.name}") }; Toggle(x.on, name) { on.chat(x.kind) } }
    }
    item {
        Head("Keep it safe", 28.dp); val o = Switch.WHATSAPP in ui.switches
        Row3(Modifier.tap(sink = 1f) { on.switch(Switch.WHATSAPP) }) { Words("Copy, don’t move", if (o) "Chats still open every file" else "Moved files won’t open in chats"); Toggle(o, "Copy, don’t move") { on.switch(Switch.WHATSAPP) } }
    }
}
