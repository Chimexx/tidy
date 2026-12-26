package com.chimezie.tidy.browse

import androidx.compose.runtime.Immutable
import com.chimezie.tidy.core.browse.Rail
import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.core.browse.Entry
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.Request
import com.chimezie.tidy.core.browse.SortBy
import com.chimezie.tidy.core.browse.Split
import com.chimezie.tidy.ui.Toast

enum class ViewMode(val label: String) { LIST("List"), DETAILS("Details"), GRID("Grid"), LARGE("Large") }

/** What a tab is showing, which decides its picture. */
enum class Place { FOLDER, PHONE, CARD, KIND }

/** One tab as drawn. [rows] is null while it is still being read, and [closed] when Android won't open it. */
@Immutable
data class Pane(
    val id: Int, val path: String, val title: String, val place: Place = Place.FOLDER,
    /** Name and path, outermost first, ending with this one. */
    val crumbs: List<Pair<String, String>> = emptyList(),
    val rows: List<Entry>? = null, val closed: Boolean = false,
    val view: ViewMode = ViewMode.LIST, val sort: SortBy = SortBy.NAME,
)

/** Files picked up and waiting to be put down. */
@Immutable data class Clip(val op: Op, val paths: List<String>, val from: String, val label: String, /** Shared by another app and not on the phone yet. */ val shared: Boolean = false)

