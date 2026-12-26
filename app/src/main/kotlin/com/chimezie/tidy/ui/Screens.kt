package com.chimezie.tidy.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.RowScope
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Names
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.Special
import com.chimezie.tidy.core.Why
import kotlinx.coroutines.launch

internal fun files(n: Int, one: String = "file") = "%,d %s".format(n, if (n == 1) one else one + "s")
private val Gray = Color(0xFF8A8A96)

// ---------- Setup

@Composable
fun Welcome(on: Do) = Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 20.dp)) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).heightIn(min = 300.dp)) {
        val x = (maxWidth - 350.dp) / 2; val y = maxHeight - 440.dp
        @Composable fun loose(k: Paper, dx: Float, dy: Float, w: Float, h: Float, em: Float, r: Float) =
            Box(Modifier.offset(x + dx.dp, y + dy.dp).rotate(r).softShadow(12.dp, Color(0x33000000), 24.dp)) { PaperCard(k, w.dp, h.dp, em.dp, 12.dp) }
        loose(Paper.IMG, 0f, 66f, 78f, 94f, 15f, -14f); loose(Paper.DOC, 244f, 54f, 74f, 90f, 14f, 12f); loose(Paper.VID, 130f, 34f, 62f, 74f, 12f, 4f)
        Folder(Blue, 18.dp, listOf(Paper.DOC, Paper.IMG, Paper.AUD), Modifier.offset(x + 85.dp, y + 148.dp), Ic.SORT, open = true)
    }
    T("Every file in the right folder", size = 40.sp, weight = 700, lines = 3, tight = true)
    T("See what moves first. Undo it any time.", Modifier.padding(top = 14.dp), 17.sp, color = c.mute, lines = 2)
    Gap(72.dp)
    Main("Get started") { on.go(Screen.ACCESS) }
}

@Composable
fun Access(on: Do) = Box(Modifier.fillMaxSize()) {
    Page("", on::back, "Allow access to your files", "Turn on access for Tidy, then come back.") {
        item {
            @Composable fun point(ic: Ic, a: String, b: String) = Row3(pad = 16.dp, gap = 16.dp) { Icon(ic, 26.dp); Words(a, b) }
            point(Ic.LOCK, "Your files stay on this phone", "No account, and nothing is uploaded")
            point(Ic.REDO, "Every move can be undone", "For 30 days, one file or a whole sort")
            point(Ic.TRASH, "Nothing is deleted without asking", "Deleted files wait in Trash first")
        }
    }
    Main("Open settings", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp)) { on.access() }
}

@Composable
fun Pick(ui: Ui, on: Do) {
    val n = ui.sources.count { it.picked && it.id != "whatsapp" }
    Page("", on::back, "Which folders get messy?", "Tidy only looks in the ones you tick.", if (n == 0) "Pick at least one folder" else "Look through ${files(n, "folder")}", n > 0, on::pickDone) {
        items(ui.sources.filter { it.id != "whatsapp" }, { it.id }) { s -> Row3(pad = 11.dp) { Folder(s.look.color, 5.6.dp, s.look.papers); Words(s.look.name, s.sub); Check(s.picked, "Include ${s.look.name}") { on.pickSource(s.id) } } }
        item { Row(Modifier.height(60.dp).tap(onClick = on::addSource), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.PLUS); T("Choose another folder", weight = 600) } }
    }
}

// ---------- Home and its tabs

@Composable
fun Tabbed(ui: Ui, on: Do, bar: (@Composable RowScope.() -> Unit)? = null, content: @Composable (Modifier) -> Unit) {
    val b = rememberBackdrop()
    Box(Modifier.fillMaxSize()) {
        content(Modifier.fillMaxSize().behindGlass(b).background(c.bg))
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 14.dp).fillMaxWidth().height(68.dp).glass(b, 34.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bar != null) bar() else for ((s, ic, label) in listOf(Triple(Screen.HOME, Ic.FOLDER, "Folders"), Triple(Screen.INBOX, Ic.TRAY, "Unsorted"), Triple(Screen.RULES, Ic.RULES, "Rules"), Triple(Screen.HISTORY, Ic.HISTORY, "History"))) {
                val here = ui.screen == s; val col = if (here) c.ink else c.mute
                Column(Modifier.weight(1f).fillMaxHeight().semantics { if (here) stateDescription = "Selected" }.tap(sink = .92f) { on.go(s) }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Icon(ic, 24.dp, col, fill = if (here) .18f else 0f); T(label, size = 13.sp, weight = 600, color = col)
                }
            }
        }
    }
}

private val tabPad = PaddingValues(20.dp, 24.dp, 20.dp, 120.dp)

