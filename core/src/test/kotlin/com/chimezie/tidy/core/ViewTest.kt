package com.chimezie.tidy.core

import com.chimezie.tidy.core.archive.Archives
import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.core.view.*
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ViewTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun knowsWhatItCanOpen() {
        assertEquals(Opens.TEXT, Opens.of("Notes.MD")); assertEquals(Opens.TABLE, Opens.of("a.csv")); assertEquals(Opens.ARCHIVE, Opens.of("a.tar.gz"))
        assertNull(Opens.of("a.apk")); assertNull(Opens.of("a.gz")); assertNull(Opens.of("photo.jpg"))
    }

    @Test fun textIsWrittenBackTheWayItWasRead() {
        val windows = "\uFEFFone\r\ntwo ₦\r\n".toByteArray()
        val doc = TextDoc.read(windows)!!
        assertEquals("one\ntwo ₦\n", doc.text); assertArrayEquals(windows, doc.bytes(doc.text))
        val old = byteArrayOf('a'.code.toByte(), 0xE9.toByte())
        assertArrayEquals(old, TextDoc.read(old)!!.let { it.bytes(it.text) })
        assertNull(TextDoc.read(byteArrayOf(1, 0, 2)))
        val f = tmp.newFile("a.txt"); TextDoc.save(f, "new".toByteArray()); assertEquals("new", f.readText()); assertEquals(listOf("a.txt"), tmp.root.list()!!.toList())
    }

    @Test fun laysOutJsonWithoutChangingValues() {
        assertEquals("{\n  \"a\": [\n    1.50,\n    \"x\\\"y\"\n  ],\n  \"b\": {}\n}", Json.pretty("""{"a":[1.50,"x\"y"],"b":{}}"""))
        assertNull(Json.problem("  [true, null]  ")); assertEquals("Not valid JSON: check line 2", Json.problem("{\n\"a\":}")); assertNotNull(Json.problem("{} x"))
        assertNotNull(Json.problem("[".repeat(5_000)))
    }

    @Test fun readsTablesWithQuotesAndSortsNumbersAsNumbers() {
        val t = Table.read("name;note;n\n\"Ada; B\";\"said \"\"hi\"\"\";10\r\nchi;;9\n")
        assertEquals(listOf("name", "note", "n"), t.head); assertEquals(listOf("Ada; B", "said \"hi\"", "10"), t.rows[0])
        assertEquals(listOf("9", "10"), t.sorted(2, true).map { it[2] }); assertEquals("chi", t.sorted(0, false)[0][0])
        assertEquals(2, Table.read("a,b,c\n1\n2,3\n", limit = 5).rows.size)
        val long = Table.read("h\n" + "x\n".repeat(20), limit = 3); assertEquals(3, long.rows.size); assertTrue(long.more)
        assertEquals(0, Table.read("").columns)
    }

    @Test fun readsTheMarkdownNotesUse() {
        val b = Markdown.read("# Title\n\nSome **bold** and `code` and [a link](http://x) in a file_name_here.\n- [x] done\n  2. two\n> said\n```\n# not a heading\n```\n|a|b|\n|--|--|\n|1|2|\n---")
        assertEquals(Block.Heading(1, listOf(Span("Title"))), b[0])
        val p = (b[1] as Block.Para).text
        assertTrue(p.any { it.bold && it.text == "bold" }); assertTrue(p.any { it.code }); assertEquals("http://x", p.first { it.link != null }.link); assertTrue(p.last().text.endsWith("file_name_here."))
        assertEquals(true, (b[2] as Block.Item).done); assertEquals("2.", (b[3] as Block.Item).mark); assertEquals(1, (b[3] as Block.Item).depth)
        assertEquals(Block.Code("# not a heading"), b[5]); assertEquals(listOf(listOf("1", "2")), (b[6] as Block.Grid).rows); assertEquals(Block.Rule, b[7])
    }

    private fun folder(): File {
        val src = tmp.newFolder("src")
        File(src, "Trip/day one").mkdirs(); File(src, "Trip/day one/a.txt").writeText("alpha".repeat(100)); File(src, "Trip/empty").mkdirs(); File(src, "b.txt").writeText("bee")
        return src
    }

    private fun roundTrip(kind: Packing) {
        val src = folder(); val into = tmp.newFolder("out-${kind.ext}")
        var bytes = 0L
        val a = Archives.pack(listOf(File(src, "Trip"), File(src, "b.txt")), into, "Stuff.${kind.ext}", kind, object : Watch { override fun wrote(b: Long) { bytes += b } })
        assertEquals(503L, bytes)
        assertEquals("Stuff (2).${kind.ext}", Archives.pack(listOf(File(src, "b.txt")), into, "Stuff.${kind.ext}", kind).name)
        assertEquals(setOf("Trip", "Trip/day one", "Trip/day one/a.txt", "Trip/empty", "b.txt"), Archives.list(a).map { it.path }.toSet())
        val out = Archives.extract(a, into)
        assertEquals("Stuff", out.name); assertEquals("alpha".repeat(100), File(out, "Trip/day one/a.txt").readText()); assertTrue(File(out, "Trip/empty").isDirectory)
        val some = Archives.extract(a, into, only = setOf("Trip/day one"))
        assertEquals("Stuff (2)", some.name); assertTrue(File(some, "Trip/day one/a.txt").exists()); assertFalse(File(some, "b.txt").exists())
        assertTrue(into.list()!!.none { it.endsWith(Mover.PART) })
    }

    @Test fun packsAndUnpacksZip() = roundTrip(Packing.ZIP)

    @Test fun packsAndUnpacksSevenZip() {
        assumeTrue(runCatching { Class.forName("org.tukaani.xz.XZ") }.isSuccess)
        roundTrip(Packing.SEVEN)
    }

    @Test fun aStoppedOrHostileArchiveLeavesNothingBehind() {
        val bad = tmp.newFile("bad.zip")
        ZipOutputStream(bad.outputStream()).use { z -> for (n in listOf("../escape.txt", "ok.txt")) { z.putNextEntry(ZipEntry(n)); z.write(1); z.closeEntry() } }
        val into = tmp.newFolder("in")
        assertEquals(listOf("ok.txt"), Archives.list(bad).map { it.path })
        assertEquals(listOf("ok.txt"), Archives.extract(bad, into).list()!!.toList()); assertFalse(File(tmp.root, "escape.txt").exists())
        assertThrows(Stopped::class.java) { Archives.extract(bad, into, watch = object : Watch { override fun stopped() = true }) }
        assertEquals(listOf("bad"), into.list()!!.toList())
        assertThrows(IOException::class.java) { Archives.list(tmp.newFile("not.7z").apply { writeText("hello there, not an archive at all") }) }
    }
}
