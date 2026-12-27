package com.chimezie.tidy.data

import androidx.compose.ui.graphics.Color
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Genres
import com.chimezie.tidy.core.Place
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.ui.Ic
import com.chimezie.tidy.ui.Look
import com.chimezie.tidy.ui.Paper
import com.chimezie.tidy.ui.Paper.*
import java.io.File

/** A folder that gets messy. [copy] leaves the originals where they are. [inbox] shows its leftovers in Unsorted. */
data class SourceDef(val id: String, val look: Look, val dirs: List<String>, val copy: Boolean = false, val inbox: Boolean = true)

private fun look(name: String, color: Long, icon: Ic?, vararg p: Paper) = Look(name, Color(color), p.toList(), icon)

private const val WA = "Android/media/com.whatsapp/WhatsApp/Media"
private const val WAB = "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"

val builtInSources = listOf(
    SourceDef("downloads", look("Downloads", 0xFF2F5BFF, Ic.DOWN, DOC, IMG, AUD), listOf("Download")),
    SourceDef("screenshots", look("Screenshots", 0xFFFF8A1F, Ic.SHOT, IMG, DOC, IMG), listOf("DCIM/Screenshots", "Pictures/Screenshots"), inbox = false),
    SourceDef("whatsapp", look("WhatsApp", 0xFF0FA897, Ic.CHAT, IMG, VID, AUD), listOf(WA, WAB, "WhatsApp/Media").flatMap { b -> listOf("$b/WhatsApp Images", "$b/WhatsApp Video", "$b/WhatsApp Documents", "$b/WhatsApp Audio", "$b/WhatsApp Business Images", "$b/WhatsApp Business Video", "$b/WhatsApp Business Documents") }, copy = true, inbox = false),
    SourceDef("documents", look("Documents", 0xFF7A4DFF, Ic.DOC, DOC, DOC, DOC), listOf("Documents")),
    SourceDef("camera", look("Camera", 0xFF1F9BFF, Ic.CAMERA, IMG, IMG, IMG), listOf("DCIM/Camera"), inbox = false),
    SourceDef("bluetooth", look("Bluetooth", 0xFFFF4F8B, Ic.LINK, AUD, IMG, AUD), listOf("Download/Bluetooth", "Bluetooth")),
)

fun customSource(path: String) = SourceDef("x:$path", folderLook(path).copy(icon = Ic.FOLDER, id = "x:$path"), listOf(path))

private val hues = listOf(0xFF5B6472, 0xFF2F5BFF, 0xFF0FA897, 0xFF7A4DFF, 0xFFFF8A1F)

private val cardTop = Regex("storage/[^/]+")

/** A folder already on the phone, coloured by where it lives. Its id is "/" and its path. */
fun folderLook(path: String): Look {
    val p = path.trim('/')
    // The top of a card has a name nobody would recognise.
    if (cardTop.matches(p) && !p.endsWith("emulated")) return Look("SD card", Color(0xFF7C7C86), listOf(DOC, IMG, VID), null, "/$p", p)
    val (color, paper) = when (p.substringBefore('/')) {
        "Pictures", "DCIM" -> 0xFF1F9BFF to IMG; "Movies" -> 0xFF7A4DFF to VID
        "Music", "Ringtones", "Alarms", "Notifications", "Podcasts", "Audiobooks", "Recordings" -> 0xFFFF4F8B to AUD
        else -> hues[Math.floorMod(p.hashCode(), hues.size)] to DOC
    }
    val n = p.substringAfterLast('/').lowercase()
    val says = when { listOf("video", "movie", "film", "clip").any { it in n } -> VID; listOf("image", "photo", "picture", "pics", "camera", "wallpaper").any { it in n } -> IMG; listOf("music", "audio", "song", "mp3").any { it in n } -> AUD; else -> paper }
    return Look(placeName(p), Color(color), List(3) { says }, null, "/$p", p)
}

data class DestDef(val look: Look, val path: String)

val builtInDests = listOf(
    DestDef(look("PDFs", 0xFFF0463C, null, DOC, DOC, DOC), "Documents/PDFs"), DestDef(look("Images", 0xFF1F9BFF, null, IMG, IMG, IMG), "Pictures/Images"),
    DestDef(look("Videos", 0xFF7A4DFF, null, VID, VID, VID), "Movies/Videos"), DestDef(look("Music", 0xFFFF4F8B, null, AUD, AUD, AUD), "Music"),
    DestDef(look("Apps", 0xFF0FA897, null, APK, APK, APK), "Download/Apps"), DestDef(look("Memes", 0xFFF2A900, null, MEME1, MEME2, MEME3), "Pictures/Memes"),
    DestDef(look("Receipts", 0xFFFF8A1F, null, DOC, DOC, DOC), "Documents/Receipts"), DestDef(look("Chats", 0xFF0FA897, null, IMG, IMG, IMG), "Pictures/Chats"),
    DestDef(look("Work", 0xFF2F5BFF, null, DOC, DOC, DOC), "Documents/Work"),
)

fun customDest(name: String) = DestDef(look(name, 0xFF5B6472, null, DOC, DOC, DOC), "Documents/$name")

private val genreColors = mapOf("Afrobeats" to 0xFF0FA897, "Hip-hop" to 0xFF2F5BFF, "Gospel" to 0xFFFF8A1F, "R&B" to 0xFF7A4DFF, "Amapiano" to 0xFFFF4F8B, "Highlife" to 0xFFF2A900, "Reggae" to 0xFF3AA34A, "Fuji" to 0xFFF0463C, "Pop" to 0xFF1F9BFF)
val genreLooks = Genres.all.map { look(it, genreColors.getValue(it), null, AUD, AUD, AUD) }

val songsLook = look("Songs", 0xFFFF4F8B, Ic.MUSIC, AUD, AUD, AUD)
val memesLook = look("Memes", 0xFFF2A900, Ic.PICTURE, MEME1, MEME2, MEME3)
val dupesLook = look("Duplicates", 0xFF5B6472, Ic.COPY, DOC, DOC, DOC)

/** Sorted folders and the camera roll beat everywhere files merely landed. */
class HomePlace(private val root: File, private val dests: () -> List<String>) : Place {
    override fun rank(item: FileItem): Int {
        val rel = item.folder.removePrefix(root.path).trim('/')
        return when {
            rel.startsWith("DCIM/Camera") || dests().any { it != "Music" && (rel == it || rel.startsWith("$it/")) } -> 3
            rel.startsWith("Android/") || rel.contains("WhatsApp") || rel.contains("Telegram") -> 0
            rel == "Download" || rel.startsWith("Download/Bluetooth") -> 1
            else -> 2
        }
    }
}
