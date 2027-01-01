package com.chimezie.tidy.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.BrowseUi
import com.chimezie.tidy.browse.Home
import com.chimezie.tidy.clean.CleanUi
import com.chimezie.tidy.clean.Link
import com.chimezie.tidy.browse.Category
import com.chimezie.tidy.browse.Labels
import com.chimezie.tidy.browse.Volume
import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Session
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Entry
import com.chimezie.tidy.core.browse.OnClash

/** A top page: it scrolls under the floating bar at the bottom. */
@Composable
internal fun Top(body: LazyListScope.() -> Unit) = Box(Modifier.fillMaxSize().background(c.bg)) {
    val list = rememberLazyListState()
    val moved by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), list, contentPadding = PaddingValues(bottom = 40.dp), content = body)
    // Once scrolled, the clock gets a plain strip to sit on.
    if (moved) Spacer(Modifier.fillMaxWidth().background(c.bg).statusBarsPadding())
}

@Composable
internal fun TopTitle(title: String, sub: String? = null, right: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 22.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) { T(title, Modifier.weight(1f), 19.sp, 600); right() }
        if (sub != null) T(sub, Modifier.padding(start = 22.dp, end = 22.dp), 14.sp, color = c.mute, lines = 2)
    }
}

@Composable internal fun Section(text: String, top: Dp = 24.dp) = T(text, Modifier.padding(start = 22.dp, end = 22.dp, top = top, bottom = 4.dp), 19.sp, 600)

/** One row of a list: a picture, a name with a line under it, and something at the end. The divider starts under the text. */
@Composable
internal fun Item(
    title: String, sub: String = "", line: Boolean = true, enabled: Boolean = true, lines: Int = 1, go: (() -> Unit)? = null,
    modifier: Modifier = Modifier, art: @Composable BoxScope.() -> Unit, end: @Composable RowScope.() -> Unit = {},
) {
    val color = c.line
    Row(
        modifier.fillMaxWidth().then(if (go != null) Modifier.tap(enabled, sink = .99f, onClick = go) else Modifier).alpha(if (enabled) 1f else .45f).heightIn(min = 62.dp * Zoom.current).padding(horizontal = 20.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.width(40.dp), Alignment.Center, content = art)
        Column(Modifier.weight(1f).then(if (line) Modifier.drawBehind { drawRect(color, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) } else Modifier).heightIn(min = 62.dp * Zoom.current).padding(vertical = 9.dp), Arrangement.Center) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(title, lines = lines)
                    if (sub.isNotEmpty()) T(sub, size = 14.sp, color = c.mute, lines = 3)
                }
                end()
            }
        }
    }
}

@Composable internal fun End(text: String, color: Color = c.mute) = T(text, size = 14.sp, color = color)

