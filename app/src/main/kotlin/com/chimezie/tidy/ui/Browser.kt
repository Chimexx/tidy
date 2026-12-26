package com.chimezie.tidy.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import com.chimezie.tidy.core.browse.RailItem
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.BrowseUi
import com.chimezie.tidy.browse.Labels
import com.chimezie.tidy.browse.Moving
import com.chimezie.tidy.browse.Pane
import com.chimezie.tidy.browse.Place
import com.chimezie.tidy.browse.ViewMode
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Entry
import com.chimezie.tidy.core.browse.Op

/** Row heights and the like grow with the chosen text size. */
val Zoom = androidx.compose.runtime.staticCompositionLocalOf { 1f }

/** The files screen: tabs along the top, one folder to a tab, and whatever is being done to the files. */
@Composable
fun Files(ui: BrowseUi, on: BrowseDo, app: Do, toast: Toast?) {
    if (ui.overview) { Overview(ui, on); return }
    val b = rememberBackdrop()
    val selecting = ui.selected.isNotEmpty()
    val busy = ui.moving != null || toast != null
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().behindGlass(b).background(c.bg)) {
            if (!ui.tabsBottom) TabStrip(ui, on, Modifier.blendUp().statusBarsPadding().padding(top = 2.dp))
            Box(Modifier.fillMaxWidth().headerArt().then(if (ui.tabsBottom) Modifier.statusBarsPadding() else Modifier)) { ui.pane?.let { PaneHead(it, ui, on, app) } }
            Row(Modifier.weight(1f)) {
                val under = (if (ui.clip != null) 176.dp else if (ui.moving != null) 116.dp else 8.dp) + if (ui.tabsBottom) TabsHeight else 0.dp
                val bar: @Composable () -> Unit = { Box(Modifier.navigationBarsPadding().padding(horizontal = 6.dp)) { SideRail(ui, on, app, under) } }
                if (ui.rail.on && !ui.rail.right) bar()
                if (ui.split != null) Halves(ui, on, Modifier.weight(1f).fillMaxHeight()) else Panes(ui, on, Modifier.weight(1f).fillMaxHeight())
                if (ui.rail.on && ui.rail.right) bar()
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.End) {
            ui.moving?.let { MovingCard(b, it, on, Modifier.padding(horizontal = 16.dp)) }
            toast?.let { t -> ToastBar(b, t, { if (ui.toast != null) on.undo() else app.undoToast() }, Modifier.padding(horizontal = 16.dp)) }
            if (selecting) ui.across?.let { SendAcross(b, it, on, Modifier.then(if (ui.rail.carriesMarked) Modifier.aboveBar(ui).padding(bottom = if (ui.tabsBottom) 0.dp else 14.dp) else Modifier)) }
            when {
                // The bar at the bottom is only needed when the side bar can't do the same.
                selecting && !ui.rail.carriesMarked -> Actions(b, ui, on)
                ui.clip != null && !selecting -> Clipboard(b, ui, on)
                !ui.tabsBottom -> Spacer(Modifier.navigationBarsPadding().height(6.dp))
            }
            if (ui.tabsBottom) TabStrip(ui, on, Modifier.glass(b, 0.dp, shadow = false, edge = false).blendDown().navigationBarsPadding().padding(bottom = 2.dp))
        }
    }
}

/** With the tabs underneath, they are what keeps clear of the system's bar. */
private fun Modifier.aboveBar(ui: BrowseUi) = if (ui.tabsBottom) this else navigationBarsPadding()

private val TabsHeight = 54.dp

/** A held tab: its name in full, and what can be done with it. */
private fun tabMenu(p: Pane, i: Int, ui: BrowseUi, on: BrowseDo) = MenuList(
    p.title,
    listOf(listOfNotNull(
        Action(Ic.TEXT, "Copy path") { on.copyPath(p.path) }.takeIf { p.place != Place.KIND },
        Action(Ic.OPEN, "Open a path") { on.openPath() },
        Action(Ic.CLOSE, "Close tab") { on.closeTab(i) },
    ), listOf(
        if (ui.split != null) Action(Ic.CLOSE, "Close split screen") { on.unsplit(p.id) } else Action(Ic.BIG, if (i == ui.at) "Split screen" else "Open beside this one") { on.splitWith(i.takeIf { it != ui.at }) },
        Action(Ic.GRID, "See all tabs") { on.overview(true) },
        Action(Ic.MOVE, if (ui.tabsBottom) "Move tabs to the top" else "Move tabs to the bottom") { on.tabsBottom(!ui.tabsBottom) },
    ), listOf(
        Action(Ic.CLOSE, "Close other tabs") { on.closeOtherTabs(i) },
        Action(Ic.TRASH, "Close all tabs") { on.closeAllTabs() },
    )),
)