@Composable
fun Home(ui: Ui, on: Do) = Tabbed(ui, on) { m ->
    val shown = ui.sources.filter { it.picked }
    val total = shown.sumOf { it.count }
    val full = shown.filter { it.count > 0 || it.id == ui.opening }.sortedByDescending { it.count }; val clear = shown - full.toSet()
    var open by rememberSaveable { mutableStateOf(false) }
    LazyColumn(m.statusBarsPadding(), contentPadding = tabPad) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(if (ui.busy && total == 0) "Looking…" else if (total == 0) (if (ui.inbox.isEmpty()) "All sorted" else "Almost sorted") else "${files(total)} to sort", Modifier.weight(1f).padding(end = 10.dp), 34f)
                Round(Ic.SEARCH, "Search files") { on.go(Screen.SEARCH) }; Spacer(Modifier.width(8.dp)); Round(Ic.GEAR, "Settings") { on.go(Screen.SETTINGS) }
            }
        }
        if (!ui.access) item {
            Column(Modifier.padding(top = 24.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(20.dp, 18.dp)) {
                T("File access is off", weight = 600); Sub("Sorting is paused until it’s back on.", Modifier.padding(top = 2.dp, bottom = 14.dp)); Pill("Turn on access", true, pad = 20.dp, height = 46.dp) { on.access() }
            }
        }
        if (ui.access && ui.inbox.isNotEmpty()) item("waiting") {
            Row(Modifier.padding(top = 22.dp).fillMaxWidth().tap { on.go(Screen.INBOX) }.background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.TRAY, 24.dp); Words("${files(ui.inbox.size)} unsorted", "No rule matched them"); Icon(Ic.NEXT, 18.dp, c.mute) }
        }
        // Only folders with something to do get a big tile. The rest fold into one line.
        items(full.chunked(2), { it[0].id }) { pair ->
            Row(Modifier.padding(top = 34.dp).alpha(if (ui.access) 1f else .45f), Arrangement.spacedBy(18.dp)) {
                for (s in pair) BoxWithConstraints(Modifier.weight(1f).tap(enabled = ui.access && s.count > 0) { on.openSource(s.id) }) {
                    val u = maxWidth / 10
                    Column { Folder(s.look.color, u, if (s.count == 0) emptyList() else s.look.papers, icon = s.look.icon, open = ui.opening == s.id); T(s.look.name, Modifier.padding(top = 12.dp), 17.sp, 600); Sub(s.sub) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (ui.access && clear.isNotEmpty()) item("clear") {
            val turn by animateFloatAsState(if (open) 90f else 0f, spring(.7f, 500f), label = "open")
            Column(Modifier.padding(top = if (full.isEmpty()) 14.dp else 24.dp).animateContentSize(spring(.85f, 500f))) {
                Row3(Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" }.tap { open = !open }, 14.dp, line = !open) {
                    Box(Modifier.size(24.dp), Alignment.Center) { if (ui.busy) Icon(Ic.CLOCK, 22.dp, c.mute) else Icon(Ic.CHECK, 22.dp, Color(0xFF2EA66B), 2.6f) }
                    Words(if (ui.busy && total == 0) "Checking ${files(clear.size, "folder")}" else "${files(clear.size, "folder")} sorted", if (ui.busy && total == 0) "This takes a moment" else if (open) "Tap one to move its files" else "Nothing to do in ${if (clear.size == 1) "it" else "these"}")
                    Icon(Ic.NEXT, 18.dp, c.mute, modifier = Modifier.rotate(turn))
                }
                if (open) for (row in clear.chunked(4)) Row(Modifier.padding(top = 10.dp, bottom = 8.dp)) {
                    for (s in row) Column(Modifier.weight(1f).semantics { contentDescription = "Move files from ${s.look.name}" }.tap { on.moveFrom(s.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Folder(s.look.color, 6.4.dp, emptyList()); Label(s.look.name, Modifier.padding(3.dp, 7.dp, 3.dp, 0.dp), 14f) }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item {
            Head("Sort by what’s inside", 30.dp)
            Row3(Modifier.tap(ui.access) { on.go(Screen.GENRES) }, 12.dp) { Folder(Color(0xFFFF4F8B), 5.6.dp, List(3) { Paper.AUD }); Words("Songs by genre", when (ui.songs) { null -> "Looking…"; 0 -> "All sorted"; else -> files(ui.songs, "song") }); Icon(Ic.NEXT, 18.dp, c.mute) }
            Row3(Modifier.tap(ui.access) { on.go(Screen.MEMES) }, 12.dp) { Folder(Color(0xFFF2A900), 5.6.dp, listOf(Paper.MEME1, Paper.MEME3, Paper.MEME2)); Words("Memes", ui.memeSummary.ifEmpty { "Looking…" }); Icon(Ic.NEXT, 18.dp, c.mute) }
            Row3(Modifier.tap(ui.access) { on.go(Screen.TYPES) }, 12.dp) { Folder(Color(0xFF0FA897), 5.6.dp, listOf(Paper.APK, Paper.VID, Paper.DOC)); Words("Sort by type", "Every .mp4, .pdf, .apk and more"); Icon(Ic.NEXT, 18.dp, c.mute) }
            Head("Move and merge", 32.dp)
            Row3(Modifier.tap(ui.access, onClick = on::moveFiles), 12.dp) { Folder(Blue, 5.6.dp, listOf(Paper.DOC, Paper.IMG, Paper.AUD)); Words("Move files", "From one folder to another"); Icon(Ic.NEXT, 18.dp, c.mute) }
            Row3(Modifier.tap(ui.access) { on.go(Screen.MERGE) }, 12.dp) { Folder(Color(0xFF7A4DFF), 5.6.dp, List(3) { Paper.DOC }); Words("Merge folders", "Turn several into one"); Icon(Ic.NEXT, 18.dp, c.mute) }
            Head("Free up space", 32.dp)
            val d = ui.dupes?.flatMap { it.gone }; val undecided = ui.dupes?.count { it.keep == null } ?: 0
            Row3(Modifier.tap(ui.access && !ui.dupes.isNullOrEmpty()) { on.go(Screen.DUPES) }) {
                Words(when { d == null -> "Duplicates"; d.isEmpty() && undecided == 0 -> "No duplicates"; d.isEmpty() -> files(undecided, "look-alike"); else -> files(d.size, "duplicate") }, if (d == null) "Looking…" else if (d.isEmpty() && undecided == 0) "Nothing is saved twice" else if (d.isEmpty()) "For you to decide" else "Best version already picked", weight = 500)
                if (!d.isNullOrEmpty()) T(Sizes.text(d.sumOf { it.size }), weight = 600)
            }
            Row3(Modifier.tap(ui.access && !ui.large.isNullOrEmpty()) { on.go(Screen.LARGE) }) {
                Words(when { ui.large == null -> "Large files"; ui.large.isEmpty() -> "No large files"; else -> files(ui.large.size, "large file") }, if (ui.large == null) "Looking…" else if (ui.large.isEmpty()) "Nothing big and old" else "Older than 6 months", weight = 500)
                if (!ui.large.isNullOrEmpty()) T(Sizes.text(ui.large.sumOf { it.size }), weight = 600)
            }
            val bare = ui.empties?.sumOf { it.inside + 1 }
            Row3(Modifier.tap(ui.access && !ui.empties.isNullOrEmpty()) { on.go(Screen.EMPTY) }, line = false) { Words(if (bare == null) "Empty folders" else if (bare == 0) "No empty folders" else files(bare, "empty folder"), if (bare == null) "Looking…" else if (bare == 0) "Nothing to clear out" else "Remove them all at once", weight = 500); if (bare != null && bare > 0) Icon(Ic.NEXT, 18.dp, c.mute) }
        }
    }
}

private val Fling = CubicBezierEasing(.5f, 0f, .6f, 1f)

@Composable
fun Inbox(ui: Ui, on: Do) = if (ui.single && ui.inbox.isNotEmpty()) InboxCards(ui, on) else InboxList(ui, on)

/** What just happened, with its Undo, or a hint when nothing has. */
@Composable
private fun RowScope.Said(ui: Ui, on: Do, hint: String) {
    val t = ui.toast
    if (t == null) { T(hint, Modifier.weight(1f), color = c.mute); return }
    T(t.text, Modifier.weight(1f, false), weight = 600)
    if (t.undo) Box(Modifier.height(44.dp).tap(onClick = on::undoToast).padding(horizontal = 14.dp), Alignment.Center) { T("Undo", weight = 700, color = if (c.dark) Color(0xFF8FA8FF) else Blue) }
}

/** Every file no rule wanted. Tick some, then move or delete them together. */
@Composable
private fun InboxList(ui: Ui, on: Do) {
    var only by remember { mutableStateOf<Kind?>(null) }
    val kinds = ui.inbox.groupingBy { it.kind }.eachCount().toList().sortedByDescending { it.second }
    val kind = only?.takeIf { k -> kinds.any { it.first == k } }
    val list = if (kind == null) ui.inbox else ui.inbox.filter { it.kind == kind }
    val picked = ui.inbox.filter { it.path in ui.picked }; val n = picked.size
    val bar: (@Composable RowScope.() -> Unit)? = if (n == 0) null else ({
        Box(Modifier.size(56.dp).semantics { contentDescription = "Clear ticks" }.tap(sink = .9f) { on.tick(ui.inbox, false) }, Alignment.Center) { Icon(Ic.CLOSE, 22.dp) }
        Row(Modifier.weight(1f).height(56.dp).tap(onClick = on::deleteTicked), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Ic.TRASH, 22.dp); T("Delete", weight = 600) }
        Box(Modifier.weight(1.35f).height(56.dp).tap(onClick = on::moveTicked).background(c.ink, CircleShape), Alignment.Center) { T("Move ${"%,d".format(n)}", size = 17.sp, weight = 600, color = c.bg) }
    })
    Tabbed(ui, on, bar) { m ->
        Column(m.statusBarsPadding()) {
            Column(Modifier.padding(20.dp, 24.dp, 20.dp, 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Title(if (ui.inbox.isEmpty()) "Nothing to place" else "${"%,d".format(ui.inbox.size)} unsorted", Modifier.weight(1f), 34f); if (ui.inbox.isNotEmpty()) Round(Ic.CARD, "One at a time") { on.inboxView() } }
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { Said(ui, on, if (ui.inbox.isEmpty()) "Files that match no rule wait here." else "Tick files to move or delete them.") }
                if (ui.inbox.isEmpty() && ui.filed > 0) { Gap(14.dp); Soft("Undo last ${ui.filed}", height = 52.dp) { on.undoInbox() } }
            }
            if (ui.inbox.isNotEmpty()) {
                if (kinds.size > 1) Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) { Pill("All ${ui.inbox.size}", kind == null, pad = 14.dp) { only = null }; for ((k, q) in kinds) Pill("${k.label} $q", kind == k, pad = 14.dp) { only = k } }
                val every = list.all { it.path in ui.picked }
                Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().tap(sink = .99f) { on.tick(list, !every) }.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { T(if (every) "Untick all" else if (kind == null) "Tick all" else "Tick all ${files(list.size)}", Modifier.weight(1f), weight = 600); Check(every, "Tick all") { on.tick(list, !every) } }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 130.dp)) {
                    items(list, { it.path }) { f ->
                        val o = f.path in ui.picked
                        Row3(Modifier.animateItem().semantics { stateDescription = if (o) "Selected" else "Not selected" }.tap(sink = .99f) { on.tick(listOf(f), !o) }, 10.dp) {
                            Box(Modifier.semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }) {
                                Thumb(f, Modifier.size(56.dp, 64.dp), 12.dp, 10.dp)
                                if (f.kind == Kind.MUSIC || f.kind == Kind.IMAGE) Box(Modifier.align(Alignment.Center).size(30.dp).background(Color(0xD90C0C10), CircleShape), Alignment.Center) { Icon(if (f.kind == Kind.MUSIC) Ic.PLAY else Ic.EYE, 16.dp, Color.White) }
                            }
                            Column(Modifier.weight(1f)) { T(shownName(f), weight = 600, lines = 2); Sub("${Sizes.text(f.size)}, in ${placeName(f.folder)}") }
                            Check(o, "Tick ${f.name}") { on.tick(listOf(f), !o) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxCards(ui: Ui, on: Do) = Tabbed(ui, on) { m ->
    val f = ui.inbox.first(); val n = ui.inbox.size
    Column(m.statusBarsPadding().padding(20.dp, 24.dp, 20.dp, 96.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Where does this go?", Modifier.weight(1f).padding(end = 10.dp), 34f); Round(Ic.LIST, "Show as a list") { on.inboxView() } }
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { Said(ui, on, "${"%,d".format(n)} left. Tap a folder to move it there.") }
        var hot by remember { mutableIntStateOf(-1) }
        val like = ui.inbox.count { it.ext == f.ext }; val spots = ui.bins.size + 1
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val h = minOf(290.dp, maxHeight - 34.dp - 96.dp - (if (f.ext.isEmpty()) 0.dp else 76.dp) - 60.dp).coerceAtLeast(150.dp)
            val step = with(LocalDensity.current) { (maxWidth / spots).toPx() }
            val fall = with(LocalDensity.current) { (h * .85f).toPx() }; val near = with(LocalDensity.current) { 80.dp.toPx() }
            Column(Modifier.fillMaxSize(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    if (n > 1) Box(Modifier.size(236.dp, h).rotate(4f).background(c.fill, RoundedCornerShape(28.dp)))
                    key(f.path) { DragCard(f, h, spots, step, fall, near, { hot = it }, on) }
                }
                Row(Modifier.fillMaxWidth()) {
                    ui.bins.forEachIndexed { i, b ->
                        Column(Modifier.weight(1f).semantics { contentDescription = "Move to ${b.name}" }.tap { on.file(i) }, horizontalAlignment = Alignment.CenterHorizontally) { Folder(b.color, 7.dp, b.papers, open = hot == i); Label(b.name, Modifier.padding(top = 8.dp, start = 3.dp, end = 3.dp)) }
                    }
                    Column(Modifier.weight(1f).semantics { contentDescription = "Move to another folder" }.tap { on.file(ui.bins.size) }, horizontalAlignment = Alignment.CenterHorizontally) { Dashed(70.dp, 55.dp, hot == ui.bins.size); Label("Other", Modifier.padding(top = 8.dp)) }
                }
                if (f.ext.isNotEmpty()) Row(Modifier.fillMaxWidth().tap(sink = 1f, onClick = on::alike).background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 9.dp, 16.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) { val a = if (like > 1) "Move all $like .${f.ext} files" else "Always move .${f.ext} files"; Words(a, "And remember for next time"); Toggle(ui.alike, a, on::alike) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("Delete", Modifier.weight(1f), 50.dp, on::deleteTop); Soft("Skip", Modifier.weight(1f), 50.dp, on::skip) }
            }
        }
    }
}

/** An empty folder outline: somewhere the person picks. */
@Composable
internal fun Dashed(w: Dp, h: Dp, on: Boolean = false, icon: Ic = Ic.PLUS) {
    val m = if (on) Blue else c.mute
    Box(Modifier.padding(top = 4.dp).size(w, h).drawBehind { drawRoundRect(m, cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))) }, Alignment.Center) { Icon(icon, 24.dp, if (on) Blue else c.ink) }
}

@Composable
private fun DragCard(f: FileItem, h: Dp, bins: Int, step: Float, fall: Float, near: Float, hot: (Int) -> Unit, on: Do) {
    val x = remember { Animatable(0f) }; val y = remember { Animatable(0f) }; val out = remember { Animatable(0f) }
    val scope = rememberCoroutineScope(); val act by rememberUpdatedState(on)
    val wide = with(LocalDensity.current) { 236.dp.toPx() }; val tall = with(LocalDensity.current) { h.toPx() }
    Column(
        // Touch is read where the card started, so tilting it never bends the drag. The folder under the finger is the one that gets the file.
        Modifier.size(236.dp, h).pointerInput(bins, step, tall) {
            var at = Offset.Zero; var finger = Offset.Zero; var over = -1
            fun bin() = if (bins > 0 && (finger.y > tall || at.y > near)) ((finger.x - wide / 2) / step + (bins - 1) / 2f).roundToInt().coerceIn(0, bins - 1) else -1
            detectDragGestures(
                onDragStart = { finger = it; at = Offset(x.value, y.value); over = -1 },
                onDragEnd = {
                    val b = bin(); hot(-1)
                    scope.launch {
                        if (b < 0) { launch { x.animateTo(0f, spring(.55f, 500f)) }; y.animateTo(0f, spring(.55f, 500f)) }
                        else { launch { x.animateTo((b - (bins - 1) / 2f) * step, tween(260, easing = Fling)) }; launch { y.animateTo(fall, tween(260, easing = Fling)) }; out.animateTo(1f, tween(260, easing = Fling)); act.file(b); delay(900); x.snapTo(0f); y.snapTo(0f); out.snapTo(0f) }
                    }
                },
                onDragCancel = { hot(-1); scope.launch { launch { x.animateTo(0f) }; y.animateTo(0f) } },
            ) { ch, d ->
                ch.consume(); at += d; finger = ch.position
                val to = at; scope.launch { x.snapTo(to.x); y.snapTo(to.y) }
                bin().let { if (it != over) { over = it; hot(it) } }
            }
        }.graphicsLayer {
            translationX = x.value; translationY = y.value; rotationZ = x.value / 40f + 12f * out.value
            scaleX = 1f - .86f * out.value; scaleY = scaleX; alpha = 1f - .8f * out.value
        }.softShadow(28.dp, c.shadow).background(if (c.dark) Color(0xFF26262D) else Color.White, RoundedCornerShape(28.dp)).border(1.dp, c.line, RoundedCornerShape(28.dp)).padding(14.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Look inside" }.tap(sink = .98f) { act.peek(f) }) {
            Thumb(f, Modifier.fillMaxSize(), 16.dp, if (h < 230.dp) 22.dp else 30.dp)
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).size(44.dp).background(Color(0xE60C0C10), CircleShape), Alignment.Center) { Icon(if (f.kind == Kind.MUSIC) Ic.PLAY else Ic.EYE, 22.dp, Color.White) }
        }
        T(shownName(f), Modifier.padding(top = 12.dp), weight = 600); Sub("${Sizes.text(f.size)}, in ${placeName(f.folder)}")
    }
}

@Composable
fun Rules(ui: Ui, on: Do, look: (String) -> Look) = Tabbed(ui, on) { m ->
    LazyColumn(m.statusBarsPadding(), contentPadding = tabPad) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title("Rules", Modifier.weight(1f), 34f)
                Row(Modifier.height(48.dp).tap { on.editRule(null) }.background(c.ink, CircleShape).padding(14.dp, 0.dp, 20.dp, 0.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Ic.PLUS, 20.dp, c.bg, 2.4f); T("New rule", weight = 600, color = c.bg) }
            }
            T("When two rules match, the higher one wins.", Modifier.padding(top = 10.dp, bottom = 10.dp), color = c.mute)
        }
        itemsIndexed(ui.rules, { _, r -> r.id }) { i, r ->
            val l = look(r.dest); val from = "From ${ui.sources.firstOrNull { it.id == r.source }?.look?.name ?: "any folder"}"
            Row3(Modifier.animateItem(), 14.dp) {
                Folder(l.color, 5.6.dp, if (r.special == Special.MEME) listOf(Paper.MEME1, Paper.MEME2, Paper.MEME3) else l.papers, Modifier.alpha(if (r.enabled) 1f else .4f))
                Column(Modifier.weight(1f).tap { on.editRule(i) }) { T(r.title, weight = 600); Sub(if (r.special == Special.GENRE) "$from, by genre" else "$from to ${l.name}") }
                Toggle(r.enabled, r.title) { on.toggleRule(i) }
            }
        }
        item("file") { Row(Modifier.padding(top = 22.dp), Arrangement.spacedBy(10.dp)) { Soft("Export rules", Modifier.weight(1f), 52.dp, on::exportRules); Soft("Import rules", Modifier.weight(1f), 52.dp, on::importRules) } }
    }
}

@Composable
fun HistoryTab(ui: Ui, on: Do, look: (String) -> Look) = Tabbed(ui, on) { m ->
    LazyColumn(m.statusBarsPadding(), contentPadding = tabPad) {
        item { Title("History", size = 34f); T(if (ui.sessions.isEmpty()) "Sorts you run show up here." else "Undo any sort for 30 days.", Modifier.padding(top = 10.dp, bottom = 10.dp), color = c.mute) }
        items(ui.sessions, { it.id }) { s ->
            Row3(pad = 14.dp) {
                val l = look(s.source)
                Folder(l.color, 5.6.dp, l.papers)
                Column(Modifier.weight(1f).tap { on.openSession(s) }) { T(s.shown, weight = 600); Sub("${files(s.entries.count { it.act != Act.RENAME }.coerceAtLeast(1))}, ${ago(s.id, ui.now)}") }
                Soft(if (s.undone) "Redo" else "Undo", height = 44.dp) { on.undoSession(s) }
            }
        }
    }
}

internal val com.chimezie.tidy.core.Session.shown get() = if (undone) title.replace(Regex(" (sorted|moved|copied|merged|deleted|removed|filed|renamed|tidied)$"), " put back") else title

internal fun ago(then: Long, now: Long): String {
    val z = java.time.ZoneId.systemDefault()
    val a = java.time.Instant.ofEpochMilli(then).atZone(z); val b = java.time.Instant.ofEpochMilli(now).atZone(z)
    val days = java.time.temporal.ChronoUnit.DAYS.between(a.toLocalDate(), b.toLocalDate())
    fun f(p: String) = a.format(java.time.format.DateTimeFormatter.ofPattern(p, java.util.Locale.UK))
    return when { days <= 0L -> "today at ${f("HH:mm")}"; days == 1L -> "yesterday"; days < 7L -> f("EEEE"); else -> f("d MMMM") }
}

@Composable
fun SessionPage(ui: Ui, on: Do) {
    val s = ui.session ?: return
    Page("History", on::back, s.shown, "${files(s.entries.size)}, ${ago(s.id, ui.now)}", if (s.undone) "Do it again" else if (s.live == 1) "Put it back" else "Put all ${s.live} back", onAction = { on.undoSession(s) }) {
        itemsIndexed(s.entries) { i, e ->
            fun dir(p: String) = placeName(p.substringBeforeLast('/', ""))
            Row3(pad = 11.dp) {
                Thumb(FileItem(if (e.undone || e.act == Act.COPY) e.from else e.to, 0, 0), Modifier.size(40.dp, 48.dp))
                Words(e.name, when { e.undone -> "Back in ${dir(e.from)}"; e.act == Act.TRASH -> "${dir(e.from)} to Trash"; e.act == Act.RENAME -> "Now ${e.to.substringAfterLast('/')}"; e.act == Act.COPY -> "Copied to ${dir(e.to)}"; else -> "${dir(e.from)} to ${dir(e.to)}" }, weight = 500)
                Round(if (e.undone) Ic.CHECK else Ic.UNDO, if (e.undone) "Move again: ${e.name}" else "Put back: ${e.name}", 44.dp, 20.dp) { on.undoEntry(i) }
            }
        }
    }
}

// ---------- Sorting

@Composable
fun Preview(ui: Ui, on: Do) {
    val s = ui.preview ?: return
    val n = ui.groups.filter { it.on }.sumOf { it.count }; val all = ui.groups.sumOf { it.count }
    Page(s.look.name, on::back, "${files(all)}, ${files(ui.groups.size, "folder")}", if (ui.copies) "Copied, so your chats still open them." else "Untick anything you want left alone.", if (n > 0) (if (ui.copies) "Copy ${files(n)}" else "Sort ${files(n)}") else "Pick at least one folder", n > 0, on::sort,
        right = { Box(Modifier.height(56.dp).tap { on.go(Screen.RULES) }.padding(horizontal = 22.dp), Alignment.Center) { T("Edit rules", weight = 500) } }) {
        for (g in ui.groups) {
            item(g.look.id) {
                Row3(line = !g.open) {
                    Row(Modifier.weight(1f).semantics { stateDescription = if (g.open) "Expanded" else "Collapsed" }.tap { on.expand(g.look.id) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Folder(g.look.color, 6.dp, g.look.papers, open = g.open); Words(g.look.name, g.sub, size = 17f) }
                    Check(g.on, "Include ${g.look.name}") { on.toggleGroup(g.look.id) }
                }
            }
            if (g.open) {
                items(g.files.take(200), { g.look.id + it.path }) { f -> Row(Modifier.animateItem().fillMaxWidth().semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }.padding(start = 76.dp, bottom = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Thumb(f, Modifier.size(32.dp, 38.dp), 7.dp, 6.dp); Sub(f.name, Modifier.weight(1f)) } }
                item(g.look.id + "/end") { if (g.count > g.files.size.coerceAtMost(200)) T("and ${g.count - g.files.size.coerceAtMost(200)} more", Modifier.padding(start = 76.dp), 15.sp, 500); Row3(pad = 5.dp) {} }
            }
        }
    }
}

@Composable
private fun Targets(s: SortUi, full: Boolean, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.Center) {
    for (g in s.into.take(5)) Column(Modifier.width(70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Folder(g.look.color, 6.2.dp, if (full || g.open) g.look.papers else emptyList()); T(g.look.name, Modifier.padding(top = 8.dp), 14.sp, 500, align = TextAlign.Center); T("${g.count}", size = 14.sp, color = c.mute, mono = true)
    }
}

@Composable
fun Sorting(ui: Ui, on: Do, freeze: Float? = null) {
    val s = ui.sort ?: return
    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        val mid = maxHeight * .32f; val low = maxHeight * .72f
        Column(Modifier.fillMaxWidth().padding(top = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("%,d".format(s.moved), size = 76.sp, weight = 700, tight = true, mono = true)
            T("of ${files(s.total)} ${if (s.copied) "copied" else "moved"} and checked", color = c.mute)
        }
        Folder(s.look.color, 18.dp, s.look.papers.take(2), Modifier.align(Alignment.TopCenter).offset(y = mid), s.look.icon, open = true)
        val into = s.into.take(5)
        val clock = if (freeze == null) rememberInfiniteTransition(label = "fly").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "fly") else remember { mutableStateOf(freeze) }
        val across = with(LocalDensity.current) { 70.dp.toPx() }; val down = with(LocalDensity.current) { (low - mid - 10.dp).toPx() }; val hop = with(LocalDensity.current) { 70.dp.toPx() }
        if (into.isNotEmpty()) repeat(5) { i ->
            val g = i % into.size
            Box(Modifier.align(Alignment.TopCenter).offset(y = mid + 10.dp).graphicsLayer {
                val t = (clock.value + i * .19f) % 1f; val x = (g - (into.size - 1) / 2f) * across
                if (t < .12f) { val k = t / .12f; translationX = x * .1f * k; translationY = -hop * k; rotationZ = -8f * k; alpha = k }
                else { val k = Fling.transform((t - .12f) / .88f); translationX = x * (.1f + .9f * k); translationY = -hop + (down + hop) * k; rotationZ = -8f + 28f * k; scaleX = 1f - .58f * k; scaleY = scaleX; alpha = ((1f - k) / .12f).coerceAtMost(1f) }
            }.softShadow(8.dp, Color(0x33000000), 14.dp, 5.dp)) { PaperCard(into[g].look.papers[0], 60.dp, 72.dp, 12.dp, 8.dp) }
        }
        Targets(s, false, Modifier.offset(y = low))
        Soft("Stop", Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp).width(140.dp), 52.dp, on::stop)
    }
}

@Composable
fun Done(ui: Ui, on: Do) {
    val s = ui.sort ?: return
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding().padding(20.dp, 64.dp, 20.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Folder(s.look.color, 19.dp, emptyList(), mark = Ic.CHECK)
        Title(s.title, Modifier.padding(top = 34.dp), 34f, TextAlign.Center)
        T(if (s.failed > 0) "${files(s.moved)} done. ${s.failed} couldn’t be moved." else "${files(s.moved)} ${if (s.copied) "copied. Originals are still there." else "moved. Nothing was deleted."}", Modifier.padding(top = 8.dp), color = c.mute)
        Targets(s, true, Modifier.padding(top = 30.dp))
        if (s.canKeep) Row(Modifier.padding(top = 34.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(20.dp, 16.dp, 18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) { Words("Keep ${s.look.name.let { if (it == "Songs" || it == "Memes") it.lowercase() else it }} sorted", "New files will move by themselves"); Toggle(s.auto, "Keep ${s.look.name} sorted", on::keepSorted) }
        if (s.offer != null) Row(Modifier.padding(top = 34.dp).fillMaxWidth().tap(sink = 1f, onClick = on::saveOffer).background(c.fill, RoundedCornerShape(24.dp)).padding(20.dp, 16.dp, 18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) { T(if (s.offered) "Saved as a rule" else "Save this as a rule?", weight = 600); Sub(s.offer, lines = 2) }; Toggle(s.offered, "Save this as a rule", on::saveOffer)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("Undo", Modifier.weight(1f), 58.dp, on::undoSort); Main("Done", Modifier.weight(1f)) { on.go(Screen.HOME) } }
    }
}

@Composable
fun Stopped(ui: Ui, on: Do) {
    val s = ui.sort ?: return
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding().padding(20.dp, 64.dp, 20.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Folder(s.look.color, 19.dp, s.look.papers, mark = if (s.full) Ic.ALERT else Ic.PAUSE)
        Title(if (s.full) "Not enough space" else "Sorting stopped", Modifier.padding(top = 34.dp), 34f, TextAlign.Center)
        T(if (s.full && s.copied) "The copies already made are fine." else "Every file is safe.", Modifier.padding(top = 8.dp), color = c.mute)
        Box(Modifier.padding(top = 38.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(c.fill)) { Box(Modifier.fillMaxWidth(if (s.total == 0) 0f else s.moved / s.total.toFloat()).fillMaxHeight().background(s.look.color, CircleShape)) }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth()) { T("${s.moved} ${if (s.copied) "copied" else "moved"}", Modifier.weight(1f), 15.sp, 500); T("${s.total - s.moved} left", size = 15.sp, weight = 500) }
        Spacer(Modifier.weight(1f))
        Main(if (s.full) "Free up space" else "Continue sorting") { if (s.full) on.go(Screen.LARGE) else on.resume() }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Soft("Undo", Modifier.weight(1f), onClick = on::undoSort); Soft("Leave as is", Modifier.weight(1f)) { on.go(Screen.HOME) } }
    }
}

// ---------- Songs and memes

@Composable
fun GenresPage(ui: Ui, on: Do) {
    val n = ui.genres.filter { it.on }.sumOf { it.count }; val waiting = ui.artists.filter { it.genre == null }
    val songs = ui.genres.sumOf { it.count } + waiting.sumOf { it.songs }; val g = ui.genres.count { it.count > 0 }
    Page("Songs by genre", on::back, if (songs == 0) "No songs to sort" else if (g == 0) files(songs, "song") else "${files(songs, "song")}, ${files(g, "genre")}", ui.genreNote.ifEmpty { "Matched by artist. Tap to change folder." }, if (songs == 0) null else if (n > 0) "Sort ${files(n, "song")}" else "Pick at least one genre", n > 0, on::sort) {
        if (waiting.isNotEmpty()) item {
            Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().tap { on.go(Screen.ARTISTS) }.background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) { Words("${files(waiting.size, "artist")} ${if (waiting.size == 1) "needs" else "need"} a genre", "${files(waiting.sumOf { it.songs }, "song")} waiting"); Icon(Ic.NEXT, 18.dp) }
        }
        items(ui.genres, { it.look.name }) { x -> Row3 { Row(Modifier.weight(1f).tap { on.pickGenreFolder(x.look.name) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Folder(x.look.color, 6.dp, x.look.papers, Modifier.alpha(if (x.count == 0) .45f else 1f)); Words(x.look.name, x.sub, size = 17f) }; if (x.count > 0) Check(x.on, "Include ${x.look.name}") { on.toggleGroup(x.look.id) } } }
    }
}

@Composable
fun ArtistsPage(ui: Ui, on: Do) = Page("Songs by genre", on::back, if (ui.artists.any { it.genre == null }) "New artists" else "Every artist is set", "Pick once. Tidy remembers each artist.", "Done", onAction = { on.go(Screen.GENRES) }) {
    items(ui.artists, { it.name.orEmpty() }) { a -> Row3 { Folder(if (a.genre == null) Gray else a.color, 5.6.dp, List(3) { Paper.AUD }); Words(a.name ?: "No artist name", files(a.songs, "song")); Pill(a.genre ?: "Choose", a.genre == null) { on.chooseArtist(a) } } }
}

@Composable
fun MemesPage(ui: Ui, on: Do) {
    val list = if (ui.maybeTab) ui.maybe else ui.memes
    val n = ui.memes.count { it.on } + ui.maybe.count { it.on }
    val none = ui.memes.isEmpty() && ui.maybe.isEmpty()
    Page("Memes", on::back, if (none) (if (ui.busy) "Looking…" else "No memes to sort") else if (ui.maybeTab) "%,d to check".format(ui.maybe.size) else files(ui.memes.size, "likely meme"), if (none) null else if (ui.maybeTab) "Tap the ones that are memes." else "Tap any that aren’t memes.", if (none) null else if (n > 0) "Move ${"%,d".format(n)} to Memes" else "Pick some pictures", n > 0, on::sort) {
        if (!none) item { Row(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(6.dp)) { Pill("Likely ${ui.memes.size}", !ui.maybeTab) { on.memeTab(false) }; Pill("Not sure ${ui.maybe.size}", ui.maybeTab) { on.memeTab(true) } } }
        items(list.chunked(3), { it[0].item.path }) { row ->
            Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                for (m in row) {
                    val dim = !m.on && !ui.maybeTab; val z by animateFloatAsState(if (dim) .92f else 1f, spring(.55f, 500f), label = "pick")
                    Box(Modifier.weight(1f).height(132.dp).semantics { contentDescription = m.item.name; stateDescription = if (m.on) "Selected" else "Not selected" }.tap(sink = .95f) { on.toggleMeme(m) }.scale(z).alpha(if (dim) .45f else 1f)) {
                        Thumb(m.item, Modifier.fillMaxSize(), 18.dp, 20.dp, m.paper, !ui.maybeTab)
                        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(26.dp).background(if (m.on) Color.White else Color(0x40000000), RoundedCornerShape(9.dp)).border(2.dp, Color.White, RoundedCornerShape(9.dp)), Alignment.Center) { if (m.on) Icon(Ic.CHECK, 16.dp, Color(0xFF0C0C10), 3.2f) }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- Finding and clearing

@Composable
fun SearchPage(ui: Ui, on: Do) {
    val b = rememberBackdrop()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().behindGlass(b).background(c.bg).statusBarsPadding(), contentPadding = PaddingValues(20.dp, 144.dp, 20.dp, 40.dp)) {
            items(ui.hits, { it.path }) { f -> Row3(Modifier.tap { on.openFile(f) }, 11.dp) { Thumb(f, Modifier.size(40.dp, 48.dp)); Words(f.name, "In ${placeName(f.folder)}, ${Sizes.text(f.size)}", weight = 500) } }
            if (ui.hits.isEmpty() && ui.query.isNotBlank() && !ui.busy) item { T("No files match", Modifier.padding(top = 50.dp, bottom = 6.dp), 24.sp, 700); T("Try part of the name, or choose All.", color = c.mute) }
        }
        Column(Modifier.statusBarsPadding().padding(top = 12.dp)) {
            Row(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(56.dp).glass(b, 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).semantics { contentDescription = "Back" }.tap(sink = .9f, onClick = on::back), Alignment.Center) { Icon(Ic.BACK, 24.dp) }
                Field(ui.query, on::search, Modifier.weight(1f).padding(vertical = 17.dp), "Search files")
                if (ui.query.isNotEmpty()) Box(Modifier.size(52.dp, 56.dp).semantics { contentDescription = "Clear" }.tap(sink = .9f) { on.search("") }, Alignment.Center) { Icon(Ic.CLOSE, 20.dp) }
            }
            Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) { for (k in listOf(null, Kind.PDF, Kind.IMAGE, Kind.VIDEO, Kind.MUSIC, Kind.DOC, Kind.APP)) Pill(k?.label ?: "All", ui.filter == k, pad = 14.dp) { on.filter(k) } }
        }
    }
}

@Composable
fun DupesPage(ui: Ui, on: Do) {
    val all = ui.dupes.orEmpty(); val gone = all.flatMap { it.gone }
    val can = all.count { it.kept?.let { k -> Names.tidy(k.name) } != null }; val will = all.count { it.newName != null }
    Page("Duplicates", on::back, if (gone.isEmpty()) "Nothing to remove" else "Remove ${gone.size}, free ${Sizes.text(gone.sumOf { it.size })}", "Best ones are picked. Tap to compare.", if (gone.isEmpty()) "Nothing to remove" else "Accept all", gone.isNotEmpty(), on::acceptDupes) {
        if (can > 0) item { Row(Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) { Words("Tidy names", "Drops (1) or Copy from ${files(if (ui.tidyAll) will else can, "name")}"); Toggle(ui.tidyAll, "Tidy names", on::tidyAll) } }
        val at = all.withIndex().groupBy { (_, d) -> if (d.group.keep == null) 2 else if (d.group.identical) 1 else 0 }
        for ((k, title) in listOf(0 to "Better version found", 1 to "Identical copies", 2 to "You decide")) {
            val part = at[k] ?: continue
            item(title) { Head(title) }
            items(part, { it.value.group.versions[0].item.path }) { (i, d) ->
                val show = d.kept ?: d.group.versions[0].item; val new = d.newName
                Row3 {
                    Row(Modifier.weight(1f).tap { on.compare(i) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp, 58.dp)) { Thumb(show, Modifier.rotate(-7f).alpha(.55f).size(42.dp, 50.dp)); Thumb(show, Modifier.offset(13.dp, 7.dp).rotate(4f).border(2.dp, c.bg, RoundedCornerShape(10.dp)).size(42.dp, 50.dp)) }
                        Words(new ?: show.name, when { d.keep == null -> if (d.group.why == Why.EDITED) "One is edited, so both stay" else if (d.group.why == Why.BURST) "Taken moments apart" else "Keeping every version"; d.group.identical -> "Removing ${d.gone.size}, ${Sizes.text(d.gone.sumOf { it.size })}"; else -> "${d.group.versions[d.keep].quality}, from ${placeName(show.folder)}" }, extra = if (new != null) "Was ${show.name}" else null)
                    }
                    Check(d.keep != null, "Remove other versions of ${show.name}") { on.toggleDupe(i) }
                }
            }
        }
    }
}

/** The clean name this file will get, or null when it keeps the one it has. */
val DupeUi.newName: String? get() = if (tidy) kept?.let { Names.tidy(it.name) } else null

@Composable
fun LargePage(ui: Ui, on: Do) {
    val all = ui.large.orEmpty(); val sel = all.filter { it.path in ui.picked }; val top = all.maxOfOrNull { it.size } ?: 1L
    Page("Large files", on::back, if (all.isEmpty()) "No large files" else files(all.size, "large file"), if (all.isEmpty()) "Nothing big and old is left." else "Older than 6 months. Pick any to remove.", if (all.isEmpty()) null else if (sel.isEmpty()) "Pick files to remove" else "Remove ${sel.size}, free ${Sizes.text(sel.sumOf { it.size })}", sel.isNotEmpty(), on::removeLarge) {
        items(all, { it.path }) { f ->
            Row3(Modifier.animateItem(), 12.dp) {
                Thumb(f, Modifier.size(40.dp, 48.dp))
                Column(Modifier.weight(1f).tap { on.openFile(f) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { T(f.name, Modifier.weight(1f), weight = 500); T(Sizes.text(f.size), weight = 600, mono = true) }
                    Box(Modifier.padding(top = 9.dp).fillMaxWidth().height(6.dp).background(c.fill, CircleShape)) { Box(Modifier.fillMaxWidth((f.size / top.toFloat()).coerceIn(.03f, 1f)).fillMaxHeight().background(f.kind.tone, CircleShape)) }
                }
                Check(f.path in ui.picked, "Select ${f.name}") { on.togglePick(f) }
            }
        }
    }
}

val Kind.tone get() = when (this) { Kind.VIDEO -> Color(0xFF7A4DFF); Kind.IMAGE -> Color(0xFF1F9BFF); Kind.MUSIC -> Color(0xFFFF4F8B); Kind.APP -> Color(0xFF0FA897); else -> Color(0xFFF0463C) }

// ---------- Settings

@Composable
fun SettingsPage(ui: Ui, on: Do) = Page("", on::back, "Settings", null) {
    @Composable fun section(t: String, body: @Composable () -> Unit) { T(t, Modifier.padding(4.dp, 26.dp, 4.dp, 10.dp), weight = 600); body() }
    @Composable fun rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    @Composable fun nav(ic: Ic, name: String, value: String, go: () -> Unit) = Row(Modifier.fillMaxWidth().tap(onClick = go).heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(ic, 24.dp); T(name, Modifier.weight(1f), weight = 500); Sub(value); Icon(Ic.NEXT, 18.dp, c.mute) }
    @Composable fun flip(ic: Ic, name: String, sub: String, s: Switch) = Row(Modifier.fillMaxWidth().tap(sink = 1f) { on.switch(s) }.heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(ic, 24.dp); Words(name, sub, weight = 500); Toggle(s in ui.switches, name) { on.switch(s) } }
    item {
        T("Appearance", Modifier.padding(4.dp, 10.dp, 4.dp, 10.dp), weight = 600)
        Row(Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(26.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) { for ((t, n) in listOf(Theme.SYSTEM to "System", Theme.LIGHT to "Light", Theme.DARK to "Dark")) { val o = ui.theme == t; Box(Modifier.weight(1f).height(48.dp).semantics { if (o) stateDescription = "Selected" }.tap { on.theme(t) }.background(if (o) c.ink else Color.Transparent, RoundedCornerShape(22.dp)), Alignment.Center) { T(n, weight = 600, color = if (o) c.bg else c.ink) } } }
        section("Sorting") { Card { nav(Ic.FOLDER, "Folders to sort", "${ui.sources.count { it.picked && it.id != "whatsapp" }}") { on.go(Screen.PICK) }; rule(); nav(Ic.CLOCK, "Automatic sorting", ui.whenAuto.short) { on.go(Screen.AUTO) }; rule(); nav(Ic.CHAT, "WhatsApp", if (ui.chats.none { it.on }) "Left alone" else if (Switch.WHATSAPP in ui.switches) "Copying" else "Moving") { on.go(Screen.WHATSAPP) } } }
        section("Music") { Card { nav(Ic.MUSIC, "Genre folders", "${ui.genres.size}") { on.go(Screen.GENRES) }; rule(); flip(Ic.SEARCH, "Look up artists online", "Once for each new artist", Switch.ONLINE) } }
        section("Clean-up") { Card { flip(Ic.COPY, "Tidy names", "Drops (1) and Copy", Switch.TIDY); rule(); nav(Ic.TRASH, "Trash", if (ui.trash.isEmpty()) "Empty" else files(ui.trash.size)) { on.go(Screen.TRASH) } } }
        section("Alerts") { Card { flip(Ic.BELL, "Daily summary", "Only if something moved", Switch.SUMMARY); rule(); flip(Ic.TAP, "Haptics", "A light tap when files land", Switch.HAPTICS) } }
        Sub("Tidy 1.3, made by Chimezie", Modifier.padding(4.dp, 26.dp))
    }
}

@Composable
fun AutoPage(ui: Ui, on: Do) = Page("Settings", on::back, "Automatic sorting", "Files with no rule wait in Unsorted.") {
    items(listOf(Triple(When.ARRIVE, "As files arrive", "A minute after each download"), Triple(When.NIGHT, "Every night", "At 02:00, while you sleep"), Triple(When.OFF, "Only when I tap Sort", "Nothing moves by itself"))) { (w, a, b) ->
        val o = ui.whenAuto == w; val ring by animateFloatAsState(if (o) 8f else 2f, spring(.6f, 500f), label = "ring")
        Row3(Modifier.semantics { stateDescription = if (o) "Selected" else "Not selected" }.tap { on.auto(w) }) { Words(a, b); Box(Modifier.padding(end = 9.dp).size(26.dp).border(ring.dp, if (o) Blue else c.mute, CircleShape)) }
    }
    item { Head("Folders", 30.dp) }
    items(ui.sources.filter { it.picked }, { it.id }) { s -> val live = s.auto && ui.whenAuto != When.OFF; Row3(Modifier.tap(sink = 1f) { on.autoSource(s.id) }, 11.dp) { Folder(s.look.color, 5.6.dp, s.look.papers); Words(s.look.name, if (live) "Sorted by itself" else "Waits for you"); Toggle(live, s.look.name) { on.autoSource(s.id) } } }
}

@Composable
fun TrashPage(ui: Ui, on: Do) = Page("Settings", on::back, if (ui.trash.isEmpty()) "Trash is empty" else "${files(ui.trash.size)} in Trash", "Deleted for good after 30 days.", if (ui.trash.isEmpty()) null else "Empty Trash", onAction = on::emptyTrash) {
    items(ui.trash, { it.file.path }) { t -> Row3(Modifier.animateItem(), 11.dp) { Thumb(FileItem(t.file.path, 0, 0), Modifier.size(40.dp, 48.dp)); Words(t.name, "${files(t.daysLeft(ui.now), "day")} left", weight = 500); Soft("Restore", height = 44.dp) { on.restore(t) } } }
}
