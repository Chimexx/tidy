package com.chimezie.tidy

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Source
import com.chimezie.tidy.data.Engine
import com.chimezie.tidy.data.GenreLookup
import com.chimezie.tidy.ui.Screen
import com.chimezie.tidy.ui.Sheet
import com.chimezie.tidy.ui.Switch
import com.chimezie.tidy.ui.newName
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import android.os.Looper

/** The real logic working on real files in a temporary folder. */
@RunWith(RobolectricTestRunner::class)
class FlowTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var e: Engine
    private lateinit var m: TidyModel
    private var asked = ArrayList<String>()
    private var answer: (String) -> String = { throw IOException("offline") }
    private val old = System.currentTimeMillis() - 3_600_000

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        root = tmp.newFolder("phone")
        e = Engine(app, root, { true }, GenreLookup({ asked += it; answer(it) }, {}))
        e.store.setUp = true
    }

    private fun put(path: String, text: String = path, at: Long = old) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text); setLastModified(at) }
    private fun has(path: String) = File(root, path).exists()
    private fun start() { m = TidyModel(e, showFor = 0); settle() }
    private val ui get() = m.ui.value

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!ok()) { shadowOf(Looper.getMainLooper()).idle(); if (System.currentTimeMillis() > end) fail(org.robolectric.shadows.ShadowLog.getLogsForTag("Tidy").joinToString { it.throwable?.stackTraceToString().orEmpty() } + "\nnever: $what. On ${ui.screen}, toast=${ui.toast?.text}, sheet=${ui.sheet}"); Thread.sleep(10) }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun settle() = until("finished looking") { !ui.busy && ui.dupes != null }

    @Test fun sortsAFolderAndPutsItBack() {
        put("Download/Lease.pdf"); put("Download/app.apk"); put("Download/a.jpg"); put("Download/odd.xyz"); put("Download/coming.pdf.crdownload"); put("Download/just now.pdf", at = System.currentTimeMillis())
        start()
        assertEquals(3, ui.sources.first { it.id == "downloads" }.count); assertEquals(listOf("odd.xyz"), ui.inbox.map { it.name })
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }
        m.toggleGroup("Apps"); m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Documents/PDFs/Lease.pdf")); assertTrue(has("Pictures/Images/a.jpg")); assertTrue("unticked stays", has("Download/app.apk")); assertTrue(has("Download/just now.pdf"))
        assertEquals(2, ui.sort!!.moved)
        m.undoSort(); until("back") { has("Download/Lease.pdf") && has("Download/a.jpg") }
        assertFalse(has("Documents/PDFs/Lease.pdf"))
    }

    @Test fun asksBeforeUsingATakenName() {
        put("Download/Lease.pdf", "new"); put("Documents/PDFs/Lease.pdf", "old"); start()
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }
        m.sort(); until("asked") { ui.sheet is Sheet.Clash }
        assertEquals(listOf("Lease.pdf" to "Lease (2).pdf"), (ui.sheet as Sheet.Clash).names)
        m.clash(true); until("done") { ui.screen == Screen.DONE }
        assertEquals("old", File(root, "Documents/PDFs/Lease.pdf").readText()); assertEquals("new", File(root, "Documents/PDFs/Lease (2).pdf").readText())
    }

    @Test fun whatsAppFilesAreCopiedOnce() {
        val wa = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"
        put("$wa/Lease.pdf"); start()
        assertEquals(1, ui.sources.first { it.id == "whatsapp" }.count)
        m.openSource("whatsapp"); until("preview") { ui.screen == Screen.PREVIEW }; assertTrue(ui.copies)
        m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("$wa/Lease.pdf")); assertTrue(has("Documents/PDFs/Lease.pdf"))
        until("counted") { ui.sources.first { it.id == "whatsapp" }.count == 0 }
        until("looked again") { !ui.busy }
        assertTrue("WhatsApp's own copy is never offered for removal", ui.dupes!!.flatMap { it.gone }.none { "whatsapp" in it.path })
    }

    @Test fun filingTwoAlikeSuggestsARule() {
        put("Download/Invoice_1.docx"); put("Download/Invoice_2.docx"); start()
        val bin = ui.bins.indexOfFirst { it.name == "Receipts" }
        m.file(bin); until("one filed") { ui.filed == 1 }; assertNull(ui.sheet)
        m.file(ui.bins.indexOfFirst { it.name == "Receipts" }); until("asked") { ui.sheet is Sheet.Suggest }
        m.acceptSuggestion(); until("saved") { ui.sheet == null }
        assertEquals(listOf("invoice"), e.store.rules[0].words)
        m.undoInbox(); until("back") { has("Download/Invoice_1.docx") && has("Download/Invoice_2.docx") }
    }

    @Test fun removesDuplicatesTidiesNamesAndUndoesBoth() {
        put("Movies/Videos/tour (1).mp4", "same film"); put("Download/tour.mp4", "same film"); start()
        val d = ui.dupes!!.single(); assertEquals("tour (1).mp4", d.kept!!.name); assertEquals("tour.mp4", d.newName)
        m.acceptDupes(); m.confirm(); until("home") { ui.toast?.undo == true }
        assertTrue(has("Movies/Videos/tour.mp4")); assertFalse(has("Movies/Videos/tour (1).mp4")); assertFalse(has("Download/tour.mp4")); assertEquals(1, e.trash.list().size)
        m.undoToast(); until("back") { has("Download/tour.mp4") && has("Movies/Videos/tour (1).mp4") }
        assertTrue(e.trash.list().isEmpty())
    }

    @Test fun nothingIsRemovedIfTheKeptFileHasGone() {
        put("Movies/Videos/tour.mp4", "same film"); put("Download/tour.mp4", "same film"); start()
        File(root, "Movies/Videos/tour.mp4").delete()
        m.acceptDupes(); m.confirm(); until("told") { ui.toast != null }
        assertTrue(has("Download/tour.mp4"))
    }

    @Test fun looksUpAnArtistOnceAndRemembers() {
        answer = { u -> if ("itunes" in u) """{"results":[{"artistName":"Someone Else","primaryGenreName":"Rock"},{"artistName":"Kola Vibez & Ada","primaryGenreName":"Afro-Pop"}]}""" else """{"artists":[]}""" }
        put("Download/Kola Vibez - Midnight.mp3"); put("Download/Kola Vibez - Sunrise.mp3"); start()
        until("sorted by genre") { ui.genres.first { it.look.name == "Afrobeats" }.count == 2 }
        assertEquals(1, asked.size); assertTrue("only names are sent", "Midnight" in asked[0] || "Sunrise" in asked[0])
        m.refresh(); settle(); assertEquals(1, asked.size)
        m.go(Screen.GENRES); m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Music/Afrobeats/Kola Vibez - Midnight.mp3"))
    }

    @Test fun fallsBackToMusicBrainzAndThenToYou() {
        answer = { u -> if ("itunes" in u) """{"results":[]}""" else if ("Ada" in u) """{"artists":[{"score":100,"name":"Ada","tags":[{"name":"gospel","count":3},{"name":"pop","count":1}]}]}""" else """{"artists":[]}""" }
        put("Download/Ada - Joy.mp3"); put("Download/Tobi North - Hey.mp3"); start()
        until("gospel") { ui.genres.first { it.look.name == "Gospel" }.count == 1 }
        until("one left") { ui.artists.count { it.genre == null } == 1 && ui.genreNote.isEmpty() }
        m.chooseArtist(ui.artists.first { it.genre == null }); m.setGenre("Fuji")
        until("yours") { ui.genres.first { it.look.name == "Fuji" }.count == 1 }
        assertEquals("Fuji", e.artists.genre("tobi north"))
    }

    @Test fun offlineIsNotRememberedAsUnknown() {
        put("Download/Ada - Joy.mp3"); start(); until("noted") { ui.genreNote.startsWith("Offline") }
        assertTrue(e.artists.shouldSearch("Ada"))
    }

    @Test fun whenAppleIsBusyItAsksMusicBrainzThenComesBack() {
        var at = 0L; var apple = 0
        val l = GenreLookup({ u ->
            if ("itunes" in u) { apple++; if (at < 60_000) throw GenreLookup.Busy(); """{"results":[{"artistName":"Tobi North","primaryGenreName":"Hip-Hop/Rap"}]}""" }
            else if ("Ada" in u) """{"artists":[{"score":100,"name":"Ada","tags":[{"name":"gospel","count":3}]}]}""" else """{"artists":[]}"""
        }, { at += it }, { at })
        val app = ApplicationProvider.getApplicationContext<Application>(); val e2 = Engine(app, root, { true }, l)
        val songs = listOf("Ada - Joy.mp3", "Tobi North - Hey.mp3").map { FileItem(put("Download/$it").path, 1, 1) }
        assertEquals(Engine.Learned.ALL, e2.learn(songs, { false }, rounds = 3))
        assertEquals("Gospel", e2.artists.genre("Ada")); assertEquals("Hip-hop", e2.artists.genre("Tobi North")); assertEquals("left alone while resting", 2, apple)
    }

    @Test fun nothingGoesOnlineWhenSwitchedOff() {
        e.store.switches -= Switch.ONLINE; put("Download/Ada - Joy.mp3"); start(); Thread.sleep(200); assertTrue(asked.isEmpty())
    }

    @Test fun autoSortsOnlyWhatWasAskedFor() {
        put("Download/Lease.pdf"); assertEquals(0, e.auto()); assertTrue(has("Download/Lease.pdf"))
        e.store.auto = setOf("downloads"); put("Documents/Other.pdf")
        assertEquals(1, e.auto()); assertTrue(has("Documents/PDFs/Lease.pdf")); assertTrue(has("Documents/Other.pdf"))
        assertTrue(e.history.all().single().auto); assertEquals("1 new file moved", e.history.all().single().title)
        assertEquals("nothing left to do", 0, e.auto())
    }

    @Test fun searchMovesRenamesAndTrashes() {
        put("Download/school fees.pdf"); start()
        m.go(Screen.SEARCH); m.search("fees SCHOOL"); until("found") { ui.hits.size == 1 }
        m.openFile(ui.hits[0]); m.rename(); m.typed("Fees"); m.submitName(); until("renamed") { has("Download/Fees.pdf") }
        until("found again") { ui.toast?.text == "Renamed" }; m.search("fees"); until("listed") { ui.hits.any { it.name == "Fees.pdf" } }
        m.openFile(ui.hits.first { it.name == "Fees.pdf" }); m.move(); m.newFolder(); m.typed("School"); m.submitName(); until("moved") { has("Documents/School/Fees.pdf") }
        until("listed there") { ui.hits.any { it.folder.endsWith("School") } }
        m.openFile(ui.hits.first { it.folder.endsWith("School") }); m.trashFile(); m.confirm(); until("gone") { !has("Documents/School/Fees.pdf") }
        until("undo offered") { ui.toast?.undo == true }; m.undoToast(); until("back") { has("Documents/School/Fees.pdf") }
    }

    @Test fun readsPicturesAndPairsUpCopies() {
        fun picture(path: String, w: Int, h: Int) = File(root, path).apply {
            parentFile!!.mkdirs(); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            for (y in 0 until h) for (x in 0 until w) { val v = ((Math.sin(x * 9.0 / w) + Math.cos(y * 7.0 / h + x * 4.0 / w)) * 60 + 128).toInt().coerceIn(0, 255); b.setPixel(x, y, android.graphics.Color.rgb(v, v, v)) }
            outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; setLastModified(old)
        }
        picture("Download/art.png", 200, 200); picture("Pictures/art - Copy.png", 400, 400); start()
        val d = ui.dupes!!.single(); assertEquals("400×400", d.group.versions[d.keep!!].quality); assertEquals("art.png", d.newName)
    }

    @Test fun historyCanUndoOneFile() {
        put("Download/a.pdf"); put("Download/b.pdf"); start()
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }; m.sort(); until("done") { ui.screen == Screen.DONE }
        m.go(Screen.HISTORY); m.openSession(ui.sessions[0]); m.undoEntry(ui.session!!.entries.indexOfFirst { it.name == "a.pdf" })
        until("one back") { has("Download/a.pdf") }; assertTrue(has("Documents/PDFs/b.pdf"))
        until("shown") { ui.session!!.live == 1 }; assertEquals(Act.MOVE, ui.session!!.entries[0].act)
    }

    @Test fun lookupUnderstandsBadAnswers() {
        val l = GenreLookup({ """{"results":[{"artistName":"Ada","primaryGenreName":"Classical"}]}""" }, {})
        assertNull(l.find("Ada", null))
        e.artists.remember("Ada", "Pop", Source.YOU); assertEquals("Pop", e.genreOf(FileItem(put("Download/Ada - Joy.mp3").path, 1, 1)))
    }
}