/** The strip along the top comes out of the page's own colour, so it has no edge by the clock. */
@Composable
private fun Modifier.blendUp(): Modifier {
    val page = c.bg; val strip = c.strip; val line = c.line
    return drawBehind {
        drawRect(Brush.verticalGradient(0f to page, .3f to page, 1f to strip))
        drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
    }
}

/** The strip along the bottom is glass by the files and melts into the page where the phone's own bar sits. */
@Composable
private fun Modifier.blendDown(): Modifier {
    val page = c.bg; val line = c.line
    return drawBehind {
        drawRect(Brush.verticalGradient(0f to page.copy(alpha = 0f), .35f to page.copy(alpha = .3f), .8f to page, 1f to page))
        drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx()))
    }
}

/** Columns side by side, each in its own colour: a solid bar by the files and a light wash behind the name. A tab is held for its menu; the open one also shows it when tapped. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(ui: BrowseUi, on: BrowseDo, modifier: Modifier) {
    val menus = LocalMenu.current
    val strip = rememberLazyListState()
    LaunchedEffect(ui.at, ui.panes.size) { if (ui.at in ui.panes.indices) strip.animateScrollToItem(maxOf(0, ui.at - 1)) }
    val below = ui.tabsBottom; val ink = c.ink; val line = c.line
    Row(modifier.fillMaxWidth().height(TabHeight), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            // Names fade out where more tabs are waiting to be scrolled to.
            Modifier.weight(1f, fill = false).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val f = 28.dp.toPx() / size.width
                if (strip.canScrollForward) drawRect(Brush.horizontalGradient(1f - f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                if (strip.canScrollBackward) drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black), blendMode = BlendMode.DstIn)
            }, strip,
        ) {
            itemsIndexed(ui.panes, key = { _, p -> p.id }) { i, p ->
                val here = i == ui.at
                val hue = p.hue
                val lit by animateFloatAsState(if (here) 1f else 0f, tween(200), label = "tab")
                Row(
                    Modifier.animateItem().widthIn(min = 84.dp, max = 176.dp).fillMaxHeight()
                        .semantics { stateDescription = if (here) "Selected" else "Not selected"; contentDescription = "Tab ${p.title}" }
                        .drawBehind {
                            val w = size.width; val h = size.height
                            // Both the light and the dividers are strongest by the files and gone at the outer edge.
                            fun out(color: Color) = Brush.verticalGradient(if (below) listOf(color, color.copy(alpha = 0f)) else listOf(color.copy(alpha = 0f), color))
                            drawRect(out(hue.copy(alpha = .2f + .3f * lit)))
                            val t = (2.5f + 1.5f * lit).dp.toPx()
                            drawRect(hue, Offset(0f, if (below) 0f else h - t), Size(w, t))
                            drawRect(out(line), Offset(w - 1.dp.toPx(), 0f), Size(1.dp.toPx(), h))
                        }
                        .combinedClickable(role = Role.Tab, onLongClickLabel = "Tab menu", onLongClick = { menus.open = tabMenu(p, i, ui, on) }) { if (here) menus.open = tabMenu(p, i, ui, on) else on.showTab(i) }
                        .padding(horizontal = 16.dp),
                    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                ) {
                    if (ui.moving?.intoPath == p.path) TabMark(p, ui.moving)
                    T(p.title, Modifier.weight(1f, fill = false), 14.5.sp, if (here) 600 else 400, if (here) ink else ink.copy(alpha = .72f), grow = false)
                }
            }
        }
        Box(Modifier.width(52.dp).fillMaxHeight().semantics { contentDescription = "New tab" }.combinedClickable(onLongClickLabel = "Open a path", onLongClick = on::openPath, onClick = on::newTab), Alignment.Center) { Icon(Ic.PLUS, 20.dp) }
    }
}

private val TabHeight = 50.dp

/** A tab takes one of these when it opens and keeps it. Seven steps along each time, so neighbours never look alike. */
private val TabHues = listOf(
    0xFF3B82F6, 0xFFF97316, 0xFF10B981, 0xFFEC4899, 0xFFEAB308, 0xFF8B5CF6, 0xFF06B6D4, 0xFFEF4444, 0xFF84CC16, 0xFFD946EF, 0xFF14B8A6, 0xFFF43F5E,
).map { Color(it) }

