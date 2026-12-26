package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeletingTest {
    @get:Rule val tmp = TemporaryFolder()
    private val trash by lazy { Trash(File(tmp.root, ".bin"), Mover()) }
    private val sorter by lazy { Sorter(Mover(), trash, History(File(tmp.root, "log"))) }
    private fun put(path: String, text: String = "12345") = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    /** Stops once [after] bytes have been dealt with. */
    private class Counting(val after: Long = Long.MAX_VALUE) : Watch {
        var bytes = 0L
        override fun stopped() = bytes >= after
        override fun wrote(bytes: Long) { this.bytes += bytes }
    }

    @Test fun tellsHowFarItHasGot() {
        put("a/1"); put("a/2"); put("b"); val w = Counting()
        val r = sorter.trash(listOf(File(tmp.root, "a"), File(tmp.root, "b")), "t", "s", watch = w)
        assertEquals(15L, w.bytes); assertEquals(2, r.done); assertEquals(Sorter.End.DONE, r.end)
    }

    @Test fun stoppingLeavesTheRest() {
        val files = listOf(put("a"), put("b"), put("c"))
        val r = sorter.trash(files, "t", "s", watch = Counting(5))
        assertEquals(Sorter.End.STOPPED, r.end); assertEquals(1, r.done); assertFalse(files[0].exists()); assertTrue(files[1].exists())
        sorter.undo(r.session); assertTrue(files[0].exists())
    }

    @Test fun emptyingCanBeStoppedAndFinished() {
        for (n in listOf("a/1", "a/2", "b")) put(n)
        trash.put(File(tmp.root, "a"), 1); trash.put(File(tmp.root, "b"), 2)
        trash.empty(Counting(5)); assertEquals(1, trash.list().size)
        val w = Counting(); trash.empty(w); assertTrue(trash.list().isEmpty()); assertEquals(10L, w.bytes)
        assertEquals(listOf(".nomedia"), File(tmp.root, ".bin").list()!!.toList())
    }
}
