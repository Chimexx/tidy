package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DuplicatesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val place = Place { if ("/Videos/" in it.path) 2 else if ("/Camera/" in it.path) 1 else 0 }

    private fun file(path: String, bytes: ByteArray, at: Long): FileItem {
        val f = File(tmp.root, path); f.parentFile!!.mkdirs(); f.writeBytes(bytes); f.setLastModified(at); return FileItem.of(f)
    }

    @Test fun findsIdenticalFilesAndKeepsTheSortedOne() {
        val big = ByteArray(200_000) { it.toByte() }; val tail = big.copyOf().also { it[199_999] = 7 }
        val items = listOf(file("Download/a.mp4", big, 1000), file("Videos/a (1).mp4", big, 5000), file("Download/b.mp4", tail, 1000), file("Download/c.mp4", ByteArray(9), 1))
        val g = Duplicates.identical(items, place).single()
        assertEquals("a (1).mp4", g.versions[g.keep!!].item.name); assertEquals(Why.SORTED, g.why); assertEquals(2, g.versions.size)
    }

    @Test fun prefersTheCleanNameThenTheOldest() {
        val b = byteArrayOf(1, 2, 3)
        val g = Duplicates.identical(listOf(file("Download/a (1).pdf", b, 1000), file("Download/a.pdf", b, 9000)), place).single()
        assertEquals("a.pdf", g.versions[0].item.name); assertEquals(Why.CLEANEST, g.why)
        val h = Duplicates.identical(listOf(file("x/new.txt", byteArrayOf(9), 9000), file("x/old.txt", byteArrayOf(9), 1000)), place).single()
        assertEquals("old.txt", h.versions[0].item.name); assertEquals(Why.OLDEST, h.why)
    }

    @Test fun emptyFilesAreNotDuplicates() = assertTrue(Duplicates.identical(listOf(file("a", ByteArray(0), 1), file("b", ByteArray(0), 1)), place).isEmpty())

    private val look = 0x5A3CF00F96C3A53CL
    private fun pic(name: String, w: Int, h: Int, hash: Long = look, camera: Boolean = false, taken: Long? = null, size: Long = w.toLong() * h) =
        Picture(FileItem("/s/$name", size, 0), w, h, hash, camera, taken)

    @Test fun keepsTheSharpCameraOriginal() {
        val g = Duplicates.similar(listOf(pic("IMG-WA0009.jpg", 1600, 1200, look xor 1), pic("Camera/IMG.jpg", 4080, 3060, camera = true, taken = 5), pic("IMG (1).jpg", 2040, 1530, look xor 4))).single()
        assertEquals("IMG.jpg", g.versions[g.keep!!].item.name); assertEquals(Why.CAMERA, g.why); assertEquals("4080×3060", g.versions[0].quality); assertEquals(3, g.versions.size)
    }

    @Test fun keepsTheLargestWhenNoneIsFromACamera() {
        val g = Duplicates.similar(listOf(pic("cover.png", 640, 640), pic("cover - Copy.png", 3000, 3000))).single()
        assertEquals(3000 * 3000L, g.versions[g.keep!!].item.size); assertEquals(Why.LARGEST, g.why)
    }

    @Test fun editsAndBurstsAreLeftToThePerson() {
        val e = Duplicates.similar(listOf(pic("IMG_1.jpg", 4080, 3060, camera = true, taken = 1), pic("IMG_1~2.jpg", 4080, 3060, camera = true, taken = 1))).single()
        assertNull(e.keep); assertEquals(Why.EDITED, e.why); assertEquals(setOf("Original", "Edited"), e.versions.map { it.quality }.toSet())
        val b = Duplicates.similar(listOf(pic("IMG_1.jpg", 4080, 3060, camera = true, taken = 1), pic("IMG_2.jpg", 4080, 3060, camera = true, taken = 2))).single()
        assertNull(b.keep); assertEquals(Why.BURST, b.why)
    }

    @Test fun differentPicturesStayApart() {
        assertTrue("another look", Duplicates.similar(listOf(pic("a", 100, 100), pic("b", 100, 100, look.inv()))).isEmpty())
        assertTrue("another shape", Duplicates.similar(listOf(pic("a", 100, 100), pic("b", 160, 90))).isEmpty())
        assertTrue("blank pictures", Duplicates.similar(listOf(pic("a", 100, 100, 0), pic("b", 100, 100, 0))).isEmpty())
    }

    @Test fun smallDifferencesDoNotChain() {
        val a = look; val b = a xor 0b1111L; val c = b xor (0b1111L shl 20)
        val g = Duplicates.similar(listOf(pic("a", 100, 100, a), pic("b", 100, 100, b), pic("c", 100, 100, c)))
        assertEquals(2, g.single().versions.size)
    }

    @Test fun aRemovedCopyIsNotCountedTwice() {
        val x = pic("a.jpg", 10, 10); val y = pic("b.jpg", 10, 10)
        val same = Group(listOf(Version(x.item, ""), Version(y.item, "")), 0, Why.OLDEST, true)
        assertTrue(Duplicates.similar(listOf(x, y), listOf(same)).isEmpty())
    }

    @Test fun songsKeepTheBetterSoundButNotAcrossRemixes() {
        fun s(n: String, sec: Int, k: Int) = Song(FileItem("/m/$n", k.toLong(), 0), "Kola Vibez", "Midnight", sec, k)
        val g = Duplicates.songs(listOf(s("a", 200, 128), s("b (1)", 201, 320), s("live", 260, 320)))
        assertEquals("b (1)", g.single().versions[g.single().keep!!].item.name); assertEquals(Why.SOUND, g.single().why); assertEquals(2, g.single().versions.size)
    }

    @Test fun hashIgnoresBrightness() {
        val l = IntArray(72) { (it * 37) % 200 }
        assertEquals(Duplicates.hash(l), Duplicates.hash(IntArray(72) { l[it] + 30 }))
    }
}