private val Pane.hue get() = TabHues[id * 7 % TabHues.size]

/** A tab's small picture, ringed with progress while files are arriving in it. */
@Composable
private fun TabMark(p: Pane, moving: Moving?, ink: Color = c.ink) {
    val ring = moving?.takeIf { it.intoPath == p.path }?.part
    val track = ink.copy(alpha = .3f); val fill = if (ink == c.onAccent) ink else c.accent
    Box(Modifier.size(20.dp).drawBehind {
        if (ring != null) {
            val s = Stroke(2.dp.toPx())
            drawArc(track, 0f, 360f, false, style = s); drawArc(fill, -90f, 360f * ring, false, style = s)
        }
    }, Alignment.Center) {
        val em = if (ring != null) 1.1.dp else 1.8.dp
        when (p.place) {
            Place.FOLDER -> FolderArt(if (ink == c.onAccent) ink else c.tint, em, papers = false)
            Place.PHONE -> Icon(Ic.PHONE, if (ring != null) 12.dp else 17.dp, ink)
            Place.CARD -> Icon(Ic.SD, if (ring != null) 12.dp else 17.dp, ink)
            Place.KIND -> Icon(Ic.GRID, if (ring != null) 11.dp else 16.dp, ink)
        }
    }
}

/** While files are being marked, the folder's own header says how many, with All beside the view button. */
@Composable
private fun RowScope.SelectionHead(p: Pane, ui: BrowseUi, on: BrowseDo) {
    val picked = ui.picked
    val bytes = picked.filter { !it.folder }.sumOf { it.size }
    Box(Modifier.size(42.dp, 46.dp).semantics { contentDescription = "Stop selecting" }.tap(sink = .85f, onClick = on::clearSelection), Alignment.Center) { Icon(Ic.CLOSE, 21.dp) }
    Column(Modifier.weight(1f).padding(start = 6.dp)) {
        T("${picked.size} selected", size = 17.sp, weight = 600, grow = false, tight = true)
        T(if (bytes > 0) "${Sizes.text(bytes)} in ${p.title}" else "In ${p.title}", size = 12.sp, color = c.mute, grow = false, tight = true)
    }
    Box(Modifier.height(46.dp).tap(onClick = on::selectAll).padding(horizontal = 14.dp), Alignment.Center) { T("All", weight = 600, color = c.accent) }
    Box(Modifier.size(42.dp, 46.dp).semantics { contentDescription = "View and sorting" }.tap(sink = .85f) { on.sheet(com.chimezie.tidy.browse.Sheet.View) }, Alignment.Center) { Icon(Ic.RULES, 21.dp) }
}

@Composable
private fun Panes(ui: BrowseUi, on: BrowseDo, modifier: Modifier) {
    val count = ui.panes.size
    val pager = rememberPagerState(ui.at) { count }
    val now by rememberUpdatedState(ui.at)
    val dragged = remember { mutableStateOf(false) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged.value = true } }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (dragged.value) { dragged.value = false; if (it != now) on.showTab(it) } } }
    // Only neighbours slide. Jumping further would flash every tab in between.
    LaunchedEffect(ui.at, count) {
        if (ui.at in 0 until count && pager.currentPage != ui.at) if (kotlin.math.abs(pager.currentPage - ui.at) == 1) pager.animateScrollToPage(ui.at) else pager.scrollToPage(ui.at)
    }
    HorizontalPager(pager, modifier.fillMaxWidth(), beyondViewportPageCount = 1, userScrollEnabled = ui.selected.isEmpty(), key = { ui.panes.getOrNull(it)?.id ?: -it }) { i ->
        ui.panes.getOrNull(i)?.let { PaneView(it, ui, on) }
    }
}

