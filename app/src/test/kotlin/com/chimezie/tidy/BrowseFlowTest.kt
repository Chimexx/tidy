package com.chimezie.tidy

import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.browse.Viewer
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.chimezie.tidy.browse.Arrival
import com.chimezie.tidy.browse.Arrivals
import com.chimezie.tidy.browse.BrowseModel
import com.chimezie.tidy.browse.Naming
import com.chimezie.tidy.browse.Category
import com.chimezie.tidy.browse.Sheet
import com.chimezie.tidy.browse.Task
import com.chimezie.tidy.browse.Transfers
import com.chimezie.tidy.core.browse.End
import com.chimezie.tidy.core.browse.Outcome
import com.chimezie.tidy.core.browse.Request
import com.chimezie.tidy.browse.Volume
import com.chimezie.tidy.browse.ViewMode
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.RailItem
import com.chimezie.tidy.data.Engine
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The browser working on real files in a temporary folder. */
@RunWith(RobolectricTestRunner::class)
class BrowseFlowTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var e: Engine
    private lateinit var m: BrowseModel

    @Before fun setUp() {
        root = tmp.newFolder("phone")
        e = Engine(ApplicationProvider.getApplicationContext<Application>(), root, { true })
        put("Download/a.pdf"); put("Download/b.jpg"); put("Download/.secret"); put("VidMate/Video/clip.mp4")
    }

    private fun put(path: String, text: String = path) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun has(path: String) = File(root, path).exists()
    private val ui get() = m.ui.value
    private fun names() = ui.pane!!.rows.orEmpty().map { it.name }
    private fun row(n: String) = ui.pane!!.rows!!.first { it.name == n }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!ok()) { shadowOf(Looper.getMainLooper()).idle(); if (System.currentTimeMillis() > end) fail("never: $what. rows=${ui.pane?.rows?.map { it.name }} toast=${ui.toast?.text} sheet=${ui.sheet}"); Thread.sleep(10) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start() {
        m = BrowseModel(e, Transfers(e.transfer, run = { it.run() }), { listOf(Volume("Phone", root.path, 0, 0, false)) }, Dispatchers.Unconfined)
        until("listed") { ui.pane?.rows != null }
    }

    private fun open(path: String) { m.openHere("${root.path}/$path"); until("opened $path") { ui.pane!!.path.endsWith(path) && ui.pane!!.rows != null } }

    private fun view(path: String) { m.open("${root.path}/$path"); until("viewing $path") { ui.viewer != null && ui.viewer !is Viewer.Loading } }

    @Test fun homeIsThereTheMomentTheAppOpens() {
        start(); m.refresh(); until("home") { ui.home.recent.isNotEmpty() }; val was = ui.home
        until("kept") { e.store.home != null }
        m = BrowseModel(e, Transfers(e.transfer, run = { it.run() }), { listOf(Volume("Phone", root.path, 0, 0, false)) })
        assertEquals("shown before anything is read", was, ui.home)
        // Home is brought up to date afterwards.
        put("Download/new.pdf"); e.forget(); m.refresh(); until("updated") { ui.home.recent.any { it.name == "new.pdf" } }
    }

    @Test fun editsATextFileAndAsksBeforeDroppingChanges() {
        put("Download/list.txt", "rice"); start(); view("Download/list.txt")
        m.edit(true); m.draft("rice\nbeans"); assertTrue((ui.viewer as Viewer.Text).changed)
        assertTrue(m.back()); assertTrue((ui.viewer as Viewer.Text).leaving); m.keepEditing()
        m.save(); until("saved") { File(root, "Download/list.txt").readText() == "rice\nbeans" && !(ui.viewer as Viewer.Text).changed }
        m.draft("gone"); m.closeViewer(); m.discard(); assertNull(ui.viewer)
        assertEquals("rice\nbeans", File(root, "Download/list.txt").readText())
    }

    @Test fun packsMarkedFilesThenUnpacksTheZip() {
        start(); open("Download"); m.compress(listOf("${root.path}/Download/a.pdf", "${root.path}/Download/b.jpg"))
        val sheet = ui.sheet as Sheet.Pack; m.typed("Bundle"); m.packGo()
        until("packed") { has("Download/Bundle.zip") }; assertEquals(Packing.ZIP, sheet.kind)
        view("Download/Bundle.zip"); assertEquals(listOf("a.pdf", "b.jpg"), (ui.viewer as Viewer.Archive).rows.map { it.name })
        m.extract(); until("unpacked") { has("Download/Bundle/a.pdf") && has("Download/Bundle/b.jpg") }
    }

    @Test fun savesWhatAnotherAppShares() {
        start(); open("VidMate")
        val evil = Arrivals.safe("../../Download/a.pdf"); assertEquals("a.pdf", evil); assertEquals("Shared file", Arrivals.safe(".."))
        m.receive(Arrivals(listOf(Arrival(evil) { "one".byteInputStream() }, Arrival(evil) { "two".byteInputStream() }), false))
        until("asked") { ui.sheet is Sheet.Arrived }
        m.keep((ui.sheet as Sheet.Arrived).paths); assertTrue(ui.clip!!.shared); m.paste()
        until("saved") { has("VidMate/a.pdf") && has("VidMate/a (2).pdf") && ui.lent.isEmpty() }
        assertEquals("one", File(root, "VidMate/a.pdf").readText())
    }

    @Test fun opensWhatAnotherAppShows() {
        start(); m.receive(Arrivals(listOf(Arrival("note.txt") { "hi".byteInputStream() }), true))
        until("shown") { ui.viewer is Viewer.Text }
        assertEquals("Save it to make changes", (ui.viewer as Viewer.Text).readOnly)
        m.closeViewer(); assertTrue(ui.lent.isEmpty())
        val own = put("Download/own.txt"); m.receive(Arrivals(listOf(Arrival("own.txt", own) { own.inputStream() }), true))
        until("own") { ui.viewer is Viewer.Text }; assertNull((ui.viewer as Viewer.Text).readOnly)
    }

    @Test fun aCardIsReadSearchedAndKeepsItsOwnTrash() {
        val card = tmp.newFolder("card"); File(card, "Movies").mkdirs(); File(card, "Movies/trip.mp4").writeText("x")
        e = Engine(ApplicationProvider.getApplicationContext<Application>(), root, { true }, cards = { listOf(card) }); start()
        m.openHere(Category.VIDEOS.path); until("listed with the phone's") { ui.pane!!.rows.orEmpty().map { it.name }.toSet() == setOf("trip.mp4", "clip.mp4") }
        m.trashOne(row("trip.mp4")); until("deleted") { !File(card, "Movies/trip.mp4").exists() && ui.toast?.undo == true }
        assertEquals(1, File(card, ".TidyTrash").listFiles()!!.count { it.name.endsWith("trip.mp4") })
        m.undo(); until("back") { File(card, "Movies/trip.mp4").exists() }
    }

    @Test fun onlyALongDeleteIsShown() {
        start(); val line = Transfers(e.transfer); val request = Request(Op.MOVE, listOf("${root.path}/Download/a.pdf"), "${root.path}/Download")
        fun delete(millis: Long) = Task("Deleting", "deleted", { 10 }, deleting = true) { w -> repeat(10) { Thread.sleep(millis / 10); w.wrote(1) }; Outcome(1, emptyList(), emptyList(), End.DONE, emptyList()) }
        val seen = java.util.Collections.synchronizedList(ArrayList<com.chimezie.tidy.browse.Moving>())
        fun watch(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { line.moving.value?.let(seen::add); Thread.sleep(5) } }
        line.add(request, OnClash.KEEP_BOTH, "a.pdf", "Trash", delete(50)); watch(1_000); assertTrue(seen.isEmpty())
        line.add(request, OnClash.KEEP_BOTH, "a.pdf", "Trash", delete(1_500)); watch(2_200)
        assertTrue(seen.isNotEmpty() && seen.all { it.deleting }); assertNull(line.moving.value)
    }

    @Test fun remembersWhereTheTabsGo() {
        start(); assertFalse(ui.tabsBottom); m.tabsBottom(true); assertTrue(ui.tabsBottom)
        start(); assertTrue(ui.tabsBottom); m.tabsBottom(false)
    }

    @Test fun browsesAndGoesBackUpToTheTop() {
        start(); assertEquals(listOf("Download", "VidMate"), names())
        open("Download"); assertEquals(listOf("Phone", "Download"), ui.pane!!.crumbs.map { it.first })
        assertFalse(".secret" in names()); m.showHidden(); until("hidden") { ".secret" in names() }
        assertTrue(m.back()); until("up") { names() == listOf("Download", "VidMate") }
        assertFalse(m.back())
    }

    @Test fun copiesIntoAnotherTabAndUndoes() {
        start(); open("Download"); m.hold(row("a.pdf")); m.tap(row("b.jpg")); assertEquals(2, ui.selected.size)
        m.pickUp(Op.COPY); assertEquals("Downloads", ui.clip!!.from)
        m.openTab("${root.path}/VidMate/Video"); until("tab") { ui.panes.size == 2 && ui.pane!!.rows != null }
        m.paste(); until("copied") { has("VidMate/Video/a.pdf") && has("VidMate/Video/b.jpg") && "a.pdf" in names() && ui.toast?.text == "2 files copied to VidMate › Video" }
        assertNull(ui.clip); assertTrue(has("Download/a.pdf")); assertEquals("2 files copied", e.history.all().single().title)
        m.undo(); until("undone") { !has("VidMate/Video/a.pdf") && "a.pdf" !in names() }
    }

    @Test fun aTakenNameAsksFirst() {
        put("VidMate/Video/a.pdf", "old")
        start(); open("Download"); m.copyOne(row("a.pdf"), Op.MOVE); open("VidMate/Video")
        m.paste(); until("asked") { ui.sheet is Sheet.Clash }
        assertEquals("Video already has a.pdf", (ui.sheet as Sheet.Clash).title); assertEquals("a (2).pdf", (ui.sheet as Sheet.Clash).newName)
        m.clashChoice(OnClash.KEEP_BOTH); m.clashGo(); until("moved") { has("VidMate/Video/a (2).pdf") && !has("Download/a.pdf") }
        assertEquals("old", File(root, "VidMate/Video/a.pdf").readText())
    }

    @Test fun whatsAppFilesAreCopiedNotMoved() {
        put("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/w.jpg")
        start(); open("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images")
        m.copyOne(row("w.jpg"), Op.MOVE); open("Download"); m.paste()
        until("copied") { has("Download/w.jpg") }
        assertTrue(has("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/w.jpg"))
    }

    @Test fun makesRenamesHidesAndDeletes() {
        start(); open("Download")
        m.naming(Naming.FOLDER); m.typed("Receipts"); m.submitName(); until("made") { "Receipts" in names() }
        m.naming(Naming.FOLDER); m.typed("Receipts"); m.submitName(); until("refused") { (ui.sheet as? Sheet.Name)?.problem == "Receipts is already here" }
        m.sheet(null)
        m.rename(row("a.pdf")); m.typed("lease.pdf"); m.submitName(); until("renamed") { "lease.pdf" in names() }
        m.undo(); until("name back") { "a.pdf" in names() }
        m.hide(row("a.pdf")); until("hidden") { has("Download/.a.pdf") && "a.pdf" !in names() }
        m.trashOne(row("b.jpg")); until("trashed") { "b.jpg" !in names() && e.trash.list().size == 1 }
        m.undo(); until("back") { has("Download/b.jpg") }
    }

    @Test fun onlyThePickedFoldersAreFavourites() {
        start(); m.refresh(); until("home") { ui.home.volumes.isNotEmpty() }
        assertTrue(ui.home.favourites.isEmpty())
        m.chooseFavourites(); until("picker") { ui.sheet is Sheet.Favourites }
        m.favourite("${root.path}/VidMate")
        assertEquals(setOf("${root.path}/VidMate"), (ui.sheet as Sheet.Favourites).chosen)
        assertEquals(listOf("${root.path}/VidMate"), ui.home.favourites)
        m.favourite("${root.path}/VidMate"); assertTrue(ui.home.favourites.isEmpty())
    }

    @Test fun aNewFileCanBeCopiedFromHome() {
        start(); m.refresh(); until("home") { ui.home.recent.isNotEmpty() }
        val e = ui.home.recent.first()
        m.actions(e); assertTrue((ui.sheet as Sheet.Item).fromHome)
        m.copyOne(e, Op.COPY); assertEquals(listOf(e.path), ui.clip!!.paths)
    }

    @Test fun closesAllTabsAndRemembersTheSideBar() {
        start(); m.openTab("${root.path}/Download"); m.openTab("${root.path}/VidMate"); assertEquals(3, ui.panes.size)
        m.closeAllTabs(); assertEquals(listOf(root.path), ui.panes.map { it.path })
        m.rail(ui.rail.toggle(RailItem.COPY).copy(right = true))
        val again = BrowseModel(e, Transfers(e.transfer, run = { it.run() }), { listOf(Volume("Phone", root.path, 0, 0, false)) }, Dispatchers.Unconfined)
        assertTrue(RailItem.COPY in again.ui.value.rail.off); assertTrue(again.ui.value.rail.right)
    }

    @Test fun listsEveryRecentFile() {
        start(); m.openHere(Category.RECENT.path); until("recent") { ui.pane?.rows?.size == 3 }
        assertEquals(setOf("a.pdf", "b.jpg", "clip.mp4"), names().toSet())
    }

    @Test fun copiesAPathAndOpensATabFromIt() {
        start(); open("Download"); m.copyPath("${root.path}/VidMate/Video")
        m.openPath(); assertEquals("${root.path}/VidMate/Video", (ui.sheet as Sheet.GoTo).text)
        m.submitPath(); until("opened") { ui.panes.size == 2 && names() == listOf("clip.mp4") }
        m.openPath(); m.typed("Nowhere"); m.submitPath(); assertEquals("Nothing is at that path", (ui.sheet as Sheet.GoTo).problem)
        m.typed("Download/a.pdf"); m.submitPath(); until("shows the file") { ui.panes.size == 3 && ui.pane!!.path.endsWith("Download") && ui.arrived.single().endsWith("a.pdf") }
    }

    @Test fun keepsAndroidsOwnFoldersWhereTheyAre() {
        start(); m.trashOne(row("Download"))
        until("refused") { ui.toast?.text == "Android needs Download where it is" }
        assertTrue(has("Download/a.pdf"))
    }

    @Test fun remembersTheViewOfEachFolderAndListsByKind() {
        start(); open("Download"); m.view(ViewMode.GRID); until("grid") { ui.pane!!.view == ViewMode.GRID }
        open("VidMate"); assertEquals(ViewMode.LIST, ui.pane!!.view)
        open("Download"); assertEquals(ViewMode.GRID, ui.pane!!.view)
        m.openHere(Category.VIDEOS.path); until("videos") { names() == listOf("clip.mp4") }
    }
}
