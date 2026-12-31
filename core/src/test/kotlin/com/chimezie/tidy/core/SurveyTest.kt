package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SurveyTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun put(path: String, text: String = path) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun look() = Survey.of(listOf(tmp.root))
    private fun rel(path: String) = path.removePrefix(tmp.root.path + "/")

    @Test fun findsFilesAndFoldersButNotHiddenOnesOrOtherApps() {
        put("Download/a.pdf"); put("Download/.secret"); put("Download/b.pdf.crdownload"); put(".cache/x.txt"); put("Android/data/app/y.txt"); put("Deep/One/Two/z.mp3"); File(tmp.root, "Empty").mkdirs()
        val s = look()
        assertEquals(setOf("Download/a.pdf", "Deep/One/Two/z.mp3"), s.files.map { rel(it.path) }.toSet())
        assertEquals(setOf("Download", "Deep", "Deep/One", "Deep/One/Two", "Empty"), s.folders.map(::rel).toSet())
        assertEquals(FileItem.of(File(tmp.root, "Download/a.pdf")), s.files.first { it.name == "a.pdf" })
    }

    @Test fun markChangesOnlyWhenSomethingDoes() {
        val f = put("Download/a.pdf"); put("Music/b.mp3"); val was = look().mark
        assertEquals(was, look().mark)
        f.setLastModified(1_000_000); val touched = look().mark; assertNotEquals(was, touched)
        put("Music/c.mp3"); assertNotEquals(touched, look().mark)
        val more = look().mark; File(tmp.root, "New").mkdirs(); assertNotEquals(more, look().mark)
    }

    @Test fun aFolderThatIsGoneIsNotAnError() = assertTrue(Survey.of(listOf(File(tmp.root, "nowhere"))).files.isEmpty())

    @Test fun contentsAreReadOnceUntilTheFileChanges() {
        val kept = File(tmp.root, "sums"); val f = FileItem("/a.mp4", 9, 1); var reads = 0
        fun ask(s: Sums, f: FileItem) = s.of(f, "all") { reads++; "sum" }
        ask(Sums(kept), f); assertEquals("sum", ask(Sums(kept), f)); assertEquals(1, reads)
        ask(Sums(kept), f.copy(modified = 2)); assertEquals(2, reads)
        assertNull(Sums(kept).of(f.copy(size = 3), "all") { null }); assertEquals("later", Sums(kept).of(f.copy(size = 3), "all") { "later" })
    }

    @Test fun historyIsReadWhenFirstNeededAndKeepsWhatWasUndone() {
        val file = File(tmp.root, "history")
        History(file).apply { val id = start("Sorted", "Downloads", false, 50); add(id, Act.MOVE, File("/a"), File("/b")); add(id, Act.MOVE, File("/c"), File("/d")); mark(id, 0, true, "/a", "/b") }
        val h = History(file); assertFalse(h.ready)
        // Writing before anything has been read must not lose or repeat what's there.
        h.add(50, Act.MOVE, File("/e"), File("/f"))
        val s = h.all().single(); assertTrue(h.ready)
        assertEquals(listOf("/a", "/c", "/e"), s.entries.map { it.from }); assertEquals(listOf(true, false, false), s.entries.map { it.undone })
        assertEquals(h.all(), History(file).all())
    }
}