/** Two folders at once: one above the other, or side by side when there is more width than height. */
@Composable
private fun Halves(ui: BrowseUi, on: BrowseDo, modifier: Modifier) = BoxWithConstraints(modifier) {
    val split = ui.split ?: return@BoxWithConstraints
    val a = ui.panes.firstOrNull { it.id == split.first } ?: return@BoxWithConstraints
    val b = ui.panes.firstOrNull { it.id == split.second } ?: return@BoxWithConstraints
    var share by rememberSaveable { mutableFloatStateOf(.5f) }
    val wide = maxWidth > maxHeight
    val whole = with(LocalDensity.current) { (if (wide) maxWidth else maxHeight).toPx() }
    val pull = rememberDraggableState { share = (share + it / whole).coerceIn(.25f, .75f) }
    val grip = c.mute
    val handle = Modifier.semantics { contentDescription = "Resize" }.draggable(pull, if (wide) Orientation.Horizontal else Orientation.Vertical).drawBehind {
        val long = 36.dp.toPx(); val thin = 4.dp.toPx(); val bar = if (wide) Size(thin, long) else Size(long, thin)
        drawRoundRect(grip, Offset((size.width - bar.width) / 2, (size.height - bar.height) / 2), bar, CornerRadius(thin / 2))
    }
    if (wide) Row(Modifier.fillMaxSize()) {
        Half(a, ui, on, true, Modifier.weight(share)); Box(handle.width(18.dp).fillMaxHeight()); Half(b, ui, on, true, Modifier.weight(1f - share))
    } else Column(Modifier.fillMaxSize()) {
        Half(a, ui, on, false, Modifier.weight(share)); Box(handle.height(18.dp).fillMaxWidth()); Half(b, ui, on, true, Modifier.weight(1f - share))
    }
}

/** One of two folders on screen, under its name in its tab's colour. [last] when it reaches the bottom of the screen. */
@Composable
private fun Half(p: Pane, ui: BrowseUi, on: BrowseDo, last: Boolean, modifier: Modifier) = Column(modifier.fillMaxWidth()) {
    val here = p.id == ui.pane?.id
    val i = ui.panes.indexOf(p); val hue = p.hue
    val lit by animateFloatAsState(if (here) 1f else 0f, tween(200), label = "half")
    Row(
        Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp))
            .drawBehind { drawRect(hue.copy(alpha = .16f + .34f * lit)); drawRect(hue, Offset.Zero, Size(4.dp.toPx(), size.height)) }
            .semantics { stateDescription = if (here) "Selected" else "Not selected" }.tap(enabled = !here, sink = .99f) { on.showTab(i) }.padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(p.crumbs.takeLast(2).joinToString(" › ") { it.first }, Modifier.weight(1f), 13.5.sp, if (here) 600 else 400, if (here) c.ink else c.ink.copy(alpha = .8f), grow = false)
        val other = ui.split?.other(p.id)
        Box(Modifier.size(44.dp, 38.dp).semantics { contentDescription = "Close ${p.title} from split screen" }.tap(sink = .85f) { if (other != null) on.unsplit(other) }, Alignment.Center) { Icon(Ic.CLOSE, 14.dp) }
    }
    val now by rememberUpdatedState(ui.selected.isNotEmpty())
    // A tap in the other half moves over to it first. While files are marked, its folders open without losing the marks.
    val act = remember(here, i, on) {
        if (here) on else object : BrowseDo by on {
            override fun tap(e: Entry) { if (now && e.folder) on.openAcross(e.path) else if (!now) { on.showTab(i); on.tap(e) } }
            override fun hold(e: Entry) { on.showTab(i); on.hold(e) }
        }
    }
    PaneView(p, ui, act, last)
}