/** A choice of a few, side by side. */
@Composable
internal fun <X> Segments(all: List<Pair<X, String>>, on: X, modifier: Modifier = Modifier, pick: (X) -> Unit) =
    Row(modifier.padding(horizontal = 16.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(18.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        for ((v, label) in all) {
            val o = v == on
            Box(Modifier.weight(1f).heightIn(min = 44.dp).semantics { if (o) stateDescription = "Selected" }.tap { pick(v) }.background(if (o) c.accent else Color.Transparent, RoundedCornerShape(14.dp)), Alignment.Center) { T(label, size = 14.5.sp, weight = 500, color = if (o) c.onAccent else c.ink) }
        }
    }

// ---- Home

@Composable
fun HomePage(access: Boolean, home: Home, root: String, now: Long, on: Do, files: BrowseDo) = Top {
    fun open(path: String) { files.openHere(path); on.go(Screen.BROWSE) }
    item("title") {
        TopTitle("Tidy") {
            ButtonGroup(listOf(Action(Ic.SEARCH, "Search files") { on.go(Screen.SEARCH) }, Action(Ic.FOLDER, "Files") { on.go(Screen.BROWSE) }), { MenuList("Tidy", places(on, Screen.HOME)) })
        }
    }
    if (!access) item("access") {
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(18.dp, 16.dp)) {
            T("File access is off", weight = 600); T("Tidy can’t show or move files until it’s back on.", Modifier.padding(top = 2.dp, bottom = 12.dp), 14.sp, color = c.mute, lines = 3)
            Pill("Turn on access", true, pad = 20.dp) { on.access() }
        }
    }
    if (home.recent.isNotEmpty()) {
        item("new") {
            Section("Recent files", 18.dp)
            LazyRow(Modifier.padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(home.recent, key = { it.path }) { Recent(it, now, files) }
                item("more") {
                    Column(Modifier.width(72.dp).semantics { contentDescription = "All recent files" }.tap { open(Category.RECENT.path) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(80.dp), Alignment.Center) { Box(Modifier.size(52.dp).background(c.fill, CircleShape), Alignment.Center) { Icon(Ic.MORE, 26.dp, weight = 3.4f) } }
                        T("More", Modifier.padding(top = 7.dp), 12.5.sp, 500)
                    }
                }
            }
        }
    }
    item("categories") {
        Section("Categories", 30.dp)
        Column(Modifier.padding(horizontal = 14.dp).padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            for (row in listOf(listOf(Category.IMAGES, Category.VIDEOS, Category.AUDIO), listOf(Category.DOCUMENTS, null, Category.APPS)))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (cat in row) {
                        // Downloads is a real folder, so its tile opens the folder itself.
                        val label = cat?.label ?: "Downloads"
                        val (ic, hue) = if (cat == null) Ic.DOWN to Color(0xFF22A994) else cat.kinds.first().let { it.mark to it.hue("") }
                        Column(Modifier.weight(1f).height(92.dp * Zoom.current).tap { open(cat?.path ?: "${root}/Download") }.background(c.fill, RoundedCornerShape(16.dp)), Arrangement.spacedBy(7.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                            GlassArt(if (cat == Category.DOCUMENTS) Kind.DOC.hue("") else hue, ic, 3.9.dp)
                            T(label, size = 13.sp)
                        }
                    }
                }
        }
    }
    item("fav-head") {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { Section("Favourites", 30.dp) }
            if (home.favourites.isNotEmpty()) Box(Modifier.heightIn(min = 40.dp).semantics { contentDescription = "Choose favourites" }.tap { files.chooseFavourites() }.padding(horizontal = 22.dp), Alignment.Center) { T("Edit", size = 15.sp, weight = 500, color = c.accent) }
        }
    }
    if (home.favourites.isEmpty()) item("fav-none") {
        Item("Choose folders", "Pick the folders you want to keep here", line = false, go = { files.chooseFavourites() }, art = { Icon(Ic.STAR, 24.dp, c.accent) })
    } else {
        items(home.favourites, { "fav$it" }) { path ->
            val name = path.substringAfterLast('/')
            Item(name, line = path != home.favourites.last(), go = { open(path) }, art = { FolderArt(c.tint, 3.7.dp, icon = folderMark(name)) })
        }
    }
    item("storage-head") { Section("Storage", 30.dp) }
    items(home.volumes, { "vol${it.path}" }) { v -> Drive(v, v == home.volumes.last()) { open(v.path) } }
    item("manage") {
        Section("Manage", 30.dp)
        Item("Trash", go = { on.go(Screen.TRASH) }, art = { GlassArt(Color(0xFFD2553F), Ic.TRASH, 3.7.dp) }) { End(if (home.trash == 0L) "Empty" else Sizes.text(home.trash)) }
        Item("What’s using space", line = false, go = { on.go(Screen.LARGE) }, art = { GlassArt(Color(0xFF8B4FE0), Ic.MAP, 3.7.dp) })
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Recent(e: Entry, now: Long, files: BrowseDo) = Column(Modifier.width(80.dp).combinedClickable(onLongClickLabel = "Actions", onLongClick = { files.actions(e) }) { files.open(e.path) }) {
    val f = FileItem(e.path, e.size, e.modified)
    Box(Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)).background(c.fill), Alignment.Center) {
        val picture = if (f.kind == Kind.IMAGE || f.kind == Kind.VIDEO) rememberPicture(f) else null
        if (picture != null) androidx.compose.foundation.Image(picture, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else EntryArt(e, 48.dp)
    }
    T(since(e.modified, now), Modifier.padding(top = 7.dp), 12.sp, 600, grow = false)
    Name(e.name, size = 12.sp, color = c.mute)
}

@Composable
private fun Drive(v: Volume, last: Boolean, go: () -> Unit) {
    val known = v.total > 0
    Item(
        v.name, if (known) "" else "Can’t be read", line = !last, go = go,
        art = { GlassArt(if (v.removable) Color(0xFF7C7C86) else c.tint, if (v.removable) Ic.SD else Ic.PHONE, 3.7.dp) },
    ) { if (known) Used((v.total - v.free).coerceAtLeast(0), v.total) }
}

/** How full a drive is: the pill fills up to its mark when it appears, with one glint of light passing over it. */
@Composable
private fun Used(used: Long, total: Long) {
    val part = (used.toFloat() / total).coerceIn(0f, 1f)
    val grown = remember { Animatable(0f) }
    LaunchedEffect(part) { grown.animateTo(part, tween(1_100, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    val glint = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(500); glint.animateTo(1f, tween(900, easing = LinearEasing)) }
    val back = c.tint.copy(alpha = .2f); val front = c.tint.copy(alpha = if (c.dark) .5f else .4f)
    Box(
        Modifier.clip(CircleShape).background(back).drawBehind {
            val w = size.width * grown.value
            drawRect(front, size = Size(w, size.height))
            val g = glint.value
            if (g > 0f && g < 1f) clipRect(right = w) {
                val wide = size.width * .35f; val x = -wide + (size.width + 2 * wide) * g
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .28f), Color.Transparent), x - wide / 2, x + wide / 2))
            }
        }.heightIn(min = 27.dp).padding(horizontal = 13.dp, vertical = 8.dp), Alignment.Center,
    ) { T("${Sizes.text(used)} / ${Sizes.text(total)}", Modifier.midCaps(11.5.sp), 11.5.sp, 600, grow = false) }
}

