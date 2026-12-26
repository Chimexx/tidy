package com.chimezie.tidy.core

import org.junit.Assert.*
import org.junit.Test

class NamesTest {
    @Test fun dropsDuplicateEndings() {
        assertEquals("kitchen tour.mp4", Names.tidy("kitchen tour (1).mp4"))
        assertEquals("cover art.png", Names.tidy("cover art - Copy.png"))
        assertEquals("cover art.png", Names.tidy("cover art - Copy (2).png"))
        assertEquals("notes.txt", Names.tidy("notes copy.txt"))
        assertEquals("report.pdf", Names.tidy("report(3).pdf"))
        assertEquals("- Copy", Names.dropped("cover art - Copy.png"))
    }

    @Test fun leavesMeaningfulNamesAlone() {
        for (n in listOf("Part 2.mp4", "IMG_20261102_170311~2.jpg", "Budget (2026).xlsx", "photocopy.pdf", "Copy.docx", "(1).jpg", "Season 1.zip", "hardcopy.pdf", "v2.apk"))
            assertNull(n, Names.tidy(n))
    }

    @Test fun findsAFreeName() {
        val taken = setOf("a.pdf", "a (2).pdf")
        assertEquals("a (3).pdf", Names.free("a.pdf") { it in taken })
        assertEquals("b.pdf", Names.free("b.pdf") { it in taken })
        assertEquals("README (2)", Names.free("README") { it == "README" })
    }

    @Test fun renamingKeepsTheExtensionAndDropsIllegalCharacters() {
        assertEquals("Rent.pdf", Names.rename("x.pdf", "Rent"))
        assertEquals("Rent.PDF", Names.rename("x.pdf", "Rent.PDF"))
        assertEquals("ab.pdf", Names.rename("x.pdf", "a/b"))
        assertNull(Names.rename("x.pdf", "  "))
        assertEquals("School fees", Names.safeFolder(" School/ fees. "))
        assertNull(Names.safeFolder("../.."))
    }

    @Test fun sizes() {
        assertEquals("200 KB", Sizes.text(200_000)); assertEquals("3.4 MB", Sizes.text(3_400_000))
        assertEquals("186 MB", Sizes.text(186_000_000)); assertEquals("1.1 GB", Sizes.text(1_100_000_000)); assertEquals("5 MB", Sizes.text(5_000_000))
    }

    @Test fun ignoresFilesStillArriving() {
        assertTrue(Skip.file("movie.mp4.crdownload")); assertTrue(Skip.file(".nomedia")); assertFalse(Skip.file("movie.mp4"))
        assertTrue(Skip.settling(FileItem("/a", 1, 1_000), 30_000)); assertFalse(Skip.settling(FileItem("/a", 1, 1_000), 90_000))
        assertFalse("a clock set back must not freeze a file", Skip.settling(FileItem("/a", 1, 90_000), 1_000))
    }
}

class PlaceNamesTest {
    @org.junit.Test fun foldersUseTheNamesPeopleKnow() {
        fun check(want: String, folder: String) = org.junit.Assert.assertEquals(want, placeName(folder))
        check("Downloads", "/storage/emulated/0/Download"); check("Phone storage", "/storage/emulated/0"); check("Camera", "/storage/emulated/0/DCIM/Camera")
        check("WhatsApp", "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent"); check("Work", "/storage/emulated/0/Documents/Work/"); check("WhatsApp copies", "/storage/emulated/0/Pictures/WhatsApp copies")
    }
}