/** What is marked can go straight to the other half. */
@Composable
private fun SendAcross(b: Backdrop, to: Pane, on: BrowseDo, modifier: Modifier) = Row(modifier.padding(horizontal = 12.dp).fillMaxWidth().glass(b, 22.dp).padding(7.dp), Arrangement.spacedBy(7.dp)) {
    Box(Modifier.weight(1f).height(46.dp).tap { on.sendAcross(Op.MOVE) }.background(c.ink.copy(alpha = .1f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp), Alignment.Center) { T("Move to ${to.title}", size = 14.5.sp, weight = 600, grow = false) }
    Box(Modifier.weight(1f).height(46.dp).tap { on.sendAcross(Op.COPY) }.background(c.accent, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp), Alignment.Center) { T("Copy to ${to.title}", size = 14.5.sp, weight = 600, color = c.onAccent, grow = false) }
}

/** Where you are, or how many files are marked. One row, shared by every tab. */
@Composable
private fun PaneHead(p: Pane, ui: BrowseUi, on: BrowseDo, app: Do) {
    val marking = ui.selected.isNotEmpty()
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (marking) 6.dp else 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marking) SelectionHead(p, ui, on) else {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                val shown = p.crumbs.takeLast(3)
                // Grey is too faint on the coloured light.
                val quiet = if (Header.current == HeaderArt.NONE) c.mute else c.ink.copy(alpha = .82f)
                shown.forEachIndexed { i, (name, path) ->
                    val last = i == shown.lastIndex
                    Box(Modifier.weight(1f, fill = false).height(38.dp).tap(enabled = !last) { on.openHere(path) }, Alignment.CenterStart) { T(name, size = 13.sp, weight = if (last) 600 else 400, color = if (last) c.ink else quiet) }
                    if (!last) Icon(Ic.NEXT, 12.dp, quiet, modifier = Modifier.padding(horizontal = 3.dp))
                }
            }
            FolderButtons(p, ui, on, app)
        }
    }
}

@Composable
private fun PaneView(p: Pane, ui: BrowseUi, on: BrowseDo, last: Boolean = true) {
    Column(Modifier.fillMaxSize()) {
        val rows = p.rows
        val bottom = if (!last) PaddingValues(bottom = 8.dp) else PaddingValues(bottom = (if (ui.clip != null) 190.dp else if (ui.selected.isNotEmpty() || ui.moving != null) 130.dp else 48.dp) + if (ui.tabsBottom) TabsHeight else 0.dp)
        when {
            rows == null -> Note("Looking…", "")
            p.closed -> Note("Android keeps this folder closed", "Apps can’t show what’s inside it.")
            rows.isEmpty() -> Note("Nothing here", if (p.place == Place.KIND) "" else if (ui.clip != null) "Put your files here." else "This folder is empty.")
            p.view == ViewMode.GRID || p.view == ViewMode.LARGE -> {
                val large = p.view == ViewMode.LARGE
                LazyVerticalGrid(
                    GridCells.Fixed(if (large) 2 else 3), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, bottom.calculateBottomPadding()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                ) { items(rows, key = { it.path }) { Tile(it, large, mark(it, ui), on) } }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = bottom) {
                items(rows, key = { it.path }) { EntryRow(it, p.view == ViewMode.DETAILS, mark(it, ui), ui.now, on) }
            }
        }
    }
}

@Composable
private fun Note(title: String, sub: String) = Column(Modifier.fillMaxWidth().padding(32.dp, 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    T(title, weight = 600, align = TextAlign.Center, lines = 2)
    if (sub.isNotEmpty()) T(sub, Modifier.padding(top = 4.dp), 14.sp, color = c.mute, align = TextAlign.Center, lines = 3)
}

internal fun dayText(then: Long, now: Long): String {
    val z = java.time.ZoneId.systemDefault()
    val a = java.time.Instant.ofEpochMilli(then).atZone(z).toLocalDate(); val b = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate()
    return when (java.time.temporal.ChronoUnit.DAYS.between(a, b)) {
        0L -> "Today"; 1L -> "Yesterday"
        else -> a.format(java.time.format.DateTimeFormatter.ofPattern(if (a.year == b.year) "d MMM" else "d MMM yyyy", java.util.Locale.UK))
    }
}

private fun sub(e: Entry, now: Long) = if (e.folder) e.items?.let { if (it == 0) "Empty" else Labels.count(it, "item") } ?: "Closed by Android" else "${Sizes.text(e.size)}, ${dayText(e.modified, now)}"

/** How one row or tile is marked. Kept apart from the rest of the screen so unchanged rows can be skipped. */
private data class Mark(val selecting: Boolean, val picked: Boolean, val arrived: Boolean)

private fun mark(e: Entry, ui: BrowseUi) = Mark(ui.selected.isNotEmpty(), e.path in ui.selected, e.path in ui.arrived)

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pick(e: Entry, m: Mark, on: BrowseDo): Modifier =
    semantics { if (m.selecting) stateDescription = if (m.picked) "Selected" else "Not selected" }.combinedClickable(onLongClickLabel = "Select", onLongClick = { on.hold(e) }) { on.tap(e) }

/** The wash behind a marked row. Its colour is read while drawing, so fading it doesn't rebuild the row. */
@Composable
private fun Modifier.tint(m: Mark, shape: Shape = RectangleShape): Modifier {
    val color = animateColorAsState(if (m.picked) c.accent.copy(alpha = .13f) else if (m.arrived) c.accent.copy(alpha = .09f) else c.accent.copy(alpha = 0f), label = "row")
    return drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), color.value) }
}