// ---- Tidy up

@Composable
fun TidyPage(ui: Ui, clean: CleanUi, on: Do) {
    var open by rememberSaveable { mutableStateOf(false) }
    Top {
        val shown = ui.sources.filter { it.picked }
        val full = shown.filter { it.count > 0 || it.id == ui.opening }.sortedByDescending { it.count }; val clear = shown - full.toSet()
        item("title") { TopTitle("Tidy up") { Shortcuts(on, Screen.SORT, "Tidy up") } }
        if (!ui.access) item("access") {
            Column(Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(18.dp, 16.dp)) {
                T("File access is off", weight = 600); T("Sorting is paused until it’s back on.", Modifier.padding(top = 2.dp, bottom = 12.dp), 14.sp, color = c.mute, lines = 3)
                Pill("Turn on access", true, pad = 20.dp) { on.access() }
            }
        }
        item("sort-head") { Section("Sort", 16.dp) }
        items(full, { "src${it.id}" }) { s ->
            Item(s.look.name, listOfNotNull(s.sub, s.where.takeIf { it.isNotEmpty() }?.let { "In $it" }).joinToString(", "), enabled = ui.access, go = { if (s.count > 0) on.openSource(s.id) }, art = { FolderArt(s.look.color, 4.dp, icon = s.look.icon) })
        }
        if (clear.isNotEmpty()) item("clear") {
            val turn by animateFloatAsState(if (open) 90f else 0f, spring(.7f, 500f), label = "open")
            Item(
                if (ui.busy && full.isEmpty()) "Checking ${Labels.count(clear.size, "folder")}" else "${Labels.count(clear.size, "folder")} sorted",
                if (open) "Tap one to move its files" else "Nothing to do in ${if (clear.size == 1) "it" else "these"}", enabled = ui.access,
                go = { open = !open }, modifier = Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" }, art = { Icon(if (ui.busy) Ic.CLOCK else Ic.CHECK, 22.dp, if (ui.busy) c.mute else Color(0xFF2EA66B), 2.4f) },
            ) { Icon(Ic.NEXT, 16.dp, c.mute, modifier = Modifier.rotate(turn)) }
        }
        if (open) items(clear, { "clear${it.id}" }) { s -> Item(s.look.name, "Move files from here", enabled = ui.access, go = { on.moveFrom(s.id) }, art = { FolderArt(s.look.color, 3.4.dp) }) }
        item("ways") {
            Item("Songs by genre", when (ui.songs) { null -> "Looking…"; 0 -> "All sorted"; else -> "${Labels.count(ui.songs, "song")} to sort" }, enabled = ui.access, go = { on.go(Screen.GENRES) }, art = { FolderArt(Color(0xFFEE4F85), 4.dp, icon = Ic.MUSIC) })
            Item("By file type", "Every .mp4, .pdf, .apk and more", enabled = ui.access, go = { on.go(Screen.TYPES) }, art = { FolderArt(Color(0xFF8A5CF0), 4.dp, icon = Ic.PLAY) })
            Item("Memes", ui.memeSummary.ifEmpty { "Looking…" }, enabled = ui.access, go = { on.go(Screen.MEMES) }, art = { FolderArt(Color(0xFFCF9F34), 4.dp, icon = Ic.PICTURE) })
            Item("Move files", "From one folder to another", line = false, enabled = ui.access, go = on::moveFiles, art = { FolderArt(c.tint, 4.dp, icon = Ic.MOVE) })
        }
        item("clean") {
            Section("Clean")
            Item("Free up space", "Clears what apps leave lying around", go = { on.go(Screen.CLEAN) }, art = { GlassArt(CleanGreen, Ic.WAND, 4.dp) }) { if (clean.caches > 0) End(Sizes.text(clean.caches)) }
            val d = ui.dupes?.flatMap { it.gone }; val undecided = ui.dupes?.count { it.keep == null } ?: 0
            Item("Duplicates", when { d == null -> "Looking…"; d.isEmpty() && undecided == 0 -> "Nothing is saved twice"; d.isEmpty() -> "${Labels.count(undecided, "look-alike")} for you to decide"; else -> "${Labels.count(d.size, "duplicate")}, best version already picked" },
                enabled = ui.access, go = { if (!ui.dupes.isNullOrEmpty()) on.go(Screen.DUPES) }, art = { GlassArt(Color(0xFF1590C8), Ic.COPY, 4.dp) }) { if (!d.isNullOrEmpty()) End(Sizes.text(d.sumOf { it.size })) }
            Item("Large files", when { ui.large == null -> "Looking…"; ui.large.isEmpty() -> "Nothing big and old"; else -> "${Labels.count(ui.large.size, "file")} older than 6 months" },
                enabled = ui.access, go = { on.go(Screen.LARGE) }, art = { GlassArt(Color(0xFF8B4FE0), Ic.MAP, 4.dp) }) { if (!ui.large.isNullOrEmpty()) End(Sizes.text(ui.large.sumOf { it.size })) }
            Item("Empty folders", "Folders with nothing in them", enabled = ui.access, go = { on.go(Screen.EMPTY) }, art = { GlassArt(Color(0xFF7C7C86), Ic.FOLDER, 4.dp) })
            Item("Merge folders", "Turn several into one", enabled = ui.access, go = { on.go(Screen.MERGE) }, art = { GlassArt(Color(0xFF5B6CF0), Ic.MOVE, 4.dp) })
            Item("Tidy names", "Removes (1), copy and so on", line = false, enabled = ui.access, go = on::tidyNames, art = { GlassArt(Color(0xFF2FA57F), Ic.PEN, 4.dp) }) { ui.untidy?.let { End("$it") } }
        }
        item("rules") {
            Section("Rules")
            val on1 = ui.rules.count { it.enabled }
            Item("Your rules", "$on1 on, ${ui.rules.size - on1} off", go = { on.go(Screen.RULES) }, art = { GlassArt(c.tint, Ic.RULES, 4.dp) })
            Item("Unsorted", if (ui.inbox.isEmpty()) "Nothing waiting" else "No rule matched these", line = false, enabled = ui.access, go = { on.go(Screen.INBOX) }, art = { GlassArt(Color(0xFFE29A2F), Ic.TRAY, 4.dp) }) { if (ui.inbox.isNotEmpty()) End("${ui.inbox.size}") }
        }
    }
}

