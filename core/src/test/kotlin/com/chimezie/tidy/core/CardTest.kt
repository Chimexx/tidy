package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CardTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun whatIsDeletedFromACardStaysOnIt() {
        val phone = tmp.newFolder("phone"); val card = tmp.newFolder("card"); val m = Mover()
        val trash = Trash(File(phone, ".TidyTrash"), m, { listOf(card) }); val sorter = Sorter(m, trash, History(File(tmp.root, "log")))
        val a = File(card, "a.txt").apply { writeText("a") }; val b = File(phone, "b.txt").apply { writeText("b") }
        val r = sorter.trash(listOf(a, b), "t", "s")
        assertEquals(setOf(card.path, phone.path), trash.list().map { it.file.parentFile!!.parent }.toSet())
        sorter.undo(r.session); assertTrue(a.exists() && b.exists() && trash.list().isEmpty())
    }

    @Test fun namesACard() {
        assertEquals("SD card", trail("/storage/1A2B-3C4D")); assertEquals("SD card › Movies", trail("/storage/1A2B-3C4D/Movies"))
        assertEquals("Movies", trail("Movies"))
    }
}
