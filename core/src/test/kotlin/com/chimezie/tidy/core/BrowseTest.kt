package com.chimezie.tidy.core

import com.chimezie.tidy.core.browse.Paths
import com.chimezie.tidy.core.browse.*
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrowseTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root by lazy { tmp.newFolder("phone") }
    private val history by lazy { History(File(tmp.root, "history")) }
    private val mover = Mover()
    private val trash by lazy { Trash(File(root, ".TidyTrash"), mover) }
    private val transfer by lazy { Transfer(mover, trash, history) }
    private val sorter by lazy { Sorter(mover, trash, history) }

    private fun put(path: String, text: String = path) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun at(path: String) = File(root, path)
    private fun dir(path: String) = at(path).apply { mkdirs() }
    private fun copy(vararg from: String, into: String) = Request(Op.COPY, from.map { at(it).path }, dir(into).path)
    private fun move(vararg from: String, into: String) = Request(Op.MOVE, from.map { at(it).path }, dir(into).path)
    private fun everything() = root.walk().filter { it.isFile && ".TidyTrash" !in it.path }.map { it.relativeTo(root).path }.sorted().toList()

    @Test fun listsFoldersFirstWithNumbersInOrderAndDotFilesOnlyWhenAsked() {
        put("d/file10.txt"); put("d/file2.txt"); put("d/.secret"); put("d/Zed/a"); put("d/Zed/.b"); put("d/.123${Mover.PART}")
        val plain = Listing.read(at("d"), false, SortBy.NAME)!!
        assertEquals(listOf("Zed", "file2.txt", "file10.txt"), plain.map { it.name }); assertEquals(1, plain[0].items)
        val all = Listing.read(at("d"), true, SortBy.NAME)!!
        assertEquals(listOf("Zed", ".secret", "file2.txt", "file10.txt"), all.map { it.name }); assertEquals(2, all[0].items)
        assertNull(Listing.read(at("nothing"), false, SortBy.NAME))
    }

    @Test fun sortsBySizeAndDate() {
        put("d/small", "a").setLastModified(5_000); put("d/big", "aaaa").setLastModified(1_000)
        assertEquals(listOf("big", "small"), Listing.read(at("d"), false, SortBy.SIZE)!!.map { it.name })
        assertEquals(listOf("small", "big"), Listing.read(at("d"), false, SortBy.DATE)!!.map { it.name })
    }

    @Test fun tabsOpenCloseAndComeBack() {
        var t = Tabs.of("/a").open("/b").open("/c")
        assertEquals(2, t.at); t = t.select(1).close(0, "/")
        assertEquals("/b", t.current.path); assertEquals(listOf("/b", "/c"), t.list.map { it.path })
        assertEquals("/", t.close(1, "/").close(0, "/").current.path)
        assertEquals(t.list.map { it.id }, t.list.map { it.id }.distinct())
        val back = Tabs.read(Tabs.of("/a").open("/gone").open("/c").save(), "/") { it != "/gone" }
        assertEquals(listOf("/a", "/c"), back.list.map { it.path }); assertEquals("/c", back.current.path)
        assertEquals("/", Tabs.read("rubbish", "/") { true }.current.path)
    }

    @Test fun copiesAWholeFolderAndUndoTakesTheCopyAway() {
        put("A/one.txt"); put("A/deep/two.txt"); put("A/.hidden"); dir("A/empty")
        val o = transfer.run(copy("A", into = "B"), OnClash.KEEP_BOTH, "1 folder copied")
        assertEquals(End.DONE, o.end); assertTrue(at("B/A/deep/two.txt").exists()); assertTrue(at("B/A/.hidden").exists()); assertTrue(at("B/A/empty").isDirectory); assertTrue(at("A/one.txt").exists())
        sorter.undo(o.session!!)
        assertFalse(at("B/A").exists()); assertTrue(at("A/one.txt").exists())
    }

    @Test fun movesAndPutsBack() {
        put("A/one.txt"); put("loose.txt")
        val o = transfer.run(move("A", "loose.txt", into = "B"), OnClash.KEEP_BOTH, "2 moved")
        assertEquals(listOf("B/A/one.txt", "B/loose.txt"), everything())
        sorter.undo(o.session!!)
        assertEquals(listOf("A/one.txt", "loose.txt"), everything())
    }

    @Test fun aTakenNameIsKeptSkippedOrReplaced() {
        put("from/a.txt", "new"); put("to/a.txt", "old")
        assertEquals(listOf("a.txt"), transfer.clashes(copy("from/a.txt", into = "to")).map { it.name })
        transfer.run(copy("from/a.txt", into = "to"), OnClash.SKIP, "x"); assertEquals("old", at("to/a.txt").readText())
        transfer.run(copy("from/a.txt", into = "to"), OnClash.KEEP_BOTH, "x"); assertEquals("new", at("to/a (2).txt").readText())
        val o = transfer.run(copy("from/a.txt", into = "to"), OnClash.REPLACE, "x")
        assertEquals("new", at("to/a.txt").readText()); assertEquals(1, trash.list().size)
        sorter.undo(o.session!!); assertEquals("old", at("to/a.txt").readText())
    }

    @Test fun aCopyBesideItselfGetsANumber() {
        put("d/a.txt"); assertTrue(transfer.clashes(copy("d/a.txt", into = "d")).isEmpty())
        transfer.run(copy("d/a.txt", into = "d"), OnClash.REPLACE, "x")
        assertTrue(at("d/a.txt").exists()); assertTrue(at("d/a (2).txt").exists())
    }

    @Test fun replacingAFolderNeverTakesTheSourceWithIt() {
        put("x/A/A/keep.txt")
        transfer.run(move("x/A/A", into = "x"), OnClash.REPLACE, "x")
        assertTrue(at("x/A (2)/keep.txt").exists())
    }

    @Test fun refusesAFolderInsideItselfAndAPointlessMove() {
        put("A/B/c.txt")
        assertEquals("A can’t go inside itself", transfer.blocked(copy("A", into = "A/B")))
        assertEquals("Already in A", transfer.blocked(move("A/B", into = "A")))
        assertThrows(IOException::class.java) { mover.copy(at("A"), at("A/B")) }
    }

    @Test fun stoppingLeavesNoHalfCopy() {
        put("A/one.txt", "x".repeat(300_000)); put("A/two.txt", "y".repeat(300_000))
        var seen = 0L
        val o = transfer.run(copy("A", into = "B"), OnClash.KEEP_BOTH, "x", object : Watch {
            override fun stopped() = seen > 100_000
            override fun wrote(bytes: Long) { seen += bytes }
        })
        assertEquals(End.STOPPED, o.end); assertEquals(emptyList<String>(), dir("B").list()!!.toList()); assertNull(o.session)
    }

    @Test fun noRoomStopsAndAMissingSourceIsReported() {
        put("a"); put("b")
        val full = Transfer(Mover { 0L }, trash, history)
        assertEquals(End.FULL, full.run(copy("a", "b", into = "B"), OnClash.KEEP_BOTH, "x").end)
        val o = transfer.run(copy("gone", "b", into = "B"), OnClash.KEEP_BOTH, "x")
        assertEquals(listOf("gone"), o.failed); assertTrue(at("B/b").exists())
    }

    @Test fun progressCountsEveryByte() {
        put("A/one", "12345"); put("two", "123")
        var n = 0L; val w = object : Watch { override fun wrote(bytes: Long) { n += bytes } }
        transfer.run(copy("A", "two", into = "B"), OnClash.KEEP_BOTH, "x", w); assertEquals(8L, n)
        n = 0; transfer.run(move("A", into = "C"), OnClash.KEEP_BOTH, "x", w); assertEquals(5L, n)
    }

    @Test fun foldersGoToTrashAndComeBack() {
        put("A/one"); val o = sorter.trash(listOf(at("A")), "Folder deleted", "phone")
        assertFalse(at("A").exists()); assertEquals("A", trash.list().single().name)
        sorter.undo(o.session); assertTrue(at("A/one").exists())
    }

    @Test fun makingAndRenamingExplainThemselves() {
        assertEquals("Type a name", FileOps.problem("  ")); assertNotNull(FileOps.problem("a/b")); assertNull(FileOps.problem(".env"))
        FileOps.folder(root, "New"); assertThrows(IOException::class.java) { FileOps.folder(root, "New") }
        FileOps.file(root, "Note.txt"); assertEquals("Note (2).txt", FileOps.file(root, "Note.txt").name)
        assertThrows(IOException::class.java) { FileOps.rename(at("Note.txt"), "Note (2).txt") }
        assertEquals("note.txt", FileOps.rename(at("Note.txt"), "note.txt").name)
    }

    @Test fun readsAPastedPathHoweverItIsWritten() {
        val root = java.nio.file.Files.createTempDirectory("paths").toFile()
        java.io.File(root, "Download/a.txt").apply { parentFile!!.mkdirs(); writeText("a") }
        val want = java.io.File(root, "Download").path
        for (text in listOf("Download", "  \"$want\" ", "file://$want", "/sdcard/Download", "Phone › Download", "$want/"))
            org.junit.Assert.assertEquals(text, want, Paths.resolve(text, listOf(root.path))?.path)
        for (text in listOf("", "Nowhere", "/etc", "$want/../..", "Download\nmore"))
            org.junit.Assert.assertNull(text, Paths.resolve(text, listOf(root.path)))
        root.deleteRecursively()
    }

    @Test fun closesEveryTabOrAllButOne() {
        val t = com.chimezie.tidy.core.browse.Tabs.of("/a").open("/b").open("/c")
        org.junit.Assert.assertEquals(listOf("/home"), t.closeAll("/home").list.map { it.path })
        org.junit.Assert.assertEquals(listOf("/b"), t.closeOthers(1).list.map { it.path })
    }

    @Test fun keepsTheSideBarAsArranged() {
        val std = com.chimezie.tidy.core.browse.Rail.standard
        val copy = com.chimezie.tidy.core.browse.RailItem.COPY
        val changed = std.toggle(copy).move(copy, 1).copy(right = true)
        org.junit.Assert.assertFalse(copy in changed.shown)
        org.junit.Assert.assertEquals(std.order.indexOf(copy) + 1, changed.order.indexOf(copy))
        org.junit.Assert.assertEquals(changed, com.chimezie.tidy.core.browse.Rail.read(changed.save()))
        org.junit.Assert.assertEquals(std, com.chimezie.tidy.core.browse.Rail.read(null))
        // A place can't be pushed down among the actions.
        val trash = com.chimezie.tidy.core.browse.RailItem.TRASH
        org.junit.Assert.assertEquals(std, std.move(trash, 5))
        org.junit.Assert.assertTrue(std.carriesMarked); org.junit.Assert.assertFalse(changed.carriesMarked)
    }
}
