package com.chimezie.tidy.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface
import com.chimezie.tidy.core.Artists
import com.chimezie.tidy.core.Duplicates
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Line
import com.chimezie.tidy.core.MemeGuess
import com.chimezie.tidy.core.Memes
import com.chimezie.tidy.core.Picture
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class Seen(val picture: Picture, val meme: MemeGuess)
data class Tune(val item: FileItem, val artist: String?, val title: String, val genre: String?, val seconds: Int, val kbps: Int)

/** Opens each picture and song once and remembers what it found, until the file changes. */
class Media(dir: File) {
    private val pictureFile = File(dir, "pictures.v1")
    private val tuneFile = File(dir, "songs.v1")
    private val pictures = ConcurrentHashMap<String, Seen>()
    private val tunes = ConcurrentHashMap<String, Tune>()

    private fun key(f: FileItem) = "${f.path}|${f.size}|${f.modified}"

    init {
        load(pictureFile) { l -> val f = FileItem(l[0], l[1].toLong(), l[2].toLong()); pictures[key(f)] = Seen(Picture(f, l[3].toInt(), l[4].toInt(), l[5].toLong(), l[6].toBoolean(), l[7].toLongOrNull(), l[8].toBoolean()), MemeGuess.valueOf(l[9])) }
        load(tuneFile) { l -> val f = FileItem(l[0], l[1].toLong(), l[2].toLong()); tunes[key(f)] = Tune(f, l[3].ifEmpty { null }, l[4], l[5].ifEmpty { null }, l[6].toInt(), l[7].toInt()) }
    }

    private fun load(f: File, each: (List<String>) -> Unit) { if (f.exists()) runCatching { f.forEachLine { l -> runCatching { each(Line.parse(l)) } } } }
    @Synchronized private fun save(f: File, line: String) { runCatching { f.parentFile?.mkdirs(); f.appendText(line + "\n") } }

    fun picture(f: FileItem): Seen? {
        if (f.kind != Kind.IMAGE) return null
        pictures[key(f)]?.let { return it }
        val seen = runCatching { read(f) }.getOrNull() ?: return null
        pictures[key(f)] = seen
        val p = seen.picture
        save(pictureFile, Line.of(f.path, f.size, f.modified, p.width, p.height, p.hash, p.camera, p.taken ?: "", p.edited, seen.meme))
        return seen
    }

    private fun read(f: FileItem): Seen? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        val fullW = o.outWidth; val fullH = o.outHeight
        o.inJustDecodeBounds = false
        o.inSampleSize = 1
        while (minOf(fullW, fullH) / (o.inSampleSize * 2) >= 96) o.inSampleSize *= 2
        val b = BitmapFactory.decodeFile(f.path, o) ?: return null
        val exif = runCatching { ExifInterface(f.path) }.getOrNull()
        val camera = !exif?.getAttribute(ExifInterface.TAG_MAKE).isNullOrBlank() || !exif?.getAttribute(ExifInterface.TAG_MODEL).isNullOrBlank()
        val turn = exif?.rotationDegrees ?: 0
        val sideways = turn % 180 != 0
        val taken = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.ROOT).parse(it)?.time }.getOrNull() }
        val software = exif?.getAttribute(ExifInterface.TAG_SOFTWARE).orEmpty()
        val edited = Duplicates.looksEdited(f.name) || listOf("photoshop", "lightroom", "snapseed", "picsart", "photo editor", "canva").any { software.contains(it, true) }
        val upright = if (turn != 0) Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn.toFloat()) }, true) else b
        val w = if (sideways) fullH else fullW; val h = if (sideways) fullW else fullH
        return Seen(
            Picture(f, w, h, Duplicates.hash(luma(upright, 9, 8)), camera, taken, edited),
            Memes.guess(Memes.Clues(f, w, h, camera, luma(upright, Memes.SIDE, Memes.SIDE))),
        )
    }

    /** Average brightness of each cell, so that noise and compression wash out. */
    private fun luma(b: Bitmap, cols: Int, rows: Int): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return IntArray(cols * rows) { i ->
            val cx = i % cols; val cy = i / cols
            val x0 = cx * b.width / cols; val x1 = minOf(b.width, maxOf(x0 + 1, (cx + 1) * b.width / cols))
            val y0 = cy * b.height / rows; val y1 = minOf(b.height, maxOf(y0 + 1, (cy + 1) * b.height / rows))
            var sum = 0L; var n = 0
            for (y in y0 until y1) for (x in x0 until x1) { val p = px[y * b.width + x]; sum += (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000; n++ }
            if (n == 0) 0 else (sum / n).toInt()
        }
    }

    fun tune(f: FileItem): Tune? {
        if (f.kind != Kind.MUSIC) return null
        tunes[key(f)]?.let { return it }
        val r = MediaMetadataRetriever()
        val t = try {
            r.setDataSource(f.path)
            fun g(k: Int): String? = r.extractMetadata(k)
            Tune(
                f, Artists.lead(g(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: g(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), f.name),
                Artists.title(g(MediaMetadataRetriever.METADATA_KEY_TITLE), f.name), g(MediaMetadataRetriever.METADATA_KEY_GENRE),
                ((g(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000).toInt(), ((g(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L) / 1000).toInt(),
            )
        } catch (_: Exception) { Tune(f, Artists.lead(null, f.name), Artists.title(null, f.name), null, 0, 0) } finally { runCatching { r.release() } }
        tunes[key(f)] = t
        save(tuneFile, Line.of(f.path, f.size, f.modified, t.artist.orEmpty(), t.title, t.genre.orEmpty(), t.seconds, t.kbps))
        return t
    }
}