@Composable
private fun Tick(on: Boolean, modifier: Modifier = Modifier) {
    val fill = if (on) c.accent else c.bg.copy(alpha = .6f)
    Box(modifier.size(24.dp).background(fill, RoundedCornerShape(9.dp)).border(1.7.dp, if (on) c.accent else c.mute, RoundedCornerShape(9.dp)), Alignment.Center) {
        if (on) Icon(Ic.CHECK, 15.dp, c.onAccent, 3f)
    }
}

@Composable
private fun EntryRow(e: Entry, details: Boolean, m: Mark, now: Long, on: BrowseDo) {
    val line = c.line; val art: Dp = if (details) 27.dp else 40.dp
    Row(Modifier.fillMaxWidth().tint(m).pick(e, m, on).heightIn(min = (if (details) 45.dp else 62.dp) * Zoom.current).padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Box(Modifier.width(40.dp), Alignment.Center) { EntryArt(e, art) }
        Row(Modifier.weight(1f).drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.heightIn(min = (if (details) 45.dp else 62.dp) * Zoom.current).alpha(if (e.hidden) .62f else 1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(e.name, size = if (details) 15.sp else 17.sp)
                if (!details) T((if (m.arrived) "Just added, " else "") + sub(e, now), size = 14.sp, color = c.mute)
            }
            if (details) T(if (e.folder) e.items?.toString() ?: "" else Sizes.text(e.size), size = 13.sp, color = c.mute, mono = true)
        }
        if (m.selecting) Tick(m.picked)
    }
}