// ---- History

@Composable
fun HistoryPage(ui: Ui, on: Do) = Top {
    item("title") { TopTitle("History", if (ui.sessions.isEmpty()) "What Tidy moves shows up here." else "Undo anything for 30 days.") { Shortcuts(on, Screen.HISTORY, "History") } }
    val days = ui.sessions.groupBy { dayText(it.id, ui.now) }
    for ((day, sessions) in days) {
        item("day$day") { Section(day) }
        items(sessions, { it.id }) { s -> Past(s, s == sessions.last(), on) }
    }
}

@Composable
private fun Past(s: Session, last: Boolean, on: Do) {
    val first = s.entries.first()
    val (hue, ic) = when (first.act) { Act.COPY -> c.tint to Ic.COPY; Act.MOVE -> Color(0xFF8A5CF0) to Ic.MOVE; Act.TRASH -> Color(0xFFD2553F) to Ic.TRASH; Act.RENAME -> Color(0xFF2FA57F) to Ic.PEN; Act.MADE -> c.tint to Ic.ZIP }
    val from = where(first.from.substringBeforeLast('/', ""))
    val route = when (first.act) {
        Act.TRASH -> "From $from"
        Act.RENAME -> "In $from"
        Act.MADE -> "In $from"
        else -> "From $from\nTo ${where(first.to.substringBeforeLast('/', ""))}"
    }
    Item(s.shown, route, line = !last, lines = 2, go = { on.openSession(s) }, art = { GlassArt(hue, ic, 4.dp) }) {
        Box(Modifier.heightIn(min = 44.dp).tap { on.undoSession(s) }.padding(start = 8.dp), Alignment.Center) { T(if (s.undone) "Redo" else "Undo", size = 14.sp, weight = 600, color = c.accent) }
    }
}