/** The copy or move running now. */
@Immutable
data class Moving(
    val op: Op, val label: String, val into: String, val intoPath: String, val done: Long, val total: Long,
    val secondsLeft: Long?, val speed: Long, val paused: Boolean, val waiting: Int,
    /** Said instead of "Copying" or "Moving", for packing and unpacking. */
    val doing: String? = null,
) {
    val part: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

enum class Naming { FOLDER, FILE, RENAME }

sealed interface Sheet {
    data object View : Sheet
    data object Create : Sheet
    data object SideBar : Sheet
    data class Name(val kind: Naming, val text: String, val problem: String? = null, val target: String? = null) : Sheet
    /** What can be done with one file or folder. [fromHome] when it was held on Home rather than in its folder. */
    data class Item(val entry: Entry, val favourite: Boolean, val fromHome: Boolean = false) : Sheet
    /** Choosing favourite folders, looking inside [dir]. */
    data class Favourites(val dir: String, val folders: List<String>, val chosen: Set<String>) : Sheet
    /** A path to open in a new tab. */
    data class GoTo(val text: String, val problem: String? = null) : Sheet
    /** Files another app shared, waiting to be opened or saved. */
    data class Arrived(val paths: List<String>, val label: String, val size: Long) : Sheet
    /** Several marked things at once. */
    data class Many(val paths: List<String>, val title: String) : Sheet
    /** Packing [paths] into an archive called [name], put in [into]. */
    data class Pack(val paths: List<String>, val into: String, val name: String, val kind: Packing = Packing.ZIP, val problem: String? = null) : Sheet
    data class Details(val name: String, val lines: List<Pair<String, String>>) : Sheet
    data class Clash(val request: Request, val title: String, val sub: String, val choice: OnClash, val newName: String) : Sheet
}

/** A drive: the phone's own storage, a memory card or a USB stick. */
@Immutable data class Volume(val name: String, val path: String, val total: Long, val free: Long, val removable: Boolean)

@Immutable
data class Home(
    val recent: List<Entry> = emptyList(), val fresh: Int = 0, val favourites: List<String> = emptyList(),
    val volumes: List<Volume> = emptyList(), val trash: Long = 0,
)

@Immutable
data class BrowseUi(
    val root: String = "", val panes: List<Pane> = emptyList(), val at: Int = 0, val overview: Boolean = false,
    val selected: Set<String> = emptySet(), val clip: Clip? = null, val sheet: Sheet? = null, val toast: Toast? = null,
    val moving: Moving? = null, val hidden: Boolean = false, val home: Home = Home(),
    /** Paths that have just arrived, shown tinted. */
    val arrived: Set<String> = emptySet(), val now: Long = 0,
    val rail: Rail = Rail.standard,
    /** Files open over the browser, the one in front last. */
    val viewers: List<Viewer> = emptyList(),
    /** The tabs sit under the files instead of above them. */
    val tabsBottom: Boolean = false,
    /** The two tabs on screen together, or null when there is only one. */
    val split: Split? = null,
    /** Files another app lent, which vanish unless they are saved. */
    val lent: Set<String> = emptySet(),
) {
    val viewer: Viewer? get() = viewers.lastOrNull()
    val pane: Pane? get() = panes.getOrNull(at)
    /** The half not being used, when the screen is split. */
    val across: Pane? get() = split?.let { s -> pane?.let { p -> panes.firstOrNull { it.id == s.other(p.id) } } }
    /** The picked rows in the current tab, in the order shown. */
    val picked: List<Entry> get() = pane?.rows.orEmpty().filter { it.path in selected }
}

/** Everything a tap in the browser can do. Each is empty by default so screens can be drawn on their own. */
interface BrowseDo {
    fun openHere(path: String) {}
    fun openTab(path: String) {}
    fun newTab() {}
    fun showTab(i: Int) {}
    fun closeTab(i: Int) {}
    fun closeAllTabs() {}
    fun closeOtherTabs(i: Int) {}
    fun rail(r: Rail) {}
    fun overview(on: Boolean) {}
    fun tap(e: Entry) {}
    fun hold(e: Entry) {}
    fun selectAll() {}
    fun clearSelection() {}
    fun pickUp(op: Op) {}
    fun paste() {}
    fun dropClip() {}
    fun trash() {}
    fun share() {}
    fun more() {}
    fun sheet(s: Sheet?) {}
    fun view(v: ViewMode) {}
    fun sort(s: SortBy) {}
    fun showHidden() {}
    fun naming(kind: Naming) {}
    fun typed(text: String) {}
    fun submitName() {}
    fun fromClipboard() {}
    fun openWith(path: String) {}
    /** Shows a file in Tidy when it can, otherwise hands it to another app. */
    fun open(path: String) {}
    fun closeViewer() {}
    fun discard() {}
    fun keepEditing() {}
    fun edit(on: Boolean) {}
    fun draft(text: String) {}
    fun save() {}
    fun format() {}
    fun sortTable(column: Int) {}
    fun archiveDir(dir: String) {}
    fun archiveMark(path: String) {}
    fun archiveOpen(path: String) {}
    fun extractChoice(on: Boolean) {}
    fun extract(into: String? = null) {}
    fun extractHere(path: String) {}
    fun compress(paths: List<String>) {}
    fun weighMarked() {}
    fun packAs(kind: Packing) {}
    fun packGo() {}
    fun tabsBottom(on: Boolean) {}
    /** Shows the current tab with tab [i], or with its neighbour. */
    fun splitWith(i: Int? = null) {}
    /** Back to one folder, the one in tab [keep]. */
    fun unsplit(keep: Int) {}
    /** Opens a folder in the half not being used, keeping what is marked in the other. */
    fun openAcross(path: String) {}
    /** Copies or moves what is marked to the other half. */
    fun sendAcross(op: Op) {}
    /** Picks a folder for shared files. */
    fun keep(paths: List<String>) {}
    /** Puts shared files in Downloads. */
    fun keepInDownloads(paths: List<String>) {}
    fun shareOne(path: String) {}
    fun details(e: Entry) {}
    fun hide(e: Entry) {}
    fun trashOne(e: Entry) {}
    fun copyOne(e: Entry, op: Op) {}
    fun rename(e: Entry) {}
    fun favourite(path: String) {}
    fun chooseFavourites(dir: String? = null) {}
    /** Opens the menu for a file held outside its folder. */
    fun actions(e: Entry) {}
    fun showInFolder(path: String) {}
    fun copyPath(path: String) {}
    fun openPath() {}
    fun submitPath() {}
    fun clashChoice(c: OnClash) {}
    fun clashGo() {}
    fun pauseMoving() {}
    fun resumeMoving() {}
    fun cancelMoving() {}
    fun undo() {}
    /** One step back inside the browser. False when there is nothing left to back out of. */
    fun back(): Boolean = false
}