@Composable
private fun Tile(e: Entry, large: Boolean, m: Mark, on: BrowseDo) {
    val picked = m.picked
    val s by animateFloatAsState(if (picked) .94f else 1f, spring(.6f, 600f), label = "tile")
    Box(Modifier.graphicsLayer { scaleX = s; scaleY = s }.tint(m, RoundedCornerShape(18.dp)).pick(e, m, on).padding(vertical = 8.dp)) {
        Column(Modifier.fillMaxWidth().alpha(if (e.hidden) .62f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
            val art = if (large) 140.dp else 80.dp
            Box(Modifier.height(art), Alignment.Center) { EntryArt(e, art) }
            T(e.name, Modifier.padding(6.dp, 8.dp, 6.dp, 0.dp), 13.sp, align = TextAlign.Center)
        }
        if (m.selecting) Tick(picked, Modifier.align(Alignment.TopEnd).padding(end = 6.dp))
    }
}

@Composable
private fun Actions(b: Backdrop, ui: BrowseUi, on: BrowseDo) =
    Row(Modifier.aboveBar(ui).padding(12.dp, 0.dp, 12.dp, if (ui.tabsBottom) 0.dp else 14.dp).fillMaxWidth().height(64.dp).glass(b, 24.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((ic, label, go) in listOf(Triple(Ic.COPY, "Copy", { on.pickUp(Op.COPY) }), Triple(Ic.MOVE, "Move", { on.pickUp(Op.MOVE) }), Triple(Ic.SHARE, "Share", on::share), Triple(Ic.TRASH, "Delete", on::trash), Triple(Ic.MORE, "More", on::more)))
            Column(Modifier.weight(1f).height(60.dp).tap(sink = .9f) { go() }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(ic, 22.dp); T(label, size = 12.sp, weight = 500) }
    }

@Composable
private fun Clipboard(b: Backdrop, ui: BrowseUi, on: BrowseDo) {
    val clip = ui.clip ?: return
    val here = ui.pane
    val elsewhere = here != null && here.place != Place.KIND && clip.paths.any { it.substringBeforeLast('/') != here.path }
    Column(Modifier.aboveBar(ui).padding(12.dp, 0.dp, 12.dp, if (ui.tabsBottom) 0.dp else 14.dp).fillMaxWidth().glass(b, 26.dp).padding(16.dp, 15.dp, 16.dp, 14.dp)) {
        @Composable fun line(label: String, text: String, weight: Int) = Row(Modifier.padding(bottom = 3.dp)) { T(label, Modifier.widthIn(min = 48.dp).padding(end = 12.dp), 14.5.sp, color = c.mute); T(text, Modifier.weight(1f), 14.5.sp, weight) }
        line("From", clip.from, 400)
        line("To", if (elsewhere) here!!.crumbs.takeLast(2).joinToString(" › ") { it.first } else if (clip.shared) "Open a folder" else "Swipe or tap another tab", 600)
        Row(Modifier.padding(top = 9.dp), Arrangement.spacedBy(8.dp)) {
            Box(Modifier.height(46.dp).tap(onClick = on::dropClip).background(c.ink.copy(alpha = .1f), RoundedCornerShape(16.dp)).padding(horizontal = 18.dp), Alignment.Center) { T("Cancel", size = 15.5.sp, weight = 500) }
            Box(Modifier.weight(1f).height(46.dp).tap(onClick = on::paste).background(c.accent, RoundedCornerShape(16.dp)), Alignment.Center) { T("${if (clip.shared) "Save" else if (clip.op == Op.COPY) "Copy" else "Move"} ${if (clip.shared && clip.paths.size == 1) "" else "${clip.paths.size} "}here", size = 15.5.sp, weight = 600, color = c.onAccent) }
        }
    }
}

@Composable
private fun MovingCard(b: Backdrop, m: Moving, on: BrowseDo, modifier: Modifier) = Column(modifier.fillMaxWidth().glass(b, 22.dp).padding(18.dp, 12.dp, 8.dp, 14.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T("${m.doing ?: if (m.op == Op.COPY) "Copying" else "Moving"} ${m.label} to ${m.into}", size = 15.sp, weight = 500)
            T(if (m.paused) "Paused at ${(m.part * 100).toInt()}%" else listOfNotNull("${(m.part * 100).toInt()}%", m.secondsLeft?.let(Labels::time)).joinToString(", "), size = 13.sp, color = c.mute)
        }
        if (m.paused) Box(Modifier.height(44.dp).tap(onClick = on::resumeMoving).padding(horizontal = 8.dp), Alignment.Center) { T("Resume", size = 14.sp, weight = 600, color = c.accent) }
        Box(Modifier.height(44.dp).tap(onClick = on::cancelMoving).padding(horizontal = 10.dp), Alignment.Center) { T("Cancel", size = 14.sp, weight = 600, color = c.accent) }
    }
    val part by animateFloatAsState(m.part, label = "progress")
    val track = c.ink.copy(alpha = .12f); val fill = c.accent
    Box(Modifier.padding(top = 8.dp, end = 10.dp).fillMaxWidth().height(5.dp).drawBehind {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r); drawRoundRect(fill, size = Size(size.width * part, size.height), cornerRadius = r)
    })
}