// ---- colour and text

@Composable
fun LookPage(ui: Ui, on: Do) = Plain("Colour and text", on::back) {
    val accent = Accent.of(ui.accent)
    item("preview") {
        Row(Modifier.padding(16.dp, 4.dp, 16.dp, 0.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(16.dp, 20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            FolderArt(c.tint, 7.dp, icon = Ic.PICTURE)
            Column {
                T("Holiday photos", size = 17.sp); T("214 items", size = 14.sp, color = c.mute)
                Box(Modifier.padding(top = 8.dp).background(c.accent, CircleShape).padding(14.dp, 6.dp)) { T(if (ui.accent.startsWith("#")) "Your colour" else accent.label, size = 13.sp, weight = 600, color = c.onAccent) }
            }
        }
    }
    item("more") {
        @Composable fun head(t: String) = T(t, Modifier.padding(start = 22.dp, top = 22.dp, bottom = 8.dp), 19.sp, 600)
        Column(Modifier.fillMaxWidth()) {
            head("Light or dark"); Segments(listOf(Theme.SYSTEM to "System", Theme.LIGHT to "Light", Theme.DARK to "Dark"), ui.theme, pick = on::theme)
            head("Dark background"); Segments(listOf(false to "Black", true to "Dark grey"), ui.darkGrey, pick = on::darkGrey)
            head("Text size"); Segments(TextSize.entries.map { it to it.label }, ui.textSize, pick = on::textSize)
        }
    }
    item("icons") {
        T("Folder icons", Modifier.padding(start = 22.dp, top = 24.dp, bottom = 10.dp), 19.sp, 600)
        Styles(ui.folderStyle, "folder", on::folderStyle) { FolderArt(c.tint, 4.4.dp, icon = Ic.DOWN, style = it) }
        T("File icons", Modifier.padding(start = 22.dp, top = 20.dp, bottom = 10.dp), 19.sp, 600)
        Styles(ui.fileStyle, "file", on::fileStyle) { Row(horizontalArrangement = Arrangement.spacedBy((-9).dp)) { GlassArt(Kind.PDF.hue(""), Ic.DOC, 3.2.dp, style = it); GlassArt(Kind.MUSIC.hue(""), Ic.MUSIC, 3.2.dp, style = it) } }
    }
    item("colour") { T("Colour", Modifier.padding(start = 22.dp, top = 26.dp, bottom = 8.dp), 19.sp, 600) }
    items(Accent.entries.filter { it != Accent.WALLPAPER || android.os.Build.VERSION.SDK_INT >= 31 }.chunked(4), { it.first().name }) { row ->
        Row(Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            for (a in row) {
                val o = a == accent && !ui.accent.startsWith("#")
                Column(Modifier.weight(1f).heightIn(min = 82.dp).semantics { stateDescription = if (o) "Selected" else "Not selected" }.tap { on.accent(a.label) }.background(c.fill, RoundedCornerShape(18.dp)).border(2.dp, if (o) c.accent else Color.Transparent, RoundedCornerShape(18.dp)), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    FolderArt(a.tint, 3.8.dp)
                    T(a.label, size = 13.sp, align = TextAlign.Center)
                }
            }
            repeat(4 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
    item("own") {
        T("Your own colour", Modifier.padding(start = 22.dp, top = 18.dp, bottom = 10.dp), 19.sp, 600)
        ColorPicker(ui.accent, on::accent)
        T("Folder path colour", Modifier.padding(start = 22.dp, top = 24.dp, bottom = 2.dp), 19.sp, 600)
        T("A soft light behind the path when you browse", Modifier.padding(start = 22.dp, end = 22.dp, bottom = 10.dp), 14.sp, color = c.mute, lines = 2)
    }
    items(HeaderArt.entries.chunked(3), { "art" + it.first().name }) { row ->
        Row(Modifier.padding(16.dp, 0.dp, 16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            for (h in row) {
                val o = h == HeaderArt.of(ui.header)
                Box(Modifier.weight(1f).height(72.dp).semantics { contentDescription = "${h.label} path colour"; stateDescription = if (o) "Selected" else "Not selected" }.tap { on.header(h.name) }
                    .border(2.5.dp, if (o) c.ink else Color.Transparent, RoundedCornerShape(18.dp)).padding(4.dp).clip(RoundedCornerShape(14.dp)).background(c.fill).headerSample(h), Alignment.BottomStart) {
                    Box(Modifier.padding(6.dp).background(c.bg.copy(alpha = .85f), CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) { T(h.label, size = 11.5.sp, weight = 600, grow = false) }
                }
            }
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** One card for each way of drawing something. */
@Composable
private fun Styles(now: IconStyle, what: String, pick: (IconStyle) -> Unit, art: @Composable (IconStyle) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
        for (s in IconStyle.entries) {
            val o = s == now
            Column(
                Modifier.weight(1f).semantics { contentDescription = "${s.label} $what icons"; stateDescription = if (o) "Selected" else "Not selected" }.tap { pick(s) }
                    .background(c.fill, RoundedCornerShape(18.dp)).border(2.dp, if (o) c.accent else Color.Transparent, RoundedCornerShape(18.dp)).padding(vertical = 12.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) { Box(Modifier.height(40.dp), Alignment.Center) { art(s) }; T(s.label, size = 12.sp, align = TextAlign.Center) }
        }
    }

val OnClash.label get() = when (this) { OnClash.KEEP_BOTH -> "Keep both"; OnClash.SKIP -> "Skip"; OnClash.REPLACE -> "Replace" }

/** A page reached from a gear or a row: a way back, its name, and plain rows. */
@Composable
private fun Plain(title: String, back: () -> Unit, body: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize().background(c.bg)) {
    PageHead(title, back)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), content = body)
}

/** Settings that belong together, on one card under a small name. */
private fun LazyListScope.group(name: String, rows: @Composable ColumnScope.() -> Unit) = item(name) {
    T(name, Modifier.padding(start = 26.dp, top = 18.dp, bottom = 8.dp), 14.sp, 600, c.mute)
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(vertical = 4.dp), content = rows)
}

@Composable
fun SettingsPage(ui: Ui, browse: BrowseUi, clean: CleanUi, on: Do, browser: BrowseDo) = Plain("Settings", on::back) {
    @Composable fun nav(color: Color, icon: Ic, name: String, value: String, line: Boolean = true, go: () -> Unit) =
        Item(name, value, line, go = go, art = { GlassArt(color, icon, 3.6.dp) }) { Icon(Ic.NEXT, 16.dp, c.mute) }
    @Composable fun flip(color: Color, icon: Ic, name: String, sub: String, checked: Boolean, line: Boolean = true, change: () -> Unit) =
        Item(name, sub, line, go = change, art = { GlassArt(color, icon, 3.6.dp) }) { Toggle(checked, name, change) }
    @Composable fun switch(color: Color, icon: Ic, name: String, sub: String, s: Switch, line: Boolean = true) =
        flip(color, icon, name, sub, s in ui.switches, line) { on.switch(s) }
    val grey = Color(0xFF7C7C86); val indigo = Color(0xFF5B6CF0); val green = Color(0xFF2FA57F); val pink = Color(0xFFD2497E); val amber = Color(0xFFE29A2F)
    group("Appearance") {
        nav(c.tint, Ic.PAINT, "Colour and text", "${if (ui.accent.startsWith("#")) "Your colour" else ui.accent}, ${ui.textSize.label.lowercase()} text") { on.go(Screen.LOOK) }
        flip(indigo, Ic.DOWN_PLAIN, "Tabs at the bottom", "Within reach of your thumb", browse.tabsBottom) { browser.tabsBottom(!browse.tabsBottom) }
        nav(green, Ic.LINES, "Side bar", if (!browse.rail.on) "Off" else if (browse.rail.right) "On the right" else "On the left", line = false) { browser.sheet(com.chimezie.tidy.browse.Sheet.SideBar) }
    }
    group("Browsing") {
        flip(grey, Ic.EYE, "Show hidden files", "Names that start with a dot", ui.showHidden, change = on::showHiddenByDefault)
        flip(green, Ic.TEXT, "Clean names", "Hides website tags and dots in lists", browse.clean) { browser.cleanNames(!browse.clean) }
        flip(c.tint, Ic.HISTORY, "Reopen my tabs", "Start where you left off", ui.reopen, change = on::reopenTabs)
        nav(indigo, Ic.COPY, "When a name is taken", ui.onClash.label, line = false, go = on::clashDefault)
    }
    group("Sorting") {
        nav(c.tint, Ic.FOLDER, "Folders to sort", files(ui.sources.count { it.picked && it.id != "whatsapp" }, "folder")) { on.go(Screen.PICK) }
        nav(indigo, Ic.CLOCK, "Automatic sorting", ui.whenAuto.short) { on.go(Screen.AUTO) }
        nav(pink, Ic.MUSIC, "Genre folders", files(ui.genres.count { it.home }, "folder")) { on.go(Screen.GENRES) }
        switch(pink, Ic.SEARCH, "Look up artists online", "Once for each new artist", Switch.ONLINE)
        nav(green, Ic.CHAT, "WhatsApp", if (ui.chats.none { it.on }) "Left alone" else if (Switch.WHATSAPP in ui.switches) "Copying" else "Moving", line = false) { on.go(Screen.WHATSAPP) }
    }
    group("Clean-up") {
        nav(indigo, Ic.GEAR, "Reaching app caches", when (clean.link) { Link.READY -> "Shizuku, running"; Link.ASKING -> "Shizuku, not allowed yet"; Link.STOPPED -> "Shizuku, stopped"; Link.MISSING -> "Not set up" }) { on.go(Screen.CLEAN_SETUP) }
        switch(green, Ic.COPY, "Tidy names", "Drops (1) and Copy", Switch.TIDY)
        nav(Color(0xFFD2553F), Ic.TRASH, "Trash", if (ui.trash.isEmpty()) "Empty" else files(ui.trash.size), line = false) { on.go(Screen.TRASH) }
    }
    group("Notifications") {
        switch(amber, Ic.BELL, "Daily summary", "Only if something moved", Switch.SUMMARY)
        switch(grey, Ic.TAP, "Haptics", "A light tap when files land", Switch.HAPTICS, line = false)
    }
    item("about") { T("Tidy 2.0, made by Chimezie", Modifier.fillMaxWidth().padding(top = 24.dp), 13.sp, color = c.mute, align = TextAlign.Center) }
}

/** Home and Files are one tap away from the pages that aren't either. */
@Composable
internal fun Shortcuts(on: Do, here: Screen, title: String) = ButtonGroup(
    listOf(Action(Ic.HOME, "Home") { on.go(Screen.HOME) }, Action(Ic.FOLDER, "Files") { on.go(Screen.BROWSE) }), { MenuList(title, places(on, here)) },
)

/** How long ago, for something recent. */
internal fun since(then: Long, now: Long): String {
    val minutes = (now - then) / 60_000
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> (minutes / 60).let { if (it == 1L) "1 hour ago" else "$it hours ago" }
        else -> dayText(then, now)
    }
}

