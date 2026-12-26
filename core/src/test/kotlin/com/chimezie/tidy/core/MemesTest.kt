package com.chimezie.tidy.core

import org.junit.Assert.*
import org.junit.Test

class MemesTest {
    private val n = Memes.SIDE
    /** A busy picture with a white caption bar holding two lines of writing across the top. */
    private fun captioned(bar: Int = 12) = IntArray(n * n) { i ->
        val x = i % n; val y = i / n
        if (y < bar) { if (y in listOf(3, 4, 7, 8) && x in 4..34 && x % 3 != 0) 10 else 255 } else (x * 31 + y * 17) % 200 + 20
    }
    private val photo = IntArray(n * n) { (it % n * 31 + it / n * 17) % 200 + 20 }
    private val page = IntArray(n * n) { i -> if (i / n % 4 == 1 && i % n in 4..40 && i % 2 == 0) 20 else 252 }

    private fun guess(path: String, luma: IntArray?, camera: Boolean = false, w: Int = 720, h: Int = 720) = Memes.guess(Memes.Clues(FileItem(path, 1, 0), w, h, camera, luma))

    @Test fun seesACaptionBar() { assertTrue(Memes.captionBar(captioned())); assertFalse(Memes.captionBar(photo)) }
    @Test fun aPageOfTextIsNotACaption() = assertFalse(Memes.captionBar(page))
    @Test fun aBlankStripIsNotACaption() = assertFalse(Memes.captionBar(IntArray(n * n) { if (it / n < 10) 255 else photo[it] }))
    @Test fun worksForABarAtTheBottom() = assertTrue(Memes.captionBar(captioned().reversedArray()))

    @Test fun sharedAndCaptionedIsLikely() = assertEquals(MemeGuess.LIKELY, guess("/s/WhatsApp Images/IMG-20261224-WA0017.jpg", captioned()))
    @Test fun oneClueAloneIsForThePerson() {
        assertEquals(MemeGuess.MAYBE, guess("/s/WhatsApp Images/IMG-20261224-WA0017.jpg", photo))
        assertEquals(MemeGuess.MAYBE, guess("/s/Download/abc.jpg", captioned()))
        assertEquals(MemeGuess.NO, guess("/s/Download/abc.jpg", photo))
    }
    @Test fun cameraPhotosAndScreenshotsNever() {
        assertEquals(MemeGuess.NO, guess("/s/WhatsApp Images/x.jpg", captioned(), camera = true))
        assertEquals(MemeGuess.NO, guess("/s/Pictures/Screenshots/Screenshot_1.png", captioned()))
        assertEquals(MemeGuess.NO, guess("/s/WhatsApp Images/x.pdf", captioned()))
        assertEquals(MemeGuess.NO, guess("/s/WhatsApp Images/x.jpg", captioned(), w = 60, h = 60))
    }
    @Test fun aNameThatSaysSo() = assertEquals(MemeGuess.LIKELY, guess("/s/Download/funny cat.jpg", null))
}
