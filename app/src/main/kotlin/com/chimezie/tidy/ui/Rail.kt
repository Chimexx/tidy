package com.chimezie.tidy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.BrowseUi
import com.chimezie.tidy.browse.Pane
import com.chimezie.tidy.browse.Place
import com.chimezie.tidy.browse.Sheet
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.Rail
import com.chimezie.tidy.core.browse.RailGroup
import com.chimezie.tidy.core.browse.RailItem

private val RailItem.icon: Ic get() = when (this) {
    RailItem.HOME -> Ic.HOME; RailItem.PHONE -> Ic.PHONE; RailItem.DOWNLOADS -> Ic.DOWN; RailItem.IMAGES -> Ic.PICTURE
    RailItem.VIDEOS -> Ic.PLAY; RailItem.AUDIO -> Ic.MUSIC; RailItem.DOCUMENTS -> Ic.DOC; RailItem.SEARCH -> Ic.SEARCH; RailItem.TRASH -> Ic.TRASH
    RailItem.NEW -> Ic.NEWF; RailItem.SELECT -> Ic.CHECK; RailItem.COPY -> Ic.COPY; RailItem.MOVE -> Ic.MOVE; RailItem.PASTE -> Ic.PASTE
    RailItem.SEND -> Ic.SHARE; RailItem.RENAME -> Ic.PEN; RailItem.PACK -> Ic.ZIP; RailItem.DELETE -> Ic.TRASH; RailItem.MORE -> Ic.INFO; RailItem.SORT -> Ic.WAND
}

@Composable
private fun RailItem.hue(): Color = when (this) {
    RailItem.DOWNLOADS -> Color(0xFF22A994); RailItem.IMAGES -> Color(0xFFEC4F7C); RailItem.VIDEOS -> Color(0xFF8B4FE0)
    RailItem.AUDIO -> Color(0xFF5B6CF0); RailItem.DOCUMENTS -> Color(0xFFE29A2F); RailItem.TRASH, RailItem.DELETE -> c.danger
    RailItem.HOME, RailItem.PHONE, RailItem.SEARCH -> c.ink
    else -> c.accent
}

/** The folder a place button opens, or null when it leads to another screen. */
private fun RailItem.path(root: String): String? = when (this) {
    RailItem.PHONE -> root; RailItem.DOWNLOADS -> "$root/Download"
    RailItem.IMAGES -> "kind:IMAGES"; RailItem.VIDEOS -> "kind:VIDEOS"; RailItem.AUDIO -> "kind:AUDIO"; RailItem.DOCUMENTS -> "kind:DOCUMENTS"
    else -> null
}

/** Whether a button can do anything just now. */
private fun ready(i: RailItem, p: Pane?, ui: BrowseUi): Boolean {
    if (i.group == RailGroup.PLACES) return true
    val folder = p != null && p.place != Place.KIND && !p.closed
    return when (i) {
        RailItem.NEW, RailItem.SORT -> folder
        RailItem.SELECT -> !p?.rows.isNullOrEmpty()
        RailItem.PASTE -> ui.clip != null && folder
        RailItem.RENAME -> ui.selected.size == 1
        else -> ui.selected.isNotEmpty()
    }
}

private fun press(i: RailItem, p: Pane?, ui: BrowseUi, on: BrowseDo, app: Do) {
    val path = i.path(ui.root)
    if (path != null) return on.openHere(path)
    when (i) {
        RailItem.HOME -> app.go(Screen.HOME)
        RailItem.SEARCH -> app.go(Screen.SEARCH)
        RailItem.TRASH -> app.go(Screen.TRASH)
        RailItem.NEW -> on.sheet(Sheet.Create)
        RailItem.SELECT -> on.selectAll()
        RailItem.COPY -> on.pickUp(Op.COPY)
        RailItem.MOVE -> on.pickUp(Op.MOVE)
        RailItem.PASTE -> on.paste()
        RailItem.SEND -> on.share()
        RailItem.RENAME -> ui.picked.singleOrNull()?.let(on::rename) ?: Unit
        RailItem.DELETE -> on.trash()
        RailItem.PACK -> on.compress(ui.picked.map { it.path })
        RailItem.MORE -> on.more()
        RailItem.SORT -> p?.let { app.sortFolder(it.path) } ?: Unit
        else -> Unit
    }
}

