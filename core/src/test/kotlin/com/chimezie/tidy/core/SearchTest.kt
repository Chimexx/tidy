package com.chimezie.tidy.core

import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SearchTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("Africa/Lagos")
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun agesGoByTheCalendar() {
        val now = at(26, 9)
        assertTrue(Age.YESTERDAY.holds(at(25, 1), now, zone)); assertFalse(Age.YESTERDAY.holds(at(26, 1), now, zone))
        assertTrue(Age.WEEK.holds(at(20, 0), now, zone)); assertFalse(Age.WEEK.holds(at(19, 23), now, zone))
    }

    @Test fun narrowsByTypeAndFormat() {
        val n = Narrow(sort = Sort.IMAGE, format = "jpg")
        assertTrue(n.holds(FileItem("/a.JPEG", 1, 0), 0)); assertFalse(n.holds(FileItem("/a.png", 1, 0), 0))
        assertTrue(Narrow(sort = Sort.DOCUMENT).holds(FileItem("/a.pdf", 1, 0), 0)); assertFalse(Narrow(inside = true).any)
    }

    @Test fun looksInsideTextAndWordFiles() {
        val note = tmp.newFile("note.txt").apply { writeText("Pay the Landlord on Friday") }
        assertTrue(Inside.has(FileItem.of(note), listOf("landlord", "friday"))); assertFalse(Inside.has(FileItem.of(note), listOf("monday")))
        val doc = File(tmp.root, "a.docx")
        ZipOutputStream(doc.outputStream()).use { z -> z.putNextEntry(ZipEntry("word/document.xml")); z.write("<w:p><w:t>Ten</w:t><w:t>ancy</w:t></w:p><w:p>deed &amp; keys</w:p>".toByteArray()) }
        assertTrue(Inside.has(FileItem.of(doc), listOf("tenancy", "& keys")))
        val bad = File(tmp.root, "b.docx").apply { writeText("not a zip") }; assertFalse(Inside.has(FileItem.of(bad), listOf("x")))
    }

    @Test fun showsCleanerNames() {
        assertEquals("12.12.12 S01E01", Shown.of("12.12.12.S01E01.(THENKIRI.COM).mkv"))
        assertEquals("100 Days of Deception S01E01", Shown.of("100.Days.of.Deception.S01E01.(THENKIRI.COM).mkv"))
        assertEquals("Blade Runner 2099 S01E01", Shown.of("Blade.Runner.2099.S01E01.(THENKIRI.COM).mkv"))
        assertEquals("Clayface 2026 720p", Shown.of("Clayface.(THENKIRI.COM).2026.WEB-DL.720p.x264.mkv"))
        assertEquals("Song", Shown.of("Song [naijasite.ng].mp3"))
        for (plain in listOf(".nomedia", ".hidden.(A.COM).txt", "-notes-.txt", "two  spaces.txt", "IMG_2041.jpg", "report.v1.2.pdf", "Holiday photos.zip", "Mr. Bean (1997).mp4", "(THENKIRI.COM).mkv")) assertNull(plain, Shown.of(plain))
    }

    @Test fun neverShowsTwoFilesAlike() {
        val a = "Film.One.2026.(A.COM).mkv"; val b = "Film.One.2026.(B.COM).mkv"; val c = "Film.Two.2026.(B.COM).mkv"
        assertEquals(mapOf(c to "Film Two 2026"), Shown.of(listOf(a, b, c)))
    }
}
