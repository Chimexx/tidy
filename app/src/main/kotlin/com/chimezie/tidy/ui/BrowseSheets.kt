package com.chimezie.tidy.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.BrowseUi
import com.chimezie.tidy.browse.Naming
import com.chimezie.tidy.browse.Sheet as Menu
import com.chimezie.tidy.browse.ViewMode
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.core.view.Opens
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.SortBy

@Composable
private fun SheetHead(title: String, sub: String = "") = Column(Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp)) {
    T(title, size = 19.sp, weight = 600, lines = 2)
    if (sub.isNotEmpty()) T(sub, Modifier.padding(top = 2.dp), 14.sp, color = c.mute, lines = 2)
}

@Composable
private fun Line(icon: Ic, title: String, sub: String = "", color: Color = c.ink, modifier: Modifier = Modifier, go: () -> Unit, end: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().tap(sink = .99f, onClick = go).heightIn(min = 54.dp * Zoom.current).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(icon, 22.dp, color)
        Column(Modifier.weight(1f)) { T(title, color = color); if (sub.isNotEmpty()) T(sub, size = 14.sp, color = c.mute, lines = 2) }
        end()
    }

@Composable private fun Picked(on: Boolean) { if (on) Icon(Ic.CHECK, 20.dp, c.accent, 2.6f) }
private fun Modifier.chosen(on: Boolean) = semantics { stateDescription = if (on) "Selected" else "Not selected" }