/** The bar down the side: places above, things to do with files below. */
@Composable
fun SideRail(ui: BrowseUi, on: BrowseDo, app: Do, bottom: Dp) {
    val pane = ui.pane
    Column(
        Modifier.width(52.dp).fillMaxHeight().padding(bottom = bottom).background(c.fill, RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        var last: RailGroup? = null
        for (i in ui.rail.shown) {
            if (last != null && last != i.group) Divider()
            last = i.group
            val here = pane != null && i.path(ui.root) == pane.path
            val can = ready(i, pane, ui)
            val color = i.hue()
            Box(
                Modifier.size(46.dp, 44.dp).semantics { contentDescription = i.label; if (here) stateDescription = "Selected" }
                    .tap(enabled = can, sink = .85f) { press(i, pane, ui, on, app) }
                    .background(if (here) c.accent.copy(alpha = .16f) else Color.Transparent, RoundedCornerShape(14.dp))
                    .alpha(if (can) 1f else .28f),
                Alignment.Center,
            ) { Icon(i.icon, 22.dp, color) }
        }
        if (last != null) Divider()
        Box(Modifier.size(46.dp, 44.dp).semantics { contentDescription = "Edit side bar" }.tap(sink = .85f) { on.sheet(Sheet.SideBar) }, Alignment.Center) { Icon(Ic.GEAR, 20.dp, c.mute) }
    }
}

@Composable
private fun Divider() = Box(Modifier.padding(vertical = 5.dp).size(24.dp, 1.dp).background(c.mute.copy(alpha = .35f)))

/** Where the side bar is arranged: on or off, which side, and each button. */
@Composable
fun ColumnScope.RailSettings(rail: Rail, on: BrowseDo) {
    Column(Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp)) {
        T("Side bar", size = 19.sp, weight = 600)
        T("Switch buttons off or move them up and down", Modifier.padding(top = 2.dp), 14.sp, color = c.mute, lines = 2)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        T("Show side bar", Modifier.weight(1f), weight = 500)
        Toggle(rail.on, "Show side bar") { on.rail(rail.copy(on = !rail.on)) }
    }
    Segments(listOf(false to "Left", true to "Right"), rail.right) { on.rail(rail.copy(right = it)) }
    for (group in RailGroup.entries) {
        T(if (group == RailGroup.PLACES) "Places" else "Actions", Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp), 14.sp, 600, c.mute)
        val all = rail.group(group)
        all.forEachIndexed { n, i ->
            val shown = i !in rail.off
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 20.dp, end = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Box(Modifier.width(34.dp).alpha(if (shown) 1f else .4f)) { Icon(i.icon, 21.dp, i.hue()) }
                T(i.label, Modifier.weight(1f).alpha(if (shown) 1f else .55f), 15.sp)
                Arrow(Ic.UP, "Move ${i.label} up", n > 0) { on.rail(rail.move(i, -1)) }
                Arrow(Ic.DOWN_PLAIN, "Move ${i.label} down", n < all.lastIndex) { on.rail(rail.move(i, 1)) }
                Toggle(shown, "Show ${i.label}") { on.rail(rail.toggle(i)) }
            }
        }
    }
    Main("Done", Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) { on.sheet(null) }
}

@Composable
private fun Arrow(icon: Ic, label: String, enabled: Boolean, go: () -> Unit) =
    Box(Modifier.size(36.dp, 44.dp).semantics { contentDescription = label }.tap(enabled, sink = .85f, onClick = go).alpha(if (enabled) 1f else .25f), Alignment.Center) { Icon(icon, 18.dp) }
