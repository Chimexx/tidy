package com.chimezie.tidy.core

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MovingTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dl: File
    private lateinit var pdfs: File
    private lateinit var log: File
    private lateinit var sorter: Sorter
    private lateinit var trash: Trash
    private var now = 1_000_000_000_000L

    @Before fun setUp() {
        dl = tmp.newFolder("Download"); pdfs = File(tmp.root, "Documents/PDFs"); log = File(tmp.root, "app/history")
        val m = Mover(); trash = Trash(File(tmp.root, ".TidyTrash"), m)
        sorter = Sorter(m, trash, History(log)) { now }
    }

    private fun file(name: String, text: String = name, dir: File = dl) = File(dir, name).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun job(f: File, copy: Boolean = false) = Sorter.Job(f, pdfs, copy)

    @Test fun movesAndUndoes() {
        val a = file("a.pdf"); a.setLastModified(1_500_000_000_000)
        val r = sorter.run("Downloads sorted", "Downloads", listOf(job(a)))
        assertEquals(1, r.done); assertFalse(a.exists())
        val to = File(pdfs, "a.pdf"); assertEquals("a.pdf", to.readText()); assertEquals(1_500_000_000_000, to.lastModified())
        sorter.undo(r.session)
        assertEquals("a.pdf", a.readText()); assertFalse(to.exists())
        assertTrue(sorter.history.get(r.session)!!.undone)
        sorter.redo(r.session)
        assertTrue(to.exists()); assertFalse(a.exists())
    }

    @Test fun neverOverwrites() {
        file("a.pdf", "old", pdfs)
        val r = sorter.run("t", "d", listOf(job(file("a.pdf", "new"))))
        assertEquals("old", File(pdfs, "a.pdf").readText()); assertEquals("new", File(pdfs, "a (2).pdf").readText())
        // Something else now sits where the file came from.
        file("a.pdf", "third")
        sorter.undo(r.session)
        assertEquals("third", File(dl, "a.pdf").readText()); assertEquals("new", File(dl, "a (2).pdf").readText())
        assertEquals("old", File(pdfs, "a.pdf").readText())
    }

    @Test fun copyingKeepsTheOriginalAndUndoSendsTheCopyToTrash() {
        val a = file("a.pdf")
        val r = sorter.run("t", "WhatsApp", listOf(job(a, copy = true)))
        assertTrue(a.exists()); assertTrue(File(pdfs, "a.pdf").exists())
        sorter.undo(r.session)
        assertTrue(a.exists()); assertFalse(File(pdfs, "a.pdf").exists()); assertEquals(1, trash.list().size)
    }

    @Test fun stopsCleanlyWhenFull() {
        val full = Sorter(Mover { 100 }, trash, History(File(tmp.root, "h2"))) { now }
        val a = file("a.pdf")
        val r = full.run("t", "WhatsApp", listOf(job(a, copy = true)))
        assertEquals(Sorter.End.FULL, r.end); assertEquals(0, r.done); assertTrue(a.exists())
        assertEquals("no half-made file is left", 0, pdfs.list().orEmpty().size)
    }

    @Test fun stopKeepsWhatIsDoneAndCanContinue() {
        val fs = (1..5).map { file("$it.pdf") }
        var n = 0
        val r = sorter.run("t", "d", fs.map(::job), stop = { n >= 2 }, progress = { d, _ -> n = d })
        assertEquals(Sorter.End.STOPPED, r.end); assertEquals(2, r.done)
        val more = sorter.run("t", "d", fs.drop(2).map(::job), into = r.session)
        assertEquals(3, more.done); assertEquals(5, sorter.history.get(r.session)!!.entries.size)
        assertEquals(1, sorter.history.all().size)
    }

    @Test fun aMissingFileIsReportedAndTheRestGoOn() {
        val r = sorter.run("t", "d", listOf(job(File(dl, "gone.pdf")), job(file("b.pdf"))))
        assertEquals(listOf("gone.pdf"), r.failed); assertEquals(1, r.done)
    }

    @Test fun historySurvivesARestartAndACutOffLine() {
        val r = sorter.run("Tab\there", "d", listOf(job(file("new\\line.pdf")), job(file("b.pdf"))))
        log.appendText("E\t${r.session}\tMOV")
        val again = Sorter(Mover(), trash, History(log)) { now }
        assertEquals("Tab\there", again.history.all().single().title); assertEquals(2, again.history.all().single().entries.size)
        assertEquals(2, again.undo(r.session).done)
        assertTrue(File(dl, "new\\line.pdf").exists())
    }

    @Test fun undoesOneFileOnly() {
        val r = sorter.run("t", "d", listOf(job(file("a.pdf")), job(file("b.pdf"))))
        sorter.undo(r.session, only = 1)
        assertTrue(File(dl, "b.pdf").exists()); assertFalse(File(dl, "a.pdf").exists())
        assertEquals(1, sorter.history.get(r.session)!!.live)
    }

    @Test fun trashRestoresAndExpires() {
        val a = file("a.pdf"); trash.put(a, now); assertFalse(a.exists())
        val t = trash.list().single(); assertEquals("a.pdf", t.name); assertEquals(30, t.daysLeft(now)); assertEquals(1, t.daysLeft(now + 29 * History.DAY))
        trash.purge(now + 29 * History.DAY); assertEquals(1, trash.list().size)
        trash.restore(t); assertEquals("a.pdf", a.readText()); assertTrue(trash.list().isEmpty())
        trash.put(a, now); trash.purge(now + 30 * History.DAY); assertTrue(trash.list().isEmpty())
        assertEquals(listOf(".nomedia"), File(tmp.root, ".TidyTrash").list()!!.toList())
    }

    @Test fun removingDuplicatesAndTidyingUndoesAsOne() {
        val keep = file("tour (1).mp4", "x", pdfs); val extra = file("tour.mp4", "x")
        val r = sorter.trash(listOf(extra), "Duplicates removed", "Duplicates")
        assertEquals("tour.mp4", sorter.rename(keep, "tour.mp4", into = r.session)!!.name)
        sorter.undo(r.session)
        assertTrue(keep.exists()); assertTrue(extra.exists()); assertFalse(File(pdfs, "tour.mp4").exists())
    }

    @Test fun renameRefusesATakenName() {
        val a = file("a.pdf"); file("b.pdf")
        assertNull(sorter.rename(a, "b.pdf")); assertTrue(a.exists())
        assertTrue(sorter.history.all().isEmpty())
    }

    @Test fun pruningDropsOldSessionsOnly() {
        val old = sorter.run("old", "d", listOf(job(file("a.pdf")))).session
        now += 31 * History.DAY
        val fresh = sorter.run("new", "d", listOf(job(file("b.pdf")))).session
        sorter.undo(fresh); sorter.history.prune(now)
        val h = History(log)
        assertNull(h.get(old)); assertTrue(h.get(fresh)!!.undone)
    }

    @Test fun movingFallsBackToACheckedCopy() {
        // /dev/shm is another file system, so a plain rename may not work there.
        val other = File("/dev/shm").takeIf { it.canWrite() } ?: return
        val dir = File(other, "tidy-${System.nanoTime()}")
        try {
            val to = Mover().move(file("a.pdf"), dir)
            assertEquals("a.pdf", to.readText()); assertFalse(File(dl, "a.pdf").exists()); assertEquals(1, dir.list()!!.size)
        } finally { dir.deleteRecursively() }
    }

    @Test(expected = IOException::class) fun aFolderCannotBeMovedIntoItself() { Mover().move(dl, File(dl, "inside")) }
}