/** The browser's pop-up menus. */
@Composable
fun ColumnScope.BrowseSheet(s: Menu, ui: BrowseUi, on: BrowseDo, app: Do) {
    val pane = ui.pane ?: return
    val where = pane.crumbs.joinToString(" › ") { it.first }
    when (s) {
        Menu.View -> {
            SheetHead("View and sorting", "Remembered for ${pane.title}")
            Row(Modifier.padding(16.dp, 4.dp, 16.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
                for ((v, ic) in listOf(ViewMode.LIST to Ic.ROWS, ViewMode.DETAILS to Ic.LINES, ViewMode.GRID to Ic.GRID, ViewMode.LARGE to Ic.BIG)) {
                    val o = v == pane.view
                    Column(Modifier.weight(1f).heightIn(min = 70.dp).chosen(o).tap { on.view(v) }.background(if (o) c.accent else c.ink.copy(alpha = .08f), RoundedCornerShape(18.dp)), Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        Icon(ic, 22.dp, if (o) c.onAccent else c.ink); T(v.label, size = 12.5.sp, color = if (o) c.onAccent else c.ink)
                    }
                }
            }
            T("Sort by", Modifier.padding(20.dp, 6.dp, 20.dp, 6.dp), 14.sp, 600, c.mute)
            Segments(listOf(SortBy.NAME to "Name", SortBy.DATE to "Date", SortBy.SIZE to "Size"), pane.sort, pick = on::sort)
            Box(Modifier.height(8.dp))
            Line(Ic.EYE, "Show hidden files", "Names that start with a dot", go = on::showHidden) { Toggle(ui.hidden, "Show hidden files", on::showHidden) }
            Line(Ic.TEXT, "Clean names", "Hides website tags and dots", go = { on.cleanNames(!ui.clean) }) { Toggle(ui.clean, "Clean names") { on.cleanNames(!ui.clean) } }
            Line(Ic.DOWN_PLAIN, "Tabs at the bottom", "Within reach of your thumb", go = { on.tabsBottom(!ui.tabsBottom) }) { Toggle(ui.tabsBottom, "Tabs at the bottom") { on.tabsBottom(!ui.tabsBottom) } }
            if (pane.place != com.chimezie.tidy.browse.Place.KIND) Line(Ic.WAND, "Sort this folder", "Move files into place with your rules", go = { on.sheet(null); app.sortFolder(pane.path) })
        }
        Menu.Create -> {
            SheetHead("Create in ${pane.title}", where)
            Line(Ic.NEWF, "Folder", go = { on.naming(Naming.FOLDER) })
            Line(Ic.TEXT, "Text file", go = { on.naming(Naming.FILE) })
            Line(Ic.COPY, "File from what you copied", "Saves copied text or a picture", go = on::fromClipboard)
            Line(Ic.PLUS, "This folder in a new tab", go = { on.openTab(pane.path) })
        }
        is Menu.Name -> {
            SheetHead(when (s.kind) { Naming.FOLDER -> "New folder"; Naming.FILE -> "New text file"; Naming.RENAME -> "Rename" }, "In ${s.target?.let { folderOf(it, ui.root) } ?: where}")
            val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Field(s.text, on::typed, Modifier.padding(16.dp, 6.dp).fillMaxWidth().focusRequester(focus).background(c.ink.copy(alpha = .08f), RoundedCornerShape(16.dp)).padding(16.dp, 14.dp), suggested = s.kind != Naming.RENAME, done = on::submitName)
            s.problem?.let { T(it, Modifier.padding(20.dp, 2.dp), 14.sp, color = c.danger, lines = 3) }
            Main(if (s.kind == Naming.RENAME) "Rename" else "Create", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp), s.text.isNotBlank(), on::submitName)
        }
        is Menu.Item -> {
            val e = s.entry
            SheetHead(e.name, "In ${folderOf(e.path, ui.root)}")
            fun carry(op: Op) { on.copyOne(e, op); if (s.fromHome) app.go(Screen.BROWSE) }
            if (!e.folder) Line(Ic.OPEN, "Open with", go = { on.openWith(e.path) })
            if (!e.folder && Opens.of(e.name) == Opens.ARCHIVE) Line(Ic.ZIP, "Extract here", go = { on.extractHere(e.path) })
            if (s.fromHome) Line(Ic.FOLDER, "Show in its folder", go = { on.showInFolder(e.path); app.go(Screen.BROWSE) })
            if (e.folder) {
                Line(Ic.PLUS, "Open in a new tab", go = { on.clearSelection(); on.openTab(e.path) })
                Line(Ic.STAR, if (s.favourite) "Remove from Favourites" else "Add to Favourites", go = { on.clearSelection(); on.favourite(e.path) })
            }
            Line(Ic.COPY, "Copy", go = { carry(Op.COPY) })
            Line(Ic.MOVE, "Move", go = { carry(Op.MOVE) })
            Line(Ic.PEN, "Rename", go = { on.rename(e) })
            Line(Ic.ZIP, "Compress", "Pack into a ZIP or 7z file", go = { on.compress(listOf(e.path)) })
            if (!e.folder) Line(Ic.SHARE, "Share or send to a device", go = { on.shareOne(e.path) })
            Line(Ic.EYE, if (e.hidden) "Unhide" else "Hide", if (e.hidden) "Takes the dot off the name" else "Puts a dot in front of the name", go = { on.hide(e) })
            Line(Ic.TEXT, "Copy path", go = { on.copyPath(e.path) })
            Line(Ic.INFO, "Details", go = { on.details(e) })
            Line(Ic.TRASH, "Move to Trash", color = c.danger, go = { on.trashOne(e) })
        }
        is Menu.Favourites -> {
            SheetHead("Favourite folders", if (s.dir == ui.root) "Tap a star to show a folder on Home" else "In ${s.dir.removePrefix("${ui.root}/").replace("/", " › ")}")
            if (s.dir != ui.root) Line(Ic.BACK, "Back", go = { on.chooseFavourites(s.dir.substringBeforeLast('/')) })
            if (s.folders.isEmpty()) T("No folders in here", Modifier.padding(20.dp, 10.dp), color = c.mute)
            for (path in s.folders) {
                val name = path.substringAfterLast('/'); val chosen = path in s.chosen
                Line(Ic.FOLDER, name, modifier = Modifier.chosen(chosen), go = { on.favourite(path) }) {
                    Icon(Ic.STAR, 20.dp, if (chosen) c.accent else c.mute.copy(alpha = .35f), 2.4f)
                    Box(Modifier.size(44.dp).semantics { contentDescription = "Look inside $name" }.tap(sink = .85f) { on.chooseFavourites(path) }, Alignment.Center) { Icon(Ic.NEXT, 18.dp, c.mute) }
                }
            }
            Main("Done", Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp), onClick = { on.sheet(null) })
        }
        Menu.SideBar -> RailSettings(ui.rail, on)
        is Menu.GoTo -> {
            SheetHead("Open a path", "A folder or file, in a new tab")
            val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Field(s.text, on::typed, Modifier.padding(16.dp, 6.dp).fillMaxWidth().focusRequester(focus).background(c.ink.copy(alpha = .08f), RoundedCornerShape(16.dp)).padding(16.dp, 14.dp), hint = "Download/Music", done = on::submitPath)
            s.problem?.let { T(it, Modifier.padding(20.dp, 2.dp), 14.sp, color = c.danger, lines = 3) }
            Main("Open", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp), s.text.isNotBlank(), on::submitPath)
        }
        is Menu.Arrived -> {
            val one = s.paths.singleOrNull()
            SheetHead(s.label, "Shared with Tidy, ${Sizes.text(s.size)}")
            if (one != null) Line(Ic.OPEN, "Open", if (Opens.of(one.substringAfterLast('/')) == null) "In another app" else "Here in Tidy", go = { on.open(one) })
            Line(Ic.DOWN, "Save to Downloads", go = { on.keepInDownloads(s.paths) })
            Main("Save to a folder", Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp)) { on.keep(s.paths) }
        }
        is Menu.Many -> {
            SheetHead(s.title, "In ${folderOf(s.paths[0], ui.root)}")
            Line(Ic.ZIP, "Compress", "Pack into a ZIP or 7z file", go = { on.compress(s.paths) })
            Line(Ic.INFO, "Total size", go = on::weighMarked)
        }
        is Menu.Pack -> {
            SheetHead("Compress", "Saved in ${folderOf("${s.into}/x", ui.root)}")
            Field(s.name, on::typed, Modifier.padding(16.dp, 6.dp).fillMaxWidth().background(c.ink.copy(alpha = .08f), RoundedCornerShape(16.dp)).padding(16.dp, 14.dp), hint = "Name", done = on::packGo)
            s.problem?.let { T(it, Modifier.padding(20.dp, 2.dp), 14.sp, color = c.danger, lines = 3) }
            Segments(Packing.entries.map { it to it.label }, s.kind, pick = on::packAs)
            T(if (s.kind == Packing.ZIP) "Opens on almost anything" else "Usually smaller, and slower to make", Modifier.padding(20.dp, 8.dp), 14.sp, color = c.mute, lines = 2)
            Main("Compress", Modifier.padding(16.dp, 4.dp, 16.dp, 0.dp), s.name.isNotBlank(), on::packGo)
        }
        is Menu.Details -> {
            SheetHead(s.name)
            for ((label, value) in s.lines) Row(Modifier.padding(20.dp, 7.dp), Arrangement.spacedBy(16.dp)) { T(label, Modifier.weight(.3f), 14.sp, color = c.mute); T(value, Modifier.weight(.7f), 15.sp, lines = 4) }
        }
        is Menu.Clash -> {
            SheetHead(s.title, s.sub)
            for ((choice, ic, label, sub) in listOf(
                Choice4(OnClash.KEEP_BOTH, Ic.COPY, "Keep both", if (s.newName.isEmpty()) "The new ones get a number" else "It becomes ${s.newName}"),
                Choice4(OnClash.SKIP, Ic.NEXT, if (s.newName.isEmpty()) "Skip these" else "Skip this file", "Leaves what’s here"),
                Choice4(OnClash.REPLACE, Ic.UNDO, "Replace", "What’s here goes to Trash"),
            )) Line(ic, label, sub, modifier = Modifier.chosen(choice == s.choice), go = { on.clashChoice(choice) }) { Picked(choice == s.choice) }
            Main(when (s.choice) { OnClash.KEEP_BOTH -> "Keep both"; OnClash.SKIP -> "Skip"; OnClash.REPLACE -> "Replace" }, Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp), onClick = on::clashGo)
        }
    }
}

private data class Choice4(val choice: OnClash, val icon: Ic, val label: String, val sub: String)

/** The folder holding [path], the way the app writes it. */
private fun folderOf(path: String, root: String) =
    path.substringBeforeLast('/').let { dir -> if (dir == root) "Phone" else dir.removePrefix("$root/").replace("/", " › ") }
