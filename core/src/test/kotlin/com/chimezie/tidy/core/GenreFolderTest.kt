package com.chimezie.tidy.core

import org.junit.Assert.*
import org.junit.Test

class GenreFolderTest {
    private fun suits(f: String) = Genres.all.filter { Genres.fit(it, f) > 0 }.toSet()
    @Test fun recognisesTheFoldersPeopleAlreadyHave() {
        for (n in listOf("Hip-hop &RnB", "Hip Hop+RnB", "hiphop_r&b", "RnB and Hip Hop", "Rap, R&B")) assertEquals(n, setOf("Hip-hop", "R&B"), suits(n))
        assertEquals(setOf("Afrobeats"), suits("Naija Afrobeats 2025")); assertEquals(setOf("Gospel"), suits("Praise & Worship")); assertEquals(setOf("Pop"), suits("Pop music")); assertEquals(setOf("Hip-hop"), suits("MyHipHop"))
    }
    @Test fun doesNotGuessFromLookAlikes() { for (n in listOf("Popular", "Snapchat", "Wraps", "Rb26 engine sounds x".take(4), "Laptop", "Video", "Grapes", "Telegram")) assertEquals(n, emptySet<String>(), suits(n)) }
    @Test fun saysWhereAFolderIs() { assertEquals("VidMate › Video", trail("VidMate/Video")); assertEquals("Downloads › Telegram", trail("Download/Telegram")); assertEquals("Phone storage", trail("")); assertEquals("WhatsApp", trail("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images")) }
}
