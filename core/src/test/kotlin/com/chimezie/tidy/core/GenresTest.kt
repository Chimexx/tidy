package com.chimezie.tidy.core

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GenresTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun findsTheLeadArtist() {
        assertEquals("Kola Vibez", Artists.lead("Kola Vibez feat. Tobi North", "x.mp3"))
        assertEquals("Kola Vibez", Artists.lead("Kola Vibez, DJ Mellow K", "x.mp3"))
        assertEquals("Kola Vibez", Artists.lead(null, "Kola Vibez - Midnight (Official Audio).mp3"))
        assertEquals("Kola Vibez", Artists.lead("<unknown>", "03. Kola_Vibez - Midnight (1).mp3"))
        assertEquals("Kola Vibez", Artists.lead("NaijaSongs.com.ng", "Kola Vibez ft. Ada - Midnight.mp3"))
        assertNull(Artists.lead("", "track01.mp3"))
        assertNull(Artists.lead("Unknown Artist", "Unknown - Track 1.mp3"))
    }

    @Test fun cleansTitles() {
        assertEquals("Midnight", Artists.title("Midnight (Official Video)", "x.mp3"))
        assertEquals("Midnight", Artists.title(null, "Kola Vibez - Midnight ft. Ada.mp3"))
    }

    @Test fun oneArtistManySpellings() {
        assertEquals(Artists.key("Tiwa  Savagé"), Artists.key("tiwa savage")); assertEquals(Artists.key("Show Dem & Co."), Artists.key("show dem and co"))
    }

    @Test fun mapsServiceNamesToOurFolders() {
        val want = mapOf("Afro-Pop" to "Afrobeats", "Afrobeats" to "Afrobeats", "afrobeat" to "Afrobeats", "Alté" to "Afrobeats", "Hip-Hop/Rap" to "Hip-hop", "alternative r&b" to "R&B",
            "R&B/Soul" to "R&B", "Christian & Gospel" to "Gospel", "Christian Hip Hop" to "Gospel", "amapiano" to "Amapiano", "Dancehall" to "Reggae", "K-Pop" to "Pop", "fuji" to "Fuji", "highlife" to "Highlife", "Trap" to "Hip-hop", "African" to "Afrobeats")
        want.forEach { (raw, ours) -> assertEquals(raw, ours, Genres.map(raw)) }
        for (raw in listOf("Worldwide", "Classical", "Alternative", "Rock", "", "Therapy", "Dubstep")) assertNull(raw, Genres.map(raw))
        assertTrue(want.values.all { it in Genres.all })
    }

    @Test fun picksByVotes() {
        assertEquals("Afrobeats", Genres.pick(listOf("pop" to 2, "afrobeats" to 5, "rock" to 9, "afropop" to 1))); assertNull(Genres.pick(listOf("rock" to 3)))
    }

    @Test fun remembersArtists() {
        var now = 1_000L; val f = File(tmp.root, "artists")
        val m = ArtistMemory(f) { now }
        assertTrue(m.shouldSearch("Kola Vibez"))
        m.remember("Kola Vibez", "Afrobeats", Source.ONLINE); m.remember("Nobody", null, Source.NOTHING)
        assertFalse(m.shouldSearch("KOLA VIBEZ")); assertFalse(m.shouldSearch("Nobody"))
        m.remember("Kola Vibez", "Gospel", Source.YOU); m.remember("Kola Vibez", "Pop", Source.ONLINE)
        val again = ArtistMemory(f) { now }
        assertEquals("Gospel", again.genre("kola vibez"))
        now += 15 * History.DAY
        assertTrue("tries again after two weeks", again.shouldSearch("Nobody")); assertFalse(again.shouldSearch("Kola Vibez"))
    }
}
