package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MergeTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun put(p: String, t: String = p) = File(tmp.root, p).apply { parentFile!!.mkdirs(); writeText(t) }
    private fun dir(p: String) = File(tmp.root, p)
    private fun has(p: String) = dir(p).exists()
    private fun sorter(): Sorter { val m = Mover(); return Sorter(m, Trash(dir(".trash"), m), History(dir("log"))) }

    @Test fun mergesThenPutsBack() {
        put("Work/a.txt"); put("Office/b.txt"); put("Office/2025/c.txt"); put("Jobs/a.txt", "other")
        val from = listOf(dir("Work"), dir("Office"), dir("Jobs")); val into = dir("Work"); val s = sorter()
        val jobs = Merge.jobs(from, into)
        assertEquals(listOf("a (2).txt"), Merge.clashes(jobs).map { it.second })
        val r = s.run("Folders merged", "Work", jobs); assertEquals(3, r.done)
        assertEquals(3, Merge.clean(from, into, emptySet()))
        assertEquals("Work/a.txt", dir("Work/a.txt").readText()); assertEquals("other", dir("Work/a (2).txt").readText()); assertTrue(has("Work/2025/c.txt")); assertFalse(has("Office")); assertFalse(has("Jobs"))
        s.undo(r.session)
        assertEquals("other", dir("Jobs/a.txt").readText()); assertTrue(has("Office/2025/c.txt")); assertFalse(has("Work/a (2).txt"))
    }

    @Test fun aFolderInsideAnotherMarkedOneMovesOnce() {
        put("A/x.txt"); put("A/B/y.txt"); put("A/B/C/z.txt")
        val up = Merge.jobs(listOf(dir("A"), dir("A/B")), dir("A"))
        assertEquals(setOf("A/y.txt", "A/C/z.txt"), up.map { File(it.dir, it.name).relativeTo(tmp.root).path }.toSet())
        val down = Merge.jobs(listOf(dir("A"), dir("A/B")), dir("A/B"))
        assertEquals(listOf("A/B/x.txt"), down.map { File(it.dir, it.name).relativeTo(tmp.root).path })
    }

    @Test fun keepsFoldersThatStillHoldSomething() {
        put("Old/a.txt"); put("Old/.hidden"); put("Download/b.txt"); dir("New").mkdirs()
        val from = listOf(dir("Old"), dir("Download")); sorter().run("", "", Merge.jobs(from, dir("New")))
        assertEquals(0, Merge.clean(from, dir("New"), setOf(dir("Download").path)))
        assertTrue(has("Old/.hidden")); assertTrue(has("Download"))
    }

    @Test fun twoArrivalsWithOneNameAreBothKept() {
        put("A/n.txt", "1"); put("B/n.txt", "2"); dir("C").mkdirs()
        assertEquals(1, Merge.clashes(Merge.jobs(listOf(dir("A"), dir("B")), dir("C"))).size)
    }

    @Test fun neverTakesFromWhatsApp() {
        put("Media/com.whatsapp/WhatsApp/Media/WhatsApp Video/v.mp4"); put("Media/ok.txt")
        assertEquals(listOf("ok.txt"), Merge.files(dir("Media")).map { it.name })
        assertTrue(isWhatsApp("/s/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/x.jpg")); assertTrue(isWhatsApp("/s/WhatsApp/Media/WhatsApp Images/x.jpg")); assertFalse(isWhatsApp("/s/Pictures/WhatsApp copies/x.jpg"))
    }

    @Test fun findsAndRemovesOnlyTrulyEmptyFolders() {
        put("Full/a.txt"); put("Hidden/.nomedia"); dir("Full/Bare").mkdirs(); dir("Nest/One/Two").mkdirs(); dir("Nest/Three").mkdirs(); dir("Movies").mkdirs(); dir("Movies/Old").mkdirs(); dir("Android/data/x").mkdirs(); dir(".cache/y").mkdirs()
        val found = Merge.empties(tmp.root, setOf(dir("Movies").path)).map { it.relativeTo(tmp.root).path }
        assertEquals(listOf("Full/Bare", "Movies/Old", "Nest"), found)
        assertEquals(4, Merge.clear(dir("Nest")).size); assertFalse(has("Nest"))
        put("Full/Bare/new.txt"); assertEquals(0, Merge.clear(dir("Full/Bare")).size); assertTrue(has("Full/Bare/new.txt")); assertTrue(has("Movies")); assertTrue(has("Android/data/x"))
    }
}
