package com.chimezie.tidy

import com.chimezie.tidy.core.Sort
import com.chimezie.tidy.core.Narrow
import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.RuleEngine
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Source
import com.chimezie.tidy.data.Engine
import com.chimezie.tidy.data.GenreLookup
import com.chimezie.tidy.ui.By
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

    private val wa = "Android/media/com.whatsapp/WhatsApp/Media"

    @Test fun whatsAppIsLeftAloneUntilSetUp() {
        put("$wa/WhatsApp Video/v.mp4"); put("$wa/WhatsApp Documents/receipt.pdf"); start()
        assertFalse(ui.sources.first { it.id == "whatsapp" }.picked); assertTrue(ui.chats.none { it.on }); assertTrue(ui.rules.none { it.source == "whatsapp" })
        e.store.auto = setOf("whatsapp"); assertEquals(0, e.auto()); assertTrue(has("$wa/WhatsApp Video/v.mp4"))
        m.chat(Kind.VIDEO); settle(); until("counted") { ui.sources.first { it.id == "whatsapp" }.count == 1 }
        m.openSource("whatsapp"); until("preview") { ui.screen == Screen.PREVIEW }; assertTrue(ui.copies); assertEquals("rules for any folder don't reach WhatsApp", listOf("v.mp4"), ui.groups.flatMap { it.files }.map { it.name })
        m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("$wa/WhatsApp Video/v.mp4")); assertTrue(has("Movies/WhatsApp copies/v.mp4"))
        until("counted") { ui.sources.first { it.id == "whatsapp" }.count == 0 }; until("looked again") { !ui.busy }
        assertTrue("WhatsApp's own copy is never offered for removal", ui.dupes!!.flatMap { it.gone }.none { "whatsapp" in it.path })
        m.switch(Switch.WHATSAPP); assertTrue("moving is a warned choice", ui.sheet is Sheet.Confirm); assertTrue(Switch.WHATSAPP in e.store.switches)
        m.closeSheet(); m.chat(Kind.VIDEO); until("off") { ui.sources.none { it.id == "whatsapp" && it.picked } }
    }

    @Test fun updatingFromTheFirstVersionTurnsWhatsAppOff() {
        val p = e.context.getSharedPreferences("tidy", 0)
        p.edit().putInt("version", 1).putStringSet("picked", setOf("downloads", "whatsapp")).putStringSet("auto", setOf("whatsapp"))
            .putString("rules", listOf(RuleEngine.starter[0], com.chimezie.tidy.core.Rule("wavideos", "", "Videos", setOf(Kind.VIDEO), source = "whatsapp")).joinToString("\n", transform = RuleEngine::write)).commit()
        val s = com.chimezie.tidy.data.Store(e.context)
        assertEquals(setOf("downloads"), s.picked); assertTrue(s.auto.isEmpty()); assertEquals(listOf("receipts"), s.rules.map { it.id })
    }

    private fun pick(id: String) { until("folders") { ui.screen == Screen.FOLDERS && ui.spots != null }; if (ui.picker!!.from) m.chooseSource(id) else m.chooseFolder(id) }

    @Test fun movesAChosenFolderToAChosenFolder() {
        put("Stuff/a.pdf"); put("Stuff/b.bin"); put("Stuff/deep/c.txt"); put("Documents/School/old.txt"); start()
        m.moveFiles(); assertFalse(ui.edit!!.ready); m.ruleFrom(); pick("/Stuff"); m.ruleTo(); until("folders") { ui.spots != null }
        assertTrue("offers folders already there", ui.spots!!.any { it.path == "Documents/School" }); m.chooseFolder("/Documents/School")
        until("found") { ui.edit?.matches?.size == 2 && ui.edit?.inside == 1 }; m.ruleDeep(); until("deeper") { ui.edit?.matches?.size == 3 }
        assertTrue(ui.edit!!.ready); m.saveRule(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Documents/School/a.pdf")); assertTrue(has("Documents/School/deep/c.txt")); assertFalse(has("Stuff/b.bin")); assertTrue(ui.rules.none { it.dest == "/Documents/School" })
        m.undoSort(); until("back") { has("Stuff/a.pdf") && has("Stuff/deep/c.txt") }; assertTrue(has("Documents/School/old.txt"))
    }

    @Test fun aRuleByEndingIntoAnExistingFolder() {
        put("Download/x.xyz"); put("Download/y.XYZ"); put("Download/z.abc"); put("Documents/Odd/old.txt"); start()
        m.editRule(null); m.ruleBy(By.EXT); until("endings") { ui.edit?.endings?.any { it == "xyz" to 2 } == true }; m.ruleExt("xyz"); m.ruleTo(); pick("/Documents/Odd")
        until("counted") { ui.edit?.matches?.size == 2 }; m.saveRule()
        assertEquals("/Documents/Odd", e.store.rules[0].dest); assertEquals(".xyz files", e.store.rules[0].title)
        until("counted") { ui.sources.first { it.id == "downloads" }.count == 2 }
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }; assertEquals("Odd", ui.groups.single().look.name); m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Documents/Odd/x.xyz")); assertTrue(has("Documents/Odd/y.XYZ")); assertTrue(has("Download/z.abc"))
        m.editRule(0); assertEquals(setOf("xyz"), ui.edit!!.exts); m.deleteRule(); assertTrue(e.store.rules.none { "xyz" in it.exts })
    }

    @Test fun aRuleFromAnyFolderOnThePhone() {
        put("Telegram/a.bin"); start(); m.editRule(null); m.ruleFrom(); pick("/Telegram"); m.ruleBy(By.ALL); m.ruleTo(); pick("Work"); until("counted") { ui.edit?.matches?.size == 1 }; m.saveRule()
        until("sorted from there") { ui.sources.any { it.id == "x:Telegram" && it.picked && it.count == 1 } }; assertEquals("Everything in Telegram", e.store.rules[0].title)
    }

    @Test fun pickedFilesBecomeARuleOrMoveOnce() {
        put("Download/Invoice_1.docx"); put("Download/Invoice_2.docx"); put("Download/letter.docx"); start()
        m.editRule(null); m.ruleBy(By.FILES); until("listed") { ui.opened["Download"]?.size == 3 }; assertEquals("opens where the rule looks", "Download", ui.start)
        ui.opened.getValue("Download").filter { "Invoice" in it.name }.forEach(m::togglePick); m.useFiles()
        assertEquals(Sheet.Like(2, ".docx", "invoice"), ui.sheet); m.likeThese(By.NAME); until("counted") { ui.edit?.matches?.size == 2 }; assertEquals("invoice", ui.edit!!.word); m.ruleTo(); pick("Work")
        m.ruleBy(By.FILES); assertEquals("still ticked", 2, ui.picked.size); m.useFiles(); m.likeThese(By.FILES); until("ready") { ui.edit?.ready == true }
        val rules = e.store.rules; m.saveRule(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Documents/Work/Invoice_1.docx")); assertTrue(has("Download/letter.docx")); assertEquals(rules, e.store.rules)
    }

    @Test fun findsEveryFileOfATypeMovesThemAndRemembers() {
        put("VidMate/Video/a.mp4"); put("VidMate/Video/b.mkv"); put("Telegram/c.mp4"); put("Movies/Videos/done.mp4"); put("Download/d.pdf"); put("$wa/WhatsApp Video/w.mp4"); start()
        m.go(Screen.TYPES); until("listed") { ui.types != null }; assertEquals(3, ui.types!!.first { it.ext == "mp4" }.files)
        m.pickType("mp4"); m.pickType("mkv"); m.showTypes(); assertEquals(4, ui.found!!.size); assertEquals("sorted ones start unticked", 3, ui.picked.size)
        m.moveFound(); pick("Videos"); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Movies/Videos/a.mp4")); assertTrue(has("Movies/Videos/b.mkv")); assertTrue(has("Movies/Videos/c.mp4")); assertTrue(has("$wa/WhatsApp Video/w.mp4"))
        assertEquals(".mkv, .mp4 files to Videos", ui.sort!!.offer); assertTrue(e.store.rules.none { it.exts.isNotEmpty() })
        m.saveOffer(); assertEquals(setOf("mkv", "mp4"), e.store.rules[0].exts); assertTrue(ui.sort!!.offered); assertTrue("looks where they came from", e.store.picked.containsAll(listOf("x:VidMate/Video", "x:Telegram")))
        put("VidMate/Video/next.mp4"); m.refresh(); until("the rule catches new ones") { ui.sources.first { it.id == "x:VidMate/Video" }.count == 1 }
        m.saveOffer(); assertTrue(e.store.rules.none { it.exts.isNotEmpty() })
    }

    @Test fun picksAFileDeepInsideThenOffersARule() {
        put("VidMate/Video/a.mp4"); put("VidMate/Video/b.mp4"); put("VidMate/x.txt"); start()
        m.moveFiles(); m.ruleBy(By.FILES); until("tree") { ui.spots?.any { it.path == "VidMate/Video" } == true }; m.open("VidMate/Video"); until("opened") { ui.opened["VidMate/Video"]?.size == 2 }
        m.tickFolder("VidMate", true); until("all") { ui.picked.size == 3 }; m.tickFolder("VidMate/Video", false); until("one") { ui.picked.size == 1 }; m.tickFolder("VidMate", false); until("none") { ui.picked.isEmpty() }
        m.togglePick(ui.opened.getValue("VidMate/Video").first { it.name == "a.mp4" }); m.useFiles(); m.ruleTo(); pick("Videos"); until("ready") { ui.edit?.ready == true }; m.saveRule(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Movies/Videos/a.mp4")); assertTrue(has("VidMate/Video/b.mp4")); m.saveOffer(); assertEquals("x:VidMate/Video", e.store.rules[0].source)
    }

    @Test fun clearsEmptyFoldersAndPutsThemBack() {
        File(root, "Old app/cache/x").mkdirs(); File(root, "Pictures/Edits").mkdirs(); File(root, "Movies").mkdirs(); put("Notes/a.txt"); start(); until("found") { ui.empties?.size == 2 }
        m.go(Screen.EMPTY); m.spare("Pictures/Edits"); m.clearEmpties(); m.confirm(); until("gone") { !has("Old app") }; assertTrue(has("Pictures/Edits")); assertTrue(has("Movies")); assertTrue(has("Notes/a.txt"))
        until("told") { ui.toast?.text == "3 folders removed" }; m.undoToast(); until("back") { has("Old app/cache/x") }
    }

    @Test fun rulesTravelInAFile() {
        put("Telegram/a.bin"); start(); m.editRule(null); m.ruleFrom(); pick("/Telegram"); m.ruleBy(By.ALL); m.ruleTo(); pick("Work"); until("ready") { ui.edit?.ready == true }; m.saveRule()
        val text = com.chimezie.tidy.data.Backup.write(e.store); val rules = e.store.rules
        assertEquals(rules, com.chimezie.tidy.data.Backup.read(text)!!.rules)
        m.loaded(text); assertEquals("You already have these rules", ui.toast!!.text)
        e.store.rules = RuleEngine.starter; e.store.customSources = emptyList(); e.store.picked = setOf("downloads"); m.loaded(text); assertTrue(ui.sheet is Sheet.Confirm); m.confirm()
        until("added") { e.store.rules.size == RuleEngine.starter.size + 1 }; assertEquals("Everything in Telegram", e.store.rules.last().title); assertTrue("x:Telegram" in e.store.picked)
        m.loaded("not a rules file"); assertEquals("That isn’t a Tidy rules file", ui.toast!!.text)
        assertTrue("never outside the phone's own folders", com.chimezie.tidy.data.Backup.read(text.replace("\"Work\"", "\"/../../data\""))!!.rules.none { ".." in it.dest })
    }

    @Test fun mergesMarkedFoldersAndUndoes() {
        put("Work A/a.txt"); put("Work B/a.txt"); put("Work B/sub/b.txt"); start()
        m.go(Screen.MERGE); until("listed") { ui.spots?.any { it.path == "Work B/sub" } == true }
        m.mark("/Work A"); m.merge(); assertNull("needs two", ui.sheet); m.mark("/Work B"); m.merge(); until("asked") { ui.sheet is Sheet.MergeInto }
        assertEquals("/Work B", (ui.sheet as Sheet.MergeInto).into); m.mergeInto("/Work A"); until("switched") { (ui.sheet as? Sheet.MergeInto)?.let { it.into == "/Work A" && it.files == 2 } == true }
        m.mergeNow(); until("name taken") { ui.sheet is Sheet.Clash }; m.clash(true); until("done") { ui.screen == Screen.DONE }
        until("emptied folders go") { !has("Work B") }; assertTrue(has("Work A/a (2).txt")); assertTrue(has("Work A/sub/b.txt"))
        m.undoSort(); until("back") { has("Work B/a.txt") && has("Work B/sub/b.txt") }; assertFalse(has("Work A/a (2).txt"))
    }

    @Test fun unsortedSuggestsWhatFitsAndMovesAllAlike() {
        e.store.customSources = listOf("Applications"); e.store.picked += "x:Applications"
        repeat(3) { put("Applications/app$it.apk") }; put("Applications/other.xyz"); start()
        until("waiting") { ui.inbox.size == 4 }; while (ui.inbox[0].ext != "apk") m.skip()
        assertEquals("Apps", ui.bins[0].name); assertTrue(ui.bins.none { it.name == "Receipts" })
        m.alike(); m.file(0); until("all moved") { has("Download/Apps/app0.apk") && has("Download/Apps/app1.apk") && has("Download/Apps/app2.apk") }
        until("told") { ui.toast?.text == "3 files moved to Downloads › Apps" }; assertEquals("last, so other rules come first", setOf("apk"), e.store.rules.last().exts); assertFalse(ui.alike)
        m.undoToast(); until("back") { has("Applications/app0.apk") && has("Applications/app2.apk") }; assertTrue(e.store.rules.none { it.exts.isNotEmpty() })
    }

    @Test fun ticksSeveralThenMovesOrDeletesThem() {
        repeat(4) { put("Download/f$it.xyz") }; put("Documents/Odd/old.txt"); start(); until("waiting") { ui.inbox.size == 4 }
        m.go(Screen.INBOX); m.tick(ui.inbox.filter { it.name in listOf("f0.xyz", "f1.xyz") }, true); m.moveTicked(); assertEquals("Move 2 files to", ui.picker!!.title); pick("/Documents/Odd")
        until("moved") { has("Documents/Odd/f0.xyz") && has("Documents/Odd/f1.xyz") }; until("told") { ui.toast?.text == "2 files moved to Documents › Odd" }; assertTrue(ui.picked.isEmpty()); assertEquals(Screen.INBOX, ui.screen)
        m.undoToast(); until("back") { has("Download/f0.xyz") && has("Download/f1.xyz") }; until("listed") { ui.inbox.size == 4 && !ui.busy }
        m.tick(ui.inbox.take(3), true); m.deleteTicked(); until("deleted") { ui.inbox.size == 1 && e.trash.list().size == 3 }; until("told") { ui.toast?.text == "3 files moved to Trash" }
        m.undoToast(); until("restored") { (0..3).all { has("Download/f$it.xyz") } }; assertTrue(e.trash.list().isEmpty())
        m.moveTicked(); assertEquals("nothing ticked", Screen.INBOX, ui.screen)
        m.peek(ui.inbox[0]); m.peekMove(); assertEquals("the folder just used comes first", "Odd", ui.near[0].name)
    }

    @Test fun deletesFromTheCardAndThePreview() {
        put("Download/a.xyz"); put("Download/b.pdf"); put("Download/c.pdf"); start(); until("waiting") { ui.inbox.size == 1 }
        m.go(Screen.INBOX); m.inboxView(); assertTrue(ui.single); m.deleteTop(); until("gone") { !has("Download/a.xyz") }; until("empty") { ui.inbox.isEmpty() }
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }; m.peek(ui.groups[0].files.first { it.name == "b.pdf" }); m.peekDelete(); until("gone") { !has("Download/b.pdf") && ui.groups.single().count == 1 }; assertEquals(Screen.PREVIEW, ui.screen)
    }

    @Test fun makesAFolderFromWhatWasTyped() {
        put("Download/a.xyz"); start(); until("waiting") { ui.inbox.size == 1 }; m.go(Screen.INBOX); m.tick(ui.inbox, true); m.moveTicked(); m.makeFolder("Trips"); until("moved") { has("Documents/Trips/a.xyz") }
    }

    @Test fun lookingInsideThenChoosingAnywhere() {
        put("Download/tune.xyz"); put("Documents/Odd/old.txt"); start(); until("waiting") { ui.inbox.size == 1 }
        m.go(Screen.INBOX); m.peek(ui.inbox[0]); m.peekMove(); assertNull(ui.peek); pick("/Documents/Odd"); until("moved") { has("Documents/Odd/tune.xyz") }; assertEquals(Screen.INBOX, ui.screen)
        until("Undo is offered") { ui.toast?.undo == true }; m.undoToast(); until("back") { has("Download/tune.xyz") }
    }

    @Test fun changingWhereOneFileGoesBeforeSorting() {
        put("Download/a.pdf"); put("Download/b.pdf"); start(); m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }
        m.peek(ui.groups[0].files.first { it.name == "b.pdf" }); m.peekMove(); pick("Work"); assertEquals(listOf(1, 1), ui.groups.map { it.count }); assertTrue(has("Download/b.pdf"))
        m.sort(); until("done") { ui.screen == Screen.DONE }; assertTrue(has("Documents/PDFs/a.pdf")); assertTrue(has("Documents/Work/b.pdf"))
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
        m.go(Screen.GENRES); assertFalse("Tidy makes no folder by itself", ui.genres[0].home); m.sort(); Thread.sleep(150); assertEquals(Screen.GENRES, ui.screen); assertFalse(has("Music/Afrobeats"))
        m.retarget("Afrobeats"); pick("/Music/Afrobeats"); until("has a folder") { ui.genres.first { it.look.name == "Afrobeats" }.home }; m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Music/Afrobeats/Kola Vibez - Midnight.mp3"))
    }

    @Test fun usesTheMusicFoldersAlreadyThere() {
        put("Music/Hip-hop &RnB/old.mp3"); put("Download/Drake - One.mp3"); put("Download/SZA - Two.mp3"); put("Download/Tyla - Three.mp3")
        e.artists.remember("Drake", "Hip-hop", Source.YOU); e.artists.remember("SZA", "R&B", Source.YOU); e.artists.remember("Tyla", "Pop", Source.YOU); start(); until("songs") { ui.songs != null && ui.genres.sumOf { it.count } == 3 }
        fun g(n: String) = ui.genres.first { it.look.name == n }
        assertEquals("Music › Hip-hop &RnB", g("Hip-hop").to); assertEquals("Music › Hip-hop &RnB", g("R&B").to); assertEquals("Downloads", g("R&B").from); assertFalse(g("Pop").home)
        // Sorting Downloads leaves the song with nowhere to go for the person to place.
        m.openSource("downloads"); until("preview") { ui.screen == Screen.PREVIEW }; assertEquals(setOf("Hip-hop", "R&B"), ui.groups.map { it.look.name }.toSet()); m.sort(); until("done") { ui.screen == Screen.DONE }
        assertTrue(has("Music/Hip-hop &RnB/Drake - One.mp3")); assertTrue(has("Music/Hip-hop &RnB/SZA - Two.mp3")); assertTrue(has("Download/Tyla - Three.mp3")); assertFalse(has("Music/Pop")); assertFalse(has("Music/R&B"))
        until("waiting") { ui.inbox.any { it.name == "Tyla - Three.mp3" } }
    }

    @Test fun showsWhereFilesAreAndWhereTheyGoAndCanChangeIt() {
        e.store.customSources = listOf("VidMate/Video"); e.store.picked = setOf("x:VidMate/Video"); e.store.rules = listOf(com.chimezie.tidy.core.Rule("v", "Videos", "Videos", setOf(Kind.VIDEO)))
        put("VidMate/Video/a.mp4"); put("Movies/Films/old.mp4"); start(); assertEquals("VidMate", ui.sources.first { it.id == "x:VidMate/Video" }.where)
        m.openSource("x:VidMate/Video"); until("preview") { ui.screen == Screen.PREVIEW }
        ui.groups.single().let { assertEquals("VidMate › Video", it.from); assertEquals("its own folder is not mistaken for Videos", "Movies › Videos", it.to); assertTrue(it.new) }
        m.retarget("Videos"); pick("/Movies/Films"); until("changed") { ui.groups.singleOrNull()?.to == "Movies › Films" }; assertFalse(ui.groups.single().new); assertEquals("/Movies/Films", e.store.rules.single().dest)
        m.sort(); until("done") { ui.screen == Screen.DONE }; assertTrue(has("Movies/Films/a.mp4")); assertEquals("Movies › Films", ui.sort!!.into.single().to); assertFalse(has("Movies/Videos"))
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

    @Test fun sortsACardWithoutTakingItsFilesAway() {
        val card = tmp.newFolder("card")
        File(card, "Download").mkdirs(); File(card, "Download/Lease.pdf").apply { writeText("x"); setLastModified(old) }; put("Download/Bill.pdf")
        val e = com.chimezie.tidy.data.Engine(androidx.test.core.app.ApplicationProvider.getApplicationContext(), root, { true }, cards = { listOf(card) })
        val plan = e.plan(e.source("downloads")!!); assertEquals(setOf("Lease.pdf", "Bill.pdf"), plan.matches.map { it.item.name }.toSet())
        e.sorter.run("t", "s", e.jobs(plan.matches.map { it.item to it.dest }, false))
        assertTrue(File(card, "Documents/PDFs/Lease.pdf").exists()); assertTrue(has("Documents/PDFs/Bill.pdf"))
        val spot = card.path.drop(1) + "/Documents/PDFs"
        assertTrue(e.folders().any { it.path == spot }); assertEquals(File(card, "Documents/PDFs"), e.at(spot)); assertEquals(1, e.inside(spot).size)
        // A folder chosen by hand is used as it is, on the card or off it.
        assertEquals(File(card, "Documents/PDFs"), e.dirFor(com.chimezie.tidy.core.FileItem("${root.path}/a.pdf", 1, 1), "/$spot"))
        assertEquals(File(root, "Documents"), e.dirFor(com.chimezie.tidy.core.FileItem("${card.path}/a.pdf", 1, 1), "/Documents"))
    }

    @Test fun searchLooksInsideAndRemembers() {
        put("Download/plan.txt").writeText("Ring the plumber"); put("Download/plumber.jpg"); start(); m.go(Screen.SEARCH)
        m.search("plumber"); until("by name") { !ui.finding && ui.hits.map { it.name } == listOf("plumber.jpg") }
        m.narrow(Narrow(inside = true)); until("inside") { !ui.finding && ui.hits.size == 2 }
        m.narrow(Narrow(sort = Sort.IMAGE)); until("narrowed") { !ui.finding && ui.hits.size == 1 }
        m.keepSearch(); assertEquals(listOf("plumber"), ui.searches); m.searchFor("PLUMBER"); assertEquals(1, ui.searches.size)
        m.forgetSearches(); assertTrue(ui.searches.isEmpty())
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

    @Test fun comingBackOnlyLooksAgainWhenSomethingChanged() {
        put("Download/Lease.pdf"); start(); val was = ui.sources
        fun away() { e.forget(); m.resumed() }
        val until = System.currentTimeMillis() + 1_500; away()
        while (System.currentTimeMillis() < until) { shadowOf(Looper.getMainLooper()).idle(); assertFalse("nothing changed, so nothing is done again", ui.busy); Thread.sleep(5) }
        assertEquals(was, ui.sources)
        put("Download/Rent.pdf"); away(); until("the new file is seen") { ui.sources.first { it.id == "downloads" }.count == 2 }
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
