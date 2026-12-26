package com.chimezie.tidy.data

import com.chimezie.tidy.core.Artists
import com.chimezie.tidy.core.Genres
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** Asks Apple's catalogue first, then MusicBrainz. Sends the artist's name and one song title, nothing else. */
class GenreLookup(private val get: (String) -> String = ::http, private val pause: (Long) -> Unit = Thread::sleep, private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var appleAt: Long? = null
    private var brainzAt: Long? = null

    /** Apple allows about 20 questions a minute. After it says stop, only MusicBrainz is asked until this time. */
    private var appleRests = Long.MIN_VALUE

    /** The genre, or null when neither knows the artist. Throws [Busy] when one couldn't be asked just now, and another IOException when offline. */
    fun find(artist: String, title: String?): String? {
        var busy = clock() < appleRests
        if (!busy) try { apple(artist, title)?.let { return it } } catch (_: Busy) { busy = true; appleRests = clock() + REST }
        try { brainz(artist)?.let { return it } } catch (_: Busy) { busy = true }
        if (busy) throw Busy()
        return null
    }

    /** Waits until Apple can be asked again. False if told to stop first. */
    fun rest(stop: () -> Boolean): Boolean {
        for (i in 0 until REST / 1000) { if (stop()) return false; if (clock() >= appleRests) return true; pause(1_000) }
        return !stop()
    }

    private fun wait(last: Long?, gap: Long) { if (last != null) (gap - (clock() - last)).let { if (it > 0) pause(it) } }

    private fun apple(artist: String, title: String?): String? {
        val want = Artists.key(artist)
        val song = title?.takeIf { it.isNotBlank() }?.let { "https://itunes.apple.com/search?media=music&entity=song&limit=10&country=NG&term=${enc("$artist $it")}" }
        val name = "https://itunes.apple.com/search?media=music&entity=musicArtist&limit=5&country=NG&term=${enc(artist)}"
        for (url in listOfNotNull(song, name)) {
            wait(appleAt, 3_200)
            val body = try { get(url) } catch (_: Refused) { return null } finally { appleAt = clock() }
            val a = JSONObject(body).optJSONArray("results") ?: continue
            val tags = (0 until a.length()).map(a::getJSONObject).filter { o ->
                val who = o.optString("artistName")
                Artists.key(who) == want || Artists.lead(who, "")?.let(Artists::key) == want
            }.map { it.optString("primaryGenreName") to 1 }
            Genres.pick(tags)?.let { return it }
        }
        return null
    }

    private fun brainz(artist: String): String? {
        wait(brainzAt, 1_100)
        val body = try { get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=${enc("artist:\"${artist.replace("\"", "")}\"")}") } catch (_: Refused) { return null } finally { brainzAt = clock() }
        val a = JSONObject(body).optJSONArray("artists") ?: return null
        for (o in (0 until a.length()).map(a::getJSONObject)) {
            if (o.optInt("score") < 90 || Artists.key(o.optString("name")) != Artists.key(artist)) continue
            val t = o.optJSONArray("tags") ?: continue
            Genres.pick((0 until t.length()).map(t::getJSONObject).map { it.optString("name") to it.optInt("count") })?.let { return it }
        }
        return null
    }

    class Refused(code: Int) : IOException("HTTP $code")
    class Busy : IOException("busy")

    companion object {
        private const val REST = 60_000L
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        fun http(url: String): String {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "Tidy/1.0 (Android file sorter)")
                val code = c.responseCode
                // Being told to slow down means try later. Anything else means this service can't help.
                if (code == 403 || code == 429 || code == 503) throw Busy()
                if (code != 200) throw Refused(code)
                return c.inputStream.bufferedReader().use { it.readText() }
            } finally { c.disconnect() }
        }
    }
}