/** Every open tab as a card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Overview(ui: BrowseUi, on: BrowseDo) {
    val menus = LocalMenu.current
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(14.dp, 4.dp, 14.dp, 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) {
            Row(Modifier.padding(start = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                T(Labels.count(ui.panes.size, "tab"), Modifier.weight(1f), 19.sp, 600)
                Box(Modifier.height(44.dp).tap(onClick = on::closeAllTabs).padding(horizontal = 10.dp), Alignment.Center) { T("Close all", size = 15.5.sp, weight = 500, color = c.danger) }
                Box(Modifier.height(44.dp).tap(onClick = on::newTab).padding(horizontal = 10.dp), Alignment.Center) { T("New tab", size = 15.5.sp, weight = 500, color = c.accent) }
                Box(Modifier.height(44.dp).tap { on.overview(false) }.padding(horizontal = 10.dp), Alignment.Center) { T("Done", size = 15.5.sp, weight = 600, color = c.accent) }
            }
        }
        items(ui.panes.size, key = { ui.panes[it].id }) { i ->
            val p = ui.panes[i]; val here = i == ui.at
            Box(Modifier.height(226.dp).semantics { contentDescription = "Tab ${p.title}" }.combinedClickable(onLongClickLabel = "Full name", onLongClick = { menus.open = tabMenu(p, i, ui, on) }) { on.showTab(i) }.background(c.fill, RoundedCornerShape(22.dp)).then(if (here) Modifier.border(2.dp, c.accent, RoundedCornerShape(22.dp)) else Modifier).padding(12.dp)) {
                Column {
                    Row(Modifier.padding(end = 28.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { TabMark(p, ui.moving); T(p.title, size = 13.5.sp, weight = 700, grow = false) }
                    T(p.crumbs.dropLast(1).joinToString(" › ") { it.first }.ifEmpty { " " }, Modifier.padding(top = 2.dp, bottom = 4.dp), 12.sp, color = c.mute)
                    for (e in p.rows.orEmpty().take(5)) Row(Modifier.height(31.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Box(Modifier.width(22.dp), Alignment.Center) { EntryArt(e, 21.dp) }
                        T(e.name, size = 12.5.sp)
                    }
                }
                Box(Modifier.align(Alignment.TopEnd).size(30.dp).semantics { contentDescription = "Close ${p.title}" }.tap(sink = .85f) { on.closeTab(i) }, Alignment.Center) { Icon(Ic.CLOSE, 14.dp, c.mute) }
            }
        }
        item(key = "new") {
            val line = c.mute
            Box(Modifier.height(226.dp).semantics { contentDescription = "New tab" }.tap(sink = .98f, onClick = on::newTab).border(1.5.dp, line.copy(alpha = .5f), RoundedCornerShape(22.dp)), Alignment.Center) { Icon(Ic.PLUS, 28.dp, line) }
        }
    }
}

/** New, view and the menu for the folder showing. */
@Composable
private fun FolderButtons(p: Pane, ui: BrowseUi, on: BrowseDo, app: Do) {
    val folder = p.place != Place.KIND
    val create = Action(Ic.NEWF, "New folder or file") { on.sheet(com.chimezie.tidy.browse.Sheet.Create) }
    val view = Action(Ic.RULES, "View and sorting") { on.sheet(com.chimezie.tidy.browse.Sheet.View) }
    ButtonGroup(listOfNotNull(create.takeIf { folder && !(ui.rail.on && RailItem.NEW !in ui.rail.off) }, view), {
        val favourite = p.path in ui.home.favourites
        val here = listOfNotNull(
            if (ui.split != null) Action(Ic.CLOSE, "Close split screen") { on.unsplit(p.id) } else Action(Ic.BIG, "Split screen") { on.splitWith() },
            Action(Ic.CHECK, "Select all") { on.selectAll() }.takeIf { !p.rows.isNullOrEmpty() },
            Action(Ic.EYE, if (ui.hidden) "Hide hidden files" else "Show hidden files") { on.showHidden() },
            Action(Ic.STAR, if (favourite) "Remove from Favourites" else "Add to Favourites") { on.favourite(p.path) }.takeIf { p.place == Place.FOLDER },
            Action(Ic.WAND, "Sort this folder") { app.sortFolder(p.path) }.takeIf { folder },
            Action(Ic.TEXT, "Copy path") { on.copyPath(p.path) }.takeIf { folder },
            Action(Ic.OPEN, "Open a path") { on.openPath() },
            Action(Ic.GEAR, "Edit side bar") { on.sheet(com.chimezie.tidy.browse.Sheet.SideBar) },
        )
        val go = places(app, Screen.BROWSE)
        MenuList(p.title, listOf(here, go[0].filterNot { it.on }, go[1]))
    })
}
