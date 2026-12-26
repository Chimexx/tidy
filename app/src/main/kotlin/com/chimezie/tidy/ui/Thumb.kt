package com.chimezie.tidy.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

val Kind.paper get() = when (this) {
    Kind.IMAGE -> Paper.IMG; Kind.VIDEO -> Paper.VID; Kind.MUSIC -> Paper.AUD; Kind.APP -> Paper.APK
    else -> Paper.DOC
}

private object Thumbs {
    /** Where pictures are made: a few at a time, leaving the processor free to keep scrolling smooth. */
    @OptIn(ExperimentalCoroutinesApi::class) val queue = Dispatchers.IO.limitedParallelism(3)
    private val cache = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }
    fun key(f: FileItem) = "${f.path}|${f.modified}|${f.size}"
    fun peek(f: FileItem): Bitmap? = cache.get(key(f))
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun name(f: FileItem): String? = names[key(f)]
    private fun app(c: Context, f: FileItem) = c.packageManager.getPackageArchiveInfo(f.path, 0)?.applicationInfo?.apply { sourceDir = f.path; publicSourceDir = f.path }
    /** What an app calls itself, since its file is often named after its package. */
    fun loadName(c: Context, f: FileItem): String? = name(f) ?: runCatching { app(c, f)?.loadLabel(c.packageManager)?.toString()?.takeIf { it.isNotBlank() } }.getOrNull()?.also { names[key(f)] = it }
    private fun icon(c: Context, f: FileItem): Bitmap? = app(c, f)?.loadIcon(c.packageManager)?.let { d -> Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, 256, 256); d.draw(android.graphics.Canvas(b)) } }
    /** Only the cover inside the song. Android would otherwise borrow any picture lying in the same folder. */
    private fun cover(path: String): Bitmap? {
        val m = MediaMetadataRetriever()
        try {
            m.setDataSource(path)
            val b = m.embeddedPicture ?: return null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            o.inJustDecodeBounds = false; o.inSampleSize = 1
            while (minOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 480) o.inSampleSize *= 2
            return BitmapFactory.decodeByteArray(b, 0, b.size, o)
        } finally { runCatching { m.release() } }
    }
    fun load(c: Context, f: FileItem): Bitmap? = peek(f) ?: runCatching {
        val file = File(f.path)
        when (f.kind) {
            Kind.IMAGE -> ThumbnailUtils.createImageThumbnail(file, Size(320, 320), null)
            Kind.VIDEO -> ThumbnailUtils.createVideoThumbnail(file, Size(320, 320), null)
            Kind.MUSIC -> cover(f.path)
            Kind.APP -> icon(c, f)
            else -> null
        }
    }.getOrNull()?.also { cache.put(key(f), it) }
}

/** The file's own picture where it has one, or a drawn paper of its type. */
@Composable
fun Thumb(f: FileItem, modifier: Modifier, radius: Dp = 9.dp, em: Dp = 8.dp, kind: Paper = f.kind.paper, caption: Boolean = true) {
    val context = LocalContext.current
    // Keyed, so a row reused for another file never shows the last one's picture.
    val pic by key(f.path, f.modified) { produceState(Thumbs.peek(f)) { value = value ?: withContext(Thumbs.queue) { Thumbs.load(context, f) } } }
    val shape = RoundedCornerShape(radius)
    val p = pic
    // Without a picture it is drawn like any other file. Memes keep their faces.
    if (p == null && !kind.name.startsWith("MEME")) return Box(modifier, Alignment.Center) { BoxWithConstraints { GlassArt(f.kind.hue(f.name), f.kind.mark, minOf(maxWidth, maxHeight, 160.dp) / 10) } }
    Box(modifier.clip(shape).border(1.dp, Color(0x14000000), shape)) {
        if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { paper(kind, em.toPx(), caption) }
    }
}

/** An app's own name for an installer, and the file's name for everything else. */
@Composable
fun shownName(f: FileItem): String {
    if (f.kind != Kind.APP) return f.name
    val context = LocalContext.current
    val n by key(f.path) { produceState(Thumbs.name(f)) { value = withContext(Dispatchers.IO) { Thumbs.loadName(context, f) } } }
    return n ?: f.name
}

val Kind.one get() = when (this) { Kind.PDF -> "PDF"; Kind.DOC -> "Document"; Kind.IMAGE -> "Picture"; Kind.VIDEO -> "Video"; Kind.MUSIC -> "Audio"; Kind.APP -> "App"; Kind.ARCHIVE -> "Archive"; Kind.OTHER -> "File" }

/** The picture inside a file, once it has been read. Null while loading, or when it has none. */
@Composable
fun rememberPicture(f: FileItem): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    val pic by key(f.path, f.modified) { produceState(Thumbs.peek(f)) { value = value ?: withContext(Thumbs.queue) { Thumbs.load(context, f) } } }
    return pic?.asImageBitmap()
}
